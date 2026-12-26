import type {
  GateAndAuditRecord,
  ItemRecord,
  PurchaseDocRecord,
  StoreTxnRecord,
} from '../types/erp';
import type { PurchaseLineItem } from '../data/purchaseCatalog';
import { computeBatchStockForItem, parseStoreLineItems } from '../data/storeCatalog';

export const STORE_EPS = 0.001;

export function roundStoreQty(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.round(value * 1000) / 1000;
}

export function normStoreKey(value?: string | null): string {
  return String(value || '').trim().toLowerCase();
}

export function isStockVerificationPosted(txn: Pick<StoreTxnRecord, 'txnType' | 'status'>): boolean {
  if (txn.txnType !== 'STOCK_VERIFICATION') return true;
  const st = String(txn.status || '').trim().toUpperCase();
  return st === 'APPROVED' || st === 'VERIFIED' || st === 'COMPLETED';
}

export function parseStrictStoreDateMillis(raw?: string | null): number | null {
  const clean = String(raw || '').trim();
  if (!clean) return null;
  let y = 0;
  let m = 0;
  let d = 0;
  const dmy = clean.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
  const iso = clean.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/);
  if (dmy) {
    d = Number(dmy[1]);
    m = Number(dmy[2]);
    y = Number(dmy[3]);
  } else if (iso) {
    y = Number(iso[1]);
    m = Number(iso[2]);
    d = Number(iso[3]);
  } else {
    return null;
  }
  if (y < 1970 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return null;
  const dt = new Date(y, m - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== m - 1 || dt.getDate() !== d) return null;
  return dt.getTime();
}

export function isValidStorePhone(phone?: string | null, required = false): string | null {
  const raw = String(phone || '').trim();
  if (!raw) return required ? 'Phone number is required.' : null;
  const digits = raw.replace(/\D/g, '');
  if (digits.length < 7 || digits.length > 15) {
    return 'Phone number must contain 7 to 15 digits.';
  }
  return null;
}

export interface StoreRbacCapabilities {
  isAdmin: boolean;
  canWriteStore: boolean;
  canModifyStore: boolean;
  canDeleteStore: boolean;
  canManageOpeningStock: boolean;
  canApproveStockAdjustment: boolean;
  canOverrideCompletedInspection: boolean;
  canLoadStoreDefaults: boolean;
}

export function buildStoreRbacCapabilities(params: {
  isAdmin: boolean;
  canWrite: boolean;
  canModify: boolean;
  canDelete: boolean;
}): StoreRbacCapabilities {
  const { isAdmin, canWrite, canModify, canDelete } = params;
  return {
    isAdmin,
    canWriteStore: isAdmin || canWrite,
    canModifyStore: isAdmin || canModify,
    canDeleteStore: isAdmin || canDelete,
    canManageOpeningStock: isAdmin,
    canApproveStockAdjustment: isAdmin,
    canOverrideCompletedInspection: isAdmin,
    canLoadStoreDefaults: isAdmin,
  };
}

export function findDuplicateStoreDocNo(
  docNo: string,
  txnType: StoreTxnRecord['txnType'],
  existingTxns: StoreTxnRecord[],
  excludeId = ''
): StoreTxnRecord | null {
  const target = normStoreKey(docNo);
  if (!target) return null;
  return (
    existingTxns.find(
      (t) => t.id !== excludeId && t.txnType === txnType && normStoreKey(t.docNo) === target
    ) || null
  );
}

export function isPoEligibleForGrn(
  po: PurchaseDocRecord,
  poLines: Array<{ qty: number; receiveQty?: number; pendingQty?: number; shortClosed?: boolean }>
): boolean {
  if (po.docType !== 'PO') return false;
  if (String(po.status || '').trim().toUpperCase() !== 'APPROVED') return false;
  if (poLines.length > 0) {
    return poLines.some(
      (ln) => !ln.shortClosed && roundStoreQty((Number(ln.qty) || 0) - (Number(ln.receiveQty) || 0)) > STORE_EPS
    );
  }
  const pend =
    po.pendingQty > 0 || po.receiveQty > 0
      ? Math.max(0, (Number(po.orderQty) || 0) - (Number(po.receiveQty) || 0))
      : Math.max(0, Number(po.orderQty) || 0);
  return pend > STORE_EPS;
}

