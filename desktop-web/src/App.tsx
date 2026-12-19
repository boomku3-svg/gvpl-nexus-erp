import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  BarChart3,
  Bell,
  Bot,
  Boxes,
  Calculator,
  ChevronDown,
  ChevronRight,
  CircleDot,
  ClipboardList,
  Download,
  Factory,
  HelpCircle,
  KeyRound,
  LayoutDashboard,
  LogOut,
  Menu,
  MessageSquare,
  Moon,
  Package,
  QrCode,
  RefreshCw,
  RotateCcw,
  Search,
  Settings,
  ShieldCheck,
  ShoppingCart,
  SlidersHorizontal,
  Sparkles,
  Sun,
  Trash2,
  TrendingUp,
  Truck,
  Users,
  Warehouse,
  Wrench,
  X,
} from 'lucide-react';
import { ErpProvider, useErp, useErpToasts } from './context/ErpContext';
import { AuthGate } from './components/AuthGate';
import { ErrorBoundary } from './components/ErrorBoundary';
import { GvplDostEmblem } from './components/GvplDostEmblem';
import { ExplainSectionModal } from './components/ExplainSectionModal';
import { GeminiScreenCopilotPanel } from './components/GeminiScreenCopilotPanel';
import { Modal, UpdateModal } from './components/UiPrimitives';
import { LinkedRecordsBlockerModal } from './components/LinkedRecordsBlockerModal';
import { UniversalQrLookupModal } from './components/UniversalQrLookupModal';
import { DashboardView, SmartAlertsView, TeamChatView } from './views/DashboardAndChatViews';
import { AiCopilotView, AiSettingsPanel, AutoFixDiagnosticsModal } from './views/AiWorkspaceViews';
import { ConfigurationView } from './views/ConfigurationView';
import { AccountMasterView } from './views/AccountMasterView';
import { ItemMasterView } from './views/ItemMasterView';
import { UserMasterView } from './views/UserMasterView';
import { PurchaseView } from './views/PurchaseView';
import { StoreView } from './views/StoreView';
import { ProductionView } from './views/ProductionView';
import { QualityNdtView } from './views/ManufacturingAndQualityViews';
import { MaintenanceSuiteView } from './views/MaintenanceSuiteView';
import { SalesSuiteView } from './views/SalesSuiteView';
import { AccountsBillingView } from './views/AccountsBillingView';
import { NpdView } from './views/NpdView';
import { ReportHubView } from './views/ReportHubView';
import { AppSettingsView, EngineeringToolsView, OperationsLogView } from './views/OperationsToolsAndSettingsViews';
import { REPORT_PERMISSION_MODULES } from './data/userMasterCatalog';
import {
  APP_VERSION,
  checkDesktopUpdate,
  clearSkippedDesktopUpdate,
  isDesktopUpdateSkipped,
  skipDesktopUpdate,
  type DesktopReleaseManifest,
} from './lib/updater';
import { GVPL_LOGO_ICON_DATA_URI } from './lib/gvplPrintBrand';
import {
  ERP_CONSTANTS,
  ITEM_MASTER_SECTIONS,
  NAV_ITEMS,
  PRODUCTION_SECTIONS,
  PURCHASE_SECTIONS,
  STORE_SECTIONS,
  USER_MASTER_SECTIONS,
  type ErpDestination,
} from './types/erp';

function navIcon(id: ErpDestination) {
  const cls = 'w-4 h-4 shrink-0';
  switch (id) {
    case 'DASHBOARD': return <LayoutDashboard className={cls} />;
    case 'TEAM_CHAT': return <MessageSquare className={cls} />;
    case 'ALERTS_CENTER': return <Bell className={cls} />;
    case 'AI_ASSISTANT': return <Bot className={cls} />;
    case 'CONFIGURATION': return <Settings className={cls} />;
    case 'ACCOUNT_MASTER': return <Users className={cls} />;
    case 'ITEM_MASTER': return <Boxes className={cls} />;
    case 'USER_MASTER': return <ShieldCheck className={cls} />;
    case 'PURCHASE': return <ShoppingCart className={cls} />;
    case 'STORE': return <Warehouse className={cls} />;
    case 'PRODUCTION': return <Factory className={cls} />;
    case 'OUTSOURCE': return <Wrench className={cls} />;
    case 'QUALITY_NDT': return <ClipboardList className={cls} />;
    case 'MAINTENANCE': return <Wrench className={cls} />;
    case 'SALES': return <TrendingUp className={cls} />;
    case 'ACCOUNTS_BILLING': return <ClipboardList className={cls} />;
    case 'NPD': return <Sparkles className={cls} />;
    case 'PACKING_DISPATCH': return <Truck className={cls} />;
    case 'REPORTS': return <BarChart3 className={cls} />;
    case 'OPERATIONS_LOG': return <Package className={cls} />;
    case 'ENGINEERING_TOOLS': return <Calculator className={cls} />;
    case 'AI_SETTINGS': return <KeyRound className={cls} />;
    case 'APP_SETTINGS': return <SlidersHorizontal className={cls} />;
  }
}

