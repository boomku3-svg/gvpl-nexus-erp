import type { DispatchRecord, ItemRecord, PartyRecord, PrcRecord, PurchaseDocRecord, QcRecord, SalesDocRecord } from '../types/erp';
import {
  effectiveDispatchType,
  parseChallanBatches,
  parsePackingBatches,
  parseSalesLines,
  type PackingBatchRow,
} from './salesHelpers';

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

function isFinalQcPassRecord(qc: QcRecord): boolean {
  if (String(qc.result || '').trim().toUpperCase() !== 'PASS') return false;
  const mod = String(qc.qcModule || '').trim().toUpperCase();
  const cat = String(qc.testCategory || '').trim().toUpperCase();
  return (
    mod === 'FINAL_INSPECTION' ||
    mod === 'HYDRO_NDT' ||
    mod === 'PDI' ||
    cat === 'FINAL_INSPECTION' ||
    cat === 'HYDRO_PNEUMATIC'
  );
}

function qcPassedQty(qc: QcRecord): number {
  if (!isFinalQcPassRecord(qc)) return 0;
  const acc = Number(qc.acceptedQty) || 0;
  if (acc > 0) return roundQty(acc);
  const insp = Number(qc.inspectedQty) || 0;
  return insp > 0 ? roundQty(insp) : 0;
}

export function computePackedQtyByBatch(
  dispatches: DispatchRecord[],
  excludeDispatchId = ''
): Record<string, number> {
  const acc: Record<string, number> = {};
  for (const d of dispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;
    if (effectiveDispatchType(d) !== 'PACKING') continue;
    const rows = parsePackingBatches(d.batchDetailsJson);
    if (rows.length > 0) {
      for (const row of rows) {
        const bk = String(row.batchNo || '').trim().toLowerCase();
        const q = Number(row.packingQty) || 0;
        if (bk && q > 0) acc[bk] = roundQty((acc[bk] || 0) + q);
      }
    } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
      const bk = d.prcNo.trim().toLowerCase();
      acc[bk] = roundQty((acc[bk] || 0) + Number(d.totalQty));
    }
  }
  return acc;
}

export function computeDispatchedQtyByBatch(
  dispatches: DispatchRecord[],
  excludeDispatchId = ''
): Record<string, number> {
  const acc: Record<string, number> = {};
  for (const d of dispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;
    if (effectiveDispatchType(d) !== 'DELIVERY_CHALLAN') continue;
    const rows = parseChallanBatches(d.batchDetailsJson);
    if (rows.length > 0) {
      for (const row of rows) {
        const bk = String(row.batchNo || '').trim().toLowerCase();
        const q = Number(row.boxQty) || 0;
        if (bk && q > 0) acc[bk] = roundQty((acc[bk] || 0) + q);
      }
    } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
      const bk = d.prcNo.trim().toLowerCase();
      acc[bk] = roundQty((acc[bk] || 0) + Number(d.totalQty));
    }
  }
  return acc;
}

export function computeConsumedQtyByItem(
  productName: string,
  dispatches: DispatchRecord[],
  recordType: 'PACKING' | 'DELIVERY_CHALLAN',
  excludeDispatchId = ''
): number {
  const key = String(productName || '').trim().toLowerCase();
  if (!key) return 0;
  let total = 0;
  for (const d of dispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;
    if (effectiveDispatchType(d) !== recordType) continue;
    if (recordType === 'DELIVERY_CHALLAN') {
      const lines = parseSalesLines(d.itemsJson);
      if (lines.length > 0) {
        for (const ln of lines) {
          if (ln.itemName.trim().toLowerCase() === key && (Number(ln.qty) || 0) > 0) {
            total = roundQty(total + Number(ln.qty));
          }
        }
        continue;
      }
    }
    if (String(d.productName || '').trim().toLowerCase() === key && (Number(d.totalQty) || 0) > 0) {
      total = roundQty(total + Number(d.totalQty));
    }
  }
  return total;
}

export function computeFinalQcPassSummary(
  productName: string,
  qcRecords: QcRecord[]
): { passedReports: QcRecord[]; totalPassedQty: number } {
  const key = String(productName || '').trim().toLowerCase();
  if (!key) return { passedReports: [], totalPassedQty: 0 };
  const passedReports = qcRecords.filter(
    (q) => isFinalQcPassRecord(q) && String(q.productName || '').trim().toLowerCase() === key
  );
  const totalPassedQty = roundQty(passedReports.reduce((acc, q) => acc + qcPassedQty(q), 0));
  return { passedReports, totalPassedQty };
}