export function validateGrnAgainstPoStrict(params: {
  lines: Array<{ itemName: string; qty: number }>;
  po: PurchaseDocRecord | null | undefined;
  poLines: Array<{ itemName: string; qty: number; receiveQty?: number; pendingQty?: number; shortClosed?: boolean }>;
  existingGrns?: StoreTxnRecord[];
  excludeGrnId?: string;
  poNoInput?: string;
}): string | null {
  const { lines, po, poLines, existingGrns = [], excludeGrnId = '', poNoInput = '' } = params;
  const trimmedPoInput = poNoInput.trim();
  if (!po) {
    if (trimmedPoInput) {
      return `Purchase Order ${trimmedPoInput} not found. Select an Approved PO or leave PO No. blank for Direct GRN.`;
    }
    return null;
  }
  const statusUpper = String(po.status || '').trim().toUpperCase();
  if (statusUpper !== 'APPROVED') {
    return `PO ${po.docNo} is ${statusUpper || 'PENDING'}. Store GRN inward receipts allow Approved POs only.`;
  }
  if (lines.length === 0) {
    return 'Add at least one GRN line item.';
  }

  const prevCreditByItem = new Map<string, number>();
  let prevCreditTotal = 0;
  if (excludeGrnId) {
    const prevGrn = existingGrns.find((g) => g.id === excludeGrnId && g.txnType === 'GRN');
    if (prevGrn && normStoreKey(prevGrn.poNo) === normStoreKey(po.docNo)) {
      const prevLines = parseStoreLineItems(prevGrn);
      for (const pl of prevLines) {
        const k = normStoreKey(pl.itemName);
        const q = Math.max(0, Number(pl.qty) || 0);
        if (k && q > 0) {
          prevCreditByItem.set(k, roundStoreQty((prevCreditByItem.get(k) || 0) + q));
          prevCreditTotal = roundStoreQty(prevCreditTotal + q);
        }
      }
    }
  }

  const requestedByItem = new Map<string, { displayName: string; qty: number }>();
  let requestedTotal = 0;
  for (const ln of lines) {
    const displayName = String(ln.itemName || '').trim();
    const q = Number(ln.qty);
    if (!displayName) return 'GRN line item name is required.';
    if (!Number.isFinite(q) || q <= 0) {
      return `GRN qty for "${displayName}" must be greater than 0.`;
    }
    const k = normStoreKey(displayName);
    const prev = requestedByItem.get(k)?.qty || 0;
    requestedByItem.set(k, { displayName, qty: roundStoreQty(prev + q) });
    requestedTotal = roundStoreQty(requestedTotal + q);
  }

  if (poLines.length === 0) {
    const basePend =
      po.pendingQty > 0 || po.receiveQty > 0
        ? Math.max(0, (Number(po.orderQty) || 0) - (Number(po.receiveQty) || 0))
        : Math.max(0, Number(po.orderQty) || 0);
    const allowed = roundStoreQty(basePend + prevCreditTotal);
    if (requestedTotal > allowed + STORE_EPS) {
      return `GRN total (${requestedTotal}) exceeds PO ${po.docNo} pending qty (${allowed}).`;
    }
    return null;
  }

  for (const [itemKey, req] of requestedByItem.entries()) {
    const matchingPoLines = poLines.filter((pl) => normStoreKey(pl.itemName) === itemKey);
    if (matchingPoLines.length === 0) {
      return `Item "${req.displayName}" is not listed on PO ${po.docNo}.`;
    }
    const activePoLines = matchingPoLines.filter((pl) => !pl.shortClosed);
    if (activePoLines.length === 0) {
      return `Item "${req.displayName}" is short-closed on PO ${po.docNo} and cannot receive more material.`;
    }
    const baseLinePending = activePoLines.reduce((sum, pl) => {
      const linePend =
        pl.pendingQty !== undefined
          ? Math.max(0, Number(pl.pendingQty) || 0)
          : Math.max(0, roundStoreQty((Number(pl.qty) || 0) - (Number(pl.receiveQty) || 0)));
      return roundStoreQty(sum + linePend);
    }, 0);
    const allowed = roundStoreQty(baseLinePending + (prevCreditByItem.get(itemKey) || 0));
    if (req.qty > allowed + STORE_EPS) {
      return `GRN qty (${req.qty}) for "${req.displayName}" exceeds PO ${po.docNo} pending qty (${allowed}).`;
    }
  }

  return null;
}

