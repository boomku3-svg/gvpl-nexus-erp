import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildWriteFingerprint,
  WriteIdempotencyGuard,
  type IdempotencyStatus,
} from '../src/lib/idempotencyGuard';
import { PriorityBackgroundJobQueue } from '../src/lib/priorityJobQueue';
import {
  buildScrubbedReadinessReport,
  runPreLaunchSmokeChecks,
} from '../src/lib/preLaunchSmokeChecks';
import type {
  OutsourceChallanRecord,
  PrcRecord,
  QcRecord,
  ValveSerialRecord,
} from '../src/types/erp';

function createMemoryLocalStorage() {
  const map = new Map<string, string>();
  return {
    getItem(k: string) {
      return map.has(k) ? map.get(k)! : null;
    },
    setItem(k: string, v: string) {
      map.set(k, v);
    },
    removeItem(k: string) {
      map.delete(k);
    },
    clear() {
      map.clear();
    },
  };
}

test('WriteIdempotencyGuard supports retry recovery, duplicate blocking, and persistent crash normalization', async () => {
  const prevStorage = (globalThis as { localStorage?: Storage }).localStorage;
  const memStorage = createMemoryLocalStorage();
  (globalThis as { localStorage?: unknown }).localStorage = memStorage;

  try {
    let now = 1_700_000_000_000;
    const guard = new WriteIdempotencyGuard(() => now, {
      storageKey: 'test_idem_ledger_v1',
      maxEntries: 5,
      ttlMs: 60_000,
    });

    const statuses: IdempotencyStatus[] = [];
    let attemptCounter = 0;
    const fp = buildWriteFingerprint('store_txns', undefined, { docNo: 'GRN-001', qty: 12 });

    const res1 = await guard.runWithRetry(
      fp,
      5000,
      async () => {
        attemptCounter += 1;
        if (attemptCounter === 1) throw new Error('Flaky Wi-Fi reset');
        return 'grn_doc_1';
      },
      {
        maxRetries: 1,
        onStatusChange: (st) => statuses.push(st),
      }
    );

    assert.equal(res1.targetId, 'grn_doc_1');
    assert.equal(res1.deduplicated, false);
    assert.equal(res1.attempts, 2);
    assert.deepEqual(statuses, ['pending', 'retrying', 'succeeded']);

    // Duplicate submission within 5s window should block network write
    const resDup = await guard.runWithRetry(fp, 5000, async () => {
      attemptCounter += 1;
      return 'grn_doc_should_not_create';
    });
    assert.equal(resDup.targetId, 'grn_doc_1');
    assert.equal(resDup.deduplicated, true);
    assert.equal(resDup.status, 'deduplicated');
    assert.equal(attemptCounter, 2);
    assert.equal(guard.getSummary().dedupedHits, 1);

    // Failed write tracks error and clears cleanly
    await assert.rejects(() =>
      guard.runWithRetry('fail_key', 5000, async () => {
        throw new Error('Permission denied');
      })
    );
    assert.equal(guard.getEntry('fail_key')?.status, 'failed');
    guard.clearFailed('fail_key');
    assert.equal(guard.getEntry('fail_key'), null);

    // Seed an interrupted "pending" entry in storage and verify hydrate marks it failed
    memStorage.setItem(
      'test_idem_ledger_v1',
      JSON.stringify([
        {
          key: 'crashed_key',
          targetId: '',
          status: 'pending',
          attempts: 1,
          updatedAtMs: now,
        },
        {
          key: 'stale_key',
          targetId: 'old_1',
          status: 'succeeded',
          attempts: 1,
          updatedAtMs: now - 120_000,
        },
      ])
    );

    const rehydrated = new WriteIdempotencyGuard(() => now, {
      storageKey: 'test_idem_ledger_v1',
      maxEntries: 10,
      ttlMs: 60_000,
    });
    assert.equal(rehydrated.getEntry('crashed_key')?.status, 'failed');
    assert.equal(rehydrated.getEntry('stale_key'), null);
  } finally {
    (globalThis as { localStorage?: Storage }).localStorage = prevStorage;
  }
});

