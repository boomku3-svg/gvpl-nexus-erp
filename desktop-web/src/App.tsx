import React, { Suspense, lazy, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  Archive,
  ArrowLeft,
  BarChart3,
  Bell,
  Bot,
  Boxes,
  Calculator,
  Check,
  ChevronDown,
  ChevronRight,
  CircleDot,
  ClipboardCheck,
  ClipboardList,
  Copy,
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
import { AppLockPinGateWeb } from './components/PinLockWebModal';
import { BackgroundJobsControl } from './components/BackgroundJobsDrawer';
import { ErrorBoundary } from './components/ErrorBoundary';
import { GvplDostEmblem } from './components/GvplDostEmblem';
import { ModuleSkeletonLoader, UpdateModal } from './components/UiPrimitives';
import { buildApprovalsInboxItems } from './lib/enterpriseUpgradeEngine';
import {
  REPLAY_ONBOARDING_EVENT,
  isOnboardingTourCompleted,
  markOnboardingTourCompleted,
  resetOnboardingTourForReplay,
  resolveTourProfile,
} from './lib/onboardingTour';

const ExplainSectionModal = lazy(() => import('./components/ExplainSectionModal').then((m) => ({ default: m.ExplainSectionModal })));
const GeminiScreenCopilotPanel = lazy(() => import('./components/GeminiScreenCopilotPanel').then((m) => ({ default: m.GeminiScreenCopilotPanel })));
const LinkedRecordsBlockerModal = lazy(() => import('./components/LinkedRecordsBlockerModal').then((m) => ({ default: m.LinkedRecordsBlockerModal })));
const UniversalQrLookupModal = lazy(() => import('./components/UniversalQrLookupModal').then((m) => ({ default: m.UniversalQrLookupModal })));
const AiCommandPaletteModal = lazy(() => import('./components/AiCommandPaletteModal').then((m) => ({ default: m.AiCommandPaletteModal })));
const TrainAiModal = lazy(() => import('./components/TrainAiModal').then((m) => ({ default: m.TrainAiModal })));
const ApprovalsInboxModal = lazy(() => import('./components/ApprovalsInboxModal').then((m) => ({ default: m.ApprovalsInboxModal })));
const OnboardingTourModal = lazy(() => import('./components/OnboardingTourModal').then((m) => ({ default: m.OnboardingTourModal })));

const DashboardView = lazy(() => import('./views/DashboardAndChatViews').then((m) => ({ default: m.DashboardView })));
const SmartAlertsView = lazy(() => import('./views/DashboardAndChatViews').then((m) => ({ default: m.SmartAlertsView })));
const TeamChatView = lazy(() => import('./views/DashboardAndChatViews').then((m) => ({ default: m.TeamChatView })));
const AiCopilotView = lazy(() => import('./views/AiWorkspaceViews').then((m) => ({ default: m.AiCopilotView })));
const AiSettingsPanel = lazy(() => import('./views/AiWorkspaceViews').then((m) => ({ default: m.AiSettingsPanel })));
const AutoFixDiagnosticsModal = lazy(() => import('./views/AiWorkspaceViews').then((m) => ({ default: m.AutoFixDiagnosticsModal })));
const ConfigurationView = lazy(() => import('./views/ConfigurationView').then((m) => ({ default: m.ConfigurationView })));
const AccountMasterView = lazy(() => import('./views/AccountMasterView').then((m) => ({ default: m.AccountMasterView })));
const ItemMasterView = lazy(() => import('./views/ItemMasterView').then((m) => ({ default: m.ItemMasterView })));
const UserMasterView = lazy(() => import('./views/UserMasterView').then((m) => ({ default: m.UserMasterView })));
const PurchaseView = lazy(() => import('./views/PurchaseView').then((m) => ({ default: m.PurchaseView })));
const StoreView = lazy(() => import('./views/StoreView').then((m) => ({ default: m.StoreView })));
const ProductionView = lazy(() => import('./views/ProductionView').then((m) => ({ default: m.ProductionView })));
const QualityNdtView = lazy(() => import('./views/ManufacturingAndQualityViews').then((m) => ({ default: m.QualityNdtView })));
const MaintenanceSuiteView = lazy(() => import('./views/MaintenanceSuiteView').then((m) => ({ default: m.MaintenanceSuiteView })));
const SalesSuiteView = lazy(() => import('./views/SalesSuiteView').then((m) => ({ default: m.SalesSuiteView })));
const PackingDispatchView = lazy(() => import('./views/PackingDispatchView').then((m) => ({ default: m.PackingDispatchView })));
const AccountsBillingView = lazy(() => import('./views/AccountsBillingView').then((m) => ({ default: m.AccountsBillingView })));
const NpdView = lazy(() => import('./views/NpdView').then((m) => ({ default: m.NpdView })));
const ReportHubView = lazy(() => import('./views/ReportHubView').then((m) => ({ default: m.ReportHubView })));
const CompletedArchiveView = lazy(() => import('./views/CompletedArchiveView').then((m) => ({ default: m.CompletedArchiveView })));
const AppSettingsView = lazy(() => import('./views/OperationsToolsAndSettingsViews').then((m) => ({ default: m.AppSettingsView })));
const EngineeringToolsView = lazy(() => import('./views/OperationsToolsAndSettingsViews').then((m) => ({ default: m.EngineeringToolsView })));

const prefetchedRoutes = new Set<string>();
function prefetchDestinationChunk(id: string): void {
  if (prefetchedRoutes.has(id)) return;
  prefetchedRoutes.add(id);
  const loaders: Record<string, () => Promise<unknown>> = {
    DASHBOARD: () => import('./views/DashboardAndChatViews'),
    ALERTS_CENTER: () => import('./views/DashboardAndChatViews'),
    TEAM_CHAT: () => import('./views/DashboardAndChatViews'),
    AI_ASSISTANT: () => import('./views/AiWorkspaceViews'),
    AI_SETTINGS: () => import('./views/AiWorkspaceViews'),
    CONFIGURATION: () => import('./views/ConfigurationView'),
    ACCOUNT_MASTER: () => import('./views/AccountMasterView'),
    ITEM_MASTER: () => import('./views/ItemMasterView'),
    USER_MASTER: () => import('./views/UserMasterView'),
    PURCHASE: () => import('./views/PurchaseView'),
    STORE: () => import('./views/StoreView'),
    PRODUCTION: () => import('./views/ProductionView'),
    OUTSOURCE: () => import('./views/ProductionView'),
    QUALITY_NDT: () => import('./views/ManufacturingAndQualityViews'),
    MAINTENANCE: () => import('./views/MaintenanceSuiteView'),
    SALES: () => import('./views/SalesSuiteView'),
    PACKING_DISPATCH: () => import('./views/PackingDispatchView'),
    ACCOUNTS_BILLING: () => import('./views/AccountsBillingView'),
    NPD: () => import('./views/NpdView'),
    REPORTS: () => import('./views/ReportHubView'),
    COMPLETED_ARCHIVE: () => import('./views/CompletedArchiveView'),
    OPERATIONS_LOG: () => import('./views/OperationsToolsAndSettingsViews'),
    APP_SETTINGS: () => import('./views/OperationsToolsAndSettingsViews'),
    ENGINEERING_TOOLS: () => import('./views/OperationsToolsAndSettingsViews'),
  };
  const load = loaders[id];
  if (load) void load().catch(() => prefetchedRoutes.delete(id));
}
const OperationsLogView = lazy(() => import('./views/OperationsToolsAndSettingsViews').then((m) => ({ default: m.OperationsLogView })));
import {
  APP_VERSION,
  checkDesktopUpdate,
  clearSkippedDesktopUpdate,
  isDesktopUpdateSkipped,
  skipDesktopUpdate,
  type DesktopReleaseManifest,
} from './lib/updater';
import { GVPL_LOGO_ICON_DATA_URI } from './lib/gvplPrintBrand';
import { buildSyncErrorSignature, shouldShowPartialSyncBanner } from './lib/dashboardMetrics';
import { sharedWebObservability } from './lib/observability';
import { sharedWriteIdempotency } from './lib/idempotencyGuard';
import { sharedCircuitBreaker } from './lib/resilientFetch';
import { parseDeepLinkQuery } from './lib/localeAndDeepLink';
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
    case 'COMPLETED_ARCHIVE': return <Archive className={cls} />;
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
    requestFinancialYearChange,
    confirmAction,
    availableFinancialYears,
    currentIndianFy,
    legacyFlags,
    pendingReturnContext,
    returnToCaller,
    clearReturnContext,
    autoFixOpen,
    setAutoFixOpen,
    deleteBlocker,
    closeDeleteBlocker,
    forceDeleteBlockedRecord,
    themeMode,
    setThemeMode,
    signOutUser,
    smartAlerts,
    members,
    onlineUsers,
    notify,
    syncStatus,
    syncErrors,
    pendingSyncCount,
    fromCacheCount,
    isDeviceOffline,
    offlineGraceElapsed,
    isForceSyncing,
    sanitizedRecordCount,
    sanitizedCollections,
    lastSyncedAt,
    lastServerSyncAt,
    isPrimaryCloudTarget,
    resetToPrimaryCloudConfig,
    firebaseConfig,
    resyncAll,
    lastAutoFixUndo,
    undoLastAutoFix,
    selfHealActivity,
    isSelfHealing,
    lastSelfHealSummary,
    dismissLastSelfHealSummary,
    runAiSelfHeal,
    unreadChatCount,
    screenCopilotOpen,
    toggleScreenCopilot,
    explainGuideOpen,
    setExplainGuideOpen,
    askDostOnScreen,
    salesSubSection,
    packingDispatchSubSection,
    setPackingDispatchSubSection,
    commandPaletteOpen,
    setCommandPaletteOpen,
    webAppSettings,
    updateWebAppSettings,
    isPinLocked,
    reauthenticateCurrentUser,
    unlockApp,
    allSalesDocs,
    bomDefinitions,
    allPurchaseDocs,
    allStoreTxns,
    allOutsourceChallans,
    allQcRecords,
    allFinanceVouchers,
  } = useErp();

  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [itemMenuExpanded, setItemMenuExpanded] = useState(false);
  const [userMenuExpanded, setUserMenuExpanded] = useState(false);
  const [purchaseMenuExpanded, setPurchaseMenuExpanded] = useState(false);
  const [storeMenuExpanded, setStoreMenuExpanded] = useState(false);
  const [productionMenuExpanded, setProductionMenuExpanded] = useState(true);
  const [trainAiOpen, setTrainAiOpen] = useState(false);
  const [approvalsInboxOpen, setApprovalsInboxOpen] = useState(false);
  const [onboardingOpen, setOnboardingOpen] = useState(false);
  const [dataHealthDismissed, setDataHealthDismissed] = useState(false);
  const [qrLookupOpen, setQrLookupOpen] = useState(false);
  const onboardingProfile = useMemo(
    () => resolveTourProfile(currentMember?.role, currentMember?.department, isAdmin),
    [currentMember?.role, currentMember?.department, isAdmin]
  );

  useEffect(() => {
    if (accessStatus === 'ACTIVE' && user?.uid && !isOnboardingTourCompleted(user.uid)) {
      setOnboardingOpen(true);
    }
  }, [accessStatus, user?.uid]);

  useEffect(() => {
    const onReplay = () => {
      if (user?.uid) {
        resetOnboardingTourForReplay(user.uid);
      }
      setOnboardingOpen(true);
    };
    window.addEventListener(REPLAY_ONBOARDING_EVENT, onReplay);
    return () => window.removeEventListener(REPLAY_ONBOARDING_EVENT, onReplay);
  }, [user?.uid]);

  const inboxPendingCount = useMemo(
    () =>
      buildApprovalsInboxItems({
        salesDocs: allSalesDocs,
        bomDefinitions,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        financeVouchers: allFinanceVouchers,
      }).length,
    [allSalesDocs, bomDefinitions, allPurchaseDocs, allStoreTxns, allOutsourceChallans, allQcRecords, allFinanceVouchers]
  );
  const [syncDiagOpen, setSyncDiagOpen] = useState(false);
  const [syncDiagCopied, setSyncDiagCopied] = useState(false);
  const [dismissedSyncBannerSignature, setDismissedSyncBannerSignature] = useState<string | null>(null);
  const syncErrorSignature = buildSyncErrorSignature(syncErrors);
  const showSyncErrorBanner = shouldShowPartialSyncBanner(syncErrorSignature, dismissedSyncBannerSignature);

  useEffect(() => {
    if (!syncErrorSignature) {
      setDismissedSyncBannerSignature(null);
    }
  }, [syncErrorSignature]);

  // Auto-update state
  const [updateOpen, setUpdateOpen] = useState(false);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [hasUpdate, setHasUpdate] = useState(false);
  const [updateManifest, setUpdateManifest] = useState<DesktopReleaseManifest | null>(null);
  const [updateError, setUpdateError] = useState<string | null>(null);

  const runUpdateCheck = async (
    openIfAvailableOnly = false,
    overrideRepo?: { owner: string; repo: string }
  ) => {
    if (checkingUpdate) return;
    setCheckingUpdate(true);
    setUpdateError(null);
    if (!openIfAvailableOnly) {
      setUpdateOpen(true);
    }
    const targetOwner = (overrideRepo?.owner || webAppSettings.githubRepoOwner || '').trim();
    const targetRepo = (overrideRepo?.repo || webAppSettings.githubRepoName || '').trim();
    try {
      const res = await checkDesktopUpdate(targetOwner, targetRepo);
      const stamp = new Date().toLocaleString('en-IN');
      updateWebAppSettings({ lastCheckedTimestamp: stamp });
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
      if (openIfAvailableOnly && effectiveHasUpdate) {
        setUpdateOpen(true);
      }
    } catch (err) {
      if (!openIfAvailableOnly) {
        setUpdateError(
          err instanceof Error
            ? `Update check failed: ${err.message}`
            : 'Update check failed due to an unexpected error.'
        );
      }
    } finally {
      setCheckingUpdate(false);
    }
  };

  // Silent update check 4 seconds after entering workspace (only when enabled)
  useEffect(() => {
    if (accessStatus !== 'ACTIVE' || !webAppSettings.autoCheckUpdates) return;
    const t = window.setTimeout(() => {
      void runUpdateCheck(true);
    }, 4000);
    return () => window.clearTimeout(t);
  }, [accessStatus, webAppSettings.autoCheckUpdates]);

  // Global Ctrl+K / Cmd+K Smart Command Palette shortcut & AI QR Lookup event
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCommandPaletteOpen(!commandPaletteOpen);
      }
    };
    const onOpenQr = () => setQrLookupOpen(true);
    window.addEventListener('keydown', onKey);
    window.addEventListener('gvpl:open-qr-lookup', onOpenQr);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('gvpl:open-qr-lookup', onOpenQr);
    };
  }, [commandPaletteOpen, setCommandPaletteOpen]);

  // One-time allowlist-validated URL deep-link navigation (?module=...&record=...&kind=...)
  const deepLinkAppliedRef = React.useRef(false);
  useEffect(() => {
    if (deepLinkAppliedRef.current || accessStatus !== 'ACTIVE') return;
    deepLinkAppliedRef.current = true;
    const link = parseDeepLinkQuery(window.location.search);
    if (link && canAccessModule(link.module)) {
      setDestination(link.module);
    }
  }, [accessStatus, canAccessModule, setDestination]);

  if (accessStatus !== 'ACTIVE') {
    return <AuthGate />;
  }

  if (isPinLocked && webAppSettings.pinLockEnabled && webAppSettings.pinHash) {
    return (
      <AppLockPinGateWeb
        expectedPinHash={webAppSettings.pinHash}
        onUnlocked={unlockApp}
        onEmergencySignOut={() => {
          updateWebAppSettings({ pinLockEnabled: false });
          unlockApp();
          void signOutUser();
        }}
        onReauthUnlock={reauthenticateCurrentUser}
      />
    );
  }

  const visibleNavItems = NAV_ITEMS.filter((n) => canAccessModule(n.id));
  const groups = Array.from(new Set(visibleNavItems.map((n) => n.group)));
  const currentNav = NAV_ITEMS.find((n) => n.id === destination);
  const onlineCount = onlineUsers.length;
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
                      onMouseEnter={() => prefetchDestinationChunk(item.id)}
                      onFocus={() => prefetchDestinationChunk(item.id)}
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
            onClick={() => {
              void (async () => {
                const ok = await confirmAction({
                  title: 'Sign Out?',
                  message: `Do you want to sign out of ${currentMember?.displayName || user?.displayName || 'your GVPL account'}?`,
                  confirmLabel: 'Yes, Sign Out',
                  cancelLabel: 'No, Stay',
                  tone: 'danger',
                });
                if (ok) void signOutUser();
              })();
            }}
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
                <button
                  type="button"
                  onClick={() => {
                    setSyncDiagCopied(false);
                    setSyncDiagOpen(true);
                  }}
                  className="inline-flex items-center gap-1 hover:text-[var(--gvpl-text)] cursor-pointer"
                  title={`Open Sync Status & Diagnostics | DB: ${firebaseConfig?.databaseId || '-'} | Last Server Sync: ${lastServerSyncAt || 'Not yet verified'}`}
                >
                  <span
                    className={`w-2 h-2 rounded-full ${
                      Object.keys(syncErrors).length >= 34
                        ? 'bg-rose-500'
                        : isDeviceOffline && offlineGraceElapsed
                        ? 'bg-amber-500'
                        : Object.keys(syncErrors).length > 0
                        ? 'bg-amber-500'
                        : !isPrimaryCloudTarget
                        ? 'bg-amber-500'
                        : isForceSyncing || pendingSyncCount > 0 || !lastServerSyncAt
                        ? 'bg-amber-500 animate-pulse'
                        : 'bg-emerald-500'
                    }`}
                  />
                  {Object.keys(syncErrors).length >= 34
                    ? `Sync Error (${Object.keys(syncErrors).length})`
                    : isDeviceOffline && offlineGraceElapsed
                    ? `Offline Cache • ${onlineCount} Online`
                    : Object.keys(syncErrors).length > 0
                    ? `Partial Sync (${Object.keys(syncErrors).length}) • ${onlineCount} Online`
                    : !isPrimaryCloudTarget
                    ? `Custom DB • ${onlineCount} Online`
                    : isForceSyncing
                    ? 'Syncing...'
                    : pendingSyncCount > 0
                    ? `Syncing (${pendingSyncCount} pending)...`
                    : lastServerSyncAt || syncStatus === 'LIVE'
                    ? `Cloud Live • ${onlineCount} Online`
                    : 'Syncing Cloud...'}
                  {(lastServerSyncAt || lastSyncedAt) && !isForceSyncing && !(isDeviceOffline && offlineGraceElapsed)
                    ? ` • ${lastServerSyncAt || lastSyncedAt}`
                    : ''}
                </button>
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
              onClick={() => setCommandPaletteOpen(true)}
              className="hidden md:inline-flex items-center gap-2 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs text-[var(--gvpl-text-meta)] hover:border-[var(--gvpl-accent)]"
            >
              <Search className="w-3.5 h-3.5" />
              <span>Command Palette...</span>
              <kbd className="px-1.5 py-0.5 text-[10px] font-mono rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                Ctrl+K
              </kbd>
            </button>

            <button
              type="button"
              onClick={() => void resyncAll(true)}
              disabled={isForceSyncing}
              title="Force Re-Sync Live Cloud Data"
              className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] disabled:opacity-60 text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)]"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isForceSyncing || syncStatus === 'SYNCING' ? 'animate-spin text-amber-500' : ''}`} />
              <span className="hidden xl:inline">{isForceSyncing ? 'Syncing...' : 'Force Sync'}</span>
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
              onClick={() =>
                updateWebAppSettings({
                  activeOperatorMode: webAppSettings.activeOperatorMode === 'APPROVER' ? 'MAKER' : 'APPROVER',
                })
              }
              title={`Operator Mode (${webAppSettings.activeOperatorMode}) — Click to switch between MAKER & APPROVER`}
              className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-bold ${
                webAppSettings.activeOperatorMode === 'APPROVER'
                  ? 'border-emerald-500/50 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                  : 'border-amber-500/50 bg-amber-500/15 text-amber-800 dark:text-amber-300'
              }`}
            >
              <span>{webAppSettings.activeOperatorMode === 'APPROVER' ? 'APPROVER' : 'MAKER'}</span>
            </button>

            <BackgroundJobsControl />

            <button
              type="button"
              onClick={() => setApprovalsInboxOpen(true)}
              title="Open Maker-Checker Approvals Inbox"
              className="relative inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <ClipboardCheck className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
              <span className="hidden xl:inline">Approvals</span>
              {inboxPendingCount > 0 && (
                <span className="px-1.5 py-0.2 rounded-full bg-rose-600 text-white text-[10px] font-bold">
                  {inboxPendingCount}
                </span>
              )}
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
              onChange={(e) => {
                const nextFy = e.target.value;
                void requestFinancialYearChange(nextFy);
              }}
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

        {financialYear !== currentIndianFy && (
          <div
            data-testid="non-current-fy-banner"
            className="px-4 py-2 bg-amber-500/15 border-b border-amber-500/50 text-amber-900 dark:text-amber-200 text-xs font-semibold flex flex-wrap items-center justify-between gap-2"
          >
            <div className="flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-amber-600 dark:text-amber-400 shrink-0" />
              <span>
                Viewing FY <strong>{financialYear}</strong> ({financialYear < currentIndianFy ? 'Past' : 'Future'} Financial Year) — Transactions are filtered to this year.
              </span>
            </div>
            <button
              type="button"
              onClick={() => void requestFinancialYearChange(currentIndianFy)}
              data-testid="switch-to-current-fy-btn"
              className="px-2.5 py-1 rounded bg-amber-600 hover:bg-amber-700 text-white text-[11px] font-bold shrink-0"
            >
              Switch to FY {currentIndianFy}
            </button>
          </div>
        )}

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

        {!isPrimaryCloudTarget && (
          <div className="px-4 py-2 bg-amber-50 dark:bg-amber-950/70 border-b border-amber-400 dark:border-amber-700 flex flex-wrap items-center justify-between gap-2 text-xs text-amber-900 dark:text-amber-100">
            <div className="flex items-center gap-2 min-w-0">
              <AlertTriangle className="w-4 h-4 shrink-0 text-amber-600 dark:text-amber-300" />
              <span className="truncate">
                <strong>Database Mismatch Warning:</strong> PC is connected to{' '}
                <code className="font-mono">{firebaseConfig?.projectId || '-'}</code> /{' '}
                <code className="font-mono">{firebaseConfig?.databaseId || '-'}</code> instead of Primary GVPL Cloud. Deletes will not match Android Phone.
              </span>
            </div>
            <button
              type="button"
              onClick={() => void resetToPrimaryCloudConfig()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-amber-600 hover:bg-amber-700 text-white text-[11px] font-semibold shrink-0"
            >
              Switch to Primary GVPL Cloud
            </button>
          </div>
        )}

        {showSyncErrorBanner && Object.keys(syncErrors).length > 0 && (
          <div
            className={`px-4 py-2 border-b flex flex-wrap items-center justify-between gap-2 text-xs ${
              Object.keys(syncErrors).length >= 34
                ? 'bg-rose-50 dark:bg-rose-950/70 border-rose-300 dark:border-rose-800 text-rose-700 dark:text-rose-200'
                : 'bg-amber-50 dark:bg-amber-950/60 border-amber-300 dark:border-amber-800 text-amber-900 dark:text-amber-100'
            }`}
          >
            <div className="flex items-center gap-2 min-w-0">
              <AlertTriangle className="w-4 h-4 shrink-0" />
              <span className="truncate">
                <strong>
                  {Object.keys(syncErrors).length >= 34
                    ? `Sync Error (${Object.keys(syncErrors).length})`
                    : `Partial Sync (${Object.keys(syncErrors).length})`}
                  :
                </strong>{' '}
                {Object.keys(syncErrors).slice(0, 3).join(', ')}
                {Object.keys(syncErrors).length > 3 ? ` +${Object.keys(syncErrors).length - 3} more` : ''}
                {' — '}
                {Object.values(syncErrors)[0]}
              </span>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              <button
                type="button"
                onClick={() => {
                  setSyncDiagCopied(false);
                  setSyncDiagOpen(true);
                }}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-current/30 bg-white/60 dark:bg-slate-900/40 text-[11px] font-semibold"
              >
                Diagnostics
              </button>
              <button
                type="button"
                onClick={() => void resyncAll(true)}
                disabled={isForceSyncing}
                className={`inline-flex items-center gap-1 px-2.5 py-1 rounded text-white text-[11px] font-semibold disabled:opacity-60 ${
                  Object.keys(syncErrors).length >= 34 ? 'bg-rose-600' : 'bg-amber-600'
                }`}
              >
                <RefreshCw className={`w-3 h-3 ${isForceSyncing ? 'animate-spin' : ''}`} /> Force Sync
              </button>
              <button
                type="button"
                aria-label="Hide Partial Sync banner"
                onClick={() => setDismissedSyncBannerSignature(syncErrorSignature)}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-current/30 bg-white/60 dark:bg-slate-900/40 text-[11px] font-semibold"
              >
                Hide
              </button>
            </div>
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

        {lastSelfHealSummary && (
          <div
            data-testid="ai-self-heal-banner"
            className="px-4 py-1.5 bg-emerald-50 dark:bg-emerald-950/50 border-b border-emerald-200 dark:border-emerald-800 flex flex-wrap items-center justify-between gap-2 text-xs text-emerald-900 dark:text-emerald-200"
          >
            <div className="flex items-center gap-2 min-w-0">
              <Sparkles className="w-4 h-4 text-emerald-600 dark:text-emerald-300 shrink-0" />
              <span className="truncate">
                <strong>AI Self-Heal:</strong> {lastSelfHealSummary}
              </span>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              {lastAutoFixUndo && (
                <button
                  type="button"
                  onClick={() => void undoLastAutoFix()}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-amber-400/60 bg-amber-50 dark:bg-amber-950/40 text-amber-800 dark:text-amber-200 text-[11px] font-bold hover:bg-amber-100"
                >
                  <RotateCcw className="w-3 h-3" />
                  Undo
                </button>
              )}
              <button
                type="button"
                onClick={() => setAutoFixOpen(true)}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-emerald-400/60 bg-white/70 dark:bg-slate-900/50 text-emerald-800 dark:text-emerald-200 text-[11px] font-semibold hover:bg-white"
              >
                View Log
              </button>
              <button
                type="button"
                onClick={dismissLastSelfHealSummary}
                aria-label="Dismiss AI Self-Heal notice"
                className="p-1 rounded hover:bg-emerald-200/50 dark:hover:bg-emerald-900/60"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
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
              onAutoHealAndRetry={() => runAiSelfHeal('ERROR_BOUNDARY', { retryFailedListeners: true })}
              compact
            >
              <Suspense fallback={<ModuleSkeletonLoader title={currentNav?.title || destination} />}>
                {destination === 'DASHBOARD' && (
                  <DashboardView onOpenApprovalsInbox={() => setApprovalsInboxOpen(true)} />
                )}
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
                {destination === 'PACKING_DISPATCH' && <PackingDispatchView />}
                {destination === 'REPORTS' && <ReportHubView />}
                {destination === 'COMPLETED_ARCHIVE' && <CompletedArchiveView />}
                {destination === 'OPERATIONS_LOG' && <OperationsLogView />}
                {destination === 'ENGINEERING_TOOLS' && <EngineeringToolsView />}
                {destination === 'AI_SETTINGS' && <AiSettingsPanel />}
                {destination === 'APP_SETTINGS' && (
                  <AppSettingsView
                    checkingUpdate={checkingUpdate}
                    onCheckUpdate={(overrideRepo) => void runUpdateCheck(false, overrideRepo)}
                  />
                )}
              </Suspense>
            </ErrorBoundary>
          </main>
          <Suspense fallback={null}>
            <GeminiScreenCopilotPanel />
          </Suspense>
        </div>
      </div>

      {/* Smart Command Palette (Ctrl+K) & Train My AI */}
      {commandPaletteOpen && (
        <Suspense fallback={null}>
          <AiCommandPaletteModal
            open={commandPaletteOpen}
            onClose={() => setCommandPaletteOpen(false)}
            onOpenTrainAi={() => setTrainAiOpen(true)}
          />
        </Suspense>
      )}
      {trainAiOpen && (
        <Suspense fallback={null}>
          <TrainAiModal open={trainAiOpen} onClose={() => setTrainAiOpen(false)} />
        </Suspense>
      )}

      {/* Desktop / Web Auto-Update Modal */}
      <UpdateModal
        open={updateOpen}
        checking={checkingUpdate}
        hasUpdate={hasUpdate}
        manifest={updateManifest}
        error={updateError}
        releasesUrl={`https://github.com/${(webAppSettings.githubRepoOwner || 'boomku3-svg').trim()}/${(webAppSettings.githubRepoName || 'gvpl-nexus-erp').trim()}/releases`}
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
      {deleteBlocker.open && (
        <Suspense fallback={null}>
          <LinkedRecordsBlockerModal
            open={deleteBlocker.open}
            mode={deleteBlocker.mode || 'DELETE'}
            targetLabel={deleteBlocker.targetLabel}
            links={deleteBlocker.links}
            isAdmin={isAdmin}
            onForceDelete={isAdmin && deleteBlocker.mode !== 'REVERSE' ? () => void forceDeleteBlockedRecord() : undefined}
            onClose={closeDeleteBlocker}
            onJumpToLink={(dest, sub) => {
              setDestination(dest);
              if (dest === 'ITEM_MASTER' && sub) setItemSubSection(sub as never);
              if (dest === 'USER_MASTER' && sub) setUserSubSection(sub as never);
              if ((dest === 'PRODUCTION' || dest === 'OUTSOURCE') && sub) setProductionSubSection(sub as never);
              if (dest === 'STORE' && sub) setStoreSubSection(sub as never);
              if (dest === 'PURCHASE' && sub) setPurchaseSubSection(sub as never);
              if (dest === 'SALES' && sub) setSalesSubSection(sub as never);
              if (dest === 'PACKING_DISPATCH' && sub) setPackingDispatchSubSection(sub as never);
            }}
          />
        </Suspense>
      )}

      {autoFixOpen && (
        <Suspense fallback={null}>
          <AutoFixDiagnosticsModal open={autoFixOpen} onClose={() => setAutoFixOpen(false)} />
        </Suspense>
      )}

      {qrLookupOpen && (
        <Suspense fallback={null}>
          <UniversalQrLookupModal open={qrLookupOpen} onClose={() => setQrLookupOpen(false)} />
        </Suspense>
      )}

      {approvalsInboxOpen && (
        <Suspense fallback={null}>
          <ApprovalsInboxModal open={approvalsInboxOpen} onClose={() => setApprovalsInboxOpen(false)} />
        </Suspense>
      )}

      {onboardingOpen && (
        <Suspense fallback={null}>
          <OnboardingTourModal
            open={onboardingOpen}
            profile={onboardingProfile}
            onJumpToDestination={(dest) => setDestination(dest)}
            onClose={() => {
              if (user?.uid) {
                markOnboardingTourCompleted(user.uid);
              }
              setOnboardingOpen(false);
            }}
          />
        </Suspense>
      )}

      {explainGuideOpen && (
        <Suspense fallback={null}>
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
                        : destination === 'PACKING_DISPATCH'
                          ? packingDispatchSubSection
                          : undefined
            }
            onAskDostLive={(question) => askDostOnScreen(question)}
          />
        </Suspense>
      )}

      {syncDiagOpen && (
        <div
          className="fixed inset-0 z-[80] bg-slate-950/50 backdrop-blur-[1px] flex items-center justify-center p-4"
          onClick={() => setSyncDiagOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Sync Status and Diagnostics"
            className="w-full max-w-lg rounded-xl bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] shadow-2xl overflow-hidden text-[var(--gvpl-text)]"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-4 py-3 border-b border-[var(--gvpl-border)] flex items-center justify-between gap-3">
              <div className="flex items-center gap-2 min-w-0">
                <ShieldCheck className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
                <h2 className="text-sm font-bold truncate">Sync Status &amp; Diagnostics</h2>
              </div>
              <button
                type="button"
                aria-label="Close Sync Diagnostics"
                onClick={() => setSyncDiagOpen(false)}
                className="p-1.5 rounded-md hover:bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-4 space-y-3 max-h-[65vh] overflow-y-auto text-xs">
              <div className="grid grid-cols-2 gap-2">
                <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Network</div>
                  <div className="font-semibold mt-0.5">
                    {isDeviceOffline && offlineGraceElapsed
                      ? 'Offline (Grace Elapsed)'
                      : isDeviceOffline
                      ? 'Reconnecting (5s Grace)'
                      : 'Online'}
                  </div>
                </div>
                <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Sync State</div>
                  <div className="font-semibold mt-0.5">
                    {Object.keys(syncErrors).length >= 34
                      ? `Sync Error (${Object.keys(syncErrors).length})`
                      : Object.keys(syncErrors).length > 0
                      ? `Partial Sync (${Object.keys(syncErrors).length} failing)`
                      : isForceSyncing
                      ? 'Syncing...'
                      : isDeviceOffline && offlineGraceElapsed
                      ? 'Offline Cache'
                      : 'Cloud Live'}
                  </div>
                </div>
                <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Workspace / FY</div>
                  <div className="font-mono font-semibold mt-0.5 truncate">
                    {ERP_CONSTANTS.WORKSPACE_ID} / {financialYear}
                  </div>
                </div>
                <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Last Server Sync</div>
                  <div className="font-semibold mt-0.5 truncate">{lastServerSyncAt || 'Not yet verified'}</div>
                </div>
              </div>

              <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[var(--gvpl-text-meta)]">Project</span>
                  <span className="font-mono truncate">{firebaseConfig?.projectId || '-'}</span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[var(--gvpl-text-meta)]">Database</span>
                  <span className="font-mono truncate">{firebaseConfig?.databaseId || '-'}</span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[var(--gvpl-text-meta)]">Primary Target</span>
                  <span className="font-semibold">{isPrimaryCloudTarget ? 'Yes' : 'No (Custom DB)'}</span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[var(--gvpl-text-meta)]">Pending / Cached / Sanitized</span>
                  <span className="font-mono font-semibold">
                    {pendingSyncCount} / {fromCacheCount} / {sanitizedRecordCount}
                  </span>
                </div>
                {(() => {
                  const snap = sharedWebObservability.snapshot(sharedCircuitBreaker.listOpenOrHalfOpen());
                  const idem = sharedWriteIdempotency.getSummary();
                  return (
                    <div className="flex flex-col gap-1 pt-1 border-t border-[var(--gvpl-border)]">
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[var(--gvpl-text-meta)]">Latency (p50 / p95)</span>
                        <span className="font-mono font-semibold">
                          {snap.p50Ms}ms / {snap.p95Ms}ms ({snap.totalOps} ops)
                        </span>
                      </div>
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[var(--gvpl-text-meta)]">Slow Ops (&gt;=800ms) / Errors</span>
                        <span
                          className={`font-mono font-semibold ${
                            snap.slowOps > 0 || snap.errorOps > 0 ? 'text-amber-600 dark:text-amber-400' : ''
                          }`}
                        >
                          {snap.slowOps} / {snap.errorOps}
                        </span>
                      </div>
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[var(--gvpl-text-meta)]">Idempotency Shield</span>
                        <span className="font-mono font-semibold">
                          {idem.dedupedHits} blocked / {idem.totalTracked} tracked
                        </span>
                      </div>
                      {snap.openCircuits.length > 0 && (
                        <div className="text-[11px] font-mono text-rose-600 dark:text-rose-400 break-words">
                          Open Circuits: {snap.openCircuits.join(', ')}
                        </div>
                      )}
                    </div>
                  );
                })()}
              </div>

              <div className="space-y-1.5">
                <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
                  Collection Status ({Object.keys(syncErrors).length} failing)
                </div>
                {Object.keys(syncErrors).length === 0 ? (
                  <div className="p-2.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200">
                    All active cloud collections are healthy with no listener errors.
                  </div>
                ) : (
                  <div className="space-y-1.5">
                    {Object.entries(syncErrors).map(([colName, errMsg]) => (
                      <div
                        key={colName}
                        className="p-2 rounded-lg bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800 text-rose-800 dark:text-rose-200"
                      >
                        <div className="font-mono font-semibold">{colName}</div>
                        <div className="text-[11px] break-words mt-0.5">{errMsg}</div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {selfHealActivity.length > 0 && (
                <div className="p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] space-y-1">
                  <div className="flex items-center justify-between gap-2 text-[11px]">
                    <span className="font-semibold text-[var(--gvpl-text)]">Last AI Self-Heal Run</span>
                    <span className="font-mono text-[10px] text-[var(--gvpl-text-meta)]">
                      {selfHealActivity[0].trigger} • {selfHealActivity[0].timestamp}
                    </span>
                  </div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">{selfHealActivity[0].summary}</div>
                </div>
              )}
            </div>
            <div className="px-4 py-3 border-t border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2 bg-[var(--gvpl-bg)]">
              <button
                type="button"
                onClick={() => {
                  const snap = sharedWebObservability.snapshot(sharedCircuitBreaker.listOpenOrHalfOpen());
                  const failingLines = Object.entries(syncErrors).map(([k, v]) => `  - ${k}: ${v}`);
                  const diag = [
                    'GVPL Nexus ERP Sync Diagnostics (Web/Desktop)',
                    `Network: ${isDeviceOffline ? (offlineGraceElapsed ? 'Offline' : 'Reconnecting (grace)') : 'Online'}`,
                    `Sync Status: ${syncStatus}`,
                    `Project: ${firebaseConfig?.projectId || '-'}`,
                    `Database: ${firebaseConfig?.databaseId || '-'}`,
                    `Primary Cloud Target: ${isPrimaryCloudTarget ? 'Yes' : 'No'}`,
                    `Workspace: ${ERP_CONSTANTS.WORKSPACE_ID}`,
                    `Financial Year: ${financialYear}`,
                    `Last Server Sync: ${lastServerSyncAt || 'Not yet verified'}`,
                    `Last Local/Live Sync: ${lastSyncedAt || '-'}`,
                    `Pending Writes: ${pendingSyncCount}`,
                    `Cached Collections: ${fromCacheCount}`,
                    `Sanitized Docs: ${sanitizedRecordCount}`,
                    `Telemetry: ops=${snap.totalOps}, p50=${snap.p50Ms}ms, p95=${snap.p95Ms}ms, slow=${snap.slowOps}, errs=${snap.errorOps}`,
                    `Idempotency Shield: deduped=${sharedWriteIdempotency.getSummary().dedupedHits}, tracked=${sharedWriteIdempotency.getSummary().totalTracked}`,
                    `Open Circuits: ${snap.openCircuits.length > 0 ? snap.openCircuits.join(', ') : 'None'}`,
                    `Failing Collections (${failingLines.length}):`,
                    ...(failingLines.length > 0 ? failingLines : ['  None']),
                  ].join('\n');
                  if (navigator?.clipboard?.writeText) {
                    void navigator.clipboard.writeText(diag).then(() => {
                      setSyncDiagCopied(true);
                      notify('Sync diagnostics copied to clipboard.', 'info');
                    });
                  } else {
                    notify('Clipboard unavailable in this browser.', 'error');
                  }
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold hover:border-[var(--gvpl-accent)]"
              >
                {syncDiagCopied ? <Check className="w-3.5 h-3.5 text-emerald-500" /> : <Copy className="w-3.5 h-3.5" />}
                {syncDiagCopied ? 'Copied' : 'Copy Diagnostics'}
              </button>
              <div className="flex flex-wrap items-center gap-2">
                {syncErrorSignature && dismissedSyncBannerSignature === syncErrorSignature && (
                  <button
                    type="button"
                    onClick={() => setDismissedSyncBannerSignature(null)}
                    className="px-3 py-1.5 rounded-md border border-amber-500/50 text-amber-700 dark:text-amber-300 text-xs font-semibold"
                  >
                    Show Banner
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setSyncDiagOpen(false)}
                  className="px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold"
                >
                  Close
                </button>
                <button
                  type="button"
                  disabled={isSelfHealing || isForceSyncing}
                  onClick={() => void runAiSelfHeal('SYNC_RECOVERY', { silent: false, retryFailedListeners: true })}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-emerald-500/50 bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-500 disabled:opacity-60"
                >
                  <Sparkles className={`w-3.5 h-3.5 ${isSelfHealing ? 'animate-spin' : ''}`} />
                  {isSelfHealing ? 'Healing...' : 'Auto-Heal & Force Sync'}
                </button>
                <button
                  type="button"
                  disabled={isForceSyncing}
                  onClick={() => void resyncAll(true)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold disabled:opacity-60"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${isForceSyncing ? 'animate-spin' : ''}`} />
                  {isForceSyncing ? 'Syncing...' : 'Force Sync'}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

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
