import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  Download,
  Edit2,
  FileText,
  Layers,
  Plus,
  Trash2,
  X,
} from 'lucide-react';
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
import { DriveAttachmentControl } from '../components/DriveAttachmentControl';
import {
  computeFinalQcPassSummary,
  computeUnpackedPrcBatches,
  evaluateDeliveryChallanGate,
  evaluatePackingGate,
  isBoughtOutItemType,
  roundQty,
} from '../lib/erpValidation';
import {
  buildSalesRbacCapabilities,
  computeAlreadyDispatchedForSo,
  computeAlreadyPackedForSo,
  isClosedDispatchStatus,
  normSalesKey,
  validateDispatchSave,
  validateSalesDocSave,
} from '../lib/salesValidation';
import {
  buildChallanPrefillFromPacking,
  buildChallanPrefillFromSoRemaining,
  computePackingSlipConsumption,
  EMPTY_LOGISTICS_META,
  parseLogisticsMeta,
  recomputeChallanDeltaForLineChange,
  serializeBoxDetailsWithLogistics,
  stripLogisticsMeta,
  type PodStatus,
} from '../lib/packingDispatchEngine';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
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
  SALES_ORDER_DIFF_FIELDS,
  type ConflictAnalysisResult,
  type ConflictBaselineSnapshot,
  type FieldDiffItem,
} from '../lib/conflictDiffEngine';
import {
  DEFAULT_GVPL_QUOTATION_TERMS,
  GST_RATE_OPTIONS,
  calculateSalesTaxSummary,
  effectiveDispatchType,
  lineTaxableAmount,
  parseChallanBatches,
  parsePackingBatches,
  parseSalesLines,
  serializeChallanBatches,
  serializePackingBatches,
  serializeSalesLines,
  todayIsoDate,
  type ChallanBatchRow,
  type PackingBatchRow,
  type SalesLineItem,
} from '../lib/salesHelpers';
import {
  buildSpecialRequirementsBanner,
  evaluateSalesFeasibility,
  parseSalesOrderMeta,
  SALES_ORDER_MODES,
  serializeTermsWithOrderMeta,
  SPECIAL_REQUIREMENTS_OPTIONS,
  stripSalesOrderMeta,
  type SalesOrderMode,
} from '../lib/salesFeasibilityEngine';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  nextPrcNumber,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import { nextPurchaseDocNo, serializePurchaseLineItems } from '../data/purchaseCatalog';
import { resolveWorkbenchForProduct } from '../lib/itemWorkbench';
import { evaluatePartyCreditStatus, fmtInr } from '../lib/phase4Engines';
import { safeLower, safeStr } from '../lib/cloudSanitizer';
import { AdminOverrideModal, SalesQapPanel, Stage8PaintNameplatePanel } from '../components/ValveLifecyclePanels';
import {
  EMPTY_SALES_QAP_META,
  EMPTY_STAGE8_META,
  evaluateDispatchComplianceGate,
  evaluateQapGadGate,
  mergeSalesQapMeta,
  mergeStage8DispatchMeta,
  parseSalesQapMeta,
  parseStage8DispatchMeta,
  stripSalesQapMeta,
  stripStage8DispatchMeta,
  type ComplianceGateResult,
  type SalesQapMeta,
  type Stage8DispatchMeta,
} from '../lib/valveLifecycleEngine';
import { printSsNameplateWeb } from '../lib/valveLifecyclePrint';
import {
  DEFAULT_EXPORT_CRATING_META,
  DEFAULT_SALES_GOV_META,
  mergeExportCratingMeta,
  mergeSalesGovernanceMeta,
  parseExportCratingMeta,
  parseSalesGovernanceMeta,
  resolveTransactionApproval,
  stripSalesGovernanceMeta,
  type ExportCratingMeta,
  type SalesGovernanceMeta,
} from '../lib/enterpriseUpgradeEngine';
import { FIRESTORE_COLLECTIONS, type DispatchRecord, type PrcRecord, type PurchaseDocRecord, type SalesDocRecord } from '../types/erp';

type SalesDocMode = 'ENQUIRY' | 'QUOTATION' | 'SALES_ORDER';
type SalesDocPayload = Omit<SalesDocRecord, 'id' | 'memberUids' | 'createdBy' | 'createdAtMillis' | 'updatedAtMillis'>;
type DispatchPayload = Omit<DispatchRecord, 'id' | 'memberUids' | 'createdBy'>;

// ---------------------------------------------------------------------------
// 1. RIGHT SLIDE-OVER LINE ITEM DRAWER (Enquiry / Quotation / Order / Challan)
// ---------------------------------------------------------------------------
export const SalesLineItemDrawer: React.FC<{
  open: boolean;
  mode: SalesDocMode | 'CHALLAN';
  initial: SalesLineItem | null;
  onClose: () => void;
  onSave: (line: SalesLineItem) => void;
}> = ({ open, mode, initial, onClose, onSave }) => {
  const { items } = useErp();

  const [itemId, setItemId] = useState('');
  const [itemCode, setItemCode] = useState('');
  const [itemName, setItemName] = useState('');
  const [partDrgNo, setPartDrgNo] = useState('');
  const [materialGrade, setMaterialGrade] = useState('');
  const [hsnCode, setHsnCode] = useState('84818030');
  const [uom, setUom] = useState('NOS');
  const [fgWeightKg, setFgWeightKg] = useState('0');
  const [annualVol, setAnnualVol] = useState('0');
  const [moqQty, setMoqQty] = useState('1');
  const [qty, setQty] = useState('1');
  const [price, setPrice] = useState('0');
  const [toolCost, setToolCost] = useState('0');
  const [discPercent, setDiscPercent] = useState('0');
  const [gstPercent, setGstPercent] = useState('18');
  const [revisionNo, setRevisionNo] = useState('00');
  const [drawingReceipt, setDrawingReceipt] = useState<'YES' | 'NO'>('NO');
  const [deliveryDate, setDeliveryDate] = useState(todayIsoDate());
  const [serialMode, setSerialMode] = useState<'AUTO' | 'CUSTOM' | 'NONE'>('AUTO');
  const [customSerials, setCustomSerials] = useState('');
  const [remark, setRemark] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const fgItems = useMemo(() => {
    const fg = items.filter((i) => i.itemType === 'FINISH_GOODS');
    const rest = items.filter((i) => i.itemType !== 'FINISH_GOODS' && i.itemType !== 'PRODUCT_GROUP');
    return [...fg, ...rest];
  }, [items]);

  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    const sk = `${mode}:${initial?.itemId || initial?.itemName || 'new'}`;
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    setError(null);
    if (initial) {
      setItemId(initial.itemId);
      setItemCode(initial.itemCode);
      setItemName(initial.itemName);
      setPartDrgNo(initial.partDrgNo);
      setMaterialGrade(initial.materialGrade);
      setHsnCode(initial.hsnCode || '84818030');
      setUom(initial.uom || 'NOS');
      setFgWeightKg(String(initial.fgWeightKg || 0));
      setAnnualVol(String(initial.annualVol || 0));
      setMoqQty(String(initial.moqQty || initial.qty || 1));
      setQty(String(initial.qty || 1));
      setPrice(String(initial.price || 0));
      setToolCost(String(initial.toolCost || 0));
      setDiscPercent(String(initial.discPercent || 0));
      setGstPercent(String(initial.gstPercent ?? 18));
      setRevisionNo(initial.revisionNo || '00');
      setDrawingReceipt(initial.drawingReceipt || 'NO');
      setDeliveryDate(initial.deliveryDate || todayIsoDate());
      setSerialMode(
        initial.serialMode === 'AUTO' || initial.serialMode === 'CUSTOM' || initial.serialMode === 'NONE'
          ? initial.serialMode
          : mode === 'SALES_ORDER'
            ? 'AUTO'
            : 'NONE'
      );
      setCustomSerials(initial.customSerials || '');
      setRemark(initial.remark || '');
    } else {
      setItemId('');
      setItemCode('');
      setItemName('');
      setPartDrgNo('');
      setMaterialGrade('');
      setHsnCode('84818030');
      setUom('NOS');
      setFgWeightKg('0');
      setAnnualVol('0');
      setMoqQty('1');
      setQty('1');
      setPrice('0');
      setToolCost('0');
      setDiscPercent('0');
      setGstPercent('18');
      setRevisionNo('00');
      setDrawingReceipt('NO');
      setDeliveryDate(todayIsoDate());
      setSerialMode(mode === 'SALES_ORDER' ? 'AUTO' : 'NONE');
      setCustomSerials('');
      setRemark('');
    }
  }, [open, initial, mode]);

  if (!open) return null;

  const applyItemSelection = (selectedName: string) => {
    setItemName(selectedName);
    const matched = items.find((i) => safeLower(i.itemName) === safeLower(selectedName));
    if (matched) {
      setItemId(matched.id);
      setItemCode(matched.itemCode || '');
      if (matched.materialGrade) setMaterialGrade(matched.materialGrade);
      if (matched.hsnCode) setHsnCode(matched.hsnCode);
      if (matched.uom) setUom(matched.uom);
      if (matched.weightKg > 0) setFgWeightKg(String(matched.weightKg));
      if (matched.price > 0) setPrice(String(matched.price));
      if (matched.gstPercent >= 0) setGstPercent(String(matched.gstPercent));
    }
  };

  const handleConfirm = () => {
    if (!itemName.trim()) {
      setError('Select or add a Finish Goods item.');
      return;
    }
    const q = mode === 'ENQUIRY' ? Number(moqQty) || Number(qty) || 1 : Number(qty) || 0;
    if (q <= 0) {
      setError('Quantity must be greater than zero.');
      return;
    }
    onSave({
      itemId,
      itemCode: itemCode.trim(),
      itemName: itemName.trim(),
      partDrgNo: partDrgNo.trim(),
      materialGrade: materialGrade.trim(),
      hsnCode: hsnCode.trim() || '84818030',
      uom: uom.trim() || 'NOS',
      fgWeightKg: Number(fgWeightKg) || 0,
      annualVol: Number(annualVol) || 0,
      moqQty: Number(moqQty) || q,
      qty: q,
      price: Number(price) || 0,
      toolCost: Number(toolCost) || 0,
      discPercent: Number(discPercent) || 0,
      gstPercent: Number(gstPercent) || 0,
      revisionNo: revisionNo.trim() || '00',
      drawingReceipt,
      deliveryDate: deliveryDate.trim(),
      remark: remark.trim(),
      serialMode: mode === 'SALES_ORDER' ? serialMode : (initial?.serialMode || 'NONE'),
      customSerials: mode === 'SALES_ORDER' && serialMode === 'CUSTOM' ? customSerials.trim() : '',
    });
  };

  const previewTaxable = lineTaxableAmount({
    itemId,
    itemCode,
    itemName,
    partDrgNo,
    materialGrade,
    hsnCode,
    uom,
    fgWeightKg: Number(fgWeightKg) || 0,
    annualVol: Number(annualVol) || 0,
    moqQty: Number(moqQty) || 1,
    qty: mode === 'ENQUIRY' ? Number(moqQty) || Number(qty) || 1 : Number(qty) || 0,
    price: Number(price) || 0,
    toolCost: Number(toolCost) || 0,
    discPercent: Number(discPercent) || 0,
    gstPercent: Number(gstPercent) || 0,
    revisionNo,
    drawingReceipt,
    deliveryDate,
    remark,
  });

  return (
    <>
      <div className="fixed inset-0 z-[65] flex justify-end bg-slate-950/55">
        <div className="w-full max-w-lg h-full bg-[var(--gvpl-card)] border-l border-[var(--gvpl-border)] shadow-2xl flex flex-col">
          <div className="flex items-center justify-between px-5 py-3.5 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
                {initial ? 'Edit Line Item' : 'Add Finish Goods Item'}
              </h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Auto-fills HSN, GST %, UOM, Grade, Weight &amp; Price from Item Master
              </p>
            </div>
            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-md text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-border)]/40"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <div className="flex-1 overflow-y-auto p-5 space-y-3.5">
            <InlineFormError message={error} />

            <SearchableSelect
              label="Finish Goods / Valve Item *"
              value={itemName}
              options={fgItems.map((i) => ({
                value: i.itemName,
                label: i.itemName,
                sublabel: `${i.itemCode || '-'} • ${i.materialGrade || i.itemType} • Stock: ${i.stockQty} ${i.uom}`,
                badge: i.itemType === 'FINISH_GOODS' ? 'FG' : i.itemType.slice(0, 4),
              }))}
              onChange={applyItemSelection}
              placeholder="Search valve / finish goods..."
              allowCustom
              addNewLabel="+ Add Finish Goods"
              onAddNew={(q) => setQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'FINISH_GOODS' })}
            />

            <div className="grid grid-cols-2 gap-3">
              <Field label="Part / Drg No." value={partDrgNo} onChange={setPartDrgNo} mono placeholder="e.g. DRG-GV-105" />
              <Field label="Material Grade" value={materialGrade} onChange={setMaterialGrade} placeholder="ASTM A105 / CF8M" />
            </div>

            <div className="grid grid-cols-3 gap-2.5">
              <Field label="HSN Code" value={hsnCode} onChange={setHsnCode} mono />
              <Field label="UOM" value={uom} onChange={setUom} />
              <Field label="FG Weight (kg)" value={fgWeightKg} onChange={setFgWeightKg} type="number" />
            </div>

            {mode === 'ENQUIRY' ? (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <Field label="MOQ / Lot Qty *" value={moqQty} onChange={setMoqQty} type="number" />
                  <Field label="Annual Volume" value={annualVol} onChange={setAnnualVol} type="number" />
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <SelectField
                    label="Drawing Receipt"
                    value={drawingReceipt}
                    onChange={(v) => setDrawingReceipt(v as 'YES' | 'NO')}
                    options={[
                      { value: 'YES', label: 'YES — Drawing Received' },
                      { value: 'NO', label: 'NO — Pending Drawing' },
                    ]}
                  />
                  <Field label="Revision No." value={revisionNo} onChange={setRevisionNo} mono />
                </div>
              </>
            ) : mode === 'CHALLAN' ? (
              <div className="grid grid-cols-2 gap-3">
                <Field label="Dispatched Qty *" value={qty} onChange={setQty} type="number" />
                <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
              </div>
            ) : (
              <>
                <div className="grid grid-cols-3 gap-2.5">
                  <Field label="Qty *" value={qty} onChange={setQty} type="number" />
                  <Field label="Unit Price *" value={price} onChange={setPrice} type="number" />
                  <Field label="Disc (%)" value={discPercent} onChange={setDiscPercent} type="number" />
                </div>
                <div className="grid grid-cols-3 gap-2.5">
                  <SelectField
                    label="GST (%)"
                    value={gstPercent}
                    onChange={setGstPercent}
                    options={GST_RATE_OPTIONS.map((r) => ({ value: String(r), label: `${r}%` }))}
                  />
                  {mode === 'QUOTATION' ? (
                    <Field label="Tool Cost" value={toolCost} onChange={setToolCost} type="number" />
                  ) : (
                    <Field label="Delivery Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
                  )}
                  <Field label="Annual Vol" value={annualVol} onChange={setAnnualVol} type="number" />
                </div>
                <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-3.5 py-2.5 flex items-center justify-between text-xs">
                  <span className="text-[var(--gvpl-text-sec)] font-medium">Line Taxable Amount</span>
                  <span className="font-mono font-bold text-sm text-[var(--gvpl-accent)]">
                    {previewTaxable.toFixed(2)}
                  </span>
                </div>
                {mode === 'SALES_ORDER' && (
                  <div className="rounded-lg border border-blue-200 dark:border-blue-800/60 bg-blue-50/50 dark:bg-blue-950/20 p-3 space-y-2">
                    <SelectField
                      label="Valve Serial Numbering Mode"
                      value={serialMode}
                      onChange={(v) => setSerialMode(v as 'AUTO' | 'CUSTOM' | 'NONE')}
                      options={[
                        { value: 'AUTO', label: 'AUTO — Reserve Next Available Cloud Sequence' },
                        { value: 'CUSTOM', label: 'CUSTOM — Enter Specific Customer Serials' },
                        { value: 'NONE', label: 'NONE — Unserialized / General Stock' },
                      ]}
                    />
                    {serialMode === 'CUSTOM' && (
                      <TextAreaField
                        label="Custom Valve Serial Numbers (comma or newline separated)"
                        value={customSerials}
                        onChange={setCustomSerials}
                        rows={2}
                      />
                    )}
                  </div>
                )}
              </>
            )}

            <TextAreaField label="Line Item Remark / Specification" value={remark} onChange={setRemark} rows={2} />
          </div>

          <div className="px-5 py-3.5 bg-[var(--gvpl-header)] border-t border-[var(--gvpl-border)] flex justify-end gap-2">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)] text-[var(--gvpl-text)]"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleConfirm}
              className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
            >
              <Check className="w-3.5 h-3.5" />
              {initial ? 'Update Line' : 'Add Line'}
            </button>
          </div>
        </div>
      </div>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created) => applyItemSelection(created)}
      />
    </>
  );
};

