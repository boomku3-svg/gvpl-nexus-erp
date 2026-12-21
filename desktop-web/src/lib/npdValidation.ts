import type {
  ConfigMasterRecord,
  ItemRecord,
  PrcRecord,
  PurchaseDocRecord,
  SalesDocRecord,
} from '../types/erp';
import { parseAnyDate, parseSalesLines, type SalesLineItem } from './salesHelpers';

export const NPD_DEFAULT_NF_REASONS = [
  'NF - 001 — Manufacturing facility not available.',
  'NF - 002 — Critical Parts',
  "NF - 003 — Customer's stringent requirement",
  'NF - 004 — Not suitable for our machines.',
];

export const NPD_ACTIVE_PRC_STATUSES = new Set(['PLANNING', 'IN_PROGRESS', 'ON_HOLD']);
export const NPD_CLOSED_ENQUIRY_STATUSES = new Set(['CANCELLED', 'COMPLETED', 'SHORT_CLOSED']);
export const NPD_CLOSED_INDENT_STATUSES = new Set(['CANCELLED', 'REJECTED', 'CLOSED', 'COMPLETED']);

export type NpdQueueTab = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'NEW_ITEMS' | 'SAMPLE_PRCS' | 'ALL';
export type NpdLineFeasibilityStatus = 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE';

export interface NpdRbacCapabilities {
  isAdmin: boolean;
  canApproveNpd: boolean;
  canModifyNpd: boolean;
  canWriteSales: boolean;
  canWriteProduction: boolean;
  canWritePurchase: boolean;
  canDecideNpd: boolean;
  canReopenOrOverride: boolean;
  canManageNfReasons: boolean;
  canPromoteItems: boolean;
}

export interface NpdValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
}

export interface NpdEnquiryLinks {
  quotations: SalesDocRecord[];
  activeQuotation: SalesDocRecord | null;
  samplePrcs: PrcRecord[];
  activeSamplePrcs: PrcRecord[];
  indents: PurchaseDocRecord[];
  activeIndents: PurchaseDocRecord[];
}

export function normNpdKey(value?: string | null): string {
  return String(value ?? '').trim().toLowerCase();
}

