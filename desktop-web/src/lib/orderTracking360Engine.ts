import type {
  DispatchRecord,
  FinanceVoucherRecord,
  OutsourceChallanRecord,
  PrcRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
  ValveSerialRecord,
} from '../types/erp';
import { effectiveDispatchType, parseSalesLines, type SalesLineItem } from './salesHelpers';
import { makeSoLineKey, parseSerialListText } from './valveSerialCounterEngine';
import { evaluateOrderArchiveStatus, type OrderArchiveEvaluation } from './phase2PerfCache';

export interface OrderStageBreakdown {
  rmPct: number;        // 0..100 raw (weighted 15%)
  shopPct: number;      // 0..100 raw (weighted 45%)
  qcPct: number;        // 0..100 raw (weighted 20%)
  dispatchPct: number;  // 0..100 raw (weighted 20%)
  weightedPct: number;  // 0..100 overall weighted %
}

export interface OrderLineTracking360 {
  lineIndex: number;
  soLineKey: string;
  line: SalesLineItem;
  orderQty: number;
  rmIssuedQty: number;
  inProductionQty: number;
  completedPrcQty: number;
  atVendorQty: number;
  activeVendorName: string;
  qcPassedQty: number;
  packedQty: number;
  dispatchedQty: number;
  serials: string[];
  breakdown: OrderStageBreakdown;
  bottleneckLabel: string;
  bottleneckTone: 'danger' | 'warn' | 'info' | 'success';
}

export interface OrderProfitabilitySummary {
  soValue: number;
  invoicedValue: number;
  rmCost: number;
  outsourceCost: number;
  shopLaborCost: number;
  totalEstimatedCost: number;
  grossMargin: number;
  marginPct: number;
}

export interface SalesOrder360Dossier {
  order: SalesDocRecord;
  lines: OrderLineTracking360[];
  totalOrderQty: number;
  totalRmIssuedQty: number;
  totalWipQty: number;
  totalAtVendorQty: number;
  totalQcPassedQty: number;
  totalPackedQty: number;
  totalDispatchedQty: number;
  breakdown: OrderStageBreakdown;
  bottleneckLabel: string;
  bottleneckTone: 'danger' | 'warn' | 'info' | 'success';
  isFullyCompleted: boolean;
  archiveStatus: OrderArchiveEvaluation;
  linkedRmIssues: StoreTxnRecord[];
  linkedPrcs: PrcRecord[];
  linkedChallans: OutsourceChallanRecord[];
  linkedQcs: QcRecord[];
  linkedSerials: ValveSerialRecord[];
  linkedPacking: DispatchRecord[];
  linkedDispatches: DispatchRecord[];
  linkedInvoices: FinanceVoucherRecord[];
  heatNumbers: string[];
  vendorNames: string[];
  profitability: OrderProfitabilitySummary;
}

export const STAGE_WEIGHTS = {
  rm: 0.15,
  shop: 0.45,
  qc: 0.2,
  dispatch: 0.2,
} as const;

const norm = (s?: string | null) => String(s || '').trim().toUpperCase();
const clampPct = (ratio: number) => Math.max(0, Math.min(100, Math.round(ratio * 100)));

export function computeWeightedCompletion(
  rmRatio: number,
  shopRatio: number,
  qcRatio: number,
  dispatchRatio: number
): OrderStageBreakdown {
  const safeRm = Math.max(0, Math.min(1, Number.isFinite(rmRatio) ? rmRatio : 0));
  const safeShop = Math.max(0, Math.min(1, Number.isFinite(shopRatio) ? shopRatio : 0));
  const safeQc = Math.max(0, Math.min(1, Number.isFinite(qcRatio) ? qcRatio : 0));
  const safeDisp = Math.max(0, Math.min(1, Number.isFinite(dispatchRatio) ? dispatchRatio : 0));
  const weighted =
    safeRm * STAGE_WEIGHTS.rm +
    safeShop * STAGE_WEIGHTS.shop +
    safeQc * STAGE_WEIGHTS.qc +
    safeDisp * STAGE_WEIGHTS.dispatch;
  return {
    rmPct: clampPct(safeRm),
    shopPct: clampPct(safeShop),
    qcPct: clampPct(safeQc),
    dispatchPct: clampPct(safeDisp),
    weightedPct: clampPct(weighted),
  };
}

