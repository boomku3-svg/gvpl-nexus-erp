import { ERP_CONSTANTS } from '../types/erp';
import type {
  BomDefinitionRecord,
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  MachineDowntimeRecord,
  OutsourceChallanRecord,
  PrcRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  ShiftAttendanceRecord,
  StoreTxnRecord,
} from '../types/erp';
import { computeLiveOpenDemandByItem, computeMrpRows } from '../data/productionCatalog';
import {
  effectiveDispatchType,
  parseChallanBatches,
  parsePackingBatches,
} from './salesHelpers';

export type CloudSyncLevel = 'LIVE' | 'SYNCING' | 'CACHE' | 'PARTIAL' | 'PENDING' | 'ERROR';

export interface CloudSyncBadgeState {
  level: CloudSyncLevel;
  label: string;
  detail: string;
}

export interface MonthlySalesInvoicePoint {
  monthLabel: string;
  yearMonthKey: string;
  salesOrderValue: number;
  invoiceValue: number;
}

export interface DashboardStageWorkload {
  stageName: string;
  pendingQc: number;
  pendingQty: number;
  stockQty: number;
  prcCount: number;
}

export interface DashboardMetricsSnapshot {
  totalPrcs: number;
  activePrcs: number;
  onHoldPrcs: number;
  completedPrcs: number;
  totalOrderValue: number;
  orderAvgValue: number;
  conversionRatePct: number;
  openSalesOrderCount: number;
  openSalesOrderValue: number;
  openDemandQty: number;
  pendingQuotationCount: number;
  pendingEnquiryCount: number;
  openPoCount: number;
  inventoryValue: number;
  mrpShortageCount: number;
  lowStockCount: number;
  demandCoveragePct: number | null;
  qcDecidedCount: number;
  qcPassedCount: number;
  qcFailedCount: number;
  qcPendingHoldCount: number;
  qcPassRatePct: number | null;
  defectRatePct: number;
  pendingChallanCount: number;
  pendingPackingCount: number;
  delayedDispatchCount: number;
  delayAndHoldCount: number;
  todayDispatchCount: number;
  oeePct: number;
  totalPendingOutsource: number;
  todayShiftPresent: number;
  todayShiftLogged: number;
  openBreakdowns: number;
  monthlyTrend: MonthlySalesInvoicePoint[];
  stageWorkloads: DashboardStageWorkload[];
}

const FY_MONTHS: Array<{ monthNum: number; label: string }> = [
  { monthNum: 4, label: 'Apr' },
  { monthNum: 5, label: 'May' },
  { monthNum: 6, label: 'Jun' },
  { monthNum: 7, label: 'Jul' },
  { monthNum: 8, label: 'Aug' },
  { monthNum: 9, label: 'Sep' },
  { monthNum: 10, label: 'Oct' },
  { monthNum: 11, label: 'Nov' },
  { monthNum: 12, label: 'Dec' },
  { monthNum: 1, label: 'Jan' },
  { monthNum: 2, label: 'Feb' },
  { monthNum: 3, label: 'Mar' },
];

const ACTIVE_PRC_STATUSES = new Set(['PLANNING', 'IN_PROGRESS', 'ON_HOLD']);
const OPEN_PO_STATUSES = new Set(['PENDING', 'APPROVED']);
const CLOSED_SALES_STATUSES = new Set(['COMPLETED', 'CANCELLED', 'SHORT_CLOSED', 'REGRETTED']);
const CLOSED_DISPATCH_STATUSES = new Set(['DISPATCHED', 'COMPLETED', 'CANCELLED']);
const PRESENT_SHIFT_STATUSES = new Set(['PRESENT', 'OVERTIME']);