// ---------------------------------------------------------------------------
// 2. SALES DOCUMENT MODAL (ENQUIRY / QUOTATION / SALES ORDER)
// ---------------------------------------------------------------------------
export const SalesDocumentModal: React.FC<{
  open: boolean;
  mode: SalesDocMode;
  initial: SalesDocRecord | null;
  defaultDocNo: string;
  approvedQuotations: SalesDocRecord[];
  onClose: () => void;
  onSave: (payload: SalesDocPayload, existingId: string | null) => Promise<void>;
}> = ({ open, mode, initial, defaultDocNo, approvedQuotations, onClose, onSave }) => {
  const {
    parties,
    items,
    configMasters,
    bomDefinitions,
    allSalesDocs,
    allDispatchRecords,
    allPurchaseDocs,
    allPrcOrders,
    machineDowntime,
    financeVouchers,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    financialYear,
    currentMember,
    webAppSettings,
    saveRecord,
    notify,
  } = useErp();

  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWriteModule('Packing & Dispatch'),
        canModifySales: canModifyModule('Packing & Dispatch'),
        canDeleteSales: canDeleteModule('Packing & Dispatch'),
        canModifyNpd: canModifyModule('NPD'),
        canWritePurchase: canWriteModule('Purchase'),
        canWriteProduction: canWriteModule('Production'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );

  const [docNo, setDocNo] = useState(defaultDocNo);
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [customerId, setCustomerId] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [customerGstin, setCustomerGstin] = useState('');
  const [currency, setCurrency] = useState('INR');
  const [gstType, setGstType] = useState<'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST'>('LOCAL');
  const [revisionNo, setRevisionNo] = useState('00');
  const [refDocNo, setRefDocNo] = useState('');
  const [customerPoNo, setCustomerPoNo] = useState('');
  const [customerPoDate, setCustomerPoDate] = useState('');
  const [deliveryDate, setDeliveryDate] = useState(todayIsoDate());
  const [salesExecutive, setSalesExecutive] = useState('');
  const [feasibleStatus, setFeasibleStatus] = useState<'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE'>('PENDING');
  const [status, setStatus] = useState<SalesDocRecord['status']>('PENDING');
  const [freightAmount, setFreightAmount] = useState('0');
  const [packingAmount, setPackingAmount] = useState('0');
  const [termsText, setTermsText] = useState(DEFAULT_GVPL_QUOTATION_TERMS);
  const [remark, setRemark] = useState('');
  const [lines, setLines] = useState<SalesLineItem[]>([]);

  // Special Order Modes & Special Customer Requirements
  const [orderMode, setOrderMode] = useState<SalesOrderMode>('STANDARD');
  const [specialReqs, setSpecialReqs] = useState<string[]>([]);
  const [customSpecNote, setCustomSpecNote] = useState('');
  const [clientSuppliedItems, setClientSuppliedItems] = useState('');
  const [qapMeta, setQapMeta] = useState<SalesQapMeta>({ ...EMPTY_SALES_QAP_META });
  const [govMeta, setGovMeta] = useState<SalesGovernanceMeta>({ ...DEFAULT_SALES_GOV_META });
  const [showPayForm, setShowPayForm] = useState(false);
  const [payMilestone, setPayMilestone] = useState('Advance 30%');
  const [payAmount, setPayAmount] = useState('');
  const [showGovHistory, setShowGovHistory] = useState(false);
  const [govNotice, setGovNotice] = useState<string | null>(null);
  const [qapGateModal, setQapGateModal] = useState<{
    gate: ComplianceGateResult;
    pendingAction: (overrideReason?: string) => Promise<void>;
  } | null>(null);
  const [autoDemandBusy, setAutoDemandBusy] = useState(false);

  const [showTerms, setShowTerms] = useState(false);
  const [showImportQuo, setShowImportQuo] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingLineIdx, setEditingLineIdx] = useState<number | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [creditOverride, setCreditOverride] = useState(false);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const sessionKey = `sales_doc:${mode}:${initial?.id || 'new'}`;

  const customers = useMemo(
    () => parties.filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'LEAD' || p.partyType === 'BOTH'),
    [parties]
  );

  const buildCleanSalesDocValues = useCallback(() => {
    if (initial) {
      const parsedMeta = parseSalesOrderMeta(initial.termsAndConditions);
      return {
        docNo: initial.docNo || defaultDocNo,
        docDate: initial.docDate || todayIsoDate(),
        customerId: initial.sourceDocId || '',
        customerName: initial.customerName || '',
        customerGstin: initial.customerGstin || '',
        currency: initial.currency || 'INR',
        gstType: (initial.gstType || 'LOCAL') as 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST',
        revisionNo: initial.revNo || '00',
        refDocNo: initial.sourceDocNo || '',
        customerPoNo: initial.refNo || '',
        customerPoDate: initial.refDate || '',
        deliveryDate: initial.deliveryDate || todayIsoDate(),
        salesExecutive: initial.createdByName || currentMember?.displayName || '',
        feasibleStatus: (initial.feasibleStatus || 'PENDING') as 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE',
        status: (initial.status || 'PENDING') as SalesDocRecord['status'],
        freightAmount: String(initial.freightAmount || 0),
        packingAmount: String(initial.packingAmount || 0),
        orderMode: parsedMeta.orderMode,
        specialReqs: parsedMeta.specialRequirements,
        customSpecNote: parsedMeta.customSpecNote,
        clientSuppliedItems: parsedMeta.clientSuppliedItems,
        termsText: stripSalesOrderMeta(stripSalesGovernanceMeta(initial.termsAndConditions)) || DEFAULT_GVPL_QUOTATION_TERMS,
        remark: stripSalesQapMeta(initial.remark || ''),
        qapMeta: parseSalesQapMeta(initial.remark),
        govMeta: parseSalesGovernanceMeta(initial),
        lines: parseSalesLines(initial.itemsJson),
      };
    }
    return {
      docNo: defaultDocNo,
      docDate: todayIsoDate(),
      customerId: '',
      customerName: '',
      customerGstin: '',
      currency: 'INR',
      gstType: 'LOCAL' as 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST',
      revisionNo: '00',
      refDocNo: '',
      customerPoNo: '',
      customerPoDate: '',
      deliveryDate: todayIsoDate(),
      salesExecutive: currentMember?.displayName || '',
      feasibleStatus: 'PENDING' as 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE',
      status: 'PENDING' as SalesDocRecord['status'],
      freightAmount: '0',
      packingAmount: '0',
      orderMode: 'STANDARD' as SalesOrderMode,
      specialReqs: [] as string[],
      customSpecNote: '',
      clientSuppliedItems: '',
      termsText: mode === 'QUOTATION' ? DEFAULT_GVPL_QUOTATION_TERMS : '',
      remark: '',
      qapMeta: { ...EMPTY_SALES_QAP_META },
      govMeta: { ...DEFAULT_SALES_GOV_META, salesOrderRef: defaultDocNo },
      lines: [] as SalesLineItem[],
    };
  }, [initial, defaultDocNo, mode, currentMember]);

  const applySalesDocValues = useCallback((v: ReturnType<typeof buildCleanSalesDocValues>) => {
    setDocNo(v.docNo);
    setDocDate(v.docDate);
    setCustomerId(v.customerId);
    setCustomerName(v.customerName);
    setCustomerGstin(v.customerGstin);
    setCurrency(v.currency);
    setGstType(v.gstType);
    setRevisionNo(v.revisionNo);
    setRefDocNo(v.refDocNo);
    setCustomerPoNo(v.customerPoNo);
    setCustomerPoDate(v.customerPoDate);
    setDeliveryDate(v.deliveryDate);
    setSalesExecutive(v.salesExecutive);
    setFeasibleStatus(v.feasibleStatus);
    setStatus(v.status);
    setFreightAmount(v.freightAmount);
    setPackingAmount(v.packingAmount);
    setOrderMode(v.orderMode);
    setSpecialReqs(v.specialReqs);
    setCustomSpecNote(v.customSpecNote);
    setClientSuppliedItems(v.clientSuppliedItems);
    setTermsText(v.termsText);
    setRemark(v.remark);
    setQapMeta(v.qapMeta || { ...EMPTY_SALES_QAP_META });
    setGovMeta(v.govMeta || { ...DEFAULT_SALES_GOV_META });
    setLines(v.lines);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === sessionKey) return;
    initSessionRef.current = sessionKey;
    setError(null);
    setSaving(false);
    setShowTerms(false);
    setShowImportQuo(false);
    setCreditOverride(false);
    const clean = buildCleanSalesDocValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(sessionKey);
    if (saved && saved.data && typeof saved.data === 'object') {
      const sd = saved.data;
      applySalesDocValues({
        ...clean,
        ...sd,
        docNo: safeStr(sd.docNo, clean.docNo),
        customerName: safeStr(sd.customerName, clean.customerName),
        specialReqs: Array.isArray(sd.specialReqs) ? sd.specialReqs.filter((x) => typeof x === 'string') : clean.specialReqs,
        lines: Array.isArray(sd.lines) ? sd.lines : clean.lines,
      });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applySalesDocValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, sessionKey, buildCleanSalesDocValues, applySalesDocValues]);

  const draftSnapshot = useMemo(
    () => ({
      docNo,
      docDate,
      customerId,
      customerName,
      customerGstin,
      currency,
      gstType,
      revisionNo,
      refDocNo,
      customerPoNo,
      customerPoDate,
      deliveryDate,
      salesExecutive,
      feasibleStatus,
      status,
      freightAmount,
      packingAmount,
      orderMode,
      specialReqs,
      customSpecNote,
      clientSuppliedItems,
      termsText,
      remark,
      lines,
    }),
    [
      docNo,
      docDate,
      customerId,
      customerName,
      customerGstin,
      currency,
      gstType,
      revisionNo,
      refDocNo,
      customerPoNo,
      customerPoDate,
      deliveryDate,
      salesExecutive,
      feasibleStatus,
      status,
      freightAmount,
      packingAmount,
      orderMode,
      specialReqs,
      customSpecNote,
      clientSuppliedItems,
      termsText,
      remark,
      lines,
    ]
  );

  const [activeStep, setActiveStep] = useState(0);
  const [draftSavedAt, setDraftSavedAt] = useState<number | null>(null);
  const conflictBaselineRef = useRef<ConflictBaselineSnapshot<Record<string, unknown>> | null>(null);
  const [conflictAnalysis, setConflictAnalysis] = useState<ConflictAnalysisResult | null>(null);
  const [pendingSavePayload, setPendingSavePayload] = useState<SalesDocPayload | null>(null);

  useEffect(() => {
    if (!open || !initial?.id) {
      conflictBaselineRef.current = null;
      setConflictAnalysis(null);
      setPendingSavePayload(null);
      return;
    }
    const baseRecord = initial as unknown as Record<string, unknown>;
    conflictBaselineRef.current = createConflictBaseline({
      entityType: mode,
      entityId: initial.id,
      label: initial.docNo || initial.id,
      record: baseRecord,
    });
  }, [open, initial?.id, mode]);

  useDraftAutoSave({
    open,
    draftKey: sessionKey,
    sessionKey,
    snapshot: draftSnapshot,
    baselineRef,
    onSavedAt: setDraftSavedAt,
  });

  const handleDiscardDraft = () => {
    clearLocalDraft(sessionKey);
    const clean = buildCleanSalesDocValues();
    baselineRef.current = JSON.stringify(clean);
    applySalesDocValues(clean);
    setDraftRestoredAt(null);
  };

  const taxSummary = useMemo(
    () => calculateSalesTaxSummary(lines, Number(freightAmount) || 0, Number(packingAmount) || 0, gstType),
    [lines, freightAmount, packingAmount, gstType]
  );

  const creditStatus = useMemo(() => {
    if (mode !== 'SALES_ORDER' || !customerName.trim()) return null;
    return evaluatePartyCreditStatus(customerName, parties, financeVouchers, taxSummary.netAmount);
  }, [mode, customerName, parties, financeVouchers, taxSummary.netAmount]);

  const currentOrderMeta = useMemo(
    () => ({
      orderMode,
      specialRequirements: specialReqs,
      customSpecNote,
      clientSuppliedItems,
      estMinDays: 0,
      estMaxDays: 0,
      estMinDate: '',
      estMaxDate: '',
    }),
    [orderMode, specialReqs, customSpecNote, clientSuppliedItems]
  );

  const feasibility = useMemo(
    () =>
      evaluateSalesFeasibility({
        lines,
        allItems: items,
        allSalesDocs,
        allPurchaseDocs,
        downtimeRecords: machineDowntime,
        allDispatches: allDispatchRecords,
        currentOrderId: initial?.id || '',
        meta: currentOrderMeta,
      }),
    [lines, items, allSalesDocs, allPurchaseDocs, machineDowntime, allDispatchRecords, initial?.id, currentOrderMeta]
  );

  if (!open) return null;

  const applyCustomer = (name: string) => {
    setCustomerName(name);
    const matched = parties.find((p) => safeLower(p.companyName) === safeLower(name));
    if (matched) {
      if (matched.gstin) {
        setCustomerGstin(matched.gstin);
        setGstType(matched.gstin.startsWith('24') ? 'LOCAL' : 'INTERSTATE');
      } else {
        setCustomerGstin('');
        const st = (matched.state || '').trim().toLowerCase();
        setGstType(!st || st === 'gujarat' || st === 'gj' ? 'LOCAL' : 'INTERSTATE');
      }
      if (matched.currency) setCurrency(matched.currency);
      if (matched.salesExecutive && !salesExecutive) setSalesExecutive(matched.salesExecutive);
    }
  };

  const handleImportQuotation = (q: SalesDocRecord) => {
    setCustomerId(q.id || '');
    setRefDocNo(q.docNo);
    setCustomerName(q.customerName || '');
    setCustomerGstin(q.customerGstin || '');
    setCurrency(q.currency || 'INR');
    setGstType(q.gstType || 'LOCAL');
    setFreightAmount(String(q.freightAmount || 0));
    setPackingAmount(String(q.packingAmount || 0));
    setTermsText(q.termsAndConditions || '');
    setLines(parseSalesLines(q.itemsJson));
    setShowImportQuo(false);
  };

  const handleSubmit = async () => {
    if (saving) return;
    if (!docNo.trim()) {
      setError('Document No. is required.');
      return;
    }
    const parsedFreight = freightAmount.trim() === '' ? 0 : Number(freightAmount.trim());
    const parsedPacking = packingAmount.trim() === '' ? 0 : Number(packingAmount.trim());
    const breached = Boolean(creditStatus?.isBreached);
    const creditTag = !breached
      ? ''
      : isAdmin && creditOverride
        ? '[ADMIN CREDIT OVERRIDE]'
        : isAdmin
          ? '[ADMIN CREDIT WARNING ACKNOWLEDGED]'
          : '[CREDIT HOLD — PENDING ADMIN APPROVAL]';
    const plainFinalRemark = [stripSalesQapMeta(remark.trim()), creditTag].filter(Boolean).join(' | ');
    const finalRemark = mergeSalesQapMeta(plainFinalRemark, qapMeta);
    const makerGate = resolveTransactionApproval({
      strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
      operatorMode: webAppSettings.activeOperatorMode,
      actorName: currentMember?.displayName || 'GVPL User',
      nowStamp: todayIsoDate(),
    });
    const gatedByMaker = mode === 'SALES_ORDER' && !initial?.id && makerGate.approvalState === 'PENDING_APPROVAL';
    const finalStatus =
      (breached && !(isAdmin && creditOverride)) || gatedByMaker
        ? 'PENDING'
        : !initial?.id && mode === 'SALES_ORDER' && makerGate.approvalState === 'APPROVED' && status === 'PENDING'
          ? 'APPROVED'
          : status;
    const nextGovMeta: SalesGovernanceMeta = {
      ...govMeta,
      isIbrOrder: govMeta.isIbrOrder || govMeta.subVoucherType === 'IBR_ORDER',
      salesOrderRef: docNo.trim(),
      approvalState:
        finalStatus === 'APPROVED'
          ? 'APPROVED'
          : finalStatus === 'CANCELLED' || finalStatus === 'REGRETTED'
            ? 'REJECTED'
            : finalStatus === 'SHORT_CLOSED'
              ? 'COMPLETED'
              : 'PENDING_APPROVAL',
      approvedBy:
        finalStatus === 'APPROVED'
          ? initial?.approvedBy || makerGate.approvedBy || currentMember?.displayName || ''
          : initial?.approvedBy || '',
      approvedAt:
        finalStatus === 'APPROVED'
          ? initial?.approvedDate || makerGate.approvedAt || todayIsoDate()
          : initial?.approvedDate || '',
    };
    const termsWithOrderMeta = serializeTermsWithOrderMeta(termsText, {
      ...currentOrderMeta,
      estMinDays: feasibility.minTotalDays,
      estMaxDays: feasibility.maxTotalDays,
      estMinDate: feasibility.minDeliveryDate,
      estMaxDate: feasibility.maxDeliveryDate,
    });
    const finalTermsWithGov =
      mode === 'SALES_ORDER' ? mergeSalesGovernanceMeta(termsWithOrderMeta, nextGovMeta) : termsWithOrderMeta;

    const validation = validateSalesDocSave({
      doc: {
        id: initial?.id || '',
        docType: mode,
        docNo: docNo.trim(),
        docDate: docDate.trim() || todayIsoDate(),
        revNo: revisionNo.trim() || '00',
        customerName: customerName.trim(),
        refNo: customerPoNo.trim(),
        refDate: customerPoDate.trim(),
        deliveryDate: deliveryDate.trim(),
        sourceDocId: customerId.trim(),
        sourceDocNo: refDocNo.trim(),
        freightAmount: parsedFreight,
        packingAmount: parsedPacking,
        status: finalStatus,
      },
      lines,
      existingDocs: allSalesDocs,
      previousDoc: initial,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      setError(validation.errors.join(' '));
      return;
    }
    setError(null);
    const payload: SalesDocPayload = {
      docType: mode,
      docNo: docNo.trim(),
      docDate: docDate.trim() || todayIsoDate(),
      revNo: revisionNo.trim() || '00',
      customerName: customerName.trim(),
      customerGstin: customerGstin.trim().toUpperCase(),
      currency: currency.trim().toUpperCase() || 'INR',
      gstType,
      refNo: customerPoNo.trim(),
      refDate: customerPoDate.trim(),
      deliveryDate: deliveryDate.trim(),
      sourceDocId: customerId.trim(),
      sourceDocNo: refDocNo.trim(),
      feasibleStatus,
      status: finalStatus,
      itemsJson: serializeSalesLines(lines),
      subTotal: taxSummary.subTotal,
      freightAmount: taxSummary.freightAmount,
      packingAmount: taxSummary.packingAmount,
      cgstAmount: taxSummary.cgstAmount,
      sgstAmount: taxSummary.sgstAmount,
      igstAmount: taxSummary.igstAmount,
      roundOffAmount: taxSummary.roundOffAmount,
      netAmount: taxSummary.netAmount,
      termsAndConditions: finalTermsWithGov,
      approvedBy: nextGovMeta.approvedBy,
      approvedDate: nextGovMeta.approvedAt,
      createdByName: salesExecutive.trim() || currentMember?.displayName || '',
      updatedByName: currentMember?.displayName || salesExecutive.trim() || '',
      remark: finalRemark,
    };

    // Optimistic 3-way conflict check when editing an existing document
    if (initial?.id && conflictBaselineRef.current) {
      const liveServer = allSalesDocs.find((d) => d.id === initial.id);
      if (liveServer) {
        const analysis = analyzeEditConflict({
          baseline: conflictBaselineRef.current,
          localRecord: payload as unknown as Record<string, unknown>,
          serverRecord: liveServer as unknown as Record<string, unknown>,
          fieldSpecs: SALES_ORDER_DIFF_FIELDS,
        });
        if (analysis.hasConflict) {
          setPendingSavePayload(payload);
          setConflictAnalysis(analysis);
          return;
        }
      }
    }

    setSaving(true);
    try {
      await onSave(payload, initial?.id || null);
      clearLocalDraft(sessionKey);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save sales document.');
    } finally {
      setSaving(false);
    }
  };

  const handleApplySalesConflictMerge = async (resolvedItems: FieldDiffItem[]) => {
    if (!initial?.id || !pendingSavePayload) return;
    const liveServer = allSalesDocs.find((d) => d.id === initial.id);
    if (!liveServer) {
      setConflictAnalysis(null);
      return;
    }
    const merged = applyConflictResolutions(
      liveServer as unknown as Record<string, unknown>,
      resolvedItems,
      pendingSavePayload as unknown as Record<string, unknown>
    ) as unknown as SalesDocPayload;
    setSaving(true);
    try {
      await onSave(merged, initial.id);
      clearLocalDraft(sessionKey);
      setConflictAnalysis(null);
      setPendingSavePayload(null);
      notify('Merged changes saved without overwriting teammate updates.');
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save merged sales document.');
    } finally {
      setSaving(false);
    }
  };

  const statusOptions =
    mode === 'ENQUIRY'
      ? [
          { value: 'PENDING', label: 'Pending' },
          { value: 'COMPLETED', label: 'Completed' },
          { value: 'REGRETTED', label: 'Regretted' },
        ]
      : mode === 'QUOTATION'
        ? [
            { value: 'PENDING', label: 'Pending' },
            { value: 'APPROVED', label: 'Approved' },
            { value: 'COMPLETED', label: 'Completed' },
            { value: 'CANCELLED', label: 'Cancelled' },
          ]
        : [
            { value: 'PENDING', label: 'Pending' },
            { value: 'APPROVED', label: 'Approved' },
            { value: 'SHORT_CLOSED', label: 'Short Closed' },
          ];

  const titleLabel =
    mode === 'ENQUIRY' ? 'Sales Enquiry' : mode === 'QUOTATION' ? 'Sales Quotation' : 'Sales Order';

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={initial?.id ? `Edit ${titleLabel} — ${initial.docNo}` : `Create ${titleLabel}`}
        subtitle="Connected live to Account Master, Item Master, Production PRCs & Dispatch"
        maxWidthClass="max-w-5xl"
        footer={
          <>
            <button
              type="button"
              disabled={saving}
              onClick={onClose}
              className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={saving} label={`Save ${titleLabel}`} onClick={handleSubmit} />
          </>
        }
      >
        <div className="space-y-4">
          <GuidedFormStepper
            steps={[
              {
                id: 'party',
                label: 'Party & PO',
                description: 'Customer details, GST type, PO number, and delivery dates',
                completed: Boolean(customerName.trim() && docNo.trim()),
              },
              {
                id: 'lines',
                label: `Line Items (${lines.length})`,
                description: 'Valve specifications, quantities, rates, and GST splits',
                completed: lines.length > 0,
              },
              {
                id: 'commercials',
                label: 'Commercials',
                description: 'Freight, packing, taxes, and credit status review',
                completed: taxSummary.netAmount > 0,
              },
              {
                id: 'review',
                label: 'Terms & Save',
                description: 'Delivery terms, remarks, and final Maker-Checker validation',
              },
            ]}
            activeStep={activeStep}
            onStepChange={setActiveStep}
            lastSavedAt={draftSavedAt ?? draftRestoredAt}
          />
          <DraftRestoredBanner restoredAt={draftRestoredAt} onDiscard={handleDiscardDraft} />
          <InlineFormError message={error} />
          <ConflictDiffModal
            open={Boolean(conflictAnalysis)}
            analysis={conflictAnalysis}
            saving={saving}
            onApplyMerge={(items) => void handleApplySalesConflictMerge(items)}
            onCancel={() => {
              setConflictAnalysis(null);
              setPendingSavePayload(null);
            }}
          />

          {mode === 'SALES_ORDER' && approvedQuotations.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-blue-200 bg-blue-50/70 dark:border-blue-900 dark:bg-blue-950/30 px-3.5 py-2.5">
              <div className="text-xs text-[var(--gvpl-text)]">
                Import items, pricing, GST &amp; customer directly from an approved Sales Quotation.
              </div>
              <button
                type="button"
                onClick={() => setShowImportQuo((v) => !v)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Download className="w-3.5 h-3.5" /> + Sales Quotation ({approvedQuotations.length})
              </button>
            </div>
          )}

          {showImportQuo && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2 max-h-48 overflow-y-auto">
              <div className="text-xs font-semibold text-[var(--gvpl-text)]">Select Quotation to Import:</div>
              {approvedQuotations.map((q) => (
                <button
                  key={q.id}
                  type="button"
                  onClick={() => handleImportQuotation(q)}
                  className="w-full text-left px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)] flex items-center justify-between text-xs"
                >
                  <div>
                    <span className="font-mono font-bold text-[var(--gvpl-accent)]">{q.docNo}</span>
                    <span className="mx-2 font-medium text-[var(--gvpl-text)]">{q.customerName}</span>
                    <span className="text-[var(--gvpl-text-meta)]">({parseSalesLines(q.itemsJson).length} items)</span>
                  </div>
                  <span className="font-mono font-semibold text-emerald-700 dark:text-emerald-400">
                    {q.currency} {Number(q.netAmount || 0).toFixed(2)}
                  </span>
                </button>
              ))}
            </div>
          )}

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <Field label={`${titleLabel} No. *`} value={docNo} onChange={setDocNo} mono />
            <Field label="Date *" value={docDate} onChange={setDocDate} type="date" />
            <SelectField label="Status" value={status} onChange={(v) => setStatus(v as SalesDocRecord['status'])} options={statusOptions} />
            {mode === 'QUOTATION' ? (
              <Field label="Revision No." value={revisionNo} onChange={setRevisionNo} mono />
            ) : mode === 'ENQUIRY' ? (
              <SelectField
                label="Feasible Status"
                value={feasibleStatus}
                onChange={(v) => setFeasibleStatus(v as SalesDocRecord['feasibleStatus'])}
                options={[
                  { value: 'PENDING', label: 'Pending Review' },
                  { value: 'FEASIBLE', label: 'Feasible' },
                  { value: 'NOT_FEASIBLE', label: 'Not Feasible' },
                ]}
              />
            ) : (
              <SelectField
                label="GST Type"
                value={gstType}
                onChange={(v) => setGstType(v as 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST')}
                options={[
                  { value: 'LOCAL', label: 'Local (CGST + SGST)' },
                  { value: 'INTERSTATE', label: 'Interstate (IGST)' },
                  { value: 'WITHOUT_GST', label: 'Without GST / Export' },
                ]}
              />
            )}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
            <div className="sm:col-span-6">
              <SearchableSelect
                label="Customer Name *"
                value={customerName}
                options={customers.map((c) => ({
                  value: c.companyName,
                  label: c.companyName,
                  sublabel: [c.city, c.gstin].filter(Boolean).join(' • '),
                  badge: c.currency || 'INR',
                }))}
                onChange={applyCustomer}
                placeholder="Search customer..."
                allowCustom
                addNewLabel="+ Add Customer"
                onAddNew={(q) => setQuickAdd({ type: 'CUSTOMER', initialQuery: q, defaultPartyType: 'CUSTOMER' })}
              />
            </div>
            <div className="sm:col-span-4">
              <Field label="Customer GSTIN" value={customerGstin} onChange={setCustomerGstin} mono placeholder="24XXXXXXXXXX1Z5" />
            </div>
            <div className="sm:col-span-2">
              <SelectField
                label="Currency"
                value={currency}
                onChange={setCurrency}
                options={[
                  { value: 'INR', label: 'INR' },
                  { value: 'USD', label: 'USD' },
                  { value: 'EUR', label: 'EUR' },
                  { value: 'GBP', label: 'GBP' },
                ]}
              />
            </div>
          </div>

          {creditStatus && (creditStatus.isBreached || creditStatus.currentOutstanding > 0) && (
            <div
              className={`rounded-lg border p-3 text-xs space-y-1.5 ${
                creditStatus.isBreached
                  ? 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
                  : 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="font-bold">
                  {creditStatus.isBreached
                    ? 'CREDIT LIMIT / 90+ DAYS OVERDUE RISK ALERT'
                    : 'Customer Receivable Exposure'}
                </div>
                <div className="font-mono text-[11px]">
                  Outstanding: INR {fmtInr(creditStatus.currentOutstanding)} / Limit: INR {fmtInr(creditStatus.creditLimitInr)}
                </div>
              </div>
              {creditStatus.warningReason && (
                <div className="text-[11px] font-semibold">{creditStatus.warningReason}</div>
              )}
              {creditStatus.isBreached && (
                isAdmin ? (
                  <label className="inline-flex items-center gap-2 text-[11px] font-bold cursor-pointer pt-1">
                    <input
                      type="checkbox"
                      checked={creditOverride}
                      onChange={(e) => setCreditOverride(e.target.checked)}
                    />
                    Admin Override: Approve Sales Order despite Credit Limit / 90+ Day Overdue breach
                  </label>
                ) : (
                  <div className="text-[11px]">
                    Credit Hold Notice: Order will save as <b>PENDING</b> for GVPL Admin override approval.
                  </div>
                )
              )}
            </div>
          )}

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <Field label="Ref. Doc No." value={refDocNo} onChange={setRefDocNo} mono placeholder={mode === 'SALES_ORDER' ? 'SQ/25-26/...' : 'SE/25-26/...'} />
            {mode === 'SALES_ORDER' ? (
              <>
                <Field label="Cust. PO No." value={customerPoNo} onChange={setCustomerPoNo} mono />
                <Field label="Cust. PO Date" value={customerPoDate} onChange={setCustomerPoDate} type="date" />
              </>
            ) : (
              <>
                <Field label="Sales Executive" value={salesExecutive} onChange={setSalesExecutive} />
                {mode === 'QUOTATION' ? (
                  <SelectField
                    label="GST Type"
                    value={gstType}
                    onChange={(v) => setGstType(v as 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST')}
                    options={[
                      { value: 'LOCAL', label: 'Local (CGST+SGST)' },
                      { value: 'INTERSTATE', label: 'Interstate (IGST)' },
                      { value: 'WITHOUT_GST', label: 'Without GST' },
                    ]}
                  />
                ) : (
                  <Field label="Expected Delivery" value={deliveryDate} onChange={setDeliveryDate} type="date" />
                )}
              </>
            )}
            <Field label="Delivery / Valid Date" value={deliveryDate} onChange={setDeliveryDate} type="date" />
          </div>

          {mode === 'SALES_ORDER' && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="text-xs font-bold text-[var(--gvpl-text)]">
                  SO Governance, Incoterms &amp; IBR Boiler Mandate
                </div>
                <label className="inline-flex items-center gap-2 text-xs font-semibold cursor-pointer text-[var(--gvpl-accent)]">
                  <input
                    type="checkbox"
                    checked={govMeta.isIbrOrder}
                    onChange={(e) =>
                      setGovMeta((prev) => ({
                        ...prev,
                        isIbrOrder: e.target.checked,
                        subVoucherType: e.target.checked ? 'IBR_ORDER' : prev.subVoucherType === 'IBR_ORDER' ? 'DOMESTIC' : prev.subVoucherType,
                      }))
                    }
                  />
                  IBR Statutory Order (Enforce Form III-C + Boiler Inspector Witness)
                </label>
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
                <SelectField
                  label="SO Voucher Type"
                  value={govMeta.subVoucherType}
                  onChange={(v) =>
                    setGovMeta((prev) => ({
                      ...prev,
                      subVoucherType: v as SalesGovernanceMeta['subVoucherType'],
                      isIbrOrder: v === 'IBR_ORDER' ? true : prev.isIbrOrder,
                    }))
                  }
                  options={[
                    { value: 'DOMESTIC', label: 'Domestic SO' },
                    { value: 'EXPORT', label: 'Export SO' },
                    { value: 'IBR_ORDER', label: 'IBR Statutory SO' },
                  ]}
                />
                <SelectField
                  label="Incoterms"
                  value={govMeta.incoterms}
                  onChange={(v) => setGovMeta((prev) => ({ ...prev, incoterms: v }))}
                  options={[
                    { value: 'EXW', label: 'EXW' },
                    { value: 'FOR', label: 'FOR Works' },
                    { value: 'FOB', label: 'FOB' },
                    { value: 'CIF', label: 'CIF' },
                    { value: 'DDP', label: 'DDP' },
                  ]}
                />
                <Field
                  label="Payment Terms"
                  value={govMeta.paymentTerms}
                  onChange={(v) => setGovMeta((prev) => ({ ...prev, paymentTerms: v }))}
                  placeholder="30 Days Net"
                />
                <Field
                  label="Ship Via"
                  value={govMeta.shipVia}
                  onChange={(v) => setGovMeta((prev) => ({ ...prev, shipVia: v }))}
                  placeholder="Road / Sea"
                />
                <Field
                  label="CPC / Project Code"
                  value={govMeta.cpcCode}
                  onChange={(v) => setGovMeta((prev) => ({ ...prev, cpcCode: v }))}
                  mono
                  placeholder="e.g. IBR-BLR-06"
                />
              </div>

              <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                    <span className="font-bold text-[var(--gvpl-text-sec)]">SO Governance Actions:</span>
                    {govMeta.firmed && (
                      <span className="px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-bold">
                        FIRMED
                      </span>
                    )}
                    {govMeta.held && (
                      <span className="px-1.5 py-0.5 rounded bg-rose-500/15 text-rose-700 dark:text-rose-300 font-bold">
                        HELD
                      </span>
                    )}
                    {govMeta.deallocatedAt && (
                      <span className="px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-700 dark:text-amber-300 font-bold">
                        DE-ALLOCATED ({govMeta.deallocatedAt})
                      </span>
                    )}
                    {status === 'SHORT_CLOSED' && (
                      <span className="px-1.5 py-0.5 rounded bg-slate-500/15 text-slate-700 dark:text-slate-300 font-bold">
                        SHORT CLOSED
                      </span>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => {
                        const next = !govMeta.firmed;
                        setGovMeta((prev) => ({ ...prev, firmed: next }));
                        setGovNotice(next ? 'Order marked FIRMED for production lock.' : 'Firm lock cleared.');
                      }}
                      className={`px-2 py-1 rounded text-[11px] font-semibold border ${
                        govMeta.firmed
                          ? 'bg-emerald-600 text-white border-emerald-600'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]'
                      }`}
                    >
                      {govMeta.firmed ? 'Firmed' : 'Firm Order'}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const next = !govMeta.held;
                        setGovMeta((prev) => ({ ...prev, held: next }));
                        setGovNotice(next ? 'Order placed ON HOLD. Enter hold reason below.' : 'Order Hold released.');
                      }}
                      className={`px-2 py-1 rounded text-[11px] font-semibold border ${
                        govMeta.held
                          ? 'bg-rose-600 text-white border-rose-600'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]'
                      }`}
                    >
                      {govMeta.held ? 'Release Hold' : 'Set Held'}
                    </button>
                    <button
                      type="button"
                      onClick={() => setShowPayForm((v) => !v)}
                      className="px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      + Progress Payment
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const ordered = lines.reduce((s, l) => s + Number(l.qty || 0), 0);
                        const dispMap = computeAlreadyDispatchedForSo(docNo.trim(), allDispatchRecords);
                        const dispTotal = lines.reduce((s, l) => s + Number(dispMap[normSalesKey(l.itemName)] || 0), 0);
                        const rem = Math.max(0, roundQty(ordered - dispTotal));
                        setStatus('SHORT_CLOSED');
                        setGovMeta((prev) => ({ ...prev, closeShortQty: rem }));
                        setGovNotice(`Remainder (${rem} qty) marked Short-Closed. Save SO to commit.`);
                      }}
                      className="px-2 py-1 rounded text-[11px] font-semibold border border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-300"
                    >
                      Cancel Remainder
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const stamp = todayIsoDate();
                        setGovMeta((prev) => ({ ...prev, deallocatedAt: stamp }));
                        setGovNotice(`Reserved BOM/stock marked de-allocated (${stamp}).`);
                      }}
                      className="px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      De-allocate Stock
                    </button>
                    <button
                      type="button"
                      onClick={() => setShowGovHistory((v) => !v)}
                      className="px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-accent)]"
                    >
                      Revision History
                    </button>
                  </div>
                </div>

                {govMeta.held && (
                  <Field
                    label="Hold Reason *"
                    value={govMeta.heldReason || ''}
                    onChange={(v) => setGovMeta((prev) => ({ ...prev, heldReason: v }))}
                    placeholder="e.g. Awaiting customer GAD drawing / advance LC"
                  />
                )}

                {showPayForm && (
                  <div className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-end p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
                    <div className="sm:col-span-5">
                      <Field label="Payment Milestone" value={payMilestone} onChange={setPayMilestone} placeholder="Advance 30%" />
                    </div>
                    <div className="sm:col-span-4">
                      <Field label={`Amount (${currency})`} value={payAmount} onChange={setPayAmount} type="number" placeholder="50000" />
                    </div>
                    <div className="sm:col-span-3">
                      <button
                        type="button"
                        onClick={() => {
                          const amt = Number(payAmount || 0);
                          if (amt <= 0) return;
                          const entry = `${payMilestone.trim() || 'Payment'}: ${currency} ${amt.toFixed(0)} (${todayIsoDate()})`;
                          const nextSummary = [govMeta.progressPaymentsSummary, entry].filter(Boolean).join(' | ').slice(0, 260);
                          setGovMeta((prev) => ({ ...prev, progressPaymentsSummary: nextSummary }));
                          setPayAmount('');
                          setShowPayForm(false);
                          setGovNotice(`Recorded progress payment: ${entry}`);
                        }}
                        className="w-full px-3 py-2 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                      >
                        Add Entry
                      </button>
                    </div>
                  </div>
                )}

                {govMeta.progressPaymentsSummary && (
                  <div className="text-[11px] text-[var(--gvpl-text-sec)] bg-[var(--gvpl-card)] px-2.5 py-1.5 rounded border border-[var(--gvpl-border)]">
                    <strong>Progress Payments:</strong> {govMeta.progressPaymentsSummary}
                  </div>
                )}

                {showGovHistory && (
                  <div className="text-[11px] p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-1">
                    <div className="font-bold text-[var(--gvpl-text)]">Revision &amp; Approval Audit Trail</div>
                    <div>
                      Rev: <span className="font-mono font-bold">{revisionNo || '00'}</span> | Status:{' '}
                      <span className="font-mono font-bold">{status}</span> | Approval:{' '}
                      <span className="font-mono">{govMeta.approvalState}</span>
                    </div>
                    <div>
                      Approved By: <span className="font-semibold">{govMeta.approvedBy || initial?.approvedBy || 'Pending'}</span>{' '}
                      {govMeta.approvedAt || initial?.approvedDate ? `on ${govMeta.approvedAt || initial?.approvedDate}` : ''}
                    </div>
                    {govMeta.closeShortQty > 0 && (
                      <div>Short-Closed Remainder Qty: <span className="font-mono font-bold">{govMeta.closeShortQty}</span></div>
                    )}
                    {govMeta.heldReason && <div>Last Hold Reason: {govMeta.heldReason}</div>}
                  </div>
                )}

                {govNotice && (
                  <div className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">{govNotice}</div>
                )}
              </div>
            </div>
          )}

          {/* Line Items Table */}
          <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
            <div className="flex items-center justify-between px-3.5 py-2.5 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">
                Finish Goods Line Items ({lines.length})
              </div>
              <button
                type="button"
                onClick={() => {
                  setEditingLineIdx(null);
                  setDrawerOpen(true);
                }}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Add Item
              </button>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-slate-800 text-white">
                  <tr>
                    <th className="px-2.5 py-2 text-left w-8">#</th>
                    <th className="px-2.5 py-2 text-left">Item Description</th>
                    <th className="px-2.5 py-2 text-left">HSN / Drg</th>
                    <th className="px-2.5 py-2 text-right">{mode === 'ENQUIRY' ? 'MOQ' : 'Qty'}</th>
                    {mode === 'ENQUIRY' ? (
                      <>
                        <th className="px-2.5 py-2 text-right">Annual Vol</th>
                        <th className="px-2.5 py-2 text-center">Drg Rcvd</th>
                      </>
                    ) : (
                      <>
                        <th className="px-2.5 py-2 text-right">Price</th>
                        <th className="px-2.5 py-2 text-right">GST %</th>
                        <th className="px-2.5 py-2 text-right">Taxable</th>
                      </>
                    )}
                    <th className="px-2.5 py-2 text-center w-20">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {lines.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="px-4 py-6 text-center text-[var(--gvpl-text-meta)]">
                        Click "+ Add Item" to add Finish Goods valves with searchable picker.
                      </td>
                    </tr>
                  ) : (
                    lines.map((l, idx) => (
                      <tr key={`${l.itemName}-${idx}`} className="bg-[var(--gvpl-card)]">
                        <td className="px-2.5 py-2 font-mono">{idx + 1}</td>
                        <td className="px-2.5 py-2">
                          <div className="font-semibold text-[var(--gvpl-text)]">{l.itemName}</div>
                          {l.materialGrade && <div className="text-[11px] text-[var(--gvpl-text-meta)]">{l.materialGrade}</div>}
                        </td>
                        <td className="px-2.5 py-2 font-mono text-[11px]">
                          {l.hsnCode} {l.partDrgNo ? `/ ${l.partDrgNo}` : ''}
                        </td>
                        <td className="px-2.5 py-2 text-right font-mono">
                          {l.qty} {l.uom}
                        </td>
                        {mode === 'ENQUIRY' ? (
                          <>
                            <td className="px-2.5 py-2 text-right font-mono">{l.annualVol}</td>
                            <td className="px-2.5 py-2 text-center font-semibold">{l.drawingReceipt}</td>
                          </>
                        ) : (
                          <>
                            <td className="px-2.5 py-2 text-right font-mono">{l.price.toFixed(2)}</td>
                            <td className="px-2.5 py-2 text-right font-mono">{l.gstPercent}%</td>
                            <td className="px-2.5 py-2 text-right font-mono font-semibold">
                              {lineTaxableAmount(l).toFixed(2)}
                            </td>
                          </>
                        )}
                        <td className="px-2.5 py-2 text-center">
                          <div className="inline-flex items-center gap-1">
                            <button
                              type="button"
                              onClick={() => {
                                setEditingLineIdx(idx);
                                setDrawerOpen(true);
                              }}
                              className="p-1 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/50"
                              title="Edit item"
                            >
                              <Edit2 className="w-3.5 h-3.5" />
                            </button>
                            <button
                              type="button"
                              onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
                              className="p-1 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/50"
                              title="Remove item"
                            >
                              <Trash2 className="w-3.5 h-3.5" />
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

          {/* Special Order Modes, Special Customer Requirements & Live BOM Store Stock / Lead-Time Feasibility */}
          {(mode === 'SALES_ORDER' || mode === 'QUOTATION') && (
            <div className="space-y-3">
              <div className="rounded-lg border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)]/30 p-3.5 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="text-xs font-bold text-[var(--gvpl-accent)]">
                    Order Execution Mode &amp; Special Customer Requirements
                  </div>
                  <div className="w-72">
                    <SelectField
                      label="Order Supply Mode"
                      value={orderMode}
                      onChange={(v) => setOrderMode(v as SalesOrderMode)}
                      options={SALES_ORDER_MODES}
                    />
                  </div>
                </div>
                {orderMode === 'FORGING_SUPPLY_CLIENT' && (
                  <Field
                    label="Client-Supplied Forgings / Castings (Excluded from GVPL Purchase Shortage)"
                    value={clientSuppliedItems}
                    onChange={setClientSuppliedItems}
                    placeholder="e.g. Forged Body, Forged Bonnet, Castings (tracked on Client-Forging GRN)"
                  />
                )}
                <div className="space-y-1.5">
                  <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
                    Special PO Requirements (automatically carried to Purchase Indents, Production PRCs &amp; QC):
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {SPECIAL_REQUIREMENTS_OPTIONS.map((req) => {
                      const active = specialReqs.includes(req);
                      return (
                        <button
                          key={req}
                          type="button"
                          onClick={() =>
                            setSpecialReqs((prev) =>
                              prev.includes(req) ? prev.filter((x) => x !== req) : [...prev, req]
                            )
                          }
                          className={`px-2.5 py-1 rounded text-[11px] font-semibold border transition ${
                            active
                              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                          }`}
                        >
                          {active ? '[x] ' : '[ ] '}
                          {req}
                        </button>
                      );
                    })}
                  </div>
                </div>
                <Field
                  label="Custom Inspection / Painting / Packing Note"
                  value={customSpecNote}
                  onChange={setCustomSpecNote}
                  placeholder="e.g. RAL 5015 Epoxy 150 microns, BV Third-Party Hydro Witness, Sea-worthy crate"
                />
              </div>

              {lines.length > 0 && (
                <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="flex flex-wrap items-center gap-2 text-xs font-bold text-[var(--gvpl-text)]">
                        <span>Live Multi-Level Store Stock Check &amp; Min/Max Delivery Lead Time</span>
                        <span className="px-2 py-0.5 rounded bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 font-mono text-[11px]">
                          {feasibility.minTotalDays}-{feasibility.maxTotalDays} Days Window
                        </span>
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                        Est. Delivery Window:{' '}
                        <strong className="text-[var(--gvpl-accent)]">
                          {feasibility.minDeliveryDate} ({feasibility.minTotalDays}d Best)
                        </strong>{' '}
                        to{' '}
                        <strong className="text-[var(--gvpl-accent)]">
                          {feasibility.maxDeliveryDate} ({feasibility.maxTotalDays}d Safe)
                        </strong>
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => {
                          setDeliveryDate(feasibility.maxDeliveryDate);
                          setGovNotice(`Suggested target delivery date (${feasibility.maxDeliveryDate}) applied.`);
                        }}
                        className="px-2.5 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)]/50 text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition"
                      >
                        Apply Suggested Date ({feasibility.maxDeliveryDate})
                      </button>
                      {mode === 'SALES_ORDER' && feasibility.shortageRows.length > 0 && salesRbac.canWritePurchase && (
                        <button
                          type="button"
                          disabled={autoDemandBusy || !customerName.trim()}
                          onClick={async () => {
                            if (autoDemandBusy) return;
                            setAutoDemandBusy(true);
                            try {
                              const banner = buildSpecialRequirementsBanner(currentOrderMeta, customerName.trim(), docNo.trim());
                              const existingList = [...allPurchaseDocs];
                              let createdCount = 0;
                              let skippedCount = 0;
                              for (let idx = 0; idx < feasibility.shortageRows.length; idx++) {
                                const row = feasibility.shortageRows[idx];
                                const dupIndent = existingList.some(
                                  (d) =>
                                    d.docType === 'INDENT' &&
                                    d.status === 'PENDING' &&
                                    safeLower(d.refNo) === safeLower(docNo.trim()) &&
                                    safeLower(d.itemName) === safeLower(row.itemName)
                                );
                                if (dupIndent) {
                                  skippedCount += 1;
                                  continue;
                                }
                                const nextNo = nextPurchaseDocNo(existingList, 'INDENT', financialYear);
                                const rate = row.item?.price || 0;
                                const gst = row.item?.gstPercent ?? 18;
                                const sub = row.shortageQty * rate;
                                const rec = {
                                  docType: 'INDENT' as const,
                                  docNo: nextNo,
                                  docDate: todayIsoDate(),
                                  deliveryDate: feasibility.minDeliveryDate || todayIsoDate(),
                                  partyName: customerName.trim(),
                                  itemName: row.itemName,
                                  uom: row.uom,
                                  orderQty: row.shortageQty,
                                  receiveQty: 0,
                                  pendingQty: row.shortageQty,
                                  rate,
                                  discount: 0,
                                  cgstPercent: gst / 2,
                                  sgstPercent: gst / 2,
                                  igstPercent: 0,
                                  subTotal: sub,
                                  netAmount: sub * (1 + gst / 100),
                                  status: 'PENDING' as const,
                                  feasible: 'YES',
                                  refNo: docNo.trim(),
                                  lineItemsText: serializePurchaseLineItems([
                                    {
                                      id: `so_ind_${Date.now()}_${idx}`,
                                      itemCode: row.item?.itemCode || '',
                                      itemName: row.itemName,
                                      itemType: row.sourceType,
                                      materialGrade: row.item?.materialGrade || '',
                                      hsnCode: row.item?.hsnCode || '',
                                      uom: row.uom,
                                      qty: row.shortageQty,
                                      receiveQty: 0,
                                      rate,
                                      discountPercent: 0,
                                      gstPercent: gst,
                                      deliveryDate: feasibility.minDeliveryDate || todayIsoDate(),
                                      shortClosed: false,
                                      remark: banner,
                                    },
                                  ]),
                                  remark: `Auto-Shortage Indent | ${banner}`.slice(0, 390),
                                };
                                existingList.push({
                                  id: `tmp_${idx}`,
                                  memberUids: [],
                                  createdBy: '',
                                  ...rec,
                                } as unknown as PurchaseDocRecord);
                                await saveRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, null, rec, 'Auto-Shortage Purchase Indent', nextNo);
                                createdCount += 1;
                              }
                              notify(
                                skippedCount > 0
                                  ? `Generated ${createdCount} indent(s) for ${docNo} (${skippedCount} duplicate skipped).`
                                  : `Generated ${createdCount} shortage Purchase Indent(s) for ${docNo}`,
                                createdCount > 0 ? 'success' : 'info'
                              );
                            } finally {
                              setAutoDemandBusy(false);
                            }
                          }}
                          className="px-2.5 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white hover:bg-amber-700 disabled:opacity-50"
                        >
                          Generate {feasibility.shortageRows.length} Shortage Indent(s)
                        </button>
                      )}
                      {mode === 'SALES_ORDER' && salesRbac.canWriteProduction && (
                        <button
                          type="button"
                          disabled={autoDemandBusy || !customerName.trim()}
                          onClick={async () => {
                            if (autoDemandBusy) return;
                            const runCreatePrcs = async (overrideReason?: string) => {
                              setAutoDemandBusy(true);
                              try {
                                const bannerBase = buildSpecialRequirementsBanner(currentOrderMeta, customerName.trim(), docNo.trim());
                                const banner = overrideReason
                                  ? `${bannerBase} | QAP OVERRIDE: ${overrideReason}`
                                  : bannerBase;
                              const existingPrcs = [...allPrcOrders];
                              let createdCount = 0;
                              let skippedCount = 0;
                              for (let idx = 0; idx < lines.length; idx++) {
                                const ln = lines[idx];
                                const dupPrc = existingPrcs.some(
                                  (p) =>
                                    safeLower(p.soNo) === safeLower(docNo.trim()) &&
                                    safeLower(p.productName) === safeLower(ln.itemName) &&
                                    (p.status === 'PLANNING' || p.status === 'IN_PROGRESS' || p.status === 'ON_HOLD')
                                );
                                if (dupPrc) {
                                  skippedCount += 1;
                                  continue;
                                }
                                const prcNo = nextPrcNumber(existingPrcs, financialYear);
                                const matched = items.find((i) => i.itemName.toLowerCase() === ln.itemName.toLowerCase());
                                const basePrc = {
                                  prcNo,
                                  prcDate: todayIsoDate(),
                                  targetDate: deliveryDate || feasibility.maxDeliveryDate || todayIsoDate(),
                                  customerName: customerName.trim(),
                                  soNo: docNo.trim(),
                                  soDate: docDate || todayIsoDate(),
                                  custPoNo: customerPoNo.trim(),
                                  productName: ln.itemName,
                                  valveCategory: matched?.category?.toLowerCase().includes('cast') ? ('CAST' as const) : ('FORGED' as const),
                                  prcType: orderMode === 'FORGING_SUPPLY_CLIENT' ? ('JOBWORK' as const) : ('REGULAR' as const),
                                  mfgRoute: 'REGULAR' as const,
                                  revisionNo: 'R0',
                                  qty: ln.qty,
                                  completedQty: 0,
                                  rejectedQty: 0,
                                  pendingQcQty: 0,
                                  stageStockQty: ln.qty,
                                  currentStage: 'Cutting',
                                  batchNo: `B-${prcNo.split('/').pop()}`,
                                  heatNo: '',
                                  orderValue: ln.qty * (ln.price || matched?.price || 0),
                                  status: 'PLANNING' as const,
                                  instruction: banner.slice(0, 390),
                                  remark: orderMode === 'CUSTOMER_RESERVED' ? 'CUSTOMER-RESERVED MATERIAL' : '',
                                };
                                const reqMats = buildDefaultPrcMaterials(basePrc as PrcRecord, items, bomDefinitions);
                                const routeSteps = buildDefaultPrcRoute(basePrc as PrcRecord, items, bomDefinitions, configMasters);
                                const prcPayload = {
                                  ...basePrc,
                                  requiredMaterialsJson: serializePrcRequiredMaterials(reqMats),
                                  processRouteJson: serializePrcProcessRoute(routeSteps),
                                  issuedQty: 0,
                                };
                                existingPrcs.push({ id: `tmp_prc_${idx}`, memberUids: [], createdBy: '', ...prcPayload });
                                await saveRecord(FIRESTORE_COLLECTIONS.PRCS, null, prcPayload, 'Auto-Create PRC from Sales Order', prcNo);
                                createdCount += 1;
                              }
                              notify(
                                skippedCount > 0
                                  ? `Created ${createdCount} PRC(s) (${skippedCount} existing open PRC skipped).`
                                  : `Created ${createdCount} Production PRC(s) carrying Special PO Requirements`,
                                createdCount > 0 ? 'success' : 'info'
                              );
                              } finally {
                                setAutoDemandBusy(false);
                              }
                            };
                            const previewDoc = {
                              ...(initial || {}),
                              docType: mode,
                              docNo: docNo.trim(),
                              remark: mergeSalesQapMeta(remark, qapMeta),
                            } as SalesDocRecord;
                            const gate = evaluateQapGadGate(previewDoc);
                            if (!gate.allowed) {
                              setQapGateModal({
                                gate,
                                pendingAction: (overrideReason) => runCreatePrcs(overrideReason),
                              });
                              return;
                            }
                            await runCreatePrcs();
                          }}
                          className="px-2.5 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50"
                        >
                          Create {lines.length} PRC(s)
                        </button>
                      )}
                    </div>
                  </div>

                  {feasibility.activeBreakdowns.length > 0 && (
                    <div className="px-2.5 py-1.5 rounded bg-rose-500/10 border border-rose-500/30 text-[11px] text-rose-700 dark:text-rose-300 font-semibold">
                      Live Maintenance Breakdown Buffer Active: {feasibility.activeBreakdowns.join(', ')}
                    </div>
                  )}

                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                    {feasibility.stages.map((st) => (
                      <div key={st.stageName} className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
                        <div className="text-[11px] font-bold text-[var(--gvpl-text)]">{st.stageName}</div>
                        <div className="text-xs font-mono font-bold text-[var(--gvpl-accent)]">
                          {st.minDays}-{st.maxDays} days
                        </div>
                        <div className="text-[10px] text-[var(--gvpl-text-meta)]">{st.note}</div>
                      </div>
                    ))}
                  </div>

                  <div className="overflow-x-auto rounded border border-[var(--gvpl-border)]">
                    <table className="w-full text-[11px]">
                      <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]">
                        <tr>
                          <th className="px-2 py-1.5 text-left">Component / Material</th>
                          <th className="px-2 py-1.5 text-right">Req.</th>
                          <th className="px-2 py-1.5 text-right">Free Store</th>
                          <th className="px-2 py-1.5 text-right">In QC</th>
                          <th className="px-2 py-1.5 text-right">Client Sup.</th>
                          <th className="px-2 py-1.5 text-right">Shortage</th>
                          <th className="px-2 py-1.5 text-center">Status</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--gvpl-border)]">
                        {feasibility.components.map((c) => (
                          <tr key={c.itemName}>
                            <td className="px-2 py-1.5 font-medium text-[var(--gvpl-text)]">{c.itemName}</td>
                            <td className="px-2 py-1.5 text-right font-mono">{c.requiredQty} {c.uom}</td>
                            <td className="px-2 py-1.5 text-right font-mono text-emerald-700 dark:text-emerald-400">{c.freeStockQty}</td>
                            <td className="px-2 py-1.5 text-right font-mono text-blue-600 dark:text-blue-400">{c.pendingQcQty}</td>
                            <td className="px-2 py-1.5 text-right font-mono text-indigo-600 dark:text-indigo-400">{c.clientSuppliedQty}</td>
                            <td className="px-2 py-1.5 text-right font-mono font-bold text-rose-600 dark:text-rose-400">{c.shortageQty}</td>
                            <td className="px-2 py-1.5 text-center font-semibold">
                              <span
                                className={`px-1.5 py-0.5 rounded text-[10px] ${
                                  c.status === 'AVAILABLE' || c.status === 'CLIENT_SUPPLIED'
                                    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                                    : c.status === 'IN_QC'
                                      ? 'bg-blue-500/15 text-blue-700 dark:text-blue-300'
                                      : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                                }`}
                              >
                                {c.status.replace(/_/g, ' ')}
                              </span>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          )}

          {/* Commercial Totals & Terms */}
          {mode !== 'ENQUIRY' && (
            <div className="grid grid-cols-1 md:grid-cols-12 gap-4">
              <div className="md:col-span-7 space-y-3">
                <div className="grid grid-cols-2 gap-3">
                  <Field label="Freight Charges" value={freightAmount} onChange={setFreightAmount} type="number" />
                  <Field label="Packing & Forwarding" value={packingAmount} onChange={setPackingAmount} type="number" />
                </div>
                <TextAreaField label="Notes / Commercial Remark" value={remark} onChange={setRemark} rows={2} />
                {(mode === 'SALES_ORDER' || mode === 'QUOTATION') && (
                  <SalesQapPanel
                    meta={qapMeta}
                    onChange={setQapMeta}
                    configMasters={configMasters}
                    selectedValveName={lines[0]?.itemName || ''}
                  />
                )}
                <AdminOverrideModal
                  open={Boolean(qapGateModal)}
                  title="QAP / GAD Approval Gate"
                  gate={qapGateModal?.gate || null}
                  isAdmin={isAdmin}
                  onClose={() => setQapGateModal(null)}
                  onConfirmOverride={(reason) => {
                    const nextRemark = [stripSalesQapMeta(remark), `QAP ADMIN OVERRIDE: ${reason}`]
                      .filter(Boolean)
                      .join(' | ');
                    setRemark(nextRemark);
                    const act = qapGateModal?.pendingAction;
                    setQapGateModal(null);
                    if (act) void act(reason);
                  }}
                />
                {mode === 'QUOTATION' && (
                  <div>
                    <button
                      type="button"
                      onClick={() => setShowTerms((v) => !v)}
                      className="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--gvpl-accent)] hover:underline"
                    >
                      <FileText className="w-3.5 h-3.5" />
                      {showTerms ? 'Hide GVPL 14-Clause Terms & Conditions' : 'Edit GVPL 14-Clause Terms & Conditions'}
                    </button>
                    {showTerms && (
                      <div className="mt-2">
                        <TextAreaField label="Terms & Conditions (Printed on Official Quotation PDF)" value={termsText} onChange={setTermsText} rows={7} />
                      </div>
                    )}
                  </div>
                )}
              </div>

              <div className="md:col-span-5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3.5 space-y-1.5 text-xs">
                <div className="font-bold text-[var(--gvpl-text)] pb-1 border-b border-[var(--gvpl-border)]">
                  Tax &amp; Net Value Summary ({currency})
                </div>
                <div className="flex justify-between">
                  <span className="text-[var(--gvpl-text-sec)]">Sub Total</span>
                  <span className="font-mono font-medium">{taxSummary.subTotal.toFixed(2)}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[var(--gvpl-text-sec)]">Freight + Packing</span>
                  <span className="font-mono">{(taxSummary.freightAmount + taxSummary.packingAmount).toFixed(2)}</span>
                </div>
                {gstType === 'LOCAL' && (
                  <>
                    <div className="flex justify-between">
                      <span className="text-[var(--gvpl-text-sec)]">CGST</span>
                      <span className="font-mono">{taxSummary.cgstAmount.toFixed(2)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-[var(--gvpl-text-sec)]">SGST</span>
                      <span className="font-mono">{taxSummary.sgstAmount.toFixed(2)}</span>
                    </div>
                  </>
                )}
                {gstType === 'INTERSTATE' && (
                  <div className="flex justify-between">
                    <span className="text-[var(--gvpl-text-sec)]">IGST</span>
                    <span className="font-mono">{taxSummary.igstAmount.toFixed(2)}</span>
                  </div>
                )}
                <div className="flex justify-between">
                  <span className="text-[var(--gvpl-text-sec)]">Round Off</span>
                  <span className="font-mono">{taxSummary.roundOffAmount.toFixed(2)}</span>
                </div>
                <div className="flex justify-between pt-2 border-t border-[var(--gvpl-border)] text-sm font-bold text-[var(--gvpl-accent)]">
                  <span>Net Payable</span>
                  <span className="font-mono">{currency} {taxSummary.netAmount.toFixed(2)}</span>
                </div>
              </div>
            </div>
          )}

          {mode === 'ENQUIRY' && (
            <TextAreaField label="Enquiry Notes / Feasibility Remark" value={remark} onChange={setRemark} rows={2} />
          )}
        </div>
      </Modal>

      <SalesLineItemDrawer
        open={drawerOpen}
        mode={mode}
        initial={editingLineIdx !== null ? lines[editingLineIdx] || null : null}
        onClose={() => setDrawerOpen(false)}
        onSave={(savedLine) => {
          setLines((prev) =>
            editingLineIdx !== null ? prev.map((l, i) => (i === editingLineIdx ? savedLine : l)) : [...prev, savedLine]
          );
          setDrawerOpen(false);
        }}
      />

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created) => applyCustomer(created)}
      />
    </>
  );
};

// ---------------------------------------------------------------------------
// 3. PACKING MODAL (PP/FY/N + Load Batch Stock + Auto Qty/Box × Total Box)
// ---------------------------------------------------------------------------
export const SalesPackingModal: React.FC<{
  open: boolean;
  initial: DispatchRecord | null;
  defaultNo: string;
  salesOrders: SalesDocRecord[];
  onClose: () => void;
  onSave: (payload: DispatchPayload, existingId: string | null) => Promise<void>;
}> = ({ open, initial, defaultNo, salesOrders, onClose, onSave }) => {
  const {
    items,
    prcOrders: prcs,
    allPrcOrders,
    qcRecords,
    allQcRecords,
    dispatchRecords,
    allDispatchRecords,
    allSalesDocs,
    allFinanceVouchers,
    bomDefinitions,
    configMasters,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    setDestination,
    setQualitySubSection,
  } = useErp();
  const qcPool = useMemo(() => (allQcRecords.length > 0 ? allQcRecords : qcRecords), [allQcRecords, qcRecords]);
  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWriteModule('Packing & Dispatch'),
        canModifySales: canModifyModule('Packing & Dispatch'),
        canDeleteSales: canDeleteModule('Packing & Dispatch'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );
  const unitNetWeightRef = useRef<number>(0);
  const tarePerBoxRef = useRef<number>(1.2);

  const [dispatchNo, setDispatchNo] = useState(defaultNo);
  const [dispatchDate, setDispatchDate] = useState(todayIsoDate());
  const [soNo, setSoNo] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [productName, setProductName] = useState('');
  const [packingStandard, setPackingStandard] = useState('Export Wooden Box');
  const [packingMaterial, setPackingMaterial] = useState('');
  const [qtyPerBox, setQtyPerBox] = useState('10');
  const [boxCount, setBoxCount] = useState('1');
  const [netWeightKg, setNetWeightKg] = useState('0');
  const [grossWeightKg, setGrossWeightKg] = useState('0');
  const [status, setStatus] = useState<DispatchRecord['status']>('PACKED');
  const [batches, setBatches] = useState<PackingBatchRow[]>([]);
  const [exportCrating, setExportCrating] = useState<ExportCratingMeta>(DEFAULT_EXPORT_CRATING_META);
  const [cratingExpanded, setCratingExpanded] = useState(false);
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const packingSessionKey = `sales_packing:${initial?.id || 'new'}`;

  const fgItems = useMemo(
    () => items.filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH'),
    [items]
  );
  const packingMaterials = useMemo(() => items.filter((i) => i.itemType === 'PACKING_MATERIAL'), [items]);

  const buildCleanPackingValues = useCallback(() => {
    if (initial) {
      return {
        dispatchNo: initial.dispatchNo || defaultNo,
        dispatchDate: initial.dispatchDate || todayIsoDate(),
        soNo: initial.soNo || '',
        customerName: initial.customerName || '',
        productName: initial.productName || '',
        packingStandard: initial.packingStandard || 'Export Wooden Box',
        packingMaterial: initial.packingMaterial || '',
        qtyPerBox: String(initial.qtyPerBox || 10),
        boxCount: String(initial.boxCount || 1),
        netWeightKg: String(initial.netWeightKg || 0),
        grossWeightKg: String(initial.grossWeightKg || 0),
        status: (initial.status || 'PACKED') as DispatchRecord['status'],
        batches: parsePackingBatches(initial.batchDetailsJson),
        exportCrating: parseExportCratingMeta(initial.boxDetailsText),
        remark: initial.remark || '',
      };
    }
    return {
      dispatchNo: defaultNo,
      dispatchDate: todayIsoDate(),
      soNo: '',
      customerName: '',
      productName: '',
      packingStandard: 'Export Wooden Box',
      packingMaterial: '',
      qtyPerBox: '10',
      boxCount: '1',
      netWeightKg: '0',
      grossWeightKg: '0',
      status: 'PACKED' as DispatchRecord['status'],
      batches: [] as PackingBatchRow[],
      exportCrating: { ...DEFAULT_EXPORT_CRATING_META },
      remark: '',
    };
  }, [initial, defaultNo]);

  const applyPackingValues = useCallback((v: ReturnType<typeof buildCleanPackingValues>) => {
    setDispatchNo(v.dispatchNo);
    setDispatchDate(v.dispatchDate);
    setSoNo(v.soNo);
    setCustomerName(v.customerName);
    setProductName(v.productName);
    setPackingStandard(v.packingStandard);
    setPackingMaterial(v.packingMaterial);
    setQtyPerBox(v.qtyPerBox);
    setBoxCount(v.boxCount);
    setNetWeightKg(v.netWeightKg);
    setGrossWeightKg(v.grossWeightKg);
    setStatus(v.status);
    setBatches(v.batches);
    setExportCrating(v.exportCrating || { ...DEFAULT_EXPORT_CRATING_META });
    setRemark(v.remark);
  }, []);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === packingSessionKey) return;
    initSessionRef.current = packingSessionKey;
    setError(null);
    setSaving(false);
    const clean = buildCleanPackingValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(packingSessionKey);
    if (saved && saved.data && typeof saved.data === 'object') {
      const sd = saved.data;
      applyPackingValues({
        ...clean,
        ...sd,
        dispatchNo: safeStr(sd.dispatchNo, clean.dispatchNo),
        customerName: safeStr(sd.customerName, clean.customerName),
        productName: safeStr(sd.productName, clean.productName),
        batches: Array.isArray(sd.batches) ? sd.batches : clean.batches,
        exportCrating: sd.exportCrating && typeof sd.exportCrating === 'object' ? sd.exportCrating : clean.exportCrating,
      });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyPackingValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, packingSessionKey, buildCleanPackingValues, applyPackingValues]);

  const packingDraftSnapshot = useMemo(
    () => ({
      dispatchNo,
      dispatchDate,
      soNo,
      customerName,
      productName,
      packingStandard,
      packingMaterial,
      qtyPerBox,
      boxCount,
      netWeightKg,
      grossWeightKg,
      status,
      batches,
      exportCrating,
      remark,
    }),
    [
      dispatchNo,
      dispatchDate,
      soNo,
      customerName,
      productName,
      packingStandard,
      packingMaterial,
      qtyPerBox,
      boxCount,
      netWeightKg,
      grossWeightKg,
      status,
      batches,
      exportCrating,
      remark,
    ]
  );

  useDraftAutoSave({
    open,
    draftKey: packingSessionKey,
    sessionKey: packingSessionKey,
    snapshot: packingDraftSnapshot,
    baselineRef,
  });

  const resolvedWorkbench = useMemo(
    () => resolveWorkbenchForProduct(productName, items, bomDefinitions, configMasters),
    [productName, items, bomDefinitions, configMasters]
  );

  const batchPackTotal = batches.reduce((s, b) => s + (Number(b.packingQty) || 0), 0);
  const totalQty = batchPackTotal > 0 ? batchPackTotal : (Number(qtyPerBox) || 0) * (Number(boxCount) || 0);

  const packingGateError = useMemo(() => {
    if (!open || !productName.trim()) return null;
    return evaluatePackingGate({
      productName,
      packingQty: totalQty,
      batches,
      items,
      prcs,
      qcRecords: qcPool,
      dispatches: dispatchRecords,
      excludeDispatchId: initial?.id || '',
    });
  }, [open, productName, totalQty, batches, items, prcs, qcPool, dispatchRecords, initial?.id]);

  const packingQcSummary = useMemo(
    () => computeFinalQcPassSummary(productName, qcPool, items),
    [productName, qcPool, items]
  );

  const soLineRemToPack = useMemo(() => {
    if (!open || !soNo.trim() || !productName.trim()) return null;
    const so = salesOrders.find((o) => safeLower(o.docNo) === safeLower(soNo));
    if (!so) return null;
    const line = parseSalesLines(so.itemsJson).find((l) => safeLower(l.itemName) === safeLower(productName));
    if (!line) return null;
    const packed = computeAlreadyPackedForSo(so.docNo, allDispatchRecords, initial?.id || '')[normSalesKey(productName)] || 0;
    const disp = computeAlreadyDispatchedForSo(so.docNo, allDispatchRecords)[normSalesKey(productName)] || 0;
    return Math.max(0, roundQty((Number(line.qty) || 0) - Math.max(packed, disp)));
  }, [open, soNo, productName, salesOrders, allDispatchRecords, initial?.id]);

  const isSelectedBoughtOut = useMemo(() => {
    const matched = items.find((i) => safeLower(i.itemName) === safeLower(productName));
    return isBoughtOutItemType(matched?.itemType);
  }, [items, productName]);

  if (!open) return null;

  const recalcPackingWeights = (totalQ: number, boxes: number, uNet: number, tare: number) => {
    if (uNet > 0 && totalQ > 0) {
      const net = uNet * totalQ;
      const gross = net + Math.max(0, tare) * Math.max(1, boxes);
      setNetWeightKg(net.toFixed(2));
      setGrossWeightKg(gross.toFixed(2));
    }
  };

  const applyProductWorkbench = (chosenName: string) => {
    setProductName(chosenName);
    const wb = resolveWorkbenchForProduct(chosenName, items, bomDefinitions, configMasters);
    const item = items.find((i) => safeLower(i.itemName) === safeLower(chosenName));
    const soDoc = soNo.trim() ? salesOrders.find((o) => safeLower(o.docNo) === safeLower(soNo)) : undefined;
    const soLine = soDoc
      ? parseSalesLines(soDoc.itemsJson).find((ln) => safeLower(ln.itemName) === safeLower(chosenName))
      : undefined;
    const uNet = Number(item?.weightKg || 0) > 0 ? Number(item!.weightKg) : Number(soLine?.fgWeightKg || 0) > 0 ? Number(soLine!.fgWeightKg) : 0;
    const std = wb?.packingStandards?.[0];
    if (std) {
      if (std.packingType) setPackingStandard(std.packingType);
      if (std.boxDimensions && !packingMaterial) {
        setPackingMaterial(`${std.packingType || 'Box'} (${std.boxDimensions})`);
      }
      const nextQpb = Number(std.qtyPerBox) > 0 ? Number(std.qtyPerBox) : Number(qtyPerBox) || 0;
      if (Number(std.qtyPerBox) > 0) setQtyPerBox(String(std.qtyPerBox));
      const tare =
        Number(std.grossWeightKg) > Number(std.netWeightKg) && Number(std.netWeightKg) > 0
          ? Number(std.grossWeightKg) - Number(std.netWeightKg)
          : 1.2;
      unitNetWeightRef.current = uNet;
      tarePerBoxRef.current = tare;
      const curBoxes = Math.max(1, Number(boxCount) || 1);
      const nextBoxes = batchPackTotal > 0 && nextQpb > 0 ? Math.ceil(batchPackTotal / nextQpb) : curBoxes;
      if (batchPackTotal > 0 && nextQpb > 0) setBoxCount(String(nextBoxes));
      const tQty = batchPackTotal > 0 ? batchPackTotal : nextQpb * nextBoxes;
      if (uNet > 0 && tQty > 0) {
        recalcPackingWeights(tQty, nextBoxes, uNet, tare);
      } else if (uNet <= 0) {
        setNetWeightKg('0');
        setGrossWeightKg('0');
      }
    } else {
      if (item?.packingType && item.packingType !== 'No') setPackingStandard(item.packingType);
      unitNetWeightRef.current = uNet;
      tarePerBoxRef.current = 1.2;
      const tQty = batchPackTotal > 0 ? batchPackTotal : (Number(qtyPerBox) || 0) * Math.max(1, Number(boxCount) || 1);
      if (uNet > 0 && tQty > 0) {
        recalcPackingWeights(tQty, Math.max(1, Number(boxCount) || 1), uNet, 1.2);
      } else {
        setNetWeightKg('0');
        setGrossWeightKg('0');
      }
    }
  };

  const handleLoadBatchStock = () => {
    const prod = productName.trim();
    if (!prod) {
      setError('Select a Finish Goods product first.');
      return;
    }
    const loaded = computeUnpackedPrcBatches(prod, items, prcs, dispatchRecords, initial?.id || '');
    if (loaded.length === 0) {
      setBatches([]);
      setError(`0 unpacked Finish Goods / completed PRC stock available for ${prod}. Complete production & Final QC first.`);
      return;
    }
    let remainingToAssign = totalQty > 0 ? totalQty : 0;
    const assigned = loaded.map((row) => {
      if (remainingToAssign <= 0) return row;
      const take = Math.min(row.currentStock, remainingToAssign);
      remainingToAssign = roundQty(remainingToAssign - take);
      return { ...row, packingQty: take };
    });
    setError(null);
    setBatches(assigned);
  };

  const handleSubmit = async () => {
    if (saving) return;
    if (!dispatchNo.trim() || !productName.trim()) {
      setError('Packing No. and Finish Goods Product are required.');
      return;
    }
    if (totalQty <= 0) {
      setError('Qty Per Box and Total Boxes must produce a positive Total Qty.');
      return;
    }
    const payload = {
      recordType: 'PACKING' as const,
      dispatchNo: dispatchNo.trim(),
      dispatchDate: dispatchDate.trim() || todayIsoDate(),
      targetDate: dispatchDate.trim() || todayIsoDate(),
      soNo: soNo.trim(),
      prcNo: batches[0]?.batchNo || '',
      customerName: customerName.trim() || 'FG Store Stock',
      invoiceNo: '',
      productName: productName.trim(),
      packingStandard: packingStandard.trim(),
      packingMaterial: packingMaterial.trim(),
      qtyPerBox: Number(qtyPerBox) || 0,
      boxCount: Math.max(1, Math.round(Number(boxCount) || 1)),
      totalQty,
      netWeightKg: Number(netWeightKg) || 0,
      grossWeightKg: Number(grossWeightKg) || 0,
      transportName: '',
      vehicleNo: '',
      lrNo: '',
      boxDetailsText: mergeExportCratingMeta(
        `${boxCount} Box x ${qtyPerBox} = ${totalQty} (${packingStandard})`,
        exportCrating
      ),
      batchDetailsJson: serializePackingBatches(batches),
      status,
      remark: remark.trim(),
    };
    const validation = validateDispatchSave({
      dsp: { id: initial?.id || '', ...payload },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords: qcPool,
      financeVouchers: allFinanceVouchers,
      previousDispatch: initial,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      setError(validation.errors.join(' '));
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await onSave(payload, initial?.id || null);
      clearLocalDraft(packingSessionKey);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save packing entry.');
    } finally {
      setSaving(false);
    }
  };

  const pkClosedLock = Boolean(initial?.id && isClosedDispatchStatus('PACKING', initial.status));

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={initial?.id ? `Edit Packing — ${initial.dispatchNo}` : 'Create Packing Entry'}
        subtitle="Load live batch stock from PRCs/FG Store and calculate box totals automatically"
        maxWidthClass="max-w-3xl"
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton
              saving={saving}
              disabled={Boolean(packingGateError) || totalQty <= 0 || !productName.trim()}
              label="Save Packing"
              onClick={handleSubmit}
            />
          </>
        }
      >
        <div className="space-y-4">
          <DraftRestoredBanner
            restoredAt={draftRestoredAt}
            onDiscard={() => {
              clearLocalDraft(packingSessionKey);
              const clean = buildCleanPackingValues();
              baselineRef.current = JSON.stringify(clean);
              applyPackingValues(clean);
              setDraftRestoredAt(null);
            }}
          />
          {pkClosedLock && (
            <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs font-semibold text-amber-800 dark:text-amber-200">
              {isAdmin
                ? `Admin Lock Override active on closed Packing entry (${initial?.status}).`
                : `Packing entry is ${initial?.status} and locked. Only Admin can modify closed records.`}
            </div>
          )}
          <InlineFormError message={error} />

          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            <Field label="Packing No. *" value={dispatchNo} onChange={setDispatchNo} mono />
            <Field label="Packing Date *" value={dispatchDate} onChange={setDispatchDate} type="date" />
            <SelectField
              label="Status"
              value={status}
              onChange={(v) => setStatus(v as DispatchRecord['status'])}
              options={[
                { value: 'PACKING', label: 'Packing' },
                { value: 'PACKED', label: 'Packed' },
                { value: 'COMPLETED', label: 'Completed' },
                { value: 'CANCELLED', label: 'Cancelled' },
              ]}
            />
          </div>
          {soLineRemToPack !== null && (
            <div className="rounded-md border border-sky-500/35 bg-sky-500/10 px-3 py-1.5 text-[11px] font-semibold text-sky-800 dark:text-sky-200">
              Sales Order {soNo} remaining balance to pack for {productName}: {soLineRemToPack.toFixed(2)} NOS
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SearchableSelect
              label="Sales Order Ref. (Optional)"
              value={soNo}
              options={salesOrders.map((o) => ({
                value: o.docNo,
                label: `${o.docNo} — ${o.customerName}`,
                sublabel: `Status: ${o.status} • Net ${o.netAmount}`,
              }))}
              onChange={(val) => {
                setSoNo(val);
                const so = salesOrders.find((o) => o.docNo === val);
                if (so) {
                  setCustomerName(so.customerName);
                  const first = parseSalesLines(so.itemsJson)[0];
                  if (first && !productName) applyProductWorkbench(first.itemName);
                }
              }}
              placeholder="Link Sales Order..."
              allowCustom
            />
            <Field label="Customer Name" value={customerName} onChange={setCustomerName} placeholder="Auto-filled from SO or enter" />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3 items-end">
            <div className="sm:col-span-9">
              <SearchableSelect
                label="Finish Goods Product *"
                value={productName}
                options={fgItems.map((i) => ({
                  value: i.itemName,
                  label: i.itemName,
                  sublabel: `Stock: ${i.stockQty} ${i.uom} • ${i.materialGrade || '-'}`,
                  badge: i.itemCode || 'FG',
                }))}
                onChange={applyProductWorkbench}
                placeholder="Search Finish Goods..."
                allowCustom
                addNewLabel="+ Add Finish Goods"
                onAddNew={(q) => setQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'FINISH_GOODS' })}
              />
            </div>
            <div className="sm:col-span-3">
              <button
                type="button"
                onClick={handleLoadBatchStock}
                className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
              >
                <Layers className="w-3.5 h-3.5" /> Load Stock
              </button>
            </div>
          </div>

          {productName.trim() && (
            <div
              className={`rounded-lg border px-3 py-2 text-xs space-y-1.5 ${
                packingGateError
                  ? 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
                  : 'border-emerald-500/40 bg-emerald-500/10 text-emerald-800 dark:text-emerald-300'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="font-bold">
                  {packingGateError
                    ? 'Packing Gate Blocked'
                    : `Packing Gate Verified — ${packingQcSummary.allowInwardPass ? 'Inward / Final QC' : 'Final QC'} PASS Qty: ${packingQcSummary.totalPassedQty} (${packingQcSummary.passedReports.length} report(s))`}
                </div>
                {packingGateError && /QC Gate/i.test(packingGateError) && (
                  <button
                    type="button"
                    onClick={() => {
                      onClose();
                      setDestination('QUALITY_NDT');
                      setQualitySubSection(isSelectedBoughtOut ? 'INWARD_QC' : 'FINAL_INSPECTION');
                    }}
                    className="px-2.5 py-1 rounded text-[11px] font-semibold bg-rose-600 text-white hover:bg-rose-700"
                  >
                    {isSelectedBoughtOut ? 'Open Inward QC' : 'Open Final Inspection'}
                  </button>
                )}
              </div>
              {packingGateError && <div className="text-[11px]">{packingGateError}</div>}
            </div>
          )}

          {resolvedWorkbench && resolvedWorkbench.packingStandards.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-blue-300/60 bg-blue-50/70 dark:border-blue-800 dark:bg-blue-950/30 px-3 py-2 text-xs">
              <div>
                <span className="font-bold text-blue-800 dark:text-blue-200">
                  Workbench Standard: {resolvedWorkbench.packingStandards[0].packingType}
                </span>
                <span className="mx-2 text-[var(--gvpl-text-sec)]">
                  {resolvedWorkbench.packingStandards[0].boxDimensions || 'Std'} • Qty/Box:{' '}
                  {resolvedWorkbench.packingStandards[0].qtyPerBox} • Net:{' '}
                  {resolvedWorkbench.packingStandards[0].netWeightKg} kg
                </span>
              </div>
              <button
                type="button"
                onClick={() => applyProductWorkbench(productName)}
                className="px-2.5 py-1 rounded text-[11px] font-semibold bg-blue-600 text-white hover:bg-blue-700"
              >
                Apply Standard
              </button>
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Packing Standard" value={packingStandard} onChange={setPackingStandard} placeholder="Export Wooden Box / Carton" />
            <SearchableSelect
              label="Packing Material"
              value={packingMaterial}
              options={packingMaterials.map((m) => ({
                value: m.itemName,
                label: m.itemName,
                sublabel: `Stock: ${m.stockQty} ${m.uom}`,
              }))}
              onChange={setPackingMaterial}
              placeholder="Select box / crate..."
              allowCustom
              addNewLabel="+ Add Packing Material"
              onAddNew={(q) => setQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'PACKING_MATERIAL' })}
            />
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
            <Field
              label="Qty Per Box *"
              value={qtyPerBox}
              onChange={(val) => {
                setQtyPerBox(val);
                const qpb = Number(val) || 0;
                const boxes = Math.max(1, Number(boxCount) || 1);
                const tQty = batchPackTotal > 0 ? batchPackTotal : qpb * boxes;
                recalcPackingWeights(tQty, boxes, unitNetWeightRef.current, tarePerBoxRef.current);
              }}
              type="number"
            />
            <Field
              label="Total Boxes *"
              value={boxCount}
              onChange={(val) => {
                setBoxCount(val);
                const boxes = Math.max(1, Number(val) || 1);
                const tQty = batchPackTotal > 0 ? batchPackTotal : (Number(qtyPerBox) || 0) * boxes;
                recalcPackingWeights(tQty, boxes, unitNetWeightRef.current, tarePerBoxRef.current);
              }}
              type="number"
            />
            <div>
              <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">Total Qty</label>
              <div className="h-[34px] px-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex items-center font-mono text-xs font-bold text-[var(--gvpl-accent)]">
                {totalQty.toFixed(2)}
              </div>
            </div>
            <Field label="Net Wt (kg)" value={netWeightKg} onChange={setNetWeightKg} type="number" />
            <Field label="Gross Wt (kg)" value={grossWeightKg} onChange={setGrossWeightKg} type="number" />
          </div>

          {batches.length > 0 && (
            <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
              <table className="w-full text-xs">
                <thead className="bg-slate-800 text-white">
                  <tr>
                    <th className="px-3 py-2 text-left">Batch / PRC No.</th>
                    <th className="px-3 py-2 text-right">Available Stock</th>
                    <th className="px-3 py-2 text-right w-32">Packing Qty</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {batches.map((b, idx) => (
                    <tr key={`${b.batchNo}-${idx}`} className="bg-[var(--gvpl-card)]">
                      <td className="px-3 py-2 font-mono font-semibold">{b.batchNo}</td>
                      <td className="px-3 py-2 text-right font-mono">{b.currentStock.toFixed(2)}</td>
                      <td className="px-3 py-1.5 text-right">
                        <input
                          type="number"
                          value={b.packingQty}
                          onChange={(e) => {
                            const val = Number(e.target.value) || 0;
                            setBatches((prev) => prev.map((row, i) => (i === idx ? { ...row, packingQty: val } : row)));
                          }}
                          className="w-24 px-2 py-1 text-right font-mono text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
            <button
              type="button"
              onClick={() => setCratingExpanded((v) => !v)}
              className="w-full px-3 py-2 bg-[var(--gvpl-header)] flex items-center justify-between text-left text-xs"
            >
              <div>
                <span className="font-bold text-[var(--gvpl-text)]">Export Crating &amp; Moisture-Barrier Checklist</span>
                <span className="ml-2 font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                  {[
                    exportCrating.ispm15Certified,
                    exportCrating.moistureBarrierPoly,
                    exportCrating.silicaGelPacked,
                    exportCrating.exportBundleReady,
                  ].filter(Boolean).length}
                  /4 checks • Dim: {exportCrating.dimensionsLwh || '-'}
                </span>
              </div>
              <span className="text-[11px] font-bold text-[var(--gvpl-accent)]">
                {cratingExpanded ? 'HIDE' : 'OPEN'}
              </span>
            </button>
            {cratingExpanded && (
              <div className="p-3 bg-[var(--gvpl-card)] border-t border-[var(--gvpl-border)] space-y-2.5 text-xs">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <label className="inline-flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={exportCrating.ispm15Certified}
                      onChange={(e) => setExportCrating((prev) => ({ ...prev, ispm15Certified: e.target.checked }))}
                      className="w-4 h-4 accent-[var(--gvpl-accent)]"
                    />
                    ISPM-15 Fumigated Crate Certified
                  </label>
                  <label className="inline-flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={exportCrating.moistureBarrierPoly}
                      onChange={(e) => setExportCrating((prev) => ({ ...prev, moistureBarrierPoly: e.target.checked }))}
                      className="w-4 h-4 accent-[var(--gvpl-accent)]"
                    />
                    VCI / Moisture-Barrier Poly Liner Sealed
                  </label>
                  <label className="inline-flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={exportCrating.silicaGelPacked}
                      onChange={(e) => setExportCrating((prev) => ({ ...prev, silicaGelPacked: e.target.checked }))}
                      className="w-4 h-4 accent-[var(--gvpl-accent)]"
                    />
                    Silica Gel Desiccant &amp; Flange End-Caps
                  </label>
                  <label className="inline-flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={exportCrating.exportBundleReady}
                      onChange={(e) => setExportCrating((prev) => ({ ...prev, exportBundleReady: e.target.checked }))}
                      className="w-4 h-4 accent-[var(--gvpl-accent)]"
                    />
                    Export Bundle (Packing List / COO / MTC) Ready
                  </label>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <Field
                    label="Crate Dimensions (L x W x H)"
                    value={exportCrating.dimensionsLwh}
                    onChange={(v) => setExportCrating((prev) => ({ ...prev, dimensionsLwh: v }))}
                    placeholder="e.g. 120x100x95 cm"
                  />
                  <Field
                    label="Shipping Marks / Port"
                    value={exportCrating.shippingMarks}
                    onChange={(v) => setExportCrating((prev) => ({ ...prev, shippingMarks: v }))}
                    placeholder="e.g. GVPL-EXP-01 / JEBEL ALI"
                  />
                </div>
              </div>
            )}
          </div>

          <TextAreaField label="Packing Remark" value={remark} onChange={setRemark} rows={2} />
        </div>
      </Modal>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created, meta) => {
          if (meta?.targetType === 'SUB_ITEM') {
            if (quickAdd?.type === 'SUB_ITEM' && quickAdd.defaultItemType === 'PACKING_MATERIAL') {
              setPackingMaterial(created);
            } else {
              setProductName(created);
            }
          }
        }}
      />
    </>
  );
};

