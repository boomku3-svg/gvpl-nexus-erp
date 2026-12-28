import type { ItemRecord, StoreTxnRecord } from '../types/erp';
import { nextFyScopedDocNo } from '../lib/financialYear';

export type StoreSection =
  | 'STORE_LOCATION'
  | 'STOCK_REGISTER'
  | 'GRN'
  | 'RM_ISSUE'
  | 'TOOL_ISSUE'
  | 'INSPECTION'
  | 'PURCHASE_REQUEST'
  | 'STOCK_VERIFICATION'
  | 'MANUAL_REJECTION'
  | 'OPENING_STOCK'
  | 'OUT_CHALLAN'
  | 'CLIENT_FORGING'
  | 'GATE_CONTROL'
  | 'PHYSICAL_AUDIT'
  | 'SCRAP_REGISTER'
  | 'WAREHOUSE_LEDGER';

export interface StoreSectionDef {
  id: StoreSection;
  label: string;
  shortLabel: string;
}

export const STORE_SECTIONS: StoreSectionDef[] = [
  { id: 'STORE_LOCATION', label: 'Store Location', shortLabel: 'Store Location' },
  { id: 'STOCK_REGISTER', label: 'Stock Register', shortLabel: 'Stock Register' },
  { id: 'WAREHOUSE_LEDGER', label: '7-Warehouse Ledger', shortLabel: '7-Warehouse' },
  { id: 'GRN', label: 'GRN', shortLabel: 'GRN' },
  { id: 'RM_ISSUE', label: 'RM/SF Issue', shortLabel: 'RM/SF Issue' },
  { id: 'TOOL_ISSUE', label: 'Tool Issue', shortLabel: 'Tool Issue' },
  { id: 'INSPECTION', label: 'Inspection', shortLabel: 'Inspection' },
  { id: 'PURCHASE_REQUEST', label: 'Purchase Request', shortLabel: 'Purchase Request' },
  { id: 'STOCK_VERIFICATION', label: 'Stock Verification', shortLabel: 'Stock Verification' },
  { id: 'MANUAL_REJECTION', label: 'Manual Rejection', shortLabel: 'Manual Rejection' },
  { id: 'OPENING_STOCK', label: 'Opening Stock', shortLabel: 'Opening Stock' },
  { id: 'OUT_CHALLAN', label: 'Out Challan', shortLabel: 'Out Challan' },
  { id: 'CLIENT_FORGING', label: 'Client Forging Ledger', shortLabel: 'Client Forging' },
  { id: 'GATE_CONTROL', label: 'Security Gate & RGP/NRGP', shortLabel: 'Gate & RGP' },
  { id: 'PHYSICAL_AUDIT', label: 'Physical Stock Audit', shortLabel: 'Stock Audit' },
  { id: 'SCRAP_REGISTER', label: 'Scrap & Turnings Register', shortLabel: 'Scrap Register' },
];

export const GRN_TYPES = ['Purchase', 'Jobwork', 'Client Forging', 'Return'] as const;

export const STORE_ITEM_TYPE_FILTERS = [
  { value: 'ALL', label: 'All Item Types' },
  { value: 'FINISH_GOODS', label: 'Finish Goods' },
  { value: 'RAW_MATERIAL', label: 'Raw Material' },
  { value: 'SEMI_FINISH', label: 'Semi Finish' },
  { value: 'CONSUMABLE', label: 'Consumable' },
  { value: 'PACKING_MATERIAL', label: 'Packing Material' },
  { value: 'PRODUCT_GROUP', label: 'Product Group' },
] as const;

export interface StoreLineItem {
  id: string;
  poNo?: string;
  itemName: string;
  itemCategory?: string;
  uom?: string;
  poQty?: number;
  receiveQty?: number;
  pendingQty?: number;
  qty: number;
  price: number;
  heatBatchNo: string;
  location: string;
  rack: string;
  returnable?: boolean;
  remark: string;
}

export interface BatchStockEntry {
  key: string;
  itemName: string;
  location: string;
  rack: string;
  heatBatchNo: string;
  stockQty: number;
}

export interface ItemHistoryRow {
  id: string;
  txnType: string;
  transTypeLabel: string;
  docNo: string;
  txnDate: string;
  sortKey: number;
  inward: number;
  outward: number;
  balance: number;
  location: string;
  heatBatchNo: string;
  remark: string;
}

