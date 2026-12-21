import React, { useMemo } from 'react';
import { Activity, AlertOctagon, Globe2, TrendingUp } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { buildMdAnalytics, computeMachineOee } from '../lib/phase3Engines';
import { KpiCard } from './UiPrimitives';

function formatInrCompact(val: number): string {
  const abs = Math.abs(val);
  const sign = val < 0 ? '-' : '';
  if (abs >= 1e7) return `${sign}INR ${(abs / 1e7).toFixed(2)} Cr`;
  if (abs >= 1e5) return `${sign}INR ${(abs / 1e5).toFixed(2)} L`;
  if (abs >= 1e3) return `${sign}INR ${(abs / 1e3).toFixed(1)} K`;
  return `${sign}INR ${abs.toFixed(0)}`;
}

export const MdAnalyticsCharts: React.FC = () => {
  const {
    financeVouchers,
    factoryExpenses,
    prcOrders,
    qcRecords,
    processLogs,
    capaRecords,
    configMasters,
    machineDowntime,
    setDestination,
  } = useErp();

  const oeeRows = useMemo(
    () => computeMachineOee(configMasters, machineDowntime, processLogs),
    [configMasters, machineDowntime, processLogs]
  );

  const analytics = useMemo(
    () =>
      buildMdAnalytics(
        financeVouchers,
        factoryExpenses,
        prcOrders,
        qcRecords,
        processLogs,
        capaRecords,
        oeeRows
      ),
    [financeVouchers, factoryExpenses, prcOrders, qcRecords, processLogs, capaRecords, oeeRows]
  );

  const maxBarValue = useMemo(
    () =>
      Math.max(
        1,
        ...analytics.monthlySeries.map((m) => Math.max(m.revenueInr, m.expenseAndPurchaseInr))
      ),
    [analytics.monthlySeries]
  );

  const maxRej = Math.max(1, ...analytics.topRejections.map((r) => r.value));
  const maxStage = Math.max(1, ...analytics.stageLoads.map((s) => s.value));

  return (
    <div className="space-y-4">
      {/* MD Executive 4-KPI Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
        <KpiCard
          title="Gross Margin %"
          value={`${analytics.grossMarginPct.toFixed(1)}%`}
          subtitle={`Revenue ${formatInrCompact(analytics.totalRevenueInr)}`}
          icon={<TrendingUp className="w-4 h-4" />}
          onClick={() => setDestination('ACCOUNTS_BILLING')}
        />
        <KpiCard
          title="Export Revenue (INR)"
          value={formatInrCompact(analytics.exportRevenueInr)}
          subtitle="USD / EUR / GBP LUT & IGST"
          icon={<Globe2 className="w-4 h-4" />}
          onClick={() => setDestination('ACCOUNTS_BILLING')}
        />
        <KpiCard
          title="Avg Machine OEE %"
          value={`${analytics.avgOeePct.toFixed(1)}%`}
          subtitle={`${oeeRows.length} shop-floor machines tracked`}
          icon={<Activity className="w-4 h-4" />}
          onClick={() => setDestination('MAINTENANCE')}
        />
        <KpiCard
          title="Open CAPA 8D Cases"
          value={analytics.openCapaCount}
          subtitle="Customer RMA & ISO 9001"
          icon={<AlertOctagon className="w-4 h-4" />}
          onClick={() => setDestination('QUALITY_NDT')}
        />
      </div>

      {/* Charts Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        {/* 6-Month Revenue vs Purchase & Expense SVG Grouped Bar Chart */}
        <div className="lg:col-span-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
                MD Executive Analytics: 6-Month Revenue vs Purchase &amp; Expenses
              </h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Live Sales + Export Invoices compared against Purchase Bills &amp; Factory Expenses (INR)
              </p>
            </div>
            <div className="flex items-center gap-3 text-[11px] font-medium text-[var(--gvpl-text-sec)]">
              <span className="inline-flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-[#0052CC]" />
                Revenue ({formatInrCompact(analytics.totalRevenueInr)})
              </span>
              <span className="inline-flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-[#D97706]" />
                Cost ({formatInrCompact(analytics.totalPurchaseInr + analytics.totalExpensesInr)})
              </span>
            </div>
          </div>

          <div className="w-full overflow-x-auto">
            <svg viewBox="0 0 600 205" className="w-full h-52 min-w-[420px]">
              {[0, 1, 2, 3].map((idx) => {
                const y = 16 + idx * 48;
                return (
                  <line
                    key={idx}
                    x1="12"
                    x2="588"
                    y1={y}
                    y2={y}
                    stroke="currentColor"
                    strokeOpacity="0.12"
                    strokeWidth="1"
                  />
                );
              })}

              {analytics.monthlySeries.map((bar, idx) => {
                const groupW = 560 / Math.max(1, analytics.monthlySeries.length);
                const cx = 20 + idx * groupW + groupW / 2;
                const barW = 24;
                const revH = bar.revenueInr > 0 ? Math.max(2, (bar.revenueInr / maxBarValue) * 144) : 0;
                const costH = bar.expenseAndPurchaseInr > 0 ? Math.max(2, (bar.expenseAndPurchaseInr / maxBarValue) * 144) : 0;
                return (
                  <g key={bar.monthLabel}>
                    {revH > 0 && (
                      <rect
                        x={cx - barW - 3}
                        y={160 - revH}
                        width={barW}
                        height={revH}
                        rx="4"
                        fill="#0052CC"
                      >
                        <title>{`${bar.monthLabel} Revenue: ${formatInrCompact(bar.revenueInr)}`}</title>
                      </rect>
                    )}
                    {costH > 0 && (
                      <rect
                        x={cx + 3}
                        y={160 - costH}
                        width={barW}
                        height={costH}
                        rx="4"
                        fill="#D97706"
                      >
                        <title>{`${bar.monthLabel} Purchase + Expense: ${formatInrCompact(bar.expenseAndPurchaseInr)}`}</title>
                      </rect>
                    )}
                    <text
                      x={cx}
                      y={178}
                      textAnchor="middle"
                      fontSize="11"
                      fontWeight="600"
                      fill="currentColor"
                      opacity="0.75"
                    >
                      {bar.monthLabel}
                    </text>
                    <text
                      x={cx}
                      y={194}
                      textAnchor="middle"
                      fontSize="9.5"
                      fontWeight="600"
                      fill="#0052CC"
                    >
                      {formatInrCompact(bar.revenueInr)}
                    </text>
                  </g>
                );
              })}
            </svg>
          </div>
        </div>

        {/* Top Rejection Reasons + Active Stage WIP Load */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-4">
          <div className="space-y-2">
            <h4 className="text-xs font-bold uppercase tracking-wide text-rose-600">
              Top Rejection Reasons
            </h4>
            {analytics.topRejections.length === 0 ? (
              <div className="text-xs text-[var(--gvpl-text-meta)] py-2">
                No rejections logged in current financial year.
              </div>
            ) : (
              <div className="space-y-2">
                {analytics.topRejections.map((rej) => (
                  <div key={rej.label} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <span className="truncate font-medium text-[var(--gvpl-text)]">{rej.label}</span>
                      <span className="font-mono font-bold text-rose-600 ml-2">{rej.value} NOS</span>
                    </div>
                    <div className="h-2 rounded-full bg-[var(--gvpl-header)] overflow-hidden">
                      <div
                        className="h-full rounded-full bg-rose-500"
                        style={{ width: `${Math.max(4, (rej.value / maxRej) * 100)}%` }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="border-t border-[var(--gvpl-border)] pt-3 space-y-2">
            <h4 className="text-xs font-bold uppercase tracking-wide text-[var(--gvpl-accent)]">
              Active Stage WIP Load
            </h4>
            {analytics.stageLoads.length === 0 ? (
              <div className="text-xs text-[var(--gvpl-text-meta)] py-2">
                No active PRC WIP backlog on shop-floor stages.
              </div>
            ) : (
              <div className="space-y-2">
                {analytics.stageLoads.map((st) => (
                  <div key={st.label} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <span className="truncate font-medium text-[var(--gvpl-text)]">{st.label}</span>
                      <span className="font-mono font-bold text-[var(--gvpl-accent)] ml-2">
                        {st.value} NOS
                      </span>
                    </div>
                    <div className="h-2 rounded-full bg-[var(--gvpl-header)] overflow-hidden">
                      <div
                        className="h-full rounded-full bg-[var(--gvpl-accent)]"
                        style={{ width: `${Math.max(4, (st.value / maxStage) * 100)}%` }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
