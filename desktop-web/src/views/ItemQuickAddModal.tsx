import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Check, Edit2, Plus, Trash2, X } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { parseBomLines, serializeBomLines, type BomLineItem } from '../lib/imageThumb';
import {
  FIRESTORE_COLLECTIONS,
  type ItemMasterSection,
  type ItemRecord,
} from '../types/erp';

export type QuickAddTarget =
  | { type: 'ITEM_CATEGORY'; initialQuery?: string; suggestedParent?: string }
  | { type: 'PRODUCT_GROUP'; initialQuery?: string }
  | { type: 'SUB_ITEM'; initialQuery?: string; defaultItemType?: 'RAW_MATERIAL' | 'SEMI_FINISH' | 'FINISH_GOODS' | 'CONSUMABLE' | 'PACKING_MATERIAL' }
  | { type: 'CUSTOMER'; initialQuery?: string; defaultPartyType?: 'CUSTOMER' | 'SUPPLIER' | 'VENDOR' | 'BOTH' | 'LEAD' }
  | { type: 'MATERIAL_GRADE'; initialQuery?: string }
  | { type: 'HSN'; initialQuery?: string }
  | { type: 'UOM'; initialQuery?: string }
  | { type: 'MFG_STATUS'; initialQuery?: string }
  | { type: 'PACKING_TYPE'; initialQuery?: string }
  | { type: 'SCRAP_GROUP'; initialQuery?: string }
  | { type: 'MACHINE'; initialQuery?: string }
  | { type: 'IDLE_REASON'; initialQuery?: string }
  | { type: 'TRANSPORT'; initialQuery?: string };

const SUB_ITEM_TYPES = [
  { value: 'RAW_MATERIAL', label: 'Raw Material (Bar / Casting / Forging)' },
  { value: 'SEMI_FINISH', label: 'Semi Finish (Body / Bonnet / Plug)' },
  { value: 'FINISH_GOODS', label: 'Finish Goods (Valve / Assembly)' },
  { value: 'CONSUMABLE', label: 'Consumable (Bolt / Gasket / Stem / Ring)' },
  { value: 'PACKING_MATERIAL', label: 'Packing Material (Box / Crate / Bag)' },
];

const QUICK_GST_OPTIONS = [
  { value: '0', label: 'NILL (0%)' },
  { value: '5', label: '5%' },
  { value: '12', label: '12%' },
  { value: '18', label: '18%' },
  { value: '28', label: '28%' },
];

const ROOT_CATEGORY_NAMES = [
  'Finish Goods',
  'Consumable',
  'Raw Material',
  'Semi Finish',
  'Machineries',
  'Gauges & Instruments',
  'Packing Material',
];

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

function formatUomLabel(code: string): string {
  const key = code.trim().toUpperCase();
  return UOM_LABELS[key] || (key ? `[${key}] ${key}` : '');
}

function formatBomQty(raw: string): string {
  const num = Number(raw);
  return Number.isFinite(num) ? num.toFixed(3) : raw;
}

