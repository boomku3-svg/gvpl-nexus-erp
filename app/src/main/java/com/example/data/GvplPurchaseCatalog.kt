package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToLong

data class PurchaseLineItem(
    val id: String = "ln_1",
    val itemType: String = "Raw Material",
    val itemName: String = "",
    val hsnCode: String = "",
    val materialGrade: String = "",
    val uom: String = "NOS",
    val qty: Double = 0.0,
    val receiveQty: Double = 0.0,
    val rate: Double = 0.0,
    val discountPercent: Double = 0.0,
    val gstPercent: Double = 18.0,
    val deliveryDate: String = "",
    val remark: String = "",
    val shortClosed: Boolean = false
)

data class CalculatedLineAmounts(
    val grossAmount: Double,
    val discountAmount: Double,
    val taxableAmount: Double,
    val cgstPercent: Double,
    val sgstPercent: Double,
    val igstPercent: Double,
    val cgstAmount: Double,
    val sgstAmount: Double,
    val igstAmount: Double,
    val netAmount: Double
)

data class PurchaseTotalsSummary(
    val totalQty: Double,
    val totalReceiveQty: Double,
    val totalPendingQty: Double,
    val subTotal: Double,
    val discountTotal: Double,
    val cgstTotal: Double,
    val sgstTotal: Double,
    val igstTotal: Double,
    val taxTotal: Double,
    val tcsPercent: Double,
    val tcsAmount: Double,
    val tdsPercent: Double,
    val tdsAmount: Double,
    val rawTotal: Double,
    val roundOff: Double,
    val netAmount: Double,
    val effectiveCgstPercent: Double,
    val effectiveSgstPercent: Double,
    val effectiveIgstPercent: Double,
    val amountInWords: String
)

object GvplPurchaseCatalog {

    val PURCHASE_ITEM_TYPES = listOf(
        "Raw Material",
        "Semi Finish",
        "Finish Goods",
        "Consumable",
        "Packing Material",
        "Machineries",
        "Gauges & Instruments"
    )

    val PURCHASE_UOM_OPTIONS = listOf(
        "NOS", "KGS", "MTR", "SET", "PCS", "BOX", "LTR", "TON", "PAIR"
    )

    const val DEFAULT_DELIVERY_ADDRESS =
        "Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.-360024"
    const val DEFAULT_DELIVERY_PINCODE = "360024"

    fun round2(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return round(value * 100.0) / 100.0
    }

    fun isInterstateTransaction(
        companyGstin: String?,
        partyGstin: String?,
        partyState: String? = null
    ): Boolean {
        val cCode = (companyGstin ?: "24").trim().take(2)
        val pGstin = (partyGstin ?: "").trim()
        if (pGstin.length >= 2 && pGstin[0].isDigit() && pGstin[1].isDigit() &&
            cCode.length == 2 && cCode[0].isDigit() && cCode[1].isDigit()
        ) {
            return pGstin.take(2) != cCode
        }
        val st = (partyState ?: "").trim().lowercase(Locale.ROOT)
        if (st.isNotBlank() && st != "gujarat") {
            return true
        }
        return false
    }

    fun calculateLineAmounts(
        line: PurchaseLineItem,
        isInterstate: Boolean
    ): CalculatedLineAmounts {
        val qty = line.qty.coerceAtLeast(0.0)
        val rate = line.rate.coerceAtLeast(0.0)
        val discPct = line.discountPercent.coerceIn(0.0, 100.0)
        val gstPct = line.gstPercent.coerceIn(0.0, 100.0)

        val gross = round2(qty * rate)
        val discAmt = round2((gross * discPct) / 100.0)
        val taxable = round2((gross - discAmt).coerceAtLeast(0.0))

        val cgstPct = if (isInterstate) 0.0 else round2(gstPct / 2.0)
        val sgstPct = if (isInterstate) 0.0 else round2(gstPct / 2.0)
        val igstPct = if (isInterstate) round2(gstPct) else 0.0

        val cgstAmt = round2((taxable * cgstPct) / 100.0)
        val sgstAmt = round2((taxable * sgstPct) / 100.0)
        val igstAmt = round2((taxable * igstPct) / 100.0)
        val net = round2(taxable + cgstAmt + sgstAmt + igstAmt)

        return CalculatedLineAmounts(
            grossAmount = gross,
            discountAmount = discAmt,
            taxableAmount = taxable,
            cgstPercent = cgstPct,
            sgstPercent = sgstPct,
            igstPercent = igstPct,
            cgstAmount = cgstAmt,
            sgstAmount = sgstAmt,
            igstAmount = igstAmt,
            netAmount = net
        )
    }

