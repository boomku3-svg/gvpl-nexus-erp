package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round

data class SalesOrderEngineeringMeta(
    val orderMode: String = "STANDARD", // STANDARD | CUSTOMER_RESERVED | FORGING_SUPPLY_CLIENT
    val specialRequirements: List<String> = emptyList(),
    val customSpecNote: String = "",
    val clientSuppliedItems: String = "",
    val estMinDays: Int = 0,
    val estMaxDays: Int = 0,
    val estMinDate: String = "",
    val estMaxDate: String = ""
)

data class ComponentAvailabilityRow(
    val itemName: String,
    val item: ItemRecord?,
    val uom: String,
    val sourceType: String,
    val level: Int,
    val requiredQty: Double,
    val freeStockQty: Double,
    val reservedQty: Double,
    val pendingQcQty: Double,
    val onOrderPoQty: Double,
    val clientSuppliedQty: Double,
    val shortageQty: Double,
    val status: String // AVAILABLE | CLIENT_SUPPLIED | IN_QC | SHORTAGE
)

data class LeadTimeStage(
    val stageName: String,
    val minDays: Int,
    val maxDays: Int,
    val note: String
)

data class SalesFeasibilityReport(
    val components: List<ComponentAvailabilityRow>,
    val shortageRows: List<ComponentAvailabilityRow>,
    val totalComponents: Int,
    val readyCount: Int,
    val shortageCount: Int,
    val quarantineCount: Int,
    val clientSuppliedCount: Int,
    val activeBreakdowns: List<String>,
    val stages: List<LeadTimeStage>,
    val minTotalDays: Int,
    val maxTotalDays: Int,
    val minDeliveryDate: String,
    val maxDeliveryDate: String,
    val summaryBadge: String // READY_IN_STOCK | PARTIAL_SHORTAGE | FULL_PROCUREMENT
)

object SalesFeasibilityEngine {
    const val META_START = "[GVPL_SO_META]"
    const val META_END = "[/GVPL_SO_META]"

    val ORDER_MODES = listOf(
        "STANDARD" to "Standard Make-to-Order",
        "CUSTOMER_RESERVED" to "Customer-Reserved Stock / Dedicated PO",
        "FORGING_SUPPLY_CLIENT" to "Forging Supply Client (Client-Supplied RM)"
    )

    val SPECIAL_REQUIREMENTS_OPTIONS = listOf(
        "TPI (BV / TUV / Lloyds)",
        "IBR Certificate (Form III-C)",
        "NACE MR0175 / Sour Service",
        "NDT (RT / UT / DP / PMI)",
        "Special RAL Painting / Epoxy",
        "Export Wooden Packing & Tagging",
        "EN 10204 3.1 MTC Mandatory"
    )

