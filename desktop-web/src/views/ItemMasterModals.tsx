import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Check, Edit2, ImagePlus, Layers, Plus, Trash2, X } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import {
  compressImageToThumbnail,
  parseBomLines,
  parseGroupNames,
  serializeBomLines,
  serializeGroupNames,
  type BomLineItem,
} from '../lib/imageThumb';
import {
  buildValveTemplate,
  END_CONNECTIONS,
  GVPL_VALVE_TYPES,
  parseEngMeta,
  PRESSURE_CLASSES,
  serializeBomWithMeta,
  VALVE_SIZES,
  type ValveRoutingStep,
} from '../data/valveEngineeringCatalog';
import { todayIsoDate } from '../lib/csv';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { computeNextDueDate as computePmDueDate, MAINTENANCE_FREQUENCIES, todayDmy } from '../lib/maintenanceHelpers';
import { effectiveQcModule, serializeQualityDetails } from '../lib/qualityHelpers';
import { validateAndNormalizeItem, validateItemConfigMaster } from '../lib/itemValidation';
import {
  defaultPolicyForItemType,
  mergeItemPolicyMeta,
  parseItemPolicyMeta,
  WAREHOUSE_BUCKETS,
  type ItemPolicyMeta,
  type WarehouseBucket,
} from '../lib/enterpriseUpgradeEngine';
import { GroupKitEditorModal, ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  ERP_CONSTANTS,
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type ItemMasterSection,
  type ItemRecord,
} from '../types/erp';

const DEFAULT_UOM_OPTIONS = ['NOS', 'KGS', 'US', 'SET', 'MTR', 'BOX', 'PCS', 'TON', 'LTR'];
const UOM_LABELS: Record<string, string> = {
  NOS: '[NOS] Numbers',
  KGS: '[KGS] Kilograms',
  US: '[US] Unit Set',
  SET: '[SET] Set',
  MTR: '[MTR] Meter',
  BOX: '[BOX] Box',
  PCS: '[PCS] Pieces',
  TON: '[TON] Metric Ton',
  LTR: '[LTR] Litre',
};
const ROOT_CATEGORY_NAMES = [
  'Finish Goods',
  'Consumable',
  'Raw Material',
  'Semi Finish',
  'Machineries',
  'Gauges & Instruments',
  'Packing Material',
];
const GST_OPTIONS = [
  { value: '0', label: 'NILL (0%)' },
  { value: '5', label: '5%' },
  { value: '12', label: '12%' },
  { value: '18', label: '18%' },
  { value: '28', label: '28%' },
];
const DEFAULT_MFG_STATUS_OPTIONS = ['Regular', 'Made to Order', 'Trial', 'Discontinued'];
const DEFAULT_PACKING_TYPE_OPTIONS = ['No', 'Box', 'Wooden Box', 'Pallet', 'Bag', 'Corrugated Box'];
const YES_NO_OPTIONS = [
  { value: 'No', label: 'No' },
  { value: 'Yes', label: 'Yes' },
];

function formatUomLabel(code: string): string {
  const key = code.trim().toUpperCase();
  return UOM_LABELS[key] || (key ? `[${key}] ${key}` : '');
}

function formatBomQty(raw: string): string {
  const num = Number(raw);
  return Number.isFinite(num) ? num.toFixed(3) : raw;
}

function parentRootForSection(section: ItemMasterSection): string {
  switch (section) {
    case 'FINISH_GOODS': return 'Finish Goods';
    case 'RAW_MATERIAL': return 'Raw Material';
    case 'CONSUMABLE': return 'Consumable';
    case 'SEMI_FINISH': return 'Semi Finish';
    case 'PACKING_MATERIAL': return 'Packing Material';
    case 'MACHINE': return 'Machineries';
    case 'GAUGE': return 'Gauges & Instruments';
    default: return '';
  }
}

interface ItemInventoryModalProps {
  open: boolean;
  section: ItemRecord['itemType'];
  defaultEnquiryStatus?: 'EXISTING' | 'NEW_ENQUIRY';
  editing: ItemRecord | null;
  onClose: () => void;
}

