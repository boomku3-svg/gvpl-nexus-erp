import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Plus, QrCode, RotateCcw, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import { formatDateDmy, parsePurchaseLineItems, toIsoInputDate } from '../data/purchaseCatalog';
import {
  computeBatchStockForItem,
  GRN_TYPES,
  nextStoreDocNo,
  parseStoreLineItems,
  parseStoreQrPayload,
  serializeStoreLineItems,
  type StoreLineItem,
} from '../data/storeCatalog';
import { FIRESTORE_COLLECTIONS, type PrcRecord, type PurchaseDocRecord, type StoreTxnRecord } from '../types/erp';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';

// ---------------- 1. GRN (GATE INWARD) MODAL — DIRECT OR FROM PENDING PO ----------------
export const StoreGrnFormModal: React.FC<{
  open: boolean;
  editing: StoreTxnRecord | null;
  fromPo: PurchaseDocRecord | null;
  onClose: () => void;
}> = ({ open, editing, fromPo, onClose }) => {
  const {
    storeTxns,
    allStoreTxns,
    purchaseDocs,
    parties,
    items,
    financialYear,
    saveRecord,
    syncItemOperationalCounters,
    applyGrnToPurchaseOrder,
    navigateToMasterCreator,
    notify,
  } = useErp();

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);

  const [docNo, setDocNo] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [grnType, setGrnType] = useState('Purchase');
  const [partyName, setPartyName] = useState('');
  const [challanInvNo, setChallanInvNo] = useState('');
  const [challanInvDate, setChallanInvDate] = useState(todayIsoDate());
  const [selectedPoNo, setSelectedPoNo] = useState('');
  const [defaultLocation, setDefaultLocation] = useState('Raw Material Area');
  const [defaultRack, setDefaultRack] = useState('RM A-1');
  const [remark, setRemark] = useState('');
  const [lines, setLines] = useState<StoreLineItem[]>([]);

  // Quick add line inputs (for direct GRN)
  const [lnItem, setLnItem] = useState('');
  const [lnHeat, setLnHeat] = useState('');
  const [lnQty, setLnQty] = useState('1');
  const [lnPrice, setLnPrice] = useState('0');
  const [lnRemark, setLnRemark] = useState('');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const grnSessionKey = `store_grn:${editing?.id || fromPo?.id || 'new'}`;

  const storeLocations = useMemo(() => {
    const locs = allStoreTxns.filter((t) => t.txnType === 'STORE_LOCATION');
    const out = locs.map((l) => ({
      value: l.rack || l.location || l.itemName,
      label: `${l.itemName} — ${l.rack || l.location}`,
      sublabel: l.location,
      badge: l.finalStore ? 'Final' : 'Store',
    }));
    if (out.length === 0) {
      out.push(
        { value: 'RM A-1', label: 'Raw Material — RM A-1', sublabel: 'Raw Material Area', badge: 'Store' },
        { value: 'MS-A1', label: 'Main Store — MS-A1', sublabel: 'General Store', badge: 'Final' }
      );
    }
    return out;
  }, [allStoreTxns]);

  const approvedPos = useMemo(
    () => purchaseDocs.filter((p) => p.docType === 'PO' && (p.status === 'APPROVED' || p.status === 'PENDING')),
    [purchaseDocs]
  );

  const buildCleanGrnValues = useCallback(() => {
    if (editing) {
      return {
        docNo: editing.docNo,
        txnDate: toIsoInputDate(editing.txnDate) || todayIsoDate(),
        grnType: editing.grnType || 'Purchase',
        partyName: editing.partyName || '',
        challanInvNo: editing.challanInvNo || '',
        challanInvDate: toIsoInputDate(editing.challanInvDate || editing.txnDate) || todayIsoDate(),
        selectedPoNo: editing.poNo || '',
        defaultLocation: editing.location || 'Raw Material Area',
        defaultRack: editing.rack || 'RM A-1',
        remark: editing.remark || '',
        lines: parseStoreLineItems(editing),
      };
    }
    if (fromPo) {
      const poLines = parsePurchaseLineItems(fromPo);
      const draft: StoreLineItem[] = poLines
        .map((pl, idx) => {
          const pend = Math.max(0, Number(((pl.qty || 0) - (pl.receiveQty || 0)).toFixed(3)));
          const matched = items.find((i) => i.itemName.toLowerCase() === pl.itemName.trim().toLowerCase());
          return {
            id: `grn_ln_${idx + 1}`,
            poNo: fromPo.docNo,
            itemName: pl.itemName,
            itemCategory: matched?.itemType || pl.itemType || 'RAW_MATERIAL',
            uom: pl.uom || matched?.uom || 'NOS',
            poQty: pl.qty || 0,
            receiveQty: pl.receiveQty || 0,
            pendingQty: pend,
            qty: pend > 0 ? pend : pl.qty || 0,
            price: pl.rate || matched?.price || 0,
            heatBatchNo: '',
            location: 'Raw Material Area',
            rack: 'RM A-1',
            remark: pl.remark || '',
          };
        })
        .filter((l) => l.qty > 0);
      return {
        docNo: nextStoreDocNo(allStoreTxns, 'GRN', financialYear),
        txnDate: todayIsoDate(),
        grnType: 'Purchase',
        partyName: fromPo.partyName || '',
        challanInvNo: '',
        challanInvDate: todayIsoDate(),
        selectedPoNo: fromPo.docNo,
        defaultLocation: 'Raw Material Area',
        defaultRack: 'RM A-1',
        remark: fromPo.remark || '',
        lines: draft,
      };
    }
    return {
      docNo: nextStoreDocNo(allStoreTxns, 'GRN', financialYear),
      txnDate: todayIsoDate(),
      grnType: 'Purchase',
      partyName: '',
      challanInvNo: '',
      challanInvDate: todayIsoDate(),
      selectedPoNo: '',
      defaultLocation: 'Raw Material Area',
      defaultRack: 'RM A-1',
      remark: '',
      lines: [] as StoreLineItem[],
    };
  }, [editing, fromPo, allStoreTxns, financialYear, items]);

  const applyGrnValues = useCallback((v: ReturnType<typeof buildCleanGrnValues>) => {
    setDocNo(v.docNo);
    setTxnDate(v.txnDate);
    setGrnType(v.grnType);
    setPartyName(v.partyName);
    setChallanInvNo(v.challanInvNo);
    setChallanInvDate(v.challanInvDate);
    setSelectedPoNo(v.selectedPoNo);
    setDefaultLocation(v.defaultLocation);
    setDefaultRack(v.defaultRack);
    setRemark(v.remark);
    setLines(v.lines);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === grnSessionKey) return;
    initSessionRef.current = grnSessionKey;
    setError(null);
    setLnItem('');
    setLnHeat('');
    setLnQty('1');
    setLnPrice('0');
    setLnRemark('');
    const clean = buildCleanGrnValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(grnSessionKey);
    if (saved) {
      applyGrnValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyGrnValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, grnSessionKey, buildCleanGrnValues, applyGrnValues]);

  const grnDraftSnapshot = useMemo(
    () => ({
      docNo,
      txnDate,
      grnType,
      partyName,
      challanInvNo,
      challanInvDate,
      selectedPoNo,
      defaultLocation,
      defaultRack,
      remark,
      lines,
    }),
    [
      docNo,
      txnDate,
      grnType,
      partyName,
      challanInvNo,
      challanInvDate,
      selectedPoNo,
      defaultLocation,
      defaultRack,
      remark,
      lines,
    ]
  );

  useDraftAutoSave({
    open,
    draftKey: grnSessionKey,
    sessionKey: grnSessionKey,
    snapshot: grnDraftSnapshot,
    baselineRef,
  });

  const addDirectLine = () => {
    if (!lnItem.trim()) {
      setError('Select or enter an Item Name to add.');
      return;
    }
    const q = Number(lnQty);
    if (!Number.isFinite(q) || q <= 0) {
      setError('Quantity must be greater than 0.');
      return;
    }
    const match = items.find((i) => i.itemName.toLowerCase() === lnItem.trim().toLowerCase());
    setLines((prev) => [
      ...prev,
      {
        id: `grn_ln_${Date.now()}_${prev.length + 1}`,
        poNo: selectedPoNo.trim(),
        itemName: lnItem.trim(),
        itemCategory: match?.itemType || 'RAW_MATERIAL',
        uom: match?.uom || 'NOS',
        qty: q,
        price: Number(lnPrice) || match?.price || 0,
        heatBatchNo: lnHeat.trim() || `B${String(allStoreTxns.length + prev.length + 1).padStart(4, '0')}`,
        location: defaultLocation,
        rack: defaultRack,
        remark: lnRemark.trim(),
      },
    ]);
    setLnItem('');
    setLnHeat('');
    setLnQty('1');
    setLnPrice('0');
    setLnRemark('');
    setError(null);
  };

  const handleSave = async () => {
    if (saving) return;
    if (!docNo.trim()) {
      setError('GRN No. is required.');
      return;
    }
    if (!challanInvNo.trim()) {
      setError('CH / Inv. No. is required.');
      return;
    }
    const activeLines = lines.filter((l) => Number(l.qty) > 0);
    if (activeLines.length === 0) {
      setError('Add at least one item line with GRN Qty > 0.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const first = activeLines[0];
      const totalQty = Number(activeLines.reduce((s, l) => s + (Number(l.qty) || 0), 0).toFixed(3));
      const summaryItem = activeLines.length === 1 ? first.itemName : `${first.itemName} (+${activeLines.length - 1} more)`;
      const payload = {
        txnType: 'GRN' as const,
        docNo: docNo.trim(),
        txnDate: formatDateDmy(txnDate || todayIsoDate()),
        grnType: grnType || 'Purchase',
        partyName: partyName.trim(),
        poNo: selectedPoNo.trim() || first.poNo || '',
        prcNo: '',
        challanInvNo: challanInvNo.trim(),
        challanInvDate: formatDateDmy(challanInvDate || txnDate || todayIsoDate()),
        itemName: summaryItem,
        itemCategory: first.itemCategory || 'RAW_MATERIAL',
        uom: first.uom || 'NOS',
        location: first.location || defaultLocation,
        rack: first.rack || defaultRack,
        heatBatchNo: first.heatBatchNo || '',
        qty: totalQty,
        returnQty: 0,
        acceptedQty: editing ? Number(editing.acceptedQty || 0) : 0,
        rejectedQty: editing ? Number(editing.rejectedQty || 0) : 0,
        stockBefore: 0,
        price: Number(first.price) || 0,
        returnable: false,
        finalStore: false,
        issuedTo: '',
        lineItemsText: serializeStoreLineItems(activeLines),
        status: editing?.status || 'PENDING',
        remark: remark.trim(),
      };

      await saveRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, editing?.id || null, payload, 'Store GRN', docNo.trim());

      // Cross-module automatic sync for new GRN: hold stock in QC Quarantine (do NOT credit usable stock yet),
      // still update linked Purchase Order receiveQty/status and pendingQcQty counters immediately.
      if (!editing) {
        const poTarget = selectedPoNo.trim() || first.poNo || '';
        if (poTarget) {
          await applyGrnToPurchaseOrder(
            poTarget,
            activeLines.map((l) => ({ itemName: l.itemName, qty: Number(l.qty) || 0 }))
          );
        }
        const optimisticGrn: StoreTxnRecord = {
          id: `grn_${Date.now()}`,
          memberUids: [],
          createdBy: '',
          ...payload,
        };
        await syncItemOperationalCounters({ storeTxns: [...allStoreTxns, optimisticGrn] });
        notify(`GRN ${docNo.trim()} logged into Inward QC Quarantine. Stock releases to Store once QC approves.`, 'success');
      }
      clearLocalDraft(grnSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save GRN.';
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
      title={fromPo ? `Gate Inward (GRN) — Against ${fromPo.docNo}` : editing ? `Edit GRN — ${editing.docNo}` : 'Add Gate Inward (GRN)'}
      subtitle="Strict QC Quarantine: Incoming stock is held in Inward QC until approved, while linked PO receipt syncs immediately"
      maxWidthClass="max-w-5xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label={editing ? 'Update GRN' : 'Save GRN to QC Quarantine'} onClick={handleSave} />
        </>
      }
    >
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(grnSessionKey);
          const clean = buildCleanGrnValues();
          baselineRef.current = JSON.stringify(clean);
          applyGrnValues(clean);
          setDraftRestoredAt(null);
        }}
      />
      <InlineFormError message={error} />
      {!editing && (
        <div className="mb-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-300">
          <strong>Strict QC Quarantine Active:</strong> Material received via GRN enters <strong>Pending Inward QC</strong> first and is released into usable Store Stock automatically once Quality Control completes Inward Inspection.
        </div>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <Field label="GRN No. *" value={docNo} onChange={setDocNo} mono />
        <Field label="GRN Date *" value={txnDate} onChange={setTxnDate} type="date" />
        <SelectField label="GRN Type" value={grnType} options={[...GRN_TYPES]} onChange={setGrnType} />
        <SearchableSelect
          label="Party / Supplier Name"
          value={partyName}
          options={parties.map((p) => ({
            value: p.companyName,
            label: p.companyName,
            sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
            badge: p.partyType,
          }))}
          onChange={setPartyName}
          placeholder="Search supplier..."
          searchPlaceholder="Search supplier / vendor..."
          allowCustom
          addNewLabel="+ Add Supplier"
          onAddNew={(query) =>
            setQuickAddTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'SUPPLIER' })
          }
        />
        <Field label="CH / Inv. No. *" value={challanInvNo} onChange={setChallanInvNo} placeholder="e.g. 313 / INV-442" mono />
        <Field label="CH / Inv. Date *" value={challanInvDate} onChange={setChallanInvDate} type="date" />
        <SearchableSelect
          label="Link Purchase Order"
          value={selectedPoNo}
          options={approvedPos.map((po) => ({
            value: po.docNo,
            label: po.docNo,
            sublabel: `${po.partyName} • ${po.itemName}`,
            badge: `Pend: ${po.pendingQty}`,
          }))}
          onChange={(v) => {
            setSelectedPoNo(v);
            const po = approvedPos.find((p) => p.docNo === v);
            if (po && !partyName) setPartyName(po.partyName);
          }}
          placeholder="Optional PO link..."
          searchPlaceholder="Search PO No or supplier..."
          allowCustom
        />
        <SearchableSelect
          label="Default Rack / Location"
          value={defaultRack}
          options={storeLocations}
          onChange={(v, opt) => {
            setDefaultRack(v);
            if (opt?.sublabel) setDefaultLocation(opt.sublabel);
          }}
          placeholder="Select rack..."
          allowCustom
          addNewLabel="+ Add Store Location"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Store GRN', 'STORE', 'STORE_LOCATION');
          }}
        />
      </div>

      {!fromPo && (
        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/60 space-y-2">
          <div className="text-xs font-bold text-[var(--gvpl-text)]">Add Item Line</div>
          <div className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-end">
            <div className="sm:col-span-5">
              <SearchableSelect
                label="Item Name *"
                value={lnItem}
                options={items.map((it) => ({
                  value: it.itemName,
                  label: it.itemName,
                  sublabel: [it.itemCode, it.materialGrade, it.category].filter(Boolean).join(' • '),
                  badge: `${it.stockQty || 0} ${it.uom || 'NOS'}`,
                  keywords: `${it.itemCode} ${it.materialGrade} ${it.itemType}`,
                }))}
                onChange={(v) => {
                  setLnItem(v);
                  const m = items.find((i) => i.itemName.toLowerCase() === v.trim().toLowerCase());
                  if (m && m.price > 0) setLnPrice(String(m.price));
                }}
                placeholder="Search Item Master..."
                searchPlaceholder="Type item name, size, grade, code..."
                allowCustom
                addNewLabel="+ Add Item in Item Master"
                onAddNew={(query) =>
                  setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'RAW_MATERIAL' })
                }
              />
            </div>
            <div className="sm:col-span-2">
              <Field label="Ref./Heat/Batch No." value={lnHeat} onChange={setLnHeat} placeholder="CL002" mono />
            </div>
            <div className="sm:col-span-2">
              <Field label="Qty *" value={lnQty} onChange={setLnQty} type="number" />
            </div>
            <div className="sm:col-span-2">
              <Field label="Price (INR)" value={lnPrice} onChange={setLnPrice} type="number" />
            </div>
            <div className="sm:col-span-1">
              <button
                type="button"
                onClick={addDirectLine}
                className="w-full inline-flex items-center justify-center gap-1 px-2.5 py-2 text-xs font-semibold rounded-md bg-emerald-600 text-white hover:bg-emerald-700"
              >
                <Plus className="w-3.5 h-3.5" /> Add
              </button>
            </div>
          </div>
        </div>
      )}

      <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
        <table className="w-full text-xs border-collapse">
          <thead>
            <tr className="bg-slate-800 text-white text-[11px]">
              <th className="px-2 py-2 text-center">#</th>
              <th className="px-2 py-2 text-left">Item Name</th>
              {fromPo && <th className="px-2 py-2 text-right">PO Qty</th>}
              {fromPo && <th className="px-2 py-2 text-right">Pend Qty</th>}
              <th className="px-2 py-2 text-right w-24">GRN Qty *</th>
              <th className="px-2 py-2 text-right w-24">Price</th>
              <th className="px-2 py-2 text-left w-32">Ref./Heat/Batch</th>
              <th className="px-2 py-2 text-left w-28">Rack</th>
              <th className="px-2 py-2 text-left">Remark</th>
              <th className="px-2 py-2 text-center">Action</th>
            </tr>
          </thead>
          <tbody>
            {lines.length === 0 ? (
              <tr>
                <td colSpan={fromPo ? 10 : 8} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                  No GRN items added yet. Use the searchable Item picker above to add items.
                </td>
              </tr>
            ) : (
              lines.map((ln, idx) => (
                <tr key={ln.id} className="border-t border-[var(--gvpl-border)]">
                  <td className="px-2 py-1.5 text-center font-mono">{idx + 1}</td>
                  <td className="px-2 py-1.5">
                    <div className="font-semibold text-[var(--gvpl-text)]">{ln.itemName}</div>
                    {ln.poNo && <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">PO: {ln.poNo}</div>}
                  </td>
                  {fromPo && <td className="px-2 py-1.5 text-right font-mono">{ln.poQty ?? 0}</td>}
                  {fromPo && <td className="px-2 py-1.5 text-right font-mono text-amber-600">{ln.pendingQty ?? 0}</td>}
                  <td className="px-2 py-1">
                    <input
                      type="number"
                      value={ln.qty}
                      onChange={(e) =>
                        setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, qty: Number(e.target.value) || 0 } : x)))
                      }
                      className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-2 py-1">
                    <input
                      type="number"
                      value={ln.price}
                      onChange={(e) =>
                        setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, price: Number(e.target.value) || 0 } : x)))
                      }
                      className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-2 py-1">
                    <input
                      type="text"
                      value={ln.heatBatchNo}
                      placeholder="CL002"
                      onChange={(e) =>
                        setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, heatBatchNo: e.target.value } : x)))
                      }
                      className="w-full px-2 py-1 font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-2 py-1">
                    <input
                      type="text"
                      value={ln.rack}
                      onChange={(e) =>
                        setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, rack: e.target.value } : x)))
                      }
                      className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-2 py-1">
                    <input
                      type="text"
                      value={ln.remark}
                      onChange={(e) =>
                        setLines((prev) => prev.map((x, i) => (i === idx ? { ...x, remark: e.target.value } : x)))
                      }
                      className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-2 py-1 text-center">
                    <button
                      type="button"
                      onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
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
      <Field label="GRN Remark" value={remark} onChange={setRemark} placeholder="Inspection / vehicle / MTC notes" />
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'CUSTOMER') {
            setPartyName(createdValue);
          } else if (meta?.targetType === 'SUB_ITEM') {
            setLnItem(createdValue);
            const m = items.find((i) => i.itemName.toLowerCase() === createdValue.trim().toLowerCase());
            if (m && m.price > 0) setLnPrice(String(m.price));
          }
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 2. RM/SF ISSUE & TOOL ISSUE MODAL (WITH QR SCAN & BATCH STOCK) ----------------
export const StoreIssueFormModal: React.FC<{
  open: boolean;
  mode: 'RM_ISSUE' | 'TOOL_ISSUE';
  forPrc: PrcRecord | null;
  onClose: () => void;
}> = ({ open, mode, forPrc, onClose }) => {
  const { allStoreTxns, items, employees, members, financialYear, saveRecord, adjustItemStock, navigateToMasterCreator, notify } = useErp();

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [qrInput, setQrInput] = useState('');
  const [docNo, setDocNo] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [itemName, setItemName] = useState('');
  const [issuedTo, setIssuedTo] = useState('');
  const [returnable, setReturnable] = useState(mode === 'TOOL_ISSUE');
  const [remark, setRemark] = useState('');
  const [batchQtyMap, setBatchQtyMap] = useState<Record<string, string>>({});
  const [manualBatch, setManualBatch] = useState('');
  const [manualQty, setManualQty] = useState('');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const issueSessionKey = `store_issue:${mode}:${forPrc?.id || 'new'}`;

  const buildCleanIssueValues = useCallback(() => ({
    docNo: nextStoreDocNo(allStoreTxns, mode, financialYear),
    txnDate: todayIsoDate(),
    itemName: forPrc?.productName || '',
    issuedTo: '',
    returnable: mode === 'TOOL_ISSUE',
    remark: forPrc ? `Issued for ${forPrc.prcNo}` : '',
    batchQtyMap: {} as Record<string, string>,
    manualBatch: '',
    manualQty: '',
  }), [allStoreTxns, mode, financialYear, forPrc]);

  const applyIssueValues = useCallback((v: ReturnType<typeof buildCleanIssueValues>) => {
    setDocNo(v.docNo);
    setTxnDate(v.txnDate);
    setItemName(v.itemName);
    setIssuedTo(v.issuedTo);
    setReturnable(v.returnable);
    setRemark(v.remark);
    setBatchQtyMap(v.batchQtyMap);
    setManualBatch(v.manualBatch);
    setManualQty(v.manualQty);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === issueSessionKey) return;
    initSessionRef.current = issueSessionKey;
    setError(null);
    setQrInput('');
    const clean = buildCleanIssueValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(issueSessionKey);
    if (saved) {
      applyIssueValues({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyIssueValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, issueSessionKey, buildCleanIssueValues, applyIssueValues]);

  const issueDraftSnapshot = useMemo(
    () => ({ docNo, txnDate, itemName, issuedTo, returnable, remark, batchQtyMap, manualBatch, manualQty }),
    [docNo, txnDate, itemName, issuedTo, returnable, remark, batchQtyMap, manualBatch, manualQty]
  );

  useDraftAutoSave({
    open,
    draftKey: issueSessionKey,
    sessionKey: issueSessionKey,
    snapshot: issueDraftSnapshot,
    baselineRef,
  });

  const employeeOptions = useMemo(() => {
    const names = new Map<string, { value: string; label: string; sublabel?: string; badge?: string }>();
    employees
      .filter((e) => e.active !== false)
      .forEach((e) => {
        names.set(e.name.toLowerCase(), {
          value: e.name,
          label: e.name,
          sublabel: [e.empCode, e.department, e.designation].filter(Boolean).join(' • '),
          badge: e.category || 'Staff',
        });
      });
    members
      .filter((m) => m.active)
      .forEach((m) => {
        if (!names.has(m.displayName.toLowerCase())) {
          names.set(m.displayName.toLowerCase(), {
            value: m.displayName,
            label: m.displayName,
            sublabel: m.email,
            badge: m.role.toUpperCase(),
          });
        }
      });
    return Array.from(names.values()).sort((a, b) => a.label.localeCompare(b.label));
  }, [employees, members]);

  const batches = useMemo(
    () => computeBatchStockForItem(itemName, allStoreTxns, items),
    [itemName, allStoreTxns, items]
  );

  const handleQrApply = (raw: string) => {
    setQrInput(raw);
    const parsed = parseStoreQrPayload(raw);
    if (!parsed) return;
    const matchedGrn = allStoreTxns.find(
      (t) =>
        t.txnType === 'GRN' &&
        (t.docNo.toLowerCase() === parsed.docNo.toLowerCase() ||
          (parsed.heatBatchNo && t.heatBatchNo.toLowerCase() === parsed.heatBatchNo.toLowerCase()))
    );
    const resolvedItem = matchedGrn?.itemName || parsed.itemName;
    if (resolvedItem) {
      setItemName(resolvedItem);
      const batchCode = matchedGrn?.heatBatchNo || parsed.heatBatchNo;
      if (batchCode) {
        const bList = computeBatchStockForItem(resolvedItem, allStoreTxns, items);
        const matchB = bList.find((b) => b.heatBatchNo.toLowerCase() === batchCode.toLowerCase());
        if (matchB) {
          setBatchQtyMap({ [matchB.key]: String(parsed.qty > 0 ? Math.min(parsed.qty, matchB.stockQty) : 1) });
        }
      }
      notify(`QR matched: ${resolvedItem}${matchedGrn ? ` (${matchedGrn.heatBatchNo})` : ''}`, 'success');
    }
  };

  const handleSave = async () => {
    if (saving) return;
    if (!itemName.trim() || !issuedTo.trim()) {
      setError('Item Name and Issued To (Employee) are required.');
      return;
    }
    const entries: Array<{ location: string; rack: string; heatBatchNo: string; qty: number }> = [];
    batches.forEach((b) => {
      const q = Number(batchQtyMap[b.key] || 0);
      if (q > 0) entries.push({ location: b.location, rack: b.rack, heatBatchNo: b.heatBatchNo, qty: q });
    });
    if (entries.length === 0 && Number(manualQty) > 0) {
      entries.push({
        location: 'Main Store',
        rack: 'RM A-1',
        heatBatchNo: manualBatch.trim() || 'GENERAL',
        qty: Number(manualQty),
      });
    }
    if (entries.length === 0) {
      setError('Enter Issue Qty > 0 for at least one batch row.');
      return;
    }

    setSaving(true);
    setError(null);
    try {
      const matchItem = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
      let totalIssued = 0;
      for (let i = 0; i < entries.length; i++) {
        const e = entries[i];
        totalIssued += e.qty;
        const entryDocNo = entries.length === 1 ? docNo.trim() : `${docNo.trim()}-${i + 1}`;
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          {
            txnType: mode,
            docNo: entryDocNo,
            txnDate: formatDateDmy(txnDate || todayIsoDate()),
            grnType: '',
            partyName: '',
            poNo: '',
            prcNo: forPrc?.prcNo || '',
            challanInvNo: '',
            challanInvDate: '',
            itemName: itemName.trim(),
            itemCategory: matchItem?.itemType || (mode === 'TOOL_ISSUE' ? 'CONSUMABLE' : 'RAW_MATERIAL'),
            uom: matchItem?.uom || 'NOS',
            location: e.location,
            rack: e.rack,
            heatBatchNo: e.heatBatchNo,
            qty: e.qty,
            returnQty: 0,
            acceptedQty: 0,
            rejectedQty: 0,
            stockBefore: matchItem?.stockQty || 0,
            price: matchItem?.price || 0,
            returnable,
            finalStore: false,
            issuedTo: issuedTo.trim(),
            lineItemsText: '',
            status: returnable ? 'PENDING_RETURN' : 'ISSUED',
            remark: remark.trim(),
          },
          mode === 'TOOL_ISSUE' ? 'Tool Issue' : 'RM/SF Issue',
          entryDocNo
        );
      }
      await adjustItemStock(itemName.trim(), -totalIssued);
      clearLocalDraft(issueSessionKey);
      setDraftRestoredAt(null);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to issue material.';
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
      title={
        forPrc
          ? `PRC Material Issue — ${forPrc.prcNo}`
          : mode === 'TOOL_ISSUE'
            ? 'Tool Issue'
            : 'RM / SF Material Issue'
      }
      subtitle="Scan GVPL QC Ok QR tag or search Item Master, pick Employee, and issue by Batch/Rack"
      maxWidthClass="max-w-4xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Issue Material" onClick={handleSave} />
        </>
      }
    >
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(issueSessionKey);
          const clean = buildCleanIssueValues();
          baselineRef.current = JSON.stringify(clean);
          applyIssueValues(clean);
          setDraftRestoredAt(null);
        }}
      />
      <InlineFormError message={error} />

      <div className="p-2.5 rounded-lg border border-dashed border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)]/30 flex items-center gap-2">
        <QrCode className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
        <input
          type="text"
          value={qrInput}
          onChange={(e) => setQrInput(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && handleQrApply(qrInput)}
          placeholder="SCAN QR CODE (or paste GVPL|GI/26-27/8|CL002|... and press Enter)"
          className="flex-1 bg-transparent text-xs font-mono text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none"
        />
        <button
          type="button"
          onClick={() => handleQrApply(qrInput)}
          className="px-2.5 py-1 text-[11px] font-semibold rounded bg-[var(--gvpl-accent)] text-white"
        >
          Lookup QR
        </button>
      </div>

      {forPrc && (
        <div className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs flex flex-wrap gap-4">
          <div>
            <span className="text-[var(--gvpl-text-meta)]">PRC:</span> <strong className="font-mono">{forPrc.prcNo}</strong>
          </div>
          <div>
            <span className="text-[var(--gvpl-text-meta)]">Finish Good:</span> <strong>{forPrc.productName}</strong>
          </div>
          <div>
            <span className="text-[var(--gvpl-text-meta)]">Required Qty:</span> <strong className="font-mono">{forPrc.qty}</strong>
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <Field label="Issue No. *" value={docNo} onChange={setDocNo} mono />
        <Field label="Issue Date *" value={txnDate} onChange={setTxnDate} type="date" />
        <div className="sm:col-span-2">
          <SearchableSelect
            label="Issued To (Employee) *"
            value={issuedTo}
            options={employeeOptions}
            onChange={setIssuedTo}
            placeholder="Search employee..."
            searchPlaceholder="Search employee name, code, dept..."
            allowCustom
            addNewLabel="+ Add Employee in User Master"
            onAddNew={() => {
              onClose();
              navigateToMasterCreator(mode === 'TOOL_ISSUE' ? 'Tool Issue' : 'RM/SF Issue', 'USER_MASTER', 'USER_MASTER');
            }}
          />
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
        <div className="sm:col-span-2">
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
            onChange={setItemName}
            placeholder="Search & select item..."
            searchPlaceholder="Type item name, code, or grade..."
            allowCustom
            addNewLabel="+ Add Item in Item Master"
            onAddNew={(query) =>
              setQuickAddTarget({
                type: 'SUB_ITEM',
                initialQuery: query,
                defaultItemType: mode === 'TOOL_ISSUE' ? 'CONSUMABLE' : 'RAW_MATERIAL',
              })
            }
          />
        </div>
        <label className="flex items-center gap-2 px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold cursor-pointer">
          <input
            type="checkbox"
            checked={returnable}
            onChange={(e) => setReturnable(e.target.checked)}
            className="rounded accent-[var(--gvpl-accent)]"
          />
          Track in Pending Return
        </label>
      </div>

      <div className="space-y-1.5">
        <div className="text-xs font-bold text-[var(--gvpl-text)]">Batch &amp; Rack Stock Selection</div>
        <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-md">
          <table className="w-full text-xs border-collapse">
            <thead>
              <tr className="bg-slate-800 text-white text-[11px]">
                <th className="px-3 py-2 text-left">Location / Rack</th>
                <th className="px-3 py-2 text-left">Batch / Heat No.</th>
                <th className="px-3 py-2 text-right">Stock Qty.</th>
                <th className="px-3 py-2 text-right w-32">Issue Qty.</th>
              </tr>
            </thead>
            <tbody>
              {batches.length === 0 ? (
                <tr className="border-t border-[var(--gvpl-border)]">
                  <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">Main Store (RM A-1)</td>
                  <td className="px-2 py-1.5">
                    <input
                      type="text"
                      value={manualBatch}
                      onChange={(e) => setManualBatch(e.target.value)}
                      placeholder="Batch / Heat No."
                      className="w-full px-2 py-1 font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                  <td className="px-3 py-2 text-right font-mono text-[var(--gvpl-text-meta)]">0 (Manual)</td>
                  <td className="px-2 py-1.5">
                    <input
                      type="number"
                      value={manualQty}
                      onChange={(e) => setManualQty(e.target.value)}
                      placeholder="0"
                      className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </td>
                </tr>
              ) : (
                batches.map((b) => (
                  <tr key={b.key} className="border-t border-[var(--gvpl-border)]">
                    <td className="px-3 py-1.5 font-medium">{b.rack} ({b.location})</td>
                    <td className="px-3 py-1.5 font-mono">{b.heatBatchNo}</td>
                    <td className="px-3 py-1.5 text-right font-mono font-semibold text-emerald-600">{b.stockQty}</td>
                    <td className="px-2 py-1">
                      <input
                        type="number"
                        value={batchQtyMap[b.key] || ''}
                        placeholder="0"
                        onChange={(e) => setBatchQtyMap((prev) => ({ ...prev, [b.key]: e.target.value }))}
                        className="w-full px-2 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      />
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Field label="Remark" value={remark} onChange={setRemark} placeholder="Machine / shift / job note" />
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

// ---------------- 3. RETURN MATERIAL / TOOL MODAL ----------------
export const StoreReturnModal: React.FC<{
  target: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ target, onClose }) => {
  const { saveRecord, adjustItemStock, notify } = useErp();
  const [returnNow, setReturnNow] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const pendingQty = target ? Math.max(0, Number(((target.qty || 0) - (target.returnQty || 0)).toFixed(3))) : 0;
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!target) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === target.id) return;
    initSessionRef.current = target.id;
    setReturnNow(String(pendingQty));
    setRemark(target.remark || '');
    setError(null);
  }, [target, pendingQty]);

  if (!target) return null;

  const handleReturn = async () => {
    if (saving) return;
    const q = Number(returnNow);
    if (!Number.isFinite(q) || q <= 0 || q > pendingQty + 0.001) {
      setError(`Enter a valid Return Qty between 0 and ${pendingQty}.`);
      return;
    }
    setSaving(true);
    try {
      const nextReturn = Number(((target.returnQty || 0) + q).toFixed(3));
      const fullyReturned = nextReturn >= (target.qty || 0) - 0.001;
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        target.id,
        {
          ...target,
          returnQty: nextReturn,
          status: fullyReturned ? 'COMPLETED' : 'PENDING_RETURN',
          remark: remark.trim(),
        },
        'Store Return',
        target.docNo
      );
      await adjustItemStock(target.itemName, q);
      notify(`Returned ${q} of ${target.itemName} to store stock.`, 'success');
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Return failed.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(target)}
      onClose={() => !saving && onClose()}
      title={`Return Material — ${target.docNo}`}
      subtitle={`${target.itemName} • Issued: ${target.qty} • Pending Return: ${pendingQty}`}
      maxWidthClass="max-w-md"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Record Return" onClick={handleReturn} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="flex items-center gap-2 text-xs p-2.5 rounded bg-amber-500/10 text-amber-700 dark:text-amber-300">
        <RotateCcw className="w-4 h-4 shrink-0" />
        Returning material automatically restores Item Master &amp; batch stock.
      </div>
      <Field label={`Return Qty (Max ${pendingQty}) *`} value={returnNow} onChange={setReturnNow} type="number" />
      <TextAreaField label="Return Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 4. STORE INSPECTION MODAL ----------------
export const StoreInspectionModal: React.FC<{
  target: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ target, onClose }) => {
  const { saveRecord, adjustItemStock, notify } = useErp();
  const [okQty, setOkQty] = useState('0');
  const [rejQty, setRejQty] = useState('0');
  const [rack, setRack] = useState('RM A-1');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!target) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === target.id) return;
    initSessionRef.current = target.id;
    setOkQty(String(target.acceptedQty || target.qty || 0));
    setRejQty(String(target.rejectedQty || 0));
    setRack(target.rack || 'RM A-1');
    setRemark(target.remark || '');
    setError(null);
  }, [target]);

  if (!target) return null;

  const handleInspect = async () => {
    if (saving) return;
    const ok = Number(okQty) || 0;
    const rej = Number(rejQty) || 0;
    if (ok < 0 || rej < 0 || ok + rej <= 0) {
      setError('Enter valid Accepted / Rejected quantities.');
      return;
    }
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        target.id,
        {
          ...target,
          acceptedQty: ok,
          rejectedQty: rej,
          rack: rack.trim(),
          status: 'COMPLETED',
          remark: remark.trim(),
        },
        'Store Inspection',
        target.docNo
      );
      if (rej > 0) {
        await adjustItemStock(target.itemName, -rej);
      }
      notify(`Inspection completed for ${target.docNo} (OK: ${ok}, Rej: ${rej}).`, 'success');
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Inspection update failed.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(target)}
      onClose={() => !saving && onClose()}
      title={`Material Inspection — ${target.docNo}`}
      subtitle={`${target.itemName} • Batch: ${target.heatBatchNo || '-'} • Total Qty: ${target.qty}`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Complete Inspection" onClick={handleInspect} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Accepted (QC OK) Qty *" value={okQty} onChange={setOkQty} type="number" />
        <Field label="Rejected Qty" value={rejQty} onChange={setRejQty} type="number" />
        <Field label="Target Rack" value={rack} onChange={setRack} />
      </div>
      <TextAreaField label="Inspection Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};
