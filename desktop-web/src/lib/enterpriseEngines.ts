import type {
  CompanyInfo,
  DispatchRecord,
  EmployeeRecord,
  FinanceVoucherRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  SalesDocRecord,
  ShiftAttendanceRecord,
  StoreTxnRecord,
  ValveSerialRecord,
} from '../types/erp';

export const PO_APPROVAL_THRESHOLD_INR = 50000;
export const PO_APPROVAL_TAG = '[APPROVAL_REQUIRED>50K]';

export function requiresManagementApproval(po: PurchaseDocRecord): boolean {
  return po.docType === 'PO' && Number(po.netAmount || 0) > PO_APPROVAL_THRESHOLD_INR && po.status === 'PENDING';
}

export function isHighValuePo(netAmount: number): boolean {
  return Number(netAmount || 0) > PO_APPROVAL_THRESHOLD_INR;
}

export interface VoucherLineItem {
  itemName: string;
  hsnCode: string;
  uom: string;
  qty: number;
  rate: number;
  gstPercent: number;
  batchOrHeatNo?: string;
}

export function parseVoucherLines(itemsJson?: string): VoucherLineItem[] {
  if (!itemsJson) return [];
  try {
    const arr = JSON.parse(itemsJson);
    if (!Array.isArray(arr)) return [];
    return arr.map((o) => ({
      itemName: String(o.itemName || ''),
      hsnCode: String(o.hsnCode || '84818030'),
      uom: String(o.uom || 'NOS'),
      qty: Number(o.qty || 0),
      rate: Number(o.rate || 0),
      gstPercent: Number(o.gstPercent ?? 18),
      batchOrHeatNo: String(o.batchOrHeatNo || ''),
    }));
  } catch {
    return [];
  }
}

export function nextVoucherNo(vouchers: FinanceVoucherRecord[], voucherType: FinanceVoucherRecord['voucherType'], fy: string): string {
  const prefixMap: Record<FinanceVoucherRecord['voucherType'], string> = {
    SALES_INVOICE: `INV/${fy}/`,
    EXPORT_INVOICE: `EXP/${fy}/`,
    PURCHASE_BILL: `PB/${fy}/`,
    RECEIPT: `RCP/${fy}/`,
    PAYMENT: `PAY/${fy}/`,
    CREDIT_NOTE: `CN/${fy}/`,
    DEBIT_NOTE: `DN/${fy}/`,
  };
  const prefix = prefixMap[voucherType] || `VCH/${fy}/`;
  let maxNum = 0;
  vouchers.forEach((v) => {
    if (v.voucherType === voucherType && v.voucherNo.toUpperCase().startsWith(prefix.toUpperCase())) {
      const n = parseInt(v.voucherNo.split('/').pop() || '0', 10);
      if (!Number.isNaN(n) && n > maxNum) maxNum = n;
    }
  });
  return `${prefix}${String(maxNum + 1).padStart(3, '0')}`;
}

export function parseFlexibleDate(str?: string): Date | null {
  if (!str) return null;
  const s = str.trim();
  const dmy = /^(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})$/.exec(s);
  if (dmy) {
    const y = dmy[3].length === 2 ? 2000 + Number(dmy[3]) : Number(dmy[3]);
    return new Date(y, Number(dmy[2]) - 1, Number(dmy[1]));
  }
  const ymd = /^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/.exec(s);
  if (ymd) {
    return new Date(Number(ymd[1]), Number(ymd[2]) - 1, Number(ymd[3]));
  }
  return null;
}

export function daysSince(str?: string): number {
  const d = parseFlexibleDate(str);
  if (!d) return 0;
  return Math.max(0, Math.floor((Date.now() - d.getTime()) / (1000 * 60 * 60 * 24)));
}

export function formatDmy(date: Date): string {
  const dd = String(date.getDate()).padStart(2, '0');
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const yyyy = date.getFullYear();
  return `${dd}-${mm}-${yyyy}`;
}

export function addDaysDmy(dateStr: string, days: number): string {
  const base = parseFlexibleDate(dateStr) || new Date();
  const next = new Date(base.getTime() + days * 24 * 60 * 60 * 1000);
  return formatDmy(next);
}

export interface PartyAgeingRow {
  partyName: string;
  partyType: 'CUSTOMER' | 'SUPPLIER';
  partyGstin: string;
  totalInvoiced: number;
  totalSettled: number;
  netBalance: number;
  bucket0To30: number;
  bucket31To60: number;
  bucket61To90: number;
  bucket90Plus: number;
  overdueDaysMax: number;
  openVoucherCount: number;
  phone: string;
  email: string;
}