export const ItemInventoryModal: React.FC<ItemInventoryModalProps> = ({
  open,
  section,
  defaultEnquiryStatus = 'EXISTING',
  editing,
  onClose,
}) => {
  const { items, configMasters, parties, saveRecord, notify, requestPurchaseIndentForItem } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [raiseIndentAfterSave, setRaiseIndentAfterSave] = useState(false);
  const [indentQty, setIndentQty] = useState('10');

  const [itemCode, setItemCode] = useState('');
  const [itemName, setItemName] = useState('');
  const [attachedGroups, setAttachedGroups] = useState<string[]>([]);
  const [groupPick, setGroupPick] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [materialGrade, setMaterialGrade] = useState('');
  const [category, setCategory] = useState('');
  const [uom, setUom] = useState('NOS');
  const [hsnCode, setHsnCode] = useState('');
  const [gstPercent, setGstPercent] = useState('0');
  const [price, setPrice] = useState('0');
  const [weightKg, setWeightKg] = useState('0');
  const [minStockQty, setMinStockQty] = useState('0');
  const [stockQty, setStockQty] = useState('0');
  const [mfgStatus, setMfgStatus] = useState('Regular');
  const [makeBrand, setMakeBrand] = useState('');
  const [packingType, setPackingType] = useState('No');
  const [enquiryStatus, setEnquiryStatus] = useState<'EXISTING' | 'NEW_ENQUIRY'>('EXISTING');
  const [remark, setRemark] = useState('');
  const [imageThumb, setImageThumb] = useState('');
  const [imageInfo, setImageInfo] = useState('');

  // BOM & Valve Engineering Metadata (supports PRODUCT_GROUP, FINISH_GOODS & SEMI_FINISH multi-level BOM)
  const [valveType, setValveType] = useState('');
  const [valveSize, setValveSize] = useState('15MM');
  const [pressureClass, setPressureClass] = useState('800#');
  const [endConnection, setEndConnection] = useState('SW (Socket Weld)');
  const [rmWeightKgPerPc, setRmWeightKgPerPc] = useState('');
  const [routingDays, setRoutingDays] = useState('');
  const [routingSteps, setRoutingSteps] = useState<ValveRoutingStep[]>([]);

  const [bomLines, setBomLines] = useState<BomLineItem[]>([]);
  const [bomPickItem, setBomPickItem] = useState('');
  const [bomPickQty, setBomPickQty] = useState('1');
  const [editingBomIdx, setEditingBomIdx] = useState<number | null>(null);
  const [editingBomItemName, setEditingBomItemName] = useState('');
  const [editingBomQty, setEditingBomQty] = useState('1');
  const [policy, setPolicy] = useState<ItemPolicyMeta>(() => defaultPolicyForItemType(section));

  // Stacked inline modals (no context loss)
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const quickAddCallbackRef = useRef<((val: string, meta?: { gstPercent?: number }) => void) | null>(null);
  const [editingKitGroup, setEditingKitGroup] = useState<string | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const itemSessionKey = open ? `item_inventory:${section}:${editing?.id || 'new'}` : '';

  const hsnList = useMemo(() => configMasters.filter((c) => c.masterType === 'HSN'), [configMasters]);
  const gradeList = useMemo(() => configMasters.filter((c) => c.masterType === 'MATERIAL_GRADE'), [configMasters]);
  const categoryList = useMemo(() => {
    const allCats = configMasters.filter((c) => c.masterType === 'ITEM_CATEGORY');
    const root = parentRootForSection(section);
    const matching = allCats.filter(
      (c) => c.parentGroup.toLowerCase() === root.toLowerCase() || c.name.toLowerCase() === root.toLowerCase()
    );
    return matching.length > 0 ? matching : allCats;
  }, [configMasters, section]);

  const uomOptions = useMemo(() => {
    const cloud = configMasters.filter((c) => c.masterType === 'UOM').map((c) => c.name);
    return Array.from(new Set([...DEFAULT_UOM_OPTIONS, ...cloud, ...(uom ? [uom] : [])]));
  }, [configMasters, uom]);

  const mfgStatusOptions = useMemo(() => {
    const cloud = configMasters.filter((c) => c.masterType === 'MFG_STATUS').map((c) => c.name);
    return Array.from(new Set([...DEFAULT_MFG_STATUS_OPTIONS, ...cloud, ...(mfgStatus ? [mfgStatus] : [])]));
  }, [configMasters, mfgStatus]);

  const packingTypeOptions = useMemo(() => {
    const cloud = configMasters.filter((c) => c.masterType === 'PACKING_TYPE').map((c) => c.name);
    return Array.from(new Set([...DEFAULT_PACKING_TYPE_OPTIONS, ...cloud, ...(packingType ? [packingType] : [])]));
  }, [configMasters, packingType]);

  const productGroups = useMemo(
    () => items.filter((i) => i.itemType === 'PRODUCT_GROUP'),
    [items]
  );
  const customerList = useMemo(
    () => parties.filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'LEAD'),
    [parties]
  );
  const bomSelectableItems = useMemo(
    () => items.filter((i) => i.itemType !== 'PRODUCT_GROUP' && (section !== 'FINISH_GOODS' || i.itemType !== 'FINISH_GOODS')),
    [items, section]
  );

  const resetCleanItemForm = useCallback(() => {
    const engMeta = parseEngMeta(editing?.bomSummary);
    const defShort = Math.max(0, (editing?.minStockQty ?? 0) - (editing?.stockQty ?? 0));
    const init = {
      itemCode: editing?.itemCode || '',
      itemName: editing?.itemName || '',
      attachedGroups: parseGroupNames(editing?.groupName),
      customerName: editing?.customerName || '',
      materialGrade: editing?.materialGrade || '',
      category: editing?.category || '',
      uom: editing?.uom || (section === 'RAW_MATERIAL' ? 'KGS' : section === 'PRODUCT_GROUP' ? 'SET' : 'NOS'),
      hsnCode: editing?.hsnCode || '',
      gstPercent: String(editing?.gstPercent ?? (section === 'FINISH_GOODS' || section === 'RAW_MATERIAL' ? 18 : 0)),
      price: String(editing?.price ?? 0),
      weightKg: String(editing?.weightKg ?? 0),
      minStockQty: String(editing?.minStockQty ?? 0),
      stockQty: String(editing?.stockQty ?? 0),
      mfgStatus: editing?.mfgStatus ?? (section === 'FINISH_GOODS' || section === 'SEMI_FINISH' ? 'Regular' : ''),
      makeBrand: editing?.makeBrand || '',
      packingType: editing?.packingType || 'No',
      enquiryStatus: editing?.enquiryStatus || defaultEnquiryStatus,
      remark: editing?.remark || '',
      imageThumb: editing?.imageThumb || '',
      valveType: engMeta.valveType || '',
      valveSize: engMeta.size || '15MM',
      pressureClass: engMeta.pressureClass || '800#',
      endConnection: engMeta.endConnection || 'SW (Socket Weld)',
      rmWeightKgPerPc: engMeta.rmWeightKgPerPc > 0 ? String(engMeta.rmWeightKgPerPc) : '',
      routingDays: engMeta.totalRoutingDays > 0 ? String(engMeta.totalRoutingDays) : '',
      routingSteps: engMeta.routingSteps || [],
      bomLines: parseBomLines(editing?.bomSummary),
    };
    setEditingBomIdx(null);
    setEditingBomItemName('');
    setGroupPick('');
    setItemCode(init.itemCode);
    setItemName(init.itemName);
    setAttachedGroups(init.attachedGroups);
    setCustomerName(init.customerName);
    setMaterialGrade(init.materialGrade);
    setCategory(init.category);
    setUom(init.uom);
    setHsnCode(init.hsnCode);
    setGstPercent(init.gstPercent);
    setPrice(init.price);
    setWeightKg(init.weightKg);
    setMinStockQty(init.minStockQty);
    setStockQty(init.stockQty);
    setMfgStatus(init.mfgStatus);
    setMakeBrand(init.makeBrand);
    setPackingType(init.packingType);
    setEnquiryStatus(init.enquiryStatus);
    setRemark(init.remark);
    setImageThumb(init.imageThumb);
    setImageInfo(init.imageThumb ? 'Cloud thumbnail attached' : '');
    setValveType(init.valveType);
    setValveSize(init.valveSize);
    setPressureClass(init.pressureClass);
    setEndConnection(init.endConnection);
    setRmWeightKgPerPc(init.rmWeightKgPerPc);
    setRoutingDays(init.routingDays);
    setRoutingSteps(init.routingSteps);
    setBomLines(init.bomLines);
    setBomPickItem('');
    setBomPickQty('1');
    setRaiseIndentAfterSave(false);
    setIndentQty(String(defShort > 0 ? defShort : 10));
    setPolicy(editing ? parseItemPolicyMeta(editing) : defaultPolicyForItemType(section));
    setDraftRestoredAt(null);
    baselineRef.current = JSON.stringify(init);
  }, [editing, section, defaultEnquiryStatus]);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === itemSessionKey) return;
    initSessionRef.current = itemSessionKey;
    setFormError(null);
    setQuickAddTarget(null);
    setEditingKitGroup(null);
    resetCleanItemForm();
    const stored = loadLocalDraft<Record<string, unknown>>(itemSessionKey);
    if (stored?.data) {
      const d = stored.data;
      if (typeof d.itemCode === 'string') setItemCode(d.itemCode);
      if (typeof d.itemName === 'string') setItemName(d.itemName);
      if (Array.isArray(d.attachedGroups)) setAttachedGroups(d.attachedGroups as string[]);
      if (typeof d.customerName === 'string') setCustomerName(d.customerName);
      if (typeof d.materialGrade === 'string') setMaterialGrade(d.materialGrade);
      if (typeof d.category === 'string') setCategory(d.category);
      if (typeof d.uom === 'string') setUom(d.uom);
      if (typeof d.hsnCode === 'string') setHsnCode(d.hsnCode);
      if (typeof d.gstPercent === 'string') setGstPercent(d.gstPercent);
      if (typeof d.price === 'string') setPrice(d.price);
      if (typeof d.weightKg === 'string') setWeightKg(d.weightKg);
      if (typeof d.minStockQty === 'string') setMinStockQty(d.minStockQty);
      if (typeof d.stockQty === 'string') setStockQty(d.stockQty);
      if (typeof d.mfgStatus === 'string') setMfgStatus(d.mfgStatus);
      if (typeof d.makeBrand === 'string') setMakeBrand(d.makeBrand);
      if (typeof d.packingType === 'string') setPackingType(d.packingType);
      if (d.enquiryStatus === 'EXISTING' || d.enquiryStatus === 'NEW_ENQUIRY') setEnquiryStatus(d.enquiryStatus);
      if (typeof d.remark === 'string') setRemark(d.remark);
      if (typeof d.imageThumb === 'string') setImageThumb(d.imageThumb);
      if (typeof d.valveType === 'string') setValveType(d.valveType);
      if (typeof d.valveSize === 'string') setValveSize(d.valveSize);
      if (typeof d.pressureClass === 'string') setPressureClass(d.pressureClass);
      if (typeof d.endConnection === 'string') setEndConnection(d.endConnection);
      if (typeof d.rmWeightKgPerPc === 'string') setRmWeightKgPerPc(d.rmWeightKgPerPc);
      if (typeof d.routingDays === 'string') setRoutingDays(d.routingDays);
      if (Array.isArray(d.routingSteps)) setRoutingSteps(d.routingSteps as ValveRoutingStep[]);
      if (Array.isArray(d.bomLines)) setBomLines(d.bomLines as BomLineItem[]);
      setDraftRestoredAt(stored.updatedAt);
    }
  }, [open, itemSessionKey, resetCleanItemForm]);

  const itemSnapshot = useMemo(
    () => ({
      itemCode, itemName, attachedGroups, customerName, materialGrade, category, uom,
      hsnCode, gstPercent, price, weightKg, minStockQty, stockQty, mfgStatus, makeBrand,
      packingType, enquiryStatus, remark, imageThumb, valveType, valveSize, pressureClass,
      endConnection, rmWeightKgPerPc, routingDays, routingSteps, bomLines,
    }),
    [
      itemCode, itemName, attachedGroups, customerName, materialGrade, category, uom,
      hsnCode, gstPercent, price, weightKg, minStockQty, stockQty, mfgStatus, makeBrand,
      packingType, enquiryStatus, remark, imageThumb, valveType, valveSize, pressureClass,
      endConnection, rmWeightKgPerPc, routingDays, routingSteps, bomLines,
    ]
  );

  useDraftAutoSave({
    open,
    draftKey: itemSessionKey,
    sessionKey: itemSessionKey,
    snapshot: itemSnapshot,
    baselineRef,
  });

  const openQuickAdd = (
    target: QuickAddTarget,
    onCreated: (val: string, meta?: { gstPercent?: number }) => void
  ) => {
    quickAddCallbackRef.current = onCreated;
    setQuickAddTarget(target);
  };

  const handleHsnSelect = (code: string) => {
    setHsnCode(code);
    const norm = code.trim().toLowerCase();
    const match = hsnList.find(
      (h) => h.code.trim().toLowerCase() === norm || h.name.trim().toLowerCase() === norm
    );
    if (match && Number.isFinite(match.numericA)) {
      setGstPercent(String(match.numericA));
    }
  };

  const handleImagePick = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      setFormError(null);
      const { dataUrl, approxKb } = await compressImageToThumbnail(file);
      setImageThumb(dataUrl);
      setImageInfo(`Compressed thumbnail (~${approxKb} KB) ready for cloud sync`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Image compression failed.';
      setFormError(msg);
      notify(msg, 'error');
    }
  };

  const addAttachedGroup = (nameToAdd = groupPick) => {
    const clean = nameToAdd.trim();
    if (!clean) {
      setFormError('Select or create a Product Group to attach.');
      return;
    }
    setFormError(null);
    setAttachedGroups((prev) => {
      if (prev.some((g) => g.toLowerCase() === clean.toLowerCase())) return prev;
      return [...prev, clean];
    });
    setGroupPick('');
  };

  const addBomRow = () => {
    const name = bomPickItem.trim();
    const qtyNum = Number(bomPickQty);
    if (!name) {
      setFormError('Select an Item Name to add to the BOM table.');
      return;
    }
    if (!Number.isFinite(qtyNum) || qtyNum <= 0) {
      setFormError('Enter a valid positive Qty for the BOM line item.');
      return;
    }
    setFormError(null);
    setBomLines((prev) => {
      const idx = prev.findIndex((r) => r.itemName.toLowerCase() === name.toLowerCase());
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = { itemName: name, qty: String(qtyNum) };
        return next;
      }
      return [...prev, { itemName: name, qty: String(qtyNum) }];
    });
    setBomPickItem('');
    setBomPickQty('1');
  };

  const commitBomRowEdit = (idx: number) => {
    const cleanName = editingBomItemName.trim();
    const q = Number(editingBomQty);
    if (!cleanName) {
      setFormError('Item Name cannot be empty.');
      return;
    }
    if (!Number.isFinite(q) || q <= 0) {
      setFormError('Enter a valid positive Qty.');
      return;
    }
    setFormError(null);
    setBomLines((prev) =>
      prev.map((r, i) => (i === idx ? { itemName: cleanName, qty: String(q) } : r))
    );
    setEditingBomIdx(null);
    setEditingBomItemName('');
  };

  const titleLabel: Record<ItemRecord['itemType'], string> = {
    FINISH_GOODS: 'Finish Goods',
    PRODUCT_GROUP: 'Product Group',
    RAW_MATERIAL: 'Raw Material',
    CONSUMABLE: 'Consumable',
    SEMI_FINISH: 'Semi Finish',
    PACKING_MATERIAL: 'Packing Material',
  };

  const isEditingExisting = Boolean(editing?.id);

  const liveItemValidation = useMemo(() => {
    return validateAndNormalizeItem({
      raw: {
        itemType: editing?.itemType || section,
        itemCode,
        itemName,
        category: section === 'PRODUCT_GROUP' ? 'Product Group' : category,
        groupName: section === 'FINISH_GOODS' ? serializeGroupNames(attachedGroups) : '',
        materialGrade,
        uom,
        hsnCode,
        gstPercent: 0,
        price: 0,
        weightKg: 0,
        minStockQty: 0,
        stockQty: editing?.stockQty ?? 0,
        wipQty: editing?.wipQty ?? 0,
        demandQty: editing?.demandQty ?? 0,
        poQty: editing?.poQty ?? 0,
        pendingQcQty: editing?.pendingQcQty ?? 0,
        mfgStatus,
        makeBrand,
        packingType,
        customerName,
        enquiryStatus: section === 'FINISH_GOODS' ? enquiryStatus : 'EXISTING',
        imageThumb,
        bomSummary: serializeBomLines(bomLines),
        remark,
      },
      editingId: editing?.id || null,
      existingItems: items,
      gstPercentText: gstPercent,
      priceText: price,
      weightKgText: weightKg,
      minStockQtyText: minStockQty,
      stockQtyText: isEditingExisting ? undefined : stockQty,
      lockStockOnEdit: true,
    });
  }, [
    editing, section, itemCode, itemName, category, attachedGroups, materialGrade, uom,
    hsnCode, gstPercent, price, weightKg, minStockQty, stockQty, mfgStatus, makeBrand,
    packingType, customerName, enquiryStatus, imageThumb, bomLines, remark, items, isEditingExisting,
  ]);

  const handleSave = async () => {
    if (saving) return;
    if (!liveItemValidation.isValid) {
      const msg = liveItemValidation.hardErrors.join(' ');
      setFormError(msg);
      notify(liveItemValidation.hardErrors[0], 'error');
      return;
    }

    const norm = liveItemValidation.normalized;
    // If the user picked a group in the selector and forgot to hit +, include it cleanly
    const finalGroups =
      section === 'FINISH_GOODS'
        ? groupPick.trim() && !attachedGroups.some((g) => g.toLowerCase() === groupPick.trim().toLowerCase())
          ? [...attachedGroups, groupPick.trim()]
          : attachedGroups
        : attachedGroups;

    // Auto-commit any active inline BOM edit or pending picked sub-item so nothing is lost on Save
    let finalBomLines = bomLines.map((row, idx) => {
      if (idx === editingBomIdx) {
        const cleanEditName = editingBomItemName.trim() || row.itemName;
        const editQtyNum = Number(editingBomQty);
        return {
          itemName: cleanEditName,
          qty: Number.isFinite(editQtyNum) && editQtyNum > 0 ? String(editQtyNum) : row.qty,
        };
      }
      return row;
    });
    const supportsBom = section === 'PRODUCT_GROUP' || section === 'FINISH_GOODS' || section === 'SEMI_FINISH';
    if (supportsBom && bomPickItem.trim()) {
      const pendingName = bomPickItem.trim();
      const pendingQtyNum = Number(bomPickQty);
      const safeQty = Number.isFinite(pendingQtyNum) && pendingQtyNum > 0 ? String(pendingQtyNum) : '1';
      const existingIdx = finalBomLines.findIndex(
        (r) => r.itemName.toLowerCase() === pendingName.toLowerCase()
      );
      if (existingIdx >= 0) {
        finalBomLines = finalBomLines.map((r, i) =>
          i === existingIdx ? { itemName: pendingName, qty: safeQty } : r
        );
      } else {
        finalBomLines = [...finalBomLines, { itemName: pendingName, qty: safeQty }];
      }
    }

    let parsedRmWeight = 0;
    let parsedRoutingDays = 0;
    if (section === 'FINISH_GOODS' || section === 'SEMI_FINISH') {
      if (rmWeightKgPerPc.trim()) {
        const v = Number(rmWeightKgPerPc.trim());
        if (!Number.isFinite(v) || v < 0) {
          setFormError('RM Weight / Pc must be a valid non-negative number.');
          return;
        }
        parsedRmWeight = v;
      }
      if (routingDays.trim()) {
        const v = Number(routingDays.trim());
        if (!Number.isFinite(v) || v < 0) {
          setFormError('Total Routing Days must be a valid non-negative number.');
          return;
        }
        parsedRoutingDays = v;
      }
    }

    const builtMeta =
      section === 'FINISH_GOODS' || section === 'SEMI_FINISH'
        ? {
            valveType: valveType.trim(),
            size: valveType.trim() ? valveSize.trim() : '',
            pressureClass: valveType.trim() ? pressureClass.trim() : '',
            endConnection: valveType.trim() ? endConnection.trim() : '',
            rmWeightKgPerPc: parsedRmWeight,
            totalRoutingDays:
              parsedRoutingDays || routingSteps.reduce((acc, s) => acc + s.days, 0),
            routingSteps,
          }
        : null;

    const cleanName = norm.itemName;
    const cleanCode = norm.itemCode;

    const baseBomSummary = supportsBom
      ? serializeBomWithMeta(finalBomLines, builtMeta)
      : (editing?.bomSummary || '');

    setFormError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.ITEMS,
        editing?.id || null,
        {
          ...norm,
          groupName: section === 'FINISH_GOODS' ? serializeGroupNames(finalGroups) : '',
          imageThumb: section === 'FINISH_GOODS' || section === 'SEMI_FINISH' ? imageThumb : '',
          bomSummary: mergeItemPolicyMeta(baseBomSummary, policy),
        },
        `Item Master (${titleLabel[section]})`,
        cleanName
      );
      if (raiseIndentAfterSave) {
        const reqQty = Number(indentQty);
        requestPurchaseIndentForItem(
          {
            id: editing?.id || '',
            itemType: editing?.itemType || section,
            itemCode: cleanCode,
            itemName: cleanName,
            category: category.trim(),
            groupName: serializeGroupNames(finalGroups),
            customerName: customerName.trim(),
            enquiryStatus,
            materialGrade: materialGrade.trim(),
            uom: uom.trim() || 'NOS',
            hsnCode: hsnCode.trim(),
            gstPercent: Number(gstPercent) || 0,
            price: Number(price) || 0,
            weightKg: Number(weightKg) || 0,
            minStockQty: Number(minStockQty) || 0,
            stockQty: Number(stockQty) || 0,
            wipQty: editing?.wipQty ?? 0,
            demandQty: editing?.demandQty ?? 0,
            poQty: editing?.poQty ?? 0,
            pendingQcQty: editing?.pendingQcQty ?? 0,
            mfgStatus: mfgStatus.trim(),
            makeBrand: makeBrand.trim(),
            packingType: packingType.trim() || 'No',
            bomSummary: serializeBomLines(finalBomLines),
            imageThumb,
            remark: remark.trim(),
            memberUids: editing?.memberUids ?? [],
            createdBy: editing?.createdBy ?? '',
          },
          Number.isFinite(reqQty) && reqQty > 0 ? reqQty : 10,
          'Item Master'
        );
      }
      clearLocalDraft(itemSessionKey);
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save item.');
    } finally {
      setSaving(false);
    }
  };

  const renderBomTable = (emptyMessage: string) => (
    <div className="rounded-md border border-[var(--gvpl-border)] overflow-visible">
      <table className="w-full text-xs">
        <thead className="bg-slate-800 text-white">
          <tr>
            <th className="px-3 py-2 text-left w-10 rounded-tl-md">#</th>
            <th className="px-3 py-2 text-left">Item Name</th>
            <th className="px-3 py-2 text-right w-28">Qty.</th>
            <th className="px-3 py-2 text-center w-24 rounded-tr-md">Action</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--gvpl-border)]">
          {bomLines.length === 0 ? (
            <tr>
              <td colSpan={4} className="px-3 py-5 text-center text-[var(--gvpl-text-meta)]">
                {emptyMessage}
              </td>
            </tr>
          ) : (
            bomLines.map((row, idx) => (
              <tr key={`${row.itemName}-${idx}`} className="bg-[var(--gvpl-card)]">
                <td className="px-3 py-2 font-mono">{idx + 1}</td>
                <td className="px-3 py-2 font-medium">
                  {editingBomIdx === idx ? (
                    <SearchableSelect
                      value={editingBomItemName}
                      options={bomSelectableItems.map((it) => ({
                        value: it.itemName,
                        label: it.itemName,
                        sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
                        badge: it.uom || 'NOS',
                      }))}
                      onChange={setEditingBomItemName}
                      placeholder="Select or add component..."
                      allowCustom
                      addNewLabel="+ Create New Sub-Item"
                      onAddNew={(q) =>
                        openQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'SEMI_FINISH' }, (created) =>
                          setEditingBomItemName(created)
                        )
                      }
                    />
                  ) : (
                    row.itemName
                  )}
                </td>
                <td className="px-3 py-2 text-right font-mono">
                  {editingBomIdx === idx ? (
                    <input
                      type="number"
                      step="any"
                      value={editingBomQty}
                      onChange={(e) => setEditingBomQty(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') commitBomRowEdit(idx);
                        if (e.key === 'Escape') setEditingBomIdx(null);
                      }}
                      className="w-24 px-2 py-1.5 text-right text-xs rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-bg)]"
                    />
                  ) : (
                    formatBomQty(row.qty)
                  )}
                </td>
                <td className="px-3 py-2 text-center">
                  <div className="inline-flex items-center gap-1">
                    {editingBomIdx === idx ? (
                      <>
                        <button
                          type="button"
                          onClick={() => commitBomRowEdit(idx)}
                          className="p-1.5 rounded bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                          title="Save BOM Row"
                        >
                          <Check className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() => setEditingBomIdx(null)}
                          className="p-1.5 rounded bg-slate-500/15 text-slate-500 hover:bg-slate-500/25"
                          title="Cancel"
                        >
                          <X className="w-3.5 h-3.5" />
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        onClick={() => {
                          setEditingBomIdx(idx);
                          setEditingBomItemName(row.itemName);
                          setEditingBomQty(row.qty);
                        }}
                        className="p-1.5 rounded bg-amber-500/15 text-amber-600 hover:bg-amber-500/25"
                        title="Edit Item & Qty"
                      >
                        <Edit2 className="w-3.5 h-3.5" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => {
                        if (editingBomIdx === idx) setEditingBomIdx(null);
                        setBomLines((prev) => prev.filter((_, i) => i !== idx));
                      }}
                      className="p-1.5 rounded bg-rose-500/15 text-rose-600 hover:bg-rose-500/25"
                      title="Remove BOM item"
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
  );

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        disableEscape={Boolean(quickAddTarget || editingKitGroup)}
        title={`${editing ? 'Update' : 'Add'} ${titleLabel[section]}`}
        maxWidthClass="max-w-3xl"
        footer={
          <>
            <button
              type="button"
              disabled={saving}
              onClick={onClose}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Close
            </button>
            <SaveActionButton saving={saving} label={editing ? 'Update' : 'Save'} onClick={handleSave} />
          </>
        }
      >
        <DraftRestoredBanner
          restoredAt={draftRestoredAt}
          onDiscard={() => {
            clearLocalDraft(itemSessionKey);
            resetCleanItemForm();
          }}
        />
        <InlineFormError message={formError} />
        {!formError && liveItemValidation.softWarnings.length > 0 && (
          <div className="mb-3 px-3 py-2 rounded-md border border-amber-400/50 bg-amber-50 dark:bg-amber-950/30 text-[11px] text-amber-800 dark:text-amber-200">
            <b>Optional blanks:</b> {liveItemValidation.softWarnings.join(' • ')}
          </div>
        )}

        {section === 'PRODUCT_GROUP' ? (
          <div className="space-y-4">
            <Field
              label="Group Name *"
              value={itemName}
              onChange={setItemName}
              placeholder="e.g. 15MM RB GATE VALVE 800# A-105 SOCKET WELD"
            />

            <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
              <div className="sm:col-span-7">
                <SearchableSelect
                  label="Item Name *"
                  value={bomPickItem}
                  options={bomSelectableItems.map((it) => ({
                    value: it.itemName,
                    label: it.itemName,
                    sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
                    badge: it.uom || 'NOS',
                  }))}
                  onChange={setBomPickItem}
                  placeholder="Search & select BOM component..."
                  searchPlaceholder="Search component name, code, grade..."
                  allowCustom
                  addNewLabel="+ Create New Component Item"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'SEMI_FINISH' }, (created) =>
                      setBomPickItem(created)
                    )
                  }
                />
              </div>
              <div className="sm:col-span-3">
                <Field label="Qty *" value={bomPickQty} onChange={setBomPickQty} type="number" placeholder="Qty" />
              </div>
              <div className="sm:col-span-2">
                <button
                  type="button"
                  onClick={addBomRow}
                  className="w-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                >
                  <Plus className="w-3.5 h-3.5" /> Add
                </button>
              </div>
            </div>

            {renderBomTable('No data available in table — select items above and click + Add.')}
          </div>
        ) : (
          <div className="space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Field label="Item Code" value={itemCode} onChange={setItemCode} mono placeholder="Item Code" />
              <Field label="Item Name *" value={itemName} onChange={setItemName} placeholder="Item Name" />
            </div>

            {section === 'FINISH_GOODS' && (
              <div className="p-3 rounded-lg border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)]/35 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="text-xs font-bold text-[var(--gvpl-accent)]">
                    GVPL Industrial Valve Engineering Catalog & Auto-BOM (34 Types)
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      const chosen = valveType || GVPL_VALVE_TYPES[0].label;
                      const tpl = buildValveTemplate(chosen, valveSize, pressureClass, endConnection, materialGrade);
                      setValveType(tpl.meta.valveType);
                      if (!itemCode.trim()) setItemCode(tpl.suggestedCode);
                      if (!itemName.trim()) setItemName(tpl.suggestedName);
                      setCategory(tpl.categoryName);
                      if (!hsnCode.trim()) setHsnCode(tpl.hsnCode);
                      setWeightKg(String(tpl.estimatedWeightKg));
                      setRmWeightKgPerPc(String(tpl.rmWeightKgPerPc));
                      setRoutingDays(String(tpl.meta.totalRoutingDays));
                      setRoutingSteps(tpl.meta.routingSteps);
                      setBomLines(tpl.bomLines);
                      notify(`Loaded ${tpl.meta.valveType} (${tpl.bomLines.length} BOM parts, ${tpl.meta.totalRoutingDays}d routing)`, 'success');
                    }}
                    className="px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-90"
                  >
                    Load Valve BOM & Routing
                  </button>
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-5 gap-2">
                  <div className="col-span-2">
                    <SearchableSelect
                      label="Valve Type"
                      value={valveType}
                      options={GVPL_VALVE_TYPES.map((v) => ({
                        value: v.label,
                        label: v.label,
                        sublabel: v.categoryName,
                        badge: v.family,
                      }))}
                      onChange={setValveType}
                      placeholder="FB Ball, Gate, Y-Globe, Knife Gate, Strainer..."
                    />
                  </div>
                  <SelectField
                    label="Size"
                    value={valveSize}
                    onChange={setValveSize}
                    options={VALVE_SIZES.map((s) => ({ value: s, label: s }))}
                  />
                  <SelectField
                    label="Class"
                    value={pressureClass}
                    onChange={setPressureClass}
                    options={PRESSURE_CLASSES.map((c) => ({ value: c, label: c }))}
                  />
                  <SelectField
                    label="End Conn."
                    value={endConnection}
                    onChange={setEndConnection}
                    options={END_CONNECTIONS.map((e) => ({ value: e, label: e }))}
                  />
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                  <Field
                    label="Raw Bar Wt (Kg/Pc)"
                    value={rmWeightKgPerPc}
                    onChange={setRmWeightKgPerPc}
                    type="number"
                    placeholder="Auto from template"
                  />
                  <Field
                    label="Std Routing (Days)"
                    value={routingDays}
                    onChange={setRoutingDays}
                    type="number"
                    placeholder="e.g. 12.5"
                  />
                  <div className="col-span-2 text-[11px] text-[var(--gvpl-text-sec)] flex items-end pb-1">
                    {routingSteps.length > 0
                      ? `Routing (${routingSteps.length} stages): ${routingSteps
                          .map((s) => `${s.stage} (${s.days}d${s.outsourced ? ' JW' : ''})`)
                          .join(' -> ')}`
                      : 'Select valve specs and click "Load Valve BOM & Routing" to auto-fill components & cycle days.'}
                  </div>
                </div>
              </div>
            )}

            {section === 'FINISH_GOODS' && (
              <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
                <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                  <div className="sm:col-span-7">
                    <SearchableSelect
                      label="Product Groups / Sub-Assemblies"
                      value={groupPick}
                      options={productGroups.map((g) => {
                        const cnt = parseBomLines(g.bomSummary).length;
                        return {
                          value: g.itemName,
                          label: g.itemName,
                          badge: `${cnt} items`,
                        };
                      })}
                      onChange={setGroupPick}
                      placeholder="Select Product Group to attach..."
                      allowCustom
                      addNewLabel="+ Create New Product Group"
                      onAddNew={(q) =>
                        openQuickAdd({ type: 'PRODUCT_GROUP', initialQuery: q }, (created) => {
                          addAttachedGroup(created);
                        })
                      }
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <button
                      type="button"
                      onClick={() => addAttachedGroup()}
                      className="w-full inline-flex items-center justify-center gap-1 px-2.5 py-2 text-xs font-semibold rounded-md bg-emerald-600 text-white hover:bg-emerald-700"
                    >
                      <Plus className="w-3.5 h-3.5" /> Attach
                    </button>
                  </div>
                  <div className="sm:col-span-3">
                    <SelectField
                      label="Tab Type"
                      value={enquiryStatus}
                      onChange={(v) => setEnquiryStatus(v === 'NEW_ENQUIRY' ? 'NEW_ENQUIRY' : 'EXISTING')}
                      options={[
                        { value: 'EXISTING', label: 'Existing' },
                        { value: 'NEW_ENQUIRY', label: 'New Enquiry' },
                      ]}
                    />
                  </div>
                </div>

                {attachedGroups.length > 0 && (
                  <div className="flex flex-wrap gap-1.5">
                    {attachedGroups.map((grpName) => {
                      const grpObj = productGroups.find((g) => g.itemName.toLowerCase() === grpName.toLowerCase());
                      const partCnt = grpObj ? parseBomLines(grpObj.bomSummary).length : 0;
                      return (
                        <div
                          key={grpName}
                          className="inline-flex items-center gap-1.5 pl-2.5 pr-1.5 py-1 rounded-md border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] text-xs font-semibold text-[var(--gvpl-text)]"
                        >
                          <span>{grpName}</span>
                          <span className="px-1.5 py-0.2 text-[10px] font-mono rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                            {partCnt}
                          </span>
                          <button
                            type="button"
                            onClick={() => setEditingKitGroup(grpName)}
                            title="Inspect or Edit sub-items inside this Group"
                            className="p-1 rounded hover:bg-[var(--gvpl-accent)]/20 text-[var(--gvpl-accent)]"
                          >
                            <Layers className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() =>
                              setAttachedGroups((prev) => prev.filter((x) => x.toLowerCase() !== grpName.toLowerCase()))
                            }
                            title="Remove Product Group"
                            className="p-1 rounded hover:bg-rose-500/20 text-rose-600"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}

                <div className="border-t border-[var(--gvpl-border)] pt-3 space-y-2.5">
                  <div className="text-[11px] font-semibold uppercase tracking-wide text-[var(--gvpl-text-sec)]">
                    Direct Valve Sub-Items / BOM Parts (Optional alongside Groups)
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                    <div className="sm:col-span-7">
                      <SearchableSelect
                        label="Sub-Item Name"
                        value={bomPickItem}
                        options={bomSelectableItems.map((it) => ({
                          value: it.itemName,
                          label: it.itemName,
                          sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
                          badge: it.uom || 'NOS',
                        }))}
                        onChange={setBomPickItem}
                        placeholder="Search Semi-Finish / RM / Consumable / Packing..."
                        allowCustom
                        addNewLabel="+ Create New Sub-Item"
                        onAddNew={(q) =>
                          openQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'SEMI_FINISH' }, (created) =>
                            setBomPickItem(created)
                          )
                        }
                      />
                    </div>
                    <div className="sm:col-span-3">
                      <Field label="Qty" value={bomPickQty} onChange={setBomPickQty} type="number" placeholder="1" />
                    </div>
                    <div className="sm:col-span-2">
                      <button
                        type="button"
                        onClick={addBomRow}
                        className="w-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                      >
                        <Plus className="w-3.5 h-3.5" /> Add
                      </button>
                    </div>
                  </div>
                  {renderBomTable('No direct sub-items added yet — attach Groups above or add individual items here.')}

                  {(() => {
                    const groupPartTotal = attachedGroups.reduce((acc, grpName) => {
                      const grpObj = productGroups.find((g) => g.itemName.toLowerCase() === grpName.toLowerCase());
                      return acc + (grpObj ? parseBomLines(grpObj.bomSummary).length : 0);
                    }, 0);
                    const combinedTotal = groupPartTotal + bomLines.length;
                    return (
                      <div className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 rounded-md border border-emerald-500/30 bg-emerald-500/10 text-[11px]">
                        <span className="font-semibold text-emerald-700 dark:text-emerald-300">
                          Complete Valve Assembly BOM
                        </span>
                        <span className="font-mono text-[var(--gvpl-text)]">
                          {attachedGroups.length} Product Group{attachedGroups.length === 1 ? '' : 's'} ({groupPartTotal} kit parts) + {bomLines.length} Direct Sub-Item{bomLines.length === 1 ? '' : 's'} = <strong>{combinedTotal} Total Parts</strong>
                        </span>
                      </div>
                    );
                  })()}
                </div>
              </div>
            )}

            {section === 'SEMI_FINISH' && (
              <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2.5">
                <div className="text-xs font-bold text-[var(--gvpl-text)]">
                  Multi-Level Sub-BOM & Machining Cycle (Raw Round Bar / Forging Input)
                </div>
                <div className="grid grid-cols-2 gap-2.5">
                  <Field label="Raw Material Wt (Kg/Pc)" value={rmWeightKgPerPc} onChange={setRmWeightKgPerPc} type="number" />
                  <Field label="Machining Cycle (Days)" value={routingDays} onChange={setRoutingDays} type="number" />
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                  <div className="sm:col-span-7">
                    <SearchableSelect
                      label="Raw Material / Sub-Component"
                      value={bomPickItem}
                      options={bomSelectableItems.map((it) => ({
                        value: it.itemName,
                        label: it.itemName,
                        sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
                        badge: it.uom || 'KGS',
                      }))}
                      onChange={setBomPickItem}
                      placeholder="Link Raw Bar / Forging / Sub-component..."
                      allowCustom
                      addNewLabel="+ Create Raw Material"
                      onAddNew={(q) =>
                        openQuickAdd({ type: 'SUB_ITEM', initialQuery: q, defaultItemType: 'RAW_MATERIAL' }, (created) =>
                          setBomPickItem(created)
                        )
                      }
                    />
                  </div>
                  <div className="sm:col-span-3">
                    <Field label="Qty / Wt" value={bomPickQty} onChange={setBomPickQty} type="number" placeholder="1" />
                  </div>
                  <div className="sm:col-span-2">
                    <button
                      type="button"
                      onClick={addBomRow}
                      className="w-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                    >
                      <Plus className="w-3.5 h-3.5" /> Add
                    </button>
                  </div>
                </div>
                {renderBomTable('Add Raw Round Bar / Forging kg here so Sales Orders explode multi-level RM shortages.')}
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              {(section === 'FINISH_GOODS' || section === 'SEMI_FINISH') && (
                <SearchableSelect
                  label="Customer Name"
                  value={customerName}
                  options={customerList.map((p) => ({
                    value: p.companyName,
                    label: p.companyName,
                    sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
                    badge: p.partyType,
                  }))}
                  onChange={setCustomerName}
                  placeholder="Search customer..."
                  allowCustom
                  addNewLabel="+ Add Customer"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'CUSTOMER', initialQuery: q }, (created) => setCustomerName(created))
                  }
                />
              )}

              {section !== 'PACKING_MATERIAL' && (
                <SearchableSelect
                  label="Material Grade"
                  value={materialGrade}
                  options={gradeList.map((g) => ({
                    value: g.name,
                    label: g.colorCode ? `${g.name} (${g.colorCode})` : g.name,
                    sublabel: g.parentGroup || 'Material Grade',
                  }))}
                  onChange={setMaterialGrade}
                  placeholder="Search grade..."
                  allowCustom
                  addNewLabel="+ Add Material Grade"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'MATERIAL_GRADE', initialQuery: q }, (created) => setMaterialGrade(created))
                  }
                />
              )}

              <SearchableSelect
                label="Category *"
                value={category}
                options={categoryList.map((c) => ({
                  value: c.name,
                  label: c.name,
                  sublabel: c.parentGroup || 'Root Category',
                  badge: c.code,
                }))}
                onChange={setCategory}
                placeholder="Search & select Category..."
                allowCustom
                addNewLabel="+ Add Item Category"
                onAddNew={(q) =>
                  openQuickAdd(
                    { type: 'ITEM_CATEGORY', initialQuery: q, suggestedParent: parentRootForSection(section) || 'NA' },
                    (created) => setCategory(created)
                  )
                }
              />
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <SearchableSelect
                label="UOM"
                value={uom}
                options={uomOptions.map((u) => ({ value: u, label: formatUomLabel(u), keywords: u }))}
                onChange={setUom}
                allowCustom
                addNewLabel="+ Add UOM"
                onAddNew={(q) => openQuickAdd({ type: 'UOM', initialQuery: q }, (created) => setUom(created))}
              />
              <SearchableSelect
                label="HSN Code"
                value={hsnCode}
                options={hsnList.map((h) => ({
                  value: h.code,
                  label: h.name ? `${h.code} - ${h.name}` : h.code,
                  sublabel: h.category || 'HSN Master',
                  badge: `${h.numericA}% GST`,
                  keywords: `${h.code} ${h.name}`,
                }))}
                onChange={handleHsnSelect}
                placeholder="Search HSN..."
                allowCustom
                addNewLabel="+ Add HSN Code"
                onAddNew={(q) =>
                  openQuickAdd({ type: 'HSN', initialQuery: q }, (created, meta) => {
                    setHsnCode(created);
                    if (meta?.gstPercent !== undefined) setGstPercent(String(meta.gstPercent));
                  })
                }
              />
              <SelectField
                label="GST (%)"
                value={gstPercent}
                onChange={setGstPercent}
                options={[
                  ...GST_OPTIONS,
                  ...(!GST_OPTIONS.some((o) => o.value === gstPercent) ? [{ value: gstPercent, label: `${gstPercent}%` }] : []),
                ]}
              />
              <Field label="Price (INR)" value={price} onChange={setPrice} type="number" />
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <Field label="Min. Stock Qty" value={minStockQty} onChange={setMinStockQty} type="number" />
              {section !== 'CONSUMABLE' && (
                <Field label="Weight (Kg)" value={weightKg} onChange={setWeightKg} type="number" />
              )}
              {section === 'CONSUMABLE' && (
                <Field label="Make / Brand" value={makeBrand} onChange={setMakeBrand} placeholder="Make/Brand" />
              )}
              {(section === 'FINISH_GOODS' || section === 'SEMI_FINISH') && (
                <SearchableSelect
                  label="MFG Status"
                  value={mfgStatus}
                  options={mfgStatusOptions.map((m) => ({ value: m, label: m }))}
                  onChange={setMfgStatus}
                  placeholder="Select status..."
                  allowCustom
                  addNewLabel="+ Add MFG Status"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'MFG_STATUS', initialQuery: q }, (created) => setMfgStatus(created))
                  }
                />
              )}
              {(section === 'FINISH_GOODS' || section === 'SEMI_FINISH' || section === 'PACKING_MATERIAL') && (
                <SearchableSelect
                  label="Packing Type"
                  value={packingType}
                  options={packingTypeOptions.map((p) => ({ value: p, label: p }))}
                  onChange={setPackingType}
                  allowCustom
                  addNewLabel="+ Add Packing Type"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'PACKING_TYPE', initialQuery: q }, (created) => setPackingType(created))
                  }
                />
              )}
              {isEditingExisting ? (
                <div className="space-y-1">
                  <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Current Stock (Locked)</div>
                  <div className="px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                    <div className="text-sm font-bold font-mono text-[var(--gvpl-text)]">
                      {editing?.stockQty ?? 0} {uom || 'NOS'}
                    </div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                      Update via Store → Stock Adjustment
                    </div>
                  </div>
                </div>
              ) : (
                <Field label="Opening Stock Qty" value={stockQty} onChange={setStockQty} type="number" />
              )}
            </div>

            <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2.5">
              <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)]">
                Planning, Tracking &amp; QC Policy Rules
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
                <SelectField
                  label="Procurement Type"
                  value={policy.procurementType}
                  onChange={(v) =>
                    setPolicy((prev) => ({
                      ...prev,
                      procurementType: v === 'MANUFACTURE' ? 'MANUFACTURE' : 'PURCHASE',
                    }))
                  }
                  options={[
                    { value: 'PURCHASE', label: 'PURCHASE (PR/PO in MRP)' },
                    { value: 'MANUFACTURE', label: 'MANUFACTURE (PRC in MRP)' },
                  ]}
                />
                <SelectField
                  label="Lot / Serial Tracking"
                  value={policy.trackingRule}
                  onChange={(v) =>
                    setPolicy((prev) => ({
                      ...prev,
                      trackingRule: v === 'SERIALIZED' || v === 'NONE' ? v : 'LOT_HEAT',
                    }))
                  }
                  options={[
                    { value: 'LOT_HEAT', label: 'LOT / HEAT TRACEABLE' },
                    { value: 'SERIALIZED', label: 'SERIALIZED (SF7)' },
                    { value: 'NONE', label: 'NONE (BULK)' },
                  ]}
                />
                <SelectField
                  label="Incoming QC Policy"
                  value={policy.qcPolicy}
                  onChange={(v) =>
                    setPolicy((prev) => ({
                      ...prev,
                      qcPolicy: v === 'SELF_CERTIFIED' ? 'SELF_CERTIFIED' : 'QC_REQUIRED',
                    }))
                  }
                  options={[
                    { value: 'QC_REQUIRED', label: 'QC REQUIRED (Quarantine)' },
                    { value: 'SELF_CERTIFIED', label: 'SELF CERTIFIED (Direct RAW)' },
                  ]}
                />
                <SelectField
                  label="Default Warehouse"
                  value={policy.defaultSourceWarehouse}
                  onChange={(v) =>
                    setPolicy((prev) => ({
                      ...prev,
                      defaultSourceWarehouse: v as WarehouseBucket,
                    }))
                  }
                  options={WAREHOUSE_BUCKETS.map((b) => ({ value: b.id, label: b.shortLabel }))}
                />
                <Field
                  label="Lot / Heat Prefix"
                  value={policy.lotPrefixRule}
                  onChange={(v) => setPolicy((prev) => ({ ...prev, lotPrefixRule: v }))}
                  placeholder="e.g. HT / GV / SF"
                />
                <Field
                  label="Lead Time (Days)"
                  value={String(policy.leadTimeDays)}
                  onChange={(v) =>
                    setPolicy((prev) => ({
                      ...prev,
                      leadTimeDays: Math.max(0, Number(v) || 0),
                    }))
                  }
                  type="number"
                  placeholder="7"
                />
              </div>
            </div>

            <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} placeholder="Remark or specifications" />

            {(section === 'FINISH_GOODS' || section === 'SEMI_FINISH') && (
              <div className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
                    Product Image (Auto-compressed Cloud Thumbnail)
                  </span>
                  <div className="flex items-center gap-2">
                    <label className="cursor-pointer inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]">
                      <ImagePlus className="w-3.5 h-3.5" />
                      <span>{imageThumb ? 'Replace Image' : 'Choose File'}</span>
                      <input type="file" accept="image/*" onChange={handleImagePick} className="hidden" />
                    </label>
                    {imageThumb && (
                      <button
                        type="button"
                        onClick={() => {
                          setImageThumb('');
                          setImageInfo('');
                        }}
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md text-xs font-semibold bg-rose-500/15 text-rose-600"
                      >
                        <X className="w-3.5 h-3.5" /> Remove
                      </button>
                    )}
                  </div>
                </div>
                {imageThumb ? (
                  <div className="flex items-center gap-3">
                    <img
                      src={imageThumb}
                      alt="Product thumbnail"
                      className="w-16 h-16 rounded-md object-cover border border-[var(--gvpl-border)] bg-white"
                    />
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">{imageInfo || 'Ready to sync to phone & PC'}</div>
                  </div>
                ) : (
                  <div className="text-[11px] text-[var(--gvpl-text-meta)]">No file chosen</div>
                )}
              </div>
            )}

            <div className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex flex-wrap items-center justify-between gap-3">
              <label className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={raiseIndentAfterSave}
                  onChange={(e) => setRaiseIndentAfterSave(e.target.checked)}
                />
                Need to buy this item? Raise Purchase Indent after saving
              </label>
              {raiseIndentAfterSave && (
                <div className="w-36">
                  <Field label={`Indent Qty (${uom})`} value={indentQty} onChange={setIndentQty} type="number" />
                </div>
              )}
            </div>
          </div>
        )}
      </Modal>

      <GroupKitEditorModal
        groupName={editingKitGroup}
        onClose={() => setEditingKitGroup(null)}
        onRequestSubItemAdd={(q, cb) => openQuickAdd({ type: 'SUB_ITEM', initialQuery: q }, cb)}
      />

      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          quickAddCallbackRef.current?.(createdValue, meta);
        }}
      />
    </>
  );
};