    fun parseOrderMeta(rawTerms: String?): SalesOrderEngineeringMeta {
        if (rawTerms.isNullOrBlank()) return SalesOrderEngineeringMeta()
        val start = rawTerms.indexOf(META_START)
        val end = rawTerms.indexOf(META_END)
        if (start < 0 || end <= start) return SalesOrderEngineeringMeta()
        val json = rawTerms.substring(start + META_START.length, end).trim()
        return runCatching {
            val obj = JSONObject(json)
            val reqArr = obj.optJSONArray("specialReqs") ?: JSONArray()
            val reqs = buildList {
                for (i in 0 until reqArr.length()) {
                    val v = reqArr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
            SalesOrderEngineeringMeta(
                orderMode = obj.optString("orderMode", "STANDARD").ifBlank { "STANDARD" },
                specialRequirements = reqs,
                customSpecNote = obj.optString("customSpecNote", ""),
                clientSuppliedItems = obj.optString("clientSuppliedItems", ""),
                estMinDays = obj.optInt("estMinDays", 0),
                estMaxDays = obj.optInt("estMaxDays", 0),
                estMinDate = obj.optString("estMinDate", ""),
                estMaxDate = obj.optString("estMaxDate", "")
            )
        }.getOrDefault(SalesOrderEngineeringMeta())
    }

    fun stripOrderMeta(rawTerms: String?): String {
        if (rawTerms.isNullOrBlank()) return ""
        val start = rawTerms.indexOf(META_START)
        val end = rawTerms.indexOf(META_END)
        if (start < 0 || end <= start) return rawTerms.trim()
        val before = rawTerms.substring(0, start).trimEnd()
        val after = rawTerms.substring(end + META_END.length).trimStart()
        return listOf(before, after).filter { it.isNotBlank() }.joinToString("\n")
    }

    fun serializeTermsWithMeta(plainTerms: String, meta: SalesOrderEngineeringMeta): String {
        val cleanTerms = stripOrderMeta(plainTerms)
        val hasMeta = meta.orderMode != "STANDARD" ||
            meta.specialRequirements.isNotEmpty() ||
            meta.customSpecNote.isNotBlank() ||
            meta.clientSuppliedItems.isNotBlank() ||
            meta.estMaxDays > 0
        if (!hasMeta) return cleanTerms
        val obj = JSONObject().apply {
            put("orderMode", meta.orderMode)
            if (meta.specialRequirements.isNotEmpty()) {
                val arr = JSONArray()
                meta.specialRequirements.forEach { arr.put(it) }
                put("specialReqs", arr)
            }
            if (meta.customSpecNote.isNotBlank()) put("customSpecNote", meta.customSpecNote.trim())
            if (meta.clientSuppliedItems.isNotBlank()) put("clientSuppliedItems", meta.clientSuppliedItems.trim())
            if (meta.estMinDays > 0) put("estMinDays", meta.estMinDays)
            if (meta.estMaxDays > 0) put("estMaxDays", meta.estMaxDays)
            if (meta.estMinDate.isNotBlank()) put("estMinDate", meta.estMinDate)
            if (meta.estMaxDate.isNotBlank()) put("estMaxDate", meta.estMaxDate)
        }
        val tag = "$META_START$obj$META_END"
        return listOf(cleanTerms, tag).filter { it.isNotBlank() }.joinToString("\n").take(7900)
    }

    fun buildSpecialRequirementsBanner(meta: SalesOrderEngineeringMeta, customerName: String, soNo: String): String {
        val parts = mutableListOf<String>()
        if (soNo.isNotBlank()) parts += "SO: $soNo"
        if (customerName.isNotBlank()) parts += "Client: $customerName"
        when (meta.orderMode) {
            "CUSTOMER_RESERVED" -> parts += "MODE: CUSTOMER-RESERVED MATERIAL"
            "FORGING_SUPPLY_CLIENT" -> parts += "MODE: FORGING SUPPLIED BY CLIENT (${meta.clientSuppliedItems.ifBlank { "Forging/Casting" }})"
        }
        if (meta.specialRequirements.isNotEmpty()) {
            parts += "SPECIAL REQ: ${meta.specialRequirements.joinToString(", ")}"
        }
        if (meta.customSpecNote.isNotBlank()) {
            parts += "SPEC NOTE: ${meta.customSpecNote}"
        }
        return parts.joinToString(" | ")
    }

    fun evaluate(
        lines: List<SalesLineItem>,
        allItems: List<ItemRecord>,
        allSalesDocs: List<SalesDocRecord>,
        allPurchaseDocs: List<PurchaseDocRecord>,
        downtimeRecords: List<MachineDowntimeRecord>,
        currentOrderId: String,
        meta: SalesOrderEngineeringMeta,
        allDispatches: List<DispatchRecord> = emptyList()
    ): SalesFeasibilityReport {
        val itemByName = allItems.associateBy { it.itemName.trim().lowercase() }

        // Compute existing reservations from OTHER open Sales Orders (undispatched balance only)
        val reservedByName = mutableMapOf<String, Double>()
        allSalesDocs
            .filter {
                it.docType == "SALES_ORDER" &&
                    it.id != currentOrderId &&
                    it.status !in listOf("COMPLETED", "SHORT_CLOSED", "CANCELLED")
            }
            .forEach { otherSo ->
                val dispatchedForOther = if (allDispatches.isNotEmpty() && otherSo.docNo.isNotBlank()) {
                    ErpValidation.computeAlreadyDispatchedForSo(otherSo.docNo, allDispatches)
                } else emptyMap()
                GvplSalesCatalog.parseSalesLines(otherSo.itemsJson).forEach { sl ->
                    val k = sl.itemName.trim().lowercase()
                    if (k.isNotBlank() && sl.qty > 0.0) {
                        val rem = (sl.qty - (dispatchedForOther[k] ?: 0.0)).coerceAtLeast(0.0)
                        if (rem > 0.0) {
                            reservedByName[k] = (reservedByName[k] ?: 0.0) + rem
                        }
                    }
                }
            }

        // Open incoming PO quantities per item
        val openPoByName = mutableMapOf<String, Double>()
        allPurchaseDocs
            .filter { it.docType == "PO" && it.status !in listOf("COMPLETED", "SHORT_CLOSED", "CANCELLED") }
            .forEach { po ->
                val poLines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
                if (poLines.isNotEmpty()) {
                    poLines.forEach { pl ->
                        val pend = (pl.qty - pl.receiveQty).coerceAtLeast(0.0)
                        val k = pl.itemName.trim().lowercase()
                        if (k.isNotBlank() && pend > 0.0) {
                            openPoByName[k] = (openPoByName[k] ?: 0.0) + pend
                        }
                    }
                } else {
                    val pend = (po.orderQty - po.receiveQty).coerceAtLeast(0.0)
                    val k = po.itemName.trim().lowercase()
                    if (k.isNotBlank() && pend > 0.0) {
                        openPoByName[k] = (openPoByName[k] ?: 0.0) + pend
                    }
                }
            }

        val clientKeywords = meta.clientSuppliedItems
            .split(',', ';', '\n')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }

        fun isClientSuppliedComponent(name: String, sourceType: String): Boolean {
            if (meta.orderMode != "FORGING_SUPPLY_CLIENT") return false
            val low = name.lowercase()
            if (clientKeywords.any { low.contains(it) }) return true
            return sourceType == "RAW_MATERIAL" ||
                low.contains("forging") ||
                low.contains("casting") ||
                low.contains("body") ||
                low.contains("bonnet") ||
                low.contains("round bar")
        }

        // Explode all SO lines into required components
        val aggregated = linkedMapOf<String, ComponentAvailabilityRow>()
        val consumedFgByKey = mutableMapOf<String, Double>()
        var totalValveOrderQty = 0.0
        var maxRoutingDays = 0.0
        var maxOutsourcedDays = 0.0
        var fgStockCoversAll = lines.isNotEmpty()

        lines.forEach { line ->
            val orderQty = line.qty.coerceAtLeast(0.0)
            if (orderQty <= 0.0) return@forEach
            totalValveOrderQty += orderQty

            val matchedFg = itemByName[line.itemName.trim().lowercase()]
            val engMeta = GvplValveEngineeringCatalog.parseEngMeta(matchedFg?.bomSummary)
            if (engMeta.totalRoutingDays > maxRoutingDays) maxRoutingDays = engMeta.totalRoutingDays
            val jwDays = engMeta.routingSteps.filter { it.outsourced }.sumOf { it.days }
            if (jwDays > maxOutsourcedDays) maxOutsourcedDays = jwDays

            val fgKey = line.itemName.trim().lowercase()
            val fgStock = (matchedFg?.stockQty ?: 0.0).coerceAtLeast(0.0)
            val fgReserved = (reservedByName[fgKey] ?: 0.0).coerceAtLeast(0.0)
            val fgFree = (fgStock - fgReserved).coerceAtLeast(0.0)
            val alreadyConsumedFg = consumedFgByKey[fgKey] ?: 0.0
            val remainingFgFree = (fgFree - alreadyConsumedFg).coerceAtLeast(0.0)
            val usedFgFromStock = minOf(orderQty, remainingFgFree)
            consumedFgByKey[fgKey] = round2(alreadyConsumedFg + usedFgFromStock)
            val fgToBuild = round2((orderQty - usedFgFromStock).coerceAtLeast(0.0))
            if (fgToBuild > 0.0) fgStockCoversAll = false

            val exploded = if (fgToBuild > 0.0) {
                GvplValveEngineeringCatalog.explodeItemBomRecursive(matchedFg, line.itemName, fgToBuild, allItems)
            } else {
                emptyList()
            }

            if (exploded.isEmpty()) {
                // Direct FG availability row
                val qcQty = (matchedFg?.pendingQcQty ?: 0.0).coerceAtLeast(0.0)
                val poQty = (openPoByName[fgKey] ?: 0.0).coerceAtLeast(0.0)
                val prev = aggregated[fgKey]
                val totalReq = round2((prev?.requiredQty ?: 0.0) + orderQty)
                val shortage = round2((totalReq - fgFree).coerceAtLeast(0.0))
                val st = when {
                    shortage <= 0.0 -> "AVAILABLE"
                    qcQty >= shortage -> "IN_QC"
                    else -> "SHORTAGE"
                }
                val row = ComponentAvailabilityRow(
                    itemName = line.itemName,
                    item = matchedFg,
                    uom = line.uom.ifBlank { matchedFg?.uom ?: "NOS" },
                    sourceType = matchedFg?.itemType ?: "FINISH_GOODS",
                    level = 0,
                    requiredQty = totalReq,
                    freeStockQty = round2(fgFree),
                    reservedQty = round2(fgReserved),
                    pendingQcQty = round2(qcQty),
                    onOrderPoQty = round2(poQty),
                    clientSuppliedQty = 0.0,
                    shortageQty = shortage,
                    status = st
                )
                aggregated[fgKey] = row
            } else {
                exploded.forEach { comp ->
                    val k = comp.itemName.trim().lowercase()
                    val rec = comp.item ?: itemByName[k]
                    val stock = (rec?.stockQty ?: 0.0).coerceAtLeast(0.0)
                    val res = (reservedByName[k] ?: 0.0).coerceAtLeast(0.0)
                    val free = (stock - res).coerceAtLeast(0.0)
                    val qc = (rec?.pendingQcQty ?: 0.0).coerceAtLeast(0.0)
                    val po = (openPoByName[k] ?: 0.0).coerceAtLeast(0.0)
                    val prev = aggregated[k]
                    val totalReq = round2((prev?.requiredQty ?: 0.0) + comp.requiredQty)
                    val clientSupplied = if (isClientSuppliedComponent(comp.itemName, comp.sourceType)) {
                        round2((totalReq - free).coerceAtLeast(0.0))
                    } else 0.0
                    val shortage = round2((totalReq - free - clientSupplied).coerceAtLeast(0.0))
                    val st = when {
                        clientSupplied > 0.0 && shortage <= 0.0 -> "CLIENT_SUPPLIED"
                        shortage <= 0.0 -> "AVAILABLE"
                        qc >= shortage -> "IN_QC"
                        else -> "SHORTAGE"
                    }
                    aggregated[k] = ComponentAvailabilityRow(
                        itemName = comp.itemName,
                        item = rec,
                        uom = comp.uom,
                        sourceType = comp.sourceType,
                        level = comp.level,
                        requiredQty = totalReq,
                        freeStockQty = round2(free),
                        reservedQty = round2(res),
                        pendingQcQty = round2(qc),
                        onOrderPoQty = round2(po),
                        clientSuppliedQty = clientSupplied,
                        shortageQty = shortage,
                        status = st
                    )
                }
            }
        }

        val rows = aggregated.values.toList()
        val shortageRows = rows.filter { it.shortageQty > 0.0 }
        val quarantineCount = rows.count { it.status == "IN_QC" || it.pendingQcQty > 0.0 }
        val clientSuppliedCount = rows.count { it.clientSuppliedQty > 0.0 }

        // Active unresolved maintenance breakdowns
        val activeBreakdowns = downtimeRecords
            .filter {
                it.recordType != "PM_PLAN" &&
                    !it.status.equals("RESOLVED", true) &&
                    !it.status.equals("CLOSED", true)
            }
            .map { "${it.machineName.ifBlank { "Machine" }} (${it.idleReason.ifBlank { it.category.ifBlank { it.status } }})" }

        // Intelligent Min/Max Lead Time Calculation
        val stages = mutableListOf<LeadTimeStage>()
        if (lines.isEmpty()) {
            val today = addDaysIso(0)
            return SalesFeasibilityReport(
                components = emptyList(),
                shortageRows = emptyList(),
                totalComponents = 0,
                readyCount = 0,
                shortageCount = 0,
                quarantineCount = 0,
                clientSuppliedCount = 0,
                activeBreakdowns = activeBreakdowns,
                stages = emptyList(),
                minTotalDays = 0,
                maxTotalDays = 0,
                minDeliveryDate = today,
                maxDeliveryDate = today,
                summaryBadge = "READY_IN_STOCK"
            )
        }

        // Stage 1: Material Procurement / Client Supply
        val hasRmShortage = shortageRows.any { it.sourceType == "RAW_MATERIAL" || it.sourceType == "SEMI_FINISH" }
        val hasBoughtOutShortage = shortageRows.any { it.sourceType == "CONSUMABLE" || it.sourceType == "PACKING_MATERIAL" || it.sourceType == "UNCATALOGED" }
        val allShortagesCoveredByPo = shortageRows.isNotEmpty() && shortageRows.all { it.onOrderPoQty + it.pendingQcQty >= it.shortageQty }
        val (procMin, procMax, procNote) = when {
            fgStockCoversAll -> Triple(0, 0, "Finish Goods ready in Store")
            shortageRows.isEmpty() && clientSuppliedCount > 0 -> Triple(2, 5, "Awaiting client-supplied forging receipt & Inward QC")
            shortageRows.isEmpty() -> Triple(0, 1, "All BOM materials available in Free Store")
            allShortagesCoveredByPo -> Triple(2, 4, "Shortages already in open PO / Inward QC Quarantine")
            hasRmShortage -> Triple(7, 12, "Raw Bar / Forging procurement + Strict Inward QC")
            hasBoughtOutShortage -> Triple(3, 6, "Bought-out fasteners/seals/packing procurement + Inward QC")
            else -> Triple(5, 9, "Component procurement + Inward QC")
        }
        stages += LeadTimeStage("1. Material & Inward QC", procMin, procMax, procNote)

        // Stage 2: Job Work & Forging / Cutting
        val (jwMin, jwMax, jwNote) = if (fgStockCoversAll) {
            Triple(0, 0, "Not required (in stock)")
        } else {
            val baseJw = if (maxOutsourcedDays > 0.0) maxOutsourcedDays else if (meta.orderMode == "FORGING_SUPPLY_CLIENT") 1.5 else 3.0
            Triple(ceil(baseJw).toInt(), ceil(baseJw * 1.45).toInt(), "Bar cutting / forging / heat treatment & Vendor QC")
        }
        stages += LeadTimeStage("2. Job Work & Outsourcing", jwMin, jwMax, jwNote)

        // Stage 3: In-House Machining, Assembly & Breakdown Load
        val (mfgMin, mfgMax, mfgNote) = if (fgStockCoversAll) {
            Triple(0, 1, "Final packing & dispatch prep only")
        } else {
            val inHouseBase = if (maxRoutingDays > maxOutsourcedDays) (maxRoutingDays - maxOutsourcedDays) else 5.0
            val qtyExtra = when {
                totalValveOrderQty > 100 -> 4
                totalValveOrderQty > 30 -> 2
                else -> 0
            }
            val bdMin = if (activeBreakdowns.isNotEmpty()) ceil(activeBreakdowns.size * 1.5).toInt() else 0
            val bdMax = if (activeBreakdowns.isNotEmpty()) activeBreakdowns.size * 3 else 0
            val note = if (activeBreakdowns.isNotEmpty()) {
                "CNC/VMC/Assembly (+${bdMin}-${bdMax}d due to ${activeBreakdowns.size} open machine breakdown)"
            } else {
                "CNC/VMC machining, lapping & assembly (batch ${totalValveOrderQty.toInt()})"
            }
            Triple(ceil(inHouseBase).toInt() + qtyExtra + bdMin, ceil(inHouseBase * 1.35).toInt() + qtyExtra + 1 + bdMax, note)
        }
        stages += LeadTimeStage("3. Machining & Assembly", mfgMin, mfgMax, mfgNote)

        // Stage 4: Final Testing QC, Special Reqs & Dispatch
        val hasTpiOrIbr = meta.specialRequirements.any {
            it.contains("TPI", true) || it.contains("IBR", true) || it.contains("NDT", true) || it.contains("NACE", true)
        }
        val hasSpecialPaintOrExport = meta.specialRequirements.any {
            it.contains("RAL", true) || it.contains("Export", true)
        }
        val qcMin = 1 + (if (hasTpiOrIbr) 2 else 0) + (if (hasSpecialPaintOrExport) 1 else 0)
        val qcMax = 2 + (if (hasTpiOrIbr) 4 else 0) + (if (hasSpecialPaintOrExport) 2 else 0)
        val qcNote = buildList {
            add("API 598 Hydro/Seat Test")
            if (hasTpiOrIbr) add("TPI / IBR / NDT witness")
            if (hasSpecialPaintOrExport) add("Special paint / export packing")
        }.joinToString(" + ")
        stages += LeadTimeStage("4. Final QC & Dispatch", qcMin, qcMax, qcNote)

        val totalMin = stages.sumOf { it.minDays }.coerceAtLeast(1)
        val totalMax = max(totalMin + 1, stages.sumOf { it.maxDays })
        val summaryBadge = when {
            fgStockCoversAll -> "READY_IN_STOCK"
            shortageRows.isEmpty() -> "READY_FOR_PRODUCTION"
            shortageRows.size < rows.size -> "PARTIAL_SHORTAGE"
            else -> "FULL_PROCUREMENT"
        }

        return SalesFeasibilityReport(
            components = rows,
            shortageRows = shortageRows,
            totalComponents = rows.size,
            readyCount = rows.count { it.status == "AVAILABLE" || it.status == "CLIENT_SUPPLIED" },
            shortageCount = shortageRows.size,
            quarantineCount = quarantineCount,
            clientSuppliedCount = clientSuppliedCount,
            activeBreakdowns = activeBreakdowns,
            stages = stages,
            minTotalDays = totalMin,
            maxTotalDays = totalMax,
            minDeliveryDate = addDaysIso(totalMin),
            maxDeliveryDate = addDaysIso(totalMax),
            summaryBadge = summaryBadge
        )
    }

    private fun addDaysIso(days: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, days)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
