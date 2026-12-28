import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Camera, Plus, Printer, QrCode, RotateCcw, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { WebQrCameraScannerModal } from '../components/WebQrCameraScannerModal';
import { todayIsoDate } from '../lib/csv';
import { openOfficialGvplIirTagPrint } from '../lib/storePrint';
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
import {
  buildDefaultPrcMaterials,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import { FIRESTORE_COLLECTIONS, type PrcRecord, type PurchaseDocRecord, type StoreTxnRecord } from '../types/erp';
import { nextFyScopedDocNo } from '../lib/financialYear';
import {
  roundQty,
  validateBreakdownWithinLimit,
} from '../lib/erpValidation';
import {
  findDuplicateStoreDocNo,
  getPendingStoreReturnQty,
  isPoEligibleForGrn,
  parseStrictStoreDateMillis,
  validateIssueItemType,
  validateStoreGrnInput,
  validateStoreReturnInput,
  validateStoreStockIssue,
} from '../lib/storeValidation';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import {
  buildNextMrOrMivDocNo,
  DEFAULT_STORE_WH_META,
  generateLotHeatNumber,
  mergeStoreWarehouseMeta,
  parseItemPolicyMeta,
  parseStoreWarehouseMeta,
  resolveTransactionApproval,
  type WarehouseBucket,
} from '../lib/enterpriseUpgradeEngine';

// ---------------- 1. GRN (GATE INWARD) MODAL — DIRECT OR FROM PENDING PO ----------------
export const StoreGrnFormModal: React.FC<{
  open: boolean;
  editing: StoreTxnRecord | null;
  fromPo: PurchaseDocRecord | null;
  onClose: () => void;
}> = ({ open, editing, fromPo, onClose }) => {
  const {
    allStoreTxns,
    purchaseDocs,
    allPurchaseDocs,
    parties,
    items,
    financialYear,
    currentMember,
    webAppSettings,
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
  const [inspectionMode, setInspectionMode] = useState<'QC_REQUIRED' | 'SELF_CERTIFIED'>('QC_REQUIRED');
  const [testCertNo, setTestCertNo] = useState('');
  const [salesOrderRef, setSalesOrderRef] = useState('');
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
    () => purchaseDocs.filter((p) => isPoEligibleForGrn(p, parsePurchaseLineItems(p))),
    [purchaseDocs]
  );

  const buildCleanGrnValues = useCallback(() => {
    if (editing) {
      const whMeta = parseStoreWarehouseMeta(editing);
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
        inspectionMode: (whMeta.warehouseBucket !== 'QUARANTINE' && editing.status === 'COMPLETED' && (editing.acceptedQty || 0) > 0
          ? 'SELF_CERTIFIED'
          : 'QC_REQUIRED') as 'QC_REQUIRED' | 'SELF_CERTIFIED',
        testCertNo: whMeta.testCertNo || '',
        salesOrderRef: whMeta.salesOrderRef || '',
        remark: editing.remark || '',
        lines: parseStoreLineItems(editing),
      };
    }
    if (fromPo) {
      const poLines = parsePurchaseLineItems(fromPo);
      const draft: StoreLineItem[] = poLines
        .filter((pl) => !pl.shortClosed)
        .map((pl, idx) => {
          const pend = Math.max(0, Number(((pl.qty || 0) - (pl.receiveQty || 0)).toFixed(3)));
          const matched = items.find((i) => i.itemName.toLowerCase() === pl.itemName.trim().toLowerCase());
          const pol = matched ? parseItemPolicyMeta(matched) : null;
          return {
            id: `grn_ln_${idx + 1}`,
            poNo: fromPo.docNo,
            itemName: pl.itemName,
            itemCategory: matched?.itemType || pl.itemType || 'RAW_MATERIAL',
            uom: pl.uom || matched?.uom || 'NOS',
            poQty: pl.qty || 0,
            receiveQty: pl.receiveQty || 0,
            pendingQty: pend,
            qty: pend,
            price: pl.rate || matched?.price || 0,
            heatBatchNo: webAppSettings.autoGenerateDocNumbers
              ? generateLotHeatNumber(pol?.lotPrefixRule || 'HT', allStoreTxns.length + idx)
              : '',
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
        inspectionMode: 'QC_REQUIRED' as const,
        testCertNo: '',
        salesOrderRef: '',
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
      inspectionMode: 'QC_REQUIRED' as const,
      testCertNo: '',
      salesOrderRef: '',
      remark: '',
      lines: [] as StoreLineItem[],
    };
  }, [editing, fromPo, allStoreTxns, financialYear, items, webAppSettings.autoGenerateDocNumbers]);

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
    setInspectionMode(v.inspectionMode);
    setTestCertNo(v.testCertNo);
    setSalesOrderRef(v.salesOrderRef);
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
    const pol = match ? parseItemPolicyMeta(match) : null;
    if (pol?.qcPolicy === 'SELF_CERTIFIED' && lines.length === 0) {
      setInspectionMode('SELF_CERTIFIED');
    }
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
        heatBatchNo: lnHeat.trim() || generateLotHeatNumber(pol?.lotPrefixRule || 'HT', allStoreTxns.length + prev.length),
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
    const activeLines = lines.filter((l) => Number(l.qty) > 0);
    if (lines.some((l) => Number(l.qty) < 0 || Number(l.price) < 0)) {
      setError('GRN line quantities and prices cannot be negative.');
      return;
    }
    const poTargetNo = (selectedPoNo.trim() || activeLines[0]?.poNo || '').trim();
    const matchedPo = poTargetNo
      ? (allPurchaseDocs.find((po) => po.docType === 'PO' && po.docNo.trim().toLowerCase() === poTargetNo.toLowerCase()) || null)
      : null;
    const grnErr = validateStoreGrnInput({
      docNo: docNo.trim(),
      txnDate: txnDate || '',
      challanInvNo: challanInvNo.trim(),
      challanInvDate: challanInvDate || txnDate || '',
      partyName: partyName.trim(),
      lines: activeLines.map((l) => ({
        itemName: l.itemName,
        qty: Number(l.qty) || 0,
        price: Number(l.price) || 0,
      })),
      po: matchedPo,
      poLines: matchedPo ? parsePurchaseLineItems(matchedPo) : [],
      existingTxns: allStoreTxns,
      excludeGrnId: editing?.id || '',
      poNoInput: poTargetNo,
    });
    if (grnErr) {
      setError(grnErr);
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const first = activeLines[0];
      const totalQty = Number(activeLines.reduce((s, l) => s + (Number(l.qty) || 0), 0).toFixed(3));
      const summaryItem = activeLines.length === 1 ? first.itemName : `${first.itemName} (+${activeLines.length - 1} more)`;
      const isSelfCert = inspectionMode === 'SELF_CERTIFIED';
      const approval = resolveTransactionApproval({
        strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
        operatorMode: webAppSettings.activeOperatorMode,
        actorName: currentMember?.displayName || 'Storekeeper',
        nowStamp: todayIsoDate(),
      });
      const existingWhMeta = editing ? parseStoreWarehouseMeta(editing) : DEFAULT_STORE_WH_META;
      const effAccepted = editing
        ? isSelfCert && editing.status === 'PENDING' && Number(editing.acceptedQty || 0) <= 0
          ? totalQty
          : Number(editing.acceptedQty || 0)
        : isSelfCert
          ? totalQty
          : 0;
      const effStatus = editing
        ? isSelfCert && editing.status === 'PENDING'
          ? 'COMPLETED'
          : editing.status || 'PENDING'
        : isSelfCert
          ? 'COMPLETED'
          : 'PENDING';
      const mergedLineText = mergeStoreWarehouseMeta(serializeStoreLineItems(activeLines), {
        ...existingWhMeta,
        warehouseBucket: isSelfCert ? 'RAW' : effStatus === 'PENDING' ? 'QUARANTINE' : existingWhMeta.warehouseBucket || 'RAW',
        testCertNo: testCertNo.trim(),
        salesOrderRef: salesOrderRef.trim(),
        approvalState: effStatus === 'PENDING' ? 'PENDING_APPROVAL' : approval.approvalState,
        approvedBy: approval.approvedBy,
        approvedAt: approval.approvedAt,
      });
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
        acceptedQty: effAccepted,
        rejectedQty: editing ? Number(editing.rejectedQty || 0) : 0,
        stockBefore: 0,
        price: Number(first.price) || 0,
        returnable: false,
        finalStore: false,
        issuedTo: '',
        lineItemsText: mergedLineText,
        status: effStatus,
        remark: remark.trim(),
      };

      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        editing?.id || null,
        payload,
        'Store GRN',
        docNo.trim()
      );

      // Cross-module automatic sync: keep GRN held in Inward QC Quarantine until QC/Inspection passes,
      // and deterministically recalculate linked Purchase Order receiveQty/pendingQty/status + item counters.
      const savedGrn: StoreTxnRecord = {
        id: savedId || editing?.id || `grn_${Date.now()}`,
        memberUids: editing?.memberUids || [],
        createdBy: editing?.createdBy || '',
        ...payload,
      };
      const nextStoreTxns = editing
        ? allStoreTxns.map((t) => (t.id === savedGrn.id ? { ...t, ...savedGrn } : t))
        : [savedGrn, ...allStoreTxns];
      const affectedItems = Array.from(
        new Set(
          [
            ...(editing ? parseStoreLineItems(editing).map((l) => l.itemName) : []),
            ...(editing?.itemName ? [editing.itemName] : []),
            ...activeLines.map((l) => l.itemName),
            summaryItem,
          ]
            .map((s) => s.trim())
            .filter(Boolean)
        )
      );
      const poTarget = selectedPoNo.trim() || first.poNo || '';
      if (poTarget) {
        await applyGrnToPurchaseOrder(poTarget, [], nextStoreTxns);
      }
      if (editing && editing.poNo && editing.poNo.trim().toLowerCase() !== poTarget.toLowerCase()) {
        await applyGrnToPurchaseOrder(editing.poNo, [], nextStoreTxns);
      }
      await syncItemOperationalCounters({
        storeTxns: nextStoreTxns,
        reconcileStockItemNames: affectedItems,
      });
      if (!editing) {
        notify(
          isSelfCert
            ? `GRN ${docNo.trim()} self-certified and released directly to RAW Store.`
            : `GRN ${docNo.trim()} logged into Inward QC Quarantine. Stock releases to Store once QC approves.`,
          'success'
        );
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
          <SaveActionButton
            saving={saving}
            label={editing ? 'Update GRN' : inspectionMode === 'SELF_CERTIFIED' ? 'Release GRN to RAW Store' : 'Save GRN to QC Quarantine'}
            onClick={handleSave}
          />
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
        <SelectField
          label="Inspection Mode"
          value={inspectionMode}
          options={[
            { value: 'QC_REQUIRED', label: 'QC Required (Quarantine Hold)' },
            { value: 'SELF_CERTIFIED', label: 'Self-Certified (Direct RAW Release)' },
          ]}
          onChange={(v) => setInspectionMode(v as 'QC_REQUIRED' | 'SELF_CERTIFIED')}
        />
        <Field label="Test Cert / MTC No." value={testCertNo} onChange={setTestCertNo} placeholder="e.g. MTC/3.1/204" mono />
        <Field label="Sales Order Ref" value={salesOrderRef} onChange={setSalesOrderRef} placeholder="Optional SO ref" mono />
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
            <div className="sm:col-span-2 flex gap-1 items-end">
              <div className="flex-1">
                <Field label="Ref./Heat/Batch No." value={lnHeat} onChange={setLnHeat} placeholder="CL002" mono />
              </div>
              <button
                type="button"
                onClick={() => {
                  const m = items.find((i) => i.itemName.toLowerCase() === lnItem.trim().toLowerCase());
                  const pol = m ? parseItemPolicyMeta(m) : null;
                  setLnHeat(generateLotHeatNumber(pol?.lotPrefixRule || 'HT', allStoreTxns.length + lines.length));
                }}
                title="Generate Lot / Heat Number"
                className="px-2 py-2 text-[10px] font-bold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]"
              >
                Gen
              </button>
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

// ---------------- 2. RM/SF ISSUE & TOOL ISSUE MODAL (WITH QR SCAN, MR/MIV FLOW & BATCH STOCK) ----------------
export const StoreIssueFormModal: React.FC<{
  open: boolean;
  mode: 'RM_ISSUE' | 'TOOL_ISSUE';
  forPrc: PrcRecord | null;
  prefillItemName?: string | null;
  prefillQty?: number | null;
  onClose: () => void;
}> = ({ open, mode, forPrc, prefillItemName, prefillQty, onClose }) => {
  const {
    allStoreTxns,
    allPrcOrders,
    bomDefinitions,
    items,
    employees,
    members,
    financialYear,
    currentMember,
    webAppSettings,
    saveRecord,
    syncItemOperationalCounters,
    navigateToMasterCreator,
    notify,
  } = useErp();

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [qrInput, setQrInput] = useState('');
  const [camScanOpen, setCamScanOpen] = useState(false);
  const [docFlow, setDocFlow] = useState<'MIV' | 'MR'>('MIV');
  const [receiverType, setReceiverType] = useState<'WIP' | 'SUBCONTRACTOR'>('WIP');
  const [salesOrderRef, setSalesOrderRef] = useState('');
  const [docNo, setDocNo] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [prcNo, setPrcNo] = useState('');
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
  const issueSessionKey = `store_issue:${mode}:${forPrc?.id || 'new'}:${prefillItemName || ''}`;

  const allocateFifoForItem = useCallback(
    (targetItem: string, neededQty: number): Record<string, string> => {
      const target = Math.max(0, Number(neededQty) || 0);
      if (!targetItem.trim() || target <= 0) return {};
      const itemBatches = computeBatchStockForItem(targetItem, allStoreTxns, items);
      const nextMap: Record<string, string> = {};
      let rem = target;
      for (const b of itemBatches) {
        if (rem <= 0.0001) break;
        const avail = Math.max(0, Number(b.stockQty) || 0);
        if (avail <= 0.0001) continue;
        const take = Math.min(avail, rem);
        nextMap[b.key] = String(Number(take.toFixed(3)));
        rem = Number((rem - take).toFixed(3));
      }
      return nextMap;
    },
    [allStoreTxns, items]
  );

  const buildCleanIssueValues = useCallback(() => {
    const initialMats =
      forPrc && mode === 'RM_ISSUE' ? buildDefaultPrcMaterials(forPrc, items, bomDefinitions) : [];
    const firstPending =
      initialMats.find((m) => m.requiredQty - m.issuedQty > 0.001) || initialMats[0] || null;
    const initItemName = prefillItemName?.trim() || (firstPending ? firstPending.itemName : '');
    const initQtyNum =
      prefillQty && prefillQty > 0
        ? Number(prefillQty.toFixed(3))
        : firstPending
          ? Math.max(0, Number((firstPending.requiredQty - firstPending.issuedQty).toFixed(3)))
          : 0;
    const initBatchMap = initItemName && initQtyNum > 0 ? allocateFifoForItem(initItemName, initQtyNum) : {};
    const nextMiv = buildNextMrOrMivDocNo(
      'MIV',
      financialYear,
      allStoreTxns.filter((t) => t.txnType === mode).map((t) => t.docNo)
    );
    return {
      docFlow: 'MIV' as 'MIV' | 'MR',
      receiverType: 'WIP' as 'WIP' | 'SUBCONTRACTOR',
      salesOrderRef: forPrc?.soNo || '',
      docNo: mode === 'RM_ISSUE' ? nextMiv : nextStoreDocNo(allStoreTxns, mode, financialYear),
      txnDate: todayIsoDate(),
      prcNo: forPrc?.prcNo || '',
      itemName: initItemName,
      issuedTo: '',
      returnable: mode === 'TOOL_ISSUE',
      remark: forPrc ? `Issued for ${forPrc.prcNo}` : '',
      batchQtyMap: initBatchMap,
      manualBatch: '',
      manualQty: initQtyNum > 0 ? String(initQtyNum) : '',
    };
  }, [allStoreTxns, mode, financialYear, forPrc, prefillItemName, prefillQty, items, bomDefinitions, allocateFifoForItem]);

  const applyIssueValues = useCallback((v: ReturnType<typeof buildCleanIssueValues>) => {
    setDocFlow(v.docFlow);
    setReceiverType(v.receiverType);
    setSalesOrderRef(v.salesOrderRef);
    setDocNo(v.docNo);
    setTxnDate(v.txnDate);
    setPrcNo(v.prcNo || '');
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

  const selectedPrc = useMemo(() => {
    if (mode !== 'RM_ISSUE') return null;
    if (forPrc && (!prcNo || prcNo.trim().toLowerCase() === forPrc.prcNo.trim().toLowerCase())) return forPrc;
    if (!prcNo.trim()) return null;
    return allPrcOrders.find((p) => p.prcNo.trim().toLowerCase() === prcNo.trim().toLowerCase()) || null;
  }, [mode, forPrc, prcNo, allPrcOrders]);

  const prcBomLines = useMemo(
    () => (selectedPrc ? buildDefaultPrcMaterials(selectedPrc, items, bomDefinitions) : []),
    [selectedPrc, items, bomDefinitions]
  );

  const issueDraftSnapshot = useMemo(
    () => ({ docNo, txnDate, prcNo, itemName, issuedTo, returnable, remark, batchQtyMap, manualBatch, manualQty }),
    [docNo, txnDate, prcNo, itemName, issuedTo, returnable, remark, batchQtyMap, manualBatch, manualQty]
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

  const prcRequiredMaterialNames = useMemo(
    () => new Set(prcBomLines.map((m) => m.itemName.trim().toLowerCase()).filter(Boolean)),
    [prcBomLines]
  );

  const eligibleItems = useMemo(
    () =>
      items.filter((it) => {
        if (mode === 'TOOL_ISSUE') return it.itemType === 'CONSUMABLE';
        if (it.itemType === 'RAW_MATERIAL' || it.itemType === 'SEMI_FINISH' || it.itemType === 'PACKING_MATERIAL') {
          return true;
        }
        return (
          it.itemType === 'CONSUMABLE' &&
          prcRequiredMaterialNames.has(it.itemName.trim().toLowerCase())
        );
      }),
    [items, mode, prcRequiredMaterialNames]
  );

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
      const resolvedMaster = items.find((it) => it.itemName.toLowerCase() === resolvedItem.trim().toLowerCase());
      const typeErr = validateIssueItemType({
        txnType: mode,
        item: resolvedMaster,
        prcRequiredMaterialNames,
      });
      if (typeErr) {
        setError(typeErr);
        notify(typeErr, 'error');
        return;
      }
      setError(null);
      setItemName(resolvedItem);
      const batchCode = matchedGrn?.heatBatchNo || parsed.heatBatchNo;
      const bList = computeBatchStockForItem(resolvedItem, allStoreTxns, items);
      const matchB =
        (batchCode && bList.find((b) => b.heatBatchNo.toLowerCase() === batchCode.toLowerCase())) ||
        (parsed.rack && bList.find((b) => b.rack.toLowerCase() === parsed.rack.toLowerCase()));
      if (matchB) {
        const avail = Math.max(0, Number(matchB.stockQty) || 0);
        const chosenQ = parsed.qty > 0 ? Math.min(parsed.qty, avail > 0 ? avail : parsed.qty) : 1;
        setBatchQtyMap({ [matchB.key]: String(chosenQ) });
      }
      notify(`QR matched: ${resolvedItem}${matchedGrn ? ` (${matchedGrn.heatBatchNo || matchedGrn.docNo})` : ''}`, 'success');
    } else {
      notify('QR scanned, but no matching Store GRN or Item Master record was found.', 'info');
    }
  };

  const handleSave = async () => {
    if (saving) return;
    if (!docNo.trim()) {
      setError('Issue Doc No. is required.');
      return;
    }
    if (parseStrictStoreDateMillis(txnDate) === null) {
      setError('Valid Issue Date is required.');
      return;
    }
    if (!itemName.trim() || !issuedTo.trim()) {
      setError('Item Name and Issued To (Employee) are required.');
      return;
    }
    const entries: Array<{ location: string; rack: string; heatBatchNo: string; qty: number }> = [];
    for (const b of batches) {
      const rawVal = batchQtyMap[b.key];
      if (rawVal !== undefined && rawVal.trim() !== '') {
        const q = Number(rawVal);
        if (!Number.isFinite(q) || q < 0) {
          setError(`Issue Qty for batch ${b.heatBatchNo || b.rack} cannot be negative.`);
          return;
        }
        if (q > 0) {
          entries.push({ location: b.location, rack: b.rack, heatBatchNo: b.heatBatchNo, qty: q });
        }
      }
    }
    if (batches.length === 0 && entries.length === 0 && manualQty.trim() !== '') {
      const mq = Number(manualQty);
      if (!Number.isFinite(mq) || mq < 0) {
        setError('Issue Qty cannot be negative.');
        return;
      }
      if (mq > 0) {
        entries.push({
          location: 'Main Store',
          rack: 'RM A-1',
          heatBatchNo: manualBatch.trim() || 'GENERAL',
          qty: mq,
        });
      }
    }
    const totalIssueQty = entries.reduce((sum, e) => sum + e.qty, 0);
    if (entries.length === 0 || totalIssueQty <= 0.0001) {
      setError('Enter Issue Qty greater than 0.');
      return;
    }
    const stockErr = validateStoreStockIssue({
      txnType: mode,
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
    for (let i = 0; i < entries.length; i++) {
      const entryDocNo = entries.length === 1 ? docNo.trim() : `${docNo.trim()}-${i + 1}`;
      if (findDuplicateStoreDocNo(entryDocNo, mode, allStoreTxns)) {
        setError(`Issue Doc No. "${entryDocNo}" already exists.`);
        return;
      }
    }
    const matchItemCheck = items.find((i) => i.itemName.toLowerCase() === itemName.trim().toLowerCase());
    const typeErr = validateIssueItemType({
      txnType: mode,
      item: matchItemCheck,
      prcRequiredMaterialNames,
    });
    if (typeErr) {
      setError(typeErr);
      return;
    }

    setSaving(true);
    setError(null);
    try {
      const approval = resolveTransactionApproval({
        strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
        operatorMode: webAppSettings.activeOperatorMode,
        actorName: currentMember?.displayName || 'Storekeeper',
        nowStamp: todayIsoDate(),
      });
      const isMaterialRequest = mode === 'RM_ISSUE' && docFlow === 'MR';
      const targetBucket: WarehouseBucket = receiverType === 'SUBCONTRACTOR' ? 'SUBCONTRACT_VENDOR' : 'WIP';
      const matchItem = matchItemCheck;
      let totalIssued = 0;
      const createdTxns: StoreTxnRecord[] = [];
      for (let i = 0; i < entries.length; i++) {
        const e = entries[i];
        totalIssued += e.qty;
        const entryDocNo = entries.length === 1 ? docNo.trim() : `${docNo.trim()}-${i + 1}`;
        const whMetaLine = mergeStoreWarehouseMeta('', {
          ...DEFAULT_STORE_WH_META,
          warehouseBucket: targetBucket,
          mrNo: isMaterialRequest ? entryDocNo : '',
          mivNo: !isMaterialRequest ? entryDocNo : '',
          receiverType,
          salesOrderRef: salesOrderRef.trim() || selectedPrc?.soNo || '',
          approvalState: isMaterialRequest ? 'PENDING_APPROVAL' : approval.approvalState,
          approvedBy: isMaterialRequest ? '' : approval.approvedBy,
          approvedAt: isMaterialRequest ? '' : approval.approvedAt,
        });
        const txnPayload = {
          txnType: mode,
          docNo: entryDocNo,
          txnDate: formatDateDmy(txnDate || todayIsoDate()),
          grnType: '',
          partyName: '',
          poNo: '',
          prcNo: selectedPrc?.prcNo || prcNo.trim(),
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
          allocationTarget: ((salesOrderRef.trim() || selectedPrc?.soNo) ? 'SALES_ORDER' : 'GENERAL_STOCK') as 'SALES_ORDER' | 'GENERAL_STOCK',
          soNo: (salesOrderRef.trim() || selectedPrc?.soNo || '').slice(0, 60),
          lineItemsText: whMetaLine,
          status: isMaterialRequest ? 'PENDING' : returnable ? 'PENDING_RETURN' : 'ISSUED',
          remark: remark.trim(),
        };
        const savedId = await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          txnPayload,
          mode === 'TOOL_ISSUE' ? 'Tool Issue' : isMaterialRequest ? 'Material Request (MR)' : 'Material Issue (MIV)',
          entryDocNo
        );
        createdTxns.push({
          id: savedId || `iss_${Date.now()}_${i}`,
          memberUids: [],
          createdBy: '',
          ...txnPayload,
        });
      }
      await syncItemOperationalCounters({
        storeTxns: [...createdTxns, ...allStoreTxns],
        reconcileStockItemNames: [itemName.trim()],
      });
      if (mode === 'RM_ISSUE' && !isMaterialRequest && selectedPrc && totalIssued > 0) {
        const baseMats = [...buildDefaultPrcMaterials(selectedPrc, items, bomDefinitions)];
        const mIdx = baseMats.findIndex((m) => m.itemName.trim().toLowerCase() === itemName.trim().toLowerCase());
        const primaryHeat = entries.map((e) => e.heatBatchNo).filter(Boolean).join(', ');
        if (mIdx >= 0) {
          baseMats[mIdx] = {
            ...baseMats[mIdx],
            issuedQty: Math.round((baseMats[mIdx].issuedQty + totalIssued) * 1000) / 1000,
            heatBatchNo: primaryHeat || baseMats[mIdx].heatBatchNo,
          };
        } else {
          baseMats.push({
            itemName: itemName.trim(),
            itemCode: matchItem?.itemCode || '',
            itemType: matchItem?.itemType || 'RAW_MATERIAL',
            uom: matchItem?.uom || 'NOS',
            qtyPerPc: selectedPrc.qty > 0 ? Math.round((totalIssued / selectedPrc.qty) * 1000) / 1000 : 1,
            requiredQty: totalIssued,
            issuedQty: totalIssued,
            heatBatchNo: primaryHeat,
            requiredInProcess: selectedPrc.currentStage || 'Cutting',
            remark: '',
          });
        }
        const totalPrcIssued = Math.round(baseMats.reduce((s, m) => s + Number(m.issuedQty || 0), 0) * 1000) / 1000;
        await saveRecord(
          FIRESTORE_COLLECTIONS.PRCS,
          selectedPrc.id,
          {
            requiredMaterialsJson: serializePrcRequiredMaterials(baseMats),
            issuedQty: totalPrcIssued,
          },
          'Production',
          `${selectedPrc.prcNo} RM Issued`
        );
      }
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
          <SaveActionButton saving={saving} label={mode === 'RM_ISSUE' && docFlow === 'MR' ? 'Submit Material Request (MR)' : 'Issue Material (MIV)'} onClick={handleSave} />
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

      {mode === 'RM_ISSUE' && (
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50">
          <SelectField
            label="Document Flow"
            value={docFlow}
            options={[
              { value: 'MIV', label: 'Direct MIV (Material Issue Voucher)' },
              { value: 'MR', label: 'MR (Material Request — Needs Issue)' },
            ]}
            onChange={(v) => {
              const nextFlow = v as 'MIV' | 'MR';
              setDocFlow(nextFlow);
              setDocNo(
                buildNextMrOrMivDocNo(
                  nextFlow,
                  financialYear,
                  allStoreTxns.filter((t) => t.txnType === 'RM_ISSUE').map((t) => t.docNo)
                )
              );
            }}
          />
          <SelectField
            label="Issue Intent / Destination"
            value={receiverType}
            options={[
              { value: 'WIP', label: 'Shop Floor / Production WIP' },
              { value: 'SUBCONTRACTOR', label: 'Subcontract Vendor Stock' },
            ]}
            onChange={(v) => setReceiverType(v as 'WIP' | 'SUBCONTRACTOR')}
          />
          <Field label="Sales Order Ref" value={salesOrderRef} onChange={setSalesOrderRef} placeholder="Optional SO ref" mono />
        </div>
      )}

      <div className="p-2.5 rounded-lg border border-dashed border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)]/30 flex flex-wrap items-center gap-2">
        <QrCode className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
        <input
          type="text"
          value={qrInput}
          onChange={(e) => setQrInput(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && handleQrApply(qrInput)}
          placeholder="SCAN QR CODE (or paste GVPL|GI/26-27/8|CL002|... and press Enter)"
          className="flex-1 min-w-[180px] bg-transparent text-xs font-mono text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none"
        />
        <button
          type="button"
          onClick={() => handleQrApply(qrInput)}
          className="px-2.5 py-1 text-[11px] font-semibold rounded bg-[var(--gvpl-accent)] text-white"
        >
          Lookup QR
        </button>
        <button
          type="button"
          onClick={() => setCamScanOpen(true)}
          className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)]"
        >
          <Camera className="w-3.5 h-3.5" /> Scan QR
        </button>
      </div>

      {mode === 'RM_ISSUE' && (
        <div className="space-y-2">
          <SearchableSelect
            label="Link to PRC (Auto-loads BOM Required Materials)"
            value={prcNo}
            options={allPrcOrders
              .filter((p) => p.status !== 'SHORT_CLOSED')
              .map((p) => ({
                value: p.prcNo,
                label: `${p.prcNo} — ${p.productName}`,
                sublabel: `${p.customerName || 'SELF'} • Stage: ${p.currentStage} • ${p.status}`,
                badge: `${p.qty} NOS`,
              }))}
            onChange={(val) => {
              setPrcNo(val);
              const rec = allPrcOrders.find((p) => p.prcNo.trim().toLowerCase() === val.trim().toLowerCase());
              if (rec) {
                const mats = buildDefaultPrcMaterials(rec, items, bomDefinitions);
                const firstPend = mats.find((m) => m.requiredQty - m.issuedQty > 0.001) || mats[0];
                if (firstPend) {
                  const targetQ = Math.max(0, Number((firstPend.requiredQty - firstPend.issuedQty).toFixed(3)));
                  setItemName(firstPend.itemName);
                  setManualQty(targetQ > 0 ? String(targetQ) : '');
                  setBatchQtyMap(targetQ > 0 ? allocateFifoForItem(firstPend.itemName, targetQ) : {});
                }
                if (!remark.trim()) setRemark(`Issued for ${rec.prcNo}`);
              }
            }}
            allowCustom
            placeholder="Select PRC No. (optional for direct issue)..."
          />
          {selectedPrc && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-2.5 space-y-1.5 text-xs">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span>
                  <strong className="font-mono">{selectedPrc.prcNo}</strong> • Finish Good:{' '}
                  <strong>{selectedPrc.productName}</strong> ({selectedPrc.qty} NOS)
                </span>
                <span className="text-[11px] font-semibold text-[var(--gvpl-accent)]">
                  Click any BOM component row to select for Store Issue
                </span>
              </div>
              {prcBomLines.length === 0 ? (
                <div className="text-[11px] text-amber-600">
                  No BOM components configured on this PRC. Select raw material or bar item below.
                </div>
              ) : (
                <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded bg-[var(--gvpl-card)]">
                  <table className="w-full text-[11px]">
                    <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]">
                      <tr>
                        <th className="px-2 py-1 text-left">BOM Component</th>
                        <th className="px-2 py-1 text-right">Req</th>
                        <th className="px-2 py-1 text-right">Issued</th>
                        <th className="px-2 py-1 text-right">Pending</th>
                        <th className="px-2 py-1 text-right">Store Stk</th>
                        <th className="px-2 py-1 text-center">Pick</th>
                      </tr>
                    </thead>
                    <tbody>
                      {prcBomLines.map((ln, idx) => {
                        const pend = Math.max(0, Number((ln.requiredQty - ln.issuedQty).toFixed(3)));
                        const stk = Number(
                          items.find((i) => i.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase())?.stockQty || 0
                        );
                        const selected = itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase();
                        return (
                          <tr
                            key={`${ln.itemName}_${idx}`}
                            className={`border-t border-[var(--gvpl-border)] ${selected ? 'bg-[var(--gvpl-accent-soft)]' : ''}`}
                          >
                            <td className="px-2 py-1 font-semibold">{ln.itemName}</td>
                            <td className="px-2 py-1 text-right font-mono">{ln.requiredQty}</td>
                            <td className="px-2 py-1 text-right font-mono">{ln.issuedQty}</td>
                            <td className={`px-2 py-1 text-right font-mono font-bold ${pend > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>
                              {pend}
                            </td>
                            <td className={`px-2 py-1 text-right font-mono ${stk < pend ? 'text-rose-600' : 'text-emerald-600'}`}>
                              {stk}
                            </td>
                            <td className="px-2 py-1 text-center">
                              <button
                                type="button"
                                onClick={() => {
                                  const targetQ = Math.max(0, pend);
                                  setItemName(ln.itemName);
                                  setManualQty(targetQ > 0 ? String(targetQ) : '');
                                  setBatchQtyMap(targetQ > 0 ? allocateFifoForItem(ln.itemName, targetQ) : {});
                                }}
                                className="px-2 py-0.5 rounded bg-[var(--gvpl-accent)] text-white text-[10px] font-semibold"
                              >
                                {selected ? 'Selected' : 'Select'}
                              </button>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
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
            options={eligibleItems.map((it) => ({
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
      <WebQrCameraScannerModal
        open={camScanOpen}
        onClose={() => setCamScanOpen(false)}
        onDecoded={(decoded) => handleQrApply(decoded)}
        title="Scan GRN / Batch QR Tag"
      />
    </>
  );
};

// ---------------- 3. RETURN MATERIAL / TOOL / OUT CHALLAN MODAL ----------------
export const StoreReturnModal: React.FC<{
  target: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ target, onClose }) => {
  const {
    allStoreTxns,
    items,
    gateAndAuditRecords,
    financialYear,
    saveRecord,
    logAdminAudit,
    syncItemOperationalCounters,
    notify,
  } = useErp();
  const [returnNow, setReturnNow] = useState('');
  const [missedNow, setMissedNow] = useState('0');
  const [brokenNow, setBrokenNow] = useState('0');
  const [scrapNow, setScrapNow] = useState('0');
  const [returnedDate, setReturnedDate] = useState(todayIsoDate());
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const isTool = target?.txnType === 'TOOL_ISSUE';
  const pendingQty = target ? getPendingStoreReturnQty(target) : 0;
  const prevClosed = target ? Number(Math.max(0, (target.qty || 0) - pendingQty).toFixed(3)) : 0;
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!target) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === target.id) return;
    initSessionRef.current = target.id;
    setReturnNow(String(pendingQty));
    setMissedNow('0');
    setBrokenNow('0');
    setScrapNow('0');
    setReturnedDate(todayIsoDate());
    setRemark(target.remark || '');
    setError(null);
  }, [target, pendingQty]);

  if (!target) return null;

  const handleReturn = async () => {
    if (saving) return;
    const q = Number(returnNow || 0);
    const mq = isTool ? Number(missedNow || 0) : 0;
    const bq = isTool ? Number(brokenNow || 0) : 0;
    const sq = isTool ? Number(scrapNow || 0) : 0;
    const retErr = validateStoreReturnInput({
      returnedQty: q,
      previouslyReturned: prevClosed,
      originalQty: Number(target.qty || 0),
      txnDate: target.txnDate || '',
      returnedDate: returnedDate || '',
      missedQty: mq,
      brokenQty: bq,
      scrapQty: sq,
    });
    if (retErr) {
      setError(retErr);
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const cleanReuse = roundQty(Math.max(0, q));
      const cleanMissed = roundQty(Math.max(0, mq));
      const cleanBroken = roundQty(Math.max(0, bq));
      const cleanScrap = roundQty(Math.max(0, sq));
      const nextReturn = roundQty((target.returnQty || 0) + cleanReuse);
      const nextMissed = roundQty((target.missedQty || 0) + cleanMissed);
      const nextBroken = roundQty((target.rejectedQty || 0) + cleanBroken);
      const nextScrap = roundQty((target.scrapQty || 0) + cleanScrap);
      const nextTotalClosed = roundQty(nextReturn + nextMissed + nextBroken + nextScrap);
      const fullyReturned = nextTotalClosed >= (target.qty || 0) - 0.001;
      const cleanRetDate = formatDateDmy(returnedDate || todayIsoDate());
      const scrapTotalNow = roundQty(cleanBroken + cleanScrap);
      const splitSuffix =
        isTool && (cleanMissed > 0 || scrapTotalNow > 0)
          ? ` [Reuse: ${cleanReuse}, Miss: ${cleanMissed}, Broken: ${cleanBroken}, Scrap: ${cleanScrap}]`
          : '';
      const updatedTxn: StoreTxnRecord = {
        ...target,
        returnQty: nextReturn,
        missedQty: nextMissed,
        rejectedQty: nextBroken,
        scrapQty: nextScrap,
        returnedDate: cleanRetDate,
        status: fullyReturned ? 'COMPLETED' : 'PENDING_RETURN',
        remark: `${remark.trim()}${splitSuffix}`.trim().slice(0, 480),
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        target.id,
        updatedTxn as unknown as Record<string, unknown>,
        target.txnType === 'OUT_CHALLAN' ? 'Out Challan Return' : isTool ? 'Tool 4-Way Return' : 'Store Return',
        target.docNo
      );
      if (isTool && scrapTotalNow > 0) {
        const scrapDocNo = nextFyScopedDocNo(
          'SCR',
          financialYear,
          gateAndAuditRecords.filter((g) => g.recordType === 'SCRAP_REGISTER').map((g) => g.docNo),
          3
        );
        const matchedItem = items.find((i) => i.itemName.trim().toLowerCase() === target.itemName.trim().toLowerCase());
        const wtKg = roundQty(scrapTotalNow * (matchedItem?.weightKg || 0));
        await saveRecord(
          FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          null,
          {
            recordType: 'SCRAP_REGISTER',
            docNo: scrapDocNo,
            entryDate: cleanRetDate,
            partyName: target.issuedTo || 'Tool Room',
            vehicleNo: '',
            driverName: '',
            driverPhone: '',
            refDocNo: target.docNo,
            itemName: target.itemName,
            alloyGrade: matchedItem?.materialGrade || '',
            qty: scrapTotalNow,
            uom: target.uom || 'NOS',
            grossWeightKg: wtKg,
            tareWeightKg: 0,
            netWeightKg: wtKg,
            ratePerUnit: 0,
            totalValue: 0,
            expectedReturnDate: '',
            actualReturnDate: '',
            systemQty: 0,
            physicalQty: 0,
            varianceQty: 0,
            approvalStatus: 'NA',
            approvedBy: '',
            status: 'OPEN',
            remark: `Tool Return (${target.docNo}): Broken ${cleanBroken}, Scrap ${cleanScrap}${
              cleanMissed > 0 ? `, Missed ${cleanMissed}` : ''
            }${remark.trim() ? ` — ${remark.trim()}` : ''}`.slice(0, 580),
          },
          'Scrap Register',
          scrapDocNo
        );
      }
      if (isTool && cleanMissed > 0) {
        await logAdminAudit(
          'Store',
          'UPDATE',
          target.docNo,
          `Tool Return ${target.docNo} (${target.itemName}): Missed/Lost=${cleanMissed} ${target.uom}, Reuse=${cleanReuse}, Broken=${cleanBroken}, Scrap=${cleanScrap}`
        );
      }
      const nextStoreTxns = allStoreTxns.map((t) => (t.id === target.id ? updatedTxn : t));
      const affectedItems = Array.from(
        new Set(
          [target.itemName, ...parseStoreLineItems(target).map((ln) => ln.itemName)]
            .map((s) => s.trim())
            .filter(Boolean)
        )
      );
      await syncItemOperationalCounters({
        storeTxns: nextStoreTxns,
        reconcileStockItemNames: affectedItems,
      });
      notify(
        isTool
          ? `Tool Return saved: Reuse ${cleanReuse} (Stock), Missed ${cleanMissed}, Broken ${cleanBroken}, Scrap ${cleanScrap}.`
          : `Returned ${cleanReuse} of ${target.itemName} to store stock.`,
        'success'
      );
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
      title={
        target.txnType === 'OUT_CHALLAN'
          ? `Out Challan Return — ${target.docNo}`
          : isTool
          ? `Tool Store Inspection & Return — ${target.docNo}`
          : `Return Material — ${target.docNo}`
      }
      subtitle={`${target.itemName} • Issued: ${target.qty} • Pending: ${pendingQty} ${target.uom}`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label={isTool ? 'Record 4-Way Split' : 'Record Return'} onClick={handleReturn} />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="flex items-center gap-2 text-xs p-2.5 rounded bg-amber-500/10 text-amber-700 dark:text-amber-300">
        <RotateCcw className="w-4 h-4 shrink-0" />
        {isTool
          ? 'Only Reuse qty restores Store Stock. Broken + Scrap auto-post to Scrap Register; Missed logs on Audit Trail.'
          : 'Returning material automatically restores Item Master & batch stock.'}
      </div>
      {isTool ? (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`For Reuse (Restores Stock) *`} value={returnNow} onChange={setReturnNow} type="number" />
            <Field label="Missed / Lost (Audit)" value={missedNow} onChange={setMissedNow} type="number" />
            <Field label="Broken (Scrap Reg)" value={brokenNow} onChange={setBrokenNow} type="number" />
            <Field label="Scrap (Scrap Reg)" value={scrapNow} onChange={setScrapNow} type="number" />
          </div>
          <Field label="Return / Inspection Date *" value={returnedDate} onChange={setReturnedDate} type="date" />
        </>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label={`Return Qty (Max ${pendingQty}) *`} value={returnNow} onChange={setReturnNow} type="number" />
          <Field label="Return Date *" value={returnedDate} onChange={setReturnedDate} type="date" />
        </div>
      )}
      <TextAreaField label="Return Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 4. STORE INSPECTION MODAL (QC QUARANTINE RELEASE + TAG PRINT) ----------------
export const StoreInspectionModal: React.FC<{
  target: StoreTxnRecord | null;
  onClose: () => void;
}> = ({ target, onClose }) => {
  const {
    allStoreTxns,
    allQcRecords,
    gateAndAuditRecords,
    items,
    financialYear,
    companyInfo,
    isAdmin,
    saveRecord,
    logAdminAudit,
    syncItemOperationalCounters,
    confirmAction,
    notify,
  } = useErp();
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [okQty, setOkQty] = useState('0');
  const [missedQty, setMissedQty] = useState('0');
  const [rejQty, setRejQty] = useState('0');
  const [scrapQty, setScrapQty] = useState('0');
  const [location, setLocation] = useState('Raw Material Area');
  const [rack, setRack] = useState('RM A-1');
  const [releaseBucket, setReleaseBucket] = useState<'RAW' | 'SFG' | 'FG'>('RAW');
  const [testCertNo, setTestCertNo] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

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

  useEffect(() => {
    if (!target) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === target.id) return;
    initSessionRef.current = target.id;
    const wh = parseStoreWarehouseMeta(target);
    setTxnDate(toIsoInputDate(target.txnDate) || todayIsoDate());
    setOkQty(String(target.acceptedQty || target.qty || 0));
    setMissedQty(String(target.missedQty || 0));
    setRejQty(String(target.rejectedQty || 0));
    setScrapQty(String(target.scrapQty || 0));
    setLocation(target.location || 'Raw Material Area');
    setRack(target.rack || 'RM A-1');
    setReleaseBucket(wh.warehouseBucket === 'SFG' ? 'SFG' : wh.warehouseBucket === 'FG' ? 'FG' : 'RAW');
    setTestCertNo(wh.testCertNo || '');
    setRemark(target.remark || '');
    setError(null);
  }, [target]);

  if (!target) return null;
  const isCompleted = String(target.status || '').toUpperCase() === 'COMPLETED';

  const handleInspect = async (andPrintTag: boolean) => {
    if (saving) return;
    if (isCompleted && !isAdmin) {
      setError(`Inspection ${target.docNo} is already completed and locked against duplicate updates.`);
      return;
    }
    const rawOk = Number(okQty || 0);
    const rawMissed = Number(missedQty || 0);
    const rawRej = Number(rejQty || 0);
    const rawScrap = Number(scrapQty || 0);
    if (parseStrictStoreDateMillis(txnDate) === null) {
      setError('Valid Inspection Date is required.');
      return;
    }
    if (rawOk < 0 || rawMissed < 0 || rawRej < 0 || rawScrap < 0) {
      setError('Inspection quantities (Accepted / Missed / Return / Scrap) cannot be negative.');
      return;
    }
    const splitCheck = validateBreakdownWithinLimit(
      [
        { label: 'Accepted', value: rawOk },
        { label: 'Missed', value: rawMissed },
        { label: 'Return/Rej', value: rawRej },
        { label: 'Scrap', value: rawScrap },
      ],
      Number(target.qty || 0),
      'Received Qty'
    );
    if (!splitCheck.valid) {
      setError(splitCheck.error || 'Invalid split quantities.');
      return;
    }
    const ok = roundQty(rawOk);
    const missed = roundQty(rawMissed);
    const rej = roundQty(rawRej);
    const scrap = roundQty(rawScrap);
    const prevOk = Number(target.acceptedQty || 0);
    if (isCompleted) {
      const okOverride = await confirmAction({
        title: 'Admin Override — Inspection?',
        message: `Inspection ${target.docNo} is already COMPLETED. Save net differential stock change (Accepted: ${prevOk} -> ${ok}) and log ADMIN_OVERRIDE?`,
        confirmLabel: 'Yes, Override',
        cancelLabel: 'No, Cancel',
        tone: 'warning',
      });
      if (!okOverride) return;
    }
    setSaving(true);
    try {
      const formattedDate = formatDateDmy(txnDate || todayIsoDate());
      const cleanLoc = location.trim() || 'Raw Material Area';
      const cleanRack = rack.trim() || 'RM A-1';
      const existingWh = parseStoreWarehouseMeta(target);
      const updatedLineText = mergeStoreWarehouseMeta(target.lineItemsText || '', {
        ...existingWh,
        warehouseBucket: ok > 0 ? releaseBucket : 'REJECTION',
        testCertNo: testCertNo.trim(),
        approvalState: 'APPROVED',
      });
      const updatedInspection: StoreTxnRecord = {
        ...target,
        txnDate: formattedDate,
        acceptedQty: ok,
        missedQty: missed,
        rejectedQty: rej,
        scrapQty: scrap,
        location: cleanLoc,
        rack: cleanRack,
        lineItemsText: updatedLineText,
        status: 'COMPLETED',
        remark: remark.trim(),
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        target.id,
        updatedInspection as unknown as Record<string, unknown>,
        'Store Inspection',
        target.docNo
      );

      // Reconcile matching GRN Quarantine status & authoritative Item Master stock atomically
      const linkedGrn = allStoreTxns.find(
        (g) =>
          g.txnType === 'GRN' &&
          (g.id === target.id || (target.challanInvNo && g.docNo.toLowerCase() === target.challanInvNo.toLowerCase()))
      );
      let optimisticList = allStoreTxns.map((x) => (x.id === updatedInspection.id ? updatedInspection : x));
      if (linkedGrn) {
        const linkedWh = parseStoreWarehouseMeta(linkedGrn);
        const updatedGrn: StoreTxnRecord = {
          ...linkedGrn,
          acceptedQty: ok,
          missedQty: missed,
          rejectedQty: rej,
          scrapQty: scrap,
          location: cleanLoc,
          rack: cleanRack,
          lineItemsText: mergeStoreWarehouseMeta(linkedGrn.lineItemsText || '', {
            ...linkedWh,
            warehouseBucket: ok > 0 ? releaseBucket : 'REJECTION',
            testCertNo: testCertNo.trim() || linkedWh.testCertNo,
            approvalState: 'APPROVED',
          }),
          status: 'COMPLETED',
        };
        if (linkedGrn.id !== target.id) {
          await saveRecord(
            FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            linkedGrn.id,
            updatedGrn as unknown as Record<string, unknown>,
            'Store GRN QC Release',
            linkedGrn.docNo
          );
        }
        optimisticList = optimisticList.map((x) => (x.id === linkedGrn.id ? updatedGrn : x));
      }
      const affectedItems = Array.from(
        new Set(
          [
            target.itemName,
            ...parseStoreLineItems(target).map((l) => l.itemName),
            ...(linkedGrn ? [linkedGrn.itemName, ...parseStoreLineItems(linkedGrn).map((l) => l.itemName)] : []),
          ]
            .map((s) => s.trim())
            .filter(Boolean)
        )
      );
      await syncItemOperationalCounters({
        storeTxns: optimisticList,
        reconcileStockItemNames: affectedItems,
      });
      const hasExistingScrap = gateAndAuditRecords.some(
        (g) => g.recordType === 'SCRAP_REGISTER' && g.refDocNo.trim().toLowerCase() === target.docNo.trim().toLowerCase()
      );
      if (scrap > 0 && target.itemName && !hasExistingScrap) {
        const scrDocNo = nextFyScopedDocNo(
          'SCR',
          financialYear,
          gateAndAuditRecords.filter((g) => g.recordType === 'SCRAP_REGISTER').map((g) => g.docNo),
          3
        );
        const matchedItem = items.find((it) => it.itemName.trim().toLowerCase() === target.itemName.trim().toLowerCase());
        await saveRecord(
          FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          null,
          {
            recordType: 'SCRAP_REGISTER',
            docNo: scrDocNo,
            entryDate: formattedDate,
            entryTime: '',
            partyName: target.partyName || '',
            vehicleNo: '',
            driverName: '',
            driverPhone: '',
            lrNo: '',
            refDocNo: target.docNo,
            itemName: target.itemName,
            alloyGrade: matchedItem?.materialGrade || '',
            qty: scrap,
            uom: target.uom || 'NOS',
            grossWeightKg: Number((scrap * (matchedItem?.weightKg || 0)).toFixed(3)),
            tareWeightKg: 0,
            netWeightKg: Number((scrap * (matchedItem?.weightKg || 0)).toFixed(3)),
            ratePerUnit: 0,
            totalValue: 0,
            expectedReturnDate: '',
            actualReturnDate: '',
            systemQty: 0,
            physicalQty: 0,
            varianceQty: 0,
            approvalStatus: 'NA',
            approvedBy: '',
            status: 'OPEN',
            remark: `Auto-logged from Store Inspection ${target.docNo}${remark.trim() ? ` • ${remark.trim()}` : ''}`,
          },
          'Scrap Register',
          scrDocNo
        );
      }
      if (isCompleted) {
        await logAdminAudit(
          'Store Inspection',
          'ADMIN_OVERRIDE',
          target.docNo,
          `Admin overrode completed Store Inspection ${target.docNo} (Accepted: ${prevOk} -> ${ok})`
        );
      }
      const inspIdx = optimisticList.findIndex((x) => x.id === target.id);
      if (inspIdx >= 0) optimisticList[inspIdx] = updatedInspection;

      // Sync unified Inward QC record so Quality & Store share one completion state
      const grnRefDocNo = (linkedGrn?.docNo || (target.txnType === 'GRN' ? target.docNo : target.challanInvNo) || '').trim();
      if (linkedGrn || target.txnType === 'GRN') {
        const existingInwardQc = allQcRecords.find(
          (q) =>
            (q.qcModule === 'INWARD_QC' || q.testCategory === 'INWARD_QC') &&
            ((q.refDocNo || '').trim().toLowerCase() === grnRefDocNo.toLowerCase() ||
              (q.refDocNo || '').trim().toLowerCase() === (target.docNo || '').trim().toLowerCase())
        );
        const inwardReportNo =
          existingInwardQc?.reportNo ||
          nextFyScopedDocNo(
            'IQC',
            financialYear,
            allQcRecords.map((q) => q.reportNo),
            3
          );
        await saveRecord(
          FIRESTORE_COLLECTIONS.QC_RECORDS,
          existingInwardQc?.id || null,
          {
            reportNo: inwardReportNo,
            inspectionDate: formattedDate,
            qcModule: 'INWARD_QC',
            subStatus: 'INWARD_DONE',
            testCategory: 'INWARD_QC',
            testMethod: 'STORE_INSPECTION_SYNC',
            refDocNo: grnRefDocNo || target.docNo,
            productName: linkedGrn?.itemName || target.itemName,
            partyName: linkedGrn?.partyName || target.partyName,
            batchNo: linkedGrn?.heatBatchNo || target.heatBatchNo,
            inspectedQty: Number(linkedGrn?.qty || target.qty || 0),
            acceptedQty: ok,
            rejectedQty: roundQty(rej + scrap),
            result: rej + scrap > 0 && ok === 0 ? 'FAIL' : 'PASS',
            detailsJson: JSON.stringify({
              grnId: linkedGrn?.id || target.id,
              grnType: linkedGrn?.grnType || target.grnType,
              poNo: linkedGrn?.poNo || target.poNo,
              challanNo: linkedGrn?.challanInvNo || target.challanInvNo,
              location: `${cleanLoc} / ${cleanRack}`,
              uom: linkedGrn?.uom || target.uom,
              shortQty: missed,
              scrapQty: scrap,
            }),
            remarks: remark.trim() || `Synced from Store Inspection ${target.docNo}`,
          },
          'Inward QC Sync',
          inwardReportNo
        );
      }

      await syncItemOperationalCounters({ storeTxns: optimisticList });

      notify(
        `${isCompleted ? 'Admin Override saved' : 'Inspection completed'} for ${target.docNo} (Accepted: ${ok}, Missed: ${missed}, Return: ${rej}, Scrap: ${scrap}).`,
        'success'
      );
      if (andPrintTag) {
        openOfficialGvplIirTagPrint({ ...updatedInspection, qty: ok > 0 ? ok : updatedInspection.qty }, companyInfo);
      }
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
      subtitle={`${target.itemName} • Batch: ${target.heatBatchNo || '-'} • Total Received: ${target.qty}`}
      maxWidthClass="max-w-xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <button
            type="button"
            disabled={saving}
            onClick={() => void handleInspect(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md bg-blue-600 text-white hover:bg-blue-700 disabled:opacity-50"
          >
            <Printer className="w-3.5 h-3.5" />
            Save &amp; Print QC Ok Tag
          </button>
          <SaveActionButton
            saving={saving}
            label={isCompleted && isAdmin ? 'Admin Override' : 'Complete Inspection'}
            onClick={() => void handleInspect(false)}
          />
        </>
      }
    >
      <InlineFormError message={error} />
      {isCompleted && isAdmin && (
        <div className="p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/40 text-xs text-amber-700 dark:text-amber-300">
          <strong>Admin Override Mode:</strong> This inspection is already completed. Saving will ask for confirmation, apply only the net stock difference, and log <code className="font-mono font-bold">ADMIN_OVERRIDE</code>.
        </div>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Trans. Date *" value={txnDate} onChange={setTxnDate} type="date" />
        <SearchableSelect
          label="Destination Location / Rack *"
          value={rack}
          options={storeLocations}
          onChange={(v, opt) => {
            setRack(v);
            if (opt?.sublabel) setLocation(opt.sublabel);
          }}
          allowCustom
        />
      </div>
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
        <Field label="Accepted (For Store) *" value={okQty} onChange={setOkQty} type="number" />
        <Field label="Missed Qty" value={missedQty} onChange={setMissedQty} type="number" />
        <Field label="Return / Rej Qty" value={rejQty} onChange={setRejQty} type="number" />
        <Field label="Scrap Qty" value={scrapQty} onChange={setScrapQty} type="number" />
      </div>
      {(() => {
        const entered = roundQty((Number(okQty) || 0) + (Number(missedQty) || 0) + (Number(rejQty) || 0) + (Number(scrapQty) || 0));
        const maxQ = Number(target.qty || 0);
        const over = maxQ > 0 && entered > maxQ + 0.001;
        return (
          <div className={`px-3 py-1.5 rounded-md border text-[11px] font-mono flex items-center justify-between ${over ? 'bg-rose-500/10 border-rose-500/40 text-rose-600' : 'bg-[var(--gvpl-header)] border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}>
            <span>Split Total: <strong>{entered}</strong> / Received: <strong>{maxQ}</strong></span>
            <span>{over ? `Over by ${roundQty(entered - maxQ)}` : `Remaining: ${roundQty(Math.max(0, maxQ - entered))}`}</span>
          </div>
        );
      })()}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <SelectField
          label="Release Warehouse Bucket *"
          value={releaseBucket}
          options={[
            { value: 'RAW', label: 'RAW (Approved Raw Store)' },
            { value: 'SFG', label: 'SFG (Semi-Finished Store)' },
            { value: 'FG', label: 'FG (Finished Goods Store)' },
          ]}
          onChange={(v) => setReleaseBucket(v as 'RAW' | 'SFG' | 'FG')}
        />
        <Field label="Test Cert / MTC No." value={testCertNo} onChange={setTestCertNo} placeholder="e.g. MTC/3.1/204" mono />
      </div>
      <TextAreaField label="Inspection Remark" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};