export function computePartyAgeingLedger(vouchers: FinanceVoucherRecord[], parties: PartyRecord[]): PartyAgeingRow[] {
  const partyMap = new Map<string, PartyRecord>();
  parties.forEach((p) => partyMap.set(p.companyName.trim().toUpperCase(), p));
  const grouped = new Map<string, FinanceVoucherRecord[]>();
  vouchers
    .filter((v) => v.status !== 'CANCELLED')
    .forEach((v) => {
      const key = v.partyName.trim().toUpperCase();
      if (!key) return;
      const list = grouped.get(key) || [];
      list.push(v);
      grouped.set(key, list);
    });

  const rows: PartyAgeingRow[] = [];
  grouped.forEach((list, key) => {
    const party = partyMap.get(key);
    const isSupplier =
      party?.partyType === 'SUPPLIER' ||
      party?.partyType === 'VENDOR' ||
      list.some((v) => v.voucherType === 'PURCHASE_BILL');

    let invoiced = 0;
    let settled = 0;
    let b0 = 0;
    let b31 = 0;
    let b61 = 0;
    let b90 = 0;
    let maxOverdue = 0;
    let openCount = 0;

    list.forEach((v) => {
      if (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'PURCHASE_BILL') {
        invoiced += Number(v.netAmount || 0);
        settled += Number(v.paidAmount || 0);
        const bal = Math.max(0, Number(v.netAmount || 0) - Number(v.paidAmount || 0));
        if (bal > 0.5) {
          openCount++;
          const age = daysSince(v.dueDate || v.voucherDate);
          if (age > maxOverdue) maxOverdue = age;
          if (age <= 30) b0 += bal;
          else if (age <= 60) b31 += bal;
          else if (age <= 90) b61 += bal;
          else b90 += bal;
        }
      } else if (v.voucherType === 'RECEIPT' && !isSupplier && !v.refDocNo) {
        settled += Number(v.netAmount || 0);
      } else if (v.voucherType === 'PAYMENT' && isSupplier && !v.refDocNo) {
        settled += Number(v.netAmount || 0);
      } else if (v.voucherType === 'CREDIT_NOTE') {
        settled += Number(v.netAmount || 0);
      } else if (v.voucherType === 'DEBIT_NOTE') {
        invoiced += Number(v.netAmount || 0);
      }
    });

    rows.push({
      partyName: list[0].partyName,
      partyType: isSupplier ? 'SUPPLIER' : 'CUSTOMER',
      partyGstin: party?.gstin || list[0].partyGstin || '',
      totalInvoiced: invoiced,
      totalSettled: settled,
      netBalance: Math.max(0, invoiced - settled),
      bucket0To30: b0,
      bucket31To60: b31,
      bucket61To90: b61,
      bucket90Plus: b90,
      overdueDaysMax: maxOverdue,
      openVoucherCount: openCount,
      phone: party?.whatsapp || party?.mobile || '',
      email: party?.email || '',
    });
  });

  return rows.sort((a, b) => b.netBalance - a.netBalance);
}

