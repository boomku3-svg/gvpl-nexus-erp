import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildSyncErrorSignature,
  computeDashboardMetrics,
  resolveCloudSyncBadge,
  shouldShowPartialSyncBanner,
} from '../src/lib/dashboardMetrics';
import type {
  BomDefinitionRecord,
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  MachineDowntimeRecord,
  PrcRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  ShiftAttendanceRecord,
} from '../src/types/erp';

const TODAY = '2026-08-15';

function makeSo(overrides: Partial<SalesDocRecord>): SalesDocRecord {
  return {
    id: overrides.id || 'so',
    docType: 'SALES_ORDER',
    docNo: overrides.docNo || 'SO/1',
    docDate: overrides.docDate || '2026-08-10',
    revNo: '00',
    customerName: 'Test Customer',
    customerGstin: '',
    currency: 'INR',
    gstType: 'LOCAL',
    refNo: '',
    refDate: '',
    deliveryDate: '',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'FEASIBLE',
    status: 'PENDING',
    itemsJson: '[]',
    subTotal: 0,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 0,
    sgstAmount: 0,
    igstAmount: 0,
    roundOffAmount: 0,
    netAmount: 0,
    termsAndConditions: '',
    approvedBy: '',
    approvedDate: '',
    createdByName: '',
    updatedByName: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeVoucher(overrides: Partial<FinanceVoucherRecord>): FinanceVoucherRecord {
  return {
    id: overrides.id || 'v',
    voucherType: 'SALES_INVOICE',
    voucherNo: 'INV/1',
    voucherDate: '2026-08-10',
    dueDate: '',
    partyName: 'Test',
    partyGstin: '',
    partyType: 'CUSTOMER',
    gstType: 'CGST_SGST',
    refDocNo: '',
    soOrPoNo: '',
    ewayBillNo: '',
    vehicleNo: '',
    transportName: '',
    itemsJson: '[]',
    subTotal: 0,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 0,
    sgstAmount: 0,
    igstAmount: 0,
    tcsAmount: 0,
    tdsAmount: 0,
    roundOffAmount: 0,
    netAmount: 0,
    paidAmount: 0,
    balanceAmount: 0,
    paymentMode: '',
    paymentRef: '',
    status: 'PAID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  } as FinanceVoucherRecord;
}

function makePrc(overrides: Partial<PrcRecord>): PrcRecord {
  return {
    id: overrides.id || 'p',
    prcNo: 'PRC/1',
    prcDate: '2026-08-01',
    targetDate: '2026-08-20',
    customerName: 'SELF',
    soNo: '',
    soDate: '',
    custPoNo: '',
    productName: 'Valve A',
    valveCategory: 'FORGED',
    mfgRoute: 'REGULAR',
    prcType: 'REGULAR',
    batchNo: 'B1',
    heatNo: 'H1',
    qty: 0,
    completedQty: 0,
    rejectedQty: 0,
    currentStage: 'Cutting',
    pendingQcQty: 0,
    stageStockQty: 0,
    status: 'PLANNING',
    revisionNo: 'R0',
    instruction: '',
    remark: '',
    orderValue: 0,
    requiredMaterialsJson: '',
    processRouteJson: '',
    issuedQty: 0,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  } as PrcRecord;
}

function makeDispatch(overrides: Partial<DispatchRecord>): DispatchRecord {
  return {
    id: overrides.id || 'd',
    dispatchNo: 'DC/1',
    dispatchDate: '2026-08-15',
    targetDate: '',
    prcNo: '',
    customerName: 'Test',
    soNo: '',
    invoiceNo: '',
    packingMaterial: 'Box',
    boxCount: 1,
    totalQty: 0,
    netWeightKg: 0,
    grossWeightKg: 0,
    transportName: '',
    vehicleNo: '',
    lrNo: '',
    boxDetailsText: '',
    status: 'READY',
    remark: '',
    recordType: 'DELIVERY_CHALLAN',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeItem(overrides: Partial<ItemRecord>): ItemRecord {
  return {
    id: overrides.id || 'i',
    itemCode: 'ITM-1',
    itemName: 'Valve A',
    category: 'Finish Goods',
    uom: 'NOS',
    stockQty: 0,
    minStockQty: 0,
    price: 100,
    demandQty: 0,
    wipQty: 0,
    netShortage: 0,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  } as ItemRecord;
}

test('real Apr-Mar trend buckets dated SOs and invoices with zero months at 0', () => {
  const salesDocs: SalesDocRecord[] = [
    makeSo({ id: 'so1', docDate: '2026-04-10', status: 'APPROVED', netAmount: 100000 }),
    makeSo({ id: 'so2', docDate: '15-08-2026', status: 'PENDING', netAmount: 250000 }),
    makeSo({ id: 'so3', docDate: '2026-08-20', status: 'CANCELLED', netAmount: 999999 }),
    makeSo({ id: 'so4', docDate: '2027-01-05', status: 'COMPLETED', netAmount: 50000 }),
    makeSo({ id: 'qt1', docType: 'QUOTATION', docDate: '2026-08-01', status: 'PENDING', netAmount: 75000 }),
  ];
  const financeVouchers: FinanceVoucherRecord[] = [
    makeVoucher({ id: 'v1', voucherType: 'SALES_INVOICE', voucherDate: '2026-05-12', status: 'PAID', netAmount: 80000 }),
    makeVoucher({ id: 'v2', voucherType: 'EXPORT_INVOICE', voucherDate: '20-08-2026', status: 'UNPAID', isExport: true, exchangeRate: 84, netAmount: 1000 }),
    makeVoucher({ id: 'v3', voucherType: 'SALES_INVOICE', voucherDate: '2026-08-22', status: 'CANCELLED', netAmount: 500000 }),
  ];

  const snap = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs,
    allSalesDocs: salesDocs,
    outsourceChallans: [],
    financeVouchers,
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });

  assert.equal(snap.monthlyTrend.length, 12);
  const byMonth = new Map(snap.monthlyTrend.map((m) => [m.monthLabel, m]));
  assert.equal(byMonth.get('Apr')!.salesOrderValue, 100000);
  assert.equal(byMonth.get('Apr')!.invoiceValue, 0);
  assert.equal(byMonth.get('May')!.invoiceValue, 80000);
  assert.equal(byMonth.get('Aug')!.salesOrderValue, 250000);
  assert.equal(byMonth.get('Aug')!.invoiceValue, 84000);
  assert.equal(byMonth.get('Jan')!.salesOrderValue, 50000);
  assert.equal(byMonth.get('Jun')!.salesOrderValue, 0);
  assert.equal(byMonth.get('Jun')!.invoiceValue, 0);
  assert.equal(byMonth.get('Mar')!.invoiceValue, 0);
  assert.equal(snap.openSalesOrderCount, 2);
  assert.equal(snap.pendingQuotationCount, 1);
});

test('status filters exclude closed POs and cancelled dispatches, include ON_HOLD PRCs, and deduct packed qty', () => {
  const prcs: PrcRecord[] = [
    makePrc({ id: 'p1', prcNo: 'PRC/1', batchNo: 'B1', status: 'PLANNING', currentStage: 'Cutting', qty: 100 }),
    makePrc({ id: 'p2', prcNo: 'PRC/2', batchNo: 'B2', status: 'IN_PROGRESS', currentStage: 'Assembly', qty: 50, completedQty: 10 }),
    makePrc({ id: 'p3', prcNo: 'PRC/3', batchNo: 'B3', status: 'ON_HOLD', currentStage: 'Testing', qty: 20 }),
    makePrc({ id: 'p4', prcNo: 'PRC/4', batchNo: 'B4', status: 'COMPLETED', currentStage: 'Assembly', qty: 40, completedQty: 40 }),
    makePrc({ id: 'p5', prcNo: 'PRC/5', batchNo: 'B5', status: 'SHORT_CLOSED', currentStage: 'Cutting', qty: 30 }),
  ];
  const purchaseDocs = [
    { id: 'po1', docType: 'PO', status: 'PENDING' },
    { id: 'po2', docType: 'PO', status: 'APPROVED' },
    { id: 'po3', docType: 'PO', status: 'COMPLETED' },
    { id: 'po4', docType: 'PO', status: 'CANCELLED' },
    { id: 'po5', docType: 'PO', status: 'SHORT_CLOSED' },
    { id: 'po6', docType: 'PO', status: 'REJECTED' },
  ] as unknown as PurchaseDocRecord[];
  const dispatches: DispatchRecord[] = [
    makeDispatch({ id: 'd1', recordType: 'PACKING', status: 'PACKED', prcNo: 'PRC/2', totalQty: 25, batchDetailsJson: JSON.stringify([{ batchNo: 'B2', packingQty: 25 }]) }),
    makeDispatch({ id: 'd2', recordType: 'DELIVERY_CHALLAN', status: 'READY', dispatchDate: '2026-08-15' }),
    makeDispatch({ id: 'd3', recordType: 'DELIVERY_CHALLAN', status: 'CANCELLED', dispatchDate: '2026-08-15' }),
    makeDispatch({ id: 'd4', recordType: 'DELIVERY_CHALLAN', status: 'DISPATCHED', dispatchDate: '15-08-2026' }),
    makeDispatch({ id: 'd5', recordType: 'DELIVERY_CHALLAN', status: 'DELAYED', dispatchDate: '2026-08-10' }),
  ];

  const snap = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [],
    prcs,
    purchaseDocs,
    storeTxns: [],
    qcRecords: [],
    dispatches,
    allDispatches: dispatches,
    salesDocs: [],
    allSalesDocs: [],
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });

  assert.equal(snap.activePrcs, 3);
  assert.equal(snap.onHoldPrcs, 1);
  assert.equal(snap.openPoCount, 2);
  assert.equal(snap.pendingChallanCount, 2);
  assert.equal(snap.pendingPackingCount, 1);
  assert.equal(snap.delayedDispatchCount, 1);
  assert.equal(snap.todayDispatchCount, 1);

  const byStage = new Map(snap.stageWorkloads.map((s) => [s.stageName, s]));
  assert.equal(byStage.get('Assembly')!.pendingQty, 25);
  assert.equal(byStage.get('Assembly')!.prcCount, 1);
  assert.equal(byStage.get('Testing')!.pendingQty, 20);
  assert.equal(byStage.get('Cutting')!.pendingQty, 100);
});

test('QC pass rate is null when zero decided and ignores PENDING/HOLD', () => {
  const pendingOnly = [
    { id: 'q1', result: 'PENDING', inspectedQty: 0, rejectedQty: 0 },
    { id: 'q2', result: 'HOLD', inspectedQty: 0, rejectedQty: 0 },
  ] as unknown as QcRecord[];

  const emptySnap = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: pendingOnly,
    dispatches: [],
    allDispatches: [],
    salesDocs: [],
    allSalesDocs: [],
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });
  assert.equal(emptySnap.qcPassRatePct, null);
  assert.equal(emptySnap.qcDecidedCount, 0);
  assert.equal(emptySnap.qcPendingHoldCount, 2);

  const mixed = [
    ...pendingOnly,
    { id: 'q3', result: 'PASS', inspectedQty: 0, rejectedQty: 0 },
    { id: 'q4', result: 'PASS', inspectedQty: 0, rejectedQty: 0 },
    { id: 'q5', result: 'PASS', inspectedQty: 0, rejectedQty: 0 },
    { id: 'q6', result: 'FAIL', inspectedQty: 0, rejectedQty: 0 },
  ] as unknown as QcRecord[];

  const mixedSnap = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: mixed,
    dispatches: [],
    allDispatches: [],
    salesDocs: [],
    allSalesDocs: [],
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });
  assert.equal(mixedSnap.qcDecidedCount, 4);
  assert.equal(mixedSnap.qcPassRatePct, 75);
});

