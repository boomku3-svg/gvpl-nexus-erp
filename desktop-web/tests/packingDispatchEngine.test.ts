import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildChallanPrefillFromPacking,
  buildChallanPrefillFromSoRemaining,
  computePackingSlipConsumption,
  findLinkedInvoiceForChallan,
  parseLogisticsMeta,
  recomputeChallanDeltaForLineChange,
  serializeBoxDetailsWithLogistics,
  stripLogisticsMeta,
  validateDispatchLogisticsMeta,
  type DispatchLogisticsMeta,
} from '../src/lib/packingDispatchEngine';
import { evaluateDeliveryChallanGate, evaluatePackingGate } from '../src/lib/erpValidation';
import { parseChallanBatches, serializeSalesLines, type SalesLineItem } from '../src/lib/salesHelpers';
import {
  buildSalesRbacCapabilities,
  validateDispatchDelete,
  validateDispatchSave,
} from '../src/lib/salesValidation';
import type {
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  PrcRecord,
  QcRecord,
  SalesDocRecord,
} from '../src/types/erp';

function makeLine(overrides: Partial<SalesLineItem> = {}): SalesLineItem {
  return {
    itemId: 'fg_1',
    itemCode: 'FG-GV-25',
    itemName: 'Gate Valve 25MM',
    partDrgNo: 'DRG-25',
    materialGrade: 'A105',
    hsnCode: '84818030',
    uom: 'NOS',
    fgWeightKg: 2.5,
    annualVol: 0,
    moqQty: 1,
    qty: 20,
    price: 1200,
    toolCost: 0,
    discPercent: 0,
    gstPercent: 18,
    revisionNo: '00',
    drawingReceipt: 'YES',
    deliveryDate: '2026-07-15',
    remark: '',
    ...overrides,
  };
}

function makeSo(lines: SalesLineItem[], overrides: Partial<SalesDocRecord> = {}): SalesDocRecord {
  return {
    id: 'so_1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/101',
    docDate: '2026-06-10',
    revNo: '00',
    customerName: 'Titan Flow Controls',
    customerGstin: '24AABCT1234E1Z5',
    currency: 'INR',
    gstType: 'LOCAL',
    refNo: 'PO-901',
    refDate: '2026-06-09',
    deliveryDate: '2026-07-15',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'FEASIBLE',
    status: 'APPROVED',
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
    ...overrides,
  };
}

const fgItem: ItemRecord = {
  id: 'fg_1',
  itemType: 'FINISH_GOODS',
  itemCode: 'FG-GV-25',
  itemName: 'Gate Valve 25MM',
  category: 'Gate Valve',
  uom: 'NOS',
  stockQty: 40,
  weightKg: 2.5,
  price: 1200,
  gstPercent: 18,
} as ItemRecord;

const fgItem2: ItemRecord = {
  id: 'fg_2',
  itemType: 'FINISH_GOODS',
  itemCode: 'FG-BV-15',
  itemName: 'Ball Valve 15MM',
  category: 'Ball Valve',
  uom: 'NOS',
  stockQty: 25,
  weightKg: 1.5,
  price: 800,
  gstPercent: 18,
} as ItemRecord;

const qcPass1: QcRecord = {
  id: 'qc_1',
  qcModule: 'FINAL_INSPECTION',
  testCategory: 'FINAL_INSPECTION',
  reportNo: 'FQ/26-27/11',
  productName: 'Gate Valve 25MM',
  acceptedQty: 40,
  inspectedQty: 40,
  result: 'PASS',
} as QcRecord;

const prc1: PrcRecord = {
  id: 'prc_1',
  prcNo: 'PRC/26-27/51',
  soNo: 'SO/26-27/101',
  productName: 'Gate Valve 25MM',
  qty: 30,
  completedQty: 30,
  batchNo: 'B-2651',
  status: 'COMPLETED',
} as PrcRecord;

const prc2: PrcRecord = {
  id: 'prc_2',
  prcNo: 'PRC/26-27/52',
  soNo: 'SO/26-27/101',
  productName: 'Ball Valve 15MM',
  qty: 20,
  completedQty: 20,
  batchNo: 'B-2652',
  status: 'COMPLETED',
} as PrcRecord;