// ---------------- CONFIG-BACKED ITEM MASTERS (ITEM_CATEGORY, MACHINE, GAUGE, MATERIAL_GRADE, SCRAP_GROUP) ----------------
interface ItemConfigMasterModalProps {
  open: boolean;
  masterType: 'ITEM_CATEGORY' | 'MACHINE' | 'GAUGE' | 'MATERIAL_GRADE' | 'SCRAP_GROUP';
  editing: ConfigMasterRecord | null;
  onClose: () => void;
}

export const ItemConfigMasterModal: React.FC<ItemConfigMasterModalProps> = ({
  open,
  masterType,
  editing,
  onClose,
}) => {
  const { configMasters, qcRecords, financialYear, canWriteModule, saveRecord, notify } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [subtitle, setSubtitle] = useState('');
  const [category, setCategory] = useState('');
  const [parentGroup, setParentGroup] = useState('NA');
  const [flagA, setFlagA] = useState(false);
  const [flagB, setFlagB] = useState(false);
  const [effectIn, setEffectIn] = useState('No');
  const [refCode, setRefCode] = useState('');
  const [entryType, setEntryType] = useState('');
  const [symbol, setSymbol] = useState('NOS');
  const [ledgerName, setLedgerName] = useState('');
  const [numericA, setNumericA] = useState('0');
  const [numericB, setNumericB] = useState('0');
  const [colorCode, setColorCode] = useState('');
  const [expenseNames, setExpenseNames] = useState('');
  const [details, setDetails] = useState('');

  // Stacked inline quick-add state
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const quickAddCallbackRef = useRef<((val: string, meta?: { gstPercent?: number }) => void) | null>(null);

  const hsnList = useMemo(() => configMasters.filter((c) => c.masterType === 'HSN'), [configMasters]);
  const categories = useMemo(() => configMasters.filter((c) => c.masterType === 'ITEM_CATEGORY'), [configMasters]);
  const scrapGroups = useMemo(() => configMasters.filter((c) => c.masterType === 'SCRAP_GROUP'), [configMasters]);
  const uomOptions = useMemo(() => {
    const cloud = configMasters.filter((c) => c.masterType === 'UOM').map((c) => c.name);
    return Array.from(new Set([...DEFAULT_UOM_OPTIONS, ...cloud, ...(symbol ? [symbol] : [])]));
  }, [configMasters, symbol]);
  const processStages = useMemo(() => {
    const custom = configMasters.filter((c) => c.masterType === 'PROCESS_STAGE').map((c) => c.name);
    return Array.from(new Set([...ERP_CONSTANTS.PROCESS_STAGES, ...custom]));
  }, [configMasters]);

  const initConfigSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initConfigSessionRef.current = null;
      return;
    }
    const sessionKey = `${masterType}:${editing?.id || 'new'}`;
    if (initConfigSessionRef.current === sessionKey) return;
    initConfigSessionRef.current = sessionKey;
    setFormError(null);
    setQuickAddTarget(null);
    setCode(editing?.code || '');
    setName(editing?.name || '');
    setSubtitle(editing?.subtitle || '');
    setCategory(
      editing?.category ||
        (masterType === 'MACHINE' ? 'Machineries' : masterType === 'GAUGE' ? 'Gauges & Instruments' : '')
    );
    setParentGroup(editing?.parentGroup || (masterType === 'ITEM_CATEGORY' ? 'NA' : ''));
    setFlagA(editing?.flagA ?? false);
    setFlagB(editing?.flagB ?? false);
    setEffectIn(editing?.effectIn || 'No');
    setRefCode(editing?.refCode || '');
    setEntryType(editing?.entryType || '');
    setSymbol(editing?.symbol || 'NOS');
    setLedgerName(editing?.ledgerName || '');
    setNumericA(String(editing?.numericA ?? 0));
    setNumericB(String(editing?.numericB ?? 0));
    setColorCode(editing?.colorCode || '');
    setExpenseNames(editing?.expenseNames || '');
    setDetails(editing?.details || '');
  }, [open, editing, masterType]);

  const openQuickAdd = (
    target: QuickAddTarget,
    onCreated: (val: string, meta?: { gstPercent?: number }) => void
  ) => {
    quickAddCallbackRef.current = onCreated;
    setQuickAddTarget(target);
  };

  const handleHsnChange = (hsn: string) => {
    setLedgerName(hsn);
    const norm = hsn.trim().toLowerCase();
    const found = hsnList.find((h) => h.code.trim().toLowerCase() === norm);
    if (found && Number.isFinite(found.numericA)) {
      setNumericA(String(found.numericA));
    }
  };

  const toggleProcess = (stage: string) => {
    const current = expenseNames
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    const exists = current.includes(stage);
    const next = exists ? current.filter((s) => s !== stage) : [...current, stage];
    setExpenseNames(next.join(', '));
  };

  const titles: Record<ItemConfigMasterModalProps['masterType'], string> = {
    ITEM_CATEGORY: 'Item Category',
    MACHINE: 'Machineries',
    GAUGE: 'Gauges Instruments',
    MATERIAL_GRADE: 'Material Grade',
    SCRAP_GROUP: 'Scrap Group',
  };

  const liveConfigValidation = useMemo(() => {
    return validateItemConfigMaster({
      raw: {
        masterType,
        code,
        name,
        subtitle,
        category,
        status: editing?.status || 'ACTIVE',
        numericA: 0,
        numericB: Number(numericB) || 0,
        numericC: editing?.numericC ?? 0,
        flagA,
        flagB,
        colorCode: colorCode.toUpperCase(),
        refCode,
        details,
        entryType,
        calcType: editing?.calcType || '',
        calcOn: editing?.calcOn || '',
        amountEffect: editing?.amountEffect || '',
        position: editing?.position || '',
        ledgerName,
        parentGroup,
        nature: editing?.nature || '',
        effectIn: masterType === 'ITEM_CATEGORY' ? effectIn : (editing?.effectIn || ''),
        taxNames: editing?.taxNames || '',
        expenseNames,
        symbol,
      },
      editingId: editing?.id || null,
      existingConfigs: configMasters,
      gstText: masterType === 'MACHINE' || masterType === 'GAUGE' ? numericA : undefined,
    });
  }, [
    masterType, code, name, subtitle, category, editing, numericA, numericB,
    flagA, flagB, colorCode, refCode, details, entryType, ledgerName, parentGroup,
    effectIn, expenseNames, symbol, configMasters,
  ]);

  const handleSave = async () => {
    if (saving) return;
    if (!liveConfigValidation.isValid) {
      const msg = liveConfigValidation.hardErrors.join(' ');
      setFormError(msg);
      notify(liveConfigValidation.hardErrors[0], 'error');
      return;
    }
    if (masterType === 'MATERIAL_GRADE' && !parentGroup.trim()) {
      const msg = 'Scrap Group is required for Material Grade.';
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if (masterType === 'SCRAP_GROUP' && !symbol.trim()) {
      const msg = 'Unit is required for Scrap Group.';
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if ((masterType === 'MACHINE' || masterType === 'GAUGE') && !category.trim()) {
      const msg = 'Category is required.';
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if ((masterType === 'MACHINE' || masterType === 'GAUGE') && numericB.trim()) {
      const parsedPrice = Number(numericB.trim());
      if (!Number.isFinite(parsedPrice) || parsedPrice < 0) {
        const msg = 'Price must be a valid non-negative number.';
        setFormError(msg);
        notify(msg, 'error');
        return;
      }
    }

    setFormError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        liveConfigValidation.normalized,
        `Item Master (${titles[masterType]})`,
        liveConfigValidation.normalized.name
      );
      if (masterType === 'GAUGE' && canWriteModule('Quality & NDT')) {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase();
        const alreadyInStock = qcRecords.some(
          (q) =>
            effectiveQcModule(q) === 'GAUGE_STOCK' &&
            (q.productName.trim().toLowerCase() === cleanName.toLowerCase() ||
              (cleanCode && (q.refDocNo || '').trim().toUpperCase() === cleanCode))
        );
        if (!alreadyInStock) {
          const gaugeReportNo = nextFyScopedDocNo(
            'GAU',
            financialYear,
            qcRecords.map((q) => q.reportNo),
            3
          );
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            null,
            {
              reportNo: gaugeReportNo,
              inspectionDate: todayIsoDate(),
              prcNo: '',
              batchNo: '',
              heatNo: '',
              productName: cleanName,
              customerName: '',
              testCategory: 'GAUGE_STOCK',
              testMethod: category.trim() || 'Gauges & Instruments',
              standardSpec: 'ISO / NABL Gauge Master',
              shellPressureBar: 0,
              seatPressureBar: 0,
              pneumaticPressureBar: 0,
              holdTimeSec: 0,
              inspectedQty: 1,
              acceptedQty: 1,
              rejectedQty: 0,
              inspectorName: 'GVPL QC Engineer',
              result: 'PASS',
              remarks: details.trim(),
              qcModule: 'GAUGE_STOCK',
              subStatus: 'IN_STOCK',
              refDocNo: cleanCode || gaugeReportNo,
              partyName: '',
              processName: '',
              machineName: '',
              operatorName: '',
              inspectionTime: '',
              samplingQty: 1,
              decision: 'IN_STOCK',
              detailsJson: serializeQualityDetails({
                gaugeCode: cleanCode || gaugeReportNo,
                category: category.trim(),
                location: 'QC Lab',
                uom: symbol.trim() || 'NOS',
                price: Number(numericB) || 0,
              }),
              reportImageThumb: '',
            },
            'Gauges Stock',
            gaugeReportNo
          );
        }
      }
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save master record.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        disableEscape={Boolean(quickAddTarget)}
        title={`${editing ? 'Update' : 'Add'} ${titles[masterType]}`}
        maxWidthClass="max-w-2xl"
        footer={
          <>
            <button
              type="button"
              disabled={saving}
              onClick={onClose}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Close
            </button>
            <SaveActionButton saving={saving} label={editing ? 'Update' : 'Save'} onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={formError} />
        {!formError && liveConfigValidation.softWarnings.length > 0 && (
          <div className="mb-3 px-3 py-2 rounded-md border border-amber-400/50 bg-amber-50 dark:bg-amber-950/30 text-[11px] text-amber-800 dark:text-amber-200">
            <b>Optional blanks:</b> {liveConfigValidation.softWarnings.join(' • ')}
          </div>
        )}

        {masterType === 'ITEM_CATEGORY' && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <Field label="Category Name *" value={name} onChange={setName} placeholder="Category Name" />
              </div>
              <SelectField
                label="Final Category"
                value={flagA ? 'Yes' : 'No'}
                onChange={(v) => setFlagA(v === 'Yes')}
                options={YES_NO_OPTIONS}
              />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <SearchableSelect
                  label="Parent Category *"
                  value={parentGroup}
                  onChange={setParentGroup}
                  allowCustom
                  options={(() => {
                    const seen = new Set<string>(['na']);
                    const list: { value: string; label: string; badge?: string }[] = [
                      { value: 'NA', label: 'NA (Root Category)' },
                    ];
                    for (const rootName of ROOT_CATEGORY_NAMES) {
                      const key = rootName.toLowerCase();
                      if (!seen.has(key)) {
                        seen.add(key);
                        list.push({ value: rootName, label: rootName, badge: 'ROOT' });
                      }
                    }
                    for (const c of categories) {
                      if (c.id === editing?.id) continue;
                      const key = c.name.trim().toLowerCase();
                      if (key && !seen.has(key)) {
                        seen.add(key);
                        list.push({ value: c.name, label: c.name, badge: c.code });
                      }
                    }
                    if (parentGroup && !seen.has(parentGroup.trim().toLowerCase())) {
                      list.push({ value: parentGroup, label: parentGroup });
                    }
                    return list;
                  })()}
                  addNewLabel="+ Add Parent Category"
                  onAddNew={(q) =>
                    openQuickAdd({ type: 'ITEM_CATEGORY', initialQuery: q, suggestedParent: 'NA' }, (created) =>
                      setParentGroup(created)
                    )
                  }
                />
              </div>
              <Field label="Code *" value={code} onChange={setCode} mono placeholder="e.g. GV" />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <SelectField
                label="Is Returnable?"
                value={flagB ? 'Yes' : 'No'}
                onChange={(v) => setFlagB(v === 'Yes')}
                options={YES_NO_OPTIONS}
              />
              <SelectField
                label="Dimensional Inspection"
                value={effectIn}
                onChange={setEffectIn}
                options={YES_NO_OPTIONS}
              />
            </div>
            <TextAreaField label="Remark" value={details} onChange={setDetails} rows={2} placeholder="Remark" />
          </div>
        )}

        {masterType === 'MACHINE' && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <Field label="Item / Machine Code" value={code} onChange={setCode} mono placeholder="e.g. CNC1" />
              <Field label="Item / Machine Name *" value={name} onChange={setName} placeholder="e.g. CNC1" />
              <Field label="Make / Brand" value={subtitle} onChange={setSubtitle} placeholder="Make/Brand" />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
              <Field label="Serial Number" value={refCode} onChange={setRefCode} mono placeholder="Serial No." />
              <Field label="Installed On" value={entryType} onChange={setEntryType} placeholder="DD-MM-YYYY" />
              <SearchableSelect
                label="Category *"
                value={category}
                options={categories.map((c) => ({ value: c.name, label: c.name, badge: c.code }))}
                onChange={setCategory}
                placeholder="Search Category..."
                allowCustom
                addNewLabel="+ Add Category"
                onAddNew={(q) =>
                  openQuickAdd({ type: 'ITEM_CATEGORY', initialQuery: q, suggestedParent: 'Machineries' }, (created) =>
                    setCategory(created)
                  )
                }
              />
              <SearchableSelect
                label="UOM"
                value={symbol}
                options={uomOptions.map((u) => ({ value: u, label: formatUomLabel(u), keywords: u }))}
                onChange={setSymbol}
                allowCustom
                addNewLabel="+ Add UOM"
                onAddNew={(q) => openQuickAdd({ type: 'UOM', initialQuery: q }, (created) => setSymbol(created))}
              />
            </div>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <SearchableSelect
                label="HSN Code"
                value={ledgerName}
                options={hsnList.map((h) => ({
                  value: h.code,
                  label: h.name ? `${h.code} - ${h.name}` : h.code,
                  sublabel: h.category || 'HSN Master',
                  badge: `${h.numericA}%`,
                  keywords: `${h.code} ${h.name}`,
                }))}
                onChange={handleHsnChange}
                placeholder="Search HSN..."
                allowCustom
                addNewLabel="+ Add HSN"
                onAddNew={(q) =>
                  openQuickAdd({ type: 'HSN', initialQuery: q }, (created, meta) => {
                    setLedgerName(created);
                    if (meta?.gstPercent !== undefined) setNumericA(String(meta.gstPercent));
                  })
                }
              />
              <SelectField
                label="GST (%)"
                value={numericA}
                onChange={setNumericA}
                options={GST_OPTIONS}
              />
              <Field label="Price (INR)" value={numericB} onChange={setNumericB} type="number" />
              <SelectField
                label="Pre. Maintenance?"
                value={flagA ? 'Yes' : 'No'}
                onChange={(v) => setFlagA(v === 'Yes')}
                options={YES_NO_OPTIONS}
              />
            </div>
            <Field label="Specification" value={details} onChange={setDetails} placeholder="Machine specification" />
            <div className="space-y-1.5">
              <Field
                label="Process (click chips below or type comma-separated)"
                value={expenseNames}
                onChange={setExpenseNames}
                placeholder="e.g. Cutting, Ruff Machining, Finish Machining"
              />
              <div className="flex flex-wrap gap-1.5 max-h-24 overflow-y-auto pt-1">
                {processStages.map((stage) => {
                  const selected = expenseNames
                    .split(',')
                    .map((s) => s.trim())
                    .includes(stage);
                  return (
                    <button
                      key={stage}
                      type="button"
                      onClick={() => toggleProcess(stage)}
                      className={`px-2 py-0.5 text-[10px] font-semibold rounded-full border ${
                        selected
                          ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                          : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                      }`}
                    >
                      {stage}
                    </button>
                  );
                })}
              </div>
            </div>
          </div>
        )}

        {masterType === 'GAUGE' && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Field label="Item Name *" value={name} onChange={setName} placeholder="e.g. Digital Vernier Caliper 300mm" />
              <SearchableSelect
                label="Category *"
                value={category}
                options={categories.map((c) => ({ value: c.name, label: c.name, badge: c.code }))}
                onChange={setCategory}
                placeholder="Search Category..."
                allowCustom
                addNewLabel="+ Add Category"
                onAddNew={(q) =>
                  openQuickAdd(
                    { type: 'ITEM_CATEGORY', initialQuery: q, suggestedParent: 'Gauges & Instruments' },
                    (created) => setCategory(created)
                  )
                }
              />
            </div>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <SearchableSelect
                label="UOM"
                value={symbol}
                options={uomOptions.map((u) => ({ value: u, label: formatUomLabel(u), keywords: u }))}
                onChange={setSymbol}
                allowCustom
                addNewLabel="+ Add UOM"
                onAddNew={(q) => openQuickAdd({ type: 'UOM', initialQuery: q }, (created) => setSymbol(created))}
              />
              <SearchableSelect
                label="HSN Code"
                value={ledgerName}
                options={hsnList.map((h) => ({
                  value: h.code,
                  label: h.name ? `${h.code} - ${h.name}` : h.code,
                  sublabel: h.category || 'HSN Master',
                  badge: `${h.numericA}%`,
                  keywords: `${h.code} ${h.name}`,
                }))}
                onChange={handleHsnChange}
                placeholder="Search HSN..."
                allowCustom
                addNewLabel="+ Add HSN"
                onAddNew={(q) =>
                  openQuickAdd({ type: 'HSN', initialQuery: q }, (created, meta) => {
                    setLedgerName(created);
                    if (meta?.gstPercent !== undefined) setNumericA(String(meta.gstPercent));
                  })
                }
              />
              <SelectField label="GST (%)" value={numericA} onChange={setNumericA} options={GST_OPTIONS} />
              <Field label="Price (INR)" value={numericB} onChange={setNumericB} type="number" />
            </div>
            <TextAreaField label="Remark" value={details} onChange={setDetails} rows={2} placeholder="Calibration / range remark" />
          </div>
        )}

        {masterType === 'MATERIAL_GRADE' && (
          <div className="space-y-3">
            <Field label="Material Grade *" value={name} onChange={setName} placeholder="e.g. ASTM A 182 Gr. F-316/L" />
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <SearchableSelect
                label="Scrap Group *"
                value={parentGroup}
                options={scrapGroups.map((s) => ({
                  value: s.name,
                  label: `${s.name} (${s.symbol || 'NOS'})`,
                  sublabel: s.details || 'Scrap Group',
                }))}
                onChange={setParentGroup}
                placeholder="Search Scrap Group..."
                allowCustom
                addNewLabel="+ Add Scrap Group"
                onAddNew={(q) =>
                  openQuickAdd({ type: 'SCRAP_GROUP', initialQuery: q }, (created) => setParentGroup(created))
                }
              />
              <div>
                <Field label="Colour Code" value={colorCode} onChange={setColorCode} placeholder="e.g. GREEN, RED, YELLOW" />
                <div className="flex flex-wrap gap-1.5 mt-1.5">
                  {[
                    { name: 'GREEN', dot: 'bg-emerald-500' },
                    { name: 'RED', dot: 'bg-rose-500' },
                    { name: 'BLUE', dot: 'bg-blue-500' },
                    { name: 'YELLOW', dot: 'bg-amber-400' },
                    { name: 'ORANGE', dot: 'bg-orange-500' },
                    { name: 'WHITE', dot: 'bg-slate-200 border border-slate-400' },
                    { name: 'BLACK', dot: 'bg-slate-900' },
                  ].map((sw) => {
                    const active = colorCode.trim().toUpperCase() === sw.name;
                    return (
                      <button
                        key={sw.name}
                        type="button"
                        onClick={() => setColorCode(sw.name)}
                        className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-semibold border transition ${
                          active
                            ? 'bg-[var(--gvpl-accent-soft)] border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]'
                            : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]'
                        }`}
                      >
                        <span className={`w-2 h-2 rounded-full ${sw.dot}`} />
                        {sw.name}
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          </div>
        )}

        {masterType === 'SCRAP_GROUP' && (
          <div className="space-y-3">
            <Field label="Scrap Group Name *" value={name} onChange={setName} placeholder="e.g. Scrap & Waste" />
            <SearchableSelect
              label="Unit *"
              value={symbol}
              options={uomOptions.map((u) => ({ value: u, label: u }))}
              onChange={setSymbol}
              allowCustom
              addNewLabel="+ Add Unit"
              onAddNew={(q) => openQuickAdd({ type: 'UOM', initialQuery: q }, (created) => setSymbol(created))}
            />
          </div>
        )}
      </Modal>

      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          quickAddCallbackRef.current?.(createdValue, meta);
        }}
      />
    </>
  );
};

interface MachineActivityModalProps {
  open: boolean;
  machine: ConfigMasterRecord | null;
  onClose: () => void;
}

export const MachineActivityModal: React.FC<MachineActivityModalProps> = ({ open, machine, onClose }) => {
  const { configMasters, employees, machineDowntime, financialYear, currentMember, saveRecord, notify } = useErp();

  const [activityName, setActivityName] = useState('Spindle & Lubrication Check');
  const [frequency, setFrequency] = useState<string>('Monthly');
  const [scheduleDate, setScheduleDate] = useState<string>(todayDmy());
  const [assignedTo, setAssignedTo] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const pmActivityOptions = useMemo(() => {
    const configured = configMasters
      .filter((c) => c.masterType === 'MAINTENANCE_ACTIVITY')
      .map((c) => ({ value: c.name, label: c.name, badge: c.subtitle || c.category || 'PM' }));
    const defaults = [
      'Spindle & Lubrication Check',
      'Hydraulic Oil & Filter Check',
      'Chuck Alignment & Runout',
      'Coolant Tank Cleaning',
      'Electrical Panel & Earthing',
    ].map((d) => ({ value: d, label: d, badge: 'STD' }));
    const seen = new Set<string>();
    return [...configured, ...defaults].filter((o) => {
      const k = o.value.toLowerCase();
      if (seen.has(k)) return false;
      seen.add(k);
      return true;
    });
  }, [configMasters]);

  const employeeOptions = useMemo(
    () => employees.map((e) => ({ value: e.name, label: e.name, sublabel: e.department || e.designation })),
    [employees]
  );

  useEffect(() => {
    if (!open || !machine) return;
    setActivityName('Spindle & Lubrication Check');
    setFrequency('Monthly');
    setScheduleDate(todayDmy());
    setAssignedTo('');
    setRemark('');
    setErr(null);
  }, [open, machine]);

  const computedDueDate = useMemo(
    () => computePmDueDate(scheduleDate || todayDmy(), frequency),
    [scheduleDate, frequency]
  );

  const handleSchedule = async () => {
    if (!machine || saving) return;
    if (!activityName.trim()) {
      setErr('PM Activity Name is required.');
      return;
    }
    setErr(null);
    setSaving(true);
    try {
      const logNo = nextFyScopedDocNo('PM', financialYear, machineDowntime.map((m) => m.logNo), 3);
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        null,
        {
          logNo,
          logDate: todayDmy(),
          machineName: machine.name,
          department: 'Production',
          category: 'PREVENTIVE',
          startTime: '',
          endTime: '',
          downtimeMinutes: 0,
          reportedBy: currentMember?.displayName || 'GVPL Engineer',
          rootCause: '',
          actionTaken: '',
          status: 'OPEN',
          recordType: 'PM_PLAN',
          workflowStage: 'PLANNED',
          activityName: activityName.trim(),
          frequency,
          lastMaintenanceDate: todayDmy(),
          scheduleDate: scheduleDate.trim() || todayDmy(),
          dueDate: computedDueDate,
          assignedTo: assignedTo.trim(),
          remark: remark.trim(),
        },
        'Preventive Maintenance',
        logNo
      );
      notify(`Scheduled PM activity ${logNo} for ${machine.name} (Due ${computedDueDate})`, 'success');
      onClose();
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Failed to schedule PM activity.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={machine ? `Schedule Machine Activity — ${machine.name}` : 'Machine Activity'}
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
          <SaveActionButton saving={saving} label="Schedule PM Plan" onClick={handleSchedule} />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="space-y-3">
        <SearchableSelect
          label="PM Activity *"
          value={activityName}
          options={pmActivityOptions}
          onChange={setActivityName}
          allowCustom
          placeholder="Select or enter PM activity..."
        />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SelectField
            label="Frequency"
            value={frequency}
            onChange={setFrequency}
            options={MAINTENANCE_FREQUENCIES.map((f) => ({ value: f, label: f }))}
          />
          <Field
            label="Schedule Date (DD-MM-YYYY)"
            value={scheduleDate}
            onChange={setScheduleDate}
            mono
            placeholder="DD-MM-YYYY"
          />
        </div>
        <div className="text-[11px] font-mono text-[var(--gvpl-text-sec)] px-2.5 py-1.5 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
          Next Auto-Computed Due Date: <strong className="text-[var(--gvpl-accent)]">{computedDueDate}</strong>
        </div>
        <SearchableSelect
          label="Assigned Engineer / Technician"
          value={assignedTo}
          options={employeeOptions}
          onChange={setAssignedTo}
          allowCustom
          placeholder="Optional assignee..."
        />
        <TextAreaField
          label="Checklist / Instruction Remark"
          value={remark}
          onChange={setRemark}
          rows={2}
          placeholder="Checklist items or tooling notes..."
        />
      </div>
    </Modal>
  );
};
