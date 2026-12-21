import test from 'node:test';
import assert from 'node:assert/strict';

import {
  computeUnpackedPrcBatches,
  defaultLedgerGroupForPartyType,
  evaluateDeliveryChallanGate,
  evaluatePackingGate,
  resolvePartyTaxDefaults,
  validateBreakdownWithinLimit,
  validateDeliveryChallanAgainstSo,
  validateGrnAgainstPo,
  validateSingleQtyWithinCap,
} from '../src/lib/erpValidation';
import { computeMrpRows, computeOrderDemandRows } from '../src/data/productionCatalog';
import { computeExpectedItemCounters, computeExpectedStockByItem } from '../src/lib/itemCountersSync';
import { scanErpHealth } from '../src/lib/erpDiagnostics';
import { authenticGvplParties } from '../src/data/gvplCatalogs';
import type {
  DispatchRecord,
  ItemRecord,
  PartyRecord,
  PrcRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../src/types/erp';

test('ERP strict breakdown validation blocks 5000 OK + 100 Rej + 200 Short on 500 GRN', () => {
  const over = validateBreakdownWithinLimit(
    [
      { label: 'OK Qty', value: 5000 },
      { label: 'Rejected Qty', value: 100 },
      { label: 'Short Qty', value: 200 },
    ],
    500,
    'GRN Qty'
  );
  assert.equal(over.valid, false);
  assert.match(over.error || '', /exceeds GRN Qty \(500\)/);

  const negative = validateBreakdownWithinLimit([{ label: 'OK Qty', value: -5 }], 500);
  assert.equal(negative.valid, false);
  assert.match(negative.error || '', /negative/i);

  const zero = validateBreakdownWithinLimit(
    [
      { label: 'OK Qty', value: 0 },
      { label: 'Rejected Qty', value: 0 },
    ],
    500
  );
  assert.equal(zero.valid, false);

  const valid = validateBreakdownWithinLimit(
    [
      { label: 'OK Qty', value: 470 },
      { label: 'Rejected Qty', value: 20 },
      { label: 'Short Qty', value: 10 },
    ],
    500
  );
  assert.equal(valid.valid, true);
  assert.equal(valid.error, null);
  assert.equal(valid.sum, 500);
  assert.equal(valid.remaining, 0);
});

test('ERP single-quantity, PO GRN cap, and SO Delivery Challan cap reject over-receipt and over-dispatch', () => {
  assert.ok(validateSingleQtyWithinCap(0, 100));
  assert.ok(validateSingleQtyWithinCap(101, 100));
  assert.equal(validateSingleQtyWithinCap(100, 100), null);

  const po = {
    id: 'po-1',
    docNo: 'PO/26-27/1',
    orderQty: 500,
    receiveQty: 200,
    pendingQty: 300,
    status: 'PARTIAL',
  } as PurchaseDocRecord;
  const poLines = [{ itemName: '25MM BODY A105', qty: 500, receiveQty: 200 }];
  assert.ok(validateGrnAgainstPo([{ itemName: '25MM BODY A105', qty: 350 }], po, poLines));
  assert.equal(validateGrnAgainstPo([{ itemName: '25MM BODY A105', qty: 300 }], po, poLines), null);

  const so = { id: 'so-1', docNo: 'SO/26-27/1', status: 'APPROVED' } as SalesDocRecord;
  const soLines = [{ itemName: '15MM GATE VALVE', qty: 100 }];
  assert.ok(
    validateDeliveryChallanAgainstSo([{ itemName: '15MM GATE VALVE', qty: 50 }], so, soLines, {
      '15mm gate valve': 60,
    })
  );
  assert.equal(
    validateDeliveryChallanAgainstSo([{ itemName: '15MM GATE VALVE', qty: 40 }], so, soLines, {
      '15mm gate valve': 60,
    }),
    null
  );
});

test('Account Master Party Settings resolves defaults and seeded parties use typo-free registration', () => {
  const vendor = {
    partyType: 'VENDOR',
    ledgerGroup: '',
    tdsApplicable: true,
    tdsPercent: 2,
    tcsApplicable: false,
    tcsPercent: 1,
  } as Partial<PartyRecord>;

  const defaults = resolvePartyTaxDefaults(vendor);
  assert.equal(defaults.ledgerGroup, 'Sundry Creditors');
  assert.equal(defaults.tdsApplicable, true);
  assert.equal(defaults.tdsPercent, 2);
  assert.equal(defaults.tcsApplicable, false);
  assert.equal(defaults.tcsPercent, 0);
  assert.equal(defaultLedgerGroupForPartyType('CUSTOMER'), 'Sundry Debtors');

  const seeded = authenticGvplParties();
  assert.ok(seeded.length > 0);
  for (const p of seeded) {
    assert.notEqual(p.registrationType, 'Registerd');
    assert.notEqual(p.registrationType, 'Un-Registerd');
  }
});

test('Authoritative stock ledger recalculation respects quarantine GRNs, FIR+DC, adjustments, and resets deleted phantom stock to 0', () => {
  const txns = [
    // Quarantined GRN (PENDING with 0 accepted) contributes 0 usable stock
    {
      id: 'grn-q',
      txnType: 'GRN',
      docNo: 'GRN/26-27/1',
      itemName: '15MM BODY A105',
      qty: 500,
      acceptedQty: 0,
      status: 'PENDING',
    },
    // Verified GRN contributes acceptedQty (480 out of 500)
    {
      id: 'grn-v',
      txnType: 'GRN',
      docNo: 'GRN/26-27/2',
      itemName: '15MM BODY A105',
      qty: 500,
      acceptedQty: 480,
      status: 'VERIFIED',
    },
    // Issue 100 with 20 returned -> -80
    {
      id: 'iss-1',
      txnType: 'RM_ISSUE',
      docNo: 'ISS/26-27/1',
      itemName: '15MM BODY A105',
      qty: 100,
      returnQty: 20,
      status: 'COMPLETED',
    },
    // Stock adjustment +10
    {
      id: 'adj-1',
      txnType: 'STOCK_ADJUSTMENT',
      docNo: 'ADJ/26-27/1',
      itemName: '15MM BODY A105',
      qty: 10,
      status: 'COMPLETED',
    },
  ] as StoreTxnRecord[];

  const qcs = [
    {
      id: 'fir-1',
      qcModule: 'FINAL_INSPECTION',
      testCategory: 'FINAL_INSPECTION',
      subStatus: 'COMPLETED',
      productName: '15MM GATE VALVE',
      acceptedQty: 25,
    },
  ] as QcRecord[];

  const dcs = [
    {
      id: 'dc-1',
      recordType: 'DELIVERY_CHALLAN',
      status: 'DISPATCHED',
      productName: '15MM GATE VALVE',
      totalQty: 10,
    },
  ] as DispatchRecord[];

  const stockMap = computeExpectedStockByItem(txns, qcs, dcs);
  assert.equal(stockMap.get('15mm body a105'), 410);
  assert.equal(stockMap.get('15mm gate valve'), 15);

  // When all store entries are deleted, diagnostics flags stale phantom stock (e.g. 1081 NOS) and resets to 0
  const emptyLedgerMap = computeExpectedStockByItem([], [], []);
  assert.equal(emptyLedgerMap.get('15mm body a105') ?? 0, 0);

  const items = [
    {
      id: 'item-phantom',
      itemCode: 'RM-1081',
      itemName: '25MM ROUND BAR',
      uom: 'NOS',
      stockQty: 1081,
    },
  ] as ItemRecord[];

  const issues = scanErpHealth({
    items,
    parties: [],
    configMasters: [],
    purchaseDocs: [],
    storeTxns: [],
    prcOrders: [],
    outsourceChallans: [],
    qcRecords: [],
    salesDocs: [],
    dispatchRecords: [],
  });

  const drift = issues.find((i) => i.id === 'stock-drift-item-phantom');
  assert.ok(drift);
  assert.equal(drift.autoFixable, true);
  assert.equal(drift.patches[0].fields.stockQty, 0);
});

test('Packing and Delivery Challan gates block reusing packed PRC batches and missing stock or Final QC PASS', () => {
  const fgName = '15MM GATE VALVE 800# A-105';
  const fgItem = {
    id: 'fg-1',
    itemCode: 'FG-15GV',
    itemName: fgName,
    itemType: 'FINISH_GOODS',
    stockQty: 0,
    demandQty: 25,
  } as ItemRecord;
  const prc = {
    id: 'prc-1',
    prcNo: 'PRC/26-27/1',
    batchNo: 'B-2601',
    productName: fgName,
    qty: 25,
    completedQty: 25,
    status: 'COMPLETED',
  } as PrcRecord;
  const qcPass = {
    id: 'qc-1',
    qcModule: 'FINAL_INSPECTION',
    testCategory: 'FINAL_INSPECTION',
    result: 'PASS',
    productName: fgName,
    acceptedQty: 25,
    inspectedQty: 25,
  } as QcRecord;
  const existingPacking = {
    id: 'pk-1',
    recordType: 'PACKING',
    dispatchNo: 'PK/26-27/1',
    soNo: 'SO/26-27/1',
    prcNo: 'PRC/26-27/1',
    productName: fgName,
    totalQty: 25,
    batchDetailsJson: JSON.stringify([{ batchNo: 'B-2601', currentStock: 25, packingQty: 25 }]),
    status: 'PACKED',
  } as DispatchRecord;
  const existingDc = {
    id: 'dc-1',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/1',
    soNo: 'SO/26-27/1',
    prcNo: 'PRC/26-27/1',
    productName: fgName,
    totalQty: 25,
    itemsJson: JSON.stringify([{ itemName: fgName, qty: 25 }]),
    batchDetailsJson: JSON.stringify([{ batchNo: 'B-2601', boxQty: 25 }]),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const dispatches = [existingPacking, existingDc];
  const unpacked = computeUnpackedPrcBatches(fgName, [fgItem], [prc], dispatches);
  assert.equal(unpacked.length, 0);

  const packErr = evaluatePackingGate({
    productName: fgName,
    packingQty: 10,
    batches: [{ batchNo: 'B-2601', currentStock: 25, packingQty: 10 }],
    items: [fgItem],
    prcs: [prc],
    qcRecords: [qcPass],
    dispatches,
  });
  assert.ok(packErr);
  assert.match(packErr || '', /0 unpacked/i);

  const dcErrors = evaluateDeliveryChallanGate({
    dcLines: [{ itemName: fgName, qty: 10 }],
    items: [fgItem],
    qcRecords: [qcPass],
    dispatches,
  });
  assert.ok(dcErrors.some((e) => e.includes('Stock Gate Blocked')));
  assert.ok(dcErrors.some((e) => e.includes('QC Gate Blocked')));
});

test('Editing an existing Delivery Challan credits back previous qty and does not self-block', () => {
  const fgName = '15MM GATE VALVE 800# A-105';
  const fgItem = {
    id: 'fg-1',
    itemCode: 'FG-15GV',
    itemName: fgName,
    itemType: 'FINISH_GOODS',
    stockQty: 0,
  } as ItemRecord;
  const qcPass = {
    id: 'qc-1',
    qcModule: 'HYDRO_NDT',
    testCategory: 'HYDRO_PNEUMATIC',
    result: 'PASS',
    productName: fgName,
    acceptedQty: 25,
    inspectedQty: 25,
  } as QcRecord;
  const existingDc = {
    id: 'dc-1',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/1',
    soNo: 'SO/26-27/1',
    productName: fgName,
    totalQty: 25,
    itemsJson: JSON.stringify([{ itemName: fgName, qty: 25 }]),
    status: 'DISPATCHED',
  } as DispatchRecord;

  const dcErrors = evaluateDeliveryChallanGate({
    dcLines: [{ itemName: fgName, qty: 25 }],
    items: [fgItem],
    qcRecords: [qcPass],
    dispatches: [existingDc],
    excludeDispatchId: 'dc-1',
  });
  assert.deepEqual(dcErrors, []);
});

test('MRP zeros completed Sales Order demand and deducts packed PRC qty, while keeping pending SO demand accurate', () => {
  const fgName = '15MM GATE VALVE 800# A-105';
  const bodyName = '15MM BODY 800# A-105';
  const studName = 'M10 STUD BOLT B7';

  const items = [
    {
      id: 'fg-1',
      itemCode: 'FG-15GV',
      itemName: fgName,
      itemType: 'FINISH_GOODS',
      stockQty: 0,
      demandQty: 25, // stale cached demand must be ignored
      bomSummary: `${bodyName}::1\n${studName}::4`,
    },
    { id: 'rm-body', itemCode: 'RM-BODY', itemName: bodyName, itemType: 'RAW_MATERIAL', stockQty: 0 },
    { id: 'rm-stud', itemCode: 'RM-STUD', itemName: studName, itemType: 'RAW_MATERIAL', stockQty: 0 },
  ] as ItemRecord[];

  const openPrc = {
    id: 'prc-1',
    prcNo: 'PRC/26-27/1',
    batchNo: 'B-2601',
    productName: fgName,
    qty: 25,
    completedQty: 0,
    status: 'IN_PROGRESS',
  } as PrcRecord;

  const completedSalesDocs = [
    {
      id: 'so-1',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/1',
      status: 'COMPLETED',
      itemsJson: JSON.stringify([{ itemName: fgName, qty: 25 }]),
    },
    {
      id: 'so-2',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/2',
      status: 'COMPLETED',
      itemsJson: JSON.stringify([{ itemName: fgName, qty: 10 }]),
    },
  ] as SalesDocRecord[];

  const packing = {
    id: 'pk-1',
    recordType: 'PACKING',
    dispatchNo: 'PK/26-27/1',
    prcNo: 'PRC/26-27/1',
    productName: fgName,
    totalQty: 25,
    batchDetailsJson: JSON.stringify([{ batchNo: 'B-2601', currentStock: 25, packingQty: 25 }]),
    status: 'PACKED',
  } as DispatchRecord;

  const completedRows = computeMrpRows(items, [openPrc], [], [], {
    salesDocs: completedSalesDocs,
    dispatches: [packing],
  });
  const bodyDone = completedRows.find((r) => r.itemName === bodyName);
  const studDone = completedRows.find((r) => r.itemName === studName);
  assert.equal(bodyDone?.demand, 0);
  assert.equal(bodyDone?.netShortage, 0);
  assert.equal(studDone?.demand, 0);
  assert.equal(studDone?.netShortage, 0);

  const pendingSo = [
    {
      id: 'so-3',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/3',
      status: 'PENDING',
      itemsJson: JSON.stringify([{ itemName: fgName, qty: 10 }]),
    },
  ] as SalesDocRecord[];

  const pendingRows = computeMrpRows(items, [], [], [], {
    salesDocs: pendingSo,
    dispatches: [],
  });
  const bodyPending = pendingRows.find((r) => r.itemName === bodyName);
  const studPending = pendingRows.find((r) => r.itemName === studName);
  assert.equal(bodyPending?.demand, 10);
  assert.equal(bodyPending?.netShortage, 10);
  assert.equal(studPending?.demand, 40);
  assert.equal(studPending?.netShortage, 40);
});

test('Sales Order lifecycle (add, edit, cancel/short-close/complete, delete) immediately updates Item Master, Order Demand, and MRP', () => {
  const fgName = '25MM GATE VALVE 800# A-105';
  const bodyName = '25MM BODY 800# A-105';
  const studName = 'M12 STUD BOLT B7';

  // Intentionally carry stale cached demandQty = 99 to prove live recalculation never gets stuck
  const items = [
    {
      id: 'fg-25',
      itemCode: 'FG-25GV',
      itemName: fgName,
      itemType: 'FINISH_GOODS',
      stockQty: 0,
      minStockQty: 0,
      demandQty: 99,
      bomSummary: `${bodyName}::1\n${studName}::4`,
    },
    { id: 'rm-b25', itemCode: 'RM-B25', itemName: bodyName, itemType: 'RAW_MATERIAL', stockQty: 0, minStockQty: 0, demandQty: 0 },
    { id: 'rm-s25', itemCode: 'RM-S25', itemName: studName, itemType: 'RAW_MATERIAL', stockQty: 0, minStockQty: 0, demandQty: 0 },
  ] as ItemRecord[];

  const evaluateAll = (salesDocs: SalesDocRecord[]) => {
    const counters = computeExpectedItemCounters({
      items,
      purchaseDocs: [],
      prcOrders: [],
      qcRecords: [],
      salesDocs,
      dispatchRecords: [],
      storeTxns: [],
    });
    const orderDemand = computeOrderDemandRows(items, [], { salesDocs, dispatches: [] });
    const mrp = computeMrpRows(items, [], [], [], { salesDocs, dispatches: [] });
    return {
      fgCounterDemand: counters.get('fg-25')?.demandQty ?? -1,
      fgOrderDemand: orderDemand.find((r) => r.id === 'fg-25')?.totalDemand ?? -1,
      fgMrpDemand: mrp.find((r) => r.id === 'fg-25')?.demand ?? -1,
      bodyMrpDemand: mrp.find((r) => r.id === 'rm-b25')?.demand ?? -1,
      studMrpDemand: mrp.find((r) => r.id === 'rm-s25')?.demand ?? -1,
      fgShortage: orderDemand.find((r) => r.id === 'fg-25')?.shortageQty ?? -1,
    };
  };

  // 1. Add pending Sales Order for 10 NOS
  const added = evaluateAll([
    {
      id: 'so-life',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/10',
      status: 'PENDING',
      itemsJson: JSON.stringify([{ itemName: fgName, qty: 10 }]),
    } as SalesDocRecord,
  ]);
  assert.deepEqual(added, {
    fgCounterDemand: 10,
    fgOrderDemand: 10,
    fgMrpDemand: 10,
    bodyMrpDemand: 10,
    studMrpDemand: 40,
    fgShortage: 10,
  });

  // 2. Edit Sales Order qty down to 4 NOS
  const edited = evaluateAll([
    {
      id: 'so-life',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/10',
      status: 'APPROVED',
      itemsJson: JSON.stringify([{ itemName: fgName, qty: 4 }]),
    } as SalesDocRecord,
  ]);
  assert.deepEqual(edited, {
    fgCounterDemand: 4,
    fgOrderDemand: 4,
    fgMrpDemand: 4,
    bodyMrpDemand: 4,
    studMrpDemand: 16,
    fgShortage: 4,
  });

  // 3. Status change to CANCELLED, SHORT_CLOSED, or COMPLETED drops demand to 0
  for (const closedStatus of ['CANCELLED', 'SHORT_CLOSED', 'COMPLETED'] as const) {
    const closed = evaluateAll([
      {
        id: 'so-life',
        docType: 'SALES_ORDER',
        docNo: 'SO/26-27/10',
        status: closedStatus,
        itemsJson: JSON.stringify([{ itemName: fgName, qty: 4 }]),
      } as SalesDocRecord,
    ]);
    assert.deepEqual(closed, {
      fgCounterDemand: 0,
      fgOrderDemand: 0,
      fgMrpDemand: 0,
      bodyMrpDemand: 0,
      studMrpDemand: 0,
      fgShortage: 0,
    });
  }

  // 4. Delete Sales Order -> immediate 0 demand everywhere even with stale cached demandQty = 99
  const deleted = evaluateAll([]);
  assert.deepEqual(deleted, {
    fgCounterDemand: 0,
    fgOrderDemand: 0,
    fgMrpDemand: 0,
    bodyMrpDemand: 0,
    studMrpDemand: 0,
    fgShortage: 0,
  });
});


