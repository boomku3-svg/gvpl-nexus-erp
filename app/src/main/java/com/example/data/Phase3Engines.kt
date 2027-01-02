package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Phase 3 Enterprise & Miracle Accounting Engines for GVPL Nexus ERP:
 * 1. Miracle Accounting Software (RK Software) bi-directional CSV Exports & Smart Importer
 * 2. Structured Multi-Level Valve BOM Parser & PRC Explosion Engine
 * 3. Export Commercial Invoice Crate Packing List Parser
 * 4. Approved Vendor List (AVL) & Supplier Quality Scorecard (40% On-Time + 60% QC)
 * 5. Machine OEE % Analytics Engine (Availability x Performance x Quality)
 * 6. Executive MD Visual Analytics Aggregator (6-Month Finance, Top Rejections, Stage Load)
 * 7. Universal Thermal QR/Barcode Lookup Resolver
 * 8. Authorized Signature & Built-in GVPL Vector SVG Round Seal HTML Generator
 * 9. Zero-Permission Photo Picker Image Compressor (<120 KB JPEG Data URL)
 */
object Phase3Engines {

    data class BomLine(
        val partCode: String = "",
        val partName: String = "",
        val componentType: String = "RAW_MATERIAL", // RAW_MATERIAL | SEMI_FINISH | CONSUMABLE | PACKING_MATERIAL
        val materialGrade: String = "",
        val qtyPerValve: Double = 1.0,
        val uom: String = "NOS",
        val unitCost: Double = 0.0,
        val stageUsed: String = "Cutting",
        val remark: String = "",
        val childBomId: String = "",
        val scrapAllowancePct: Double = 0.0,
        val unitWeightKg: Double = 0.0,
        val weightUom: String = "KG"
    ) {
        val lineCost: Double
            get() {
                val safeQty = qtyPerValve.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val safeCost = unitCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val safeScrap = scrapAllowancePct.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0
                return safeQty * (1.0 + safeScrap / 100.0) * safeCost
            }
    }

    data class BomExplosionRow(
        val line: BomLine,
        val requiredQty: Double,
        val availableStock: Double,
        val shortageQty: Double,
        val matchedItemId: String
    )

    data class ExportCrateLine(
        val crateNo: String = "CRATE-01",
        val dimensionsCm: String = "120 x 100 x 90 cm",
        val valveSummary: String = "",
        val qty: Double = 1.0,
        val netWeightKg: Double = 0.0,
        val grossWeightKg: Double = 0.0,
        val cbm: Double = 1.08
    )

    data class VendorScorecard(
        val vendorName: String,
        val partyType: String,
        val gstin: String,
        val isActive: Boolean = true,
        val totalOrders: Int,
        val completedOrders: Int,
        val onTimePct: Double,
        val qcInspectedQty: Double,
        val qcAcceptedQty: Double,
        val qcAcceptPct: Double,
        val compositeScore: Double,
        val grade: String // A | B | C
    )

    data class MachineOeeRow(
        val machineName: String,
        val department: String,
        val plannedMin: Int,
        val downtimeMin: Int,
        val availabilityPct: Double,
        val producedQty: Double,
        val rejectedQty: Double,
        val performancePct: Double,
        val qualityPct: Double,
        val oeePct: Double,
        val spareCostTotal: Double,
        val breakdownCount: Int
    )

    data class MonthlyFinanceBar(
        val monthLabel: String,
        val revenueInr: Double,
        val expenseAndPurchaseInr: Double
    )

    data class LabelMetric(
        val label: String,
        val value: Double
    )

    data class MdAnalyticsSnapshot(
        val monthlySeries: List<MonthlyFinanceBar>,
        val topRejections: List<LabelMetric>,
        val stageLoads: List<LabelMetric>,
        val totalRevenueInr: Double,
        val totalPurchaseInr: Double,
        val totalExpensesInr: Double,
        val grossMarginPct: Double,
        val exportRevenueInr: Double,
        val openCapaCount: Int,
        val avgOeePct: Double
    )

    data class UniversalQrResult(
        val rawCode: String,
        val entityType: String,
        val title: String,
        val subtitle: String,
        val status: String,
        val details: List<Pair<String, String>>,
        val targetDestination: ErpDestination
    )

    data class MiracleImportPreview<T>(
        val records: List<T>,
        val skippedDuplicates: Int,
        val totalRowsRead: Int,
        val warnings: List<String>
    )

