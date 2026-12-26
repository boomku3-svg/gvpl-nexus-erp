package com.example.services

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.CompanyInfo
import com.example.data.DispatchRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.QcRecord
import java.io.File
import java.text.DecimalFormat

/**
 * Native Android PDF print sheet generator (PrintManager + clean technical HTML stylesheet)
 * and zero-permission RFC-4180 CSV exporter via FileProvider.
 */
object PrintAndExportService {

    private val numFmt = DecimalFormat("#,##0.00")
    private const val TOKEN_LETTERHEAD_URI = "__GVPL_LETTERHEAD_DATA_URI__"
    private const val TOKEN_WATERMARK_URI = "__GVPL_WATERMARK_DATA_URI__"

    @Volatile
    private var cachedLetterheadUri: String? = null
    @Volatile
    private var cachedWatermarkUri: String? = null

    private fun loadBrandAssetDataUri(context: Context, assetPath: String): String = try {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: Exception) {
        ""
    }

    private fun injectOfficialBrandAssets(context: Context, rawHtml: String): String {
        var html = rawHtml
        if (html.contains(TOKEN_LETTERHEAD_URI)) {
            val uri = cachedLetterheadUri ?: loadBrandAssetDataUri(context, "brand/gvpl_letterhead.png").also {
                if (it.isNotEmpty()) cachedLetterheadUri = it
            }
            html = html.replace(TOKEN_LETTERHEAD_URI, uri)
        }
        if (html.contains(TOKEN_WATERMARK_URI)) {
            val uri = cachedWatermarkUri ?: loadBrandAssetDataUri(context, "brand/gvpl_watermark.png").also {
                if (it.isNotEmpty()) cachedWatermarkUri = it
            }
            html = html.replace(TOKEN_WATERMARK_URI, uri)
        }
        return html
    }

    fun exportCsvAndShare(
        context: Context,
        fileNamePrefix: String,
        headers: List<String>,
        rows: List<List<String>>
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = "${fileNamePrefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}.csv"
            val outFile = File(exportDir, safeName)

            val sb = StringBuilder()
            sb.appendLine(headers.joinToString(",") { escapeCsv(it) })
            rows.forEach { row ->
                sb.appendLine(row.joinToString(",") { escapeCsv(it) })
            }
            outFile.writeText(sb.toString(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "GVPL Nexus ERP Export — $safeName")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Export CSV ($safeName)").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success("Exported $safeName (${rows.size} rows)")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun escapeCsv(value: String): String {
        val cleaned = value.replace("\r\n", " ").replace("\r", " ").replace("\n", " ")
        val isNum = cleaned.trim().matches(Regex("^-?\\d+(\\.\\d+)?$"))
        val safe = if (!isNum && cleaned.isNotEmpty() && cleaned[0] in charArrayOf('=', '+', '-', '@', '\t')) {
            "'$cleaned"
        } else {
            cleaned
        }
        return if (safe.contains(",") || safe.contains("\"")) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }

    fun printHtmlDocument(context: Context, jobTitle: String, htmlContent: String) {
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false

            override fun onPageFinished(view: WebView, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    ?: return
                val adapter = view.createPrintDocumentAdapter(jobTitle)
                printManager.print(
                    jobTitle,
                    adapter,
                    PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .build()
                )
            }
        }
        val resolvedHtml = injectOfficialBrandAssets(context, htmlContent)
        webView.loadDataWithBaseURL(null, resolvedHtml, "text/html", "UTF-8", null)
    }

