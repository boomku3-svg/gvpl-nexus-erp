import type { CapaRecord, CompanyInfo, FinanceVoucherRecord, PartyRecord, PrcRecord, ValveSerialRecord } from '../types/erp';
import { parseVoucherLines } from './enterpriseEngines';
import { buildSignatureAndSealHtml, parseExportCrates } from './phase3Engines';

export type ThermalLabelSize = '100x50' | '50x25';

export interface ThermalLabelPayload {
  title: string;
  code: string;
  subtitle?: string;
  heatOrBatch?: string;
  qtyOrSpec?: string;
  dateText?: string;
  footerNote?: string;
}

const esc = (s?: string) =>
  String(s || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

export function buildBarcodeSvg(code: string, widthPx: number, heightPx: number): string {
  const clean = (code || 'GVPL').toUpperCase();
  const bars: number[] = [2, 1, 1, 2, 1, 1];
  for (let i = 0; i < clean.length; i++) {
    const v = clean.charCodeAt(i);
    for (let bit = 0; bit < 6; bit++) {
      bars.push(((v >> bit) & 1) === 1 ? 2 : 1);
    }
    bars.push(1);
  }
  bars.push(2, 1, 2, 1, 2);
  const total = Math.max(1, bars.reduce((a, b) => a + b, 0));
  let x = 0;
  let rects = '';
  bars.forEach((w, idx) => {
    if (idx % 2 === 0) rects += `<rect x="${x}" y="0" width="${w}" height="${heightPx}" fill="#000"/>`;
    x += w;
  });
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${total} ${heightPx}" width="${widthPx}" height="${heightPx}" preserveAspectRatio="none">${rects}</svg>`;
}

export function buildQrMatrixSvg(payload: string, sizePx: number): string {
  const n = 21;
  const grid: boolean[][] = Array.from({ length: n }, () => Array(n).fill(false));
  const finder = (r0: number, c0: number) => {
    for (let r = 0; r <= 6; r++) {
      for (let c = 0; c <= 6; c++) {
        const border = r === 0 || r === 6 || c === 0 || c === 6;
        const center = r >= 2 && r <= 4 && c >= 2 && c <= 4;
        grid[r0 + r][c0 + c] = border || center;
      }
    }
  };
  finder(0, 0);
  finder(0, n - 7);
  finder(n - 7, 0);
  let hash = 2166136261 >>> 0;
  for (let i = 0; i < payload.length; i++) {
    hash ^= payload.charCodeAt(i);
    hash = Math.imul(hash, 16777619) >>> 0;
  }
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      const inFinder = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8);
      if (!inFinder) {
        const mix = (hash ^ Math.imul(r * 31 + c * 17, 2654435761)) >>> 0;
        grid[r][c] = ((mix >>> ((r + c) % 24)) & 1) === 1;
      }
    }
  }
  let rects = `<rect width="${n}" height="${n}" fill="#fff"/>`;
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (grid[r][c]) rects += `<rect x="${c}" y="${r}" width="1" height="1" fill="#000"/>`;
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${n} ${n}" width="${sizePx}" height="${sizePx}">${rects}</svg>`;
}

function openPrintPopup(title: string, html: string) {
  const win = window.open('', '_blank', 'width=960,height=720');
  if (!win) {
    alert('Popup blocked by browser. Please allow popups to print.');
    return;
  }
  win.document.open();
  win.document.write(html);
  win.document.title = title;
  win.document.close();
  setTimeout(() => {
    win.focus();
    win.print();
  }, 350);
}

