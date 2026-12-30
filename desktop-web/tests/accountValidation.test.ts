import assert from 'node:assert/strict';
import test from 'node:test';
import {
  deterministicPartyDocId,
  isGstinRequired,
  normalizeRegistrationType,
  validateAndNormalizeParty,
  validateContactToAdd,
  validateGstBranchToAdd,
  validateLeadConversion,
  validatePartySettings,
  validateVendorProcessToAdd,
  verifyGstinChecksum,
} from '../src/lib/accountValidation';
import type { PartyRecord } from '../src/types/erp';

function computeValidGstin(prefix14: string): string {
  const chars = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  let sum = 0;
  for (let i = 0; i < 14; i++) {
    const codePoint = chars.indexOf(prefix14[i]);
    const factor = i % 2 === 0 ? 1 : 2;
    const product = codePoint * factor;
    sum += Math.floor(product / 36) + (product % 36);
  }
  return prefix14 + chars[(36 - (sum % 36)) % 36];
}

const VALID_GSTIN_1 = computeValidGstin('24AAKCG2599R1Z');
const VALID_GSTIN_2 = computeValidGstin('27AABCU9603R1Z');
const BAD_CHECKSUM_GSTIN =
  VALID_GSTIN_1.slice(0, 14) + (VALID_GSTIN_1[14] === '0' ? '1' : '0');

function makeParty(overrides: Partial<PartyRecord> = {}): PartyRecord {
  return {
    id: overrides.id ?? 'p_1',
    partyType: overrides.partyType ?? 'CUSTOMER',
    partyCode: overrides.partyCode ?? '',
    companyName: overrides.companyName ?? 'Alpha Valves Pvt Ltd',
    salesExecutive: overrides.salesExecutive ?? 'Sales Head',
    contactPerson: overrides.contactPerson ?? 'Ramesh Patel',
    designation: overrides.designation ?? 'Purchase Manager',
    mobile: overrides.mobile ?? '9876543210',
    whatsapp: overrides.whatsapp ?? '9876543210',
    email: overrides.email ?? 'info@alphavalves.in',
    gstin: overrides.gstin ?? VALID_GSTIN_1,
    pan: overrides.pan ?? 'AAKCG2599R',
    creditDays: overrides.creditDays ?? 30,
    registrationType: overrides.registrationType ?? 'Registered',
    currency: overrides.currency ?? 'INR',
    distanceKm: overrides.distanceKm ?? 15,
    country: overrides.country ?? 'India',
    state: overrides.state ?? 'Gujarat',
    city: overrides.city ?? 'Ahmedabad',
    pincode: overrides.pincode ?? '382430',
    address: overrides.address ?? 'Plot 12, GIDC Kathwada',
    extraContacts: overrides.extraContacts ?? '',
    gstDetails: overrides.gstDetails ?? '',
    vendorProcesses: overrides.vendorProcesses ?? '',
    ledgerGroup: overrides.ledgerGroup ?? 'Sundry Debtors',
    tdsApplicable: overrides.tdsApplicable ?? false,
    tdsPercent: overrides.tdsPercent ?? 0,
    tcsApplicable: overrides.tcsApplicable ?? false,
    tcsPercent: overrides.tcsPercent ?? 0,
    active: overrides.active ?? true,
    memberUids: overrides.memberUids ?? [],
    createdBy: overrides.createdBy ?? 'u_admin',
  };
}

test('normalizeRegistrationType canonicalizes typos and aliases', () => {
  assert.equal(normalizeRegistrationType('Registerd'), 'Registered');
  assert.equal(normalizeRegistrationType(''), 'Registered');
  assert.equal(normalizeRegistrationType('Un-Registerd'), 'Unregistered');
  assert.equal(normalizeRegistrationType('Un-Registered'), 'Unregistered');
  assert.equal(normalizeRegistrationType('UIN'), 'UIN Holder');
  assert.equal(normalizeRegistrationType('Overseas'), 'Overseas');
  assert.equal(normalizeRegistrationType('Export'), 'Export');
});

test('isGstinRequired matches registration category rules', () => {
  assert.equal(isGstinRequired('Registered'), true);
  assert.equal(isGstinRequired('Composition'), true);
  assert.equal(isGstinRequired('SEZ'), true);
  assert.equal(isGstinRequired('UIN Holder'), true);
  assert.equal(isGstinRequired('Unregistered'), false);
  assert.equal(isGstinRequired('Export'), false);
  assert.equal(isGstinRequired('Overseas'), false);
});

