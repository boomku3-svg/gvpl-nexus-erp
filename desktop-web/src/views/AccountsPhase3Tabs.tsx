import React, { useMemo, useState } from 'react';
import {
  Ban,
  Download,
  Globe,
  Lock,
  Mail,
  MessageCircle,
  Package,
  Pencil,
  Plus,
  Printer,
  Receipt,
  RotateCcw,
  Trash2,
  Upload,
  Wallet,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type FactoryExpenseRecord, type FinanceVoucherRecord } from '../types/erp';
import { addDaysDmy, downloadTextFile, formatDmy, openEmailShare, openWhatsAppShare } from '../lib/enterpriseEngines';
import {
  buildMiracleExpensesCsv,
  buildMiracleGstr2bItcCsv,
  buildMiracleItemMasterCsv,
  buildMiraclePartyMasterCsv,
  buildMiraclePurchaseCsv,
  buildMiracleReceiptPaymentCsv,
  buildMiracleSalesCsv,
  parseExportCrates,
  parseMiracleItemsCsv,
  parseMiraclePartiesCsv,
  parseMiracleVouchersCsv,
  serializeExportCrates,
} from '../lib/phase3Engines';
import {
  type AccountsGstCapabilities,
  VALID_GST_SLABS,
  canCancelVoucher,
  canDeleteVoucher,
  canEditVoucher,
  canReopenVoucher,
  hasIrn,
  isVoucherCancelled,
  isVoucherLocked,
  nextFactoryExpenseNo,
  nextVoucherDocNo,
  normalizeIsoDate,
  round2,
  validateExportInvoice,
  validateFactoryExpense,
  validateMiracleImportVoucherRow,
  voucherLockReason,
} from '../lib/accountsGstValidation';
import { printExportCommercialInvoiceWeb, printExportPackingListWeb } from '../lib/thermalLabelsAndMtcPrint';
import { Modal } from '../components/UiPrimitives';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const EXPENSE_CATEGORIES = ['ELECTRICITY', 'DIESEL', 'FREIGHT', 'TOOLING', 'MAINTENANCE', 'CONSUMABLES', 'PETTY_CASH', 'JOBWORK'] as const;
const INCOTERMS = ['FOB', 'CIF', 'CFR', 'EXW', 'DDP', 'FCA'];

