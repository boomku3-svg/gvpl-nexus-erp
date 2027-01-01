import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Camera, Download, Plus, QrCode, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { WebQrCameraScannerModal } from '../components/WebQrCameraScannerModal';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { formatDateDmy, nextPurchaseDocNo, PURCHASE_UOM_OPTIONS, serializePurchaseLineItems, toIsoInputDate } from '../data/purchaseCatalog';
import { getFyDateBounds } from '../lib/financialYear';
import {
  computeBatchStockForItem,
  computeItemHistoryLedger,
  nextStoreDocNo,
  parseStoreLineItems,
  parseStoreQrPayload,
  serializeStoreLineItems,
  type StoreLineItem,
} from '../data/storeCatalog';
import { FIRESTORE_COLLECTIONS, type ItemRecord, type StoreTxnRecord } from '../types/erp';
import {
  findDuplicateStoreDocNo,
  parseStrictStoreDateMillis,
  roundStoreQty,
  validateOpeningStockInput,
  validateStockVerificationInput,
  validateStoreLocationInput,
  validateStorePurchaseRequestInput,
  validateStoreStockIssue,
} from '../lib/storeValidation';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';

// ---------------- 1. ADD / EDIT STORE LOCATION MODAL ----------------
export const StoreLocationModal: React.FC<{
  open: boolean;
  editing: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ open, editing, onClose }) => {
  const { allStoreTxns, financialYear, saveRecord, notify } = useErp();
  const [rack, setRack] = useState('');
  const [finalStore, setFinalStore] = useState('No');
  const [storeName, setStoreName] = useState('Main Store');
  const [locationArea, setLocationArea] = useState('General Store');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  const existingStoreAreas = useMemo(() => {
    const base = new Set(['General Store', 'Raw Material Area', 'Final Store', 'Packing Area', 'Tool Crib']);
    allStoreTxns.filter((t) => t.txnType === 'STORE_LOCATION').forEach((t) => {
      if (t.location) base.add(t.location);
    });
    return Array.from(base).map((s) => ({ value: s, label: s }));
  }, [allStoreTxns]);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    const sk = editing?.id || 'new';
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    setError(null);
    if (editing) {
      setRack(editing.rack || '');
      setFinalStore(editing.finalStore ? 'Yes' : 'No');
      setStoreName(editing.itemName || 'Main Store');
      setLocationArea(editing.location || 'General Store');
      setRemark(editing.remark || '');
    } else {
      setRack('');
      setFinalStore('No');
      setStoreName('Main Store');
      setLocationArea('General Store');
      setRemark('');
    }
  }, [open, editing]);

  const handleSave = async () => {
    if (saving) return;
    if (!storeName.trim()) {
      setError('Store Name is required.');
      return;
    }
    const docNo = editing?.docNo || nextStoreDocNo(allStoreTxns, 'STORE_LOCATION', financialYear);
    const locErr = validateStoreLocationInput({
      docNo,
      areaName: locationArea.trim() || storeName.trim(),
      rack: rack.trim(),
      existingTxns: allStoreTxns,
      excludeId: editing?.id || '',
    });
    if (locErr) {
      setError(locErr);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        editing?.id || null,
        {
          txnType: 'STORE_LOCATION',
          docNo,
          txnDate: editing?.txnDate || formatDateDmy(todayIsoDate()),
          grnType: '',
          partyName: '',
          poNo: '',
          prcNo: '',
          challanInvNo: '',
          challanInvDate: '',
          itemName: storeName.trim(),
          itemCategory: locationArea.trim(),
          uom: '',
          location: locationArea.trim() || storeName.trim(),
          rack: rack.trim(),
          heatBatchNo: '',
          qty: 0,
          returnQty: 0,
          acceptedQty: 0,
          rejectedQty: 0,
          stockBefore: 0,
          price: 0,
          returnable: false,
          finalStore: finalStore === 'Yes',
          issuedTo: '',
          lineItemsText: '',
          status: 'ACTIVE',
          remark: remark.trim(),
        },
        'Store Location',
        rack.trim()
      );
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save Store Location.';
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
      title={editing ? 'Update Store Location' : 'Add Store Location'}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Close
          </button>
          <SaveActionButton saving={saving} label="Save Location" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Rack / Bin *" value={rack} onChange={setRack} placeholder="e.g. RM A-1" mono />
        <SelectField label="Final Store" value={finalStore} options={['No', 'Yes']} onChange={setFinalStore} />
        <Field label="Store Name *" value={storeName} onChange={setStoreName} placeholder="e.g. Raw Material" />
        <SearchableSelect
          label="Location Area *"
          value={locationArea}
          options={existingStoreAreas}
          onChange={setLocationArea}
          placeholder="Search or add area..."
          allowCustom
        />
      </div>
      <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 2. STOCK REGISTER -> ITEM HISTORY LEDGER MODAL ----------------
export const ItemHistoryModal: React.FC<{
  item: ItemRecord | null;
  onClose: () => void;
}> = ({ item, onClose }) => {
  const { allStoreTxns, financialYear } = useErp();
  const bounds = useMemo(() => getFyDateBounds(financialYear), [financialYear]);
  const [fromDate, setFromDate] = useState(bounds.startIso);
  const [toDate, setToDate] = useState(bounds.endIso);

  const prevItemIdRef = useRef<string | null>(null);

  useEffect(() => {
    const id = item?.id || null;
    if (!id) {
      prevItemIdRef.current = null;
      return;
    }
    if (prevItemIdRef.current === id) return;
    prevItemIdRef.current = id;
    setFromDate(bounds.startIso);
    setToDate(bounds.endIso);
  }, [bounds.startIso, bounds.endIso, item?.id]);

  const ledger = useMemo(
    () => (item ? computeItemHistoryLedger(item.itemName, fromDate, toDate, allStoreTxns) : null),
    [item, fromDate, toDate, allStoreTxns]
  );

  if (!item || !ledger) return null;

  return (
    <Modal
      open={Boolean(item)}
      onClose={onClose}
      title={`Item History — ${item.itemName}`}
      subtitle={`${item.itemCode || item.itemType} • UOM: ${item.uom} • Master Balance: ${item.stockQty}`}
      maxWidthClass="max-w-5xl"
      footer={
        <button type="button" onClick={onClose} className="px-4 py-2 text-xs font-semibold rounded border border-[var(--gvpl-border)]">
          Close
        </button>
      }
    >
      <div className="flex flex-wrap items-end justify-between gap-3 p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
        <div className="flex flex-wrap items-end gap-2">
          <Field label="From Date" value={fromDate} onChange={setFromDate} type="date" />
          <Field label="To Date" value={toDate} onChange={setToDate} type="date" />
        </div>
        <div className="flex items-center gap-3">
          <div className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs">
            Op. Stock: <strong className="font-mono text-[var(--gvpl-accent)]">{ledger.openingStock}</strong>
          </div>
          <div className="px-3 py-1.5 rounded border border-emerald-500/30 bg-emerald-500/10 text-xs">
            Cl. Stock: <strong className="font-mono text-emerald-700 dark:text-emerald-300">{ledger.closingStock}</strong>
          </div>
          <button
            type="button"
            onClick={() =>
              exportToCsv(
                `GVPL_ItemHistory_${item.itemCode || 'item'}.csv`,
                ['#', 'Trans. Type', 'Trans. No.', 'Trans. Date', 'Location', 'Batch No.', 'Inward', 'Outward', 'Balance', 'Remark'],
                ledger.rows.map((r, i) => [i + 1, r.transTypeLabel, r.docNo, r.txnDate, r.location, r.heatBatchNo, r.inward, r.outward, r.balance, r.remark])
              )
            }
            className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
          >
            <Download className="w-3.5 h-3.5" /> CSV
          </button>
        </div>
      </div>

      <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
        <table className="w-full text-xs border-collapse">
          <thead>
            <tr className="bg-slate-800 text-white text-[11px]">
              <th className="px-2 py-2 text-center">#</th>
              <th className="px-2 py-2 text-left">Trans. Type</th>
              <th className="px-2 py-2 text-left">Trans. No.</th>
              <th className="px-2 py-2 text-center">Trans. Date</th>
              <th className="px-2 py-2 text-left">Location / Batch</th>
              <th className="px-2 py-2 text-right">Inward</th>
              <th className="px-2 py-2 text-right">Outward</th>
              <th className="px-2 py-2 text-right">Balance</th>
            </tr>
          </thead>
          <tbody>
            {ledger.rows.length === 0 ? (
              <tr>
                <td colSpan={8} className="px-3 py-6 text-center text-[var(--gvpl-text-meta)]">
                  No store movements found for this item in the selected date range.
                </td>
              </tr>
            ) : (
              ledger.rows.map((r, i) => (
                <tr key={r.id} className="border-t border-[var(--gvpl-border)]">
                  <td className="px-2 py-1.5 text-center font-mono">{i + 1}</td>
                  <td className="px-2 py-1.5 font-medium">{r.transTypeLabel}</td>
                  <td className="px-2 py-1.5 font-mono text-[var(--gvpl-accent)]">{r.docNo}</td>
                  <td className="px-2 py-1.5 text-center font-mono">{r.txnDate}</td>
                  <td className="px-2 py-1.5 text-[var(--gvpl-text-sec)]">{r.location} / <span className="font-mono">{r.heatBatchNo}</span></td>
                  <td className="px-2 py-1.5 text-right font-mono text-emerald-600">{r.inward > 0 ? `+${r.inward}` : '-'}</td>
                  <td className="px-2 py-1.5 text-right font-mono text-rose-600">{r.outward > 0 ? `-${r.outward}` : '-'}</td>
                  <td className="px-2 py-1.5 text-right font-mono font-bold">{r.balance}</td>
                </tr>
              ))
            )}
            <tr className="border-t-2 border-[var(--gvpl-border)] bg-[var(--gvpl-header)] font-bold">
              <td colSpan={5} className="px-3 py-2 text-right">Cl. Stock Totals</td>
              <td className="px-2 py-2 text-right font-mono text-emerald-600">{ledger.totalInward}</td>
              <td className="px-2 py-2 text-right font-mono text-rose-600">{ledger.totalOutward}</td>
              <td className="px-2 py-2 text-right font-mono">{ledger.closingStock}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </Modal>
  );
};

// ---------------- 3. STORE PURCHASE REQUEST MODAL (WRITES DIRECTLY TO PURCHASE INDENT!) ----------------
export const StorePurchaseRequestModal: React.FC<{
  open: boolean;
  onClose: () => void;
}> = ({ open, onClose }) => {
  const { allPurchaseDocs, items, financialYear, currentMember, user, saveRecord, notify } = useErp();
  const [docNo, setDocNo] = useState('');
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [itemName, setItemName] = useState('');
  const [uom, setUom] = useState('NOS');
  const [qty, setQty] = useState('10');
  const [deliveryDate, setDeliveryDate] = useState(todayIsoDate());
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const reqSessionKey = 'store_purchase_req';

  const buildCleanReqValues = useCallback(() => ({
    docNo: nextPurchaseDocNo(allPurchaseDocs, 'INDENT', financialYear),
    docDate: todayIsoDate(),
    itemName: '',
    uom: 'NOS',
    qty: '10',
    deliveryDate: todayIsoDate(),
    remark: '',
  }), [allPurchaseDocs, financialYear]);

  const applyReqValues = useCallback((v: ReturnType<typeof buildCleanReqValues>) => {
    setDocNo(v.docNo);
    setDocDate(v.docDate);
    setItemName(v.itemName);
    setUom(v.uom);
    setQty(v.qty);
    setDeliveryDate(v.deliveryDate);
    setRemark(v.remark);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === reqSessionKey) return;
    initSessionRef.current = reqSessionKey;
    setError(null);
    const clean = buildCleanReqValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(reqSessionKey);
    if (saved) {
      applyReqValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyReqValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, buildCleanReqValues, applyReqValues]);

  const reqDraftSnapshot = useMemo(
    () => ({ docNo, docDate, itemName, uom, qty, deliveryDate, remark }),
    [docNo, docDate, itemName, uom, qty, deliveryDate, remark]
  );

  useDraftAutoSave({
    open,
    draftKey: reqSessionKey,
    sessionKey: reqSessionKey,
    snapshot: reqDraftSnapshot,
    baselineRef,
  });

  const handleSave = async () => {
    if (saving) return;
    const q = Number(qty);
    const reqErr = validateStorePurchaseRequestInput({
      docNo: docNo.trim(),
      docDate: docDate || '',
      deliveryDate: deliveryDate || '',
      lines: [{ itemName: itemName.trim(), qty: q }],
      existingPurchaseDocs: allPurchaseDocs,
    });
    if (reqErr) {
      setError(reqErr);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const matched = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
      const actor = currentMember?.displayName || user?.displayName || 'Store';
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        null,
        {
          docType: 'INDENT',
          docNo: docNo.trim(),
          docDate: formatDateDmy(docDate || todayIsoDate()),
          deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
          partyName: '',
          gstin: '',
          refNo: 'STORE_REQ',
          refDate: '',
          indentRefNo: '',
          deliveryAddress: '',
          deliveryPincode: '',
          itemName: itemName.trim(),
          uom: uom || matched?.uom || 'NOS',
          orderQty: q,
          receiveQty: 0,
          pendingQty: q,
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
          status: 'PENDING',
          lineItemsText: serializePurchaseLineItems([
            {
              id: 'ln_1',
              itemType: matched?.itemType || 'Raw Material',
              itemName: itemName.trim(),
              hsnCode: matched?.hsnCode || '',
              materialGrade: matched?.materialGrade || '',
              uom: uom || matched?.uom || 'NOS',
              qty: q,
              receiveQty: 0,
              rate: matched?.price || 0,
              discountPercent: 0,
              gstPercent: matched?.gstPercent || 18,
              deliveryDate: deliveryDate ? formatDateDmy(deliveryDate) : '',
              remark: remark.trim(),
            },
          ]),
          remark: remark.trim(),
          createdByName: actor,
          updatedByName: actor,
        },
        'Store Purchase Request',
        docNo.trim()
      );
      notify(`Purchase Request ${docNo} sent live to Purchase → Purchase Indent.`, 'success');
      clearLocalDraft(reqSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create Purchase Request.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title="Add Purchase Request"
      subtitle="Automatically appears in Purchase → Purchase Indent for RFQ / PO conversion"
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Close
          </button>
          <SaveActionButton saving={saving} label="Submit Request" onClick={handleSave} />
        </>
      }
    >
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(reqSessionKey);
          const clean = buildCleanReqValues();
          baselineRef.current = JSON.stringify(clean);
          applyReqValues(clean);
          setDraftRestoredAt(null);
        }}
      />
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Indent No. *" value={docNo} onChange={setDocNo} mono />
        <Field label="Indent Date *" value={docDate} onChange={setDocDate} type="date" />
      </div>
      <SearchableSelect
        label="Item *"
        value={itemName}
        options={items.map((it) => ({
          value: it.itemName,
          label: it.itemName,
          sublabel: [it.itemCode, it.materialGrade, it.category].filter(Boolean).join(' • '),
          badge: `Stock: ${it.stockQty || 0} ${it.uom || 'NOS'}`,
          keywords: `${it.itemCode} ${it.materialGrade} ${it.itemType}`,
        }))}
        onChange={(v) => {
          setItemName(v);
          const m = items.find((i) => i.itemName.toLowerCase() === v.trim().toLowerCase());
          if (m?.uom) setUom(m.uom);
        }}
        placeholder="Search Item Master..."
        searchPlaceholder="Search item name, code, or grade..."
        allowCustom
        addNewLabel="+ Add Item in Item Master"
        onAddNew={(query) =>
          setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'RAW_MATERIAL' })
        }
      />
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Qty *" value={qty} onChange={setQty} type="number" />
        <SelectField label="Unit" value={uom} options={[...PURCHASE_UOM_OPTIONS]} onChange={setUom} />
        <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
      </div>
      <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue) => {
          setItemName(createdValue);
          const m = items.find((i) => i.itemName.toLowerCase() === createdValue.trim().toLowerCase());
          if (m?.uom) setUom(m.uom);
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 4. STOCK VERIFICATION MODAL ----------------
export const StockVerifyModal: React.FC<{
  item: ItemRecord | null;
  onClose: () => void;
}> = ({ item, onClose }) => {
  const { allStoreTxns, financialYear, isAdmin, saveRecord, notify } = useErp();
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [physicalQty, setPhysicalQty] = useState('0');
  const [rack, setRack] = useState('RM A-1');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!item) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === item.id) return;
    initSessionRef.current = item.id;
    setTxnDate(todayIsoDate());
    setPhysicalQty(String(item.stockQty || 0));
    setRack('RM A-1');
    setRemark('');
    setError(null);
  }, [item]);

  if (!item) return null;

  const phys = Number(physicalQty);
  const safePhys = Number.isFinite(phys) ? phys : 0;
  const variance = roundStoreQty(safePhys - (item.stockQty || 0));

  const handleSave = async () => {
    if (saving) return;
    const docNo = nextStoreDocNo(allStoreTxns, 'STOCK_VERIFICATION', financialYear);
    const vErr = validateStockVerificationInput({
      docNo,
      txnDate: txnDate || '',
      itemName: item.itemName,
      physicalQty: phys,
      existingTxns: allStoreTxns,
    });
    if (vErr) {
      setError(vErr);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        null,
        {
          txnType: 'STOCK_VERIFICATION',
          docNo,
          txnDate: formatDateDmy(txnDate || todayIsoDate()),
          grnType: '',
          partyName: '',
          poNo: '',
          prcNo: '',
          challanInvNo: '',
          challanInvDate: '',
          itemName: item.itemName,
          itemCategory: item.itemType,
          uom: item.uom || 'NOS',
          location: 'Main Store',
          rack: rack.trim() || 'RM A-1',
          heatBatchNo: 'VERIFY',
          qty: roundStoreQty(phys),
          returnQty: 0,
          acceptedQty: roundStoreQty(phys),
          rejectedQty: 0,
          stockBefore: item.stockQty || 0,
          price: item.price || 0,
          returnable: false,
          finalStore: false,
          issuedTo: '',
          lineItemsText: '',
          status: 'PENDING',
          remark: remark.trim() || `Physical count variance: ${variance >= 0 ? '+' : ''}${variance}`,
        },
        'Stock Verification',
        docNo
      );
      notify(
        `Submitted Verification ${docNo} for ${item.itemName} (Pending Admin Approval).`,
        'success'
      );
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save verification.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(item)}
      onClose={() => !saving && onClose()}
      title="Verify Physical Stock"
      subtitle={item.itemName}
      maxWidthClass="max-w-md"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Submit Verification" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-300">
        {isAdmin
          ? 'Saved as PENDING (awaiting Admin approval). Approve in the Verification History table below to post the stock adjustment.'
          : 'Zero-Trust Stock Control: Physical counts submit as PENDING approval. Admin approves and posts the stock adjustment.'}
      </div>
      <div className="grid grid-cols-2 gap-3 p-3 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-xs">
        <div>
          <div className="text-[var(--gvpl-text-meta)]">Stock Register Qty</div>
          <div className="text-lg font-mono font-bold">{item.stockQty} {item.uom}</div>
        </div>
        <div>
          <div className="text-[var(--gvpl-text-meta)]">Variance</div>
          <div className={`text-lg font-mono font-bold ${variance === 0 ? 'text-emerald-600' : variance > 0 ? 'text-blue-600' : 'text-rose-600'}`}>
            {variance >= 0 ? `+${variance}` : variance} {item.uom}
          </div>
        </div>
      </div>
      <div className="grid grid-cols-3 gap-2.5">
        <Field label="Date *" value={txnDate} onChange={setTxnDate} type="date" />
        <Field label="Physical Qty *" value={physicalQty} onChange={setPhysicalQty} type="number" />
        <Field label="Rack / Location" value={rack} onChange={setRack} />
      </div>
      <TextAreaField label="Verification Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 5. MANUAL REJECTION MODAL ----------------
