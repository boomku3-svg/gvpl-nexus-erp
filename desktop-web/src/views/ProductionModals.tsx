import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { PackageCheck, Plus, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { roundQty } from '../lib/erpValidation';
import {
  computeNextPrcCountersAfterStageLog,
  computeOpenChallanCapacityForPrcProcess,
  resolveVendorContractRate,
  validateOutsourceChallan,
  validatePrcRecord,
  validateProcessMaster,
  validateReasonMaster,
  validateReceiveJobworkInput,
} from '../lib/productionValidation';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import { GuidedFormStepper } from '../components/GuidedFormStepper';
import { ConflictDiffModal } from '../components/ConflictDiffModal';
import {
  analyzeEditConflict,
  applyConflictResolutions,
  createConflictBaseline,
  PRC_ORDER_DIFF_FIELDS,
  type ConflictAnalysisResult,
  type ConflictBaselineSnapshot,
  type FieldDiffItem,
} from '../lib/conflictDiffEngine';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  GVPL_STAGE_ORDER,
  nextOutsourceChallanNumber,
  nextPrcNumber,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type OutsourceChallanRecord,
  type PrcRecord,
} from '../types/erp';
import {
  DEFAULT_OUTSOURCE_SCO_META,
  mergeOutsourceScoMeta,
  parseOutsourceScoMeta,
  resolveTransactionApproval,
  stripOutsourceScoMeta,
} from '../lib/enterpriseUpgradeEngine';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import { buildV2vChildChallanPayload, computeV2vCarriedMaterialValue } from '../lib/v2vTransferEngine';

// ---------------- 1. NEW / EDIT PRC MODAL ----------------
export interface PrcModalPrefill {
  productName?: string;
  qty?: number;
  customerName?: string;
  valveCategory?: string;
  prcType?: 'REGULAR' | 'REWORK';
  mfgRoute?: 'REGULAR' | 'NPD';
  soNo?: string;
  remark?: string;
}

interface PrcEditorModalProps {
  open: boolean;
  editing: PrcRecord | null;
  prefill?: PrcModalPrefill | null;
  onClose: () => void;
}

