import type { ConfigMasterRecord, PurchaseDocRecord } from '../types/erp';
import { nextFyScopedDocNo } from '../lib/financialYear';

export interface PurchaseLineItem {
  id: string;
  itemCode?: string;
  itemType: string;
  itemName: string;
  hsnCode: string;
  materialGrade: string;
  uom: string;
  qty: number;
  receiveQty: number;
  rate: number;
  discountPercent: number;
  gstPercent: number;
  deliveryDate: string;
  remark: string;
  shortClosed?: boolean;
}

export interface CalculatedLineAmounts {
  grossAmount: number;
  discountAmount: number;
  taxableAmount: number;
  cgstPercent: number;
  sgstPercent: number;
  igstPercent: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  netAmount: number;
}

export interface PurchaseTotalsSummary {
  totalQty: number;
  totalReceiveQty: number;
  totalPendingQty: number;
  subTotal: number;
  discountTotal: number;
  cgstTotal: number;
  sgstTotal: number;
  igstTotal: number;
  taxTotal: number;
  tcsPercent: number;
  tcsAmount: number;
  tdsPercent: number;
  tdsAmount: number;
  rawTotal: number;
  roundOff: number;
  netAmount: number;
  effectiveCgstPercent: number;
  effectiveSgstPercent: number;
  effectiveIgstPercent: number;
  amountInWords: string;
}

export const PURCHASE_ITEM_TYPES = [
  'Raw Material',
  'Semi Finish',
  'Finish Goods',
  'Consumable',
  'Packing Material',
  'Machineries',
  'Gauges & Instruments',
] as const;

export const PURCHASE_UOM_OPTIONS = [
  'NOS',
  'KGS',
  'MTR',
  'SET',
  'PCS',
  'BOX',
  'LTR',
  'TON',
  'PAIR',
] as const;

export function round2(n: number): number {
  if (!Number.isFinite(n)) return 0;
  return Math.round((n + Number.EPSILON) * 100) / 100;
}

export function isInterstateTransaction(
  companyGstin?: string,
  partyGstin?: string,
  partyState?: string
): boolean {
  const cCode = (companyGstin || '24').trim().slice(0, 2);
  const pGstin = (partyGstin || '').trim();
  if (/^\d{2}/.test(pGstin) && /^\d{2}/.test(cCode)) {
    return pGstin.slice(0, 2) !== cCode;
  }
  const st = (partyState || '').trim().toLowerCase();
  if (st && st !== 'gujarat') {
    return true;
  }
  return false;
}

export function calculateLineAmounts(line: PurchaseLineItem, isInterstate: boolean): CalculatedLineAmounts {
  const qty = Math.max(0, Number(line.qty) || 0);
  const rate = Math.max(0, Number(line.rate) || 0);
  const discPct = Math.max(0, Math.min(100, Number(line.discountPercent) || 0));
  const gstPct = Math.max(0, Math.min(100, Number(line.gstPercent) || 0));

  const grossAmount = round2(qty * rate);
  const discountAmount = round2((grossAmount * discPct) / 100);
  const taxableAmount = round2(Math.max(0, grossAmount - discountAmount));

  const cgstPercent = isInterstate ? 0 : round2(gstPct / 2);
  const sgstPercent = isInterstate ? 0 : round2(gstPct / 2);
  const igstPercent = isInterstate ? round2(gstPct) : 0;

  const cgstAmount = round2((taxableAmount * cgstPercent) / 100);
  const sgstAmount = round2((taxableAmount * sgstPercent) / 100);
  const igstAmount = round2((taxableAmount * igstPercent) / 100);
  const netAmount = round2(taxableAmount + cgstAmount + sgstAmount + igstAmount);

  return {
    grossAmount,
    discountAmount,
    taxableAmount,
    cgstPercent,
    sgstPercent,
    igstPercent,
    cgstAmount,
    sgstAmount,
    igstAmount,
    netAmount,
  };
}

