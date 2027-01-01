import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRightCircle,
  CheckCircle2,
  ClipboardCheck,
  Database,
  Download,
  Edit3,
  Flame,
  History,
  Layers,
  MapPin,
  PackageMinus,
  PackagePlus,
  Plus,
  Printer,
  QrCode,
  RotateCcw,
  Search,
  ShieldCheck,
  ShoppingBag,
  Trash2,
  Truck,
  Wrench,
  XCircle,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, KpiCard } from '../components/UiPrimitives';
import { exportToCsv } from '../lib/csv';
import { safeLower } from '../lib/cloudSanitizer';
import { openOfficialGvplGrnPrint, openOfficialGvplIirTagPrint, openOfficialOutChallanPrint } from '../lib/storePrint';
import { computeClientForgingLedger } from '../lib/enterpriseEngines';
import { isStoreOrQcIbr } from '../lib/ibrEngine';
import {
  buildStoreRbacCapabilities,
  getPendingStoreReturnQty,
  isPoEligibleForGrn,
  isStockVerificationPosted,
} from '../lib/storeValidation';
import { ThermalLabelModal } from '../components/ThermalLabelModal';
import type { ThermalLabelPayload } from '../lib/thermalLabelsAndMtcPrint';
import {
  parseStoreLineItems,
  STORE_ITEM_TYPE_FILTERS,
  STORE_SECTIONS,
} from '../data/storeCatalog';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import {
  FIRESTORE_COLLECTIONS,
  type ItemRecord,
  type PrcRecord,
  type PurchaseDocRecord,
  type StoreTxnRecord,
} from '../types/erp';
import {
  StoreGrnFormModal,
  StoreInspectionModal,
  StoreIssueFormModal,
  StoreReturnModal,
} from './StoreGrnAndIssueModals';
import {
  ItemHistoryModal,
  ManualRejectionModal,
  OpeningStockModal,
  OutChallanModal,
  StockVerifyModal,
  StoreLocationModal,
  StorePurchaseRequestModal,
} from './StoreOtherModals';
import { StorePhase4Tab } from './StorePhase4Tabs';
import { SevenWarehouseLedgerPanel } from '../components/EnterpriseSopAndWarehouse';
import { parseStoreWarehouseMeta } from '../lib/enterpriseUpgradeEngine';

