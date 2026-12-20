import type { PartyRecord, PurchaseDocRecord, SalesDocRecord } from '../types/erp';

export interface QuantityValidationResult {
  valid: boolean;
  error: string | null;
  sum: number;
  remaining: number;
}

const EPS = 0.001;

export function roundQty(val: number): number {
  if (!Number.isFinite(val)) return 0;
  return Math.round(val * 1000) / 1000;
}

/**
 * Validates that inspected breakdown quantities (e.g. OK + Rejected + Short/Missed/Scrap)
 * contain at least one positive value, contain no negative values, and strictly do NOT exceed maxQty.
 */
export function validateBreakdownWithinLimit(
  parts: Array<{ label: string; value: number }>,
  maxQty: number,
  docLabel = 'Received Qty'
): QuantityValidationResult {
  for (const part of parts) {
    if (!Number.isFinite(part.value) || part.value < 0) {
      return {
        valid: false,
        error: `${part.label} cannot be negative.`,
        sum: 0,
        remaining: roundQty(maxQty),
      };
    }
  }
  const sum = roundQty(parts.reduce((acc, p) => acc + p.value, 0));
  const cap = roundQty(Math.max(0, maxQty));
  const remaining = roundQty(cap - sum);

  if (sum <= 0) {
    return {
      valid: false,
      error: `Enter at least one quantity greater than 0 (max ${cap}).`,
      sum,
      remaining,
    };
  }
  if (cap <= 0) {
    return {
      valid: false,
      error: `${docLabel} is 0 — no pending quantity available.`,
      sum,
      remaining,
    };
  }
  if (sum > cap + EPS) {
    return {
      valid: false,
      error: `Total entered (${sum}) exceeds ${docLabel} (${cap}) by ${roundQty(sum - cap)}. Reduce quantities to ${cap} or less.`,
      sum,
      remaining,
    };
  }
  return { valid: true, error: null, sum, remaining };
}

/**
 * Validates a single positive quantity does not exceed an upper bound.
 */
export function validateSingleQtyWithinCap(
  qty: number,
  maxAllowed: number,
  fieldLabel = 'Quantity',
  capLabel = 'Pending Qty'
): string | null {
  if (!Number.isFinite(qty) || qty <= 0) {
    return `${fieldLabel} must be greater than 0.`;
  }
  const cap = roundQty(Math.max(0, maxAllowed));
  if (qty > cap + EPS) {
    return `${fieldLabel} (${roundQty(qty)}) cannot exceed ${capLabel} (${cap}).`;
  }
  return null;
}

/**
 * Checks Store GRN lines against linked Purchase Order pending line quantities.
 */
export function validateGrnAgainstPo(
  lines: Array<{ itemName: string; qty: number }>,
  po: PurchaseDocRecord | null | undefined,
  poLines: Array<{ itemName: string; qty: number; receiveQty?: number; pendingQty?: number }>
): string | null {
  if (!po) return null;
  const poStatus = String(po.status || '').toUpperCase();
  if (poStatus === 'COMPLETED' || poStatus === 'SHORT_CLOSE' || poStatus === 'CANCELLED' || poStatus === 'CLOSED') {
    return `PO ${po.docNo} is already ${poStatus} and cannot receive more material.`;
  }
  if (poLines.length === 0) {
    const poPend = po.pendingQty > 0 ? po.pendingQty : Math.max(0, (po.orderQty || 0) - (po.receiveQty || 0));
    const totalGrn = roundQty(lines.reduce((s, l) => s + (Number(l.qty) || 0), 0));
    if (poPend > 0 && totalGrn > poPend + EPS) {
      return `GRN total (${totalGrn}) exceeds PO ${po.docNo} pending qty (${roundQty(poPend)}).`;
    }
    return null;
  }
  for (const ln of lines) {
    const targetPoLine = poLines.find(
      (pl) => pl.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase()
    );
    if (!targetPoLine) continue;
    const linePend =
      targetPoLine.pendingQty !== undefined
        ? Math.max(0, targetPoLine.pendingQty)
        : Math.max(0, roundQty((targetPoLine.qty || 0) - (targetPoLine.receiveQty || 0)));
    if (ln.qty > linePend + EPS) {
      return `GRN qty (${roundQty(ln.qty)}) for "${ln.itemName}" exceeds PO pending qty (${roundQty(linePend)}).`;
    }
  }
  return null;
}

/**
 * Checks Delivery Challan dispatched quantities against remaining open quantities of a linked Sales Order.
 */
export function validateDeliveryChallanAgainstSo(
  dcLines: Array<{ itemName: string; qty: number }>,
  so: SalesDocRecord | null | undefined,
  soLines: Array<{ itemName: string; qty: number }>,
  alreadyDispatchedByItem: Record<string, number>
): string | null {
  if (!so || soLines.length === 0) return null;
  for (const ln of dcLines) {
    const key = ln.itemName.trim().toLowerCase();
    const soLine = soLines.find((s) => s.itemName.trim().toLowerCase() === key);
    if (!soLine) continue;
    const prevDispatched = Math.max(0, alreadyDispatchedByItem[key] || 0);
    const remaining = Math.max(0, roundQty((soLine.qty || 0) - prevDispatched));
    if (ln.qty > remaining + EPS) {
      return `Dispatch qty (${roundQty(ln.qty)}) for "${ln.itemName}" exceeds remaining SO qty (${remaining}).`;
    }
  }
  return null;
}

export function defaultLedgerGroupForPartyType(partyType: string | undefined): string {
  const t = String(partyType || '').trim().toUpperCase();
  return t === 'CUSTOMER' || t === 'LEAD' ? 'Sundry Debtors' : 'Sundry Creditors';
}

export function resolvePartyTaxDefaults(party: Partial<PartyRecord> | null | undefined): {
  ledgerGroup: string;
  tdsApplicable: boolean;
  tdsPercent: number;
  tcsApplicable: boolean;
  tcsPercent: number;
} {
  const ledgerGroup =
    String(party?.ledgerGroup || '').trim() || defaultLedgerGroupForPartyType(party?.partyType);
  const tdsApplicable = Boolean(party?.tdsApplicable);
  const tdsPercent = tdsApplicable ? Math.max(0, Math.min(100, Number(party?.tdsPercent) || 0)) : 0;
  const tcsApplicable = Boolean(party?.tcsApplicable);
  const tcsPercent = tcsApplicable ? Math.max(0, Math.min(100, Number(party?.tcsPercent) || 0)) : 0;
  return { ledgerGroup, tdsApplicable, tdsPercent, tcsApplicable, tcsPercent };
}