    fun calculatePurchaseTotals(
        lines: List<PurchaseLineItem>,
        isInterstate: Boolean,
        tcsPercent: Double = 0.0,
        tdsPercent: Double = 0.0
    ): PurchaseTotalsSummary {
        var totalQty = 0.0
        var totalReceiveQty = 0.0
        var subTotal = 0.0
        var discountTotal = 0.0
        var cgstTotal = 0.0
        var sgstTotal = 0.0
        var igstTotal = 0.0

        lines.forEach { line ->
            val qty = line.qty.coerceAtLeast(0.0)
            val recv = line.receiveQty.coerceIn(0.0, qty)
            val calc = calculateLineAmounts(line, isInterstate)
            totalQty += qty
            totalReceiveQty += recv
            subTotal += calc.taxableAmount
            discountTotal += calc.discountAmount
            cgstTotal += calc.cgstAmount
            sgstTotal += calc.sgstAmount
            igstTotal += calc.igstAmount
        }

        subTotal = round2(subTotal)
        discountTotal = round2(discountTotal)
        cgstTotal = round2(cgstTotal)
        sgstTotal = round2(sgstTotal)
        igstTotal = round2(igstTotal)

        val taxTotal = round2(cgstTotal + sgstTotal + igstTotal)
        val safeTcs = tcsPercent.coerceIn(0.0, 100.0)
        val safeTds = tdsPercent.coerceIn(0.0, 100.0)
        val tcsAmt = round2(((subTotal + taxTotal) * safeTcs) / 100.0)
        val tdsAmt = round2((subTotal * safeTds) / 100.0)

        val rawTotal = round2(subTotal + taxTotal + tcsAmt - tdsAmt)
        val roundedGrand = rawTotal.roundToLong().toDouble()
        val roundOff = round2(roundedGrand - rawTotal)
        val netAmount = round2(rawTotal + roundOff)

        val firstGst = lines.firstOrNull()?.gstPercent ?: 18.0
        val effCgst = if (isInterstate) 0.0 else round2(firstGst / 2.0)
        val effSgst = if (isInterstate) 0.0 else round2(firstGst / 2.0)
        val effIgst = if (isInterstate) round2(firstGst) else 0.0

        return PurchaseTotalsSummary(
            totalQty = round2(totalQty),
            totalReceiveQty = round2(totalReceiveQty),
            totalPendingQty = round2((totalQty - totalReceiveQty).coerceAtLeast(0.0)),
            subTotal = subTotal,
            discountTotal = discountTotal,
            cgstTotal = cgstTotal,
            sgstTotal = sgstTotal,
            igstTotal = igstTotal,
            taxTotal = taxTotal,
            tcsPercent = safeTcs,
            tcsAmount = tcsAmt,
            tdsPercent = safeTds,
            tdsAmount = tdsAmt,
            rawTotal = rawTotal,
            roundOff = roundOff,
            netAmount = netAmount,
            effectiveCgstPercent = effCgst,
            effectiveSgstPercent = effSgst,
            effectiveIgstPercent = effIgst,
            amountInWords = numberToIndianRupeesWords(netAmount)
        )
    }