export function computeUnpackedPrcBatches(
  productName: string,
  items: ItemRecord[],
  prcs: PrcRecord[],
  dispatches: DispatchRecord[],
  excludeDispatchId = ''
): PackingBatchRow[] {
  const key = String(productName || '').trim().toLowerCase();
  if (!key) return [];
  const packedByBatch = computePackedQtyByBatch(dispatches, excludeDispatchId);
  const prcBatches: PackingBatchRow[] = [];

  for (const p of prcs) {
    if (String(p.productName || '').trim().toLowerCase() !== key) continue;
    const completed = Number(p.completedQty) || 0;
    if (completed <= 0) continue;
    const batchId = String(p.batchNo || p.prcNo || '').trim();
    if (!batchId) continue;
    const alreadyPacked = Math.max(
      packedByBatch[batchId.toLowerCase()] || 0,
      packedByBatch[String(p.prcNo || '').trim().toLowerCase()] || 0
    );
    const remaining = roundQty(Math.max(0, completed - alreadyPacked));
    if (remaining <= EPS) continue;
    prcBatches.push({
      batchNo: batchId,
      currentStock: remaining,
      packingQty: 0,
    });
  }
  if (prcBatches.length > 0) return prcBatches;

  const matchedItem = items.find((i) => String(i.itemName || '').trim().toLowerCase() === key);
  const fgStock = Math.max(0, Number(matchedItem?.stockQty) || 0);
  const fgCode = String(matchedItem?.itemCode || 'STOCK').trim() || 'STOCK';
  const alreadyPackedFg = Math.max(
    packedByBatch[`fg-${fgCode.toLowerCase()}`] || 0,
    packedByBatch['fg-stock'] || 0
  );
  const remainingFg = roundQty(Math.max(0, fgStock - alreadyPackedFg));
  if (remainingFg <= EPS) return [];
  return [
    {
      batchNo: `FG-${fgCode}`,
      currentStock: remainingFg,
      packingQty: 0,
    },
  ];
}

export function evaluatePackingGate(params: {
  productName: string;
  packingQty: number;
  batches: PackingBatchRow[];
  items: ItemRecord[];
  prcs: PrcRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
  excludeDispatchId?: string;
}): string | null {
  const { productName, packingQty, batches, items, prcs, qcRecords, dispatches, excludeDispatchId = '' } = params;
  const cleanName = String(productName || '').trim();
  if (!cleanName) return 'Finish Goods Product is required.';
  if (!Number.isFinite(packingQty) || packingQty <= 0) {
    return 'Packing Qty must be greater than 0.';
  }
  const availableBatches = computeUnpackedPrcBatches(cleanName, items, prcs, dispatches, excludeDispatchId);
  const unpackedByBatch = new Map<string, number>();
  let totalUnpacked = 0;
  for (const row of availableBatches) {
    unpackedByBatch.set(row.batchNo.trim().toLowerCase(), row.currentStock);
    totalUnpacked = roundQty(totalUnpacked + row.currentStock);
  }

  const matchedItem = items.find((i) => String(i.itemName || '').trim().toLowerCase() === cleanName.toLowerCase());
  const alreadyPackedAll = computeConsumedQtyByItem(cleanName, dispatches, 'PACKING', excludeDispatchId);
  const alreadyDispatchedAll = computeConsumedQtyByItem(cleanName, dispatches, 'DELIVERY_CHALLAN', excludeDispatchId);
  const netFgUnpacked = roundQty(
    Math.max(0, (Number(matchedItem?.stockQty) || 0) - Math.max(0, alreadyPackedAll - alreadyDispatchedAll))
  );
  const effectiveUnpacked = Math.max(totalUnpacked, netFgUnpacked);

  if (effectiveUnpacked <= EPS) {
    return `Cannot pack ${cleanName}: 0 unpacked Finish Goods / completed PRC stock available. Complete production and Final Inspection QC first.`;
  }

  const activeBatches = batches.filter((b) => (Number(b.packingQty) || 0) > 0);
  for (const row of activeBatches) {
    const bk = String(row.batchNo || '').trim().toLowerCase();
    const batchAvail = unpackedByBatch.get(bk) || 0;
    if (batchAvail <= EPS && netFgUnpacked <= EPS) {
      return `Batch ${row.batchNo} has 0 unpacked completed qty available (already packed or not yet completed).`;
    }
    const cap = batchAvail > EPS ? batchAvail : netFgUnpacked;
    if (Number(row.packingQty) > cap + EPS) {
      return `Batch ${row.batchNo} packing qty (${roundQty(Number(row.packingQty))}) exceeds unpacked available qty (${cap}).`;
    }
  }
  if (packingQty > effectiveUnpacked + EPS) {
    return `Packing Qty (${roundQty(packingQty)}) for ${cleanName} exceeds unpacked available stock (${effectiveUnpacked}).`;
  }

  const { passedReports, totalPassedQty } = computeFinalQcPassSummary(cleanName, qcRecords);
  if (passedReports.length === 0 || totalPassedQty <= EPS) {
    return `QC Gate Blocked: No Final Inspection / Hydro-Pneumatic PASS report found for ${cleanName}.`;
  }
  const consumedQcQty = Math.max(alreadyPackedAll, alreadyDispatchedAll);
  const remainingQcPassQty = roundQty(Math.max(0, totalPassedQty - consumedQcQty));
  if (packingQty > remainingQcPassQty + EPS) {
    return `QC Gate Blocked: Packing Qty (${roundQty(packingQty)}) exceeds remaining Final QC PASS qty (${remainingQcPassQty} of ${totalPassedQty} passed) for ${cleanName}.`;
  }
  return null;
}

