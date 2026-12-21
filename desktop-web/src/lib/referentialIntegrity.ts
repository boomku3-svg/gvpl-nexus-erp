import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseGroupNames } from './imageThumb';
import { parseSalesLines } from './salesHelpers';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type DispatchRecord,
  type EmployeeRecord,
  type ItemRecord,
  type LinkedRecordRef,
  type MachineDowntimeRecord,
  type OutsourceChallanRecord,
  type PartyRecord,
  type PrcRecord,
  type ProcessLogRecord,
  type PurchaseDocRecord,
  type QcRecord,
  type SalesDocRecord,
  type ShiftAttendanceRecord,
  type StoreTxnRecord,
  type IbrLogRecord,
  type IbrMoveRecord,
} from '../types/erp';

export interface WorkspaceIntegritySnapshot {
  configMasters: ConfigMasterRecord[];
  items: ItemRecord[];
  parties: PartyRecord[];
  employees: EmployeeRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  salesDocs?: SalesDocRecord[];
  dispatchRecords: DispatchRecord[];
  shiftAttendance: ShiftAttendanceRecord[];
  machineDowntime: MachineDowntimeRecord[];
  ibrLogs?: IbrLogRecord[];
  ibrMoves?: IbrMoveRecord[];
}

function norm(v?: string | null): string {
  return (v || '').trim().toLowerCase();
}

function eq(a?: string | null, b?: string | null): boolean {
  const na = norm(a);
  const nb = norm(b);
  return Boolean(na && nb && na === nb);
}

function parsePipeLines(raw?: string): string[] {
  if (!raw) return [];
  return raw
    .split(/\n|;/)
    .map((l) => l.trim())
    .filter(Boolean);
}

