import assert from 'node:assert/strict';
import test from 'node:test';
import { REPORT_PERMISSION_MODULES } from '../src/data/userMasterCatalog';
import {
  buildPrcJobCostingReportResult,
  DEFAULT_REPORT_FILTERS,
  generateReport,
  reportUsesFilters,
  type ReportDataset,
} from '../src/lib/reportEngine';
import { computePrcJobCosting } from '../src/lib/enterpriseEngines';
import { serializeBoxDetailsWithLogistics } from '../src/lib/packingDispatchEngine';
import { serializeSalesLines, type SalesLineItem } from '../src/lib/salesHelpers';
import type {
  BomDefinitionRecord,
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
} from '../src/types/erp';

function makeItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'itm-1',
    itemType: 'FINISH_GOODS',
    itemCode: 'FG-GV-50',
    itemName: 'Gate Valve 50MM',
    category: 'Gate Valve',
    groupName: '',
    materialGrade: 'WCB',
    uom: 'NOS',
    hsnCode: '84818030',
    gstPercent: 18,
    price: 2000,
    weightKg: 10,
    minStockQty: 5,
    stockQty: 20,
    wipQty: 0,
    demandQty: 0,
    poQty: 0,
    pendingQcQty: 0,
    mfgStatus: 'IN_HOUSE',
    makeBrand: 'GVPL',
    packingType: 'BOX',
    bomSummary: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeParty(overrides: Partial<PartyRecord> = {}): PartyRecord {
  return {
    id: 'p-1',
    partyType: 'SUPPLIER',
    partyCode: 'SUP-01',
    companyName: 'Shree Castings',
    salesExecutive: '',
    contactPerson: 'Patel',
    designation: 'Manager',
    mobile: '9999999999',
    whatsapp: '9999999999',
    email: 'sup@example.com',
    gstin: '24AAAAA0000A1Z5',
    pan: 'AAAAA0000A',
    creditDays: 30,
    registrationType: 'REGULAR',
    currency: 'INR',
    distanceKm: 25,
    country: 'India',
    state: 'Gujarat',
    city: 'Rajkot',
    pincode: '360024',
    address: 'Shapar',
    extraContacts: '',
    gstDetails: '',
    vendorProcesses: '',
    active: true,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makePurchase(overrides: Partial<PurchaseDocRecord> = {}): PurchaseDocRecord {
  return {
    id: 'po-1',
    docType: 'PO',
    docNo: 'PO/26-27/001',
    docDate: '2026-05-10',
    deliveryDate: '2026-05-20',
    partyName: 'Shree Castings',
    gstin: '',
    refNo: '',
    itemName: 'WCB Casting 50MM',
    uom: 'NOS',
    orderQty: 100,
    receiveQty: 100,
    pendingQty: 0,
    rate: 400,
    discount: 0,
    cgstPercent: 9,
    sgstPercent: 9,
    igstPercent: 0,
    tcsAmount: 0,
    tdsAmount: 0,
    roundOff: 0,
    subTotal: 40000,
    netAmount: 47200,
    leadTimeDays: 10,
    moq: 1,
    status: 'COMPLETED',
    lineItemsText: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeStore(overrides: Partial<StoreTxnRecord> = {}): StoreTxnRecord {
  return {
    id: 'st-1',
    txnType: 'GRN',
    docNo: 'GRN/26-27/001',
    txnDate: '2026-05-18',
    partyName: 'Shree Castings',
    poNo: 'PO/26-27/001',
    prcNo: '',
    challanInvNo: 'INV-1',
    itemName: 'WCB Casting 50MM',
    itemCategory: 'RAW_MATERIAL',
    uom: 'NOS',
    location: 'Main Store',
    rack: 'A1',
    heatBatchNo: 'HT-01',
    qty: 50,
    acceptedQty: 45,
    rejectedQty: 5,
    stockBefore: 0,
    price: 400,
    returnable: false,
    finalStore: false,
    issuedTo: '',
    status: 'COMPLETED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makePrc(overrides: Partial<PrcRecord> = {}): PrcRecord {
  return {
    id: 'prc-1',
    prcNo: 'PRC/26-27/001',
    prcDate: '2026-05-22',
    targetDate: '2026-06-10',
    customerName: 'Apex Industrial',
    soNo: 'SO/26-27/001',
    custPoNo: 'CPO-1',
    productName: 'Gate Valve 50MM',
    valveCategory: 'Gate Valve',
    mfgRoute: 'REGULAR',
    batchNo: 'B-01',
    heatNo: 'H-01',
    qty: 10,
    completedQty: 8,
    rejectedQty: 0,
    currentStage: 'Finish Machining',
    pendingQcQty: 0,
    stageStockQty: 2,
    status: 'IN_PROGRESS',
    revisionNo: '00',
    instruction: '',
    orderValue: 20000,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeProcessLog(overrides: Partial<ProcessLogRecord> = {}): ProcessLogRecord {
  return {
    id: 'pl-1',
    prcId: 'prc-1',
    prcNo: 'PRC/26-27/001',
    productName: 'Gate Valve 50MM',
    batchNo: 'B-01',
    stageName: 'Finish Machining',
    processFrom: 'Ruff Machining',
    nextStage: 'Drilling',
    actionType: 'PRODUCTION',
    logDate: '2026-05-25',
    acceptedQty: 8,
    rejectedQty: 0,
    pendingQty: 2,
    operatorName: 'Ramesh',
    machineName: 'CNC-01',
    shiftName: 'DAY',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeSalesLine(overrides: Partial<SalesLineItem> = {}): SalesLineItem {
  return {
    itemId: 'itm-1',
    itemCode: 'FG-GV-50',
    itemName: 'Gate Valve 50MM',
    partDrgNo: 'DRG-50',
    materialGrade: 'WCB',
    hsnCode: '84818030',
    uom: 'NOS',
    fgWeightKg: 10,
    annualVol: 100,
    moqQty: 1,
    qty: 10,
    price: 2000,
    toolCost: 0,
    discPercent: 0,
    gstPercent: 18,
    revisionNo: '00',
    drawingReceipt: 'YES',
    deliveryDate: '2026-06-15',
    remark: '',
    ...overrides,
  };
}

function makeSalesDoc(overrides: Partial<SalesDocRecord> = {}): SalesDocRecord {
  return {
    id: 'sd-1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/001',
    docDate: '2026-05-20',
    revNo: '00',
    customerName: 'Apex Industrial',
    customerGstin: '24AABCA0000A1Z5',
    currency: 'INR',
    gstType: 'LOCAL',
    refNo: 'CPO-1',
    refDate: '2026-05-19',
    deliveryDate: '2026-06-15',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'FEASIBLE',
    status: 'APPROVED',
    itemsJson: serializeSalesLines([makeSalesLine()]),
    subTotal: 20000,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 1800,
    sgstAmount: 1800,
    igstAmount: 0,
    roundOffAmount: 0,
    netAmount: 23600,
    termsAndConditions: '',
    approvedBy: 'Admin',
    approvedDate: '2026-05-20',
    createdByName: 'Admin',
    updatedByName: 'Admin',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeBaseDataset(overrides: Partial<ReportDataset> = {}): ReportDataset {
  return {
    companyInfo: null,
    items: [],
    parties: [],
    purchaseDocs: [],
    storeTxns: [],
    prcs: [],
    processLogs: [],
    outsourceChallans: [],
    qcRecords: [],
    dispatches: [],
    salesDocs: [],
    machineDowntimes: [],
    configMasters: [],
    financeVouchers: [],
    selectedFy: '26-27',
    ...overrides,
  };
}

test('report catalog has 8 modules and 30 unique report keys including new reports', () => {
  assert.equal(REPORT_PERMISSION_MODULES.length, 8);
  const keys = REPORT_PERMISSION_MODULES.flatMap((m) => m.reports.map((r) => r.key));
  assert.equal(keys.length, 30);
  assert.equal(new Set(keys).size, 30);
  assert.ok(keys.includes('rpt:sales:quotation_pipeline'));
  assert.ok(keys.includes('rpt:sales:dispatch_pod_register'));
  assert.ok(keys.includes('rpt:accounts:gst_aging_register'));
  assert.ok(keys.includes('rpt:npd:feasibility_pipeline'));

  assert.equal(reportUsesFilters('rpt:accounts:gst_aging_register').status, true);
  assert.equal(reportUsesFilters('rpt:store:bill_of_material').scopeByFy, false);
});

test('FY scoping defaults to Active FY, toggles to All FY, and always excludes CANCELLED docs', () => {
  const ds = makeBaseDataset({
    purchaseDocs: [
      makePurchase({ id: 'po-26', docNo: 'PO/26-27/001', docDate: '2026-05-10', status: 'APPROVED' }),
      makePurchase({ id: 'po-25', docNo: 'PO/25-26/099', docDate: '2026-02-10', status: 'COMPLETED' }),
      makePurchase({ id: 'po-can', docNo: 'PO/26-27/002', docDate: '2026-05-12', status: 'CANCELLED' as PurchaseDocRecord['status'] }),
    ],
  });

  const activeFyRes = generateReport('rpt:purchase:purchase_order_monitoring', ds, {
    ...DEFAULT_REPORT_FILTERS,
    scopeByFy: true,
  });
  assert.equal(activeFyRes.rows.length, 1);
  assert.equal(activeFyRes.rows[0].cells.docNo, 'PO/26-27/001');

  const allFyRes = generateReport('rpt:purchase:purchase_order_monitoring', ds, {
    ...DEFAULT_REPORT_FILTERS,
    scopeByFy: false,
  });
  assert.equal(allFyRes.rows.length, 2);
  assert.ok(allFyRes.rows.every((r) => r.cells.docNo !== 'PO/26-27/002'));
});

test('incoming rejection report avoids double-counting linked IQC rejection against GRN rejection', () => {
  const grn = makeStore({
    id: 'grn-1',
    txnType: 'GRN',
    docNo: 'GRN/26-27/010',
    txnDate: '2026-05-18',
    itemName: 'WCB Casting 50MM',
    qty: 50,
    acceptedQty: 45,
    rejectedQty: 5,
  });
  const linkedIqc: QcRecord = {
    id: 'qc-1',
    reportNo: 'IQC/26-27/010',
    inspectionDate: '2026-05-19',
    prcNo: '',
    batchNo: 'HT-01',
    heatNo: 'HT-01',
    productName: 'WCB Casting 50MM',
    customerName: '',
    testCategory: 'INWARD',
    testMethod: 'VISUAL',
    standardSpec: '',
    shellPressureBar: 0,
    seatPressureBar: 0,
    pneumaticPressureBar: 0,
    holdTimeSec: 0,
    inspectedQty: 50,
    acceptedQty: 45,
    rejectedQty: 5,
    inspectorName: 'QC1',
    result: 'FAIL',
    remarks: 'Blowholes',
    qcModule: 'INWARD_QC',
    refDocNo: 'GRN/26-27/010',
    partyName: 'Shree Castings',
    memberUids: [],
    createdBy: 'u1',
  };

  const res = generateReport(
    'rpt:purchase:incoming_rejection_short',
    makeBaseDataset({ storeTxns: [grn], qcRecords: [linkedIqc] }),
    DEFAULT_REPORT_FILTERS
  );
  assert.equal(res.rows.length, 1);
  assert.equal(res.summaryMetrics[1].value, '5.00');
});

test('stock register rolls forward prior-FY balances and issue register deducts returns net', () => {
  const item = makeItem({ id: 'rm-1', itemType: 'RAW_MATERIAL', itemName: 'SS316 Bar', price: 250, stockQty: 75 });
  const priorGrn = makeStore({
    id: 'grn-old',
    txnType: 'GRN',
    docNo: 'GRN/25-26/001',
    txnDate: '2026-01-15',
    itemName: 'SS316 Bar',
    qty: 100,
    acceptedQty: 100,
    rejectedQty: 0,
    price: 250,
  });
  const activeIssue = makeStore({
    id: 'iss-1',
    txnType: 'RM_ISSUE',
    docNo: 'ISS/26-27/001',
    txnDate: '2026-05-01',
    itemName: 'SS316 Bar',
    prcNo: 'PRC/26-27/001',
    qty: 30,
    returnQty: 5,
    price: 250,
  });

  const stockRes = generateReport(
    'rpt:store:stock_register',
    makeBaseDataset({ items: [item], storeTxns: [priorGrn, activeIssue] }),
    { ...DEFAULT_REPORT_FILTERS, scopeByFy: true }
  );
  assert.equal(stockRes.rows.length, 1);
  assert.equal(stockRes.rows[0].cells.opening, '100.00');
  assert.equal(stockRes.rows[0].cells.issued, '25.00');
  assert.equal(stockRes.rows[0].cells.closing, '75.00');

  const issueRes = generateReport(
    'rpt:store:issue_register',
    makeBaseDataset({ items: [item], storeTxns: [activeIssue] }),
    DEFAULT_REPORT_FILTERS
  );
  assert.equal(issueRes.rows.length, 1);
  assert.equal(issueRes.rows[0].cells.qty, '25.00');
});

test('OEE register reads SHIFT/MACHINE masters, COPQ has no INR 100 floor, and MTBF/MTTR orders chronologically', () => {
  const shiftMaster: ConfigMasterRecord = {
    id: 'cfg-s1',
    masterType: 'SHIFT',
    code: 'SH-DAY',
    name: 'DAY',
    subtitle: '',
    category: '',
    status: 'ACTIVE',
    numericA: 10,
    numericB: 0,
    numericC: 600, // 600 min planned shift
    flagA: false,
    flagB: false,
    colorCode: '',
    refCode: '',
    details: '',
    entryType: '',
    calcType: '',
    calcOn: '',
    amountEffect: '',
    position: '',
    ledgerName: '',
    parentGroup: '',
    nature: '',
    effectIn: '',
    taxNames: '',
    expenseNames: '',
    symbol: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const machineMaster: ConfigMasterRecord = {
    ...shiftMaster,
    id: 'cfg-m1',
    masterType: 'MACHINE',
    code: 'MC-1',
    name: 'CNC-01',
    numericA: 4,
    numericB: 40, // 40 pcs target per shift
  };
  const ds = makeBaseDataset({
    configMasters: [shiftMaster, machineMaster],
    processLogs: [
      makeProcessLog({ id: 'pl-1', logDate: '2026-05-25', machineName: 'CNC-01', shiftName: 'DAY', acceptedQty: 32, rejectedQty: 4 }),
      makeProcessLog({ id: 'pl-2', logDate: '2026-05-25', machineName: 'CNC-01', shiftName: 'DAY', acceptedQty: 4, rejectedQty: 0 }),
    ],
    machineDowntimes: [
      {
        id: 'dt-2',
        logNo: 'BD/26-27/002',
        logDate: '2026-05-28',
        machineName: 'CNC-01',
        department: 'Production',
        category: 'MECHANICAL',
        startTime: '14:00',
        endTime: '16:00',
        downtimeMinutes: 120,
        reportedBy: 'Op',
        rootCause: 'Seal leak',
        actionTaken: 'Replaced seal',
        status: 'RESOLVED',
        recordType: 'BREAKDOWN',
        memberUids: [],
        createdBy: 'u1',
      },
      {
        id: 'dt-1',
        logNo: 'BD/26-27/001',
        logDate: '2026-05-25',
        machineName: 'CNC-01',
        department: 'Production',
        category: 'ELECTRICAL',
        startTime: '08:00',
        endTime: '09:00',
        downtimeMinutes: 60,
        reportedBy: 'Op',
        rootCause: 'Fuse',
        actionTaken: 'Replaced fuse',
        status: 'RESOLVED',
        recordType: 'BREAKDOWN',
        memberUids: [],
        createdBy: 'u1',
      },
    ],
  });

  const oeeRes = generateReport('rpt:production:oee_register', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(oeeRes.rows.length, 1);
  // Planned = 600 min, total downtime = 60 + 120 = 180 min -> Avail = 70.00%, Perf = 40/40 = 100.00%, Qual = 36/40 = 90.00% => OEE = 63.00%
  assert.equal(oeeRes.rows[0].cells.availabilityPct, '70.00%');
  assert.equal(oeeRes.rows[0].cells.oeePct, '63.00%');

  const copqEmpty = generateReport('rpt:quality:cost_of_poor_quality', makeBaseDataset(), DEFAULT_REPORT_FILTERS);
  assert.equal(copqEmpty.rows.length, 0);
  assert.equal(copqEmpty.summaryMetrics[0].value, 'INR 0');

  const bdRes = generateReport('rpt:maintenance:breakdown_maintenance_register', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(bdRes.rows.length, 2);
  // Chronological order: BD/26-27/001 then BD/26-27/002 -> TBF between 2026-05-25 and 2026-05-28 = 72.00 hrs
  assert.equal(bdRes.rows[0].cells.logNo, 'BD/26-27/001');
  assert.equal(bdRes.rows[0].cells.tbfHrs, '-');
  assert.equal(bdRes.rows[1].cells.logNo, 'BD/26-27/002');
  assert.equal(bdRes.rows[1].cells.tbfHrs, '72.00');
});

test('new Sales Quotation, Dispatch POD, GST Aging, and NPD Feasibility reports produce live results', () => {
  const enq = makeSalesDoc({
    id: 'enq-1',
    docType: 'ENQUIRY',
    docNo: 'SE/26-27/001',
    feasibleStatus: 'FEASIBLE',
    status: 'APPROVED',
    itemsJson: serializeSalesLines([
      makeSalesLine({ itemName: 'Gate Valve 50MM', feasibilityStatus: 'FEASIBLE' }),
      makeSalesLine({ itemName: 'Globe Valve 80MM', feasibilityStatus: 'NOT_FEASIBLE' }),
    ]),
  });
  const quot = makeSalesDoc({
    id: 'qt-1',
    docType: 'QUOTATION',
    docNo: 'QT/26-27/001',
    sourceDocId: 'enq-1',
    sourceDocNo: 'SE/26-27/001',
    status: 'APPROVED',
  });
  const so = makeSalesDoc({
    id: 'so-1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/001',
    sourceDocId: 'qt-1',
    sourceDocNo: 'QT/26-27/001',
  });
  const dc: DispatchRecord = {
    id: 'dc-1',
    dispatchNo: 'DC/26-27/001',
    dispatchDate: '2026-06-01',
    targetDate: '2026-06-05',
    prcNo: 'PRC/26-27/001',
    customerName: 'Apex Industrial',
    soNo: 'SO/26-27/001',
    invoiceNo: 'INV/26-27/001',
    packingMaterial: 'Wooden Box',
    boxCount: 2,
    totalQty: 10,
    netWeightKg: 100,
    grossWeightKg: 115,
    transportName: 'Gati',
    vehicleNo: 'GJ03AB1234',
    lrNo: 'LR-882',
    boxDetailsText: serializeBoxDetailsWithLogistics('Wooden boxes', {
      ewayBillNo: 'EWB-123456',
      podStatus: 'DELIVERED',
      podDate: '2026-06-03',
      receivedBy: 'Store Incharge',
    }),
    status: 'DISPATCHED',
    remark: '',
    recordType: 'DELIVERY_CHALLAN',
    productName: 'Gate Valve 50MM',
    memberUids: [],
    createdBy: 'u1',
  };
  const inv: FinanceVoucherRecord = {
    id: 'fv-1',
    voucherType: 'SALES_INVOICE',
    voucherNo: 'INV/26-27/001',
    voucherDate: '2026-06-01',
    dueDate: '2026-07-01',
    partyName: 'Apex Industrial',
    partyGstin: '24AABCA0000A1Z5',
    partyType: 'CUSTOMER',
    gstType: 'CGST_SGST',
    refDocNo: 'DC/26-27/001',
    soOrPoNo: 'SO/26-27/001',
    ewayBillNo: 'EWB-123456',
    vehicleNo: 'GJ03AB1234',
    transportName: 'Gati',
    itemsJson: '[]',
    subTotal: 20000,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 1800,
    sgstAmount: 1800,
    igstAmount: 0,
    tcsAmount: 0,
    tdsAmount: 0,
    roundOffAmount: 0,
    netAmount: 23600,
    paidAmount: 10000,
    balanceAmount: 13600,
    paymentMode: 'NEFT',
    paymentRef: '',
    status: 'PARTIAL',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };

  const ds = makeBaseDataset({
    salesDocs: [enq, quot, so],
    dispatches: [dc],
    financeVouchers: [inv],
  });

  const qtRes = generateReport('rpt:sales:quotation_pipeline', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(qtRes.rows.length, 1);
  assert.equal(qtRes.rows[0].cells.status, 'CONVERTED');
  assert.equal(qtRes.rows[0].cells.linkedSoNo, 'SO/26-27/001');

  const podRes = generateReport('rpt:sales:dispatch_pod_register', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(podRes.rows.length, 1);
  assert.equal(podRes.rows[0].cells.podStatus, 'DELIVERED');
  assert.equal(podRes.rows[0].cells.ewayBillNo, 'EWB-123456');

  const gstRes = generateReport('rpt:accounts:gst_aging_register', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(gstRes.rows.length, 1);
  assert.equal(gstRes.rows[0].cells.balance, '13,600.00');

  const npdRes = generateReport('rpt:npd:feasibility_pipeline', ds, DEFAULT_REPORT_FILTERS);
  assert.equal(npdRes.rows.length, 1);
  assert.equal(npdRes.rows[0].cells.lineBreakdown, '1F / 1NF / 2T');
  assert.equal(npdRes.rows[0].cells.linkedQuot, 'QT/26-27/001');
});

test('computePrcJobCosting excludes CANCELLED PRCs, uses BOM/master rates, and builds PDF result', () => {
  const fg = makeItem({
    id: 'fg-1',
    itemType: 'FINISH_GOODS',
    itemName: 'Gate Valve 50MM',
    price: 2500,
    bomSummary: 'WCB Casting 50MM :: 1\nStem SS316 :: 1',
  });
  const rm1 = makeItem({ id: 'rm-1', itemType: 'RAW_MATERIAL', itemName: 'WCB Casting 50MM', price: 450 });
  const rm2 = makeItem({ id: 'rm-2', itemType: 'RAW_MATERIAL', itemName: 'Stem SS316', price: 150 });
  const stageCfg: ConfigMasterRecord = {
    id: 'st-m',
    masterType: 'PROCESS_STAGE',
    code: 'STG-1',
    name: 'Finish Machining',
    subtitle: '',
    category: '',
    status: 'ACTIVE',
    numericA: 90,
    numericB: 0,
    numericC: 0,
    flagA: false,
    flagB: false,
    colorCode: '',
    refCode: '',
    details: '',
    entryType: '',
    calcType: '',
    calcOn: '',
    amountEffect: '',
    position: '',
    ledgerName: '',
    parentGroup: '',
    nature: '',
    effectIn: '',
    taxNames: '',
    expenseNames: '',
    symbol: '',
    memberUids: [],
    createdBy: 'u1',
  };

  const prcs = [
    makePrc({ id: 'prc-ok', prcNo: 'PRC/26-27/001', qty: 10, completedQty: 10, orderValue: 25000, status: 'COMPLETED' }),
    makePrc({ id: 'prc-can', prcNo: 'PRC/26-27/002', qty: 5, status: 'CANCELLED' as PrcRecord['status'] }),
    makePrc({ id: 'prc-25', prcNo: 'PRC/25-26/080', prcDate: '2026-01-10', qty: 5, status: 'COMPLETED' }),
  ];

  const rows = computePrcJobCosting(
    prcs,
    [fg, rm1, rm2],
    [],
    [],
    [makeProcessLog({ prcNo: 'PRC/26-27/001', stageName: 'Finish Machining', acceptedQty: 10, rejectedQty: 0 })],
    [],
    { configMasters: [stageCfg], selectedFy: '26-27', scopeByFy: true }
  );

  assert.equal(rows.length, 1);
  assert.equal(rows[0].prcNo, 'PRC/26-27/001');
  assert.equal(rows[0].costBasis, 'BOM_ESTIMATE');
  assert.equal(rows[0].rawMaterialCost, 6000); // 10 * (450 + 150)
  assert.equal(rows[0].machiningLabourCost, 900); // 10 * 90

  const report = buildPrcJobCostingReportResult(rows, '26-27', true, '');
  assert.equal(report.rows.length, 1);
  assert.equal(report.rows[0].cells.costBasis, 'BOM_ESTIMATE');
});

test('inventory_monitoring report uses bomDefinitions in MRP calculation', () => {
  const fg = makeItem({
    id: 'fg-bom',
    itemType: 'FINISH_GOODS',
    itemCode: 'FG-40',
    itemName: 'Gate Valve 40MM BOM',
    stockQty: 0,
    minStockQty: 0,
    bomSummary: '',
  });
  const rm = makeItem({
    id: 'rm-bom',
    itemType: 'RAW_MATERIAL',
    itemCode: 'RM-40',
    itemName: 'WCB Casting 40MM',
    stockQty: 5,
    minStockQty: 0,
    bomSummary: '',
  });
  const bom = {
    id: 'bom-1',
    parentItemId: 'fg-bom',
    parentItemCode: 'FG-40',
    parentItemName: 'Gate Valve 40MM BOM',
    drawingNo: 'DRG-40',
    drawingRev: 'R0',
    revisionDate: '2026-06-01',
    bomLinesJson: JSON.stringify([{ partName: 'WCB Casting 40MM', qtyPerValve: 3, uom: 'NOS' }]),
    workbenchJson: JSON.stringify({
      bomMaterials: [{ componentName: 'WCB Casting 40MM', requiredQty: 3, uom: 'NOS' }],
    }),
    status: 'ACTIVE',
    memberUids: [],
    createdBy: 'u1',
  } as BomDefinitionRecord;
  const so = makeSalesDoc({
    id: 'so-bom',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/88',
    docDate: '2026-06-01',
    status: 'APPROVED',
    itemsJson: serializeSalesLines([makeSalesLine({ itemName: 'Gate Valve 40MM BOM', qty: 10 })]),
  });

  const ds = makeBaseDataset({
    items: [fg, rm],
    salesDocs: [so],
    bomDefinitions: [bom],
  });
  const rep = generateReport('rpt:store:inventory_monitoring', ds, DEFAULT_REPORT_FILTERS);
  const rmRow = rep.rows.find((r) => r.cells.itemName === 'WCB Casting 40MM');
  assert.ok(rmRow);
  assert.equal(rmRow.cells.demand, '30.00');
  assert.equal(rmRow.cells.netShortage, '25.00');
});
