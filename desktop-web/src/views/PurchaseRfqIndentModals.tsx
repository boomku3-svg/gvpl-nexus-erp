import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Check, Edit2, FileText, Plus, Trash2 } from 'lucide-react';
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
import { FIRESTORE_COLLECTIONS, type IndentPrefillDraft, type PurchaseDocRecord } from '../types/erp';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';

export type { IndentPrefillDraft };

function toQuickAddItemType(label: string): 'RAW_MATERIAL' | 'SEMI_FINISH' | 'FINISH_GOODS' | 'CONSUMABLE' | 'PACKING_MATERIAL' {
  const up = label.toUpperCase();
  if (up.includes('FINISH') && !up.includes('SEMI')) return 'FINISH_GOODS';
  if (up.includes('SEMI')) return 'SEMI_FINISH';
  if (up.includes('CONSUM')) return 'CONSUMABLE';
  if (up.includes('PACK')) return 'PACKING_MATERIAL';
  return 'RAW_MATERIAL';
}

// ---------------- 1. PURCHASE INDENT MODAL ----------------

export const PurchaseIndentModal: React.FC<{
  open: boolean;
  editing: PurchaseDocRecord | null;
  prefill?: IndentPrefillDraft | null;
  onClose: () => void;
}> = ({ open, editing, prefill, onClose }) => {
  const { allPurchaseDocs, items, financialYear, currentMember, user, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);

  const [docNo, setDocNo] = useState('');
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [itemType, setItemType] = useState('Raw Material');
  const [itemName, setItemName] = useState('');
  const [uom, setUom] = useState('NOS');
  const [reqQty, setReqQty] = useState('10');
  const [deliveryDate, setDeliveryDate] = useState('');
  const [remark, setRemark] = useState('');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const indentSessionKey = `purchase_indent:${editing?.id || 'new'}`;

  const buildCleanIndentValues = useCallback(() => {
    if (editing) {
      const firstLine = parsePurchaseLineItems(editing)[0];
      return {
        docNo: editing.docNo,
        docDate: toIsoInputDate(editing.docDate) || todayIsoDate(),
        itemType: firstLine?.itemType || 'Raw Material',
        itemName: editing.itemName,
        uom: editing.uom || 'NOS',
        reqQty: String(editing.orderQty || 1),
        deliveryDate: toIsoInputDate(editing.deliveryDate) || '',
        remark: editing.remark || '',
      };
    }
    return {
      docNo: nextPurchaseDocNo(allPurchaseDocs, 'INDENT', financialYear),
      docDate: todayIsoDate(),
      itemType: prefill?.itemType || 'Raw Material',
      itemName: prefill?.itemName || '',
      uom: prefill?.uom || 'NOS',
      reqQty: String(prefill?.qty && prefill.qty > 0 ? prefill.qty : 10),
      deliveryDate: todayIsoDate(),
      remark: prefill?.remark || '',
    };
  }, [editing, prefill, allPurchaseDocs, financialYear]);

  const applyIndentValues = useCallback((v: ReturnType<typeof buildCleanIndentValues>) => {
    setDocNo(v.docNo);
    setDocDate(v.docDate);
    setItemType(v.itemType);
    setItemName(v.itemName);
    setUom(v.uom);
    setReqQty(v.reqQty);
    setDeliveryDate(v.deliveryDate);
    setRemark(v.remark);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === indentSessionKey) return;
    initSessionRef.current = indentSessionKey;
    setError(null);
    const clean = buildCleanIndentValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(indentSessionKey);
    if (saved) {
      applyIndentValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyIndentValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, indentSessionKey, buildCleanIndentValues, applyIndentValues]);

  const indentDraftSnapshot = useMemo(
    () => ({ docNo, docDate, itemType, itemName, uom, reqQty, deliveryDate, remark }),
    [docNo, docDate, itemType, itemName, uom, reqQty, deliveryDate, remark]
  );

  useDraftAutoSave({
    open,
    draftKey: indentSessionKey,
    sessionKey: indentSessionKey,
    snapshot: indentDraftSnapshot,
    baselineRef,
  });

  const handleSave = async () => {
    if (saving) return;
    if (!docNo.trim() || !itemName.trim()) {
      setError('Indent No. and Item Name are required.');
      return;
    }
    const qty = Number(reqQty);
    if (!Number.isFinite(qty) || qty <= 0) {
      setError('Required Quantity must be greater than 0.');
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const matched = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
      const actor = currentMember?.displayName || user?.displayName || 'GVPL';
      const line: PurchaseLineItem = {
        id: 'ln_1',
        itemType,
        itemName: itemName.trim(),
        hsnCode: matched?.hsnCode || '',
        materialGrade: matched?.materialGrade || '',
        uom: uom.trim() || 'NOS',
        qty,
        receiveQty: 0,
        rate: matched?.price || 0,
        discountPercent: 0,
        gstPercent: matched?.gstPercent || 18,
        deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
        remark: remark.trim(),
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        editing?.id || null,
        {
          docType: 'INDENT',
          docNo: docNo.trim(),
          docDate: formatDateDmy(docDate || todayIsoDate()),
          deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
          partyName: '',
          gstin: '',
          refNo: '',
          refDate: '',
          indentRefNo: '',
          deliveryAddress: '',
          deliveryPincode: '',
          itemName: itemName.trim(),
          uom: uom.trim() || 'NOS',
          orderQty: qty,
          receiveQty: editing?.receiveQty || 0,
          pendingQty: Math.max(0, qty - (editing?.receiveQty || 0)),
          rate: matched?.price || 0,
          discount: 0,
          cgstPercent: 9,
          sgstPercent: 9,
          igstPercent: 0,
          tcsPercent: 0,
          tcsAmount: 0,
          tdsPercent: 0,
          tdsAmount: 0,
          roundOff: 0,
          subTotal: 0,
          netAmount: 0,
          leadTimeDays: 7,
          moq: 1,
          quotNo: '',
          quotDate: '',
          feasible: '',
          quotRemark: '',
          termsText: '',
          status: editing?.status || 'PENDING',
          lineItemsText: serializePurchaseLineItems([line]),
          remark: remark.trim(),
          createdByName: editing?.createdByName || actor,
          updatedByName: actor,
        },
        'Purchase Indent',
        docNo.trim()
      );
      clearLocalDraft(indentSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save Purchase Indent.';
      setError(msg);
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
      title={editing ? `Edit Purchase Indent — ${editing.docNo}` : 'Create Purchase Indent'}
      maxWidthClass="max-w-xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Indent" onClick={handleSave} />
        </>
      }
    >
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(indentSessionKey);
          const clean = buildCleanIndentValues();
          baselineRef.current = JSON.stringify(clean);
          applyIndentValues(clean);
          setDraftRestoredAt(null);
        }}
      />
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Indent No. *" value={docNo} onChange={setDocNo} mono />
        <Field label="Indent Date *" value={docDate} onChange={setDocDate} type="date" />
        <SelectField label="Item Type" value={itemType} options={[...PURCHASE_ITEM_TYPES]} onChange={setItemType} />
        <SearchableSelect
          label="Item Name *"
          value={itemName}
          options={items.map((it) => ({
            value: it.itemName,
            label: it.itemName,
            sublabel: [it.itemCode, it.materialGrade, it.category].filter(Boolean).join(' • '),
            badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
            keywords: `${it.itemCode} ${it.materialGrade} ${it.itemType}`,
          }))}
          onChange={(v) => {
            setItemName(v);
            const found = items.find((i) => i.itemName.toLowerCase() === v.trim().toLowerCase());
            if (found?.uom) setUom(found.uom);
          }}
          placeholder="Search & select item..."
          searchPlaceholder="Type item name, size, code, or grade..."
          allowCustom
          addNewLabel="+ Add Item to Master"
          onAddNew={(query) =>
            setQuickAddTarget({
              type: 'SUB_ITEM',
              initialQuery: query,
              defaultItemType: toQuickAddItemType(itemType),
            })
          }
        />
        <SelectField label="Unit *" value={uom} options={[...PURCHASE_UOM_OPTIONS]} onChange={setUom} />
        <Field label="Req. Qty *" value={reqQty} onChange={setReqQty} type="number" />
        <Field label="Required Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
      </div>
      <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue) => {
          setItemName(createdValue);
          const found = items.find((i) => i.itemName.toLowerCase() === createdValue.trim().toLowerCase());
          if (found?.uom) setUom(found.uom);
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 2. PURCHASE DESK (RFQ / ENQUIRY) MODAL ----------------
export interface RfqPrefillDraft {
  indentRefNo?: string;
  lines: PurchaseLineItem[];
  sourceIndentIds?: string[];
}

export const PurchaseRfqFormModal: React.FC<{
  open: boolean;
  editing: PurchaseDocRecord | null;
  prefill?: RfqPrefillDraft | null;
  onClose: () => void;
}> = ({ open, editing, prefill, onClose }) => {
  const {
    purchaseDocs,
    allPurchaseDocs,
    parties,
    items,
    configMasters,
    financialYear,
    currentMember,
    user,
    saveRecord,
    notify,
  } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);

  const [docNo, setDocNo] = useState('');
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [supplierName, setSupplierName] = useState('');
  const [indentRefNo, setIndentRefNo] = useState('');
  const [remark, setRemark] = useState('');
  const [termsText, setTermsText] = useState('');
  const [lines, setLines] = useState<PurchaseLineItem[]>([]);

  // Item sub-modal
  const [itemOpen, setItemOpen] = useState(false);
  const [editIdx, setEditIdx] = useState<number | null>(null);
  const [lnType, setLnType] = useState('Raw Material');
  const [lnName, setLnName] = useState('');
  const [lnUom, setLnUom] = useState('NOS');
  const [lnQty, setLnQty] = useState('1');
  const [lnRemark, setLnRemark] = useState('');
  const [lnErr, setLnErr] = useState<string | null>(null);

  // Terms sub-modal
  const [termsOpen, setTermsOpen] = useState(false);
  const [termsDraft, setTermsDraft] = useState('');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const rfqSessionKey = `purchase_rfq:${editing?.id || prefill?.indentRefNo || 'new'}`;

  const buildCleanRfqValues = useCallback(() => {
    if (editing) {
      return {
        docNo: editing.docNo,
        docDate: toIsoInputDate(editing.docDate) || todayIsoDate(),
        supplierName: editing.partyName || '',
        indentRefNo: editing.indentRefNo || '',
        remark: editing.remark || '',
        termsText: editing.termsText || '',
        lines: parsePurchaseLineItems(editing),
      };
    }
    if (prefill) {
      return {
        docNo: nextPurchaseDocNo(allPurchaseDocs, 'RFQ', financialYear),
        docDate: todayIsoDate(),
        supplierName: '',
        indentRefNo: prefill.indentRefNo || '',
        remark: '',
        termsText: getDefaultPurchaseTerms(configMasters),
        lines: prefill.lines,
      };
    }
    return {
      docNo: nextPurchaseDocNo(allPurchaseDocs, 'RFQ', financialYear),
      docDate: todayIsoDate(),
      supplierName: '',
      indentRefNo: '',
      remark: '',
      termsText: getDefaultPurchaseTerms(configMasters),
      lines: [] as PurchaseLineItem[],
    };
  }, [editing, prefill, allPurchaseDocs, financialYear, configMasters]);

  const applyRfqValues = useCallback((v: ReturnType<typeof buildCleanRfqValues>) => {
    setDocNo(v.docNo);
    setDocDate(v.docDate);
    setSupplierName(v.supplierName);
    setIndentRefNo(v.indentRefNo);
    setRemark(v.remark);
    setTermsText(v.termsText);
    setLines(v.lines);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === rfqSessionKey) return;
    initSessionRef.current = rfqSessionKey;
    setError(null);
    const clean = buildCleanRfqValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(rfqSessionKey);
    if (saved) {
      applyRfqValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyRfqValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, rfqSessionKey, buildCleanRfqValues, applyRfqValues]);

  const rfqDraftSnapshot = useMemo(
    () => ({ docNo, docDate, supplierName, indentRefNo, remark, termsText, lines }),
    [docNo, docDate, supplierName, indentRefNo, remark, termsText, lines]
  );

  useDraftAutoSave({
    open,
    draftKey: rfqSessionKey,
    sessionKey: rfqSessionKey,
    snapshot: rfqDraftSnapshot,
    baselineRef,
  });

  const openItemEditor = (idx: number | null) => {
    setEditIdx(idx);
    setLnErr(null);
    if (idx !== null && lines[idx]) {
      setLnType(lines[idx].itemType || 'Raw Material');
      setLnName(lines[idx].itemName);
      setLnUom(lines[idx].uom || 'NOS');
      setLnQty(String(lines[idx].qty));
      setLnRemark(lines[idx].remark || '');
    } else {
      setLnType('Raw Material');
      setLnName('');
      setLnUom('NOS');
      setLnQty('1');
      setLnRemark('');
    }
    setItemOpen(true);
  };

  const commitItem = (closeAfter: boolean) => {
    if (!lnName.trim()) {
      setLnErr('Item Name is required.');
      return;
    }
    const q = Number(lnQty);
    if (!Number.isFinite(q) || q <= 0) {
      setLnErr('Quantity must be greater than 0.');
      return;
    }
    const matched = items.find((i) => i.itemName.toLowerCase() === lnName.trim().toLowerCase());
    const next: PurchaseLineItem = {
      id: editIdx !== null ? lines[editIdx].id : `rfq_ln_${Date.now()}_${lines.length + 1}`,
      itemType: lnType,
      itemName: lnName.trim(),
      hsnCode: matched?.hsnCode || '',
      materialGrade: matched?.materialGrade || '',
      uom: lnUom || 'NOS',
      qty: q,
      receiveQty: 0,
      rate: matched?.price || 0,
      discountPercent: 0,
      gstPercent: matched?.gstPercent || 18,
      deliveryDate: '',
      remark: lnRemark.trim(),
    };
    setLines((prev) => (editIdx !== null ? prev.map((x, i) => (i === editIdx ? next : x)) : [...prev, next]));
    if (closeAfter) {
      setItemOpen(false);
    } else {
      setEditIdx(null);
      setLnName('');
      setLnQty('1');
      setLnRemark('');
    }
  };

  const handleSave = async () => {
    if (saving) return;
    if (!docNo.trim()) {
      setError('Enquiry No. is required.');
      return;
    }
    if (lines.length === 0) {
      setError('Add at least one item to the Enquiry.');
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const actor = currentMember?.displayName || user?.displayName || 'GVPL';
      const party = parties.find((p) => p.companyName.toLowerCase() === supplierName.trim().toLowerCase());
      const totalQty = lines.reduce((s, l) => s + l.qty, 0);
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        editing?.id || null,
        {
          docType: 'RFQ',
          docNo: docNo.trim(),
          docDate: formatDateDmy(docDate || todayIsoDate()),
          deliveryDate: editing?.deliveryDate || '',
          partyName: supplierName.trim(),
          gstin: party?.gstin || editing?.gstin || '',
          refNo: editing?.refNo || '',
          refDate: editing?.refDate || '',
          indentRefNo: indentRefNo.trim(),
          deliveryAddress: '',
          deliveryPincode: '',
          itemName: summarizeLineItemName(lines),
          uom: lines[0]?.uom || 'NOS',
          orderQty: totalQty,
          receiveQty: 0,
          pendingQty: totalQty,
          rate: editing?.rate || lines[0]?.rate || 0,
          discount: 0,
          cgstPercent: 9,
          sgstPercent: 9,
          igstPercent: 0,
          tcsPercent: 0,
          tcsAmount: 0,
          tdsPercent: 0,
          tdsAmount: 0,
          roundOff: 0,
          subTotal: 0,
          netAmount: 0,
          leadTimeDays: editing?.leadTimeDays ?? 7,
          moq: editing?.moq ?? 1,
          quotNo: editing?.quotNo || '',
          quotDate: editing?.quotDate || '',
          feasible: editing?.feasible || 'PENDING',
          quotRemark: editing?.quotRemark || '',
          termsText: termsText.trim(),
          status: editing?.status || 'PENDING',
          lineItemsText: serializePurchaseLineItems(lines),
          remark: remark.trim(),
          createdByName: editing?.createdByName || actor,
          updatedByName: actor,
        },
        'Purchase Desk (RFQ)',
        docNo.trim()
      );

      if (!editing && prefill?.sourceIndentIds?.length) {
        for (const indId of prefill.sourceIndentIds) {
          const ind = purchaseDocs.find((d) => d.id === indId);
          if (ind && ind.status === 'PENDING') {
            try {
              await saveRecord(
                FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
                ind.id,
                { ...ind, status: 'COMPLETED', updatedByName: actor },
                'Purchase Indent',
                ind.docNo
              );
            } catch {
              // ignore
            }
          }
        }
      }
      clearLocalDraft(rfqSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save Enquiry.';
      setError(msg);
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
        title={editing ? `Edit Enquiry — ${editing.docNo}` : 'PURCHASE DESK — Add Enquiry (RFQ)'}
        maxWidthClass="max-w-4xl"
        footer={
          <div className="w-full flex flex-wrap items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => {
                setTermsDraft(termsText);
                setTermsOpen(true);
              }}
              className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-cyan-600 text-white hover:bg-cyan-700"
            >
              <FileText className="w-3.5 h-3.5" />
              <span>Terms &amp; Conditions</span>
              {termsText.trim() ? <Check className="w-3.5 h-3.5 text-emerald-200" /> : null}
            </button>
            <div className="flex gap-2">
              <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
                Cancel
              </button>
              <SaveActionButton saving={saving} label="Save Enquiry" onClick={handleSave} />
            </div>
          </div>
        }
      >
        <DraftRestoredBanner
          restoredAt={draftRestoredAt}
          onDiscard={() => {
            clearLocalDraft(rfqSessionKey);
            const clean = buildCleanRfqValues();
            baselineRef.current = JSON.stringify(clean);
            applyRfqValues(clean);
            setDraftRestoredAt(null);
          }}
        />
        <InlineFormError message={error} />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Field label="Enquiry No. *" value={docNo} onChange={setDocNo} mono />
          <Field label="Enquiry Date *" value={docDate} onChange={setDocDate} type="date" />
          <SearchableSelect
            label="Supplier Name"
            value={supplierName}
            options={parties
              .filter((p) => p.partyType === 'SUPPLIER' || p.partyType === 'VENDOR' || p.partyType === 'BOTH')
              .map((p) => ({
                value: p.companyName,
                label: p.companyName,
                sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
                badge: p.partyType,
              }))}
            onChange={setSupplierName}
            placeholder="Search & select Supplier..."
            searchPlaceholder="Search supplier name, city, GSTIN..."
            allowCustom
            addNewLabel="+ Add Supplier"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'SUPPLIER' })
            }
          />
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <h4 className="text-xs font-bold text-[var(--gvpl-text)]">
              Item Details ({lines.length}) {indentRefNo ? `• Source Indent: ${indentRefNo}` : ''}
            </h4>
            <button
              type="button"
              onClick={() => openItemEditor(null)}
              className="inline-flex items-center gap-1 px-3 py-1.5 text-xs font-semibold rounded-md border border-emerald-600 text-emerald-700 dark:text-emerald-300"
            >
              <Plus className="w-3.5 h-3.5" /> Add Item
            </button>
          </div>
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-slate-800 text-white text-[11px]">
                  <th className="px-2 py-2 text-center">#</th>
                  <th className="px-2 py-2 text-left">Item Type</th>
                  <th className="px-2 py-2 text-left">Item Name</th>
                  <th className="px-2 py-2 text-center">Unit.</th>
                  <th className="px-2 py-2 text-right">Qty.</th>
                  <th className="px-2 py-2 text-left">Remark</th>
                  <th className="px-2 py-2 text-center">Action</th>
                </tr>
              </thead>
              <tbody>
                {lines.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                      No data available in table
                    </td>
                  </tr>
                ) : (
                  lines.map((l, idx) => (
                    <tr key={l.id} className="border-t border-[var(--gvpl-border)]">
                      <td className="px-2 py-1.5 text-center font-mono">{idx + 1}</td>
                      <td className="px-2 py-1.5">{l.itemType}</td>
                      <td className="px-2 py-1.5 font-semibold">{l.itemName}</td>
                      <td className="px-2 py-1.5 text-center">{l.uom}</td>
                      <td className="px-2 py-1.5 text-right font-mono">{l.qty}</td>
                      <td className="px-2 py-1.5">{l.remark || '-'}</td>
                      <td className="px-2 py-1.5 text-center">
                        <div className="inline-flex gap-1">
                          <button type="button" onClick={() => openItemEditor(idx)} className="p-1 rounded bg-amber-500/15 text-amber-600">
                            <Edit2 className="w-3 h-3" />
                          </button>
                          <button type="button" onClick={() => setLines((p) => p.filter((_, i) => i !== idx))} className="p-1 rounded bg-rose-500/15 text-rose-600">
                            <Trash2 className="w-3 h-3" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>

        <Field label="Remark" value={remark} onChange={setRemark} placeholder="Remark" />
      </Modal>

      <Modal
        open={itemOpen}
        onClose={() => setItemOpen(false)}
        title="Add or Update Item"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button type="button" onClick={() => setItemOpen(false)} className="px-3 py-1.5 text-xs rounded border border-[var(--gvpl-border)]">
              Close
            </button>
            <button type="button" onClick={() => commitItem(false)} className="px-3 py-1.5 text-xs font-semibold rounded border border-emerald-600 text-emerald-700 dark:text-emerald-300">
              Save
            </button>
            <button type="button" onClick={() => commitItem(true)} className="px-3 py-1.5 text-xs font-semibold rounded bg-amber-500 text-white">
              Save &amp; Close
            </button>
          </>
        }
      >
        <InlineFormError message={lnErr} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SelectField label="Item Type *" value={lnType} options={[...PURCHASE_ITEM_TYPES]} onChange={setLnType} />
          <SearchableSelect
            label="Item Name *"
            value={lnName}
            options={items.map((it) => ({
              value: it.itemName,
              label: it.itemName,
              sublabel: [it.itemCode, it.materialGrade, it.category].filter(Boolean).join(' • '),
              badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
              keywords: `${it.itemCode} ${it.materialGrade} ${it.itemType}`,
            }))}
            onChange={(v) => {
              setLnName(v);
              const m = items.find((i) => i.itemName.toLowerCase() === v.trim().toLowerCase());
              if (m?.uom) setLnUom(m.uom);
            }}
            placeholder="Search & select Item..."
            searchPlaceholder="Type item name, code, or grade..."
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
          <SelectField label="Unit *" value={lnUom} options={[...PURCHASE_UOM_OPTIONS]} onChange={setLnUom} />
          <Field label="Quantity *" value={lnQty} onChange={setLnQty} type="number" />
        </div>
        <TextAreaField label="Remark" value={lnRemark} onChange={setLnRemark} rows={2} />
      </Modal>

      <Modal
        open={termsOpen}
        onClose={() => setTermsOpen(false)}
        title="Terms & Conditions"
        maxWidthClass="max-w-xl"
        footer={
          <>
            <button type="button" onClick={() => setTermsOpen(false)} className="px-3 py-1.5 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <button
              type="button"
              onClick={() => {
                setTermsText(termsDraft);
                setTermsOpen(false);
              }}
              className="px-4 py-1.5 text-xs font-semibold rounded bg-emerald-600 text-white"
            >
              Save Terms
            </button>
          </>
        }
      >
        <TextAreaField label="Conditions *" value={termsDraft} onChange={setTermsDraft} rows={7} />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'CUSTOMER') {
            setSupplierName(createdValue);
          } else if (meta?.targetType === 'SUB_ITEM') {
            setLnName(createdValue);
            const m = items.find((i) => i.itemName.toLowerCase() === createdValue.trim().toLowerCase());
            if (m?.uom) setLnUom(m.uom);
          }
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 3. RECORD RFQ QUOTATION MODAL ----------------
export const RfqQuotationModal: React.FC<{
  open: boolean;
  doc: PurchaseDocRecord | null;
  onClose: () => void;
}> = ({ open, doc, onClose }) => {
  const { currentMember, user, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [moq, setMoq] = useState('1');
  const [price, setPrice] = useState('0');
  const [leadTimeDays, setLeadTimeDays] = useState('7');
  const [quotNo, setQuotNo] = useState('');
  const [quotDate, setQuotDate] = useState(todayIsoDate());
  const [deliveryDate, setDeliveryDate] = useState(todayIsoDate());
  const [feasible, setFeasible] = useState('YES');
  const [quotRemark, setQuotRemark] = useState('');
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open || !doc) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === doc.id) return;
    initSessionRef.current = doc.id;
    setError(null);
    setMoq(String(doc.moq ?? 1));
    setPrice(String(doc.rate ?? 0));
    setLeadTimeDays(String(doc.leadTimeDays ?? 7));
    setQuotNo(doc.quotNo || '');
    setQuotDate(toIsoInputDate(doc.quotDate) || todayIsoDate());
    setDeliveryDate(toIsoInputDate(doc.deliveryDate) || todayIsoDate());
    setFeasible(doc.feasible === 'NO' ? 'NO' : 'YES');
    setQuotRemark(doc.quotRemark || '');
  }, [open, doc]);

  const handleSave = async () => {
    if (!doc || saving) return;
    const rateNum = Number(price) || 0;
    if (feasible === 'YES' && rateNum <= 0) {
      setError('Enter quoted Price greater than 0 for a feasible quotation.');
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const actor = currentMember?.displayName || user?.displayName || 'GVPL';
      const updatedLines = parsePurchaseLineItems(doc).map((l) => ({
        ...l,
        rate: rateNum > 0 ? rateNum : l.rate,
        deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : l.deliveryDate,
      }));
      const nextStatus: PurchaseDocRecord['status'] = feasible === 'NO' ? 'REJECTED' : 'QUOTATION_RECEIVED';
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        doc.id,
        {
          ...doc,
          moq: Number(moq) || 1,
          rate: rateNum,
          leadTimeDays: Math.max(0, Math.trunc(Number(leadTimeDays) || 0)),
          quotNo: quotNo.trim(),
          quotDate: quotDate ? formatDateDmy(quotDate) : '',
          deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
          feasible,
          quotRemark: quotRemark.trim(),
          status: nextStatus,
          lineItemsText: serializePurchaseLineItems(updatedLines),
          updatedByName: actor,
        },
        'Purchase Desk (RFQ)',
        doc.docNo
      );
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save quotation.';
      setError(msg);
      notify(msg, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`Record Supplier Quotation — ${doc?.docNo || ''}`}
      maxWidthClass="max-w-xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Quotation" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Quot. No." value={quotNo} onChange={setQuotNo} mono placeholder="QTN-2026-01" />
        <Field label="Quot. Date" value={quotDate} onChange={setQuotDate} type="date" />
        <Field label="Quoted Price (INR) *" value={price} onChange={setPrice} type="number" />
        <Field label="M.O.Q." value={moq} onChange={setMoq} type="number" />
        <Field label="Lead Time (In Days)" value={leadTimeDays} onChange={setLeadTimeDays} type="number" />
        <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
        <SelectField label="Feasible *" value={feasible} options={['YES', 'NO']} onChange={setFeasible} />
      </div>
      <TextAreaField label="Quot. Remark" value={quotRemark} onChange={setQuotRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 4. PO RECEIVE QTY MODAL ----------------
export const PoReceiveQtyModal: React.FC<{
  open: boolean;
  doc: PurchaseDocRecord | null;
  onClose: () => void;
}> = ({ open, doc, onClose }) => {
  const { companyInfo, parties, currentMember, user, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lines, setLines] = useState<PurchaseLineItem[]>([]);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open || !doc) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === doc.id) return;
    initSessionRef.current = doc.id;
    setError(null);
    setLines(parsePurchaseLineItems(doc));
  }, [open, doc]);

  const handleSave = async () => {
    if (!doc || saving) return;
    setError(null);
    setSaving(true);
    try {
      const actor = currentMember?.displayName || user?.displayName || 'GVPL';
      const party = parties.find((p) => p.companyName.toLowerCase() === doc.partyName.toLowerCase());
      const isInterstate = isInterstateTransaction(companyInfo?.gstin || '24AAKCG2599R1ZP', doc.gstin, party?.state);
      const totals = calculatePurchaseTotals(lines, isInterstate, doc.tcsPercent || 0, doc.tdsPercent || 0);
      const allCompleted = lines.length > 0 && lines.every((l) => l.receiveQty >= l.qty);
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        doc.id,
        {
          ...doc,
          orderQty: totals.totalQty,
          receiveQty: totals.totalReceiveQty,
          pendingQty: totals.totalPendingQty,
          status: allCompleted ? 'COMPLETED' : 'APPROVED',
          lineItemsText: serializePurchaseLineItems(lines),
          updatedByName: actor,
        },
        'Purchase Order',
        doc.docNo
      );
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to update received quantity.';
      setError(msg);
      notify(msg, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`Update Material Receipt — ${doc?.docNo || ''}`}
      maxWidthClass="max-w-2xl"
      footer={
        <div className="w-full flex items-center justify-between gap-2">
          <button
            type="button"
            onClick={() => setLines((prev) => prev.map((l) => ({ ...l, receiveQty: l.qty })))}
            className="px-3 py-1.5 text-xs font-semibold rounded border border-emerald-600 text-emerald-700 dark:text-emerald-300"
          >
            Mark All 100% Received
          </button>
          <div className="flex gap-2">
            <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Save Receipt" onClick={handleSave} />
          </div>
        </div>
      }
    >
      <InlineFormError message={error} />
      <div className="space-y-2">
        {lines.map((line, idx) => (
          <div
            key={line.id}
            className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex flex-wrap items-center justify-between gap-3"
          >
            <div className="min-w-0 flex-1">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">{line.itemName}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                Order Qty: <strong className="font-mono">{line.qty} {line.uom}</strong> • Pending:{' '}
                <strong className="font-mono">{Math.max(0, line.qty - line.receiveQty)}</strong>
              </div>
            </div>
            <div className="w-32">
              <label className="text-[10px] font-semibold text-[var(--gvpl-text-sec)] block mb-0.5">Receive Qty</label>
              <input
                type="number"
                min={0}
                max={line.qty}
                value={line.receiveQty}
                onChange={(e) => {
                  const val = Math.max(0, Math.min(line.qty, Number(e.target.value) || 0));
                  setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, receiveQty: val } : x)));
                }}
                className="w-full px-2.5 py-1.5 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
            </div>
          </div>
        ))}
      </div>
    </Modal>
  );
};