export function evaluateDeliveryChallanGate(params: {
  dcLines: Array<{ itemName: string; qty: number }>;
  items: ItemRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
  excludeDispatchId?: string;
}): string[] {
  const { dcLines, items, qcRecords, dispatches, excludeDispatchId = '' } = params;
  if (dcLines.length === 0) return ['Add at least one dispatched Finish Goods item.'];

  const requestedByItem = new Map<string, { displayName: string; qty: number }>();
  for (const ln of dcLines) {
    const displayName = String(ln.itemName || '').trim();
    if (!displayName) continue;
    const k = displayName.toLowerCase();
    const prev = requestedByItem.get(k)?.qty || 0;
    requestedByItem.set(k, { displayName, qty: roundQty(prev + Math.max(0, Number(ln.qty) || 0)) });
  }

  const prevDispatch = excludeDispatchId ? dispatches.find((d) => d.id === excludeDispatchId) || null : null;
  const prevCreditByItem = new Map<string, number>();
  if (
    prevDispatch &&
    String(prevDispatch.status || '').trim().toUpperCase() !== 'CANCELLED' &&
    effectiveDispatchType(prevDispatch) === 'DELIVERY_CHALLAN'
  ) {
    const prevLines = parseSalesLines(prevDispatch.itemsJson);
    if (prevLines.length > 0) {
      for (const ln of prevLines) {
        const k = String(ln.itemName || '').trim().toLowerCase();
        const q = Number(ln.qty) || 0;
        if (k && q > 0) prevCreditByItem.set(k, roundQty((prevCreditByItem.get(k) || 0) + q));
      }
    } else if (prevDispatch.productName && (Number(prevDispatch.totalQty) || 0) > 0) {
      const k = prevDispatch.productName.trim().toLowerCase();
      prevCreditByItem.set(k, roundQty((prevCreditByItem.get(k) || 0) + Number(prevDispatch.totalQty)));
    }
  }

  const errors: string[] = [];
  requestedByItem.forEach(({ displayName, qty }, k) => {
    if (qty <= 0) {
      errors.push(`${displayName}: Dispatch qty must be greater than 0.`);
      return;
    }
    const matchedItem = items.find((i) => String(i.itemName || '').trim().toLowerCase() === k);
    const currentStock = Math.max(0, Number(matchedItem?.stockQty) || 0);
    const availableStock = roundQty(currentStock + (prevCreditByItem.get(k) || 0));
    if (qty > availableStock + EPS) {
      errors.push(
        `Stock Gate Blocked: ${displayName} dispatch qty (${qty}) exceeds available Finish Goods stock (${availableStock}).`
      );
    }

    const { passedReports, totalPassedQty } = computeFinalQcPassSummary(displayName, qcRecords);
    if (passedReports.length === 0 || totalPassedQty <= EPS) {
      errors.push(
        `QC Gate Blocked: No Final Inspection / Hydro-Pneumatic PASS report found for ${displayName}.`
      );
    } else {
      const alreadyDispatched = computeConsumedQtyByItem(displayName, dispatches, 'DELIVERY_CHALLAN', excludeDispatchId);
      const remainingQcPass = roundQty(Math.max(0, totalPassedQty - alreadyDispatched));
      if (qty > remainingQcPass + EPS) {
        errors.push(
          `QC Gate Blocked: ${displayName} dispatch qty (${qty}) exceeds remaining Final QC PASS qty (${remainingQcPass} of ${totalPassedQty} passed).`
        );
      }
    }
  });

  return errors;
}