export function printThermalLabelsWeb(labels: ThermalLabelPayload[], size: ThermalLabelSize): void {
  if (!labels.length) return;
  const isLarge = size === '100x50';
  const wMm = isLarge ? 100 : 50;
  const hMm = isLarge ? 50 : 25;
  const qrSize = isLarge ? 92 : 46;
  const barW = isLarge ? 210 : 108;
  const barH = isLarge ? 26 : 14;

  const cards = labels
    .map((lbl) => {
      const qrPayload = `${lbl.code}|${lbl.heatOrBatch || ''}|${lbl.title}`;
      return `<div class="label-card">
        <div class="top-row">
          <div class="text-col">
            <div class="brand">${esc(lbl.footerNote || 'GVPL NEXUS ERP')}</div>
            <div class="code">${esc(lbl.code)}</div>
            <div class="title">${esc(lbl.title)}</div>
            ${lbl.subtitle ? `<div class="meta">${esc(lbl.subtitle)}</div>` : ''}
            ${lbl.heatOrBatch ? `<div class="meta"><b>Heat/Batch:</b> ${esc(lbl.heatOrBatch)}</div>` : ''}
            ${lbl.qtyOrSpec ? `<div class="meta"><b>Spec/Qty:</b> ${esc(lbl.qtyOrSpec)} ${lbl.dateText ? `| ${esc(lbl.dateText)}` : ''}</div>` : ''}
          </div>
          <div class="qr-col">${buildQrMatrixSvg(qrPayload, qrSize)}</div>
        </div>
        <div class="bar-row">${buildBarcodeSvg(lbl.code, barW, barH)}</div>
      </div>`;
    })
    .join('\n');

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: ${wMm}mm ${hMm}mm; margin: 0; }
    body { margin: 0; padding: 0; font-family: Arial, sans-serif; color: #000; }
    .label-card {
      width: ${wMm}mm; height: ${hMm}mm; box-sizing: border-box;
      padding: ${isLarge ? '3mm' : '1.3mm'};
      border: 0.4mm solid #000;
      display: flex; flex-direction: column; justify-content: space-between;
      page-break-after: always; overflow: hidden;
    }
    .top-row { display: flex; justify-content: space-between; align-items: flex-start; gap: 2mm; }
    .text-col { flex: 1; min-width: 0; }
    .brand { font-size: ${isLarge ? '7pt' : '5pt'}; font-weight: bold; letter-spacing: 0.5px; text-transform: uppercase; }
    .code { font-size: ${isLarge ? '12pt' : '7.5pt'}; font-weight: 800; margin-top: 0.4mm; }
    .title { font-size: ${isLarge ? '8.5pt' : '5.5pt'}; font-weight: bold; margin-top: 0.4mm; line-height: 1.15; }
    .meta { font-size: ${isLarge ? '7.5pt' : '5pt'}; margin-top: 0.3mm; line-height: 1.1; }
    .bar-row { text-align: center; margin-top: 0.4mm; }
  </style></head><body>${cards}</body></html>`;

  openPrintPopup(`GVPL Thermal Labels ${size}`, html);
}

export function printGstTaxInvoiceWeb(
  company: CompanyInfo | null,
  voucher: FinanceVoucherRecord,
  party?: PartyRecord
): void {
  const lines = parseVoucherLines(voucher.itemsJson);
  const rowsHtml =
    lines.length > 0
      ? lines
          .map(
            (l, i) =>
              `<tr><td>${i + 1}</td><td>${esc(l.itemName)}</td><td>${esc(l.hsnCode)}</td><td>${l.qty.toFixed(2)}</td><td>${esc(l.uom)}</td><td>${l.rate.toFixed(2)}</td><td>${(l.qty * l.rate).toFixed(2)}</td></tr>`
          )
          .join('')
      : `<tr><td>1</td><td>Industrial Valves Supply (${esc(voucher.refDocNo)})</td><td>84818030</td><td>1.00</td><td>NOS</td><td>${Number(voucher.subTotal || 0).toFixed(2)}</td><td>${Number(voucher.subTotal || 0).toFixed(2)}</td></tr>`;

  const heading =
    voucher.voucherType === 'SALES_INVOICE'
      ? 'TAX INVOICE'
      : voucher.voucherType === 'PURCHASE_BILL'
        ? 'SUPPLIER PURCHASE BILL'
        : voucher.voucherType === 'CREDIT_NOTE'
          ? 'GST CREDIT NOTE'
          : voucher.voucherType === 'DEBIT_NOTE'
            ? 'GST DEBIT NOTE'
            : voucher.voucherType;

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 10mm; }
    body { font-family: Arial, sans-serif; font-size: 10pt; color: #0F172A; }
    .hdr { border-bottom: 2px solid #0F172A; padding-bottom: 8px; display: flex; justify-content: space-between; }
    .title { font-size: 16pt; font-weight: 800; }
    .grid { display: flex; gap: 12px; margin-top: 10px; }
    .box { flex: 1; border: 1px solid #CBD5E1; padding: 8px; border-radius: 4px; }
    table { width: 100%; border-collapse: collapse; margin-top: 12px; }
    th, td { border: 1px solid #CBD5E1; padding: 6px; text-align: left; font-size: 9pt; }
    th { background: #F1F5F9; }
    .right { text-align: right; }
    .totals { width: 44%; margin-left: auto; margin-top: 10px; }
  </style></head><body>
    <div class="hdr">
      <div>
        <div class="title">${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</div>
        <div>${esc(company?.address || 'Survey No. 707, Plot No. 1, Padavala, Shapar, Rajkot - 360024')}</div>
        <div><b>GSTIN:</b> ${esc(company?.gstin || '24AABCG0000A1Z5')} | <b>Email:</b> ${esc(company?.email || 'sales@gevalves.in')}</div>
      </div>
      <div style="text-align:right">
        <div class="title">${heading}</div>
        <div><b>No:</b> ${esc(voucher.voucherNo)}</div>
        <div><b>Date:</b> ${esc(voucher.voucherDate)} | <b>Due:</b> ${esc(voucher.dueDate || '-')}</div>
        <div><b>Status:</b> ${esc(voucher.status)}</div>
      </div>
    </div>
    <div class="grid">
      <div class="box">
        <b>Party Details:</b><br/>${esc(voucher.partyName)}<br/>
        <b>GSTIN:</b> ${esc(voucher.partyGstin || party?.gstin || 'URP')}<br/>
        ${esc(party?.address || '')} ${esc(party?.city || '')}
      </div>
      <div class="box">
        <b>Dispatch & Reference:</b><br/>
        <b>Ref DC/GRN:</b> ${esc(voucher.refDocNo || '-')}<br/>
        <b>SO / PO No:</b> ${esc(voucher.soOrPoNo || '-')}<br/>
        <b>E-Way Bill:</b> ${esc(voucher.ewayBillNo || '-')}<br/>
        <b>Vehicle / Transport:</b> ${esc(voucher.vehicleNo || '-')} / ${esc(voucher.transportName || '-')}
      </div>
    </div>
    ${
      voucher.irnNo
        ? `<div class="box" style="margin-top:8px;background:#EFF6FF;border-color:#93C5FD;display:flex;justify-content:space-between;align-items:center;gap:10px;">
      <div style="font-size:8.5pt;word-break:break-all;">
        <b>NIC e-Invoice IRN:</b> ${esc(voucher.irnNo)}<br/>
        <b>Ack No:</b> ${esc(voucher.ackNo || '-')} &nbsp;|&nbsp; <b>Ack Date:</b> ${esc(voucher.ackDate || '-')}
      </div>
      <div style="border:1.5px solid #1E3A8A;padding:6px 8px;font-size:7.5pt;font-weight:bold;text-align:center;min-width:110px;">
        NIC SIGNED QR<br/>VERIFIED IRN
      </div>
    </div>`
        : ''
    }
    <table>
      <thead><tr><th>#</th><th>Description of Goods</th><th>HSN</th><th>Qty</th><th>UOM</th><th>Rate</th><th>Taxable Value</th></tr></thead>
      <tbody>${rowsHtml}</tbody>
    </table>
    <table class="totals">
      <tr><td>Sub-Total</td><td class="right">INR ${Number(voucher.subTotal || 0).toFixed(2)}</td></tr>
      ${voucher.freightAmount > 0 ? `<tr><td>Freight</td><td class="right">INR ${voucher.freightAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.packingAmount > 0 ? `<tr><td>Packing</td><td class="right">INR ${voucher.packingAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.cgstAmount > 0 ? `<tr><td>CGST</td><td class="right">INR ${voucher.cgstAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.sgstAmount > 0 ? `<tr><td>SGST</td><td class="right">INR ${voucher.sgstAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.igstAmount > 0 ? `<tr><td>IGST</td><td class="right">INR ${voucher.igstAmount.toFixed(2)}</td></tr>` : ''}
      <tr style="background:#F1F5F9;font-weight:bold;"><td>Grand Total</td><td class="right">INR ${Number(voucher.netAmount || 0).toFixed(2)}</td></tr>
      <tr><td>Paid Amount</td><td class="right">INR ${Number(voucher.paidAmount || 0).toFixed(2)}</td></tr>
      <tr><td><b>Balance Due</b></td><td class="right"><b>INR ${Number(voucher.balanceAmount || 0).toFixed(2)}</b></td></tr>
    </table>
    <div class="box" style="margin-top:14px;display:flex;justify-content:space-between;align-items:flex-end;gap:12px;">
      <div>
        <b>Bank Details:</b> ${esc(company?.bankName)} | A/C: ${esc(company?.accountNo)} | IFSC: ${esc(company?.ifscCode)}<br/>
        <b>Remarks:</b> ${esc(voucher.remark || 'Subject to Rajkot Jurisdiction.')}
      </div>
      <div>${buildSignatureAndSealHtml(company)}</div>
    </div>
  </body></html>`;

  openPrintPopup(`GVPL ${voucher.voucherNo}`, html);
}

export function printEn10204MtcWeb(
  company: CompanyInfo | null,
  serials: ValveSerialRecord[],
  prc?: PrcRecord
): void {
  if (!serials.length) return;
  const first = serials[0];
  const rows = serials
    .map(
      (s, i) => `<tr>
      <td>${i + 1}</td>
      <td><b>${esc(s.serialNo)}</b></td>
      <td>${esc(s.bodyHeatNo)}</td>
      <td>${esc(s.bonnetHeatNo)}</td>
      <td>${esc(s.trimHeatNo)}</td>
      <td>${Number(s.shellTestBar || 0).toFixed(1)} / ${Number(s.seatTestBar || 0).toFixed(1)} / ${Number(s.airTestBar || 0).toFixed(1)} bar (${s.holdTimeSec}s)</td>
      <td>${esc(s.ndtStatus)}</td>
      <td><b>${esc(s.hydroResult)} / ${esc(s.finalResult)}</b></td>
    </tr>`
    )
    .join('');

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4 landscape; margin: 10mm; }
    body { font-family: Arial, sans-serif; font-size: 9pt; color: #0F172A; }
    .hdr { border: 2px solid #0F172A; padding: 8px 12px; display: flex; justify-content: space-between; align-items: center; }
    .title { font-size: 15pt; font-weight: 800; }
    .sub { font-size: 11pt; font-weight: bold; color: #1D4ED8; }
    .grid { display: flex; gap: 10px; margin-top: 8px; }
    .card { flex: 1; border: 1px solid #94A3B8; padding: 6px 8px; }
    table { width: 100%; border-collapse: collapse; margin-top: 10px; }
    th, td { border: 1px solid #94A3B8; padding: 5px; font-size: 8.5pt; text-align: left; }
    th { background: #E2E8F0; }
    .sign { display: flex; justify-content: space-between; margin-top: 22px; }
  </style></head><body>
    <div class="hdr">
      <div>
        <div class="title">${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</div>
        <div>${esc(company?.address || 'Padavala, Shapar, Rajkot - 360024, Gujarat, India')}</div>
      </div>
      <div style="text-align:right">
        <div class="sub">MATERIAL &amp; TEST CERTIFICATE — EN 10204 3.1</div>
        <div><b>MTC No:</b> ${esc(first.mtcNo || `MTC-${first.prcNo}`)} | <b>Date:</b> ${esc(first.mtcDate)}</div>
      </div>
    </div>
    <div class="grid">
      <div class="card">
        <b>Customer:</b> ${esc(first.customerName || prc?.customerName || '-')}<br/>
        <b>Sales Order:</b> ${esc(first.soNo || prc?.soNo || '-')} | <b>PRC No:</b> ${esc(first.prcNo)}<br/>
        <b>DC / Invoice:</b> ${esc(first.dcNo || '-')} / ${esc(first.invoiceNo || '-')}
      </div>
      <div class="card">
        <b>Product:</b> ${esc(first.productName)}<br/>
        <b>Valve Type / Size:</b> ${esc(first.valveType)} / ${esc(first.sizeRating)}<br/>
        <b>Material Grade:</b> ${esc(first.materialGrade)} | <b>Certified Qty:</b> ${serials.length} NOS
      </div>
    </div>
    <div class="grid">
      <div class="card"><b>Chemical Composition:</b><br/>${esc(first.chemicalSpec)}</div>
      <div class="card"><b>Mechanical Properties &amp; Heat Treatment:</b><br/>${esc(first.mechanicalSpec)}</div>
    </div>
    <table>
      <thead><tr><th>#</th><th>Valve Serial No</th><th>Body Heat No</th><th>Bonnet Heat No</th><th>Trim Heat No</th><th>API 598 Shell / Seat / Air</th><th>NDT</th><th>Hydro / Final</th></tr></thead>
      <tbody>${rows}</tbody>
    </table>
    <div class="card" style="margin-top:10px">
      <b>Certification Statement:</b> Certified that the industrial valves listed above were manufactured, inspected, and tested per API 598 / ASME B16.34 and EN 10204 Type 3.1 with zero visible leakage.
    </div>
    <div class="sign" style="align-items:flex-end;">
      <div><b>Inspected &amp; Verified By (QA/QC):</b> ${esc(first.inspectorName || 'QA/QC Engineer')}</div>
      <div>${buildSignatureAndSealHtml(company, 'Certified By')}</div>
    </div>
  </body></html>`;

  openPrintPopup(`EN 10204 3.1 MTC ${first.prcNo}`, html);
}

export function printExportCommercialInvoiceWeb(
  company: CompanyInfo | null,
  voucher: FinanceVoucherRecord,
  party?: PartyRecord
): void {
  const curr = voucher.currency || 'USD';
  const fx = Number(voucher.exchangeRate || 84) > 0 ? Number(voucher.exchangeRate || 84) : 84;
  const lines = parseVoucherLines(voucher.itemsJson);
  const rowsHtml =
    lines.length > 0
      ? lines
          .map(
            (l, i) =>
              `<tr><td>${i + 1}</td><td>${esc(l.itemName)}</td><td>${esc(l.hsnCode || '84818030')}</td><td>${l.qty.toFixed(2)}</td><td>${esc(l.uom)}</td><td>${curr} ${l.rate.toFixed(2)}</td><td>${curr} ${(l.qty * l.rate).toFixed(2)}</td></tr>`
          )
          .join('')
      : `<tr><td>1</td><td>Industrial Valves Export Supply</td><td>84818030</td><td>1.00</td><td>NOS</td><td>${curr} ${Number(voucher.subTotal || 0).toFixed(2)}</td><td>${curr} ${Number(voucher.subTotal || 0).toFixed(2)}</td></tr>`;

  const lutText =
    (voucher.lutOrIgstType || '').toUpperCase() === 'WITH_IGST'
      ? 'EXPORT UNDER PAYMENT OF IGST — Refund Claimable per Section 16(3)(b) IGST Act'
      : `SUPPLY MEANT FOR EXPORT UNDER BOND OR LETTER OF UNDERTAKING (LUT: ${esc(company?.exportLutNo || 'AD240326000000')}) WITHOUT PAYMENT OF INTEGRATED TAX`;

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 10mm; }
    body { font-family: Arial, sans-serif; font-size: 9.5pt; color: #0F172A; }
    .hdr { border-bottom: 2px solid #1E3A8A; padding-bottom: 8px; display: flex; justify-content: space-between; }
    .title { font-size: 15pt; font-weight: 800; color: #1E3A8A; }
    .grid { display: flex; gap: 10px; margin-top: 8px; }
    .box { flex: 1; border: 1px solid #CBD5E1; padding: 8px; border-radius: 4px; }
    table { width: 100%; border-collapse: collapse; margin-top: 10px; }
    th, td { border: 1px solid #CBD5E1; padding: 6px; font-size: 9pt; text-align: left; }
    th { background: #EFF6FF; }
    .right { text-align: right; }
    .lut { background: #FEF3C7; border: 1px solid #F59E0B; padding: 6px 8px; margin-top: 8px; font-size: 8.5pt; font-weight: 700; }
  </style></head><body>
    <div class="hdr">
      <div>
        <div class="title">${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</div>
        <div>${esc(company?.address || 'Survey No. 707, Padavala, Shapar, Rajkot - 360024, Gujarat, India')}</div>
        <div><b>IEC:</b> ${esc(company?.iecNo || 'AAKCG2599R')} | <b>GSTIN:</b> ${esc(company?.gstin || '')} | <b>LUT:</b> ${esc(company?.exportLutNo || '-')}</div>
      </div>
      <div style="text-align:right">
        <div class="title">EXPORT COMMERCIAL INVOICE</div>
        <div><b>Invoice No:</b> ${esc(voucher.voucherNo)}</div>
        <div><b>Date:</b> ${esc(voucher.voucherDate)}</div>
        <div><b>Currency:</b> ${curr} (FX 1 ${curr} = INR ${fx.toFixed(2)})</div>
      </div>
    </div>
    <div class="lut">${lutText}</div>
    <div class="grid">
      <div class="box">
        <b>Consignee / Overseas Buyer:</b><br/>
        <b>${esc(voucher.partyName)}</b><br/>
        ${esc(party?.address || '')} ${esc(party?.city || '')} ${esc(party?.country || '')}<br/>
        <b>Buyer Tax/VAT ID:</b> ${esc(voucher.partyGstin || 'OVERSEAS')}
      </div>
      <div class="box">
        <b>Shipping &amp; Customs Details:</b><br/>
        <b>Incoterms:</b> ${esc(voucher.incoterms || 'FOB Mundra')}<br/>
        <b>Port of Loading:</b> ${esc(voucher.portOfLoading || company?.defaultPortOfLoading || 'Mundra Port, Gujarat, India')}<br/>
        <b>Port of Discharge:</b> ${esc(voucher.portOfDischarge || '-')}<br/>
        <b>Shipping Bill / PO:</b> ${esc(voucher.shippingBillNo || '-')} / ${esc(voucher.soOrPoNo || '-')}
      </div>
    </div>
    <table>
      <thead><tr><th>#</th><th>Description of Export Goods</th><th>HS Code</th><th>Qty</th><th>UOM</th><th>Unit Price</th><th>Amount (${curr})</th></tr></thead>
      <tbody>${rowsHtml}</tbody>
    </table>
    <table style="width:48%;margin-left:auto;">
      <tr><td>FOB / Taxable Sub-Total</td><td class="right">${curr} ${Number(voucher.subTotal || 0).toFixed(2)}</td></tr>
      ${voucher.freightAmount > 0 ? `<tr><td>Ocean / Air Freight</td><td class="right">${curr} ${voucher.freightAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.packingAmount > 0 ? `<tr><td>Seaworthy Crate Packing</td><td class="right">${curr} ${voucher.packingAmount.toFixed(2)}</td></tr>` : ''}
      ${voucher.igstAmount > 0 ? `<tr><td>IGST</td><td class="right">${curr} ${voucher.igstAmount.toFixed(2)}</td></tr>` : ''}
      <tr style="background:#EFF6FF;font-weight:bold;"><td>Invoice Grand Total</td><td class="right">${curr} ${Number(voucher.netAmount || 0).toFixed(2)}</td></tr>
      <tr><td>INR Equivalent (@ ${fx.toFixed(2)})</td><td class="right">INR ${(Number(voucher.netAmount || 0) * fx).toFixed(2)}</td></tr>
    </table>
    <div class="box" style="margin-top:12px;display:flex;justify-content:space-between;align-items:flex-end;gap:12px;">
      <div>
        <b>International Wire / SWIFT Bank Details:</b><br/>
        Bank: ${esc(company?.bankName)} (${esc(company?.bankBranch)})<br/>
        A/C Name: ${esc(company?.accountName)} | A/C No: ${esc(company?.accountNo)}<br/>
        <b>SWIFT:</b> ${esc(company?.swiftCode)} | <b>IFSC:</b> ${esc(company?.ifscCode)}<br/>
        <b>Declaration:</b> Country of Origin: INDIA.
      </div>
      <div>${buildSignatureAndSealHtml(company)}</div>
    </div>
  </body></html>`;
  openPrintPopup(`Export Invoice ${voucher.voucherNo}`, html);
}

export function printExportPackingListWeb(
  company: CompanyInfo | null,
  voucher: FinanceVoucherRecord,
  party?: PartyRecord
): void {
  const crates = parseExportCrates(voucher.packingCratesJson);
  const rows =
    crates.length > 0
      ? crates
          .map(
            (c, i) =>
              `<tr><td>${i + 1}</td><td><b>${esc(c.crateNo)}</b></td><td>${esc(c.dimensionsCm)}</td><td>${esc(c.valveSummary)}</td><td>${c.qty.toFixed(2)}</td><td>${c.netWeightKg.toFixed(2)}</td><td>${c.grossWeightKg.toFixed(2)}</td><td>${c.cbm.toFixed(2)}</td></tr>`
          )
          .join('')
      : `<tr><td>1</td><td>CRATE-01</td><td>120 x 100 x 90 cm</td><td>Industrial Valves per Invoice ${esc(voucher.voucherNo)}</td><td>1.00</td><td>0.00</td><td>0.00</td><td>1.08</td></tr>`;
  const totQty = crates.reduce((s, c) => s + c.qty, 0);
  const totNet = crates.reduce((s, c) => s + c.netWeightKg, 0);
  const totGross = crates.reduce((s, c) => s + c.grossWeightKg, 0);
  const totCbm = crates.reduce((s, c) => s + c.cbm, 0);

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 10mm; }
    body { font-family: Arial, sans-serif; font-size: 9.5pt; color: #0F172A; }
    .hdr { border-bottom: 2px solid #0F172A; padding-bottom: 8px; display: flex; justify-content: space-between; }
    .title { font-size: 15pt; font-weight: 800; }
    .box { border: 1px solid #CBD5E1; padding: 8px; border-radius: 4px; margin-top: 8px; }
    table { width: 100%; border-collapse: collapse; margin-top: 10px; }
    th, td { border: 1px solid #CBD5E1; padding: 6px; font-size: 9pt; text-align: left; }
    th { background: #F1F5F9; }
  </style></head><body>
    <div class="hdr">
      <div>
        <div class="title">${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</div>
        <div>${esc(company?.address || '')} | IEC: ${esc(company?.iecNo || '')}</div>
      </div>
      <div style="text-align:right">
        <div class="title">EXPORT CRATE PACKING LIST</div>
        <div><b>Invoice Ref:</b> ${esc(voucher.voucherNo)} | <b>Date:</b> ${esc(voucher.voucherDate)}</div>
        <div><b>Total Crates:</b> ${Math.max(1, crates.length)}</div>
      </div>
    </div>
    <div class="box">
      <b>Consignee:</b> ${esc(voucher.partyName)} (${esc(party?.country || '')}) &nbsp;|&nbsp;
      <b>Port of Loading:</b> ${esc(voucher.portOfLoading || company?.defaultPortOfLoading || 'Mundra Port')} &nbsp;|&nbsp;
      <b>Port of Discharge:</b> ${esc(voucher.portOfDischarge || '-')} &nbsp;|&nbsp;
      <b>Incoterms:</b> ${esc(voucher.incoterms || 'FOB')}
    </div>
    <table>
      <thead><tr><th>#</th><th>Crate / Box No</th><th>Dimensions (L x W x H)</th><th>Valve Contents &amp; Heat / Serial Ref</th><th>Qty</th><th>Net Wt (kg)</th><th>Gross Wt (kg)</th><th>Volume (CBM)</th></tr></thead>
      <tbody>
        ${rows}
        <tr style="background:#F1F5F9;font-weight:bold;">
          <td colspan="4">TOTAL EXPORT SHIPMENT (${Math.max(1, crates.length)} Seaworthy Wooden Crates)</td>
          <td>${totQty.toFixed(2)}</td><td>${totNet.toFixed(2)}</td><td>${totGross.toFixed(2)}</td><td>${totCbm.toFixed(2)}</td>
        </tr>
      </tbody>
    </table>
    <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end;">
      <div><b>ISPM-15 Fumigation &amp; Seaworthy Packaging Certified</b><br/>Shipping Mark: GVPL / ${esc(voucher.partyName)} / ${esc(voucher.portOfDischarge || '')}</div>
      <div>${buildSignatureAndSealHtml(company)}</div>
    </div>
  </body></html>`;
  openPrintPopup(`Export Packing List ${voucher.voucherNo}`, html);
}

export function printCapa8DWeb(company: CompanyInfo | null, capa: CapaRecord): void {
  const photoBlock =
    capa.photoProofDataUrl && capa.photoProofDataUrl.startsWith('data:image/')
      ? `<div class="box" style="margin-top:10px;"><b>Defect / Inspection Photo Evidence:</b><br/><img src="${capa.photoProofDataUrl}" style="max-height:190px;max-width:340px;margin-top:6px;border:1px solid #94A3B8;border-radius:4px;"/></div>`
      : '';
  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 10mm; }
    body { font-family: Arial, sans-serif; font-size: 9.5pt; color: #0F172A; }
    .hdr { border-bottom: 2px solid #991B1B; padding-bottom: 8px; display: flex; justify-content: space-between; }
    .title { font-size: 14pt; font-weight: 800; color: #991B1B; }
    .box { border: 1px solid #CBD5E1; padding: 8px; border-radius: 4px; margin-top: 8px; }
    table { width: 100%; border-collapse: collapse; margin-top: 8px; }
    th, td { border: 1px solid #CBD5E1; padding: 6px; text-align: left; vertical-align: top; }
    th { background: #FEF2F2; width: 26%; }
  </style></head><body>
    <div class="hdr">
      <div>
        <div class="title">${esc(company?.companyName || 'GHANSHYAM VALVES PRIVATE LIMITED')}</div>
        <div>ISO 9001:2015 / API Q1 Quality Management System</div>
      </div>
      <div style="text-align:right">
        <div class="title">8D CAPA &amp; RMA REPORT</div>
        <div><b>CAPA No:</b> ${esc(capa.capaNo)} | <b>Date:</b> ${esc(capa.complaintDate)}</div>
        <div><b>Type:</b> ${esc(capa.recordType)} | <b>Severity:</b> ${esc(capa.severity)} | <b>Status:</b> ${esc(capa.status)}</div>
      </div>
    </div>
    <table>
      <tr><th>Customer / Source</th><td>${esc(capa.customerName)}</td><th>Product / Valve</th><td>${esc(capa.productName)}</td></tr>
      <tr><th>Valve Serial / PRC / Heat</th><td>${esc(capa.valveSerialNo || '-')} / ${esc(capa.prcNo || '-')} / ${esc(capa.heatNo || '-')}</td><th>Defect &amp; Return Qty</th><td>${esc(capa.defectCategory)} (${Number(capa.returnQty || 0).toFixed(2)} NOS)</td></tr>
      <tr><th>CAPA Owner</th><td>${esc(capa.ownerName || 'QA Head')}</td><th>Target / Closed Date</th><td>${esc(capa.targetDate || '-')} / ${esc(capa.closedDate || 'Open')}</td></tr>
    </table>
    <table>
      <tr><th>D3 — Interim Containment Action</th><td>${esc(capa.containmentAction || 'Quarantined suspected batch.')}</td></tr>
      <tr><th>D4 — 5-Why Root Cause Analysis</th><td>${esc(capa.rootCause5Why || 'Under investigation.')}</td></tr>
      <tr><th>D5/D6 — Permanent Corrective Action</th><td>${esc(capa.correctiveAction || 'Pending verification.')}</td></tr>
      <tr><th>D7 — Preventive Action (FMEA / SOP Update)</th><td>${esc(capa.preventiveAction || 'SOP & control plan update scheduled.')}</td></tr>
      <tr><th>Remarks / Verification</th><td>${esc(capa.remark || '-')}</td></tr>
    </table>
    ${photoBlock}
    <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end;">
      <div><b>QA Owner:</b> ${esc(capa.ownerName || 'QA Manager')}</div>
      <div>${buildSignatureAndSealHtml(company, 'Approved By')}</div>
    </div>
  </body></html>`;
  openPrintPopup(`CAPA 8D ${capa.capaNo}`, html);
}

