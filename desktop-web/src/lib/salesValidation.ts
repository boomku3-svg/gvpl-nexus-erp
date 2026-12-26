import type {
  CrmServiceRecord,
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  PrcRecord,
  QcRecord,
  SalesDocRecord,
} from '../types/erp';
import {
  evaluateDeliveryChallanGate,
  evaluatePackingGate,
  validateDeliveryChallanAgainstSo,
} from './erpValidation';
import {
  computePackingSlipConsumption,
  extractLinkedPackingNo,
  findLinkedInvoiceForChallan,
  parseLogisticsMeta,
  validateDispatchLogisticsMeta,
} from './packingDispatchEngine';
import {
  effectiveDispatchType,
  parseAnyDate,
  parseChallanBatches,
  parsePackingBatches,
  parseSalesLines,
  type SalesLineItem,
} from './salesHelpers';

export const SALES_EPS = 0.001;

const CLOSED_SALES_DOC_STATUSES = new Set(['COMPLETED', 'SHORT_CLOSED', 'CANCELLED', 'CLOSED', 'REGRETTED']);
const CLOSED_PACKING_STATUSES = new Set(['COMPLETED', 'DISPATCHED', 'CANCELLED', 'CLOSED']);
const CLOSED_CHALLAN_STATUSES = new Set(['DISPATCHED', 'DELIVERED', 'COMPLETED', 'CANCELLED', 'CLOSED']);
const CLOSED_CRM_STATUSES = new Set(['WON', 'LOST', 'CLOSED', 'EXPIRED']);

export type SalesDueStatus = 'OVERDUE' | 'DUE_TODAY' | 'UPCOMING' | 'NONE';

export interface SalesRbacCapabilities {
  isAdmin: boolean;
  canWriteSales: boolean;
  canModifySales: boolean;
  canDeleteSales: boolean;
  canModifyNpd: boolean;
  canWritePurchase: boolean;
  canWriteProduction: boolean;
  canOverrideClosed: boolean;
}

export interface SalesValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
}

export function normSalesKey(v?: string | null): string {
  return String(v ?? '').trim().toLowerCase();
}

export function roundSalesQty(v: number): number {
  if (!Number.isFinite(v)) return 0;
  return Math.round(v * 1000) / 1000;
}

export function buildSalesRbacCapabilities(params: {
  isAdmin: boolean;
  canWriteSales: boolean;
  canModifySales: boolean;
  canDeleteSales: boolean;
  canModifyNpd?: boolean;
  canWritePurchase?: boolean;
  canWriteProduction?: boolean;
}): SalesRbacCapabilities {
  const {
    isAdmin,
    canWriteSales,
    canModifySales,
    canDeleteSales,
    canModifyNpd = false,
    canWritePurchase = false,
    canWriteProduction = false,
  } = params;
  return {
    isAdmin,
    canWriteSales: isAdmin || canWriteSales,
    canModifySales: isAdmin || canModifySales,
    canDeleteSales: isAdmin || canDeleteSales,
    canModifyNpd: isAdmin || canModifyNpd,
    canWritePurchase: isAdmin || canWritePurchase,
    canWriteProduction: isAdmin || canWriteProduction,
    canOverrideClosed: isAdmin,
  };
}

export function isClosedSalesDocStatus(status?: string | null): boolean {
  return CLOSED_SALES_DOC_STATUSES.has(String(status ?? '').trim().toUpperCase());
}

export function isClosedDispatchStatus(recordType: string, status?: string | null): boolean {
  const st = String(status ?? '').trim().toUpperCase();
  return String(recordType).toUpperCase() === 'PACKING'
    ? CLOSED_PACKING_STATUSES.has(st)
    : CLOSED_CHALLAN_STATUSES.has(st);
}

export function isClosedCrmStatus(status?: string | null): boolean {
  return CLOSED_CRM_STATUSES.has(String(status ?? '').trim().toUpperCase());
}

export function computeSalesDueStatus(dueDays: number | null, pendingQty: number): SalesDueStatus {
  if (pendingQty <= SALES_EPS || dueDays === null) return 'NONE';
  if (dueDays < 0) return 'OVERDUE';
  if (dueDays === 0) return 'DUE_TODAY';
  return 'UPCOMING';
}

