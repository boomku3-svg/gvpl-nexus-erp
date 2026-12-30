package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * GVPL Nexus ERP Phase 2 Enterprise Domain Engines:
 * - PO Management Approval Gate (> 50,000 INR)
 * - GST Billing, Party 30/60/90d Ageing Ledger, Tally Prime XML, GSTR-1/3B CSV, NIC E-Way Bill JSON
 * - PRC Actual Job Costing & Profit Margin Engine
 * - Client-Supplied Forging Reconciliation Ledger
 * - Material Grade EN 10204 3.1 Chemical/Mechanical Presets & Sequential Serial Generator
 * - Monthly HR Payroll & Overtime Register + Operator Efficiency Leaderboard
 */
object EnterpriseEngines {

    const val PO_APPROVAL_THRESHOLD_INR = 50_000.0
    const val PO_APPROVAL_TAG = "[APPROVAL_REQUIRED>50K]"

    // -------------------------------------------------------------------------
    // 1. MANAGEMENT PO APPROVAL GATE (> 50,000 INR)
    // -------------------------------------------------------------------------
    fun requiresManagementApproval(po: PurchaseDocRecord): Boolean {
        if (!po.docType.equals("PO", ignoreCase = true)) return false
        return po.netAmount > PO_APPROVAL_THRESHOLD_INR && po.status.equals("PENDING", ignoreCase = true)
    }

    fun isHighValuePo(netAmount: Double): Boolean = netAmount > PO_APPROVAL_THRESHOLD_INR

    // -------------------------------------------------------------------------
    // 2. GST VOUCHER LINE ITEMS + TALLY XML + GSTR-1/3B CSV + E-WAY BILL JSON
    // -------------------------------------------------------------------------
    data class VoucherLineItem(
        val itemName: String = "",
        val hsnCode: String = "84818030",
        val uom: String = "NOS",
        val qty: Double = 1.0,
        val rate: Double = 0.0,
        val gstPercent: Double = 18.0,
        val batchOrHeatNo: String = ""
    ) {
        val taxableValue: Double get() = qty * rate
        val taxAmount: Double get() = taxableValue * gstPercent / 100.0
        val lineTotal: Double get() = taxableValue + taxAmount
    }