export const ItemQuickAddModal: React.FC<{
  target: QuickAddTarget | null;
  onClose: () => void;
  onCreated: (createdValue: string, meta?: { gstPercent?: number; targetType: QuickAddTarget['type'] }) => void;
}> = ({ target, onClose, onCreated }) => {
  const { configMasters, items, parties, saveRecord, notify } = useErp();

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Common primary name & code
  const [name, setName] = useState('');
  const [code, setCode] = useState('');
  const [secondary, setSecondary] = useState('');
  const [extraA, setExtraA] = useState('');
  const [extraB, setExtraB] = useState('');
  const [extraC, setExtraC] = useState('');
  const [flagA, setFlagA] = useState(false);
  const [flagB, setFlagB] = useState(false);
  const [subItemType, setSubItemType] = useState<'RAW_MATERIAL' | 'SEMI_FINISH' | 'FINISH_GOODS' | 'CONSUMABLE' | 'PACKING_MATERIAL'>('SEMI_FINISH');
  const [numA, setNumA] = useState('18');
  const [numB, setNumB] = useState('0');
  const [numC, setNumC] = useState('0');
  const [notes, setNotes] = useState('');

  const categories = useMemo(
    () => configMasters.filter((c) => c.masterType === 'ITEM_CATEGORY'),
    [configMasters]
  );
  const scrapGroups = useMemo(
    () => configMasters.filter((c) => c.masterType === 'SCRAP_GROUP'),
    [configMasters]
  );
  const grades = useMemo(
    () => configMasters.filter((c) => c.masterType === 'MATERIAL_GRADE'),
    [configMasters]
  );
  const hsnList = useMemo(
    () => configMasters.filter((c) => c.masterType === 'HSN'),
    [configMasters]
  );
  const uomOptions = useMemo(() => {
    const cloudUoms = configMasters.filter((c) => c.masterType === 'UOM').map((c) => c.name);
    return Array.from(new Set(['NOS', 'KGS', 'SET', 'MTR', 'BOX', 'PCS', 'TON', 'LTR', ...cloudUoms]));
  }, [configMasters]);

  const initTargetRef = useRef<string | null>(null);
  useEffect(() => {
    if (!target) {
      initTargetRef.current = null;
      return;
    }
    const sessionKey = `${target.type}:${target.initialQuery || ''}`;
    if (initTargetRef.current === sessionKey) return;
    initTargetRef.current = sessionKey;
    setSaving(false);
    setError(null);
    const q = (target.initialQuery || '').trim();
    setName(q);
    setCode('');
    setNotes('');
    setFlagA(false);
    setFlagB(false);

    if (target.type === 'ITEM_CATEGORY') {
      setSecondary(target.suggestedParent || 'NA');
      setExtraA('No'); // Dimensional Inspection
      if (q) {
        setCode(q.replace(/[^A-Za-z0-9]/g, '').slice(0, 6).toUpperCase());
      }
    } else if (target.type === 'SUB_ITEM') {
      const defType = target.defaultItemType || 'SEMI_FINISH';
      setSubItemType(defType);
      setSecondary(''); // Category
      setExtraA(''); // Material Grade
      setExtraB(defType === 'RAW_MATERIAL' ? 'KGS' : 'NOS'); // UOM
      setExtraC(''); // HSN Code
      setNumA(defType === 'RAW_MATERIAL' ? '18' : '0'); // GST%
      setNumB('0'); // Price
      setNumC('0'); // Min Stock Qty
    } else if (target.type === 'CUSTOMER') {
      setSecondary(target.defaultPartyType || 'CUSTOMER'); // partyType
      setExtraA(''); // city
      setExtraB(''); // mobile
      setExtraC(''); // gstin
    } else if (target.type === 'MATERIAL_GRADE') {
      setSecondary(scrapGroups[0]?.name || 'Scrap & Waste');
      setExtraA(''); // colourCode
    } else if (target.type === 'HSN') {
      setCode(q);
      setName('');
      setNumA('18');
    } else if (target.type === 'SCRAP_GROUP') {
      setExtraA('KGS');
    } else if (target.type === 'MACHINE') {
      setCode(q ? q.replace(/[^A-Za-z0-9]/g, '').slice(0, 8).toUpperCase() : `MC-${101 + configMasters.filter((c) => c.masterType === 'MACHINE').length}`);
      setSecondary('CNC Turning');
      setExtraA(new Date().toLocaleDateString('en-GB').replace(/\//g, '-'));
      setFlagA(true);
    } else if (target.type === 'IDLE_REASON') {
      setCode(`IDL-${101 + configMasters.filter((c) => c.masterType === 'IDLE_REASON').length}`);
      setSecondary('MECHANICAL');
    } else if (target.type === 'TRANSPORT') {
      setCode(`TRN-${101 + configMasters.filter((c) => c.masterType === 'TRANSPORT').length}`);
      setSecondary('');
      setExtraA('');
    } else {
      setSecondary('');
      setExtraA('');
      setExtraB('');
      setExtraC('');
    }
  }, [target, scrapGroups, configMasters]);

  if (!target) return null;

  const titleByType: Record<QuickAddTarget['type'], string> = {
    ITEM_CATEGORY: 'Quick Add Item Category',
    PRODUCT_GROUP: 'Quick Add Product Group',
    SUB_ITEM: 'Quick Add Item (Item Master)',
    CUSTOMER: 'Quick Add Party (Customer / Supplier / Vendor)',
    MATERIAL_GRADE: 'Quick Add Material Grade',
    HSN: 'Quick Add HSN Code',
    UOM: 'Quick Add UOM (Cloud Master)',
    MFG_STATUS: 'Quick Add MFG Status (Cloud Master)',
    PACKING_TYPE: 'Quick Add Packing Type (Cloud Master)',
    SCRAP_GROUP: 'Quick Add Scrap Group',
    MACHINE: 'Quick Add Machine (Machineries)',
    IDLE_REASON: 'Quick Add Idle / Breakdown Reason',
    TRANSPORT: 'Quick Add Transporter (Transport Master)',
  };

  const handleSave = async () => {
    if (saving) return;
    setError(null);

    try {
      setSaving(true);

      if (target.type === 'ITEM_CATEGORY') {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase();
        if (!cleanName || !cleanCode) {
          setError('Category Name and Code are required.');
          setSaving(false);
          return;
        }
        const dup = categories.find((c) => c.name.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.name, { targetType: 'ITEM_CATEGORY' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'ITEM_CATEGORY',
            code: cleanCode,
            name: cleanName,
            subtitle: '',
            category: '',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA,
            flagB,
            colorCode: '',
            refCode: '',
            details: notes.trim(),
            entryType: '',
            calcType: '',
            calcOn: '',
            amountEffect: '',
            position: '',
            ledgerName: '',
            parentGroup: secondary.trim() || 'NA',
            nature: '',
            effectIn: extraA || 'No',
            taxNames: '',
            expenseNames: '',
            symbol: '',
          },
          'Quick Add Category',
          cleanName
        );
        onCreated(cleanName, { targetType: 'ITEM_CATEGORY' });
        onClose();
        return;
      }

      if (target.type === 'PRODUCT_GROUP') {
        const cleanName = name.trim();
        if (!cleanName) {
          setError('Group Name is required.');
          setSaving(false);
          return;
        }
        const dup = items.find(
          (i) => i.itemType === 'PRODUCT_GROUP' && i.itemName.trim().toLowerCase() === cleanName.toLowerCase()
        );
        if (dup) {
          onCreated(dup.itemName, { targetType: 'PRODUCT_GROUP' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.ITEMS,
          null,
          {
            itemType: 'PRODUCT_GROUP',
            itemCode: code.trim().toUpperCase(),
            itemName: cleanName,
            category: 'Product Group',
            groupName: '',
            materialGrade: '',
            uom: 'SET',
            hsnCode: '',
            gstPercent: 0,
            price: 0,
            weightKg: 0,
            minStockQty: 0,
            stockQty: 0,
            wipQty: 0,
            demandQty: 0,
            poQty: 0,
            pendingQcQty: 0,
            mfgStatus: '',
            makeBrand: '',
            packingType: 'No',
            customerName: '',
            enquiryStatus: 'EXISTING',
            imageThumb: '',
            bomSummary: '',
            remark: notes.trim(),
          },
          'Quick Add Product Group',
          cleanName
        );
        onCreated(cleanName, { targetType: 'PRODUCT_GROUP' });
        onClose();
        return;
      }

      if (target.type === 'SUB_ITEM') {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase();
        const cat = secondary.trim() || (
          subItemType === 'FINISH_GOODS' ? 'Finish Goods' :
          subItemType === 'RAW_MATERIAL' ? 'Raw Material' :
          subItemType === 'SEMI_FINISH' ? 'Semi Finish' :
          subItemType === 'CONSUMABLE' ? 'Consumable' : 'Packing Material'
        );
        if (!cleanName) {
          setError('Item Name is required.');
          setSaving(false);
          return;
        }
        const dup = items.find((i) => i.itemName.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.itemName, { targetType: 'SUB_ITEM' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.ITEMS,
          null,
          {
            itemType: subItemType,
            itemCode: cleanCode,
            itemName: cleanName,
            category: cat,
            groupName: '',
            materialGrade: extraA.trim(),
            uom: extraB.trim() || 'NOS',
            hsnCode: extraC.trim(),
            gstPercent: Number(numA) || 0,
            price: Number(numB) || 0,
            weightKg: 0,
            minStockQty: Number(numC) || 0,
            stockQty: 0,
            wipQty: 0,
            demandQty: 0,
            poQty: 0,
            pendingQcQty: 0,
            mfgStatus: subItemType === 'SEMI_FINISH' ? 'Regular' : '',
            makeBrand: '',
            packingType: 'No',
            customerName: '',
            enquiryStatus: 'EXISTING',
            imageThumb: '',
            bomSummary: '',
            remark: notes.trim(),
          },
          `Quick Add ${subItemType.replace('_', ' ')}`,
          cleanName
        );
        onCreated(cleanName, { targetType: 'SUB_ITEM' });
        onClose();
        return;
      }

      if (target.type === 'CUSTOMER') {
        const cleanName = name.trim();
        if (!cleanName) {
          setError('Customer Company Name is required.');
          setSaving(false);
          return;
        }
        const dup = parties.find((p) => p.companyName.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.companyName, { targetType: 'CUSTOMER' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.PARTIES,
          null,
          {
            partyType: (secondary || 'CUSTOMER') as 'CUSTOMER' | 'SUPPLIER' | 'VENDOR' | 'BOTH' | 'LEAD',
            partyCode: code.trim().toUpperCase(),
            companyName: cleanName,
            salesExecutive: '',
            contactPerson: '',
            designation: '',
            mobile: extraB.trim(),
            whatsapp: '',
            email: '',
            gstin: extraC.trim().toUpperCase(),
            pan: '',
            creditDays: 30,
            registrationType: extraC.trim() ? 'Registered' : 'Un-Registered',
            currency: 'INR',
            distanceKm: 0,
            country: 'India',
            state: 'Gujarat',
            city: extraA.trim() || 'Rajkot',
            pincode: '',
            address: '',
            extraContacts: '',
            gstDetails: '',
            vendorProcesses: '',
            active: true,
          },
          'Quick Add Customer',
          cleanName
        );
        onCreated(cleanName, { targetType: 'CUSTOMER' });
        onClose();
        return;
      }

      if (target.type === 'MATERIAL_GRADE') {
        const cleanName = name.trim();
        const scrapGrp = secondary.trim();
        if (!cleanName || !scrapGrp) {
          setError('Material Grade and Scrap Group are required.');
          setSaving(false);
          return;
        }
        const dup = grades.find((g) => g.name.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.name, { targetType: 'MATERIAL_GRADE' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'MATERIAL_GRADE',
            code: cleanName.replace(/[^A-Za-z0-9]/g, '').slice(0, 14).toUpperCase(),
            name: cleanName,
            subtitle: '',
            category: '',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: extraA.trim().toUpperCase(),
            refCode: '',
            details: '',
            entryType: '',
            calcType: '',
            calcOn: '',
            amountEffect: '',
            position: '',
            ledgerName: '',
            parentGroup: scrapGrp,
            nature: '',
            effectIn: '',
            taxNames: '',
            expenseNames: '',
            symbol: '',
          },
          'Quick Add Material Grade',
          cleanName
        );
        onCreated(cleanName, { targetType: 'MATERIAL_GRADE' });
        onClose();
        return;
      }

      if (target.type === 'HSN') {
        const cleanCode = code.trim();
        const cleanDesc = name.trim() || `HSN ${cleanCode}`;
        const gst = Number(numA) || 0;
        if (!cleanCode) {
          setError('HSN Code is required.');
          setSaving(false);
          return;
        }
        const dup = hsnList.find((h) => h.code.trim().toLowerCase() === cleanCode.toLowerCase());
        if (dup) {
          onCreated(dup.code, { gstPercent: dup.numericA, targetType: 'HSN' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'HSN',
            code: cleanCode,
            name: cleanDesc,
            subtitle: '',
            category: 'Products',
            status: 'ACTIVE',
            numericA: gst,
            numericB: gst / 2,
            numericC: gst / 2,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: cleanDesc,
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
          'Quick Add HSN',
          cleanCode
        );
        onCreated(cleanCode, { gstPercent: gst, targetType: 'HSN' });
        onClose();
        return;
      }

      if (target.type === 'SCRAP_GROUP') {
        const cleanName = name.trim();
        const unit = extraA.trim() || 'KGS';
        if (!cleanName) {
          setError('Scrap Group Name is required.');
          setSaving(false);
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'SCRAP_GROUP',
            code: cleanName.replace(/[^A-Za-z0-9]/g, '').slice(0, 12).toUpperCase(),
            name: cleanName,
            subtitle: '',
            category: '',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: notes.trim(),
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
            symbol: unit,
          },
          'Quick Add Scrap Group',
          cleanName
        );
        onCreated(cleanName, { targetType: 'SCRAP_GROUP' });
        onClose();
        return;
      }

      if (target.type === 'MACHINE') {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase() || `MC-${101 + configMasters.filter((c) => c.masterType === 'MACHINE').length}`;
        if (!cleanName) {
          setError('Machine Name is required.');
          setSaving(false);
          return;
        }
        const dup = configMasters.find((c) => c.masterType === 'MACHINE' && c.name.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.name, { targetType: 'MACHINE' });
          onClose();
          return;
        }
        const detailText = [extraA.trim() ? `Install: ${extraA.trim()}` : '', notes.trim()].filter(Boolean).join(' | ');
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'MACHINE',
            code: cleanCode,
            name: cleanName,
            subtitle: '',
            category: 'Machineries',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA,
            flagB: false,
            colorCode: '',
            refCode: secondary.trim() || 'CNC Turning',
            details: detailText,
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
          'Quick Add Machine',
          cleanName
        );
        onCreated(cleanName, { targetType: 'MACHINE' });
        onClose();
        return;
      }

      if (target.type === 'IDLE_REASON') {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase() || `IDL-${101 + configMasters.filter((c) => c.masterType === 'IDLE_REASON').length}`;
        if (!cleanName) {
          setError('Idle / Breakdown Reason is required.');
          setSaving(false);
          return;
        }
        const dup = configMasters.find((c) => c.masterType === 'IDLE_REASON' && c.name.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.name, { targetType: 'IDLE_REASON' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'IDLE_REASON',
            code: cleanCode,
            name: cleanName,
            subtitle: '',
            category: secondary.trim() || 'MECHANICAL',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: notes.trim(),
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
          'Quick Add Idle Reason',
          cleanName
        );
        onCreated(cleanName, { targetType: 'IDLE_REASON' });
        onClose();
        return;
      }

      if (target.type === 'TRANSPORT') {
        const cleanName = name.trim();
        const cleanCode = code.trim().toUpperCase() || `TRN-${101 + configMasters.filter((c) => c.masterType === 'TRANSPORT').length}`;
        if (!cleanName) {
          setError('Transport Name is required.');
          setSaving(false);
          return;
        }
        const dup = configMasters.find((c) => c.masterType === 'TRANSPORT' && c.name.trim().toLowerCase() === cleanName.toLowerCase());
        if (dup) {
          onCreated(dup.name, { targetType: 'TRANSPORT' });
          onClose();
          return;
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'TRANSPORT',
            code: cleanCode,
            name: cleanName,
            subtitle: secondary.trim(),
            category: 'Transport',
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: extraA.trim(),
            details: notes.trim(),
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
          'Quick Add Transport',
          cleanName
        );
        onCreated(cleanName, { targetType: 'TRANSPORT' });
        onClose();
        return;
      }

      // Cloud Config Masters: UOM, MFG_STATUS, PACKING_TYPE
      const cleanVal = name.trim();
      if (!cleanVal) {
        setError('Name / Value is required.');
        setSaving(false);
        return;
      }
      const existingCloud = configMasters.find(
        (c) => c.masterType === target.type && c.name.trim().toLowerCase() === cleanVal.toLowerCase()
      );
      if (existingCloud) {
        onCreated(existingCloud.name, { targetType: target.type });
        onClose();
        return;
      }
      const finalName = target.type === 'UOM' ? cleanVal.toUpperCase() : cleanVal;
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        null,
        {
          masterType: target.type,
          code: (code.trim() || finalName).replace(/[^A-Za-z0-9_-]/g, '').slice(0, 24).toUpperCase() || 'OPT',
          name: finalName,
          subtitle: secondary.trim(),
          category: 'Item Master',
          status: 'ACTIVE',
          numericA: 0,
          numericB: 0,
          numericC: 0,
          flagA: false,
          flagB: false,
          colorCode: '',
          refCode: '',
          details: notes.trim(),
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
          symbol: target.type === 'UOM' ? finalName : '',
        },
        `Quick Add ${target.type}`,
        finalName
      );
      notify(`Added ${finalName} to workspace cloud masters`, 'success');
      onCreated(finalName, { targetType: target.type });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save record.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(target)}
      onClose={() => !saving && onClose()}
      title={titleByType[target.type]}
      subtitle="Saved directly to workspace cloud without losing your active form"
      maxWidthClass="max-w-lg"
      zIndexClass="z-[80]"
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
          <SaveActionButton saving={saving} label="Save & Select" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />

      {target.type === 'ITEM_CATEGORY' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="sm:col-span-2">
              <Field label="Category Name *" value={name} onChange={setName} placeholder="e.g. CHECK VALVE" />
            </div>
            <Field label="Code *" value={code} onChange={setCode} mono placeholder="e.g. CV" />
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SearchableSelect
              label="Parent Category *"
              value={secondary}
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
                  const key = c.name.trim().toLowerCase();
                  if (key && !seen.has(key)) {
                    seen.add(key);
                    list.push({ value: c.name, label: c.name, badge: c.code });
                  }
                }
                return list;
              })()}
              onChange={setSecondary}
              allowCustom
            />
            <SelectField
              label="Dimensional Inspection"
              value={extraA}
              onChange={setExtraA}
              options={[
                { value: 'No', label: 'No' },
                { value: 'Yes', label: 'Yes' },
              ]}
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <SelectField
              label="Final Category"
              value={flagA ? 'Yes' : 'No'}
              onChange={(v) => setFlagA(v === 'Yes')}
              options={[
                { value: 'No', label: 'No' },
                { value: 'Yes', label: 'Yes' },
              ]}
            />
            <SelectField
              label="Is Returnable?"
              value={flagB ? 'Yes' : 'No'}
              onChange={(v) => setFlagB(v === 'Yes')}
              options={[
                { value: 'No', label: 'No' },
                { value: 'Yes', label: 'Yes' },
              ]}
            />
          </div>
          <TextAreaField label="Remark" value={notes} onChange={setNotes} rows={2} />
        </div>
      )}

      {target.type === 'PRODUCT_GROUP' && (
        <div className="space-y-3">
          <Field
            label="Group Name *"
            value={name}
            onChange={setName}
            placeholder="e.g. 15MM RB GATE TRIM-SS316+"
          />
          <TextAreaField label="Notes / Kit Description" value={notes} onChange={setNotes} rows={2} />
        </div>
      )}

      {target.type === 'SUB_ITEM' && (
        <div className="space-y-3">
          <SelectField
            label="Sub-Item Module *"
            value={subItemType}
            onChange={(v) => setSubItemType(v as typeof subItemType)}
            options={SUB_ITEM_TYPES}
          />
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Item Code" value={code} onChange={setCode} mono placeholder="Optional" />
            <div className="sm:col-span-2">
              <Field label="Item Name *" value={name} onChange={setName} placeholder="e.g. 15MM BODY 800# A-105" />
            </div>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SearchableSelect
              label="Category *"
              value={secondary}
              options={categories.map((c) => ({ value: c.name, label: c.name, sublabel: c.parentGroup, badge: c.code }))}
              onChange={setSecondary}
              placeholder="Pick or type category..."
              allowCustom
            />
            <SearchableSelect
              label="Material Grade"
              value={extraA}
              options={grades.map((g) => ({ value: g.name, label: g.name, sublabel: g.parentGroup }))}
              onChange={setExtraA}
              placeholder="Optional grade..."
              allowCustom
            />
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
            <SearchableSelect
              label="UOM"
              value={extraB}
              options={uomOptions.map((u) => ({ value: u, label: formatUomLabel(u), keywords: u }))}
              onChange={setExtraB}
              allowCustom
            />
            <SearchableSelect
              label="HSN Code"
              value={extraC}
              options={hsnList.map((h) => ({
                value: h.code,
                label: h.name ? `${h.code} - ${h.name}` : h.code,
                sublabel: h.category || 'HSN Master',
                badge: `${h.numericA}%`,
                keywords: `${h.code} ${h.name}`,
              }))}
              onChange={(v) => {
                setExtraC(v);
                const m = hsnList.find((h) => h.code.toLowerCase() === v.trim().toLowerCase());
                if (m) setNumA(String(m.numericA));
              }}
              allowCustom
            />
            <SelectField label="GST %" value={numA} onChange={setNumA} options={QUICK_GST_OPTIONS} />
            <Field label="Price (INR)" value={numB} onChange={setNumB} type="number" />
          </div>
        </div>
      )}

      {target.type === 'CUSTOMER' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="sm:col-span-2">
              <Field label="Party / Company Name *" value={name} onChange={setName} placeholder="Company Name" />
            </div>
            <SelectField
              label="Party Type"
              value={secondary}
              onChange={setSecondary}
              options={[
                { value: 'CUSTOMER', label: 'Customer' },
                { value: 'SUPPLIER', label: 'Supplier' },
                { value: 'VENDOR', label: 'Vendor (Jobwork)' },
                { value: 'BOTH', label: 'Both' },
                { value: 'LEAD', label: 'Lead' },
              ]}
            />
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="City" value={extraA} onChange={setExtraA} placeholder="e.g. Rajkot" />
            <Field label="Mobile" value={extraB} onChange={setExtraB} placeholder="Mobile No." />
            <Field label="GSTIN" value={extraC} onChange={setExtraC} mono placeholder="15-char GSTIN" />
          </div>
        </div>
      )}

      {target.type === 'MATERIAL_GRADE' && (
        <div className="space-y-3">
          <Field label="Material Grade *" value={name} onChange={setName} placeholder="e.g. ASTM A 182 Gr. F-321" />
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SearchableSelect
              label="Scrap Group *"
              value={secondary}
              options={scrapGroups.map((s) => ({ value: s.name, label: `${s.name} (${s.symbol || 'NOS'})` }))}
              onChange={setSecondary}
              allowCustom
            />
            <Field label="Colour Code" value={extraA} onChange={setExtraA} placeholder="e.g. GREEN, BLUE, RED" />
          </div>
        </div>
      )}

      {target.type === 'HSN' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="HSN Code *" value={code} onChange={setCode} mono placeholder="e.g. 84818030" />
            <SelectField label="GST (%) *" value={numA} onChange={setNumA} options={QUICK_GST_OPTIONS} />
          </div>
          <Field label="Description *" value={name} onChange={setName} placeholder="e.g. Industrial Gate & Globe Valves" />
        </div>
      )}

      {target.type === 'SCRAP_GROUP' && (
        <div className="space-y-3">
          <Field label="Scrap Group Name *" value={name} onChange={setName} placeholder="e.g. Brass Scrap" />
          <SearchableSelect
            label="Unit *"
            value={extraA}
            options={uomOptions.map((u) => ({ value: u, label: u }))}
            onChange={setExtraA}
            allowCustom
          />
        </div>
      )}

      {(target.type === 'UOM' || target.type === 'MFG_STATUS' || target.type === 'PACKING_TYPE') && (
        <div className="space-y-3">
          <Field
            label={
              target.type === 'UOM'
                ? 'Unit Symbol / Code *'
                : target.type === 'MFG_STATUS'
                  ? 'MFG Status Label *'
                  : 'Packing Type Name *'
            }
            value={name}
            onChange={setName}
            placeholder={
              target.type === 'UOM'
                ? 'e.g. FT, INCH, ROLL, DRUM'
                : target.type === 'MFG_STATUS'
                  ? 'e.g. Export Priority, Custom Spec'
                  : 'e.g. Seaworthy Crate, Vacuum Bag'
            }
          />
          {target.type === 'UOM' && (
            <Field label="Full Description (Optional)" value={secondary} onChange={setSecondary} placeholder="e.g. Linear Feet" />
          )}
        </div>
      )}

      {target.type === 'MACHINE' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Machine Code *" value={code} onChange={setCode} mono placeholder="e.g. CNC1" />
            <div className="sm:col-span-2">
              <Field label="Machine Name *" value={name} onChange={setName} placeholder="e.g. CNC Turning 01" />
            </div>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Process Stage" value={secondary} onChange={setSecondary} placeholder="e.g. CNC Turning" />
            <Field label="Install Date (dd-mm-yyyy)" value={extraA} onChange={setExtraA} mono placeholder="dd-mm-yyyy" />
          </div>
          <SelectField
            label="Preventive Maintenance Required?"
            value={flagA ? 'Yes' : 'No'}
            onChange={(v) => setFlagA(v === 'Yes')}
            options={[
              { value: 'Yes', label: 'Yes (Auto-include in Maintenance Plan)' },
              { value: 'No', label: 'No' },
            ]}
          />
          <TextAreaField label="Location / Specs" value={notes} onChange={setNotes} rows={2} />
        </div>
      )}

      {target.type === 'IDLE_REASON' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Reason Code" value={code} onChange={setCode} mono />
            <div className="sm:col-span-2">
              <SelectField
                label="Breakdown Category"
                value={secondary}
                onChange={setSecondary}
                options={[
                  { value: 'MECHANICAL', label: 'MECHANICAL' },
                  { value: 'ELECTRICAL', label: 'ELECTRICAL' },
                  { value: 'TOOLING', label: 'TOOLING' },
                  { value: 'POWER', label: 'POWER' },
                  { value: 'PREVENTIVE', label: 'PREVENTIVE' },
                ]}
              />
            </div>
          </div>
          <Field label="Idle / Breakdown Reason *" value={name} onChange={setName} placeholder="e.g. Spindle Vibration / Chuck Jam" />
          <TextAreaField label="Notes (Optional)" value={notes} onChange={setNotes} rows={2} />
        </div>
      )}

      {target.type === 'TRANSPORT' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Transport ID / Code" value={code} onChange={setCode} mono placeholder="e.g. TRN-101" />
            <div className="sm:col-span-2">
              <Field label="Transporter Name *" value={name} onChange={setName} placeholder="e.g. VRL Logistics / Shree Maruti" />
            </div>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Contact / Hub City" value={secondary} onChange={setSecondary} placeholder="e.g. Rajkot / Shapar" />
            <Field label="Transporter GSTIN / ID" value={extraA} onChange={setExtraA} mono placeholder="Optional 15-char ID" />
          </div>
          <TextAreaField label="Notes (Optional)" value={notes} onChange={setNotes} rows={2} />
        </div>
      )}
    </Modal>
  );
};

