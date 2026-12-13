import type { CompanyInfo, PartyRecord, StoreTxnRecord } from '../types/erp';
import { encodeStoreQrPayload, parseStoreLineItems } from '../data/storeCatalog';
import { generateQrSvg } from './qrSvg';
import {
  GVPL_BRAND_PRINT_CSS,
  GVPL_WATERMARK_DATA_URI,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
} from './gvplPrintBrand';

function esc(v: string | number | undefined | null): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function openPrintPopup(html: string, title: string): void {
  const w = window.open('', '_blank', 'width=940,height=780');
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
    if (doc) {
      doc.open();
      doc.write(html);
      doc.close();
      setTimeout(() => {
        iframe.contentWindow?.focus();
        iframe.contentWindow?.print();
        setTimeout(() => document.body.removeChild(iframe), 1200);
      }, 320);
    }
    return;
  }
  w.document.open();
  w.document.write(html);
  w.document.title = title;
  w.document.close();
  w.focus();
  setTimeout(() => w.print(), 320);
}

/**
 * Official GVPL Gate Receipt Note (GRN) A4 PDF Print — exact match to GRN-8.pdf
 */
export function openOfficialGvplGrnPrint(
  grn: StoreTxnRecord,
  companyInfo: CompanyInfo | null,
  parties: PartyRecord[]
): void {
  const coName = companyInfo?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED';
  const coGstin = companyInfo?.gstin || '24AAKCG2599R1ZP';
  const coAddr =
    companyInfo?.address ||
    'Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat-360024';
  const coPhone = companyInfo?.phone || '9327907910';
  const coEmail = companyInfo?.email || 'sales@gevalves.in';

  const supplier = parties.find(
    (p) => p.companyName.trim().toLowerCase() === (grn.partyName || '').trim().toLowerCase()
  );
  const lines = parseStoreLineItems(grn);
  const totalQty = lines.reduce((sum, l) => sum + (Number(l.qty) || 0), 0);

  const rowsHtml = lines
    .map(
      (ln, idx) => `
      <tr>
        <td class="c">${idx + 1}</td>
        <td class="b">${esc(ln.itemName)}</td>
        <td class="c">${esc((ln.itemCategory || grn.itemCategory || 'Raw Material').replace(/_/g, ' '))}</td>
        <td class="c mono">${esc(ln.poNo || grn.poNo || '-')}</td>
        <td class="c">${esc(ln.rack || ln.location || grn.rack || grn.location || '-')}</td>
        <td class="c mono">${esc(ln.heatBatchNo || grn.heatBatchNo || '-')}</td>
        <td class="c mono">${esc(ln.heatBatchNo || grn.heatBatchNo || '-')}</td>
        <td class="r mono">${Number(ln.price || 0).toFixed(2)}</td>
        <td class="r b mono">${Number(ln.qty || 0).toFixed(3)}</td>
      </tr>`
    )
    .join('');

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>Gate Receipt Note - ${esc(grn.docNo)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; color: #111827; margin: 0; font-size: 11px; }
  .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; }
  .watermark { position: absolute; top: 44%; left: 50%; transform: translate(-50%, -50%) rotate(-28deg); font-size: 56px; font-weight: 800; color: rgba(24,76,140,0.06); pointer-events: none; white-space: nowrap; }
  .hdr { display: flex; align-items: center; justify-content: space-between; padding: 10px 14px; border-bottom: 1.5px solid #1e293b; }
  .brand { display: flex; align-items: center; gap: 10px; }
  .brand-title { font-size: 17px; font-weight: 800; color: #184C8C; letter-spacing: 0.4px; }
  .brand-sub { font-size: 9.5px; color: #334155; max-width: 390px; line-height: 1.35; margin-top: 2px; }
  .badges { display: flex; gap: 6px; align-items: center; }
  .badge { border: 1px solid #184C8C; border-radius: 4px; padding: 4px 7px; text-align: center; font-size: 8.5px; font-weight: 700; color: #184C8C; line-height: 1.25; }
  .title-bar { display: flex; justify-content: space-between; align-items: center; background: #eff6ff; border-bottom: 1.5px solid #1e293b; padding: 6px 14px; font-weight: 700; }
  .title-bar .doc-title { font-size: 14px; color: #0f172a; text-transform: uppercase; letter-spacing: 0.6px; }
  .meta-grid { display: grid; grid-template-columns: 1.25fr 1fr; border-bottom: 1.5px solid #1e293b; }
  .meta-box { padding: 8px 12px; }
  .meta-box + .meta-box { border-left: 1.5px solid #1e293b; }
  .meta-row { display: flex; justify-content: space-between; margin-bottom: 4px; gap: 8px; }
  .lbl { color: #475569; font-weight: 600; }
  .val { font-weight: 700; color: #0f172a; }
  table { width: 100%; border-collapse: collapse; }
  th { background: #f1f5f9; border-bottom: 1.5px solid #1e293b; border-right: 1px solid #94a3b8; padding: 6px 5px; font-size: 10px; font-weight: 700; text-align: center; }
  td { border-bottom: 1px solid #cbd5e1; border-right: 1px solid #cbd5e1; padding: 6px 5px; font-size: 10.5px; vertical-align: top; }
  th:last-child, td:last-child { border-right: none; }
  .c { text-align: center; } .r { text-align: right; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
  .tot-row td { background: #f8fafc; font-weight: 800; border-top: 1.5px solid #1e293b; border-bottom: 1.5px solid #1e293b; }
  .spacer { flex: 1; }
  .remark-box { padding: 8px 12px; border-top: 1px solid #cbd5e1; font-size: 10.5px; }
  .sign-grid { display: grid; grid-template-columns: 1fr 1fr; border-top: 1.5px solid #1e293b; }
  .sign-cell { padding: 36px 14px 10px; text-align: center; font-weight: 700; font-size: 10.5px; }
  .sign-cell + .sign-cell { border-left: 1px solid #94a3b8; }
  .ftr { display: flex; justify-content: space-between; padding: 5px 12px; background: #f8fafc; border-top: 1px solid #94a3b8; font-size: 9.5px; color: #475569; }
  ${GVPL_BRAND_PRINT_CSS}
</style>
</head>
<body>
  <div class="sheet">
    ${gvplWatermarkHtml()}
    <div class="gvpl-content-above" style="display:flex;flex-direction:column;flex:1;">
    ${gvplLetterheadHtml()}
    <div class="title-bar">
      <div>GSTIN : <span class="mono">${esc(coGstin)}</span></div>
      <div class="doc-title">Gate Receipt Note</div>
      <div>Type : ${esc(grn.grnType || 'Purchase')}</div>
    </div>
    <div class="meta-grid">
      <div class="meta-box">
        <div style="font-size:10px;color:#475569;font-weight:700;margin-bottom:3px;">SUPPLIER / PARTY DETAILS</div>
        <div style="font-size:12.5px;font-weight:800;color:#0f172a;">${esc(grn.partyName || '-')}</div>
        <div style="margin-top:3px;color:#334155;line-height:1.35;">${esc(supplier?.address || '')} ${esc(supplier?.city || '')} ${esc(supplier?.state || '')}</div>
        ${supplier?.gstin ? `<div style="margin-top:4px;">GSTIN: <span class="mono b">${esc(supplier.gstin)}</span></div>` : ''}
      </div>
      <div class="meta-box">
        <div class="meta-row"><span class="lbl">GRN No. :</span><span class="val mono">${esc(grn.docNo)}</span></div>
        <div class="meta-row"><span class="lbl">GRN Date :</span><span class="val mono">${esc(grn.txnDate)}</span></div>
        <div class="meta-row"><span class="lbl">CH / Inv. No. :</span><span class="val mono">${esc(grn.challanInvNo || '-')}</span></div>
        <div class="meta-row"><span class="lbl">CH / Inv. Date :</span><span class="val mono">${esc(grn.challanInvDate || grn.txnDate)}</span></div>
      </div>
    </div>
    <table>
      <thead>
        <tr>
          <th style="width:32px;">No.</th>
          <th>Item Description</th>
          <th style="width:92px;">Category</th>
          <th style="width:82px;">PO No.</th>
          <th style="width:76px;">Location</th>
          <th style="width:84px;">Ref./Heat No.</th>
          <th style="width:74px;">Batch No.</th>
          <th style="width:66px;">Rate</th>
          <th style="width:72px;">Qty</th>
        </tr>
      </thead>
      <tbody>
        ${rowsHtml}
        <tr class="tot-row">
          <td colspan="8" class="r">Total Qty.</td>
          <td class="r mono">${totalQty.toFixed(3)}</td>
        </tr>
      </tbody>
    </table>
    <div class="spacer"></div>
    <div class="remark-box"><strong>Remark :</strong> ${esc(grn.remark || '-')}</div>
    <div class="sign-grid">
      <div class="sign-cell">Prepared By (Store Keeper)</div>
      <div class="sign-cell">Authorised By (${esc(coName)})</div>
    </div>
    <div class="ftr">
      <div>GI No. &amp; Date : <strong class="mono">${esc(grn.docNo)} [${esc(grn.txnDate)}]</strong></div>
      <div>Page No. 1/1</div>
    </div>
    </div>
  </div>
</body>
</html>`;

  openPrintPopup(html, `GRN ${grn.docNo}`);
}

/**
 * Official GVPL IIR Tag / QC Ok QR Label PDF — exact match to IR_PRINT.pdf
 */
export function openOfficialGvplIirTagPrint(
  grn: StoreTxnRecord,
  companyInfo: CompanyInfo | null
): void {
  const qrPayload = encodeStoreQrPayload({
    docNo: grn.docNo,
    heatBatchNo: grn.heatBatchNo,
    itemName: grn.itemName,
    qty: grn.qty,
    rack: grn.rack || grn.location,
  });
  const qrSvg = generateQrSvg(qrPayload, 215);
  const coShort = companyInfo?.companyName || 'GHANSHYAM VALVES PVT.LTD';

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>IIR Tag - ${esc(grn.docNo)}</title>
<style>
  @page { size: A6 portrait; margin: 6mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; margin: 0; color: #000000; display: flex; justify-content: center; }
  .tag { width: 96mm; border: 1.5px solid #000000; padding: 0; background: #fff; }
  .top { display: flex; justify-content: space-between; align-items: center; padding: 8px 10px; border-bottom: 1.5px solid #000; }
  .brand { display: flex; align-items: center; gap: 7px; }
  .brand-txt { font-size: 11px; font-weight: 800; color: #184C8C; line-height: 1.15; max-width: 140px; }
  .qc-ok { font-size: 22px; font-weight: 900; color: #0369A1; letter-spacing: 0.4px; }
  .qr-box { display: flex; justify-content: center; align-items: center; padding: 12px 8px; border-bottom: 1.5px solid #000; }
  .item-box { text-align: center; font-size: 14px; font-weight: 800; padding: 10px 8px; border-bottom: 1.5px solid #000; line-height: 1.3; }
  .sup-box { padding: 8px 10px; border-bottom: 1.5px solid #000; font-size: 12px; }
  .sup-box strong { font-weight: 800; }
  .grid { display: grid; grid-template-columns: 1fr 1fr; }
  .cell { text-align: center; padding: 7px 6px; border-right: 1.5px solid #000; border-bottom: 1.5px solid #000; }
  .cell:nth-child(2n) { border-right: none; }
  .cell:nth-child(n+3) { border-bottom: none; }
  .cell-lbl { font-size: 10.5px; color: #1f2937; margin-bottom: 2px; }
  .cell-val { font-size: 13px; font-weight: 800; font-family: "Courier New", monospace; }
</style>
</head>
<body>
  <div class="tag">
    <div class="top">
      <img src="${GVPL_WATERMARK_DATA_URI}" alt="${esc(coShort)}" style="height:40px;width:auto;max-width:210px;object-fit:contain;display:block;" />
      <div class="qc-ok">QC Ok</div>
    </div>
    <div class="qr-box">${qrSvg}</div>
    <div class="item-box">${esc(grn.itemName)}</div>
    <div class="sup-box">Supplier <strong>${esc(grn.partyName || '-')}</strong></div>
    <div class="grid">
      <div class="cell">
        <div class="cell-lbl">GI No</div>
        <div class="cell-val">${esc(grn.docNo)}</div>
      </div>
      <div class="cell">
        <div class="cell-lbl">GI Date</div>
        <div class="cell-val">${esc(grn.txnDate)}</div>
      </div>
      <div class="cell">
        <div class="cell-lbl">Batch No</div>
        <div class="cell-val">${esc(grn.heatBatchNo || '-')}</div>
      </div>
      <div class="cell">
        <div class="cell-lbl">Batch Qty</div>
        <div class="cell-val">${Number(grn.qty || 0).toFixed(3)}</div>
      </div>
    </div>
  </div>
</body>
</html>`;

  openPrintPopup(html, `IIR Tag ${grn.docNo}`);
}

/**
 * Official GVPL Out Challan A4 Print
 */
export function openOfficialOutChallanPrint(
  challan: StoreTxnRecord,
  companyInfo: CompanyInfo | null,
  parties: PartyRecord[]
): void {
  const coName = companyInfo?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED';
  const coGstin = companyInfo?.gstin || '24AAKCG2599R1ZP';
  const coAddr =
    companyInfo?.address ||
    'Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat-360024';
  const party = parties.find(
    (p) => p.companyName.trim().toLowerCase() === (challan.partyName || '').trim().toLowerCase()
  );
  const lines = parseStoreLineItems(challan);
  const totalQty = lines.reduce((sum, l) => sum + (Number(l.qty) || 0), 0);

  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>Out Challan - ${esc(challan.docNo)}</title>
<style>
  @page { size: A4 portrait; margin: 12mm; }
  body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 11px; margin: 0; }
  .sheet { border: 1.5px solid #1e293b; min-height: 265mm; display: flex; flex-direction: column; }
  .hdr { display: flex; justify-content: space-between; align-items: center; padding: 12px 14px; border-bottom: 1.5px solid #1e293b; }
  .title { background: #eff6ff; padding: 7px 14px; font-weight: 800; font-size: 13px; border-bottom: 1.5px solid #1e293b; display: flex; justify-content: space-between; }
  .meta { display: grid; grid-template-columns: 1.3fr 1fr; border-bottom: 1.5px solid #1e293b; }
  .meta > div { padding: 8px 12px; }
  .meta > div + div { border-left: 1.5px solid #1e293b; }
  table { width: 100%; border-collapse: collapse; }
  th { background: #f1f5f9; border-bottom: 1.5px solid #1e293b; border-right: 1px solid #94a3b8; padding: 6px; text-align: center; }
  td { border-bottom: 1px solid #cbd5e1; border-right: 1px solid #cbd5e1; padding: 6px; }
  th:last-child, td:last-child { border-right: none; }
  .c { text-align: center; } .r { text-align: right; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
  .spacer { flex: 1; }
  .signs { display: grid; grid-template-columns: 1fr 1fr; border-top: 1.5px solid #1e293b; }
  .signs div { padding: 38px 14px 10px; text-align: center; font-weight: 700; }
  .signs div + div { border-left: 1px solid #94a3b8; }
  ${GVPL_BRAND_PRINT_CSS}
</style>
</head>
<body>
  <div class="sheet" style="position:relative;overflow:hidden;">
    ${gvplWatermarkHtml()}
    <div class="gvpl-content-above" style="display:flex;flex-direction:column;flex:1;">
    ${gvplLetterheadHtml()}
    <div class="title"><span>OUTWARD DELIVERY CHALLAN</span><span class="mono">${esc(challan.docNo)}</span></div>
    <div class="meta">
      <div>
        <div style="font-size:9.5px;color:#475569;font-weight:700;">PARTY NAME</div>
        <div style="font-size:12.5px;font-weight:800;">${esc(challan.partyName || '-')}</div>
        <div style="margin-top:3px;">${esc(party?.address || '')} ${esc(party?.city || '')}</div>
        ${party?.gstin ? `<div>GSTIN: <strong class="mono">${esc(party.gstin)}</strong></div>` : ''}
      </div>
      <div>
        <div>Challan No.: <strong class="mono">${esc(challan.docNo)}</strong></div>
        <div style="margin-top:4px;">Challan Date: <strong class="mono">${esc(challan.txnDate)}</strong></div>
        <div style="margin-top:4px;">Remark: ${esc(challan.remark || '-')}</div>
      </div>
    </div>
    <table>
      <thead>
        <tr>
          <th style="width:36px;">#</th>
          <th>Item Name</th>
          <th style="width:80px;">Qty.</th>
          <th style="width:92px;">Returnable</th>
          <th>Remark</th>
        </tr>
      </thead>
      <tbody>
        ${lines
          .map(
            (ln, i) => `<tr>
              <td class="c">${i + 1}</td>
              <td class="b">${esc(ln.itemName)}</td>
              <td class="r mono b">${Number(ln.qty || 0).toFixed(3)}</td>
              <td class="c">${ln.returnable ? 'Yes' : 'No'}</td>
              <td>${esc(ln.remark || '-')}</td>
            </tr>`
          )
          .join('')}
        <tr>
          <td colspan="2" class="r b">Total Qty.</td>
          <td class="r mono b">${totalQty.toFixed(3)}</td>
          <td colspan="2"></td>
        </tr>
      </tbody>
    </table>
    <div class="spacer"></div>
    <div class="signs">
      <div>Receiver's Signature</div>
      <div>For ${esc(coName)}</div>
    </div>
    </div>
  </div>
</body>
</html>`;

  openPrintPopup(html, `Out Challan ${challan.docNo}`);
}