export function evaluatePoStatusAfterGrn(params: {
  po: PurchaseDocRecord;
  updatedLines: PurchaseLineItem[];
  totalOrder: number;
  totalPending: number;
}): PurchaseDocRecord['status'] {
  const { po, updatedLines, totalOrder, totalPending } = params;
  const currentUpper = String(po.status || '').trim().toUpperCase();
  if (currentUpper === 'SHORT_CLOSE' || currentUpper === 'CLOSED') {
    return currentUpper as PurchaseDocRecord['status'];
  }
  if (updatedLines.length > 0) {
    const openLines = updatedLines.filter((ln) => !ln.shortClosed);
    if (openLines.length === 0) return 'SHORT_CLOSE';
    const allOpenFulfilled = openLines.every(
      (ln) => roundStoreQty(Math.max(0, (Number(ln.qty) || 0) - (Number(ln.receiveQty) || 0))) <= STORE_EPS
    );
    if (allOpenFulfilled) return 'COMPLETED';
    return 'APPROVED';
  }
  if (totalOrder > 0 && totalPending <= STORE_EPS) return 'COMPLETED';
  return 'APPROVED';
}

export function validateStoreGrnInput(params: {
  docNo: string;
  txnDate: string;
  challanInvNo: string;
  challanInvDate?: string;
  partyName?: string;
  lines: Array<{ itemName: string; qty: number; price?: number }>;
  po: PurchaseDocRecord | null | undefined;
  poLines: Array<{ itemName: string; qty: number; receiveQty?: number; pendingQty?: number; shortClosed?: boolean }>;
  existingTxns: StoreTxnRecord[];
  excludeGrnId?: string;
  poNoInput?: string;
  requireParty?: boolean;
}): string | null {
  const {
    docNo,
    txnDate,
    challanInvNo,
    challanInvDate,
    partyName = '',
    lines,
    po,
    poLines,
    existingTxns,
    excludeGrnId = '',
    poNoInput = '',
    requireParty = false,
  } = params;
  if (!docNo.trim()) return 'GRN No. is required.';
  if (findDuplicateStoreDocNo(docNo, 'GRN', existingTxns, excludeGrnId)) {
    return `GRN No. "${docNo.trim()}" already exists.`;
  }
  if (parseStrictStoreDateMillis(txnDate) === null) {
    return 'Valid GRN Date is required.';
  }
  if (!challanInvNo.trim()) {
    return 'Challan / Invoice No. is required.';
  }
  if (challanInvDate && challanInvDate.trim() && parseStrictStoreDateMillis(challanInvDate) === null) {
    return 'Challan / Invoice Date is invalid.';
  }
  if (requireParty && !partyName.trim()) {
    return 'Supplier / Party Name is required.';
  }
  if (lines.length === 0) {
    return 'Add at least one item line with GRN Qty > 0.';
  }
  for (const ln of lines) {
    if (!ln.itemName.trim()) return 'GRN line item name is required.';
    if (!Number.isFinite(ln.qty) || ln.qty <= 0) {
      return `GRN qty for "${ln.itemName}" must be greater than 0.`;
    }
    if (ln.price !== undefined && (!Number.isFinite(ln.price) || ln.price < 0)) {
      return `GRN rate for "${ln.itemName}" cannot be negative.`;
    }
  }
  return validateGrnAgainstPoStrict({
    lines,
    po,
    poLines,
    existingGrns: existingTxns,
    excludeGrnId,
    poNoInput,
  });
}

