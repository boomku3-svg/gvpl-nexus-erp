import test from 'node:test';
import assert from 'node:assert/strict';

import {
  defaultLedgerGroupForPartyType,
  resolvePartyTaxDefaults,
  validateBreakdownWithinLimit,
  validateDeliveryChallanAgainstSo,
  validateGrnAgainstPo,
  validateSingleQtyWithinCap,
} from '../src/lib/erpValidation';
import { computeExpectedStockByItem } from '../src/lib/itemCountersSync';
import { scanErpHealth } from '../src/lib/erpDiagnostics';
import { authenticGvplParties } from '../src/data/gvplCatalogs';
import type {
  DispatchRecord,
  ItemRecord,
  PartyRecord,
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

