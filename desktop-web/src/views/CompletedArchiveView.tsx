import React, { useMemo, useState } from 'react';
import {
  Archive,
  ChevronDown,
  ChevronUp,
  Printer,
  RotateCcw,
  Search,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { buildAllSalesOrderDossiers, type SalesOrder360Dossier } from '../lib/orderTracking360Engine';
import { fmtInr } from '../lib/phase4Engines';
import { SalesOrder360DossierBody, WeightedOrderProgressBar } from '../components/SalesOrder360Drawer';
import { Field, KpiCard, StatusBadge } from '../components/UiPrimitives';
import { useDebouncedValue } from '../lib/useDebouncedValue';
import { PHASE2_PERF_DEFAULTS } from '../lib/phase2PerfCache';

function escapeHtml(raw: string): string {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function openSalesOrder360PrintDossier(dossier: SalesOrder360Dossier, companyName: string): void {
  const { order, breakdown, profitability } = dossier;
  const lineRows = dossier.lines
    .map(
      (ln) => `<tr>
        <td>${escapeHtml(ln.soLineKey)}</td>
        <td>${escapeHtml(ln.line.itemName)}</td>
        <td style="text-align:right">${ln.orderQty} ${escapeHtml(ln.line.uom || 'PCS')}</td>
        <td>${escapeHtml(ln.serials.join(', ') || '-')}</td>
        <td style="text-align:right">${ln.breakdown.weightedPct}%</td>
      </tr>`
    )
    .join('');

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>360 Dossier - ${escapeHtml(order.docNo)}</title>
<style>
  body { font-family: Arial, sans-serif; color: #0f172a; margin: 24px; font-size: 12px; }
  h1 { font-size: 18px; margin: 0 0 4px 0; }
  .meta { color: #475569; margin-bottom: 16px; }
  .grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; margin-bottom: 16px; }
  .box { border: 1px solid #cbd5e1; border-radius: 6px; padding: 8px; }
  .lbl { font-size: 10px; text-transform: uppercase; color: #64748b; font-weight: 700; }
  .val { font-size: 14px; font-weight: 700; margin-top: 2px; }
  table { width: 100%; border-collapse: collapse; margin-top: 10px; margin-bottom: 16px; }
  th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; vertical-align: top; }
  th { background: #f1f5f9; font-size: 11px; }
  h2 { font-size: 13px; margin: 14px 0 6px 0; border-bottom: 1px solid #cbd5e1; padding-bottom: 3px; }
  @page { size: A4; margin: 12mm; }
  table, .grid, .box { break-inside: avoid; page-break-inside: avoid; }
  @media print { body { margin: 0; } }
</style>
</head>
<body>
  <h1>${escapeHtml(companyName || 'GHANSHYAM VALVES PVT. LTD.')} — 360 Completed Order Dossier</h1>
  <div class="meta">SO #: <b>${escapeHtml(order.docNo)}</b> &bull; Customer: <b>${escapeHtml(order.customerName)}</b> &bull; Date: ${escapeHtml(order.docDate)} &bull; Delivery: ${escapeHtml(order.deliveryDate || '-')} &bull; Status: <b>${escapeHtml(order.status)}</b></div>
  <div class="grid">
    <div class="box"><div class="lbl">Completion</div><div class="val">${breakdown.weightedPct}%</div></div>
    <div class="box"><div class="lbl">Order / Invoiced</div><div class="val">INR ${fmtInr(profitability.soValue)} / ${fmtInr(profitability.invoicedValue)}</div></div>
    <div class="box"><div class="lbl">Est. Cost (RM + OS)</div><div class="val">INR ${fmtInr(profitability.totalEstimatedCost)}</div></div>
    <div class="box"><div class="lbl">Gross Margin</div><div class="val">INR ${fmtInr(profitability.grossMargin)} (${profitability.marginPct}%)</div></div>
  </div>
  <h2>Order Lines &amp; Valve Serials</h2>
  <table>
    <thead><tr><th>Line Key</th><th>Item</th><th style="text-align:right">Qty</th><th>Valve Serials</th><th style="text-align:right">Progress</th></tr></thead>
    <tbody>${lineRows || '<tr><td colspan="5">No lines</td></tr>'}</tbody>
  </table>
  <h2>End-to-End Traceability Chain</h2>
  <table>
    <thead><tr><th>Stage</th><th>Count</th><th>References</th></tr></thead>
    <tbody>
      <tr><td>RM Issues</td><td>${dossier.linkedRmIssues.length}</td><td>${escapeHtml(dossier.linkedRmIssues.map((x) => x.docNo).join(', ') || '-')}</td></tr>
      <tr><td>PRCs</td><td>${dossier.linkedPrcs.length}</td><td>${escapeHtml(dossier.linkedPrcs.map((x) => x.prcNo).join(', ') || '-')}</td></tr>
      <tr><td>Outsource / V2V Challans</td><td>${dossier.linkedChallans.length}</td><td>${escapeHtml(dossier.linkedChallans.map((x) => `${x.challanNo} (${x.vendorName})`).join(', ') || '-')}</td></tr>
      <tr><td>QC / Hydro Reports</td><td>${dossier.linkedQcs.length}</td><td>${escapeHtml(dossier.linkedQcs.map((x) => `${x.reportNo} (${x.result})`).join(', ') || '-')}</td></tr>
      <tr><td>Packing &amp; Dispatch</td><td>${dossier.linkedPacking.length} / ${dossier.linkedDispatches.length}</td><td>${escapeHtml(dossier.linkedDispatches.map((x) => x.dispatchNo).join(', ') || '-')}</td></tr>
      <tr><td>Invoices</td><td>${dossier.linkedInvoices.length}</td><td>${escapeHtml(dossier.linkedInvoices.map((x) => x.voucherNo).join(', ') || '-')}</td></tr>
      <tr><td>Heat Numbers</td><td>${dossier.heatNumbers.length}</td><td>${escapeHtml(dossier.heatNumbers.join(', ') || '-')}</td></tr>
      <tr><td>Vendors</td><td>${dossier.vendorNames.length}</td><td>${escapeHtml(dossier.vendorNames.join(', ') || '-')}</td></tr>
    </tbody>
  </table>
</body>
</html>`;

  const w = window.open('', '_blank', 'width=960,height=720');
  if (!w) return;
  w.document.open();
  w.document.write(html);
  w.document.close();
  setTimeout(() => {
    try {
      w.focus();
      w.print();
    } catch {
      // Ignore popup print restrictions
    }
  }, 250);
}

export const CompletedArchiveView: React.FC = () => {
  const {
    companyInfo,
    allSalesDocs,
    allStoreTxns,
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    allValveSerials,
    allDispatchRecords,
    allFinanceVouchers,
  } = useErp();

  const [onlyCompleted, setOnlyCompleted] = useState(true);
  const [onlyArchived30d, setOnlyArchived30d] = useState(false);
  const [soQuery, setSoQuery] = useState('');
  const [customerQuery, setCustomerQuery] = useState('');
  const [serialQuery, setSerialQuery] = useState('');
  const [heatQuery, setHeatQuery] = useState('');
  const [itemQuery, setItemQuery] = useState('');
  const [vendorQuery, setVendorQuery] = useState('');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [visibleCount, setVisibleCount] = useState<number>(PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE);

  const dSoQuery = useDebouncedValue(soQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);
  const dCustomerQuery = useDebouncedValue(customerQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);
  const dSerialQuery = useDebouncedValue(serialQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);
  const dHeatQuery = useDebouncedValue(heatQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);
  const dItemQuery = useDebouncedValue(itemQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);
  const dVendorQuery = useDebouncedValue(vendorQuery, PHASE2_PERF_DEFAULTS.SEARCH_DEBOUNCE_MS);

  const allDossiers = useMemo(
    () =>
      buildAllSalesOrderDossiers({
        salesDocs: allSalesDocs,
        storeTxns: allStoreTxns,
        prcs: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        valveSerials: allValveSerials,
        dispatches: allDispatchRecords,
        financeVouchers: allFinanceVouchers,
        onlyCompleted,
      }),
    [
      allSalesDocs,
      allStoreTxns,
      allPrcOrders,
      allOutsourceChallans,
      allQcRecords,
      allValveSerials,
      allDispatchRecords,
      allFinanceVouchers,
      onlyCompleted,
    ]
  );

  const filtered = useMemo(() => {
    const qSo = dSoQuery.trim().toLowerCase();
    const qCust = dCustomerQuery.trim().toLowerCase();
    const qSerial = dSerialQuery.trim().toLowerCase();
    const qHeat = dHeatQuery.trim().toLowerCase();
    const qItem = dItemQuery.trim().toLowerCase();
    const qVendor = dVendorQuery.trim().toLowerCase();
    return allDossiers
      .filter((d) => {
        if (onlyArchived30d && !d.archiveStatus.isArchived) return false;
        if (qSo && !String(d.order.docNo || '').toLowerCase().includes(qSo)) return false;
        if (qCust && !String(d.order.customerName || '').toLowerCase().includes(qCust)) return false;
        if (qSerial) {
          const hit =
            d.linkedSerials.some((s) => String(s.serialNo || '').toLowerCase().includes(qSerial)) ||
            d.lines.some((l) => l.serials.some((s) => String(s || '').toLowerCase().includes(qSerial)));
          if (!hit) return false;
        }
        if (qHeat && !d.heatNumbers.some((h) => String(h || '').toLowerCase().includes(qHeat))) return false;
        if (qItem && !d.lines.some((l) => String(l.line.itemName || '').toLowerCase().includes(qItem))) return false;
        if (qVendor && !d.vendorNames.some((v) => String(v || '').toLowerCase().includes(qVendor))) return false;
        const dt = String(d.order.docDate || '').slice(0, 10);
        if (dateFrom && dt && dt < dateFrom) return false;
        if (dateTo && dt && dt > dateTo) return false;
        return true;
      })
      .sort((a, b) => String(b.order.docDate || '').localeCompare(String(a.order.docDate || '')));
  }, [allDossiers, onlyArchived30d, dSoQuery, dCustomerQuery, dSerialQuery, dHeatQuery, dItemQuery, dVendorQuery, dateFrom, dateTo]);

  const kpis = useMemo(() => {
    const count = filtered.length;
    const deliveredQty = filtered.reduce((acc, d) => acc + d.totalDispatchedQty, 0);
    const totalVal = filtered.reduce((acc, d) => acc + (d.profitability.invoicedValue || d.profitability.soValue), 0);
    const totalMargin = filtered.reduce((acc, d) => acc + d.profitability.grossMargin, 0);
    const totalSoVal = filtered.reduce((acc, d) => acc + d.profitability.soValue, 0);
    const avgMarginPct = totalSoVal > 0 ? Math.round((totalMargin / totalSoVal) * 1000) / 10 : 0;
    return { count, deliveredQty, totalVal, avgMarginPct };
  }, [filtered]);

  const resetFilters = () => {
    setSoQuery('');
    setCustomerQuery('');
    setSerialQuery('');
    setHeatQuery('');
    setItemQuery('');
    setVendorQuery('');
    setDateFrom('');
    setDateTo('');
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-lg bg-blue-600/10 text-blue-600 flex items-center justify-center">
            <Archive className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-lg font-bold text-[var(--gvpl-text)]">360 Completed Orders &amp; Process Archive</h1>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              End-to-end audit dossier: SO, RM Issue, PRC, Outsource/V2V, QC/Hydro, Packing, Dispatch, Invoice &amp; Margin
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <label className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] rounded-lg px-3 py-2 cursor-pointer">
            <input
              type="checkbox"
              checked={onlyCompleted}
              onChange={(e) => {
                setOnlyCompleted(e.target.checked);
                if (!e.target.checked) setOnlyArchived30d(false);
              }}
              data-testid="archive_completed_only_toggle"
            />
            <span>Completed Only</span>
          </label>
          <label className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] rounded-lg px-3 py-2 cursor-pointer">
            <input
              type="checkbox"
              checked={onlyArchived30d}
              onChange={(e) => {
                setOnlyArchived30d(e.target.checked);
                if (e.target.checked) setOnlyCompleted(true);
              }}
              data-testid="archive_30d_only_toggle"
            />
            <span>Archived (30d+ Post-Dispatch)</span>
          </label>
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]"
          >
            <RotateCcw className="w-3.5 h-3.5" /> Reset Filters
          </button>
        </div>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <KpiCard title="Archived Orders" value={String(kpis.count)} subtitle={onlyCompleted ? 'Completed orders' : 'All orders'} icon={<Archive className="w-4 h-4" />} />
        <KpiCard title="Delivered Qty" value={String(Math.round(kpis.deliveredQty * 100) / 100)} subtitle="Dispatched units" icon={<Archive className="w-4 h-4" />} />
        <KpiCard title="Order / Invoiced Value" value={`INR ${fmtInr(kpis.totalVal)}`} subtitle="Total commercial value" icon={<Archive className="w-4 h-4" />} />
        <KpiCard title="Avg Gross Margin" value={`${kpis.avgMarginPct}%`} subtitle="Estimated RM + outsource" icon={<Archive className="w-4 h-4" />} />
      </div>

      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
        <div className="flex items-center gap-1.5 text-xs font-bold text-[var(--gvpl-text)]">
          <Search className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> Multi-Dimensional Traceability Search
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
          <Field label="SO #" value={soQuery} onChange={setSoQuery} placeholder="e.g. SO/26-27/001" mono />
          <Field label="Customer" value={customerQuery} onChange={setCustomerQuery} placeholder="Customer name..." />
          <Field label="Valve Sr. No." value={serialQuery} onChange={setSerialQuery} placeholder="e.g. G26-0001" mono />
          <Field label="Heat No." value={heatQuery} onChange={setHeatQuery} placeholder="Foundry / raw heat no..." mono />
          <Field label="Item Name" value={itemQuery} onChange={setItemQuery} placeholder="Valve / part name..." />
          <Field label="Vendor" value={vendorQuery} onChange={setVendorQuery} placeholder="Outsource vendor..." />
          <Field label="From Date" value={dateFrom} onChange={setDateFrom} type="date" />
          <Field label="To Date" value={dateTo} onChange={setDateTo} type="date" />
        </div>
      </div>

      {filtered.length === 0 ? (
        <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-10 text-center space-y-2">
          <Archive className="w-8 h-8 mx-auto text-[var(--gvpl-text-meta)]" />
          <div className="text-sm font-bold text-[var(--gvpl-text)]">No matching archived orders found</div>
          <div className="text-xs text-[var(--gvpl-text-sec)]">
            {onlyCompleted
              ? 'Uncheck "Completed Only" to inspect open and in-progress 360 order dossiers.'
              : 'Adjust your search filters to view orders.'}
          </div>
        </div>
      ) : (
        <div className="space-y-3">
          {filtered.slice(0, visibleCount).map((dossier) => {
            const isOpen = expandedId === dossier.order.id;
            const { order, breakdown, profitability } = dossier;
            return (
              <div
                key={order.id}
                data-testid={`archive_order_${order.docNo}`}
                className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden"
              >
                <div className="p-4 flex flex-wrap items-center justify-between gap-3">
                  <div className="min-w-[200px] space-y-1">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="font-mono text-sm font-bold text-[var(--gvpl-accent)]">{order.docNo}</span>
                      <StatusBadge label={dossier.isFullyCompleted ? 'COMPLETED' : order.status} />
                      {dossier.archiveStatus.isArchived ? (
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold border border-slate-300 bg-slate-100 text-slate-700 dark:border-slate-600 dark:bg-slate-800 dark:text-slate-200">
                          ARCHIVED ({dossier.archiveStatus.daysSinceLastDispatch}d post-dispatch)
                        </span>
                      ) : dossier.isFullyCompleted && dossier.archiveStatus.daysUntilArchive !== null ? (
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold border border-blue-200 bg-blue-50 text-blue-700 dark:border-blue-800 dark:bg-blue-950/60 dark:text-blue-200">
                          Auto-archives in {dossier.archiveStatus.daysUntilArchive}d
                        </span>
                      ) : null}
                      <span className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{order.docDate}</span>
                    </div>
                    <div className="text-sm font-semibold text-[var(--gvpl-text)]">{order.customerName}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                      Qty: {dossier.totalOrderQty} • Dispatched: {dossier.totalDispatchedQty} • PRCs: {dossier.linkedPrcs.length} • Challans: {dossier.linkedChallans.length} • Serials: {dossier.linkedSerials.length}
                    </div>
                  </div>
                  <div className="w-48">
                    <WeightedOrderProgressBar
                      pct={breakdown.weightedPct}
                      bottleneckLabel={dossier.bottleneckLabel}
                      bottleneckTone={dossier.bottleneckTone}
                      compact
                    />
                  </div>
                  <div className="text-right min-w-[140px]">
                    <div className="text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)]">SO Value / Margin</div>
                    <div className="font-mono text-xs font-bold text-[var(--gvpl-text)]">INR {fmtInr(profitability.soValue)}</div>
                    <div
                      className={`font-mono text-[11px] font-semibold ${
                        profitability.grossMargin >= 0 ? 'text-emerald-600 dark:text-emerald-400' : 'text-rose-600 dark:text-rose-400'
                      }`}
                    >
                      Margin: {profitability.marginPct}% (INR {fmtInr(profitability.grossMargin)})
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      data-testid={`archive_print_${order.docNo}`}
                      onClick={() => openSalesOrder360PrintDossier(dossier, companyInfo?.companyName || 'GHANSHYAM VALVES PVT. LTD.')}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-semibold hover:bg-blue-700"
                    >
                      <Printer className="w-3.5 h-3.5" /> Print A4
                    </button>
                    <button
                      type="button"
                      data-testid={`archive_expand_${order.docNo}`}
                      onClick={() => setExpandedId(isOpen ? null : order.id)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-xs font-semibold text-[var(--gvpl-text)]"
                    >
                      {isOpen ? (
                        <>
                          <ChevronUp className="w-3.5 h-3.5" /> Hide 360
                        </>
                      ) : (
                        <>
                          <ChevronDown className="w-3.5 h-3.5" /> Expand 360
                        </>
                      )}
                    </button>
                  </div>
                </div>
                {isOpen && (
                  <div className="border-t border-[var(--gvpl-border)] p-4 bg-[var(--gvpl-bg)]">
                    <SalesOrder360DossierBody dossier={dossier} />
                  </div>
                )}
              </div>
            );
          })}
          {filtered.length > visibleCount && (
            <div className="flex items-center justify-center gap-3 pt-2">
              <span className="text-xs text-[var(--gvpl-text-sec)]">
                Showing {visibleCount} of {filtered.length} order(s)
              </span>
              <button
                type="button"
                data-testid="archive_load_more_btn"
                onClick={() => setVisibleCount((prev) => prev + PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE)}
                className="px-4 py-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
              >
                Load {PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE} More
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