export function validateStoreLocationInput(params: {
  docNo: string;
  areaName: string;
  rack: string;
  existingTxns: StoreTxnRecord[];
  excludeId?: string;
}): string | null {
  const { docNo, areaName, rack, existingTxns, excludeId = '' } = params;
  if (!docNo.trim()) return 'Location Code (Doc No.) is required.';
  if (!areaName.trim()) return 'Store Area / Location Name is required.';
  if (!rack.trim()) return 'Rack / Bin Code is required.';
  if (findDuplicateStoreDocNo(docNo, 'STORE_LOCATION', existingTxns, excludeId)) {
    return `Location Code "${docNo.trim()}" already exists.`;
  }
  const areaKey = normStoreKey(areaName);
  const rackKey = normStoreKey(rack);
  const dupRack = existingTxns.find(
    (t) =>
      t.id !== excludeId &&
      t.txnType === 'STORE_LOCATION' &&
      normStoreKey(t.rack) === rackKey &&
      (normStoreKey(t.location) === areaKey || normStoreKey(t.itemName) === areaKey)
  );
  if (dupRack) {
    return `Rack "${rack.trim()}" already exists in "${areaName.trim()}".`;
  }
  return null;
}

export interface StoreStockCheckLine {
  itemName: string;
  qty: number;
  location?: string;
  rack?: string;
  heatBatchNo?: string;
}