    fun parseVoucherLines(itemsJson: String): List<VoucherLineItem> {
        if (itemsJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(itemsJson)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                VoucherLineItem(
                    itemName = o.optString("itemName", ""),
                    hsnCode = o.optString("hsnCode", "84818030").ifBlank { "84818030" },
                    uom = o.optString("uom", "NOS").ifBlank { "NOS" },
                    qty = o.optDouble("qty", 0.0),
                    rate = o.optDouble("rate", 0.0),
                    gstPercent = o.optDouble("gstPercent", 18.0),
                    batchOrHeatNo = o.optString("batchOrHeatNo", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun serializeVoucherLines(lines: List<VoucherLineItem>): String {
        val arr = JSONArray()
        lines.forEach { l ->
            arr.put(JSONObject().apply {
                put("itemName", l.itemName)
                put("hsnCode", l.hsnCode)
                put("uom", l.uom)
                put("qty", l.qty)
                put("rate", l.rate)
                put("gstPercent", l.gstPercent)
                put("batchOrHeatNo", l.batchOrHeatNo)
            })
        }
        return arr.toString()
    }

    fun nextVoucherNo(vouchers: List<FinanceVoucherRecord>, voucherType: String, fy: String): String =
        AccountsGstValidation.nextVoucherDocNo(voucherType, fy, vouchers)

    data class PartyAgeingRow(
        val partyName: String,
        val partyType: String,
        val partyGstin: String,
        val totalInvoiced: Double,
        val totalSettled: Double,
        val netBalance: Double,
        val bucket0To30: Double,
        val bucket31To60: Double,
        val bucket61To90: Double,
        val bucket90Plus: Double,
        val overdueDaysMax: Int,
        val openVoucherCount: Int,
        val phone: String = "",
        val email: String = ""
    )

    fun parseFlexibleDate(dateStr: String): Date? {
        val clean = dateStr.trim()
        if (clean.isBlank()) return null
        val patterns = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yy")
        for (p in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(p, Locale.US)
                sdf.isLenient = false
                return sdf.parse(clean)
            }
        }
        return null
    }

    fun daysSince(dateStr: String): Int {
        val d = parseFlexibleDate(dateStr) ?: return 0
        val diffMs = System.currentTimeMillis() - d.time
        return (diffMs / (1000L * 60L * 60L * 24L)).toInt().coerceAtLeast(0)
    }

    fun addDaysToDate(dateStr: String, days: Int): String {
        val base = parseFlexibleDate(dateStr) ?: Date()
        val cal = Calendar.getInstance().apply {
            time = base
            add(Calendar.DAY_OF_YEAR, days)
        }
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(cal.time)
    }

    fun computePartyAgeingLedger(
        vouchers: List<FinanceVoucherRecord>,
        parties: List<PartyRecord>
    ): List<PartyAgeingRow> {
        val partyLookup = parties.associateBy { it.companyName.trim().uppercase() }
        val activeVouchers = vouchers.filter { it.status != "CANCELLED" }
        val grouped = activeVouchers.groupBy { it.partyName.trim().uppercase() }
        return grouped.mapNotNull { (key, list) ->
            if (key.isBlank()) return@mapNotNull null
            val displayName = list.first().partyName.trim()
            val party = partyLookup[key]
            val pType = party?.partyType?.ifBlank { list.first().partyType } ?: list.first().partyType.ifBlank { "CUSTOMER" }
            val isSupplier = pType.equals("SUPPLIER", true) || pType.equals("VENDOR", true) ||
                list.any { it.voucherType == "PURCHASE_BILL" }

            var invoiced = 0.0
            var settled = 0.0
            var b0 = 0.0
            var b31 = 0.0
            var b61 = 0.0
            var b90 = 0.0
            var maxOverdue = 0
            var openCount = 0

            list.forEach { v ->
                val fx = if ((v.isExport || v.voucherType == "EXPORT_INVOICE") && v.exchangeRate > 0.0) v.exchangeRate else 1.0
                val netInr = v.netAmount * fx
                val paidInr = v.paidAmount * fx
                when (v.voucherType) {
                    "SALES_INVOICE", "EXPORT_INVOICE", "PURCHASE_BILL" -> {
                        invoiced += netInr
                        settled += paidInr
                        val bal = (netInr - paidInr).coerceAtLeast(0.0)
                        if (bal > 0.5) {
                            openCount++
                            val age = daysSince(v.dueDate.ifBlank { v.voucherDate })
                            maxOverdue = max(maxOverdue, age)
                            when {
                                age <= 30 -> b0 += bal
                                age <= 60 -> b31 += bal
                                age <= 90 -> b61 += bal
                                else -> b90 += bal
                            }
                        }
                    }
                    "RECEIPT" -> {
                        if (!isSupplier && v.refDocNo.isBlank()) settled += netInr
                    }
                    "PAYMENT" -> {
                        if (isSupplier && v.refDocNo.isBlank()) settled += netInr
                    }
                    "CREDIT_NOTE" -> settled += netInr
                    "DEBIT_NOTE" -> invoiced += netInr
                }
            }
            val netBal = (invoiced - settled).coerceAtLeast(0.0)
            PartyAgeingRow(
                partyName = displayName,
                partyType = if (isSupplier) "SUPPLIER" else "CUSTOMER",
                partyGstin = party?.gstin?.ifBlank { list.first().partyGstin } ?: list.first().partyGstin,
                totalInvoiced = invoiced,
                totalSettled = settled,
                netBalance = netBal,
                bucket0To30 = b0,
                bucket31To60 = b31,
                bucket61To90 = b61,
                bucket90Plus = b90,
                overdueDaysMax = maxOverdue,
                openVoucherCount = openCount,
                phone = party?.whatsapp?.ifBlank { party.mobile } ?: "",
                email = party?.email ?: ""
            )
        }.sortedByDescending { it.netBalance }
    }

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun toTallyDate(dateStr: String): String {
        val d = parseFlexibleDate(dateStr) ?: Date()
        return SimpleDateFormat("yyyyMMdd", Locale.US).format(d)
    }

    /**
     * Official Tally Prime XML Import Envelope (Vouchers).
     */
    fun generateTallyPrimeXml(company: CompanyInfo?, vouchers: List<FinanceVoucherRecord>): String {
        val companyName = xmlEscape(company?.companyName?.ifBlank { "Ghanshyam Valves Private Limited" } ?: "Ghanshyam Valves Private Limited")
        val sb = StringBuilder()
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<ENVELOPE>")
        sb.appendLine("  <HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER>")
        sb.appendLine("  <BODY>")
        sb.appendLine("    <IMPORTDATA>")
        sb.appendLine("      <REQUESTDESC>")
        sb.appendLine("        <REPORTNAME>Vouchers</REPORTNAME>")
        sb.appendLine("        <STATICVARIABLES><SVCURRENTCOMPANY>$companyName</SVCURRENTCOMPANY></STATICVARIABLES>")
        sb.appendLine("      </REQUESTDESC>")
        sb.appendLine("      <REQUESTDATA>")
        vouchers.filter { it.status != "CANCELLED" }.forEach { v ->
            val isExportDoc = v.isExport || v.voucherType == "EXPORT_INVOICE"
            val fx = if (isExportDoc && v.exchangeRate > 0.0) v.exchangeRate else 1.0
            val vchType = when (v.voucherType) {
                "SALES_INVOICE", "EXPORT_INVOICE" -> "Sales"
                "PURCHASE_BILL" -> "Purchase"
                "RECEIPT" -> "Receipt"
                "PAYMENT" -> "Payment"
                "CREDIT_NOTE" -> "Credit Note"
                "DEBIT_NOTE" -> "Debit Note"
                else -> "Journal"
            }
            val tallyDate = toTallyDate(v.voucherDate)
            val party = xmlEscape(v.partyName)
            val vNo = xmlEscape(v.voucherNo)
            val fxNote = if (isExportDoc && v.currency.isNotBlank() && !v.currency.equals("INR", true)) {
                " [${v.currency} ${fmt2(v.netAmount)} @ ${fmt2(fx)}]"
            } else ""
            val narration = xmlEscape("${v.refDocNo} ${v.soOrPoNo} ${v.remark}$fxNote".trim())
            val isDebitParty = v.voucherType in setOf("SALES_INVOICE", "EXPORT_INVOICE", "PAYMENT", "DEBIT_NOTE")
            val netInr = v.netAmount * fx
            val partyAmt = if (isDebitParty) -netInr else netInr
            sb.appendLine("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">")
            sb.appendLine("          <VOUCHER VCHTYPE=\"$vchType\" ACTION=\"Create\">")
            sb.appendLine("            <DATE>$tallyDate</DATE>")
            sb.appendLine("            <VOUCHERTYPENAME>$vchType</VOUCHERTYPENAME>")
            sb.appendLine("            <VOUCHERNUMBER>$vNo</VOUCHERNUMBER>")
            sb.appendLine("            <PARTYLEDGERNAME>$party</PARTYLEDGERNAME>")
            if (v.partyGstin.isNotBlank()) {
                sb.appendLine("            <PARTYGSTIN>${xmlEscape(v.partyGstin)}</PARTYGSTIN>")
            }
            sb.appendLine("            <NARRATION>$narration</NARRATION>")
            sb.appendLine("            <ALLLEDGERENTRIES.LIST>")
            sb.appendLine("              <LEDGERNAME>$party</LEDGERNAME>")
            sb.appendLine("              <ISDEEMEDPOSITIVE>${if (isDebitParty) "Yes" else "No"}</ISDEEMEDPOSITIVE>")
            sb.appendLine("              <AMOUNT>${String.format(Locale.US, "%.2f", partyAmt)}</AMOUNT>")
            sb.appendLine("            </ALLLEDGERENTRIES.LIST>")

            fun appendEntry(ledgerName: String, amt: Double) {
                if (kotlin.math.abs(amt) < 0.005) return
                sb.appendLine("            <ALLLEDGERENTRIES.LIST><LEDGERNAME>$ledgerName</LEDGERNAME><ISDEEMEDPOSITIVE>${if (amt < 0.0) "Yes" else "No"}</ISDEEMEDPOSITIVE><AMOUNT>${String.format(Locale.US, "%.2f", amt)}</AMOUNT></ALLLEDGERENTRIES.LIST>")
            }

            when (v.voucherType) {
                "SALES_INVOICE", "EXPORT_INVOICE", "CREDIT_NOTE" -> {
                    val sign = if (v.voucherType == "CREDIT_NOTE") -1.0 else 1.0
                    val salesLedger = if (isExportDoc) "Export Sales Account" else "Sales GST Account"
                    appendEntry(salesLedger, (v.subTotal + v.freightAmount + v.packingAmount) * fx * sign)
                    appendEntry("Output CGST", v.cgstAmount * fx * sign)
                    appendEntry("Output SGST", v.sgstAmount * fx * sign)
                    appendEntry("Output IGST", v.igstAmount * fx * sign)
                    appendEntry("TCS Payable", v.tcsAmount * fx * sign)
                    appendEntry("TDS Receivable", -v.tdsAmount * fx * sign)
                    appendEntry("Round Off", v.roundOffAmount * fx * sign)
                }
                "PURCHASE_BILL", "DEBIT_NOTE" -> {
                    val sign = if (v.voucherType == "PURCHASE_BILL") -1.0 else 1.0
                    appendEntry("Purchase GST Account", (v.subTotal + v.freightAmount + v.packingAmount) * fx * sign)
                    appendEntry("Input CGST", v.cgstAmount * fx * sign)
                    appendEntry("Input SGST", v.sgstAmount * fx * sign)
                    appendEntry("Input IGST", v.igstAmount * fx * sign)
                    appendEntry("TCS Receivable", v.tcsAmount * fx * sign)
                    appendEntry("TDS Payable", -v.tdsAmount * fx * sign)
                    appendEntry("Round Off", v.roundOffAmount * fx * sign)
                }
                else -> {
                    val bankLedger = xmlEscape(v.paymentMode.ifBlank { "Bank Account" })
                    appendEntry(bankLedger, -partyAmt)
                }
            }
            sb.appendLine("          </VOUCHER>")
            sb.appendLine("        </TALLYMESSAGE>")
        }
        sb.appendLine("      </REQUESTDATA>")
        sb.appendLine("    </IMPORTDATA>")
        sb.appendLine("  </BODY>")
        sb.appendLine("</ENVELOPE>")
        return sb.toString()
    }

    private fun csvCell(s: String): String {
        val guarded = EnterpriseSecurityGuards.escapeCsvCellSafe(s)
        return if (guarded.startsWith("\"")) guarded else "\"$guarded\""
    }

    /**
     * GSTR-1 Outward Supplies (B2B, B2CS/B2CL, Exports EXPWP/EXPWOP, Credit/Debit Notes) + HSN Summary CSV.
     */
    fun generateGstr1Csv(vouchers: List<FinanceVoucherRecord>, companyGstin: String = "24"): String {
        val sb = StringBuilder()
        val companyStateCode = companyGstin.trim().take(2).takeIf { it.length == 2 && it.all(Char::isDigit) } ?: "24"
        val companyStateName = GvplAccountCatalog.GST_STATE_CODES[companyStateCode] ?: "Gujarat"
        sb.appendLine("GSTIN/UIN of Recipient,Receiver Name,Invoice Number,Invoice Date,Invoice Value,Place Of Supply,Reverse Charge,Invoice Type,Rate,Taxable Value,CGST Amount,SGST Amount,IGST Amount,Cess Amount")
        val outward = vouchers.filter {
            it.voucherType in setOf("SALES_INVOICE", "EXPORT_INVOICE", "CREDIT_NOTE", "DEBIT_NOTE") &&
                it.status != "CANCELLED"
        }
        val hsnAgg = mutableMapOf<String, DoubleArray>() // hsn -> [qty, taxable, cgst, sgst, igst]

        outward.forEach { v ->
            val isExport = v.isExport || v.voucherType == "EXPORT_INVOICE"
            val fx = if (isExport && v.exchangeRate > 0.0) v.exchangeRate else 1.0
            val sign = if (v.voucherType == "CREDIT_NOTE") -1.0 else 1.0
            val cleanGstin = v.partyGstin.trim().uppercase()
            val hasValidGstin = cleanGstin.length == 15 && !cleanGstin.equals("URP", true)
            val pos = when {
                isExport -> "96-Foreign Country"
                cleanGstin.length >= 2 && cleanGstin.take(2).all(Char::isDigit) -> {
                    val code = cleanGstin.take(2)
                    "$code-${GvplAccountCatalog.GST_STATE_CODES[code] ?: "State"}"
                }
                else -> "$companyStateCode-$companyStateName"
            }
            val invoiceType = when {
                isExport && (v.igstAmount > 0.0 || v.lutOrIgstType.equals("IGST", true)) -> "EXPWP"
                isExport -> "EXPWOP"
                v.voucherType == "CREDIT_NOTE" || v.voucherType == "DEBIT_NOTE" -> if (hasValidGstin) "CDNR" else "CDNUR"
                hasValidGstin -> "Regular B2B"
                v.gstType.equals("IGST", true) && (v.netAmount * fx) > 250000.0 -> "B2CL"
                else -> "B2CS"
            }
            val taxableInr = (v.subTotal + v.freightAmount + v.packingAmount) * fx * sign
            val cgstInr = v.cgstAmount * fx * sign
            val sgstInr = v.sgstAmount * fx * sign
            val igstInr = v.igstAmount * fx * sign
            val netInr = v.netAmount * fx * sign
            val lines = parseVoucherLines(v.itemsJson)
            val avgRate = lines.firstOrNull()?.gstPercent ?: if (v.subTotal > 0) {
                ((v.cgstAmount + v.sgstAmount + v.igstAmount) / v.subTotal * 100.0).roundToInt().toDouble()
            } else if (isExport && invoiceType == "EXPWOP") 0.0 else 18.0
            sb.appendLine(
                listOf(
                    csvCell(if (isExport) "URP" else v.partyGstin),
                    csvCell(v.partyName),
                    csvCell(v.voucherNo),
                    csvCell(v.voucherDate),
                    String.format(Locale.US, "%.2f", netInr),
                    csvCell(pos),
                    "N",
                    csvCell(invoiceType),
                    String.format(Locale.US, "%.1f", avgRate),
                    String.format(Locale.US, "%.2f", taxableInr),
                    String.format(Locale.US, "%.2f", cgstInr),
                    String.format(Locale.US, "%.2f", sgstInr),
                    String.format(Locale.US, "%.2f", igstInr),
                    "0.00"
                ).joinToString(",")
            )
            if (lines.isEmpty()) {
                val arr = hsnAgg.getOrPut("84818030") { DoubleArray(5) }
                arr[0] += 1.0 * sign
                arr[1] += taxableInr
                arr[2] += cgstInr
                arr[3] += sgstInr
                arr[4] += igstInr
            } else {
                val isInter = v.gstType.equals("IGST", true) || v.igstAmount > 0.0 || (isExport && invoiceType == "EXPWP")
                val isZeroTax = invoiceType == "EXPWOP" || v.gstType.equals("EXEMPT", true)
                lines.forEach { l ->
                    val arr = hsnAgg.getOrPut(l.hsnCode.ifBlank { "84818030" }) { DoubleArray(5) }
                    val tv = l.taxableValue * fx * sign
                    val tax = if (isZeroTax) 0.0 else l.taxAmount * fx * sign
                    arr[0] += l.qty * sign
                    arr[1] += tv
                    if (isInter) arr[4] += tax else { arr[2] += tax / 2.0; arr[3] += tax / 2.0 }
                }
            }
        }
        sb.appendLine()
        sb.appendLine("HSN SUMMARY,Total Qty,Total Taxable Value,CGST,SGST,IGST")
        hsnAgg.forEach { (hsn, a) ->
            sb.appendLine(
                listOf(
                    csvCell(hsn),
                    String.format(Locale.US, "%.2f", a[0]),
                    String.format(Locale.US, "%.2f", a[1]),
                    String.format(Locale.US, "%.2f", a[2]),
                    String.format(Locale.US, "%.2f", a[3]),
                    String.format(Locale.US, "%.2f", a[4])
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    /**
     * GSTR-3B Monthly Summary CSV (3.1(a) Outward + 3.1(b) Zero-Rated Exports + CN/DN Net + 4 Eligible ITC + Net Payable).
     */
    fun generateGstr3bCsv(vouchers: List<FinanceVoucherRecord>): String {
        val active = vouchers.filter { it.status != "CANCELLED" }
        val sales = active.filter { it.voucherType == "SALES_INVOICE" }
        val exports = active.filter { it.voucherType == "EXPORT_INVOICE" || it.isExport }
        val creditNotes = active.filter { it.voucherType == "CREDIT_NOTE" }
        val debitNotes = active.filter { it.voucherType == "DEBIT_NOTE" }
        val purchases = active.filter { it.voucherType == "PURCHASE_BILL" }

        fun fxOf(v: FinanceVoucherRecord): Double =
            if ((v.isExport || v.voucherType == "EXPORT_INVOICE") && v.exchangeRate > 0.0) v.exchangeRate else 1.0

        val outTaxable = sales.sumOf { it.subTotal + it.freightAmount + it.packingAmount } +
            debitNotes.sumOf { it.subTotal + it.freightAmount + it.packingAmount } -
            creditNotes.sumOf { it.subTotal + it.freightAmount + it.packingAmount }
        val outCgst = sales.sumOf { it.cgstAmount } + debitNotes.sumOf { it.cgstAmount } - creditNotes.sumOf { it.cgstAmount }
        val outSgst = sales.sumOf { it.sgstAmount } + debitNotes.sumOf { it.sgstAmount } - creditNotes.sumOf { it.sgstAmount }
        val outIgst = sales.sumOf { it.igstAmount } + debitNotes.sumOf { it.igstAmount } - creditNotes.sumOf { it.igstAmount }

        val expTaxable = exports.sumOf { (it.subTotal + it.freightAmount + it.packingAmount) * fxOf(it) }
        val expIgst = exports.sumOf { it.igstAmount * fxOf(it) }

        val inTaxable = purchases.sumOf { it.subTotal + it.freightAmount + it.packingAmount }
        val inCgst = purchases.sumOf { it.cgstAmount }
        val inSgst = purchases.sumOf { it.sgstAmount }
        val inIgst = purchases.sumOf { it.igstAmount }

        val totalOutIgst = outIgst + expIgst

        val sb = StringBuilder()
        sb.appendLine("Table,Nature of Supplies,Taxable Value,Integrated Tax (IGST),Central Tax (CGST),State/UT Tax (SGST),Total Tax")
        sb.appendLine("3.1(a),Outward taxable supplies (Sales net of CN/DN),${fmt2(outTaxable)},${fmt2(outIgst)},${fmt2(outCgst)},${fmt2(outSgst)},${fmt2(outIgst + outCgst + outSgst)}")
        sb.appendLine("3.1(b),Outward taxable supplies (Zero-rated Exports in INR),${fmt2(expTaxable)},${fmt2(expIgst)},0.00,0.00,${fmt2(expIgst)}")
        sb.appendLine("4(A)(5),All other Eligible ITC (Purchase Bills),${fmt2(inTaxable)},${fmt2(inIgst)},${fmt2(inCgst)},${fmt2(inSgst)},${fmt2(inIgst + inCgst + inSgst)}")
        sb.appendLine("6.1,Net GST Payable / (Credit Balance),${fmt2(outTaxable + expTaxable - inTaxable)},${fmt2(totalOutIgst - inIgst)},${fmt2(outCgst - inCgst)},${fmt2(outSgst - inSgst)},${fmt2((totalOutIgst + outCgst + outSgst) - (inIgst + inCgst + inSgst))}")
        return sb.toString()
    }

    /**
     * NIC E-Way Bill Bulk JSON Schema v1.0.0421 for Sales Invoices.
     */
    fun generateNicEwayBillJson(
        company: CompanyInfo?,
        vouchers: List<FinanceVoucherRecord>,
        parties: List<PartyRecord>
    ): String {
        val fromGstin = company?.gstin?.ifBlank { "24AABCG0000A1Z5" } ?: "24AABCG0000A1Z5"
        val fromStateCode = fromGstin.take(2).toIntOrNull() ?: 24
        val fromPin = company?.pincode?.toIntOrNull() ?: 360024
        val partyLookup = parties.associateBy { it.companyName.trim().uppercase() }

        val billList = JSONArray()
        vouchers.filter { it.voucherType == "SALES_INVOICE" && it.status != "CANCELLED" }.forEach { v ->
            val p = partyLookup[v.partyName.trim().uppercase()]
            val toGstin = v.partyGstin.ifBlank { p?.gstin.orEmpty() }.ifBlank { "URP" }
            val toStateCode = toGstin.take(2).toIntOrNull() ?: fromStateCode
            val toPin = p?.pincode?.toIntOrNull() ?: fromPin
            val lines = parseVoucherLines(v.itemsJson)
            val isInter = v.gstType.equals("IGST", true) || v.igstAmount > 0.0

            val itemList = JSONArray()
            if (lines.isEmpty()) {
                itemList.put(JSONObject().apply {
                    put("itemNo", 1)
                    put("productName", "Industrial Valves")
                    put("productDesc", v.remark.ifBlank { "Industrial Valves Supply" })
                    put("hsnCode", 84818030)
                    put("quantity", 1)
                    put("qtyUnit", "NOS")
                    put("taxableAmount", v.subTotal)
                    put("sgstRate", if (isInter) 0.0 else 9.0)
                    put("cgstRate", if (isInter) 0.0 else 9.0)
                    put("igstRate", if (isInter) 18.0 else 0.0)
                    put("cessRate", 0.0)
                })
            } else {
                lines.forEachIndexed { idx, l ->
                    itemList.put(JSONObject().apply {
                        put("itemNo", idx + 1)
                        put("productName", l.itemName.take(100))
                        put("productDesc", l.itemName.take(100))
                        put("hsnCode", l.hsnCode.toIntOrNull() ?: 84818030)
                        put("quantity", l.qty)
                        put("qtyUnit", l.uom.ifBlank { "NOS" })
                        put("taxableAmount", l.taxableValue)
                        put("sgstRate", if (isInter) 0.0 else l.gstPercent / 2.0)
                        put("cgstRate", if (isInter) 0.0 else l.gstPercent / 2.0)
                        put("igstRate", if (isInter) l.gstPercent else 0.0)
                        put("cessRate", 0.0)
                    })
                }
            }

            billList.put(JSONObject().apply {
                put("userGstin", fromGstin)
                put("supplyType", "O")
                put("subSupplyType", 1)
                put("docType", "INV")
                put("docNo", v.voucherNo)
                put("docDate", v.voucherDate.replace("-", "/"))
                put("transType", 1)
                put("fromGstin", fromGstin)
                put("fromTrdName", company?.companyName ?: "Ghanshyam Valves Private Limited")
                put("fromAddr1", company?.address ?: "Padavala, Shapar")
                put("fromPlace", company?.city ?: "Rajkot")
                put("fromPincode", fromPin)
                put("fromStateCode", fromStateCode)
                put("actualFromStateCode", fromStateCode)
                put("toGstin", toGstin)
                put("toTrdName", v.partyName)
                put("toAddr1", p?.address ?: "")
                put("toPlace", p?.city ?: "")
                put("toPincode", toPin)
                put("toStateCode", toStateCode)
                put("actualToStateCode", toStateCode)
                put("totalValue", v.subTotal + v.freightAmount + v.packingAmount)
                put("cgstValue", v.cgstAmount)
                put("sgstValue", v.sgstAmount)
                put("igstValue", v.igstAmount)
                put("cessValue", 0.0)
                put("totInvValue", v.netAmount)
                put("transMode", 1)
                put("transDistance", p?.distanceKm?.roundToInt()?.coerceAtLeast(10) ?: 50)
                put("transporterName", v.transportName)
                put("vehicleNo", v.vehicleNo.replace(" ", "").uppercase())
                put("vehicleType", "R")
                put("itemList", itemList)
            })
        }

        return JSONObject().apply {
            put("version", "1.0.0421")
            put("billLists", billList)
        }.toString(2)
    }

    // -------------------------------------------------------------------------
    // 3. ACTUAL VALVE / PRC JOB COSTING & PROFIT MARGIN ENGINE
    // -------------------------------------------------------------------------
    data class PrcJobCostRow(
        val prcNo: String,
        val prcDate: String,
        val status: String,
        val productName: String,
        val customerName: String,
        val qty: Double,
        val completedQty: Double,
        val rejectedQty: Double,
        val rawMaterialCost: Double,
        val outsourceCost: Double,
        val machiningLabourCost: Double,
        val rejectionCost: Double,
        val scrapRecovery: Double,
        val actualTotalCost: Double,
        val actualUnitCost: Double,
        val sellingRevenue: Double,
        val netProfit: Double,
        val marginPercent: Double,
        val costBasis: String = "FALLBACK"
    )

    private fun inFlexibleDateWindow(rawDate: String?, dateFrom: String, dateTo: String): Boolean {
        if (dateFrom.isBlank() && dateTo.isBlank()) return true
        val dt = FinancialYearHelper.parseFlexibleDate(rawDate) ?: return false
        val t = dt.time
        if (dateFrom.isNotBlank()) {
            val f = FinancialYearHelper.parseFlexibleDate(dateFrom)
            if (f != null && t < f.time) return false
        }
        if (dateTo.isNotBlank()) {
            val to = FinancialYearHelper.parseFlexibleDate(dateTo)
            if (to != null && t > to.time + 86_399_999L) return false
        }
        return true
    }

    fun computePrcJobCosting(
        prcs: List<PrcRecord>,
        items: List<ItemRecord>,
        storeTxns: List<StoreTxnRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        processLogs: List<ProcessLogRecord>,
        salesDocs: List<SalesDocRecord>,
        configMasters: List<ConfigMasterRecord> = emptyList(),
        purchaseDocs: List<PurchaseDocRecord> = emptyList(),
        dateFrom: String = "",
        dateTo: String = "",
        statusFilter: String = "",
        selectedFy: String = "",
        scopeByFy: Boolean = false
    ): List<PrcJobCostRow> {
        val itemByName = items.associateBy { it.itemName.trim().uppercase(Locale.US) }

        val latestRateByName = mutableMapOf<String, Double>()
        items.forEach { it ->
            val k = it.itemName.trim().uppercase(Locale.US)
            if (k.isNotBlank() && it.price > 0.0) latestRateByName[k] = it.price
        }
        purchaseDocs
            .filter { it.docType == "PO" && !it.status.trim().equals("CANCELLED", true) }
            .sortedBy { FinancialYearHelper.parseFlexibleDate(it.docDate)?.time ?: 0L }
            .forEach { po ->
                val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
                if (lines.isNotEmpty()) {
                    lines.forEach { ln ->
                        val k = ln.itemName.trim().uppercase(Locale.US)
                        if (k.isNotBlank() && ln.rate > 0.0) latestRateByName[k] = ln.rate
                    }
                } else if (po.itemName.isNotBlank() && po.rate > 0.0) {
                    latestRateByName[po.itemName.trim().uppercase(Locale.US)] = po.rate
                }
            }
        storeTxns
            .filter { it.txnType == "GRN" && !it.status.trim().equals("CANCELLED", true) }
            .sortedBy { FinancialYearHelper.parseFlexibleDate(it.txnDate)?.time ?: 0L }
            .forEach { grn ->
                StoreCatalog.parseStoreLineItems(grn).forEach { ln ->
                    val k = ln.itemName.trim().uppercase(Locale.US)
                    val r = if (ln.price > 0.0) ln.price else grn.price
                    if (k.isNotBlank() && r > 0.0) latestRateByName[k] = r
                }
            }

        val bomByGroup = items
            .filter { it.itemType == "PRODUCT_GROUP" && it.bomSummary.isNotBlank() }
            .associate { it.itemName.trim().uppercase(Locale.US) to BomSerializer.parse(it.bomSummary) }

        val stageRateByName = configMasters
            .filter { it.masterType == "PROCESS_STAGE" && !it.status.trim().equals("INACTIVE", true) && it.numericA > 0.0 }
            .associate { it.name.trim().uppercase(Locale.US) to it.numericA }
        val machineRateByName = configMasters
            .filter { it.masterType == "MACHINE" && !it.status.trim().equals("INACTIVE", true) && it.numericB > 0.0 }
            .associate { it.name.trim().uppercase(Locale.US) to it.numericB }
        val scrapMasterRates = configMasters
            .filter { it.masterType == "SCRAP_GROUP" && !it.status.trim().equals("INACTIVE", true) && it.numericA > 0.0 }
            .map { it.numericA }
        val scrapRatePerKg = if (scrapMasterRates.isNotEmpty()) scrapMasterRates.average() else 42.0
        val defaultStageRate = if (stageRateByName.isNotEmpty()) stageRateByName.values.average() else 38.0

        val activeStoreTxns = storeTxns.filter { !it.status.trim().equals("CANCELLED", true) }
        val activeChallans = outsourceChallans.filter { !it.status.trim().equals("CANCELLED", true) }

        return prcs.filter { prc ->
            val st = prc.status.trim().uppercase(Locale.US)
            if (st == "CANCELLED") return@filter false
            if (scopeByFy && selectedFy.isNotBlank() && !FinancialYearHelper.belongsToFy(selectedFy, prc.prcNo, prc.prcDate)) {
                return@filter false
            }
            if (statusFilter.isNotBlank() && st != statusFilter.trim().uppercase(Locale.US)) {
                return@filter false
            }
            inFlexibleDateWindow(prc.prcDate, dateFrom, dateTo)
        }.map { prc ->
            val prcKey = prc.prcNo.trim().uppercase(Locale.US)
            val fgItem = itemByName[prc.productName.trim().uppercase(Locale.US)]

            // 1. Raw Material Cost: multi-line RM_ISSUE -> BOM unit rollup -> fallback estimate
            val rmIssues = activeStoreTxns.filter {
                it.txnType == "RM_ISSUE" && it.prcNo.trim().uppercase(Locale.US) == prcKey
            }
            val rmIssuedCost = rmIssues.sumOf { txn ->
                val lines = StoreCatalog.parseStoreLineItems(txn)
                val totalLineQty = lines.sumOf { it.qty.coerceAtLeast(0.0) }
                val docReturn = txn.returnQty.coerceAtLeast(0.0)
                lines.sumOf { ln ->
                    val rawQty = ln.qty.coerceAtLeast(0.0)
                    val netQty = when {
                        lines.size <= 1 -> (rawQty - docReturn).coerceAtLeast(0.0)
                        totalLineQty > 0.0 -> (rawQty - docReturn * (rawQty / totalLineQty)).coerceAtLeast(0.0)
                        else -> rawQty
                    }
                    val compKey = ln.itemName.trim().uppercase(Locale.US)
                    val unitRate = when {
                        ln.price > 0.0 -> ln.price
                        latestRateByName[compKey] != null -> latestRateByName[compKey] ?: 0.0
                        else -> itemByName[compKey]?.price ?: 0.0
                    }
                    netQty * unitRate
                }
            }

            val bomUnitCost = if (fgItem != null) {
                val groupLines = BomSerializer.parseGroups(fgItem.groupName)
                    .flatMap { bomByGroup[it.uppercase(Locale.US)].orEmpty() }
                val directLines = BomSerializer.parse(fgItem.bomSummary)
                (groupLines + directLines).sumOf { ln ->
                    val compKey = ln.itemName.trim().uppercase(Locale.US)
                    val compRate = latestRateByName[compKey] ?: itemByName[compKey]?.price ?: 0.0
                    ln.qty.coerceAtLeast(0.0) * compRate
                }
            } else 0.0

            val estimatedBomCost: Double
            val costBasis: String
            when {
                rmIssuedCost > 0.0 -> {
                    estimatedBomCost = rmIssuedCost
                    costBasis = "ACTUAL_RM"
                }
                bomUnitCost > 0.0 && prc.qty > 0.0 -> {
                    estimatedBomCost = bomUnitCost * prc.qty
                    costBasis = "BOM_ESTIMATE"
                }
                else -> {
                    val basePrice = fgItem?.price?.takeIf { it > 0.0 }
                        ?: (if (prc.qty > 0.0) prc.orderValue / prc.qty else 0.0)
                    estimatedBomCost = prc.qty * basePrice * 0.48
                    costBasis = "FALLBACK"
                }
            }

            // 2. Outsource Jobwork Cost
            val linkedVcs = activeChallans.filter { it.prcNo.trim().uppercase(Locale.US) == prcKey }
            val outsourceCost = linkedVcs.sumOf { vc ->
                val effectiveQty = if (vc.okQty > 0.0) vc.okQty else vc.challanQty
                val rate = if (vc.rate > 0.0) vc.rate else vc.approxRate
                effectiveQty * rate
            }

            // 3. In-house Machine & Labour Cost from ConfigMaster stage/machine rates
            val linkedLogs = processLogs.filter { it.prcNo.trim().uppercase(Locale.US) == prcKey }
            val rawMachCost = linkedLogs.sumOf { log ->
                val stageRate = stageRateByName[log.stageName.trim().uppercase(Locale.US)]
                val machineRate = machineRateByName[log.machineName.trim().uppercase(Locale.US)]
                val unitMachRate = stageRate ?: machineRate ?: defaultStageRate
                (log.acceptedQty + log.rejectedQty) * unitMachRate
            }
            val machiningCost = if (rawMachCost > 0.0) rawMachCost else prc.completedQty * max(defaultStageRate, 65.0)

            // 4. Scrap Recovery (support both MANUAL_REJECTION and REJECTION_SCRAP)
            val scrapKg = linkedVcs.sumOf { it.scrapWeight } + activeStoreTxns.filter {
                (it.txnType == "MANUAL_REJECTION" || it.txnType == "REJECTION_SCRAP") &&
                    it.prcNo.trim().uppercase(Locale.US) == prcKey
            }.sumOf { txn ->
                StoreCatalog.parseStoreLineItems(txn).sumOf { it.qty }
            }
            val scrapRecovery = scrapKg * scrapRatePerKg

            // 5. Rejection Cost
            val totalRej = max(prc.rejectedQty, linkedLogs.sumOf { it.rejectedQty })
            val unitEst = if (prc.qty > 0.0) (estimatedBomCost + outsourceCost + machiningCost) / prc.qty else 0.0
            val rejectionCost = totalRej * unitEst

            val actualTotal = (estimatedBomCost + outsourceCost + machiningCost + rejectionCost - scrapRecovery).coerceAtLeast(0.0)
            val goodQty = (if (prc.completedQty > 0.0) prc.completedQty else prc.qty).coerceAtLeast(1.0)
            val actualUnit = actualTotal / goodQty

            val linkedSoValue = if (prc.soNo.isNotBlank()) {
                salesDocs.firstOrNull {
                    it.docNo.equals(prc.soNo, true) && !it.status.trim().equals("CANCELLED", true)
                }?.subTotal ?: 0.0
            } else 0.0
            val revenue = when {
                prc.orderValue > 0.0 -> prc.orderValue
                linkedSoValue > 0.0 -> linkedSoValue
                fgItem != null && fgItem.price > 0.0 -> fgItem.price * prc.qty
                else -> actualTotal * 1.18
            }
            val netProfit = revenue - actualTotal
            val marginPct = if (revenue > 0.0) (netProfit / revenue) * 100.0 else 0.0

            PrcJobCostRow(
                prcNo = prc.prcNo,
                prcDate = prc.prcDate,
                status = prc.status,
                productName = prc.productName,
                customerName = prc.customerName.ifBlank { "SELF" },
                qty = prc.qty,
                completedQty = prc.completedQty,
                rejectedQty = totalRej,
                rawMaterialCost = estimatedBomCost,
                outsourceCost = outsourceCost,
                machiningLabourCost = machiningCost,
                rejectionCost = rejectionCost,
                scrapRecovery = scrapRecovery,
                actualTotalCost = actualTotal,
                actualUnitCost = actualUnit,
                sellingRevenue = revenue,
                netProfit = netProfit,
                marginPercent = marginPct,
                costBasis = costBasis
            )
        }.sortedBy { it.marginPercent }
    }

    // -------------------------------------------------------------------------
    // 4. CLIENT-SUPPLIED FORGING / RESERVED STOCK RECONCILIATION LEDGER
    // -------------------------------------------------------------------------
    data class ClientForgingLedgerRow(
        val customerName: String,
        val itemName: String,
        val uom: String,
        val receivedQty: Double,
        val wipIssuedQty: Double,
        val dispatchedQty: Double,
        val rejectedQty: Double,
        val netBalanceQty: Double,
        val latestHeatNo: String
    )

    fun computeClientForgingLedger(
        storeTxns: List<StoreTxnRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>
    ): List<ClientForgingLedgerRow> {
        val clientGrns = storeTxns.filter {
            it.txnType == "GRN" && (
                it.grnType.contains("Customer", true) ||
                    it.grnType.contains("Client", true) ||
                    it.grnType.contains("Job", true) ||
                    it.remark.contains("client forging", true) ||
                    it.remark.contains("free issue", true)
                )
        }
        val map = linkedMapOf<String, MutableList<StoreTxnRecord>>()
        clientGrns.forEach { grn ->
            val key = "${grn.partyName.trim().uppercase()}|${grn.itemName.trim().uppercase()}"
            map.getOrPut(key) { mutableListOf() }.add(grn)
        }

        // Also include PRCs explicitly marked as Job-Work / Client Supplied even if GRN wasn't tagged
        prcs.filter { it.prcType.contains("JOB", true) || it.remark.contains("client forging", true) }.forEach { p ->
            val key = "${p.customerName.trim().uppercase()}|${p.productName.trim().uppercase()}"
            map.putIfAbsent(key, mutableListOf())
        }

        return map.map { (key, grnList) ->
            val parts = key.split("|")
            val custKey = parts[0]
            val itemKey = parts.getOrElse(1) { "" }
            val displayCust = grnList.firstOrNull()?.partyName?.ifBlank { custKey } ?: custKey
            val displayItem = grnList.firstOrNull()?.itemName?.ifBlank { itemKey } ?: itemKey
            val uom = grnList.firstOrNull()?.uom?.ifBlank { "NOS" } ?: "NOS"
            val heat = grnList.lastOrNull()?.heatBatchNo.orEmpty()

            val received = grnList.sumOf { if (it.acceptedQty > 0.0) it.acceptedQty else it.qty }
            val matchingPrcs = prcs.filter {
                it.customerName.trim().uppercase() == custKey &&
                    (it.productName.trim().uppercase().contains(itemKey.take(12)) || itemKey.contains(it.productName.trim().uppercase().take(12)))
            }
            val wipQty = matchingPrcs.filter { it.status != "COMPLETED" }.sumOf { (it.qty - it.completedQty - it.rejectedQty).coerceAtLeast(0.0) }
            val rejected = grnList.sumOf { it.rejectedQty } + matchingPrcs.sumOf { it.rejectedQty }
            val dispatched = dispatches.filter {
                it.customerName.trim().uppercase() == custKey &&
                    it.status in listOf("DISPATCHED", "COMPLETED") &&
                    (it.productName.trim().uppercase().contains(itemKey.take(12)) || it.itemsJson.uppercase().contains(itemKey.take(12)))
            }.sumOf { it.totalQty }

            val netBalance = (received - dispatched - rejected).coerceAtLeast(0.0)
            ClientForgingLedgerRow(
                customerName = displayCust,
                itemName = displayItem,
                uom = uom,
                receivedQty = received,
                wipIssuedQty = wipQty,
                dispatchedQty = dispatched,
                rejectedQty = rejected,
                netBalanceQty = netBalance,
                latestHeatNo = heat
            )
        }.sortedByDescending { it.netBalanceQty }
    }

    // -------------------------------------------------------------------------
    // 5. EN 10204 3.1 MATERIAL GRADE CHEMICAL & MECHANICAL PRESETS
    // -------------------------------------------------------------------------
    data class GradeMtcPreset(
        val chemical: String,
        val mechanical: String,
        val defaultShellBar: Double,
        val defaultSeatBar: Double
    )

    fun materialGradeMtcPreset(grade: String): GradeMtcPreset {
        val g = grade.uppercase()
        return when {
            g.contains("316") || g.contains("CF8M") -> GradeMtcPreset(
                chemical = "C:0.04% Mn:1.42% Si:0.52% Cr:16.90% Ni:10.60% Mo:2.15% P:0.024% S:0.012%",
                mechanical = "UTS:565 MPa | YS:255 MPa | Elong:42% | Hardness:156 HBW | PMI:316L OK",
                defaultShellBar = 207.0,
                defaultSeatBar = 152.0
            )
            g.contains("304") || g.contains("CF8") -> GradeMtcPreset(
                chemical = "C:0.05% Mn:1.38% Si:0.48% Cr:18.45% Ni:8.40% P:0.025% S:0.014%",
                mechanical = "UTS:578 MPa | YS:260 MPa | Elong:45% | Hardness:158 HBW | PMI:304 OK",
                defaultShellBar = 207.0,
                defaultSeatBar = 152.0
            )
            g.contains("F11") || g.contains("WC6") -> GradeMtcPreset(
                chemical = "C:0.14% Mn:0.58% Si:0.62% Cr:1.25% Mo:0.52% P:0.018% S:0.014%",
                mechanical = "UTS:540 MPa | YS:310 MPa | Elong:26% | Hardness:172 HBW | PWHT:OK",
                defaultShellBar = 215.0,
                defaultSeatBar = 158.0
            )
            g.contains("F22") || g.contains("WC9") -> GradeMtcPreset(
                chemical = "C:0.12% Mn:0.48% Si:0.35% Cr:2.24% Mo:0.98% P:0.016% S:0.012%",
                mechanical = "UTS:560 MPa | YS:320 MPa | Elong:25% | Hardness:178 HBW | PWHT:OK",
                defaultShellBar = 215.0,
                defaultSeatBar = 158.0
            )
            g.contains("F51") || g.contains("DUPLEX") -> GradeMtcPreset(
                chemical = "C:0.02% Mn:1.10% Cr:22.40% Ni:5.30% Mo:3.12% N:0.17%",
                mechanical = "UTS:710 MPa | YS:510 MPa | Elong:31% | Hardness:248 HBW | Ferrite:48%",
                defaultShellBar = 225.0,
                defaultSeatBar = 165.0
            )
            g.contains("WCB") -> GradeMtcPreset(
                chemical = "C:0.23% Mn:0.86% Si:0.41% P:0.019% S:0.016%",
                mechanical = "UTS:525 MPa | YS:290 MPa | Elong:27% | Hardness:164 HBW",
                defaultShellBar = 31.0,
                defaultSeatBar = 22.0
            )
            else -> GradeMtcPreset( // ASTM A105 default
                chemical = "C:0.21% Mn:1.08% Si:0.25% P:0.018% S:0.014% CE:0.39",
                mechanical = "UTS:535 MPa | YS:298 MPa | Elong:29% | Hardness:162 HBW | Normalised",
                defaultShellBar = 207.0,
                defaultSeatBar = 152.0
            )
        }
    }

    fun buildSequentialSerialsForPrc(
        prc: PrcRecord,
        existingSerials: List<ValveSerialRecord>,
        count: Int,
        fy: String,
        bodyHeatNo: String,
        bonnetHeatNo: String,
        trimHeatNo: String,
        materialGrade: String,
        inspectorName: String
    ): List<ValveSerialRecord> {
        val safeCount = count.coerceIn(1, 200)
        val cleanPrcToken = prc.prcNo.substringAfterLast("/").filter { it.isLetterOrDigit() }.ifBlank { "PRC" }
        val prefix = "GVPL/$fy/PRC$cleanPrcToken-"
        val startSeq = existingSerials
            .filter { it.serialNo.startsWith(prefix, true) }
            .mapNotNull { it.serialNo.substringAfterLast("-").toIntOrNull() }
            .maxOrNull() ?: 0
        val preset = materialGradeMtcPreset(materialGrade)
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        val mtcNo = "MTC/$fy/PRC$cleanPrcToken"
        return (1..safeCount).map { idx ->
            val seq = startSeq + idx
            ValveSerialRecord(
                serialNo = "$prefix${String.format(Locale.US, "%03d", seq)}",
                prcNo = prc.prcNo,
                soNo = prc.soNo,
                customerName = prc.customerName,
                productName = prc.productName,
                valveType = prc.valveCategory,
                sizeRating = prc.productName.split(" ").take(3).joinToString(" "),
                materialGrade = materialGrade.ifBlank { "ASTM A105" },
                bodyHeatNo = bodyHeatNo.ifBlank { prc.heatNo.ifBlank { prc.batchNo } },
                bonnetHeatNo = bonnetHeatNo.ifBlank { prc.heatNo.ifBlank { prc.batchNo } },
                trimHeatNo = trimHeatNo.ifBlank { "F6A-STD" },
                chemicalSpec = preset.chemical,
                mechanicalSpec = preset.mechanical,
                shellTestBar = preset.defaultShellBar,
                seatTestBar = preset.defaultSeatBar,
                airTestBar = 6.0,
                holdTimeSec = 60,
                hydroResult = "PENDING",
                ndtStatus = "PENDING",
                finalResult = "PENDING",
                mtcNo = mtcNo,
                mtcDate = today,
                inspectorName = inspectorName
            )
        }
    }

    // -------------------------------------------------------------------------
    // 6. HR MONTHLY PAYROLL & OPERATOR EFFICIENCY LEADERBOARD
    // -------------------------------------------------------------------------
    data class MonthlyPayrollRow(
        val empCode: String,
        val employeeName: String,
        val department: String,
        val designation: String,
        val presentDays: Int,
        val halfDays: Int,
        val lateDays: Int,
        val absentDays: Int,
        val overtimeHours: Double,
        val dailyRate: Double,
        val basicPay: Double,
        val overtimePay: Double,
        val netPayable: Double
    )

    fun computeMonthlyPayroll(
        monthMmYyyy: String, // e.g., "12-2026"
        employees: List<EmployeeRecord>,
        attendance: List<ShiftAttendanceRecord>,
        defaultDailyRate: Double = 750.0
    ): List<MonthlyPayrollRow> {
        val monthLogs = attendance.filter { rec ->
            val d = rec.attendanceDate.trim()
            if (monthMmYyyy.isBlank()) true
            else d.endsWith(monthMmYyyy) || d.contains(monthMmYyyy)
        }
        val byEmpCode = monthLogs.groupBy { it.empCode.trim().uppercase() }
        val knownCodes = mutableSetOf<String>()
        val rows = mutableListOf<MonthlyPayrollRow>()

        employees.filter { it.active }.forEach { emp ->
            val code = emp.empCode.trim().uppercase()
            knownCodes += code
            val logs = byEmpCode[code].orEmpty()
            val present = logs.count { it.status in listOf("PRESENT", "OVERTIME", "LATE") }
            val half = logs.count { it.status == "HALF_DAY" }
            val late = logs.count { it.status == "LATE" }
            val absent = logs.count { it.status == "ABSENT" }
            val otHrs = logs.sumOf { it.overtimeHours }
            val rate = when {
                emp.designation.contains("Manager", true) || emp.designation.contains("Director", true) -> 1600.0
                emp.designation.contains("Engineer", true) || emp.designation.contains("Supervisor", true) -> 1150.0
                else -> defaultDailyRate
            }
            val basic = (present + half * 0.5) * rate
            val otPay = otHrs * (rate / 8.0) * 1.5
            rows += MonthlyPayrollRow(
                empCode = emp.empCode,
                employeeName = emp.name,
                department = emp.department,
                designation = emp.designation,
                presentDays = present,
                halfDays = half,
                lateDays = late,
                absentDays = absent,
                overtimeHours = otHrs,
                dailyRate = rate,
                basicPay = basic,
                overtimePay = otPay,
                netPayable = basic + otPay
            )
        }

        // Also include attendance entries whose empCode isn't in EmployeeMaster yet
        byEmpCode.filterKeys { it.isNotBlank() && it !in knownCodes }.forEach { (_, logs) ->
            val first = logs.first()
            val present = logs.count { it.status in listOf("PRESENT", "OVERTIME", "LATE") }
            val half = logs.count { it.status == "HALF_DAY" }
            val late = logs.count { it.status == "LATE" }
            val absent = logs.count { it.status == "ABSENT" }
            val otHrs = logs.sumOf { it.overtimeHours }
            val basic = (present + half * 0.5) * defaultDailyRate
            val otPay = otHrs * (defaultDailyRate / 8.0) * 1.5
            rows += MonthlyPayrollRow(
                empCode = first.empCode,
                employeeName = first.employeeName,
                department = first.department,
                designation = "Operator",
                presentDays = present,
                halfDays = half,
                lateDays = late,
                absentDays = absent,
                overtimeHours = otHrs,
                dailyRate = defaultDailyRate,
                basicPay = basic,
                overtimePay = otPay,
                netPayable = basic + otPay
            )
        }
        return rows.sortedByDescending { it.netPayable }
    }

    data class OperatorEfficiencyRow(
        val operatorName: String,
        val logCount: Int,
        val totalProduced: Double,
        val acceptedQty: Double,
        val rejectedQty: Double,
        val rejectionPct: Double,
        val qualityYieldPct: Double,
        val primaryMachine: String
    )

    fun computeOperatorEfficiency(processLogs: List<ProcessLogRecord>): List<OperatorEfficiencyRow> {
        return processLogs
            .filter { it.operatorName.isNotBlank() }
            .groupBy { it.operatorName.trim() }
            .map { (op, list) ->
                val acc = list.sumOf { it.acceptedQty }
                val rej = list.sumOf { it.rejectedQty }
                val total = acc + rej
                val rejPct = if (total > 0.0) (rej / total) * 100.0 else 0.0
                val yieldPct = if (total > 0.0) (acc / total) * 100.0 else 100.0
                val topMachine = list.map { it.machineName }.filter { it.isNotBlank() }
                    .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "-"
                OperatorEfficiencyRow(
                    operatorName = op,
                    logCount = list.size,
                    totalProduced = total,
                    acceptedQty = acc,
                    rejectedQty = rej,
                    rejectionPct = rejPct,
                    qualityYieldPct = yieldPct,
                    primaryMachine = topMachine
                )
            }
            .sortedByDescending { it.acceptedQty }
    }

    fun generatePayrollCsv(monthLabel: String, rows: List<MonthlyPayrollRow>): String {
        val sb = StringBuilder()
        sb.appendLine("Month,Emp Code,Employee Name,Department,Designation,Present Days,Half Days,Late,Absent,OT Hours,Daily Rate,Basic Pay,OT Pay,Net Payable")
        rows.forEach { r ->
            sb.appendLine(
                listOf(
                    csvCell(monthLabel),
                    csvCell(r.empCode),
                    csvCell(r.employeeName),
                    csvCell(r.department),
                    csvCell(r.designation),
                    r.presentDays.toString(),
                    r.halfDays.toString(),
                    r.lateDays.toString(),
                    r.absentDays.toString(),
                    fmt2(r.overtimeHours),
                    fmt2(r.dailyRate),
                    fmt2(r.basicPay),
                    fmt2(r.overtimePay),
                    fmt2(r.netPayable)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
}
