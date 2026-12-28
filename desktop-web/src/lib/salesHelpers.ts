import type { DispatchRecord, ItemRecord, PrcRecord, SalesDocRecord } from '../types/erp';

export interface SalesLineItem {
  itemId: string;
  itemCode: string;
  itemName: string;
  partDrgNo: string;
  materialGrade: string;
  hsnCode: string;
  uom: string;
  fgWeightKg: number;
  annualVol: number;
  moqQty: number;
  qty: number;
  price: number;
  toolCost: number;
  discPercent: number;
  gstPercent: number;
  revisionNo: string;
  drawingReceipt: 'YES' | 'NO';
  deliveryDate: string;
  remark: string;
  feasibilityStatus?: 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE';
  estLeadTimeDays?: number;
  feasibilityNote?: string;
  serialMode?: 'AUTO' | 'CUSTOM' | 'NONE';
  customSerials?: string;
}

export interface PackingBatchRow {
  batchNo: string;
  currentStock: number;
  packingQty: number;
}

export interface ChallanBatchRow {
  location: string;
  batchNo: string;
  stock: number;
  boxQty: number;
}

export interface SalesTaxSummary {
  subTotal: number;
  freightAmount: number;
  packingAmount: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  roundOffAmount: number;
  netAmount: number;
}

export interface OrderMonitorLine {
  order: SalesDocRecord;
  lineIndex: number;
  line: SalesLineItem;
  stockQty: number;
  orderQty: number;
  wipQty: number;
  dispatchQty: number;
  pendingQty: number;
  dueDays: number | null;
  effectiveDeliveryDate: string;
}

export const GST_RATE_OPTIONS = [0, 0.1, 0.25, 1, 1.5, 3, 5, 12, 18, 28];

export const DEFAULT_GVPL_QUOTATION_TERMS = [
  '1. Packing & Forwarding @ 2% Extra',
  '2. GST @ 18% Extra',
  '3. Delivery: Ex-Works, Rajkot. Taxes, freight, insurance, and transportation charges will be extra.',
  '4. Rate revision will be given in case rate increase or decrease in Steel / Raw Material > 5%.',
  '5. Test certificate will be provided with invoice as per EN 10204 3.1.',
  '6. Inspection: At our works before dispatch.',
  '7. Third Party Inspection (TPI): Extra at actual if applicable.',
  '8. Payment Terms: As Mutual / 30 Days from Invoice Date.',
  '9. Quotation Validity: 15 Days.',
  '10. Delivery Lead Time: 4 to 6 Weeks from receipt of Purchase Order & Approved Drawing.',
  '11. Force Majeure: Delivery schedule may be affected by unforeseen circumstances beyond our control.',
  '12. Once order is confirmed, cancellation will not be accepted without recovery of incurred material/machining cost.',
  '13. Disputes if any are subject to Rajkot Jurisdiction only.',
  '14. Standard valve test compliance: API 598 / BS EN 12266-1 Hydrostatic & Pneumatic Testing.',
].join('\n');

