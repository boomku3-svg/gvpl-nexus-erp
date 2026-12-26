package com.example.data

import kotlin.math.roundToLong

data class QtyBreakdownCheck(
    val valid: Boolean,
    val sum: Double,
    val remaining: Double,
    val error: String? = null
)

data class PartyTaxDefaults(
    val ledgerGroup: String,
    val tdsApplicable: Boolean,
    val tdsPercent: Double,
    val tcsApplicable: Boolean,
    val tcsPercent: Double
)

object ErpValidation {
    private const val EPS = 0.001

    fun roundQty(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 1000.0).roundToLong() / 1000.0
    }

    /**
     * Validates that inspected breakdown quantities (e.g. OK + Rejected + Short/Missed/Scrap)
     * have no negative values, at least one positive value, and strictly do NOT exceed maxQty.
     */
    fun validateBreakdownWithinLimit(
        parts: List<Pair<String, Double>>,
        maxQty: Double,
        docLabel: String = "Received Qty"
    ): QtyBreakdownCheck {
        for ((label, value) in parts) {
            if (!value.isFinite() || value < 0.0) {
                return QtyBreakdownCheck(
                    valid = false,
                    sum = 0.0,
                    remaining = roundQty(maxQty.coerceAtLeast(0.0)),
                    error = "$label cannot be negative."
                )
            }
        }
        val sum = roundQty(parts.sumOf { it.second })
        val cap = roundQty(maxQty.coerceAtLeast(0.0))
        val remaining = roundQty(cap - sum)

        if (sum <= 0.0) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "Enter at least one quantity greater than 0 (max $cap)."
            )
        }
        if (cap <= 0.0) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "$docLabel is 0 - no pending quantity available."
            )
        }
        if (sum > cap + EPS) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "Total entered ($sum) exceeds $docLabel ($cap) by ${roundQty(sum - cap)}. Reduce quantities to $cap or less."
            )
        }
        return QtyBreakdownCheck(valid = true, sum = sum, remaining = remaining, error = null)
    }

    fun validateSingleQtyWithinCap(
        qty: Double,
        maxAllowed: Double,
        fieldLabel: String = "Quantity",
        capLabel: String = "Pending Qty"
    ): String? {
        if (!qty.isFinite() || qty <= 0.0) {
            return "$fieldLabel must be greater than 0."
        }
        val cap = roundQty(maxAllowed.coerceAtLeast(0.0))
        if (qty > cap + EPS) {
            return "$fieldLabel (${roundQty(qty)}) cannot exceed $capLabel ($cap)."
        }
        return null
    }

    fun validateGrnAgainstPo(
        lines: List<Pair<String, Double>>,
        po: PurchaseDocRecord?,
        poLines: List<PurchaseLineItem>
    ): String? {
        if (po == null) return null
        val st = po.status.uppercase()
        if (st in setOf("PENDING", "REJECTED", "QUOTATION_RECEIVED", "COMPLETED", "SHORT_CLOSE", "CANCELLED", "CLOSED")) {
            return "PO ${po.docNo} has status $st and cannot receive material."
        }
        if (poLines.isEmpty()) {
            val poPend = if (po.pendingQty > 0.0 || po.receiveQty > 0.0) {
                (po.orderQty - po.receiveQty).coerceAtLeast(0.0)
            } else {
                po.orderQty.coerceAtLeast(0.0)
            }
            val totalGrn = roundQty(lines.sumOf { it.second.coerceAtLeast(0.0) })
            if (totalGrn > poPend + EPS) {
                return "GRN total ($totalGrn) exceeds PO ${po.docNo} pending qty (${roundQty(poPend)})."
            }
            return null
        }
        val aggByItem = linkedMapOf<String, Pair<String, Double>>()
        lines.forEach { (name, qty) ->
            val key = name.trim().lowercase()
            if (key.isBlank()) return@forEach
            val prev = aggByItem[key]?.second ?: 0.0
            aggByItem[key] = name to roundQty(prev + qty.coerceAtLeast(0.0))
        }
        aggByItem.forEach { (key, pair) ->
            val (displayName, qty) = pair
            val matching = poLines.filter { it.itemName.trim().lowercase() == key }
            if (matching.isEmpty()) return@forEach
            val active = matching.filter { !it.shortClosed }
            if (active.isEmpty()) {
                return "Item \"$displayName\" is short-closed on PO ${po.docNo}."
            }
            val linePend = active.fold(0.0) { acc, pl ->
                roundQty(acc + (pl.qty - pl.receiveQty).coerceAtLeast(0.0))
            }
            if (qty > linePend + EPS) {
                return "GRN qty ($qty) for \"$displayName\" exceeds PO pending qty ($linePend)."
            }
        }
        return null
    }

    fun validateDeliveryChallanAgainstSo(
        dcLines: List<Pair<String, Double>>,
        so: SalesDocRecord?,
        soLines: List<SalesLineItem>,
        alreadyDispatchedByItem: Map<String, Double>
    ): String? {
        if (so == null) return null
        val dcTotal = roundQty(dcLines.sumOf { it.second.coerceAtLeast(0.0) })
        if (dcTotal <= 0.0) return "Dispatch quantity must be greater than 0."
        if (soLines.isEmpty()) return null
        val requestedByItem = linkedMapOf<String, Pair<String, Double>>()
        dcLines.forEach { (itemName, qty) ->
            val key = itemName.trim().lowercase()
            if (key.isBlank()) return@forEach
            val prev = requestedByItem[key]?.second ?: 0.0
            requestedByItem[key] = itemName to roundQty(prev + qty.coerceAtLeast(0.0))
        }
        requestedByItem.forEach { (key, pair) ->
            val (displayName, reqQty) = pair
            val matching = soLines.filter { it.itemName.trim().lowercase() == key }
            if (matching.isEmpty()) return@forEach
            val orderedQty = roundQty(matching.sumOf { it.qty.coerceAtLeast(0.0) })
            val prev = (alreadyDispatchedByItem[key] ?: 0.0).coerceAtLeast(0.0)
            val remaining = roundQty((orderedQty - prev).coerceAtLeast(0.0))
            if (reqQty > remaining + EPS) {
                return "Dispatch qty (${roundQty(reqQty)}) for \"$displayName\" exceeds remaining SO ${so.docNo} qty ($remaining of $orderedQty)."
            }
        }
        return null
    }

    fun computeAlreadyDispatchedForSo(
        soNo: String,
        existingDispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): Map<String, Double> {
        if (soNo.isBlank()) return emptyMap()
        val acc = mutableMapOf<String, Double>()
        existingDispatches.forEach { d ->
            if (d.id == excludeDispatchId) return@forEach
            if (!d.soNo.equals(soNo.trim(), ignoreCase = true)) return@forEach
            if (d.status.equals("CANCELLED", ignoreCase = true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "DELIVERY_CHALLAN") return@forEach
            val lines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val k = ln.itemName.trim().lowercase()
                    if (k.isNotBlank() && ln.qty > 0.0) {
                        acc[k] = roundQty((acc[k] ?: 0.0) + ln.qty)
                    }
                }
            } else if (d.productName.isNotBlank() && d.totalQty > 0.0) {
                val k = d.productName.trim().lowercase()
                acc[k] = roundQty((acc[k] ?: 0.0) + d.totalQty)
            }
        }
        return acc
    }

    fun defaultLedgerGroupForPartyType(partyType: String): String {
        val t = partyType.trim().uppercase()
        return if (t == "CUSTOMER" || t == "LEAD") "Sundry Debtors" else "Sundry Creditors"
    }

    fun resolvePartyTaxDefaults(party: PartyRecord?): PartyTaxDefaults {
        val ledgerGroup = party?.ledgerGroup?.trim()?.takeIf { it.isNotBlank() }
            ?: defaultLedgerGroupForPartyType(party?.partyType.orEmpty())
        val tdsApplicable = party?.tdsApplicable == true
        val tdsPercent = if (tdsApplicable) (party?.tdsPercent ?: 0.0).coerceIn(0.0, 100.0) else 0.0
        val tcsApplicable = party?.tcsApplicable == true
        val tcsPercent = if (tcsApplicable) (party?.tcsPercent ?: 0.0).coerceIn(0.0, 100.0) else 0.0
        return PartyTaxDefaults(
            ledgerGroup = ledgerGroup,
            tdsApplicable = tdsApplicable,
            tdsPercent = tdsPercent,
            tcsApplicable = tcsApplicable,
            tcsPercent = tcsPercent
        )
    }

    fun sanitizeRegistrationType(reg: String): String =
        AccountValidation.normalizeRegistrationType(reg)

    fun isBoughtOutItemType(itemType: String?): Boolean {
        val t = itemType?.trim()?.uppercase().orEmpty()
        return t == "CONSUMABLE" || t == "RAW_MATERIAL" || t == "PACKING_MATERIAL" || t == "HARDWARE"
    }

    private fun isFinalQcPassRecord(qc: QcRecord): Boolean {
        if (!qc.result.trim().equals("PASS", ignoreCase = true)) return false
        val mod = qc.qcModule.trim().uppercase()
        val cat = qc.testCategory.trim().uppercase()
        return mod in setOf("FINAL_INSPECTION", "HYDRO_NDT", "PDI") ||
            cat in setOf("FINAL_INSPECTION", "HYDRO_PNEUMATIC", "HYDROSTATIC_TEST")
    }

    private fun isInwardQcPassRecord(qc: QcRecord): Boolean {
        if (!qc.result.trim().equals("PASS", ignoreCase = true)) return false
        val mod = qc.qcModule.trim().uppercase()
        val cat = qc.testCategory.trim().uppercase()
        return mod == "INWARD_QC" || cat == "INWARD_QC"
    }

    private fun isQcPassEligibleForItem(qc: QcRecord, allowInwardPass: Boolean): Boolean {
        if (isFinalQcPassRecord(qc)) return true
        return allowInwardPass && isInwardQcPassRecord(qc)
    }

    private fun qcPassedQty(qc: QcRecord, allowInwardPass: Boolean = false): Double {
        if (!isQcPassEligibleForItem(qc, allowInwardPass)) return 0.0
        return when {
            qc.acceptedQty > 0.0 -> roundQty(qc.acceptedQty)
            qc.inspectedQty > 0.0 -> roundQty(qc.inspectedQty)
            else -> 0.0
        }
    }

    fun computePackedQtyByBatch(
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): Map<String, Double> {
        val acc = mutableMapOf<String, Double>()
        dispatches.forEach { d ->
            if (excludeDispatchId.isNotBlank() && d.id == excludeDispatchId) return@forEach
            if (d.status.trim().equals("CANCELLED", ignoreCase = true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "PACKING") return@forEach
            val batchRows = GvplSalesCatalog.parsePackingBatches(d.batchDetailsJson)
            if (batchRows.isNotEmpty()) {
                batchRows.forEach { row ->
                    val bk = row.batchNo.trim().lowercase()
                    if (bk.isNotBlank() && row.packingQty > 0.0) {
                        acc[bk] = roundQty((acc[bk] ?: 0.0) + row.packingQty)
                    }
                }
            } else if (d.prcNo.isNotBlank() && d.totalQty > 0.0) {
                val bk = d.prcNo.trim().lowercase()
                acc[bk] = roundQty((acc[bk] ?: 0.0) + d.totalQty)
            }
        }
        return acc
    }

    fun computeDispatchedQtyByBatch(
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): Map<String, Double> {
        val acc = mutableMapOf<String, Double>()
        dispatches.forEach { d ->
            if (excludeDispatchId.isNotBlank() && d.id == excludeDispatchId) return@forEach
            if (d.status.trim().equals("CANCELLED", ignoreCase = true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "DELIVERY_CHALLAN") return@forEach
            val batchRows = GvplSalesCatalog.parseChallanBatches(d.batchDetailsJson)
            if (batchRows.isNotEmpty()) {
                batchRows.forEach { row ->
                    val bk = row.batchNo.trim().lowercase()
                    if (bk.isNotBlank() && row.boxQty > 0.0) {
                        acc[bk] = roundQty((acc[bk] ?: 0.0) + row.boxQty)
                    }
                }
            } else if (d.prcNo.isNotBlank() && d.totalQty > 0.0) {
                val bk = d.prcNo.trim().lowercase()
                acc[bk] = roundQty((acc[bk] ?: 0.0) + d.totalQty)
            }
        }
        return acc
    }

    fun computeConsumedQtyByItem(
        productName: String,
        dispatches: List<DispatchRecord>,
        recordType: String,
        excludeDispatchId: String = ""
    ): Double {
        val key = productName.trim().lowercase()
        if (key.isBlank()) return 0.0
        var total = 0.0
        dispatches.forEach { d ->
            if (excludeDispatchId.isNotBlank() && d.id == excludeDispatchId) return@forEach
            if (d.status.trim().equals("CANCELLED", ignoreCase = true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != recordType) return@forEach
            if (recordType == "DELIVERY_CHALLAN") {
                val lines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
                if (lines.isNotEmpty()) {
                    lines.forEach { ln ->
                        if (ln.itemName.trim().lowercase() == key && ln.qty > 0.0) {
                            total = roundQty(total + ln.qty)
                        }
                    }
                    return@forEach
                }
            }
            if (d.productName.trim().lowercase() == key && d.totalQty > 0.0) {
                total = roundQty(total + d.totalQty)
            }
        }
        return total
    }

    fun computeFinalQcPassSummary(
        productName: String,
        qcRecords: List<QcRecord>,
        items: List<ItemRecord>? = null
    ): Pair<List<QcRecord>, Double> {
        val key = productName.trim().lowercase()
        if (key.isBlank()) return emptyList<QcRecord>() to 0.0
        val matchedItem = items?.firstOrNull { it.itemName.trim().lowercase() == key }
        val allowInwardPass = isBoughtOutItemType(matchedItem?.itemType)
        val matched = qcRecords.filter { q ->
            isQcPassEligibleForItem(q, allowInwardPass) && q.productName.trim().lowercase() == key
        }
        val totalQty = roundQty(matched.sumOf { qcPassedQty(it, allowInwardPass) })
        return matched to totalQty
    }

    fun computeUnpackedPrcBatches(
        productName: String,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): List<PackingBatchRow> {
        val key = productName.trim().lowercase()
        if (key.isBlank()) return emptyList()
        val packedByBatch = computePackedQtyByBatch(dispatches, excludeDispatchId)
        val prcBatches = prcs.mapNotNull { p ->
            if (p.productName.trim().lowercase() != key) return@mapNotNull null
            if (p.completedQty <= 0.0) return@mapNotNull null
            val batchId = p.batchNo.trim().ifBlank { p.prcNo.trim() }
            if (batchId.isBlank()) return@mapNotNull null
            val alreadyPacked = maxOf(
                packedByBatch[batchId.lowercase()] ?: 0.0,
                packedByBatch[p.prcNo.trim().lowercase()] ?: 0.0
            )
            val remaining = roundQty((p.completedQty - alreadyPacked).coerceAtLeast(0.0))
            if (remaining <= EPS) return@mapNotNull null
            PackingBatchRow(batchNo = batchId, currentStock = remaining, packingQty = 0.0)
        }
        if (prcBatches.isNotEmpty()) return prcBatches

        val matchedItem = items.firstOrNull { it.itemName.trim().lowercase() == key }
        val fgStock = (matchedItem?.stockQty ?: 0.0).coerceAtLeast(0.0)
        val fgBatchKey = "fg-${matchedItem?.itemCode?.trim()?.lowercase().orEmpty().ifBlank { "stock" }}"
        val alreadyPackedFg = maxOf(
            packedByBatch[fgBatchKey] ?: 0.0,
            packedByBatch["fg-stock"] ?: 0.0
        )
        val remainingFg = roundQty((fgStock - alreadyPackedFg).coerceAtLeast(0.0))
        if (remainingFg <= EPS) return emptyList()
        return listOf(
            PackingBatchRow(
                batchNo = "FG-${matchedItem?.itemCode?.trim()?.ifBlank { "STOCK" } ?: "STOCK"}",
                currentStock = remainingFg,
                packingQty = 0.0
            )
        )
    }

    fun evaluatePackingGate(
        productName: String,
        packingQty: Double,
        batches: List<PackingBatchRow>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): String? {
        val cleanName = productName.trim()
        if (cleanName.isBlank()) return "Finish Goods Product is required."
        if (!packingQty.isFinite() || packingQty <= 0.0) {
            return "Packing Qty must be greater than 0."
        }
        val availableBatches = computeUnpackedPrcBatches(cleanName, items, prcs, dispatches, excludeDispatchId)
        val unpackedByBatch = availableBatches.associate { it.batchNo.trim().lowercase() to it.currentStock }
        val totalUnpacked = roundQty(availableBatches.sumOf { it.currentStock })

        val matchedItem = items.firstOrNull { it.itemName.trim().lowercase() == cleanName.lowercase() }
        val alreadyPackedAll = computeConsumedQtyByItem(cleanName, dispatches, "PACKING", excludeDispatchId)
        val alreadyDispatchedAll = computeConsumedQtyByItem(cleanName, dispatches, "DELIVERY_CHALLAN", excludeDispatchId)
        val hasCompletedPrcs = prcs.any {
            it.productName.trim().equals(cleanName, ignoreCase = true) && it.completedQty > 0.0
        }
        val netFgUnpacked = roundQty(((matchedItem?.stockQty ?: 0.0) - (alreadyPackedAll - alreadyDispatchedAll).coerceAtLeast(0.0)).coerceAtLeast(0.0))
        val effectiveUnpacked = when {
            hasCompletedPrcs -> totalUnpacked
            totalUnpacked > EPS -> totalUnpacked
            else -> netFgUnpacked
        }

        if (effectiveUnpacked <= EPS) {
            return "Cannot pack $cleanName: 0 unpacked Finish Goods / completed PRC stock available. Complete production and Final Inspection QC first."
        }
        val activeBatches = batches.filter { it.packingQty > 0.0 }
        if (availableBatches.isNotEmpty() && activeBatches.isEmpty()) {
            return "Allocate packing qty across unpacked PRC/FG batches for $cleanName before saving."
        }
        if (activeBatches.isNotEmpty()) {
            for (row in activeBatches) {
                val bk = row.batchNo.trim().lowercase()
                val batchAvail = unpackedByBatch[bk] ?: 0.0
                if (batchAvail <= EPS) {
                    return "Batch ${row.batchNo} has 0 unpacked completed qty available (already packed or not yet completed)."
                }
                if (row.packingQty > batchAvail + EPS) {
                    return "Batch ${row.batchNo} packing qty (${roundQty(row.packingQty)}) exceeds unpacked available qty ($batchAvail)."
                }
            }
        }
        if (packingQty > effectiveUnpacked + EPS) {
            return "Packing Qty (${roundQty(packingQty)}) for $cleanName exceeds unpacked available stock ($effectiveUnpacked)."
        }

        val allowInwardPass = isBoughtOutItemType(matchedItem?.itemType)
        val reqLabel = if (allowInwardPass) "Inward QC / Final Inspection" else "Final Inspection / Hydro-Pneumatic"
        val (passedReports, totalPassedQty) = computeFinalQcPassSummary(cleanName, qcRecords, items)
        if (passedReports.isEmpty() || totalPassedQty <= EPS) {
            return "QC Gate Blocked: No $reqLabel PASS report found for $cleanName."
        }
        val consumedQcQty = maxOf(alreadyPackedAll, alreadyDispatchedAll)
        val remainingQcPassQty = roundQty((totalPassedQty - consumedQcQty).coerceAtLeast(0.0))
        if (packingQty > remainingQcPassQty + EPS) {
            return "QC Gate Blocked: Packing Qty (${roundQty(packingQty)}) exceeds remaining $reqLabel PASS qty ($remainingQcPassQty of $totalPassedQty passed) for $cleanName."
        }
        return null
    }

    fun evaluateDeliveryChallanGate(
        dcLines: List<Pair<String, Double>>,
        items: List<ItemRecord>,
        qcRecords: List<QcRecord>,
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = "",
        dcBatches: List<ChallanBatchRow> = emptyList(),
        prcs: List<PrcRecord> = emptyList()
    ): List<String> {
        if (dcLines.isEmpty()) return listOf("Add at least one dispatched Finish Goods item.")
        val errors = mutableListOf<String>()
        val requestedByItem = linkedMapOf<String, Pair<String, Double>>()
        dcLines.forEach { (name, qty) ->
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@forEach
            val k = trimmed.lowercase()
            val prev = requestedByItem[k]?.second ?: 0.0
            requestedByItem[k] = trimmed to roundQty(prev + qty.coerceAtLeast(0.0))
        }

        val prevDispatch = if (excludeDispatchId.isNotBlank()) {
            dispatches.firstOrNull { it.id == excludeDispatchId }
        } else null
        val prevCreditByItem = mutableMapOf<String, Double>()
        if (prevDispatch != null &&
            !prevDispatch.status.trim().equals("CANCELLED", ignoreCase = true) &&
            GvplSalesCatalog.effectiveDispatchType(prevDispatch) == "DELIVERY_CHALLAN"
        ) {
            val prevLines = GvplSalesCatalog.parseSalesLines(prevDispatch.itemsJson)
            if (prevLines.isNotEmpty()) {
                prevLines.forEach { ln ->
                    val k = ln.itemName.trim().lowercase()
                    if (k.isNotBlank() && ln.qty > 0.0) {
                        prevCreditByItem[k] = roundQty((prevCreditByItem[k] ?: 0.0) + ln.qty)
                    }
                }
            } else if (prevDispatch.productName.isNotBlank() && prevDispatch.totalQty > 0.0) {
                val k = prevDispatch.productName.trim().lowercase()
                prevCreditByItem[k] = roundQty((prevCreditByItem[k] ?: 0.0) + prevDispatch.totalQty)
            }
        }

        requestedByItem.forEach { (k, pair) ->
            val (displayName, qty) = pair
            if (qty <= 0.0) {
                errors += "$displayName: Dispatch qty must be greater than 0."
                return@forEach
            }
            val matchedItem = items.firstOrNull { it.itemName.trim().lowercase() == k }
            val currentStock = (matchedItem?.stockQty ?: 0.0).coerceAtLeast(0.0)
            val prevCredit = prevCreditByItem[k] ?: 0.0
            val availableStock = roundQty(currentStock + prevCredit)
            if (qty > availableStock + EPS) {
                errors += "Stock Gate Blocked: $displayName dispatch qty ($qty) exceeds available Finish Goods stock ($availableStock)."
            }

            val allowInwardPass = isBoughtOutItemType(matchedItem?.itemType)
            val reqLabel = if (allowInwardPass) "Inward QC / Final Inspection" else "Final Inspection / Hydro-Pneumatic"
            val (passedReports, totalPassedQty) = computeFinalQcPassSummary(displayName, qcRecords, items)
            if (passedReports.isEmpty() || totalPassedQty <= EPS) {
                errors += "QC Gate Blocked: No $reqLabel PASS report found for $displayName."
            } else {
                val alreadyDispatched = computeConsumedQtyByItem(displayName, dispatches, "DELIVERY_CHALLAN", excludeDispatchId)
                val remainingQcPass = roundQty((totalPassedQty - alreadyDispatched).coerceAtLeast(0.0))
                if (qty > remainingQcPass + EPS) {
                    errors += "QC Gate Blocked: $displayName dispatch qty ($qty) exceeds remaining $reqLabel PASS qty ($remainingQcPass of $totalPassedQty passed)."
                }
            }
        }

        val activeDcBatches = dcBatches.filter { it.boxQty > 0.0 }
        if (activeDcBatches.isNotEmpty() && prcs.isNotEmpty()) {
            val dispByBatch = computeDispatchedQtyByBatch(dispatches, excludeDispatchId)
            activeDcBatches.forEach { row ->
                val bKey = row.batchNo.trim().lowercase()
                if (bKey.isBlank()) return@forEach
                if (bKey.startsWith("so-")) {
                    errors += "Batch \"${row.batchNo}\" is a synthetic SO placeholder; allocate a real PRC or FG Store batch."
                    return@forEach
                }
                val matchedPrcs = prcs.filter {
                    it.completedQty > 0.0 && (it.batchNo.trim().lowercase() == bKey || it.prcNo.trim().lowercase() == bKey)
                }
                if (matchedPrcs.isNotEmpty()) {
                    val completedSum = roundQty(matchedPrcs.sumOf { it.completedQty })
                    val usedByOtherDcs = dispByBatch[bKey] ?: 0.0
                    val remBatch = roundQty((completedSum - usedByOtherDcs).coerceAtLeast(0.0))
                    if (row.boxQty > remBatch + EPS) {
                        errors += "Batch ${row.batchNo} dispatch qty (${row.boxQty}) exceeds remaining PRC completed qty ($remBatch)."
                    }
                }
            }
        }
        return errors
    }

    private val PAYLOAD_FIELD_MAX_LENGTHS: Map<String, Map<String, Int>> = mapOf(
        "items" to mapOf("imageThumb" to 85000, "bomSummary" to 8000),
        "purchase_orders" to mapOf("lineItemsText" to 16000, "termsText" to 4000),
        "store_transactions" to mapOf("lineItemsText" to 16000),
        "prcs" to mapOf("requiredMaterialsJson" to 24000, "processRouteJson" to 12000),
        "qc_records" to mapOf("detailsJson" to 16000, "reportImageThumb" to 150000, "photoProofDataUrl" to 150000),
        "dispatches" to mapOf("itemsJson" to 24000, "batchDetailsJson" to 12000, "photoProofDataUrl" to 150000, "boxDetailsText" to 1500),
        "sales_docs" to mapOf("itemsJson" to 32000, "termsAndConditions" to 8000),
        "maintenance_downtime" to mapOf("sparesJson" to 8000),
        "finance_vouchers" to mapOf("itemsJson" to 32000, "packingCratesJson" to 16000),
        "bom_definitions" to mapOf("bomLinesJson" to 64000, "workbenchJson" to 64000),
        "qa_compliance_records" to mapOf("photoProofDataUrl" to 150000),
        "capa_records" to mapOf("photoProofDataUrl" to 150000),
        "company_info" to mapOf("signatureImageDataUrl" to 150000, "stampImageDataUrl" to 150000)
    )

    private val IMAGE_SIZE_KEYS = setOf(
        "photoProofDataUrl",
        "reportImageThumb",
        "imageThumb",
        "signatureImageDataUrl",
        "stampImageDataUrl"
    )

    fun validatePayloadFieldSizes(collectionName: String, payload: Map<String, Any?>): String? {
        val limits = PAYLOAD_FIELD_MAX_LENGTHS[collectionName] ?: return null
        for ((field, maxLen) in limits) {
            val raw = payload[field] as? String ?: continue
            if (raw.length > maxLen) {
                return if (field in IMAGE_SIZE_KEYS) {
                    "Attached image ($field) is too large (${raw.length} chars, max $maxLen). Compress or upload a smaller image; record was not saved."
                } else {
                    "$field data is too large (${raw.length} chars, max $maxLen) and was not saved because truncating would corrupt records. Reduce items or split the document."
                }
            }
        }
        return null
    }
}
