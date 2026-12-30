import type { PartyRecord } from '../types/erp';
import {
  verifyIndianGstin,
  type PartyContactItem,
  type PartyGstBranchItem,
  type VendorProcessRateItem,
} from '../data/gvplCatalogs';
import { defaultLedgerGroupForPartyType } from './erpValidation';

export interface AccountValidationResult {
  normalized: Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface SubModalValidationResult {
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface PartySettingsValidationResult extends SubModalValidationResult {
  tdsPercent: number;
  tcsPercent: number;
}

const PAN_REGEX = /^[A-Z]{5}[0-9]{4}[A-Z]$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PINCODE_REGEX = /^[0-9]{4,10}$/;

export function normalizeRegistrationType(raw: string | undefined | null): string {
  const key = String(raw || '').trim().toLowerCase();
  switch (key) {
    case 'registerd':
    case 'registered':
    case '':
      return 'Registered';
    case 'un-registerd':
    case 'un-registered':
    case 'unregistered':
    case 'un registerd':
    case 'un registered':
      return 'Unregistered';
    case 'composition':
      return 'Composition';
    case 'sez':
      return 'SEZ';
    case 'export':
      return 'Export';
    case 'overseas':
      return 'Overseas';
    case 'uin holder':
    case 'uin':
      return 'UIN Holder';
    default:
      return String(raw || '').trim();
  }
}

export function isGstinRequired(registrationType: string | undefined | null): boolean {
  const norm = normalizeRegistrationType(registrationType);
  return norm !== 'Unregistered' && norm !== 'Export' && norm !== 'Overseas';
}

export function isValidMobileOrPhone(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed) return true;
  const digits = trimmed.replace(/\D/g, '');
  return digits.length >= 7 && digits.length <= 15;
}

export function verifyGstinChecksum(gstin: string): boolean {
  const cleaned = gstin.trim().toUpperCase().replace(/\s+/g, '');
  if (cleaned.length !== 15) return false;
  const chars = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  let sum = 0;
  for (let i = 0; i < 14; i++) {
    const codePoint = chars.indexOf(cleaned[i]);
    if (codePoint < 0) return false;
    const factor = i % 2 === 0 ? 1 : 2;
    const product = codePoint * factor;
    sum += Math.floor(product / 36) + (product % 36);
  }
  const expected = chars[(36 - (sum % 36)) % 36];
  return expected === cleaned[14];
}

export function deterministicPartyDocId(partyType: PartyRecord['partyType'], indexOneBased: number): string {
  const prefix =
    partyType === 'CUSTOMER' ? 'cust' : partyType === 'SUPPLIER' ? 'sup' : partyType === 'VENDOR' ? 'vnd' : 'lead';
  return `acct_${prefix}_${indexOneBased}`;
}

export function validateAndNormalizeParty(params: {
  raw: Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>;
  editingId?: string | null;
  existingParties: PartyRecord[];
  creditDaysText?: string;
  distanceKmText?: string;
}): AccountValidationResult {
  const { raw, editingId, existingParties, creditDaysText, distanceKmText } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const partyType = (String(raw.partyType || 'CUSTOMER').trim().toUpperCase() || 'CUSTOMER') as PartyRecord['partyType'];
  const isCustomerOrLead = partyType === 'CUSTOMER' || partyType === 'LEAD';
  const companyName = String(raw.companyName || '').trim();
  const partyCode = String(raw.partyCode || '').trim().toUpperCase();
  const rawSales = String(raw.salesExecutive || '').trim();
  const salesExecutive = rawSales.toLowerCase() === 'none' ? '' : rawSales;
  const contactPerson = String(raw.contactPerson || '').trim();
  const designation = isCustomerOrLead ? String(raw.designation || '').trim() : '';
  const mobile = String(raw.mobile || '').trim();
  const whatsapp = String(raw.whatsapp || '').trim();
  const email = String(raw.email || '').trim();
  const registrationType = normalizeRegistrationType(raw.registrationType);
  const gstin = String(raw.gstin || '').trim().toUpperCase().replace(/\s+/g, '');
  const pan = String(raw.pan || '').trim().toUpperCase().replace(/\s+/g, '');
  const currency = String(raw.currency || 'INR').trim().toUpperCase() || 'INR';
  const country = String(raw.country || '').trim() || 'India';
  const state = String(raw.state || '').trim();
  const city = String(raw.city || '').trim();
  const pincode = String(raw.pincode || '').trim();
  const address = String(raw.address || '').trim();

  let creditDays = 0;
  if (creditDaysText !== undefined) {
    const trimmed = creditDaysText.trim();
    if (trimmed === '') {
      creditDays = 0;
    } else {
      const parsed = Number(trimmed);
      if (!Number.isFinite(parsed) || parsed < 0 || parsed > 3650) {
        hardErrors.push('Credit Days must be a valid number between 0 and 3650.');
      } else {
        creditDays = Math.round(parsed);
      }
    }
  } else {
    const parsed = Number(raw.creditDays ?? 0);
    if (!Number.isFinite(parsed) || parsed < 0 || parsed > 3650) {
      hardErrors.push('Credit Days must be between 0 and 3650.');
    } else {
      creditDays = Math.round(parsed);
    }
  }

  let distanceKm = 0;
  if (isCustomerOrLead) {
    if (distanceKmText !== undefined) {
      const trimmed = distanceKmText.trim();
      if (trimmed === '') {
        distanceKm = 0;
      } else {
        const parsed = Number(trimmed);
        if (!Number.isFinite(parsed) || parsed < 0 || parsed > 50000) {
          hardErrors.push('Distance (Km) must be a valid non-negative number.');
        } else {
          distanceKm = parsed;
        }
      }
    } else {
      const parsed = Number(raw.distanceKm ?? 0);
      if (!Number.isFinite(parsed) || parsed < 0 || parsed > 50000) {
        hardErrors.push('Distance (Km) must be a valid non-negative number.');
      } else {
        distanceKm = parsed;
      }
    }
  }

  if (companyName.length < 2) {
    hardErrors.push('Company Name is required (at least 2 characters).');
  }

  const gstRequired = isGstinRequired(registrationType);
  if (gstRequired && !gstin) {
    hardErrors.push(
      `GSTIN is required for ${registrationType} accounts (switch Registration Type to Unregistered/Export/Overseas if not applicable).`
    );
  } else if (gstin) {
    const verify = verifyIndianGstin(gstin);
    if (!verify.valid) {
      hardErrors.push(verify.message);
    } else if (!verifyGstinChecksum(gstin)) {
      softWarnings.push(`GSTIN check digit mismatch — please double-check the 15th character of ${gstin}.`);
    }
    if (pan && verify.valid && verify.extractedPan && pan !== verify.extractedPan.toUpperCase()) {
      softWarnings.push(`Party PAN (${pan}) does not match the PAN embedded in GSTIN (${verify.extractedPan}).`);
    }
  }

  if (pan && !PAN_REGEX.test(pan)) {
    hardErrors.push('Invalid PAN format (expected 10 characters, e.g., AAKCG2599R).');
  }
  if (email && !EMAIL_REGEX.test(email)) {
    hardErrors.push('Enter a valid Party Email address.');
  }
  if (mobile && !isValidMobileOrPhone(mobile)) {
    hardErrors.push('Mobile No. must contain 7 to 15 digits.');
  }
  if (whatsapp && !isValidMobileOrPhone(whatsapp)) {
    hardErrors.push('WhatsApp No. must contain 7 to 15 digits.');
  }
  if (pincode && !PINCODE_REGEX.test(pincode)) {
    hardErrors.push('Pincode must be 4 to 10 digits.');
  }

  const selfId = editingId || '';
  if (companyName) {
    const dupName = existingParties.find(
      (p) =>
        p.id !== selfId &&
        String(p.partyType || '').toUpperCase() === partyType &&
        String(p.companyName || '').trim().toLowerCase() === companyName.toLowerCase()
    );
    if (dupName) {
      hardErrors.push(`Duplicate ${partyType} account: "${companyName}" already exists.`);
    }
  }
  if (partyCode) {
    const dupCode = existingParties.find(
      (p) => p.id !== selfId && String(p.partyCode || '').trim().toUpperCase() === partyCode
    );
    if (dupCode) {
      hardErrors.push(`Duplicate Party Code "${partyCode}" is already used by ${dupCode.companyName}.`);
    }
  }

  if (!contactPerson) softWarnings.push('Contact Person is blank.');
  if (!mobile && !whatsapp) softWarnings.push('Mobile / WhatsApp number is blank.');
  if (!email) softWarnings.push('Party Email is blank.');
  if (gstRequired && !pan && !gstin) softWarnings.push('PAN No. is blank.');
  if (!state) softWarnings.push('State is not selected.');
  if (!city) softWarnings.push('City is blank.');
  if (!pincode) softWarnings.push('Pincode is blank.');
  if (!address) softWarnings.push('Address is blank.');
  if (isCustomerOrLead && !salesExecutive) softWarnings.push('No Sales Executive assigned.');

  const ledgerGroup = String(raw.ledgerGroup || '').trim() || defaultLedgerGroupForPartyType(partyType);
  const tdsApplicable = Boolean(raw.tdsApplicable);
  const tcsApplicable = Boolean(raw.tcsApplicable);
  const rawTds = Number(raw.tdsPercent);
  const rawTcs = Number(raw.tcsPercent);
  const tdsPercent = tdsApplicable ? Math.max(0, Math.min(100, Number.isFinite(rawTds) ? rawTds : 0)) : 0;
  const tcsPercent = tcsApplicable ? Math.max(0, Math.min(100, Number.isFinite(rawTcs) ? rawTcs : 0)) : 0;

  return {
    normalized: {
      partyType,
      partyCode,
      companyName,
      salesExecutive,
      contactPerson,
      designation,
      mobile,
      whatsapp,
      email,
      gstin,
      pan,
      creditDays,
      registrationType,
      currency,
      distanceKm,
      country,
      state,
      city,
      pincode,
      address,
      extraContacts: raw.extraContacts || '',
      gstDetails: raw.gstDetails || '',
      vendorProcesses: raw.vendorProcesses || '',
      ledgerGroup,
      tdsApplicable,
      tdsPercent,
      tcsApplicable,
      tcsPercent,
      active: raw.active ?? true,
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}

export function validateLeadConversion(lead: PartyRecord, existingParties: PartyRecord[]): AccountValidationResult {
  const dup = existingParties.find(
    (p) =>
      p.id !== lead.id &&
      p.partyType === 'CUSTOMER' &&
      p.companyName.trim().toLowerCase() === lead.companyName.trim().toLowerCase()
  );
  const currentGroup = (lead.ledgerGroup || '').trim();
  const ledgerGroup =
    !currentGroup || currentGroup.toLowerCase() === 'sundry creditors' ? 'Sundry Debtors' : currentGroup;
  const { id: _id, memberUids: _m, createdBy: _c, ...rest } = lead;
  const normalized = {
    ...rest,
    partyType: 'CUSTOMER' as const,
    ledgerGroup,
    active: true,
  };
  if (dup) {
    return {
      normalized,
      hardErrors: [`Cannot convert: Customer "${lead.companyName}" already exists.`],
      softWarnings: [],
      isValid: false,
    };
  }
  return { normalized, hardErrors: [], softWarnings: [], isValid: true };
}

export function validateContactToAdd(
  candidate: PartyContactItem,
  existing: PartyContactItem[]
): SubModalValidationResult {
  const hardErrors: string[] = [];
  const name = candidate.name.trim();
  const mobile = candidate.mobile.trim();
  const email = candidate.email.trim();

  if (!name && !mobile) {
    hardErrors.push('Enter at least a Contact Name or Mobile No.');
  }
  if (mobile && !isValidMobileOrPhone(mobile)) {
    hardErrors.push('Contact Mobile No. must contain 7 to 15 digits.');
  }
  if (email && !EMAIL_REGEX.test(email)) {
    hardErrors.push('Enter a valid Contact Email address.');
  }
  const dup = existing.some(
    (c) =>
      (Boolean(name) &&
        c.name.trim().toLowerCase() === name.toLowerCase() &&
        (!mobile || c.mobile.trim() === mobile)) ||
      (!name && Boolean(mobile) && c.mobile.trim() === mobile)
  );
  if (dup) {
    hardErrors.push(`Contact "${name || mobile}" is already added.`);
  }
  return { hardErrors, softWarnings: [], isValid: hardErrors.length === 0 };
}

export function validateGstBranchToAdd(
  candidate: PartyGstBranchItem,
  existing: PartyGstBranchItem[],
  primaryGstin = ''
): SubModalValidationResult {
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const gstin = candidate.gstin.trim().toUpperCase().replace(/\s+/g, '');
  const pincode = candidate.pincode.trim();
  const addr = candidate.deliveryAddress.trim();

  if (!gstin && !addr) {
    hardErrors.push('Enter a Branch GSTIN or Delivery Address.');
  }
  if (gstin) {
    const verify = verifyIndianGstin(gstin);
    if (!verify.valid) {
      hardErrors.push(verify.message);
    } else if (!verifyGstinChecksum(gstin)) {
      softWarnings.push('Branch GSTIN check digit mismatch — please double-check.');
    }
    if (primaryGstin.trim() && primaryGstin.trim().toUpperCase() === gstin) {
      hardErrors.push('Branch GSTIN matches the Primary GSTIN already saved on this account.');
    }
    if (existing.some((b) => b.gstin.trim().toUpperCase() === gstin)) {
      hardErrors.push(`Branch GSTIN ${gstin} is already listed.`);
    }
  }
  if (pincode && !PINCODE_REGEX.test(pincode)) {
    hardErrors.push('Branch Pincode must be 4 to 10 digits.');
  }
  return { hardErrors, softWarnings, isValid: hardErrors.length === 0 };
}

export function validateVendorProcessToAdd(
  candidate: VendorProcessRateItem,
  existing: VendorProcessRateItem[]
): SubModalValidationResult {
  const hardErrors: string[] = [];
  const stage = candidate.processName.trim();
  const rateText = candidate.ratePerUnit.trim();

  if (!stage) {
    hardErrors.push('Select or enter a Process Stage name.');
  } else if (existing.some((p) => p.processName.trim().toLowerCase() === stage.toLowerCase())) {
    hardErrors.push(`Process stage "${stage}" is already assigned to this vendor.`);
  }
  if (rateText) {
    const parsed = Number(rateText);
    if (!Number.isFinite(parsed) || parsed < 0) {
      hardErrors.push('Jobwork rate must be a valid non-negative number.');
    }
  }
  return { hardErrors, softWarnings: [], isValid: hardErrors.length === 0 };
}

export function validatePartySettings(params: {
  ledgerGroup: string;
  tdsApplicable: boolean;
  tdsPercentText: string;
  tcsApplicable: boolean;
  tcsPercentText: string;
}): PartySettingsValidationResult {
  const { ledgerGroup, tdsApplicable, tdsPercentText, tcsApplicable, tcsPercentText } = params;
  const hardErrors: string[] = [];

  if (!ledgerGroup.trim()) {
    hardErrors.push('Unit Ledger Group is required.');
  }

  let tdsPercent = 0;
  if (tdsApplicable) {
    const trimmed = tdsPercentText.trim();
    const parsed = trimmed === '' ? NaN : Number(trimmed);
    if (!Number.isFinite(parsed) || parsed < 0 || parsed > 100) {
      hardErrors.push('Enter a valid TDS % between 0 and 100.');
    } else {
      tdsPercent = parsed;
    }
  }

  let tcsPercent = 0;
  if (tcsApplicable) {
    const trimmed = tcsPercentText.trim();
    const parsed = trimmed === '' ? NaN : Number(trimmed);
    if (!Number.isFinite(parsed) || parsed < 0 || parsed > 100) {
      hardErrors.push('Enter a valid TCS % between 0 and 100.');
    } else {
      tcsPercent = parsed;
    }
  }

  return {
    hardErrors,
    softWarnings: [],
    tdsPercent,
    tcsPercent,
    isValid: hardErrors.length === 0,
  };
}
