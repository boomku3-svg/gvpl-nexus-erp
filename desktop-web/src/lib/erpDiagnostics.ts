import { parsePurchaseLineItems, serializePurchaseLineItems } from '../data/purchaseCatalog';
import {
  computeExpectedItemCounters,
  computeExpectedStockByItem,
  evaluateSalesOrderCompletionUpdates,
} from './itemCountersSync';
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

export function collectionToModuleKey(collectionName: string): string | null {
  switch ((collectionName || '').trim().toLowerCase()) {
    case 'purchase_orders':
    case 'vendor_rates':
      return 'purchase';
    case 'items':
    case 'bom_definitions':
      return 'item_master';
    case 'parties':
      return 'account_master';
    case 'store_transactions':
    case 'gate_audit':
    case 'gate_and_audit_records':
      return 'store';
    case 'prcs':
    case 'outsource_challans':
    case 'process_logs':
    case 'tool_assets':
    case 'tooling_assets':
      return 'production';
    case 'qc_records':
    case 'qa_compliance':
    case 'qa_compliance_records':
    case 'capa_records':
    case 'valve_serials':
    case 'ibr_mtcs':
    case 'ibr_logs':
    case 'ibr_moves':
    case 'ibr_orders':
      return 'quality';
    case 'machine_downtime':
      return 'maintenance';
    case 'sales_docs':
    case 'dispatches':
    case 'crm_service':
    case 'crm_and_service_records':
      return 'sales';
    case 'payroll_records':
    case 'finance_vouchers':
    case 'shift_attendance':
    case 'factory_expenses':
    case 'banking_compliance':
    case 'banking_compliance_records':
      return 'finance_payroll';
    default:
      return null;
  }
}

export function sanitizePatchFields(fields: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(fields || {})) {
    if (k === 'id' || k === 'createdAt' || k === 'createdBy') continue;
    if (v === undefined) continue;
    out[k] = v;
  }
  return out;
}

export function canApplyDiagnosticIssue(
  issue: DiagnosticIssue,
  isAdmin: boolean,
  canWrite: boolean,
  canWriteModule: (moduleKey: string) => boolean,
  canModifyModule?: (moduleKey: string) => boolean
): boolean {
  if (isAdmin) return true;
  if (!canWrite || issue.patches.length === 0) return false;
  const permCheck = canModifyModule ?? canWriteModule;
  return issue.patches.every((p) => {
    const col = (p.collectionName || '').trim().toLowerCase();
    if (col === 'process_logs') return false;
    const mod = collectionToModuleKey(col);
    return mod !== null && permCheck(mod);
  });
}