const ErpWorkspaceShell: React.FC = () => {
  const {
    accessStatus,
    user,
    currentMember,
    destination,
    setDestination,
    itemSubSection,
    setItemSubSection,
    userSubSection,
    setUserSubSection,
    purchaseSubSection,
    setPurchaseSubSection,
    storeSubSection,
    setStoreSubSection,
    productionSubSection,
    setProductionSubSection,
    setSalesSubSection,
    canAccessModule,
    isAdmin,
    canWrite,
    financialYear,
    setFinancialYear,
    availableFinancialYears,
    legacyFlags,
    pendingReturnContext,
    returnToCaller,
    clearReturnContext,
    autoFixOpen,
    setAutoFixOpen,
    deleteBlocker,
    closeDeleteBlocker,
    themeMode,
    setThemeMode,
    signOutUser,
    smartAlerts,
    members,
    parties,
    items,
    purchaseDocs,
    prcOrders,
    machineDowntime,
    salesDocs,
    dispatchRecords,
    notify,
    syncStatus,
    syncErrors,
    sanitizedRecordCount,
    sanitizedCollections,
    lastSyncedAt,
    resyncAll,
    unreadChatCount,
    setPermissionTargetKey,
    screenCopilotOpen,
    toggleScreenCopilot,
    explainGuideOpen,
    setExplainGuideOpen,
    askDostOnScreen,
    salesSubSection,
  } = useErp();

  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [itemMenuExpanded, setItemMenuExpanded] = useState(false);
  const [userMenuExpanded, setUserMenuExpanded] = useState(false);
  const [purchaseMenuExpanded, setPurchaseMenuExpanded] = useState(false);
  const [storeMenuExpanded, setStoreMenuExpanded] = useState(false);
  const [productionMenuExpanded, setProductionMenuExpanded] = useState(true);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [dataHealthDismissed, setDataHealthDismissed] = useState(false);
  const [qrLookupOpen, setQrLookupOpen] = useState(false);

  // Auto-update state
  const [updateOpen, setUpdateOpen] = useState(false);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [hasUpdate, setHasUpdate] = useState(false);
  const [updateManifest, setUpdateManifest] = useState<DesktopReleaseManifest | null>(null);
  const [updateError, setUpdateError] = useState<string | null>(null);

  const runUpdateCheck = async (openIfAvailableOnly = false) => {
    setCheckingUpdate(true);
    setUpdateError(null);
    const res = await checkDesktopUpdate();
    setCheckingUpdate(false);
    const isSkipped =
      res.hasUpdate && res.manifest
        ? isDesktopUpdateSkipped(res.manifest.version, res.manifest.buildCode)
        : false;
    if (!openIfAvailableOnly && isSkipped) {
      clearSkippedDesktopUpdate();
    }
    const effectiveHasUpdate = openIfAvailableOnly ? res.hasUpdate && !isSkipped : res.hasUpdate;
    setHasUpdate(effectiveHasUpdate);
    setUpdateManifest(res.manifest);
    setUpdateError(openIfAvailableOnly ? null : res.error || null);
    if (!openIfAvailableOnly) {
      setUpdateOpen(true);
    } else if (effectiveHasUpdate) {
      setUpdateOpen(true);
    }
  };

  // Silent update check 4 seconds after entering workspace
  useEffect(() => {
    if (accessStatus !== 'ACTIVE') return;
    const t = window.setTimeout(() => {
      void runUpdateCheck(true);
    }, 4000);
    return () => window.clearTimeout(t);
  }, [accessStatus]);

  // Global Ctrl+K / Cmd+K search shortcut & AI QR Lookup event
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setSearchOpen((prev) => !prev);
      }
    };
    const onOpenQr = () => setQrLookupOpen(true);
    window.addEventListener('keydown', onKey);
    window.addEventListener('gvpl:open-qr-lookup', onOpenQr);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('gvpl:open-qr-lookup', onOpenQr);
    };
  }, []);

  const searchHits = useMemo(() => {
    if (!searchOpen) return [];
    const q = searchQuery.trim().toLowerCase();
    if (!q) return [];
    const hits: Array<{ title: string; subtitle: string; dest: ErpDestination; rptKey?: string }> = [];
    parties
      .filter((p) => p.companyName.toLowerCase().includes(q) || p.partyCode.toLowerCase().includes(q) || p.mobile.includes(q))
      .slice(0, 6)
      .forEach((p) => hits.push({ title: p.companyName, subtitle: `${p.partyType} • ${p.mobile || p.city}`, dest: 'ACCOUNT_MASTER' }));
    items
      .filter((i) => i.itemName.toLowerCase().includes(q) || i.itemCode.toLowerCase().includes(q))
      .slice(0, 5)
      .forEach((i) => hits.push({ title: i.itemName, subtitle: `${i.itemType} • Stock: ${i.stockQty}`, dest: 'ITEM_MASTER' }));
    prcOrders
      .filter((p) => p.prcNo.toLowerCase().includes(q) || p.productName.toLowerCase().includes(q))
      .slice(0, 5)
      .forEach((p) => hits.push({ title: `${p.prcNo} — ${p.productName}`, subtitle: `Stage: ${p.currentStage}`, dest: 'PRODUCTION' }));
    purchaseDocs
      .filter((p) => p.docNo.toLowerCase().includes(q) || p.partyName.toLowerCase().includes(q) || p.itemName.toLowerCase().includes(q))
      .slice(0, 5)
      .forEach((p) => hits.push({ title: `${p.docNo} — ${p.partyName || p.itemName}`, subtitle: `${p.docType} • ${p.status}`, dest: 'PURCHASE' }));
    machineDowntime
      .filter((m) =>
        [m.logNo, m.machineName, m.activityName, m.idleReason, m.prcNo, m.rootCause]
          .join(' ')
          .toLowerCase()
          .includes(q)
      )
      .slice(0, 5)
      .forEach((m) =>
        hits.push({
          title: `${m.logNo || 'MNT'} — ${m.machineName}${m.activityName ? ` (${m.activityName})` : ''}`,
          subtitle: m.activityName ? `PM Plan • ${m.frequency} • Due ${m.dueDate || '-'}` : `Breakdown • ${m.idleReason || m.category} • ${m.status}`,
          dest: 'MAINTENANCE',
        })
      );
    salesDocs
      .filter((s) =>
        [s.docNo, s.customerName, s.refNo, s.sourceDocNo, s.docType]
          .join(' ')
          .toLowerCase()
          .includes(q)
      )
      .slice(0, 5)
      .forEach((s) =>
        hits.push({
          title: `${s.docNo} — ${s.customerName}`,
          subtitle: `Sales ${s.docType} • ${s.status}${s.netAmount > 0 ? ` • ${s.currency} ${s.netAmount.toFixed(0)}` : ''}`,
          dest: 'SALES',
        })
      );
    dispatchRecords
      .filter((d) =>
        [d.dispatchNo, d.customerName, d.soNo, d.productName, d.transportName, d.invoiceNo]
          .join(' ')
          .toLowerCase()
          .includes(q)
      )
      .slice(0, 4)
      .forEach((d) =>
        hits.push({
          title: `${d.dispatchNo} — ${d.customerName}`,
          subtitle: `${d.recordType === 'PACKING' ? 'Packing' : 'Delivery Challan'} • ${d.status}${d.soNo ? ` • SO ${d.soNo}` : ''}`,
          dest: 'SALES',
        })
      );
    salesDocs
      .filter((s) =>
        s.docType === 'ENQUIRY' &&
        (q === 'npd' ||
          [s.docNo, s.customerName, s.feasibleStatus, s.remark, s.itemsJson]
            .join(' ')
            .toLowerCase()
            .includes(q))
      )
      .slice(0, 4)
      .forEach((s) =>
        hits.push({
          title: `NPD ${s.docNo} — ${s.customerName}`,
          subtitle: `Feasibility: ${s.feasibleStatus || 'PENDING'} • ${s.remark || 'Engineering Review'}`,
          dest: 'NPD',
        })
      );
    REPORT_PERMISSION_MODULES.forEach((mod) => {
      mod.reports
        .filter(
          (r) =>
            r.label.toLowerCase().includes(q) ||
            mod.label.toLowerCase().includes(q) ||
            q.includes('report')
        )
        .slice(0, 4)
        .forEach((r) =>
          hits.push({
            title: `${r.label}`,
            subtitle: `${mod.label} Report • Report Hub`,
            dest: 'REPORTS',
            rptKey: r.key,
          })
        );
    });
    return hits;
  }, [searchOpen, searchQuery, parties, items, prcOrders, purchaseDocs, machineDowntime, salesDocs, dispatchRecords]);

  if (accessStatus !== 'ACTIVE') {
    return <AuthGate />;
  }

  const visibleNavItems = NAV_ITEMS.filter((n) => canAccessModule(n.id));
  const groups = Array.from(new Set(visibleNavItems.map((n) => n.group)));
  const currentNav = NAV_ITEMS.find((n) => n.id === destination);
  const onlineCount = members.filter((m) => m.active && m.online).length;
  const pendingApprovalCount = isAdmin ? members.filter((m) => !m.active || m.role === 'pending').length : 0;

  return (
    <div className="h-screen flex overflow-hidden bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]">
      {/* Sidebar */}
      <aside
        className={`${
          sidebarOpen ? 'w-60' : 'w-16'
        } shrink-0 border-r border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col transition-all duration-150`}
      >
        <div className="h-14 px-3 border-b border-[var(--gvpl-border)] flex items-center gap-2.5">
          <img
            src={GVPL_LOGO_ICON_DATA_URI}
            alt="GVPL"
            className="w-8 h-8 rounded-md bg-white p-0.5 object-contain border border-[var(--gvpl-border)] shrink-0"
          />
          {sidebarOpen && (
            <div className="min-w-0">
              <div className="text-xs font-bold tracking-tight text-[var(--gvpl-text)] truncate">GHANSHYAM VALVES</div>
              <div className="text-[10px] font-medium text-[var(--gvpl-accent)] truncate">GVPL Nexus ERP v{APP_VERSION}</div>
            </div>
          )}
        </div>

        <nav className="flex-1 overflow-y-auto p-2 space-y-3">
          {groups.map((grp) => (
            <div key={grp} className="space-y-0.5">
              {sidebarOpen && (
                <div className="px-2.5 py-1 text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
                  {grp}
                </div>
              )}
              {visibleNavItems.filter((n) => n.group === grp).map((item) => {
                const active = destination === item.id;
                const isItemMaster = item.id === 'ITEM_MASTER';
                const isUserMaster = item.id === 'USER_MASTER';
                const isPurchase = item.id === 'PURCHASE';
                const isStore = item.id === 'STORE';
                const isProduction = item.id === 'PRODUCTION';
                return (
                  <div key={item.id} className="space-y-0.5">
                    <button
                      type="button"
                      title={item.title}
                      onClick={() => {
                        if (isItemMaster) {
                          if (destination === 'ITEM_MASTER') {
                            setItemMenuExpanded((prev) => !prev);
                          } else {
                            setDestination('ITEM_MASTER');
                            setItemMenuExpanded(true);
                          }
                        } else if (isUserMaster) {
                          if (destination === 'USER_MASTER') {
                            setUserMenuExpanded((prev) => !prev);
                          } else {
                            setDestination('USER_MASTER');
                            setUserMenuExpanded(true);
                          }
                        } else if (isPurchase) {
                          if (destination === 'PURCHASE') {
                            setPurchaseMenuExpanded((prev) => !prev);
                          } else {
                            setDestination('PURCHASE');
                            setPurchaseMenuExpanded(true);
                          }
                        } else if (isStore) {
                          if (destination === 'STORE') {
                            setStoreMenuExpanded((prev) => !prev);
                          } else {
                            setDestination('STORE');
                            setStoreMenuExpanded(true);
                          }
                        } else if (isProduction) {
                          if (destination === 'PRODUCTION') {
                            setProductionMenuExpanded((prev) => !prev);
                          } else {
                            setDestination('PRODUCTION');
                            setProductionMenuExpanded(true);
                          }
                        } else if (item.id === 'OUTSOURCE') {
                          setDestination('PRODUCTION');
                          setProductionSubSection('OUTSOURCE');
                          setProductionMenuExpanded(true);
                        } else {
                          setDestination(item.id);
                        }
                      }}
                      className={`w-full flex items-center gap-2.5 px-2.5 py-2 rounded-md text-xs font-medium transition ${
                        active
                          ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                          : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)]'
                      }`}
                    >
                      {navIcon(item.id)}
                      {sidebarOpen && <span className="truncate flex-1 text-left">{item.title}</span>}
                      {sidebarOpen && isUserMaster && pendingApprovalCount > 0 && (
                        <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-amber-500 text-white">
                          {pendingApprovalCount}
                        </span>
                      )}
                      {sidebarOpen && isItemMaster && (
                        itemMenuExpanded ? <ChevronDown className="w-3.5 h-3.5 shrink-0 opacity-80" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0 opacity-80" />
                      )}
                      {sidebarOpen && isUserMaster && (
                        userMenuExpanded ? <ChevronDown className="w-3.5 h-3.5 shrink-0 opacity-80" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0 opacity-80" />
                      )}
                      {sidebarOpen && isPurchase && (
                        purchaseMenuExpanded ? <ChevronDown className="w-3.5 h-3.5 shrink-0 opacity-80" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0 opacity-80" />
                      )}
                      {sidebarOpen && isStore && (
                        storeMenuExpanded ? <ChevronDown className="w-3.5 h-3.5 shrink-0 opacity-80" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0 opacity-80" />
                      )}
                      {sidebarOpen && isProduction && (
                        productionMenuExpanded ? <ChevronDown className="w-3.5 h-3.5 shrink-0 opacity-80" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0 opacity-80" />
                      )}
                      {sidebarOpen && item.id === 'TEAM_CHAT' && unreadChatCount > 0 && (
                        <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-emerald-600 text-white">
                          {unreadChatCount > 99 ? '99+' : unreadChatCount}
                        </span>
                      )}
                      {sidebarOpen && item.id === 'ALERTS_CENTER' && smartAlerts.length > 0 && (
                        <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-amber-500 text-white">
                          {smartAlerts.length}
                        </span>
                      )}
                    </button>

                    {sidebarOpen && isItemMaster && itemMenuExpanded && (
                      <div className="ml-2 pl-2 border-l border-[var(--gvpl-border)] space-y-0.5 py-0.5">
                        {ITEM_MASTER_SECTIONS.map((sec) => {
                          const subActive = destination === 'ITEM_MASTER' && itemSubSection === sec.id;
                          return (
                            <button
                              key={sec.id}
                              type="button"
                              onClick={() => {
                                setDestination('ITEM_MASTER');
                                setItemSubSection(sec.id);
                              }}
                              className={`w-full flex items-center gap-2 px-2 py-1.5 rounded text-[11px] transition ${
                                subActive
                                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-bold'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)] font-medium'
                              }`}
                            >
                              <CircleDot className={`w-3 h-3 shrink-0 ${subActive ? 'text-[var(--gvpl-accent)]' : 'opacity-50'}`} />
                              <span className="truncate text-left">{sec.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {sidebarOpen && isUserMaster && userMenuExpanded && (
                      <div className="ml-2 pl-2 border-l border-[var(--gvpl-border)] space-y-0.5 py-0.5">
                        {USER_MASTER_SECTIONS.map((sec) => {
                          const subActive = destination === 'USER_MASTER' && userSubSection === sec.id;
                          return (
                            <button
                              key={sec.id}
                              type="button"
                              onClick={() => {
                                setDestination('USER_MASTER');
                                setUserSubSection(sec.id);
                              }}
                              className={`w-full flex items-center gap-2 px-2 py-1.5 rounded text-[11px] transition ${
                                subActive
                                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-bold'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)] font-medium'
                              }`}
                            >
                              <CircleDot className={`w-3 h-3 shrink-0 ${subActive ? 'text-[var(--gvpl-accent)]' : 'opacity-50'}`} />
                              <span className="truncate text-left">{sec.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {sidebarOpen && isPurchase && purchaseMenuExpanded && (
                      <div className="ml-2 pl-2 border-l border-[var(--gvpl-border)] space-y-0.5 py-0.5">
                        {PURCHASE_SECTIONS.map((sec) => {
                          const subActive = destination === 'PURCHASE' && purchaseSubSection === sec.id;
                          return (
                            <button
                              key={sec.id}
                              type="button"
                              onClick={() => {
                                setDestination('PURCHASE');
                                setPurchaseSubSection(sec.id);
                              }}
                              className={`w-full flex items-center gap-2 px-2 py-1.5 rounded text-[11px] transition ${
                                subActive
                                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-bold'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)] font-medium'
                              }`}
                            >
                              <CircleDot className={`w-3 h-3 shrink-0 ${subActive ? 'text-[var(--gvpl-accent)]' : 'opacity-50'}`} />
                              <span className="truncate text-left">{sec.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {sidebarOpen && isStore && storeMenuExpanded && (
                      <div className="ml-2 pl-2 border-l border-[var(--gvpl-border)] space-y-0.5 py-0.5">
                        {STORE_SECTIONS.map((sec) => {
                          const subActive = destination === 'STORE' && storeSubSection === sec.id;
                          return (
                            <button
                              key={sec.id}
                              type="button"
                              onClick={() => {
                                setDestination('STORE');
                                setStoreSubSection(sec.id);
                              }}
                              className={`w-full flex items-center gap-2 px-2 py-1.5 rounded text-[11px] transition ${
                                subActive
                                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-bold'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)] font-medium'
                              }`}
                            >
                              <CircleDot className={`w-3 h-3 shrink-0 ${subActive ? 'text-[var(--gvpl-accent)]' : 'opacity-50'}`} />
                              <span className="truncate text-left">{sec.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {sidebarOpen && isProduction && productionMenuExpanded && (
                      <div className="ml-2 pl-2 border-l border-[var(--gvpl-border)] space-y-0.5 py-0.5">
                        {PRODUCTION_SECTIONS.map((sec) => {
                          const subActive = destination === 'PRODUCTION' && productionSubSection === sec.id;
                          return (
                            <button
                              key={sec.id}
                              type="button"
                              onClick={() => {
                                setDestination('PRODUCTION');
                                setProductionSubSection(sec.id);
                              }}
                              className={`w-full flex items-center gap-2 px-2 py-1.5 rounded text-[11px] transition ${
                                subActive
                                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-bold'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)] font-medium'
                              }`}
                            >
                              <CircleDot className={`w-3 h-3 shrink-0 ${subActive ? 'text-[var(--gvpl-accent)]' : 'opacity-50'}`} />
                              <span className="truncate text-left">{sec.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          ))}
        </nav>

        <div className="p-2.5 border-t border-[var(--gvpl-border)]">
          <button
            type="button"
            onClick={signOutUser}
            title="Sign Out"
            className="w-full flex items-center justify-center gap-2 px-2.5 py-2 rounded-md text-xs font-medium text-[var(--gvpl-text-sec)] hover:bg-rose-500/10 hover:text-rose-600"
          >
            <LogOut className="w-4 h-4 shrink-0" />
            {sidebarOpen && <span>Sign Out</span>}
          </button>
        </div>
      </aside>

      {/* Main Content */}
      <div className="flex-1 flex flex-col min-w-0">
        {/* Top Bar */}
        <header className="h-14 px-4 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex items-center justify-between gap-3 shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setSidebarOpen((o) => !o)}
              aria-label="Toggle navigation"
              className="p-2 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
            >
              <Menu className="w-4 h-4" />
            </button>
            <div className="min-w-0">
              <h1 className="text-sm font-bold text-[var(--gvpl-text)] truncate">
                {destination === 'ITEM_MASTER'
                  ? `Item Master — ${ITEM_MASTER_SECTIONS.find((s) => s.id === itemSubSection)?.shortLabel || 'Finish Goods'}`
                  : destination === 'USER_MASTER'
                  ? `User Master — ${USER_MASTER_SECTIONS.find((s) => s.id === userSubSection)?.shortLabel || 'User Master'}`
                  : destination === 'PURCHASE'
                  ? PURCHASE_SECTIONS.find((s) => s.id === purchaseSubSection)?.shortLabel || 'Purchase Order'
                  : destination === 'STORE'
                  ? `Store — ${STORE_SECTIONS.find((s) => s.id === storeSubSection)?.label || 'Stock Register'}`
                  : destination === 'PRODUCTION'
                  ? `Production — ${PRODUCTION_SECTIONS.find((s) => s.id === productionSubSection)?.label || 'SOP Desk'}`
                  : currentNav?.title || 'GVPL Nexus ERP'}
              </h1>
              <div className="text-[11px] text-[var(--gvpl-text-meta)] flex items-center gap-2">
                <span className="inline-flex items-center gap-1">
                  <span
                    className={`w-2 h-2 rounded-full ${
                      syncStatus === 'ERROR'
                        ? 'bg-rose-500'
                        : syncStatus === 'LIVE'
                        ? 'bg-emerald-500'
                        : 'bg-amber-500 animate-pulse'
                    }`}
                  />
                  {syncStatus === 'ERROR'
                    ? `Sync Warning (${Object.keys(syncErrors).length})`
                    : syncStatus === 'LIVE'
                    ? `Cloud Live • ${onlineCount} Online`
                    : 'Syncing Cloud...'}
                  {lastSyncedAt && syncStatus === 'LIVE' ? ` • ${lastSyncedAt}` : ''}
                </span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setQrLookupOpen(true)}
              title="Universal Thermal QR / Barcode Lookup"
              className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <QrCode className="w-3.5 h-3.5" />
              <span className="hidden lg:inline">QR Lookup</span>
            </button>

            <button
              type="button"
              onClick={() => setSearchOpen(true)}
              className="hidden md:inline-flex items-center gap-2 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs text-[var(--gvpl-text-meta)] hover:border-[var(--gvpl-accent)]"
            >
              <Search className="w-3.5 h-3.5" />
              <span>Quick Search...</span>
              <kbd className="px-1.5 py-0.5 text-[10px] font-mono rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                Ctrl+K
              </kbd>
            </button>

            <button
              type="button"
              onClick={() => void resyncAll()}
              title="Force Re-Sync Live Cloud Data"
              className="p-2 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)]"
            >
              <RefreshCw className="w-4 h-4" />
            </button>

            <button
              type="button"
              onClick={() => setExplainGuideOpen(true)}
              title="Guideline (?) — Explain Current Screen, Fields & Valve Glossary"
              aria-label="Guideline Section Guide"
              className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <HelpCircle className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
              <span className="hidden xl:inline">Guideline (?)</span>
            </button>

            <button
              type="button"
              onClick={toggleScreenCopilot}
              title="Open GVPL Dost — Screen Analysis, 108 AI Powers & Report Copilot"
              aria-label="GVPL Dost AI Copilot"
              aria-pressed={screenCopilotOpen}
              className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-semibold transition-colors ${
                screenCopilotOpen
                  ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] ring-1 ring-[var(--gvpl-accent)]/40'
                  : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              <GvplDostEmblem size={20} state={screenCopilotOpen ? 'EXPLAINING' : 'IDLE'} />
              <span className="hidden xl:inline">GVPL Dost</span>
            </button>

            <button
              type="button"
              onClick={() => setDestination('AI_ASSISTANT')}
              title="Open AI ERP Agent & Auto-Fix"
              className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-semibold ${
                destination === 'AI_ASSISTANT'
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              <Bot className="w-3.5 h-3.5" />
              <span className="hidden lg:inline">AI Agent</span>
            </button>

            <select
              value={financialYear}
              onChange={(e) => setFinancialYear(e.target.value)}
              aria-label="Financial Year"
              title="Switch Active Financial Year (transactions filter by selected year; masters remain persistent)"
              className="px-2.5 py-1.5 text-xs font-mono font-bold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
            >
              {availableFinancialYears.map((fy) => (
                <option key={fy} value={fy}>
                  {legacyFlags.legacyAllYearsUnfiltered ? `FY ${fy} (All)` : `FY ${fy}`}
                </option>
              ))}
            </select>

            <button
              type="button"
              onClick={() => void runUpdateCheck(false)}
              title="Check for Desktop / Web Updates"
              className={`relative p-2 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] ${
                hasUpdate ? 'text-[var(--gvpl-accent)] border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]' : ''
              }`}
            >
              <Download className="w-4 h-4" />
              {hasUpdate && <span className="absolute -top-1 -right-1 w-2.5 h-2.5 rounded-full bg-emerald-500" />}
            </button>

            <button
              type="button"
              onClick={() => setThemeMode(themeMode === 'DARK' ? 'LIGHT' : 'DARK')}
              title="Toggle Light / Dark Theme"
              className="p-2 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
            >
              {themeMode === 'DARK' ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            </button>

            <div className="hidden sm:flex items-center gap-2 pl-2 border-l border-[var(--gvpl-border)]">
              <div className="w-7 h-7 rounded-full bg-[var(--gvpl-accent)] text-white text-xs font-bold flex items-center justify-center">
                {(currentMember?.displayName || user?.displayName || 'G').slice(0, 1).toUpperCase()}
              </div>
              <div className="text-right leading-tight">
                <div className="text-xs font-semibold max-w-[120px] truncate">{currentMember?.displayName || user?.displayName}</div>
                <div className="text-[10px] uppercase text-[var(--gvpl-text-meta)]">{currentMember?.role || 'admin'}</div>
              </div>
            </div>
          </div>
        </header>

        {!canWrite && (
          <div className="px-4 py-2 bg-amber-500/15 border-b border-amber-500/40 text-amber-900 dark:text-amber-200 text-xs font-semibold flex items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
              <span>
                READ-ONLY ACCESS MODE — Your account is permitted to view records only. Create, Edit, and Delete actions are blocked. Contact GVPL Admin to request write permissions.
              </span>
            </div>
            <span className="px-2 py-0.5 rounded bg-amber-500/20 text-[10px] font-bold uppercase shrink-0">
              READ ONLY
            </span>
          </div>
        )}

        {Object.keys(syncErrors).length > 0 && (
          <div className="px-4 py-2 bg-rose-50 dark:bg-rose-950/70 border-b border-rose-300 dark:border-rose-800 flex flex-wrap items-center justify-between gap-2 text-xs text-rose-700 dark:text-rose-200">
            <div className="flex items-center gap-2 min-w-0">
              <AlertTriangle className="w-4 h-4 shrink-0" />
              <span className="truncate">
                Cloud sync issue on <strong>{Object.keys(syncErrors).join(', ')}</strong>:{' '}
                {Object.values(syncErrors)[0]}
              </span>
            </div>
            <button
              type="button"
              onClick={() => void resyncAll()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-rose-600 text-white text-[11px] font-semibold shrink-0"
            >
              <RefreshCw className="w-3 h-3" /> Force Re-Sync
            </button>
          </div>
        )}

        {sanitizedRecordCount > 0 && !dataHealthDismissed && (
          <div className="px-4 py-1.5 bg-amber-50 dark:bg-amber-950/50 border-b border-amber-200 dark:border-amber-800 flex flex-wrap items-center justify-between gap-2 text-xs text-amber-800 dark:text-amber-200">
            <div className="flex items-center gap-2 min-w-0">
              <ShieldCheck className="w-4 h-4 text-amber-600 dark:text-amber-300 shrink-0" />
              <span className="truncate">
                Data Health Shield: Auto-sanitized <strong>{sanitizedRecordCount}</strong> legacy cloud record(s) (
                {Object.entries(sanitizedCollections)
                  .slice(0, 3)
                  .map(([k, v]) => `${k}: ${v}`)
                  .join(', ')}
                ) to prevent screen crashes.
              </span>
            </div>
            <button
              type="button"
              onClick={() => setDataHealthDismissed(true)}
              aria-label="Dismiss data health notice"
              className="p-1 rounded hover:bg-amber-200/50 dark:hover:bg-amber-900/60"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {pendingReturnContext && (
          <div className="px-4 py-2 bg-indigo-50 dark:bg-indigo-950/60 border-b border-indigo-200 dark:border-indigo-800 flex flex-wrap items-center justify-between gap-2 text-xs text-indigo-800 dark:text-indigo-200">
            <div className="flex items-center gap-2">
              <span className="font-semibold">
                Adding master record for <strong className="underline">{pendingReturnContext.fromLabel}</strong>
              </span>
              <span className="text-[11px] opacity-80">Save your new item/master here, then click Return to continue.</span>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={returnToCaller}
                className="inline-flex items-center gap-1.5 px-3 py-1 rounded-md bg-indigo-600 text-white text-xs font-bold hover:bg-indigo-500"
              >
                <ArrowLeft className="w-3.5 h-3.5" />
                Return to {pendingReturnContext.fromLabel}
              </button>
              <button
                type="button"
                onClick={clearReturnContext}
                aria-label="Dismiss return banner"
                className="p-1 rounded hover:bg-indigo-200/60 dark:hover:bg-indigo-900/60"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        )}

        {/* Active Module Viewport + Docked Gemini Screen Copilot */}
        <div className="flex-1 flex min-h-0 overflow-hidden">
          <main className="flex-1 overflow-y-auto p-4 lg:p-5">
            <ErrorBoundary
              key={destination}
              moduleName={currentNav?.title || destination}
              onResetToDashboard={() => setDestination('DASHBOARD')}
              compact
            >
              {destination === 'DASHBOARD' && <DashboardView />}
              {destination === 'TEAM_CHAT' && <TeamChatView />}
              {destination === 'ALERTS_CENTER' && <SmartAlertsView />}
              {destination === 'AI_ASSISTANT' && <AiCopilotView />}
              {destination === 'CONFIGURATION' && <ConfigurationView />}
              {destination === 'ACCOUNT_MASTER' && <AccountMasterView />}
              {destination === 'ITEM_MASTER' && <ItemMasterView />}
              {destination === 'USER_MASTER' && <UserMasterView />}
              {destination === 'PURCHASE' && <PurchaseView />}
              {destination === 'STORE' && <StoreView />}
              {destination === 'PRODUCTION' && <ProductionView />}
              {destination === 'OUTSOURCE' && <ProductionView />}
              {destination === 'QUALITY_NDT' && <QualityNdtView />}
              {destination === 'MAINTENANCE' && <MaintenanceSuiteView />}
              {destination === 'SALES' && <SalesSuiteView />}
              {destination === 'ACCOUNTS_BILLING' && <AccountsBillingView />}
              {destination === 'NPD' && <NpdView />}
              {destination === 'PACKING_DISPATCH' && <SalesSuiteView />}
              {destination === 'REPORTS' && <ReportHubView />}
              {destination === 'OPERATIONS_LOG' && <OperationsLogView />}
              {destination === 'ENGINEERING_TOOLS' && <EngineeringToolsView />}
              {destination === 'AI_SETTINGS' && <AiSettingsPanel />}
              {destination === 'APP_SETTINGS' && <AppSettingsView onCheckUpdate={() => void runUpdateCheck(false)} />}
            </ErrorBoundary>
          </main>
          <GeminiScreenCopilotPanel />
        </div>
      </div>

      {/* Global Quick Search Modal */}
      <Modal
        open={searchOpen}
        onClose={() => setSearchOpen(false)}
        title="Global ERP Search (Ctrl+K)"
        maxWidthClass="max-w-xl"
      >
        <input
          autoFocus
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Search customers, items, PRCs, Sales SE/SQ/SO, NPD, Reports, or machines..."
          className="w-full px-3.5 py-2.5 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
        />
        <div className="space-y-1.5 max-h-72 overflow-y-auto">
          {searchHits.map((h, i) => (
            <button
              key={i}
              type="button"
              onClick={() => {
                if (h.rptKey) setPermissionTargetKey(h.rptKey);
                setDestination(h.dest);
                setSearchOpen(false);
                setSearchQuery('');
              }}
              className="w-full text-left px-3 py-2 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] flex items-center justify-between"
            >
              <div>
                <div className="text-xs font-bold text-[var(--gvpl-text)]">{h.title}</div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">{h.subtitle}</div>
              </div>
              <span className="text-[10px] font-semibold uppercase text-[var(--gvpl-accent)]">{h.dest.replace('_', ' ')}</span>
            </button>
          ))}
          {searchQuery.trim() && searchHits.length === 0 && (
            <div className="py-6 text-center text-xs text-[var(--gvpl-text-meta)]">No matching ERP records found.</div>
          )}
        </div>
      </Modal>

      {/* Desktop / Web Auto-Update Modal */}
      <UpdateModal
        open={updateOpen}
        checking={checkingUpdate}
        hasUpdate={hasUpdate}
        manifest={updateManifest}
        error={updateError}
        onClose={() => setUpdateOpen(false)}
        onRecheck={() => void runUpdateCheck(false)}
        onSkip={() => {
          if (updateManifest) {
            skipDesktopUpdate(updateManifest.version, updateManifest.buildCode);
            setHasUpdate(false);
            setUpdateOpen(false);
            notify(`Skipped update reminder for v${updateManifest.version}.`, 'info');
          }
        }}
      />

      {/* Referential Integrity Delete Blocker & AI Auto-Fix Modals */}
      <LinkedRecordsBlockerModal
        open={deleteBlocker.open}
        targetLabel={deleteBlocker.targetLabel}
        links={deleteBlocker.links}
        onClose={closeDeleteBlocker}
        onJumpToLink={(dest, sub) => {
          setDestination(dest);
          if (dest === 'ITEM_MASTER' && sub) setItemSubSection(sub as never);
          if (dest === 'USER_MASTER' && sub) setUserSubSection(sub as never);
          if ((dest === 'PRODUCTION' || dest === 'OUTSOURCE') && sub) setProductionSubSection(sub as never);
          if (dest === 'STORE' && sub) setStoreSubSection(sub as never);
          if (dest === 'PURCHASE' && sub) setPurchaseSubSection(sub as never);
          if ((dest === 'SALES' || dest === 'PACKING_DISPATCH') && sub) setSalesSubSection(sub as never);
        }}
      />

      <AutoFixDiagnosticsModal open={autoFixOpen} onClose={() => setAutoFixOpen(false)} />

      <UniversalQrLookupModal open={qrLookupOpen} onClose={() => setQrLookupOpen(false)} />

      <ExplainSectionModal
        open={explainGuideOpen}
        onClose={() => setExplainGuideOpen(false)}
        destination={destination}
        subSection={
          destination === 'ITEM_MASTER'
            ? itemSubSection
            : destination === 'PURCHASE'
              ? purchaseSubSection
              : destination === 'STORE'
                ? storeSubSection
                : destination === 'PRODUCTION'
                  ? productionSubSection
                  : destination === 'SALES'
                    ? salesSubSection
                    : undefined
        }
        onAskDostLive={(question) => askDostOnScreen(question)}
      />

      <UndoDeleteViewport />
      <ToastViewport />
    </div>
  );
};

const UndoDeleteViewport: React.FC = () => {
  const { pendingDeletes, undoPendingDelete } = useErp();
  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    if (pendingDeletes.length === 0) return;
    setNowMs(Date.now());
    const id = window.setInterval(() => setNowMs(Date.now()), 100);
    return () => window.clearInterval(id);
  }, [pendingDeletes.length]);

  if (pendingDeletes.length === 0) return null;

  return (
    <div className="fixed bottom-4 left-1/2 -translate-x-1/2 z-[75] flex flex-col gap-2 w-[calc(100%-2rem)] max-w-md pointer-events-none">
      {pendingDeletes.map((item) => {
        const remainingMs = Math.max(0, item.expiresAt - nowMs);
        const secondsLeft = Math.max(1, Math.ceil(remainingMs / 1000));
        const pct = Math.max(0, Math.min(100, (remainingMs / 3000) * 100));
        return (
          <div
            key={item.token}
            data-testid="undo-delete-bar"
            className="pointer-events-auto rounded-lg shadow-2xl border border-amber-500/40 bg-slate-900 text-white overflow-hidden"
          >
            <div className="px-4 py-2.5 flex items-center justify-between gap-3">
              <div className="flex items-center gap-2.5 min-w-0">
                <Trash2 className="w-4 h-4 text-amber-400 shrink-0" />
                <div className="min-w-0">
                  <div className="text-xs font-semibold truncate">Deleting {item.label}…</div>
                  <div className="text-[11px] text-slate-300">
                    Finalizing in <span className="font-mono font-bold text-amber-300">{secondsLeft}s</span>
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => undoPendingDelete(item.token)}
                className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-amber-400 hover:bg-amber-300 text-slate-950 text-xs font-bold transition-colors"
              >
                <RotateCcw className="w-3.5 h-3.5" />
                UNDO
              </button>
            </div>
            <div className="h-1 bg-slate-800 w-full">
              <div
                className="h-full bg-amber-400 transition-[width] duration-100 ease-linear"
                style={{ width: `${pct}%` }}
              />
            </div>
          </div>
        );
      })}
    </div>
  );
};

const ToastViewport: React.FC = () => {
  const toasts = useErpToasts();
  if (toasts.length === 0) return null;
  return (
    <div className="fixed bottom-4 right-4 z-[70] space-y-2 max-w-sm">
      {toasts.map((t) => (
        <div
          key={t.id}
          className={`px-4 py-2.5 rounded-lg shadow-lg border text-xs font-medium flex items-center gap-2 ${
            t.tone === 'error'
              ? 'bg-rose-600 text-white border-rose-700'
              : t.tone === 'success'
              ? 'bg-emerald-600 text-white border-emerald-700'
              : 'bg-slate-900 text-white border-slate-700'
          }`}
        >
          {t.tone === 'error' && <AlertTriangle className="w-3.5 h-3.5 shrink-0" />}
          <span>{t.text}</span>
        </div>
      ))}
    </div>
  );
};

export const App: React.FC = () => (
  <ErpProvider>
    <ErpWorkspaceShell />
  </ErpProvider>
);

export default App;
