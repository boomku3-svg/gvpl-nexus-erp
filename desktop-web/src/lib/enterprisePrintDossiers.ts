import type { CompanyInfo, FinanceVoucherRecord, OutsourceChallanRecord, PrcRecord, QcRecord, SalesDocRecord, ValveSerialRecord } from '../types/erp';
import { buildSignatureAndSealHtml } from './phase3Engines';
import { GVPL_BRAND_PRINT_CSS, gvplLetterheadHtml, gvplWatermarkHtml, openBrandedPrintPopup } from './gvplPrintBrand';
import { inferSf7FromSerial, parseInvoiceGovernanceMeta, parseOutsourceScoMeta } from './enterpriseUpgradeEngine';
import { completedStagesFromSfCode, SF7_STAGE_DEFS, type TraceabilityDossier360 } from './serialSf7AndTraceEngine';
import type { MrpRunSnapshot } from './mrpAndBomTreeEngine';
import { parseVoucherLines } from './enterpriseEngines';

function esc(v: unknown): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function wrapDossier(title: string, docTitle: string, docNo: string, docDate: string, company: CompanyInfo | null, bodyHtml: string): string {
  return `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<title>${esc(title)}</title>
<style>
  @page { size: A4 portrait; margin: 10mm; }
  * { box-sizing: border-box; }
  body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 10.5px; margin: 0; background: #fff; }
  .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; overflow: hidden; }
  ${GVPL_BRAND_PRINT_CSS}
  .title-bar { display: flex; justify-content: space-between; align-items: center; background: #f1f5f9; border-bottom: 1.5px solid #1e293b; padding: 6px 12px; font-weight: 700; }
  .doc-title { font-size: 12.5px; letter-spacing: 0.4px; text-transform: uppercase; color: #0f172a; }
  .body-area { position: relative; flex: 1; padding: 10px 12px; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 9px; background: transparent; }
  th, td { border: 1px solid #475569; padding: 4.5px 6px; text-align: left; vertical-align: top; }
  th { background: rgba(241, 245, 249, 0.9); font-weight: 700; font-size: 9.5px; color: #0f172a; }
  .sec-h { font-size: 11px; font-weight: 800; color: #0f172a; background: #e2e8f0; padding: 4px 8px; border-left: 3px solid #1d4ed8; margin: 8px 0 4px; text-transform: uppercase; }
  .r { text-align: right; } .c { text-align: center; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
  .pass { color: #15803d; font-weight: 800; } .fail { color: #b91c1c; font-weight: 800; }
  .sign-grid { display: grid; grid-template-columns: 1fr 1fr 1fr; border-top: 1.5px solid #1e293b; }
  .sign-cell { padding: 34px 10px 8px; text-align: center; font-weight: 700; font-size: 10px; }
  .sign-cell + .sign-cell { border-left: 1px solid #94a3b8; }
  @media print { body { -webkit-print-color-adjust: exact; print-color-adjust: exact; } }
</style>
</head>
<body>
  <div class="sheet">
    ${gvplLetterheadHtml()}
    <div class="title-bar">
      <div class="doc-title">${esc(docTitle)}</div>
      <div class="mono">Doc: <strong>${esc(docNo)}</strong> | Date: ${esc(docDate)}</div>
    </div>
    <div class="body-area">
      ${gvplWatermarkHtml()}
      <div class="gvpl-content-above">${bodyHtml}</div>
    </div>
    <div class="sign-grid">
      <div class="sign-cell">Prepared By</div>
      <div class="sign-cell">QA / TPI Verified By</div>
      <div class="sign-cell" style="padding:8px 10px;">${buildSignatureAndSealHtml(company, 'For,')}</div>
    </div>
  </div>
</body>
</html>`;
}