export function normalizeFeasibleStrict(raw: unknown): 'YES' | 'NO' {
  const cleaned = String(raw ?? '').trim().toLowerCase();
  if (cleaned === 'false' || cleaned === '0' || cleaned === 'no' || cleaned === 'n' || cleaned === 'not_feasible') {
    return 'NO';
  }
  return 'YES';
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

    let hasNamedGrnItems = false;
    recvByItem.forEach((_, k) => {
      if (k.trim()) hasNamedGrnItems = true;
    });
    const updatedLines = lines.map((ln) => ({
      ...ln,
      receiveQty: Number(
        (hasNamedGrnItems ? (recvByItem.get(norm(ln.itemName)) ?? 0) : (ln.receiveQty ?? 0)).toFixed(3)
      ),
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

  // 2. Authoritative Ledger (Store + FIR + Delivery Challan) vs Item.stockQty drift (0.000 when no movements exist)
  const ledgerMap = computeExpectedStockByItem(
    input.storeTxns,
    input.qcRecords || [],
    input.dispatchRecords || []
  );
  for (const item of input.items) {
    const ledgerVal = ledgerMap.get(norm(item.itemName)) ?? 0;
    const safeLedger = Math.max(0, Number(ledgerVal.toFixed(3)));
    if (Math.abs((item.stockQty || 0) - safeLedger) > 0.01) {
      issues.push({
        id: `stock-drift-${item.id}`,
        severity: 'CRITICAL',
        category: 'STOCK_LEDGER',
        title: `Stock mismatch: ${item.itemName}`,
        description: `Item Master shows ${item.stockQty} ${item.uom}, but Store + QC + Dispatch ledgers net to ${safeLedger} ${item.uom}.`,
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

  // 4. Outsource Challan pendingQty, status sync & over-return warning
  for (const oc of input.outsourceChallans) {
    const done = (Number(oc.okQty) || 0) + (Number(oc.rejQty) || 0) + (Number(oc.wpReturnQty) || 0);
    if ((Number(oc.challanQty) || 0) > 0 && done > (Number(oc.challanQty) || 0) + 0.01) {
      issues.push({
        id: `oc-overreturn-${oc.id}`,
        severity: 'CRITICAL',
        category: 'PRC_MATH',
        title: `Over-returned Outsource Challan ${oc.challanNo}`,
        description: `Returned qty (${done}) exceeds sent challan qty (${oc.challanQty}). Verify return entries manually.`,
        beforeSummary: `Sent: ${oc.challanQty}, Returned: ${done}`,
        afterSummary: 'Correct OK/Rej/WP return qty in Outsource desk',
        autoFixable: false,
        patches: [],
      });
    }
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

  // 6. Duplicate Document Numbers in Store (skip blank docNo to prevent false positives)
  const seenStoreDocs = new Map<string, number>();
  for (const s of input.storeTxns) {
    const docPart = norm(s.docNo);
    if (!docPart) continue;
    const k = `${s.txnType}::${docPart}`;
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
      const normalized = normalizeFeasibleStrict(doc.feasible);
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

  // 13. Negative stock / minStockQty checks on Item Master
  for (const item of input.items) {
    const fields: Record<string, unknown> = {};
    const prev: Record<string, unknown> = {};
    if (Number(item.stockQty || 0) < -0.001) {
      fields.stockQty = 0;
      prev.stockQty = item.stockQty;
    }
    if (Number(item.minStockQty || 0) < -0.001) {
      fields.minStockQty = 0;
      prev.minStockQty = item.minStockQty;
    }
    if (Object.keys(fields).length > 0) {
      issues.push({
        id: `item-neg-${item.id}`,
        severity: 'CRITICAL',
        category: 'STOCK_LEDGER',
        title: `Negative quantity on ${item.itemName}`,
        description: `Item Master contains negative stock (${item.stockQty}) or minimum stock (${item.minStockQty}).`,
        beforeSummary: `Stock: ${item.stockQty}, Min: ${item.minStockQty}`,
        afterSummary: 'Clamp negative values to 0',
        autoFixable: true,
        patches: [
          {
            collectionName: FIRESTORE_COLLECTIONS.ITEMS,
            docId: item.id,
            docRef: item.itemCode || item.itemName,
            fields,
            previousFields: prev,
          },
        ],
      });
    }
  }

  // 14. Duplicate PO, SO, PRC & Dispatch document numbers
  const seenPo = new Map<string, number>();
  for (const po of input.purchaseDocs) {
    const docPart = norm(po.docNo);
    if (!docPart) continue;
    const k = `${String(po.docType || '').toUpperCase()}::${docPart}`;
    seenPo.set(k, (seenPo.get(k) || 0) + 1);
  }
  seenPo.forEach((cnt, key) => {
    if (cnt > 1) {
      const [docType, docNo] = key.split('::');
      issues.push({
        id: `dup-po-${key}`,
        severity: 'WARNING',
        category: 'DOC_NUMBERING',
        title: `Duplicate ${docType} Doc No: ${docNo.toUpperCase()}`,
        description: `${cnt} ${docType} records share document number "${docNo.toUpperCase()}".`,
        beforeSummary: `${cnt} records with ${docNo.toUpperCase()}`,
        afterSummary: 'Re-number duplicate document in Purchase',
        autoFixable: false,
        patches: [],
      });
    }
  });

  const seenSales = new Map<string, number>();
  for (const sd of input.salesDocs || []) {
    const docPart = norm(sd.docNo);
    if (!docPart) continue;
    const k = `${String(sd.docType || '').toUpperCase()}::${docPart}`;
    seenSales.set(k, (seenSales.get(k) || 0) + 1);
  }
  seenSales.forEach((cnt, key) => {
    if (cnt > 1) {
      const [docType, docNo] = key.split('::');
      issues.push({
        id: `dup-sales-${key}`,
        severity: 'WARNING',
        category: 'DOC_NUMBERING',
        title: `Duplicate ${docType} Doc No: ${docNo.toUpperCase()}`,
        description: `${cnt} ${docType} records share document number "${docNo.toUpperCase()}".`,
        beforeSummary: `${cnt} records with ${docNo.toUpperCase()}`,
        afterSummary: 'Re-number duplicate document in Sales',
        autoFixable: false,
        patches: [],
      });
    }
  });

  const seenPrc = new Map<string, number>();
  for (const p of input.prcOrders) {
    const docPart = norm(p.prcNo);
    if (!docPart) continue;
    seenPrc.set(docPart, (seenPrc.get(docPart) || 0) + 1);
  }
  seenPrc.forEach((cnt, prcNo) => {
    if (cnt > 1) {
      issues.push({
        id: `dup-prc-${prcNo}`,
        severity: 'WARNING',
        category: 'DOC_NUMBERING',
        title: `Duplicate PRC No: ${prcNo.toUpperCase()}`,
        description: `${cnt} production cards share PRC number "${prcNo.toUpperCase()}".`,
        beforeSummary: `${cnt} PRCs with ${prcNo.toUpperCase()}`,
        afterSummary: 'Re-number duplicate PRC in Production',
        autoFixable: false,
        patches: [],
      });
    }
  });

  const seenDsp = new Map<string, number>();
  for (const d of input.dispatchRecords || []) {
    const docPart = norm(d.dispatchNo);
    if (!docPart) continue;
    seenDsp.set(docPart, (seenDsp.get(docPart) || 0) + 1);
  }
  seenDsp.forEach((cnt, dspNo) => {
    if (cnt > 1) {
      issues.push({
        id: `dup-dsp-${dspNo}`,
        severity: 'WARNING',
        category: 'DOC_NUMBERING',
        title: `Duplicate Dispatch No: ${dspNo.toUpperCase()}`,
        description: `${cnt} dispatch records share number "${dspNo.toUpperCase()}".`,
        beforeSummary: `${cnt} dispatches with ${dspNo.toUpperCase()}`,
        afterSummary: 'Re-number duplicate challan in Dispatch',
        autoFixable: false,
        patches: [],
      });
    }
  });

  // 15. Orphan QC & Dispatch references pointing to missing PRC numbers
  const prcNos = new Set(input.prcOrders.map((p) => norm(p.prcNo)).filter(Boolean));
  if (prcNos.size > 0) {
    for (const qc of input.qcRecords || []) {
      if (qc.prcNo && !prcNos.has(norm(qc.prcNo))) {
        issues.push({
          id: `orphan-qc-prc-${qc.id}`,
          severity: 'WARNING',
          category: 'BROKEN_LINK',
          title: `QC ${qc.reportNo} links missing PRC ${qc.prcNo}`,
          description: `No active PRC matches "${qc.prcNo}". Verify PRC traceability link.`,
          beforeSummary: `prcNo: "${qc.prcNo}" (not found)`,
          afterSummary: 'Update PRC No in Quality & NDT',
          autoFixable: false,
          patches: [],
        });
      }
    }
    for (const dsp of input.dispatchRecords || []) {
      if (dsp.prcNo && !prcNos.has(norm(dsp.prcNo))) {
        issues.push({
          id: `orphan-dsp-prc-${dsp.id}`,
          severity: 'WARNING',
          category: 'BROKEN_LINK',
          title: `Dispatch ${dsp.dispatchNo} links missing PRC ${dsp.prcNo}`,
          description: `No active PRC matches "${dsp.prcNo}". Verify dispatch traceability link.`,
          beforeSummary: `prcNo: "${dsp.prcNo}" (not found)`,
          afterSummary: 'Update PRC No in Packing & Dispatch',
          autoFixable: false,
          patches: [],
        });
      }
    }
  }

  return issues;
}
