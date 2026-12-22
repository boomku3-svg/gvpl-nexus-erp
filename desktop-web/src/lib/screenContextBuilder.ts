import {
  ITEM_MASTER_SECTIONS,
  NAV_ITEMS,
  PRODUCTION_SECTIONS,
  PURCHASE_SECTIONS,
  STORE_SECTIONS,
  type CompanyInfo,
  type ConfigMasterRecord,
  type DiagnosticIssue,
  type DispatchRecord,
  type EmployeeRecord,
  type ErpDestination,
  type ErpSmartAlert,
  type ItemMasterSection,
  type ItemRecord,
  type MachineDowntimeRecord,
  type OutsourceChallanRecord,
  type PackingDispatchSection,
  type PartyRecord,
  type PrcRecord,
  type ProcessLogRecord,
  type ProductionSection,
  type PurchaseDocRecord,
  type PurchaseSection,
  type QcRecord,
  type SalesDocRecord,
  type SalesSection,
  type ShiftAttendanceRecord,
  type StoreSection,
  type StoreTxnRecord,
  type UserMasterSection,
  type WorkspaceMember,
} from '../types/erp';
import { resolveModuleExplainGuide } from '../data/aiKnowledgeCatalog';

export interface ScreenSnapshotInput {
  destination: ErpDestination;
  financialYear: string;
  companyInfo: CompanyInfo | null;
  itemSubSection: ItemMasterSection;
  userSubSection: UserMasterSection;
  purchaseSubSection: PurchaseSection;
  storeSubSection: StoreSection;
  productionSubSection: ProductionSection;
  salesSubSection: SalesSection;
  packingDispatchSubSection?: PackingDispatchSection;
  items: ItemRecord[];
  parties: PartyRecord[];
  configMasters: ConfigMasterRecord[];
  employees: EmployeeRecord[];
  members: WorkspaceMember[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  salesDocs: SalesDocRecord[];
  dispatchRecords: DispatchRecord[];
  shiftAttendance: ShiftAttendanceRecord[];
  machineDowntime: MachineDowntimeRecord[];
  diagnostics: DiagnosticIssue[];
  smartAlerts: ErpSmartAlert[];
}

export interface ScreenAnomalyTip {
  id: string;
  severity: 'WARNING' | 'INFO';
  title: string;
  fixPrompt: string;
}

export interface BuiltScreenContext {
  screenKey: string;
  screenTitle: string;
  subTabLabel: string;
  contextText: string;
  quickPrompts: string[];
  anomalyTips: ScreenAnomalyTip[];
}

function captureVisibleViewportText(): string {
  if (typeof document === 'undefined') return '';
  const mainEl = document.querySelector('main');
  if (!mainEl) return '';
  const raw = (mainEl as HTMLElement).innerText || '';
  const cleaned = raw
    .split('\n')
    .map((line) => line.replace(/\s+/g, ' ').trim())
    .filter(Boolean)
    .join('\n');
  if (!cleaned) return '';
  const limit = 3800;
  if (cleaned.length <= limit) return cleaned;
  return `${cleaned.slice(0, limit)}\n[Visible viewport text truncated at ${limit} chars out of ${cleaned.length}]`;
}

function resolveSubTabLabel(input: ScreenSnapshotInput): string {
  switch (input.destination) {
    case 'ITEM_MASTER':
      return ITEM_MASTER_SECTIONS.find((s) => s.id === input.itemSubSection)?.label || input.itemSubSection;
    case 'USER_MASTER':
      return input.userSubSection;
    case 'PURCHASE':
      return PURCHASE_SECTIONS.find((s) => s.id === input.purchaseSubSection)?.label || input.purchaseSubSection;
    case 'STORE':
      return STORE_SECTIONS.find((s) => s.id === input.storeSubSection)?.label || input.storeSubSection;
    case 'PRODUCTION':
      return PRODUCTION_SECTIONS.find((s) => s.id === input.productionSubSection)?.label || input.productionSubSection;
    case 'OUTSOURCE':
      return 'Outsource Jobwork Challans';
    case 'SALES':
      return input.salesSubSection;
    case 'PACKING_DISPATCH':
      return input.packingDispatchSubSection === 'CHALLAN'
        ? 'Delivery Challan & POD'
        : input.packingDispatchSubSection === 'PACKING'
          ? 'Packing Lists'
          : input.packingDispatchSubSection === 'READINESS'
            ? 'QC Gate & Packing Material Stock'
            : 'Dispatch Queue';
    default:
      return '';
  }
}

function detectScreenAnomalies(input: ScreenSnapshotInput): ScreenAnomalyTip[] {
  const tips: ScreenAnomalyTip[] = [];
  switch (input.destination) {
    case 'ITEM_MASTER': {
      const missingMeta = input.items.filter((i) => !i.itemCode || !i.hsnCode || !i.materialGrade);
      if (missingMeta.length > 0) {
        tips.push({
          id: 'item_missing_meta',
          severity: 'WARNING',
          title: `${missingMeta.length} item(s) mein Item Code, HSN ya Material Grade missing hai`,
          fixPrompt: 'Item Master mein kaunse items ke Code, HSN ya Grade missing hain aur kaise theek karein?',
        });
      }
      const noMinStock = input.items.filter((i) => i.demandQty > 0 && i.minStockQty <= 0);
      if (noMinStock.length > 0) {
        tips.push({
          id: 'item_zero_min',
          severity: 'INFO',
          title: `${noMinStock.length} active-demand item(s) par Min Stock 0 set hai`,
          fixPrompt: 'Jin items par demand hai par Min Stock 0 hai unke liye UPDATE_ITEM_MIN_STOCK Action Card do.',
        });
      }
      break;
    }
    case 'ACCOUNT_MASTER': {
      const missingGst = input.parties.filter((p) => p.active && (!p.gstin || !p.state));
      if (missingGst.length > 0) {
        tips.push({
          id: 'party_missing_gst',
          severity: 'WARNING',
          title: `${missingGst.length} active party/parties ka GSTIN ya State missing hai`,
          fixPrompt: 'Kis customer/supplier ka GSTIN aur State missing hai? List dikhao.',
        });
      }
      break;
    }
    case 'STORE': {
      const missingHeat = input.storeTxns.filter((t) => t.txnType === 'GRN' && !t.heatBatchNo);
      if (missingHeat.length > 0) {
        tips.push({
          id: 'store_missing_heat',
          severity: 'WARNING',
          title: `${missingHeat.length} GRN entry mein Heat/Batch No blank hai`,
          fixPrompt: 'Kaunse GRNs mein Heat/Batch No missing hai aur MTC traceability par kya asar padega?',
        });
      }
      break;
    }
    case 'QUALITY_NDT': {
      const holds = input.qcRecords.filter((q) => q.result === 'FAIL' || q.result === 'HOLD');
      if (holds.length > 0) {
        tips.push({
          id: 'qc_holds',
          severity: 'WARNING',
          title: `${holds.length} QC lot(s) FAIL ya HOLD status mein pade hain`,
          fixPrompt: 'FAIL aur HOLD QC reports ka summary aur next CAPA steps batao.',
        });
      }
      break;
    }
    case 'MAINTENANCE': {
      const openDown = input.machineDowntime.filter((m) => m.status !== 'RESOLVED');
      if (openDown.length > 0) {
        tips.push({
          id: 'mnt_open',
          severity: 'WARNING',
          title: `${openDown.length} machine breakdown/PM record abhi open hai`,
          fixPrompt: 'Open breakdowns aur pending PM tasks ko priority wise dikhao.',
        });
      }
      break;
    }
    default: {
      if (input.diagnostics.length > 0) {
        tips.push({
          id: 'diag_warn',
          severity: 'WARNING',
          title: `${input.diagnostics.length} ERP data health diagnostic alert(s) active hain`,
          fixPrompt: 'ERP diagnostic issues scan karke Auto-Fix action card do.',
        });
      }
      break;
    }
  }
  return tips.slice(0, 3);
}

export function buildScreenContext(input: ScreenSnapshotInput): BuiltScreenContext {
  const navTitle = NAV_ITEMS.find((n) => n.id === input.destination)?.title || input.destination;
  const subTabLabel = resolveSubTabLabel(input);
  const screenTitle = subTabLabel ? `${navTitle} (${subTabLabel})` : navTitle;
  const screenKey = `${input.destination}:${subTabLabel || 'MAIN'}:${input.financialYear}`;
  const activeGuide = resolveModuleExplainGuide(
    input.destination,
    input.destination === 'ITEM_MASTER'
      ? input.itemSubSection
      : input.destination === 'PURCHASE'
        ? input.purchaseSubSection
        : input.destination === 'STORE'
          ? input.storeSubSection
          : input.destination === 'PRODUCTION'
            ? input.productionSubSection
            : undefined
  );

  const sections: string[] = [
    `ACTIVE SCREEN: ${screenTitle}`,
    `MODULE ID: ${input.destination} | SUB-TAB: ${subTabLabel || 'Primary View'} | ACTIVE FY: ${input.financialYear}`,
    `COMPANY: ${input.companyInfo?.companyName || 'Ghanshyam Valves Pvt. Ltd.'}`,
    `MODULE GUIDE SUMMARY: ${activeGuide.title} — ${activeGuide.whatItDoes}`,
  ];

  const itemNetShortage = (i: ItemRecord) =>
    Math.max(0, (i.demandQty || 0) + (i.minStockQty || 0) - ((i.stockQty || 0) + (i.wipQty || 0) + (i.poQty || 0)));

  switch (input.destination) {
    case 'DASHBOARD': {
      const lowStock = input.items.filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty);
      const shortages = input.items.filter((i) => itemNetShortage(i) > 0);
      const openPrcs = input.prcOrders.filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED');
      const openPos = input.purchaseDocs.filter((p) => p.docType === 'PO' && p.status !== 'COMPLETED' && p.status !== 'CLOSED');
      const openSales = input.salesDocs.filter((s) => s.docType === 'SALES_ORDER' && s.status !== 'COMPLETED' && s.status !== 'CANCELLED');
      sections.push(
        `DASHBOARD KPIS: Items=${input.items.length}, LowStock=${lowStock.length}, NetShortages=${shortages.length}, OpenPOs=${openPos.length}, ActivePRCs=${openPrcs.length}, OpenSalesOrders=${openSales.length}, OpenOutsource=${input.outsourceChallans.filter((o) => o.status === 'PENDING').length}, Alerts=${input.smartAlerts.length}, Diagnostics=${input.diagnostics.length}`,
        `TOP LOW STOCK / SHORTAGE ITEMS: ${[...shortages, ...lowStock].slice(0, 10).map((i) => `${i.itemName} (Stock ${i.stockQty}, Min ${i.minStockQty}, Shortage ${itemNetShortage(i)} ${i.uom})`).join(' | ') || 'None'}`
      );
      break;
    }

    case 'ITEM_MASTER': {
      const matchingItems = input.items.slice(0, 20).map(
        (i) => `${i.itemCode || '-'} | ${i.itemName} | Type=${i.itemType} | Stock=${i.stockQty} ${i.uom} | Min=${i.minStockQty} | PO=${i.poQty} | WIP=${i.wipQty} | Demand=${i.demandQty} | Shortage=${itemNetShortage(i)}`
      );
      const missingFields = input.items.filter((i) => !i.hsnCode || !i.itemCode || !i.materialGrade).slice(0, 10);
      sections.push(
        `ITEM MASTER (${input.items.length} total items, ${input.configMasters.length} config masters):`,
        ...matchingItems,
        `ITEMS MISSING CODE/HSN/GRADE (${missingFields.length} shown): ${missingFields.map((m) => m.itemName).join(', ') || 'None'}`
      );
      break;
    }

    case 'PURCHASE': {
      const filtered = input.purchaseDocs.filter((p) => {
        if (input.purchaseSubSection === 'PURCHASE_INDENT') return p.docType === 'INDENT';
        if (input.purchaseSubSection === 'PURCHASE_RFQ') return p.docType === 'RFQ';
        return p.docType === 'PO';
      });
      sections.push(
        `PURCHASE (${input.purchaseSubSection}) — ${filtered.length} docs:`,
        ...filtered.slice(0, 18).map(
          (p) => `${p.docNo} | ${p.docDate} | ${p.partyName || 'No Vendor'} | Item=${p.itemName} | Status=${p.status} | Qty=${p.orderQty} | Rec=${p.receiveQty} | Pend=${p.pendingQty} | Net=INR ${Number(p.netAmount || 0).toFixed(2)}`
        )
      );
      break;
    }

    case 'STORE': {
      const lowStock = input.items.filter((i) => i.minStockQty > 0 && i.stockQty <= i.minStockQty);
      sections.push(
        `STORE LEDGER (${input.storeTxns.length} txns in FY ${input.financialYear}):`,
        ...input.storeTxns.slice(0, 18).map(
          (t) => `${t.docNo} (${t.txnType}) | ${t.txnDate} | ${t.itemName} | Qty=${t.qty} ${t.uom || 'NOS'} | Acc=${t.acceptedQty ?? 0} Rej=${t.rejectedQty ?? 0} | Status=${t.status} | Loc=${t.location} | Heat=${t.heatBatchNo || '-'}`
        ),
        `LOW/CRITICAL STOCK ITEMS (${lowStock.length}): ${lowStock.slice(0, 10).map((i) => `${i.itemName} (${i.stockQty}/${i.minStockQty})`).join(', ') || 'None'}`
      );
      break;
    }

    case 'PRODUCTION':
    case 'OUTSOURCE': {
      sections.push(
        `PRODUCTION ORDERS (${input.prcOrders.length} PRCs) | OUTSOURCE CHALLANS (${input.outsourceChallans.length}):`,
        ...input.prcOrders.slice(0, 15).map(
          (p) => `${p.prcNo} (${p.status}) | ${p.productName} | Cust=${p.customerName || 'SELF'} | Stage=${p.currentStage} | Qty=${p.completedQty}/${p.qty} (Rej=${p.rejectedQty}, PendQC=${p.pendingQcQty}) | Target=${p.targetDate}`
        ),
        `OUTSOURCE CHALLANS: ${input.outsourceChallans.slice(0, 10).map((c) => `${c.challanNo} ${c.vendorName} (${c.processName}) Pend=${c.pendingQty}/${c.challanQty} [${c.status}]`).join(' | ') || 'None'}`
      );
      break;
    }

    case 'QUALITY_NDT': {
      const pendingGrnQc = input.storeTxns.filter((t) => t.txnType === 'GRN' && t.status !== 'COMPLETED' && t.status !== 'QC_DONE');
      const firPending = input.prcOrders.filter((p) => p.pendingQcQty > 0);
      sections.push(
        `QUALITY & NDT (${input.qcRecords.length} QC reports, ${pendingGrnQc.length} Pending GRN QC, ${firPending.length} PRCs with Pending FIR):`,
        ...input.qcRecords.slice(0, 16).map(
          (q) => `${q.reportNo} (${q.qcModule || 'HYDRO_NDT'}) | ${q.inspectionDate} | ${q.productName} | PRC/Ref=${q.prcNo || q.refDocNo} | Insp=${q.inspectedQty} Acc=${q.acceptedQty} Rej=${q.rejectedQty} | Result=${q.result} (${q.subStatus || '-'})`
        )
      );
      break;
    }

    case 'SALES':
    case 'PACKING_DISPATCH': {
      sections.push(
        `SALES & DISPATCH (${input.salesDocs.length} Sales Docs, ${input.dispatchRecords.length} Packing/DC):`,
        ...input.salesDocs.slice(0, 16).map(
          (s) => `${s.docNo} (${s.docType}) | ${s.docDate} | ${s.customerName} | Status=${s.status} | Net=${s.currency} ${Number(s.netAmount || 0).toFixed(2)} | Due=${s.deliveryDate || '-'}`
        ),
        `DISPATCH/PACKING: ${input.dispatchRecords.slice(0, 10).map((d) => `${d.dispatchNo} (${d.recordType}) | ${d.customerName} | Qty=${d.totalQty} Boxes=${d.boxCount} | SO=${d.soNo || '-'} | Status=${d.status}`).join(' | ') || 'None'}`
      );
      break;
    }

    case 'NPD': {
      const enquiries = input.salesDocs.filter((s) => s.docType === 'ENQUIRY');
      const npdItems = input.items.filter((i) => i.enquiryStatus === 'NEW_ENQUIRY');
      sections.push(
        `NPD MODULE (${enquiries.length} Enquiries, ${npdItems.length} New Enquiry Items):`,
        ...enquiries.slice(0, 15).map((e) => {
          const samplePrc = input.prcOrders.find(
            (p) => p.soNo === e.docNo || (p.remark || '').toUpperCase().includes(e.docNo.toUpperCase())
          );
          return `${e.docNo} | ${e.customerName} | Feasible=${e.feasibleStatus || 'PENDING'} | SamplePrc=${samplePrc ? `${samplePrc.prcNo} (${samplePrc.status})` : 'NONE'} | Status=${e.status}`;
        })
      );
      break;
    }

    case 'MAINTENANCE': {
      sections.push(
        `MAINTENANCE & PM (${input.machineDowntime.length} records):`,
        ...input.machineDowntime.slice(0, 18).map(
          (m) => `${m.logNo} (${m.recordType || 'BREAKDOWN'}) | ${m.machineName} | Activity/Cause=${m.activityName || m.rootCause || '-'} | Downtime=${m.downtimeMinutes} min | Due=${m.dueDate || '-'} | Status=${m.status}`
        )
      );
      break;
    }

    case 'OPERATIONS_LOG': {
      sections.push(
        `OPERATIONS LOG (Shift Attendance=${input.shiftAttendance.length}, Machine Downtime=${input.machineDowntime.length}):`,
        ...input.shiftAttendance.slice(0, 10).map((a) => `${a.attendanceDate} | ${a.employeeName} | ${a.shift} | ${a.department} | OT=${a.overtimeHours}h | ${a.status}`),
        ...input.machineDowntime.slice(0, 10).map((m) => `${m.logNo} | ${m.logDate} | ${m.machineName} | ${m.downtimeMinutes}m | ${m.rootCause} | ${m.status}`)
      );
      break;
    }

    case 'ALERTS_CENTER': {
      sections.push(
        `SMART ALERTS (${input.smartAlerts.length} active alerts):`,
        ...input.smartAlerts.slice(0, 20).map((a) => `[${a.severity}] ${a.category} — ${a.title}: ${a.message}`)
      );
      break;
    }

    case 'ACCOUNT_MASTER': {
      sections.push(
        `ACCOUNT MASTER (${input.parties.length} parties):`,
        ...input.parties.slice(0, 18).map((p) => `${p.partyType} | ${p.companyName} | ${p.city}, ${p.state} | GSTIN=${p.gstin || 'MISSING'} | Phone=${p.mobile || '-'}`)
      );
      break;
    }

    case 'USER_MASTER': {
      sections.push(
        `USER MASTER (${input.members.length} cloud users, ${input.employees.length} employees):`,
        ...input.members.slice(0, 15).map((m) => `${m.displayName} (${m.email}) | Role=${m.role} | Dept=${m.department || '-'} | Online=${m.online}`),
        `EMPLOYEES (${input.employees.length}): ${input.employees.slice(0, 10).map((e) => `${e.empCode} ${e.name} (${e.designation})`).join(', ')}`
      );
      break;
    }

    default: {
      sections.push(
        `WORKSPACE TOTALS: Items=${input.items.length}, PurchaseDocs=${input.purchaseDocs.length}, StoreTxns=${input.storeTxns.length}, PRCs=${input.prcOrders.length}, QC=${input.qcRecords.length}, SalesDocs=${input.salesDocs.length}, Dispatches=${input.dispatchRecords.length}`
      );
      break;
    }
  }

