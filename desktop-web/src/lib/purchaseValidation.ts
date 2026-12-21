import type { PartyRecord, PurchaseDocRecord, VendorRateRecord } from '../types/erp';
import {
  calculatePurchaseTotals,
  isInterstateTransaction,
  parsePurchaseLineItems,
  round2,
  serializePurchaseLineItems,
  summarizeLineItemName,
  type PurchaseLineItem,
} from '../data/purchaseCatalog';
import { isHighValuePo, PO_APPROVAL_TAG } from './enterpriseEngines';

export interface PurchaseDocValidationResult {
  normalized: Omit<PurchaseDocRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  downgradedForMdApproval: boolean;
  isValid: boolean;
}

export interface VendorRateValidationResult {
  normalized: Omit<VendorRateRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface PoTaxSlabSummary {
  distinctRates: number[];
  isMixedSlabs: boolean;
  slabLabel: string;
}

const GSTIN_SYNTAX_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;

export function normalizePurchaseDocType(raw?: string | null): PurchaseDocRecord['docType'] {
  const up = String(raw || '').trim().toUpperCase();
  if (up === 'PO' || up === 'RFQ' || up === 'INDENT') return up;
  return 'INDENT';
}

export function isValidGstinSyntax(gstin?: string | null): boolean {
  const clean = String(gstin || '').trim().toUpperCase().replace(/\s+/g, '');
  if (!clean) return true;
  return GSTIN_SYNTAX_REGEX.test(clean);
}

/**
 * Parses strictly valid dd-MM-yyyy or yyyy-MM-dd dates and returns UTC midnight ms, or null if invalid.
 */
export function parseStrictPurchaseDateMs(raw?: string | null): number | null {
  const s = String(raw || '').trim();
  if (!s) return null;
  let day = 0;
  let month = 0;
  let year = 0;
  const iso = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s);
  if (iso) {
    year = Number(iso[1]);
    month = Number(iso[2]);
    day = Number(iso[3]);
  } else {
    const dmy = /^(\d{2})[-/](\d{2})[-/](\d{4})$/.exec(s);
    if (!dmy) return null;
    day = Number(dmy[1]);
    month = Number(dmy[2]);
    year = Number(dmy[3]);
  }
  if (year < 1990 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) return null;
  const dt = new Date(Date.UTC(year, month - 1, day));
  if (dt.getUTCFullYear() !== year || dt.getUTCMonth() !== month - 1 || dt.getUTCDate() !== day) {
    return null;
  }
  return dt.getTime();
}

export function isValidPurchaseDate(raw?: string | null): boolean {
  return parseStrictPurchaseDateMs(raw) !== null;
}

export function isEndDateBeforeStartDate(startRaw?: string | null, endRaw?: string | null): boolean {
  const startMs = parseStrictPurchaseDateMs(startRaw);
  const endMs = parseStrictPurchaseDateMs(endRaw);
  if (startMs === null || endMs === null) return false;
  return endMs < startMs;
}

export function deterministicPurchaseSampleId(docNo: string): string {
  const slug = String(docNo || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '');
  return `sample_${slug || 'po'}`;
}

export function nextSequentialPartyCode(existingParties: Array<{ partyCode?: string }>): string {
  let maxNum = 0;
  for (const p of existingParties) {
    const code = String(p.partyCode || '').trim().toUpperCase();
    const match = /^(?:GVPL-)?P-(\d+)$/.exec(code);
    if (!match) continue;
    const n = Number.parseInt(match[1], 10);
    if (Number.isFinite(n) && n > maxNum) maxNum = n;
  }
  return `GVPL-P-${String(maxNum + 1).padStart(3, '0')}`;
}

export function summarizePurchaseTaxSlabs(lines: PurchaseLineItem[], isInterstate: boolean): PoTaxSlabSummary {
  const set = new Set<number>();
  lines.forEach((l) => {
    const g = round2(Math.max(0, Math.min(100, Number(l.gstPercent) || 0)));
    set.add(g);
  });
  const distinctRates = Array.from(set).sort((a, b) => a - b);
  if (distinctRates.length === 0) {
    return {
      distinctRates: [18],
      isMixedSlabs: false,
      slabLabel: isInterstate ? 'IGST 18%' : 'CGST 9% + SGST 9%',
    };
  }
  if (distinctRates.length === 1) {
    const g = distinctRates[0];
    const half = round2(g / 2);
    return {
      distinctRates,
      isMixedSlabs: false,
      slabLabel: isInterstate ? `IGST ${g}%` : `CGST ${half}% + SGST ${half}%`,
    };
  }
  const joined = distinctRates.map((r) => `${r}%`).join(' / ');
  return {
    distinctRates,
    isMixedSlabs: true,
    slabLabel: isInterstate ? `IGST Mixed (${joined})` : `CGST+SGST Mixed (${joined})`,
  };
}