test('shift attendance filters to today only and breakdowns exclude PM_PLAN and RESOLVED', () => {
  const shiftAttendance = [
    { id: 'a1', attendanceDate: '2026-08-15', status: 'PRESENT' },
    { id: 'a2', attendanceDate: '15-08-2026', status: 'OVERTIME' },
    { id: 'a3', attendanceDate: '2026-08-15', status: 'ABSENT' },
    { id: 'a4', attendanceDate: '2026-08-14', status: 'PRESENT' },
  ] as unknown as ShiftAttendanceRecord[];

  const machineDowntime = [
    { id: 'm1', recordType: 'BREAKDOWN', status: 'OPEN' },
    { id: 'm2', recordType: 'BREAKDOWN', status: 'IN_REPAIR' },
    { id: 'm3', recordType: 'BREAKDOWN', status: 'RESOLVED' },
    { id: 'm4', recordType: 'PM_PLAN', status: 'OPEN' },
  ] as unknown as MachineDowntimeRecord[];

  const snap = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs: [],
    allSalesDocs: [],
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance,
    machineDowntime,
    todayIso: TODAY,
  });
  assert.equal(snap.todayShiftPresent, 2);
  assert.equal(snap.todayShiftLogged, 3);
  assert.equal(snap.openBreakdowns, 2);
});