export const PrcEditorModal: React.FC<PrcEditorModalProps> = ({ open, editing, prefill, onClose }) => {
  const {
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    items,
    bomDefinitions,
    parties,
    configMasters,
    financialYear,
    saveRecord,
    navigateToMasterCreator,
    confirmAction,
    notify,
  } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);

  const [prcNo, setPrcNo] = useState('');
  const [prcDate, setPrcDate] = useState(todayIsoDate());
  const [targetDate, setTargetDate] = useState(todayIsoDate());
  const [customerName, setCustomerName] = useState('SELF');
  const [soNo, setSoNo] = useState('');
  const [soDate, setSoDate] = useState('');
  const [allocationTarget, setAllocationTarget] = useState<'' | 'SALES_ORDER' | 'GENERAL_STOCK'>('');
  const [soLineKey, setSoLineKey] = useState('');
  const [allocatedSerials, setAllocatedSerials] = useState('');
  const [custPoNo, setCustPoNo] = useState('');
  const [productName, setProductName] = useState('');
  const [valveCategory, setValveCategory] = useState('FORGED');
  const [mfgRoute, setMfgRoute] = useState('REGULAR');
  const [prcType, setPrcType] = useState<'REGULAR' | 'REWORK'>('REGULAR');
  const [batchNo, setBatchNo] = useState('');
  const [heatNo, setHeatNo] = useState('');
  const [qty, setQty] = useState('100');
  const [completedQty, setCompletedQty] = useState('0');
  const [currentStage, setCurrentStage] = useState('Cutting');
  const [status, setStatus] = useState<PrcRecord['status']>('PLANNING');
  const [revisionNo, setRevisionNo] = useState('R0');
  const [instruction, setInstruction] = useState('');
  const [remark, setRemark] = useState('');
  const [orderValue, setOrderValue] = useState('0');
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const prcSessionKey = open ? `prc_editor:${editing?.id || prefill?.soNo || 'new'}` : '';

  const processOptions = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [configMasters]);

  const customerOptions = useMemo<SearchableOption[]>(() => {
    const base: SearchableOption[] = [
      { value: 'SELF', label: 'SELF (Stock Production)', sublabel: 'Internal stock order', badge: 'SELF' },
    ];
    parties
      .filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'BOTH')
      .forEach((p) => {
        base.push({
          value: p.companyName,
          label: p.companyName,
          sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
          badge: p.partyCode || 'CUST',
          keywords: `${p.contactPerson} ${p.mobile} ${p.state}`,
        });
      });
    return base;
  }, [parties]);

  const itemOptions = useMemo<SearchableOption[]>(() => {
    return items
      .filter((i) => i.itemType !== 'PRODUCT_GROUP')
      .map((i) => ({
        value: i.itemName,
        label: i.itemName,
        sublabel: [i.itemCode, i.materialGrade, i.category].filter(Boolean).join(' • '),
        badge: `Stk: ${i.stockQty || 0} ${i.uom || 'NOS'}`,
        keywords: `${i.itemType} ${i.hsnCode} ${i.makeBrand}`,
      }));
  }, [items]);

  const resetCleanPrcForm = useCallback(() => {
    const autoNo = editing ? editing.prcNo : nextPrcNumber(allPrcOrders, financialYear);
    const preItem = prefill?.productName
      ? items.find((i) => i.itemName.trim().toLowerCase() === prefill.productName?.trim().toLowerCase())
      : undefined;
    const defaultQty = prefill?.qty && prefill.qty > 0 ? prefill.qty : 100;
    const init = editing
      ? {
          prcNo: editing.prcNo,
          prcDate: editing.prcDate || todayIsoDate(),
          targetDate: editing.targetDate || editing.prcDate || todayIsoDate(),
          customerName: editing.customerName || 'SELF',
          soNo: editing.soNo || '',
          soDate: editing.soDate || '',
          allocationTarget: (editing.allocationTarget || (editing.soNo ? 'SALES_ORDER' : 'GENERAL_STOCK')) as '' | 'SALES_ORDER' | 'GENERAL_STOCK',
          soLineKey: editing.soLineKey || '',
          allocatedSerials: editing.allocatedSerials || '',
          custPoNo: editing.custPoNo || '',
          productName: editing.productName || '',
          valveCategory: editing.valveCategory || 'FORGED',
          mfgRoute: editing.mfgRoute || 'REGULAR',
          prcType: (editing.prcType as 'REGULAR' | 'REWORK') || 'REGULAR',
          batchNo: editing.batchNo || '',
          heatNo: editing.heatNo || '',
          qty: String(editing.qty ?? 100),
          completedQty: String(editing.completedQty ?? 0),
          currentStage: editing.currentStage || 'Cutting',
          status: editing.status || ('PLANNING' as PrcRecord['status']),
          revisionNo: editing.revisionNo || 'R0',
          instruction: editing.instruction || '',
          remark: editing.remark || '',
          orderValue: String(editing.orderValue ?? 0),
        }
      : {
          prcNo: autoNo,
          prcDate: todayIsoDate(),
          targetDate: todayIsoDate(),
          customerName: prefill?.customerName || 'SELF',
          soNo: prefill?.soNo || '',
          soDate: '',
          allocationTarget: (prefill?.soNo ? 'SALES_ORDER' : 'GENERAL_STOCK') as '' | 'SALES_ORDER' | 'GENERAL_STOCK',
          soLineKey: '',
          allocatedSerials: '',
          custPoNo: '',
          productName: prefill?.productName || '',
          valveCategory: prefill?.valveCategory || (preItem?.category?.toUpperCase().includes('CAST') ? 'CAST' : 'FORGED'),
          mfgRoute: prefill?.mfgRoute || 'REGULAR',
          prcType: prefill?.prcType || ('REGULAR' as const),
          batchNo: `B-${autoNo.split('/').pop() || '01'}`,
          heatNo: '',
          qty: String(defaultQty),
          completedQty: '0',
          currentStage: 'Cutting',
          status: 'PLANNING' as PrcRecord['status'],
          revisionNo: 'R0',
          instruction: prefill?.mfgRoute === 'NPD' ? 'NPD Sample Development Batch' : '',
          remark: prefill?.remark || '',
          orderValue: String(preItem ? Math.round((preItem.price || 0) * defaultQty) : 0),
        };
    setPrcNo(init.prcNo);
    setPrcDate(init.prcDate);
    setTargetDate(init.targetDate);
    setCustomerName(init.customerName);
    setSoNo(init.soNo);
    setSoDate(init.soDate);
    setAllocationTarget(init.allocationTarget);
    setSoLineKey(init.soLineKey);
    setAllocatedSerials(init.allocatedSerials);
    setCustPoNo(init.custPoNo);
    setProductName(init.productName);
    setValveCategory(init.valveCategory);
    setMfgRoute(init.mfgRoute);
    setPrcType(init.prcType);
    setBatchNo(init.batchNo);
    setHeatNo(init.heatNo);
    setQty(init.qty);
    setCompletedQty(init.completedQty);
    setCurrentStage(init.currentStage);
    setStatus(init.status);
    setRevisionNo(init.revisionNo);
    setInstruction(init.instruction);
    setRemark(init.remark);
    setOrderValue(init.orderValue);
    setDraftRestoredAt(null);
    baselineRef.current = JSON.stringify(init);
  }, [editing, prefill, financialYear, allPrcOrders, items]);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === prcSessionKey) return;
    initSessionRef.current = prcSessionKey;
    setFormError(null);
    resetCleanPrcForm();
    const stored = loadLocalDraft<Record<string, unknown>>(prcSessionKey);
    if (stored?.data) {
      const d = stored.data;
      if (typeof d.prcNo === 'string') setPrcNo(d.prcNo);
      if (typeof d.prcDate === 'string') setPrcDate(d.prcDate);
      if (typeof d.targetDate === 'string') setTargetDate(d.targetDate);
      if (typeof d.customerName === 'string') setCustomerName(d.customerName);
      if (typeof d.soNo === 'string') setSoNo(d.soNo);
      if (typeof d.soDate === 'string') setSoDate(d.soDate);
      if (typeof d.custPoNo === 'string') setCustPoNo(d.custPoNo);
      if (typeof d.productName === 'string') setProductName(d.productName);
      if (typeof d.valveCategory === 'string') setValveCategory(d.valveCategory);
      if (typeof d.mfgRoute === 'string') setMfgRoute(d.mfgRoute);
      if (d.prcType === 'REGULAR' || d.prcType === 'REWORK') setPrcType(d.prcType);
      if (typeof d.batchNo === 'string') setBatchNo(d.batchNo);
      if (typeof d.heatNo === 'string') setHeatNo(d.heatNo);
      if (typeof d.qty === 'string') setQty(d.qty);
      if (typeof d.completedQty === 'string') setCompletedQty(d.completedQty);
      if (typeof d.currentStage === 'string') setCurrentStage(d.currentStage);
      if (typeof d.status === 'string') setStatus(d.status as PrcRecord['status']);
      if (typeof d.revisionNo === 'string') setRevisionNo(d.revisionNo);
      if (typeof d.instruction === 'string') setInstruction(d.instruction);
      if (typeof d.remark === 'string') setRemark(d.remark);
      if (typeof d.orderValue === 'string') setOrderValue(d.orderValue);
      setDraftRestoredAt(stored.updatedAt);
    }
  }, [open, prcSessionKey, resetCleanPrcForm]);

  const prcSnapshot = useMemo(
    () => ({
      prcNo, prcDate, targetDate, customerName, soNo, soDate, custPoNo, productName,
      valveCategory, mfgRoute, prcType, batchNo, heatNo, qty, completedQty,
      currentStage, status, revisionNo, instruction, remark, orderValue,
    }),
    [
      prcNo, prcDate, targetDate, customerName, soNo, soDate, custPoNo, productName,
      valveCategory, mfgRoute, prcType, batchNo, heatNo, qty, completedQty,
      currentStage, status, revisionNo, instruction, remark, orderValue,
    ]
  );

  const [prcStep, setPrcStep] = useState(0);
  const [prcDraftSavedAt, setPrcDraftSavedAt] = useState<number | null>(null);
  const prcBaselineRef = useRef<ConflictBaselineSnapshot<Record<string, unknown>> | null>(null);
  const [prcConflictAnalysis, setPrcConflictAnalysis] = useState<ConflictAnalysisResult | null>(null);
  const [prcPendingPayload, setPrcPendingPayload] = useState<Record<string, unknown> | null>(null);

  useEffect(() => {
    if (!open || !editing?.id) {
      prcBaselineRef.current = null;
      setPrcConflictAnalysis(null);
      setPrcPendingPayload(null);
      return;
    }
    prcBaselineRef.current = createConflictBaseline({
      entityType: 'PRC',
      entityId: editing.id,
      label: editing.prcNo || editing.id,
      record: editing as unknown as Record<string, unknown>,
    });
  }, [open, editing?.id]);

  useDraftAutoSave({
    open,
    draftKey: prcSessionKey,
    sessionKey: prcSessionKey,
    snapshot: prcSnapshot,
    baselineRef,
    onSavedAt: setPrcDraftSavedAt,
  });

  const handleProductChange = (val: string) => {
    setProductName(val);
    const match = items.find((i) => i.itemName.trim().toLowerCase() === val.trim().toLowerCase());
    if (match) {
      if (match.category?.toUpperCase().includes('CAST')) setValveCategory('CAST');
      const q = Number(qty) || 0;
      if (match.price > 0 && q > 0) {
        setOrderValue(String(Math.round(match.price * q)));
      }
    }
  };

  const handleSave = async () => {
    if (saving) return;
    const parsedQty = Number(qty);
    const parsedDone = Number(completedQty);
    const parsedOrderVal = Number(orderValue);
    const check = validatePrcRecord({
      prcNo,
      prcDate,
      targetDate,
      soDate,
      productName,
      qty: Number.isFinite(parsedQty) ? parsedQty : 0,
      completedQty: Number.isFinite(parsedDone) ? parsedDone : -1,
      orderValue: orderValue.trim() ? (Number.isFinite(parsedOrderVal) ? parsedOrderVal : -1) : 0,
      status,
      existingPrcs: allPrcOrders,
      editingId: editing?.id,
      qcRecords: allQcRecords,
      outsourceChallans: allOutsourceChallans,
    });
    if (!check.valid) {
      const msg = check.errors[0] || 'Invalid PRC entry.';
      setFormError(check.errors.join(' '));
      notify(msg, 'error');
      return;
    }
    if (check.warnings.length > 0) {
      const proceed = await confirmAction({
        title: `Complete ${prcNo.trim()} with Open Tickets?`,
        message: `${check.warnings.join(' ')} Mark PRC COMPLETED anyway?`,
        confirmLabel: 'Yes, Save Completed',
        cancelLabel: 'Review',
        tone: 'danger',
      });
      if (!proceed) return;
    }
    setFormError(null);
    setSaving(true);
    try {
      const seedPrc = {
        ...(editing || ({} as PrcRecord)),
        productName: productName.trim(),
        qty: parsedQty,
        currentStage,
      } as PrcRecord;
      const requiredMaterialsJson =
        editing?.requiredMaterialsJson ||
        serializePrcRequiredMaterials(buildDefaultPrcMaterials(seedPrc, items, bomDefinitions));
      const processRouteJson =
        editing?.processRouteJson ||
        serializePrcProcessRoute(buildDefaultPrcRoute(seedPrc, items, bomDefinitions, configMasters));
      if (requiredMaterialsJson.length > 24000 || processRouteJson.length > 12000) {
        setFormError('PRC materials or process route data is too large to save. Reduce line items.');
        return;
      }
      const payload: Record<string, unknown> = {
        prcNo: prcNo.trim(),
        prcDate: prcDate.trim() || todayIsoDate(),
        targetDate: targetDate.trim() || prcDate.trim() || todayIsoDate(),
        customerName: customerName.trim() || 'SELF',
        soNo: soNo.trim(),
        soDate: soDate.trim(),
        custPoNo: custPoNo.trim(),
        productName: productName.trim(),
        valveCategory,
        mfgRoute,
        prcType,
        batchNo: batchNo.trim(),
        heatNo: heatNo.trim(),
        qty: parsedQty,
        completedQty: parsedDone,
        rejectedQty: editing?.rejectedQty || 0,
        currentStage,
        pendingQcQty: editing?.pendingQcQty || 0,
        stageStockQty: editing ? editing.stageStockQty : parsedQty,
        status,
        revisionNo: revisionNo.trim() || 'R0',
        instruction: instruction.trim(),
        remark: remark.trim(),
        orderValue: Number(orderValue) || 0,
        requiredMaterialsJson,
        processRouteJson,
        issuedQty: editing?.issuedQty || 0,
        allocationTarget: allocationTarget || (soNo.trim() ? 'SALES_ORDER' : 'GENERAL_STOCK'),
        soLineKey: soLineKey.trim(),
        allocatedSerials: allocatedSerials.trim(),
      };

      if (editing?.id && prcBaselineRef.current) {
        const liveServer = allPrcOrders.find((p) => p.id === editing.id);
        if (liveServer) {
          const analysis = analyzeEditConflict({
            baseline: prcBaselineRef.current,
            localRecord: payload,
            serverRecord: liveServer as unknown as Record<string, unknown>,
            fieldSpecs: PRC_ORDER_DIFF_FIELDS,
          });
          if (analysis.hasConflict) {
            setPrcPendingPayload(payload);
            setPrcConflictAnalysis(analysis);
            setSaving(false);
            return;
          }
        }
      }

      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        editing?.id || null,
        payload,
        'Production',
        prcNo.trim()
      );
      clearLocalDraft(prcSessionKey);
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save PRC.');
    } finally {
      setSaving(false);
    }
  };

  const handleApplyPrcConflictMerge = async (resolvedItems: FieldDiffItem[]) => {
    if (!editing?.id || !prcPendingPayload) return;
    const liveServer = allPrcOrders.find((p) => p.id === editing.id);
    if (!liveServer) {
      setPrcConflictAnalysis(null);
      return;
    }
    const merged = applyConflictResolutions(
      liveServer as unknown as Record<string, unknown>,
      resolvedItems,
      prcPendingPayload
    );
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        editing.id,
        merged,
        'Production',
        prcNo.trim()
      );
      clearLocalDraft(prcSessionKey);
      setPrcConflictAnalysis(null);
      setPrcPendingPayload(null);
      notify('Merged PRC updates saved cleanly.');
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save merged PRC.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Edit' : 'Add'} Production Route Card (PRC)`}
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label={editing ? 'Update PRC' : 'Create PRC'} onClick={handleSave} />
        </>
      }
    >
      <GuidedFormStepper
        steps={[
          {
            id: 'order',
            label: 'Order & Spec',
            description: 'PRC number, dates, customer, and valve product',
            completed: Boolean(prcNo.trim() && productName.trim()),
          },
          {
            id: 'heat',
            label: 'Heat & Qty',
            description: 'Heat/cast traceability, batch, and target order quantity',
            completed: Boolean(Number(qty) > 0),
          },
          {
            id: 'route',
            label: 'Route & Stage',
            description: 'Valve route, current shop-floor stage, and status',
            completed: Boolean(currentStage),
          },
          {
            id: 'notes',
            label: 'Notes & Save',
            description: 'Work instructions, remarks, and conflict-safe commit',
          },
        ]}
        activeStep={prcStep}
        onStepChange={setPrcStep}
        lastSavedAt={prcDraftSavedAt ?? draftRestoredAt}
      />
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(prcSessionKey);
          resetCleanPrcForm();
        }}
      />
      <InlineFormError message={formError} />
      <ConflictDiffModal
        open={Boolean(prcConflictAnalysis)}
        analysis={prcConflictAnalysis}
        saving={saving}
        onApplyMerge={(items) => void handleApplyPrcConflictMerge(items)}
        onCancel={() => {
          setPrcConflictAnalysis(null);
          setPrcPendingPayload(null);
        }}
      />
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="PRC Number *" value={prcNo} onChange={setPrcNo} mono />
        <Field label="PRC Date *" value={prcDate} onChange={setPrcDate} type="date" />
        <Field label="Target Date" value={targetDate} onChange={setTargetDate} type="date" />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <SearchableSelect
          label="Customer *"
          value={customerName}
          options={customerOptions}
          onChange={setCustomerName}
          placeholder="Select Customer or SELF Stock..."
          searchPlaceholder="Search customer name, city, GSTIN..."
          allowCustom
          addNewLabel="+ Add Customer"
          onAddNew={(query) =>
            setQuickAddTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'CUSTOMER' })
          }
        />
        <SearchableSelect
          label="Product / Valve Item (from Item Master) *"
          value={productName}
          options={itemOptions}
          onChange={handleProductChange}
          placeholder="Search Finish Goods / Semi Finish..."
          searchPlaceholder="Search item name, code, grade, HSN..."
          allowCustom
          addNewLabel="+ Add New Item in Item Master"
          onAddNew={(query) =>
            setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'FINISH_GOODS' })
          }
        />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <Field label="SO No." value={soNo} onChange={setSoNo} mono placeholder="SO/26-27/..." />
        <Field label="SO Date" value={soDate} onChange={setSoDate} type="date" />
        <Field label="Customer PO No." value={custPoNo} onChange={setCustPoNo} mono />
        <Field label="Revision No." value={revisionNo} onChange={setRevisionNo} mono />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <SelectField
          label="Allocation Target"
          value={allocationTarget || (soNo.trim() ? 'SALES_ORDER' : 'GENERAL_STOCK')}
          options={[
            { value: 'SALES_ORDER', label: 'Sales Order' },
            { value: 'GENERAL_STOCK', label: 'General Stock' },
          ]}
          onChange={(v) => setAllocationTarget(v as 'SALES_ORDER' | 'GENERAL_STOCK')}
        />
        <Field label="SO Line Key" value={soLineKey} onChange={setSoLineKey} mono placeholder="SO/26-27/001#L1" />
        <Field label="Allocated Valve Serials" value={allocatedSerials} onChange={setAllocatedSerials} mono placeholder="G260001, G260002" />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <Field label="Order Qty *" value={qty} onChange={setQty} type="number" />
        <Field label="Completed Qty" value={completedQty} onChange={setCompletedQty} type="number" />
        <SelectField label="Mfg. Route" value={mfgRoute} options={['REGULAR', 'NPD']} onChange={setMfgRoute} />
        <SelectField
          label="PRC Type"
          value={prcType}
          options={['REGULAR', 'REWORK']}
          onChange={(v) => setPrcType(v as 'REGULAR' | 'REWORK')}
        />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <SelectField label="Valve Category" value={valveCategory} options={['FORGED', 'CAST']} onChange={setValveCategory} />
        <SearchableSelect
          label="Current Stage"
          value={currentStage}
          options={processOptions.map((p) => ({ value: p, label: p }))}
          onChange={setCurrentStage}
          placeholder="Search stage..."
          allowCustom
          addNewLabel="+ Add Process Stage"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('PRC Form', 'PRODUCTION', 'PROCESS_MASTER');
          }}
        />
        <SelectField
          label="Status"
          value={status}
          options={['PLANNING', 'IN_PROGRESS', 'ON_HOLD', 'COMPLETED', 'SHORT_CLOSED']}
          onChange={(v) => setStatus(v as PrcRecord['status'])}
        />
        <Field label="Order Value (INR)" value={orderValue} onChange={setOrderValue} type="number" />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Batch No." value={batchNo} onChange={setBatchNo} mono placeholder="e.g. CE005" />
        <Field label="Heat No." value={heatNo} onChange={setHeatNo} mono placeholder="e.g. HT-A105-16" />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <TextAreaField
          label="Production Instruction"
          value={instruction}
          onChange={setInstruction}
          rows={2}
          placeholder="Special machining / IBR / API 598 test instructions..."
        />
        <TextAreaField
          label="Remark"
          value={remark}
          onChange={setRemark}
          rows={2}
          placeholder="e.g. PACKING LOOSE, urgent dispatch..."
        />
      </div>
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'CUSTOMER') {
            setCustomerName(createdValue);
          } else if (meta?.targetType === 'SUB_ITEM') {
            handleProductChange(createdValue);
          }
          setQuickAddTarget(null);
        }}
      />
    </>
  );
};

