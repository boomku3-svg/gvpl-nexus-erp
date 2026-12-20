import React, { useCallback, useMemo, useRef, useState } from 'react';
import { Download, Mail, MessageCircle, Plus, Printer, ReceiptText, Trash2, Wallet } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type DispatchRecord, type FinanceVoucherRecord } from '../types/erp';
import {
  addDaysDmy,
  computePartyAgeingLedger,
  downloadTextFile,
  formatDmy,
  generateGstr1Csv,
  generateGstr3bCsv,
  generateNicEwayBillJson,
  generateTallyPrimeXml,
  nextVoucherNo,
  openEmailShare,
  openWhatsAppShare,
} from '../lib/enterpriseEngines';
import { printGstTaxInvoiceWeb } from '../lib/thermalLabelsAndMtcPrint';
import { Modal } from '../components/UiPrimitives';
import { ExportInvoicesTab, FactoryExpensesTab, MiracleSyncHubSection } from './AccountsPhase3Tabs';
import { EInvoiceTab, OrderJobCostingTab, PdcBankReconTab, TdsTcsTab } from './AccountsPhase4Tabs';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import { resolvePartyTaxDefaults } from '../lib/erpValidation';

type AccountsTab =
  | 'SALES_INVOICES'
  | 'E_INVOICE'
  | 'EXPORT_INVOICES'
  | 'PURCHASE_BILLS'
  | 'RECEIPTS_NOTES'
  | 'PDC_BANK'
  | 'TDS_TCS'
  | 'JOB_COSTING'
  | 'FACTORY_EXPENSES'
  | 'AGEING'
  | 'EXPORTS';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const AccountsBillingView: React.FC = () => {
  const {
    financeVouchers,
    allFinanceVouchers,
    dispatchRecords,
    purchaseDocs,
    storeTxns,
    parties,
    items,
    configMasters,
    salesDocs,
    companyInfo,
    financialYear,
    isAdmin,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();

  const [tab, setTab] = useState<AccountsTab>('SALES_INVOICES');
  const [search, setSearch] = useState('');
  const [modalType, setModalType] = useState<FinanceVoucherRecord['voucherType'] | null>(null);
  const [settleTarget, setSettleTarget] = useState<FinanceVoucherRecord | null>(null);
  const [settleAmt, setSettleAmt] = useState('');
  const [settleMode, setSettleMode] = useState('NEFT / RTGS');
  const [settleRef, setSettleRef] = useState('');

  // New voucher form state
  const [partyName, setPartyName] = useState('');
  const [partyGstin, setPartyGstin] = useState('');
  const [refDocNo, setRefDocNo] = useState('');
  const [soOrPoNo, setSoOrPoNo] = useState('');
  const [itemDesc, setItemDesc] = useState('Industrial Valves Supply');
  const [hsnCode, setHsnCode] = useState('84818030');
  const [qty, setQty] = useState('10');
  const [rate, setRate] = useState('1250');
  const [gstPct, setGstPct] = useState('18');
  const [tdsPct, setTdsPct] = useState('0');
  const [tcsPct, setTcsPct] = useState('0');
  const [ewayBillNo, setEwayBillNo] = useState('');
  const [vehicleNo, setVehicleNo] = useState('');
  const [transportName, setTransportName] = useState('');
  const [paymentMode, setPaymentMode] = useState('NEFT / RTGS');
  const [paymentRef, setPaymentRef] = useState('');
  const [remark, setRemark] = useState('');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const voucherBaselineRef = useRef<string | null>(null);

  const voucherDraftKey = modalType ? `voucher_form:${modalType}` : '';

  const buildCleanVoucherSnapshot = useCallback(() => ({
    partyName: '',
    partyGstin: '',
    refDocNo: '',
    soOrPoNo: '',
    itemDesc: 'Industrial Valves Supply',
    hsnCode: '84818030',
    qty: '10',
    rate: '1250',
    gstPct: '18',
    tdsPct: '0',
    tcsPct: '0',
    ewayBillNo: '',
    vehicleNo: '',
    transportName: '',
    paymentMode: 'NEFT / RTGS',
    paymentRef: '',
    remark: '',
  }), []);

  const applyVoucherSnapshot = useCallback((v: ReturnType<typeof buildCleanVoucherSnapshot>) => {
    setPartyName(v.partyName);
    setPartyGstin(v.partyGstin);
    setRefDocNo(v.refDocNo);
    setSoOrPoNo(v.soOrPoNo);
    setItemDesc(v.itemDesc);
    setHsnCode(v.hsnCode);
    setQty(v.qty);
    setRate(v.rate);
    setGstPct(v.gstPct);
    setTdsPct(v.tdsPct || '0');
    setTcsPct(v.tcsPct || '0');
    setEwayBillNo(v.ewayBillNo);
    setVehicleNo(v.vehicleNo);
    setTransportName(v.transportName);
    setPaymentMode(v.paymentMode);
    setPaymentRef(v.paymentRef);
    setRemark(v.remark);
  }, []);

  const openVoucherModal = useCallback((type: FinanceVoucherRecord['voucherType']) => {
    const clean = buildCleanVoucherSnapshot();
    const key = `voucher_form:${type}`;
    voucherBaselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(key);
    if (saved) {
      applyVoucherSnapshot({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyVoucherSnapshot(clean);
      setDraftRestoredAt(null);
    }
    setModalType(type);
  }, [buildCleanVoucherSnapshot, applyVoucherSnapshot]);

  const voucherDraftSnapshot = useMemo(
    () => ({
      partyName,
      partyGstin,
      refDocNo,
      soOrPoNo,
      itemDesc,
      hsnCode,
      qty,
      rate,
      gstPct,
      tdsPct,
      tcsPct,
      ewayBillNo,
      vehicleNo,
      transportName,
      paymentMode,
      paymentRef,
      remark,
    }),
    [
      partyName,
      partyGstin,
      refDocNo,
      soOrPoNo,
      itemDesc,
      hsnCode,
      qty,
      rate,
      gstPct,
      tdsPct,
      tcsPct,
      ewayBillNo,
      vehicleNo,
      transportName,
      paymentMode,
      paymentRef,
      remark,
    ]
  );

  useDraftAutoSave({
    open: modalType !== null,
    draftKey: voucherDraftKey,
    sessionKey: voucherDraftKey,
    snapshot: voucherDraftSnapshot,
    baselineRef: voucherBaselineRef,
  });

  const q = search.trim().toLowerCase();
  const salesInvoices = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          v.voucherType === 'SALES_INVOICE' &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q) || v.refDocNo.toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const purchaseBills = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          v.voucherType === 'PURCHASE_BILL' &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q) || v.soOrPoNo.toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const otherVouchers = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          ['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const ageingRows = useMemo(
    () =>
      computePartyAgeingLedger(financeVouchers, parties).filter(
        (r) => !q || r.partyName.toLowerCase().includes(q) || r.partyGstin.toLowerCase().includes(q)
      ),
    [financeVouchers, parties, q]
  );

  const unbilledChallans = useMemo(() => {
    const billed = new Set(
      allFinanceVouchers
        .filter((v) => v.voucherType === 'SALES_INVOICE' && v.status !== 'CANCELLED')
        .map((v) => v.refDocNo.trim().toUpperCase())
    );
    return dispatchRecords
      .filter((d) => d.recordType !== 'PACKING' && d.dispatchNo && !billed.has(d.dispatchNo.trim().toUpperCase()))
      .slice(0, 8);
  }, [dispatchRecords, allFinanceVouchers]);

  const totalReceivable = salesInvoices.filter((v) => v.status !== 'CANCELLED').reduce((s, v) => s + Number(v.balanceAmount || 0), 0);
  const totalPayable = purchaseBills.filter((v) => v.status !== 'CANCELLED').reduce((s, v) => s + Number(v.balanceAmount || 0), 0);
  const outGst = salesInvoices.filter((v) => v.status !== 'CANCELLED').reduce((s, v) => s + Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0), 0);
  const inItc = purchaseBills.filter((v) => v.status !== 'CANCELLED').reduce((s, v) => s + Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0), 0);

  const handleInvoiceFromDc = async (dc: DispatchRecord) => {
    const party = parties.find((p) => p.companyName.toUpperCase() === dc.customerName.toUpperCase());
    const linkedSo = salesDocs.find((s) => s.docNo.toUpperCase() === (dc.soNo || '').toUpperCase());
    const compState = (companyInfo?.gstin || '24').slice(0, 2);
    const custGstin = dc.customerGstin || party?.gstin || '';
    const isInter = custGstin.length >= 2 && custGstin.slice(0, 2) !== compState;
    const itemRec = items.find((i) => i.itemName.toUpperCase() === (dc.productName || '').toUpperCase());
    const hsnCode = itemRec?.hsnCode || '84818030';
    const hsnRec = configMasters.find((c) => c.masterType === 'HSN' && c.code.toUpperCase() === hsnCode.toUpperCase());
    const hsnGst = hsnRec
      ? (() => {
          const a = Number(hsnRec.numericA || 0);
          const b = Number(hsnRec.numericB || 0);
          const c = Number(hsnRec.numericC || 0);
          const inv = c > a && Math.abs(a + b - c) < 0.01;
          return inv ? c : a;
        })()
      : 0;
    const effectiveGst = Number(itemRec?.gstPercent || 0) > 0 ? Number(itemRec!.gstPercent) : hsnGst > 0 ? hsnGst : 18;
    const unitRate =
      itemRec && itemRec.price > 0
        ? itemRec.price
        : linkedSo && dc.totalQty > 0
          ? linkedSo.subTotal / dc.totalQty
          : 1250;
    const lineQty = Math.max(1, Number(dc.totalQty || 1));
    const sub = lineQty * unitRate;
    const tax = (sub * effectiveGst) / 100;
    const partyTax = resolvePartyTaxDefaults(party);
    const tcsAmt = partyTax.tcsApplicable ? Number(((sub * partyTax.tcsPercent) / 100).toFixed(2)) : 0;
    const tdsAmt = partyTax.tdsApplicable ? Number(((sub * partyTax.tdsPercent) / 100).toFixed(2)) : 0;
    const net = Number((sub + tax + tcsAmt - tdsAmt).toFixed(2));
    const today = formatDmy(new Date());
    const invNo = nextVoucherNo(allFinanceVouchers, 'SALES_INVOICE', financialYear);
    await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      null,
      {
        voucherType: 'SALES_INVOICE',
        voucherNo: invNo,
        voucherDate: today,
        dueDate: addDaysDmy(today, Math.max(7, Number(party?.creditDays || 30))),
        partyName: dc.customerName,
        partyGstin: custGstin,
        partyType: 'CUSTOMER',
        gstType: isInter ? 'IGST' : 'CGST_SGST',
        refDocNo: dc.dispatchNo,
        soOrPoNo: dc.soNo || '',
        ewayBillNo: '',
        vehicleNo: dc.vehicleNo || '',
        transportName: dc.transportName || '',
        itemsJson: JSON.stringify([
          {
            itemName: dc.productName || `Industrial Valves (${dc.prcNo})`,
            hsnCode,
            uom: itemRec?.uom || 'NOS',
            qty: lineQty,
            rate: unitRate,
            gstPercent: effectiveGst,
            batchOrHeatNo: dc.prcNo,
          },
        ]),
        subTotal: sub,
        freightAmount: 0,
        packingAmount: 0,
        cgstAmount: isInter ? 0 : tax / 2,
        sgstAmount: isInter ? 0 : tax / 2,
        igstAmount: isInter ? tax : 0,
        tcsAmount: tcsAmt,
        tdsAmount: tdsAmt,
        roundOffAmount: 0,
        netAmount: net,
        paidAmount: 0,
        balanceAmount: net,
        paymentMode: '',
        paymentRef: '',
        status: 'UNPAID',
        remark: `Auto-generated from Delivery Challan ${dc.dispatchNo}`,
      },
      'Accounts & Billing',
      invNo
    );
    notify(`Generated GST Tax Invoice ${invNo} from ${dc.dispatchNo}.`, 'success');
  };

  const handleSaveNewVoucher = async () => {
    if (!modalType || !partyName.trim()) {
      notify('Enter Party Name to save voucher.', 'error');
      return;
    }
    const today = formatDmy(new Date());
    const vNo = nextVoucherNo(allFinanceVouchers, modalType, financialYear);
    const isDirectPay = modalType === 'RECEIPT' || modalType === 'PAYMENT';
    const qVal = isDirectPay ? 1 : Math.max(0.01, Number(qty || 1));
    const rVal = Math.max(0, Number(rate || 0));
    const gVal = isDirectPay ? 0 : Math.max(0, Number(gstPct || 18));
    const sub = qVal * rVal;
    const tax = (sub * gVal) / 100;
    const tcsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tcsPct || 0)));
    const tdsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tdsPct || 0)));
    const tcsAmt = Number(((sub * tcsRate) / 100).toFixed(2));
    const tdsAmt = Number(((sub * tdsRate) / 100).toFixed(2));
    const compState = (companyInfo?.gstin || '24').slice(0, 2);
    const isInter = !isDirectPay && partyGstin.trim().length >= 2 && partyGstin.trim().slice(0, 2) !== compState;
    const net = Number(Math.max(0, sub + tax + tcsAmt - tdsAmt).toFixed(2));

    await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      null,
      {
        voucherType: modalType,
        voucherNo: vNo,
        voucherDate: today,
        dueDate: addDaysDmy(today, 30),
        partyName: partyName.trim(),
        partyGstin: partyGstin.trim().toUpperCase(),
        partyType: ['PURCHASE_BILL', 'PAYMENT', 'DEBIT_NOTE'].includes(modalType) ? 'SUPPLIER' : 'CUSTOMER',
        gstType: isDirectPay ? 'EXEMPT' : isInter ? 'IGST' : 'CGST_SGST',
        refDocNo: refDocNo.trim(),
        soOrPoNo: soOrPoNo.trim(),
        ewayBillNo: ewayBillNo.trim(),
        vehicleNo: vehicleNo.trim().toUpperCase(),
        transportName: transportName.trim(),
        itemsJson: isDirectPay ? '[]' : JSON.stringify([{ itemName: itemDesc, hsnCode, uom: 'NOS', qty: qVal, rate: rVal, gstPercent: gVal }]),
        subTotal: sub,
        freightAmount: 0,
        packingAmount: 0,
        cgstAmount: isInter || isDirectPay ? 0 : tax / 2,
        sgstAmount: isInter || isDirectPay ? 0 : tax / 2,
        igstAmount: isInter && !isDirectPay ? tax : 0,
        tcsAmount: tcsAmt,
        tdsAmount: tdsAmt,
        roundOffAmount: 0,
        netAmount: net,
        paidAmount: isDirectPay ? net : 0,
        balanceAmount: isDirectPay ? 0 : net,
        paymentMode,
        paymentRef,
        status: isDirectPay ? 'PAID' : 'UNPAID',
        remark: remark.trim(),
      },
      'Accounts & Billing',
      vNo
    );
    clearLocalDraft(voucherDraftKey);
    setDraftRestoredAt(null);
    setModalType(null);
    setRefDocNo('');
    setSoOrPoNo('');
    setRemark('');
    notify(`Saved ${modalType.replace('_', ' ')} ${vNo}.`, 'success');
  };

  const handleSettle = async () => {
    if (!settleTarget) return;
    const rawAmt = Number(settleAmt || 0);
    if (rawAmt <= 0) return;
    const currentBal = Math.max(0, Number(settleTarget.balanceAmount || 0));
    if (currentBal <= 0.01) {
      notify(`Voucher ${settleTarget.voucherNo} is already settled.`, 'info');
      setSettleTarget(null);
      return;
    }
    const amt = Math.min(rawAmt, currentBal);
    if (rawAmt > currentBal + 0.01) {
      notify(`Settlement capped at remaining balance INR ${fmt(currentBal)}.`, 'info');
    }
    const newPaid = Math.min(settleTarget.netAmount, Number(settleTarget.paidAmount || 0) + amt);
    const newBal = Math.max(0, Number(settleTarget.netAmount || 0) - newPaid);
    const newStatus = newBal <= 0.5 ? 'PAID' : 'PARTIAL';
    await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      settleTarget.id,
      {
        paidAmount: newPaid,
        balanceAmount: newBal,
        status: newStatus,
        paymentMode: settleMode,
        paymentRef: settleRef,
      },
      'Accounts & Billing',
      settleTarget.voucherNo
    );
    const contraType = settleTarget.voucherType === 'PURCHASE_BILL' ? 'PAYMENT' : 'RECEIPT';
    const contraNo = nextVoucherNo(allFinanceVouchers, contraType, financialYear);
    await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      null,
      {
        voucherType: contraType,
        voucherNo: contraNo,
        voucherDate: formatDmy(new Date()),
        dueDate: '',
        partyName: settleTarget.partyName,
        partyGstin: settleTarget.partyGstin,
        partyType: settleTarget.partyType,
        gstType: 'EXEMPT',
        refDocNo: settleTarget.voucherNo,
        soOrPoNo: settleTarget.soOrPoNo,
        ewayBillNo: '',
        vehicleNo: '',
        transportName: '',
        itemsJson: '[]',
        subTotal: amt,
        freightAmount: 0,
        packingAmount: 0,
        cgstAmount: 0,
        sgstAmount: 0,
        igstAmount: 0,
        tcsAmount: 0,
        tdsAmount: 0,
        roundOffAmount: 0,
        netAmount: amt,
        paidAmount: amt,
        balanceAmount: 0,
        paymentMode: settleMode,
        paymentRef: settleRef,
        status: 'PAID',
        remark: `Settlement against ${settleTarget.voucherNo}`,
      },
      'Accounts & Billing',
      contraNo
    );
    setSettleTarget(null);
    notify(`Recorded INR ${fmt(amt)} against ${settleTarget.voucherNo}.`, 'success');
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 dark:text-white flex items-center gap-2">
            <ReceiptText className="w-5 h-5 text-blue-600" />
            Accounts, GST, Exports & Miracle Sync
          </h1>
          <p className="text-xs text-slate-500">
            GST Tax Invoices, USD/EUR Export Commercial Invoices, 3-Way Purchase Bills, Factory Expenses, 30/60/90d Ageing & Miracle/Tally/GSTR Sync
          </p>
        </div>
        <button
          onClick={() => openVoucherModal(tab === 'PURCHASE_BILLS' ? 'PURCHASE_BILL' : tab === 'RECEIPTS_NOTES' ? 'RECEIPT' : 'SALES_INVOICE')}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
        >
          <Plus className="w-4 h-4" /> New Voucher
        </button>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="p-3 rounded-xl border border-amber-200 bg-amber-50/70 dark:bg-amber-950/30 dark:border-amber-800">
          <div className="text-[11px] font-semibold text-amber-800 dark:text-amber-300">Receivable Due</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(totalReceivable)}</div>
        </div>
        <div className="p-3 rounded-xl border border-rose-200 bg-rose-50/70 dark:bg-rose-950/30 dark:border-rose-800">
          <div className="text-[11px] font-semibold text-rose-800 dark:text-rose-300">Payable Due</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(totalPayable)}</div>
        </div>
        <div className="p-3 rounded-xl border border-blue-200 bg-blue-50/70 dark:bg-blue-950/30 dark:border-blue-800">
          <div className="text-[11px] font-semibold text-blue-800 dark:text-blue-300">Output GST (Sales)</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(outGst)}</div>
        </div>
        <div className="p-3 rounded-xl border border-emerald-200 bg-emerald-50/70 dark:bg-emerald-950/30 dark:border-emerald-800">
          <div className="text-[11px] font-semibold text-emerald-800 dark:text-emerald-300">Eligible Input ITC</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(inItc)}</div>
        </div>
      </div>

      {/* Tabs + Search */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {([
            ['SALES_INVOICES', 'Sales Invoices'],
            ['E_INVOICE', 'e-Invoice IRN'],
            ['EXPORT_INVOICES', 'Export (USD/EUR)'],
            ['PURCHASE_BILLS', 'Purchase Bills (3-Way)'],
            ['RECEIPTS_NOTES', 'Receipts, Payments & CN/DN'],
            ['PDC_BANK', 'PDC & Bank Recon'],
            ['TDS_TCS', 'TDS & TCS'],
            ['JOB_COSTING', 'Order Job Costing'],
            ['FACTORY_EXPENSES', 'Factory Expenses'],
            ['AGEING', 'Party Ageing (30/60/90d)'],
            ['EXPORTS', 'Miracle, Tally & GST'],
          ] as [AccountsTab, string][]).map(([id, label]) => (
            <button
              key={id}
              onClick={() => setTab(id)}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition ${
                tab === id
                  ? 'bg-blue-600 text-white'
                  : 'bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
        {tab !== 'EXPORTS' && (
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search voucher no, party, GSTIN, DC/PO..."
            className="px-3 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 w-64"
          />
        )}
      </div>

      {/* Tab 1: Sales Invoices */}
      {tab === 'SALES_INVOICES' && (
        <div className="space-y-3">
          {unbilledChallans.length > 0 && (
            <div className="p-3 rounded-xl border border-blue-200 bg-blue-50/60 dark:bg-blue-950/20 dark:border-blue-800">
              <div className="text-xs font-bold text-blue-900 dark:text-blue-200 mb-2">
                1-Click Generate GST Tax Invoice from Unbilled Delivery Challans ({unbilledChallans.length})
              </div>
              <div className="flex flex-wrap gap-2">
                {unbilledChallans.map((dc) => (
                  <button
                    key={dc.id}
                    onClick={() => void handleInvoiceFromDc(dc)}
                    className="px-2.5 py-1 rounded-md bg-white dark:bg-slate-900 border border-blue-300 text-xs font-semibold text-blue-700 hover:bg-blue-100"
                  >
                    + Invoice {dc.dispatchNo} ({dc.customerName})
                  </button>
                ))}
              </div>
            </div>
          )}

          <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
            <table className="w-full text-xs">
              <thead className="bg-slate-50 dark:bg-slate-800/60 text-slate-600 dark:text-slate-300">
                <tr>
                  <th className="p-2.5 text-left">Invoice No</th>
                  <th className="p-2.5 text-left">Date / Due</th>
                  <th className="p-2.5 text-left">Customer & GSTIN</th>
                  <th className="p-2.5 text-left">DC / SO / E-Way</th>
                  <th className="p-2.5 text-right">Net Amount</th>
                  <th className="p-2.5 text-right">Balance</th>
                  <th className="p-2.5 text-center">Status</th>
                  <th className="p-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {salesInvoices.map((inv) => {
                  const p = parties.find((x) => x.companyName.toUpperCase() === inv.partyName.toUpperCase());
                  return (
                    <tr key={inv.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                      <td className="p-2.5 font-bold text-blue-700 dark:text-blue-400">{inv.voucherNo}</td>
                      <td className="p-2.5">{inv.voucherDate}<div className="text-[10px] text-slate-500">Due: {inv.dueDate || '-'}</div></td>
                      <td className="p-2.5 font-medium">{inv.partyName}<div className="text-[10px] text-slate-500">{inv.partyGstin || 'URP'}</div></td>
                      <td className="p-2.5 text-[11px]">{inv.refDocNo || '-'} / {inv.soOrPoNo || '-'}<div className="text-[10px] text-slate-500">EWB: {inv.ewayBillNo || 'Pending'}</div></td>
                      <td className="p-2.5 text-right font-semibold">INR {fmt(inv.netAmount)}</td>
                      <td className="p-2.5 text-right font-bold text-rose-600">INR {fmt(inv.balanceAmount)}</td>
                      <td className="p-2.5 text-center">
                        <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${inv.status === 'PAID' ? 'bg-emerald-100 text-emerald-700' : inv.status === 'PARTIAL' ? 'bg-amber-100 text-amber-700' : 'bg-rose-100 text-rose-700'}`}>
                          {inv.status}
                        </span>
                      </td>
                      <td className="p-2.5 text-right whitespace-nowrap space-x-1">
                        {inv.balanceAmount > 0.5 && (
                          <button onClick={() => { setSettleTarget(inv); setSettleAmt(inv.balanceAmount.toFixed(2)); }} title="Record Payment" className="p-1.5 rounded bg-emerald-50 text-emerald-700 hover:bg-emerald-100"><Wallet className="w-3.5 h-3.5 inline" /></button>
                        )}
                        <button onClick={() => printGstTaxInvoiceWeb(companyInfo, inv, p)} title="Print Tax Invoice" className="p-1.5 rounded bg-slate-100 text-slate-700 hover:bg-slate-200"><Printer className="w-3.5 h-3.5 inline" /></button>
                        <button
                          onClick={() => openWhatsAppShare(p?.whatsapp || p?.mobile, `GVPL Tax Invoice ${inv.voucherNo} (${inv.voucherDate})\nParty: ${inv.partyName}\nTotal: INR ${fmt(inv.netAmount)}\nBalance Due: INR ${fmt(inv.balanceAmount)}\nDue: ${inv.dueDate}`)}
                          title="Share WhatsApp"
                          className="p-1.5 rounded bg-green-50 text-green-700 hover:bg-green-100"
                        ><MessageCircle className="w-3.5 h-3.5 inline" /></button>
                        <button
                          onClick={() => openEmailShare(p?.email, `GST Tax Invoice ${inv.voucherNo}`, `Dear ${inv.partyName},\n\nInvoice ${inv.voucherNo} dated ${inv.voucherDate} for INR ${fmt(inv.netAmount)} (Balance Due: INR ${fmt(inv.balanceAmount)}).`)}
                          title="Send Email"
                          className="p-1.5 rounded bg-blue-50 text-blue-700 hover:bg-blue-100"
                        ><Mail className="w-3.5 h-3.5 inline" /></button>
                        {isAdmin && (
                          <button onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, inv.id, 'Accounts & Billing', inv.voucherNo)} title="Delete" className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
                        )}
                      </td>
                    </tr>
                  );
                })}
                {salesInvoices.length === 0 && (
                  <tr><td colSpan={8} className="p-8 text-center text-slate-400">No Sales Tax Invoices recorded for FY {financialYear} yet.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Tab 2: Purchase Bills (3-Way Match) */}
      {tab === 'PURCHASE_BILLS' && (
        <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
          <table className="w-full text-xs">
            <thead className="bg-slate-50 dark:bg-slate-800/60">
              <tr>
                <th className="p-2.5 text-left">Bill No</th>
                <th className="p-2.5 text-left">Supplier</th>
                <th className="p-2.5 text-left">PO / GRN Ref</th>
                <th className="p-2.5 text-left">3-Way Match Status</th>
                <th className="p-2.5 text-right">Bill Total</th>
                <th className="p-2.5 text-right">Balance</th>
                <th className="p-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
              {purchaseBills.map((bill) => {
                const po = purchaseDocs.find((x) => x.docNo.toUpperCase() === (bill.soOrPoNo || '').toUpperCase());
                const grn = storeTxns.find((x) => x.txnType === 'GRN' && x.docNo.toUpperCase() === (bill.refDocNo || '').toUpperCase());
                const variance = po ? Math.abs(Number(bill.netAmount) - Number(po.netAmount)) : -1;
                const matchText =
                  po && grn && variance <= 10
                    ? '3-WAY MATCHED (PO+GRN OK)'
                    : po && grn
                      ? `VARIANCE INR ${fmt(variance)} vs PO`
                      : po || grn
                        ? `PARTIAL (${po ? 'PO OK' : 'GRN OK'})`
                        : 'DIRECT BILL';
                const p = parties.find((x) => x.companyName.toUpperCase() === bill.partyName.toUpperCase());
                return (
                  <tr key={bill.id}>
                    <td className="p-2.5 font-bold">{bill.voucherNo}<div className="text-[10px] text-slate-500">{bill.voucherDate}</div></td>
                    <td className="p-2.5">{bill.partyName}</td>
                    <td className="p-2.5">PO: {bill.soOrPoNo || '-'} / GRN: {bill.refDocNo || '-'}</td>
                    <td className="p-2.5"><span className={`px-2 py-0.5 rounded text-[10px] font-bold ${matchText.includes('MATCHED') ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-100 text-amber-800'}`}>{matchText}</span></td>
                    <td className="p-2.5 text-right font-semibold">INR {fmt(bill.netAmount)}</td>
                    <td className="p-2.5 text-right font-bold text-rose-600">INR {fmt(bill.balanceAmount)}</td>
                    <td className="p-2.5 text-right space-x-1 whitespace-nowrap">
                      {bill.balanceAmount > 0.5 && (
                        <button onClick={() => { setSettleTarget(bill); setSettleAmt(bill.balanceAmount.toFixed(2)); }} className="p-1.5 rounded bg-emerald-50 text-emerald-700"><Wallet className="w-3.5 h-3.5 inline" /></button>
                      )}
                      <button onClick={() => printGstTaxInvoiceWeb(companyInfo, bill, p)} className="p-1.5 rounded bg-slate-100 text-slate-700"><Printer className="w-3.5 h-3.5 inline" /></button>
                      {isAdmin && (
                        <button onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, bill.id, 'Accounts & Billing', bill.voucherNo)} className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
                      )}
                    </td>
                  </tr>
                );
              })}
              {purchaseBills.length === 0 && (
                <tr><td colSpan={7} className="p-8 text-center text-slate-400">No Supplier Purchase Bills recorded yet.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {/* Tab 3: Receipts / Payments / Credit & Debit Notes */}
      {tab === 'RECEIPTS_NOTES' && (
        <div className="space-y-3">
          <div className="flex flex-wrap gap-2">
            {(['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'] as FinanceVoucherRecord['voucherType'][]).map((t) => (
              <button key={t} onClick={() => openVoucherModal(t)} className="px-3 py-1.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-300 text-xs font-semibold hover:bg-slate-50">
                + {t.replace('_', ' ')}
              </button>
            ))}
          </div>
          <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
            <table className="w-full text-xs">
              <thead className="bg-slate-50 dark:bg-slate-800/60">
                <tr>
                  <th className="p-2.5 text-left">Voucher No</th>
                  <th className="p-2.5 text-left">Type</th>
                  <th className="p-2.5 text-left">Date</th>
                  <th className="p-2.5 text-left">Party</th>
                  <th className="p-2.5 text-left">Mode / Ref</th>
                  <th className="p-2.5 text-right">Amount</th>
                  <th className="p-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {otherVouchers.map((v) => (
                  <tr key={v.id}>
                    <td className="p-2.5 font-bold">{v.voucherNo}</td>
                    <td className="p-2.5">{v.voucherType.replace('_', ' ')}</td>
                    <td className="p-2.5">{v.voucherDate}</td>
                    <td className="p-2.5">{v.partyName}</td>
                    <td className="p-2.5">{v.paymentMode || '-'} / {v.paymentRef || v.refDocNo || '-'}</td>
                    <td className="p-2.5 text-right font-bold">INR {fmt(v.netAmount)}</td>
                    <td className="p-2.5 text-right">
                      <button onClick={() => printGstTaxInvoiceWeb(companyInfo, v)} className="p-1.5 rounded bg-slate-100 text-slate-700"><Printer className="w-3.5 h-3.5 inline" /></button>
                    </td>
                  </tr>
                ))}
                {otherVouchers.length === 0 && (
                  <tr><td colSpan={7} className="p-8 text-center text-slate-400">No Receipts, Payments, Credit Notes, or Debit Notes yet.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Tab 4: Party Ageing 30/60/90d */}
      {tab === 'AGEING' && (
        <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
          <table className="w-full text-xs">
            <thead className="bg-slate-50 dark:bg-slate-800/60">
              <tr>
                <th className="p-2.5 text-left">Party</th>
                <th className="p-2.5 text-left">Type</th>
                <th className="p-2.5 text-right">0-30 Days</th>
                <th className="p-2.5 text-right">31-60 Days</th>
                <th className="p-2.5 text-right">61-90 Days</th>
                <th className="p-2.5 text-right">90+ Days</th>
                <th className="p-2.5 text-right">Net Balance</th>
                <th className="p-2.5 text-right">Reminder</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
              {ageingRows.map((r) => (
                <tr key={`${r.partyType}-${r.partyName}`}>
                  <td className="p-2.5 font-semibold">{r.partyName}<div className="text-[10px] text-slate-500">{r.partyGstin || 'URP'}</div></td>
                  <td className="p-2.5">{r.partyType}</td>
                  <td className="p-2.5 text-right">{fmt(r.bucket0To30)}</td>
                  <td className="p-2.5 text-right">{fmt(r.bucket31To60)}</td>
                  <td className="p-2.5 text-right">{fmt(r.bucket61To90)}</td>
                  <td className="p-2.5 text-right font-bold text-rose-600">{fmt(r.bucket90Plus)}</td>
                  <td className="p-2.5 text-right font-extrabold">INR {fmt(r.netBalance)}</td>
                  <td className="p-2.5 text-right space-x-1 whitespace-nowrap">
                    {r.netBalance > 0.5 && (
                      <>
                        <button
                          onClick={() => openWhatsAppShare(r.phone, `Payment Reminder — ${companyInfo?.companyName || 'GVPL'}\nDear ${r.partyName},\nOutstanding Balance: INR ${fmt(r.netBalance)} (${r.openVoucherCount} open invoices, max overdue ${r.overdueDaysMax} days). Kindly remit.`)}
                          className="px-2 py-1 rounded bg-green-50 text-green-700 font-semibold"
                        >WhatsApp</button>
                        <button
                          onClick={() => openEmailShare(r.email, `Payment Reminder: INR ${fmt(r.netBalance)}`, `Dear ${r.partyName},\n\nYour outstanding balance is INR ${fmt(r.netBalance)} across ${r.openVoucherCount} open invoices.\n0-30d: ${fmt(r.bucket0To30)} | 31-60d: ${fmt(r.bucket31To60)} | 61-90d: ${fmt(r.bucket61To90)} | 90+d: ${fmt(r.bucket90Plus)}.`)}
                          className="px-2 py-1 rounded bg-blue-50 text-blue-700 font-semibold"
                        >Email</button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
              {ageingRows.length === 0 && (
                <tr><td colSpan={8} className="p-8 text-center text-slate-400">No party ledger balances yet.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {/* Tab: Export Commercial Invoices (USD/EUR) */}
      {tab === 'EXPORT_INVOICES' && (
        <ExportInvoicesTab
          search={search}
          onSettle={(inv) => {
            setSettleTarget(inv);
            setSettleAmt(inv.balanceAmount.toFixed(2));
          }}
        />
      )}

      {/* Tab: Phase 4 e-Invoice, PDC/Bank, TDS/TCS & Order Job Costing */}
      {tab === 'E_INVOICE' && <EInvoiceTab search={search} />}
      {tab === 'PDC_BANK' && <PdcBankReconTab search={search} />}
      {tab === 'TDS_TCS' && <TdsTcsTab search={search} />}
      {tab === 'JOB_COSTING' && <OrderJobCostingTab search={search} />}

      {/* Tab: Factory Expenses & Petty Cash */}
      {tab === 'FACTORY_EXPENSES' && <FactoryExpensesTab search={search} />}

      {/* Tab: Miracle Sync Hub + Tally Prime XML, GSTR-1/3B CSV, NIC E-Way JSON */}
      {tab === 'EXPORTS' && (
        <div className="space-y-4">
          <MiracleSyncHubSection />
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 space-y-2">
            <h3 className="font-bold text-sm">Tally Prime XML Import Envelope</h3>
            <p className="text-xs text-slate-500">Exports all {financeVouchers.length} Sales, Purchase, Receipt, Payment, Credit Note & Debit Note vouchers ready for Tally Prime Import Data.</p>
            <button
              onClick={() => {
                downloadTextFile(`GVPL_Tally_Vouchers_FY${financialYear}.xml`, generateTallyPrimeXml(companyInfo, financeVouchers), 'application/xml');
                notify('Downloaded Tally Prime XML file.', 'success');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold"
            ><Download className="w-4 h-4" /> Download Tally Prime XML</button>
          </div>

          <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 space-y-2">
            <h3 className="font-bold text-sm">GSTR-1 Outward Supplies + HSN Summary (CSV)</h3>
            <p className="text-xs text-slate-500">GST B2B sales invoice register ({salesInvoices.length} invoices) with automatic HSN-wise CGST/SGST/IGST aggregation.</p>
            <button
              onClick={() => {
                downloadTextFile(`GVPL_GSTR1_FY${financialYear}.csv`, generateGstr1Csv(financeVouchers), 'text/csv');
                notify('Downloaded GSTR-1 CSV.', 'success');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg bg-emerald-600 text-white text-xs font-semibold"
            ><Download className="w-4 h-4" /> Download GSTR-1 CSV</button>
          </div>

          <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 space-y-2">
            <h3 className="font-bold text-sm">GSTR-3B Monthly Tax & ITC Summary (CSV)</h3>
            <p className="text-xs text-slate-500">Output Tax: INR {fmt(outGst)} | Eligible ITC: INR {fmt(inItc)} | Net Payable: INR {fmt(outGst - inItc)}</p>
            <button
              onClick={() => {
                downloadTextFile(`GVPL_GSTR3B_FY${financialYear}.csv`, generateGstr3bCsv(financeVouchers), 'text/csv');
                notify('Downloaded GSTR-3B CSV.', 'success');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg bg-indigo-600 text-white text-xs font-semibold"
            ><Download className="w-4 h-4" /> Download GSTR-3B CSV</button>
          </div>

          <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 space-y-2">
            <h3 className="font-bold text-sm">NIC E-Way Bill Bulk JSON (v1.0.0421)</h3>
            <p className="text-xs text-slate-500">Direct JSON upload file for ewaybillgst.gov.in with Supplier/Recipient GSTIN, Pincode, HSN, Transport & Vehicle details.</p>
            <button
              onClick={() => {
                downloadTextFile(`GVPL_EWayBill_FY${financialYear}.json`, generateNicEwayBillJson(companyInfo, financeVouchers, parties), 'application/json');
                notify('Downloaded NIC E-Way Bill JSON.', 'success');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg bg-amber-600 text-white text-xs font-semibold"
            ><Download className="w-4 h-4" /> Download E-Way Bill JSON</button>
          </div>
          </div>
        </div>
      )}

      {/* Create Voucher Modal */}
      <Modal open={modalType !== null} onClose={() => setModalType(null)} title={`Create ${(modalType || '').replace('_', ' ')}`} maxWidthClass="max-w-xl">
        <div className="space-y-3 text-xs">
          <DraftRestoredBanner
            restoredAt={draftRestoredAt}
            onDiscard={() => {
              clearLocalDraft(voucherDraftKey);
              const clean = buildCleanVoucherSnapshot();
              voucherBaselineRef.current = JSON.stringify(clean);
              applyVoucherSnapshot(clean);
              setDraftRestoredAt(null);
            }}
          />
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Party Name *</label>
              <input
                list="gvpl-parties-datalist"
                value={partyName}
                onChange={(e) => {
                  setPartyName(e.target.value);
                  const found = parties.find((p) => p.companyName.toUpperCase() === e.target.value.toUpperCase());
                  if (found) {
                    setPartyGstin(found.gstin || '');
                    const taxDefaults = resolvePartyTaxDefaults(found);
                    setTdsPct(String(taxDefaults.tdsPercent));
                    setTcsPct(String(taxDefaults.tcsPercent));
                  }
                }}
                className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <datalist id="gvpl-parties-datalist">
                {parties.map((p) => <option key={p.id} value={p.companyName} />)}
              </datalist>
            </div>
            <div>
              <label className="font-semibold">Party GSTIN</label>
              <input value={partyGstin} onChange={(e) => setPartyGstin(e.target.value.toUpperCase())} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Ref DC / GRN No</label>
              <input value={refDocNo} onChange={(e) => setRefDocNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">Ref SO / PO No</label>
              <input value={soOrPoNo} onChange={(e) => setSoOrPoNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
          </div>

          {modalType !== 'RECEIPT' && modalType !== 'PAYMENT' ? (
            <>
              <div>
                <label className="font-semibold">Item / Goods Description</label>
                <input value={itemDesc} onChange={(e) => setItemDesc(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              </div>
              <div className="grid grid-cols-4 gap-2">
                <div><label className="font-semibold">HSN</label><input value={hsnCode} onChange={(e) => setHsnCode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Qty</label><input value={qty} onChange={(e) => setQty(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Rate (INR)</label><input value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">GST %</label><input value={gstPct} onChange={(e) => setGstPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div><label className="font-semibold">TDS (-) %</label><input type="number" step="0.01" value={tdsPct} onChange={(e) => setTdsPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">TCS (+) %</label><input type="number" step="0.01" value={tcsPct} onChange={(e) => setTcsPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div><label className="font-semibold">E-Way Bill No</label><input value={ewayBillNo} onChange={(e) => setEwayBillNo(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Vehicle No</label><input value={vehicleNo} onChange={(e) => setVehicleNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Transport</label><input value={transportName} onChange={(e) => setTransportName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              </div>
            </>
          ) : (
            <div className="grid grid-cols-3 gap-2">
              <div><label className="font-semibold">Amount (INR) *</label><input value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label className="font-semibold">Payment Mode</label><input value={paymentMode} onChange={(e) => setPaymentMode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label className="font-semibold">UTR / Cheque Ref</label><input value={paymentRef} onChange={(e) => setPaymentRef(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            </div>
          )}

          <div>
            <label className="font-semibold">Remarks</label>
            <input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setModalType(null)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void handleSaveNewVoucher()} className="px-4 py-1.5 rounded-lg bg-blue-600 text-white font-semibold">Save Voucher</button>
          </div>
        </div>
      </Modal>

      {/* Settlement Modal */}
      <Modal open={settleTarget !== null} onClose={() => setSettleTarget(null)} title={`Record Payment — ${settleTarget?.voucherNo || ''}`} maxWidthClass="max-w-md">
        <div className="space-y-3 text-xs">
          <div className="text-slate-600">Party: <b>{settleTarget?.partyName}</b> | Balance: <b>INR {fmt(settleTarget?.balanceAmount || 0)}</b></div>
          <div><label className="font-semibold">Amount (INR)</label><input value={settleAmt} onChange={(e) => setSettleAmt(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div><label className="font-semibold">Mode</label><input value={settleMode} onChange={(e) => setSettleMode(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div><label className="font-semibold">UTR / Cheque Ref</label><input value={settleRef} onChange={(e) => setSettleRef(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setSettleTarget(null)} className="px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void handleSettle()} className="px-4 py-1.5 rounded-lg bg-emerald-600 text-white font-semibold">Post Settlement</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
