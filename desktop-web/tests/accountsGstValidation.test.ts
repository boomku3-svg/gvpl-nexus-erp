import assert from 'node:assert/strict';
import test from 'node:test';
import { collectionToModuleKey } from '../src/data/userMasterCatalog';
import {
  buildInvoiceFromDispatchPlan,
  canCancelVoucher,
  canDeleteVoucher,
  canEditVoucher,
  canReopenVoucher,
  computeMixedGstVoucherTotals,
  computeVoucherTotals,
  evaluateThreeWayMatch,
  isVoucherLocked,
  nextBankingDocNo,
  nextFactoryExpenseNo,
  nextVoucherDocNo,
  resolveGrnBillableAcceptedQty,
  validateEInvoiceIrn,
  validateExportInvoice,
  validateFactoryExpense,
  validateGstinField,
  validateMiracleImportVoucherRow,
  validatePanField,
  validatePdcBankEntry,
  validateSettlement,
  validateTdsTcsEntry,
  validateVoucher,
  type AccountsGstCapabilities,
} from '../src/lib/accountsGstValidation';
import type { SalesLineItem } from '../src/lib/salesHelpers';
import {
  computePartyAgeingLedger,
  generateGstr1Csv,
  generateGstr3bCsv,
  generateTallyPrimeXml,
  nextVoucherNo,
} from '../src/lib/enterpriseEngines';
import { buildMiracleGstr2bItcCsv, buildMiracleSalesCsv } from '../src/lib/phase3Engines';
import { computeOrderJobCosting } from '../src/lib/phase4Engines';
import type {
  BankingComplianceRecord,
  CompanyInfo,
  DispatchRecord,
  FactoryExpenseRecord,
  FinanceVoucherRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  PurchaseDocRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../src/types/erp';

const GSTIN_CHARS = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
function computeValidGstin(prefix14: string): string {
  let sum = 0;
  for (let i = 0; i < 14; i++) {
    const val = GSTIN_CHARS.indexOf(prefix14[i]);
    const prod = val * (i % 2 === 0 ? 1 : 2);
    sum += Math.floor(prod / 36) + (prod % 36);
  }
  return prefix14 + GSTIN_CHARS[(36 - (sum % 36)) % 36];
}

const VALID_GJ_GSTIN = computeValidGstin('24AAKCG2599R1Z');
const VALID_MH_GSTIN = computeValidGstin('27AABCU9603R1Z');
const VALID_IRN = 'a'.repeat(64);

function makeVoucher(overrides: Partial<FinanceVoucherRecord> = {}): FinanceVoucherRecord {
  return {
    id: 'v1',
    voucherType: 'SALES_INVOICE',
    voucherNo: 'INV/25-26/001',
    voucherDate: '2026-04-10',
    dueDate: '2026-05-10',
    partyName: 'Alpha Valves Pvt Ltd',
    partyGstin: VALID_GJ_GSTIN,
    partyType: 'CUSTOMER',
    gstType: 'CGST_SGST',
    refDocNo: '',
    soOrPoNo: 'SO/25-26/001',
    ewayBillNo: '',
    vehicleNo: '',
    transportName: '',
    itemsJson: JSON.stringify([{ itemName: 'Gate Valve', hsnCode: '84818030', uom: 'NOS', qty: 10, price: 1000, rate: 1000, gstPercent: 18 }]),
    subTotal: 10000,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 900,
    sgstAmount: 900,
    igstAmount: 0,
    tcsAmount: 0,
    tdsAmount: 0,
    roundOffAmount: 0,
    netAmount: 11800,
    paidAmount: 0,
    balanceAmount: 11800,
    paymentMode: '',
    paymentRef: '',
    status: 'UNPAID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makePo(overrides: Partial<PurchaseDocRecord> = {}): PurchaseDocRecord {
  return {
    id: 'po1',
    docType: 'PO',
    docNo: 'PO/25-26/001',
    docDate: '2026-04-01',
    partyName: 'Beta Castings',
    partyGstin: VALID_GJ_GSTIN,
    contactPerson: '',
    deliveryDate: '2026-04-15',
    paymentTerms: '30 days',
    refDocNo: '',
    gstType: 'CGST_SGST',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 10, rate: 1000, gstPercent: 18 }]),
    subTotal: 10000,
    cgstAmount: 900,
    sgstAmount: 900,
    igstAmount: 0,
    netAmount: 11800,
    status: 'APPROVED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeGrn(overrides: Partial<StoreTxnRecord> = {}): StoreTxnRecord {
  return {
    id: 'grn1',
    txnType: 'GRN',
    docNo: 'GRN/25-26/001',
    txnDate: '2026-04-05',
    itemName: 'Valve Body',
    itemCode: 'RM-01',
    uom: 'NOS',
    qty: 10,
    acceptedQty: 10,
    rejectedQty: 0,
    partyName: 'Beta Castings',
    poNo: 'PO/25-26/001',
    prcNo: '',
    heatOrBatchNo: '',
    rackLocation: '',
    status: 'APPROVED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  } as StoreTxnRecord;
}

const staffCaps: AccountsGstCapabilities = { canWrite: true, canModify: true, canDelete: false, isAdmin: false };
const adminCaps: AccountsGstCapabilities = { canWrite: true, canModify: true, canDelete: true, isAdmin: true };
const viewerCaps: AccountsGstCapabilities = { canWrite: false, canModify: false, canDelete: false, isAdmin: false };

test('RBAC mapping: banking_compliance_records maps to Account Master', () => {
  assert.equal(collectionToModuleKey('banking_compliance_records'), 'Account Master');
  assert.equal(collectionToModuleKey('finance_vouchers'), 'Account Master');
  assert.equal(collectionToModuleKey('factory_expenses'), 'Account Master');
});

test('Max-suffix numbering avoids collisions across INV, EXP, PB, RCPT, FEX, PDC, BRS, TDS', () => {
  const existing = [
    makeVoucher({ voucherNo: 'INV/25-26/002' }),
    makeVoucher({ voucherNo: 'INV/25-26/009' }),
    makeVoucher({ voucherType: 'EXPORT_INVOICE', voucherNo: 'EXP/25-26/004' }),
    makeVoucher({ voucherType: 'RECEIPT', voucherNo: 'RCPT/25-26/003' }),
  ];
  assert.equal(nextVoucherDocNo('SALES_INVOICE', '25-26', existing), 'INV/25-26/010');
  assert.equal(nextVoucherDocNo('EXPORT_INVOICE', '25-26', existing), 'EXP/25-26/005');
  assert.equal(nextVoucherNo(existing, 'RECEIPT', '25-26'), 'RCPT/25-26/004');

  const exps = [{ expenseNo: 'FEX/25-26/001' }, { expenseNo: 'FEX/25-26/007' }] as FactoryExpenseRecord[];
  assert.equal(nextFactoryExpenseNo('25-26', exps), 'FEX/25-26/008');

  const bank = [
    { docNo: 'PDC/25-26/003' },
    { docNo: 'BRS/25-26/002' },
    { docNo: 'TDS/25-26/011' },
  ] as BankingComplianceRecord[];
  assert.equal(nextBankingDocNo('PDC_CHEQUE', '25-26', bank), 'PDC/25-26/004');
  assert.equal(nextBankingDocNo('BANK_RECON', '25-26', bank), 'BRS/25-26/003');
  assert.equal(nextBankingDocNo('TDS_ENTRY', '25-26', bank), 'TDS/25-26/012');
});

test('Standardized TCS base includes subTotal + freight + packing + GST', () => {
  const t = computeVoucherTotals({
    subTotal: 10000,
    freightAmount: 1000,
    packingAmount: 500,
    gstType: 'CGST_SGST',
    gstPercent: 18,
    tcsPercent: 0.1,
    tdsAmount: 0,
    applyRoundOff: false,
  });
  // taxable = 11500, GST 18% = 2070, tcsBase = 13570, tcs = 13.57
  assert.equal(t.taxableTotal, 11500);
  assert.equal(t.cgstAmount, 1035);
  assert.equal(t.sgstAmount, 1035);
  assert.equal(t.tcsBase, 13570);
  assert.equal(t.tcsAmount, 13.57);
  assert.equal(t.netAmount, 13583.57);
});

test('GSTIN checksum, PAN format, and GST slab validations work strictly', () => {
  assert.equal(validateGstinField(VALID_GJ_GSTIN, 'GSTIN', true).errors.length, 0);
  assert.ok(validateGstinField('24AAKCG2599R1Z0', 'GSTIN', true).errors.some((e) => e.toLowerCase().includes('check digit')));
  assert.equal(validatePanField('AAKCG2599R', VALID_GJ_GSTIN, true).errors.length, 0);
  assert.ok(validatePanField('INVALID', '', true).errors.length > 0);
  assert.ok(validatePanField('AABCU9603R', VALID_GJ_GSTIN, true).warnings.length > 0);

  const badSlab = validateVoucher({
    voucher: makeVoucher({ id: '' }),
    existingVouchers: [],
    gstPercent: 15,
  });
  assert.equal(badSlab.isValid, false);
  assert.ok(badSlab.hardErrors.some((e) => e.includes('15%')));
});

test('Three-way match validates PO + GRN + qty + amount + duplicate ref and excludes cancelled docs', () => {
  const bill = makeVoucher({
    id: 'pb1',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/25-26/001',
    partyName: 'Beta Castings',
    refDocNo: 'VINV-101',
    soOrPoNo: 'PO/25-26/001',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 10, rate: 1000, gstPercent: 18 }]),
    netAmount: 11800,
  });
  const ok = evaluateThreeWayMatch({
    bill,
    purchaseDocs: [makePo()],
    storeTxns: [makeGrn()],
    existingVouchers: [],
  });
  assert.equal(ok.status, 'MATCHED');
  assert.equal(ok.isMatched, true);

  const cancelledPo = evaluateThreeWayMatch({
    bill,
    purchaseDocs: [makePo({ status: 'CANCELLED' })],
    storeTxns: [makeGrn()],
    existingVouchers: [],
  });
  assert.equal(cancelledPo.status, 'NO_PO');

  const overQty = evaluateThreeWayMatch({
    bill: { ...bill, itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 15, rate: 1000 }]) },
    purchaseDocs: [makePo()],
    storeTxns: [makeGrn({ acceptedQty: 10 })],
    existingVouchers: [],
  });
  assert.equal(overQty.status, 'MISMATCH');

  const dup = evaluateThreeWayMatch({
    bill,
    purchaseDocs: [makePo()],
    storeTxns: [makeGrn()],
    existingVouchers: [{ ...bill, id: 'pb-old', voucherNo: 'PB/25-26/000' }],
  });
  assert.equal(dup.status, 'DUPLICATE_BILL');
});