// ---------------- 2. ADD / EDIT OUTSOURCE JOBWORK CHALLAN MODAL ----------------
interface ChallanDraftLine {
  prcNo: string;
  productName: string;
  batchNo: string;
  processName: string;
  challanQty: string;
  rate: string;
  materialWeight: string;
  materialPrice: string;
  preProcessCost: string;
  hsnCode: string;
  materialGrade: string;
  descriptionOfGoods: string;
}

interface OutsourceChallanModalProps {
  open: boolean;
  editing: OutsourceChallanRecord | null;
  prefillPrc?: PrcRecord | null;
  onClose: () => void;
}

export const OutsourceChallanModal: React.FC<OutsourceChallanModalProps> = ({
  open,
  editing,
  prefillPrc,
  onClose,
}) => {
  const {
    allOutsourceChallans,
    allPrcOrders,
    parties,
    items,
    vendorRates,
    configMasters,
    financialYear,
    webAppSettings,
    currentMember,
    user,
    saveRecord,
    navigateToMasterCreator,
    notify,
  } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [quickAddState, setQuickAddState] = useState<{ target: QuickAddTarget; lineIdx?: number } | null>(null);

  const [challanNo, setChallanNo] = useState('');
  const [challanDate, setChallanDate] = useState(todayIsoDate());
  const [deliveryDate, setDeliveryDate] = useState(todayIsoDate());
  const [vendorName, setVendorName] = useState('');
  const [transportName, setTransportName] = useState('CHAUDHARY PARCEL');
  const [vehicleNo, setVehicleNo] = useState('');
  const [remark, setRemark] = useState('');
  const [scoNo, setScoNo] = useState('');
  const [dcNo, setDcNo] = useState('');
  const [sacCode, setSacCode] = useState('998821');
  const [gstPercent, setGstPercent] = useState('18');
  const [conversionFactor, setConversionFactor] = useState('1');
  const [salesOrderRef, setSalesOrderRef] = useState('');
  const [mrpRef, setMrpRef] = useState('');
  const [lotHeatNo, setLotHeatNo] = useState('');
  const [includeCost, setIncludeCost] = useState(true);
  const [lines, setLines] = useState<ChallanDraftLine[]>([]);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const outsourceSessionKey = open ? `outsource_challan:${editing?.id || prefillPrc?.id || 'new'}` : '';

  const processOptions = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER.slice(1), ...custom]));
  }, [configMasters]);

  const hsnOptions = useMemo<SearchableOption[]>(() => {
    const list = configMasters
      .filter((c) => c.masterType === 'HSN' && c.status === 'ACTIVE')
      .map((c) => ({
        value: c.code || c.name,
        label: c.code ? `${c.code} — ${c.name}` : c.name,
        badge: `${c.numericA}%`,
      }));
    if (!list.some((h) => h.value === '73261990')) {
      list.unshift({ value: '73261990', label: '73261990 — Forged Steel Articles', badge: '18%' });
    }
    return list;
  }, [configMasters]);

  const gradeOptions = useMemo<SearchableOption[]>(() => {
    return configMasters
      .filter((c) => c.masterType === 'MATERIAL_GRADE' && c.status === 'ACTIVE')
      .map((c) => ({
        value: c.name,
        label: c.name,
        sublabel: c.code || c.category || 'Material Grade',
      }));
  }, [configMasters]);

  const vendorOptions = useMemo<SearchableOption[]>(() => {
    const filtered = parties.filter((p) => p.partyType === 'VENDOR' || p.partyType === 'SUPPLIER' || p.partyType === 'BOTH');
    const source = filtered.length ? filtered : parties;
    return source.map((p) => ({
      value: p.companyName,
      label: p.companyName,
      sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
      badge: p.partyType,
      keywords: `${p.vendorProcesses} ${p.contactPerson}`,
    }));
  }, [parties]);

  const transportOptions = useMemo<SearchableOption[]>(() => {
    const list = configMasters
      .filter((c) => c.masterType === 'TRANSPORT' && c.status === 'ACTIVE')
      .map((c) => ({
        value: c.name,
        label: c.name,
        sublabel: c.subtitle || c.details || '',
        badge: c.code || 'TRANS',
      }));
    if (!list.some((t) => t.value.toUpperCase() === 'CHAUDHARY PARCEL')) {
      list.unshift({ value: 'CHAUDHARY PARCEL', label: 'CHAUDHARY PARCEL', sublabel: 'Default GVPL Carrier', badge: 'TR' });
    }
    return list;
  }, [configMasters]);

  const prcOptions = useMemo<SearchableOption[]>(() => {
    return allPrcOrders
      .filter((p) => p.status !== 'SHORT_CLOSED')
      .map((p) => ({
        value: p.prcNo,
        label: `${p.prcNo} — ${p.productName}`,
        sublabel: `Stage: ${p.currentStage} • Batch: ${p.batchNo || '-'} • Customer: ${p.customerName}`,
        badge: `Qty: ${p.qty}`,
        keywords: `${p.heatNo} ${p.valveCategory}`,
      }));
  }, [allPrcOrders]);

  const makeLineFromPrc = (prc?: PrcRecord | null): ChallanDraftLine => {
    const matchedItem = prc
      ? items.find((i) => i.itemName.trim().toLowerCase() === prc.productName.trim().toLowerCase())
      : undefined;
    return {
      prcNo: prc?.prcNo || '',
      productName: prc?.productName || '',
      batchNo: prc?.batchNo || '',
      processName: prc?.currentStage && prc.currentStage !== 'Final Inspection' ? prc.currentStage : 'Forging',
      challanQty: String(prc ? Math.max(1, (prc.qty || 0) - (prc.completedQty || 0)) : 100),
      rate: '0',
      materialWeight: String(matchedItem?.weightKg || 0.996),
      materialPrice: String(matchedItem?.price || 77),
      preProcessCost: '0',
      hsnCode: matchedItem?.hsnCode || '73261990',
      materialGrade: matchedItem?.materialGrade || 'ASTM A 105',
      descriptionOfGoods: 'Forged Artical',
    };
  };

  const resetCleanOutsourceForm = useCallback(() => {
    const parsedSco = editing ? parseOutsourceScoMeta(editing) : null;
    const initChallanNo = editing?.challanNo || nextOutsourceChallanNumber(allOutsourceChallans, financialYear);
    const init = editing
      ? {
          challanNo: editing.challanNo,
          challanDate: editing.challanDate || todayIsoDate(),
          deliveryDate: editing.deliveryDate || editing.challanDate || todayIsoDate(),
          vendorName: editing.vendorName || '',
          transportName: editing.transportName || 'CHAUDHARY PARCEL',
          vehicleNo: editing.vehicleNo || '',
          remark: stripOutsourceScoMeta(editing.remark),
          scoNo: parsedSco?.scoNo || editing.challanNo,
          dcNo: parsedSco?.dcNo || editing.challanNo,
          sacCode: parsedSco?.sacCode || '998821',
          gstPercent: String(parsedSco?.gstPercent ?? 18),
          conversionFactor: String(parsedSco?.conversionFactor ?? 1),
          salesOrderRef: parsedSco?.salesOrderRef || '',
          mrpRef: parsedSco?.mrpRef || '',
          lotHeatNo: parsedSco?.lotHeatNo || editing.batchNo || '',
          includeCost: parsedSco?.includeCost ?? true,
          lines: [
            {
              prcNo: editing.prcNo || '',
              productName: editing.productName || '',
              batchNo: editing.batchNo || '',
              processName: editing.processName || 'Forging',
              challanQty: String(editing.challanQty ?? 0),
              rate: String(editing.rate ?? 0),
              materialWeight: String(editing.materialWeight ?? 0),
              materialPrice: String(editing.materialPrice ?? 0),
              preProcessCost: String(editing.preProcessCost ?? 0),
              hsnCode: editing.hsnCode || '73261990',
              materialGrade: editing.materialGrade || 'ASTM A 105',
              descriptionOfGoods: editing.descriptionOfGoods || 'Forged Artical',
            },
          ],
        }
      : {
          challanNo: initChallanNo,
          challanDate: todayIsoDate(),
          deliveryDate: todayIsoDate(),
          vendorName: '',
          transportName: 'CHAUDHARY PARCEL',
          vehicleNo: '',
          remark: '',
          scoNo: initChallanNo,
          dcNo: initChallanNo,
          sacCode: '998821',
          gstPercent: '18',
          conversionFactor: '1',
          salesOrderRef: prefillPrc?.soNo || '',
          mrpRef: '',
          lotHeatNo: prefillPrc?.heatNo || prefillPrc?.batchNo || '',
          includeCost: true,
          lines: [makeLineFromPrc(prefillPrc || null)],
        };
    setChallanNo(init.challanNo);
    setChallanDate(init.challanDate);
    setDeliveryDate(init.deliveryDate);
    setVendorName(init.vendorName);
    setTransportName(init.transportName);
    setVehicleNo(init.vehicleNo);
    setRemark(init.remark);
    setScoNo(init.scoNo);
    setDcNo(init.dcNo);
    setSacCode(init.sacCode);
    setGstPercent(init.gstPercent);
    setConversionFactor(init.conversionFactor);
    setSalesOrderRef(init.salesOrderRef);
    setMrpRef(init.mrpRef);
    setLotHeatNo(init.lotHeatNo);
    setIncludeCost(init.includeCost);
    setLines(init.lines);
    setDraftRestoredAt(null);
    baselineRef.current = JSON.stringify(init);
  }, [editing, prefillPrc, allOutsourceChallans, financialYear, items]);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === outsourceSessionKey) return;
    initSessionRef.current = outsourceSessionKey;
    setFormError(null);
    resetCleanOutsourceForm();
    const stored = loadLocalDraft<Record<string, unknown>>(outsourceSessionKey);
    if (stored?.data) {
      const d = stored.data;
      if (typeof d.challanNo === 'string') setChallanNo(d.challanNo);
      if (typeof d.challanDate === 'string') setChallanDate(d.challanDate);
      if (typeof d.deliveryDate === 'string') setDeliveryDate(d.deliveryDate);
      if (typeof d.vendorName === 'string') setVendorName(d.vendorName);
      if (typeof d.transportName === 'string') setTransportName(d.transportName);
      if (typeof d.vehicleNo === 'string') setVehicleNo(d.vehicleNo);
      if (typeof d.remark === 'string') setRemark(d.remark);
      if (Array.isArray(d.lines) && d.lines.length > 0) setLines(d.lines as ChallanDraftLine[]);
      setDraftRestoredAt(stored.updatedAt);
    }
  }, [open, outsourceSessionKey, resetCleanOutsourceForm]);

  const outsourceSnapshot = useMemo(
    () => ({ challanNo, challanDate, deliveryDate, vendorName, transportName, vehicleNo, remark, lines }),
    [challanNo, challanDate, deliveryDate, vendorName, transportName, vehicleNo, remark, lines]
  );

  const [outsourceStep, setOutsourceStep] = useState(0);
  const [outsourceDraftSavedAt, setOutsourceDraftSavedAt] = useState<number | null>(null);

  useDraftAutoSave({
    open,
    draftKey: outsourceSessionKey,
    sessionKey: outsourceSessionKey,
    snapshot: outsourceSnapshot,
    baselineRef,
    onSavedAt: setOutsourceDraftSavedAt,
  });

  const updateLine = (idx: number, patch: Partial<ChallanDraftLine>) => {
    setLines((prev) =>
      prev.map((l, i) => {
        if (i !== idx) return l;
        const merged = { ...l, ...patch };
        if (patch.processName !== undefined && (!merged.rate || Number(merged.rate) <= 0)) {
          const contract = resolveVendorContractRate(vendorName, merged.processName, merged.productName, vendorRates);
          if (contract && contract.contractRate > 0) {
            merged.rate = String(contract.contractRate);
          }
        }
        return merged;
      })
    );
  };

  const handleVendorChange = (nextVendor: string) => {
    setVendorName(nextVendor);
    setLines((prev) =>
      prev.map((l) => {
        if (Number(l.rate || 0) > 0) return l;
        const contract = resolveVendorContractRate(nextVendor, l.processName, l.productName, vendorRates);
        return contract && contract.contractRate > 0 ? { ...l, rate: String(contract.contractRate) } : l;
      })
    );
  };

  const handleSelectPrc = (idx: number, selectedPrcNo: string) => {
    const prc = allPrcOrders.find((p) => p.prcNo.toLowerCase() === selectedPrcNo.trim().toLowerCase());
    if (!prc) {
      updateLine(idx, { prcNo: selectedPrcNo });
      return;
    }
    const matchedItem = items.find((i) => i.itemName.trim().toLowerCase() === prc.productName.trim().toLowerCase());
    const suggestedProcess = prc.currentStage && prc.currentStage !== 'Final Inspection' ? prc.currentStage : 'Forging';
    const openCap = computeOpenChallanCapacityForPrcProcess({
      prc,
      processName: suggestedProcess,
      existingChallans: allOutsourceChallans,
      excludeChallanId: editing?.id,
    });
    const contract = resolveVendorContractRate(vendorName, suggestedProcess, prc.productName, vendorRates);
    if (prc.soNo && !salesOrderRef) setSalesOrderRef(prc.soNo);
    if ((prc.heatNo || prc.batchNo) && !lotHeatNo) setLotHeatNo(prc.heatNo || prc.batchNo);
    updateLine(idx, {
      prcNo: prc.prcNo,
      productName: prc.productName,
      batchNo: prc.batchNo || '',
      processName: suggestedProcess,
      challanQty: String(openCap > 0 ? openCap : Math.max(1, (prc.qty || 0) - (prc.completedQty || 0))),
      rate: contract && contract.contractRate > 0 ? String(contract.contractRate) : lines[idx]?.rate || '0',
      materialWeight: String(matchedItem?.weightKg || 0.996),
      materialPrice: String(matchedItem?.price || 77),
      hsnCode: matchedItem?.hsnCode || '73261990',
      materialGrade: matchedItem?.materialGrade || 'ASTM A 105',
    });
  };

  const computeLineValuation = (ln: ChallanDraftLine) => {
    const qty = Number(ln.challanQty) || 0;
    const rate = Number(ln.rate) || 0;
    const wt = Number(ln.materialWeight) || 0;
    const mPrice = Number(ln.materialPrice) || 0;
    const preCost = Number(ln.preProcessCost) || 0;
    const approxRate = Number((qty * rate).toFixed(2));
    const materialVal = Number((qty * wt * mPrice + approxRate + preCost).toFixed(2));
    return { approxRate, materialVal };
  };

  const handleSave = async () => {
    if (saving) return;
    const activeLines = lines.filter((l) => l.prcNo.trim() || Number(l.challanQty || 0) > 0);
    const check = validateOutsourceChallan({
      challanNo,
      challanDate,
      deliveryDate,
      vendorName,
      lines: activeLines.map((l) => ({
        prcNo: l.prcNo,
        processName: l.processName,
        challanQty: Number(l.challanQty),
        rate: Number(l.rate || 0),
        materialWeight: Number(l.materialWeight || 0),
        materialPrice: Number(l.materialPrice || 0),
        preProcessCost: Number(l.preProcessCost || 0),
      })),
      existingChallans: allOutsourceChallans,
      prcs: allPrcOrders,
      editingId: editing?.id,
    });
    if (!check.valid) {
      const msg = check.errors[0] || 'Invalid Outsource Challan.';
      setFormError(check.errors.join(' '));
      notify(msg, 'error');
      return;
    }
    if (check.warnings.length > 0) {
      notify(check.warnings[0], 'info');
    }

    const validLines = activeLines;
    setFormError(null);
    setSaving(true);
    try {
      const baseNumMatch = challanNo.trim().match(/^(.*\/)(\d+)$/);
      for (let i = 0; i < validLines.length; i++) {
        const ln = validLines[i];
        const qtyNum = Number(ln.challanQty) || 0;
        const { approxRate, materialVal } = computeLineValuation(ln);
        const lineChallanNo =
          i === 0 || editing
            ? challanNo.trim()
            : baseNumMatch
            ? `${baseNumMatch[1]}${parseInt(baseNumMatch[2], 10) + i}`
            : `${challanNo.trim()}-${i + 1}`;

        const ok = editing ? editing.okQty || 0 : 0;
        const rej = editing ? editing.rejQty || 0 : 0;
        const wpRet = editing ? editing.wpReturnQty || 0 : 0;
        const pending = Math.max(0, Number((qtyNum - ok - rej - wpRet).toFixed(3)));
        const existingSco = editing ? parseOutsourceScoMeta(editing) : DEFAULT_OUTSOURCE_SCO_META;
        const appr = resolveTransactionApproval({
          strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
          operatorMode: webAppSettings.activeOperatorMode,
          actorName: currentMember?.displayName || user?.displayName || 'Outsource Desk',
          nowStamp: new Date().toISOString().slice(0, 16),
        });
        const mergedScoRemark = mergeOutsourceScoMeta(remark.trim(), {
          ...existingSco,
          scoNo: scoNo.trim() || lineChallanNo,
          dcNo: dcNo.trim() || lineChallanNo,
          sacCode: sacCode.trim() || '998821',
          gstPercent: Number(gstPercent) || 18,
          conversionFactor: Number(conversionFactor) || 1,
          includeCost,
          salesOrderRef: salesOrderRef.trim(),
          mrpRef: mrpRef.trim(),
          lotHeatNo: lotHeatNo.trim() || ln.batchNo.trim(),
          approvalState: pending <= 0 ? 'COMPLETED' : appr.approvalState,
        });

        await saveRecord(
          FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          editing && i === 0 ? editing.id : null,
          {
            challanNo: lineChallanNo,
            challanDate: challanDate.trim() || todayIsoDate(),
            deliveryDate: deliveryDate.trim() || challanDate.trim() || todayIsoDate(),
            vendorName: vendorName.trim(),
            prcNo: ln.prcNo.trim(),
            productName: ln.productName.trim() || 'Valve Component',
            processName: ln.processName || 'Forging',
            batchNo: ln.batchNo.trim(),
            hsnCode: ln.hsnCode.trim() || '73261990',
            materialGrade: ln.materialGrade.trim() || 'ASTM A 105',
            descriptionOfGoods: ln.descriptionOfGoods.trim() || 'Forged Artical',
            challanQty: qtyNum,
            okQty: ok,
            rejQty: rej,
            wpReturnQty: wpRet,
            pendingQty: pending,
            rate: Number(ln.rate) || 0,
            approxRate,
            materialWeight: Number(ln.materialWeight) || 0,
            materialPrice: Number(ln.materialPrice) || 0,
            preProcessCost: Number(ln.preProcessCost) || 0,
            materialValue: materialVal,
            nextProcess: editing?.nextProcess || '',
            nextProcessQty: editing?.nextProcessQty || 0,
            netWeightBefore: Number((qtyNum * (Number(ln.materialWeight) || 0)).toFixed(3)),
            scrapWeight: editing?.scrapWeight || 0,
            processLost: editing?.processLost || 0,
            netWeightAfter: editing?.netWeightAfter || 0,
            transportName: transportName.trim(),
            vehicleNo: vehicleNo.trim(),
            status: pending <= 0 ? 'COMPLETED' : 'PENDING',
            remark: mergedScoRemark,
          },
          'Outsource',
          lineChallanNo
        );
      }
      clearLocalDraft(outsourceSessionKey);
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save Outsource Challan.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Edit' : 'Add'} Outsource Job Work Challan (GST Sec 143)`}
      maxWidthClass="max-w-4xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label={editing ? 'Update Challan' : 'Save Challan'} onClick={handleSave} />
        </>
      }
    >
      <GuidedFormStepper
        steps={[
          {
            id: 'vendor',
            label: 'Vendor & Dates',
            description: 'Jobwork challan number, subcontractor, and schedule dates',
            completed: Boolean(challanNo.trim() && vendorName.trim()),
          },
          {
            id: 'items',
            label: `Items & Heat (${lines.length})`,
            description: 'PRC link, valve specs, process operation, and grade',
            completed: lines.length > 0,
          },
          {
            id: 'cost',
            label: 'Qty & Terms',
            description: 'Challan quantities, contract rates, and material weights',
          },
          {
            id: 'transport',
            label: 'Transport & Save',
            description: 'Transporter, vehicle number, remarks, and printable DC',
          },
        ]}
        activeStep={outsourceStep}
        onStepChange={setOutsourceStep}
        lastSavedAt={outsourceDraftSavedAt ?? draftRestoredAt}
      />
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(outsourceSessionKey);
          resetCleanOutsourceForm();
        }}
      />
      <InlineFormError message={formError} />
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Challan No. *" value={challanNo} onChange={setChallanNo} mono />
        <Field label="Challan Date *" value={challanDate} onChange={setChallanDate} type="date" />
        <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <SearchableSelect
          label="Jobwork Vendor *"
          value={vendorName}
          options={vendorOptions}
          onChange={handleVendorChange}
          placeholder="Select Vendor from Account Master..."
          searchPlaceholder="Search vendor name, GSTIN, process..."
          allowCustom
          addNewLabel="+ Add Vendor"
          onAddNew={(query) =>
            setQuickAddState({
              target: { type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'VENDOR' },
            })
          }
        />
        <SearchableSelect
          label="Transport"
          value={transportName}
          options={transportOptions}
          onChange={setTransportName}
          placeholder="Select Transport..."
          allowCustom
          addNewLabel="+ Add Transport in Configuration"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Outsource Challan', 'CONFIGURATION');
          }}
        />
        <Field label="Vehicle No." value={vehicleNo} onChange={setVehicleNo} mono placeholder="GJ-03-XX-0000" />
      </div>

      {/* PRC Rows Section */}
      <div className="space-y-2.5 pt-2 border-t border-[var(--gvpl-border)]">
        <div className="flex items-center justify-between">
          <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)]">
            Jobwork PRC Items ({lines.length})
          </span>
          {!editing && (
            <button
              type="button"
              onClick={() => setLines((prev) => [...prev, makeLineFromPrc(null)])}
              className="inline-flex items-center gap-1 px-2.5 py-1 text-xs font-semibold rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]"
            >
              <Plus className="w-3.5 h-3.5" /> Add PRC Row
            </button>
          )}
        </div>

        {lines.map((ln, idx) => {
          const { approxRate, materialVal } = computeLineValuation(ln);
          return (
            <div key={idx} className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2.5">
              <div className="flex items-start gap-2">
                <div className="flex-1 grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                  <SearchableSelect
                    label="Select PRC *"
                    value={ln.prcNo}
                    options={prcOptions}
                    onChange={(v) => handleSelectPrc(idx, v)}
                    placeholder="Search PRC No. or Product..."
                    allowCustom
                    addNewLabel="+ Create New PRC in SOP Desk"
                    onAddNew={() => {
                      onClose();
                      navigateToMasterCreator('Outsource Challan', 'PRODUCTION', 'SOP_DESK');
                    }}
                  />
                  <SearchableSelect
                    label="Challan Process *"
                    value={ln.processName}
                    options={processOptions.map((p) => ({ value: p, label: p }))}
                    onChange={(v) => updateLine(idx, { processName: v })}
                    placeholder="Search process..."
                    allowCustom
                    addNewLabel="+ Add Process Stage"
                    onAddNew={() => {
                      onClose();
                      navigateToMasterCreator('Outsource Challan', 'PRODUCTION', 'PROCESS_MASTER');
                    }}
                  />
                  <Field
                    label="Challan Qty (Pcs) *"
                    value={ln.challanQty}
                    onChange={(v) => updateLine(idx, { challanQty: v })}
                    type="number"
                  />
                </div>
                {!editing && lines.length > 1 && (
                  <button
                    type="button"
                    onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
                    className="mt-6 p-1.5 rounded text-rose-600 hover:bg-rose-500/10"
                    title="Remove row"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                )}
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
                <Field label="Product / Item" value={ln.productName} onChange={(v) => updateLine(idx, { productName: v })} />
                <SearchableSelect
                  label="HSN Code"
                  value={ln.hsnCode}
                  options={hsnOptions}
                  onChange={(v) => updateLine(idx, { hsnCode: v })}
                  placeholder="HSN..."
                  allowCustom
                  addNewLabel="+ Add HSN"
                  onAddNew={(query) =>
                    setQuickAddState({ target: { type: 'HSN', initialQuery: query }, lineIdx: idx })
                  }
                />
                <SearchableSelect
                  label="Material Grade"
                  value={ln.materialGrade}
                  options={gradeOptions}
                  onChange={(v) => updateLine(idx, { materialGrade: v })}
                  placeholder="Grade..."
                  allowCustom
                  addNewLabel="+ Add Material Grade"
                  onAddNew={(query) =>
                    setQuickAddState({ target: { type: 'MATERIAL_GRADE', initialQuery: query }, lineIdx: idx })
                  }
                />
                <Field label="Unit Wt (Kg)" value={ln.materialWeight} onChange={(v) => updateLine(idx, { materialWeight: v })} type="number" />
                <Field label="Process Rate (INR)" value={ln.rate} onChange={(v) => updateLine(idx, { rate: v })} type="number" />
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5 items-end">
                <Field label="Mat. Price / Kg" value={ln.materialPrice} onChange={(v) => updateLine(idx, { materialPrice: v })} type="number" />
                <Field label="Pre-Process Cost" value={ln.preProcessCost} onChange={(v) => updateLine(idx, { preProcessCost: v })} type="number" />
                <Field label="Goods Description" value={ln.descriptionOfGoods} onChange={(v) => updateLine(idx, { descriptionOfGoods: v })} />
                <div className="px-2.5 py-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-right">
                  <div className="text-[10px] text-[var(--gvpl-text-meta)]">Approx Value (INR)</div>
                  <div className="text-xs font-mono font-bold text-[var(--gvpl-accent)]">
                    ₹{materialVal.toFixed(2)} <span className="text-[10px] font-normal text-[var(--gvpl-text-meta)]">(Job: ₹{approxRate})</span>
                  </div>
                </div>
              </div>
            </div>
          );
        })}
      </div>

      <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/60 space-y-2">
        <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)]">
          Subcontract Order (SCO) &amp; Returnable DC Governance
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
          <Field label="SCO Ref No." value={scoNo} onChange={setScoNo} mono placeholder={challanNo} />
          <Field label="Returnable DC No." value={dcNo} onChange={setDcNo} mono placeholder={challanNo} />
          <Field label="SAC Code" value={sacCode} onChange={setSacCode} mono />
          <Field label="GST %" value={gstPercent} onChange={setGstPercent} type="number" mono />
          <Field label="Conversion Factor" value={conversionFactor} onChange={setConversionFactor} type="number" mono />
          <Field label="Sales Order Ref" value={salesOrderRef} onChange={setSalesOrderRef} mono />
          <Field label="MRP Run Ref" value={mrpRef} onChange={setMrpRef} mono />
          <Field label="Lot / Heat No." value={lotHeatNo} onChange={setLotHeatNo} mono />
        </div>
        <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
          <input type="checkbox" checked={includeCost} onChange={(e) => setIncludeCost(e.target.checked)} />
          <span>Include job-work conversion cost in WIP / SFG landed valuation</span>
        </label>
      </div>

      <TextAreaField label="Challan Remark" value={remark} onChange={setRemark} rows={2} placeholder="Special jobwork instructions..." />
      </Modal>
      <ItemQuickAddModal
        target={quickAddState?.target || null}
        onClose={() => setQuickAddState(null)}
        onCreated={(createdValue, meta) => {
          const lineIdx = quickAddState?.lineIdx;
          if (meta?.targetType === 'CUSTOMER') {
            setVendorName(createdValue);
          } else if (meta?.targetType === 'HSN' && lineIdx !== undefined) {
            updateLine(lineIdx, { hsnCode: createdValue });
          } else if (meta?.targetType === 'MATERIAL_GRADE' && lineIdx !== undefined) {
            updateLine(lineIdx, { materialGrade: createdValue });
          }
          setQuickAddState(null);
        }}
      />
    </>
  );
};