test('PriorityBackgroundJobQueue runs HIGH > NORMAL > LOW FIFO, supports cancel and retry', async () => {
  const queue = new PriorityBackgroundJobQueue();
  const executionOrder: string[] = [];

  queue.enqueue({ title: 'Low CSV', priority: 'LOW', autoStart: false }, async (ctx) => {
    ctx.reportProgress(50, 'Halfway');
    executionOrder.push('LOW-1');
  });
  const cancelledQueuedId = queue.enqueue(
    { title: 'Cancelled Low', priority: 'LOW', autoStart: false },
    async () => {
      executionOrder.push('CANCELLED');
    }
  );
  queue.enqueue({ title: 'High Readiness', priority: 'HIGH', autoStart: false }, async () => {
    executionOrder.push('HIGH-1');
  });
  queue.enqueue({ title: 'Normal Export 1', priority: 'NORMAL', autoStart: false }, async () => {
    executionOrder.push('NORMAL-1');
  });
  queue.enqueue({ title: 'Normal Export 2', priority: 'NORMAL', autoStart: false }, async () => {
    executionOrder.push('NORMAL-2');
  });

  assert.equal(queue.cancelJob(cancelledQueuedId), true);

  let failOnce = true;
  const flakyJobId = queue.enqueue(
    { title: 'Flaky Bundle', priority: 'NORMAL', autoStart: false },
    async () => {
      if (failOnce) {
        failOnce = false;
        throw new Error('Temporary buffer error');
      }
      executionOrder.push('FLAKY-RECOVERED');
    }
  );

  await queue.drain();
  assert.deepEqual(executionOrder, ['HIGH-1', 'NORMAL-1', 'NORMAL-2', 'LOW-1']);
  assert.equal(queue.snapshot().jobs.find((j) => j.id === flakyJobId)?.status, 'failed');

  assert.equal(queue.retryJob(flakyJobId, false), true);
  await queue.drain();
  assert.deepEqual(executionOrder, ['HIGH-1', 'NORMAL-1', 'NORMAL-2', 'LOW-1', 'FLAKY-RECOVERED']);
  assert.equal(queue.snapshot().jobs.find((j) => j.id === flakyJobId)?.status, 'completed');
});

test('runPreLaunchSmokeChecks detects active serial duplicates, ignores VOID, and buildScrubbedReadinessReport redacts secrets', async () => {
  const prcs = [{ id: 'p1', prcNo: 'PRC-101' }] as unknown as PrcRecord[];
  const dcs = [
    { id: 'dc1', vendorName: 'Apex Foundry', processName: 'Machining' },
  ] as unknown as OutsourceChallanRecord[];
  const qcs = [
    { id: 'q1', prcNo: 'PRC-101' },
    { id: 'q2', prcNo: 'PRC-MISSING' },
  ] as unknown as QcRecord[];
  const serials = [
    { id: 's1', serialNo: 'GV-001', serialMode: 'AUTO', remark: '' },
    { id: 's2', serialNo: 'GV-001', serialMode: 'AUTO', remark: 'VOID cancelled' },
    { id: 's3', serialNo: 'GV-002', serialMode: 'AUTO', remark: '' },
    { id: 's4', serialNo: 'GV-002', serialMode: 'AUTO', remark: 'Active dupe' },
  ] as unknown as ValveSerialRecord[];

  const checks = await runPreLaunchSmokeChecks({
    valveSerials: serials,
    prcOrders: prcs,
    outsourceChallans: dcs,
    qcRecords: qcs,
    salesDocs: [],
    pendingSyncCount: 0,
    fromCacheCount: 0,
    pinLockEnabled: true,
    syncErrors: {},
  });

  assert.equal(checks.length, 6);
  const serialCheck = checks.find((c) => c.id === 'smoke_serial_uniqueness');
  assert.equal(serialCheck?.status, 'FAIL');
  assert.match(serialCheck?.summary || '', /GV-002/);
  assert.doesNotMatch(serialCheck?.summary || '', /GV-001/);

  const traceCheck = checks.find((c) => c.id === 'smoke_trace_links');
  assert.equal(traceCheck?.status, 'WARN');

  assert.equal(checks.find((c) => c.id === 'smoke_idempotency')?.status, 'PASS');
  assert.equal(checks.find((c) => c.id === 'smoke_priority_queue')?.status, 'PASS');

  const report = buildScrubbedReadinessReport({
    appVersion: '3.0.0',
    observability: {
      totalOps: 10,
      errorOps: 1,
      slowOps: 0,
      p50Ms: 42,
      p95Ms: 120,
      slowThresholdMs: 800,
      operations: [],
      recentEvents: [],
      openCircuits: ['AIzaSyDummySecretToken1234567890abcd'],
    },
    idempotencySummary: { totalTracked: 4, dedupedHits: 2, failedCount: 0 },
    pendingSyncCount: 0,
    fromCacheCount: 0,
    checks: [
      {
        id: 'secret_leak_check',
        category: 'SECURITY',
        name: 'Scrub check',
        status: 'WARN',
        summary: 'Token ghp_AbCdEfGhIjKlMnOpQrStUvWxYz123456 leaked',
        remediation: 'Bearer superSecretTokenValue123456',
        durationMs: 1,
      },
    ],
  });

  const serialized = JSON.stringify(report);
  assert.doesNotMatch(serialized, /AIzaSyDummy/);
  assert.doesNotMatch(serialized, /ghp_AbCd/);
  assert.doesNotMatch(serialized, /superSecretTokenValue/);
  assert.match(serialized, /\[REDACTED\]/);
});