test('demand coverage caps per demanded item and counts live MRP shortages with minStockQty == 0', () => {
  const items: ItemRecord[] = [
    makeItem({ id: 'i1', itemName: 'Valve A', stockQty: 500, price: 100, minStockQty: 0 }),
    makeItem({ id: 'i2', itemName: 'Valve B', stockQty: 20, price: 200, minStockQty: 0 }),
  ];

  const noDemand = computeDashboardMetrics({
    financialYear: '2026-27',
    items,
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs: [],
    allSalesDocs: [],
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });
  assert.equal(noDemand.demandCoveragePct, null);
  assert.equal(noDemand.mrpShortageCount, 0);

  const salesDocs: SalesDocRecord[] = [
    makeSo({
      id: 'so1',
      docNo: 'SO/1',
      docDate: '2026-08-10',
      status: 'PENDING',
      itemsJson: JSON.stringify([
        { itemName: 'Valve A', qty: 100 },
        { itemName: 'Valve B', qty: 100 },
      ]),
    }),
  ];
  const withDemand = computeDashboardMetrics({
    financialYear: '2026-27',
    items,
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs,
    allSalesDocs: salesDocs,
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });
  assert.equal(withDemand.demandCoveragePct, 60);
  assert.equal(withDemand.mrpShortageCount, 1);
});

