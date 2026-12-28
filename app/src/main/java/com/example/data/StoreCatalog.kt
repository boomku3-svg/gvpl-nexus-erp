package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.round

data class StoreLineItem(
    val id: String = "ln_1",
    val itemName: String = "",
    val itemCategory: String = "RAW_MATERIAL",
    val uom: String = "NOS",
    val poNo: String = "",
    val location: String = "Raw Material Area",
    val rack: String = "RM A-1",
    val heatBatchNo: String = "",
    val qty: Double = 0.0,
    val price: Double = 0.0,
    val returnable: Boolean = false,
    val remark: String = ""
)

data class BatchStockRow(
    val location: String,
    val rack: String,
    val heatBatchNo: String,
    val availableQty: Double
)

data class ItemHistoryRow(
    val id: String,
    val transTypeLabel: String,
    val docNo: String,
    val txnDate: String,
    val location: String,
    val heatBatchNo: String,
    val inward: Double,
    val outward: Double,
    val balance: Double,
    val remark: String
)

data class ItemHistoryLedger(
    val openingStock: Double,
    val totalInward: Double,
    val totalOutward: Double,
    val closingStock: Double,
    val rows: List<ItemHistoryRow>
)

data class ParsedStoreQr(
    val docNo: String,
    val heatBatchNo: String,
    val itemName: String,
    val qty: Double,
    val rack: String
)

object StoreCatalog {
    val STORE_SECTIONS = listOf(
        "STORE_LOCATION" to "Store Location",
        "STOCK_REGISTER" to "Stock Register",
        "WAREHOUSE_LEDGER" to "7-Warehouse",
        "GRN" to "GRN",
        "RM_SF_ISSUE" to "RM/SF Issue",
        "TOOL_ISSUE" to "Tool Issue",
        "INSPECTION" to "Inspection",
        "PURCHASE_REQUEST" to "Purchase Request",
        "STOCK_VERIFICATION" to "Stock Verification",
        "MANUAL_REJECTION" to "Manual Rejection",
        "OPENING_STOCK" to "Opening Stock",
        "OUT_CHALLAN" to "Out Challan",
        "CLIENT_FORGING" to "Client Forging",
        "GATE_CONTROL" to "Gate & RGP",
        "PHYSICAL_AUDIT" to "Stock Audit",
        "SCRAP_REGISTER" to "Scrap Register"
    )

    val GRN_TYPES = listOf("Purchase", "Jobwork", "Client Forging", "Return")

    fun round3(v: Double): Double = round(v * 1000.0) / 1000.0