export function parseStoreLineItems(txn: StoreTxnRecord): StoreLineItem[] {
  const cleanLineItemsText = (txn.lineItemsText || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith('@WH::'))
    .join('\n')
    .trim();
  if (cleanLineItemsText.startsWith('[')) {
    try {
      const parsed = JSON.parse(cleanLineItemsText);
      if (Array.isArray(parsed) && parsed.length > 0) {
        return parsed.map((raw, idx) => ({
          id: String(raw.id || `sln_${idx + 1}`),
          poNo: String(raw.poNo ?? txn.poNo ?? ''),
          itemName: String(raw.itemName ?? txn.itemName ?? ''),
          itemCategory: String(raw.itemCategory ?? txn.itemCategory ?? ''),
          uom: String(raw.uom ?? txn.uom ?? 'NOS'),
          poQty: Number(raw.poQty) || 0,
          receiveQty: Number(raw.receiveQty) || 0,
          pendingQty: Number(raw.pendingQty) || 0,
          qty: Number(raw.qty) || 0,
          price: Number(raw.price) || 0,
          heatBatchNo: String(raw.heatBatchNo ?? txn.heatBatchNo ?? ''),
          location: String(raw.location ?? txn.location ?? ''),
          rack: String(raw.rack ?? txn.rack ?? ''),
          returnable: Boolean(raw.returnable ?? txn.returnable ?? false),
          remark: String(raw.remark ?? ''),
        }));
      }
    } catch {
      // fall back to single-line representation
    }
  }
  return [
    {
      id: 'sln_1',
      poNo: txn.poNo || '',
      itemName: txn.itemName,
      itemCategory: txn.itemCategory || '',
      uom: txn.uom || 'NOS',
      qty: txn.qty || 0,
      price: txn.price || 0,
      heatBatchNo: txn.heatBatchNo || '',
      location: txn.location || '',
      rack: txn.rack || '',
      returnable: Boolean(txn.returnable),
      remark: txn.remark || '',
    },
  ];
}

export function serializeStoreLineItems(lines: StoreLineItem[]): string {
  return JSON.stringify(
    lines.map((l) => ({
      id: l.id,
      poNo: l.poNo || '',
      itemName: l.itemName,
      itemCategory: l.itemCategory || '',
      uom: l.uom || 'NOS',
      qty: Number(l.qty) || 0,
      price: Number(l.price) || 0,
      heatBatchNo: l.heatBatchNo || '',
      location: l.location || '',
      rack: l.rack || '',
      returnable: Boolean(l.returnable),
      remark: l.remark || '',
    }))
  );
}

function nextPrefixedSeq(docNos: string[], prefix: string, pad: number): string {
  const escaped = prefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const rePlain = new RegExp(`^${escaped}/(\\d+)$`, 'i');
  const reFy = new RegExp(`^${escaped}/[^/]+/(\\d+)$`, 'i');
  let maxNum = 0;
  docNos.forEach((raw) => {
    const clean = (raw || '').trim();
    const m = clean.match(rePlain) || clean.match(reFy);
    if (m) {
      const n = parseInt(m[1], 10);
      if (Number.isFinite(n) && n > maxNum) maxNum = n;
    }
  });
  return `${prefix}/${String(maxNum + 1).padStart(pad, '0')}`;
}

export function nextStoreDocNo(
  txns: StoreTxnRecord[],
  txnType: StoreTxnRecord['txnType'],
  fy: string
): string {
  const safeFy = (fy || '26-27').trim();
  const docNos = txns.filter((t) => t.txnType === txnType).map((t) => t.docNo);
  switch (txnType) {
    case 'GRN':
      return nextFyScopedDocNo('GI', safeFy, docNos);
    case 'RM_ISSUE':
      return nextPrefixedSeq(docNos, 'ISU', 5);
    case 'TOOL_ISSUE':
      return nextPrefixedSeq(docNos, 'TIS', 5);
    case 'OUT_CHALLAN':
      return nextFyScopedDocNo('OCH', safeFy, docNos);
    case 'MANUAL_REJECTION':
      return nextFyScopedDocNo('REJ', safeFy, docNos);
    case 'OPENING_STOCK':
      return nextFyScopedDocNo('OPN', safeFy, docNos);
    case 'STOCK_VERIFICATION':
      return nextFyScopedDocNo('VER', safeFy, docNos);
    case 'STOCK_ADJUSTMENT':
      return nextFyScopedDocNo('ADJ', safeFy, docNos);
    case 'INSPECTION':
      return nextPrefixedSeq(docNos, 'INS', 5);
    case 'STORE_LOCATION':
      return nextPrefixedSeq(docNos, 'LOC', 3);
  }
}

