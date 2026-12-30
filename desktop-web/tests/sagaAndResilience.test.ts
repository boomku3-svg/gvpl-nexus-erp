import assert from 'node:assert/strict';
import test from 'node:test';
import { PriorityBackgroundJobQueue } from '../src/lib/priorityJobQueue.ts';
import { SagaRecoveryEngine } from '../src/lib/sagaRecoveryEngine.ts';
import {
  computeOutboxIdempotencyKeyWeb,
  sortOutboxCausallyWeb,
} from '../src/lib/storageOfflineQueue.ts';
import type { OfflineStorageQueueItem } from '../src/lib/universalStorageEngine.ts';

test('SagaRecoveryEngine compensates prior steps in reverse and parks on terminal failure', async () => {
  const engine = new SagaRecoveryEngine();
  const trace: string[] = [];

  const result = await engine.executeSaga({
    sagaId: 'saga_grn_101',
    type: 'GRN_STOCK_PO',
    referenceId: 'GRN-2026-101',
    steps: [
      {
        id: 'grn_create',
        label: 'Create GRN',
        maxRetries: 0,
        execute: () => { trace.push('exec:grn'); },
        compensate: () => { trace.push('comp:grn'); },
      },
      {
        id: 'stock_credit',
        label: 'Credit Stock',
        maxRetries: 0,
        execute: () => { trace.push('exec:stock'); },
        compensate: () => { trace.push('comp:stock'); },
      },
      {
        id: 'po_update',
        label: 'Update PO',
        maxRetries: 1,
        execute: () => {
          trace.push('exec:po');
          throw new Error('PO locked');
        },
        compensate: () => { trace.push('comp:po'); },
      },
    ],
  });

  assert.equal(result.status, 'COMPENSATED_PARKED');
  assert.deepEqual(result.completedSteps, ['grn_create', 'stock_credit']);
  assert.deepEqual(result.compensatedSteps, ['stock_credit', 'grn_create']);
  assert.equal(result.failedStepId, 'po_update');
  assert.deepEqual(trace, ['exec:grn', 'exec:stock', 'exec:po', 'exec:po', 'comp:stock', 'comp:grn']);
  assert.equal(engine.summary().totalParked, 1);
  assert.equal(engine.markResolved('saga_grn_101'), true);
  assert.equal(engine.summary().totalParked, 0);
  assert.equal(engine.summary().resolvedCount, 1);
});

test('SagaRecoveryEngine marks NEEDS_MANUAL_COMPENSATION when rollback throws', async () => {
  const engine = new SagaRecoveryEngine();
  const result = await engine.executeSaga({
    sagaId: 'saga_disp_202',
    type: 'DISPATCH_STOCK_SERIAL_GST',
    referenceId: 'INV-2026-202',
    steps: [
      {
        id: 'stock_deduct',
        label: 'Deduct Stock',
        maxRetries: 0,
        execute: () => {},
        compensate: () => { throw new Error('Ledger offline'); },
      },
      {
        id: 'gst_invoice',
        label: 'Post GST Invoice',
        maxRetries: 0,
        execute: () => { throw new Error('GSTN timeout'); },
        compensate: () => {},
      },
    ],
  });

  assert.equal(result.status, 'NEEDS_MANUAL_COMPENSATION');
  assert.equal(engine.summary().needsManualCompensation, 1);
});

test('transactional outbox idempotency key and causal ordering are deterministic', () => {
  const a: OfflineStorageQueueItem = {
    id: 'b_2',
    kind: 'FILE_UPLOAD',
    profileId: 'p1',
    isOtherCloud: true,
    collectionName: '',
    docId: '',
    payloadJson: '',
    relativeTreePath: 'mtc/2026',
    fileName: 'mtc.pdf',
    mimeType: 'application/pdf',
    sizeBytes: 1024,
    sha256Hex: 'abc123',
    createdAtIso: '2026-04-01T10:00:02Z',
    retryCount: 0,
    lastError: '',
  };
  const aDup: OfflineStorageQueueItem = { ...a, id: 'z_9' };
  const b: OfflineStorageQueueItem = {
    ...a,
    id: 'a_1',
    kind: 'MIRROR_DOC',
    collectionName: 'items',
    docId: 'item_1',
    payloadJson: '{"code":"V1"}',
    createdAtIso: '2026-04-01T10:00:01Z',
  };

  assert.equal(computeOutboxIdempotencyKeyWeb(a), computeOutboxIdempotencyKeyWeb(aDup));
  const ordered = sortOutboxCausallyWeb([a, b]);
  assert.deepEqual(ordered.map((x) => x.id), ['a_1', 'b_2']);
});

test('PriorityBackgroundJobQueue drains bulkhead lanes CRITICAL > INTERACTIVE > BACKGROUND', async () => {
  const queue = new PriorityBackgroundJobQueue();
  const order: string[] = [];

  queue.enqueue({ title: 'Bg', priority: 'LOW', autoStart: false }, async () => { order.push('BACKGROUND'); });
  queue.enqueue({ title: 'Crit', priority: 'HIGH', autoStart: false }, async () => { order.push('CRITICAL'); });
  queue.enqueue({ title: 'Int', priority: 'NORMAL', autoStart: false }, async () => { order.push('INTERACTIVE'); });

  const before = queue.snapshot();
  assert.deepEqual(before.laneCounts, { CRITICAL: 1, INTERACTIVE: 1, BACKGROUND: 1 });

  await queue.drain();
  assert.deepEqual(order, ['CRITICAL', 'INTERACTIVE', 'BACKGROUND']);
  assert.equal(queue.snapshot().completedCount, 3);
});