export type PoBucketTab = 'PENDING' | 'APPROVED' | 'COMPLETED' | 'SHORT_CLOSE';

export function poLineBucketMatches(
  docStatus: string,
  line: Pick<PurchaseLineItem, 'qty' | 'receiveQty' | 'shortClosed'>,
  bucket: PoBucketTab
): boolean {
  const st = String(docStatus || '').trim().toUpperCase();
  const isLineShortClosed = Boolean(line.shortClosed);
  if (bucket === 'PENDING') return st === 'PENDING';
  if (bucket === 'SHORT_CLOSE') return st === 'SHORT_CLOSE' || (st !== 'PENDING' && isLineShortClosed);
  if (bucket === 'COMPLETED') {
    if (isLineShortClosed && st !== 'COMPLETED') return false;
    return st === 'COMPLETED' || (st === 'APPROVED' && !isLineShortClosed && line.qty > 0 && line.receiveQty >= line.qty);
  }
  // APPROVED (Pending Receipt / Partial)
  return st === 'APPROVED' && !isLineShortClosed && (line.qty <= 0 || line.receiveQty < line.qty);
}

export function canApprovePurchaseDoc(params: {
  docType: PurchaseDocRecord['docType'];
  netAmount: number;
  hasApprovePerm: boolean;
  isAdmin: boolean;
}): boolean {
  const { docType, netAmount, hasApprovePerm, isAdmin } = params;
  if (docType === 'PO' && isHighValuePo(netAmount)) {
    return isAdmin;
  }
  return isAdmin || hasApprovePerm;
}

export function evaluatePoApprovalState(params: {
  docType: PurchaseDocRecord['docType'];
  netAmount: number;
  requestedStatus: PurchaseDocRecord['status'];
  isEditing: boolean;
  isAdmin: boolean;
  remark: string;
}): { status: PurchaseDocRecord['status']; remark: string; downgradedForMdApproval: boolean } {
  const { docType, netAmount, requestedStatus, isEditing, isAdmin, remark } = params;
  const cleanRemark = String(remark || '').trim();
  if (docType !== 'PO') {
    return { status: requestedStatus, remark: cleanRemark, downgradedForMdApproval: false };
  }
  const highValue = isHighValuePo(netAmount);
  if (highValue && !isAdmin && (requestedStatus === 'APPROVED' || !isEditing)) {
    const tagged = cleanRemark.includes(PO_APPROVAL_TAG)
      ? cleanRemark
      : `${PO_APPROVAL_TAG} ${cleanRemark}`.trim();
    return {
      status: 'PENDING',
      remark: tagged,
      downgradedForMdApproval: true,
    };
  }
  if (requestedStatus === 'APPROVED' && isAdmin) {
    return {
      status: 'APPROVED',
      remark: cleanRemark.replace(PO_APPROVAL_TAG, '').trim(),
      downgradedForMdApproval: false,
    };
  }
  return { status: requestedStatus, remark: cleanRemark, downgradedForMdApproval: false };
}

