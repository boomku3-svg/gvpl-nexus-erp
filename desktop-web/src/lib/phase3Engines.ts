import type {
  BomDefinitionRecord,
  CapaRecord,
  CompanyInfo,
  ConfigMasterRecord,
  DispatchRecord,
  ErpDestination,
  FactoryExpenseRecord,
  FinanceVoucherRecord,
  ItemRecord,
  MachineDowntimeRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  StoreTxnRecord,
  ValveSerialRecord,
} from '../types/erp';
import { parseVoucherLines } from './enterpriseEngines';
import { sanitizeImageDataUrl } from './printSanitizer';

export interface BomLine {
  partCode: string;
  partName: string;
  componentType: 'RAW_MATERIAL' | 'SEMI_FINISH' | 'CONSUMABLE' | 'PACKING_MATERIAL';
  materialGrade: string;
  qtyPerValve: number;
  uom: string;
  unitCost: number;
  stageUsed: string;
  remark: string;
  childBomId?: string;
  scrapAllowancePct?: number;
  unitWeightKg?: number;
  weightUom?: string;
}

export interface BomExplosionRow {
  line: BomLine;
  requiredQty: number;
  availableStock: number;
  shortageQty: number;
  matchedItemId: string;
}

export interface ExportCrateLine {
  crateNo: string;
  dimensionsCm: string;
  valveSummary: string;
  qty: number;
  netWeightKg: number;
  grossWeightKg: number;
  cbm: number;
}

export interface VendorScorecard {
  vendorName: string;
  partyType: string;
  gstin: string;
  isActive: boolean;
  totalOrders: number;
  completedOrders: number;
  onTimePct: number;
  qcInspectedQty: number;
  qcAcceptedQty: number;
  qcAcceptPct: number;
  compositeScore: number;
  grade: 'A' | 'B' | 'C';
}

export interface MachineOeeRow {
  machineName: string;
  department: string;
  plannedMin: number;
  downtimeMin: number;
  availabilityPct: number;
  producedQty: number;
  rejectedQty: number;
  performancePct: number;
  qualityPct: number;
  oeePct: number;
  spareCostTotal: number;
  breakdownCount: number;
}

export interface MonthlyFinanceBar {
  monthLabel: string;
  revenueInr: number;
  expenseAndPurchaseInr: number;
}

export interface MdAnalyticsSnapshot {
  monthlySeries: MonthlyFinanceBar[];
  topRejections: Array<{ label: string; value: number }>;
  stageLoads: Array<{ label: string; value: number }>;
  totalRevenueInr: number;
  totalPurchaseInr: number;
  totalExpensesInr: number;
  grossMarginPct: number;
  exportRevenueInr: number;
  openCapaCount: number;
  avgOeePct: number;
}

export interface UniversalQrResult {
  rawCode: string;
  entityType: string;
  title: string;
  subtitle: string;
  status: string;
  details: Array<{ label: string; value: string }>;
  targetDestination: ErpDestination;
}

export interface MiracleImportPreview<T> {
  records: T[];
  skippedDuplicates: number;
  totalRowsRead: number;
  warnings: string[];
}

function csvCell(val: unknown): string {
  const s = String(val ?? '').replace(/\r?\n/g, ' ');
  return s.includes(',') || s.includes('"') ? `"${s.replace(/"/g, '""')}"` : s;
}

function fmt2(n: number): string {
  return (Number.isFinite(n) ? n : 0).toFixed(2);
}