export function nextCrmDocNo(
  recordType: string,
  fyShort: string,
  existing: CrmServiceRecord[]
): string {
  const prefix = String(recordType).toUpperCase() === 'WARRANTY_SERVICE' ? 'WRN' : 'CRM';
  const base = `${prefix}/${fyShort}/`;
  let maxSeq = 0;
  for (const rec of existing) {
    const raw = String(rec.docNo || '').trim();
    if (!raw.toUpperCase().startsWith(`${prefix}/`)) continue;
    let seq = 0;
    if (raw.toUpperCase().startsWith(base.toUpperCase())) {
      seq = Number.parseInt(raw.split('/').pop() || '0', 10) || 0;
    } else {
      const m = raw.match(/(\d+)$/);
      seq = m ? Number.parseInt(m[1], 10) || 0 : 0;
    }
    if (seq > maxSeq) maxSeq = seq;
  }
  return `${base}${String(maxSeq + 1).padStart(3, '0')}`;
}

export function computeAlreadyDispatchedForSo(
  soNo: string,
  existingDispatches: DispatchRecord[],
  excludeDispatchId = ''
): Record<string, number> {
  const target = normSalesKey(soNo);
  if (!target) return {};
  const acc: Record<string, number> = {};
  for (const d of existingDispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (normSalesKey(d.soNo) !== target) continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;
    if (effectiveDispatchType(d) !== 'DELIVERY_CHALLAN') continue;
    const lines = parseSalesLines(d.itemsJson);
    if (lines.length > 0) {
      for (const ln of lines) {
        const k = normSalesKey(ln.itemName);
        if (k && ln.qty > 0) acc[k] = roundSalesQty((acc[k] || 0) + ln.qty);
      }
    } else if (d.productName && (Number(d.totalQty) || 0) > 0) {
      const k = normSalesKey(d.productName);
      acc[k] = roundSalesQty((acc[k] || 0) + Number(d.totalQty));
    }
  }
  return acc;
}

export function computeAlreadyPackedForSo(
  soNo: string,
  existingDispatches: DispatchRecord[],
  excludeDispatchId = ''
): Record<string, number> {
  const target = normSalesKey(soNo);
  if (!target) return {};
  const acc: Record<string, number> = {};
  for (const d of existingDispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (normSalesKey(d.soNo) !== target) continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;
    if (effectiveDispatchType(d) !== 'PACKING') continue;
    const k = normSalesKey(d.productName);
    if (k && (Number(d.totalQty) || 0) > 0) {
      acc[k] = roundSalesQty((acc[k] || 0) + Number(d.totalQty));
    }
  }
  return acc;
}

export function validateSalesLines(lines: SalesLineItem[], docType: string): string[] {
  const errors: string[] = [];
  if (lines.length === 0) {
    return ['Add at least one line item.'];
  }
  const normalizedType = String(docType || '').trim().toUpperCase();
  const allowZeroRate = normalizedType === 'ENQUIRY';
  lines.forEach((line, idx) => {
    const label = `Line ${idx + 1}${line.itemName.trim() ? ` (${line.itemName.trim()})` : ''}`;
    if (!line.itemName.trim()) {
      errors.push(`${label}: Item Name is required.`);
    }
    if (!Number.isFinite(line.qty) || line.qty <= 0) {
      errors.push(`${label}: Quantity must be greater than 0.`);
    }
    if (!Number.isFinite(line.price) || line.price < 0) {
      errors.push(`${label}: Rate cannot be negative.`);
    } else if (!allowZeroRate && line.price <= 0) {
      errors.push(`${label}: Rate must be greater than 0 for ${normalizedType.replace(/_/g, ' ')}.`);
    }
    if (!Number.isFinite(line.toolCost) || line.toolCost < 0) {
      errors.push(`${label}: Tool cost cannot be negative.`);
    }
    if (!Number.isFinite(line.discPercent) || line.discPercent < 0 || line.discPercent > 100) {
      errors.push(`${label}: Discount % must be between 0 and 100.`);
    }
    if (!Number.isFinite(line.gstPercent) || line.gstPercent < 0 || line.gstPercent > 28) {
      errors.push(`${label}: GST % must be between 0 and 28.`);
    }
    if (line.deliveryDate && line.deliveryDate.trim() && !parseAnyDate(line.deliveryDate)) {
      errors.push(`${label}: Invalid delivery date "${line.deliveryDate}".`);
    }
  });
  return errors;
}