export function encodeStoreQrPayload(grn: {
  docNo: string;
  heatBatchNo: string;
  itemName: string;
  qty: number;
  rack?: string;
}): string {
  return [
    'GVPL',
    grn.docNo.trim(),
    grn.heatBatchNo.trim() || '-',
    grn.itemName.trim().slice(0, 80),
    String(grn.qty || 0),
    grn.rack?.trim() || '',
  ].join('|');
}

export interface ParsedQrPayload {
  docNo: string;
  heatBatchNo: string;
  itemName: string;
  qty: number;
  rack: string;
}

export function parseStoreQrPayload(raw: string): ParsedQrPayload | null {
  const clean = raw.trim();
  if (!clean) return null;
  if (clean.startsWith('{') && clean.endsWith('}')) {
    try {
      const obj = JSON.parse(clean) as Record<string, unknown>;
      return {
        docNo: String(obj.docNo || obj.prcNo || obj.challanNo || ''),
        heatBatchNo: String(obj.heatBatchNo || obj.heatNo || obj.batchNo || ''),
        itemName: String(obj.itemName || obj.productName || ''),
        qty: Number(obj.qty) || 0,
        rack: String(obj.rack || obj.location || ''),
      };
    } catch {
      // fall through
    }
  }
  const upper = clean.toUpperCase();
  if (upper.startsWith('GVPL|') || upper.startsWith('GVPL-GRN|')) {
    const parts = clean.split('|');
    const heatRaw = (parts[2] || '').trim();
    return {
      docNo: (parts[1] || '').trim(),
      heatBatchNo: heatRaw === '-' || heatRaw.toUpperCase() === 'NA' ? '' : heatRaw,
      itemName: (parts[3] || '').trim(),
      qty: Number(parts[4]) || 0,
      rack: (parts[5] || '').trim(),
    };
  }
  if (upper.startsWith('BIN:') || upper.startsWith('RACK:')) {
    const rackVal = clean.slice(clean.indexOf(':') + 1).trim();
    return {
      docNo: rackVal,
      heatBatchNo: '',
      itemName: '',
      qty: 0,
      rack: rackVal,
    };
  }
  return {
    docNo: clean,
    heatBatchNo: clean,
    itemName: clean,
    qty: 0,
    rack: '',
  };
}

export function parseAnyDateToMillis(dateStr: string): number {
  const clean = (dateStr || '').trim();
  if (!clean) return 0;
  // DD-MM-YYYY or DD/MM/YYYY
  const dmy = clean.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
  if (dmy) {
    return new Date(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1])).getTime();
  }
  // YYYY-MM-DD
  const iso = clean.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})/);
  if (iso) {
    return new Date(Number(iso[1]), Number(iso[2]) - 1, Number(iso[3])).getTime();
  }
  const parsed = Date.parse(clean);
  return Number.isNaN(parsed) ? 0 : parsed;
}

/**
 * Computes live rack & batch-level stock balances for a given Item Name across all store transactions.
 */
