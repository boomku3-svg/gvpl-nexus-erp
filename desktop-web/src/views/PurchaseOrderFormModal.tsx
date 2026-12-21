import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Check, ChevronDown, Edit2, FileText, Plus, Trash2, UserPlus } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import {
  calculateLineAmounts,
  calculatePurchaseTotals,
  formatDateDmy,
  getDefaultPurchaseTerms,
  isInterstateTransaction,
  nextPurchaseDocNo,
  parsePurchaseLineItems,
  PURCHASE_ITEM_TYPES,
  PURCHASE_UOM_OPTIONS,
  serializePurchaseLineItems,
  summarizeLineItemName,
  toIsoInputDate,
  type PurchaseLineItem,
} from '../data/purchaseCatalog';
import { FIRESTORE_COLLECTIONS, type PurchaseDocRecord } from '../types/erp';
import { PO_APPROVAL_THRESHOLD_INR } from '../lib/enterpriseEngines';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import { resolvePartyTaxDefaults } from '../lib/erpValidation';
import { validateAndNormalizeParty } from '../lib/accountValidation';
import {
  isEndDateBeforeStartDate,
  isValidPurchaseDate,
  nextSequentialPartyCode,
  summarizePurchaseTaxSlabs,
  validateAndNormalizePurchaseDoc,
} from '../lib/purchaseValidation';

function toQuickAddItemType(label: string): 'RAW_MATERIAL' | 'SEMI_FINISH' | 'FINISH_GOODS' | 'CONSUMABLE' | 'PACKING_MATERIAL' {
  const up = label.toUpperCase();
  if (up.includes('FINISH') && !up.includes('SEMI')) return 'FINISH_GOODS';
  if (up.includes('SEMI')) return 'SEMI_FINISH';
  if (up.includes('CONSUM')) return 'CONSUMABLE';
  if (up.includes('PACK')) return 'PACKING_MATERIAL';
  return 'RAW_MATERIAL';
}

export interface PoPrefillDraft {
  partyName?: string;
  gstin?: string;
  indentRefNo?: string;
  refNo?: string;
  termsText?: string;
  remark?: string;
  lines: PurchaseLineItem[];
  sourceDocIds?: string[];
  sourceDocType?: 'INDENT' | 'RFQ';
}

interface Props {
  open: boolean;
  editing: PurchaseDocRecord | null;
  prefill?: PoPrefillDraft | null;
  onClose: () => void;
  onSaved?: (savedDocNo: string) => void;
}