export function validateSalesDocSave(params: {
  doc: Partial<SalesDocRecord> & { id?: string };
  lines: SalesLineItem[];
  existingDocs: SalesDocRecord[];
  previousDoc?: SalesDocRecord | null;
  rbac?: SalesRbacCapabilities;
}): SalesValidationResult {
  const { doc, lines, existingDocs, previousDoc = null, rbac } = params;
  const errors: string[] = [];
  const warnings: string[] = [];
  const isEdit = Boolean(doc.id && doc.id.trim());
  const docType = String(doc.docType || 'ENQUIRY').trim().toUpperCase();
  const docLabel = docType.replace(/_/g, ' ');

  if (rbac) {
    if (!isEdit && !rbac.canWriteSales) {
      errors.push(`Access denied: Sales Write permission required to create ${docLabel}.`);
    }
    const npdEnquiryModify = isEdit && docType === 'ENQUIRY' && rbac.canModifyNpd;
    if (isEdit && !rbac.canModifySales && !npdEnquiryModify) {
      errors.push(`Access denied: Sales Modify permission required to edit ${docLabel}.`);
    }
    if (isEdit && previousDoc && isClosedSalesDocStatus(previousDoc.status) && !rbac.canOverrideClosed) {
      errors.push(
        `${docLabel} ${previousDoc.docNo} is ${String(previousDoc.status).replace(/_/g, ' ')} and locked. Only Admin can edit or reopen closed documents.`
      );
    }
  }

  if (!String(doc.customerName || '').trim()) {
    errors.push('Customer is required.');
  }

  const docDateStr = String(doc.docDate || '').trim();
  const docDate = docDateStr ? parseAnyDate(docDateStr) : null;
  if (!docDateStr) {
    errors.push('Document Date is required.');
  } else if (!docDate) {
    errors.push(`Invalid Document Date "${docDateStr}".`);
  }

  const deliveryDateStr = String(doc.deliveryDate || '').trim();
  if (deliveryDateStr) {
    const delDate = parseAnyDate(deliveryDateStr);
    if (!delDate) {
      errors.push(`Invalid Delivery Date "${deliveryDateStr}".`);
    } else if (docDate && delDate.getTime() < docDate.getTime()) {
      errors.push(`Delivery Date (${deliveryDateStr}) cannot be before Document Date (${docDateStr}).`);
    }
  }

  const refDateStr = String(doc.refDate || '').trim();
  if (refDateStr && !parseAnyDate(refDateStr)) {
    errors.push(`Invalid Reference Date "${refDateStr}".`);
  }

  const freight = Number(doc.freightAmount ?? 0);
  const packing = Number(doc.packingAmount ?? 0);
  if (!Number.isFinite(freight) || freight < 0) errors.push('Freight Amount cannot be negative.');
  if (!Number.isFinite(packing) || packing < 0) errors.push('Packing Amount cannot be negative.');

  const docNo = String(doc.docNo || '').trim();
  const revNo = String(doc.revNo || '').trim() || '00';
  if (docNo) {
    const dup = existingDocs.find((ex) => {
      if (doc.id && ex.id === doc.id) return false;
      if (String(ex.docType || '').toUpperCase() !== docType) return false;
      if (normSalesKey(ex.docNo) !== normSalesKey(docNo)) return false;
      if (docType === 'QUOTATION') {
        return normSalesKey(ex.revNo || '00') === normSalesKey(revNo);
      }
      return true;
    });
    if (dup) {
      errors.push(
        docType === 'QUOTATION'
          ? `Duplicate Quotation "${docNo}" Rev "${revNo}" already exists.`
          : `Duplicate ${docLabel} number "${docNo}" already exists.`
      );
    }
  }

  const srcId = String(doc.sourceDocId || '').trim();
  const srcNo = String(doc.sourceDocNo || '').trim();
  const normSrcNo = normSalesKey(srcNo);
  if (
    !isEdit &&
    ((docType === 'QUOTATION' && Boolean(srcId)) ||
      (docType === 'SALES_ORDER' && (Boolean(srcId) || Boolean(normSrcNo))))
  ) {
    const existingDownstream = existingDocs.find((ex) => {
      if (ex.id === doc.id) return false;
      if (String(ex.docType || '').toUpperCase() !== docType) return false;
      if (['CANCELLED', 'REGRETTED'].includes(String(ex.status || '').toUpperCase())) return false;
      if (docType === 'QUOTATION' && Boolean(docNo) && normSalesKey(ex.docNo) === normSalesKey(docNo)) {
        return false;
      }
      const sameId = Boolean(srcId) && String(ex.sourceDocId || '').trim() === srcId;
      const sameNo =
        docType === 'SALES_ORDER' &&
        Boolean(normSrcNo) &&
        normSalesKey(ex.sourceDocNo) === normSrcNo;
      return sameId || sameNo;
    });
    if (existingDownstream) {
      const srcLabel = docType === 'QUOTATION' ? 'Enquiry' : 'Quotation';
      errors.push(
        `Duplicate conversion blocked: ${srcLabel} ${doc.sourceDocNo || srcId} already converted to ${existingDownstream.docNo}.`
      );
    }
  }

  if (docType === 'SALES_ORDER' && !isEdit && srcId) {
    const srcQuote = existingDocs.find(
      (ex) => ex.id === srcId && String(ex.docType || '').toUpperCase() === 'QUOTATION'
    );
    if (srcQuote && String(srcQuote.status || '').toUpperCase() === 'CANCELLED') {
      errors.push(`Cannot convert cancelled Quotation ${srcQuote.docNo} to a Sales Order.`);
    }
  }

  errors.push(...validateSalesLines(lines, docType));

  if (docDate) {
    lines.forEach((line, idx) => {
      const lDel = parseAnyDate(line.deliveryDate);
      if (lDel && lDel.getTime() < docDate.getTime()) {
        errors.push(
          `Line ${idx + 1} (${line.itemName.trim()}): Delivery date (${line.deliveryDate}) cannot be before Document Date (${docDateStr}).`
        );
      }
    });
  }

  return { valid: errors.length === 0, errors, warnings };
}