export function validateStoreStockIssue(params: {
  txnType: 'RM_ISSUE' | 'TOOL_ISSUE' | 'MANUAL_REJECTION' | 'OUT_CHALLAN';
  entries: StoreStockCheckLine[];
  items: ItemRecord[];
  storeTxns: StoreTxnRecord[];
  excludeTxnId?: string;
}): string | null {
  const { txnType, entries, items, storeTxns, excludeTxnId = '' } = params;
  if (entries.length === 0) {
    return 'Add at least one item line with quantity greater than 0.';
  }

  const prevCreditByItem = new Map<string, number>();
  const prevCreditByBucket = new Map<string, number>();
  const prevCreditByBatch = new Map<string, number>();

  if (excludeTxnId) {
    const prevTxn = storeTxns.find((t) => t.id === excludeTxnId);
    if (
      prevTxn &&
      (prevTxn.txnType === 'RM_ISSUE' ||
        prevTxn.txnType === 'TOOL_ISSUE' ||
        prevTxn.txnType === 'OUT_CHALLAN' ||
        prevTxn.txnType === 'MANUAL_REJECTION')
    ) {
      const prevLines = parseStoreLineItems(prevTxn);
      let remainingRet =
        prevTxn.txnType === 'MANUAL_REJECTION' ? 0 : Math.max(0, Number(prevTxn.returnQty) || 0);
      for (const pl of prevLines) {
        const q = Math.max(0, Number(pl.qty) || 0);
        const retHere =
          prevTxn.txnType === 'MANUAL_REJECTION' ? 0 : Math.min(q, remainingRet);
        if (retHere > 0) remainingRet = Math.max(0, remainingRet - retHere);
        const netOut = Math.max(0, roundStoreQty(q - retHere));
        const itemK = normStoreKey(pl.itemName);
        if (!itemK || netOut <= 0) continue;
        prevCreditByItem.set(itemK, roundStoreQty((prevCreditByItem.get(itemK) || 0) + netOut));
        const rackKey = normStoreKey(pl.rack || prevTxn.rack || pl.location || prevTxn.location || 'rm a-1');
        const batchKey = normStoreKey(pl.heatBatchNo || prevTxn.heatBatchNo || 'general');
        const bucketK = `${itemK}::${rackKey}::${batchKey}`;
        prevCreditByBucket.set(bucketK, roundStoreQty((prevCreditByBucket.get(bucketK) || 0) + netOut));
        const itemBatchK = `${itemK}::${batchKey}`;
        prevCreditByBatch.set(itemBatchK, roundStoreQty((prevCreditByBatch.get(itemBatchK) || 0) + netOut));
      }
    }
  }

  const reqByItem = new Map<string, { displayName: string; qty: number }>();
  const reqByBucket = new Map<
    string,
    { displayName: string; rack: string; batch: string; qty: number; hasExplicitBatch: boolean }
  >();

  for (const entry of entries) {
    const displayName = String(entry.itemName || '').trim();
    if (!displayName) return 'Item Name is required.';
    const q = Number(entry.qty);
    if (!Number.isFinite(q) || q <= 0) {
      return `Quantity for "${displayName}" must be greater than 0.`;
    }
    const itemK = normStoreKey(displayName);
    reqByItem.set(itemK, {
      displayName,
      qty: roundStoreQty((reqByItem.get(itemK)?.qty || 0) + q),
    });

    const rawBatch = String(entry.heatBatchNo || '').trim();
    const rawRack = String(entry.rack || entry.location || '').trim();
    const normBatch = normStoreKey(rawBatch);
    const hasExplicitBatch =
      Boolean(normBatch) && normBatch !== 'general' && normBatch !== 'default';
    const effBatchKey = hasExplicitBatch ? normBatch : 'general';
    const effRackKey = normStoreKey(rawRack || 'rm a-1');
    const bucketKey = `${itemK}::${effRackKey}::${effBatchKey}`;
    const prev = reqByBucket.get(bucketKey);
    reqByBucket.set(bucketKey, {
      displayName,
      rack: rawRack || 'RM A-1',
      batch: rawBatch || 'GENERAL',
      qty: roundStoreQty((prev?.qty || 0) + q),
      hasExplicitBatch: Boolean(prev?.hasExplicitBatch || hasExplicitBatch),
    });
  }

  const actionVerb =
    txnType === 'MANUAL_REJECTION'
      ? 'reject'
      : txnType === 'OUT_CHALLAN'
        ? 'dispatch'
        : 'issue';

  for (const [itemK, req] of reqByItem.entries()) {
    const matchedItem = items.find((i) => normStoreKey(i.itemName) === itemK);
    const currentItemStock = Math.max(0, Number(matchedItem?.stockQty) || 0);
    const availableItemStock = roundStoreQty(currentItemStock + (prevCreditByItem.get(itemK) || 0));
    if (req.qty > availableItemStock + STORE_EPS) {
      return `Insufficient stock for "${req.displayName}": available balance is ${availableItemStock}, cannot ${actionVerb} ${req.qty}.`;
    }
  }

  for (const [, req] of reqByBucket.entries()) {
    const itemK = normStoreKey(req.displayName);
    const batches = computeBatchStockForItem(req.displayName, storeTxns, items);
    const namedBatches = batches.filter(
      (b) => {
        const bk = normStoreKey(b.heatBatchNo);
        return bk && bk !== 'general' && bk !== 'default';
      }
    );
    if (!req.hasExplicitBatch) continue;
    const rackK = normStoreKey(req.rack);
    const batchK = normStoreKey(req.batch);
    const exactMatch = batches.find(
      (b) =>
        normStoreKey(b.heatBatchNo) === batchK &&
        (!rackK || normStoreKey(b.rack || b.location) === rackK)
    );
    if (exactMatch) {
      const credit =
        prevCreditByBucket.get(`${itemK}::${normStoreKey(exactMatch.rack || exactMatch.location)}::${batchK}`) ||
        0;
      const availBucket = roundStoreQty(Math.max(0, exactMatch.stockQty) + credit);
      if (req.qty > availBucket + STORE_EPS) {
        return `Batch "${req.batch}" (${exactMatch.rack}) available qty is ${availBucket} for "${req.displayName}" — cannot ${actionVerb} ${req.qty}.`;
      }
    } else {
      const sameBatchRows = batches.filter((b) => normStoreKey(b.heatBatchNo) === batchK);
      if (sameBatchRows.length > 0) {
        const totalBatch = roundStoreQty(
          sameBatchRows.reduce((s, b) => s + Math.max(0, b.stockQty), 0) +
            (prevCreditByBatch.get(`${itemK}::${batchK}`) || 0)
        );
        if (req.qty > totalBatch + STORE_EPS) {
          return `Batch "${req.batch}" available qty is ${totalBatch} for "${req.displayName}" — cannot ${actionVerb} ${req.qty}.`;
        }
      } else if (namedBatches.length > 0) {
        const credit = prevCreditByBatch.get(`${itemK}::${batchK}`) || 0;
        if (req.qty > credit + STORE_EPS) {
          return `Batch "${req.batch}" has ${credit} available stock for "${req.displayName}" — select an available heat/batch.`;
        }
      }
    }
  }

  return null;
}

