package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

data class SalesLineItem(
    val itemId: String = "",
    val itemCode: String = "",
    val itemName: String = "",
    val partDrgNo: String = "",
    val materialGrade: String = "",
    val hsnCode: String = "84818030",
    val uom: String = "NOS",
    val fgWeightKg: Double = 0.0,
    val annualVol: Double = 0.0,
    val moqQty: Double = 1.0,
    val qty: Double = 1.0,
    val price: Double = 0.0,
    val toolCost: Double = 0.0,
    val discPercent: Double = 0.0,
    val gstPercent: Double = 18.0,
    val revisionNo: String = "",
    val drawingReceipt: String = "NO", // YES | NO
    val deliveryDate: String = "",
    val remark: String = "",
    val feasibilityStatus: String = "PENDING", // PENDING | FEASIBLE | NOT_FEASIBLE
    val estLeadTimeDays: Double = 0.0,
    val feasibilityNote: String = "",
    val serialMode: String = "NONE", // AUTO | CUSTOM | NONE
    val customSerials: String = ""
) {
    val taxableAmount: Double
        get() {
            val gross = qty * price
            val disc = gross * (discPercent.coerceIn(0.0, 100.0) / 100.0)
            return (gross - disc).coerceAtLeast(0.0)
        }
}

data class PackingBatchRow(
    val batchNo: String = "",
    val currentStock: Double = 0.0,
    val packingQty: Double = 0.0
)

data class ChallanBatchRow(
    val location: String = "FG Store",
    val batchNo: String = "",
    val stock: Double = 0.0,
    val boxQty: Double = 0.0
)

data class SalesTaxSummary(
    val subTotal: Double = 0.0,
    val freightAmount: Double = 0.0,
    val packingAmount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val roundOffAmount: Double = 0.0,
    val netAmount: Double = 0.0
)

data class OrderMonitorLine(
    val order: SalesDocRecord,
    val lineIndex: Int,
    val line: SalesLineItem,
    val stockQty: Double,
    val orderQty: Double,
    val wipQty: Double,
    val dispatchQty: Double,
    val pendingQty: Double,
    val dueDays: Int?,
    val effectiveDeliveryDate: String
)

object GvplSalesCatalog {

    val GST_RATES = listOf(0.0, 0.1, 0.25, 1.0, 1.5, 3.0, 5.0, 12.0, 18.0, 28.0)
    val GST_TYPES = listOf("LOCAL" to "Local (CGST + SGST)", "INTERSTATE" to "InterState (IGST)", "WITHOUT_GST" to "Without GST")
    val FEASIBILITY_OPTIONS = listOf("PENDING", "FEASIBLE", "NOT_FEASIBLE")

