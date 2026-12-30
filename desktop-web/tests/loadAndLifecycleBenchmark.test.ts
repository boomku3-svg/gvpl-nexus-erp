import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildReconciliationReport,
  reconcileStockVsLedger,
} from '../src/lib/crossSystemReconciliation.ts';
import { ObservabilityTracker } from '../src/lib/observability.ts';
import { SagaRecoveryEngine } from '../src/lib/sagaRecoveryEngine.ts';

test('end-to-end valve lifecycle passes saga, reconciliation, and telemetry trace checks', async () => {
  const saga = new SagaRecoveryEngine();
  const tracker = new ObservabilityTracker();
  const state = { stock: 0, grnQty: 0, poQty: 10, billedQty: 0 };

  const res = await saga.executeSaga({
    sagaId: 'e2e_grn_po_1',
    type: 'GRN_STOCK_PO',
    referenceId: 'PO-2026-001',
    steps: [
      { id: 'grn', label: 'Inward GRN', maxRetries: 0, execute: () => { state.grnQty = 10; }, compensate: () => { state.grnQty = 0; } },
      { id: 'stock', label: 'Stock Credit', maxRetries: 0, execute: () => { state.stock = 10; }, compensate: () => { state.stock = 0; } },
      { id: 'bill', label: '3-Way Match Bill', maxRetries: 0, execute: () => { state.billedQty = 10; }, compensate: () => { state.billedQty = 0; } },
    ],
  });
  assert.equal(res.status, 'COMPLETED');

  const report = buildReconciliationReport({
    stockItems: [{ itemCode: 'GV-BALL-100', reportedStock: state.stock, ledgerInQty: 10, ledgerOutQty: 0 }],
    threeWayItems: [{
      poNumber: 'PO-2026-001',
      poQty: state.poQty,
      grnQty: state.grnQty,
      billedQty: state.billedQty,
      poAmount: 150000,
      billedAmount: 150000,
    }],
    serialGates: [{ serialNumber: 'GVPL-SN-2026-001', qcStatus: 'PASS', dispatched: true, hasActiveNcrHold: false }],
  });

  assert.equal(report.totalFindings, 0);
  tracker.recordSpan({ spanName: 'lifecycle.po_to_dispatch', durationMs: 38, ok: true });
  assert.equal(tracker.snapshot().recentSpans.length, 1);
});

test('10,000-record stock reconciliation load benchmark completes under budget', () => {
  const items = Array.from({ length: 10_000 }, (_, i) => ({
    itemCode: `ITEM-${i + 1}`,
    reportedStock: (i + 1) % 50,
    ledgerInQty: ((i + 1) % 50) + 5,
    ledgerOutQty: 5,
  }));
  const start = performance.now();
  const findings = reconcileStockVsLedger(items);
  const elapsedMs = performance.now() - start;

  assert.equal(findings.length, 0);
  assert.ok(elapsedMs < 1500, `10k reconciliation took ${elapsedMs.toFixed(1)}ms`);
});
