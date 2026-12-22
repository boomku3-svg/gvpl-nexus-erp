import {
  GVPL_BRAND_PRINT_CSS,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
  openBrandedPrintPopup,
} from './gvplPrintBrand';
import type { GeneratedReportResult, ReportFilterState } from './reportEngine';
import type { CompanyInfo } from '../types/erp';

function esc(v: string | number | undefined | null): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function buildParetoSvgHtml(result: GeneratedReportResult): string {
  const bars = result.paretoBars || [];
  if (!bars.length) return '';
  const maxQty = Math.max(1, ...bars.map((b) => b.qty));
  const rowH = 22;
  const height = bars.length * rowH + 26;
  const svgRows = bars
    .map((b, i) => {
      const y = 16 + i * rowH;
      const barW = Math.max(4, Math.round((b.qty / maxQty) * 320));
      const fill = b.vital ? '#b91c1c' : '#2563eb';
      const label = b.reason.length > 28 ? `${b.reason.slice(0, 26)}..` : b.reason;
      return `
        <text x="4" y="${y + 13}" font-size="9.5" fill="#1e293b" font-family="sans-serif">${esc(label)}</text>
        <rect x="195" y="${y + 3}" width="${barW}" height="12" rx="2" fill="${fill}" />
        <text x="${202 + barW}" y="${y + 13}" font-size="9" font-weight="700" fill="#0f172a" font-family="monospace">${b.qty.toFixed(0)} (${b.pct.toFixed(1)}% | Cum ${b.cumPct.toFixed(1)}%)</text>
      `;
    })
    .join('');
  return `
    <div style="border:1px solid #cbd5e1;border-radius:4px;padding:8px 10px;margin-bottom:10px;background:#f8fafc;">
      <div style="font-size:10px;font-weight:700;text-transform:uppercase;color:#334155;margin-bottom:4px;">Pareto 80/20 Visual Breakdown (Red = Vital Few <= 80%)</div>
      <svg width="100%" viewBox="0 0 680 ${height}" xmlns="http://www.w3.org/2000/svg">${svgRows}</svg>
    </div>
  `;
}