const xmlEsc = (s: string) =>
  String(s || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');

const toTallyDate = (s: string) => {
  const d = parseFlexibleDate(s) || new Date();
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
};

export function generateTallyPrimeXml(company: CompanyInfo | null, vouchers: FinanceVoucherRecord[]): string {
  const compName = xmlEsc(company?.companyName || 'Ghanshyam Valves Private Limited');
  const blocks = vouchers
    .filter((v) => v.status !== 'CANCELLED')
    .map((v) => {
      const vchType =
        v.voucherType === 'SALES_INVOICE'
          ? 'Sales'
          : v.voucherType === 'PURCHASE_BILL'
            ? 'Purchase'
            : v.voucherType === 'RECEIPT'
              ? 'Receipt'
              : v.voucherType === 'PAYMENT'
                ? 'Payment'
                : v.voucherType === 'CREDIT_NOTE'
                  ? 'Credit Note'
                  : 'Debit Note';
      const isDebitParty = v.voucherType === 'SALES_INVOICE' || v.voucherType === 'PAYMENT' || v.voucherType === 'DEBIT_NOTE';
      const partyAmt = (isDebitParty ? -1 : 1) * Number(v.netAmount || 0);
      const taxable = Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0);
      const ledgerLines: string[] = [
        `<ALLLEDGERENTRIES.LIST><LEDGERNAME>${xmlEsc(v.partyName)}</LEDGERNAME><ISDEEMEDPOSITIVE>${isDebitParty ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${partyAmt.toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`,
      ];
      if (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'CREDIT_NOTE') {
        const sign = v.voucherType === 'SALES_INVOICE' ? 1 : -1;
        ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Sales GST Account</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(taxable * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.cgstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Output CGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.cgstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.sgstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Output SGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.sgstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.igstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Output IGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.igstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
      } else if (v.voucherType === 'PURCHASE_BILL' || v.voucherType === 'DEBIT_NOTE') {
        const sign = v.voucherType === 'PURCHASE_BILL' ? -1 : 1;
        ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Purchase GST Account</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(taxable * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.cgstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Input CGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.cgstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.sgstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Input SGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.sgstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
        if (v.igstAmount > 0) ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>Input IGST</LEDGERNAME><ISDEEMEDPOSITIVE>${sign < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${(v.igstAmount * sign).toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
      } else {
        const contraAmt = -partyAmt;
        ledgerLines.push(`<ALLLEDGERENTRIES.LIST><LEDGERNAME>${xmlEsc(v.paymentMode || 'Bank Account')}</LEDGERNAME><ISDEEMEDPOSITIVE>${contraAmt < 0 ? 'Yes' : 'No'}</ISDEEMEDPOSITIVE><AMOUNT>${contraAmt.toFixed(2)}</AMOUNT></ALLLEDGERENTRIES.LIST>`);
      }
      return `        <TALLYMESSAGE xmlns:UDF="TallyUDF">
          <VOUCHER VCHTYPE="${vchType}" ACTION="Create">
            <DATE>${toTallyDate(v.voucherDate)}</DATE>
            <VOUCHERTYPENAME>${vchType}</VOUCHERTYPENAME>
            <VOUCHERNUMBER>${xmlEsc(v.voucherNo)}</VOUCHERNUMBER>
            <PARTYLEDGERNAME>${xmlEsc(v.partyName)}</PARTYLEDGERNAME>
            ${v.partyGstin ? `<PARTYGSTIN>${xmlEsc(v.partyGstin)}</PARTYGSTIN>` : ''}
            <NARRATION>${xmlEsc(`${v.refDocNo} ${v.soOrPoNo} ${v.remark}`.trim())}</NARRATION>
            ${ledgerLines.join('\n            ')}
          </VOUCHER>
        </TALLYMESSAGE>`;
    })
    .join('\n');

  return `<?xml version="1.0" encoding="UTF-8"?>
<ENVELOPE>
  <HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER>
  <BODY>
    <IMPORTDATA>
      <REQUESTDESC>
        <REPORTNAME>Vouchers</REPORTNAME>
        <STATICVARIABLES><SVCURRENTCOMPANY>${compName}</SVCURRENTCOMPANY></STATICVARIABLES>
      </REQUESTDESC>
      <REQUESTDATA>
${blocks}
      </REQUESTDATA>
    </IMPORTDATA>
  </BODY>
</ENVELOPE>`;
}

const csvCell = (v: unknown) => `"${String(v ?? '').replace(/"/g, '""')}"`;

export function generateGstr1Csv(vouchers: FinanceVoucherRecord[]): string {
  const lines: string[] = [
    'GSTIN/UIN of Recipient,Receiver Name,Invoice Number,Invoice Date,Invoice Value,Place Of Supply,Reverse Charge,Invoice Type,Rate,Taxable Value,CGST Amount,SGST Amount,IGST Amount,Cess Amount',
  ];
  const hsnMap = new Map<string, { qty: number; taxable: number; cgst: number; sgst: number; igst: number }>();

  vouchers
    .filter((v) => v.voucherType === 'SALES_INVOICE' && v.status !== 'CANCELLED')
    .forEach((v) => {
      const pos = v.partyGstin && v.partyGstin.length >= 2 ? `${v.partyGstin.slice(0, 2)}-State` : '24-Gujarat';
      const items = parseVoucherLines(v.itemsJson);
      const rate = items[0]?.gstPercent ?? 18;
      const taxable = Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0);
      lines.push(
        [
          csvCell(v.partyGstin),
          csvCell(v.partyName),
          csvCell(v.voucherNo),
          csvCell(v.voucherDate),
          Number(v.netAmount || 0).toFixed(2),
          csvCell(pos),
          'N',
          'Regular B2B',
          rate.toFixed(1),
          taxable.toFixed(2),
          Number(v.cgstAmount || 0).toFixed(2),
          Number(v.sgstAmount || 0).toFixed(2),
          Number(v.igstAmount || 0).toFixed(2),
          '0.00',
        ].join(',')
      );
      const isInter = v.gstType === 'IGST' || Number(v.igstAmount || 0) > 0;
      if (items.length === 0) {
        const cur = hsnMap.get('84818030') || { qty: 0, taxable: 0, cgst: 0, sgst: 0, igst: 0 };
        cur.qty += 1;
        cur.taxable += taxable;
        cur.cgst += Number(v.cgstAmount || 0);
        cur.sgst += Number(v.sgstAmount || 0);
        cur.igst += Number(v.igstAmount || 0);
        hsnMap.set('84818030', cur);
      } else {
        items.forEach((it) => {
          const hsn = it.hsnCode || '84818030';
          const cur = hsnMap.get(hsn) || { qty: 0, taxable: 0, cgst: 0, sgst: 0, igst: 0 };
          const tv = it.qty * it.rate;
          const tax = (tv * it.gstPercent) / 100;
          cur.qty += it.qty;
          cur.taxable += tv;
          if (isInter) cur.igst += tax;
          else {
            cur.cgst += tax / 2;
            cur.sgst += tax / 2;
          }
          hsnMap.set(hsn, cur);
        });
      }
    });

  lines.push('');
  lines.push('HSN SUMMARY,Total Qty,Total Taxable Value,CGST,SGST,IGST');
  hsnMap.forEach((val, hsn) => {
    lines.push([csvCell(hsn), val.qty.toFixed(2), val.taxable.toFixed(2), val.cgst.toFixed(2), val.sgst.toFixed(2), val.igst.toFixed(2)].join(','));
  });
  return lines.join('\n');
}

export function generateGstr3bCsv(vouchers: FinanceVoucherRecord[]): string {
  const active = vouchers.filter((v) => v.status !== 'CANCELLED');
  const sales = active.filter((v) => v.voucherType === 'SALES_INVOICE');
  const purchases = active.filter((v) => v.voucherType === 'PURCHASE_BILL');

  const outTaxable = sales.reduce((s, v) => s + Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0), 0);
  const outCgst = sales.reduce((s, v) => s + Number(v.cgstAmount || 0), 0);
  const outSgst = sales.reduce((s, v) => s + Number(v.sgstAmount || 0), 0);
  const outIgst = sales.reduce((s, v) => s + Number(v.igstAmount || 0), 0);

  const inTaxable = purchases.reduce((s, v) => s + Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0), 0);
  const inCgst = purchases.reduce((s, v) => s + Number(v.cgstAmount || 0), 0);
  const inSgst = purchases.reduce((s, v) => s + Number(v.sgstAmount || 0), 0);
  const inIgst = purchases.reduce((s, v) => s + Number(v.igstAmount || 0), 0);

  return [
    'Table,Nature of Supplies,Taxable Value,Integrated Tax (IGST),Central Tax (CGST),State/UT Tax (SGST),Total Tax',
    `3.1(a),Outward taxable supplies (Sales Invoices),${outTaxable.toFixed(2)},${outIgst.toFixed(2)},${outCgst.toFixed(2)},${outSgst.toFixed(2)},${(outIgst + outCgst + outSgst).toFixed(2)}`,
    `4(A)(5),All other Eligible ITC (Purchase Bills),${inTaxable.toFixed(2)},${inIgst.toFixed(2)},${inCgst.toFixed(2)},${inSgst.toFixed(2)},${(inIgst + inCgst + inSgst).toFixed(2)}`,
    `6.1,Net GST Payable / (Credit Balance),${(outTaxable - inTaxable).toFixed(2)},${(outIgst - inIgst).toFixed(2)},${(outCgst - inCgst).toFixed(2)},${(outSgst - inSgst).toFixed(2)},${(outIgst + outCgst + outSgst - (inIgst + inCgst + inSgst)).toFixed(2)}`,
  ].join('\n');
}

export function generateNicEwayBillJson(company: CompanyInfo | null, vouchers: FinanceVoucherRecord[], parties: PartyRecord[]): string {
  const fromGstin = company?.gstin || '24AABCG0000A1Z5';
  const fromStateCode = parseInt(fromGstin.slice(0, 2), 10) || 24;
  const fromPin = parseInt(company?.pincode || '360024', 10) || 360024;
  const partyMap = new Map<string, PartyRecord>();
  parties.forEach((p) => partyMap.set(p.companyName.trim().toUpperCase(), p));

  const billLists = vouchers
    .filter((v) => v.voucherType === 'SALES_INVOICE' && v.status !== 'CANCELLED')
    .map((v) => {
      const p = partyMap.get(v.partyName.trim().toUpperCase());
      const toGstin = v.partyGstin || p?.gstin || 'URP';
      const toStateCode = parseInt(toGstin.slice(0, 2), 10) || fromStateCode;
      const toPin = parseInt(p?.pincode || String(fromPin), 10) || fromPin;
      const items = parseVoucherLines(v.itemsJson);
      const isInter = v.gstType === 'IGST' || Number(v.igstAmount || 0) > 0;
      return {
        userGstin: fromGstin,
        supplyType: 'O',
        subSupplyType: 1,
        docType: 'INV',
        docNo: v.voucherNo,
        docDate: v.voucherDate.replace(/-/g, '/'),
        transType: 1,
        fromGstin,
        fromTrdName: company?.companyName || 'Ghanshyam Valves Private Limited',
        fromAddr1: company?.address || 'Padavala, Shapar',
        fromPlace: company?.city || 'Rajkot',
        fromPincode: fromPin,
        fromStateCode,
        actualFromStateCode: fromStateCode,
        toGstin,
        toTrdName: v.partyName,
        toAddr1: p?.address || '',
        toPlace: p?.city || '',
        toPincode: toPin,
        toStateCode,
        actualToStateCode: toStateCode,
        totalValue: Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0),
        cgstValue: Number(v.cgstAmount || 0),
        sgstValue: Number(v.sgstAmount || 0),
        igstValue: Number(v.igstAmount || 0),
        cessValue: 0,
        totInvValue: Number(v.netAmount || 0),
        transMode: 1,
        transDistance: Math.max(10, Math.round(Number(p?.distanceKm || 50))),
        transporterName: v.transportName || '',
        vehicleNo: (v.vehicleNo || '').replace(/\s+/g, '').toUpperCase(),
        vehicleType: 'R',
        itemList:
          items.length > 0
            ? items.map((l, idx) => ({
                itemNo: idx + 1,
                productName: l.itemName.slice(0, 100),
                productDesc: l.itemName.slice(0, 100),
                hsnCode: parseInt(l.hsnCode, 10) || 84818030,
                quantity: l.qty,
                qtyUnit: l.uom || 'NOS',
                taxableAmount: l.qty * l.rate,
                sgstRate: isInter ? 0 : l.gstPercent / 2,
                cgstRate: isInter ? 0 : l.gstPercent / 2,
                igstRate: isInter ? l.gstPercent : 0,
                cessRate: 0,
              }))
            : [
                {
                  itemNo: 1,
                  productName: 'Industrial Valves',
                  productDesc: v.remark || 'Industrial Valves Supply',
                  hsnCode: 84818030,
                  quantity: 1,
                  qtyUnit: 'NOS',
                  taxableAmount: Number(v.subTotal || 0),
                  sgstRate: isInter ? 0 : 9,
                  cgstRate: isInter ? 0 : 9,
                  igstRate: isInter ? 18 : 0,
                  cessRate: 0,
                },
              ],
      };
    });

  return JSON.stringify({ version: '1.0.0421', billLists }, null, 2);
}

