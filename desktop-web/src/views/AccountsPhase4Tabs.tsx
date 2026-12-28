import React, { useMemo, useState } from 'react';
import { CheckCircle2, Download, FileCheck2, Lock, Pencil, Plus, Printer, QrCode, RotateCcw, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type BankingComplianceRecord, type FinanceVoucherRecord } from '../types/erp';
import {
  buildMiracleTdsJournalCsv,
  buildNicEInvoiceJson,
  computeOrderJobCosting,
  downloadTextFile,
  fmtInr,
  todayDisplayDate,
} from '../lib/phase4Engines';
import {
  type AccountsGstCapabilities,
  SETTLEABLE_TYPES,
  VALID_TDS_SECTIONS,
  hasIrn,
  isVoucherCancelled,
  isVoucherPaid,
  nextBankingDocNo,
  nextVoucherDocNo,
  normalizeIsoDate,
  round2,
  validateEInvoiceIrn,
  validatePdcBankEntry,
  validateSettlement,
  validateTdsTcsEntry,
} from '../lib/accountsGstValidation';
import { formatDmy } from '../lib/enterpriseEngines';
import { printGstTaxInvoiceWeb } from '../lib/thermalLabelsAndMtcPrint';
import { AdaptiveRowActions, Modal } from '../components/UiPrimitives';

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function defaultTdsRate(section: string): string {
  switch (section) {
    case '194C': return '2.0';
    case '194J': return '10.0';
    case '194I': return '10.0';
    case '194A': return '10.0';
    case '194H': return '5.0';
    case '194Q': return '0.1';
    case '206C': return '1.0';
    case '206C(1H)': return '0.1';
    default: return '1.0';
  }
}

