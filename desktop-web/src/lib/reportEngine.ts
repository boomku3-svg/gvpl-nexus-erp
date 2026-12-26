import {
  buildOrderMonitorLines,
  effectiveDispatchType,
  parseSalesLines,
} from './salesHelpers';
import {
  effectiveQcModule,
  parseQualityDetails,
} from './qualityHelpers';
import {
  buildMachineReportSummaries,
  effectiveRecordType,
  effectiveWorkflowStage,
  parseFlexibleDate,
  parseMaintenanceDateTime,
  parseMaintenanceSpares,
} from './maintenanceHelpers';
import { belongsToFy, getFyDateBounds } from './financialYear';
import { parseLogisticsMeta } from './packingDispatchEngine';
import { classifyEnquiryQueue, findEnquiryLinkedDocs } from './npdValidation';
import { parseBomLines, parseGroupNames } from './imageThumb';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseStoreLineItems } from '../data/storeCatalog';
import { computeMrpRows } from '../data/productionCatalog';
import type { PrcJobCostRow } from './enterpriseEngines';
import type {
  BomDefinitionRecord,
  CompanyInfo,
  ConfigMasterRecord,
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  MachineDowntimeRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../types/erp';

export interface ReportFilterState {
  search: string;
  itemName: string;
  partyName: string;
  machineName: string;
  operatorName: string;
  processName: string;
  reasonName: string;
  dateFrom: string; // yyyy-MM-dd
  dateTo: string;   // yyyy-MM-dd
  statusFilter: string;
  scopeByFy: boolean;
  bomMode: 'ACTUAL_BOM' | 'OLD_COST';
  ratingScope: 'PURCHASE' | 'JOBWORK';
}

export const DEFAULT_REPORT_FILTERS: ReportFilterState = {
  search: '',
  itemName: '',
  partyName: '',
  machineName: '',
  operatorName: '',
  processName: '',
  reasonName: '',
  dateFrom: '',
  dateTo: '',
  statusFilter: '',
  scopeByFy: true,
  bomMode: 'ACTUAL_BOM',
  ratingScope: 'PURCHASE',
};

export interface ReportColumn {
  key: string;
  label: string;
  align?: 'left' | 'right';
  mono?: boolean;
}

export interface ReportSummaryMetric {
  label: string;
  value: string;
  sub?: string;
}

export interface ParetoBarItem {
  reason: string;
  qty: number;
  pct: number;
  cumPct: number;
  vital: boolean;
}

export interface ReportTableRow {
  id: string;
  cells: Record<string, string | number>;
  statusCellKey?: string;
}

export interface GeneratedReportResult {
  reportKey: string;
  title: string;
  subtitle: string;
  columns: ReportColumn[];
  rows: ReportTableRow[];
  summaryMetrics: ReportSummaryMetric[];
  paretoBars?: ParetoBarItem[];
  bomHeaderInfo?: {
    finishGood: string;
    groupNames: string;
    modeLabel: string;
    totalWeightKg: number;
    totalUnitCost: number;
    storedPrice: number;
  };
}

export interface ReportDataset {
  companyInfo: CompanyInfo | null;
  items: ItemRecord[];
  parties: PartyRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcs: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
  salesDocs: SalesDocRecord[];
  machineDowntimes: MachineDowntimeRecord[];
  configMasters: ConfigMasterRecord[];
  financeVouchers?: FinanceVoucherRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  selectedFy: string;
}

export function safeDiv(num: number, den: number, fallback = 0): number {
  if (!Number.isFinite(num) || !Number.isFinite(den) || den <= 0) return fallback;
  const out = num / den;
  return Number.isFinite(out) ? out : fallback;
}

export function fmt2(n: number): string {
  const clean = Number.isFinite(n) ? n : 0;
  return clean.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function fmt0(n: number): string {
  const clean = Number.isFinite(n) ? n : 0;
  return Math.round(clean).toLocaleString('en-IN');
}

export function parseDateToEpoch(raw?: string): number | null {
  if (!raw || !raw.trim()) return null;
  const token = raw.trim().split(' ')[0];
  const dmy = token.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (dmy) {
    const dt = new Date(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1]));
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  const iso = token.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (iso) {
    const dt = new Date(Number(iso[1]), Number(iso[2]) - 1, Number(iso[3]));
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  const parsed = parseFlexibleDate(raw);
  return parsed ? parsed.getTime() : null;
}

function inDateRange(rawDate: string | undefined, fromIso: string, toIso: string): boolean {
  if (!fromIso && !toIso) return true;
  const epoch = parseDateToEpoch(rawDate);
  if (epoch === null) return false;
  if (fromIso) {
    const f = parseDateToEpoch(fromIso);
    if (f !== null && epoch < f) return false;
  }
  if (toIso) {
    const t = parseDateToEpoch(toIso);
    if (t !== null && epoch > t + 86_399_999) return false;
  }
  return true;
}

function isNotCancelled(status?: string | null): boolean {
  return String(status || '').trim().toUpperCase() !== 'CANCELLED';
}

function inFyScope(ds: ReportDataset, filters: ReportFilterState, docNo?: string, dateStr?: string): boolean {
  if (!filters.scopeByFy || !ds.selectedFy) return true;
  return belongsToFy(ds.selectedFy, docNo, dateStr);
}

function matchesStatusFilter(candidate: string | undefined, statusFilter?: string): boolean {
  const sf = (statusFilter || '').trim().toUpperCase();
  if (!sf) return true;
  return String(candidate || '').trim().toUpperCase() === sf;
}

function matchesFilter(candidate: string | undefined, filterVal: string): boolean {
  if (!filterVal.trim()) return true;
  return (candidate || '').trim().toLowerCase() === filterVal.trim().toLowerCase();
}

function matchesSearch(haystackParts: Array<string | number | undefined>, q: string): boolean {
  const clean = q.trim().toLowerCase();
  if (!clean) return true;
  const hay = haystackParts.map((p) => String(p ?? '')).join(' ').toLowerCase();
  return clean.split(/\s+/).every((tok) => hay.includes(tok));
}

function latestPurchaseRateMap(
  items: ItemRecord[],
  purchaseDocs: PurchaseDocRecord[],
  storeTxns: StoreTxnRecord[]
): Map<string, number> {
  const rateMap = new Map<string, number>();
  items.forEach((it) => {
    const key = it.itemName.trim().toLowerCase();
    if (key && Number(it.price || 0) > 0) {
      rateMap.set(key, Number(it.price || 0));
    }
  });
  const sortedPos = [...purchaseDocs]
    .filter((d) => d.docType === 'PO' && isNotCancelled(d.status))
    .sort((a, b) => (parseDateToEpoch(a.docDate) || 0) - (parseDateToEpoch(b.docDate) || 0));
  sortedPos.forEach((po) => {
    const lines = parsePurchaseLineItems(po);
    if (lines.length > 0) {
      lines.forEach((ln) => {
        const k = ln.itemName.trim().toLowerCase();
        if (k && Number(ln.rate || 0) > 0) rateMap.set(k, Number(ln.rate));
      });
    } else if (po.itemName && Number(po.rate || 0) > 0) {
      rateMap.set(po.itemName.trim().toLowerCase(), Number(po.rate));
    }
  });
  const sortedGrns = [...storeTxns]
    .filter((t) => t.txnType === 'GRN' && isNotCancelled(t.status))
    .sort((a, b) => (parseDateToEpoch(a.txnDate) || 0) - (parseDateToEpoch(b.txnDate) || 0));
  sortedGrns.forEach((grn) => {
    const lines = parseStoreLineItems(grn);
    lines.forEach((ln) => {
      const k = ln.itemName.trim().toLowerCase();
      const rate = Number(ln.price || grn.price || 0);
      if (k && rate > 0) rateMap.set(k, rate);
    });
  });
  return rateMap;
}

export function reportUsesFilters(reportKey: string): {
  item: boolean;
  party: boolean;
  partyLabel: string;
  machine: boolean;
  operator: boolean;
  process: boolean;
  reason: boolean;
  dateRange: boolean;
  status: boolean;
  scopeByFy: boolean;
  bomMode: boolean;
  ratingScope: boolean;
} {
  return {
    item: [
      'rpt:purchase:enquiry_register',
      'rpt:purchase:purchase_order_monitoring',
      'rpt:purchase:purchase_inward',
      'rpt:purchase:supplier_wise_item',
      'rpt:purchase:incoming_rejection_short',
      'rpt:store:stock_register',
      'rpt:store:issue_register',
      'rpt:store:inventory_monitoring',
      'rpt:store:bill_of_material',
      'rpt:production:prc_register',
      'rpt:production:outsource_register',
      'rpt:production:stage_wise_production',
      'rpt:production:production_analysis',
      'rpt:production:production_log_sheet',
      'rpt:quality:rejection_monitoring',
      'rpt:quality:cost_of_poor_quality',
      'rpt:sales:order_monitoring',
      'rpt:sales:quotation_pipeline',
      'rpt:sales:dispatch_pod_register',
      'rpt:npd:feasibility_pipeline',
    ].includes(reportKey),
    party: [
      'rpt:purchase:enquiry_register',
      'rpt:purchase:purchase_order_monitoring',
      'rpt:purchase:purchase_inward',
      'rpt:purchase:supplier_wise_item',
      'rpt:purchase:incoming_rejection_short',
      'rpt:production:outsource_register',
      'rpt:quality:supplier_rating_summary',
      'rpt:quality:supplier_rating',
      'rpt:quality:vendor_rating',
      'rpt:sales:order_monitoring',
      'rpt:sales:quotation_pipeline',
      'rpt:sales:dispatch_pod_register',
      'rpt:accounts:gst_aging_register',
      'rpt:npd:feasibility_pipeline',
    ].includes(reportKey),
    partyLabel:
      reportKey === 'rpt:sales:order_monitoring' ||
      reportKey === 'rpt:sales:quotation_pipeline' ||
      reportKey === 'rpt:sales:dispatch_pod_register' ||
      reportKey === 'rpt:npd:feasibility_pipeline'
        ? 'Customer'
        : reportKey === 'rpt:accounts:gst_aging_register'
          ? 'Party / Account'
          : reportKey === 'rpt:production:outsource_register' || reportKey === 'rpt:quality:vendor_rating'
            ? 'Jobwork Vendor'
            : 'Supplier / Party',
    machine: [
      'rpt:production:production_log_sheet',
      'rpt:production:down_time_report',
      'rpt:production:oee_register',
      'rpt:maintenance:machine_report',
      'rpt:maintenance:maintenance_log_book',
      'rpt:maintenance:breakdown_maintenance_register',
    ].includes(reportKey),
    operator: [
      'rpt:production:production_log_sheet',
      'rpt:production:oee_register',
    ].includes(reportKey),
    process: [
      'rpt:production:outsource_register',
      'rpt:production:stage_wise_production',
      'rpt:production:production_log_sheet',
    ].includes(reportKey),
    reason: [
      'rpt:production:down_time_report',
      'rpt:quality:rejection_monitoring',
      'rpt:quality:pareto_analysis_report',
      'rpt:maintenance:breakdown_maintenance_register',
    ].includes(reportKey),
    dateRange: reportKey !== 'rpt:store:inventory_monitoring' && reportKey !== 'rpt:store:bill_of_material',
    status: [
      'rpt:purchase:enquiry_register',
      'rpt:purchase:purchase_order_monitoring',
      'rpt:production:prc_register',
      'rpt:production:outsource_register',
      'rpt:maintenance:maintenance_log_book',
      'rpt:maintenance:breakdown_maintenance_register',
      'rpt:sales:order_monitoring',
      'rpt:sales:quotation_pipeline',
      'rpt:sales:dispatch_pod_register',
      'rpt:accounts:gst_aging_register',
      'rpt:npd:feasibility_pipeline',
    ].includes(reportKey),
    scopeByFy: reportKey !== 'rpt:store:bill_of_material',
    bomMode: reportKey === 'rpt:store:bill_of_material',
    ratingScope: reportKey === 'rpt:quality:supplier_rating_summary',
  };
}

export function generateReport(
  reportKey: string,
  ds: ReportDataset,
  filters: ReportFilterState
): GeneratedReportResult {
  const { items, configMasters } = ds;
  const purchaseDocs = ds.purchaseDocs.filter(
    (d) => isNotCancelled(d.status) && inFyScope(ds, filters, d.docNo, d.docDate)
  );
  const storeTxns = ds.storeTxns.filter(
    (t) => isNotCancelled(t.status) && inFyScope(ds, filters, t.docNo, t.txnDate)
  );
  const prcs = ds.prcs.filter(
    (p) => isNotCancelled(p.status) && inFyScope(ds, filters, p.prcNo, p.prcDate)
  );
  const processLogs = ds.processLogs.filter((l) => inFyScope(ds, filters, l.prcNo, l.logDate));
  const outsourceChallans = ds.outsourceChallans.filter(
    (c) => isNotCancelled(c.status) && inFyScope(ds, filters, c.challanNo, c.challanDate)
  );
  const qcRecords = ds.qcRecords.filter((q) => inFyScope(ds, filters, q.reportNo, q.inspectionDate));
  const dispatches = ds.dispatches.filter(
    (d) => isNotCancelled(d.status) && inFyScope(ds, filters, d.dispatchNo, d.dispatchDate)
  );
  const salesDocs = ds.salesDocs.filter(
    (s) => isNotCancelled(s.status) && inFyScope(ds, filters, s.docNo, s.docDate)
  );
  const machineDowntimes = ds.machineDowntimes.filter((m) =>
    inFyScope(ds, filters, m.logNo, m.logDate || m.lastMaintenanceDate || m.scheduleDate)
  );
  const financeVouchers = (ds.financeVouchers || []).filter(
    (v) => isNotCancelled(v.status) && inFyScope(ds, filters, v.voucherNo, v.voucherDate)
  );

  // ==================== 1. PURCHASE REPORTS (5) ====================
  if (reportKey === 'rpt:purchase:enquiry_register') {
    const rfqs = purchaseDocs.filter((d) => d.docType === 'RFQ');
    const rows: ReportTableRow[] = [];
    const seenDocs = new Set<string>();
    const quotedDocs = new Set<string>();
    rfqs.forEach((d) => {
      if (!inDateRange(d.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(d.partyName, filters.partyName)) return;
      if (!matchesStatusFilter(d.status, filters.statusFilter)) return;
      const lines = parsePurchaseLineItems(d);
      const effectiveLines =
        lines.length > 0
          ? lines
          : [
              {
                id: '0',
                itemType: '',
                itemName: d.itemName,
                hsnCode: '',
                materialGrade: '',
                uom: d.uom || 'NOS',
                qty: d.orderQty,
                receiveQty: 0,
                rate: d.rate,
                discountPercent: 0,
                gstPercent: 18,
                deliveryDate: d.deliveryDate,
                remark: '',
                shortClosed: false,
              },
            ];
      effectiveLines.forEach((ln, idx) => {
        if (!matchesFilter(ln.itemName, filters.itemName)) return;
        if (!matchesSearch([d.docNo, d.partyName, ln.itemName, d.quotNo, d.feasible, d.status], filters.search)) return;
        seenDocs.add(d.id || d.docNo);
        if (d.status === 'QUOTATION_RECEIVED' || d.status === 'APPROVED' || d.status === 'COMPLETED') {
          quotedDocs.add(d.id || d.docNo);
        }
        rows.push({
          id: `${d.id}_${idx}`,
          statusCellKey: 'status',
          cells: {
            docNo: d.docNo,
            docDate: d.docDate,
            partyName: d.partyName || '-',
            itemName: ln.itemName || '-',
            uom: ln.uom || 'NOS',
            qty: fmt2(ln.qty),
            quotedRate: fmt2(ln.rate),
            quotNo: d.quotNo || '-',
            feasible: d.feasible || 'PENDING',
            leadTime: `${d.leadTimeDays || 0} d`,
            status: d.status,
          },
        });
      });
    });
    return {
      reportKey,
      title: 'Purchase Enquiry (RFQ) Register',
      subtitle: `${rows.length} RFQ line(s) across ${seenDocs.size} active RFQs`,
      columns: [
        { key: 'docNo', label: 'RFQ No', mono: true },
        { key: 'docDate', label: 'Date', mono: true },
        { key: 'partyName', label: 'Supplier' },
        { key: 'itemName', label: 'Item Description' },
        { key: 'uom', label: 'UOM' },
        { key: 'qty', label: 'Enq Qty', align: 'right', mono: true },
        { key: 'quotedRate', label: 'Quote Rate', align: 'right', mono: true },
        { key: 'quotNo', label: 'Quot Ref', mono: true },
        { key: 'feasible', label: 'Feasible' },
        { key: 'leadTime', label: 'Lead Time', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total RFQs', value: String(seenDocs.size) },
        { label: 'Line Entries', value: String(rows.length) },
        { label: 'Quotations Received', value: String(quotedDocs.size) },
        { label: 'Response Rate', value: `${fmt2(safeDiv(quotedDocs.size * 100, seenDocs.size))}%` },
      ],
    };
  }

  if (reportKey === 'rpt:purchase:purchase_order_monitoring') {
    const pos = purchaseDocs.filter((d) => d.docType === 'PO');
    const rows: ReportTableRow[] = [];
    let totalOrd = 0;
    let totalRec = 0;
    let totalPend = 0;
    let totalNet = 0;
    pos.forEach((po) => {
      if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(po.partyName, filters.partyName)) return;
      const lines = parsePurchaseLineItems(po);
      const effectiveLines =
        lines.length > 0
          ? lines
          : [
              {
                id: '0',
                itemType: '',
                itemName: po.itemName,
                hsnCode: '',
                materialGrade: '',
                uom: po.uom || 'NOS',
                qty: po.orderQty,
                receiveQty: po.receiveQty,
                rate: po.rate,
                discountPercent: po.discount,
                gstPercent: 18,
                deliveryDate: po.deliveryDate,
                remark: '',
                shortClosed: false,
              },
            ];
      effectiveLines.forEach((ln, idx) => {
        if (!matchesFilter(ln.itemName, filters.itemName)) return;
        const pend = ln.shortClosed ? 0 : Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0));
        const effStatus = ln.shortClosed ? 'SHORT_CLOSED' : pend <= 0 ? 'COMPLETED' : po.status;
        if (!matchesStatusFilter(effStatus, filters.statusFilter)) return;
        if (!matchesSearch([po.docNo, po.partyName, ln.itemName, po.indentRefNo, effStatus], filters.search)) return;
        const qty = Number(ln.qty || 0);
        const disc = Math.min(100, Math.max(0, Number(ln.discountPercent || 0)));
        const lineAmt = qty * Number(ln.rate || 0) * (1 - disc / 100);
        totalOrd += qty;
        totalRec += Number(ln.receiveQty || 0);
        totalPend += pend;
        totalNet += lineAmt;
        rows.push({
          id: `${po.id}_${idx}`,
          statusCellKey: 'status',
          cells: {
            docNo: po.docNo,
            docDate: po.docDate,
            deliveryDate: ln.deliveryDate || po.deliveryDate || '-',
            partyName: po.partyName || '-',
            itemName: ln.itemName || '-',
            uom: ln.uom || 'NOS',
            orderQty: fmt2(qty),
            receiveQty: fmt2(ln.receiveQty),
            pendingQty: fmt2(pend),
            rate: fmt2(ln.rate),
            amount: fmt2(lineAmt),
            status: effStatus,
          },
        });
      });
    });
    return {
      reportKey,
      title: 'Purchase Order Monitoring',
      subtitle: 'Live PO vs GRN received, discounted line value & open balance qty',
      columns: [
        { key: 'docNo', label: 'PO No', mono: true },
        { key: 'docDate', label: 'PO Date', mono: true },
        { key: 'deliveryDate', label: 'Due Date', mono: true },
        { key: 'partyName', label: 'Supplier' },
        { key: 'itemName', label: 'Item' },
        { key: 'uom', label: 'UOM' },
        { key: 'orderQty', label: 'Order Qty', align: 'right', mono: true },
        { key: 'receiveQty', label: 'Recv Qty', align: 'right', mono: true },
        { key: 'pendingQty', label: 'Pending Qty', align: 'right', mono: true },
        { key: 'rate', label: 'Rate', align: 'right', mono: true },
        { key: 'amount', label: 'Taxable Value', align: 'right', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'PO Lines', value: String(rows.length) },
        { label: 'Ordered Qty', value: fmt2(totalOrd) },
        { label: 'Pending Balance', value: fmt2(totalPend), sub: `Recv: ${fmt2(totalRec)}` },
        { label: 'Fulfillment', value: `${fmt2(safeDiv(totalRec * 100, totalOrd))}%`, sub: `INR ${fmt0(totalNet)}` },
      ],
    };
  }

  if (reportKey === 'rpt:purchase:purchase_inward') {
    const grns = storeTxns.filter((t) => t.txnType === 'GRN');
    const rows: ReportTableRow[] = [];
    let totalQty = 0;
    let totalVal = 0;
    grns.forEach((g) => {
      if (!inDateRange(g.txnDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(g.partyName, filters.partyName)) return;
      const lines = parseStoreLineItems(g);
      lines.forEach((ln, idx) => {
        if (!matchesFilter(ln.itemName, filters.itemName)) return;
        const batch = ln.heatBatchNo || g.heatBatchNo || '-';
        const poRef = ln.poNo || g.poNo || '-';
        if (!matchesSearch([g.docNo, g.partyName, poRef, g.challanInvNo, ln.itemName, batch], filters.search)) return;
        const qty = Number(ln.qty || 0);
        const rate = Number(ln.price || g.price || 0);
        const amt = qty * rate;
        totalQty += qty;
        totalVal += amt;
        const loc = `${ln.location || g.location}${(ln.rack || g.rack) ? ` / ${ln.rack || g.rack}` : ''}`;
        rows.push({
          id: `${g.id}_${idx}`,
          statusCellKey: 'status',
          cells: {
            docNo: g.docNo,
            txnDate: g.txnDate,
            partyName: g.partyName || '-',
            poNo: poRef,
            challanInvNo: g.challanInvNo || '-',
            itemName: ln.itemName,
            heatBatchNo: batch,
            qty: fmt2(qty),
            rate: fmt2(rate),
            amount: fmt2(amt),
            location: loc || '-',
            status: g.status,
          },
        });
      });
    });
    return {
      reportKey,
      title: 'Purchase Inward (GRN) Register',
      subtitle: 'Line-by-line material inward receipts with bill, heat/batch & valuation',
      columns: [
        { key: 'docNo', label: 'GRN No', mono: true },
        { key: 'txnDate', label: 'GRN Date', mono: true },
        { key: 'partyName', label: 'Supplier' },
        { key: 'poNo', label: 'PO No', mono: true },
        { key: 'challanInvNo', label: 'Challan/Inv', mono: true },
        { key: 'itemName', label: 'Item' },
        { key: 'heatBatchNo', label: 'Heat/Batch', mono: true },
        { key: 'qty', label: 'Recv Qty', align: 'right', mono: true },
        { key: 'rate', label: 'Rate', align: 'right', mono: true },
        { key: 'amount', label: 'Amount', align: 'right', mono: true },
        { key: 'location', label: 'Store Bin' },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'GRN Line Entries', value: String(rows.length) },
        { label: 'Total Inward Qty', value: fmt2(totalQty) },
        { label: 'Total Purchase Value', value: `INR ${fmt0(totalVal)}` },
        { label: 'Avg Line Value', value: `INR ${fmt0(safeDiv(totalVal, rows.length))}` },
      ],
    };
  }

  if (reportKey === 'rpt:purchase:supplier_wise_item') {
    const map = new Map<string, { party: string; item: string; uom: string; lastRate: number; minRate: number; maxRate: number; totalQty: number; totalVal: number; poCount: number; lastDate: string; lastEpoch: number }>();
    purchaseDocs.filter((d) => d.docType === 'PO').forEach((po) => {
      if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(po.partyName, filters.partyName)) return;
      const lines = parsePurchaseLineItems(po);
      const list =
        lines.length > 0
          ? lines
          : [
              {
                id: '0',
                itemType: '',
                itemName: po.itemName,
                hsnCode: '',
                materialGrade: '',
                uom: po.uom || 'NOS',
                qty: po.orderQty,
                receiveQty: po.receiveQty,
                rate: po.rate,
                discountPercent: po.discount || 0,
                gstPercent: 18,
                deliveryDate: po.deliveryDate,
                remark: '',
                shortClosed: false,
              },
            ];
      const epoch = parseDateToEpoch(po.docDate) || 0;
      list.forEach((ln) => {
        if (!ln.itemName.trim()) return;
        if (!matchesFilter(ln.itemName, filters.itemName)) return;
        const k = `${po.partyName.trim().toLowerCase()}||${ln.itemName.trim().toLowerCase()}`;
        const prev = map.get(k);
        const disc = Math.min(100, Math.max(0, Number(ln.discountPercent || 0)));
        const rate = Number(ln.rate || 0) * (1 - disc / 100);
        const qty = Number(ln.qty || 0);
        if (!prev) {
          map.set(k, {
            party: po.partyName || '-',
            item: ln.itemName,
            uom: ln.uom || 'NOS',
            lastRate: rate,
            minRate: rate,
            maxRate: rate,
            totalQty: qty,
            totalVal: qty * rate,
            poCount: 1,
            lastDate: po.docDate,
            lastEpoch: epoch,
          });
        } else {
          prev.totalQty += qty;
          prev.totalVal += qty * rate;
          prev.poCount += 1;
          if (rate > 0 && (prev.minRate === 0 || rate < prev.minRate)) prev.minRate = rate;
          if (rate > prev.maxRate) prev.maxRate = rate;
          if (epoch >= prev.lastEpoch && rate > 0) {
            prev.lastRate = rate;
            prev.lastDate = po.docDate;
            prev.lastEpoch = epoch;
          }
        }
      });
    });
    const rows: ReportTableRow[] = [];
    Array.from(map.entries()).forEach(([k, v]) => {
      if (!matchesSearch([v.party, v.item, v.uom], filters.search)) return;
      rows.push({
        id: k,
        cells: {
          partyName: v.party,
          itemName: v.item,
          uom: v.uom,
          poCount: v.poCount,
          totalQty: fmt2(v.totalQty),
          lastRate: fmt2(v.lastRate),
          avgRate: fmt2(safeDiv(v.totalVal, v.totalQty)),
          minRate: fmt2(v.minRate),
          maxRate: fmt2(v.maxRate),
          totalSpend: fmt2(v.totalVal),
          lastPoDate: v.lastDate,
        },
      });
    });
    const totalSpend = Array.from(map.values()).reduce((s, v) => s + v.totalVal, 0);
    return {
      reportKey,
      title: 'Supplier Wise Item & Item Wise Supplier',
      subtitle: 'Purchase rate benchmark, PO frequency and spend matrix',
      columns: [
        { key: 'partyName', label: 'Supplier Name' },
        { key: 'itemName', label: 'Item Description' },
        { key: 'uom', label: 'UOM' },
        { key: 'poCount', label: 'POs', align: 'right', mono: true },
        { key: 'totalQty', label: 'Total Qty', align: 'right', mono: true },
        { key: 'lastRate', label: 'Last Rate', align: 'right', mono: true },
        { key: 'avgRate', label: 'Avg Rate', align: 'right', mono: true },
        { key: 'minRate', label: 'Min Rate', align: 'right', mono: true },
        { key: 'maxRate', label: 'Max Rate', align: 'right', mono: true },
        { key: 'totalSpend', label: 'Total Spend', align: 'right', mono: true },
        { key: 'lastPoDate', label: 'Last PO', mono: true },
      ],
      rows,
      summaryMetrics: [
        { label: 'Supplier-Item Pairs', value: String(rows.length) },
        { label: 'Unique Suppliers', value: String(new Set(rows.map((r) => r.cells.partyName)).size) },
        { label: 'Unique Items', value: String(new Set(rows.map((r) => r.cells.itemName)).size) },
        { label: 'Cumulative Spend', value: `INR ${fmt0(totalSpend)}` },
      ],
    };
  }

  if (reportKey === 'rpt:purchase:incoming_rejection_short') {
    const rows: ReportTableRow[] = [];
    const handledGrnNos = new Set<string>();
    let sumRej = 0;
    let sumShort = 0;
    qcRecords
      .filter((q) => effectiveQcModule(q) === 'INWARD_QC')
      .forEach((q) => {
        if (q.refDocNo) handledGrnNos.add(q.refDocNo.trim().toUpperCase());
        const d = parseQualityDetails(q.detailsJson);
        const rej = Number(q.rejectedQty || 0);
        const sh = Number(d.shortQty || 0);
        if (rej <= 0 && sh <= 0 && q.result === 'PASS') return;
        if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(q.partyName, filters.partyName)) return;
        if (!matchesFilter(q.productName, filters.itemName)) return;
        if (!matchesSearch([q.reportNo, q.partyName, q.productName, q.refDocNo, d.poNo, q.remarks], filters.search)) return;
        sumRej += rej;
        sumShort += sh;
        rows.push({
          id: q.id,
          statusCellKey: 'result',
          cells: {
            reportNo: q.reportNo,
            date: q.inspectionDate,
            partyName: q.partyName || '-',
            poNo: d.poNo || '-',
            grnNo: q.refDocNo || '-',
            itemName: q.productName,
            billQty: fmt2(q.inspectedQty),
            acceptedQty: fmt2(q.acceptedQty),
            rejectedQty: fmt2(rej),
            shortQty: fmt2(sh),
            result: q.result,
            remark: q.remarks || d.rejectReason || '-',
          },
        });
      });
    // Only surface GRNs with explicit rejectedQty if not already captured by INWARD_QC (prevents double-counting)
    storeTxns
      .filter((t) => t.txnType === 'GRN' && Number(t.rejectedQty || 0) > 0)
      .forEach((t) => {
        if (t.docNo && handledGrnNos.has(t.docNo.trim().toUpperCase())) return;
        if (!inDateRange(t.txnDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(t.partyName, filters.partyName)) return;
        const lines = parseStoreLineItems(t);
        const matchedLine = lines.find((ln) => !filters.itemName || matchesFilter(ln.itemName, filters.itemName));
        if (filters.itemName && !matchedLine) return;
        const displayItem = matchedLine?.itemName || lines[0]?.itemName || t.itemName || '-';
        if (!matchesSearch([t.docNo, t.partyName, displayItem, t.poNo], filters.search)) return;
        const rejQty = Number(t.rejectedQty || 0);
        sumRej += rejQty;
        rows.push({
          id: `grn_${t.id}`,
          statusCellKey: 'result',
          cells: {
            reportNo: `GRN-${t.docNo}`,
            date: t.txnDate,
            partyName: t.partyName || '-',
            poNo: t.poNo || '-',
            grnNo: t.docNo,
            itemName: displayItem,
            billQty: fmt2(t.qty),
            acceptedQty: fmt2(t.acceptedQty ?? Math.max(0, t.qty - rejQty)),
            rejectedQty: fmt2(rejQty),
            shortQty: '0.00',
            result: 'REJECTED',
            remark: t.remark || '-',
          },
        });
      });
    return {
      reportKey,
      title: 'Incoming Rejection / Short Report',
      subtitle: 'Inward QC rejections & short receipt discrepancies (deduplicated against GRNs)',
      columns: [
        { key: 'reportNo', label: 'IQC / Ref No', mono: true },
        { key: 'date', label: 'Date', mono: true },
        { key: 'partyName', label: 'Supplier' },
        { key: 'poNo', label: 'PO No', mono: true },
        { key: 'grnNo', label: 'GRN No', mono: true },
        { key: 'itemName', label: 'Item' },
        { key: 'billQty', label: 'Inward Qty', align: 'right', mono: true },
        { key: 'acceptedQty', label: 'Ok Qty', align: 'right', mono: true },
        { key: 'rejectedQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'shortQty', label: 'Short Qty', align: 'right', mono: true },
        { key: 'result', label: 'Result' },
        { key: 'remark', label: 'Remark' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Discrepancy Lots', value: String(rows.length) },
        { label: 'Total Rejected', value: fmt2(sumRej) },
        { label: 'Total Short', value: fmt2(sumShort) },
        { label: 'Total Shortfall', value: fmt2(sumRej + sumShort) },
      ],
    };
  }

  // ==================== 2. STORE REPORTS (4) ====================
  if (reportKey === 'rpt:store:stock_register') {
    const fyBounds = filters.scopeByFy && ds.selectedFy ? getFyDateBounds(ds.selectedFy) : null;
    const windowStart = filters.dateFrom
      ? parseDateToEpoch(filters.dateFrom)
      : fyBounds
        ? parseDateToEpoch(fyBounds.startIso)
        : null;
    const windowEnd = filters.dateTo
      ? (parseDateToEpoch(filters.dateTo) ?? 0) + 86_399_999
      : fyBounds && !filters.dateFrom
        ? (parseDateToEpoch(fyBounds.endIso) ?? 0) + 86_399_999
        : null;
    const isWindowBounded = Boolean(windowStart !== null || windowEnd !== null);

    // Build pre-window opening, in-window inward & outward deltas across ALL non-cancelled movements
    const statsByItem = new Map<string, { opening: number; inward: number; issued: number }>();
    const touchStat = (nameKey: string) => {
      if (!nameKey) return null;
      let cur = statsByItem.get(nameKey);
      if (!cur) {
        cur = { opening: 0, inward: 0, issued: 0 };
        statsByItem.set(nameKey, cur);
      }
      return cur;
    };

    const classifyWindow = (epoch: number | null): 'BEFORE' | 'IN' | 'AFTER' => {
      if (!isWindowBounded) return 'IN';
      if (epoch === null) return 'BEFORE';
      if (windowStart !== null && epoch < windowStart) return 'BEFORE';
      if (windowEnd !== null && epoch > windowEnd) return 'AFTER';
      return 'IN';
    };

    ds.storeTxns
      .filter((t) => isNotCancelled(t.status))
      .forEach((t) => {
        const epoch = parseDateToEpoch(t.txnDate);
        const bucket = classifyWindow(epoch);
        if (bucket === 'AFTER') return;
        const lines = parseStoreLineItems(t);
        const totalLineQty = lines.reduce((s, ln) => s + Math.max(0, Number(ln.qty || 0)), 0);
        const docReturn = Math.max(0, Number(t.returnQty || 0));

        lines.forEach((ln) => {
          const cur = touchStat(ln.itemName.trim().toLowerCase());
          if (!cur) return;
          const rawQty = Math.max(0, Number(ln.qty || 0));
          const type = String(t.txnType || '').toUpperCase();

          if (type === 'OPENING_STOCK') {
            cur.opening += rawQty;
            return;
          }
          let signedDelta = 0;
          if (type === 'GRN') {
            if (String(t.status || '').toUpperCase() === 'PENDING' && Number(t.acceptedQty || 0) <= 0) {
              return;
            }
            if (lines.length === 1 && Number(t.acceptedQty || 0) > 0) {
              signedDelta = Number(t.acceptedQty);
            } else if (lines.length === 1 && Number(t.rejectedQty || 0) > 0) {
              signedDelta = Math.max(0, rawQty - Number(t.rejectedQty));
            } else {
              signedDelta = rawQty;
            }
          } else if (type === 'INSPECTION' || type === 'FINAL_INSPECTION') {
            signedDelta = lines.length === 1 && Number(t.acceptedQty || 0) > 0 ? Number(t.acceptedQty) : rawQty;
          } else if (type === 'RM_ISSUE' || type === 'TOOL_ISSUE' || type === 'OUT_CHALLAN') {
            const propRet =
              lines.length <= 1 ? docReturn : totalLineQty > 0 ? docReturn * (rawQty / totalLineQty) : 0;
            signedDelta = -Math.max(0, rawQty - propRet);
          } else if (type === 'MANUAL_REJECTION' || type === 'REJECTION_SCRAP') {
            signedDelta = -rawQty;
          } else if (type === 'STOCK_VERIFICATION') {
            const stUpper = String(t.status || '').toUpperCase();
            if (stUpper !== 'APPROVED' && stUpper !== 'VERIFIED' && stUpper !== 'COMPLETED') {
              return;
            }
            const physical = Number(t.acceptedQty || 0) > 0 ? Number(t.acceptedQty) : rawQty;
            signedDelta = physical - (Number(t.stockBefore) || 0);
          } else if (type === 'STOCK_ADJUSTMENT') {
            const rawSigned = Number(ln.qty || t.qty || 0);
            signedDelta = rawSigned;
          }

          if (bucket === 'BEFORE') {
            cur.opening += signedDelta;
          } else {
            if (signedDelta >= 0) cur.inward += signedDelta;
            else cur.issued += Math.abs(signedDelta);
          }
        });
      });

    ds.dispatches
      .filter((d) => isNotCancelled(d.status) && effectiveDispatchType(d) === 'DELIVERY_CHALLAN')
      .forEach((d) => {
        const bucket = classifyWindow(parseDateToEpoch(d.dispatchDate));
        if (bucket === 'AFTER') return;
        const lines = parseSalesLines(d.itemsJson || '');
        if (lines.length > 0) {
          lines.forEach((ln) => {
            const cur = touchStat(ln.itemName.trim().toLowerCase());
            if (!cur) return;
            const q = Math.max(0, Number(ln.qty || 0));
            if (bucket === 'BEFORE') cur.opening -= q;
            else cur.issued += q;
          });
        } else if (d.productName) {
          const cur = touchStat(d.productName.trim().toLowerCase());
          if (!cur) return;
          const q = Math.max(0, Number(d.totalQty || 0));
          if (bucket === 'BEFORE') cur.opening -= q;
          else cur.issued += q;
        }
      });

    const rows: ReportTableRow[] = [];
    let totalVal = 0;
    let belowMin = 0;
    items
      .filter((i) => i.itemType !== 'PRODUCT_GROUP')
      .forEach((it) => {
        if (!matchesFilter(it.itemName, filters.itemName)) return;
        if (!matchesSearch([it.itemCode, it.itemName, it.category, it.materialGrade, it.itemType], filters.search)) return;
        const key = it.itemName.trim().toLowerCase();
        const st = statsByItem.get(key) || { opening: 0, inward: 0, issued: 0 };
        const closing =
          filters.dateFrom || filters.dateTo
            ? Math.max(0, st.opening + st.inward - st.issued)
            : Number(it.stockQty || 0);
        const val = closing * Number(it.price || 0);
        totalVal += val;
        const isLow = Number(it.minStockQty || 0) > 0 && closing < Number(it.minStockQty || 0);
        if (isLow) belowMin++;
        rows.push({
          id: it.id,
          statusCellKey: 'stockStatus',
          cells: {
            itemCode: it.itemCode,
            itemName: it.itemName,
            itemType: it.itemType.replace(/_/g, ' '),
            uom: it.uom || 'NOS',
            opening: fmt2(st.opening),
            inward: fmt2(st.inward),
            issued: fmt2(st.issued),
            closing: fmt2(closing),
            minStock: fmt2(it.minStockQty),
            rate: fmt2(it.price),
            valuation: fmt2(val),
            stockStatus: closing <= 0 ? 'SHORTAGE' : isLow ? 'WARNING' : 'OK',
          },
        });
      });
    return {
      reportKey,
      title: 'Store Stock Register',
      subtitle:
        filters.dateFrom || filters.dateTo
          ? 'Point-in-time opening + inward/outward movement register'
          : 'Live closing inventory, prior-FY opening carryover, inward & outward ledger',
      columns: [
        { key: 'itemCode', label: 'Code', mono: true },
        { key: 'itemName', label: 'Item Name' },
        { key: 'itemType', label: 'Type' },
        { key: 'uom', label: 'UOM' },
        { key: 'opening', label: 'Opening', align: 'right', mono: true },
        { key: 'inward', label: 'Inward', align: 'right', mono: true },
        { key: 'issued', label: 'Outward', align: 'right', mono: true },
        { key: 'closing', label: 'Closing Stock', align: 'right', mono: true },
        { key: 'minStock', label: 'Min Level', align: 'right', mono: true },
        { key: 'rate', label: 'Rate', align: 'right', mono: true },
        { key: 'valuation', label: 'Stock Value', align: 'right', mono: true },
        { key: 'stockStatus', label: 'Level' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Active SKUs', value: String(rows.length) },
        { label: 'Below Min Stock', value: String(belowMin) },
        { label: 'Total Inventory Value', value: `INR ${fmt0(totalVal)}` },
        { label: 'Avg SKU Value', value: `INR ${fmt0(safeDiv(totalVal, rows.length))}` },
      ],
    };
  }

  if (reportKey === 'rpt:store:issue_register') {
    const issues = storeTxns.filter((t) => ['RM_ISSUE', 'TOOL_ISSUE', 'OUT_CHALLAN'].includes(t.txnType));
    const rows: ReportTableRow[] = [];
    let totalQty = 0;
    let totalVal = 0;
    const rmSlipIds = new Set<string>();
    issues.forEach((t) => {
      if (!inDateRange(t.txnDate, filters.dateFrom, filters.dateTo)) return;
      const lines = parseStoreLineItems(t);
      const totalLineQty = lines.reduce((s, ln) => s + Math.max(0, Number(ln.qty || 0)), 0);
      const docReturn = Math.max(0, Number(t.returnQty || 0));
      lines.forEach((ln, idx) => {
        if (!matchesFilter(ln.itemName, filters.itemName)) return;
        const batch = ln.heatBatchNo || t.heatBatchNo || '-';
        if (!matchesSearch([t.docNo, ln.itemName, t.prcNo, t.issuedTo, t.partyName, ln.location || t.location, batch], filters.search)) return;
        const rawQty = Math.max(0, Number(ln.qty || 0));
        const retQty = lines.length <= 1 ? docReturn : totalLineQty > 0 ? docReturn * (rawQty / totalLineQty) : 0;
        const netQty = Math.max(0, rawQty - retQty);
        const rate = Number(ln.price || t.price || 0);
        const val = netQty * rate;
        totalQty += netQty;
        totalVal += val;
        if (t.txnType === 'RM_ISSUE') rmSlipIds.add(t.id || t.docNo);
        rows.push({
          id: `${t.id}_${idx}`,
          statusCellKey: 'status',
          cells: {
            docNo: t.docNo,
            txnDate: t.txnDate,
            txnType: t.txnType.replace(/_/g, ' '),
            prcNo: t.prcNo || '-',
            issuedTo: t.issuedTo || t.partyName || '-',
            itemName: ln.itemName,
            heatBatchNo: batch,
            qty: fmt2(netQty),
            rate: fmt2(rate),
            value: fmt2(val),
            status: t.status,
          },
        });
      });
    });
    return {
      reportKey,
      title: 'Store Issue Register',
      subtitle: 'Line-wise net raw material, tool & returnable outward issues (net of returns)',
      columns: [
        { key: 'docNo', label: 'Issue No', mono: true },
        { key: 'txnDate', label: 'Date', mono: true },
        { key: 'txnType', label: 'Issue Type' },
        { key: 'prcNo', label: 'PRC No', mono: true },
        { key: 'issuedTo', label: 'Issued To' },
        { key: 'itemName', label: 'Item' },
        { key: 'heatBatchNo', label: 'Heat/Batch', mono: true },
        { key: 'qty', label: 'Net Qty', align: 'right', mono: true },
        { key: 'rate', label: 'Rate', align: 'right', mono: true },
        { key: 'value', label: 'Value', align: 'right', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Issue Entries', value: String(rows.length) },
        { label: 'Total Net Issued', value: fmt2(totalQty) },
        { label: 'Net Issued Value', value: `INR ${fmt0(totalVal)}` },
        { label: 'RM Issue Slips', value: String(rmSlipIds.size) },
      ],
    };
  }

  if (reportKey === 'rpt:store:inventory_monitoring') {
    const mrpRows = computeMrpRows(items, prcs, purchaseDocs, storeTxns, {
      salesDocs,
      dispatches,
      bomDefinitions: ds.bomDefinitions || [],
    });
    const rows: ReportTableRow[] = [];
    let shortCnt = 0;
    let totalShortVal = 0;
    mrpRows.forEach((m) => {
      if (!matchesFilter(m.itemName, filters.itemName)) return;
      if (!matchesSearch([m.itemCode, m.itemName, m.itemType, m.materialGrade], filters.search)) return;
      const isCrit = m.netShortage > 0;
      const isLow = !isCrit && m.availableStock < m.demand;
      if (isCrit) {
        shortCnt++;
        totalShortVal += m.netShortage * m.price;
      }
      rows.push({
        id: m.id,
        statusCellKey: 'level',
        cells: {
          itemCode: m.itemCode,
          itemName: m.itemName,
          itemType: m.itemType.replace(/_/g, ' '),
          uom: m.uom,
          stock: fmt2(m.availableStock),
          wip: fmt2(m.wipStock),
          prGen: fmt2(m.prGenerated),
          openPo: fmt2(m.pendingPo),
          demand: fmt2(m.demand),
          netShortage: fmt2(m.netShortage),
          shortageVal: fmt2(m.netShortage * m.price),
          level: isCrit ? 'CRITICAL' : isLow ? 'WARNING' : 'OK',
        },
      });
    });
    return {
      reportKey,
      title: 'Inventory Monitoring & Reorder Tracker',
      subtitle: 'BOM-exploded demand vs Stock + WIP + PR + Open PO net shortage',
      columns: [
        { key: 'itemCode', label: 'Code', mono: true },
        { key: 'itemName', label: 'Item Name' },
        { key: 'itemType', label: 'Type' },
        { key: 'uom', label: 'UOM' },
        { key: 'stock', label: 'Stock', align: 'right', mono: true },
        { key: 'wip', label: 'WIP', align: 'right', mono: true },
        { key: 'prGen', label: 'Open PR', align: 'right', mono: true },
        { key: 'openPo', label: 'Open PO', align: 'right', mono: true },
        { key: 'demand', label: 'Demand', align: 'right', mono: true },
        { key: 'netShortage', label: 'Net Shortage', align: 'right', mono: true },
        { key: 'shortageVal', label: 'Short Value', align: 'right', mono: true },
        { key: 'level', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Monitored Items', value: String(rows.length) },
        { label: 'Items in Shortage', value: String(shortCnt) },
        { label: 'Shortage Budget', value: `INR ${fmt0(totalShortVal)}` },
        { label: 'Healthy Stock %', value: `${fmt2(safeDiv((rows.length - shortCnt) * 100, rows.length))}%` },
      ],
    };
  }

  if (reportKey === 'rpt:store:bill_of_material') {
    const fgList = items.filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH' || i.itemType === 'PRODUCT_GROUP');
    const selectedFg =
      (filters.itemName && fgList.find((i) => i.itemName.trim().toLowerCase() === filters.itemName.trim().toLowerCase())) ||
      fgList.find((i) => i.bomSummary.trim().length > 0 || i.groupName.trim().length > 0) ||
      fgList[0] ||
      null;

    const latestRates = latestPurchaseRateMap(items, ds.purchaseDocs, ds.storeTxns);
    const bomByGroup = new Map<string, ReturnType<typeof parseBomLines>>();
    items
      .filter((i) => i.itemType === 'PRODUCT_GROUP' && i.bomSummary)
      .forEach((grp) => bomByGroup.set(grp.itemName.trim().toLowerCase(), parseBomLines(grp.bomSummary)));

    const rows: ReportTableRow[] = [];
    let totalUnitCost = 0;
    let totalWeight = 0;

    if (selectedFg) {
      const groupNames = parseGroupNames(selectedFg.groupName);
      const groupLines = groupNames.flatMap((g) => bomByGroup.get(g.toLowerCase()) || []);
      const directLines = parseBomLines(selectedFg.bomSummary);
      const combined = [...groupLines, ...directLines];

      combined.forEach((ln, idx) => {
        const compKey = ln.itemName.trim().toLowerCase();
        const compItem = items.find((it) => it.itemName.trim().toLowerCase() === compKey);
        const masterRate = Number(compItem?.price || 0);
        const actualRate = latestRates.get(compKey) ?? masterRate;
        const appliedRate = filters.bomMode === 'ACTUAL_BOM' ? actualRate : masterRate;
        const qty = Number(ln.qty || 1);
        const unitWt = Number(compItem?.weightKg || 0);
        const lineWt = qty * unitWt;
        const lineCost = qty * appliedRate;
        totalUnitCost += lineCost;
        totalWeight += lineWt;

        if (!matchesSearch([compItem?.itemCode, ln.itemName, compItem?.materialGrade, compItem?.itemType], filters.search)) return;

        rows.push({
          id: `${selectedFg.id}_bom_${idx}`,
          statusCellKey: 'availability',
          cells: {
            srNo: idx + 1,
            itemCode: compItem?.itemCode || '-',
            itemName: ln.itemName,
            itemType: (compItem?.itemType || 'COMPONENT').replace(/_/g, ' '),
            materialGrade: compItem?.materialGrade || '-',
            uom: compItem?.uom || 'NOS',
            qtyPerUnit: fmt2(qty),
            unitWeightKg: fmt2(unitWt),
            lineWeightKg: fmt2(lineWt),
            oldPrice: fmt2(masterRate),
            actualRate: fmt2(actualRate),
            appliedRate: fmt2(appliedRate),
            lineCost: fmt2(lineCost),
            stockQty: fmt2(compItem?.stockQty || 0),
            availability: Number(compItem?.stockQty || 0) >= qty ? 'OK' : 'SHORTAGE',
          },
        });
      });
    }

    const modeLabel = filters.bomMode === 'ACTUAL_BOM' ? 'Actual BOM (Latest PO/GRN Rates)' : 'Old Cost (Item Master Rates)';
    return {
      reportKey,
      title: 'Bill Of Material & Cost Rollup',
      subtitle: selectedFg ? `${selectedFg.itemName} — ${modeLabel}` : 'Select a Finish Goods valve to inspect BOM',
      columns: [
        { key: 'srNo', label: '#', align: 'right', mono: true },
        { key: 'itemCode', label: 'Code', mono: true },
        { key: 'itemName', label: 'Component Item' },
        { key: 'itemType', label: 'Type' },
        { key: 'materialGrade', label: 'Grade' },
        { key: 'uom', label: 'UOM' },
        { key: 'qtyPerUnit', label: 'BOM Qty', align: 'right', mono: true },
        { key: 'lineWeightKg', label: 'Wt (Kg)', align: 'right', mono: true },
        { key: 'oldPrice', label: 'Old Rate', align: 'right', mono: true },
        { key: 'actualRate', label: 'Actual Rate', align: 'right', mono: true },
        { key: 'lineCost', label: 'Line Cost', align: 'right', mono: true },
        { key: 'stockQty', label: 'Stock', align: 'right', mono: true },
        { key: 'availability', label: 'Stock' },
      ],
      rows,
      bomHeaderInfo: selectedFg
        ? {
            finishGood: selectedFg.itemName,
            groupNames: selectedFg.groupName || '-',
            modeLabel,
            totalWeightKg: totalWeight > 0 ? totalWeight : Number(selectedFg.weightKg || 0),
            totalUnitCost,
            storedPrice: Number(selectedFg.price || 0),
          }
        : undefined,
      summaryMetrics: [
        { label: 'BOM Components', value: String(rows.length), sub: selectedFg?.itemCode || '-' },
        { label: 'Total BOM Weight', value: `${fmt2(totalWeight > 0 ? totalWeight : Number(selectedFg?.weightKg || 0))} Kg` },
        { label: filters.bomMode === 'ACTUAL_BOM' ? 'Actual BOM Cost' : 'Old Master Cost', value: `INR ${fmt2(totalUnitCost)}` },
        { label: 'Selling / Std Price', value: `INR ${fmt2(Number(selectedFg?.price || 0))}`, sub: `Margin: INR ${fmt2(Number(selectedFg?.price || 0) - totalUnitCost)}` },
      ],
    };
  }

  // ==================== 3. PRODUCTION REPORTS (7) ====================
  if (reportKey === 'rpt:production:prc_register') {
    const rows: ReportTableRow[] = [];
    let planQty = 0;
    let compQty = 0;
    let rejQty = 0;
    prcs.forEach((p) => {
      if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(p.productName, filters.itemName)) return;
      if (!matchesStatusFilter(p.status, filters.statusFilter)) return;
      if (!matchesSearch([p.prcNo, p.productName, p.customerName, p.soNo, p.batchNo, p.heatNo, p.currentStage, p.status], filters.search)) return;
      planQty += Number(p.qty || 0);
      compQty += Number(p.completedQty || 0);
      rejQty += Number(p.rejectedQty || 0);
      const pend = Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0) - Number(p.rejectedQty || 0));
      rows.push({
        id: p.id,
        statusCellKey: 'status',
        cells: {
          prcNo: p.prcNo,
          prcDate: p.prcDate,
          targetDate: p.targetDate || '-',
          route: p.mfgRoute || 'REGULAR',
          customerName: p.customerName || 'SELF',
          soNo: p.soNo || '-',
          productName: p.productName,
          batchNo: p.batchNo || '-',
          currentStage: p.currentStage || '-',
          qty: fmt2(p.qty),
          completedQty: fmt2(p.completedQty),
          rejectedQty: fmt2(p.rejectedQty),
          pendingQty: fmt2(pend),
          status: p.status,
        },
      });
    });
    return {
      reportKey,
      title: 'Production Route Card (PRC) Register',
      subtitle: 'All batch PRCs across Forged, Cast, NPD and Rework routes',
      columns: [
        { key: 'prcNo', label: 'PRC No', mono: true },
        { key: 'prcDate', label: 'Date', mono: true },
        { key: 'targetDate', label: 'Target', mono: true },
        { key: 'route', label: 'Route' },
        { key: 'customerName', label: 'Customer' },
        { key: 'soNo', label: 'SO No', mono: true },
        { key: 'productName', label: 'Product' },
        { key: 'batchNo', label: 'Batch', mono: true },
        { key: 'currentStage', label: 'Current Stage' },
        { key: 'qty', label: 'Plan Qty', align: 'right', mono: true },
        { key: 'completedQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejectedQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'pendingQty', label: 'Pending', align: 'right', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total PRCs', value: String(rows.length) },
        { label: 'Planned Qty', value: fmt2(planQty) },
        { label: 'Completed Qty', value: fmt2(compQty), sub: `Yield: ${fmt2(safeDiv(compQty * 100, planQty))}%` },
        { label: 'Rejected Qty', value: fmt2(rejQty) },
      ],
    };
  }

  if (reportKey === 'rpt:production:outsource_register') {
    const rows: ReportTableRow[] = [];
    let totChallan = 0;
    let totOk = 0;
    let totRej = 0;
    let totVal = 0;
    outsourceChallans.forEach((c) => {
      if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(c.vendorName, filters.partyName)) return;
      if (!matchesFilter(c.productName, filters.itemName)) return;
      if (!matchesFilter(c.processName, filters.processName)) return;
      if (!matchesStatusFilter(c.status, filters.statusFilter)) return;
      if (!matchesSearch([c.challanNo, c.vendorName, c.prcNo, c.productName, c.processName, c.batchNo, c.status], filters.search)) return;
      totChallan += Number(c.challanQty || 0);
      totOk += Number(c.okQty || 0);
      totRej += Number(c.rejQty || 0);
      const val = Number(c.challanQty || 0) * Number(c.rate || 0);
      totVal += val;
      rows.push({
        id: c.id,
        statusCellKey: 'status',
        cells: {
          challanNo: c.challanNo,
          challanDate: c.challanDate,
          vendorName: c.vendorName,
          prcNo: c.prcNo,
          productName: c.productName,
          processName: c.processName,
          challanQty: fmt2(c.challanQty),
          okQty: fmt2(c.okQty),
          rejQty: fmt2(c.rejQty),
          wpReturnQty: fmt2(c.wpReturnQty),
          pendingQty: fmt2(c.pendingQty),
          rate: fmt2(c.rate),
          processValue: fmt2(val),
          scrapWt: fmt2(c.scrapWeight || 0),
          status: c.status,
        },
      });
    });
    return {
      reportKey,
      title: 'Outsource Jobwork Register',
      subtitle: 'Vendor challan inward/outward, rejection & scrap tracking',
      columns: [
        { key: 'challanNo', label: 'Challan No', mono: true },
        { key: 'challanDate', label: 'Date', mono: true },
        { key: 'vendorName', label: 'Jobwork Vendor' },
        { key: 'prcNo', label: 'PRC No', mono: true },
        { key: 'productName', label: 'Product' },
        { key: 'processName', label: 'Process' },
        { key: 'challanQty', label: 'Challan Qty', align: 'right', mono: true },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'wpReturnQty', label: 'WP Ret', align: 'right', mono: true },
        { key: 'pendingQty', label: 'Pending', align: 'right', mono: true },
        { key: 'rate', label: 'Rate', align: 'right', mono: true },
        { key: 'processValue', label: 'Job Value', align: 'right', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Challans', value: String(rows.length) },
        { label: 'Dispatched Qty', value: fmt2(totChallan) },
        { label: 'OK vs Rejected', value: `${fmt2(totOk)} / ${fmt2(totRej)}` },
        { label: 'Jobwork Value', value: `INR ${fmt0(totVal)}` },
      ],
    };
  }

  if (reportKey === 'rpt:production:stage_wise_production') {
    const stageMap = new Map<string, { stage: string; ok: number; rej: number; pend: number; prcCount: number }>();
    prcs.forEach((p) => {
      if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(p.productName, filters.itemName)) return;
      if (!matchesFilter(p.currentStage, filters.processName)) return;
      const st = p.currentStage || 'Unassigned';
      const cur = stageMap.get(st) || { stage: st, ok: 0, rej: 0, pend: 0, prcCount: 0 };
      cur.prcCount += 1;
      cur.pend += Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0) - Number(p.rejectedQty || 0));
      stageMap.set(st, cur);
    });
    processLogs.forEach((l) => {
      if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(l.productName, filters.itemName)) return;
      if (!matchesFilter(l.stageName, filters.processName)) return;
      const st = l.stageName || 'Unassigned';
      const cur = stageMap.get(st) || { stage: st, ok: 0, rej: 0, pend: 0, prcCount: 0 };
      cur.ok += Number(l.acceptedQty || 0);
      cur.rej += Number(l.rejectedQty || 0);
      stageMap.set(st, cur);
    });
    const rows: ReportTableRow[] = [];
    Array.from(stageMap.values()).forEach((s) => {
      if (!matchesSearch([s.stage], filters.search)) return;
      const tot = s.ok + s.rej;
      rows.push({
        id: s.stage,
        cells: {
          stage: s.stage,
          activePrcs: s.prcCount,
          okQty: fmt2(s.ok),
          rejQty: fmt2(s.rej),
          pendingQty: fmt2(s.pend),
          rejPct: `${fmt2(safeDiv(s.rej * 100, tot))}%`,
          yieldPct: `${fmt2(safeDiv(s.ok * 100, tot))}%`,
        },
      });
    });
    const totalOk = Array.from(stageMap.values()).reduce((a, b) => a + b.ok, 0);
    const totalRej = Array.from(stageMap.values()).reduce((a, b) => a + b.rej, 0);
    return {
      reportKey,
      title: 'Stage Wise Production Summary',
      subtitle: 'Stage throughput, net pending WIP & rejection % across shop floor',
      columns: [
        { key: 'stage', label: 'Process Stage' },
        { key: 'activePrcs', label: 'PRCs at Stage', align: 'right', mono: true },
        { key: 'okQty', label: 'Logged OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rejected Qty', align: 'right', mono: true },
        { key: 'pendingQty', label: 'Pending WIP', align: 'right', mono: true },
        { key: 'rejPct', label: 'Rej %', align: 'right', mono: true },
        { key: 'yieldPct', label: 'Yield %', align: 'right', mono: true },
      ],
      rows,
      summaryMetrics: [
        { label: 'Active Stages', value: String(rows.length) },
        { label: 'Total OK Logged', value: fmt2(totalOk) },
        { label: 'Total Rejected', value: fmt2(totalRej) },
        { label: 'Overall Yield', value: `${fmt2(safeDiv(totalOk * 100, totalOk + totalRej))}%` },
      ],
    };
  }

  if (reportKey === 'rpt:production:production_analysis') {
    const prodMap = new Map<string, { product: string; route: string; prcs: number; planned: number; completed: number; rejected: number; orderVal: number }>();
    prcs.forEach((p) => {
      if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(p.productName, filters.itemName)) return;
      const k = p.productName || 'Unknown';
      const cur = prodMap.get(k) || { product: k, route: p.mfgRoute || 'REGULAR', prcs: 0, planned: 0, completed: 0, rejected: 0, orderVal: 0 };
      cur.prcs += 1;
      cur.planned += Number(p.qty || 0);
      cur.completed += Number(p.completedQty || 0);
      cur.rejected += Number(p.rejectedQty || 0);
      cur.orderVal += Number(p.orderValue || 0);
      prodMap.set(k, cur);
    });
    const rows: ReportTableRow[] = [];
    Array.from(prodMap.values()).forEach((v) => {
      if (!matchesSearch([v.product, v.route], filters.search)) return;
      const wip = Math.max(0, v.planned - v.completed - v.rejected);
      rows.push({
        id: v.product,
        cells: {
          productName: v.product,
          route: v.route,
          prcCount: v.prcs,
          planned: fmt2(v.planned),
          completed: fmt2(v.completed),
          rejected: fmt2(v.rejected),
          wip: fmt2(wip),
          completionPct: `${fmt2(safeDiv(v.completed * 100, v.planned))}%`,
          orderVal: fmt2(v.orderVal),
        },
      });
    });
    const sumPlan = Array.from(prodMap.values()).reduce((s, v) => s + v.planned, 0);
    const sumComp = Array.from(prodMap.values()).reduce((s, v) => s + v.completed, 0);
    const sumVal = Array.from(prodMap.values()).reduce((s, v) => s + v.orderVal, 0);
    return {
      reportKey,
      title: 'Production Analysis by Product',
      subtitle: 'Planned vs completed vs WIP yield across valve SKUs',
      columns: [
        { key: 'productName', label: 'Product / Item' },
        { key: 'route', label: 'Route' },
        { key: 'prcCount', label: 'PRCs', align: 'right', mono: true },
        { key: 'planned', label: 'Planned Qty', align: 'right', mono: true },
        { key: 'completed', label: 'Completed Qty', align: 'right', mono: true },
        { key: 'rejected', label: 'Rejected Qty', align: 'right', mono: true },
        { key: 'wip', label: 'WIP Qty', align: 'right', mono: true },
        { key: 'completionPct', label: 'Completion %', align: 'right', mono: true },
        { key: 'orderVal', label: 'Batch Value', align: 'right', mono: true },
      ],
      rows,
      summaryMetrics: [
        { label: 'Product SKUs', value: String(rows.length) },
        { label: 'Total Planned', value: fmt2(sumPlan) },
        { label: 'Total Completed', value: fmt2(sumComp) },
        { label: 'Production Value', value: `INR ${fmt0(sumVal)}` },
      ],
    };
  }

  if (reportKey === 'rpt:production:production_log_sheet') {
    const rows: ReportTableRow[] = [];
    let okSum = 0;
    let rejSum = 0;
    processLogs.forEach((l) => {
      if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(l.productName, filters.itemName)) return;
      if (!matchesFilter(l.machineName, filters.machineName)) return;
      if (!matchesFilter(l.operatorName, filters.operatorName)) return;
      if (!matchesFilter(l.stageName, filters.processName)) return;
      if (!matchesSearch([l.prcNo, l.productName, l.stageName, l.operatorName, l.machineName, l.reasonText, l.remark], filters.search)) return;
      okSum += Number(l.acceptedQty || 0);
      rejSum += Number(l.rejectedQty || 0);
      rows.push({
        id: l.id,
        statusCellKey: 'actionType',
        cells: {
          logDate: l.logDate,
          prcNo: l.prcNo,
          productName: l.productName,
          stageName: l.stageName,
          shiftName: l.shiftName || 'Day',
          machineName: l.machineName || '-',
          operatorName: l.operatorName || '-',
          okQty: fmt2(l.acceptedQty),
          rejQty: fmt2(l.rejectedQty),
          pendQty: fmt2(l.pendingQty),
          actionType: l.actionType,
          reason: l.reasonText || l.remark || '-',
        },
      });
    });
    return {
      reportKey,
      title: 'Production Log Sheet',
      subtitle: 'Operator, machine & shift daily production entries',
      columns: [
        { key: 'logDate', label: 'Date', mono: true },
        { key: 'prcNo', label: 'PRC No', mono: true },
        { key: 'productName', label: 'Product' },
        { key: 'stageName', label: 'Stage' },
        { key: 'shiftName', label: 'Shift' },
        { key: 'machineName', label: 'Machine' },
        { key: 'operatorName', label: 'Operator' },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'pendQty', label: 'Pend Qty', align: 'right', mono: true },
        { key: 'actionType', label: 'Action' },
        { key: 'reason', label: 'Reason / Note' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Log Entries', value: String(rows.length) },
        { label: 'Total OK', value: fmt2(okSum) },
        { label: 'Total Rej', value: fmt2(rejSum) },
        { label: 'First Pass Yield', value: `${fmt2(safeDiv(okSum * 100, okSum + rejSum))}%` },
      ],
    };
  }

  if (reportKey === 'rpt:production:down_time_report') {
    const rows: ReportTableRow[] = [];
    let totalMin = 0;
    machineDowntimes
      .filter((r) => effectiveRecordType(r) === 'BREAKDOWN')
      .forEach((r) => {
        if (!inDateRange(r.logDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(r.machineName, filters.machineName)) return;
        const reason = r.idleReason || r.rootCause || r.category;
        if (filters.reasonName && !reason.toLowerCase().includes(filters.reasonName.toLowerCase())) return;
        if (!matchesSearch([r.logNo, r.machineName, r.department, r.category, reason, r.prcNo], filters.search)) return;
        const mins = Number(r.downtimeMinutes || 0);
        totalMin += mins;
        rows.push({
          id: r.id,
          statusCellKey: 'status',
          cells: {
            logNo: r.logNo,
            logDate: r.logDate,
            machineName: r.machineName,
            department: r.department || 'Production',
            category: r.category,
            idleReason: reason || '-',
            startTime: r.startTime || '-',
            endTime: r.endTime || '-',
            downMins: fmt0(mins),
            downHrs: fmt2(mins / 60),
            prcNo: r.prcNo || '-',
            status: r.status,
          },
        });
      });
    return {
      reportKey,
      title: 'Machine Down Time Report',
      subtitle: 'Shop-floor breakdown & idle stoppage duration log',
      columns: [
        { key: 'logNo', label: 'Log No', mono: true },
        { key: 'logDate', label: 'Date', mono: true },
        { key: 'machineName', label: 'Machine' },
        { key: 'department', label: 'Department' },
        { key: 'category', label: 'Category' },
        { key: 'idleReason', label: 'Idle / Breakdown Reason' },
        { key: 'startTime', label: 'Start', mono: true },
        { key: 'endTime', label: 'End', mono: true },
        { key: 'downMins', label: 'Mins', align: 'right', mono: true },
        { key: 'downHrs', label: 'Hours', align: 'right', mono: true },
        { key: 'prcNo', label: 'PRC No', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Stoppage Events', value: String(rows.length) },
        { label: 'Downtime Minutes', value: fmt0(totalMin) },
        { label: 'Downtime Hours', value: `${fmt2(totalMin / 60)} hrs` },
        { label: 'Avg Event Duration', value: `${fmt2(safeDiv(totalMin, rows.length))} min` },
      ],
    };
  }

  if (reportKey === 'rpt:production:oee_register') {
    const machines = configMasters.filter((c) => c.masterType === 'MACHINE');
    const shiftMinsByName = new Map<string, number>();
    configMasters
      .filter((c) => c.masterType === 'SHIFT' && String(c.status || '').toUpperCase() !== 'INACTIVE')
      .forEach((s) => {
        const mins = Number(s.numericC || 0);
        if (s.name && mins > 0) shiftMinsByName.set(s.name.trim().toLowerCase(), mins);
      });
    const machineTargetByName = new Map<string, number>();
    machines.forEach((m) => {
      const t = Number(m.numericB || 0);
      if (m.name && t > 0) machineTargetByName.set(m.name.trim().toLowerCase(), t);
    });

    const nameSet = new Set<string>();
    machines.forEach((m) => m.name && nameSet.add(m.name));
    processLogs.forEach((l) => l.machineName && nameSet.add(l.machineName));
    machineDowntimes.forEach((d) => d.machineName && nameSet.add(d.machineName));

    const rows: ReportTableRow[] = [];
    let oeeAccum = 0;
    Array.from(nameSet).forEach((mName) => {
      if (!matchesFilter(mName, filters.machineName)) return;
      const mLogs = processLogs.filter(
        (l) =>
          l.machineName.trim().toLowerCase() === mName.trim().toLowerCase() &&
          inDateRange(l.logDate, filters.dateFrom, filters.dateTo) &&
          matchesFilter(l.operatorName, filters.operatorName)
      );
      const mDowns = machineDowntimes.filter(
        (d) =>
          effectiveRecordType(d) === 'BREAKDOWN' &&
          d.machineName.trim().toLowerCase() === mName.trim().toLowerCase() &&
          inDateRange(d.logDate, filters.dateFrom, filters.dateTo)
      );
      if (mLogs.length === 0 && mDowns.length === 0 && !filters.machineName) return;
      if (!matchesSearch([mName], filters.search)) return;

      // Planned shift minutes: deduplicated per (logDate, shiftName) using SHIFT config master
      const uniqueShifts = new Map<string, number>();
      mLogs.forEach((l) => {
        const shiftKey = `${(l.logDate || '').trim()}|${(l.shiftName || 'DAY').trim().toUpperCase()}`;
        if (!uniqueShifts.has(shiftKey)) {
          const masterMins = shiftMinsByName.get((l.shiftName || 'DAY').trim().toLowerCase()) || 480;
          uniqueShifts.set(shiftKey, masterMins);
        }
      });
      const shiftRuns = Math.max(1, uniqueShifts.size || mDowns.length || 1);
      const shiftMinutes =
        uniqueShifts.size > 0
          ? Array.from(uniqueShifts.values()).reduce((a, b) => a + b, 0)
          : shiftRuns * 480;

      const downMinutes = mDowns.reduce((s, d) => s + Number(d.downtimeMinutes || 0), 0);
      const runMinutes = Math.max(0, shiftMinutes - downMinutes);
      const availability = Math.min(100, safeDiv(runMinutes * 100, shiftMinutes, 100));

      const okQty = mLogs.reduce((s, l) => s + Number(l.acceptedQty || 0), 0);
      const rejQty = mLogs.reduce((s, l) => s + Number(l.rejectedQty || 0), 0);
      const totalProduced = okQty + rejQty;
      const targetPerShift = machineTargetByName.get(mName.trim().toLowerCase()) || 25;
      const targetOutput = Math.max(1, shiftRuns * targetPerShift);
      const performance =
        totalProduced > 0 ? Math.min(100, safeDiv(totalProduced * 100, targetOutput, 0)) : 0;
      const quality = totalProduced > 0 ? safeDiv(okQty * 100, totalProduced, 100) : 100;
      const oee = (availability * performance * quality) / 10000;
      oeeAccum += oee;

      rows.push({
        id: mName,
        statusCellKey: 'grade',
        cells: {
          machineName: mName,
          logCount: `${mLogs.length} (${shiftRuns} sh)`,
          downMins: fmt0(downMinutes),
          okQty: fmt2(okQty),
          rejQty: fmt2(rejQty),
          availabilityPct: `${fmt2(availability)}%`,
          performancePct: `${fmt2(performance)}%`,
          qualityPct: `${fmt2(quality)}%`,
          oeePct: `${fmt2(oee)}%`,
          grade: oee >= 80 ? 'OK' : oee >= 60 ? 'WARNING' : 'CRITICAL',
        },
      });
    });

    return {
      reportKey,
      title: 'Overall Equipment Effectiveness (OEE) Register',
      subtitle: 'Availability × Performance × Quality using Shift Master durations & Machine targets',
      columns: [
        { key: 'machineName', label: 'Machine Name' },
        { key: 'logCount', label: 'Logs (Shifts)', align: 'right', mono: true },
        { key: 'downMins', label: 'Down Mins', align: 'right', mono: true },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'availabilityPct', label: 'Avail %', align: 'right', mono: true },
        { key: 'performancePct', label: 'Perf %', align: 'right', mono: true },
        { key: 'qualityPct', label: 'Qual %', align: 'right', mono: true },
        { key: 'oeePct', label: 'OEE %', align: 'right', mono: true },
        { key: 'grade', label: 'Band' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Evaluated Machines', value: String(rows.length) },
        { label: 'Plant Avg OEE', value: `${fmt2(safeDiv(oeeAccum, rows.length))}%` },
        { label: 'World-Class (>=80%)', value: String(rows.filter((r) => r.cells.grade === 'OK').length) },
        { label: 'Attention (<60%)', value: String(rows.filter((r) => r.cells.grade === 'CRITICAL').length) },
      ],
    };
  }

  // ==================== 4. QUALITY REPORTS (6) ====================
  if (reportKey === 'rpt:quality:supplier_rating_summary' || reportKey === 'rpt:quality:supplier_rating') {
    const isJobwork = reportKey === 'rpt:quality:supplier_rating_summary' && filters.ratingScope === 'JOBWORK';
    const isDetail = reportKey === 'rpt:quality:supplier_rating';

    if (isDetail) {
      const rows: ReportTableRow[] = [];
      let totalIn = 0;
      let totalAcc = 0;
      let totalRej = 0;
      qcRecords
        .filter((q) => ['INWARD_QC', 'VENDOR_INSPECTION', 'TP_QC'].includes(effectiveQcModule(q)))
        .forEach((q) => {
          if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return;
          if (!matchesFilter(q.partyName, filters.partyName)) return;
          if (!matchesSearch([q.reportNo, q.partyName, q.productName, q.refDocNo, q.result], filters.search)) return;
          const ins = Number(q.inspectedQty || 0);
          const acc = Number(q.acceptedQty || 0);
          const rej = Number(q.rejectedQty || 0);
          totalIn += ins;
          totalAcc += acc;
          totalRej += rej;
          const qPct = safeDiv(acc * 100, ins > 0 ? ins : acc + rej, 100);
          rows.push({
            id: q.id,
            statusCellKey: 'result',
            cells: {
              partyName: q.partyName || '-',
              reportNo: q.reportNo,
              date: q.inspectionDate,
              refDocNo: q.refDocNo || '-',
              itemName: q.productName,
              inspectedQty: fmt2(ins),
              acceptedQty: fmt2(acc),
              rejectedQty: fmt2(rej),
              qualityPct: `${fmt2(qPct)}%`,
              result: q.result,
            },
          });
        });
      return {
        reportKey,
        title: 'Supplier Rating Detailed Lot Register',
        subtitle: 'Lot-by-lot Inward QC inspection & quality acceptance ratio',
        columns: [
          { key: 'partyName', label: 'Supplier' },
          { key: 'reportNo', label: 'QC Report', mono: true },
          { key: 'date', label: 'Date', mono: true },
          { key: 'refDocNo', label: 'GRN / Challan', mono: true },
          { key: 'itemName', label: 'Item' },
          { key: 'inspectedQty', label: 'Inspected', align: 'right', mono: true },
          { key: 'acceptedQty', label: 'Accepted', align: 'right', mono: true },
          { key: 'rejectedQty', label: 'Rejected', align: 'right', mono: true },
          { key: 'qualityPct', label: 'Qual %', align: 'right', mono: true },
          { key: 'result', label: 'Result' },
        ],
        rows,
        summaryMetrics: [
          { label: 'QC Lots', value: String(rows.length) },
          { label: 'Inspected Qty', value: fmt2(totalIn) },
          { label: 'Accepted Qty', value: fmt2(totalAcc) },
          { label: 'Lot Quality %', value: `${fmt2(safeDiv(totalAcc * 100, totalIn))}%` },
        ],
      };
    }

    // Supplier Rating Summary (Purchase vs Jobwork weighted 40% On-Time Delivery + 60% Quality)
    const partyStats = new Map<string, { party: string; lots: number; onTimeLots: number; totalQty: number; okQty: number; rejQty: number; shortQty: number }>();
    if (isJobwork) {
      const returnEpochByChallan = new Map<string, number>();
      qcRecords.forEach((q) => {
        const ref = (q.refDocNo || '').trim().toUpperCase();
        const ep = parseDateToEpoch(q.inspectionDate);
        if (ref && ep !== null) {
          const prev = returnEpochByChallan.get(ref);
          if (prev === undefined || ep > prev) returnEpochByChallan.set(ref, ep);
        }
      });
      storeTxns
        .filter((t) => t.txnType === 'GRN')
        .forEach((g) => {
          const ref = (g.poNo || '').trim().toUpperCase();
          const ep = parseDateToEpoch(g.txnDate);
          if (ref && ep !== null) {
            const prev = returnEpochByChallan.get(ref);
            if (prev === undefined || ep > prev) returnEpochByChallan.set(ref, ep);
          }
        });
      const todayStart = new Date();
      todayStart.setHours(0, 0, 0, 0);

      outsourceChallans.forEach((c) => {
        if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(c.vendorName, filters.partyName)) return;
        const p = c.vendorName.trim() || 'Unknown Vendor';
        const cur = partyStats.get(p) || { party: p, lots: 0, onTimeLots: 0, totalQty: 0, okQty: 0, rejQty: 0, shortQty: 0 };
        cur.lots += 1;
        const dueEpoch = parseDateToEpoch(c.deliveryDate);
        const recEpoch = returnEpochByChallan.get((c.challanNo || '').trim().toUpperCase());
        const isClosed = c.status === 'COMPLETED' || c.pendingQty <= 0;
        const isOnTime =
          dueEpoch !== null
            ? recEpoch !== undefined
              ? recEpoch <= dueEpoch + 86_399_999
              : isClosed || todayStart.getTime() <= dueEpoch
            : isClosed;
        if (isOnTime) cur.onTimeLots += 1;
        cur.totalQty += Number(c.challanQty || 0);
        cur.okQty += Number(c.okQty || 0);
        cur.rejQty += Number(c.rejQty || 0);
        partyStats.set(p, cur);
      });
    } else {
      const grnMaxEpochByPo = new Map<string, number>();
      storeTxns
        .filter((t) => t.txnType === 'GRN')
        .forEach((g) => {
          const ep = parseDateToEpoch(g.txnDate);
          if (ep === null) return;
          const lines = parseStoreLineItems(g);
          const poKeys = new Set<string>();
          if (g.poNo) poKeys.add(g.poNo.trim().toUpperCase());
          lines.forEach((ln) => ln.poNo && poKeys.add(ln.poNo.trim().toUpperCase()));
          poKeys.forEach((k) => {
            const prev = grnMaxEpochByPo.get(k);
            if (prev === undefined || ep > prev) grnMaxEpochByPo.set(k, ep);
          });
        });

      const todayStart = new Date();
      todayStart.setHours(0, 0, 0, 0);

      purchaseDocs.filter((d) => d.docType === 'PO').forEach((po) => {
        if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(po.partyName, filters.partyName)) return;
        const p = po.partyName.trim() || 'Unknown Supplier';
        const cur = partyStats.get(p) || { party: p, lots: 0, onTimeLots: 0, totalQty: 0, okQty: 0, rejQty: 0, shortQty: 0 };
        cur.lots += 1;
        const poKey = po.docNo.trim().toUpperCase();
        const dueEpoch = parseDateToEpoch(po.deliveryDate);
        const grnEpoch = grnMaxEpochByPo.get(poKey);
        const isClosed = po.status === 'COMPLETED' || po.pendingQty <= 0;
        let isOnTime = false;
        if (dueEpoch !== null) {
          if (grnEpoch !== undefined) {
            isOnTime = grnEpoch <= dueEpoch + 86_399_999;
          } else if (isClosed) {
            isOnTime = true;
          } else {
            isOnTime = todayStart.getTime() <= dueEpoch;
          }
        } else {
          isOnTime = isClosed;
        }
        if (isOnTime) cur.onTimeLots += 1;
        partyStats.set(p, cur);
      });
      qcRecords.filter((q) => effectiveQcModule(q) === 'INWARD_QC').forEach((q) => {
        if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(q.partyName, filters.partyName)) return;
        const p = (q.partyName || '').trim() || 'Unknown Supplier';
        const d = parseQualityDetails(q.detailsJson);
        const cur = partyStats.get(p) || { party: p, lots: 0, onTimeLots: 0, totalQty: 0, okQty: 0, rejQty: 0, shortQty: 0 };
        if (cur.lots === 0) cur.lots = 1;
        cur.totalQty += Number(q.inspectedQty || 0);
        cur.okQty += Number(q.acceptedQty || 0);
        cur.rejQty += Number(q.rejectedQty || 0);
        cur.shortQty += Number(d.shortQty || 0);
        partyStats.set(p, cur);
      });
    }

    const rows: ReportTableRow[] = [];
    let avgScoreAccum = 0;
    Array.from(partyStats.values()).forEach((s) => {
      if (!matchesSearch([s.party], filters.search)) return;
      const deliveryRating = safeDiv(s.onTimeLots * 100, s.lots, 100);
      const qDenom = s.totalQty > 0 ? s.totalQty : s.okQty + s.rejQty;
      const qualityRating = qDenom > 0 ? safeDiv(s.okQty * 100, qDenom, 100) : 100;
      const overall = deliveryRating * 0.4 + qualityRating * 0.6;
      avgScoreAccum += overall;
      const grade = overall >= 90 ? 'Grade A' : overall >= 75 ? 'Grade B' : overall >= 60 ? 'Grade C' : 'Grade D';
      rows.push({
        id: s.party,
        statusCellKey: 'status',
        cells: {
          partyName: s.party,
          scope: isJobwork ? 'Jobwork' : 'Purchase',
          lots: s.lots,
          totalQty: fmt2(s.totalQty),
          okQty: fmt2(s.okQty),
          rejQty: fmt2(s.rejQty),
          deliveryPct: `${fmt2(deliveryRating)}%`,
          qualityPct: `${fmt2(qualityRating)}%`,
          overallPct: `${fmt2(overall)}%`,
          grade,
          status: overall >= 85 ? 'OK' : overall >= 70 ? 'WARNING' : 'CRITICAL',
        },
      });
    });

    return {
      reportKey,
      title: `Supplier Rating Summary (${isJobwork ? 'Jobwork' : 'Purchase'})`,
      subtitle: 'Weighted scorecard: 40% On-Time Delivery + 60% Quality Acceptance',
      columns: [
        { key: 'partyName', label: isJobwork ? 'Jobwork Vendor' : 'Supplier Name' },
        { key: 'scope', label: 'Scope' },
        { key: 'lots', label: 'PO / Lots', align: 'right', mono: true },
        { key: 'totalQty', label: 'Recv Qty', align: 'right', mono: true },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'deliveryPct', label: 'Delivery (40%)', align: 'right', mono: true },
        { key: 'qualityPct', label: 'Quality (60%)', align: 'right', mono: true },
        { key: 'overallPct', label: 'Overall Score', align: 'right', mono: true },
        { key: 'grade', label: 'Grade' },
        { key: 'status', label: 'Band' },
      ],
      rows,
      summaryMetrics: [
        { label: isJobwork ? 'Evaluated Vendors' : 'Evaluated Suppliers', value: String(rows.length) },
        { label: 'Avg Overall Score', value: `${fmt2(safeDiv(avgScoreAccum, rows.length))}%` },
        { label: 'Grade A (>=90%)', value: String(rows.filter((r) => r.cells.grade === 'Grade A').length) },
        { label: 'Needs CAPA (<70%)', value: String(rows.filter((r) => r.cells.status === 'CRITICAL').length) },
      ],
    };
  }

  if (reportKey === 'rpt:quality:vendor_rating') {
    const vMap = new Map<string, { vendor: string; challans: number; completed: number; qty: number; ok: number; rej: number; wpRet: number }>();
    outsourceChallans.forEach((c) => {
      if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(c.vendorName, filters.partyName)) return;
      const v = c.vendorName.trim() || 'Unknown Vendor';
      const cur = vMap.get(v) || { vendor: v, challans: 0, completed: 0, qty: 0, ok: 0, rej: 0, wpRet: 0 };
      cur.challans += 1;
      if (c.status === 'COMPLETED' || c.pendingQty <= 0) cur.completed += 1;
      cur.qty += Number(c.challanQty || 0);
      cur.ok += Number(c.okQty || 0);
      cur.rej += Number(c.rejQty || 0);
      cur.wpRet += Number(c.wpReturnQty || 0);
      vMap.set(v, cur);
    });
    const rows: ReportTableRow[] = [];
    let scoreSum = 0;
    Array.from(vMap.values()).forEach((v) => {
      if (!matchesSearch([v.vendor], filters.search)) return;
      const delPct = safeDiv(v.completed * 100, v.challans, 0);
      const qDen = v.ok + v.rej > 0 ? v.ok + v.rej : v.qty;
      const qPct = safeDiv(v.ok * 100, qDen, 100);
      const overall = delPct * 0.4 + qPct * 0.6;
      scoreSum += overall;
      rows.push({
        id: v.vendor,
        statusCellKey: 'status',
        cells: {
          vendorName: v.vendor,
          challans: v.challans,
          challanQty: fmt2(v.qty),
          okQty: fmt2(v.ok),
          rejQty: fmt2(v.rej),
          wpRetQty: fmt2(v.wpRet),
          deliveryPct: `${fmt2(delPct)}%`,
          qualityPct: `${fmt2(qPct)}%`,
          overallPct: `${fmt2(overall)}%`,
          status: overall >= 85 ? 'OK' : overall >= 70 ? 'WARNING' : 'CRITICAL',
        },
      });
    });
    return {
      reportKey,
      title: 'Outsource Jobwork Vendor Rating',
      subtitle: 'Safe-division vendor performance across jobwork challans',
      columns: [
        { key: 'vendorName', label: 'Jobwork Vendor' },
        { key: 'challans', label: 'Challans', align: 'right', mono: true },
        { key: 'challanQty', label: 'Sent Qty', align: 'right', mono: true },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'wpRetQty', label: 'WP Return', align: 'right', mono: true },
        { key: 'deliveryPct', label: 'Delivery %', align: 'right', mono: true },
        { key: 'qualityPct', label: 'Quality %', align: 'right', mono: true },
        { key: 'overallPct', label: 'Overall %', align: 'right', mono: true },
        { key: 'status', label: 'Rating' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Active Vendors', value: String(rows.length) },
        { label: 'Avg Vendor Score', value: `${fmt2(safeDiv(scoreSum, rows.length))}%` },
        { label: 'Total Jobwork OK', value: fmt2(Array.from(vMap.values()).reduce((s, v) => s + v.ok, 0)) },
        { label: 'Total Vendor Rej', value: fmt2(Array.from(vMap.values()).reduce((s, v) => s + v.rej, 0)) },
      ],
    };
  }

  if (reportKey === 'rpt:quality:rejection_monitoring') {
    const rows: ReportTableRow[] = [];
    let totRej = 0;
    let totOk = 0;
    qcRecords.forEach((q) => {
      const mod = effectiveQcModule(q);
      if (mod === 'GAUGE_STOCK' || mod === 'QC_CHALLAN') return;
      if (Number(q.rejectedQty || 0) <= 0 && q.result !== 'FAIL' && q.result !== 'HOLD') return;
      if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(q.productName, filters.itemName)) return;
      const d = parseQualityDetails(q.detailsJson);
      const reason = d.rejectReason || q.remarks || q.testMethod || '-';
      if (filters.reasonName && !reason.toLowerCase().includes(filters.reasonName.toLowerCase())) return;
      if (!matchesSearch([q.reportNo, q.prcNo, q.productName, q.partyName, reason, mod], filters.search)) return;
      totRej += Number(q.rejectedQty || 0);
      totOk += Number(q.acceptedQty || 0);
      rows.push({
        id: `qc_${q.id}`,
        statusCellKey: 'result',
        cells: {
          source: mod.replace(/_/g, ' '),
          docNo: q.reportNo,
          date: q.inspectionDate,
          prcNo: q.prcNo || q.refDocNo || '-',
          itemName: q.productName,
          okQty: fmt2(q.acceptedQty),
          rejQty: fmt2(q.rejectedQty),
          rejPct: `${fmt2(safeDiv(Number(q.rejectedQty || 0) * 100, Number(q.inspectedQty || 0) || Number(q.acceptedQty || 0) + Number(q.rejectedQty || 0)))}%`,
          decision: q.decision || '-',
          reason,
          result: q.result,
        },
      });
    });
    processLogs
      .filter((l) => Number(l.rejectedQty || 0) > 0)
      .forEach((l) => {
        if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(l.productName, filters.itemName)) return;
        const reason = l.reasonText || l.remark || 'Shop Floor Defect';
        if (filters.reasonName && !reason.toLowerCase().includes(filters.reasonName.toLowerCase())) return;
        if (!matchesSearch([l.prcNo, l.productName, l.stageName, reason, l.operatorName], filters.search)) return;
        totRej += Number(l.rejectedQty || 0);
        totOk += Number(l.acceptedQty || 0);
        rows.push({
          id: `plog_${l.id}`,
          statusCellKey: 'result',
          cells: {
            source: `SHOP (${l.stageName})`,
            docNo: l.prcNo,
            date: l.logDate,
            prcNo: l.prcNo,
            itemName: l.productName,
            okQty: fmt2(l.acceptedQty),
            rejQty: fmt2(l.rejectedQty),
            rejPct: `${fmt2(safeDiv(Number(l.rejectedQty || 0) * 100, Number(l.acceptedQty || 0) + Number(l.rejectedQty || 0)))}%`,
            decision: l.actionType,
            reason,
            result: 'FAIL',
          },
        });
      });

    return {
      reportKey,
      title: 'Rejection Monitoring Register',
      subtitle: 'Consolidated Inward QC, In-Process, Final & Shop Floor rejections',
      columns: [
        { key: 'source', label: 'Source' },
        { key: 'docNo', label: 'Report / PRC', mono: true },
        { key: 'date', label: 'Date', mono: true },
        { key: 'prcNo', label: 'Ref No', mono: true },
        { key: 'itemName', label: 'Item / Valve' },
        { key: 'okQty', label: 'OK Qty', align: 'right', mono: true },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'rejPct', label: 'Rej %', align: 'right', mono: true },
        { key: 'decision', label: 'Disposition' },
        { key: 'reason', label: 'Defect / Reason' },
        { key: 'result', label: 'Result' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Rejection Events', value: String(rows.length) },
        { label: 'Total Rejected', value: fmt2(totRej) },
        { label: 'Corresponding OK', value: fmt2(totOk) },
        { label: 'Net Defect Rate', value: `${fmt2(safeDiv(totRej * 100, totOk + totRej))}%` },
      ],
    };
  }

  if (reportKey === 'rpt:quality:pareto_analysis_report') {
    const reasonMap = new Map<string, number>();
    let okCount = 0;
    let reworkCount = 0;
    let rejCount = 0;

    processLogs.forEach((l) => {
      if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return;
      okCount += Number(l.acceptedQty || 0);
      const rj = Number(l.rejectedQty || 0);
      if (rj > 0) {
        rejCount += rj;
        const rsn = (l.reasonText || l.reasonCode || 'Unspecified Defect').trim();
        if (filters.reasonName && !rsn.toLowerCase().includes(filters.reasonName.toLowerCase())) return;
        reasonMap.set(rsn, (reasonMap.get(rsn) || 0) + rj);
      }
    });
    qcRecords.forEach((q) => {
      if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return;
      okCount += Number(q.acceptedQty || 0);
      const rj = Number(q.rejectedQty || 0);
      if (rj > 0) {
        if ((q.decision || '').toLowerCase().includes('rework')) reworkCount += rj;
        else rejCount += rj;
        const d = parseQualityDetails(q.detailsJson);
        const rsn = (d.rejectReason || q.remarks || q.testMethod || 'QC Non-Conformance').trim();
        if (filters.reasonName && !rsn.toLowerCase().includes(filters.reasonName.toLowerCase())) return;
        reasonMap.set(rsn, (reasonMap.get(rsn) || 0) + rj);
      }
    });

    const sorted = Array.from(reasonMap.entries())
      .map(([reason, qty]) => ({ reason, qty }))
      .sort((a, b) => b.qty - a.qty);
    const totalDefects = sorted.reduce((s, r) => s + r.qty, 0);

    let cum = 0;
    const paretoBars: ParetoBarItem[] = [];
    const rows: ReportTableRow[] = [];
    sorted.forEach((entry, idx) => {
      if (!matchesSearch([entry.reason], filters.search)) return;
      const pct = safeDiv(entry.qty * 100, totalDefects);
      cum += pct;
      const vital = cum <= 80.5 || idx === 0;
      paretoBars.push({ reason: entry.reason, qty: entry.qty, pct, cumPct: Math.min(100, cum), vital });
      rows.push({
        id: `pareto_${idx}`,
        statusCellKey: 'category',
        cells: {
          rank: idx + 1,
          reason: entry.reason,
          defectQty: fmt2(entry.qty),
          sharePct: `${fmt2(pct)}%`,
          cumPct: `${fmt2(Math.min(100, cum))}%`,
          category: vital ? 'CRITICAL' : 'OK',
        },
      });
    });

    return {
      reportKey,
      title: 'Pareto Analysis Report (80/20 Defects)',
      subtitle: 'Top root-cause defect drivers ranked by cumulative frequency',
      columns: [
        { key: 'rank', label: 'Rank', align: 'right', mono: true },
        { key: 'reason', label: 'Rejection / Defect Reason' },
        { key: 'defectQty', label: 'Defect Qty', align: 'right', mono: true },
        { key: 'sharePct', label: 'Share %', align: 'right', mono: true },
        { key: 'cumPct', label: 'Cumulative %', align: 'right', mono: true },
        { key: 'category', label: 'Vital 80%' },
      ],
      rows,
      paretoBars: paretoBars.slice(0, 12),
      summaryMetrics: [
        { label: 'Total Defects', value: fmt2(totalDefects) },
        { label: 'Total OK', value: fmt2(okCount) },
        { label: 'Rework Qty', value: fmt2(reworkCount) },
        { label: 'Vital Reasons', value: String(paretoBars.filter((p) => p.vital).length) },
      ],
    };
  }

  if (reportKey === 'rpt:quality:cost_of_poor_quality') {
    const rateMap = latestPurchaseRateMap(items, ds.purchaseDocs, ds.storeTxns);
    const copqMap = new Map<string, { part: string; inhouseForging: number; jwForging: number; inhouseMach: number; jwMach: number; custRet: number; rejQty: number }>();
    let unpricedLots = 0;

    const ensurePart = (name: string) => {
      const k = name.trim() || 'Unspecified Item';
      if (!copqMap.has(k)) {
        copqMap.set(k, { part: k, inhouseForging: 0, jwForging: 0, inhouseMach: 0, jwMach: 0, custRet: 0, rejQty: 0 });
      }
      return copqMap.get(k)!;
    };
    const unitCostOf = (name: string): number => {
      const r = rateMap.get(name.trim().toLowerCase()) || 0;
      if (r <= 0) unpricedLots += 1;
      return r;
    };

    processLogs
      .filter((l) => Number(l.rejectedQty || 0) > 0 && inDateRange(l.logDate, filters.dateFrom, filters.dateTo))
      .forEach((l) => {
        if (!matchesFilter(l.productName, filters.itemName)) return;
        const row = ensurePart(l.productName);
        const rej = Number(l.rejectedQty || 0);
        row.rejQty += rej;
        const cost = rej * unitCostOf(l.productName);
        if (l.stageName.toLowerCase().includes('forg') || l.stageName.toLowerCase().includes('heat')) {
          row.inhouseForging += cost;
        } else {
          row.inhouseMach += cost;
        }
      });

    outsourceChallans
      .filter((c) => Number(c.rejQty || 0) > 0 && inDateRange(c.challanDate, filters.dateFrom, filters.dateTo))
      .forEach((c) => {
        if (!matchesFilter(c.productName, filters.itemName)) return;
        const row = ensurePart(c.productName);
        const rej = Number(c.rejQty || 0);
        row.rejQty += rej;
        const masterOrPo = rateMap.get(c.productName.trim().toLowerCase()) || 0;
        const vcRate = Number(c.rate || 0) + Number(c.materialPrice || 0);
        const unitCost = Math.max(masterOrPo, vcRate);
        if (unitCost <= 0) unpricedLots += 1;
        const cost = rej * unitCost;
        if (c.processName.toLowerCase().includes('forg') || c.processName.toLowerCase().includes('cut')) {
          row.jwForging += cost;
        } else {
          row.jwMach += cost;
        }
      });

    qcRecords
      .filter((q) => Number(q.rejectedQty || 0) > 0 && inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo))
      .forEach((q) => {
        if (!matchesFilter(q.productName, filters.itemName)) return;
        const mod = effectiveQcModule(q);
        const row = ensurePart(q.productName);
        const rej = Number(q.rejectedQty || 0);
        row.rejQty += rej;
        const d = parseQualityDetails(q.detailsJson);
        const unitCost = Number(d.price || 0) > 0 ? Number(d.price) : unitCostOf(q.productName);
        const cost = rej * unitCost;
        if (mod === 'PDI' || mod === 'FINAL_INSPECTION' || mod === 'HYDRO_NDT' || String(q.remarks || '').toLowerCase().includes('customer return')) {
          row.custRet += cost;
        } else if (mod === 'VENDOR_INSPECTION' || (d.rejBelongsTo || '').toLowerCase().includes('vendor')) {
          row.jwMach += cost;
        } else {
          row.inhouseMach += cost;
        }
      });

    const rows: ReportTableRow[] = [];
    let grandCopq = 0;
    let totInhouse = 0;
    let totJw = 0;
    let totCust = 0;
    Array.from(copqMap.values()).forEach((v) => {
      if (!matchesSearch([v.part], filters.search)) return;
      const tot = v.inhouseForging + v.jwForging + v.inhouseMach + v.jwMach + v.custRet;
      if (v.rejQty <= 0 && tot <= 0) return;
      grandCopq += tot;
      totInhouse += v.inhouseForging + v.inhouseMach;
      totJw += v.jwForging + v.jwMach;
      totCust += v.custRet;
      rows.push({
        id: v.part,
        cells: {
          partName: v.part,
          rejQty: fmt2(v.rejQty),
          inhouseForging: fmt2(v.inhouseForging),
          jwForging: fmt2(v.jwForging),
          inhouseMach: fmt2(v.inhouseMach),
          jwMach: fmt2(v.jwMach),
          custReturn: fmt2(v.custRet),
          totalCost: fmt2(tot),
        },
      });
    });

    return {
      reportKey,
      title: 'Cost Of Poor Quality (COPQ)',
      subtitle:
        unpricedLots > 0
          ? `Financial impact from PO/GRN/Item Master rates (${unpricedLots} unpriced rejection lot(s) at INR 0)`
          : 'Financial impact split across Forging, Machining, Jobwork & Customer Rejection',
      columns: [
        { key: 'partName', label: 'Part / Item Name' },
        { key: 'rejQty', label: 'Rej Qty', align: 'right', mono: true },
        { key: 'inhouseForging', label: 'Inhouse - Forging', align: 'right', mono: true },
        { key: 'jwForging', label: 'Job Work - Forging', align: 'right', mono: true },
        { key: 'inhouseMach', label: 'Inhouse - Machining', align: 'right', mono: true },
        { key: 'jwMach', label: 'Job Work - Machining', align: 'right', mono: true },
        { key: 'custReturn', label: 'Customer / Return', align: 'right', mono: true },
        { key: 'totalCost', label: 'Total Cost (INR)', align: 'right', mono: true },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total COPQ', value: `INR ${fmt0(grandCopq)}`, sub: unpricedLots > 0 ? `Unpriced lots: ${unpricedLots}` : undefined },
        { label: 'Inhouse Rej Cost', value: `INR ${fmt0(totInhouse)}` },
        { label: 'Jobwork Rej Cost', value: `INR ${fmt0(totJw)}` },
        { label: 'Customer Return Cost', value: `INR ${fmt0(totCust)}` },
      ],
    };
  }

  // ==================== 5. MAINTENANCE REPORTS (3) ====================
  if (reportKey === 'rpt:maintenance:machine_report') {
    const machines = configMasters.filter((c) => c.masterType === 'MACHINE');
    const activities = configMasters.filter((c) => c.masterType === 'MAINTENANCE_ACTIVITY');
    const summaries = buildMachineReportSummaries(machines, activities, machineDowntimes, filters.dateFrom, filters.dateTo);

    // Real calendar period denominator for Machine Availability %
    let periodDays = 30;
    const fromEp = filters.dateFrom ? parseDateToEpoch(filters.dateFrom) : null;
    const toEp = filters.dateTo ? parseDateToEpoch(filters.dateTo) : null;
    if (fromEp !== null && toEp !== null && toEp >= fromEp) {
      periodDays = Math.max(1, Math.round((toEp - fromEp) / 86_400_000) + 1);
    } else if (filters.scopeByFy && ds.selectedFy) {
      const bounds = getFyDateBounds(ds.selectedFy);
      const fyStartEp = parseDateToEpoch(bounds.startIso);
      const fyEndEp = parseDateToEpoch(bounds.endIso);
      const nowEp = Date.now();
      if (fyStartEp !== null && fyEndEp !== null) {
        const refEnd = Math.min(nowEp, fyEndEp);
        if (refEnd >= fyStartEp) {
          periodDays = Math.max(1, Math.min(366, Math.round((refEnd - fyStartEp) / 86_400_000) + 1));
        }
      }
    }
    const periodMinutes = periodDays * 24 * 60;

    const rows: ReportTableRow[] = [];
    let totalDownMins = 0;
    let openBd = 0;
    summaries.forEach((s) => {
      if (!matchesFilter(s.machineName, filters.machineName)) return;
      if (!matchesSearch([s.machineCode, s.machineName, s.processStage, s.nextDueDate], filters.search)) return;
      totalDownMins += s.totalDowntimeMinutes;
      openBd += s.openBreakdowns;
      const pmTotal = s.completedPmCount + s.duePmCount;
      const pmComp = pmTotal > 0 ? safeDiv(s.completedPmCount * 100, pmTotal, 100) : 100;
      const avail = Math.max(0, Math.min(100, 100 - safeDiv(s.totalDowntimeMinutes * 100, periodMinutes)));
      rows.push({
        id: s.id,
        statusCellKey: 'status',
        cells: {
          machineCode: s.machineCode,
          machineName: s.machineName,
          processStage: s.processStage || '-',
          pmRequired: s.pmRequired ? 'YES' : 'NO',
          openBreakdowns: s.openBreakdowns,
          totalBreakdowns: s.totalBreakdowns,
          downHrs: fmt2(s.totalDowntimeMinutes / 60),
          completedPm: s.completedPmCount,
          duePm: s.duePmCount,
          pmCompliance: `${fmt2(pmComp)}%`,
          availability: `${fmt2(avail)}%`,
          nextDueDate: s.nextDueDate || '-',
          status: s.openBreakdowns > 0 ? 'CRITICAL' : s.duePmCount > 0 ? 'WARNING' : 'OK',
        },
      });
    });
    return {
      reportKey,
      title: 'Machine Asset Health & Reliability Report',
      subtitle: `Machine PM compliance, breakdown count & availability (${periodDays}d calendar window)`,
      columns: [
        { key: 'machineCode', label: 'Code', mono: true },
        { key: 'machineName', label: 'Machine Name' },
        { key: 'processStage', label: 'Process' },
        { key: 'pmRequired', label: 'PM Req' },
        { key: 'openBreakdowns', label: 'Open B/D', align: 'right', mono: true },
        { key: 'totalBreakdowns', label: 'Total B/D', align: 'right', mono: true },
        { key: 'downHrs', label: 'Down Hrs', align: 'right', mono: true },
        { key: 'completedPm', label: 'PM Done', align: 'right', mono: true },
        { key: 'duePm', label: 'PM Due', align: 'right', mono: true },
        { key: 'pmCompliance', label: 'PM Comp %', align: 'right', mono: true },
        { key: 'availability', label: 'Avail %', align: 'right', mono: true },
        { key: 'nextDueDate', label: 'Next Due', mono: true },
        { key: 'status', label: 'Health' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total Machines', value: String(rows.length) },
        { label: 'Open Breakdowns', value: String(openBd) },
        { label: 'Cumulative Down Hrs', value: `${fmt2(totalDownMins / 60)} hrs` },
        { label: 'Healthy Machines', value: String(rows.filter((r) => r.cells.status === 'OK').length) },
      ],
    };
  }

  if (reportKey === 'rpt:maintenance:maintenance_log_book') {
    const rows: ReportTableRow[] = [];
    let pmDone = 0;
    machineDowntimes.forEach((r) => {
      const recType = effectiveRecordType(r);
      const dateStr = r.lastMaintenanceDate || r.scheduleDate || r.logDate;
      if (!inDateRange(dateStr, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(r.machineName, filters.machineName)) return;
      const stage = recType === 'PM_PLAN' ? effectiveWorkflowStage(r) : r.status;
      if (!matchesStatusFilter(stage, filters.statusFilter)) return;
      if (!matchesSearch([r.logNo, r.machineName, r.activityName, r.assignedTo, r.vendorName, r.rootCause, r.actionTaken, stage], filters.search)) return;
      if (stage === 'COMPLETED' || stage === 'RESOLVED') pmDone++;
      const spares = parseMaintenanceSpares(r.sparesJson);
      rows.push({
        id: r.id,
        statusCellKey: 'stage',
        cells: {
          logNo: r.logNo,
          recType: recType === 'PM_PLAN' ? 'Preventive PM' : 'Breakdown',
          machineName: r.machineName,
          activity: r.activityName || r.idleReason || r.category,
          frequency: r.frequency || '-',
          dueDate: r.dueDate || '-',
          completedDate: r.lastMaintenanceDate || r.logDate || '-',
          assignedTo: r.assignedTo || r.reportedBy || r.vendorName || '-',
          sparesCount: spares.length ? spares.map((s) => `${s.itemName} (${s.qty})`).join(', ') : '-',
          downMins: fmt0(r.downtimeMinutes),
          stage,
        },
      });
    });
    return {
      reportKey,
      title: 'Maintenance Log Book',
      subtitle: 'Complete Preventive Maintenance & Breakdown service register with spares',
      columns: [
        { key: 'logNo', label: 'Log No', mono: true },
        { key: 'recType', label: 'Type' },
        { key: 'machineName', label: 'Machine' },
        { key: 'activity', label: 'PM Activity / Issue' },
        { key: 'frequency', label: 'Freq' },
        { key: 'dueDate', label: 'Due Date', mono: true },
        { key: 'completedDate', label: 'Log / Done Date', mono: true },
        { key: 'assignedTo', label: 'Technician / Agency' },
        { key: 'sparesCount', label: 'Spares Consumed' },
        { key: 'downMins', label: 'Mins', align: 'right', mono: true },
        { key: 'stage', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total Log Entries', value: String(rows.length) },
        { label: 'Completed / Resolved', value: String(pmDone) },
        { label: 'PM Plans', value: String(rows.filter((r) => r.cells.recType === 'Preventive PM').length) },
        { label: 'Breakdowns', value: String(rows.filter((r) => r.cells.recType === 'Breakdown').length) },
      ],
    };
  }

  if (reportKey === 'rpt:maintenance:breakdown_maintenance_register') {
    const eventEpoch = (r: MachineDowntimeRecord): number | null => {
      const dt = parseMaintenanceDateTime(r.startTime || '');
      if (dt && dt.hasDate) return dt.epochMs;
      return parseDateToEpoch(r.logDate);
    };

    const filteredBds = machineDowntimes
      .filter((r) => {
        if (effectiveRecordType(r) !== 'BREAKDOWN') return false;
        if (!inDateRange(r.logDate, filters.dateFrom, filters.dateTo)) return false;
        if (!matchesFilter(r.machineName, filters.machineName)) return false;
        if (!matchesStatusFilter(r.status, filters.statusFilter)) return false;
        const reason = r.idleReason || r.rootCause || r.category;
        if (filters.reasonName && !reason.toLowerCase().includes(filters.reasonName.toLowerCase())) return false;
        if (!matchesSearch([r.logNo, r.machineName, reason, r.actionTaken, r.reportedBy, r.status], filters.search)) return false;
        return true;
      })
      .sort((a, b) => (eventEpoch(a) || 0) - (eventEpoch(b) || 0));

    const prevMachineEpoch = new Map<string, number>();
    const rows: ReportTableRow[] = [];
    let totalTtrHrs = 0;
    let tbfSum = 0;
    let tbfCount = 0;

    filteredBds.forEach((r) => {
      const mKey = r.machineName.trim().toLowerCase();
      const curEpoch = eventEpoch(r);
      const prevEpoch = prevMachineEpoch.get(mKey);
      const tbfHrs =
        curEpoch !== null && prevEpoch !== undefined && curEpoch >= prevEpoch
          ? (curEpoch - prevEpoch) / 3_600_000
          : null;
      if (curEpoch !== null) prevMachineEpoch.set(mKey, curEpoch);

      const reason = r.idleReason || r.rootCause || r.category;
      const ttrHrs = Number(r.downtimeMinutes || 0) / 60;
      totalTtrHrs += ttrHrs;
      if (tbfHrs !== null) {
        tbfSum += tbfHrs;
        tbfCount++;
      }

      rows.push({
        id: r.id,
        statusCellKey: 'status',
        cells: {
          logNo: r.logNo,
          startDateTime: r.startTime || r.logDate,
          endDateTime: r.endTime || '-',
          machineName: r.machineName,
          idleReason: reason || '-',
          solution: r.actionTaken || r.rootCause || '-',
          downDay: fmt2(ttrHrs / 24),
          downHrs: fmt2(ttrHrs),
          ttrHrs: fmt2(ttrHrs),
          tbfHrs: tbfHrs === null ? '-' : fmt2(tbfHrs),
          status: r.status,
        },
      });
    });

    return {
      reportKey,
      title: 'Breakdown Maintenance Register (MTTR / MTBF)',
      subtitle: 'Time-To-Repair (TTR) and chronological Time-Between-Failures (TBF) engineering tracker',
      columns: [
        { key: 'logNo', label: 'Log No', mono: true },
        { key: 'startDateTime', label: 'Start Date/Time', mono: true },
        { key: 'endDateTime', label: 'End Date/Time', mono: true },
        { key: 'machineName', label: 'Machine' },
        { key: 'idleReason', label: 'Breakdown / Idle Reason' },
        { key: 'solution', label: 'Root Cause & Action Taken' },
        { key: 'downDay', label: 'Down (Days)', align: 'right', mono: true },
        { key: 'downHrs', label: 'Down (Hrs)', align: 'right', mono: true },
        { key: 'ttrHrs', label: 'TTR (Hrs)', align: 'right', mono: true },
        { key: 'tbfHrs', label: 'TBF (Hrs)', align: 'right', mono: true },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Breakdown Events', value: String(rows.length) },
        { label: 'Total Downtime', value: `${fmt2(totalTtrHrs)} hrs` },
        { label: 'MTTR (Avg Repair)', value: `${fmt2(safeDiv(totalTtrHrs, rows.length))} hrs` },
        { label: 'MTBF (Avg Between)', value: tbfCount > 0 ? `${fmt2(safeDiv(tbfSum, tbfCount))} hrs` : 'First Failure' },
      ],
    };
  }

  // ==================== 6. SALES & DISPATCH REPORTS (3) ====================
  if (reportKey === 'rpt:sales:order_monitoring') {
    const orders = salesDocs.filter((d) => d.docType === 'SALES_ORDER');
    const lines = buildOrderMonitorLines(orders, items, prcs, dispatches);
    const rows: ReportTableRow[] = [];
    let totOrder = 0;
    let totDisp = 0;
    let totPend = 0;
    let overdueCnt = 0;

    lines.forEach((m) => {
      if (!inDateRange(m.order.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(m.order.customerName, filters.partyName)) return;
      if (!matchesFilter(m.line.itemName, filters.itemName)) return;
      const dueFlag = m.pendingQty <= 0 ? 'COMPLETED' : m.dueDays !== null && m.dueDays < 0 ? 'DELAYED' : 'IN_PROGRESS';
      if (!matchesStatusFilter(dueFlag, filters.statusFilter)) return;
      if (!matchesSearch([m.order.docNo, m.order.customerName, m.order.refNo, m.line.itemName, dueFlag], filters.search)) return;
      totOrder += m.orderQty;
      totDisp += m.dispatchQty;
      totPend += m.pendingQty;
      if (m.dueDays !== null && m.dueDays < 0 && m.pendingQty > 0) overdueCnt++;
      rows.push({
        id: `${m.order.id}_${m.lineIndex}`,
        statusCellKey: 'dueFlag',
        cells: {
          soNo: m.order.docNo,
          soDate: m.order.docDate,
          customerName: m.order.customerName,
          custPoNo: m.order.refNo || '-',
          itemName: m.line.itemName,
          stockQty: fmt2(m.stockQty),
          orderQty: fmt2(m.orderQty),
          wipQty: fmt2(m.wipQty),
          dispQty: fmt2(m.dispatchQty),
          pendQty: fmt2(m.pendingQty),
          deliveryDate: m.effectiveDeliveryDate || '-',
          dueDays: m.dueDays === null ? '-' : `${m.dueDays} d`,
          dueFlag,
        },
      });
    });

    return {
      reportKey,
      title: 'Sales Order Monitoring',
      subtitle: 'Live customer SO backlog vs Ready Stock, WIP & Delivery Challan dispatch',
      columns: [
        { key: 'soNo', label: 'SO No', mono: true },
        { key: 'soDate', label: 'SO Date', mono: true },
        { key: 'customerName', label: 'Customer' },
        { key: 'custPoNo', label: 'Cust PO', mono: true },
        { key: 'itemName', label: 'Finish Goods Valve' },
        { key: 'stockQty', label: 'Stock', align: 'right', mono: true },
        { key: 'orderQty', label: 'Order Qty', align: 'right', mono: true },
        { key: 'wipQty', label: 'WIP Qty', align: 'right', mono: true },
        { key: 'dispQty', label: 'Disp Qty', align: 'right', mono: true },
        { key: 'pendQty', label: 'Pending', align: 'right', mono: true },
        { key: 'deliveryDate', label: 'Deliv Date', mono: true },
        { key: 'dueDays', label: 'Due', align: 'right', mono: true },
        { key: 'dueFlag', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Order Lines', value: String(rows.length) },
        { label: 'Total Ordered', value: fmt2(totOrder) },
        { label: 'Dispatched Qty', value: fmt2(totDisp), sub: `Pend: ${fmt2(totPend)}` },
        { label: 'Overdue Lines', value: String(overdueCnt), sub: `${fmt2(safeDiv(totDisp * 100, totOrder))}% Shipped` },
      ],
    };
  }

  if (reportKey === 'rpt:sales:quotation_pipeline') {
    const quotations = salesDocs.filter((d) => d.docType === 'QUOTATION');
    const allSos = ds.salesDocs.filter((d) => d.docType === 'SALES_ORDER' && isNotCancelled(d.status));
    const soByQuot = new Map<string, SalesDocRecord>();
    allSos.forEach((so) => {
      if (so.sourceDocId) soByQuot.set(`ID:${so.sourceDocId.trim()}`, so);
      if (so.sourceDocNo) soByQuot.set(`NO:${so.sourceDocNo.trim().toUpperCase()}`, so);
    });

    const rows: ReportTableRow[] = [];
    let totalNet = 0;
    let convertedCount = 0;
    let approvedCount = 0;

    quotations.forEach((q) => {
      if (!inDateRange(q.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(q.customerName, filters.partyName)) return;
      const lines = parseSalesLines(q.itemsJson || '');
      if (filters.itemName && !lines.some((ln) => matchesFilter(ln.itemName, filters.itemName))) return;
      const linkedSo =
        (q.id ? soByQuot.get(`ID:${q.id.trim()}`) : undefined) ||
        (q.docNo ? soByQuot.get(`NO:${q.docNo.trim().toUpperCase()}`) : undefined);
      const effectiveStatus = linkedSo ? 'CONVERTED' : q.status;
      if (!matchesStatusFilter(effectiveStatus, filters.statusFilter)) return;
      const itemSummary =
        lines.length > 0
          ? `${lines[0].itemName}${lines.length > 1 ? ` +${lines.length - 1} more` : ''}`
          : '-';
      if (!matchesSearch([q.docNo, q.customerName, q.refNo, itemSummary, linkedSo?.docNo, effectiveStatus], filters.search)) {
        return;
      }

      const net = Number(q.netAmount || q.subTotal || 0);
      totalNet += net;
      if (linkedSo) convertedCount += 1;
      if (q.status === 'APPROVED' || q.status === 'COMPLETED' || linkedSo) approvedCount += 1;

      rows.push({
        id: q.id,
        statusCellKey: 'status',
        cells: {
          docNo: q.docNo,
          docDate: q.docDate,
          revNo: q.revNo || '00',
          customerName: q.customerName || '-',
          enqRef: q.sourceDocNo || '-',
          itemSummary,
          subTotal: fmt2(q.subTotal || 0),
          netAmount: fmt2(net),
          linkedSoNo: linkedSo?.docNo || '-',
          approvedBy: q.approvedBy || '-',
          status: effectiveStatus,
        },
      });
    });

    return {
      reportKey,
      title: 'Sales Quotation & Conversion Pipeline',
      subtitle: 'Quoted commercial proposals tracked against approved status & converted Sales Orders',
      columns: [
        { key: 'docNo', label: 'Quotation No', mono: true },
        { key: 'docDate', label: 'Date', mono: true },
        { key: 'revNo', label: 'Rev', mono: true },
        { key: 'customerName', label: 'Customer' },
        { key: 'enqRef', label: 'Enquiry Ref', mono: true },
        { key: 'itemSummary', label: 'Valve Items' },
        { key: 'subTotal', label: 'Taxable', align: 'right', mono: true },
        { key: 'netAmount', label: 'Net Quote Value', align: 'right', mono: true },
        { key: 'linkedSoNo', label: 'Linked SO', mono: true },
        { key: 'approvedBy', label: 'Approved By' },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Quotations', value: String(rows.length) },
        { label: 'Converted to SO', value: String(convertedCount), sub: `Rate: ${fmt2(safeDiv(convertedCount * 100, rows.length))}%` },
        { label: 'Approved / Won', value: String(approvedCount) },
        { label: 'Quoted Pipeline Value', value: `INR ${fmt0(totalNet)}` },
      ],
    };
  }

  if (reportKey === 'rpt:sales:dispatch_pod_register') {
    const rows: ReportTableRow[] = [];
    let totalDispatchedQty = 0;
    let deliveredPodCount = 0;
    let challanCount = 0;
    let packingCount = 0;

    dispatches.forEach((d) => {
      if (!inDateRange(d.dispatchDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(d.customerName, filters.partyName)) return;
      const lines = parseSalesLines(d.itemsJson || '');
      const prodDisplay =
        d.productName?.trim() ||
        (lines.length > 0 ? `${lines[0].itemName}${lines.length > 1 ? ` +${lines.length - 1}` : ''}` : '-');
      if (filters.itemName) {
        const hitDirect = matchesFilter(d.productName, filters.itemName);
        const hitLine = lines.some((ln) => matchesFilter(ln.itemName, filters.itemName));
        if (!hitDirect && !hitLine) return;
      }
      const meta = parseLogisticsMeta(d.boxDetailsText);
      const docType = effectiveDispatchType(d);
      const podDisplay = docType === 'PACKING' ? 'N/A' : meta.podStatus;
      if (filters.statusFilter) {
        const sf = filters.statusFilter.trim().toUpperCase();
        if (String(d.status || '').toUpperCase() !== sf && podDisplay !== sf) return;
      }
      if (
        !matchesSearch(
          [d.dispatchNo, d.soNo, d.invoiceNo, d.customerName, prodDisplay, d.lrNo, d.vehicleNo, meta.ewayBillNo, meta.receivedBy, podDisplay, d.status],
          filters.search
        )
      ) {
        return;
      }
      if (docType === 'DELIVERY_CHALLAN') {
        challanCount += 1;
        totalDispatchedQty += Number(d.totalQty || 0);
        if (meta.podStatus === 'DELIVERED') deliveredPodCount += 1;
      } else {
        packingCount += 1;
      }

      rows.push({
        id: d.id,
        statusCellKey: 'podStatus',
        cells: {
          dispatchNo: d.dispatchNo,
          dispatchDate: d.dispatchDate,
          docType: docType === 'PACKING' ? 'Packing Slip' : 'Delivery Challan',
          customerName: d.customerName || '-',
          soNo: d.soNo || '-',
          invoiceNo: d.invoiceNo || '-',
          productName: prodDisplay,
          totalQty: fmt2(d.totalQty || 0),
          boxCount: d.boxCount || 0,
          lrNo: d.lrNo || '-',
          ewayBillNo: meta.ewayBillNo || '-',
          podStatus: podDisplay,
          podDate: meta.podDate || '-',
          receivedBy: meta.receivedBy || '-',
          status: d.status,
        },
      });
    });

    return {
      reportKey,
      title: 'Dispatch, Packing & POD Register',
      subtitle: 'Packing slips, Delivery Challans, LR/E-Way numbers & Proof-of-Delivery confirmation',
      columns: [
        { key: 'dispatchNo', label: 'Doc No', mono: true },
        { key: 'dispatchDate', label: 'Date', mono: true },
        { key: 'docType', label: 'Type' },
        { key: 'customerName', label: 'Customer' },
        { key: 'soNo', label: 'SO No', mono: true },
        { key: 'invoiceNo', label: 'Invoice', mono: true },
        { key: 'productName', label: 'Product' },
        { key: 'totalQty', label: 'Qty', align: 'right', mono: true },
        { key: 'boxCount', label: 'Boxes', align: 'right', mono: true },
        { key: 'lrNo', label: 'LR / Docket', mono: true },
        { key: 'ewayBillNo', label: 'E-Way Bill', mono: true },
        { key: 'podStatus', label: 'POD Status' },
        { key: 'podDate', label: 'POD Date', mono: true },
        { key: 'receivedBy', label: 'Receiver' },
        { key: 'status', label: 'Doc Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'Total Documents', value: String(rows.length), sub: `PK: ${packingCount} | DC: ${challanCount}` },
        { label: 'Dispatched Qty (DC)', value: fmt2(totalDispatchedQty) },
        { label: 'POD Delivered', value: `${deliveredPodCount} / ${challanCount}` },
        { label: 'POD Completion %', value: `${fmt2(safeDiv(deliveredPodCount * 100, challanCount, 100))}%` },
      ],
    };
  }

  // ==================== 7. ACCOUNTS & GST REPORTS (1) ====================
  if (reportKey === 'rpt:accounts:gst_aging_register') {
    const targetTypes = new Set(['SALES_INVOICE', 'EXPORT_INVOICE', 'PURCHASE_BILL', 'CREDIT_NOTE', 'DEBIT_NOTE']);
    const todayEp = new Date();
    todayEp.setHours(0, 0, 0, 0);
    const todayMs = todayEp.getTime();

    const rows: ReportTableRow[] = [];
    let totalTaxable = 0;
    let totalGst = 0;
    let totalReceivableBal = 0;
    let totalPayableBal = 0;

    financeVouchers
      .filter((v) => targetTypes.has(String(v.voucherType || '').toUpperCase()))
      .forEach((v) => {
        if (!inDateRange(v.voucherDate, filters.dateFrom, filters.dateTo)) return;
        if (!matchesFilter(v.partyName, filters.partyName)) return;
        if (!matchesStatusFilter(v.status, filters.statusFilter)) return;
        if (!matchesSearch([v.voucherNo, v.voucherType, v.partyName, v.partyGstin, v.soOrPoNo, v.refDocNo, v.status], filters.search)) {
          return;
        }
        const net = Number(v.netAmount || 0);
        const bal = Math.max(0, Number(v.balanceAmount ?? net - Number(v.paidAmount || 0)));
        const refEp = parseDateToEpoch(v.dueDate || v.voucherDate);
        const overdueDays = bal > 0 && refEp !== null ? Math.max(0, Math.floor((todayMs - refEp) / 86_400_000)) : 0;
        const bucket =
          bal <= 0.01
            ? 'PAID'
            : overdueDays <= 0
              ? 'CURRENT'
              : overdueDays <= 30
                ? '0-30 Days'
                : overdueDays <= 60
                  ? '31-60 Days'
                  : overdueDays <= 90
                    ? '61-90 Days'
                    : '90+ Days';

        const gstSum = Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0);
        totalTaxable += Number(v.subTotal || 0);
        totalGst += gstSum;
        if (v.voucherType === 'PURCHASE_BILL') totalPayableBal += bal;
        else if (v.voucherType !== 'CREDIT_NOTE') totalReceivableBal += bal;

        rows.push({
          id: v.id,
          statusCellKey: 'status',
          cells: {
            voucherNo: v.voucherNo,
            voucherDate: v.voucherDate,
            dueDate: v.dueDate || '-',
            voucherType: v.voucherType.replace(/_/g, ' '),
            partyName: v.partyName || '-',
            partyGstin: v.partyGstin || '-',
            subTotal: fmt2(v.subTotal || 0),
            cgst: fmt2(v.cgstAmount || 0),
            sgst: fmt2(v.sgstAmount || 0),
            igst: fmt2(v.igstAmount || 0),
            netAmount: fmt2(net),
            balance: fmt2(bal),
            agingBucket: bucket,
            status: v.status,
          },
        });
      });

    return {
      reportKey,
      title: 'GST Sales, Purchase & Aging Register',
      subtitle: 'Taxable turnover, CGST/SGST/IGST breakup & 30/60/90+ day AR/AP outstanding',
      columns: [
        { key: 'voucherNo', label: 'Voucher No', mono: true },
        { key: 'voucherDate', label: 'Date', mono: true },
        { key: 'dueDate', label: 'Due Date', mono: true },
        { key: 'voucherType', label: 'Voucher Type' },
        { key: 'partyName', label: 'Party / Account' },
        { key: 'partyGstin', label: 'GSTIN', mono: true },
        { key: 'subTotal', label: 'Taxable', align: 'right', mono: true },
        { key: 'cgst', label: 'CGST', align: 'right', mono: true },
        { key: 'sgst', label: 'SGST', align: 'right', mono: true },
        { key: 'igst', label: 'IGST', align: 'right', mono: true },
        { key: 'netAmount', label: 'Invoice Net', align: 'right', mono: true },
        { key: 'balance', label: 'Balance Due', align: 'right', mono: true },
        { key: 'agingBucket', label: 'Aging Bucket' },
        { key: 'status', label: 'Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'GST Vouchers', value: String(rows.length) },
        { label: 'Taxable Turnover', value: `INR ${fmt0(totalTaxable)}`, sub: `Tax: INR ${fmt0(totalGst)}` },
        { label: 'Receivable Due (AR)', value: `INR ${fmt0(totalReceivableBal)}` },
        { label: 'Payable Due (AP)', value: `INR ${fmt0(totalPayableBal)}` },
      ],
    };
  }

  // ==================== 8. NPD REPORTS (1) ====================
  if (reportKey === 'rpt:npd:feasibility_pipeline') {
    const enquiries = salesDocs.filter((d) => d.docType === 'ENQUIRY');
    const allSales = ds.salesDocs.filter((d) => isNotCancelled(d.status));
    const allPrcs = ds.prcs.filter((p) => isNotCancelled(p.status));
    const allPurch = ds.purchaseDocs.filter((d) => isNotCancelled(d.status));

    const rows: ReportTableRow[] = [];
    let pendingCnt = 0;
    let feasibleCnt = 0;
    let rejectedCnt = 0;

    enquiries.forEach((enq) => {
      if (!inDateRange(enq.docDate, filters.dateFrom, filters.dateTo)) return;
      if (!matchesFilter(enq.customerName, filters.partyName)) return;
      const lines = parseSalesLines(enq.itemsJson || '');
      if (filters.itemName && !lines.some((ln) => matchesFilter(ln.itemName, filters.itemName))) return;
      const queue = classifyEnquiryQueue(enq);
      if (filters.statusFilter) {
        const sf = filters.statusFilter.trim().toUpperCase();
        if (queue !== sf && String(enq.status || '').toUpperCase() !== sf) return;
      }
      const links = findEnquiryLinkedDocs({
        enquiry: enq,
        salesDocs: allSales,
        prcs: allPrcs,
        purchaseDocs: allPurch,
      });
      const itemSummary =
        lines.length > 0
          ? `${lines[0].itemName}${lines.length > 1 ? ` +${lines.length - 1} more` : ''}`
          : '-';
      const quotRef = links.activeQuotation?.docNo || links.quotations[0]?.docNo || '-';
      const prcRefs = (links.activeSamplePrcs.length ? links.activeSamplePrcs : links.samplePrcs)
        .map((p) => p.prcNo)
        .join(', ') || '-';
      const indentRefs = (links.activeIndents.length ? links.activeIndents : links.indents)
        .map((d) => d.docNo)
        .join(', ') || '-';

      if (!matchesSearch([enq.docNo, enq.customerName, enq.refNo, itemSummary, queue, quotRef, prcRefs, indentRefs], filters.search)) {
        return;
      }

      if (queue === 'ACCEPTED') feasibleCnt += 1;
      else if (queue === 'REJECTED') rejectedCnt += 1;
      else if (queue === 'PENDING') pendingCnt += 1;

      const feasLines = lines.filter((l) => String(l.feasibilityStatus || '').toUpperCase() === 'FEASIBLE').length;
      const nfLines = lines.filter((l) => String(l.feasibilityStatus || '').toUpperCase() === 'NOT_FEASIBLE').length;
      const lineBreakdown = lines.length > 0 ? `${feasLines}F / ${nfLines}NF / ${lines.length}T` : '-';

      rows.push({
        id: enq.id,
        statusCellKey: 'queueBucket',
        cells: {
          docNo: enq.docNo,
          docDate: enq.docDate,
          customerName: enq.customerName || '-',
          itemSummary,
          lineCount: lines.length,
          lineBreakdown,
          queueBucket: queue,
          linkedQuot: quotRef,
          linkedSamplePrc: prcRefs,
          linkedIndent: indentRefs,
          status: enq.status,
        },
      });
    });

    return {
      reportKey,
      title: 'NPD Feasibility & Sample PRC Pipeline',
      subtitle: 'Engineering feasibility review, per-line breakdown & linked Quotation / Sample PRC / Indent trace',
      columns: [
        { key: 'docNo', label: 'Enquiry No', mono: true },
        { key: 'docDate', label: 'Date', mono: true },
        { key: 'customerName', label: 'Customer' },
        { key: 'itemSummary', label: 'Requested Valve(s)' },
        { key: 'lineCount', label: 'Lines', align: 'right', mono: true },
        { key: 'lineBreakdown', label: 'Line F/NF/Tot', mono: true },
        { key: 'queueBucket', label: 'Feasibility' },
        { key: 'linkedQuot', label: 'Quotation', mono: true },
        { key: 'linkedSamplePrc', label: 'Sample PRC', mono: true },
        { key: 'linkedIndent', label: 'Indent Ref', mono: true },
        { key: 'status', label: 'Doc Status' },
      ],
      rows,
      summaryMetrics: [
        { label: 'NPD Enquiries', value: String(rows.length) },
        { label: 'Pending Review', value: String(pendingCnt) },
        { label: 'Feasible / Accepted', value: String(feasibleCnt) },
        { label: 'Not Feasible / Regret', value: String(rejectedCnt) },
      ],
    };
  }

  return {
    reportKey,
    title: 'Report Not Found',
    subtitle: 'Select a valid report from the Report Hub modules',
    columns: [],
    rows: [],
    summaryMetrics: [],
  };
}

export function buildPrcJobCostingReportResult(
  rows: PrcJobCostRow[],
  meta: { selectedFy: string; scopeByFy: boolean; statusFilter?: string }
): GeneratedReportResult {
  const totalRev = rows.reduce((s, r) => s + r.sellingRevenue, 0);
  const totalActual = rows.reduce((s, r) => s + r.actualTotalCost, 0);
  const totalProfit = totalRev - totalActual;
  const avgMargin = totalRev > 0 ? (totalProfit / totalRev) * 100 : 0;

  return {
    reportKey: 'rpt:production:prc_job_costing',
    title: 'PRC Job Costing & Profit Margin Statement',
    subtitle: `${meta.scopeByFy && meta.selectedFy ? `FY ${meta.selectedFy}` : 'All Financial Years'}${meta.statusFilter ? ` • Status: ${meta.statusFilter}` : ''} • BOM + Actual RM Issue + Master Rates`,
    columns: [
      { key: 'prcNo', label: 'PRC No', mono: true },
      { key: 'prcDate', label: 'Date', mono: true },
      { key: 'productName', label: 'Product' },
      { key: 'customerName', label: 'Customer' },
      { key: 'qty', label: 'Qty', align: 'right', mono: true },
      { key: 'rawMaterialCost', label: 'RM Cost', align: 'right', mono: true },
      { key: 'outsourceCost', label: 'Outsource', align: 'right', mono: true },
      { key: 'machiningLabourCost', label: 'Machining', align: 'right', mono: true },
      { key: 'scrapRecovery', label: '-Scrap Rec', align: 'right', mono: true },
      { key: 'actualTotalCost', label: 'Total Cost', align: 'right', mono: true },
      { key: 'actualUnitCost', label: 'Unit Cost', align: 'right', mono: true },
      { key: 'sellingRevenue', label: 'Revenue', align: 'right', mono: true },
      { key: 'netProfit', label: 'Net Profit', align: 'right', mono: true },
      { key: 'marginPercent', label: 'Margin %', align: 'right', mono: true },
      { key: 'costBasis', label: 'RM Basis' },
    ],
    rows: rows.map((r) => ({
      id: r.prcNo,
      statusCellKey: 'costBasis',
      cells: {
        prcNo: r.prcNo,
        prcDate: r.prcDate || '-',
        productName: r.productName,
        customerName: r.customerName,
        qty: fmt2(r.qty),
        rawMaterialCost: fmt2(r.rawMaterialCost),
        outsourceCost: fmt2(r.outsourceCost),
        machiningLabourCost: fmt2(r.machiningLabourCost),
        scrapRecovery: fmt2(r.scrapRecovery),
        actualTotalCost: fmt2(r.actualTotalCost),
        actualUnitCost: fmt2(r.actualUnitCost),
        sellingRevenue: fmt2(r.sellingRevenue),
        netProfit: fmt2(r.netProfit),
        marginPercent: `${r.marginPercent.toFixed(1)}%`,
        costBasis: r.costBasis,
      },
    })),
    summaryMetrics: [
      { label: 'Evaluated PRCs', value: String(rows.length) },
      { label: 'Total Revenue', value: `INR ${fmt0(totalRev)}` },
      { label: 'Actual Mfg Cost', value: `INR ${fmt0(totalActual)}` },
      { label: 'Net Profit (Margin)', value: `INR ${fmt0(totalProfit)}`, sub: `${avgMargin.toFixed(1)}%` },
    ],
  };
}
