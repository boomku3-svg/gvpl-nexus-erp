import test from 'node:test';
import assert from 'node:assert/strict';
import {
  canApprovePurchaseDoc,
  deterministicPurchaseSampleId,
  evaluatePoApprovalState,
  isEndDateBeforeStartDate,
  isValidGstinSyntax,
  isValidPurchaseDate,
  nextSequentialPartyCode,
  poLineBucketMatches,
  summarizePurchaseTaxSlabs,
  validateAndNormalizePurchaseDoc,
  validateManualPoReceive,
  validateVendorRateContract,
} from '../src/lib/purchaseValidation';
import { computeVendorScorecards } from '../src/lib/phase3Engines';
import { serializePurchaseLineItems, type PurchaseLineItem } from '../src/data/purchaseCatalog';
import type { PartyRecord, PurchaseDocRecord, VendorRateRecord } from '../src/types/erp';

function makeParty(overrides: Partial<PartyRecord> = {}): PartyRecord {
  return {
    id: 'party_1',
    partyType: 'SUPPLIER',
    partyCode: 'GVPL-P-001',
    companyName: 'Bharat Forge & Castings',
    salesExecutive: '',
    contactPerson: 'Suresh',
    designation: 'Director',
    mobile: '9876543210',
    whatsapp: '',
    email: 'sales@bharat.in',
    gstin: '24AAACB1234F1Z5',
    pan: '',
    creditDays: 30,
    registrationType: 'Regular',
    currency: 'INR',
    distanceKm: 120,
    country: 'India',
    state: 'Gujarat',
    city: 'Rajkot',
    pincode: '360004',
    address: 'GIDC Metoda',
    extraContacts: '',
    gstDetails: '',
    vendorProcesses: '',
    active: true,
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeLine(overrides: Partial<PurchaseLineItem> = {}): PurchaseLineItem {
  return {
    id: 'ln_1',
    itemType: 'Raw Material',
    itemName: 'A105 Forged Body 2 Inch',
    hsnCode: '7307',
    materialGrade: 'ASTM A105',
    uom: 'NOS',
    qty: 10,
    receiveQty: 0,
    rate: 1200,
    discountPercent: 0,
    gstPercent: 18,
    deliveryDate: '25-05-2026',
    remark: '',
    shortClosed: false,
    ...overrides,
  };
}

function makePurchaseDoc(overrides: Partial<PurchaseDocRecord> = {}): PurchaseDocRecord {
  return {
    id: 'po_1',
    docType: 'PO',
    docNo: 'PO/26-27/001',
    docDate: '20-05-2026',
    deliveryDate: '25-05-2026',
    partyName: 'Bharat Forge & Castings',
    gstin: '24AAACB1234F1Z5',
    refNo: '',
    refDate: '',
    indentRefNo: '',
    deliveryAddress: '',
    deliveryPincode: '',
    itemName: 'A105 Forged Body 2 Inch',
    uom: 'NOS',
    orderQty: 10,
    receiveQty: 0,
    pendingQty: 10,
    rate: 1200,
    discount: 0,
    cgstPercent: 9,
    sgstPercent: 9,
    igstPercent: 0,
    tcsPercent: 0,
    tcsAmount: 0,
    tdsPercent: 0,
    tdsAmount: 0,
    roundOff: 0,
    subTotal: 12000,
    netAmount: 14160,
    leadTimeDays: 7,
    moq: 1,
    quotNo: '',
    quotDate: '',
    feasible: '',
    quotRemark: '',
    termsText: '',
    status: 'PENDING',
    lineItemsText: serializePurchaseLineItems([makeLine()]),
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeRate(overrides: Partial<VendorRateRecord> = {}): VendorRateRecord {
  return {
    id: 'vr_1',
    vendorName: 'Shreeji Machining Works',
    processName: 'CNC Turning',
    itemName: '2" Gate Valve Body',
    uom: 'NOS',
    contractRate: 145,
    scrapAllowancePct: 2.5,
    validFrom: '01-04-2026',
    validTo: '31-03-2027',
    status: 'ACTIVE',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('GSTIN syntax, calendar dates, date order, sample IDs, and sequential party codes', () => {
  assert.equal(isValidGstinSyntax(''), true);
  assert.equal(isValidGstinSyntax('24AAKCG2599R1ZP'), true);
  assert.equal(isValidGstinSyntax('24BAD'), false);

  assert.equal(isValidPurchaseDate('29-02-2024'), true);
  assert.equal(isValidPurchaseDate('29-02-2025'), false);
  assert.equal(isValidPurchaseDate('2026-05-20'), true);
  assert.equal(isEndDateBeforeStartDate('20-05-2026', '19-05-2026'), true);
  assert.equal(isEndDateBeforeStartDate('20-05-2026', '25-05-2026'), false);

  assert.equal(deterministicPurchaseSampleId('PO/26-27/1'), 'sample_po_26_27_1');
  assert.equal(
    nextSequentialPartyCode([{ partyCode: 'GVPL-P-001' }, { partyCode: 'P-014' }, { partyCode: 'CUST-99' }]),
    'GVPL-P-015'
  );
});

test('summarizePurchaseTaxSlabs formats single and mixed intra/inter-state GST slabs', () => {
  const singleIntra = summarizePurchaseTaxSlabs([makeLine({ gstPercent: 18 })], false);
  assert.equal(singleIntra.isMixedSlabs, false);
  assert.equal(singleIntra.slabLabel, 'CGST 9% + SGST 9%');

  const mixedInter = summarizePurchaseTaxSlabs(
    [makeLine({ id: 'ln_1', gstPercent: 12 }), makeLine({ id: 'ln_2', gstPercent: 18 })],
    true
  );
  assert.equal(mixedInter.isMixedSlabs, true);
  assert.equal(mixedInter.slabLabel, 'IGST Mixed (12% / 18%)');
});

test('poLineBucketMatches respects line-level short close and partial receipt across buckets', () => {
  const openLine = makeLine({ qty: 10, receiveQty: 4, shortClosed: false });
  const completedLine = makeLine({ qty: 10, receiveQty: 10, shortClosed: false });
  const shortClosedLine = makeLine({ qty: 10, receiveQty: 4, shortClosed: true });

  assert.equal(poLineBucketMatches('APPROVED', openLine, 'APPROVED'), true);
  assert.equal(poLineBucketMatches('APPROVED', openLine, 'COMPLETED'), false);
  assert.equal(poLineBucketMatches('APPROVED', completedLine, 'COMPLETED'), true);
  assert.equal(poLineBucketMatches('APPROVED', completedLine, 'APPROVED'), false);
  assert.equal(poLineBucketMatches('APPROVED', shortClosedLine, 'SHORT_CLOSE'), true);
  assert.equal(poLineBucketMatches('APPROVED', shortClosedLine, 'APPROVED'), false);
  assert.equal(poLineBucketMatches('APPROVED', shortClosedLine, 'COMPLETED'), false);
});

test('PO approval RBAC enforces Admin for >50k POs and downgrades non-Admin high-value approvals', () => {
  assert.equal(canApprovePurchaseDoc({ docType: 'PO', netAmount: 49999, hasApprovePerm: true, isAdmin: false }), true);
  assert.equal(canApprovePurchaseDoc({ docType: 'PO', netAmount: 49999, hasApprovePerm: false, isAdmin: false }), false);
  assert.equal(canApprovePurchaseDoc({ docType: 'PO', netAmount: 50001, hasApprovePerm: true, isAdmin: false }), false);
  assert.equal(canApprovePurchaseDoc({ docType: 'PO', netAmount: 50001, hasApprovePerm: false, isAdmin: true }), true);

  const downgraded = evaluatePoApprovalState({
    docType: 'PO',
    netAmount: 75000,
    requestedStatus: 'APPROVED',
    isEditing: true,
    isAdmin: false,
    remark: 'Urgent valve bodies',
  });
  assert.equal(downgraded.downgradedForMdApproval, true);
  assert.equal(downgraded.status, 'PENDING');
  assert.ok(downgraded.remark.startsWith('[APPROVAL_REQUIRED>50K]'));

  const mdApproved = evaluatePoApprovalState({
    docType: 'PO',
    netAmount: 75000,
    requestedStatus: 'APPROVED',
    isEditing: true,
    isAdmin: true,
    remark: downgraded.remark,
  });
  assert.equal(mdApproved.downgradedForMdApproval, false);
  assert.equal(mdApproved.status, 'APPROVED');
  assert.equal(mdApproved.remark, 'Urgent valve bodies');
});

test('validateAndNormalizePurchaseDoc blocks duplicates/bad dates/bad GSTIN and surfaces soft warnings', () => {
  const existing = [makePurchaseDoc({ id: 'po_1', docNo: 'PO/26-27/001' })];
  const parties = [
    makeParty({ companyName: 'Bharat Forge & Castings', active: true, gstin: '24AAACB1234F1Z5' }),
    makeParty({ id: 'party_2', companyName: 'Dormant Alloys', active: false, gstin: '' }),
  ];

  const badRes = validateAndNormalizePurchaseDoc({
    raw: makePurchaseDoc({
      id: '',
      docNo: 'PO/26-27/001',
      docDate: '20-05-2026',
      deliveryDate: '10-05-2026',
      partyName: 'Dormant Alloys',
      gstin: 'BADGSTIN',
      tcsPercent: 120,
    }),
    lines: [makeLine({ qty: 0, rate: -5, discountPercent: 110 })],
    editingId: null,
    existingDocs: existing,
    parties,
    companyGstin: '24AAKCG2599R1ZP',
    isAdmin: false,
    actorName: 'Buyer',
  });
  assert.equal(badRes.isValid, false);
  assert.ok(badRes.hardErrors.some((e) => e.includes('already exists')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('earlier than the document date')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('GSTIN format is invalid')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('Order Qty must be greater than 0')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('Rate cannot be negative')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('Discount %')));
  assert.ok(badRes.hardErrors.some((e) => e.includes('TCS %')));

  // Soft warnings on zero-rate PO line, inactive supplier, blank GSTIN, and >50k MD downgrade
  const softRes = validateAndNormalizePurchaseDoc({
    raw: makePurchaseDoc({
      id: 'po_new',
      docNo: 'PO/26-27/099',
      partyName: 'Dormant Alloys',
      gstin: '',
      status: 'APPROVED',
    }),
    lines: [makeLine({ qty: 100, rate: 0 }), makeLine({ id: 'ln_2', qty: 100, rate: 600 })],
    editingId: 'po_new',
    existingDocs: existing,
    parties,
    companyGstin: '24AAKCG2599R1ZP',
    isAdmin: false,
    actorName: 'Buyer',
  });
  assert.equal(softRes.isValid, true);
  assert.equal(softRes.downgradedForMdApproval, true);
  assert.equal(softRes.normalized.status, 'PENDING');
  assert.ok(softRes.softWarnings.some((w) => w.includes('marked Inactive')));
  assert.ok(softRes.softWarnings.some((w) => w.includes('Supplier GSTIN is blank')));
  assert.ok(softRes.softWarnings.some((w) => w.includes('0.00 rate')));
  assert.ok(softRes.softWarnings.some((w) => w.includes('₹50,000')));
});

test('validateManualPoReceive blocks non-Admins and over-receipt while allowing valid Admin overrides', () => {
  const lines = [makeLine({ id: 'ln_1', qty: 20, receiveQty: 5 })];

  const nonAdmin = validateManualPoReceive({ lines, recvInputs: { ln_1: '20' }, isAdmin: false });
  assert.equal(nonAdmin.hardErrors.length, 1);
  assert.ok(nonAdmin.hardErrors[0].includes('restricted to Admins'));

  const overRecv = validateManualPoReceive({ lines, recvInputs: { ln_1: '25' }, isAdmin: true });
  assert.equal(overRecv.hardErrors.length, 1);
  assert.ok(overRecv.hardErrors[0].includes('cannot exceed Order Qty'));

  const ok = validateManualPoReceive({ lines, recvInputs: { ln_1: '18.5' }, isAdmin: true });
  assert.equal(ok.hardErrors.length, 0);
  assert.equal(ok.updatedLines[0].receiveQty, 18.5);
});

test('validateVendorRateContract enforces dates/rates/scrap and warns on duplicate ACTIVE contract', () => {
  const existing = [makeRate({ id: 'vr_1', vendorName: 'Shreeji Machining Works', processName: 'CNC Turning', itemName: '2" Gate Valve Body' })];

  const invalid = validateVendorRateContract({
    raw: makeRate({ vendorName: '', validFrom: '10-05-2026', validTo: '01-05-2026' }),
    contractRateText: '-10',
    scrapPctText: '105',
    editingId: null,
    existingRates: existing,
  });
  assert.equal(invalid.isValid, false);
  assert.ok(invalid.hardErrors.some((e) => e.includes('Vendor / Job-Worker Name')));
  assert.ok(invalid.hardErrors.some((e) => e.includes('non-negative number')));
  assert.ok(invalid.hardErrors.some((e) => e.includes('Scrap Allowance %')));
  assert.ok(invalid.hardErrors.some((e) => e.includes('earlier than Valid From')));

  const dupWarn = validateVendorRateContract({
    raw: makeRate({ id: '', vendorName: 'shreeji machining works', processName: 'cnc turning', itemName: '2" gate valve body', status: 'ACTIVE' }),
    contractRateText: '150',
    scrapPctText: '2',
    editingId: null,
    existingRates: existing,
  });
  assert.equal(dupWarn.isValid, true);
  assert.ok(dupWarn.softWarnings.some((w) => w.includes('Another ACTIVE contract')));
});

test('computeVendorScorecards deduplicates case-insensitively and preserves inactive status', () => {
  const parties = [
    makeParty({ companyName: 'Apex Castings', active: false, gstin: '24AAAAA0000A1Z5' }),
  ];
  const docs = [
    makePurchaseDoc({ docNo: 'PO/26-27/1', partyName: 'apex castings', status: 'COMPLETED', pendingQty: 0 }),
  ];
  const cards = computeVendorScorecards(parties, docs, [], []);
  assert.equal(cards.length, 1);
  assert.equal(cards[0].vendorName, 'Apex Castings');
  assert.equal(cards[0].isActive, false);
  assert.equal(cards[0].totalOrders, 1);
  assert.equal(cards[0].completedOrders, 1);
});
