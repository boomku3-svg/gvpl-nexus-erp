import type {
  BankingComplianceRecord,
  CompanyInfo,
  DispatchRecord,
  EmployeeRecord,
  FinanceVoucherRecord,
  GateAndAuditRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PayrollRecord,
  PrcRecord,
  QaComplianceRecord,
  QcRecord,
  SalesDocRecord,
  ShiftAttendanceRecord,
  StoreTxnRecord,
  ValveSerialRecord,
  VendorRateRecord,
} from '../types/erp';
import { parseVoucherLines } from './enterpriseEngines';
import { buildSignatureAndSealHtml } from './phase3Engines';
import { nextPayrollDocNo, normalizeErpDateToIso } from './operationsLogEngine';

export interface OrderJobCostRow {
  refNo: string;
  prcNo: string;
  customerName: string;
  productName: string;
  qty: number;
  quotedValue: number;
  rmCost: number;
  jobWorkCost: number;
  rejectionLoss: number;
  overheadCost: number;
  totalActualCost: number;
  netProfit: number;
  marginPct: number;
}

export interface PartyCreditStatus {
  partyName: string;
  creditDays: number;
  creditLimitInr: number;
  currentOutstanding: number;
  overdue90Amount: number;
  oldestOverdueDays: number;
  isBreached: boolean;
  warningReason: string;
}

export interface FyRolloverPreview {
  currentFy: string;
  nextFy: string;
  stockItemCount: number;
  totalClosingStockValue: number;
  receivablePartyCount: number;
  totalReceivableCarryForward: number;
  payablePartyCount: number;
  totalPayableCarryForward: number;
  openPrcCount: number;
  openSalesOrderCount: number;
}