export function todayIsoDate(): string {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function effectiveDispatchType(d: Partial<DispatchRecord> | null | undefined): 'PACKING' | 'DELIVERY_CHALLAN' {
  if (!d) return 'DELIVERY_CHALLAN';
  const raw = String(d.recordType ?? '').toUpperCase();
  if (raw === 'PACKING' || raw === 'DELIVERY_CHALLAN') return raw;
  if (String(d.dispatchNo ?? '').toUpperCase().startsWith('PP/') || String(d.status ?? '').toUpperCase() === 'PACKED') {
    return 'PACKING';
  }
  return 'DELIVERY_CHALLAN';
}

export function lineTaxableAmount(line: SalesLineItem): number {
  const gross = (Number(line.qty) || 0) * (Number(line.price) || 0);
  const discPct = Math.min(100, Math.max(0, Number(line.discPercent) || 0));
  return Math.max(0, gross - (gross * discPct) / 100);
}

export function parseSalesLines(json?: unknown): SalesLineItem[] {
  let parsed: unknown = null;
  if (Array.isArray(json)) {
    parsed = json;
  } else if (typeof json === 'string') {
    const trimmed = json.trim();
    if (!trimmed) return [];
    try {
      parsed = JSON.parse(trimmed);
    } catch {
      return [];
    }
  } else {
    return [];
  }
  if (!Array.isArray(parsed)) return [];
  return parsed
    .filter((x): x is Record<string, unknown> => Boolean(x) && typeof x === 'object' && typeof x.itemName === 'string' && x.itemName.trim().length > 0)
    .map((x) => ({
      itemId: String(x.itemId ?? ''),
      itemCode: String(x.itemCode ?? ''),
      itemName: String(x.itemName ?? '').trim(),
      partDrgNo: String(x.partDrgNo ?? ''),
      materialGrade: String(x.materialGrade ?? ''),
      hsnCode: String(x.hsnCode || '84818030') || '84818030',
      uom: String(x.uom || 'NOS') || 'NOS',
      fgWeightKg: Number(x.fgWeightKg) || 0,
      annualVol: Number(x.annualVol) || 0,
      moqQty: Number.isFinite(Number(x.moqQty)) ? Number(x.moqQty) : 1,
      qty: x.qty !== undefined && x.qty !== '' ? (Number.isFinite(Number(x.qty)) ? Number(x.qty) : 0) : (Number.isFinite(Number(x.moqQty)) ? Number(x.moqQty) : 1),
      price: Number.isFinite(Number(x.price)) ? Number(x.price) : 0,
      toolCost: Number.isFinite(Number(x.toolCost)) ? Number(x.toolCost) : 0,
      discPercent: Number.isFinite(Number(x.discPercent)) ? Number(x.discPercent) : 0,
      gstPercent: x.gstPercent === undefined ? 18 : (Number.isFinite(Number(x.gstPercent)) ? Number(x.gstPercent) : 0),
      revisionNo: String(x.revisionNo ?? ''),
      drawingReceipt: String(x.drawingReceipt || 'NO').toUpperCase() === 'YES' ? 'YES' : 'NO',
      deliveryDate: String(x.deliveryDate ?? ''),
      remark: String(x.remark ?? ''),
      feasibilityStatus: (() => {
        const fs = String(x.feasibilityStatus || 'PENDING').trim().toUpperCase();
        return (fs === 'FEASIBLE' || fs === 'NOT_FEASIBLE' ? fs : 'PENDING') as 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE';
      })(),
      estLeadTimeDays: Number.isFinite(Number(x.estLeadTimeDays)) && Number(x.estLeadTimeDays) >= 0 ? Number(x.estLeadTimeDays) : 0,
      feasibilityNote: String(x.feasibilityNote ?? ''),
      serialMode: (() => {
        const sm = String(x.serialMode || 'NONE').trim().toUpperCase();
        return (sm === 'AUTO' || sm === 'CUSTOM' || sm === 'NONE' ? sm : 'NONE') as 'AUTO' | 'CUSTOM' | 'NONE';
      })(),
      customSerials: String(x.customSerials ?? ''),
    }));
}

export function serializeSalesLines(lines: SalesLineItem[]): string {
  return JSON.stringify(
    lines
      .filter((l) => l.itemName.trim())
      .map((l) => ({
        ...l,
        itemName: l.itemName.trim(),
        hsnCode: l.hsnCode.trim() || '84818030',
        uom: l.uom.trim() || 'NOS',
      }))
  );
}

export function parsePackingBatches(json?: string): PackingBatchRow[] {
  if (!json || !json.trim()) return [];
  try {
    const parsed = JSON.parse(json);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((x) => x && typeof x.batchNo === 'string' && x.batchNo.trim())
      .map((x) => ({
        batchNo: String(x.batchNo).trim(),
        currentStock: Number(x.currentStock) || 0,
        packingQty: Number(x.packingQty) || 0,
      }));
  } catch {
    return [];
  }
}

export function serializePackingBatches(rows: PackingBatchRow[]): string {
  return JSON.stringify(rows.filter((r) => r.batchNo.trim()));
}

export function parseChallanBatches(json?: string): ChallanBatchRow[] {
  if (!json || !json.trim()) return [];
  try {
    const parsed = JSON.parse(json);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((x) => x && typeof x.batchNo === 'string' && x.batchNo.trim())
      .map((x) => ({
        location: String(x.location || 'FG Store').trim() || 'FG Store',
        batchNo: String(x.batchNo).trim(),
        stock: Number(x.stock) || 0,
        boxQty: Number(x.boxQty) || 0,
      }));
  } catch {
    return [];
  }
}

export function serializeChallanBatches(rows: ChallanBatchRow[]): string {
  return JSON.stringify(rows.filter((r) => r.batchNo.trim()));
}

const r2 = (n: number) => Math.round(n * 100) / 100;

export function calculateSalesTaxSummary(
  lines: SalesLineItem[],
  freightAmount: number,
  packingAmount: number,
  gstType: 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST'
): SalesTaxSummary {
  const subTotal = lines.reduce((sum, l) => sum + lineTaxableAmount(l), 0);
  const freight = Math.max(0, Number(freightAmount) || 0);
  const packing = Math.max(0, Number(packingAmount) || 0);
  let totalTax = 0;
  if (gstType !== 'WITHOUT_GST') {
    lines.forEach((l) => {
      totalTax += lineTaxableAmount(l) * (Math.max(0, Number(l.gstPercent) || 0) / 100);
    });
    const extra = freight + packing;
    if (extra > 0) {
      const maxGst = lines.reduce((m, l) => Math.max(m, Number(l.gstPercent) || 0), 0) || 18;
      totalTax += extra * (maxGst / 100);
    }
  }
  const cgst = gstType === 'LOCAL' ? r2(totalTax / 2) : 0;
  const sgst = gstType === 'LOCAL' ? r2(totalTax / 2) : 0;
  const igst = gstType === 'INTERSTATE' ? r2(totalTax) : 0;
  const rawNet = subTotal + freight + packing + cgst + sgst + igst;
  const roundedNet = Math.round(rawNet);
  const roundOff = r2(roundedNet - rawNet);
  return {
    subTotal: r2(subTotal),
    freightAmount: r2(freight),
    packingAmount: r2(packing),
    cgstAmount: cgst,
    sgstAmount: sgst,
    igstAmount: igst,
    roundOffAmount: roundOff,
    netAmount: r2(roundedNet),
  };
}

export function computeSalesDocTotals(doc: Partial<SalesDocRecord> | null | undefined): SalesTaxSummary {
  if (!doc) {
    return calculateSalesTaxSummary([], 0, 0, 'LOCAL');
  }
  const lines = parseSalesLines(doc.itemsJson);
  const rawGst = String(doc.gstType || 'LOCAL').trim().toUpperCase();
  const gstType: 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST' =
    rawGst === 'INTERSTATE'
      ? 'INTERSTATE'
      : rawGst === 'WITHOUT_GST'
        ? 'WITHOUT_GST'
        : 'LOCAL';
  if (lines.length === 0) {
    const net = r2(Math.max(0, Number(doc.netAmount) || 0));
    return {
      subTotal: r2(Math.max(0, Number(doc.subTotal) || net)),
      freightAmount: r2(Math.max(0, Number(doc.freightAmount) || 0)),
      packingAmount: r2(Math.max(0, Number(doc.packingAmount) || 0)),
      cgstAmount: r2(Math.max(0, Number(doc.cgstAmount) || 0)),
      sgstAmount: r2(Math.max(0, Number(doc.sgstAmount) || 0)),
      igstAmount: r2(Math.max(0, Number(doc.igstAmount) || 0)),
      roundOffAmount: r2(Number(doc.roundOffAmount) || 0),
      netAmount: net,
    };
  }
  return calculateSalesTaxSummary(
    lines,
    Number(doc.freightAmount) || 0,
    Number(doc.packingAmount) || 0,
    gstType
  );
}

export function nextSalesDocNo(prefix: string, fyShort: string, docs: SalesDocRecord[]): string {
  const base = `${prefix}/${fyShort}/`;
  let maxSeq = 0;
  (Array.isArray(docs) ? docs : []).forEach((d) => {
    const no = String(d?.docNo ?? '').trim();
    if (no.toUpperCase().startsWith(base.toUpperCase())) {
      const seq = Number(no.split('/').pop());
      if (Number.isFinite(seq) && seq > maxSeq) maxSeq = seq;
    }
  });
  return `${base}${maxSeq + 1}`;
}

export function nextDispatchDocNo(prefix: string, fyShort: string, dispatches: DispatchRecord[]): string {
  const base = `${prefix}/${fyShort}/`;
  let maxSeq = 0;
  (Array.isArray(dispatches) ? dispatches : []).forEach((d) => {
    const no = String(d?.dispatchNo ?? '').trim();
    if (no.toUpperCase().startsWith(base.toUpperCase())) {
      const seq = Number(no.split('/').pop());
      if (Number.isFinite(seq) && seq > maxSeq) maxSeq = seq;
    }
  });
  return `${base}${maxSeq + 1}`;
}

export function nextRevisionNo(current: string): string {
  const n = Number.parseInt(String(current || '0'), 10);
  const next = Number.isFinite(n) ? n + 1 : 1;
  return String(next).padStart(2, '0');
}

export function parseAnyDate(raw?: string): Date | null {
  const s = (raw || '').trim();
  if (!s) return null;
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) {
    const [y, m, d] = s.split('-').map(Number);
    const dt = new Date(y, m - 1, d);
    return dt.getFullYear() === y && dt.getMonth() === m - 1 && dt.getDate() === d ? dt : null;
  }
  const m = s.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (m) {
    const d = Number(m[1]);
    const mo = Number(m[2]);
    const y = Number(m[3]);
    const dt = new Date(y, mo - 1, d);
    return dt.getFullYear() === y && dt.getMonth() === mo - 1 && dt.getDate() === d ? dt : null;
  }
  const dt = new Date(s);
  return Number.isNaN(dt.getTime()) ? null : dt;
}

