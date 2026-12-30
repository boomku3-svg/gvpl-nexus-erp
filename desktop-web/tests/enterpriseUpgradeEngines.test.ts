import assert from 'node:assert/strict';
import test from 'node:test';
import {
  mergeInvoiceGovernanceMeta,
  mergeItemPolicyMeta,
  mergeOutsourceScoMeta,
  mergeProcessLogMeta,
  mergeSalesGovernanceMeta,
  mergeSf7Meta,
  mergeStoreWarehouseMeta,
  parseInvoiceGovernanceMeta,
  parseItemPolicyMeta,
  parseOutsourceScoMeta,
  parseProcessLogMeta,
  parseSalesGovernanceMeta,
  parseStoreWarehouseMeta,
  inferSf7FromSerial,
  computeSevenWarehouseLedger,
  resolveTransactionApproval,
  stripSalesGovernanceMeta,
} from '../src/lib/enterpriseUpgradeEngine';
import {
  buildMultiLevelBomTree,
  executeBackwardMrpRun,
  loadMrpDemandLines,
  serializeMrpRunToBomRecord,
  parseMrpRunFromBomRecord,
} from '../src/lib/mrpAndBomTreeEngine';
import {
  build360TraceabilityDossier,
  buildDualEnterpriseDemoBundle,
  completedStagesFromSfCode,
  computePendingSoDispatchBuckets,
  evaluateGrnScOffset,
  evaluateSerialStageGate,
  sfCodeFromCompletedCount,
} from '../src/lib/serialSf7AndTraceEngine';

test('Enterprise metadata codecs round-trip cleanly across all 7 tag families', () => {
  const polMerged = mergeItemPolicyMeta('Legacy summary', {
    procurementType: 'MANUFACTURE',
    trackingRule: 'SERIALIZED',
    qcPolicy: 'QC_REQUIRED',
    defaultSourceWarehouse: 'RAW',
    lotPrefixRule: 'HT',
    leadTimeDays: 14,
  });
  const pol = parseItemPolicyMeta({ itemType: 'RAW_MATERIAL', bomSummary: polMerged });
  assert.equal(pol.procurementType, 'MANUFACTURE');
  assert.equal(pol.leadTimeDays, 14);
  assert.equal(pol.trackingRule, 'SERIALIZED');

  const soMerged = mergeSalesGovernanceMeta('Payment 30 days', {
    subVoucherType: 'IBR_ORDER',
    incoterms: 'EXW',
    paymentTerms: '30D',
    shipVia: 'Road Transport',
    cpcCode: '',
    isIbrOrder: true,
    closeShortQty: 2,
    approvalState: 'PENDING_APPROVAL',
    approvedBy: '',
    approvedAt: '',
    rejectedReason: '',
    salesOrderRef: 'SO-1',
  });
  assert.equal(stripSalesGovernanceMeta(soMerged), 'Payment 30 days');
  const soGov = parseSalesGovernanceMeta({ docNo: 'SO-1', status: 'PENDING', termsAndConditions: soMerged });
  assert.equal(soGov.isIbrOrder, true);
  assert.equal(soGov.approvalState, 'PENDING_APPROVAL');
  assert.equal(soGov.closeShortQty, 2);

  const whMerged = mergeStoreWarehouseMeta('Note', {
    warehouseBucket: 'WIP',
    mrNo: 'MR/26-27/001',
    mivNo: 'MIV/26-27/001',
    receiverType: 'WIP',
    salesOrderRef: 'SO-1',
    mrpRef: 'MRP-1',
    scoNo: '',
    dcNo: '',
    grnScNo: '',
    testCertNo: 'TC-99',
    approvalState: 'APPROVED',
    approvedBy: 'Admin',
    approvedAt: '26-12-2026',
    rejectedReason: '',
  });
  const wh = parseStoreWarehouseMeta({ txnType: 'ISSUE', location: 'WIP', status: 'COMPLETED', grnType: '', acceptedQty: 5, qty: 5, lineItemsText: whMerged });
  assert.equal(wh.warehouseBucket, 'WIP');
  assert.equal(wh.mrNo, 'MR/26-27/001');
  assert.equal(wh.testCertNo, 'TC-99');

  const scoMerged = mergeOutsourceScoMeta('Machining job', {
    scoNo: 'SCO/26-27/001',
    sacCode: '998821',
    conversionFactor: 1,
    gstPercent: 18,
    includeCost: true,
    salesOrderRef: 'SO-1',
    mrpRef: 'MRP-1',
    dcNo: 'DC/26-27/001',
    grnScNo: 'GRNSC/26-27/001',
    processedQty: 8,
    unprocessedQty: 1,
    declaredScrapQty: 1,
    cutSampleQty: 0,
    approvalState: 'APPROVED',
    lotHeatNo: 'HT-101',
  });
  const sco = parseOutsourceScoMeta({ challanNo: 'DC/26-27/001', status: 'PARTIAL', remark: scoMerged, okQty: 8, wpReturnQty: 1 });
  assert.equal(sco.scoNo, 'SCO/26-27/001');
  assert.equal(sco.declaredScrapQty, 1);

  const plogMerged = mergeProcessLogMeta('Run 1', {
    startTime: '09:00',
    endTime: '11:30',
    wipHeatLot: 'HT-101',
    consumedMatCost: 4500,
    unitCostRollup: 450,
    selectedSerials: 'GV-01,GV-02',
    mrNo: 'MR-1',
    mivNo: 'MIV-1',
    qcDocNo: 'QC-1',
  });
  const plog = parseProcessLogMeta(plogMerged);
  assert.equal(plog.wipHeatLot, 'HT-101');
  assert.equal(plog.selectedSerials, 'GV-01,GV-02');

  const sf7Merged = mergeSf7Meta('Hydro pass', { sfCode: '1110000', warehouse: 'WIP', salesOrderRef: 'SO-1', mrpRef: 'MRP-1' });
  const sf7 = inferSf7FromSerial({ hydroResult: 'PASS', ndtStatus: 'PASS', finalResult: 'PENDING', mtcNo: '', packingNo: '', invoiceNo: '', dcNo: '', remark: sf7Merged });
  assert.equal(sf7.sfCode, '1110000');
  assert.equal(sf7.warehouse, 'WIP');

  const invMerged = mergeInvoiceGovernanceMeta('[]', {
    pickedSerials: ['GV-01', 'GV-02'],
    invoicePrefix: 'IBR/',
    salesOrderRef: 'SO-1',
    mrpRef: 'MRP-1',
    approvalState: 'PENDING_APPROVAL',
    approvedBy: '',
    approvedAt: '',
    rejectedReason: '',
    dossierChecklist: {
      irnOrDispatchReady: true,
      api598TestCert: true,
      materialMtcBook: true,
      ibrFormsAttached: true,
      packingEwayReady: false,
    },
  });
  const invGov = parseInvoiceGovernanceMeta({ packingCratesJson: invMerged, soOrPoNo: 'SO-1', status: 'UNPAID' });
  assert.deepEqual(invGov.pickedSerials, ['GV-01', 'GV-02']);
  assert.equal(invGov.invoicePrefix, 'IBR/');
  assert.equal(invGov.dossierChecklist.ibrFormsAttached, true);
});

