import assert from 'node:assert/strict';
import test from 'node:test';
import { collectionToModuleKey } from '../src/data/userMasterCatalog';
import { validateDeliveryChallanAgainstSo } from '../src/lib/erpValidation';
import { evaluateSalesFeasibility } from '../src/lib/salesFeasibilityEngine';
import {
  buildOrderMonitorLines,
  calculateSalesTaxSummary,
  parseAnyDate,
  parseSalesLines,
  serializeSalesLines,
  type SalesLineItem,
} from '../src/lib/salesHelpers';
import {
  buildSalesRbacCapabilities,
  computeSalesDueStatus,
  nextCrmDocNo,
  validateConversionEligibility,
  validateCrmServiceDelete,
  validateCrmServiceSave,
  validateDispatchDelete,
  validateDispatchSave,
  validateSalesDocDelete,
  validateSalesDocSave,
  validateSalesLines,
} from '../src/lib/salesValidation';
import type { CrmServiceRecord, DispatchRecord, ItemRecord, PrcRecord, QcRecord, SalesDocRecord } from '../src/types/erp';

function makeLine(overrides: Partial<SalesLineItem> = {}): SalesLineItem {
  return {
    itemId: '',
    itemCode: '',
    itemName: 'Needle Valve 1/2" NPT',
    partDrgNo: '',
    materialGrade: '',
    hsnCode: '84818030',
    uom: 'NOS',
    fgWeightKg: 0,
    annualVol: 0,
    moqQty: 0,
    qty: 10,
    price: 500,
    toolCost: 0,
    discPercent: 0,
    gstPercent: 18,
    revisionNo: '00',
    drawingReceipt: 'YES',
    deliveryDate: '2026-07-01',
    remark: '',
    ...overrides,
  };
}

function makeSalesDoc(overrides: Partial<SalesDocRecord> & { lines?: SalesLineItem[] } = {}): SalesDocRecord {
  const lines = overrides.lines ?? [makeLine()];
  const { lines: _ignored, ...rest } = overrides;
  return {
    id: 'so_1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/1',
    docDate: '2026-06-15',
    revNo: '00',
    customerName: 'Apex Valves Ltd',
    customerGstin: '',
    currency: 'INR',
    gstType: 'LOCAL',
    refNo: '',
    refDate: '',
    deliveryDate: '2026-07-15',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'FEASIBLE',
    status: 'PENDING',
    itemsJson: serializeSalesLines(lines),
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
    createdBy: '',
    ...rest,
  };
}

function makeFgItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'fg_1',
    itemType: 'FINISH_GOODS',
    itemCode: 'FG-NV-05',
    itemName: 'Needle Valve 1/2" NPT',
    category: 'Needle Valve',
    uom: 'NOS',
    stockQty: 20,
    price: 500,
    ...overrides,
  } as ItemRecord;
}

function makeQcPass(overrides: Partial<QcRecord> = {}): QcRecord {
  return {
    id: 'qc_1',
    qcModule: 'FINAL_QC',
    reportNo: 'FQ/26-27/001',
    productName: 'Needle Valve 1/2" NPT',
    acceptedQty: 12,
    result: 'PASS',
    ...overrides,
  } as QcRecord;
}

function makePrc(overrides: Partial<PrcRecord> = {}): PrcRecord {
  return {
    id: 'prc_1',
    prcNo: 'PRC/26-27/1',
    soNo: 'SO/26-27/1',
    productName: 'Needle Valve 1/2" NPT',
    qty: 10,
    completedQty: 10,
    batchNo: 'B-001',
    status: 'COMPLETED',
    ...overrides,
  } as PrcRecord;
}

