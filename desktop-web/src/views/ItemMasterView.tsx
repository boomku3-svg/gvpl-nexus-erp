import React, { useMemo, useState } from 'react';
import { ClipboardCheck, Database, Edit2, Layers, ShoppingCart, Trash2, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, DataGrid, Modal, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv } from '../lib/csv';
import { formatAuditStamp, parseBomLines, parseGroupNames } from '../lib/imageThumb';
import { ItemConfigMasterModal, ItemInventoryModal, MachineActivityModal } from './ItemMasterModals';
import { ItemDetailWorkbenchModal } from './ItemDetailWorkbenchModal';
import { ValveBomTab } from './ValveBomTab';
import { authenticItemMasterDefaults } from '../data/gvplCatalogs';
import {
  deterministicItemDefaultId,
  isDiscontinuedItem,
  isLowOrShortageItem,
  isMissingHsn,
} from '../lib/itemValidation';
import {
  FIRESTORE_COLLECTIONS,
  ITEM_MASTER_SECTIONS,
  type ConfigMasterRecord,
  type ItemMasterSection,
  type ItemRecord,
} from '../types/erp';

const GRADE_SWATCH: Record<string, string> = {
  GREEN: 'bg-emerald-500',
  RED: 'bg-rose-500',
  BLUE: 'bg-blue-500',
  YELLOW: 'bg-amber-400',
  ORANGE: 'bg-orange-500',
  WHITE: 'bg-slate-200 border border-slate-400',
  BLACK: 'bg-slate-900',
};

