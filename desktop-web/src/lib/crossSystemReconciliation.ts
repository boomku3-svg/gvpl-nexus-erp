import type { ObservabilitySnapshot } from './observability.ts';
import type { RecoveryQueueSummary } from './sagaRecoveryEngine.ts';

export type ReconciliationSeverity = 'INFO' | 'WARNING' | 'CRITICAL';

export interface StockBalanceInput {
  itemCode: string;
  reportedStock: number;
  ledgerInQty: number;
  ledgerOutQty: number;
}

export interface ThreeWayMatchInput {
  poNumber: string;
  poQty: number;
  grnQty: number;
  billedQty: number;
  poAmount: number;
  billedAmount: number;
}

export interface SerialDispatchGateInput {
  serialNumber: string;
  qcStatus: string;
  dispatched: boolean;
  hasActiveNcrHold?: boolean;
}

export interface ReconciliationFinding {
  domain: string;
  referenceId: string;
  severity: ReconciliationSeverity;
  summary: string;
  delta: number;
}

export interface SyntheticHealthProbe {
  id: string;
  name: string;
  status: 'PASS' | 'WARN' | 'FAIL';
  detail: string;
}

export interface ReconciliationReport {
  totalFindings: number;
  criticalCount: number;
  warningCount: number;
  findings: ReconciliationFinding[];
}

const QTY_EPSILON = 0.001;
const AMT_EPSILON = 1.0;

function fmt(v: number): string {
  return Number.isInteger(v) ? String(v) : v.toFixed(2);
}

export function reconcileStockVsLedger(items: readonly StockBalanceInput[]): ReconciliationFinding[] {
  const out: ReconciliationFinding[] = [];
  for (const item of items) {
    const expected = item.ledgerInQty - item.ledgerOutQty;
    const delta = item.reportedStock - expected;
    if (Math.abs(delta) > QTY_EPSILON) {
      out.push({
        domain: 'STOCK_LEDGER',
        referenceId: item.itemCode || 'UNKNOWN_ITEM',
        severity: Math.abs(delta) > 5 || expected < -QTY_EPSILON ? 'CRITICAL' : 'WARNING',
        summary: `Stock mismatch: reported=${fmt(item.reportedStock)}, ledger=${fmt(expected)} (delta=${fmt(delta)})`,
        delta,
      });
    }
  }
  return out;
}

export function reconcileThreeWayMatch(entries: readonly ThreeWayMatchInput[]): ReconciliationFinding[] {
  const out: ReconciliationFinding[] = [];
  for (const e of entries) {
    if (e.grnQty > e.poQty + QTY_EPSILON) {
      const delta = e.grnQty - e.poQty;
      out.push({
        domain: 'PO_GRN_QTY',
        referenceId: e.poNumber,
        severity: 'WARNING',
        summary: `GRN over-receipt against PO: grn=${fmt(e.grnQty)} > po=${fmt(e.poQty)}`,
        delta,
      });
    }
    if (e.billedQty > e.grnQty + QTY_EPSILON) {
      const delta = e.billedQty - e.grnQty;
      out.push({
        domain: 'GRN_BILL_QTY',
        referenceId: e.poNumber,
        severity: 'CRITICAL',
        summary: `Billed qty exceeds received GRN qty: billed=${fmt(e.billedQty)} > grn=${fmt(e.grnQty)}`,
        delta,
      });
    }
    if (e.billedAmount > e.poAmount + AMT_EPSILON) {
      const delta = e.billedAmount - e.poAmount;
      out.push({
        domain: 'PO_BILL_AMOUNT',
        referenceId: e.poNumber,
        severity: 'CRITICAL',
        summary: `Vendor bill exceeds PO value by INR ${fmt(delta)}`,
        delta,
      });
    }
  }
  return out;
}

export function reconcileSerialDispatchGates(
  serials: readonly SerialDispatchGateInput[]
): ReconciliationFinding[] {
  const out: ReconciliationFinding[] = [];
  for (const s of serials) {
    const st = (s.qcStatus || '').trim().toUpperCase();
    const qcPassed = st === 'PASS' || st === 'PASSED' || st === 'APPROVED' || st === 'RELEASED';
    if (s.dispatched && (!qcPassed || Boolean(s.hasActiveNcrHold))) {
      out.push({
        domain: 'SERIAL_QC_DISPATCH',
        referenceId: s.serialNumber,
        severity: 'CRITICAL',
        summary: s.hasActiveNcrHold
          ? 'Dispatched serial carries an active NCR hold'
          : `Dispatched serial lacks passed QC release (status=${st})`,
        delta: 0,
      });
    }
  }
  return out;
}

export function buildReconciliationReport(params: {
  stockItems?: readonly StockBalanceInput[];
  threeWayItems?: readonly ThreeWayMatchInput[];
  serialGates?: readonly SerialDispatchGateInput[];
}): ReconciliationReport {
  const findings = [
    ...reconcileStockVsLedger(params.stockItems ?? []),
    ...reconcileThreeWayMatch(params.threeWayItems ?? []),
    ...reconcileSerialDispatchGates(params.serialGates ?? []),
  ];
  return {
    totalFindings: findings.length,
    criticalCount: findings.filter((f) => f.severity === 'CRITICAL').length,
    warningCount: findings.filter((f) => f.severity === 'WARNING').length,
    findings,
  };
}

export function runSyntheticHealthProbes(params: {
  obsSnapshot: ObservabilitySnapshot;
  sagaSummary: RecoveryQueueSummary;
  syncErrorCount: number;
  pendingSyncCount: number;
}): SyntheticHealthProbe[] {
  const { obsSnapshot, sagaSummary, syncErrorCount, pendingSyncCount } = params;
  return [
    {
      id: 'probe_latency',
      name: 'Telemetry Latency SLA (p95 <= 800ms)',
      status:
        obsSnapshot.p95Ms > obsSnapshot.slowThresholdMs * 2
          ? 'FAIL'
          : obsSnapshot.p95Ms > obsSnapshot.slowThresholdMs
            ? 'WARN'
            : 'PASS',
      detail: `p50=${obsSnapshot.p50Ms}ms, p95=${obsSnapshot.p95Ms}ms, p99=${obsSnapshot.p99Ms}ms`,
    },
    {
      id: 'probe_saga_queue',
      name: 'Saga Recovery Queue',
      status:
        sagaSummary.needsManualCompensation > 0
          ? 'FAIL'
          : sagaSummary.totalParked > 0
            ? 'WARN'
            : 'PASS',
      detail: `parked=${sagaSummary.totalParked}, manual=${sagaSummary.needsManualCompensation}`,
    },
    {
      id: 'probe_circuits',
      name: 'Outbound Circuit Breakers',
      status: obsSnapshot.openCircuits.length === 0 ? 'PASS' : 'WARN',
      detail:
        obsSnapshot.openCircuits.length === 0
          ? 'All circuits closed'
          : `Open: ${obsSnapshot.openCircuits.join(', ')}`,
    },
    {
      id: 'probe_sync',
      name: 'Firestore Sync & Listeners',
      status:
        syncErrorCount > 0
          ? 'FAIL'
          : obsSnapshot.listenerHealth.staleListeners > 0 || pendingSyncCount > 25
            ? 'WARN'
            : 'PASS',
      detail: `errors=${syncErrorCount}, pending=${pendingSyncCount}, staleListeners=${obsSnapshot.listenerHealth.staleListeners}`,
    },
  ];
}