export function validateAndNormalizePurchaseDoc(params: {
  raw: Omit<PurchaseDocRecord, 'id' | 'memberUids' | 'createdBy'>;
  lines: PurchaseLineItem[];
  editingId?: string | null;
  existingDocs: PurchaseDocRecord[];
  parties: PartyRecord[];
  companyGstin?: string;
  isAdmin: boolean;
  actorName: string;
}): PurchaseDocValidationResult {
  const { raw, lines, editingId, existingDocs, parties, companyGstin, isAdmin, actorName } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const docType = normalizePurchaseDocType(raw.docType);
  const docNo = String(raw.docNo || '').trim();
  const docDate = String(raw.docDate || '').trim();
  const deliveryDate = String(raw.deliveryDate || '').trim();
  const partyName = docType === 'INDENT' ? String(raw.partyName || '').trim() : String(raw.partyName || '').trim();
  const gstin = String(raw.gstin || '').trim().toUpperCase().replace(/\s+/g, '');

  if (!docNo) {
    hardErrors.push(`${docType} Number is required.`);
  } else {
    const dup = existingDocs.find(
      (d) =>
        d.id !== (editingId || '') &&
        d.docType === docType &&
        d.docNo.trim().toLowerCase() === docNo.toLowerCase()
    );
    if (dup) {
      hardErrors.push(`${docType} Number "${docNo}" already exists.`);
    }
  }

  if (!docDate || !isValidPurchaseDate(docDate)) {
    hardErrors.push(`${docType} Date is required in a valid DD-MM-YYYY or YYYY-MM-DD format.`);
  }

  if (deliveryDate) {
    if (!isValidPurchaseDate(deliveryDate)) {
      hardErrors.push('Delivery Date is not a valid calendar date.');
    } else if (isEndDateBeforeStartDate(docDate, deliveryDate)) {
      hardErrors.push('Delivery Date cannot be earlier than the document date.');
    }
  }

  if (docType === 'RFQ' || docType === 'PO') {
    if (!partyName) {
      hardErrors.push('Supplier / Vendor Name is required.');
    }
  }

  if (gstin && !isValidGstinSyntax(gstin)) {
    hardErrors.push('Supplier GSTIN format is invalid (expected 15-character GSTIN like 24AAKCG2599R1ZP).');
  }

  const matchedParty = partyName
    ? parties.find((p) => p.companyName.trim().toLowerCase() === partyName.toLowerCase()) || null
    : null;
  if (matchedParty && matchedParty.active === false) {
    softWarnings.push(`Supplier "${matchedParty.companyName}" is marked Inactive in Account Master.`);
  }
  if (docType === 'PO' && !gstin && !matchedParty?.gstin) {
    softWarnings.push('Supplier GSTIN is blank; CGST/SGST intra-state GST will be assumed unless party state is outside Gujarat.');
  }

  const effectiveLines = lines.length > 0 ? lines : parsePurchaseLineItems(raw);
  if (effectiveLines.length === 0) {
    hardErrors.push('At least 1 item line is required.');
  }

  let hasZeroRatePoLine = false;
  const normalizedLines: PurchaseLineItem[] = effectiveLines.map((ln, idx) => {
    const label = `Line ${idx + 1}`;
    const itemName = String(ln.itemName || '').trim();
    const qty = Number(ln.qty);
    const receiveQty = Number(ln.receiveQty) || 0;
    const rate = Number(ln.rate);
    const discPct = Number(ln.discountPercent) || 0;
    const gstPct = Number(ln.gstPercent) || 0;
    const lnDelDate = String(ln.deliveryDate || '').trim();

    if (!itemName) {
      hardErrors.push(`${label}: Item Name is required.`);
    }
    if (!Number.isFinite(qty) || qty <= 0) {
      hardErrors.push(`${label}: Order Qty must be greater than 0.`);
    }
    if (!Number.isFinite(receiveQty) || receiveQty < 0) {
      hardErrors.push(`${label}: Received Qty cannot be negative.`);
    } else if (Number.isFinite(qty) && qty > 0 && receiveQty > qty + 0.0001) {
      hardErrors.push(`${label}: Received Qty (${receiveQty}) cannot exceed Order Qty (${qty}).`);
    }
    if (!Number.isFinite(rate) || rate < 0) {
      hardErrors.push(`${label}: Rate cannot be negative.`);
    } else if (docType === 'PO' && rate === 0) {
      hasZeroRatePoLine = true;
    }
    if (!Number.isFinite(discPct) || discPct < 0 || discPct > 100) {
      hardErrors.push(`${label}: Discount % must be between 0 and 100.`);
    }
    if (!Number.isFinite(gstPct) || gstPct < 0 || gstPct > 100) {
      hardErrors.push(`${label}: GST % must be between 0 and 100.`);
    }
    if (lnDelDate) {
      if (!isValidPurchaseDate(lnDelDate)) {
        hardErrors.push(`${label}: Line Delivery Date is invalid.`);
      } else if (isEndDateBeforeStartDate(docDate, lnDelDate)) {
        hardErrors.push(`${label}: Delivery Date cannot be earlier than document date.`);
      }
    }

    return {
      ...ln,
      id: ln.id || `ln_${idx + 1}`,
      itemType: ln.itemType || 'Raw Material',
      itemName,
      hsnCode: String(ln.hsnCode || '').trim(),
      materialGrade: String(ln.materialGrade || '').trim(),
      uom: String(ln.uom || 'NOS').trim() || 'NOS',
      qty: Number.isFinite(qty) ? round2(qty) : 0,
      receiveQty: Number.isFinite(receiveQty) ? round2(receiveQty) : 0,
      rate: Number.isFinite(rate) ? round2(rate) : 0,
      discountPercent: Number.isFinite(discPct) ? round2(discPct) : 0,
      gstPercent: Number.isFinite(gstPct) ? round2(gstPct) : 0,
      deliveryDate: lnDelDate,
      remark: String(ln.remark || '').trim(),
      shortClosed: Boolean(ln.shortClosed),
    };
  });

  if (hasZeroRatePoLine) {
    softWarnings.push('One or more PO lines have a 0.00 rate. Verify whether this is intentional (e.g., Free-of-Cost / Trial supply).');
  }

  const tcsPercent = Number(raw.tcsPercent) || 0;
  const tdsPercent = Number(raw.tdsPercent) || 0;
  if (!Number.isFinite(tcsPercent) || tcsPercent < 0 || tcsPercent > 100) {
    hardErrors.push('TCS % must be between 0 and 100.');
  }
  if (!Number.isFinite(tdsPercent) || tdsPercent < 0 || tdsPercent > 100) {
    hardErrors.push('TDS % must be between 0 and 100.');
  }

  const leadTimeDays = Number(raw.leadTimeDays) || 0;
  const moq = Number(raw.moq) || 0;
  if (leadTimeDays < 0 || moq < 0) {
    hardErrors.push('Lead Time Days and MOQ cannot be negative.');
  }

  const effectiveGstin = gstin || matchedParty?.gstin || '';
  const isInterstate = isInterstateTransaction(companyGstin || '24AAKCG2599R1ZP', effectiveGstin, matchedParty?.state);
  const totals = calculatePurchaseTotals(normalizedLines, isInterstate, Math.max(0, tcsPercent), Math.max(0, tdsPercent));

  const approvalEval = evaluatePoApprovalState({
    docType,
    netAmount: totals.netAmount,
    requestedStatus: raw.status,
    isEditing: Boolean(editingId),
    isAdmin,
    remark: raw.remark || '',
  });
  if (approvalEval.downgradedForMdApproval) {
    softWarnings.push('Net PO value exceeds ₹50,000. Status has been queued as PENDING for Managing Director / Admin approval.');
  }

  const effectiveHeaderDelivery = deliveryDate || normalizedLines.find((l) => l.deliveryDate)?.deliveryDate || '';

  return {
    normalized: {
      ...raw,
      docType,
      docNo,
      docDate,
      deliveryDate: effectiveHeaderDelivery,
      partyName,
      gstin: effectiveGstin,
      refNo: String(raw.refNo || '').trim(),
      refDate: String(raw.refDate || '').trim(),
      indentRefNo: String(raw.indentRefNo || '').trim(),
      deliveryAddress: String(raw.deliveryAddress || '').trim(),
      deliveryPincode: String(raw.deliveryPincode || '').trim(),
      itemName: summarizeLineItemName(normalizedLines),
      uom: normalizedLines[0]?.uom || raw.uom || 'NOS',
      orderQty: totals.totalQty,
      receiveQty: totals.totalReceiveQty,
      pendingQty: totals.totalPendingQty,
      rate: normalizedLines[0]?.rate || 0,
      discount: totals.discountTotal,
      cgstPercent: totals.effectiveCgstPercent,
      sgstPercent: totals.effectiveSgstPercent,
      igstPercent: totals.effectiveIgstPercent,
      tcsPercent: round2(Math.max(0, tcsPercent)),
      tcsAmount: totals.tcsAmount,
      tdsPercent: round2(Math.max(0, tdsPercent)),
      tdsAmount: totals.tdsAmount,
      roundOff: totals.roundOff,
      subTotal: totals.subTotal,
      netAmount: totals.netAmount,
      leadTimeDays: Math.max(0, Math.round(leadTimeDays)),
      moq: Math.max(0, round2(moq)),
      quotNo: String(raw.quotNo || '').trim(),
      quotDate: String(raw.quotDate || '').trim(),
      feasible: String(raw.feasible || '').trim(),
      quotRemark: String(raw.quotRemark || '').trim(),
      termsText: String(raw.termsText || '').trim(),
      status: approvalEval.status,
      lineItemsText: serializePurchaseLineItems(normalizedLines),
      remark: approvalEval.remark,
      createdByName: String(raw.createdByName || actorName || 'GVPL').trim(),
      updatedByName: actorName || 'GVPL',
    },
    hardErrors,
    softWarnings,
    downgradedForMdApproval: approvalEval.downgradedForMdApproval,
    isValid: hardErrors.length === 0,
  };
}

