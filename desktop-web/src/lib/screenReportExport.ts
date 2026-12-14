import { exportToCsv, todayIsoDate } from './csv';
import {
  GVPL_BRAND_PRINT_CSS,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
  openBrandedPrintPopup,
} from './gvplPrintBrand';
import type { CompanyInfo } from '../types/erp';

export type ReportBlock =
  | { type: 'heading'; level: number; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'bullets'; items: string[] }
  | { type: 'table'; headers: string[]; rows: string[][] };

function isTableSeparatorRow(line: string): boolean {
  const trimmed = line.trim();
  if (!trimmed.includes('|')) return false;
  const cells = splitPipeRow(trimmed);
  return cells.length > 0 && cells.every((c) => /^:?-{2,}:?$/.test(c));
}

function splitPipeRow(line: string): string[] {
  let s = line.trim();
  if (s.startsWith('|')) s = s.slice(1);
  if (s.endsWith('|')) s = s.slice(0, -1);
  return s.split('|').map((c) => c.trim());
}

export function parseReportBlocks(markdownText: string): ReportBlock[] {
  const lines = markdownText.replace(/\r\n/g, '\n').split('\n');
  const blocks: ReportBlock[] = [];
  let i = 0;

  while (i < lines.length) {
    const raw = lines[i];
    const line = raw.trim();

    if (!line) {
      i++;
      continue;
    }

    // Markdown Table detection
    if (line.includes('|') && i + 1 < lines.length && isTableSeparatorRow(lines[i + 1])) {
      const headers = splitPipeRow(line);
      const rows: string[][] = [];
      i += 2;
      while (i < lines.length) {
        const rowLine = lines[i].trim();
        if (!rowLine || !rowLine.includes('|')) break;
        const cells = splitPipeRow(rowLine);
        while (cells.length < headers.length) cells.push('');
        rows.push(cells.slice(0, headers.length));
        i++;
      }
      blocks.push({ type: 'table', headers, rows });
      continue;
    }

    // Headings (# / ## / ### / **Heading:**)
    const headingMatch = line.match(/^(#{1,4})\s+(.+)$/);
    if (headingMatch) {
      blocks.push({
        type: 'heading',
        level: headingMatch[1].length,
        text: headingMatch[2].replace(/\*\*/g, '').trim(),
      });
      i++;
      continue;
    }

    // Bullets (- / * / 1.)
    if (/^([-*•]|\d+\.)\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length) {
        const bLine = lines[i].trim();
        const m = bLine.match(/^([-*•]|\d+\.)\s+(.+)$/);
        if (!m) break;
        items.push(m[2].trim());
        i++;
      }
      blocks.push({ type: 'bullets', items });
      continue;
    }

    // Regular paragraph (group contiguous non-special lines)
    const paraLines: string[] = [line];
    i++;
    while (i < lines.length) {
      const next = lines[i].trim();
      if (
        !next ||
        /^#{1,4}\s+/.test(next) ||
        /^([-*•]|\d+\.)\s+/.test(next) ||
        (next.includes('|') && i + 1 < lines.length && isTableSeparatorRow(lines[i + 1]))
      ) {
        break;
      }
      paraLines.push(next);
      i++;
    }
    blocks.push({ type: 'paragraph', text: paraLines.join(' ') });
  }

  return blocks;
}

export function exportAiReportToCsv(screenTitle: string, rawText: string): number {
  const blocks = parseReportBlocks(rawText);
  const tables = blocks.filter((b): b is Extract<ReportBlock, { type: 'table' }> => b.type === 'table');
  const slug = screenTitle.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_|_$/g, '') || 'screen';
  const fileName = `gvpl_gemini_${slug}_${todayIsoDate()}.csv`;

  if (tables.length === 1) {
    exportToCsv(fileName, tables[0].headers, tables[0].rows);
    return tables[0].rows.length;
  }

  if (tables.length > 1) {
    const maxCols = Math.max(...tables.map((t) => t.headers.length));
    const headers = ['Table', ...Array.from({ length: maxCols }, (_, idx) => `Column ${idx + 1}`)];
    const rows: string[][] = [];
    tables.forEach((tbl, tIdx) => {
      rows.push([`Table ${tIdx + 1}`, ...tbl.headers]);
      tbl.rows.forEach((r) => rows.push([`Table ${tIdx + 1}`, ...r]));
    });
    exportToCsv(fileName, headers, rows);
    return rows.length;
  }

  // Fallback: structured sections & findings rows
  let currentSection = 'Executive Summary';
  const rows: string[][] = [];
  blocks.forEach((blk) => {
    if (blk.type === 'heading') {
      currentSection = blk.text;
    } else if (blk.type === 'bullets') {
      blk.items.forEach((item) => rows.push([currentSection, item.replace(/\*\*/g, '')]));
    } else if (blk.type === 'paragraph') {
      rows.push([currentSection, blk.text.replace(/\*\*/g, '')]);
    }
  });
  if (rows.length === 0) {
    rows.push(['Screen Analysis', rawText.trim()]);
  }
  exportToCsv(fileName, ['Section', 'Finding / Detail'], rows);
  return rows.length;
}