export const ItemMasterView: React.FC = () => {
  const {
    items,
    bomDefinitions,
    configMasters,
    purchaseDocs,
    prcOrders,
    salesDocs,
    storeTxns,
    members,
    itemSubSection,
    setItemSubSection,
    setDestination,
    setStoreSubSection,
    setPermissionTargetKey,
    requestPurchaseIndentForItem,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    seedItemMasterDefaults,
    showSampleAndDefaultLoaders,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
  } = useErp();

  const canWriteItem = canWriteModule('Item Master');
  const canModifyItem = canModifyModule('Item Master');
  const canDeleteItem = canDeleteModule('Item Master');
  const canWritePurchase = canWriteModule('Purchase');
  const canWriteMaintenance = canWriteModule('Maintenance');
  const [fgEnquiryTab, setFgEnquiryTab] = useState<'EXISTING' | 'NEW_ENQUIRY'>('EXISTING');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'LOW_SHORTAGE' | 'MISSING_HSN' | 'DISCONTINUED'>('ALL');
  const [seeding, setSeeding] = useState(false);

  // Modals
  const [itemModalOpen, setItemModalOpen] = useState(false);
  const [editingItem, setEditingItem] = useState<ItemRecord | null>(null);
  const [cfgModalOpen, setCfgModalOpen] = useState(false);
  const [editingCfg, setEditingCfg] = useState<ConfigMasterRecord | null>(null);
  const [pmMachine, setPmMachine] = useState<ConfigMasterRecord | null>(null);
  const [previewItem, setPreviewItem] = useState<ItemRecord | null>(null);
  const [workbenchItem, setWorkbenchItem] = useState<ItemRecord | null>(null);

  const countForSection = (sec: ItemMasterSection): number => {
    if (sec === 'VALVE_BOM') return bomDefinitions.length;
    const def = ITEM_MASTER_SECTIONS.find((s) => s.id === sec);
    if (!def) return 0;
    if (def.source === 'ITEMS') {
      return items.filter((i) => i.itemType === sec).length;
    }
    return configMasters.filter((c) => c.masterType === sec).length;
  };

  const activeDef = ITEM_MASTER_SECTIONS.find((s) => s.id === itemSubSection) || ITEM_MASTER_SECTIONS[1];

  const handleSeedDefaults = async () => {
    if (seeding) return;
    setSeeding(true);
    try {
      await seedItemMasterDefaults();
    } finally {
      setSeeding(false);
    }
  };

  const fgCounts = useMemo(() => {
    const fgs = items.filter((i) => i.itemType === 'FINISH_GOODS');
    const existing = fgs.filter((i) => (i.enquiryStatus || 'EXISTING') !== 'NEW_ENQUIRY').length;
    const enquiry = fgs.filter((i) => i.enquiryStatus === 'NEW_ENQUIRY').length;
    return { existing, enquiry };
  }, [items]);

  // Base rows for ITEMS-backed sections (before status filter)
  const itemRowsBase = useMemo(() => {
    if (activeDef.source !== 'ITEMS') return [];
    const base = items.filter((i) => i.itemType === itemSubSection);
    if (itemSubSection === 'FINISH_GOODS') {
      return base.filter((i) =>
        fgEnquiryTab === 'NEW_ENQUIRY'
          ? i.enquiryStatus === 'NEW_ENQUIRY'
          : (i.enquiryStatus || 'EXISTING') !== 'NEW_ENQUIRY'
      );
    }
    return base;
  }, [items, itemSubSection, activeDef.source, fgEnquiryTab]);

  const statusCounts = useMemo(() => {
    return {
      all: itemRowsBase.length,
      active: itemRowsBase.filter((i) => !isDiscontinuedItem(i.mfgStatus)).length,
      low: itemRowsBase.filter((i) => isLowOrShortageItem(i)).length,
      missingHsn: itemRowsBase.filter((i) => isMissingHsn(i)).length,
      discontinued: itemRowsBase.filter((i) => isDiscontinuedItem(i.mfgStatus)).length,
    };
  }, [itemRowsBase]);

  // Filtered rows for ITEMS-backed sections
  const itemRows = useMemo(() => {
    if (itemSubSection === 'PRODUCT_GROUP') return itemRowsBase;
    return itemRowsBase.filter((i) => {
      if (statusFilter === 'ACTIVE') return !isDiscontinuedItem(i.mfgStatus);
      if (statusFilter === 'LOW_SHORTAGE') return isLowOrShortageItem(i);
      if (statusFilter === 'MISSING_HSN') return isMissingHsn(i);
      if (statusFilter === 'DISCONTINUED') return isDiscontinuedItem(i.mfgStatus);
      return true;
    });
  }, [itemRowsBase, itemSubSection, statusFilter]);

  const missingDefaultsCount = useMemo(() => {
    const existingIds = new Set(configMasters.map((c) => c.id));
    const existingKeys = new Set(
      configMasters.map((c) => `${c.masterType.toUpperCase()}::${c.name.trim().toLowerCase()}`)
    );
    return authenticItemMasterDefaults().filter((item) => {
      const docId = deterministicItemDefaultId(item.masterType, item.code);
      const key = `${item.masterType.toUpperCase()}::${item.name.trim().toLowerCase()}`;
      return !existingIds.has(docId) && !existingKeys.has(key);
    }).length;
  }, [configMasters]);

  // Filtered rows for CONFIG-backed sections
  const configRows = useMemo(() => {
    if (activeDef.source !== 'CONFIG') return [];
    return configMasters.filter((c) => c.masterType === itemSubSection);
  }, [configMasters, itemSubSection, activeDef.source]);

  const itemColumns = useMemo<ColumnDef<ItemRecord>[]>(() => {
    const auditCols: ColumnDef<ItemRecord>[] = [
      {
        key: 'createdBy',
        label: 'Created By/At',
        accessor: (r) => formatAuditStamp(r.createdBy, r.createdAtMillis, members),
        render: (r) => (
          <div className="whitespace-pre-line text-[11px] leading-tight text-[var(--gvpl-text-sec)]">
            {formatAuditStamp(r.createdBy, r.createdAtMillis, members)}
          </div>
        ),
      },
      {
        key: 'updatedAt',
        label: 'Last Updated',
        accessor: (r) => (r.updatedAtMillis ? new Date(r.updatedAtMillis).toLocaleString('en-IN') : ''),
        render: (r) => (
          <div className="whitespace-pre-line text-[11px] leading-tight text-[var(--gvpl-text-sec)]">
            {r.updatedAtMillis ? new Date(r.updatedAtMillis).toLocaleString('en-IN', { dateStyle: 'short', timeStyle: 'short' }) : '-'}
          </div>
        ),
      },
    ];

    if (itemSubSection === 'PRODUCT_GROUP') {
      return [
        {
          key: 'itemName',
          label: 'Group Name',
          accessor: (r) => r.itemName,
          render: (r) => {
            const bomCount = parseBomLines(r.bomSummary).length;
            return (
              <div className="flex items-center gap-2">
                <span className="font-semibold text-[var(--gvpl-text)]">{r.itemName}</span>
                {bomCount > 0 && (
                  <span className="px-1.5 py-0.5 text-[10px] font-bold rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
                    {bomCount} BOM parts
                  </span>
                )}
              </div>
            );
          },
        },
        ...auditCols,
      ];
    }

    const nameCol: ColumnDef<ItemRecord> = {
      key: 'itemName',
      label: 'Item Name',
      accessor: (r) => r.itemName,
      render: (r) => {
        const groups = parseGroupNames(r.groupName);
        const directBomCount = parseBomLines(r.bomSummary).length;
        return (
          <div className="flex items-center gap-2 min-w-[200px]">
            {r.imageThumb && (
              <button
                type="button"
                onClick={() => setPreviewItem(r)}
                title="View product thumbnail"
                className="shrink-0"
              >
                <img
                  src={r.imageThumb}
                  alt={r.itemName}
                  className="w-7 h-7 rounded object-cover border border-[var(--gvpl-border)] bg-white"
                />
              </button>
            )}
            <div className="min-w-0">
              <div className="font-medium text-[var(--gvpl-text)]">{r.itemName}</div>
              <div className="flex flex-wrap items-center gap-1 mt-0.5">
                {r.customerName && (
                  <span className="text-[10px] text-[var(--gvpl-text-meta)] truncate">Party: {r.customerName}</span>
                )}
                {groups.length > 0 && (
                  <span className="px-1.5 py-0.2 text-[10px] font-semibold rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
                    {groups.length} {groups.length === 1 ? 'Group' : 'Groups'}
                  </span>
                )}
                {directBomCount > 0 && (
                  <span className="px-1.5 py-0.2 text-[10px] font-semibold rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300">
                    +{directBomCount} BOM parts
                  </span>
                )}
                {isDiscontinuedItem(r.mfgStatus) ? (
                  <span className="px-1.5 py-0.2 text-[10px] font-bold rounded bg-slate-500/15 text-slate-600 dark:text-slate-300">
                    DISCONTINUED
                  </span>
                ) : isLowOrShortageItem(r) ? (
                  <span className="px-1.5 py-0.2 text-[10px] font-bold rounded bg-rose-500/15 text-rose-600 dark:text-rose-300">
                    LOW / SHORT
                  </span>
                ) : null}
                {isMissingHsn(r) && (
                  <span className="px-1.5 py-0.2 text-[10px] font-semibold rounded bg-amber-500/15 text-amber-700 dark:text-amber-300">
                    NO HSN
                  </span>
                )}
              </div>
            </div>
          </div>
        );
      },
    };

    if (itemSubSection === 'RAW_MATERIAL') {
      return [
        { key: 'itemCode', label: 'Item Code', mono: true, accessor: (r) => r.itemCode || '' },
        nameCol,
        { key: 'materialGrade', label: 'Material Grade', accessor: (r) => r.materialGrade || '-' },
        { key: 'category', label: 'Category', accessor: (r) => r.category || '-' },
        { key: 'uom', label: 'UOM', accessor: (r) => r.uom || 'KGS' },
        { key: 'hsnCode', label: 'HSN Code', mono: true, accessor: (r) => r.hsnCode || '' },
        { key: 'gstPercent', label: 'GST (%)', align: 'right', mono: true, accessor: (r) => r.gstPercent ?? 0 },
        { key: 'minStockQty', label: 'Min. Stock', align: 'right', mono: true, accessor: (r) => (r.minStockQty ?? 0).toFixed(2) },
        ...auditCols,
      ];
    }

    if (itemSubSection === 'FINISH_GOODS' || itemSubSection === 'SEMI_FINISH') {
      return [
        { key: 'itemCode', label: 'Item Code', mono: true, accessor: (r) => r.itemCode || '' },
        nameCol,
        { key: 'category', label: 'Category', accessor: (r) => r.category || '-' },
        { key: 'uom', label: 'UOM', accessor: (r) => r.uom || 'NOS' },
        { key: 'hsnCode', label: 'HSN Code', mono: true, accessor: (r) => r.hsnCode || '' },
        { key: 'gstPercent', label: 'GST (%)', align: 'right', mono: true, accessor: (r) => r.gstPercent ?? 0 },
        { key: 'minStockQty', label: 'Min. Stock', align: 'right', mono: true, accessor: (r) => (r.minStockQty ?? 0).toFixed(2) },
        { key: 'mfgStatus', label: 'MFG Status', accessor: (r) => r.mfgStatus || '' },
        ...auditCols,
      ];
    }

    // CONSUMABLE & PACKING_MATERIAL
    return [
      { key: 'itemCode', label: 'Item Code', mono: true, accessor: (r) => r.itemCode || '' },
      nameCol,
      { key: 'category', label: 'Category', accessor: (r) => r.category || '-' },
      { key: 'uom', label: 'UOM', accessor: (r) => r.uom || 'NOS' },
      { key: 'hsnCode', label: 'HSN Code', mono: true, accessor: (r) => r.hsnCode || '' },
      { key: 'gstPercent', label: 'GST (%)', align: 'right', mono: true, accessor: (r) => r.gstPercent ?? 0 },
      { key: 'minStockQty', label: 'Min. Stock', align: 'right', mono: true, accessor: (r) => (r.minStockQty ?? 0).toFixed(2) },
      ...auditCols,
    ];
  }, [itemSubSection, members]);

  const configColumns = useMemo<ColumnDef<ConfigMasterRecord>[]>(() => {
    const auditCols: ColumnDef<ConfigMasterRecord>[] = [
      {
        key: 'createdBy',
        label: 'Created By/At',
        accessor: (r) => formatAuditStamp(r.createdBy, r.createdAtMillis, members),
        render: (r) => (
          <div className="whitespace-pre-line text-[11px] leading-tight text-[var(--gvpl-text-sec)]">
            {formatAuditStamp(r.createdBy, r.createdAtMillis, members)}
          </div>
        ),
      },
      {
        key: 'updatedAt',
        label: 'Last Updated',
        accessor: (r) => (r.updatedAtMillis ? new Date(r.updatedAtMillis).toLocaleString('en-IN') : ''),
        render: (r) => (
          <div className="whitespace-pre-line text-[11px] leading-tight text-[var(--gvpl-text-sec)]">
            {r.updatedAtMillis ? new Date(r.updatedAtMillis).toLocaleString('en-IN', { dateStyle: 'short', timeStyle: 'short' }) : '-'}
          </div>
        ),
      },
    ];

    if (itemSubSection === 'ITEM_CATEGORY') {
      return [
        { key: 'code', label: 'Code', mono: true, accessor: (r) => r.code || '' },
        { key: 'name', label: 'Category Name', accessor: (r) => r.name },
        { key: 'parentGroup', label: 'Parent Category', accessor: (r) => r.parentGroup || 'NA' },
        { key: 'flagA', label: 'Is Final ?', accessor: (r) => (r.flagA ? 'YES' : 'NO') },
        { key: 'flagB', label: 'Is Returnable?', accessor: (r) => (r.flagB ? 'YES' : 'NO') },
        { key: 'effectIn', label: 'Dimensional Inspection', accessor: (r) => (r.effectIn || 'NO').toUpperCase() },
        { key: 'details', label: 'Remark', accessor: (r) => r.details || '' },
      ];
    }

    if (itemSubSection === 'MACHINE') {
      return [
        { key: 'code', label: 'Machine Code', mono: true, accessor: (r) => r.code || '' },
        { key: 'name', label: 'Machine Name', accessor: (r) => r.name },
        { key: 'subtitle', label: 'Make/Brand', accessor: (r) => r.subtitle || '' },
        { key: 'refCode', label: 'Serial No.', mono: true, accessor: (r) => r.refCode || '' },
        { key: 'entryType', label: 'Installed On', mono: true, accessor: (r) => r.entryType || '' },
        {
          key: 'flagA',
          label: 'Preventive Maintenance?',
          accessor: (r) => (r.flagA ? 'Yes' : 'No'),
          render: (r) => <StatusBadge label={r.flagA ? 'YES' : 'NO'} />,
        },
        ...auditCols,
      ];
    }

    if (itemSubSection === 'GAUGE') {
      return [
        { key: 'name', label: 'Item Name', accessor: (r) => r.name },
        { key: 'category', label: 'Category', accessor: (r) => r.category || '' },
        { key: 'symbol', label: 'UOM', accessor: (r) => r.symbol || 'NOS' },
        { key: 'ledgerName', label: 'HSN Code', mono: true, accessor: (r) => r.ledgerName || '' },
        { key: 'numericA', label: 'GST (%)', align: 'right', mono: true, accessor: (r) => r.numericA ?? 0 },
        ...auditCols,
      ];
    }

    if (itemSubSection === 'MATERIAL_GRADE') {
      return [
        { key: 'name', label: 'Material Grade', accessor: (r) => r.name },
        { key: 'parentGroup', label: 'Scrap Group', accessor: (r) => r.parentGroup || '-' },
        {
          key: 'colorCode',
          label: 'Colour Code',
          accessor: (r) => r.colorCode || '',
          render: (r) =>
            r.colorCode ? (
              <span className="inline-flex items-center gap-1.5 font-semibold text-xs">
                <span className={`w-2.5 h-2.5 rounded-full ${GRADE_SWATCH[r.colorCode.toUpperCase()] || 'bg-slate-400'}`} />
                {r.colorCode}
              </span>
            ) : (
              <span className="text-[var(--gvpl-text-meta)]">-</span>
            ),
        },
      ];
    }

    // SCRAP_GROUP
    return [
      { key: 'name', label: 'Scrap Group Name', accessor: (r) => r.name },
      { key: 'symbol', label: 'Unit Name', accessor: (r) => r.symbol || 'NOS' },
    ];
  }, [itemSubSection, members]);

  const addLabels: Record<ItemMasterSection, string> = {
    ITEM_CATEGORY: 'Add Category',
    FINISH_GOODS: 'Add Finish Goods',
    VALVE_BOM: 'Add Valve BOM',
    PRODUCT_GROUP: 'Add Product Group',
    RAW_MATERIAL: 'Add Raw Material',
    CONSUMABLE: 'Add Consumable',
    SEMI_FINISH: 'Add Semi Finish',
    PACKING_MATERIAL: 'Add Packing Material',
    MACHINE: 'Add Machineries',
    GAUGE: 'Add Gauges Instruments',
    MATERIAL_GRADE: 'Add Material Grade',
    SCRAP_GROUP: 'Add Scrap Group',
  };

  const showDefaultsButton =
    isAdmin &&
    showSampleAndDefaultLoaders &&
    missingDefaultsCount > 0 &&
    (itemSubSection === 'ITEM_CATEGORY' || itemSubSection === 'MATERIAL_GRADE' || itemSubSection === 'SCRAP_GROUP');

  const handleToggleDiscontinued = async (row: ItemRecord) => {
    const nextStatus = isDiscontinuedItem(row.mfgStatus) ? 'Regular' : 'Discontinued';
    await saveRecord(
      FIRESTORE_COLLECTIONS.ITEMS,
      row.id,
      { mfgStatus: nextStatus },
      `Item Master (${activeDef.label})`,
      `${row.itemName} -> ${nextStatus}`
    );
  };

  return (
    <div className="space-y-4">
      {/* Quick 11-module horizontal tab bar (synced with collapsible sidebar submenu) */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {ITEM_MASTER_SECTIONS.map((sec) => {
            const active = itemSubSection === sec.id;
            return (
              <button
                key={sec.id}
                type="button"
                onClick={() => {
                  setItemSubSection(sec.id);
                  setStatusFilter('ALL');
                }}
                className={`px-2.5 py-1.5 text-xs font-semibold rounded-md border transition ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
                }`}
              >
                {sec.label} ({countForSection(sec.id)})
              </button>
            );
          })}
        </div>

        {showDefaultsButton && (
          <button
            type="button"
            disabled={seeding}
            onClick={() => void handleSeedDefaults()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] hover:opacity-90 disabled:opacity-50"
          >
            <Database className="w-3.5 h-3.5" />
            {seeding ? 'Loading Defaults...' : `Load ${missingDefaultsCount} Missing GVPL Defaults`}
          </button>
        )}
      </div>

      {/* Finish Goods Existing vs New Enquiry sub-tabs */}
      {itemSubSection === 'FINISH_GOODS' && (
        <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden bg-[var(--gvpl-card)]">
          <button
            type="button"
            onClick={() => setFgEnquiryTab('EXISTING')}
            className={`px-4 py-1.5 text-xs font-semibold transition ${
              fgEnquiryTab === 'EXISTING'
                ? 'bg-teal-700 text-white'
                : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            Existing ({fgCounts.existing})
          </button>
          <button
            type="button"
            onClick={() => setFgEnquiryTab('NEW_ENQUIRY')}
            className={`px-4 py-1.5 text-xs font-semibold border-l border-[var(--gvpl-border)] transition ${
              fgEnquiryTab === 'NEW_ENQUIRY'
                ? 'bg-teal-700 text-white'
                : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            New Enquiry ({fgCounts.enquiry})
          </button>
        </div>
      )}

      {/* Quick status & data-hygiene filter pills for inventory tabs */}
      {activeDef.source === 'ITEMS' && itemSubSection !== 'VALVE_BOM' && itemSubSection !== 'PRODUCT_GROUP' && (
        <div className="flex flex-wrap gap-1.5">
          {([
            ['ALL', `All (${statusCounts.all})`],
            ['ACTIVE', `Active (${statusCounts.active})`],
            ['LOW_SHORTAGE', `Low / Short (${statusCounts.low})`],
            ['MISSING_HSN', `No HSN (${statusCounts.missingHsn})`],
            ['DISCONTINUED', `Discontinued (${statusCounts.discontinued})`],
          ] as const).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setStatusFilter(key)}
              className={`px-2.5 py-1 text-[11px] font-semibold rounded-full border transition ${
                statusFilter === key
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      )}

      {/* Main DataGrid or Structured Valve BOM */}
      {itemSubSection === 'VALVE_BOM' ? (
        <ValveBomTab />
      ) : activeDef.source === 'ITEMS' ? (
        <DataGrid
          rows={itemRows}
          columns={itemColumns}
          windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.ITEMS]}
          onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.ITEMS)}
          onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.ITEMS, q)}
          addLabel={canWriteItem ? addLabels[itemSubSection] : undefined}
          onAdd={
            canWriteItem
              ? () => {
                  setEditingItem(null);
                  setItemModalOpen(true);
                }
              : undefined
          }
          onExport={(f) => {
            const extraHeaders =
              itemSubSection === 'PRODUCT_GROUP'
                ? []
                : ['Stock', 'WIP', 'Demand', 'PO Qty', 'MFG Status', 'Make/Brand', 'Packing Type'];
            exportToCsv(
              `GVPL_${itemSubSection}.csv`,
              [...itemColumns.map((c) => c.label), ...extraHeaders],
              f.map((r) => [
                ...itemColumns.map((c) => c.accessor(r)),
                ...(itemSubSection === 'PRODUCT_GROUP'
                  ? []
                  : [
                      r.stockQty ?? 0,
                      r.wipQty ?? 0,
                      r.demandQty ?? 0,
                      r.poQty ?? 0,
                      r.mfgStatus || '',
                      r.makeBrand || '',
                      r.packingType || '',
                    ]),
              ])
            );
          }}
          renderActions={(row) => (
            <AdaptiveRowActions
              actions={[
                {
                  id: 'where-used',
                  label: 'Where Used & Cross-Module Connections',
                  icon: <Layers className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-orange-500/15 text-orange-600 dark:text-orange-300',
                  onClick: () => setPreviewItem(row),
                },
                {
                  id: 'eng-workbench',
                  label: '6-Tab Engineering Workbench (Process, BOM, Packing, Rev, Inspection PDF)',
                  icon: <Wrench className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-teal-500/15 text-teal-700 dark:text-teal-300',
                  hidden: !(itemSubSection === 'FINISH_GOODS' || itemSubSection === 'SEMI_FINISH'),
                  onClick: () => setWorkbenchItem(row),
                },
                {
                  id: 'buy-indent',
                  label: 'Need to Buy — Raise Purchase Indent',
                  icon: <ShoppingCart className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-blue-500/15 text-blue-600 dark:text-blue-300',
                  hidden: !(itemSubSection !== 'PRODUCT_GROUP' && canWritePurchase),
                  onClick: () => requestPurchaseIndentForItem(row, undefined, 'Item Master'),
                },
                {
                  id: 'toggle-discont',
                  label: isDiscontinuedItem(row.mfgStatus) ? 'Reactivate Item' : 'Mark Discontinued',
                  shortLabel: isDiscontinuedItem(row.mfgStatus) ? 'Reactivate' : 'Discontinue',
                  inlineClassName: `px-2 py-1 rounded text-[10px] font-semibold border ${
                    isDiscontinuedItem(row.mfgStatus)
                      ? 'border-emerald-500/40 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                      : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:border-amber-500/50'
                  }`,
                  hidden: !(itemSubSection !== 'PRODUCT_GROUP' && canModifyItem),
                  onClick: () => void handleToggleDiscontinued(row),
                },
                {
                  id: 'edit-item',
                  label: `Edit ${row.itemName}`,
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-300',
                  hidden: !canModifyItem,
                  onClick: () => {
                    setEditingItem(row);
                    setItemModalOpen(true);
                  },
                },
                {
                  id: 'del-item',
                  label: `Delete ${row.itemName}`,
                  icon: <Trash2 className="w-3.5 h-3.5" />,
                  group: 'delete',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300',
                  hidden: !canDeleteItem,
                  onClick: () =>
                    void deleteRecord(FIRESTORE_COLLECTIONS.ITEMS, row.id, `Item Master (${activeDef.label})`, row.itemName),
                },
              ]}
            />
          )}
        />
      ) : (
        <DataGrid
          rows={configRows}
          columns={configColumns}
          windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.CONFIG_MASTERS]}
          onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.CONFIG_MASTERS)}
          onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, q)}
          addLabel={canWriteItem ? addLabels[itemSubSection] : undefined}
          onAdd={
            canWriteItem
              ? () => {
                  setEditingCfg(null);
                  setCfgModalOpen(true);
                }
              : undefined
          }
          onExport={(f) =>
            exportToCsv(
              `GVPL_${itemSubSection}.csv`,
              configColumns.map((c) => c.label),
              f.map((r) => configColumns.map((c) => c.accessor(r)))
            )
          }
          renderActions={(row) => (
            <AdaptiveRowActions
              inlineLeading={
                itemSubSection === 'MACHINE' && row.expenseNames ? (
                  <span
                    title={`Processes: ${row.expenseNames}`}
                    className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-700 dark:text-cyan-300"
                  >
                    <ClipboardCheck className="w-3.5 h-3.5" />
                  </span>
                ) : undefined
              }
              actions={[
                {
                  id: 'machine-pm',
                  label: 'Schedule Machine PM Activity',
                  shortLabel: 'Machine Activity',
                  icon: <Wrench className="w-3 h-3" />,
                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/25',
                  hidden: !(itemSubSection === 'MACHINE' && canWriteMaintenance),
                  onClick: () => setPmMachine(row),
                },
                {
                  id: 'edit-cfg',
                  label: `Edit ${row.name}`,
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-300',
                  hidden: !canModifyItem,
                  onClick: () => {
                    setEditingCfg(row);
                    setCfgModalOpen(true);
                  },
                },
                {
                  id: 'del-cfg',
                  label: `Delete ${row.name}`,
                  icon: <Trash2 className="w-3.5 h-3.5" />,
                  group: 'delete',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300',
                  hidden: !canDeleteItem,
                  onClick: () =>
                    void deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, row.id, `Item Master (${activeDef.label})`, row.name),
                },
              ]}
            />
          )}
        />
      )}

      {/* Inventory Item Add/Edit Modal */}
      {activeDef.source === 'ITEMS' && itemSubSection !== 'VALVE_BOM' && (
        <ItemInventoryModal
          open={itemModalOpen}
          section={itemSubSection as ItemRecord['itemType']}
          defaultEnquiryStatus={fgEnquiryTab}
          editing={editingItem}
          onClose={() => setItemModalOpen(false)}
        />
      )}

      {/* Config-backed Item Master Add/Edit Modal */}
      {activeDef.source === 'CONFIG' && (
        <ItemConfigMasterModal
          open={cfgModalOpen}
          masterType={itemSubSection as 'ITEM_CATEGORY' | 'MACHINE' | 'GAUGE' | 'MATERIAL_GRADE' | 'SCRAP_GROUP'}
          editing={editingCfg}
          onClose={() => setCfgModalOpen(false)}
        />
      )}

      {/* BOM / Thumbnail Detail Inspector Modal */}
      <Modal
        open={Boolean(previewItem)}
        onClose={() => setPreviewItem(null)}
        title={previewItem ? `${previewItem.itemName}` : 'Item Detail'}
        maxWidthClass="max-w-lg"
      >
        {previewItem && (
          <div className="space-y-3 text-xs">
            {previewItem.imageThumb && (
              <div className="flex justify-center items-center h-60 p-2 rounded-md border border-[var(--gvpl-border)] bg-white">
                <img src={previewItem.imageThumb} alt={previewItem.itemName} width={224} height={224} loading="lazy" decoding="async" className="max-h-56 w-auto rounded object-contain" />
              </div>
            )}
            <div className="grid grid-cols-2 gap-2 text-[var(--gvpl-text-sec)]">
              <div><strong>Code:</strong> <span className="font-mono">{previewItem.itemCode || '-'}</span></div>
              <div><strong>Category:</strong> {previewItem.category || '-'}</div>
              <div><strong>Material Grade:</strong> {previewItem.materialGrade || '-'}</div>
              <div><strong>HSN / GST:</strong> <span className="font-mono">{previewItem.hsnCode || '-'} ({previewItem.gstPercent}%)</span></div>
              {parseGroupNames(previewItem.groupName).length > 0 && (
                <div className="col-span-2 space-y-1">
                  <strong>Product Groups / Kits:</strong>
                  <div className="flex flex-wrap gap-1.5">
                    {parseGroupNames(previewItem.groupName).map((g) => (
                      <span
                        key={g}
                        className="px-2 py-0.5 rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-semibold"
                      >
                        {g}
                      </span>
                    ))}
                  </div>
                </div>
              )}
              {previewItem.customerName && <div className="col-span-2"><strong>Customer:</strong> {previewItem.customerName}</div>}
              {previewItem.remark && <div className="col-span-2"><strong>Remark:</strong> {previewItem.remark}</div>}
            </div>
            {previewItem.bomSummary && (
              <div className="rounded-md border border-[var(--gvpl-border)] overflow-hidden">
                <div className="px-3 py-1.5 bg-[var(--gvpl-header)] font-semibold">
                  {previewItem.itemType === 'PRODUCT_GROUP' ? 'Group Kit BOM Components' : 'Direct Valve BOM Components'}
                </div>
                <div className="divide-y divide-[var(--gvpl-border)]">
                  {parseBomLines(previewItem.bomSummary).map((line, i) => (
                    <div key={i} className="px-3 py-1.5 flex items-center justify-between">
                      <span>{i + 1}. {line.itemName}</span>
                      <span className="font-mono font-bold">Qty {line.qty}</span>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {(() => {
              const nm = previewItem.itemName.trim().toLowerCase();
              const parentBoms = items.filter(
                (other) =>
                  other.id !== previewItem.id &&
                  (parseBomLines(other.bomSummary).some((l) => l.itemName.trim().toLowerCase() === nm) ||
                    (previewItem.itemType === 'PRODUCT_GROUP' &&
                      parseGroupNames(other.groupName).some((g) => g.trim().toLowerCase() === nm)))
              );
              const linkedPurchase = purchaseDocs.filter(
                (p) =>
                  p.itemName.trim().toLowerCase() === nm ||
                  (p.lineItemsText || '').toLowerCase().includes(nm)
              );
              const linkedPrcs = prcOrders.filter((p) => p.productName.trim().toLowerCase() === nm);
              const linkedSales = salesDocs.filter((s) => (s.itemsJson || '').toLowerCase().includes(nm));
              const linkedStore = storeTxns.filter((st) => st.itemName.trim().toLowerCase() === nm);
              return (
                <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                  <div className="font-bold text-[var(--gvpl-text)]">Where Used & Cross-Module Connections</div>
                  <div className="grid grid-cols-1 gap-1 text-[11px] text-[var(--gvpl-text-sec)]">
                    <div>
                      <strong>Parent BOMs / Kits:</strong>{' '}
                      {parentBoms.length > 0 ? parentBoms.map((b) => b.itemName).join(', ') : 'None'}
                    </div>
                    <div>
                      <strong>Purchase Indents / RFQs / POs:</strong>{' '}
                      {linkedPurchase.length > 0
                        ? `${linkedPurchase.length} (${linkedPurchase.slice(0, 3).map((d) => `${d.docType} ${d.docNo}`).join(', ')})`
                        : 'None'}
                    </div>
                    <div>
                      <strong>Production PRCs:</strong>{' '}
                      {linkedPrcs.length > 0 ? `${linkedPrcs.length} (${linkedPrcs.slice(0, 3).map((p) => p.prcNo).join(', ')})` : 'None'}
                    </div>
                    <div>
                      <strong>Sales SE / SQ / SO:</strong>{' '}
                      {linkedSales.length > 0 ? `${linkedSales.length} (${linkedSales.slice(0, 3).map((s) => s.docNo).join(', ')})` : 'None'}
                    </div>
                    <div>
                      <strong>Store Ledger Movements:</strong> {linkedStore.length} transactions
                    </div>
                  </div>
                  <div className="flex flex-wrap gap-2 pt-2 border-t border-[var(--gvpl-border)]">
                    {previewItem.itemType !== 'PRODUCT_GROUP' && canWritePurchase && (
                      <button
                        type="button"
                        onClick={() => {
                          const target = previewItem;
                          setPreviewItem(null);
                          requestPurchaseIndentForItem(target, undefined, 'Item Inspector');
                        }}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
                      >
                        <ShoppingCart className="w-3.5 h-3.5" /> Need to Buy — Raise Indent
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => {
                        setPreviewItem(null);
                        setStoreSubSection('STOCK_REGISTER');
                        setDestination('STORE');
                      }}
                      className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold hover:border-[var(--gvpl-accent)]"
                    >
                      Stock Register
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setPreviewItem(null);
                        setPermissionTargetKey('rpt:store:bill_of_material');
                        setDestination('REPORTS');
                      }}
                      className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold hover:border-[var(--gvpl-accent)]"
                    >
                      BOM Cost Report
                    </button>
                  </div>
                </div>
              );
            })()}
          </div>
        )}
      </Modal>

      <ItemDetailWorkbenchModal
        open={Boolean(workbenchItem)}
        item={workbenchItem}
        onClose={() => setWorkbenchItem(null)}
      />

      <MachineActivityModal
        open={Boolean(pmMachine)}
        machine={pmMachine}
        onClose={() => setPmMachine(null)}
      />
    </div>
  );
};