// ---------------------------------------------------------------------------
// 4. DELIVERY CHALLAN MODAL (DC/FY/N + Import SO + Transport Quick-Add + Batches)
// ---------------------------------------------------------------------------
export const DeliveryChallanModal: React.FC<{
  open: boolean;
  initial: DispatchRecord | null;
  defaultNo: string;
  salesOrders: SalesDocRecord[];
  onClose: () => void;
  onSave: (
    payload: DispatchPayload,
    existingId: string | null,
    syncStockAndOrder: boolean
  ) => Promise<void>;
}> = ({ open, initial, defaultNo, salesOrders, onClose, onSave }) => {
  const {
    companyInfo,
    items,
    parties,
    configMasters,
    bomDefinitions,
    qcRecords,
    allQcRecords,
    qaComplianceRecords,
    valveSerials,
    financeVouchers,
    dispatchRecords,
    allDispatchRecords,
    allSalesDocs,
    allPrcOrders,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
  } = useErp();
  const qcPool = useMemo(() => (allQcRecords.length > 0 ? allQcRecords : qcRecords), [allQcRecords, qcRecords]);
  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWriteModule('Packing & Dispatch'),
        canModifySales: canModifyModule('Packing & Dispatch'),
        canDeleteSales: canDeleteModule('Packing & Dispatch'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );

  const [dispatchNo, setDispatchNo] = useState(defaultNo);
  const [dispatchDate, setDispatchDate] = useState(todayIsoDate());
  const [soNo, setSoNo] = useState('');
  const [linkedPackingNo, setLinkedPackingNo] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [customerGstin, setCustomerGstin] = useState('');
  const [poNo, setPoNo] = useState('');
  const [poDate, setPoDate] = useState('');
  const [transportName, setTransportName] = useState('');
  const [vehicleNo, setVehicleNo] = useState('');
  const [lrNo, setLrNo] = useState('');
  const [lrDate, setLrDate] = useState('');
  const [ewayBillNo, setEwayBillNo] = useState('');
  const [driverPhone, setDriverPhone] = useState('');
  const [podStatus, setPodStatus] = useState<PodStatus>('PENDING');
  const [podDate, setPodDate] = useState('');
  const [receivedBy, setReceivedBy] = useState('');
  const [shipTo, setShipTo] = useState('');
  const [boxCount, setBoxCount] = useState('1');
  const [netWeightKg, setNetWeightKg] = useState('0');
  const [grossWeightKg, setGrossWeightKg] = useState('0');
  const [packingStandard, setPackingStandard] = useState('');
  const [packingMaterial, setPackingMaterial] = useState('');
  const [qtyPerBox, setQtyPerBox] = useState(0);
  const [boxNotes, setBoxNotes] = useState('');
  const [photoProofDataUrl, setPhotoProofDataUrl] = useState('');
  const [status, setStatus] = useState<DispatchRecord['status']>('DISPATCHED');
  const [lines, setLines] = useState<SalesLineItem[]>([]);
  const [batches, setBatches] = useState<ChallanBatchRow[]>([]);
  const [manualBoxes, setManualBoxes] = useState(false);
  const [manualNetWeight, setManualNetWeight] = useState(false);
  const [manualGrossWeight, setManualGrossWeight] = useState(false);
  const [manualBatchKeys, setManualBatchKeys] = useState<Set<string>>(() => new Set());
  const [remark, setRemark] = useState('');
  const [stage8Meta, setStage8Meta] = useState<Stage8DispatchMeta>({ ...EMPTY_STAGE8_META });
  const [dispatchGate, setDispatchGate] = useState<ComplianceGateResult | null>(null);
  const [dispatchOverrideOpen, setDispatchOverrideOpen] = useState(false);

  const [showImportSo, setShowImportSo] = useState(false);
  const [showImportPacking, setShowImportPacking] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingLineIdx, setEditingLineIdx] = useState<number | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [creditOverride, setCreditOverride] = useState(false);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);

  const customers = useMemo(
    () => parties.filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'LEAD' || p.partyType === 'BOTH'),
    [parties]
  );
  const transports = useMemo(
    () => configMasters.filter((c) => c.masterType === 'TRANSPORT' && c.status !== 'INACTIVE'),
    [configMasters]
  );
  const availablePackings = useMemo(
    () =>
      allDispatchRecords
        .filter((d) => effectiveDispatchType(d) === 'PACKING' && d.status !== 'CANCELLED')
        .map((p) => ({
          packing: p,
          consumption: computePackingSlipConsumption(p, allDispatchRecords, initial?.id || ''),
        }))
        .filter((x) => x.consumption.remainingQty > 0),
    [allDispatchRecords, initial?.id]
  );

  const buildCleanChallanValues = useCallback(() => {
    if (initial) {
      const meta = parseLogisticsMeta(initial.boxDetailsText);
      return {
        dispatchNo: initial.dispatchNo || defaultNo,
        dispatchDate: initial.dispatchDate || todayIsoDate(),
        soNo: initial.soNo || '',
        linkedPackingNo: meta.packingNo || '',
        customerName: initial.customerName || '',
        customerGstin: initial.customerGstin || '',
        poNo: initial.poNo || '',
        poDate: initial.poDate || '',
        transportName: initial.transportName || '',
        vehicleNo: initial.vehicleNo || '',
        lrNo: initial.lrNo || '',
        lrDate: meta.lrDate || '',
        ewayBillNo: meta.ewayBillNo || '',
        driverPhone: meta.driverPhone || '',
        podStatus: meta.podStatus || ('PENDING' as PodStatus),
        podDate: meta.podDate || '',
        receivedBy: meta.receivedBy || '',
        shipTo: initial.shipTo || '',
        boxCount: String(initial.boxCount || 1),
        netWeightKg: String(initial.netWeightKg || 0),
        grossWeightKg: String(initial.grossWeightKg || 0),
        packingStandard: initial.packingStandard || '',
        packingMaterial: initial.packingMaterial || '',
        qtyPerBox: Number(initial.qtyPerBox || 0),
        boxNotes: stripStage8DispatchMeta(stripLogisticsMeta(initial.boxDetailsText)),
        stage8Meta: parseStage8DispatchMeta(initial.boxDetailsText),
        photoProofDataUrl: initial.photoProofDataUrl || '',
        status: (initial.status || 'DISPATCHED') as DispatchRecord['status'],
        lines: parseSalesLines(initial.itemsJson),
        batches: parseChallanBatches(initial.batchDetailsJson),
        remark: initial.remark || '',
      };
    }
    return {
      dispatchNo: defaultNo,
      dispatchDate: todayIsoDate(),
      soNo: '',
      linkedPackingNo: '',
      customerName: '',
      customerGstin: '',
      poNo: '',
      poDate: '',
      transportName: '',
      vehicleNo: '',
      lrNo: '',
      lrDate: '',
      ewayBillNo: '',
      driverPhone: '',
      podStatus: 'PENDING' as PodStatus,
      podDate: '',
      receivedBy: '',
      shipTo: '',
      boxCount: '1',
      netWeightKg: '0',
      grossWeightKg: '0',
      packingStandard: '',
      packingMaterial: '',
      qtyPerBox: 0,
      boxNotes: '',
      stage8Meta: { ...EMPTY_STAGE8_META },
      photoProofDataUrl: '',
      status: 'DISPATCHED' as DispatchRecord['status'],
      lines: [] as SalesLineItem[],
      batches: [] as ChallanBatchRow[],
      remark: '',
    };
  }, [initial, defaultNo]);

  const applyChallanValues = useCallback((v: ReturnType<typeof buildCleanChallanValues>) => {
    setDispatchNo(v.dispatchNo);
    setDispatchDate(v.dispatchDate);
    setSoNo(v.soNo);
    setLinkedPackingNo(v.linkedPackingNo);
    setCustomerName(v.customerName);
    setCustomerGstin(v.customerGstin);
    setPoNo(v.poNo);
    setPoDate(v.poDate);
    setTransportName(v.transportName);
    setVehicleNo(v.vehicleNo);
    setLrNo(v.lrNo);
    setLrDate(v.lrDate);
    setEwayBillNo(v.ewayBillNo);
    setDriverPhone(v.driverPhone);
    setPodStatus(v.podStatus);
    setPodDate(v.podDate);
    setReceivedBy(v.receivedBy);
    setShipTo(v.shipTo);
    setBoxCount(v.boxCount);
    setNetWeightKg(v.netWeightKg);
    setGrossWeightKg(v.grossWeightKg);
    setPackingStandard(v.packingStandard);
    setPackingMaterial(v.packingMaterial);
    setQtyPerBox(v.qtyPerBox);
    setBoxNotes(v.boxNotes);
    setStage8Meta(v.stage8Meta);
    setPhotoProofDataUrl(v.photoProofDataUrl);
    setStatus(v.status);
    setLines(v.lines);
    setBatches(v.batches);
    setManualBoxes(false);
    setManualNetWeight(false);
    setManualGrossWeight(false);
    setManualBatchKeys(new Set());
    setRemark(v.remark);
  }, []);

  const isPrefillFromPacking = Boolean(initial && !initial.id && (initial.itemsJson || initial.productName || initial.soNo));
  const challanSessionKey = isPrefillFromPacking
    ? `delivery_challan:from_packing:${initial?.productName || initial?.soNo || 'pack'}`
    : `delivery_challan:${initial?.id || 'new'}`;

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === challanSessionKey) return;
    initSessionRef.current = challanSessionKey;
    setError(null);
    setSaving(false);
    setShowImportSo(false);
    setShowImportPacking(false);
    setCreditOverride(false);
    const clean = buildCleanChallanValues();
    baselineRef.current = JSON.stringify(clean);
    const saved = isPrefillFromPacking ? null : loadLocalDraft<typeof clean>(challanSessionKey);
    if (saved && saved.data && typeof saved.data === 'object') {
      const sd = saved.data;
      applyChallanValues({
        ...clean,
        ...sd,
        dispatchNo: safeStr(sd.dispatchNo, clean.dispatchNo),
        customerName: safeStr(sd.customerName, clean.customerName),
        soNo: safeStr(sd.soNo, clean.soNo),
        lines: Array.isArray(sd.lines) ? sd.lines : clean.lines,
        batches: Array.isArray(sd.batches) ? sd.batches : clean.batches,
      });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyChallanValues(clean);
      setDraftRestoredAt(null);
    }
  }, [open, challanSessionKey, isPrefillFromPacking, buildCleanChallanValues, applyChallanValues]);

  const challanDraftSnapshot = useMemo(
    () => ({
      dispatchNo,
      dispatchDate,
      soNo,
      linkedPackingNo,
      customerName,
      customerGstin,
      poNo,
      poDate,
      transportName,
      vehicleNo,
      lrNo,
      lrDate,
      ewayBillNo,
      driverPhone,
      podStatus,
      podDate,
      receivedBy,
      shipTo,
      boxCount,
      netWeightKg,
      grossWeightKg,
      boxNotes,
      photoProofDataUrl,
      status,
      lines,
      batches,
      remark,
    }),
    [
      dispatchNo,
      dispatchDate,
      soNo,
      linkedPackingNo,
      customerName,
      customerGstin,
      poNo,
      poDate,
      transportName,
      vehicleNo,
      lrNo,
      lrDate,
      ewayBillNo,
      driverPhone,
      podStatus,
      podDate,
      receivedBy,
      shipTo,
      boxCount,
      netWeightKg,
      grossWeightKg,
      boxNotes,
      photoProofDataUrl,
      status,
      lines,
      batches,
      remark,
    ]
  );

  useDraftAutoSave({
    open,
    draftKey: challanSessionKey,
    sessionKey: challanSessionKey,
    snapshot: challanDraftSnapshot,
    baselineRef,
  });

  const totalQty = lines.reduce((s, l) => s + (Number(l.qty) || 0), 0);
  const estimatedDcValue = lines.reduce((s, l) => s + (Number(l.qty) || 0) * (Number(l.price) || 0), 0);
  const dcCreditStatus = useMemo(() => {
    if (!open || !customerName.trim()) return null;
    return evaluatePartyCreditStatus(customerName, parties, financeVouchers, estimatedDcValue);
  }, [open, customerName, parties, financeVouchers, estimatedDcValue]);

  if (!open) return null;

  const dcClosedLock = Boolean(
    initial?.id &&
      (isClosedDispatchStatus('DELIVERY_CHALLAN', initial.status) ||
        parseLogisticsMeta(initial.boxDetailsText).podStatus === 'DELIVERED' ||
        Boolean(initial.invoiceNo))
  );

  const applyCustomer = (name: string) => {
    setCustomerName(name);
    const p = parties.find((x) => safeLower(x.companyName) === safeLower(name));
    if (p) {
      if (p.gstin) setCustomerGstin(p.gstin);
      if (p.address && !shipTo) setShipTo(`${p.address}${p.city ? `, ${p.city}` : ''}`);
    }
  };

  const handleImportSalesOrder = (so: SalesDocRecord) => {
    const plan = buildChallanPrefillFromSoRemaining({
      so,
      dispatches: allDispatchRecords.length > 0 ? allDispatchRecords : dispatchRecords,
      items,
      prcs: allPrcOrders,
      excludeDispatchId: initial?.id || '',
      bomDefinitions,
    });
    if (plan.lines.length === 0) {
      setError(`Sales Order ${so.docNo} has 0 remaining undispatched quantity.`);
      setShowImportSo(false);
      return;
    }
    setError(null);
    setSoNo(safeStr(so.docNo));
    setLinkedPackingNo('');
    setCustomerName(safeStr(so.customerName));
    setCustomerGstin(safeStr(so.customerGstin));
    setPoNo(safeStr(so.refNo));
    setPoDate(safeStr(so.refDate));
    const p = parties.find((x) => safeLower(x.companyName) === safeLower(so.customerName));
    if (p?.address) setShipTo(`${p.address}${p.city ? `, ${p.city}` : ''}`);
    setBoxCount(String(plan.boxCount || 1));
    setNetWeightKg(String(plan.netWeightKg || 0));
    setGrossWeightKg(String(plan.grossWeightKg || 0));
    setManualBoxes(false);
    setManualNetWeight(false);
    setManualGrossWeight(false);
    setManualBatchKeys(new Set());
    if (plan.packingStandard) setPackingStandard(plan.packingStandard);
    if (plan.packingMaterial) setPackingMaterial(plan.packingMaterial);
    if (plan.qtyPerBox > 0) setQtyPerBox(plan.qtyPerBox);
    setLines(plan.lines);
    setBatches(plan.batches);
    setShowImportSo(false);
  };

  const handleImportPackingSlip = (pk: DispatchRecord) => {
    const { prefill, consumption } = buildChallanPrefillFromPacking({
      packing: pk,
      allDispatches: allDispatchRecords.length > 0 ? allDispatchRecords : dispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
    });
    if (consumption.remainingQty <= 0) {
      setError(`Packing Slip ${pk.dispatchNo} is already fully dispatched.`);
      setShowImportPacking(false);
      return;
    }
    setError(null);
    setLinkedPackingNo(pk.dispatchNo);
    setSoNo(safeStr(prefill.soNo));
    const cleanCust =
      pk.customerName === 'SELF STOCK' || pk.customerName === 'FG Store Stock'
        ? safeStr(prefill.customerName)
        : pk.customerName;
    if (cleanCust && cleanCust !== 'SELF STOCK' && cleanCust !== 'FG Store Stock') {
      applyCustomer(cleanCust);
    }
    if (prefill.customerGstin) setCustomerGstin(prefill.customerGstin);
    if (prefill.poNo) setPoNo(prefill.poNo);
    if (prefill.poDate) setPoDate(prefill.poDate);
    if (prefill.shipTo) setShipTo(prefill.shipTo);
    setBoxCount(String(prefill.boxCount || 1));
    setNetWeightKg(String(prefill.netWeightKg || 0));
    setGrossWeightKg(String(prefill.grossWeightKg || 0));
    setManualBoxes(false);
    setManualNetWeight(false);
    setManualGrossWeight(false);
    setManualBatchKeys(new Set());
    if (prefill.packingStandard) setPackingStandard(prefill.packingStandard);
    if (prefill.packingMaterial) setPackingMaterial(prefill.packingMaterial);
    if (prefill.qtyPerBox) setQtyPerBox(Number(prefill.qtyPerBox));
    setBoxNotes(stripStage8DispatchMeta(stripLogisticsMeta(prefill.boxDetailsText)));
    setLines(parseSalesLines(prefill.itemsJson));
    setBatches(parseChallanBatches(prefill.batchDetailsJson));
    if (!remark.trim()) setRemark(`From Packing ${pk.dispatchNo}`);
    setShowImportPacking(false);
  };

  const recomputeChallanForLineDelta = (
    previousLines: SalesLineItem[],
    nextLines: SalesLineItem[],
    oldLine: SalesLineItem | null,
    newLine: SalesLineItem | null
  ) => {
    const dispAll = allDispatchRecords.length > 0 ? allDispatchRecords : dispatchRecords;
    const delta = recomputeChallanDeltaForLineChange({
      previousLines,
      nextLines,
      oldLine,
      newLine,
      currentBoxCount: Math.max(1, Number(boxCount) || 1),
      currentNetWeightKg: Math.max(0, Number(netWeightKg) || 0),
      currentGrossWeightKg: Math.max(0, Number(grossWeightKg) || 0),
      currentPackingStandard: packingStandard,
      currentPackingMaterial: packingMaterial,
      currentQtyPerBox: qtyPerBox,
      currentBatches: batches,
      manualBoxes,
      manualNetWeight,
      manualGrossWeight,
      manualBatchKeys,
      items,
      prcs: allPrcOrders,
      dispatches: dispAll,
      bomDefinitions,
      configMasters,
      excludeDispatchId: initial?.id || '',
    });
    setBatches(delta.batches);
    if (!manualBoxes) setBoxCount(String(delta.boxCount));
    if (!manualNetWeight) setNetWeightKg(String(delta.netWeightKg));
    if (!manualGrossWeight) setGrossWeightKg(String(delta.grossWeightKg));
    if (delta.packingStandard !== packingStandard) setPackingStandard(delta.packingStandard);
    if (delta.packingMaterial !== packingMaterial) setPackingMaterial(delta.packingMaterial);
    if (delta.qtyPerBox !== qtyPerBox) setQtyPerBox(delta.qtyPerBox);
  };

  const executeSaveChallan = async (overrideReason?: string) => {
    const breached = Boolean(dcCreditStatus?.isBreached);
    const creditTag = !breached
      ? ''
      : isAdmin && creditOverride
        ? '[ADMIN CREDIT OVERRIDE]'
        : isAdmin
          ? '[ADMIN CREDIT WARNING ACKNOWLEDGED]'
          : '[CREDIT HOLD — PENDING ADMIN APPROVAL]';
    const overrideTag = overrideReason
      ? `[ADMIN DISPATCH OVERRIDE: ${overrideReason.slice(0, 120)}]`
      : '';
    const finalRemark = [remark.trim(), creditTag, overrideTag].filter(Boolean).join(' | ');
    const effectivePodStatus: PodStatus =
      podStatus === 'DELIVERED' || status === 'COMPLETED' ? 'DELIVERED' : podStatus;
    const finalStatus =
      breached && !(isAdmin && creditOverride)
        ? 'READY'
        : effectivePodStatus === 'DELIVERED' && status !== 'CANCELLED'
          ? 'COMPLETED'
          : status;

    const effectiveStage8: Stage8DispatchMeta = overrideReason
      ? { ...stage8Meta, adminOverrideReason: overrideReason }
      : stage8Meta;
    const hasStage8Data =
      effectiveStage8.dftMicrons > 0 ||
      Boolean(effectiveStage8.primerCoat.trim()) ||
      Boolean(effectiveStage8.intermediateCoat.trim()) ||
      Boolean(effectiveStage8.finishCoat.trim()) ||
      Boolean(effectiveStage8.ralCode.trim()) ||
      effectiveStage8.adhesionOk ||
      effectiveStage8.nameplateVerified ||
      effectiveStage8.flowArrowVerified ||
      effectiveStage8.monogramVerified ||
      Boolean(effectiveStage8.adminOverrideReason.trim());

    const rawPlainBoxSummary =
      boxNotes.trim() || lines.map((l) => `${l.itemName} x ${l.qty} ${l.uom}`).join('; ');
    const cappedSummary = rawPlainBoxSummary.slice(0, 600);
    const boxWithS8 = hasStage8Data
      ? mergeStage8DispatchMeta(cappedSummary, effectiveStage8)
      : cappedSummary;
    const encodedBoxText = serializeBoxDetailsWithLogistics(boxWithS8, {
      ...EMPTY_LOGISTICS_META,
      packingNo: linkedPackingNo.trim(),
      ewayBillNo: ewayBillNo.trim(),
      lrDate: lrDate.trim(),
      driverPhone: driverPhone.trim(),
      podStatus: effectivePodStatus,
      podDate: podDate.trim(),
      receivedBy: receivedBy.trim(),
    });

    const payload = {
      recordType: 'DELIVERY_CHALLAN' as const,
      dispatchNo: dispatchNo.trim(),
      dispatchDate: dispatchDate.trim() || todayIsoDate(),
      targetDate: dispatchDate.trim() || todayIsoDate(),
      soNo: soNo.trim(),
      prcNo: batches[0]?.batchNo || initial?.prcNo || '',
      customerName: customerName.trim(),
      customerGstin: customerGstin.trim().toUpperCase(),
      poNo: poNo.trim(),
      poDate: poDate.trim(),
      shipTo: shipTo.trim(),
      invoiceNo: initial?.invoiceNo || '',
      productName: lines[0]?.itemName || '',
      packingStandard: packingStandard.trim(),
      packingMaterial: packingMaterial.trim(),
      qtyPerBox: Number(qtyPerBox) || 0,
      boxCount: Math.max(1, Math.round(Number(boxCount) || 1)),
      totalQty,
      netWeightKg: Number(netWeightKg) || 0,
      grossWeightKg: Number(grossWeightKg) || 0,
      transportName: transportName.trim(),
      vehicleNo: vehicleNo.trim().toUpperCase(),
      lrNo: lrNo.trim(),
      boxDetailsText: encodedBoxText,
      photoProofDataUrl: photoProofDataUrl.trim(),
      itemsJson: serializeSalesLines(lines),
      batchDetailsJson: serializeChallanBatches(batches),
      status: finalStatus,
      remark: finalRemark,
    };

    const validation = validateDispatchSave({
      dsp: { id: initial?.id || '', ...payload },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords: qcPool,
      financeVouchers,
      previousDispatch: initial,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      setError(validation.errors.join(' '));
      return;
    }

    setError(null);
    setSaving(true);
    try {
      await onSave(payload, initial?.id || null, true);
      clearLocalDraft(challanSessionKey);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save Delivery Challan.');
    } finally {
      setSaving(false);
    }
  };

  const handleSubmit = async () => {
    if (saving) return;
    if (!dispatchNo.trim() || !customerName.trim()) {
      setError('Challan No. and Customer Name are required.');
      return;
    }
    if (lines.length === 0) {
      setError('Import a Sales Order / Packing Slip or add at least one dispatched Finish Goods item.');
      return;
    }
    if (lines.some((l) => !Number.isFinite(l.qty) || l.qty <= 0)) {
      setError('Every Delivery Challan line item must have Qty greater than 0.');
      return;
    }
    const isReleaseAttempt = status !== 'CANCELLED' && status !== 'READY' && status !== 'DELAYED';
    const gate = evaluateDispatchComplianceGate({
      soNo: soNo.trim(),
      prcNo: batches[0]?.batchNo || initial?.prcNo || '',
      salesDocs: allSalesDocs,
      qcRecords: qcPool,
      qaRecords: qaComplianceRecords,
      valveSerials,
      stage8: stage8Meta,
      requireStage8Checks: isReleaseAttempt,
    });
    if (!gate.allowed && status !== 'CANCELLED') {
      setDispatchGate(gate);
      setDispatchOverrideOpen(true);
      return;
    }
    await executeSaveChallan();
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={initial?.id ? `Edit Delivery Challan — ${initial.dispatchNo}` : 'Create Delivery Challan'}
        subtitle="Auto-deducts Finish Goods stock & updates linked Sales Order dispatch status"
        maxWidthClass="max-w-5xl"
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Save Delivery Challan" onClick={handleSubmit} />
          </>
        }
      >
        <div className="space-y-4">
          <DraftRestoredBanner
            restoredAt={draftRestoredAt}
            onDiscard={() => {
              clearLocalDraft(challanSessionKey);
              const clean = buildCleanChallanValues();
              baselineRef.current = JSON.stringify(clean);
              applyChallanValues(clean);
              setDraftRestoredAt(null);
            }}
          />
          {dcClosedLock && (
            <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs font-semibold text-amber-800 dark:text-amber-200">
              {isAdmin
                ? `Admin Lock Override active on closed / billed / POD-delivered Challan (${initial?.dispatchNo}).`
                : `Delivery Challan ${initial?.dispatchNo} is locked (${initial?.invoiceNo ? `Billed ${initial.invoiceNo}` : initial?.status}). Only Admin can override.`}
            </div>
          )}
          <InlineFormError message={error} />

          {(salesOrders.length > 0 || availablePackings.length > 0) && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-emerald-200 bg-emerald-50/70 dark:border-emerald-900 dark:bg-emerald-950/30 px-3.5 py-2.5">
              <div className="text-xs text-[var(--gvpl-text)]">
                Import remaining undispatched quantities directly from an open Sales Order or Packing Slip.
              </div>
              <div className="flex flex-wrap gap-2">
                {salesOrders.length > 0 && (
                  <button
                    type="button"
                    onClick={() => {
                      setShowImportPacking(false);
                      setShowImportSo((v) => !v);
                    }}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-emerald-600 text-white"
                  >
                    <Download className="w-3.5 h-3.5" /> + Sales Order Rem ({salesOrders.length})
                  </button>
                )}
                {availablePackings.length > 0 && (
                  <button
                    type="button"
                    onClick={() => {
                      setShowImportSo(false);
                      setShowImportPacking((v) => !v);
                    }}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-indigo-600 text-white"
                  >
                    <Download className="w-3.5 h-3.5" /> + Packing Slip ({availablePackings.length})
                  </button>
                )}
              </div>
            </div>
          )}

          {(() => {
            const linkedSo = salesOrders.find(
              (s) => s.docType === 'SALES_ORDER' && safeLower(s.docNo) === safeLower(soNo)
            );
            const soMeta = parseSalesOrderMeta(linkedSo?.termsAndConditions);
            if (lines.length === 0 && !linkedSo) return null;
            const gateErrors =
              lines.length > 0
                ? evaluateDeliveryChallanGate({
                    dcLines: lines.map((l) => ({ itemName: l.itemName, qty: l.qty })),
                    dcBatches: batches,
                    items,
                    prcs: allPrcOrders,
                    qcRecords: qcPool,
                    dispatches: dispatchRecords,
                    excludeDispatchId: initial?.id || '',
                  })
                : [];
            const passedNames = lines
              .map((l) => computeFinalQcPassSummary(l.itemName, qcPool, items).passedReports)
              .flat()
              .map((r) => r.reportNo)
              .filter(Boolean);
            const gatePassed = lines.length > 0 && gateErrors.length === 0;
            return (
              <div
                className={`rounded-lg border p-3 text-xs space-y-1 ${
                  gatePassed
                    ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-800 dark:text-emerald-300'
                    : 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
                }`}
              >
                <div className="font-bold">
                  {gatePassed
                    ? `Dispatch Gate Verified — FG Stock, Batch & Final QC PASS Confirmed (${passedNames.slice(0, 4).join(', ') || 'PASS'})`
                    : lines.length === 0
                    ? 'Add Finish Goods line items to verify stock & Final QC PASS gate.'
                    : `Dispatch Gate Blocked (${gateErrors.length} issue${gateErrors.length === 1 ? '' : 's'})`}
                </div>
                {gateErrors.map((msg, i) => (
                  <div key={i} className="text-[11px] font-medium">
                    • {msg}
                  </div>
                ))}
                {(soMeta.specialRequirements.length > 0 || soMeta.customSpecNote) && (
                  <div className="text-[11px] font-semibold text-[var(--gvpl-accent)]">
                    Special PO Checklist ({linkedSo?.docNo}):{' '}
                    {[...soMeta.specialRequirements, soMeta.customSpecNote].filter(Boolean).join(' | ')}
                  </div>
                )}
              </div>
            );
          })()}

          {showImportSo && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2 max-h-48 overflow-y-auto">
              {salesOrders.map((so) => (
                <button
                  key={so.id}
                  type="button"
                  onClick={() => handleImportSalesOrder(so)}
                  className="w-full text-left px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-emerald-500 flex items-center justify-between text-xs"
                >
                  <div>
                    <span className="font-mono font-bold text-[var(--gvpl-accent)]">{so.docNo}</span>
                    <span className="mx-2 font-medium">{so.customerName}</span>
                    <span className="text-[var(--gvpl-text-meta)]">PO: {so.refNo || '-'}</span>
                  </div>
                  <span className="font-mono text-xs">{parseSalesLines(so.itemsJson).length} items</span>
                </button>
              ))}
            </div>
          )}

          {showImportPacking && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2 max-h-48 overflow-y-auto">
              {availablePackings.map(({ packing, consumption }) => (
                <button
                  key={packing.id}
                  type="button"
                  onClick={() => handleImportPackingSlip(packing)}
                  className="w-full text-left px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-indigo-500 flex items-center justify-between text-xs"
                >
                  <div>
                    <span className="font-mono font-bold text-indigo-600 dark:text-indigo-300">{packing.dispatchNo}</span>
                    <span className="mx-2 font-medium">{packing.productName}</span>
                    <span className="text-[var(--gvpl-text-meta)]">{packing.customerName} {packing.soNo ? `• SO: ${packing.soNo}` : ''}</span>
                  </div>
                  <span className="font-mono text-xs font-bold text-emerald-600">Rem: {consumption.remainingQty.toFixed(1)} NOS</span>
                </button>
              ))}
            </div>
          )}

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
            <Field label="DC No. *" value={dispatchNo} onChange={setDispatchNo} mono />
            <Field label="DC Date *" value={dispatchDate} onChange={setDispatchDate} type="date" />
            <Field label="Sales Order No." value={soNo} onChange={setSoNo} mono />
            <Field label="Linked Packing No." value={linkedPackingNo} onChange={setLinkedPackingNo} mono placeholder="PP/..." />
            <SelectField
              label="Status"
              value={status}
              onChange={(v) => setStatus(v as DispatchRecord['status'])}
              options={[
                { value: 'DISPATCHED', label: 'Dispatched' },
                { value: 'READY', label: 'Ready' },
                { value: 'COMPLETED', label: 'Completed' },
                { value: 'DELAYED', label: 'Delayed' },
                { value: 'CANCELLED', label: 'Cancelled' },
              ]}
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
            <div className="sm:col-span-5">
              <SearchableSelect
                label="Customer Name *"
                value={customerName}
                options={customers.map((c) => ({
                  value: c.companyName,
                  label: c.companyName,
                  sublabel: [c.city, c.gstin].filter(Boolean).join(' • '),
                }))}
                onChange={applyCustomer}
                placeholder="Search customer..."
                allowCustom
                addNewLabel="+ Add Customer"
                onAddNew={(q) => setQuickAdd({ type: 'CUSTOMER', initialQuery: q, defaultPartyType: 'CUSTOMER' })}
              />
            </div>
            <div className="sm:col-span-3">
              <Field label="Customer GSTIN" value={customerGstin} onChange={setCustomerGstin} mono />
            </div>
            <div className="sm:col-span-2">
              <Field label="PO No." value={poNo} onChange={setPoNo} mono />
            </div>
            <div className="sm:col-span-2">
              <Field label="PO Date" value={poDate} onChange={setPoDate} type="date" />
            </div>
          </div>

          {dcCreditStatus && (dcCreditStatus.isBreached || dcCreditStatus.currentOutstanding > 0) && (
            <div
              className={`rounded-lg border p-3 text-xs space-y-1.5 ${
                dcCreditStatus.isBreached
                  ? 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
                  : 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="font-bold">
                  {dcCreditStatus.isBreached
                    ? 'DISPATCH CREDIT HOLD / 90+ DAYS OVERDUE ALERT'
                    : 'Customer Receivable Balance'}
                </div>
                <div className="font-mono text-[11px]">
                  Outstanding: INR {fmtInr(dcCreditStatus.currentOutstanding)} / Limit: INR {fmtInr(dcCreditStatus.creditLimitInr)}
                </div>
              </div>
              {dcCreditStatus.warningReason && (
                <div className="text-[11px] font-semibold">{dcCreditStatus.warningReason}</div>
              )}
              {dcCreditStatus.isBreached && (
                isAdmin ? (
                  <label className="inline-flex items-center gap-2 text-[11px] font-bold cursor-pointer pt-1">
                    <input
                      type="checkbox"
                      checked={creditOverride}
                      onChange={(e) => setCreditOverride(e.target.checked)}
                    />
                    Admin Override: Release Delivery Challan despite Credit / Overdue alert
                  </label>
                ) : (
                  <div className="text-[11px]">
                    Credit Hold Notice: Challan will save as <b>READY</b> awaiting Admin dispatch approval.
                  </div>
                )
              )}
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
            <div className="sm:col-span-4">
              <SearchableSelect
                label="Transport Name"
                value={transportName}
                options={transports.map((t) => ({
                  value: t.name,
                  label: t.name,
                  sublabel: [t.code, t.subtitle].filter(Boolean).join(' • '),
                }))}
                onChange={setTransportName}
                placeholder="Search transporter..."
                allowCustom
                addNewLabel="+ Add Transport"
                onAddNew={(q) => setQuickAdd({ type: 'TRANSPORT', initialQuery: q })}
              />
            </div>
            <div className="sm:col-span-2">
              <Field label="Vehicle No." value={vehicleNo} onChange={setVehicleNo} mono placeholder="GJ-03-XX-0000" />
            </div>
            <div className="sm:col-span-2">
              <Field label="LR No." value={lrNo} onChange={setLrNo} mono />
            </div>
            <div className="sm:col-span-2">
              <Field label="LR Date" value={lrDate} onChange={setLrDate} type="date" />
            </div>
            <div className="sm:col-span-2">
              <Field label="Driver Phone" value={driverPhone} onChange={setDriverPhone} placeholder="10-digit mobile" />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
            <div className="sm:col-span-4">
              <Field label="E-Way Bill No. (12 Digits)" value={ewayBillNo} onChange={setEwayBillNo} mono placeholder="12-digit EWB No." />
            </div>
            <div className="sm:col-span-3">
              <SelectField
                label="POD Tracking Status"
                value={podStatus}
                onChange={(v) => setPodStatus(v as PodStatus)}
                options={[
                  { value: 'PENDING', label: 'Pending' },
                  { value: 'IN_TRANSIT', label: 'In Transit' },
                  { value: 'DELIVERED', label: 'Delivered (POD Verified)' },
                ]}
              />
            </div>
            <div className="sm:col-span-2">
              <Field label="POD Date" value={podDate} onChange={setPodDate} type="date" />
            </div>
            <div className="sm:col-span-3">
              <Field label="Receiver Name (POD)" value={receivedBy} onChange={setReceivedBy} placeholder="Consignee receiver" />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
            <div className="sm:col-span-6">
              <Field label="Ship To" value={shipTo} onChange={setShipTo} placeholder="Delivery site / address" />
            </div>
            <div className="sm:col-span-2">
              <Field
                label="Total Boxes"
                value={boxCount}
                onChange={(v) => {
                  setManualBoxes(true);
                  setBoxCount(v);
                }}
                type="number"
              />
            </div>
            <div className="sm:col-span-2">
              <Field
                label="Net Weight (kg)"
                value={netWeightKg}
                onChange={(v) => {
                  setManualNetWeight(true);
                  setNetWeightKg(v);
                }}
                type="number"
              />
            </div>
            <div className="sm:col-span-2">
              <Field
                label="Gross Weight (kg)"
                value={grossWeightKg}
                onChange={(v) => {
                  setManualGrossWeight(true);
                  setGrossWeightKg(v);
                }}
                type="number"
              />
            </div>
          </div>

          {/* Dispatched Items */}
          <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
            <div className="flex items-center justify-between px-3.5 py-2.5 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">
                Dispatched Items ({lines.length}) • Total Qty: <span className="font-mono text-[var(--gvpl-accent)]">{totalQty.toFixed(2)}</span>
              </div>
              <button
                type="button"
                onClick={() => {
                  setEditingLineIdx(null);
                  setDrawerOpen(true);
                }}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Add Item
              </button>
            </div>
            <table className="w-full text-xs">
              <thead className="bg-slate-800 text-white">
                <tr>
                  <th className="px-2.5 py-2 text-left w-8">#</th>
                  <th className="px-2.5 py-2 text-left">Finish Goods Item</th>
                  <th className="px-2.5 py-2 text-left">HSN</th>
                  <th className="px-2.5 py-2 text-right">Qty</th>
                  <th className="px-2.5 py-2 text-center w-20">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {lines.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                      Import a Sales Order / Packing Slip above or add items manually.
                    </td>
                  </tr>
                ) : (
                  lines.map((l, idx) => (
                    <tr key={`${l.itemName}-${idx}`} className="bg-[var(--gvpl-card)]">
                      <td className="px-2.5 py-2 font-mono">{idx + 1}</td>
                      <td className="px-2.5 py-2 font-semibold">{l.itemName}</td>
                      <td className="px-2.5 py-2 font-mono">{l.hsnCode}</td>
                      <td className="px-2.5 py-2 text-right font-mono font-bold">{l.qty} {l.uom}</td>
                      <td className="px-2.5 py-2 text-center">
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => {
                              setEditingLineIdx(idx);
                              setDrawerOpen(true);
                            }}
                            className="p-1 text-amber-600"
                          >
                            <Edit2 className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              const oldLine = lines[idx] || null;
                              const nextLines = lines.filter((_, i) => i !== idx);
                              setLines(nextLines);
                              recomputeChallanForLineDelta(lines, nextLines, oldLine, null);
                            }}
                            className="p-1 text-rose-600"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          {batches.length > 0 && (
            <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
              <div className="px-3.5 py-2 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-xs font-bold">
                Batch Allocation ({batches.length})
              </div>
              <table className="w-full text-xs">
                <thead className="bg-slate-800 text-white">
                  <tr>
                    <th className="px-2.5 py-1.5 text-left">Location</th>
                    <th className="px-2.5 py-1.5 text-left">Batch / PRC</th>
                    <th className="px-2.5 py-1.5 text-right">Available</th>
                    <th className="px-2.5 py-1.5 text-right w-28">Dispatch Qty</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {batches.map((b, idx) => (
                    <tr key={`${b.batchNo}-${idx}`} className="bg-[var(--gvpl-card)]">
                      <td className="px-2.5 py-1.5">{b.location}</td>
                      <td className="px-2.5 py-1.5 font-mono font-semibold">{b.batchNo}</td>
                      <td className="px-2.5 py-1.5 text-right font-mono">{Number(b.stock || 0).toFixed(2)}</td>
                      <td className="px-2.5 py-1.5 text-right">
                        <input
                          type="number"
                          value={b.boxQty}
                          onChange={(e) => {
                            const val = Number(e.target.value) || 0;
                            const bk = normSalesKey(b.batchNo);
                            if (bk) {
                              setManualBatchKeys((prev) => new Set(prev).add(bk));
                            }
                            setBatches((prev) => prev.map((row, i) => (i === idx ? { ...row, boxQty: val } : row)));
                          }}
                          className="w-24 px-2 py-0.5 text-right font-mono text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Box / Packing Notes" value={boxNotes} onChange={setBoxNotes} placeholder="e.g. Crate dimensions & markings" />
            <TextAreaField label="Delivery Challan Remark" value={remark} onChange={setRemark} rows={2} />
          </div>

          <Stage8PaintNameplatePanel
            meta={stage8Meta}
            onChange={setStage8Meta}
            onPrintNameplate={() => {
              const prcKey = (batches[0]?.batchNo || initial?.prcNo || '').trim().toLowerCase();
              const matched = prcKey
                ? valveSerials.filter((s) => s.prcNo.trim().toLowerCase() === prcKey)
                : [];
              if (matched.length === 0) {
                setError('No valve serial records found for the linked PRC lot to print SS Nameplates.');
                return;
              }
              printSsNameplateWeb(companyInfo, matched);
            }}
          />

          <DriveAttachmentControl
            value={photoProofDataUrl}
            onChange={setPhotoProofDataUrl}
            categoryPrefix="DISPATCH_LR"
            refNo={dispatchNo}
            label="Attach Crate / LR / Signed POD Photo or PDF (5 TB Google Drive)"
          />
        </div>
      </Modal>

      <SalesLineItemDrawer
        open={drawerOpen}
        mode="CHALLAN"
        initial={editingLineIdx !== null ? lines[editingLineIdx] || null : null}
        onClose={() => setDrawerOpen(false)}
        onSave={(savedLine) => {
          const oldLine = editingLineIdx !== null ? lines[editingLineIdx] || null : null;
          const nextLines =
            editingLineIdx !== null
              ? lines.map((l, i) => (i === editingLineIdx ? savedLine : l))
              : [...lines, savedLine];
          setLines(nextLines);
          recomputeChallanForLineDelta(lines, nextLines, oldLine, savedLine);
          setDrawerOpen(false);
        }}
      />

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created, meta) => {
          if (meta?.targetType === 'CUSTOMER') applyCustomer(created);
          if (meta?.targetType === 'TRANSPORT') setTransportName(created);
        }}
      />

      <AdminOverrideModal
        open={dispatchOverrideOpen}
        title="Pre-Dispatch Compliance Gate Blocked"
        gate={dispatchGate}
        isAdmin={isAdmin}
        onClose={() => setDispatchOverrideOpen(false)}
        onConfirmOverride={(reason) => {
          setDispatchOverrideOpen(false);
          void executeSaveChallan(reason);
        }}
      />
    </>
  );
};