// -------------------------------------------------------------------------
// PRC ACTUAL JOB COSTING & PROFIT MARGIN
// -------------------------------------------------------------------------
export interface PrcJobCostRow {
  prcNo: string;
  productName: string;
  customerName: string;
  qty: number;
  completedQty: number;
  rejectedQty: number;
  rawMaterialCost: number;
  outsourceCost: number;
  machiningLabourCost: number;
  rejectionCost: number;
  scrapRecovery: number;
  actualTotalCost: number;
  actualUnitCost: number;
  sellingRevenue: number;
  netProfit: number;
  marginPercent: number;
}

export function computePrcJobCosting(
  prcs: PrcRecord[],
  items: ItemRecord[],
  storeTxns: StoreTxnRecord[],
  outsourceChallans: OutsourceChallanRecord[],
  processLogs: ProcessLogRecord[],
  salesDocs: SalesDocRecord[]
): PrcJobCostRow[] {
  const itemByName = new Map<string, ItemRecord>();
  items.forEach((i) => itemByName.set(i.itemName.trim().toUpperCase(), i));

  return prcs
    .map((prc) => {
      const prcKey = prc.prcNo.trim().toUpperCase();
      const fgItem = itemByName.get(prc.productName.trim().toUpperCase());
      const rmIssues = storeTxns.filter((t) => t.txnType === 'RM_ISSUE' && (t.prcNo || '').trim().toUpperCase() === prcKey);
      const rmIssuedCost = rmIssues.reduce((sum, t) => {
        const up = Number(t.price || 0) > 0 ? Number(t.price) : Number(itemByName.get(t.itemName.trim().toUpperCase())?.price || 0);
        const netQty = Math.max(0, Number(t.qty || 0) - Number(t.returnQty || 0));
        return sum + netQty * up;
      }, 0);
      const rawMaterialCost =
        rmIssuedCost > 0
          ? rmIssuedCost
          : Number(prc.qty || 0) * (Number(fgItem?.price || 0) || (prc.qty > 0 ? Number(prc.orderValue || 0) / prc.qty : 0)) * 0.48;

      const linkedVcs = outsourceChallans.filter((vc) => (vc.prcNo || '').trim().toUpperCase() === prcKey);
      const outsourceCost = linkedVcs.reduce((sum, vc) => {
        const q = Number(vc.okQty || 0) > 0 ? Number(vc.okQty) : Number(vc.challanQty || 0);
        const r = Number(vc.rate || 0) > 0 ? Number(vc.rate) : Number(vc.approxRate || 0);
        return sum + q * r;
      }, 0);

      const linkedLogs = processLogs.filter((l) => (l.prcNo || '').trim().toUpperCase() === prcKey);
      const rawMachCost = linkedLogs.reduce((s, l) => s + (Number(l.acceptedQty || 0) + Number(l.rejectedQty || 0)) * 38, 0);
      const machiningLabourCost = rawMachCost > 0 ? rawMachCost : Number(prc.completedQty || 0) * 65;

      const scrapKg =
        linkedVcs.reduce((s, vc) => s + Number(vc.scrapWeight || 0), 0) +
        storeTxns
          .filter((t) => t.txnType === 'MANUAL_REJECTION' && (t.prcNo || '').trim().toUpperCase() === prcKey)
          .reduce((s, t) => s + Number(t.qty || 0), 0);
      const scrapRecovery = scrapKg * 42;

      const totalRej = Math.max(
        Number(prc.rejectedQty || 0),
        linkedLogs.reduce((s, l) => s + Number(l.rejectedQty || 0), 0)
      );
      const unitEst = prc.qty > 0 ? (rawMaterialCost + outsourceCost + machiningLabourCost) / prc.qty : 0;
      const rejectionCost = totalRej * unitEst;
      const actualTotalCost = Math.max(0, rawMaterialCost + outsourceCost + machiningLabourCost + rejectionCost - scrapRecovery);
      const goodQty = Math.max(1, Number(prc.completedQty || 0) > 0 ? Number(prc.completedQty) : Number(prc.qty || 1));
      const actualUnitCost = actualTotalCost / goodQty;

      const linkedSoVal = prc.soNo ? Number(salesDocs.find((s) => s.docNo.toUpperCase() === prc.soNo.toUpperCase())?.subTotal || 0) : 0;
      const sellingRevenue =
        Number(prc.orderValue || 0) > 0
          ? Number(prc.orderValue)
          : linkedSoVal > 0
            ? linkedSoVal
            : fgItem && fgItem.price > 0
              ? fgItem.price * Number(prc.qty || 0)
              : actualTotalCost * 1.18;
      const netProfit = sellingRevenue - actualTotalCost;
      const marginPercent = sellingRevenue > 0 ? (netProfit / sellingRevenue) * 100 : 0;

      return {
        prcNo: prc.prcNo,
        productName: prc.productName,
        customerName: prc.customerName || 'SELF',
        qty: Number(prc.qty || 0),
        completedQty: Number(prc.completedQty || 0),
        rejectedQty: totalRej,
        rawMaterialCost,
        outsourceCost,
        machiningLabourCost,
        rejectionCost,
        scrapRecovery,
        actualTotalCost,
        actualUnitCost,
        sellingRevenue,
        netProfit,
        marginPercent,
      };
    })
    .sort((a, b) => a.marginPercent - b.marginPercent);
}