// 1. 7-Stage SF-Code Serial Job Card
export function printSf7JobCardDossier(prc: PrcRecord, serials: ValveSerialRecord[], company: CompanyInfo | null): void {
  const stageHeaders = SF7_STAGE_DEFS.map((st) => `<th class="c">${esc(st.shortLabel)}<br/><span class="mono">${st.sfCode}</span></th>`).join('');
  const rows = serials
    .map((s) => {
      const sf7 = inferSf7FromSerial(s);
      const count = completedStagesFromSfCode(sf7.sfCode);
      const cells = SF7_STAGE_DEFS.map((_, i) => `<td class="c b">${i < count ? 'DONE' : '-'}</td>`).join('');
      return `<tr>
        <td class="mono b">${esc(s.serialNo)}</td>
        <td class="mono">${esc(s.bodyHeatNo || '-')} / ${esc(s.bonnetHeatNo || '-')}</td>
        <td class="mono b">${esc(sf7.sfCode)}</td>
        <td class="c">${esc(sf7.warehouse)}</td>
        ${cells}
      </tr>`;
    })
    .join('');

  const body = `
    <table>
      <tr><th>PRC No.</th><td class="mono b">${esc(prc.prcNo)}</td><th>SO No.</th><td class="mono b">${esc(prc.soNo || '-')}</td></tr>
      <tr><th>Customer</th><td class="b">${esc(prc.customerName || 'SELF')}</td><th>Product</th><td class="b">${esc(prc.productName)}</td></tr>
      <tr><th>Route / Qty</th><td>${esc(prc.valveCategory)} / ${Number(prc.qty || 0)} NOS</td><th>Heat / Batch</th><td class="mono">${esc(prc.heatNo || '-')} / ${esc(prc.batchNo || '-')}</td></tr>
    </table>
    <div class="sec-h">7-Bit Binary SF-Code Serial Progression Matrix</div>
    <table>
      <thead><tr><th>Serial No.</th><th>Body / Bonnet Heat</th><th>SF-Code</th><th>Warehouse</th>${stageHeaders}</tr></thead>
      <tbody>${rows || '<tr><td colspan="11" class="c">No serialized valves attached yet.</td></tr>'}</tbody>
    </table>
  `;
  openBrandedPrintPopup(wrapDossier(`SF-Code Job Card ${prc.prcNo}`, '7-Stage SF-Code Process Route & Serial Card', prc.prcNo, prc.prcDate, company, body), `SF7 ${prc.prcNo}`);
}

// 2. API 598 Test Report & Heat MTC Correlation Chart
export function printApi598AndHeatCorrelation(serials: ValveSerialRecord[], qcs: QcRecord[], company: CompanyInfo | null, docRef: string): void {
  const rows = serials
    .map((s) => {
      const hydroQc = qcs.find((q) => q.testCategory === 'HYDRO_PNEUMATIC' && q.detailsJson?.includes(s.serialNo));
      let gaugeId = '-';
      if (hydroQc?.detailsJson) {
        try {
          gaugeId = String(JSON.parse(hydroQc.detailsJson).calibrationGaugeId || '-');
        } catch {
          // ignore
        }
      }
      return `<tr>
        <td class="mono b">${esc(s.serialNo)}</td>
        <td class="mono">${esc(s.bodyHeatNo || '-')}</td>
        <td class="mono">${esc(s.bonnetHeatNo || '-')}</td>
        <td class="mono">${esc(s.trimHeatNo || '-')}</td>
        <td class="r mono">${Number(s.shellTestBar || 0).toFixed(1)}</td>
        <td class="r mono">${Number(s.seatTestBar || 0).toFixed(1)}</td>
        <td class="r mono">${Number(s.airTestBar || 6).toFixed(1)}</td>
        <td class="mono">${esc(gaugeId)}</td>
        <td class="c ${s.hydroResult === 'PASS' ? 'pass' : 'fail'}">${esc(s.hydroResult)}</td>
        <td class="mono">${esc(s.mtcNo || '-')}</td>
      </tr>`;
    })
    .join('');

  const body = `
    <div class="sec-h">API 598 / EN 12266 Pressure Testing & EN 10204 3.1 Heat Correlation</div>
    <table>
      <thead>
        <tr>
          <th>Serial No.</th><th>Body Heat</th><th>Bonnet Heat</th><th>Trim Heat</th>
          <th>Shell (Bar)</th><th>Seat (Bar)</th><th>Air (Bar)</th><th>Gauge ID</th><th>Result</th><th>MTC No.</th>
        </tr>
      </thead>
      <tbody>${rows || '<tr><td colspan="10" class="c">No serial test records.</td></tr>'}</tbody>
    </table>
  `;
  openBrandedPrintPopup(wrapDossier(`API 598 Chart ${docRef}`, 'API 598 Test Report & Heat MTC Correlation', docRef, '-', company, body), `API598 ${docRef}`);
}

