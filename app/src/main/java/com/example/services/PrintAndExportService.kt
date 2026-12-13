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

    private fun escapeCsv(value: String): String {
        val cleaned = value.replace("\r\n", " ").replace("\n", " ")
        return if (cleaned.contains(",") || cleaned.contains("\"")) {
            "\"${cleaned.replace("\"", "\"\"")}\""
        } else {
            cleaned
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
        if (isInterstate) {
            taxRows.add("IGST" to totals.igstTotal)
        } else {
            taxRows.add("CGST" to totals.cgstTotal)
            taxRows.add("SGST" to totals.sgstTotal)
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

        val termsLines = po.termsText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val termsHtml = if (termsLines.isNotEmpty()) {
            "<div class=\"terms-list\">" + termsLines.joinToString("") { "<div>${escapeHtml(it)}</div>" } + "</div>"
        } else ""

        val preparedBy = po.createdByName.trim().ifBlank { "GVPL" }
        val docLabel = when (po.docType) {
            "PO" -> "PURCHASE ORDER"
            "RFQ" -> "REQUEST FOR QUOTATION"
            else -> "PURCHASE INDENT"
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
                  <td class="meta-label">PO. No.</td>
                  <td class="meta-val bold">${escapeHtml(po.docNo)}</td>
                </tr>
                <tr><td class="meta-label">PO Date</td><td class="meta-val">${escapeHtml(poDateStr)}</td></tr>
                <tr><td class="meta-label">Ref. No.</td><td class="meta-val">${escapeHtml(po.refNo.ifBlank { po.indentRefNo })}</td></tr>
                <tr><td class="meta-label">Ref. Date</td><td class="meta-val">${escapeHtml(refDateStr)}</td></tr>
              </table>
              <div class="deliv-bar"><b>Delivery Address:</b> ${escapeHtml(fullDeliveryAddr)}</div>
              <div class="greeting-bar">Dear sir,<br/>We are pleased to place an order for the following materials on the below terms and conditions of supply.</div>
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
                    <div class="sig-name">&nbsp;</div>
                    <div class="sig-label">Authorised By</div>
                  </div>
                </div>
              </div>
              <div class="doc-footer">
                <span>PO No. &amp; Date : ${escapeHtml(po.docNo)} [${escapeHtml(poDateStr)}]</span>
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

    fun buildPackingDispatchHtml(company: CompanyInfo, dsp: DispatchRecord): String = buildString {
        append(baseHeader(company, "PACKING LIST & DISPATCH GATE PASS", dsp.dispatchNo, dsp.dispatchDate))
        append("""
            <table>
              <tr><th>Customer</th><td><b>${escapeHtml(dsp.customerName)}</b></td><th>Invoice / SO</th><td>${escapeHtml(dsp.invoiceNo)} / ${escapeHtml(dsp.soNo)}</td></tr>
              <tr><th>PRC Reference</th><td>${escapeHtml(dsp.prcNo)}</td><th>Packing Material</th><td>${escapeHtml(dsp.packingMaterial)}</td></tr>
              <tr><th>Transport</th><td>${escapeHtml(dsp.transportName)}</td><th>Vehicle / LR No.</th><td>${escapeHtml(dsp.vehicleNo)} / ${escapeHtml(dsp.lrNo)}</td></tr>
            </table>
            <table>
              <tr><th class="num">Total Boxes</th><th class="num">Total Valve Qty</th><th class="num">Net Weight (kg)</th><th class="num">Gross Weight (kg)</th><th>Status</th></tr>
              <tr>
                <td class="num">${dsp.boxCount}</td>
                <td class="num">${numFmt.format(dsp.totalQty)}</td>
                <td class="num">${numFmt.format(dsp.netWeightKg)}</td>
                <td class="num">${numFmt.format(dsp.grossWeightKg)}</td>
                <td><b>${escapeHtml(dsp.status)}</b></td>
              </tr>
            </table>
            <table>
              <tr><th>Box-Wise Packing Breakdown</th></tr>
              <tr><td style="white-space: pre-line;">${escapeHtml(dsp.boxDetailsText.ifBlank { "Standard box-wise packing verified." })}</td></tr>
              <tr><td><b>Remarks:</b> ${escapeHtml(dsp.remark)}</td></tr>
            </table>
        """.trimIndent())
        append(baseFooter())
    }

    fun buildOfficialGrnHtml(
        @Suppress("UNUSED_PARAMETER") company: CompanyInfo,
        grn: com.example.data.StoreTxnRecord,
        party: com.example.data.PartyRecord? = null
    ): String {
        val lines = com.example.data.StoreCatalog.parseStoreLineItems(grn)
        val totalQty = lines.sumOf { it.qty }
        val rowsHtml = lines.mapIndexed { idx, ln ->
            """
            <tr>
              <td class="c">${idx + 1}</td>
              <td class="b">${escapeHtml(ln.itemName)}</td>
              <td class="c">${escapeHtml(ln.itemCategory.replace('_', ' '))}</td>
              <td class="c mono">${escapeHtml(ln.poNo.ifBlank { grn.poNo.ifBlank { "-" } })}</td>
              <td class="c">${escapeHtml(ln.rack.ifBlank { ln.location.ifBlank { "-" } })}</td>
              <td class="c mono">${escapeHtml(ln.heatBatchNo.ifBlank { "-" })}</td>
              <td class="c mono">${escapeHtml(ln.heatBatchNo.ifBlank { "-" })}</td>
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
}
