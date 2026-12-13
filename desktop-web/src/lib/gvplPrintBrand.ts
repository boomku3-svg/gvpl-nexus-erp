import letterheadDataUri from '../assets/brand/gvpl_letterhead.png?inline';
import watermarkDataUri from '../assets/brand/gvpl_watermark.png?inline';
import logoIconDataUri from '../assets/brand/gvpl_logo.png?inline';
import type {
  CompanyInfo,
  DispatchRecord,
  OutsourceChallanRecord,
  PrcRecord,
  QcRecord,
} from '../types/erp';

export const GVPL_LETTERHEAD_DATA_URI: string = letterheadDataUri;
export const GVPL_WATERMARK_DATA_URI: string = watermarkDataUri;
export const GVPL_LOGO_ICON_DATA_URI: string = logoIconDataUri;

export const GVPL_BRAND_PRINT_CSS = `
  .gvpl-letterhead-wrap {
    width: 100%;
    background: #FFFFFF;
    padding: 4px 6px 2px 6px;
    border-bottom: 1.5px solid #1e293b;
  }
  .gvpl-letterhead-img {
    width: 100%;
    height: auto;
    display: block;
    object-fit: contain;
  }
  .gvpl-wm-layer {
    position: absolute;
    inset: 0;
    display: flex;
    align-items: center;
    justify-content: center;
    pointer-events: none;
    z-index: 0;
    overflow: hidden;
  }
  .gvpl-wm-img {
    width: 68%;
    max-width: 440px;
    height: auto;
    opacity: 0.085;
    transform: rotate(-22deg);
    object-fit: contain;
    user-select: none;
  }
  .gvpl-content-above {
    position: relative;
    z-index: 1;
  }
`;

export function gvplLetterheadHtml(): string {
  return `<div class="gvpl-letterhead-wrap"><img class="gvpl-letterhead-img" src="${GVPL_LETTERHEAD_DATA_URI}" alt="Ghanshyam Valves Pvt. Ltd. Letterhead" /></div>`;
}

export function gvplWatermarkHtml(): string {
  return `<div class="gvpl-wm-layer"><img class="gvpl-wm-img" src="${GVPL_WATERMARK_DATA_URI}" alt="" /></div>`;
}

function esc(v: string | number | undefined | null): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function openBrandedPrintPopup(html: string, title: string): boolean {
  const w = window.open('', '_blank', 'width=940,height=980,noopener=no');
  if (!w) {
    const iframe = document.createElement('iframe');
    iframe.style.position = 'fixed';
    iframe.style.right = '0';
    iframe.style.bottom = '0';
    iframe.style.width = '0';
    iframe.style.height = '0';
    iframe.style.border = '0';
    document.body.appendChild(iframe);
    const doc = iframe.contentWindow?.document;
    if (!doc) return false;
    doc.open();
    doc.write(html);
    doc.close();
    setTimeout(() => {
      iframe.contentWindow?.focus();
      iframe.contentWindow?.print();
      setTimeout(() => {
        if (iframe.parentNode) iframe.parentNode.removeChild(iframe);
      }, 1500);
    }, 320);
    return true;
  }
  w.document.open();
  w.document.write(html);
  w.document.title = title;
  w.document.close();
  w.focus();
  setTimeout(() => {
    try {
      w.print();
    } catch {
      // User can click Print button
    }
  }, 320);
  return true;
}

