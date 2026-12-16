import test from 'node:test';
import assert from 'node:assert/strict';

import {
  matchDispatchIbrStatus,
  safeBool,
  safeInt,
  safeJsonArray,
  safeLower,
  safeNum,
  safeStr,
  sanitizeChallanDraft,
  sanitizeFirestoreDoc,
  sanitizePackingDraft,
  sanitizeSalesDocDraft,
} from '../src/lib/cloudSanitizer';
import {
  buildOrderMonitorLines,
  effectiveDispatchType,
  nextDispatchDocNo,
  parseSalesLines,
} from '../src/lib/salesHelpers';
import {
  canDeleteIbrMtc,
  canEditIbrMtc,
  matchIbrForOrderLine,
  parseIbrOrderSpec,
  validateIbrRelease,
} from '../src/lib/ibrEngine';
import { FIRESTORE_COLLECTIONS, type DispatchRecord, type IbrLogRecord, type IbrMtcRecord, type SalesDocRecord } from '../src/types/erp';

test('Delivery Challan IBR match never throws on missing/null orderNo or clientName', () => {
  const partialChallan = {
    id: 'dc-1',
    dispatchNo: 'DC/25-26/001',
    soNo: undefined,
    customerName: 'Apex Valves',
  } as Partial<DispatchRecord>;

  const malformedLogs = [
    { id: 'log-1', mtcId: 'm1', mtcNo: 'MTC-001', status: 'MTC SENT' }, // missing orderNo & clientName
    { id: 'log-2', mtcId: 'm2', mtcNo: 'MTC-002', orderNo: null as unknown as string, clientName: '   ' },
    { id: 'log-3', mtcId: 'm3', mtcNo: 'MTC-003', orderNo: 'SO/25-26/009', clientName: '  apex valves  ', status: 'INSPECTION OK' },
  ] as Array<Partial<IbrLogRecord>>;

  const malformedMtcs = [
    { id: 'm1', no: 'GVPL/IBR/01', custodyLocation: null as unknown as string },
    { id: 'm3', no: 'GVPL/IBR/03', custodyLocation: 'APEX VALVES ' },
  ] as Array<Partial<IbrMtcRecord>>;

  const { linkedLog, custodyMtc } = matchDispatchIbrStatus(partialChallan, malformedLogs, malformedMtcs);
  assert.equal(linkedLog?.mtcNo, 'MTC-003');
  assert.equal(custodyMtc?.no, 'GVPL/IBR/03');

  const nullResult = matchDispatchIbrStatus(null, malformedLogs, malformedMtcs);
  assert.equal(nullResult.linkedLog, undefined);
  assert.equal(nullResult.custodyMtc, undefined);
});

test('sanitizeFirestoreDoc cleans corrupted DISPATCHES, IBR_MTCS, IBR_LOGS, and PURCHASE_ORDERS records', () => {
  const badDispatch = sanitizeFirestoreDoc<DispatchRecord>(FIRESTORE_COLLECTIONS.DISPATCHES, 'dc-bad', {
    dispatchNo: null,
    boxCount: '7',
    totalQty: '12.5',
    itemsJson: '{broken json',
    batchDetailsJson: [{ batchNo: 'B1', boxQty: 2 }],
    memberUids: ['u1', 999, null],
  });
  assert.equal(badDispatch.hadFixes, true);
  assert.equal(badDispatch.doc.id, 'dc-bad');
  assert.equal(badDispatch.doc.boxCount, 7);
  assert.equal(badDispatch.doc.totalQty, 12.5);
  assert.equal(badDispatch.doc.itemsJson, '[]');
  assert.ok(badDispatch.doc.batchDetailsJson.startsWith('['));
  assert.deepEqual(badDispatch.doc.memberUids, ['u1']);

  const badMtc = sanitizeFirestoreDoc<IbrMtcRecord>(FIRESTORE_COLLECTIONS.IBR_MTCS, 'mtc-bad', {
    qty: '10',
    used: 'NaN',
    pinned: 'true',
    custodyLocation: undefined,
    remarksJson: 'not-json',
  });
  assert.equal(badMtc.hadFixes, true);
  assert.equal(badMtc.doc.qty, 10);
  assert.equal(badMtc.doc.used, 0);
  assert.equal(badMtc.doc.pinned, true);
  assert.equal(badMtc.doc.custodyLocation, 'OFFICE');
  assert.equal(badMtc.doc.remarksJson, '[]');

  const badLog = sanitizeFirestoreDoc<IbrLogRecord>(FIRESTORE_COLLECTIONS.IBR_LOGS, 'log-bad', {
    orderNo: null,
    clientName: undefined,
    qty: '3.5',
  });
  assert.equal(badLog.hadFixes, true);
  assert.equal(badLog.doc.orderNo, '');
  assert.equal(badLog.doc.clientName, '');
  assert.equal(badLog.doc.qty, 3.5);

  const legacyPo = sanitizeFirestoreDoc<Record<string, unknown>>(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, 'po-1', {
    docNo: 'PO/001',
    feasible: true,
    remarksJson: '[corrupt',
  });
  assert.equal(legacyPo.doc.feasible, 'YES');
  assert.equal(legacyPo.doc.remarksJson, '[]');
});

