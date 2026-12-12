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

    fun buildPurchaseOrderHtml(company: CompanyInfo, po: PurchaseDocRecord): String = buildString {
        append(baseHeader(company, "PURCHASE ${po.docType}", po.docNo, po.docDate))
        append("""
            <table>
              <tr><th>Supplier</th><td><b>${escapeHtml(po.partyName)}</b></td><th>Supplier GSTIN</th><td>${escapeHtml(po.gstin)}</td></tr>
              <tr><th>Ref No.</th><td>${escapeHtml(po.refNo)}</td><th>Expected Delivery</th><td>${escapeHtml(po.deliveryDate)}</td></tr>
            </table>
            <table>
              <tr><th>Item Description</th><th>UOM</th><th class="num">Order Qty</th><th class="num">Rate (INR)</th><th class="num">Sub Total</th></tr>
              <tr>
                <td>${escapeHtml(po.itemName)}</td>
                <td>${escapeHtml(po.uom)}</td>
                <td class="num">${numFmt.format(po.orderQty)}</td>
                <td class="num">${numFmt.format(po.rate)}</td>
                <td class="num">${numFmt.format(po.subTotal)}</td>
              </tr>
              <tr><td colspan="4" class="num">CGST (${po.cgstPercent}%) + SGST (${po.sgstPercent}%) + IGST (${po.igstPercent}%)</td><td class="num">${numFmt.format(po.netAmount - po.subTotal)}</td></tr>
              <tr><th colspan="4" class="num">NET PAYABLE AMOUNT (INR)</th><th class="num">${numFmt.format(po.netAmount)}</th></tr>
            </table>
            <p><b>Remarks:</b> ${escapeHtml(po.remark)}</p>
        """.trimIndent())
        append(baseFooter())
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