// 3. Returnable Subcontract Conversion Delivery Challan
export function printReturnableSubcontractDc(challan: OutsourceChallanRecord, company: CompanyInfo | null): void {
  const sco = parseOutsourceScoMeta(challan);
  const body = `
    <table>
      <tr><th>Subcontract Vendor</th><td class="b">${esc(challan.vendorName)}</td><th>Returnable DC No.</th><td class="mono b">${esc(sco.dcNo || challan.challanNo)}</td></tr>
      <tr><th>SCO Reference</th><td class="mono">${esc(sco.scoNo || challan.challanNo)}</td><th>SO / MRP Ref</th><td class="mono">${esc(sco.salesOrderRef || '-')} / ${esc(sco.mrpRef || '-')}</td></tr>
      <tr><th>PRC No.</th><td class="mono">${esc(challan.prcNo || '-')}</td><th>SAC Code / GST</th><td class="mono">${esc(sco.sacCode)} / ${sco.gstPercent}%</td></tr>
      <tr><th>Job-Work Process</th><td class="b">${esc(challan.processName)}</td><th>Target Return Date</th><td class="mono">${esc(challan.deliveryDate || '-')}</td></tr>
    </table>
    <div class="sec-h">Returnable Material & Conversion Dispatch Schedule</div>
    <table>
      <thead><tr><th>Item Description</th><th>Grade / Heat</th><th>Qty Sent</th><th>Job-Work Rate</th><th>Mat. Value</th><th>GRN-SC Accounted</th></tr></thead>
      <tbody>
        <tr>
          <td class="b">${esc(challan.productName)} (${esc(challan.descriptionOfGoods || 'For Job-Work')})</td>
          <td class="mono">${esc(challan.materialGrade || '-')} / ${esc(sco.lotHeatNo || challan.batchNo || '-')}</td>
          <td class="r mono b">${Number(challan.challanQty || 0).toFixed(2)} NOS</td>
          <td class="r mono">${Number(challan.rate || 0).toFixed(2)}</td>
          <td class="r mono">${Number(challan.materialValue || 0).toFixed(2)}</td>
          <td class="mono">Proc: ${sco.processedQty} | Unproc: ${sco.unprocessedQty} | Scrap: ${sco.declaredScrapQty} | Sample: ${sco.cutSampleQty}</td>
        </tr>
      </tbody>
    </table>
  `;
  openBrandedPrintPopup(wrapDossier(`Returnable DC ${sco.dcNo || challan.challanNo}`, 'Returnable Subcontract Conversion Delivery Challan', sco.dcNo || challan.challanNo, challan.challanDate, company, body), `DC ${challan.challanNo}`);
}