export function escapeNpdHtml(raw?: string | number | null): string {
  return String(raw ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function formatNpdQty(value?: number | null): string {
  const n = Number(value ?? 0);
  if (!Number.isFinite(n)) return '0';
  const rounded = Math.round(n * 1000) / 1000;
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(3).replace(/\.?0+$/, '');
}

export function buildNpdRbacCapabilities(params: {
  isAdmin: boolean;
  canApproveNpd: boolean;
  canModifyNpd: boolean;
  canWriteSales: boolean;
  canWriteProduction: boolean;
  canWritePurchase: boolean;
}): NpdRbacCapabilities {
  const { isAdmin, canApproveNpd, canModifyNpd, canWriteSales, canWriteProduction, canWritePurchase } = params;
  const canDecide = isAdmin || canApproveNpd || canModifyNpd;
  return {
    isAdmin,
    canApproveNpd: isAdmin || canApproveNpd,
    canModifyNpd: isAdmin || canModifyNpd,
    canWriteSales: isAdmin || canWriteSales,
    canWriteProduction: isAdmin || canWriteProduction,
    canWritePurchase: isAdmin || canWritePurchase,
    canDecideNpd: canDecide,
    canReopenOrOverride: isAdmin,
    canManageNfReasons: canDecide,
    canPromoteItems: canDecide,
  };
}

export function isCancelledEnquiry(enquiry: Pick<SalesDocRecord, 'status'>): boolean {
  return String(enquiry.status || '').trim().toUpperCase() === 'CANCELLED';
}

export function isClosedLockedEnquiry(enquiry: Pick<SalesDocRecord, 'status'>): boolean {
  return NPD_CLOSED_ENQUIRY_STATUSES.has(String(enquiry.status || '').trim().toUpperCase());
}

export function classifyEnquiryQueue(
  enquiry: Pick<SalesDocRecord, 'status' | 'feasibleStatus'>
): 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED' {
  const status = String(enquiry.status || '').trim().toUpperCase();
  const feas = String(enquiry.feasibleStatus || 'PENDING').trim().toUpperCase();
  if (status === 'CANCELLED') return 'CANCELLED';
  if (feas === 'NOT_FEASIBLE' || status === 'REGRETTED') return 'REJECTED';
  if (feas === 'FEASIBLE') return 'ACCEPTED';
  return 'PENDING';
}

export function nextNfReasonCode(configMasters: ConfigMasterRecord[]): string {
  const nfRecords = configMasters.filter((c) => c.masterType === 'NON_FEASIBILITY_REASON');
  let maxSeq = nfRecords.length > 0 ? 0 : NPD_DEFAULT_NF_REASONS.length;
  for (const r of nfRecords) {
    const m = String(r.code || '').match(/(\d+)\s*$/);
    if (m) {
      const seq = Number.parseInt(m[1], 10);
      if (Number.isFinite(seq) && seq > maxSeq) maxSeq = seq;
    }
  }
  return `NF - ${String(maxSeq + 1).padStart(3, '0')}`;
}

export function validateNfReasonSave(params: {
  code: string;
  name: string;
  configMasters: ConfigMasterRecord[];
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { code, name, configMasters, rbac } = params;
  const errors: string[] = [];
  if (!rbac.canManageNfReasons) {
    errors.push('Access denied: NPD Approve or Modify permission required to add Non-Feasibility reasons.');
  }
  const cleanName = name.trim();
  const cleanCode = code.trim() || nextNfReasonCode(configMasters);
  if (!cleanName) {
    errors.push('Reason description is required.');
  }
  if (!cleanCode) {
    errors.push('Reason code is required.');
  }
  const existing = configMasters.filter(
    (c) => c.masterType === 'NON_FEASIBILITY_REASON' && String(c.status || '').toUpperCase() !== 'INACTIVE'
  );
  if (existing.some((c) => normNpdKey(c.code) === normNpdKey(cleanCode))) {
    errors.push(`Non-Feasibility reason code "${cleanCode}" already exists.`);
  }
  if (cleanName && existing.some((c) => normNpdKey(c.name) === normNpdKey(cleanName))) {
    errors.push(`Non-Feasibility reason "${cleanName}" already exists.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function findMatchingNewEnquiryItems(
  lines: SalesLineItem[],
  items: ItemRecord[]
): ItemRecord[] {
  const seenIds = new Set<string>();
  const matched: ItemRecord[] = [];
  for (const ln of lines) {
    const found =
      (ln.itemId && items.find((it) => it.id === ln.itemId)) ||
      (ln.itemName && items.find((it) => normNpdKey(it.itemName) === normNpdKey(ln.itemName)));
    if (
      found &&
      String(found.enquiryStatus || '').trim().toUpperCase() === 'NEW_ENQUIRY' &&
      !seenIds.has(found.id)
    ) {
      seenIds.add(found.id);
      matched.push(found);
    }
  }
  return matched;
}

export function findEnquiryLinkedDocs(params: {
  enquiry: SalesDocRecord;
  salesDocs: SalesDocRecord[];
  prcs: PrcRecord[];
  purchaseDocs: PurchaseDocRecord[];
}): NpdEnquiryLinks {
  const { enquiry, salesDocs, prcs, purchaseDocs } = params;
  const enqId = String(enquiry.id || '').trim();
  const enqNoKey = normNpdKey(enquiry.docNo);

  const quotations = salesDocs.filter((d) => {
    if (String(d.docType || '').toUpperCase() !== 'QUOTATION') return false;
    if (enqId && String(d.sourceDocId || '').trim() === enqId) return true;
    return Boolean(enqNoKey) && !String(d.sourceDocId || '').trim() && normNpdKey(d.sourceDocNo) === enqNoKey;
  });
  const activeQuotation =
    quotations.find((q) => !['CANCELLED', 'REGRETTED'].includes(String(q.status || '').toUpperCase())) || null;

  const samplePrcs = prcs.filter((p) => {
    if (!enqNoKey) return false;
    const isNpdRoute = String(p.mfgRoute || '').toUpperCase() === 'NPD';
    const soMatch = normNpdKey(p.soNo) === enqNoKey;
    const remarkMatch = String(p.remark || '').toLowerCase().includes(enqNoKey);
    return (isNpdRoute && (soMatch || remarkMatch)) || soMatch;
  });
  const activeSamplePrcs = samplePrcs.filter((p) =>
    NPD_ACTIVE_PRC_STATUSES.has(String(p.status || '').toUpperCase())
  );

  const indents = purchaseDocs.filter((pd) => {
    if (String(pd.docType || '').toUpperCase() !== 'INDENT') return false;
    if (!enqNoKey) return false;
    const refMatch = normNpdKey(pd.quotNo) === enqNoKey;
    const remarkMatch = String(pd.remark || '').toLowerCase().includes(enqNoKey);
    return refMatch || remarkMatch;
  });
  const activeIndents = indents.filter(
    (pd) => !NPD_CLOSED_INDENT_STATUSES.has(String(pd.status || '').toUpperCase())
  );

  return {
    quotations,
    activeQuotation,
    samplePrcs,
    activeSamplePrcs,
    indents,
    activeIndents,
  };
}

export function validateNpdLineFeasibility(lines: SalesLineItem[]): NpdValidationResult {
  const errors: string[] = [];
  const warnings: string[] = [];
  let feasibleCount = 0;
  let notFeasibleCount = 0;

  lines.forEach((ln, idx) => {
    const label = `Line ${idx + 1}${ln.itemName ? ` (${ln.itemName})` : ''}`;
    if (!Number.isFinite(ln.qty) || ln.qty <= 0) {
      errors.push(`${label}: Quantity must be greater than 0.`);
    }
    if (!Number.isFinite(ln.toolCost) || ln.toolCost < 0) {
      errors.push(`${label}: Tooling cost cannot be negative.`);
    }
    const leadDays = Number(ln.estLeadTimeDays ?? 0);
    if (!Number.isFinite(leadDays) || leadDays < 0) {
      errors.push(`${label}: Estimated lead time cannot be negative.`);
    }
    const st = String(ln.feasibilityStatus || 'PENDING').trim().toUpperCase();
    if (!['PENDING', 'FEASIBLE', 'NOT_FEASIBLE'].includes(st)) {
      errors.push(`${label}: Invalid feasibility status "${ln.feasibilityStatus}".`);
    } else if (st === 'FEASIBLE') {
      feasibleCount++;
    } else if (st === 'NOT_FEASIBLE') {
      notFeasibleCount++;
    }
  });

  if (lines.length > 0 && notFeasibleCount > 0 && feasibleCount > 0) {
    warnings.push(
      `Partial feasibility: ${feasibleCount} line(s) Feasible and ${notFeasibleCount} line(s) Not Feasible.`
    );
  }
  return { valid: errors.length === 0, errors, warnings };
}

export function validateNpdApproveDecision(params: {
  enquiry: SalesDocRecord;
  lines: SalesLineItem[];
  targetDate?: string;
  estLeadTimeDays?: number;
  overrideReason?: string;
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, lines, targetDate = '', estLeadTimeDays = 0, overrideReason = '', rbac } = params;
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!rbac.canDecideNpd) {
    errors.push('Access denied: NPD Approve or Modify permission required to mark enquiries feasible.');
  }
  if (isClosedLockedEnquiry(enquiry)) {
    if (!rbac.canReopenOrOverride) {
      errors.push(
        `Enquiry ${enquiry.docNo} is ${String(enquiry.status).replace(/_/g, ' ')} and locked. Only Admin can override.`
      );
    } else if (overrideReason.trim().length < 3) {
      errors.push(`Admin override reason (min 3 characters) is required for closed Enquiry ${enquiry.docNo}.`);
    }
  }
  if (targetDate.trim() && !parseAnyDate(targetDate.trim())) {
    errors.push(`Invalid target completion date "${targetDate}".`);
  }
  if (!Number.isFinite(estLeadTimeDays) || estLeadTimeDays < 0) {
    errors.push('Estimated overall lead time cannot be negative.');
  }

  const lineRes = validateNpdLineFeasibility(lines);
  errors.push(...lineRes.errors);
  warnings.push(...lineRes.warnings);

  if (lines.length > 0) {
    const anyFeasible = lines.some((l) => String(l.feasibilityStatus || 'PENDING').toUpperCase() === 'FEASIBLE');
    const allNotFeasible = lines.every((l) => String(l.feasibilityStatus || 'PENDING').toUpperCase() === 'NOT_FEASIBLE');
    if (allNotFeasible && !anyFeasible) {
      errors.push('All enquiry lines are marked NOT FEASIBLE. Use Reject instead, or mark at least one line FEASIBLE.');
    }
  }

  return { valid: errors.length === 0, errors, warnings };
}

export function validateNpdRejectDecision(params: {
  enquiry: SalesDocRecord;
  reason: string;
  salesDocs: SalesDocRecord[];
  prcs: PrcRecord[];
  overrideReason?: string;
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, reason, salesDocs, prcs, overrideReason = '', rbac } = params;
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!rbac.canDecideNpd) {
    errors.push('Access denied: NPD Approve or Modify permission required to reject enquiries.');
  }
  if (!reason.trim()) {
    errors.push('Please select or enter a Non-Feasibility reason.');
  }
  if (isClosedLockedEnquiry(enquiry)) {
    if (!rbac.canReopenOrOverride) {
      errors.push(
        `Enquiry ${enquiry.docNo} is ${String(enquiry.status).replace(/_/g, ' ')} and locked. Only Admin can override.`
      );
    } else if (overrideReason.trim().length < 3) {
      errors.push(`Admin override reason (min 3 characters) is required for closed Enquiry ${enquiry.docNo}.`);
    }
  }

  const links = findEnquiryLinkedDocs({ enquiry, salesDocs, prcs, purchaseDocs: [] });
  const blockers: string[] = [];
  if (links.activeQuotation) {
    blockers.push(`Quotation ${links.activeQuotation.docNo}`);
  }
  if (links.activeSamplePrcs.length > 0) {
    blockers.push(`Sample PRC ${links.activeSamplePrcs.map((p) => p.prcNo).join(', ')}`);
  }
  if (blockers.length > 0) {
    if (!rbac.canReopenOrOverride) {
      errors.push(
        `Cannot reject ${enquiry.docNo}: active downstream document(s) exist (${blockers.join('; ')}). Admin override required.`
      );
    } else if (overrideReason.trim().length < 3) {
      errors.push(
        `Active downstream document(s) exist (${blockers.join('; ')}). Enter Admin override reason (min 3 characters).`
      );
    } else {
      warnings.push(`Overriding active downstream link(s): ${blockers.join('; ')}.`);
    }
  }

  return { valid: errors.length === 0, errors, warnings };
}

export function validateNpdReopenDecision(params: {
  enquiry: SalesDocRecord;
  reopenReason: string;
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, reopenReason, rbac } = params;
  const errors: string[] = [];
  if (!rbac.canReopenOrOverride) {
    errors.push('Only Admin can reopen rejected, accepted, or closed NPD enquiries.');
  }
  if (reopenReason.trim().length < 3) {
    errors.push('Reopen reason (minimum 3 characters) is required.');
  }
  const queue = classifyEnquiryQueue(enquiry);
  if (queue === 'PENDING' && !isClosedLockedEnquiry(enquiry)) {
    errors.push(`Enquiry ${enquiry.docNo} is already Pending NPD review.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateNpdQuotationHandoff(params: {
  enquiry: SalesDocRecord;
  salesDocs: SalesDocRecord[];
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, salesDocs, rbac } = params;
  const errors: string[] = [];
  if (!rbac.canWriteSales) {
    errors.push('Access denied: Sales Write permission required to raise a Quotation.');
  }
  const queue = classifyEnquiryQueue(enquiry);
  if (queue === 'CANCELLED') {
    errors.push(`Cannot raise Quotation: Enquiry ${enquiry.docNo} is CANCELLED.`);
  } else if (queue === 'REJECTED') {
    errors.push(`Cannot raise Quotation: Enquiry ${enquiry.docNo} is marked NOT FEASIBLE / REGRETTED.`);
  }
  const links = findEnquiryLinkedDocs({ enquiry, salesDocs, prcs: [], purchaseDocs: [] });
  if (links.activeQuotation) {
    errors.push(`Duplicate Quotation blocked: ${enquiry.docNo} already has Quotation ${links.activeQuotation.docNo}.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateNpdSamplePrcHandoff(params: {
  enquiry: SalesDocRecord;
  itemName: string;
  qty: number;
  prcs: PrcRecord[];
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, itemName, qty, prcs, rbac } = params;
  const errors: string[] = [];
  if (!rbac.canWriteProduction) {
    errors.push('Access denied: Production Write permission required to raise a Sample PRC.');
  }
  const queue = classifyEnquiryQueue(enquiry);
  if (queue === 'CANCELLED') {
    errors.push(`Cannot raise Sample PRC: Enquiry ${enquiry.docNo} is CANCELLED.`);
  } else if (queue === 'REJECTED') {
    errors.push(`Cannot raise Sample PRC: Enquiry ${enquiry.docNo} is NOT FEASIBLE / REGRETTED.`);
  }
  const cleanItem = itemName.trim();
  if (!cleanItem) {
    errors.push('Select an enquiry line item for the Sample PRC.');
  }
  if (!Number.isFinite(qty) || qty <= 0) {
    errors.push('Sample PRC quantity must be greater than 0.');
  }
  const enqNoKey = normNpdKey(enquiry.docNo);
  const itemKey = normNpdKey(cleanItem);
  const dup = prcs.find(
    (p) =>
      NPD_ACTIVE_PRC_STATUSES.has(String(p.status || '').toUpperCase()) &&
      normNpdKey(p.soNo) === enqNoKey &&
      normNpdKey(p.productName) === itemKey
  );
  if (dup) {
    errors.push(`Duplicate Sample PRC blocked: open PRC ${dup.prcNo} (${dup.status}) already exists for "${cleanItem}".`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateNpdIndentHandoff(params: {
  enquiry: SalesDocRecord;
  itemName: string;
  qty: number;
  purchaseDocs: PurchaseDocRecord[];
  rbac: NpdRbacCapabilities;
}): NpdValidationResult {
  const { enquiry, itemName, qty, purchaseDocs, rbac } = params;
  const errors: string[] = [];
  if (!rbac.canWritePurchase) {
    errors.push('Access denied: Purchase Write permission required to raise a Purchase Indent.');
  }
  const queue = classifyEnquiryQueue(enquiry);
  if (queue === 'CANCELLED') {
    errors.push(`Cannot raise Purchase Indent: Enquiry ${enquiry.docNo} is CANCELLED.`);
  } else if (queue === 'REJECTED') {
    errors.push(`Cannot raise Purchase Indent: Enquiry ${enquiry.docNo} is NOT FEASIBLE / REGRETTED.`);
  }
  const cleanItem = itemName.trim();
  if (!cleanItem) {
    errors.push('Select an enquiry line item for the Purchase Indent.');
  }
  if (!Number.isFinite(qty) || qty <= 0) {
    errors.push('Purchase Indent quantity must be greater than 0.');
  }
  const enqNoKey = normNpdKey(enquiry.docNo);
  const itemKey = normNpdKey(cleanItem);
  const dup = purchaseDocs.find((pd) => {
    if (String(pd.docType || '').toUpperCase() !== 'INDENT') return false;
    if (NPD_CLOSED_INDENT_STATUSES.has(String(pd.status || '').toUpperCase())) return false;
    const refsEnq =
      normNpdKey(pd.quotNo) === enqNoKey || String(pd.remark || '').toLowerCase().includes(enqNoKey);
    if (!refsEnq) return false;
    return (
      normNpdKey(pd.itemName) === itemKey ||
      String(pd.lineItemsText || '').toLowerCase().includes(itemKey) ||
      String(pd.remark || '').toLowerCase().includes(itemKey)
    );
  });
  if (dup) {
    errors.push(
      `Duplicate Purchase Indent blocked: open Indent ${dup.docNo} (${dup.status}) already exists for "${cleanItem}".`
    );
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function extractEnquiryRefsForItem(item: ItemRecord, enquiries: SalesDocRecord[]): SalesDocRecord[] {
  const itemId = String(item.id || '').trim();
  const itemNameKey = normNpdKey(item.itemName);
  return enquiries.filter((se) => {
    const lines = parseSalesLines(se.itemsJson);
    return lines.some(
      (ln) => (itemId && ln.itemId === itemId) || (itemNameKey && normNpdKey(ln.itemName) === itemNameKey)
    );
  });
}