test('crm_and_service_records maps to Packing & Dispatch and RBAC enforces Admin override', () => {
  assert.equal(collectionToModuleKey('crm_and_service_records'), 'Packing & Dispatch');

  const operator = buildSalesRbacCapabilities({
    isAdmin: false,
    canWriteSales: true,
    canModifySales: true,
    canDeleteSales: false,
    canModifyNpd: true,
  });
  assert.equal(operator.canOverrideClosed, false);
  assert.equal(operator.canModifyNpd, true);

  const npdOnly = buildSalesRbacCapabilities({
    isAdmin: false,
    canWriteSales: false,
    canModifySales: false,
    canDeleteSales: false,
    canModifyNpd: true,
  });
  const enq = makeSalesDoc({ id: 'enq_1', docType: 'ENQUIRY', docNo: 'ENQ/26-27/1', status: 'PENDING' });
  assert.equal(
    validateSalesDocSave({ doc: enq, lines: [makeLine({ price: 0 })], existingDocs: [enq], previousDoc: enq, rbac: npdOnly }).valid,
    true
  );

  const closedSo = makeSalesDoc({ id: 'so_1', status: 'COMPLETED' });
  assert.equal(
    validateSalesDocSave({
      doc: { ...closedSo, status: 'PENDING' },
      lines: [makeLine()],
      existingDocs: [closedSo],
      previousDoc: closedSo,
      rbac: operator,
    }).valid,
    false
  );

  const admin = buildSalesRbacCapabilities({
    isAdmin: true,
    canWriteSales: false,
    canModifySales: false,
    canDeleteSales: false,
  });
  assert.equal(
    validateSalesDocSave({
      doc: { ...closedSo, status: 'PENDING' },
      lines: [makeLine()],
      existingDocs: [closedSo],
      previousDoc: closedSo,
      rbac: admin,
    }).valid,
    true
  );
});

test('sales validation blocks zero qty, bad rates/dates, duplicate conversions, and allows quote revisions', () => {
  assert.ok(validateSalesLines([makeLine({ qty: 0 })], 'SALES_ORDER').length > 0);
  assert.equal(validateSalesLines([makeLine({ price: 0 })], 'ENQUIRY').length, 0);
  assert.ok(validateSalesLines([makeLine({ price: 0 })], 'QUOTATION').length > 0);
  assert.ok(validateSalesLines([makeLine({ discPercent: 105 })], 'QUOTATION').length > 0);
  assert.ok(validateSalesLines([makeLine({ gstPercent: 32 })], 'QUOTATION').length > 0);
  assert.equal(parseAnyDate('31-02-2026'), null);

  assert.equal(
    validateSalesDocSave({
      doc: makeSalesDoc({ id: '', docDate: '2026-06-15', deliveryDate: '2026-06-10' }),
      lines: [makeLine()],
      existingDocs: [],
    }).valid,
    false
  );

  const existingQ = makeSalesDoc({
    id: 'sq_1',
    docType: 'QUOTATION',
    docNo: 'SQ/26-27/1',
    revNo: '00',
    sourceDocId: 'enq_1',
  });
  assert.equal(
    validateSalesDocSave({
      doc: makeSalesDoc({ id: '', docType: 'QUOTATION', docNo: 'SQ/26-27/1', revNo: '00' }),
      lines: [makeLine()],
      existingDocs: [existingQ],
    }).valid,
    false
  );
  assert.equal(
    validateSalesDocSave({
      doc: makeSalesDoc({ id: '', docType: 'QUOTATION', docNo: 'SQ/26-27/1', revNo: '01' }),
      lines: [makeLine()],
      existingDocs: [existingQ],
    }).valid,
    true
  );
  assert.equal(
    validateSalesDocSave({
      doc: makeSalesDoc({ id: '', docType: 'QUOTATION', docNo: 'SQ/26-27/2', sourceDocId: 'enq_1', sourceDocNo: 'ENQ/26-27/1' }),
      lines: [makeLine()],
      existingDocs: [existingQ],
    }).valid,
    false
  );

  const enq = makeSalesDoc({ id: 'enq_1', docType: 'ENQUIRY', docNo: 'ENQ/26-27/1', feasibleStatus: 'NOT_FEASIBLE' });
  assert.equal(validateConversionEligibility(enq, 'QUOTATION', []).valid, false);
  assert.equal(validateConversionEligibility({ ...enq, feasibleStatus: 'FEASIBLE' }, 'QUOTATION', [existingQ]).valid, false);
});

