import type { CompanyInfo, ConfigMasterRecord } from '../types/erp';
import { verifyGstinChecksum } from './accountValidation';

export interface CompanyInfoValidationResult {
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface ConfigMasterValidationResult {
  normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  defaultIdsToClear: string[];
  isValid: boolean;
}

export const TERMS_TYPES = [
  'Purchase Enquiry',
  'Purchase Order',
  'Sales Quotation',
  'Sales Order',
  'Sales Invoice',
  'Jobwork Challan',
  'Delivery Challan',
] as const;

export const GST_PERCENT_OPTIONS = [0, 5, 12, 18, 28] as const;
export const ENTRY_TYPES = ['Purchase', 'Sales'] as const;
export const TAX_CALC_TYPES = ['Basic Amount', 'Total Qty', 'Net Amount'] as const;
export const EXPENSE_CALC_TYPES = ['Fixed', 'Percentage'] as const;
export const EXPENSE_CALC_ON_OPTIONS = ['Basic Amount', 'Net Amount', 'Total Qty', 'Gross Weight'] as const;
export const EXPENSE_POSITIONS = ['Before Tax', 'After Tax'] as const;
export const ADD_DEDUCT_OPTIONS = ['Add', 'Deduct'] as const;
export const GROUP_NATURES = ['Liabilities', 'Assets', 'Expenses', 'Income'] as const;
export const GROUP_EFFECT_INS = ['Balance Sheet', 'Trading Account', 'Profit & Loss Account'] as const;
export const TAX_CLASS_CODES = [
  'GST_LOCAL_PUR',
  'GST_CENTRAL_PUR',
  'JOBWORK_LOCAL_PUR',
  'JOBWORK_CENTRAL_PUR',
  'IMPORT_PUR',
  'EXEMPT_PUR',
  'GST_LOCAL_SALE',
  'GST_CENTRAL_SALE',
  'EXPORT_WITH_PAY',
  'EXPORT_WITHOUT_PAY',
  'SEZ_SALE',
  'EXEMPT_SALE',
] as const;

const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const PAN_REGEX = /^[A-Z]{5}[0-9]{4}[A-Z]$/;
const IFSC_REGEX = /^[A-Z]{4}0[A-Z0-9]{6}$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PINCODE_REGEX = /^[0-9]{4,10}$/;

function round2(v: number): number {
  return Math.round(v * 100) / 100;
}

export function isValidGstin(value: string): boolean {
  return GSTIN_REGEX.test(value.trim().toUpperCase());
}

export function isValidPan(value: string): boolean {
  return PAN_REGEX.test(value.trim().toUpperCase());
}

export function isValidIfsc(value: string): boolean {
  return IFSC_REGEX.test(value.trim().toUpperCase());
}

export function isValidEmail(value: string): boolean {
  return EMAIL_REGEX.test(value.trim());
}

export function canonicalHsnRates(rec: Pick<ConfigMasterRecord, 'numericA' | 'numericB' | 'numericC'>): {
  igst: number;
  cgst: number;
  sgst: number;
} {
  const a = Number(rec.numericA) || 0;
  const b = Number(rec.numericB) || 0;
  const c = Number(rec.numericC) || 0;
  const legacyInverted = c > a && Math.abs(a + b - c) < 0.01;
  if (legacyInverted) {
    return { igst: round2(c), cgst: round2(a), sgst: round2(b) };
  }
  return { igst: round2(a), cgst: round2(b), sgst: round2(c) };
}

export function canonicalTransportId(rec: Pick<ConfigMasterRecord, 'code' | 'refCode'>): string {
  return (rec.code || '').trim().toUpperCase() || (rec.refCode || '').trim().toUpperCase();
}

export function deterministicConfigDocId(masterType: string, code: string, name: string): string {
  const mt = masterType.trim().toLowerCase().replace(/[^a-z0-9]+/g, '_');
  const key = (code.trim() || name.trim())
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 48);
  return `cfg_${mt}_${key}`;
}

