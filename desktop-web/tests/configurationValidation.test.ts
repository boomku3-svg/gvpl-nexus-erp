import assert from 'node:assert/strict';
import test from 'node:test';
import {
  canonicalHsnRates,
  canonicalTransportId,
  deterministicConfigDocId,
  hasCircularGroupParent,
  validateAndNormalizeConfigMaster,
  validateCompanyInfo,
  validateCurrencyBatch,
} from '../src/lib/configurationValidation';
import { findLinkedRecordsForMaster } from '../src/lib/referentialIntegrity';
import { DEFAULT_COMPANY_INFO } from '../src/data/gvplCatalogs';
import { FIRESTORE_COLLECTIONS, type ConfigMasterRecord } from '../src/types/erp';

function makeMaster(overrides: Partial<ConfigMasterRecord>): ConfigMasterRecord {
  return {
    id: overrides.id || 'cfg_1',
    masterType: overrides.masterType || 'TERMS',
    code: overrides.code || '',
    name: overrides.name || 'Sample',
    subtitle: overrides.subtitle || '',
    category: overrides.category || '',
    status: overrides.status || 'ACTIVE',
    numericA: overrides.numericA ?? 0,
    numericB: overrides.numericB ?? 0,
    numericC: overrides.numericC ?? 0,
    flagA: overrides.flagA ?? false,
    flagB: overrides.flagB ?? false,
    colorCode: overrides.colorCode || '',
    refCode: overrides.refCode || '',
    details: overrides.details || '',
    entryType: overrides.entryType || '',
    calcType: overrides.calcType || '',
    calcOn: overrides.calcOn || '',
    amountEffect: overrides.amountEffect || '',
    position: overrides.position || '',
    ledgerName: overrides.ledgerName || '',
    parentGroup: overrides.parentGroup || '',
    nature: overrides.nature || '',
    effectIn: overrides.effectIn || '',
    taxNames: overrides.taxNames || '',
    expenseNames: overrides.expenseNames || '',
    symbol: overrides.symbol || '',
    memberUids: [],
    createdBy: 'u_admin',
  };
}

test('validateCompanyInfo accepts valid GVPL info and emits soft warnings for blank optional fields', () => {
  const res = validateCompanyInfo({
    ...DEFAULT_COMPANY_INFO,
    companyName: 'Ghanshyam Valves Pvt Ltd',
    contactPerson: 'Sureshbhai',
    email: 'sales@gevalves.in',
    city: 'Ahmedabad',
    pincode: '382430',
    address: 'Plot 12 GIDC Kathwada',
    phone: '',
    gstin: '',
    panNo: '',
    bankName: '',
    accountNo: '',
    ifscCode: '',
    deliveryAddress: '',
    cinNo: '',
    msmeRegNo: '',
  });
  assert.equal(res.isValid, true);
  assert.equal(res.hardErrors.length, 0);
  assert.ok(res.softWarnings.length >= 3);
});

test('validateCompanyInfo hard-blocks invalid GSTIN, PAN, IFSC, email, and pincode', () => {
  const res = validateCompanyInfo({
    ...DEFAULT_COMPANY_INFO,
    companyName: 'GVPL',
    contactPerson: 'Admin',
    email: 'bad-email',
    city: 'Ahmedabad',
    pincode: '12',
    address: 'Plot 12 GIDC',
    gstin: 'BADGSTIN',
    panNo: '12345',
    ifscCode: 'INVALIDIFSC',
  });
  assert.equal(res.isValid, false);
  assert.ok(res.hardErrors.some((e) => /GSTIN/i.test(e)));
  assert.ok(res.hardErrors.some((e) => /PAN/i.test(e)));
  assert.ok(res.hardErrors.some((e) => /IFSC/i.test(e)));
  assert.ok(res.hardErrors.some((e) => /email/i.test(e)));
  assert.ok(res.hardErrors.some((e) => /pincode/i.test(e)));
});

test('canonicalHsnRates resolves both canonical and legacy inverted HSN rows', () => {
  assert.deepEqual(canonicalHsnRates({ numericA: 18, numericB: 9, numericC: 9 }), {
    igst: 18,
    cgst: 9,
    sgst: 9,
  });
  assert.deepEqual(canonicalHsnRates({ numericA: 9, numericB: 9, numericC: 18 }), {
    igst: 18,
    cgst: 9,
    sgst: 9,
  });
});

