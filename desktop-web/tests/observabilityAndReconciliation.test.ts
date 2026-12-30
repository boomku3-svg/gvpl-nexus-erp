import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildReconciliationReport,
  runSyntheticHealthProbes,
} from '../src/lib/crossSystemReconciliation.ts';
import { ObservabilityTracker } from '../src/lib/observability.ts';

test('ObservabilityTracker tracks OpenTelemetry-style spans, p99Ms, and stale listeners', () => {
  const tracker = new ObservabilityTracker(800);
  for (let i = 1; i <= 100; i += 1) {
    tracker.recordOperation('firestore.read', i * 10, true);
  }
  const span = tracker.recordSpan({
    spanName: 'saga.grn_stock_po',
    durationMs: 120,
    ok: false,
    attributes: { apiKey: 'sk-supersecret1234567890' },
    detail: 'Failed with token=abc123456789',
  });
  tracker.recordListenerHeartbeat('items_live', 1_000);
  tracker.recordListenerHeartbeat('prc_live', 195_000);

  const snap = tracker.snapshot([], 200_000, 120_000);
  assert.ok(span.traceId.startsWith('gvpl-'));
  assert.ok(snap.p99Ms >= snap.p95Ms);
  assert.equal(snap.recentSpans.length, 1);
  assert.equal(snap.recentSpans[0].attributes.apiKey.includes('sk-supersecret'), false);
  assert.equal(snap.listenerHealth.activeListeners, 2);
  assert.equal(snap.listenerHealth.staleListeners, 1);
  assert.deepEqual(snap.listenerHealth.staleNames, ['items_live']);
});

test('buildReconciliationReport flags stock, 3-way match, and QC dispatch mismatches', () => {
  const report = buildReconciliationReport({
    stockItems: [
      { itemCode: 'V-100', reportedStock: 10, ledgerInQty: 15, ledgerOutQty: 5 },
      { itemCode: 'V-200', reportedStock: 20, ledgerInQty: 12, ledgerOutQty: 2 },
    ],
    threeWayItems: [
      { poNumber: 'PO-1', poQty: 10, grnQty: 12, billedQty: 14, poAmount: 1000, billedAmount: 1500 },
    ],
    serialGates: [
      { serialNumber: 'SN-1', qcStatus: 'PENDING', dispatched: true },
      { serialNumber: 'SN-2', qcStatus: 'PASS', dispatched: true, hasActiveNcrHold: true },
      { serialNumber: 'SN-3', qcStatus: 'PASS', dispatched: true },
    ],
  });

  assert.equal(report.totalFindings, 6);
  assert.equal(report.criticalCount, 5);
  assert.equal(report.warningCount, 1);
});

test('runSyntheticHealthProbes reports nominal and degraded states cleanly', () => {
  const tracker = new ObservabilityTracker(800);
  tracker.recordOperation('ok_op', 50, true);
  const snap = tracker.snapshot();

  const nominal = runSyntheticHealthProbes({
    obsSnapshot: snap,
    sagaSummary: { totalParked: 0, needsManualCompensation: 0, compensatedCount: 0, resolvedCount: 0 },
    syncErrorCount: 0,
    pendingSyncCount: 0,
  });
  assert.ok(nominal.every((p) => p.status === 'PASS'));

  const degraded = runSyntheticHealthProbes({
    obsSnapshot: snap,
    sagaSummary: { totalParked: 1, needsManualCompensation: 1, compensatedCount: 0, resolvedCount: 0 },
    syncErrorCount: 2,
    pendingSyncCount: 5,
  });
  assert.equal(degraded.find((p) => p.id === 'probe_saga_queue')?.status, 'FAIL');
  assert.equal(degraded.find((p) => p.id === 'probe_sync')?.status, 'FAIL');
});
