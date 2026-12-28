import React, { useMemo, useState } from 'react';
import { Calendar, CheckCircle2, Download, Edit3, Plus, Printer, Trash2, Users } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { computeOperatorEfficiency, nextVoucherNo } from '../lib/enterpriseEngines';
import { nextPayrollDocNo } from '../lib/operationsLogEngine';
import {
  buildMiracleSalaryJournalCsv,
  buildPayslipHtml,
  calculateMonthlyPayrollBatch,
  currentMonthKey,
  downloadTextFile,
  fmtInr,
  openPrintHtmlWindow,
  todayDisplayDate,
} from '../lib/phase4Engines';
import { FIRESTORE_COLLECTIONS, type PayrollRecord } from '../types/erp';

type SubTab = 'SLIPS' | 'UPAD' | 'LEAVES' | 'HOLIDAYS' | 'EFFICIENCY';

export const HrPayrollPhase4Tab: React.FC = () => {
  const {
    payrollRecords,
    employees,
    allShiftAttendance,
    allFinanceVouchers,
    financialYear,
    processLogs,
    companyInfo,
    isAdmin,
    canWrite,
    canWriteModule,
    canModifyModule,
    canAccess,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();
  const canWriteHr =
    isAdmin ||
    (canWrite &&
      (canWriteModule('User Master') ||
        canWriteModule('Account Master') ||
        canWriteModule('Configuration') ||
        canAccess('gen:hr:payroll', 'W')));
  const canModifyHr =
    isAdmin ||
    (canWrite &&
      (canModifyModule('User Master') ||
        canModifyModule('Account Master') ||
        canModifyModule('Configuration') ||
        canAccess('gen:hr:payroll', 'M')));
  const canDelete = isAdmin;

  const [subTab, setSubTab] = useState<SubTab>('SLIPS');
  const [monthKey, setMonthKey] = useState<string>(currentMonthKey());
  const [search, setSearch] = useState('');
  const [busyBatch, setBusyBatch] = useState(false);

  const [modalMode, setModalMode] = useState<'PAYROLL_SLIP' | 'ADVANCE_UPAD' | 'LEAVE_ENTRY' | 'HOLIDAY' | null>(null);
  const [editing, setEditing] = useState<PayrollRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  // Dialog states
  const [empName, setEmpName] = useState('');
  const [empCode, setEmpCode] = useState('');
  const [department, setDepartment] = useState('Production');
  const [recMonth, setRecMonth] = useState(currentMonthKey());
  const [recDate, setRecDate] = useState(todayDisplayDate());
  const [presentDays, setPresentDays] = useState('26');
  const [absentDays, setAbsentDays] = useState('0');
  const [otHours, setOtHours] = useState('0');
  const [basicSalary, setBasicSalary] = useState('18000');
  const [otAmount, setOtAmount] = useState('0');
  const [allowances, setAllowances] = useState('1800');
  const [advanceAmount, setAdvanceAmount] = useState('0');
  const [advanceDeducted, setAdvanceDeducted] = useState('0');
  const [pfAmount, setPfAmount] = useState('1800');
  const [esicAmount, setEsicAmount] = useState('0');
  const [ptAmount, setPtAmount] = useState('200');
  const [leaveType, setLeaveType] = useState('CL');
  const [fromDate, setFromDate] = useState(todayDisplayDate());
  const [toDate, setToDate] = useState(todayDisplayDate());
  const [leaveDays, setLeaveDays] = useState('1');
  const [paymentMode, setPaymentMode] = useState('BANK');
  const [remark, setRemark] = useState('');

  const openModal = (mode: 'PAYROLL_SLIP' | 'ADVANCE_UPAD' | 'LEAVE_ENTRY' | 'HOLIDAY', rec: PayrollRecord | null = null) => {
    setErr(null);
    setEditing(rec);
    setModalMode(mode);
    setEmpName(rec?.employeeName || '');
    setEmpCode(rec?.empCode || '');
    setDepartment(rec?.department || (mode === 'HOLIDAY' ? 'ALL PLANT' : 'Production'));
    setRecMonth(rec?.monthKey || (monthKey.toUpperCase() === 'ALL' ? currentMonthKey() : monthKey));
    setRecDate(rec?.recordDate || todayDisplayDate());
    setPresentDays(String(rec?.presentDays ?? 26));
    setAbsentDays(String(rec?.absentDays ?? 0));
    setOtHours(String(rec?.otHours ?? 0));
    setBasicSalary(String(rec?.basicSalary ?? 18000));
    setOtAmount(String(rec?.otAmount ?? 0));
    setAllowances(String(rec?.allowances ?? 1800));
    setAdvanceAmount(String(rec?.advanceAmount ?? 0));
    setAdvanceDeducted(String(rec?.advanceDeducted ?? 0));
    setPfAmount(String(rec?.pfAmount ?? 1800));
    setEsicAmount(String(rec?.esicAmount ?? 0));
    setPtAmount(String(rec?.ptAmount ?? 200));
    setLeaveType(rec?.leaveType || 'CL');
    setFromDate(rec?.fromDate || todayDisplayDate());
    setToDate(rec?.toDate || todayDisplayDate());
    setLeaveDays(String(rec?.leaveDays ?? 1));
    setPaymentMode(rec?.paymentMode || (mode === 'ADVANCE_UPAD' ? 'CASH' : 'BANK'));
    setRemark(rec?.remark || '');
  };

  const q = search.trim().toLowerCase();
  const slips = useMemo(
    () =>
      payrollRecords.filter(
        (r) =>
          r.recordType === 'PAYROLL_SLIP' &&
          (!monthKey || monthKey.toUpperCase() === 'ALL' || r.monthKey === monthKey.trim()) &&
          (!q ||
            r.employeeName.toLowerCase().includes(q) ||
            r.empCode.toLowerCase().includes(q) ||
            r.docNo.toLowerCase().includes(q))
      ),
    [payrollRecords, monthKey, q]
  );
  const upads = useMemo(
    () =>
      payrollRecords.filter(
        (r) =>
          r.recordType === 'ADVANCE_UPAD' &&
          (!q || r.employeeName.toLowerCase().includes(q) || r.empCode.toLowerCase().includes(q) || r.docNo.toLowerCase().includes(q))
      ),
    [payrollRecords, q]
  );
  const leaves = useMemo(
    () =>
      payrollRecords.filter(
        (r) =>
          r.recordType === 'LEAVE_ENTRY' &&
          (!q || r.employeeName.toLowerCase().includes(q) || r.leaveType.toLowerCase().includes(q) || r.docNo.toLowerCase().includes(q))
      ),
    [payrollRecords, q]
  );
  const holidays = useMemo(
    () =>
      payrollRecords.filter(
        (r) =>
          r.recordType === 'HOLIDAY' &&
          (!q || r.remark.toLowerCase().includes(q) || r.recordDate.toLowerCase().includes(q))
      ),
    [payrollRecords, q]
  );
  const operatorRows = useMemo(() => {
    const all = computeOperatorEfficiency(processLogs);
    return q ? all.filter((o) => o.operatorName.toLowerCase().includes(q) || o.primaryMachine.toLowerCase().includes(q)) : all;
  }, [processLogs, q]);

  const handleAutoGenerateMonth = async () => {
    if (busyBatch) return;
    const mk = !monthKey.trim() || monthKey.trim().toUpperCase() === 'ALL' ? currentMonthKey() : monthKey.trim();
    setBusyBatch(true);
    try {
      const batch = calculateMonthlyPayrollBatch(mk, employees, allShiftAttendance, payrollRecords);
      const existingNames = new Set(
        payrollRecords.filter((p) => p.recordType === 'PAYROLL_SLIP' && p.monthKey === mk).map((p) => p.employeeName.trim().toLowerCase())
      );
      let created = 0;
      for (const slip of batch) {
        if (!existingNames.has(slip.employeeName.trim().toLowerCase())) {
          await saveRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, null, slip, 'HR & Payroll', slip.docNo);
          created++;
        }
      }
      notify(
        created > 0
          ? `Auto-generated ${created} monthly salary slip(s) for ${mk}.`
          : `All active employees already have salary slips for ${mk}.`,
        created > 0 ? 'success' : 'info'
      );
    } finally {
      setBusyBatch(false);
    }
  };

  const handleSaveModal = async () => {
    if (!modalMode || saving) return;
    if (modalMode === 'HOLIDAY' && (!remark.trim() || !recDate.trim())) {
      setErr('Holiday name and date are required.');
      return;
    }
    if (modalMode !== 'HOLIDAY' && !empName.trim()) {
      setErr('Employee name is required.');
      return;
    }
    setErr(null);
    setSaving(true);
    try {
      const pref = modalMode === 'ADVANCE_UPAD' ? 'UPD' : modalMode === 'LEAVE_ENTRY' ? 'LV' : modalMode === 'HOLIDAY' ? 'HOL' : 'SAL';
      const mk = recMonth.trim() || currentMonthKey();
      const docNo = editing?.docNo || nextPayrollDocNo(pref, mk, payrollRecords);
      const basic = Number(basicSalary) || 0;
      const ot = Number(otAmount) || 0;
      const allow = Number(allowances) || 0;
      const gross = basic + ot + allow;
      const pf = Number(pfAmount) || 0;
      const esic = Number(esicAmount) || 0;
      const pt = Number(ptAmount) || 0;
      const advDed = Number(advanceDeducted) || 0;
      const net = Math.max(0, gross - pf - esic - pt - advDed);

      const payload: Omit<PayrollRecord, 'id' | 'memberUids' | 'createdBy'> = {
        recordType: modalMode,
        docNo,
        monthKey: mk,
        recordDate: recDate.trim() || todayDisplayDate(),
        empCode: empCode.trim(),
        employeeName: modalMode === 'HOLIDAY' ? remark.trim() : empName.trim(),
        department: department.trim() || 'Production',
        presentDays: Number(presentDays) || 0,
        absentDays: Number(absentDays) || 0,
        leaveDays: Number(leaveDays) || 0,
        otHours: Number(otHours) || 0,
        basicSalary: basic,
        otAmount: ot,
        allowances: allow,
        grossSalary: gross,
        advanceAmount: Number(advanceAmount) || 0,
        advanceDeducted: advDed,
        pfAmount: pf,
        esicAmount: esic,
        ptAmount: pt,
        otherDeductions: editing?.otherDeductions || 0,
        netPayable: net,
        paymentMode,
        paymentRef: editing?.paymentRef || '',
        leaveType,
        fromDate: fromDate.trim(),
        toDate: toDate.trim(),
        status:
          editing?.status ||
          (modalMode === 'ADVANCE_UPAD' ? 'OPEN' : modalMode === 'LEAVE_ENTRY' ? 'PENDING' : modalMode === 'HOLIDAY' ? 'DECLARED' : 'GENERATED'),
        remark: remark.trim(),
      };
      await saveRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, editing?.id || null, payload, 'HR & Payroll', docNo);
      setModalMode(null);
      setEditing(null);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Failed to save record.');
    } finally {
      setSaving(false);
    }
  };

  const totalNet = slips.reduce((s, r) => s + Number(r.netPayable || 0), 0);
  const totalGross = slips.reduce((s, r) => s + Number(r.grossSalary || 0), 0);
  const totalStat = slips.reduce((s, r) => s + Number(r.pfAmount || 0) + Number(r.esicAmount || 0) + Number(r.ptAmount || 0), 0);
  const totalOpenUpad = upads.filter((u) => u.status !== 'SETTLED').reduce((s, u) => s + Math.max(0, Number(u.advanceAmount || 0) - Number(u.advanceDeducted || 0)), 0);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {(
            [
              ['SLIPS', `Salary Slips (${slips.length})`],
              ['UPAD', `Upad / Advance (${upads.length})`],
              ['LEAVES', `Leave Approvals (${leaves.length})`],
              ['HOLIDAYS', `Holidays (${holidays.length})`],
              ['EFFICIENCY', `Operator Efficiency (${operatorRows.length})`],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => {
                setSubTab(id);
                setSearch('');
              }}
              className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                subTab === id
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
        <input
          type="text"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search employee / doc..."
          className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] w-56"
        />
      </div>

      {subTab === 'SLIPS' && (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Net Payroll Payable</div>
              <div className="mt-1 text-xl font-mono font-bold text-[var(--gvpl-accent)]">INR {fmtInr(totalNet)}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">{slips.length} slip(s) • Gross INR {fmtInr(totalGross)}</div>
            </div>
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">PF 12% + ESIC 0.75% + PT</div>
              <div className="mt-1 text-xl font-mono font-bold text-emerald-600">INR {fmtInr(totalStat)}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">Statutory deductions</div>
            </div>
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Open Upad Recoverable</div>
              <div className="mt-1 text-xl font-mono font-bold text-amber-600">INR {fmtInr(totalOpenUpad)}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">Auto-deducted up to 40% net</div>
            </div>
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
            <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Monthly Salary Slips (OT 1.5x + Upad + PF/ESIC/PT)</h3>
                <p className="text-xs text-[var(--gvpl-text-meta)]">Persist monthly payroll slips to Firestore, print official payslips, and export Miracle Salary Journals.</p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <input
                  type="text"
                  value={monthKey}
                  onChange={(e) => setMonthKey(e.target.value)}
                  placeholder="YYYY-MM or ALL"
                  className="px-2.5 py-1.5 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-28"
                />
                {canWriteHr && (
                  <>
                    <button
                      type="button"
                      disabled={busyBatch}
                      onClick={() => void handleAutoGenerateMonth()}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50"
                    >
                      <Users className="w-3.5 h-3.5" />
                      {busyBatch ? 'Generating...' : 'Auto-Generate Month'}
                    </button>
                    <button
                      type="button"
                      onClick={() => openModal('PAYROLL_SLIP')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    >
                      <Plus className="w-3.5 h-3.5" /> Manual Slip
                    </button>
                  </>
                )}
                <button
                  type="button"
                  onClick={() => {
                    const mk = monthKey.trim().toUpperCase() === 'ALL' ? '' : monthKey.trim();
                    downloadTextFile(
                      `Miracle_Salary_Journal_${mk || 'ALL'}.csv`,
                      buildMiracleSalaryJournalCsv(payrollRecords, mk),
                      'text/csv;charset=utf-8'
                    );
                    notify('Downloaded Miracle Salary Journal CSV.', 'success');
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                >
                  <Download className="w-3.5 h-3.5" /> Miracle Salary CSV
                </button>
              </div>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]/70 border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                  <tr>
                    <th className="px-3 py-2 text-left">Slip / Month</th>
                    <th className="px-3 py-2 text-left">Employee</th>
                    <th className="px-3 py-2 text-center">P/A/L &amp; OT</th>
                    <th className="px-3 py-2 text-right">Gross INR</th>
                    <th className="px-3 py-2 text-right">PF+ESIC+PT</th>
                    <th className="px-3 py-2 text-right">Upad Ded</th>
                    <th className="px-3 py-2 text-right">Net Payable</th>
                    <th className="px-3 py-2 text-center">Status</th>
                    <th className="px-3 py-2 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {slips.length === 0 ? (
                    <tr>
                      <td colSpan={9} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                        No salary slips saved for {monthKey || 'ALL'}. Click "Auto-Generate Month" to generate slips for all active employees.
                      </td>
                    </tr>
                  ) : (
                    slips.map((s) => (
                      <tr key={s.id} className="hover:bg-[var(--gvpl-header)]/40">
                        <td className="px-3 py-2 font-mono">
                          <div className="font-bold text-[var(--gvpl-accent)]">{s.docNo}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">{s.monthKey}</div>
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-semibold">{s.employeeName}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">{s.empCode} • {s.department}</div>
                        </td>
                        <td className="px-3 py-2 text-center font-mono">
                          {s.presentDays}/{s.absentDays}/{s.leaveDays}d • {s.otHours}h
                        </td>
                        <td className="px-3 py-2 text-right font-mono">{fmtInr(s.grossSalary)}</td>
                        <td className="px-3 py-2 text-right font-mono">{fmtInr(s.pfAmount + s.esicAmount + s.ptAmount)}</td>
                        <td className="px-3 py-2 text-right font-mono text-amber-600">{fmtInr(s.advanceDeducted)}</td>
                        <td className="px-3 py-2 text-right font-mono font-bold text-emerald-600">INR {fmtInr(s.netPayable)}</td>
                        <td className="px-3 py-2 text-center"><StatusBadge label={s.status} /></td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'slip-pdf',
                                label: 'Print Payslip PDF',
                                shortLabel: 'PDF',
                                icon: <Printer className="w-3 h-3" />,
                                inlineClassName: 'px-2 py-1 rounded border border-[var(--gvpl-border)] text-[11px] font-semibold inline-flex items-center gap-1',
                                onClick: () => openPrintHtmlWindow(buildPayslipHtml(companyInfo, s)),
                              },
                              {
                                id: 'slip-edit',
                                label: 'Edit Payslip',
                                shortLabel: 'Edit',
                                icon: <Edit3 className="w-3 h-3" />,
                                inlineClassName: 'px-2 py-1 rounded border border-[var(--gvpl-border)] text-[11px] font-semibold inline-flex items-center gap-1',
                                hidden: !(canModifyHr && s.status !== 'PAID'),
                                onClick: () => openModal('PAYROLL_SLIP', s),
                              },
                              {
                                id: 'slip-paid',
                                label: 'Mark Salary Paid',
                                shortLabel: 'Paid',
                                tone: 'success',
                                inlineClassName: 'px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold',
                                hidden: !(canModifyHr && s.status !== 'PAID'),
                                onClick: async () => {
                                  const ref = `NEFT-${todayDisplayDate()}`;
                                  await saveRecord(
                                    FIRESTORE_COLLECTIONS.PAYROLL_RECORDS,
                                    s.id,
                                    { ...s, status: 'PAID', paymentRef: ref },
                                    'HR & Payroll',
                                    s.docNo
                                  );
                                  if (
                                    Number(s.netPayable || 0) > 0 &&
                                    !allFinanceVouchers.some(
                                      (v) => v.voucherType === 'PAYMENT' && (v.refDocNo || '').toUpperCase() === (s.docNo || '').toUpperCase()
                                    )
                                  ) {
                                    const payNo = nextVoucherNo(allFinanceVouchers, 'PAYMENT', financialYear);
                                    await saveRecord(
                                      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
                                      null,
                                      {
                                        voucherType: 'PAYMENT',
                                        voucherNo: payNo,
                                        voucherDate: todayDisplayDate(),
                                        partyName: `Salary Payable - ${s.employeeName}`,
                                        partyType: 'EMPLOYEE',
                                        gstType: 'EXEMPT',
                                        refDocNo: s.docNo,
                                        subTotal: s.netPayable,
                                        netAmount: s.netPayable,
                                        paidAmount: s.netPayable,
                                        balanceAmount: 0,
                                        paymentMode: s.paymentMode || 'BANK',
                                        paymentRef: ref,
                                        status: 'PAID',
                                        remark: `Auto-posted on Salary Mark Paid (${s.monthKey})`,
                                      },
                                      'Accounts & Billing',
                                      payNo
                                    );
                                  }
                                },
                              },
                              {
                                id: 'slip-del',
                                label: 'Delete Payslip',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1 text-rose-600',
                                hidden: !canDelete,
                                onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, s.id, 'HR & Payroll', s.docNo),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {subTab === 'UPAD' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Employee Upad / Advance Ledger</h3>
              <p className="text-xs text-[var(--gvpl-text-meta)]">Open Upad balance: INR {fmtInr(totalOpenUpad)} (auto-recovered in Monthly Payroll).</p>
            </div>
            {canWriteHr && (
              <button
                type="button"
                onClick={() => openModal('ADVANCE_UPAD')}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Issue Upad / Advance
              </button>
            )}
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/70 border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2 text-left">Doc No / Date</th>
                  <th className="px-3 py-2 text-left">Employee</th>
                  <th className="px-3 py-2 text-right">Advance INR</th>
                  <th className="px-3 py-2 text-right">Deducted</th>
                  <th className="px-3 py-2 text-right">Balance</th>
                  <th className="px-3 py-2 text-center">Status</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {upads.length === 0 ? (
                  <tr><td colSpan={7} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">No Upad entries logged yet.</td></tr>
                ) : (
                  upads.map((u) => {
                    const bal = Math.max(0, Number(u.advanceAmount || 0) - Number(u.advanceDeducted || 0));
                    return (
                      <tr key={u.id}>
                        <td className="px-3 py-2 font-mono">{u.docNo} • {u.recordDate}</td>
                        <td className="px-3 py-2 font-semibold">{u.employeeName} ({u.empCode})</td>
                        <td className="px-3 py-2 text-right font-mono">{fmtInr(u.advanceAmount)}</td>
                        <td className="px-3 py-2 text-right font-mono">{fmtInr(u.advanceDeducted)}</td>
                        <td className="px-3 py-2 text-right font-mono font-bold text-amber-600">{fmtInr(bal)}</td>
                        <td className="px-3 py-2 text-center"><StatusBadge label={u.status} /></td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'upad-settle',
                                label: 'Mark Settled',
                                tone: 'success',
                                inlineClassName: 'px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold',
                                hidden: !(canWrite && u.status !== 'SETTLED'),
                                onClick: () =>
                                  void saveRecord(
                                    FIRESTORE_COLLECTIONS.PAYROLL_RECORDS,
                                    u.id,
                                    { ...u, status: 'SETTLED', advanceDeducted: u.advanceAmount },
                                    'HR & Payroll',
                                    u.docNo
                                  ),
                              },
                              {
                                id: 'upad-del',
                                label: 'Delete Upad Entry',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1 text-rose-600',
                                hidden: !canDelete,
                                onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, u.id, 'HR & Payroll', u.docNo),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {subTab === 'LEAVES' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Leave Requests &amp; Admin Approvals</h3>
              <p className="text-xs text-[var(--gvpl-text-meta)]">Approved CL/SL/EL days are synchronized with Monthly Payroll calculation.</p>
            </div>
            {canWriteHr && (
              <button
                type="button"
                onClick={() => openModal('LEAVE_ENTRY')}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Apply Leave
              </button>
            )}
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/70 border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2 text-left">Ref / Month</th>
                  <th className="px-3 py-2 text-left">Employee</th>
                  <th className="px-3 py-2 text-center">Type &amp; Days</th>
                  <th className="px-3 py-2 text-left">Dates / Reason</th>
                  <th className="px-3 py-2 text-center">Status</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {leaves.length === 0 ? (
                  <tr><td colSpan={6} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">No leave entries submitted.</td></tr>
                ) : (
                  leaves.map((l) => (
                    <tr key={l.id}>
                      <td className="px-3 py-2 font-mono">{l.docNo} ({l.monthKey})</td>
                      <td className="px-3 py-2 font-semibold">{l.employeeName}</td>
                      <td className="px-3 py-2 text-center font-mono">{l.leaveType} • {l.leaveDays}d</td>
                      <td className="px-3 py-2">{l.fromDate} → {l.toDate} • {l.remark || '-'}</td>
                      <td className="px-3 py-2 text-center"><StatusBadge label={l.status} /></td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'leave-approve',
                              label: 'Approve Leave',
                              shortLabel: 'Approve',
                              icon: <CheckCircle2 className="w-3 h-3" />,
                              tone: 'success',
                              inlineClassName: 'px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold inline-flex items-center gap-1',
                              hidden: !(isAdmin && l.status === 'PENDING'),
                              onClick: () =>
                                void saveRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, l.id, { ...l, status: 'APPROVED' }, 'HR & Payroll', l.docNo),
                            },
                            {
                              id: 'leave-reject',
                              label: 'Reject Leave',
                              shortLabel: 'Reject',
                              tone: 'danger',
                              inlineClassName: 'px-2 py-1 rounded border border-rose-400 text-rose-600 text-[11px] font-semibold',
                              hidden: !(isAdmin && l.status === 'PENDING'),
                              onClick: () =>
                                void saveRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, l.id, { ...l, status: 'REJECTED' }, 'HR & Payroll', l.docNo),
                            },
                            {
                              id: 'leave-del',
                              label: `Delete leave ${l.docNo}`,
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1 text-rose-600',
                              hidden: !canDelete,
                              onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, l.id, 'HR & Payroll', l.docNo),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {subTab === 'HOLIDAYS' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex items-center gap-2">
              <Calendar className="w-4 h-4 text-[var(--gvpl-accent)]" />
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">GVPL Plant Holiday Calendar</h3>
            </div>
            {(isAdmin || canWriteHr) && (
              <button
                type="button"
                onClick={() => openModal('HOLIDAY')}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Add Holiday
              </button>
            )}
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/70 border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2 text-left">Date</th>
                  <th className="px-3 py-2 text-left">Holiday / Occasion</th>
                  <th className="px-3 py-2 text-left">Scope</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {holidays.length === 0 ? (
                  <tr><td colSpan={4} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">No plant holidays declared yet.</td></tr>
                ) : (
                  holidays.map((h) => (
                    <tr key={h.id}>
                      <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{h.recordDate}</td>
                      <td className="px-3 py-2 font-semibold">{h.remark || h.employeeName}</td>
                      <td className="px-3 py-2"><StatusBadge label={h.department || 'ALL PLANT'} /></td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'hol-del',
                              label: 'Delete Holiday',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1 text-rose-600',
                              hidden: !canDelete,
                              onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, h.id, 'HR & Payroll', h.docNo),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {subTab === 'EFFICIENCY' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Operator Efficiency Leaderboard</h3>
            <p className="text-xs text-[var(--gvpl-text-meta)]">Ranked by Accepted Qty from shop-floor Production Process Logs.</p>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/70 border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2 text-center">Rank</th>
                  <th className="px-3 py-2 text-left">Operator</th>
                  <th className="px-3 py-2 text-left">Primary Machine</th>
                  <th className="px-3 py-2 text-right">Accepted</th>
                  <th className="px-3 py-2 text-right">Rejected</th>
                  <th className="px-3 py-2 text-right">Yield %</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {operatorRows.length === 0 ? (
                  <tr><td colSpan={6} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">No Production Process Logs with operator names recorded yet.</td></tr>
                ) : (
                  operatorRows.map((op, idx) => (
                    <tr key={op.operatorName}>
                      <td className="px-3 py-2 text-center font-mono font-bold">#{idx + 1}</td>
                      <td className="px-3 py-2 font-semibold">{op.operatorName}</td>
                      <td className="px-3 py-2">{op.primaryMachine}</td>
                      <td className="px-3 py-2 text-right font-mono text-emerald-600">{op.acceptedQty.toFixed(0)}</td>
                      <td className="px-3 py-2 text-right font-mono text-rose-600">{op.rejectedQty.toFixed(0)}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold">{op.qualityYieldPct.toFixed(1)}%</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <Modal
        open={Boolean(modalMode)}
        onClose={() => !saving && setModalMode(null)}
        title={
          modalMode === 'ADVANCE_UPAD'
            ? 'Issue Worker Upad / Advance'
            : modalMode === 'LEAVE_ENTRY'
              ? 'Apply Employee Leave'
              : modalMode === 'HOLIDAY'
                ? 'Declare Factory Holiday'
                : editing
                  ? `Edit Salary Slip (${editing.docNo})`
                  : 'Create Manual Salary Slip'
        }
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setModalMode(null)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Save Record" onClick={handleSaveModal} />
          </>
        }
      >
        <div className="space-y-3">
          <InlineFormError message={err} />
          {modalMode !== 'HOLIDAY' && (
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <SearchableSelect
                  label="Employee *"
                  value={empName}
                  options={employees.map((e) => ({ value: e.name, label: `${e.name} (${e.empCode})`, sublabel: e.department }))}
                  onChange={(v) => {
                    setEmpName(v);
                    const found = employees.find((e) => e.name === v);
                    if (found) {
                      setEmpCode(found.empCode);
                      setDepartment(found.department || 'Production');
                    }
                  }}
                  allowCustom
                />
              </div>
              <Field label="Month (YYYY-MM)" value={recMonth} onChange={setRecMonth} mono />
            </div>
          )}

          {modalMode === 'PAYROLL_SLIP' && (
            <>
              <div className="grid grid-cols-3 gap-3">
                <Field label="Present Days" value={presentDays} onChange={setPresentDays} type="number" />
                <Field label="Absent Days" value={absentDays} onChange={setAbsentDays} type="number" />
                <Field label="OT Hours" value={otHours} onChange={setOtHours} type="number" />
              </div>
              <div className="grid grid-cols-3 gap-3">
                <Field label="Earned Basic (INR)" value={basicSalary} onChange={setBasicSalary} type="number" />
                <Field label="OT Amount (INR)" value={otAmount} onChange={setOtAmount} type="number" />
                <Field label="Allowances (INR)" value={allowances} onChange={setAllowances} type="number" />
              </div>
              <div className="grid grid-cols-4 gap-3">
                <Field label="EPF 12%" value={pfAmount} onChange={setPfAmount} type="number" />
                <Field label="ESIC 0.75%" value={esicAmount} onChange={setEsicAmount} type="number" />
                <Field label="Gujarat PT" value={ptAmount} onChange={setPtAmount} type="number" />
                <Field label="Upad Ded." value={advanceDeducted} onChange={setAdvanceDeducted} type="number" />
              </div>
            </>
          )}

          {modalMode === 'ADVANCE_UPAD' && (
            <div className="grid grid-cols-3 gap-3">
              <Field label="Upad / Advance Amount (INR) *" value={advanceAmount} onChange={setAdvanceAmount} type="number" />
              <SelectField label="Payment Mode" value={paymentMode} options={['CASH', 'BANK', 'UPI']} onChange={setPaymentMode} />
              <Field label="Date (dd-MM-yyyy)" value={recDate} onChange={setRecDate} />
            </div>
          )}

          {modalMode === 'LEAVE_ENTRY' && (
            <div className="grid grid-cols-4 gap-3">
              <SelectField label="Leave Type" value={leaveType} options={['CL', 'SL', 'EL', 'LWP']} onChange={setLeaveType} />
              <Field label="Days" value={leaveDays} onChange={setLeaveDays} type="number" />
              <Field label="From Date" value={fromDate} onChange={setFromDate} />
              <Field label="To Date" value={toDate} onChange={setToDate} />
            </div>
          )}

          {modalMode === 'HOLIDAY' && (
            <div className="grid grid-cols-2 gap-3">
              <Field label="Holiday Date (dd-MM-yyyy) *" value={recDate} onChange={setRecDate} />
              <Field label="Scope / Department" value={department} onChange={setDepartment} />
            </div>
          )}

          <Field label={modalMode === 'HOLIDAY' ? 'Holiday Name / Occasion *' : 'Remark / Reason'} value={remark} onChange={setRemark} />
        </div>
      </Modal>
    </div>
  );
};
