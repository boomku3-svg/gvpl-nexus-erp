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
  validatePayloadFieldSizes,
  validateSingleQtyWithinCap,
} from '../src/lib/erpValidation';
import { computeMrpRows, computeOrderDemandRows } from '../src/data/productionCatalog';
import { serializePurchaseLineItems } from '../src/data/purchaseCatalog';
import { computeExpectedItemCounters, computeExpectedStockByItem } from '../src/lib/itemCountersSync';
import { scanErpHealth } from '../src/lib/erpDiagnostics';
import { effectiveQcModule } from '../src/lib/qualityHelpers';
import { computeSalesDocTotals } from '../src/lib/salesHelpers';
import { executeConfirmedAgentAction, type AiActionContextBridge } from '../src/lib/aiActionExecutor';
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

test('effectiveQcModule routes FINAL_INSPECTION and HYDRO_PNEUMATIC accurately even from legacy catch-all modules', () => {
  assert.equal(
    effectiveQcModule({ qcModule: 'LINE_QC', testCategory: 'FINAL_INSPECTION' } as QcRecord),
    'FINAL_INSPECTION'
  );
  assert.equal(
    effectiveQcModule({ qcModule: 'HYDRO_NDT', testCategory: 'FINAL_INSPECTION' } as QcRecord),
    'FINAL_INSPECTION'
  );
  assert.equal(
    effectiveQcModule({ qcModule: 'LINE_QC', testCategory: 'HYDROSTATIC_TEST' } as QcRecord),
    'HYDRO_NDT'
  );
  assert.equal(
    effectiveQcModule({ qcModule: '', testCategory: 'INWARD_QC' } as QcRecord),
    'INWARD_QC'
  );
});

test('AI LOG_QC_INSPECTION enforces strict stock caps, normalizes Firestore testCategory, defaults inspector, and sets dynamic tab CTA', async () => {
  const saved: Array<Record<string, unknown>> = [];
  const bridge: AiActionContextBridge = {
    financialYear: '2026-27',
    canWrite: true,
    isAdmin: true,
    activeUserName: 'Ku Boom',
    canWriteModule: () => true,
    setDestination: () => undefined,
    setItemSubSection: () => undefined,
    setPurchaseSubSection: () => undefined,
    setStoreSubSection: () => undefined,
    setProductionSubSection: () => undefined,
    setQualitySubSection: () => undefined,
    setSalesSubSection: () => undefined,
    setFinancialYear: () => undefined,
    setThemeMode: () => undefined,
    setAutoFixOpen: () => undefined,
    setAgentDraftAction: () => undefined,
    saveRecord: async (_col, _id, payload) => {
      saved.push(payload);
      return 'qc-new-1';
    },
    sendTeamMessage: async () => ({ ok: true }),
    adjustItemStock: async () => undefined,
    items: [
      {
        id: 'it-bolt',
        itemName: '15/20MM GGC HEX BOLT B7',
        itemCode: 'BOLT-B7',
        itemType: 'CONSUMABLE',
        uom: 'NOS',
        minStockQty: 50,
        stockQty: 100,
        hsnCode: '7318',
        materialGrade: 'ASTM A193 B7',
      },
    ],
    storeTxns: [],
    prcOrders: [],
    notify: () => undefined,
  };

  // Hard-block 10000 when available stock is 100
  const blocked = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', label: 'Log QC', payload: {} },
    { productName: '15/20MM GGC HEX BOLT B7', inspectedQty: 10000, acceptedQty: 10000, rejectedQty: 0, testCategory: 'FINAL_INSPECTION' },
    bridge
  );
  assert.equal(blocked.ok, false);
  assert.match(blocked.message, /100 NOS/);
  assert.equal(saved.length, 0);

  // Hard-block mismatched accepted + rejected != inspected
  const mismatch = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', label: 'Log QC', payload: {} },
    { productName: '15/20MM GGC HEX BOLT B7', inspectedQty: 50, acceptedQty: 40, rejectedQty: 5, testCategory: 'FINAL_INSPECTION' },
    bridge
  );
  assert.equal(mismatch.ok, false);
  assert.equal(saved.length, 0);

  // Valid FINAL_INSPECTION saves with activeUserName inspector & exact jumpSubSection + ctaLabel
  const okRes = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', label: 'Log QC', payload: {} },
    { productName: '15/20MM GGC HEX BOLT B7', inspectedQty: 100, acceptedQty: 100, rejectedQty: 0, testCategory: 'FINAL_INSPECTION' },
    bridge
  );
  assert.equal(okRes.ok, true);
  assert.equal(okRes.jumpSubSection, 'FINAL_INSPECTION');
  assert.equal(okRes.ctaLabel, 'Open Quality - Final Inspection');
  assert.equal(saved[0].inspectorName, 'Ku Boom');
  assert.equal(saved[0].qcModule, 'FINAL_INSPECTION');

  // Legacy HYDROSTATIC_TEST normalizes strictly to Firestore allowlist HYDRO_PNEUMATIC
  const hydroRes = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', label: 'Log Hydro', payload: {} },
    { productName: '15/20MM GGC HEX BOLT B7', inspectedQty: 20, acceptedQty: 20, rejectedQty: 0, testCategory: 'HYDROSTATIC_TEST' },
    bridge
  );
  assert.equal(hydroRes.ok, true);
  assert.equal(saved[1].testCategory, 'HYDRO_PNEUMATIC');
  assert.equal(saved[1].qcModule, 'HYDRO_NDT');
});