// -------------------------------------------------------------------------
// CLIENT-SUPPLIED FORGING RECONCILIATION LEDGER
// -------------------------------------------------------------------------
export interface ClientForgingLedgerRow {
  customerName: string;
  itemName: string;
  uom: string;
  receivedQty: number;
  wipIssuedQty: number;
  dispatchedQty: number;
  rejectedQty: number;
  netBalanceQty: number;
  latestHeatNo: string;
}

export function computeClientForgingLedger(
  storeTxns: StoreTxnRecord[],
  prcs: PrcRecord[],
  dispatches: DispatchRecord[]
): ClientForgingLedgerRow[] {
  const map = new Map<string, StoreTxnRecord[]>();
  storeTxns
    .filter(
      (t) =>
        t.txnType === 'GRN' &&
        (/customer|client|job/i.test(t.grnType || '') || /client forging|free issue/i.test(t.remark || ''))
    )
    .forEach((grn) => {
      const key = `${(grn.partyName || '').trim().toUpperCase()}|${(grn.itemName || '').trim().toUpperCase()}`;
      const list = map.get(key) || [];
      list.push(grn);
      map.set(key, list);
    });

  prcs
    .filter((p) => /job/i.test(p.prcType || '') || /client forging/i.test(p.remark || ''))
    .forEach((p) => {
      const key = `${(p.customerName || '').trim().toUpperCase()}|${(p.productName || '').trim().toUpperCase()}`;
      if (!map.has(key)) map.set(key, []);
    });

  const rows: ClientForgingLedgerRow[] = [];
  map.forEach((grnList, key) => {
    const [custKey, itemKey] = key.split('|');
    const displayCust = grnList[0]?.partyName || custKey;
    const displayItem = grnList[0]?.itemName || itemKey;
    const receivedQty = grnList.reduce((s, g) => s + (Number(g.acceptedQty || 0) > 0 ? Number(g.acceptedQty) : Number(g.qty || 0)), 0);
    const matchingPrcs = prcs.filter(
      (p) =>
        (p.customerName || '').trim().toUpperCase() === custKey &&
        ((p.productName || '').trim().toUpperCase().includes(itemKey.slice(0, 12)) ||
          itemKey.includes((p.productName || '').trim().toUpperCase().slice(0, 12)))
    );
    const wipIssuedQty = matchingPrcs
      .filter((p) => p.status !== 'COMPLETED')
      .reduce((s, p) => s + Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0) - Number(p.rejectedQty || 0)), 0);
    const rejectedQty =
      grnList.reduce((s, g) => s + Number(g.rejectedQty || 0), 0) +
      matchingPrcs.reduce((s, p) => s + Number(p.rejectedQty || 0), 0);
    const dispatchedQty = dispatches
      .filter(
        (d) =>
          (d.customerName || '').trim().toUpperCase() === custKey &&
          (d.status === 'DISPATCHED' || d.status === 'COMPLETED') &&
          ((d.productName || '').toUpperCase().includes(itemKey.slice(0, 12)) ||
            (d.itemsJson || '').toUpperCase().includes(itemKey.slice(0, 12)))
      )
      .reduce((s, d) => s + Number(d.totalQty || 0), 0);

    rows.push({
      customerName: displayCust,
      itemName: displayItem,
      uom: grnList[0]?.uom || 'NOS',
      receivedQty,
      wipIssuedQty,
      dispatchedQty,
      rejectedQty,
      netBalanceQty: Math.max(0, receivedQty - dispatchedQty - rejectedQty),
      latestHeatNo: grnList[grnList.length - 1]?.heatBatchNo || '',
    });
  });

  return rows.sort((a, b) => b.netBalanceQty - a.netBalanceQty);
}

