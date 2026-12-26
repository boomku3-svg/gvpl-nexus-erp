import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildProductionRbacCapabilities,
  computeNextPrcCountersAfterStageLog,
  computeOpenChallanCapacityForPrcProcess,
  computeQrLogDeletionReversal,
  evaluatePrcStartGateBom,
  evaluatePrcStartGateRequirements,
  resolveVendorContractRate,
  sortScheduledPrcsChronologically,
  validateJobWorkBillEligibility,
  validateMrpCreatePrcEligibility,
  validateMrpRaisePrEligibility,
  validateOutsourceChallan,
  validatePrcRecord,
  validateProcessMaster,
  validateQrStageLog,
  validateReasonMaster,
  validateReceiveJobworkInput,
  validateScheduleReschedule,
  validateToolingAsset,
} from '../src/lib/productionValidation';
import {
  computeMrpRows,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
  type PrcRequiredMaterialLine,
} from '../src/data/productionCatalog';
import type {
  ConfigMasterRecord,
  FinanceVoucherRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  StoreTxnRecord,
  ToolingAssetRecord,
  VendorRateRecord,
} from '../src/types/erp';

function makeItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'item_1',
    itemType: 'RAW_MATERIAL',
    itemCode: 'RM-001',
    itemName: 'A105 Round Bar 45MM',
    category: 'Raw Material',
    groupName: '',
    materialGrade: 'ASTM A 105',
    uom: 'KG',
    hsnCode: '7214',
    gstPercent: 18,
    price: 85,
    weightKg: 1.0,
    minStockQty: 50,
    stockQty: 0,
    wipQty: 0,
    demandQty: 0,
    poQty: 0,
    pendingQcQty: 0,
    mfgStatus: 'READY',
    makeBrand: 'GVPL',
    packingType: '',
    bomSummary: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makePrc(overrides: Partial<PrcRecord> = {}): PrcRecord {
  return {
    id: 'prc_1',
    prcNo: 'PRC/26-27/001',
    prcDate: '10-06-2026',
    targetDate: '25-06-2026',
    customerName: 'HAWA ENGINEERS LTD.',
    soNo: 'SO/26-27/01',
    soDate: '08-06-2026',
    custPoNo: 'PO-1',
    productName: '15MM GATE VALVE A-105',
    valveCategory: 'FORGED',
    mfgRoute: 'REGULAR',
    prcType: 'REGULAR',
    batchNo: 'B-01',
    heatNo: 'HT-01',
    qty: 100,
    completedQty: 0,
    rejectedQty: 0,
    currentStage: 'Cutting',
    pendingQcQty: 0,
    stageStockQty: 100,
    status: 'IN_PROGRESS',
    revisionNo: 'R0',
    instruction: '',
    remark: '',
    orderValue: 85000,
    requiredMaterialsJson: '',
    processRouteJson: '',
    issuedQty: 0,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeChallan(overrides: Partial<OutsourceChallanRecord> = {}): OutsourceChallanRecord {
  return {
    id: 'vc_1',
    challanNo: 'VC/26-27/001',
    challanDate: '12-06-2026',
    deliveryDate: '20-06-2026',
    vendorName: 'SHREE FORGE JOBWORK',
    prcNo: 'PRC/26-27/001',
    productName: '15MM GATE VALVE A-105',
    processName: 'Forging',
    batchNo: 'B-01',
    hsnCode: '73261990',
    materialGrade: 'ASTM A 105',
    descriptionOfGoods: '',
    challanQty: 100,
    okQty: 0,
    rejQty: 0,
    wpReturnQty: 0,
    pendingQty: 100,
    rate: 42,
    approxRate: 4200,
    materialWeight: 1.0,
    materialPrice: 80,
    preProcessCost: 0,
    materialValue: 12200,
    nextProcess: 'Ruff Machining',
    nextProcessQty: 0,
    netWeightBefore: 100,
    scrapWeight: 0,
    processLost: 0,
    netWeightAfter: 0,
    transportName: 'CHAUDHARY PARCEL',
    vehicleNo: 'GJ03XX0001',
    status: 'PENDING',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('MRP availableStock uses live stockQty=0 and does not inflate with historical Store GRNs', () => {
  const item = makeItem({ stockQty: 0, minStockQty: 100 });
  const grnTxn: StoreTxnRecord = {
    id: 'tx_1',
    txnType: 'GRN',
    docNo: 'GRN/26-27/001',
    txnDate: '01-06-2026',
    partyName: 'STEEL SUPPLIER',
    challanInvNo: 'INV-1',
    challanInvDate: '01-06-2026',
    poRefNo: '',
    prcNo: '',
    itemName: item.itemName,
    itemCategory: 'RAW_MATERIAL',
    uom: 'KG',
    location: 'Main Store',
    rack: 'A1',
    heatBatchNo: 'HT-01',
    qty: 500,
    acceptedQty: 500,
    rejectedQty: 0,
    stockBefore: 0,
    issuedTo: '',
    price: 85,
    status: 'COMPLETED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const rows = computeMrpRows([item], [], [], [grnTxn]);
  assert.equal(rows.length, 1);
  assert.equal(rows[0].availableStock, 0);
  assert.equal(rows[0].netShortage, 100);
});

test('Production RBAC restricts defaults loader to Admin and splits W/M/D flags', () => {
  const writerOnly = buildProductionRbacCapabilities({
    isAdmin: false,
    canWrite: true,
    canModify: false,
    canDelete: false,
  });
  assert.equal(writerOnly.canWriteProduction, true);
  assert.equal(writerOnly.canModifyProduction, false);
  assert.equal(writerOnly.canDeleteProduction, false);
  assert.equal(writerOnly.canLoadProductionDefaults, false);

  const adminCaps = buildProductionRbacCapabilities({
    isAdmin: true,
    canWrite: false,
    canModify: false,
    canDelete: false,
  });
  assert.equal(adminCaps.canWriteProduction, true);
  assert.equal(adminCaps.canModifyProduction, true);
  assert.equal(adminCaps.canDeleteProduction, true);
  assert.equal(adminCaps.canLoadProductionDefaults, true);
});

test('validatePrcRecord rejects duplicate PRC number, invalid dates, target earlier than prcDate, and warns on open challans at COMPLETED', () => {
  const existing = [makePrc({ id: 'p_exist', prcNo: 'PRC/26-27/001' })];
  const dupRes = validatePrcRecord({
    prcNo: ' prc/26-27/001 ',
    prcDate: '10-06-2026',
    targetDate: '15-06-2026',
    productName: '15MM GATE VALVE',
    qty: 50,
    completedQty: 0,
    status: 'PLANNING',
    existingPrcs: existing,
  });
  assert.equal(dupRes.valid, false);
  assert.ok(dupRes.errors.some((e) => e.includes('Duplicate PRC Number')));

  const badDateRes = validatePrcRecord({
    prcNo: 'PRC/26-27/002',
    prcDate: '15-06-2026',
    targetDate: '10-06-2026',
    productName: '15MM GATE VALVE',
    qty: 50,
    completedQty: 0,
    status: 'PLANNING',
    existingPrcs: existing,
  });
  assert.equal(badDateRes.valid, false);
  assert.ok(badDateRes.errors.some((e) => e.includes('earlier than PRC Date')));

  const openChallan = makeChallan({ prcNo: 'PRC/26-27/001', status: 'PENDING' });
  const openQc: QcRecord = {
    id: 'qc_1',
    reportNo: 'QC/26-27/001',
    inspectionDate: '12-06-2026',
    prcNo: 'PRC/26-27/001',
    batchNo: 'B-01',
    heatNo: 'HT-01',
    productName: '15MM GATE VALVE A-105',
    customerName: 'HAWA',
    testCategory: 'FINAL_INSPECTION',
    testMethod: 'API 598',
    standardSpec: 'API 598',
    inspectedQty: 50,
    acceptedQty: 0,
    rejectedQty: 0,
    inspectorName: 'QC',
    result: 'PENDING',
    remarks: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const completeWarn = validatePrcRecord({
    prcNo: 'PRC/26-27/001',
    prcDate: '10-06-2026',
    targetDate: '25-06-2026',
    productName: '15MM GATE VALVE A-105',
    qty: 100,
    completedQty: 100,
    status: 'COMPLETED',
    existingPrcs: existing,
    editingId: 'p_exist',
    outsourceChallans: [openChallan],
    qcRecords: [openQc],
  });
  assert.equal(completeWarn.valid, true);
  assert.equal(completeWarn.warnings.length, 2);
});

test('evaluatePrcStartGateBom surfaces non-blocking low Store stock and pending issue warnings', () => {
  const mat: PrcRequiredMaterialLine = {
    itemName: 'A105 Round Bar 45MM',
    itemCode: 'RM-001',
    itemType: 'RAW_MATERIAL',
    uom: 'KG',
    qtyPerPc: 2,
    requiredQty: 200,
    issuedQty: 40,
    heatBatchNo: '',
    requiredInProcess: 'Cutting',
    remark: '',
  };
  const summary = evaluatePrcStartGateBom([mat], [makeItem({ stockQty: 50 })]);
  assert.equal(summary.shortageLines.length, 1);
  assert.equal(summary.shortageLines[0].shortfall, 110);
  assert.equal(summary.unissuedCount, 1);
  assert.ok(summary.warnings.some((w) => w.includes('Low Store RM stock')));
});

test('validateQrStageLog blocks PLANNING/COMPLETED/SHORT_CLOSED and over-logging, warns on route jump, and clamps counters', () => {
  const routeJson = serializePrcProcessRoute([
    { seq: 1, processName: 'Cutting', isInitial: true, isOutsource: false, completedQty: 0 },
    { seq: 2, processName: 'Forging', isInitial: false, isOutsource: true, completedQty: 0 },
    { seq: 3, processName: 'Final Inspection', isInitial: false, isOutsource: false, completedQty: 0 },
  ]);
  const planPrc = makePrc({ status: 'PLANNING' });
  const planCheck = validateQrStageLog({
    prc: planPrc,
    actionType: 'ADD_LOG',
    stageName: 'Cutting',
    acceptedQty: 10,
    rejectedQty: 0,
  });
  assert.equal(planCheck.valid, false);
  assert.ok(planCheck.error?.includes('PLANNING'));

  const donePrc = makePrc({ status: 'COMPLETED' });
  assert.equal(
    validateQrStageLog({
      prc: donePrc,
      actionType: 'ADD_LOG',
      stageName: 'Cutting',
      acceptedQty: 5,
      rejectedQty: 0,
    }).valid,
    false
  );

  const activePrc = makePrc({
    qty: 100,
    completedQty: 60,
    rejectedQty: 10,
    currentStage: 'Cutting',
    stageStockQty: 30,
    processRouteJson: routeJson,
  });
  const overCheck = validateQrStageLog({
    prc: activePrc,
    actionType: 'MOVEMENT',
    stageName: 'Cutting',
    nextStage: 'Forging',
    acceptedQty: 25,
    rejectedQty: 10,
  });
  assert.equal(overCheck.valid, false);
  assert.equal(overCheck.maxAllowed, 30);

  const jumpCheck = validateQrStageLog({
    prc: activePrc,
    actionType: 'MOVEMENT',
    stageName: 'Cutting',
    nextStage: 'Final Inspection',
    acceptedQty: 20,
    rejectedQty: 5,
  });
  assert.equal(jumpCheck.valid, true);
  assert.ok(jumpCheck.warning?.includes('Skipping route step'));

  const counters = computeNextPrcCountersAfterStageLog({
    prc: activePrc,
    actionType: 'MOVEMENT',
    acceptedQty: 20,
    rejectedQty: 5,
    nextStage: 'Final Inspection',
  });
  assert.equal(counters.rejectedQty, 15);
  assert.equal(counters.pendingAfter, 25);
  assert.equal(counters.pendingQcQty, 20);
  assert.ok(counters.stageStockQty <= counters.pendingAfter);

  const fakeLog: ProcessLogRecord = {
    id: 'log_1',
    prcId: activePrc.id,
    prcNo: activePrc.prcNo,
    productName: activePrc.productName,
    batchNo: activePrc.batchNo,
    stageName: 'Cutting',
    processFrom: 'Cutting',
    nextStage: 'Final Inspection',
    actionType: 'MOVEMENT',
    logDate: '15-06-2026',
    acceptedQty: 20,
    rejectedQty: 5,
    pendingQty: 25,
    operatorName: 'Op',
    machineName: 'CNC-1',
    shiftName: 'DAY SHIFT',
    reasonCode: '',
    reasonText: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const updatedForDelete = makePrc({
    ...activePrc,
    rejectedQty: counters.rejectedQty,
    pendingQcQty: counters.pendingQcQty,
    stageStockQty: counters.stageStockQty,
  });
  const reversed = computeQrLogDeletionReversal(updatedForDelete, fakeLog);
  assert.equal(reversed.rejectedQty, 10);
  assert.equal(reversed.pendingQcQty, 0);
});

test('Outsource supports sequential multi-stage challaning, blocks same-stage over-challan & over-inward, and blocks duplicate Job-Work Bills', () => {
  const prc = makePrc({ qty: 600, completedQty: 0, rejectedQty: 0 });
  const cuttingChallan = makeChallan({
    id: 'vc_cut',
    challanNo: 'VC/26-27/001',
    prcNo: prc.prcNo,
    processName: 'Cutting',
    challanQty: 600,
    okQty: 600,
    pendingQty: 0,
    status: 'COMPLETED',
  });

  // Same PRC challenged for Forging next must still have 600 capacity
  const forgingCap = computeOpenChallanCapacityForPrcProcess({
    prc,
    processName: 'Forging',
    existingChallans: [cuttingChallan],
  });
  assert.equal(forgingCap, 600);

  // Trying to challan Cutting again without W.P. Return must show 0 capacity & block
  const overCut = validateOutsourceChallan({
    challanNo: 'VC/26-27/002',
    challanDate: '14-06-2026',
    deliveryDate: '20-06-2026',
    vendorName: 'SHREE FORGE',
    lines: [{ prcNo: prc.prcNo, processName: 'Cutting', challanQty: 10, rate: 25 }],
    existingChallans: [cuttingChallan],
    prcs: [prc],
  });
  assert.equal(overCut.valid, false);
  assert.ok(overCut.errors.some((e) => e.includes('exceeds remaining open PRC stage capacity')));

  const overInward = validateReceiveJobworkInput({
    inwardDate: '15-06-2026',
    okQty: 80,
    rejQty: 30,
    wpReturnQty: 0,
    pendingCap: 100,
    netWeightBefore: 100,
    netWeightAfter: 90,
    scrapWeight: 5,
  });
  assert.equal(overInward.valid, false);
  assert.ok(overInward.error?.includes('exceeds pending challan qty'));

  const negWt = validateReceiveJobworkInput({
    inwardDate: '15-06-2026',
    okQty: 50,
    rejQty: 0,
    wpReturnQty: 0,
    pendingCap: 100,
    netWeightBefore: 100,
    netWeightAfter: -5,
    scrapWeight: 0,
  });
  assert.equal(negWt.valid, false);

  const vendorRate: VendorRateRecord = {
    id: 'vr_1',
    vendorName: 'SHREE FORGE JOBWORK',
    processName: 'Forging',
    itemName: '',
    uom: 'NOS',
    contractRate: 55,
    effectiveDate: '01-04-2026',
    status: 'ACTIVE',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  assert.equal(resolveVendorContractRate('SHREE FORGE JOBWORK', 'Forging', prc.productName, [vendorRate])?.contractRate, 55);

  const unreceivedChallan = makeChallan({ challanNo: 'VC/26-27/010', okQty: 0, rate: 0, approxRate: 0 });
  assert.equal(
    validateJobWorkBillEligibility({ challan: unreceivedChallan, existingVouchers: [], vendorRates: [] }).valid,
    false
  );

  const noRateChallan = makeChallan({ challanNo: 'VC/26-27/011', okQty: 50, rate: 0, approxRate: 0 });
  assert.equal(
    validateJobWorkBillEligibility({ challan: noRateChallan, existingVouchers: [], vendorRates: [] }).valid,
    false
  );

  const existingBill: FinanceVoucherRecord = {
    id: 'fv_1',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/26-27/001',
    voucherDate: '18-06-2026',
    dueDate: '18-07-2026',
    partyName: 'SHREE FORGE JOBWORK',
    partyGstin: '',
    partyType: 'VENDOR',
    gstType: 'CGST_SGST',
    refDocNo: 'VC/26-27/011',
    soOrPoNo: 'PRC/26-27/001',
    itemsJson: '[]',
    subTotal: 2750,
    cgstAmount: 165,
    sgstAmount: 165,
    igstAmount: 0,
    netAmount: 3080,
    paidAmount: 0,
    balanceAmount: 3080,
    paymentMode: 'BANK',
    paymentRef: '',
    bankLedger: '',
    status: 'UNPAID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const billOkChallan = makeChallan({ challanNo: 'VC/26-27/011', okQty: 50, rate: 55 });
  assert.equal(
    validateJobWorkBillEligibility({ challan: billOkChallan, existingVouchers: [existingBill], vendorRates: [vendorRate] }).valid,
    false
  );
  const validBill = validateJobWorkBillEligibility({
    challan: billOkChallan,
    existingVouchers: [],
    vendorRates: [vendorRate],
  });
  assert.equal(validBill.valid, true);
  assert.equal(validBill.unitRate, 55);
  assert.equal(validBill.billQty, 50);
});

test('Process/Reason/Tooling validation, MRP guards, and chronological schedule sorting work accurately', () => {
  const masters: ConfigMasterRecord[] = [
    {
      id: 'm1',
      masterType: 'PROCESS_STAGE',
      code: 'PRC-01',
      name: 'Cutting',
      subtitle: '',
      category: 'Other',
      status: 'ACTIVE',
      numericA: 0,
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
    },
    {
      id: 'm2',
      masterType: 'REJECTION_REASON',
      code: 'RJ - 001',
      name: 'Dent',
      subtitle: '',
      category: 'REJECTION_REASON',
      status: 'ACTIVE',
      numericA: 0,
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
    },
  ];
  assert.ok(validateProcessMaster({ name: 'Cutting', code: 'PRC-99', existingMasters: masters }));
  assert.ok(validateProcessMaster({ name: 'Honing', code: 'prc-01', existingMasters: masters }));
  assert.equal(validateProcessMaster({ name: 'Honing', code: 'PRC-99', existingMasters: masters }), null);

  assert.ok(validateReasonMaster({ masterType: 'REJECTION_REASON', code: 'RJ - 001', name: 'Crack', existingMasters: masters }));
  assert.equal(validateReasonMaster({ masterType: 'IDLE_REASON', code: 'RJ - 001', name: 'Crack', existingMasters: masters }), null);

  const assets: ToolingAssetRecord[] = [
    {
      id: 't1',
      assetType: 'FORGING_DIE',
      assetCode: 'DIE-01',
      assetName: '25MM Gate Die',
      valveSizeRating: '25MM 800#',
      alloyGrade: 'H13',
      locationType: 'IN_PLANT',
      custodianVendor: '',
      currentShots: 100,
      maxLifeShots: 5000,
      qty: 1,
      uom: 'NOS',
      unitCost: 0,
      machineName: '',
      operatorName: '',
      prcNo: '',
      lastMaintDate: '',
      nextMaintDate: '',
      status: 'ACTIVE',
      remark: '',
      memberUids: [],
      createdBy: 'u1',
    },
  ];
  assert.ok(
    validateToolingAsset({
      assetType: 'FORGING_DIE',
      assetCode: 'die-01',
      assetName: 'New Die',
      currentShots: 0,
      maxLifeShots: 1000,
      qty: 1,
      unitCost: 0,
      existingAssets: assets,
    })
  );
  assert.ok(
    validateToolingAsset({
      assetType: 'TOOL_CONSUMPTION',
      assetCode: 'INS-01',
      assetName: 'CNMG Insert',
      currentShots: 0,
      maxLifeShots: 1,
      qty: 0,
      unitCost: 450,
      existingAssets: assets,
    })
  );

  // Month-year crossing chronological sort: 29-05-2026 before 02-06-2026 even though "02-06" < "29-05" lexicographically
  const sorted = sortScheduledPrcsChronologically([
    makePrc({ id: 'p_jun', prcNo: 'PRC/02', targetDate: '02-06-2026' }),
    makePrc({ id: 'p_may', prcNo: 'PRC/01', targetDate: '29-05-2026' }),
  ]);
  assert.deepEqual(sorted.map((p) => p.id), ['p_may', 'p_jun']);

  assert.ok(
    validateScheduleReschedule({ prcDate: '10-06-2026', targetDate: '05-06-2026', nextStage: 'Cutting' })
  );
  assert.equal(
    validateScheduleReschedule({ prcDate: '10-06-2026', targetDate: '15-06-2026', nextStage: 'Cutting' }),
    null
  );

  const mrpErr = validateMrpCreatePrcEligibility({
    itemName: '15MM GATE VALVE A-105',
    shortageQty: 50,
    existingPrcs: [makePrc({ status: 'PLANNING' })],
  });
  assert.ok(mrpErr?.includes('already exists'));

  const fgIndentErr = validateMrpRaisePrEligibility({
    row: {
      id: 'i1',
      itemName: '15MM GATE VALVE A-105',
      itemCode: 'FG-1',
      itemType: 'FINISH_GOODS',
      uom: 'NOS',
      materialGrade: 'A105',
      hsnCode: '8481',
      price: 1000,
      demand: 50,
      availableStock: 0,
      wipStock: 0,
      prGenerated: 0,
      pendingPo: 0,
      netShortage: 50,
    },
    existingPurchaseDocs: [] as PurchaseDocRecord[],
  });
  assert.ok(fgIndentErr?.includes('Finish Goods'));

  // Reference serializePrcRequiredMaterials to keep unused import clean
  assert.ok(serializePrcRequiredMaterials([]).length >= 2);
});

test('Start PRC Gate enforces saved process route and issued material unless Admin supplies override reason', () => {
  const unready = makePrc({ status: 'PLANNING', processRouteJson: '', issuedQty: 0 });
  const emptyMats: PrcRequiredMaterialLine[] = [];

  const blocked = evaluatePrcStartGateRequirements({
    prc: unready,
    materials: emptyMats,
    isAdmin: false,
    adminOverride: true,
    overrideReason: 'Operator trying to bypass',
  });
  assert.equal(blocked.hasSavedRoute, false);
  assert.equal(blocked.hasIssuedMaterial, false);
  assert.equal(blocked.requiresOverride, true);
  assert.equal(blocked.canStart, false);
  assert.equal(blocked.missingReasons.length, 2);

  const shortReason = evaluatePrcStartGateRequirements({
    prc: unready,
    materials: emptyMats,
    isAdmin: true,
    adminOverride: true,
    overrideReason: 'ok',
  });
  assert.equal(shortReason.canStart, false);

  const adminOverrideOk = evaluatePrcStartGateRequirements({
    prc: unready,
    materials: emptyMats,
    isAdmin: true,
    adminOverride: true,
    overrideReason: 'Urgent sample batch approved',
  });
  assert.equal(adminOverrideOk.canStart, true);

  const readyPrc = makePrc({
    status: 'PLANNING',
    processRouteJson: serializePrcProcessRoute([{ seq: 1, processName: 'Cutting', isInitial: true, isOutsource: false }]),
    issuedQty: 12,
  });
  const readyEval = evaluatePrcStartGateRequirements({
    prc: readyPrc,
    materials: [
      {
        itemName: 'A105 Bar',
        itemCode: 'RM-1',
        itemType: 'RAW_MATERIAL',
        uom: 'NOS',
        qtyPerPc: 1,
        requiredQty: 12,
        issuedQty: 12,
        heatBatchNo: 'H1',
        requiredInProcess: 'Cutting',
        remark: '',
      },
    ],
    isAdmin: false,
    adminOverride: false,
    overrideReason: '',
  });
  assert.equal(readyEval.hasSavedRoute, true);
  assert.equal(readyEval.hasIssuedMaterial, true);
  assert.equal(readyEval.requiresOverride, false);
  assert.equal(readyEval.canStart, true);
});

test('partial stage MOVEMENT preserves currentStage and deleting ACCEPT log reverses stageStockQty', () => {
  const prc = makePrc({ qty: 100, currentStage: 'Cutting', stageStockQty: 100 });
  const partialMove = computeNextPrcCountersAfterStageLog({
    prc,
    actionType: 'MOVEMENT',
    acceptedQty: 10,
    rejectedQty: 0,
    nextStage: 'Forging',
  });
  assert.equal(partialMove.currentStage, 'Cutting');
  assert.equal(partialMove.stageStockQty, 90);

  const acceptPrc = makePrc({ qty: 100, currentStage: 'Cutting', stageStockQty: 20 });
  const acceptCounters = computeNextPrcCountersAfterStageLog({
    prc: acceptPrc,
    actionType: 'ACCEPT',
    acceptedQty: 15,
    rejectedQty: 0,
    nextStage: '',
  });
  assert.equal(acceptCounters.stageStockQty, 35);

  const acceptReversed = computeQrLogDeletionReversal(
    { ...acceptPrc, stageStockQty: acceptCounters.stageStockQty },
    {
      id: 'log_acc',
      prcId: acceptPrc.id,
      prcNo: acceptPrc.prcNo,
      productName: acceptPrc.productName,
      batchNo: acceptPrc.batchNo,
      stageName: 'Cutting',
      processFrom: 'Cutting',
      nextStage: '',
      actionType: 'ACCEPT',
      logDate: '15-06-2026',
      acceptedQty: 15,
      rejectedQty: 0,
      pendingQty: 100,
      operatorName: 'Op',
      machineName: '',
      shiftName: 'DAY',
      reasonCode: '',
      reasonText: '',
      remark: '',
      memberUids: [],
      createdBy: 'u1',
    }
  );
  assert.equal(acceptReversed.stageStockQty, 20);

  const movedFull = makePrc({ qty: 50, currentStage: 'Forging', stageStockQty: 50 });
  const fullMoveReversed = computeQrLogDeletionReversal(movedFull, {
    id: 'log_mv',
    prcId: movedFull.id,
    prcNo: movedFull.prcNo,
    productName: movedFull.productName,
    batchNo: movedFull.batchNo,
    stageName: 'Cutting',
    processFrom: 'Cutting',
    nextStage: 'Forging',
    actionType: 'MOVEMENT',
    logDate: '15-06-2026',
    acceptedQty: 50,
    rejectedQty: 0,
    pendingQty: 50,
    operatorName: 'Op',
    machineName: '',
    shiftName: 'DAY',
    reasonCode: '',
    reasonText: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  });
  assert.equal(fullMoveReversed.currentStage, 'Cutting');
});