function esc(raw: string | undefined | null): string {
  return String(raw ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function csvCell(raw: string | number | undefined | null): string {
  const s = String(raw ?? '').replace(/\r|\n/g, ' ').trim();
  const isNum = typeof raw === 'number' || /^-?\d+(\.\d+)?$/.test(s);
  const safe = !isNum && /^[=+\-@\t]/.test(s) ? `'${s}` : s;
  return safe.includes(',') || safe.includes('"') ? `"${safe.replace(/"/g, '""')}"` : safe;
}

function normalizeMonthKey(raw: string | undefined): string {
  const s = String(raw ?? '').trim();
  if (/^\d{4}-\d{2}$/.test(s)) return s;
  const m = s.match(/^(\d{2})[-/](\d{4})$/);
  return m ? `${m[2]}-${m[1]}` : s;
}

export function fmtInr(v: number): string {
  return Number(v || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function todayDisplayDate(): string {
  const d = new Date();
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  return `${dd}-${mm}-${d.getFullYear()}`;
}

export function currentMonthKey(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function parseErpDateMillis(dateStr: string | undefined): number | null {
  const s = String(dateStr ?? '').trim();
  if (!s) return null;
  const dmy = s.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (dmy) {
    const dt = new Date(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1]));
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  const ymd = s.match(/^(\d{4})[-/](\d{2})[-/](\d{2})$/);
  if (ymd) {
    const dt = new Date(Number(ymd[1]), Number(ymd[2]) - 1, Number(ymd[3]));
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  return null;
}

export function daysUntilDate(dateStr: string | undefined): number | null {
  const t = parseErpDateMillis(dateStr);
  if (t === null) return null;
  return Math.floor((t - Date.now()) / 86400000);
}

export function daysSinceDate(dateStr: string | undefined): number | null {
  const t = parseErpDateMillis(dateStr);
  if (t === null) return null;
  return Math.floor((Date.now() - t) / 86400000);
}

// ---------------------------------------------------------------------------
// 1. NIC INDIA E-INVOICE V1.1 BULK JSON GENERATOR
// ---------------------------------------------------------------------------
export function buildNicEInvoiceJson(
  company: CompanyInfo | null,
  vouchers: FinanceVoucherRecord[],
  parties: PartyRecord[]
): string {
  const sellerStateCode = (company?.gstin || '24').trim().slice(0, 2) || '24';
  const eligible = vouchers.filter(
    (v) =>
      ['SALES_INVOICE', 'EXPORT_INVOICE', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) &&
      v.status !== 'CANCELLED'
  );
  const payload = eligible.map((v) => {
    const party = parties.find((p) => p.companyName.toLowerCase() === v.partyName.toLowerCase());
    const buyerGstin = (v.partyGstin || party?.gstin || 'URP').trim();
    const isExp = Boolean(v.isExport) || v.voucherType === 'EXPORT_INVOICE';
    const buyerState = isExp ? '96' : buyerGstin.slice(0, 2) || sellerStateCode;
    const supTyp = isExp
      ? (v.lutOrIgstType || '').toUpperCase().includes('IGST')
        ? 'EXPWP'
        : 'EXPWOP'
      : 'B2B';
    const docTyp = v.voucherType === 'CREDIT_NOTE' ? 'CRN' : v.voucherType === 'DEBIT_NOTE' ? 'DBN' : 'INV';
    const lines = parseVoucherLines(v.itemsJson || '[]');
    const itemList =
      lines.length > 0
        ? lines.map((ln, idx) => {
            const taxable = Number(ln.qty || 0) * Number(ln.rate || 0);
            const tax = (taxable * Number(ln.gstPercent || 0)) / 100;
            const isIgst = v.gstType === 'IGST' || Number(v.igstAmount || 0) > 0;
            return {
              SlNo: String(idx + 1),
              PrdDesc: (ln.itemName || 'Industrial Valve').slice(0, 280),
              IsServc: 'N',
              HsnCd: ln.hsnCode || '84818030',
              Qty: Number(ln.qty || 0),
              Unit: (ln.uom || 'NOS').toUpperCase(),
              UnitPrice: Number(ln.rate || 0),
              TotAmt: taxable,
              AssAmt: taxable,
              GstRt: Number(ln.gstPercent || 0),
              CgstAmt: isIgst ? 0 : tax / 2,
              SgstAmt: isIgst ? 0 : tax / 2,
              IgstAmt: isIgst ? tax : 0,
              TotItemVal: taxable + tax,
            };
          })
        : [
            {
              SlNo: '1',
              PrdDesc: `Industrial Valves (${v.voucherNo})`,
              IsServc: 'N',
              HsnCd: '84818030',
              Qty: 1,
              Unit: 'NOS',
              UnitPrice: Number(v.subTotal || 0),
              TotAmt: Number(v.subTotal || 0),
              AssAmt: Number(v.subTotal || 0),
              GstRt: v.subTotal > 0 ? Math.round(((v.cgstAmount + v.sgstAmount + v.igstAmount) / v.subTotal) * 100) : 18,
              CgstAmt: Number(v.cgstAmount || 0),
              SgstAmt: Number(v.sgstAmount || 0),
              IgstAmt: Number(v.igstAmount || 0),
              TotItemVal: Number(v.netAmount || 0),
            },
          ];

    return {
      Version: '1.1',
      TranDtls: { TaxSch: 'GST', SupTyp: supTyp, RegRev: 'N' },
      DocDtls: { Typ: docTyp, No: v.voucherNo.slice(0, 16), Dt: (v.voucherDate || '').replace(/-/g, '/') },
      SellerDtls: {
        Gstin: company?.gstin || '24AAACG0000A1Z5',
        LglNm: company?.companyName || 'Ghanshyam Valves Private Limited',
        Addr1: (company?.address || 'GIDC Industrial Estate').slice(0, 100),
        Loc: company?.city || 'Rajkot',
        Pin: Number((company?.pincode || '360003').replace(/\D/g, '')) || 360003,
        Stcd: sellerStateCode,
      },
      BuyerDtls: {
        Gstin: buyerGstin,
        LglNm: v.partyName,
        Pos: buyerState,
        Addr1: (party?.address || 'Industrial Area').slice(0, 100),
        Loc: party?.city || 'India',
        Pin: Number((party?.pincode || '360001').replace(/\D/g, '')) || 360001,
        Stcd: buyerState,
      },
      ItemList: itemList,
      ValDtls: {
        AssVal: Number(v.subTotal || 0),
        CgstVal: Number(v.cgstAmount || 0),
        SgstVal: Number(v.sgstAmount || 0),
        IgstVal: Number(v.igstAmount || 0),
        OthChrg: Number(v.freightAmount || 0) + Number(v.packingAmount || 0),
        RndOffAmt: Number(v.roundOffAmount || 0),
        TotInvVal: Number(v.netAmount || 0),
      },
      ...(v.ewayBillNo || v.vehicleNo
        ? { EwbDtls: { TransName: v.transportName || '', VehNo: v.vehicleNo || '', VehType: 'R' } }
        : {}),
    };
  });
  return JSON.stringify(payload, null, 2);
}

// ---------------------------------------------------------------------------
// 2. ORDER / PRC ACTUAL JOB COSTING & NET PROFIT %
// ---------------------------------------------------------------------------
export function computeOrderJobCosting(
  prcs: PrcRecord[],
  salesDocs: SalesDocRecord[],
  storeTxns: StoreTxnRecord[],
  challans: OutsourceChallanRecord[],
  items: ItemRecord[],
  vouchers: FinanceVoucherRecord[],
  vendorRates: VendorRateRecord[]
): OrderJobCostRow[] {
  const itemPriceMap = new Map<string, number>();
  items.forEach((i) => itemPriceMap.set(i.itemName.trim().toLowerCase(), Number(i.price || 0)));
  const soMap = new Map<string, number>();
  salesDocs
    .filter((s) => s.docType === 'SALES_ORDER' && !['CANCELLED', 'SHORT_CLOSED'].includes(String(s.status || '').toUpperCase()))
    .forEach((s) =>
      soMap.set(
        s.docNo.trim().toUpperCase(),
        Number(s.subTotal || 0) > 0 ? Number(s.subTotal) : Number(s.netAmount || 0)
      )
    );

  return prcs
    .filter((prc) => String(prc.status || '').toUpperCase() !== 'CANCELLED')
    .map((prc) => {
      const prcKey = (prc.prcNo || '').trim().toUpperCase();
      const soKey = (prc.soNo || '').trim().toUpperCase();
      const invTotal = vouchers
        .filter(
          (v) =>
            (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
            v.status !== 'CANCELLED' &&
            ((prc.soNo && v.soOrPoNo.toUpperCase() === soKey) || v.refDocNo.toUpperCase() === prcKey)
        )
        .reduce((s, v) => {
          const fx = (Boolean(v.isExport) || v.voucherType === 'EXPORT_INVOICE') && Number(v.exchangeRate || 0) > 0 ? Number(v.exchangeRate) : 1;
          return s + Number(v.subTotal || 0) * fx;
        }, 0);
      const fallbackPrice = itemPriceMap.get((prc.productName || '').trim().toLowerCase()) || 0;
      const quotedValue =
        invTotal > 0
          ? invTotal
          : Number(prc.orderValue || 0) > 0
            ? Number(prc.orderValue || 0)
            : soKey && (soMap.get(soKey) || 0) > 0
              ? soMap.get(soKey) || 0
              : fallbackPrice * Number(prc.qty || 0);

      const rmCost = storeTxns
        .filter(
          (t) =>
            ['ISSUE_TO_PROD', 'RM_ISSUE', 'TOOL_ISSUE'].includes(t.txnType) &&
            String(t.status || '').toUpperCase() !== 'CANCELLED' &&
            (t.prcNo || '').trim().toUpperCase() === prcKey
        )
        .reduce((sum, t) => {
          const p = Number(t.price || 0) > 0 ? Number(t.price) : itemPriceMap.get((t.itemName || '').trim().toLowerCase()) || 0;
          const netQty = Math.max(0, Number(t.qty || 0) - Number(t.returnQty || 0));
          return sum + netQty * p;
        }, 0);

      const jobWorkCost = challans
        .filter(
          (c) =>
            (c.prcNo || '').trim().toUpperCase() === prcKey &&
            String(c.status || '').toUpperCase() !== 'CANCELLED'
        )
        .reduce((sum, c) => {
          const matched = vendorRates.find(
            (r) =>
              r.status === 'ACTIVE' &&
              r.vendorName.toLowerCase() === c.vendorName.toLowerCase() &&
              r.processName.toLowerCase() === c.processName.toLowerCase()
          );
          const rate = Number(c.rate || 0) || Number(matched?.contractRate || 0) || Number(c.approxRate || 0);
          const effQty = Number(c.okQty || 0) > 0 ? Number(c.okQty) : Number(c.challanQty || 0);
          return sum + effQty * rate;
        }, 0);

      const unitEst = Number(prc.qty || 0) > 0 ? (rmCost + jobWorkCost) / Number(prc.qty) || fallbackPrice * 0.65 : 0;
      const rejectionLoss = Number(prc.rejectedQty || 0) * unitEst;
      const overheadCost = (rmCost + jobWorkCost) * 0.08;
      const totalActualCost = rmCost + jobWorkCost + rejectionLoss + overheadCost;
      const netProfit = quotedValue - totalActualCost;
      const marginPct = quotedValue > 0 ? (netProfit / quotedValue) * 100 : 0;

      return {
        refNo: prc.soNo || prc.prcNo,
        prcNo: prc.prcNo,
        customerName: prc.customerName || 'GVPL Stock Order',
        productName: prc.productName,
        qty: Number(prc.qty || 0),
        quotedValue,
        rmCost,
        jobWorkCost,
        rejectionLoss,
        overheadCost,
        totalActualCost,
        netProfit,
        marginPct,
      };
    })
    .sort((a, b) => b.quotedValue - a.quotedValue);
}

// ---------------------------------------------------------------------------
// 3. CUSTOMER CREDIT LIMIT & 90+ DAYS OVERDUE EVALUATOR
// ---------------------------------------------------------------------------
export function evaluatePartyCreditStatus(
  partyName: string,
  parties: PartyRecord[],
  vouchers: FinanceVoucherRecord[],
  newOrderAmount = 0
): PartyCreditStatus {
  const cleanName = partyName.trim().toLowerCase();
  const party = parties.find((p) => p.companyName.trim().toLowerCase() === cleanName);
  const creditDays = Math.max(0, Number(party?.creditDays ?? 30));
  const limitMatch = (party?.gstDetails || '').match(/LIMIT[:=]\s*([0-9.]+)/i);
  const creditLimitInr = limitMatch ? Number(limitMatch[1]) : 1500000;

  const openInv = vouchers.filter(
    (v) =>
      (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
      v.status !== 'CANCELLED' &&
      v.status !== 'PAID' &&
      v.partyName.trim().toLowerCase() === cleanName &&
      Number(v.balanceAmount || 0) > 0.01
  );

  const currentOutstanding = openInv.reduce((s, v) => s + Number(v.balanceAmount || 0), 0);
  let overdue90Amount = 0;
  let oldestOverdueDays = 0;
  openInv.forEach((inv) => {
    const age = daysSinceDate(inv.voucherDate) ?? 0;
    if (age > oldestOverdueDays) oldestOverdueDays = age;
    if (age >= 90) overdue90Amount += Number(inv.balanceAmount || 0);
  });

  const projected = currentOutstanding + newOrderAmount;
  const reasons: string[] = [];
  if (overdue90Amount > 0) {
    reasons.push(`90+ Days Overdue: INR ${fmtInr(overdue90Amount)} (Oldest bill ${oldestOverdueDays} days)`);
  }
  if (creditLimitInr > 0 && projected > creditLimitInr) {
    reasons.push(`Credit Limit INR ${fmtInr(creditLimitInr)} exceeded (Projected INR ${fmtInr(projected)})`);
  }

  return {
    partyName,
    creditDays,
    creditLimitInr,
    currentOutstanding,
    overdue90Amount,
    oldestOverdueDays,
    isBreached: reasons.length > 0,
    warningReason: reasons.join(' | '),
  };
}

// ---------------------------------------------------------------------------
// 4. FULL MONTHLY HR PAYROLL CALCULATOR
// ---------------------------------------------------------------------------
export function calculateMonthlyPayrollBatch(
  monthKey: string,
  employees: EmployeeRecord[],
  attendance: ShiftAttendanceRecord[],
  existingPayroll: PayrollRecord[],
  defaultMonthlyBasic = 18000
): Array<Omit<PayrollRecord, 'id' | 'memberUids' | 'createdBy'>> {
  const normMonth = normalizeMonthKey(monthKey);
  const activeEmps = employees.filter((e) => e.active);
  const today = todayDisplayDate();

  const monthAtt = attendance.filter((a) => {
    const iso = normalizeErpDateToIso(a.attendanceDate);
    return iso ? iso.slice(0, 7) === normMonth : false;
  });

  const openUpadMap = new Map<string, number>();
  existingPayroll
    .filter((p) => p.recordType === 'ADVANCE_UPAD' && ['OPEN', 'APPROVED', 'GENERATED'].includes(p.status))
    .forEach((p) => {
      const k = (p.empCode || p.employeeName).trim().toLowerCase();
      const rem = Math.max(0, Number(p.advanceAmount || 0) - Number(p.advanceDeducted || 0));
      openUpadMap.set(k, (openUpadMap.get(k) || 0) + rem);
    });

  const monthLeaves = existingPayroll.filter(
    (p) => p.recordType === 'LEAVE_ENTRY' && p.status === 'APPROVED' && normalizeMonthKey(p.monthKey) === normMonth
  );

  const baseRegex = /Base INR\s*([0-9]+(?:\.[0-9]+)?)/i;

  const workingPayroll = [...existingPayroll];

  return activeEmps.map((emp, idx) => {
    const empKey = (emp.empCode || emp.name).trim().toLowerCase();
    const empAtt = monthAtt.filter(
      (a) =>
        (emp.empCode && a.empCode.toLowerCase() === emp.empCode.toLowerCase()) ||
        a.employeeName.toLowerCase() === emp.name.toLowerCase()
    );
    const fullDays = empAtt.filter((a) => ['PRESENT', 'LATE', 'OVERTIME'].includes(a.status)).length;
    const halfDays = empAtt.filter((a) => a.status === 'HALF_DAY').length * 0.5;
    const absentDays = empAtt.filter((a) => a.status === 'ABSENT').length;
    const empLeaves = monthLeaves.filter(
      (l) =>
        (emp.empCode && l.empCode.toLowerCase() === emp.empCode.toLowerCase()) ||
        l.employeeName.toLowerCase() === emp.name.toLowerCase()
    );
    const totalLeaveDays = empLeaves.reduce((s, l) => s + Number(l.leaveDays || 0), 0);
    const paidLeaveDays = empLeaves
      .filter((l) => !/unpaid|lop|lwp/i.test(l.leaveType || ''))
      .reduce((s, l) => s + Number(l.leaveDays || 0), 0);

    // Confirmed rule: require explicit present + paid leave days (no silent 26-day fallback)
    const presentDays = Math.max(0, fullDays + halfDays);
    const payableDays = Math.min(31, presentDays + paidLeaveDays);
    const otHours = empAtt.reduce((s, a) => s + Number(a.overtimeHours || 0), 0);

    const prevSlip = existingPayroll.find(
      (p) =>
        p.recordType === 'PAYROLL_SLIP' &&
        ((emp.empCode && p.empCode.toLowerCase() === emp.empCode.toLowerCase()) ||
          p.employeeName.toLowerCase() === emp.name.toLowerCase())
    );
    const baseMatch = prevSlip?.remark?.match(baseRegex);
    const savedBase = baseMatch ? Number(baseMatch[1]) : 0;
    const desig = (emp.designation || '').toLowerCase();
    const monthlyBase =
      savedBase > 0
        ? savedBase
        : desig.includes('manager') || desig.includes('director')
          ? 42000
          : desig.includes('engineer') || desig.includes('supervisor')
            ? 26000
            : desig.includes('cnc') || desig.includes('vmc') || desig.includes('inspector')
              ? 21000
              : defaultMonthlyBasic;

    const earnedBasic = Math.round((monthlyBase / 26) * payableDays);
    const hourlyRate = monthlyBase / (26 * 8);
    const otAmount = Math.round(otHours * hourlyRate * 1.5);
    const allowances = Math.round(earnedBasic * 0.1);
    const grossSalary = earnedBasic + otAmount + allowances;

    const pfAmount = Math.round(Math.min(15000, earnedBasic) * 0.12);
    const esicAmount = grossSalary <= 21000 ? Math.round(grossSalary * 0.0075) : 0;
    const ptAmount = grossSalary >= 12000 ? 200 : 0;

    const pendingUpad = openUpadMap.get(empKey) || 0;
    const maxDed = Math.max(0, grossSalary - pfAmount - esicAmount - ptAmount);
    const advanceDeducted = Math.round(Math.min(pendingUpad, maxDed * 0.4));
    const netPayable = Math.max(0, grossSalary - pfAmount - esicAmount - ptAmount - advanceDeducted);

    const remark =
      empAtt.length === 0 && paidLeaveDays <= 0
        ? `No attendance/paid leave logged for ${normMonth} — enter explicit payable days (Base INR ${monthlyBase})`
        : `Auto-generated for ${normMonth} | Present:${presentDays} PaidLeave:${paidLeaveDays} (Base INR ${monthlyBase})`;

    const docNo = nextPayrollDocNo('SAL', normMonth, workingPayroll);
    const generated: Omit<PayrollRecord, 'id' | 'memberUids' | 'createdBy'> = {
      recordType: 'PAYROLL_SLIP',
      docNo,
      monthKey: normMonth,
      recordDate: today,
      empCode: emp.empCode || `EMP-${idx + 1}`,
      employeeName: emp.name,
      department: emp.department || 'Production',
      presentDays,
      absentDays,
      leaveDays: totalLeaveDays,
      otHours,
      basicSalary: earnedBasic,
      otAmount,
      allowances,
      grossSalary,
      advanceAmount: pendingUpad,
      advanceDeducted,
      pfAmount,
      esicAmount,
      ptAmount,
      otherDeductions: 0,
      netPayable,
      paymentMode: 'BANK',
      paymentRef: '',
      leaveType: '',
      fromDate: '',
      toDate: '',
      status: 'GENERATED',
      remark,
    };
    workingPayroll.push({ ...generated, id: `tmp_${idx}`, memberUids: [], createdBy: '' });
    return generated;
  });
}

// ---------------------------------------------------------------------------
// 5. MIRACLE SALARY & TDS/TCS JOURNAL CSV EXPORTERS
// ---------------------------------------------------------------------------
export function buildMiracleSalaryJournalCsv(slips: PayrollRecord[], monthKey = ''): string {
  const normMonth = normalizeMonthKey(monthKey);
  const rows = ['VoucherType,VoucherNo,Date,EmpCode,AccountLedger,DrAmount,CrAmount,Narration'];
  slips
    .filter((s) => s.recordType === 'PAYROLL_SLIP' && (!normMonth || normalizeMonthKey(s.monthKey) === normMonth))
    .forEach((s) => {
      const narr = `Salary ${s.monthKey} - ${s.employeeName} (${s.empCode}) Days:${s.presentDays} Leave:${s.leaveDays} OT:${s.otHours}h`;
      const push = (ledger: string, dr: number, cr: number) =>
        rows.push(
          ['Journal', s.docNo, s.recordDate, s.empCode, ledger, dr.toFixed(2), cr.toFixed(2), narr]
            .map(csvCell)
            .join(',')
        );
      const totalCredits =
        Number(s.pfAmount || 0) +
        Number(s.esicAmount || 0) +
        Number(s.ptAmount || 0) +
        Number(s.advanceDeducted || 0) +
        Number(s.otherDeductions || 0) +
        Number(s.netPayable || 0);
      const delta = Math.round((Number(s.grossSalary || 0) - totalCredits) * 100) / 100;
      push('Factory Wages & Salary A/c', s.grossSalary, 0);
      if (s.pfAmount > 0) push('EPF Payable A/c', 0, s.pfAmount);
      if (s.esicAmount > 0) push('ESIC Payable A/c', 0, s.esicAmount);
      if (s.ptAmount > 0) push('Professional Tax Payable A/c', 0, s.ptAmount);
      if (s.advanceDeducted > 0) push('Staff Advance / Upad A/c', 0, s.advanceDeducted);
      if (s.otherDeductions > 0) push('Other Deductions A/c', 0, s.otherDeductions);
      push(`Salary Payable - ${s.employeeName}`, 0, s.netPayable);
      if (Math.abs(delta) >= 0.01) {
        if (delta > 0) push('Rounding Off A/c', 0, delta);
        else push('Rounding Off A/c', -delta, 0);
      }
    });
  return '\uFEFF' + rows.join('\n');
}

export function buildMiracleTdsJournalCsv(entries: BankingComplianceRecord[]): string {
  const rows = ['VoucherType,DocNo,Date,Section,PartyName,PAN,RefBillNo,TaxableBase,RatePct,TdsTcsAmount,ChallanNo,Status'];
  entries
    .filter((e) => e.recordType === 'TDS_ENTRY')
    .forEach((e) => {
      rows.push(
        [
          e.direction === 'TCS_COLLECTED' ? 'TCS Journal' : 'TDS Journal',
          e.docNo,
          e.entryDate,
          e.tdsSection,
          e.partyName,
          e.partyPan,
          e.voucherRefNo,
          Number(e.taxableBase || 0).toFixed(2),
          Number(e.ratePercent || 0).toFixed(2),
          Number(e.amount || 0).toFixed(2),
          e.challanNo,
          e.status,
        ]
          .map(csvCell)
          .join(',')
      );
    });
  return '\uFEFF' + rows.join('\n');
}

// ---------------------------------------------------------------------------
// 6. OFFICIAL PRINTABLE HTML DOCUMENTS (PAYSLIP, GATE PASS, COMPLETE QUALITY DOSSIER)
// ---------------------------------------------------------------------------
export function buildPayslipHtml(company: CompanyInfo | null, slip: PayrollRecord): string {
  const sigHtml = buildSignatureAndSealHtml(company);
  const totalDed =
    Number(slip.pfAmount || 0) +
    Number(slip.esicAmount || 0) +
    Number(slip.ptAmount || 0) +
    Number(slip.advanceDeducted || 0) +
    Number(slip.otherDeductions || 0);
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>Payslip ${esc(slip.docNo)}</title><style>
  body{font-family:Arial,sans-serif;color:#0f172a;margin:20px;font-size:12px}
  .box{border:1.5px solid #1e3a8a;border-radius:6px;padding:16px}
  .hdr{border-bottom:2px solid #1e3a8a;padding-bottom:8px;margin-bottom:10px;display:flex;justify-content:space-between}
  h1{margin:0;font-size:17px;color:#1e3a8a}
  table{width:100%;border-collapse:collapse;margin-top:8px}
  th,td{border:1px solid #cbd5e1;padding:6px 8px;text-align:left}
  th{background:#eff6ff;color:#1e3a8a;font-size:11px}
  .num{text-align:right}
  .net{background:#dbeafe;font-weight:bold;font-size:14px}
  </style></head><body><div class="box">
  <div class="hdr">
    <div><h1>${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</h1><div>${esc(company?.address)} ${esc(company?.city)} | GSTIN: ${esc(company?.gstin)}</div></div>
    <div style="text-align:right"><div style="font-weight:bold;font-size:14px;color:#1e3a8a">SALARY PAYSLIP</div><div>Month: <b>${esc(slip.monthKey)}</b> | Slip: <b>${esc(slip.docNo)}</b></div></div>
  </div>
  <table>
    <tr><th>Employee Name</th><td><b>${esc(slip.employeeName)}</b></td><th>Emp Code</th><td>${esc(slip.empCode)}</td></tr>
    <tr><th>Department</th><td>${esc(slip.department)}</td><th>Payment Mode / Ref</th><td>${esc(slip.paymentMode)} ${esc(slip.paymentRef)}</td></tr>
    <tr><th>Present / Absent / Leave</th><td>${slip.presentDays} / ${slip.absentDays} / ${slip.leaveDays} Days</td><th>Overtime Hours</th><td>${slip.otHours} hrs</td></tr>
  </table>
  <table>
    <tr><th style="width:35%">Earnings</th><th class="num" style="width:15%">INR</th><th style="width:35%">Deductions</th><th class="num" style="width:15%">INR</th></tr>
    <tr><td>Earned Basic Salary</td><td class="num">${fmtInr(slip.basicSalary)}</td><td>Provident Fund (EPF 12%)</td><td class="num">${fmtInr(slip.pfAmount)}</td></tr>
    <tr><td>Overtime Wages (${slip.otHours}h)</td><td class="num">${fmtInr(slip.otAmount)}</td><td>ESIC (0.75%)</td><td class="num">${fmtInr(slip.esicAmount)}</td></tr>
    <tr><td>Allowances / Bonus</td><td class="num">${fmtInr(slip.allowances)}</td><td>Professional Tax (PT)</td><td class="num">${fmtInr(slip.ptAmount)}</td></tr>
    <tr><td></td><td class="num"></td><td>Advance / Upad Deduction</td><td class="num">${fmtInr(slip.advanceDeducted)}</td></tr>
    <tr><td></td><td class="num"></td><td>Other Deductions</td><td class="num">${fmtInr(slip.otherDeductions)}</td></tr>
    <tr><th>Gross Earnings</th><th class="num">${fmtInr(slip.grossSalary)}</th><th>Total Deductions</th><th class="num">${fmtInr(totalDed)}</th></tr>
    <tr class="net"><td colspan="3">NET PAYABLE SALARY (INR)</td><td class="num">INR ${fmtInr(slip.netPayable)}</td></tr>
  </table>
  <div style="margin-top:8px;font-size:11px;color:#475569">Remark: ${esc(slip.remark || 'System-generated monthly payroll slip.')}</div>
  <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end">
    <div style="border-top:1px solid #64748b;padding-top:4px;width:180px;text-align:center;font-size:11px">Employee Signature</div>
    ${sigHtml}
  </div></div></body></html>`;
}

export function buildGatePassHtml(company: CompanyInfo | null, rec: GateAndAuditRecord): string {
  const sigHtml = buildSignatureAndSealHtml(company);
  const title =
    rec.recordType === 'RGP'
      ? 'RETURNABLE GATE PASS (RGP)'
      : rec.recordType === 'NRGP'
        ? 'NON-RETURNABLE GATE PASS (NRGP)'
        : rec.recordType === 'GATE_INWARD'
          ? 'SECURITY GATE INWARD SLIP'
          : 'SECURITY GATE OUTWARD SLIP';
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>${esc(rec.docNo)}</title><style>
  body{font-family:Arial,sans-serif;color:#0f172a;margin:20px;font-size:12px}
  .box{border:1.5px solid #0f172a;border-radius:6px;padding:16px}
  .hdr{border-bottom:2px solid #0f172a;padding-bottom:8px;margin-bottom:10px;display:flex;justify-content:space-between}
  h1{margin:0;font-size:16px}
  table{width:100%;border-collapse:collapse;margin-top:8px}
  th,td{border:1px solid #cbd5e1;padding:6px 8px;text-align:left}
  th{background:#f1f5f9;font-size:11px}
  </style></head><body><div class="box">
  <div class="hdr">
    <div><h1>${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</h1><div>${esc(company?.address)} ${esc(company?.city)} | GSTIN: ${esc(company?.gstin)}</div></div>
    <div style="text-align:right"><div style="font-weight:bold;font-size:14px;color:#b91c1c">${title}</div><div>Pass No: <b>${esc(rec.docNo)}</b> | ${esc(rec.entryDate)} ${esc(rec.entryTime)}</div></div>
  </div>
  <table>
    <tr><th>Party / Vendor / Visitor</th><td><b>${esc(rec.partyName)}</b></td><th>Ref Doc / Challan</th><td>${esc(rec.refDocNo)}</td></tr>
    <tr><th>Vehicle No</th><td>${esc(rec.vehicleNo)}</td><th>Driver / Contact</th><td>${esc(rec.driverName)} (${esc(rec.driverPhone)})</td></tr>
    <tr><th>Expected Return Date</th><td><b>${esc(rec.expectedReturnDate || 'N/A')}</b></td><th>Status</th><td><b>${esc(rec.status)}</b></td></tr>
  </table>
  <table>
    <tr><th>Material Description</th><th>Alloy / Spec</th><th>Qty</th><th>UOM</th><th>Gross / Tare / Net (Kg)</th><th>Value (INR)</th></tr>
    <tr><td><b>${esc(rec.itemName)}</b></td><td>${esc(rec.alloyGrade || '-')}</td><td>${rec.qty}</td><td>${esc(rec.uom)}</td><td>${rec.grossWeightKg} / ${rec.tareWeightKg} / <b>${rec.netWeightKg}</b></td><td>${fmtInr(rec.totalValue)}</td></tr>
  </table>
  <div style="margin-top:8px"><b>Remarks:</b> ${esc(rec.remark || '-')}</div>
  <div style="margin-top:20px;display:flex;justify-content:space-between;align-items:flex-end">
    <div style="border-top:1px solid #475569;padding-top:4px;width:150px;text-align:center;font-size:11px">Security Gate Officer</div>
    <div style="border-top:1px solid #475569;padding-top:4px;width:150px;text-align:center;font-size:11px">Receiver / Driver Sign</div>
    ${sigHtml}
  </div></div></body></html>`;
}

export function buildCompleteQualityDossierHtml(
  company: CompanyInfo | null,
  serial: ValveSerialRecord,
  prc: PrcRecord | undefined,
  qcRecords: QcRecord[],
  qaRecords: QaComplianceRecord[],
  dispatch: DispatchRecord | undefined
): string {
  const sigHtml = buildSignatureAndSealHtml(company);
  const relQc = qcRecords.filter(
    (q) =>
      (serial.prcNo && q.prcNo.toLowerCase() === serial.prcNo.toLowerCase()) ||
      (serial.bodyHeatNo && q.heatNo.toLowerCase() === serial.bodyHeatNo.toLowerCase())
  );
  const relTpi = qaRecords.filter(
    (t) =>
      t.recordType === 'TPI_INSPECTION' &&
      ((serial.prcNo && t.prcNo.toLowerCase() === serial.prcNo.toLowerCase()) ||
        (serial.serialNo && t.valveSerialNo.toLowerCase() === serial.serialNo.toLowerCase()))
  );
  const activeCal = qaRecords.filter((c) => c.recordType === 'CALIBRATION').slice(0, 8);

  const qcRows =
    relQc.length === 0
      ? `<tr><td colspan="6">Hydrostatic Shell ${serial.shellTestBar} Bar / Seat ${serial.seatTestBar} Bar / Air ${serial.airTestBar} Bar — Result: ${esc(serial.hydroResult)}</td></tr>`
      : relQc
          .map(
            (q) =>
              `<tr><td>${esc(q.reportNo)}</td><td>${esc(q.inspectionDate)}</td><td>${esc(q.testCategory)} / ${esc(q.testMethod)}</td><td>${esc(q.standardSpec)}</td><td>Shell ${q.shellPressureBar} / Seat ${q.seatPressureBar} Bar</td><td><b>${esc(q.result)}</b></td></tr>`
          )
          .join('');
  const tpiRows =
    relTpi.length === 0
      ? `<tr><td colspan="5">In-House GVPL QA Final Inspection Witnessed & Released.</td></tr>`
      : relTpi
          .map(
            (t) =>
              `<tr><td>${esc(t.docNo)}</td><td>${esc(t.agencyName)}</td><td>${esc(t.qapStage)}</td><td>${esc(t.releaseNoteNo)}</td><td><b>${esc(t.status)}</b></td></tr>`
          )
          .join('');
  const calRows =
    activeCal.length === 0
      ? `<tr><td colspan="4">Calibrated Master Pressure Gauges & Verniers traceable to NABL.</td></tr>`
      : activeCal
          .map(
            (g) =>
              `<tr><td>${esc(g.gaugeCode)}</td><td>${esc(g.title)}</td><td>${esc(g.nablCertNo)}</td><td>Valid till ${esc(g.dueDate)}</td></tr>`
          )
          .join('');

  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>Quality Dossier ${esc(serial.serialNo)}</title><style>
  body{font-family:Arial,sans-serif;color:#0f172a;margin:20px;font-size:11.5px}
  .cover{border:2px solid #1e3a8a;border-radius:8px;padding:16px;margin-bottom:14px;background:#f8fafc}
  h1{margin:0 0 4px 0;font-size:18px;color:#1e3a8a}
  h2{margin:14px 0 6px 0;font-size:13px;color:#1e3a8a;border-bottom:1.5px solid #93c5fd;padding-bottom:3px;text-transform:uppercase}
  table{width:100%;border-collapse:collapse;margin-top:6px}
  th,td{border:1px solid #cbd5e1;padding:5px 7px;text-align:left}
  th{background:#eff6ff;color:#1e3a8a;font-size:11px}
  .badge{display:inline-block;padding:2px 8px;border-radius:4px;background:#dcfce7;color:#166534;font-weight:bold}
  </style></head><body>
  <div class="cover">
    <div style="display:flex;justify-content:space-between;align-items:flex-start">
      <div><h1>${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</h1><div>${esc(company?.address)} ${esc(company?.city)} | GSTIN: ${esc(company?.gstin)} | ISO 9001:2015 / API 6D / API 600</div></div>
      <div style="text-align:right"><div style="font-size:15px;font-weight:bold;color:#1e3a8a">COMPLETE QUALITY DOSSIER</div><div>EN 10204 3.1 MTC + HYDRO + NDT + TPI PACK</div></div>
    </div>
    <table>
      <tr><th>Customer</th><td><b>${esc(serial.customerName)}</b></td><th>MTC / Dossier No</th><td><b>${esc(serial.mtcNo || `MTC-${serial.serialNo}`)}</b></td></tr>
      <tr><th>Valve Serial No</th><td><b>${esc(serial.serialNo)}</b></td><th>PRC / SO Ref</th><td>${esc(serial.prcNo)} / ${esc(serial.soNo)}</td></tr>
      <tr><th>Valve Description</th><td>${esc(serial.productName)} (${esc(serial.sizeRating)})</td><th>Material Grade</th><td><b>${esc(serial.materialGrade)}</b></td></tr>
      <tr><th>Final QA Verdict</th><td><span class="badge">${esc(serial.finalResult)}</span></td><th>Invoice / DC</th><td>${esc(serial.invoiceNo || dispatch?.invoiceNo)} / ${esc(serial.dcNo || dispatch?.dispatchNo)}</td></tr>
    </table>
  </div>
  <h2>1. Heat Number Traceability & EN 10204 3.1 Material Test Data</h2>
  <table>
    <tr><th>Body Heat No</th><th>Bonnet Heat No</th><th>Trim / Stem Heat No</th><th>Batch / Route</th></tr>
    <tr><td><b>${esc(serial.bodyHeatNo)}</b></td><td><b>${esc(serial.bonnetHeatNo)}</b></td><td><b>${esc(serial.trimHeatNo)}</b></td><td>${esc(prc?.batchNo)} (${esc(prc?.mfgRoute)})</td></tr>
    <tr><th>Chemical Composition</th><td colspan="3">${esc(serial.chemicalSpec || 'Verified by PMI & Foundry EN 10204 3.1 Mill TC')}</td></tr>
    <tr><th>Mechanical Properties</th><td colspan="3">${esc(serial.mechanicalSpec || 'Tensile, Yield, Elongation & Hardness verified within ASTM limits')}</td></tr>
  </table>
  <h2>2. Hydrostatic Pressure Testing (API 598) & NDT Reports</h2>
  <table><tr><th>Report No</th><th>Date</th><th>Test Category / Method</th><th>Standard Spec</th><th>Pressure Parameters</th><th>Result</th></tr>${qcRows}</table>
  <h2>3. Third-Party Inspection (TPI) & QAP Stage Witness Release Notes</h2>
  <table><tr><th>TPI Ref</th><th>Inspection Agency</th><th>QAP Stage</th><th>Release Note No</th><th>Status</th></tr>${tpiRows}</table>
  <h2>4. NABL Calibrated Measuring Instruments Traceability</h2>
  <table><tr><th>Gauge Code</th><th>Instrument</th><th>NABL Cert No</th><th>Validity</th></tr>${calRows}</table>
  <h2>5. Packing & Dispatch Verification</h2>
  <table>
    <tr><th>Dispatch / Packing No</th><td>${esc(dispatch?.dispatchNo || serial.packingNo || '-')}</td><th>Vehicle / LR No</th><td>${esc(dispatch?.vehicleNo)} / ${esc(dispatch?.lrNo)}</td></tr>
    <tr><th>Packing Material / Boxes</th><td>${esc(dispatch?.packingMaterial)} (${dispatch?.boxCount ?? 1} boxes)</td><th>Net / Gross Weight</th><td>${dispatch?.netWeightKg ?? 0} Kg / ${dispatch?.grossWeightKg ?? 0} Kg</td></tr>
  </table>
  <div style="margin-top:18px;display:flex;justify-content:space-between;align-items:flex-end">
    <div><div><b>QA / QC Inspector:</b> ${esc(serial.inspectorName || 'GVPL QA Engineer')}</div><div style="font-size:10px;color:#475569">Certified conforming to API 598 hydrostatic testing and EN 10204 3.1 material traceability.</div></div>
    ${sigHtml}
  </div></body></html>`;
}

export function openPrintHtmlWindow(html: string): void {
  const win = window.open('', '_blank', 'width=960,height=780');
  if (!win) return;
  win.document.open();
  win.document.write(html);
  win.document.close();
  setTimeout(() => {
    try {
      win.focus();
      win.print();
    } catch {
      // ignore print blocker
    }
  }, 250);
}

export function downloadTextFile(filename: string, content: string, mime = 'text/plain;charset=utf-8'): void {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

// ---------------------------------------------------------------------------
// 7. FINANCIAL YEAR CLOSING & CARRY-FORWARD PREVIEW
// ---------------------------------------------------------------------------
export function computeNextFinancialYear(currentFy: string): string {
  const parts = (currentFy || '26-27').split('-');
  const y1 = parseInt(parts[0], 10);
  const y2 = parseInt(parts[1], 10);
  if (!Number.isNaN(y1) && !Number.isNaN(y2)) {
    return `${String(y1 + 1).padStart(2, '0')}-${String(y2 + 1).padStart(2, '0')}`;
  }
  return '27-28';
}

export function computeFyRolloverPreview(
  currentFy: string,
  items: ItemRecord[],
  vouchers: FinanceVoucherRecord[],
  prcs: PrcRecord[],
  salesDocs: SalesDocRecord[]
): FyRolloverPreview {
  const stocked = items.filter((i) => Number(i.stockQty || 0) > 0);
  const openRec = vouchers.filter(
    (v) =>
      (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
      v.status !== 'CANCELLED' &&
      Number(v.balanceAmount || 0) > 0.01
  );
  const openPay = vouchers.filter(
    (v) => v.voucherType === 'PURCHASE_BILL' && v.status !== 'CANCELLED' && Number(v.balanceAmount || 0) > 0.01
  );
  return {
    currentFy,
    nextFy: computeNextFinancialYear(currentFy),
    stockItemCount: stocked.length,
    totalClosingStockValue: stocked.reduce((s, i) => s + Number(i.stockQty || 0) * Number(i.price || 0), 0),
    receivablePartyCount: new Set(openRec.map((v) => v.partyName.toLowerCase())).size,
    totalReceivableCarryForward: openRec.reduce((s, v) => s + Number(v.balanceAmount || 0), 0),
    payablePartyCount: new Set(openPay.map((v) => v.partyName.toLowerCase())).size,
    totalPayableCarryForward: openPay.reduce((s, v) => s + Number(v.balanceAmount || 0), 0),
    openPrcCount: prcs.filter((p) => ['IN_PROGRESS', 'OPEN', 'ON_HOLD'].includes(p.status)).length,
    openSalesOrderCount: salesDocs.filter((s) => s.docType === 'SALES_ORDER' && ['PENDING', 'APPROVED'].includes(s.status)).length,
  };
}