function wrapStandardA4Sheet(
  title: string,
  docTitle: string,
  docNo: string,
  docDate: string,
  company: CompanyInfo | null,
  bodyHtml: string
): string {
  const coName = company?.companyName || 'Ghanshyam Valves Private Limited';
  return `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>${esc(title)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 11px; margin: 0; background: #fff; }
  .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; overflow: hidden; }
  ${GVPL_BRAND_PRINT_CSS}
  .title-bar { display: flex; justify-content: space-between; align-items: center; background: #f1f5f9; border-bottom: 1.5px solid #1e293b; padding: 6px 12px; font-weight: 700; }
  .doc-title { font-size: 13px; letter-spacing: 0.5px; text-transform: uppercase; color: #0f172a; }
  .body-area { position: relative; flex: 1; padding: 10px 12px; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 10px; background: transparent; }
  th, td { border: 1px solid #475569; padding: 5.5px 7px; text-align: left; vertical-align: top; }
  th { background: rgba(241, 245, 249, 0.88); font-weight: 700; font-size: 10px; color: #0f172a; }
  .r { text-align: right; } .c { text-align: center; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
  .pass { color: #15803d; font-weight: 800; } .fail { color: #b91c1c; font-weight: 800; }
  .sign-grid { display: grid; grid-template-columns: 1fr 1fr 1fr; border-top: 1.5px solid #1e293b; }
  .sign-cell { padding: 38px 10px 10px; text-align: center; font-weight: 700; font-size: 10px; }
  .sign-cell + .sign-cell { border-left: 1px solid #94a3b8; }
  .ftr { display: flex; justify-content: space-between; padding: 5px 12px; background: #f8fafc; border-top: 1px solid #94a3b8; font-size: 9.5px; color: #475569; }
</style>
</head>
<body>
  <div class="sheet">
    ${gvplLetterheadHtml()}
    <div class="title-bar">
      <div class="doc-title">${esc(docTitle)}</div>
      <div class="mono">Doc No: <strong>${esc(docNo)}</strong> &nbsp;|&nbsp; Date: ${esc(docDate)}</div>
    </div>
    <div class="body-area">
      ${gvplWatermarkHtml()}
      <div class="gvpl-content-above">
        ${bodyHtml}
      </div>
    </div>
    <div class="sign-grid">
      <div class="sign-cell">Prepared By</div>
      <div class="sign-cell">QA / QC Verified By</div>
      <div class="sign-cell">For, ${esc(coName)}</div>
    </div>
    <div class="ftr">
      <span>${esc(docTitle)} : <strong class="mono">${esc(docNo)}</strong></span>
      <span>Page No. 1/1</span>
    </div>
  </div>
</body>
</html>`;
}

export function openOfficialPrcPrint(prc: PrcRecord, company: CompanyInfo | null): void {
  const route =
    prc.valveCategory === 'CAST'
      ? ['Foundry / Casting', 'Shot Blasting', 'CNC Machining', 'Drilling & Tapping', 'Lapping & Assembly', 'Hydro Testing', 'Painting & Marking', 'Final QC & Packing']
      : ['Cutting', 'Forging', 'Heat Treatment', 'CNC Machining', 'Drilling & Tapping', 'Assembly', 'Hydro Testing', 'Final QC & Packing'];
  const stageRows = route
    .map(
      (s, i) => `<tr>
        <td class="c">${i + 1}</td>
        <td class="${s.toLowerCase() === (prc.currentStage || '').toLowerCase() ? 'b' : ''}">${esc(s)}${s.toLowerCase() === (prc.currentStage || '').toLowerCase() ? ' (ACTIVE)' : ''}</td>
        <td></td><td></td><td></td><td></td>
      </tr>`
    )
    .join('');

  const body = `
    <table>
      <tr><th>Customer</th><td class="b">${esc(prc.customerName || 'SELF')}</td><th>SO / Cust PO</th><td class="mono">${esc(prc.soNo || '-')} / ${esc(prc.custPoNo || '-')}</td></tr>
      <tr><th>Product / Valve</th><td colspan="3" class="b">${esc(prc.productName)}</td></tr>
      <tr><th>Valve Route</th><td>${esc(prc.valveCategory)} (${esc(prc.mfgRoute)})</td><th>Batch / Heat No.</th><td class="mono">${esc(prc.batchNo || '-')} / ${esc(prc.heatNo || '-')}</td></tr>
      <tr><th>Order Qty</th><td class="r mono b">${Number(prc.qty || 0).toFixed(2)}</td><th>Target Date</th><td class="mono">${esc(prc.targetDate || '-')}</td></tr>
      <tr><th>Current Stage</th><td class="b">${esc(prc.currentStage)}</td><th>Status</th><td class="b">${esc(prc.status)}</td></tr>
      <tr><th>Instructions</th><td colspan="3">${esc(prc.instruction || 'Standard GVPL API 598 / ASME B16.34 workmanship')}</td></tr>
    </table>
    <table>
      <thead><tr><th style="width:36px;">#</th><th>Process Stage</th><th>Operator</th><th>Accept Qty</th><th>Rej Qty</th><th>QC Sign</th></tr></thead>
      <tbody>${stageRows}</tbody>
    </table>
  `;
  const html = wrapStandardA4Sheet(`PRC ${prc.prcNo}`, 'Process Route Card (PRC)', prc.prcNo, prc.prcDate, company, body);
  openBrandedPrintPopup(html, `PRC ${prc.prcNo}`);
}

