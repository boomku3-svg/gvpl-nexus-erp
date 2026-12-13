import React, { useEffect, useMemo, useState } from 'react';
import { ImagePlus, Plus, Trash2, X } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { compressImageToThumbnail, parseBomLines, serializeBomLines, type BomLineItem } from '../lib/imageThumb';
import {
  ERP_CONSTANTS,
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type ItemMasterSection,
  type ItemRecord,
} from '../types/erp';

const UOM_OPTIONS = ['NOS', 'KGS', 'US', 'SET', 'MTR', 'BOX', 'PCS', 'TON', 'LTR'];
const GST_OPTIONS = [
  { value: '0', label: 'NILL (0%)' },
  { value: '5', label: '5%' },
  { value: '12', label: '12%' },
  { value: '18', label: '18%' },
  { value: '28', label: '28%' },
];
const MFG_STATUS_OPTIONS = ['', 'Regular', 'Made to Order', 'Trial', 'Discontinued'];
const PACKING_TYPE_OPTIONS = ['No', 'Box', 'Wooden Box', 'Pallet', 'Bag', 'Corrugated Box'];
const YES_NO_OPTIONS = [
  { value: 'No', label: 'No' },
  { value: 'Yes', label: 'Yes' },
];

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
  const { items, configMasters, parties, saveRecord, navigateToMasterCreator, notify } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [itemCode, setItemCode] = useState('');
  const [itemName, setItemName] = useState('');
  const [groupName, setGroupName] = useState('');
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

  // BOM Builder state (for PRODUCT_GROUP and optional Finish Goods/Semi Finish specs)
  const [bomLines, setBomLines] = useState<BomLineItem[]>([]);
  const [bomPickItem, setBomPickItem] = useState('');
  const [bomPickQty, setBomPickQty] = useState('1');

  // Inline Quick Product Group creator inside Finish Goods modal
  const [quickGroupOpen, setQuickGroupOpen] = useState(false);
  const [quickGroupName, setQuickGroupName] = useState('');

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

  const productGroups = useMemo(
    () => items.filter((i) => i.itemType === 'PRODUCT_GROUP').map((i) => i.itemName),
    [items]
  );
  const customerList = useMemo(
    () => parties.filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'LEAD'),
    [parties]
  );
  const bomSelectableItems = useMemo(
    () => items.filter((i) => i.itemType !== 'PRODUCT_GROUP').map((i) => i.itemName),
    [items]
  );

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    setQuickGroupOpen(false);
    setQuickGroupName('');
    setItemCode(editing?.itemCode || '');
    setItemName(editing?.itemName || '');
    setGroupName(editing?.groupName || '');
    setCustomerName(editing?.customerName || '');
    setMaterialGrade(editing?.materialGrade || '');
    setCategory(editing?.category || '');
    setUom(editing?.uom || (section === 'RAW_MATERIAL' ? 'KGS' : section === 'PRODUCT_GROUP' ? 'SET' : 'NOS'));
    setHsnCode(editing?.hsnCode || '');
    setGstPercent(String(editing?.gstPercent ?? (section === 'FINISH_GOODS' ? 18 : 0)));
    setPrice(String(editing?.price ?? 0));
    setWeightKg(String(editing?.weightKg ?? 0));
    setMinStockQty(String(editing?.minStockQty ?? 0));
    setStockQty(String(editing?.stockQty ?? 0));
    setMfgStatus(editing?.mfgStatus ?? (section === 'FINISH_GOODS' || section === 'SEMI_FINISH' ? 'Regular' : ''));
    setMakeBrand(editing?.makeBrand || '');
    setPackingType(editing?.packingType || 'No');
    setEnquiryStatus(editing?.enquiryStatus || defaultEnquiryStatus);
    setRemark(editing?.remark || '');
    setImageThumb(editing?.imageThumb || '');
    setImageInfo(editing?.imageThumb ? 'Cloud thumbnail attached' : '');
    setBomLines(parseBomLines(editing?.bomSummary));
    setBomPickItem('');
    setBomPickQty('1');
  }, [open, editing, section, defaultEnquiryStatus]);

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

  const addBomRow = () => {
    const name = bomPickItem.trim();
    const qtyNum = Number(bomPickQty);
    if (!name) {
      setFormError('Select an Item Name to add into the Product Group BOM.');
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

  const createQuickGroup = async () => {
    const trimmed = quickGroupName.trim();
    if (!trimmed) return;
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.ITEMS,
        null,
        {
          itemType: 'PRODUCT_GROUP',
          itemCode: '',
          itemName: trimmed,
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
          remark: '',
        },
        'Product Group',
        trimmed
      );
      setGroupName(trimmed);
      setQuickGroupOpen(false);
      setQuickGroupName('');
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to create Product Group.');
    }
  };

  const titleLabel: Record<ItemRecord['itemType'], string> = {
    FINISH_GOODS: 'Finish Goods',
    PRODUCT_GROUP: 'Product Group',
    RAW_MATERIAL: 'Raw Material',
    CONSUMABLE: 'Consumable',
    SEMI_FINISH: 'Semi Finish',
    PACKING_MATERIAL: 'Packing Material',
  };

  const handleSave = async () => {
    if (saving) return;
    const cleanName = itemName.trim();
    const cleanCode = itemCode.trim().toUpperCase();
    if (!cleanName) {
      const msg = section === 'PRODUCT_GROUP' ? 'Group Name is required.' : 'Item Name is required.';
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if (section !== 'PRODUCT_GROUP' && !category.trim()) {
      const msg = 'Category is required. Pick a category or load GVPL defaults.';
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    const dupName = items.find(
      (i) => i.id !== editing?.id && i.itemName.trim().toLowerCase() === cleanName.toLowerCase()
    );
    if (dupName) {
      const msg = `An item named "${dupName.itemName}" already exists (${dupName.itemType}).`;
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if (cleanCode) {
      const dupCode = items.find(
        (i) => i.id !== editing?.id && i.itemCode.trim().toUpperCase() === cleanCode
      );
      if (dupCode) {
        const msg = `Item Code "${cleanCode}" is already used by "${dupCode.itemName}".`;
        setFormError(msg);
        notify(msg, 'error');
        return;
      }
    }
    setFormError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.ITEMS,
        editing?.id || null,
        {
          itemType: editing?.itemType || section,
          itemCode: itemCode.trim().toUpperCase(),
          itemName: itemName.trim(),
          category: section === 'PRODUCT_GROUP' ? 'Product Group' : category.trim(),
          groupName: groupName.trim(),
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
          customerName: customerName.trim(),
          enquiryStatus: section === 'FINISH_GOODS' ? enquiryStatus : 'EXISTING',
          imageThumb: section === 'FINISH_GOODS' || section === 'SEMI_FINISH' ? imageThumb : '',
          bomSummary: section === 'PRODUCT_GROUP' ? serializeBomLines(bomLines) : (editing?.bomSummary || ''),
          remark: remark.trim(),
        },
        `Item Master (${titleLabel[section]})`,
        itemName.trim()
      );
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save item.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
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
          <SaveActionButton saving={saving} label="Save" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={formError} />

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
                options={bomSelectableItems.map((name) => {
                  const found = items.find((i) => i.itemName === name);
                  return {
                    value: name,
                    label: name,
                    sublabel: [found?.itemCode, found?.materialGrade, found?.itemType].filter(Boolean).join(' • '),
                    badge: found?.uom || 'NOS',
                  };
                })}
                onChange={setBomPickItem}
                placeholder="Search & select BOM component..."
                searchPlaceholder="Search component name, code, grade..."
                allowCustom
                addNewLabel="+ Add Component Item"
                onAddNew={() => {
                  onClose();
                  navigateToMasterCreator('Product Group BOM Form', 'ITEM_MASTER', 'RAW_MATERIAL');
                }}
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

          <div className="rounded-md border border-[var(--gvpl-border)] overflow-hidden">
            <table className="w-full text-xs">
              <thead className="bg-slate-800 text-white">
                <tr>
                  <th className="px-3 py-2 text-left w-10">#</th>
                  <th className="px-3 py-2 text-left">Item Name</th>
                  <th className="px-3 py-2 text-right w-24">Qty.</th>
                  <th className="px-3 py-2 text-center w-20">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {bomLines.length === 0 ? (
                  <tr>
                    <td colSpan={4} className="px-3 py-6 text-center text-[var(--gvpl-text-meta)]">
                      No data available in table — select items above and click +Add.
                    </td>
                  </tr>
                ) : (
                  bomLines.map((row, idx) => (
                    <tr key={`${row.itemName}-${idx}`} className="bg-[var(--gvpl-card)]">
                      <td className="px-3 py-2 font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-medium">{row.itemName}</td>
                      <td className="px-3 py-2 text-right font-mono">{row.qty}</td>
                      <td className="px-3 py-2 text-center">
                        <button
                          type="button"
                          onClick={() => setBomLines((prev) => prev.filter((_, i) => i !== idx))}
                          className="p-1 rounded bg-rose-500/15 text-rose-600"
                          title="Remove BOM item"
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
        </div>
      ) : (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Item Code" value={itemCode} onChange={setItemCode} mono placeholder="Item Code" />
            <Field label="Item Name *" value={itemName} onChange={setItemName} placeholder="Item Name" />
          </div>

          {section === 'FINISH_GOODS' && (
            <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
              <div className="sm:col-span-7">
                <SearchableSelect
                  label="Group Name (Product Group BOM)"
                  value={groupName}
                  options={productGroups.map((g) => ({ value: g, label: g }))}
                  onChange={setGroupName}
                  placeholder="Search & select Product Group..."
                  allowCustom
                  addNewLabel="+ Add Product Group"
                  onAddNew={() => setQuickGroupOpen(true)}
                />
              </div>
              <div className="sm:col-span-2">
                <button
                  type="button"
                  onClick={() => setQuickGroupOpen((v) => !v)}
                  title="Quick add Product Group"
                  className="w-full inline-flex items-center justify-center gap-1 px-2.5 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent-soft)]"
                >
                  <Plus className="w-3.5 h-3.5" /> New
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
          )}

          {quickGroupOpen && (
            <div className="p-2.5 rounded-md border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] flex items-end gap-2">
              <div className="flex-1">
                <Field
                  label="Quick Product Group Name"
                  value={quickGroupName}
                  onChange={setQuickGroupName}
                  placeholder="Enter new Product Group name..."
                />
              </div>
              <button
                type="button"
                onClick={() => void createQuickGroup()}
                className="px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
              >
                Create & Select
              </button>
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
                onAddNew={() => {
                  onClose();
                  navigateToMasterCreator('Item Master Form', 'ACCOUNT_MASTER');
                }}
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
                onAddNew={() => {
                  onClose();
                  navigateToMasterCreator('Item Master Form', 'ITEM_MASTER', 'MATERIAL_GRADE');
                }}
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
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Item Master Form', 'ITEM_MASTER', 'ITEM_CATEGORY');
              }}
            />
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <SelectField
              label="UOM"
              value={uom}
              onChange={setUom}
              options={[
                ...UOM_OPTIONS.map((u) => ({ value: u, label: u })),
                ...(uom && !UOM_OPTIONS.includes(uom) ? [{ value: uom, label: uom }] : []),
              ]}
            />
            <SearchableSelect
              label="HSN Code"
              value={hsnCode}
              options={hsnList.map((h) => ({
                value: h.code,
                label: h.code,
                sublabel: h.name,
                badge: `${h.numericA}% GST`,
              }))}
              onChange={handleHsnSelect}
              placeholder="Search HSN..."
              allowCustom
              addNewLabel="+ Add HSN Code"
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Item Master Form', 'CONFIGURATION', 'HSN');
              }}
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
              <>
                <SelectField
                  label="MFG Status"
                  value={mfgStatus}
                  onChange={setMfgStatus}
                  options={MFG_STATUS_OPTIONS.map((m) => ({ value: m, label: m || 'Select MFG Status' }))}
                />
                <SelectField
                  label="Packing Type"
                  value={packingType}
                  onChange={setPackingType}
                  options={PACKING_TYPE_OPTIONS.map((p) => ({ value: p, label: p }))}
                />
              </>
            )}
            <Field label="Current Stock" value={stockQty} onChange={setStockQty} type="number" />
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
        </div>
      )}
    </Modal>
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
  const { configMasters, saveRecord, navigateToMasterCreator, notify } = useErp();

  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [subtitle, setSubtitle] = useState(''); // Make/Brand
  const [category, setCategory] = useState('');
  const [parentGroup, setParentGroup] = useState('NA'); // Parent Category or Scrap Group
  const [flagA, setFlagA] = useState(false); // Is Final? or Pre. Maintenance?
  const [flagB, setFlagB] = useState(false); // Is Returnable?
  const [effectIn, setEffectIn] = useState('No'); // Dimensional Inspection
  const [refCode, setRefCode] = useState(''); // Serial Number
  const [entryType, setEntryType] = useState(''); // Installed On
  const [symbol, setSymbol] = useState('NOS'); // UOM / Unit
  const [ledgerName, setLedgerName] = useState(''); // HSN Code
  const [numericA, setNumericA] = useState('0'); // GST %
  const [numericB, setNumericB] = useState('0'); // Price
  const [colorCode, setColorCode] = useState(''); // Colour Code
  const [expenseNames, setExpenseNames] = useState(''); // Machine Processes
  const [details, setDetails] = useState(''); // Remark / Specification

  const hsnList = useMemo(() => configMasters.filter((c) => c.masterType === 'HSN'), [configMasters]);
  const categories = useMemo(() => configMasters.filter((c) => c.masterType === 'ITEM_CATEGORY'), [configMasters]);
  const scrapGroups = useMemo(() => configMasters.filter((c) => c.masterType === 'SCRAP_GROUP'), [configMasters]);
  const processStages = useMemo(() => {
    const custom = configMasters.filter((c) => c.masterType === 'PROCESS_STAGE').map((c) => c.name);
    return Array.from(new Set([...ERP_CONSTANTS.PROCESS_STAGES, ...custom]));
  }, [configMasters]);

  useEffect(() => {
    if (!open) return;
    setFormError(null);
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

  const handleSave = async () => {
    if (saving) return;
    if (!name.trim()) {
      const msg = `${titles[masterType]} Name is required.`;
      setFormError(msg);
      notify(msg, 'error');
      return;
    }
    if (masterType === 'ITEM_CATEGORY' && !code.trim()) {
      const msg = 'Category Code is required.';
      setFormError(msg);
      notify(msg, 'error');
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

    setFormError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        {
          masterType,
          code: code.trim().toUpperCase(),
          name: name.trim(),
          subtitle: subtitle.trim(),
          category: category.trim(),
          status: editing?.status || 'ACTIVE',
          numericA: Number(numericA) || 0,
          numericB: Number(numericB) || 0,
          numericC: editing?.numericC ?? 0,
          flagA,
          flagB,
          colorCode: colorCode.trim().toUpperCase(),
          refCode: refCode.trim(),
          details: details.trim(),
          entryType: entryType.trim(),
          calcType: editing?.calcType || '',
          calcOn: editing?.calcOn || '',
          amountEffect: editing?.amountEffect || '',
          position: editing?.position || '',
          ledgerName: ledgerName.trim(),
          parentGroup: parentGroup.trim() || (masterType === 'ITEM_CATEGORY' ? 'NA' : ''),
          nature: editing?.nature || '',
          effectIn: masterType === 'ITEM_CATEGORY' ? effectIn : (editing?.effectIn || ''),
          taxNames: editing?.taxNames || '',
          expenseNames: expenseNames.trim(),
          symbol: symbol.trim(),
        },
        `Item Master (${titles[masterType]})`,
        name.trim()
      );
      onClose();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Failed to save master record.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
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
          <SaveActionButton saving={saving} label="Save" onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={formError} />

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
              <SelectField
                label="Parent Category *"
                value={parentGroup}
                onChange={setParentGroup}
                options={[
                  { value: 'NA', label: 'NA (Root Category)' },
                  ...categories
                    .filter((c) => c.id !== editing?.id)
                    .map((c) => ({ value: c.name, label: c.name })),
                  ...(parentGroup && parentGroup !== 'NA' && !categories.some((c) => c.name === parentGroup)
                    ? [{ value: parentGroup, label: parentGroup }]
                    : []),
                ]}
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
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Machine Form', 'ITEM_MASTER', 'ITEM_CATEGORY');
              }}
            />
            <SelectField
              label="UOM"
              value={symbol}
              onChange={setSymbol}
              options={UOM_OPTIONS.map((u) => ({ value: u, label: u }))}
            />
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <SearchableSelect
              label="HSN Code"
              value={ledgerName}
              options={hsnList.map((h) => ({ value: h.code, label: h.code, sublabel: h.name, badge: `${h.numericA}%` }))}
              onChange={handleHsnChange}
              placeholder="Search HSN..."
              allowCustom
              addNewLabel="+ Add HSN"
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Machine Form', 'CONFIGURATION', 'HSN');
              }}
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
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Gauge Form', 'ITEM_MASTER', 'ITEM_CATEGORY');
              }}
            />
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <SelectField
              label="UOM"
              value={symbol}
              onChange={setSymbol}
              options={UOM_OPTIONS.map((u) => ({ value: u, label: u }))}
            />
            <SearchableSelect
              label="HSN Code"
              value={ledgerName}
              options={hsnList.map((h) => ({ value: h.code, label: h.code, sublabel: h.name, badge: `${h.numericA}%` }))}
              onChange={handleHsnChange}
              placeholder="Search HSN..."
              allowCustom
              addNewLabel="+ Add HSN"
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Gauge Form', 'CONFIGURATION', 'HSN');
              }}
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
              onAddNew={() => {
                onClose();
                navigateToMasterCreator('Material Grade Form', 'ITEM_MASTER', 'SCRAP_GROUP');
              }}
            />
            <Field label="Colour Code" value={colorCode} onChange={setColorCode} placeholder="e.g. GREEN, RED, YELLOW" />
          </div>
        </div>
      )}

      {masterType === 'SCRAP_GROUP' && (
        <div className="space-y-3">
          <Field label="Scrap Group Name *" value={name} onChange={setName} placeholder="e.g. Scrap & Waste" />
          <SelectField
            label="Unit *"
            value={symbol}
            onChange={setSymbol}
            options={UOM_OPTIONS.map((u) => ({ value: u, label: u }))}
          />
        </div>
      )}
    </Modal>
  );
};