// ---------------- 3. RECEIVE / INWARD JOBWORK MODAL ----------------
interface ReceiveJobworkModalProps {
  challan: OutsourceChallanRecord | null;
  onClose: () => void;
}

export const ReceiveJobworkModal: React.FC<ReceiveJobworkModalProps> = ({ challan, onClose }) => {
  const {
    configMasters,
    parties,
    allPrcOrders,
    allOutsourceChallans,
    items,
    allQcRecords,
    gateAndAuditRecords,
    financialYear,
    saveRecord,
    syncItemOperationalCounters,
    navigateToMasterCreator,
    notify,
  } = useErp();
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [inwardMode, setInwardMode] = useState<'IN_HOUSE' | 'V2V'>('IN_HOUSE');
  const [inwardDate, setInwardDate] = useState(todayIsoDate());
  const [okQty, setOkQty] = useState('0');
  const [rejQty, setRejQty] = useState('0');
  const [wpReturnQty, setWpReturnQty] = useState('0');
  const [netWeightBefore, setNetWeightBefore] = useState('0');
  const [scrapWeight, setScrapWeight] = useState('0');
  const [netWeightAfter, setNetWeightAfter] = useState('0');
  const [nextProcess, setNextProcess] = useState('Shot Blasting');
  const [v2vVendorName, setV2vVendorName] = useState('');
  const [v2vExpectedReturnDate, setV2vExpectedReturnDate] = useState('');
  const [v2vNextRate, setV2vNextRate] = useState('0');
  const [remark, setRemark] = useState('');

  const vendorOptions = useMemo(
    () =>
      parties
        .filter((p) => p.companyName.trim().length > 0)
        .map((p) => ({ value: p.companyName, label: p.companyName })),
    [parties]
  );

  const processOptions = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [configMasters]);

  const initReceiveSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!challan) {
      initReceiveSessionRef.current = null;
      return;
    }
    if (initReceiveSessionRef.current === challan.id) return;
    initReceiveSessionRef.current = challan.id;
    setFormError(null);
    setInwardMode('IN_HOUSE');
    setInwardDate(todayIsoDate());
    const rem = Math.max(0, challan.pendingQty || challan.challanQty - challan.okQty);
    setOkQty(String(rem));
    setRejQty('0');
    setWpReturnQty('0');
    const beforeWt = challan.netWeightBefore || Number((challan.challanQty * (challan.materialWeight || 0)).toFixed(2));
    setNetWeightBefore(String(beforeWt));
    setScrapWeight(String(challan.scrapWeight || 0));
    setNetWeightAfter(String(beforeWt));
    const idx = GVPL_STAGE_ORDER.findIndex((s) => s.toLowerCase() === challan.processName.toLowerCase());
    const suggestedNext = idx >= 0 && idx < GVPL_STAGE_ORDER.length - 1 ? GVPL_STAGE_ORDER[idx + 1] : 'Final Inspection';
    setNextProcess(challan.nextProcess || suggestedNext);
    setV2vVendorName('');
    setV2vExpectedReturnDate(challan.expectedReturnDate || challan.deliveryDate || '');
    setV2vNextRate('0');
    setRemark('');
  }, [challan]);

  if (!challan) return null;

  const wtBeforeNum = Math.max(0, Number(netWeightBefore) || 0);
  const wtAfterNum = Math.max(0, Number(netWeightAfter) || 0);
  const bhukkiNum = Math.max(0, Number(scrapWeight) || 0);
  const computedProcessLost = Number(Math.max(0, wtBeforeNum - wtAfterNum - bhukkiNum).toFixed(3));
  const lossPercent = wtBeforeNum > 0 ? (computedProcessLost / wtBeforeNum) * 100 : 0;
  const addOkPreview = Math.max(0, Number(okQty) || 0);
  const addRejPreview = Math.max(0, Number(rejQty) || 0);
  const vendorYieldPct = addOkPreview + addRejPreview > 0 ? (addOkPreview / (addOkPreview + addRejPreview)) * 100 : 100;
  const highLossAlert = wtBeforeNum > 0 && lossPercent > 5;

  const handleReceive = async () => {
    if (saving) return;
    const addOk = Number(okQty) || 0;
    const addRej = Number(rejQty) || 0;
    const addWp = Number(wpReturnQty) || 0;
    const maxPending = Math.max(
      0,
      roundQty(
        Number(
          challan.pendingQty ??
            challan.challanQty - (challan.okQty || 0) - (challan.rejQty || 0) - (challan.wpReturnQty || 0)
        )
      )
    );
    const check = validateReceiveJobworkInput({
      inwardDate,
      okQty: addOk,
      rejQty: addRej,
      wpReturnQty: addWp,
      pendingCap: maxPending,
      netWeightBefore: Number(netWeightBefore),
      netWeightAfter: Number(netWeightAfter),
      scrapWeight: Number(scrapWeight),
    });
    if (!check.valid) {
      setFormError(check.error || 'Invalid inward quantities.');
      return;
    }

    if (inwardMode === 'V2V') {
      if (!v2vVendorName.trim()) {
        setFormError('Select target Vendor B for direct V2V transfer.');
        return;
      }
      if (v2vVendorName.trim().toLowerCase() === challan.vendorName.trim().toLowerCase()) {
        setFormError('Target Vendor B must be different from current Vendor A.');
        return;
      }
      if (addOk <= 0) {
        setFormError('Transfer OK Qty must be greater than 0 for direct V2V transfer.');
        return;
      }
    }

    const totalOk = roundQty((challan.okQty || 0) + addOk);
    const totalRej = roundQty((challan.rejQty || 0) + addRej);
    const totalWp = roundQty((challan.wpReturnQty || 0) + addWp);
    const pendingQty = Math.max(0, roundQty(challan.challanQty - totalOk - totalRej - totalWp));
    const nextStatus: OutsourceChallanRecord['status'] = pendingQty <= 0 ? 'COMPLETED' : 'PENDING';

    setFormError(null);
    setSaving(true);
    try {
      let createdChildId = '';
      let createdChildNo = '';
      let carriedMaterialValue = challan.carriedMaterialValue || challan.materialValue || 0;

      if (inwardMode === 'V2V') {
        const calc = computeV2vCarriedMaterialValue({ parentChallan: challan, transferQty: addOk });
        carriedMaterialValue = calc.carriedMaterialValue;
        createdChildNo = nextOutsourceChallanNumber(allOutsourceChallans, financialYear);
        const childPayload = buildV2vChildChallanPayload({
          parentChallan: challan,
          newChallanNo: createdChildNo,
          transferDate: inwardDate,
          toVendorName: v2vVendorName.trim(),
          nextProcessName: nextProcess || challan.processName,
          transferQty: addOk,
          expectedReturnDate: v2vExpectedReturnDate,
          nextRate: Math.max(0, Number(v2vNextRate) || 0),
          remark: remark.trim() || `Direct V2V transfer from ${challan.vendorName} (${challan.challanNo})`,
        });
        createdChildId = await saveRecord(
          FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          null,
          childPayload,
          'Outsource V2V Transfer',
          createdChildNo
        );
      }

      await saveRecord(
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        challan.id,
        {
          ...challan,
          okQty: totalOk,
          rejQty: totalRej,
          wpReturnQty: totalWp,
          pendingQty,
          nextProcess,
          nextProcessQty: totalOk,
          netWeightBefore: wtBeforeNum,
          scrapWeight: bhukkiNum,
          processLost: computedProcessLost,
          netWeightAfter: wtAfterNum,
          nextChallanId: createdChildId || challan.nextChallanId || '',
          nextChallanNo: createdChildNo || challan.nextChallanNo || '',
          carriedMaterialValue,
          status: nextStatus,
          remark: remark.trim() || challan.remark || '',
        },
        'Outsource Inward',
        challan.challanNo
      );

      // Update linked PRC stage & log process movement automatically!
      const linkedPrc = allPrcOrders.find((p) => p.prcNo.trim().toLowerCase() === challan.prcNo.trim().toLowerCase());
      let nextPrcOrders = allPrcOrders;
      if (linkedPrc) {
        const counters = computeNextPrcCountersAfterStageLog({
          prc: linkedPrc,
          actionType: 'MOVEMENT',
          acceptedQty: addOk,
          rejectedQty: addRej,
          nextStage: nextProcess || linkedPrc.currentStage,
        });
        await saveRecord(
          FIRESTORE_COLLECTIONS.PROCESS_LOGS,
          null,
          {
            prcId: linkedPrc.id,
            prcNo: linkedPrc.prcNo,
            productName: linkedPrc.productName,
            batchNo: linkedPrc.batchNo || challan.batchNo || '',
            stageName: challan.processName,
            processFrom: challan.vendorName,
            nextStage: counters.currentStage,
            actionType: 'MOVEMENT',
            logDate: inwardDate,
            acceptedQty: addOk,
            rejectedQty: addRej,
            pendingQty,
            operatorName: challan.vendorName,
            machineName: 'Outsource Jobwork',
            shiftName: 'DAY',
            reasonCode: '',
            reasonText: '',
            remark: `Inward from ${challan.challanNo}${remark ? ` — ${remark}` : ''}`,
          },
          'Production Log',
          `${linkedPrc.prcNo} (${challan.challanNo})`
        );

        const patchedPrc: Omit<PrcRecord, 'id'> = {
          ...linkedPrc,
          currentStage: counters.currentStage,
          completedQty: counters.completedQty,
          rejectedQty: counters.rejectedQty,
          pendingQcQty: counters.pendingQcQty,
          stageStockQty: counters.stageStockQty,
          status: linkedPrc.status === 'PLANNING' ? 'IN_PROGRESS' : linkedPrc.status,
        };
        await saveRecord(
          FIRESTORE_COLLECTIONS.PRCS,
          linkedPrc.id,
          patchedPrc,
          'Production',
          linkedPrc.prcNo
        );
        nextPrcOrders = allPrcOrders.map((p) => (p.id === linkedPrc.id ? { ...p, ...patchedPrc } : p));
      }

      // Auto-post Recoverable Scrap / Bhukki into Scrap Register when scrapWeight > 0
      if (bhukkiNum > 0) {
        const scrapDocNo = nextFyScopedDocNo(
          'SCR',
          financialYear,
          gateAndAuditRecords.filter((g) => g.recordType === 'SCRAP_REGISTER').map((g) => g.docNo),
          3
        );
        const scrapItemObj = items.find(
          (i) =>
            i.itemName.toLowerCase().includes('bhukki') ||
            (i.itemName.toLowerCase().includes('scrap') && (i.category || '').toLowerCase().includes('scrap'))
        );
        const scrapItemName = scrapItemObj?.itemName || 'Turning / Cutting Scrap (Bhukki)';
        const scrapRate = Number(scrapItemObj?.price || 0);
        await saveRecord(
          FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          null,
          {
            recordType: 'SCRAP_REGISTER',
            docNo: scrapDocNo,
            entryDate: inwardDate,
            entryTime: '',
            partyName: challan.vendorName,
            vehicleNo: '',
            driverName: '',
            driverPhone: '',
            lrNo: '',
            refDocNo: challan.challanNo,
            itemName: scrapItemName,
            alloyGrade: challan.materialGrade || scrapItemObj?.materialGrade || '',
            qty: bhukkiNum,
            uom: 'KG',
            grossWeightKg: bhukkiNum,
            tareWeightKg: 0,
            netWeightKg: bhukkiNum,
            ratePerUnit: scrapRate,
            totalValue: Number((bhukkiNum * scrapRate).toFixed(2)),
            expectedReturnDate: '',
            actualReturnDate: '',
            systemQty: 0,
            physicalQty: 0,
            varianceQty: 0,
            approvalStatus: 'NA',
            approvedBy: '',
            status: 'OPEN',
            remark: `Bhukki / Recoverable Scrap from ${challan.challanNo} (${challan.prcNo} • ${challan.processName}); Loss: ${computedProcessLost} kg`,
          },
          'Scrap Register Auto-Post',
          scrapDocNo
        );
      }

      // Strict Job-Work QC Gate: auto-queue Vendor Inspection QC ticket for received OK batch (In-House only)
      let nextQcRecords = allQcRecords;
      if (inwardMode === 'IN_HOUSE' && addOk > 0) {
        const vqcNo = nextFyScopedDocNo(
          'VQC',
          financialYear,
          allQcRecords.map((q) => q.reportNo),
          3
        );
        const qcPayload = {
          reportNo: vqcNo,
          inspectionDate: inwardDate,
          prcNo: challan.prcNo,
          batchNo: challan.batchNo || '',
          heatNo: '',
          productName: challan.productName,
          customerName: challan.vendorName,
          testCategory: 'VENDOR_INSPECTION' as const,
          testMethod: challan.processName || 'JOBWORK_QC',
          standardSpec: 'GVPL Outsource Mass-Balance & Dimensional QC',
          shellPressureBar: 0,
          seatPressureBar: 0,
          pneumaticPressureBar: 0,
          holdTimeSec: 0,
          inspectedQty: addOk,
          acceptedQty: 0,
          rejectedQty: 0,
          inspectorName: 'GVPL QC Engineer',
          result: 'PENDING' as const,
          remarks: `Auto-queued from Jobwork ${challan.challanNo} (${challan.vendorName}). Wt: ${wtBeforeNum}kg -> ${wtAfterNum}kg, Bhukki: ${bhukkiNum}kg, Loss: ${computedProcessLost}kg`,
          qcModule: 'VENDOR_INSPECTION',
          subStatus: 'PENDING',
          refDocNo: challan.challanNo,
          partyName: challan.vendorName,
          processName: challan.processName,
          machineName: '',
          operatorName: challan.vendorName,
          inspectionTime: '',
          samplingQty: 0,
          decision: '',
          detailsJson: '',
          reportImageThumb: '',
        };
        const savedQcId = await saveRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, null, qcPayload, 'Jobwork Vendor QC Gate', vqcNo);
        nextQcRecords = [
          ...allQcRecords,
          { id: savedQcId || `vqc_${Date.now()}`, memberUids: [], createdBy: '', ...qcPayload },
        ];
      }

      if (linkedPrc || (inwardMode === 'IN_HOUSE' && addOk > 0)) {
        await syncItemOperationalCounters({
          prcOrders: nextPrcOrders,
          qcRecords: nextQcRecords,
        });
      }

      notify(
        inwardMode === 'V2V'
          ? `Direct V2V transfer created: ${addOk} pcs moved from ${challan.vendorName} (${challan.challanNo}) to ${v2vVendorName.trim()} (${createdChildNo}).`
          : `Received ${addOk} OK / ${addRej} Rej against ${challan.challanNo}.${bhukkiNum > 0 ? ` Auto-posted +${bhukkiNum} kg Bhukki scrap to Scrap Register.` : ''} Queued for Vendor QC.`,
        'success'
      );
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to receive jobwork challan.');
    } finally {
      setSaving(false);
    }
  };

  const v2vCalc = computeV2vCarriedMaterialValue({ parentChallan: challan, transferQty: addOkPreview });

  return (
    <Modal
      open={Boolean(challan)}
      onClose={() => !saving && onClose()}
      title={inwardMode === 'V2V' ? `Direct V2V Transfer — ${challan.challanNo}` : `Receive Jobwork — ${challan.challanNo}`}
      maxWidthClass="max-w-2xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton
            saving={saving}
            label={inwardMode === 'V2V' ? 'Create V2V Transfer Challan' : 'Record Inward & Queue QC'}
            onClick={handleReceive}
          />
        </>
      }
    >
      <InlineFormError message={formError} />
      <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent)]/25 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div>
          <div className="font-bold text-[var(--gvpl-text)]">{challan.vendorName}</div>
          <div className="text-[var(--gvpl-text-sec)]">
            {challan.prcNo} • {challan.productName} ({challan.processName})
          </div>
        </div>
        <div className="flex items-center gap-1.5 font-mono font-bold text-[var(--gvpl-accent)]">
          <PackageCheck className="w-4 h-4" />
          Sent: {challan.challanQty} • Pending: {challan.pendingQty}
        </div>
      </div>

      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          onClick={() => setInwardMode('IN_HOUSE')}
          className={`flex-1 min-w-[160px] py-2 px-3 rounded-lg border text-xs font-bold transition ${
            inwardMode === 'IN_HOUSE'
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Receive In-House (Queue QC)
        </button>
        <button
          type="button"
          onClick={() => setInwardMode('V2V')}
          className={`flex-1 min-w-[180px] py-2 px-3 rounded-lg border text-xs font-bold transition ${
            inwardMode === 'V2V'
              ? 'bg-indigo-600 text-white border-indigo-600'
              : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Direct Transfer to Next Vendor (V2V)
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <Field label={inwardMode === 'V2V' ? 'Transfer Date *' : 'Inward Date *'} value={inwardDate} onChange={setInwardDate} type="date" />
        <Field label={inwardMode === 'V2V' ? 'Transfer OK Qty *' : 'Receive OK Qty *'} value={okQty} onChange={setOkQty} type="number" />
        <Field label="Rejection Qty" value={rejQty} onChange={setRejQty} type="number" />
        <Field label="W.P. Return Qty" value={wpReturnQty} onChange={setWpReturnQty} type="number" />
      </div>

      {inwardMode === 'V2V' && (
        <div className="rounded-lg border border-indigo-500/30 bg-indigo-500/5 p-3 space-y-3">
          <div className="text-xs font-bold text-indigo-700 dark:text-indigo-300">
            Vendor A ({challan.vendorName}) to Vendor B — Seamless Linked Child Challan
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SearchableSelect
              label="Target Vendor B *"
              value={v2vVendorName}
              options={vendorOptions}
              onChange={setV2vVendorName}
              placeholder="Select destination vendor..."
              allowCustom
            />
            <Field label="Expected Return Date (SLA)" value={v2vExpectedReturnDate} onChange={setV2vExpectedReturnDate} type="date" />
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Next Process Job-Work Rate (INR/pc)" value={v2vNextRate} onChange={setV2vNextRate} type="number" />
            <div className="rounded border border-indigo-500/20 bg-[var(--gvpl-card)] p-2 text-[11px] flex flex-col justify-center">
              <div className="text-[var(--gvpl-text-meta)] font-semibold">Carried Material Value (Incoming + Vendor A JW)</div>
              <div className="font-mono font-bold text-sm text-indigo-700 dark:text-indigo-300">
                INR {v2vCalc.carriedMaterialValue.toFixed(2)}
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)]">
                Base {v2vCalc.incomingMaterialValue.toFixed(2)} + Vendor A JW {v2vCalc.jobWorkCost.toFixed(2)}
              </div>
            </div>
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Issued Wt Before (Kg)" value={netWeightBefore} onChange={setNetWeightBefore} type="number" />
        <Field label="Received Wt After (Kg)" value={netWeightAfter} onChange={setNetWeightAfter} type="number" />
        <Field label="Recoverable Scrap / Bhukki (Kg)" value={scrapWeight} onChange={setScrapWeight} type="number" />
      </div>

      <div
        className={`rounded-lg border p-3 text-xs space-y-1 ${
          highLossAlert
            ? 'border-rose-500/50 bg-rose-500/10 text-rose-700 dark:text-rose-300'
            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[var(--gvpl-text)]'
        }`}
      >
        <div className="flex flex-wrap items-center justify-between gap-2 font-semibold">
          <span>Live Mass-Balance &amp; Vendor Yield</span>
          <span className="font-mono">
            Kerf / Burning Loss: {computedProcessLost.toFixed(2)} kg ({lossPercent.toFixed(1)}%) • Yield:{' '}
            {vendorYieldPct.toFixed(1)}%
          </span>
        </div>
        {highLossAlert && (
          <div className="font-bold">
            WARNING: Process weight loss exceeds 5% tolerance! Verify vendor Bhukki scrap return before confirming.
          </div>
        )}
        <div className="text-[11px] opacity-80">
          {bhukkiNum > 0
            ? `Auto-posting +${bhukkiNum} kg Bhukki scrap to Scrap Register. `
            : ''}
          {inwardMode === 'V2V'
            ? 'Creates a linked V2V_TRANSFER child challan with carried GST valuation and closes/updates parent challan.'
            : 'Strict QC Gate: Received OK quantity will automatically open a Vendor Inspection QC ticket.'}
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <SearchableSelect
          label={inwardMode === 'V2V' ? 'Next Process at Vendor B' : 'Move To Next Process'}
          value={nextProcess}
          options={processOptions.map((p) => ({ value: p, label: p }))}
          onChange={setNextProcess}
          placeholder="Search next process..."
          allowCustom
          addNewLabel="+ Add Process Stage"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Jobwork Inward', 'PRODUCTION', 'PROCESS_MASTER');
          }}
        />
        <Field label={inwardMode === 'V2V' ? 'V2V Transfer Remark' : 'Inward Remark'} value={remark} onChange={setRemark} placeholder="Challan / transport remarks..." />
      </div>
    </Modal>
  );
};