export function findLinkedRecordsForMaster(
  collectionName: string,
  recordId: string,
  snapshot: WorkspaceIntegritySnapshot
): { targetLabel: string; links: LinkedRecordRef[] } {
  const links: LinkedRecordRef[] = [];
  const push = (ref: LinkedRecordRef) => {
    if (!links.some((x) => x.collectionName === ref.collectionName && x.recordId === ref.recordId)) {
      links.push(ref);
    }
  };

  if (collectionName === FIRESTORE_COLLECTIONS.CONFIG_MASTERS) {
    const cfg = snapshot.configMasters.find((c) => c.id === recordId);
    if (!cfg) return { targetLabel: 'Configuration Master', links: [] };
    const name = cfg.name;
    const code = cfg.code;
    const mt = cfg.masterType;
    const label = `${mt.replace(/_/g, ' ')}: ${name}`;

    if (mt === 'MATERIAL_GRADE') {
      snapshot.items.forEach((it) => {
        if (eq(it.materialGrade, name) || (code && eq(it.materialGrade, code))) {
          push({
            module: 'Item Master',
            collectionName: FIRESTORE_COLLECTIONS.ITEMS,
            recordId: it.id,
            docRef: it.itemCode || it.itemName,
            summary: `${it.itemName} uses Material Grade "${it.materialGrade}"`,
            targetDestination: 'ITEM_MASTER',
            targetSubSection: it.itemType,
          });
        }
      });
      snapshot.purchaseDocs.forEach((po) => {
        const lines = parsePurchaseLineItems(po);
        if (lines.some((l) => eq(l.materialGrade, name) || (code && eq(l.materialGrade, code)))) {
          push({
            module: 'Purchase',
            collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
            recordId: po.id,
            docRef: po.docNo,
            summary: `${po.docType} ${po.docNo} line item specifies "${name}"`,
            targetDestination: 'PURCHASE',
          });
        }
      });
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.materialGrade, name) || (code && eq(oc.materialGrade, code))) {
          push({
            module: 'Outsource',
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            recordId: oc.id,
            docRef: oc.challanNo,
            summary: `Challan ${oc.challanNo} references Material Grade "${oc.materialGrade}"`,
            targetDestination: 'OUTSOURCE',
          });
        }
      });
    }

    if (mt === 'ITEM_CATEGORY' || mt === 'SCRAP_GROUP') {
      snapshot.items.forEach((it) => {
        if (eq(it.category, name) || parseGroupNames(it.groupName).some((g) => eq(g, name))) {
          push({
            module: 'Item Master',
            collectionName: FIRESTORE_COLLECTIONS.ITEMS,
            recordId: it.id,
            docRef: it.itemCode || it.itemName,
            summary: `${it.itemName} belongs to ${mt === 'ITEM_CATEGORY' ? 'Category' : 'Group'} "${name}"`,
            targetDestination: 'ITEM_MASTER',
            targetSubSection: it.itemType,
          });
        }
      });
      snapshot.storeTxns.forEach((st) => {
        if (eq(st.itemCategory, name)) {
          push({
            module: 'Store',
            collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            recordId: st.id,
            docRef: st.docNo,
            summary: `Store ${st.txnType} ${st.docNo} uses category "${name}"`,
            targetDestination: 'STORE',
          });
        }
      });
    }

    if (mt === 'HSN') {
      snapshot.items.forEach((it) => {
        if (eq(it.hsnCode, code) || eq(it.hsnCode, name)) {
          push({
            module: 'Item Master',
            collectionName: FIRESTORE_COLLECTIONS.ITEMS,
            recordId: it.id,
            docRef: it.itemCode || it.itemName,
            summary: `${it.itemName} uses HSN "${it.hsnCode}"`,
            targetDestination: 'ITEM_MASTER',
            targetSubSection: it.itemType,
          });
        }
      });
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.hsnCode, code) || eq(oc.hsnCode, name)) {
          push({
            module: 'Outsource',
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            recordId: oc.id,
            docRef: oc.challanNo,
            summary: `Challan ${oc.challanNo} uses HSN "${oc.hsnCode}"`,
            targetDestination: 'OUTSOURCE',
          });
        }
      });
    }

    if (mt === 'PROCESS_STAGE') {
      snapshot.prcOrders.forEach((p) => {
        if (eq(p.currentStage, name)) {
          push({
            module: 'Production (PRC)',
            collectionName: FIRESTORE_COLLECTIONS.PRCS,
            recordId: p.id,
            docRef: p.prcNo,
            summary: `${p.prcNo} is currently at stage "${name}"`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'SOP_DESK',
          });
        }
      });
      snapshot.processLogs.forEach((l) => {
        if (eq(l.stageName, name) || eq(l.nextStage, name) || eq(l.processFrom, name)) {
          push({
            module: 'Production Log',
            collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
            recordId: l.id,
            docRef: l.prcNo,
            summary: `Log for ${l.prcNo} uses process "${name}"`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'PRODUCTION_LOG',
          });
        }
      });
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.processName, name) || eq(oc.nextProcess, name)) {
          push({
            module: 'Outsource',
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            recordId: oc.id,
            docRef: oc.challanNo,
            summary: `Challan ${oc.challanNo} for process "${oc.processName}"`,
            targetDestination: 'OUTSOURCE',
          });
        }
      });
      snapshot.parties.forEach((pty) => {
        if (pty.vendorProcesses && norm(pty.vendorProcesses).includes(norm(name))) {
          push({
            module: 'Account Master',
            collectionName: FIRESTORE_COLLECTIONS.PARTIES,
            recordId: pty.id,
            docRef: pty.companyName,
            summary: `Vendor ${pty.companyName} offers process "${name}"`,
            targetDestination: 'ACCOUNT_MASTER',
          });
        }
      });
    }

    if (mt === 'MACHINE') {
      snapshot.processLogs.forEach((l) => {
        if (eq(l.machineName, name) || (code && eq(l.machineName, code))) {
          push({
            module: 'Production Log',
            collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
            recordId: l.id,
            docRef: l.prcNo,
            summary: `Production log for ${l.prcNo} ran on "${l.machineName}"`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'PRODUCTION_LOG',
          });
        }
      });
      snapshot.machineDowntime.forEach((d) => {
        if (eq(d.machineName, name) || (code && eq(d.machineName, code))) {
          push({
            module: 'Maintenance & Downtime',
            collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
            recordId: d.id,
            docRef: d.logNo,
            summary: `Downtime ${d.logNo} logged against "${d.machineName}"`,
            targetDestination: 'OPERATIONS_LOG',
          });
        }
      });
      snapshot.shiftAttendance.forEach((s) => {
        if (eq(s.machineName, name) || (code && eq(s.machineName, code))) {
          push({
            module: 'Shift Attendance',
            collectionName: FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
            recordId: s.id,
            docRef: `${s.employeeName} (${s.attendanceDate})`,
            summary: `Attendance record assigned to "${s.machineName}"`,
            targetDestination: 'OPERATIONS_LOG',
          });
        }
      });
    }

    if (mt === 'DEPARTMENT' || mt === 'DESIGNATION' || mt === 'SHIFT' || mt === 'USER_CATEGORY') {
      snapshot.employees.forEach((emp) => {
        const hit =
          (mt === 'DEPARTMENT' && eq(emp.department, name)) ||
          (mt === 'DESIGNATION' && eq(emp.designation, name)) ||
          (mt === 'SHIFT' && eq(emp.shift, name)) ||
          (mt === 'USER_CATEGORY' && eq(emp.category, name));
        if (hit) {
          push({
            module: 'User Master',
            collectionName: FIRESTORE_COLLECTIONS.EMPLOYEES,
            recordId: emp.id,
            docRef: `${emp.empCode} ${emp.name}`,
            summary: `Employee ${emp.name} uses ${mt.toLowerCase().replace(/_/g, ' ')} "${name}"`,
            targetDestination: 'USER_MASTER',
          });
        }
      });
      if (mt === 'SHIFT') {
        snapshot.processLogs.forEach((l) => {
          if (eq(l.shiftName, name)) {
            push({
              module: 'Production Log',
              collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
              recordId: l.id,
              docRef: l.prcNo,
              summary: `Production log on ${l.logDate} used shift "${name}"`,
              targetDestination: 'PRODUCTION',
            });
          }
        });
      }
    }

    if (mt === 'TRANSPORT') {
      snapshot.outsourceChallans.forEach((oc) => {
        if (eq(oc.transportName, name)) {
          push({
            module: 'Outsource',
            collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
            recordId: oc.id,
            docRef: oc.challanNo,
            summary: `Challan ${oc.challanNo} dispatched via "${name}"`,
            targetDestination: 'OUTSOURCE',
          });
        }
      });
      snapshot.dispatchRecords.forEach((dsp) => {
        if (eq(dsp.transportName, name)) {
          push({
            module: 'Packing & Dispatch',
            collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
            recordId: dsp.id,
            docRef: dsp.dispatchNo,
            summary: `Dispatch ${dsp.dispatchNo} uses transport "${name}"`,
            targetDestination: 'PACKING_DISPATCH',
          });
        }
      });
    }

    if (mt === 'TERMS') {
      snapshot.purchaseDocs.forEach((po) => {
        if (po.termsText && norm(po.termsText).includes(norm(name))) {
          push({
            module: 'Purchase',
            collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
            recordId: po.id,
            docRef: po.docNo,
            summary: `${po.docType} ${po.docNo} includes Terms "${name}"`,
            targetDestination: 'PURCHASE',
          });
        }
      });
      (snapshot.salesDocs || []).forEach((sd) => {
        if (sd.termsAndConditions && norm(sd.termsAndConditions).includes(norm(name))) {
          push({
            module: 'Sales',
            collectionName: FIRESTORE_COLLECTIONS.SALES_DOCS,
            recordId: sd.id,
            docRef: sd.docNo,
            summary: `Sales ${sd.docType} ${sd.docNo} includes Terms "${name}"`,
            targetDestination: 'SALES',
          });
        }
      });
    }

    if (mt === 'REJECTION_REASON' || mt === 'IDLE_REASON' || mt === 'REWORK_REASON' || mt === 'NON_FEASIBILITY_REASON') {
      snapshot.processLogs.forEach((l) => {
        if (eq(l.reasonCode, code) || eq(l.reasonText, name)) {
          push({
            module: 'Production Log',
            collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
            recordId: l.id,
            docRef: l.prcNo,
            summary: `Production log for ${l.prcNo} references reason "${l.reasonCode || l.reasonText}"`,
            targetDestination: 'PRODUCTION',
            targetSubSection: 'PRODUCTION_LOG',
          });
        }
      });
    }

    if (mt === 'TEST_TYPE') {
      snapshot.qcRecords.forEach((q) => {
        if (eq(q.testMethod, name) || eq(q.testCategory, name)) {
          push({
            module: 'Quality & NDT',
            collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
            recordId: q.id,
            docRef: q.reportNo,
            summary: `QC Report ${q.reportNo} uses test "${q.testMethod}"`,
            targetDestination: 'QUALITY_NDT',
          });
        }
      });
    }

    if (mt === 'MACHINE') {
      snapshot.machineDowntime.forEach((d) => {
        if (eq(d.machineName, name) || eq(d.machineName, code)) {
          push({
            module: 'Maintenance',
            collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
            recordId: d.id,
            docRef: d.logNo,
            summary: `Maintenance ${d.logNo} on machine "${name}"`,
            targetDestination: 'MAINTENANCE',
          });
        }
      });
    }

    if (mt === 'MAINTENANCE_ACTIVITY') {
      snapshot.machineDowntime.forEach((d) => {
        if (eq(d.activityName, name)) {
          push({
            module: 'Maintenance Plan',
            collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
            recordId: d.id,
            docRef: d.logNo,
            summary: `PM Plan ${d.logNo} uses activity "${name}"`,
            targetDestination: 'MAINTENANCE',
          });
        }
      });
    }

    if (mt === 'IDLE_REASON') {
      snapshot.machineDowntime.forEach((d) => {
        if (eq(d.idleReason, name)) {
          push({
            module: 'Machine Breakdown',
            collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
            recordId: d.id,
            docRef: d.logNo,
            summary: `Breakdown ${d.logNo} uses idle reason "${name}"`,
            targetDestination: 'MAINTENANCE',
          });
        }
      });
    }

    if (mt === 'GROUP') {
      snapshot.configMasters.forEach((other) => {
        if (other.id !== cfg.id && other.masterType === 'GROUP' && eq(other.parentGroup, name)) {
          push({
            module: 'Group Master',
            collectionName: FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
            recordId: other.id,
            docRef: other.code || other.name,
            summary: `Child group "${other.name}" uses parent "${name}"`,
            targetDestination: 'CONFIGURATION',
            targetSubSection: 'GROUP',
          });
        }
      });
    }

    if (mt === 'TAX') {
      snapshot.configMasters.forEach((other) => {
        if (other.id !== cfg.id && other.masterType === 'TAX_CLASS') {
          const refs = (other.taxNames || '').split(',').map((s) => s.trim()).filter(Boolean);
          if (refs.some((t) => eq(t, name))) {
            push({
              module: 'Tax Class',
              collectionName: FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
              recordId: other.id,
              docRef: other.code || other.name,
              summary: `Tax Class "${other.name}" links Tax "${name}"`,
              targetDestination: 'CONFIGURATION',
              targetSubSection: 'TAX_CLASS',
            });
          }
        }
      });
    }

    if (mt === 'EXPENSE') {
      snapshot.configMasters.forEach((other) => {
        if (other.id !== cfg.id && other.masterType === 'TAX_CLASS') {
          const refs = (other.expenseNames || '').split(',').map((s) => s.trim()).filter(Boolean);
          if (refs.some((e) => eq(e, name))) {
            push({
              module: 'Tax Class',
              collectionName: FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
              recordId: other.id,
              docRef: other.code || other.name,
              summary: `Tax Class "${other.name}" links Expense "${name}"`,
              targetDestination: 'CONFIGURATION',
              targetSubSection: 'TAX_CLASS',
            });
          }
        }
      });
    }

    return { targetLabel: label, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.ITEMS) {
    const it = snapshot.items.find((x) => x.id === recordId);
    if (!it) return { targetLabel: 'Item', links: [] };
    const name = it.itemName;
    const label = `${it.itemType.replace(/_/g, ' ')}: ${name}`;

    // BOM / Product Group references
    snapshot.items.forEach((other) => {
      if (other.id === it.id) return;
      const inSummary = parsePipeLines(other.bomSummary).some((line) => {
        const comp = line.split('::')[0]?.trim();
        return eq(comp, name);
      });
      if (inSummary || parseGroupNames(other.groupName).some((g) => eq(g, name))) {
        push({
          module: 'Item Master (BOM / Product Group)',
          collectionName: FIRESTORE_COLLECTIONS.ITEMS,
          recordId: other.id,
          docRef: other.itemCode || other.itemName,
          summary: `"${other.itemName}" references this item in Group/BOM`,
          targetDestination: 'ITEM_MASTER',
          targetSubSection: other.itemType,
        });
      }
    });

    snapshot.purchaseDocs.forEach((po) => {
      const lines = parsePurchaseLineItems(po);
      if (eq(po.itemName, name) || lines.some((l) => eq(l.itemName, name))) {
        push({
          module: 'Purchase',
          collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          recordId: po.id,
          docRef: po.docNo,
          summary: `${po.docType} ${po.docNo} orders "${name}"`,
          targetDestination: 'PURCHASE',
        });
      }
    });

    snapshot.storeTxns.forEach((st) => {
      if (st.txnType === 'STORE_LOCATION') return;
      const hasLine = (() => {
        if (!st.lineItemsText?.trim().startsWith('[')) return false;
        try {
          const arr = JSON.parse(st.lineItemsText) as Array<{ itemName?: string }>;
          return arr.some((l) => eq(l.itemName, name));
        } catch {
          return false;
        }
      })();
      if (eq(st.itemName, name) || hasLine) {
        push({
          module: 'Store',
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          recordId: st.id,
          docRef: st.docNo,
          summary: `Store ${st.txnType} ${st.docNo} (${st.qty} ${st.uom || it.uom})`,
          targetDestination: 'STORE',
        });
      }
    });

    snapshot.prcOrders.forEach((p) => {
      if (eq(p.productName, name)) {
        push({
          module: 'Production (PRC)',
          collectionName: FIRESTORE_COLLECTIONS.PRCS,
          recordId: p.id,
          docRef: p.prcNo,
          summary: `PRC ${p.prcNo} builds "${name}" (Qty ${p.qty})`,
          targetDestination: 'PRODUCTION',
          targetSubSection: 'SOP_DESK',
        });
      }
    });

    snapshot.outsourceChallans.forEach((oc) => {
      if (eq(oc.productName, name)) {
        push({
          module: 'Outsource',
          collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          recordId: oc.id,
          docRef: oc.challanNo,
          summary: `Outsource Challan ${oc.challanNo} for "${name}"`,
          targetDestination: 'OUTSOURCE',
        });
      }
    });

    snapshot.qcRecords.forEach((q) => {
      if (eq(q.productName, name)) {
        push({
          module: 'Quality & NDT',
          collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
          recordId: q.id,
          docRef: q.reportNo,
          summary: `QC Report ${q.reportNo} inspects "${name}"`,
          targetDestination: 'QUALITY_NDT',
        });
      }
    });

    snapshot.dispatchRecords.forEach((dsp) => {
      if (eq(dsp.packingMaterial, name) || eq(dsp.productName, name)) {
        push({
          module: 'Sales / Dispatch',
          collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
          recordId: dsp.id,
          docRef: dsp.dispatchNo,
          summary: `${dsp.recordType === 'PACKING' ? 'Packing' : 'Dispatch'} ${dsp.dispatchNo} uses "${name}"`,
          targetDestination: 'SALES',
        });
      }
    });

    (snapshot.salesDocs || []).forEach((sd) => {
      const lines = parseSalesLines(sd.itemsJson);
      if (lines.some((l) => eq(l.itemName, name))) {
        push({
          module: 'Sales',
          collectionName: FIRESTORE_COLLECTIONS.SALES_DOCS,
          recordId: sd.id,
          docRef: sd.docNo,
          summary: `Sales ${sd.docType} ${sd.docNo} (${sd.customerName}) includes "${name}"`,
          targetDestination: 'SALES',
        });
      }
    });

    return { targetLabel: label, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.PARTIES) {
    const pty = snapshot.parties.find((p) => p.id === recordId);
    if (!pty) return { targetLabel: 'Account Party', links: [] };
    const name = pty.companyName;

    snapshot.items.forEach((it) => {
      if (eq(it.customerName, name)) {
        push({
          module: 'Item Master',
          collectionName: FIRESTORE_COLLECTIONS.ITEMS,
          recordId: it.id,
          docRef: it.itemCode || it.itemName,
          summary: `Item "${it.itemName}" linked to customer "${name}"`,
          targetDestination: 'ITEM_MASTER',
          targetSubSection: it.itemType,
        });
      }
    });
    snapshot.purchaseDocs.forEach((po) => {
      if (eq(po.partyName, name)) {
        push({
          module: 'Purchase',
          collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          recordId: po.id,
          docRef: po.docNo,
          summary: `${po.docType} ${po.docNo} issued to "${name}"`,
          targetDestination: 'PURCHASE',
        });
      }
    });
    snapshot.storeTxns.forEach((st) => {
      if (eq(st.partyName, name)) {
        push({
          module: 'Store',
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          recordId: st.id,
          docRef: st.docNo,
          summary: `Store ${st.txnType} ${st.docNo} from/to "${name}"`,
          targetDestination: 'STORE',
        });
      }
    });
    snapshot.prcOrders.forEach((p) => {
      if (eq(p.customerName, name)) {
        push({
          module: 'Production (PRC)',
          collectionName: FIRESTORE_COLLECTIONS.PRCS,
          recordId: p.id,
          docRef: p.prcNo,
          summary: `PRC ${p.prcNo} for customer "${name}"`,
          targetDestination: 'PRODUCTION',
          targetSubSection: 'SOP_DESK',
        });
      }
    });
    snapshot.outsourceChallans.forEach((oc) => {
      if (eq(oc.vendorName, name)) {
        push({
          module: 'Outsource',
          collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          recordId: oc.id,
          docRef: oc.challanNo,
          summary: `Outsource Challan ${oc.challanNo} with vendor "${name}"`,
          targetDestination: 'OUTSOURCE',
        });
      }
    });
    snapshot.dispatchRecords.forEach((dsp) => {
      if (eq(dsp.customerName, name)) {
        push({
          module: 'Sales / Dispatch',
          collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
          recordId: dsp.id,
          docRef: dsp.dispatchNo,
          summary: `Dispatch ${dsp.dispatchNo} to customer "${name}"`,
          targetDestination: 'SALES',
        });
      }
    });
    (snapshot.salesDocs || []).forEach((sd) => {
      if (eq(sd.customerName, name)) {
        push({
          module: 'Sales',
          collectionName: FIRESTORE_COLLECTIONS.SALES_DOCS,
          recordId: sd.id,
          docRef: sd.docNo,
          summary: `Sales ${sd.docType} ${sd.docNo} for customer "${name}"`,
          targetDestination: 'SALES',
        });
      }
    });

    return { targetLabel: `${pty.partyType}: ${name}`, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.EMPLOYEES) {
    const emp = snapshot.employees.find((e) => e.id === recordId);
    if (!emp) return { targetLabel: 'Employee', links: [] };
    snapshot.processLogs.forEach((l) => {
      if (eq(l.operatorName, emp.name)) {
        push({
          module: 'Production Log',
          collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
          recordId: l.id,
          docRef: l.prcNo,
          summary: `Production log for ${l.prcNo} operated by ${emp.name}`,
          targetDestination: 'PRODUCTION',
        });
      }
    });
    snapshot.qcRecords.forEach((q) => {
      if (eq(q.inspectorName, emp.name)) {
        push({
          module: 'Quality & NDT',
          collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
          recordId: q.id,
          docRef: q.reportNo,
          summary: `QC Report ${q.reportNo} inspected by ${emp.name}`,
          targetDestination: 'QUALITY_NDT',
        });
      }
    });
    snapshot.shiftAttendance.forEach((s) => {
      if (eq(s.empCode, emp.empCode) || eq(s.employeeName, emp.name)) {
        push({
          module: 'Shift Attendance',
          collectionName: FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
          recordId: s.id,
          docRef: s.attendanceDate,
          summary: `Attendance on ${s.attendanceDate} (${s.status})`,
          targetDestination: 'OPERATIONS_LOG',
        });
      }
    });
    snapshot.machineDowntime.forEach((d) => {
      if (eq(d.reportedBy, emp.name) || eq(d.assignedTo, emp.name)) {
        push({
          module: 'Maintenance',
          collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
          recordId: d.id,
          docRef: d.logNo,
          summary: `Maintenance ${d.logNo} (${d.machineName}) involves ${emp.name}`,
          targetDestination: 'MAINTENANCE',
        });
      }
    });
    return { targetLabel: `Employee: ${emp.empCode} ${emp.name}`, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.PRCS) {
    const prc = snapshot.prcOrders.find((p) => p.id === recordId);
    if (!prc) return { targetLabel: 'PRC', links: [] };
    snapshot.processLogs.forEach((l) => {
      if (l.prcId === prc.id || eq(l.prcNo, prc.prcNo)) {
        push({
          module: 'Production Log',
          collectionName: FIRESTORE_COLLECTIONS.PROCESS_LOGS,
          recordId: l.id,
          docRef: l.prcNo,
          summary: `${l.stageName} (${l.acceptedQty} OK)`,
          targetDestination: 'PRODUCTION',
          targetSubSection: 'PRODUCTION_LOG',
        });
      }
    });
    snapshot.outsourceChallans.forEach((oc) => {
      if (eq(oc.prcNo, prc.prcNo)) {
        push({
          module: 'Outsource',
          collectionName: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          recordId: oc.id,
          docRef: oc.challanNo,
          summary: `Jobwork Challan ${oc.challanNo} (${oc.processName})`,
          targetDestination: 'OUTSOURCE',
        });
      }
    });
    snapshot.qcRecords.forEach((q) => {
      if (eq(q.prcNo, prc.prcNo)) {
        push({
          module: 'Quality & NDT',
          collectionName: FIRESTORE_COLLECTIONS.QC_RECORDS,
          recordId: q.id,
          docRef: q.reportNo,
          summary: `QC Report ${q.reportNo} (${q.result})`,
          targetDestination: 'QUALITY_NDT',
        });
      }
    });
    snapshot.dispatchRecords.forEach((d) => {
      if (eq(d.prcNo, prc.prcNo)) {
        push({
          module: 'Packing & Dispatch',
          collectionName: FIRESTORE_COLLECTIONS.DISPATCHES,
          recordId: d.id,
          docRef: d.dispatchNo,
          summary: `Dispatch ${d.dispatchNo} (${d.status})`,
          targetDestination: 'PACKING_DISPATCH',
        });
      }
    });
    snapshot.machineDowntime.forEach((d) => {
      if (eq(d.prcNo, prc.prcNo)) {
        push({
          module: 'Maintenance',
          collectionName: FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
          recordId: d.id,
          docRef: d.logNo,
          summary: `Breakdown ${d.logNo} on ${d.machineName} linked to ${prc.prcNo}`,
          targetDestination: 'MAINTENANCE',
        });
      }
    });
    return { targetLabel: `PRC: ${prc.prcNo}`, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
    const po = snapshot.purchaseDocs.find((p) => p.id === recordId);
    if (!po) return { targetLabel: 'Purchase Document', links: [] };
    snapshot.purchaseDocs.forEach((other) => {
      if (other.id !== po.id && (eq(other.indentRefNo, po.docNo) || eq(other.refNo, po.docNo))) {
        push({
          module: 'Purchase',
          collectionName: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          recordId: other.id,
          docRef: other.docNo,
          summary: `${other.docType} ${other.docNo} references ${po.docNo}`,
          targetDestination: 'PURCHASE',
        });
      }
    });
    snapshot.storeTxns.forEach((st) => {
      if (eq(st.poNo, po.docNo)) {
        push({
          module: 'Store GRN',
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          recordId: st.id,
          docRef: st.docNo,
          summary: `GRN ${st.docNo} received against ${po.docNo}`,
          targetDestination: 'STORE',
          targetSubSection: 'GRN',
        });
      }
    });
    return { targetLabel: `${po.docType}: ${po.docNo}`, links };
  }

  if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
    const st = snapshot.storeTxns.find((s) => s.id === recordId);
    if (!st) return { targetLabel: 'Store Transaction', links: [] };
    if (st.txnType === 'STORE_LOCATION') {
      snapshot.storeTxns.forEach((other) => {
        if (other.txnType !== 'STORE_LOCATION' && (eq(other.location, st.location) || (st.rack && eq(other.rack, st.rack)))) {
          push({
            module: 'Store Transactions',
            collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            recordId: other.id,
            docRef: other.docNo,
            summary: `${other.txnType} ${other.docNo} stored at ${other.location}/${other.rack}`,
            targetDestination: 'STORE',
          });
        }
      });
      return { targetLabel: `Store Location: ${st.location} (${st.rack})`, links };
    }
  }

  if (collectionName === FIRESTORE_COLLECTIONS.IBR_MTCS) {
    (snapshot.ibrLogs || []).forEach((log) => {
      if (log.mtcId === recordId) {
        push({
          module: 'Quality → IBR Logs',
          collectionName: FIRESTORE_COLLECTIONS.IBR_LOGS,
          recordId: log.id,
          docRef: log.orderNo || log.clientName,
          summary: `Consumption log of ${log.qty} sets for ${log.clientName} (${log.status})`,
          targetDestination: 'QUALITY_NDT',
          targetSubSection: 'IBR',
        });
      }
    });
    (snapshot.ibrMoves || []).forEach((mv) => {
      if (mv.mtcId === recordId && !mv.returned) {
        push({
          module: 'Quality → IBR Logistics',
          collectionName: FIRESTORE_COLLECTIONS.IBR_MOVES,
          recordId: mv.id,
          docRef: mv.recNo || mv.invoiceNo || mv.clientName,
          summary: `Physical MTC currently dispatched to ${mv.clientName}`,
          targetDestination: 'QUALITY_NDT',
          targetSubSection: 'IBR',
        });
      }
    });
    return { targetLabel: 'IBR MTC Certificate', links };
  }

  return { targetLabel: 'Record', links };
}
