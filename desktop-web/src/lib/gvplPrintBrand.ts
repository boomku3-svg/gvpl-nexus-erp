import letterheadDataUri from '../assets/brand/gvpl_letterhead.png?inline';
import watermarkDataUri from '../assets/brand/gvpl_watermark.png?inline';
import logoIconDataUri from '../assets/brand/gvpl_logo.png?inline';
import type {
  CompanyInfo,
  DispatchRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PartyRecord,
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

export function openOfficialOutsourceChallanPrint(
  vc: OutsourceChallanRecord,
  company: CompanyInfo | null,
  vendorParty?: PartyRecord | null,
  itemMatch?: ItemRecord | null
): void {
  const coName = company?.companyName || 'Ghanshyam Valves Private Limited';
  const coAddr =
    company?.address ||
    'Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.';
  const coPhone = company?.phone || '9327907910';
  const coGstin = company?.gstin || '24AAKCG2599R1ZP';

  const vName = vendorParty?.companyName || vc.vendorName || '-';
  const vAddr = vendorParty?.address
    ? `${vendorParty.address}${vendorParty.city ? `, ${vendorParty.city}` : ''}${vendorParty.pincode ? ` - ${vendorParty.pincode}` : ''}`
    : '-';
  const vPhone = vendorParty?.mobile || vendorParty?.whatsapp || '-';
  const vGstin = vendorParty?.gstin || '-';

  const hsn = vc.hsnCode || itemMatch?.hsnCode || '73261990';
  const grade = vc.materialGrade || itemMatch?.materialGrade || 'ASTM A 105';
  const descGoods = vc.descriptionOfGoods || (vc.processName.toLowerCase().includes('forg') ? 'Forged Artical' : 'Valve Component');
  const nos = Number(vc.challanQty || 0);
  const kgs = Number(vc.materialWeight || 0) > 0 && Number(vc.materialWeight || 0) < 25 ? 0 : Number(vc.materialWeight || 0);
  const matVal = Number(vc.materialValue || 0);
  const pricePerNos = Number(vc.rate || 0);
  const amountPerNos = nos * pricePerNos;

  const renderCopy = (copyLabel: 'ORIGINAL' | 'DUPLICATE', pageNum: string) => `
    <div class="jw-page">
      ${gvplLetterheadHtml()}
      <div class="copy-tag">${copyLabel}</div>
      <table class="jw-table">
        <tr>
          <td style="width:52%;text-align:center;vertical-align:middle;" rowspan="3">
            <div class="jw-title">Job Work Challan</div>
            <div class="jw-sub">
              Challan for movement of inputs or partially processed goods under GST<br/>
              section 143 From one factory to another factory for further<br/>
              processing/operation.
            </div>
          </td>
          <td style="width:22%;font-weight:700;">Challan No.</td>
          <td style="width:26%;font-weight:700;text-align:center;background:#CBD5E1;" class="mono">${esc(vc.challanNo)}</td>
        </tr>
        <tr>
          <td style="font-weight:700;">Challan Date</td>
          <td style="font-weight:700;text-align:center;background:#CBD5E1;" class="mono">${esc(vc.challanDate)}</td>
        </tr>
        <tr>
          <td style="font-weight:700;">Expected Delivery Date</td>
          <td style="text-align:center;" class="mono">${esc(vc.deliveryDate || '')}</td>
        </tr>
      </table>

      <table class="jw-table" style="margin-top:6px;">
        <tr>
          <th style="width:50%;text-align:left;">Ship From</th>
          <th style="width:50%;text-align:left;">Ship To</th>
        </tr>
        <tr>
          <td style="font-weight:700;">${esc(coName)}</td>
          <td style="font-weight:700;">${esc(vName)}</td>
        </tr>
        <tr>
          <td style="min-height:40px;">${esc(coAddr)}</td>
          <td style="min-height:40px;">${esc(vAddr)}</td>
        </tr>
        <tr>
          <td><strong>Contact No :</strong> ${esc(coPhone)}</td>
          <td><strong>Contact No :</strong> ${esc(vPhone)}</td>
        </tr>
        <tr>
          <td><strong>GSTIN :</strong> <span class="mono">${esc(coGstin)}</span></td>
          <td><strong>GSTIN :</strong> <span class="mono">${esc(vGstin)}</span></td>
        </tr>
      </table>

      <div class="jw-items-wrap">
        ${gvplWatermarkHtml()}
        <table class="jw-table gvpl-content-above" style="margin-top:8px;">
          <thead>
            <tr>
              <th style="width:5%;">No.</th>
              <th style="width:36%;">Item Description</th>
              <th style="width:11%;">HSN Code</th>
              <th style="width:8%;">Nos.</th>
              <th style="width:8%;">Kgs.</th>
              <th style="width:11%;">Material Value</th>
              <th style="width:10%;">Price<br/>(As Per NOS)</th>
              <th style="width:11%;">Amount<br/>(As Per NOS)</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td class="c" style="vertical-align:middle;">1</td>
              <td style="line-height:1.55;">
                <div class="b">${esc(vc.productName)}</div>
                <div><strong>Process :</strong> ${esc(vc.processName)}</div>
                <div><strong>PRC No. :</strong> <span class="mono">${esc(vc.prcNo)}</span></div>
                <div><strong>Batch No. :</strong> <span class="mono">${esc(vc.batchNo || '-')}</span></div>
                <div><strong>Material Grade :</strong> ${esc(grade)}</div>
              </td>
              <td class="c mono" style="vertical-align:middle;">${esc(hsn)}</td>
              <td class="r mono" style="vertical-align:middle;">${nos}</td>
              <td class="r mono" style="vertical-align:middle;">${kgs}</td>
              <td class="r mono" style="vertical-align:middle;">${matVal}</td>
              <td class="r mono" style="vertical-align:middle;">${pricePerNos}</td>
              <td class="r mono" style="vertical-align:middle;">${amountPerNos}</td>
            </tr>
            <tr>
              <td colspan="3" class="r b">Total</td>
              <td class="r b mono">${nos}</td>
              <td class="r b mono">${kgs}</td>
              <td colspan="2"></td>
              <td class="r b mono">${amountPerNos.toFixed(2)}</td>
            </tr>
            <tr>
              <td colspan="8"><strong>Description Of Goods :</strong> ${esc(descGoods)}</td>
            </tr>
            <tr>
              <td colspan="8"><strong>Notes :</strong> ${esc(vc.remark || '')}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <table class="jw-table" style="margin-top:8px;">
        <thead>
          <tr>
            <th colspan="4" style="background:#CBD5E1;text-align:center;font-size:10.5px;">PART - II - TO BE FILLED BY JOBWORKER</th>
          </tr>
          <tr>
            <th style="width:20%;">Date &amp; Time Of Dispatch</th>
            <th style="width:19%;">Quantity Of Dispatch</th>
            <th style="width:20%;">Nature of Process Done</th>
            <th style="width:41%;">Quantity of waste material returned to the parent factory</th>
          </tr>
        </thead>
        <tbody>
          <tr style="height:120px;">
            <td></td>
            <td></td>
            <td class="c b" style="vertical-align:top;padding-top:8px;">${esc(vc.processName)}</td>
            <td style="vertical-align:top;padding-top:8px;line-height:1.7;">
              <div><strong>Net wt. before Process :</strong> ${Number(vc.netWeightBefore || 0)}</div>
              <div><strong>Scrap Wt. :</strong> ${Number(vc.scrapWeight || 0) > 0 ? Number(vc.scrapWeight) : ''}</div>
              <div><strong>Total scrap :</strong> ${Number(vc.scrapWeight || 0) > 0 ? Number(vc.scrapWeight) : ''}</div>
              <div><strong>Process Lost :</strong> ${Number(vc.processLost || 0)}</div>
              <div><strong>Net wt. after Process :</strong> ${Number(vc.netWeightAfter || 0)}</div>
            </td>
          </tr>
        </tbody>
      </table>

      <div class="jw-sign-wrap">
        <div class="jw-for">For, ${esc(coName)}</div>
        <div class="jw-sign-row">
          <div style="text-align:left;min-width:170px;">
            <div><strong>Transporter :</strong> ${esc(vc.transportName || '')}</div>
            <div><strong>Vehicle No :</strong> ${esc(vc.vehicleNo || '')}</div>
          </div>
          <div class="c"><strong>Jobwork By</strong></div>
          <div class="c"><div>GVPL</div><strong>Prepared By</strong></div>
          <div class="c"><strong>Authorised By</strong></div>
        </div>
        <div class="jw-footer">
          <span>Challan No. &amp; Date : ${esc(vc.challanNo)} [${esc(vc.challanDate)}]</span>
          <span>Page No. ${pageNum}</span>
        </div>
      </div>
    </div>
  `;

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>Job Work Challan ${esc(vc.challanNo)}</title>
<style>
  @page { size: A4 portrait; margin: 8mm; }
  * { box-sizing: border-box; }
  body { font-family: 'Segoe UI', Arial, Helvetica, sans-serif; font-size: 10.5px; color: #111827; margin: 0; padding: 12px; background: #F1F5F9; }
  .toolbar { max-width: 820px; margin: 0 auto 10px auto; display: flex; justify-content: flex-end; gap: 8px; }
  .toolbar button { padding: 7px 14px; border-radius: 6px; border: 1px solid #0B57A4; background: #0B57A4; color: #fff; font-weight: 600; cursor: pointer; font-size: 12px; }
  .jw-page { max-width: 820px; margin: 0 auto 16px auto; background: #FFFFFF; padding: 12px 14px; border: 1px solid #CBD5E1; page-break-after: always; }
  .jw-page:last-of-type { page-break-after: auto; }
  .copy-tag { text-align: right; font-weight: 800; font-size: 11px; letter-spacing: 0.6px; padding: 5px 2px 3px 2px; }
  .jw-title { font-size: 19px; font-weight: 800; color: #0F172A; margin-bottom: 4px; }
  .jw-sub { font-size: 9.8px; color: #1E293B; line-height: 1.35; }
  .jw-items-wrap { position: relative; overflow: hidden; }
  .jw-table { width: 100%; border-collapse: collapse; }
  .jw-table th, .jw-table td { border: 1px solid #1E293B; padding: 4.5px 6px; vertical-align: top; }
  .jw-table th { background: rgba(203, 213, 225, 0.72); font-weight: 700; font-size: 10px; text-align: center; }
  .c { text-align: center; } .r { text-align: right; } .b { font-weight: 700; } .mono { font-variant-numeric: tabular-nums; }
  .jw-sign-wrap { margin-top: 38px; border-top: 1px solid #1E293B; padding-top: 6px; }
  .jw-for { text-align: right; font-weight: 700; font-size: 10.5px; margin-bottom: 36px; padding-right: 12px; }
  .jw-sign-row { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; font-size: 10.5px; }
  .jw-footer { display: flex; justify-content: space-between; border-top: 1px solid #1E293B; margin-top: 8px; padding-top: 4px; font-size: 9.5px; color: #1E293B; }
  ${GVPL_BRAND_PRINT_CSS}
  @media print {
    body { background: #FFFFFF; padding: 0; }
    .toolbar { display: none; }
    .jw-page { max-width: 100%; border: none; margin: 0; padding: 0; }
  }
</style>
</head>
<body>
  <div class="toolbar">
    <button onclick="window.print()">Print Job Work Challan (Original + Duplicate)</button>
    <button style="background:#fff;color:#0F172A;border-color:#94A3B8;" onclick="window.close()">Close</button>
  </div>
  ${renderCopy('ORIGINAL', '1/2')}
  ${renderCopy('DUPLICATE', '2/2')}
</body>
</html>`;

  openBrandedPrintPopup(html, `Job Work Challan ${vc.challanNo}`);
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