test('validateAndNormalizeParty accepts valid registered party with matching PAN', () => {
  assert.equal(verifyGstinChecksum(VALID_GSTIN_1), true);
  const { id: _id, memberUids: _m, createdBy: _c, ...raw } = makeParty();
  const res = validateAndNormalizeParty({ raw, editingId: null, existingParties: [] });
  assert.equal(res.isValid, true);
  assert.equal(res.hardErrors.length, 0);
  assert.equal(res.softWarnings.length, 0);
  assert.equal(res.normalized.gstin, VALID_GSTIN_1);
  assert.equal(res.normalized.ledgerGroup, 'Sundry Debtors');
});

test('validateAndNormalizeParty blocks bad formats and emits soft warnings for mismatches/blanks', () => {
  const { id: _id, memberUids: _m, createdBy: _c, ...badRaw } = makeParty({
    registrationType: 'Registered',
    gstin: '',
    pan: 'BADPAN',
    email: 'not-an-email',
    mobile: '123',
    pincode: '12',
    creditDays: -5,
    distanceKm: Number.NaN,
  });
  const badRes = validateAndNormalizeParty({
    raw: badRaw,
    editingId: null,
    existingParties: [],
    creditDaysText: '-5',
    distanceKmText: 'abc',
  });
  assert.equal(badRes.isValid, false);
  assert.ok(badRes.hardErrors.some((e) => /GSTIN is required/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /PAN format/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /Email/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /Mobile/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /Pincode/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /Credit Days/i.test(e)));
  assert.ok(badRes.hardErrors.some((e) => /Distance/i.test(e)));

  const { id: _id2, memberUids: _m2, createdBy: _c2, ...warnRaw } = makeParty({
    gstin: BAD_CHECKSUM_GSTIN,
    pan: 'BBBBB1234Z',
    contactPerson: '',
    email: '',
    city: '',
  });
  const warnRes = validateAndNormalizeParty({ raw: warnRaw, editingId: null, existingParties: [] });
  assert.equal(warnRes.isValid, true);
  assert.ok(warnRes.softWarnings.some((w) => /check digit/i.test(w)));
  assert.ok(warnRes.softWarnings.some((w) => /does not match the PAN embedded/i.test(w)));
  assert.ok(warnRes.softWarnings.some((w) => /Contact Person is blank/i.test(w)));
});

test('validateAndNormalizeParty blocks duplicate partyType+companyName and partyCode while ignoring self', () => {
  const existing = [makeParty({ id: 'p_existing', partyType: 'CUSTOMER', partyCode: 'C-01', companyName: 'Hawa Engineers' })];
  const { id: _id, memberUids: _m, createdBy: _c, ...dupRaw } = makeParty({
    partyType: 'CUSTOMER',
    partyCode: 'c-01',
    companyName: 'hawa engineers',
  });
  const dupRes = validateAndNormalizeParty({ raw: dupRaw, editingId: null, existingParties: existing });
  assert.equal(dupRes.isValid, false);
  assert.ok(dupRes.hardErrors.some((e) => /Duplicate CUSTOMER account/i.test(e)));
  assert.ok(dupRes.hardErrors.some((e) => /Duplicate Party Code/i.test(e)));

  const selfRes = validateAndNormalizeParty({ raw: dupRaw, editingId: 'p_existing', existingParties: existing });
  assert.equal(selfRes.isValid, true);
});

test('validateLeadConversion converts to active Sundry Debtors Customer and blocks duplicates', () => {
  const lead = makeParty({
    id: 'lead_1',
    partyType: 'LEAD',
    companyName: 'New Valve Lead',
    ledgerGroup: 'Sundry Creditors',
    active: false,
  });
  const ok = validateLeadConversion(lead, [lead]);
  assert.equal(ok.isValid, true);
  assert.equal(ok.normalized.partyType, 'CUSTOMER');
  assert.equal(ok.normalized.ledgerGroup, 'Sundry Debtors');
  assert.equal(ok.normalized.active, true);

  const dupCustomer = makeParty({ id: 'cust_1', partyType: 'CUSTOMER', companyName: 'New Valve Lead' });
  const blocked = validateLeadConversion(lead, [lead, dupCustomer]);
  assert.equal(blocked.isValid, false);
  assert.ok(blocked.hardErrors.some((e) => /already exists/i.test(e)));
});

test('validateContactToAdd enforces non-empty, valid phone/email, and no duplicates', () => {
  assert.equal(validateContactToAdd({ name: '', designation: '', mobile: '', email: '' }, []).isValid, false);
  assert.equal(
    validateContactToAdd({ name: 'Raj', designation: '', mobile: '123', email: 'bad' }, []).isValid,
    false
  );
  const existing = [{ name: 'Raj', designation: 'PM', mobile: '9876543210', email: 'raj@gvpl.in' }];
  assert.equal(
    validateContactToAdd({ name: 'raj', designation: '', mobile: '9876543210', email: '' }, existing).isValid,
    false
  );
  assert.equal(
    validateContactToAdd({ name: 'Kiran', designation: 'QA', mobile: '9876501234', email: 'kiran@gvpl.in' }, existing)
      .isValid,
    true
  );
});