// ---------------- 4. PROCESS MASTER MODAL ----------------
interface ProcessModalProps {
  open: boolean;
  editing: ConfigMasterRecord | null;
  onClose: () => void;
}

export const ProcessMasterModal: React.FC<ProcessModalProps> = ({ open, editing, onClose }) => {
  const { configMasters, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [name, setName] = useState('');
  const [code, setCode] = useState('');
  const [category, setCategory] = useState('Machining');
  const [lineInspection, setLineInspection] = useState('Yes');
  const [remark, setRemark] = useState('');

  const initProcSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initProcSessionRef.current = null;
      return;
    }
    const sessionKey = editing?.id || 'new';
    if (initProcSessionRef.current === sessionKey) return;
    initProcSessionRef.current = sessionKey;
    setFormError(null);
    if (editing) {
      setName(editing.name);
      setCode(editing.code || '');
      setCategory(editing.category || 'Machining');
      setLineInspection(editing.flagA ? 'Yes' : 'No');
      setRemark(editing.subtitle || editing.details || '');
    } else {
      const count = configMasters.filter((c) => c.masterType === 'PROCESS_STAGE').length;
      setName('');
      setCode(`PRC-${String(count + 1).padStart(2, '0')}`);
      setCategory('Machining');
      setLineInspection('Yes');
      setRemark('');
    }
  }, [open, editing, configMasters]);

  const handleSave = async () => {
    if (saving) return;
    const effectiveCode = code.trim() || 'PRC';
    const validationErr = validateProcessMaster({
      name,
      code: effectiveCode,
      existingMasters: configMasters,
      editingId: editing?.id,
    });
    if (validationErr) {
      setFormError(validationErr);
      notify(validationErr, 'error');
      return;
    }
    setSaving(true);
    setFormError(null);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        {
          masterType: 'PROCESS_STAGE',
          code: code.trim() || 'PRC',
          name: name.trim(),
          subtitle: remark.trim(),
          category,
          status: 'ACTIVE',
          numericA: 0,
          numericB: 0,
          numericC: 0,
          flagA: lineInspection === 'Yes',
          flagB: false,
          colorCode: '',
          refCode: '',
          details: remark.trim(),
          entryType: '',
          calcType: '',
          calcOn: '',
          amountEffect: '',
          position: '',
          ledgerName: '',
          parentGroup: '',
          nature: '',
          effectIn: '',
          taxNames: '',
          expenseNames: '',
          symbol: '',
        },
        'Process Master',
        name.trim()
      );
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save Process.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Edit' : 'Add'} Production Process`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Process" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={formError} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Process Name *" value={name} onChange={setName} placeholder="e.g. VMC Machining" />
        <Field label="Process Code" value={code} onChange={setCode} mono placeholder="PRC-19" />
        <SelectField label="Process Type" value={category} options={['Machining', 'Forging', 'Other']} onChange={setCategory} />
        <SelectField label="Line Inspection Required" value={lineInspection} options={['Yes', 'No']} onChange={setLineInspection} />
      </div>
      <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} placeholder="Process notes or inspection checks..." />
    </Modal>
  );
};

