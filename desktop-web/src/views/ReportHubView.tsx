import React, { useEffect, useMemo, useState } from 'react';
import {
  BarChart3,
  Calendar,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  ClipboardList,
  Compass,
  Factory,
  Landmark,
  Package,
  Printer,
  RotateCcw,
  Search,
  ShoppingCart,
  TrendingUp,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { useDebouncedValue } from '../lib/useDebouncedValue';
import { REPORT_PERMISSION_MODULES } from '../data/userMasterCatalog';
import { GVPL_DEFAULT_PROCESSES, GVPL_DEFAULT_REASONS } from '../data/productionCatalog';
import { DEFAULT_IDLE_REASONS } from '../lib/maintenanceHelpers';
import { getFyDateBounds } from '../lib/financialYear';
import {
  buildPrcJobCostingReportResult,
  DEFAULT_REPORT_FILTERS,
  generateReport,
  reportUsesFilters,
  type ReportFilterState,
  type ReportTableRow,
} from '../lib/reportEngine';
import { generateReportInWorker } from '../lib/erpWorkerClient';
import { sharedWebObservability } from '../lib/observability';
import { sharedJobQueue } from '../lib/priorityJobQueue';
import { openOfficialReportPrint } from '../lib/reportPrintTemplates';
import { exportToCsv } from '../lib/csv';
import { computePrcJobCosting, type PrcJobCostRow } from '../lib/enterpriseEngines';
import {
  build360TraceabilityDossier,
  completedStagesFromSfCode,
} from '../lib/serialSf7AndTraceEngine';
import {
  inferSf7FromSerial,
  parseCmmCheckMeta,
  parseProcessLogMeta,
} from '../lib/enterpriseUpgradeEngine';
import { parseBomLines } from '../lib/phase3Engines';
import { print360TraceabilityDossier } from '../lib/enterprisePrintDossiers';
import { DataGrid, KpiCard, Modal, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';

const MODULE_ICONS: Record<string, React.ReactNode> = {
  purchase: <ShoppingCart className="w-4 h-4" />,
  store: <Package className="w-4 h-4" />,
  production: <Factory className="w-4 h-4" />,
  quality: <CheckCircle2 className="w-4 h-4" />,
  maintenance: <Wrench className="w-4 h-4" />,
  sales: <TrendingUp className="w-4 h-4" />,
  accounts: <Landmark className="w-4 h-4" />,
  npd: <Compass className="w-4 h-4" />,
};

type DatePresetKey = 'THIS_FY' | 'THIS_MONTH' | 'LAST_MONTH' | 'LAST_30D' | 'CLEAR';

function isoFromDate(d: Date): string {
  const yyyy = d.getFullYear();
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}`;
}

function resolveDatePreset(key: DatePresetKey, fy: string): { from: string; to: string } {
  const now = new Date();
  if (key === 'CLEAR') return { from: '', to: '' };
  if (key === 'THIS_FY') {
    const b = getFyDateBounds(fy);
    return { from: b.startIso, to: b.endIso };
  }
  if (key === 'THIS_MONTH') {
    const start = new Date(now.getFullYear(), now.getMonth(), 1);
    const end = new Date(now.getFullYear(), now.getMonth() + 1, 0);
    return { from: isoFromDate(start), to: isoFromDate(end) };
  }
  if (key === 'LAST_MONTH') {
    const start = new Date(now.getFullYear(), now.getMonth() - 1, 1);
    const end = new Date(now.getFullYear(), now.getMonth(), 0);
    return { from: isoFromDate(start), to: isoFromDate(end) };
  }
  const start = new Date(now);
  start.setDate(start.getDate() - 29);
  return { from: isoFromDate(start), to: isoFromDate(now) };
}

function statusOptionsForReport(reportKey: string): string[] {
  switch (reportKey) {
    case 'rpt:purchase:enquiry_register':
      return ['PENDING', 'QUOTED', 'APPROVED', 'CLOSED'];
    case 'rpt:purchase:purchase_order_monitoring':
      return ['OPEN', 'PARTIAL_GRN', 'COMPLETED', 'CLOSED'];
    case 'rpt:production:prc_register':
      return ['IN_PROGRESS', 'COMPLETED', 'HOLD', 'CLOSED'];
    case 'rpt:production:outsource_register':
      return ['OPEN', 'PARTIAL', 'COMPLETED'];
    case 'rpt:maintenance:maintenance_log_book':
      return ['SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'OVERDUE'];
    case 'rpt:maintenance:breakdown_maintenance_register':
      return ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'];
    case 'rpt:sales:order_monitoring':
      return ['OPEN', 'PARTIAL', 'DISPATCHED', 'COMPLETED'];
    case 'rpt:sales:quotation_pipeline':
      return ['PENDING', 'SUBMITTED', 'WON', 'LOST', 'CLOSED'];
    case 'rpt:sales:dispatch_pod_register':
      return ['PENDING', 'IN_TRANSIT', 'DELIVERED', 'POD_VERIFIED', 'DISPUTED'];
    case 'rpt:accounts:gst_aging_register':
      return ['UNPAID', 'PARTIAL', 'PAID', 'OVERDUE'];
    case 'rpt:npd:feasibility_pipeline':
      return ['PENDING', 'ACCEPTED', 'REJECTED', 'FEASIBLE', 'NOT_FEASIBLE'];
    default:
      return [];
  }
}

interface RowDetailState {
  title: string;
  subtitle: string;
  fields: Array<{ label: string; value: string; isBadge?: boolean }>;
}

export const ReportHubView: React.FC = () => {
  const {
    isAdmin,
    canAccess,
    companyInfo,
    financialYear,
    items,
    bomDefinitions,
    parties,
    allPurchaseDocs,
    allStoreTxns,
    allPrcOrders,
    allProcessLogs,
    allOutsourceChallans,
    allQcRecords,
    allDispatchRecords,
    allSalesDocs,
    allMachineDowntime,
    allFinanceVouchers,
    allValveSerials,
    qaComplianceRecords,
    ibrMtcs,
    ibrLogs,
    configMasters,
    permissionTargetKey,
    setPermissionTargetKey,
    setDestination,
    notify,
  } = useErp();

  const accessibleModules = useMemo(() => {
    return REPORT_PERMISSION_MODULES.map((m) => ({
      ...m,
      reports: m.reports.filter((r) => isAdmin || canAccess(r.key, 'R')),
    })).filter((m) => m.reports.length > 0);
  }, [isAdmin, canAccess]);

  const allAccessibleReports = useMemo(
    () => accessibleModules.flatMap((m) => m.reports.map((r) => ({ ...r, moduleId: m.id, moduleLabel: m.label }))),
    [accessibleModules]
  );

  const [hubMode, setHubMode] = useState<'REGISTERS' | 'COSTING' | 'TRACE360'>('REGISTERS');
  const [traceQuery, setTraceQuery] = useState('');
  const [traceUnitFilter, setTraceUnitFilter] = useState('ALL');
  const [traceItemFilter, setTraceItemFilter] = useState('');
  const [traceSerialFilter, setTraceSerialFilter] = useState('');
  const traceDossier = useMemo(
    () =>
      build360TraceabilityDossier({
        rawQuery: traceQuery,
        salesDocs: allSalesDocs,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcOrders: allPrcOrders,
        processLogs: allProcessLogs,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        qaComplianceRecords,
        valveSerials: allValveSerials,
        dispatchRecords: allDispatchRecords,
        financeVouchers: allFinanceVouchers,
        ibrMtcs,
        ibrLogs,
      }),
    [
      traceQuery,
      allSalesDocs,
      allPurchaseDocs,
      allStoreTxns,
      allPrcOrders,
      allProcessLogs,
      allOutsourceChallans,
      allQcRecords,
      qaComplianceRecords,
      allValveSerials,
      allDispatchRecords,
      allFinanceVouchers,
      ibrMtcs,
      ibrLogs,
    ]
  );
  const [selectedReportKey, setSelectedReportKey] = useState<string>(
    allAccessibleReports[0]?.key || 'rpt:purchase:enquiry_register'
  );
  const [expandedModules, setExpandedModules] = useState<Record<string, boolean>>({
    purchase: true,
    store: true,
    production: false,
    quality: false,
    maintenance: false,
    sales: true,
    accounts: true,
    npd: true,
  });
  const [hubSearch, setHubSearch] = useState('');
  const [filters, setFilters] = useState<ReportFilterState>(DEFAULT_REPORT_FILTERS);

  // PRC Job Costing filters
  const [costingDateFrom, setCostingDateFrom] = useState('');
  const [costingDateTo, setCostingDateTo] = useState('');
  const [costingStatus, setCostingStatus] = useState('');
  const [costingScopeByFy, setCostingScopeByFy] = useState(true);

  const [detailRow, setDetailRow] = useState<RowDetailState | null>(null);
  const debouncedHubSearch = useDebouncedValue(hubSearch, 300);

  const prcCostRows = useMemo(
    () =>
      computePrcJobCosting(allPrcOrders, items, allStoreTxns, allOutsourceChallans, allProcessLogs, allSalesDocs, {
        configMasters,
        purchaseDocs: allPurchaseDocs,
        dateFrom: costingDateFrom,
        dateTo: costingDateTo,
        statusFilter: costingStatus,
        selectedFy: financialYear,
        scopeByFy: costingScopeByFy,
      }).filter((r) => {
        const q = debouncedHubSearch.trim().toLowerCase();
        return !q || `${r.prcNo} ${r.productName} ${r.customerName} ${r.costBasis}`.toLowerCase().includes(q);
      }),
    [
      allPrcOrders,
      items,
      allStoreTxns,
      allOutsourceChallans,
      allProcessLogs,
      allSalesDocs,
      configMasters,
      allPurchaseDocs,
      costingDateFrom,
      costingDateTo,
      costingStatus,
      financialYear,
      costingScopeByFy,
      debouncedHubSearch,
    ]
  );

  useEffect(() => {
    if (permissionTargetKey && permissionTargetKey.startsWith('rpt:')) {
      const targetMod = accessibleModules.find((m) => m.reports.some((r) => r.key === permissionTargetKey));
      if (targetMod) {
        setSelectedReportKey(permissionTargetKey);
        setExpandedModules((prev) => ({ ...prev, [targetMod.id]: true }));
      }
      setPermissionTargetKey('');
    }
  }, [permissionTargetKey, accessibleModules, setPermissionTargetKey]);

  useEffect(() => {
    if (allAccessibleReports.length > 0 && !allAccessibleReports.some((r) => r.key === selectedReportKey)) {
      setSelectedReportKey(allAccessibleReports[0].key);
    }
  }, [allAccessibleReports, selectedReportKey]);

  const activeFlags = useMemo(() => reportUsesFilters(selectedReportKey), [selectedReportKey]);

  // Auto-reset incompatible filters when switching reports while preserving search, FY scope, and valid date range
  useEffect(() => {
    const flags = reportUsesFilters(selectedReportKey);
    setFilters((prev) => ({
      ...DEFAULT_REPORT_FILTERS,
      search: prev.search,
      scopeByFy: prev.scopeByFy,
      dateFrom: flags.dateRange ? prev.dateFrom : '',
      dateTo: flags.dateRange ? prev.dateTo : '',
    }));
    setDetailRow(null);
  }, [selectedReportKey]);

  const debouncedReportSearch = useDebouncedValue(filters.search, 300);
  const effectiveReportFilters = useMemo(
    () => ({ ...filters, search: debouncedReportSearch }),
    [filters, debouncedReportSearch]
  );

  const [result, setResult] = useState(() =>
    generateReport(
      selectedReportKey,
      {
        companyInfo,
        items,
        parties,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcs: allPrcOrders,
        processLogs: allProcessLogs,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        dispatches: allDispatchRecords,
        salesDocs: allSalesDocs,
        machineDowntimes: allMachineDowntime,
        configMasters,
        financeVouchers: allFinanceVouchers,
        bomDefinitions,
        selectedFy: financialYear,
      },
      effectiveReportFilters
    )
  );

  useEffect(() => {
    let cancelled = false;
    const startedAt = Date.now();
    void generateReportInWorker(
      selectedReportKey,
      {
        companyInfo,
        items,
        parties,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcs: allPrcOrders,
        processLogs: allProcessLogs,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        dispatches: allDispatchRecords,
        salesDocs: allSalesDocs,
        machineDowntimes: allMachineDowntime,
        configMasters,
        financeVouchers: allFinanceVouchers,
        bomDefinitions,
        selectedFy: financialYear,
      },
      effectiveReportFilters
    ).then((nextResult) => {
      if (!cancelled) {
        sharedWebObservability.recordOperation(
          `report:${selectedReportKey.split(':').pop() || 'view'}`,
          Date.now() - startedAt,
          true
        );
        setResult(nextResult);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [
    selectedReportKey,
    companyInfo,
    items,
    bomDefinitions,
    parties,
    allPurchaseDocs,
    allStoreTxns,
    allPrcOrders,
    allProcessLogs,
    allOutsourceChallans,
    allQcRecords,
    allDispatchRecords,
    allSalesDocs,
    allMachineDowntime,
    configMasters,
    allFinanceVouchers,
    financialYear,
    effectiveReportFilters,
  ]);

  const itemOptions: SearchableOption[] = useMemo(() => {
    const isBom = selectedReportKey === 'rpt:store:bill_of_material';
    const list = isBom
      ? items.filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH' || i.itemType === 'PRODUCT_GROUP')
      : items.filter((i) => i.itemType !== 'PRODUCT_GROUP');
    const seen = new Set<string>();
    const opts: SearchableOption[] = [{ value: '', label: isBom ? 'Default Valve BOM' : 'All Items' }];
    list.forEach((it) => {
      const key = it.itemName.trim().toLowerCase();
      if (!key || seen.has(key)) return;
      seen.add(key);
      opts.push({
        value: it.itemName,
        label: it.itemName,
        sublabel: `${it.itemCode} • ${it.materialGrade || it.category}`,
        badge: it.itemType.replace(/_/g, ' '),
      });
    });
    return opts;
  }, [items, selectedReportKey]);

  const partyOptions: SearchableOption[] = useMemo(() => {
    const names = new Set<string>();
    parties.forEach((p) => p.companyName && names.add(p.companyName.trim()));
    allPurchaseDocs.forEach((p) => p.partyName && names.add(p.partyName.trim()));
    allOutsourceChallans.forEach((c) => c.vendorName && names.add(c.vendorName.trim()));
    allSalesDocs.forEach((s) => s.customerName && names.add(s.customerName.trim()));
    allFinanceVouchers.forEach((v) => v.partyName && names.add(v.partyName.trim()));
    return [
      { value: '', label: `All ${activeFlags.partyLabel}s` },
      ...Array.from(names)
        .sort()
        .map((n) => ({
          value: n,
          label: n,
          badge: parties.find((p) => p.companyName.toLowerCase() === n.toLowerCase())?.partyType || 'PARTY',
        })),
    ];
  }, [parties, allPurchaseDocs, allOutsourceChallans, allSalesDocs, allFinanceVouchers, activeFlags.partyLabel]);

  const machineOptions: SearchableOption[] = useMemo(() => {
    const set = new Set<string>();
    configMasters.filter((c) => c.masterType === 'MACHINE').forEach((m) => m.name && set.add(m.name.trim()));
    allProcessLogs.forEach((l) => l.machineName && set.add(l.machineName.trim()));
    allMachineDowntime.forEach((d) => d.machineName && set.add(d.machineName.trim()));
    return [
      { value: '', label: 'All Machines' },
      ...Array.from(set).sort().map((n) => ({ value: n, label: n })),
    ];
  }, [configMasters, allProcessLogs, allMachineDowntime]);

  const operatorOptions: SearchableOption[] = useMemo(() => {
    const set = new Set<string>();
    allProcessLogs.forEach((l) => l.operatorName && set.add(l.operatorName.trim()));
    return [
      { value: '', label: 'All Operators' },
      ...Array.from(set).sort().map((n) => ({ value: n, label: n })),
    ];
  }, [allProcessLogs]);

  const processOptions: SearchableOption[] = useMemo(() => {
    const set = new Set<string>();
    GVPL_DEFAULT_PROCESSES.forEach((p) => set.add(p.name));
    configMasters.filter((c) => c.masterType === 'PROCESS_STAGE').forEach((c) => c.name && set.add(c.name.trim()));
    return [
      { value: '', label: 'All Stages / Processes' },
      ...Array.from(set).map((n) => ({ value: n, label: n })),
    ];
  }, [configMasters]);

  const reasonOptions: SearchableOption[] = useMemo(() => {
    const set = new Set<string>();
    GVPL_DEFAULT_REASONS.forEach((r) => set.add(r.name));
    DEFAULT_IDLE_REASONS.forEach((r) => set.add(r));
    configMasters
      .filter((c) => c.masterType === 'REJECTION_REASON' || c.masterType === 'IDLE_REASON')
      .forEach((c) => c.name && set.add(c.name.trim()));
    return [
      { value: '', label: 'All Reasons' },
      ...Array.from(set).sort().map((n) => ({ value: n, label: n })),
    ];
  }, [configMasters]);

  const statusChoices = useMemo(() => statusOptionsForReport(selectedReportKey), [selectedReportKey]);

  const gridColumns: ColumnDef<ReportTableRow>[] = useMemo(() => {
    return result.columns.map((col) => ({
      key: col.key,
      label: col.label,
      align: col.align,
      mono: col.mono,
      searchable: true,
      accessor: (r) => r.cells[col.key] ?? '-',
      render: (r) => {
        const val = r.cells[col.key] ?? '-';
        if (r.statusCellKey === col.key) {
          return <StatusBadge label={String(val)} />;
        }
        return <span>{String(val)}</span>;
      },
    }));
  }, [result.columns]);

  const filteredModules = useMemo(() => {
    const q = hubSearch.trim().toLowerCase();
    if (!q) return accessibleModules;
    return accessibleModules
      .map((m) => ({
        ...m,
        reports: m.reports.filter(
          (r) => r.label.toLowerCase().includes(q) || m.label.toLowerCase().includes(q)
        ),
      }))
      .filter((m) => m.reports.length > 0);
  }, [accessibleModules, hubSearch]);

  const handleExportCsv = (filteredRows: ReportTableRow[]) => {
    const headers = result.columns.map((c) => c.label);
    const filename = `gvpl_${selectedReportKey.replace(/[^a-zA-Z0-9]+/g, '_')}`;
    if (filteredRows.length >= 250) {
      sharedJobQueue.enqueue(
        {
          title: `Export ${result.title || selectedReportKey} (${filteredRows.length} rows)`,
          category: 'REPORT_CSV',
          priority: 'NORMAL',
          initialDetail: 'Preparing CSV export...',
        },
        async (ctx) => {
          const body: Array<Array<string | number>> = [];
          const chunkSize = 200;
          for (let i = 0; i < filteredRows.length; i += chunkSize) {
            if (ctx.signal.aborted) return;
            const slice = filteredRows.slice(i, i + chunkSize);
            for (const r of slice) {
              body.push(result.columns.map((c) => r.cells[c.key] ?? ''));
            }
            const pct = Math.min(90, Math.round(((i + slice.length) / filteredRows.length) * 90));
            ctx.reportProgress(pct, `Formatted ${i + slice.length} / ${filteredRows.length} rows`);
            await ctx.yieldToUi();
          }
          if (ctx.signal.aborted) return;
          exportToCsv(filename, headers, body);
          ctx.reportProgress(100, `Exported ${filteredRows.length} rows`);
          notify(`Exported ${filteredRows.length} rows to CSV`, 'success');
        }
      );
      notify(`Queued CSV export (${filteredRows.length} rows) in Background Jobs.`, 'info');
      return;
    }
    const body = filteredRows.map((r) => result.columns.map((c) => r.cells[c.key] ?? ''));
    exportToCsv(filename, headers, body);
    notify(`Exported ${filteredRows.length} rows to CSV`, 'success');
  };

  const handlePrint = () => {
    openOfficialReportPrint(result, filters, companyInfo, financialYear);
  };

  const handlePrintCosting = () => {
    const costResult = buildPrcJobCostingReportResult(prcCostRows, {
      selectedFy: financialYear,
      scopeByFy: costingScopeByFy,
      statusFilter: costingStatus,
    });
    openOfficialReportPrint(
      costResult,
      {
        ...DEFAULT_REPORT_FILTERS,
        search: hubSearch,
        dateFrom: costingDateFrom,
        dateTo: costingDateTo,
        statusFilter: costingStatus,
        scopeByFy: costingScopeByFy,
      },
      companyInfo,
      financialYear
    );
  };

  const openRegisterRowDetail = (row: ReportTableRow) => {
    setDetailRow({
      title: result.title,
      subtitle: `${filters.scopeByFy ? `FY ${financialYear}` : 'All Financial Years'} • Row ID: ${row.id}`,
      fields: result.columns.map((c) => ({
        label: c.label,
        value: String(row.cells[c.key] ?? '-'),
        isBadge: row.statusCellKey === c.key,
      })),
    });
  };

  const openCostingRowDetail = (r: PrcJobCostRow) => {
    setDetailRow({
      title: `PRC Job Costing: ${r.prcNo}`,
      subtitle: `${r.productName} • ${r.customerName} (${r.status || 'ACTIVE'})`,
      fields: [
        { label: 'PRC No', value: r.prcNo },
        { label: 'PRC Date', value: r.prcDate || '-' },
        { label: 'Status', value: r.status || '-', isBadge: true },
        { label: 'Product', value: r.productName },
        { label: 'Customer', value: r.customerName },
        { label: 'Order / Rejection Qty', value: `${r.qty} / ${r.rejectedQty}` },
        { label: 'RM Cost Basis', value: r.costBasis, isBadge: true },
        { label: 'RM / BOM Cost (INR)', value: r.rawMaterialCost.toFixed(2) },
        { label: 'Outsource Jobwork Cost (INR)', value: r.outsourceCost.toFixed(2) },
        { label: 'Machining / Labour Cost (INR)', value: r.machiningLabourCost.toFixed(2) },
        { label: 'Rejection Cost (INR)', value: r.rejectionCost.toFixed(2) },
        { label: 'Bhukki Scrap Recovery (INR)', value: `-${r.scrapRecovery.toFixed(2)}` },
        { label: 'Actual Total Cost (INR)', value: r.actualTotalCost.toFixed(2) },
        { label: 'Actual Unit Cost (INR)', value: `${r.actualUnitCost.toFixed(2)} / pc` },
        { label: 'Selling Revenue (INR)', value: r.sellingRevenue.toFixed(2) },
        { label: 'Net Profit / Loss (INR)', value: r.netProfit.toFixed(2) },
        { label: 'Margin %', value: `${r.marginPercent.toFixed(2)}%`, isBadge: true },
      ],
    });
  };

  if (allAccessibleReports.length === 0) {
    return (
      <div className="p-8 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-center space-y-2">
        <ClipboardList className="w-8 h-8 mx-auto text-[var(--gvpl-text-meta)]" />
        <h3 className="text-base font-bold text-[var(--gvpl-text)]">No Report Permissions Assigned</h3>
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          Ask an Admin to grant Read permissions for Report Hub items in User Master.
        </p>
      </div>
    );
  }

  const totalRev = prcCostRows.reduce((s, r) => s + r.sellingRevenue, 0);
  const totalActualCost = prcCostRows.reduce((s, r) => s + r.actualTotalCost, 0);
  const totalNetProfit = totalRev - totalActualCost;
  const avgMarginPct = totalRev > 0 ? (totalNetProfit / totalRev) * 100 : 0;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="inline-flex rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1 gap-1">
          <button
            type="button"
            onClick={() => setHubMode('REGISTERS')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition ${
              hubMode === 'REGISTERS' ? 'bg-[var(--gvpl-accent)] text-white' : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
            }`}
          >
            Standard Registers ({allAccessibleReports.length} / {accessibleModules.length} Modules)
          </button>
          <button
            type="button"
            onClick={() => setHubMode('COSTING')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition ${
              hubMode === 'COSTING' ? 'bg-[var(--gvpl-accent)] text-white' : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
            }`}
          >
            PRC Job Costing &amp; Profit Margin ({prcCostRows.length})
          </button>
          <button
            type="button"
            onClick={() => setHubMode('TRACE360')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition ${
              hubMode === 'TRACE360' ? 'bg-[var(--gvpl-accent)] text-white' : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
            }`}
          >
            360 Traceability
          </button>
        </div>
        <button
          type="button"
          data-testid="report_hub_open_archive_btn"
          onClick={() => setDestination('COMPLETED_ARCHIVE')}
          className="px-3.5 py-2 rounded-lg border border-blue-500/40 bg-blue-500/10 text-blue-700 dark:text-blue-300 text-xs font-bold hover:bg-blue-500/20 transition"
        >
          Open 360 Completed Archive
        </button>
      </div>

      {hubMode === 'TRACE360' ? (
        <div className="space-y-4">
          <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">360 End-to-End Traceability Explorer</h3>
                <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Search any Valve Serial No., Heat No., Sales Order, PRC, GRN, or Invoice No. to trace the full lifecycle.
                </p>
              </div>
              <button
                type="button"
                disabled={traceDossier.matchedType === 'NONE'}
                onClick={() => print360TraceabilityDossier(traceDossier, companyInfo)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white disabled:opacity-40"
              >
                <Printer className="w-3.5 h-3.5" />
                Print Dossier PDF
              </button>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-4 gap-2.5 items-end">
              <div>
                <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">
                  Search Query (Serial / Heat / SO / PRC / Invoice)
                </label>
                <div className="relative">
                  <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    value={traceQuery}
                    onChange={(e) => setTraceQuery(e.target.value)}
                    placeholder="Serial, Heat No., SO, PRC, GRN, Invoice..."
                    className="w-full pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
                  />
                </div>
              </div>
              <div>
                <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">
                  Plant / Unit Filter
                </label>
                <select
                  value={traceUnitFilter}
                  onChange={(e) => setTraceUnitFilter(e.target.value)}
                  className="w-full px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
                >
                  <option value="ALL">All Units (Shapar + Veraval)</option>
                  <option value="UNIT_1">Unit-1 (Shapar HQ)</option>
                  <option value="UNIT_2">Unit-2 (Veraval Plant)</option>
                </select>
              </div>
              <SearchableSelect
                label="Item Quick-Pick"
                value={traceItemFilter}
                options={items.map((it) => ({
                  value: it.itemName,
                  label: it.itemName,
                  sublabel: `${it.itemCode || it.itemType} • Stock: ${it.stockQty} ${it.uom}`,
                }))}
                onChange={(chosen) => {
                  setTraceItemFilter(chosen);
                  if (!chosen) return;
                  const linkedSerial = allValveSerials.find(
                    (s) => s.productName.trim().toLowerCase() === chosen.trim().toLowerCase()
                  );
                  const linkedPrc = allPrcOrders.find(
                    (p) => p.productName.trim().toLowerCase() === chosen.trim().toLowerCase()
                  );
                  if (linkedSerial?.serialNo) {
                    setTraceSerialFilter(linkedSerial.serialNo);
                    setTraceQuery(linkedSerial.serialNo);
                  } else if (linkedPrc?.prcNo) {
                    setTraceQuery(linkedPrc.prcNo);
                  } else {
                    setTraceQuery(chosen);
                  }
                }}
                placeholder="Filter by Valve / Item..."
              />
              <SearchableSelect
                label="Serial No. Quick-Pick"
                value={traceSerialFilter}
                options={allValveSerials
                  .filter(
                    (s) =>
                      !traceItemFilter ||
                      s.productName.trim().toLowerCase() === traceItemFilter.trim().toLowerCase()
                  )
                  .map((s) => ({
                    value: s.serialNo,
                    label: s.serialNo,
                    sublabel: `${s.productName} • ${s.prcNo || '-'} • Heat: ${s.bodyHeatNo || '-'}`,
                  }))}
                onChange={(chosen) => {
                  setTraceSerialFilter(chosen);
                  if (chosen) setTraceQuery(chosen);
                }}
                placeholder="Pick Valve Serial..."
              />
            </div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="text-xs font-semibold text-[var(--gvpl-text-sec)]">{traceDossier.headline}</div>
              <StatusBadge label={`MATCH: ${traceDossier.matchedType} (${traceUnitFilter})`} />
            </div>
          </div>

          {traceDossier.matchedType !== 'NONE' && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-3.5">
              {/* PANEL 1: INVOICE & CUSTOMER */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
                <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] pb-2">
                  <h4 className="text-xs font-bold uppercase text-[var(--gvpl-accent)]">
                    Panel 1 — Invoice &amp; Customer
                  </h4>
                  <StatusBadge label={traceDossier.salesSection.isIbr ? 'IBR ORDER' : 'STD ORDER'} />
                </div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Customers: <strong>{traceDossier.salesSection.customers.join(', ') || '-'}</strong>
                </div>
                <div className="space-y-1 text-xs">
                  {traceDossier.salesSection.salesOrders.map((so) => (
                    <div key={so.id} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                      <span className="font-mono font-bold text-[var(--gvpl-accent)]">{so.docNo}</span> • {so.customerName} •{' '}
                      {so.docDate} • <StatusBadge label={so.status} />
                    </div>
                  ))}
                  {traceDossier.fgAndDispatchSection.invoices.map((v) => (
                    <div key={v.id} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                      Invoice <span className="font-mono font-bold">{v.voucherNo}</span> • {v.partyName} •{' '}
                      <span className="font-mono font-bold">INR {Number(v.netAmount || 0).toLocaleString('en-IN')}</span> • {v.status}
                    </div>
                  ))}
                  {traceDossier.salesSection.salesOrders.length === 0 &&
                    traceDossier.fgAndDispatchSection.invoices.length === 0 && (
                      <p className="text-xs text-[var(--gvpl-text-meta)]">No linked Sales Orders or Invoices.</p>
                    )}
                </div>
              </div>

              {/* PANEL 2: BOM, SUB-ASSEMBLIES, HEAT/MTC & SUBCONTRACT DC LINEAGE */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
                <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] pb-2">
                  <h4 className="text-xs font-bold uppercase text-[var(--gvpl-accent)]">
                    Panel 2 — BOM, Heat/MTC &amp; Subcontract DC Lineage
                  </h4>
                  <StatusBadge label={`DCs: ${traceDossier.subcontractSection.dcCount}`} />
                </div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Heats / Lots: <span className="font-mono font-semibold">{traceDossier.procurementAndRawSection.heatNumbers.join(', ') || '-'}</span>
                </div>
                <div className="space-y-1 text-xs max-h-56 overflow-y-auto pr-1">
                  {bomDefinitions
                    .filter((b) =>
                      traceDossier.manufacturingAndQaSection.prcs.some(
                        (p) => p.productName.trim().toLowerCase() === b.parentItemName.trim().toLowerCase()
                      )
                    )
                    .slice(0, 3)
                    .map((b) => {
                      const bLines = parseBomLines(b.bomLinesJson);
                      return (
                        <div key={b.id} className="p-2 rounded bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                          <div className="font-semibold">
                            BOM: {b.parentItemName} ({bLines.length} components)
                          </div>
                          <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">
                            {bLines.slice(0, 4).map((l) => `${l.partName} x${l.qtyPerValve}`).join(' • ')}
                          </div>
                        </div>
                      );
                    })}
                  {traceDossier.procurementAndRawSection.purchaseDocs.map((po) => (
                    <div key={po.id}><span className="font-mono font-bold">{po.docNo}</span> ({po.docType}) • {po.partyName}</div>
                  ))}
                  {traceDossier.procurementAndRawSection.storeTxns.map((tx) => (
                    <div key={tx.id}><span className="font-mono font-bold">{tx.docNo}</span> ({tx.txnType}) • {tx.itemName} • {tx.qty} {tx.uom}</div>
                  ))}
                  {traceDossier.procurementAndRawSection.ibrMtcs.map((m) => (
                    <div key={m.id}>MTC <span className="font-mono font-bold">{m.no}</span> • Heat: {m.heatNo}</div>
                  ))}
                  {traceDossier.subcontractSection.challans.map((ch) => (
                    <div key={ch.id} className="text-amber-700 dark:text-amber-300">
                      DC <span className="font-mono font-bold">{ch.challanNo}</span> • {ch.vendorName} • {ch.processName} ({ch.status})
                    </div>
                  ))}
                </div>
              </div>

              {/* PANEL 3: PRODUCTION, KIOSK OPERATOR TIME, TEST BENCH & QC/NCR EXECUTION */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
                <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] pb-2">
                  <h4 className="text-xs font-bold uppercase text-[var(--gvpl-accent)]">
                    Panel 3 — Production, Kiosk Time &amp; QC/NCR
                  </h4>
                  <StatusBadge label={`PRCs: ${traceDossier.manufacturingAndQaSection.prcs.length}`} />
                </div>
                <div className="space-y-1 text-xs max-h-56 overflow-y-auto pr-1">
                  {traceDossier.manufacturingAndQaSection.prcs.map((p) => (
                    <div key={p.id} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                      <span className="font-mono font-bold">{p.prcNo}</span> • {p.productName} • Qty {p.qty} • {p.status}
                    </div>
                  ))}
                  {traceDossier.manufacturingAndQaSection.processLogs.map((log) => {
                    const pMeta = parseProcessLogMeta(log.remark);
                    const clockRange = pMeta.startTime || pMeta.endTime ? ` (${pMeta.startTime || '?'} -> ${pMeta.endTime || '?'})` : '';
                    return (
                      <div key={log.id} className="text-[11px]">
                        <span className="font-mono font-semibold">{log.prcNo}</span> • {log.stageName} • {log.operatorName || 'Op'}
                        {clockRange} • OK {log.acceptedQty}
                      </div>
                    );
                  })}
                  {traceDossier.manufacturingAndQaSection.qcRecords.map((q) => {
                    const cmm = parseCmmCheckMeta(q.detailsJson);
                    const benchPart = cmm.testBenchStation ? ` • ${cmm.testBenchStation}` : '';
                    const ncrPart = cmm.defectDisposition !== 'NONE' ? ` • NCR: ${cmm.defectDisposition}` : '';
                    return (
                      <div key={q.id} className="text-[11px]">
                        <span className="font-mono font-bold">{q.reportNo}</span> ({q.testCategory}) • <strong>{q.result}</strong>
                        {benchPart}{ncrPart}
                      </div>
                    );
                  })}
                  {traceDossier.manufacturingAndQaSection.tpiRecords.map((r) => (
                    <div key={r.id} className="text-[11px]"><span className="font-mono font-bold">{r.docNo}</span> ({r.recordType}) • {r.status}</div>
                  ))}
                </div>
              </div>

              {/* PANEL 4: FG RECEIPT (MRV) & FINAL SF-7 BITMASK (1111111 STATUS) */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
                <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] pb-2">
                  <h4 className="text-xs font-bold uppercase text-[var(--gvpl-accent)]">
                    Panel 4 — FG Receipt &amp; SF-7 Bitmask (1111111)
                  </h4>
                  <StatusBadge label={`Serials: ${traceDossier.fgAndDispatchSection.serials.length}`} />
                </div>
                <div className="space-y-1.5 text-xs max-h-56 overflow-y-auto pr-1">
                  {traceDossier.fgAndDispatchSection.serials.map((s) => {
                    const sf7 = inferSf7FromSerial(s);
                    const done = completedStagesFromSfCode(sf7.sfCode);
                    const complete111 = sf7.sfCode === '1111111';
                    return (
                      <div key={s.id} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] flex items-center justify-between gap-2">
                        <div className="min-w-0">
                          <div className="font-mono font-bold">{s.serialNo}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                            WH: {sf7.warehouse} • Hydro: {s.hydroResult} • Final: {s.finalResult}
                          </div>
                        </div>
                        <StatusBadge
                          label={`${sf7.sfCode} (${done}/7)`}
                          className={
                            complete111
                              ? 'bg-emerald-50 text-emerald-700 border-emerald-200 dark:bg-emerald-950/60 dark:text-emerald-300 dark:border-emerald-800'
                              : 'bg-blue-50 text-blue-700 border-blue-200 dark:bg-blue-950/60 dark:text-blue-300 dark:border-blue-800'
                          }
                        />
                      </div>
                    );
                  })}
                  {traceDossier.fgAndDispatchSection.dispatches.map((d) => (
                    <div key={d.id} className="font-mono text-[11px]">
                      {d.recordType || 'DISPATCH'} <span className="font-bold">{d.dispatchNo}</span> • {d.customerName} • Qty {d.totalQty} ({d.status})
                    </div>
                  ))}
                  {traceDossier.fgAndDispatchSection.serials.length === 0 &&
                    traceDossier.fgAndDispatchSection.dispatches.length === 0 && (
                      <p className="text-xs text-[var(--gvpl-text-meta)]">No FG Serials or Dispatch records linked yet.</p>
                    )}
                </div>
              </div>
            </div>
          )}
        </div>
      ) : hubMode === 'COSTING' ? (
        <div className="space-y-4">
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Total PRC Revenue</div>
              <div className="mt-1 text-lg font-mono font-bold text-[var(--gvpl-accent)]">INR {totalRev.toLocaleString('en-IN', { maximumFractionDigits: 0 })}</div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Total Actual Mfg Cost</div>
              <div className="mt-1 text-lg font-mono font-bold text-amber-600">INR {totalActualCost.toLocaleString('en-IN', { maximumFractionDigits: 0 })}</div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Net Profit / (Loss)</div>
              <div className={`mt-1 text-lg font-mono font-bold ${totalNetProfit >= 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
                INR {totalNetProfit.toLocaleString('en-IN', { maximumFractionDigits: 0 })}
              </div>
            </div>
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <div className="text-[11px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Weighted Avg Margin</div>
              <div className={`mt-1 text-lg font-mono font-bold ${avgMarginPct >= 15 ? 'text-emerald-600' : avgMarginPct >= 0 ? 'text-amber-600' : 'text-rose-600'}`}>
                {avgMarginPct.toFixed(1)}%
              </div>
            </div>
          </div>

          <div className="p-3.5 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <div className="relative">
                  <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
                  <input
                    value={hubSearch}
                    onChange={(e) => setHubSearch(e.target.value)}
                    placeholder="Filter by PRC No, Valve, Customer..."
                    className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
                  />
                </div>
                <select
                  value={costingStatus}
                  onChange={(e) => setCostingStatus(e.target.value)}
                  aria-label="PRC Status Filter"
                  className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
                >
                  <option value="">All Active Statuses</option>
                  <option value="IN_PROGRESS">IN_PROGRESS</option>
                  <option value="COMPLETED">COMPLETED</option>
                  <option value="CLOSED">CLOSED</option>
                  <option value="HOLD">HOLD</option>
                </select>
                <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden">
                  <button
                    type="button"
                    onClick={() => setCostingScopeByFy(true)}
                    className={`px-2.5 py-1.5 text-xs font-semibold ${
                      costingScopeByFy ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
                    }`}
                  >
                    Active FY ({financialYear})
                  </button>
                  <button
                    type="button"
                    onClick={() => setCostingScopeByFy(false)}
                    className={`px-2.5 py-1.5 text-xs font-semibold ${
                      !costingScopeByFy ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
                    }`}
                  >
                    All FY
                  </button>
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() =>
                    exportToCsv(
                      'GVPL_PRC_Job_Costing_Margin',
                      ['PRC No', 'Date', 'Status', 'Product', 'Customer', 'Qty', 'RM Basis', 'RM BOM Cost', 'Outsource VC', 'Machining/Labour', 'Rejection Cost', 'Bhukki Recovery', 'Actual Total Cost', 'Actual Unit Cost', 'Selling Revenue', 'Net Profit', 'Margin %'],
                      prcCostRows.map((r) => [
                        r.prcNo,
                        r.prcDate,
                        r.status,
                        r.productName,
                        r.customerName,
                        r.qty.toFixed(2),
                        r.costBasis,
                        r.rawMaterialCost.toFixed(2),
                        r.outsourceCost.toFixed(2),
                        r.machiningLabourCost.toFixed(2),
                        r.rejectionCost.toFixed(2),
                        r.scrapRecovery.toFixed(2),
                        r.actualTotalCost.toFixed(2),
                        r.actualUnitCost.toFixed(2),
                        r.sellingRevenue.toFixed(2),
                        r.netProfit.toFixed(2),
                        r.marginPercent.toFixed(2),
                      ])
                    )
                  }
                  className="px-3 py-1.5 rounded-lg text-xs font-bold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                >
                  Export CSV
                </button>
                <button
                  type="button"
                  onClick={handlePrintCosting}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white"
                >
                  <Printer className="w-3.5 h-3.5" />
                  Print / Official PDF
                </button>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2 pt-1 border-t border-[var(--gvpl-border)]/60">
              <div className="flex items-center gap-1.5 text-xs text-[var(--gvpl-text-sec)]">
                <Calendar className="w-3.5 h-3.5" />
                <span>From:</span>
                <input
                  type="date"
                  value={costingDateFrom}
                  onChange={(e) => setCostingDateFrom(e.target.value)}
                  className="px-2 py-1 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                />
                <span>To:</span>
                <input
                  type="date"
                  value={costingDateTo}
                  onChange={(e) => setCostingDateTo(e.target.value)}
                  className="px-2 py-1 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                />
              </div>
              <div className="flex flex-wrap items-center gap-1">
                {([
                  ['THIS_FY', 'This FY'],
                  ['THIS_MONTH', 'This Month'],
                  ['LAST_MONTH', 'Last Month'],
                  ['LAST_30D', 'Last 30D'],
                  ['CLEAR', 'Clear'],
                ] as const).map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    onClick={() => {
                      const range = resolveDatePreset(key, financialYear);
                      setCostingDateFrom(range.from);
                      setCostingDateTo(range.to);
                    }}
                    className="px-2 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
          </div>

          <div className="overflow-x-auto rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
                  <th className="px-3 py-2.5 text-left">PRC No / Date</th>
                  <th className="px-3 py-2.5 text-left">Product / Customer</th>
                  <th className="px-3 py-2.5 text-right">Qty / Rej</th>
                  <th className="px-3 py-2.5 text-right">RM Cost (Basis)</th>
                  <th className="px-3 py-2.5 text-right">Outsource</th>
                  <th className="px-3 py-2.5 text-right">Machining</th>
                  <th className="px-3 py-2.5 text-right">Rej / -Scrap</th>
                  <th className="px-3 py-2.5 text-right">Actual Cost (Unit)</th>
                  <th className="px-3 py-2.5 text-right">Revenue</th>
                  <th className="px-3 py-2.5 text-right">Net Profit</th>
                  <th className="px-3 py-2.5 text-right">Margin %</th>
                </tr>
              </thead>
              <tbody>
                {prcCostRows.map((r) => (
                  <tr
                    key={r.prcNo}
                    onClick={() => openCostingRowDetail(r)}
                    className="border-t border-[var(--gvpl-border)] hover:bg-[var(--gvpl-bg)]/60 cursor-pointer"
                  >
                    <td className="px-3 py-2">
                      <div className="font-mono font-bold text-[var(--gvpl-accent)]">{r.prcNo}</div>
                      <div className="text-[10px] text-[var(--gvpl-text-meta)]">{r.prcDate || '-'}</div>
                    </td>
                    <td className="px-3 py-2">
                      <div className="font-semibold text-[var(--gvpl-text)]">{r.productName}</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">{r.customerName}</div>
                    </td>
                    <td className="px-3 py-2 text-right font-mono">{r.qty} / {r.rejectedQty}</td>
                    <td className="px-3 py-2 text-right font-mono">
                      <div>{r.rawMaterialCost.toFixed(0)}</div>
                      <div className="text-[10px] text-[var(--gvpl-text-meta)]">{r.costBasis}</div>
                    </td>
                    <td className="px-3 py-2 text-right font-mono">{r.outsourceCost.toFixed(0)}</td>
                    <td className="px-3 py-2 text-right font-mono">{r.machiningLabourCost.toFixed(0)}</td>
                    <td className="px-3 py-2 text-right font-mono">{r.rejectionCost.toFixed(0)} / -{r.scrapRecovery.toFixed(0)}</td>
                    <td className="px-3 py-2 text-right font-mono font-semibold">
                      {r.actualTotalCost.toFixed(0)} <span className="text-[10px] text-[var(--gvpl-text-meta)]">({r.actualUnitCost.toFixed(0)}/pc)</span>
                    </td>
                    <td className="px-3 py-2 text-right font-mono">{r.sellingRevenue.toFixed(0)}</td>
                    <td className={`px-3 py-2 text-right font-mono font-bold ${r.netProfit >= 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
                      {r.netProfit.toFixed(0)}
                    </td>
                    <td className="px-3 py-2 text-right">
                      <StatusBadge label={`${r.marginPercent.toFixed(1)}%`} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {prcCostRows.length === 0 && (
              <div className="p-8 text-center text-xs text-[var(--gvpl-text-sec)]">
                No active PRCs match the selected FY / date / status filters.
              </div>
            )}
          </div>
        </div>
      ) : (
        <div className="grid grid-cols-1 xl:grid-cols-[290px_minmax(0,1fr)] gap-4 items-start">
          {/* Left Multi-Module Report Hub Accordion */}
          <aside className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden xl:sticky xl:top-4">
            <div className="p-3.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <BarChart3 className="w-4 h-4 text-[var(--gvpl-accent)]" />
                  <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                    Report Hub ({allAccessibleReports.length})
                  </span>
                </div>
                <span className="text-[10px] font-semibold px-2 py-0.5 rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
                  {filters.scopeByFy ? `FY ${financialYear}` : 'All FY'}
                </span>
              </div>
              <div className="relative">
                <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={hubSearch}
                  onChange={(e) => setHubSearch(e.target.value)}
                  placeholder={`Find any of ${allAccessibleReports.length} reports...`}
                  className="w-full pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
                />
              </div>
            </div>

            <div className="p-2 space-y-1.5 max-h-[72vh] overflow-y-auto">
              {filteredModules.map((mod) => {
                const isOpen = hubSearch.trim().length > 0 || expandedModules[mod.id];
                return (
                  <div key={mod.id} className="rounded-lg border border-[var(--gvpl-border)]/70 overflow-hidden">
                    <button
                      type="button"
                      onClick={() => setExpandedModules((prev) => ({ ...prev, [mod.id]: !prev[mod.id] }))}
                      className="w-full flex items-center justify-between gap-2 px-3 py-2 text-left bg-[var(--gvpl-bg)]/50 hover:bg-[var(--gvpl-accent-soft)]/40 transition"
                    >
                      <div className="flex items-center gap-2 min-w-0">
                        <span className="text-[var(--gvpl-accent)]">{MODULE_ICONS[mod.id] || <BarChart3 className="w-4 h-4" />}</span>
                        <span className="text-xs font-bold text-[var(--gvpl-text)] truncate">{mod.label}</span>
                      </div>
                      <div className="flex items-center gap-1.5">
                        <span className="text-[10px] font-mono px-1.5 py-0.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                          {mod.reports.length}
                        </span>
                        {isOpen ? (
                          <ChevronDown className="w-3.5 h-3.5 text-[var(--gvpl-text-sec)]" />
                        ) : (
                          <ChevronRight className="w-3.5 h-3.5 text-[var(--gvpl-text-sec)]" />
                        )}
                      </div>
                    </button>

                    {isOpen && (
                      <div className="p-1.5 space-y-1 bg-[var(--gvpl-card)]">
                        {mod.reports.map((rpt) => {
                          const active = rpt.key === selectedReportKey;
                          return (
                            <button
                              key={rpt.key}
                              type="button"
                              onClick={() => setSelectedReportKey(rpt.key)}
                              className={`w-full text-left px-2.5 py-1.5 rounded text-xs transition ${
                                active
                                  ? 'bg-[var(--gvpl-accent)] text-white font-semibold shadow-sm'
                                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)] hover:text-[var(--gvpl-text)]'
                              }`}
                            >
                              {rpt.label}
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </aside>

          {/* Right Report Canvas */}
          <section className="space-y-4 min-w-0">
            {/* Header Bar */}
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0">
                <div className="flex items-center gap-2 flex-wrap">
                  <h2 className="text-base font-bold text-[var(--gvpl-text)]">{result.title}</h2>
                  <span className="text-[11px] font-mono px-2 py-0.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]">
                    {result.rows.length} rows
                  </span>
                </div>
                <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">{result.subtitle}</p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {activeFlags.scopeByFy && (
                  <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden">
                    <button
                      type="button"
                      onClick={() => setFilters((f) => ({ ...f, scopeByFy: true }))}
                      className={`px-2.5 py-1.5 text-xs font-semibold ${
                        filters.scopeByFy ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      Active FY ({financialYear})
                    </button>
                    <button
                      type="button"
                      onClick={() => setFilters((f) => ({ ...f, scopeByFy: false }))}
                      className={`px-2.5 py-1.5 text-xs font-semibold ${
                        !filters.scopeByFy ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      All FY
                    </button>
                  </div>
                )}
                <button
                  type="button"
                  onClick={() => setFilters(DEFAULT_REPORT_FILTERS)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  Reset Filters
                </button>
                <button
                  type="button"
                  onClick={handlePrint}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                >
                  <Printer className="w-3.5 h-3.5" />
                  Print / Official PDF
                </button>
              </div>
            </div>

            {/* Contextual Filter Toolbar */}
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5 space-y-3">
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 items-end">
                <label className="block space-y-1">
                  <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">Quick Filter Text</span>
                  <input
                    type="text"
                    value={filters.search}
                    onChange={(e) => setFilters((f) => ({ ...f, search: e.target.value }))}
                    placeholder="Doc no, batch, item, party..."
                    className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                  />
                </label>

                {activeFlags.item && (
                  <SearchableSelect
                    label={selectedReportKey === 'rpt:store:bill_of_material' ? 'Finish Goods Valve (BOM)' : 'Item / Valve'}
                    value={filters.itemName}
                    options={itemOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, itemName: v }))}
                    placeholder="All Items"
                  />
                )}

                {activeFlags.party && (
                  <SearchableSelect
                    label={activeFlags.partyLabel}
                    value={filters.partyName}
                    options={partyOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, partyName: v }))}
                    placeholder={`All ${activeFlags.partyLabel}s`}
                  />
                )}

                {activeFlags.machine && (
                  <SearchableSelect
                    label="Machine"
                    value={filters.machineName}
                    options={machineOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, machineName: v }))}
                    placeholder="All Machines"
                  />
                )}

                {activeFlags.operator && (
                  <SearchableSelect
                    label="Operator"
                    value={filters.operatorName}
                    options={operatorOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, operatorName: v }))}
                    placeholder="All Operators"
                  />
                )}

                {activeFlags.process && (
                  <SearchableSelect
                    label="Process / Stage"
                    value={filters.processName}
                    options={processOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, processName: v }))}
                    placeholder="All Stages"
                  />
                )}

                {activeFlags.reason && (
                  <SearchableSelect
                    label="Defect / Idle Reason"
                    value={filters.reasonName}
                    options={reasonOptions}
                    onChange={(v) => setFilters((f) => ({ ...f, reasonName: v }))}
                    placeholder="All Reasons"
                  />
                )}

                {activeFlags.status && statusChoices.length > 0 && (
                  <label className="block space-y-1">
                    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">Document Status</span>
                    <select
                      value={filters.statusFilter}
                      onChange={(e) => setFilters((f) => ({ ...f, statusFilter: e.target.value }))}
                      className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      <option value="">All Statuses</option>
                      {statusChoices.map((st) => (
                        <option key={st} value={st}>
                          {st}
                        </option>
                      ))}
                    </select>
                  </label>
                )}

                {activeFlags.dateRange && (
                  <>
                    <label className="block space-y-1">
                      <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">From Date</span>
                      <input
                        type="date"
                        value={filters.dateFrom}
                        onChange={(e) => setFilters((f) => ({ ...f, dateFrom: e.target.value }))}
                        className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                      />
                    </label>
                    <label className="block space-y-1">
                      <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">To Date</span>
                      <input
                        type="date"
                        value={filters.dateTo}
                        onChange={(e) => setFilters((f) => ({ ...f, dateTo: e.target.value }))}
                        className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                      />
                    </label>
                  </>
                )}

                {activeFlags.bomMode && (
                  <div className="space-y-1">
                    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">BOM Costing Mode</span>
                    <div className="flex rounded-md border border-[var(--gvpl-border)] overflow-hidden">
                      {(['ACTUAL_BOM', 'OLD_COST'] as const).map((m) => (
                        <button
                          key={m}
                          type="button"
                          onClick={() => setFilters((f) => ({ ...f, bomMode: m }))}
                          className={`flex-1 px-2.5 py-2 text-xs font-semibold ${
                            filters.bomMode === m
                              ? 'bg-[var(--gvpl-accent)] text-white'
                              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                          }`}
                        >
                          {m === 'ACTUAL_BOM' ? 'Actual BOM' : 'Old Cost'}
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                {activeFlags.ratingScope && (
                  <div className="space-y-1">
                    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">Rating Scope</span>
                    <div className="flex rounded-md border border-[var(--gvpl-border)] overflow-hidden">
                      {(['PURCHASE', 'JOBWORK'] as const).map((s) => (
                        <button
                          key={s}
                          type="button"
                          onClick={() => setFilters((f) => ({ ...f, ratingScope: s }))}
                          className={`flex-1 px-2.5 py-2 text-xs font-semibold ${
                            filters.ratingScope === s
                              ? 'bg-[var(--gvpl-accent)] text-white'
                              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                          }`}
                        >
                          {s === 'PURCHASE' ? 'Purchase' : 'Jobwork'}
                        </button>
                      ))}
                    </div>
                  </div>
                )}
              </div>

              {activeFlags.dateRange && (
                <div className="flex flex-wrap items-center gap-1.5 pt-2 border-t border-[var(--gvpl-border)]/60">
                  <span className="text-[11px] font-medium text-[var(--gvpl-text-meta)] mr-1">Quick Date Presets:</span>
                  {([
                    ['THIS_FY', 'This FY'],
                    ['THIS_MONTH', 'This Month'],
                    ['LAST_MONTH', 'Last Month'],
                    ['LAST_30D', 'Last 30D'],
                    ['CLEAR', 'Clear'],
                  ] as const).map(([key, label]) => (
                    <button
                      key={key}
                      type="button"
                      onClick={() => {
                        const range = resolveDatePreset(key, financialYear);
                        setFilters((f) => ({ ...f, dateFrom: range.from, dateTo: range.to }));
                      }}
                      className="px-2.5 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
                    >
                      {label}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Summary KPI Strip */}
            {result.summaryMetrics.length > 0 && (
              <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
                {result.summaryMetrics.map((m) => (
                  <KpiCard
                    key={m.label}
                    title={m.label}
                    value={m.value}
                    subtitle={m.sub || result.title}
                    icon={<BarChart3 className="w-4 h-4" />}
                  />
                ))}
              </div>
            )}

            {/* Pareto 80/20 Bar Strip */}
            {result.paretoBars && result.paretoBars.length > 0 && (
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                    Pareto 80/20 Vital Few Defect Breakdown
                  </h3>
                  <span className="text-[11px] text-[var(--gvpl-text-meta)]">
                    Rose = Vital Few (&lt;=80% cumulative) • Accent = Trivial Many
                  </span>
                </div>
                <div className="space-y-2">
                  {(() => {
                    const maxQty = Math.max(1, ...result.paretoBars.map((b) => b.qty));
                    return result.paretoBars.map((b) => (
                      <div key={b.reason} className="grid grid-cols-[180px_1fr_140px] gap-2 items-center text-xs">
                        <span className="truncate font-medium text-[var(--gvpl-text)]" title={b.reason}>
                          {b.reason}
                        </span>
                        <div className="h-3.5 rounded-full bg-[var(--gvpl-bg)] overflow-hidden border border-[var(--gvpl-border)]">
                          <div
                            className={`h-full rounded-full ${b.vital ? 'bg-rose-600' : 'bg-[var(--gvpl-accent)]'}`}
                            style={{ width: `${Math.max(4, Math.round((b.qty / maxQty) * 100))}%` }}
                          />
                        </div>
                        <span className="text-right font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                          {b.qty.toFixed(0)} ({b.pct.toFixed(1)}% | {b.cumPct.toFixed(0)}%)
                        </span>
                      </div>
                    ));
                  })()}
                </div>
              </div>
            )}

            {/* DataGrid Table with Row Drill-Down */}
            <DataGrid
              rows={result.rows}
              columns={gridColumns}
              onExport={handleExportCsv}
              onRowClick={openRegisterRowDetail}
              emptyTitle="No report rows match filters"
              emptyHint="Try switching Active FY / All FY or clearing Date Range, Status, Item, or Party filters."
            />
          </section>
        </div>
      )}

      {/* Row Detail Inspection Modal */}
      <Modal
        open={Boolean(detailRow)}
        title={detailRow?.title || ''}
        subtitle={detailRow?.subtitle}
        onClose={() => setDetailRow(null)}
        maxWidthClass="max-w-2xl"
        footer={
          <button
            type="button"
            onClick={() => setDetailRow(null)}
            className="px-4 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
          >
            Close
          </button>
        }
      >
        {detailRow && (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            {detailRow.fields.map((field) => (
              <div
                key={field.label}
                className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 space-y-1"
              >
                <div className="text-[10px] font-semibold uppercase tracking-wide text-[var(--gvpl-text-meta)]">
                  {field.label}
                </div>
                <div className="text-xs font-medium text-[var(--gvpl-text)] break-words">
                  {field.isBadge ? <StatusBadge label={field.value} /> : field.value}
                </div>
              </div>
            ))}
          </div>
        )}
      </Modal>
    </div>
  );
};