test('HSN validation auto-splits IGST into CGST/SGST and rejects negative rate', () => {
  const ok = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'HSN', code: '84818030', name: '84818030', numericA: 12, numericB: 0, numericC: 0 }),
    null,
    []
  );
  assert.equal(ok.isValid, true);
  assert.equal(ok.normalized.numericA, 12);
  assert.equal(ok.normalized.numericB, 6);
  assert.equal(ok.normalized.numericC, 6);

  const bad = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'HSN', code: '84818030', name: '84818030', numericA: -5 }),
    null,
    []
  );
  assert.equal(bad.isValid, false);
});

test('canonicalTransportId falls back to legacy refCode and validation rejects bad GSTIN', () => {
  assert.equal(canonicalTransportId({ code: '', refCode: '24ajupc6391h2zv' }), '24AJUPC6391H2ZV');
  const bad = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TRANSPORT', name: 'ABC Parcel', code: 'BADID', refCode: 'BADID' }),
    null,
    []
  );
  assert.equal(bad.isValid, false);
  assert.ok(bad.hardErrors.some((e) => /GSTIN/i.test(e)));

  const good = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TRANSPORT', name: 'ABC Parcel', code: '24ajupc6391h2zv', refCode: '' }),
    null,
    []
  );
  assert.equal(good.isValid, true);
  assert.equal(good.normalized.code, '24AJUPC6391H2ZV');
  assert.equal(good.normalized.refCode, '24AJUPC6391H2ZV');
});

test('single-default exclusivity clears prior default TERMS and TAX_CLASS within same scope only', () => {
  const existing = [
    makeMaster({ id: 'trm_po_1', masterType: 'TERMS', name: 'PO T1', category: 'Purchase Order', flagA: true, details: 'Clause 1' }),
    makeMaster({ id: 'trm_so_1', masterType: 'TERMS', name: 'SO T1', category: 'Sales Order', flagA: true, details: 'Clause 2' }),
    makeMaster({ id: 'tc_pur_1', masterType: 'TAX_CLASS', name: 'Pur 1', entryType: 'Purchase', ledgerName: 'Pur Ac', flagA: true }),
    makeMaster({ id: 'tc_sal_1', masterType: 'TAX_CLASS', name: 'Sal 1', entryType: 'Sales', ledgerName: 'Sal Ac', flagA: true }),
  ];

  const termsRes = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TERMS', name: 'PO T2', category: 'Purchase Order', flagA: true, details: 'New clause' }),
    null,
    existing
  );
  assert.equal(termsRes.isValid, true);
  assert.deepEqual(termsRes.defaultIdsToClear, ['trm_po_1']);

  const tcRes = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TAX_CLASS', code: 'GST', name: 'Pur 2', entryType: 'Purchase', ledgerName: 'Pur Ac', flagA: true }),
    null,
    existing
  );
  assert.equal(tcRes.isValid, true);
  assert.deepEqual(tcRes.defaultIdsToClear, ['tc_pur_1']);
});

test('hasCircularGroupParent catches self-parent and multi-hop cycles', () => {
  const groups = [
    makeMaster({ id: 'g1', masterType: 'GROUP', name: 'Assets', parentGroup: '' }),
    makeMaster({ id: 'g2', masterType: 'GROUP', name: 'Current Assets', parentGroup: 'Assets' }),
    makeMaster({ id: 'g3', masterType: 'GROUP', name: 'Bank Accounts', parentGroup: 'Current Assets' }),
  ];
  assert.equal(hasCircularGroupParent('g1', 'Assets', 'Assets', groups), true);
  assert.equal(hasCircularGroupParent('g1', 'Assets', 'Bank Accounts', groups), true);
  assert.equal(hasCircularGroupParent('g3', 'Bank Accounts', 'Assets', groups), false);

  const cycleRes = validateAndNormalizeConfigMaster(
    makeMaster({ id: 'g1', masterType: 'GROUP', name: 'Assets', parentGroup: 'Bank Accounts' }),
    'g1',
    groups
  );
  assert.equal(cycleRes.isValid, false);
});

test('validateCurrencyBatch rejects negative and NaN rates and accepts valid positive/zero rates', () => {
  assert.equal(
    validateCurrencyBatch([{ docId: 'cfg_cur_usd', code: 'USD', name: 'US Dollar', rate: 84.5 }]),
    null
  );
  assert.match(
    validateCurrencyBatch([{ docId: 'cfg_cur_usd', code: 'USD', name: 'US Dollar', rate: -1 }]) || '',
    /USD/
  );
  assert.match(
    validateCurrencyBatch([{ docId: 'cfg_cur_eur', code: 'EUR', name: 'Euro', rate: Number.NaN }]) || '',
    /EUR/
  );
});