export function openOfficialReportPrint(
  result: GeneratedReportResult,
  filters: ReportFilterState,
  company: CompanyInfo | null,
  fyLabel: string
): boolean {
  const today = new Date().toLocaleDateString('en-GB').replace(/\//g, '-');
  const activeFilters: string[] = [
    `Scope: ${filters.scopeByFy && fyLabel ? `Active FY (${fyLabel})` : 'All Financial Years'}`,
  ];
  if (filters.dateFrom || filters.dateTo) {
    activeFilters.push(`Period: ${filters.dateFrom || 'Start'} to ${filters.dateTo || 'Today'}`);
  }
  if (filters.statusFilter) activeFilters.push(`Status: ${filters.statusFilter}`);
  if (filters.itemName) activeFilters.push(`Item: ${filters.itemName}`);
  if (filters.partyName) activeFilters.push(`Party: ${filters.partyName}`);
  if (filters.machineName) activeFilters.push(`Machine: ${filters.machineName}`);
  if (filters.operatorName) activeFilters.push(`Operator: ${filters.operatorName}`);
  if (filters.processName) activeFilters.push(`Process: ${filters.processName}`);
  if (filters.reasonName) activeFilters.push(`Reason: ${filters.reasonName}`);
  if (filters.bomMode && result.reportKey === 'rpt:store:bill_of_material') {
    activeFilters.push(`Cost Basis: ${filters.bomMode === 'ACTUAL_BOM' ? 'Actual BOM (Latest Purchase)' : 'Old Master Price'}`);
  }
  if (result.reportKey === 'rpt:quality:supplier_rating_summary') {
    activeFilters.push(`Scope: ${filters.ratingScope}`);
  }

  const landscape = result.columns.length >= 8;
  const kpiCardsHtml = result.summaryMetrics
    .map(
      (m) => `
      <div style="flex:1;min-width:120px;border:1px solid #cbd5e1;background:#f8fafc;border-radius:4px;padding:6px 8px;">
        <div style="font-size:9px;text-transform:uppercase;color:#475569;font-weight:700;">${esc(m.label)}</div>
        <div style="font-size:13px;font-weight:800;color:#0f172a;margin-top:2px;font-variant-numeric:tabular-nums;">${esc(m.value)}</div>
        ${m.sub ? `<div style="font-size:8.5px;color:#64748b;margin-top:1px;">${esc(m.sub)}</div>` : ''}
      </div>`
    )
    .join('');

  const bomBannerHtml = result.bomHeaderInfo
    ? `<div style="border:1px solid #1e293b;background:#f1f5f9;padding:6px 10px;margin-bottom:8px;font-size:10px;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px;">
        <div><strong>Finish Good:</strong> ${esc(result.bomHeaderInfo.finishGood)} &nbsp;|&nbsp; <strong>BOM Groups:</strong> ${esc(result.bomHeaderInfo.groupNames)}</div>
        <div><strong>Unit Weight:</strong> ${result.bomHeaderInfo.totalWeightKg.toFixed(2)} Kg &nbsp;|&nbsp; <strong>BOM Cost:</strong> INR ${result.bomHeaderInfo.totalUnitCost.toFixed(2)}</div>
      </div>`
    : '';

  const ths = result.columns
    .map((c) => `<th class="${c.align === 'right' ? 'r' : ''}">${esc(c.label)}</th>`)
    .join('');

  const trs = result.rows.length
    ? result.rows
        .map((r) => {
          const tds = result.columns
            .map((c) => {
              const val = r.cells[c.key] ?? '-';
              const cls = [c.align === 'right' ? 'r' : '', c.mono ? 'mono' : ''].filter(Boolean).join(' ');
              return `<td class="${cls}">${esc(val)}</td>`;
            })
            .join('');
          return `<tr>${tds}</tr>`;
        })
        .join('')
    : `<tr><td colspan="${Math.max(1, result.columns.length)}" class="c" style="padding:18px;color:#64748b;">No records match the selected filters.</td></tr>`;

  const html = `<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8" />
  <title>${esc(result.title)} — GVPL</title>
  <style>
    @page { size: A4 ${landscape ? 'landscape' : 'portrait'}; margin: 9mm; }
    * { box-sizing: border-box; }
    body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Arial, sans-serif; color: #0f172a; font-size: 10px; margin: 0; padding: 6px; background: #fff; }
    ${GVPL_BRAND_PRINT_CSS}
    .sheet { border: 1.5px solid #1e293b; position: relative; background: #fff; }
    .docbar { display:flex; justify-content:space-between; align-items:center; padding:6px 10px; background:#f1f5f9; border-bottom:1.5px solid #1e293b; }
    .doctitle { font-size:13px; font-weight:800; color:#0f172a; text-transform:uppercase; letter-spacing:0.35px; }
    .docsub { font-size:9.5px; color:#475569; margin-top:1px; }
    .meta { text-align:right; font-size:9.5px; color:#1e293b; font-variant-numeric:tabular-nums; }
    .body-pad { padding: 9px 10px; position: relative; z-index: 1; }
    .kpi-row { display:flex; gap:8px; margin-bottom:9px; flex-wrap:wrap; }
    .filter-bar { font-size:9.5px; color:#334155; background:#f8fafc; border:1px dashed #94a3b8; padding:4px 8px; margin-bottom:8px; border-radius:3px; }
    table { width:100%; border-collapse:collapse; font-variant-numeric:tabular-nums; }
    th, td { border:1px solid #475569; padding:4px 5px; font-size:9.2px; text-align:left; vertical-align:top; }
    th { background:#e2e8f0; color:#0f172a; font-weight:700; text-transform:uppercase; font-size:8.6px; }
    tr:nth-child(even) td { background:#f8fafc; }
    .r { text-align:right; }
    .c { text-align:center; }
    .mono { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; }
    .sign-row { display:flex; justify-content:space-between; margin-top:18px; padding-top:8px; border-top:1px solid #cbd5e1; font-size:9.5px; color:#334155; }
  </style>
</head>
<body>
  <div class="sheet">
    ${gvplWatermarkHtml()}
    <div class="gvpl-content-above">
      ${gvplLetterheadHtml()}
      <div class="docbar">
        <div>
          <div class="doctitle">${esc(result.title)}</div>
          <div class="docsub">${esc(result.subtitle)}</div>
        </div>
        <div class="meta">
          <div><strong>FY:</strong> ${esc(fyLabel)} &nbsp;|&nbsp; <strong>Printed:</strong> ${esc(today)}</div>
          <div><strong>Records:</strong> ${result.rows.length} &nbsp;|&nbsp; <strong>Company:</strong> ${esc(company?.companyName || 'Ghanshyam Valves Pvt. Ltd.')}</div>
        </div>
      </div>
      <div class="body-pad">
        ${activeFilters.length ? `<div class="filter-bar"><strong>Applied Filters:</strong> ${esc(activeFilters.join('  •  '))}</div>` : ''}
        <div class="kpi-row">${kpiCardsHtml}</div>
        ${bomBannerHtml}
        ${result.reportKey === 'rpt:quality:pareto_analysis_report' ? buildParetoSvgHtml(result) : ''}
        <table>
          <thead><tr>${ths}</tr></thead>
          <tbody>${trs}</tbody>
        </table>
        <div class="sign-row">
          <div>Generated by GVPL Nexus ERP Report Hub</div>
          <div>Prepared By: ___________________ &nbsp;&nbsp;&nbsp;&nbsp; Verified / HOD Sign: ___________________</div>
        </div>
      </div>
    </div>
  </div>
</body>
</html>`;

  return openBrandedPrintPopup(html, `${result.title} — GVPL`);
}