// 4. GST Tax Invoice + Picked Serials + Gate Pass Bundle
export function printTaxInvoiceWithPickedSerials(voucher: FinanceVoucherRecord, serials: ValveSerialRecord[], company: CompanyInfo | null): void {
  const meta = parseInvoiceGovernanceMeta(voucher);
  const lines = parseVoucherLines(voucher.itemsJson);
  const lineRows = lines
    .map(
      (ln, idx) => `<tr>
        <td class="c">${idx + 1}</td>
        <td class="b">${esc(ln.itemName)}</td>
        <td class="mono">${esc(ln.hsnCode)}</td>
        <td class="r mono">${Number(ln.qty || 0).toFixed(2)} ${esc(ln.uom)}</td>
        <td class="r mono">${Number(ln.rate || 0).toFixed(2)}</td>
        <td class="r mono">${Number(ln.gstPercent || 18).toFixed(1)}%</td>
        <td class="r mono b">${(Number(ln.qty || 0) * Number(ln.rate || 0)).toFixed(2)}</td>
      </tr>`
    )
    .join('');

  const serialRows = meta.pickedSerials
    .map((sn) => {
      const rec = serials.find((s) => s.serialNo === sn);
      return `<tr><td class="mono b">${esc(sn)}</td><td class="mono">${esc(rec?.bodyHeatNo || '-')}</td><td class="mono">${esc(rec?.mtcNo || '-')}</td><td class="c">${esc(rec?.hydroResult || 'PASS')}</td></tr>`;
    })
    .join('');

  const body = `
    <table>
      <tr><th>Customer</th><td class="b">${esc(voucher.partyName)}</td><th>GSTIN</th><td class="mono">${esc(voucher.partyGstin || '-')}</td></tr>
      <tr><th>SO Reference</th><td class="mono b">${esc(meta.salesOrderRef || voucher.soOrPoNo || '-')}</td><th>E-Way / Vehicle</th><td class="mono">${esc(voucher.ewayBillNo || '-')} / ${esc(voucher.vehicleNo || '-')}</td></tr>
    </table>
    <div class="sec-h">Tax Invoice Particulars & Totals</div>
    <table>
      <thead><tr><th>#</th><th>Item Description</th><th>HSN</th><th>Qty</th><th>Rate</th><th>GST %</th><th>Taxable Amt</th></tr></thead>
      <tbody>${lineRows}</tbody>
      <tfoot>
        <tr><th colspan="6" class="r">Sub Total</th><th class="r mono">${Number(voucher.subTotal || 0).toFixed(2)}</th></tr>
        <tr><th colspan="6" class="r">CGST + SGST + IGST</th><th class="r mono">${(Number(voucher.cgstAmount || 0) + Number(voucher.sgstAmount || 0) + Number(voucher.igstAmount || 0)).toFixed(2)}</th></tr>
        <tr><th colspan="6" class="r">Grand Invoice Total (${esc(voucher.currency || 'INR')})</th><th class="r mono b">${Number(voucher.netAmount || 0).toFixed(2)}</th></tr>
      </tfoot>
    </table>
    <div class="sec-h">Picked FG Valve Serials & Gate Pass Verification (${meta.pickedSerials.length} Nos)</div>
    <table>
      <thead><tr><th>Serial No.</th><th>Body Heat No.</th><th>MTC Certificate</th><th>API 598 Status</th></tr></thead>
      <tbody>${serialRows || '<tr><td colspan="4" class="c">No individual serials allocated to this invoice.</td></tr>'}</tbody>
    </table>
  `;
  openBrandedPrintPopup(wrapDossier(`Tax Invoice ${voucher.voucherNo}`, 'GST Tax Invoice & Serialized Gate Pass', voucher.voucherNo, voucher.voucherDate, company, body), `INV ${voucher.voucherNo}`);
}

// 5. 360-Degree Serial Traceability Engineering Dossier
export function print360TraceabilityDossier(dossier: TraceabilityDossier360, company: CompanyInfo | null): void {
  const soRows = dossier.salesSection.salesOrders
    .map((s) => `<tr><td class="mono b">${esc(s.docNo)}</td><td>${esc(s.customerName)}</td><td class="mono">${esc(s.docDate)}</td><td class="mono">${esc(s.deliveryDate)}</td><td>${esc(s.status)}</td></tr>`)
    .join('');
  const rawRows = dossier.procurementAndRawSection.storeTxns
    .map((t) => `<tr><td class="mono b">${esc(t.docNo)}</td><td>${esc(t.txnType)}</td><td>${esc(t.itemName)}</td><td class="mono">${esc(t.heatBatchNo || '-')}</td><td class="r mono">${Number(t.qty || 0)}</td><td>${esc(t.location)}</td></tr>`)
    .join('');
  const subRows = dossier.subcontractSection.challans
    .map((c) => {
      const m = parseOutsourceScoMeta(c);
      return `<tr><td class="mono b">${esc(m.scoNo || c.challanNo)}</td><td>${esc(c.vendorName)}</td><td>${esc(c.processName)}</td><td class="r mono">${c.challanQty}</td><td class="mono">P:${m.processedQty} U:${m.unprocessedQty} S:${m.declaredScrapQty} C:${m.cutSampleQty}</td></tr>`;
    })
    .join('');
  const serRows = dossier.fgAndDispatchSection.serials
    .map((s) => {
      const sf7 = inferSf7FromSerial(s);
      return `<tr><td class="mono b">${esc(s.serialNo)}</td><td class="mono b">${esc(sf7.sfCode)}</td><td>${esc(sf7.warehouse)}</td><td class="mono">${esc(s.bodyHeatNo || '-')}</td><td class="c">${esc(s.hydroResult)} / ${esc(s.finalResult)}</td><td class="mono">${esc(s.invoiceNo || '-')}</td></tr>`;
    })
    .join('');

  const body = `
    <div class="sec-h">1. Sales & Customer Order (${dossier.salesSection.isIbr ? 'IBR REGULATED' : 'STANDARD'})</div>
    <table><thead><tr><th>SO No.</th><th>Customer</th><th>SO Date</th><th>Delivery</th><th>Status</th></tr></thead><tbody>${soRows || '<tr><td colspan="5" class="c">None</td></tr>'}</tbody></table>
    <div class="sec-h">2. Procurement, Store Receipts & Heat Numbers (${esc(dossier.procurementAndRawSection.heatNumbers.join(', ') || '-')})</div>
    <table><thead><tr><th>Doc No.</th><th>Type</th><th>Item</th><th>Heat/Lot</th><th>Qty</th><th>Warehouse</th></tr></thead><tbody>${rawRows || '<tr><td colspan="6" class="c">None</td></tr>'}</tbody></table>
    <div class="sec-h">3. Subcontract Job-Work & 4-Bucket Offset</div>
    <table><thead><tr><th>SCO No.</th><th>Vendor</th><th>Process</th><th>Sent</th><th>GRN-SC Buckets</th></tr></thead><tbody>${subRows || '<tr><td colspan="5" class="c">None</td></tr>'}</tbody></table>
    <div class="sec-h">4 & 5. Serialized Genealogy, 7-Bit SF-Code & Dispatch</div>
    <table><thead><tr><th>Serial No.</th><th>SF-Code</th><th>Warehouse</th><th>Heat No.</th><th>API 598 / Final</th><th>Invoice</th></tr></thead><tbody>${serRows || '<tr><td colspan="6" class="c">None</td></tr>'}</tbody></table>
  `;
  openBrandedPrintPopup(wrapDossier(`360 Traceability ${dossier.query}`, '360-Degree Valve Manufacturing Traceability Dossier', dossier.query || 'TRACE-360', '-', company, body), `360 Trace ${dossier.query}`);
}