// ---------------- INLINE GROUP KIT BOM INSPECTOR & EDITOR ----------------
export const GroupKitEditorModal: React.FC<{
  groupName: string | null;
  onClose: () => void;
  onRequestSubItemAdd: (initialQuery: string, onCreated: (itemName: string) => void) => void;
}> = ({ groupName, onClose, onRequestSubItemAdd }) => {
  const { items, saveRecord, notify } = useErp();

  const groupItem: ItemRecord | null = useMemo(() => {
    if (!groupName) return null;
    const key = groupName.trim().toLowerCase();
    return items.find((i) => i.itemType === 'PRODUCT_GROUP' && i.itemName.trim().toLowerCase() === key) || null;
  }, [groupName, items]);

  const [lines, setLines] = useState<BomLineItem[]>([]);
  const [pickItem, setPickItem] = useState('');
  const [pickQty, setPickQty] = useState('1');
  const [editingIdx, setEditingIdx] = useState<number | null>(null);
  const [editingItemName, setEditingItemName] = useState('');
  const [editingQty, setEditingQty] = useState('1');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const bomSelectableItems = useMemo(
    () => items.filter((i) => i.itemType !== 'PRODUCT_GROUP' && i.itemType !== 'FINISH_GOODS'),
    [items]
  );

  const initKitRef = useRef<string | null>(null);
  useEffect(() => {
    if (!groupName) {
      initKitRef.current = null;
      return;
    }
    if (initKitRef.current === groupName) return;
    initKitRef.current = groupName;
    setError(null);
    setEditingIdx(null);
    setEditingItemName('');
    setPickItem('');
    setPickQty('1');
    setLines(parseBomLines(groupItem?.bomSummary));
  }, [groupName, groupItem]);

  if (!groupName) return null;

  const addLine = () => {
    const clean = pickItem.trim();
    const qtyNum = Number(pickQty);
    if (!clean) {
      setError('Select or quick-add an item to include in this Product Group.');
      return;
    }
    if (!Number.isFinite(qtyNum) || qtyNum <= 0) {
      setError('Enter a valid positive quantity.');
      return;
    }
    setError(null);
    setLines((prev) => {
      const idx = prev.findIndex((r) => r.itemName.toLowerCase() === clean.toLowerCase());
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = { itemName: clean, qty: String(qtyNum) };
        return next;
      }
      return [...prev, { itemName: clean, qty: String(qtyNum) }];
    });
    setPickItem('');
    setPickQty('1');
  };

  const commitInlineEdit = (idx: number) => {
    const cleanName = editingItemName.trim();
    const q = Number(editingQty);
    if (!cleanName) {
      setError('Item Name cannot be empty.');
      return;
    }
    if (!Number.isFinite(q) || q <= 0) {
      setError('Enter a valid positive quantity.');
      return;
    }
    setError(null);
    setLines((prev) => prev.map((r, i) => (i === idx ? { itemName: cleanName, qty: String(q) } : r)));
    setEditingIdx(null);
    setEditingItemName('');
  };

  const saveKit = async () => {
    if (saving) return;
    // Auto-commit active inline edit and pending picked item so nothing is silently lost
    let finalLines = lines.map((row, idx) => {
      if (idx === editingIdx) {
        const cleanEditName = editingItemName.trim() || row.itemName;
        const editQtyNum = Number(editingQty);
        return {
          itemName: cleanEditName,
          qty: Number.isFinite(editQtyNum) && editQtyNum > 0 ? String(editQtyNum) : row.qty,
        };
      }
      return row;
    });
    if (pickItem.trim()) {
      const pendingName = pickItem.trim();
      const pendingQtyNum = Number(pickQty);
      const safeQty = Number.isFinite(pendingQtyNum) && pendingQtyNum > 0 ? String(pendingQtyNum) : '1';
      const existingIdx = finalLines.findIndex(
        (r) => r.itemName.toLowerCase() === pendingName.toLowerCase()
      );
      if (existingIdx >= 0) {
        finalLines = finalLines.map((r, i) =>
          i === existingIdx ? { itemName: pendingName, qty: safeQty } : r
        );
      } else {
        finalLines = [...finalLines, { itemName: pendingName, qty: safeQty }];
      }
    }

    setSaving(true);
    setError(null);
    try {
      const payload = {
        itemType: 'PRODUCT_GROUP' as ItemMasterSection,
        itemCode: groupItem?.itemCode || '',
        itemName: groupItem?.itemName || groupName,
        category: 'Product Group',
        groupName: '',
        materialGrade: '',
        uom: groupItem?.uom || 'SET',
        hsnCode: '',
        gstPercent: 0,
        price: 0,
        weightKg: 0,
        minStockQty: 0,
        stockQty: 0,
        wipQty: groupItem?.wipQty ?? 0,
        demandQty: groupItem?.demandQty ?? 0,
        poQty: groupItem?.poQty ?? 0,
        pendingQcQty: groupItem?.pendingQcQty ?? 0,
        mfgStatus: '',
        makeBrand: '',
        packingType: 'No',
        customerName: '',
        enquiryStatus: 'EXISTING',
        imageThumb: '',
        bomSummary: serializeBomLines(finalLines),
        remark: groupItem?.remark || '',
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.ITEMS,
        groupItem?.id || null,
        payload,
        'Product Group Kit',
        payload.itemName
      );
      notify(`Updated Product Group "${payload.itemName}" (${finalLines.length} BOM parts)`, 'success');
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save Product Group kit.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(groupName)}
      onClose={() => !saving && onClose()}
      title={`Product Group Kit: ${groupName}`}
      subtitle="View or update sub-items inside this sub-assembly without leaving Finish Goods"
      maxWidthClass="max-w-2xl"
      zIndexClass="z-[75]"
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
          <SaveActionButton saving={saving} label="Save Kit BOM" onClick={saveKit} />
        </>
      }
    >
      <InlineFormError message={error} />

      <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
        <div className="sm:col-span-7">
          <SearchableSelect
            label="Sub-Item Name *"
            value={pickItem}
            options={bomSelectableItems.map((it) => ({
              value: it.itemName,
              label: it.itemName,
              sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
              badge: it.uom || 'NOS',
            }))}
            onChange={setPickItem}
            placeholder="Search Semi-Finish / RM / Consumable..."
            allowCustom
            addNewLabel="+ Add Sub-Item"
            onAddNew={(q) => onRequestSubItemAdd(q, (created) => setPickItem(created))}
          />
        </div>
        <div className="sm:col-span-3">
          <Field label="Qty *" value={pickQty} onChange={setPickQty} type="number" />
        </div>
        <div className="sm:col-span-2">
          <button
            type="button"
            onClick={addLine}
            className="w-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
          >
            <Plus className="w-3.5 h-3.5" /> Add
          </button>
        </div>
      </div>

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
            {lines.length === 0 ? (
              <tr>
                <td colSpan={4} className="px-3 py-6 text-center text-[var(--gvpl-text-meta)]">
                  No items inside this group yet. Select or quick-add sub-items above.
                </td>
              </tr>
            ) : (
              lines.map((row, idx) => (
                <tr key={`${row.itemName}-${idx}`} className="bg-[var(--gvpl-card)]">
                  <td className="px-3 py-2 font-mono">{idx + 1}</td>
                  <td className="px-3 py-2 font-medium">
                    {editingIdx === idx ? (
                      <SearchableSelect
                        value={editingItemName}
                        options={bomSelectableItems.map((it) => ({
                          value: it.itemName,
                          label: it.itemName,
                          sublabel: [it.itemCode, it.materialGrade, it.itemType.replace(/_/g, ' ')].filter(Boolean).join(' • '),
                          badge: it.uom || 'NOS',
                        }))}
                        onChange={setEditingItemName}
                        placeholder="Select or add sub-item..."
                        allowCustom
                        addNewLabel="+ Add Sub-Item"
                        onAddNew={(q) => onRequestSubItemAdd(q, (created) => setEditingItemName(created))}
                      />
                    ) : (
                      row.itemName
                    )}
                  </td>
                  <td className="px-3 py-2 text-right font-mono">
                    {editingIdx === idx ? (
                      <input
                        type="number"
                        step="any"
                        value={editingQty}
                        onChange={(e) => setEditingQty(e.target.value)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') commitInlineEdit(idx);
                          if (e.key === 'Escape') setEditingIdx(null);
                        }}
                        className="w-24 px-2 py-1.5 text-right text-xs rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-bg)]"
                      />
                    ) : (
                      formatBomQty(row.qty)
                    )}
                  </td>
                  <td className="px-3 py-2 text-center">
                    <div className="inline-flex items-center gap-1">
                      {editingIdx === idx ? (
                        <>
                          <button
                            type="button"
                            onClick={() => commitInlineEdit(idx)}
                            className="p-1.5 rounded bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                            title="Save BOM Row"
                          >
                            <Check className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => setEditingIdx(null)}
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
                            setEditingIdx(idx);
                            setEditingItemName(row.itemName);
                            setEditingQty(row.qty);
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
                          if (editingIdx === idx) setEditingIdx(null);
                          setLines((prev) => prev.filter((_, i) => i !== idx));
                        }}
                        className="p-1.5 rounded bg-rose-500/15 text-rose-600 hover:bg-rose-500/25"
                        title="Delete BOM Item"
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
    </Modal>
  );
};