test('sales doc delete blocks downstream documents, dispatches, and active PRCs', () => {
  const enq = makeSalesDoc({ id: 'enq_1', docType: 'ENQUIRY', docNo: 'ENQ/26-27/1' });
  const quote = makeSalesDoc({ id: 'sq_1', docType: 'QUOTATION', docNo: 'SQ/26-27/1', sourceDocId: 'enq_1' });
  assert.equal(validateSalesDocDelete({ doc: enq, existingDocs: [enq, quote], dispatches: [], prcs: [] }).valid, false);

  const so = makeSalesDoc({ id: 'so_1', docType: 'SALES_ORDER', docNo: 'SO/26-27/1' });
  const dc = { id: 'dc_1', recordType: 'DELIVERY_CHALLAN', dispatchNo: 'DC/26-27/1', soNo: 'SO/26-27/1', status: 'DISPATCHED' } as DispatchRecord;
  assert.equal(validateSalesDocDelete({ doc: so, existingDocs: [so], dispatches: [dc], prcs: [] }).valid, false);
  assert.equal(
    validateSalesDocDelete({ doc: so, existingDocs: [so], dispatches: [], prcs: [makePrc({ status: 'IN_PROGRESS' })] }).valid,
    false
  );
});

test('packing and challan validation block over-pack, over-challan, batch mismatches, and linked delete', () => {
  const so = makeSalesDoc({ id: 'so_1', docNo: 'SO/26-27/1', lines: [makeLine({ qty: 10 })] });
  const fg = makeFgItem({ stockQty: 12 });
  const qc = makeQcPass();
  const prc = makePrc({ qty: 12, completedQty: 12 });

  const existingPack = {
    id: 'pk_1',
    recordType: 'PACKING',
    dispatchNo: 'PP/26-27/1',
    soNo: 'SO/26-27/1',
    customerName: 'Apex Valves Ltd',
    productName: fg.itemName,
    totalQty: 6,
    status: 'PACKED',
    remark: '',
  } as DispatchRecord;

  assert.equal(
    validateDispatchSave({
      dsp: { ...existingPack, id: '', dispatchNo: 'PP/26-27/2', totalQty: 5 },
      existingDispatches: [existingPack],
      allSalesDocs: [so],
      items: [fg],
      prcs: [prc],
      qcRecords: [qc],
    }).valid,
    false
  );

  assert.equal(
    validateDispatchSave({
      dsp: {
        ...existingPack,
        id: '',
        dispatchNo: 'PP/26-27/3',
        totalQty: 4,
        batchDetailsJson: JSON.stringify([{ location: 'FG', batchNo: 'B-001', currentStock: 12, packingQty: 3 }]),
      },
      existingDispatches: [existingPack],
      allSalesDocs: [so],
      items: [fg],
      prcs: [prc],
      qcRecords: [qc],
    }).valid,
    false
  );

  const linkedDc = {
    id: 'dc_1',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/1',
    soNo: 'SO/26-27/1',
    customerName: 'Apex Valves Ltd',
    productName: fg.itemName,
    totalQty: 6,
    itemsJson: serializeSalesLines([makeLine({ qty: 6 })]),
    status: 'READY',
    remark: 'From Packing PP/26-27/1',
  } as DispatchRecord;

  const nonAdmin = buildSalesRbacCapabilities({ isAdmin: false, canWriteSales: true, canModifySales: true, canDeleteSales: true });
  assert.equal(validateDispatchDelete({ dsp: existingPack, existingDispatches: [existingPack, linkedDc], rbac: nonAdmin }).valid, false);

  assert.equal(
    validateDispatchSave({
      dsp: { ...linkedDc, id: '', dispatchNo: 'DC/26-27/2', totalQty: 5, itemsJson: serializeSalesLines([makeLine({ qty: 5 })]), remark: '' },
      existingDispatches: [linkedDc],
      allSalesDocs: [so],
      items: [fg],
      prcs: [prc],
      qcRecords: [qc],
    }).valid,
    false
  );

  assert.equal(
    validateDispatchSave({
      dsp: {
        ...linkedDc,
        id: '',
        dispatchNo: 'DC/26-27/3',
        totalQty: 3,
        itemsJson: serializeSalesLines([makeLine({ qty: 3 })]),
        batchDetailsJson: JSON.stringify([{ location: 'FG', batchNo: 'B-001', stock: 2, boxQty: 3 }]),
        remark: '',
      },
      existingDispatches: [linkedDc],
      allSalesDocs: [so],
      items: [fg],
      prcs: [prc],
      qcRecords: [qc],
    }).valid,
    false
  );

  // Duplicate SO line aggregation in validateDeliveryChallanAgainstSo
  const aggSoLines = [makeLine({ itemName: 'Valve A', qty: 4 }), makeLine({ itemName: 'Valve A', qty: 6 })];
  assert.equal(
    validateDeliveryChallanAgainstSo([{ itemName: 'Valve A', qty: 5 }, { itemName: 'Valve A', qty: 5 }], so, aggSoLines, {}),
    null
  );
  assert.ok(
    validateDeliveryChallanAgainstSo([{ itemName: 'Valve A', qty: 6 }, { itemName: 'Valve A', qty: 5 }], so, aggSoLines, {})
  );
});