    fun parseStoreLineItems(txn: StoreTxnRecord): List<StoreLineItem> {
        val raw = txn.lineItemsText.lines()
            .filterNot { it.trim().startsWith("@WH::") }
            .joinToString("\n")
            .trim()
        if (raw.startsWith("[")) {
            runCatching {
                val arr = JSONArray(raw)
                val list = mutableListOf<StoreLineItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("itemName").trim()
                    if (name.isBlank()) continue
                    list.add(
                        StoreLineItem(
                            id = o.optString("id").ifBlank { "ln_${i + 1}" },
                            itemName = name,
                            itemCategory = o.optString("itemCategory").ifBlank { txn.itemCategory.ifBlank { "RAW_MATERIAL" } },
                            uom = o.optString("uom").ifBlank { txn.uom.ifBlank { "NOS" } },
                            poNo = o.optString("poNo").ifBlank { txn.poNo },
                            location = o.optString("location").ifBlank { txn.location.ifBlank { "Raw Material Area" } },
                            rack = o.optString("rack").ifBlank { txn.rack.ifBlank { "RM A-1" } },
                            heatBatchNo = o.optString("heatBatchNo").ifBlank { txn.heatBatchNo },
                            qty = o.optDouble("qty", 0.0),
                            price = o.optDouble("price", 0.0),
                            returnable = o.optBoolean("returnable", txn.returnable),
                            remark = o.optString("remark")
                        )
                    )
                }
                if (list.isNotEmpty()) return list
            }
        }
        if (txn.itemName.isBlank()) return emptyList()
        return listOf(
            StoreLineItem(
                id = "ln_1",
                itemName = txn.itemName,
                itemCategory = txn.itemCategory.ifBlank { "RAW_MATERIAL" },
                uom = txn.uom.ifBlank { "NOS" },
                poNo = txn.poNo,
                location = txn.location.ifBlank { "Raw Material Area" },
                rack = txn.rack.ifBlank { "RM A-1" },
                heatBatchNo = txn.heatBatchNo,
                qty = txn.qty,
                price = txn.price,
                returnable = txn.returnable,
                remark = txn.remark
            )
        )
    }

    fun serializeStoreLineItems(lines: List<StoreLineItem>): String {
        val arr = JSONArray()
        lines.forEachIndexed { idx, ln ->
            val obj = JSONObject().apply {
                put("id", ln.id.ifBlank { "ln_${idx + 1}" })
                put("itemName", ln.itemName.trim())
                put("itemCategory", ln.itemCategory.ifBlank { "RAW_MATERIAL" })
                put("uom", ln.uom.ifBlank { "NOS" })
                put("poNo", ln.poNo.trim())
                put("location", ln.location.trim())
                put("rack", ln.rack.trim())
                put("heatBatchNo", ln.heatBatchNo.trim())
                put("qty", round3(ln.qty))
                put("price", ln.price)
                put("returnable", ln.returnable)
                put("remark", ln.remark.trim())
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun nextStoreDocNo(
        existing: List<StoreTxnRecord>,
        txnType: String,
        fy: String = FinancialYearHelper.computeIndianFy()
    ): String {
        val prefix = when (txnType) {
            "GRN" -> "GI"
            "RM_ISSUE" -> "ISU"
            "TOOL_ISSUE" -> "TIS"
            "INSPECTION" -> "IIR"
            "STOCK_VERIFICATION" -> "SV"
            "MANUAL_REJECTION" -> "REJ"
            "OPENING_STOCK" -> "OP"
            "OUT_CHALLAN" -> "OCH"
            "STORE_LOCATION" -> "LOC"
            else -> "STX"
        }
        return FinancialYearHelper.nextFyScopedDocNo(
            prefix = prefix,
            fy = fy,
            existingDocNos = existing.filter { it.txnType == txnType }.map { it.docNo }
        )
    }

    fun encodeStoreQrPayload(grn: StoreTxnRecord): String {
        val parts = listOf(
            "GVPL-GRN",
            grn.docNo.trim(),
            grn.heatBatchNo.trim().ifBlank { "NA" },
            grn.itemName.trim().take(64),
            String.format(java.util.Locale.US, "%.3f", grn.qty),
            grn.rack.ifBlank { grn.location }.ifBlank { "MAIN" }
        )
        return parts.joinToString("|")
    }

    fun parseStoreQrPayload(raw: String): ParsedStoreQr? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                val obj = org.json.JSONObject(trimmed)
                return ParsedStoreQr(
                    docNo = obj.optString("docNo", obj.optString("prcNo", obj.optString("challanNo", ""))),
                    heatBatchNo = obj.optString("heatBatchNo", obj.optString("heatNo", obj.optString("batchNo", ""))),
                    itemName = obj.optString("itemName", obj.optString("productName", "")),
                    qty = obj.optDouble("qty", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                    rack = obj.optString("rack", obj.optString("location", ""))
                )
            } catch (_: Exception) {
                // ignore
            }
        }
        val segs = trimmed.split("|")
        if (segs.size >= 4 && (segs[0].equals("GVPL-GRN", ignoreCase = true) || segs[0].equals("GVPL", ignoreCase = true))) {
            val heatRaw = segs.getOrNull(2).orEmpty().trim()
            return ParsedStoreQr(
                docNo = segs.getOrNull(1).orEmpty().trim(),
                heatBatchNo = if (heatRaw == "-" || heatRaw.equals("NA", ignoreCase = true)) "" else heatRaw,
                itemName = segs.getOrNull(3).orEmpty().trim(),
                qty = segs.getOrNull(4)?.toDoubleOrNull() ?: 0.0,
                rack = segs.getOrNull(5).orEmpty().trim()
            )
        }
        if (trimmed.startsWith("BIN:", ignoreCase = true) || trimmed.startsWith("RACK:", ignoreCase = true)) {
            val rackVal = trimmed.substringAfter(":").trim()
            return ParsedStoreQr(docNo = rackVal, heatBatchNo = "", itemName = "", qty = 0.0, rack = rackVal)
        }
        return ParsedStoreQr(docNo = trimmed, heatBatchNo = trimmed, itemName = trimmed, qty = 0.0, rack = "")
    }

    fun computeBatchStockForItem(itemName: String, txns: List<StoreTxnRecord>): List<BatchStockRow> {
        val target = itemName.trim().lowercase()
        if (target.isBlank()) return emptyList()
        val buckets = linkedMapOf<String, BatchStockRow>()
        fun addDelta(loc: String, rack: String, batch: String, delta: Double) {
            val l = loc.ifBlank { "Main Store" }
            val r = rack.ifBlank { "RM A-1" }
            val b = batch.ifBlank { "DEFAULT" }
            val key = "${l.lowercase()}|${r.lowercase()}|${b.lowercase()}"
            val cur = buckets[key]
            val next = round3((cur?.availableQty ?: 0.0) + delta)
            buckets[key] = BatchStockRow(l, r, b, next)
        }
        txns.forEach { t ->
            if (t.txnType == "STORE_LOCATION") return@forEach
            if (t.txnType == "INSPECTION") {
                if (t.status.equals("COMPLETED", ignoreCase = true) && t.itemName.trim().equals(target, ignoreCase = true)) {
                    val hasLinkedGrnWithAccepted = txns.any { g ->
                        g.txnType == "GRN" &&
                            (g.docNo.equals(t.challanInvNo, ignoreCase = true) || g.id == t.id) &&
                            g.acceptedQty > 0.0
                    }
                    val nonOk = (t.rejectedQty + t.missedQty + t.scrapQty).coerceAtLeast(0.0)
                    if (!hasLinkedGrnWithAccepted && nonOk > 0.0) {
                        addDelta(t.location, t.rack, t.heatBatchNo, -nonOk)
                    }
                }
                return@forEach
            }
            val lines = parseStoreLineItems(t)
            var remainingRet = if (t.txnType == "OUT_CHALLAN" || t.txnType == "RM_ISSUE" || t.txnType == "TOOL_ISSUE") t.returnQty else 0.0
            lines.forEach { ln ->
                val retHere = if (t.txnType == "OUT_CHALLAN" || t.txnType == "RM_ISSUE" || t.txnType == "TOOL_ISSUE") {
                    minOf(ln.qty, remainingRet).also { used ->
                        remainingRet = (remainingRet - used).coerceAtLeast(0.0)
                    }
                } else 0.0
                if (!ln.itemName.trim().equals(target, ignoreCase = true)) return@forEach
                when (t.txnType) {
                    "GRN" -> {
                        val isQuarantined = t.status.equals("PENDING", ignoreCase = true) && t.acceptedQty <= 0.0
                        if (!isQuarantined) {
                            val okQty = if (t.acceptedQty > 0.0 && lines.size <= 1) t.acceptedQty else ln.qty
                            addDelta(t.location.ifBlank { ln.location }, t.rack.ifBlank { ln.rack }, ln.heatBatchNo, okQty)
                        }
                    }
                    "OPENING_STOCK" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, ln.qty)
                    "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN" -> {
                        val stUp = t.status.uppercase()
                        if (stUp in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED", "REVERSED")) return@forEach
                        val netOut = (ln.qty - retHere).coerceAtLeast(0.0)
                        addDelta(ln.location, ln.rack, ln.heatBatchNo, -netOut)
                    }
                    "MANUAL_REJECTION" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, -ln.qty)
                    "STOCK_VERIFICATION" -> {
                        if (StoreValidation.isStockVerificationPosted(t)) {
                            addDelta(ln.location, ln.rack, ln.heatBatchNo, ln.qty - t.stockBefore)
                        }
                    }
                    "STOCK_ADJUSTMENT" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, ln.qty)
                }
            }
        }
        return buckets.values.filter { abs(it.availableQty) > 0.0001 }.sortedByDescending { it.availableQty }
    }

    fun computeItemHistoryLedger(itemName: String, txns: List<StoreTxnRecord>): ItemHistoryLedger {
        val target = itemName.trim().lowercase()
        if (target.isBlank()) return ItemHistoryLedger(0.0, 0.0, 0.0, 0.0, emptyList())

        var opening = 0.0
        var totalIn = 0.0
        var totalOut = 0.0
        var running = 0.0
        val rows = mutableListOf<ItemHistoryRow>()

        val sorted = txns.filter { it.txnType != "STORE_LOCATION" }
            .sortedBy { Phase4Engines.parseDateMillis(it.txnDate) ?: 0L }

        sorted.forEach { t ->
            if (t.txnType == "GRN" && t.status.equals("PENDING", ignoreCase = true) && t.acceptedQty <= 0.0) {
                return@forEach
            }
            if (t.txnType == "INSPECTION") {
                if (t.status.equals("COMPLETED", ignoreCase = true) && t.itemName.trim().equals(target, ignoreCase = true)) {
                    val hasLinkedGrnWithAccepted = txns.any { g ->
                        g.txnType == "GRN" &&
                            (g.docNo.equals(t.challanInvNo, ignoreCase = true) || g.id == t.id) &&
                            g.acceptedQty > 0.0
                    }
                    val nonOk = (t.rejectedQty + t.missedQty + t.scrapQty).coerceAtLeast(0.0)
                    if (!hasLinkedGrnWithAccepted && nonOk > 0.0) {
                        totalOut = round3(totalOut + nonOk)
                        running = round3(running - nonOk)
                        rows.add(
                            ItemHistoryRow(
                                id = "${t.id}_ins",
                                transTypeLabel = "Store Inspection (Rej/Miss/Scrap)",
                                docNo = t.docNo,
                                txnDate = t.txnDate,
                                location = t.rack.ifBlank { t.location },
                                heatBatchNo = t.heatBatchNo.ifBlank { "-" },
                                inward = 0.0,
                                outward = nonOk,
                                balance = running,
                                remark = t.remark
                            )
                        )
                    }
                }
                return@forEach
            }
            val lines = parseStoreLineItems(t)
            var remainingRet = if (t.txnType == "OUT_CHALLAN" || t.txnType == "RM_ISSUE" || t.txnType == "TOOL_ISSUE") t.returnQty else 0.0
            lines.forEachIndexed { idx, ln ->
                val retHere = if (t.txnType == "OUT_CHALLAN" || t.txnType == "RM_ISSUE" || t.txnType == "TOOL_ISSUE") {
                    minOf(ln.qty, remainingRet).also { used ->
                        remainingRet = (remainingRet - used).coerceAtLeast(0.0)
                    }
                } else 0.0
                if (!ln.itemName.trim().equals(target, ignoreCase = true)) return@forEachIndexed
                var inward = 0.0
                var outward = 0.0
                val label = when (t.txnType) {
                    "OPENING_STOCK" -> {
                        opening = round3(opening + ln.qty)
                        inward = ln.qty
                        "Opening Stock"
                    }
                    "GRN" -> {
                        inward = if (t.acceptedQty > 0.0 && lines.size <= 1) t.acceptedQty else ln.qty
                        "Gate Inward (GRN)"
                    }
                    "RM_ISSUE" -> {
                        val stUp = t.status.uppercase()
                        if (stUp in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED")) return@forEachIndexed
                        outward = ln.qty
                        inward = retHere
                        "RM/SF Issue"
                    }
                    "TOOL_ISSUE" -> {
                        val stUp = t.status.uppercase()
                        if (stUp in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED", "REVERSED")) return@forEachIndexed
                        outward = ln.qty
                        inward = retHere
                        "Tool Issue"
                    }
                    "MANUAL_REJECTION" -> {
                        outward = ln.qty
                        "Manual Rejection"
                    }
                    "OUT_CHALLAN" -> {
                        val stUp = t.status.uppercase()
                        if (stUp in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED", "REVERSED")) return@forEachIndexed
                        outward = ln.qty
                        inward = retHere
                        "Out Challan"
                    }
                    "STOCK_VERIFICATION" -> {
                        if (!StoreValidation.isStockVerificationPosted(t)) return@forEachIndexed
                        val diff = round3(ln.qty - t.stockBefore)
                        if (diff >= 0) inward = diff else outward = abs(diff)
                        "Stock Verification"
                    }
                    "STOCK_ADJUSTMENT" -> {
                        val diff = round3(ln.qty)
                        if (diff >= 0) inward = diff else outward = abs(diff)
                        "Stock Audit Adjustment"
                    }
                    else -> t.txnType
                }
                totalIn = round3(totalIn + inward)
                totalOut = round3(totalOut + outward)
                running = round3(running + inward - outward)
                rows.add(
                    ItemHistoryRow(
                        id = "${t.id}_$idx",
                        transTypeLabel = label,
                        docNo = t.docNo,
                        txnDate = t.txnDate,
                        location = ln.rack.ifBlank { ln.location },
                        heatBatchNo = ln.heatBatchNo.ifBlank { "-" },
                        inward = inward,
                        outward = outward,
                        balance = running,
                        remark = ln.remark.ifBlank { t.remark }
                    )
                )
            }
        }
        return ItemHistoryLedger(opening, totalIn, totalOut, running, rows)
    }

    fun authenticGvplStoreDefaults(): List<StoreTxnRecord> = listOf(
        StoreTxnRecord(
            txnType = "STORE_LOCATION",
            docNo = "LOC/26-27/1",
            txnDate = "01-04-2026",
            itemName = "Main Store",
            itemCategory = "General Store",
            location = "General Store",
            rack = "MS-A1",
            finalStore = true,
            status = "ACTIVE",
            remark = "Finished valves, hardware & dispatch store"
        ),
        StoreTxnRecord(
            txnType = "STORE_LOCATION",
            docNo = "LOC/26-27/2",
            txnDate = "01-04-2026",
            itemName = "Raw Material",
            itemCategory = "Raw Material Area",
            location = "Raw Material Area",
            rack = "RM A-1",
            finalStore = false,
            status = "ACTIVE",
            remark = "Heat-traceable castings & bar stock yard"
        ),
        StoreTxnRecord(
            txnType = "STORE_LOCATION",
            docNo = "LOC/26-27/3",
            txnDate = "01-04-2026",
            itemName = "Tool Crib",
            itemCategory = "Tooling Store",
            location = "Tooling Store",
            rack = "TC-01",
            finalStore = false,
            status = "ACTIVE",
            remark = "CNC inserts, gauges & cutting tools"
        ),
        StoreTxnRecord(
            txnType = "OPENING_STOCK",
            docNo = "OP/26-27/1",
            txnDate = "01-04-2026",
            itemName = "25MM GLOBE BODY 800# A105",
            itemCategory = "RAW_MATERIAL",
            uom = "NOS",
            location = "Raw Material Area",
            rack = "RM A-1",
            heatBatchNo = "OP-A105-01",
            qty = 120.0,
            price = 640.0,
            status = "COMPLETED",
            remark = "FY 26-27 Opening Balance"
        ),
        StoreTxnRecord(
            txnType = "GRN",
            docNo = "GI/26-27/6",
            txnDate = "08-12-2026",
            grnType = "Purchase",
            partyName = "NEON TECHNOCAST PVT.LTD.",
            poNo = "PO/26-27/6",
            challanInvNo = "NT/26-27/412",
            challanInvDate = "08-12-2026",
            itemName = "25MM GLOBE BODY 800# CF8M",
            itemCategory = "RAW_MATERIAL",
            uom = "NOS",
            location = "Raw Material Area",
            rack = "RM A-1",
            heatBatchNo = "CL001",
            qty = 250.0,
            price = 790.0,
            status = "COMPLETED",
            remark = "MTC verified with heat CL001"
        ),
        StoreTxnRecord(
            txnType = "GRN",
            docNo = "GI/26-27/8",
            txnDate = "11-12-2026",
            grnType = "Purchase",
            partyName = "NEON TECHNOCAST PVT.LTD.",
            poNo = "PO/26-27/6",
            challanInvNo = "NT/26-27/429",
            challanInvDate = "11-12-2026",
            itemName = "25MM GLOBE PLUG 800# CF8M",
            itemCategory = "RAW_MATERIAL",
            uom = "NOS",
            location = "Raw Material Area",
            rack = "RM A-1",
            heatBatchNo = "CL002",
            qty = 500.0,
            price = 320.0,
            status = "COMPLETED",
            remark = "Official GVPL GRN-8 / QC Ok batch CL002"
        ),
        StoreTxnRecord(
            txnType = "INSPECTION",
            docNo = "IIR/26-27/8",
            txnDate = "11-12-2026",
            grnType = "Purchase",
            partyName = "NEON TECHNOCAST PVT.LTD.",
            poNo = "PO/26-27/6",
            challanInvNo = "GI/26-27/8",
            challanInvDate = "11-12-2026",
            itemName = "25MM GLOBE PLUG 800# CF8M",
            itemCategory = "RAW_MATERIAL",
            uom = "NOS",
            location = "Raw Material Area",
            rack = "RM A-1",
            heatBatchNo = "CL002",
            qty = 500.0,
            acceptedQty = 500.0,
            rejectedQty = 0.0,
            status = "COMPLETED",
            remark = "QC Ok — Dimension & PMI verified"
        )
    )

    // ---------------- PURE KOTLIN OFFLINE QR CODE SVG GENERATOR (VERSIONS 1-8, ECC L) ----------------
    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGenPoly(ecCount: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until ecCount) {
            val next = IntArray(poly.size + 1)
            val factor = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], factor)
            }
            poly = next
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGenPoly(ecCount)
        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = b xor rem[0]
            for (i in 0 until ecCount - 1) rem[i] = rem[i + 1]
            rem[ecCount - 1] = 0
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
        return rem
    }

    private data class QrVersionSpec(val v: Int, val totalCw: Int, val ecPerBlock: Int, val blocks: Int, val align: IntArray)

    private val QR_VERSIONS = listOf(
        QrVersionSpec(1, 26, 7, 1, intArrayOf()),
        QrVersionSpec(2, 44, 10, 1, intArrayOf(6, 18)),
        QrVersionSpec(3, 70, 15, 1, intArrayOf(6, 22)),
        QrVersionSpec(4, 100, 20, 1, intArrayOf(6, 26)),
        QrVersionSpec(5, 134, 26, 1, intArrayOf(6, 30)),
        QrVersionSpec(6, 172, 18, 2, intArrayOf(6, 34)),
        QrVersionSpec(7, 196, 20, 2, intArrayOf(6, 22, 38)),
        QrVersionSpec(8, 242, 24, 2, intArrayOf(6, 24, 42))
    )

    private fun computeFormatBits(eccLevelBits: Int, mask: Int): Int {
        val data = (eccLevelBits shl 3) or (mask and 7)
        var rem = data shl 10
        val gen = 0x537
        for (i in 14 downTo 10) {
            if (((rem ushr i) and 1) != 0) rem = rem xor (gen shl (i - 10))
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun applyQrMask(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
    }

    private fun scoreQrMatrix(grid: Array<BooleanArray>): Int {
        val n = grid.size
        var penalty = 0
        for (r in 0 until n) {
            var runLen = 1
            var cur = grid[r][0]
            for (c in 1 until n) {
                if (grid[r][c] == cur) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                } else {
                    runLen = 1
                    cur = grid[r][c]
                }
            }
        }
        for (c in 0 until n) {
            var runLen = 1
            var cur = grid[0][c]
            for (r in 1 until n) {
                if (grid[r][c] == cur) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                } else {
                    runLen = 1
                    cur = grid[r][c]
                }
            }
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = grid[r][c]
                if (v == grid[r][c + 1] && v == grid[r + 1][c] && v == grid[r + 1][c + 1]) {
                    penalty += 3
                }
            }
        }
        var dark = 0
        for (r in 0 until n) for (c in 0 until n) if (grid[r][c]) dark++
        val pct = (dark * 100) / (n * n)
        penalty += (abs(pct - 50) / 5) * 10
        return penalty
    }

    fun generateQrMatrix(text: String): Array<BooleanArray> {
        val raw = text.ifBlank { "GVPL" }.toByteArray(Charsets.UTF_8)
        val bytes = if (raw.size > 192) raw.copyOf(192) else raw
        val spec = QR_VERSIONS.firstOrNull { (it.totalCw - it.ecPerBlock * it.blocks) >= bytes.size + 2 }
            ?: QR_VERSIONS.last()
        val dataCap = spec.totalCw - spec.ecPerBlock * spec.blocks
        val usable = if (bytes.size > dataCap - 2) bytes.copyOf((dataCap - 2).coerceAtLeast(1)) else bytes

        val bits = ArrayList<Int>(dataCap * 8)
        fun pushBits(value: Int, len: Int) {
            for (i in len - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        pushBits(0b0100, 4) // Byte mode
        pushBits(usable.size, 8)
        for (b in usable) pushBits(b.toInt() and 0xFF, 8)
        repeat(minOf(4, dataCap * 8 - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val dataCw = IntArray(dataCap)
        var cwIdx = 0
        var i = 0
        while (i < bits.size && cwIdx < dataCap) {
            var v = 0
            for (k in 0 until 8) v = (v shl 1) or bits[i + k]
            dataCw[cwIdx++] = v
            i += 8
        }
        val pad = intArrayOf(0xEC, 0x11)
        var p = 0
        while (cwIdx < dataCap) {
            dataCw[cwIdx++] = pad[p++ and 1]
        }

        // Split blocks & RS ECC
        val blockSize = dataCap / spec.blocks
        val dataBlocks = Array(spec.blocks) { b ->
            val start = b * blockSize
            val end = if (b == spec.blocks - 1) dataCap else start + blockSize
            dataCw.copyOfRange(start, end)
        }
        val ecBlocks = Array(spec.blocks) { b -> rsRemainder(dataBlocks[b], spec.ecPerBlock) }
        val codewords = ArrayList<Int>(spec.totalCw)
        val maxDataLen = dataBlocks.maxOf { it.size }
        for (j in 0 until maxDataLen) {
            for (b in 0 until spec.blocks) {
                if (j < dataBlocks[b].size) codewords.add(dataBlocks[b][j])
            }
        }
        for (j in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) codewords.add(ecBlocks[b][j])
        }

        val n = 17 + 4 * spec.v
        val baseMod = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                baseMod[r][c] = dark
                reserved[r][c] = true
            }
        }

        fun drawFinder(tr: Int, tc: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = tr + dr
                    val c = tc + dc
                    if (r !in 0 until n || c !in 0 until n) continue
                    val dark = dr in 0..6 && dc in 0..6 &&
                        (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                    setFunc(r, c, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        for (k in 8 until n - 8) {
            setFunc(6, k, k % 2 == 0)
            setFunc(k, 6, k % 2 == 0)
        }
        setFunc(4 * spec.v + 9, 8, true)

        for (r in spec.align) {
            for (c in spec.align) {
                if (reserved[r][c]) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = maxOf(abs(dr), abs(dc)) != 1
                        setFunc(r + dr, c + dc, dark)
                    }
                }
            }
        }

        for (k in 0..8) {
            if (k != 6) {
                setFunc(8, k, false)
                setFunc(k, 8, false)
            }
        }
        for (k in n - 8 until n) {
            setFunc(8, k, false)
            setFunc(k, 8, false)
        }
        setFunc(4 * spec.v + 9, 8, true)

        if (spec.v >= 7) {
            val verBits = if (spec.v == 7) 0x07C94 else 0x085BC
            for (k in 0 until 18) {
                val dark = ((verBits ushr k) and 1) == 1
                val r = k / 3
                val c = n - 11 + (k % 3)
                setFunc(r, c, dark)
                setFunc(c, r, dark)
            }
        }

        val totalBits = codewords.size * 8
        var bestGrid: Array<BooleanArray>? = null
        var bestScore = Int.MAX_VALUE

        for (mask in 0..7) {
            val mod = Array(n) { r -> baseMod[r].copyOf() }
            var bitStreamIdx = 0
            var col = n - 1
            var upward = true
            while (col > 0) {
                if (col == 6) col--
                for (step in 0 until n) {
                    val r = if (upward) n - 1 - step else step
                    for (dx in 0..1) {
                        val c = col - dx
                        if (!reserved[r][c]) {
                            val bit = if (bitStreamIdx < totalBits) {
                                val cw = codewords[bitStreamIdx ushr 3]
                                ((cw ushr (7 - (bitStreamIdx and 7))) and 1) == 1
                            } else false
                            bitStreamIdx++
                            mod[r][c] = bit xor applyQrMask(mask, r, c)
                        }
                    }
                }
                upward = !upward
                col -= 2
            }

            val formatBits = computeFormatBits(0b01, mask)
            for (k in 0..5) mod[8][k] = ((formatBits ushr (14 - k)) and 1) == 1
            mod[8][7] = ((formatBits ushr 8) and 1) == 1
            mod[8][8] = ((formatBits ushr 7) and 1) == 1
            mod[7][8] = ((formatBits ushr 6) and 1) == 1
            for (k in 0..5) mod[5 - k][8] = ((formatBits ushr (5 - k)) and 1) == 1
            for (k in 0..6) mod[n - 1 - k][8] = ((formatBits ushr (14 - k)) and 1) == 1
            for (k in 0..7) mod[8][n - 8 + k] = ((formatBits ushr (7 - k)) and 1) == 1

            val score = scoreQrMatrix(mod)
            if (score < bestScore) {
                bestScore = score
                bestGrid = mod
            }
        }
        return bestGrid ?: baseMod
    }

    fun generateQrSvg(text: String, sizePx: Int = 210): String {
        val mod = generateQrMatrix(text)
        val n = mod.size
        val quiet = 4
        val dim = n + quiet * 2
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="$sizePx" height="$sizePx" viewBox="0 0 $dim $dim" shape-rendering="crispEdges">""")
        sb.append("""<rect width="$dim" height="$dim" fill="#FFFFFF"/>""")
        sb.append("""<path fill="#000000" d="""")
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (mod[r][c]) {
                    sb.append("M${c + quiet},${r + quiet}h1v1h-1z")
                }
            }
        }
        sb.append(""""/></svg>""")
        return sb.toString()
    }

    // Genuine ISO/IEC 15417 Code 128B patterns (codes 0..106)
    private val CODE128_PATTERNS = arrayOf(
        "212222","222122","222221","121223","121322","131222","122213","122312","132212","221213",
        "221312","231212","112232","122132","122231","113222","123122","123221","223211","221132",
        "221231","213212","223112","312131","311222","321122","321221","312212","322112","322211",
        "212123","212321","232121","111323","131123","131321","112313","132113","132311","211313",
        "231113","231311","112133","112331","132131","113123","113321","133121","313121","211331",
        "231131","213113","213311","213131","311123","311321","331121","312113","312311","332111",
        "314111","221411","431111","111224","111422","121124","121421","141122","141221","112214",
        "112412","122114","122411","142112","142211","241211","221114","413111","241112","134111",
        "111242","121142","121241","114212","124112","124211","411212","421112","421211","212141",
        "214121","412121","111143","111341","131141","114113","114311","411113","411311","113141",
        "114131","311141","411131","211412","211214","211232","2331112"
    )

    fun generateCode128Svg(text: String, widthPx: Int = 210, heightPx: Int = 28): String {
        val clean = text.filter { it.code in 32..126 }.take(32).ifBlank { "GVPL" }
        val codes = ArrayList<Int>(clean.length + 3)
        codes.add(104) // Start B
        var checksum = 104
        clean.forEachIndexed { idx, ch ->
            val v = ch.code - 32
            codes.add(v)
            checksum += (idx + 1) * v
        }
        codes.add(checksum % 103)
        codes.add(106) // Stop

        val quiet = 10
        var x = quiet
        val rects = StringBuilder()
        for (code in codes) {
            val pat = CODE128_PATTERNS.getOrElse(code) { CODE128_PATTERNS[0] }
            for (i in pat.indices) {
                val w = pat[i].digitToIntOrNull() ?: 1
                if (i % 2 == 0) {
                    rects.append("<rect x='$x' y='0' width='$w' height='$heightPx' fill='#000000'/>")
                }
                x += w
            }
        }
        val total = x + quiet
        return "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $total $heightPx' width='$widthPx' height='$heightPx' preserveAspectRatio='none' shape-rendering='crispEdges'><rect width='$total' height='$heightPx' fill='#FFFFFF'/>$rects</svg>"
    }
}