export const PurchaseOrderFormModal: React.FC<Props> = ({ open, editing, prefill, onClose, onSaved }) => {
  const {
    purchaseDocs,
    allPurchaseDocs,
    parties,
    items,
    configMasters,
    companyInfo,
    financialYear,
    isAdmin,
    currentMember,
    user,
    saveRecord,
    notify,
  } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [softWarnings, setSoftWarnings] = useState<string[]>([]);
  const [warningConfirmed, setWarningConfirmed] = useState(false);

  const [docNo, setDocNo] = useState('');
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [deliveryDate, setDeliveryDate] = useState('');
  const [partyName, setPartyName] = useState('');
  const [gstin, setGstin] = useState('');
  const [refNo, setRefNo] = useState('');
  const [refDate, setRefDate] = useState('');
  const [indentRefNo, setIndentRefNo] = useState('');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [deliveryPincode, setDeliveryPincode] = useState('');
  const [tcsPercent, setTcsPercent] = useState('0');
  const [tdsPercent, setTdsPercent] = useState('0');
  const [remark, setRemark] = useState('');
  const [termsText, setTermsText] = useState('');
  const [lines, setLines] = useState<PurchaseLineItem[]>([]);

  // Sub-modals
  const [addNewPartyMenu, setAddNewPartyMenu] = useState(false);
  const [quickPartyType, setQuickPartyType] = useState<'SUPPLIER' | 'CUSTOMER' | null>(null);
  const [qpName, setQpName] = useState('');
  const [qpGstin, setQpGstin] = useState('');
  const [qpMobile, setQpMobile] = useState('');
  const [qpCity, setQpCity] = useState('Rajkot');
  const [qpState, setQpState] = useState('Gujarat');
  const [qpAddress, setQpAddress] = useState('');
  const [qpSaving, setQpSaving] = useState(false);
  const [qpError, setQpError] = useState<string | null>(null);

  const [itemModalOpen, setItemModalOpen] = useState(false);
  const [editLineIdx, setEditLineIdx] = useState<number | null>(null);
  const [lnType, setLnType] = useState('Raw Material');
  const [lnName, setLnName] = useState('');
  const [lnHsn, setLnHsn] = useState('');
  const [lnGrade, setLnGrade] = useState('');
  const [lnUom, setLnUom] = useState('NOS');
  const [lnQty, setLnQty] = useState('1');
  const [lnRate, setLnRate] = useState('0');
  const [lnDisc, setLnDisc] = useState('0');
  const [lnGst, setLnGst] = useState('18');
  const [lnDelivery, setLnDelivery] = useState('');
  const [lnRemark, setLnRemark] = useState('');
  const [lnError, setLnError] = useState<string | null>(null);

  const [termsModalOpen, setTermsModalOpen] = useState(false);
  const [termsDraft, setTermsDraft] = useState('');
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const poSessionKey = `purchase_order:${editing?.id || prefill?.indentRefNo || 'new'}`;

  const buildCleanPoValues = useCallback(() => {
    const defaultDelAddr =
      companyInfo?.deliveryAddress ||
      companyInfo?.address ||
      'Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.-360024';
    const defaultPin = companyInfo?.deliveryPincode || companyInfo?.pincode || '360024';

    if (editing) {
      return {
        docNo: editing.docNo,
        docDate: toIsoInputDate(editing.docDate) || todayIsoDate(),
        deliveryDate: toIsoInputDate(editing.deliveryDate) || '',
        partyName: editing.partyName || '',
        gstin: editing.gstin || '',
        refNo: editing.refNo || '',
        refDate: toIsoInputDate(editing.refDate) || '',
        indentRefNo: editing.indentRefNo || '',
        deliveryAddress: editing.deliveryAddress || defaultDelAddr,
        deliveryPincode: editing.deliveryPincode || defaultPin,
        tcsPercent: String(editing.tcsPercent ?? 0),
        tdsPercent: String(editing.tdsPercent ?? 0),
        remark: editing.remark || '',
        termsText: editing.termsText || '',
        lines: parsePurchaseLineItems(editing),
      };
    }
    if (prefill) {
      const matched = parties.find((p) => p.companyName.toLowerCase() === (prefill.partyName || '').toLowerCase());
      const taxDefaults = resolvePartyTaxDefaults(matched);
      return {
        docNo: nextPurchaseDocNo(allPurchaseDocs, 'PO', financialYear),
        docDate: todayIsoDate(),
        deliveryDate: toIsoInputDate(prefill.lines[0]?.deliveryDate) || '',
        partyName: prefill.partyName || '',
        gstin: prefill.gstin || matched?.gstin || '',
        refNo: prefill.refNo || '',
        refDate: todayIsoDate(),
        indentRefNo: prefill.indentRefNo || '',
        deliveryAddress: defaultDelAddr,
        deliveryPincode: defaultPin,
        tcsPercent: String(taxDefaults.tcsPercent),
        tdsPercent: String(taxDefaults.tdsPercent),
        remark: prefill.remark || '',
        termsText: prefill.termsText || getDefaultPurchaseTerms(configMasters),
        lines: prefill.lines,
      };
    }
    return {
      docNo: nextPurchaseDocNo(allPurchaseDocs, 'PO', financialYear),
      docDate: todayIsoDate(),
      deliveryDate: '',
      partyName: '',
      gstin: '',
      refNo: '',
      refDate: '',
      indentRefNo: '',
      deliveryAddress: defaultDelAddr,
      deliveryPincode: defaultPin,
      tcsPercent: '0',
      tdsPercent: '0',
      remark: '',
      termsText: getDefaultPurchaseTerms(configMasters),
      lines: [] as PurchaseLineItem[],
    };
  }, [editing, prefill, companyInfo, parties, allPurchaseDocs, financialYear, configMasters]);

  const applyPoValues = useCallback((v: ReturnType<typeof buildCleanPoValues>) => {
    setDocNo(v.docNo);
    setDocDate(v.docDate);
    setDeliveryDate(v.deliveryDate || '');
    setPartyName(v.partyName);
    setGstin(v.gstin);
    setRefNo(v.refNo);
    setRefDate(v.refDate);
    setIndentRefNo(v.indentRefNo);
    setDeliveryAddress(v.deliveryAddress);
    setDeliveryPincode(v.deliveryPincode);
    setTcsPercent(v.tcsPercent);
    setTdsPercent(v.tdsPercent);
    setRemark(v.remark);
    setTermsText(v.termsText);
    setLines(v.lines);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === poSessionKey) return;
    initSessionRef.current = poSessionKey;
    setFormError(null);
    setSoftWarnings([]);
    setWarningConfirmed(false);
    setAddNewPartyMenu(false);
    const clean = buildCleanPoValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(poSessionKey);
    if (saved) {
      applyPoValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyPoValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, poSessionKey, buildCleanPoValues, applyPoValues]);

  const poDraftSnapshot = useMemo(
    () => ({
      docNo,
      docDate,
      deliveryDate,
      partyName,
      gstin,
      refNo,
      refDate,
      indentRefNo,
      deliveryAddress,
      deliveryPincode,
      tcsPercent,
      tdsPercent,
      remark,
      termsText,
      lines,
    }),
    [
      docNo,
      docDate,
      deliveryDate,
      partyName,
      gstin,
      refNo,
      refDate,
      indentRefNo,
      deliveryAddress,
      deliveryPincode,
      tcsPercent,
      tdsPercent,
      remark,
      termsText,
      lines,
    ]
  );

  useDraftAutoSave({
    open,
    draftKey: poSessionKey,
    sessionKey: poSessionKey,
    snapshot: poDraftSnapshot,
    baselineRef,
  });

  const partyOptions = useMemo(
    () =>
      [...parties]
        .filter((p) => p.active !== false)
        .sort((a, b) => a.companyName.localeCompare(b.companyName)),
    [parties]
  );

  const selectedParty = useMemo(
    () => parties.find((p) => p.companyName.toLowerCase() === partyName.trim().toLowerCase()) || null,
    [parties, partyName]
  );

  const isInterstate = useMemo(
    () => isInterstateTransaction(companyInfo?.gstin || '24AAKCG2599R1ZP', gstin || selectedParty?.gstin, selectedParty?.state),
    [companyInfo?.gstin, gstin, selectedParty]
  );

  const totals = useMemo(
    () => calculatePurchaseTotals(lines, isInterstate, Number(tcsPercent) || 0, Number(tdsPercent) || 0),
    [lines, isInterstate, tcsPercent, tdsPercent]
  );

  const slabSummary = useMemo(() => summarizePurchaseTaxSlabs(lines, isInterstate), [lines, isInterstate]);

  const openItemDrawer = (idx: number | null) => {
    setEditLineIdx(idx);
    setLnError(null);
    if (idx !== null && lines[idx]) {
      const l = lines[idx];
      setLnType(l.itemType || 'Raw Material');
      setLnName(l.itemName);
      setLnHsn(l.hsnCode);
      setLnGrade(l.materialGrade);
      setLnUom(l.uom || 'NOS');
      setLnQty(String(l.qty));
      setLnRate(String(l.rate));
      setLnDisc(String(l.discountPercent));
      setLnGst(String(l.gstPercent));
      setLnDelivery(toIsoInputDate(l.deliveryDate) || '');
      setLnRemark(l.remark);
    } else {
      setLnType('Raw Material');
      setLnName('');
      setLnHsn('');
      setLnGrade('');
      setLnUom('NOS');
      setLnQty('1');
      setLnRate('0');
      setLnDisc('0');
      setLnGst('18');
      setLnDelivery('');
      setLnRemark('');
    }
    setItemModalOpen(true);
  };

  const applyCatalogItem = (selectedName: string) => {
    setLnName(selectedName);
    const match = items.find((i) => i.itemName.toLowerCase() === selectedName.trim().toLowerCase());
    if (match) {
      if (match.hsnCode) setLnHsn(match.hsnCode);
      if (match.materialGrade) setLnGrade(match.materialGrade);
      if (match.uom) setLnUom(match.uom);
      if (match.gstPercent > 0) setLnGst(String(match.gstPercent));
      if (match.price > 0) setLnRate(String(match.price));
    }
  };

  const commitLineItem = (closeAfter: boolean) => {
    if (!lnName.trim()) {
      setLnError('Item Name is required.');
      return;
    }
    const qtyNum = Number(lnQty);
    if (!Number.isFinite(qtyNum) || qtyNum <= 0) {
      setLnError('Quantity must be greater than 0.');
      return;
    }
    const rateNum = Number(lnRate);
    if (!Number.isFinite(rateNum) || rateNum < 0) {
      setLnError('Rate cannot be negative.');
      return;
    }
    const discNum = Number(lnDisc);
    if (!Number.isFinite(discNum) || discNum < 0 || discNum > 100) {
      setLnError('Discount % must be between 0 and 100.');
      return;
    }
    const gstNum = Number(lnGst);
    if (!Number.isFinite(gstNum) || gstNum < 0 || gstNum > 100) {
      setLnError('GST % must be between 0 and 100.');
      return;
    }
    if (lnDelivery.trim()) {
      if (!isValidPurchaseDate(lnDelivery)) {
        setLnError('Item Delivery Date is invalid.');
        return;
      }
      if (isEndDateBeforeStartDate(docDate, lnDelivery)) {
        setLnError('Item Delivery Date cannot be earlier than PO Date.');
        return;
      }
    }
    const existingRecv = editLineIdx !== null ? lines[editLineIdx]?.receiveQty || 0 : 0;
    const nextLine: PurchaseLineItem = {
      id: editLineIdx !== null ? lines[editLineIdx].id : `ln_${Date.now()}_${lines.length + 1}`,
      itemType: lnType,
      itemName: lnName.trim(),
      hsnCode: lnHsn.trim(),
      materialGrade: lnGrade.trim(),
      uom: lnUom.trim() || 'NOS',
      qty: qtyNum,
      receiveQty: Math.min(qtyNum, existingRecv),
      rate: rateNum,
      discountPercent: discNum,
      gstPercent: gstNum,
      deliveryDate: lnDelivery ? formatDateDmy(lnDelivery) : '',
      remark: lnRemark.trim(),
      shortClosed: editLineIdx !== null ? Boolean(lines[editLineIdx]?.shortClosed) : false,
    };
    setLines((prev) => {
      if (editLineIdx !== null) {
        const copy = [...prev];
        copy[editLineIdx] = nextLine;
        return copy;
      }
      return [...prev, nextLine];
    });
    setWarningConfirmed(false);
    if (closeAfter) {
      setItemModalOpen(false);
    } else {
      setEditLineIdx(null);
      setLnName('');
      setLnQty('1');
      setLnRate('0');
      setLnRemark('');
      setLnError(null);
    }
  };

  const handleSaveQuickParty = async () => {
    if (qpSaving) return;
    const pType = quickPartyType || 'SUPPLIER';
    const cleanGstin = qpGstin.trim().toUpperCase().replace(/\s+/g, '');
    const validation = validateAndNormalizeParty({
      raw: {
        partyType: pType,
        partyCode: nextSequentialPartyCode(parties),
        companyName: qpName.trim(),
        salesExecutive: '',
        contactPerson: '',
        designation: '',
        mobile: qpMobile.trim(),
        whatsapp: qpMobile.trim(),
        email: '',
        gstin: cleanGstin,
        pan: cleanGstin.length >= 12 ? cleanGstin.slice(2, 12) : '',
        creditDays: 30,
        registrationType: cleanGstin ? 'Registered' : 'Unregistered',
        currency: 'INR',
        distanceKm: 0,
        country: 'India',
        state: qpState.trim() || 'Gujarat',
        city: qpCity.trim() || 'Rajkot',
        pincode: '',
        address: qpAddress.trim(),
        extraContacts: '',
        gstDetails: '',
        vendorProcesses: '',
        active: true,
      },
      existingParties: parties,
    });
    if (!validation.isValid) {
      setQpError(validation.hardErrors[0]);
      return;
    }
    setQpError(null);
    setQpSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PARTIES,
        null,
        validation.normalized,
        'Account Master',
        validation.normalized.companyName
      );
      setPartyName(validation.normalized.companyName);
      setGstin(validation.normalized.gstin);
      setQuickPartyType(null);
      setQpName('');
      setQpGstin('');
      setQpMobile('');
      setQpAddress('');
    } catch (err) {
      setQpError(err instanceof Error ? err.message : 'Failed to create party.');
    } finally {
      setQpSaving(false);
    }
  };

  const handleSaveOrder = async () => {
    if (saving) return;
    const actor = currentMember?.displayName || user?.displayName || 'GVPL';
    const check = validateAndNormalizePurchaseDoc({
      raw: {
        docType: 'PO',
        docNo: docNo.trim(),
        docDate: formatDateDmy(docDate || todayIsoDate()),
        deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
        partyName: partyName.trim(),
        gstin: gstin.trim().toUpperCase(),
        refNo: refNo.trim(),
        refDate: refDate ? formatDateDmy(refDate) : '',
        indentRefNo: indentRefNo.trim(),
        deliveryAddress: deliveryAddress.trim(),
        deliveryPincode: deliveryPincode.trim(),
        itemName: summarizeLineItemName(lines),
        uom: lines[0]?.uom || 'NOS',
        orderQty: totals.totalQty,
        receiveQty: totals.totalReceiveQty,
        pendingQty: totals.totalPendingQty,
        rate: lines[0]?.rate || 0,
        discount: totals.discountTotal,
        cgstPercent: totals.effectiveCgstPercent,
        sgstPercent: totals.effectiveSgstPercent,
        igstPercent: totals.effectiveIgstPercent,
        tcsPercent: Number(tcsPercent) || 0,
        tcsAmount: totals.tcsAmount,
        tdsPercent: Number(tdsPercent) || 0,
        tdsAmount: totals.tdsAmount,
        roundOff: totals.roundOff,
        subTotal: totals.subTotal,
        netAmount: totals.netAmount,
        leadTimeDays: editing?.leadTimeDays ?? 7,
        moq: editing?.moq ?? 1,
        quotNo: editing?.quotNo || '',
        quotDate: editing?.quotDate || '',
        feasible: editing?.feasible || '',
        quotRemark: editing?.quotRemark || '',
        termsText: termsText.trim(),
        status: editing?.status || 'PENDING',
        lineItemsText: '',
        remark: remark.trim(),
        createdByName: editing?.createdByName || actor,
        updatedByName: actor,
      },
      lines,
      editingId: editing?.id || null,
      existingDocs: allPurchaseDocs,
      parties,
      companyGstin: companyInfo?.gstin,
      isAdmin,
      actorName: actor,
    });
    if (!check.isValid) {
      setFormError(check.hardErrors[0]);
      setSoftWarnings([]);
      return;
    }
    setFormError(null);
    if (check.softWarnings.length > 0 && !warningConfirmed) {
      setSoftWarnings(check.softWarnings);
      return;
    }
    setSoftWarnings([]);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        editing?.id || null,
        check.normalized,
        'Purchase Order',
        check.normalized.docNo
      );
      if (check.downgradedForMdApproval) {
        notify(`PO ${check.normalized.docNo} exceeds ₹${PO_APPROVAL_THRESHOLD_INR.toLocaleString('en-IN')} and was queued for Admin / MD approval.`, 'info');
      }

      // Mark source Indents or RFQ as COMPLETED when converted
      if (!editing && prefill?.sourceDocIds?.length) {
        for (const srcId of prefill.sourceDocIds) {
          const srcDoc = purchaseDocs.find((d) => d.id === srcId);
          if (srcDoc && srcDoc.status !== 'COMPLETED') {
            try {
              await saveRecord(
                FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
                srcDoc.id,
                {
                  ...srcDoc,
                  status: 'COMPLETED',
                  updatedByName: actor,
                },
                prefill.sourceDocType === 'RFQ' ? 'Purchase RFQ' : 'Purchase Indent',
                srcDoc.docNo
              );
            } catch {
              // non-fatal if already completed
            }
          }
        }
      }

      clearLocalDraft(poSessionKey);
      setDraftRestoredAt(null);
      onSaved?.(check.normalized.docNo);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save Purchase Order.';
      setFormError(msg);
      notify(msg, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={editing ? `Edit Purchase Order — ${editing.docNo}` : 'Create Purchase Order'}
        maxWidthClass="max-w-5xl"
        footer={
          <div className="w-full flex flex-wrap items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => {
                setTermsDraft(termsText);
                setTermsModalOpen(true);
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-cyan-600 text-white hover:bg-cyan-700"
            >
              <FileText className="w-3.5 h-3.5" />
              <span>Terms &amp; Conditions</span>
              {termsText.trim() ? <Check className="w-3.5 h-3.5 text-emerald-200" /> : null}
            </button>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={saving}
                onClick={onClose}
                className="px-4 py-2 text-xs font-semibold rounded border border-[var(--gvpl-border)] disabled:opacity-50"
              >
                Cancel
              </button>
              <SaveActionButton saving={saving} label="Save Purchase Order" onClick={handleSaveOrder} />
            </div>
          </div>
        }
      >
        <DraftRestoredBanner
          restoredAt={draftRestoredAt}
          onDiscard={() => {
            clearLocalDraft(poSessionKey);
            const clean = buildCleanPoValues();
            baselineRef.current = JSON.stringify(clean);
            applyPoValues(clean);
            setDraftRestoredAt(null);
          }}
        />
        <InlineFormError message={formError} />
        {softWarnings.length > 0 && (
          <div className="p-3 rounded-lg border border-amber-500/40 bg-amber-500/10 text-xs text-amber-800 dark:text-amber-200 space-y-1.5">
            <div className="font-bold">Please verify before saving:</div>
            <ul className="list-disc pl-4 space-y-0.5">
              {softWarnings.map((w) => (
                <li key={w}>{w}</li>
              ))}
            </ul>
            <button
              type="button"
              onClick={() => setWarningConfirmed(true)}
              className={`px-3 py-1 text-[11px] font-bold rounded ${
                warningConfirmed
                  ? 'bg-emerald-600 text-white'
                  : 'bg-amber-600 text-white hover:bg-amber-700'
              }`}
            >
              {warningConfirmed ? 'Confirmed — Click Save Purchase Order' : 'Acknowledge & Allow Save'}
            </button>
          </div>
        )}

        {/* Header Fields */}
        <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
          <Field label="PO. No. *" value={docNo} onChange={setDocNo} mono />
          <Field label="PO. Date *" value={docDate} onChange={setDocDate} type="date" />
          <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />

          <div className="space-y-1 relative">
            <div className="flex items-center justify-between">
              <label className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Party Name *</label>
              <div className="relative">
                <button
                  type="button"
                  onClick={() => setAddNewPartyMenu((v) => !v)}
                  className="inline-flex items-center gap-0.5 text-[11px] font-semibold text-[var(--gvpl-accent)] hover:underline"
                >
                  + Add New <ChevronDown className="w-3 h-3" />
                </button>
                {addNewPartyMenu && (
                  <div className="absolute right-0 mt-1 w-36 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-lg z-30 py-1">
                    <div className="px-2.5 py-1 text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)] border-b border-[var(--gvpl-border)]">
                      Action
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        setAddNewPartyMenu(false);
                        setQuickPartyType('CUSTOMER');
                        setQpError(null);
                      }}
                      className="w-full text-left px-2.5 py-1.5 text-xs hover:bg-[var(--gvpl-header)] flex items-center gap-1.5"
                    >
                      <UserPlus className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> + Customer
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setAddNewPartyMenu(false);
                        setQuickPartyType('SUPPLIER');
                        setQpError(null);
                      }}
                      className="w-full text-left px-2.5 py-1.5 text-xs hover:bg-[var(--gvpl-header)] flex items-center gap-1.5"
                    >
                      <UserPlus className="w-3.5 h-3.5 text-emerald-600" /> + Supplier
                    </button>
                  </div>
                )}
              </div>
            </div>
            <SearchableSelect
              value={partyName}
              options={partyOptions.map((p) => ({
                value: p.companyName,
                label: p.companyName,
                sublabel: [p.city, p.state, p.gstin].filter(Boolean).join(' • '),
                badge: p.partyType,
                keywords: `${p.partyCode} ${p.gstin} ${p.city} ${p.state}`,
              }))}
              onChange={(v) => {
                setPartyName(v);
                const found = parties.find((p) => p.companyName.toLowerCase() === v.trim().toLowerCase());
                if (found) {
                  setGstin(found.gstin || '');
                  if (!editing) {
                    const taxDefaults = resolvePartyTaxDefaults(found);
                    setTdsPercent(String(taxDefaults.tdsPercent));
                    setTcsPercent(String(taxDefaults.tcsPercent));
                  }
                }
              }}
              placeholder="Search & select Party..."
              searchPlaceholder="Search supplier / party name, city, GSTIN..."
              allowCustom
              addNewLabel="+ Add Supplier"
              onAddNew={(query) => {
                setQpName(query.trim());
                setQpError(null);
                setQuickPartyType('SUPPLIER');
              }}
            />
          </div>

          <div className="space-y-1">
            <div className="flex items-center justify-between">
              <label className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">GST NO.</label>
              <span
                className={`text-[10px] font-bold px-1.5 py-0.5 rounded ${
                  isInterstate
                    ? 'bg-purple-500/15 text-purple-600 dark:text-purple-300'
                    : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                }`}
              >
                {isInterstate ? 'Interstate IGST' : 'Gujarat CGST+SGST'}
              </span>
            </div>
            <input
              value={gstin}
              onChange={(e) => setGstin(e.target.value.toUpperCase())}
              placeholder="24AAHCN5185D1ZI"
              className="w-full px-3 py-2 text-xs font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
            />
          </div>

          <Field label="Ref. No." value={refNo} onChange={setRefNo} placeholder="Ref. No." />
          <Field label="Ref. Date" value={refDate} onChange={setRefDate} type="date" />
          <Field
            label="Delivery Address"
            value={deliveryAddress}
            onChange={setDeliveryAddress}
            placeholder="Delivery Address"
          />
          <Field
            label="Delivery Pincode"
            value={deliveryPincode}
            onChange={setDeliveryPincode}
            placeholder="360024"
            mono
          />
        </div>

        {/* Multi-Item Table */}
        <div className="space-y-2 pt-1">
          <div className="flex items-center justify-between">
            <h4 className="text-xs font-bold text-[var(--gvpl-text)]">
              Item Details ({lines.length}) {indentRefNo ? `• Linked Ref: ${indentRefNo}` : ''}
            </h4>
            <button
              type="button"
              onClick={() => openItemDrawer(null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-emerald-600 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
            >
              <Plus className="w-3.5 h-3.5" /> Add Item
            </button>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-slate-800 text-white text-[11px]">
                  <th className="px-2 py-2 text-center">#</th>
                  <th className="px-2 py-2 text-left">Item Name</th>
                  <th className="px-2 py-2 text-right">Qty.</th>
                  <th className="px-2 py-2 text-center">Unit</th>
                  <th className="px-2 py-2 text-right">Price</th>
                  <th className="px-2 py-2 text-right">Amount</th>
                  <th className="px-2 py-2 text-right">Disc.</th>
                  {isInterstate ? (
                    <th className="px-2 py-2 text-right">IGST</th>
                  ) : (
                    <>
                      <th className="px-2 py-2 text-right">CGST</th>
                      <th className="px-2 py-2 text-right">SGST</th>
                    </>
                  )}
                  <th className="px-2 py-2 text-right">Net Amount</th>
                  <th className="px-2 py-2 text-left">Remark</th>
                  <th className="px-2 py-2 text-center">Action</th>
                </tr>
              </thead>
              <tbody>
                {lines.length === 0 ? (
                  <tr>
                    <td colSpan={isInterstate ? 11 : 12} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                      No items added yet. Click <strong>+ Add Item</strong> to add materials.
                    </td>
                  </tr>
                ) : (
                  lines.map((line, idx) => {
                    const c = calculateLineAmounts(line, isInterstate);
                    return (
                      <tr key={line.id} className="border-t border-[var(--gvpl-border)]">
                        <td className="px-2 py-1.5 text-center font-mono">{idx + 1}</td>
                        <td className="px-2 py-1.5">
                          <div className="font-semibold text-[var(--gvpl-text)]">{line.itemName}</div>
                          {(line.hsnCode || line.materialGrade || line.deliveryDate) && (
                            <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                              {[
                                line.hsnCode ? `HSN: ${line.hsnCode}` : '',
                                line.materialGrade ? `Grade: ${line.materialGrade}` : '',
                                line.deliveryDate ? `Del: ${line.deliveryDate}` : '',
                              ]
                                .filter(Boolean)
                                .join(' • ')}
                            </div>
                          )}
                        </td>
                        <td className="px-2 py-1.5 text-right font-mono">{line.qty}</td>
                        <td className="px-2 py-1.5 text-center">{line.uom}</td>
                        <td className="px-2 py-1.5 text-right font-mono">{line.rate.toFixed(2)}</td>
                        <td className="px-2 py-1.5 text-right font-mono">{c.taxableAmount.toFixed(2)}</td>
                        <td className="px-2 py-1.5 text-right font-mono">{line.discountPercent.toFixed(1)}%</td>
                        {isInterstate ? (
                          <td className="px-2 py-1.5 text-right font-mono">{c.igstAmount.toFixed(2)}</td>
                        ) : (
                          <>
                            <td className="px-2 py-1.5 text-right font-mono">{c.cgstAmount.toFixed(2)}</td>
                            <td className="px-2 py-1.5 text-right font-mono">{c.sgstAmount.toFixed(2)}</td>
                          </>
                        )}
                        <td className="px-2 py-1.5 text-right font-mono font-bold">{c.netAmount.toFixed(2)}</td>
                        <td className="px-2 py-1.5 text-[var(--gvpl-text-sec)]">{line.remark || '-'}</td>
                        <td className="px-2 py-1.5 text-center">
                          <div className="inline-flex gap-1">
                            <button
                              type="button"
                              onClick={() => openItemDrawer(idx)}
                              className="p-1 rounded bg-amber-500/15 text-amber-600 hover:bg-amber-500/25"
                              title="Edit Item"
                            >
                              <Edit2 className="w-3 h-3" />
                            </button>
                            <button
                              type="button"
                              onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
                              className="p-1 rounded bg-rose-500/15 text-rose-600 hover:bg-rose-500/25"
                              title="Remove Item"
                            >
                              <Trash2 className="w-3 h-3" />
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>

        {/* Summary Tax & Totals Table */}
        <div className="border border-[var(--gvpl-border)] rounded-md overflow-hidden">
          <table className="w-full text-xs border-collapse">
            <thead>
              <tr className="bg-slate-800 text-white text-[11px]">
                <th className="px-3 py-1.5 text-left">Description</th>
                <th className="px-3 py-1.5 text-right w-28">Percentage</th>
                <th className="px-3 py-1.5 text-right w-32">Amount</th>
                <th className="px-3 py-1.5 text-right w-36">Net Amount</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-t border-[var(--gvpl-border)]">
                <td className="px-3 py-1.5 font-medium" colSpan={3}>Sub Total</td>
                <td className="px-3 py-1.5 text-right font-mono font-semibold">{totals.subTotal.toFixed(2)}</td>
              </tr>
              {isInterstate ? (
                <tr className="border-t border-[var(--gvpl-border)]">
                  <td className="px-3 py-1.5 font-medium" colSpan={3}>
                    IGST <span className="text-[10px] text-[var(--gvpl-text-meta)]">({slabSummary.slabLabel})</span>
                  </td>
                  <td className="px-3 py-1.5 text-right font-mono">{totals.igstTotal.toFixed(2)}</td>
                </tr>
              ) : (
                <>
                  <tr className="border-t border-[var(--gvpl-border)]">
                    <td className="px-3 py-1.5 font-medium" colSpan={3}>
                      CGST <span className="text-[10px] text-[var(--gvpl-text-meta)]">({slabSummary.isMixedSlabs ? 'Mixed Slabs' : `${(slabSummary.distinctRates[0] / 2).toFixed(slabSummary.distinctRates[0] % 2 === 0 ? 0 : 1)}%`})</span>
                    </td>
                    <td className="px-3 py-1.5 text-right font-mono">{totals.cgstTotal.toFixed(2)}</td>
                  </tr>
                  <tr className="border-t border-[var(--gvpl-border)]">
                    <td className="px-3 py-1.5 font-medium" colSpan={3}>
                      SGST <span className="text-[10px] text-[var(--gvpl-text-meta)]">({slabSummary.isMixedSlabs ? 'Mixed Slabs' : `${(slabSummary.distinctRates[0] / 2).toFixed(slabSummary.distinctRates[0] % 2 === 0 ? 0 : 1)}%`})</span>
                    </td>
                    <td className="px-3 py-1.5 text-right font-mono">{totals.sgstTotal.toFixed(2)}</td>
                  </tr>
                </>
              )}
              <tr className="border-t border-[var(--gvpl-border)]">
                <td className="px-3 py-1.5 font-medium">
                  TCS (+)
                  {selectedParty?.tcsApplicable && (
                    <span className="ml-2 text-[10px] font-semibold text-indigo-600 dark:text-indigo-300">
                      (Auto-applied from Party Settings: {selectedParty.tcsPercent || 0}%)
                    </span>
                  )}
                </td>
                <td className="px-2 py-1">
                  <input
                    type="number"
                    step="0.01"
                    value={tcsPercent}
                    onChange={(e) => setTcsPercent(e.target.value)}
                    className="w-full px-2 py-1 text-right font-mono text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  />
                </td>
                <td className="px-3 py-1.5 text-right font-mono text-[var(--gvpl-text-sec)]">{totals.tcsAmount.toFixed(2)}</td>
                <td className="px-3 py-1.5 text-right font-mono">{totals.tcsAmount.toFixed(2)}</td>
              </tr>
              <tr className="border-t border-[var(--gvpl-border)]">
                <td className="px-3 py-1.5 font-medium">
                  TDS (-)
                  {selectedParty?.tdsApplicable && (
                    <span className="ml-2 text-[10px] font-semibold text-indigo-600 dark:text-indigo-300">
                      (Auto-applied from Party Settings: {selectedParty.tdsPercent || 0}%)
                    </span>
                  )}
                </td>
                <td className="px-2 py-1">
                  <input
                    type="number"
                    step="0.01"
                    value={tdsPercent}
                    onChange={(e) => setTdsPercent(e.target.value)}
                    className="w-full px-2 py-1 text-right font-mono text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  />
                </td>
                <td className="px-3 py-1.5 text-right font-mono text-[var(--gvpl-text-sec)]">{totals.tdsAmount.toFixed(2)}</td>
                <td className="px-3 py-1.5 text-right font-mono">
                  {totals.tdsAmount > 0 ? `-${totals.tdsAmount.toFixed(2)}` : '0.00'}
                </td>
              </tr>
              <tr className="border-t border-[var(--gvpl-border)]">
                <td className="px-3 py-1.5 font-medium" colSpan={3}>ROUNDED OFF</td>
                <td className="px-3 py-1.5 text-right font-mono">{totals.roundOff.toFixed(2)}</td>
              </tr>
              <tr className="bg-slate-900 text-white font-bold">
                <td className="px-3 py-2" colSpan={3}>
                  <div>Net. Amount</div>
                  <div className="text-[10px] font-normal text-slate-300">{totals.amountInWords}</div>
                </td>
                <td className="px-3 py-2 text-right font-mono text-sm">₹ {totals.netAmount.toFixed(2)}</td>
              </tr>
            </tbody>
          </table>
        </div>

        <Field label="Remark" value={remark} onChange={setRemark} placeholder="Order level remark / reference note" />
      </Modal>

      {/* Add / Edit PO Item Sub-Modal */}
      <Modal
        open={itemModalOpen}
        onClose={() => setItemModalOpen(false)}
        title={editLineIdx !== null ? 'Update Order Item' : 'Add Order Item'}
        maxWidthClass="max-w-xl"
        footer={
          <>
            <button
              type="button"
              onClick={() => setItemModalOpen(false)}
              className="px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)]"
            >
              Close
            </button>
            <button
              type="button"
              onClick={() => commitLineItem(false)}
              className="px-3 py-1.5 text-xs font-semibold rounded border border-emerald-600 text-emerald-700 dark:text-emerald-300"
            >
              Save &amp; Add Next
            </button>
            <button
              type="button"
              onClick={() => commitLineItem(true)}
              className="px-4 py-1.5 text-xs font-semibold rounded bg-[var(--gvpl-accent)] text-white"
            >
              Save &amp; Close
            </button>
          </>
        }
      >
        <InlineFormError message={lnError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SelectField
            label="Item Type *"
            value={lnType}
            options={[...PURCHASE_ITEM_TYPES]}
            onChange={setLnType}
          />
          <SearchableSelect
            label="Item Name *"
            value={lnName}
            options={items.map((it) => ({
              value: it.itemName,
              label: it.itemName,
              sublabel: [it.itemCode, it.materialGrade, it.category].filter(Boolean).join(' • '),
              badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
              keywords: `${it.itemCode} ${it.materialGrade} ${it.itemType} ${it.hsnCode}`,
            }))}
            onChange={(v) => applyCatalogItem(v)}
            placeholder="Search & select Item from Item Master..."
            searchPlaceholder="Type item name, code, size, or grade..."
            allowCustom
            addNewLabel="+ Add Item to Master"
            onAddNew={(query) =>
              setQuickAddTarget({
                type: 'SUB_ITEM',
                initialQuery: query,
                defaultItemType: toQuickAddItemType(lnType),
              })
            }
          />
          <SearchableSelect
            label="HSN Code"
            value={lnHsn}
            options={configMasters
              .filter((c) => c.masterType === 'HSN')
              .map((h) => ({ value: h.code, label: h.code, sublabel: h.name, badge: `${h.numericA}% GST` }))}
            onChange={(code) => {
              setLnHsn(code);
              const found = configMasters.find(
                (h) => h.masterType === 'HSN' && h.code.trim().toLowerCase() === code.trim().toLowerCase()
              );
              if (found && Number.isFinite(found.numericA)) setLnGst(String(found.numericA));
            }}
            placeholder="Search HSN..."
            allowCustom
            addNewLabel="+ Add HSN"
            onAddNew={(query) => setQuickAddTarget({ type: 'HSN', initialQuery: query })}
          />
          <SearchableSelect
            label="Material Grade"
            value={lnGrade}
            options={configMasters
              .filter((c) => c.masterType === 'MATERIAL_GRADE')
              .map((g) => ({ value: g.name, label: g.name, sublabel: g.parentGroup || 'Grade' }))}
            onChange={setLnGrade}
            placeholder="Search Material Grade..."
            allowCustom
            addNewLabel="+ Add Material Grade"
            onAddNew={(query) => setQuickAddTarget({ type: 'MATERIAL_GRADE', initialQuery: query })}
          />
          <SelectField label="Unit *" value={lnUom} options={[...PURCHASE_UOM_OPTIONS]} onChange={setLnUom} />
          <Field label="Quantity *" value={lnQty} onChange={setLnQty} type="number" />
          <Field label="Price / Rate (INR) *" value={lnRate} onChange={setLnRate} type="number" />
          <Field label="Discount (%)" value={lnDisc} onChange={setLnDisc} type="number" />
          <Field label="GST (%)" value={lnGst} onChange={setLnGst} type="number" />
          <Field label="Exp. Delivery Date" value={lnDelivery} onChange={setLnDelivery} type="date" />
        </div>
        <TextAreaField label="Item Remark / Notes" value={lnRemark} onChange={setLnRemark} rows={2} placeholder="e.g. ge198" />
      </Modal>

      {/* Inline Quick Create Supplier / Customer Sub-Modal */}
      <Modal
        open={quickPartyType !== null}
        onClose={() => !qpSaving && setQuickPartyType(null)}
        title={`Quick Add ${quickPartyType === 'CUSTOMER' ? 'Customer' : 'Supplier'}`}
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button
              type="button"
              disabled={qpSaving}
              onClick={() => setQuickPartyType(null)}
              className="px-3 py-1.5 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={qpSaving} label="Save & Select Party" onClick={handleSaveQuickParty} />
          </>
        }
      >
        <InlineFormError message={qpError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Company Name *" value={qpName} onChange={setQpName} placeholder="NEON TECHNOCAST PVT.LTD." />
          <Field label="GSTIN" value={qpGstin} onChange={setQpGstin} placeholder="24AAHCN5185D1ZI" mono />
          <Field label="Contact Mobile" value={qpMobile} onChange={setQpMobile} placeholder="9737331133" />
          <Field label="City" value={qpCity} onChange={setQpCity} placeholder="Rajkot" />
          <Field label="State" value={qpState} onChange={setQpState} placeholder="Gujarat" />
        </div>
        <TextAreaField label="Address" value={qpAddress} onChange={setQpAddress} rows={2} />
      </Modal>

      {/* Terms & Conditions Modal */}
      <Modal
        open={termsModalOpen}
        onClose={() => setTermsModalOpen(false)}
        title="Terms & Conditions"
        maxWidthClass="max-w-2xl"
        footer={
          <div className="w-full flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => setTermsDraft(getDefaultPurchaseTerms(configMasters))}
              className="px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] text-[var(--gvpl-accent)]"
            >
              Load Configuration Terms
            </button>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setTermsModalOpen(false)}
                className="px-3 py-1.5 text-xs rounded border border-[var(--gvpl-border)]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setTermsText(termsDraft);
                  setTermsModalOpen(false);
                }}
                className="px-4 py-1.5 text-xs font-semibold rounded bg-emerald-600 text-white hover:bg-emerald-700"
              >
                Save Terms
              </button>
            </div>
          </div>
        }
      >
        <TextAreaField
          label="Conditions * (printed under Terms & Conditions on official GVPL Purchase Order PDF)"
          value={termsDraft}
          onChange={setTermsDraft}
          rows={9}
          placeholder="Enter numbered terms and conditions..."
        />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'SUB_ITEM') {
            applyCatalogItem(createdValue);
          } else if (meta?.targetType === 'HSN') {
            setLnHsn(createdValue);
            if (meta.gstPercent !== undefined) setLnGst(String(meta.gstPercent));
          } else if (meta?.targetType === 'MATERIAL_GRADE') {
            setLnGrade(createdValue);
          }
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};