export function openOfficialQcCertPrint(qc: QcRecord, company: CompanyInfo | null): void {
  const cls = qc.result === 'PASS' ? 'pass' : 'fail';
  const body = `
    <table>
      <tr><th>Customer</th><td class="b">${esc(qc.customerName || '-')}</td><th>PRC / Batch No.</th><td class="mono">${esc(qc.prcNo)} / ${esc(qc.batchNo || '-')}</td></tr>
      <tr><th>Product Description</th><td colspan="3" class="b">${esc(qc.productName)}</td></tr>
      <tr><th>Heat No.</th><td class="mono">${esc(qc.heatNo || '-')}</td><th>Applicable Standard</th><td>${esc(qc.standardSpec || 'API 598 / ASME B16.34')}</td></tr>
      <tr><th>Test Category</th><td>${esc(qc.testCategory)}</td><th>Test Method</th><td>${esc(qc.testMethod)}</td></tr>
    </table>
    <table>
      <thead><tr><th>Hydro Shell (Bar)</th><th>Hydro Seat (Bar)</th><th>Pneumatic Seat (Bar)</th><th>Hold Time (Sec)</th><th>Result</th></tr></thead>
      <tbody>
        <tr>
          <td class="r mono">${Number(qc.shellPressureBar || 0).toFixed(2)}</td>
          <td class="r mono">${Number(qc.seatPressureBar || 0).toFixed(2)}</td>
          <td class="r mono">${Number(qc.pneumaticPressureBar || 0).toFixed(2)}</td>
          <td class="r mono">${qc.holdTimeSec || 60}</td>
          <td class="c ${cls}">${esc(qc.result)}</td>
        </tr>
      </tbody>
    </table>
    <table>
      <thead><tr><th>Inspected Qty</th><th>Accepted Qty</th><th>Rejected Qty</th><th>Inspector</th></tr></thead>
      <tbody>
        <tr>
          <td class="r mono">${Number(qc.inspectedQty || 0).toFixed(2)}</td>
          <td class="r mono pass">${Number(qc.acceptedQty || 0).toFixed(2)}</td>
          <td class="r mono fail">${Number(qc.rejectedQty || 0).toFixed(2)}</td>
          <td>${esc(qc.inspectorName || '-')}</td>
        </tr>
        <tr><th>Remarks</th><td colspan="3">${esc(qc.remarks || '-')}</td></tr>
      </tbody>
    </table>
  `;
  const html = wrapStandardA4Sheet(`QC ${qc.reportNo}`, 'Valve Inspection & Test Certificate', qc.reportNo, qc.inspectionDate, company, body);
  openBrandedPrintPopup(html, `QC ${qc.reportNo}`);
}

