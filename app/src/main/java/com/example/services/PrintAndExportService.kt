package com.example.services

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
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
        webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
    }

    private fun baseHeader(company: CompanyInfo, docTitle: String, docNo: String, docDate: String): String = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8" />
        <style>
          body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; color: #111827; font-size: 11px; margin: 18px; }
          .header { border: 1.5px solid #005BB5; padding: 12px; margin-bottom: 12px; display: flex; justify-content: space-between; align-items: flex-start; }
          .brand { font-size: 16px; font-weight: 700; color: #005BB5; letter-spacing: 0.3px; }
          .sub { font-size: 10px; color: #4B5563; margin-top: 3px; line-height: 1.4; }
          .docbox { text-align: right; }
          .doctitle { font-size: 13px; font-weight: 700; color: #111827; text-transform: uppercase; border-bottom: 2px solid #005BB5; padding-bottom: 3px; }
          .meta { margin-top: 4px; font-variant-numeric: tabular-nums; font-size: 11px; }
          table { width: 100%; border-collapse: collapse; margin-top: 10px; font-variant-numeric: tabular-nums; }
          th, td { border: 1px solid #CBD5E1; padding: 6px 8px; text-align: left; }
          th { background: #EBF0F5; font-weight: 600; color: #111827; }
          .num { text-align: right; font-variant-numeric: tabular-nums; }
          .badge-pass { color: #15803D; font-weight: 700; }
          .badge-fail { color: #991B1B; font-weight: 700; }
          .sign-grid { display: flex; justify-content: space-between; margin-top: 28px; }
          .sign-box { width: 30%; border-top: 1px solid #4B5563; padding-top: 6px; text-align: center; font-size: 10px; color: #4B5563; }
        </style>
        </head>
        <body>
        <div class="header">
          <div>
            <div class="brand">${escapeHtml(company.companyName)}</div>
            <div class="sub">${escapeHtml(company.address)}, ${escapeHtml(company.city)} - ${escapeHtml(company.pincode)}</div>
            <div class="sub">GSTIN: <b>${escapeHtml(company.gstin)}</b> | PAN: ${escapeHtml(company.panNo)} | Udyam: ${escapeHtml(company.udyamRegNo)}</div>
            <div class="sub">Email: ${escapeHtml(company.email)} | Phone: ${escapeHtml(company.phone)}</div>
          </div>
          <div class="docbox">
            <div class="doctitle">${escapeHtml(docTitle)}</div>
            <div class="meta">Doc No: <b>${escapeHtml(docNo)}</b></div>
            <div class="meta">Date: ${escapeHtml(docDate)} | FY: ${escapeHtml(company.financialYear)}</div>
          </div>
        </div>
    """.trimIndent()

    private fun baseFooter(): String = """
        <div class="sign-grid">
          <div class="sign-box">Prepared By</div>
          <div class="sign-box">QA / QC Verified By</div>
          <div class="sign-box">Authorised Signatory (GVPL)</div>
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
        val companyAddr = company.address.ifBlank {
            "Survey. No. 707, Plot No. 01, Opp. Captain Tractors. Veraval-Padavala Road, Veraval (Shapar) - 360024. Rajkot, Gujarat, INDIA."
        }
        val companyPhone = company.phone.ifBlank { "+91 9327907910 / 11 / 12" }
        val companyEmail = company.email.ifBlank { "sales@gevalves.in" }
        val companyGstin = company.gstin.ifBlank { "24AAKCG2599R1ZP" }
        val companyPan = company.panNo.ifBlank { "AAKCG2599R" }
        val companyUdyam = company.udyamRegNo.ifBlank { "UDYAM-GJ-20-0107365" }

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

        val gvplLogoSvg = """
            <svg width="52" height="46" viewBox="0 0 64 56" xmlns="http://www.w3.org/2000/svg">
              <polygon points="32,3 61,52 3,52" fill="none" stroke="#0B57A4" stroke-width="6.5" stroke-linejoin="round"/>
              <polygon points="32,16 48,44 16,44" fill="#0B57A4"/>
              <rect x="26" y="32" width="16" height="6" fill="#FFFFFF"/>
              <rect x="33" y="25" width="9" height="10" fill="#FFFFFF"/>
            </svg>
        """.trimIndent()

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
              .letterhead { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding-bottom: 6px; }
              .lh-left { display: flex; align-items: center; gap: 10px; }
              .lh-divider { width: 1.5px; height: 50px; background: #334155; }
              .brand-name { font-size: 19px; font-weight: 800; color: #1A3A70; line-height: 1.1; }
              .brand-sub { font-size: 8.8px; color: #334155; margin-top: 2px; }
              .badges { display: flex; align-items: center; gap: 5px; flex-shrink: 0; }
              .badge-ibr { background: #7F1D1D; color: #FFFFFF; padding: 4px 6px; border-radius: 3px; text-align: center; font-weight: 800; font-size: 12px; line-height: 1.05; }
              .badge-ibr span { display: block; font-size: 7px; font-weight: 600; color: #FEE2E2; }
              .badge-iso { border: 1.2px solid #0B57A4; border-radius: 3px; padding: 3px 5px; text-align: center; font-size: 7px; font-weight: 700; color: #0B57A4; line-height: 1.2; }
              .reg-strip { display: flex; justify-content: space-between; font-size: 9.2px; font-weight: 700; padding: 4px 2px 5px 2px; border-bottom: 1.5px solid #1F2937; }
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
              .items-wrap { position: relative; }
              .watermark { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; opacity: 0.055; font-size: 26px; font-weight: 900; color: #0B57A4; letter-spacing: 2px; z-index: 0; }
              .items-table { position: relative; z-index: 1; }
              .items-table th, .items-table td { border: 1px solid #374151; padding: 4.5px 4px; vertical-align: middle; }
              .items-table th { background: #F1F5F9; font-weight: 700; text-align: center; font-size: 9.5px; }
              .desc { font-weight: 600; text-align: left; }
              .note-row { font-size: 9.2px; color: #1F2937; padding: 3px 6px; text-align: left; }
              .note-cell { vertical-align: top; text-align: left; font-size: 9.8px; }
              .c { text-align: center; }
              .r { text-align: right; }
              .bold { font-weight: 700; }
              .mono { font-variant-numeric: tabular-nums; }
              .uom { font-size: 8.5px; color: #475569; }
              .grand-row td { background: #F8FAFC; font-weight: 800; font-size: 10.8px; }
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
              <div class="letterhead">
                <div class="lh-left">
                  $gvplLogoSvg
                  <div class="lh-divider"></div>
                  <div>
                    <div class="brand-name">${escapeHtml(companyName)}</div>
                    <div class="brand-sub">${escapeHtml(companyAddr)}</div>
                    <div class="brand-sub">Tel: ${escapeHtml(companyPhone)} &nbsp;|&nbsp; Email: ${escapeHtml(companyEmail)} &nbsp;|&nbsp; www.gevalves.in</div>
                  </div>
                </div>
                <div class="badges">
                  <div class="badge-ibr">IBR<span>Approved</span></div>
                  <div class="badge-iso">TUV SUD<br/>ISO 9001:2015<br/>NABCB QM011</div>
                </div>
              </div>
              <div class="reg-strip">
                <span>GST No.: ${escapeHtml(companyGstin)}</span>
                <span>PAN No.: ${escapeHtml(companyPan)}</span>
                <span>UDYAM REG.: ${escapeHtml(companyUdyam)}</span>
              </div>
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
                <div class="watermark">GHANSHYAM VALVES PVT. LTD.</div>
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

    fun buildOutsourceChallanHtml(company: CompanyInfo, vc: OutsourceChallanRecord): String = buildString {
        append(baseHeader(company, "JOBWORK OUTSOURCE CHALLAN", vc.challanNo, vc.challanDate))
        append("""
            <table>
              <tr><th>Jobwork Vendor</th><td><b>${escapeHtml(vc.vendorName)}</b></td><th>PRC / Batch</th><td>${escapeHtml(vc.prcNo)} / ${escapeHtml(vc.batchNo)}</td></tr>
              <tr><th>Process</th><td><b>${escapeHtml(vc.processName)}</b></td><th>Transport / Vehicle</th><td>${escapeHtml(vc.transportName)} / ${escapeHtml(vc.vehicleNo)}</td></tr>
            </table>
            <table>
              <tr><th>Item</th><th class="num">Challan Qty</th><th class="num">OK Qty</th><th class="num">Rej Qty</th><th class="num">Pending</th><th class="num">Mat. Weight (kg)</th><th class="num">Mat. Value (INR)</th></tr>
              <tr>
                <td>${escapeHtml(vc.productName)}</td>
                <td class="num">${numFmt.format(vc.challanQty)}</td>
                <td class="num">${numFmt.format(vc.okQty)}</td>
                <td class="num">${numFmt.format(vc.rejQty)}</td>
                <td class="num">${numFmt.format(vc.pendingQty)}</td>
                <td class="num">${numFmt.format(vc.materialWeight)}</td>
                <td class="num">${numFmt.format(vc.materialValue)}</td>
              </tr>
            </table>
        """.trimIndent())
        append(baseFooter())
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
}