    private fun baseHeader(company: CompanyInfo, docTitle: String, docNo: String, docDate: String): String = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8" />
        <style>
          @page { size: A4 portrait; margin: 10mm; }
          * { box-sizing: border-box; }
          body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; color: #111827; font-size: 11px; margin: 0; padding: 10px; background: #FFFFFF; }
          .sheet-wrap { border: 1.5px solid #1E293B; background: #FFFFFF; }
          .gvpl-lh { width: 100%; background: #FFFFFF; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1E293B; }
          .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
          .docbar { display: flex; justify-content: space-between; align-items: center; padding: 6px 10px; background: #F1F5F9; border-bottom: 1.5px solid #1E293B; }
          .doctitle { font-size: 13px; font-weight: 800; color: #0F172A; text-transform: uppercase; letter-spacing: 0.4px; }
          .meta { font-variant-numeric: tabular-nums; font-size: 10.5px; color: #1E293B; }
          .sheet-body { position: relative; padding: 10px; min-height: 200mm; }
          .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; overflow: hidden; }
          .gvpl-wm img { width: 68%; max-width: 430px; height: auto; opacity: 0.085; transform: rotate(-22deg); object-fit: contain; }
          .sheet-content { position: relative; z-index: 1; }
          table { width: 100%; border-collapse: collapse; margin-top: 8px; font-variant-numeric: tabular-nums; }
          th, td { border: 1px solid #475569; padding: 5.5px 7px; text-align: left; }
          th { background: rgba(241, 245, 249, 0.92); font-weight: 700; color: #0F172A; }
          .num { text-align: right; font-variant-numeric: tabular-nums; }
          .badge-pass { color: #15803D; font-weight: 700; }
          .badge-fail { color: #991B1B; font-weight: 700; }
          .sign-grid { display: flex; justify-content: space-between; margin-top: 32px; }
          .sign-box { width: 30%; border-top: 1px solid #475569; padding-top: 6px; text-align: center; font-size: 10px; font-weight: 600; color: #334155; }
        </style>
        </head>
        <body>
        <div class="sheet-wrap">
          <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
          <div class="docbar">
            <div class="doctitle">${escapeHtml(docTitle)}</div>
            <div class="meta">Doc No: <b>${escapeHtml(docNo)}</b> &nbsp;|&nbsp; Date: ${escapeHtml(docDate)} &nbsp;|&nbsp; FY: ${escapeHtml(company.financialYear)}</div>
          </div>
          <div class="sheet-body">
            <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
            <div class="sheet-content">
    """.trimIndent()

    private fun baseFooter(): String = """
            <div class="sign-grid">
              <div class="sign-box">Prepared By</div>
              <div class="sign-box">QA / QC Verified By</div>
              <div class="sign-box">Authorised Signatory (GVPL)</div>
            </div>
            </div>
          </div>
        </div>
        </body></html>
    """.trimIndent()

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun buildPrcSheetHtml(company: CompanyInfo, prc: PrcRecord): String = buildString {
        append(baseHeader(company, "PROCESS ROUTE CARD (PRC)", prc.prcNo, prc.prcDate))
        append("""
            <table>
              <tr><th>Customer</th><td>${escapeHtml(prc.customerName)}</td><th>SO / Cust PO</th><td>${escapeHtml(prc.soNo)} / ${escapeHtml(prc.custPoNo)}</td></tr>
              <tr><th>Product / Valve</th><td colspan="3"><b>${escapeHtml(prc.productName)}</b></td></tr>
              <tr><th>Valve Route</th><td>${escapeHtml(prc.valveCategory)} (${escapeHtml(prc.mfgRoute)})</td><th>Batch / Heat No.</th><td>${escapeHtml(prc.batchNo)} / ${escapeHtml(prc.heatNo)}</td></tr>
              <tr><th>Order Qty</th><td class="num">${numFmt.format(prc.qty)}</td><th>Target Date</th><td>${escapeHtml(prc.targetDate)}</td></tr>
              <tr><th>Current Stage</th><td><b>${escapeHtml(prc.currentStage)}</b></td><th>Status</th><td>${escapeHtml(prc.status)}</td></tr>
              <tr><th>Production Instructions</th><td colspan="3">${escapeHtml(prc.instruction.ifBlank { "Standard GVPL API 598 / ASME B16.34 workmanship" })}</td></tr>
            </table>
            <table>
              <tr><th>#</th><th>Process Stage</th><th>Operator</th><th>Accept Qty</th><th>Rej Qty</th><th>QC Sign</th></tr>
        """.trimIndent())
        val route = if (prc.valveCategory == "CAST") com.example.data.ErpConstants.CAST_VALVE_ROUTE else com.example.data.ErpConstants.FORGED_VALVE_ROUTE
        route.forEachIndexed { i, stage ->
            val marker = if (stage.equals(prc.currentStage, true)) "<b>${escapeHtml(stage)} (ACTIVE)</b>" else escapeHtml(stage)
            append("<tr><td>${i + 1}</td><td>$marker</td><td></td><td></td><td></td><td></td></tr>")
        }
        append("</table>")
        append(baseFooter())
    }

    fun buildQcCertificateHtml(company: CompanyInfo, qc: QcRecord): String = buildString {
        append(baseHeader(company, "VALVE INSPECTION & TEST CERTIFICATE", qc.reportNo, qc.inspectionDate))
        val cls = if (qc.result == "PASS") "badge-pass" else "badge-fail"
        append("""
            <table>
              <tr><th>Customer</th><td>${escapeHtml(qc.customerName)}</td><th>PRC / Batch No.</th><td>${escapeHtml(qc.prcNo)} / ${escapeHtml(qc.batchNo)}</td></tr>
              <tr><th>Product Description</th><td colspan="3"><b>${escapeHtml(qc.productName)}</b></td></tr>
              <tr><th>Heat No.</th><td>${escapeHtml(qc.heatNo)}</td><th>Applicable Standard</th><td>${escapeHtml(qc.standardSpec)}</td></tr>
              <tr><th>Test Category</th><td>${escapeHtml(qc.testCategory)}</td><th>Method</th><td>${escapeHtml(qc.testMethod)}</td></tr>
            </table>
            <table>
              <tr><th>Hydrostatic Shell (Bar)</th><th>Hydrostatic Seat (Bar)</th><th>Pneumatic Seat (Bar)</th><th>Hold Time (Sec)</th><th>Result</th></tr>
              <tr>
                <td class="num">${numFmt.format(qc.shellPressureBar)}</td>
                <td class="num">${numFmt.format(qc.seatPressureBar)}</td>
                <td class="num">${numFmt.format(qc.pneumaticPressureBar)}</td>
                <td class="num">${qc.holdTimeSec}</td>
                <td class="$cls">${escapeHtml(qc.result)}</td>
              </tr>
            </table>
            <table>
              <tr><th>Inspected Qty</th><th>Accepted Qty</th><th>Rejected Qty</th><th>Inspector</th></tr>
              <tr>
                <td class="num">${numFmt.format(qc.inspectedQty)}</td>
                <td class="num">${numFmt.format(qc.acceptedQty)}</td>
                <td class="num">${numFmt.format(qc.rejectedQty)}</td>
                <td>${escapeHtml(qc.inspectorName)}</td>
              </tr>
              <tr><th>Remarks</th><td colspan="3">${escapeHtml(qc.remarks)}</td></tr>
            </table>
        """.trimIndent())
        append(baseFooter())
    }

    fun buildQualitySuiteReportHtml(company: CompanyInfo, qc: QcRecord): String = buildString {
        val mod = com.example.data.GvplQualityCatalog.effectiveModule(qc)
        val details = com.example.data.GvplQualityCatalog.parseDetails(qc.detailsJson)
        val title = when (mod) {
            "INWARD_QC" -> "INWARD QUALITY INSPECTION REPORT"
            "TP_QC" -> "THIRD-PARTY QC TEST CHALLAN"
            "REJECTION_REVIEW" -> "REJECTION / REWORK REVIEW REPORT"
            "SAR" -> "FIRST PIECE INSPECTION REPORT (SAR)"
            "IPR" -> "IN-PROCESS LINE INSPECTION REPORT (IPR)"
            "VENDOR_INSPECTION" -> "VENDOR / JOBWORK INSPECTION REPORT"
            "PDI" -> "PRE-DISPATCH INSPECTION (PDI) REPORT"
            "FINAL_INSPECTION" -> "FINAL INSPECTION REPORT (FIR)"
            "QC_CHALLAN" -> "QUALITY CONTROL CHALLAN"
            else -> "QUALITY INSPECTION REPORT"
        }
        append(baseHeader(company, title, qc.reportNo, qc.inspectionDate))
        val cls = if (qc.result == "PASS") "badge-pass" else "badge-fail"
        append("""
            <table>
              <tr><th>Document / Ref No.</th><td>${escapeHtml(qc.refDocNo.ifBlank { qc.reportNo })}</td><th>PRC / Batch No.</th><td>${escapeHtml(qc.prcNo.ifBlank { "-" })} / ${escapeHtml(qc.batchNo.ifBlank { "-" })}</td></tr>
              <tr><th>Item / Product</th><td colspan="3"><b>${escapeHtml(qc.productName)}</b></td></tr>
              <tr><th>Party / Agency</th><td>${escapeHtml(qc.partyName.ifBlank { qc.customerName.ifBlank { "-" } })}</td><th>Process / Stage</th><td>${escapeHtml(qc.processName.ifBlank { details.processFrom.ifBlank { "-" } })}</td></tr>
              <tr><th>Machine</th><td>${escapeHtml(qc.machineName.ifBlank { "-" })}</td><th>Operator / Inspector</th><td>${escapeHtml(qc.operatorName.ifBlank { qc.inspectorName.ifBlank { "-" } })}</td></tr>
              <tr><th>Inspected / Sample Qty</th><td>${numFmt.format(if (qc.samplingQty > 0) qc.samplingQty else qc.inspectedQty)}</td><th>Accepted / Rejected</th><td>${numFmt.format(qc.acceptedQty)} / ${numFmt.format(qc.rejectedQty)} <span class="$cls">${escapeHtml(qc.result)}</span></td></tr>
            </table>
        """.trimIndent())
        if (details.parameters.isNotEmpty()) {
            val paramRows = details.parameters.mapIndexed { idx, p ->
                val obs = listOf(p.reading, p.s1, p.s2, p.s3, p.s4, p.s5).filter { it.isNotBlank() }.joinToString(" | ").ifBlank { "-" }
                "<tr><td class=\"num\">${idx + 1}</td><td>${escapeHtml(p.parameter)}</td><td>${escapeHtml(p.specification)}</td><td>${escapeHtml(p.tolMin)} / ${escapeHtml(p.tolMax)}</td><td>${escapeHtml(p.instrument)}</td><td>${escapeHtml(obs)}</td><td><b>${escapeHtml(p.result)}</b></td></tr>"
            }.joinToString("")
            append("""
                <table>
                  <tr><th>#</th><th>Parameter</th><th>Specification</th><th>Tolerance (Min/Max)</th><th>Instrument</th><th>Readings / Samples</th><th>Result</th></tr>
                  $paramRows
                </table>
            """.trimIndent())
        }
        if (qc.decision.isNotBlank() || qc.remarks.isNotBlank()) {
            append("""
                <table>
                  ${if (qc.decision.isNotBlank()) "<tr><th>Disposition / Decision</th><td><b>${escapeHtml(qc.decision)}</b></td><th>Belongs To</th><td>${escapeHtml(details.rejBelongsTo)}</td></tr>" else ""}
                  <tr><th>Remarks / Notes</th><td colspan="3">${escapeHtml(qc.remarks.ifBlank { "-" })}</td></tr>
                </table>
            """.trimIndent())
        }
        append(baseFooter())
    }

    fun buildPurchaseOrderHtml(
        company: CompanyInfo,
        po: PurchaseDocRecord,
        party: com.example.data.PartyRecord? = null
    ): String {
        val catalog = com.example.data.GvplPurchaseCatalog
        val companyName = company.companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." }
        val companyGstin = company.gstin.ifBlank { "24AAKCG2599R1ZP" }

        val delAddr = po.deliveryAddress.trim().ifBlank {
            company.deliveryAddress.ifBlank { catalog.DEFAULT_DELIVERY_ADDRESS }
        }
        val delPin = po.deliveryPincode.trim().ifBlank { company.deliveryPincode }
        val fullDeliveryAddr = if (delPin.isNotBlank() && !delAddr.contains(delPin)) "$delAddr - $delPin" else delAddr

        val lines = catalog.parsePurchaseLineItems(po)
        val effectiveGstin = po.gstin.ifBlank { party?.gstin.orEmpty() }
        val isInterstate = catalog.isInterstateTransaction(companyGstin, effectiveGstin, party?.state)
        val totals = catalog.calculatePurchaseTotals(lines, isInterstate, po.tcsPercent, po.tdsPercent)

        val poDateStr = catalog.formatDateDmy(po.docDate)
        val refDateStr = catalog.formatDateDmy(po.refDate)
        val partyTitle = if (po.partyName.trim().uppercase().startsWith("M/S")) {
            po.partyName.trim()
        } else {
            "M/S. ${po.partyName.trim()}"
        }
        val partyAddress = party?.address.orEmpty()
        val partyCity = party?.city.orEmpty().ifBlank { "-" }
        val partyState = party?.state.orEmpty().ifBlank { if (effectiveGstin.startsWith("24")) "Gujarat" else "-" }
        val partyCountry = party?.country.orEmpty().ifBlank { "India" }
        val partyContact = party?.contactPerson.orEmpty()
        val partyPhone = party?.mobile.orEmpty().ifBlank { party?.whatsapp.orEmpty() }
        val partyEmail = party?.email.orEmpty()

        val itemRowsHtml = buildString {
            lines.forEachIndexed { idx, line ->
                val calc = catalog.calculateLineAmounts(line, isInterstate)
                // Clean conditional Notes rendering (fixes legacy "Notes : , ge198" leading-comma bug)
                val noteText = line.remark.trim()
                val hasNote = noteText.isNotBlank()
                val rs = if (hasNote) """ rowspan="2"""" else ""
                append("""
                    <tr>
                      <td class="c"$rs>${idx + 1}</td>
                      <td class="desc">${escapeHtml(line.itemName)}</td>
                      <td class="c mono">${escapeHtml(line.hsnCode)}</td>
                      <td class="c">${escapeHtml(line.materialGrade)}</td>
                      <td class="c mono">${escapeHtml(catalog.formatDateDmy(line.deliveryDate))}</td>
                      <td class="r mono">${numFmt.format(line.qty)} <span class="uom">(${escapeHtml(line.uom.ifBlank { "NOS" })})</span></td>
                      <td class="r mono">${numFmt.format(line.rate)}</td>
                      <td class="r mono">${numFmt.format(line.discountPercent)}%</td>
                      <td class="r mono">${numFmt.format(line.gstPercent)}%</td>
                      <td class="r mono"$rs>${numFmt.format(calc.taxableAmount)}</td>
                    </tr>
                """.trimIndent())
                if (hasNote) {
                    append("""<tr><td colspan="8" class="note-row"><b>Notes :</b> ${escapeHtml(noteText)}</td></tr>""")
                }
            }
        }

        val taxRows = mutableListOf<Pair<String, Double>>()
        val slabSummary = com.example.data.PurchaseValidation.summarizePurchaseTaxSlabs(lines, isInterstate)
        if (isInterstate) {
            val label = if (!slabSummary.isMixedSlabs && slabSummary.distinctRates.size == 1) {
                "IGST (${numFmt.format(slabSummary.distinctRates.first())}%)"
            } else {
                slabSummary.slabLabel
            }
            taxRows.add(label to totals.igstTotal)
        } else if (!slabSummary.isMixedSlabs && slabSummary.distinctRates.size == 1) {
            val half = catalog.round2(slabSummary.distinctRates.first() / 2.0)
            taxRows.add("CGST (${numFmt.format(half)}%)" to totals.cgstTotal)
            taxRows.add("SGST (${numFmt.format(half)}%)" to totals.sgstTotal)
        } else {
            taxRows.add("CGST (${slabSummary.slabLabel})" to totals.cgstTotal)
            taxRows.add("SGST (${slabSummary.slabLabel})" to totals.sgstTotal)
        }
        if (totals.tcsAmount > 0.0) {
            taxRows.add("TCS (${numFmt.format(totals.tcsPercent)}%)" to totals.tcsAmount)
        }
        if (totals.tdsAmount > 0.0) {
            taxRows.add("TDS (-${numFmt.format(totals.tdsPercent)}%)" to -totals.tdsAmount)
        }

        val taxRowsHtml = buildString {
            taxRows.forEachIndexed { idx, (label, value) ->
                append("<tr>")
                if (idx == 0) {
                    append("""<td colspan="7" rowspan="${taxRows.size}" class="note-cell"><b>Note:</b> ${escapeHtml(po.remark)}</td>""")
                }
                append("""<td colspan="2" class="r bold">${escapeHtml(label)}</td><td class="r mono">${numFmt.format(value)}</td></tr>""")
            }
        }

        val termsLines = po.termsText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("@PGOV::") }
        val termsHtml = if (termsLines.isNotEmpty()) {
            "<div class=\"terms-list\">" + termsLines.joinToString("") { "<div>${escapeHtml(it)}</div>" } + "</div>"
        } else ""

        val preparedBy = po.createdByName.trim().ifBlank { "GVPL" }
        val docType = po.docType.trim().uppercase()
        val docLabel = when (docType) {
            "PO" -> "PURCHASE ORDER"
            "RFQ" -> "REQUEST FOR QUOTATION"
            else -> "PURCHASE INDENT"
        }
        val docNoLabel = when (docType) {
            "PO" -> "PO. No."
            "RFQ" -> "Enquiry No."
            else -> "Indent No."
        }
        val docDateLabel = when (docType) {
            "PO" -> "PO Date"
            "RFQ" -> "Enquiry Date"
            else -> "Indent Date"
        }
        val greetingHtml = when (docType) {
            "PO" -> "Dear sir,<br/>We are pleased to place an order for the following materials on the below terms and conditions of supply."
            "RFQ" -> "Dear sir,<br/>Please quote your best rate, delivery schedule, and minimum order quantity (MOQ) for the following required items."
            else -> "Internal Material Requisition,<br/>Kindly arrange procurement / enquiry for the following required items as per target delivery schedule."
        }
        val sigCompany = companyName.replace(Regex("Pvt\\.\\s*Ltd\\.?", RegexOption.IGNORE_CASE), "Private Limited")

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8" />
            <style>
              @page { size: A4 portrait; margin: 10mm 10mm 12mm 10mm; }
              * { box-sizing: border-box; }
              body { font-family: 'Segoe UI', Arial, Helvetica, sans-serif; color: #111827; font-size: 10.5px; line-height: 1.35; margin: 0; padding: 10px; background: #FFFFFF; }
              .sheet { width: 100%; position: relative; }
              .gvpl-lh { width: 100%; background: #FFFFFF; padding: 2px 0 4px 0; border-bottom: 1.5px solid #1F2937; }
              .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
              .title-bar { display: flex; align-items: center; justify-content: space-between; padding: 5px 4px; border-bottom: 1.5px solid #1F2937; }
              .title-gst { font-size: 10px; font-weight: 700; width: 32%; }
              .title-main { font-size: 12.5px; font-weight: 800; letter-spacing: 0.5px; text-align: center; flex: 1; }
              .title-spacer { width: 32%; text-align: right; font-size: 9px; color: #475569; }
              table { width: 100%; border-collapse: collapse; margin: 0; }
              .box-table td, .box-table th { border: 1px solid #374151; padding: 4px 6px; vertical-align: top; }
              .party-box { width: 58%; line-height: 1.4; }
              .meta-label { width: 19%; font-weight: 700; background: #F8FAFC; }
              .meta-val { width: 23%; font-variant-numeric: tabular-nums; }
              .deliv-bar { border: 1px solid #374151; border-top: none; padding: 4px 6px; font-size: 9.8px; }
              .greeting-bar { border: 1px solid #374151; border-top: none; padding: 5px 6px; font-size: 9.8px; margin-bottom: 8px; }
              .items-wrap { position: relative; overflow: hidden; }
              .watermark { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .watermark img { width: 68%; max-width: 440px; height: auto; opacity: 0.085; transform: rotate(-22deg); object-fit: contain; }
              .items-table { position: relative; z-index: 1; }
              .items-table th, .items-table td { border: 1px solid #374151; padding: 4.5px 4px; vertical-align: middle; }
              .items-table th { background: rgba(241, 245, 249, 0.92); font-weight: 700; text-align: center; font-size: 9.5px; }
              .desc { font-weight: 600; text-align: left; }
              .note-row { font-size: 9.2px; color: #1F2937; padding: 3px 6px; text-align: left; }
              .note-cell { vertical-align: top; text-align: left; font-size: 9.8px; }
              .c { text-align: center; }
              .r { text-align: right; }
              .bold { font-weight: 700; }
              .mono { font-variant-numeric: tabular-nums; }
              .uom { font-size: 8.5px; color: #475569; }
              .grand-row td { background: rgba(248, 250, 252, 0.92); font-weight: 800; font-size: 10.8px; }
              .terms-section { margin-top: 8px; min-height: 80px; }
              .terms-title { font-weight: 700; font-size: 10.2px; margin-bottom: 4px; }
              .terms-list { font-size: 9.2px; color: #1F2937; line-height: 1.42; }
              .sig-wrap { margin-top: 34px; border-top: 1px solid #374151; padding-top: 6px; }
              .sig-company { text-align: right; font-weight: 700; font-size: 10px; padding-right: 28px; }
              .sig-grid { display: flex; justify-content: flex-end; gap: 72px; margin-top: 12px; padding-right: 22px; }
              .sig-col { text-align: center; min-width: 100px; }
              .sig-name { font-size: 9.5px; min-height: 26px; }
              .sig-label { font-weight: 700; font-size: 10px; margin-top: 4px; }
              .doc-footer { display: flex; justify-content: space-between; border-top: 1px solid #374151; margin-top: 10px; padding-top: 4px; font-size: 9.2px; }
            </style>
            </head>
            <body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="title-bar">
                <div class="title-gst">GSTIN: ${escapeHtml(companyGstin)}</div>
                <div class="title-main">${escapeHtml(docLabel)}</div>
                <div class="title-spacer">${if (po.indentRefNo.isNotBlank()) "Ref: ${escapeHtml(po.indentRefNo)}" else ""}</div>
              </div>
              <table class="box-table">
                <tr>
                  <td class="party-box" rowspan="4">
                    <div class="bold">${escapeHtml(partyTitle)}</div>
                    ${if (partyAddress.isNotBlank()) "<div>${escapeHtml(partyAddress)}</div>" else ""}
                    <div><b>City :</b> ${escapeHtml(partyCity)} &nbsp; <b>State :</b> ${escapeHtml(partyState)} &nbsp; <b>Country :</b> ${escapeHtml(partyCountry)}</div>
                    <div style="margin-top:4px;"><b>Kind. Attn. :</b> ${escapeHtml(partyContact)}</div>
                    <div><b>Contact No. :</b> ${escapeHtml(partyPhone)}</div>
                    <div><b>Email :</b> ${escapeHtml(partyEmail)}</div>
                    <div style="margin-top:4px;"><b>GSTIN :</b> <span class="mono">${escapeHtml(effectiveGstin)}</span></div>
                  </td>
                  <td class="meta-label">${escapeHtml(docNoLabel)}</td>
                  <td class="meta-val bold">${escapeHtml(po.docNo)}</td>
                </tr>
                <tr><td class="meta-label">${escapeHtml(docDateLabel)}</td><td class="meta-val">${escapeHtml(poDateStr)}</td></tr>
                <tr><td class="meta-label">Ref. No.</td><td class="meta-val">${escapeHtml(po.refNo.ifBlank { po.indentRefNo })}</td></tr>
                <tr><td class="meta-label">Ref. Date</td><td class="meta-val">${escapeHtml(refDateStr)}</td></tr>
              </table>
              <div class="deliv-bar"><b>Delivery Address:</b> ${escapeHtml(fullDeliveryAddr)}</div>
              <div class="greeting-bar">$greetingHtml</div>
              <div class="items-wrap">
                <div class="watermark"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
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
                    $itemRowsHtml
                    <tr>
                      <td colspan="5" class="r bold">Total Qty.</td>
                      <td class="r bold mono">${numFmt.format(totals.totalQty)}</td>
                      <td></td>
                      <td colspan="2" class="r bold">Sub Total</td>
                      <td class="r bold mono">${numFmt.format(totals.subTotal)}</td>
                    </tr>
                    $taxRowsHtml
                    <tr>
                      <td colspan="7" rowspan="2" class="note-cell"><b>Amount In Words :</b><br/><span class="bold">${escapeHtml(totals.amountInWords)}</span></td>
                      <td colspan="2" class="r bold">Round Off</td>
                      <td class="r mono">${numFmt.format(totals.roundOff)}</td>
                    </tr>
                    <tr class="grand-row">
                      <td colspan="2" class="r">Grand Total</td>
                      <td class="r mono">${numFmt.format(totals.netAmount)}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <div class="terms-section">
                <div class="terms-title">Terms &amp; Conditions :-</div>
                $termsHtml
              </div>
              <div class="sig-wrap">
                <div class="sig-company">For, ${escapeHtml(sigCompany)}</div>
                <div class="sig-grid">
                  <div class="sig-col">
                    <div class="sig-name">${escapeHtml(preparedBy)}<br/>(${escapeHtml(poDateStr)})</div>
                    <div class="sig-label">Prepared By</div>
                  </div>
                  <div class="sig-col">
                    ${com.example.data.Phase3Engines.buildSignatureAndSealHtml(company, "For,")}
                  </div>
                </div>
              </div>
              <div class="doc-footer">
                <span>${escapeHtml(docNoLabel)} &amp; Date : ${escapeHtml(po.docNo)} [${escapeHtml(poDateStr)}]</span>
                <span>Page No. 1/1</span>
              </div>
            </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun buildOutsourceChallanHtml(
        company: CompanyInfo,
        vc: OutsourceChallanRecord,
        vendorParty: com.example.data.PartyRecord? = null,
        itemMatch: com.example.data.ItemRecord? = null
    ): String {
        val hsn = vc.hsnCode.ifBlank { itemMatch?.hsnCode.orEmpty().ifBlank { "73261990" } }
        val grade = vc.materialGrade.ifBlank { itemMatch?.materialGrade.orEmpty().ifBlank { "ASTM A 105" } }
        val descGoods = vc.descriptionOfGoods.ifBlank { "Forged Artical" }
        val unitWt = if (vc.materialWeight > 0.0) vc.materialWeight else (itemMatch?.weightKg ?: 0.0)
        val totalWt = if (vc.netWeightBefore > 0.0) vc.netWeightBefore else vc.challanQty * unitWt
        val approxRate = if (vc.approxRate > 0.0) vc.approxRate else vc.challanQty * vc.rate
        val approxValue = if (vc.materialValue > 0.0) vc.materialValue else (totalWt * vc.materialPrice) + approxRate + vc.preProcessCost
        val vendorAddr = vendorParty?.address.orEmpty().ifBlank {
            listOfNotNull(vendorParty?.city?.takeIf { it.isNotBlank() }, vendorParty?.state?.takeIf { it.isNotBlank() }).joinToString(", ")
        }
        val vendorGstin = vendorParty?.gstin.orEmpty().ifBlank { "-" }
        val vendorState = vendorParty?.state.orEmpty().ifBlank { "Gujarat (Code: 24)" }
        val companyName = company.companyName.ifBlank { "GHANSHYAM VALVES PRIVATE LIMITED" }

        fun renderCopy(copyTitle: String, pageBreak: Boolean): String = """
            <div class="sheet"${if (pageBreak) " style=\"page-break-after: always;\"" else ""}>
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="challan-banner">
                <span class="sec-note">CHALLAN FOR MOVEMENT OF INPUTS / SEMI-FINISHED GOODS FOR JOB WORK U/S 143 OF CGST ACT, 2017 (RULE 55)</span>
                <span class="copy-tag">$copyTitle</span>
              </div>
              <div class="main-title">JOB WORK DELIVERY CHALLAN</div>
              <table>
                <tr>
                  <td style="width:58%;" rowspan="5">
                    <div class="lbl">Name &amp; Address of Job Worker (Consignee):</div>
                    <div class="b" style="font-size:11.5px;margin-top:2px;">M/S. ${escapeHtml(vc.vendorName)}</div>
                    ${if (vendorAddr.isNotBlank()) "<div>${escapeHtml(vendorAddr)}</div>" else ""}
                    <div><b>State:</b> ${escapeHtml(vendorState)}</div>
                    <div><b>GSTIN:</b> <span class="mono">${escapeHtml(vendorGstin)}</span></div>
                  </td>
                  <td class="b bg" style="width:18%;">Challan No.</td>
                  <td class="b mono">${escapeHtml(vc.challanNo)}</td>
                </tr>
                <tr><td class="b bg">Challan Date</td><td class="mono">${escapeHtml(vc.challanDate)}</td></tr>
                <tr><td class="b bg">PRC / Batch No.</td><td class="mono">${escapeHtml(vc.prcNo)}${if (vc.batchNo.isNotBlank()) " / ${escapeHtml(vc.batchNo)}" else ""}</td></tr>
                <tr><td class="b bg">Transport</td><td>${escapeHtml(vc.transportName.ifBlank { "BY ROAD" })}</td></tr>
                <tr><td class="b bg">Vehicle / Del. Date</td><td class="mono">${escapeHtml(vc.vehicleNo.ifBlank { "-" })} / ${escapeHtml(vc.deliveryDate.ifBlank { vc.challanDate })}</td></tr>
              </table>

              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="items-table">
                  <thead>
                    <tr>
                      <th style="width:5%;">Sr.</th>
                      <th style="width:28%;">Description of Goods / Item</th>
                      <th style="width:10%;">HSN Code</th>
                      <th style="width:13%;">Process</th>
                      <th style="width:11%;">Grade</th>
                      <th style="width:9%;">Qty (PCS)</th>
                      <th style="width:11%;">Total Wt (Kg)</th>
                      <th style="width:13%;">Approx Value (₹)</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td class="c">1</td>
                      <td>
                        <div class="b">${escapeHtml(vc.productName)}</div>
                        <div style="font-size:9px;color:#475569;">${escapeHtml(descGoods)} | PRC: ${escapeHtml(vc.prcNo)}</div>
                      </td>
                      <td class="c mono">${escapeHtml(hsn)}</td>
                      <td class="c b">${escapeHtml(vc.processName)}</td>
                      <td class="c">${escapeHtml(grade)}</td>
                      <td class="r b mono">${numFmt.format(vc.challanQty)}</td>
                      <td class="r mono">${String.format(java.util.Locale.US, "%.3f", totalWt)}</td>
                      <td class="r b mono">${numFmt.format(approxValue)}</td>
                    </tr>
                    <tr class="bg">
                      <td colspan="5" class="r b">TOTAL</td>
                      <td class="r b mono">${numFmt.format(vc.challanQty)}</td>
                      <td class="r b mono">${String.format(java.util.Locale.US, "%.3f", totalWt)}</td>
                      <td class="r b mono">${numFmt.format(approxValue)}</td>
                    </tr>
                  </tbody>
                </table>

                <div class="part2-title">PART – II : TO BE FILLED BY JOB WORKER AT THE TIME OF DISPATCH BACK TO PRINCIPAL</div>
                <table class="items-table" style="margin-top:0;">
                  <thead>
                    <tr>
                      <th>Process Done</th>
                      <th>OK Qty (PCS)</th>
                      <th>Rej. Qty</th>
                      <th>W.P. Return</th>
                      <th>Net Wt Before (Kg)</th>
                      <th>Scrap Wt (Kg)</th>
                      <th>Process Lost (Kg)</th>
                      <th>Net Wt After (Kg)</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td class="c">${escapeHtml(vc.processName)}</td>
                      <td class="r mono">${if (vc.okQty > 0) numFmt.format(vc.okQty) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.rejQty > 0) numFmt.format(vc.rejQty) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.wpReturnQty > 0) numFmt.format(vc.wpReturnQty) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.netWeightBefore > 0) String.format(java.util.Locale.US, "%.3f", vc.netWeightBefore) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.scrapWeight > 0) String.format(java.util.Locale.US, "%.3f", vc.scrapWeight) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.processLost > 0) String.format(java.util.Locale.US, "%.3f", vc.processLost) else "&nbsp;"}</td>
                      <td class="r mono">${if (vc.netWeightAfter > 0) String.format(java.util.Locale.US, "%.3f", vc.netWeightAfter) else "&nbsp;"}</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <div class="decl">
                <b>NOT FOR SALE — MATERIAL SENT FOR JOB WORK ONLY UNDER SECTION 143 OF CGST ACT 2017.</b>
                ${if (vc.remark.isNotBlank()) "<br/><b>Remark:</b> ${escapeHtml(vc.remark)}" else ""}
              </div>
              <div class="sig">
                <span>Receiver's / Job Worker Signature</span>
                <span>Prepared By</span>
                <span>For, ${escapeHtml(companyName)}<br/><br/>Authorised Signatory</span>
              </div>
            </div>
        """.trimIndent()

        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/>
            <style>
              @page { size: A4 portrait; margin: 9mm; }
              * { box-sizing: border-box; }
              body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 10px; margin: 0; background: #FFFFFF; }
              .sheet { border: 1.5px solid #1e293b; background: #FFFFFF; }
              .gvpl-lh { width: 100%; background: #FFFFFF; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1e293b; }
              .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
              .challan-banner { display: flex; justify-content: space-between; align-items: center; padding: 3px 8px; background: #F8FAFC; border-bottom: 1px solid #334155; font-size: 8.5px; }
              .sec-note { font-weight: 700; color: #334155; }
              .copy-tag { font-weight: 800; color: #0f172a; border: 1px solid #0f172a; padding: 1px 6px; font-size: 9px; }
              .main-title { text-align: center; font-size: 13px; font-weight: 800; letter-spacing: 0.7px; padding: 5px; background: #EFF6FF; color: #0B3A75; border-bottom: 1.5px solid #1e293b; }
              .items-wrap { position: relative; overflow: hidden; min-height: 112mm; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 66%; max-width: 430px; height: auto; opacity: 0.085; transform: rotate(-22deg); object-fit: contain; }
              .items-table { position: relative; z-index: 1; margin-top: 6px; }
              .part2-title { position: relative; z-index: 1; margin-top: 14px; padding: 4px 8px; background: rgba(241, 245, 249, 0.94); border-top: 1px solid #334155; border-bottom: 1px solid #334155; font-weight: 800; font-size: 9.5px; color: #0f172a; }
              table { width: 100%; border-collapse: collapse; }
              th, td { border: 1px solid #334155; padding: 4.5px 5px; vertical-align: top; }
              th { background: rgba(241, 245, 249, 0.94); font-weight: 700; font-size: 9.2px; text-align: center; }
              .bg { background: rgba(248, 250, 252, 0.94); }
              .lbl { font-size: 8.8px; color: #475569; text-transform: uppercase; font-weight: 700; }
              .c { text-align: center; } .r { text-align: right; } .b { font-weight: 700; } .mono { font-family: monospace; }
              .decl { padding: 7px 9px; border-top: 1px solid #334155; font-size: 9px; color: #1e293b; background: #FAFAFA; }
              .sig { display: flex; justify-content: space-between; align-items: flex-end; padding: 26px 14px 10px 14px; border-top: 1px solid #334155; font-size: 9.5px; font-weight: 700; text-align: center; }
            </style></head><body>
            ${renderCopy("ORIGINAL FOR JOB WORKER", true)}
            ${renderCopy("DUPLICATE FOR CONSIGNOR", false)}
            </body></html>
        """.trimIndent()
    }

    fun buildPackingDispatchHtml(
        company: CompanyInfo,
        dsp: DispatchRecord,
        customer: com.example.data.PartyRecord? = null
    ): String {
        val packBatches = com.example.data.GvplSalesCatalog.parsePackingBatches(dsp.batchDetailsJson)
        val cleanNotes = com.example.data.ValveLifecycleEngine.stripStage8DispatchMeta(
            com.example.data.PackingDispatchEngine.stripLogisticsMeta(dsp.boxDetailsText)
        )
        val custAddr = dsp.shipTo.ifBlank {
            listOfNotNull(
                customer?.address?.takeIf { it.isNotBlank() },
                customer?.city?.takeIf { it.isNotBlank() },
                customer?.state?.takeIf { it.isNotBlank() }
            ).joinToString(", ")
        }
        val batchRowsHtml = if (packBatches.isNotEmpty()) {
            packBatches.mapIndexed { idx, b ->
                """<tr>
                  <td style="text-align:center;">${idx + 1}</td>
                  <td><b>${escapeHtml(b.batchNo.ifBlank { "-" })}</b></td>
                  <td class="num">${numFmt.format(b.currentStock)}</td>
                  <td class="num"><b>${numFmt.format(b.packingQty)}</b></td>
                </tr>""".trimIndent()
            }.joinToString("")
        } else {
            """<tr><td colspan="4" style="text-align:center;color:#64748B;">No batch rows recorded.</td></tr>"""
        }
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
              @page { size: A4 portrait; margin: 8mm; }
              body { font-family: Arial, Helvetica, sans-serif; color: #0F172A; margin: 0; font-size: 10.5px; }
              .sheet { border: 1.5px solid #1E293B; }
              .gvpl-lh { width: 100%; border-bottom: 1.5px solid #1E293B; }
              .gvpl-lh img { width: 100%; height: auto; display: block; }
              .banner { text-align: center; font-size: 14px; font-weight: 800; letter-spacing: 0.8px; padding: 6px; border-bottom: 1px solid #334155; background: #F8FAFC; }
              .meta-grid { display: flex; border-bottom: 1px solid #334155; }
              .meta-left { flex: 1.3; padding: 8px 10px; border-right: 1px solid #334155; line-height: 1.45; }
              .meta-right { flex: 0.9; }
              .meta-right table { width: 100%; border-collapse: collapse; }
              .meta-right td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .items-wrap { position: relative; min-height: 200px; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 44%; opacity: 0.08; }
              table.grid { width: 100%; border-collapse: collapse; position: relative; z-index: 1; }
              table.grid th, table.grid td { border: 1px solid #334155; padding: 6px; vertical-align: top; }
              table.grid th { background: #F1F5F9; font-size: 10px; font-weight: 700; text-align: left; }
              .num { text-align: right; white-space: nowrap; }
              .sig { display: flex; justify-content: space-between; padding: 34px 18px 12px 18px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="banner">OFFICIAL PACKING LIST</div>
              <div class="meta-grid">
                <div class="meta-left">
                  <div><b>M/S. ${escapeHtml(dsp.customerName)}</b></div>
                  ${if (custAddr.isNotBlank()) "<div>${escapeHtml(custAddr)}</div>" else ""}
                  <div><b>Finish Goods:</b> ${escapeHtml(dsp.productName.ifBlank { "-" })}</div>
                  <div><b>Packing Standard / Material:</b> ${escapeHtml(dsp.packingStandard.ifBlank { "-" })} | ${escapeHtml(dsp.packingMaterial.ifBlank { "-" })}</div>
                </div>
                <div class="meta-right">
                  <table>
                    <tr><td><b>Packing No.</b></td><td><b>${escapeHtml(dsp.dispatchNo)}</b></td></tr>
                    <tr><td><b>Date</b></td><td>${escapeHtml(dsp.dispatchDate)}</td></tr>
                    <tr><td><b>Sales Order / PO</b></td><td>${escapeHtml(dsp.soNo.ifBlank { "-" })} / ${escapeHtml(dsp.poNo.ifBlank { "-" })}</td></tr>
                    <tr><td><b>Status</b></td><td><b>${escapeHtml(dsp.status)}</b></td></tr>
                  </table>
                </div>
              </div>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="grid">
                  <thead>
                    <tr><th style="width:36px;">Sr.</th><th>Batch / PRC No.</th><th class="num">Batch Avail Qty</th><th class="num">Packed Qty</th></tr>
                  </thead>
                  <tbody>$batchRowsHtml</tbody>
                  <tfoot>
                    <tr style="background:#F8FAFC;font-weight:700;">
                      <td colspan="4">Boxes: ${dsp.boxCount} | Qty/Box: ${numFmt.format(dsp.qtyPerBox)} | Total Qty: ${numFmt.format(dsp.totalQty)} NOS | Net Wt: ${numFmt.format(dsp.netWeightKg)} kg | Gross Wt: ${numFmt.format(dsp.grossWeightKg)} kg</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
              ${if (cleanNotes.isNotBlank()) "<div style='padding:8px 10px;border-top:1px solid #334155;'><b>Box Markings:</b> ${escapeHtml(cleanNotes)}</div>" else ""}
              ${if (dsp.remark.isNotBlank()) "<div style='padding:8px 10px;border-top:1px solid #334155;'><b>Remarks:</b> ${escapeHtml(dsp.remark)}</div>" else ""}
              <div class="sig">
                <span>Packed By (GVPL Store)</span>
                <span>QC Verified By</span>
                <span>Authorised By (${escapeHtml(company.companyName.ifBlank { "GVPL" })})</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildOfficialGrnHtml(
        @Suppress("UNUSED_PARAMETER") company: CompanyInfo,
        grn: com.example.data.StoreTxnRecord,
        party: com.example.data.PartyRecord? = null
    ): String {
        val lines = com.example.data.StoreCatalog.parseStoreLineItems(grn)
        val totalQty = lines.sumOf { it.qty }
        val rowsHtml = lines.mapIndexed { idx, ln ->
            val rawHb = ln.heatBatchNo.trim()
            val hbParts = rawHb.split('/', '|', ',').map { it.trim() }.filter { it.isNotBlank() }
            val batchVal = if (hbParts.size >= 2) hbParts[0] else "-"
            val heatVal = if (hbParts.size >= 2) hbParts.drop(1).joinToString(" / ") else rawHb.ifBlank { "-" }
            """
            <tr>
              <td class="c">${idx + 1}</td>
              <td class="b">${escapeHtml(ln.itemName)}</td>
              <td class="c">${escapeHtml(ln.itemCategory.replace('_', ' '))}</td>
              <td class="c mono">${escapeHtml(ln.poNo.ifBlank { grn.poNo.ifBlank { "-" } })}</td>
              <td class="c">${escapeHtml(ln.rack.ifBlank { ln.location.ifBlank { "-" } })}</td>
              <td class="c mono">${escapeHtml(batchVal)}</td>
              <td class="c mono">${escapeHtml(heatVal)}</td>
              <td class="r mono">${numFmt.format(ln.price)}</td>
              <td class="r b mono">${String.format(java.util.Locale.US, "%.3f", ln.qty)}</td>
            </tr>
            """.trimIndent()
        }.joinToString("")

        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/>
            <style>
              @page { size: A4 portrait; margin: 10mm; }
              * { box-sizing: border-box; }
              body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 10.5px; margin: 0; background: #FFFFFF; }
              .sheet { border: 1.5px solid #1e293b; padding: 0; background: #FFFFFF; }
              .gvpl-lh { width: 100%; background: #FFFFFF; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1e293b; }
              .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
              .title { text-align: center; font-size: 13px; font-weight: 800; letter-spacing: 0.6px; padding: 5px; background: #F1F5F9; border-bottom: 1.5px solid #1e293b; }
              .items-wrap { position: relative; overflow: hidden; min-height: 120mm; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 68%; max-width: 440px; height: auto; opacity: 0.085; transform: rotate(-22deg); object-fit: contain; }
              .items-table { position: relative; z-index: 1; margin-top: 6px; }
              table { width: 100%; border-collapse: collapse; }
              th, td { border: 1px solid #334155; padding: 4.5px 5px; vertical-align: top; }
              th { background: rgba(241, 245, 249, 0.92); font-weight: 700; font-size: 9.5px; text-align: center; }
              .c { text-align: center; } .r { text-align: right; } .b { font-weight: 700; } .mono { font-family: monospace; }
              .sig { display: flex; justify-content: space-between; padding: 28px 18px 10px 18px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="title">GATE RECEIPT NOTE</div>
              <table>
                <tr>
                  <td style="width:58%;" rowspan="4">
                    <div class="b">M/S. ${escapeHtml(grn.partyName.ifBlank { "-" })}</div>
                    ${if (!party?.address.isNullOrBlank()) "<div>${escapeHtml(party!!.address)}</div>" else ""}
                    <div><b>City:</b> ${escapeHtml(party?.city.orEmpty().ifBlank { "-" })} &nbsp; <b>State:</b> ${escapeHtml(party?.state.orEmpty().ifBlank { "Gujarat" })}</div>
                    <div><b>GSTIN:</b> <span class="mono">${escapeHtml(party?.gstin.orEmpty().ifBlank { "-" })}</span></div>
                  </td>
                  <td class="b" style="width:18%;background:#F8FAFC;">GRN No.</td>
                  <td class="b mono">${escapeHtml(grn.docNo)}</td>
                </tr>
                <tr><td class="b" style="background:#F8FAFC;">GRN Date</td><td class="mono">${escapeHtml(grn.txnDate)}</td></tr>
                <tr><td class="b" style="background:#F8FAFC;">Challan / Inv</td><td class="mono">${escapeHtml(grn.challanInvNo.ifBlank { "-" })}</td></tr>
                <tr><td class="b" style="background:#F8FAFC;">Challan Date</td><td class="mono">${escapeHtml(grn.challanInvDate.ifBlank { grn.txnDate })}</td></tr>
              </table>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="items-table">
                  <thead>
                    <tr>
                      <th>Sr.</th><th>Item Description</th><th>Type</th><th>PO No.</th>
                      <th>Location</th><th>Batch No.</th><th>Heat No.</th><th>Rate</th><th>Qty</th>
                    </tr>
                  </thead>
                  <tbody>
                    $rowsHtml
                    <tr style="background:rgba(248, 250, 252, 0.92);">
                      <td colspan="8" class="r b">Total Received Quantity</td>
                      <td class="r b mono">${String.format(java.util.Locale.US, "%.3f", totalQty)}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <div style="padding:8px 10px;min-height:48px;"><b>Remark:</b> ${escapeHtml(grn.remark.ifBlank { "-" })}</div>
              <div class="sig">
                <span>Prepared By</span>
                <span>Checked By (Store)</span>
                <span>Authorised Signatory</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildOfficialIirQrTagHtml(@Suppress("UNUSED_PARAMETER") company: CompanyInfo, grn: com.example.data.StoreTxnRecord): String {
        val payload = com.example.data.StoreCatalog.encodeStoreQrPayload(grn)
        val qrSvg = com.example.data.StoreCatalog.generateQrSvg(payload, 210)
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/>
            <style>
              @page { size: A6 portrait; margin: 6mm; }
              * { box-sizing: border-box; }
              body { font-family: Arial, Helvetica, sans-serif; margin: 0; color: #000; display: flex; justify-content: center; background: #fff; }
              .tag { width: 94mm; border: 1.5px solid #000; background: #fff; }
              .top { display: flex; justify-content: space-between; align-items: center; padding: 8px 10px; border-bottom: 1.5px solid #000; gap: 8px; }
              .brand-img { height: 36px; width: auto; max-width: 195px; object-fit: contain; display: block; }
              .qc { font-size: 22px; font-weight: 900; color: #0369A1; white-space: nowrap; }
              .qr { display: flex; justify-content: center; padding: 12px 8px; border-bottom: 1.5px solid #000; }
              .item { text-align: center; font-size: 14px; font-weight: 800; padding: 10px 8px; border-bottom: 1.5px solid #000; }
              .sup { padding: 8px 10px; border-bottom: 1.5px solid #000; font-size: 12px; }
              .grid { display: grid; grid-template-columns: 1fr 1fr; }
              .cell { text-align: center; padding: 7px 6px; border-right: 1.5px solid #000; border-bottom: 1.5px solid #000; }
              .cell:nth-child(2n) { border-right: none; }
              .cell:nth-child(n+3) { border-bottom: none; }
              .lbl { font-size: 10.5px; color: #1f2937; }
              .val { font-size: 13px; font-weight: 800; font-family: monospace; margin-top: 2px; }
            </style></head><body>
            <div class="tag">
              <div class="top">
                <img class="brand-img" src="$TOKEN_WATERMARK_URI" alt="Ghanshyam Valves Pvt. Ltd." />
                <div class="qc">QC Ok</div>
              </div>
              <div class="qr">$qrSvg</div>
              <div class="item">${escapeHtml(grn.itemName)}</div>
              <div class="sup">Supplier <b>${escapeHtml(grn.partyName.ifBlank { "-" })}</b></div>
              <div class="grid">
                <div class="cell"><div class="lbl">GI No</div><div class="val">${escapeHtml(grn.docNo)}</div></div>
                <div class="cell"><div class="lbl">GI Date</div><div class="val">${escapeHtml(grn.txnDate)}</div></div>
                <div class="cell"><div class="lbl">Batch No</div><div class="val">${escapeHtml(grn.heatBatchNo.ifBlank { "-" })}</div></div>
                <div class="cell"><div class="lbl">Batch Qty</div><div class="val">${String.format(java.util.Locale.US, "%.3f", grn.qty)}</div></div>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildStoreOutChallanHtml(company: CompanyInfo, challan: com.example.data.StoreTxnRecord): String {
        val lines = com.example.data.StoreCatalog.parseStoreLineItems(challan)
        val totalQty = lines.sumOf { it.qty }
        val rows = lines.mapIndexed { idx, ln ->
            """<tr><td>${idx + 1}</td><td><b>${escapeHtml(ln.itemName)}</b></td><td class="num">${String.format(java.util.Locale.US, "%.3f", ln.qty)} ${escapeHtml(ln.uom)}</td><td>${if (ln.returnable) "Returnable" else "Non-Returnable"}</td><td>${escapeHtml(ln.remark.ifBlank { "-" })}</td></tr>"""
        }.joinToString("")
        return buildString {
            append(baseHeader(company, "STORE OUT CHALLAN", challan.docNo, challan.txnDate))
            append("""<table><tr><th>Party / Vendor</th><td><b>${escapeHtml(challan.partyName.ifBlank { "-" })}</b></td><th>Total Qty</th><td class="num"><b>${String.format(java.util.Locale.US, "%.3f", totalQty)}</b></td></tr></table>""")
            append("""<table><tr><th>#</th><th>Item Description</th><th class="num">Qty</th><th>Type</th><th>Remark</th></tr>$rows</table>""")
            append(baseFooter())
        }
    }

    fun buildMaintenanceReportHtml(
        company: CompanyInfo,
        reportTitle: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>,
        docNo: String = "MNT-RPT"
    ): String {
        val headerHtml = headers.joinToString("") { "<th>${escapeHtml(it)}</th>" }
        val bodyHtml = if (rows.isEmpty()) {
            """<tr><td colspan="${headers.size.coerceAtLeast(1)}" style="text-align:center;color:#64748B;padding:14px;">No maintenance records found for this report filter.</td></tr>"""
        } else {
            rows.joinToString("") { cols ->
                "<tr>" + cols.joinToString("") { "<td>${escapeHtml(it.ifBlank { "-" })}</td>" } + "</tr>"
            }
        }
        val todayStr = java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/>
            <style>
              @page { size: A4 landscape; margin: 10mm; }
              * { box-sizing: border-box; }
              body { font-family: Arial, Helvetica, sans-serif; color: #111827; font-size: 10px; margin: 0; background: #FFFFFF; }
              .sheet { border: 1.5px solid #1e293b; background: #FFFFFF; }
              .gvpl-lh { width: 100%; background: #FFFFFF; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1e293b; }
              .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
              .title { text-align: center; font-size: 13px; font-weight: 800; letter-spacing: 0.6px; padding: 6px; background: #F1F5F9; border-bottom: 1.5px solid #1e293b; }
              .subbar { display: flex; justify-content: space-between; padding: 5px 10px; background: #F8FAFC; border-bottom: 1px solid #334155; font-size: 10px; }
              .items-wrap { position: relative; overflow: hidden; min-height: 110mm; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 55%; max-width: 420px; height: auto; opacity: 0.08; transform: rotate(-18deg); object-fit: contain; }
              table { width: 100%; border-collapse: collapse; position: relative; z-index: 1; }
              th, td { border: 1px solid #334155; padding: 4.5px 6px; vertical-align: top; text-align: left; }
              th { background: rgba(241, 245, 249, 0.94); font-weight: 700; font-size: 9.5px; }
              .sig { display: flex; justify-content: space-between; padding: 26px 20px 10px 20px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="title">${escapeHtml(reportTitle.uppercase())}</div>
              <div class="subbar">
                <span><b>Scope:</b> ${escapeHtml(subtitle)}</span>
                <span><b>Ref:</b> ${escapeHtml(docNo)} &nbsp;|&nbsp; <b>Date:</b> $todayStr &nbsp;|&nbsp; <b>Total Rows:</b> ${rows.size}</span>
              </div>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table>
                  <thead><tr>$headerHtml</tr></thead>
                  <tbody>$bodyHtml</tbody>
                </table>
              </div>
              <div class="sig">
                <span>Prepared By (Maintenance)</span>
                <span>Verified By (Production Head)</span>
                <span>Approved By (${escapeHtml(company.companyName.ifBlank { "GVPL" })})</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildBreakdownSlipHtml(
        company: CompanyInfo,
        record: com.example.data.MachineDowntimeRecord
    ): String {
        val isPm = com.example.data.GvplMaintenanceCatalog.effectiveRecordType(record) == "PM_PLAN"
        val spares = com.example.data.GvplMaintenanceCatalog.parseSpares(record.sparesJson)
        val sparesRows = if (spares.isEmpty()) {
            """<tr><td colspan="5" style="text-align:center;color:#64748B;">No spare parts recorded.</td></tr>"""
        } else {
            spares.mapIndexed { idx, sp ->
                """<tr>
                  <td>${idx + 1}</td>
                  <td><b>${escapeHtml(sp.itemName)}</b></td>
                  <td>${escapeHtml(sp.itemCode.ifBlank { "-" })}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", sp.qty)} ${escapeHtml(sp.uom)}</td>
                  <td>${escapeHtml(sp.source)}</td>
                </tr>""".trimIndent()
            }.joinToString("")
        }
        val title = if (isPm) "PREVENTIVE MAINTENANCE WORK SHEET" else "MACHINE BREAKDOWN MAINTENANCE SLIP"
        return buildString {
            append(baseHeader(company, title, record.logNo.ifBlank { "MNT" }, record.logDate))
            append(
                """
                <table>
                  <tr><th>Machine</th><td><b>${escapeHtml(record.machineName)}</b></td><th>Department / Process</th><td>${escapeHtml(record.department.ifBlank { "-" })}</td></tr>
                  <tr><th>${if (isPm) "Preventive Activity" else "Idle / Breakdown Reason"}</th><td>${escapeHtml(if (isPm) record.activityName.ifBlank { "-" } else record.idleReason.ifBlank { record.category })}</td><th>${if (isPm) "Frequency" else "PRC No."}</th><td>${escapeHtml(if (isPm) record.frequency.ifBlank { "-" } else record.prcNo.ifBlank { "-" })}</td></tr>
                  <tr><th>${if (isPm) "Last / Due Date" else "Breakdown Time"}</th><td>${escapeHtml(if (isPm) "${record.lastMaintenanceDate.ifBlank { "-" }} / ${record.dueDate.ifBlank { "-" }}" else record.startTime.ifBlank { record.logDate })}</td><th>${if (isPm) "Schedule Date" else "End Time / Downtime"}</th><td>${escapeHtml(if (isPm) record.scheduleDate.ifBlank { "-" } else "${record.endTime.ifBlank { "Open" }} (${record.downtimeMinutes} min)")}</td></tr>
                  <tr><th>Assigned Technician / Agency</th><td>${escapeHtml(listOf(record.assignedTo, record.vendorName).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { record.reportedBy.ifBlank { "-" } })}</td><th>Status / Stage</th><td><b>${escapeHtml(record.status)}${if (record.workflowStage.isNotBlank()) " (${escapeHtml(record.workflowStage)})" else ""}</b></td></tr>
                </table>
                <table>
                  <tr><th style="width:24%;">Root Cause / Observation</th><td>${escapeHtml(record.rootCause.ifBlank { record.remark.ifBlank { "-" } })}</td></tr>
                  <tr><th>Corrective Action Taken</th><td>${escapeHtml(record.actionTaken.ifBlank { "-" })}</td></tr>
                  <tr><th>Remarks</th><td>${escapeHtml(record.remark.ifBlank { "-" })}</td></tr>
                </table>
                <table>
                  <thead><tr><th>#</th><th>Spare Part Used</th><th>Item Code</th><th class="num">Qty</th><th>Fulfillment</th></tr></thead>
                  <tbody>$sparesRows</tbody>
                </table>
                """.trimIndent()
            )
            append(baseFooter())
        }
    }

    fun buildSalesQuotationHtml(
        company: CompanyInfo,
        doc: com.example.data.SalesDocRecord,
        customer: com.example.data.PartyRecord?
    ): String {
        val lines = com.example.data.GvplSalesCatalog.parseSalesLines(doc.itemsJson)
        val currency = doc.currency.ifBlank { "INR" }
        val rowsHtml = if (lines.isEmpty()) {
            """<tr><td colspan="9" style="text-align:center;color:#64748B;">No line items added.</td></tr>"""
        } else {
            lines.mapIndexed { idx, l ->
                """<tr>
                  <td style="text-align:center;">${idx + 1}</td>
                  <td>${escapeHtml(l.partDrgNo.ifBlank { l.itemCode.ifBlank { "-" } })}</td>
                  <td><b>${escapeHtml(l.itemName)}</b></td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.annualVol)}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.qty)} (${escapeHtml(l.uom)})</td>
                  <td>${escapeHtml(l.materialGrade.ifBlank { "-" })}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.price)} ($currency)</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.toolCost)} ($currency)</td>
                  <td>${escapeHtml(l.remark.ifBlank { "-" })}</td>
                </tr>""".trimIndent()
            }.joinToString("")
        }
        val termsLines = doc.termsAndConditions.ifBlank { com.example.data.GvplSalesCatalog.DEFAULT_QUOTATION_TERMS }
            .lines().filter { it.isNotBlank() }
            .joinToString("<br/>") { escapeHtml(it) }
        val custAddr = listOfNotNull(
            customer?.address?.takeIf { it.isNotBlank() },
            listOfNotNull(customer?.city?.takeIf { it.isNotBlank() }, customer?.state?.takeIf { it.isNotBlank() }, customer?.pincode?.takeIf { it.isNotBlank() }).joinToString(", ").takeIf { it.isNotBlank() }
        ).joinToString("<br/>")
        val custGstin = doc.customerGstin.ifBlank { customer?.gstin.orEmpty() }
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
              @page { size: A4 portrait; margin: 8mm; }
              body { font-family: Arial, Helvetica, sans-serif; color: #0F172A; margin: 0; font-size: 10.5px; }
              .sheet { border: 1.5px solid #1E293B; }
              .gvpl-lh { width: 100%; border-bottom: 1.5px solid #1E293B; }
              .gvpl-lh img { width: 100%; height: auto; display: block; }
              .banner { text-align: center; font-size: 14px; font-weight: 800; letter-spacing: 0.8px; padding: 6px; border-bottom: 1px solid #334155; background: #F8FAFC; }
              .meta-grid { display: flex; border-bottom: 1px solid #334155; }
              .meta-left { flex: 1.3; padding: 8px 10px; border-right: 1px solid #334155; line-height: 1.45; }
              .meta-right { flex: 0.9; padding: 0; }
              .meta-right table { width: 100%; border-collapse: collapse; }
              .meta-right td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .items-wrap { position: relative; min-height: 220px; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 44%; opacity: 0.08; }
              table.grid { width: 100%; border-collapse: collapse; position: relative; z-index: 1; }
              table.grid th, table.grid td { border: 1px solid #334155; padding: 5px 6px; vertical-align: top; }
              table.grid th { background: #F1F5F9; font-size: 9.5px; font-weight: 700; text-align: left; }
              .num { text-align: right; white-space: nowrap; }
              .totals { display: flex; border-top: 1px solid #334155; }
              .terms { flex: 1.4; padding: 8px 10px; border-right: 1px solid #334155; font-size: 9.5px; line-height: 1.45; }
              .ledger { flex: 0.8; }
              .ledger table { width: 100%; border-collapse: collapse; }
              .ledger td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .sig { display: flex; justify-content: space-between; padding: 28px 16px 10px 16px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="banner">QUOTATION</div>
              <div class="meta-grid">
                <div class="meta-left">
                  <div><b>M/S. ${escapeHtml(doc.customerName)}</b></div>
                  ${if (custAddr.isNotBlank()) "<div>$custAddr</div>" else ""}
                  ${if (custGstin.isNotBlank()) "<div><b>GSTIN:</b> ${escapeHtml(custGstin)}</div>" else ""}
                  ${if (!customer?.contactPerson.isNullOrBlank()) "<div><b>Kind. Attn.:</b> ${escapeHtml(customer?.contactPerson.orEmpty())}</div>" else ""}
                </div>
                <div class="meta-right">
                  <table>
                    <tr><td><b>Qtn. No.</b></td><td><b>${escapeHtml(doc.docNo)}</b> (Rev ${escapeHtml(doc.revNo.ifBlank { "00" })})</td></tr>
                    <tr><td><b>Qtn. Date</b></td><td>${escapeHtml(doc.docDate)}</td></tr>
                    <tr><td><b>Your Reference</b></td><td>${escapeHtml(doc.refNo.ifBlank { doc.sourceDocNo.ifBlank { "-" } })}</td></tr>
                    <tr><td><b>Reference Date</b></td><td>${escapeHtml(doc.refDate.ifBlank { doc.docDate })}</td></tr>
                  </table>
                </div>
              </div>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="grid">
                  <thead>
                    <tr>
                      <th style="width:28px;">Sr.</th>
                      <th>Part/Drg No.</th>
                      <th>Part Description</th>
                      <th class="num">Annual Vol</th>
                      <th class="num">MOQ/Lot</th>
                      <th>Material Grade</th>
                      <th class="num">Quote Rate/Pc</th>
                      <th class="num">Tool Cost</th>
                      <th>Remark</th>
                    </tr>
                  </thead>
                  <tbody>$rowsHtml</tbody>
                </table>
              </div>
              <div class="totals">
                <div class="terms">
                  ${if (doc.remark.isNotBlank()) "<div><b>Note:</b> ${escapeHtml(doc.remark)}</div><br/>" else ""}
                  <div><b>Terms &amp; Conditions:</b></div>
                  <div>$termsLines</div>
                </div>
                <div class="ledger">
                  <table>
                    <tr><td>Sub Total</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.subTotal)}</td></tr>
                    <tr><td>Freight</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.freightAmount)}</td></tr>
                    <tr><td>Packing &amp; Forwarding</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.packingAmount)}</td></tr>
                    <tr><td>CGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.cgstAmount)}</td></tr>
                    <tr><td>SGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.sgstAmount)}</td></tr>
                    <tr><td>IGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.igstAmount)}</td></tr>
                    <tr><td>Round Off</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.roundOffAmount)}</td></tr>
                    <tr style="background:#0F172A;color:#FFFFFF;font-weight:800;"><td>Net Amount ($currency)</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.netAmount)}</td></tr>
                  </table>
                </div>
              </div>
              <div class="sig">
                <span>Prepared By: ${escapeHtml(doc.createdByName.ifBlank { "GVPL" })}</span>
                <span>Approved By: ${escapeHtml(doc.approvedBy.ifBlank { "-" })}</span>
                <span>For, ${escapeHtml(company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })}</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildSalesOrderHtml(
        company: CompanyInfo,
        doc: com.example.data.SalesDocRecord,
        customer: com.example.data.PartyRecord?
    ): String {
        val lines = com.example.data.GvplSalesCatalog.parseSalesLines(doc.itemsJson)
        val currency = doc.currency.ifBlank { "INR" }
        val totalQty = lines.sumOf { it.qty }
        val rowsHtml = if (lines.isEmpty()) {
            """<tr><td colspan="10" style="text-align:center;color:#64748B;">No line items added.</td></tr>"""
        } else {
            lines.mapIndexed { idx, l ->
                """<tr>
                  <td style="text-align:center;">${idx + 1}</td>
                  <td>${escapeHtml(l.itemCode.ifBlank { l.partDrgNo.ifBlank { "-" } })}</td>
                  <td><b>${escapeHtml(l.itemName)}</b>${if (l.deliveryDate.isNotBlank()) "<br/><span style='font-size:9px;color:#475569;'>Del: ${escapeHtml(l.deliveryDate)}</span>" else ""}</td>
                  <td>${escapeHtml(l.materialGrade.ifBlank { "-" })}</td>
                  <td>${escapeHtml(l.hsnCode)}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.3f", l.fgWeightKg)}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.qty)}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.price)}</td>
                  <td class="num">${String.format(java.util.Locale.US, "%.2f", l.discPercent)}%</td>
                  <td class="num"><b>${String.format(java.util.Locale.US, "%.2f", l.taxableAmount)}</b></td>
                </tr>""".trimIndent()
            }.joinToString("")
        }
        val words = com.example.data.GvplSalesCatalog.amountToInrWords(doc.netAmount)
        val custAddr = listOfNotNull(
            customer?.address?.takeIf { it.isNotBlank() },
            listOfNotNull(customer?.city?.takeIf { it.isNotBlank() }, customer?.state?.takeIf { it.isNotBlank() }, customer?.pincode?.takeIf { it.isNotBlank() }).joinToString(", ").takeIf { it.isNotBlank() }
        ).joinToString("<br/>")
        val custGstin = doc.customerGstin.ifBlank { customer?.gstin.orEmpty() }
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
              @page { size: A4 portrait; margin: 8mm; }
              body { font-family: Arial, Helvetica, sans-serif; color: #0F172A; margin: 0; font-size: 10.5px; }
              .sheet { border: 1.5px solid #1E293B; }
              .gvpl-lh { width: 100%; border-bottom: 1.5px solid #1E293B; }
              .gvpl-lh img { width: 100%; height: auto; display: block; }
              .banner { text-align: center; font-size: 14px; font-weight: 800; letter-spacing: 0.8px; padding: 6px; border-bottom: 1px solid #334155; background: #F8FAFC; }
              .meta-grid { display: flex; border-bottom: 1px solid #334155; }
              .meta-left { flex: 1.3; padding: 8px 10px; border-right: 1px solid #334155; line-height: 1.45; }
              .meta-right { flex: 0.9; }
              .meta-right table { width: 100%; border-collapse: collapse; }
              .meta-right td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .items-wrap { position: relative; min-height: 220px; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 44%; opacity: 0.08; }
              table.grid { width: 100%; border-collapse: collapse; position: relative; z-index: 1; }
              table.grid th, table.grid td { border: 1px solid #334155; padding: 5px 5px; vertical-align: top; }
              table.grid th { background: #F1F5F9; font-size: 9.5px; font-weight: 700; text-align: left; }
              .num { text-align: right; white-space: nowrap; }
              .totals { display: flex; border-top: 1px solid #334155; }
              .words { flex: 1.3; padding: 8px 10px; border-right: 1px solid #334155; line-height: 1.5; }
              .ledger { flex: 0.9; }
              .ledger table { width: 100%; border-collapse: collapse; }
              .ledger td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .sig { display: flex; justify-content: space-between; padding: 28px 16px 10px 16px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="banner">SALES ORDER</div>
              <div class="meta-grid">
                <div class="meta-left">
                  <div><b>M/S. ${escapeHtml(doc.customerName)}</b></div>
                  ${if (custAddr.isNotBlank()) "<div>$custAddr</div>" else ""}
                  ${if (custGstin.isNotBlank()) "<div><b>GSTIN:</b> ${escapeHtml(custGstin)}</div>" else ""}
                  ${if (!customer?.contactPerson.isNullOrBlank()) "<div><b>Kind. Attn.:</b> ${escapeHtml(customer?.contactPerson.orEmpty())}</div>" else ""}
                </div>
                <div class="meta-right">
                  <table>
                    <tr><td><b>SO No.</b></td><td><b>${escapeHtml(doc.docNo)}</b></td></tr>
                    <tr><td><b>SO Date</b></td><td>${escapeHtml(doc.docDate)}</td></tr>
                    <tr><td><b>Cust. PO. No.</b></td><td>${escapeHtml(doc.refNo.ifBlank { "-" })}</td></tr>
                    <tr><td><b>Cust. PO. Date</b></td><td>${escapeHtml(doc.refDate.ifBlank { "-" })}</td></tr>
                  </table>
                </div>
              </div>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="grid">
                  <thead>
                    <tr>
                      <th style="width:26px;">Sr.</th>
                      <th>Item Code</th>
                      <th>Item Description</th>
                      <th>Material</th>
                      <th>HSN/SAC</th>
                      <th class="num">Net Wt</th>
                      <th class="num">Quantity</th>
                      <th class="num">Rate ($currency)</th>
                      <th class="num">Disc</th>
                      <th class="num">Taxable Amt</th>
                    </tr>
                  </thead>
                  <tbody>$rowsHtml</tbody>
                  <tfoot>
                    <tr style="background:#F8FAFC;font-weight:700;">
                      <td colspan="6" style="text-align:right;">Total Qty:</td>
                      <td class="num">${String.format(java.util.Locale.US, "%.2f", totalQty)}</td>
                      <td colspan="2" style="text-align:right;">Sub Total:</td>
                      <td class="num">${String.format(java.util.Locale.US, "%.2f", doc.subTotal)}</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
              <div class="totals">
                <div class="words">
                  <div><b>Amount in Words ($currency):</b></div>
                  <div style="font-weight:700;font-size:11px;margin-top:2px;">${escapeHtml(words)}</div>
                  ${if (doc.remark.isNotBlank()) "<div style='margin-top:8px;'><b>Note:</b> ${escapeHtml(doc.remark)}</div>" else ""}
                  ${if (doc.termsAndConditions.isNotBlank()) "<div style='margin-top:8px;font-size:9.5px;'><b>Terms &amp; Conditions:</b><br/>${escapeHtml(doc.termsAndConditions).replace("\n", "<br/>")}</div>" else ""}
                </div>
                <div class="ledger">
                  <table>
                    <tr><td>Freight</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.freightAmount)}</td></tr>
                    <tr><td>Packing &amp; Forwarding</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.packingAmount)}</td></tr>
                    <tr><td>CGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.cgstAmount)}</td></tr>
                    <tr><td>SGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.sgstAmount)}</td></tr>
                    <tr><td>IGST</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.igstAmount)}</td></tr>
                    <tr><td>Round Off</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.roundOffAmount)}</td></tr>
                    <tr style="background:#0F172A;color:#FFFFFF;font-weight:800;"><td>Grand Total ($currency)</td><td class="num">${String.format(java.util.Locale.US, "%.2f", doc.netAmount)}</td></tr>
                  </table>
                </div>
              </div>
              <div class="sig">
                <span>Prepared By: ${escapeHtml(doc.createdByName.ifBlank { "GVPL" })}</span>
                <span>For, ${escapeHtml(company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })}</span>
                <span>Authorised Signatory</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildDeliveryChallanHtml(
        company: CompanyInfo,
        dc: DispatchRecord,
        customer: com.example.data.PartyRecord?
    ): String {
        val lines = com.example.data.GvplSalesCatalog.parseSalesLines(dc.itemsJson)
        val totalQty = if (lines.isNotEmpty()) lines.sumOf { it.qty } else dc.totalQty
        val meta = com.example.data.PackingDispatchEngine.parseLogisticsMeta(dc.boxDetailsText)
        val cleanBoxNotes = com.example.data.ValveLifecycleEngine.stripStage8DispatchMeta(
            com.example.data.PackingDispatchEngine.stripLogisticsMeta(dc.boxDetailsText)
        )
        val rowsHtml = if (lines.isNotEmpty()) {
            lines.mapIndexed { idx, l ->
                """<tr>
                  <td style="text-align:center;">${idx + 1}</td>
                  <td><b>${escapeHtml(l.itemName)}</b>${if (l.remark.isNotBlank()) "<br/><span style='font-size:9px;color:#475569;'>${escapeHtml(l.remark)}</span>" else ""}</td>
                  <td>${escapeHtml(dc.poNo.ifBlank { dc.soNo.ifBlank { "-" } })}</td>
                  <td>${escapeHtml(l.hsnCode.ifBlank { "84818030" })}</td>
                  <td class="num"><b>${String.format(java.util.Locale.US, "%.2f", l.qty)}</b></td>
                  <td style="text-align:center;">${escapeHtml(l.uom.ifBlank { "NOS" })}</td>
                </tr>""".trimIndent()
            }.joinToString("")
        } else {
            """<tr>
              <td style="text-align:center;">1</td>
              <td><b>${escapeHtml(dc.productName.ifBlank { cleanBoxNotes.ifBlank { "Finished Industrial Valves" } })}</b></td>
              <td>${escapeHtml(dc.poNo.ifBlank { dc.soNo.ifBlank { "-" } })}</td>
              <td>84818030</td>
              <td class="num"><b>${String.format(java.util.Locale.US, "%.2f", dc.totalQty)}</b></td>
              <td style="text-align:center;">NOS</td>
            </tr>""".trimIndent()
        }
        val custAddr = dc.shipTo.ifBlank {
            listOfNotNull(customer?.address?.takeIf { it.isNotBlank() }, customer?.city?.takeIf { it.isNotBlank() }, customer?.state?.takeIf { it.isNotBlank() }).joinToString(", ")
        }
        val custGstin = dc.customerGstin.ifBlank { customer?.gstin.orEmpty() }
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
              @page { size: A4 portrait; margin: 8mm; }
              body { font-family: Arial, Helvetica, sans-serif; color: #0F172A; margin: 0; font-size: 10.5px; }
              .sheet { border: 1.5px solid #1E293B; }
              .gvpl-lh { width: 100%; border-bottom: 1.5px solid #1E293B; }
              .gvpl-lh img { width: 100%; height: auto; display: block; }
              .banner { text-align: center; font-size: 14px; font-weight: 800; letter-spacing: 0.8px; padding: 6px; border-bottom: 1px solid #334155; background: #F8FAFC; }
              .meta-grid { display: flex; border-bottom: 1px solid #334155; }
              .meta-left { flex: 1.3; padding: 8px 10px; border-right: 1px solid #334155; line-height: 1.45; }
              .meta-right { flex: 0.9; }
              .meta-right table { width: 100%; border-collapse: collapse; }
              .meta-right td { padding: 4px 8px; border-bottom: 1px solid #CBD5E1; font-size: 10px; }
              .items-wrap { position: relative; min-height: 220px; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; }
              .gvpl-wm img { width: 44%; opacity: 0.08; }
              table.grid { width: 100%; border-collapse: collapse; position: relative; z-index: 1; }
              table.grid th, table.grid td { border: 1px solid #334155; padding: 6px; vertical-align: top; }
              table.grid th { background: #F1F5F9; font-size: 10px; font-weight: 700; text-align: left; }
              .num { text-align: right; white-space: nowrap; }
              .sig { display: flex; justify-content: space-between; padding: 34px 18px 12px 18px; border-top: 1px solid #334155; font-size: 10px; font-weight: 700; }
            </style></head><body>
            <div class="sheet">
              <div class="gvpl-lh"><img src="$TOKEN_LETTERHEAD_URI" alt="Ghanshyam Valves Pvt. Ltd." /></div>
              <div class="banner">DELIVERY CHALLAN</div>
              <div class="meta-grid">
                <div class="meta-left">
                  <div><b>M/S. ${escapeHtml(dc.customerName)}</b></div>
                  ${if (custAddr.isNotBlank()) "<div>${escapeHtml(custAddr)}</div>" else ""}
                  ${if (custGstin.isNotBlank()) "<div><b>GSTIN:</b> ${escapeHtml(custGstin)}</div>" else ""}
                  ${if (dc.transportName.isNotBlank()) "<div><b>Transport:</b> ${escapeHtml(dc.transportName)}${if (dc.vehicleNo.isNotBlank()) " | Veh: ${escapeHtml(dc.vehicleNo)}" else ""}${if (meta.driverPhone.isNotBlank()) " | Ph: ${escapeHtml(meta.driverPhone)}" else ""}</div>" else ""}
                  ${if (dc.lrNo.isNotBlank() || meta.lrDate.isNotBlank() || meta.ewayBillNo.isNotBlank()) "<div><b>LR No:</b> ${escapeHtml(dc.lrNo.ifBlank { "-" })}${if (meta.lrDate.isNotBlank()) " (${escapeHtml(meta.lrDate)})" else ""}${if (meta.ewayBillNo.isNotBlank()) " | <b>E-Way Bill:</b> ${escapeHtml(meta.ewayBillNo)}" else ""}</div>" else ""}
                </div>
                <div class="meta-right">
                  <table>
                    <tr><td><b>DC No.</b></td><td><b>${escapeHtml(dc.dispatchNo)}</b></td></tr>
                    <tr><td><b>DC Date</b></td><td>${escapeHtml(dc.dispatchDate)}</td></tr>
                    <tr><td><b>SO / Packing</b></td><td>${escapeHtml(dc.soNo.ifBlank { "-" })} / ${escapeHtml(meta.packingNo.ifBlank { "-" })}</td></tr>
                    <tr><td><b>PO / Invoice</b></td><td>${escapeHtml(dc.poNo.ifBlank { "-" })} / ${escapeHtml(dc.invoiceNo.ifBlank { "-" })}</td></tr>
                    <tr><td><b>Boxes / Wt</b></td><td>${dc.boxCount} Box | ${numFmt.format(dc.grossWeightKg)} kg</td></tr>
                  </table>
                </div>
              </div>
              <div class="items-wrap">
                <div class="gvpl-wm"><img src="$TOKEN_WATERMARK_URI" alt="" /></div>
                <table class="grid">
                  <thead>
                    <tr>
                      <th style="width:32px;">Sr.</th>
                      <th>Item Description</th>
                      <th>Cust. PO No.</th>
                      <th>HSN/SAC</th>
                      <th class="num">Qty</th>
                      <th style="text-align:center;">UOM</th>
                    </tr>
                  </thead>
                  <tbody>$rowsHtml</tbody>
                  <tfoot>
                    <tr style="background:#F8FAFC;font-weight:700;">
                      <td colspan="4" style="text-align:right;">Total Qty</td>
                      <td class="num">${String.format(java.util.Locale.US, "%.2f", totalQty)}</td>
                      <td></td>
                    </tr>
                  </tfoot>
                </table>
              </div>
              ${if (cleanBoxNotes.isNotBlank()) "<div style='padding:6px 10px;border-top:1px solid #334155;'><b>Box Notes:</b> ${escapeHtml(cleanBoxNotes)}</div>" else ""}
              <div style='padding:6px 10px;border-top:1px solid #334155;'><b>POD Status:</b> ${escapeHtml(meta.podStatus.name)}${if (meta.podDate.isNotBlank()) " | Date: ${escapeHtml(meta.podDate)}" else ""}${if (meta.receivedBy.isNotBlank()) " | Receiver: ${escapeHtml(meta.receivedBy)}" else ""}</div>
              ${if (dc.remark.isNotBlank()) "<div style='padding:6px 10px;border-top:1px solid #334155;'><b>Remarks:</b> ${escapeHtml(dc.remark)}</div>" else ""}
              <div class="sig">
                <span>Prepared By (GVPL)</span>
                <span>Receiver's Signature</span>
                <span>Authorised By (${escapeHtml(company.companyName.ifBlank { "GVPL" })})</span>
              </div>
            </div></body></html>
        """.trimIndent()
    }

    fun buildOrderMonitoringHtml(
        company: CompanyInfo,
        rows: List<com.example.data.OrderMonitorLine>,
        financialYear: String
    ): String {
        val headers = listOf("SO No.", "SO Date", "Cust. PO", "Customer", "Item Name", "Del. Date", "Stock", "Order", "WIP", "Dispatch", "Pending", "Due Days")
        val tableRows = rows.map { r ->
            listOf(
                r.order.docNo,
                r.order.docDate,
                r.order.refNo.ifBlank { "-" },
                r.order.customerName,
                r.line.itemName,
                r.effectiveDeliveryDate.ifBlank { "-" },
                String.format(java.util.Locale.US, "%.0f", r.stockQty),
                String.format(java.util.Locale.US, "%.0f", r.orderQty),
                String.format(java.util.Locale.US, "%.0f", r.wipQty),
                String.format(java.util.Locale.US, "%.0f", r.dispatchQty),
                String.format(java.util.Locale.US, "%.0f", r.pendingQty),
                r.dueDays?.let { if (it < 0) "OVERDUE ${-it}d" else "${it}d" } ?: "-"
            )
        }
        return buildMaintenanceReportHtml(
            company = company,
            reportTitle = "SALES ORDER MONITORING REGISTER",
            subtitle = "Financial Year $financialYear | Live Stock, WIP, Dispatch & Pending Status",
            docNo = "RPT-SO-$financialYear",
            headers = headers,
            rows = tableRows
        )
    }

    fun buildItemInspectionParameterHtml(
        company: CompanyInfo,
        item: com.example.data.ItemRecord,
        drawingNo: String,
        drawingRev: String,
        workbench: com.example.data.ItemWorkbenchCatalog.WorkbenchData
    ): String = buildString {
        val docNo = "CP-${item.itemCode.ifBlank { item.itemName.take(10) }}"
        append(baseHeader(company, "ITEM INSPECTION CONTROL PLAN", docNo, com.example.data.IbrEngine.todayIso()))
        append(
            """
            <table>
              <tr><th>Item Code</th><td><b>${escapeHtml(item.itemCode.ifBlank { "-" })}</b></td><th>Drawing No. / Rev</th><td><b>${escapeHtml(drawingNo.ifBlank { "-" })}</b> (${escapeHtml(drawingRev.ifBlank { "Rev 00" })})</td></tr>
              <tr><th>Item Description</th><td colspan="3"><b>${escapeHtml(item.itemName)}</b></td></tr>
              <tr><th>Category / Grade</th><td>${escapeHtml(item.category.ifBlank { "-" })} / ${escapeHtml(item.materialGrade.ifBlank { "-" })}</td><th>UOM / Weight</th><td>${escapeHtml(item.uom)} / ${String.format(java.util.Locale.US, "%.3f kg", item.weightKg)}</td></tr>
            </table>
            <table>
              <thead>
                <tr>
                  <th style="width:28px;">Sr.</th>
                  <th>Inspection Parameter</th>
                  <th>Nominal Spec</th>
                  <th>Tolerance</th>
                  <th>Check Method</th>
                  <th>Sample Freq.</th>
                  <th>Process Stage</th>
                  <th>Remark</th>
                </tr>
              </thead>
              <tbody>
            """.trimIndent()
        )
        if (workbench.inspectionParams.isEmpty()) {
            append("""<tr><td colspan="8" style="text-align:center;">No inspection parameters configured yet.</td></tr>""")
        } else {
            workbench.inspectionParams.forEachIndexed { idx, p ->
                append(
                    """
                    <tr>
                      <td style="text-align:center;">${idx + 1}</td>
                      <td><b>${escapeHtml(p.paramName)}</b></td>
                      <td>${escapeHtml(p.specification)}</td>
                      <td>${escapeHtml(p.tolerance.ifBlank { "-" })}</td>
                      <td>${escapeHtml(p.checkMethod.ifBlank { "-" })}</td>
                      <td style="text-align:center;">${escapeHtml(p.sampleFreq.ifBlank { "100%" })}</td>
                      <td>${escapeHtml(p.stageName.ifBlank { "-" })}</td>
                      <td>${escapeHtml(p.remark.ifBlank { "-" })}</td>
                    </tr>
                    """.trimIndent()
                )
            }
        }
        append("</tbody></table>")
        append(baseFooter())
    }

    fun buildItemBomDetailsHtml(
        company: CompanyInfo,
        item: com.example.data.ItemRecord,
        drawingNo: String,
        drawingRev: String,
        workbench: com.example.data.ItemWorkbenchCatalog.WorkbenchData
    ): String = buildString {
        val docNo = "BOM-${item.itemCode.ifBlank { item.itemName.take(10) }}"
        val totalMatCost = workbench.bomMaterials.sumOf { it.requiredQty * it.unitCost }
        val totalProcCost = workbench.processDetails.sumOf { it.processCost }
        append(baseHeader(company, "BILL OF MATERIALS & PROCESS SHEET", docNo, com.example.data.IbrEngine.todayIso()))
        append(
            """
            <table>
              <tr><th>Item Code</th><td><b>${escapeHtml(item.itemCode.ifBlank { "-" })}</b></td><th>Drawing No. / Rev</th><td><b>${escapeHtml(drawingNo.ifBlank { "-" })}</b> (${escapeHtml(drawingRev.ifBlank { "Rev 00" })})</td></tr>
              <tr><th>Product / Assembly</th><td colspan="3"><b>${escapeHtml(item.itemName)}</b></td></tr>
              <tr><th>Material Cost</th><td class="num">INR ${numFmt.format(totalMatCost)}</td><th>Process + Total Est. Cost</th><td class="num"><b>INR ${numFmt.format(totalProcCost)} / Total INR ${numFmt.format(totalMatCost + totalProcCost)}</b></td></tr>
            </table>
            <table>
              <thead>
                <tr>
                  <th style="width:28px;">Sr.</th>
                  <th>Part Code</th>
                  <th>Component / Raw Material</th>
                  <th class="num">Req. Qty</th>
                  <th class="num">Rate</th>
                  <th class="num">Line Cost</th>
                  <th>Required In</th>
                  <th>Alternative Of</th>
                </tr>
              </thead>
              <tbody>
            """.trimIndent()
        )
        if (workbench.bomMaterials.isEmpty()) {
            append("""<tr><td colspan="8" style="text-align:center;">No material BOM rows configured yet.</td></tr>""")
        } else {
            workbench.bomMaterials.forEachIndexed { idx, m ->
                append(
                    """
                    <tr>
                      <td style="text-align:center;">${idx + 1}</td>
                      <td>${escapeHtml(m.partCode.ifBlank { "-" })}</td>
                      <td><b>${escapeHtml(m.componentName)}</b></td>
                      <td class="num">${String.format(java.util.Locale.US, "%.3f", m.requiredQty)} ${escapeHtml(m.uom)}</td>
                      <td class="num">${numFmt.format(m.unitCost)}</td>
                      <td class="num"><b>${numFmt.format(m.requiredQty * m.unitCost)}</b></td>
                      <td>${escapeHtml(m.requiredInProcess.ifBlank { "-" })}</td>
                      <td>${escapeHtml(m.alternativeOf.ifBlank { "-" })}</td>
                    </tr>
                    """.trimIndent()
                )
            }
        }
        append("</tbody></table>")
        if (workbench.processDetails.isNotEmpty()) {
            append(
                """
                <table>
                  <thead>
                    <tr>
                      <th style="width:28px;">#</th>
                      <th>Proc No</th>
                      <th>Process Routing Stage</th>
                      <th class="num">Cycle Time</th>
                      <th class="num">Finish Wt</th>
                      <th class="num">Proc Cost</th>
                      <th>WPS No.</th>
                    </tr>
                  </thead>
                  <tbody>
                """.trimIndent()
            )
            workbench.processDetails.forEachIndexed { idx, p ->
                append(
                    """
                    <tr>
                      <td style="text-align:center;">${idx + 1}</td>
                      <td>${escapeHtml(p.processNo)}</td>
                      <td><b>${escapeHtml(p.processName)}</b></td>
                      <td class="num">${p.cycleTimeSec.toInt()} s</td>
                      <td class="num">${String.format(java.util.Locale.US, "%.3f kg", p.finishWeightKg)}</td>
                      <td class="num">${numFmt.format(p.processCost)}</td>
                      <td>${escapeHtml(p.wpsNo.ifBlank { "-" })}</td>
                    </tr>
                    """.trimIndent()
                )
            }
            append("</tbody></table>")
        }
        append(baseFooter())
    }
}
