import type { DispatchRecord, ItemRecord, PartyRecord, PrcRecord, PurchaseDocRecord, QcRecord, SalesDocRecord } from '../types/erp';
import {
  effectiveDispatchType,
  parseChallanBatches,
  parsePackingBatches,
  parseSalesLines,
  type ChallanBatchRow,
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
  poLines: Array<{ itemName: string; qty: number; receiveQty?: number; pendingQty?: number; shortClosed?: boolean }>
): string | null {
  if (!po) return null;
  const poStatus = String(po.status || '').toUpperCase();
  if (
    poStatus === 'PENDING' ||
    poStatus === 'REJECTED' ||
    poStatus === 'QUOTATION_RECEIVED' ||
    poStatus === 'COMPLETED' ||
    poStatus === 'SHORT_CLOSE' ||
    poStatus === 'CANCELLED' ||
    poStatus === 'CLOSED'
  ) {
    return `PO ${po.docNo} has status ${poStatus} and cannot receive material.`;
  }
  if (poLines.length === 0) {
    const poPend =
      po.pendingQty > 0 || po.receiveQty > 0
        ? Math.max(0, (po.orderQty || 0) - (po.receiveQty || 0))
        : Math.max(0, po.orderQty || 0);
    const totalGrn = roundQty(lines.reduce((s, l) => s + (Number(l.qty) || 0), 0));
    if (totalGrn > poPend + EPS) {
      return `GRN total (${totalGrn}) exceeds PO ${po.docNo} pending qty (${roundQty(poPend)}).`;
    }
    return null;
  }
  const aggByItem = new Map<string, { displayName: string; qty: number }>();
  for (const ln of lines) {
    const key = ln.itemName.trim().toLowerCase();
    if (!key) continue;
    const prev = aggByItem.get(key)?.qty || 0;
    aggByItem.set(key, { displayName: ln.itemName, qty: roundQty(prev + (Number(ln.qty) || 0)) });
  }
  for (const [key, req] of aggByItem.entries()) {
    const matching = poLines.filter((pl) => pl.itemName.trim().toLowerCase() === key);
    if (matching.length === 0) continue;
    const active = matching.filter((pl) => !pl.shortClosed);
    if (active.length === 0) {
      return `Item "${req.displayName}" is short-closed on PO ${po.docNo}.`;
    }
    const linePend = active.reduce((sum, pl) => {
      const p =
        pl.pendingQty !== undefined
          ? Math.max(0, pl.pendingQty)
          : Math.max(0, roundQty((pl.qty || 0) - (pl.receiveQty || 0)));
      return roundQty(sum + p);
    }, 0);
    if (req.qty > linePend + EPS) {
      return `GRN qty (${req.qty}) for "${req.displayName}" exceeds PO pending qty (${linePend}).`;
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
  if (!so) return null;
  const dcTotal = roundQty(dcLines.reduce((s, l) => s + Math.max(0, Number(l.qty) || 0), 0));
  if (dcTotal <= 0) return 'Dispatch quantity must be greater than 0.';
  if (soLines.length === 0) return null;
  const requestedByItem = new Map<string, { displayName: string; qty: number }>();
  for (const ln of dcLines) {
    const key = ln.itemName.trim().toLowerCase();
    if (!key) continue;
    const prev = requestedByItem.get(key)?.qty || 0;
    requestedByItem.set(key, { displayName: ln.itemName, qty: roundQty(prev + Math.max(0, Number(ln.qty) || 0)) });
  }
  for (const [key, req] of requestedByItem.entries()) {
    const matching = soLines.filter((s) => s.itemName.trim().toLowerCase() === key);
    if (matching.length === 0) continue;
    const orderedQty = roundQty(matching.reduce((s, m) => s + Math.max(0, Number(m.qty) || 0), 0));
    const prevDispatched = Math.max(0, alreadyDispatchedByItem[key] || 0);
    const remaining = Math.max(0, roundQty(orderedQty - prevDispatched));
    if (req.qty > remaining + EPS) {
      return `Dispatch qty (${roundQty(req.qty)}) for "${req.displayName}" exceeds remaining SO ${so.docNo} qty (${remaining} of ${orderedQty}).`;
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

export function isBoughtOutItemType(itemType?: string): boolean {
  const t = String(itemType || '').trim().toUpperCase();
  return t === 'CONSUMABLE' || t === 'RAW_MATERIAL' || t === 'PACKING_MATERIAL' || t === 'HARDWARE';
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
    cat === 'HYDRO_PNEUMATIC' ||
    cat === 'HYDROSTATIC_TEST'
  );
}

function isInwardQcPassRecord(qc: QcRecord): boolean {
  if (String(qc.result || '').trim().toUpperCase() !== 'PASS') return false;
  const mod = String(qc.qcModule || '').trim().toUpperCase();
  const cat = String(qc.testCategory || '').trim().toUpperCase();
  return mod === 'INWARD_QC' || cat === 'INWARD_QC';
}

function isQcPassEligibleForItem(qc: QcRecord, allowInwardPass: boolean): boolean {
  if (isFinalQcPassRecord(qc)) return true;
  return allowInwardPass && isInwardQcPassRecord(qc);
}

function qcPassedQty(qc: QcRecord, allowInwardPass = false): number {
  if (!isQcPassEligibleForItem(qc, allowInwardPass)) return 0;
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
  qcRecords: QcRecord[],
  items?: ItemRecord[]
): { passedReports: QcRecord[]; totalPassedQty: number; allowInwardPass: boolean } {
  const key = String(productName || '').trim().toLowerCase();
  if (!key) return { passedReports: [], totalPassedQty: 0, allowInwardPass: false };
  const matchedItem = items?.find((i) => String(i.itemName || '').trim().toLowerCase() === key);
  const allowInwardPass = isBoughtOutItemType(matchedItem?.itemType);
  const passedReports = qcRecords.filter(
    (q) =>
      isQcPassEligibleForItem(q, allowInwardPass) &&
      String(q.productName || '').trim().toLowerCase() === key
  );
  const totalPassedQty = roundQty(
    passedReports.reduce((acc, q) => acc + qcPassedQty(q, allowInwardPass), 0)
  );
  return { passedReports, totalPassedQty, allowInwardPass };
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
  const hasCompletedPrcs = prcs.some(
    (p) => String(p.productName || '').trim().toLowerCase() === cleanName.toLowerCase() && (Number(p.completedQty) || 0) > 0
  );
  const netFgUnpacked = roundQty(
    Math.max(0, (Number(matchedItem?.stockQty) || 0) - Math.max(0, alreadyPackedAll - alreadyDispatchedAll))
  );
  const effectiveUnpacked = hasCompletedPrcs
    ? totalUnpacked
    : totalUnpacked > EPS
      ? totalUnpacked
      : netFgUnpacked;

  if (effectiveUnpacked <= EPS) {
    return `Cannot pack ${cleanName}: 0 unpacked Finish Goods / completed PRC stock available. Complete production and Final Inspection QC first.`;
  }

  const activeBatches = batches.filter((b) => (Number(b.packingQty) || 0) > 0);
  if (availableBatches.length > 0 && activeBatches.length === 0) {
    return `Allocate packing qty across unpacked PRC/FG batches for ${cleanName} before saving.`;
  }
  for (const row of activeBatches) {
    const bk = String(row.batchNo || '').trim().toLowerCase();
    const batchAvail = unpackedByBatch.get(bk) || 0;
    if (batchAvail <= EPS) {
      return `Batch ${row.batchNo} has 0 unpacked completed qty available (already packed or not yet completed).`;
    }
    if (Number(row.packingQty) > batchAvail + EPS) {
      return `Batch ${row.batchNo} packing qty (${roundQty(Number(row.packingQty))}) exceeds unpacked available qty (${batchAvail}).`;
    }
  }
  if (packingQty > effectiveUnpacked + EPS) {
    return `Packing Qty (${roundQty(packingQty)}) for ${cleanName} exceeds unpacked available stock (${effectiveUnpacked}).`;
  }

  const { passedReports, totalPassedQty, allowInwardPass } = computeFinalQcPassSummary(cleanName, qcRecords, items);
  const reqLabel = allowInwardPass
    ? 'Inward QC / Final Inspection'
    : 'Final Inspection / Hydro-Pneumatic';
  if (passedReports.length === 0 || totalPassedQty <= EPS) {
    return `QC Gate Blocked: No ${reqLabel} PASS report found for ${cleanName}.`;
  }
  const consumedQcQty = Math.max(alreadyPackedAll, alreadyDispatchedAll);
  const remainingQcPassQty = roundQty(Math.max(0, totalPassedQty - consumedQcQty));
  if (packingQty > remainingQcPassQty + EPS) {
    return `QC Gate Blocked: Packing Qty (${roundQty(packingQty)}) exceeds remaining ${reqLabel} PASS qty (${remainingQcPassQty} of ${totalPassedQty} passed) for ${cleanName}.`;
  }
  return null;
}

export function evaluateDeliveryChallanGate(params: {
  dcLines: Array<{ itemName: string; qty: number }>;
  items: ItemRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
  excludeDispatchId?: string;
  dcBatches?: ChallanBatchRow[];
  prcs?: PrcRecord[];
}): string[] {
  const { dcLines, items, qcRecords, dispatches, excludeDispatchId = '', dcBatches = [], prcs = [] } = params;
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

    const { passedReports, totalPassedQty, allowInwardPass } = computeFinalQcPassSummary(displayName, qcRecords, items);
    const reqLabel = allowInwardPass
      ? 'Inward QC / Final Inspection'
      : 'Final Inspection / Hydro-Pneumatic';
    if (passedReports.length === 0 || totalPassedQty <= EPS) {
      errors.push(
        `QC Gate Blocked: No ${reqLabel} PASS report found for ${displayName}.`
      );
    } else {
      const alreadyDispatched = computeConsumedQtyByItem(displayName, dispatches, 'DELIVERY_CHALLAN', excludeDispatchId);
      const remainingQcPass = roundQty(Math.max(0, totalPassedQty - alreadyDispatched));
      if (qty > remainingQcPass + EPS) {
        errors.push(
          `QC Gate Blocked: ${displayName} dispatch qty (${qty}) exceeds remaining ${reqLabel} PASS qty (${remainingQcPass} of ${totalPassedQty} passed).`
        );
      }
    }
  });

  const activeDcBatches = dcBatches.filter((b) => (Number(b.boxQty) || 0) > 0);
  if (activeDcBatches.length > 0 && prcs.length > 0) {
    const dispByBatch = computeDispatchedQtyByBatch(dispatches, excludeDispatchId);
    for (const row of activeDcBatches) {
      const bKey = String(row.batchNo || '').trim().toLowerCase();
      if (!bKey) continue;
      if (bKey.startsWith('so-')) {
        errors.push(`Batch "${row.batchNo}" is a synthetic SO placeholder; allocate a real PRC or FG Store batch.`);
        continue;
      }
      const matchedPrcs = prcs.filter(
        (p) =>
          (Number(p.completedQty) || 0) > 0 &&
          (String(p.batchNo || '').trim().toLowerCase() === bKey || String(p.prcNo || '').trim().toLowerCase() === bKey)
      );
      if (matchedPrcs.length > 0) {
        const completedSum = roundQty(matchedPrcs.reduce((s, p) => s + (Number(p.completedQty) || 0), 0));
        const usedByOtherDcs = dispByBatch[bKey] || 0;
        const remBatch = roundQty(Math.max(0, completedSum - usedByOtherDcs));
        if ((Number(row.boxQty) || 0) > remBatch + EPS) {
          errors.push(`Batch ${row.batchNo} dispatch qty (${row.boxQty}) exceeds remaining PRC completed qty (${remBatch}).`);
        }
      }
    }
  }

  return errors;
}

const PAYLOAD_FIELD_MAX_LENGTHS: Record<string, Record<string, number>> = {
  items: { imageThumb: 85000, bomSummary: 8000 },
  purchase_orders: { lineItemsText: 16000, termsText: 4000 },
  store_transactions: { lineItemsText: 16000 },
  prcs: { requiredMaterialsJson: 24000, processRouteJson: 12000 },
  qc_records: { detailsJson: 16000, reportImageThumb: 150000, photoProofDataUrl: 150000 },
  dispatches: { itemsJson: 24000, batchDetailsJson: 12000, photoProofDataUrl: 150000, boxDetailsText: 1500 },
  sales_docs: { itemsJson: 32000, termsAndConditions: 8000 },
  maintenance_downtime: { sparesJson: 8000 },
  finance_vouchers: { itemsJson: 32000, packingCratesJson: 16000 },
  bom_definitions: { bomLinesJson: 64000, workbenchJson: 64000 },
  qa_compliance_records: { photoProofDataUrl: 150000 },
  capa_records: { photoProofDataUrl: 150000 },
  company_info: { signatureImageDataUrl: 150000, stampImageDataUrl: 150000 },
};

const IMAGE_SIZE_KEYS = new Set([
  'photoProofDataUrl',
  'reportImageThumb',
  'imageThumb',
  'signatureImageDataUrl',
  'stampImageDataUrl',
]);

export function validatePayloadFieldSizes(
  collectionName: string,
  payload: Record<string, unknown>
): string | null {
  const limits = PAYLOAD_FIELD_MAX_LENGTHS[collectionName];
  if (!limits) return null;
  for (const [field, maxLen] of Object.entries(limits)) {
    const val = payload[field];
    if (typeof val === 'string' && val.length > maxLen) {
      if (IMAGE_SIZE_KEYS.has(field)) {
        return `Attached image (${field}) is too large (${val.length.toLocaleString()} chars, max ${maxLen.toLocaleString()}). Compress or upload a smaller image; record was not saved.`;
      }
      return `${field} data is too large (${val.length.toLocaleString()} chars, max ${maxLen.toLocaleString()}) and was not saved because truncating would corrupt records. Reduce items or split the document.`;
    }
  }
  return null;
}
