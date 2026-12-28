import React, { useCallback, useMemo, useRef, useState } from 'react';
import {
  Ban,
  Download,
  Lock,
  Mail,
  MessageCircle,
  Pencil,
  Plus,
  Printer,
  ReceiptText,
  RotateCcw,
  Trash2,
  Wallet,
} from 'lucide-react';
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
  openEmailShare,
  openWhatsAppShare,
} from '../lib/enterpriseEngines';
import {
  type AccountsGstCapabilities,
  SETTLEABLE_TYPES,
  VALID_GST_SLABS,
  buildInvoiceFromDispatchPlan,
  canCancelVoucher,
  canDeleteVoucher,
  canEditVoucher,
  canReopenVoucher,
  computeVoucherTotals,
  evaluateThreeWayMatch,
  hasIrn,
  isVoucherCancelled,
  isVoucherLocked,
  nextVoucherDocNo,
  normalizeIsoDate,
  round2,
  validateSettlement,
  validateVoucher,
  voucherLockReason,
} from '../lib/accountsGstValidation';
import { printGstTaxInvoiceWeb } from '../lib/thermalLabelsAndMtcPrint';
import { printTaxInvoiceWithPickedSerials } from '../lib/enterprisePrintDossiers';
import {
  inferSf7FromSerial,
  mergeInvoiceGovernanceMeta,
  mergeSf7Meta,
  parseInvoiceGovernanceMeta,
  resolveTransactionApproval,
  type InvoiceGovernanceMeta,
} from '../lib/enterpriseUpgradeEngine';
import { parseSalesLines } from '../lib/salesHelpers';
import { AdaptiveRowActions, Modal } from '../components/UiPrimitives';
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

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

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
    allValveSerials,
    companyInfo,
    financialYear,
    webAppSettings,
    currentMember,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    logAdminAudit,
    notify,
  } = useErp();

  const caps = useMemo<AccountsGstCapabilities>(
    () => ({
      canWrite: canWriteModule('Account Master'),
      canModify: canModifyModule('Account Master'),
      canDelete: canDeleteModule('Account Master'),
      isAdmin,
    }),
    [canWriteModule, canModifyModule, canDeleteModule, isAdmin]
  );

  const [tab, setTab] = useState<AccountsTab>('SALES_INVOICES');
  const [search, setSearch] = useState('');
  const [modalType, setModalType] = useState<FinanceVoucherRecord['voucherType'] | null>(null);
  const [editingVoucher, setEditingVoucher] = useState<FinanceVoucherRecord | null>(null);
  const [voucherSaving, setVoucherSaving] = useState(false);

  const [settleTarget, setSettleTarget] = useState<FinanceVoucherRecord | null>(null);
  const [settleAmt, setSettleAmt] = useState('');
  const [settleMode, setSettleMode] = useState('NEFT / RTGS');
  const [settleRef, setSettleRef] = useState('');
  const [settleErrors, setSettleErrors] = useState<string[]>([]);
  const [settleWarnings, setSettleWarnings] = useState<string[]>([]);
  const [settleSaving, setSettleSaving] = useState(false);

  const [reasonModal, setReasonModal] = useState<{
    action: 'CANCEL' | 'REOPEN' | 'DELETE';
    voucher: FinanceVoucherRecord;
  } | null>(null);
  const [reasonText, setReasonText] = useState('');
  const [reasonError, setReasonError] = useState('');

  // Voucher form state
  const [voucherDate, setVoucherDate] = useState(todayIso());
  const [dueDate, setDueDate] = useState('');
  const [partyName, setPartyName] = useState('');
  const [partyGstin, setPartyGstin] = useState('');
  const [refDocNo, setRefDocNo] = useState('');
  const [soOrPoNo, setSoOrPoNo] = useState('');
  const [itemDesc, setItemDesc] = useState('Industrial Valves Supply');
  const [hsnCode, setHsnCode] = useState('84818030');
  const [qty, setQty] = useState('10');
  const [rate, setRate] = useState('1250');
  const [freightAmt, setFreightAmt] = useState('0');
  const [packingAmt, setPackingAmt] = useState('0');
  const [gstPct, setGstPct] = useState('18');
  const [tdsPct, setTdsPct] = useState('0');
  const [tcsPct, setTcsPct] = useState('0');
  const [ewayBillNo, setEwayBillNo] = useState('');
  const [vehicleNo, setVehicleNo] = useState('');
  const [transportName, setTransportName] = useState('');
  const [paymentMode, setPaymentMode] = useState('NEFT / RTGS');
  const [paymentRef, setPaymentRef] = useState('');
  const [remark, setRemark] = useState('');
  const [invoicePrefix, setInvoicePrefix] = useState(webAppSettings.defaultInvoicePrefix || 'GVPL/INV/');
  const [pickedSerials, setPickedSerials] = useState<string[]>([]);
  const [overrideReason, setOverrideReason] = useState('');
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [formWarnings, setFormWarnings] = useState<string[]>([]);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const voucherBaselineRef = useRef<string | null>(null);

  const voucherDraftKey = modalType && !editingVoucher ? `voucher_form:${modalType}` : '';

  const buildCleanVoucherSnapshot = useCallback(() => ({
    voucherDate: todayIso(),
    dueDate: normalizeIsoDate(addDaysDmy(todayIso(), 30)),
    partyName: '',
    partyGstin: '',
    refDocNo: '',
    soOrPoNo: '',
    itemDesc: 'Industrial Valves Supply',
    hsnCode: '84818030',
    qty: '10',
    rate: '1250',
    freightAmt: '0',
    packingAmt: '0',
    gstPct: '18',
    tdsPct: '0',
    tcsPct: '0',
    ewayBillNo: '',
    vehicleNo: '',
    transportName: '',
    paymentMode: 'NEFT / RTGS',
    paymentRef: '',
    remark: '',
    invoicePrefix: webAppSettings.defaultInvoicePrefix || 'GVPL/INV/',
    pickedSerials: [] as string[],
  }), [webAppSettings.defaultInvoicePrefix]);

  const applyVoucherSnapshot = useCallback((v: ReturnType<typeof buildCleanVoucherSnapshot>) => {
    setVoucherDate(v.voucherDate || todayIso());
    setDueDate(v.dueDate || '');
    setPartyName(v.partyName);
    setPartyGstin(v.partyGstin);
    setRefDocNo(v.refDocNo);
    setSoOrPoNo(v.soOrPoNo);
    setItemDesc(v.itemDesc);
    setHsnCode(v.hsnCode);
    setQty(v.qty);
    setRate(v.rate);
    setFreightAmt(v.freightAmt || '0');
    setPackingAmt(v.packingAmt || '0');
    setGstPct(v.gstPct);
    setTdsPct(v.tdsPct || '0');
    setTcsPct(v.tcsPct || '0');
    setEwayBillNo(v.ewayBillNo);
    setVehicleNo(v.vehicleNo);
    setTransportName(v.transportName);
    setPaymentMode(v.paymentMode);
    setPaymentRef(v.paymentRef);
    setRemark(v.remark);
    setInvoicePrefix(v.invoicePrefix || webAppSettings.defaultInvoicePrefix || 'GVPL/INV/');
    setPickedSerials(Array.isArray(v.pickedSerials) ? v.pickedSerials : []);
  }, [webAppSettings.defaultInvoicePrefix]);

  const openVoucherModal = useCallback((type: FinanceVoucherRecord['voucherType']) => {
    if (!caps.canWrite && !caps.isAdmin) {
      notify('Permission denied: Account Master write access required.', 'error');
      return;
    }
    setEditingVoucher(null);
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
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
  }, [buildCleanVoucherSnapshot, applyVoucherSnapshot, caps.canWrite, caps.isAdmin, notify]);

  const openEditVoucherModal = useCallback((v: FinanceVoucherRecord) => {
    if (!canEditVoucher(v, caps)) {
      notify(`Voucher ${v.voucherNo} is locked (${voucherLockReason(v) || 'RBAC'}).`, 'error');
      return;
    }
    setEditingVoucher(v);
    setDraftRestoredAt(null);
    setOverrideReason('');
    setFormErrors([]);
    setFormWarnings([]);
    let firstItem = { itemName: 'Industrial Valves Supply', hsnCode: '84818030', qty: 1, rate: v.subTotal, gstPercent: 18 };
    try {
      const parsed = JSON.parse(v.itemsJson || '[]');
      if (Array.isArray(parsed) && parsed[0]) {
        firstItem = {
          itemName: String(parsed[0].itemName || 'Industrial Valves Supply'),
          hsnCode: String(parsed[0].hsnCode || '84818030'),
          qty: Number(parsed[0].qty || 1),
          rate: Number(parsed[0].rate ?? parsed[0].price ?? v.subTotal),
          gstPercent: Number(parsed[0].gstPercent ?? 18),
        };
      }
    } catch {
      // keep default
    }
    const taxTotal = Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0);
    const taxableBase = Number(v.subTotal || 0) + Number(v.freightAmount || 0) + Number(v.packingAmount || 0);
    const inferredTdsPct = Number(v.subTotal || 0) > 0 && Number(v.tdsAmount || 0) > 0 ? round2((v.tdsAmount / v.subTotal) * 100) : 0;
    const tcsBase = taxableBase + taxTotal;
    const inferredTcsPct = tcsBase > 0 && Number(v.tcsAmount || 0) > 0 ? round2((v.tcsAmount / tcsBase) * 100) : 0;

    setVoucherDate(normalizeIsoDate(v.voucherDate) || todayIso());
    setDueDate(normalizeIsoDate(v.dueDate || ''));
    setPartyName(v.partyName);
    setPartyGstin(v.partyGstin || '');
    setRefDocNo(v.refDocNo || '');
    setSoOrPoNo(v.soOrPoNo || '');
    setItemDesc(firstItem.itemName);
    setHsnCode(firstItem.hsnCode);
    setQty(String(firstItem.qty));
    setRate(String(v.voucherType === 'RECEIPT' || v.voucherType === 'PAYMENT' ? v.netAmount : firstItem.rate));
    setFreightAmt(String(v.freightAmount || 0));
    setPackingAmt(String(v.packingAmount || 0));
    setGstPct(String(firstItem.gstPercent));
    setTdsPct(String(inferredTdsPct));
    setTcsPct(String(inferredTcsPct));
    setEwayBillNo(v.ewayBillNo || '');
    setVehicleNo(v.vehicleNo || '');
    setTransportName(v.transportName || '');
    setPaymentMode(v.paymentMode || 'NEFT / RTGS');
    setPaymentRef(v.paymentRef || '');
    setRemark(v.remark || '');
    const invGov = parseInvoiceGovernanceMeta(v);
    setInvoicePrefix(invGov.invoicePrefix || webAppSettings.defaultInvoicePrefix || 'GVPL/INV/');
    setPickedSerials(invGov.pickedSerials);
    setModalType(v.voucherType);
  }, [caps, notify, webAppSettings.defaultInvoicePrefix]);

  const voucherDraftSnapshot = useMemo(
    () => ({
      voucherDate,
      dueDate,
      partyName,
      partyGstin,
      refDocNo,
      soOrPoNo,
      itemDesc,
      hsnCode,
      qty,
      rate,
      freightAmt,
      packingAmt,
      gstPct,
      tdsPct,
      tcsPct,
      ewayBillNo,
      vehicleNo,
      transportName,
      paymentMode,
      paymentRef,
      remark,
      invoicePrefix,
      pickedSerials,
    }),
    [
      voucherDate,
      dueDate,
      partyName,
      partyGstin,
      refDocNo,
      soOrPoNo,
      itemDesc,
      hsnCode,
      qty,
      rate,
      freightAmt,
      packingAmt,
      gstPct,
      tdsPct,
      tcsPct,
      ewayBillNo,
      vehicleNo,
      transportName,
      paymentMode,
      paymentRef,
      remark,
      invoicePrefix,
      pickedSerials,
    ]
  );

  const eligibleFgSerials = useMemo(() => {
    if (modalType !== 'SALES_INVOICE') return [];
    const targetSo = soOrPoNo.trim().toUpperCase();
    return allValveSerials.filter((s) => {
      const sf7 = inferSf7FromSerial(s);
      const alreadyPicked = pickedSerials.includes(s.serialNo);
      const isFgReady = sf7.warehouse === 'FG' && s.finalResult === 'PASS';
      if (!isFgReady && !alreadyPicked) return false;
      if (!targetSo) return true;
      const sSo = (s.soNo || sf7.salesOrderRef || '').trim().toUpperCase();
      return !sSo || sSo === targetSo || alreadyPicked;
    });
  }, [modalType, allValveSerials, pickedSerials, soOrPoNo]);

  const handleTogglePickedSerial = (serialNo: string) => {
    setPickedSerials((prev) => {
      const next = prev.includes(serialNo) ? prev.filter((x) => x !== serialNo) : [...prev, serialNo];
      if (next.length > 0) {
        setQty(String(next.length));
      }
      return next;
    });
  };

  const handlePrefillFromSo = (soNoVal: string) => {
    setSoOrPoNo(soNoVal);
    const matchedSo = salesDocs.find((d) => d.docType === 'SALES_ORDER' && d.docNo === soNoVal);
    if (!matchedSo) return;
    setPartyName(matchedSo.customerName || '');
    setPartyGstin(matchedSo.customerGstin || '');
    const lines = parseSalesLines(matchedSo.itemsJson);
    if (lines[0]) {
      setItemDesc(lines[0].itemName || 'Industrial Valves Supply');
      setHsnCode(lines[0].hsnCode || '84818030');
      setRate(String(lines[0].price || 0));
      setGstPct(String(lines[0].gstPercent || 18));
      const totalOrdered = lines.reduce((sum, ln) => sum + Number(ln.qty || 0), 0);
      if (pickedSerials.length === 0 && totalOrdered > 0) {
        setQty(String(totalOrdered));
      }
    }
  };

  useDraftAutoSave({
    open: modalType !== null && !editingVoucher,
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
          (!q ||
            v.voucherNo.toLowerCase().includes(q) ||
            v.partyName.toLowerCase().includes(q) ||
            v.refDocNo.toLowerCase().includes(q) ||
            v.partyGstin.toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const exportInvoicesAll = useMemo(
    () => financeVouchers.filter((v) => (v.voucherType === 'EXPORT_INVOICE' || v.isExport) && !isVoucherCancelled(v)),
    [financeVouchers]
  );

  const purchaseBills = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          v.voucherType === 'PURCHASE_BILL' &&
          (!q ||
            v.voucherNo.toLowerCase().includes(q) ||
            v.partyName.toLowerCase().includes(q) ||
            v.soOrPoNo.toLowerCase().includes(q) ||
            v.refDocNo.toLowerCase().includes(q))
      ),
    [financeVouchers, q]
  );

  const otherVouchers = useMemo(
    () =>
      financeVouchers.filter(
        (v) =>
          ['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'].includes(v.voucherType) &&
          (!q || v.voucherNo.toLowerCase().includes(q) || v.partyName.toLowerCase().includes(q) || v.refDocNo.toLowerCase().includes(q))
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
        .filter((v) => (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') && !isVoucherCancelled(v))
        .map((v) => v.refDocNo.trim().toUpperCase())
    );
    return dispatchRecords
      .filter(
        (d) =>
          d.recordType !== 'PACKING' &&
          String(d.status || '').trim().toUpperCase() !== 'CANCELLED' &&
          d.dispatchNo &&
          !billed.has(d.dispatchNo.trim().toUpperCase())
      )
      .slice(0, 8);
  }, [dispatchRecords, allFinanceVouchers]);

  const activeSales = salesInvoices.filter((v) => !isVoucherCancelled(v));
  const activePurchases = purchaseBills.filter((v) => !isVoucherCancelled(v));

  const totalReceivable =
    activeSales.reduce((s, v) => s + Number(v.balanceAmount || 0), 0) +
    exportInvoicesAll.reduce((s, v) => s + Number(v.balanceAmount || 0) * (Number(v.exchangeRate || 0) > 0 ? Number(v.exchangeRate) : 1), 0);
  const totalPayable = activePurchases.reduce((s, v) => s + Number(v.balanceAmount || 0), 0);
  const outGst =
    activeSales.reduce((s, v) => s + Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0), 0) +
    exportInvoicesAll.reduce(
      (s, v) =>
        s +
        (Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0)) *
          (Number(v.exchangeRate || 0) > 0 ? Number(v.exchangeRate) : 1),
      0
    );
  const inItc = activePurchases.reduce((s, v) => s + Number(v.cgstAmount || 0) + Number(v.sgstAmount || 0) + Number(v.igstAmount || 0), 0);

  const liveModalTotals = useMemo(() => {
    const isDirectPay = modalType === 'RECEIPT' || modalType === 'PAYMENT';
    const qVal = isDirectPay ? 1 : Number(qty || 0);
    const rVal = Number(rate || 0);
    const frVal = isDirectPay ? 0 : Number(freightAmt || 0);
    const pkVal = isDirectPay ? 0 : Number(packingAmt || 0);
    const gVal = isDirectPay ? 0 : Number(gstPct || 0);
    const sub = round2((Number.isFinite(qVal) && qVal > 0 ? qVal : 0) * (Number.isFinite(rVal) && rVal > 0 ? rVal : 0));
    const tdsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tdsPct || 0)));
    const tcsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tcsPct || 0)));
    const tdsAmt = round2((sub * tdsRate) / 100);
    const compState = (companyInfo?.gstin || '24').slice(0, 2);
    const isInter = !isDirectPay && partyGstin.trim().length >= 2 && partyGstin.trim().slice(0, 2) !== compState;
    return computeVoucherTotals({
      subTotal: sub,
      freightAmount: frVal,
      packingAmount: pkVal,
      gstType: isDirectPay ? 'EXEMPT' : isInter ? 'IGST' : 'CGST_SGST',
      gstPercent: gVal,
      tcsPercent: tcsRate,
      tdsAmount: tdsAmt,
      applyRoundOff: !isDirectPay,
    });
  }, [modalType, qty, rate, freightAmt, packingAmt, gstPct, tdsPct, tcsPct, partyGstin, companyInfo?.gstin]);

  const handleInvoiceFromDc = async (dc: DispatchRecord) => {
    if (!caps.canWrite && !caps.isAdmin) {
      notify('Permission denied: Account Master write access required.', 'error');
      return;
    }
    const party = parties.find((p) => p.companyName.toUpperCase() === dc.customerName.toUpperCase());
    const compState = (companyInfo?.gstin || '24').slice(0, 2);
    const custGstin = dc.customerGstin || party?.gstin || '';
    const isInter = custGstin.length >= 2 && custGstin.slice(0, 2) !== compState;
    const itemRec = items.find((i) => i.itemName.toUpperCase() === (dc.productName || '').toUpperCase());
    const hsnCodeVal = itemRec?.hsnCode || '84818030';
    const hsnRec = configMasters.find((c) => c.masterType === 'HSN' && c.code.toUpperCase() === hsnCodeVal.toUpperCase());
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
    const today = todayIso();
    const dueIso = normalizeIsoDate(addDaysDmy(today, Math.max(7, Number(party?.creditDays || 30))));
    const plan = buildInvoiceFromDispatchPlan({
      dc: { ...dc, customerGstin: custGstin },
      salesDocs,
      existingVouchers: allFinanceVouchers,
      todayIso: today,
      dueDateIso: dueIso,
      gstType: isInter ? 'IGST' : 'CGST_SGST',
      defaultGstPercent: effectiveGst,
    });
    if (!plan.isValid || !plan.voucher) {
      notify(plan.hardErrors[0] || `Cannot invoice ${dc.dispatchNo}.`, 'error');
      return;
    }
    const partyTax = resolvePartyTaxDefaults(party);
    const tdsAmt = partyTax.tdsApplicable ? round2((plan.voucher.subTotal * partyTax.tdsPercent) / 100) : 0;
    const totals = computeVoucherTotals({
      subTotal: plan.voucher.subTotal,
      freightAmount: plan.voucher.freightAmount,
      packingAmount: plan.voucher.packingAmount,
      gstType: plan.voucher.gstType,
      gstPercent: effectiveGst,
      tcsPercent: partyTax.tcsApplicable ? partyTax.tcsPercent : 0,
      tdsAmount: tdsAmt,
      applyRoundOff: true,
    });
    const finalVoucher = {
      ...plan.voucher,
      cgstAmount: totals.cgstAmount,
      sgstAmount: totals.sgstAmount,
      igstAmount: totals.igstAmount,
      tcsAmount: totals.tcsAmount,
      tdsAmount: totals.tdsAmount,
      roundOffAmount: totals.roundOffAmount,
      netAmount: totals.netAmount,
      balanceAmount: totals.netAmount,
    };
    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
      null,
      finalVoucher,
      'Accounts & Billing',
      finalVoucher.voucherNo
    );
    if (savedId) {
      if (dc.id && (isAdmin || canModifyModule('Packing & Dispatch'))) {
        const { id: _ignoreId, memberUids: _m, createdBy: _c, createdAt: _ca, updatedAt: _ua, ...dcRest } = dc as DispatchRecord & { createdAt?: unknown; updatedAt?: unknown };
        await saveRecord(
          FIRESTORE_COLLECTIONS.DISPATCHES,
          dc.id,
          { ...dcRest, invoiceNo: finalVoucher.voucherNo },
          'Packing & Dispatch',
          dc.dispatchNo
        ).catch(() => {});
      }
      notify(`Generated GST Tax Invoice ${finalVoucher.voucherNo} from ${dc.dispatchNo}.`, 'success');
    }
  };

  const handleSaveVoucher = async () => {
    if (!modalType) return;
    const isEdit = Boolean(editingVoucher);
    if (isEdit) {
      if (!canEditVoucher(editingVoucher!, caps)) {
        setFormErrors([`Permission denied or voucher locked (${voucherLockReason(editingVoucher!) || 'RBAC'}).`]);
        return;
      }
    } else if (!caps.canWrite && !caps.isAdmin) {
      setFormErrors(['Permission denied: Account Master write access required.']);
      return;
    }

    const cleanDate = normalizeIsoDate(voucherDate || todayIso());
    const cleanDue = dueDate ? normalizeIsoDate(dueDate) : '';
    const cleanPrefix = (invoicePrefix || webAppSettings.defaultInvoicePrefix || 'GVPL/INV/').trim();
    const fyShort = (financialYear || '26-27').replace(/^20/, '').replace(/-20/, '-');
    const customPrefixHead = cleanPrefix.endsWith('/') ? `${cleanPrefix}${fyShort}/` : `${cleanPrefix}/${fyShort}/`;
    const customSeq = allFinanceVouchers.reduce((mx, v) => {
      const vn = String(v.voucherNo || '').trim();
      if (!vn.toUpperCase().startsWith(customPrefixHead.toUpperCase())) return mx;
      const tail = Number(vn.slice(customPrefixHead.length));
      return Number.isFinite(tail) && tail > mx ? tail : mx;
    }, 0);
    const vNo = isEdit
      ? editingVoucher!.voucherNo
      : modalType === 'SALES_INVOICE' && cleanPrefix
        ? `${customPrefixHead}${String(customSeq + 1).padStart(3, '0')}`
        : nextVoucherDocNo(modalType, financialYear, allFinanceVouchers);
    const isDirectPay = modalType === 'RECEIPT' || modalType === 'PAYMENT';
    const qVal =
      modalType === 'SALES_INVOICE' && pickedSerials.length > 0
        ? pickedSerials.length
        : isDirectPay
          ? 1
          : Number(qty || 0);
    const rVal = Number(rate || 0);
    const gVal = isDirectPay ? 0 : Number(gstPct || 0);
    const frVal = isDirectPay ? 0 : Number(freightAmt || 0);
    const pkVal = isDirectPay ? 0 : Number(packingAmt || 0);
    const sub = round2((Number.isFinite(qVal) && qVal > 0 ? qVal : 0) * (Number.isFinite(rVal) && rVal > 0 ? rVal : 0));
    const tcsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tcsPct || 0)));
    const tdsRate = isDirectPay ? 0 : Math.max(0, Math.min(100, Number(tdsPct || 0)));
    const tdsAmt = round2((sub * tdsRate) / 100);
    const compState = (companyInfo?.gstin || '24').slice(0, 2);
    const isInter = !isDirectPay && partyGstin.trim().length >= 2 && partyGstin.trim().slice(0, 2) !== compState;

    const totals = computeVoucherTotals({
      subTotal: sub,
      freightAmount: frVal,
      packingAmount: pkVal,
      gstType: isDirectPay ? 'EXEMPT' : isInter ? 'IGST' : 'CGST_SGST',
      gstPercent: gVal,
      tcsPercent: tcsRate,
      tdsAmount: tdsAmt,
      applyRoundOff: !isDirectPay,
    });

    const paid = isDirectPay ? totals.netAmount : isEdit ? Number(editingVoucher!.paidAmount || 0) : 0;
    const bal = isDirectPay ? 0 : round2(Math.max(0, totals.netAmount - paid));
    const nextStatus =
      isEdit && isVoucherCancelled(editingVoucher!)
        ? 'CANCELLED'
        : isDirectPay || bal <= 0.01
          ? 'PAID'
          : paid > 0
            ? 'PARTIAL'
            : 'UNPAID';

    const makerGate = resolveTransactionApproval({
      strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
      operatorMode: webAppSettings.activeOperatorMode,
      actorName: currentMember?.displayName || 'GVPL User',
      nowStamp: todayIso(),
    });
    const prevInvGov = editingVoucher
      ? parseInvoiceGovernanceMeta(editingVoucher)
      : parseInvoiceGovernanceMeta({ packingCratesJson: '', soOrPoNo: soOrPoNo.trim(), status: nextStatus });
    const nextInvGov: InvoiceGovernanceMeta = {
      ...prevInvGov,
      pickedSerials: modalType === 'SALES_INVOICE' ? pickedSerials : prevInvGov.pickedSerials,
      invoicePrefix: modalType === 'SALES_INVOICE' ? cleanPrefix : prevInvGov.invoicePrefix,
      salesOrderRef: soOrPoNo.trim() || prevInvGov.salesOrderRef,
      approvalState:
        isEdit && prevInvGov.approvalState === 'APPROVED'
          ? 'APPROVED'
          : makerGate.approvalState,
      approvedBy:
        isEdit && prevInvGov.approvalState === 'APPROVED'
          ? prevInvGov.approvedBy
          : makerGate.approvedBy,
      approvedAt:
        isEdit && prevInvGov.approvalState === 'APPROVED'
          ? prevInvGov.approvedAt
          : makerGate.approvedAt,
    };

    const payload: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> = {
      voucherType: modalType,
      voucherNo: vNo,
      voucherDate: cleanDate,
      dueDate: isDirectPay ? '' : cleanDue,
      partyName: partyName.trim(),
      partyGstin: partyGstin.trim().toUpperCase(),
      partyType: ['PURCHASE_BILL', 'PAYMENT', 'DEBIT_NOTE'].includes(modalType) ? 'SUPPLIER' : 'CUSTOMER',
      gstType: isDirectPay ? 'EXEMPT' : isInter ? 'IGST' : 'CGST_SGST',
      refDocNo: refDocNo.trim(),
      soOrPoNo: soOrPoNo.trim(),
      ewayBillNo: ewayBillNo.trim(),
      vehicleNo: vehicleNo.trim().toUpperCase(),
      transportName: transportName.trim(),
      itemsJson: isDirectPay
        ? '[]'
        : JSON.stringify([{ itemName: itemDesc.trim(), hsnCode: hsnCode.trim(), uom: 'NOS', qty: qVal, rate: rVal, price: rVal, gstPercent: gVal }]),
      subTotal: totals.subTotal,
      freightAmount: totals.freightAmount,
      packingAmount: totals.packingAmount,
      cgstAmount: totals.cgstAmount,
      sgstAmount: totals.sgstAmount,
      igstAmount: totals.igstAmount,
      tcsAmount: totals.tcsAmount,
      tdsAmount: totals.tdsAmount,
      roundOffAmount: totals.roundOffAmount,
      netAmount: totals.netAmount,
      paidAmount: paid,
      balanceAmount: bal,
      paymentMode: paymentMode.trim(),
      paymentRef: paymentRef.trim(),
      packingCratesJson: mergeInvoiceGovernanceMeta(editingVoucher?.packingCratesJson || '', nextInvGov),
      status: nextStatus,
      remark: remark.trim(),
      irnNo: isEdit ? editingVoucher!.irnNo || '' : '',
      ackNo: isEdit ? editingVoucher!.ackNo || '' : '',
      ackDate: isEdit ? editingVoucher!.ackDate || '' : '',
      signedQrText: isEdit ? editingVoucher!.signedQrText || '' : '',
    };

    const check = validateVoucher({
      voucher: { ...payload, id: editingVoucher?.id },
      existingVouchers: allFinanceVouchers,
      purchaseDocs,
      storeTxns,
      isEdit,
      previousVoucher: editingVoucher,
      gstPercent: isDirectPay ? undefined : gVal,
      isAdmin: caps.isAdmin,
      overrideReason,
      strictThreeWay: true,
    });
    setFormErrors(check.hardErrors);
    setFormWarnings(check.softWarnings);
    if (!check.isValid) return;
    if (voucherSaving) return;

    setVoucherSaving(true);
    try {
      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        editingVoucher?.id ?? null,
        payload,
        'Accounts & Billing',
        vNo
      );
      if (!savedId) return;
      if (modalType === 'SALES_INVOICE' && pickedSerials.length > 0) {
        for (const sNo of pickedSerials) {
          const ser = allValveSerials.find((x) => x.serialNo === sNo);
          if (!ser || !ser.id) continue;
          const prevSf7 = inferSf7FromSerial(ser);
          const { id: _sid, memberUids: _sm, createdBy: _sc, ...serRest } = ser as typeof ser & {
            createdAt?: unknown;
            updatedAt?: unknown;
          };
          await saveRecord(
            FIRESTORE_COLLECTIONS.VALVE_SERIALS,
            ser.id,
            {
              ...serRest,
              invoiceNo: vNo,
              dcNo: refDocNo.trim() || ser.dcNo,
              remark: mergeSf7Meta(ser.remark || '', {
                ...prevSf7,
                warehouse: 'DISPATCHED',
                salesOrderRef: soOrPoNo.trim() || prevSf7.salesOrderRef,
              }),
            },
            'Dispatch Serial Sync',
            sNo
          ).catch(() => {});
        }
      }
      if (isEdit && overrideReason.trim()) {
        await logAdminAudit('Accounts & Billing', 'UPDATE', vNo, `Admin override edit: ${overrideReason.trim()}`);
      } else if (!isEdit && modalType === 'PURCHASE_BILL' && overrideReason.trim()) {
        await logAdminAudit('Accounts & Billing', 'CREATE', vNo, `Admin 3-way override: ${overrideReason.trim()}`);
      }
      if (!isEdit && voucherDraftKey) {
        clearLocalDraft(voucherDraftKey);
      }
      setDraftRestoredAt(null);
      setEditingVoucher(null);
      setModalType(null);
      notify(`${isEdit ? 'Updated' : 'Saved'} ${modalType.replace('_', ' ')} ${vNo}.`, 'success');
    } finally {
      setVoucherSaving(false);
    }
  };

  const openSettleModal = (v: FinanceVoucherRecord) => {
    setSettleTarget(v);
    setSettleAmt(Math.max(0, round2(v.netAmount - v.paidAmount)).toFixed(2));
    setSettleMode('NEFT / RTGS');
    setSettleRef('');
    setSettleErrors([]);
    setSettleWarnings([]);
  };

  const handleSettle = async () => {
    if (!settleTarget || settleSaving) return;
    if (!caps.canModify && !caps.isAdmin) {
      setSettleErrors(['Permission denied: Account Master modify access required to record settlements.']);
      return;
    }
    const rawAmt = Number(settleAmt || 0);
    const check = validateSettlement({
      voucher: settleTarget,
      amount: rawAmt,
      paymentMode: settleMode,
      paymentRef: settleRef,
    });
    setSettleErrors(check.hardErrors);
    setSettleWarnings(check.softWarnings);
    if (!check.isValid) return;

    setSettleSaving(true);
    try {
      const updatedId = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        settleTarget.id,
        {
          paidAmount: check.newPaidAmount,
          balanceAmount: check.newBalanceAmount,
          status: check.newStatus,
          paymentMode: settleMode.trim(),
          paymentRef: settleRef.trim(),
        },
        'Accounts & Billing',
        settleTarget.voucherNo
      );
      if (!updatedId) return;

      const contraType = settleTarget.voucherType === 'PURCHASE_BILL' ? 'PAYMENT' : 'RECEIPT';
      const contraNo = nextVoucherDocNo(contraType, financialYear, allFinanceVouchers);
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
          subTotal: check.normalizedAmount,
          freightAmount: 0,
          packingAmount: 0,
          cgstAmount: 0,
          sgstAmount: 0,
          igstAmount: 0,
          tcsAmount: 0,
          tdsAmount: 0,
          roundOffAmount: 0,
          netAmount: check.normalizedAmount,
          paidAmount: check.normalizedAmount,
          balanceAmount: 0,
          paymentMode: settleMode.trim(),
          paymentRef: settleRef.trim(),
          status: 'PAID',
          remark: `Settlement against ${settleTarget.voucherNo}`,
        },
        'Accounts & Billing',
        contraNo
      );
      notify(`Recorded INR ${fmt(check.normalizedAmount)} against ${settleTarget.voucherNo}.`, 'success');
      setSettleTarget(null);
    } finally {
      setSettleSaving(false);
    }
  };

  const openCancelDialog = (v: FinanceVoucherRecord) => {
    setReasonModal({ action: 'CANCEL', voucher: v });
    setReasonText('');
    setReasonError('');
  };

  const openReopenDialog = (v: FinanceVoucherRecord) => {
    setReasonModal({ action: 'REOPEN', voucher: v });
    setReasonText('');
    setReasonError('');
  };

  const openDeleteDialog = (v: FinanceVoucherRecord) => {
    if (!canDeleteVoucher(v, caps)) {
      notify(`Cannot delete ${v.voucherNo}: ${voucherLockReason(v) || 'Permission denied'}.`, 'error');
      return;
    }
    if (isVoucherLocked(v)) {
      setReasonModal({ action: 'DELETE', voucher: v });
      setReasonText('');
      setReasonError('');
      return;
    }
    void deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, v.id, 'Accounts & Billing', v.voucherNo);
  };

  const confirmReasonAction = async () => {
    if (!reasonModal) return;
    const { action, voucher } = reasonModal;
    const cleanReason = reasonText.trim();
    if (!cleanReason) {
      setReasonError(`A reason is required to ${action.toLowerCase()} ${voucher.voucherNo}.`);
      return;
    }
    if (action === 'CANCEL') {
      if (!canCancelVoucher(voucher, caps)) {
        setReasonError('Permission denied or Admin override required to cancel this voucher.');
        return;
      }
      const nextRemark = `${voucher.remark ? `${voucher.remark} | ` : ''}[CANCELLED: ${cleanReason}]`;
      const id = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        voucher.id,
        { status: 'CANCELLED', balanceAmount: 0, remark: nextRemark },
        'Accounts & Billing',
        voucher.voucherNo
      );
      if (!id) return;
      await logAdminAudit('Accounts & Billing', 'UPDATE', voucher.voucherNo, `Cancelled voucher: ${cleanReason}`);
      notify(`Cancelled ${voucher.voucherNo}.`, 'success');
    } else if (action === 'REOPEN') {
      if (!canReopenVoucher(voucher, caps)) {
        setReasonError('Admin privileges are required to reopen a cancelled voucher.');
        return;
      }
      const bal = round2(Math.max(0, voucher.netAmount - voucher.paidAmount));
      const newStatus = bal <= 0.01 ? 'PAID' : voucher.paidAmount > 0 ? 'PARTIAL' : 'UNPAID';
      const nextRemark = `${voucher.remark ? `${voucher.remark} | ` : ''}[REOPENED: ${cleanReason}]`;
      const id = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        voucher.id,
        { status: newStatus, balanceAmount: bal, remark: nextRemark },
        'Accounts & Billing',
        voucher.voucherNo
      );
      if (!id) return;
      await logAdminAudit('Accounts & Billing', 'UPDATE', voucher.voucherNo, `Reopened voucher: ${cleanReason}`);
      notify(`Reopened ${voucher.voucherNo} as ${newStatus}.`, 'success');
    } else if (action === 'DELETE') {
      if (!caps.isAdmin) {
        setReasonError('Admin privileges are required to delete a locked voucher.');
        return;
      }
      const ok = await deleteRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, voucher.id, 'Accounts & Billing', voucher.voucherNo);
      if (!ok) return;
      await logAdminAudit('Accounts & Billing', 'DELETE', voucher.voucherNo, `Admin override delete (${voucherLockReason(voucher)}): ${cleanReason}`);
      notify(`Deleted locked voucher ${voucher.voucherNo}.`, 'success');
    }
    setReasonModal(null);
  };

  const renderStatusBadges = (v: FinanceVoucherRecord) => {
    const cancelled = isVoucherCancelled(v);
    const statusCls = cancelled
      ? 'bg-slate-200 text-slate-600 dark:bg-slate-700 dark:text-slate-300'
      : v.status === 'PAID'
        ? 'bg-emerald-100 text-emerald-700'
        : v.status === 'PARTIAL'
          ? 'bg-amber-100 text-amber-700'
          : 'bg-rose-100 text-rose-700';
    return (
      <div className="space-y-1">
        <div>
          <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${statusCls}`}>{v.status}</span>
        </div>
        {hasIrn(v) && (
          <div>
            <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded bg-indigo-100 text-indigo-800 dark:bg-indigo-900/50 dark:text-indigo-200 text-[9px] font-bold">
              <Lock className="w-2.5 h-2.5" /> IRN LOCKED
            </span>
          </div>
        )}
      </div>
    );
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
        {(caps.canWrite || caps.isAdmin) && (
          <button
            onClick={() => openVoucherModal(tab === 'PURCHASE_BILLS' ? 'PURCHASE_BILL' : tab === 'RECEIPTS_NOTES' ? 'RECEIPT' : 'SALES_INVOICE')}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
          >
            <Plus className="w-4 h-4" /> New Voucher
          </button>
        )}
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="p-3 rounded-xl border border-amber-200 bg-amber-50/70 dark:bg-amber-950/30 dark:border-amber-800">
          <div className="text-[11px] font-semibold text-amber-800 dark:text-amber-300">Receivable Due (incl. Exports INR)</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(totalReceivable)}</div>
        </div>
        <div className="p-3 rounded-xl border border-rose-200 bg-rose-50/70 dark:bg-rose-950/30 dark:border-rose-800">
          <div className="text-[11px] font-semibold text-rose-800 dark:text-rose-300">Payable Due</div>
          <div className="text-lg font-bold text-slate-900 dark:text-white">INR {fmt(totalPayable)}</div>
        </div>
        <div className="p-3 rounded-xl border border-blue-200 bg-blue-50/70 dark:bg-blue-950/30 dark:border-blue-800">
          <div className="text-[11px] font-semibold text-blue-800 dark:text-blue-300">Output GST (Sales + Exports)</div>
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
          {unbilledChallans.length > 0 && (caps.canWrite || caps.isAdmin) && (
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
                  const cancelled = isVoucherCancelled(inv);
                  return (
                    <tr key={inv.id} className={`hover:bg-slate-50/70 dark:hover:bg-slate-800/30 ${cancelled ? 'opacity-65' : ''}`}>
                      <td className="p-2.5 font-bold text-blue-700 dark:text-blue-400">{inv.voucherNo}</td>
                      <td className="p-2.5">{inv.voucherDate}<div className="text-[10px] text-slate-500">Due: {inv.dueDate || '-'}</div></td>
                      <td className="p-2.5 font-medium">{inv.partyName}<div className="text-[10px] text-slate-500">{inv.partyGstin || 'URP'}</div></td>
                      <td className="p-2.5 text-[11px]">{inv.refDocNo || '-'} / {inv.soOrPoNo || '-'}<div className="text-[10px] text-slate-500">EWB: {inv.ewayBillNo || 'Pending'}</div></td>
                      <td className="p-2.5 text-right font-semibold">INR {fmt(inv.netAmount)}</td>
                      <td className="p-2.5 text-right font-bold text-rose-600">INR {fmt(inv.balanceAmount)}</td>
                      <td className="p-2.5 text-center">{renderStatusBadges(inv)}</td>
                      <td className="p-2.5 text-right whitespace-nowrap">
                        <div className="inline-flex justify-end">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'settle-inv',
                                label: 'Record Payment',
                                icon: <Wallet className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-emerald-50 text-emerald-700 hover:bg-emerald-100',
                                hidden: !(!cancelled && inv.balanceAmount > 0.5 && (caps.canModify || caps.isAdmin)),
                                onClick: () => openSettleModal(inv),
                              },
                              {
                                id: 'edit-inv',
                                label: isVoucherLocked(inv) ? 'Admin Override Edit' : 'Edit Invoice',
                                icon: <Pencil className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700',
                                hidden: !canEditVoucher(inv, caps),
                                onClick: () => openEditVoucherModal(inv),
                              },
                              {
                                id: 'cancel-inv',
                                label: 'Cancel Invoice',
                                icon: <Ban className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700',
                                hidden: !canCancelVoucher(inv, caps),
                                onClick: () => openCancelDialog(inv),
                              },
                              {
                                id: 'reopen-inv',
                                label: 'Admin Reopen',
                                icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-indigo-50 text-indigo-700',
                                hidden: !canReopenVoucher(inv, caps),
                                onClick: () => openReopenDialog(inv),
                              },
                              {
                                id: 'print-inv',
                                label: 'Print Tax Invoice',
                                icon: <Printer className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-slate-100 text-slate-700 hover:bg-slate-200',
                                onClick: () => printGstTaxInvoiceWeb(companyInfo, inv, p),
                              },
                              {
                                id: 'print-inv-serials',
                                label: 'Print Tax Invoice + Picked Serials / Gate Pass',
                                icon: <ReceiptText className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-indigo-50 text-indigo-700 hover:bg-indigo-100',
                                onClick: () => printTaxInvoiceWithPickedSerials(inv, allValveSerials, companyInfo),
                              },
                              {
                                id: 'wa-inv',
                                label: 'Share WhatsApp',
                                icon: <MessageCircle className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-green-50 text-green-700 hover:bg-green-100',
                                onClick: () =>
                                  openWhatsAppShare(
                                    p?.whatsapp || p?.mobile,
                                    `GVPL Tax Invoice ${inv.voucherNo} (${inv.voucherDate})\nParty: ${inv.partyName}\nTotal: INR ${fmt(inv.netAmount)}\nBalance Due: INR ${fmt(inv.balanceAmount)}\nDue: ${inv.dueDate}`
                                  ),
                              },
                              {
                                id: 'mail-inv',
                                label: 'Send Email',
                                icon: <Mail className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700 hover:bg-blue-100',
                                onClick: () =>
                                  openEmailShare(
                                    p?.email,
                                    `GST Tax Invoice ${inv.voucherNo}`,
                                    `Dear ${inv.partyName},\n\nInvoice ${inv.voucherNo} dated ${inv.voucherDate} for INR ${fmt(inv.netAmount)} (Balance Due: INR ${fmt(inv.balanceAmount)}).`
                                  ),
                              },
                              {
                                id: 'reverse-inv',
                                label: 'Reverse Stage',
                                shortLabel: 'Reverse',
                                title: `Reverse settlement/status of ${inv.voucherNo}`,
                                icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                                group: 'reverse',
                                tone: 'warning',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700 hover:bg-amber-100',
                                hidden: !(
                                  (caps.canModify || caps.isAdmin) &&
                                  inv.status !== 'UNPAID' &&
                                  (!isVoucherLocked(inv) || caps.isAdmin)
                                ),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, inv.id, 'Sales Invoice', inv.voucherNo),
                              },
                              {
                                id: 'delete-inv',
                                label: 'Delete',
                                icon: <Trash2 className="w-3.5 h-3.5 inline" />,
                                group: 'delete',
                                tone: 'danger',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-rose-50 text-rose-600',
                                hidden: !canDeleteVoucher(inv, caps),
                                onClick: () => openDeleteDialog(inv),
                              },
                            ]}
                          />
                        </div>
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
                <th className="p-2.5 text-left">3-Way Match</th>
                <th className="p-2.5 text-right">Bill Total</th>
                <th className="p-2.5 text-right">Balance</th>
                <th className="p-2.5 text-center">Status</th>
                <th className="p-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
              {purchaseBills.map((bill) => {
                const match = evaluateThreeWayMatch({
                  bill,
                  purchaseDocs,
                  storeTxns,
                  existingVouchers: allFinanceVouchers,
                });
                const badgeCls =
                  match.status === 'MATCHED'
                    ? 'bg-emerald-100 text-emerald-800'
                    : match.status === 'DUPLICATE_BILL' || match.status === 'MISMATCH'
                      ? 'bg-rose-100 text-rose-800'
                      : 'bg-amber-100 text-amber-800';
                const matchLabel =
                  match.status === 'MATCHED'
                    ? '3-WAY MATCHED'
                    : match.status === 'DUPLICATE_BILL'
                      ? 'DUPLICATE REF'
                      : match.status === 'MISMATCH'
                        ? `MISMATCH (₹${fmt(Math.abs(match.varianceAmount))})`
                        : match.status === 'NO_GRN'
                          ? 'NO GRN'
                          : 'NO PO';
                const p = parties.find((x) => x.companyName.toUpperCase() === bill.partyName.toUpperCase());
                const cancelled = isVoucherCancelled(bill);
                return (
                  <tr key={bill.id} className={cancelled ? 'opacity-65' : ''}>
                    <td className="p-2.5 font-bold">{bill.voucherNo}<div className="text-[10px] text-slate-500">{bill.voucherDate}</div></td>
                    <td className="p-2.5">{bill.partyName}<div className="text-[10px] text-slate-500">{bill.partyGstin || 'URP'}</div></td>
                    <td className="p-2.5">PO: {bill.soOrPoNo || '-'} / Vendor Ref: {bill.refDocNo || '-'}</td>
                    <td className="p-2.5" title={[...match.issues, ...match.warnings].join(' | ')}>
                      <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${badgeCls}`}>{matchLabel}</span>
                      {match.issues[0] && <div className="text-[10px] text-rose-600 mt-0.5 max-w-[180px] truncate">{match.issues[0]}</div>}
                    </td>
                    <td className="p-2.5 text-right font-semibold">INR {fmt(bill.netAmount)}</td>
                    <td className="p-2.5 text-right font-bold text-rose-600">INR {fmt(bill.balanceAmount)}</td>
                    <td className="p-2.5 text-center">{renderStatusBadges(bill)}</td>
                    <td className="p-2.5 text-right whitespace-nowrap">
                      <div className="inline-flex justify-end">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'settle-bill',
                              label: 'Record Payment',
                              icon: <Wallet className="w-3.5 h-3.5 inline" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-emerald-50 text-emerald-700',
                              hidden: !(!cancelled && bill.balanceAmount > 0.5 && (caps.canModify || caps.isAdmin)),
                              onClick: () => openSettleModal(bill),
                            },
                            {
                              id: 'edit-bill',
                              label: 'Edit Bill',
                              icon: <Pencil className="w-3.5 h-3.5 inline" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700',
                              hidden: !canEditVoucher(bill, caps),
                              onClick: () => openEditVoucherModal(bill),
                            },
                            {
                              id: 'cancel-bill',
                              label: 'Cancel Bill',
                              icon: <Ban className="w-3.5 h-3.5 inline" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700',
                              hidden: !canCancelVoucher(bill, caps),
                              onClick: () => openCancelDialog(bill),
                            },
                            {
                              id: 'reopen-bill',
                              label: 'Admin Reopen',
                              icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-indigo-50 text-indigo-700',
                              hidden: !canReopenVoucher(bill, caps),
                              onClick: () => openReopenDialog(bill),
                            },
                            {
                              id: 'print-bill',
                              label: 'Print',
                              icon: <Printer className="w-3.5 h-3.5 inline" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-slate-100 text-slate-700',
                              onClick: () => printGstTaxInvoiceWeb(companyInfo, bill, p),
                            },
                            {
                              id: 'reverse-bill',
                              label: 'Reverse Stage',
                              shortLabel: 'Reverse',
                              title: `Reverse settlement/status of ${bill.voucherNo}`,
                              icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                              group: 'reverse',
                              tone: 'warning',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700 hover:bg-amber-100',
                              hidden: !(
                                (caps.canModify || caps.isAdmin) &&
                                bill.status !== 'UNPAID' &&
                                (!isVoucherLocked(bill) || caps.isAdmin)
                              ),
                              onClick: () =>
                                void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, bill.id, 'Purchase Bill', bill.voucherNo),
                            },
                            {
                              id: 'delete-bill',
                              label: 'Delete',
                              icon: <Trash2 className="w-3.5 h-3.5 inline" />,
                              group: 'delete',
                              tone: 'danger',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-rose-50 text-rose-600',
                              hidden: !canDeleteVoucher(bill, caps),
                              onClick: () => openDeleteDialog(bill),
                            },
                          ]}
                        />
                      </div>
                    </td>
                  </tr>
                );
              })}
              {purchaseBills.length === 0 && (
                <tr><td colSpan={8} className="p-8 text-center text-slate-400">No Supplier Purchase Bills recorded yet.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {/* Tab 3: Receipts / Payments / Credit & Debit Notes */}
      {tab === 'RECEIPTS_NOTES' && (
        <div className="space-y-3">
          {(caps.canWrite || caps.isAdmin) && (
            <div className="flex flex-wrap gap-2">
              {(['RECEIPT', 'PAYMENT', 'CREDIT_NOTE', 'DEBIT_NOTE'] as FinanceVoucherRecord['voucherType'][]).map((t) => (
                <button key={t} onClick={() => openVoucherModal(t)} className="px-3 py-1.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-300 dark:border-slate-700 text-xs font-semibold hover:bg-slate-50">
                  + {t.replace('_', ' ')}
                </button>
              ))}
            </div>
          )}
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
                  <th className="p-2.5 text-center">Status</th>
                  <th className="p-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {otherVouchers.map((v) => {
                  const cancelled = isVoucherCancelled(v);
                  const settleable = SETTLEABLE_TYPES.has(String(v.voucherType).toUpperCase()) && !cancelled && v.balanceAmount > 0.5;
                  return (
                    <tr key={v.id} className={cancelled ? 'opacity-65' : ''}>
                      <td className="p-2.5 font-bold">{v.voucherNo}</td>
                      <td className="p-2.5">{v.voucherType.replace('_', ' ')}</td>
                      <td className="p-2.5">{v.voucherDate}</td>
                      <td className="p-2.5">{v.partyName}</td>
                      <td className="p-2.5">{v.paymentMode || '-'} / {v.paymentRef || v.refDocNo || '-'}</td>
                      <td className="p-2.5 text-right font-bold">INR {fmt(v.netAmount)}</td>
                      <td className="p-2.5 text-center">{renderStatusBadges(v)}</td>
                      <td className="p-2.5 text-right whitespace-nowrap">
                        <div className="inline-flex justify-end">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'settle-v',
                                label: 'Settle Note',
                                icon: <Wallet className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-emerald-50 text-emerald-700',
                                hidden: !(settleable && (caps.canModify || caps.isAdmin)),
                                onClick: () => openSettleModal(v),
                              },
                              {
                                id: 'edit-v',
                                label: 'Edit Voucher',
                                icon: <Pencil className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-blue-50 text-blue-700',
                                hidden: !canEditVoucher(v, caps),
                                onClick: () => openEditVoucherModal(v),
                              },
                              {
                                id: 'cancel-v',
                                label: 'Cancel Voucher',
                                icon: <Ban className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700',
                                hidden: !canCancelVoucher(v, caps),
                                onClick: () => openCancelDialog(v),
                              },
                              {
                                id: 'reopen-v',
                                label: 'Admin Reopen',
                                icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-indigo-50 text-indigo-700',
                                hidden: !canReopenVoucher(v, caps),
                                onClick: () => openReopenDialog(v),
                              },
                              {
                                id: 'print-v',
                                label: 'Print',
                                icon: <Printer className="w-3.5 h-3.5 inline" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-slate-100 text-slate-700',
                                onClick: () => printGstTaxInvoiceWeb(companyInfo, v),
                              },
                              {
                                id: 'reverse-v',
                                label: 'Reverse Stage',
                                shortLabel: 'Reverse',
                                title: `Reverse settlement/status of ${v.voucherNo}`,
                                icon: <RotateCcw className="w-3.5 h-3.5 inline" />,
                                group: 'reverse',
                                tone: 'warning',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-amber-50 text-amber-700 hover:bg-amber-100',
                                hidden: !(
                                  (caps.canModify || caps.isAdmin) &&
                                  v.status !== 'UNPAID' &&
                                  (!isVoucherLocked(v) || caps.isAdmin)
                                ),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, v.id, 'Accounts Voucher', v.voucherNo),
                              },
                              {
                                id: 'delete-v',
                                label: 'Delete',
                                icon: <Trash2 className="w-3.5 h-3.5 inline" />,
                                group: 'delete',
                                tone: 'danger',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-rose-50 text-rose-600',
                                hidden: !canDeleteVoucher(v, caps),
                                onClick: () => openDeleteDialog(v),
                              },
                            ]}
                          />
                        </div>
                      </td>
                    </tr>
                  );
                })}
                {otherVouchers.length === 0 && (
                  <tr><td colSpan={8} className="p-8 text-center text-slate-400">No Receipts, Payments, Credit Notes, or Debit Notes yet.</td></tr>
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
          caps={caps}
          onSettle={openSettleModal}
          onCancel={openCancelDialog}
          onReopen={openReopenDialog}
          onDelete={openDeleteDialog}
        />
      )}

      {/* Tab: Phase 4 e-Invoice, PDC/Bank, TDS/TCS & Order Job Costing */}
      {tab === 'E_INVOICE' && <EInvoiceTab search={search} caps={caps} />}
      {tab === 'PDC_BANK' && <PdcBankReconTab search={search} caps={caps} />}
      {tab === 'TDS_TCS' && <TdsTcsTab search={search} caps={caps} />}
      {tab === 'JOB_COSTING' && <OrderJobCostingTab search={search} />}

      {/* Tab: Factory Expenses & Petty Cash */}
      {tab === 'FACTORY_EXPENSES' && <FactoryExpensesTab search={search} caps={caps} />}

      {/* Tab: Miracle Sync Hub + Tally Prime XML, GSTR-1/3B CSV, NIC E-Way JSON */}
      {tab === 'EXPORTS' && (
        <div className="space-y-4">
          <MiracleSyncHubSection caps={caps} />
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 space-y-2">
              <h3 className="font-bold text-sm">Tally Prime XML Import Envelope</h3>
              <p className="text-xs text-slate-500">Exports all {financeVouchers.length} Sales, Export, Purchase, Receipt, Payment, Credit Note & Debit Note vouchers balanced for Tally Prime Import Data.</p>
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
              <p className="text-xs text-slate-500">B2B, B2CS/B2CL, Export (EXPWP/EXPWOP), and Credit/Debit Note (CDNR/CDNUR) register with HSN summary.</p>
              <button
                onClick={() => {
                  downloadTextFile(`GVPL_GSTR1_FY${financialYear}.csv`, generateGstr1Csv(financeVouchers, companyInfo?.gstin || '24'), 'text/csv');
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

      {/* Create / Edit Voucher Modal */}
      <Modal
        open={modalType !== null}
        onClose={() => { setModalType(null); setEditingVoucher(null); }}
        title={`${editingVoucher ? `Edit ${editingVoucher.voucherNo}` : `Create ${(modalType || '').replace('_', ' ')}`}`}
        maxWidthClass="max-w-xl"
      >
        <div className="space-y-3 text-xs">
          {!editingVoucher && (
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
          )}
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
          {((editingVoucher && isVoucherLocked(editingVoucher)) || (caps.isAdmin && modalType === 'PURCHASE_BILL')) && (
            <div className="p-2.5 rounded-lg border border-indigo-300 bg-indigo-50 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-700 dark:text-indigo-200 space-y-1">
              <div className="font-bold">
                {editingVoucher && isVoucherLocked(editingVoucher)
                  ? `Locked Document (${voucherLockReason(editingVoucher)}) — Admin Override Reason Required`
                  : 'Admin Override Reason (Optional — required if bypassing 3-Way PO/GRN check)'}
              </div>
              <input
                value={overrideReason}
                onChange={(e) => setOverrideReason(e.target.value)}
                placeholder="Enter reason for override..."
                className="w-full px-2.5 py-1.5 rounded border border-indigo-300 bg-white dark:bg-slate-900"
              />
            </div>
          )}

          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Voucher Date *</label>
              <input type="date" value={voucherDate} onChange={(e) => setVoucherDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            {modalType !== 'RECEIPT' && modalType !== 'PAYMENT' && (
              <div>
                <label className="font-semibold">Due Date</label>
                <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              </div>
            )}
          </div>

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
              <input value={partyGstin} onChange={(e) => setPartyGstin(e.target.value.toUpperCase().slice(0, 15))} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono" />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">
                {modalType === 'PURCHASE_BILL'
                  ? 'Vendor Bill / Ref No'
                  : modalType === 'CREDIT_NOTE' || modalType === 'DEBIT_NOTE'
                    ? 'Original Invoice / Bill Ref *'
                    : 'Ref DC / Invoice No'}
              </label>
              <input value={refDocNo} onChange={(e) => setRefDocNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <div>
              <label className="font-semibold">{modalType === 'PURCHASE_BILL' ? 'PO No (3-Way Match) *' : 'Ref SO / PO No'}</label>
              {modalType === 'SALES_INVOICE' ? (
                <select
                  value={soOrPoNo}
                  onChange={(e) => handlePrefillFromSo(e.target.value)}
                  className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                >
                  <option value="">-- Select SO / Manual --</option>
                  {salesDocs
                    .filter((d) => d.docType === 'SALES_ORDER' && d.status !== 'CANCELLED')
                    .map((so) => (
                      <option key={so.id} value={so.docNo}>
                        {so.docNo} — {so.customerName}
                      </option>
                    ))}
                </select>
              ) : (
                <input value={soOrPoNo} onChange={(e) => setSoOrPoNo(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              )}
            </div>
          </div>

          {modalType === 'SALES_INVOICE' && (
            <div className="p-2.5 rounded-lg border border-blue-200 dark:border-blue-900 bg-blue-50/50 dark:bg-blue-950/20 space-y-2">
              {!editingVoucher && (
                <div className="grid grid-cols-2 gap-2">
                  <div>
                    <label className="font-semibold">Invoice Series Prefix</label>
                    <select
                      value={['GVPL/INV/', 'GVPL/EXP/', 'GVPL/OS/'].includes(invoicePrefix) ? invoicePrefix : 'CUSTOM'}
                      onChange={(e) => {
                        if (e.target.value !== 'CUSTOM') setInvoicePrefix(e.target.value);
                      }}
                      className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                    >
                      <option value="GVPL/INV/">GVPL/INV/ (Domestic)</option>
                      <option value="GVPL/EXP/">GVPL/EXP/ (Export)</option>
                      <option value="GVPL/OS/">GVPL/OS/ (Other)</option>
                      <option value="CUSTOM">Custom Prefix</option>
                    </select>
                  </div>
                  <div>
                    <label className="font-semibold">Prefix Text</label>
                    <input
                      value={invoicePrefix}
                      onChange={(e) => setInvoicePrefix(e.target.value.toUpperCase())}
                      className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono"
                    />
                  </div>
                </div>
              )}
              <div>
                <div className="flex items-center justify-between mb-1">
                  <span className="font-bold text-slate-700 dark:text-slate-200">
                    Pick Partial FG Serials ({pickedSerials.length} Selected / {eligibleFgSerials.length} Ready in FG)
                  </span>
                  {pickedSerials.length > 0 && (
                    <button
                      type="button"
                      onClick={() => setPickedSerials([])}
                      className="text-[11px] font-semibold text-rose-600 hover:underline"
                    >
                      Clear Selection
                    </button>
                  )}
                </div>
                {eligibleFgSerials.length === 0 ? (
                  <div className="text-[11px] text-slate-500">
                    No FG-passed valve serials waiting for dispatch (manual partial qty allowed).
                  </div>
                ) : (
                  <div className="max-h-28 overflow-y-auto grid grid-cols-2 sm:grid-cols-3 gap-1.5 p-1">
                    {eligibleFgSerials.map((s) => {
                      const checked = pickedSerials.includes(s.serialNo);
                      return (
                        <label
                          key={s.id || s.serialNo}
                          className={`flex items-center gap-1.5 px-2 py-1 rounded border text-[11px] cursor-pointer ${
                            checked
                              ? 'bg-blue-600 text-white border-blue-600 font-semibold'
                              : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-700'
                          }`}
                        >
                          <input
                            type="checkbox"
                            checked={checked}
                            onChange={() => handleTogglePickedSerial(s.serialNo)}
                          />
                          <span className="font-mono truncate">{s.serialNo}</span>
                        </label>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          )}

          {modalType !== 'RECEIPT' && modalType !== 'PAYMENT' ? (
            <>
              <div>
                <label className="font-semibold">Item / Goods Description</label>
                <input value={itemDesc} onChange={(e) => setItemDesc(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              </div>
              <div className="grid grid-cols-4 gap-2">
                <div><label className="font-semibold">HSN</label><input value={hsnCode} onChange={(e) => setHsnCode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Qty *</label><input type="number" step="0.01" value={qty} onChange={(e) => setQty(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Rate (INR) *</label><input type="number" step="0.01" value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div>
                  <label className="font-semibold">GST % *</label>
                  <select value={gstPct} onChange={(e) => setGstPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                    {VALID_GST_SLABS.map((s) => <option key={s} value={String(s)}>{s}%</option>)}
                  </select>
                </div>
              </div>
              <div className="grid grid-cols-4 gap-2">
                <div><label className="font-semibold">Freight (INR)</label><input type="number" step="0.01" value={freightAmt} onChange={(e) => setFreightAmt(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Packing (INR)</label><input type="number" step="0.01" value={packingAmt} onChange={(e) => setPackingAmt(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">TDS (-) %</label><input type="number" step="0.01" value={tdsPct} onChange={(e) => setTdsPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">TCS (+) % (GST-incl.)</label><input type="number" step="0.01" value={tcsPct} onChange={(e) => setTcsPct(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              </div>
              <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 grid grid-cols-4 gap-2 text-[11px]">
                <div>Taxable: <b>₹{fmt(liveModalTotals.taxableTotal)}</b></div>
                <div>Tax: <b>₹{fmt(liveModalTotals.totalTax)}</b></div>
                <div>TCS / TDS: <b>+₹{fmt(liveModalTotals.tcsAmount)} / -₹{fmt(liveModalTotals.tdsAmount)}</b></div>
                <div className="text-right">Net: <b className="text-blue-700 dark:text-blue-400">₹{fmt(liveModalTotals.netAmount)}</b></div>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div><label className="font-semibold">E-Way Bill No</label><input value={ewayBillNo} onChange={(e) => setEwayBillNo(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Vehicle No</label><input value={vehicleNo} onChange={(e) => setVehicleNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
                <div><label className="font-semibold">Transport</label><input value={transportName} onChange={(e) => setTransportName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              </div>
            </>
          ) : (
            <div className="grid grid-cols-3 gap-2">
              <div><label className="font-semibold">Amount (INR) *</label><input type="number" step="0.01" value={rate} onChange={(e) => setRate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label className="font-semibold">Payment Mode</label><input value={paymentMode} onChange={(e) => setPaymentMode(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
              <div><label className="font-semibold">UTR / Cheque Ref</label><input value={paymentRef} onChange={(e) => setPaymentRef(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            </div>
          )}

          <div>
            <label className="font-semibold">Remarks</label>
            <input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => { setModalType(null); setEditingVoucher(null); }} disabled={voucherSaving} className="px-3 py-1.5 rounded-lg border border-slate-300 disabled:opacity-50">Cancel</button>
            <button onClick={() => void handleSaveVoucher()} disabled={voucherSaving} className="px-4 py-1.5 rounded-lg bg-blue-600 text-white font-semibold disabled:opacity-60">
              {voucherSaving ? 'Saving...' : editingVoucher ? 'Update Voucher' : 'Save Voucher'}
            </button>
          </div>
        </div>
      </Modal>

      {/* Settlement Modal */}
      <Modal open={settleTarget !== null} onClose={() => setSettleTarget(null)} title={`Record Payment — ${settleTarget?.voucherNo || ''}`} maxWidthClass="max-w-md">
        <div className="space-y-3 text-xs">
          {settleErrors.length > 0 && (
            <div className="p-2.5 rounded-lg border border-rose-300 bg-rose-50 text-rose-800 dark:bg-rose-950/40 dark:border-rose-800 dark:text-rose-200 space-y-0.5">
              {settleErrors.map((err, i) => <div key={i}>• {err}</div>)}
            </div>
          )}
          {settleWarnings.length > 0 && (
            <div className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-800 dark:bg-amber-950/40 dark:border-amber-800 dark:text-amber-200 space-y-0.5">
              {settleWarnings.map((w, i) => <div key={i}>! {w}</div>)}
            </div>
          )}
          <div className="text-slate-600 dark:text-slate-300">
            Party: <b>{settleTarget?.partyName}</b> | Pending Balance: <b>{settleTarget?.isExport ? `${settleTarget.currency || 'USD'} ` : 'INR '}{fmt(Math.max(0, (settleTarget?.netAmount || 0) - (settleTarget?.paidAmount || 0)))}</b>
          </div>
          <div><label className="font-semibold">Amount *</label><input type="number" step="0.01" value={settleAmt} onChange={(e) => setSettleAmt(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div><label className="font-semibold">Mode *</label><input value={settleMode} onChange={(e) => setSettleMode(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div><label className="font-semibold">UTR / Cheque Ref</label><input value={settleRef} onChange={(e) => setSettleRef(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setSettleTarget(null)} disabled={settleSaving} className="px-3 py-1.5 rounded-lg border border-slate-300 disabled:opacity-50">Cancel</button>
            <button onClick={() => void handleSettle()} disabled={settleSaving} className="px-4 py-1.5 rounded-lg bg-emerald-600 text-white font-semibold disabled:opacity-60">
              {settleSaving ? 'Posting...' : 'Post Settlement'}
            </button>
          </div>
        </div>
      </Modal>

      {/* Cancel / Reopen / Locked Delete Reason Modal */}
      <Modal
        open={reasonModal !== null}
        onClose={() => setReasonModal(null)}
        title={
          reasonModal?.action === 'CANCEL'
            ? `Cancel Voucher — ${reasonModal.voucher.voucherNo}`
            : reasonModal?.action === 'REOPEN'
              ? `Admin Reopen — ${reasonModal.voucher.voucherNo}`
              : `Delete Locked Voucher — ${reasonModal?.voucher.voucherNo || ''}`
        }
        maxWidthClass="max-w-md"
      >
        <div className="space-y-3 text-xs">
          {reasonError && (
            <div className="p-2 rounded border border-rose-300 bg-rose-50 text-rose-800">{reasonError}</div>
          )}
          <div className="text-slate-600 dark:text-slate-300">
            {reasonModal?.action === 'CANCEL'
              ? `Provide a mandatory audit reason to cancel ${reasonModal.voucher.voucherNo}.`
              : reasonModal?.action === 'REOPEN'
                ? `Provide an Admin override reason to reopen cancelled voucher ${reasonModal.voucher.voucherNo}.`
                : `Voucher ${reasonModal?.voucher.voucherNo} is locked (${reasonModal ? voucherLockReason(reasonModal.voucher) : ''}). Provide an Admin override reason to permanently delete it.`}
          </div>
          <textarea
            rows={3}
            value={reasonText}
            onChange={(e) => setReasonText(e.target.value)}
            placeholder="Enter mandatory reason..."
            className="w-full px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
          />
          <div className="flex justify-end gap-2 pt-2">
            <button onClick={() => setReasonModal(null)} className="px-3 py-1.5 rounded-lg border border-slate-300">Back</button>
            <button
              onClick={() => void confirmReasonAction()}
              className={`px-4 py-1.5 rounded-lg text-white font-semibold ${reasonModal?.action === 'DELETE' ? 'bg-rose-600' : reasonModal?.action === 'CANCEL' ? 'bg-amber-600' : 'bg-indigo-600'}`}
            >
              Confirm {reasonModal?.action === 'DELETE' ? 'Delete' : reasonModal?.action === 'CANCEL' ? 'Cancel' : 'Reopen'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