export function computeDueDays(deliveryDate?: string): number | null {
  const target = parseAnyDate(deliveryDate);
  if (!target) return null;
  const now = new Date();
  const utcTarget = Date.UTC(target.getFullYear(), target.getMonth(), target.getDate());
  const utcToday = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.round((utcTarget - utcToday) / 86_400_000);
}

export function buildOrderMonitorLines(
  salesOrders: SalesDocRecord[],
  items: ItemRecord[],
  prcs: PrcRecord[],
  dispatches: DispatchRecord[]
): OrderMonitorLine[] {
  const challans = dispatches.filter(
    (d) => effectiveDispatchType(d) === 'DELIVERY_CHALLAN' && String(d.status || '').toUpperCase() !== 'CANCELLED'
  );
  const out: OrderMonitorLine[] = [];
  salesOrders.forEach((order) => {
    const lines = parseSalesLines(order.itemsJson);
    if (lines.length === 0) {
      out.push({
        order,
        lineIndex: 0,
        line: {
          itemId: '',
          itemCode: '',
          itemName: '(No items)',
          partDrgNo: '',
          materialGrade: '',
          hsnCode: '84818030',
          uom: 'NOS',
          fgWeightKg: 0,
          annualVol: 0,
          moqQty: 0,
          qty: 0,
          price: 0,
          toolCost: 0,
          discPercent: 0,
          gstPercent: 18,
          revisionNo: '',
          drawingReceipt: 'NO',
          deliveryDate: order.deliveryDate || '',
          remark: '',
        },
        stockQty: 0,
        orderQty: 0,
        wipQty: 0,
        dispatchQty: 0,
        pendingQty: 0,
        dueDays: computeDueDays(order.deliveryDate),
        effectiveDeliveryDate: order.deliveryDate || '',
      });
      return;
    }
    lines.forEach((line, idx) => {
      const lineItemLow = String(line.itemName ?? '').trim().toLowerCase();
      const orderNoLow = String(order.docNo ?? '').trim().toLowerCase();
      const matchedItem = (Array.isArray(items) ? items : []).find(
        (it) =>
          (line.itemId && it.id === line.itemId) ||
          String(it.itemName ?? '').trim().toLowerCase() === lineItemLow
      );
      const stockQty = Number(matchedItem?.stockQty ?? 0) || 0;
      const wipQty = (Array.isArray(prcs) ? prcs : [])
        .filter((p) => {
          const st = String(p.status || '').toUpperCase();
          if (st === 'COMPLETED' || st === 'SHORT_CLOSED' || st === 'CANCELLED') return false;
          const pSoLow = String(p.soNo ?? '').trim().toLowerCase();
          const pProdLow = String(p.productName ?? '').trim().toLowerCase();
          return orderNoLow.length > 0 && pSoLow.length > 0 && pSoLow === orderNoLow && pProdLow === lineItemLow;
        })
        .reduce((sum, p) => sum + Math.max(0, (Number(p.qty) || 0) - (Number(p.completedQty) || 0)), 0);
      const dispatchQty = challans
        .filter((dc) => String(dc.soNo ?? '').trim().toLowerCase() === orderNoLow && orderNoLow.length > 0)
        .reduce((sum, dc) => {
          const dcLines = parseSalesLines(dc.itemsJson);
          if (dcLines.length > 0) {
            return (
              sum +
              dcLines
                .filter((dl) => String(dl.itemName ?? '').trim().toLowerCase() === lineItemLow)
                .reduce((s, dl) => s + (Number(dl.qty) || 0), 0)
            );
          }
          if (String(dc.productName ?? '').trim().toLowerCase() === lineItemLow) {
            return sum + (Number(dc.totalQty) || 0);
          }
          return sum;
        }, 0);
      const pendingQty = Math.max(0, (Number(line.qty) || 0) - dispatchQty);
      const effDel = line.deliveryDate || order.deliveryDate || '';
      out.push({
        order,
        lineIndex: idx,
        line,
        stockQty,
        orderQty: Number(line.qty) || 0,
        wipQty,
        dispatchQty,
        pendingQty,
        dueDays: computeDueDays(effDel),
        effectiveDeliveryDate: effDel,
      });
    });
  });
  return out;
}

