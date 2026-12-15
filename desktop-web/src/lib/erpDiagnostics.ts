import { parsePurchaseLineItems, serializePurchaseLineItems } from '../data/purchaseCatalog';
import { computeExpectedItemCounters, evaluateSalesOrderCompletionUpdates } from './itemCountersSync';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type DiagnosticIssue,
  type DispatchRecord,
  type ItemRecord,
  type OutsourceChallanRecord,
  type PartyRecord,
  type PrcRecord,
  type PurchaseDocRecord,
  type QcRecord,
  type SalesDocRecord,
  type StoreTxnRecord,
} from '../types/erp';

export interface DiagnosticsInput {
  items: ItemRecord[];
  parties: PartyRecord[];
  configMasters: ConfigMasterRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords?: QcRecord[];
  salesDocs?: SalesDocRecord[];
  dispatchRecords?: DispatchRecord[];
}

function norm(v?: string | null): string {
  return (v || '').trim().toLowerCase();
}

/**
 * Computes net expected ledger stock change per normalized item name from all Store transactions.
 */
function computeLedgerStockByItem(storeTxns: StoreTxnRecord[]): Map<string, number> {
  const map = new Map<string, number>();
  const add = (itemName: string | undefined, delta: number) => {
    const k = norm(itemName);
    if (!k) return;
    map.set(k, Number(((map.get(k) || 0) + delta).toFixed(3)));
  };

  for (const txn of storeTxns) {
    if (txn.txnType === 'STORE_LOCATION') continue;
    let handledLines = false;
    if (txn.lineItemsText && txn.lineItemsText.trim().startsWith('[')) {
      try {
        const lines = JSON.parse(txn.lineItemsText) as Array<{ itemName?: string; qty?: number }>;
        if (Array.isArray(lines) && lines.length > 0) {
          handledLines = true;
          for (const ln of lines) {
            const q = Number(ln.qty) || 0;
            if (txn.txnType === 'OPENING_STOCK') add(ln.itemName, q);
            else if (txn.txnType === 'GRN') {
              const isQuarantined = (txn.status || '').toUpperCase() === 'PENDING' && Number(txn.acceptedQty || 0) <= 0;
              if (!isQuarantined) {
                const eff = lines.length === 1 && Number(txn.acceptedQty || 0) > 0 ? Number(txn.acceptedQty) : q;
                add(ln.itemName, eff);
              }
            } else if (txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE' || txn.txnType === 'MANUAL_REJECTION' || txn.txnType === 'OUT_CHALLAN') {
              const ret = Number(txn.returnQty) || 0;
              add(ln.itemName, -(Math.max(0, q - ret)));
            }
          }
        }
      } catch {
        handledLines = false;
      }
    }
    if (!handledLines) {
      const q = Number(txn.qty) || 0;
      const ret = Number(txn.returnQty) || 0;
      if (txn.txnType === 'OPENING_STOCK') add(txn.itemName, q);
      else if (txn.txnType === 'GRN') {
        const isQuarantined = (txn.status || '').toUpperCase() === 'PENDING' && Number(txn.acceptedQty || 0) <= 0;
        if (!isQuarantined) {
          add(txn.itemName, Number(txn.acceptedQty || 0) > 0 ? Number(txn.acceptedQty) : q);
        }
      } else if (txn.txnType === 'RM_ISSUE' || txn.txnType === 'TOOL_ISSUE' || txn.txnType === 'MANUAL_REJECTION' || txn.txnType === 'OUT_CHALLAN') {
        add(txn.itemName, -(Math.max(0, q - ret)));
      } else if (txn.txnType === 'STOCK_VERIFICATION' && typeof txn.acceptedQty === 'number' && txn.acceptedQty > 0) {
        // physical verification snapshot
        map.set(norm(txn.itemName), Number(txn.acceptedQty.toFixed(3)));
      }
    }
  }
  return map;
}