export function validateConversionEligibility(
  sourceDoc: SalesDocRecord,
  targetDocType: 'QUOTATION' | 'SALES_ORDER',
  existingDocs: SalesDocRecord[]
): SalesValidationResult {
  const errors: string[] = [];
  const srcStatus = String(sourceDoc.status || '').toUpperCase();
  if (srcStatus === 'CANCELLED' || srcStatus === 'REGRETTED') {
    errors.push(`Cannot convert ${sourceDoc.docNo} because status is ${srcStatus.replace(/_/g, ' ')}.`);
  }
  if (targetDocType === 'QUOTATION' && String(sourceDoc.feasibleStatus || '').toUpperCase() === 'NOT_FEASIBLE') {
    errors.push(`Cannot convert Enquiry ${sourceDoc.docNo}: feasibility is marked NOT FEASIBLE.`);
  }
  const normSourceNo = normSalesKey(sourceDoc.docNo);
  const dup = existingDocs.find(
    (ex) =>
      String(ex.docType || '').toUpperCase() === targetDocType &&
      !['CANCELLED', 'REGRETTED'].includes(String(ex.status || '').toUpperCase()) &&
      ((Boolean(sourceDoc.id) && String(ex.sourceDocId || '').trim() === String(sourceDoc.id || '').trim()) ||
        (targetDocType === 'SALES_ORDER' &&
          Boolean(normSourceNo) &&
          normSalesKey(ex.sourceDocNo) === normSourceNo))
  );
  if (dup) {
    errors.push(`${sourceDoc.docNo} was already converted to ${dup.docNo}.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateSalesDocDelete(params: {
  doc: SalesDocRecord;
  existingDocs: SalesDocRecord[];
  dispatches: DispatchRecord[];
  prcs: PrcRecord[];
  rbac?: SalesRbacCapabilities;
}): SalesValidationResult {
  const { doc, existingDocs, dispatches, prcs, rbac } = params;
  const errors: string[] = [];
  const docType = String(doc.docType || '').toUpperCase();
  const docLabel = docType.replace(/_/g, ' ');

  if (rbac) {
    if (!rbac.canDeleteSales) {
      errors.push(`Access denied: Sales Delete permission required to delete ${docLabel}.`);
    }
    if (isClosedSalesDocStatus(doc.status) && !rbac.canOverrideClosed) {
      errors.push(
        `${docLabel} ${doc.docNo} is ${String(doc.status).replace(/_/g, ' ')} and locked. Only Admin can delete closed documents.`
      );
    }
  }

  if (docType === 'ENQUIRY' || docType === 'QUOTATION') {
    const child = existingDocs.find(
      (ex) =>
        ex.id !== doc.id &&
        ex.sourceDocId &&
        ex.sourceDocId === doc.id &&
        String(ex.status || '').toUpperCase() !== 'CANCELLED'
    );
    if (child) {
      errors.push(`Cannot delete ${doc.docNo}: linked downstream document ${child.docNo} exists.`);
    }
  }

  if (docType === 'SALES_ORDER' && doc.docNo) {
    const targetSo = normSalesKey(doc.docNo);
    const linkedDispatch = dispatches.find(
      (d) => normSalesKey(d.soNo) === targetSo && String(d.status || '').toUpperCase() !== 'CANCELLED'
    );
    if (linkedDispatch) {
      errors.push(
        `Cannot delete Sales Order ${doc.docNo}: linked ${effectiveDispatchType(linkedDispatch).replace(/_/g, ' ')} ${linkedDispatch.dispatchNo} exists.`
      );
    }
    const linkedPrc = prcs.find(
      (p) =>
        normSalesKey(p.soNo) === targetSo &&
        !['CANCELLED', 'SHORT_CLOSED'].includes(String(p.status || '').toUpperCase())
    );
    if (linkedPrc) {
      errors.push(`Cannot delete Sales Order ${doc.docNo}: linked PRC ${linkedPrc.prcNo} exists.`);
    }
  }

  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validatePackingAgainstSo(params: {
  productName: string;
  packingQty: number;
  so: SalesDocRecord | null | undefined;
  soLines: SalesLineItem[];
  alreadyPackedByItem: Record<string, number>;
}): string | null {
  const { productName, packingQty, so, soLines, alreadyPackedByItem } = params;
  if (!so) return null;
  const st = String(so.status || '').toUpperCase();
  if (st === 'CANCELLED' || st === 'SHORT_CLOSED' || st === 'REGRETTED') {
    return `Sales Order ${so.docNo} is ${st} and cannot be packed.`;
  }
  if (soLines.length === 0) return null;
  const key = normSalesKey(productName);
  const matching = soLines.filter((l) => normSalesKey(l.itemName) === key);
  if (matching.length === 0) return null;
  const ordered = roundSalesQty(matching.reduce((s, l) => s + Math.max(0, Number(l.qty) || 0), 0));
  const prevPacked = Math.max(0, alreadyPackedByItem[key] || 0);
  const remaining = roundSalesQty(Math.max(0, ordered - prevPacked));
  if (packingQty > remaining + SALES_EPS) {
    return `Packing qty (${roundSalesQty(packingQty)}) for "${productName}" exceeds remaining SO ${so.docNo} qty (${remaining} of ${ordered}).`;
  }
  return null;
}

export function validateDispatchSave(params: {
  dsp: Partial<DispatchRecord> & { id?: string };
  existingDispatches: DispatchRecord[];
  allSalesDocs: SalesDocRecord[];
  items: ItemRecord[];
  prcs: PrcRecord[];
  qcRecords: QcRecord[];
  previousDispatch?: DispatchRecord | null;
  rbac?: SalesRbacCapabilities;
  financeVouchers?: FinanceVoucherRecord[];
}): SalesValidationResult {
  const {
    dsp,
    existingDispatches,
    allSalesDocs,
    items,
    prcs,
    qcRecords,
    previousDispatch = null,
    rbac,
    financeVouchers = [],
  } = params;
  const errors: string[] = [];
  const isEdit = Boolean(dsp.id && dsp.id.trim());
  const normType = effectiveDispatchType(dsp);
  const label = normType === 'PACKING' ? 'Packing Slip' : 'Delivery Challan';

  if (rbac) {
    if (!isEdit && !rbac.canWriteSales) {
      errors.push(`Access denied: Packing & Dispatch Write permission required to create ${label}.`);
    }
    if (isEdit && !rbac.canModifySales) {
      errors.push(`Access denied: Packing & Dispatch Modify permission required to edit ${label}.`);
    }
    if (isEdit && previousDispatch) {
      const prevPodDelivered =
        normType === 'DELIVERY_CHALLAN' &&
        parseLogisticsMeta(previousDispatch.boxDetailsText).podStatus === 'DELIVERED';
      const linkedInv =
        normType === 'DELIVERY_CHALLAN' ? findLinkedInvoiceForChallan(previousDispatch, financeVouchers) : null;
      const isBilled = normType === 'DELIVERY_CHALLAN' && (Boolean(String(previousDispatch.invoiceNo || '').trim()) || Boolean(linkedInv));
      if ((isClosedDispatchStatus(normType, previousDispatch.status) || prevPodDelivered || isBilled) && !rbac.canOverrideClosed) {
        const lockReason = isBilled
          ? `linked to Tax Invoice ${linkedInv?.voucherNo || previousDispatch.invoiceNo}`
          : prevPodDelivered
            ? 'POD DELIVERED'
            : String(previousDispatch.status);
        errors.push(
          `${label} ${previousDispatch.dispatchNo} is ${lockReason} and locked. Only Admin can edit or reopen locked dispatch records.`
        );
      }
    }
  }

  if (!String(dsp.customerName || '').trim()) {
    errors.push('Customer is required.');
  }
  if (dsp.dispatchDate && String(dsp.dispatchDate).trim() && !parseAnyDate(dsp.dispatchDate)) {
    errors.push(`Invalid date "${dsp.dispatchDate}".`);
  }
  if (dsp.targetDate && String(dsp.targetDate).trim() && !parseAnyDate(dsp.targetDate)) {
    errors.push(`Invalid target date "${dsp.targetDate}".`);
  }
  const netWt = Number(dsp.netWeightKg ?? 0);
  const grossWt = Number(dsp.grossWeightKg ?? 0);
  if (netWt < 0 || grossWt < 0) errors.push('Net and Gross weights cannot be negative.');
  if (grossWt > 0 && netWt > 0 && grossWt + SALES_EPS < netWt) {
    errors.push(`Gross Weight (${grossWt} kg) cannot be less than Net Weight (${netWt} kg).`);
  }

  const logistics = parseLogisticsMeta(dsp.boxDetailsText);
  errors.push(...validateDispatchLogisticsMeta(logistics, String(dsp.dispatchDate || '')));

  const docNo = String(dsp.dispatchNo || '').trim();
  if (docNo) {
    const dup = existingDispatches.find(
      (ex) =>
        ex.id !== dsp.id &&
        effectiveDispatchType(ex) === normType &&
        normSalesKey(ex.dispatchNo) === normSalesKey(docNo)
    );
    if (dup) {
      errors.push(`Duplicate ${label} number "${docNo}" already exists.`);
    }
  }

  if (String(dsp.status || '').toUpperCase() !== 'CANCELLED') {
    const soKey = normSalesKey(dsp.soNo);
    const linkedSo = soKey
      ? allSalesDocs.find(
          (s) => String(s.docType || '').toUpperCase() === 'SALES_ORDER' && normSalesKey(s.docNo) === soKey
        ) || null
      : null;

    if (normType === 'PACKING') {
      const packBatches = parsePackingBatches(dsp.batchDetailsJson);
      if (packBatches.some((b) => Number(b.packingQty) < 0)) {
        errors.push('Batch packing qty cannot be negative.');
      }
      const totalQty = Number(dsp.totalQty) || 0;
      const activeSum = roundSalesQty(packBatches.reduce((s, b) => s + Math.max(0, Number(b.packingQty) || 0), 0));
      if (activeSum > 0 && Math.abs(activeSum - totalQty) > SALES_EPS) {
        errors.push(`Total Packing Qty (${roundSalesQty(totalQty)}) must match sum of batch quantities (${activeSum}).`);
      }
      if (linkedSo) {
        const soLines = parseSalesLines(linkedSo.itemsJson);
        const packedForSo = computeAlreadyPackedForSo(linkedSo.docNo, existingDispatches, dsp.id || '');
        const soErr = validatePackingAgainstSo({
          productName: String(dsp.productName || ''),
          packingQty: totalQty,
          so: linkedSo,
          soLines,
          alreadyPackedByItem: packedForSo,
        });
        if (soErr) errors.push(soErr);
      }
      const gateErr = evaluatePackingGate({
        productName: String(dsp.productName || ''),
        packingQty: totalQty,
        batches: packBatches,
        items,
        prcs,
        qcRecords,
        dispatches: existingDispatches,
        excludeDispatchId: dsp.id || '',
      });
      if (gateErr) errors.push(gateErr);
    } else {
      const parsed = parseSalesLines(dsp.itemsJson);
      const dcLines =
        parsed.length > 0
          ? parsed.map((l) => ({ itemName: l.itemName, qty: l.qty }))
          : dsp.productName
            ? [{ itemName: dsp.productName, qty: Number(dsp.totalQty) || 0 }]
            : [];
      if (dcLines.some((l) => !Number.isFinite(l.qty) || l.qty <= 0)) {
        errors.push('All Delivery Challan item quantities must be greater than 0.');
      }
      const dcBatches = parseChallanBatches(dsp.batchDetailsJson);
      if (dcBatches.some((b) => Number(b.boxQty) < 0)) {
        errors.push('Challan batch box qty cannot be negative.');
      }
      const batchSum = roundSalesQty(dcBatches.reduce((s, b) => s + Math.max(0, Number(b.boxQty) || 0), 0));
      const lineTotal = roundSalesQty(dcLines.reduce((s, l) => s + Math.max(0, Number(l.qty) || 0), 0));
      if (batchSum > 0 && lineTotal > 0 && batchSum > lineTotal + SALES_EPS) {
        errors.push(`Batch qty sum (${batchSum}) exceeds total Challan qty (${lineTotal}).`);
      }
      for (const b of dcBatches) {
        if (b.stock > 0 && b.boxQty > b.stock + SALES_EPS) {
          errors.push(`Batch ${b.batchNo} qty (${b.boxQty}) exceeds batch stock (${b.stock}).`);
        }
      }

      const linkedPackingNo = extractLinkedPackingNo(dsp);
      if (linkedPackingNo) {
        const linkedPacking = existingDispatches.find(
          (p) =>
            effectiveDispatchType(p) === 'PACKING' &&
            normSalesKey(p.dispatchNo) === normSalesKey(linkedPackingNo)
        );
        if (linkedPacking) {
          if (String(linkedPacking.status || '').toUpperCase() === 'CANCELLED') {
            errors.push(`Cannot dispatch against cancelled Packing Slip ${linkedPacking.dispatchNo}.`);
          } else {
            const consumption = computePackingSlipConsumption(linkedPacking, existingDispatches, dsp.id || '');
            const pkProdKey = normSalesKey(linkedPacking.productName);
            const matchingLineQty = pkProdKey
              ? dcLines
                  .filter((l) => normSalesKey(l.itemName) === pkProdKey)
                  .reduce((s, l) => s + Math.max(0, Number(l.qty) || 0), 0)
              : lineTotal;
            const reqAgainstPk = roundSalesQty(matchingLineQty > 0 ? matchingLineQty : lineTotal);
            if (reqAgainstPk > consumption.remainingQty + SALES_EPS) {
              errors.push(
                `Dispatch qty (${reqAgainstPk}) exceeds remaining Packing Slip ${linkedPacking.dispatchNo} balance (${consumption.remainingQty} of ${consumption.packedQty}).`
              );
            }
          }
        }
      }

      if (linkedSo) {
        const soSt = String(linkedSo.status || '').toUpperCase();
        if (soSt === 'CANCELLED' || soSt === 'SHORT_CLOSED' || soSt === 'REGRETTED') {
          errors.push(`Sales Order ${linkedSo.docNo} is ${soSt} and cannot be dispatched.`);
        } else {
          const soLines = parseSalesLines(linkedSo.itemsJson);
          const already = computeAlreadyDispatchedForSo(linkedSo.docNo, existingDispatches, dsp.id || '');
          const soErr = validateDeliveryChallanAgainstSo(dcLines, linkedSo, soLines, already);
          if (soErr) errors.push(soErr);
        }
      }
      const gateErrors = evaluateDeliveryChallanGate({
        dcLines,
        items,
        qcRecords,
        dispatches: existingDispatches,
        excludeDispatchId: dsp.id || '',
        dcBatches,
        prcs,
      });
      errors.push(...gateErrors);
    }
  }

  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateDispatchDelete(params: {
  dsp: DispatchRecord;
  existingDispatches: DispatchRecord[];
  rbac?: SalesRbacCapabilities;
  financeVouchers?: FinanceVoucherRecord[];
}): SalesValidationResult {
  const { dsp, existingDispatches, rbac, financeVouchers = [] } = params;
  const errors: string[] = [];
  const normType = effectiveDispatchType(dsp);
  const label = normType === 'PACKING' ? 'Packing Slip' : 'Delivery Challan';

  if (rbac) {
    if (!rbac.canDeleteSales) {
      errors.push(`Access denied: Packing & Dispatch Delete permission required to delete ${label}.`);
    }
    const podDelivered =
      normType === 'DELIVERY_CHALLAN' && parseLogisticsMeta(dsp.boxDetailsText).podStatus === 'DELIVERED';
    if ((isClosedDispatchStatus(normType, dsp.status) || podDelivered) && !rbac.canOverrideClosed) {
      errors.push(
        `${label} ${dsp.dispatchNo} is ${podDelivered ? 'POD DELIVERED' : dsp.status} and locked. Only Admin can delete closed dispatch records.`
      );
    }
  }

  if (normType === 'DELIVERY_CHALLAN') {
    const linkedInv = findLinkedInvoiceForChallan(dsp, financeVouchers);
    const invRef = linkedInv?.voucherNo || String(dsp.invoiceNo || '').trim();
    if (invRef && !rbac?.canOverrideClosed) {
      errors.push(`Cannot delete Delivery Challan ${dsp.dispatchNo}: billed under Tax Invoice ${invRef}. Only Admin can override.`);
    }
  }

  if (normType === 'PACKING' && dsp.dispatchNo) {
    const linkedChallan = existingDispatches.find(
      (ex) =>
        ex.id !== dsp.id &&
        effectiveDispatchType(ex) === 'DELIVERY_CHALLAN' &&
        String(ex.status || '').toUpperCase() !== 'CANCELLED' &&
        (normSalesKey(extractLinkedPackingNo(ex)) === normSalesKey(dsp.dispatchNo) ||
          (!extractLinkedPackingNo(ex) &&
            Boolean(dsp.prcNo) &&
            Boolean(dsp.soNo) &&
            normSalesKey(ex.prcNo) === normSalesKey(dsp.prcNo) &&
            normSalesKey(ex.soNo) === normSalesKey(dsp.soNo)))
    );
    if (linkedChallan && !rbac?.canOverrideClosed) {
      errors.push(`Cannot delete Packing ${dsp.dispatchNo}: referenced by Delivery Challan ${linkedChallan.dispatchNo}.`);
    }
  }

  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateCrmServiceSave(params: {
  rec: Partial<CrmServiceRecord> & { id?: string };
  existingRecords: CrmServiceRecord[];
  previousRecord?: CrmServiceRecord | null;
  rbac?: SalesRbacCapabilities;
}): SalesValidationResult {
  const { rec, existingRecords, previousRecord = null, rbac } = params;
  const errors: string[] = [];
  const isEdit = Boolean(rec.id && rec.id.trim());
  const isWarranty = String(rec.recordType || '').toUpperCase() === 'WARRANTY_SERVICE';
  const label = isWarranty ? 'Warranty / AMC Record' : 'CRM Lead';

  if (rbac) {
    if (!isEdit && !rbac.canWriteSales) {
      errors.push(`Access denied: Sales Write permission required to create ${label}.`);
    }
    if (isEdit && !rbac.canModifySales) {
      errors.push(`Access denied: Sales Modify permission required to edit ${label}.`);
    }
    if (isEdit && previousRecord && isClosedCrmStatus(previousRecord.status) && !rbac.canOverrideClosed) {
      errors.push(
        `${label} ${previousRecord.docNo} is ${previousRecord.status} and locked. Only Admin can edit or reopen closed records.`
      );
    }
  }

  if (!String(rec.customerName || '').trim()) {
    errors.push('Customer Name is required.');
  }
  const docNo = String(rec.docNo || '').trim();
  if (docNo) {
    const dup = existingRecords.find((ex) => ex.id !== rec.id && normSalesKey(ex.docNo) === normSalesKey(docNo));
    if (dup) errors.push(`Duplicate reference number "${docNo}" already exists.`);
  }

  if (!isWarranty) {
    const val = Number(rec.expectedValue ?? 0);
    if (!Number.isFinite(val) || val < 0) errors.push('Expected Deal Value cannot be negative.');
    if (rec.followUpDate && String(rec.followUpDate).trim() && !parseAnyDate(rec.followUpDate)) {
      errors.push(`Invalid Follow-Up Date "${rec.followUpDate}".`);
    }
    if (String(rec.stage || '').toUpperCase() === 'LOST' && !String(rec.lostReason || '').trim()) {
      errors.push('Lost Reason is required when marking a CRM Lead as LOST.');
    }
  } else {
    const cost = Number(rec.serviceCost ?? 0);
    if (!Number.isFinite(cost) || cost < 0) errors.push('Service Cost cannot be negative.');
    const start = rec.warrantyStartDate && String(rec.warrantyStartDate).trim() ? parseAnyDate(rec.warrantyStartDate) : null;
    const end = rec.warrantyEndDate && String(rec.warrantyEndDate).trim() ? parseAnyDate(rec.warrantyEndDate) : null;
    if (rec.warrantyStartDate && String(rec.warrantyStartDate).trim() && !start) {
      errors.push(`Invalid Warranty Start Date "${rec.warrantyStartDate}".`);
    }
    if (rec.warrantyEndDate && String(rec.warrantyEndDate).trim() && !end) {
      errors.push(`Invalid Warranty / AMC End Date "${rec.warrantyEndDate}".`);
    }
    if (start && end && end.getTime() < start.getTime()) {
      errors.push('Warranty / AMC End Date cannot be before Start Date.');
    }
  }

  return { valid: errors.length === 0, errors, warnings: [] };
}

export function validateCrmServiceDelete(params: {
  rec: CrmServiceRecord;
  rbac?: SalesRbacCapabilities;
}): SalesValidationResult {
  const { rec, rbac } = params;
  const errors: string[] = [];
  const label = String(rec.recordType || '').toUpperCase() === 'WARRANTY_SERVICE' ? 'Warranty / AMC Record' : 'CRM Lead';
  if (rbac) {
    if (!rbac.canDeleteSales) {
      errors.push(`Access denied: Sales Delete permission required to delete ${label}.`);
    }
    if (isClosedCrmStatus(rec.status) && !rbac.canOverrideClosed) {
      errors.push(`${label} ${rec.docNo} is ${rec.status} and locked. Only Admin can delete closed records.`);
    }
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}
