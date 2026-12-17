import type { CompanyInfo, ItemRecord } from '../types/erp';
import type { ItemWorkbenchData } from './itemWorkbench';
import {
  GVPL_BRAND_PRINT_CSS,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
  openBrandedPrintPopup,
} from './gvplPrintBrand';
import { buildSignatureAndSealHtml } from './phase3Engines';

function esc(v: string | number | undefined | null): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function todayDmy(): string {
  const d = new Date();
  return `${String(d.getDate()).padStart(2, '0')}-${String(d.getMonth() + 1).padStart(2, '0')}-${d.getFullYear()}`;
}

function wrapWorkbenchA4(
  title: string,
  docTitle: string,
  docNo: string,
  company: CompanyInfo | null,
  bodyHtml: string
): string {
  return `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>${esc(title)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; color: #0f172a; font-size: 11px; margin: 0; background: #fff; }
  .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; overflow: hidden; }
  ${GVPL_BRAND_PRINT_CSS}
  .title-bar { display: flex; justify-content: space-between; align-items: center; background: #f1f5f9; border-bottom: 1.5px solid #1e293b; padding: 7px 12px; font-weight: 700; }
  .doc-title { font-size: 13px; letter-spacing: 0.4px; text-transform: uppercase; }
  .body-area { position: relative; flex: 1; padding: 10px 12px; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 10px; }
  th, td { border: 1px solid #475569; padding: 5px 7px; text-align: left; vertical-align: top; }
  th { background: rgba(241, 245, 249, 0.92); font-weight: 700; font-size: 10px; }
  .r { text-align: right; } .c { text-align: center; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
  .sign-grid { display: grid; grid-template-columns: 1fr 1fr 1fr; border-top: 1.5px solid #1e293b; }
  .sign-cell { padding: 36px 10px 10px; text-align: center; font-weight: 700; font-size: 10px; }
  .sign-cell + .sign-cell { border-left: 1px solid #94a3b8; }
  .ftr { display: flex; justify-content: space-between; padding: 5px 12px; background: #f8fafc; border-top: 1px solid #94a3b8; font-size: 9.5px; color: #475569; }
</style>
</head>
<body>
  <div class="sheet">
    ${gvplLetterheadHtml()}
    <div class="title-bar">
      <div class="doc-title">${esc(docTitle)}</div>
      <div class="mono">Ref: <strong>${esc(docNo)}</strong> &nbsp;|&nbsp; Date: ${todayDmy()}</div>
    </div>
    <div class="body-area">
      ${gvplWatermarkHtml()}
      <div class="gvpl-content-above">${bodyHtml}</div>
    </div>
    <div class="sign-grid">
      <div class="sign-cell">Prepared By (Engineering)</div>
      <div class="sign-cell">Verified By (QA / QC Head)</div>
      <div class="sign-cell" style="padding:8px 10px;">${buildSignatureAndSealHtml(company, 'For,')}</div>
    </div>
    <div class="ftr">
      <span>${esc(docTitle)} : <strong class="mono">${esc(docNo)}</strong></span>
      <span>GVPL Nexus Technical Document</span>
    </div>
  </div>
</body>
</html>`;
}

export function openInspectionParameterPdf(
  item: ItemRecord,
  drawingNo: string,
  drawingRev: string,
  workbench: ItemWorkbenchData,
  company: CompanyInfo | null
): boolean {
  const rows = workbench.inspectionParams.length
    ? workbench.inspectionParams
        .map(
          (p, i) => `<tr>
            <td class="c">${i + 1}</td>
            <td class="b">${esc(p.paramName)}</td>
            <td class="mono">${esc(p.specification)}</td>
            <td class="mono">${esc(p.tolerance || '-')}</td>
            <td>${esc(p.checkMethod || '-')}</td>
            <td class="c">${esc(p.sampleFreq || '100%')}</td>
            <td>${esc(p.stageName || '-')}</td>
            <td>${esc(p.remark || '-')}</td>
          </tr>`
        )
        .join('')
    : `<tr><td colspan="8" class="c">No inspection parameters configured yet.</td></tr>`;

  const body = `
    <table>
      <tr><th>Item Code</th><td class="mono b">${esc(item.itemCode || '-')}</td><th>Drawing No. / Rev</th><td class="mono b">${esc(drawingNo || '-')} (${esc(drawingRev || 'Rev 00')})</td></tr>
      <tr><th>Item Description</th><td colspan="3" class="b">${esc(item.itemName)}</td></tr>
      <tr><th>Category / Grade</th><td>${esc(item.category || '-')} / ${esc(item.materialGrade || '-')}</td><th>UOM / Wt</th><td class="mono">${esc(item.uom)} / ${Number(item.weightKg || 0).toFixed(3)} kg</td></tr>
    </table>
    <table>
      <thead>
        <tr>
          <th style="width:28px;">Sr.</th>
          <th>Inspection Parameter / Characteristic</th>
          <th>Nominal Spec</th>
          <th>Tolerance / Acceptance</th>
          <th>Check Method / Gauge</th>
          <th>Sample Freq.</th>
          <th>Process Stage</th>
          <th>Remark</th>
        </tr>
      </thead>
      <tbody>${rows}</tbody>
    </table>
  `;
  const docNo = `CP-${item.itemCode || item.itemName.slice(0, 12)}`;
  return openBrandedPrintPopup(
    wrapWorkbenchA4(`Inspection Control Plan — ${item.itemName}`, 'Item Inspection Control Plan', docNo, company, body),
    `Inspection Parameter PDF — ${item.itemName}`
  );
}