export function calculatePurchaseTotals(
  lines: PurchaseLineItem[],
  isInterstate: boolean,
  tcsPercent = 0,
  tdsPercent = 0
): PurchaseTotalsSummary {
  let totalQty = 0;
  let totalReceiveQty = 0;
  let subTotal = 0;
  let discountTotal = 0;
  let cgstTotal = 0;
  let sgstTotal = 0;
  let igstTotal = 0;

  lines.forEach((line) => {
    const qty = Math.max(0, Number(line.qty) || 0);
    const recv = Math.max(0, Math.min(qty, Number(line.receiveQty) || 0));
    const calc = calculateLineAmounts(line, isInterstate);
    totalQty += qty;
    totalReceiveQty += recv;
    subTotal += calc.taxableAmount;
    discountTotal += calc.discountAmount;
    cgstTotal += calc.cgstAmount;
    sgstTotal += calc.sgstAmount;
    igstTotal += calc.igstAmount;
  });

  subTotal = round2(subTotal);
  discountTotal = round2(discountTotal);
  cgstTotal = round2(cgstTotal);
  sgstTotal = round2(sgstTotal);
  igstTotal = round2(igstTotal);

  const taxTotal = round2(cgstTotal + sgstTotal + igstTotal);
  const safeTcsPct = Math.max(0, Math.min(100, Number(tcsPercent) || 0));
  const safeTdsPct = Math.max(0, Math.min(100, Number(tdsPercent) || 0));
  const tcsAmount = round2(((subTotal + taxTotal) * safeTcsPct) / 100);
  const tdsAmount = round2((subTotal * safeTdsPct) / 100);

  const rawTotal = round2(subTotal + taxTotal + tcsAmount - tdsAmount);
  const roundedGrand = Math.round(rawTotal);
  const roundOff = round2(roundedGrand - rawTotal);
  const netAmount = round2(rawTotal + roundOff);

  const firstGst = lines.length ? Number(lines[0].gstPercent) || 0 : 18;
  const effectiveCgstPercent = isInterstate ? 0 : round2(firstGst / 2);
  const effectiveSgstPercent = isInterstate ? 0 : round2(firstGst / 2);
  const effectiveIgstPercent = isInterstate ? round2(firstGst) : 0;

  return {
    totalQty: round2(totalQty),
    totalReceiveQty: round2(totalReceiveQty),
    totalPendingQty: round2(Math.max(0, totalQty - totalReceiveQty)),
    subTotal,
    discountTotal,
    cgstTotal,
    sgstTotal,
    igstTotal,
    taxTotal,
    tcsPercent: safeTcsPct,
    tcsAmount,
    tdsPercent: safeTdsPct,
    tdsAmount,
    rawTotal,
    roundOff,
    netAmount,
    effectiveCgstPercent,
    effectiveSgstPercent,
    effectiveIgstPercent,
    amountInWords: numberToIndianRupeesWords(netAmount),
  };
}

export function parsePurchaseLineItems(doc: Partial<PurchaseDocRecord>): PurchaseLineItem[] {
  const raw = (doc.lineItemsText || '').trim();
  if (raw.startsWith('[')) {
    try {
      const parsed = JSON.parse(raw) as Array<Partial<PurchaseLineItem>>;
      if (Array.isArray(parsed) && parsed.length > 0) {
        return parsed.map((item, idx) => ({
          id: item.id || `ln_${idx + 1}`,
          itemCode: item.itemCode ? String(item.itemCode).trim() : undefined,
          itemType: item.itemType || 'Raw Material',
          itemName: String(item.itemName || '').trim(),
          hsnCode: String(item.hsnCode || '').trim(),
          materialGrade: String(item.materialGrade || '').trim(),
          uom: String(item.uom || doc.uom || 'NOS').trim(),
          qty: Number(item.qty) || 0,
          receiveQty: Number(item.receiveQty) || 0,
          rate: Number(item.rate) || 0,
          discountPercent: Number(item.discountPercent) || 0,
          gstPercent:
            item.gstPercent !== undefined
              ? Number(item.gstPercent) || 0
              : (Number(doc.cgstPercent) || 0) + (Number(doc.sgstPercent) || 0) + (Number(doc.igstPercent) || 0) || 18,
          deliveryDate: String(item.deliveryDate || doc.deliveryDate || '').trim(),
          remark: String(item.remark || '').trim(),
          shortClosed: Boolean(item.shortClosed),
        }));
      }
    } catch {
      // fall through to single-line fallback
    }
  }

  if (!doc.itemName) return [];
  const totalGst =
    (Number(doc.cgstPercent) || 0) + (Number(doc.sgstPercent) || 0) + (Number(doc.igstPercent) || 0);
  return [
    {
      id: 'ln_1',
      itemType: 'Raw Material',
      itemName: doc.itemName,
      hsnCode: '',
      materialGrade: '',
      uom: doc.uom || 'NOS',
      qty: Number(doc.orderQty) || 0,
      receiveQty: Number(doc.receiveQty) || 0,
      rate: Number(doc.rate) || 0,
      discountPercent: Number(doc.discount) || 0,
      gstPercent: totalGst > 0 ? totalGst : 18,
      deliveryDate: doc.deliveryDate || '',
      remark: doc.remark || '',
    },
  ];
}