    val DEFAULT_QUOTATION_TERMS = listOf(
        "1. Packing & Forwarding @ 2% Extra",
        "2. GST @ 18% Extra",
        "3. Delivery: Ex-Works, Rajkot. Taxes, freight, insurance, and transportation charges will be extra.",
        "4. Rate revision will be given in case rate increase or decrease in Steel / Raw Material > 5%.",
        "5. Test certificate will be provided with invoice as per EN 10204 3.1.",
        "6. Inspection: At our works before dispatch.",
        "7. Third Party Inspection (TPI): Extra at actual if applicable.",
        "8. Payment Terms: As Mutual / 30 Days from Invoice Date.",
        "9. Quotation Validity: 15 Days.",
        "10. Delivery Lead Time: 4 to 6 Weeks from receipt of Purchase Order & Approved Drawing.",
        "11. Force Majeure: Delivery schedule may be affected by unforeseen circumstances beyond our control.",
        "12. Once order is confirmed, cancellation will not be accepted without recovery of incurred material/machining cost.",
        "13. Disputes if any are subject to Rajkot Jurisdiction only.",
        "14. Standard valve test compliance: API 598 / BS EN 12266-1 Hydrostatic & Pneumatic Testing."
    ).joinToString("\n")

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun todayDisplay(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    fun effectiveDispatchType(d: DispatchRecord): String {
        val raw = d.recordType.trim().uppercase()
        if (raw == "PACKING" || raw == "DELIVERY_CHALLAN") return raw
        if (d.dispatchNo.uppercase().startsWith("PP/") || d.status.equals("PACKED", true)) return "PACKING"
        return "DELIVERY_CHALLAN"
    }

    fun parseSalesLines(json: String?): List<SalesLineItem> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("itemName", "").trim()
                    if (name.isBlank()) continue
                    add(
                        SalesLineItem(
                            itemId = o.optString("itemId", ""),
                            itemCode = o.optString("itemCode", ""),
                            itemName = name,
                            partDrgNo = o.optString("partDrgNo", ""),
                            materialGrade = o.optString("materialGrade", ""),
                            hsnCode = o.optString("hsnCode", "84818030").ifBlank { "84818030" },
                            uom = o.optString("uom", "NOS").ifBlank { "NOS" },
                            fgWeightKg = o.optDouble("fgWeightKg", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            annualVol = o.optDouble("annualVol", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            moqQty = o.optDouble("moqQty", 1.0).takeIf { !it.isNaN() } ?: 1.0,
                            qty = (if (o.has("qty")) o.optDouble("qty", 0.0) else o.optDouble("moqQty", 1.0)).takeIf { !it.isNaN() && it.isFinite() } ?: 0.0,
                            price = o.optDouble("price", 0.0).takeIf { !it.isNaN() && it.isFinite() } ?: 0.0,
                            toolCost = o.optDouble("toolCost", 0.0).takeIf { !it.isNaN() && it.isFinite() } ?: 0.0,
                            discPercent = o.optDouble("discPercent", 0.0).takeIf { !it.isNaN() && it.isFinite() } ?: 0.0,
                            gstPercent = o.optDouble("gstPercent", 18.0).takeIf { !it.isNaN() && it.isFinite() } ?: 18.0,
                            revisionNo = o.optString("revisionNo", ""),
                            drawingReceipt = o.optString("drawingReceipt", "NO").ifBlank { "NO" },
                            deliveryDate = o.optString("deliveryDate", ""),
                            remark = o.optString("remark", ""),
                            feasibilityStatus = o.optString("feasibilityStatus", "PENDING")
                                .trim().uppercase(Locale.US)
                                .takeIf { it in setOf("PENDING", "FEASIBLE", "NOT_FEASIBLE") } ?: "PENDING",
                            estLeadTimeDays = o.optDouble("estLeadTimeDays", 0.0).takeIf { !it.isNaN() && it.isFinite() && it >= 0.0 } ?: 0.0,
                            feasibilityNote = o.optString("feasibilityNote", ""),
                            serialMode = o.optString("serialMode", "NONE")
                                .trim().uppercase(Locale.US)
                                .takeIf { it in setOf("AUTO", "CUSTOM", "NONE") } ?: "NONE",
                            customSerials = o.optString("customSerials", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializeSalesLines(lines: List<SalesLineItem>): String {
        val arr = JSONArray()
        lines.filter { it.itemName.isNotBlank() }.forEach { l ->
            arr.put(
                JSONObject().apply {
                    put("itemId", l.itemId)
                    put("itemCode", l.itemCode)
                    put("itemName", l.itemName.trim())
                    put("partDrgNo", l.partDrgNo.trim())
                    put("materialGrade", l.materialGrade.trim())
                    put("hsnCode", l.hsnCode.trim().ifBlank { "84818030" })
                    put("uom", l.uom.trim().ifBlank { "NOS" })
                    put("fgWeightKg", l.fgWeightKg)
                    put("annualVol", l.annualVol)
                    put("moqQty", l.moqQty)
                    put("qty", l.qty)
                    put("price", l.price)
                    put("toolCost", l.toolCost)
                    put("discPercent", l.discPercent)
                    put("gstPercent", l.gstPercent)
                    put("revisionNo", l.revisionNo.trim())
                    put("drawingReceipt", l.drawingReceipt.ifBlank { "NO" })
                    put("deliveryDate", l.deliveryDate.trim())
                    put("remark", l.remark.trim())
                    put("feasibilityStatus", l.feasibilityStatus.trim().ifBlank { "PENDING" }.uppercase(Locale.US))
                    put("estLeadTimeDays", if (l.estLeadTimeDays.isFinite() && l.estLeadTimeDays >= 0.0) l.estLeadTimeDays else 0.0)
                    put("feasibilityNote", l.feasibilityNote.trim())
                    put("serialMode", ValveSerialCounterEngine.normalizeSerialMode(l.serialMode))
                    put("customSerials", l.customSerials.trim())
                }
            )
        }
        return arr.toString()
    }

    fun parsePackingBatches(json: String?): List<PackingBatchRow> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val batch = o.optString("batchNo", "").trim()
                    if (batch.isBlank()) continue
                    add(
                        PackingBatchRow(
                            batchNo = batch,
                            currentStock = o.optDouble("currentStock", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            packingQty = o.optDouble("packingQty", 0.0).takeIf { !it.isNaN() } ?: 0.0
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializePackingBatches(rows: List<PackingBatchRow>): String {
        val arr = JSONArray()
        rows.filter { it.batchNo.isNotBlank() }.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("batchNo", r.batchNo.trim())
                    put("currentStock", r.currentStock)
                    put("packingQty", r.packingQty)
                }
            )
        }
        return arr.toString()
    }

    fun parseChallanBatches(json: String?): List<ChallanBatchRow> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val batch = o.optString("batchNo", "").trim()
                    if (batch.isBlank()) continue
                    add(
                        ChallanBatchRow(
                            location = o.optString("location", "FG Store").ifBlank { "FG Store" },
                            batchNo = batch,
                            stock = o.optDouble("stock", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            boxQty = o.optDouble("boxQty", 0.0).takeIf { !it.isNaN() } ?: 0.0
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializeChallanBatches(rows: List<ChallanBatchRow>): String {
        val arr = JSONArray()
        rows.filter { it.batchNo.isNotBlank() }.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("location", r.location.trim().ifBlank { "FG Store" })
                    put("batchNo", r.batchNo.trim())
                    put("stock", r.stock)
                    put("boxQty", r.boxQty)
                }
            )
        }
        return arr.toString()
    }

    fun calculateTaxSummary(
        lines: List<SalesLineItem>,
        freightAmount: Double,
        packingAmount: Double,
        gstType: String
    ): SalesTaxSummary {
        val subTotal = lines.sumOf { it.taxableAmount }
        val normalizedType = gstType.trim().uppercase()
        val safeFreight = freightAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val safePacking = packingAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val extraCharges = safeFreight + safePacking
        var totalTax = 0.0
        if (normalizedType != "WITHOUT_GST") {
            lines.forEach { l ->
                val rate = l.gstPercent.coerceAtLeast(0.0)
                totalTax += l.taxableAmount * (rate / 100.0)
            }
            if (extraCharges > 0.0) {
                val maxRate = lines.maxOfOrNull { it.gstPercent }?.takeIf { it > 0.0 } ?: 18.0
                totalTax += extraCharges * (maxRate / 100.0)
            }
        }
        val cgst = if (normalizedType == "LOCAL") round2(totalTax / 2.0) else 0.0
        val sgst = if (normalizedType == "LOCAL") round2(totalTax / 2.0) else 0.0
        val igst = if (normalizedType == "INTERSTATE") round2(totalTax) else 0.0
        val rawNet = subTotal + safeFreight + safePacking + cgst + sgst + igst
        val roundedNet = round(rawNet)
        val roundOff = round2(roundedNet - rawNet)
        return SalesTaxSummary(
            subTotal = round2(subTotal),
            freightAmount = round2(safeFreight),
            packingAmount = round2(safePacking),
            cgstAmount = cgst,
            sgstAmount = sgst,
            igstAmount = igst,
            roundOffAmount = roundOff,
            netAmount = round2(roundedNet)
        )
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0

    fun nextSalesDocNo(prefix: String, fyShort: String, docs: List<SalesDocRecord>): String {
        val base = "$prefix/$fyShort/"
        val maxSeq = docs
            .map { it.docNo.trim() }
            .filter { it.startsWith(base, ignoreCase = true) }
            .mapNotNull { it.substringAfterLast("/").toIntOrNull() }
            .maxOrNull() ?: 0
        return "$base${maxSeq + 1}"
    }

    fun nextDispatchDocNo(prefix: String, fyShort: String, dispatches: List<DispatchRecord>): String {
        val base = "$prefix/$fyShort/"
        val maxSeq = dispatches
            .map { it.dispatchNo.trim() }
            .filter { it.startsWith(base, ignoreCase = true) }
            .mapNotNull { it.substringAfterLast("/").toIntOrNull() }
            .maxOrNull() ?: 0
        return "$base${maxSeq + 1}"
    }

    fun nextRevisionNo(current: String): String {
        val num = current.trim().toIntOrNull() ?: 0
        return String.format(Locale.US, "%02d", num + 1)
    }

    fun parseAnyDate(raw: String?): Date? {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return null
        val formats = listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy", "MM/dd/yyyy")
        for (f in formats) {
            val d = runCatching {
                SimpleDateFormat(f, Locale.US).apply { isLenient = false }.parse(s)
            }.getOrNull()
            if (d != null) return d
        }
        return null
    }

    fun computeDueDays(deliveryDate: String?): Int? {
        val target = parseAnyDate(deliveryDate) ?: return null
        val today = parseAnyDate(todayIso()) ?: Date()
        val calTarget = java.util.Calendar.getInstance().apply { time = target }
        val calToday = java.util.Calendar.getInstance().apply { time = today }
        val utcTarget = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(calTarget.get(java.util.Calendar.YEAR), calTarget.get(java.util.Calendar.MONTH), calTarget.get(java.util.Calendar.DAY_OF_MONTH))
        }
        val utcToday = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(calToday.get(java.util.Calendar.YEAR), calToday.get(java.util.Calendar.MONTH), calToday.get(java.util.Calendar.DAY_OF_MONTH))
        }
        return ((utcTarget.timeInMillis - utcToday.timeInMillis) / 86_400_000L).toInt()
    }

    fun buildOrderMonitorLines(
        salesOrders: List<SalesDocRecord>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>
    ): List<OrderMonitorLine> {
        val challans = dispatches.filter {
            effectiveDispatchType(it) == "DELIVERY_CHALLAN" && !it.status.equals("CANCELLED", true)
        }
        val result = mutableListOf<OrderMonitorLine>()
        salesOrders.forEach { order ->
            val lines = parseSalesLines(order.itemsJson)
            if (lines.isEmpty()) {
                result.add(
                    OrderMonitorLine(
                        order = order,
                        lineIndex = 0,
                        line = SalesLineItem(itemName = "(No items)", qty = 0.0, deliveryDate = order.deliveryDate),
                        stockQty = 0.0,
                        orderQty = 0.0,
                        wipQty = 0.0,
                        dispatchQty = 0.0,
                        pendingQty = 0.0,
                        dueDays = computeDueDays(order.deliveryDate),
                        effectiveDeliveryDate = order.deliveryDate
                    )
                )
            } else {
                lines.forEachIndexed { idx, line ->
                    val matchedItem = items.firstOrNull {
                        (line.itemId.isNotBlank() && it.id == line.itemId) ||
                            it.itemName.equals(line.itemName, true)
                    }
                    val stockQty = matchedItem?.stockQty ?: 0.0
                    val wipQty = prcs
                        .filter { p ->
                            p.status !in listOf("COMPLETED", "SHORT_CLOSED", "CANCELLED") &&
                                order.docNo.isNotBlank() &&
                                p.soNo.isNotBlank() &&
                                p.soNo.equals(order.docNo, true) &&
                                p.productName.equals(line.itemName, true)
                        }
                        .sumOf { max(0.0, it.qty - it.completedQty) }
                    val dispatchQty = challans
                        .filter { dc -> order.docNo.isNotBlank() && dc.soNo.equals(order.docNo, true) }
                        .sumOf { dc ->
                            val dcLines = parseSalesLines(dc.itemsJson)
                            if (dcLines.isNotEmpty()) {
                                dcLines.filter { it.itemName.equals(line.itemName, true) }.sumOf { it.qty }
                            } else if (dc.productName.equals(line.itemName, true)) {
                                dc.totalQty
                            } else 0.0
                        }
                    val pendingQty = max(0.0, line.qty - dispatchQty)
                    val effDel = line.deliveryDate.ifBlank { order.deliveryDate }
                    result.add(
                        OrderMonitorLine(
                            order = order,
                            lineIndex = idx,
                            line = line,
                            stockQty = stockQty,
                            orderQty = line.qty,
                            wipQty = wipQty,
                            dispatchQty = dispatchQty,
                            pendingQty = pendingQty,
                            dueDays = computeDueDays(effDel),
                            effectiveDeliveryDate = effDel
                        )
                    )
                }
            }
        }
        return result
    }

    fun amountToInrWords(amount: Double): String {
        val whole = abs(round(amount)).toLong()
        if (whole == 0L) return "Zero Only"
        val ones = arrayOf(
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"
        )
        val tens = arrayOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")

        fun twoDigits(n: Int): String = when {
            n == 0 -> ""
            n < 20 -> ones[n]
            else -> listOf(tens[n / 10], ones[n % 10]).filter { it.isNotBlank() }.joinToString(" ")
        }

        fun threeDigits(n: Int): String {
            val h = n / 100
            val rem = n % 100
            return buildList {
                if (h > 0) add("${ones[h]} Hundred")
                if (rem > 0) add(twoDigits(rem))
            }.joinToString(" ")
        }

        val crore = (whole / 10_000_000L).toInt()
        val lakh = ((whole / 100_000L) % 100L).toInt()
        val thousand = ((whole / 1_000L) % 100L).toInt()
        val hundred = (whole % 1_000L).toInt()

        val parts = buildList {
            if (crore > 0) add("${twoDigits(crore)} Crore")
            if (lakh > 0) add("${twoDigits(lakh)} Lakh")
            if (thousand > 0) add("${twoDigits(thousand)} Thousand")
            if (hundred > 0) add(threeDigits(hundred))
        }
        return "${parts.joinToString(" ")} Only"
    }
}