function resolveBottleneck(params: {
  orderQty: number;
  rmIssuedQty: number;
  atVendorQty: number;
  activeVendorName: string;
  overdueVendorCount: number;
  completedPrcQty: number;
  inProductionQty: number;
  qcPassedQty: number;
  packedQty: number;
  dispatchedQty: number;
  soStatus: string;
}): { label: string; tone: 'danger' | 'warn' | 'info' | 'success' } {
  const {
    orderQty,
    rmIssuedQty,
    atVendorQty,
    activeVendorName,
    overdueVendorCount,
    completedPrcQty,
    inProductionQty,
    qcPassedQty,
    packedQty,
    dispatchedQty,
    soStatus,
  } = params;
  if (norm(soStatus) === 'COMPLETED' || (orderQty > 0 && dispatchedQty >= orderQty)) {
    return { label: 'Completed', tone: 'success' };
  }
  if (norm(soStatus) === 'CANCELLED' || norm(soStatus) === 'SHORT_CLOSED') {
    return { label: norm(soStatus) === 'CANCELLED' ? 'Cancelled' : 'Short Closed', tone: 'warn' };
  }
  if (orderQty <= 0) {
    return { label: 'No Line Qty', tone: 'warn' };
  }
  if (packedQty >= orderQty || (qcPassedQty >= orderQty && dispatchedQty < orderQty)) {
    return { label: 'Ready for Dispatch', tone: 'info' };
  }
  if (atVendorQty > 0) {
    const suffix = overdueVendorCount > 0 ? ' (Overdue)' : '';
    const vName = activeVendorName || 'Vendor';
    return { label: `At Vendor: ${vName}${suffix}`, tone: overdueVendorCount > 0 ? 'danger' : 'warn' };
  }
  if (completedPrcQty >= orderQty && qcPassedQty < orderQty) {
    return { label: 'Awaiting Hydro QC', tone: 'info' };
  }
  if (rmIssuedQty < orderQty && inProductionQty <= 0 && completedPrcQty <= 0) {
    const short = Math.max(0, Math.round((orderQty - rmIssuedQty) * 100) / 100);
    return { label: `RM Shortage: ${short}`, tone: 'danger' };
  }
  if (inProductionQty > 0) {
    return { label: `In Production (${Math.round(inProductionQty)} WIP)`, tone: 'info' };
  }
  if (qcPassedQty < orderQty && completedPrcQty > 0) {
    return { label: 'Awaiting Hydro QC', tone: 'info' };
  }
  return { label: 'Pending Planning', tone: 'warn' };
}

function isChallanOverdue(ch: OutsourceChallanRecord, todayIso: string): boolean {
  if (ch.status !== 'PENDING' || ch.pendingQty <= 0) return false;
  const due = String(ch.expectedReturnDate || ch.deliveryDate || '').trim().slice(0, 10);
  if (!due || !/^\d{4}-\d{2}-\d{2}$/.test(due)) return false;
  return due < todayIso;
}