test('CRM and Warranty validation and FY doc sequence generation', () => {
  const existing = [
    { id: 'c1', recordType: 'CRM_FOLLOWUP', docNo: 'CRM/26-27/005', customerName: 'Apex', status: 'OPEN' },
    { id: 'w1', recordType: 'WARRANTY_SERVICE', docNo: 'WRN/26-27/002', customerName: 'Apex', status: 'CLOSED' },
  ] as CrmServiceRecord[];

  assert.equal(nextCrmDocNo('CRM_FOLLOWUP', '26-27', existing), 'CRM/26-27/006');
  assert.equal(nextCrmDocNo('WARRANTY_SERVICE', '26-27', existing), 'WRN/26-27/003');

  assert.equal(
    validateCrmServiceSave({
      rec: { id: '', recordType: 'CRM_FOLLOWUP', docNo: 'CRM/26-27/006', customerName: 'Apex', stage: 'LOST', lostReason: '', status: 'LOST' },
      existingRecords: existing,
    }).valid,
    false
  );

  assert.equal(
    validateCrmServiceSave({
      rec: {
        id: '',
        recordType: 'WARRANTY_SERVICE',
        docNo: 'WRN/26-27/003',
        customerName: 'Apex',
        warrantyStartDate: '2026-06-20',
        warrantyEndDate: '2026-06-10',
        serviceCost: 100,
      },
      existingRecords: existing,
    }).valid,
    false
  );

  const nonAdmin = buildSalesRbacCapabilities({ isAdmin: false, canWriteSales: true, canModifySales: true, canDeleteSales: true });
  assert.equal(validateCrmServiceDelete({ rec: existing[1], rbac: nonAdmin }).valid, false);
});

