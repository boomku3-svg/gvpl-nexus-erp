import {
  buildDefaultPrcMaterials,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseStoreLineItems } from '../data/storeCatalog';
import { roundStoreQty } from './storeValidation';
import { isVoucherLocked, voucherLockReason } from './accountsGstValidation';
import { effectiveQcModule, parseQualityDetails } from './qualityHelpers';
import { parseSalesLines } from './salesHelpers';
import {
  FIRESTORE_COLLECTIONS,
  type BomDefinitionRecord,
  type DispatchRecord,
  type FinanceVoucherRecord,
  type GateAndAuditRecord,
  type ItemRecord,
  type LinkedRecordRef,
  type MachineDowntimeRecord,
  type OutsourceChallanRecord,
  type PrcRecord,
  type ProcessLogRecord,
  type PurchaseDocRecord,
  type QcRecord,
  type SalesDocRecord,
  type StoreTxnRecord,
} from '../types/erp';

export interface ReverseWorkflowSnapshot {
  salesDocs: SalesDocRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  dispatchRecords: DispatchRecord[];
  financeVouchers: FinanceVoucherRecord[];
  gateAndAuditRecords: GateAndAuditRecord[];
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
  machineDowntime?: MachineDowntimeRecord[];
}

export interface ReverseSecondaryPatch {
  collectionName: string;
  docId: string;
  docRef: string;
  fields: Record<string, unknown>;
}

export interface ReverseWorkflowPlan {
  allowed: boolean;
  blockReason: string;
  targetLabel: string;
  docRef: string;
  fromStage: string;
  toStage: string;
  links: LinkedRecordRef[];
  primaryPatch: Record<string, unknown>;
  secondaryPatches: ReverseSecondaryPatch[];
  recomputePoNos: string[];
  affectedItemNames: string[];
  recalculateCounters: boolean;
  auditSummary: string;
}

function norm(v?: string | null): string {
  return (v || '').trim().toLowerCase();
}

function eq(a?: string | null, b?: string | null): boolean {
  const na = norm(a);
  const nb = norm(b);
  return Boolean(na && nb && na === nb);
}

function extractItemNamesFromRecord(collectionName: string, rec: Record<string, unknown> | undefined | null): string[] {
  if (!rec) return [];
  const names = new Set<string>();
  const add = (v: unknown) => {
    const s = typeof v === 'string' ? v.trim() : '';
    if (s) names.add(s);
  };
  if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
    const po = rec as unknown as PurchaseDocRecord;
    parsePurchaseLineItems(po).forEach((ln) => add(ln.itemName));
    add(po.itemName);
  } else if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
    const st = rec as unknown as StoreTxnRecord;
    parseStoreLineItems(st).forEach((ln) => add(ln.itemName));
    add(st.itemName);
  } else if (collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS) {
    add((rec as unknown as QcRecord).productName);
  } else if (collectionName === FIRESTORE_COLLECTIONS.DISPATCHES) {
    const dsp = rec as unknown as DispatchRecord;
    parseSalesLines(dsp.itemsJson).forEach((ln) => add(ln.itemName));
    add(dsp.productName);
    add(dsp.boxDetailsText);
  }
  return Array.from(names);
}

function appendReverseRemark(existing: string | undefined, note: string): string {
  const base = (existing || '').trim();
  if (!base) return note;
  const combined = `${base} | ${note}`;
  return combined.length > 480 ? `${combined.slice(0, 477)}...` : combined;
}

function addUniqueLink(links: LinkedRecordRef[], ref: LinkedRecordRef): void {
  if (!links.some((l) => l.collectionName === ref.collectionName && l.recordId === ref.recordId)) {
    links.push(ref);
  }
}