export function validateManualPoReceive(params: {
  lines: PurchaseLineItem[];
  recvInputs: Record<string, string>;
  isAdmin: boolean;
}): { updatedLines: PurchaseLineItem[]; hardErrors: string[] } {
  const { lines, recvInputs, isAdmin } = params;
  const hardErrors: string[] = [];
  if (!isAdmin) {
    hardErrors.push('Manual Purchase Receive override is restricted to Admins. Please post a Store GRN from the Store module.');
    return { updatedLines: lines, hardErrors };
  }
  const updatedLines = lines.map((ln, idx) => {
    const rawStr = (recvInputs[ln.id] ?? String(ln.receiveQty)).trim();
    const parsed = rawStr === '' ? 0 : Number(rawStr);
    if (!Number.isFinite(parsed) || parsed < 0) {
      hardErrors.push(`Line ${idx + 1} (${ln.itemName}): Received Qty cannot be negative.`);
      return ln;
    }
    if (parsed > ln.qty + 0.0001) {
      hardErrors.push(`Line ${idx + 1} (${ln.itemName}): Received Qty (${parsed}) cannot exceed Order Qty (${ln.qty}).`);
      return ln;
    }
    return { ...ln, receiveQty: round2(parsed) };
  });
  return { updatedLines, hardErrors };
}