test('buildInvoiceFromDispatchPlan handles multi-line DCs, blocks cancelled/billed, and never uses 1250 fallback', () => {
  const dc: DispatchRecord = {
    id: 'dc1',
    recordType: 'CHALLAN',
    dispatchNo: 'DC/25-26/001',
    dispatchDate: '2026-04-12',
    customerName: 'Alpha Valves Pvt Ltd',
    customerGstin: VALID_GJ_GSTIN,
    soNo: 'SO/25-26/001',
    prcNo: 'PRC-1',
    productName: 'Gate Valve',
    itemsJson: JSON.stringify([
      { itemCode: 'V1', itemName: 'Gate Valve', qty: 2, price: 500, gstPercent: 18 },
      { itemCode: 'V2', itemName: 'Globe Valve', qty: 3, price: 0, gstPercent: 18 },
    ]),
    totalQty: 5,
    status: 'DISPATCHED',
    memberUids: [],
    createdBy: 'u1',
  } as DispatchRecord;

  const so = {
    id: 'so1',
    docType: 'SALES_ORDER',
    docNo: 'SO/25-26/001',
    gstType: 'LOCAL',
    itemsJson: JSON.stringify([
      { itemCode: 'V1', itemName: 'Gate Valve', qty: 2, price: 500, gstPercent: 18 },
      { itemCode: 'V2', itemName: 'Globe Valve', qty: 3, price: 800, gstPercent: 18 },
    ]),
  } as SalesDocRecord;

  const ok = buildInvoiceFromDispatchPlan({
    dc,
    salesDocs: [so],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(ok.isValid, true);
  assert.equal(ok.voucher?.subTotal, 3400); // 2*500 + 3*800

  const noRate = buildInvoiceFromDispatchPlan({
    dc: { ...dc, soNo: '', itemsJson: JSON.stringify([{ itemName: 'Unknown Valve', qty: 2, price: 0, gstPercent: 18 }]) },
    salesDocs: [],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(noRate.isValid, false);
  assert.ok(noRate.hardErrors.some((e) => e.toLowerCase().includes('missing unit rate')));

  const cancelled = buildInvoiceFromDispatchPlan({
    dc: { ...dc, status: 'CANCELLED' },
    salesDocs: [so],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(cancelled.isValid, false);

  const alreadyBilled = buildInvoiceFromDispatchPlan({
    dc,
    salesDocs: [so],
    existingVouchers: [makeVoucher({ refDocNo: 'DC/25-26/001' })],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(alreadyBilled.isValid, false);
});

test('Settlement blocks over-settlement, zero balance, cancelled, paid, and non-settleable types', () => {
  const v = makeVoucher({ netAmount: 10000, paidAmount: 4000, balanceAmount: 6000, status: 'PARTIAL' });
  const over = validateSettlement({ voucher: v, amount: 7000, paymentMode: 'NEFT', paymentRef: 'UTR1' });
  assert.equal(over.isValid, false);
  assert.ok(over.hardErrors[0].toLowerCase().includes('over-settlement'));

  const ok = validateSettlement({ voucher: v, amount: 6000, paymentMode: 'NEFT', paymentRef: 'UTR1' });
  assert.equal(ok.isValid, true);
  assert.equal(ok.newStatus, 'PAID');
  assert.equal(ok.newBalanceAmount, 0);

  assert.equal(validateSettlement({ voucher: makeVoucher({ status: 'CANCELLED' }), amount: 100, paymentMode: 'CASH', paymentRef: '' }).isValid, false);
  assert.equal(validateSettlement({ voucher: makeVoucher({ voucherType: 'RECEIPT', status: 'UNPAID' }), amount: 100, paymentMode: 'CASH', paymentRef: '' }).isValid, false);
});

test('Locking, RBAC, and Admin override checks enforce IRN/PAID/CANCELLED rules', () => {
  const irnInv = makeVoucher({ irnNo: VALID_IRN, status: 'UNPAID' });
  assert.equal(isVoucherLocked(irnInv), true);
  assert.equal(canEditVoucher(irnInv, staffCaps), false);
  assert.equal(canDeleteVoucher(irnInv, staffCaps), false);
  assert.equal(canCancelVoucher(irnInv, staffCaps), false);
  assert.equal(canEditVoucher(irnInv, adminCaps), true);

  const cancelledInv = makeVoucher({ status: 'CANCELLED' });
  assert.equal(canReopenVoucher(cancelledInv, staffCaps), false);
  assert.equal(canReopenVoucher(cancelledInv, viewerCaps), false);
  assert.equal(canReopenVoucher(cancelledInv, adminCaps), true);

  const irnCheckNoReason = validateEInvoiceIrn({
    voucher: irnInv,
    irnNo: 'b'.repeat(64),
    ackNo: '123',
    ackDate: '2026-04-12',
    isAdmin: true,
    overrideReason: '',
  });
  assert.equal(irnCheckNoReason.isValid, false);
  assert.equal(
    validateEInvoiceIrn({
      voucher: irnInv,
      irnNo: 'b'.repeat(64),
      ackNo: '123',
      ackDate: '2026-04-12',
      isAdmin: true,
      overrideReason: 'NIC re-issue',
    }).isValid,
    true
  );
  assert.equal(
    validateEInvoiceIrn({
      voucher: makeVoucher({ irnNo: '' }),
      irnNo: 'abc123',
      ackNo: '123',
      ackDate: '2026-04-12',
    }).isValid,
    false
  );
});

test('Export, PDC, TDS, Factory Expense, and Miracle Import validations', () => {
  const badExp = validateExportInvoice({
    voucher: makeVoucher({
      id: '',
      voucherType: 'EXPORT_INVOICE',
      isExport: true,
      currency: 'INR',
      exchangeRate: 0,
      portOfLoading: '',
      portOfDischarge: '',
      incoterms: '',
      lutOrIgstType: 'INVALID',
    }),
    existingVouchers: [],
  });
  assert.equal(badExp.isValid, false);
  assert.ok(badExp.hardErrors.length >= 4);

  const bouncedPdc: BankingComplianceRecord = {
    id: 'pdc1',
    recordType: 'PDC_CHEQUE',
    docNo: 'PDC/25-26/001',
    entryDate: '2026-04-01',
    chequeDate: '2026-04-10',
    chequeNo: '123456',
    bankName: 'HDFC Bank',
    partyName: 'Alpha',
    partyPan: '',
    voucherRefNo: '',
    direction: 'INWARD',
    tdsSection: '',
    taxableBase: 0,
    ratePercent: 0,
    amount: 5000,
    challanNo: '',
    clearedDate: '',
    status: 'BOUNCED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  assert.equal(
    validatePdcBankEntry({ record: bouncedPdc, existingRecords: [bouncedPdc], isEdit: true, previousRecord: bouncedPdc, isAdmin: false }).isValid,
    false
  );

  const badTds: BankingComplianceRecord = {
    ...bouncedPdc,
    id: 'tds1',
    recordType: 'TDS_ENTRY',
    docNo: 'TDS/25-26/001',
    tdsSection: '194C',
    partyPan: 'AAKCG2599R',
    taxableBase: 10000,
    ratePercent: 2,
    amount: 200,
    status: 'FILED',
    challanNo: '',
  };
  assert.equal(validateTdsTcsEntry({ record: badTds, existingRecords: [] }).isValid, false);

  const badFex: FactoryExpenseRecord = {
    id: 'f1',
    expenseNo: 'FEX/25-26/001',
    expenseDate: '2026-04-10',
    category: 'ELECTRICITY',
    ledgerName: 'Power A/c',
    vendorName: 'DGVCL',
    gstin: '',
    taxableAmount: 5000,
    gstPercent: 18,
    gstAmount: 900,
    totalAmount: 5900,
    paymentMode: 'BANK',
    refNo: 'BILL-9',
    itcEligible: true,
    status: 'PAID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  assert.equal(validateFactoryExpense({ expense: badFex, existingExpenses: [] }).isValid, false);

  assert.equal(validateMiracleImportVoucherRow(makeVoucher(), [makeVoucher()]).isValid, false);
});

test('Party Ageing, Tally XML balance, GSTR-1/3B, Miracle Exports/2B, and Order Job Costing', () => {
  const expInv = makeVoucher({
    id: 'e1',
    voucherType: 'EXPORT_INVOICE',
    voucherNo: 'EXP/25-26/001',
    isExport: true,
    currency: 'USD',
    exchangeRate: 84,
    partyName: 'Gulf Oil LLC',
    partyGstin: 'OVERSEAS',
    gstType: 'IGST',
    lutOrIgstType: 'IGST',
    subTotal: 1000,
    cgstAmount: 0,
    sgstAmount: 0,
    igstAmount: 180,
    netAmount: 1180,
    paidAmount: 0,
    balanceAmount: 1180,
  });
  const saleWithTcsTds = makeVoucher({
    id: 's1',
    voucherNo: 'INV/25-26/001',
    subTotal: 10000,
    cgstAmount: 900,
    sgstAmount: 900,
    igstAmount: 0,
    tcsAmount: 11.8,
    tdsAmount: 10,
    roundOffAmount: 0.2,
    netAmount: 11802,
    paidAmount: 0,
    balanceAmount: 11802,
  });
  const cn = makeVoucher({
    id: 'cn1',
    voucherType: 'CREDIT_NOTE',
    voucherNo: 'CN/25-26/001',
    partyGstin: '',
    subTotal: 1000,
    cgstAmount: 90,
    sgstAmount: 90,
    netAmount: 1180,
  });

  // Ageing converts export to INR
  const ageing = computePartyAgeingLedger([expInv], []);
  assert.equal(ageing[0].netBalance, 1180 * 84);

  // Tally XML balances debits & credits (sums to 0) and maps export as Sales
  const xml = generateTallyPrimeXml({ companyName: 'GVPL' } as CompanyInfo, [expInv, saleWithTcsTds]);
  assert.ok(xml.includes('VCHTYPE="Sales"'));
  assert.ok(xml.includes('Export Sales Account'));
  assert.ok(xml.includes('TCS Payable'));
  assert.ok(xml.includes('TDS Receivable'));
  assert.ok(xml.includes('Round Off'));
  const voucherBlocks = xml.split('<VOUCHER ').slice(1);
  voucherBlocks.forEach((blk) => {
    const amts = Array.from(blk.matchAll(/<AMOUNT>(-?[\d.]+)<\/AMOUNT>/g)).map((m) => Number(m[1]));
    const sum = amts.reduce((a, b) => a + b, 0);
    assert.ok(Math.abs(sum) < 0.05, `Expected balanced voucher sum 0, got ${sum}`);
  });

  // GSTR-1 includes EXPWP, CDNUR, derived POS
  const g1 = generateGstr1Csv([expInv, saleWithTcsTds, cn], VALID_MH_GSTIN);
  assert.ok(g1.includes('"EXPWP"'));
  assert.ok(g1.includes('"CDNUR"'));
  assert.ok(g1.includes('"27-Maharashtra"'));

  // GSTR-3B separates 3.1(b) zero-rated exports
  const g3b = generateGstr3bCsv([expInv, saleWithTcsTds]);
  assert.ok(g3b.includes('3.1(b)'));

  // Miracle Sales CSV preserves IGST for EXPWP
  const mSales = buildMiracleSalesCsv([expInv], { state: 'Gujarat' } as CompanyInfo);
  assert.ok(mSales.includes('18.00'));

  // Miracle GSTR-2B puts inter-state factory expense GST in IGST column
  const interExp: FactoryExpenseRecord = {
    id: 'fe1',
    expenseNo: 'FEX/25-26/001',
    expenseDate: '2026-04-10',
    category: 'FREIGHT',
    ledgerName: 'Freight',
    vendorName: 'MH Carrier',
    gstin: VALID_MH_GSTIN,
    taxableAmount: 1000,
    gstPercent: 18,
    gstAmount: 180,
    totalAmount: 1180,
    paymentMode: 'BANK',
    refNo: 'B1',
    itcEligible: true,
    status: 'PAID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
  };
  const m2b = buildMiracleGstr2bItcCsv([], [interExp], VALID_GJ_GSTIN);
  assert.ok(m2b.includes('0.00,0.00,180.00,180.00'));

  // Order Job Costing excludes cancelled, subtracts returnQty, uses tax-exclusive subTotal, converts Export INR
  const prcs = [
    { prcNo: 'PRC-1', soNo: 'SO-1', customerName: 'Gulf Oil LLC', productName: 'Gate Valve', qty: 10, status: 'OPEN' },
    { prcNo: 'PRC-C', soNo: 'SO-1', customerName: 'X', productName: 'Y', qty: 10, status: 'CANCELLED' },
  ] as unknown as PrcRecord[];
  const storeTxns = [
    { txnType: 'ISSUE_TO_PROD', prcNo: 'PRC-1', itemName: 'Body', qty: 10, returnQty: 2, status: 'APPROVED' },
  ] as unknown as StoreTxnRecord[];
  const items = [{ itemName: 'Body', price: 100 }] as ItemRecord[];
  const costRows = computeOrderJobCosting(
    prcs,
    [],
    storeTxns,
    [] as OutsourceChallanRecord[],
    items,
    [{ ...expInv, soOrPoNo: 'SO-1' }],
    []
  );
  assert.equal(costRows.length, 1);
  assert.equal(costRows[0].quotedValue, 1000 * 84);
  assert.equal(costRows[0].rmCost, 800);
});

test('Mixed-GST DC invoice calculation, cumulative partial 3-way match, and TDS amount validation', () => {
  const mixedDc: DispatchRecord = {
    id: 'dc_mix',
    recordType: 'CHALLAN',
    dispatchNo: 'DC/26-27/099',
    dispatchDate: '2026-04-12',
    customerName: 'Alpha Valves Pvt Ltd',
    customerGstin: VALID_GJ_GSTIN,
    soNo: 'SO/26-27/099',
    prcNo: 'PRC-99',
    productName: 'Mixed Valves',
    itemsJson: JSON.stringify([
      { itemCode: 'V1', itemName: 'Gasket 5%', qty: 2, price: 1000, discPercent: 10, gstPercent: 5 },
      { itemCode: 'V2', itemName: 'Body 18%', qty: 1, price: 1000, discPercent: 0, gstPercent: 18 },
    ]),
    totalQty: 3,
    status: 'DISPATCHED',
    memberUids: [],
    createdBy: 'u1',
  } as DispatchRecord;

  const mixedSoLocal: SalesDocRecord = {
    id: 'so_mix_l',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/099',
    gstType: 'LOCAL',
    itemsJson: mixedDc.itemsJson,
  } as SalesDocRecord;

  const localInv = buildInvoiceFromDispatchPlan({
    dc: mixedDc,
    salesDocs: [mixedSoLocal],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(localInv.isValid, true);
  // Line 1: 1800 @ 5% => 90 GST (45 + 45); Line 2: 1000 @ 18% => 180 GST (90 + 90); Total CGST=135, SGST=135
  assert.equal(localInv.voucher?.subTotal, 2800);
  assert.equal(localInv.voucher?.cgstAmount, 135);
  assert.equal(localInv.voucher?.sgstAmount, 135);
  assert.equal(localInv.voucher?.igstAmount, 0);

  const interInv = buildInvoiceFromDispatchPlan({
    dc: mixedDc,
    salesDocs: [{ ...mixedSoLocal, gstType: 'INTERSTATE' }],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
  });
  assert.equal(interInv.isValid, true);
  assert.equal(interInv.voucher?.cgstAmount, 0);
  assert.equal(interInv.voucher?.sgstAmount, 0);
  assert.equal(interInv.voucher?.igstAmount, 270);

  // Cumulative partial 3-way match against PO (10 @ 1000 + 18% = 11800) and GRN (accepted 10)
  const po = makePo();
  const grn = makeGrn();
  const partialBill1 = makeVoucher({
    id: 'pb_p1',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/25-26/101',
    partyName: 'Beta Castings',
    refDocNo: 'V-101',
    soOrPoNo: 'PO/25-26/001',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 4, rate: 1000, gstPercent: 18 }]),
    netAmount: 4720,
  });
  const m1 = evaluateThreeWayMatch({
    bill: partialBill1,
    purchaseDocs: [po],
    storeTxns: [grn],
    existingVouchers: [],
  });
  assert.equal(m1.isMatched, true);
  assert.ok(m1.warnings.some((w) => /partial/i.test(w)));

  const partialBill2 = makeVoucher({
    id: 'pb_p2',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/25-26/102',
    partyName: 'Beta Castings',
    refDocNo: 'V-102',
    soOrPoNo: 'PO/25-26/001',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 6, rate: 1000, gstPercent: 18 }]),
    netAmount: 7080,
  });
  const m2 = evaluateThreeWayMatch({
    bill: partialBill2,
    purchaseDocs: [po],
    storeTxns: [grn],
    existingVouchers: [partialBill1],
  });
  assert.equal(m2.isMatched, true);

  const overCumulative = makeVoucher({
    id: 'pb_p3',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/25-26/103',
    partyName: 'Beta Castings',
    refDocNo: 'V-103',
    soOrPoNo: 'PO/25-26/001',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 2, rate: 1000, gstPercent: 18 }]),
    netAmount: 2360,
  });
  const m3 = evaluateThreeWayMatch({
    bill: overCumulative,
    purchaseDocs: [po],
    storeTxns: [grn],
    existingVouchers: [partialBill1, partialBill2],
  });
  assert.equal(m3.status, 'MISMATCH');

  // TDS amount vs taxableBase * ratePercent / 100 tolerance check
  const tdsMismatch = validateTdsTcsEntry({
    record: {
      id: 'tds_bad',
      recordType: 'TDS_ENTRY',
      docNo: 'TDS/25-26/002',
      entryDate: '2026-04-10',
      chequeDate: '',
      chequeNo: '',
      bankName: '',
      partyName: 'Beta Castings',
      partyPan: 'AAKCG2599R',
      voucherRefNo: '',
      direction: 'DEDUCTED',
      tdsSection: '194C',
      taxableBase: 10000,
      ratePercent: 2,
      amount: 350, // expected 200
      challanNo: '',
      clearedDate: '',
      status: 'PENDING',
      remark: '',
      memberUids: [],
      createdBy: 'u1',
    },
    existingRecords: [],
  });
  assert.equal(tdsMismatch.isValid, false);
  assert.ok(tdsMismatch.hardErrors.some((e) => /does not match/i.test(e)));
});

test('Mixed-GST preserves per-line tax with freight/TCS/TDS and 3-way match blocks pending/rejected GRNs', () => {
  const mixedDc: DispatchRecord = {
    id: 'dc_mix_tcs',
    recordType: 'DELIVERY_CHALLAN',
    dispatchNo: 'DC/26-27/120',
    dispatchDate: '2026-04-12',
    customerName: 'Alpha Valves Pvt Ltd',
    customerGstin: VALID_GJ_GSTIN,
    soNo: 'SO/26-27/120',
    prcNo: 'PRC-120',
    productName: 'Mixed Valves',
    itemsJson: JSON.stringify([
      { itemCode: 'RM1', itemName: 'Gasket 5%', qty: 1, price: 1000, discPercent: 0, gstPercent: 5 },
      { itemCode: 'FG1', itemName: 'Valve 18%', qty: 1, price: 2000, discPercent: 0, gstPercent: 18 },
    ]),
    totalQty: 2,
    status: 'DISPATCHED',
    memberUids: [],
    createdBy: 'u1',
  } as DispatchRecord;

  const localSo = {
    id: 'so_mix_120',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/120',
    gstType: 'LOCAL',
    itemsJson: mixedDc.itemsJson,
  } as SalesDocRecord;

  const plan = buildInvoiceFromDispatchPlan({
    dc: mixedDc,
    salesDocs: [localSo],
    existingVouchers: [],
    todayIso: '2026-04-12',
    dueDateIso: '2026-05-12',
    tcsPercent: 0.1,
    tdsPercent: 1.0,
  });
  assert.equal(plan.isValid, true);
  assert.equal(plan.voucher?.subTotal, 3000);
  assert.equal(plan.voucher?.cgstAmount, 205);
  assert.equal(plan.voucher?.sgstAmount, 205);
  assert.equal(plan.voucher?.tdsAmount, 30);
  assert.equal(plan.voucher?.tcsAmount, 3.41);

  const direct = computeMixedGstVoucherTotals({
    lines: [
      { qty: 1, price: 1000, discPercent: 0, gstPercent: 5 } as SalesLineItem,
      { qty: 1, price: 2000, discPercent: 0, gstPercent: 18 } as SalesLineItem,
    ],
    gstType: 'CGST_SGST',
    freightAmount: 100,
    packingAmount: 50,
    freightPackingGstPercent: 18,
    applyRoundOff: false,
  });
  assert.equal(direct.taxableTotal, 3150);
  assert.equal(direct.cgstAmount, 218.5);
  assert.equal(direct.sgstAmount, 218.5);

  const po = makePo({ docNo: 'PO/26-27/010', orderQty: 10 });
  const pendingGrn = makeGrn({
    id: 'grn_pend',
    docNo: 'GRN/26-27/010',
    poNo: 'PO/26-27/010',
    acceptedQty: 0,
    status: 'PENDING_INSPECTION',
  });
  const rejectedGrn = makeGrn({
    id: 'grn_rej',
    docNo: 'GRN/26-27/011',
    poNo: 'PO/26-27/010',
    acceptedQty: 10,
    status: 'REJECTED',
  });
  const bill = makeVoucher({
    id: 'pb_block',
    voucherType: 'PURCHASE_BILL',
    voucherNo: 'PB/26-27/010',
    partyName: 'Beta Castings',
    refDocNo: 'INV-B1',
    soOrPoNo: 'PO/26-27/010',
    itemsJson: JSON.stringify([{ itemName: 'Valve Body', qty: 5, rate: 1000 }]),
    netAmount: 5900,
  });

  assert.equal(resolveGrnBillableAcceptedQty(pendingGrn), 0);
  assert.equal(resolveGrnBillableAcceptedQty(rejectedGrn), 0);
  const pendingMatch = evaluateThreeWayMatch({ bill, purchaseDocs: [po], storeTxns: [pendingGrn], existingVouchers: [] });
  assert.equal(pendingMatch.status, 'MISMATCH');
  assert.equal(pendingMatch.isMatched, false);
  const rejectedMatch = evaluateThreeWayMatch({ bill, purchaseDocs: [po], storeTxns: [rejectedGrn], existingVouchers: [] });
  assert.equal(rejectedMatch.status, 'NO_GRN');
  assert.equal(rejectedMatch.isMatched, false);
});