export function getPendingStoreReturnQty(txn: Pick<StoreTxnRecord, 'qty' | 'returnQty' | 'missedQty' | 'rejectedQty' | 'scrapQty'>): number {
  const closed =
    (Number(txn.returnQty) || 0) +
    (Number(txn.missedQty) || 0) +
    (Number(txn.rejectedQty) || 0) +
    (Number(txn.scrapQty) || 0);
  return roundStoreQty(Math.max(0, (Number(txn.qty) || 0) - closed));
}

export function validateStoreReturnInput(params: {
  returnedQty: number;
  previouslyReturned: number;
  originalQty: number;
  txnDate: string;
  returnedDate: string;
  missedQty?: number;
  brokenQty?: number;
  scrapQty?: number;
}): string | null {
  const {
    returnedQty,
    previouslyReturned,
    originalQty,
    txnDate,
    returnedDate,
    missedQty = 0,
    brokenQty = 0,
    scrapQty = 0,
  } = params;
  if (
    !Number.isFinite(returnedQty) || returnedQty < 0 ||
    !Number.isFinite(missedQty) || missedQty < 0 ||
    !Number.isFinite(brokenQty) || brokenQty < 0 ||
    !Number.isFinite(scrapQty) || scrapQty < 0
  ) {
    return 'Return, Missed, Broken, and Scrap quantities cannot be negative.';
  }
  const totalNow = roundStoreQty(returnedQty + missedQty + brokenQty + scrapQty);
  if (totalNow <= 0) {
    return 'Enter at least one quantity greater than 0.';
  }
  const maxAllowed = roundStoreQty(Math.max(0, originalQty - previouslyReturned));
  if (maxAllowed <= 0) {
    return 'This issue has no pending returnable quantity left.';
  }
  if (totalNow > maxAllowed + STORE_EPS) {
    return `Total accounted qty (${totalNow}) exceeds pending returnable balance (${maxAllowed}).`;
  }
  const retMs = parseStrictStoreDateMillis(returnedDate);
  if (retMs === null) return 'Valid Return Date is required.';
  const txnMs = parseStrictStoreDateMillis(txnDate);
  if (txnMs !== null && retMs < txnMs) {
    return 'Return Date cannot be earlier than Issue Date.';
  }
  return null;
}

export function validateStockVerificationInput(params: {
  docNo: string;
  txnDate: string;
  itemName: string;
  physicalQty: number;
  existingTxns: StoreTxnRecord[];
  excludeId?: string;
}): string | null {
  const { docNo, txnDate, itemName, physicalQty, existingTxns, excludeId = '' } = params;
  if (!docNo.trim()) return 'Verification Doc No. is required.';
  if (findDuplicateStoreDocNo(docNo, 'STOCK_VERIFICATION', existingTxns, excludeId)) {
    return `Verification Doc No. "${docNo.trim()}" already exists.`;
  }
  if (parseStrictStoreDateMillis(txnDate) === null) return 'Valid Verification Date is required.';
  if (!itemName.trim()) return 'Item Name is required.';
  if (!Number.isFinite(physicalQty) || physicalQty < 0) {
    return 'Physical Stock Qty cannot be negative.';
  }
  return null;
}