test('Maker-Checker approval resolution defaults to Auto-Approve when strict mode is off', () => {
  const auto = resolveTransactionApproval({ strictMakerCheckerEnabled: false, operatorMode: 'MAKER', actorName: 'Raj', nowStamp: '26-12-2026' });
  assert.equal(auto.approvalState, 'APPROVED');
  const pending = resolveTransactionApproval({ strictMakerCheckerEnabled: true, operatorMode: 'MAKER', actorName: 'Raj', nowStamp: '26-12-2026' });
  assert.equal(pending.approvalState, 'PENDING_APPROVAL');
  const direct = resolveTransactionApproval({ strictMakerCheckerEnabled: true, operatorMode: 'APPROVER', actorName: 'Admin', nowStamp: '26-12-2026' });
  assert.equal(direct.approvalState, 'APPROVED');
});

test('SF7 bit helpers and GRN-SC 4-bucket math enforce strict balance checks', () => {
  assert.equal(sfCodeFromCompletedCount(4), '1111000');
  assert.equal(completedStagesFromSfCode('1111100'), 5);

  const ok = evaluateGrnScOffset({ sentQty: 10, alreadyReceivedQty: 2, processedQty: 5, unprocessedQty: 1, declaredScrapQty: 1, cutSampleQty: 1 });
  assert.equal(ok.ok, true);
  assert.equal(ok.totalAccountedQty, 8);
  assert.equal(ok.remainingDcAfterOffset, 0);

  const over = evaluateGrnScOffset({ sentQty: 10, alreadyReceivedQty: 4, processedQty: 5, unprocessedQty: 2, declaredScrapQty: 0, cutSampleQty: 0 });
  assert.equal(over.ok, false);
});