test('sales helpers preserve zero qty, clamp negative charges, compute due statuses, filter monitor lines, and deduct dispatched reservations', () => {
  const parsed = parseSalesLines(JSON.stringify([{ itemName: 'Ball Valve', qty: 0, price: 100 }]));
  assert.equal(parsed.length, 1);
  assert.equal(parsed[0].qty, 0);

  const tax = calculateSalesTaxSummary([makeLine({ qty: 1, price: 100, gstPercent: 18 })], -50, Number.NaN, 'LOCAL');
  assert.equal(tax.freightAmount, 0);
  assert.equal(tax.packingAmount, 0);
  assert.equal(tax.netAmount, 118);

  assert.equal(computeSalesDueStatus(-2, 5), 'OVERDUE');
  assert.equal(computeSalesDueStatus(0, 5), 'DUE_TODAY');
  assert.equal(computeSalesDueStatus(3, 5), 'UPCOMING');
  assert.equal(computeSalesDueStatus(-2, 0), 'NONE');

  const so = makeSalesDoc({ id: 'so_1', docNo: 'SO/26-27/1', lines: [makeLine({ itemName: 'Valve A', qty: 10 })] });
  const blankSoPrc = makePrc({ id: 'p_blank', soNo: '', productName: 'Valve A', qty: 7, completedQty: 0, status: 'IN_PROGRESS' });
  const cancelledDc = {
    id: 'dc_c',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/C',
    soNo: 'SO/26-27/1',
    productName: 'Valve A',
    totalQty: 4,
    itemsJson: serializeSalesLines([makeLine({ itemName: 'Valve A', qty: 4 })]),
    status: 'CANCELLED',
  } as DispatchRecord;
  const unrelatedDc = {
    id: 'dc_u',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/U',
    soNo: 'SO/26-27/1',
    productName: 'Other Valve',
    totalQty: 3,
    itemsJson: serializeSalesLines([makeLine({ itemName: 'Other Valve', qty: 3 })]),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const monitor = buildOrderMonitorLines([so], [makeFgItem({ itemName: 'Valve A', stockQty: 5 })], [blankSoPrc], [cancelledDc, unrelatedDc]);
  assert.equal(monitor.length, 1);
  assert.equal(monitor[0].wipQty, 0);
  assert.equal(monitor[0].dispatchQty, 0);
  assert.equal(monitor[0].pendingQty, 10);

  const otherSo = makeSalesDoc({ id: 'so_other', docNo: 'SO/26-27/9', lines: [makeLine({ itemName: 'Valve A', qty: 10 })] });
  const partialDc = {
    id: 'dc_p',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/9',
    soNo: 'SO/26-27/9',
    productName: 'Valve A',
    totalQty: 6,
    itemsJson: serializeSalesLines([makeLine({ itemName: 'Valve A', qty: 6 })]),
    status: 'DISPATCHED',
  } as DispatchRecord;
  const meta = {
    orderMode: 'STANDARD' as const,
    specialRequirements: [],
    customSpecNote: '',
    clientSuppliedItems: '',
    estMinDays: 0,
    estMaxDays: 0,
    estMinDate: '',
    estMaxDate: '',
  };
  const withoutDc = evaluateSalesFeasibility({
    lines: [makeLine({ itemName: 'Valve A', qty: 4 })],
    allItems: [makeFgItem({ itemName: 'Valve A', stockQty: 10 })],
    allSalesDocs: [otherSo],
    allPurchaseDocs: [],
    downtimeRecords: [],
    currentOrderId: '',
    meta,
    allDispatches: [],
  });
  const withDc = evaluateSalesFeasibility({
    lines: [makeLine({ itemName: 'Valve A', qty: 4 })],
    allItems: [makeFgItem({ itemName: 'Valve A', stockQty: 10 })],
    allSalesDocs: [otherSo],
    allPurchaseDocs: [],
    downtimeRecords: [],
    currentOrderId: '',
    meta,
    allDispatches: [partialDc],
  });
  assert.ok(withDc.components[0].freeStockQty > withoutDc.components[0].freeStockQty);
});

test('multiple revisions of one quotation cannot both become non-cancelled Sales Orders', () => {
  const quoteRev0 = makeSalesDoc({
    id: 'qt_rev0',
    docType: 'QUOTATION',
    docNo: 'QT/26-27/1',
    revNo: '00',
    status: 'COMPLETED',
  });
  const quoteRev1 = makeSalesDoc({
    id: 'qt_rev1',
    docType: 'QUOTATION',
    docNo: 'qt/26-27/1',
    revNo: '01',
    status: 'APPROVED',
  });
  const activeSoFromRev0 = makeSalesDoc({
    id: 'so_1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/1',
    sourceDocId: 'qt_rev0',
    sourceDocNo: 'QT/26-27/1',
    status: 'APPROVED',
  });

  const eligBlocked = validateConversionEligibility(
    quoteRev1,
    'SALES_ORDER',
    [quoteRev0, quoteRev1, activeSoFromRev0]
  );
  assert.equal(eligBlocked.valid, false);
  assert.match(eligBlocked.errors[0], /already converted/i);

  const saveBlocked = validateSalesDocSave({
    doc: {
      id: '',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/2',
      docDate: '2026-06-20',
      customerName: 'Apex Valves Ltd',
      sourceDocId: 'qt_rev1',
      sourceDocNo: 'QT/26-27/1',
      status: 'PENDING',
    },
    lines: [makeLine()],
    existingDocs: [quoteRev0, quoteRev1, activeSoFromRev0],
  });
  assert.equal(saveBlocked.valid, false);
  assert.match(saveBlocked.errors[0], /already converted/i);

  const cancelledSo = { ...activeSoFromRev0, status: 'CANCELLED' as const };
  const allowedAfterCancel = validateSalesDocSave({
    doc: {
      id: '',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/2',
      docDate: '2026-06-20',
      customerName: 'Apex Valves Ltd',
      sourceDocId: 'qt_rev1',
      sourceDocNo: 'QT/26-27/1',
      status: 'PENDING',
    },
    lines: [makeLine()],
    existingDocs: [quoteRev0, quoteRev1, cancelledSo],
  });
  assert.equal(allowedAfterCancel.valid, true);
});

test('evaluateSalesFeasibility deducts shared FG free stock cumulatively across multiple SO lines', () => {
  const meta = {
    orderMode: 'STANDARD' as const,
    specialRequirements: [],
    customSpecNote: '',
    clientSuppliedItems: '',
    estMinDays: 0,
    estMaxDays: 0,
    estMinDate: '',
    estMaxDate: '',
  };
  const sharedRes = evaluateSalesFeasibility({
    lines: [
      makeLine({ itemName: 'Needle Valve 1/2" NPT', qty: 6 }),
      makeLine({ itemName: 'Needle Valve 1/2" NPT', qty: 6 }),
    ],
    allItems: [makeFgItem({ itemName: 'Needle Valve 1/2" NPT', stockQty: 10 })],
    allSalesDocs: [],
    allPurchaseDocs: [],
    downtimeRecords: [],
    currentOrderId: '',
    meta,
    allDispatches: [],
  });
  assert.equal(sharedRes.components.length, 1);
  assert.equal(sharedRes.components[0].requiredQty, 12);
  assert.equal(sharedRes.components[0].freeStockQty, 10);
  assert.equal(sharedRes.components[0].shortageQty, 2);
  assert.equal(sharedRes.summaryBadge, 'FULL_PROCUREMENT');

  // With a child BOM on FG, line 1 consumes 6/10 FG stock leaving 4 for line 2, so only 2 units explode into RM demand
  const fgWithBom = makeFgItem({
    itemName: 'Needle Valve 1/2" NPT',
    stockQty: 10,
    bomSummary: 'SS316 Bar :: 2',
  });
  const rmChild: ItemRecord = {
    id: 'rm_1',
    itemType: 'RAW_MATERIAL',
    itemCode: 'RM-01',
    itemName: 'SS316 Bar',
    category: 'Round Bar',
    uom: 'KG',
    stockQty: 0,
    price: 300,
  } as ItemRecord;
  const bomShared = evaluateSalesFeasibility({
    lines: [
      makeLine({ itemName: 'Needle Valve 1/2" NPT', qty: 6 }),
      makeLine({ itemName: 'Needle Valve 1/2" NPT', qty: 6 }),
    ],
    allItems: [fgWithBom, rmChild],
    allSalesDocs: [],
    allPurchaseDocs: [],
    downtimeRecords: [],
    currentOrderId: '',
    meta,
    allDispatches: [],
  });
  const childRow = bomShared.components.find((c) => c.itemName === 'SS316 Bar');
  assert.ok(childRow);
  assert.equal(childRow.requiredQty, 4); // 2 valves to build * 2 KG/valve
});