function escHtml(s: string): string {
  return (s || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// --- 1. MIRACLE ACCOUNTING SOFTWARE (RK SOFTWARE) CSV EXPORTS ---

export function buildMiracleSalesCsv(vouchers: FinanceVoucherRecord[], company: CompanyInfo | null): string {
  const sales = vouchers.filter(
    (v) => (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') && v.status !== 'CANCELLED'
  );
  const rows: string[] = [
    'Voucher Date,Voucher No,Book Name,Party Ledger Name,GSTIN/UIN,Place of Supply,Currency,Exchange Rate,Item Name,HSN/SAC,Qty,Unit,Rate,Taxable Value,CGST %,CGST Amt,SGST %,SGST Amt,IGST %,IGST Amt,Freight/Packing,Round Off,Net Amount,E-Way Bill No,Shipping Bill / Ref,Narration',
  ];
  const companyState = company?.state || 'Gujarat';
  sales.forEach((v) => {
    const lines = parseVoucherLines(v.itemsJson);
    const isExp = Boolean(v.isExport) || v.voucherType === 'EXPORT_INVOICE';
    const bookName = isExp ? 'Export Sales Book' : 'GST Sales Book';
    const pos = isExp ? v.portOfDischarge || 'Export Outside India' : companyState;
    const fx = Number(v.exchangeRate || 1) > 0 ? Number(v.exchangeRate || 1) : 1;
    if (lines.length === 0) {
      rows.push(
        [
          v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, pos,
          v.currency || 'INR', fmt2(fx), 'Industrial Valves', '84818030',
          '1', 'NOS', fmt2(v.subTotal), fmt2(v.subTotal),
          v.cgstAmount > 0 ? '9' : '0', fmt2(v.cgstAmount),
          v.sgstAmount > 0 ? '9' : '0', fmt2(v.sgstAmount),
          v.igstAmount > 0 ? '18' : '0', fmt2(v.igstAmount),
          fmt2((v.freightAmount || 0) + (v.packingAmount || 0)), fmt2(v.roundOffAmount || 0), fmt2(v.netAmount || 0),
          v.ewayBillNo || '', v.shippingBillNo || v.refDocNo || '', v.remark || '',
        ].map(csvCell).join(',')
      );
    } else {
      lines.forEach((ln, idx) => {
        const taxable = ln.qty * ln.rate;
        const isExpWithIgst = isExp && (String(v.lutOrIgstType || '').toUpperCase() === 'IGST' || Number(v.igstAmount || 0) > 0);
        const isInter = v.gstType === 'IGST' || isExpWithIgst;
        const isExempt = v.gstType === 'EXEMPT' || (isExp && !isExpWithIgst);
        const cgstP = isInter || isExempt ? 0 : ln.gstPercent / 2;
        const sgstP = isInter || isExempt ? 0 : ln.gstPercent / 2;
        const igstP = !isInter || isExempt ? 0 : ln.gstPercent;
        rows.push(
          [
            v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, pos,
            v.currency || 'INR', fmt2(fx), ln.itemName, ln.hsnCode || '84818030',
            fmt2(ln.qty), ln.uom || 'NOS', fmt2(ln.rate), fmt2(taxable),
            fmt2(cgstP), fmt2((taxable * cgstP) / 100),
            fmt2(sgstP), fmt2((taxable * sgstP) / 100),
            fmt2(igstP), fmt2((taxable * igstP) / 100),
            idx === 0 ? fmt2((v.freightAmount || 0) + (v.packingAmount || 0)) : '0.00',
            idx === 0 ? fmt2(v.roundOffAmount || 0) : '0.00',
            idx === 0 ? fmt2(v.netAmount || 0) : '0.00',
            v.ewayBillNo || '', v.shippingBillNo || v.refDocNo || '', v.remark || '',
          ].map(csvCell).join(',')
        );
      });
    }
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiraclePurchaseCsv(vouchers: FinanceVoucherRecord[], company: CompanyInfo | null): string {
  const bills = vouchers.filter((v) => v.voucherType === 'PURCHASE_BILL' && v.status !== 'CANCELLED');
  const rows: string[] = [
    'Voucher Date,Bill No,Book Name,Supplier Ledger Name,GSTIN/UIN,Place of Supply,Item Name,HSN/SAC,Qty,Unit,Rate,Taxable Value,CGST %,CGST Amt,SGST %,SGST Amt,IGST %,IGST Amt,TDS Amt,Round Off,Net Payable,PO/Challan Ref,Narration',
  ];
  const state = company?.state || 'Gujarat';
  bills.forEach((v) => {
    const lines = parseVoucherLines(v.itemsJson);
    const bookName = (v.remark || '').toLowerCase().includes('job-work') ? 'Job-Work Purchase Book' : 'GST Purchase Book';
    if (lines.length === 0) {
      rows.push(
        [
          v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, state,
          'Raw Material / Job-Work', '73261990', '1', 'NOS', fmt2(v.subTotal), fmt2(v.subTotal),
          v.cgstAmount > 0 ? '9' : '0', fmt2(v.cgstAmount),
          v.sgstAmount > 0 ? '9' : '0', fmt2(v.sgstAmount),
          v.igstAmount > 0 ? '18' : '0', fmt2(v.igstAmount),
          fmt2(v.tdsAmount || 0), fmt2(v.roundOffAmount || 0), fmt2(v.netAmount || 0),
          v.soOrPoNo || v.refDocNo || '', v.remark || '',
        ].map(csvCell).join(',')
      );
    } else {
      lines.forEach((ln, idx) => {
        const taxable = ln.qty * ln.rate;
        const isInter = v.gstType === 'IGST';
        const isExempt = v.gstType === 'EXEMPT';
        const cgstP = isInter || isExempt ? 0 : ln.gstPercent / 2;
        const sgstP = isInter || isExempt ? 0 : ln.gstPercent / 2;
        const igstP = !isInter || isExempt ? 0 : ln.gstPercent;
        rows.push(
          [
            v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, state,
            ln.itemName, ln.hsnCode || '73261990', fmt2(ln.qty), ln.uom || 'NOS',
            fmt2(ln.rate), fmt2(taxable),
            fmt2(cgstP), fmt2((taxable * cgstP) / 100),
            fmt2(sgstP), fmt2((taxable * sgstP) / 100),
            fmt2(igstP), fmt2((taxable * igstP) / 100),
            idx === 0 ? fmt2(v.tdsAmount || 0) : '0.00',
            idx === 0 ? fmt2(v.roundOffAmount || 0) : '0.00',
            idx === 0 ? fmt2(v.netAmount || 0) : '0.00',
            v.soOrPoNo || v.refDocNo || '', v.remark || '',
          ].map(csvCell).join(',')
        );
      });
    }
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiracleReceiptPaymentCsv(vouchers: FinanceVoucherRecord[]): string {
  const list = vouchers.filter(
    (v) => ['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) && v.status !== 'CANCELLED'
  );
  const rows: string[] = [
    'Voucher Date,Voucher No,Voucher Type,Bank/Cash Book,Party Ledger Name,GSTIN,Amount,Against Ref No,Payment Mode,Cheque/UTR Ref,Narration',
  ];
  list.forEach((v) => {
    const book = (v.paymentMode || '').toLowerCase().includes('cash') ? 'Cash Book' : 'HDFC Bank Book';
    rows.push(
      [
        v.voucherDate, v.voucherNo, v.voucherType, book, v.partyName, v.partyGstin,
        fmt2(v.netAmount), v.refDocNo || '', v.paymentMode || 'NEFT/RTGS', v.paymentRef || '', v.remark || '',
      ].map(csvCell).join(',')
    );
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiracleExpensesCsv(expenses: FactoryExpenseRecord[]): string {
  const rows: string[] = [
    'Expense Date,Expense No,Expense Category,Miracle Expense Ledger,Vendor/Payee,GSTIN,Taxable Amount,GST %,GST Amount,Total Amount,ITC Eligible,Payment Mode,Ref No,Status,Narration',
  ];
  expenses.forEach((e) => {
    rows.push(
      [
        e.expenseDate, e.expenseNo, e.category, e.ledgerName || `${e.category} Expense A/c`,
        e.vendorName, e.gstin, fmt2(e.taxableAmount), fmt2(e.gstPercent), fmt2(e.gstAmount),
        fmt2(e.totalAmount), e.itcEligible ? 'YES' : 'NO', e.paymentMode, e.refNo, e.status, e.remark,
      ].map(csvCell).join(',')
    );
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiraclePartyMasterCsv(parties: PartyRecord[]): string {
  const rows: string[] = [
    'Account Name,Account Group,Party Type,Party Code,GSTIN,PAN,Registration Type,Address,City,State,Pincode,Contact Person,Mobile,Email,Credit Days,Currency',
  ];
  parties.forEach((p) => {
    const grp =
      p.partyType === 'CUSTOMER' || p.partyType === 'LEAD'
        ? 'Sundry Debtors'
        : p.partyType === 'SUPPLIER' || p.partyType === 'VENDOR'
        ? 'Sundry Creditors'
        : 'Sundry Debtors / Creditors';
    rows.push(
      [
        p.companyName, grp, p.partyType, p.partyCode, p.gstin, p.pan, p.registrationType,
        p.address, p.city, p.state, p.pincode, p.contactPerson, p.mobile, p.email, p.creditDays, p.currency,
      ].map(csvCell).join(',')
    );
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiracleItemMasterCsv(items: ItemRecord[]): string {
  const rows: string[] = [
    'Item Code,Item Name,Item Type,Category,Material Grade,HSN Code,GST %,Unit,Standard Rate,Opening Stock,Min Stock,Weight Kg',
  ];
  items.forEach((i) => {
    rows.push(
      [
        i.itemCode, i.itemName, i.itemType, i.category, i.materialGrade, i.hsnCode,
        fmt2(i.gstPercent), i.uom, fmt2(i.price), fmt2(i.stockQty), fmt2(i.minStockQty), fmt2(i.weightKg),
      ].map(csvCell).join(',')
    );
  });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiracleGstr2bItcCsv(
  vouchers: FinanceVoucherRecord[],
  expenses: FactoryExpenseRecord[],
  companyGstin = '24'
): string {
  const cleanCo = String(companyGstin || '24').trim();
  const coStateCode = /^\d{2}/.test(cleanCo) ? cleanCo.slice(0, 2) : '24';
  const rows: string[] = [
    'Source,Doc No,Doc Date,Supplier Name,GSTIN,Taxable Value,CGST,SGST,IGST,Total GST/ITC,ITC Eligible,Payment Status',
  ];
  vouchers
    .filter((v) => v.voucherType === 'PURCHASE_BILL' && v.status !== 'CANCELLED')
    .forEach((v) => {
      const totTax = (v.cgstAmount || 0) + (v.sgstAmount || 0) + (v.igstAmount || 0);
      rows.push(
        [
          'PURCHASE_BILL', v.voucherNo, v.voucherDate, v.partyName, v.partyGstin,
          fmt2(v.subTotal), fmt2(v.cgstAmount), fmt2(v.sgstAmount), fmt2(v.igstAmount),
          fmt2(totTax), (v.partyGstin || '').length >= 15 && totTax > 0 ? 'ELIGIBLE' : 'INELIGIBLE', v.status,
        ].map(csvCell).join(',')
      );
    });
  expenses
    .filter((e) => Number(e.gstAmount || 0) > 0)
    .forEach((e) => {
      const supCode = String(e.gstin || '').trim().slice(0, 2);
      const isInterState = /^\d{2}$/.test(supCode) && supCode !== coStateCode;
      const cgst = isInterState ? 0 : e.gstAmount / 2;
      const sgst = isInterState ? 0 : e.gstAmount / 2;
      const igst = isInterState ? e.gstAmount : 0;
      rows.push(
        [
          'FACTORY_EXPENSE', e.expenseNo, e.expenseDate, e.vendorName || e.category, e.gstin,
          fmt2(e.taxableAmount), fmt2(cgst), fmt2(sgst), fmt2(igst),
          fmt2(e.gstAmount), e.itcEligible && (e.gstin || '').length >= 15 ? 'ELIGIBLE' : 'INELIGIBLE', e.status,
        ].map(csvCell).join(',')
      );
    });
  return '\uFEFF' + rows.join('\n');
}

// --- 2. SMART MIRACLE CSV PARSER & IMPORTER ---

export function parseCsvRows(rawCsv: string): string[][] {
  const clean = (rawCsv || '').replace(/^\uFEFF/, '').trim();
  if (!clean) return [];
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;
  for (let i = 0; i < clean.length; i++) {
    const ch = clean[i];
    if (inQuotes) {
      if (ch === '"') {
        if (clean[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === ',') {
      row.push(field.trim());
      field = '';
    } else if (ch === '\n') {
      row.push(field.trim());
      field = '';
      if (row.some((c) => c.length > 0)) rows.push(row);
      row = [];
    } else if (ch !== '\r') {
      field += ch;
    }
  }
  row.push(field.trim());
  if (row.some((c) => c.length > 0)) rows.push(row);
  return rows;
}

function colIndex(headers: string[], ...aliases: string[]): number {
  const norm = headers.map((h) => h.toLowerCase().replace(/[^a-z0-9]/g, ''));
  for (const a of aliases) {
    const k = a.toLowerCase().replace(/[^a-z0-9]/g, '');
    const exact = norm.indexOf(k);
    if (exact >= 0) return exact;
  }
  for (const a of aliases) {
    const k = a.toLowerCase().replace(/[^a-z0-9]/g, '');
    const partial = norm.findIndex((h) => h.includes(k));
    if (partial >= 0) return partial;
  }
  return -1;
}

export function parseMiraclePartiesCsv(
  csvText: string,
  existing: PartyRecord[]
): MiracleImportPreview<Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>> {
  const rows = parseCsvRows(csvText);
  if (rows.length < 2) return { records: [], skippedDuplicates: 0, totalRowsRead: 0, warnings: ['CSV needs header + data rows.'] };
  const hdr = rows[0];
  const iName = colIndex(hdr, 'accountname', 'partyname', 'companyname', 'ledgername', 'name');
  if (iName < 0) return { records: [], skippedDuplicates: 0, totalRowsRead: rows.length - 1, warnings: ['Missing Account/Party Name column.'] };
  const iGrp = colIndex(hdr, 'accountgroup', 'partytype', 'group', 'type');
  const iGstin = colIndex(hdr, 'gstin', 'gstno', 'gstinuin');
  const iPan = colIndex(hdr, 'pan', 'panno');
  const iCity = colIndex(hdr, 'city', 'station');
  const iState = colIndex(hdr, 'state');
  const iPin = colIndex(hdr, 'pincode', 'pin');
  const iAddr = colIndex(hdr, 'address', 'add1');
  const iMob = colIndex(hdr, 'mobile', 'phone');
  const iEmail = colIndex(hdr, 'email');
  const iDays = colIndex(hdr, 'creditdays', 'days');
  const iCurr = colIndex(hdr, 'currency');

  const seen = new Set(existing.map((p) => p.companyName.trim().toLowerCase()));
  const records: Array<Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>> = [];
  let skippedDuplicates = 0;
  for (const r of rows.slice(1)) {
    const name = (r[iName] || '').trim();
    if (!name) continue;
    if (seen.has(name.toLowerCase())) {
      skippedDuplicates++;
      continue;
    }
    seen.add(name.toLowerCase());
    const grp = (r[iGrp] || '').toUpperCase();
    const partyType: PartyRecord['partyType'] =
      grp.includes('CREDITOR') || grp.includes('SUPPLIER')
        ? 'SUPPLIER'
        : grp.includes('VENDOR') || grp.includes('JOB')
        ? 'VENDOR'
        : grp.includes('LEAD')
        ? 'LEAD'
        : 'CUSTOMER';
    const gstin = (r[iGstin] || '').trim().toUpperCase().slice(0, 15);
    const pan = (r[iPan] || '').trim().toUpperCase() || (gstin.length >= 12 ? gstin.slice(2, 12) : '');
    records.push({
      partyType,
      partyCode: `MIR-${records.length + 1}`,
      companyName: name.slice(0, 180),
      salesExecutive: '',
      contactPerson: '',
      designation: '',
      mobile: (r[iMob] || '').trim(),
      whatsapp: '',
      email: (r[iEmail] || '').trim(),
      gstin,
      pan,
      creditDays: Number.parseInt(r[iDays] || '30', 10) || 30,
      registrationType: gstin ? 'Registered' : 'Unregistered',
      currency: (r[iCurr] || 'INR').trim() || 'INR',
      distanceKm: 0,
      country: 'India',
      state: (r[iState] || 'Gujarat').trim() || 'Gujarat',
      city: (r[iCity] || 'Rajkot').trim() || 'Rajkot',
      pincode: (r[iPin] || '').trim(),
      address: (r[iAddr] || '').trim(),
      extraContacts: '',
      gstDetails: '',
      vendorProcesses: '',
      active: true,
    });
  }
  return { records, skippedDuplicates, totalRowsRead: rows.length - 1, warnings: [] };
}

export function parseMiracleItemsCsv(
  csvText: string,
  existing: ItemRecord[]
): MiracleImportPreview<Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'>> {
  const rows = parseCsvRows(csvText);
  if (rows.length < 2) return { records: [], skippedDuplicates: 0, totalRowsRead: 0, warnings: ['CSV needs header + data rows.'] };
  const hdr = rows[0];
  const iName = colIndex(hdr, 'itemname', 'productname', 'name', 'description');
  if (iName < 0) return { records: [], skippedDuplicates: 0, totalRowsRead: rows.length - 1, warnings: ['Missing Item Name column.'] };
  const iCode = colIndex(hdr, 'itemcode', 'code', 'partno');
  const iType = colIndex(hdr, 'itemtype', 'type');
  const iCat = colIndex(hdr, 'category', 'group');
  const iGrade = colIndex(hdr, 'materialgrade', 'grade');
  const iHsn = colIndex(hdr, 'hsncode', 'hsn', 'hsnsac');
  const iGst = colIndex(hdr, 'gst', 'gstpercent', 'taxrate');
  const iUom = colIndex(hdr, 'unit', 'uom');
  const iRate = colIndex(hdr, 'rate', 'standardrate', 'price');
  const iStock = colIndex(hdr, 'openingstock', 'stock', 'stockqty');

  const seen = new Set(existing.map((i) => i.itemName.trim().toLowerCase()));
  const records: Array<Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'>> = [];
  let skippedDuplicates = 0;
  for (const r of rows.slice(1)) {
    const name = (r[iName] || '').trim();
    if (!name) continue;
    if (seen.has(name.toLowerCase())) {
      skippedDuplicates++;
      continue;
    }
    seen.add(name.toLowerCase());
    const t = (r[iType] || '').toUpperCase();
    const itemType: ItemRecord['itemType'] =
      t.includes('RAW') || t.includes('RM')
        ? 'RAW_MATERIAL'
        : t.includes('SEMI')
        ? 'SEMI_FINISH'
        : t.includes('CONS') || t.includes('TOOL')
        ? 'CONSUMABLE'
        : t.includes('PACK')
        ? 'PACKING_MATERIAL'
        : 'FINISH_GOODS';
    records.push({
      itemType,
      itemCode: (r[iCode] || '').trim() || `MIR-ITM-${records.length + 1}`,
      itemName: name.slice(0, 220),
      category: (r[iCat] || '').trim() || 'Miracle Import',
      groupName: '',
      materialGrade: (r[iGrade] || '').trim(),
      uom: (r[iUom] || 'NOS').trim() || 'NOS',
      hsnCode: (r[iHsn] || '84818030').trim() || '84818030',
      gstPercent: Number.parseFloat(r[iGst] || '18') || 18,
      price: Number.parseFloat(r[iRate] || '0') || 0,
      weightKg: 0,
      minStockQty: 0,
      stockQty: Number.parseFloat(r[iStock] || '0') || 0,
      wipQty: 0,
      demandQty: 0,
      poQty: 0,
      pendingQcQty: 0,
      mfgStatus: 'Regular',
      makeBrand: '',
      packingType: 'Box',
      bomSummary: '',
      remark: 'Imported from Miracle CSV',
    });
  }
  return { records, skippedDuplicates, totalRowsRead: rows.length - 1, warnings: [] };
}

export function parseMiracleVouchersCsv(
  csvText: string,
  existing: FinanceVoucherRecord[],
  defaultVoucherType: FinanceVoucherRecord['voucherType']
): MiracleImportPreview<Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'>> {
  const rows = parseCsvRows(csvText);
  if (rows.length < 2) return { records: [], skippedDuplicates: 0, totalRowsRead: 0, warnings: ['CSV needs header + data rows.'] };
  const hdr = rows[0];
  const iNo = colIndex(hdr, 'voucherno', 'billno', 'invoiceno', 'docno');
  const iParty = colIndex(hdr, 'partyledgername', 'supplierledgername', 'partyname', 'accountname');
  if (iNo < 0 || iParty < 0) {
    return { records: [], skippedDuplicates: 0, totalRowsRead: rows.length - 1, warnings: ['Missing Voucher/Bill No or Party Ledger Name column.'] };
  }
  const iDate = colIndex(hdr, 'voucherdate', 'date', 'billdate');
  const iGstin = colIndex(hdr, 'gstinuin', 'gstin');
  const iSub = colIndex(hdr, 'taxablevalue', 'subtotal', 'basicamount');
  const iCgst = colIndex(hdr, 'cgstamt', 'cgstamount', 'cgst');
  const iSgst = colIndex(hdr, 'sgstamt', 'sgstamount', 'sgst');
  const iIgst = colIndex(hdr, 'igstamt', 'igstamount', 'igst');
  const iNet = colIndex(hdr, 'netamount', 'netpayable', 'totalamount', 'amount');
  const iEway = colIndex(hdr, 'ewaybillno', 'eway');
  const iNarr = colIndex(hdr, 'narration', 'remark');
  const iBook = colIndex(hdr, 'bookname', 'vouchertype');

  const seen = new Set(existing.map((v) => v.voucherNo.trim().toLowerCase()));
  const d = new Date();
  const today = `${String(d.getDate()).padStart(2, '0')}-${String(d.getMonth() + 1).padStart(2, '0')}-${d.getFullYear()}`;
  const records: Array<Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'>> = [];
  let skippedDuplicates = 0;

  for (const r of rows.slice(1)) {
    const voucherNo = (r[iNo] || '').trim();
    const partyName = (r[iParty] || '').trim();
    if (!voucherNo || !partyName) continue;
    if (seen.has(voucherNo.toLowerCase())) {
      skippedDuplicates++;
      continue;
    }
    seen.add(voucherNo.toLowerCase());
    const sub = Number.parseFloat(r[iSub] || '0') || 0;
    const cgst = Number.parseFloat(r[iCgst] || '0') || 0;
    const sgst = Number.parseFloat(r[iSgst] || '0') || 0;
    const igst = Number.parseFloat(r[iIgst] || '0') || 0;
    const netRaw = Number.parseFloat(r[iNet] || '0') || 0;
    const net = netRaw > 0 ? netRaw : sub + cgst + sgst + igst;
    const book = (r[iBook] || '').toUpperCase();
    const voucherType: FinanceVoucherRecord['voucherType'] =
      book.includes('EXPORT')
        ? 'EXPORT_INVOICE'
        : book.includes('PURCHASE')
        ? 'PURCHASE_BILL'
        : book.includes('RECEIPT')
        ? 'RECEIPT'
        : book.includes('PAYMENT')
        ? 'PAYMENT'
        : book.includes('SALES')
        ? 'SALES_INVOICE'
        : defaultVoucherType;
    const settled = voucherType === 'RECEIPT' || voucherType === 'PAYMENT';
    records.push({
      voucherType,
      voucherNo: voucherNo.slice(0, 60),
      voucherDate: (r[iDate] || '').trim() || today,
      dueDate: '',
      partyName: partyName.slice(0, 180),
      partyGstin: (r[iGstin] || '').trim().toUpperCase().slice(0, 32),
      partyType: voucherType === 'PURCHASE_BILL' || voucherType === 'PAYMENT' ? 'SUPPLIER' : 'CUSTOMER',
      gstType: igst > 0 ? 'IGST' : cgst > 0 || sgst > 0 ? 'CGST_SGST' : 'EXEMPT',
      refDocNo: '',
      soOrPoNo: '',
      ewayBillNo: (r[iEway] || '').trim().slice(0, 40),
      vehicleNo: '',
      transportName: '',
      itemsJson: '[]',
      subTotal: sub > 0 ? sub : net,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: cgst,
      sgstAmount: sgst,
      igstAmount: igst,
      tcsAmount: 0,
      tdsAmount: 0,
      roundOffAmount: 0,
      netAmount: net,
      paidAmount: settled ? net : 0,
      balanceAmount: settled ? 0 : net,
      paymentMode: settled ? 'NEFT / RTGS' : '',
      paymentRef: '',
      isExport: voucherType === 'EXPORT_INVOICE',
      currency: voucherType === 'EXPORT_INVOICE' ? 'USD' : 'INR',
      exchangeRate: voucherType === 'EXPORT_INVOICE' ? 84 : 1,
      incoterms: '',
      portOfLoading: '',
      portOfDischarge: '',
      shippingBillNo: '',
      lutOrIgstType: '',
      packingCratesJson: '[]',
      status: settled ? 'PAID' : 'UNPAID',
      remark: ((r[iNarr] || '').trim() || 'Imported from Miracle CSV').slice(0, 600),
    });
  }
  return { records, skippedDuplicates, totalRowsRead: rows.length - 1, warnings: [] };
}

// --- 3. BOM PARSER & EXPLOSION ---

export function parseBomLines(json?: string): BomLine[] {
  if (!json) return [];
  try {
    const arr = JSON.parse(json);
    if (!Array.isArray(arr)) return [];
    return arr
      .map((o) => ({
        partCode: String(o?.partCode || ''),
        partName: String(o?.partName || ''),
        componentType: (o?.componentType || 'RAW_MATERIAL') as BomLine['componentType'],
        materialGrade: String(o?.materialGrade || ''),
        qtyPerValve: Number(o?.qtyPerValve || 1) || 1,
        uom: String(o?.uom || 'NOS'),
        unitCost: Number(o?.unitCost || 0) || 0,
        stageUsed: String(o?.stageUsed || 'Cutting'),
        remark: String(o?.remark || ''),
        childBomId: o?.childBomId ? String(o.childBomId) : '',
        scrapAllowancePct:
          Number.isFinite(Number(o?.scrapAllowancePct)) && o?.scrapAllowancePct !== undefined
            ? Number(o.scrapAllowancePct)
            : 0,
        unitWeightKg:
          Number.isFinite(Number(o?.unitWeightKg)) && o?.unitWeightKg !== undefined
            ? Number(o.unitWeightKg)
            : 0,
        weightUom: String(o?.weightUom || 'KG').trim().toUpperCase() || 'KG',
      }))
      .filter((l) => l.partName.trim().length > 0);
  } catch {
    return [];
  }
}

export function serializeBomLines(lines: BomLine[]): string {
  return JSON.stringify(
    lines
      .filter((l) => l.partName.trim().length > 0)
      .map((l) => {
        const out: Record<string, unknown> = {
          partCode: l.partCode,
          partName: l.partName,
          componentType: l.componentType,
          materialGrade: l.materialGrade,
          qtyPerValve: l.qtyPerValve,
          uom: l.uom,
          unitCost: l.unitCost,
          stageUsed: l.stageUsed,
          remark: l.remark,
        };
        if (l.childBomId) out.childBomId = l.childBomId;
        if (Number.isFinite(Number(l.scrapAllowancePct)) && Number(l.scrapAllowancePct || 0) !== 0) {
          out.scrapAllowancePct = Number(l.scrapAllowancePct);
        }
        if (Number.isFinite(Number(l.unitWeightKg)) && Number(l.unitWeightKg || 0) !== 0) {
          out.unitWeightKg = Number(l.unitWeightKg);
        }
        if (l.weightUom && l.weightUom.trim().toUpperCase() !== 'KG') {
          out.weightUom = l.weightUom.trim().toUpperCase();
        }
        return out;
      })
  );
}

export function explodeBomForPrc(bom: BomDefinitionRecord, prcQty: number, items: ItemRecord[]): BomExplosionRow[] {
  const mult = Math.max(1, Number(prcQty) || 1);
  return parseBomLines(bom.bomLinesJson)
    .map((line) => {
      const req = line.qtyPerValve * mult;
      const match = items.find(
        (i) =>
          i.itemName.trim().toLowerCase() === line.partName.trim().toLowerCase() ||
          (line.partCode && i.itemCode.trim().toLowerCase() === line.partCode.trim().toLowerCase())
      );
      if (match?.itemType === 'FINISH_GOODS' || String(line.componentType || '').toUpperCase() === 'FINISH_GOODS') {
        return null;
      }
      const avail = Number(match?.stockQty || 0);
      return {
        line,
        requiredQty: req,
        availableStock: avail,
        shortageQty: Math.max(0, req - avail),
        matchedItemId: match?.id || '',
      };
    })
    .filter((row): row is BomExplosionRow => row !== null);
}

// --- 4. EXPORT CRATE PACKING LIST PARSER ---

export function parseExportCrates(json?: string): ExportCrateLine[] {
  if (!json) return [];
  const cleanJson = json
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith('@INVGOV::'))
    .join('\n')
    .trim();
  if (!cleanJson) return [];
  try {
    const arr = JSON.parse(cleanJson);
    if (!Array.isArray(arr)) return [];
    return arr.map((o, idx) => ({
      crateNo: String(o?.crateNo || `CRATE-${idx + 1}`),
      dimensionsCm: String(o?.dimensionsCm || '120x100x90 cm'),
      valveSummary: String(o?.valveSummary || ''),
      qty: Number(o?.qty || 1) || 1,
      netWeightKg: Number(o?.netWeightKg || 0) || 0,
      grossWeightKg: Number(o?.grossWeightKg || 0) || 0,
      cbm: Number(o?.cbm || 0) || 0,
    }));
  } catch {
    return [];
  }
}

export function serializeExportCrates(crates: ExportCrateLine[]): string {
  return JSON.stringify(crates);
}

// --- 5. AVL SUPPLIER QUALITY SCORECARD ---

export function computeVendorScorecards(
  parties: PartyRecord[],
  purchaseDocs: PurchaseDocRecord[],
  qcRecords: QcRecord[],
  outsourceChallans: OutsourceChallanRecord[]
): VendorScorecard[] {
  const map = new Map<string, { displayName: string; party: PartyRecord | null }>();
  const registerVendor = (rawName: string, party: PartyRecord | null) => {
    const trimmed = (rawName || '').trim();
    if (!trimmed) return;
    const key = trimmed.toLowerCase();
    const existing = map.get(key);
    if (!existing) {
      map.set(key, { displayName: party?.companyName?.trim() || trimmed, party });
    } else if (!existing.party && party) {
      map.set(key, { displayName: party.companyName?.trim() || existing.displayName, party });
    }
  };

  parties
    .filter((p) => ['SUPPLIER', 'VENDOR', 'BOTH'].includes(p.partyType))
    .forEach((p) => registerVendor(p.companyName, p));
  purchaseDocs
    .filter((d) => d.docType === 'PO' && d.partyName)
    .forEach((d) => registerVendor(d.partyName, null));
  outsourceChallans
    .filter((c) => c.vendorName)
    .forEach((c) => registerVendor(c.vendorName, null));

  const out: VendorScorecard[] = [];
  map.forEach(({ displayName, party }, low) => {
    const pos = purchaseDocs.filter((p) => p.docType === 'PO' && (p.partyName || '').trim().toLowerCase() === low);
    const vcs = outsourceChallans.filter((c) => (c.vendorName || '').trim().toLowerCase() === low);
    const totalOrders = pos.length + vcs.length;
    const completedOrders =
      pos.filter((p) => p.status === 'COMPLETED' || Number(p.pendingQty || 0) <= 0).length +
      vcs.filter((c) => c.status === 'COMPLETED' || Number(c.pendingQty || 0) <= 0).length;
    const onTimePct = totalOrders > 0 ? (completedOrders / totalOrders) * 100 : 100;

    const qcs = qcRecords.filter((q) => (q.partyName || '').trim().toLowerCase() === low);
    const qcInsp =
      qcs.reduce((s, q) => s + Number(q.inspectedQty || 0), 0) +
      vcs.reduce((s, c) => s + Number(c.okQty || 0) + Number(c.rejQty || 0), 0);
    const qcAcc =
      qcs.reduce((s, q) => s + Number(q.acceptedQty || 0), 0) +
      vcs.reduce((s, c) => s + Number(c.okQty || 0), 0);
    const qcAcceptPct = qcInsp > 0 ? (qcAcc / qcInsp) * 100 : 100;
    const compositeScore = Math.min(100, Math.max(0, onTimePct * 0.4 + qcAcceptPct * 0.6));
    const grade: 'A' | 'B' | 'C' = compositeScore >= 85 ? 'A' : compositeScore >= 70 ? 'B' : 'C';
    out.push({
      vendorName: displayName,
      partyType: party?.partyType || (vcs.length > 0 && pos.length === 0 ? 'VENDOR' : 'SUPPLIER'),
      gstin: party?.gstin || '',
      isActive: party ? party.active !== false : true,
      totalOrders,
      completedOrders,
      onTimePct: Math.min(100, Math.max(0, onTimePct)),
      qcInspectedQty: qcInsp,
      qcAcceptedQty: qcAcc,
      qcAcceptPct: Math.min(100, Math.max(0, qcAcceptPct)),
      compositeScore,
      grade,
    });
  });

  return out.sort((a, b) => Number(b.totalOrders > 0) - Number(a.totalOrders > 0) || b.compositeScore - a.compositeScore);
}

// --- 6. MACHINE OEE % ENGINE ---

export function computeMachineOee(
  configMasters: ConfigMasterRecord[],
  machineDowntime: MachineDowntimeRecord[],
  processLogs: ProcessLogRecord[]
): MachineOeeRow[] {
  const machines = new Map<string, string>();
  configMasters
    .filter((m) => m.masterType === 'MACHINE' && m.name)
    .forEach((m) => machines.set(m.name.trim(), m.category || 'Machining'));
  machineDowntime
    .filter((d) => d.machineName)
    .forEach((d) => {
      if (!machines.has(d.machineName.trim())) machines.set(d.machineName.trim(), d.department || 'Machining');
    });
  processLogs
    .filter((l) => l.machineName)
    .forEach((l) => {
      if (!machines.has(l.machineName.trim())) machines.set(l.machineName.trim(), 'Production');
    });

  const plannedMin = 12480;
  const rows: MachineOeeRow[] = [];
  machines.forEach((dept, name) => {
    const low = name.toLowerCase();
    const bds = machineDowntime.filter((d) => (d.machineName || '').trim().toLowerCase() === low && d.recordType !== 'PM_PLAN');
    const downtimeMin = Math.min(plannedMin, bds.reduce((s, d) => s + Number(d.downtimeMinutes || 0), 0));
    const availabilityPct = ((plannedMin - downtimeMin) / plannedMin) * 100;
    const logs = processLogs.filter((l) => (l.machineName || '').trim().toLowerCase() === low);
    const acc = logs.reduce((s, l) => s + Number(l.acceptedQty || 0), 0);
    const rej = logs.reduce((s, l) => s + Number(l.rejectedQty || 0), 0);
    const producedQty = acc + rej;
    const qualityPct = producedQty > 0 ? (acc / producedQty) * 100 : 100;
    const performancePct = producedQty > 0 ? Math.min(100, 82 + Math.min(16, producedQty / 20)) : downtimeMin > 0 ? 80 : 92;
    const oeePct = (availabilityPct / 100) * (performancePct / 100) * (qualityPct / 100) * 100;
    rows.push({
      machineName: name,
      department: dept,
      plannedMin,
      downtimeMin,
      availabilityPct,
      producedQty,
      rejectedQty: rej,
      performancePct,
      qualityPct,
      oeePct,
      spareCostTotal: bds.reduce((s, d) => s + Number(d.spareCostTotal || 0), 0),
      breakdownCount: bds.length,
    });
  });
  return rows.sort((a, b) => b.oeePct - a.oeePct);
}

// --- 7. EXECUTIVE MD ANALYTICS AGGREGATOR ---

function parseMonthKey(dateStr: string): string {
  const parts = (dateStr || '').trim().split(/[-/]/);
  if (parts.length === 3) {
    if (parts[0].length === 4) return `${parts[0]}-${parts[1].padStart(2, '0')}`;
    if (parts[2].length === 4) return `${parts[2]}-${parts[1].padStart(2, '0')}`;
  }
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

export function buildMdAnalytics(
  vouchers: FinanceVoucherRecord[],
  expenses: FactoryExpenseRecord[],
  prcs: PrcRecord[],
  qcRecords: QcRecord[],
  processLogs: ProcessLogRecord[],
  capas: CapaRecord[],
  oeeRows: MachineOeeRow[]
): MdAnalyticsSnapshot {
  const months: Array<{ key: string; label: string }> = [];
  const monthNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const now = new Date();
  for (let i = 5; i >= 0; i--) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
    months.push({ key, label: `${monthNames[d.getMonth()]} ${String(d.getFullYear()).slice(2)}` });
  }

  const revByM = new Map<string, number>();
  const costByM = new Map<string, number>();
  let totalRevenueInr = 0;
  let exportRevenueInr = 0;
  let totalPurchaseInr = 0;

  vouchers
    .filter((v) => v.status !== 'CANCELLED')
    .forEach((v) => {
      const mk = parseMonthKey(v.voucherDate);
      const fx = v.isExport && Number(v.exchangeRate || 1) > 1 ? Number(v.exchangeRate) : 1;
      const inrVal = Number(v.netAmount || 0) * fx;
      if (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') {
        totalRevenueInr += inrVal;
        if (v.isExport || v.voucherType === 'EXPORT_INVOICE') exportRevenueInr += inrVal;
        revByM.set(mk, (revByM.get(mk) || 0) + inrVal);
      } else if (v.voucherType === 'PURCHASE_BILL') {
        totalPurchaseInr += inrVal;
        costByM.set(mk, (costByM.get(mk) || 0) + inrVal);
      }
    });

  let totalExpensesInr = 0;
  expenses.forEach((e) => {
    const amt = Number(e.totalAmount || 0);
    totalExpensesInr += amt;
    const mk = parseMonthKey(e.expenseDate);
    costByM.set(mk, (costByM.get(mk) || 0) + amt);
  });

  const monthlySeries = months.map((m) => ({
    monthLabel: m.label,
    revenueInr: revByM.get(m.key) || 0,
    expenseAndPurchaseInr: costByM.get(m.key) || 0,
  }));

  const rejMap = new Map<string, number>();
  processLogs
    .filter((l) => Number(l.rejectedQty || 0) > 0)
    .forEach((l) => {
      const k = l.reasonText || l.reasonCode || l.stageName || 'Machining Defect';
      rejMap.set(k, (rejMap.get(k) || 0) + Number(l.rejectedQty || 0));
    });
  qcRecords
    .filter((q) => Number(q.rejectedQty || 0) > 0)
    .forEach((q) => {
      const k = q.testMethod || q.qcModule || 'QC Rejection';
      rejMap.set(k, (rejMap.get(k) || 0) + Number(q.rejectedQty || 0));
    });
  const topRejections = Array.from(rejMap.entries())
    .sort((a, b) => b[1] - a[1])
    .slice(0, 5)
    .map(([label, value]) => ({ label, value }));

  const stageMap = new Map<string, number>();
  prcs
    .filter((p) => p.status === 'PLANNING' || p.status === 'IN_PROGRESS' || p.status === 'ON_HOLD')
    .forEach((p) => {
      const st = p.currentStage || 'Cutting';
      stageMap.set(st, (stageMap.get(st) || 0) + Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0)));
    });
  const stageLoads = Array.from(stageMap.entries())
    .sort((a, b) => b[1] - a[1])
    .slice(0, 6)
    .map(([label, value]) => ({ label, value }));

  const grossMarginPct =
    totalRevenueInr > 0 ? ((totalRevenueInr - (totalPurchaseInr + totalExpensesInr)) / totalRevenueInr) * 100 : 0;
  const avgOeePct = oeeRows.length > 0 ? oeeRows.reduce((s, r) => s + r.oeePct, 0) / oeeRows.length : 0;

  return {
    monthlySeries,
    topRejections,
    stageLoads,
    totalRevenueInr,
    totalPurchaseInr,
    totalExpensesInr,
    grossMarginPct,
    exportRevenueInr,
    openCapaCount: capas.filter((c) => c.status !== 'CLOSED').length,
    avgOeePct,
  };
}

// --- 8. UNIVERSAL THERMAL QR / BARCODE LOOKUP RESOLVER ---

export function resolveUniversalQr(
  rawCode: string,
  storeTxns: StoreTxnRecord[],
  prcs: PrcRecord[],
  valveSerials: ValveSerialRecord[],
  dispatches: DispatchRecord[],
  items: ItemRecord[],
  vouchers: FinanceVoucherRecord[]
): UniversalQrResult | null {
  const code = (rawCode || '').trim();
  if (!code) return null;
  let candidateCode = code;
  let candidateBatch = '';
  let candidateItem = '';
  let candidateRack = '';
  if (code.startsWith('{') && code.endsWith('}')) {
    try {
      const parsed = JSON.parse(code) as Record<string, unknown>;
      candidateCode = String(parsed.docNo || parsed.prcNo || parsed.serialNo || parsed.challanNo || code).trim();
      candidateBatch = String(parsed.heatBatchNo || parsed.heatNo || parsed.batchNo || '').trim();
      candidateItem = String(parsed.itemName || parsed.productName || '').trim();
      candidateRack = String(parsed.rack || parsed.location || '').trim();
    } catch {
      // fall through
    }
  } else if (code.toUpperCase().startsWith('GVPL|') || code.toUpperCase().startsWith('GVPL-GRN|')) {
    const parts = code.split('|');
    candidateCode = (parts[1] || code).trim();
    const rawHeat = (parts[2] || '').trim();
    candidateBatch = rawHeat === '-' || rawHeat.toUpperCase() === 'NA' ? '' : rawHeat;
    candidateItem = (parts[3] || '').trim();
    candidateRack = (parts[5] || '').trim();
  } else if (code.toUpperCase().startsWith('BIN:') || code.toUpperCase().startsWith('RACK:')) {
    candidateRack = code.slice(code.indexOf(':') + 1).trim();
    candidateCode = candidateRack;
  }
  const q = candidateCode.toUpperCase();
  const qBatch = candidateBatch.toUpperCase();
  const qItem = candidateItem.toUpperCase();
  const qRack = candidateRack.toUpperCase();

  const serial = valveSerials.find((s) => s.serialNo.toUpperCase() === q || (s.mtcNo && s.mtcNo.toUpperCase() === q));
  if (serial) {
    return {
      rawCode: code,
      entityType: 'VALVE SERIAL / EN 10204 3.1 MTC',
      title: serial.serialNo,
      subtitle: `${serial.productName} (${serial.sizeRating || serial.valveType})`,
      status: `Hydro: ${serial.hydroResult} | Final: ${serial.finalResult}`,
      details: [
        { label: 'PRC Batch', value: serial.prcNo },
        { label: 'Customer', value: serial.customerName || '-' },
        { label: 'Material Grade', value: serial.materialGrade || '-' },
        { label: 'Body / Bonnet Heat', value: `${serial.bodyHeatNo || '-'} / ${serial.bonnetHeatNo || '-'}` },
        { label: 'MTC No', value: serial.mtcNo || 'Pending' },
        { label: 'DC / Invoice', value: `${serial.dcNo || '-'} / ${serial.invoiceNo || '-'}` },
      ],
      targetDestination: 'QUALITY_NDT',
    };
  }

  const prc = prcs.find((p) => p.prcNo.toUpperCase() === q || (p.prcNo.length >= 4 && q.includes(p.prcNo.toUpperCase())));
  if (prc) {
    return {
      rawCode: code,
      entityType: 'PROCESS ROUTE CARD (PRC)',
      title: prc.prcNo,
      subtitle: prc.productName,
      status: `${prc.status} @ ${prc.currentStage}`,
      details: [
        { label: 'Customer', value: prc.customerName },
        { label: 'Heat / Batch', value: `${prc.heatNo || '-'} / ${prc.batchNo || '-'}` },
        { label: 'Progress', value: `${prc.completedQty} / ${prc.qty} NOS (Rej ${prc.rejectedQty})` },
        { label: 'Target Date', value: prc.targetDate },
        { label: 'Sales Order', value: prc.soNo || '-' },
      ],
      targetDestination: 'PRODUCTION',
    };
  }

  const txn = storeTxns.find(
    (t) =>
      t.docNo.toUpperCase() === q ||
      (t.heatBatchNo && (t.heatBatchNo.toUpperCase() === q || (qBatch && t.heatBatchNo.toUpperCase() === qBatch))) ||
      (t.rack && (t.rack.toUpperCase() === q || `BIN:${t.rack.toUpperCase()}` === q || (qRack && t.rack.toUpperCase() === qRack)))
  );
  if (txn) {
    return {
      rawCode: code,
      entityType: txn.txnType === 'STORE_LOCATION' ? 'STORE RACK / BIN' : 'GRN / STORE HEAT TAG',
      title: txn.docNo || txn.rack,
      subtitle: txn.itemName,
      status: txn.status,
      details: [
        { label: 'Transaction', value: txn.txnType },
        { label: 'Heat / Batch', value: txn.heatBatchNo || '-' },
        { label: 'Location / Rack', value: `${txn.location} / ${txn.rack}` },
        { label: 'Quantity', value: `${txn.qty} ${txn.uom || 'NOS'}` },
        { label: 'Party / PO', value: `${txn.partyName || '-'} (${txn.poNo || '-'})` },
      ],
      targetDestination: 'STORE',
    };
  }

  const dsp = dispatches.find((d) => d.dispatchNo.toUpperCase() === q || (d.invoiceNo && d.invoiceNo.toUpperCase() === q));
  if (dsp) {
    return {
      rawCode: code,
      entityType: 'PACKING / DELIVERY CHALLAN',
      title: dsp.dispatchNo,
      subtitle: `${dsp.customerName} — ${dsp.productName || dsp.prcNo}`,
      status: dsp.status,
      details: [
        { label: 'Dispatch Date', value: dsp.dispatchDate },
        { label: 'Boxes / Qty', value: `${dsp.boxCount} boxes / ${dsp.totalQty} NOS` },
        { label: 'Net / Gross Wt', value: `${fmt2(dsp.netWeightKg)} / ${fmt2(dsp.grossWeightKg)} kg` },
        { label: 'Transport', value: `${dsp.transportName} (${dsp.vehicleNo || '-'})` },
        { label: 'LR / Invoice', value: `${dsp.lrNo || '-'} / ${dsp.invoiceNo || '-'}` },
      ],
      targetDestination: 'PACKING_DISPATCH',
    };
  }

  const vch = vouchers.find((v) => v.voucherNo.toUpperCase() === q || (v.ewayBillNo && v.ewayBillNo.toUpperCase() === q));
  if (vch) {
    return {
      rawCode: code,
      entityType: vch.voucherType.replace(/_/g, ' '),
      title: vch.voucherNo,
      subtitle: vch.partyName,
      status: `${vch.status} (${vch.currency || 'INR'} ${fmt2(vch.netAmount)})`,
      details: [
        { label: 'Date', value: vch.voucherDate },
        { label: 'GSTIN', value: vch.partyGstin || '-' },
        { label: 'Balance Due', value: `${vch.currency || 'INR'} ${fmt2(vch.balanceAmount)}` },
        { label: 'E-Way / Shipping', value: vch.ewayBillNo || vch.shippingBillNo || '-' },
      ],
      targetDestination: 'ACCOUNTS_BILLING',
    };
  }

  const itm = items.find(
    (i) =>
      i.itemCode.toUpperCase() === q ||
      i.itemName.toUpperCase() === q ||
      (qItem && i.itemName.toUpperCase() === qItem)
  );
  if (itm) {
    return {
      rawCode: code,
      entityType: 'ITEM MASTER',
      title: `${itm.itemCode} — ${itm.itemName}`,
      subtitle: `${itm.itemType} | ${itm.materialGrade}`,
      status: `Stock: ${fmt2(itm.stockQty)} ${itm.uom}`,
      details: [
        { label: 'HSN / GST', value: `${itm.hsnCode} (${itm.gstPercent}%)` },
        { label: 'WIP / PO Qty', value: `${fmt2(itm.wipQty)} / ${fmt2(itm.poQty)}` },
        { label: 'Min Stock', value: fmt2(itm.minStockQty) },
        { label: 'Std Rate', value: `INR ${fmt2(itm.price)}` },
      ],
      targetDestination: 'ITEM_MASTER',
    };
  }
  return null;
}

// --- 9. AUTHORIZED DIGITAL SIGNATURE & BUILT-IN GVPL ROUND SEAL HTML ---

export function buildGvplDigitalSealSvg(companyName?: string, city?: string): string {
  const upperCo = escHtml((companyName || 'GHANSHYAM VALVES PVT. LTD.').toUpperCase().slice(0, 36));
  const upperCity = escHtml((city || 'RAJKOT, GUJARAT').toUpperCase().slice(0, 24));
  return `<svg xmlns="http://www.w3.org/2000/svg" width="94" height="94" viewBox="0 0 120 120" style="display:inline-block;vertical-align:middle;">
    <circle cx="60" cy="60" r="56" fill="none" stroke="#1E3A8A" stroke-width="2.6"/>
    <circle cx="60" cy="60" r="49" fill="none" stroke="#1E3A8A" stroke-width="1.1" stroke-dasharray="3,2"/>
    <circle cx="60" cy="60" r="31" fill="none" stroke="#1E3A8A" stroke-width="1.3"/>
    <defs>
      <path id="gvplTopArc" d="M 16,60 A 44,44 0 1,1 104,60"/>
      <path id="gvplBotArc" d="M 104,60 A 44,44 0 1,1 16,60"/>
    </defs>
    <text fill="#1E3A8A" font-size="7.4" font-weight="700" font-family="Arial,sans-serif" letter-spacing="0.8">
      <textPath href="#gvplTopArc" startOffset="50%" text-anchor="middle">${upperCo}</textPath>
    </text>
    <text fill="#1E3A8A" font-size="7.2" font-weight="700" font-family="Arial,sans-serif" letter-spacing="0.9">
      <textPath href="#gvplBotArc" startOffset="50%" text-anchor="middle">${upperCity}</textPath>
    </text>
    <text x="60" y="57" text-anchor="middle" fill="#1E3A8A" font-size="14" font-weight="800" font-family="Arial,sans-serif">GVPL</text>
    <text x="60" y="69" text-anchor="middle" fill="#1E3A8A" font-size="6.4" font-weight="700" font-family="Arial,sans-serif">AUTHORISED SEAL</text>
  </svg>`;
}

export function buildSignatureAndSealHtml(company: CompanyInfo | null, labelPrefix = 'For'): string {
  const coName = escHtml(company?.companyName || 'Ghanshyam Valves Private Limited');
  const sigName = escHtml(company?.authorizedSignatoryName || company?.contactPerson || 'Authorized Signatory');
  const sigTitle = escHtml(company?.authorizedSignatoryTitle || 'Authorized Signatory');
  const cleanSigUrl = sanitizeImageDataUrl(company?.signatureImageDataUrl);
  const sigImg = cleanSigUrl
    ? `<img src="${cleanSigUrl}" alt="Authorized Signature" style="max-height:46px;max-width:155px;object-fit:contain;display:block;margin:2px auto;"/>`
    : '';
  const useSeal = company?.useBuiltInDigitalSeal !== false;
  const cleanStampUrl = sanitizeImageDataUrl(company?.stampImageDataUrl);
  const stampBlock = cleanStampUrl
    ? `<img src="${cleanStampUrl}" alt="Company Stamp" style="max-height:76px;max-width:96px;object-fit:contain;"/>`
    : useSeal
    ? buildGvplDigitalSealSvg(company?.companyName, company?.city)
    : '';

  return `<div style="display:inline-flex;align-items:center;gap:12px;border:1px solid #CBD5E1;border-radius:8px;padding:8px 12px;background:#FFFFFF;">
    ${stampBlock ? `<div>${stampBlock}</div>` : ''}
    <div style="text-align:center;min-width:150px;">
      <div style="font-size:10px;font-weight:700;color:#0F172A;">${labelPrefix} ${coName}</div>
      <div style="min-height:44px;display:flex;align-items:center;justify-content:center;">${sigImg}</div>
      <div style="border-top:1px solid #64748B;padding-top:3px;font-size:10px;font-weight:700;color:#1E293B;">${sigName}</div>
      <div style="font-size:9px;color:#64748B;">${sigTitle}</div>
    </div>
  </div>`;
}

// --- 10. BROWSER IMAGE COMPRESSION HELPER (WebP MAX 1280px, FIRESTORE-SAFE DATA URL) ---

export function compressImageFileToDataUrl(
  file: File,
  maxDimensionPx = 1280,
  quality = 0.78,
  maxChars = 148000
): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('Failed to read image file.'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Invalid image format.'));
      img.onload = () => {
        const safeCap = Math.max(64, Math.round(maxDimensionPx || 1280));
        let dim = safeCap;
        const targetCap = Math.max(20_000, Math.round(maxChars || 148000));
        for (let pass = 0; pass < 4; pass++) {
          const scale = Math.min(1, dim / Math.max(img.width, img.height, 1));
          const w = Math.max(1, Math.round(img.width * scale));
          const h = Math.max(1, Math.round(img.height * scale));
          const canvas = document.createElement('canvas');
          canvas.width = w;
          canvas.height = h;
          const ctx = canvas.getContext('2d');
          if (!ctx) return reject(new Error('Canvas unavailable.'));
          ctx.fillStyle = '#FFFFFF';
          ctx.fillRect(0, 0, w, h);
          ctx.drawImage(img, 0, 0, w, h);
          let q = pass === 0 ? quality : Math.max(0.32, quality - pass * 0.16);
          const encode = (qv: number) => {
            const webp = canvas.toDataURL('image/webp', qv);
            return webp.startsWith('data:image/webp') ? webp : canvas.toDataURL('image/jpeg', qv);
          };
          let url = encode(q);
          while (url.length > targetCap - 3000 && q > 0.25) {
            q -= 0.12;
            url = encode(q);
          }
          if (url.length <= targetCap) {
            return resolve(url);
          }
          dim = Math.max(200, Math.round(dim * 0.65));
        }
        return reject(new Error('Image too large even after compression. Please pick a smaller photo.'));
      };
      img.src = String(reader.result || '');
    };
    reader.readAsDataURL(file);
  });
}
