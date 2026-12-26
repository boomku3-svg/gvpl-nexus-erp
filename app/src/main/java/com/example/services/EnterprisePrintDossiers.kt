package com.example.services

import android.content.Context
import com.example.data.CompanyInfo
import com.example.data.EnterpriseEngines
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.FinanceVoucherRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.Phase3Engines
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.SerialSf7AndTraceEngine
import com.example.data.MrpRunSnapshot
import com.example.data.TraceabilityDossier360
import com.example.data.ValveSerialRecord
import org.json.JSONObject
import java.util.Locale

object EnterprisePrintDossiers {

    private const val TOKEN_LETTERHEAD_URI = "__GVPL_LETTERHEAD_DATA_URI__"
    private const val TOKEN_WATERMARK_URI = "__GVPL_WATERMARK_DATA_URI__"

    private fun esc(v: String?): String = (v ?: "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun wrapDossier(
        title: String,
        docTitle: String,
        docNo: String,
        docDate: String,
        company: CompanyInfo,
        bodyHtml: String
    ): String = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8" />
        <title>${esc(title)}</title>
        <style>
          @page { size: A4 portrait; margin: 10mm; }
          * { box-sizing: border-box; }
          body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 10.5px; margin: 0; background: #fff; }
          .sheet { position: relative; border: 1.5px solid #1e293b; min-height: 274mm; display: flex; flex-direction: column; overflow: hidden; }
          .gvpl-lh { width: 100%; border-bottom: 1.5px solid #1e293b; padding: 3px 6px; }
          .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
          .title-bar { display: flex; justify-content: space-between; align-items: center; background: #f1f5f9; border-bottom: 1.5px solid #1e293b; padding: 6px 12px; font-weight: 700; }
          .doc-title { font-size: 12.5px; letter-spacing: 0.4px; text-transform: uppercase; color: #0f172a; }
          .body-area { position: relative; flex: 1; padding: 10px 12px; }
          .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
          .gvpl-wm img { width: 65%; max-width: 420px; opacity: 0.08; transform: rotate(-22deg); }
          .content-front { position: relative; z-index: 1; }
          table { width: 100%; border-collapse: collapse; margin-bottom: 9px; background: transparent; }
          th, td { border: 1px solid #475569; padding: 4.5px 6px; text-align: left; vertical-align: top; }
          th { background: rgba(241, 245, 249, 0.9); font-weight: 700; font-size: 9.5px; color: #0f172a; }
          .sec-h { font-size: 11px; font-weight: 800; color: #0f172a; background: #e2e8f0; padding: 4px 8px; border-left: 3px solid #1d4ed8; margin: 8px 0 4px; text-transform: uppercase; }
          .r { text-align: right; } .c { text-align: center; } .b { font-weight: 700; } .mono { font-family: "Courier New", monospace; }
          .pass { color: #15803d; font-weight: 800; } .fail { color: #b91c1c; font-weight: 800; }
          .sign-grid { display: grid; grid-template-columns: 1fr 1fr 1fr; border-top: 1.5px solid #1e293b; }
          .sign-cell { padding: 34px 10px 8px; text-align: center; font-weight: 700; font-size: 10px; }
          .sign-cell + .sign-cell { border-left: 1px solid #94a3b8; }
        </style>
        </head>
        <body>
          <div class="sheet">
            <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
            <div class="title-bar">
              <div class="doc-title">${esc(docTitle)}</div>
              <div class="mono">Doc: <strong>${esc(docNo)}</strong> | Date: ${esc(docDate)}</div>
            </div>
            <div class="body-area">
              <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
              <div class="content-front">$bodyHtml</div>
            </div>
            <div class="sign-grid">
              <div class="sign-cell">Prepared By</div>
              <div class="sign-cell">QA / TPI Verified By</div>
              <div class="sign-cell" style="padding:8px 10px;">${Phase3Engines.buildSignatureAndSealHtml(company, "For,")}</div>
            </div>
          </div>
        </body>
        </html>
    """.trimIndent()

    fun printSf7JobCardDossier(context: Context, prc: PrcRecord, serials: List<ValveSerialRecord>, company: CompanyInfo) {
        val stageHeaders = SerialSf7AndTraceEngine.SF7_STAGE_DEFS.joinToString("") { st ->
            """<th class="c">${esc(st.shortLabel)}<br/><span class="mono">${st.sfCode}</span></th>"""
        }
        val rows = serials.joinToString("") { s ->
            val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
            val count = SerialSf7AndTraceEngine.completedStagesFromSfCode(sf7.sfCode)
            val cells = SerialSf7AndTraceEngine.SF7_STAGE_DEFS.indices.joinToString("") { i ->
                """<td class="c b">${if (i < count) "DONE" else "-"}</td>"""
            }
            """<tr>
                <td class="mono b">${esc(s.serialNo)}</td>
                <td class="mono">${esc(s.bodyHeatNo.ifBlank { "-" })} / ${esc(s.bonnetHeatNo.ifBlank { "-" })}</td>
                <td class="mono b">${esc(sf7.sfCode)}</td>
                <td class="c">${esc(sf7.warehouse.id)}</td>
                $cells
            </tr>"""
        }.ifBlank { """<tr><td colspan="11" class="c">No serialized valves attached yet.</td></tr>""" }

        val body = """
            <table>
              <tr><th>PRC No.</th><td class="mono b">${esc(prc.prcNo)}</td><th>SO No.</th><td class="mono b">${esc(prc.soNo.ifBlank { "-" })}</td></tr>
              <tr><th>Customer</th><td class="b">${esc(prc.customerName.ifBlank { "SELF" })}</td><th>Product</th><td class="b">${esc(prc.productName)}</td></tr>
              <tr><th>Route / Qty</th><td>${esc(prc.valveCategory)} / ${prc.qty} NOS</td><th>Heat / Batch</th><td class="mono">${esc(prc.heatNo.ifBlank { "-" })} / ${esc(prc.batchNo.ifBlank { "-" })}</td></tr>
            </table>
            <div class="sec-h">7-Bit Binary SF-Code Serial Progression Matrix</div>
            <table>
              <thead><tr><th>Serial No.</th><th>Body / Bonnet Heat</th><th>SF-Code</th><th>Warehouse</th>$stageHeaders</tr></thead>
              <tbody>$rows</tbody>
            </table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "SF7_${prc.prcNo}", wrapDossier("SF-Code Job Card ${prc.prcNo}", "7-Stage SF-Code Process Route & Serial Card", prc.prcNo, prc.prcDate, company, body))
    }

    fun printApi598AndHeatCorrelation(context: Context, serials: List<ValveSerialRecord>, qcs: List<QcRecord>, company: CompanyInfo, docRef: String) {
        val rows = serials.joinToString("") { s ->
            val hydroQc = qcs.firstOrNull { it.testCategory == "HYDRO_PNEUMATIC" && it.detailsJson.contains(s.serialNo) }
            val gaugeId = runCatching { JSONObject(hydroQc?.detailsJson.orEmpty().ifBlank { "{}" }).optString("calibrationGaugeId", "-") }.getOrDefault("-").ifBlank { "-" }
            val cls = if (s.hydroResult == "PASS") "pass" else "fail"
            """<tr>
                <td class="mono b">${esc(s.serialNo)}</td>
                <td class="mono">${esc(s.bodyHeatNo.ifBlank { "-" })}</td>
                <td class="mono">${esc(s.bonnetHeatNo.ifBlank { "-" })}</td>
                <td class="mono">${esc(s.trimHeatNo.ifBlank { "-" })}</td>
                <td class="r mono">${fmt2(s.shellTestBar)}</td>
                <td class="r mono">${fmt2(s.seatTestBar)}</td>
                <td class="r mono">${fmt2(if (s.airTestBar > 0.0) s.airTestBar else 6.0)}</td>
                <td class="mono">${esc(gaugeId)}</td>
                <td class="c $cls">${esc(s.hydroResult)}</td>
                <td class="mono">${esc(s.mtcNo.ifBlank { "-" })}</td>
            </tr>"""
        }.ifBlank { """<tr><td colspan="10" class="c">No serial test records.</td></tr>""" }

        val body = """
            <div class="sec-h">API 598 / EN 12266 Pressure Testing & EN 10204 3.1 Heat Correlation</div>
            <table>
              <thead><tr><th>Serial No.</th><th>Body Heat</th><th>Bonnet Heat</th><th>Trim Heat</th><th>Shell (Bar)</th><th>Seat (Bar)</th><th>Air (Bar)</th><th>Gauge ID</th><th>Result</th><th>MTC No.</th></tr></thead>
              <tbody>$rows</tbody>
            </table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "API598_$docRef", wrapDossier("API 598 Chart $docRef", "API 598 Test Report & Heat MTC Correlation", docRef, "-", company, body))
    }

    fun printReturnableSubcontractDc(context: Context, challan: OutsourceChallanRecord, company: CompanyInfo) {
        val sco = EnterpriseUpgradeEngine.parseOutsourceScoMeta(challan)
        val dcNo = sco.dcNo.ifBlank { challan.challanNo }
        val body = """
            <table>
              <tr><th>Subcontract Vendor</th><td class="b">${esc(challan.vendorName)}</td><th>Returnable DC No.</th><td class="mono b">${esc(dcNo)}</td></tr>
              <tr><th>SCO Reference</th><td class="mono">${esc(sco.scoNo.ifBlank { challan.challanNo })}</td><th>SO / MRP Ref</th><td class="mono">${esc(sco.salesOrderRef.ifBlank { "-" })} / ${esc(sco.mrpRef.ifBlank { "-" })}</td></tr>
              <tr><th>PRC No.</th><td class="mono">${esc(challan.prcNo.ifBlank { "-" })}</td><th>SAC Code / GST</th><td class="mono">${esc(sco.sacCode)} / ${sco.gstPercent}%</td></tr>
              <tr><th>Job-Work Process</th><td class="b">${esc(challan.processName)}</td><th>Target Return Date</th><td class="mono">${esc(challan.deliveryDate.ifBlank { "-" })}</td></tr>
            </table>
            <div class="sec-h">Returnable Material & Conversion Dispatch Schedule</div>
            <table>
              <thead><tr><th>Item Description</th><th>Grade / Heat</th><th>Qty Sent</th><th>Job-Work Rate</th><th>Mat. Value</th><th>GRN-SC Accounted</th></tr></thead>
              <tbody>
                <tr>
                  <td class="b">${esc(challan.productName)} (${esc(challan.descriptionOfGoods.ifBlank { "For Job-Work" })})</td>
                  <td class="mono">${esc(challan.materialGrade.ifBlank { "-" })} / ${esc(sco.lotHeatNo.ifBlank { challan.batchNo.ifBlank { "-" } })}</td>
                  <td class="r mono b">${fmt2(challan.challanQty)} NOS</td>
                  <td class="r mono">${fmt2(challan.rate)}</td>
                  <td class="r mono">${fmt2(challan.materialValue)}</td>
                  <td class="mono">Proc: ${sco.processedQty} | Unproc: ${sco.unprocessedQty} | Scrap: ${sco.declaredScrapQty} | Sample: ${sco.cutSampleQty}</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "DC_$dcNo", wrapDossier("Returnable DC $dcNo", "Returnable Subcontract Conversion Delivery Challan", dcNo, challan.challanDate, company, body))
    }

    fun printTaxInvoiceWithPickedSerials(context: Context, voucher: FinanceVoucherRecord, serials: List<ValveSerialRecord>, company: CompanyInfo) {
        val meta = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(voucher)
        val lines = EnterpriseEngines.parseVoucherLines(voucher.itemsJson)
        val lineRows = lines.mapIndexed { idx, ln ->
            """<tr>
                <td class="c">${idx + 1}</td>
                <td class="b">${esc(ln.itemName)}</td>
                <td class="mono">${esc(ln.hsnCode)}</td>
                <td class="r mono">${fmt2(ln.qty)} ${esc(ln.uom)}</td>
                <td class="r mono">${fmt2(ln.rate)}</td>
                <td class="r mono">${String.format(Locale.US, "%.1f", ln.gstPercent)}%</td>
                <td class="r mono b">${fmt2(ln.qty * ln.rate)}</td>
            </tr>"""
        }.joinToString("")

        val serialRows = meta.pickedSerials.joinToString("") { sn ->
            val rec = serials.firstOrNull { it.serialNo == sn }
            """<tr><td class="mono b">${esc(sn)}</td><td class="mono">${esc(rec?.bodyHeatNo?.ifBlank { "-" } ?: "-")}</td><td class="mono">${esc(rec?.mtcNo?.ifBlank { "-" } ?: "-")}</td><td class="c">${esc(rec?.hydroResult ?: "PASS")}</td></tr>"""
        }.ifBlank { """<tr><td colspan="4" class="c">No individual serials allocated to this invoice.</td></tr>""" }

        val taxSum = voucher.cgstAmount + voucher.sgstAmount + voucher.igstAmount
        val body = """
            <table>
              <tr><th>Customer</th><td class="b">${esc(voucher.partyName)}</td><th>GSTIN</th><td class="mono">${esc(voucher.partyGstin.ifBlank { "-" })}</td></tr>
              <tr><th>SO Reference</th><td class="mono b">${esc(meta.salesOrderRef.ifBlank { voucher.soOrPoNo.ifBlank { "-" } })}</td><th>E-Way / Vehicle</th><td class="mono">${esc(voucher.ewayBillNo.ifBlank { "-" })} / ${esc(voucher.vehicleNo.ifBlank { "-" })}</td></tr>
            </table>
            <div class="sec-h">Tax Invoice Particulars & Totals</div>
            <table>
              <thead><tr><th>#</th><th>Item Description</th><th>HSN</th><th>Qty</th><th>Rate</th><th>GST %</th><th>Taxable Amt</th></tr></thead>
              <tbody>$lineRows</tbody>
              <tfoot>
                <tr><th colspan="6" class="r">Sub Total</th><th class="r mono">${fmt2(voucher.subTotal)}</th></tr>
                <tr><th colspan="6" class="r">CGST + SGST + IGST</th><th class="r mono">${fmt2(taxSum)}</th></tr>
                <tr><th colspan="6" class="r">Grand Invoice Total (${esc(voucher.currency.ifBlank { "INR" })})</th><th class="r mono b">${fmt2(voucher.netAmount)}</th></tr>
              </tfoot>
            </table>
            <div class="sec-h">Picked FG Valve Serials & Gate Pass Verification (${meta.pickedSerials.size} Nos)</div>
            <table>
              <thead><tr><th>Serial No.</th><th>Body Heat No.</th><th>MTC Certificate</th><th>API 598 Status</th></tr></thead>
              <tbody>$serialRows</tbody>
            </table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "INV_${voucher.voucherNo}", wrapDossier("Tax Invoice ${voucher.voucherNo}", "GST Tax Invoice & Serialized Gate Pass", voucher.voucherNo, voucher.voucherDate, company, body))
    }

    fun print360TraceabilityDossier(context: Context, dossier: TraceabilityDossier360, company: CompanyInfo) {
        val soRows = dossier.salesSection.salesOrders.joinToString("") { s ->
            """<tr><td class="mono b">${esc(s.docNo)}</td><td>${esc(s.customerName)}</td><td class="mono">${esc(s.docDate)}</td><td class="mono">${esc(s.deliveryDate)}</td><td>${esc(s.status)}</td></tr>"""
        }.ifBlank { """<tr><td colspan="5" class="c">None</td></tr>""" }

        val rawRows = dossier.procurementAndRawSection.storeTxns.joinToString("") { t ->
            """<tr><td class="mono b">${esc(t.docNo)}</td><td>${esc(t.txnType)}</td><td>${esc(t.itemName)}</td><td class="mono">${esc(t.heatBatchNo.ifBlank { "-" })}</td><td class="r mono">${t.qty}</td><td>${esc(t.location)}</td></tr>"""
        }.ifBlank { """<tr><td colspan="6" class="c">None</td></tr>""" }

        val subRows = dossier.subcontractSection.challans.joinToString("") { c ->
            val m = EnterpriseUpgradeEngine.parseOutsourceScoMeta(c)
            """<tr><td class="mono b">${esc(m.scoNo.ifBlank { c.challanNo })}</td><td>${esc(c.vendorName)}</td><td>${esc(c.processName)}</td><td class="r mono">${c.challanQty}</td><td class="mono">P:${m.processedQty} U:${m.unprocessedQty} S:${m.declaredScrapQty} C:${m.cutSampleQty}</td></tr>"""
        }.ifBlank { """<tr><td colspan="5" class="c">None</td></tr>""" }

        val serRows = dossier.fgAndDispatchSection.serials.joinToString("") { s ->
            val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
            """<tr><td class="mono b">${esc(s.serialNo)}</td><td class="mono b">${esc(sf7.sfCode)}</td><td>${esc(sf7.warehouse.id)}</td><td class="mono">${esc(s.bodyHeatNo.ifBlank { "-" })}</td><td class="c">${esc(s.hydroResult)} / ${esc(s.finalResult)}</td><td class="mono">${esc(s.invoiceNo.ifBlank { "-" })}</td></tr>"""
        }.ifBlank { """<tr><td colspan="6" class="c">None</td></tr>""" }

        val body = """
            <div class="sec-h">1. Sales & Customer Order (${if (dossier.salesSection.isIbr) "IBR REGULATED" else "STANDARD"})</div>
            <table><thead><tr><th>SO No.</th><th>Customer</th><th>SO Date</th><th>Delivery</th><th>Status</th></tr></thead><tbody>$soRows</tbody></table>
            <div class="sec-h">2. Procurement, Store Receipts & Heat Numbers (${esc(dossier.procurementAndRawSection.heatNumbers.joinToString(", ").ifBlank { "-" })})</div>
            <table><thead><tr><th>Doc No.</th><th>Type</th><th>Item</th><th>Heat/Lot</th><th>Qty</th><th>Warehouse</th></tr></thead><tbody>$rawRows</tbody></table>
            <div class="sec-h">3. Subcontract Job-Work & 4-Bucket Offset</div>
            <table><thead><tr><th>SCO No.</th><th>Vendor</th><th>Process</th><th>Sent</th><th>GRN-SC Buckets</th></tr></thead><tbody>$subRows</tbody></table>
            <div class="sec-h">4 & 5. Serialized Genealogy, 7-Bit SF-Code & Dispatch</div>
            <table><thead><tr><th>Serial No.</th><th>SF-Code</th><th>Warehouse</th><th>Heat No.</th><th>API 598 / Final</th><th>Invoice</th></tr></thead><tbody>$serRows</tbody></table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "TRACE360_${dossier.query}", wrapDossier("360 Traceability ${dossier.query}", "360-Degree Valve Manufacturing Traceability Dossier", dossier.query.ifBlank { "TRACE-360" }, "-", company, body))
    }

    fun printMrpActionPlanDossier(context: Context, run: MrpRunSnapshot, company: CompanyInfo) {
        val rows = run.plannedLines.joinToString("") { ln ->
            """<tr>
                <td class="mono b">${esc(ln.segregation)}</td>
                <td>${esc(ln.executionType)}</td>
                <td class="mono">${esc(ln.salesOrderRef.ifBlank { "-" })}</td>
                <td class="b">${esc(ln.itemName)}</td>
                <td class="r mono">${fmt2(ln.grossReqQty)} ${esc(ln.uom)}</td>
                <td class="r mono">${fmt2(ln.freeStockQty)} / ${fmt2(ln.openPoQty)}</td>
                <td class="r mono b">${fmt2(ln.netShortageQty)}</td>
                <td class="mono">${esc(ln.plannedStartDate)} -> ${esc(ln.requiredDate)}</td>
                <td class="mono">${esc(ln.releasedDocNo.ifBlank { "-" })}</td>
            </tr>"""
        }.ifBlank { """<tr><td colspan="9" class="c">No planned MRP lines.</td></tr>""" }

        val body = """
            <table>
              <tr><th>MRP Run No.</th><td class="mono b">${esc(run.mrpNo)}</td><th>Unit / Cut-off</th><td class="mono">${esc(run.unitName)} / ${esc(run.cutOffDate)}</td></tr>
              <tr><th>Approval State</th><td class="b">${esc(run.approvalState)}</td><th>SO Demand Refs</th><td class="mono">${esc(run.soRefsSummary.ifBlank { "-" })}</td></tr>
              <tr><th>Released PRs</th><td class="mono">${esc(run.releasedPrNos.joinToString(", ").ifBlank { "-" })}</td><th>Released PRCs</th><td class="mono">${esc(run.releasedPrcNos.joinToString(", ").ifBlank { "-" })}</td></tr>
            </table>
            <div class="sec-h">Backward-Scheduled PO & Manufacturing Action Plan (${run.plannedLines.size} Lines)</div>
            <table>
              <thead>
                <tr>
                  <th>Type</th><th>Mode</th><th>SO Ref</th><th>Item Name</th><th>Gross Req</th>
                  <th>Free / Open PO</th><th>Net Short</th><th>Start -> Due</th><th>Released Doc</th>
                </tr>
              </thead>
              <tbody>$rows</tbody>
            </table>
        """.trimIndent()
        PrintAndExportService.printHtmlDocument(context, "MRP_${run.mrpNo}", wrapDossier("MRP Action Plan ${run.mrpNo}", "Order-Wise Backward MRP Action Plan", run.mrpNo, run.runDate, company, body))
    }
}
