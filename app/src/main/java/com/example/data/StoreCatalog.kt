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
        val raw = txn.lineItemsText.trim()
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
        val segs = trimmed.split("|")
        if (segs.size >= 4 && segs[0].equals("GVPL-GRN", ignoreCase = true)) {
            return ParsedStoreQr(
                docNo = segs.getOrNull(1).orEmpty(),
                heatBatchNo = segs.getOrNull(2).orEmpty(),
                itemName = segs.getOrNull(3).orEmpty(),
                qty = segs.getOrNull(4)?.toDoubleOrNull() ?: 0.0,
                rack = segs.getOrNull(5).orEmpty()
            )
        }
        return ParsedStoreQr(docNo = trimmed, heatBatchNo = trimmed, itemName = "", qty = 0.0, rack = "")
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
            if (t.txnType == "STORE_LOCATION" || t.txnType == "INSPECTION") return@forEach
            val lines = parseStoreLineItems(t)
            lines.forEach { ln ->
                if (!ln.itemName.trim().equals(target, ignoreCase = true)) return@forEach
                when (t.txnType) {
                    "GRN", "OPENING_STOCK" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, ln.qty)
                    "RM_ISSUE", "TOOL_ISSUE" -> {
                        addDelta(ln.location, ln.rack, ln.heatBatchNo, -ln.qty)
                        if (t.returnQty > 0.0) addDelta(ln.location, ln.rack, ln.heatBatchNo, t.returnQty)
                    }
                    "MANUAL_REJECTION", "OUT_CHALLAN" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, -ln.qty)
                    "STOCK_VERIFICATION" -> addDelta(ln.location, ln.rack, ln.heatBatchNo, ln.qty - t.stockBefore)
                }
            }
        }
        return buckets.values.filter { it.availableQty > 0.0001 }.sortedByDescending { it.availableQty }
    }

    fun computeItemHistoryLedger(itemName: String, txns: List<StoreTxnRecord>): ItemHistoryLedger {
        val target = itemName.trim().lowercase()
        if (target.isBlank()) return ItemHistoryLedger(0.0, 0.0, 0.0, 0.0, emptyList())

        var opening = 0.0
        var totalIn = 0.0
        var totalOut = 0.0
        var running = 0.0
        val rows = mutableListOf<ItemHistoryRow>()

        val sorted = txns.filter { it.txnType != "STORE_LOCATION" && it.txnType != "INSPECTION" }
            .sortedBy { it.txnDate }

        sorted.forEach { t ->
            val lines = parseStoreLineItems(t)
            lines.forEachIndexed { idx, ln ->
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
                        inward = ln.qty
                        "Gate Inward (GRN)"
                    }
                    "RM_ISSUE" -> {
                        outward = ln.qty
                        if (t.returnQty > 0.0) inward = t.returnQty
                        "RM/SF Issue"
                    }
                    "TOOL_ISSUE" -> {
                        outward = ln.qty
                        if (t.returnQty > 0.0) inward = t.returnQty
                        "Tool Issue"
                    }
                    "MANUAL_REJECTION" -> {
                        outward = ln.qty
                        "Manual Rejection"
                    }
                    "OUT_CHALLAN" -> {
                        outward = ln.qty
                        "Out Challan"
                    }
                    "STOCK_VERIFICATION" -> {
                        val diff = round3(ln.qty - t.stockBefore)
                        if (diff >= 0) inward = diff else outward = abs(diff)
                        "Stock Verification"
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

    fun generateQrSvg(text: String, sizePx: Int = 210): String {
        val bytes = text.toByteArray(Charsets.UTF_8).let { if (it.size > 180) it.copyOf(180) else it }
        val spec = QR_VERSIONS.firstOrNull { (it.totalCw - it.ecPerBlock * it.blocks) >= bytes.size + 3 }
            ?: QR_VERSIONS.last()
        val dataCap = spec.totalCw - spec.ecPerBlock * spec.blocks
        val bits = ArrayList<Int>(dataCap * 8)
        fun pushBits(value: Int, len: Int) {
            for (i in len - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        pushBits(0b0100, 4) // Byte mode
        pushBits(bytes.size, 8)
        for (b in bytes) pushBits(b.toInt() and 0xFF, 8)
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
        val mod = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                mod[r][c] = dark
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

        // Reserve format info (ECC L = 01, Mask 0 = 000 -> format bits 111011111000100)
        val formatBits = 0b111011111000100
        for (k in 0..5) setFunc(8, k, ((formatBits ushr (14 - k)) and 1) == 1)
        setFunc(8, 7, ((formatBits ushr 8) and 1) == 1)
        setFunc(8, 8, ((formatBits ushr 7) and 1) == 1)
        setFunc(7, 8, ((formatBits ushr 6) and 1) == 1)
        for (k in 0..5) setFunc(5 - k, 8, ((formatBits ushr (5 - k)) and 1) == 1)
        for (k in 0..6) setFunc(n - 1 - k, 8, ((formatBits ushr (14 - k)) and 1) == 1)
        for (k in 0..7) setFunc(8, n - 8 + k, ((formatBits ushr (7 - k)) and 1) == 1)

        // Reserve version info for v >= 7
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

        // Place data bits with Mask 0: (r + c) % 2 == 0
        var bitStreamIdx = 0
        val totalBits = codewords.size * 8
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
                        val mask = ((r + c) % 2 == 0)
                        mod[r][c] = bit xor mask
                    }
                }
            }
            upward = !upward
            col -= 2
        }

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
}
