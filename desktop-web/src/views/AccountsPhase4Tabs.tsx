import React, { useMemo, useState } from 'react';
import { CheckCircle2, Download, Plus, Printer, QrCode, Trash2 } from 'lucide-react';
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
import { printGstTaxInvoiceWeb } from '../lib/thermalLabelsAndMtcPrint';
import { Modal } from '../components/UiPrimitives';

export const EInvoiceTab: React.FC<{ search: string }> = ({ search }) => {
  const { financeVouchers, parties, companyInfo, financialYear, updateVoucherEInvoice, notify } = useErp();
  const [editing, setEditing] = useState<FinanceVoucherRecord | null>(null);
  const [irnNo, setIrnNo] = useState('');
  const [ackNo, setAckNo] = useState('');
  const [ackDate, setAckDate] = useState('');
  const [signedQrText, setSignedQrText] = useState('');

  const q = search.trim().toLowerCase();
  const eligible = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          ['SALES_INVOICE', 'EXPORT_INVOICE', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) &&
          v.status !== 'CANCELLED' &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q) || (v.irnNo || '').toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const openEdit = (v: FinanceVoucherRecord) => {
    setEditing(v);
    setIrnNo(v.irnNo || '');
    setAckNo(v.ackNo || '');
    setAckDate(v.ackDate || todayDisplayDate());
    setSignedQrText(v.signedQrText || '');
  };

  return (
    <div className="space-y-3">
      <div className="p-4 rounded-xl border border-blue-200 bg-blue-50/70 dark:bg-blue-950/30 dark:border-blue-800 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-bold text-slate-900 dark:text-white">NIC India e-Invoice v1.1 Bulk JSON & IRN Register</h3>
          <p className="text-xs text-slate-600 dark:text-slate-300">
            Export NIC v1.1 JSON for einvoice1.gst.gov.in bulk upload, then save the IRN, Ack No & Signed QR onto each Tax Invoice PDF.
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
              const hasIrn = Boolean(inv.irnNo);
              return (
                <tr key={inv.id}>
                  <td className="p-2.5 font-semibold">{inv.voucherNo}</td>
                  <td className="p-2.5">{inv.voucherDate}</td>
                  <td className="p-2.5">{inv.partyName}</td>
                  <td className="p-2.5 text-right font-semibold">INR {fmtInr(inv.netAmount)}</td>
                  <td className="p-2.5">
                    {hasIrn ? (
                      <div>
                        <span className="px-2 py-0.5 rounded bg-emerald-100 text-emerald-800 font-semibold text-[10px]">IRN GENERATED</span>
                        <div className="text-[10px] text-slate-500 font-mono truncate max-w-xs">{inv.irnNo}</div>
                        <div className="text-[10px] text-slate-500">Ack: {inv.ackNo} ({inv.ackDate})</div>
                      </div>
                    ) : (
                      <span className="px-2 py-0.5 rounded bg-amber-100 text-amber-800 font-semibold text-[10px]">PENDING IRN</span>
                    )}
                  </td>
                  <td className="p-2.5 text-right space-x-1.5 whitespace-nowrap">
                    <button onClick={() => openEdit(inv)} className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-blue-50 text-blue-700 hover:bg-blue-100 font-semibold">
                      <QrCode className="w-3.5 h-3.5" /> {hasIrn ? 'Edit IRN' : 'Enter IRN'}
                    </button>
                    <button onClick={() => printGstTaxInvoiceWeb(companyInfo, inv, p)} className="inline-flex items-center gap-1 px-2 py-1 rounded bg-slate-100 text-slate-700 hover:bg-slate-200">
                      <Printer className="w-3.5 h-3.5" /> PDF
                    </button>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      <Modal open={editing !== null} onClose={() => setEditing(null)} title={`NIC e-Invoice IRN — ${editing?.voucherNo || ''}`} maxWidthClass="max-w-lg">
        <div className="space-y-3 text-xs">
          <div>
            <label className="font-semibold">64-Character IRN Hash</label>
            <input value={irnNo} onChange={(e) => setIrnNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Acknowledgement No</label>
              <input value={ackNo} onChange={(e) => setAckNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Ack Date & Time</label>
              <input value={ackDate} onChange={(e) => setAckDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div>
            <label className="font-semibold">Signed QR String (Optional)</label>
            <textarea value={signedQrText} onChange={(e) => setSignedQrText(e.target.value)} rows={3} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setEditing(null)} className="px-3 py-1.5 rounded border border-slate-300 text-xs">Cancel</button>
            <button
              onClick={async () => {
                if (!editing) return;
                await updateVoucherEInvoice(editing.id, editing.voucherNo, { irnNo, ackNo, ackDate, signedQrText });
                setEditing(null);
              }}
              className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold"
            >
              Save IRN Details
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const PdcBankReconTab: React.FC<{ search: string }> = ({ search }) => {
  const { bankingComplianceRecords, parties, financialYear, isAdmin, saveRecord, deleteRecord } = useErp();
  const [open, setOpen] = useState(false);
  const [recordType, setRecordType] = useState<'PDC_CHEQUE' | 'BANK_RECON'>('PDC_CHEQUE');
  const [direction, setDirection] = useState<'INWARD' | 'OUTWARD'>('INWARD');
  const [partyName, setPartyName] = useState('');
  const [bankName, setBankName] = useState('HDFC Bank');
  const [chequeNo, setChequeNo] = useState('');
  const [chequeDate, setChequeDate] = useState(todayDisplayDate());
  const [voucherRefNo, setVoucherRefNo] = useState('');
  const [amount, setAmount] = useState('');
  const [remark, setRemark] = useState('');

  const q = search.trim().toLowerCase();
  const list = useMemo(
    () =>
      bankingComplianceRecords.filter(
        (b) =>
          (b.recordType === 'PDC_CHEQUE' || b.recordType === 'BANK_RECON') &&
          (!q || b.partyName.toLowerCase().includes(q) || b.chequeNo.toLowerCase().includes(q) || b.bankName.toLowerCase().includes(q))
      ),
    [bankingComplianceRecords, q]
  );

  const handleSave = async () => {
    const amt = Number(amount || 0);
    if (!partyName.trim() || amt <= 0) return;
    const docNo = `${recordType === 'BANK_RECON' ? 'BRS' : 'PDC'}/${financialYear}/${String(bankingComplianceRecords.length + 1).padStart(3, '0')}`;
    await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      null,
      {
        recordType,
        docNo,
        entryDate: todayDisplayDate(),
        chequeDate,
        chequeNo: chequeNo.trim(),
        bankName: bankName.trim(),
        partyName: partyName.trim(),
        partyPan: '',
        voucherRefNo: voucherRefNo.trim(),
        direction,
        tdsSection: '',
        taxableBase: 0,
        ratePercent: 0,
        amount: amt,
        challanNo: '',
        clearedDate: recordType === 'BANK_RECON' ? todayDisplayDate() : '',
        status: recordType === 'BANK_RECON' ? 'RECONCILED' : 'PENDING',
        remark: remark.trim(),
      },
      'Banking & PDC',
      docNo
    );
    setOpen(false);
    setPartyName('');
    setChequeNo('');
    setAmount('');
  };

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-bold text-slate-900 dark:text-white">Post-Dated Cheques (PDC) & Bank Reconciliation ({list.length})</h3>
        <button onClick={() => setOpen(true)} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
          <Plus className="w-4 h-4" /> Add PDC / Bank Entry
        </button>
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
            {list.map((rec) => (
              <tr key={rec.id}>
                <td className="p-2.5 font-semibold">{rec.docNo} <span className="text-[10px] text-slate-400">({rec.direction})</span></td>
                <td className="p-2.5">{rec.partyName}</td>
                <td className="p-2.5">#{rec.chequeNo} — {rec.bankName}</td>
                <td className="p-2.5">{rec.chequeDate}</td>
                <td className="p-2.5 text-right font-semibold">INR {fmtInr(rec.amount)}</td>
                <td className="p-2.5">
                  <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${rec.status === 'CLEARED' || rec.status === 'RECONCILED' ? 'bg-emerald-100 text-emerald-800' : rec.status === 'BOUNCED' ? 'bg-rose-100 text-rose-800' : 'bg-amber-100 text-amber-800'}`}>
                    {rec.status}
                  </span>
                </td>
                <td className="p-2.5 text-right space-x-1 whitespace-nowrap">
                  {rec.status !== 'CLEARED' && rec.status !== 'RECONCILED' && (
                    <>
                      <button
                        onClick={() => saveRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, rec.id, { ...rec, status: 'CLEARED', clearedDate: todayDisplayDate() }, 'Banking & PDC', rec.docNo)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded bg-emerald-50 text-emerald-700 font-semibold"
                      >
                        <CheckCircle2 className="w-3.5 h-3.5" /> Clear
                      </button>
                      <button
                        onClick={() => saveRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, rec.id, { ...rec, status: 'BOUNCED' }, 'Banking & PDC', rec.docNo)}
                        className="px-2 py-1 rounded bg-rose-50 text-rose-700 font-semibold"
                      >
                        Bounced
                      </button>
                    </>
                  )}
                  {isAdmin && (
                    <button onClick={() => deleteRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, rec.id, 'Banking & PDC', rec.docNo)} className="p-1 text-rose-600">
                      <Trash2 className="w-3.5 h-3.5 inline" />
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <Modal open={open} onClose={() => setOpen(false)} title="Add PDC Cheque / Bank Recon Entry" maxWidthClass="max-w-lg">
        <div className="space-y-2.5 text-xs">
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Type</label>
              <select value={recordType} onChange={(e) => setRecordType(e.target.value as 'PDC_CHEQUE' | 'BANK_RECON')} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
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
              <label className="font-semibold">Bank Name</label>
              <input value={bankName} onChange={(e) => setBankName(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Cheque / UTR No</label>
              <input value={chequeNo} onChange={(e) => setChequeNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Cheque Date</label>
              <input value={chequeDate} onChange={(e) => setChequeDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Amount (INR) *</label>
              <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Voucher / Bill Ref</label>
              <input value={voucherRefNo} onChange={(e) => setVoucherRefNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Remark</label>
              <input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button onClick={handleSave} className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold">Save Entry</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const TdsTcsTab: React.FC<{ search: string }> = ({ search }) => {
  const { bankingComplianceRecords, parties, financialYear, isAdmin, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);
  const [section, setSection] = useState('194C');
  const [direction, setDirection] = useState<'TDS_DEDUCTED' | 'TCS_COLLECTED'>('TDS_DEDUCTED');
  const [partyName, setPartyName] = useState('');
  const [partyPan, setPartyPan] = useState('');
  const [taxableBase, setTaxableBase] = useState('');
  const [ratePercent, setRatePercent] = useState('2.0');
  const [voucherRefNo, setVoucherRefNo] = useState('');
  const [challanNo, setChallanNo] = useState('');

  const q = search.trim().toLowerCase();
  const list = useMemo(
    () =>
      bankingComplianceRecords.filter(
        (b) =>
          b.recordType === 'TDS_ENTRY' &&
          (!q || b.partyName.toLowerCase().includes(q) || b.tdsSection.toLowerCase().includes(q) || b.partyPan.toLowerCase().includes(q))
      ),
    [bankingComplianceRecords, q]
  );

  const totalTds = list.reduce((s, x) => s + Number(x.amount || 0), 0);

  const handleSave = async () => {
    const base = Number(taxableBase || 0);
    const rt = Number(ratePercent || 0);
    if (!partyName.trim() || base <= 0) return;
    const docNo = `TDS/${financialYear}/${String(bankingComplianceRecords.length + 1).padStart(3, '0')}`;
    await saveRecord(
      FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      null,
      {
        recordType: 'TDS_ENTRY',
        docNo,
        entryDate: todayDisplayDate(),
        chequeDate: '',
        chequeNo: '',
        bankName: '',
        partyName: partyName.trim(),
        partyPan: partyPan.trim().toUpperCase(),
        voucherRefNo: voucherRefNo.trim(),
        direction,
        tdsSection: section,
        taxableBase: base,
        ratePercent: rt,
        amount: (base * rt) / 100,
        challanNo: challanNo.trim(),
        clearedDate: '',
        status: challanNo.trim() ? 'FILED' : 'PENDING',
        remark: `Section ${section} @ ${rt}%`,
      } as Omit<BankingComplianceRecord, 'id' | 'memberUids' | 'createdBy'>,
      'TDS / TCS Register',
      docNo
    );
    setOpen(false);
    setPartyName('');
    setTaxableBase('');
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-bold text-slate-900 dark:text-white">TDS (194C / 194J / 194Q) & TCS Register</h3>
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
          <button onClick={() => setOpen(true)} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
            <Plus className="w-4 h-4" /> Add TDS / TCS
          </button>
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
              <th className="p-2.5 text-right">Del</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {list.map((r) => (
              <tr key={r.id}>
                <td className="p-2.5 font-semibold">{r.docNo}</td>
                <td className="p-2.5 font-semibold">{r.tdsSection}</td>
                <td className="p-2.5">{r.partyName} <span className="text-[10px] text-slate-400">{r.partyPan}</span></td>
                <td className="p-2.5 text-right">INR {fmtInr(r.taxableBase)}</td>
                <td className="p-2.5 text-right">{r.ratePercent}%</td>
                <td className="p-2.5 text-right font-bold">INR {fmtInr(r.amount)}</td>
                <td className="p-2.5">{r.challanNo || 'Pending'} ({r.status})</td>
                <td className="p-2.5 text-right">
                  {isAdmin && (
                    <button onClick={() => deleteRecord(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, r.id, 'TDS Register', r.docNo)} className="text-rose-600">
                      <Trash2 className="w-3.5 h-3.5 inline" />
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <Modal open={open} onClose={() => setOpen(false)} title="New TDS / TCS Entry" maxWidthClass="max-w-lg">
        <div className="space-y-2.5 text-xs">
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Section</label>
              <select
                value={section}
                onChange={(e) => {
                  setSection(e.target.value);
                  setRatePercent(e.target.value === '194C' ? '2.0' : e.target.value === '194J' ? '10.0' : '0.1');
                }}
                className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="194C">194C (Contractors / Job-Work 2%)</option>
                <option value="194J">194J (Professional Fees 10%)</option>
                <option value="194Q">194Q (Purchase of Goods 0.1%)</option>
                <option value="206C">206C (TCS on Scrap/Goods 0.1%-1%)</option>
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
                  if (m?.pan) setPartyPan(m.pan);
                }}
                className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <datalist id="tds-party-list">{parties.map((p) => <option key={p.id} value={p.companyName} />)}</datalist>
            </div>
            <div>
              <label className="font-semibold">Party PAN</label>
              <input value={partyPan} onChange={(e) => setPartyPan(e.target.value.toUpperCase())} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Taxable Base (INR) *</label>
              <input type="number" value={taxableBase} onChange={(e) => setTaxableBase(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Rate %</label>
              <input type="number" step="0.1" value={ratePercent} onChange={(e) => setRatePercent(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Bill / Invoice Ref</label>
              <input value={voucherRefNo} onChange={(e) => setVoucherRefNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Challan No (Optional)</label>
              <input value={challanNo} onChange={(e) => setChallanNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button onClick={handleSave} className="px-3.5 py-1.5 rounded bg-blue-600 text-white font-semibold">Save TDS Entry</button>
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
          <div className="text-[11px] font-semibold text-blue-700">Total Order Revenue</div>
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
              <th className="p-2.5 text-right">Quoted Rev</th>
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
          </tbody>
        </table>
      </div>
    </div>
  );
};
