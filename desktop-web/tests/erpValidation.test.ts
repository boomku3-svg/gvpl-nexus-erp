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
import { authenticGvplParties } from '../src/data/gvplCatalogs';
import type { PartyRecord, PurchaseDocRecord, SalesDocRecord } from '../src/types/erp';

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