export function openBomDetailsPdf(
  item: ItemRecord,
  drawingNo: string,
  drawingRev: string,
  workbench: ItemWorkbenchData,
  company: CompanyInfo | null
): boolean {
  const matRows = workbench.bomMaterials.length
    ? workbench.bomMaterials
        .map(
          (m, i) => `<tr>
            <td class="c">${i + 1}</td>
            <td class="mono">${esc(m.partCode || '-')}</td>
            <td class="b">${esc(m.componentName)}</td>
            <td class="r mono">${Number(m.requiredQty || 0).toFixed(3)} ${esc(m.uom)}</td>
            <td class="r mono">${Number(m.unitCost || 0).toFixed(2)}</td>
            <td class="r mono b">${(Number(m.requiredQty || 0) * Number(m.unitCost || 0)).toFixed(2)}</td>
            <td>${esc(m.requiredInProcess || '-')}</td>
            <td>${esc(m.alternativeOf || '-')}</td>
          </tr>`
        )
        .join('')
    : `<tr><td colspan="8" class="c">No material BOM rows configured yet.</td></tr>`;

  const procRows = workbench.processDetails.length
    ? workbench.processDetails
        .map(
          (p, i) => `<tr>
            <td class="c">${i + 1}</td>
            <td class="mono">${esc(p.processNo)}</td>
            <td class="b">${esc(p.processName)}</td>
            <td class="r mono">${Number(p.cycleTimeSec || 0)} s</td>
            <td class="r mono">${Number(p.finishWeightKg || 0).toFixed(3)} kg</td>
            <td class="r mono">${Number(p.processCost || 0).toFixed(2)}</td>
            <td class="mono">${esc(p.wpsNo || '-')}</td>
          </tr>`
        )
        .join('')
    : '';

  const totalMatCost = workbench.bomMaterials.reduce((s, m) => s + (Number(m.requiredQty) || 0) * (Number(m.unitCost) || 0), 0);
  const totalProcCost = workbench.processDetails.reduce((s, p) => s + (Number(p.processCost) || 0), 0);

  const body = `
    <table>
      <tr><th>Item Code</th><td class="mono b">${esc(item.itemCode || '-')}</td><th>Drawing No. / Rev</th><td class="mono b">${esc(drawingNo || '-')} (${esc(drawingRev || 'Rev 00')})</td></tr>
      <tr><th>Product / Assembly</th><td colspan="3" class="b">${esc(item.itemName)}</td></tr>
      <tr><th>Material Cost</th><td class="mono r">INR ${totalMatCost.toFixed(2)}</td><th>Process + Total Est. Cost</th><td class="mono r b">INR ${totalProcCost.toFixed(2)} / Total INR ${(totalMatCost + totalProcCost).toFixed(2)}</td></tr>
    </table>
    <table>
      <thead>
        <tr>
          <th style="width:28px;">Sr.</th>
          <th>Part Code</th>
          <th>Component / Raw Material</th>
          <th class="r">Req. Qty</th>
          <th class="r">Unit Rate</th>
          <th class="r">Line Cost</th>
          <th>Required In Process</th>
          <th>Alternative Of</th>
        </tr>
      </thead>
      <tbody>${matRows}</tbody>
    </table>
    ${
      procRows
        ? `<table>
             <thead>
               <tr>
                 <th style="width:28px;">#</th>
                 <th>Proc No</th>
                 <th>Process Routing Stage</th>
                 <th class="r">Cycle Time</th>
                 <th class="r">Finish Wt</th>
                 <th class="r">Proc Cost</th>
                 <th>WPS No.</th>
               </tr>
             </thead>
             <tbody>${procRows}</tbody>
           </table>`
        : ''
    }
  `;
  const docNo = `BOM-${item.itemCode || item.itemName.slice(0, 12)}`;
  return openBrandedPrintPopup(
    wrapWorkbenchA4(`BOM Details — ${item.itemName}`, 'Bill of Materials & Process Sheet', docNo, company, body),
    `BOM Details PDF — ${item.itemName}`
  );
}