export function validateOpeningStockInput(params: {
  docNo: string;
  txnDate: string;
  itemName: string;
  qty: number;
  price: number;
  existingTxns: StoreTxnRecord[];
  excludeId?: string;
  isAdmin: boolean;
}): string | null {
  const { docNo, txnDate, itemName, qty, price, existingTxns, excludeId = '', isAdmin } = params;
  if (!isAdmin) return 'Only Admin can create or modify Opening Stock entries.';
  if (!docNo.trim()) return 'Opening Stock Doc No. is required.';
  if (findDuplicateStoreDocNo(docNo, 'OPENING_STOCK', existingTxns, excludeId)) {
    return `Opening Stock Doc No. "${docNo.trim()}" already exists.`;
  }
  if (parseStrictStoreDateMillis(txnDate) === null) return 'Valid Opening Stock Date is required.';
  if (!itemName.trim()) return 'Item Name is required.';
  if (!Number.isFinite(qty) || qty <= 0) return 'Opening Qty must be greater than 0.';
  if (!Number.isFinite(price) || price < 0) return 'Unit Rate cannot be negative.';
  return null;
}

export function validateStorePurchaseRequestInput(params: {
  docNo: string;
  docDate: string;
  deliveryDate?: string;
  lines: Array<{ itemName: string; qty: number }>;
  existingPurchaseDocs: PurchaseDocRecord[];
  excludeId?: string;
}): string | null {
  const { docNo, docDate, deliveryDate = '', lines, existingPurchaseDocs, excludeId = '' } = params;
  if (!docNo.trim()) return 'Requisition Doc No. is required.';
  const dup = existingPurchaseDocs.find(
    (d) => d.id !== excludeId && d.docType === 'INDENT' && normStoreKey(d.docNo) === normStoreKey(docNo)
  );
  if (dup) return `Purchase Requisition "${docNo.trim()}" already exists.`;
  const reqMs = parseStrictStoreDateMillis(docDate);
  if (reqMs === null) return 'Valid Request Date is required.';
  if (deliveryDate.trim()) {
    const delMs = parseStrictStoreDateMillis(deliveryDate);
    if (delMs === null) return 'Required By / Delivery Date is invalid.';
    if (delMs < reqMs) return 'Required By Date cannot be earlier than Request Date.';
  }
  if (lines.length === 0) return 'Add at least one requested item with quantity > 0.';
  for (const ln of lines) {
    if (!ln.itemName.trim()) return 'Requested item name is required.';
    if (!Number.isFinite(ln.qty) || ln.qty <= 0) {
      return `Requested qty for "${ln.itemName}" must be greater than 0.`;
    }
  }
  return null;
}