// -------------------------------------------------------------------------
// EN 10204 3.1 MATERIAL GRADE PRESETS & SEQUENTIAL SERIAL BUILDER
// -------------------------------------------------------------------------
export function materialGradeMtcPreset(grade: string) {
  const g = (grade || '').toUpperCase();
  if (g.includes('316') || g.includes('CF8M')) {
    return {
      chemical: 'C:0.04% Mn:1.42% Si:0.52% Cr:16.90% Ni:10.60% Mo:2.15% P:0.024% S:0.012%',
      mechanical: 'UTS:565 MPa | YS:255 MPa | Elong:42% | Hardness:156 HBW | PMI:316L OK',
      shellBar: 207,
      seatBar: 152,
    };
  }
  if (g.includes('304') || g.includes('CF8')) {
    return {
      chemical: 'C:0.05% Mn:1.38% Si:0.48% Cr:18.45% Ni:8.40% P:0.025% S:0.014%',
      mechanical: 'UTS:578 MPa | YS:260 MPa | Elong:45% | Hardness:158 HBW | PMI:304 OK',
      shellBar: 207,
      seatBar: 152,
    };
  }
  if (g.includes('F11') || g.includes('WC6')) {
    return {
      chemical: 'C:0.14% Mn:0.58% Si:0.62% Cr:1.25% Mo:0.52% P:0.018% S:0.014%',
      mechanical: 'UTS:540 MPa | YS:310 MPa | Elong:26% | Hardness:172 HBW | PWHT:OK',
      shellBar: 215,
      seatBar: 158,
    };
  }
  if (g.includes('F22') || g.includes('WC9')) {
    return {
      chemical: 'C:0.12% Mn:0.48% Si:0.35% Cr:2.24% Mo:0.98% P:0.016% S:0.012%',
      mechanical: 'UTS:560 MPa | YS:320 MPa | Elong:25% | Hardness:178 HBW | PWHT:OK',
      shellBar: 215,
      seatBar: 158,
    };
  }
  if (g.includes('WCB')) {
    return {
      chemical: 'C:0.23% Mn:0.86% Si:0.41% P:0.019% S:0.016%',
      mechanical: 'UTS:525 MPa | YS:290 MPa | Elong:27% | Hardness:164 HBW',
      shellBar: 31,
      seatBar: 22,
    };
  }
  return {
    chemical: 'C:0.21% Mn:1.08% Si:0.25% P:0.018% S:0.014% CE:0.39',
    mechanical: 'UTS:535 MPa | YS:298 MPa | Elong:29% | Hardness:162 HBW | Normalised',
    shellBar: 207,
    seatBar: 152,
  };
}