export function scanErpHealth(input: DiagnosticsInput): DiagnosticIssue[] {
  const issues: DiagnosticIssue[] = [];

  // 1. Purchase Order receiveQty / pendingQty / status desync vs Store GRNs
  const grns = input.storeTxns.filter((s) => s.txnType === 'GRN' && s.poNo);
  for (const po of input.purchaseDocs) {
    if (po.docType !== 'PO') continue;
    const poGrns = grns.filter((g) => norm(g.poNo) === norm(po.docNo));
    if (poGrns.length === 0) {
      // Still verify internal pending math consistency
      const expectedPending = Math.max(0, Number(((po.orderQty || 0) - (po.receiveQty || 0)).toFixed(3)));
      if (Math.abs((po.pendingQty || 0) - expectedPending) > 0.01) {
        issues.push({
          id: `po-math-${po.id}`,
          severity: 'WARNING',
          category: 'PURCHASE_SYNC',
          title: `PO Pending Qty mismatch on ${po.docNo}`,
          description: `Order ${po.orderQty} - Received ${po.receiveQty} does not match stored Pending ${po.pendingQty}.`,
          beforeSummary: `Pending: ${po.pendingQty}, Status: ${po.status}`,
          afterSummary: `Pending: ${expectedPending}`,
          autoFixable: true,
          patches: [
            {
              collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
              docId: po.id,
              docRef: po.docNo,
              fields: { pendingQty: expectedPending },
              previousFields: { pendingQty: po.pendingQty },
            },
          ],
        });
      }
      continue;
    }

    const lines = parsePurchaseLineItems(po);
    const recvByItem = new Map<string, number>();
    let totalGrnQty = 0;
    for (const g of poGrns) {
      let parsedGrn = false;
      if (g.lineItemsText && g.lineItemsText.trim().startsWith('[')) {
        try {
          const gl = JSON.parse(g.lineItemsText) as Array<{ itemName?: string; qty?: number }>;
          if (Array.isArray(gl) && gl.length > 0) {
            parsedGrn = true;
            for (const line of gl) {
              const q = Number(line.qty) || 0;
              totalGrnQty += q;
              const k = norm(line.itemName);
              recvByItem.set(k, (recvByItem.get(k) || 0) + q);
            }
          }
        } catch {
          parsedGrn = false;
        }
      }
      if (!parsedGrn) {
        const q = Number(g.qty) || 0;
        totalGrnQty += q;
        const k = norm(g.itemName);
        recvByItem.set(k, (recvByItem.get(k) || 0) + q);
      }
    }

    const updatedLines = lines.map((ln) => ({
      ...ln,
      receiveQty: Number((recvByItem.get(norm(ln.itemName)) ?? ln.receiveQty ?? 0).toFixed(3)),
    }));
    const expectedOrder = updatedLines.length
      ? updatedLines.reduce((s, l) => s + (Number(l.qty) || 0), 0)
      : Number(po.orderQty) || 0;
    const expectedRecv = Number(
      (updatedLines.length
        ? updatedLines.reduce((s, l) => s + (Number(l.receiveQty) || 0), 0)
        : totalGrnQty
      ).toFixed(3)
    );
    const expectedPending = Math.max(0, Number((expectedOrder - expectedRecv).toFixed(3)));
    const expectedStatus =
      expectedPending <= 0.001 && expectedOrder > 0
        ? 'COMPLETED'
        : po.status === 'COMPLETED' && expectedPending > 0.001
          ? 'PENDING'
          : po.status;

    if (
      Math.abs((po.receiveQty || 0) - expectedRecv) > 0.01 ||
      Math.abs((po.pendingQty || 0) - expectedPending) > 0.01 ||
      po.status !== expectedStatus
    ) {
      issues.push({
        id: `po-grn-sync-${po.id}`,
        severity: 'CRITICAL',
        category: 'PURCHASE_SYNC',
        title: `PO ${po.docNo} out of sync with ${poGrns.length} GRN(s)`,
        description: `Store GRNs total ${expectedRecv}, while PO shows Received ${po.receiveQty} and Pending ${po.pendingQty}.`,
        beforeSummary: `Recv: ${po.receiveQty}, Pend: ${po.pendingQty}, Status: ${po.status}`,
        afterSummary: `Recv: ${expectedRecv}, Pend: ${expectedPending}, Status: ${expectedStatus}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
            docId: po.id,
            docRef: po.docNo,
            fields: {
              receiveQty: expectedRecv,
              pendingQty: expectedPending,
              status: expectedStatus,
              lineItemsText: serializePurchaseLineItems(updatedLines),
            },
            previousFields: {
              receiveQty: po.receiveQty,
              pendingQty: po.pendingQty,
              status: po.status,
              lineItemsText: po.lineItemsText,
            },
          },
        ],
      });
    }
  }

  // 2. Store Ledger vs Item.stockQty drift (only flag items that actually have Store ledger entries)
  const ledgerMap = computeLedgerStockByItem(input.storeTxns);
  for (const item of input.items) {
    const ledgerVal = ledgerMap.get(norm(item.itemName));
    if (ledgerVal === undefined) continue;
    const safeLedger = Math.max(0, Number(ledgerVal.toFixed(3)));
    if (Math.abs((item.stockQty || 0) - safeLedger) > 0.01) {
      issues.push({
        id: `stock-drift-${item.id}`,
        severity: 'CRITICAL',
        category: 'STOCK_LEDGER',
        title: `Stock mismatch: ${item.itemName}`,
        description: `Item Master shows ${item.stockQty} ${item.uom}, but Store Transactions net to ${safeLedger} ${item.uom}.`,
        beforeSummary: `stockQty: ${item.stockQty} ${item.uom}`,
        afterSummary: `stockQty: ${safeLedger} ${item.uom}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.ITEMS,
            docId: item.id,
            docRef: item.itemCode || item.itemName,
            fields: { stockQty: safeLedger },
            previousFields: { stockQty: item.stockQty },
          },
        ],
      });
    }
  }

  // 3. PRC completedQty / status consistency & clamping
  for (const prc of input.prcOrders) {
    const clampedCompleted = Math.min(Math.max(0, Number(prc.completedQty) || 0), Math.max(0, Number(prc.qty) || 0));
    const expectedStatus =
      prc.qty > 0 && clampedCompleted >= prc.qty && prc.status !== 'SHORT_CLOSED'
        ? 'COMPLETED'
        : prc.status === 'COMPLETED' && clampedCompleted < prc.qty
          ? 'IN_PROGRESS'
          : prc.status;
    if (Math.abs((prc.completedQty || 0) - clampedCompleted) > 0.01 || prc.status !== expectedStatus) {
      issues.push({
        id: `prc-math-${prc.id}`,
        severity: 'WARNING',
        category: 'PRC_MATH',
        title: `PRC ${prc.prcNo} status/quantity mismatch`,
        description: `Order Qty ${prc.qty}, Completed ${prc.completedQty}, Status ${prc.status} are inconsistent.`,
        beforeSummary: `Completed: ${prc.completedQty}, Status: ${prc.status}`,
        afterSummary: `Completed: ${clampedCompleted}, Status: ${expectedStatus}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.PRCS,
            docId: prc.id,
            docRef: prc.prcNo,
            fields: { completedQty: clampedCompleted, status: expectedStatus },
            previousFields: { completedQty: prc.completedQty, status: prc.status },
          },
        ],
      });
    }
  }

  // 4. Outsource Challan pendingQty & status sync
  for (const oc of input.outsourceChallans) {
    const done = (Number(oc.okQty) || 0) + (Number(oc.rejQty) || 0) + (Number(oc.wpReturnQty) || 0);
    const expectedPending = Math.max(0, Number(((Number(oc.challanQty) || 0) - done).toFixed(3)));
    const expectedStatus: OutsourceChallanRecord['status'] = expectedPending <= 0.001 && oc.challanQty > 0 ? 'COMPLETED' : 'PENDING';
    if (Math.abs((oc.pendingQty || 0) - expectedPending) > 0.01 || oc.status !== expectedStatus) {
      issues.push({
        id: `oc-math-${oc.id}`,
        severity: 'WARNING',
        category: 'PRC_MATH',
        title: `Outsource Challan ${oc.challanNo} balance mismatch`,
        description: `Sent ${oc.challanQty}, Returned ${done} -> Pending should be ${expectedPending} (${expectedStatus}).`,
        beforeSummary: `Pending: ${oc.pendingQty}, Status: ${oc.status}`,
        afterSummary: `Pending: ${expectedPending}, Status: ${expectedStatus}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            docId: oc.id,
            docRef: oc.challanNo,
            fields: { pendingQty: expectedPending, status: expectedStatus },
            previousFields: { pendingQty: oc.pendingQty, status: oc.status },
          },
        ],
      });
    }
  }

  // 5. Broken references (PRCs pointing to missing Product, Items pointing to missing Material Grade, etc.)
  const itemNames = new Set(input.items.map((i) => norm(i.itemName)));
  const gradeNames = new Set(
    input.configMasters.filter((c) => c.masterType === 'MATERIAL_GRADE').map((c) => norm(c.name))
  );
  const gradeCodes = new Set(
    input.configMasters.filter((c) => c.masterType === 'MATERIAL_GRADE').map((c) => norm(c.code))
  );

  for (const it of input.items) {
    if (it.materialGrade && !gradeNames.has(norm(it.materialGrade)) && !gradeCodes.has(norm(it.materialGrade))) {
      issues.push({
        id: `missing-grade-${it.id}`,
        severity: 'INFO',
        category: 'BROKEN_LINK',
        title: `Unregistered Material Grade on ${it.itemName}`,
        description: `Material Grade "${it.materialGrade}" does not exist in Material Grade master. Add it to maintain traceability.`,
        beforeSummary: `materialGrade: "${it.materialGrade}" (missing in Config)`,
        afterSummary: 'Add Material Grade in Item Master -> Material Grade',
        autoFixable: false,
        patches: [],
      });
    }
  }

  for (const prc of input.prcOrders) {
    if (prc.productName && !itemNames.has(norm(prc.productName))) {
      issues.push({
        id: `orphan-prc-item-${prc.id}`,
        severity: 'WARNING',
        category: 'BROKEN_LINK',
        title: `PRC ${prc.prcNo} builds unlisted item`,
        description: `Product "${prc.productName}" is not in Item Master yet.`,
        beforeSummary: `productName: "${prc.productName}"`,
        afterSummary: 'Add product in Item Master to enable automatic FG stock & BOM tracking',
        autoFixable: false,
        patches: [],
      });
    }
  }

  // 6. Duplicate Document Numbers in Store / Purchase / PRCs
  const seenStoreDocs = new Map<string, number>();
  for (const s of input.storeTxns) {
    const k = `${s.txnType}::${norm(s.docNo)}`;
    seenStoreDocs.set(k, (seenStoreDocs.get(k) || 0) + 1);
  }
  seenStoreDocs.forEach((cnt, key) => {
    if (cnt > 1) {
      const [txnType, docNo] = key.split('::');
      issues.push({
        id: `dup-store-${key}`,
        severity: 'WARNING',
        category: 'DOC_NUMBERING',
        title: `Duplicate Store Doc No: ${docNo.toUpperCase()}`,
        description: `${cnt} ${txnType} records share the same document number "${docNo.toUpperCase()}".`,
        beforeSummary: `${cnt} records with ${docNo.toUpperCase()}`,
        afterSummary: 'Re-number duplicate entries or keep a single verified entry',
        autoFixable: false,
        patches: [],
      });
    }
  });

  // 7. Duplicate Item Names or Item Codes
  const seenItemCodes = new Map<string, ItemRecord[]>();
  for (const it of input.items) {
    if (!it.itemCode?.trim()) continue;
    const k = norm(it.itemCode);
    const list = seenItemCodes.get(k) || [];
    list.push(it);
    seenItemCodes.set(k, list);
  }
  seenItemCodes.forEach((list, code) => {
    if (list.length > 1) {
      issues.push({
        id: `dup-itemcode-${code}`,
        severity: 'WARNING',
        category: 'DUPLICATE_MASTER',
        title: `Duplicate Item Code "${code.toUpperCase()}" (${list.length} items)`,
        description: `Shared by: ${list.map((i) => i.itemName).join(', ')}`,
        beforeSummary: `${list.length} items using code ${code.toUpperCase()}`,
        afterSummary: 'Assign unique item codes in Item Master',
        autoFixable: false,
        patches: [],
      });
    }
  });

  // 8. Reconcile Item Master poQty, wipQty, pendingQcQty & demandQty against live orders/PRCs/QC/DCs
  if (input.qcRecords || input.salesDocs || input.dispatchRecords || input.purchaseDocs.length > 0 || input.prcOrders.length > 0) {
    const expectedCounters = computeExpectedItemCounters({
      items: input.items,
      purchaseDocs: input.purchaseDocs,
      prcOrders: input.prcOrders,
      qcRecords: input.qcRecords || [],
      salesDocs: input.salesDocs || [],
      dispatchRecords: input.dispatchRecords || [],
      storeTxns: input.storeTxns,
    });
    for (const it of input.items) {
      const exp = expectedCounters.get(it.id);
      if (!exp) continue;
      const changed: Record<string, unknown> = {};
      const prev: Record<string, unknown> = {};
      if (Math.abs((it.poQty || 0) - exp.poQty) > 0.01) {
        changed.poQty = exp.poQty;
        prev.poQty = it.poQty || 0;
      }
      if (Math.abs((it.wipQty || 0) - exp.wipQty) > 0.01) {
        changed.wipQty = exp.wipQty;
        prev.wipQty = it.wipQty || 0;
      }
      if (Math.abs((it.pendingQcQty || 0) - exp.pendingQcQty) > 0.01) {
        changed.pendingQcQty = exp.pendingQcQty;
        prev.pendingQcQty = it.pendingQcQty || 0;
      }
      if (Math.abs((it.demandQty || 0) - exp.demandQty) > 0.01) {
        changed.demandQty = exp.demandQty;
        prev.demandQty = it.demandQty || 0;
      }
      if (Object.keys(changed).length > 0) {
        issues.push({
          id: `item-counters-${it.id}`,
          severity: 'WARNING',
          category: 'STOCK_LEDGER',
          title: `Operational counter sync: ${it.itemName}`,
          description: `PO/WIP/QC/Demand counters on ${it.itemName} differ from live Purchase, Production, Quality & Sales documents.`,
          beforeSummary: `PO:${it.poQty || 0}, WIP:${it.wipQty || 0}, QC:${it.pendingQcQty || 0}, Demand:${it.demandQty || 0}`,
          afterSummary: `PO:${exp.poQty}, WIP:${exp.wipQty}, QC:${exp.pendingQcQty}, Demand:${exp.demandQty}`,
          autoFixable: true,
          patches: [
            {
              collectionName: FIRESTORE_COLLECTIONS.ITEMS,
              docId: it.id,
              docRef: it.itemCode || it.itemName,
              fields: changed,
              previousFields: prev,
            },
          ],
        });
      }
    }
  }

  // 9. Sales Order completion sync vs Delivery Challans
  if (input.salesDocs && input.dispatchRecords) {
    const soUpdates = evaluateSalesOrderCompletionUpdates(input.salesDocs, input.dispatchRecords);
    for (const { so, nextStatus } of soUpdates) {
      issues.push({
        id: `so-dc-sync-${so.id}`,
        severity: 'WARNING',
        category: 'PURCHASE_SYNC',
        title: `Sales Order ${so.docNo} status out of sync with Dispatch`,
        description: `Delivery Challans indicate ${so.docNo} should be marked ${nextStatus}.`,
        beforeSummary: `Status: ${so.status}`,
        afterSummary: `Status: ${nextStatus}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.SALES_DOCS,
            docId: so.id,
            docRef: so.docNo,
            fields: { status: nextStatus },
            previousFields: { status: so.status },
          },
        ],
      });
    }
  }

  // 10. Legacy Final Inspection records missing qcModule or subStatus
  for (const q of input.qcRecords || []) {
    if (q.testCategory === 'FINAL_INSPECTION' && (!q.qcModule || !q.subStatus)) {
      const nextSubStatus = q.result === 'PASS' || q.result === 'FAIL' ? 'COMPLETED' : 'INPROGRESS';
      const nextResult = q.result === 'HOLD' && !q.subStatus ? 'PENDING' : q.result;
      issues.push({
        id: `qc-fir-norm-${q.id}`,
        severity: 'WARNING',
        category: 'PRC_MATH',
        title: `Normalize legacy FIR record ${q.reportNo}`,
        description: `Final Inspection QC doc ${q.reportNo} is missing qcModule/subStatus metadata for FIR tabs.`,
        beforeSummary: `qcModule:${q.qcModule || '-'}, subStatus:${q.subStatus || '-'}, result:${q.result}`,
        afterSummary: `qcModule:FINAL_INSPECTION, subStatus:${nextSubStatus}, result:${nextResult}`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
            docId: q.id,
            docRef: q.reportNo,
            fields: { qcModule: 'FINAL_INSPECTION', subStatus: nextSubStatus, result: nextResult },
            previousFields: { qcModule: q.qcModule || '', subStatus: q.subStatus || '', result: q.result },
          },
        ],
      });
    }
  }

  // 11. Normalize Purchase feasible values to YES / NO for cross-platform Android <-> PC sync safety
  for (const doc of input.purchaseDocs) {
    const raw = typeof doc.feasible === 'string' ? doc.feasible.trim().toUpperCase() : String(doc.feasible ?? '');
    if (raw !== 'YES' && raw !== 'NO') {
      const normalized = raw === 'FALSE' || raw === '0' || raw === 'NO' ? 'NO' : 'YES';
      issues.push({
        id: `purchase-feasible-norm-${doc.id}`,
        severity: 'WARNING',
        category: 'PURCHASE_SYNC',
        title: `Normalize feasible flag on ${doc.docNo}`,
        description: `Purchase document ${doc.docNo} has legacy feasible value "${raw}". Standardizing to "${normalized}" prevents cross-device sync mismatch.`,
        beforeSummary: `feasible: ${JSON.stringify(doc.feasible)}`,
        afterSummary: `feasible: "${normalized}"`,
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
            docId: doc.id,
            docRef: doc.docNo,
            fields: { feasible: normalized },
            previousFields: { feasible: doc.feasible },
          },
        ],
      });
    }
  }

  // 12. Strict QC Quarantine Queue summary for GRNs awaiting Inward QC
  const quarantinedGrns = input.storeTxns.filter(
    (s) => s.txnType === 'GRN' && (s.status || '').toUpperCase() === 'PENDING'
  );
  if (quarantinedGrns.length > 0) {
    issues.push({
      id: 'qc-quarantine-pending-grns',
      severity: 'INFO',
      category: 'STOCK_LEDGER',
      title: `${quarantinedGrns.length} GRN(s) awaiting Inward QC release`,
      description: `GRNs in Strict QC Quarantine: ${quarantinedGrns
        .slice(0, 5)
        .map((g) => g.docNo)
        .join(', ')}. Complete Inward QC to release stock into usable Store inventory.`,
      beforeSummary: `${quarantinedGrns.length} PENDING GRN(s) held in QC`,
      afterSummary: 'Inspect in Quality -> Inward QC',
      autoFixable: false,
      patches: [],
    });
  }

  return issues;
}