    fun parsePurchaseLineItems(doc: PurchaseDocRecord): List<PurchaseLineItem> {
        val raw = doc.lineItemsText.trim()
        if (raw.startsWith("[")) {
            try {
                val arr = JSONArray(raw)
                if (arr.length() > 0) {
                    val fallbackGst = (doc.cgstPercent + doc.sgstPercent + doc.igstPercent).let {
                        if (it > 0.0) it else 18.0
                    }
                    return (0 until arr.length()).map { idx ->
                        val obj = arr.getJSONObject(idx)
                        PurchaseLineItem(
                            id = obj.optString("id", "ln_${idx + 1}").ifBlank { "ln_${idx + 1}" },
                            itemType = obj.optString("itemType", "Raw Material").ifBlank { "Raw Material" },
                            itemName = obj.optString("itemName", "").trim(),
                            hsnCode = obj.optString("hsnCode", "").trim(),
                            materialGrade = obj.optString("materialGrade", "").trim(),
                            uom = obj.optString("uom", doc.uom.ifBlank { "NOS" }).ifBlank { "NOS" },
                            qty = obj.optDouble("qty", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            receiveQty = obj.optDouble("receiveQty", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            rate = obj.optDouble("rate", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            discountPercent = obj.optDouble("discountPercent", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            gstPercent = if (obj.has("gstPercent")) {
                                obj.optDouble("gstPercent", fallbackGst).takeIf { it.isFinite() } ?: fallbackGst
                            } else fallbackGst,
                            deliveryDate = obj.optString("deliveryDate", doc.deliveryDate).trim(),
                            remark = obj.optString("remark", "").trim(),
                            shortClosed = obj.optBoolean("shortClosed", false)
                        )
                    }
                }
            } catch (_: Exception) {
                // fallback to single-line representation
            }
        }
        if (doc.itemName.isBlank()) return emptyList()
        val totalGst = (doc.cgstPercent + doc.sgstPercent + doc.igstPercent).let {
            if (it > 0.0) it else 18.0
        }
        return listOf(
            PurchaseLineItem(
                id = "ln_1",
                itemType = "Raw Material",
                itemName = doc.itemName.trim(),
                uom = doc.uom.ifBlank { "NOS" },
                qty = doc.orderQty,
                receiveQty = doc.receiveQty,
                rate = doc.rate,
                discountPercent = 0.0,
                gstPercent = totalGst,
                deliveryDate = doc.deliveryDate,
                remark = doc.remark
            )
        )
    }

    fun serializePurchaseLineItems(lines: List<PurchaseLineItem>): String {
        val arr = JSONArray()
        lines.forEachIndexed { idx, l ->
            val obj = JSONObject()
            obj.put("id", l.id.ifBlank { "ln_${idx + 1}" })
            obj.put("itemType", l.itemType.ifBlank { "Raw Material" })
            obj.put("itemName", l.itemName.trim())
            obj.put("hsnCode", l.hsnCode.trim())
            obj.put("materialGrade", l.materialGrade.trim())
            obj.put("uom", l.uom.trim().ifBlank { "NOS" })
            obj.put("qty", round2(l.qty))
            obj.put("receiveQty", round2(l.receiveQty))
            obj.put("rate", round2(l.rate))
            obj.put("discountPercent", round2(l.discountPercent))
            obj.put("gstPercent", round2(l.gstPercent))
            obj.put("deliveryDate", l.deliveryDate.trim())
            obj.put("remark", l.remark.trim())
            if (l.shortClosed) obj.put("shortClosed", true)
            arr.put(obj)
        }
        return arr.toString().take(15800)
    }

    fun summarizeLineItemName(lines: List<PurchaseLineItem>): String {
        if (lines.isEmpty()) return ""
        if (lines.size == 1) return lines.first().itemName.take(210)
        return "${lines.first().itemName} (+${lines.size - 1} more)".take(210)
    }

    fun nextPurchaseDocNo(
        docs: List<PurchaseDocRecord>,
        docType: String,
        financialYear: String
    ): String {
        val prefix = when (docType) {
            "PO" -> "PO"
            "RFQ" -> "ENQ"
            else -> "IND"
        }
        val fy = financialYear.trim().ifBlank { "26-27" }
        val numRegex = Regex("(\\d+)\\s*$")
        var maxNum = 0
        docs.filter { it.docType == docType }.forEach { d ->
            val m = numRegex.find(d.docNo)
            val v = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (v > maxNum) maxNum = v
        }
        return "$prefix/$fy/${maxNum + 1}"
    }

    fun formatDateDmy(raw: String?): String {
        val s = (raw ?: "").trim()
        if (s.isBlank()) return ""
        val iso = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").find(s)
        if (iso != null) {
            return "${iso.groupValues[3]}-${iso.groupValues[2]}-${iso.groupValues[1]}"
        }
        return s
    }

    fun formatAuditTimestamp(ts: com.google.firebase.Timestamp?, fallbackDate: String): String {
        if (ts != null) {
            val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US)
            return fmt.format(ts.toDate())
        }
        return formatDateDmy(fallbackDate)
    }

    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    private fun twoDigitsToWords(n: Int): String {
        if (n <= 0) return ""
        if (n < 20) return ONES[n]
        val t = n / 10
        val o = n % 10
        return if (o > 0) "${TENS[t]} ${ONES[o]}" else TENS[t]
    }

    private fun threeDigitsToWords(n: Int): String {
        val h = n / 100
        val rem = n % 100
        return when {
            h > 0 && rem > 0 -> "${ONES[h]} Hundred and ${twoDigitsToWords(rem)}"
            h > 0 -> "${ONES[h]} Hundred"
            else -> twoDigitsToWords(rem)
        }
    }

    /**
     * Converts numeric INR amount into Indian Rupees wording matching GVPL Purchase Orders.
     * Example: 8555.0 -> "Eight Thousand Five Hundred and Fifty Five Only"
     */
    fun numberToIndianRupeesWords(amount: Double): String {
        if (!amount.isFinite() || amount <= 0.0) return "Zero Only"
        val whole = floor(abs(amount)).toLong()
        val paise = round((abs(amount) - whole) * 100.0).toInt()

        val parts = mutableListOf<String>()
        val crore = (whole / 10_000_000L).toInt()
        val lakh = ((whole % 10_000_000L) / 100_000L).toInt()
        val thousand = ((whole % 100_000L) / 1_000L).toInt()
        val hundredPart = (whole % 1_000L).toInt()

        if (crore > 0) {
            val w = if (crore < 100) twoDigitsToWords(crore) else threeDigitsToWords(crore)
            parts.add("$w Crore")
        }
        if (lakh > 0) parts.add("${twoDigitsToWords(lakh)} Lakh")
        if (thousand > 0) parts.add("${twoDigitsToWords(thousand)} Thousand")
        if (hundredPart > 0) parts.add(threeDigitsToWords(hundredPart))

        var result = parts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        if (result.isBlank()) result = "Zero"
        if (paise > 0) {
            result = "$result and ${twoDigitsToWords(paise)} Paise"
        }
        return "$result Only"
    }

    fun getDefaultPurchaseTerms(configMasters: List<ConfigMasterRecord>): String {
        val matching = configMasters.filter {
            it.masterType == "TERMS" &&
                it.status == "ACTIVE" &&
                (it.category.isBlank() || it.category.contains("purchase", ignoreCase = true))
        }
        if (matching.isNotEmpty()) {
            return matching.mapIndexed { idx, m ->
                val body = m.details.ifBlank { m.subtitle }.trim()
                if (body.isNotBlank()) "${idx + 1}. ${m.name}: $body" else "${idx + 1}. ${m.name}"
            }.joinToString("\n")
        }
        return listOf(
            "1. Material must be supplied along with Chemical & Mechanical Mill Test Certificate (MTC) as per ASTM / EN 10204 3.1.",
            "2. Delivery Schedule must be strictly adhered to; mention our PO No. & Date on all Challans and Tax Invoices.",
            "3. Rejected material shall be replaced free of cost at supplier risk and expense.",
            "4. All disputes are subject to Rajkot (Gujarat) jurisdiction only."
        ).joinToString("\n")
    }

    fun authenticGvplSamplePurchaseOrders(): List<PurchaseDocRecord> {
        fun makePo(
            docNo: String,
            docDate: String,
            partyName: String,
            gstin: String,
            status: String,
            lines: List<PurchaseLineItem>,
            remark: String = "",
            deliveryDate: String = ""
        ): PurchaseDocRecord {
            val isInterstate = isInterstateTransaction("24AAKCG2599R1ZP", gstin)
            val totals = calculatePurchaseTotals(lines, isInterstate, 0.0, 0.0)
            return PurchaseDocRecord(
                docType = "PO",
                docNo = docNo,
                docDate = docDate,
                deliveryDate = deliveryDate.ifBlank { lines.firstOrNull()?.deliveryDate.orEmpty() },
                partyName = partyName,
                gstin = gstin,
                deliveryAddress = DEFAULT_DELIVERY_ADDRESS,
                deliveryPincode = DEFAULT_DELIVERY_PINCODE,
                itemName = summarizeLineItemName(lines),
                uom = lines.firstOrNull()?.uom ?: "NOS",
                orderQty = totals.totalQty,
                receiveQty = totals.totalReceiveQty,
                pendingQty = totals.totalPendingQty,
                rate = lines.firstOrNull()?.rate ?: 0.0,
                discount = totals.discountTotal,
                cgstPercent = totals.effectiveCgstPercent,
                sgstPercent = totals.effectiveSgstPercent,
                igstPercent = totals.effectiveIgstPercent,
                tcsPercent = 0.0,
                tcsAmount = 0.0,
                tdsPercent = 0.0,
                tdsAmount = 0.0,
                roundOff = totals.roundOff,
                subTotal = totals.subTotal,
                netAmount = totals.netAmount,
                status = status,
                lineItemsText = serializePurchaseLineItems(lines),
                remark = remark,
                createdByName = "GVPL",
                updatedByName = "GVPL"
            )
        }

        return listOf(
            makePo(
                docNo = "PO/26-27/1",
                docDate = "17-05-2026",
                partyName = "JAIN STEEL INDUSTRIES",
                gstin = "24AAACJ4421H1Z6",
                status = "APPROVED",
                lines = listOf(
                    PurchaseLineItem(
                        id = "ln_1",
                        itemType = "Raw Material",
                        itemName = "56MM ROUND BAR A105(1018 GRADE)",
                        hsnCode = "72149990",
                        materialGrade = "ASTM A 105",
                        uom = "KGS",
                        qty = 10000.0,
                        receiveQty = 6000.0,
                        rate = 78.0,
                        gstPercent = 18.0,
                        deliveryDate = "19-05-2026"
                    )
                ),
                deliveryDate = "19-05-2026"
            ),
            makePo(
                docNo = "PO/26-27/2",
                docDate = "18-05-2026",
                partyName = "JAIN STEEL INDUSTRIES",
                gstin = "24AAACJ4421H1Z6",
                status = "COMPLETED",
                lines = listOf(
                    PurchaseLineItem(
                        id = "ln_1",
                        itemType = "Raw Material",
                        itemName = "65X65MM RCS BAR A-105 (2830/1018)",
                        hsnCode = "72149990",
                        materialGrade = "ASTM A 105",
                        uom = "KGS",
                        qty = 5000.0,
                        receiveQty = 5000.0,
                        rate = 82.0,
                        gstPercent = 18.0,
                        deliveryDate = "18-05-2026"
                    )
                ),
                deliveryDate = "18-05-2026"
            ),
            makePo(
                docNo = "PO/26-27/3",
                docDate = "23-06-2026",
                partyName = "STELLOY TECHNOCAST PVT. LTD.",
                gstin = "24AAKCS8821D1Z2",
                status = "APPROVED",
                lines = listOf(
                    PurchaseLineItem("ln_1", "Raw Material", "15/20MM GGC HEX BOLT A193 GR. B7M (M8 X 28MM)", "73181500", "ASTM A 193 GR. B7M", "NOS", 500.0, 450.0, 18.0, 0.0, 18.0),
                    PurchaseLineItem("ln_2", "Raw Material", "15/20MM GGC HEX BOLT A193 GR. B7 (M8 X 28MM)", "73181500", "ASTM A 193 GR. B7", "NOS", 2000.0, 2000.0, 14.0, 0.0, 18.0),
                    PurchaseLineItem("ln_3", "Raw Material", "25MM GGC HEX BOLT B7 (M10 X 32MM)", "73181500", "ASTM A 193 GR. B7", "NOS", 3000.0, 3000.0, 19.0, 0.0, 18.0)
                )
            ),
            makePo(
                docNo = "PO/26-27/4",
                docDate = "21-07-2026",
                partyName = "MADHAV ENTERPRISE",
                gstin = "24ABCFM6542K1Z1",
                status = "APPROVED",
                lines = listOf(
                    PurchaseLineItem("ln_1", "Semi Finish", "15/20/25MM GATE STEM NUT CS+ZINK (M18 X 1.5\")", "84819090", "CS + ZINK", "NOS", 102.0, 0.0, 32.0, 0.0, 18.0),
                    PurchaseLineItem("ln_2", "Semi Finish", "15/20MM GATE HAND WHEEL (DIA-86MM, 14*19)", "84819090", "MALLEABLE IRON", "NOS", 102.0, 0.0, 55.0, 0.0, 18.0),
                    PurchaseLineItem("ln_3", "Semi Finish", "15MM GATE VALVE WEDGE CA-15", "73259910", "ASTM A 217 GR. CA-15", "NOS", 480.0, 0.0, 48.0, 0.0, 18.0),
                    PurchaseLineItem("ln_4", "Semi Finish", "15MM GATE VALVE 800# SEAT RING SS410", "84819090", "ASTM A 276 TYPE 410", "NOS", 960.0, 0.0, 24.0, 0.0, 18.0),
                    PurchaseLineItem("ln_5", "Semi Finish", "15/20/25MM GATE STEM 800# SS410 (14 X 142MM)", "84819090", "ASTM A 276 TYPE 410", "NOS", 480.0, 0.0, 62.0, 0.0, 18.0),
                    PurchaseLineItem("ln_6", "Semi Finish", "15/20/25MM GATE YOKE SLEEVE EN1A", "84819090", "EN1A", "NOS", 102.0, 102.0, 44.0, 0.0, 18.0)
                )
            ),
            makePo(
                docNo = "PO/26-27/5",
                docDate = "11-12-2026",
                partyName = "NEON TECHNOCAST PVT.LTD.",
                gstin = "24AAHCN5185D1ZI",
                status = "PENDING",
                lines = listOf(
                    PurchaseLineItem("ln_1", "Raw Material", "25MM GLOBE PLUG 800# CA-15", "73259910", "ASTM A 217 GR. CA-15", "NOS", 50.0, 0.0, 20.0, 0.0, 18.0, "", "ge198"),
                    PurchaseLineItem("ln_2", "Raw Material", "25MM GLOBE PLUG 800# CF8", "73259910", "ASTM A 351 GR. CF8", "NOS", 250.0, 0.0, 25.0, 0.0, 18.0, "", "ge198")
                ),
                remark = "ge198"
            ),
            makePo(
                docNo = "PO/26-27/6",
                docDate = "11-12-2026",
                partyName = "NEON TECHNOCAST PVT.LTD.",
                gstin = "24AAHCN5185D1ZI",
                status = "APPROVED",
                lines = listOf(
                    PurchaseLineItem("ln_1", "Raw Material", "15/20MM GLOBE PLUG 800# CA-15", "73259910", "ASTM A 217 GR. CA-15", "NOS", 500.0, 450.0, 18.0, 0.0, 18.0)
                )
            ),
            makePo(
                docNo = "PO/26-27/7",
                docDate = "11-12-2026",
                partyName = "NEON TECHNOCAST PVT.LTD.",
                gstin = "24AAHCN5185D1ZI",
                status = "COMPLETED",
                lines = listOf(
                    PurchaseLineItem("ln_1", "Raw Material", "25MM GLOBE PLUG 800# CF8M", "73259910", "ASTM A 351 GR. CF8M", "NOS", 500.0, 500.0, 30.0, 0.0, 18.0)
                )
            )
        )
    }
}