test('validateGstBranchToAdd checks format, primary match, duplicate branch, pincode, and allows delivery-only', () => {
  assert.equal(
    validateGstBranchToAdd(
      { gstin: '', deliveryAddress: 'Warehouse B, Surat', city: 'Surat', state: 'Gujarat', pincode: '395003' },
      [],
      VALID_GSTIN_1
    ).isValid,
    true
  );
  assert.equal(
    validateGstBranchToAdd(
      { gstin: 'INVALID', deliveryAddress: 'Plot 2', city: '', state: '', pincode: '12' },
      [],
      VALID_GSTIN_1
    ).isValid,
    false
  );
  assert.equal(
    validateGstBranchToAdd(
      { gstin: VALID_GSTIN_1, deliveryAddress: 'HQ', city: '', state: '', pincode: '' },
      [],
      VALID_GSTIN_1
    ).isValid,
    false
  );
  assert.equal(
    validateGstBranchToAdd(
      { gstin: VALID_GSTIN_2, deliveryAddress: 'Unit 2', city: '', state: '', pincode: '' },
      [{ gstin: VALID_GSTIN_2, deliveryAddress: 'Existing', city: '', state: '', pincode: '' }],
      VALID_GSTIN_1
    ).isValid,
    false
  );
});

test('validateVendorProcessToAdd blocks blank/duplicate stage and negative/NaN rates', () => {
  const existing = [{ processName: 'CNC Turning', ratePerUnit: '45', leadDays: '3' }];
  assert.equal(validateVendorProcessToAdd({ processName: '', ratePerUnit: '10', leadDays: '' }, existing).isValid, false);
  assert.equal(
    validateVendorProcessToAdd({ processName: 'cnc turning', ratePerUnit: '50', leadDays: '' }, existing).isValid,
    false
  );
  assert.equal(
    validateVendorProcessToAdd({ processName: 'Shot Blasting', ratePerUnit: '-5', leadDays: '' }, existing).isValid,
    false
  );
  assert.equal(
    validateVendorProcessToAdd({ processName: 'Shot Blasting', ratePerUnit: 'abc', leadDays: '' }, existing).isValid,
    false
  );
  assert.equal(
    validateVendorProcessToAdd({ processName: 'Shot Blasting', ratePerUnit: '12.5', leadDays: '2' }, existing).isValid,
    true
  );
});

test('validatePartySettings blocks blank ledger group and invalid/NaN/out-of-range TDS/TCS', () => {
  assert.equal(
    validatePartySettings({
      ledgerGroup: '',
      tdsApplicable: false,
      tdsPercentText: '',
      tcsApplicable: false,
      tcsPercentText: '',
    }).isValid,
    false
  );
  assert.equal(
    validatePartySettings({
      ledgerGroup: 'Sundry Creditors',
      tdsApplicable: true,
      tdsPercentText: '',
      tcsApplicable: false,
      tcsPercentText: '',
    }).isValid,
    false
  );
  assert.equal(
    validatePartySettings({
      ledgerGroup: 'Sundry Creditors',
      tdsApplicable: true,
      tdsPercentText: 'abc',
      tcsApplicable: true,
      tcsPercentText: '105',
    }).isValid,
    false
  );
  const ok = validatePartySettings({
    ledgerGroup: 'Sundry Creditors',
    tdsApplicable: true,
    tdsPercentText: '2',
    tcsApplicable: false,
    tcsPercentText: '999',
  });
  assert.equal(ok.isValid, true);
  assert.equal(ok.tdsPercent, 2);
  assert.equal(ok.tcsPercent, 0);
});

test('deterministicPartyDocId matches canonical Android/PC seeded IDs', () => {
  assert.equal(deterministicPartyDocId('CUSTOMER', 1), 'acct_cust_1');
  assert.equal(deterministicPartyDocId('SUPPLIER', 14), 'acct_sup_14');
  assert.equal(deterministicPartyDocId('VENDOR', 6), 'acct_vnd_6');
});

test('validateAndNormalizeParty resets creditDays and distanceKm to 0 when explicitly passed empty string', () => {
  const { id: _id, memberUids: _m, createdBy: _c, ...raw } = makeParty({
    creditDays: 45,
    distanceKm: 180.5,
  });
  const res = validateAndNormalizeParty({
    raw,
    editingId: null,
    existingParties: [],
    creditDaysText: '',
    distanceKmText: '   ',
  });
  assert.equal(res.isValid, true);
  assert.equal(res.normalized.creditDays, 0);
  assert.equal(res.normalized.distanceKm, 0);
});