export const EInvoiceTab: React.FC<{ search: string; caps?: AccountsGstCapabilities }> = ({ search, caps: propCaps }) => {
  const { financeVouchers, parties, companyInfo, financialYear, isAdmin, canModifyModule, updateVoucherEInvoice, notify } = useErp();
  const caps: AccountsGstCapabilities = propCaps ?? {
    canWrite: false,
    canModify: canModifyModule('Account Master'),
    canDelete: false,
    isAdmin,
  };

  const [editing, setEditing] = useState<FinanceVoucherRecord | null>(null);
  const [irnNo, setIrnNo] = useState('');
  const [ackNo, setAckNo] = useState('');
  const [ackDate, setAckDate] = useState('');
  const [signedQrText, setSignedQrText] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [formWarnings, setFormWarnings] = useState<string[]>([]);

  const q = search.trim().toLowerCase();
  const eligible = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          ['SALES_INVOICE', 'EXPORT_INVOICE', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) &&
          !isVoucherCancelled(v) &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q) || (v.irnNo || '').toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const openEdit = (v: FinanceVoucherRecord) => {
    setEditing(v);
    setIrnNo(v.irnNo || '');
    setAckNo(v.ackNo || '');
    setAckDate(normalizeIsoDate(v.ackDate || todayIso()));
    setSignedQrText(v.signedQrText || '');
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
  };

  const handleSaveIrn = async () => {
    if (!editing) return;
    if (!caps.canModify && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master modify access required for e-Invoice IRN.']);
      return;
    }
    const cleanIrn = irnNo.trim();
    const cleanAck = ackNo.trim();
    const cleanDate = normalizeIsoDate(ackDate.trim());
    const check = validateEInvoiceIrn({
      voucher: editing,
      irnNo: cleanIrn,
      ackNo: cleanAck,
      ackDate: cleanDate,
      isAdmin: caps.isAdmin,
      overrideReason,
    });
    setFormErrors(check.hardErrors);
    setFormWarnings(check.softWarnings);
    if (!check.isValid) return;

    await updateVoucherEInvoice(
      editing.id,
      editing.voucherNo,
      { irnNo: cleanIrn, ackNo: cleanAck, ackDate: cleanDate, signedQrText: signedQrText.trim() },
      overrideReason.trim()
    );
    setEditing(null);
  };

  return (
    <div className="space-y-3">
      <div className="p-4 rounded-xl border border-blue-200 bg-blue-50/70 dark:bg-blue-950/30 dark:border-blue-800 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-bold text-slate-900 dark:text-white">NIC India e-Invoice v1.1 Bulk JSON & IRN Register</h3>
          <p className="text-xs text-slate-600 dark:text-slate-300">
            Export NIC v1.1 JSON for einvoice1.gst.gov.in bulk upload, then save the 64-character SHA-256 IRN, Ack No & Signed QR onto each voucher.
          </p>
        </div>
        <button
          onClick={() => {
            const json = buildNicEInvoiceJson(companyInfo, eligible, parties);
            downloadTextFile(`GVPL_NIC_eInvoice_FY${financialYear}.json`, json, 'application/json');
            notify(`Exported NIC e-Invoice v1.1 JSON for ${eligible.length} invoice(s).`, 'success');
          }}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
        >
          <Download className="w-4 h-4" /> Export NIC e-Invoice JSON ({eligible.length})
        </button>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
            <tr>
              <th className="p-2.5 text-left">Invoice No</th>
              <th className="p-2.5 text-left">Date</th>
              <th className="p-2.5 text-left">Party</th>
              <th className="p-2.5 text-right">Net Amount</th>
              <th className="p-2.5 text-left">IRN / Ack Status</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {eligible.map((inv) => {
              const p = parties.find((x) => x.companyName.toLowerCase() === inv.partyName.toLowerCase());
              const irnPresent = hasIrn(inv);
              const canEditIrn = irnPresent ? caps.isAdmin : caps.canModify || caps.isAdmin;
              return (
                <tr key={inv.id}>
                  <td className="p-2.5 font-semibold">{inv.voucherNo}</td>
                  <td className="p-2.5">{inv.voucherDate}</td>
                  <td className="p-2.5">{inv.partyName}</td>
                  <td className="p-2.5 text-right font-semibold">{inv.isExport ? `${inv.currency || 'USD'} ` : 'INR '}{fmtInr(inv.netAmount)}</td>
                  <td className="p-2.5">
                    {irnPresent ? (
                      <div>
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-indigo-100 text-indigo-800 dark:bg-indigo-900/50 dark:text-indigo-200 font-bold text-[10px]">
                          <Lock className="w-3 h-3" /> IRN LOCKED
                        </span>
                        <div className="text-[10px] text-slate-500 font-mono truncate max-w-xs">{inv.irnNo}</div>
                        <div className="text-[10px] text-slate-500">Ack: {inv.ackNo} ({inv.ackDate})</div>
                      </div>
                    ) : (
                      <span className="px-2 py-0.5 rounded bg-amber-100 text-amber-800 font-semibold text-[10px]">PENDING IRN</span>
                    )}
                  </td>
                  <td className="p-2.5 text-right space-x-1.5 whitespace-nowrap">
                    {canEditIrn && (
                      <button onClick={() => openEdit(inv)} className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-blue-50 text-blue-700 hover:bg-blue-100 font-semibold">
                        <QrCode className="w-3.5 h-3.5" /> {irnPresent ? 'Override IRN' : 'Enter IRN'}
                      </button>
                    )}
                    <button onClick={() => printGstTaxInvoiceWeb(companyInfo, inv, p)} className="inline-flex items-center gap-1 px-2 py-1 rounded bg-slate-100 text-slate-700 hover:bg-slate-200">
                      <Printer className="w-3.5 h-3.5" /> PDF
                    </button>
                  </td>
                </tr>
              );
            })}
            {eligible.length === 0 && (
              <tr>
                <td colSpan={6} className="p-8 text-center text-slate-400">
                  No active Sales Invoices, Export Invoices, or Credit/Debit Notes eligible for e-Invoice IRN yet.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal open={editing !== null} onClose={() => setEditing(null)} title={`NIC e-Invoice IRN — ${editing?.voucherNo || ''}`} maxWidthClass="max-w-lg">
        <div className="space-y-3 text-xs">
          {formErrors.length > 0 && (
            <div className="p-2.5 rounded-lg border border-rose-300 bg-rose-50 text-rose-800 dark:bg-rose-950/40 dark:border-rose-800 dark:text-rose-200 space-y-0.5">
              {formErrors.map((err, i) => <div key={i}>• {err}</div>)}
            </div>
          )}
          {formWarnings.length > 0 && (
            <div className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-800 dark:bg-amber-950/40 dark:border-amber-800 dark:text-amber-200 space-y-0.5">
              {formWarnings.map((w, i) => <div key={i}>! {w}</div>)}
            </div>
          )}
          {editing && hasIrn(editing) && (
            <div className="p-2.5 rounded-lg border border-indigo-300 bg-indigo-50 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-700 dark:text-indigo-200 space-y-1">
              <div className="font-bold">IRN Already Locked — Admin Override Reason Required</div>
              <input
                value={overrideReason}
                onChange={(e) => setOverrideReason(e.target.value)}
                placeholder="Reason for replacing existing IRN..."
                className="w-full px-2.5 py-1.5 rounded border border-indigo-300 bg-white dark:bg-slate-900"
              />
            </div>
          )}
          <div>
            <div className="flex justify-between items-center">
              <label className="font-semibold">64-Character IRN Hash (Hex) *</label>
              <span className={`font-mono text-[10px] font-bold ${irnNo.trim().length === 64 ? 'text-emerald-600' : 'text-amber-600'}`}>
                {irnNo.trim().length}/64 hex
              </span>
            </div>
            <input
              value={irnNo}
              onChange={(e) => setIrnNo(e.target.value.replace(/[^0-9a-fA-F]/g, '').slice(0, 64))}
              placeholder="SHA-256 64-character hex string"
              className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono"
            />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Acknowledgement No *</label>
              <input value={ackNo} onChange={(e) => setAckNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Ack Date *</label>
              <input type="date" value={ackDate} onChange={(e) => setAckDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div>
            <label className="font-semibold">Signed QR String (Optional)</label>
            <textarea value={signedQrText} onChange={(e) => setSignedQrText(e.target.value)} rows={3} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setEditing(null)} className="px-3 py-1.5 rounded border border-slate-300 text-xs">Cancel</button>
            <button onClick={() => void handleSaveIrn()} className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold">
              Save IRN Details
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const PdcBankReconTab: React.FC<{ search: string; caps?: AccountsGstCapabilities }> = ({ search, caps: propCaps }) => {
  const {
    bankingComplianceRecords,
    allFinanceVouchers,
    parties,
    financialYear,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    logAdminAudit,
    notify,
  } = useErp();

  const caps: AccountsGstCapabilities = propCaps ?? {
    canWrite: canWriteModule('Account Master'),
    canModify: canModifyModule('Account Master'),
    canDelete: canDeleteModule('Account Master'),
    isAdmin,
  };

  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<BankingComplianceRecord | null>(null);
  const [recordType, setRecordType] = useState<'PDC_CHEQUE' | 'BANK_RECON'>('PDC_CHEQUE');
  const [direction, setDirection] = useState<'INWARD' | 'OUTWARD'>('INWARD');
  const [partyName, setPartyName] = useState('');
  const [bankName, setBankName] = useState('HDFC Bank');
  const [chequeNo, setChequeNo] = useState('');
  const [entryDate, setEntryDate] = useState(todayIso());
  const [chequeDate, setChequeDate] = useState(todayIso());
  const [voucherRefNo, setVoucherRefNo] = useState('');
  const [amount, setAmount] = useState('');
  const [remark, setRemark] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [clearTarget, setClearTarget] = useState<{ rec: BankingComplianceRecord; voucher: FinanceVoucherRecord } | null>(null);

  const q = search.trim().toLowerCase();
  const list = useMemo(
    () =>
      bankingComplianceRecords.filter(
        (b) =>
          (b.recordType === 'PDC_CHEQUE' || b.recordType === 'BANK_RECON') &&
          (!q ||
            b.docNo.toLowerCase().includes(q) ||
            b.partyName.toLowerCase().includes(q) ||
            b.chequeNo.toLowerCase().includes(q) ||
            b.bankName.toLowerCase().includes(q) ||
            b.voucherRefNo.toLowerCase().includes(q))
      ),
    [bankingComplianceRecords, q]
  );

  const openCreate = () => {
    setEditing(null);
    setRecordType('PDC_CHEQUE');
    setDirection('INWARD');
    setPartyName('');
    setBankName('HDFC Bank');
    setChequeNo('');
    setEntryDate(todayIso());
    setChequeDate(todayIso());
    setVoucherRefNo('');
    setAmount('');
    setRemark('');
    setOverrideReason('');
    setFormErrors([]);
    setOpen(true);
  };

  const openEdit = (rec: BankingComplianceRecord) => {
    setEditing(rec);
    setRecordType(rec.recordType === 'BANK_RECON' ? 'BANK_RECON' : 'PDC_CHEQUE');
    setDirection(rec.direction === 'OUTWARD' ? 'OUTWARD' : 'INWARD');
    setPartyName(rec.partyName);
    setBankName(rec.bankName || 'HDFC Bank');
    setChequeNo(rec.chequeNo || '');
    setEntryDate(normalizeIsoDate(rec.entryDate) || todayIso());
    setChequeDate(normalizeIsoDate(rec.chequeDate) || todayIso());
    setVoucherRefNo(rec.voucherRefNo || '');
    setAmount(String(rec.amount || ''));
    setRemark(rec.remark || '');
    setOverrideReason('');
    setFormErrors([]);
    setOpen(true);
  };

  const handleSave = async () => {
    const isEdit = Boolean(editing);
    if (isEdit && editing!.status === 'BOUNCED' && !caps.isAdmin) {
      setFormErrors(['Bounced cheque is locked. Admin override required.']);
      return;
    }
    if (isEdit && !caps.canModify && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master modify access required.']);
      return;
    }
    if (!isEdit && !caps.canWrite && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master write access required.']);
      return;
    }
    const amt = Number(amount || 0);
    const docNo = isEdit ? editing!.docNo : nextBankingDocNo(recordType, financialYear, bankingComplianceRecords);
    const nextStatus =
      isEdit && editing!.status === 'BOUNCED' && overrideReason.trim()
        ? 'PENDING'
        : isEdit
          ? editing!.status
          : recordType === 'BANK_RECON'
            ? 'RECONCILED'
            : 'PENDING';
    const payload: Omit<BankingComplianceRecord, 'id' | 'memberUids' | 'createdBy'> = {
      recordType,
      docNo,
      entryDate: normalizeIsoDate(entryDate || todayIso()),
      chequeDate: recordType === 'PDC_CHEQUE' ? normalizeIsoDate(chequeDate || todayIso()) : normalizeIsoDate(chequeDate || ''),
      chequeNo: chequeNo.trim(),
      bankName: bankName.trim(),
      partyName: partyName.trim(),
      partyPan: '',
      voucherRefNo: voucherRefNo.trim(),
      direction,
      tdsSection: '',
      taxableBase: 0,
      ratePercent: 0,
      amount: Number.isFinite(amt) ? round2(amt) : 0,
      challanNo: '',
      clearedDate: recordType === 'BANK_RECON' ? (isEdit ? editing!.clearedDate || todayIso() : todayIso()) : isEdit ? editing!.clearedDate || '' : '',
      status: nextStatus,
      remark: remark.trim(),
    };
    const check = validatePdcBankEntry({
      record: { ...payload, id: editing?.id },
      existingRecords: bankingComplianceRecords,
      isEdit,
      previousRecord: editing,
      isAdmin: caps.isAdmin,
      overrideReason,
    });
    setFormErrors(check.hardErrors);
    if (!check.isValid) return;

    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      editing?.id ?? null,
      payload,
      'Banking & PDC',
      docNo
    );
    if (!savedId) return;
    if (isEdit && editing!.status === 'BOUNCED' && overrideReason.trim()) {
      await logAdminAudit('Banking & PDC', 'UPDATE', docNo, `Admin reopened bounced cheque: ${overrideReason.trim()}`);
    }
    setOpen(false);
    setEditing(null);
    notify(`${isEdit ? 'Updated' : 'Saved'} ${docNo}.`, 'success');
  };

  const handleClearClick = async (rec: BankingComplianceRecord) => {
    const refClean = String(rec.voucherRefNo || '').trim().toLowerCase();
    const matched = refClean
      ? allFinanceVouchers.find(
          (v) =>
            v.voucherNo.trim().toLowerCase() === refClean &&
            SETTLEABLE_TYPES.has(String(v.voucherType).toUpperCase()) &&
            !isVoucherCancelled(v) &&
            !isVoucherPaid(v) &&
            v.netAmount - v.paidAmount > 0.01
        )
      : undefined;
    if (matched) {
      setClearTarget({ rec, voucher: matched });
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      rec.id,
      { ...rec, status: 'CLEARED', clearedDate: todayDisplayDate() },
      'Banking & PDC',
      rec.docNo
    );
    notify(`Marked ${rec.docNo} as CLEARED.`, 'success');
  };

  const confirmClearAndSettle = async (alsoSettle: boolean) => {
    if (!clearTarget) return;
    const { rec, voucher } = clearTarget;
    if (alsoSettle) {
      const sCheck = validateSettlement({
        voucher,
        amount: rec.amount,
        paymentMode: 'CHEQUE',
        paymentRef: rec.chequeNo || rec.docNo,
      });
      if (!sCheck.isValid) {
        notify(`Cannot settle ${voucher.voucherNo}: ${sCheck.hardErrors[0]}`, 'error');
        setClearTarget(null);
        return;
      }
      const updatedId = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        voucher.id,
        {
          paidAmount: sCheck.newPaidAmount,
          balanceAmount: sCheck.newBalanceAmount,
          status: sCheck.newStatus,
          paymentMode: 'CHEQUE',
          paymentRef: rec.chequeNo || rec.docNo,
        },
        'Accounts & Billing',
        voucher.voucherNo
      );
      if (!updatedId) return;
      const contraType = voucher.voucherType === 'PURCHASE_BILL' ? 'PAYMENT' : 'RECEIPT';
      const contraNo = nextVoucherDocNo(contraType, financialYear, allFinanceVouchers);
      await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        null,
        {
          voucherType: contraType,
          voucherNo: contraNo,
          voucherDate: formatDmy(new Date()),
          dueDate: '',
          partyName: voucher.partyName,
          partyGstin: voucher.partyGstin,
          partyType: voucher.partyType,
          gstType: 'EXEMPT',
          refDocNo: voucher.voucherNo,
          soOrPoNo: voucher.soOrPoNo,
          ewayBillNo: '',
          vehicleNo: '',
          transportName: '',
          itemsJson: '[]',
          subTotal: sCheck.normalizedAmount,
          freightAmount: 0,
          packingAmount: 0,
          cgstAmount: 0,
          sgstAmount: 0,
          igstAmount: 0,
          tcsAmount: 0,
          tdsAmount: 0,
          roundOffAmount: 0,
          netAmount: sCheck.normalizedAmount,
          paidAmount: sCheck.normalizedAmount,
          balanceAmount: 0,
          paymentMode: 'CHEQUE',
          paymentRef: rec.chequeNo || rec.docNo,
          status: 'PAID',
          remark: `PDC Clearance (${rec.docNo}) against ${voucher.voucherNo}`,
        },
        'Accounts & Billing',
        contraNo
      );
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      rec.id,
      { ...rec, status: 'CLEARED', clearedDate: todayDisplayDate() },
      'Banking & PDC',
      rec.docNo
    );
    notify(
      alsoSettle
        ? `Cleared ${rec.docNo} & settled INR ${fmtInr(rec.amount)} against ${voucher.voucherNo}.`
        : `Marked ${rec.docNo} as CLEARED.`,
      'success'
    );
    setClearTarget(null);
  };

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-bold text-slate-900 dark:text-white">Post-Dated Cheques (PDC) & Bank Reconciliation ({list.length})</h3>
        {(caps.canWrite || caps.isAdmin) && (
          <button onClick={openCreate} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
            <Plus className="w-4 h-4" /> Add PDC / Bank Entry
          </button>
        )}
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800">
            <tr>
              <th className="p-2.5 text-left">Doc No</th>
              <th className="p-2.5 text-left">Party</th>
              <th className="p-2.5 text-left">Cheque / UTR & Bank</th>
              <th className="p-2.5 text-left">Cheque Date</th>
              <th className="p-2.5 text-right">Amount</th>
              <th className="p-2.5 text-left">Status</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {list.map((rec) => {
              const isCleared = rec.status === 'CLEARED' || rec.status === 'RECONCILED';
              const isBounced = rec.status === 'BOUNCED';
              const canEdit = isBounced ? caps.isAdmin : caps.canModify || caps.isAdmin;
              return (
                <tr key={rec.id}>
                  <td className="p-2.5 font-semibold">
                    {rec.docNo} <span className="text-[10px] text-slate-400">({rec.direction})</span>
                    {rec.voucherRefNo && <div className="text-[10px] text-blue-600">Ref: {rec.voucherRefNo}</div>}
                  </td>
                  <td className="p-2.5">{rec.partyName}</td>
                  <td className="p-2.5">#{rec.chequeNo} — {rec.bankName}</td>
                  <td className="p-2.5">{rec.chequeDate}</td>
                  <td className="p-2.5 text-right font-semibold">INR {fmtInr(rec.amount)}</td>
                  <td className="p-2.5">
                    <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${isCleared ? 'bg-emerald-100 text-emerald-800' : isBounced ? 'bg-rose-100 text-rose-800' : 'bg-amber-100 text-amber-800'}`}>
                      {rec.status}
                    </span>
                  </td>
                  <td className="p-2.5 text-right whitespace-nowrap">
                    <AdaptiveRowActions
                      align="right"
                      actions={[
                        {
                          id: 'pdc-clear',
                          label: 'Mark Cheque Cleared',
                          shortLabel: 'Clear',
                          icon: <CheckCircle2 className="w-3.5 h-3.5" />,
                          tone: 'success',
                          inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded bg-emerald-50 text-emerald-700 font-semibold',
                          hidden: isCleared || isBounced || !(caps.canModify || caps.isAdmin),
                          onClick: () => void handleClearClick(rec),
                        },
                        {
                          id: 'pdc-bounce',
                          label: 'Mark Cheque Bounced',
                          shortLabel: 'Bounced',
                          tone: 'danger',
                          inlineClassName: 'px-2 py-1 rounded bg-rose-50 text-rose-700 font-semibold',
                          hidden: isCleared || isBounced || !(caps.canModify || caps.isAdmin),
                          onClick: () =>
                            void saveRecord(
                              FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
                              rec.id,
                              { ...rec, status: 'BOUNCED' },
                              'Banking & PDC',
                              rec.docNo
                            ),
                        },
                        {
                          id: 'pdc-edit',
                          label: isBounced ? 'Admin Reopen Bounced Cheque' : 'Edit Entry',
                          icon: isBounced ? <RotateCcw className="w-3.5 h-3.5 inline" /> : <Pencil className="w-3.5 h-3.5 inline" />,
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700',
                          hidden: !canEdit,
                          onClick: () => openEdit(rec),
                        },
                        {
                          id: 'pdc-del',
                          label: 'Delete PDC Entry',
                          icon: <Trash2 className="w-3.5 h-3.5 inline" />,
                          group: 'delete',
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-rose-50 text-rose-600',
                          hidden: !(isBounced ? caps.isAdmin : caps.canDelete || caps.isAdmin),
                          onClick: () =>
                            void deleteRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, rec.id, 'Banking & PDC', rec.docNo),
                        },
                      ]}
                    />
                  </td>
                </tr>
              );
            })}
            {list.length === 0 && (
              <tr><td colSpan={7} className="p-8 text-center text-slate-400">No PDC Cheques or Bank Reconciliation entries recorded yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal
        open={open}
        onClose={() => setOpen(false)}
        title={editing ? `Edit Entry — ${editing.docNo}` : 'Add PDC Cheque / Bank Recon Entry'}
        maxWidthClass="max-w-lg"
      >
        <div className="space-y-2.5 text-xs">
          {formErrors.length > 0 && (
            <div className="p-2.5 rounded-lg border border-rose-300 bg-rose-50 text-rose-800 dark:bg-rose-950/40 dark:border-rose-800 dark:text-rose-200 space-y-0.5">
              {formErrors.map((err, i) => <div key={i}>• {err}</div>)}
            </div>
          )}
          {editing && editing.status === 'BOUNCED' && (
            <div className="p-2.5 rounded-lg border border-indigo-300 bg-indigo-50 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-700 dark:text-indigo-200 space-y-1">
              <div className="font-bold">Reopening Bounced Cheque — Admin Reason Required</div>
              <input
                value={overrideReason}
                onChange={(e) => setOverrideReason(e.target.value)}
                placeholder="Reason for reopening bounced cheque..."
                className="w-full px-2.5 py-1.5 rounded border border-indigo-300 bg-white dark:bg-slate-900"
              />
            </div>
          )}
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Type</label>
              <select value={recordType} onChange={(e) => setRecordType(e.target.value as 'PDC_CHEQUE' | 'BANK_RECON')} disabled={Boolean(editing)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="PDC_CHEQUE">Post-Dated Cheque (PDC)</option>
                <option value="BANK_RECON">Bank Reconciliation</option>
              </select>
            </div>
            <div>
              <label className="font-semibold">Direction</label>
              <select value={direction} onChange={(e) => setDirection(e.target.value as 'INWARD' | 'OUTWARD')} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="INWARD">Inward (Customer Receipt)</option>
                <option value="OUTWARD">Outward (Vendor Payment)</option>
              </select>
            </div>
          </div>
          <div>
            <label className="font-semibold">Party Name *</label>
            <input list="pdc-party-list" value={partyName} onChange={(e) => setPartyName(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            <datalist id="pdc-party-list">{parties.map((p) => <option key={p.id} value={p.companyName} />)}</datalist>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Bank Name *</label>
              <input value={bankName} onChange={(e) => setBankName(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Cheque / UTR No *</label>
              <input value={chequeNo} onChange={(e) => setChequeNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div>
              <label className="font-semibold">Entry Date *</label>
              <input type="date" value={entryDate} onChange={(e) => setEntryDate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Cheque Date {recordType === 'PDC_CHEQUE' ? '*' : ''}</label>
              <input type="date" value={chequeDate} onChange={(e) => setChequeDate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Amount (INR) *</label>
              <input type="number" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Voucher / Bill Ref</label>
              <input list="pdc-voucher-list" value={voucherRefNo} onChange={(e) => setVoucherRefNo(e.target.value)} placeholder="INV/25-26/001" className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <datalist id="pdc-voucher-list">
                {allFinanceVouchers
                  .filter((v) => SETTLEABLE_TYPES.has(String(v.voucherType).toUpperCase()) && !isVoucherCancelled(v) && !isVoucherPaid(v))
                  .map((v) => <option key={v.id} value={v.voucherNo}>{v.partyName} — Bal ₹{fmtInr(v.balanceAmount)}</option>)}
              </datalist>
            </div>
            <div>
              <label className="font-semibold">Remark</label>
              <input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button onClick={() => void handleSave()} className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold">
              {editing ? 'Update Entry' : 'Save Entry'}
            </button>
          </div>
        </div>
      </Modal>

      <Modal open={clearTarget !== null} onClose={() => setClearTarget(null)} title="Clear Cheque & Settle Linked Voucher?" maxWidthClass="max-w-md">
        {clearTarget && (
          <div className="space-y-3 text-xs">
            <p className="text-slate-600 dark:text-slate-300">
              Cheque <b>{clearTarget.rec.docNo}</b> (INR {fmtInr(clearTarget.rec.amount)}) references open voucher <b>{clearTarget.voucher.voucherNo}</b> (Pending Balance: <b>INR {fmtInr(clearTarget.voucher.netAmount - clearTarget.voucher.paidAmount)}</b>).
            </p>
            <div className="flex justify-end gap-2 pt-2">
              <button onClick={() => setClearTarget(null)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
              <button onClick={() => void confirmClearAndSettle(false)} className="px-3 py-1.5 rounded bg-slate-100 text-slate-800 font-semibold">Clear Only</button>
              <button onClick={() => void confirmClearAndSettle(true)} className="px-3.5 py-1.5 rounded bg-emerald-600 text-white font-semibold">Clear & Settle</button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};

export const TdsTcsTab: React.FC<{ search: string; caps?: AccountsGstCapabilities }> = ({ search, caps: propCaps }) => {
  const {
    bankingComplianceRecords,
    parties,
    financialYear,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    logAdminAudit,
    notify,
  } = useErp();

  const caps: AccountsGstCapabilities = propCaps ?? {
    canWrite: canWriteModule('Account Master'),
    canModify: canModifyModule('Account Master'),
    canDelete: canDeleteModule('Account Master'),
    isAdmin,
  };

  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<BankingComplianceRecord | null>(null);
  const [depositTarget, setDepositTarget] = useState<BankingComplianceRecord | null>(null);
  const [depositChallanNo, setDepositChallanNo] = useState('');
  const [depositDate, setDepositDate] = useState(todayIso());
  const [depositError, setDepositError] = useState('');

  const [section, setSection] = useState<string>('194C');
  const [direction, setDirection] = useState<'TDS_DEDUCTED' | 'TCS_COLLECTED'>('TDS_DEDUCTED');
  const [entryDate, setEntryDate] = useState(todayIso());
  const [partyName, setPartyName] = useState('');
  const [partyPan, setPartyPan] = useState('');
  const [taxableBase, setTaxableBase] = useState('');
  const [ratePercent, setRatePercent] = useState('2.0');
  const [voucherRefNo, setVoucherRefNo] = useState('');
  const [challanNo, setChallanNo] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [formWarnings, setFormWarnings] = useState<string[]>([]);

  const q = search.trim().toLowerCase();
  const list = useMemo(
    () =>
      bankingComplianceRecords.filter(
        (b) =>
          b.recordType === 'TDS_ENTRY' &&
          (!q ||
            b.docNo.toLowerCase().includes(q) ||
            b.partyName.toLowerCase().includes(q) ||
            b.tdsSection.toLowerCase().includes(q) ||
            b.partyPan.toLowerCase().includes(q) ||
            b.challanNo.toLowerCase().includes(q))
      ),
    [bankingComplianceRecords, q]
  );

  const totalTds = list.reduce((s, x) => s + Number(x.amount || 0), 0);

  const openCreate = () => {
    setEditing(null);
    setSection('194C');
    setDirection('TDS_DEDUCTED');
    setEntryDate(todayIso());
    setPartyName('');
    setPartyPan('');
    setTaxableBase('');
    setRatePercent('2.0');
    setVoucherRefNo('');
    setChallanNo('');
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const openEdit = (rec: BankingComplianceRecord) => {
    setEditing(rec);
    setSection(rec.tdsSection || '194C');
    setDirection(rec.direction === 'TCS_COLLECTED' ? 'TCS_COLLECTED' : 'TDS_DEDUCTED');
    setEntryDate(normalizeIsoDate(rec.entryDate) || todayIso());
    setPartyName(rec.partyName);
    setPartyPan(rec.partyPan || '');
    setTaxableBase(String(rec.taxableBase || ''));
    setRatePercent(String(rec.ratePercent || '2.0'));
    setVoucherRefNo(rec.voucherRefNo || '');
    setChallanNo(rec.challanNo || '');
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const handleSave = async () => {
    const isEdit = Boolean(editing);
    if (isEdit && editing!.status === 'FILED' && !caps.isAdmin) {
      setFormErrors(['Filed TDS/TCS entry is locked. Admin override required.']);
      return;
    }
    if (isEdit && !caps.canModify && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master modify access required.']);
      return;
    }
    if (!isEdit && !caps.canWrite && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master write access required.']);
      return;
    }
    const base = Number(taxableBase || 0);
    const rt = Number(ratePercent || 0);
    const amt = Number.isFinite(base) && Number.isFinite(rt) ? round2((base * rt) / 100) : 0;
    const docNo = isEdit ? editing!.docNo : nextBankingDocNo('TDS_ENTRY', financialYear, bankingComplianceRecords);
    const matchedParty = parties.find((p) => p.companyName.trim().toLowerCase() === partyName.trim().toLowerCase());
    const payload: Omit<BankingComplianceRecord, 'id' | 'memberUids' | 'createdBy'> = {
      recordType: 'TDS_ENTRY',
      docNo,
      entryDate: normalizeIsoDate(entryDate || todayIso()),
      chequeDate: '',
      chequeNo: '',
      bankName: '',
      partyName: partyName.trim(),
      partyPan: partyPan.trim().toUpperCase(),
      voucherRefNo: voucherRefNo.trim(),
      direction,
      tdsSection: section,
      taxableBase: Number.isFinite(base) ? base : 0,
      ratePercent: Number.isFinite(rt) ? rt : 0,
      amount: amt,
      challanNo: challanNo.trim(),
      clearedDate: isEdit ? editing!.clearedDate || '' : '',
      status: challanNo.trim() ? 'FILED' : 'PENDING',
      remark: `Section ${section} @ ${rt}%`,
    };
    const check = validateTdsTcsEntry({
      record: { ...payload, id: editing?.id },
      existingRecords: bankingComplianceRecords,
      partyGstin: matchedParty?.gstin || '',
      isEdit,
      previousRecord: editing,
      isAdmin: caps.isAdmin,
      overrideReason,
    });
    setFormErrors(check.hardErrors);
    setFormWarnings(check.softWarnings);
    if (!check.isValid) return;

    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      editing?.id ?? null,
      payload,
      'TDS / TCS Register',
      docNo
    );
    if (!savedId) return;
    if (isEdit && editing!.status === 'FILED' && overrideReason.trim()) {
      await logAdminAudit('TDS / TCS Register', 'UPDATE', docNo, `Admin override on filed entry: ${overrideReason.trim()}`);
    }
    setOpen(false);
    setEditing(null);
    notify(`${isEdit ? 'Updated' : 'Saved'} ${docNo}.`, 'success');
  };

  const handleDepositSave = async () => {
    if (!depositTarget) return;
    const ch = depositChallanNo.trim();
    if (!ch) {
      setDepositError('Challan number is required to mark TDS/TCS as deposited/filed.');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      depositTarget.id,
      { ...depositTarget, challanNo: ch, clearedDate: normalizeIsoDate(depositDate || todayIso()), status: 'FILED' },
      'TDS / TCS Register',
      depositTarget.docNo
    );
    notify(`Filed challan ${ch} for ${depositTarget.docNo}.`, 'success');
    setDepositTarget(null);
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-bold text-slate-900 dark:text-white">TDS (194C / J / Q / I / A / H) & TCS (206C / 206C(1H)) Register</h3>
          <p className="text-xs text-slate-500">Total TDS / TCS Recorded: <b>INR {fmtInr(totalTds)}</b></p>
        </div>
        <div className="flex gap-2">
          <button
            onClick={() => {
              downloadTextFile(`GVPL_Miracle_TDS_FY${financialYear}.csv`, buildMiracleTdsJournalCsv(list), 'text/csv');
              notify('Exported Miracle TDS/TCS Journal CSV.', 'success');
            }}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-blue-300 text-blue-700 text-xs font-semibold"
          >
            <Download className="w-4 h-4" /> Miracle TDS CSV
          </button>
          {(caps.canWrite || caps.isAdmin) && (
            <button onClick={openCreate} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
              <Plus className="w-4 h-4" /> Add TDS / TCS
            </button>
          )}
        </div>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800">
            <tr>
              <th className="p-2.5 text-left">Doc No</th>
              <th className="p-2.5 text-left">Section</th>
              <th className="p-2.5 text-left">Party & PAN</th>
              <th className="p-2.5 text-right">Taxable Base</th>
              <th className="p-2.5 text-right">Rate %</th>
              <th className="p-2.5 text-right">TDS/TCS Amt</th>
              <th className="p-2.5 text-left">Challan / Status</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {list.map((r) => {
              const isFiled = r.status === 'FILED';
              const canEdit = isFiled ? caps.isAdmin : caps.canModify || caps.isAdmin;
              return (
                <tr key={r.id}>
                  <td className="p-2.5 font-semibold">{r.docNo}<div className="text-[10px] text-slate-400">{r.entryDate}</div></td>
                  <td className="p-2.5 font-semibold">{r.tdsSection}<div className="text-[10px] text-slate-400">{r.direction.replace('_', ' ')}</div></td>
                  <td className="p-2.5">{r.partyName} <div className="text-[10px] text-slate-400 font-mono">{r.partyPan}</div></td>
                  <td className="p-2.5 text-right">INR {fmtInr(r.taxableBase)}</td>
                  <td className="p-2.5 text-right">{r.ratePercent}%</td>
                  <td className="p-2.5 text-right font-bold">INR {fmtInr(r.amount)}</td>
                  <td className="p-2.5">
                    <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${isFiled ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-100 text-amber-800'}`}>
                      {r.status}
                    </span>
                    <div className="text-[10px] text-slate-500">{r.challanNo || 'Challan pending'}</div>
                  </td>
                  <td className="p-2.5 text-right whitespace-nowrap">
                    <AdaptiveRowActions
                      align="right"
                      actions={[
                        {
                          id: 'tds-challan',
                          label: 'Deposit / File Challan',
                          shortLabel: 'Challan',
                          icon: <FileCheck2 className="w-3.5 h-3.5" />,
                          tone: 'success',
                          inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded bg-emerald-50 text-emerald-700 font-semibold',
                          hidden: isFiled || !(caps.canModify || caps.isAdmin),
                          onClick: () => {
                            setDepositTarget(r);
                            setDepositChallanNo('');
                            setDepositDate(todayIso());
                            setDepositError('');
                          },
                        },
                        {
                          id: 'tds-edit',
                          label: isFiled ? 'Admin Override Edit' : 'Edit Entry',
                          icon: <Pencil className="w-3.5 h-3.5 inline" />,
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700',
                          hidden: !canEdit,
                          onClick: () => openEdit(r),
                        },
                        {
                          id: 'tds-del',
                          label: 'Delete TDS Entry',
                          icon: <Trash2 className="w-3.5 h-3.5 inline" />,
                          group: 'delete',
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-rose-50 text-rose-600',
                          hidden: !(isFiled ? caps.isAdmin : caps.canDelete || caps.isAdmin),
                          onClick: () =>
                            void deleteRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, r.id, 'TDS Register', r.docNo),
                        },
                      ]}
                    />
                  </td>
                </tr>
              );
            })}
            {list.length === 0 && (
              <tr><td colSpan={8} className="p-8 text-center text-slate-400">No TDS or TCS entries recorded yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal open={open} onClose={() => setOpen(false)} title={editing ? `Edit TDS/TCS — ${editing.docNo}` : 'New TDS / TCS Entry'} maxWidthClass="max-w-lg">
        <div className="space-y-2.5 text-xs">
          {formErrors.length > 0 && (
            <div className="p-2.5 rounded-lg border border-rose-300 bg-rose-50 text-rose-800 dark:bg-rose-950/40 dark:border-rose-800 dark:text-rose-200 space-y-0.5">
              {formErrors.map((err, i) => <div key={i}>• {err}</div>)}
            </div>
          )}
          {formWarnings.length > 0 && (
            <div className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-800 dark:bg-amber-950/40 dark:border-amber-800 dark:text-amber-200 space-y-0.5">
              {formWarnings.map((w, i) => <div key={i}>! {w}</div>)}
            </div>
          )}
          {editing && editing.status === 'FILED' && (
            <div className="p-2.5 rounded-lg border border-indigo-300 bg-indigo-50 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-700 dark:text-indigo-200 space-y-1">
              <div className="font-bold">Filed Entry Locked — Admin Override Reason Required</div>
              <input
                value={overrideReason}
                onChange={(e) => setOverrideReason(e.target.value)}
                placeholder="Reason for modifying filed TDS/TCS entry..."
                className="w-full px-2.5 py-1.5 rounded border border-indigo-300 bg-white dark:bg-slate-900"
              />
            </div>
          )}
          <div>
            <label className="font-semibold">Entry Date *</label>
            <input type="date" value={entryDate} onChange={(e) => setEntryDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Section *</label>
              <select
                value={section}
                onChange={(e) => {
                  const s = e.target.value;
                  setSection(s);
                  setRatePercent(defaultTdsRate(s));
                  if (s.startsWith('206C')) setDirection('TCS_COLLECTED');
                  else setDirection('TDS_DEDUCTED');
                }}
                className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                {VALID_TDS_SECTIONS.map((s) => (
                  <option key={s} value={s}>{s}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="font-semibold">Direction</label>
              <select value={direction} onChange={(e) => setDirection(e.target.value as 'TDS_DEDUCTED' | 'TCS_COLLECTED')} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="TDS_DEDUCTED">TDS Deducted</option>
                <option value="TCS_COLLECTED">TCS Collected</option>
              </select>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Party Name *</label>
              <input
                list="tds-party-list"
                value={partyName}
                onChange={(e) => {
                  setPartyName(e.target.value);
                  const m = parties.find((p) => p.companyName.toLowerCase() === e.target.value.toLowerCase());
                  if (m?.pan) setPartyPan(m.pan.toUpperCase());
                  else if (m?.gstin && m.gstin.length === 15) setPartyPan(m.gstin.slice(2, 12).toUpperCase());
                }}
                className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <datalist id="tds-party-list">{parties.map((p) => <option key={p.id} value={p.companyName} />)}</datalist>
            </div>
            <div>
              <label className="font-semibold">Party PAN *</label>
              <input value={partyPan} onChange={(e) => setPartyPan(e.target.value.toUpperCase().slice(0, 10))} placeholder="AAKCG2599R" className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Taxable Base (INR) *</label>
              <input type="number" step="0.01" value={taxableBase} onChange={(e) => setTaxableBase(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Rate % *</label>
              <input type="number" step="0.1" value={ratePercent} onChange={(e) => setRatePercent(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Bill / Invoice Ref</label>
              <input value={voucherRefNo} onChange={(e) => setVoucherRefNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Challan No (Marks FILED)</label>
              <input value={challanNo} onChange={(e) => setChallanNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button onClick={() => void handleSave()} className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold">
              {editing ? 'Update TDS/TCS' : 'Save TDS/TCS Entry'}
            </button>
          </div>
        </div>
      </Modal>

      <Modal open={depositTarget !== null} onClose={() => setDepositTarget(null)} title={`Deposit / File Challan — ${depositTarget?.docNo || ''}`} maxWidthClass="max-w-md">
        <div className="space-y-3 text-xs">
          {depositError && (
            <div className="p-2 rounded border border-rose-300 bg-rose-50 text-rose-800">{depositError}</div>
          )}
          <div>
            <label className="font-semibold">BSR / Challan No *</label>
            <input value={depositChallanNo} onChange={(e) => setDepositChallanNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>
          <div>
            <label className="font-semibold">Deposit Date *</label>
            <input type="date" value={depositDate} onChange={(e) => setDepositDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setDepositTarget(null)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button onClick={() => void handleDepositSave()} className="px-3.5 py-1.5 rounded bg-emerald-600 text-white font-semibold">Mark Filed</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const OrderJobCostingTab: React.FC<{ search: string }> = ({ search }) => {
  const { prcOrders, salesDocs, storeTxns, outsourceChallans, items, financeVouchers, vendorRates } = useErp();
  const q = search.trim().toLowerCase();
  const rows = useMemo(
    () =>
      computeOrderJobCosting(prcOrders, salesDocs, storeTxns, outsourceChallans, items, financeVouchers, vendorRates).filter(
        (r) => !q || r.prcNo.toLowerCase().includes(q) || r.customerName.toLowerCase().includes(q) || r.productName.toLowerCase().includes(q)
      ),
    [prcOrders, salesDocs, storeTxns, outsourceChallans, items, financeVouchers, vendorRates, q]
  );

  const totRev = rows.reduce((s, r) => s + r.quotedValue, 0);
  const totCost = rows.reduce((s, r) => s + r.totalActualCost, 0);
  const totProfit = totRev - totCost;
  const avgMargin = totRev > 0 ? (totProfit / totRev) * 100 : 0;

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="p-3 rounded-xl border border-blue-200 bg-blue-50/70 dark:bg-blue-950/30">
          <div className="text-[11px] font-semibold text-blue-700">Total Order Revenue (Ex-GST)</div>
          <div className="text-base font-bold">INR {fmtInr(totRev)}</div>
        </div>
        <div className="p-3 rounded-xl border border-amber-200 bg-amber-50/70 dark:bg-amber-950/30">
          <div className="text-[11px] font-semibold text-amber-700">Total Actual Cost (RM+JW+Rej)</div>
          <div className="text-base font-bold">INR {fmtInr(totCost)}</div>
        </div>
        <div className={`p-3 rounded-xl border ${totProfit >= 0 ? 'border-emerald-200 bg-emerald-50/70 dark:bg-emerald-950/30' : 'border-rose-200 bg-rose-50/70 dark:bg-rose-950/30'}`}>
          <div className="text-[11px] font-semibold">Net Manufacturing Profit</div>
          <div className="text-base font-bold">INR {fmtInr(totProfit)}</div>
        </div>
        <div className="p-3 rounded-xl border border-indigo-200 bg-indigo-50/70 dark:bg-indigo-950/30">
          <div className="text-[11px] font-semibold text-indigo-700">Avg Net Profit Margin</div>
          <div className="text-base font-bold">{avgMargin.toFixed(1)}%</div>
        </div>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800">
            <tr>
              <th className="p-2.5 text-left">PRC / SO</th>
              <th className="p-2.5 text-left">Customer & Valve</th>
              <th className="p-2.5 text-right">Rev (Ex-GST)</th>
              <th className="p-2.5 text-right">RM Issued</th>
              <th className="p-2.5 text-right">Job-Work</th>
              <th className="p-2.5 text-right">Rej + OH</th>
              <th className="p-2.5 text-right">Net Profit</th>
              <th className="p-2.5 text-right">Margin %</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {rows.map((r) => (
              <tr key={r.prcNo}>
                <td className="p-2.5 font-semibold">{r.prcNo}<div className="text-[10px] text-slate-400">{r.refNo}</div></td>
                <td className="p-2.5"><b>{r.customerName}</b><div className="text-[10px] text-slate-500">{r.productName} (Qty {r.qty})</div></td>
                <td className="p-2.5 text-right">INR {fmtInr(r.quotedValue)}</td>
                <td className="p-2.5 text-right">INR {fmtInr(r.rmCost)}</td>
                <td className="p-2.5 text-right">INR {fmtInr(r.jobWorkCost)}</td>
                <td className="p-2.5 text-right">INR {fmtInr(r.rejectionLoss + r.overheadCost)}</td>
                <td className={`p-2.5 text-right font-bold ${r.netProfit >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}>INR {fmtInr(r.netProfit)}</td>
                <td className="p-2.5 text-right">
                  <span className={`px-2 py-0.5 rounded font-bold text-[10px] ${r.marginPct >= 15 ? 'bg-emerald-100 text-emerald-800' : r.marginPct >= 0 ? 'bg-amber-100 text-amber-800' : 'bg-rose-100 text-rose-800'}`}>
                    {r.marginPct.toFixed(1)}%
                  </span>
                </td>
              </tr>
            ))}
            {rows.length === 0 && (
              <tr><td colSpan={8} className="p-8 text-center text-slate-400">No active production orders available for job costing yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
};