test('ReferentialIntegrity blocks deleting parent GROUP, linked TAX, and linked EXPENSE', () => {
  const cfg = [
    makeMaster({ id: 'g_parent', masterType: 'GROUP', name: 'Current Assets' }),
    makeMaster({ id: 'g_child', masterType: 'GROUP', name: 'Cash-in-Hand', parentGroup: 'Current Assets' }),
    makeMaster({ id: 'tax_cgst', masterType: 'TAX', name: 'CGST', entryType: 'Purchase' }),
    makeMaster({ id: 'exp_fr', masterType: 'EXPENSE', name: 'Freight', entryType: 'Purchase' }),
    makeMaster({ id: 'tc_1', masterType: 'TAX_CLASS', name: 'Local GST', entryType: 'Purchase', taxNames: 'CGST, SGST', expenseNames: 'Freight' }),
  ];
  const emptySnap = {
    configMasters: cfg,
    items: [],
    parties: [],
    employees: [],
    purchaseDocs: [],
    storeTxns: [],
    prcOrders: [],
    processLogs: [],
    outsourceChallans: [],
    qcRecords: [],
    salesDocs: [],
    dispatchRecords: [],
    shiftAttendance: [],
    machineDowntime: [],
    ibrLogs: [],
    ibrMoves: [],
  };

  assert.equal(findLinkedRecordsForMaster(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, 'g_parent', emptySnap).links.length, 1);
  assert.equal(findLinkedRecordsForMaster(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, 'tax_cgst', emptySnap).links.length, 1);
  assert.equal(findLinkedRecordsForMaster(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, 'exp_fr', emptySnap).links.length, 1);
  assert.equal(findLinkedRecordsForMaster(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, 'g_child', emptySnap).links.length, 0);
});

test('deterministicConfigDocId matches canonical Android/PC format', () => {
  assert.equal(deterministicConfigDocId('CURRENCY', 'USD', 'US Dollar'), 'cfg_currency_usd');
  assert.equal(deterministicConfigDocId('HSN', '8481.80', 'Valves'), 'cfg_hsn_8481_80');
});

test('EXPENSE percentage rejects values above 100 and CompanyInfo warns on GSTIN-PAN mismatch', () => {
  const overPct = validateAndNormalizeConfigMaster(
    makeMaster({
      masterType: 'EXPENSE',
      name: 'Handling Fee',
      entryType: 'Sales',
      calcType: 'Percentage',
      ledgerName: 'Handling Charges',
      numericA: 1,
      numericB: 120,
    }),
    null,
    []
  );
  assert.equal(overPct.isValid, false);
  assert.ok(overPct.hardErrors.some((e) => /between 0 and 100/i.test(e)));

  const mismatchCompany = validateCompanyInfo({
    ...DEFAULT_COMPANY_INFO,
    companyName: 'Ghanshyam Valves Pvt Ltd',
    contactPerson: 'Sureshbhai',
    email: 'sales@gevalves.in',
    city: 'Ahmedabad',
    pincode: '382430',
    address: 'Plot 12 GIDC Kathwada',
    gstin: '24AAKCG2599R1ZN',
    panNo: 'BBBBB1234Z',
  });
  assert.equal(mismatchCompany.isValid, true);
  assert.ok(mismatchCompany.softWarnings.some((w) => /PAN/i.test(w)));
});

test('TEST_TYPE rejects NaN and Infinity tonnage sampling quantities', () => {
  const nanA = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TEST_TYPE', code: 'UT', name: 'Ultrasonic', numericA: Number.NaN }),
    null,
    []
  );
  assert.equal(nanA.isValid, false);

  const infB = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TEST_TYPE', code: 'RT', name: 'Radiography', numericB: Number.POSITIVE_INFINITY }),
    null,
    []
  );
  assert.equal(infB.isValid, false);

  const negInfC = validateAndNormalizeConfigMaster(
    makeMaster({ masterType: 'TEST_TYPE', code: 'PT', name: 'Penetrant', numericC: Number.NEGATIVE_INFINITY }),
    null,
    []
  );
  assert.equal(negInfC.isValid, false);
});