export function openOfficialOutsourceChallanPrint(vc: OutsourceChallanRecord, company: CompanyInfo | null): void {
  const body = `
    <table>
      <tr><th>Jobwork Vendor</th><td class="b">${esc(vc.vendorName)}</td><th>PRC / Batch</th><td class="mono">${esc(vc.prcNo)} / ${esc(vc.batchNo || '-')}</td></tr>
      <tr><th>Process</th><td class="b">${esc(vc.processName)}</td><th>Transport / Vehicle</th><td>${esc(vc.transportName || '-')} / ${esc(vc.vehicleNo || '-')}</td></tr>
    </table>
    <table>
      <thead><tr><th>Item</th><th>Challan Qty</th><th>OK Qty</th><th>Rej Qty</th><th>Pending</th><th>Mat. Weight (kg)</th><th>Mat. Value (INR)</th></tr></thead>
      <tbody>
        <tr>
          <td class="b">${esc(vc.productName)}</td>
          <td class="r mono">${Number(vc.challanQty || 0).toFixed(2)}</td>
          <td class="r mono">${Number(vc.okQty || 0).toFixed(2)}</td>
          <td class="r mono">${Number(vc.rejQty || 0).toFixed(2)}</td>
          <td class="r mono b">${Number(vc.pendingQty || 0).toFixed(2)}</td>
          <td class="r mono">${Number(vc.materialWeight || 0).toFixed(2)}</td>
          <td class="r mono">${Number(vc.materialValue || 0).toFixed(2)}</td>
        </tr>
      </tbody>
    </table>
    <table><tr><th>Remarks</th><td>${esc(vc.remark || '-')}</td></tr></table>
  `;
  const html = wrapStandardA4Sheet(`Outsource ${vc.challanNo}`, 'Jobwork Outsource Challan', vc.challanNo, vc.challanDate, company, body);
  openBrandedPrintPopup(html, `Outsource ${vc.challanNo}`);
}

export function openOfficialDispatchPrint(dsp: DispatchRecord, company: CompanyInfo | null): void {
  const body = `
    <table>
      <tr><th>Customer</th><td class="b">${esc(dsp.customerName)}</td><th>Invoice / SO</th><td class="mono">${esc(dsp.invoiceNo || '-')} / ${esc(dsp.soNo || '-')}</td></tr>
      <tr><th>PRC Reference</th><td class="mono">${esc(dsp.prcNo || '-')}</td><th>Packing Material</th><td>${esc(dsp.packingMaterial || '-')}</td></tr>
      <tr><th>Transport</th><td>${esc(dsp.transportName || '-')}</td><th>Vehicle / LR No.</th><td class="mono">${esc(dsp.vehicleNo || '-')} / ${esc(dsp.lrNo || '-')}</td></tr>
    </table>
    <table>
      <thead><tr><th>Total Boxes</th><th>Total Valve Qty</th><th>Net Weight (kg)</th><th>Gross Weight (kg)</th><th>Status</th></tr></thead>
      <tbody>
        <tr>
          <td class="r mono b">${dsp.boxCount}</td>
          <td class="r mono b">${Number(dsp.totalQty || 0).toFixed(2)}</td>
          <td class="r mono">${Number(dsp.netWeightKg || 0).toFixed(2)}</td>
          <td class="r mono">${Number(dsp.grossWeightKg || 0).toFixed(2)}</td>
          <td class="c b">${esc(dsp.status)}</td>
        </tr>
      </tbody>
    </table>
    <table>
      <tr><th>Box-Wise Packing Breakdown</th></tr>
      <tr><td style="white-space:pre-line;">${esc(dsp.boxDetailsText || 'Standard box-wise packing verified.')}</td></tr>
      <tr><td><strong>Remarks:</strong> ${esc(dsp.remark || '-')}</td></tr>
    </table>
  `;
  const html = wrapStandardA4Sheet(`Dispatch ${dsp.dispatchNo}`, 'Packing List & Dispatch Gate Pass', dsp.dispatchNo, dsp.dispatchDate, company, body);
  openBrandedPrintPopup(html, `Dispatch ${dsp.dispatchNo}`);
}