function normalizeLutType(raw?: string): 'LUT' | 'IGST' {
  const upper = String(raw || '').trim().toUpperCase();
  if (upper === 'WITH_IGST' || upper === 'IGST') return 'IGST';
  return 'LUT';
}

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export const ExportInvoicesTab: React.FC<{
  search: string;
  caps?: AccountsGstCapabilities;
  onSettle: (inv: FinanceVoucherRecord) => void;
  onCancel?: (inv: FinanceVoucherRecord) => void;
  onReopen?: (inv: FinanceVoucherRecord) => void;
  onDelete?: (inv: FinanceVoucherRecord) => void;
}> = ({ search, caps: propCaps, onSettle, onCancel, onReopen, onDelete }) => {
  const {
    financeVouchers,
    allFinanceVouchers,
    parties,
    companyInfo,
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
  const [editingExport, setEditingExport] = useState<FinanceVoucherRecord | null>(null);
  const [voucherDate, setVoucherDate] = useState(todayIso());
  const [dueDate, setDueDate] = useState('');
  const [partyName, setPartyName] = useState('');
  const [currency, setCurrency] = useState('USD');
  const [exchangeRate, setExchangeRate] = useState('84.00');
  const [incoterms, setIncoterms] = useState('FOB');
  const [lutOrIgstType, setLutOrIgstType] = useState<'LUT' | 'IGST'>('LUT');
  const [portOfLoading, setPortOfLoading] = useState(companyInfo?.defaultPortOfLoading || 'Mundra Sea Port, Gujarat');
  const [portOfDischarge, setPortOfDischarge] = useState('Jebel Ali, UAE');
  const [shippingBillNo, setShippingBillNo] = useState('');
  const [soNo, setSoNo] = useState('');
  const [itemDesc, setItemDesc] = useState('Forged Steel Gate Valve 2" 800# A105');
  const [hsnCode, setHsnCode] = useState('84818030');
  const [qty, setQty] = useState('25');
  const [rate, setRate] = useState('85.00');
  const [freight, setFreight] = useState('350.00');
  const [crateNo, setCrateNo] = useState('CRATE-01');
  const [crateDims, setCrateDims] = useState('120 x 100 x 90 cm');
  const [crateNetWt, setCrateNetWt] = useState('420');
  const [crateGrossWt, setCrateGrossWt] = useState('475');
  const [crateCbm, setCrateCbm] = useState('1.08');
  const [remark, setRemark] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [formWarnings, setFormWarnings] = useState<string[]>([]);

  const q = search.trim().toLowerCase();
  const rows = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          (v.voucherType === 'EXPORT_INVOICE' || v.isExport) &&
          (!q ||
            v.voucherNo.toLowerCase().includes(q) ||
            v.partyName.toLowerCase().includes(q) ||
            (v.portOfDischarge || '').toLowerCase().includes(q) ||
            (v.shippingBillNo || '').toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const openCreate = () => {
    setEditingExport(null);
    const today = todayIso();
    setVoucherDate(today);
    setDueDate(normalizeIsoDate(addDaysDmy(today, 45)));
    setPartyName('');
    setCurrency('USD');
    setExchangeRate('84.00');
    setIncoterms('FOB');
    setLutOrIgstType('LUT');
    setPortOfLoading(companyInfo?.defaultPortOfLoading || 'Mundra Sea Port, Gujarat');
    setPortOfDischarge('Jebel Ali, UAE');
    setShippingBillNo('');
    setSoNo('');
    setItemDesc('Forged Steel Gate Valve 2" 800# A105');
    setHsnCode('84818030');
    setQty('25');
    setRate('85.00');
    setFreight('350.00');
    setCrateNo('CRATE-01');
    setCrateDims('120 x 100 x 90 cm');
    setCrateNetWt('420');
    setCrateGrossWt('475');
    setCrateCbm('1.08');
    setRemark(`Export under LUT ${companyInfo?.exportLutNo || ''}`.trim());
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const openEdit = (inv: FinanceVoucherRecord) => {
    setEditingExport(inv);
    setVoucherDate(normalizeIsoDate(inv.voucherDate) || todayIso());
    setDueDate(normalizeIsoDate(inv.dueDate || ''));
    setPartyName(inv.partyName);
    setCurrency(inv.currency || 'USD');
    setExchangeRate(String(inv.exchangeRate || 84));
    setIncoterms(inv.incoterms || 'FOB');
    setLutOrIgstType(normalizeLutType(inv.lutOrIgstType));
    setPortOfLoading(inv.portOfLoading || companyInfo?.defaultPortOfLoading || 'Mundra Sea Port, Gujarat');
    setPortOfDischarge(inv.portOfDischarge || '');
    setShippingBillNo(inv.shippingBillNo || '');
    setSoNo(inv.soOrPoNo || '');
    let firstItem = { itemName: '', hsnCode: '84818030', qty: 1, rate: inv.subTotal };
    try {
      const parsed = JSON.parse(inv.itemsJson || '[]');
      if (Array.isArray(parsed) && parsed[0]) {
        firstItem = {
          itemName: String(parsed[0].itemName || ''),
          hsnCode: String(parsed[0].hsnCode || '84818030'),
          qty: Number(parsed[0].qty || 1),
          rate: Number(parsed[0].rate ?? parsed[0].price ?? inv.subTotal),
        };
      }
    } catch {
      // ignore malformed JSON
    }
    setItemDesc(firstItem.itemName || 'Export Valves');
    setHsnCode(firstItem.hsnCode);
    setQty(String(firstItem.qty));
    setRate(String(firstItem.rate));
    setFreight(String(inv.freightAmount || 0));
    const crates = parseExportCrates(inv.packingCratesJson);
    const firstCrate = crates[0];
    setCrateNo(firstCrate?.crateNo || 'CRATE-01');
    setCrateDims(firstCrate?.dimensionsCm || '120 x 100 x 90 cm');
    setCrateNetWt(String(firstCrate?.netWeightKg ?? 0));
    setCrateGrossWt(String(firstCrate?.grossWeightKg ?? 0));
    setCrateCbm(String(firstCrate?.cbm ?? 0));
    setRemark(inv.remark || '');
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const handleSave = async () => {
    const isEdit = Boolean(editingExport);
    if (isEdit) {
      if (!canEditVoucher(editingExport!, caps)) {
        setFormErrors([`Permission denied or voucher locked (${voucherLockReason(editingExport!) || 'RBAC'}).`]);
        return;
      }
    } else if (!caps.canWrite && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master write access required.']);
      return;
    }

    const qVal = Number(qty);
    const rVal = Number(rate);
    const frVal = Number(freight || 0);
    const fx = Number(exchangeRate);
    const sub = round2((Number.isFinite(qVal) && qVal > 0 ? qVal : 0) * (Number.isFinite(rVal) && rVal > 0 ? rVal : 0));
    const igstAmt = lutOrIgstType === 'IGST' ? round2(sub * 0.18) : 0;
    const net = round2(sub + (Number.isFinite(frVal) && frVal > 0 ? frVal : 0) + igstAmt);
    const vNo = isEdit ? editingExport!.voucherNo : nextVoucherDocNo('EXPORT_INVOICE', financialYear, allFinanceVouchers);
    const cleanDate = normalizeIsoDate(voucherDate || todayIso());
    const cleanDue = dueDate ? normalizeIsoDate(dueDate) : '';
    const paid = isEdit ? Number(editingExport!.paidAmount || 0) : 0;
    const bal = round2(Math.max(0, net - paid));
    const newStatus = isEdit && isVoucherCancelled(editingExport!) ? 'CANCELLED' : bal <= 0.01 ? 'PAID' : paid > 0 ? 'PARTIAL' : 'UNPAID';

    const cratesJson = serializeExportCrates([
      {
        crateNo: crateNo.trim() || 'CRATE-01',
        dimensionsCm: crateDims.trim() || '120 x 100 x 90 cm',
        valveSummary: itemDesc.trim(),
        qty: Number.isFinite(qVal) && qVal > 0 ? qVal : 0,
        netWeightKg: Number(crateNetWt) || 0,
        grossWeightKg: Number(crateGrossWt) || 0,
        cbm: Number(crateCbm) || 0,
      },
    ]);

    const payload: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> = {
      voucherType: 'EXPORT_INVOICE',
      voucherNo: vNo,
      voucherDate: cleanDate,
      dueDate: cleanDue,
      partyName: partyName.trim(),
      partyGstin: 'OVERSEAS',
      partyType: 'CUSTOMER',
      gstType: lutOrIgstType === 'IGST' ? 'IGST' : 'EXEMPT',
      refDocNo: isEdit ? editingExport!.refDocNo || '' : '',
      soOrPoNo: soNo.trim(),
      ewayBillNo: isEdit ? editingExport!.ewayBillNo || '' : '',
      vehicleNo: isEdit ? editingExport!.vehicleNo || '' : '',
      transportName: isEdit ? editingExport!.transportName || '' : '',
      itemsJson: JSON.stringify([
        {
          itemName: itemDesc.trim(),
          hsnCode: hsnCode.trim(),
          uom: 'NOS',
          qty: Number.isFinite(qVal) ? qVal : 0,
          rate: Number.isFinite(rVal) ? rVal : 0,
          price: Number.isFinite(rVal) ? rVal : 0,
          gstPercent: lutOrIgstType === 'IGST' ? 18 : 0,
        },
      ]),
      subTotal: sub,
      freightAmount: Number.isFinite(frVal) ? frVal : 0,
      packingAmount: 0,
      cgstAmount: 0,
      sgstAmount: 0,
      igstAmount: igstAmt,
      tcsAmount: 0,
      tdsAmount: 0,
      roundOffAmount: 0,
      netAmount: net,
      paidAmount: paid,
      balanceAmount: bal,
      paymentMode: isEdit ? editingExport!.paymentMode || '' : '',
      paymentRef: isEdit ? editingExport!.paymentRef || '' : '',
      isExport: true,
      currency,
      exchangeRate: Number.isFinite(fx) ? fx : 0,
      incoterms,
      portOfLoading: portOfLoading.trim(),
      portOfDischarge: portOfDischarge.trim(),
      shippingBillNo: shippingBillNo.trim(),
      lutOrIgstType,
      packingCratesJson: cratesJson,
      status: newStatus,
      remark: remark.trim() || `Export under ${lutOrIgstType} ${companyInfo?.exportLutNo || ''}`.trim(),
      irnNo: isEdit ? editingExport!.irnNo || '' : '',
      ackNo: isEdit ? editingExport!.ackNo || '' : '',
      ackDate: isEdit ? editingExport!.ackDate || '' : '',
      signedQrText: isEdit ? editingExport!.signedQrText || '' : '',
    };

    const check = validateExportInvoice({
      voucher: { ...payload, id: editingExport?.id },
      existingVouchers: allFinanceVouchers,
      isEdit,
      previousVoucher: editingExport,
      isAdmin: caps.isAdmin,
      overrideReason,
    });
    setFormErrors(check.hardErrors);
    setFormWarnings(check.softWarnings);
    if (!check.isValid) return;

    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      editingExport?.id ?? null,
      payload,
      'Accounts & Billing',
      vNo
    );
    if (!savedId) return;
    if (isEdit && isVoucherLocked(editingExport!) && overrideReason.trim()) {
      await logAdminAudit(
        'Accounts & Billing',
        'UPDATE',
        vNo,
        `Admin override edit on locked export invoice (${voucherLockReason(editingExport!)}): ${overrideReason.trim()}`
      );
    }
    setOpen(false);
    setEditingExport(null);
    notify(`${isEdit ? 'Updated' : 'Created'} Export Commercial Invoice ${vNo} (${currency} ${fmt(net)}).`, 'success');
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl border border-indigo-200 bg-indigo-50/60 dark:bg-indigo-950/30 dark:border-indigo-800">
        <div>
          <div className="text-xs font-bold text-indigo-900 dark:text-indigo-200 flex items-center gap-1.5">
            <Globe className="w-4 h-4" /> International Valve Exports (USD / EUR / GBP / AED)
          </div>
          <div className="text-[11px] text-slate-600 dark:text-slate-400">
            LUT No: <b>{companyInfo?.exportLutNo || 'Configure in Company Info'}</b> | Default Loading Port: <b>{companyInfo?.defaultPortOfLoading || 'Mundra Sea Port, Gujarat'}</b>
          </div>
        </div>
        {(caps.canWrite || caps.isAdmin) && (
          <button
            onClick={openCreate}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold hover:bg-indigo-700"
          >
            <Plus className="w-3.5 h-3.5" /> New Export Invoice
          </button>
        )}
      </div>

      <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800/60">
            <tr>
              <th className="p-2.5 text-left">Export Inv No</th>
              <th className="p-2.5 text-left">Overseas Buyer</th>
              <th className="p-2.5 text-left">Incoterms & Ports</th>
              <th className="p-2.5 text-left">LUT / SB / Crates</th>
              <th className="p-2.5 text-right">Foreign Value</th>
              <th className="p-2.5 text-right">INR Equivalent</th>
              <th className="p-2.5 text-center">Status</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {rows.map((inv) => {
              const p = parties.find((x) => x.companyName.toUpperCase() === inv.partyName.toUpperCase());
              const curr = inv.currency || 'USD';
              const fx = Number(inv.exchangeRate || 84);
              const crates = parseExportCrates(inv.packingCratesJson);
              const cancelled = isVoucherCancelled(inv);
              const irnLocked = hasIrn(inv);
              const statusCls = cancelled
                ? 'bg-slate-200 text-slate-600 dark:bg-slate-700 dark:text-slate-300'
                : inv.status === 'PAID'
                  ? 'bg-emerald-100 text-emerald-700'
                  : inv.status === 'PARTIAL'
                    ? 'bg-amber-100 text-amber-700'
                    : 'bg-rose-100 text-rose-700';
              return (
                <tr key={inv.id} className={`hover:bg-slate-50/70 dark:hover:bg-slate-800/30 ${cancelled ? 'opacity-65' : ''}`}>
                  <td className="p-2.5 font-bold text-indigo-700 dark:text-indigo-400">
                    {inv.voucherNo}
                    <div className="text-[10px] text-slate-500">{inv.voucherDate}</div>
                  </td>
                  <td className="p-2.5 font-medium">{inv.partyName}</td>
                  <td className="p-2.5 text-[11px]">
                    <b>{inv.incoterms || 'FOB'}</b> | {inv.portOfLoading || 'Mundra'} -&gt; {inv.portOfDischarge || 'Overseas'}
                  </td>
                  <td className="p-2.5 text-[11px]">
                    {normalizeLutType(inv.lutOrIgstType)}
                    <div className="text-[10px] text-slate-500">SB: {inv.shippingBillNo || 'Pending'} | {crates.length} crate(s)</div>
                  </td>
                  <td className="p-2.5 text-right font-bold">{curr} {fmt(inv.netAmount)}</td>
                  <td className="p-2.5 text-right font-semibold text-emerald-700">INR {fmt(inv.netAmount * fx)}</td>
                  <td className="p-2.5 text-center space-y-1">
                    <div>
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${statusCls}`}>
                        {inv.status}
                      </span>
                    </div>
                    {irnLocked && (
                      <div>
                        <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded bg-indigo-100 text-indigo-800 dark:bg-indigo-900/50 dark:text-indigo-200 text-[9px] font-bold">
                          <Lock className="w-2.5 h-2.5" /> IRN LOCKED
                        </span>
                      </div>
                    )}
                  </td>
                  <td className="p-2.5 text-right whitespace-nowrap space-x-1">
                    <button onClick={() => printExportCommercialInvoiceWeb(companyInfo, inv, p)} title="Print Commercial Invoice" className="px-2 py-1 rounded bg-indigo-50 text-indigo-700 font-semibold hover:bg-indigo-100">
                      <Printer className="w-3.5 h-3.5 inline mr-1" />Comm. Inv
                    </button>
                    <button onClick={() => printExportPackingListWeb(companyInfo, inv, p)} title="Print Export Packing List" className="px-2 py-1 rounded bg-slate-100 text-slate-700 font-semibold hover:bg-slate-200">
                      <Package className="w-3.5 h-3.5 inline mr-1" />Pack List
                    </button>
                    {!cancelled && inv.balanceAmount > 0.5 && (caps.canModify || caps.isAdmin) && (
                      <button onClick={() => onSettle(inv)} title="Record Remittance" className="p-1.5 rounded bg-emerald-50 text-emerald-700"><Wallet className="w-3.5 h-3.5 inline" /></button>
                    )}
                    {canEditVoucher(inv, caps) && (
                      <button onClick={() => openEdit(inv)} title={isVoucherLocked(inv) ? 'Admin Override Edit' : 'Edit'} className="p-1.5 rounded bg-blue-50 text-blue-700"><Pencil className="w-3.5 h-3.5 inline" /></button>
                    )}
                    {onCancel && canCancelVoucher(inv, caps) && (
                      <button onClick={() => onCancel(inv)} title="Cancel Export Invoice" className="p-1.5 rounded bg-amber-50 text-amber-700"><Ban className="w-3.5 h-3.5 inline" /></button>
                    )}
                    {onReopen && canReopenVoucher(inv, caps) && (
                      <button onClick={() => onReopen(inv)} title="Admin Reopen" className="p-1.5 rounded bg-indigo-50 text-indigo-700"><RotateCcw className="w-3.5 h-3.5 inline" /></button>
                    )}
                    <button onClick={() => openWhatsAppShare(p?.whatsapp || p?.mobile, `GVPL Export Invoice ${inv.voucherNo} — ${curr} ${fmt(inv.netAmount)} (${inv.incoterms})`)} className="p-1.5 rounded bg-green-50 text-green-700"><MessageCircle className="w-3.5 h-3.5 inline" /></button>
                    <button onClick={() => openEmailShare(p?.email, `Export Commercial Invoice ${inv.voucherNo}`, `Dear ${inv.partyName},\n\nExport Invoice ${inv.voucherNo} for ${curr} ${fmt(inv.netAmount)} (${inv.incoterms}).`)} className="p-1.5 rounded bg-blue-50 text-blue-700"><Mail className="w-3.5 h-3.5 inline" /></button>
                    {canDeleteVoucher(inv, caps) && (
                      <button
                        onClick={() => {
                          if (onDelete) onDelete(inv);
                          else void deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, inv.id, 'Accounts & Billing', inv.voucherNo);
                        }}
                        title="Delete"
                        className="p-1.5 rounded bg-rose-50 text-rose-600"
                      >
                        <Trash2 className="w-3.5 h-3.5 inline" />
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
            {rows.length === 0 && (
              <tr><td colSpan={8} className="p-8 text-center text-slate-400">No Export Commercial Invoices recorded for FY {financialYear} yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal
        open={open}
        onClose={() => setOpen(false)}
        title={editingExport ? `Edit Export Invoice — ${editingExport.voucherNo}` : 'Create Export Commercial Invoice & Crate Packing List'}
        maxWidthClass="max-w-2xl"
      >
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
          {editingExport && isVoucherLocked(editingExport) && (
            <div className="p-2.5 rounded-lg border border-indigo-300 bg-indigo-50 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-700 dark:text-indigo-200 space-y-1.5">
              <div className="font-bold">Locked Document ({voucherLockReason(editingExport)}) — Admin Override Reason Required</div>
              <input
                value={overrideReason}
                onChange={(e) => setOverrideReason(e.target.value)}
                placeholder="Enter reason for modifying locked export invoice..."
                className="w-full px-2.5 py-1.5 rounded border border-indigo-300 bg-white dark:bg-slate-900"
              />
            </div>
          )}
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Invoice Date *</label>
              <input type="date" value={voucherDate} onChange={(e) => setVoucherDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Due Date</label>
              <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Overseas Buyer / Consignee *</label>
              <input list="export-buyers-list" value={partyName} onChange={(e) => setPartyName(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <datalist id="export-buyers-list">{parties.map((p) => <option key={p.id} value={p.companyName} />)}</datalist>
            </div>
            <div>
              <label className="font-semibold">Buyer PO / SO No</label>
              <input value={soNo} onChange={(e) => setSoNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>
          <div className="grid grid-cols-4 gap-2">
            <div>
              <label className="font-semibold">Currency</label>
              <select
                value={currency}
                onChange={(e) => {
                  const c = e.target.value;
                  setCurrency(c);
                  if (!editingExport) {
                    setExchangeRate(c === 'EUR' ? '91.50' : c === 'GBP' ? '106.00' : c === 'AED' ? '22.90' : '84.00');
                  }
                }}
                className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="USD">USD</option>
                <option value="EUR">EUR</option>
                <option value="GBP">GBP</option>
                <option value="AED">AED</option>
              </select>
            </div>
            <div><label className="font-semibold">FX Rate (INR) *</label><input type="number" step="0.01" value={exchangeRate} onChange={(e) => setExchangeRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div>
              <label className="font-semibold">Incoterms *</label>
              <select value={incoterms} onChange={(e) => setIncoterms(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                {INCOTERMS.map((i) => <option key={i} value={i}>{i}</option>)}
              </select>
            </div>
            <div>
              <label className="font-semibold">GST / LUT Mode</label>
              <select value={lutOrIgstType} onChange={(e) => setLutOrIgstType(e.target.value === 'IGST' ? 'IGST' : 'LUT')} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="LUT">LUT (0% Zero-Rated)</option>
                <option value="IGST">With IGST (18%)</option>
              </select>
            </div>
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div><label className="font-semibold">Port of Loading *</label><input value={portOfLoading} onChange={(e) => setPortOfLoading(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Port of Discharge *</label><input value={portOfDischarge} onChange={(e) => setPortOfDischarge(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Shipping Bill / B/L No</label><input value={shippingBillNo} onChange={(e) => setShippingBillNo(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div><label className="font-semibold">Valve / Cargo Description *</label><input value={itemDesc} onChange={(e) => setItemDesc(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="grid grid-cols-4 gap-2">
            <div><label className="font-semibold">HS Code</label><input value={hsnCode} onChange={(e) => setHsnCode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Qty (NOS) *</label><input type="number" step="0.01" value={qty} onChange={(e) => setQty(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Unit Rate ({currency}) *</label><input type="number" step="0.01" value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Freight ({currency})</label><input type="number" step="0.01" value={freight} onChange={(e) => setFreight(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="p-2.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-700 space-y-2">
            <div className="font-bold text-slate-700 dark:text-slate-200">Seaworthy Wooden Crate Packing Details</div>
            <div className="grid grid-cols-5 gap-2">
              <div><label>Crate No</label><input value={crateNo} onChange={(e) => setCrateNo(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Dimensions</label><input value={crateDims} onChange={(e) => setCrateDims(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Net Wt (kg)</label><input type="number" step="0.1" value={crateNetWt} onChange={(e) => setCrateNetWt(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Gross Wt (kg)</label><input type="number" step="0.1" value={crateGrossWt} onChange={(e) => setCrateGrossWt(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>CBM</label><input type="number" step="0.01" value={crateCbm} onChange={(e) => setCrateCbm(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            </div>
          </div>
          <div><label className="font-semibold">Remarks / Declaration</label><input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void handleSave()} className="px-4 py-1.5 rounded-lg bg-indigo-600 text-white font-semibold">
              {editingExport ? 'Update Export Invoice' : 'Save Export Invoice'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const FactoryExpensesTab: React.FC<{ search: string; caps?: AccountsGstCapabilities }> = ({ search, caps: propCaps }) => {
  const {
    factoryExpenses,
    allFactoryExpenses,
    financialYear,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();

  const caps: AccountsGstCapabilities = propCaps ?? {
    canWrite: canWriteModule('Account Master'),
    canModify: canModifyModule('Account Master'),
    canDelete: canDeleteModule('Account Master'),
    isAdmin,
  };

  const [open, setOpen] = useState(false);
  const [editingExpense, setEditingExpense] = useState<FactoryExpenseRecord | null>(null);
  const [expenseDate, setExpenseDate] = useState(todayIso());
  const [category, setCategory] = useState<string>('ELECTRICITY');
  const [ledgerName, setLedgerName] = useState('Electricity Expense A/c');
  const [vendorName, setVendorName] = useState('');
  const [gstin, setGstin] = useState('');
  const [taxableAmount, setTaxableAmount] = useState('');
  const [gstPercent, setGstPercent] = useState('18');
  const [paymentMode, setPaymentMode] = useState('UPI / Bank');
  const [refNo, setRefNo] = useState('');
  const [itcEligible, setItcEligible] = useState(true);
  const [remark, setRemark] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [formWarnings, setFormWarnings] = useState<string[]>([]);

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      factoryExpenses.filter(
        (e) =>
          !q ||
          e.expenseNo.toLowerCase().includes(q) ||
          e.category.toLowerCase().includes(q) ||
          e.vendorName.toLowerCase().includes(q) ||
          e.ledgerName.toLowerCase().includes(q) ||
          (e.refNo || '').toLowerCase().includes(q)
      ),
    [factoryExpenses, q]
  );

  const totalSpend = filtered.reduce((s, e) => s + Number(e.totalAmount || 0), 0);
  const eligibleItc = filtered.filter((e) => e.itcEligible).reduce((s, e) => s + Number(e.gstAmount || 0), 0);

  const openCreate = () => {
    setEditingExpense(null);
    setExpenseDate(todayIso());
    setCategory('ELECTRICITY');
    setLedgerName('Electricity Expense A/c');
    setVendorName('');
    setGstin('');
    setTaxableAmount('');
    setGstPercent('18');
    setPaymentMode('UPI / Bank');
    setRefNo('');
    setItcEligible(true);
    setRemark('');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const openEdit = (e: FactoryExpenseRecord) => {
    setEditingExpense(e);
    setExpenseDate(normalizeIsoDate(e.expenseDate) || todayIso());
    setCategory(e.category || 'ELECTRICITY');
    setLedgerName(e.ledgerName || '');
    setVendorName(e.vendorName || '');
    setGstin(e.gstin || '');
    setTaxableAmount(String(e.taxableAmount || ''));
    setGstPercent(String(e.gstPercent ?? 18));
    setPaymentMode(e.paymentMode || 'UPI / Bank');
    setRefNo(e.refNo || '');
    setItcEligible(Boolean(e.itcEligible));
    setRemark(e.remark || '');
    setFormErrors([]);
    setFormWarnings([]);
    setOpen(true);
  };

  const handleSave = async () => {
    const isEdit = Boolean(editingExpense);
    if (isEdit && !caps.canModify && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master modify access required.']);
      return;
    }
    if (!isEdit && !caps.canWrite && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master write access required.']);
      return;
    }
    const taxVal = Number(taxableAmount);
    const gPct = Number(gstPercent);
    const gAmt = round2((Number.isFinite(taxVal) && taxVal > 0 ? taxVal : 0) * ((Number.isFinite(gPct) ? gPct : 0) / 100));
    const tot = round2((Number.isFinite(taxVal) ? taxVal : 0) + gAmt);
    const expNo = isEdit ? editingExpense!.expenseNo : nextFactoryExpenseNo(financialYear, allFactoryExpenses);
    const payload: Omit<FactoryExpenseRecord, 'id' | 'memberUids' | 'createdBy'> = {
      expenseNo: expNo,
      expenseDate: normalizeIsoDate(expenseDate || todayIso()),
      category,
      ledgerName: ledgerName.trim() || `${category} Expense A/c`,
      vendorName: vendorName.trim(),
      gstin: gstin.trim().toUpperCase(),
      taxableAmount: Number.isFinite(taxVal) ? taxVal : 0,
      gstPercent: Number.isFinite(gPct) ? gPct : -1,
      gstAmount: gAmt,
      totalAmount: tot,
      paymentMode: paymentMode.trim(),
      refNo: refNo.trim(),
      itcEligible,
      status: isEdit ? editingExpense!.status || 'PAID' : 'PAID',
      remark: remark.trim(),
    };
    const check = validateFactoryExpense({
      expense: { ...payload, id: editingExpense?.id },
      existingExpenses: allFactoryExpenses,
    });
    setFormErrors(check.hardErrors);
    setFormWarnings(check.softWarnings);
    if (!check.isValid) return;

    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.FACTORY_EXPENSES,
      editingExpense?.id ?? null,
      payload,
      'Accounts & Billing',
      expNo
    );
    if (!savedId) return;
    setOpen(false);
    setEditingExpense(null);
    notify(`${isEdit ? 'Updated' : 'Saved'} Factory Expense ${expNo}.`, 'success');
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl border border-amber-200 bg-amber-50/60 dark:bg-amber-950/20 dark:border-amber-800">
        <div>
          <div className="text-xs font-bold text-amber-900 dark:text-amber-200 flex items-center gap-1.5">
            <Receipt className="w-4 h-4" /> Daily Factory Expenses & Petty Cash Register
          </div>
          <div className="text-[11px] text-slate-600 dark:text-slate-400">
            Total Expenses: <b>INR {fmt(totalSpend)}</b> | Eligible GST ITC: <b>INR {fmt(eligibleItc)}</b>
          </div>
        </div>
        <div className="flex gap-2">
          <button
            onClick={() => {
              downloadTextFile(`GVPL_Miracle_Expenses_FY${financialYear}.csv`, buildMiracleExpensesCsv(filtered), 'text/csv');
              notify('Exported Miracle Factory Expenses CSV.', 'success');
            }}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-amber-400 bg-white dark:bg-slate-900 text-xs font-semibold"
          >
            <Download className="w-3.5 h-3.5" /> Miracle Expenses CSV
          </button>
          {(caps.canWrite || caps.isAdmin) && (
            <button onClick={openCreate} className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
              <Plus className="w-3.5 h-3.5" /> Log Expense
            </button>
          )}
        </div>
      </div>

      <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800/60">
            <tr>
              <th className="p-2.5 text-left">Exp No / Date</th>
              <th className="p-2.5 text-left">Category & Miracle Ledger</th>
              <th className="p-2.5 text-left">Vendor / Payee</th>
              <th className="p-2.5 text-right">Taxable</th>
              <th className="p-2.5 text-right">GST</th>
              <th className="p-2.5 text-right">Total</th>
              <th className="p-2.5 text-center">ITC</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {filtered.map((e) => (
              <tr key={e.id}>
                <td className="p-2.5 font-bold">{e.expenseNo}<div className="text-[10px] text-slate-500">{e.expenseDate}</div></td>
                <td className="p-2.5 font-semibold">{e.category}<div className="text-[10px] text-slate-500">{e.ledgerName}</div></td>
                <td className="p-2.5">{e.vendorName}<div className="text-[10px] text-slate-500">{e.gstin || 'URP'} | {e.paymentMode}{e.refNo ? ` | ${e.refNo}` : ''}</div></td>
                <td className="p-2.5 text-right">INR {fmt(e.taxableAmount)}</td>
                <td className="p-2.5 text-right">INR {fmt(e.gstAmount)} ({e.gstPercent}%)</td>
                <td className="p-2.5 text-right font-bold">INR {fmt(e.totalAmount)}</td>
                <td className="p-2.5 text-center">
                  <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${e.itcEligible ? 'bg-emerald-100 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
                    {e.itcEligible ? 'YES' : 'NO'}
                  </span>
                </td>
                <td className="p-2.5 text-right whitespace-nowrap space-x-1">
                  {(caps.canModify || caps.isAdmin) && (
                    <button onClick={() => openEdit(e)} title="Edit Expense" className="p-1.5 rounded bg-blue-50 text-blue-700"><Pencil className="w-3.5 h-3.5 inline" /></button>
                  )}
                  {(caps.canDelete || caps.isAdmin) && (
                    <button onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.FACTORY_EXPENSES, e.id, 'Accounts & Billing', e.expenseNo)} title="Delete Expense" className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
                  )}
                </td>
              </tr>
            ))}
            {filtered.length === 0 && (
              <tr><td colSpan={8} className="p-8 text-center text-slate-400">No factory expenses recorded yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal
        open={open}
        onClose={() => setOpen(false)}
        title={editingExpense ? `Edit Factory Expense — ${editingExpense.expenseNo}` : 'Log Daily Factory Expense / Petty Cash'}
        maxWidthClass="max-w-lg"
      >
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
          <div>
            <label className="font-semibold">Expense Date *</label>
            <input type="date" value={expenseDate} onChange={(e) => setExpenseDate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Expense Category</label>
              <select
                value={category}
                onChange={(e) => {
                  setCategory(e.target.value);
                  if (!editingExpense) setLedgerName(`${e.target.value.replace('_', ' ')} Expense A/c`);
                }}
                className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                {EXPENSE_CATEGORIES.map((c) => <option key={c} value={c}>{c.replace('_', ' ')}</option>)}
              </select>
            </div>
            <div><label className="font-semibold">Miracle Expense Ledger *</label><input value={ledgerName} onChange={(e) => setLedgerName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">Vendor / Payee *</label><input value={vendorName} onChange={(e) => setVendorName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">GSTIN {itcEligible ? '(Required for ITC) *' : '(Optional)'}</label><input value={gstin} onChange={(e) => setGstin(e.target.value.toUpperCase().slice(0, 15))} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">Taxable Amount (INR) *</label><input type="number" step="0.01" value={taxableAmount} onChange={(e) => setTaxableAmount(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div>
              <label className="font-semibold">GST % *</label>
              <select value={gstPercent} onChange={(e) => setGstPercent(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                {VALID_GST_SLABS.map((s) => <option key={s} value={String(s)}>{s}%</option>)}
              </select>
            </div>
          </div>
          <label className="flex items-center gap-2 font-semibold">
            <input type="checkbox" checked={itcEligible} onChange={(e) => setItcEligible(e.target.checked)} />
            Eligible for GST Input Tax Credit (GSTR-2B)
          </label>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">Payment Mode</label><input value={paymentMode} onChange={(e) => setPaymentMode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Bill / UTR Ref</label><input value={refNo} onChange={(e) => setRefNo(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div><label className="font-semibold">Narration</label><input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void handleSave()} className="px-4 py-1.5 rounded-lg bg-blue-600 text-white font-semibold">
              {editingExpense ? 'Update Expense' : 'Save Expense'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const MiracleSyncHubSection: React.FC<{ caps?: AccountsGstCapabilities }> = ({ caps: propCaps }) => {
  const {
    financeVouchers,
    allFinanceVouchers,
    factoryExpenses,
    parties,
    items,
    companyInfo,
    financialYear,
    isAdmin,
    canWriteModule,
    saveRecord,
    notify,
  } = useErp();

  const canImport =
    propCaps?.isAdmin ||
    isAdmin ||
    propCaps?.canWrite ||
    canWriteModule('Account Master') ||
    canWriteModule('Item Master');

  const [importOpen, setImportOpen] = useState(false);
  const [importTarget, setImportTarget] = useState<'PARTIES' | 'ITEMS' | 'SALES_INVOICE' | 'PURCHASE_BILL' | 'RECEIPT'>('PARTIES');
  const [rawCsv, setRawCsv] = useState('');
  const [importing, setImporting] = useState(false);

  const preview = useMemo(() => {
    if (!rawCsv.trim()) return null;
    if (importTarget === 'PARTIES') {
      const p = parseMiraclePartiesCsv(rawCsv, parties);
      return { ...p, skippedInvalid: 0 };
    }
    if (importTarget === 'ITEMS') {
      const p = parseMiracleItemsCsv(rawCsv, items);
      return { ...p, skippedInvalid: 0 };
    }
    const rawPreview = parseMiracleVouchersCsv(rawCsv, allFinanceVouchers, importTarget);
    const validRecords: typeof rawPreview.records = [];
    const extraWarnings: string[] = [];
    let skippedInvalid = 0;
    rawPreview.records.forEach((rec) => {
      const check = validateMiracleImportVoucherRow(rec, allFinanceVouchers);
      if (check.isValid) {
        validRecords.push(rec);
        extraWarnings.push(...check.softWarnings.map((w) => `${rec.voucherNo || 'Row'}: ${w}`));
      } else {
        skippedInvalid++;
        extraWarnings.push(`Skipped ${rec.voucherNo || '(no voucher no)'}: ${check.hardErrors[0]}`);
      }
    });
    return {
      ...rawPreview,
      records: validRecords,
      skippedInvalid,
      warnings: [...rawPreview.warnings, ...extraWarnings],
    };
  }, [rawCsv, importTarget, parties, items, allFinanceVouchers]);

  const handleImport = async () => {
    if (!canImport) {
      notify('Permission denied: Write access to Account Master or Item Master is required.', 'error');
      return;
    }
    if (!preview || preview.records.length === 0 || importing) return;
    setImporting(true);
    try {
      const col =
        importTarget === 'PARTIES'
          ? FIRESTORE_COLLECTIONS.PARTIES
          : importTarget === 'ITEMS'
          ? FIRESTORE_COLLECTIONS.ITEMS
          : FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS;
      let count = 0;
      for (const rec of preview.records) {
        const id = await saveRecord(col, null, rec as unknown as Record<string, unknown>, 'Miracle Sync', 'Miracle CSV Import');
        if (id) count++;
      }
      notify(
        `Imported ${count} record(s) from Miracle CSV (${preview.skippedDuplicates} duplicates, ${preview.skippedInvalid} invalid skipped).`,
        'success'
      );
      setRawCsv('');
      setImportOpen(false);
    } finally {
      setImporting(false);
    }
  };

  const exports = [
    {
      title: 'Miracle Sales Book CSV',
      desc: `Domestic + Export Sales Invoices (${financeVouchers.filter((v) => v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE').length} bills)`,
      run: () => downloadTextFile(`Miracle_Sales_FY${financialYear}.csv`, buildMiracleSalesCsv(financeVouchers, companyInfo), 'text/csv'),
    },
    {
      title: 'Miracle Purchase & Job-Work CSV',
      desc: `Supplier & Vendor Purchase Bills (${financeVouchers.filter((v) => v.voucherType === 'PURCHASE_BILL').length} bills)`,
      run: () => downloadTextFile(`Miracle_Purchase_FY${financialYear}.csv`, buildMiraclePurchaseCsv(financeVouchers, companyInfo), 'text/csv'),
    },
    {
      title: 'Miracle Receipts & Payments CSV',
      desc: `Bank/Cash Receipts, Payments, CN & DN (${financeVouchers.filter((v) => ['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType)).length})`,
      run: () => downloadTextFile(`Miracle_Receipts_Payments_FY${financialYear}.csv`, buildMiracleReceiptPaymentCsv(financeVouchers), 'text/csv'),
    },
    {
      title: 'Miracle Factory Expenses CSV',
      desc: `Daily Factory Expenses & Petty Cash (${factoryExpenses.length} vouchers)`,
      run: () => downloadTextFile(`Miracle_Factory_Expenses_FY${financialYear}.csv`, buildMiracleExpensesCsv(factoryExpenses), 'text/csv'),
    },
    {
      title: 'Miracle Account / Party Master CSV',
      desc: `Sundry Debtors & Creditors with GSTIN/PAN (${parties.length} parties)`,
      run: () => downloadTextFile('Miracle_Party_Master.csv', buildMiraclePartyMasterCsv(parties), 'text/csv'),
    },
    {
      title: 'Miracle Item / Stock Master CSV',
      desc: `Valves, RM, HSN, Rates & Stock (${items.length} items)`,
      run: () => downloadTextFile('Miracle_Item_Master.csv', buildMiracleItemMasterCsv(items), 'text/csv'),
    },
    {
      title: 'Miracle GSTR-2B ITC Reconciliation CSV',
      desc: 'Purchase Bills + Factory Expense ITC eligibility sheet',
      run: () =>
        downloadTextFile(
          `Miracle_GSTR2B_ITC_FY${financialYear}.csv`,
          buildMiracleGstr2bItcCsv(financeVouchers, factoryExpenses, companyInfo?.gstin || '24'),
          'text/csv'
        ),
    },
  ];

  return (
    <div className="p-4 rounded-xl border-2 border-blue-200 dark:border-blue-800 bg-blue-50/40 dark:bg-blue-950/20 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-extrabold text-blue-950 dark:text-blue-100">
            Miracle Accounting Software (RK Software) Bi-Directional Sync Hub
          </h2>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            UTF-8 BOM Excel-ready CSV templates for Miracle Import + Smart Miracle CSV Importer with validation & duplicate prevention.
          </p>
        </div>
        {canImport && (
          <button
            onClick={() => setImportOpen(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
          >
            <Upload className="w-4 h-4" /> Import Miracle CSV
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5">
        {exports.map((ex) => (
          <div key={ex.title} className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 flex items-center justify-between gap-2">
            <div>
              <div className="text-xs font-bold text-slate-900 dark:text-white">{ex.title}</div>
              <div className="text-[11px] text-slate-500">{ex.desc}</div>
            </div>
            <button
              onClick={() => {
                ex.run();
                notify(`Downloaded ${ex.title}.`, 'success');
              }}
              className="shrink-0 inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-blue-50 text-blue-700 dark:bg-blue-900/40 dark:text-blue-200 text-xs font-semibold hover:bg-blue-100"
            >
              <Download className="w-3.5 h-3.5" /> CSV
            </button>
          </div>
        ))}
      </div>

      <Modal open={importOpen} onClose={() => !importing && setImportOpen(false)} title="Smart Miracle CSV Importer" maxWidthClass="max-w-xl">
        <div className="space-y-3 text-xs">
          <div className="flex flex-wrap gap-1.5">
            {([
              ['PARTIES', 'Account / Party Master'],
              ['ITEMS', 'Item / Stock Master'],
              ['SALES_INVOICE', 'Sales Invoices'],
              ['PURCHASE_BILL', 'Purchase Bills'],
              ['RECEIPT', 'Receipts / Payments'],
            ] as const).map(([k, lbl]) => (
              <button
                key={k}
                onClick={() => setImportTarget(k)}
                className={`px-2.5 py-1.5 rounded-md font-semibold border ${importTarget === k ? 'bg-blue-600 text-white border-blue-600' : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-700'}`}
              >
                {lbl}
              </button>
            ))}
          </div>
          <div>
            <label className="font-semibold block mb-1">Upload Miracle Exported .CSV File</label>
            <input
              type="file"
              accept=".csv,.txt"
              onChange={(e) => {
                const f = e.target.files?.[0];
                if (!f) return;
                const reader = new FileReader();
                reader.onload = () => setRawCsv(String(reader.result || ''));
                reader.readAsText(f);
              }}
              className="block w-full text-xs"
            />
          </div>
          <div>
            <label className="font-semibold block mb-1">Or Paste CSV Text (Header Row + Data Rows)</label>
            <textarea
              rows={6}
              value={rawCsv}
              onChange={(e) => setRawCsv(e.target.value)}
              placeholder="Account Name,Account Group,GSTIN,City,State..."
              className="w-full p-2 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono text-[11px]"
            />
          </div>
          {preview && (
            <div className="p-2.5 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 max-h-40 overflow-y-auto">
              <div className="font-bold">
                Ready to import: {preview.records.length} new | Skipped duplicates: {preview.skippedDuplicates} | Invalid skipped: {preview.skippedInvalid}
              </div>
              {preview.warnings.slice(0, 15).map((w, i) => (
                <div key={i} className="text-rose-600 mt-1">{w}</div>
              ))}
              {preview.warnings.length > 15 && (
                <div className="text-slate-500 mt-1">...and {preview.warnings.length - 15} more warning(s).</div>
              )}
            </div>
          )}
          <div className="flex justify-end gap-2">
            <button onClick={() => setImportOpen(false)} disabled={importing} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button
              disabled={!preview || preview.records.length === 0 || importing}
              onClick={() => void handleImport()}
              className="px-4 py-1.5 rounded-lg bg-blue-600 text-white font-semibold disabled:opacity-50"
            >
              {importing ? 'Importing...' : `Import ${preview?.records.length || 0} Records`}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