test('Packing QC Gate accepts Inward QC PASS for bought-out CONSUMABLE items while keeping Final/Hydro QC mandatory for FINISH_GOODS', () => {
  const bolt = {
    id: 'it-bolt',
    itemCode: 'BOLT-B7',
    itemName: '15/20MM GGC HEX BOLT B7',
    itemType: 'CONSUMABLE',
    stockQty: 100,
    uom: 'NOS',
  } as ItemRecord;
  const fg = {
    id: 'it-fg',
    itemCode: 'FG-15GV',
    itemName: '15MM GATE VALVE',
    itemType: 'FINISH_GOODS',
    stockQty: 10,
    uom: 'NOS',
  } as ItemRecord;
  const inwardPassBolt = {
    id: 'qc-iqc',
    qcModule: 'INWARD_QC',
    testCategory: 'INWARD_QC',
    productName: bolt.itemName,
    inspectedQty: 100,
    acceptedQty: 100,
    result: 'PASS',
  } as QcRecord;
  const inwardPassFg = {
    id: 'qc-iqc-fg',
    qcModule: 'INWARD_QC',
    testCategory: 'INWARD_QC',
    productName: fg.itemName,
    inspectedQty: 10,
    acceptedQty: 10,
    result: 'PASS',
  } as QcRecord;

  assert.equal(
    evaluatePackingGate({
      productName: bolt.itemName,
      packingQty: 50,
      batches: [{ batchNo: 'FG-BOLT-B7', currentStock: 100, packingQty: 50 }],
      items: [bolt, fg],
      prcs: [],
      qcRecords: [inwardPassBolt],
      dispatches: [],
    }),
    null
  );

  const fgErr = evaluatePackingGate({
    productName: fg.itemName,
    packingQty: 5,
    batches: [{ batchNo: 'FG-FG-15GV', currentStock: 10, packingQty: 5 }],
    items: [bolt, fg],
    prcs: [],
    qcRecords: [inwardPassFg],
    dispatches: [],
  });
  assert.ok(fgErr && /Final Inspection/i.test(fgErr));
});

test('MRP sums direct Open SO demand and exploded BOM child demand additively with negative netBalance and breakdown, and Sales totals match GST math', () => {
  const bolt = {
    id: 'c-bolt',
    itemCode: 'BOLT-B7',
    itemName: '15/20MM GGC HEX BOLT B7',
    itemType: 'CONSUMABLE',
    uom: 'NOS',
    stockQty: 100,
    minStockQty: 0,
  } as ItemRecord;
  const valve = {
    id: 'p-valve',
    itemCode: 'V-15',
    itemName: '15MM GATE VALVE',
    itemType: 'FINISH_GOODS',
    uom: 'NOS',
    stockQty: 0,
    minStockQty: 0,
    bomSummary: JSON.stringify([{ itemName: bolt.itemName, qty: 4 }]),
  } as ItemRecord;
  const salesDocs = [
    {
      id: 'so-1',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/1',
      status: 'OPEN',
      gstType: 'LOCAL',
      netAmount: 2000, // stale legacy value without GST/round-off
      itemsJson: JSON.stringify([{ itemName: bolt.itemName, qty: 200, price: 8, discPercent: 0, gstPercent: 18 }]),
    },
    {
      id: 'so-2',
      docType: 'SALES_ORDER',
      docNo: 'SO/26-27/2',
      status: 'OPEN',
      itemsJson: JSON.stringify([{ itemName: valve.itemName, qty: 100, price: 500, discPercent: 0, gstPercent: 18 }]),
    },
  ] as SalesDocRecord[];

  const rows = computeMrpRows([bolt, valve], [], [], [], { salesDocs, dispatches: [] });
  const boltRow = rows.find((r) => r.itemName === bolt.itemName)!;
  // Direct SO demand = 200 + BOM explosion (100 valves * 4) = 400 -> Total 600; Stock 100 -> netBalance -500, netShortage 500
  assert.equal(boltRow.directDemand, 200);
  assert.equal(boltRow.bomDemand, 400);
  assert.equal(boltRow.demand, 600);
  assert.equal(boltRow.netBalance, -500);
  assert.equal(boltRow.netShortage, 500);
  assert.equal(boltRow.demandBreakdown.length, 2);

  // Canonical Sales Order total recomputes 200 * 8 = 1600 + 18% GST (288) = 1888.00 (never stale 2000.00)
  assert.equal(computeSalesDocTotals(salesDocs[0]).netAmount, 1888);
});

test('JSON serializers preserve valid JSON and validatePayloadFieldSizes rejects oversized JSON or images cleanly', () => {
  const hugeLines = Array.from({ length: 250 }, (_, idx) => ({
    id: `ln_${idx + 1}`,
    itemCode: `RM-${idx + 1}`,
    itemType: 'Raw Material',
    itemName: `Custom Stainless Steel Valve Body Component Number ${idx + 1}`,
    hsnCode: '8481',
    materialGrade: 'CF8M',
    uom: 'NOS',
    qty: 10,
    receiveQty: 0,
    rate: 250,
    discountPercent: 0,
    gstPercent: 18,
    deliveryDate: '2026-07-01',
    remark: 'Material heat certification required per EN 10204 3.1 batch',
  }));
  const fullJson = serializePurchaseLineItems(hugeLines);
  assert.ok(fullJson.length > 16000);
  assert.doesNotThrow(() => JSON.parse(fullJson));

  const poErr = validatePayloadFieldSizes('purchase_orders', { lineItemsText: fullJson });
  assert.ok(poErr && /too large/i.test(poErr));

  const prcErr = validatePayloadFieldSizes('prcs', { requiredMaterialsJson: 'x'.repeat(24001) });
  assert.ok(prcErr && /too large/i.test(prcErr));

  const qaErr = validatePayloadFieldSizes('qa_compliance_records', {
    photoProofDataUrl: 'data:image/jpeg;base64,' + 'A'.repeat(150000),
  });
  assert.ok(qaErr && /too large/i.test(qaErr));
});