export const ManualRejectionModal: React.FC<{ open: boolean; onClose: () => void }> = ({ open, onClose }) => {
  const { allStoreTxns, items, financialYear, saveRecord, syncItemOperationalCounters, notify } = useErp();
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [qrInput, setQrInput] = useState('');
  const [camOpen, setCamOpen] = useState(false);
  const [itemName, setItemName] = useState('');
  const [remark, setRemark] = useState('');
  const [rejQtyMap, setRejQtyMap] = useState<Record<string, string>>({});
  const [manualRej, setManualRej] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === 'open') return;
    initSessionRef.current = 'open';
    setTxnDate(todayIsoDate());
    setQrInput('');
    setItemName('');
    setRemark('');
    setRejQtyMap({});
    setManualRej('');
    setError(null);
  }, [open]);

  const batches = useMemo(() => computeBatchStockForItem(itemName, allStoreTxns, items), [itemName, allStoreTxns, items]);

  const applyQrForRejection = (raw: string) => {
    setQrInput(raw);
    const parsed = parseStoreQrPayload(raw);
    if (!parsed) return;
    const matchedGrn = allStoreTxns.find(
      (t) =>
        (t.txnType === 'GRN' || t.txnType === 'OPENING_STOCK') &&
        ((parsed.docNo && t.docNo.toLowerCase() === parsed.docNo.toLowerCase()) ||
          (parsed.heatBatchNo && t.heatBatchNo.toLowerCase() === parsed.heatBatchNo.toLowerCase()))
    );
    const matchedItemObj = items.find(
      (it) =>
        (parsed.itemName && it.itemName.toLowerCase() === parsed.itemName.toLowerCase()) ||
        (parsed.docNo && it.itemCode.toLowerCase() === parsed.docNo.toLowerCase())
    );
    const resolvedItem = matchedGrn?.itemName || matchedItemObj?.itemName || parsed.itemName;
    if (resolvedItem) {
      setItemName(resolvedItem);
      const batchCode = matchedGrn?.heatBatchNo || parsed.heatBatchNo;
      const bList = computeBatchStockForItem(resolvedItem, allStoreTxns, items);
      const matchB =
        (batchCode && bList.find((b) => b.heatBatchNo.toLowerCase() === batchCode.toLowerCase())) ||
        (parsed.rack && bList.find((b) => b.rack.toLowerCase() === parsed.rack.toLowerCase()));
      if (matchB) {
        const avail = Math.max(0, Number(matchB.stockQty) || 0);
        setRejQtyMap({ [matchB.key]: String(parsed.qty > 0 ? Math.min(parsed.qty, avail > 0 ? avail : parsed.qty) : 1) });
      }
      notify(`QR matched: ${resolvedItem}${batchCode ? ` (${batchCode})` : ''}`, 'success');
    } else {
      notify('QR scanned, but no matching Store Batch or Item was found.', 'info');
    }
  };

  const handleSave = async () => {
    if (saving) return;
    if (parseStrictStoreDateMillis(txnDate) === null) {
      setError('Valid Rejection Date is required.');
      return;
    }
    if (!itemName.trim()) {
      setError('Select an Item.');
      return;
    }
    const entries: Array<{ location: string; rack: string; heatBatchNo: string; qty: number }> = [];
    for (const b of batches) {
      const raw = rejQtyMap[b.key];
      if (raw !== undefined && raw.trim() !== '') {
        const q = Number(raw);
        if (!Number.isFinite(q) || q < 0) {
          setError(`Rejection Qty for batch ${b.heatBatchNo || b.rack} cannot be negative.`);
          return;
        }
        if (q > 0) entries.push({ location: b.location, rack: b.rack, heatBatchNo: b.heatBatchNo, qty: q });
      }
    }
    if (entries.length === 0 && manualRej.trim() !== '') {
      const mq = Number(manualRej);
      if (!Number.isFinite(mq) || mq < 0) {
        setError('Rejection Qty cannot be negative.');
        return;
      }
      if (mq > 0) {
        entries.push({ location: 'Raw Material Area', rack: 'RM A-1', heatBatchNo: 'GENERAL', qty: mq });
      }
    }
    const stockErr = validateStoreStockIssue({
      txnType: 'MANUAL_REJECTION',
      entries: entries.map((e) => ({
        itemName: itemName.trim(),
        qty: e.qty,
        location: e.location,
        rack: e.rack,
        heatBatchNo: e.heatBatchNo,
      })),
      items,
      storeTxns: allStoreTxns,
    });
    if (stockErr) {
      setError(stockErr);
      return;
    }
    const baseDocNo = nextStoreDocNo(allStoreTxns, 'MANUAL_REJECTION', financialYear);
    for (let i = 0; i < entries.length; i++) {
      const docNoCheck = entries.length === 1 ? baseDocNo : `${baseDocNo}-${i + 1}`;
      if (findDuplicateStoreDocNo(docNoCheck, 'MANUAL_REJECTION', allStoreTxns)) {
        setError(`Rejection Doc No. "${docNoCheck}" already exists.`);
        return;
      }
    }
    setError(null);
    setSaving(true);
    try {
      const match = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
      const dateStr = formatDateDmy(txnDate || todayIsoDate());
      const createdRejections: StoreTxnRecord[] = [];
      for (let i = 0; i < entries.length; i++) {
        const e = entries[i];
        const docNo = entries.length === 1 ? baseDocNo : `${baseDocNo}-${i + 1}`;
        const payload = {
          txnType: 'MANUAL_REJECTION' as const,
          docNo,
          txnDate: dateStr,
          grnType: '',
          partyName: '',
          poNo: '',
          prcNo: '',
          challanInvNo: '',
          challanInvDate: '',
          itemName: itemName.trim(),
          itemCategory: match?.itemType || 'RAW_MATERIAL',
          uom: match?.uom || 'NOS',
          location: e.location,
          rack: e.rack,
          heatBatchNo: e.heatBatchNo,
          qty: e.qty,
          returnQty: 0,
          acceptedQty: 0,
          rejectedQty: e.qty,
          stockBefore: match?.stockQty || 0,
          price: match?.price || 0,
          returnable: false,
          finalStore: false,
          issuedTo: '',
          lineItemsText: '',
          status: 'REJECTED',
          remark: remark.trim(),
        };
        const savedId = await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          payload,
          'Manual Rejection',
          docNo
        );
        createdRejections.push({
          id: savedId || `rej_${Date.now()}_${i}`,
          memberUids: [],
          createdBy: '',
          ...payload,
        });
      }
      await syncItemOperationalCounters({
        storeTxns: [...createdRejections, ...allStoreTxns],
        reconcileStockItemNames: [itemName.trim()],
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to log rejection.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title="Add Manual Rejection"
        subtitle="Scan QR or select Item & Location/Batch rows to deduct scrapped stock"
        maxWidthClass="max-w-2xl"
        footer={
          <>
            <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Close
            </button>
            <SaveActionButton saving={saving} label="Save Rejection" onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={error} />
        <div className="p-2 rounded-lg border border-dashed border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)]/30 flex flex-wrap items-center gap-2">
          <QrCode className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
          <input
            type="text"
            value={qrInput}
            onChange={(e) => setQrInput(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && applyQrForRejection(qrInput)}
            placeholder="Scan QR / Paste batch tag payload..."
            className="flex-1 min-w-[160px] bg-transparent text-xs font-mono text-[var(--gvpl-text)] focus:outline-none"
          />
          <button
            type="button"
            onClick={() => applyQrForRejection(qrInput)}
            className="px-2.5 py-1 text-[11px] font-semibold rounded bg-[var(--gvpl-accent)] text-white"
          >
            Lookup
          </button>
          <button
            type="button"
            onClick={() => setCamOpen(true)}
            className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)]"
          >
            <Camera className="w-3.5 h-3.5" /> Scan QR
          </button>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
          <div className="sm:col-span-2">
            <SearchableSelect
              label="Item *"
              value={itemName}
              options={items.map((it) => ({
                value: it.itemName,
                label: it.itemName,
                sublabel: [it.itemCode, it.materialGrade].filter(Boolean).join(' • '),
                badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
              }))}
              onChange={(v) => {
                setItemName(v);
                setRejQtyMap({});
              }}
              placeholder="Search & select Item..."
              allowCustom
              addNewLabel="+ Add Item in Item Master"
              onAddNew={(query) =>
                setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'RAW_MATERIAL' })
              }
            />
          </div>
          <Field label="Trans. Date *" value={txnDate} onChange={setTxnDate} type="date" />
        </div>
        <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
          <table className="w-full text-xs border-collapse">
            <thead>
              <tr className="bg-slate-800 text-white text-[11px]">
                <th className="px-3 py-2 text-left">Location / Rack</th>
                <th className="px-3 py-2 text-left">Batch No.</th>
                <th className="px-3 py-2 text-right">Stock Qty.</th>
                <th className="px-3 py-2 text-right w-28">Rej. Qty.</th>
              </tr>
            </thead>
            <tbody>
              {batches.length === 0 ? (
                <tr className="border-t border-[var(--gvpl-border)]">
                  <td className="px-3 py-2">RM A-1 (Main Store)</td>
                  <td className="px-3 py-2 font-mono">GENERAL</td>
                  <td className="px-3 py-2 text-right font-mono">0</td>
                  <td className="px-2 py-1">
                    <input
                      type="number"
                      value={manualRej}
                      onChange={(e) => setManualRej(e.target.value)}
                      placeholder="0"
                      className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                </tr>
              ) : (
                batches.map((b) => (
                  <tr key={b.key} className="border-t border-[var(--gvpl-border)]">
                    <td className="px-3 py-1.5">{b.rack} ({b.location})</td>
                    <td className="px-3 py-1.5 font-mono">{b.heatBatchNo}</td>
                    <td className="px-3 py-1.5 text-right font-mono font-semibold text-emerald-600">{b.stockQty}</td>
                    <td className="px-2 py-1">
                      <input
                        type="number"
                        value={rejQtyMap[b.key] || ''}
                        placeholder="0"
                        onChange={(e) => setRejQtyMap((p) => ({ ...p, [b.key]: e.target.value }))}
                        className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      />
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
        <TextAreaField label="Rejection Reason / Remark" value={remark} onChange={setRemark} rows={2} />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue) => {
          setItemName(createdValue);
          setQuickAddTarget(null);
        }}
      />
      <WebQrCameraScannerModal
        open={camOpen}
        onClose={() => setCamOpen(false)}
        onDecoded={(decoded) => applyQrForRejection(decoded)}
        title="Scan QR Tag for Rejection"
      />
    </>
  );
};

// ---------------- 6. OPENING STOCK MODAL ----------------
export const OpeningStockModal: React.FC<{
  open: boolean;
  editing?: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ open, editing = null, onClose }) => {
  const { allStoreTxns, items, financialYear, isAdmin, saveRecord, syncItemOperationalCounters, navigateToMasterCreator, notify } = useErp();
  const [docNo, setDocNo] = useState('');
  const [itemName, setItemName] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [rack, setRack] = useState('RM A-1');
  const [location, setLocation] = useState('Raw Material Area');
  const [batchNo, setBatchNo] = useState('');
  const [qty, setQty] = useState('0');
  const [price, setPrice] = useState('0');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);

  const locationOptions = useMemo(() => {
    const locs = allStoreTxns.filter((t) => t.txnType === 'STORE_LOCATION');
    if (locs.length === 0) {
      return [
        { value: 'RM A-1', label: 'RM A-1 (Raw Material Area)', sublabel: 'Raw Material Area' },
        { value: 'MS-A1', label: 'MS-A1 (General Store)', sublabel: 'General Store' },
      ];
    }
    return locs.map((l) => ({ value: l.rack || l.location, label: `${l.rack || l.itemName} (${l.location})`, sublabel: l.location }));
  }, [allStoreTxns]);

  const initSessionRef = useRef<string | null>(null);
  const sessionKey = `open:${editing?.id || 'new'}`;

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === sessionKey) return;
    initSessionRef.current = sessionKey;
    if (editing) {
      setDocNo(editing.docNo || '');
      setItemName(editing.itemName || '');
      setTxnDate(toIsoInputDate(editing.txnDate || '') || todayIsoDate());
      setRack(editing.rack || 'RM A-1');
      setLocation(editing.location || 'Raw Material Area');
      setBatchNo(editing.heatBatchNo || '');
      setQty(String(editing.qty ?? 0));
      setPrice(String(editing.price ?? 0));
    } else {
      setDocNo('');
      setItemName('');
      setTxnDate(todayIsoDate());
      setRack('RM A-1');
      setLocation('Raw Material Area');
      setBatchNo('');
      setQty('0');
      setPrice('0');
    }
    setError(null);
  }, [open, editing, sessionKey]);

  const handleSave = async () => {
    if (saving) return;
    const effectiveDocNo = (editing ? docNo.trim() || editing.docNo : nextStoreDocNo(allStoreTxns, 'OPENING_STOCK', financialYear)).trim();
    const q = Number(qty);
    const unitPrice = Number(price || 0);
    const openErr = validateOpeningStockInput({
      docNo: effectiveDocNo,
      txnDate: txnDate || '',
      itemName: itemName.trim(),
      qty: q,
      price: unitPrice,
      existingTxns: allStoreTxns,
      excludeId: editing?.id || '',
      isAdmin,
    });
    if (openErr) {
      setError(openErr);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const match = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
      const payload = {
        txnType: 'OPENING_STOCK' as const,
        docNo: effectiveDocNo,
        txnDate: formatDateDmy(txnDate || todayIsoDate()),
        grnType: '',
        partyName: '',
        poNo: '',
        prcNo: '',
        challanInvNo: '',
        challanInvDate: '',
        itemName: itemName.trim(),
        itemCategory: match?.itemType || 'RAW_MATERIAL',
        uom: match?.uom || 'NOS',
        location,
        rack: rack.trim(),
        heatBatchNo: batchNo.trim() || `OP-${effectiveDocNo}`,
        qty: roundStoreQty(q),
        returnQty: 0,
        acceptedQty: roundStoreQty(q),
        rejectedQty: 0,
        stockBefore: editing ? editing.stockBefore || 0 : match?.stockQty || 0,
        price: unitPrice > 0 ? unitPrice : match?.price || 0,
        returnable: false,
        finalStore: false,
        issuedTo: '',
        lineItemsText: '',
        status: 'COMPLETED',
        remark: editing?.remark || 'Opening Stock Entry',
      };
      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        editing?.id || null,
        payload,
        'Opening Stock',
        effectiveDocNo
      );
      const savedTxn: StoreTxnRecord = {
        id: editing?.id || savedId || `op_${Date.now()}`,
        memberUids: editing?.memberUids || [],
        createdBy: editing?.createdBy || '',
        ...payload,
      };
      const nextTxns = editing
        ? allStoreTxns.map((t) => (t.id === editing.id ? savedTxn : t))
        : [savedTxn, ...allStoreTxns];
      const reconcileNames = Array.from(
        new Set([itemName.trim(), editing?.itemName?.trim() || ''].filter(Boolean))
      );
      await syncItemOperationalCounters({
        storeTxns: nextTxns,
        reconcileStockItemNames: reconcileNames,
      });
      notify(
        editing
          ? `Opening Stock ${effectiveDocNo} updated (${q} ${payload.uom}).`
          : `Opening Stock ${effectiveDocNo} added (+${q} ${payload.uom}).`,
        'success'
      );
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save opening stock.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={editing ? `Edit Opening Stock — ${editing.docNo}` : 'Add Opening Stock'}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Close
          </button>
          <SaveActionButton saving={saving} label={editing ? 'Update Opening Stock' : 'Save Opening Stock'} onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />
      <SearchableSelect
        label="Item Name *"
        value={itemName}
        options={items.map((it) => ({
          value: it.itemName,
          label: it.itemName,
          sublabel: [it.itemCode, it.materialGrade].filter(Boolean).join(' • '),
          badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
        }))}
        onChange={(v) => {
          setItemName(v);
          const m = items.find((i) => i.itemName.toLowerCase() === v.trim().toLowerCase());
          if (m && m.price > 0) setPrice(String(m.price));
        }}
        placeholder="Search & select Item..."
        allowCustom
        addNewLabel="+ Add Item in Item Master"
        onAddNew={(query) =>
          setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'RAW_MATERIAL' })
        }
      />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Date *" value={txnDate} onChange={setTxnDate} type="date" />
        <SearchableSelect
          label="Location / Rack *"
          value={rack}
          options={locationOptions}
          onChange={(v, opt) => {
            setRack(v);
            if (opt?.sublabel) setLocation(opt.sublabel);
          }}
          allowCustom
          addNewLabel="+ Add Store Location"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Opening Stock', 'STORE', 'STORE_LOCATION');
          }}
        />
        <Field label="Batch No. *" value={batchNo} onChange={setBatchNo} placeholder="OP-001" mono />
        <Field label="Qty *" value={qty} onChange={setQty} type="number" />
        <Field label="Unit Rate (INR)" value={price} onChange={setPrice} type="number" />
      </div>
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue) => {
          setItemName(createdValue);
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 7. MULTI-ITEM OUT CHALLAN MODAL (WITH LOCATION/BATCH TABLE + QR SCAN) ----------------
export const OutChallanModal: React.FC<{
  open: boolean;
  editing: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ open, editing, onClose }) => {
  const { allStoreTxns, parties, items, financialYear, saveRecord, syncItemOperationalCounters, notify } = useErp();
  const [docNo, setDocNo] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [partyName, setPartyName] = useState('');
  const [remark, setRemark] = useState('');
  const [lines, setLines] = useState<StoreLineItem[]>([]);
  const [lnItem, setLnItem] = useState('');
  const [lnQty, setLnQty] = useState('1');
  const [lnRet, setLnRet] = useState('Yes');
  const [lnRemark, setLnRemark] = useState('');
  const [batchQtyMap, setBatchQtyMap] = useState<Record<string, string>>({});
  const [qrInput, setQrInput] = useState('');
  const [camOpen, setCamOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const outSessionKey = `store_out_challan:${editing?.id || 'new'}`;

  const buildCleanOutValues = useCallback(() => {
    if (editing) {
      return {
        docNo: editing.docNo,
        txnDate: toIsoInputDate(editing.txnDate) || todayIsoDate(),
        partyName: editing.partyName || '',
        remark: editing.remark || '',
        lines: parseStoreLineItems(editing),
      };
    }
    return {
      docNo: nextStoreDocNo(allStoreTxns, 'OUT_CHALLAN', financialYear),
      txnDate: todayIsoDate(),
      partyName: '',
      remark: '',
      lines: [] as StoreLineItem[],
    };
  }, [editing, allStoreTxns, financialYear]);

  const applyOutValues = useCallback((v: ReturnType<typeof buildCleanOutValues>) => {
    setDocNo(v.docNo);
    setTxnDate(v.txnDate);
    setPartyName(v.partyName);
    setRemark(v.remark);
    setLines(v.lines);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === outSessionKey) return;
    initSessionRef.current = outSessionKey;
    setError(null);
    setLnItem('');
    setLnQty('1');
    setLnRet('Yes');
    setLnRemark('');
    setBatchQtyMap({});
    setQrInput('');
    const clean = buildCleanOutValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(outSessionKey);
    if (saved) {
      applyOutValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyOutValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, outSessionKey, buildCleanOutValues, applyOutValues]);

  const outDraftSnapshot = useMemo(
    () => ({ docNo, txnDate, partyName, remark, lines }),
    [docNo, txnDate, partyName, remark, lines]
  );

  useDraftAutoSave({
    open,
    draftKey: outSessionKey,
    sessionKey: outSessionKey,
    snapshot: outDraftSnapshot,
    baselineRef,
  });

  const lnBatches = useMemo(
    () => computeBatchStockForItem(lnItem, allStoreTxns, items),
    [lnItem, allStoreTxns, items]
  );

  const applyQrForOutChallan = (raw: string) => {
    setQrInput(raw);
    const parsed = parseStoreQrPayload(raw);
    if (!parsed) return;
    const matchedGrn = allStoreTxns.find(
      (t) =>
        (t.txnType === 'GRN' || t.txnType === 'OPENING_STOCK') &&
        ((parsed.docNo && t.docNo.toLowerCase() === parsed.docNo.toLowerCase()) ||
          (parsed.heatBatchNo && t.heatBatchNo.toLowerCase() === parsed.heatBatchNo.toLowerCase()))
    );
    const matchedItemObj = items.find(
      (it) =>
        (parsed.itemName && it.itemName.toLowerCase() === parsed.itemName.toLowerCase()) ||
        (parsed.docNo && it.itemCode.toLowerCase() === parsed.docNo.toLowerCase())
    );
    const resolvedItem = matchedGrn?.itemName || matchedItemObj?.itemName || parsed.itemName;
    if (resolvedItem) {
      setLnItem(resolvedItem);
      const batchCode = matchedGrn?.heatBatchNo || parsed.heatBatchNo;
      const bList = computeBatchStockForItem(resolvedItem, allStoreTxns, items);
      const matchB =
        (batchCode && bList.find((b) => b.heatBatchNo.toLowerCase() === batchCode.toLowerCase())) ||
        (parsed.rack && bList.find((b) => b.rack.toLowerCase() === parsed.rack.toLowerCase()));
      if (matchB) {
        const avail = Math.max(0, Number(matchB.stockQty) || 0);
        const chosenQ = parsed.qty > 0 ? Math.min(parsed.qty, avail > 0 ? avail : parsed.qty) : 1;
        setBatchQtyMap({ [matchB.key]: String(chosenQ) });
        setLnQty(String(chosenQ));
      }
      notify(`QR matched: ${resolvedItem}${batchCode ? ` (${batchCode})` : ''}`, 'success');
    } else {
      notify('QR scanned, but no matching Item or Store Batch was found.', 'info');
    }
  };

  const addLine = () => {
    if (!lnItem.trim()) {
      setError('Select an Item first.');
      return;
    }
    const match = items.find((i) => i.itemName.toLowerCase() === lnItem.trim().toLowerCase());
    for (const b of lnBatches) {
      const raw = batchQtyMap[b.key];
      if (raw !== undefined && raw.trim() !== '' && Number(raw) < 0) {
        setError(`Dispatch Qty for batch ${b.heatBatchNo || b.rack} cannot be negative.`);
        return;
      }
    }
    const batchAllocated = lnBatches
      .map((b) => ({ batch: b, qty: Number(batchQtyMap[b.key] || 0) }))
      .filter((x) => x.qty > 0);

    let newLines: StoreLineItem[] = [];
    if (batchAllocated.length > 0) {
      newLines = batchAllocated.map((x, idx) => ({
        id: `och_${Date.now()}_${lines.length + idx + 1}`,
        itemName: lnItem.trim(),
        itemCategory: match?.itemType || 'RAW_MATERIAL',
        uom: match?.uom || 'NOS',
        qty: x.qty,
        price: match?.price || 0,
        heatBatchNo: x.batch.heatBatchNo,
        location: x.batch.location,
        rack: x.batch.rack,
        returnable: lnRet === 'Yes',
        remark: lnRemark.trim(),
      }));
    } else {
      const qVal = Number(lnQty);
      if (!Number.isFinite(qVal) || qVal <= 0) {
        setError('Enter Batch Qty or Item Qty > 0.');
        return;
      }
      const topBatch = lnBatches[0];
      newLines = [
        {
          id: `och_${Date.now()}_${lines.length + 1}`,
          itemName: lnItem.trim(),
          itemCategory: match?.itemType || 'RAW_MATERIAL',
          uom: match?.uom || 'NOS',
          qty: qVal,
          price: match?.price || 0,
          heatBatchNo: topBatch?.heatBatchNo || '',
          location: topBatch?.location || 'Main Store',
          rack: topBatch?.rack || 'RM A-1',
          returnable: lnRet === 'Yes',
          remark: lnRemark.trim(),
        },
      ];
    }
    const candidateLines = [...lines, ...newLines];
    const stockErr = validateStoreStockIssue({
      txnType: 'OUT_CHALLAN',
      entries: candidateLines.map((l) => ({
        itemName: l.itemName,
        qty: Number(l.qty) || 0,
        location: l.location,
        rack: l.rack,
        heatBatchNo: l.heatBatchNo,
      })),
      items,
      storeTxns: allStoreTxns,
      excludeTxnId: editing?.id || '',
    });
    if (stockErr) {
      setError(stockErr);
      return;
    }
    setLines(candidateLines);
    setLnItem('');
    setLnQty('1');
    setLnRemark('');
    setBatchQtyMap({});
    setError(null);
  };

  const handleSave = async () => {
    if (saving) return;
    if (!docNo.trim()) {
      setError('Challan No. is required.');
      return;
    }
    if (findDuplicateStoreDocNo(docNo, 'OUT_CHALLAN', allStoreTxns, editing?.id || '')) {
      setError(`Out Challan No. "${docNo.trim()}" already exists.`);
      return;
    }
    if (parseStrictStoreDateMillis(txnDate) === null) {
      setError('Valid Challan Date is required.');
      return;
    }
    if (!partyName.trim() || lines.length === 0) {
      setError('Party Name and at least one item are required.');
      return;
    }
    const stockErr = validateStoreStockIssue({
      txnType: 'OUT_CHALLAN',
      entries: lines.map((l) => ({
        itemName: l.itemName,
        qty: Number(l.qty) || 0,
        location: l.location,
        rack: l.rack,
        heatBatchNo: l.heatBatchNo,
      })),
      items,
      storeTxns: allStoreTxns,
      excludeTxnId: editing?.id || '',
    });
    if (stockErr) {
      setError(stockErr);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const first = lines[0];
      const totalQty = Number(lines.reduce((s, l) => s + (Number(l.qty) || 0), 0).toFixed(3));
      const anyReturnable = lines.some((l) => l.returnable);
      const prevRet = Number(editing?.returnQty || 0);
      const nextStatus = anyReturnable
        ? prevRet >= totalQty - 0.001
          ? 'COMPLETED'
          : 'PENDING_RETURN'
        : 'ISSUED';
      const payload = {
        txnType: 'OUT_CHALLAN' as const,
        docNo: docNo.trim(),
        txnDate: formatDateDmy(txnDate || todayIsoDate()),
        grnType: '',
        partyName: partyName.trim(),
        poNo: '',
        prcNo: '',
        challanInvNo: '',
        challanInvDate: '',
        itemName: lines.length === 1 ? first.itemName : `${first.itemName} (+${lines.length - 1} more)`,
        itemCategory: first.itemCategory || 'RAW_MATERIAL',
        uom: first.uom || 'NOS',
        location: first.location || 'Main Store',
        rack: first.rack || 'RM A-1',
        heatBatchNo: first.heatBatchNo || '',
        qty: totalQty,
        returnQty: prevRet,
        acceptedQty: 0,
        rejectedQty: 0,
        stockBefore: 0,
        price: first.price || 0,
        returnable: anyReturnable,
        finalStore: false,
        issuedTo: partyName.trim(),
        lineItemsText: serializeStoreLineItems(lines),
        status: nextStatus,
        remark: remark.trim(),
      };
      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        editing?.id || null,
        payload,
        'Out Challan',
        docNo.trim()
      );
      const savedTxn: StoreTxnRecord = {
        id: savedId || editing?.id || `och_${Date.now()}`,
        memberUids: editing?.memberUids || [],
        createdBy: editing?.createdBy || '',
        ...payload,
      };
      const nextStoreTxns = editing
        ? allStoreTxns.map((t) => (t.id === savedTxn.id ? { ...t, ...savedTxn } : t))
        : [savedTxn, ...allStoreTxns];
      const affectedItems = Array.from(
        new Set(
          [
            ...(editing ? parseStoreLineItems(editing).map((l) => l.itemName) : []),
            ...(editing?.itemName ? [editing.itemName] : []),
            ...lines.map((l) => l.itemName),
          ]
            .map((s) => s.trim())
            .filter(Boolean)
        )
      );
      await syncItemOperationalCounters({
        storeTxns: nextStoreTxns,
        reconcileStockItemNames: affectedItems,
      });
      clearLocalDraft(outSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save Out Challan.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={editing ? `Edit Out Challan — ${editing.docNo}` : 'Add Out Challan'}
        subtitle="Select exact Location / Batch stock rows or scan QR tag for vendor jobwork dispatch"
        maxWidthClass="max-w-4xl"
        footer={
          <>
            <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Save Out Challan" onClick={handleSave} />
          </>
        }
      >
        <DraftRestoredBanner
          restoredAt={draftRestoredAt}
          onDiscard={() => {
            clearLocalDraft(outSessionKey);
            const clean = buildCleanOutValues();
            baselineRef.current = JSON.stringify(clean);
            applyOutValues(clean);
            setDraftRestoredAt(null);
          }}
        />
        <InlineFormError message={error} />
        <div className="p-2 rounded-lg border border-dashed border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)]/30 flex flex-wrap items-center gap-2">
          <QrCode className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
          <input
            type="text"
            value={qrInput}
            onChange={(e) => setQrInput(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && applyQrForOutChallan(qrInput)}
            placeholder="Scan QR / Paste GVPL|GI/26-27/1|... to auto-fill Item & Batch..."
            className="flex-1 min-w-[180px] bg-transparent text-xs font-mono text-[var(--gvpl-text)] focus:outline-none"
          />
          <button
            type="button"
            onClick={() => applyQrForOutChallan(qrInput)}
            className="px-2.5 py-1 text-[11px] font-semibold rounded bg-[var(--gvpl-accent)] text-white"
          >
            Lookup QR
          </button>
          <button
            type="button"
            onClick={() => setCamOpen(true)}
            className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)]"
          >
            <Camera className="w-3.5 h-3.5" /> Scan QR
          </button>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Field label="Challan No. *" value={docNo} onChange={setDocNo} mono />
          <Field label="Challan Date *" value={txnDate} onChange={setTxnDate} type="date" />
          <SearchableSelect
            label="Party Name *"
            value={partyName}
            options={parties.map((p) => ({
              value: p.companyName,
              label: p.companyName,
              sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
              badge: p.partyType,
            }))}
            onChange={setPartyName}
            placeholder="Search party..."
            allowCustom
            addNewLabel="+ Add Party / Vendor"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'VENDOR' })
            }
          />
        </div>

        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/60 space-y-2.5">
          <div className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-end">
            <div className="sm:col-span-5">
              <SearchableSelect
                label="Item Name *"
                value={lnItem}
                options={items.map((it) => ({
                  value: it.itemName,
                  label: it.itemName,
                  sublabel: [it.itemCode, it.materialGrade].filter(Boolean).join(' • '),
                  badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
                }))}
                onChange={(v) => {
                  setLnItem(v);
                  setBatchQtyMap({});
                }}
                placeholder="Search Item Master..."
                allowCustom
                addNewLabel="+ Add Item in Item Master"
                onAddNew={(query) =>
                  setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'RAW_MATERIAL' })
                }
              />
            </div>
            <div className="sm:col-span-2">
              <Field label="Total Qty *" value={lnQty} onChange={setLnQty} type="number" />
            </div>
            <div className="sm:col-span-2">
              <SelectField label="Returnable" value={lnRet} options={['Yes', 'No']} onChange={setLnRet} />
            </div>
            <div className="sm:col-span-2">
              <Field label="Remark" value={lnRemark} onChange={setLnRemark} placeholder="Jobwork" />
            </div>
            <div className="sm:col-span-1">
              <button
                type="button"
                onClick={addLine}
                className="w-full inline-flex items-center justify-center gap-1 px-2 py-2 text-xs font-semibold rounded-md bg-emerald-600 text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Add
              </button>
            </div>
          </div>

          {lnItem.trim() && lnBatches.length > 0 && (
            <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md bg-[var(--gvpl-card)]">
              <table className="w-full text-[11px] border-collapse">
                <thead>
                  <tr className="bg-slate-800 text-white">
                    <th className="px-2.5 py-1.5 text-left">Location / Rack</th>
                    <th className="px-2.5 py-1.5 text-left">Batch / Heat No.</th>
                    <th className="px-2.5 py-1.5 text-right">Avail Qty</th>
                    <th className="px-2.5 py-1.5 text-right w-28">Dispatch Qty</th>
                  </tr>
                </thead>
                <tbody>
                  {lnBatches.map((b) => (
                    <tr key={b.key} className="border-t border-[var(--gvpl-border)]">
                      <td className="px-2.5 py-1">{b.rack} ({b.location})</td>
                      <td className="px-2.5 py-1 font-mono">{b.heatBatchNo}</td>
                      <td className="px-2.5 py-1 text-right font-mono font-semibold text-emerald-600">{b.stockQty}</td>
                      <td className="px-2 py-1">
                        <input
                          type="number"
                          value={batchQtyMap[b.key] || ''}
                          placeholder="0"
                          onChange={(e) => {
                            const nextMap = { ...batchQtyMap, [b.key]: e.target.value };
                            setBatchQtyMap(nextMap);
                            const sum = lnBatches.reduce((s, x) => s + (Number(nextMap[x.key] || 0) || 0), 0);
                            if (sum > 0) setLnQty(String(Number(sum.toFixed(3))));
                          }}
                          className="w-full px-2 py-0.5 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
          <table className="w-full text-xs border-collapse">
            <thead>
              <tr className="bg-slate-800 text-white text-[11px]">
                <th className="px-2 py-2 text-center">#</th>
                <th className="px-2 py-2 text-left">Item Name</th>
                <th className="px-2 py-2 text-left">Rack / Batch</th>
                <th className="px-2 py-2 text-right">Qty.</th>
                <th className="px-2 py-2 text-center">Returnable</th>
                <th className="px-2 py-2 text-left">Remark</th>
                <th className="px-2 py-2 text-center">Action</th>
              </tr>
            </thead>
            <tbody>
              {lines.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                    No items added yet.
                  </td>
                </tr>
              ) : (
                lines.map((l, idx) => (
                  <tr key={l.id} className="border-t border-[var(--gvpl-border)]">
                    <td className="px-2 py-1.5 text-center font-mono">{idx + 1}</td>
                    <td className="px-2 py-1.5 font-semibold">{l.itemName}</td>
                    <td className="px-2 py-1.5 font-mono text-[11px]">
                      {l.rack || l.location || '-'} / {l.heatBatchNo || '-'}
                    </td>
                    <td className="px-2 py-1.5 text-right font-mono">{l.qty}</td>
                    <td className="px-2 py-1.5 text-center">{l.returnable ? 'Yes' : 'No'}</td>
                    <td className="px-2 py-1.5">{l.remark || '-'}</td>
                    <td className="px-2 py-1.5 text-center">
                      <button
                        type="button"
                        onClick={() => setLines((p) => p.filter((_, i) => i !== idx))}
                        className="p-1 rounded bg-rose-500/15 text-rose-600"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
        <Field label="Challan Remark" value={remark} onChange={setRemark} placeholder="Transport / vehicle / return notes" />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'CUSTOMER') {
            setPartyName(createdValue);
          } else if (meta?.targetType === 'SUB_ITEM') {
            setLnItem(createdValue);
            setBatchQtyMap({});
          }
          setQuickAddTarget(null);
        }}
      />
      <WebQrCameraScannerModal
        open={camOpen}
        onClose={() => setCamOpen(false)}
        onDecoded={(decoded) => applyQrForOutChallan(decoded)}
        title="Scan QR Tag for Out Challan"
      />
    </>
  );
};