export function planReverseTransition(
  collectionName: string,
  recordId: string,
  snapshot: ReverseWorkflowSnapshot,
  options?: { isAdmin?: boolean; reason?: string }
): ReverseWorkflowPlan {
  const isAdmin = Boolean(options?.isAdmin);
  const reasonTag = options?.reason?.trim() ? ` (${options.reason.trim()})` : '';
  const links: LinkedRecordRef[] = [];
  const secondaryPatches: ReverseSecondaryPatch[] = [];
  const recomputePoNos: string[] = [];
  const affectedItems = new Set<string>();

  const emptyDeny = (targetLabel: string, docRef: string, fromStage: string, reason: string): ReverseWorkflowPlan => ({
    allowed: false,
    blockReason: reason,
    targetLabel,
    docRef,
    fromStage,
    toStage: fromStage,
    links,
    primaryPatch: {},
    secondaryPatches: [],
    recomputePoNos: [],
    affectedItemNames: [],
    recalculateCounters: false,
    auditSummary: '',
  });

  if (collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS) {
    const sd = snapshot.salesDocs.find((x) => x.id === recordId);
    if (!sd) return emptyDeny('Sales Document', recordId, '', 'Sales record not found.');
    const targetLabel = `${sd.docType}: ${sd.docNo}`;
    const curStatus = String(sd.status || 'PENDING').toUpperCase();
    if (curStatus === 'PENDING') {
      return emptyDeny(targetLabel, sd.docNo, curStatus, `${sd.docNo} is already at initial PENDING stage.`);
    }

    snapshot.salesDocs.forEach((other) => {
      if (other.id === sd.id) return;
      const ost = String(other.status || '').toUpperCase();
      if (ost === 'CANCELLED' || ost === 'REGRETTED') return;
      if (other.sourceDocId === sd.id || eq(other.sourceDocNo, sd.docNo)) {
        addUniqueLink(links, {
          module: `Sales ${other.docType}`,
          collectionName: FIRESTORE_COLLECTIONS.SALES_DOCS,
          recordId: other.id,
          docRef: other.docNo,
          summary: `Downstream ${other.docType} ${other.docNo} (${other.status}) created from ${sd.docNo}`,
          targetDestination: 'SALES',
        });
      }
    });

    snapshot.prcOrders.forEach((p) => {
      if (eq(p.soNo, sd.docNo)) {
        addUniqueLink(links, {
          module: 'Production (PRC)',
          collectionName: FIRESTORE_COLLECTIONS.PRCS,
          recordId: p.id,
          docRef: p.prcNo,
          summary: `PRC ${p.prcNo} (${p.status}) linked to ${sd.docNo}`,
          targetDestination: 'PRODUCTION',
          targetSubSection: 'SOP_DESK',
        });
      }
    });

    snapshot.storeTxns.forEach((st) => {
      if (eq(st.soNo, sd.docNo) && String(st.status || '').toUpperCase() !== 'PENDING') {
        addUniqueLink(links, {
          module: 'Store',
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          recordId: st.id,
          docRef: st.docNo,
          summary: `Store ${st.txnType} ${st.docNo} allocated to ${sd.docNo}`,
          targetDestination: 'STORE',
        });
      }
    });

    snapshot.dispatchRecords.forEach((d) => {
      const dst = String(d.status || '').toUpperCase();
      if (eq(d.soNo, sd.docNo) && dst !== 'CANCELLED') {
        addUniqueLink(links, {
          module: d.recordType === 'PACKING' ? 'Packing' : 'Delivery Challan',
          collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
          recordId: d.id,
          docRef: d.dispatchNo,
          summary: `${d.recordType || 'DISPATCH'} ${d.dispatchNo} (${d.status}) linked to ${sd.docNo}`,
          targetDestination: 'PACKING_DISPATCH',
        });
      }
    });

    snapshot.financeVouchers.forEach((v) => {
      if (String(v.status || '').toUpperCase() === 'CANCELLED') return;
      if (eq(v.soOrPoNo, sd.docNo) || eq(v.refDocNo, sd.docNo)) {
        addUniqueLink(links, {
          module: 'Accounts & Billing',
          collectionName: FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
          recordId: v.id,
          docRef: v.voucherNo,
          summary: `${v.voucherType} ${v.voucherNo} references ${sd.docNo}`,
          targetDestination: 'ACCOUNTS_BILLING',
        });
      }
    });

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, sd.docNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    const nextStatus: SalesDocRecord['status'] =
      sd.docType === 'SALES_ORDER' && curStatus === 'COMPLETED' ? 'APPROVED' : 'PENDING';
    parseSalesLines(sd.itemsJson).forEach((ln) => {
      if (ln.itemName.trim()) affectedItems.add(ln.itemName.trim());
    });

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: sd.docNo,
      fromStage: curStatus,
      toStage: nextStatus,
      links: [],
      primaryPatch: {
        status: nextStatus,
        remark: appendReverseRemark(sd.remark, `[REVERSED ${curStatus} -> ${nextStatus}${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: Array.from(affectedItems),
      recalculateCounters: true,
      auditSummary: `Reversed ${sd.docType} ${sd.docNo} stage from ${curStatus} to ${nextStatus}${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
    const po = snapshot.purchaseDocs.find((x) => x.id === recordId);
    if (!po) return emptyDeny('Purchase Document', recordId, '', 'Purchase record not found.');
    const targetLabel = `${po.docType}: ${po.docNo}`;
    const curStatus = String(po.status || 'PENDING').toUpperCase();
    if (curStatus === 'PENDING') {
      return emptyDeny(targetLabel, po.docNo, curStatus, `${po.docNo} is already at initial PENDING stage.`);
    }

    snapshot.purchaseDocs.forEach((other) => {
      if (other.id === po.id) return;
      const ost = String(other.status || '').toUpperCase();
      if (ost === 'REJECTED' || ost === 'CLOSED') return;
      if (eq(other.indentRefNo, po.docNo) || eq(other.refNo, po.docNo)) {
        addUniqueLink(links, {
          module: `Purchase ${other.docType}`,
          collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          recordId: other.id,
          docRef: other.docNo,
          summary: `${other.docType} ${other.docNo} (${other.status}) created from ${po.docNo}`,
          targetDestination: 'PURCHASE',
        });
      }
    });

    snapshot.storeTxns.forEach((st) => {
      if (st.txnType === 'GRN' && eq(st.poNo, po.docNo)) {
        addUniqueLink(links, {
          module: 'Store GRN',
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          recordId: st.id,
          docRef: st.docNo,
          summary: `GRN ${st.docNo} (${st.status}) received against ${po.docNo}`,
          targetDestination: 'STORE',
          targetSubSection: 'GRN',
        });
      }
    });

    snapshot.financeVouchers.forEach((v) => {
      if (String(v.status || '').toUpperCase() === 'CANCELLED') return;
      if (eq(v.soOrPoNo, po.docNo) || eq(v.refDocNo, po.docNo)) {
        addUniqueLink(links, {
          module: 'Accounts & Billing',
          collectionName: FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
          recordId: v.id,
          docRef: v.voucherNo,
          summary: `${v.voucherType} ${v.voucherNo} billed against ${po.docNo}`,
          targetDestination: 'ACCOUNTS_BILLING',
        });
      }
    });

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, po.docNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    const nextStatus: PurchaseDocRecord['status'] =
      po.docType === 'PO' && (curStatus === 'COMPLETED' || curStatus === 'SHORT_CLOSE' || curStatus === 'CLOSED')
        ? 'APPROVED'
        : 'PENDING';

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: po.docNo,
      fromStage: curStatus,
      toStage: nextStatus,
      links: [],
      primaryPatch: {
        status: nextStatus,
        remark: appendReverseRemark(po.remark, `[REVERSED ${curStatus} -> ${nextStatus}${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, po as unknown as Record<string, unknown>),
      recalculateCounters: true,
      auditSummary: `Reversed ${po.docType} ${po.docNo} stage from ${curStatus} to ${nextStatus}${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
    const st = snapshot.storeTxns.find((x) => x.id === recordId);
    if (!st) return emptyDeny('Store Transaction', recordId, '', 'Store transaction not found.');
    const targetLabel = `${st.txnType}: ${st.docNo}`;
    const curStatus = String(st.status || 'PENDING').toUpperCase();
    if (st.txnType === 'STORE_LOCATION' || st.txnType === 'OPENING_STOCK' || st.txnType === 'STOCK_ADJUSTMENT') {
      return emptyDeny(targetLabel, st.docNo, curStatus, `Stage rollback is not supported for ${st.txnType}. Use Edit or Delete instead.`);
    }
    if (curStatus === 'PENDING') {
      return emptyDeny(targetLabel, st.docNo, curStatus, `${st.docNo} is already at initial PENDING stage.`);
    }

    extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, st as unknown as Record<string, unknown>).forEach((n) =>
      affectedItems.add(n)
    );

    const docKey = norm(st.docNo);
    const iirKey = `iir/${docKey.replace(/^gi\//, '')}`;

    if (st.txnType === 'GRN') {
      snapshot.storeTxns.forEach((other) => {
        if (
          other.id !== st.id &&
          other.txnType === 'INSPECTION' &&
          (eq(other.challanInvNo, st.docNo) || norm(other.docNo) === iirKey) &&
          String(other.status || '').toUpperCase() !== 'PENDING'
        ) {
          addUniqueLink(links, {
            module: 'Store Inspection',
            collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            recordId: other.id,
            docRef: other.docNo,
            summary: `Inspection ${other.docNo} (${other.status}) linked to ${st.docNo}`,
            targetDestination: 'STORE',
            targetSubSection: 'INSPECTION',
          });
        }
      });

      snapshot.qcRecords.forEach((q) => {
        if (effectiveQcModule(q) !== 'INWARD_QC') return;
        const details = parseQualityDetails(q.detailsJson);
        if ((eq(q.refDocNo, st.docNo) || details.grnId === st.id) && String(q.result || '').toUpperCase() !== 'PENDING') {
          addUniqueLink(links, {
            module: 'Inward QC',
            collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
            recordId: q.id,
            docRef: q.reportNo,
            summary: `Inward QC ${q.reportNo} (${q.result}) evaluated ${st.docNo}`,
            targetDestination: 'QUALITY_NDT',
            targetSubSection: 'INWARD_QC',
          });
        }
      });

      snapshot.financeVouchers.forEach((v) => {
        if (String(v.status || '').toUpperCase() === 'CANCELLED') return;
        if (eq(v.refDocNo, st.docNo)) {
          addUniqueLink(links, {
            module: 'Accounts & Billing',
            collectionName: FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
            recordId: v.id,
            docRef: v.voucherNo,
            summary: `${v.voucherType} ${v.voucherNo} references ${st.docNo}`,
            targetDestination: 'ACCOUNTS_BILLING',
          });
        }
      });

      snapshot.gateAndAuditRecords.forEach((g) => {
        if (g.recordType === 'SCRAP_REGISTER' && eq(g.refDocNo, st.docNo)) {
          addUniqueLink(links, {
            module: 'Scrap Register',
            collectionName: FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
            recordId: g.id,
            docRef: g.docNo,
            summary: `Scrap ${g.docNo} originated from ${st.docNo}`,
            targetDestination: 'STORE',
          });
        }
      });

      if (links.length > 0) {
        return {
          ...emptyDeny(targetLabel, st.docNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
          links,
        };
      }
      if (st.poNo.trim()) recomputePoNos.push(st.poNo.trim());
    } else if (st.txnType === 'INSPECTION') {
      snapshot.gateAndAuditRecords.forEach((g) => {
        if (
          g.recordType === 'SCRAP_REGISTER' &&
          (eq(g.refDocNo, st.docNo) || (st.challanInvNo && eq(g.refDocNo, st.challanInvNo)))
        ) {
          addUniqueLink(links, {
            module: 'Scrap Register',
            collectionName: FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
            recordId: g.id,
            docRef: g.docNo,
            summary: `Scrap ${g.docNo} generated from inspection ${st.docNo}`,
            targetDestination: 'STORE',
          });
        }
      });
      snapshot.qcRecords.forEach((q) => {
        if (
          effectiveQcModule(q) === 'INWARD_QC' &&
          st.challanInvNo &&
          eq(q.refDocNo, st.challanInvNo) &&
          String(q.result || '').toUpperCase() !== 'PENDING'
        ) {
          addUniqueLink(links, {
            module: 'Inward QC',
            collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
            recordId: q.id,
            docRef: q.reportNo,
            summary: `Inward QC ${q.reportNo} (${q.result}) linked to GRN ${st.challanInvNo}`,
            targetDestination: 'QUALITY_NDT',
            targetSubSection: 'INWARD_QC',
          });
        }
      });
      if (links.length > 0) {
        return {
          ...emptyDeny(targetLabel, st.docNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
          links,
        };
      }
      if (st.challanInvNo?.trim()) {
        const parentGrn = snapshot.storeTxns.find(
          (g) => g.txnType === 'GRN' && eq(g.docNo, st.challanInvNo) && String(g.status || '').toUpperCase() !== 'PENDING'
        );
        if (parentGrn) {
          extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, parentGrn as unknown as Record<string, unknown>).forEach((n) =>
            affectedItems.add(n)
          );
          secondaryPatches.push({
            collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            docId: parentGrn.id,
            docRef: parentGrn.docNo,
            fields: {
              status: 'PENDING',
              acceptedQty: 0,
              rejectedQty: 0,
              missedQty: 0,
              scrapQty: 0,
              remark: appendReverseRemark(parentGrn.remark, `[GRN RETURNED TO PENDING VIA INSPECTION REVERSAL ${st.docNo}]`),
            },
          });
          if (parentGrn.poNo.trim()) recomputePoNos.push(parentGrn.poNo.trim());
        }
      }
    } else if (st.txnType === 'RM_ISSUE' && st.prcNo.trim()) {
      const linkedPrc = snapshot.prcOrders.find((p) => eq(p.prcNo, st.prcNo));
      if (linkedPrc) {
        snapshot.processLogs.forEach((l) => {
          if (l.prcId === linkedPrc.id || eq(l.prcNo, linkedPrc.prcNo)) {
            addUniqueLink(links, {
              module: 'Production Log',
              collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
              recordId: l.id,
              docRef: l.prcNo,
              summary: `Production log (${l.stageName}: ${l.acceptedQty} OK) uses RM issued to ${linkedPrc.prcNo}`,
              targetDestination: 'PRODUCTION',
              targetSubSection: 'PRODUCTION_LOG',
            });
          }
        });
        snapshot.outsourceChallans.forEach((oc) => {
          if (eq(oc.prcNo, linkedPrc.prcNo)) {
            addUniqueLink(links, {
              module: 'Outsource',
              collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
              recordId: oc.id,
              docRef: oc.challanNo,
              summary: `Outsource Challan ${oc.challanNo} issued under ${linkedPrc.prcNo}`,
              targetDestination: 'OUTSOURCE',
            });
          }
        });
        if (linkedPrc.status === 'COMPLETED') {
          addUniqueLink(links, {
            module: 'Production (PRC)',
            collectionName: FIRESTORE_COLLECTIONS.PRCS,
            recordId: linkedPrc.id,
            docRef: linkedPrc.prcNo,
            summary: `PRC ${linkedPrc.prcNo} is COMPLETED — reverse PRC before reversing RM Issue`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'SOP_DESK',
          });
        }
        if (links.length > 0) {
          return {
            ...emptyDeny(targetLabel, st.docNo, curStatus, `Reverse blocked: ${links.length} downstream production entry(s) exist.`),
            links,
          };
        }
        const baseMats = [...buildDefaultPrcMaterials(linkedPrc, snapshot.items, snapshot.bomDefinitions)];
        const parsedLines = parseStoreLineItems(st);
        const linesToReverse =
          parsedLines.length > 0 ? parsedLines : [{ itemName: st.itemName, qty: Number(st.qty) || 0 }];
        let changed = false;
        linesToReverse.forEach((ln) => {
          const itemKey = norm(ln.itemName);
          const mIdx = baseMats.findIndex((m) => norm(m.itemName) === itemKey);
          if (mIdx >= 0) {
            baseMats[mIdx] = {
              ...baseMats[mIdx],
              issuedQty: Math.max(0, roundStoreQty((Number(baseMats[mIdx].issuedQty) || 0) - (Number(ln.qty) || 0))),
            };
            changed = true;
          }
        });
        if (changed) {
          secondaryPatches.push({
            collectionName: FIRESTORE_COLLECTIONS.PRCS,
            docId: linkedPrc.id,
            docRef: linkedPrc.prcNo,
            fields: {
              requiredMaterialsJson: serializePrcRequiredMaterials(baseMats),
              issuedQty: roundStoreQty(baseMats.reduce((s, m) => s + (Number(m.issuedQty) || 0), 0)),
            },
          });
        }
      }
    }

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: st.docNo,
      fromStage: curStatus,
      toStage: 'PENDING',
      links: [],
      primaryPatch: {
        status: 'PENDING',
        acceptedQty: 0,
        rejectedQty: 0,
        missedQty: 0,
        scrapQty: 0,
        remark: appendReverseRemark(st.remark, `[REVERSED ${curStatus} -> PENDING${reasonTag}]`),
      },
      secondaryPatches,
      recomputePoNos,
      affectedItemNames: Array.from(affectedItems),
      recalculateCounters: true,
      auditSummary: `Reversed Store ${st.txnType} ${st.docNo} from ${curStatus} to PENDING & recalculated stock${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.PRCS) {
    const prc = snapshot.prcOrders.find((x) => x.id === recordId);
    if (!prc) return emptyDeny('PRC', recordId, '', 'PRC record not found.');
    const targetLabel = `PRC: ${prc.prcNo}`;
    const curStatus = String(prc.status || 'PLANNING').toUpperCase();
    if (curStatus === 'PLANNING') {
      return emptyDeny(targetLabel, prc.prcNo, curStatus, `${prc.prcNo} is already at initial PLANNING stage.`);
    }

    const nextStatus: PrcRecord['status'] =
      curStatus === 'COMPLETED' || curStatus === 'SHORT_CLOSED' ? 'IN_PROGRESS' : 'PLANNING';

    snapshot.qcRecords.forEach((q) => {
      if (eq(q.prcNo, prc.prcNo) && String(q.result || '').toUpperCase() !== 'PENDING') {
        addUniqueLink(links, {
          module: 'Quality & NDT',
          collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
          recordId: q.id,
          docRef: q.reportNo,
          summary: `QC Report ${q.reportNo} (${q.result}) linked to ${prc.prcNo}`,
          targetDestination: 'QUALITY_NDT',
        });
      }
    });

    snapshot.dispatchRecords.forEach((d) => {
      if (eq(d.prcNo, prc.prcNo) && String(d.status || '').toUpperCase() !== 'CANCELLED') {
        addUniqueLink(links, {
          module: d.recordType === 'PACKING' ? 'Packing' : 'Dispatch',
          collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
          recordId: d.id,
          docRef: d.dispatchNo,
          summary: `${d.dispatchNo} (${d.status}) linked to ${prc.prcNo}`,
          targetDestination: 'PACKING_DISPATCH',
        });
      }
    });

    if (nextStatus === 'PLANNING') {
      snapshot.processLogs.forEach((l) => {
        if (l.prcId === prc.id || eq(l.prcNo, prc.prcNo)) {
          addUniqueLink(links, {
            module: 'Production Log',
            collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
            recordId: l.id,
            docRef: l.prcNo,
            summary: `Log (${l.stageName}: ${l.acceptedQty} OK) recorded against ${prc.prcNo}`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'PRODUCTION_LOG',
          });
        }
      });
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.prcNo, prc.prcNo)) {
          addUniqueLink(links, {
            module: 'Outsource',
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            recordId: oc.id,
            docRef: oc.challanNo,
            summary: `Outsource Challan ${oc.challanNo} (${oc.status}) under ${prc.prcNo}`,
            targetDestination: 'OUTSOURCE',
          });
        }
      });
      snapshot.storeTxns.forEach((st) => {
        if (st.txnType === 'RM_ISSUE' && eq(st.prcNo, prc.prcNo) && String(st.status || '').toUpperCase() !== 'PENDING') {
          addUniqueLink(links, {
            module: 'Store RM Issue',
            collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            recordId: st.id,
            docRef: st.docNo,
            summary: `RM Issue ${st.docNo} issued to ${prc.prcNo}`,
            targetDestination: 'STORE',
          });
        }
      });
    } else {
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.prcNo, prc.prcNo) && String(oc.status || '').toUpperCase() === 'PENDING') {
          // Pending outsource doesn't block reopening COMPLETED -> IN_PROGRESS, actually it fits IN_PROGRESS
        }
      });
    }

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, prc.prcNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: prc.prcNo,
      fromStage: curStatus,
      toStage: nextStatus,
      links: [],
      primaryPatch: {
        status: nextStatus,
        remark: appendReverseRemark(prc.remark, `[REVERSED ${curStatus} -> ${nextStatus}${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: prc.productName.trim() ? [prc.productName.trim()] : [],
      recalculateCounters: true,
      auditSummary: `Reversed PRC ${prc.prcNo} stage from ${curStatus} to ${nextStatus}${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS) {
    const oc = snapshot.outsourceChallans.find((x) => x.id === recordId);
    if (!oc) return emptyDeny('Outsource Challan', recordId, '', 'Outsource challan not found.');
    const targetLabel = `Outsource Challan: ${oc.challanNo}`;
    const curStatus = String(oc.status || 'PENDING').toUpperCase();
    if (curStatus === 'PENDING') {
      return emptyDeny(targetLabel, oc.challanNo, curStatus, `${oc.challanNo} is already PENDING.`);
    }

    snapshot.outsourceChallans.forEach((child) => {
      if (child.id !== oc.id && (child.sourceChallanId === oc.id || eq(child.sourceChallanNo, oc.challanNo))) {
        addUniqueLink(links, {
          module: 'Outsource V2V Transfer',
          collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          recordId: child.id,
          docRef: child.challanNo,
          summary: `Next Vendor Challan ${child.challanNo} (${child.vendorName}) transferred from ${oc.challanNo}`,
          targetDestination: 'OUTSOURCE',
        });
      }
    });

    snapshot.qcRecords.forEach((q) => {
      if (effectiveQcModule(q) !== 'VENDOR_INSPECTION') return;
      const done = String(q.subStatus || '').toUpperCase() === 'COMPLETED' || String(q.result || '').toUpperCase() !== 'PENDING';
      if (eq(q.refDocNo, oc.challanNo) && done) {
        addUniqueLink(links, {
          module: 'Vendor QC',
          collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
          recordId: q.id,
          docRef: q.reportNo,
          summary: `Vendor QC ${q.reportNo} (${q.result}) evaluated ${oc.challanNo}`,
          targetDestination: 'QUALITY_NDT',
          targetSubSection: 'VENDOR_INSPECTION',
        });
      }
    });

    snapshot.gateAndAuditRecords.forEach((g) => {
      if (g.recordType === 'SCRAP_REGISTER' && eq(g.refDocNo, oc.challanNo)) {
        addUniqueLink(links, {
          module: 'Scrap Register',
          collectionName: FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          recordId: g.id,
          docRef: g.docNo,
          summary: `Scrap ${g.docNo} recorded against ${oc.challanNo}`,
          targetDestination: 'STORE',
        });
      }
    });

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, oc.challanNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: oc.challanNo,
      fromStage: curStatus,
      toStage: 'PENDING',
      links: [],
      primaryPatch: {
        status: 'PENDING',
        okQty: 0,
        rejQty: 0,
        wpReturnQty: 0,
        pendingQty: oc.challanQty,
        nextChallanId: '',
        nextChallanNo: '',
        remark: appendReverseRemark(oc.remark, `[REVERSED ${curStatus} -> PENDING${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: oc.productName.trim() ? [oc.productName.trim()] : [],
      recalculateCounters: true,
      auditSummary: `Reversed Outsource Challan ${oc.challanNo} from ${curStatus} to PENDING${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS) {
    const qc = snapshot.qcRecords.find((x) => x.id === recordId);
    if (!qc) return emptyDeny('QC Report', recordId, '', 'QC record not found.');
    const targetLabel = `QC Report: ${qc.reportNo}`;
    const curResult = String(qc.result || 'PENDING').toUpperCase();
    const curSub = String(qc.subStatus || '').toUpperCase();
    if (curResult === 'PENDING' && curSub !== 'COMPLETED') {
      return emptyDeny(targetLabel, qc.reportNo, curResult, `${qc.reportNo} is already at initial PENDING stage.`);
    }

    const qMod = effectiveQcModule(qc);
    snapshot.gateAndAuditRecords.forEach((g) => {
      if (g.recordType === 'SCRAP_REGISTER' && eq(g.refDocNo, qc.reportNo)) {
        addUniqueLink(links, {
          module: 'Scrap Register',
          collectionName: FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          recordId: g.id,
          docRef: g.docNo,
          summary: `Scrap ${g.docNo} linked to QC ${qc.reportNo}`,
          targetDestination: 'STORE',
        });
      }
    });

    snapshot.prcOrders.forEach((p) => {
      if (p.prcType === 'REWORK' && (p.instruction || '').toLowerCase().includes(norm(qc.reportNo))) {
        addUniqueLink(links, {
          module: 'Rework PRC',
          collectionName: FIRESTORE_COLLECTIONS.PRCS,
          recordId: p.id,
          docRef: p.prcNo,
          summary: `Rework PRC ${p.prcNo} created from ${qc.reportNo}`,
          targetDestination: 'PRODUCTION',
        });
      }
    });

    if (qMod === 'FINAL_INSPECTION' && curSub === 'COMPLETED' && qc.prcNo.trim()) {
      snapshot.dispatchRecords.forEach((d) => {
        if (eq(d.prcNo, qc.prcNo) && String(d.status || '').toUpperCase() !== 'CANCELLED') {
          addUniqueLink(links, {
            module: d.recordType === 'PACKING' ? 'Packing' : 'Delivery Challan',
            collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
            recordId: d.id,
            docRef: d.dispatchNo,
            summary: `${d.dispatchNo} (${d.status}) dispatched after Final QC ${qc.reportNo}`,
            targetDestination: 'PACKING_DISPATCH',
          });
        }
      });
    }

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, qc.reportNo, curResult, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    if (qMod === 'INWARD_QC') {
      const details = parseQualityDetails(qc.detailsJson);
      const parentGrn = snapshot.storeTxns.find(
        (t) =>
          t.txnType === 'GRN' &&
          ((details.grnId && t.id === details.grnId) || (qc.refDocNo && eq(t.docNo, qc.refDocNo)))
      );
      if (parentGrn && String(parentGrn.status || '').toUpperCase() !== 'PENDING') {
        extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, parentGrn as unknown as Record<string, unknown>).forEach((n) =>
          affectedItems.add(n)
        );
        secondaryPatches.push({
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          docId: parentGrn.id,
          docRef: parentGrn.docNo,
          fields: {
            status: 'PENDING',
            acceptedQty: 0,
            rejectedQty: 0,
            missedQty: 0,
            scrapQty: 0,
          },
        });
      }
    } else if (qMod === 'FINAL_INSPECTION' && curSub === 'COMPLETED' && qc.prcNo.trim()) {
      const parentPrc = snapshot.prcOrders.find((p) => eq(p.prcNo, qc.prcNo));
      if (parentPrc) {
        const revAcc = Number(qc.acceptedQty) || 0;
        const revRej = Number(qc.rejectedQty) || 0;
        const nextCompleted = Math.max(0, roundStoreQty((parentPrc.completedQty || 0) - revAcc));
        const nextRejected = Math.max(0, roundStoreQty((parentPrc.rejectedQty || 0) - revRej));
        const nextPendingQc = Math.max(0, roundStoreQty((parentPrc.pendingQcQty || 0) + revAcc + revRej));
        const totalQty = Number(parentPrc.qty || 0);
        const stillDone = totalQty > 0 && nextCompleted + nextRejected >= totalQty && nextPendingQc <= 0.001;
        const nextPrcStatus: PrcRecord['status'] =
          parentPrc.status === 'COMPLETED' && !stillDone ? 'IN_PROGRESS' : parentPrc.status;
        secondaryPatches.push({
          collectionName: FIRESTORE_COLLECTIONS.PRCS,
          docId: parentPrc.id,
          docRef: parentPrc.prcNo,
          fields: {
            completedQty: nextCompleted,
            rejectedQty: nextRejected,
            pendingQcQty: nextPendingQc,
            status: nextPrcStatus,
          },
        });
      }
    } else if (qMod === 'VENDOR_INSPECTION' && qc.refDocNo?.trim()) {
      const parentOc = snapshot.outsourceChallans.find((o) => eq(o.challanNo, qc.refDocNo));
      if (parentOc && String(parentOc.status || '').toUpperCase() === 'COMPLETED') {
        secondaryPatches.push({
          collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          docId: parentOc.id,
          docRef: parentOc.challanNo,
          fields: {
            status: 'PENDING',
            okQty: 0,
            rejQty: 0,
            wpReturnQty: 0,
            pendingQty: parentOc.challanQty,
          },
        });
      }
    }

    if (qc.productName.trim()) affectedItems.add(qc.productName.trim());

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: qc.reportNo,
      fromStage: curResult,
      toStage: 'PENDING',
      links: [],
      primaryPatch: {
        result: 'PENDING',
        subStatus: 'PENDING',
        acceptedQty: 0,
        rejectedQty: 0,
        consequenceApplied: false,
        remarks: appendReverseRemark(qc.remarks, `[REVERSED ${curResult} -> PENDING${reasonTag}]`),
      },
      secondaryPatches,
      recomputePoNos: [],
      affectedItemNames: Array.from(affectedItems),
      recalculateCounters: true,
      auditSummary: `Reversed QC ${qc.reportNo} (${qMod}) from ${curResult} to PENDING${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.DISPATCHES) {
    const dsp = snapshot.dispatchRecords.find((x) => x.id === recordId);
    if (!dsp) return emptyDeny('Dispatch', recordId, '', 'Dispatch record not found.');
    const rType = dsp.recordType === 'PACKING' ? 'PACKING' : 'DELIVERY_CHALLAN';
    const targetLabel = `${rType === 'PACKING' ? 'Packing' : 'Delivery Challan'}: ${dsp.dispatchNo}`;
    const curStatus = String(dsp.status || 'PACKING').toUpperCase();
    if (curStatus === 'PACKING') {
      return emptyDeny(targetLabel, dsp.dispatchNo, curStatus, `${dsp.dispatchNo} is already at initial PACKING stage.`);
    }

    snapshot.financeVouchers.forEach((v) => {
      if (String(v.status || '').toUpperCase() === 'CANCELLED') return;
      if (eq(v.refDocNo, dsp.dispatchNo)) {
        addUniqueLink(links, {
          module: 'Accounts Invoice',
          collectionName: FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
          recordId: v.id,
          docRef: v.voucherNo,
          summary: `${v.voucherType} ${v.voucherNo} billed from ${dsp.dispatchNo}`,
          targetDestination: 'ACCOUNTS_BILLING',
        });
      }
    });

    if (rType === 'PACKING') {
      snapshot.dispatchRecords.forEach((other) => {
        if (
          other.id !== dsp.id &&
          other.recordType !== 'PACKING' &&
          String(other.status || '').toUpperCase() !== 'CANCELLED' &&
          String(other.status || '').toUpperCase() !== 'PACKING' &&
          other.soNo &&
          eq(other.soNo, dsp.soNo) &&
          eq(other.productName, dsp.productName)
        ) {
          // Only block packing if a DC explicitly references the packing docNo or shares an invoice
          if ((other.remark || '').toLowerCase().includes(norm(dsp.dispatchNo))) {
            addUniqueLink(links, {
              module: 'Delivery Challan',
              collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
              recordId: other.id,
              docRef: other.dispatchNo,
              summary: `DC ${other.dispatchNo} (${other.status}) links packing ${dsp.dispatchNo}`,
              targetDestination: 'PACKING_DISPATCH',
            });
          }
        }
      });
    }

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, dsp.dispatchNo, curStatus, `Reverse blocked: ${links.length} downstream entry(s) must be reversed first.`),
        links,
      };
    }

    const nextStatus: DispatchRecord['status'] =
      rType === 'PACKING'
        ? 'PACKING'
        : curStatus === 'COMPLETED'
        ? 'DISPATCHED'
        : curStatus === 'DISPATCHED'
        ? 'READY'
        : 'PACKING';

    extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.DISPATCHES, dsp as unknown as Record<string, unknown>).forEach((n) =>
      affectedItems.add(n)
    );

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: dsp.dispatchNo,
      fromStage: curStatus,
      toStage: nextStatus,
      links: [],
      primaryPatch: {
        status: nextStatus,
        remark: appendReverseRemark(dsp.remark, `[REVERSED ${curStatus} -> ${nextStatus}${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: Array.from(affectedItems),
      recalculateCounters: true,
      auditSummary: `Reversed ${rType} ${dsp.dispatchNo} from ${curStatus} to ${nextStatus}${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS) {
    const v = snapshot.financeVouchers.find((x) => x.id === recordId);
    if (!v) return emptyDeny('Voucher', recordId, '', 'Finance voucher not found.');
    const targetLabel = `${v.voucherType}: ${v.voucherNo}`;
    const curStatus = String(v.status || 'UNPAID').toUpperCase();
    if (curStatus === 'UNPAID') {
      return emptyDeny(targetLabel, v.voucherNo, curStatus, `${v.voucherNo} is already at initial UNPAID stage.`);
    }
    if (isVoucherLocked(v) && !isAdmin) {
      return emptyDeny(
        targetLabel,
        v.voucherNo,
        curStatus,
        `Voucher ${v.voucherNo} is locked (${voucherLockReason(v)}). Admin access required to reverse.`
      );
    }

    snapshot.financeVouchers.forEach((other) => {
      if (other.id === v.id || String(other.status || '').toUpperCase() === 'CANCELLED') return;
      if ((other.voucherType === 'CREDIT_NOTE' || other.voucherType === 'DEBIT_NOTE') && eq(other.refDocNo, v.voucherNo)) {
        addUniqueLink(links, {
          module: 'Accounts Adjustment Note',
          collectionName: FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
          recordId: other.id,
          docRef: other.voucherNo,
          summary: `${other.voucherType} ${other.voucherNo} adjusts ${v.voucherNo}`,
          targetDestination: 'ACCOUNTS_BILLING',
        });
      }
    });

    if (links.length > 0) {
      return {
        ...emptyDeny(targetLabel, v.voucherNo, curStatus, `Reverse blocked: ${links.length} adjustment note(s) must be reversed first.`),
        links,
      };
    }

    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef: v.voucherNo,
      fromStage: curStatus,
      toStage: 'UNPAID',
      links: [],
      primaryPatch: {
        status: 'UNPAID',
        paidAmount: 0,
        balanceAmount: v.netAmount,
        remark: appendReverseRemark(v.remark, `[REVERSED ${curStatus} -> UNPAID${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: [],
      recalculateCounters: false,
      auditSummary: `Reversed ${v.voucherType} ${v.voucherNo} settlement from ${curStatus} to UNPAID${reasonTag}`,
    };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME) {
    const dt = (snapshot.machineDowntime || []).find((x) => x.id === recordId);
    if (!dt) return emptyDeny('Breakdown Log', recordId, '', 'Machine downtime record not found.');
    const docRef = (dt.logNo || dt.machineName || recordId).trim();
    const targetLabel = `Maintenance: ${docRef}`;
    const curStatus = String(dt.status || 'OPEN').toUpperCase();
    if (curStatus === 'OPEN') {
      return emptyDeny(targetLabel, docRef, curStatus, `${docRef} is already at initial OPEN stage.`);
    }
    return {
      allowed: true,
      blockReason: '',
      targetLabel,
      docRef,
      fromStage: curStatus,
      toStage: 'OPEN',
      links: [],
      primaryPatch: {
        status: 'OPEN',
        remark: appendReverseRemark(dt.remark, `[REVERSED ${curStatus} -> OPEN${reasonTag}]`),
      },
      secondaryPatches: [],
      recomputePoNos: [],
      affectedItemNames: [],
      recalculateCounters: false,
      auditSummary: `Reopened ${docRef} from ${curStatus} to OPEN${reasonTag}`,
    };
  }

  return emptyDeny('Record', recordId, '', `Stage reversal is not supported for collection "${collectionName}".`);
}