// ---------------- 5. REASON MASTER MODAL ----------------
export type ReasonCategoryKey = 'REJECTION_REASON' | 'IDLE_REASON' | 'REWORK_REASON' | 'NON_FEASIBILITY_REASON';

interface ReasonModalProps {
  open: boolean;
  editing: ConfigMasterRecord | null;
  defaultCategory: ReasonCategoryKey;
  onClose: () => void;
}

export const ReasonMasterModal: React.FC<ReasonModalProps> = ({ open, editing, defaultCategory, onClose }) => {
  const { configMasters, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [masterType, setMasterType] = useState<ReasonCategoryKey>(defaultCategory);
  const [code, setCode] = useState('');
  const [name, setName] = useState('');

  const prefixFor = (t: ReasonCategoryKey) =>
    t === 'REJECTION_REASON' ? 'RJ' : t === 'IDLE_REASON' ? 'ID' : t === 'REWORK_REASON' ? 'RW' : 'NF';

  const initReasonSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initReasonSessionRef.current = null;
      return;
    }
    const sessionKey = `${editing?.id || 'new'}:${defaultCategory}`;
    if (initReasonSessionRef.current === sessionKey) return;
    initReasonSessionRef.current = sessionKey;
    setFormError(null);
    if (editing) {
      setMasterType((editing.masterType as ReasonCategoryKey) || defaultCategory);
      setCode(editing.code || '');
      setName(editing.name || '');
    } else {
      setMasterType(defaultCategory);
      const count = configMasters.filter((c) => c.masterType === defaultCategory).length;
      setCode(`${prefixFor(defaultCategory)} - ${String(count + 1).padStart(3, '0')}`);
      setName('');
    }
  }, [open, editing, defaultCategory, configMasters]);

  const handleSave = async () => {
    if (saving) return;
    const effectiveCode = code.trim() || `${prefixFor(masterType)} - 001`;
    const validationErr = validateReasonMaster({
      masterType,
      code: effectiveCode,
      name,
      existingMasters: configMasters,
      editingId: editing?.id,
    });
    if (validationErr) {
      setFormError(validationErr);
      notify(validationErr, 'error');
      return;
    }
    setSaving(true);
    setFormError(null);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        {
          masterType,
          code: code.trim() || `${prefixFor(masterType)} - 001`,
          name: name.trim(),
          subtitle: '',
          category: masterType,
          status: 'ACTIVE',
          numericA: 0,
          numericB: 0,
          numericC: 0,
          flagA: false,
          flagB: false,
          colorCode: '',
          refCode: '',
          details: '',
          entryType: '',
          calcType: '',
          calcOn: '',
          amountEffect: '',
          position: '',
          ledgerName: '',
          parentGroup: '',
          nature: '',
          effectIn: '',
          taxNames: '',
          expenseNames: '',
          symbol: '',
        },
        'Reason Master',
        `${code.trim()} ${name.trim()}`
      );
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save Reason.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Edit' : 'Add'} Reason Master Entry`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Reason" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={formError} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <SelectField
          label="Reason Type"
          value={masterType}
          options={['REJECTION_REASON', 'IDLE_REASON', 'REWORK_REASON', 'NON_FEASIBILITY_REASON']}
          onChange={(v) => setMasterType(v as ReasonCategoryKey)}
        />
        <Field label="Reason Code *" value={code} onChange={setCode} mono placeholder="RJ - 018" />
      </div>
      <Field label="Reason Description *" value={name} onChange={setName} placeholder="e.g. Porosity / Blow Hole" />
    </Modal>
  );
};