export function serializePurchaseLineItems(lines: PurchaseLineItem[]): string {
  const compact = lines.map((l, idx) => ({
    id: l.id || `ln_${idx + 1}`,
    ...(l.itemCode ? { itemCode: l.itemCode.trim() } : {}),
    itemType: l.itemType || 'Raw Material',
    itemName: l.itemName.trim(),
    hsnCode: l.hsnCode.trim(),
    materialGrade: l.materialGrade.trim(),
    uom: l.uom.trim() || 'NOS',
    qty: round2(Number(l.qty) || 0),
    receiveQty: round2(Number(l.receiveQty) || 0),
    rate: round2(Number(l.rate) || 0),
    discountPercent: round2(Number(l.discountPercent) || 0),
    gstPercent: round2(Number(l.gstPercent) || 0),
    deliveryDate: l.deliveryDate.trim(),
    remark: l.remark.trim(),
    ...(l.shortClosed ? { shortClosed: true } : {}),
  }));
  return JSON.stringify(compact).slice(0, 15800);
}

export function summarizeLineItemName(lines: PurchaseLineItem[]): string {
  if (lines.length === 0) return '';
  if (lines.length === 1) return lines[0].itemName.slice(0, 210);
  return `${lines[0].itemName} (+${lines.length - 1} more)`.slice(0, 210);
}

export function nextPurchaseDocNo(
  docs: PurchaseDocRecord[],
  docType: PurchaseDocRecord['docType'],
  financialYear: string
): string {
  const prefix = docType === 'PO' ? 'PO' : docType === 'RFQ' ? 'ENQ' : 'IND';
  const fy = (financialYear || '26-27').trim();
  return nextFyScopedDocNo(
    prefix,
    fy,
    docs.filter((d) => d.docType === docType).map((d) => d.docNo)
  );
}

export function formatDateDmy(raw?: string): string {
  const s = (raw || '').trim();
  if (!s) return '';
  const isoMatch = s.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (isoMatch) {
    return `${isoMatch[3]}-${isoMatch[2]}-${isoMatch[1]}`;
  }
  return s;
}

export function toIsoInputDate(raw?: string): string {
  const s = (raw || '').trim();
  if (!s) return '';
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s;
  const dmyMatch = s.match(/^(\d{2})-(\d{2})-(\d{4})$/);
  if (dmyMatch) {
    return `${dmyMatch[3]}-${dmyMatch[2]}-${dmyMatch[1]}`;
  }
  return '';
}

export function formatAuditTimestamp(ms?: number, fallbackDate?: string): string {
  if (ms && Number.isFinite(ms)) {
    const d = new Date(ms);
    const dd = String(d.getDate()).padStart(2, '0');
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const yyyy = d.getFullYear();
    const hh = String(d.getHours()).padStart(2, '0');
    const mi = String(d.getMinutes()).padStart(2, '0');
    const ss = String(d.getSeconds()).padStart(2, '0');
    return `${dd}-${mm}-${yyyy} ${hh}:${mi}:${ss}`;
  }
  return formatDateDmy(fallbackDate);
}