export function validateCompanyInfo(
  info: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'>
): CompanyInfoValidationResult {
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const companyName = (info.companyName || '').trim();
  const contactPerson = (info.contactPerson || '').trim();
  const email = (info.email || '').trim();
  const city = (info.city || '').trim();
  const pincode = (info.pincode || '').trim();
  const address = (info.address || '').trim();
  const gstin = (info.gstin || '').trim().toUpperCase();
  const panNo = (info.panNo || '').trim().toUpperCase();
  const ifscCode = (info.ifscCode || '').trim().toUpperCase();
  const deliveryPincode = (info.deliveryPincode || '').trim();

  if (companyName.length < 2) hardErrors.push('Company Name must be at least 2 characters.');
  if (!contactPerson) hardErrors.push('Company Contact Person is required.');
  if (!isValidEmail(email)) hardErrors.push('Enter a valid Company Email address.');
  if (!city) hardErrors.push('Company City is required.');
  if (!PINCODE_REGEX.test(pincode)) hardErrors.push('Company Pincode must be 4–10 digits.');
  if (address.length < 4) hardErrors.push('Company Address must be at least 4 characters.');

  if (gstin) {
    if (!isValidGstin(gstin)) {
      hardErrors.push('Invalid Company GSTIN format (expected 15-character Indian GSTIN, e.g., 24AABCG1234F1Z5).');
    } else if (!verifyGstinChecksum(gstin)) {
      softWarnings.push('Company GSTIN check digit mismatch — please double-check the 15th character.');
    }
  }
  if (panNo && !isValidPan(panNo)) {
    hardErrors.push('Invalid PAN format (expected 10 characters, e.g., AABCG1234F).');
  }
  if (gstin.length === 15 && isValidGstin(gstin) && panNo.length === 10 && isValidPan(panNo)) {
    const embeddedPan = gstin.slice(2, 12);
    if (embeddedPan !== panNo) {
      softWarnings.push(`Company PAN (${panNo}) differs from GSTIN-embedded PAN (${embeddedPan}).`);
    }
  }
  if (ifscCode && !isValidIfsc(ifscCode)) {
    hardErrors.push('Invalid IFSC format (expected 11 characters, e.g., HDFC0001234).');
  }
  if (deliveryPincode && !PINCODE_REGEX.test(deliveryPincode)) {
    hardErrors.push('Delivery Pincode must be 4–10 digits.');
  }

  if (!(info.phone || '').trim()) softWarnings.push('Company Phone is blank.');
  if (!gstin) softWarnings.push('GSTIN is not filled (recommended for tax invoices).');
  if (!panNo) softWarnings.push('PAN No. is not filled.');
  if (!(info.bankName || '').trim() || !(info.accountNo || '').trim() || !ifscCode) {
    softWarnings.push('Bank details are incomplete (shown on Sales Invoices & POs).');
  }
  if (!(info.deliveryAddress || '').trim()) softWarnings.push('Delivery / Plant address is blank.');
  if (!(info.cinNo || '').trim() && !(info.msmeRegNo || '').trim() && !(info.udyamRegNo || '').trim()) {
    softWarnings.push('No CIN / Udyam / MSME registration entered.');
  }

  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function hasCircularGroupParent(
  groupId: string | null,
  groupName: string,
  candidateParent: string,
  allGroups: ConfigMasterRecord[]
): boolean {
  const start = candidateParent.trim().toLowerCase();
  const selfName = groupName.trim().toLowerCase();
  if (!start || start === 'primary (top level)') return false;
  if (selfName && start === selfName) return true;

  const byName = new Map<string, ConfigMasterRecord>();
  for (const g of allGroups) {
    if (g.masterType === 'GROUP' && g.id !== groupId) {
      byName.set(g.name.trim().toLowerCase(), g);
    }
  }

  const visited = new Set<string>();
  let current: string | null = start;
  while (current) {
    if (current === selfName) return true;
    if (visited.has(current)) return true;
    visited.add(current);
    const parent = (byName.get(current)?.parentGroup || '').trim().toLowerCase();
    current = !parent || parent === 'primary (top level)' ? null : parent;
  }
  return false;
}

export function validateAndNormalizeConfigMaster(
  raw: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>,
  editingId: string | null,
  existingMasters: ConfigMasterRecord[]
): ConfigMasterValidationResult {
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const mt = (raw.masterType || '').trim().toUpperCase();

  let code = (raw.code || '').trim();
  const name = (raw.name || '').trim();
  let category = (raw.category || '').trim();
  let refCode = (raw.refCode || '').trim();
  const details = (raw.details || '').trim();
  let entryType = (raw.entryType || '').trim();
  let calcType = (raw.calcType || '').trim();
  let calcOn = (raw.calcOn || '').trim();
  let amountEffect = (raw.amountEffect || '').trim();
  let position = (raw.position || '').trim();
  let ledgerName = (raw.ledgerName || '').trim();
  let parentGroup = (raw.parentGroup || '').trim();
  let nature = (raw.nature || '').trim();
  let effectIn = (raw.effectIn || '').trim();
  const rawNumericA = Number(raw.numericA);
  const rawNumericB = Number(raw.numericB);
  const rawNumericC = Number(raw.numericC);
  let numericA = rawNumericA;
  let numericB = rawNumericB;
  let numericC = rawNumericC;
  const flagA = Boolean(raw.flagA);
  let flagB = Boolean(raw.flagB);
  let subtitle = (raw.subtitle || '').trim();
  let symbol = (raw.symbol || '').trim();
  const status = raw.status === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE';

  if (!Number.isFinite(numericA)) numericA = 0;
  if (!Number.isFinite(numericB)) numericB = 0;
  if (!Number.isFinite(numericC)) numericC = 0;

  if (!name) hardErrors.push('Name / Title is required.');

  switch (mt) {
    case 'TERMS': {
      if (!category) category = TERMS_TYPES[0];
      if (!details) hardErrors.push('Terms conditions cannot be blank.');
      break;
    }
    case 'TRANSPORT': {
      const tid = canonicalTransportId({ code, refCode });
      code = tid;
      refCode = tid;
      if (!tid) {
        softWarnings.push('Transporter ID (GSTIN) is blank (required for E-Way Bills).');
      } else if (!isValidGstin(tid)) {
        hardErrors.push('Invalid Transport ID / GSTIN format (expected 15-character GSTIN, e.g., 24AJUPC6391H2ZV).');
      }
      if (!details) softWarnings.push('Transporter address / route is blank.');
      break;
    }
    case 'HSN': {
      code = (code || name).toUpperCase();
      if (!code) hardErrors.push('HSN Code is required.');
      if (numericA < 0 || numericA > 100) {
        hardErrors.push('IGST % must be between 0 and 100.');
      } else {
        const igst = round2(numericA);
        const half = round2(igst / 2);
        numericA = igst;
        numericB = half;
        numericC = half;
        refCode = `${Number.isInteger(igst) ? igst : igst}% GST`;
      }
      if (!category) category = 'Products';
      if (!details) softWarnings.push('HSN description is blank.');
      break;
    }
    case 'TAX': {
      if (!entryType) entryType = category || 'Purchase';
      category = entryType;
      if (!calcType) calcType = subtitle || 'Basic Amount';
      subtitle = calcType;
      if (!ledgerName) ledgerName = refCode;
      refCode = ledgerName;
      if (!ledgerName) hardErrors.push('Ledger Name is required for Tax Master.');
      if (!amountEffect) amountEffect = flagB ? 'Add' : 'Deduct';
      flagB = amountEffect.toLowerCase() === 'add';
      if (numericA < 0) hardErrors.push('Tax rate cannot be negative.');
      break;
    }
    case 'TAX_CLASS': {
      code = code.toUpperCase();
      if (!entryType) entryType = category || 'Purchase';
      category = entryType;
      if (!ledgerName) ledgerName = refCode;
      refCode = ledgerName;
      if (!ledgerName) hardErrors.push('Ledger Name is required for Tax Class.');
      if (!(raw.taxNames || '').trim()) softWarnings.push('No taxes linked to this Tax Class.');
      break;
    }
    case 'EXPENSE': {
      if (!entryType) entryType = category || 'Sales';
      category = entryType;
      if (!calcType) calcType = subtitle || 'Fixed';
      subtitle = calcType;
      if (!calcOn) calcOn = 'Basic Amount';
      if (!position) position = 'Before Tax';
      if (!ledgerName) ledgerName = refCode;
      refCode = ledgerName;
      if (!ledgerName) hardErrors.push('Ledger Name is required for Expense Master.');
      if (!amountEffect) amountEffect = flagB ? 'Add' : 'Deduct';
      flagB = amountEffect.toLowerCase() === 'add';
      if (numericA < 0) hardErrors.push('Sequence cannot be negative.');
      if (numericB < 0) {
        hardErrors.push('Default amount/percentage cannot be negative.');
      } else if (calcType.toLowerCase() === 'percentage' && numericB > 100) {
        hardErrors.push('Default percentage must be between 0 and 100.');
      }
      break;
    }
    case 'GROUP': {
      code = code.toUpperCase();
      if (parentGroup.toLowerCase() === 'primary (top level)') parentGroup = '';
      if (!nature) nature = category || 'Liabilities';
      category = nature;
      if (!effectIn) effectIn = refCode || 'Balance Sheet';
      refCode = effectIn;
      if (hasCircularGroupParent(editingId, name, parentGroup, existingMasters)) {
        hardErrors.push(`Circular Parent Group detected: "${name}" cannot be an ancestor of itself.`);
      }
      break;
    }
    case 'TEST_TYPE': {
      code = code.toUpperCase();
      if (
        !Number.isFinite(rawNumericA) || rawNumericA < 0 ||
        !Number.isFinite(rawNumericB) || rawNumericB < 0 ||
        !Number.isFinite(rawNumericC) || rawNumericC < 0
      ) {
        hardErrors.push('Tonnage sampling quantities must be finite non-negative numbers.');
      }
      break;
    }
    case 'CURRENCY': {
      code = code.toUpperCase();
      if (!code) hardErrors.push('Currency Code is required (e.g., USD, EUR).');
      if (numericA < 0) hardErrors.push('Exchange Rate (INR) cannot be negative.');
      if (!symbol) symbol = subtitle;
      subtitle = symbol;
      break;
    }
  }

  const peers = existingMasters.filter(
    (c) => (c.masterType || '').toUpperCase() === mt && c.id !== editingId
  );

  if (code && mt !== 'TERMS') {
    const dupCode = peers.find((p) => {
      const peerCode = mt === 'TRANSPORT' ? canonicalTransportId(p) : (p.code || '').trim().toUpperCase();
      return peerCode && peerCode === code.toUpperCase();
    });
    if (dupCode) {
      hardErrors.push(`Duplicate code "${code}" already exists in ${mt} (${dupCode.name}).`);
    }
  }

  if (name) {
    const dupName = peers.find((p) => {
      if (mt === 'TAX' || mt === 'EXPENSE' || mt === 'TAX_CLASS') {
        return (
          p.name.trim().toLowerCase() === name.toLowerCase() &&
          (p.entryType || p.category || '').toLowerCase() === entryType.toLowerCase()
        );
      }
      return p.name.trim().toLowerCase() === name.toLowerCase();
    });
    if (dupName) {
      const scope = mt === 'TAX' || mt === 'EXPENSE' || mt === 'TAX_CLASS' ? ` (${entryType})` : '';
      hardErrors.push(`Duplicate entry "${name}"${scope} already exists in ${mt}.`);
    }
  }

  const defaultIdsToClear = flagA
    ? mt === 'TERMS'
      ? peers.filter((p) => p.flagA && (p.category || '').toLowerCase() === category.toLowerCase()).map((p) => p.id)
      : mt === 'TAX_CLASS'
        ? peers
            .filter(
              (p) => p.flagA && (p.entryType || p.category || '').toLowerCase() === entryType.toLowerCase()
            )
            .map((p) => p.id)
        : []
    : [];

  return {
    normalized: {
      ...raw,
      masterType: mt,
      code,
      name,
      subtitle,
      category,
      status,
      numericA,
      numericB,
      numericC,
      flagA,
      flagB,
      refCode,
      details,
      entryType,
      calcType,
      calcOn,
      amountEffect,
      position,
      ledgerName,
      parentGroup,
      nature,
      effectIn,
      symbol,
    },
    hardErrors,
    softWarnings,
    defaultIdsToClear,
    isValid: hardErrors.length === 0,
  };
}

export function validateCurrencyBatch(
  updates: Array<{ docId: string; code: string; name: string; rate: number }>
): string | null {
  for (const u of updates) {
    if (!Number.isFinite(u.rate) || u.rate < 0) {
      return `Invalid exchange rate for ${u.code || u.name}: must be 0 or greater.`;
    }
  }
  return null;
}