export function computeBatchStockForItem(
  itemName: string,
  storeTxns: StoreTxnRecord[],
  items: ItemRecord[]
): BatchStockEntry[] {
  const target = itemName.trim().toLowerCase();
  if (!target) return [];
  const map = new Map<string, BatchStockEntry>();

  const addDelta = (location: string, rack: string, heatBatchNo: string, delta: number) => {
    const loc = (rack || location || 'RM A-1').trim();
    const storeLoc = (location || 'Main Store').trim();
    const batch = (heatBatchNo || 'GENERAL').trim();
    const key = `${loc.toLowerCase()}__${batch.toLowerCase()}`;
    const existing = map.get(key) || {
      key,
      itemName,
      location: storeLoc,
      rack: loc,
      heatBatchNo: batch,
      stockQty: 0,
    };
    existing.stockQty = Number((existing.stockQty + delta).toFixed(3));
    map.set(key, existing);
  };

  storeTxns.forEach((t) => {
    if (t.txnType === 'STORE_LOCATION') return;
    const statusUpper = String(t.status || '').toUpperCase();
    if (t.txnType === 'GRN') {
      // Strict QC Quarantine: PENDING GRNs cannot be issued until Inward QC releases accepted qty
      if (statusUpper === 'PENDING' && (t.acceptedQty || 0) <= 0) return;
      const lines = parseStoreLineItems(t);
      const matchingLines = lines.filter((ln) => ln.itemName.trim().toLowerCase() === target);
      if (matchingLines.length === 0) return;
      lines.forEach((ln) => {
        if (ln.itemName.trim().toLowerCase() !== target) return;
        const okQty = (t.acceptedQty || 0) > 0 && lines.length <= 1 ? (t.acceptedQty ?? ln.qty) : ln.qty;
        addDelta(t.location || ln.location, t.rack || ln.rack, ln.heatBatchNo || t.heatBatchNo, okQty);
      });
      return;
    }
    if (t.txnType === 'OUT_CHALLAN') {
      if (statusUpper === 'PENDING' || statusUpper === 'PENDING_APPROVAL' || statusUpper === 'REJECTED' || statusUpper === 'CANCELLED' || statusUpper === 'REVERSED') return;
      const lines = parseStoreLineItems(t);
      let remainingReturn = Number(t.returnQty || 0);
      lines.forEach((ln) => {
        const retHere = Math.min(ln.qty, remainingReturn);
        remainingReturn = Math.max(0, remainingReturn - retHere);
        if (ln.itemName.trim().toLowerCase() !== target) return;
        const netOut = Math.max(0, ln.qty - retHere);
        addDelta(ln.location || t.location, ln.rack || t.rack, ln.heatBatchNo || t.heatBatchNo, -netOut);
      });
      return;
    }
    if (t.txnType === 'RM_ISSUE' || t.txnType === 'TOOL_ISSUE') {
      if (statusUpper === 'PENDING' || statusUpper === 'PENDING_APPROVAL' || statusUpper === 'REJECTED' || statusUpper === 'CANCELLED' || statusUpper === 'REVERSED') return;
      const lines = parseStoreLineItems(t);
      let remainingReturn = Number(t.returnQty || 0);
      lines.forEach((ln) => {
        const retHere = Math.min(ln.qty, remainingReturn);
        remainingReturn = Math.max(0, remainingReturn - retHere);
        if (ln.itemName.trim().toLowerCase() !== target) return;
        const netOut = Math.max(0, ln.qty - retHere);
        addDelta(ln.location || t.location, ln.rack || t.rack, ln.heatBatchNo || t.heatBatchNo, -netOut);
      });
      return;
    }
    if (t.itemName.trim().toLowerCase() !== target) return;
    if (t.txnType === 'OPENING_STOCK') {
      addDelta(t.location, t.rack, t.heatBatchNo, t.qty);
    } else if (t.txnType === 'MANUAL_REJECTION') {
      addDelta(t.location, t.rack, t.heatBatchNo, -(t.qty || 0));
    } else if (t.txnType === 'STOCK_VERIFICATION') {
      if (statusUpper === 'APPROVED' || statusUpper === 'VERIFIED' || statusUpper === 'COMPLETED') {
        addDelta(t.location, t.rack, t.heatBatchNo, (t.qty || 0) - (t.stockBefore || 0));
      }
    } else if (t.txnType === 'STOCK_ADJUSTMENT') {
      addDelta(t.location, t.rack, t.heatBatchNo, t.qty || 0);
    } else if (t.txnType === 'INSPECTION' && statusUpper === 'COMPLETED') {
      const hasLinkedGrnWithAccepted = storeTxns.some(
        (g) =>
          g.txnType === 'GRN' &&
          (g.docNo.trim().toLowerCase() === (t.challanInvNo || '').trim().toLowerCase() || g.id === t.id) &&
          (g.acceptedQty || 0) > 0
      );
      if (!hasLinkedGrnWithAccepted) {
        const nonOk = (t.rejectedQty || 0) + (t.missedQty || 0) + (t.scrapQty || 0);
        if (nonOk > 0) addDelta(t.location, t.rack, t.heatBatchNo, -nonOk);
      }
    }
  });

  const rows = Array.from(map.values()).filter((r) => Math.abs(r.stockQty) > 0.0001);
  if (rows.length === 0) {
    const matchedItem = items.find((i) => i.itemName.trim().toLowerCase() === target);
    if (matchedItem && matchedItem.stockQty > 0) {
      rows.push({
        key: 'default__general',
        itemName: matchedItem.itemName,
        location: 'Main Store',
        rack: 'RM A-1',
        heatBatchNo: 'GENERAL',
        stockQty: matchedItem.stockQty,
      });
    }
  }
  return rows.sort((a, b) => b.stockQty - a.stockQty);
}