export function validateGateAuditScrapInput(params: {
  record: Partial<GateAndAuditRecord>;
  existingRecords: GateAndAuditRecord[];
}): string | null {
  const { record, existingRecords } = params;
  const rType = String(record.recordType || '').toUpperCase();
  const docNo = String(record.docNo || '').trim();
  const entryDate = String(record.entryDate || '').trim();
  if (!docNo) return 'Document No. is required.';
  const dup = existingRecords.find(
    (r) => r.id !== (record.id || '') && r.recordType === rType && normStoreKey(r.docNo) === normStoreKey(docNo)
  );
  if (dup) return `Document No. "${docNo}" already exists.`;
  const entryMs = parseStrictStoreDateMillis(entryDate);
  if (entryMs === null) return 'Valid Entry Date is required.';

  const qty = Number(record.qty ?? 0);
  const gross = Number(record.grossWeightKg ?? 0);
  const tare = Number(record.tareWeightKg ?? 0);
  const rate = Number(record.ratePerUnit ?? 0);

  if (!Number.isFinite(qty) || qty < 0) return 'Quantity cannot be negative.';
  if (!Number.isFinite(gross) || gross < 0) return 'Gross weight cannot be negative.';
  if (!Number.isFinite(tare) || tare < 0) return 'Tare weight cannot be negative.';
  if (!Number.isFinite(rate) || rate < 0) return 'Rate per unit cannot be negative.';
  if (gross > 0 && tare > gross + STORE_EPS) {
    return `Tare weight (${tare} kg) cannot exceed Gross weight (${gross} kg).`;
  }

  if (rType === 'STOCK_AUDIT') {
    if (!String(record.itemName || '').trim()) return 'Item Name is required for Physical Stock Audit.';
    const sysQty = Number(record.systemQty ?? 0);
    const physQty = Number(record.physicalQty ?? 0);
    if (!Number.isFinite(sysQty) || sysQty < 0) return 'System Qty cannot be negative.';
    if (!Number.isFinite(physQty) || physQty < 0) return 'Physical Qty cannot be negative.';
    if (record.id) {
      const existing = existingRecords.find((r) => r.id === record.id);
      if (existing && (existing.approvalStatus === 'APPROVED' || existing.approvalStatus === 'REJECTED')) {
        return `Audit ${existing.docNo} is already ${existing.approvalStatus} and cannot be edited.`;
      }
    }
    return null;
  }

  if (rType === 'SCRAP_REGISTER') {
    if (!String(record.itemName || '').trim()) return 'Scrap Item / Turnings description is required.';
    const netWt = roundStoreQty(Math.max(0, gross - tare));
    if (netWt <= 0 && qty <= 0) {
      return 'Enter Net Weight > 0 (Gross - Tare) or Scrap Qty > 0.';
    }
    const actRet = String(record.actualReturnDate || '').trim();
    if (actRet) {
      const actMs = parseStrictStoreDateMillis(actRet);
      if (actMs === null) return 'Actual Return Date is invalid.';
      if (actMs < entryMs) return 'Return Date cannot be earlier than Entry Date.';
    }
    return null;
  }

  // Gate Inward, Gate Outward, Visitor, RGP, NRGP
  if (!String(record.partyName || '').trim()) {
    return rType === 'VISITOR' ? 'Visitor / Company Name is required.' : 'Party / Vendor Name is required.';
  }
  const phoneErr = isValidStorePhone(record.driverPhone, false);
  if (phoneErr) return phoneErr;
  const expRet = String(record.expectedReturnDate || '').trim();
  if (expRet) {
    const expMs = parseStrictStoreDateMillis(expRet);
    if (expMs === null) return 'Expected Return Date is invalid.';
    if (expMs < entryMs) return 'Expected Return Date cannot be earlier than Entry Date.';
  }
  const actRet = String(record.actualReturnDate || '').trim();
  if (actRet) {
    const actMs = parseStrictStoreDateMillis(actRet);
    if (actMs === null) return 'Actual Return Date is invalid.';
    if (actMs < entryMs) return 'Actual Return Date cannot be earlier than Entry Date.';
  }
  return null;
}

export function validateIssueItemType(params: {
  txnType: string;
  item: ItemRecord | null | undefined;
  prcRequiredMaterialNames?: Set<string>;
}): string | null {
  const { txnType, item, prcRequiredMaterialNames } = params;
  if (!item) return null;
  const normalizedType = String(txnType || '').trim().toUpperCase();
  if (normalizedType !== 'RM_ISSUE' && normalizedType !== 'TOOL_ISSUE') return null;
  if (item.itemType === 'FINISH_GOODS') {
    return 'Cannot issue Finished Goods via RM/Tool Issue.';
  }
  if (normalizedType === 'TOOL_ISSUE') {
    if (item.itemType !== 'CONSUMABLE') {
      return `Tool Issue allows only Consumable items ("${item.itemName}" is ${item.itemType.replace(/_/g, ' ')}).`;
    }
    return null;
  }
  const itemKey = String(item.itemName || '').trim().toLowerCase();
  const inPrcBom = Boolean(prcRequiredMaterialNames && itemKey && prcRequiredMaterialNames.has(itemKey));
  if (
    item.itemType === 'RAW_MATERIAL' ||
    item.itemType === 'SEMI_FINISH' ||
    item.itemType === 'PACKING_MATERIAL' ||
    (item.itemType === 'CONSUMABLE' && inPrcBom)
  ) {
    return null;
  }
  if (item.itemType === 'CONSUMABLE') {
    return `Consumable "${item.itemName}" can be issued via RM Issue only when it is in the selected PRC's Required Materials (otherwise use Tool Issue).`;
  }
  return `RM/SF Issue allows Raw Material, Semi-Finish, Packing Material, or PRC BOM Consumable items ("${item.itemName}" is ${item.itemType.replace(/_/g, ' ')}).`;
}