export function validateVendorRateContract(params: {
  raw: Omit<VendorRateRecord, 'id' | 'memberUids' | 'createdBy'>;
  contractRateText?: string;
  scrapPctText?: string;
  editingId?: string | null;
  existingRates: VendorRateRecord[];
}): VendorRateValidationResult {
  const { raw, contractRateText, scrapPctText, editingId, existingRates } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const vendorName = String(raw.vendorName || '').trim();
  const processName = String(raw.processName || '').trim();
  const itemName = String(raw.itemName || '').trim();
  const uom = String(raw.uom || 'NOS').trim().toUpperCase() || 'NOS';
  const validFrom = String(raw.validFrom || '').trim();
  const validTo = String(raw.validTo || '').trim();
  const upStatus = String(raw.status || 'ACTIVE').trim().toUpperCase();
  const status: VendorRateRecord['status'] =
    upStatus === 'INACTIVE' ? 'INACTIVE' : upStatus === 'EXPIRED' ? 'EXPIRED' : 'ACTIVE';
  const remark = String(raw.remark || '').trim();

  if (!vendorName) hardErrors.push('Vendor / Job-Worker Name is required.');
  if (!processName) hardErrors.push('Process Name is required.');

  const rateVal = contractRateText !== undefined ? Number(contractRateText.trim()) : Number(raw.contractRate);
  if (contractRateText !== undefined && contractRateText.trim() === '') {
    hardErrors.push('Contract Rate is required.');
  } else if (!Number.isFinite(rateVal) || rateVal < 0) {
    hardErrors.push('Contract Rate must be a non-negative number.');
  } else if (rateVal === 0) {
    softWarnings.push('Contract Rate is 0.00 INR.');
  }

  const scrapVal = scrapPctText !== undefined ? (scrapPctText.trim() === '' ? 0 : Number(scrapPctText.trim())) : Number(raw.scrapAllowancePct);
  if (!Number.isFinite(scrapVal) || scrapVal < 0 || scrapVal > 100) {
    hardErrors.push('Scrap Allowance % must be between 0 and 100.');
  }

  if (validFrom && !isValidPurchaseDate(validFrom)) {
    hardErrors.push('Valid From date is invalid.');
  }
  if (validTo && !isValidPurchaseDate(validTo)) {
    hardErrors.push('Valid To date is invalid.');
  }
  if (validFrom && validTo && isEndDateBeforeStartDate(validFrom, validTo)) {
    hardErrors.push('Valid To date cannot be earlier than Valid From date.');
  }

  if (status === 'ACTIVE' && vendorName && processName) {
    const dup = existingRates.find(
      (r) =>
        r.id !== (editingId || '') &&
        r.status === 'ACTIVE' &&
        r.vendorName.trim().toLowerCase() === vendorName.toLowerCase() &&
        r.processName.trim().toLowerCase() === processName.toLowerCase() &&
        r.itemName.trim().toLowerCase() === itemName.toLowerCase()
    );
    if (dup) {
      softWarnings.push(`Another ACTIVE contract already exists for ${vendorName} — ${processName}${itemName ? ` (${itemName})` : ''}.`);
    }
  }

  return {
    normalized: {
      vendorName,
      processName,
      itemName,
      uom,
      contractRate: Number.isFinite(rateVal) ? round2(Math.max(0, rateVal)) : 0,
      scrapAllowancePct: Number.isFinite(scrapVal) ? round2(Math.max(0, scrapVal)) : 0,
      validFrom,
      validTo,
      status,
      remark,
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}