test('Draft sanitizers protect Delivery Challan, Packing, and Sales Doc forms from corrupted localStorage', () => {
  const fallbackChallan = {
    dispatchNo: 'DC/25-26/001',
    dispatchDate: '2026-01-01',
    customerName: '',
    customerGstin: '',
    soNo: '',
    poNo: '',
    poDate: '',
    transportName: 'CHAUDHARY PARCEL',
    vehicleNo: '',
    lrNo: '',
    boxCount: '1',
    shipTo: '',
    remark: '',
    status: 'DISPATCHED' as const,
    creditOverrideApproved: false,
    lines: [],
    batches: [],
  };
  const restored = sanitizeChallanDraft(
    {
      dispatchNo: 101,
      customerName: 'Thermax Ltd',
      status: 'INVALID_STATUS',
      lines: 'corrupt-string',
      batches: null,
    },
    fallbackChallan
  );
  assert.equal(restored.dispatchNo, '101');
  assert.equal(restored.customerName, 'Thermax Ltd');
  assert.equal(restored.status, 'DISPATCHED');
  assert.deepEqual(restored.lines, []);
  assert.deepEqual(restored.batches, []);

  const fallbackPack = {
    dispatchNo: 'PP/25-26/001',
    dispatchDate: '2026-01-01',
    prcNo: '',
    customerName: '',
    productName: '',
    totalQty: '0',
    boxCount: '1',
    qtyPerBox: '0',
    packingMaterial: 'Box',
    packingStandard: '',
    netWeightKg: '0',
    grossWeightKg: '0',
    status: 'PACKED' as const,
    remark: '',
  };
  const packOut = sanitizePackingDraft(['not-an-object'], fallbackPack);
  assert.equal(packOut.dispatchNo, 'PP/25-26/001');

  const fallbackDoc = {
    docNo: 'SO/25-26/001',
    docDate: '2026-01-01',
    revNo: '00',
    customerName: '',
    customerGstin: '',
    currency: 'INR',
    gstType: 'LOCAL' as const,
    refNo: '',
    refDate: '',
    deliveryDate: '',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'PENDING' as const,
    status: 'PENDING' as const,
    freightAmount: '0',
    packingAmount: '0',
    roundOffAmount: '0',
    termsAndConditions: '',
    remark: '',
    specialRequirements: [],
    customSpecNote: '',
    creditOverrideApproved: false,
    lines: [],
  };
  const docOut = sanitizeSalesDocDraft({ gstType: 'BAD', specialRequirements: 'bad' }, fallbackDoc);
  assert.equal(docOut.gstType, 'LOCAL');
  assert.deepEqual(docOut.specialRequirements, []);
});

test('Sales helpers handle malformed itemsJson, pre-parsed arrays, and monitor order matching safely', () => {
  assert.deepEqual(parseSalesLines('{bad json'), []);
  const fromArray = parseSalesLines([{ itemName: '15mm Gate Valve 800#', qty: 4, price: 250 }]);
  assert.equal(fromArray.length, 1);
  assert.equal(fromArray[0].qty, 4);

  assert.equal(effectiveDispatchType({ dispatchNo: 'PP/25-26/002' }), 'PACKING');
  assert.equal(effectiveDispatchType(undefined), 'DELIVERY_CHALLAN');
  assert.equal(nextDispatchDocNo('DC', '25-26', []), 'DC/25-26/1');

  const orders: SalesDocRecord[] = [
    {
      id: 'so-1',
      docType: 'SALES_ORDER',
      docNo: 'SO/25-26/010',
      docDate: '2026-01-05',
      revNo: '00',
      customerName: 'BHEL',
      customerGstin: '',
      currency: 'INR',
      gstType: 'INTERSTATE',
      refNo: 'PO-9',
      refDate: '',
      deliveryDate: '2026-02-01',
      sourceDocId: '',
      sourceDocNo: '',
      feasibleStatus: 'FEASIBLE',
      status: 'APPROVED',
      itemsJson: JSON.stringify([{ itemName: '15mm Gate Valve A105 FB', qty: 10, price: 1200 }]),
      subTotal: 12000,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: 0,
      sgstAmount: 0,
      igstAmount: 0,
      roundOffAmount: 0,
      netAmount: 12000,
      termsAndConditions: '',
      approvedBy: '',
      approvedDate: '',
      createdByName: '',
      updatedByName: '',
      remark: '',
    },
  ];

  const rows = buildOrderMonitorLines(
    orders,
    [{ itemName: undefined as unknown as string, stockQty: 2 }],
    [{ prcNo: 'PRC-1', soNo: 'SO/25-26/010', productName: '15mm Gate Valve A105 FB', status: 'RUNNING', qty: 3 }],
    [{ recordType: 'DELIVERY_CHALLAN', soNo: 'SO/25-26/010', itemsJson: JSON.stringify([{ itemName: '15mm Gate Valve A105 FB', qty: 4 }]) }]
  );
  assert.equal(rows.length, 1);
  assert.equal(rows[0].pendingQty, 6);
  assert.equal(rows[0].wipQty, 3);
});

