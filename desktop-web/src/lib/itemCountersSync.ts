import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseSalesLines } from './salesHelpers';
import type {
  DispatchRecord,
  ItemRecord,
  PrcRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../types/erp';

export interface ItemCountersSnapshot {
  poQty: number;
  wipQty: number;
  pendingQcQty: number;
  demandQty: number;
}

export interface ItemCountersInput {
  items: ItemRecord[];
  purchaseDocs: PurchaseDocRecord[];
  prcOrders: PrcRecord[];
  qcRecords: QcRecord[];
  salesDocs: SalesDocRecord[];
  dispatchRecords: DispatchRecord[];
  storeTxns: StoreTxnRecord[];
}

function norm(v?: string | null): string {
  return (v || '').trim().toLowerCase();
}

function round3(n: number): number {
  return Math.max(0, Number(n.toFixed(3)));
}

/**
 * Computes authoritative live poQty, wipQty, pendingQcQty, and demandQty per ItemRecord.id
 * across Purchase Indents/POs, Production PRCs, Quality Inward/FIR queues, and Sales Orders minus Delivery Challans.
 */
export function computeExpectedItemCounters(input: ItemCountersInput): Map<string, ItemCountersSnapshot> {
  const poMap = new Map<string, number>();
  const wipMap = new Map<string, number>();
  const qcMap = new Map<string, number>();
  const demandMap = new Map<string, number>();

  const add = (map: Map<string, number>, itemName: string | undefined, qty: number) => {
    const key = norm(itemName);
    if (!key || !Number.isFinite(qty) || qty <= 0) return;
    map.set(key, round3((map.get(key) || 0) + qty));
  };

  // 1. Open PO & Pending Purchase Indent Qty -> poQty
  for (const doc of input.purchaseDocs) {
    const isPendingIndent = doc.docType === 'INDENT' && doc.status === 'PENDING';
    const isOpenPo = doc.docType === 'PO' && (doc.status === 'PENDING' || doc.status === 'APPROVED');
    if (!isPendingIndent && !isOpenPo) continue;

    const lines = parsePurchaseLineItems(doc);
    if (lines.length > 0) {
      for (const ln of lines) {
        if (ln.shortClosed) continue;
        const open = Math.max(0, (Number(ln.qty) || 0) - (Number(ln.receiveQty) || 0));
        add(poMap, ln.itemName, open);
      }
    } else if (doc.itemName) {
      const open = Math.max(0, Number(doc.pendingQty ?? (Number(doc.orderQty) || 0) - (Number(doc.receiveQty) || 0)));
      add(poMap, doc.itemName, open);
    }
  }

  // 2. Open Production PRCs -> wipQty & base Final Inspection pendingQcQty
  const prcQcPendingByNo = new Map<string, { productName: string; prcPending: number; firOpen: number }>();
  for (const prc of input.prcOrders) {
    if (prc.status === 'PLANNING' || prc.status === 'IN_PROGRESS' || prc.status === 'ON_HOLD') {
      const openWip = Math.max(0, (Number(prc.qty) || 0) - (Number(prc.completedQty) || 0) - (Number(prc.rejectedQty) || 0));
      add(wipMap, prc.productName, openWip);
    }
    if (prc.status !== 'COMPLETED' && prc.status !== 'SHORT_CLOSED') {
      const pKey = norm(prc.prcNo);
      const pendingQc = Math.max(0, Number(prc.pendingQcQty) || 0);
      if (pKey) {
        prcQcPendingByNo.set(pKey, {
          productName: prc.productName,
          prcPending: pendingQc,
          firOpen: 0,
        });
      }
    }
  }

  // 3a. Open Final Inspection QC lots (de-duplicated against prc.pendingQcQty)
  const unlinkedFirByItem = new Map<string, number>();
  for (const q of input.qcRecords) {
    const mod = (q.qcModule || q.testCategory || '').toUpperCase();
    if (mod !== 'FINAL_INSPECTION') continue;
    const isOpen = (q.subStatus || '').toUpperCase() === 'INPROGRESS' || q.result === 'PENDING' || q.result === 'HOLD';
    if (!isOpen) continue;
    const rem = Math.max(0, (Number(q.inspectedQty) || 0) - (Number(q.acceptedQty) || 0) - (Number(q.rejectedQty) || 0));
    if (rem <= 0) continue;
    const pKey = norm(q.prcNo);
    const prcEntry = pKey ? prcQcPendingByNo.get(pKey) : undefined;
    if (prcEntry) {
      prcEntry.firOpen = round3(prcEntry.firOpen + rem);
    } else {
      add(unlinkedFirByItem, q.productName, rem);
    }
  }

  prcQcPendingByNo.forEach((entry) => {
    const effective = Math.max(entry.prcPending, entry.firOpen);
    if (effective > 0) add(qcMap, entry.productName, effective);
  });
  unlinkedFirByItem.forEach((qty, key) => {
    if (qty > 0) qcMap.set(key, round3((qcMap.get(key) || 0) + qty));
  });

  // 3b. Open Inward QC GRNs (Quarantined GRNs not yet verified/inspected)
  const inwardDoneGrns = new Set<string>();
  for (const q of input.qcRecords) {
    const mod = (q.qcModule || q.testCategory || '').toUpperCase();
    const resUpper = (q.result || '').toUpperCase();
    const subUpper = (q.subStatus || '').toUpperCase();
    const isDone = resUpper !== 'PENDING' && resUpper !== 'HOLD' && subUpper !== 'PENDING';
    if (mod === 'INWARD_QC' && q.refDocNo && isDone) inwardDoneGrns.add(norm(q.refDocNo));
  }
  for (const txn of input.storeTxns) {
    if (txn.txnType !== 'GRN') continue;
    const st = (txn.status || '').toUpperCase();
    if (st === 'VERIFIED' || st === 'INSPECTED' || st === 'QC_DONE' || st === 'COMPLETED' || inwardDoneGrns.has(norm(txn.docNo))) continue;
    let handledLines = false;
    if (txn.lineItemsText && txn.lineItemsText.trim().startsWith('[')) {
      try {
        const parsed = JSON.parse(txn.lineItemsText) as Array<{ itemName?: string; qty?: number }>;
        if (Array.isArray(parsed) && parsed.length > 0) {
          handledLines = true;
          for (const ln of parsed) {
            add(qcMap, ln.itemName, Number(ln.qty) || 0);
          }
        }
      } catch {
        handledLines = false;
      }
    }
    if (!handledLines && txn.itemName) {
      add(qcMap, txn.itemName, Number(txn.qty) || 0);
    }
  }

  // 3c. Open Outsource / Job-Work Vendor Inspection QC records
  for (const q of input.qcRecords) {
    const mod = (q.qcModule || q.testCategory || '').toUpperCase();
    if (mod !== 'VENDOR_INSPECTION') continue;
    if (q.result !== 'PENDING' && q.result !== 'HOLD') continue;
    const rem = Math.max(0, (Number(q.inspectedQty) || 0) - (Number(q.acceptedQty) || 0) - (Number(q.rejectedQty) || 0));
    if (rem > 0) add(qcMap, q.productName, rem);
  }

  // 4. Open Sales Order Demand minus Delivery Challans -> demandQty
  const dispatchedBySoItem = new Map<string, number>();
  for (const dc of input.dispatchRecords) {
    const dcSt = String(dc.status || '').toUpperCase();
    if (dc.recordType !== 'DELIVERY_CHALLAN' || !dc.soNo || dcSt === 'CANCELLED' || dcSt === 'PACKING') continue;
    const soKey = norm(dc.soNo);
    const lines = parseSalesLines(dc.itemsJson);
    if (lines.length > 0) {
      for (const ln of lines) {
        const key = `${soKey}::${norm(ln.itemName)}`;
        dispatchedBySoItem.set(key, round3((dispatchedBySoItem.get(key) || 0) + (Number(ln.qty) || 0)));
      }
    } else if (dc.productName) {
      const key = `${soKey}::${norm(dc.productName)}`;
      dispatchedBySoItem.set(key, round3((dispatchedBySoItem.get(key) || 0) + (Number(dc.totalQty) || 0)));
    }
  }

  for (const so of input.salesDocs) {
    if (so.docType !== 'SALES_ORDER') continue;
    if (so.status !== 'PENDING' && so.status !== 'APPROVED') continue;
    const soKey = norm(so.docNo);
    const orderedByItem = new Map<string, number>();
    for (const ln of parseSalesLines(so.itemsJson)) {
      const iKey = norm(ln.itemName);
      if (!iKey) continue;
      orderedByItem.set(iKey, round3((orderedByItem.get(iKey) || 0) + (Number(ln.qty) || 0)));
    }
    orderedByItem.forEach((orderedQty, iKey) => {
      const dispatchedQty = dispatchedBySoItem.get(`${soKey}::${iKey}`) || 0;
      const openDemand = Math.max(0, round3(orderedQty - dispatchedQty));
      if (openDemand > 0) {
        demandMap.set(iKey, round3((demandMap.get(iKey) || 0) + openDemand));
      }
    });
  }

  const result = new Map<string, ItemCountersSnapshot>();
  for (const it of input.items) {
    const key = norm(it.itemName);
    result.set(it.id, {
      poQty: poMap.get(key) || 0,
      wipQty: wipMap.get(key) || 0,
      pendingQcQty: qcMap.get(key) || 0,
      demandQty: demandMap.get(key) || 0,
    });
  }
  return result;
}

/**
 * Computes authoritative live stockQty per normalized itemName from all Store transactions,
 * completed Final Inspection QC lots (FG additions), and non-cancelled Delivery Challans (FG deductions).
 * Items with zero ledger movements evaluate to 0.000 rather than retaining stale stock.
 */
export function computeExpectedStockByItem(
  storeTxns: StoreTxnRecord[],
  qcRecords: QcRecord[] = [],
  dispatchRecords: DispatchRecord[] = []
): Map<string, number> {
  const map = new Map<string, number>();
  const add = (itemName: string | undefined, delta: number) => {
    const k = norm(itemName);
    if (!k || !Number.isFinite(delta) || delta === 0) return;
    map.set(k, Number(((map.get(k) || 0) + delta).toFixed(3)));
  };

  for (const txn of storeTxns) {
    if (txn.txnType === 'STORE_LOCATION') continue;
    if (txn.txnType === 'INSPECTION') {
      if ((txn.status || '').toUpperCase() === 'COMPLETED' && txn.itemName) {
        const hasLinkedGrnWithAccepted = storeTxns.some(
          (g) =>
            g.txnType === 'GRN' &&
            (norm(g.docNo) === norm(txn.challanInvNo) || g.id === txn.id) &&
            (Number(g.acceptedQty) || 0) > 0
        );
        const nonOk = Math.max(
          0,
          (Number(txn.rejectedQty) || 0) + (Number(txn.missedQty) || 0) + (Number(txn.scrapQty) || 0)
        );
        if (!hasLinkedGrnWithAccepted && nonOk > 0) {
          add(txn.itemName, -nonOk);
        }
      }
      continue;
    }

    let handledLines = false;
    let remainingRet =
      txn.txnType === 'OUT_CHALLAN' || txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE'
        ? Math.max(0, Number(txn.returnQty) || 0)
        : 0;

    const isGrnInspectionSplit =
      txn.txnType === 'GRN' &&
      (Number(txn.acceptedQty || 0) > 0 ||
        Number(txn.rejectedQty || 0) > 0 ||
        Number(txn.missedQty || 0) > 0 ||
        Number(txn.scrapQty || 0) > 0);

    if (txn.lineItemsText && txn.lineItemsText.trim().startsWith('[')) {
      try {
        const lines = JSON.parse(txn.lineItemsText) as Array<{ itemName?: string; qty?: number }>;
        if (Array.isArray(lines) && lines.length > 0) {
          handledLines = true;
          const totalGrnLineQty =
            txn.txnType === 'GRN'
              ? lines.reduce((sum, l) => sum + Math.max(0, Number(l.qty) || 0), 0)
              : 0;
          for (const ln of lines) {
            const q = Number(ln.qty) || 0;
            const retHere =
              txn.txnType === 'OUT_CHALLAN' || txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE'
                ? Math.min(q, remainingRet)
                : 0;
            if (retHere > 0) remainingRet = Math.max(0, remainingRet - retHere);

            if (txn.txnType === 'OPENING_STOCK') {
              add(ln.itemName, q);
            } else if (txn.txnType === 'GRN') {
              const isQuarantined = (txn.status || '').toUpperCase() === 'PENDING' && Number(txn.acceptedQty || 0) <= 0;
              if (!isQuarantined) {
                let eff = q;
                if (isGrnInspectionSplit) {
                  if (lines.length === 1) {
                    eff = Number(txn.acceptedQty || 0);
                  } else if (totalGrnLineQty > 0) {
                    const ratio = Math.min(1, Math.max(0, Number(txn.acceptedQty || 0) / totalGrnLineQty));
                    eff = round3(q * ratio);
                  } else {
                    eff = 0;
                  }
                }
                add(ln.itemName, eff);
              }
            } else if (txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE' || txn.txnType === 'OUT_CHALLAN') {
              const stUp = String(txn.status || '').toUpperCase();
              if (stUp !== 'PENDING' && stUp !== 'PENDING_APPROVAL' && stUp !== 'REJECTED' && stUp !== 'CANCELLED' && stUp !== 'REVERSED') {
                add(ln.itemName, -Math.max(0, q - retHere));
              }
            } else if (txn.txnType === 'MANUAL_REJECTION') {
              add(ln.itemName, -q);
            } else if (txn.txnType === 'STOCK_VERIFICATION') {
              const stUpper = (txn.status || '').toUpperCase();
              if (stUpper === 'APPROVED' || stUpper === 'VERIFIED' || stUpper === 'COMPLETED') {
                add(ln.itemName, q - (Number(txn.stockBefore) || 0));
              }
            } else if (txn.txnType === 'STOCK_ADJUSTMENT') {
              add(ln.itemName, q);
            }
          }
        }
      } catch {
        handledLines = false;
      }
    }

    if (!handledLines && txn.itemName) {
      const q = Number(txn.qty) || 0;
      const ret = Number(txn.returnQty) || 0;
      if (txn.txnType === 'OPENING_STOCK') {
        add(txn.itemName, q);
      } else if (txn.txnType === 'GRN') {
        const isQuarantined = (txn.status || '').toUpperCase() === 'PENDING' && Number(txn.acceptedQty || 0) <= 0;
        if (!isQuarantined) {
          add(txn.itemName, isGrnInspectionSplit ? Number(txn.acceptedQty || 0) : q);
        }
      } else if (txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE' || txn.txnType === 'OUT_CHALLAN') {
        const stUp = String(txn.status || '').toUpperCase();
        if (stUp !== 'PENDING' && stUp !== 'PENDING_APPROVAL' && stUp !== 'REJECTED' && stUp !== 'CANCELLED' && stUp !== 'REVERSED') {
          add(txn.itemName, -Math.max(0, q - ret));
        }
      } else if (txn.txnType === 'MANUAL_REJECTION') {
        add(txn.itemName, -q);
      } else if (txn.txnType === 'STOCK_VERIFICATION') {
        const stUpper = (txn.status || '').toUpperCase();
        if (stUpper === 'APPROVED' || stUpper === 'VERIFIED' || stUpper === 'COMPLETED') {
          const physical = Number(txn.acceptedQty || 0) > 0 ? Number(txn.acceptedQty) : q;
          add(txn.itemName, physical - (Number(txn.stockBefore) || 0));
        }
      } else if (txn.txnType === 'STOCK_ADJUSTMENT') {
        add(txn.itemName, q);
      }
    }
  }

  for (const qc of qcRecords) {
    const mod = (qc.qcModule || qc.testCategory || '').toUpperCase();
    if (mod !== 'FINAL_INSPECTION') continue;
    if ((qc.subStatus || '').toUpperCase() !== 'COMPLETED') continue;
    const acc = Number(qc.acceptedQty) || 0;
    if (acc > 0 && qc.productName) {
      add(qc.productName, acc);
    }
  }

  for (const dc of dispatchRecords) {
    const dcSt = String(dc.status || '').toUpperCase();
    if (dc.recordType !== 'DELIVERY_CHALLAN' || dcSt === 'CANCELLED' || dcSt === 'PACKING') continue;
    const lines = parseSalesLines(dc.itemsJson);
    if (lines.length > 0) {
      for (const ln of lines) {
        const q = Number(ln.qty) || 0;
        if (ln.itemName && q > 0) add(ln.itemName, -q);
      }
    } else if (dc.productName && (Number(dc.totalQty) || 0) > 0) {
      add(dc.productName, -(Number(dc.totalQty) || 0));
    }
  }

  const clamped = new Map<string, number>();
  map.forEach((v, k) => {
    clamped.set(k, round3(Math.max(0, v)));
  });
  return clamped;
}

/**
 * Evaluates all Sales Orders against linked Delivery Challans and returns SOs whose status should be COMPLETED or APPROVED.
 */
export function evaluateSalesOrderCompletionUpdates(
  salesDocs: SalesDocRecord[],
  dispatchRecords: DispatchRecord[]
): Array<{ so: SalesDocRecord; nextStatus: SalesDocRecord['status'] }> {
  const dispatchedBySoItem = new Map<string, number>();
  const dispatchedTotalBySo = new Map<string, number>();

  for (const dc of dispatchRecords) {
    const dcSt = String(dc.status || '').toUpperCase();
    if (dc.recordType !== 'DELIVERY_CHALLAN' || !dc.soNo || dcSt === 'CANCELLED' || dcSt === 'PACKING') continue;
    const soKey = norm(dc.soNo);
    const lines = parseSalesLines(dc.itemsJson);
    if (lines.length > 0) {
      for (const ln of lines) {
        const q = Number(ln.qty) || 0;
        const k = `${soKey}::${norm(ln.itemName)}`;
        dispatchedBySoItem.set(k, round3((dispatchedBySoItem.get(k) || 0) + q));
        dispatchedTotalBySo.set(soKey, round3((dispatchedTotalBySo.get(soKey) || 0) + q));
      }
    } else if ((Number(dc.totalQty) || 0) > 0) {
      const q = Number(dc.totalQty) || 0;
      dispatchedTotalBySo.set(soKey, round3((dispatchedTotalBySo.get(soKey) || 0) + q));
      if (dc.productName) {
        const k = `${soKey}::${norm(dc.productName)}`;
        dispatchedBySoItem.set(k, round3((dispatchedBySoItem.get(k) || 0) + q));
      }
    }
  }

  const updates: Array<{ so: SalesDocRecord; nextStatus: SalesDocRecord['status'] }> = [];
  for (const so of salesDocs) {
    if (so.docType !== 'SALES_ORDER' || so.status === 'SHORT_CLOSED' || so.status === 'CANCELLED') continue;
    const lines = parseSalesLines(so.itemsJson);
    if (lines.length === 0) continue;
    const soKey = norm(so.docNo);
    const anyDispatch = (dispatchedTotalBySo.get(soKey) || 0) > 0;
    const orderedByItem = new Map<string, number>();
    for (const ln of lines) {
      const iKey = norm(ln.itemName);
      if (!iKey) continue;
      orderedByItem.set(iKey, round3((orderedByItem.get(iKey) || 0) + (Number(ln.qty) || 0)));
    }
    if (orderedByItem.size === 0) continue;

    let allLinesFulfilled = true;
    orderedByItem.forEach((orderedQty, iKey) => {
      const disp = dispatchedBySoItem.get(`${soKey}::${iKey}`) || 0;
      if (disp + 0.001 < orderedQty) {
        allLinesFulfilled = false;
      }
    });

    if (allLinesFulfilled && so.status !== 'COMPLETED') {
      updates.push({ so, nextStatus: 'COMPLETED' });
    } else if (!allLinesFulfilled && so.status === 'COMPLETED') {
      updates.push({ so, nextStatus: 'APPROVED' });
    }
  }
  return updates;
}