/**
 * Computes Item History ledger (Op. Stock, Inward, Outward, Running Balance, Cl. Stock)
 * matching GVPL Stock Register -> Item History screen.
 */
export function computeItemHistoryLedger(
  itemName: string,
  fromDateIso: string,
  toDateIso: string,
  storeTxns: StoreTxnRecord[]
): { openingStock: number; closingStock: number; totalInward: number; totalOutward: number; rows: ItemHistoryRow[] } {
  const target = itemName.trim().toLowerCase();
  const fromMs = fromDateIso ? parseAnyDateToMillis(fromDateIso) : 0;
  const toMs = toDateIso ? parseAnyDateToMillis(toDateIso) + 86399999 : Number.MAX_SAFE_INTEGER;

  const rawEvents: Array<{
    id: string;
    txnType: string;
    transTypeLabel: string;
    docNo: string;
    txnDate: string;
    sortKey: number;
    inward: number;
    outward: number;
    location: string;
    heatBatchNo: string;
    remark: string;
  }> = [];

  storeTxns.forEach((t) => {
    if (t.txnType === 'STORE_LOCATION') return;
    const statusUpper = String(t.status || '').toUpperCase();
    const ms = parseAnyDateToMillis(t.txnDate);
    if (t.txnType === 'GRN') {
      if (statusUpper === 'PENDING' && (t.acceptedQty || 0) <= 0) return;
      const lines = parseStoreLineItems(t);
      lines.forEach((ln, idx) => {
        if (ln.itemName.trim().toLowerCase() !== target) return;
        const okQty = (t.acceptedQty || 0) > 0 && lines.length <= 1 ? (t.acceptedQty ?? ln.qty) : ln.qty;
        rawEvents.push({
          id: `${t.id}_${idx}`,
          txnType: t.txnType,
          transTypeLabel: `GRN (${t.grnType || 'Purchase'})`,
          docNo: t.docNo,
          txnDate: t.txnDate,
          sortKey: ms,
          inward: okQty,
          outward: 0,
          location: t.rack || ln.rack || t.location || ln.location || '-',
          heatBatchNo: ln.heatBatchNo || t.heatBatchNo || '-',
          remark: ln.remark || t.remark || t.partyName || '',
        });
      });
      return;
    }
    if (t.txnType === 'OUT_CHALLAN') {
      if (statusUpper === 'PENDING' || statusUpper === 'PENDING_APPROVAL' || statusUpper === 'REJECTED' || statusUpper === 'CANCELLED' || statusUpper === 'REVERSED') return;
      const lines = parseStoreLineItems(t);
      let remainingReturn = Number(t.returnQty || 0);
      lines.forEach((ln, idx) => {
        const retHere = Math.min(ln.qty, remainingReturn);
        remainingReturn = Math.max(0, remainingReturn - retHere);
        if (ln.itemName.trim().toLowerCase() !== target) return;
        rawEvents.push({
          id: `${t.id}_${idx}`,
          txnType: t.txnType,
          transTypeLabel: 'Out Challan',
          docNo: t.docNo,
          txnDate: t.txnDate,
          sortKey: ms,
          inward: retHere,
          outward: ln.qty,
          location: ln.rack || ln.location || t.rack || t.location || '-',
          heatBatchNo: ln.heatBatchNo || t.heatBatchNo || '-',
          remark: ln.remark || t.remark || t.partyName || '',
        });
      });
      return;
    }
    if (t.txnType === 'RM_ISSUE' || t.txnType === 'TOOL_ISSUE') {
      if (statusUpper === 'PENDING' || statusUpper === 'PENDING_APPROVAL' || statusUpper === 'REJECTED' || statusUpper === 'CANCELLED' || statusUpper === 'REVERSED') return;
      const lines = parseStoreLineItems(t);
      let remainingReturn = Number(t.returnQty || 0);
      lines.forEach((ln, idx) => {
        const retHere = Math.min(ln.qty, remainingReturn);
        remainingReturn = Math.max(0, remainingReturn - retHere);
        if (ln.itemName.trim().toLowerCase() !== target) return;
        rawEvents.push({
          id: `${t.id}_${idx}`,
          txnType: t.txnType,
          transTypeLabel: t.txnType === 'RM_ISSUE' ? 'RM/SF Issue' : 'Tool Issue',
          docNo: t.docNo,
          txnDate: t.txnDate,
          sortKey: ms,
          inward: retHere,
          outward: ln.qty,
          location: ln.rack || ln.location || t.rack || t.location || '-',
          heatBatchNo: ln.heatBatchNo || t.heatBatchNo || '-',
          remark: [t.prcNo, t.issuedTo, ln.remark || t.remark].filter(Boolean).join(' • '),
        });
      });
      return;
    }

    if (t.itemName.trim().toLowerCase() !== target) return;
    if (t.txnType === 'OPENING_STOCK') {
      rawEvents.push({
        id: t.id,
        txnType: t.txnType,
        transTypeLabel: 'Opening Stock',
        docNo: t.docNo,
        txnDate: t.txnDate,
        sortKey: ms,
        inward: t.qty || 0,
        outward: 0,
        location: t.rack || t.location || '-',
        heatBatchNo: t.heatBatchNo || '-',
        remark: t.remark || '',
      });
    } else if (t.txnType === 'MANUAL_REJECTION') {
      rawEvents.push({
        id: t.id,
        txnType: t.txnType,
        transTypeLabel: 'Manual Rejection',
        docNo: t.docNo,
        txnDate: t.txnDate,
        sortKey: ms,
        inward: 0,
        outward: t.qty || 0,
        location: t.rack || t.location || '-',
        heatBatchNo: t.heatBatchNo || '-',
        remark: t.remark || '',
      });
    } else if (t.txnType === 'STOCK_VERIFICATION') {
      if (statusUpper === 'APPROVED' || statusUpper === 'VERIFIED' || statusUpper === 'COMPLETED') {
        const diff = (t.qty || 0) - (t.stockBefore || 0);
        rawEvents.push({
          id: t.id,
          txnType: t.txnType,
          transTypeLabel: 'Stock Verification',
          docNo: t.docNo,
          txnDate: t.txnDate,
          sortKey: ms,
          inward: diff > 0 ? diff : 0,
          outward: diff < 0 ? Math.abs(diff) : 0,
          location: t.rack || t.location || '-',
          heatBatchNo: t.heatBatchNo || '-',
          remark: t.remark || `Verified ${t.stockBefore} -> ${t.qty}`,
        });
      }
    } else if (t.txnType === 'STOCK_ADJUSTMENT') {
      const diff = Number(t.qty) || 0;
      rawEvents.push({
        id: t.id,
        txnType: t.txnType,
        transTypeLabel: 'Stock Audit Adjustment',
        docNo: t.docNo,
        txnDate: t.txnDate,
        sortKey: ms,
        inward: diff > 0 ? diff : 0,
        outward: diff < 0 ? Math.abs(diff) : 0,
        location: t.rack || t.location || '-',
        heatBatchNo: t.heatBatchNo || '-',
        remark: t.remark || `Audit adjustment ${diff >= 0 ? '+' : ''}${diff}`,
      });
    } else if (t.txnType === 'INSPECTION' && statusUpper === 'COMPLETED') {
      const hasLinkedGrnWithAccepted = storeTxns.some(
        (g) =>
          g.txnType === 'GRN' &&
          (g.docNo.trim().toLowerCase() === (t.challanInvNo || '').trim().toLowerCase() || g.id === t.id) &&
          (g.acceptedQty || 0) > 0
      );
      const nonOk = (t.rejectedQty || 0) + (t.missedQty || 0) + (t.scrapQty || 0);
      if (!hasLinkedGrnWithAccepted && nonOk > 0) {
        rawEvents.push({
          id: t.id,
          txnType: t.txnType,
          transTypeLabel: 'Store Inspection (Rej/Miss/Scrap)',
          docNo: t.docNo,
          txnDate: t.txnDate,
          sortKey: ms,
          inward: 0,
          outward: nonOk,
          location: t.rack || t.location || '-',
          heatBatchNo: t.heatBatchNo || '-',
          remark: t.remark || '',
        });
      }
    }
  });

  rawEvents.sort((a, b) => a.sortKey - b.sortKey);

  let openingStock = 0;
  const inRange: typeof rawEvents = [];
  rawEvents.forEach((ev) => {
    if (ev.sortKey > 0 && ev.sortKey < fromMs) {
      openingStock += ev.inward - ev.outward;
    } else if (ev.sortKey === 0 || (ev.sortKey >= fromMs && ev.sortKey <= toMs)) {
      inRange.push(ev);
    }
  });

  let running = openingStock;
  let totalInward = 0;
  let totalOutward = 0;
  const rows: ItemHistoryRow[] = inRange.map((ev) => {
    running = Number((running + ev.inward - ev.outward).toFixed(3));
    totalInward = Number((totalInward + ev.inward).toFixed(3));
    totalOutward = Number((totalOutward + ev.outward).toFixed(3));
    return {
      ...ev,
      balance: running,
    };
  });

  return {
    openingStock: Number(openingStock.toFixed(3)),
    closingStock: Number(running.toFixed(3)),
    totalInward,
    totalOutward,
    rows,
  };
}

