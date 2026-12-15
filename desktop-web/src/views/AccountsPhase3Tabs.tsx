import React, { useMemo, useState } from 'react';
import { Download, Globe, Mail, MessageCircle, Package, Plus, Printer, Receipt, Trash2, Upload, Wallet } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type FinanceVoucherRecord } from '../types/erp';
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
import { printExportCommercialInvoiceWeb, printExportPackingListWeb } from '../lib/thermalLabelsAndMtcPrint';
import { Modal } from '../components/UiPrimitives';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const EXPENSE_CATEGORIES = ['ELECTRICITY', 'DIESEL', 'FREIGHT', 'TOOLING', 'MAINTENANCE', 'CONSUMABLES', 'PETTY_CASH', 'JOBWORK'] as const;
const INCOTERMS = ['FOB', 'CIF', 'CFR', 'EXW', 'DDP', 'FCA'];

export const ExportInvoicesTab: React.FC<{
  search: string;
  onSettle: (inv: FinanceVoucherRecord) => void;
}> = ({ search, onSettle }) => {
  const { financeVouchers, allFinanceVouchers, parties, companyInfo, financialYear, isAdmin, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);

  const [partyName, setPartyName] = useState('');
  const [currency, setCurrency] = useState('USD');
  const [exchangeRate, setExchangeRate] = useState('84.00');
  const [incoterms, setIncoterms] = useState('FOB');
  const [lutOrIgstType, setLutOrIgstType] = useState('LUT_ZERO_RATED');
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

  const handleSave = async () => {
    if (!partyName.trim() || !itemDesc.trim()) {
      notify('Enter Overseas Buyer Name and Valve Description.', 'error');
      return;
    }
    const today = formatDmy(new Date());
    const seq = allFinanceVouchers.filter((v) => v.voucherType === 'EXPORT_INVOICE' || v.isExport).length + 1;
    const vNo = `EXP/${financialYear}/${String(seq).padStart(3, '0')}`;
    const qVal = Math.max(1, Number(qty) || 1);
    const rVal = Math.max(0, Number(rate) || 0);
    const frVal = Math.max(0, Number(freight) || 0);
    const fx = Math.max(1, Number(exchangeRate) || 84);
    const sub = qVal * rVal;
    const igstAmt = lutOrIgstType === 'WITH_IGST' ? sub * 0.18 : 0;
    const net = sub + frVal + igstAmt;

    const cratesJson = serializeExportCrates([
      {
        crateNo: crateNo || 'CRATE-01',
        dimensionsCm: crateDims || '120 x 100 x 90 cm',
        valveSummary: itemDesc.trim(),
        qty: qVal,
        netWeightKg: Number(crateNetWt) || 0,
        grossWeightKg: Number(crateGrossWt) || 0,
        cbm: Number(crateCbm) || 1.0,
      },
    ]);

    await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      null,
      {
        voucherType: 'EXPORT_INVOICE',
        voucherNo: vNo,
        voucherDate: today,
        dueDate: addDaysDmy(today, 45),
        partyName: partyName.trim(),
        partyGstin: 'OVERSEAS',
        partyType: 'CUSTOMER',
        gstType: lutOrIgstType === 'WITH_IGST' ? 'IGST' : 'EXEMPT',
        refDocNo: '',
        soOrPoNo: soNo.trim(),
        ewayBillNo: '',
        vehicleNo: '',
        transportName: '',
        itemsJson: JSON.stringify([
          { itemName: itemDesc.trim(), hsnCode: hsnCode.trim(), uom: 'NOS', qty: qVal, rate: rVal, gstPercent: lutOrIgstType === 'WITH_IGST' ? 18 : 0 },
        ]),
        subTotal: sub,
        freightAmount: frVal,
        packingAmount: 0,
        cgstAmount: 0,
        sgstAmount: 0,
        igstAmount: igstAmt,
        tcsAmount: 0,
        tdsAmount: 0,
        roundOffAmount: 0,
        netAmount: net,
        paidAmount: 0,
        balanceAmount: net,
        paymentMode: '',
        paymentRef: '',
        isExport: true,
        currency,
        exchangeRate: fx,
        incoterms,
        portOfLoading: portOfLoading.trim(),
        portOfDischarge: portOfDischarge.trim(),
        shippingBillNo: shippingBillNo.trim(),
        lutOrIgstType,
        packingCratesJson: cratesJson,
        status: 'UNPAID',
        remark: remark.trim() || `Export under LUT ${companyInfo?.exportLutNo || ''}`,
      },
      'Accounts & Billing',
      vNo
    );
    setOpen(false);
    notify(`Created Export Commercial Invoice ${vNo} (${currency} ${fmt(net)}).`, 'success');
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
        <button
          onClick={() => {
            setPortOfLoading(companyInfo?.defaultPortOfLoading || 'Mundra Sea Port, Gujarat');
            setOpen(true);
          }}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold hover:bg-indigo-700"
        >
          <Plus className="w-3.5 h-3.5" /> New Export Invoice
        </button>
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
              return (
                <tr key={inv.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                  <td className="p-2.5 font-bold text-indigo-700 dark:text-indigo-400">
                    {inv.voucherNo}
                    <div className="text-[10px] text-slate-500">{inv.voucherDate}</div>
                  </td>
                  <td className="p-2.5 font-medium">{inv.partyName}</td>
                  <td className="p-2.5 text-[11px]">
                    <b>{inv.incoterms || 'FOB'}</b> | {inv.portOfLoading || 'Mundra'} -&gt; {inv.portOfDischarge || 'Overseas'}
                  </td>
                  <td className="p-2.5 text-[11px]">
                    {inv.lutOrIgstType || 'LUT_ZERO_RATED'}
                    <div className="text-[10px] text-slate-500">SB: {inv.shippingBillNo || 'Pending'} | {crates.length} crate(s)</div>
                  </td>
                  <td className="p-2.5 text-right font-bold">{curr} {fmt(inv.netAmount)}</td>
                  <td className="p-2.5 text-right font-semibold text-emerald-700">INR {fmt(inv.netAmount * fx)}</td>
                  <td className="p-2.5 text-center">
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${inv.status === 'PAID' ? 'bg-emerald-100 text-emerald-700' : 'bg-amber-100 text-amber-700'}`}>
                      {inv.status}
                    </span>
                  </td>
                  <td className="p-2.5 text-right whitespace-nowrap space-x-1">
                    <button onClick={() => printExportCommercialInvoiceWeb(companyInfo, inv, p)} title="Print Commercial Invoice" className="px-2 py-1 rounded bg-indigo-50 text-indigo-700 font-semibold hover:bg-indigo-100">
                      <Printer className="w-3.5 h-3.5 inline mr-1" />Comm. Inv
                    </button>
                    <button onClick={() => printExportPackingListWeb(companyInfo, inv, p)} title="Print Export Packing List" className="px-2 py-1 rounded bg-slate-100 text-slate-700 font-semibold hover:bg-slate-200">
                      <Package className="w-3.5 h-3.5 inline mr-1" />Pack List
                    </button>
                    {inv.balanceAmount > 0.5 && (
                      <button onClick={() => onSettle(inv)} title="Record Remittance" className="p-1.5 rounded bg-emerald-50 text-emerald-700"><Wallet className="w-3.5 h-3.5 inline" /></button>
                    )}
                    <button onClick={() => openWhatsAppShare(p?.whatsapp || p?.mobile, `GVPL Export Invoice ${inv.voucherNo} — ${curr} ${fmt(inv.netAmount)} (${inv.incoterms})`)} className="p-1.5 rounded bg-green-50 text-green-700"><MessageCircle className="w-3.5 h-3.5 inline" /></button>
                    <button onClick={() => openEmailShare(p?.email, `Export Commercial Invoice ${inv.voucherNo}`, `Dear ${inv.partyName},\n\nExport Invoice ${inv.voucherNo} for ${curr} ${fmt(inv.netAmount)} (${inv.incoterms}).`)} className="p-1.5 rounded bg-blue-50 text-blue-700"><Mail className="w-3.5 h-3.5 inline" /></button>
                    {isAdmin && (
                      <button onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, inv.id, 'Accounts & Billing', inv.voucherNo)} className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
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

      <Modal open={open} onClose={() => setOpen(false)} title="Create Export Commercial Invoice & Crate Packing List" maxWidthClass="max-w-2xl">
        <div className="space-y-3 text-xs">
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
                  setExchangeRate(c === 'EUR' ? '91.50' : c === 'GBP' ? '106.00' : c === 'AED' ? '22.90' : '84.00');
                }}
                className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="USD">USD</option>
                <option value="EUR">EUR</option>
                <option value="GBP">GBP</option>
                <option value="AED">AED</option>
              </select>
            </div>
            <div><label className="font-semibold">FX Rate (INR)</label><input value={exchangeRate} onChange={(e) => setExchangeRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div>
              <label className="font-semibold">Incoterms</label>
              <select value={incoterms} onChange={(e) => setIncoterms(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                {INCOTERMS.map((i) => <option key={i} value={i}>{i}</option>)}
              </select>
            </div>
            <div>
              <label className="font-semibold">GST / LUT Mode</label>
              <select value={lutOrIgstType} onChange={(e) => setLutOrIgstType(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="LUT_ZERO_RATED">LUT (0% Zero-Rated)</option>
                <option value="WITH_IGST">With IGST (18%)</option>
              </select>
            </div>
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div><label className="font-semibold">Port of Loading</label><input value={portOfLoading} onChange={(e) => setPortOfLoading(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Port of Discharge</label><input value={portOfDischarge} onChange={(e) => setPortOfDischarge(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Shipping Bill / B/L No</label><input value={shippingBillNo} onChange={(e) => setShippingBillNo(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div><label className="font-semibold">Valve / Cargo Description *</label><input value={itemDesc} onChange={(e) => setItemDesc(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="grid grid-cols-4 gap-2">
            <div><label className="font-semibold">HS Code</label><input value={hsnCode} onChange={(e) => setHsnCode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Qty (NOS)</label><input value={qty} onChange={(e) => setQty(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Unit Rate ({currency})</label><input value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Freight ({currency})</label><input value={freight} onChange={(e) => setFreight(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="p-2.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-700 space-y-2">
            <div className="font-bold text-slate-700 dark:text-slate-200">Seaworthy Wooden Crate Packing Details</div>
            <div className="grid grid-cols-5 gap-2">
              <div><label>Crate No</label><input value={crateNo} onChange={(e) => setCrateNo(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Dimensions</label><input value={crateDims} onChange={(e) => setCrateDims(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Net Wt (kg)</label><input value={crateNetWt} onChange={(e) => setCrateNetWt(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>Gross Wt (kg)</label><input value={crateGrossWt} onChange={(e) => setCrateGrossWt(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label>CBM</label><input value={crateCbm} onChange={(e) => setCrateCbm(e.target.value)} className="w-full mt-0.5 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            </div>
          </div>
          <div><label className="font-semibold">Remarks / Declaration</label><input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setOpen(false)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void handleSave()} className="px-4 py-1.5 rounded-lg bg-indigo-600 text-white font-semibold">Save Export Invoice</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const FactoryExpensesTab: React.FC<{ search: string }> = ({ search }) => {
  const { factoryExpenses, allFactoryExpenses, financialYear, isAdmin, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);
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

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      factoryExpenses.filter(
        (e) =>
          !q ||
          e.expenseNo.toLowerCase().includes(q) ||
          e.category.toLowerCase().includes(q) ||
          e.vendorName.toLowerCase().includes(q) ||
          e.ledgerName.toLowerCase().includes(q)
      ),
    [factoryExpenses, q]
  );

  const totalSpend = filtered.reduce((s, e) => s + Number(e.totalAmount || 0), 0);
  const eligibleItc = filtered.filter((e) => e.itcEligible).reduce((s, e) => s + Number(e.gstAmount || 0), 0);

  const handleSave = async () => {
    const taxVal = Number(taxableAmount) || 0;
    if (!vendorName.trim() || taxVal <= 0) {
      notify('Enter Vendor/Payee and Taxable Amount.', 'error');
      return;
    }
    const gPct = Number(gstPercent) || 0;
    const gAmt = (taxVal * gPct) / 100;
    const tot = taxVal + gAmt;
    const expNo = `EXP/${financialYear}/${String(allFactoryExpenses.length + 1).padStart(3, '0')}`;
    await saveRecord(
      FIRESTORE_COLLECTIONS.FACTORY_EXPENSES,
      null,
      {
        expenseNo: expNo,
        expenseDate: formatDmy(new Date()),
        category,
        ledgerName: ledgerName.trim() || `${category} Expense A/c`,
        vendorName: vendorName.trim(),
        gstin: gstin.trim().toUpperCase(),
        taxableAmount: taxVal,
        gstPercent: gPct,
        gstAmount: gAmt,
        totalAmount: tot,
        paymentMode: paymentMode.trim(),
        refNo: refNo.trim(),
        itcEligible,
        status: 'PAID',
        remark: remark.trim(),
      },
      'Accounts & Billing',
      expNo
    );
    setOpen(false);
    setVendorName('');
    setTaxableAmount('');
    setRefNo('');
    setRemark('');
    notify(`Saved Factory Expense ${expNo}.`, 'success');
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
          <button onClick={() => setOpen(true)} className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold">
            <Plus className="w-3.5 h-3.5" /> Log Expense
          </button>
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
                <td className="p-2.5">{e.vendorName}<div className="text-[10px] text-slate-500">{e.gstin || 'URP'} | {e.paymentMode}</div></td>
                <td className="p-2.5 text-right">INR {fmt(e.taxableAmount)}</td>
                <td className="p-2.5 text-right">INR {fmt(e.gstAmount)} ({e.gstPercent}%)</td>
                <td className="p-2.5 text-right font-bold">INR {fmt(e.totalAmount)}</td>
                <td className="p-2.5 text-center">
                  <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${e.itcEligible ? 'bg-emerald-100 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
                    {e.itcEligible ? 'YES' : 'NO'}
                  </span>
                </td>
                <td className="p-2.5 text-right">
                  {isAdmin && (
                    <button onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.FACTORY_EXPENSES, e.id, 'Accounts & Billing', e.expenseNo)} className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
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

      <Modal open={open} onClose={() => setOpen(false)} title="Log Daily Factory Expense / Petty Cash" maxWidthClass="max-w-lg">
        <div className="space-y-3 text-xs">
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Expense Category</label>
              <select
                value={category}
                onChange={(e) => {
                  setCategory(e.target.value);
                  setLedgerName(`${e.target.value.replace('_', ' ')} Expense A/c`);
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
            <div><label className="font-semibold">GSTIN (for ITC)</label><input value={gstin} onChange={(e) => setGstin(e.target.value.toUpperCase().slice(0, 15))} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">Taxable Amount (INR) *</label><input type="number" value={taxableAmount} onChange={(e) => setTaxableAmount(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">GST %</label><input type="number" value={gstPercent} onChange={(e) => setGstPercent(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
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
            <button onClick={() => void handleSave()} className="px-4 py-1.5 rounded-lg bg-blue-600 text-white font-semibold">Save Expense</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const MiracleSyncHubSection: React.FC = () => {
  const { financeVouchers, allFinanceVouchers, factoryExpenses, parties, items, companyInfo, financialYear, saveRecord, notify } = useErp();
  const [importOpen, setImportOpen] = useState(false);
  const [importTarget, setImportTarget] = useState<'PARTIES' | 'ITEMS' | 'SALES_INVOICE' | 'PURCHASE_BILL' | 'RECEIPT'>('PARTIES');
  const [rawCsv, setRawCsv] = useState('');
  const [importing, setImporting] = useState(false);

  const preview = useMemo(() => {
    if (!rawCsv.trim()) return null;
    if (importTarget === 'PARTIES') return parseMiraclePartiesCsv(rawCsv, parties);
    if (importTarget === 'ITEMS') return parseMiracleItemsCsv(rawCsv, items);
    return parseMiracleVouchersCsv(rawCsv, allFinanceVouchers, importTarget);
  }, [rawCsv, importTarget, parties, items, allFinanceVouchers]);

  const handleImport = async () => {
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
        await saveRecord(col, null, rec as unknown as Record<string, unknown>, 'Miracle Sync', 'Miracle CSV Import');
        count++;
      }
      notify(`Imported ${count} records from Miracle CSV (${preview.skippedDuplicates} duplicates skipped).`, 'success');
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
      run: () => downloadTextFile(`Miracle_GSTR2B_ITC_FY${financialYear}.csv`, buildMiracleGstr2bItcCsv(financeVouchers, factoryExpenses), 'text/csv'),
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
            UTF-8 BOM Excel-ready CSV templates for Miracle Import + Smart Miracle CSV Importer with automatic header mapping & duplicate prevention.
          </p>
        </div>
        <button
          onClick={() => setImportOpen(true)}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
        >
          <Upload className="w-4 h-4" /> Import Miracle CSV
        </button>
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
            <div className="p-2.5 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700">
              <div className="font-bold">
                Ready to import: {preview.records.length} new record(s) | Auto-skipped duplicates: {preview.skippedDuplicates}
              </div>
              {preview.warnings.map((w, i) => (
                <div key={i} className="text-rose-600 mt-1">{w}</div>
              ))}
            </div>
          )}
          <div className="flex justify-end gap-2">
            <button onClick={() => setImportOpen(false)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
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
