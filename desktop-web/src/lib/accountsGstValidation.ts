import type {
  BankingComplianceRecord,
  DispatchRecord,
  FactoryExpenseRecord,
  FinanceVoucherRecord,
  PurchaseDocRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../types/erp';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { verifyIndianGstin } from '../data/gvplCatalogs';
import { verifyGstinChecksum } from './accountValidation';
import { parseSalesLines, type SalesLineItem } from './salesHelpers';

export interface AccountsGstCapabilities {
  canWrite: boolean;
  canModify: boolean;
  canDelete: boolean;
  isAdmin: boolean;
}

export interface AccountsValidationOutcome {
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface ThreeWayMatchResult {
  status: 'MATCHED' | 'MISMATCH' | 'NO_PO' | 'NO_GRN' | 'DUPLICATE_BILL' | 'NOT_APPLICABLE';
  poDoc?: PurchaseDocRecord;
  grnTxns: StoreTxnRecord[];
  poAmount: number;
  grnReceivedQty: number;
  billQty: number;
  varianceAmount: number;
  issues: string[];
  warnings: string[];
  isMatched: boolean;
}

export interface VoucherTotals {
  subTotal: number;
  freightAmount: number;
  packingAmount: number;
  taxableTotal: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  totalTax: number;
  tcsBase: number;
  tcsAmount: number;
  tdsAmount: number;
  grossBeforeRound: number;
  roundOffAmount: number;
  netAmount: number;
}

export interface InvoiceFromDcPlan {
  voucher?: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface SettlementValidationResult {
  normalizedAmount: number;
  newPaidAmount: number;
  newBalanceAmount: number;
  newStatus: 'UNPAID' | 'PARTIAL' | 'PAID';
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface ExportCrateSummary {
  crateNo: string;
  grossWtKg: number;
  netWtKg: number;
  cbm: number;
}

export const VALID_GST_SLABS = [0, 5, 12, 18, 28] as const;
export const VALID_TDS_SECTIONS = ['194C', '194J', '194Q', '194I', '194A', '194H', '206C', '206C(1H)'] as const;
export const SETTLEABLE_TYPES = new Set([
  'SALES_INVOICE',
  'EXPORT_INVOICE',
  'PURCHASE_BILL',
  'DEBIT_NOTE',
  'CREDIT_NOTE',
]);
const CANCELLED_STATUSES = new Set(['CANCELLED', 'SHORT_CLOSE', 'SHORT_CLOSED', 'REJECTED']);

const PAN_REGEX = /^[A-Z]{5}[0-9]{4}[A-Z]$/;
const IRN_HEX_REGEX = /^[0-9A-Fa-f]{64}$/;
const ISO_DATE_REGEX = /^\d{4}-\d{2}-\d{2}$/;
const DMY_DATE_REGEX = /^\d{2}-\d{2}-\d{4}$/;

export function round2(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.round(value * 100) / 100;
}

export function normalizeIsoDate(raw: string): string {
  const t = String(raw || '').trim();
  if (ISO_DATE_REGEX.test(t)) return t;
  if (DMY_DATE_REGEX.test(t)) {
    const [d, m, y] = t.split('-');
    return `${y}-${m}-${d}`;
  }
  return t;
}

export function isValidDateString(raw: string): boolean {
  const iso = normalizeIsoDate(raw);
  if (!ISO_DATE_REGEX.test(iso)) return false;
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

export function isDateAfterOrEqual(dateA: string, dateB: string): boolean {
  const a = normalizeIsoDate(dateA);
  const b = normalizeIsoDate(dateB);
  if (!isValidDateString(a) || !isValidDateString(b)) return true;
  return a >= b;
}

export function currentFinancialYear(dateStr?: string): string {
  const now = new Date();
  const fallback = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
  const iso = dateStr ? normalizeIsoDate(dateStr) : fallback;
  const parts = iso.split('-');
  const year = Number(parts[0]);
  const month = Number(parts[1]);
  const y = Number.isFinite(year) && year > 1900 ? year : now.getFullYear();
  const m = Number.isFinite(month) && month >= 1 && month <= 12 ? month : now.getMonth() + 1;
  const startYr = m >= 4 ? y % 100 : (y - 1) % 100;
  const endYr = (startYr + 1) % 100;
  return `${String(startYr).padStart(2, '0')}-${String(endYr).padStart(2, '0')}`;
}

export function hasIrn(v: Pick<FinanceVoucherRecord, 'irnNo'>): boolean {
  return Boolean(String(v.irnNo || '').trim());
}

export function isVoucherCancelled(v: Pick<FinanceVoucherRecord, 'status'>): boolean {
  return String(v.status || '').trim().toUpperCase() === 'CANCELLED';
}

export function isVoucherPaid(v: Pick<FinanceVoucherRecord, 'status'>): boolean {
  return String(v.status || '').trim().toUpperCase() === 'PAID';
}

export function isVoucherLocked(v: Pick<FinanceVoucherRecord, 'irnNo' | 'status'>): boolean {
  return hasIrn(v) || isVoucherCancelled(v) || isVoucherPaid(v);
}

export function voucherLockReason(v: Pick<FinanceVoucherRecord, 'irnNo' | 'status'>): string | null {
  if (hasIrn(v)) return 'e-Invoice IRN generated';
  if (isVoucherCancelled(v)) return 'Voucher is CANCELLED';
  if (isVoucherPaid(v)) return 'Voucher is PAID/Settled';
  return null;
}

export function canEditVoucher(
  v: Pick<FinanceVoucherRecord, 'irnNo' | 'status'>,
  caps: AccountsGstCapabilities,
): boolean {
  if (isVoucherLocked(v)) return caps.isAdmin;
  return caps.canModify || caps.isAdmin;
}

export function canDeleteVoucher(
  v: Pick<FinanceVoucherRecord, 'irnNo' | 'status'>,
  caps: AccountsGstCapabilities,
): boolean {
  if (isVoucherLocked(v)) return caps.isAdmin;
  return caps.canDelete || caps.isAdmin;
}

export function canCancelVoucher(
  v: Pick<FinanceVoucherRecord, 'irnNo' | 'status'>,
  caps: AccountsGstCapabilities,
): boolean {
  if (isVoucherCancelled(v)) return false;
  if (hasIrn(v) || isVoucherPaid(v)) return caps.isAdmin;
  return caps.canModify || caps.canDelete || caps.isAdmin;
}

export function canReopenVoucher(
  v: Pick<FinanceVoucherRecord, 'status'>,
  caps: AccountsGstCapabilities,
): boolean {
  return isVoucherCancelled(v) && caps.isAdmin;
}

export function voucherPrefix(voucherType: string): string {
  switch (String(voucherType || '').trim().toUpperCase()) {
    case 'SALES_INVOICE':
      return 'INV';
    case 'EXPORT_INVOICE':
      return 'EXP';
    case 'PURCHASE_BILL':
      return 'PB';
    case 'RECEIPT':
      return 'RCPT';
    case 'PAYMENT':
      return 'PAY';
    case 'CREDIT_NOTE':
      return 'CN';
    case 'DEBIT_NOTE':
      return 'DN';
    default:
      return 'VCH';
  }
}

export function nextSequentialDocNo(
  prefix: string,
  fy: string,
  existingNos: string[],
  minDigits = 3,
): string {
  const cleanPrefix = prefix.trim().toUpperCase();
  const cleanFy = fy.trim();
  const escaped = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const regex = new RegExp(`^${escaped(cleanPrefix)}/${escaped(cleanFy)}/(\\d+)$`, 'i');
  let maxSeq = 0;
  for (const no of existingNos) {
    const m = regex.exec(String(no || '').trim());
    if (!m) continue;
    const seq = Number.parseInt(m[1], 10);
    if (Number.isFinite(seq) && seq > maxSeq) maxSeq = seq;
  }
  return `${cleanPrefix}/${cleanFy}/${String(maxSeq + 1).padStart(minDigits, '0')}`;
}

export function nextVoucherDocNo(
  voucherType: string,
  fy: string,
  existingVouchers: Pick<FinanceVoucherRecord, 'voucherNo'>[],
): string {
  return nextSequentialDocNo(
    voucherPrefix(voucherType),
    fy,
    existingVouchers.map((v) => v.voucherNo),
  );
}

export function nextFactoryExpenseNo(
  fy: string,
  existingExpenses: Pick<FactoryExpenseRecord, 'expenseNo'>[],
): string {
  return nextSequentialDocNo(
    'FEX',
    fy,
    existingExpenses.map((e) => e.expenseNo),
  );
}

export function nextBankingDocNo(
  recordType: string,
  fy: string,
  existingRecords: Pick<BankingComplianceRecord, 'docNo'>[],
): string {
  const prefix =
    recordType.toUpperCase() === 'PDC_CHEQUE'
      ? 'PDC'
      : recordType.toUpperCase() === 'BANK_RECON'
        ? 'BRS'
        : recordType.toUpperCase() === 'TDS_ENTRY'
          ? 'TDS'
          : 'BNK';
  return nextSequentialDocNo(
    prefix,
    fy,
    existingRecords.map((r) => r.docNo),
  );
}

/**
 * Standardized across Android & Desktop Web: TCS base = (subTotal + freight + packing + tax).
 */
export function computeVoucherTotals(params: {
  subTotal: number;
  freightAmount?: number;
  packingAmount?: number;
  gstType?: string;
  gstPercent?: number;
  tcsPercent?: number;
  tdsAmount?: number;
  applyRoundOff?: boolean;
}): VoucherTotals {
  const sub = Number.isFinite(params.subTotal) && params.subTotal > 0 ? params.subTotal : 0;
  const freight =
    params.freightAmount && Number.isFinite(params.freightAmount) && params.freightAmount > 0
      ? params.freightAmount
      : 0;
  const packing =
    params.packingAmount && Number.isFinite(params.packingAmount) && params.packingAmount > 0
      ? params.packingAmount
      : 0;
  const gstPct =
    params.gstPercent !== undefined && Number.isFinite(params.gstPercent) && params.gstPercent > 0
      ? params.gstPercent
      : 0;
  const tcsPct =
    params.tcsPercent && Number.isFinite(params.tcsPercent) && params.tcsPercent > 0 ? params.tcsPercent : 0;
  const tds =
    params.tdsAmount && Number.isFinite(params.tdsAmount) && params.tdsAmount > 0 ? params.tdsAmount : 0;
  const applyRoundOff = params.applyRoundOff ?? true;

  const taxableTotal = round2(sub + freight + packing);
  const normGst = String(params.gstType || 'CGST_SGST').trim().toUpperCase();
  const cgstAmount = normGst === 'CGST_SGST' ? round2((taxableTotal * (gstPct / 2)) / 100) : 0;
  const sgstAmount = normGst === 'CGST_SGST' ? round2((taxableTotal * (gstPct / 2)) / 100) : 0;
  const igstAmount = normGst === 'IGST' ? round2((taxableTotal * gstPct) / 100) : 0;
  const totalTax = round2(cgstAmount + sgstAmount + igstAmount);

  // Sec 206C(1H) GST-inclusive TCS base standardized across Android & Desktop Web
  const tcsBase = round2(taxableTotal + totalTax);
  const tcsAmount = round2((tcsBase * tcsPct) / 100);
  const grossBeforeRound = round2(tcsBase + tcsAmount - tds);
  const netAmount = applyRoundOff ? Math.round(grossBeforeRound) : grossBeforeRound;
  const roundOffAmount = round2(netAmount - grossBeforeRound);

  return {
    subTotal: round2(sub),
    freightAmount: round2(freight),
    packingAmount: round2(packing),
    taxableTotal,
    cgstAmount,
    sgstAmount,
    igstAmount,
    totalTax,
    tcsBase,
    tcsAmount,
    tdsAmount: round2(tds),
    grossBeforeRound,
    roundOffAmount,
    netAmount: round2(netAmount),
  };
}

/**
 * Line-wise mixed-GST voucher calculator preserving per-item GST slabs (e.g. 5% + 12% + 18%).
 * Freight & packing default to the weighted-average line GST rate unless explicitly overridden.
 */
export function computeMixedGstVoucherTotals(params: {
  lines: SalesLineItem[];
  gstType?: string;
  freightAmount?: number;
  packingAmount?: number;
  freightPackingGstPercent?: number;
  fallbackGstPercent?: number;
  tcsPercent?: number;
  tdsAmount?: number;
  applyRoundOff?: boolean;
}): VoucherTotals {
  const normGst = String(params.gstType || 'CGST_SGST').trim().toUpperCase();
  const fallbackGst =
    params.fallbackGstPercent !== undefined && Number.isFinite(params.fallbackGstPercent) && params.fallbackGstPercent >= 0
      ? params.fallbackGstPercent
      : 18;
  if (!params.lines || params.lines.length === 0) {
    const effPct =
      normGst === 'EXEMPT'
        ? 0
        : params.freightPackingGstPercent !== undefined && Number.isFinite(params.freightPackingGstPercent)
          ? params.freightPackingGstPercent
          : fallbackGst;
    return computeVoucherTotals({
      subTotal: 0,
      freightAmount: params.freightAmount,
      packingAmount: params.packingAmount,
      gstType: params.gstType,
      gstPercent: effPct,
      tcsPercent: params.tcsPercent,
      tdsAmount: params.tdsAmount,
      applyRoundOff: params.applyRoundOff,
    });
  }
  const freight =
    params.freightAmount && Number.isFinite(params.freightAmount) && params.freightAmount > 0
      ? params.freightAmount
      : 0;
  const packing =
    params.packingAmount && Number.isFinite(params.packingAmount) && params.packingAmount > 0
      ? params.packingAmount
      : 0;
  const tcsPct =
    params.tcsPercent && Number.isFinite(params.tcsPercent) && params.tcsPercent > 0 ? params.tcsPercent : 0;
  const tds =
    params.tdsAmount && Number.isFinite(params.tdsAmount) && params.tdsAmount > 0 ? params.tdsAmount : 0;
  const applyRoundOff = params.applyRoundOff ?? true;

  let subTotalRaw = 0;
  let cgstRaw = 0;
  let sgstRaw = 0;
  let igstRaw = 0;
  params.lines.forEach((ln) => {
    const qty = Number.isFinite(ln.qty) && ln.qty > 0 ? ln.qty : 0;
    const price = Number.isFinite(ln.price) && ln.price > 0 ? ln.price : 0;
    const gross = qty * price;
    const disc = Number.isFinite(ln.discPercent) ? Math.min(100, Math.max(0, ln.discPercent)) : 0;
    const lineTaxable = round2(gross - (gross * disc) / 100);
    const lineGstPct =
      normGst === 'EXEMPT' ? 0 : Number.isFinite(ln.gstPercent) && ln.gstPercent > 0 ? ln.gstPercent : 0;
    subTotalRaw += lineTaxable;
    if (normGst === 'CGST_SGST') {
      const halfTax = round2((lineTaxable * (lineGstPct / 2)) / 100);
      cgstRaw += halfTax;
      sgstRaw += halfTax;
    } else if (normGst === 'IGST') {
      igstRaw += round2((lineTaxable * lineGstPct) / 100);
    }
  });

  const fpTotal = round2(freight + packing);
  if (fpTotal > 0 && normGst !== 'EXEMPT') {
    const lineTaxSum = cgstRaw + sgstRaw + igstRaw;
    const fpRate =
      params.freightPackingGstPercent !== undefined &&
      Number.isFinite(params.freightPackingGstPercent) &&
      params.freightPackingGstPercent >= 0
        ? params.freightPackingGstPercent
        : subTotalRaw > 0
          ? (lineTaxSum / subTotalRaw) * 100
          : fallbackGst;
    if (normGst === 'CGST_SGST') {
      const halfFp = round2((fpTotal * (fpRate / 2)) / 100);
      cgstRaw += halfFp;
      sgstRaw += halfFp;
    } else if (normGst === 'IGST') {
      igstRaw += round2((fpTotal * fpRate) / 100);
    }
  }

  const subTotal = round2(subTotalRaw);
  const taxableTotal = round2(subTotal + freight + packing);
  const cgstAmount = round2(cgstRaw);
  const sgstAmount = round2(sgstRaw);
  const igstAmount = round2(igstRaw);
  const totalTax = round2(cgstAmount + sgstAmount + igstAmount);
  const tcsBase = round2(taxableTotal + totalTax);
  const tcsAmount = round2((tcsBase * tcsPct) / 100);
  const grossBeforeRound = round2(tcsBase + tcsAmount - tds);
  const netAmount = applyRoundOff ? Math.round(grossBeforeRound) : grossBeforeRound;
  const roundOffAmount = round2(netAmount - grossBeforeRound);

  return {
    subTotal,
    freightAmount: round2(freight),
    packingAmount: round2(packing),
    taxableTotal,
    cgstAmount,
    sgstAmount,
    igstAmount,
    totalTax,
    tcsBase,
    tcsAmount,
    tdsAmount: round2(tds),
    grossBeforeRound,
    roundOffAmount,
    netAmount: round2(netAmount),
  };
}

const NON_BILLABLE_GRN_STATUSES: ReadonlySet<string> = new Set([
  'REJECTED',
  'HOLD',
  'QC_HOLD',
  'PENDING',
  'PENDING_INSPECTION',
  'INWARD_PENDING',
  'DRAFT',
]);

export function resolveGrnBillableAcceptedQty(grn: StoreTxnRecord): number {
  const statusUpper = String(grn.status || '').trim().toUpperCase();
  if (NON_BILLABLE_GRN_STATUSES.has(statusUpper)) return 0;
  const acc = Number(grn.acceptedQty);
  if (Number.isFinite(acc) && acc > 0) return acc;
  const rej = Number(grn.rejectedQty || 0);
  const missed = Number(grn.missedQty || 0);
  const scrap = Number(grn.scrapQty || 0);
  if (rej > 0 || missed > 0 || scrap > 0) return 0;
  const qty = Number(grn.qty);
  return Number.isFinite(qty) && qty > 0 ? qty : 0;
}

export function isValidGstSlab(gstPercent: number): boolean {
  return Number.isFinite(gstPercent) && VALID_GST_SLABS.some((s) => Math.abs(s - gstPercent) < 0.001);
}

export function validateGstinField(
  gstin: string,
  label = 'GSTIN',
  required = false,
): { errors: string[]; warnings: string[] } {
  const errors: string[] = [];
  const warnings: string[] = [];
  const clean = String(gstin || '').trim().toUpperCase().replace(/\s+/g, '');
  if (!clean) {
    if (required) errors.push(`${label} is required.`);
    return { errors, warnings };
  }
  if (clean === 'URP' || clean === 'UNREGISTERED') {
    if (required) errors.push(`Registered ${label} is required (cannot be URP).`);
    return { errors, warnings };
  }
  const res = verifyIndianGstin(clean);
  if (!res.valid) {
    errors.push(`${label} is invalid: ${res.message}`);
  } else if (!verifyGstinChecksum(clean)) {
    errors.push(`${label} check digit failed. Please verify the 15th character of ${clean}.`);
  }
  return { errors, warnings };
}

export function validatePanField(
  pan: string,
  gstin = '',
  required = true,
): { errors: string[]; warnings: string[] } {
  const errors: string[] = [];
  const warnings: string[] = [];
  const cleanPan = String(pan || '').trim().toUpperCase().replace(/\s+/g, '');
  if (!cleanPan) {
    if (required) errors.push('Party PAN is required (format AAAAA9999A).');
    return { errors, warnings };
  }
  if (!PAN_REGEX.test(cleanPan)) {
    errors.push(`Invalid PAN format '${cleanPan}'. Expected 5 letters + 4 digits + 1 letter (e.g., AAKCG2599R).`);
  }
  const cleanGstin = String(gstin || '').trim().toUpperCase().replace(/\s+/g, '');
  if (cleanGstin.length === 15) {
    const embeddedPan = cleanGstin.slice(2, 12);
    if (PAN_REGEX.test(cleanPan) && embeddedPan !== cleanPan) {
      warnings.push(`PAN (${cleanPan}) differs from GSTIN-embedded PAN (${embeddedPan}).`);
    }
  }
  return { errors, warnings };
}

export function isValidIrn(raw: string): boolean {
  return IRN_HEX_REGEX.test(String(raw || '').trim());
}

export function parseExportCrates(json?: string): ExportCrateSummary[] {
  if (!json) return [];
  try {
    const arr = JSON.parse(json);
    if (!Array.isArray(arr)) return [];
    return arr.map((o, idx) => ({
      crateNo: String(o?.crateNo || `CR-${idx + 1}`),
      grossWtKg: Number.isFinite(Number(o?.grossWtKg ?? o?.grossWeightKg))
        ? Number(o?.grossWtKg ?? o?.grossWeightKg)
        : 0,
      netWtKg: Number.isFinite(Number(o?.netWtKg ?? o?.netWeightKg))
        ? Number(o?.netWtKg ?? o?.netWeightKg)
        : 0,
      cbm: Number.isFinite(Number(o?.cbm)) ? Number(o?.cbm) : 0,
    }));
  } catch {
    return [];
  }
}

export function evaluateThreeWayMatch(params: {
  bill: Pick<
    FinanceVoucherRecord,
    'id' | 'voucherType' | 'voucherNo' | 'partyName' | 'refDocNo' | 'soOrPoNo' | 'itemsJson' | 'netAmount'
  >;
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  existingVouchers: FinanceVoucherRecord[];
  amountTolerance?: number;
}): ThreeWayMatchResult {
  const { bill, purchaseDocs, storeTxns, existingVouchers, amountTolerance = 10 } = params;
  if (String(bill.voucherType || '').toUpperCase() !== 'PURCHASE_BILL') {
    return {
      status: 'NOT_APPLICABLE',
      grnTxns: [],
      poAmount: 0,
      grnReceivedQty: 0,
      billQty: 0,
      varianceAmount: 0,
      issues: [],
      warnings: [],
      isMatched: false,
    };
  }
  const issues: string[] = [];
  const warnings: string[] = [];

  const refClean = String(bill.refDocNo || '').trim().toLowerCase();
  const partyClean = String(bill.partyName || '').trim().toLowerCase();
  if (refClean && partyClean) {
    const dup = existingVouchers.find(
      (it) =>
        it.id !== bill.id &&
        it.voucherType === 'PURCHASE_BILL' &&
        !isVoucherCancelled(it) &&
        it.partyName.trim().toLowerCase() === partyClean &&
        it.refDocNo.trim().toLowerCase() === refClean,
    );
    if (dup) {
      issues.push(`Duplicate vendor bill ref '${bill.refDocNo}' already logged under ${dup.voucherNo}.`);
      return {
        status: 'DUPLICATE_BILL',
        grnTxns: [],
        poAmount: 0,
        grnReceivedQty: 0,
        billQty: 0,
        varianceAmount: 0,
        issues,
        warnings,
        isMatched: false,
      };
    }
  }

  const poNo = String(bill.soOrPoNo || '').trim();
  if (!poNo) {
    issues.push('Purchase Order (PO) reference is missing for 3-way match.');
    return {
      status: 'NO_PO',
      grnTxns: [],
      poAmount: 0,
      grnReceivedQty: 0,
      billQty: 0,
      varianceAmount: 0,
      issues,
      warnings,
      isMatched: false,
    };
  }

  const po = purchaseDocs.find(
    (it) =>
      it.docType === 'PO' &&
      it.docNo.trim().toLowerCase() === poNo.toLowerCase() &&
      !CANCELLED_STATUSES.has(String(it.status || '').trim().toUpperCase()),
  );
  if (!po) {
    issues.push(`Active PO '${poNo}' not found (check PO number or cancelled/rejected status).`);
    return {
      status: 'NO_PO',
      grnTxns: [],
      poAmount: 0,
      grnReceivedQty: 0,
      billQty: 0,
      varianceAmount: 0,
      issues,
      warnings,
      isMatched: false,
    };
  }

  const grnTxns = storeTxns.filter(
    (it) =>
      it.txnType === 'GRN' &&
      String(it.poNo || '').trim().toLowerCase() === poNo.toLowerCase() &&
      !CANCELLED_STATUSES.has(String(it.status || '').trim().toUpperCase()),
  );
  if (grnTxns.length === 0) {
    issues.push(`No active GRN posted against PO '${poNo}'.`);
    return {
      status: 'NO_GRN',
      poDoc: po,
      grnTxns: [],
      poAmount: round2(po.netAmount),
      grnReceivedQty: 0,
      billQty: 0,
      varianceAmount: round2(bill.netAmount - po.netAmount),
      issues,
      warnings,
      isMatched: false,
    };
  }

  if (
    po.partyName &&
    bill.partyName &&
    po.partyName.trim().toLowerCase() !== bill.partyName.trim().toLowerCase()
  ) {
    issues.push(`Supplier mismatch: bill is for '${bill.partyName}' but PO '${poNo}' belongs to '${po.partyName}'.`);
  }

  const grnReceivedQty = round2(
    grnTxns.reduce((sum, it) => sum + resolveGrnBillableAcceptedQty(it), 0),
  );
  if (grnReceivedQty <= 0) {
    const blockedSummary = grnTxns
      .map((it) => `${it.docNo || 'GRN'} (${it.status || 'UNINSPECTED'})`)
      .join(', ');
    issues.push(`GRN(s) against PO '${poNo}' have 0 billable accepted quantity (${blockedSummary}).`);
  }
  const poLinesQty = round2(
    parsePurchaseLineItems(po).reduce((sum, ln) => sum + Math.max(0, ln.qty || 0), 0),
  );
  const poExpectedQty = poLinesQty > 0 ? poLinesQty : round2(Math.max(0, Number(po.orderQty) || 0));

  const billLines = parseSalesLines(bill.itemsJson);
  const billQty = round2(billLines.reduce((s, l) => s + Math.max(0, l.qty || 0), 0));

  const priorBills = existingVouchers.filter(
    (it) =>
      it.id !== bill.id &&
      String(it.voucherType || '').toUpperCase() === 'PURCHASE_BILL' &&
      !isVoucherCancelled(it) &&
      String(it.soOrPoNo || '').trim().toLowerCase() === poNo.toLowerCase(),
  );
  const priorBilledQty = round2(
    priorBills.reduce(
      (sum, pv) => sum + parseSalesLines(pv.itemsJson).reduce((s, l) => s + Math.max(0, l.qty || 0), 0),
      0,
    ),
  );
  const priorBilledAmt = round2(priorBills.reduce((sum, pv) => sum + Math.max(0, pv.netAmount || 0), 0));
  const cumQty = round2(priorBilledQty + billQty);
  const cumAmt = round2(priorBilledAmt + bill.netAmount);

  if (cumQty > 0 && grnReceivedQty > 0 && cumQty > grnReceivedQty + 0.001) {
    issues.push(
      priorBilledQty > 0
        ? `Cumulative billed quantity (${cumQty}: prior ${priorBilledQty} + current ${billQty}) exceeds GRN accepted quantity (${grnReceivedQty}).`
        : `Billed quantity (${billQty}) exceeds GRN accepted quantity (${grnReceivedQty}).`,
    );
  }

  const varianceAmount = round2(cumAmt - po.netAmount);
  if (po.netAmount > 0) {
    if (cumAmt > po.netAmount + amountTolerance) {
      issues.push(
        priorBilledAmt > 0
          ? `Cumulative billed amount (₹${cumAmt.toFixed(2)} = prior ₹${priorBilledAmt.toFixed(2)} + current ₹${bill.netAmount.toFixed(2)}) exceeds PO amount (₹${po.netAmount.toFixed(2)}) by ₹${varianceAmount.toFixed(2)} (tolerance ₹${amountTolerance}).`
          : `Bill amount (₹${bill.netAmount.toFixed(2)}) differs from PO amount (₹${po.netAmount.toFixed(2)}) by ₹${Math.abs(varianceAmount).toFixed(2)} (tolerance ₹${amountTolerance}).`,
      );
    } else if (cumAmt < po.netAmount - amountTolerance) {
      const isPartialBill =
        priorBills.length > 0 ||
        (billQty > 0 && grnReceivedQty > 0 && cumQty < grnReceivedQty - 0.001) ||
        (billQty > 0 && poExpectedQty > 0 && cumQty < poExpectedQty - 0.001);
      if (isPartialBill) {
        const pending = round2(po.netAmount - cumAmt);
        warnings.push(
          `Partial billing active against PO '${poNo}': cumulative ₹${cumAmt.toFixed(2)} billed of ₹${po.netAmount.toFixed(2)} (₹${pending.toFixed(2)} remaining).`,
        );
      } else {
        issues.push(
          `Bill amount (₹${bill.netAmount.toFixed(2)}) differs from PO amount (₹${po.netAmount.toFixed(2)}) by ₹${Math.abs(varianceAmount).toFixed(2)} (tolerance ₹${amountTolerance}).`,
        );
      }
    } else if (Math.abs(varianceAmount) > 0.01) {
      warnings.push(`Minor rounding variance of ₹${varianceAmount.toFixed(2)} vs PO.`);
    }
  }

  const isMatched = issues.length === 0;
  return {
    status: isMatched ? 'MATCHED' : 'MISMATCH',
    poDoc: po,
    grnTxns,
    poAmount: round2(po.netAmount),
    grnReceivedQty,
    billQty,
    varianceAmount,
    issues,
    warnings,
    isMatched,
  };
}

export function validateVoucher(params: {
  voucher: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  existingVouchers: FinanceVoucherRecord[];
  purchaseDocs?: PurchaseDocRecord[];
  storeTxns?: StoreTxnRecord[];
  isEdit?: boolean;
  previousVoucher?: FinanceVoucherRecord | null;
  gstPercent?: number;
  isAdmin?: boolean;
  overrideReason?: string;
  strictThreeWay?: boolean;
}): AccountsValidationOutcome {
  const {
    voucher,
    existingVouchers,
    purchaseDocs = [],
    storeTxns = [],
    isEdit = false,
    previousVoucher = null,
    gstPercent,
    isAdmin = false,
    overrideReason = '',
    strictThreeWay = true,
  } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const vType = String(voucher.voucherType || '').trim().toUpperCase();

  if (isEdit && previousVoucher && isVoucherLocked(previousVoucher)) {
    if (!isAdmin) {
      hardErrors.push(
        `Voucher ${previousVoucher.voucherNo} is locked (${voucherLockReason(previousVoucher)}). Admin override required.`,
      );
    } else if (!overrideReason.trim()) {
      hardErrors.push(`Admin override reason is required to modify locked voucher ${previousVoucher.voucherNo}.`);
    }
  }

  if (!String(voucher.partyName || '').trim()) hardErrors.push('Party name is required.');
  if (!voucher.voucherDate || !isValidDateString(voucher.voucherDate)) {
    hardErrors.push('Valid voucher date (YYYY-MM-DD) is required.');
  }
  if (voucher.dueDate) {
    if (!isValidDateString(voucher.dueDate)) {
      hardErrors.push('Invalid due date format (use YYYY-MM-DD).');
    } else if (!isDateAfterOrEqual(voucher.dueDate, voucher.voucherDate)) {
      hardErrors.push('Due date cannot be earlier than voucher date.');
    }
  }

  const isExport = Boolean(voucher.isExport) || vType === 'EXPORT_INVOICE';
  if (!isExport && voucher.gstType !== 'EXEMPT' && String(voucher.partyGstin || '').trim()) {
    const g = validateGstinField(voucher.partyGstin, 'Party GSTIN', false);
    hardErrors.push(...g.errors);
    softWarnings.push(...g.warnings);
  }

  if (gstPercent !== undefined && !isValidGstSlab(gstPercent)) {
    hardErrors.push(`GST slab ${gstPercent}% is invalid. Use 0%, 5%, 12%, 18%, or 28%.`);
  }

  if (!Number.isFinite(voucher.netAmount) || voucher.netAmount <= 0) {
    hardErrors.push('Net voucher amount must be greater than zero.');
  }
  if (['SALES_INVOICE', 'EXPORT_INVOICE', 'PURCHASE_BILL', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(vType)) {
    if (!Number.isFinite(voucher.subTotal) || voucher.subTotal <= 0) {
      hardErrors.push('Taxable subtotal must be greater than zero.');
    }
  }
  if (
    voucher.freightAmount < 0 ||
    voucher.packingAmount < 0 ||
    voucher.tcsAmount < 0 ||
    voucher.tdsAmount < 0
  ) {
    hardErrors.push('Freight, packing, TCS, and TDS amounts cannot be negative.');
  }
  if (voucher.paidAmount < 0) {
    hardErrors.push('Paid amount cannot be negative.');
  }
  if (voucher.netAmount > 0 && voucher.paidAmount > voucher.netAmount + 0.01) {
    hardErrors.push(
      `Paid amount (₹${voucher.paidAmount.toFixed(2)}) cannot exceed Net amount (₹${voucher.netAmount.toFixed(2)}).`,
    );
  }

  const vNoClean = String(voucher.voucherNo || '').trim().toLowerCase();
  if (vNoClean) {
    const dup = existingVouchers.find(
      (it) => it.id !== voucher.id && it.voucherNo.trim().toLowerCase() === vNoClean,
    );
    if (dup) hardErrors.push(`Voucher number '${voucher.voucherNo}' already exists.`);
  }

  if ((vType === 'CREDIT_NOTE' || vType === 'DEBIT_NOTE') && !String(voucher.refDocNo || '').trim()) {
    hardErrors.push(`Reference invoice/bill number is required for ${vType.replace('_', ' ')}.`);
  }

  if (vType === 'PURCHASE_BILL') {
    const match = evaluateThreeWayMatch({
      bill: { ...voucher, id: voucher.id || '' },
      purchaseDocs,
      storeTxns,
      existingVouchers,
    });
    if (match.status === 'DUPLICATE_BILL') {
      hardErrors.push(...match.issues);
    } else if (!match.isMatched && strictThreeWay) {
      if (isAdmin && overrideReason.trim()) {
        softWarnings.push(...match.issues.map((i) => `Admin Override: ${i}`));
      } else {
        hardErrors.push(...match.issues);
      }
    } else {
      softWarnings.push(...match.issues);
    }
    softWarnings.push(...match.warnings);
  }

  const uErr = Array.from(new Set(hardErrors));
  const uWarn = Array.from(new Set(softWarnings));
  return { hardErrors: uErr, softWarnings: uWarn, isValid: uErr.length === 0 };
}

export function validateExportInvoice(params: {
  voucher: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  existingVouchers: FinanceVoucherRecord[];
  isEdit?: boolean;
  previousVoucher?: FinanceVoucherRecord | null;
  isAdmin?: boolean;
  overrideReason?: string;
}): AccountsValidationOutcome {
  const base = validateVoucher({
    ...params,
    voucher: { ...params.voucher, voucherType: 'EXPORT_INVOICE', isExport: true },
    strictThreeWay: false,
  });
  const hardErrors = [...base.hardErrors];
  const softWarnings = [...base.softWarnings];
  const v = params.voucher;

  const cur = String(v.currency || '').trim().toUpperCase();
  if (!cur || cur === 'INR') {
    hardErrors.push('Export invoice currency must be a foreign currency (e.g., USD, EUR, GBP).');
  }
  if (!v.exchangeRate || !Number.isFinite(v.exchangeRate) || v.exchangeRate <= 0) {
    hardErrors.push('Exchange rate must be greater than zero.');
  }
  if (!String(v.portOfLoading || '').trim()) hardErrors.push('Port of loading is required for export invoices.');
  if (!String(v.portOfDischarge || '').trim()) hardErrors.push('Port of discharge is required for export invoices.');
  if (!String(v.incoterms || '').trim()) hardErrors.push('Incoterms (FOB, CIF, EXW, DDP, etc.) are required.');

  const lutOrIgst = String(v.lutOrIgstType || '').trim().toUpperCase();
  if (lutOrIgst && lutOrIgst !== 'LUT' && lutOrIgst !== 'IGST' && !lutOrIgst.includes('EXP')) {
    hardErrors.push('LUT / IGST treatment must be LUT (Zero-Rated) or IGST (With Tax).');
  }

  const lines = parseSalesLines(v.itemsJson);
  if (lines.length === 0) {
    hardErrors.push('At least one export line item with qty and rate is required.');
  } else {
    lines.forEach((line, idx) => {
      if (line.qty <= 0) hardErrors.push(`Line ${idx + 1} (${line.itemName}): quantity must be greater than zero.`);
      if (line.price <= 0) hardErrors.push(`Line ${idx + 1} (${line.itemName}): unit rate must be greater than zero.`);
      if (String(line.hsnCode || '').trim().length < 4) {
        softWarnings.push(`Line ${idx + 1} (${line.itemName}): HSN/HS code should be at least 4 digits.`);
      }
    });
  }

  const crates = parseExportCrates(v.packingCratesJson);
  crates.forEach((c, idx) => {
    const label = c.crateNo || `#${idx + 1}`;
    if (c.grossWtKg < 0 || c.netWtKg < 0) hardErrors.push(`Crate ${label}: weights cannot be negative.`);
    if (c.grossWtKg > 0 && c.netWtKg > 0 && c.grossWtKg + 0.001 < c.netWtKg) {
      hardErrors.push(`Crate ${label}: gross weight cannot be less than net weight.`);
    }
    if (c.cbm <= 0 && (c.grossWtKg > 0 || c.netWtKg > 0)) {
      softWarnings.push(`Crate ${label}: CBM volume is zero.`);
    }
  });

  const uErr = Array.from(new Set(hardErrors));
  const uWarn = Array.from(new Set(softWarnings));
  return { hardErrors: uErr, softWarnings: uWarn, isValid: uErr.length === 0 };
}

export function buildInvoiceFromDispatchPlan(params: {
  dc: DispatchRecord;
  salesDocs: SalesDocRecord[];
  existingVouchers: FinanceVoucherRecord[];
  todayIso: string;
  dueDateIso: string;
  gstType?: 'CGST_SGST' | 'IGST' | 'EXEMPT';
  defaultGstPercent?: number;
  freightAmount?: number;
  packingAmount?: number;
  tcsPercent?: number;
  tdsPercent?: number;
}): InvoiceFromDcPlan {
  const {
    dc,
    salesDocs,
    existingVouchers,
    todayIso,
    dueDateIso,
    gstType = 'CGST_SGST',
    defaultGstPercent = 18,
    freightAmount = 0,
    packingAmount = 0,
    tcsPercent = 0,
    tdsPercent = 0,
  } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  if (String(dc.status || '').trim().toUpperCase() === 'CANCELLED') {
    return {
      hardErrors: [`Delivery Challan ${dc.dispatchNo} is CANCELLED and cannot be billed.`],
      softWarnings: [],
      isValid: false,
    };
  }
  const alreadyBilled = existingVouchers.find(
    (it) =>
      !isVoucherCancelled(it) &&
      (it.voucherType === 'SALES_INVOICE' || it.voucherType === 'EXPORT_INVOICE') &&
      (it.refDocNo.trim().toLowerCase() === dc.dispatchNo.trim().toLowerCase() ||
        (dc.invoiceNo && it.voucherNo.trim().toLowerCase() === dc.invoiceNo.trim().toLowerCase())),
  );
  if (alreadyBilled) {
    return {
      hardErrors: [`Delivery Challan ${dc.dispatchNo} is already billed under ${alreadyBilled.voucherNo}.`],
      softWarnings: [],
      isValid: false,
    };
  }

  const matchingSo = salesDocs.find(
    (it) => it.docType === 'SALES_ORDER' && dc.soNo && it.docNo.trim().toLowerCase() === dc.soNo.trim().toLowerCase(),
  );
  const soLines = matchingSo ? parseSalesLines(matchingSo.itemsJson) : [];
  const dcLines = parseSalesLines(dc.itemsJson);

  const resolvedLines: SalesLineItem[] = [];
  if (dcLines.length > 0) {
    dcLines.forEach((line, idx) => {
      const matchedSoLine =
        soLines.find(
          (sl) =>
            (line.itemCode && sl.itemCode.toLowerCase() === line.itemCode.toLowerCase()) ||
            sl.itemName.toLowerCase() === line.itemName.toLowerCase(),
        ) || soLines[idx];
      const qty = line.qty > 0 ? line.qty : 0;
      const rate = line.price > 0 ? line.price : matchedSoLine && matchedSoLine.price > 0 ? matchedSoLine.price : 0;
      const gstPct =
        line.gstPercent > 0
          ? line.gstPercent
          : matchedSoLine && matchedSoLine.gstPercent > 0
            ? matchedSoLine.gstPercent
            : defaultGstPercent;
      if (qty <= 0) hardErrors.push(`Line ${idx + 1} (${line.itemName}): quantity must be greater than zero.`);
      if (rate <= 0) {
        hardErrors.push(
          `Line ${idx + 1} (${line.itemName}): missing unit rate (not found on DC or SO ${dc.soNo || '—'}). Enter rate manually before billing.`,
        );
      }
      resolvedLines.push({
        ...line,
        qty,
        price: rate,
        gstPercent: gstPct,
        hsnCode: line.hsnCode || matchedSoLine?.hsnCode || '84818030',
        uom: line.uom || matchedSoLine?.uom || 'NOS',
      });
    });
  } else {
    const qty = Number(dc.totalQty || 0);
    const itemName = String(dc.productName || '').trim() || soLines[0]?.itemName || '';
    if (!itemName) hardErrors.push(`Delivery Challan ${dc.dispatchNo} has no item name or line items.`);
    if (qty <= 0) hardErrors.push(`Delivery Challan ${dc.dispatchNo} quantity must be greater than zero.`);
    const matchedSoLine =
      soLines.find((sl) => itemName && sl.itemName.toLowerCase() === itemName.toLowerCase()) || soLines[0];
    const rate = matchedSoLine?.price || 0;
    if (rate <= 0) {
      hardErrors.push(
        `Unit rate not found for '${itemName || dc.dispatchNo}' on linked SO ${dc.soNo || '—'}. Create invoice manually with verified rate.`,
      );
    }
    if (hardErrors.length === 0) {
      resolvedLines.push({
        itemId: matchedSoLine?.itemId || '',
        itemCode: matchedSoLine?.itemCode || '',
        itemName,
        partDrgNo: matchedSoLine?.partDrgNo || '',
        materialGrade: matchedSoLine?.materialGrade || '',
        hsnCode: matchedSoLine?.hsnCode || '84818030',
        uom: matchedSoLine?.uom || 'NOS',
        fgWeightKg: matchedSoLine?.fgWeightKg || 0,
        annualVol: matchedSoLine?.annualVol || 0,
        moqQty: matchedSoLine?.moqQty || 1,
        qty,
        price: rate,
        toolCost: 0,
        discPercent: 0,
        gstPercent: matchedSoLine?.gstPercent && matchedSoLine.gstPercent > 0 ? matchedSoLine.gstPercent : defaultGstPercent,
        revisionNo: '',
        drawingReceipt: 'NO',
        deliveryDate: '',
        remark: '',
      });
    }
  }

  if (hardErrors.length > 0) {
    return { hardErrors, softWarnings, isValid: false };
  }

  const normGstType: 'CGST_SGST' | 'IGST' | 'EXEMPT' =
    matchingSo?.gstType === 'LOCAL'
      ? 'CGST_SGST'
      : matchingSo?.gstType === 'INTERSTATE'
        ? 'IGST'
        : matchingSo?.gstType === 'WITHOUT_GST'
          ? 'EXEMPT'
          : gstType;

  const baseTotals = computeMixedGstVoucherTotals({
    lines: resolvedLines,
    gstType: normGstType,
    freightAmount,
    packingAmount,
    fallbackGstPercent: defaultGstPercent,
    applyRoundOff: false,
  });
  const safeTdsPct = Number.isFinite(tdsPercent) && tdsPercent > 0 ? tdsPercent : 0;
  const computedTds = safeTdsPct > 0 ? round2((baseTotals.subTotal * safeTdsPct) / 100) : 0;
  const totals = computeMixedGstVoucherTotals({
    lines: resolvedLines,
    gstType: normGstType,
    freightAmount,
    packingAmount,
    fallbackGstPercent: defaultGstPercent,
    tcsPercent,
    tdsAmount: computedTds,
    applyRoundOff: true,
  });

  const fy = currentFinancialYear(todayIso);
  const voucherNo = nextVoucherDocNo('SALES_INVOICE', fy, existingVouchers);
  const voucher: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> = {
    voucherType: 'SALES_INVOICE',
    voucherNo,
    voucherDate: todayIso,
    dueDate: dueDateIso,
    partyName: String(dc.customerName || '').trim(),
    partyGstin: String(dc.customerGstin || '').trim().toUpperCase(),
    partyType: 'CUSTOMER',
    gstType: normGstType,
    refDocNo: dc.dispatchNo.trim(),
    soOrPoNo: String(dc.soNo || dc.prcNo || '').trim(),
    ewayBillNo: '',
    vehicleNo: String(dc.vehicleNo || '').trim(),
    transportName: String(dc.transportName || '').trim(),
    itemsJson: JSON.stringify(
      resolvedLines.map((ln) => ({
        itemCode: ln.itemCode,
        itemName: ln.itemName,
        hsnCode: ln.hsnCode,
        uom: ln.uom,
        qty: ln.qty,
        price: ln.price,
        discPercent: ln.discPercent,
        gstPercent: ln.gstPercent,
      })),
    ),
    subTotal: totals.subTotal,
    freightAmount: totals.freightAmount,
    packingAmount: totals.packingAmount,
    cgstAmount: totals.cgstAmount,
    sgstAmount: totals.sgstAmount,
    igstAmount: totals.igstAmount,
    tcsAmount: totals.tcsAmount,
    tdsAmount: totals.tdsAmount,
    roundOffAmount: totals.roundOffAmount,
    netAmount: totals.netAmount,
    paidAmount: 0,
    balanceAmount: totals.netAmount,
    paymentMode: '',
    paymentRef: '',
    status: 'UNPAID',
    remark: `Billed from DC ${dc.dispatchNo}${dc.soNo ? ` / SO ${dc.soNo}` : ''}`,
  };
  return { voucher, hardErrors, softWarnings, isValid: true };
}

export function validateSettlement(params: {
  voucher: FinanceVoucherRecord;
  amount: number;
  paymentMode: string;
  paymentRef: string;
}): SettlementValidationResult {
  const { voucher, amount, paymentMode, paymentRef } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const vType = String(voucher.voucherType || '').toUpperCase();

  if (!SETTLEABLE_TYPES.has(vType)) {
    hardErrors.push(`Voucher type ${vType.replace('_', ' ')} cannot be settled.`);
  }
  if (isVoucherCancelled(voucher)) {
    hardErrors.push(`Voucher ${voucher.voucherNo} is CANCELLED and cannot be settled.`);
  }
  if (isVoucherPaid(voucher)) {
    hardErrors.push(`Voucher ${voucher.voucherNo} is already PAID in full.`);
  }
  const currentBalance = round2(Math.max(0, voucher.netAmount - voucher.paidAmount));
  if (currentBalance <= 0.009) {
    hardErrors.push(`Voucher ${voucher.voucherNo} has zero pending balance.`);
  }
  if (!Number.isFinite(amount) || amount <= 0) {
    hardErrors.push('Settlement amount must be greater than zero.');
  } else if (currentBalance > 0 && amount > currentBalance + 0.01) {
    hardErrors.push(
      `Over-settlement blocked: ₹${amount.toFixed(2)} exceeds pending balance ₹${currentBalance.toFixed(2)}.`,
    );
  }
  if (!String(paymentMode || '').trim()) {
    hardErrors.push('Payment mode is required.');
  }
  if (
    ['NEFT', 'RTGS', 'UPI', 'CHEQUE', 'DD'].includes(String(paymentMode || '').trim().toUpperCase()) &&
    !String(paymentRef || '').trim()
  ) {
    softWarnings.push(`Reference/UTR/Cheque number is recommended for ${paymentMode.toUpperCase()} settlements.`);
  }

  if (hardErrors.length > 0) {
    return {
      normalizedAmount: 0,
      newPaidAmount: voucher.paidAmount,
      newBalanceAmount: currentBalance,
      newStatus: voucher.status === 'PAID' ? 'PAID' : voucher.status === 'PARTIAL' ? 'PARTIAL' : 'UNPAID',
      hardErrors,
      softWarnings,
      isValid: false,
    };
  }

  const normalizedAmount = round2(amount);
  const newPaidAmount = round2(voucher.paidAmount + normalizedAmount);
  const newBalanceAmount = round2(Math.max(0, voucher.netAmount - newPaidAmount));
  const newStatus: 'PARTIAL' | 'PAID' = newBalanceAmount <= 0.01 ? 'PAID' : 'PARTIAL';
  return {
    normalizedAmount,
    newPaidAmount,
    newBalanceAmount,
    newStatus,
    hardErrors,
    softWarnings,
    isValid: true,
  };
}

export function validateEInvoiceIrn(params: {
  voucher: FinanceVoucherRecord;
  irnNo: string;
  ackNo: string;
  ackDate: string;
  isAdmin?: boolean;
  overrideReason?: string;
}): AccountsValidationOutcome {
  const { voucher, irnNo, ackNo, ackDate, isAdmin = false, overrideReason = '' } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  if (isVoucherCancelled(voucher) && !(isAdmin && overrideReason.trim())) {
    hardErrors.push('Cannot attach IRN to a CANCELLED voucher without Admin override reason.');
  }
  if (hasIrn(voucher)) {
    if (!isAdmin) {
      hardErrors.push(`IRN is already locked on ${voucher.voucherNo}. Admin override required to replace.`);
    } else if (!overrideReason.trim()) {
      hardErrors.push(`Admin override reason is required to replace existing IRN on ${voucher.voucherNo}.`);
    }
  }
  const cleanIrn = String(irnNo || '').trim();
  if (!isValidIrn(cleanIrn)) {
    hardErrors.push(
      `IRN must be a valid 64-character hexadecimal SHA-256 string (currently ${cleanIrn.length} chars).`,
    );
  }
  if (!String(ackNo || '').trim()) {
    hardErrors.push('Acknowledgement Number (Ack No) is required.');
  }
  if (!ackDate || !isValidDateString(ackDate)) {
    hardErrors.push('Valid Acknowledgement Date (YYYY-MM-DD) is required.');
  } else if (isValidDateString(voucher.voucherDate) && !isDateAfterOrEqual(ackDate, voucher.voucherDate)) {
    softWarnings.push(`Ack Date (${ackDate}) is earlier than Voucher Date (${voucher.voucherDate}).`);
  }

  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function validatePdcBankEntry(params: {
  record: Omit<BankingComplianceRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  existingRecords: BankingComplianceRecord[];
  isEdit?: boolean;
  previousRecord?: BankingComplianceRecord | null;
  isAdmin?: boolean;
  overrideReason?: string;
}): AccountsValidationOutcome {
  const { record, existingRecords, isEdit = false, previousRecord = null, isAdmin = false, overrideReason = '' } =
    params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  if (isEdit && previousRecord && previousRecord.status === 'BOUNCED') {
    if (!isAdmin) {
      hardErrors.push(`Bounced cheque ${previousRecord.docNo} is locked. Admin override required to modify or reopen.`);
    } else if (!overrideReason.trim()) {
      hardErrors.push(`Admin override reason is required to reopen bounced cheque ${previousRecord.docNo}.`);
    }
  }
  if (!String(record.partyName || '').trim()) hardErrors.push('Party name is required.');
  if (!String(record.bankName || '').trim()) hardErrors.push('Bank name is required.');
  if (!String(record.chequeNo || '').trim()) hardErrors.push('Cheque / UTR number is required.');
  if (!record.entryDate || !isValidDateString(record.entryDate)) {
    hardErrors.push('Valid entry date (YYYY-MM-DD) is required.');
  }
  if (record.recordType === 'PDC_CHEQUE' && (!record.chequeDate || !isValidDateString(record.chequeDate))) {
    hardErrors.push('Valid cheque date (YYYY-MM-DD) is required.');
  }
  if (!Number.isFinite(record.amount) || record.amount <= 0) {
    hardErrors.push('Amount must be greater than zero.');
  }

  const chqClean = String(record.chequeNo || '').trim().toLowerCase();
  const bankClean = String(record.bankName || '').trim().toLowerCase();
  if (chqClean && bankClean) {
    const dup = existingRecords.find(
      (it) =>
        it.id !== record.id &&
        it.recordType === record.recordType &&
        it.bankName.trim().toLowerCase() === bankClean &&
        it.chequeNo.trim().toLowerCase() === chqClean,
    );
    if (dup) {
      hardErrors.push(
        `Duplicate cheque/UTR '${record.chequeNo}' already recorded for ${record.bankName} (${dup.docNo}).`,
      );
    }
  }

  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function validateTdsTcsEntry(params: {
  record: Omit<BankingComplianceRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  existingRecords: BankingComplianceRecord[];
  partyGstin?: string;
  isEdit?: boolean;
  previousRecord?: BankingComplianceRecord | null;
  isAdmin?: boolean;
  overrideReason?: string;
}): AccountsValidationOutcome {
  const {
    record,
    existingRecords,
    partyGstin = '',
    isEdit = false,
    previousRecord = null,
    isAdmin = false,
    overrideReason = '',
  } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  if (isEdit && previousRecord && previousRecord.status === 'FILED') {
    if (!isAdmin) {
      hardErrors.push(`Filed TDS/TCS entry ${previousRecord.docNo} is locked. Admin override required.`);
    } else if (!overrideReason.trim()) {
      hardErrors.push(`Admin override reason is required to modify filed entry ${previousRecord.docNo}.`);
    }
  }
  if (!String(record.partyName || '').trim()) hardErrors.push('Party name is required.');
  const panCheck = validatePanField(record.partyPan, partyGstin, true);
  hardErrors.push(...panCheck.errors);
  softWarnings.push(...panCheck.warnings);

  const section = String(record.tdsSection || '').trim().toUpperCase();
  if (!section || !(VALID_TDS_SECTIONS as readonly string[]).includes(section)) {
    hardErrors.push(`Select a valid TDS/TCS section (${VALID_TDS_SECTIONS.join(', ')}).`);
  }
  if (!record.entryDate || !isValidDateString(record.entryDate)) {
    hardErrors.push('Valid entry date (YYYY-MM-DD) is required.');
  }
  if (!Number.isFinite(record.taxableBase) || record.taxableBase <= 0) {
    hardErrors.push('Taxable base amount must be greater than zero.');
  }
  if (!Number.isFinite(record.ratePercent) || record.ratePercent <= 0 || record.ratePercent > 100) {
    hardErrors.push('Rate (%) must be greater than 0 and at most 100.');
  }
  if (!Number.isFinite(record.amount) || record.amount <= 0) {
    hardErrors.push('Computed TDS/TCS amount must be greater than zero.');
  } else if (
    Number.isFinite(record.taxableBase) &&
    record.taxableBase > 0 &&
    Number.isFinite(record.ratePercent) &&
    record.ratePercent > 0
  ) {
    const expectedAmt = round2((record.taxableBase * record.ratePercent) / 100);
    if (Math.abs(record.amount - expectedAmt) > 1) {
      hardErrors.push(
        `Entered TDS/TCS amount (₹${record.amount.toFixed(2)}) does not match ₹${expectedAmt.toFixed(2)} (${record.ratePercent}% of ₹${record.taxableBase.toFixed(2)}, ±₹1 rounding allowed).`,
      );
    }
  }

  const refClean = String(record.voucherRefNo || '').trim().toLowerCase();
  const partyClean = String(record.partyName || '').trim().toLowerCase();
  if (refClean && section && partyClean) {
    const dup = existingRecords.find(
      (it) =>
        it.id !== record.id &&
        it.recordType === 'TDS_ENTRY' &&
        it.tdsSection.trim().toUpperCase() === section &&
        it.partyName.trim().toLowerCase() === partyClean &&
        it.voucherRefNo.trim().toLowerCase() === refClean,
    );
    if (dup) {
      hardErrors.push(
        `Duplicate ${section} entry already exists for ${record.partyName} against '${record.voucherRefNo}' (${dup.docNo}).`,
      );
    }
  }
  if ((record.status === 'FILED' || record.status === 'DEPOSITED') && !String(record.challanNo || '').trim()) {
    hardErrors.push(`Challan number is required when marking TDS/TCS as ${record.status}.`);
  }

  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function validateFactoryExpense(params: {
  expense: Omit<FactoryExpenseRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  existingExpenses: FactoryExpenseRecord[];
}): AccountsValidationOutcome {
  const { expense, existingExpenses } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  if (!expense.expenseDate || !isValidDateString(expense.expenseDate)) {
    hardErrors.push('Valid expense date (YYYY-MM-DD) is required.');
  }
  if (!String(expense.category || '').trim()) hardErrors.push('Expense category is required.');
  if (!String(expense.vendorName || '').trim()) hardErrors.push('Vendor / payee name is required.');
  if (!Number.isFinite(expense.taxableAmount) || expense.taxableAmount <= 0) {
    hardErrors.push('Taxable amount must be greater than zero.');
  }
  if (!isValidGstSlab(expense.gstPercent)) {
    hardErrors.push(`GST slab ${expense.gstPercent}% is invalid. Use 0%, 5%, 12%, 18%, or 28%.`);
  }
  if (expense.itcEligible || String(expense.gstin || '').trim()) {
    const g = validateGstinField(expense.gstin, 'Vendor GSTIN', Boolean(expense.itcEligible));
    hardErrors.push(...g.errors);
    softWarnings.push(...g.warnings);
  }
  const refClean = String(expense.refNo || '').trim().toLowerCase();
  const vendorClean = String(expense.vendorName || '').trim().toLowerCase();
  if (refClean && vendorClean) {
    const dup = existingExpenses.find(
      (it) =>
        it.id !== expense.id &&
        it.vendorName.trim().toLowerCase() === vendorClean &&
        it.refNo.trim().toLowerCase() === refClean,
    );
    if (dup) {
      hardErrors.push(`Duplicate expense bill ref '${expense.refNo}' for ${expense.vendorName} (${dup.expenseNo}).`);
    }
  }
  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function validateMiracleImportVoucherRow(
  voucher: Pick<
    FinanceVoucherRecord,
    'voucherNo' | 'partyName' | 'netAmount' | 'voucherDate' | 'partyGstin' | 'isExport'
  >,
  existingVouchers: Pick<FinanceVoucherRecord, 'voucherNo'>[],
): AccountsValidationOutcome {
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  if (!String(voucher.voucherNo || '').trim()) {
    hardErrors.push('Missing voucher number.');
  } else if (
    existingVouchers.some(
      (v) => v.voucherNo.trim().toLowerCase() === voucher.voucherNo.trim().toLowerCase(),
    )
  ) {
    hardErrors.push(`Duplicate voucher number '${voucher.voucherNo}'.`);
  }
  if (!String(voucher.partyName || '').trim()) hardErrors.push('Missing party name.');
  if (!Number.isFinite(voucher.netAmount) || voucher.netAmount <= 0) {
    hardErrors.push(`Invalid net amount (${voucher.netAmount}).`);
  }
  if (voucher.voucherDate && !isValidDateString(voucher.voucherDate)) {
    hardErrors.push(`Invalid voucher date '${voucher.voucherDate}'.`);
  }
  if (
    voucher.partyGstin &&
    !voucher.isExport &&
    voucher.partyGstin.trim().toUpperCase() !== 'URP'
  ) {
    const g = validateGstinField(voucher.partyGstin, 'GSTIN', false);
    hardErrors.push(...g.errors);
    softWarnings.push(...g.warnings);
  }
  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}
