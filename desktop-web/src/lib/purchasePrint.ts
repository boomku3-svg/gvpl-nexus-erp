import {
  calculateLineAmounts,
  calculatePurchaseTotals,
  formatDateDmy,
  isInterstateTransaction,
  parsePurchaseLineItems,
} from '../data/purchaseCatalog';
import { summarizePurchaseTaxSlabs } from './purchaseValidation';
import type { CompanyInfo, PartyRecord, PurchaseDocRecord } from '../types/erp';
import { buildSignatureAndSealHtml } from './phase3Engines';
import { GVPL_BRAND_PRINT_CSS, gvplLetterheadHtml, gvplWatermarkHtml } from './gvplPrintBrand';

function esc(raw?: string | number | null): string {
  return String(raw ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function fmt2(n: number): string {
  return Number.isFinite(n) ? n.toFixed(2) : '0.00';
}

/**
 * Generates the exact official Ghanshyam Valves Pvt. Ltd. A4 Purchase Order HTML
 * modeled on Print_PO-6.pdf with clean conditional Notes rendering (fixing the stray
 * leading comma bug), Indian Rupees Amount-in-Words, and dynamic CGST/SGST vs IGST.
 */
export function buildOfficialGvplPoHtml(
  po: PurchaseDocRecord,
  company: CompanyInfo | null,
  party?: PartyRecord | null
): string {
  const companyName = company?.companyName || 'Ghanshyam Valves Pvt. Ltd.';
  const companyAddr =
    company?.address ||
    'Survey. No. 707, Plot No. 01, Opp. Captain Tractors. Veraval-Padavala Road, Veraval (Shapar) - 360024. Rajkot, Gujarat, INDIA.';
  const companyPhone = company?.phone || '+91 9327907910 / 11 / 12';
  const companyEmail = company?.email || 'sales@gevalves.in';
  const companyGstin = company?.gstin || '24AAKCG2599R1ZP';
  const companyPan = company?.panNo || 'AAKCG2599R';
  const companyUdyam = company?.udyamRegNo || 'UDYAM-GJ-20-0107365';

  const deliveryAddress =
    po.deliveryAddress?.trim() ||
    company?.deliveryAddress ||
    'Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.-360024';
  const deliveryPin = po.deliveryPincode?.trim() || company?.deliveryPincode || '';
  const fullDeliveryAddr =
    deliveryPin && !deliveryAddress.includes(deliveryPin)
      ? `${deliveryAddress} - ${deliveryPin}`
      : deliveryAddress;

  const lines = parsePurchaseLineItems(po);
  const effectiveGstin = po.gstin || party?.gstin || '';
  const isInterstate = isInterstateTransaction(companyGstin, effectiveGstin, party?.state);
  const totals = calculatePurchaseTotals(
    lines,
    isInterstate,
    po.tcsPercent || 0,
    po.tdsPercent || 0
  );

  const poDateStr = formatDateDmy(po.docDate);
  const refDateStr = formatDateDmy(po.refDate);
  const partyTitle = po.partyName.trim().toUpperCase().startsWith('M/S')
    ? po.partyName.trim()
    : `M/S. ${po.partyName.trim()}`;

  const partyAddress = party?.address || '';
  const partyCity = party?.city || '';
  const partyState = party?.state || (effectiveGstin.startsWith('24') ? 'Gujarat' : '');
  const partyCountry = party?.country || 'India';
  const partyContactPerson = party?.contactPerson || '';
  const partyPhone = party?.mobile || party?.whatsapp || '';
  const partyEmail = party?.email || '';

  const itemRowsHtml = lines
    .map((line, index) => {
      const calc = calculateLineAmounts(line, isInterstate);
      // Clean conditional notes (fixes the legacy "Notes : , ge198" leading-comma bug)
      const noteText = line.remark.trim();
      const hasNote = noteText.length > 0;
      const rowspan = hasNote ? ' rowspan="2"' : '';
      return `
        <tr>
          <td class="c"${rowspan}>${index + 1}</td>
          <td class="desc">${esc(line.itemName)}</td>
          <td class="c mono">${esc(line.hsnCode)}</td>
          <td class="c">${esc(line.materialGrade)}</td>
          <td class="c mono">${esc(formatDateDmy(line.deliveryDate))}</td>
          <td class="r mono">${fmt2(line.qty)} <span class="uom">(${esc(line.uom || 'NOS')})</span></td>
          <td class="r mono">${fmt2(line.rate)}</td>
          <td class="r mono">${fmt2(line.discountPercent)}%</td>
          <td class="r mono">${fmt2(line.gstPercent)}%</td>
          <td class="r mono"${rowspan}>${fmt2(calc.taxableAmount)}</td>
        </tr>
        ${
          hasNote
            ? `<tr><td colspan="8" class="note-row"><b>Notes :</b> ${esc(noteText)}</td></tr>`
            : ''
        }
      `;
    })
    .join('');

  const slabSummary = summarizePurchaseTaxSlabs(lines, isInterstate);
  const halfSingle = slabSummary.distinctRates.length === 1 ? fmt2(slabSummary.distinctRates[0] / 2) : '';
  const fullSingle = slabSummary.distinctRates.length === 1 ? fmt2(slabSummary.distinctRates[0]) : '';
  const taxRows: Array<{ label: string; value: number }> = [];
  if (isInterstate) {
    taxRows.push({
      label: slabSummary.isMixedSlabs ? 'IGST (Mixed)' : `IGST (${fullSingle}%)`,
      value: totals.igstTotal,
    });
  } else {
    taxRows.push({
      label: slabSummary.isMixedSlabs ? 'CGST (Mixed)' : `CGST (${halfSingle}%)`,
      value: totals.cgstTotal,
    });
    taxRows.push({
      label: slabSummary.isMixedSlabs ? 'SGST (Mixed)' : `SGST (${halfSingle}%)`,
      value: totals.sgstTotal,
    });
  }
  if (totals.tcsAmount > 0) {
    taxRows.push({ label: `TCS (${fmt2(totals.tcsPercent)}%)`, value: totals.tcsAmount });
  }
  if (totals.tdsAmount > 0) {
    taxRows.push({ label: `TDS (-${fmt2(totals.tdsPercent)}%)`, value: -totals.tdsAmount });
  }

  const taxRowsHtml = taxRows
    .map(
      (r, idx) => `
      <tr>
        ${
          idx === 0
            ? `<td colspan="7" rowspan="${taxRows.length}" class="note-cell"><b>Note:</b> ${esc(po.remark)}</td>`
            : ''
        }
        <td colspan="2" class="r bold">${esc(r.label)}</td>
        <td class="r mono">${fmt2(r.value)}</td>
      </tr>
    `
    )
    .join('');

  const termsLines = (po.termsText || '')
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean);

  const termsHtml =
    termsLines.length > 0
      ? `<div class="terms-list">${termsLines.map((l) => `<div>${esc(l)}</div>`).join('')}</div>`
      : '';

  const preparedBy = po.createdByName?.trim() || 'GVPL';
  const docLabel = po.docType === 'PO' ? 'PURCHASE ORDER' : po.docType === 'RFQ' ? 'REQUEST FOR QUOTATION' : 'PURCHASE INDENT';
  const docShortLabel = po.docType === 'PO' ? 'PO' : po.docType === 'RFQ' ? 'RFQ' : 'Indent';
  const greetingText =
    po.docType === 'PO'
      ? 'We are pleased to place an order for the following materials on the below terms and conditions of supply.'
      : po.docType === 'RFQ'
        ? 'Please submit your best competitive quotation, lead time, and MOQ for the following required materials.'
        : 'Internal material purchase requisition schedule as detailed below.';

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<title>${esc(po.docNo)} — ${esc(companyName)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm 10mm 12mm 10mm; }
  * { box-sizing: border-box; }
  body {
    font-family: 'Segoe UI', Arial, Helvetica, sans-serif;
    color: #111827;
    font-size: 10.5px;
    line-height: 1.35;
    margin: 0;
    padding: 14px;
    background: #FFFFFF;
  }
  .sheet {
    max-width: 794px;
    margin: 0 auto;
    position: relative;
  }
  .letterhead {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding-bottom: 6px;
  }
  .lh-left {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .lh-divider {
    width: 1.5px;
    height: 54px;
    background: #334155;
  }
  .brand-name {
    font-size: 21px;
    font-weight: 800;
    color: #1A3A70;
    letter-spacing: 0.2px;
    line-height: 1.1;
  }
  .brand-sub {
    font-size: 9px;
    color: #334155;
    margin-top: 2px;
  }
  .badges {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
  .badge-ibr {
    background: #7F1D1D;
    color: #FFFFFF;
    padding: 4px 7px;
    border-radius: 3px;
    text-align: center;
    font-weight: 800;
    font-size: 13px;
    line-height: 1.05;
  }
  .badge-ibr span {
    display: block;
    font-size: 7.5px;
    font-weight: 600;
    color: #FEE2E2;
  }
  .badge-iso {
    border: 1.2px solid #0B57A4;
    border-radius: 3px;
    padding: 3px 6px;
    text-align: center;
    font-size: 7.5px;
    font-weight: 700;
    color: #0B57A4;
    line-height: 1.2;
  }
  .reg-strip {
    display: flex;
    justify-content: space-between;
    font-size: 9.5px;
    font-weight: 700;
    color: #111827;
    padding: 4px 2px 5px 2px;
    border-bottom: 1.5px solid #1F2937;
  }
  .title-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 5px 4px;
    border-bottom: 1.5px solid #1F2937;
  }
  .title-gst { font-size: 10.5px; font-weight: 700; width: 32%; }
  .title-main { font-size: 13px; font-weight: 800; letter-spacing: 0.5px; text-align: center; flex: 1; }
  .title-spacer { width: 32%; text-align: right; font-size: 9px; color: #475569; }
  table {
    width: 100%;
    border-collapse: collapse;
    margin: 0;
  }
  .box-table td, .box-table th {
    border: 1px solid #374151;
    padding: 4px 6px;
    vertical-align: top;
  }
  .party-box { width: 58%; line-height: 1.42; }
  .meta-label { width: 19%; font-weight: 700; background: #F8FAFC; }
  .meta-val { width: 23%; font-variant-numeric: tabular-nums; }
  .deliv-bar {
    border: 1px solid #374151;
    border-top: none;
    padding: 4px 6px;
    font-size: 10px;
  }
  .greeting-bar {
    border: 1px solid #374151;
    border-top: none;
    padding: 5px 6px;
    font-size: 10px;
    margin-bottom: 8px;
  }
  .items-wrap {
    position: relative;
  }
  .watermark {
    position: absolute;
    inset: 0;
    display: flex;
    align-items: center;
    justify-content: center;
    pointer-events: none;
    opacity: 0.055;
    font-size: 28px;
    font-weight: 900;
    color: #0B57A4;
    letter-spacing: 3px;
    text-transform: uppercase;
    z-index: 0;
  }
  .items-table {
    position: relative;
    z-index: 1;
  }
  .items-table th, .items-table td {
    border: 1px solid #374151;
    padding: 5px 5px;
    vertical-align: middle;
  }
  .items-table th {
    background: #F1F5F9;
    font-weight: 700;
    text-align: center;
    font-size: 10px;
  }
  .desc { font-weight: 600; text-align: left; }
  .note-row { font-size: 9.5px; color: #1F2937; padding: 3px 6px !important; text-align: left; }
  .note-cell { vertical-align: top !important; text-align: left; font-size: 10px; }
  .c { text-align: center; }
  .r { text-align: right; }
  .bold { font-weight: 700; }
  .mono { font-variant-numeric: tabular-nums; }
  .uom { font-size: 9px; color: #475569; }
  .grand-row td { background: #F8FAFC; font-weight: 800; font-size: 11px; }
  .terms-section {
    margin-top: 8px;
    min-height: 90px;
  }
  .terms-title { font-weight: 700; font-size: 10.5px; margin-bottom: 4px; }
  .terms-list { font-size: 9.5px; color: #1F2937; line-height: 1.45; }
  .sig-wrap {
    margin-top: 40px;
    border-top: 1px solid #374151;
    padding-top: 6px;
  }
  .sig-company {
    text-align: right;
    font-weight: 700;
    font-size: 10.5px;
    padding-right: 36px;
  }
  .sig-grid {
    display: flex;
    justify-content: flex-end;
    gap: 90px;
    margin-top: 14px;
    padding-right: 28px;
  }
  .sig-col {
    text-align: center;
    min-width: 110px;
  }
  .sig-name { font-size: 10px; min-height: 28px; }
  .sig-label { font-weight: 700; font-size: 10.5px; margin-top: 4px; }
  .doc-footer {
    display: flex;
    justify-content: space-between;
    border-top: 1px solid #374151;
    margin-top: 10px;
    padding-top: 4px;
    font-size: 9.5px;
  }
  .no-print {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
    margin-bottom: 10px;
  }
  .print-btn {
    background: #0B57A4;
    color: #FFFFFF;
    border: none;
    border-radius: 5px;
    padding: 7px 14px;
    font-size: 12px;
    font-weight: 700;
    cursor: pointer;
  }
  @media print {
    body { padding: 0; }
    .no-print { display: none !important; }
  }
  ${GVPL_BRAND_PRINT_CSS}
</style>
</head>
<body>
<div class="sheet">
  <div class="no-print">
    <button class="print-btn" onclick="window.print()">Print / Save PDF</button>
  </div>

  ${gvplLetterheadHtml()}

  <div class="title-bar">
    <div class="title-gst">GSTIN: ${esc(companyGstin)}</div>
    <div class="title-main">${esc(docLabel)}</div>
    <div class="title-spacer">${po.indentRefNo ? `Ref: ${esc(po.indentRefNo)}` : ''}</div>
  </div>

  <table class="box-table">
    <tr>
      <td class="party-box" rowspan="4">
        <div class="bold">${esc(partyTitle)}</div>
        ${partyAddress ? `<div>${esc(partyAddress)}</div>` : ''}
        <div><b>City :</b> ${esc(partyCity || '-')} &nbsp; <b>State :</b> ${esc(partyState || '-')} &nbsp; <b>Country :</b> ${esc(partyCountry)}</div>
        <div style="margin-top:5px;"><b>Kind. Attn. :</b> ${esc(partyContactPerson)}</div>
        <div><b>Contact No. :</b> ${esc(partyPhone)}</div>
        <div><b>Email :</b> ${esc(partyEmail)}</div>
        <div style="margin-top:5px;"><b>GSTIN :</b> <span class="mono">${esc(effectiveGstin)}</span></div>
      </td>
      <td class="meta-label">${esc(docShortLabel)}. No.</td>
      <td class="meta-val bold">${esc(po.docNo)}</td>
    </tr>
    <tr>
      <td class="meta-label">${esc(docShortLabel)} Date</td>
      <td class="meta-val">${esc(poDateStr)}</td>
    </tr>
    <tr>
      <td class="meta-label">Ref. No.</td>
      <td class="meta-val">${esc(po.refNo || po.indentRefNo || '')}</td>
    </tr>
    <tr>
      <td class="meta-label">Ref. Date</td>
      <td class="meta-val">${esc(refDateStr)}</td>
    </tr>
  </table>

  <div class="deliv-bar"><b>Delivery Address:</b> ${esc(fullDeliveryAddr)}</div>
  <div class="greeting-bar">
    Dear sir,<br/>
    ${esc(greetingText)}
  </div>

  <div class="items-wrap">
    ${gvplWatermarkHtml()}
    <table class="items-table">
      <thead>
        <tr>
          <th style="width:4%;">No.</th>
          <th style="width:28%;">Item Description</th>
          <th style="width:9%;">HSN</th>
          <th style="width:11%;">Grade</th>
          <th style="width:9%;">Delivery Date</th>
          <th style="width:11%;">Qty</th>
          <th style="width:7%;">Rate</th>
          <th style="width:6%;">Disc.(%)</th>
          <th style="width:6%;">GST (%)</th>
          <th style="width:9%;">Taxable Amount</th>
        </tr>
      </thead>
      <tbody>
        ${itemRowsHtml}
        <tr>
          <td colspan="5" class="r bold">Total Qty.</td>
          <td class="r bold mono">${fmt2(totals.totalQty)}</td>
          <td colspan="1"></td>
          <td colspan="2" class="r bold">Sub Total</td>
          <td class="r bold mono">${fmt2(totals.subTotal)}</td>
        </tr>
        ${taxRowsHtml}
        <tr>
          <td colspan="7" rowspan="2" class="note-cell">
            <b>Amount In Words :</b><br/>
            <span class="bold">${esc(totals.amountInWords)}</span>
          </td>
          <td colspan="2" class="r bold">Round Off</td>
          <td class="r mono">${fmt2(totals.roundOff)}</td>
        </tr>
        <tr class="grand-row">
          <td colspan="2" class="r">Grand Total</td>
          <td class="r mono">${fmt2(totals.netAmount)}</td>
        </tr>
      </tbody>
    </table>
  </div>

  <div class="terms-section">
    <div class="terms-title">Terms &amp; Conditions :-</div>
    ${termsHtml}
  </div>

  <div class="sig-wrap">
    <div class="sig-company">For, ${esc(companyName.replace(/Pvt\.\s*Ltd\.?/i, 'Private Limited'))}</div>
    <div class="sig-grid">
      <div class="sig-col">
        <div class="sig-name">${esc(preparedBy)}<br/>(${esc(poDateStr)})</div>
        <div class="sig-label">Prepared By</div>
      </div>
      <div class="sig-col">
        ${buildSignatureAndSealHtml(company, 'For,')}
      </div>
    </div>
  </div>

  <div class="doc-footer">
    <span>${esc(docShortLabel)} No. &amp; Date : ${esc(po.docNo)} [${esc(poDateStr)}]</span>
    <span>Page No. 1/1</span>
  </div>
</div>
</body>
</html>`;
}

export function openOfficialGvplPoPrint(
  po: PurchaseDocRecord,
  company: CompanyInfo | null,
  party?: PartyRecord | null
): boolean {
  const html = buildOfficialGvplPoHtml(po, company, party);
  const win = window.open('', '_blank', 'width=940,height=1050,noopener=no');
  if (!win) {
    // Fallback: hidden iframe print when popup blocker is active
    const iframe = document.createElement('iframe');
    iframe.style.position = 'fixed';
    iframe.style.right = '0';
    iframe.style.bottom = '0';
    iframe.style.width = '0';
    iframe.style.height = '0';
    iframe.style.border = '0';
    document.body.appendChild(iframe);
    const doc = iframe.contentWindow?.document;
    if (!doc) {
      document.body.removeChild(iframe);
      return false;
    }
    doc.open();
    doc.write(html);
    doc.close();
    window.setTimeout(() => {
      iframe.contentWindow?.focus();
      iframe.contentWindow?.print();
      window.setTimeout(() => document.body.removeChild(iframe), 2000);
    }, 250);
    return true;
  }
  win.document.open();
  win.document.write(html);
  win.document.close();
  win.focus();
  window.setTimeout(() => {
    try {
      win.print();
    } catch {
      // ignore print dialog cancel
    }
  }, 300);
  return true;
}