export function buildSequentialSerialsForPrc(
  prc: PrcRecord,
  existingSerials: ValveSerialRecord[],
  count: number,
  fy: string,
  bodyHeatNo: string,
  bonnetHeatNo: string,
  trimHeatNo: string,
  materialGrade: string,
  inspectorName: string
): Omit<ValveSerialRecord, 'id' | 'memberUids' | 'createdBy'>[] {
  const safeCount = Math.min(200, Math.max(1, count));
  const prcToken = (prc.prcNo.split('/').pop() || 'PRC').replace(/[^A-Za-z0-9]/g, '') || 'PRC';
  const prefix = `GVPL/${fy}/PRC${prcToken}-`;
  let maxSeq = 0;
  existingSerials.forEach((s) => {
    if (s.serialNo.toUpperCase().startsWith(prefix.toUpperCase())) {
      const n = parseInt(s.serialNo.split('-').pop() || '0', 10);
      if (!Number.isNaN(n) && n > maxSeq) maxSeq = n;
    }
  });
  const preset = materialGradeMtcPreset(materialGrade);
  const today = formatDmy(new Date());
  const mtcNo = `MTC/${fy}/PRC${prcToken}`;
  const out: Omit<ValveSerialRecord, 'id' | 'memberUids' | 'createdBy'>[] = [];
  for (let i = 1; i <= safeCount; i++) {
    out.push({
      serialNo: `${prefix}${String(maxSeq + i).padStart(3, '0')}`,
      prcNo: prc.prcNo,
      soNo: prc.soNo || '',
      customerName: prc.customerName || '',
      productName: prc.productName,
      valveType: prc.valveCategory || 'FORGED',
      sizeRating: prc.productName.split(' ').slice(0, 3).join(' '),
      materialGrade: materialGrade || 'ASTM A105',
      bodyHeatNo: bodyHeatNo || prc.heatNo || prc.batchNo || '',
      bonnetHeatNo: bonnetHeatNo || prc.heatNo || prc.batchNo || '',
      trimHeatNo: trimHeatNo || 'F6A-STD',
      chemicalSpec: preset.chemical,
      mechanicalSpec: preset.mechanical,
      shellTestBar: preset.shellBar,
      seatTestBar: preset.seatBar,
      airTestBar: 6,
      holdTimeSec: 60,
      hydroResult: 'PENDING',
      ndtStatus: 'PENDING',
      finalResult: 'PENDING',
      mtcNo,
      mtcDate: today,
      packingNo: '',
      dcNo: '',
      invoiceNo: '',
      inspectorName: inspectorName || 'QA Engineer',
      remark: '',
    });
  }
  return out;
}

// -------------------------------------------------------------------------
// HR MONTHLY PAYROLL & OPERATOR EFFICIENCY
// -------------------------------------------------------------------------
export interface MonthlyPayrollRow {
  empCode: string;
  employeeName: string;
  department: string;
  designation: string;
  presentDays: number;
  halfDays: number;
  lateDays: number;
  absentDays: number;
  overtimeHours: number;
  dailyRate: number;
  basicPay: number;
  overtimePay: number;
  netPayable: number;
}

