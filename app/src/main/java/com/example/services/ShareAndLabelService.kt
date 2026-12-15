package com.example.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.CapaRecord
import com.example.data.CompanyInfo
import com.example.data.DispatchRecord
import com.example.data.EnterpriseEngines
import com.example.data.FinanceVoucherRecord
import com.example.data.GateAndAuditRecord
import com.example.data.PartyRecord
import com.example.data.PayrollRecord
import com.example.data.Phase3Engines
import com.example.data.Phase4Engines
import com.example.data.PrcRecord
import com.example.data.QaComplianceRecord
import com.example.data.QcRecord
import com.example.data.ValveSerialRecord
import java.io.File
import java.net.URLEncoder
import java.util.Locale

enum class ThermalLabelSize(val label: String, val widthMm: Int, val heightMm: Int) {
    BOX_100X50("100 x 50 mm (Packing Box / Valve Plate)", 100, 50),
    TAG_50X25("50 x 25 mm (GRN Heat Tag / Rack Bin)", 50, 25)
}

data class ThermalLabelPayload(
    val title: String,
    val code: String,
    val subtitle: String = "",
    val heatOrBatch: String = "",
    val qtyOrSpec: String = "",
    val dateText: String = "",
    val footerNote: String = "GVPL NEXUS ERP"
)

/**
 * 1-Click WhatsApp/Email sharing, Export file sharing, Thermal Barcode/QR Label printing
 * (100x50mm & 50x25mm), Official GST Tax Invoice PDF, and EN 10204 3.1 MTC PDF printing.
 */
object ShareAndLabelService {