export function amountToInrWords(amount: number): string {
  const whole = Math.abs(Math.round(amount || 0));
  if (whole === 0) return 'Zero Only';
  const ones = [
    '', 'One', 'Two', 'Three', 'Four', 'Five', 'Six', 'Seven', 'Eight', 'Nine',
    'Ten', 'Eleven', 'Twelve', 'Thirteen', 'Fourteen', 'Fifteen', 'Sixteen', 'Seventeen', 'Eighteen', 'Nineteen',
  ];
  const tens = ['', '', 'Twenty', 'Thirty', 'Forty', 'Fifty', 'Sixty', 'Seventy', 'Eighty', 'Ninety'];
  const twoDigits = (n: number): string => {
    if (n === 0) return '';
    if (n < 20) return ones[n];
    return [tens[Math.floor(n / 10)], ones[n % 10]].filter(Boolean).join(' ');
  };
  const threeDigits = (n: number): string => {
    const h = Math.floor(n / 100);
    const rem = n % 100;
    return [h > 0 ? `${ones[h]} Hundred` : '', rem > 0 ? twoDigits(rem) : ''].filter(Boolean).join(' ');
  };
  const crore = Math.floor(whole / 10_000_000);
  const lakh = Math.floor((whole / 100_000) % 100);
  const thousand = Math.floor((whole / 1_000) % 100);
  const hundred = whole % 1_000;
  const parts = [
    crore > 0 ? `${twoDigits(crore)} Crore` : '',
    lakh > 0 ? `${twoDigits(lakh)} Lakh` : '',
    thousand > 0 ? `${twoDigits(thousand)} Thousand` : '',
    hundred > 0 ? threeDigits(hundred) : '',
  ].filter(Boolean);
  return `${parts.join(' ')} Only`;
}