    private fun csvCell(raw: Any?): String {
        val s = (raw?.toString()?.replace("\r\n", " ")?.replace("\n", " ") ?: "").trim()
        val isNum = raw is Number || Regex("^-?\\d+(\\.\\d+)?$").matches(s)
        val safe = if (!isNum && s.isNotEmpty() && s[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$s" else s
        return if (safe.contains(',') || safe.contains('"')) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun escHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    // --- 1. MIRACLE ACCOUNTING SOFTWARE CSV EXPORTS (WITH UTF-8 BOM) ---

    fun buildMiracleSalesCsv(vouchers: List<FinanceVoucherRecord>, company: CompanyInfo): String {
        val sales = vouchers.filter {
            (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE") && it.status != "CANCELLED"
        }
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Voucher Date,Voucher No,Book Name,Party Ledger Name,GSTIN/UIN,Place of Supply,Currency,Exchange Rate,Item Name,HSN/SAC,Qty,Unit,Rate,Taxable Value,CGST %,CGST Amt,SGST %,SGST Amt,IGST %,IGST Amt,Freight/Packing,Round Off,Net Amount,E-Way Bill No,Shipping Bill / Ref,Narration")
        val companyState = company.state.ifBlank { "Gujarat" }
        sales.forEach { v ->
            val lines = EnterpriseEngines.parseVoucherLines(v.itemsJson)
            val bookName = if (v.isExport || v.voucherType == "EXPORT_INVOICE") "Export Sales Book" else "GST Sales Book"
            val pos = if (v.isExport || v.voucherType == "EXPORT_INVOICE") v.portOfDischarge.ifBlank { "Export Outside India" } else companyState
            val fx = if (v.exchangeRate > 0.0) v.exchangeRate else 1.0
            if (lines.isEmpty()) {
                sb.appendLine(listOf(
                    v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, pos,
                    v.currency.ifBlank { "INR" }, fmt2(fx), "Industrial Valves", "84818030",
                    "1", "NOS", fmt2(v.subTotal), fmt2(v.subTotal),
                    if (v.cgstAmount > 0) "9" else "0", fmt2(v.cgstAmount),
                    if (v.sgstAmount > 0) "9" else "0", fmt2(v.sgstAmount),
                    if (v.igstAmount > 0) "18" else "0", fmt2(v.igstAmount),
                    fmt2(v.freightAmount + v.packingAmount), fmt2(v.roundOffAmount), fmt2(v.netAmount),
                    v.ewayBillNo, v.shippingBillNo.ifBlank { v.refDocNo }, v.remark
                ).joinToString(",") { csvCell(it) })
            } else {
                lines.forEachIndexed { idx, ln ->
                    val taxable = ln.taxableValue
                    val isExp = v.isExport || v.voucherType == "EXPORT_INVOICE"
                    val isExpWithIgst = isExp && (v.lutOrIgstType.equals("IGST", true) || v.igstAmount > 0.0)
                    val isInter = v.gstType == "IGST" || isExpWithIgst
                    val isExempt = v.gstType == "EXEMPT" || (isExp && !isExpWithIgst)
                    val cgstP = if (isInter || isExempt) 0.0 else ln.gstPercent / 2.0
                    val sgstP = if (isInter || isExempt) 0.0 else ln.gstPercent / 2.0
                    val igstP = if (!isInter || isExempt) 0.0 else ln.gstPercent
                    sb.appendLine(listOf(
                        v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, pos,
                        v.currency.ifBlank { "INR" }, fmt2(fx), ln.itemName, ln.hsnCode.ifBlank { "84818030" },
                        fmt2(ln.qty), ln.uom.ifBlank { "NOS" }, fmt2(ln.rate), fmt2(taxable),
                        fmt2(cgstP), fmt2(taxable * cgstP / 100.0),
                        fmt2(sgstP), fmt2(taxable * sgstP / 100.0),
                        fmt2(igstP), fmt2(taxable * igstP / 100.0),
                        if (idx == 0) fmt2(v.freightAmount + v.packingAmount) else "0.00",
                        if (idx == 0) fmt2(v.roundOffAmount) else "0.00",
                        if (idx == 0) fmt2(v.netAmount) else "0.00",
                        v.ewayBillNo, v.shippingBillNo.ifBlank { v.refDocNo }, v.remark
                    ).joinToString(",") { csvCell(it) })
                }
            }
        }
        return sb.toString()
    }

    fun buildMiraclePurchaseCsv(vouchers: List<FinanceVoucherRecord>, company: CompanyInfo): String {
        val bills = vouchers.filter { it.voucherType == "PURCHASE_BILL" && it.status != "CANCELLED" }
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Voucher Date,Bill No,Book Name,Supplier Ledger Name,GSTIN/UIN,Place of Supply,Item Name,HSN/SAC,Qty,Unit,Rate,Taxable Value,CGST %,CGST Amt,SGST %,SGST Amt,IGST %,IGST Amt,TDS Amt,Round Off,Net Payable,PO/Challan Ref,Narration")
        val state = company.state.ifBlank { "Gujarat" }
        bills.forEach { v ->
            val lines = EnterpriseEngines.parseVoucherLines(v.itemsJson)
            val bookName = if (v.remark.contains("Job-Work", true)) "Job-Work Purchase Book" else "GST Purchase Book"
            if (lines.isEmpty()) {
                sb.appendLine(listOf(
                    v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, state,
                    "Raw Material / Job-Work", "73261990", "1", "NOS", fmt2(v.subTotal), fmt2(v.subTotal),
                    if (v.cgstAmount > 0) "9" else "0", fmt2(v.cgstAmount),
                    if (v.sgstAmount > 0) "9" else "0", fmt2(v.sgstAmount),
                    if (v.igstAmount > 0) "18" else "0", fmt2(v.igstAmount),
                    fmt2(v.tdsAmount), fmt2(v.roundOffAmount), fmt2(v.netAmount),
                    v.soOrPoNo.ifBlank { v.refDocNo }, v.remark
                ).joinToString(",") { csvCell(it) })
            } else {
                lines.forEachIndexed { idx, ln ->
                    val taxable = ln.taxableValue
                    val isInter = v.gstType == "IGST"
                    val isExempt = v.gstType == "EXEMPT"
                    val cgstP = if (isInter || isExempt) 0.0 else ln.gstPercent / 2.0
                    val sgstP = if (isInter || isExempt) 0.0 else ln.gstPercent / 2.0
                    val igstP = if (!isInter || isExempt) 0.0 else ln.gstPercent
                    sb.appendLine(listOf(
                        v.voucherDate, v.voucherNo, bookName, v.partyName, v.partyGstin, state,
                        ln.itemName, ln.hsnCode.ifBlank { "73261990" }, fmt2(ln.qty), ln.uom.ifBlank { "NOS" },
                        fmt2(ln.rate), fmt2(taxable),
                        fmt2(cgstP), fmt2(taxable * cgstP / 100.0),
                        fmt2(sgstP), fmt2(taxable * sgstP / 100.0),
                        fmt2(igstP), fmt2(taxable * igstP / 100.0),
                        if (idx == 0) fmt2(v.tdsAmount) else "0.00",
                        if (idx == 0) fmt2(v.roundOffAmount) else "0.00",
                        if (idx == 0) fmt2(v.netAmount) else "0.00",
                        v.soOrPoNo.ifBlank { v.refDocNo }, v.remark
                    ).joinToString(",") { csvCell(it) })
                }
            }
        }
        return sb.toString()
    }

    fun buildMiracleReceiptPaymentCsv(vouchers: List<FinanceVoucherRecord>): String {
        val list = vouchers.filter {
            it.voucherType in setOf("RECEIPT", "PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE") && it.status != "CANCELLED"
        }
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Voucher Date,Voucher No,Voucher Type,Bank/Cash Book,Party Ledger Name,GSTIN,Amount,Against Ref No,Payment Mode,Cheque/UTR Ref,Narration")
        list.forEach { v ->
            val book = if (v.paymentMode.contains("CASH", true)) "Cash Book" else "HDFC Bank Book"
            sb.appendLine(listOf(
                v.voucherDate, v.voucherNo, v.voucherType, book, v.partyName, v.partyGstin,
                fmt2(v.netAmount), v.refDocNo, v.paymentMode.ifBlank { "NEFT/RTGS" }, v.paymentRef, v.remark
            ).joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    fun buildMiracleExpensesCsv(expenses: List<FactoryExpenseRecord>): String {
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Expense Date,Expense No,Expense Category,Miracle Expense Ledger,Vendor/Payee,GSTIN,Taxable Amount,GST %,GST Amount,Total Amount,ITC Eligible,Payment Mode,Ref No,Status,Narration")
        expenses.forEach { e ->
            sb.appendLine(listOf(
                e.expenseDate, e.expenseNo, e.category, e.ledgerName.ifBlank { "${e.category} Expense A/c" },
                e.vendorName, e.gstin, fmt2(e.taxableAmount), fmt2(e.gstPercent), fmt2(e.gstAmount),
                fmt2(e.totalAmount), if (e.itcEligible) "YES" else "NO", e.paymentMode, e.refNo, e.status, e.remark
            ).joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    fun buildMiraclePartyMasterCsv(parties: List<PartyRecord>): String {
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Account Name,Account Group,Party Type,Party Code,GSTIN,PAN,Registration Type,Address,City,State,Pincode,Contact Person,Mobile,Email,Credit Days,Currency")
        parties.forEach { p ->
            val grp = when (p.partyType.uppercase()) {
                "CUSTOMER", "LEAD" -> "Sundry Debtors"
                "SUPPLIER", "VENDOR" -> "Sundry Creditors"
                else -> "Sundry Debtors / Creditors"
            }
            sb.appendLine(listOf(
                p.companyName, grp, p.partyType, p.partyCode, p.gstin, p.pan, p.registrationType,
                p.address, p.city, p.state, p.pincode, p.contactPerson, p.mobile, p.email, p.creditDays, p.currency
            ).joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    fun buildMiracleItemMasterCsv(items: List<ItemRecord>): String {
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Item Code,Item Name,Item Type,Category,Material Grade,HSN Code,GST %,Unit,Standard Rate,Opening Stock,Min Stock,Weight Kg")
        items.forEach { i ->
            sb.appendLine(listOf(
                i.itemCode, i.itemName, i.itemType, i.category, i.materialGrade, i.hsnCode,
                fmt2(i.gstPercent), i.uom, fmt2(i.price), fmt2(i.stockQty), fmt2(i.minStockQty), fmt2(i.weightKg)
            ).joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    fun buildMiracleGstr2bItcCsv(
        vouchers: List<FinanceVoucherRecord>,
        expenses: List<FactoryExpenseRecord>,
        companyGstin: String = "24"
    ): String {
        val companyStateCode = companyGstin.trim().take(2).takeIf { it.length == 2 && it.all(Char::isDigit) } ?: "24"
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Source,Doc No,Doc Date,Supplier Name,GSTIN,Taxable Value,CGST,SGST,IGST,Total GST/ITC,ITC Eligible,Payment Status")
        vouchers.filter { it.voucherType == "PURCHASE_BILL" && it.status != "CANCELLED" }.forEach { v ->
            val totTax = v.cgstAmount + v.sgstAmount + v.igstAmount
            sb.appendLine(listOf(
                "PURCHASE_BILL", v.voucherNo, v.voucherDate, v.partyName, v.partyGstin,
                fmt2(v.subTotal), fmt2(v.cgstAmount), fmt2(v.sgstAmount), fmt2(v.igstAmount),
                fmt2(totTax), if (v.partyGstin.length >= 15 && totTax > 0) "ELIGIBLE" else "INELIGIBLE", v.status
            ).joinToString(",") { csvCell(it) })
        }
        expenses.filter { it.gstAmount > 0.0 }.forEach { e ->
            val supCode = e.gstin.trim().take(2)
            val isInterState = supCode.length == 2 && supCode.all(Char::isDigit) && supCode != companyStateCode
            val cgst = if (isInterState) 0.0 else e.gstAmount / 2.0
            val sgst = if (isInterState) 0.0 else e.gstAmount / 2.0
            val igst = if (isInterState) e.gstAmount else 0.0
            sb.appendLine(listOf(
                "FACTORY_EXPENSE", e.expenseNo, e.expenseDate, e.vendorName.ifBlank { e.category }, e.gstin,
                fmt2(e.taxableAmount), fmt2(cgst), fmt2(sgst), fmt2(igst),
                fmt2(e.gstAmount), if (e.itcEligible && e.gstin.length >= 15) "ELIGIBLE" else "INELIGIBLE", e.status
            ).joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    // --- 2. SMART MIRACLE CSV PARSER & IMPORTER ---

    fun parseCsvRows(rawCsv: String): List<List<String>> {
        val clean = rawCsv.removePrefix("\uFEFF").trim()
        if (clean.isBlank()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val ch = clean[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString().trim())
                        field.clear()
                    }
                    '\n' -> {
                        row.add(field.toString().trim())
                        field.clear()
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = mutableListOf()
                    }
                    '\r' -> Unit
                    else -> field.append(ch)
                }
            }
            i++
        }
        row.add(field.toString().trim())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    private fun colIndex(headers: List<String>, vararg aliases: String): Int {
        val norm = headers.map { it.lowercase().replace(Regex("[^a-z0-9]"), "") }
        for (alias in aliases) {
            val a = alias.lowercase().replace(Regex("[^a-z0-9]"), "")
            val exact = norm.indexOfFirst { it == a }
            if (exact >= 0) return exact
        }
        for (alias in aliases) {
            val a = alias.lowercase().replace(Regex("[^a-z0-9]"), "")
            val contains = norm.indexOfFirst { it.contains(a) }
            if (contains >= 0) return contains
        }
        return -1
    }

    private fun cellAt(row: List<String>, idx: Int): String = if (idx in row.indices) row[idx].trim() else ""

    fun parseMiraclePartiesCsv(csvText: String, existing: List<PartyRecord>): MiracleImportPreview<PartyRecord> {
        val rows = parseCsvRows(csvText)
        if (rows.size < 2) return MiracleImportPreview(emptyList(), 0, 0, listOf("CSV needs header row + at least 1 data row."))
        val hdr = rows.first()
        val iName = colIndex(hdr, "accountname", "partyname", "companyname", "ledgername", "name")
        if (iName < 0) return MiracleImportPreview(emptyList(), 0, rows.size - 1, listOf("Could not detect Party/Account Name column."))
        val iGroup = colIndex(hdr, "accountgroup", "partytype", "group", "type")
        val iGstin = colIndex(hdr, "gstin", "gstno", "gstinuin")
        val iPan = colIndex(hdr, "pan", "panno")
        val iCity = colIndex(hdr, "city", "station")
        val iState = colIndex(hdr, "state")
        val iPin = colIndex(hdr, "pincode", "pin", "zip")
        val iAddr = colIndex(hdr, "address", "add1")
        val iMob = colIndex(hdr, "mobile", "phone", "contactno")
        val iEmail = colIndex(hdr, "email")
        val iDays = colIndex(hdr, "creditdays", "days")
        val iCurr = colIndex(hdr, "currency")

        val existingKeys = existing.map { it.companyName.trim().lowercase() }.toMutableSet()
        val out = mutableListOf<PartyRecord>()
        var skipped = 0
        for (r in rows.drop(1)) {
            val name = cellAt(r, iName)
            if (name.isBlank()) continue
            val key = name.lowercase()
            if (existingKeys.contains(key)) {
                skipped++
                continue
            }
            existingKeys.add(key)
            val grpRaw = cellAt(r, iGroup).uppercase()
            val pType = when {
                grpRaw.contains("CREDITOR") || grpRaw.contains("SUPPLIER") -> "SUPPLIER"
                grpRaw.contains("VENDOR") || grpRaw.contains("JOB") -> "VENDOR"
                grpRaw.contains("LEAD") -> "LEAD"
                else -> "CUSTOMER"
            }
            val gstin = cellAt(r, iGstin).uppercase().take(15)
            val pan = cellAt(r, iPan).uppercase().ifBlank { if (gstin.length >= 12) gstin.substring(2, 12) else "" }
            out.add(
                PartyRecord(
                    partyType = pType,
                    partyCode = "MIR-${out.size + 1}",
                    companyName = name.take(180),
                    gstin = gstin,
                    pan = pan,
                    city = cellAt(r, iCity).ifBlank { "Rajkot" },
                    state = cellAt(r, iState).ifBlank { "Gujarat" },
                    pincode = cellAt(r, iPin),
                    address = cellAt(r, iAddr),
                    mobile = cellAt(r, iMob),
                    email = cellAt(r, iEmail),
                    creditDays = cellAt(r, iDays).toIntOrNull() ?: 30,
                    currency = cellAt(r, iCurr).ifBlank { "INR" },
                    active = true
                )
            )
        }
        return MiracleImportPreview(out, skipped, rows.size - 1, emptyList())
    }

    fun parseMiracleItemsCsv(csvText: String, existing: List<ItemRecord>): MiracleImportPreview<ItemRecord> {
        val rows = parseCsvRows(csvText)
        if (rows.size < 2) return MiracleImportPreview(emptyList(), 0, 0, listOf("CSV needs header row + at least 1 data row."))
        val hdr = rows.first()
        val iName = colIndex(hdr, "itemname", "productname", "name", "description")
        if (iName < 0) return MiracleImportPreview(emptyList(), 0, rows.size - 1, listOf("Could not detect Item Name column."))
        val iCode = colIndex(hdr, "itemcode", "code", "partno")
        val iType = colIndex(hdr, "itemtype", "type")
        val iCat = colIndex(hdr, "category", "group", "itemgroup")
        val iGrade = colIndex(hdr, "materialgrade", "grade")
        val iHsn = colIndex(hdr, "hsncode", "hsn", "hsnsac")
        val iGst = colIndex(hdr, "gst", "gstpercent", "taxrate")
        val iUom = colIndex(hdr, "unit", "uom")
        val iRate = colIndex(hdr, "rate", "standardrate", "salerate", "price")
        val iStock = colIndex(hdr, "openingstock", "stock", "stockqty", "qty")

        val existingKeys = existing.map { it.itemName.trim().lowercase() }.toMutableSet()
        val out = mutableListOf<ItemRecord>()
        var skipped = 0
        for (r in rows.drop(1)) {
            val name = cellAt(r, iName)
            if (name.isBlank()) continue
            val key = name.lowercase()
            if (existingKeys.contains(key)) {
                skipped++
                continue
            }
            existingKeys.add(key)
            val tRaw = cellAt(r, iType).uppercase()
            val itemType = when {
                tRaw.contains("RAW") || tRaw.contains("RM") -> "RAW_MATERIAL"
                tRaw.contains("SEMI") -> "SEMI_FINISH"
                tRaw.contains("CONS") || tRaw.contains("TOOL") -> "CONSUMABLE"
                tRaw.contains("PACK") -> "PACKING_MATERIAL"
                else -> "FINISH_GOODS"
            }
            out.add(
                ItemRecord(
                    itemType = itemType,
                    itemCode = cellAt(r, iCode).ifBlank { "MIR-ITM-${out.size + 1}" },
                    itemName = name.take(220),
                    category = cellAt(r, iCat).ifBlank { "Miracle Import" },
                    materialGrade = cellAt(r, iGrade),
                    hsnCode = cellAt(r, iHsn).ifBlank { "84818030" },
                    gstPercent = cellAt(r, iGst).toDoubleOrNull() ?: 18.0,
                    uom = cellAt(r, iUom).ifBlank { "NOS" },
                    price = cellAt(r, iRate).toDoubleOrNull() ?: 0.0,
                    stockQty = cellAt(r, iStock).toDoubleOrNull() ?: 0.0,
                    remark = "Imported from Miracle CSV"
                )
            )
        }
        return MiracleImportPreview(out, skipped, rows.size - 1, emptyList())
    }

    fun parseMiracleVouchersCsv(
        csvText: String,
        existing: List<FinanceVoucherRecord>,
        defaultVoucherType: String
    ): MiracleImportPreview<FinanceVoucherRecord> {
        val rows = parseCsvRows(csvText)
        if (rows.size < 2) return MiracleImportPreview(emptyList(), 0, 0, listOf("CSV needs header row + at least 1 data row."))
        val hdr = rows.first()
        val iNo = colIndex(hdr, "voucherno", "billno", "invoiceno", "docno")
        val iParty = colIndex(hdr, "partyledgername", "supplierledgername", "partyname", "accountname", "customername")
        if (iNo < 0 || iParty < 0) {
            return MiracleImportPreview(emptyList(), 0, rows.size - 1, listOf("CSV must include Voucher/Bill No and Party Ledger Name columns."))
        }
        val iDate = colIndex(hdr, "voucherdate", "date", "billdate")
        val iGstin = colIndex(hdr, "gstinuin", "gstin")
        val iTaxable = colIndex(hdr, "taxablevalue", "subtotal", "amount", "basicamount")
        val iCgst = colIndex(hdr, "cgstamt", "cgstamount", "cgst")
        val iSgst = colIndex(hdr, "sgstamt", "sgstamount", "sgst")
        val iIgst = colIndex(hdr, "igstamt", "igstamount", "igst")
        val iNet = colIndex(hdr, "netamount", "netpayable", "totalamount", "billamount", "amount")
        val iEway = colIndex(hdr, "ewaybillno", "eway")
        val iNarr = colIndex(hdr, "narration", "remark", "remarks")
        val iBook = colIndex(hdr, "bookname", "vouchertype")

        val existingNos = existing.map { it.voucherNo.trim().lowercase() }.toMutableSet()
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        val out = mutableListOf<FinanceVoucherRecord>()
        var skipped = 0
        for (r in rows.drop(1)) {
            val vNo = cellAt(r, iNo)
            val party = cellAt(r, iParty)
            if (vNo.isBlank() || party.isBlank()) continue
            if (existingNos.contains(vNo.lowercase())) {
                skipped++
                continue
            }
            existingNos.add(vNo.lowercase())
            val sub = cellAt(r, iTaxable).toDoubleOrNull() ?: 0.0
            val cgst = cellAt(r, iCgst).toDoubleOrNull() ?: 0.0
            val sgst = cellAt(r, iSgst).toDoubleOrNull() ?: 0.0
            val igst = cellAt(r, iIgst).toDoubleOrNull() ?: 0.0
            val net = cellAt(r, iNet).toDoubleOrNull()?.takeIf { it > 0.0 } ?: (sub + cgst + sgst + igst)
            val book = cellAt(r, iBook).uppercase()
            val vType = when {
                book.contains("EXPORT") -> "EXPORT_INVOICE"
                book.contains("PURCHASE") -> "PURCHASE_BILL"
                book.contains("RECEIPT") -> "RECEIPT"
                book.contains("PAYMENT") -> "PAYMENT"
                book.contains("SALES") -> "SALES_INVOICE"
                else -> defaultVoucherType
            }
            val isSettled = vType == "RECEIPT" || vType == "PAYMENT"
            out.add(
                FinanceVoucherRecord(
                    voucherType = vType,
                    voucherNo = vNo.take(60),
                    voucherDate = cellAt(r, iDate).ifBlank { today },
                    partyName = party.take(180),
                    partyGstin = cellAt(r, iGstin).uppercase().take(32),
                    partyType = if (vType == "PURCHASE_BILL" || vType == "PAYMENT") "SUPPLIER" else "CUSTOMER",
                    gstType = when {
                        igst > 0.0 -> "IGST"
                        cgst > 0.0 || sgst > 0.0 -> "CGST_SGST"
                        else -> "EXEMPT"
                    },
                    ewayBillNo = cellAt(r, iEway).take(40),
                    subTotal = if (sub > 0.0) sub else net,
                    cgstAmount = cgst,
                    sgstAmount = sgst,
                    igstAmount = igst,
                    netAmount = net,
                    paidAmount = if (isSettled) net else 0.0,
                    balanceAmount = if (isSettled) 0.0 else net,
                    isExport = vType == "EXPORT_INVOICE",
                    currency = if (vType == "EXPORT_INVOICE") "USD" else "INR",
                    exchangeRate = if (vType == "EXPORT_INVOICE") 84.0 else 1.0,
                    status = if (isSettled) "PAID" else "UNPAID",
                    remark = cellAt(r, iNarr).ifBlank { "Imported from Miracle CSV" }.take(600)
                )
            )
        }
        return MiracleImportPreview(out, skipped, rows.size - 1, emptyList())
    }

    // --- 3. STRUCTURED VALVE BOM PARSER & EXPLOSION ---

    fun parseBomLines(json: String): List<BomLine> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val o = arr.optJSONObject(idx) ?: JSONObject()
                BomLine(
                    partCode = o.optString("partCode"),
                    partName = o.optString("partName"),
                    componentType = o.optString("componentType", "RAW_MATERIAL"),
                    materialGrade = o.optString("materialGrade"),
                    qtyPerValve = o.optDouble("qtyPerValve", 1.0).takeIf { it.isFinite() } ?: 1.0,
                    uom = o.optString("uom", "NOS"),
                    unitCost = o.optDouble("unitCost", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    stageUsed = o.optString("stageUsed", "Cutting"),
                    remark = o.optString("remark"),
                    childBomId = o.optString("childBomId", ""),
                    scrapAllowancePct = o.optDouble("scrapAllowancePct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    unitWeightKg = o.optDouble("unitWeightKg", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    weightUom = o.optString("weightUom", "KG").ifBlank { "KG" }.uppercase(Locale.US)
                )
            }.filter { it.partName.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun serializeBomLines(lines: List<BomLine>): String {
        val arr = JSONArray()
        lines.filter { it.partName.isNotBlank() }.forEach { ln ->
            arr.put(JSONObject().apply {
                put("partCode", ln.partCode)
                put("partName", ln.partName)
                put("componentType", ln.componentType)
                put("materialGrade", ln.materialGrade)
                put("qtyPerValve", ln.qtyPerValve)
                put("uom", ln.uom)
                put("unitCost", ln.unitCost)
                put("stageUsed", ln.stageUsed)
                put("remark", ln.remark)
                if (ln.childBomId.isNotBlank()) put("childBomId", ln.childBomId)
                if (ln.scrapAllowancePct != 0.0) put("scrapAllowancePct", ln.scrapAllowancePct)
                if (ln.unitWeightKg != 0.0) put("unitWeightKg", ln.unitWeightKg)
                if (ln.weightUom.isNotBlank() && !ln.weightUom.equals("KG", ignoreCase = true)) {
                    put("weightUom", ln.weightUom.trim().uppercase(Locale.US))
                }
            })
        }
        return arr.toString()
    }

    fun explodeBomForPrc(bom: BomDefinitionRecord, prcQty: Double, items: List<ItemRecord>): List<BomExplosionRow> {
        val qtyMult = prcQty.coerceAtLeast(1.0)
        return parseBomLines(bom.bomLinesJson).mapNotNull { line ->
            val req = line.qtyPerValve * qtyMult
            val matched = items.firstOrNull {
                it.itemName.equals(line.partName, true) ||
                    (line.partCode.isNotBlank() && it.itemCode.equals(line.partCode, true))
            }
            if (matched?.itemType.equals("FINISH_GOODS", true) || line.componentType.equals("FINISH_GOODS", true)) {
                return@mapNotNull null
            }
            val avail = matched?.stockQty ?: 0.0
            BomExplosionRow(
                line = line,
                requiredQty = req,
                availableStock = avail,
                shortageQty = max(0.0, req - avail),
                matchedItemId = matched?.id.orEmpty()
            )
        }
    }

    // --- 4. EXPORT CRATE PACKING LIST PARSER ---

    fun parseExportCrates(json: String): List<ExportCrateLine> {
        if (json.isBlank()) return emptyList()
        val cleanJson = json.lines()
            .filterNot { it.trim().startsWith("@INVGOV::") }
            .joinToString("\n")
            .trim()
        if (cleanJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(cleanJson)
            List(arr.length()) { idx ->
                val o = arr.optJSONObject(idx) ?: JSONObject()
                ExportCrateLine(
                    crateNo = o.optString("crateNo", "CRATE-${idx + 1}"),
                    dimensionsCm = o.optString("dimensionsCm", "120x100x90 cm"),
                    valveSummary = o.optString("valveSummary"),
                    qty = o.optDouble("qty", 1.0).takeIf { it.isFinite() } ?: 1.0,
                    netWeightKg = o.optDouble("netWeightKg", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    grossWeightKg = o.optDouble("grossWeightKg", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    cbm = o.optDouble("cbm", 0.0).takeIf { it.isFinite() } ?: 0.0
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun serializeExportCrates(crates: List<ExportCrateLine>): String {
        val arr = JSONArray()
        crates.forEach { c ->
            arr.put(JSONObject().apply {
                put("crateNo", c.crateNo)
                put("dimensionsCm", c.dimensionsCm)
                put("valveSummary", c.valveSummary)
                put("qty", c.qty)
                put("netWeightKg", c.netWeightKg)
                put("grossWeightKg", c.grossWeightKg)
                put("cbm", c.cbm)
            })
        }
        return arr.toString()
    }

    // --- 5. AVL SUPPLIER QUALITY SCORECARD (40% ON-TIME + 60% QC) ---

    fun computeVendorScorecards(
        parties: List<PartyRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        qcRecords: List<QcRecord>,
        outsourceChallans: List<OutsourceChallanRecord>
    ): List<VendorScorecard> {
        val vendors = parties.filter { it.partyType.uppercase() in setOf("SUPPLIER", "VENDOR", "BOTH") }
        val map = linkedMapOf<String, Pair<String, PartyRecord?>>()
        fun register(rawName: String, party: PartyRecord?) {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return
            val key = trimmed.lowercase(Locale.ROOT)
            val existing = map[key]
            if (existing == null) {
                map[key] = (party?.companyName?.trim()?.ifBlank { trimmed } ?: trimmed) to party
            } else if (existing.second == null && party != null) {
                map[key] = party.companyName.trim().ifBlank { existing.first } to party
            }
        }

        vendors.forEach { register(it.companyName, it) }
        purchaseDocs.filter { it.docType == "PO" && it.partyName.isNotBlank() }.forEach {
            register(it.partyName, null)
        }
        outsourceChallans.filter { it.vendorName.isNotBlank() }.forEach {
            register(it.vendorName, null)
        }

        return map.entries.map { (_, entry) ->
            val (name, party) = entry
            val pos = purchaseDocs.filter { it.docType == "PO" && it.partyName.trim().equals(name, true) }
            val vcs = outsourceChallans.filter { it.vendorName.trim().equals(name, true) }
            val totalOrders = pos.size + vcs.size
            val completedOrders = pos.count { it.status == "COMPLETED" || it.pendingQty <= 0.0 } +
                vcs.count { it.status == "COMPLETED" || it.pendingQty <= 0.0 }
            val onTimePct = if (totalOrders > 0) (completedOrders.toDouble() / totalOrders) * 100.0 else 100.0

            val qcs = qcRecords.filter { it.partyName.trim().equals(name, true) }
            val qcInsp = qcs.sumOf { it.inspectedQty } + vcs.sumOf { it.okQty + it.rejQty }
            val qcAcc = qcs.sumOf { it.acceptedQty } + vcs.sumOf { it.okQty }
            val qcPct = if (qcInsp > 0.0) (qcAcc / qcInsp) * 100.0 else 100.0

            val composite = (onTimePct * 0.40) + (qcPct * 0.60)
            val grade = when {
                composite >= 85.0 -> "A"
                composite >= 70.0 -> "B"
                else -> "C"
            }
            VendorScorecard(
                vendorName = name,
                partyType = party?.partyType ?: if (vcs.isNotEmpty() && pos.isEmpty()) "VENDOR" else "SUPPLIER",
                gstin = party?.gstin.orEmpty(),
                isActive = party?.active ?: true,
                totalOrders = totalOrders,
                completedOrders = completedOrders,
                onTimePct = onTimePct.coerceIn(0.0, 100.0),
                qcInspectedQty = qcInsp,
                qcAcceptedQty = qcAcc,
                qcAcceptPct = qcPct.coerceIn(0.0, 100.0),
                compositeScore = composite.coerceIn(0.0, 100.0),
                grade = grade
            )
        }.sortedWith(compareByDescending<VendorScorecard> { it.totalOrders > 0 }.thenByDescending { it.compositeScore })
    }

    // --- 6. MACHINE OEE % ENGINE ---

    fun computeMachineOee(
        configMasters: List<ConfigMasterRecord>,
        machineDowntime: List<MachineDowntimeRecord>,
        processLogs: List<ProcessLogRecord>
    ): List<MachineOeeRow> {
        val machines = linkedMapOf<String, String>()
        configMasters.filter { it.masterType == "MACHINE" && it.name.isNotBlank() }.forEach {
            machines[it.name.trim()] = it.category.ifBlank { "Machining" }
        }
        machineDowntime.filter { it.machineName.isNotBlank() }.forEach {
            machines.putIfAbsent(it.machineName.trim(), it.department.ifBlank { "Machining" })
        }
        processLogs.filter { it.machineName.isNotBlank() }.forEach {
            machines.putIfAbsent(it.machineName.trim(), "Production")
        }

        // Baseline monthly shift plan: 26 days x 480 min = 12,480 min
        val plannedMin = 12480
        return machines.map { (name, dept) ->
            val bds = machineDowntime.filter {
                it.machineName.equals(name, true) && it.recordType != "PM_PLAN"
            }
            val downMin = bds.sumOf { it.downtimeMinutes }.coerceAtMost(plannedMin)
            val availPct = ((plannedMin - downMin).toDouble() / plannedMin) * 100.0
            val logs = processLogs.filter { it.machineName.equals(name, true) }
            val acc = logs.sumOf { it.acceptedQty }
            val rej = logs.sumOf { it.rejectedQty }
            val totalProd = acc + rej
            val qualPct = if (totalProd > 0.0) (acc / totalProd) * 100.0 else 100.0
            // Performance proxy: if machine logged jobs, benchmark against 85-98% based on run ratio
            val perfPct = if (totalProd > 0.0) min(100.0, 82.0 + min(16.0, totalProd / 20.0)) else if (downMin > 0) 80.0 else 92.0
            val oee = (availPct / 100.0) * (perfPct / 100.0) * (qualPct / 100.0) * 100.0
            MachineOeeRow(
                machineName = name,
                department = dept,
                plannedMin = plannedMin,
                downtimeMin = downMin,
                availabilityPct = availPct.coerceIn(0.0, 100.0),
                producedQty = totalProd,
                rejectedQty = rej,
                performancePct = perfPct.coerceIn(0.0, 100.0),
                qualityPct = qualPct.coerceIn(0.0, 100.0),
                oeePct = oee.coerceIn(0.0, 100.0),
                spareCostTotal = bds.sumOf { it.spareCostTotal },
                breakdownCount = bds.size
            )
        }.sortedByDescending { it.oeePct }
    }

    // --- 7. EXECUTIVE MD ANALYTICS AGGREGATOR ---

    private fun parseMonthKey(dateStr: String): String {
        val clean = dateStr.trim()
        // Supports dd-MM-yyyy or yyyy-MM-dd
        val parts = clean.split("-", "/")
        if (parts.size == 3) {
            if (parts[0].length == 4) return "${parts[0]}-${parts[1].padStart(2, '0')}"
            if (parts[2].length == 4) return "${parts[2]}-${parts[1].padStart(2, '0')}"
        }
        return SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    }

    fun buildMdAnalytics(
        vouchers: List<FinanceVoucherRecord>,
        expenses: List<FactoryExpenseRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        processLogs: List<ProcessLogRecord>,
        capas: List<CapaRecord>,
        oeeRows: List<MachineOeeRow>
    ): MdAnalyticsSnapshot {
        val monthFmtKey = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthFmtLbl = SimpleDateFormat("MMM yy", Locale.US)
        val cal = Calendar.getInstance()
        val last6 = (5 downTo 0).map { offset ->
            val c = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -offset) }
            monthFmtKey.format(c.time) to monthFmtLbl.format(c.time)
        }
        val revByMonth = mutableMapOf<String, Double>()
        val costByMonth = mutableMapOf<String, Double>()
        var totalRev = 0.0
        var exportRev = 0.0
        var totalPurch = 0.0
        vouchers.filter { it.status != "CANCELLED" }.forEach { v ->
            val mk = parseMonthKey(v.voucherDate)
            val inrVal = if (v.isExport && v.exchangeRate > 1.0) v.netAmount * v.exchangeRate else v.netAmount
            when (v.voucherType) {
                "SALES_INVOICE", "EXPORT_INVOICE" -> {
                    totalRev += inrVal
                    if (v.isExport || v.voucherType == "EXPORT_INVOICE") exportRev += inrVal
                    revByMonth[mk] = (revByMonth[mk] ?: 0.0) + inrVal
                }
                "PURCHASE_BILL" -> {
                    totalPurch += inrVal
                    costByMonth[mk] = (costByMonth[mk] ?: 0.0) + inrVal
                }
            }
        }
        var totalExp = 0.0
        expenses.forEach { e ->
            totalExp += e.totalAmount
            val mk = parseMonthKey(e.expenseDate)
            costByMonth[mk] = (costByMonth[mk] ?: 0.0) + e.totalAmount
        }
        val monthlySeries = last6.map { (k, lbl) ->
            MonthlyFinanceBar(lbl, revByMonth[k] ?: 0.0, costByMonth[k] ?: 0.0)
        }

        val rejMap = mutableMapOf<String, Double>()
        processLogs.filter { it.rejectedQty > 0.0 }.forEach { l ->
            val r = l.reasonText.ifBlank { l.reasonCode }.ifBlank { l.stageName }.ifBlank { "Machining Defect" }
            rejMap[r] = (rejMap[r] ?: 0.0) + l.rejectedQty
        }
        qcRecords.filter { it.rejectedQty > 0.0 }.forEach { q ->
            val r = q.testMethod.ifBlank { q.qcModule }.ifBlank { "QC Rejection" }
            rejMap[r] = (rejMap[r] ?: 0.0) + q.rejectedQty
        }
        val topRejections = rejMap.entries.sortedByDescending { it.value }.take(5).map { LabelMetric(it.key, it.value) }

        val stageMap = mutableMapOf<String, Double>()
        prcs.filter { it.status == "PLANNING" || it.status == "IN_PROGRESS" || it.status == "ON_HOLD" }.forEach { p ->
            val st = p.currentStage.ifBlank { "Cutting" }
            stageMap[st] = (stageMap[st] ?: 0.0) + (p.qty - p.completedQty).coerceAtLeast(0.0)
        }
        val stageLoads = stageMap.entries.sortedByDescending { it.value }.take(6).map { LabelMetric(it.key, it.value) }

        val marginPct = if (totalRev > 0.0) ((totalRev - (totalPurch + totalExp)) / totalRev) * 100.0 else 0.0
        val avgOee = if (oeeRows.isNotEmpty()) oeeRows.map { it.oeePct }.average() else 0.0
        return MdAnalyticsSnapshot(
            monthlySeries = monthlySeries,
            topRejections = topRejections,
            stageLoads = stageLoads,
            totalRevenueInr = totalRev,
            totalPurchaseInr = totalPurch,
            totalExpensesInr = totalExp,
            grossMarginPct = marginPct,
            exportRevenueInr = exportRev,
            openCapaCount = capas.count { it.status != "CLOSED" },
            avgOeePct = avgOee
        )
    }

    // --- 8. UNIVERSAL THERMAL QR / BARCODE LOOKUP RESOLVER ---

    fun resolveUniversalQr(
        rawCode: String,
        storeTxns: List<StoreTxnRecord>,
        prcs: List<PrcRecord>,
        valveSerials: List<ValveSerialRecord>,
        dispatches: List<DispatchRecord>,
        items: List<ItemRecord>,
        vouchers: List<FinanceVoucherRecord>
    ): UniversalQrResult? {
        val raw = rawCode.trim()
        if (raw.isBlank()) return null
        val parsedStore = StoreCatalog.parseStoreQrPayload(raw)
        val code = parsedStore?.docNo?.takeIf { it.isNotBlank() } ?: raw
        val batchCode = parsedStore?.heatBatchNo.orEmpty().trim()
        val itemCodeHint = parsedStore?.itemName.orEmpty().trim()
        val rackHint = parsedStore?.rack.orEmpty().trim()
        val q = code.uppercase()

        valveSerials.firstOrNull { it.serialNo.equals(code, true) || it.mtcNo.equals(code, true) }?.let { s ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = "VALVE SERIAL / EN 10204 3.1 MTC",
                title = s.serialNo,
                subtitle = "${s.productName} (${s.sizeRating.ifBlank { s.valveType }})",
                status = "Hydro: ${s.hydroResult} | Final: ${s.finalResult}",
                details = listOf(
                    "PRC Batch" to s.prcNo,
                    "Customer" to s.customerName.ifBlank { "-" },
                    "Material Grade" to s.materialGrade.ifBlank { "-" },
                    "Body / Bonnet Heat" to "${s.bodyHeatNo} / ${s.bonnetHeatNo}",
                    "MTC No" to s.mtcNo.ifBlank { "Pending" },
                    "Dispatch / Inv" to "${s.dcNo.ifBlank { "-" }} / ${s.invoiceNo.ifBlank { "-" }}"
                ),
                targetDestination = ErpDestination.QUALITY_NDT
            )
        }

        prcs.firstOrNull { it.prcNo.equals(code, true) || (q.contains(it.prcNo.uppercase()) && it.prcNo.length >= 4) }?.let { p ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = "PROCESS ROUTE CARD (PRC)",
                title = p.prcNo,
                subtitle = p.productName,
                status = "${p.status} @ ${p.currentStage}",
                details = listOf(
                    "Customer" to p.customerName,
                    "Heat / Batch" to "${p.heatNo.ifBlank { "-" }} / ${p.batchNo.ifBlank { "-" }}",
                    "Qty Progress" to "${p.completedQty.toInt()} / ${p.qty.toInt()} NOS (Rej ${p.rejectedQty.toInt()})",
                    "Target Date" to p.targetDate,
                    "Sales Order" to p.soNo.ifBlank { "-" }
                ),
                targetDestination = ErpDestination.PRODUCTION
            )
        }

        storeTxns.firstOrNull {
            it.docNo.equals(code, true) ||
                (it.heatBatchNo.isNotBlank() && (it.heatBatchNo.equals(code, true) || (batchCode.isNotBlank() && it.heatBatchNo.equals(batchCode, true)))) ||
                (it.rack.isNotBlank() && (q == "BIN:${it.rack.uppercase()}" || it.rack.equals(code, true) || (rackHint.isNotBlank() && it.rack.equals(rackHint, true))))
        }?.let { t ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = if (t.txnType == "STORE_LOCATION") "STORE RACK / BIN" else "GRN / STORE HEAT TAG",
                title = t.docNo.ifBlank { t.rack },
                subtitle = t.itemName,
                status = t.status,
                details = listOf(
                    "Transaction" to t.txnType,
                    "Heat / Batch" to t.heatBatchNo.ifBlank { "-" },
                    "Location / Rack" to "${t.location} / ${t.rack}",
                    "Quantity" to "${t.qty} ${t.uom}",
                    "Party / PO" to "${t.partyName.ifBlank { "-" }} (${t.poNo.ifBlank { "-" }})"
                ),
                targetDestination = ErpDestination.STORE
            )
        }

        dispatches.firstOrNull { it.dispatchNo.equals(code, true) || it.invoiceNo.equals(code, true) }?.let { d ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = "PACKING / DELIVERY CHALLAN",
                title = d.dispatchNo,
                subtitle = "${d.customerName} — ${d.productName.ifBlank { d.prcNo }}",
                status = d.status,
                details = listOf(
                    "Dispatch Date" to d.dispatchDate,
                    "Boxes / Qty" to "${d.boxCount} boxes / ${d.totalQty.toInt()} NOS",
                    "Net / Gross Wt" to "${fmt2(d.netWeightKg)} / ${fmt2(d.grossWeightKg)} kg",
                    "Transport / Vehicle" to "${d.transportName} (${d.vehicleNo.ifBlank { "-" }})",
                    "LR / Invoice" to "${d.lrNo.ifBlank { "-" }} / ${d.invoiceNo.ifBlank { "-" }}"
                ),
                targetDestination = ErpDestination.PACKING_DISPATCH
            )
        }

        vouchers.firstOrNull { it.voucherNo.equals(code, true) || it.ewayBillNo.equals(code, true) }?.let { v ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = v.voucherType.replace("_", " "),
                title = v.voucherNo,
                subtitle = v.partyName,
                status = "${v.status} (${v.currency} ${fmt2(v.netAmount)})",
                details = listOf(
                    "Date" to v.voucherDate,
                    "GSTIN" to v.partyGstin.ifBlank { "-" },
                    "Balance Due" to "${v.currency} ${fmt2(v.balanceAmount)}",
                    "E-Way / Shipping" to v.ewayBillNo.ifBlank { v.shippingBillNo.ifBlank { "-" } }
                ),
                targetDestination = ErpDestination.ACCOUNTS_BILLING
            )
        }

        items.firstOrNull {
            it.itemCode.equals(code, true) ||
                it.itemName.equals(code, true) ||
                (itemCodeHint.isNotBlank() && it.itemName.equals(itemCodeHint, true))
        }?.let { i ->
            return UniversalQrResult(
                rawCode = raw,
                entityType = "ITEM MASTER",
                title = "${i.itemCode} — ${i.itemName}",
                subtitle = "${i.itemType} | ${i.materialGrade}",
                status = "Stock: ${fmt2(i.stockQty)} ${i.uom}",
                details = listOf(
                    "HSN / GST" to "${i.hsnCode} (${i.gstPercent}%)",
                    "WIP / PO Qty" to "${fmt2(i.wipQty)} / ${fmt2(i.poQty)}",
                    "Min Stock" to fmt2(i.minStockQty),
                    "Std Rate" to "INR ${fmt2(i.price)}"
                ),
                targetDestination = ErpDestination.ITEM_MASTER
            )
        }

        return null
    }

    // --- 9. AUTHORIZED DIGITAL SIGNATURE & BUILT-IN GVPL ROUND SEAL HTML ---

    fun buildGvplDigitalSealSvg(companyName: String, city: String): String {
        val upperCo = escHtml(companyName.ifBlank { "GHANSHYAM VALVES PVT. LTD." }.uppercase().take(36))
        val upperCity = escHtml(city.ifBlank { "RAJKOT, GUJARAT" }.uppercase().take(24))
        return """
            <svg xmlns="http://www.w3.org/2000/svg" width="96" height="96" viewBox="0 0 120 120" style="display:inline-block;vertical-align:middle;">
              <circle cx="60" cy="60" r="56" fill="none" stroke="#1E3A8A" stroke-width="2.6"/>
              <circle cx="60" cy="60" r="49" fill="none" stroke="#1E3A8A" stroke-width="1.1" stroke-dasharray="3,2"/>
              <circle cx="60" cy="60" r="31" fill="none" stroke="#1E3A8A" stroke-width="1.3"/>
              <defs>
                <path id="gvplTopArc" d="M 16,60 A 44,44 0 1,1 104,60"/>
                <path id="gvplBotArc" d="M 104,60 A 44,44 0 1,1 16,60"/>
              </defs>
              <text fill="#1E3A8A" font-size="7.4" font-weight="700" font-family="Arial,sans-serif" letter-spacing="0.8">
                <textPath href="#gvplTopArc" startOffset="50%" text-anchor="middle">$upperCo</textPath>
              </text>
              <text fill="#1E3A8A" font-size="7.2" font-weight="700" font-family="Arial,sans-serif" letter-spacing="0.9">
                <textPath href="#gvplBotArc" startOffset="50%" text-anchor="middle">$upperCity</textPath>
              </text>
              <text x="60" y="57" text-anchor="middle" fill="#1E3A8A" font-size="14" font-weight="800" font-family="Arial,sans-serif">GVPL</text>
              <text x="60" y="69" text-anchor="middle" fill="#1E3A8A" font-size="6.4" font-weight="700" font-family="Arial,sans-serif">AUTHORISED SEAL</text>
            </svg>
        """.trimIndent()
    }

    fun buildSignatureAndSealHtml(company: CompanyInfo, labelPrefix: String = "For"): String {
        val coName = escHtml(company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })
        val sigName = escHtml(company.authorizedSignatoryName.ifBlank { company.contactPerson.ifBlank { "Authorized Signatory" } })
        val sigTitle = escHtml(company.authorizedSignatoryTitle.ifBlank { "Authorized Signatory" })
        val sigImg = if (company.signatureImageDataUrl.startsWith("data:image/")) {
            """<img src="${company.signatureImageDataUrl}" alt="Signature" style="max-height:48px;max-width:160px;object-fit:contain;display:block;margin:2px auto;"/>"""
        } else ""
        val stampBlock = when {
            company.stampImageDataUrl.startsWith("data:image/") ->
                """<img src="${company.stampImageDataUrl}" alt="Company Stamp" style="max-height:76px;max-width:96px;object-fit:contain;"/>"""
            company.useBuiltInDigitalSeal -> buildGvplDigitalSealSvg(company.companyName, company.city)
            else -> ""
        }
        return """
            <div style="display:inline-flex;align-items:center;gap:12px;border:1px solid #CBD5E1;border-radius:8px;padding:8px 12px;background:#FFFFFF;">
              ${if (stampBlock.isNotBlank()) "<div>$stampBlock</div>" else ""}
              <div style="text-align:center;min-width:150px;">
                <div style="font-size:10px;font-weight:700;color:#0F172A;">$labelPrefix $coName</div>
                <div style="min-height:46px;display:flex;align-items:center;justify-content:center;">$sigImg</div>
                <div style="border-top:1px solid #64748B;padding-top:3px;font-size:10px;font-weight:700;color:#1E293B;">$sigName</div>
                <div style="font-size:9px;color:#64748B;">$sigTitle</div>
              </div>
            </div>
        """.trimIndent()
    }

    // --- 10. ANDROID PHOTO PICKER COMPRESSION HELPER (WebP MAX 1280px, FIRESTORE-SAFE DATA URL) ---

    fun compressImageUriToBase64DataUrl(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = Phase2PerfDefaults.WEBP_MAX_DIMENSION_PX,
        jpegQuality: Int = Phase2PerfDefaults.WEBP_DEFAULT_QUALITY
    ): String? {
        return try {
            val safeCap = maxDimensionPx.coerceAtLeast(64)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxOrig = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxOrig / sample > safeCap * 2) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val dims = Phase2PerfEngine.computeScaledImageDimensions(decoded.width, decoded.height, safeCap)
            val scaled = if (dims.scaled) {
                Bitmap.createScaledBitmap(decoded, dims.width, dims.height, true)
            } else decoded

            @Suppress("DEPRECATION")
            val webpFormat = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }

            fun encode(bmp: Bitmap, q: Int): String {
                val baos = ByteArrayOutputStream()
                val ok = bmp.compress(webpFormat, q.coerceIn(20, 95), baos)
                return if (ok && baos.size() > 0) {
                    "data:image/webp;base64,${Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)}"
                } else {
                    baos.reset()
                    bmp.compress(Bitmap.CompressFormat.JPEG, q.coerceIn(20, 95), baos)
                    "data:image/jpeg;base64,${Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)}"
                }
            }

            var currentBmp = scaled
            var dataUrl = encode(currentBmp, jpegQuality)
            if (dataUrl.length > 140_000) {
                dataUrl = encode(currentBmp, 58)
            }
            var nextDim = (max(currentBmp.width, currentBmp.height) * 0.65f).roundToInt()
            var attempts = 0
            while (dataUrl.length > 148_000 && attempts < 3) {
                val stepDims = Phase2PerfEngine.computeScaledImageDimensions(currentBmp.width, currentBmp.height, max(240, nextDim))
                val smaller = Bitmap.createScaledBitmap(currentBmp, stepDims.width, stepDims.height, true)
                if (currentBmp !== scaled && currentBmp !== decoded) currentBmp.recycle()
                currentBmp = smaller
                dataUrl = encode(currentBmp, max(35, 52 - attempts * 8))
                nextDim = (nextDim * 0.65f).roundToInt()
                attempts++
            }
            if (currentBmp !== scaled && currentBmp !== decoded) currentBmp.recycle()
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            if (dataUrl.length <= 148_000) dataUrl else null
        } catch (_: Exception) {
            null
        }
    }
}