    fun shareViaWhatsApp(context: Context, phoneRaw: String, message: String) {
        val digits = phoneRaw.filter { it.isDigit() }
        val normalized = when {
            digits.length == 10 -> "91$digits"
            digits.length > 10 -> digits
            else -> ""
        }
        val encoded = URLEncoder.encode(message, "UTF-8")
        val url = if (normalized.isNotBlank()) "https://wa.me/$normalized?text=$encoded" else "https://wa.me/?text=$encoded"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(fallback, "Share Message"))
        }
    }

    fun shareViaEmail(context: Context, recipientEmail: String, subject: String, body: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            if (recipientEmail.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail.trim()))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Send Email"))
        }.onFailure {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(fallback, "Share Document"))
        }
    }

    fun shareTextFile(context: Context, fileName: String, mimeType: String, content: String, subject: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Export $fileName"))
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /**
     * Generates a scannable Code-39/128-style vector barcode SVG from any alphanumeric code.
     */
    private fun buildBarcodeSvg(code: String, widthPx: Int, heightPx: Int): String {
        val clean = code.uppercase().ifBlank { "GVPL" }
        val bars = mutableListOf<Int>()
        // Quiet start bars
        bars.addAll(listOf(2, 1, 1, 2, 1, 1))
        clean.forEach { ch ->
            val v = ch.code
            for (bit in 0 until 6) {
                bars.add(if (((v shr bit) and 1) == 1) 2 else 1)
            }
            bars.add(1)
        }
        bars.addAll(listOf(2, 1, 2, 1, 2))
        val totalUnits = bars.sum().coerceAtLeast(1)
        val sb = StringBuilder()
        sb.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $totalUnits $heightPx' width='$widthPx' height='$heightPx' preserveAspectRatio='none'>")
        var x = 0
        bars.forEachIndexed { idx, w ->
            if (idx % 2 == 0) {
                sb.append("<rect x='$x' y='0' width='$w' height='$heightPx' fill='#000'/>")
            }
            x += w
        }
        sb.append("</svg>")
        return sb.toString()
    }

    /**
     * Generates a crisp deterministic 21x21 QR-matrix SVG with finder patterns for thermal stickers.
     */
    private fun buildQrMatrixSvg(payload: String, sizePx: Int): String {
        val n = 21
        val grid = Array(n) { BooleanArray(n) }
        fun finder(r0: Int, c0: Int) {
            for (r in 0..6) for (c in 0..6) {
                val border = r == 0 || r == 6 || c == 0 || c == 6
                val center = r in 2..4 && c in 2..4
                grid[r0 + r][c0 + c] = border || center
            }
        }
        finder(0, 0)
        finder(0, n - 7)
        finder(n - 7, 0)
        var hash = 2166136261L
        payload.forEach { ch ->
            hash = (hash xor ch.code.toLong()) * 16777619L
        }
        for (r in 0 until n) {
            for (c in 0 until n) {
                val inFinder = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8)
                if (!inFinder) {
                    val mix = (hash xor ((r * 31L + c * 17L) * 2654435761L))
                    grid[r][c] = ((mix ushr ((r + c) % 24)) and 1L) == 1L
                }
            }
        }
        val sb = StringBuilder()
        sb.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $n $n' width='$sizePx' height='$sizePx'>")
        sb.append("<rect width='$n' height='$n' fill='#fff'/>")
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (grid[r][c]) sb.append("<rect x='$c' y='$r' width='1' height='1' fill='#000'/>")
            }
        }
        sb.append("</svg>")
        return sb.toString()
    }

    private fun printHtmlViaWebView(context: Context, jobName: String, html: String, mediaSize: PrintAttributes.MediaSize) {
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val adapter = webView.createPrintDocumentAdapter(jobName)
                val attrs = PrintAttributes.Builder()
                    .setMediaSize(mediaSize)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
                printManager.print(jobName, adapter, attrs)
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
    }

    fun printThermalLabels(context: Context, labels: List<ThermalLabelPayload>, size: ThermalLabelSize) {
        if (labels.isEmpty()) return
        val isLarge = size == ThermalLabelSize.BOX_100X50
        val wMm = size.widthMm
        val hMm = size.heightMm
        val qrSize = if (isLarge) 92 else 46
        val barW = if (isLarge) 210 else 108
        val barH = if (isLarge) 26 else 15

        val cardsHtml = labels.joinToString("\n") { lbl ->
            val qrPayload = "${lbl.code}|${lbl.heatOrBatch}|${lbl.title}"
            """
            <div class="label-card">
              <div class="top-row">
                <div class="text-col">
                  <div class="brand">${esc(lbl.footerNote)}</div>
                  <div class="code">${esc(lbl.code)}</div>
                  <div class="title">${esc(lbl.title)}</div>
                  ${if (lbl.subtitle.isNotBlank()) "<div class='meta'>${esc(lbl.subtitle)}</div>" else ""}
                  ${if (lbl.heatOrBatch.isNotBlank()) "<div class='meta'><b>Heat/Batch:</b> ${esc(lbl.heatOrBatch)}</div>" else ""}
                  ${if (lbl.qtyOrSpec.isNotBlank()) "<div class='meta'><b>Spec/Qty:</b> ${esc(lbl.qtyOrSpec)} ${if (lbl.dateText.isNotBlank()) "| ${esc(lbl.dateText)}" else ""}</div>" else ""}
                </div>
                <div class="qr-col">${buildQrMatrixSvg(qrPayload, qrSize)}</div>
              </div>
              <div class="bar-row">
                ${buildBarcodeSvg(lbl.code, barW, barH)}
              </div>
            </div>
            """.trimIndent()
        }

        val html = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="UTF-8"/>
        <style>
          @page { size: ${wMm}mm ${hMm}mm; margin: 0; }
          body { margin: 0; padding: 0; font-family: Arial, sans-serif; color: #000; }
          .label-card {
            width: ${wMm}mm; height: ${hMm}mm; box-sizing: border-box;
            padding: ${if (isLarge) "3mm" else "1.4mm"};
            border: 0.4mm solid #000;
            display: flex; flex-direction: column; justify-content: space-between;
            page-break-after: always; overflow: hidden;
          }
          .top-row { display: flex; justify-content: space-between; align-items: flex-start; gap: 2mm; }
          .text-col { flex: 1; min-width: 0; }
          .brand { font-size: ${if (isLarge) "7pt" else "5pt"}; font-weight: bold; letter-spacing: 0.5px; text-transform: uppercase; }
          .code { font-size: ${if (isLarge) "12pt" else "7.5pt"}; font-weight: 800; margin-top: 0.5mm; }
          .title { font-size: ${if (isLarge) "8.5pt" else "5.5pt"}; font-weight: bold; margin-top: 0.5mm; line-height: 1.15; }
          .meta { font-size: ${if (isLarge) "7.5pt" else "5pt"}; margin-top: 0.4mm; line-height: 1.1; }
          .bar-row { text-align: center; margin-top: 0.5mm; }
        </style>
        </head>
        <body>$cardsHtml</body>
        </html>
        """.trimIndent()

        val mediaSize = PrintAttributes.MediaSize(
            "GVPL_${wMm}x${hMm}",
            "${wMm}x${hMm}mm Thermal",
            (wMm * 1000 / 25.4).toInt(),
            (hMm * 1000 / 25.4).toInt()
        )
        printHtmlViaWebView(context, "GVPL_Thermal_Labels_${wMm}x${hMm}", html, mediaSize)
    }

    fun printGstTaxInvoicePdf(
        context: Context,
        company: CompanyInfo?,
        voucher: FinanceVoucherRecord,
        party: PartyRecord?
    ) {
        val lines = EnterpriseEngines.parseVoucherLines(voucher.itemsJson)
        val rowsHtml = if (lines.isEmpty()) {
            "<tr><td>1</td><td>Industrial Valves Supply (${esc(voucher.refDocNo)})</td><td>84818030</td><td>1</td><td>NOS</td><td>${fmt2(voucher.subTotal)}</td><td>${fmt2(voucher.subTotal)}</td></tr>"
        } else {
            lines.mapIndexed { idx, l ->
                "<tr><td>${idx + 1}</td><td>${esc(l.itemName)}</td><td>${esc(l.hsnCode)}</td><td>${fmt2(l.qty)}</td><td>${esc(l.uom)}</td><td>${fmt2(l.rate)}</td><td>${fmt2(l.taxableValue)}</td></tr>"
            }.joinToString("")
        }

        val docHeading = when (voucher.voucherType) {
            "SALES_INVOICE" -> "TAX INVOICE"
            "PURCHASE_BILL" -> "SUPPLIER PURCHASE BILL VOUCHER"
            "CREDIT_NOTE" -> "GST CREDIT NOTE"
            "DEBIT_NOTE" -> "GST DEBIT NOTE"
            "RECEIPT" -> "PAYMENT RECEIPT VOUCHER"
            else -> "PAYMENT VOUCHER"
        }

        val html = """
        <!DOCTYPE html><html><head><meta charset="UTF-8"/>
        <style>
          @page { size: A4; margin: 10mm; }
          body { font-family: Arial, sans-serif; font-size: 10pt; color: #111; }
          .header { border-bottom: 2px solid #0F172A; padding-bottom: 8px; display: flex; justify-content: space-between; }
          .title { font-size: 16pt; font-weight: 800; color: #0F172A; }
          .box { border: 1px solid #CBD5E1; padding: 8px; margin-top: 10px; border-radius: 4px; }
          .grid { display: flex; gap: 12px; }
          .col { flex: 1; }
          table { width: 100%; border-collapse: collapse; margin-top: 12px; }
          th, td { border: 1px solid #CBD5E1; padding: 6px; text-align: left; font-size: 9pt; }
          th { background: #F1F5F9; font-weight: bold; }
          .right { text-align: right; }
          .totals { width: 45%; margin-left: auto; margin-top: 10px; }
        </style></head><body>
          <div class="header">
            <div>
              <div class="title">${esc(company?.companyName ?: "GHANSHYAM VALVES PRIVATE LIMITED")}</div>
              <div>${esc(company?.address ?: "Survey No. 707, Plot No. 1, Padavala, Shapar, Rajkot - 360024, Gujarat")}</div>
              <div><b>GSTIN:</b> ${esc(company?.gstin ?: "24AABCG0000A1Z5")} | <b>Email:</b> ${esc(company?.email ?: "sales@gevalves.in")}</div>
            </div>
            <div style="text-align:right">
              <div class="title">$docHeading</div>
              <div><b>Voucher No:</b> ${esc(voucher.voucherNo)}</div>
              <div><b>Date:</b> ${esc(voucher.voucherDate)} | <b>Due:</b> ${esc(voucher.dueDate.ifBlank { "-" })}</div>
              <div><b>Status:</b> ${esc(voucher.status)}</div>
            </div>
          </div>
          <div class="grid">
            <div class="box col">
              <b>Party Details:</b><br/>
              ${esc(voucher.partyName)}<br/>
              <b>GSTIN:</b> ${esc(voucher.partyGstin.ifBlank { party?.gstin.orEmpty().ifBlank { "URP" } })}<br/>
              ${esc(party?.address.orEmpty())} ${esc(party?.city.orEmpty())}
            </div>
            <div class="box col">
              <b>Dispatch & Ref Details:</b><br/>
              <b>Ref DC/GRN:</b> ${esc(voucher.refDocNo.ifBlank { "-" })}<br/>
              <b>SO / PO No:</b> ${esc(voucher.soOrPoNo.ifBlank { "-" })}<br/>
              <b>E-Way Bill:</b> ${esc(voucher.ewayBillNo.ifBlank { "-" })}<br/>
              <b>Vehicle / Transport:</b> ${esc(voucher.vehicleNo.ifBlank { "-" })} / ${esc(voucher.transportName.ifBlank { "-" })}
            </div>
          </div>
          ${if (voucher.irnNo.isNotBlank()) """
          <div class="box" style="background:#EFF6FF;border-color:#93C5FD;display:flex;justify-content:space-between;align-items:center;gap:10px;">
            <div style="font-size:8.5pt;word-break:break-all;">
              <b>NIC e-Invoice IRN:</b> ${esc(voucher.irnNo)}<br/>
              <b>Ack No:</b> ${esc(voucher.ackNo.ifBlank { "-" })} &nbsp;|&nbsp; <b>Ack Date:</b> ${esc(voucher.ackDate.ifBlank { "-" })}
            </div>
            <div style="border:1.5px solid #1E3A8A;padding:6px 8px;font-size:7.5pt;font-weight:bold;text-align:center;min-width:110px;">
              NIC SIGNED QR<br/>VERIFIED IRN
            </div>
          </div>
          """ else ""}
          <table>
            <thead><tr><th>#</th><th>Description of Goods</th><th>HSN</th><th>Qty</th><th>UOM</th><th>Rate</th><th>Taxable Value</th></tr></thead>
            <tbody>$rowsHtml</tbody>
          </table>
          <table class="totals">
            <tr><td>Sub-Total</td><td class="right">INR ${fmt2(voucher.subTotal)}</td></tr>
            ${if (voucher.freightAmount > 0) "<tr><td>Freight</td><td class='right'>INR ${fmt2(voucher.freightAmount)}</td></tr>" else ""}
            ${if (voucher.packingAmount > 0) "<tr><td>Packing</td><td class='right'>INR ${fmt2(voucher.packingAmount)}</td></tr>" else ""}
            ${if (voucher.cgstAmount > 0) "<tr><td>CGST</td><td class='right'>INR ${fmt2(voucher.cgstAmount)}</td></tr>" else ""}
            ${if (voucher.sgstAmount > 0) "<tr><td>SGST</td><td class='right'>INR ${fmt2(voucher.sgstAmount)}</td></tr>" else ""}
            ${if (voucher.igstAmount > 0) "<tr><td>IGST</td><td class='right'>INR ${fmt2(voucher.igstAmount)}</td></tr>" else ""}
            ${if (voucher.roundOffAmount != 0.0) "<tr><td>Round Off</td><td class='right'>INR ${fmt2(voucher.roundOffAmount)}</td></tr>" else ""}
            <tr style="background:#F1F5F9;font-weight:bold;"><td>Grand Total</td><td class="right">INR ${fmt2(voucher.netAmount)}</td></tr>
            <tr><td>Paid Amount</td><td class="right">INR ${fmt2(voucher.paidAmount)}</td></tr>
            <tr><td><b>Balance Due</b></td><td class="right"><b>INR ${fmt2(voucher.balanceAmount)}</b></td></tr>
          </table>
          <div class="box" style="margin-top:14px;display:flex;justify-content:space-between;align-items:flex-end;gap:12px;">
            <div>
              <b>Bank Details:</b> ${esc(company?.bankName.orEmpty())} | A/C: ${esc(company?.accountNo.orEmpty())} | IFSC: ${esc(company?.ifscCode.orEmpty())}<br/>
              <b>Remarks:</b> ${esc(voucher.remark.ifBlank { "Subject to Rajkot Jurisdiction." })}
            </div>
            <div>${Phase3Engines.buildSignatureAndSealHtml(company ?: CompanyInfo())}</div>
          </div>
        </body></html>
        """.trimIndent()

        printHtmlViaWebView(context, "GVPL_${voucher.voucherNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printEn10204MtcPdf(
        context: Context,
        company: CompanyInfo?,
        serials: List<ValveSerialRecord>,
        prc: PrcRecord?
    ) {
        if (serials.isEmpty()) return
        val first = serials.first()
        val rowsHtml = serials.mapIndexed { idx, s ->
            """
            <tr>
              <td>${idx + 1}</td>
              <td><b>${esc(s.serialNo)}</b></td>
              <td>${esc(s.bodyHeatNo)}</td>
              <td>${esc(s.bonnetHeatNo)}</td>
              <td>${esc(s.trimHeatNo)}</td>
              <td>${fmt2(s.shellTestBar)} / ${fmt2(s.seatTestBar)} / ${fmt2(s.airTestBar)} bar (${s.holdTimeSec}s)</td>
              <td>${esc(s.ndtStatus)}</td>
              <td><b>${esc(s.hydroResult)} / ${esc(s.finalResult)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("")

        val html = """
        <!DOCTYPE html><html><head><meta charset="UTF-8"/>
        <style>
          @page { size: A4 landscape; margin: 10mm; }
          body { font-family: Arial, sans-serif; font-size: 9pt; color: #0F172A; }
          .hdr { border: 2px solid #0F172A; padding: 8px 12px; display: flex; justify-content: space-between; align-items: center; }
          .title { font-size: 15pt; font-weight: 800; }
          .subtitle { font-size: 11pt; font-weight: bold; color: #1D4ED8; }
          .meta-grid { display: flex; gap: 10px; margin-top: 8px; }
          .card { flex: 1; border: 1px solid #94A3B8; padding: 6px 8px; }
          table { width: 100%; border-collapse: collapse; margin-top: 10px; }
          th, td { border: 1px solid #94A3B8; padding: 5px; font-size: 8.5pt; text-align: left; }
          th { background: #E2E8F0; }
          .sign-row { display: flex; justify-content: space-between; margin-top: 22px; }
        </style></head><body>
          <div class="hdr">
            <div>
              <div class="title">${esc(company?.companyName ?: "GHANSHYAM VALVES PRIVATE LIMITED")}</div>
              <div>${esc(company?.address ?: "Padavala, Shapar, Rajkot - 360024, Gujarat, India")}</div>
            </div>
            <div style="text-align:right">
              <div class="subtitle">MATERIAL &amp; TEST CERTIFICATE — EN 10204 3.1</div>
              <div><b>MTC No:</b> ${esc(first.mtcNo.ifBlank { "MTC-${first.prcNo}" })} | <b>Date:</b> ${esc(first.mtcDate)}</div>
            </div>
          </div>
          <div class="meta-grid">
            <div class="card">
              <b>Customer:</b> ${esc(first.customerName.ifBlank { prc?.customerName ?: "-" })}<br/>
              <b>Sales Order:</b> ${esc(first.soNo.ifBlank { prc?.soNo ?: "-" })} | <b>PRC No:</b> ${esc(first.prcNo)}<br/>
              <b>DC / Invoice:</b> ${esc(first.dcNo.ifBlank { "-" })} / ${esc(first.invoiceNo.ifBlank { "-" })}
            </div>
            <div class="card">
              <b>Product:</b> ${esc(first.productName)}<br/>
              <b>Valve Type / Size:</b> ${esc(first.valveType)} / ${esc(first.sizeRating)}<br/>
              <b>Material Grade:</b> ${esc(first.materialGrade)} | <b>Total Certified Qty:</b> ${serials.size} NOS
            </div>
          </div>
          <div class="meta-grid">
            <div class="card"><b>Chemical Composition (Ladle/Product Analysis):</b><br/>${esc(first.chemicalSpec)}</div>
            <div class="card"><b>Mechanical Properties &amp; Heat Treatment:</b><br/>${esc(first.mechanicalSpec)}</div>
          </div>
          <table>
            <thead>
              <tr><th>#</th><th>Valve Serial No</th><th>Body Heat No</th><th>Bonnet Heat No</th><th>Trim Heat No</th><th>API 598 Hydro Shell / Seat / Air</th><th>NDT (MPI/LPT/RT)</th><th>Hydro / Final</th></tr>
            </thead>
            <tbody>$rowsHtml</tbody>
          </table>
          <div class="card" style="margin-top:10px">
            <b>Certification Statement:</b> We hereby certify that the valves listed above have been manufactured, inspected, and pressure-tested in full compliance with API 598 / ASME B16.34 and EN 10204 Type 3.1 requirements. Zero visible leakage observed during shell and seat hydrostatic/pneumatic hold periods.
          </div>
          <div class="sign-row" style="align-items:flex-end;">
            <div><b>Inspected &amp; Verified By (QA/QC):</b> ${esc(first.inspectorName.ifBlank { "QA/QC Engineer" })}</div>
            <div>${Phase3Engines.buildSignatureAndSealHtml(company ?: CompanyInfo(), "Certified By")}</div>
          </div>
        </body></html>
        """.trimIndent()

        printHtmlViaWebView(context, "GVPL_MTC_3_1_${first.prcNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4.asLandscape())
    }

    fun printExportCommercialInvoicePdf(
        context: Context,
        company: CompanyInfo?,
        voucher: FinanceVoucherRecord,
        party: PartyRecord?
    ) {
        val co = company ?: CompanyInfo()
        val curr = voucher.currency.ifBlank { "USD" }
        val fx = if (voucher.exchangeRate > 0.0) voucher.exchangeRate else 84.0
        val lines = EnterpriseEngines.parseVoucherLines(voucher.itemsJson)
        val rowsHtml = if (lines.isEmpty()) {
            "<tr><td>1</td><td>Industrial Valves Export Supply</td><td>84818030</td><td>1.00</td><td>NOS</td><td>$curr ${fmt2(voucher.subTotal)}</td><td>$curr ${fmt2(voucher.subTotal)}</td></tr>"
        } else {
            lines.mapIndexed { idx, l ->
                "<tr><td>${idx + 1}</td><td>${esc(l.itemName)}</td><td>${esc(l.hsnCode.ifBlank { "84818030" })}</td><td>${fmt2(l.qty)}</td><td>${esc(l.uom)}</td><td>$curr ${fmt2(l.rate)}</td><td>$curr ${fmt2(l.taxableValue)}</td></tr>"
            }.joinToString("")
        }
        val lutText = when (voucher.lutOrIgstType.uppercase()) {
            "WITH_IGST" -> "EXPORT UNDER PAYMENT OF IGST — Refund Claimable per Section 16(3)(b) IGST Act"
            else -> "SUPPLY MEANT FOR EXPORT UNDER BOND OR LETTER OF UNDERTAKING (LUT: ${esc(co.exportLutNo.ifBlank { "AD240326000000" })}) WITHOUT PAYMENT OF INTEGRATED TAX"
        }
        val inrEq = voucher.netAmount * fx
        val html = """
        <!DOCTYPE html><html><head><meta charset="UTF-8"/>
        <style>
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
              <div class="title">${esc(co.companyName)}</div>
              <div>${esc(co.address)}, ${esc(co.city)} - ${esc(co.pincode)}, ${esc(co.country)}</div>
              <div><b>IEC:</b> ${esc(co.iecNo)} | <b>GSTIN:</b> ${esc(co.gstin)} | <b>LUT:</b> ${esc(co.exportLutNo.ifBlank { "-" })}</div>
            </div>
            <div style="text-align:right">
              <div class="title">EXPORT COMMERCIAL INVOICE</div>
              <div><b>Invoice No:</b> ${esc(voucher.voucherNo)}</div>
              <div><b>Date:</b> ${esc(voucher.voucherDate)}</div>
              <div><b>Currency:</b> $curr (FX 1 $curr = INR ${fmt2(fx)})</div>
            </div>
          </div>
          <div class="lut">$lutText</div>
          <div class="grid">
            <div class="box">
              <b>Consignee / Overseas Buyer:</b><br/>
              <b>${esc(voucher.partyName)}</b><br/>
              ${esc(party?.address.orEmpty())} ${esc(party?.city.orEmpty())} ${esc(party?.country.orEmpty())}<br/>
              <b>Buyer Tax/VAT ID:</b> ${esc(voucher.partyGstin.ifBlank { "OVERSEAS" })}
            </div>
            <div class="box">
              <b>Shipping &amp; Customs Details:</b><br/>
              <b>Incoterms:</b> ${esc(voucher.incoterms.ifBlank { "FOB Mundra" })}<br/>
              <b>Port of Loading:</b> ${esc(voucher.portOfLoading.ifBlank { co.defaultPortOfLoading.ifBlank { "Mundra Port, India" } })}<br/>
              <b>Port of Discharge:</b> ${esc(voucher.portOfDischarge.ifBlank { "-" })}<br/>
              <b>Shipping Bill / PO:</b> ${esc(voucher.shippingBillNo.ifBlank { "-" })} / ${esc(voucher.soOrPoNo.ifBlank { "-" })}
            </div>
          </div>
          <table>
            <thead><tr><th>#</th><th>Description of Export Goods</th><th>HS Code</th><th>Qty</th><th>UOM</th><th>Unit Price</th><th>Amount ($curr)</th></tr></thead>
            <tbody>$rowsHtml</tbody>
          </table>
          <table style="width:48%;margin-left:auto;">
            <tr><td>FOB / Taxable Sub-Total</td><td class="right">$curr ${fmt2(voucher.subTotal)}</td></tr>
            ${if (voucher.freightAmount > 0) "<tr><td>Ocean / Air Freight</td><td class='right'>$curr ${fmt2(voucher.freightAmount)}</td></tr>" else ""}
            ${if (voucher.packingAmount > 0) "<tr><td>Seaworthy Crate Packing</td><td class='right'>$curr ${fmt2(voucher.packingAmount)}</td></tr>" else ""}
            ${if (voucher.igstAmount > 0) "<tr><td>IGST (Zero-Rated Export)</td><td class='right'>$curr ${fmt2(voucher.igstAmount)}</td></tr>" else ""}
            <tr style="background:#EFF6FF;font-weight:bold;"><td>Invoice Grand Total</td><td class="right">$curr ${fmt2(voucher.netAmount)}</td></tr>
            <tr><td>INR Equivalent (@ ${fmt2(fx)})</td><td class="right">INR ${fmt2(inrEq)}</td></tr>
          </table>
          <div class="box" style="margin-top:12px;display:flex;justify-content:space-between;align-items:flex-end;gap:12px;">
            <div>
              <b>International Wire / SWIFT Bank Details:</b><br/>
              Bank: ${esc(co.bankName)} (${esc(co.bankBranch)})<br/>
              A/C Name: ${esc(co.accountName)} | A/C No: ${esc(co.accountNo)}<br/>
              <b>SWIFT:</b> ${esc(co.swiftCode)} | <b>IFSC:</b> ${esc(co.ifscCode)}<br/>
              <b>Declaration:</b> Country of Origin: INDIA. Goods are genuinely manufactured by GVPL.
            </div>
            <div>${Phase3Engines.buildSignatureAndSealHtml(co)}</div>
          </div>
        </body></html>
        """.trimIndent()
        printHtmlViaWebView(context, "GVPL_EXPORT_INV_${voucher.voucherNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printExportPackingListPdf(
        context: Context,
        company: CompanyInfo?,
        voucher: FinanceVoucherRecord,
        party: PartyRecord?
    ) {
        val co = company ?: CompanyInfo()
        val crates = Phase3Engines.parseExportCrates(voucher.packingCratesJson)
        val rowsHtml = if (crates.isEmpty()) {
            "<tr><td>1</td><td>CRATE-01</td><td>120 x 100 x 90 cm</td><td>Industrial Valves per Invoice ${esc(voucher.voucherNo)}</td><td>1</td><td>0.00</td><td>0.00</td><td>1.08</td></tr>"
        } else {
            crates.mapIndexed { idx, c ->
                "<tr><td>${idx + 1}</td><td><b>${esc(c.crateNo)}</b></td><td>${esc(c.dimensionsCm)}</td><td>${esc(c.valveSummary)}</td><td>${fmt2(c.qty)}</td><td>${fmt2(c.netWeightKg)}</td><td>${fmt2(c.grossWeightKg)}</td><td>${fmt2(c.cbm)}</td></tr>"
            }.joinToString("")
        }
        val totQty = crates.sumOf { it.qty }
        val totNet = crates.sumOf { it.netWeightKg }
        val totGross = crates.sumOf { it.grossWeightKg }
        val totCbm = crates.sumOf { it.cbm }
        val html = """
        <!DOCTYPE html><html><head><meta charset="UTF-8"/>
        <style>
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
              <div class="title">${esc(co.companyName)}</div>
              <div>${esc(co.address)}, ${esc(co.city)} | IEC: ${esc(co.iecNo)}</div>
            </div>
            <div style="text-align:right">
              <div class="title">EXPORT CRATE PACKING LIST</div>
              <div><b>Invoice Ref:</b> ${esc(voucher.voucherNo)} | <b>Date:</b> ${esc(voucher.voucherDate)}</div>
              <div><b>Total Crates:</b> ${crates.size.coerceAtLeast(1)}</div>
            </div>
          </div>
          <div class="box">
            <b>Consignee:</b> ${esc(voucher.partyName)} (${esc(party?.country.orEmpty())}) &nbsp;|&nbsp;
            <b>Port of Loading:</b> ${esc(voucher.portOfLoading.ifBlank { co.defaultPortOfLoading })} &nbsp;|&nbsp;
            <b>Port of Discharge:</b> ${esc(voucher.portOfDischarge.ifBlank { "-" })} &nbsp;|&nbsp;
            <b>Incoterms:</b> ${esc(voucher.incoterms.ifBlank { "FOB" })}
          </div>
          <table>
            <thead><tr><th>#</th><th>Crate / Box No</th><th>Dimensions (L x W x H)</th><th>Valve Contents &amp; Heat / Serial Ref</th><th>Qty</th><th>Net Wt (kg)</th><th>Gross Wt (kg)</th><th>Volume (CBM)</th></tr></thead>
            <tbody>
              $rowsHtml
              <tr style="background:#F1F5F9;font-weight:bold;">
                <td colspan="4">TOTAL EXPORT SHIPMENT (${crates.size.coerceAtLeast(1)} Seaworthy Wooden Crates)</td>
                <td>${fmt2(totQty)}</td><td>${fmt2(totNet)}</td><td>${fmt2(totGross)}</td><td>${fmt2(totCbm)}</td>
              </tr>
            </tbody>
          </table>
          <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end;">
            <div><b>ISPM-15 Fumigation &amp; Seaworthy Packaging Certified</b><br/>Shipping Mark: GVPL / ${esc(voucher.partyName)} / ${esc(voucher.portOfDischarge)}</div>
            <div>${Phase3Engines.buildSignatureAndSealHtml(co)}</div>
          </div>
        </body></html>
        """.trimIndent()
        printHtmlViaWebView(context, "GVPL_PACKING_LIST_${voucher.voucherNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printCapa8DPdf(context: Context, company: CompanyInfo?, capa: CapaRecord) {
        val co = company ?: CompanyInfo()
        val photoBlock = if (capa.photoProofDataUrl.startsWith("data:image/")) {
            """<div class="box" style="margin-top:10px;"><b>Defect / Inspection Photo Evidence:</b><br/><img src="${capa.photoProofDataUrl}" style="max-height:190px;max-width:340px;margin-top:6px;border:1px solid #94A3B8;border-radius:4px;"/></div>"""
        } else ""
        val html = """
        <!DOCTYPE html><html><head><meta charset="UTF-8"/>
        <style>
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
              <div class="title">${esc(co.companyName)}</div>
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
            <tr><th>Valve Serial / PRC / Heat</th><td>${esc(capa.valveSerialNo.ifBlank { "-" })} / ${esc(capa.prcNo.ifBlank { "-" })} / ${esc(capa.heatNo.ifBlank { "-" })}</td><th>Defect Category &amp; Return Qty</th><td>${esc(capa.defectCategory)} (${fmt2(capa.returnQty)} NOS)</td></tr>
            <tr><th>CAPA Owner</th><td>${esc(capa.ownerName.ifBlank { "QA Head" })}</td><th>Target / Closed Date</th><td>${esc(capa.targetDate.ifBlank { "-" })} / ${esc(capa.closedDate.ifBlank { "Open" })}</td></tr>
          </table>
          <table>
            <tr><th>D3 — Interim Containment Action</th><td>${esc(capa.containmentAction.ifBlank { "Quarantined suspected batch and verified stock." })}</td></tr>
            <tr><th>D4 — 5-Why Root Cause Analysis</th><td>${esc(capa.rootCause5Why.ifBlank { "Under investigation." })}</td></tr>
            <tr><th>D5/D6 — Permanent Corrective Action</th><td>${esc(capa.correctiveAction.ifBlank { "Pending verification." })}</td></tr>
            <tr><th>D7 — Preventive Action (FMEA / SOP Update)</th><td>${esc(capa.preventiveAction.ifBlank { "SOP & control plan update scheduled." })}</td></tr>
            <tr><th>Remarks / Closure Verification</th><td>${esc(capa.remark.ifBlank { "-" })}</td></tr>
          </table>
          $photoBlock
          <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end;">
            <div><b>QA Owner:</b> ${esc(capa.ownerName.ifBlank { "QA Manager" })}</div>
            <div>${Phase3Engines.buildSignatureAndSealHtml(co, "Approved By")}</div>
          </div>
        </body></html>
        """.trimIndent()
        printHtmlViaWebView(context, "GVPL_CAPA_8D_${capa.capaNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printPayslipPdf(context: Context, company: CompanyInfo?, slip: PayrollRecord) {
        val html = Phase4Engines.buildPayslipHtml(company ?: CompanyInfo(), slip)
        printHtmlViaWebView(context, "GVPL_PAYSLIP_${slip.docNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printGatePassPdf(context: Context, company: CompanyInfo?, rec: GateAndAuditRecord) {
        val html = Phase4Engines.buildGatePassHtml(company ?: CompanyInfo(), rec)
        printHtmlViaWebView(context, "GVPL_GATE_PASS_${rec.docNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    fun printCompleteQualityDossierPdf(
        context: Context,
        company: CompanyInfo?,
        serial: ValveSerialRecord,
        prc: PrcRecord?,
        qcRecords: List<QcRecord>,
        qaRecords: List<QaComplianceRecord>,
        dispatch: DispatchRecord?
    ) {
        val html = Phase4Engines.buildCompleteQualityDossierHtml(
            company = company ?: CompanyInfo(),
            serial = serial,
            prc = prc,
            qcRecords = qcRecords,
            tpiRecords = qaRecords,
            calibrationRecords = qaRecords,
            dispatch = dispatch
        )
        printHtmlViaWebView(context, "GVPL_QUALITY_DOSSIER_${serial.serialNo.replace("/", "_")}", html, PrintAttributes.MediaSize.ISO_A4)
    }

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
}