test('partial and multi-challan Packing->DC conversion returns remaining qty, proportional boxes/weights, and blocks over-dispatch', () => {
  const so = makeSo([makeLine({ qty: 25 })]);
  const packing: DispatchRecord = {
    id: 'pk_1',
    recordType: 'PACKING',
    dispatchNo: 'PP/26-27/10',
    dispatchDate: '2026-06-20',
    soNo: 'SO/26-27/101',
    prcNo: 'PRC/26-27/51',
    customerName: 'Titan Flow Controls',
    productName: 'Gate Valve 25MM',
    qtyPerBox: 5,
    boxCount: 4,
    totalQty: 20,
    netWeightKg: 50,
    grossWeightKg: 54,
    batchDetailsJson: JSON.stringify([{ batchNo: 'B-2651', currentStock: 30, packingQty: 20 }]),
    status: 'PACKED',
    remark: '',
  } as DispatchRecord;

  const dc1: DispatchRecord = {
    id: 'dc_1',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/10',
    dispatchDate: '2026-06-21',
    soNo: 'SO/26-27/101',
    prcNo: 'PRC/26-27/51',
    customerName: 'Titan Flow Controls',
    productName: 'Gate Valve 25MM',
    totalQty: 12,
    itemsJson: serializeSalesLines([makeLine({ qty: 12 })]),
    batchDetailsJson: JSON.stringify([{ location: 'FG Store', batchNo: 'B-2651', stock: 20, boxQty: 12 }]),
    boxDetailsText: serializeBoxDetailsWithLogistics('Wooden Crate 1-3', { packingNo: 'PP/26-27/10' }),
    status: 'DISPATCHED',
    remark: 'From Packing PP/26-27/10',
  } as DispatchRecord;

  const cancelledDc: DispatchRecord = {
    ...dc1,
    id: 'dc_c',
    dispatchNo: 'DC/26-27/10-X',
    totalQty: 8,
    itemsJson: serializeSalesLines([makeLine({ qty: 8 })]),
    status: 'CANCELLED',
  } as DispatchRecord;

  const consumption = computePackingSlipConsumption(packing, [packing, dc1, cancelledDc]);
  assert.equal(consumption.packedQty, 20);
  assert.equal(consumption.dispatchedQty, 12);
  assert.equal(consumption.remainingQty, 8);
  assert.deepEqual(consumption.linkedChallanNos, ['DC/26-27/10']);

  const { prefill } = buildChallanPrefillFromPacking({
    packing,
    allDispatches: [packing, dc1, cancelledDc],
    allSalesDocs: [so],
    items: [fgItem],
    prcs: [prc1],
  });
  assert.equal(prefill.totalQty, 8);
  assert.equal(prefill.boxCount, 2); // ceil(8 / 5)
  assert.equal(prefill.netWeightKg, 20); // 50 * (8/20)
  assert.equal(prefill.grossWeightKg, 21.6); // 54 * (8/20)
  const dc2Batches = parseChallanBatches(prefill.batchDetailsJson);
  assert.equal(dc2Batches.length, 1);
  assert.equal(dc2Batches[0].batchNo, 'B-2651');
  assert.equal(dc2Batches[0].boxQty, 8);

  // Over-dispatch above remaining 8 NOS on Packing PP/26-27/10 must be blocked
  const overDc = {
    ...prefill,
    id: '',
    dispatchNo: 'DC/26-27/11',
    dispatchDate: '2026-06-22',
    totalQty: 9,
    itemsJson: serializeSalesLines([makeLine({ qty: 9 })]),
    batchDetailsJson: JSON.stringify([{ location: 'FG Store', batchNo: 'B-2651', stock: 18, boxQty: 9 }]),
  } as DispatchRecord;

  const res = validateDispatchSave({
    dsp: overDc,
    existingDispatches: [packing, dc1],
    allSalesDocs: [so],
    items: [fgItem],
    prcs: [prc1],
    qcRecords: [qcPass1],
  });
  assert.equal(res.valid, false);
  assert.ok(res.errors.some((e) => e.includes('exceeds remaining Packing Slip PP/26-27/10 balance')));
});