export function buildSalesOrder360Dossier(params: {
  order: SalesDocRecord;
  storeTxns: StoreTxnRecord[];
  prcs: PrcRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  valveSerials: ValveSerialRecord[];
  dispatches: DispatchRecord[];
  financeVouchers: FinanceVoucherRecord[];
  todayIso?: string;
}): SalesOrder360Dossier {
  const {
    order,
    storeTxns,
    prcs,
    outsourceChallans,
    qcRecords,
    valveSerials,
    dispatches,
    financeVouchers,
  } = params;
  const todayIso = params.todayIso || new Date().toISOString().slice(0, 10);
  const soKey = norm(order.docNo);
  const parsedLines = parseSalesLines(order.itemsJson);

  const linkedPrcs = prcs.filter((p) => soKey && norm(p.soNo) === soKey);
  const linkedPrcNos = new Set(linkedPrcs.map((p) => norm(p.prcNo)).filter(Boolean));

  const linkedRmIssues = storeTxns.filter(
    (t) =>
      t.txnType === 'RM_ISSUE' &&
      ((soKey && norm(t.soNo) === soKey) || (t.prcNo && linkedPrcNos.has(norm(t.prcNo))))
  );

  const linkedChallans = outsourceChallans.filter(
    (c) => (soKey && norm(c.soNo) === soKey) || (c.prcNo && linkedPrcNos.has(norm(c.prcNo)))
  );

  const linkedQcs = qcRecords.filter(
    (q) =>
      (soKey && norm(q.refDocNo) === soKey) ||
      (q.prcNo && linkedPrcNos.has(norm(q.prcNo)))
  );

  const linkedSerials = valveSerials.filter(
    (s) =>
      (soKey && norm(s.soNo) === soKey) ||
      (s.prcNo && linkedPrcNos.has(norm(s.prcNo)))
  );

  const linkedDispAll = dispatches.filter(
    (d) =>
      (soKey && norm(d.soNo) === soKey) ||
      (d.prcNo && linkedPrcNos.has(norm(d.prcNo)))
  );
  const linkedPacking = linkedDispAll.filter((d) => effectiveDispatchType(d) === 'PACKING');
  const linkedDispatches = linkedDispAll.filter(
    (d) => effectiveDispatchType(d) === 'DELIVERY_CHALLAN' && d.status !== 'CANCELLED'
  );

  const linkedInvoices = financeVouchers.filter(
    (v) =>
      (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
      v.status !== 'CANCELLED' &&
      ((soKey && norm(v.soOrPoNo) === soKey) ||
        (soKey && norm(v.refDocNo) === soKey) ||
        linkedDispatches.some((d) => d.dispatchNo && norm(v.refDocNo) === norm(d.dispatchNo)) ||
        linkedDispatches.some((d) => d.invoiceNo && norm(v.voucherNo) === norm(d.invoiceNo)))
  );

  const lines: OrderLineTracking360[] = parsedLines.map((line, idx) => {
    const soLineKey = makeSoLineKey(order.docNo, idx);
    const itemKey = norm(line.itemName);
    const orderQty = Math.max(0, Number(line.qty) || 0);

    const linePrcs = linkedPrcs.filter(
      (p) => (p.soLineKey && norm(p.soLineKey) === norm(soLineKey)) || (!p.soLineKey && norm(p.productName) === itemKey)
    );
    const linePrcNos = new Set(linePrcs.map((p) => norm(p.prcNo)).filter(Boolean));

    const lineRmIssuedQty = linkedRmIssues
      .filter(
        (t) =>
          (t.soLineKey && norm(t.soLineKey) === norm(soLineKey)) ||
          (t.prcNo && linePrcNos.has(norm(t.prcNo))) ||
          (!t.soLineKey && norm(t.itemName).includes(itemKey))
      )
      .reduce((acc, t) => acc + Math.max(0, Number(t.qty) || 0), 0);

    const completedPrcQty = linePrcs.reduce((acc, p) => {
      if (p.status === 'COMPLETED') return acc + Math.max(Number(p.completedQty) || 0, Number(p.qty) || 0);
      return acc + Math.max(0, Number(p.completedQty) || 0);
    }, 0);
    const inProductionQty = linePrcs
      .filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED')
      .reduce((acc, p) => acc + Math.max(0, (Number(p.qty) || 0) - (Number(p.completedQty) || 0) - (Number(p.rejectedQty) || 0)), 0);

    const linePendingChallans = linkedChallans.filter(
      (c) =>
        c.status === 'PENDING' &&
        c.pendingQty > 0 &&
        ((c.soLineKey && norm(c.soLineKey) === norm(soLineKey)) ||
          (c.prcNo && linePrcNos.has(norm(c.prcNo))) ||
          norm(c.productName) === itemKey)
    );
    const atVendorQty = linePendingChallans.reduce((acc, c) => acc + Math.max(0, Number(c.pendingQty) || 0), 0);
    const overdueVendorCount = linePendingChallans.filter((c) => isChallanOverdue(c, todayIso)).length;
    const activeVendorName = linePendingChallans[0]?.vendorName || '';

    const lineSerials = linkedSerials.filter(
      (s) =>
        (s.soLineKey && norm(s.soLineKey) === norm(soLineKey)) ||
        (!s.soLineKey && norm(s.productName) === itemKey)
    );

    const qcPassedFromRecords = linkedQcs
      .filter((q) => q.result === 'PASS' && ((q.prcNo && linePrcNos.has(norm(q.prcNo))) || norm(q.productName) === itemKey))
      .reduce((acc, q) => acc + Math.max(0, Number(q.acceptedQty) || 0), 0);
    const qcPassedFromSerials = lineSerials.filter((s) => s.hydroResult === 'PASS' || s.finalResult === 'PASS').length;
    const qcPassedQty = Math.max(qcPassedFromRecords, qcPassedFromSerials);

    const packedQty = linkedPacking
      .filter((d) => norm(d.productName) === itemKey || (d.prcNo && linePrcNos.has(norm(d.prcNo))) || d.itemsJson?.toUpperCase().includes(itemKey))
      .reduce((acc, d) => acc + Math.max(0, Number(d.totalQty) || 0), 0);

    const dispatchedQty = linkedDispatches
      .filter((d) => norm(d.productName) === itemKey || (d.prcNo && linePrcNos.has(norm(d.prcNo))) || d.itemsJson?.toUpperCase().includes(itemKey))
      .reduce((acc, d) => acc + Math.max(0, Number(d.totalQty) || 0), 0);

    const isLineComplete =
      norm(order.status) === 'COMPLETED' || (orderQty > 0 && dispatchedQty >= orderQty);
    const shopRatio = orderQty > 0 ? Math.min(1, (completedPrcQty + inProductionQty * 0.45) / orderQty) : 0;
    const rmRatio = orderQty > 0 ? Math.min(1, Math.max(lineRmIssuedQty, completedPrcQty + inProductionQty) / orderQty) : 0;
    const qcRatio = orderQty > 0 ? Math.min(1, qcPassedQty / orderQty) : 0;
    const dispRatio = orderQty > 0 ? Math.min(1, Math.max(dispatchedQty, packedQty * 0.5) / orderQty) : 0;
    const breakdown = isLineComplete
      ? computeWeightedCompletion(1, 1, 1, 1)
      : computeWeightedCompletion(rmRatio, shopRatio, qcRatio, dispRatio);

    const bottleneck = resolveBottleneck({
      orderQty,
      rmIssuedQty: Math.max(lineRmIssuedQty, completedPrcQty + inProductionQty),
      atVendorQty,
      activeVendorName,
      overdueVendorCount,
      completedPrcQty,
      inProductionQty,
      qcPassedQty,
      packedQty,
      dispatchedQty,
      soStatus: order.status,
    });

    const serialsList = parseSerialListText([
      ...lineSerials.map((s) => s.serialNo),
      ...linePrcs.map((p) => p.allocatedSerials || ''),
    ].join(','));

    return {
      lineIndex: idx,
      soLineKey,
      line,
      orderQty,
      rmIssuedQty: lineRmIssuedQty,
      inProductionQty,
      completedPrcQty,
      atVendorQty,
      activeVendorName,
      qcPassedQty,
      packedQty,
      dispatchedQty,
      serials: serialsList,
      breakdown,
      bottleneckLabel: bottleneck.label,
      bottleneckTone: bottleneck.tone,
    };
  });

  const totalOrderQty = lines.reduce((a, l) => a + l.orderQty, 0);
  const totalRmIssuedQty = linkedRmIssues.reduce((a, t) => a + Math.max(0, Number(t.qty) || 0), 0);
  const totalCompletedPrcQty = linkedPrcs.reduce((a, p) => {
    if (p.status === 'COMPLETED') return a + Math.max(Number(p.completedQty) || 0, Number(p.qty) || 0);
    return a + Math.max(0, Number(p.completedQty) || 0);
  }, 0);
  const totalWipQty = linkedPrcs
    .filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED')
    .reduce((a, p) => a + Math.max(0, (Number(p.qty) || 0) - (Number(p.completedQty) || 0) - (Number(p.rejectedQty) || 0)), 0);
  const pendingChallans = linkedChallans.filter((c) => c.status === 'PENDING' && c.pendingQty > 0);
  const totalAtVendorQty = pendingChallans.reduce((a, c) => a + Math.max(0, Number(c.pendingQty) || 0), 0);
  const overdueVendorCount = pendingChallans.filter((c) => isChallanOverdue(c, todayIso)).length;

  const qcPassTotalRecords = linkedQcs.filter((q) => q.result === 'PASS').reduce((a, q) => a + Math.max(0, Number(q.acceptedQty) || 0), 0);
  const qcPassTotalSerials = linkedSerials.filter((s) => s.hydroResult === 'PASS' || s.finalResult === 'PASS').length;
  const totalQcPassedQty = Math.max(qcPassTotalRecords, qcPassTotalSerials);
  const totalPackedQty = linkedPacking.reduce((a, d) => a + Math.max(0, Number(d.totalQty) || 0), 0);
  const totalDispatchedQty = linkedDispatches.reduce((a, d) => a + Math.max(0, Number(d.totalQty) || 0), 0);

  const effectiveOrderQty = totalOrderQty > 0 ? totalOrderQty : 0;
  const isOrderComplete =
    norm(order.status) === 'COMPLETED' || (effectiveOrderQty > 0 && totalDispatchedQty >= effectiveOrderQty);
  const weightedLineRm =
    effectiveOrderQty > 0
      ? lines.reduce((a, l) => a + (l.breakdown.rmPct / 100) * l.orderQty, 0) / effectiveOrderQty
      : 0;
  const weightedLineShop =
    effectiveOrderQty > 0
      ? lines.reduce((a, l) => a + (l.breakdown.shopPct / 100) * l.orderQty, 0) / effectiveOrderQty
      : 0;
  const weightedLineQc =
    effectiveOrderQty > 0
      ? lines.reduce((a, l) => a + (l.breakdown.qcPct / 100) * l.orderQty, 0) / effectiveOrderQty
      : 0;
  const weightedLineDisp =
    effectiveOrderQty > 0
      ? lines.reduce((a, l) => a + (l.breakdown.dispatchPct / 100) * l.orderQty, 0) / effectiveOrderQty
      : 0;
  const breakdown = isOrderComplete
    ? computeWeightedCompletion(1, 1, 1, 1)
    : computeWeightedCompletion(weightedLineRm, weightedLineShop, weightedLineQc, weightedLineDisp);

  const overallBottleneck = resolveBottleneck({
    orderQty: effectiveOrderQty,
    rmIssuedQty: Math.max(totalRmIssuedQty, totalCompletedPrcQty + totalWipQty),
    atVendorQty: totalAtVendorQty,
    activeVendorName: pendingChallans[0]?.vendorName || '',
    overdueVendorCount,
    completedPrcQty: totalCompletedPrcQty,
    inProductionQty: totalWipQty,
    qcPassedQty: totalQcPassedQty,
    packedQty: totalPackedQty,
    dispatchedQty: totalDispatchedQty,
    soStatus: order.status,
  });

  // Profitability & Costing breakdown
  const soValue = Math.max(0, Number(order.netAmount) || Number(order.subTotal) || 0);
  const invoicedValue = linkedInvoices.reduce((a, v) => a + Math.max(0, Number(v.netAmount) || 0), 0);
  const rmCost = linkedRmIssues.reduce((a, t) => a + Math.max(0, (Number(t.qty) || 0) * (Number(t.price) || 0)), 0);
  const outsourceCost = linkedChallans.reduce((a, c) => {
    const qtyForCost = c.okQty > 0 ? c.okQty : c.challanQty;
    const jobCost = Math.max(0, qtyForCost * (Number(c.rate) || Number(c.approxRate) || 0));
    const carried = Math.max(0, Number(c.carriedMaterialValue) || 0);
    return a + (c.transferType === 'V2V_TRANSFER' ? Math.max(jobCost, carried - (Number(c.materialValue) || 0)) : jobCost);
  }, 0);
  const shopLaborCost = linkedPrcs.reduce((a, p) => {
    // Estimate in-house processing overhead only when no outsource cost covers it
    const qtyDone = Math.max(0, Number(p.completedQty) || 0);
    return a + (p.mfgRoute === 'IN_HOUSE' || !linkedChallans.some((c) => norm(c.prcNo) === norm(p.prcNo)) ? qtyDone * 0 : 0);
  }, 0);
  const totalEstimatedCost = Math.round((rmCost + outsourceCost + shopLaborCost) * 100) / 100;
  const grossMargin = Math.round((soValue - totalEstimatedCost) * 100) / 100;
  const marginPct = soValue > 0 ? Math.round((grossMargin / soValue) * 1000) / 10 : 0;

  const heatSet = new Set<string>();
  linkedRmIssues.forEach((t) => { if (t.heatBatchNo?.trim()) heatSet.add(t.heatBatchNo.trim().toUpperCase()); });
  linkedPrcs.forEach((p) => { if (p.heatNo?.trim()) heatSet.add(p.heatNo.trim().toUpperCase()); });
  linkedQcs.forEach((q) => { if (q.heatNo?.trim()) heatSet.add(q.heatNo.trim().toUpperCase()); });
  linkedSerials.forEach((s) => {
    if (s.bodyHeatNo?.trim()) heatSet.add(s.bodyHeatNo.trim().toUpperCase());
    if (s.bonnetHeatNo?.trim()) heatSet.add(s.bonnetHeatNo.trim().toUpperCase());
    if (s.trimHeatNo?.trim()) heatSet.add(s.trimHeatNo.trim().toUpperCase());
  });

  const vendorSet = new Set<string>();
  linkedChallans.forEach((c) => {
    if (c.vendorName?.trim()) vendorSet.add(c.vendorName.trim());
    if (c.fromVendorName?.trim()) vendorSet.add(c.fromVendorName.trim());
  });

  const isFullyCompleted =
    order.status === 'COMPLETED' ||
    (effectiveOrderQty > 0 && totalDispatchedQty >= effectiveOrderQty);
  const archiveStatus = evaluateOrderArchiveStatus({
    isFullyCompleted,
    dispatchDates: linkedDispatches.map((d) => d.dispatchDate),
  });

  return {
    order,
    lines,
    totalOrderQty,
    totalRmIssuedQty,
    totalWipQty,
    totalAtVendorQty,
    totalQcPassedQty,
    totalPackedQty,
    totalDispatchedQty,
    breakdown,
    bottleneckLabel: overallBottleneck.label,
    bottleneckTone: overallBottleneck.tone,
    isFullyCompleted,
    archiveStatus,
    linkedRmIssues,
    linkedPrcs,
    linkedChallans,
    linkedQcs,
    linkedSerials,
    linkedPacking,
    linkedDispatches,
    linkedInvoices,
    heatNumbers: Array.from(heatSet).sort(),
    vendorNames: Array.from(vendorSet).sort(),
    profitability: {
      soValue,
      invoicedValue,
      rmCost: Math.round(rmCost * 100) / 100,
      outsourceCost: Math.round(outsourceCost * 100) / 100,
      shopLaborCost: Math.round(shopLaborCost * 100) / 100,
      totalEstimatedCost,
      grossMargin,
      marginPct,
    },
  };
}

export function buildAllSalesOrderDossiers(params: {
  salesDocs: SalesDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcs: PrcRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  valveSerials: ValveSerialRecord[];
  dispatches: DispatchRecord[];
  financeVouchers: FinanceVoucherRecord[];
  onlyCompleted?: boolean;
  todayIso?: string;
}): SalesOrder360Dossier[] {
  const orders = params.salesDocs.filter((d) => d.docType === 'SALES_ORDER');
  const built = orders.map((order) =>
    buildSalesOrder360Dossier({
      order,
      storeTxns: params.storeTxns,
      prcs: params.prcs,
      outsourceChallans: params.outsourceChallans,
      qcRecords: params.qcRecords,
      valveSerials: params.valveSerials,
      dispatches: params.dispatches,
      financeVouchers: params.financeVouchers,
      todayIso: params.todayIso,
    })
  );
  return params.onlyCompleted ? built.filter((d) => d.isFullyCompleted) : built;
}

export interface OrderShortageAlert {
  soNo: string;
  customerName: string;
  itemName: string;
  openOrderQty: number;
  availableFgQty: number;
  inProductionWipQty: number;
  shortageQty: number;
}

export function computeSalesOrderShortages(params: {
  salesDocs: SalesDocRecord[];
  prcs: PrcRecord[];
  dispatches: DispatchRecord[];
  fgStockByItem: Map<string, number>;
}): OrderShortageAlert[] {
  const openOrders = params.salesDocs.filter(
    (d) =>
      d.docType === 'SALES_ORDER' &&
      d.status !== 'COMPLETED' &&
      d.status !== 'CANCELLED' &&
      d.status !== 'SHORT_CLOSED' &&
      d.status !== 'REGRETTED'
  );
  const out: OrderShortageAlert[] = [];
  for (const order of openOrders) {
    const soKey = norm(order.docNo);
    const lines = parseSalesLines(order.itemsJson);
    const orderPrcs = params.prcs.filter((p) => soKey && norm(p.soNo) === soKey);
    const orderDisps = params.dispatches.filter(
      (d) => soKey && norm(d.soNo) === soKey && effectiveDispatchType(d) === 'DELIVERY_CHALLAN' && d.status !== 'CANCELLED'
    );
    for (const line of lines) {
      const itemKey = norm(line.itemName);
      if (!itemKey) continue;
      const dispatchedQty = orderDisps
        .filter((d) => norm(d.productName) === itemKey || d.itemsJson?.toUpperCase().includes(itemKey))
        .reduce((a, d) => a + Math.max(0, Number(d.totalQty) || 0), 0);
      const openOrderQty = Math.max(0, (Number(line.qty) || 0) - dispatchedQty);
      if (openOrderQty <= 0) continue;
      const wipQty = orderPrcs
        .filter((p) => p.status !== 'SHORT_CLOSED' && norm(p.productName) === itemKey)
        .reduce((a, p) => a + Math.max(0, (Number(p.qty) || 0) - (Number(p.rejectedQty) || 0)), 0);
      const fgQty = Math.max(0, params.fgStockByItem.get(itemKey) || 0);
      const shortageQty = Math.round((openOrderQty - fgQty - wipQty) * 100) / 100;
      if (shortageQty > 0) {
        out.push({
          soNo: order.docNo,
          customerName: order.customerName,
          itemName: line.itemName,
          openOrderQty,
          availableFgQty: fgQty,
          inProductionWipQty: wipQty,
          shortageQty,
        });
      }
    }
  }
  return out;
}