/**
 * Authentic GVPL Store Defaults from user's screenshots & GRN-8.pdf:
 * Store Locations, Opening Stock, and Sample GRNs (GI/26-27/1..8).
 */
export function authenticGvplStoreDefaults(): Array<Omit<StoreTxnRecord, 'id' | 'memberUids' | 'createdBy'>> {
  return [
    // Store Locations
    {
      txnType: 'STORE_LOCATION',
      docNo: 'LOC/001',
      txnDate: '01-04-2026',
      grnType: '',
      partyName: '',
      poNo: '',
      prcNo: '',
      challanInvNo: '',
      challanInvDate: '',
      itemName: 'Main Store',
      itemCategory: 'General Store',
      uom: '',
      location: 'General Store',
      rack: 'MS-A1',
      heatBatchNo: '',
      qty: 0,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 0,
      stockBefore: 0,
      price: 0,
      returnable: false,
      finalStore: true,
      issuedTo: '',
      lineItemsText: '',
      status: 'ACTIVE',
      remark: 'General consumables, tools, and finished goods store',
    },
    {
      txnType: 'STORE_LOCATION',
      docNo: 'LOC/002',
      txnDate: '01-04-2026',
      grnType: '',
      partyName: '',
      poNo: '',
      prcNo: '',
      challanInvNo: '',
      challanInvDate: '',
      itemName: 'Raw Material',
      itemCategory: 'Raw Material Area',
      uom: '',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: '',
      qty: 0,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 0,
      stockBefore: 0,
      price: 0,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'ACTIVE',
      remark: 'Heat-traceable forged bars, castings, and plugs rack',
    },
    // Opening Stock (matching Screenshot 276)
    {
      txnType: 'OPENING_STOCK',
      docNo: 'OPN/26-27/1',
      txnDate: '26-07-2026',
      grnType: '',
      partyName: '',
      poNo: '',
      prcNo: '',
      challanInvNo: '',
      challanInvDate: '',
      itemName: '15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'OP-EN1A-01',
      qty: 1000,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 0,
      stockBefore: 0,
      price: 42,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'Opening physical balance',
    },
    {
      txnType: 'OPENING_STOCK',
      docNo: 'OPN/26-27/2',
      txnDate: '11-12-2026',
      grnType: '',
      partyName: '',
      poNo: '',
      prcNo: '',
      challanInvNo: '',
      challanInvDate: '',
      itemName: '25MM GLOBE PLUG 800# CA-15',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'OP-CA15-01',
      qty: 500,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 0,
      stockBefore: 0,
      price: 20,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'Opening casting plug stock',
    },
    // Authentic Sample GRNs (matching Goods Receipt Note screenshots & GRN-8.pdf)
    {
      txnType: 'GRN',
      docNo: 'GI/26-27/1',
      txnDate: '24-07-2026',
      grnType: 'Purchase',
      partyName: 'JAIN STEEL INDUSTRIES',
      poNo: 'PO/26-27/1',
      prcNo: '',
      challanInvNo: 'JSI/1042',
      challanInvDate: '24-07-2026',
      itemName: '15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)',
      itemCategory: 'RAW_MATERIAL',
      uom: 'KGS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'C7001',
      qty: 250,
      returnQty: 0,
      acceptedQty: 250,
      rejectedQty: 0,
      stockBefore: 0,
      price: 112,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'MTC received',
    },
    {
      txnType: 'GRN',
      docNo: 'GI/26-27/5',
      txnDate: '09-12-2026',
      grnType: 'Purchase',
      partyName: 'STELLOY TECHNOCAST PVT. LTD.',
      poNo: 'PO/26-27/3',
      prcNo: '',
      challanInvNo: 'STPL/889',
      challanInvDate: '09-12-2026',
      itemName: '25MM GLOBE BODY 800# CF8M',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'CF8M-09',
      qty: 120,
      returnQty: 0,
      acceptedQty: 120,
      rejectedQty: 0,
      stockBefore: 0,
      price: 410,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'Casting visual ok',
    },
    {
      txnType: 'GRN',
      docNo: 'GI/26-27/7',
      txnDate: '11-12-2026',
      grnType: 'Purchase',
      partyName: 'ANANDMAYEE FORGINGS PVT. LTD.',
      poNo: 'PO/26-27/4',
      prcNo: '',
      challanInvNo: 'AFPL/441',
      challanInvDate: '11-12-2026',
      itemName: '15MM RB GATE VALVE BODY 800# A-105',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'A105-71',
      qty: 200,
      returnQty: 0,
      acceptedQty: 200,
      rejectedQty: 0,
      stockBefore: 0,
      price: 265,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'Forged heat batch verified',
    },
    {
      txnType: 'GRN',
      docNo: 'GI/26-27/8',
      txnDate: '11-12-2026',
      grnType: 'Purchase',
      partyName: 'NEON TECHNOCAST PVT.LTD.',
      poNo: 'PO/26-27/7',
      prcNo: '',
      challanInvNo: '313',
      challanInvDate: '11-12-2026',
      itemName: '25MM GLOBE PLUG 800# CF8M',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'CL002',
      qty: 500,
      returnQty: 0,
      acceptedQty: 500,
      rejectedQty: 0,
      stockBefore: 0,
      price: 25,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'COMPLETED',
      remark: 'QC Ok',
    },
    // Sample Manual Rejection (matching Screenshot 274)
    {
      txnType: 'MANUAL_REJECTION',
      docNo: 'REJ/26-27/1',
      txnDate: '04-08-2026',
      grnType: '',
      partyName: '',
      poNo: '',
      prcNo: '',
      challanInvNo: '',
      challanInvDate: '',
      itemName: '15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'OP-EN1A-01',
      qty: 100,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 100,
      stockBefore: 0,
      price: 42,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'REJECTED',
      remark: 'Thread pitch oversize during random check',
    },
    // Sample Pending Store Inspection (matching Screenshot 266)
    {
      txnType: 'INSPECTION',
      docNo: 'ISU/00072',
      txnDate: '11-12-2026',
      grnType: '',
      partyName: 'NEON TECHNOCAST PVT.LTD.',
      poNo: 'PO/26-27/7',
      prcNo: '',
      challanInvNo: '313',
      challanInvDate: '11-12-2026',
      itemName: '25MM GLOBE PLUG 800# CF8M',
      itemCategory: 'RAW_MATERIAL',
      uom: 'NOS',
      location: 'Raw Material Area',
      rack: 'RM A-1',
      heatBatchNo: 'CE002',
      qty: 1560,
      returnQty: 0,
      acceptedQty: 0,
      rejectedQty: 0,
      stockBefore: 0,
      price: 25,
      returnable: false,
      finalStore: false,
      issuedTo: '',
      lineItemsText: '',
      status: 'PENDING',
      remark: 'Awaiting incoming dimensional & PMI check',
    },
  ];
}