export function getTodayIso(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function parseFlexibleDate(raw?: string | null): { year: number; month: number; day: number } | null {
  if (!raw || !raw.trim()) return null;
  const cleaned = raw.trim().split('T')[0].split(' ')[0];
  const parts = cleaned.split(/[-/.]/);
  if (parts.length !== 3) return null;
  const a = Number.parseInt(parts[0], 10);
  const b = Number.parseInt(parts[1], 10);
  const c = Number.parseInt(parts[2], 10);
  if (!Number.isFinite(a) || !Number.isFinite(b) || !Number.isFinite(c)) return null;

  let year = 0;
  let month = 0;
  let day = 0;
  if (parts[0].length === 4) {
    year = a;
    month = b;
    day = c;
  } else if (parts[2].length === 4) {
    year = c;
    month = b;
    day = a;
  } else if (parts[2].length === 2) {
    year = 2000 + c;
    month = b;
    day = a;
  } else {
    return null;
  }

  if (year < 2000 || year > 2100) return null;
  if (month < 1 || month > 12 || day < 1 || day > 31) return null;
  return { year, month, day };
}

export function toIsoDateOrNull(raw?: string | null): string | null {
  const p = parseFlexibleDate(raw);
  if (!p) return null;
  return `${String(p.year).padStart(4, '0')}-${String(p.month).padStart(2, '0')}-${String(p.day).padStart(2, '0')}`;
}

export function toYearMonthKey(raw?: string | null): string | null {
  const p = parseFlexibleDate(raw);
  if (!p) return null;
  return `${String(p.year).padStart(4, '0')}-${String(p.month).padStart(2, '0')}`;
}

export function matchesDateIso(raw: string | undefined | null, targetIso: string): boolean {
  const parsed = toIsoDateOrNull(raw);
  if (!parsed) return false;
  const target = toIsoDateOrNull(targetIso) || targetIso.trim();
  return parsed === target;
}

export function parseFyStartYear(financialYear?: string | null, fallbackYear = 2026): number {
  if (!financialYear) return fallbackYear;
  const match = financialYear.match(/(\d{4})/);
  return match ? Number.parseInt(match[1], 10) : fallbackYear;
}

export function resolveCloudSyncBadge(params: {
  syncErrorsCount: number;
  pendingSyncCount: number;
  fromCacheCount: number;
  syncStatus: 'SYNCING' | 'LIVE' | 'ERROR';
  lastServerSyncAt?: string | null;
  isDeviceOffline?: boolean;
  offlineGraceElapsed?: boolean;
  totalCollections?: number;
}): CloudSyncBadgeState {
  const totalCols = params.totalCollections ?? 34;
  if (params.syncErrorsCount >= totalCols && params.syncErrorsCount > 0) {
    return {
      level: 'ERROR',
      label: `SYNC ERROR (${params.syncErrorsCount})`,
      detail: `All ${params.syncErrorsCount} collections failed to sync`,
    };
  }
  if (params.isDeviceOffline && params.offlineGraceElapsed) {
    return {
      level: 'CACHE',
      label: 'OFFLINE CACHE',
      detail: 'No internet connection — auto-reconnecting when online',
    };
  }
  if (params.syncErrorsCount > 0 || params.syncStatus === 'ERROR') {
    const n = Math.max(1, params.syncErrorsCount);
    return {
      level: 'PARTIAL',
      label: `PARTIAL SYNC (${n})`,
      detail: `${n} of ${totalCols} collection${n > 1 ? 's' : ''} reported an issue; others remain live`,
    };
  }
  if (params.pendingSyncCount > 0) {
    return {
      level: 'PENDING',
      label: `SYNCING (${params.pendingSyncCount})`,
      detail: `${params.pendingSyncCount} pending offline write${params.pendingSyncCount > 1 ? 's' : ''}`,
    };
  }
  if (params.fromCacheCount >= totalCols && params.offlineGraceElapsed && !params.lastServerSyncAt) {
    return {
      level: 'CACHE',
      label: 'OFFLINE CACHE',
      detail: 'Showing cached data while waiting for server',
    };
  }
  if (params.syncStatus !== 'LIVE' && !params.lastServerSyncAt) {
    return {
      level: 'SYNCING',
      label: 'SYNCING...',
      detail: 'Connecting to Cloud Firestore',
    };
  }
  return {
    level: 'LIVE',
    label: 'CLOUD SYNCED',
    detail: params.lastServerSyncAt ? `Last server sync: ${params.lastServerSyncAt}` : 'Connected live to Cloud Firestore',
  };
}

export function buildSyncErrorSignature(syncErrors: Record<string, string>): string {
  return Object.entries(syncErrors)
    .map(([k, v]) => `${k.trim()}=${(v || 'ERROR').trim().slice(0, 64)}`)
    .filter((entry) => !entry.startsWith('='))
    .sort()
    .join('|');
}

export function shouldShowPartialSyncBanner(
  currentSignature: string,
  dismissedSignature: string | null
): boolean {
  return currentSignature.length > 0 && currentSignature !== dismissedSignature;
}

export interface ComputeDashboardInput {
  financialYear: string;
  items: ItemRecord[];
  prcs: PrcRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
  allDispatches: DispatchRecord[];
  salesDocs: SalesDocRecord[];
  allSalesDocs: SalesDocRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  financeVouchers: FinanceVoucherRecord[];
  shiftAttendance: ShiftAttendanceRecord[];
  machineDowntime: MachineDowntimeRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  todayIso?: string;
}

export function computeDashboardMetrics(input: ComputeDashboardInput): DashboardMetricsSnapshot {
  const {
    financialYear,
    items,
    prcs,
    purchaseDocs,
    storeTxns,
    qcRecords,
    dispatches,
    allDispatches,
    salesDocs,
    allSalesDocs,
    outsourceChallans,
    financeVouchers,
    shiftAttendance,
    machineDowntime,
    bomDefinitions = [],
  } = input;
  const todayIso = input.todayIso || getTodayIso();

  const totalPrcs = prcs.length;
  const activePrcs = prcs.filter((p) => ACTIVE_PRC_STATUSES.has(String(p.status || '').toUpperCase())).length;
  const onHoldPrcs = prcs.filter((p) => String(p.status || '').toUpperCase() === 'ON_HOLD').length;
  const completedPrcs = prcs.filter((p) => String(p.status || '').toUpperCase() === 'COMPLETED').length;
  const totalOrderValue = prcs.reduce((sum, p) => sum + (Number(p.orderValue) || 0), 0);
  const orderAvgValue = totalPrcs > 0 ? totalOrderValue / totalPrcs : 0;
  const completedOrActive = prcs.filter((p) => {
    const s = String(p.status || '').toUpperCase();
    return s === 'COMPLETED' || s === 'IN_PROGRESS';
  }).length;
  const conversionRatePct = totalPrcs > 0 ? (completedOrActive * 100) / totalPrcs : 0;

  // Sales & quotations
  const openSalesOrders = salesDocs.filter(
    (s) =>
      String(s.docType || '').toUpperCase() === 'SALES_ORDER' &&
      !CLOSED_SALES_STATUSES.has(String(s.status || '').toUpperCase())
  );
  const openSalesOrderValue = openSalesOrders.reduce((sum, s) => sum + (Number(s.netAmount) || 0), 0);
  const pendingQuotationCount = salesDocs.filter(
    (s) => String(s.docType || '').toUpperCase() === 'QUOTATION' && String(s.status || '').toUpperCase() === 'PENDING'
  ).length;
  const pendingEnquiryCount = salesDocs.filter(
    (s) => String(s.docType || '').toUpperCase() === 'ENQUIRY' && String(s.status || '').toUpperCase() === 'PENDING'
  ).length;

  // Purchase orders: strictly PENDING / APPROVED only
  const openPoCount = purchaseDocs.filter(
    (p) =>
      String(p.docType || '').toUpperCase() === 'PO' &&
      OPEN_PO_STATUSES.has(String(p.status || '').toUpperCase())
  ).length;

  // Inventory & Live MRP Shortages
  const inventoryValue = items.reduce((sum, i) => sum + (Number(i.stockQty) || 0) * (Number(i.price) || 0), 0);
  const lowStockCount = items.filter((i) => (Number(i.minStockQty) || 0) > 0 && (Number(i.stockQty) || 0) < (Number(i.minStockQty) || 0)).length;
  const mrpRows = computeMrpRows(items, prcs, purchaseDocs, storeTxns, {
    salesDocs: allSalesDocs,
    dispatches: allDispatches,
    bomDefinitions,
  });
  const mrpShortageCount = mrpRows.filter((r) => (Number(r.netShortage) || 0) > 0).length;

  // Apples-to-apples Finished Goods Demand Coverage (capped per demanded item)
  const liveOpenDemandByItem = computeLiveOpenDemandByItem(allSalesDocs, allDispatches);
  let openDemandQty = 0;
  liveOpenDemandByItem.forEach((v) => {
    openDemandQty += v;
  });
  const stockByItemKey = new Map<string, number>();
  items.forEach((it) => {
    const key = String(it.itemName || '').trim().toLowerCase();
    if (!key) return;
    stockByItemKey.set(key, (stockByItemKey.get(key) || 0) + Math.max(0, Number(it.stockQty) || 0));
  });
  let demandCoveragePct: number | null = null;
  if (openDemandQty > 0) {
    let covered = 0;
    liveOpenDemandByItem.forEach((reqQty, itemKey) => {
      const avail = stockByItemKey.get(itemKey) || 0;
      covered += Math.min(avail, reqQty);
    });
    demandCoveragePct = Math.min(100, Math.max(0, (covered * 100) / openDemandQty));
  }

  // QC Pass Rate (decided PASS / FAIL only — null when 0 decided)
  const qcPassedCount = qcRecords.filter((q) => String(q.result || '').toUpperCase() === 'PASS').length;
  const qcFailedCount = qcRecords.filter((q) => String(q.result || '').toUpperCase() === 'FAIL').length;
  const qcDecidedCount = qcPassedCount + qcFailedCount;
  const qcPendingHoldCount = qcRecords.filter((q) => {
    const r = String(q.result || '').toUpperCase();
    return r === 'PENDING' || r === 'HOLD';
  }).length;
  const qcPassRatePct = qcDecidedCount > 0 ? (qcPassedCount * 100) / qcDecidedCount : null;

  const totalInspected = qcRecords.reduce((sum, q) => sum + (Number(q.inspectedQty) || 0), 0);
  const totalRejected =
    qcRecords.reduce((sum, q) => sum + (Number(q.rejectedQty) || 0), 0) +
    prcs.reduce((sum, p) => sum + (Number(p.rejectedQty) || 0), 0);
  const totalProduced = Math.max(
    prcs.reduce((sum, p) => sum + (Number(p.completedQty) || 0), 0),
    totalInspected
  );
  const defectRatePct = totalProduced > 0 ? Math.min(100, Math.max(0, (totalRejected * 100) / totalProduced)) : 0;

  // Dispatches: exclude CANCELLED and separate PACKING vs DELIVERY_CHALLAN
  const nonCancelledDispatches = dispatches.filter((d) => String(d.status || '').toUpperCase() !== 'CANCELLED');
  const pendingChallanCount = nonCancelledDispatches.filter(
    (d) =>
      effectiveDispatchType(d) !== 'PACKING' &&
      !CLOSED_DISPATCH_STATUSES.has(String(d.status || '').toUpperCase())
  ).length;
  const pendingPackingCount = nonCancelledDispatches.filter(
    (d) =>
      effectiveDispatchType(d) === 'PACKING' &&
      !CLOSED_DISPATCH_STATUSES.has(String(d.status || '').toUpperCase())
  ).length;
  const delayedDispatchCount = nonCancelledDispatches.filter(
    (d) => String(d.status || '').toUpperCase() === 'DELAYED'
  ).length;
  const todayDispatchCount = nonCancelledDispatches.filter((d) => {
    const st = String(d.status || '').toUpperCase();
    return (
      effectiveDispatchType(d) !== 'PACKING' &&
      (st === 'DISPATCHED' || st === 'COMPLETED') &&
      matchesDateIso(d.dispatchDate, todayIso)
    );
  }).length;

  // Plant OEE
  const totalPlannedQty = prcs.reduce((sum, p) => sum + (Number(p.qty) || 0), 0);
  const completionRatio = totalPlannedQty > 0 ? prcs.reduce((sum, p) => sum + (Number(p.completedQty) || 0), 0) / totalPlannedQty : 0;
  const qualityRatio = Math.min(1, Math.max(0, 1 - defectRatePct / 100));
  const oeePct = totalPrcs > 0 ? Math.min(99, Math.max(0, 0.85 * (0.55 + 0.45 * completionRatio) * qualityRatio * 100)) : 0;

  // Outsource pending qty
  const totalPendingOutsource = outsourceChallans
    .filter((vc) => String(vc.status || '').toUpperCase() === 'PENDING')
    .reduce((sum, vc) => sum + (Number(vc.pendingQty) || 0), 0);

  // Today-only shift attendance & open machine breakdowns (exclude PM_PLAN)
  const todayAttendance = shiftAttendance.filter((a) => matchesDateIso(a.attendanceDate, todayIso));
  const todayShiftPresent = todayAttendance.filter((a) => PRESENT_SHIFT_STATUSES.has(String(a.status || '').toUpperCase())).length;
  const openBreakdowns = machineDowntime.filter((m) => {
    const rt = String(m.recordType || '').toUpperCase();
    const st = String(m.status || '').toUpperCase();
    return rt !== 'PM_PLAN' && st !== 'RESOLVED' && st !== 'COMPLETED';
  }).length;

  // Stage workload: strictly active PRCs (PLANNING / IN_PROGRESS / ON_HOLD), deducting completed/packed/dispatched qty
  const packedByBatch = new Map<string, number>();
  const dispatchedByBatch = new Map<string, number>();
  allDispatches.forEach((d) => {
    if (String(d.status || '').toUpperCase() === 'CANCELLED') return;
    const type = effectiveDispatchType(d);
    if (type === 'PACKING') {
      const rows = parsePackingBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.packingQty) || 0) > 0) {
            packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(r.packingQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    } else if (type === 'DELIVERY_CHALLAN') {
      const rows = parseChallanBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.boxQty) || 0) > 0) {
            dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(r.boxQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    }
  });

  const activePrcList = prcs.filter((p) => ACTIVE_PRC_STATUSES.has(String(p.status || '').toUpperCase()));
  const pendingVcs = outsourceChallans.filter((vc) => String(vc.status || '').toUpperCase() === 'PENDING');

  const remainingOpenQty = (p: PrcRecord): number => {
    const prcKey = String(p.prcNo || '').trim().toLowerCase();
    const batchKey = String(p.batchNo || '').trim().toLowerCase();
    const packed = Math.max(packedByBatch.get(prcKey) || 0, batchKey ? packedByBatch.get(batchKey) || 0 : 0);
    const dispatched = Math.max(dispatchedByBatch.get(prcKey) || 0, batchKey ? dispatchedByBatch.get(batchKey) || 0 : 0);
    const fulfilled = Math.max(Number(p.completedQty) || 0, packed, dispatched);
    return Math.max(0, (Number(p.qty) || 0) - fulfilled);
  };

  const stageWorkloads: DashboardStageWorkload[] = ERP_CONSTANTS.PROCESS_STAGES.map((stage) => {
    const stageLower = stage.toLowerCase();
    const matchingPrcs = activePrcList.filter((p) => String(p.currentStage || '').toLowerCase() === stageLower);
    const matchingVcs = pendingVcs.filter((vc) => String(vc.processName || '').toLowerCase() === stageLower);
    const pendingQty =
      matchingPrcs.reduce((sum, p) => sum + remainingOpenQty(p), 0) +
      matchingVcs.reduce((sum, vc) => sum + Math.max(0, Number(vc.pendingQty) || 0), 0);
    return {
      stageName: stage,
      pendingQc: matchingPrcs.reduce((sum, p) => sum + Math.max(0, Number(p.pendingQcQty) || 0), 0),
      pendingQty,
      stockQty: matchingPrcs.reduce((sum, p) => sum + Math.max(0, Number(p.stageStockQty) || 0), 0),
      prcCount: matchingPrcs.length,
    };
  });

  // Real 12-month Apr–Mar Sales Orders & Invoices aggregation (ZERO fake curve)
  const parsedToday = parseFlexibleDate(todayIso);
  const fallbackStartYear = parsedToday ? (parsedToday.month >= 4 ? parsedToday.year : parsedToday.year - 1) : 2026;
  const fyStartYear = parseFyStartYear(financialYear, fallbackStartYear);

  const soByMonth = new Map<string, number>();
  salesDocs
    .filter((s) => String(s.docType || '').toUpperCase() === 'SALES_ORDER' && String(s.status || '').toUpperCase() !== 'CANCELLED')
    .forEach((so) => {
      const key = toYearMonthKey(so.docDate);
      if (!key) return;
      soByMonth.set(key, (soByMonth.get(key) || 0) + (Number(so.netAmount) || 0));
    });

  const invByMonth = new Map<string, number>();
  financeVouchers
    .filter((v) => {
      const t = String(v.voucherType || '').toUpperCase();
      return (t === 'SALES_INVOICE' || t === 'EXPORT_INVOICE') && String(v.status || '').toUpperCase() !== 'CANCELLED';
    })
    .forEach((v) => {
      const key = toYearMonthKey(v.voucherDate);
      if (!key) return;
      const fx = v.isExport && Number(v.exchangeRate || 1) > 1 ? Number(v.exchangeRate) : 1;
      invByMonth.set(key, (invByMonth.get(key) || 0) + (Number(v.netAmount) || 0) * fx);
    });

  const monthlyTrend: MonthlySalesInvoicePoint[] = FY_MONTHS.map(({ monthNum, label }) => {
    const calYear = monthNum >= 4 ? fyStartYear : fyStartYear + 1;
    const key = `${String(calYear).padStart(4, '0')}-${String(monthNum).padStart(2, '0')}`;
    return {
      monthLabel: label,
      yearMonthKey: key,
      salesOrderValue: soByMonth.get(key) || 0,
      invoiceValue: invByMonth.get(key) || 0,
    };
  });

  return {
    totalPrcs,
    activePrcs,
    onHoldPrcs,
    completedPrcs,
    totalOrderValue,
    orderAvgValue,
    conversionRatePct,
    openSalesOrderCount: openSalesOrders.length,
    openSalesOrderValue,
    openDemandQty,
    pendingQuotationCount,
    pendingEnquiryCount,
    openPoCount,
    inventoryValue,
    mrpShortageCount,
    lowStockCount,
    demandCoveragePct,
    qcDecidedCount,
    qcPassedCount,
    qcFailedCount,
    qcPendingHoldCount,
    qcPassRatePct,
    defectRatePct,
    pendingChallanCount,
    pendingPackingCount,
    delayedDispatchCount,
    delayAndHoldCount: delayedDispatchCount + onHoldPrcs,
    todayDispatchCount,
    oeePct,
    totalPendingOutsource,
    todayShiftPresent,
    todayShiftLogged: todayAttendance.length,
    openBreakdowns,
    monthlyTrend,
    stageWorkloads,
  };
}