export function computeMonthlyPayroll(
  monthMmYyyy: string,
  employees: EmployeeRecord[],
  attendance: ShiftAttendanceRecord[],
  defaultDailyRate = 750
): MonthlyPayrollRow[] {
  const filtered = attendance.filter((a) => !monthMmYyyy || a.attendanceDate.includes(monthMmYyyy));
  const byCode = new Map<string, ShiftAttendanceRecord[]>();
  filtered.forEach((a) => {
    const k = a.empCode.trim().toUpperCase();
    const list = byCode.get(k) || [];
    list.push(a);
    byCode.set(k, list);
  });

  const known = new Set<string>();
  const rows: MonthlyPayrollRow[] = [];

  employees
    .filter((e) => e.active)
    .forEach((e) => {
      const code = e.empCode.trim().toUpperCase();
      known.add(code);
      const logs = byCode.get(code) || [];
      const presentDays = logs.filter((l) => ['PRESENT', 'OVERTIME', 'LATE'].includes(l.status)).length;
      const halfDays = logs.filter((l) => l.status === 'HALF_DAY').length;
      const lateDays = logs.filter((l) => l.status === 'LATE').length;
      const absentDays = logs.filter((l) => l.status === 'ABSENT').length;
      const overtimeHours = logs.reduce((s, l) => s + Number(l.overtimeHours || 0), 0);
      const rate = /manager|director/i.test(e.designation)
        ? 1600
        : /engineer|supervisor/i.test(e.designation)
          ? 1150
          : defaultDailyRate;
      const basicPay = (presentDays + halfDays * 0.5) * rate;
      const overtimePay = overtimeHours * (rate / 8) * 1.5;
      rows.push({
        empCode: e.empCode,
        employeeName: e.name,
        department: e.department,
        designation: e.designation,
        presentDays,
        halfDays,
        lateDays,
        absentDays,
        overtimeHours,
        dailyRate: rate,
        basicPay,
        overtimePay,
        netPayable: basicPay + overtimePay,
      });
    });

  byCode.forEach((logs, code) => {
    if (!code || known.has(code)) return;
    const first = logs[0];
    const presentDays = logs.filter((l) => ['PRESENT', 'OVERTIME', 'LATE'].includes(l.status)).length;
    const halfDays = logs.filter((l) => l.status === 'HALF_DAY').length;
    const lateDays = logs.filter((l) => l.status === 'LATE').length;
    const absentDays = logs.filter((l) => l.status === 'ABSENT').length;
    const overtimeHours = logs.reduce((s, l) => s + Number(l.overtimeHours || 0), 0);
    const basicPay = (presentDays + halfDays * 0.5) * defaultDailyRate;
    const overtimePay = overtimeHours * (defaultDailyRate / 8) * 1.5;
    rows.push({
      empCode: first.empCode,
      employeeName: first.employeeName,
      department: first.department,
      designation: 'Operator',
      presentDays,
      halfDays,
      lateDays,
      absentDays,
      overtimeHours,
      dailyRate: defaultDailyRate,
      basicPay,
      overtimePay,
      netPayable: basicPay + overtimePay,
    });
  });

  return rows.sort((a, b) => b.netPayable - a.netPayable);
}

export interface OperatorEfficiencyRow {
  operatorName: string;
  logCount: number;
  totalProduced: number;
  acceptedQty: number;
  rejectedQty: number;
  rejectionPct: number;
  qualityYieldPct: number;
  primaryMachine: string;
}

export function computeOperatorEfficiency(processLogs: ProcessLogRecord[]): OperatorEfficiencyRow[] {
  const byOp = new Map<string, ProcessLogRecord[]>();
  processLogs
    .filter((l) => l.operatorName && l.operatorName.trim())
    .forEach((l) => {
      const op = l.operatorName.trim();
      const list = byOp.get(op) || [];
      list.push(l);
      byOp.set(op, list);
    });

  const out: OperatorEfficiencyRow[] = [];
  byOp.forEach((logs, operatorName) => {
    const acceptedQty = logs.reduce((s, l) => s + Number(l.acceptedQty || 0), 0);
    const rejectedQty = logs.reduce((s, l) => s + Number(l.rejectedQty || 0), 0);
    const totalProduced = acceptedQty + rejectedQty;
    const machineFreq = new Map<string, number>();
    logs.forEach((l) => {
      if (l.machineName) machineFreq.set(l.machineName, (machineFreq.get(l.machineName) || 0) + 1);
    });
    let primaryMachine = '-';
    let best = 0;
    machineFreq.forEach((c, m) => {
      if (c > best) {
        best = c;
        primaryMachine = m;
      }
    });
    out.push({
      operatorName,
      logCount: logs.length,
      totalProduced,
      acceptedQty,
      rejectedQty,
      rejectionPct: totalProduced > 0 ? (rejectedQty / totalProduced) * 100 : 0,
      qualityYieldPct: totalProduced > 0 ? (acceptedQty / totalProduced) * 100 : 100,
      primaryMachine,
    });
  });
  return out.sort((a, b) => b.acceptedQty - a.acceptedQty);
}

// -------------------------------------------------------------------------
// 1-CLICK WHATSAPP / EMAIL / FILE DOWNLOAD HELPERS
// -------------------------------------------------------------------------
export function openWhatsAppShare(phoneRaw: string | undefined, message: string): void {
  const digits = String(phoneRaw || '').replace(/\D+/g, '');
  const normalized = digits.length === 10 ? `91${digits}` : digits.length > 10 ? digits : '';
  const url = normalized
    ? `https://wa.me/${normalized}?text=${encodeURIComponent(message)}`
    : `https://wa.me/?text=${encodeURIComponent(message)}`;
  window.open(url, '_blank', 'noopener,noreferrer');
}

export function openEmailShare(email: string | undefined, subject: string, body: string): void {
  const to = encodeURIComponent((email || '').trim());
  const url = `mailto:${to}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
  window.open(url, '_blank');
}

export function downloadTextFile(filename: string, content: string, mimeType: string): void {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}