function escHtml(v: string): string {
  return v
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatInlineBold(v: string): string {
  return escHtml(v).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>');
}

export function printAiReportPdf(params: {
  screenTitle: string;
  financialYear: string;
  company: CompanyInfo | null;
  modelUsed: string;
  question?: string;
  rawText: string;
}): boolean {
  const blocks = parseReportBlocks(params.rawText);
  const coName = params.company?.companyName || 'Ghanshyam Valves Private Limited';
  const today = new Date().toLocaleDateString('en-GB').replace(/\//g, '-');
  const timeStr = new Date().toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });

  const renderedBlocks = blocks
    .map((b) => {
      if (b.type === 'heading') {
        return `<h3 class="sec-h">${escHtml(b.text)}</h3>`;
      }
      if (b.type === 'bullets') {
        return `<ul class="sec-ul">${b.items.map((it) => `<li>${formatInlineBold(it)}</li>`).join('')}</ul>`;
      }
      if (b.type === 'table') {
        const ths = b.headers.map((h) => `<th>${escHtml(h)}</th>`).join('');
        const trs = b.rows
          .map((r) => `<tr>${r.map((c) => `<td>${formatInlineBold(c || '-')}</td>`).join('')}</tr>`)
          .join('');
        return `<table><thead><tr>${ths}</tr></thead><tbody>${trs}</tbody></table>`;
      }
      return `<p class="sec-p">${formatInlineBold(b.text)}</p>`;
    })
    .join('\n');

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>GVPL AI Screen Report — ${escHtml(params.screenTitle)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; color: #0f172a; font-size: 11px; margin: 0; background: #fff; }
  .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; overflow: hidden; }
  ${GVPL_BRAND_PRINT_CSS}
  .title-bar { display: flex; justify-content: space-between; align-items: center; background: #eef2f7; border-bottom: 1.5px solid #1e293b; padding: 7px 12px; }
  .doc-title { font-size: 13px; font-weight: 800; text-transform: uppercase; letter-spacing: 0.4px; color: #0f172a; }
  .meta-bar { display: flex; flex-wrap: wrap; gap: 14px; background: #f8fafc; border-bottom: 1px solid #cbd5e1; padding: 6px 12px; font-size: 10px; color: #334155; }
  .body-area { position: relative; flex: 1; padding: 12px 14px; }
  .sec-h { font-size: 11.5px; font-weight: 800; color: #0b57a4; text-transform: uppercase; letter-spacing: 0.3px; margin: 12px 0 5px; border-bottom: 1px solid #cbd5e1; padding-bottom: 2px; }
  .sec-p { margin: 4px 0 8px; line-height: 1.5; }
  .sec-ul { margin: 4px 0 9px 18px; padding: 0; line-height: 1.5; }
  .sec-ul li { margin-bottom: 3px; }
  table { width: 100%; border-collapse: collapse; margin: 8px 0 12px; }
  th, td { border: 1px solid #475569; padding: 5px 7px; text-align: left; vertical-align: top; font-size: 10.2px; }
  th { background: rgba(241, 245, 249, 0.92); font-weight: 700; color: #0f172a; }
  .q-box { background: #eff6ff; border: 1px solid #bfdbfe; border-radius: 4px; padding: 6px 9px; margin-bottom: 10px; font-size: 10.5px; }
  .ftr { display: flex; justify-content: space-between; padding: 6px 12px; background: #f8fafc; border-top: 1px solid #94a3b8; font-size: 9.5px; color: #475569; }
</style>
</head>
<body>
  <div class="sheet">
    ${gvplLetterheadHtml()}
    <div class="title-bar">
      <div class="doc-title">AI Screen Analysis &amp; Operational Report</div>
      <div style="font-family:monospace;font-size:10px;">FY ${escHtml(params.financialYear)} &nbsp;|&nbsp; ${today} ${timeStr}</div>
    </div>
    <div class="meta-bar">
      <div><strong>Active Screen:</strong> ${escHtml(params.screenTitle)}</div>
      <div><strong>Model:</strong> ${escHtml(params.modelUsed || 'Gemini AI')}</div>
      <div><strong>Organization:</strong> ${escHtml(coName)}</div>
    </div>
    <div class="body-area">
      ${gvplWatermarkHtml()}
      <div class="gvpl-content-above">
        ${params.question ? `<div class="q-box"><strong>Prompt / Query:</strong> ${escHtml(params.question)}</div>` : ''}
        ${renderedBlocks}
      </div>
    </div>
    <div class="ftr">
      <span>Generated by GVPL Nexus ERP Screen Copilot (${escHtml(params.screenTitle)})</span>
      <span>Grounded strictly in live workspace state</span>
    </div>
  </div>
</body>
</html>`;

  return openBrandedPrintPopup(html, `GVPL Screen Report — ${params.screenTitle}`);
}