test('SO remaining-qty prefill skips fulfilled lines, allocates real PRC/FG batches, and blocks synthetic SO-* batches', () => {
  const so = makeSo([
    makeLine({ itemName: 'Gate Valve 25MM', qty: 10 }),
    makeLine({ itemId: 'fg_2', itemCode: 'FG-BV-15', itemName: 'Ball Valve 15MM', qty: 12 }),
  ]);

  const prevDc: DispatchRecord = {
    id: 'dc_prev',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/21',
    soNo: 'SO/26-27/101',
    customerName: 'Titan Flow Controls',
    productName: 'Gate Valve 25MM',
    totalQty: 10,
    itemsJson: serializeSalesLines([makeLine({ itemName: 'Gate Valve 25MM', qty: 10 })]),
    batchDetailsJson: JSON.stringify([{ location: 'FG Store', batchNo: 'B-2651', stock: 30, boxQty: 10 }]),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const plan = buildChallanPrefillFromSoRemaining({
    so,
    dispatches: [prevDc],
    items: [fgItem, fgItem2],
    prcs: [prc1, prc2],
  });

  assert.equal(plan.skippedCount, 1);
  assert.equal(plan.lines.length, 1);
  assert.equal(plan.lines[0].itemName, 'Ball Valve 15MM');
  assert.equal(plan.remainingTotalQty, 12);
  assert.equal(plan.batches.length, 1);
  assert.equal(plan.batches[0].batchNo, 'B-2652');
  assert.equal(plan.batches[0].boxQty, 12);
  assert.equal(plan.batches.some((b) => b.batchNo.toUpperCase().startsWith('SO-')), false);

  const syntheticGateErrors = evaluateDeliveryChallanGate({
    dcLines: [{ itemName: 'Gate Valve 25MM', qty: 5 }],
    items: [fgItem],
    qcRecords: [qcPass1],
    dispatches: [],
    prcs: [prc1],
    dcBatches: [{ location: 'FG Store', batchNo: 'SO-SO/26-27/101', stock: 10, boxQty: 5 }],
  });
  assert.ok(syntheticGateErrors.some((e) => e.includes('synthetic SO placeholder')));
});

test('exhausted PRC batches block packing and batch over-allocation even when stale fgItem.stockQty > 0', () => {
  const staleFg = { ...fgItem, stockQty: 99 } as ItemRecord;
  const fullPack: DispatchRecord = {
    id: 'pk_full',
    recordType: 'PACKING',
    dispatchNo: 'PP/26-27/30',
    soNo: 'SO/26-27/101',
    prcNo: 'PRC/26-27/51',
    productName: 'Gate Valve 25MM',
    totalQty: 30,
    batchDetailsJson: JSON.stringify([{ batchNo: 'B-2651', currentStock: 30, packingQty: 30 }]),
    status: 'PACKED',
  } as DispatchRecord;

  const packErr = evaluatePackingGate({
    productName: 'Gate Valve 25MM',
    packingQty: 5,
    batches: [{ batchNo: 'B-2651', currentStock: 30, packingQty: 5 }],
    items: [staleFg],
    prcs: [prc1],
    qcRecords: [qcPass1],
    dispatches: [fullPack],
  });
  assert.ok(packErr && packErr.includes('0 unpacked'));

  const priorDc: DispatchRecord = {
    id: 'dc_b1',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/31',
    soNo: 'SO/26-27/101',
    productName: 'Gate Valve 25MM',
    totalQty: 25,
    itemsJson: serializeSalesLines([makeLine({ qty: 25 })]),
    batchDetailsJson: JSON.stringify([{ location: 'FG Store', batchNo: 'B-2651', stock: 30, boxQty: 25 }]),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const dcErrors = evaluateDeliveryChallanGate({
    dcLines: [{ itemName: 'Gate Valve 25MM', qty: 10 }],
    items: [staleFg],
    qcRecords: [qcPass1],
    dispatches: [priorDc],
    prcs: [prc1],
    dcBatches: [{ location: 'FG Store', batchNo: 'B-2651', stock: 30, boxQty: 10 }],
  });
  assert.ok(dcErrors.some((e) => e.includes('exceeds remaining PRC completed qty (5)')));
});

test('logistics validation enforces 12-digit E-Way Bill, >=10 digit phone, POD date order, DELIVERED proof, and gross >= net weight', () => {
  const badMeta: DispatchLogisticsMeta = {
    packingNo: 'PP/26-27/1',
    ewayBillNo: '12345',
    lrDate: '2026-06-20',
    driverPhone: '98765',
    podStatus: 'DELIVERED',
    podDate: '2026-06-18',
    receivedBy: '',
  };
  const metaErrors = validateDispatchLogisticsMeta(badMeta, '2026-06-20');
  assert.ok(metaErrors.some((e) => e.includes('12-digit')));
  assert.ok(metaErrors.some((e) => e.includes('at least 10 digits')));
  assert.ok(metaErrors.some((e) => e.includes('cannot be before Dispatch Date')));

  const missingProof = validateDispatchLogisticsMeta(
    {
      packingNo: '',
      ewayBillNo: '123456789012',
      lrDate: '2026-06-20',
      driverPhone: '9876543210',
      podStatus: 'DELIVERED',
      podDate: '',
      receivedBy: '',
    },
    '2026-06-20'
  );
  assert.ok(missingProof.some((e) => e.includes('POD Date or Receiver Name')));

  const grossLessThanNet = validateDispatchSave({
    dsp: {
      id: '',
      recordType: 'DELIVERY_CHALLAN',
      dispatchNo: 'DC/26-27/40',
      dispatchDate: '2026-06-20',
      customerName: 'Titan Flow Controls',
      productName: 'Gate Valve 25MM',
      totalQty: 5,
      netWeightKg: 25,
      grossWeightKg: 20,
      itemsJson: serializeSalesLines([makeLine({ qty: 5 })]),
      status: 'READY',
    } as DispatchRecord,
    existingDispatches: [],
    allSalesDocs: [],
    items: [fgItem],
    prcs: [prc1],
    qcRecords: [qcPass1],
  });
  assert.equal(grossLessThanNet.valid, false);
  assert.ok(grossLessThanNet.errors.some((e) => e.includes('Gross Weight')));
});

test('POD DELIVERED and billed Challan locks block non-Admin edits/deletes and allow Admin override', () => {
  const so = makeSo([makeLine({ qty: 20 })]);
  const nonAdmin = buildSalesRbacCapabilities({
    isAdmin: false,
    canWriteSales: true,
    canModifySales: true,
    canDeleteSales: true,
  });
  const admin = buildSalesRbacCapabilities({
    isAdmin: true,
    canWriteSales: false,
    canModifySales: false,
    canDeleteSales: false,
  });

  const podDeliveredDc: DispatchRecord = {
    id: 'dc_pod',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/50',
    dispatchDate: '2026-06-20',
    soNo: 'SO/26-27/101',
    customerName: 'Titan Flow Controls',
    productName: 'Gate Valve 25MM',
    totalQty: 5,
    itemsJson: serializeSalesLines([makeLine({ qty: 5 })]),
    boxDetailsText: serializeBoxDetailsWithLogistics('Box 1', {
      podStatus: 'DELIVERED',
      podDate: '2026-06-22',
      receivedBy: 'R. Mehta',
    }),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const billedDc: DispatchRecord = {
    id: 'dc_inv',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/51',
    dispatchDate: '2026-06-20',
    soNo: 'SO/26-27/101',
    customerName: 'Titan Flow Controls',
    productName: 'Gate Valve 25MM',
    totalQty: 5,
    invoiceNo: 'INV/26-27/009',
    itemsJson: serializeSalesLines([makeLine({ qty: 5 })]),
    status: 'READY',
  } as DispatchRecord;

  const invVoucher: FinanceVoucherRecord = {
    id: 'v_1',
    voucherType: 'SALES_INVOICE',
    voucherNo: 'INV/26-27/009',
    refDocNo: 'DC/26-27/51',
    status: 'POSTED',
  } as FinanceVoucherRecord;

  assert.equal(
    validateDispatchSave({
      dsp: podDeliveredDc,
      previousDispatch: podDeliveredDc,
      existingDispatches: [podDeliveredDc],
      allSalesDocs: [so],
      items: [fgItem],
      prcs: [prc1],
      qcRecords: [qcPass1],
      rbac: nonAdmin,
    }).valid,
    false
  );
  assert.equal(
    validateDispatchSave({
      dsp: podDeliveredDc,
      previousDispatch: podDeliveredDc,
      existingDispatches: [podDeliveredDc],
      allSalesDocs: [so],
      items: [fgItem],
      prcs: [prc1],
      qcRecords: [qcPass1],
      rbac: admin,
    }).valid,
    true
  );

  assert.equal(
    validateDispatchSave({
      dsp: billedDc,
      previousDispatch: billedDc,
      existingDispatches: [billedDc],
      allSalesDocs: [so],
      items: [fgItem],
      prcs: [prc1],
      qcRecords: [qcPass1],
      rbac: nonAdmin,
      financeVouchers: [invVoucher],
    }).valid,
    false
  );
  assert.equal(
    validateDispatchDelete({
      dsp: billedDc,
      existingDispatches: [billedDc],
      rbac: nonAdmin,
      financeVouchers: [invVoucher],
    }).valid,
    false
  );
  assert.equal(
    validateDispatchDelete({
      dsp: billedDc,
      existingDispatches: [billedDc],
      rbac: admin,
      financeVouchers: [invVoucher],
    }).valid,
    true
  );
});

test('boxDetailsText logistics serialization obeys 1450 char cap and findLinkedInvoiceForChallan ignores cancelled invoices', () => {
  const longNotes = 'Crate note '.repeat(220);
  const encoded = serializeBoxDetailsWithLogistics(longNotes, {
    packingNo: 'PP/26-27/99',
    ewayBillNo: '123456789012',
    lrDate: '2026-06-21',
    driverPhone: '9876543210',
    podStatus: 'DELIVERED',
    podDate: '2026-06-22',
    receivedBy: 'Store Receiver',
  });
  assert.ok(encoded.length <= 1450);

  const parsed = parseLogisticsMeta(encoded);
  assert.equal(parsed.packingNo, 'PP/26-27/99');
  assert.equal(parsed.ewayBillNo, '123456789012');
  assert.equal(parsed.lrDate, '2026-06-21');
  assert.equal(parsed.driverPhone, '9876543210');
  assert.equal(parsed.podStatus, 'DELIVERED');
  assert.equal(parsed.podDate, '2026-06-22');
  assert.equal(parsed.receivedBy, 'Store Receiver');
  assert.equal(stripLogisticsMeta(encoded).includes('[LOGISTICS_JSON]'), false);

  const dc = { id: 'dc_x', dispatchNo: 'DC/26-27/77', invoiceNo: '' } as DispatchRecord;
  const cancelledInv = {
    id: 'v_c',
    voucherType: 'SALES_INVOICE',
    voucherNo: 'INV/26-27/077',
    refDocNo: 'DC/26-27/77',
    status: 'CANCELLED',
  } as FinanceVoucherRecord;
  const activeInv = {
    ...cancelledInv,
    id: 'v_a',
    voucherNo: 'INV/26-27/078',
    status: 'POSTED',
  } as FinanceVoucherRecord;

  assert.equal(findLinkedInvoiceForChallan(dc, [cancelledInv]), null);
  assert.equal(findLinkedInvoiceForChallan(dc, [cancelledInv, activeInv])?.voucherNo, 'INV/26-27/078');
});

test('Challan prefill uses item.weightKg -> SO fgWeightKg -> 0 and no fabricated box qty when workbench is absent', () => {
  const soLineZeroItemWt = makeLine({ itemName: 'Zero Item Wt Valve', itemCode: 'ZV-1', fgWeightKg: 4.2, qty: 10 });
  const itemWithZeroWt = {
    ...fgItem,
    id: 'fg_zero_wt',
    itemCode: 'ZV-1',
    itemName: 'Zero Item Wt Valve',
    packingType: '',
    weightKg: 0,
  } as ItemRecord;
  const so = makeSo([soLineZeroItemWt], { docNo: 'SO/26-27/999' });
  const planFromSoWt = buildChallanPrefillFromSoRemaining({
    so,
    dispatches: [],
    items: [itemWithZeroWt],
    prcs: [],
  });
  assert.equal(planFromSoWt.netWeightKg, 42);
  assert.equal(planFromSoWt.qtyPerBox, 0);
  assert.equal(planFromSoWt.packingStandard, '');

  const soZeroBoth = makeSo([makeLine({ itemName: 'Zero Both Valve', itemCode: 'ZBV-1', fgWeightKg: 0, qty: 10 })], {
    docNo: 'SO/26-27/998',
  });
  const planZeroBoth = buildChallanPrefillFromSoRemaining({
    so: soZeroBoth,
    dispatches: [],
    items: [{ ...itemWithZeroWt, id: 'fg_zero_both', itemCode: 'ZBV-1', itemName: 'Zero Both Valve', weightKg: 0 } as ItemRecord],
    prcs: [],
  });
  assert.equal(planZeroBoth.netWeightKg, 0);
});

test('recomputeChallanDeltaForLineChange recalculates only changed line and preserves user-typed boxes, weights, and batches', () => {
  const item2: ItemRecord = {
    ...fgItem,
    id: 'fg_2',
    itemCode: 'FG-BV-15',
    itemName: 'Ball Valve 15MM',
    weightKg: 1.5,
  };
  const prc2: PrcRecord = {
    ...prc1,
    id: 'prc_2',
    prcNo: 'PRC/26-27/2',
    batchNo: 'B-2652',
    productName: 'Ball Valve 15MM',
    qty: 20,
    completedQty: 20,
  };
  const line1Old = makeLine({ itemName: 'Gate Valve 25MM', qty: 10, fgWeightKg: 2.5 });
  const line2 = makeLine({ itemId: 'fg_2', itemCode: 'FG-BV-15', itemName: 'Ball Valve 15MM', qty: 5, fgWeightKg: 1.5 });
  const line1New = { ...line1Old, qty: 14 };
  const currentBatches = [
    { location: 'FG Store', batchNo: 'B-2651', stock: 20, boxQty: 9 },
    { location: 'FG Store', batchNo: 'B-2652', stock: 20, boxQty: 3 },
  ];

  const preservedManual = recomputeChallanDeltaForLineChange({
    previousLines: [line1Old, line2],
    nextLines: [line1New, line2],
    oldLine: line1Old,
    newLine: line1New,
    currentBoxCount: 9,
    currentNetWeightKg: 88.5,
    currentGrossWeightKg: 99,
    currentPackingStandard: 'BOX',
    currentPackingMaterial: 'Box',
    currentQtyPerBox: 5,
    currentBatches,
    manualBoxes: true,
    manualNetWeight: true,
    manualGrossWeight: true,
    manualBatchKeys: new Set(['b-2651']),
    items: [fgItem, item2],
    prcs: [prc1, prc2],
    dispatches: [],
  });
  assert.equal(preservedManual.boxCount, 9);
  assert.equal(preservedManual.netWeightKg, 88.5);
  assert.equal(preservedManual.grossWeightKg, 99);
  assert.equal(preservedManual.batches.find((b) => b.batchNo === 'B-2651')?.boxQty, 9);
  assert.equal(preservedManual.batches.find((b) => b.batchNo === 'B-2652')?.boxQty, 3);

  const autoDelta = recomputeChallanDeltaForLineChange({
    previousLines: [line1Old, line2],
    nextLines: [line1New, line2],
    oldLine: line1Old,
    newLine: line1New,
    currentBoxCount: 4,
    currentNetWeightKg: 32.5,
    currentGrossWeightKg: 35.7,
    currentPackingStandard: 'BOX',
    currentPackingMaterial: 'Box',
    currentQtyPerBox: 5,
    currentBatches,
    manualBoxes: false,
    manualNetWeight: false,
    manualGrossWeight: false,
    manualBatchKeys: new Set(),
    items: [fgItem, item2],
    prcs: [prc1, prc2],
    dispatches: [],
  });
  assert.equal(autoDelta.netWeightKg, 42.5);
  assert.equal(autoDelta.batches.find((b) => b.batchNo === 'B-2651')?.boxQty, 14);
  assert.equal(autoDelta.batches.find((b) => b.batchNo === 'B-2652')?.boxQty, 3);
});

