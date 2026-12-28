import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowRight,
  Bell,
  Bot,
  Boxes,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Copy,
  Factory,
  FileText,
  Gauge,
  Globe,
  MessageSquare,
  Monitor,
  PackageCheck,
  RefreshCw,
  Search,
  Send,
  ShieldAlert,
  ShieldCheck,
  ShoppingCart,
  Smartphone,
  Trash2,
  Truck,
  Users,
  Wrench,
  X,
} from 'lucide-react';
import { formatPlatformBadgeLabel } from '../lib/presenceEngine';
import { useErp } from '../context/ErpContext';
import { useDebouncedValue } from '../lib/useDebouncedValue';
import { KpiCard, StatusBadge } from '../components/UiPrimitives';
import { MdAnalyticsCharts } from '../components/MdAnalyticsCharts';
import { computeDashboardMetrics, resolveCloudSyncBadge } from '../lib/dashboardMetrics';
import { scanErpHealth } from '../lib/erpDiagnostics';
import {
  PLANT_CHANNELS,
  QUICK_PLANT_TEMPLATES,
  filterTeamMessages,
  listOtherStaffDmThreads,
  threadKeyFor,
  type AdminDmPairThread,
} from '../lib/teamChatEngine';
import {
  ALERT_CATEGORIES,
  SNOOZE_24H_MS,
  SNOOZE_4H_MS,
  filterSmartAlerts,
  formatSnoozeRemaining,
  isAlertTriaged,
} from '../lib/smartAlertsEngine';
import { APP_VERSION } from '../lib/updater';
import { buildApprovalsInboxItems } from '../lib/enterpriseUpgradeEngine';
import { parseAnyDate } from '../lib/salesHelpers';
import type { TeamMessageRecord } from '../types/erp';

function formatInrCompact(val: number): string {
  const abs = Math.abs(val);
  const sign = val < 0 ? '-' : '';
  if (abs >= 1e7) return `${sign}INR ${(abs / 1e7).toFixed(2)} Cr`;
  if (abs >= 1e5) return `${sign}INR ${(abs / 1e5).toFixed(2)} L`;
  if (abs >= 1e3) return `${sign}INR ${(abs / 1e3).toFixed(1)} K`;
  return `${sign}INR ${abs.toFixed(0)}`;
}

function formatQty(val: number): string {
  return Number.isInteger(val) ? String(val) : val.toFixed(2).replace(/\.?0+$/, '');
}