test('cloud sync badge maps PARTIAL, ERROR, CACHE (offline grace), PENDING, SYNCING, LIVE truthfully', () => {
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 2, pendingSyncCount: 1, fromCacheCount: 1, syncStatus: 'LIVE' }).level, 'PARTIAL');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 34, pendingSyncCount: 0, fromCacheCount: 0, syncStatus: 'ERROR' }).level, 'ERROR');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 0, pendingSyncCount: 0, fromCacheCount: 0, syncStatus: 'LIVE', isDeviceOffline: true, offlineGraceElapsed: true }).level, 'CACHE');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 0, pendingSyncCount: 3, fromCacheCount: 1, syncStatus: 'LIVE' }).level, 'PENDING');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 0, pendingSyncCount: 0, fromCacheCount: 2, syncStatus: 'LIVE', lastServerSyncAt: '10:00' }).level, 'LIVE');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 0, pendingSyncCount: 0, fromCacheCount: 0, syncStatus: 'SYNCING' }).level, 'SYNCING');
  assert.equal(resolveCloudSyncBadge({ syncErrorsCount: 0, pendingSyncCount: 0, fromCacheCount: 0, syncStatus: 'LIVE', lastServerSyncAt: '10:05' }).level, 'LIVE');
});

test('partial sync banner signature hides matching errors and reappears when errors change', () => {
  const sigA = buildSyncErrorSignature({
    qc_records: 'Network unavailable',
    ai_learning_memory: 'Timeout',
  });
  const sigB = buildSyncErrorSignature({
    ai_learning_memory: 'Timeout',
    qc_records: 'Network unavailable',
  });
  assert.equal(sigA, sigB);
  assert.equal(shouldShowPartialSyncBanner(sigA, sigB), false);

  const sigChanged = buildSyncErrorSignature({
    qc_records: 'Permission denied',
    ai_learning_memory: 'Timeout',
  });
  assert.equal(shouldShowPartialSyncBanner(sigChanged, sigA), true);
  assert.equal(shouldShowPartialSyncBanner('', null), false);
});

test('dashboard MRP shortages explode open Sales Order BOM definitions to match MRP screen', () => {
  const parentFg = makeItem({
    id: 'fg_bom',
    itemType: 'FINISH_GOODS',
    itemName: 'Gate Valve 40MM BOM',
    stockQty: 0,
    minStockQty: 0,
    bomSummary: '',
  });
  const childRm = makeItem({
    id: 'rm_bom',
    itemType: 'RAW_MATERIAL',
    itemName: 'WCB Casting 40MM',
    stockQty: 10,
    minStockQty: 0,
    bomSummary: '',
  });
  const bomDefs: BomDefinitionRecord[] = [
    {
      id: 'bom_1',
      parentItemId: 'fg_bom',
      parentItemCode: 'FG-40',
      parentItemName: 'Gate Valve 40MM BOM',
      drawingNo: 'DRG-40',
      drawingRev: 'R0',
      revisionDate: '2026-06-01',
      bomLinesJson: JSON.stringify([{ partName: 'WCB Casting 40MM', qtyPerValve: 2, uom: 'NOS' }]),
      workbenchJson: JSON.stringify({
        bomMaterials: [{ componentName: 'WCB Casting 40MM', requiredQty: 2, uom: 'NOS' }],
      }),
      status: 'ACTIVE',
      memberUids: [],
      createdBy: 'u1',
    } as BomDefinitionRecord,
  ];
  const salesDocs: SalesDocRecord[] = [
    makeSo({
      id: 'so_bom',
      docNo: 'SO/26-27/77',
      docDate: '2026-08-12',
      status: 'APPROVED',
      itemsJson: JSON.stringify([{ itemName: 'Gate Valve 40MM BOM', qty: 10 }]),
    }),
  ];

  const withoutBom = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [parentFg, childRm],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs,
    allSalesDocs: salesDocs,
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    todayIso: TODAY,
  });
  assert.equal(withoutBom.mrpShortageCount, 1);

  const withBom = computeDashboardMetrics({
    financialYear: '2026-27',
    items: [parentFg, childRm],
    prcs: [],
    purchaseDocs: [],
    storeTxns: [],
    qcRecords: [],
    dispatches: [],
    allDispatches: [],
    salesDocs,
    allSalesDocs: salesDocs,
    outsourceChallans: [],
    financeVouchers: [],
    shiftAttendance: [],
    machineDowntime: [],
    bomDefinitions: bomDefs,
    todayIso: TODAY,
  });
  // Both Gate Valve 40MM BOM (demand 10, stock 0) and WCB Casting 40MM (BOM demand 20, stock 10) are short
  assert.equal(withBom.mrpShortageCount, 2);
});