const ONES = [
  '', 'One', 'Two', 'Three', 'Four', 'Five', 'Six', 'Seven', 'Eight', 'Nine',
  'Ten', 'Eleven', 'Twelve', 'Thirteen', 'Fourteen', 'Fifteen', 'Sixteen',
  'Seventeen', 'Eighteen', 'Nineteen',
];
const TENS = ['', '', 'Twenty', 'Thirty', 'Forty', 'Fifty', 'Sixty', 'Seventy', 'Eighty', 'Ninety'];

function twoDigitsToWords(n: number): string {
  if (n === 0) return '';
  if (n < 20) return ONES[n];
  const t = Math.floor(n / 10);
  const o = n % 10;
  return o > 0 ? `${TENS[t]} ${ONES[o]}` : TENS[t];
}

function threeDigitsToWords(n: number): string {
  const h = Math.floor(n / 100);
  const rem = n % 100;
  if (h > 0 && rem > 0) return `${ONES[h]} Hundred and ${twoDigitsToWords(rem)}`;
  if (h > 0) return `${ONES[h]} Hundred`;
  return twoDigitsToWords(rem);
}

/**
 * Converts a numeric INR value into Indian English wording matching GVPL Purchase Orders.
 * Example: 8555 -> "Eight Thousand Five Hundred and Fifty Five Only"
 */
export function numberToIndianRupeesWords(amount: number): string {
  if (!Number.isFinite(amount) || amount <= 0) return 'Zero Only';
  const whole = Math.floor(Math.abs(amount));
  const paise = Math.round((Math.abs(amount) - whole) * 100);

  const parts: string[] = [];
  const crore = Math.floor(whole / 10000000);
  const lakh = Math.floor((whole % 10000000) / 100000);
  const thousand = Math.floor((whole % 100000) / 1000);
  const hundredPart = whole % 1000;

  if (crore > 0) parts.push(`${twoDigitsToWords(crore) || threeDigitsToWords(crore)} Crore`);
  if (lakh > 0) parts.push(`${twoDigitsToWords(lakh)} Lakh`);
  if (thousand > 0) parts.push(`${twoDigitsToWords(thousand)} Thousand`);
  if (hundredPart > 0) parts.push(threeDigitsToWords(hundredPart));

  let result = parts.join(' ').replace(/\s+/g, ' ').trim();
  if (!result) result = 'Zero';
  if (paise > 0) {
    result = `${result} and ${twoDigitsToWords(paise)} Paise`;
  }
  return `${result} Only`;
}

export function getDefaultPurchaseTerms(configMasters: ConfigMasterRecord[]): string {
  const matching = configMasters.filter(
    (c) =>
      c.masterType === 'TERMS' &&
      c.status === 'ACTIVE' &&
      (!c.category || c.category.toLowerCase().includes('purchase'))
  );
  if (matching.length > 0) {
    return matching
      .map((m, idx) => `${idx + 1}. ${m.name}: ${(m.details || m.subtitle || '').trim()}`.replace(/:\s*$/, ''))
      .join('\n');
  }
  return [
    '1. Material must be supplied along with Chemical & Mechanical Mill Test Certificate (MTC) as per ASTM / EN 10204 3.1.',
    '2. Delivery Schedule must be strictly adhered to; mention our PO No. & Date on all Challans and Tax Invoices.',
    '3. Rejected material shall be replaced free of cost at supplier risk and expense.',
    '4. All disputes are subject to Rajkot (Gujarat) jurisdiction only.',
  ].join('\n');
}