// 6. Order-Wise Backward MRP Action Plan
export function printMrpActionPlanDossier(run: MrpRunSnapshot, company: CompanyInfo | null): void {
  const rows = run.plannedLines
    .map(
      (ln) => `<tr>
        <td class="mono b">${esc(ln.segregation)}</td>
        <td>${esc(ln.executionType)}</td>
        <td class="mono">${esc(ln.salesOrderRef || '-')}</td>
        <td class="b">${esc(ln.itemName)}</td>
        <td class="r mono">${Number(ln.grossReqQty || 0).toFixed(2)} ${esc(ln.uom)}</td>
        <td class="r mono">${Number(ln.freeStockQty || 0).toFixed(2)} / ${Number(ln.openPoQty || 0).toFixed(2)}</td>
        <td class="r mono b">${Number(ln.netShortageQty || 0).toFixed(2)}</td>
        <td class="mono">${esc(ln.plannedStartDate)} -> ${esc(ln.requiredDate)}</td>
        <td class="mono">${esc(ln.releasedDocNo || '-')}</td>
      </tr>`
    )
    .join('');

  const body = `
    <table>
      <tr><th>MRP Run No.</th><td class="mono b">${esc(run.mrpNo)}</td><th>Unit / Cut-off</th><td class="mono">${esc(run.unitName)} / ${esc(run.cutOffDate)}</td></tr>
      <tr><th>Approval State</th><td class="b">${esc(run.approvalState)}</td><th>SO Demand Refs</th><td class="mono">${esc(run.soRefsSummary || '-')}</td></tr>
      <tr><th>Released PRs</th><td class="mono">${esc(run.releasedPrNos.join(', ') || '-')}</td><th>Released PRCs</th><td class="mono">${esc(run.releasedPrcNos.join(', ') || '-')}</td></tr>
    </table>
    <div class="sec-h">Backward-Scheduled PO & Manufacturing Action Plan (${run.plannedLines.length} Lines)</div>
    <table>
      <thead>
        <tr>
          <th>Type</th><th>Mode</th><th>SO Ref</th><th>Item Name</th><th>Gross Req</th>
          <th>Free / Open PO</th><th>Net Short</th><th>Start -> Due</th><th>Released Doc</th>
        </tr>
      </thead>
      <tbody>${rows || '<tr><td colspan="9" class="c">No planned MRP lines.</td></tr>'}</tbody>
    </table>
  `;
  openBrandedPrintPopup(
    wrapDossier(`MRP Action Plan ${run.mrpNo}`, 'Order-Wise Backward MRP Action Plan', run.mrpNo, run.runDate, company, body),
    `MRP ${run.mrpNo}`
  );
}