  if (input.diagnostics.length > 0) {
    sections.push(
      `ACTIVE DIAGNOSTIC WARNINGS (${input.diagnostics.length}):`,
      ...input.diagnostics.slice(0, 8).map((d) => `- [${d.severity}] ${d.title}: ${d.beforeSummary} -> ${d.afterSummary}`)
    );
  }

  const visibleDomText = captureVisibleViewportText();
  if (visibleDomText) {
    sections.push(`VISIBLE ON-SCREEN VIEWPORT TEXT:\n${visibleDomText}`);
  }

  const quickPrompts = buildQuickPromptsForDestination(input.destination, screenTitle);
  const anomalyTips = detectScreenAnomalies(input);

  return {
    screenKey,
    screenTitle,
    subTabLabel,
    contextText: sections.join('\n\n'),
    quickPrompts,
    anomalyTips,
  };
}

function buildQuickPromptsForDestination(dest: ErpDestination, screenTitle: string): string[] {
  const base = [
    `Explain this ${screenTitle} screen step-by-step and what to do next.`,
    `Run a live audit report for ${screenTitle} and suggest urgent Action Cards.`,
  ];
  switch (dest) {
    case 'PURCHASE':
      return [...base, 'Low stock items ke liye Purchase Indent Preview Cards banao.', 'Open POs aur pending quantity ka breakdown table do.'];
    case 'STORE':
      return [...base, 'Low stock items aur pending inspection GRNs ki list do.', 'Store GRN ya RM Issue ka ek editable Action Card draft karo.'];
    case 'PRODUCTION':
    case 'OUTSOURCE':
      return [...base, 'Kaunse PRCs delayed hain aur naya PRC plan karne ka card do.', 'Pending Outsource challans vendor-wise dikhao.'];
    case 'QUALITY_NDT':
      return [...base, 'Pending Inward QC, Rejection Review aur FIR lots ki report do.', 'Hydrostatic Test ya QC record log karne ka Action Card banao.'];
    case 'SALES':
    case 'PACKING_DISPATCH':
      return [...base, 'Overdue Sales Orders aur pending dispatch quantities batao.', 'Nayi Sales Enquiry ya CRM follow-up ka Action Card banao.'];
    case 'NPD':
      return [...base, 'Pending NPD feasibility enquiries aur missing drawings check karo.', 'Enquiry to Sample PRC status report banao.'];
    case 'MAINTENANCE':
      return [...base, 'Top machine breakdown hours aur due PM schedules batao.', 'Machine Breakdown ya PM task schedule karne ka Action Card do.'];
    case 'ITEM_MASTER':
      return [...base, 'Items with Net Shortage ya missing HSN/Code list karo.', 'Naya Item Master record banane ka editable Action Card do.'];
    default:
      return [...base, 'Aaj subah factory mein sabse pehle kya 3 kaam niptaane chahiye?', 'Team Chat par bhejne ke liye Shift Update draft card banao.'];
  }
}