export function authenticGvplSamplePurchaseOrders(): Array<Omit<PurchaseDocRecord, 'id' | 'memberUids' | 'createdBy'>> {
  const defaultDelAddr =
    'Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.-360024';
  const defaultPin = '360024';

  const makePo = (
    docNo: string,
    docDate: string,
    partyName: string,
    gstin: string,
    status: PurchaseDocRecord['status'],
    lines: PurchaseLineItem[],
    remark = '',
    deliveryDate = '',
    termsText = ''
  ): Omit<PurchaseDocRecord, 'id' | 'memberUids' | 'createdBy'> => {
    const isInterstate = isInterstateTransaction('24AAKCG2599R1ZP', gstin);
    const totals = calculatePurchaseTotals(lines, isInterstate, 0, 0);
    return {
      docType: 'PO',
      docNo,
      docDate,
      deliveryDate: deliveryDate || lines[0]?.deliveryDate || '',
      partyName,
      gstin,
      refNo: '',
      refDate: '',
      indentRefNo: '',
      deliveryAddress: defaultDelAddr,
      deliveryPincode: defaultPin,
      itemName: summarizeLineItemName(lines),
      uom: lines[0]?.uom || 'NOS',
      orderQty: totals.totalQty,
      receiveQty: totals.totalReceiveQty,
      pendingQty: totals.totalPendingQty,
      rate: lines[0]?.rate || 0,
      discount: totals.discountTotal,
      cgstPercent: totals.effectiveCgstPercent,
      sgstPercent: totals.effectiveSgstPercent,
      igstPercent: totals.effectiveIgstPercent,
      tcsPercent: 0,
      tcsAmount: 0,
      tdsPercent: 0,
      tdsAmount: 0,
      roundOff: totals.roundOff,
      subTotal: totals.subTotal,
      netAmount: totals.netAmount,
      leadTimeDays: 7,
      moq: 1,
      quotNo: '',
      quotDate: '',
      feasible: '',
      quotRemark: '',
      termsText,
      status,
      lineItemsText: serializePurchaseLineItems(lines),
      remark,
      createdByName: 'GVPL',
      updatedByName: 'GVPL',
    };
  };

  return [
    // PO/26-27/1 — Approved (Partial Received 6000 / 10000)
    makePo(
      'PO/26-27/1',
      '17-05-2026',
      'JAIN STEEL INDUSTRIES',
      '24AAACJ4421H1Z6',
      'APPROVED',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '56MM ROUND BAR A105(1018 GRADE)',
          hsnCode: '72149990',
          materialGrade: 'ASTM A 105',
          uom: 'KGS',
          qty: 10000,
          receiveQty: 6000,
          rate: 78,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '19-05-2026',
          remark: '',
        },
      ],
      '',
      '19-05-2026'
    ),

    // PO/26-27/2 — Completed (5000 / 5000)
    makePo(
      'PO/26-27/2',
      '18-05-2026',
      'JAIN STEEL INDUSTRIES',
      '24AAACJ4421H1Z6',
      'COMPLETED',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '65X65MM RCS BAR A-105 (2830/1018)',
          hsnCode: '72149990',
          materialGrade: 'ASTM A 105',
          uom: 'KGS',
          qty: 5000,
          receiveQty: 5000,
          rate: 82,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '18-05-2026',
          remark: '',
        },
      ],
      '',
      '18-05-2026'
    ),

    // PO/26-27/3 — Multi-line (1 line partial in Approved, 2 lines fully received in Completed)
    makePo(
      'PO/26-27/3',
      '23-06-2026',
      'STELLOY TECHNOCAST PVT. LTD.',
      '24AAKCS8821D1Z2',
      'APPROVED',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '15/20MM GGC HEX BOLT A193 GR. B7M (M8 X 28MM)',
          hsnCode: '73181500',
          materialGrade: 'ASTM A 193 GR. B7M',
          uom: 'NOS',
          qty: 500,
          receiveQty: 450,
          rate: 18,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_2',
          itemType: 'Raw Material',
          itemName: '15/20MM GGC HEX BOLT A193 GR. B7 (M8 X 28MM)',
          hsnCode: '73181500',
          materialGrade: 'ASTM A 193 GR. B7',
          uom: 'NOS',
          qty: 2000,
          receiveQty: 2000,
          rate: 14,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_3',
          itemType: 'Raw Material',
          itemName: '25MM GGC HEX BOLT B7 (M10 X 32MM)',
          hsnCode: '73181500',
          materialGrade: 'ASTM A 193 GR. B7',
          uom: 'NOS',
          qty: 3000,
          receiveQty: 3000,
          rate: 19,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
      ]
    ),

    // PO/26-27/4 — Multi-line (5 lines pending receipt in Approved, 1 line completed)
    makePo(
      'PO/26-27/4',
      '21-07-2026',
      'MADHAV ENTERPRISE',
      '24ABCFM6542K1Z1',
      'APPROVED',
      [
        {
          id: 'ln_1',
          itemType: 'Semi Finish',
          itemName: '15/20/25MM GATE STEM NUT CS+ZINK (M18 X 1.5")',
          hsnCode: '84819090',
          materialGrade: 'CS + ZINK',
          uom: 'NOS',
          qty: 102,
          receiveQty: 0,
          rate: 32,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_2',
          itemType: 'Semi Finish',
          itemName: '15/20MM GATE HAND WHEEL (DIA-86MM, 14*19)',
          hsnCode: '84819090',
          materialGrade: 'MALLEABLE IRON',
          uom: 'NOS',
          qty: 102,
          receiveQty: 0,
          rate: 55,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_3',
          itemType: 'Semi Finish',
          itemName: '15MM GATE VALVE WEDGE CA-15',
          hsnCode: '73259910',
          materialGrade: 'ASTM A 217 GR. CA-15',
          uom: 'NOS',
          qty: 480,
          receiveQty: 0,
          rate: 48,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_4',
          itemType: 'Semi Finish',
          itemName: '15MM GATE VALVE 800# SEAT RING SS410',
          hsnCode: '84819090',
          materialGrade: 'ASTM A 276 TYPE 410',
          uom: 'NOS',
          qty: 960,
          receiveQty: 0,
          rate: 24,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_5',
          itemType: 'Semi Finish',
          itemName: '15/20/25MM GATE STEM 800# SS410 (14 X 142MM)',
          hsnCode: '84819090',
          materialGrade: 'ASTM A 276 TYPE 410',
          uom: 'NOS',
          qty: 480,
          receiveQty: 0,
          rate: 62,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
        {
          id: 'ln_6',
          itemType: 'Semi Finish',
          itemName: '15/20/25MM GATE YOKE SLEEVE EN1A',
          hsnCode: '84819090',
          materialGrade: 'EN1A',
          uom: 'NOS',
          qty: 102,
          receiveQty: 102,
          rate: 44,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
      ]
    ),

    // PO/26-27/5 — Exact Print PO-6 reference PDF (Pending, 2 lines, Grand Total 8,555.00)
    makePo(
      'PO/26-27/5',
      '11-12-2026',
      'NEON TECHNOCAST PVT.LTD.',
      '24AAHCN5185D1ZI',
      'PENDING',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '25MM GLOBE PLUG 800# CA-15',
          hsnCode: '73259910',
          materialGrade: 'ASTM A 217 GR. CA-15',
          uom: 'NOS',
          qty: 50,
          receiveQty: 0,
          rate: 20,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: 'ge198',
        },
        {
          id: 'ln_2',
          itemType: 'Raw Material',
          itemName: '25MM GLOBE PLUG 800# CF8',
          hsnCode: '73259910',
          materialGrade: 'ASTM A 351 GR. CF8',
          uom: 'NOS',
          qty: 250,
          receiveQty: 0,
          rate: 25,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: 'ge198',
        },
      ],
      'ge198'
    ),

    // PO/26-27/6 — Approved (450 / 500)
    makePo(
      'PO/26-27/6',
      '11-12-2026',
      'NEON TECHNOCAST PVT.LTD.',
      '24AAHCN5185D1ZI',
      'APPROVED',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '15/20MM GLOBE PLUG 800# CA-15',
          hsnCode: '73259910',
          materialGrade: 'ASTM A 217 GR. CA-15',
          uom: 'NOS',
          qty: 500,
          receiveQty: 450,
          rate: 18,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
      ]
    ),

    // PO/26-27/7 — Completed (500 / 500)
    makePo(
      'PO/26-27/7',
      '11-12-2026',
      'NEON TECHNOCAST PVT.LTD.',
      '24AAHCN5185D1ZI',
      'COMPLETED',
      [
        {
          id: 'ln_1',
          itemType: 'Raw Material',
          itemName: '25MM GLOBE PLUG 800# CF8M',
          hsnCode: '73259910',
          materialGrade: 'ASTM A 351 GR. CF8M',
          uom: 'NOS',
          qty: 500,
          receiveQty: 500,
          rate: 30,
          discountPercent: 0,
          gstPercent: 18,
          deliveryDate: '',
          remark: '',
        },
      ]
    ),
  ];
}