export const DashboardView: React.FC<{ onOpenApprovalsInbox?: () => void }> = ({
  onOpenApprovalsInbox,
}) => {
  const {
    companyInfo,
    financialYear,
    configMasters,
    parties,
    items,
    bomDefinitions,
    prcOrders,
    allPrcOrders,
    storeTxns,
    allStoreTxns,
    qcRecords,
    allQcRecords,
    dispatchRecords,
    allDispatchRecords,
    purchaseDocs,
    allPurchaseDocs,
    salesDocs,
    allSalesDocs,
    outsourceChallans,
    allOutsourceChallans,
    financeVouchers,
    shiftAttendance,
    machineDowntime,
    members,
    onlineUsers: liveOnlineUsers,
    auditLogs,
    smartAlerts,
    isAdmin,
    syncStatus,
    syncErrors,
    pendingSyncCount,
    fromCacheCount,
    isDeviceOffline,
    offlineGraceElapsed,
    lastServerSyncAt,
    lastSyncedAt,
    resyncAll,
    notify,
    setDestination,
    setAutoFixOpen,
  } = useErp();

  const [stageFilter, setStageFilter] = useState<'ACTIVE' | 'ALL'>('ACTIVE');

  const metrics = useMemo(
    () =>
      computeDashboardMetrics({
        financialYear,
        items,
        bomDefinitions,
        prcs: prcOrders,
        purchaseDocs,
        storeTxns,
        qcRecords,
        dispatches: dispatchRecords,
        allDispatches: allDispatchRecords,
        salesDocs,
        allSalesDocs,
        outsourceChallans,
        financeVouchers,
        shiftAttendance,
        machineDowntime,
      }),
    [
      financialYear,
      items,
      bomDefinitions,
      prcOrders,
      purchaseDocs,
      storeTxns,
      qcRecords,
      dispatchRecords,
      allDispatchRecords,
      salesDocs,
      allSalesDocs,
      outsourceChallans,
      financeVouchers,
      shiftAttendance,
      machineDowntime,
    ]
  );

  const cloudSync = useMemo(
    () =>
      resolveCloudSyncBadge({
        syncErrorsCount: Object.keys(syncErrors).length,
        pendingSyncCount,
        fromCacheCount,
        syncStatus,
        lastServerSyncAt: lastServerSyncAt || lastSyncedAt,
        isDeviceOffline,
        offlineGraceElapsed,
      }),
    [syncErrors, pendingSyncCount, fromCacheCount, syncStatus, lastServerSyncAt, lastSyncedAt, isDeviceOffline, offlineGraceElapsed]
  );

  const diagnosticIssues = useMemo(
    () =>
      scanErpHealth({
        items,
        parties,
        configMasters,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcOrders: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        salesDocs: allSalesDocs,
        dispatchRecords: allDispatchRecords,
      }),
    [
      items,
      parties,
      configMasters,
      allPurchaseDocs,
      allStoreTxns,
      allPrcOrders,
      allOutsourceChallans,
      allQcRecords,
      allSalesDocs,
      allDispatchRecords,
    ]
  );

  const onlineUsers = liveOnlineUsers;
  const onlineByUid = useMemo(() => {
    const map = new Map<string, (typeof liveOnlineUsers)[number]>();
    liveOnlineUsers.forEach((u) => map.set(u.uid, u));
    return map;
  }, [liveOnlineUsers]);
  const pendingApprovals = members.filter((m) => !m.active || m.role === 'pending');

  const activeStageWorkloads = useMemo(
    () => metrics.stageWorkloads.filter((s) => s.pendingQc > 0 || s.pendingQty > 0 || s.stockQty > 0),
    [metrics.stageWorkloads]
  );
  const visibleStages = stageFilter === 'ACTIVE' ? activeStageWorkloads : metrics.stageWorkloads;

  const topBottleneckStage = useMemo(() => {
    const scored = metrics.stageWorkloads
      .map((s) => ({ ...s, load: (Number(s.pendingQty) || 0) + (Number(s.pendingQc) || 0) }))
      .filter((s) => s.load > 0)
      .sort((a, b) => b.load - a.load);
    return scored[0] || null;
  }, [metrics.stageWorkloads]);

  const orderAgingStats = useMemo(() => {
    const salesOrderMap = new Map<string, Date>();
    allSalesDocs
      .filter((d) => d.docType === 'SALES_ORDER')
      .forEach((so) => {
        const dt = parseAnyDate(so.docDate);
        if (dt && so.docNo) salesOrderMap.set(so.docNo.trim().toLowerCase(), dt);
      });
    const dispatchedDays: number[] = [];
    allDispatchRecords
      .filter((d) => (d.recordType || 'DISPATCH_CHALLAN') !== 'PACKING' && d.soNo)
      .forEach((dc) => {
        const soDate = salesOrderMap.get(dc.soNo.trim().toLowerCase());
        const dcDate = parseAnyDate(dc.dispatchDate);
        if (soDate && dcDate) {
          const days = Math.max(0, Math.round((dcDate.getTime() - soDate.getTime()) / 86400000));
          dispatchedDays.push(days);
        }
      });
    if (dispatchedDays.length > 0) {
      const avg = dispatchedDays.reduce((s, d) => s + d, 0) / dispatchedDays.length;
      return { avgDays: avg, count: dispatchedDays.length, mode: 'Dispatched SOs' };
    }
    const nowMs = Date.now();
    const openDays = allSalesDocs
      .filter((d) => d.docType === 'SALES_ORDER' && !['COMPLETED', 'CLOSED', 'CANCELLED'].includes(d.status))
      .map((so) => {
        const dt = parseAnyDate(so.docDate);
        return dt ? Math.max(0, Math.round((nowMs - dt.getTime()) / 86400000)) : null;
      })
      .filter((x): x is number => x !== null);
    if (openDays.length > 0) {
      const avg = openDays.reduce((s, d) => s + d, 0) / openDays.length;
      return { avgDays: avg, count: openDays.length, mode: 'Open SO Aging' };
    }
    return { avgDays: null as number | null, count: 0, mode: 'No SO Dates' };
  }, [allSalesDocs, allDispatchRecords]);

  const openApprovalQueue = useMemo(
    () =>
      buildApprovalsInboxItems({
        salesDocs: allSalesDocs,
        bomDefinitions,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        financeVouchers,
      }),
    [
      allSalesDocs,
      bomDefinitions,
      allPurchaseDocs,
      allStoreTxns,
      allOutsourceChallans,
      allQcRecords,
      financeVouchers,
    ]
  );

  const demandDisplayValue =
    metrics.demandCoveragePct === null ? 'No Demand' : `${metrics.demandCoveragePct.toFixed(1)}%`;
  const demandSubtitle =
    metrics.openDemandQty > 0
      ? `${metrics.mrpShortageCount} MRP shortages • ${formatQty(metrics.openDemandQty)} open qty`
      : `${metrics.mrpShortageCount} MRP shortages • No open SOs`;

  const qcDisplayValue = metrics.qcPassRatePct === null ? '—' : `${metrics.qcPassRatePct.toFixed(1)}%`;
  const qcSubtitle =
    metrics.qcDecidedCount > 0
      ? `${metrics.qcPassedCount}/${metrics.qcDecidedCount} passed • ${metrics.defectRatePct.toFixed(1)}% defect`
      : `0 decided • ${metrics.qcPendingHoldCount} pending/hold`;

  const dispatchSubtitle = [
    `${metrics.pendingPackingCount} packed`,
    metrics.todayDispatchCount > 0 ? `${metrics.todayDispatchCount} today` : '',
    metrics.delayedDispatchCount > 0 ? `${metrics.delayedDispatchCount} delayed` : '',
  ]
    .filter(Boolean)
    .join(' • ');

  const totalTrendSo = metrics.monthlyTrend.reduce((s, p) => s + p.salesOrderValue, 0);
  const totalTrendInv = metrics.monthlyTrend.reduce((s, p) => s + p.invoiceValue, 0);
  const hasAnyTrendData = totalTrendSo > 0 || totalTrendInv > 0;
  const maxTrendVal = Math.max(
    1,
    ...metrics.monthlyTrend.map((p) => Math.max(p.salesOrderValue, p.invoiceValue))
  );

  const handleCopyDigest = async () => {
    const now = new Date();
    const stamp = `${String(now.getDate()).padStart(2, '0')}-${String(now.getMonth() + 1).padStart(
      2,
      '0'
    )}-${now.getFullYear()} ${String(now.getHours()).padStart(2, '0')}:${String(
      now.getMinutes()
    ).padStart(2, '0')}`;
    const digest = [
      `*${companyInfo?.companyName || 'Ghanshyam Valves Private Limited'} — Daily Plant Digest*`,
      `Date: ${stamp} | FY ${financialYear}`,
      `Sync: ${cloudSync.label}`,
      '--------------------------------',
      `Open Sales Orders: ${metrics.openSalesOrderCount} (${formatInrCompact(metrics.openSalesOrderValue)} | ${formatQty(metrics.openDemandQty)} open qty)`,
      `Pending Quotations: ${metrics.pendingQuotationCount} | Open POs: ${metrics.openPoCount}`,
      `Active PRCs: ${metrics.activePrcs}/${metrics.totalPrcs} (${metrics.onHoldPrcs} on hold)`,
      `Inventory Value: ${formatInrCompact(metrics.inventoryValue)} (${metrics.mrpShortageCount} live MRP shortages)`,
      `QC Pass Rate: ${qcDisplayValue} (${metrics.qcPassedCount}/${metrics.qcDecidedCount} decided) | Defect: ${metrics.defectRatePct.toFixed(1)}%`,
      `Pending Dispatches: ${metrics.pendingChallanCount} open DCs | ${metrics.pendingPackingCount} packed | ${metrics.todayDispatchCount} today`,
      `Plant OEE: ${metrics.oeePct.toFixed(1)}% | Outsource Pending: ${formatQty(metrics.totalPendingOutsource)}`,
      `Today's Shift Present: ${metrics.todayShiftPresent} | Open Breakdowns: ${metrics.openBreakdowns} | Alerts: ${smartAlerts.length}`,
      `Generated via GVPL Nexus ERP v${APP_VERSION}`,
    ].join('\n');
    try {
      await navigator.clipboard.writeText(digest);
      notify('Daily Plant Digest copied to clipboard.', 'success');
    } catch {
      notify('Could not access clipboard. Please copy manually.', 'error');
    }
  };

  const syncBadgeClasses =
    cloudSync.level === 'LIVE'
      ? 'bg-emerald-500/20 text-emerald-100 border-emerald-300/40'
      : cloudSync.level === 'ERROR'
      ? 'bg-rose-500/30 text-rose-100 border-rose-300/50'
      : 'bg-amber-500/30 text-amber-100 border-amber-300/50';

  return (
    <div className="space-y-5">
      {/* Admin Pending Staff Approvals Banner */}
      {isAdmin && pendingApprovals.length > 0 && (
        <div className="rounded-lg border border-amber-400 bg-amber-50 dark:bg-amber-950/50 p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-0.5 min-w-0">
            <div className="text-sm font-bold text-amber-800 dark:text-amber-300 flex items-center gap-2">
              <Users className="w-4 h-4 shrink-0" />
              {pendingApprovals.length} Pending Staff Approval Request{pendingApprovals.length > 1 ? 's' : ''}
            </div>
            <div className="text-xs text-[var(--gvpl-text)] truncate">
              {pendingApprovals.map((m) => m.displayName || m.email).join(', ')}
            </div>
          </div>
          <button
            type="button"
            onClick={() => setDestination('USER_MASTER')}
            className="px-4 py-2 rounded-md bg-amber-600 hover:bg-amber-700 text-white text-xs font-bold shrink-0"
          >
            Review &amp; Approve
          </button>
        </div>
      )}

      {/* ERP Health & Auto-Fix Banner */}
      {diagnosticIssues.length > 0 && (
        <div className="rounded-lg border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-0.5 min-w-0">
            <div className="text-sm font-bold text-[var(--gvpl-accent)] flex items-center gap-2">
              <ShieldAlert className="w-4 h-4 shrink-0" />
              ERP Health Monitor: {diagnosticIssues.length} Issue{diagnosticIssues.length > 1 ? 's' : ''} Detected
            </div>
            <div className="text-xs text-[var(--gvpl-text)] truncate">
              {diagnosticIssues[0]?.title || 'Review and apply safe 1-click fixes.'}
            </div>
          </div>
          <button
            type="button"
            onClick={() => setAutoFixOpen(true)}
            className="px-4 py-2 rounded-md bg-[var(--gvpl-accent)] hover:opacity-95 text-white text-xs font-bold shrink-0"
          >
            Review &amp; Fix
          </button>
        </div>
      )}

      {/* Plant Banner with Truthful Sync Status & Quick Actions */}
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-gradient-to-r from-[#0052CC] to-[#003A94] text-white p-5 space-y-4 shadow-sm">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-[11px] font-semibold uppercase tracking-widest text-blue-200">
                FY {financialYear} • v{APP_VERSION}
              </span>
              <button
                type="button"
                onClick={() => void resyncAll()}
                title={cloudSync.detail}
                className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full border text-[10px] font-bold uppercase tracking-wide ${syncBadgeClasses}`}
              >
                {cloudSync.level === 'LIVE' ? (
                  <CheckCircle2 className="w-3 h-3" />
                ) : cloudSync.level === 'ERROR' ? (
                  <AlertTriangle className="w-3 h-3" />
                ) : (
                  <Clock className="w-3 h-3" />
                )}
                {cloudSync.label}
              </button>
            </div>
            <h2 className="text-xl font-bold tracking-tight">
              {companyInfo?.companyName || 'Ghanshyam Valves Private Limited'}
            </h2>
            <p className="text-xs text-blue-100">
              GSTIN: <span className="font-mono font-semibold">{companyInfo?.gstin || '24AAKCG2599R1ZP'}</span> •{' '}
              {companyInfo?.city || 'Padavala - Rajkot'}, {companyInfo?.state || 'Gujarat'} • {cloudSync.detail}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => void handleCopyDigest()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              <Copy className="w-3.5 h-3.5" />
              Copy Digest
            </button>
            <button
              type="button"
              onClick={() => setDestination('AI_ASSISTANT')}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              <Bot className="w-3.5 h-3.5" />
              AI Agent
            </button>
            <button
              type="button"
              onClick={() => setAutoFixOpen(true)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              <Wrench className="w-3.5 h-3.5" />
              Auto-Fix ({diagnosticIssues.length})
            </button>
            <button
              type="button"
              onClick={() => setDestination('SALES')}
              className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              Sales Suite
            </button>
            <button
              type="button"
              onClick={() => setDestination('MAINTENANCE')}
              className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              Maintenance
            </button>
            <button
              type="button"
              onClick={() => setDestination('REPORTS')}
              className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
            >
              Reports (26)
            </button>
            <button
              type="button"
              onClick={() => setDestination('PRODUCTION')}
              className="px-3.5 py-2 rounded-md bg-white text-[#0052CC] text-xs font-bold hover:bg-blue-50"
            >
              Production PRCs ({prcOrders.length})
            </button>
          </div>
        </div>

        {/* Today's Operational Strip (Shift, Breakdowns, Alerts, Online, Approvals) */}
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5 pt-2 border-t border-white/15">
          <button
            type="button"
            onClick={() => setDestination('ALERTS_CENTER')}
            className="text-left rounded-lg bg-white/10 hover:bg-white/20 px-3 py-2 border border-white/15"
          >
            <div className="text-[10px] uppercase tracking-wider text-blue-100">Smart Alerts</div>
            <div className="text-sm font-bold tabular-nums">{smartAlerts.length} Active</div>
          </button>
          <button
            type="button"
            onClick={() => setDestination('OPERATIONS_LOG')}
            className="text-left rounded-lg bg-white/10 hover:bg-white/20 px-3 py-2 border border-white/15"
          >
            <div className="text-[10px] uppercase tracking-wider text-blue-100">Today&apos;s Shift</div>
            <div className="text-sm font-bold tabular-nums">{metrics.todayShiftPresent} Present</div>
          </button>
          <button
            type="button"
            onClick={() => setDestination('MAINTENANCE')}
            className="text-left rounded-lg bg-white/10 hover:bg-white/20 px-3 py-2 border border-white/15"
          >
            <div className="text-[10px] uppercase tracking-wider text-blue-100">Open Breakdowns</div>
            <div className="text-sm font-bold tabular-nums">{metrics.openBreakdowns} Open</div>
          </button>
          <button
            type="button"
            onClick={() => setDestination('TEAM_CHAT')}
            className="text-left rounded-lg bg-white/10 hover:bg-white/20 px-3 py-2 border border-white/15"
          >
            <div className="text-[10px] uppercase tracking-wider text-blue-100">Online Team</div>
            <div className="text-sm font-bold tabular-nums">{onlineUsers.length} Online</div>
          </button>
          <button
            type="button"
            onClick={() => setDestination('USER_MASTER')}
            className="text-left rounded-lg bg-white/10 hover:bg-white/20 px-3 py-2 border border-white/15"
          >
            <div className="text-[10px] uppercase tracking-wider text-blue-100">Approvals</div>
            <div className="text-sm font-bold tabular-nums">{pendingApprovals.length} Pending</div>
          </button>
        </div>
      </div>

      {/* 10 Parity Executive Operational KPIs (All Clickable) */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3.5">
        <KpiCard
          title="Open Sales Orders"
          value={metrics.openSalesOrderCount}
          subtitle={`${formatInrCompact(metrics.openSalesOrderValue)} • ${formatQty(metrics.openDemandQty)} qty`}
          icon={<ClipboardCheck className="w-4 h-4" />}
          onClick={() => setDestination('SALES')}
        />
        <KpiCard
          title="Pending Quotations"
          value={metrics.pendingQuotationCount}
          subtitle={`${metrics.pendingEnquiryCount} pending enquiries`}
          icon={<FileText className="w-4 h-4" />}
          onClick={() => setDestination('SALES')}
        />
        <KpiCard
          title="Active Production PRCs"
          value={metrics.activePrcs}
          subtitle={`${metrics.totalPrcs} total • ${metrics.onHoldPrcs} on hold`}
          icon={<Factory className="w-4 h-4" />}
          onClick={() => setDestination('PRODUCTION')}
        />
        <KpiCard
          title="Open Purchase Orders"
          value={metrics.openPoCount}
          subtitle="Pending & approved POs only"
          icon={<ShoppingCart className="w-4 h-4" />}
          onClick={() => setDestination('PURCHASE')}
        />
        <KpiCard
          title="Inventory Value"
          value={formatInrCompact(metrics.inventoryValue)}
          subtitle={`${items.length} SKUs • ${metrics.lowStockCount} below min`}
          icon={<Boxes className="w-4 h-4" />}
          onClick={() => setDestination('STORE')}
        />
        <KpiCard
          title="FG Coverage & MRP"
          value={demandDisplayValue}
          subtitle={demandSubtitle}
          icon={<Boxes className="w-4 h-4" />}
          onClick={() => setDestination('ITEM_MASTER')}
        />
        <KpiCard
          title="QC Pass Rate"
          value={qcDisplayValue}
          subtitle={qcSubtitle}
          icon={<ShieldCheck className="w-4 h-4" />}
          onClick={() => setDestination('QUALITY_NDT')}
        />
        <KpiCard
          title="Pending Dispatches"
          value={metrics.pendingChallanCount}
          subtitle={dispatchSubtitle}
          icon={<Truck className="w-4 h-4" />}
          onClick={() => setDestination('PACKING_DISPATCH')}
        />
        <KpiCard
          title="Plant OEE"
          value={`${metrics.oeePct.toFixed(1)}%`}
          subtitle={`Outsource pending: ${formatQty(metrics.totalPendingOutsource)}`}
          icon={<Gauge className="w-4 h-4" />}
          onClick={() => setDestination('OUTSOURCE')}
        />
        <KpiCard
          title="PRC Avg. Value"
          value={formatInrCompact(metrics.orderAvgValue)}
          subtitle={`Conv. ${metrics.conversionRatePct.toFixed(1)}% • ${metrics.completedPrcs} done`}
          icon={<Activity className="w-4 h-4" />}
          onClick={() => setDestination('PRODUCTION')}
        />
      </div>

      {/* Enterprise Flow & Governance KPI Strip */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
        <KpiCard
          title="Top WIP Stage Bottleneck"
          value={topBottleneckStage ? topBottleneckStage.stageName : 'Clear'}
          subtitle={
            topBottleneckStage
              ? `${formatQty(topBottleneckStage.pendingQty)} pending • ${formatQty(topBottleneckStage.pendingQc)} pend QC`
              : 'Zero WIP or QC backlog across stages'
          }
          icon={<Factory className="w-4 h-4" />}
          onClick={() => setDestination('PRODUCTION')}
        />
        <KpiCard
          title="Avg Order-to-Dispatch Aging"
          value={orderAgingStats.avgDays !== null ? `${orderAgingStats.avgDays.toFixed(1)} Days` : '—'}
          subtitle={`${orderAgingStats.mode} (${orderAgingStats.count} order${orderAgingStats.count === 1 ? '' : 's'})`}
          icon={<Clock className="w-4 h-4" />}
          onClick={() => setDestination('PACKING_DISPATCH')}
        />
        <KpiCard
          title="Open Approval Queue"
          value={openApprovalQueue.length + pendingApprovals.length}
          subtitle={`${openApprovalQueue.length} maker-checker docs • ${pendingApprovals.length} staff requests`}
          icon={<ShieldAlert className="w-4 h-4" />}
          onClick={() => {
            if (onOpenApprovalsInbox) onOpenApprovalsInbox();
            else setDestination('SALES');
          }}
        />
      </div>

      {/* Executive MD Visual Analytics Charts */}
      <MdAnalyticsCharts />

      {/* Real 12-Month Apr–Mar Sales Orders & Invoices Chart (NO Fake Curve) */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              Sales Orders &amp; Invoices Trend (Apr - Mar)
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Actual dated Sales Orders and Tax/Export Invoices for FY {financialYear} (zero-value months shown as 0)
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-3 text-[11px] font-medium text-[var(--gvpl-text-sec)]">
            <span className="inline-flex items-center gap-1.5">
              <span className="w-2.5 h-2.5 rounded-full bg-[#0052CC]" />
              Sales Orders ({formatInrCompact(totalTrendSo)})
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="w-2.5 h-2.5 rounded-full bg-emerald-600" />
              Invoices ({formatInrCompact(totalTrendInv)})
            </span>
            <StatusBadge label={`FY ${financialYear}`} />
          </div>
        </div>

        {!hasAnyTrendData ? (
          <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] py-10 text-center text-xs text-[var(--gvpl-text-meta)]">
            No dated Sales Orders or Invoices recorded in FY {financialYear} yet.
          </div>
        ) : (
          <div className="w-full overflow-x-auto">
            <svg viewBox="0 0 720 190" className="w-full h-48 min-w-[520px]">
              {[0, 1, 2, 3].map((i) => {
                const y = 14 + i * 44;
                return (
                  <line
                    key={i}
                    x1="28"
                    x2="692"
                    y1={y}
                    y2={y}
                    stroke="currentColor"
                    strokeOpacity="0.12"
                    strokeWidth="1"
                  />
                );
              })}
              {(() => {
                const stepX = 664 / Math.max(1, metrics.monthlyTrend.length - 1);
                const toY = (val: number) => 146 - Math.min(1, Math.max(0, val / maxTrendVal)) * 132;
                const soPts = metrics.monthlyTrend.map((p, idx) => ({
                  x: 28 + idx * stepX,
                  y: toY(p.salesOrderValue),
                  val: p.salesOrderValue,
                  label: p.monthLabel,
                }));
                const invPts = metrics.monthlyTrend.map((p, idx) => ({
                  x: 28 + idx * stepX,
                  y: toY(p.invoiceValue),
                  val: p.invoiceValue,
                  label: p.monthLabel,
                }));
                const soLine = soPts.map((pt, i) => `${i === 0 ? 'M' : 'L'} ${pt.x} ${pt.y}`).join(' ');
                const invLine = invPts.map((pt, i) => `${i === 0 ? 'M' : 'L'} ${pt.x} ${pt.y}`).join(' ');
                const soArea = `${soLine} L ${soPts[soPts.length - 1].x} 146 L ${soPts[0].x} 146 Z`;
                return (
                  <>
                    <path d={soArea} fill="#0052CC" fillOpacity="0.10" />
                    <path d={soLine} fill="none" stroke="#0052CC" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
                    <path d={invLine} fill="none" stroke="#059669" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
                    {invPts.map((pt) =>
                      pt.val > 0 ? (
                        <circle key={`inv-${pt.label}`} cx={pt.x} cy={pt.y} r="3.5" fill="#059669" stroke="#ffffff" strokeWidth="1.5">
                          <title>{`${pt.label} Invoices: ${formatInrCompact(pt.val)}`}</title>
                        </circle>
                      ) : null
                    )}
                    {soPts.map((pt) => (
                      <g key={`so-${pt.label}`}>
                        {pt.val > 0 ? (
                          <circle cx={pt.x} cy={pt.y} r="3.5" fill="#0052CC" stroke="#ffffff" strokeWidth="1.5">
                            <title>{`${pt.label} Sales Orders: ${formatInrCompact(pt.val)}`}</title>
                          </circle>
                        ) : (
                          <circle cx={pt.x} cy={pt.y} r="2" fill="currentColor" fillOpacity="0.25">
                            <title>{`${pt.label}: INR 0`}</title>
                          </circle>
                        )}
                        <text
                          x={pt.x}
                          y="170"
                          textAnchor="middle"
                          fontSize="11"
                          fontWeight="600"
                          fill="currentColor"
                          opacity="0.7"
                        >
                          {pt.label}
                        </text>
                      </g>
                    ))}
                  </>
                );
              })()}
            </svg>
          </div>
        )}
      </div>

      {/* Process Analysis & Stage Workload Table (Active PRCs, packed/dispatched deducted) */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
        <div className="px-4 py-3 flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)]">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Process Analysis &amp; Stage Workload</h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Open active PRCs &amp; pending outsource across valve stages (packed/dispatched deducted)
            </p>
          </div>
          <button
            type="button"
            onClick={() => setStageFilter((prev) => (prev === 'ACTIVE' ? 'ALL' : 'ACTIVE'))}
            className="px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-xs font-semibold text-[var(--gvpl-text)]"
          >
            {stageFilter === 'ACTIVE' ? `Show All ${metrics.stageWorkloads.length}` : 'Active Only'}
          </button>
        </div>
        {visibleStages.length === 0 ? (
          <div className="p-6 text-center text-xs text-[var(--gvpl-text-meta)]">
            No active stage backlog right now. Click &quot;Show All {metrics.stageWorkloads.length}&quot; to inspect every stage.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text)] border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="text-left px-4 py-2 font-semibold">Process Stage</th>
                  <th className="text-right px-4 py-2 font-semibold">Active PRCs</th>
                  <th className="text-right px-4 py-2 font-semibold">Pending QC</th>
                  <th className="text-right px-4 py-2 font-semibold">Pending Qty</th>
                  <th className="text-right px-4 py-2 font-semibold">Stage Stock</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {visibleStages.map((row) => (
                  <tr
                    key={row.stageName}
                    onClick={() => setDestination('PRODUCTION')}
                    className="cursor-pointer hover:bg-[var(--gvpl-header)]/60"
                  >
                    <td className="px-4 py-2.5 font-medium text-[var(--gvpl-text)]">{row.stageName}</td>
                    <td className="px-4 py-2.5 text-right font-mono text-[var(--gvpl-text-sec)]">{row.prcCount}</td>
                    <td className={`px-4 py-2.5 text-right font-mono ${row.pendingQc > 0 ? 'text-amber-600 font-bold' : 'text-[var(--gvpl-text-sec)]'}`}>
                      {formatQty(row.pendingQc)}
                    </td>
                    <td className={`px-4 py-2.5 text-right font-mono ${row.pendingQty > 0 ? 'text-[var(--gvpl-accent)] font-bold' : 'text-[var(--gvpl-text-sec)]'}`}>
                      {formatQty(row.pendingQty)}
                    </td>
                    <td className={`px-4 py-2.5 text-right font-mono ${row.stockQty > 0 ? 'text-emerald-600 font-bold' : 'text-[var(--gvpl-text-sec)]'}`}>
                      {formatQty(row.stockQty)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Bottom Row: Smart Alerts, Online Team, Audit Trail */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        {/* Smart Alerts Preview */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Bell className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Smart Alerts ({smartAlerts.length})
            </h3>
            <button
              type="button"
              onClick={() => setDestination('ALERTS_CENTER')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              View All
            </button>
          </div>
          {smartAlerts.length === 0 ? (
            <div className="py-6 text-center text-xs text-[var(--gvpl-text-meta)] flex flex-col items-center gap-1.5">
              <CheckCircle2 className="w-5 h-5 text-emerald-500" />
              No active operational alerts.
            </div>
          ) : (
            <div className="space-y-2">
              {smartAlerts.slice(0, 4).map((a) => (
                <button
                  key={a.id}
                  type="button"
                  onClick={() => setDestination(a.targetDestination)}
                  className="w-full text-left p-2.5 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] flex items-start justify-between gap-2"
                >
                  <div className="min-w-0">
                    <div className="text-xs font-semibold text-[var(--gvpl-text)] truncate">{a.title}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">{a.message}</div>
                  </div>
                  <StatusBadge label={a.severity} />
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Online Staff & Summary */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Users className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Online Team ({onlineUsers.length})
            </h3>
            <button
              type="button"
              onClick={() => setDestination('TEAM_CHAT')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              Open Chat
            </button>
          </div>
          <div className="space-y-2">
            {members
              .filter((m) => m.active)
              .sort((a, b) => Number(onlineByUid.has(b.uid || b.id)) - Number(onlineByUid.has(a.uid || a.id)))
              .slice(0, 5)
              .map((m) => {
                const live = onlineByUid.get(m.uid || m.id);
                const isOnline = Boolean(live);
                return (
                <div
                  key={m.id}
                  className="flex items-center justify-between p-2 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-xs gap-2"
                >
                  <div className="flex items-center gap-2 min-w-0">
                    <span className={`w-2 h-2 rounded-full shrink-0 ${isOnline ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                    <div className="min-w-0">
                      <div className="font-semibold text-[var(--gvpl-text)] truncate">{m.displayName}</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)] truncate">{m.email}</div>
                    </div>
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    {live?.platforms.map((plat) => (
                      <span
                        key={plat}
                        title={`${formatPlatformBadgeLabel(plat)} Active`}
                        className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 text-[10px] font-semibold"
                      >
                        {plat === 'android' ? (
                          <Smartphone className="w-2.5 h-2.5" />
                        ) : plat === 'desktop' ? (
                          <Monitor className="w-2.5 h-2.5" />
                        ) : (
                          <Globe className="w-2.5 h-2.5" />
                        )}
                        {formatPlatformBadgeLabel(plat)}
                      </span>
                    ))}
                    <StatusBadge label={m.role} />
                  </div>
                </div>
                );
              })}
          </div>
          <div className="pt-2 border-t border-[var(--gvpl-border)] flex justify-between text-xs text-[var(--gvpl-text-sec)]">
            <span>Open Purchase Orders</span>
            <span className="font-bold font-mono text-[var(--gvpl-text)]">{metrics.openPoCount}</span>
          </div>
        </div>

        {/* Recent Cloud Activity */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <PackageCheck className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Live Audit Trail
            </h3>
            <button
              type="button"
              onClick={() => setDestination('OPERATIONS_LOG')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              Logs
            </button>
          </div>
          <div className="space-y-2">
            {auditLogs.slice(0, 5).map((log) => (
              <div key={log.id} className="p-2 rounded-md border border-[var(--gvpl-border)] text-xs space-y-0.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-[var(--gvpl-text)] truncate">{log.module} — {log.docRef}</span>
                  <StatusBadge label={log.action} />
                </div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">{log.summary}</div>
                <div className="text-[10px] text-[var(--gvpl-text-meta)] font-mono">
                  {log.actorName} • {log.logTime}
                </div>
              </div>
            ))}
            {auditLogs.length === 0 && (
              <div className="py-6 text-center text-xs text-[var(--gvpl-text-meta)]">
                Actions taken on Android or Desktop appear here live.
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export const TeamChatView: React.FC = () => {
  const {
    teamMessages,
    members,
    onlineUsers,
    user,
    isAdmin,
    sendTeamMessage,
    deleteTeamMessage,
    unreadByThread,
    markChatThreadRead,
    syncErrors,
    resyncAll,
    notify,
  } = useErp();
  const [channel, setChannel] = useState<TeamMessageRecord['channel']>('GENERAL');
  const [dmTarget, setDmTarget] = useState<{ uid: string; name: string } | null>(null);
  const [oversightPair, setOversightPair] = useState<AdminDmPairThread | null>(null);
  const [text, setText] = useState('');
  const [urgent, setUrgent] = useState(false);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [urgentOnly, setUrgentOnly] = useState(false);
  const [showTemplates, setShowTemplates] = useState(false);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  const myUid = user?.uid || '';
  const isOversightMode = Boolean(oversightPair && isAdmin);
  const activeThreadKey = isOversightMode && oversightPair ? oversightPair.pairKey : threadKeyFor(channel, dmTarget?.uid);
  const debouncedSearchQuery = useDebouncedValue(searchQuery, 280);

  const visibleMessages = useMemo(
    () =>
      filterTeamMessages({
        messages: teamMessages,
        channel,
        dmTargetUid: dmTarget?.uid,
        oversightPair,
        myUid,
        isAdmin,
        searchQuery: debouncedSearchQuery,
        urgentOnly,
      }),
    [teamMessages, channel, dmTarget, oversightPair, myUid, isAdmin, debouncedSearchQuery, urgentOnly]
  );

  const otherStaffDms = useMemo(
    () => listOtherStaffDmThreads(teamMessages, myUid, isAdmin),
    [teamMessages, myUid, isAdmin]
  );

  const hasActiveFilter = Boolean(debouncedSearchQuery.trim() || urgentOnly);

  // Mark active thread as read & auto-scroll to newest message
  useEffect(() => {
    if (!activeThreadKey.startsWith('DM_PAIR:')) {
      markChatThreadRead(activeThreadKey);
    }
  }, [activeThreadKey, visibleMessages.length]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [activeThreadKey, visibleMessages.length]);

  const onlineByUid = useMemo(() => {
    const map = new Map<string, (typeof onlineUsers)[number]>();
    onlineUsers.forEach((u) => map.set(u.uid, u));
    return map;
  }, [onlineUsers]);

  const activeMembers = useMemo(
    () =>
      members
        .filter((m) => m.active && m.uid !== myUid)
        .sort((a, b) => Number(onlineByUid.has(b.uid || b.id)) - Number(onlineByUid.has(a.uid || a.id))),
    [members, myUid, onlineByUid]
  );

  const onlineCount = onlineUsers.length;
  const activeChannelInfo = PLANT_CHANNELS.find((c) => c.id === channel);
  const chatSyncError = syncErrors.team_messages;

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!text.trim() || sending || isOversightMode) return;
    if (channel === 'DIRECT' && !dmTarget) {
      const msg = 'Select a staff member before sending a direct message.';
      setSendError(msg);
      notify(msg, 'error');
      return;
    }
    setSendError(null);
    setSending(true);
    try {
      const res = await sendTeamMessage(
        channel,
        text,
        channel === 'DIRECT' && dmTarget ? dmTarget.uid : 'ALL',
        channel === 'DIRECT' && dmTarget ? dmTarget.name : 'All Staff',
        urgent ? 'URGENT' : 'NORMAL'
      );
      if (res.ok) {
        setText('');
        setUrgent(false);
        markChatThreadRead(activeThreadKey);
      } else {
        setSendError(res.error || 'Could not send message. Please check your connection and try again.');
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-4 gap-4 h-[calc(100vh-140px)] min-h-[520px]">
      {/* Channels, DMs & Admin Oversight */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 flex flex-col gap-3 overflow-y-auto">
        <div>
          <div className="flex items-center justify-between px-2 mb-1.5">
            <span className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
              Plant Channels
            </span>
            <span className="px-1.5 py-0.5 text-[10px] font-bold rounded bg-emerald-500/15 text-emerald-600 dark:text-emerald-300">
              {onlineCount} ONLINE
            </span>
          </div>
          {PLANT_CHANNELS.map((ch) => {
            const unread = unreadByThread[ch.id] || 0;
            const isActive = channel === ch.id && !dmTarget && !oversightPair;
            return (
              <button
                key={ch.id}
                type="button"
                onClick={() => {
                  setChannel(ch.id);
                  setDmTarget(null);
                  setOversightPair(null);
                  setSendError(null);
                  markChatThreadRead(ch.id);
                }}
                className={`w-full text-left px-2.5 py-2 rounded-md text-xs font-semibold flex items-center justify-between gap-2 ${
                  isActive
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <MessageSquare className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">{ch.label}</span>
                </span>
                {unread > 0 && !isActive && (
                  <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-emerald-600 text-white shrink-0">
                    {unread > 99 ? '99+' : unread}
                  </span>
                )}
              </button>
            );
          })}
        </div>
        <div className="pt-2 border-t border-[var(--gvpl-border)]">
          <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)] px-2 mb-1.5">
            Direct Messages ({activeMembers.length} Staff)
          </div>
          {activeMembers.map((m) => {
            const dmKey = `DM:${m.uid}`;
            const unread = unreadByThread[dmKey] || 0;
            const isActive = channel === 'DIRECT' && dmTarget?.uid === m.uid && !oversightPair;
            const live = onlineByUid.get(m.uid || m.id);
            const isOnline = Boolean(live);
            return (
              <button
                key={m.id}
                type="button"
                onClick={() => {
                  setChannel('DIRECT');
                  setDmTarget({ uid: m.uid, name: m.displayName });
                  setOversightPair(null);
                  setSendError(null);
                  markChatThreadRead(dmKey);
                }}
                className={`w-full text-left px-2.5 py-2 rounded-md text-xs flex items-center justify-between gap-2 ${
                  isActive
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <span className={`w-2 h-2 rounded-full shrink-0 ${isOnline ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                  <span className="truncate font-medium">{m.displayName}</span>
                </span>
                <span className="flex items-center gap-1.5 shrink-0">
                  {live?.platforms.map((plat) => (
                    <span
                      key={plat}
                      title={`${formatPlatformBadgeLabel(plat)} Active`}
                      className={`inline-flex items-center gap-0.5 px-1 py-0.5 rounded text-[9px] font-bold ${
                        isActive
                          ? 'bg-white/20 text-white'
                          : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                      }`}
                    >
                      {plat === 'android' ? (
                        <Smartphone className="w-2.5 h-2.5" />
                      ) : plat === 'desktop' ? (
                        <Monitor className="w-2.5 h-2.5" />
                      ) : (
                        <Globe className="w-2.5 h-2.5" />
                      )}
                      {formatPlatformBadgeLabel(plat)}
                    </span>
                  ))}
                  {unread > 0 && !isActive && (
                    <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-emerald-600 text-white">
                      {unread > 99 ? '99+' : unread}
                    </span>
                  )}
                  <span className="text-[10px] opacity-75 uppercase">{m.role}</span>
                </span>
              </button>
            );
          })}
        </div>
        {isAdmin && otherStaffDms.length > 0 && (
          <div className="pt-2 border-t border-[var(--gvpl-border)]">
            <div className="text-[11px] font-bold uppercase tracking-wider text-amber-600 dark:text-amber-400 px-2 mb-1.5 flex items-center gap-1.5">
              <ShieldCheck className="w-3.5 h-3.5 shrink-0" />
              Other Staff DMs (Admin)
            </div>
            {otherStaffDms.map((pair) => {
              const isActive = oversightPair?.pairKey === pair.pairKey;
              return (
                <button
                  key={pair.pairKey}
                  type="button"
                  onClick={() => {
                    setDmTarget(null);
                    setOversightPair(isActive ? null : pair);
                    setSendError(null);
                  }}
                  className={`w-full text-left px-2.5 py-2 rounded-md text-xs flex items-center justify-between gap-2 ${
                    isActive
                      ? 'bg-amber-600 text-white'
                      : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]'
                  }`}
                >
                  <span className="truncate font-medium">
                    {pair.nameA} ↔ {pair.nameB}
                  </span>
                  <span className="text-[10px] font-mono opacity-80 shrink-0">
                    {pair.messageCount}
                    {pair.urgentCount > 0 ? ` • ${pair.urgentCount}!` : ''}
                  </span>
                </button>
              );
            })}
          </div>
        )}
      </div>

      {/* Chat Pane */}
      <div className="lg:col-span-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col overflow-hidden">
        <div
          className={`px-4 py-3 border-b border-[var(--gvpl-border)] flex items-center justify-between gap-2 ${
            isOversightMode ? 'bg-amber-500/10' : 'bg-[var(--gvpl-header)]'
          }`}
        >
          <div className="min-w-0">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] truncate">
              {isOversightMode && oversightPair
                ? `Admin Oversight — ${oversightPair.nameA} & ${oversightPair.nameB}`
                : channel === 'DIRECT' && dmTarget
                ? `Direct Chat — ${dmTarget.name}`
                : activeChannelInfo?.label || `# ${channel}`}
            </h3>
            <p className="text-[11px] text-[var(--gvpl-text-sec)] truncate">
              {isOversightMode
                ? 'Read-only private staff DM oversight (visible only to participants and Admin)'
                : channel === 'DIRECT' && dmTarget
                ? `Private 1-to-1 sync • only you, ${dmTarget.name}, and Admin can view`
                : activeChannelInfo?.desc || 'Real-time sync with GVPL Nexus ERP Android chat'}
            </p>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            <span className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
              {visibleMessages.length} msg{visibleMessages.length === 1 ? '' : 's'}
            </span>
            {isOversightMode && (
              <button
                type="button"
                onClick={() => setOversightPair(null)}
                className="px-2.5 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[11px] font-semibold text-[var(--gvpl-accent)]"
              >
                Back
              </button>
            )}
          </div>
        </div>

        {/* Message Search & Urgent-Only Toolbar */}
        <div className="px-3 py-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-[180px]">
            <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search messages or sender..."
              className="w-full pl-8 pr-7 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
            />
            {searchQuery && (
              <button
                type="button"
                title="Clear search"
                onClick={() => setSearchQuery('')}
                className="absolute right-2 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
          <button
            type="button"
            onClick={() => setUrgentOnly((v) => !v)}
            className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-semibold ${
              urgentOnly
                ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/50'
                : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            <AlertTriangle className="w-3.5 h-3.5" />
            Urgent Only
          </button>
          {hasActiveFilter && (
            <button
              type="button"
              onClick={() => {
                setSearchQuery('');
                setUrgentOnly(false);
              }}
              className="px-2.5 py-1.5 rounded-md text-xs font-semibold text-[var(--gvpl-accent)] hover:underline"
            >
              Reset
            </button>
          )}
        </div>

        {chatSyncError && (
          <div className="px-4 py-2 bg-rose-50 dark:bg-rose-950/60 border-b border-rose-300 dark:border-rose-800 flex items-center justify-between gap-2 text-xs text-rose-700 dark:text-rose-300">
            <span className="truncate">Chat sync error: {chatSyncError}</span>
            <button
              type="button"
              onClick={() => void resyncAll()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-rose-600 text-white text-[11px] font-semibold shrink-0"
            >
              <RefreshCw className="w-3 h-3" /> Re-Sync
            </button>
          </div>
        )}

        <div className="flex-1 overflow-y-auto p-4 space-y-2.5">
          {visibleMessages.length === 0 ? (
            <div className="py-10 text-center space-y-3">
              <div className="text-xs text-[var(--gvpl-text-meta)]">
                {hasActiveFilter
                  ? 'No messages match your search or Urgent filter.'
                  : 'No messages in this thread yet. Start a conversation or pick a quick template below.'}
              </div>
              {hasActiveFilter ? (
                <button
                  type="button"
                  onClick={() => {
                    setSearchQuery('');
                    setUrgentOnly(false);
                  }}
                  className="px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
                >
                  Reset Filters
                </button>
              ) : (
                !isOversightMode && (
                  <div className="flex flex-wrap justify-center gap-2">
                    {QUICK_PLANT_TEMPLATES.map((tpl) => (
                      <button
                        key={tpl}
                        type="button"
                        disabled={sending}
                        onClick={() => setText(tpl)}
                        className="px-3 py-1.5 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[11px] font-medium text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                      >
                        {tpl}
                      </button>
                    ))}
                  </div>
                )
              )}
            </div>
          ) : (
            visibleMessages.map((msg) => {
              const mine = msg.senderUid === myUid;
              const canDelete = mine || isAdmin;
              const senderLabel = mine ? 'You' : msg.senderName;
              return (
                <div key={msg.id} className={`flex ${mine ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[78%] rounded-lg px-3.5 py-2.5 border text-xs space-y-1 ${
                      mine
                        ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                        : msg.priority === 'URGENT'
                        ? 'bg-rose-500/10 text-[var(--gvpl-text)] border-rose-500/50'
                        : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-3 text-[10px] opacity-85">
                      <span className="font-bold">
                        {isOversightMode && msg.recipientName ? `${senderLabel} → ${msg.recipientName}` : senderLabel}
                        {msg.senderRole ? ` • ${msg.senderRole.toUpperCase()}` : ''}
                      </span>
                      <div className="flex items-center gap-2">
                        <span className="font-mono">{msg.sentTimeText}</span>
                        {canDelete && (
                          <button
                            type="button"
                            title="Delete message"
                            onClick={() => void deleteTeamMessage(msg.id)}
                            className="opacity-75 hover:opacity-100"
                          >
                            <Trash2 className="w-3 h-3" />
                          </button>
                        )}
                      </div>
                    </div>
                    {msg.priority === 'URGENT' && (
                      <span className="inline-block px-1.5 py-0.5 text-[10px] font-bold rounded bg-rose-600 text-white">
                        URGENT
                      </span>
                    )}
                    <p className="whitespace-pre-wrap leading-relaxed">{msg.messageText}</p>
                  </div>
                </div>
              );
            })
          )}
          <div ref={messagesEndRef} />
        </div>

        {!isOversightMode && (
          <>
            {sendError && (
              <div
                role="alert"
                className="px-4 py-2 bg-rose-50 dark:bg-rose-950/60 border-t border-rose-300 dark:border-rose-800 flex items-center justify-between gap-2 text-xs text-rose-700 dark:text-rose-200"
              >
                <span className="break-words">{sendError}</span>
                <button
                  type="button"
                  onClick={() => {
                    setSendError(null);
                    void resyncAll();
                  }}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-rose-600 text-white text-[11px] font-semibold shrink-0"
                >
                  <RefreshCw className="w-3 h-3" /> Re-Sync
                </button>
              </div>
            )}
            {showTemplates && (
              <div className="px-3 py-2 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex flex-wrap gap-1.5">
                {QUICK_PLANT_TEMPLATES.map((tpl) => (
                  <button
                    key={tpl}
                    type="button"
                    onClick={() => {
                      setText(tpl);
                      setShowTemplates(false);
                      setSendError(null);
                    }}
                    className="px-2.5 py-1 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[11px] font-medium text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                  >
                    {tpl}
                  </button>
                ))}
              </div>
            )}
            <form onSubmit={handleSend} className="p-3 border-t border-[var(--gvpl-border)] flex items-center gap-2">
              <label className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--gvpl-text-sec)] cursor-pointer select-none px-1.5 shrink-0">
                <input type="checkbox" checked={urgent} onChange={(e) => setUrgent(e.target.checked)} />
                Urgent
              </label>
              <button
                type="button"
                onClick={() => setShowTemplates((v) => !v)}
                className={`px-2.5 py-2 rounded-md border text-xs font-semibold shrink-0 ${
                  showTemplates
                    ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                }`}
              >
                Templates
              </button>
              <input
                value={text}
                onChange={(e) => {
                  setText(e.target.value);
                  if (sendError) setSendError(null);
                }}
                disabled={sending}
                placeholder={
                  channel === 'DIRECT' && dmTarget
                    ? `Message ${dmTarget.name}...`
                    : `Message ${activeChannelInfo?.label || 'GVPL team'}...`
                }
                className="flex-1 px-3 py-2 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)] disabled:opacity-60"
              />
              <button
                type="submit"
                disabled={sending || !text.trim()}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50 shrink-0"
              >
                <Send className="w-3.5 h-3.5" />
                {sending ? 'Sending...' : 'Send'}
              </button>
            </form>
          </>
        )}
      </div>
    </div>
  );
};

export const SmartAlertsView: React.FC = () => {
  const {
    allSmartAlerts,
    alertTriageMap,
    acknowledgeAlert,
    snoozeAlert,
    restoreAlert,
    restoreAllTriagedAlerts,
    items,
    purchaseDocs,
    isAdmin,
    canWriteModule,
    setDestination,
    requestPurchaseIndentForItem,
    approvePurchaseOrder,
  } = useErp();

  const [showTriaged, setShowTriaged] = useState(false);
  const [categoryFilter, setCategoryFilter] = useState('ALL');
  const [severityFilter, setSeverityFilter] = useState('ALL');
  const [searchQuery, setSearchQuery] = useState('');
  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  const activeAlerts = useMemo(
    () => allSmartAlerts.filter((a) => !isAlertTriaged(alertTriageMap[a.id], nowMs)),
    [allSmartAlerts, alertTriageMap, nowMs]
  );
  const triagedAlerts = useMemo(
    () => allSmartAlerts.filter((a) => isAlertTriaged(alertTriageMap[a.id], nowMs)),
    [allSmartAlerts, alertTriageMap, nowMs]
  );

  const filtered = useMemo(
    () =>
      filterSmartAlerts({
        alerts: allSmartAlerts,
        triageMap: alertTriageMap,
        showTriaged,
        categoryFilter,
        severityFilter,
        searchQuery,
        nowMs,
      }),
    [allSmartAlerts, alertTriageMap, showTriaged, categoryFilter, severityFilter, searchQuery, nowMs]
  );

  const criticalCount = activeAlerts.filter((a) => a.severity === 'CRITICAL').length;
  const warningCount = activeAlerts.filter((a) => a.severity === 'WARNING').length;
  const hasActiveFilter = categoryFilter !== 'ALL' || severityFilter !== 'ALL' || Boolean(searchQuery.trim());

  const availableCategories = useMemo(
    () =>
      ALERT_CATEGORIES.filter(
        (cat) =>
          (cat !== 'Approvals' || isAdmin) &&
          (allSmartAlerts.some((a) => a.category === cat) || categoryFilter === cat)
      ),
    [isAdmin, allSmartAlerts, categoryFilter]
  );

  return (
    <div className="space-y-3">
      {/* Header & KPI Summary */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-500" />
            GVPL Smart Operational Alerts
          </h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Live plant exceptions across inventory, production, quality/NABL, sales, dispatch, maintenance, outsource, tooling, banking &amp; approvals.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setShowTriaged(false)}
            className={`px-3 py-1.5 rounded-full text-xs font-semibold border ${
              !showTriaged
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
            }`}
          >
            Active ({activeAlerts.length})
          </button>
          <button
            type="button"
            onClick={() => setShowTriaged(true)}
            className={`px-3 py-1.5 rounded-full text-xs font-semibold border ${
              showTriaged
                ? 'bg-amber-600 text-white border-amber-600'
                : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
            }`}
          >
            Snoozed / Ack ({triagedAlerts.length})
          </button>
          {showTriaged && triagedAlerts.length > 0 && (
            <button
              type="button"
              onClick={restoreAllTriagedAlerts}
              className="px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]"
            >
              Restore All
            </button>
          )}
        </div>
      </div>

      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        <KpiCard
          title="Critical Active"
          value={String(criticalCount)}
          subtitle="Immediate plant action"
          icon={<ShieldAlert className="w-4 h-4 text-rose-500" />}
        />
        <KpiCard
          title="Warnings Active"
          value={String(warningCount)}
          subtitle="Review & schedule"
          icon={<AlertTriangle className="w-4 h-4 text-amber-500" />}
        />
        <KpiCard
          title="Active Total"
          value={String(activeAlerts.length)}
          subtitle={`${filtered.length} shown`}
          icon={<Bell className="w-4 h-4 text-[var(--gvpl-accent)]" />}
        />
        <KpiCard
          title="Snoozed / Ack"
          value={String(triagedAlerts.length)}
          subtitle="Per-user queue"
          icon={<Clock className="w-4 h-4 text-[var(--gvpl-text-meta)]" />}
        />
      </div>

      {/* Search, Severity & Category Toolbar */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 space-y-2.5">
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-[200px]">
            <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search alerts, item code, PRC, customer..."
              className="w-full pl-8 pr-7 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
            />
            {searchQuery && (
              <button
                type="button"
                title="Clear search"
                onClick={() => setSearchQuery('')}
                className="absolute right-2 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
          {(['ALL', 'CRITICAL', 'WARNING'] as const).map((sev) => (
            <button
              key={sev}
              type="button"
              onClick={() => setSeverityFilter(sev)}
              className={`px-2.5 py-1.5 rounded-full text-xs font-semibold border ${
                severityFilter === sev
                  ? sev === 'CRITICAL'
                    ? 'bg-rose-600 text-white border-rose-600'
                    : sev === 'WARNING'
                    ? 'bg-amber-600 text-white border-amber-600'
                    : 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {sev === 'ALL' ? 'All Severity' : sev}
            </button>
          ))}
          {hasActiveFilter && (
            <button
              type="button"
              onClick={() => {
                setCategoryFilter('ALL');
                setSeverityFilter('ALL');
                setSearchQuery('');
              }}
              className="px-2.5 py-1.5 text-xs font-semibold text-[var(--gvpl-accent)] hover:underline"
            >
              Reset
            </button>
          )}
        </div>

        <div className="flex flex-wrap gap-1.5">
          <button
            type="button"
            onClick={() => setCategoryFilter('ALL')}
            className={`px-2.5 py-1 rounded-full text-[11px] font-semibold border ${
              categoryFilter === 'ALL'
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            All Categories
          </button>
          {availableCategories.map((cat) => (
            <button
              key={cat}
              type="button"
              onClick={() => setCategoryFilter(cat)}
              className={`px-2.5 py-1 rounded-full text-[11px] font-semibold border ${
                categoryFilter === cat
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {cat}
            </button>
          ))}
        </div>
      </div>

      {filtered.length === 0 ? (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-10 text-center space-y-2">
          <CheckCircle2 className="w-8 h-8 text-emerald-500 mx-auto" />
          <div className="text-sm font-bold text-[var(--gvpl-text)]">
            {hasActiveFilter
              ? 'No Matching Alerts'
              : showTriaged
              ? 'No Snoozed or Acknowledged Alerts'
              : 'All Systems Nominal'}
          </div>
          <div className="text-xs text-[var(--gvpl-text-meta)]">
            {hasActiveFilter
              ? 'No alerts match your current search, severity, or category filter.'
              : showTriaged
              ? 'Alerts you acknowledge or snooze appear here until restored or expired.'
              : 'Zero active critical or warning alerts across inventory, production, quality, and maintenance.'}
          </div>
          {hasActiveFilter && (
            <button
              type="button"
              onClick={() => {
                setCategoryFilter('ALL');
                setSeverityFilter('ALL');
                setSearchQuery('');
              }}
              className="mt-2 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
            >
              Reset Filters
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {filtered.map((a) => {
            const triage = alertTriageMap[a.id];
            const matchedLowStock = a.targetItemId
              ? items.find((it) => it.id === a.targetItemId) || null
              : a.category === 'Inventory' && a.badgeCode
              ? items.find((it) => it.itemCode.toLowerCase() === a.badgeCode.toLowerCase()) || null
              : null;
            const matchedPo = a.targetPoId
              ? purchaseDocs.find((p) => p.id === a.targetPoId) || null
              : a.id.startsWith('po_approval_')
              ? purchaseDocs.find((p) => p.id === a.id.replace('po_approval_', '')) || null
              : null;
            return (
              <div
                key={a.id}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-col justify-between gap-3"
              >
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <StatusBadge label={a.severity} />
                      <StatusBadge label={a.category} />
                      {showTriaged && triage && (
                        <span className="px-1.5 py-0.5 text-[10px] font-bold rounded bg-sky-500/15 text-sky-700 dark:text-sky-300">
                          {triage.mode === 'ACK' ? 'ACK' : `SNOOZED ${formatSnoozeRemaining(triage.untilMillis, nowMs)}`}
                        </span>
                      )}
                    </div>
                    <span className="font-mono text-[11px] text-[var(--gvpl-text-meta)]">{a.badgeCode}</span>
                  </div>
                  <div className="text-sm font-bold text-[var(--gvpl-text)]">{a.title}</div>
                  <div className="text-xs text-[var(--gvpl-text-sec)]">{a.message}</div>
                </div>
                <div className="flex flex-wrap items-center gap-1.5 pt-2 border-t border-[var(--gvpl-border)]">
                  <button
                    type="button"
                    onClick={() => setDestination(a.targetDestination)}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] text-xs font-semibold"
                  >
                    Open <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                  {matchedLowStock && canWriteModule('Purchase') && (
                    <button
                      type="button"
                      onClick={() => requestPurchaseIndentForItem(matchedLowStock, undefined, 'Low Stock Alert')}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 text-xs font-semibold"
                    >
                      Raise Indent <ArrowRight className="w-3.5 h-3.5" />
                    </button>
                  )}
                  {isAdmin && matchedPo && (
                    <button
                      type="button"
                      onClick={() => void approvePurchaseOrder(matchedPo)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-emerald-600 text-white text-xs font-bold"
                    >
                      MD Approve PO
                    </button>
                  )}
                  <div className="ml-auto flex flex-wrap items-center gap-1.5">
                    {showTriaged ? (
                      <button
                        type="button"
                        onClick={() => restoreAlert(a.id)}
                        className="px-2.5 py-1.5 rounded-md border border-emerald-500/40 text-emerald-700 dark:text-emerald-300 text-xs font-semibold"
                      >
                        Restore
                      </button>
                    ) : (
                      <>
                        <button
                          type="button"
                          onClick={() => acknowledgeAlert(a.id)}
                          className="px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] text-xs font-semibold"
                        >
                          Ack
                        </button>
                        <button
                          type="button"
                          onClick={() => snoozeAlert(a.id, SNOOZE_4H_MS, '4h')}
                          className="px-2 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] text-xs font-medium"
                        >
                          4h
                        </button>
                        <button
                          type="button"
                          onClick={() => snoozeAlert(a.id, SNOOZE_24H_MS, '24h')}
                          className="px-2 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] text-xs font-medium"
                        >
                          24h
                        </button>
                      </>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