test('IBR size ladder, client lock, and edit/delete guardrails enforce business rules', () => {
  const spec = parseIbrOrderSpec('15mm Gate Valve 800# A105 FB');
  assert.equal(spec.nominalSizeMm, 15);
  assert.equal(spec.calculatedForgingMm, 20);
  assert.equal(spec.materialKey, 'A105');

  const mtcs: IbrMtcRecord[] = [
    {
      id: 'm1',
      no: 'GVPL/IBR/25/01',
      certDate: '2026-01-01',
      heatNo: 'H-101',
      material: 'ASTM A105',
      invoiceNo: 'INV-1',
      qty: 10,
      used: 2,
      description: '20mm Body & Bonnet',
      custodyLocation: 'OFFICE',
      clientLock: 'BHEL',
      pinned: false,
      remarksJson: '[]',
      docsJson: '[]',
    },
    {
      id: 'm2',
      no: 'GVPL/IBR/25/02',
      certDate: '2026-01-02',
      heatNo: 'H-102',
      material: 'ASTM A105',
      invoiceNo: 'INV-2',
      qty: 5,
      used: 0,
      description: '20mm Body & Bonnet',
      custodyLocation: 'OFFICE',
      clientLock: '',
      pinned: true,
      remarksJson: '[]',
      docsJson: '[]',
    },
  ];

  // Locked MTC for BHEL cannot match Reliance
  const relMatch = matchIbrForOrderLine('15mm Gate Valve 800# A105 FB', 'Reliance', 8, mtcs);
  assert.equal(relMatch.totalAvailable, 5);
  assert.equal(relMatch.statusLabel, 'Partial Stock');

  const lockedRelease = validateIbrRelease(mtcs[0], 'Reliance', 1);
  assert.equal(lockedRelease.ok, false);

  const validRelease = validateIbrRelease(mtcs[0], 'BHEL', 4);
  assert.equal(validRelease.ok, true);
  assert.equal(validRelease.assignedStatus, 'MTC SEND PENDING');

  assert.equal(canEditIbrMtc(mtcs[0], [], true).allowed, false);
  assert.equal(canEditIbrMtc(mtcs[1], [], true).allowed, true);
  assert.equal(
    canDeleteIbrMtc(mtcs[1], [{ id: 'l1', mtcId: 'm2', mtcNo: 'GVPL/IBR/25/02', logDate: '2026-01-03', clientName: 'X', orderNo: 'O1', srNo: '1', qty: 1, status: 'OK', sentDate: '', insDate: '', insNo: '', sourceModule: 'QUALITY_IBR' }], []).allowed,
    false
  );
  assert.equal(
    canDeleteIbrMtc(mtcs[1], [], [{ id: 'mv1', mtcId: 'm2', mtcNo: 'GVPL/IBR/25/02', recNo: 'R1', invoiceNo: 'I1', clientName: 'X', poNo: 'P1', poDate: '', dispatchDate: '2026-01-03', returned: false, returnDate: '' }]).allowed,
    false
  );
});

test('Low-level coercion primitives never throw on NaN, objects, or malformed JSON', () => {
  assert.equal(safeStr(undefined, 'd'), 'd');
  assert.equal(safeLower(null), '');
  assert.equal(safeNum(Number.NaN, 5), 5);
  assert.equal(safeInt('42.9'), 42);
  assert.equal(safeBool('YES'), true);
  assert.deepEqual(safeJsonArray('{invalid'), []);
});