test('Dual enterprise demo bundle feeds BOM tree, MRP run, 7-warehouse ledger, SO buckets, and 360 traceability', () => {
  const bundle = buildDualEnterpriseDemoBundle('26-27', 'Test Admin');
  const items = bundle.items.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const boms = bundle.boms.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const salesDocs = bundle.salesDocs.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const purchaseDocs = bundle.purchaseDocs.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const storeTxns = bundle.storeTxns.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const challans = bundle.outsourceChallans.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const prcs = bundle.prcs.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const serials = bundle.serials.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const qcRecords = bundle.qcRecords.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));
  const qaRecords = bundle.qaRecords.map((e) => ({ id: e.docId, memberUids: [], createdBy: 'u', ...e.data }));

  // Multi-level BOM tree
  const tree = buildMultiLevelBomTree({
    rootItemName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
    rootQty: 4,
    items,
    bomDefinitions: boms,
  });
  assert.ok(tree.children.length > 0);
  assert.equal(tree.isCycle, false);

  // Backward MRP run & round-trip serialization
  const demandLines = loadMrpDemandLines(salesDocs, '31-03-2027');
  const mrpRun = executeBackwardMrpRun({
    mrpNo: 'MRP/26-27/TEST',
    unitName: 'GVPL Unit 1',
    runDate: '26-12-2026',
    cutOffDate: '31-03-2027',
    demandLines,
    items,
    bomDefinitions: boms,
    purchaseDocs,
    storeTxns,
  });
  const mrpDoc = serializeMrpRunToBomRecord(mrpRun);
  assert.equal(mrpDoc.drawingRev, 'MRP_RUN');
  const parsedBack = parseMrpRunFromBomRecord({ id: 'm1', memberUids: [], createdBy: 'u', ...mrpDoc });
  assert.equal(parsedBack?.mrpNo, 'MRP/26-27/TEST');

  // 7-warehouse ledger conservation
  const ledger = computeSevenWarehouseLedger({
    items,
    storeTxns,
    prcOrders: prcs,
    outsourceChallans: challans,
    valveSerials: serials,
    financeVouchers: [],
  });
  assert.ok(ledger.rows.length > 0);

  // 5-bucket SO dispatch dashboard
  const buckets = computePendingSoDispatchBuckets({ salesDocs, financeVouchers: [], prcOrders: prcs, valveSerials: serials, qaRecords });
  assert.ok(buckets.length >= 2);

  // 360 traceability explorer
  const sampleSerial = serials[0];
  const dossier = build360TraceabilityDossier({
    rawQuery: sampleSerial.serialNo,
    salesDocs,
    purchaseDocs,
    storeTxns,
    prcOrders: prcs,
    processLogs: [],
    outsourceChallans: challans,
    qcRecords,
    qaComplianceRecords: qaRecords,
    valveSerials: serials,
    dispatchRecords: [],
    financeVouchers: [],
    ibrMtcs: [],
    ibrLogs: [],
  });
  assert.equal(dossier.matchedType, 'SERIAL');
  assert.ok(dossier.fgAndDispatchSection.serials.length >= 1);

  // Stage gate check
  const gate = evaluateSerialStageGate({ serial: sampleSerial, targetStageBitIndex: 5, salesDocs, qcRecords, qaRecords });
  assert.ok(typeof gate.allowed === 'boolean');
});

test('Backward MRP does not double-count fully received approved PO as open PO supply', () => {
  const mrp = executeBackwardMrpRun({
    mrpNo: 'MRP/26-27/NO-DBL',
    unitName: 'GVPL Unit 1',
    runDate: '01-04-2026',
    cutOffDate: '30-04-2026',
    demandLines: [
      {
        soId: 'so1',
        soNo: 'SO/26-27/099',
        soDate: '01-04-2026',
        customerName: 'Alpha Valves',
        deliveryDate: '30-04-2026',
        isIbrOrder: false,
        itemName: 'Test Gate Valve',
        qty: 5,
        selected: true,
      },
    ],
    items: [
      {
        id: 'fg1',
        itemType: 'FINISHED_GOOD',
        itemCode: 'FG-1',
        itemName: 'Test Gate Valve',
        uom: 'NOS',
        price: 500,
        stockQty: 0,
        minStockQty: 0,
        memberUids: [],
        createdBy: 'u1',
      } as never,
    ],
    bomDefinitions: [],
    purchaseDocs: [
      {
        id: 'po_done',
        docType: 'PO',
        docNo: 'PO/26-27/099',
        itemName: 'Test Gate Valve',
        orderQty: 10,
        receiveQty: 10,
        pendingQty: 0,
        status: 'APPROVED',
        lineItemsText: JSON.stringify([{ id: 'ln1', itemName: 'Test Gate Valve', qty: 10, receiveQty: 10, rate: 500 }]),
        memberUids: [],
        createdBy: 'u1',
      } as never,
    ],
    storeTxns: [],
  });
  assert.equal(mrp.plannedLines[0].openPoQty, 0);
  assert.equal(mrp.plannedLines[0].netShortageQty, 5);
});