const Badge: React.FC<{ tone?: 'emerald' | 'amber' | 'rose' | 'blue' | 'slate'; children: React.ReactNode }> = ({
  tone = 'slate',
  children,
}) => {
  const cls =
    tone === 'emerald'
      ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
      : tone === 'amber'
      ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
      : tone === 'rose'
      ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/30'
      : tone === 'blue'
      ? 'bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/30'
      : 'bg-slate-500/15 text-slate-700 dark:text-slate-300 border-slate-500/30';
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-semibold border ${cls}`}>
      {children}
    </span>
  );
};

const EmptyState: React.FC<{ title: string; subtitle: string }> = ({ title, subtitle }) => (
  <div className="py-10 px-4 text-center">
    <div className="text-xs font-bold text-[var(--gvpl-text)]">{title}</div>
    <div className="text-[11px] text-[var(--gvpl-text-meta)] mt-1">{subtitle}</div>
  </div>
);

const Toolbar: React.FC<{
  search: string;
  onSearch: (v: string) => void;
  placeholder: string;
  actions?: React.ReactNode;
}> = ({ search, onSearch, placeholder, actions }) => (
  <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
    <div className="relative">
      <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
      <input
        value={search}
        onChange={(e) => onSearch(e.target.value)}
        placeholder={placeholder}
        className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
      />
    </div>
    {actions && <div className="flex items-center gap-2">{actions}</div>}
  </div>
);

export const StoreView: React.FC = () => {
  const {
    storeSubSection,
    setStoreSubSection,
    storeTxns,
    allStoreTxns,
    items,
    parties,
    purchaseDocs,
    allPurchaseDocs,
    allPrcOrders,
    dispatchRecords,
    gateAndAuditRecords,
    companyInfo,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    deleteRecord,
    deleteStoreTxnWithReversal,
    reverseWorkflowRecord,
    saveRecord,
    approveStockVerification,
    syncItemOperationalCounters,
    seedStoreDefaults,
    showSampleAndDefaultLoaders,
    notify,
    setDestination,
    setPurchaseSubSection,
    setAgentDraftAction,
    agentDraftAction,
    navigateToIbr,
  } = useErp();

  const rbac = buildStoreRbacCapabilities({
    isAdmin,
    canWrite: canWriteModule('Store'),
    canModify: canModifyModule('Store'),
    canDelete: canDeleteModule('Store'),
  });
  const canDeleteStore = rbac.canDeleteStore;

  const [search, setSearch] = useState('');
  const [seeding, setSeeding] = useState(false);

  // Sub-tabs matching GVPL ERP screenshots
  const [stockTypeFilter, setStockTypeFilter] = useState('ALL');
  const [stockBalanceFilter, setStockBalanceFilter] = useState<'ALL' | 'WITH_STOCK' | 'ZERO'>('ALL');
  const [grnTab, setGrnTab] = useState<'PENDING_PO' | 'PENDING' | 'COMPLETED'>('COMPLETED');
  const [rmIssueTab, setRmIssueTab] = useState<'PRC_MATERIAL' | 'ISSUED' | 'PENDING_RETURN'>('ISSUED');
  const [toolTab, setToolTab] = useState<'ISSUED' | 'PENDING_RETURN'>('ISSUED');
  const [inspTab, setInspTab] = useState<'PENDING' | 'COMPLETE'>('PENDING');
  const [prTab, setPrTab] = useState<'PENDING' | 'COMPLETED' | 'CLOSED'>('PENDING');
  const [verifyTypeFilter, setVerifyTypeFilter] = useState('ALL');

  // Modal states
  const [locModalOpen, setLocModalOpen] = useState(false);
  const [editingLoc, setEditingLoc] = useState<StoreTxnRecord | null>(null);
  const [historyItem, setHistoryItem] = useState<ItemRecord | null>(null);

  const [grnModalOpen, setGrnModalOpen] = useState(false);
  const [editingGrn, setEditingGrn] = useState<StoreTxnRecord | null>(null);
  const [grnFromPo, setGrnFromPo] = useState<PurchaseDocRecord | null>(null);

  const [issueModalOpen, setIssueModalOpen] = useState(false);
  const [issueMode, setIssueMode] = useState<'RM_ISSUE' | 'TOOL_ISSUE'>('RM_ISSUE');
  const [issueForPrc, setIssueForPrc] = useState<PrcRecord | null>(null);
  const [issuePrefillItemName, setIssuePrefillItemName] = useState<string | null>(null);
  const [issuePrefillQty, setIssuePrefillQty] = useState<number | null>(null);
  const [returnTarget, setReturnTarget] = useState<StoreTxnRecord | null>(null);

  useEffect(() => {
    if (!agentDraftAction || agentDraftAction.type !== 'OPEN_STORE_ISSUE') return;
    const p = agentDraftAction.payload || {};
    const prcNoStr = typeof p.prcNo === 'string' ? p.prcNo : '';
    const itemStr = typeof p.itemName === 'string' ? p.itemName : '';
    const qtyNum = Number(p.qty || 0);
    const matchedPrc = prcNoStr
      ? allPrcOrders.find((o) => o.prcNo.trim().toLowerCase() === prcNoStr.trim().toLowerCase()) || null
      : null;
    setStoreSubSection('RM_ISSUE');
    setIssueMode('RM_ISSUE');
    setIssueForPrc(matchedPrc);
    setIssuePrefillItemName(itemStr || null);
    setIssuePrefillQty(qtyNum > 0 ? qtyNum : null);
    setIssueModalOpen(true);
    setAgentDraftAction(null);
  }, [agentDraftAction, allPrcOrders, setAgentDraftAction, setStoreSubSection]);

  const [inspectTarget, setInspectTarget] = useState<StoreTxnRecord | null>(null);
  const [prModalOpen, setPrModalOpen] = useState(false);
  const [verifyItem, setVerifyItem] = useState<ItemRecord | null>(null);
  const [rejectionModalOpen, setRejectionModalOpen] = useState(false);
  const [openingModalOpen, setOpeningModalOpen] = useState(false);
  const [editingOpening, setEditingOpening] = useState<StoreTxnRecord | null>(null);

  const [outChallanOpen, setOutChallanOpen] = useState(false);
  const [editingOutChallan, setEditingOutChallan] = useState<StoreTxnRecord | null>(null);
  const [thermalLabels, setThermalLabels] = useState<ThermalLabelPayload[]>([]);

  const q = search.trim().toLowerCase();

  const clientForgingRows = useMemo(
    () =>
      computeClientForgingLedger(allStoreTxns, allPrcOrders, dispatchRecords).filter(
        (r) => !q || `${r.customerName} ${r.itemName} ${r.latestHeatNo}`.toLowerCase().includes(q)
      ),
    [allStoreTxns, allPrcOrders, dispatchRecords, q]
  );

  // Partition store transactions by type
  const locations = useMemo(() => storeTxns.filter((t) => t.txnType === 'STORE_LOCATION'), [storeTxns]);
  const grns = useMemo(() => storeTxns.filter((t) => t.txnType === 'GRN'), [storeTxns]);
  const rmIssues = useMemo(() => storeTxns.filter((t) => t.txnType === 'RM_ISSUE'), [storeTxns]);
  const toolIssues = useMemo(() => storeTxns.filter((t) => t.txnType === 'TOOL_ISSUE'), [storeTxns]);
  const inspections = useMemo(() => storeTxns.filter((t) => t.txnType === 'INSPECTION'), [storeTxns]);
  const verifications = useMemo(() => storeTxns.filter((t) => t.txnType === 'STOCK_VERIFICATION'), [storeTxns]);
  const rejections = useMemo(() => storeTxns.filter((t) => t.txnType === 'MANUAL_REJECTION'), [storeTxns]);
  const openings = useMemo(() => storeTxns.filter((t) => t.txnType === 'OPENING_STOCK'), [storeTxns]);
  const outChallans = useMemo(() => storeTxns.filter((t) => t.txnType === 'OUT_CHALLAN'), [storeTxns]);

  // Cross-module: Approved Purchase Orders pending GRN receipt (strict Approved PO only)
  const pendingPoRows = useMemo(() => {
    return allPurchaseDocs
      .filter((p) => p.docType === 'PO')
      .map((po) => {
        const lines = parsePurchaseLineItems(po);
        const openLines = lines.filter((l) => !l.shortClosed);
        const totalOrd = openLines.reduce((s, l) => s + (Number(l.qty) || 0), 0);
        const totalRec = openLines.reduce((s, l) => s + (Number(l.receiveQty) || 0), 0);
        const totalPend = Math.max(0, Number((totalOrd - totalRec).toFixed(3)));
        return { po, lines, totalOrd, totalRec, totalPend, eligible: isPoEligibleForGrn(po, lines) };
      })
      .filter((row) => row.eligible && row.totalPend > 0)
      .filter(
        (row) =>
          !q ||
          safeLower(row.po.docNo).includes(q) ||
          safeLower(row.po.partyName).includes(q) ||
          safeLower(row.po.itemName).includes(q)
      );
  }, [allPurchaseDocs, q]);

  // Cross-module: Live Purchase Requests (Purchase Indents in purchase_orders)
  const purchaseRequests = useMemo(
    () => purchaseDocs.filter((p) => p.docType === 'INDENT'),
    [purchaseDocs]
  );

  // Cross-module: Active PRCs for RM/SF Issue -> PRC Material tab
  const activePrcs = useMemo(
    () =>
      allPrcOrders
        .filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED')
        .filter(
          (p) =>
            !q ||
            safeLower(p.prcNo).includes(q) ||
            safeLower(p.productName).includes(q) ||
            safeLower(p.customerName).includes(q)
        ),
    [allPrcOrders, q]
  );

  // Filtered Stock Register items (Live from Item Master!)
  const filteredStockItems = useMemo(() => {
    return items.filter((it) => {
      if (stockTypeFilter !== 'ALL' && it.itemType !== stockTypeFilter) return false;
      if (stockBalanceFilter === 'WITH_STOCK' && (it.stockQty || 0) <= 0) return false;
      if (stockBalanceFilter === 'ZERO' && (it.stockQty || 0) > 0) return false;
      if (
        q &&
        !`${it.itemCode} ${it.itemName} ${it.itemType} ${it.category} ${it.materialGrade}`
          .toLowerCase()
          .includes(q)
      ) {
        return false;
      }
      return true;
    });
  }, [items, stockTypeFilter, stockBalanceFilter, q]);

  const filteredVerifyItems = useMemo(() => {
    return items.filter((it) => {
      if (verifyTypeFilter !== 'ALL' && it.itemType !== verifyTypeFilter) return false;
      if (q && !`${it.itemCode} ${it.itemName} ${it.itemType}`.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [items, verifyTypeFilter, q]);

  const handleSeedDefaults = async () => {
    if (seeding) return;
    setSeeding(true);
    try {
      await seedStoreDefaults();
    } finally {
      setSeeding(false);
    }
  };

  const handleMarkGrnCompleted = async (grn: StoreTxnRecord) => {
    try {
      const wasQuarantined =
        String(grn.status || '').toUpperCase() === 'PENDING' && (Number(grn.acceptedQty) || 0) <= 0;
      const lines = parseStoreLineItems(grn);
      const totalAccepted = Number(grn.qty || 0);
      const updatedGrn: StoreTxnRecord = {
        ...grn,
        acceptedQty: (grn.acceptedQty || 0) > 0 ? grn.acceptedQty : totalAccepted,
        status: 'COMPLETED',
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        grn.id,
        updatedGrn as unknown as Record<string, unknown>,
        'GRN Complete',
        grn.docNo
      );
      if (wasQuarantined) {
        const affectedItems = Array.from(
          new Set(
            [grn.itemName, ...lines.map((ln) => ln.itemName)]
              .map((s) => s.trim())
              .filter(Boolean)
          )
        );
        await syncItemOperationalCounters({
          storeTxns: storeTxns.map((t) => (t.id === grn.id ? updatedGrn : t)),
          reconcileStockItemNames: affectedItems,
        });
      }
      notify(`GRN ${grn.docNo} marked Completed${wasQuarantined ? ' and released to Store stock' : ''}.`, 'success');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to update GRN status.', 'error');
    }
  };

  const handleSendGrnToInspection = async (grn: StoreTxnRecord) => {
    try {
      const inspDocNo = `IIR/${grn.docNo.replace(/^GI\//, '')}`;
      const existingIir = allStoreTxns.find(
        (t) =>
          t.txnType === 'INSPECTION' &&
          (t.docNo.trim().toLowerCase() === inspDocNo.toLowerCase() ||
            (t.challanInvNo || '').trim().toLowerCase() === grn.docNo.trim().toLowerCase())
      );
      if (existingIir) {
        notify(`Inspection ${existingIir.docNo} already exists for ${grn.docNo}.`, 'info');
        setStoreSubSection('INSPECTION');
        setInspTab(existingIir.status === 'COMPLETED' ? 'COMPLETE' : 'PENDING');
        return;
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        null,
        {
          txnType: 'INSPECTION',
          docNo: inspDocNo,
          txnDate: grn.txnDate,
          grnType: grn.grnType || 'Purchase',
          partyName: grn.partyName,
          poNo: grn.poNo,
          prcNo: '',
          challanInvNo: grn.docNo,
          challanInvDate: grn.txnDate,
          itemName: grn.itemName,
          itemCategory: grn.itemCategory || 'RAW_MATERIAL',
          uom: grn.uom || 'NOS',
          location: grn.location || 'Raw Material Area',
          rack: grn.rack || 'RM A-1',
          heatBatchNo: grn.heatBatchNo || '',
          qty: grn.qty,
          returnQty: 0,
          acceptedQty: 0,
          rejectedQty: 0,
          stockBefore: 0,
          price: grn.price || 0,
          returnable: false,
          finalStore: false,
          issuedTo: '',
          lineItemsText: grn.lineItemsText || '',
          status: 'PENDING',
          remark: `Queued from ${grn.docNo}`,
        },
        'Store Inspection',
        inspDocNo
      );
      notify(`Queued ${grn.docNo} into Store Inspection.`, 'success');
      setStoreSubSection('INSPECTION');
      setInspTab('PENDING');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to queue inspection.', 'error');
    }
  };

  const lowStockCount = items.filter((i) => i.minStockQty > 0 && i.stockQty <= i.minStockQty).length;
  const pendingInspCount = inspections.filter((i) => i.status !== 'COMPLETED').length;
  const pendingReturnCount =
    rmIssues.filter((t) => t.returnable && getPendingStoreReturnQty(t) > 0.001).length +
    toolIssues.filter((t) => t.returnable && getPendingStoreReturnQty(t) > 0.001).length +
    outChallans.filter((t) => t.returnable && getPendingStoreReturnQty(t) > 0.001).length;

  const activeSecMeta = STORE_SECTIONS.find((s) => s.id === storeSubSection) || STORE_SECTIONS[1];

  return (
    <div className="space-y-4">
      {/* KPI Summary Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3">
        <KpiCard title="Item Master SKUs" value={items.length} subtitle={`${lowStockCount} low stock`} icon={<Layers className="w-4 h-4" />} />
        <KpiCard title="GRNs Recorded" value={grns.length} subtitle={`${pendingPoRows.length} POs pending receipt`} icon={<PackagePlus className="w-4 h-4" />} />
        <KpiCard title="Pending Inspection" value={pendingInspCount} subtitle={`${inspections.length} total IIRs`} icon={<ClipboardCheck className="w-4 h-4" />} />
        <KpiCard title="Pending Returns" value={pendingReturnCount} subtitle={`${rmIssues.length} RM • ${toolIssues.length} Tool`} icon={<RotateCcw className="w-4 h-4" />} />
        <KpiCard title="Store Locations" value={locations.length} subtitle={`${outChallans.length} Out Challans`} icon={<MapPin className="w-4 h-4" />} />
      </div>

      {/* Sub-module Horizontal Strip (Mirrors Left Sidebar Store Submenu) */}
      <div className="flex flex-wrap items-center justify-between gap-2 p-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <div className="flex flex-wrap items-center gap-1">
          {STORE_SECTIONS.map((sec) => {
            const active = storeSubSection === sec.id;
            const badgeCount =
              sec.id === 'GRN'
                ? pendingPoRows.length
                : sec.id === 'INSPECTION'
                ? pendingInspCount
                : sec.id === 'PURCHASE_REQUEST'
                ? purchaseRequests.filter((p) => p.status === 'PENDING').length
                : sec.id === 'PHYSICAL_AUDIT'
                ? gateAndAuditRecords.filter((g) => g.recordType === 'STOCK_AUDIT' && g.approvalStatus === 'PENDING').length
                : 0;
            return (
              <button
                key={sec.id}
                type="button"
                onClick={() => {
                  setStoreSubSection(sec.id);
                  setSearch('');
                }}
                className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md text-xs font-semibold transition ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                    : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                <span>{sec.shortLabel}</span>
                {badgeCount > 0 && (
                  <span
                    className={`px-1.5 py-0.2 rounded-full text-[10px] font-bold ${
                      active ? 'bg-white/25 text-white' : 'bg-amber-500/20 text-amber-700 dark:text-amber-300'
                    }`}
                  >
                    {badgeCount}
                  </span>
                )}
              </button>
            );
          })}
        </div>

        {showSampleAndDefaultLoaders && rbac.canLoadStoreDefaults && (
          <button
            type="button"
            disabled={seeding}
            onClick={() => void handleSeedDefaults()}
            title="Load authentic GVPL Store Locations, Opening Stock, and Sample GRNs (GI/26-27/1..8)"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)] disabled:opacity-60"
          >
            <Database className="w-3.5 h-3.5" />
            {seeding ? 'Loading...' : 'Load GVPL Store Defaults'}
          </button>
        )}
      </div>

      {/* ======================== 0. 7-WAREHOUSE ENTERPRISE LEDGER ======================== */}
      {storeSubSection === 'WAREHOUSE_LEDGER' && <SevenWarehouseLedgerPanel />}

      {/* ======================== 1. STORE LOCATION ======================== */}
      {storeSubSection === 'STORE_LOCATION' && (
        <div className="space-y-3">
          <Toolbar
            search={search}
            onSearch={setSearch}
            placeholder="Search store name, area, or rack code..."
            actions={
              rbac.canWriteStore ? (
                <button
                  type="button"
                  onClick={() => {
                    setEditingLoc(null);
                    setLocModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Store Location
                </button>
              ) : undefined
            }
          />
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center w-12">#</th>
                  <th className="px-3 py-2.5 text-left">Store Name</th>
                  <th className="px-3 py-2.5 text-left">Area / Section</th>
                  <th className="px-3 py-2.5 text-left">Rack / Bin</th>
                  <th className="px-3 py-2.5 text-center">Final Store</th>
                  <th className="px-3 py-2.5 text-left">Remark</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {locations
                  .filter((l) => !q || `${l.itemName} ${l.location} ${l.rack} ${l.remark}`.toLowerCase().includes(q))
                  .map((loc, idx) => (
                    <tr key={loc.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-semibold text-[var(--gvpl-text)] flex items-center gap-1.5">
                        <MapPin className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
                        {loc.itemName}
                      </td>
                      <td className="px-3 py-2">{loc.location}</td>
                      <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{loc.rack || '-'}</td>
                      <td className="px-3 py-2 text-center">
                        <Badge tone={loc.finalStore ? 'emerald' : 'slate'}>{loc.finalStore ? 'Yes' : 'No'}</Badge>
                      </td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{loc.remark || '-'}</td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'bin-label',
                              label: 'Print Thermal Rack Bin Sticker (50x25mm / 100x50mm)',
                              shortLabel: 'Bin Label',
                              icon: <QrCode className="w-3 h-3" />,
                              inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                              onClick: () =>
                                setThermalLabels([
                                  {
                                    title: loc.itemName,
                                    code: loc.rack || loc.docNo,
                                    subtitle: loc.location,
                                    qtyOrSpec: loc.finalStore ? 'FINAL STORE BIN' : 'RACK BIN TAG',
                                    footerNote: 'GVPL STORE RACK LABEL',
                                  },
                                ]),
                            },
                            {
                              id: 'edit-loc',
                              label: 'Edit Location',
                              icon: <Edit3 className="w-3.5 h-3.5" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)] text-[var(--gvpl-accent)]',
                              hidden: !rbac.canModifyStore,
                              onClick: () => {
                                setEditingLoc(loc);
                                setLocModalOpen(true);
                              },
                            },
                            {
                              id: 'del-loc',
                              label: 'Delete Location',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !canDeleteStore,
                              onClick: () =>
                                void deleteRecord(
                                  FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
                                  loc.id,
                                  'Store Location',
                                  loc.rack || loc.itemName
                                ),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {locations.length === 0 && (
              <EmptyState
                title="No Store Locations yet"
                subtitle={
                  showSampleAndDefaultLoaders
                    ? 'Add racks/bins or click Load GVPL Store Defaults.'
                    : 'Add racks and store bins using Add Store Location.'
                }
              />
            )}
          </div>
        </div>
      )}

      {/* ======================== 2. STOCK REGISTER + ITEM HISTORY ======================== */}
      {storeSubSection === 'STOCK_REGISTER' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
            <div className="flex flex-wrap items-center gap-2">
              <div className="relative">
                <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search item code, name, or grade..."
                  className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
                />
              </div>
              <select
                value={stockTypeFilter}
                onChange={(e) => setStockTypeFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              >
                {STORE_ITEM_TYPE_FILTERS.map((f) => (
                  <option key={f.value} value={f.value}>
                    {f.label}
                  </option>
                ))}
              </select>
              <select
                value={stockBalanceFilter}
                onChange={(e) => setStockBalanceFilter(e.target.value as 'ALL' | 'WITH_STOCK' | 'ZERO')}
                className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              >
                <option value="ALL">All Stock Balances</option>
                <option value="WITH_STOCK">Stock &gt; 0 Only</option>
                <option value="ZERO">Zero / Out of Stock</option>
              </select>
            </div>
            <div className="flex items-center gap-2">
              {rbac.canManageOpeningStock && (
                <button
                  type="button"
                  onClick={() => {
                    setEditingOpening(null);
                    setOpeningModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)]"
                >
                  <Layers className="w-3.5 h-3.5" /> Opening Stock
                </button>
              )}
              <button
                type="button"
                onClick={() =>
                  exportToCsv(
                    'GVPL_Stock_Register.csv',
                    ['#', 'Item Code', 'Item Name', 'Item Type', 'UOM', 'Min Stock', 'Stock Qty', 'Rate'],
                    filteredStockItems.map((it, i) => [
                      i + 1,
                      it.itemCode,
                      it.itemName,
                      it.itemType,
                      it.uom,
                      it.minStockQty,
                      it.stockQty,
                      it.price,
                    ])
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
              >
                <Download className="w-3.5 h-3.5" /> Excel CSV
              </button>
            </div>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center w-12">#</th>
                  <th className="px-3 py-2.5 text-left">Item Code</th>
                  <th className="px-3 py-2.5 text-left">Item Description</th>
                  <th className="px-3 py-2.5 text-left">Type / Grade</th>
                  <th className="px-3 py-2.5 text-center">UOM</th>
                  <th className="px-3 py-2.5 text-right">Stock Qty</th>
                  <th className="px-3 py-2.5 text-center">Status</th>
                  <th className="px-3 py-2.5 text-right">Ledger</th>
                </tr>
              </thead>
              <tbody>
                {filteredStockItems.map((it, idx) => {
                  const isLow = it.minStockQty > 0 && it.stockQty <= it.minStockQty;
                  return (
                    <tr key={it.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-mono text-[var(--gvpl-accent)] font-semibold">{it.itemCode || '-'}</td>
                      <td className="px-3 py-2 font-semibold text-[var(--gvpl-text)]">{it.itemName}</td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">
                        {it.itemType.replace(/_/g, ' ')} {it.materialGrade ? `• ${it.materialGrade}` : ''}
                      </td>
                      <td className="px-3 py-2 text-center font-mono">{it.uom || 'NOS'}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold text-sm">
                        {Number(it.stockQty || 0).toFixed(3)}
                      </td>
                      <td className="px-3 py-2 text-center">
                        {it.stockQty <= 0 ? (
                          <Badge tone="rose">Out of Stock</Badge>
                        ) : isLow ? (
                          <Badge tone="amber">Low (Min {it.minStockQty})</Badge>
                        ) : (
                          <Badge tone="emerald">Healthy</Badge>
                        )}
                      </td>
                      <td className="px-3 py-2 text-right">
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => setHistoryItem(it)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] hover:opacity-90"
                          >
                            <History className="w-3 h-3" /> History
                          </button>
                          {rbac.canWriteStore && (
                            <button
                              type="button"
                              onClick={() => setVerifyItem(it)}
                              className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
                              title="Verify Physical Stock"
                            >
                              Verify
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
            {filteredStockItems.length === 0 && (
              <EmptyState
                title="No matching items in Stock Register"
                subtitle="Items added in Item Master automatically appear here live."
              />
            )}
          </div>
        </div>
      )}

      {/* ======================== 3. GRN (GATE RECEIPT NOTE) ======================== */}
      {storeSubSection === 'GRN' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
              {(
                [
                  { id: 'PENDING_PO', label: `Pending PO (${pendingPoRows.length})` },
                  { id: 'PENDING', label: `Pending GRN (${grns.filter((g) => g.status === 'PENDING').length})` },
                  { id: 'COMPLETED', label: `Completed GRN (${grns.filter((g) => g.status !== 'PENDING').length})` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setGrnTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold ${
                    grnTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white'
                      : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-2">
              <div className="relative">
                <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search GI no, PO, supplier, item, batch..."
                  className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-64"
                />
              </div>
              {rbac.canWriteStore && (
                <button
                  type="button"
                  onClick={() => {
                    setEditingGrn(null);
                    setGrnFromPo(null);
                    setGrnModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <PackagePlus className="w-3.5 h-3.5" /> Add GRN
                </button>
              )}
            </div>
          </div>

          {grnTab === 'PENDING_PO' ? (
            <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
              <table className="w-full text-xs border-collapse">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                    <th className="px-3 py-2.5 text-center">#</th>
                    <th className="px-3 py-2.5 text-left">PO No. &amp; Date</th>
                    <th className="px-3 py-2.5 text-left">Supplier Name</th>
                    <th className="px-3 py-2.5 text-left">Items Summary</th>
                    <th className="px-3 py-2.5 text-right">Order Qty</th>
                    <th className="px-3 py-2.5 text-right">Received</th>
                    <th className="px-3 py-2.5 text-right">Pending</th>
                    <th className="px-3 py-2.5 text-right">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {pendingPoRows.map((row, idx) => (
                    <tr key={row.po.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2">
                        <div className="font-mono font-bold text-[var(--gvpl-accent)]">{row.po.docNo}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">{row.po.docDate}</div>
                      </td>
                      <td className="px-3 py-2 font-semibold">{row.po.partyName}</td>
                      <td className="px-3 py-2">
                        <div>{row.lines[0]?.itemName || row.po.itemName}</div>
                        {row.lines.length > 1 && (
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">+{row.lines.length - 1} more items</div>
                        )}
                      </td>
                      <td className="px-3 py-2 text-right font-mono">{row.totalOrd.toFixed(3)}</td>
                      <td className="px-3 py-2 text-right font-mono text-emerald-600">{row.totalRec.toFixed(3)}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold text-amber-600">{row.totalPend.toFixed(3)}</td>
                      <td className="px-3 py-2 text-right">
                        {rbac.canWriteStore && (
                          <button
                            type="button"
                            onClick={() => {
                              setEditingGrn(null);
                              setGrnFromPo(row.po);
                              setGrnModalOpen(true);
                            }}
                            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                          >
                            <ArrowRightCircle className="w-3.5 h-3.5" /> Create GRN
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {pendingPoRows.length === 0 && (
                <EmptyState
                  title="No Pending Purchase Orders for GRN"
                  subtitle="Approved POs created in Purchase automatically appear here for 1-click Gate Inward."
                />
              )}
            </div>
          ) : (
            <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
              <table className="w-full text-xs border-collapse">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                    <th className="px-3 py-2.5 text-center">#</th>
                    <th className="px-3 py-2.5 text-left">GI No. &amp; Date</th>
                    <th className="px-3 py-2.5 text-left">Supplier / Challan</th>
                    <th className="px-3 py-2.5 text-left">Item &amp; Batch</th>
                    <th className="px-3 py-2.5 text-left">PO No. / Rack</th>
                    <th className="px-3 py-2.5 text-right">Qty</th>
                    <th className="px-3 py-2.5 text-right">Actions &amp; Prints</th>
                  </tr>
                </thead>
                <tbody>
                  {grns
                    .filter((g) => (grnTab === 'PENDING' ? g.status === 'PENDING' : g.status !== 'PENDING'))
                    .filter(
                      (g) =>
                        !q ||
                        `${g.docNo} ${g.partyName} ${g.itemName} ${g.poNo} ${g.heatBatchNo} ${g.challanInvNo}`
                          .toLowerCase()
                          .includes(q)
                    )
                    .map((g, idx) => {
                      const lines = parseStoreLineItems(g);
                      const whMeta = parseStoreWarehouseMeta(g);
                      return (
                        <tr key={g.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                          <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                          <td className="px-3 py-2">
                            <div className="font-mono font-bold text-[var(--gvpl-accent)]">{g.docNo}</div>
                            <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                              {g.txnDate} • {g.grnType || 'Purchase'}
                            </div>
                            <div className="mt-0.5 flex flex-wrap gap-1">
                              <Badge tone={whMeta.warehouseBucket === 'QUARANTINE' ? 'amber' : 'emerald'}>
                                {whMeta.warehouseBucket}
                              </Badge>
                              {whMeta.testCertNo && <Badge tone="blue">MTC: {whMeta.testCertNo}</Badge>}
                            </div>
                          </td>
                          <td className="px-3 py-2">
                            <div className="font-semibold">{g.partyName || '-'}</div>
                            <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                              Challan: {g.challanInvNo || '-'} {g.challanInvDate ? `(${g.challanInvDate})` : ''}
                            </div>
                          </td>
                          <td className="px-3 py-2">
                            <div className="font-medium">{g.itemName}</div>
                            <div className="text-[11px] font-mono text-[var(--gvpl-text-sec)]">
                              Batch: {g.heatBatchNo || '-'} {lines.length > 1 ? `(+${lines.length - 1} items)` : ''}
                            </div>
                          </td>
                          <td className="px-3 py-2">
                            <div className="font-mono text-[11px]">{g.poNo || 'Direct'}</div>
                            <div className="text-[11px] text-[var(--gvpl-text-meta)]">{g.rack || g.location || '-'}</div>
                          </td>
                          <td className="px-3 py-2 text-right font-mono font-bold">
                            {Number(g.qty || 0).toFixed(3)} <span className="text-[10px] font-normal">{g.uom || 'NOS'}</span>
                          </td>
                          <td className="px-3 py-2 text-right">
                            <AdaptiveRowActions
                              align="right"
                              actions={[
                                {
                                  id: 'grn-pdf',
                                  label: 'Official GVPL Gate Receipt Note (GRN) A4 PDF',
                                  shortLabel: 'GRN PDF',
                                  icon: <Printer className="w-3 h-3" />,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-blue-600 text-white hover:bg-blue-700',
                                  onClick: () => openOfficialGvplGrnPrint(g, companyInfo, parties),
                                },
                                {
                                  id: 'grn-tag',
                                  label: 'Print Thermal Heat/QR Tag (50x25mm / 100x50mm)',
                                  shortLabel: 'Thermal Tag',
                                  icon: <QrCode className="w-3 h-3" />,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                                  onClick: () =>
                                    setThermalLabels([
                                      {
                                        title: g.itemName,
                                        code: g.docNo,
                                        subtitle: g.partyName,
                                        heatOrBatch: g.heatBatchNo || 'BATCH-NA',
                                        qtyOrSpec: `${Number(g.qty || 0).toFixed(2)} ${g.uom} | Rack: ${g.rack || g.location}`,
                                        dateText: g.txnDate,
                                        footerNote: `GVPL GRN HEAT TAG (${g.status})`,
                                      },
                                    ]),
                                },
                                {
                                  id: 'complete-grn',
                                  label: 'Mark GRN Completed',
                                  shortLabel: 'Complete',
                                  inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold border border-emerald-500 text-emerald-600',
                                  hidden: !(rbac.canModifyStore && g.status === 'PENDING'),
                                  onClick: () => void handleMarkGrnCompleted(g),
                                },
                                {
                                  id: 'queue-insp',
                                  label: 'Queue into Store Inspection',
                                  icon: <ClipboardCheck className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)] text-amber-600',
                                  hidden: !rbac.canModifyStore,
                                  onClick: () => void handleSendGrnToInspection(g),
                                },
                                {
                                  id: 'log-ibr',
                                  label: 'Log GRN Forging/Raw Material into Quality -> IBR MTC Vault',
                                  shortLabel: 'Log IBR',
                                  icon: <Flame className="w-3 h-3" />,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/25',
                                  hidden: !isStoreOrQcIbr(g.itemName, g.remark, items, g.poNo),
                                  onClick: () =>
                                    navigateToIbr({
                                      targetTab: 'INTAKE',
                                      certDate: g.challanInvDate || g.txnDate,
                                      heatNo: g.heatBatchNo || '',
                                      invoiceNo: g.challanInvNo || g.docNo,
                                      qty: Number(g.qty || 0),
                                      description: g.itemName,
                                      sourceModule: 'STORE_GRN',
                                      docUrl: '',
                                    }),
                                },
                                {
                                  id: 'edit-grn',
                                  label: 'Edit GRN',
                                  icon: <Edit3 className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)] text-[var(--gvpl-accent)]',
                                  hidden: !rbac.canModifyStore,
                                  onClick: () => {
                                    setEditingGrn(g);
                                    setGrnFromPo(null);
                                    setGrnModalOpen(true);
                                  },
                                },
                                {
                                  id: 'rev-grn',
                                  label: `Reverse Stage (${g.docNo})`,
                                  icon: <RotateCcw className="w-3.5 h-3.5" />,
                                  group: 'reverse',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                                  hidden: !(rbac.canModifyStore && String(g.status || 'PENDING').toUpperCase() !== 'PENDING'),
                                  onClick: () =>
                                    void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, g.id, 'Store GRN', g.docNo),
                                },
                                {
                                  id: 'del-grn',
                                  label: 'Delete GRN (Reverses Stock)',
                                  icon: <Trash2 className="w-3.5 h-3.5" />,
                                  group: 'delete',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                                  hidden: !canDeleteStore,
                                  onClick: () => void deleteStoreTxnWithReversal(g, 'GRN'),
                                },
                              ]}
                            />
                          </td>
                        </tr>
                      );
                    })}
                </tbody>
              </table>
              {grns.filter((g) => (grnTab === 'PENDING' ? g.status === 'PENDING' : g.status !== 'PENDING')).length === 0 && (
                <EmptyState title="No GRN records in this tab" subtitle="Create a direct GRN or receive from Pending PO." />
              )}
            </div>
          )}
        </div>
      )}

      {/* ======================== 4. RM / SF ISSUE ======================== */}
      {storeSubSection === 'RM_ISSUE' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
              {(
                [
                  { id: 'PRC_MATERIAL', label: `PRC Material (${activePrcs.length})` },
                  { id: 'ISSUED', label: `Issued (${rmIssues.length})` },
                  {
                    id: 'PENDING_RETURN',
                    label: `Pending Return (${rmIssues.filter((t) => t.returnable && getPendingStoreReturnQty(t) > 0.001).length})`,
                  },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setRmIssueTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold ${
                    rmIssueTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white'
                      : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-2">
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search PRC, item, batch, or operator..."
                className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-60"
              />
              {rbac.canWriteStore && (
                <button
                  type="button"
                  onClick={() => {
                    setIssueMode('RM_ISSUE');
                    setIssueForPrc(null);
                    setIssuePrefillItemName(null);
                    setIssuePrefillQty(null);
                    setIssueModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <PackageMinus className="w-3.5 h-3.5" /> Issue Material
                </button>
              )}
            </div>
          </div>

          {rmIssueTab === 'PRC_MATERIAL' ? (
            <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
              <table className="w-full text-xs border-collapse">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                    <th className="px-3 py-2.5 text-center">#</th>
                    <th className="px-3 py-2.5 text-left">PRC No.</th>
                    <th className="px-3 py-2.5 text-left">Product / Assembly</th>
                    <th className="px-3 py-2.5 text-left">Customer</th>
                    <th className="px-3 py-2.5 text-right">PRC Qty</th>
                    <th className="px-3 py-2.5 text-center">Stage</th>
                    <th className="px-3 py-2.5 text-right">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {activePrcs.map((prc, idx) => (
                    <tr key={prc.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{prc.prcNo}</td>
                      <td className="px-3 py-2 font-semibold">{prc.productName}</td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{prc.customerName || '-'}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold">{prc.qty}</td>
                      <td className="px-3 py-2 text-center">
                        <Badge tone="blue">{prc.currentStage}</Badge>
                      </td>
                      <td className="px-3 py-2 text-right">
                        {rbac.canWriteStore && (
                          <button
                            type="button"
                            onClick={() => {
                              setIssueMode('RM_ISSUE');
                              setIssueForPrc(prc);
                              setIssueModalOpen(true);
                            }}
                            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                          >
                            <ArrowRightCircle className="w-3.5 h-3.5" /> Issue RM/SF
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {activePrcs.length === 0 && (
                <EmptyState title="No active PRCs waiting for material" subtitle="Active PRCs from Production appear here automatically." />
              )}
            </div>
          ) : (
            <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
              <table className="w-full text-xs border-collapse">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                    <th className="px-3 py-2.5 text-center">#</th>
                    <th className="px-3 py-2.5 text-left">Issue No. &amp; Date</th>
                    <th className="px-3 py-2.5 text-left">PRC / Issued To</th>
                    <th className="px-3 py-2.5 text-left">Item &amp; Batch</th>
                    <th className="px-3 py-2.5 text-right">Issued</th>
                    <th className="px-3 py-2.5 text-right">Returned</th>
                    <th className="px-3 py-2.5 text-center">Status</th>
                    <th className="px-3 py-2.5 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {rmIssues
                    .filter((t) => (rmIssueTab === 'PENDING_RETURN' ? t.returnable && getPendingStoreReturnQty(t) > 0.001 : true))
                    .filter(
                      (t) =>
                        !q || `${t.docNo} ${t.prcNo} ${t.itemName} ${t.issuedTo} ${t.heatBatchNo}`.toLowerCase().includes(q)
                    )
                    .map((t, idx) => {
                      const whMeta = parseStoreWarehouseMeta(t);
                      const isMrPending = t.status === 'PENDING' || Boolean(whMeta.mrNo && !whMeta.mivNo);
                      return (
                      <tr key={t.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                        <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                        <td className="px-3 py-2">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{t.docNo}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">{t.txnDate}</div>
                          <div className="mt-0.5 flex flex-wrap gap-1">
                            {whMeta.mrNo && <Badge tone="amber">MR: {whMeta.mrNo}</Badge>}
                            {whMeta.mivNo && <Badge tone="emerald">MIV: {whMeta.mivNo}</Badge>}
                            <Badge tone="blue">{whMeta.receiverType || whMeta.warehouseBucket}</Badge>
                          </div>
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-semibold">{t.issuedTo || '-'}</div>
                          {t.prcNo && <div className="text-[11px] font-mono text-[var(--gvpl-accent)]">{t.prcNo}</div>}
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-medium">{t.itemName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                            {t.rack || t.location} • {t.heatBatchNo || '-'}
                          </div>
                        </td>
                        <td className="px-3 py-2 text-right font-mono font-bold">{Number(t.qty || 0).toFixed(3)}</td>
                        <td className="px-3 py-2 text-right font-mono text-emerald-600">{Number(t.returnQty || 0).toFixed(3)}</td>
                        <td className="px-3 py-2 text-center">
                          <Badge tone={t.status === 'PENDING_RETURN' || isMrPending ? 'amber' : 'emerald'}>{t.status}</Badge>
                        </td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ret-rm',
                                label: `Return ${t.docNo}`,
                                shortLabel: 'Return',
                                icon: <RotateCcw className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white',
                                hidden: !(rbac.canModifyStore && t.returnable && getPendingStoreReturnQty(t) > 0.001),
                                onClick: () => setReturnTarget(t),
                              },
                              {
                                id: 'rev-rm',
                                label: `Reverse Stage (${t.docNo})`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                                hidden: !(rbac.canModifyStore && String(t.status || 'PENDING').toUpperCase() !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, t.id, 'RM Issue', t.docNo),
                              },
                              {
                                id: 'del-rm',
                                label: 'Delete RM Issue (Restores Stock)',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                                hidden: !canDeleteStore,
                                onClick: () => void deleteStoreTxnWithReversal(t, 'RM Issue'),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                      );
                    })}
                </tbody>
              </table>
              {rmIssues.length === 0 && (
                <EmptyState title="No RM/SF Issues yet" subtitle="Issue raw material directly or from a Production PRC." />
              )}
            </div>
          )}
        </div>
      )}

      {/* ======================== 5. TOOL ISSUE ======================== */}
      {storeSubSection === 'TOOL_ISSUE' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
              {(
                [
                  { id: 'ISSUED', label: `Issued Tools (${toolIssues.length})` },
                  {
                    id: 'PENDING_RETURN',
                    label: `Pending Return (${toolIssues.filter((t) => t.returnable && getPendingStoreReturnQty(t) > 0.001).length})`,
                  },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setToolTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold ${
                    toolTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white'
                      : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-2">
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search tool, operator, batch..."
                className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-56"
              />
              {rbac.canWriteStore && (
                <button
                  type="button"
                  onClick={() => {
                    setIssueMode('TOOL_ISSUE');
                    setIssueForPrc(null);
                    setIssueModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <Wrench className="w-3.5 h-3.5" /> Issue Tool
                </button>
              )}
            </div>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Issue No. &amp; Date</th>
                  <th className="px-3 py-2.5 text-left">Tool / Consumable</th>
                  <th className="px-3 py-2.5 text-left">Issued To</th>
                  <th className="px-3 py-2.5 text-right">Issued</th>
                  <th className="px-3 py-2.5 text-right">Returned / Split</th>
                  <th className="px-3 py-2.5 text-center">Returnable</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {toolIssues
                  .filter((t) => (toolTab === 'PENDING_RETURN' ? t.returnable && getPendingStoreReturnQty(t) > 0.001 : true))
                  .filter((t) => !q || `${t.docNo} ${t.itemName} ${t.issuedTo}`.toLowerCase().includes(q))
                  .map((t, idx) => (
                    <tr key={t.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2">
                        <div className="font-mono font-bold text-[var(--gvpl-accent)]">{t.docNo}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">{t.txnDate}</div>
                      </td>
                      <td className="px-3 py-2 font-semibold">{t.itemName}</td>
                      <td className="px-3 py-2">{t.issuedTo || '-'}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold">{t.qty}</td>
                      <td className="px-3 py-2 text-right font-mono text-emerald-600">
                        <div>{t.returnQty || 0}</div>
                        {((t.missedQty || 0) > 0 || (t.rejectedQty || 0) > 0 || (t.scrapQty || 0) > 0) && (
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                            M:{t.missedQty || 0} B:{t.rejectedQty || 0} S:{t.scrapQty || 0}
                          </div>
                        )}
                      </td>
                      <td className="px-3 py-2 text-center">
                        <Badge tone={t.returnable ? 'amber' : 'slate'}>{t.returnable ? 'Yes' : 'No'}</Badge>
                      </td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'ret-tool',
                              label: `Return ${t.docNo}`,
                              shortLabel: 'Return',
                              icon: <RotateCcw className="w-3 h-3" />,
                              inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white',
                              hidden: !(rbac.canModifyStore && t.returnable && getPendingStoreReturnQty(t) > 0.001),
                              onClick: () => setReturnTarget(t),
                            },
                            {
                              id: 'rev-tool',
                              label: `Reverse Stage (${t.docNo})`,
                              icon: <RotateCcw className="w-3.5 h-3.5" />,
                              group: 'reverse',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                              hidden: !(rbac.canModifyStore && String(t.status || 'PENDING').toUpperCase() !== 'PENDING'),
                              onClick: () =>
                                void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, t.id, 'Tool Issue', t.docNo),
                            },
                            {
                              id: 'del-tool',
                              label: 'Delete Tool Issue (Restores Stock)',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !canDeleteStore,
                              onClick: () => void deleteStoreTxnWithReversal(t, 'Tool Issue'),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {toolIssues.length === 0 && (
              <EmptyState title="No Tool Issues recorded" subtitle="Issue cutting tools or consumables to shop-floor operators." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 6. STORE INSPECTION ======================== */}
      {storeSubSection === 'INSPECTION' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
              {(
                [
                  { id: 'PENDING', label: `Pending (${inspections.filter((i) => i.status !== 'COMPLETED').length})` },
                  { id: 'COMPLETE', label: `Complete (${inspections.filter((i) => i.status === 'COMPLETED').length})` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setInspTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold ${
                    inspTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white'
                      : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search IIR, item, supplier, batch..."
              className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-64"
            />
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">IIR / Ref No.</th>
                  <th className="px-3 py-2.5 text-left">Supplier</th>
                  <th className="px-3 py-2.5 text-left">Item &amp; Batch</th>
                  <th className="px-3 py-2.5 text-right">Received</th>
                  <th className="px-3 py-2.5 text-right">OK Qty</th>
                  <th className="px-3 py-2.5 text-right">Missed / Rej / Scrap</th>
                  <th className="px-3 py-2.5 text-right">Action</th>
                </tr>
              </thead>
              <tbody>
                {inspections
                  .filter((i) => (inspTab === 'PENDING' ? i.status !== 'COMPLETED' : i.status === 'COMPLETED'))
                  .filter((i) => !q || `${i.docNo} ${i.itemName} ${i.partyName} ${i.heatBatchNo}`.toLowerCase().includes(q))
                  .map((ins, idx) => (
                    <tr key={ins.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2">
                        <div className="font-mono font-bold text-[var(--gvpl-accent)]">{ins.docNo}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">{ins.txnDate}</div>
                      </td>
                      <td className="px-3 py-2 font-medium">{ins.partyName || '-'}</td>
                      <td className="px-3 py-2">
                        <div className="font-semibold">{ins.itemName}</div>
                        <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                          Batch: {ins.heatBatchNo || '-'} • {ins.rack || ins.location || '-'}
                        </div>
                      </td>
                      <td className="px-3 py-2 text-right font-mono font-bold">{ins.qty}</td>
                      <td className="px-3 py-2 text-right font-mono text-emerald-600">{ins.acceptedQty || 0}</td>
                      <td className="px-3 py-2 text-right font-mono text-rose-600">
                        {ins.rejectedQty || 0}
                        {((ins.missedQty || 0) > 0 || (ins.scrapQty || 0) > 0) && (
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                            M:{ins.missedQty || 0} S:{ins.scrapQty || 0}
                          </div>
                        )}
                      </td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'inspect-store',
                              label: `Inspect ${ins.docNo}`,
                              shortLabel: 'Inspect',
                              icon: <CheckCircle2 className="w-3 h-3" />,
                              inlineClassName: 'inline-flex items-center gap-1 px-3 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                              hidden: !(ins.status !== 'COMPLETED' && rbac.canModifyStore),
                              onClick: () => setInspectTarget(ins),
                            },
                            {
                              id: 'override-insp',
                              label: 'Admin Override Completed Inspection',
                              shortLabel: 'Override',
                              inlineClassName: 'px-2.5 py-1 rounded text-[11px] font-semibold border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 hover:bg-amber-500/20',
                              hidden: !(ins.status === 'COMPLETED' && rbac.canOverrideCompletedInspection),
                              onClick: () => setInspectTarget(ins),
                            },
                            {
                              id: 'qc-ok-tag',
                              label: `Print QC Ok Tag (${ins.docNo})`,
                              shortLabel: 'QC Ok Tag',
                              icon: <QrCode className="w-3 h-3" />,
                              inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-blue-600 text-white',
                              hidden: ins.status !== 'COMPLETED',
                              onClick: () => openOfficialGvplIirTagPrint(ins, companyInfo),
                            },
                            {
                              id: 'rev-insp',
                              label: `Reverse Stage (${ins.docNo})`,
                              icon: <RotateCcw className="w-3.5 h-3.5" />,
                              group: 'reverse',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                              hidden: !(rbac.canModifyStore && String(ins.status || 'PENDING').toUpperCase() !== 'PENDING'),
                              onClick: () =>
                                void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, ins.id, 'Store Inspection', ins.docNo),
                            },
                            {
                              id: 'del-insp',
                              label: `Delete ${ins.docNo}`,
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !canDeleteStore,
                              onClick: () => void deleteStoreTxnWithReversal(ins, 'Inspection'),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {inspections.filter((i) => (inspTab === 'PENDING' ? i.status !== 'COMPLETED' : i.status === 'COMPLETED')).length === 0 && (
              <EmptyState title="No Store Inspections in this tab" subtitle="Queue any GRN into Store Inspection to record Accepted/Rejected quantities." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 7. PURCHASE REQUEST (SYNCED WITH PURCHASE INDENT) ======================== */}
      {storeSubSection === 'PURCHASE_REQUEST' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
              {(
                [
                  { id: 'PENDING', label: `Pending (${purchaseRequests.filter((p) => p.status === 'PENDING').length})` },
                  { id: 'COMPLETED', label: `Completed (${purchaseRequests.filter((p) => p.status === 'COMPLETED' || p.status === 'APPROVED').length})` },
                  { id: 'CLOSED', label: `Closed (${purchaseRequests.filter((p) => p.status === 'CLOSED' || p.status === 'REJECTED').length})` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setPrTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold ${
                    prTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white'
                      : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <div className="relative">
                <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search PR no, item, remark..."
                  className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] w-52"
                />
              </div>
              <button
                type="button"
                onClick={() => {
                  setDestination('PURCHASE');
                  setPurchaseSubSection('PURCHASE_INDENT');
                }}
                className="px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]"
              >
                Open in Purchase Module →
              </button>
              {rbac.canWriteStore && (
                <button
                  type="button"
                  onClick={() => setPrModalOpen(true)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <ShoppingBag className="w-3.5 h-3.5" /> Add Purchase Request
                </button>
              )}
            </div>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Request No.</th>
                  <th className="px-3 py-2.5 text-left">Date</th>
                  <th className="px-3 py-2.5 text-left">Item Name</th>
                  <th className="px-3 py-2.5 text-right">Req Qty</th>
                  <th className="px-3 py-2.5 text-center">Required By</th>
                  <th className="px-3 py-2.5 text-center">Status</th>
                  <th className="px-3 py-2.5 text-left">Remark</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {purchaseRequests
                  .filter((p) => {
                    if (prTab === 'PENDING') return p.status === 'PENDING';
                    if (prTab === 'COMPLETED') return p.status === 'COMPLETED' || p.status === 'APPROVED';
                    return p.status === 'CLOSED' || p.status === 'REJECTED' || p.status === 'SHORT_CLOSE';
                  })
                  .filter((p) => !q || `${p.docNo} ${p.itemName} ${p.remark}`.toLowerCase().includes(q))
                  .map((pr, idx) => (
                    <tr key={pr.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{pr.docNo}</td>
                      <td className="px-3 py-2 font-mono">{pr.docDate}</td>
                      <td className="px-3 py-2 font-semibold">{pr.itemName}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold">
                        {pr.orderQty} {pr.uom || 'NOS'}
                      </td>
                      <td className="px-3 py-2 text-center font-mono">{pr.deliveryDate || '-'}</td>
                      <td className="px-3 py-2 text-center">
                        <Badge tone={pr.status === 'PENDING' ? 'amber' : pr.status === 'CLOSED' || pr.status === 'SHORT_CLOSE' ? 'slate' : 'emerald'}>
                          {pr.status}
                        </Badge>
                      </td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{pr.remark || '-'}</td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'close-pr',
                              label: 'Close Purchase Request',
                              shortLabel: 'Close',
                              inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] hover:border-slate-500',
                              hidden: !(rbac.canModifyStore && pr.status === 'PENDING'),
                              onClick: () =>
                                void saveRecord(
                                  FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
                                  pr.id,
                                  { ...pr, status: 'CLOSED' },
                                  'Store Purchase Request',
                                  `${pr.docNo} Closed`
                                ),
                            },
                            {
                              id: 'rev-pr',
                              label: `Reverse Stage (${pr.docNo})`,
                              icon: <RotateCcw className="w-3.5 h-3.5" />,
                              group: 'reverse',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                              hidden: !(rbac.canModifyStore && pr.status !== 'PENDING'),
                              onClick: () =>
                                void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, pr.id, 'Purchase Request', pr.docNo),
                            },
                            {
                              id: 'del-pr',
                              label: 'Delete Purchase Request',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !canDeleteStore,
                              onClick: () =>
                                void deleteRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, pr.id, 'Purchase Request', pr.docNo),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {purchaseRequests.length === 0 && (
              <EmptyState
                title="No Purchase Requests yet"
                subtitle="Requests added here appear immediately inside Purchase -> Purchase Indent for RFQ/PO conversion."
              />
            )}
          </div>
        </div>
      )}

      {/* ======================== 8. STOCK VERIFICATION ======================== */}
      {storeSubSection === 'STOCK_VERIFICATION' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
            <div className="flex items-center gap-2">
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search item to physically verify..."
                className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
              />
              <select
                value={verifyTypeFilter}
                onChange={(e) => setVerifyTypeFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              >
                {STORE_ITEM_TYPE_FILTERS.map((f) => (
                  <option key={f.value} value={f.value}>
                    {f.label}
                  </option>
                ))}
              </select>
            </div>
            <div className="text-xs text-[var(--gvpl-text-meta)]">
              {verifications.length} verification adjustments logged
            </div>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Item Code</th>
                  <th className="px-3 py-2.5 text-left">Item Name</th>
                  <th className="px-3 py-2.5 text-left">Item Type</th>
                  <th className="px-3 py-2.5 text-right">System Stock</th>
                  <th className="px-3 py-2.5 text-right">Action</th>
                </tr>
              </thead>
              <tbody>
                {filteredVerifyItems.map((it, idx) => (
                  <tr key={it.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                    <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                    <td className="px-3 py-2 font-mono text-[var(--gvpl-accent)]">{it.itemCode || '-'}</td>
                    <td className="px-3 py-2 font-semibold">{it.itemName}</td>
                    <td className="px-3 py-2">{it.itemType.replace(/_/g, ' ')}</td>
                    <td className="px-3 py-2 text-right font-mono font-bold">
                      {Number(it.stockQty || 0).toFixed(3)} {it.uom}
                    </td>
                    <td className="px-3 py-2 text-right">
                      {rbac.canWriteStore && (
                        <button
                          type="button"
                          onClick={() => setVerifyItem(it)}
                          className="px-3 py-1 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                        >
                          Verify Stock
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3.5 py-2 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 shrink-0" />
            <span>
              <strong>Zero-Trust Stock Verification:</strong> Store submissions stay <b>PENDING</b> Admin approval until Admin clicks <b>Approve</b> to post variance to Item Master stock.
            </span>
          </div>

          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <div className="px-3 py-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-xs font-bold">
              Verification History &amp; Admin Approvals ({verifications.length})
            </div>
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2 text-left">Doc No. &amp; Date</th>
                  <th className="px-3 py-2 text-left">Item &amp; Rack</th>
                  <th className="px-3 py-2 text-right">Register</th>
                  <th className="px-3 py-2 text-right">Physical</th>
                  <th className="px-3 py-2 text-right">Variance</th>
                  <th className="px-3 py-2 text-center">Status</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {verifications
                  .filter((v) => !q || `${v.docNo} ${v.itemName} ${v.status} ${v.remark}`.toLowerCase().includes(q))
                  .map((v) => {
                    const sysQ = Number(v.stockBefore || 0);
                    const phyQ = Number(v.qty || 0);
                    const diff = Number((phyQ - sysQ).toFixed(3));
                    const posted = isStockVerificationPosted(v);
                    const isRejected = String(v.status || '').toUpperCase() === 'REJECTED';
                    const isPending = !posted && !isRejected;
                    return (
                      <tr key={v.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                        <td className="px-3 py-2">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{v.docNo}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">{v.txnDate}</div>
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-semibold">{v.itemName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{v.rack || v.location}</div>
                        </td>
                        <td className="px-3 py-2 text-right font-mono">{sysQ}</td>
                        <td className="px-3 py-2 text-right font-mono font-bold">{phyQ}</td>
                        <td className={`px-3 py-2 text-right font-mono font-bold ${diff >= 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
                          {diff >= 0 ? `+${diff}` : diff}
                        </td>
                        <td className="px-3 py-2 text-center">
                          <Badge tone={posted ? 'emerald' : isRejected ? 'rose' : 'amber'}>{v.status}</Badge>
                          {v.issuedTo && <div className="text-[10px] text-[var(--gvpl-text-meta)]">{v.issuedTo}</div>}
                        </td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'approve-sv',
                                label: `Approve ${v.docNo}`,
                                shortLabel: 'Approve',
                                icon: <CheckCircle2 className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold',
                                hidden: !(rbac.canApproveStockAdjustment && isPending),
                                onClick: () => void approveStockVerification(v, true),
                              },
                              {
                                id: 'reject-sv',
                                label: `Reject ${v.docNo}`,
                                shortLabel: 'Reject',
                                icon: <XCircle className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded border border-rose-400 text-rose-600 text-[11px] font-semibold',
                                hidden: !(rbac.canApproveStockAdjustment && isPending),
                                onClick: () => void approveStockVerification(v, false),
                              },
                              {
                                id: 'rev-sv',
                                label: `Reverse Stage (${v.docNo})`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                                hidden: !(rbac.canApproveStockAdjustment && String(v.status || 'PENDING').toUpperCase() !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, v.id, 'Stock Verification', v.docNo),
                              },
                              {
                                id: 'del-sv',
                                label: 'Delete Verification (Admin Only)',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                                hidden: !(rbac.isAdmin && canDeleteStore),
                                onClick: () => void deleteStoreTxnWithReversal(v, 'Stock Verification'),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })}
              </tbody>
            </table>
            {verifications.length === 0 && (
              <EmptyState title="No Stock Verifications logged" subtitle="Click Verify Stock above to submit physical counts." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 9. MANUAL REJECTION ======================== */}
      {storeSubSection === 'MANUAL_REJECTION' && (
        <div className="space-y-3">
          <Toolbar
            search={search}
            onSearch={setSearch}
            placeholder="Search rejection no, item, batch, reason..."
            actions={
              rbac.canWriteStore ? (
                <button
                  type="button"
                  onClick={() => setRejectionModalOpen(true)}
                  className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-rose-600 text-white"
                >
                  <XCircle className="w-3.5 h-3.5" /> Add Manual Rejection
                </button>
              ) : undefined
            }
          />
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Rej No. &amp; Date</th>
                  <th className="px-3 py-2.5 text-left">Item Name</th>
                  <th className="px-3 py-2.5 text-left">Rack / Batch</th>
                  <th className="px-3 py-2.5 text-right">Rejected Qty</th>
                  <th className="px-3 py-2.5 text-left">Reason</th>
                  <th className="px-3 py-2.5 text-right">Delete</th>
                </tr>
              </thead>
              <tbody>
                {rejections
                  .filter((r) => !q || `${r.docNo} ${r.itemName} ${r.heatBatchNo} ${r.remark}`.toLowerCase().includes(q))
                  .map((r, idx) => (
                    <tr key={r.id} className="border-t border-[var(--gvpl-border)]">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2">
                        <div className="font-mono font-bold text-rose-600">{r.docNo}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">{r.txnDate}</div>
                      </td>
                      <td className="px-3 py-2 font-semibold">{r.itemName}</td>
                      <td className="px-3 py-2 font-mono text-[11px]">
                        {r.rack || r.location} / {r.heatBatchNo || '-'}
                      </td>
                      <td className="px-3 py-2 text-right font-mono font-bold text-rose-600">
                        -{Number(r.rejectedQty || r.qty || 0).toFixed(3)}
                      </td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{r.remark || '-'}</td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'del-rej',
                              label: 'Delete Rejection (Restores Stock)',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !canDeleteStore,
                              onClick: () => void deleteStoreTxnWithReversal(r, 'Manual Rejection'),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {rejections.length === 0 && (
              <EmptyState title="No Manual Rejections" subtitle="Record scrapped or damaged stock to auto-deduct from Item Master." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 10. OPENING STOCK ======================== */}
      {storeSubSection === 'OPENING_STOCK' && (
        <div className="space-y-3">
          {!rbac.canManageOpeningStock && (
            <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3.5 py-2 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 shrink-0" />
              <span>Opening Stock balances are controlled by Admin only (Read-only view).</span>
            </div>
          )}
          <Toolbar
            search={search}
            onSearch={setSearch}
            placeholder="Search item, rack, or batch..."
            actions={
              rbac.canManageOpeningStock ? (
                <button
                  type="button"
                  onClick={() => {
                    setEditingOpening(null);
                    setOpeningModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Opening Stock
                </button>
              ) : undefined
            }
          />
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Doc No. &amp; Date</th>
                  <th className="px-3 py-2.5 text-left">Item Name</th>
                  <th className="px-3 py-2.5 text-left">Store Location / Rack</th>
                  <th className="px-3 py-2.5 text-left">Batch No.</th>
                  <th className="px-3 py-2.5 text-right">Opening Qty</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {openings
                  .filter((o) => !q || `${o.docNo} ${o.itemName} ${o.rack} ${o.heatBatchNo}`.toLowerCase().includes(q))
                  .map((o, idx) => (
                    <tr key={o.id} className="border-t border-[var(--gvpl-border)]">
                      <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                      <td className="px-3 py-2">
                        <div className="font-mono font-bold text-[var(--gvpl-accent)]">{o.docNo}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">{o.txnDate}</div>
                      </td>
                      <td className="px-3 py-2 font-semibold">{o.itemName}</td>
                      <td className="px-3 py-2">
                        {o.location} • <span className="font-mono">{o.rack}</span>
                      </td>
                      <td className="px-3 py-2 font-mono">{o.heatBatchNo || 'OP-01'}</td>
                      <td className="px-3 py-2 text-right font-mono font-bold text-emerald-600">
                        +{Number(o.qty || 0).toFixed(3)}
                      </td>
                      <td className="px-3 py-2 text-right">
                        <AdaptiveRowActions
                          align="right"
                          actions={[
                            {
                              id: 'edit-open',
                              label: 'Edit Opening Stock (Admin Only)',
                              icon: <Edit3 className="w-3.5 h-3.5" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)] text-[var(--gvpl-accent)]',
                              hidden: !rbac.canManageOpeningStock,
                              onClick: () => {
                                setEditingOpening(o);
                                setOpeningModalOpen(true);
                              },
                            },
                            {
                              id: 'del-open',
                              label: 'Delete Opening Stock (Reverses Stock)',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                              hidden: !rbac.canManageOpeningStock,
                              onClick: () => void deleteStoreTxnWithReversal(o, 'Opening Stock'),
                            },
                          ]}
                        />
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
            {openings.length === 0 && (
              <EmptyState title="No Opening Stock entries" subtitle="Add Opening Stock balances or load GVPL defaults." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 11. OUT CHALLAN ======================== */}
      {storeSubSection === 'OUT_CHALLAN' && (
        <div className="space-y-3">
          <Toolbar
            search={search}
            onSearch={setSearch}
            placeholder="Search challan no, party, or item..."
            actions={
              rbac.canWriteStore ? (
                <button
                  type="button"
                  onClick={() => {
                    setEditingOutChallan(null);
                    setOutChallanOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
                >
                  <Truck className="w-3.5 h-3.5" /> Add Out Challan
                </button>
              ) : undefined
            }
          />
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-center">#</th>
                  <th className="px-3 py-2.5 text-left">Challan No. &amp; Date</th>
                  <th className="px-3 py-2.5 text-left">Party / Vendor</th>
                  <th className="px-3 py-2.5 text-left">Items</th>
                  <th className="px-3 py-2.5 text-right">Total Qty</th>
                  <th className="px-3 py-2.5 text-center">Returnable</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {outChallans
                  .filter((c) => !q || `${c.docNo} ${c.partyName} ${c.itemName}`.toLowerCase().includes(q))
                  .map((c, idx) => {
                    const lines = parseStoreLineItems(c);
                    return (
                      <tr key={c.id} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                        <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                        <td className="px-3 py-2">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{c.docNo}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">{c.txnDate}</div>
                        </td>
                        <td className="px-3 py-2 font-semibold">{c.partyName || '-'}</td>
                        <td className="px-3 py-2">
                          <div>{c.itemName}</div>
                          {lines.length > 1 && (
                            <div className="text-[10px] text-[var(--gvpl-text-meta)]">+{lines.length - 1} more items</div>
                          )}
                        </td>
                        <td className="px-3 py-2 text-right font-mono font-bold">
                          <div>{Number(c.qty || 0).toFixed(3)}</div>
                          {Number(c.returnQty || 0) > 0 && (
                            <div className="text-[10px] font-normal text-emerald-600">
                              Ret: {Number(c.returnQty || 0).toFixed(3)} {c.returnedDate ? `(${c.returnedDate})` : ''}
                            </div>
                          )}
                        </td>
                        <td className="px-3 py-2 text-center">
                          {c.returnable ? (
                            <Badge tone={getPendingStoreReturnQty(c) > 0.001 ? 'amber' : 'emerald'}>
                              {getPendingStoreReturnQty(c) > 0.001 ? 'Pending Return' : 'Returned'}
                            </Badge>
                          ) : (
                            <Badge tone="slate">Non-Ret</Badge>
                          )}
                        </td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ret-oc',
                                label: `Return ${c.docNo}`,
                                shortLabel: 'Return',
                                icon: <RotateCcw className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white',
                                hidden: !(rbac.canModifyStore && c.returnable && getPendingStoreReturnQty(c) > 0.001),
                                onClick: () => setReturnTarget(c),
                              },
                              {
                                id: 'print-oc',
                                label: `Print ${c.docNo}`,
                                shortLabel: 'Print',
                                icon: <Printer className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-blue-600 text-white',
                                onClick: () => openOfficialOutChallanPrint(c, companyInfo, parties),
                              },
                              {
                                id: 'edit-oc',
                                label: `Edit ${c.docNo}`,
                                icon: <Edit3 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)] text-[var(--gvpl-accent)]',
                                hidden: !rbac.canModifyStore,
                                onClick: () => {
                                  setEditingOutChallan(c);
                                  setOutChallanOpen(true);
                                },
                              },
                              {
                                id: 'rev-oc',
                                label: `Reverse Stage (${c.docNo})`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-amber-500/10 text-amber-600',
                                hidden: !(rbac.canModifyStore && String(c.status || 'PENDING').toUpperCase() !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, c.id, 'Out Challan', c.docNo),
                              },
                              {
                                id: 'del-oc',
                                label: 'Delete Out Challan (Restores Stock)',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-rose-500/10 text-rose-500',
                                hidden: !canDeleteStore,
                                onClick: () => void deleteStoreTxnWithReversal(c, 'Out Challan'),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })}
              </tbody>
            </table>
            {outChallans.length === 0 && (
              <EmptyState title="No Out Challans yet" subtitle="Create a multi-item Out Challan for jobwork or vendor dispatch." />
            )}
          </div>
        </div>
      )}

      {/* ======================== 12. CLIENT-SUPPLIED FORGING RECONCILIATION LEDGER ======================== */}
      {storeSubSection === 'CLIENT_FORGING' && (
        <div className="space-y-3">
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Tracked Client Items</div>
              <div className="mt-1 text-lg font-mono font-bold text-[var(--gvpl-accent)]">{clientForgingRows.length}</div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Total Received</div>
              <div className="mt-1 text-lg font-mono font-bold text-emerald-600">{clientForgingRows.reduce((s, r) => s + r.receivedQty, 0).toFixed(2)}</div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">In-WIP Processing</div>
              <div className="mt-1 text-lg font-mono font-bold text-amber-600">{clientForgingRows.reduce((s, r) => s + r.wipIssuedQty, 0).toFixed(2)}</div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Net Client Balance</div>
              <div className="mt-1 text-lg font-mono font-bold text-sky-600">{clientForgingRows.reduce((s, r) => s + r.netBalanceQty, 0).toFixed(2)}</div>
            </div>
          </div>
          <Toolbar
            search={search}
            onSearch={setSearch}
            placeholder="Search customer, forging item, or heat no..."
            actions={
              <button
                type="button"
                onClick={() =>
                  exportToCsv(
                    'GVPL_Client_Forging_Ledger',
                    ['Customer', 'Forging Item', 'UOM', 'Latest Heat No', 'Received', 'In WIP', 'Dispatched', 'Rejected', 'Net Balance'],
                    clientForgingRows.map((r) => [
                      r.customerName,
                      r.itemName,
                      r.uom,
                      r.latestHeatNo || '-',
                      r.receivedQty.toFixed(2),
                      r.wipIssuedQty.toFixed(2),
                      r.dispatchedQty.toFixed(2),
                      r.rejectedQty.toFixed(2),
                      r.netBalanceQty.toFixed(2),
                    ])
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              >
                <Download className="w-3.5 h-3.5" /> Export Ledger CSV
              </button>
            }
          />
          <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-left">Customer / Client</th>
                  <th className="px-3 py-2.5 text-left">Forging / Free-Issue Item</th>
                  <th className="px-3 py-2.5 text-left">Latest Heat</th>
                  <th className="px-3 py-2.5 text-right">Received</th>
                  <th className="px-3 py-2.5 text-right">In WIP</th>
                  <th className="px-3 py-2.5 text-right">Dispatched</th>
                  <th className="px-3 py-2.5 text-right">Rejected</th>
                  <th className="px-3 py-2.5 text-right">Net Balance</th>
                </tr>
              </thead>
              <tbody>
                {clientForgingRows.map((r) => (
                  <tr key={`${r.customerName}_${r.itemName}`} className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60">
                    <td className="px-3 py-2 font-semibold text-[var(--gvpl-text)]">{r.customerName}</td>
                    <td className="px-3 py-2">{r.itemName}</td>
                    <td className="px-3 py-2 font-mono">{r.latestHeatNo || '-'}</td>
                    <td className="px-3 py-2 text-right font-mono text-emerald-600 font-semibold">{r.receivedQty.toFixed(2)} {r.uom}</td>
                    <td className="px-3 py-2 text-right font-mono text-amber-600">{r.wipIssuedQty.toFixed(2)}</td>
                    <td className="px-3 py-2 text-right font-mono text-sky-600">{r.dispatchedQty.toFixed(2)}</td>
                    <td className="px-3 py-2 text-right font-mono text-rose-600">{r.rejectedQty.toFixed(2)}</td>
                    <td className="px-3 py-2 text-right font-mono font-extrabold text-[var(--gvpl-text)]">{r.netBalanceQty.toFixed(2)} {r.uom}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {clientForgingRows.length === 0 && (
              <EmptyState
                title="No Client-Supplied Forging Records Yet"
                subtitle="Create a GRN with Type = 'Client Forging' or 'Jobwork' (or a Job-Work PRC) to automatically reconcile customer-supplied forging stock."
              />
            )}
          </div>
        </div>
      )}

      {/* ======================== 13-15. GATE CONTROL, PHYSICAL AUDIT & SCRAP REGISTER ======================== */}
      {(storeSubSection === 'GATE_CONTROL' ||
        storeSubSection === 'PHYSICAL_AUDIT' ||
        storeSubSection === 'SCRAP_REGISTER') && (
        <StorePhase4Tab mode={storeSubSection} />
      )}

      {/* Active section footnote for quick orientation */}
      <div className="text-[11px] text-[var(--gvpl-text-meta)] flex items-center justify-between pt-1">
        <span>Active Store View: {activeSecMeta.label} • Live synced with Item Master, Purchase &amp; Production</span>
        <span>Total Store Ledger Entries: {storeTxns.length}</span>
      </div>

      {/* ======================== MODALS ======================== */}
      <StoreLocationModal open={locModalOpen} editing={editingLoc} onClose={() => setLocModalOpen(false)} />
      <ItemHistoryModal item={historyItem} onClose={() => setHistoryItem(null)} />
      <StoreGrnFormModal open={grnModalOpen} editing={editingGrn} fromPo={grnFromPo} onClose={() => setGrnModalOpen(false)} />
      <StoreIssueFormModal
        open={issueModalOpen}
        mode={issueMode}
        forPrc={issueForPrc}
        prefillItemName={issuePrefillItemName}
        prefillQty={issuePrefillQty}
        onClose={() => {
          setIssueModalOpen(false);
          setIssuePrefillItemName(null);
          setIssuePrefillQty(null);
        }}
      />
      <StoreReturnModal target={returnTarget} onClose={() => setReturnTarget(null)} />
      <StoreInspectionModal target={inspectTarget} onClose={() => setInspectTarget(null)} />
      <StorePurchaseRequestModal open={prModalOpen} onClose={() => setPrModalOpen(false)} />
      <StockVerifyModal item={verifyItem} onClose={() => setVerifyItem(null)} />
      <ManualRejectionModal open={rejectionModalOpen} onClose={() => setRejectionModalOpen(false)} />
      <OpeningStockModal open={openingModalOpen} editing={editingOpening} onClose={() => { setOpeningModalOpen(false); setEditingOpening(null); }} />
      <OutChallanModal open={outChallanOpen} editing={editingOutChallan} onClose={() => setOutChallanOpen(false)} />
      <ThermalLabelModal
        open={thermalLabels.length > 0}
        labels={thermalLabels}
        defaultSize="50x25"
        onClose={() => setThermalLabels([])}
      />
    </div>
  );
};
