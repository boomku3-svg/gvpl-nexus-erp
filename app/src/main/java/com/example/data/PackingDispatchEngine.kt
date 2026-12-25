package com.example.data

import org.json.JSONObject
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PodStatus {
    PENDING,
    IN_TRANSIT,
    DELIVERED
}

data class DispatchLogisticsMeta(
    val packingNo: String = "",
    val ewayBillNo: String = "",
    val lrDate: String = "",
    val driverPhone: String = "",
    val podStatus: PodStatus = PodStatus.PENDING,
    val podDate: String = "",
    val receivedBy: String = ""
)

data class PackingSlipConsumption(
    val packedQty: Double,
    val dispatchedQty: Double,
    val remainingQty: Double,
    val linkedChallanNos: List<String>
)

data class DispatchQueueRow(
    val order: SalesDocRecord,
    val lineIndex: Int,
    val line: SalesLineItem,
    val orderedQty: Double,
    val fgStockQty: Double,
    val qcPassRemaining: Double,
    val packedQtyForSo: Double,
    val dispatchedQtyForSo: Double,
    val remainingToPack: Double,
    val remainingToDispatch: Double,
    val unpackedBatchStock: Double,
    val canPackNow: Boolean,
    val canDispatchNow: Boolean,
    val effectiveDeliveryDate: String,
    val dueDays: Int?,
    val dueStatus: SalesDueStatus
)

data class RemainingSoChallanPlan(
    val lines: List<SalesLineItem>,
    val batches: List<ChallanBatchRow>,
    val skippedCount: Int,
    val remainingTotalQty: Double,
    val boxCount: Int = 1,
    val netWeightKg: Double = 0.0,
    val grossWeightKg: Double = 0.0,
    val packingStandard: String = "",
    val packingMaterial: String = "",
    val qtyPerBox: Double = 0.0
)

data class PackingToChallanPrefill(
    val prefill: DispatchRecord,
    val consumption: PackingSlipConsumption
)

object PackingDispatchEngine {
    private const val LOGISTICS_MARKER = "[LOGISTICS_JSON]"
    private const val MAX_BOX_DETAILS_LEN = 1450
    private val DATE_ISO_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val DATE_DMY_REGEX = Regex("^\\d{2}[-/]\\d{2}[-/]\\d{4}$")

    fun stripLogisticsMeta(raw: String?): String {
        val s = raw.orEmpty()
        val idx = s.indexOf(LOGISTICS_MARKER)
        if (idx < 0) return s.trim()
        return s.substring(0, idx).trimEnd()
    }

    fun parseLogisticsMeta(raw: String?): DispatchLogisticsMeta {
        val s = raw.orEmpty()
        val idx = s.indexOf(LOGISTICS_MARKER)
        if (idx < 0) return DispatchLogisticsMeta()
        val jsonPart = s.substring(idx + LOGISTICS_MARKER.length).trim()
        if (jsonPart.isBlank()) return DispatchLogisticsMeta()
        return runCatching {
            val o = JSONObject(jsonPart)
            val rawPod = o.optString("podStatus", o.optString("ps", "PENDING"))
                .trim().uppercase(Locale.US)
            val podStatus = when (rawPod) {
                "DELIVERED" -> PodStatus.DELIVERED
                "IN_TRANSIT" -> PodStatus.IN_TRANSIT
                else -> PodStatus.PENDING
            }
            DispatchLogisticsMeta(
                packingNo = o.optString("packingNo", o.optString("p", "")).trim(),
                ewayBillNo = o.optString("ewayBillNo", o.optString("e", "")).trim(),
                lrDate = o.optString("lrDate", o.optString("ld", "")).trim(),
                driverPhone = o.optString("driverPhone", o.optString("dp", "")).trim(),
                podStatus = podStatus,
                podDate = o.optString("podDate", o.optString("pd", "")).trim(),
                receivedBy = o.optString("receivedBy", o.optString("rb", "")).trim()
            )
        }.getOrDefault(DispatchLogisticsMeta())
    }

    fun serializeBoxDetailsWithLogistics(plainText: String, meta: DispatchLogisticsMeta): String {
        val cleanPlain = stripLogisticsMeta(plainText)
        val obj = JSONObject()
        if (meta.packingNo.isNotBlank()) obj.put("p", meta.packingNo.trim())
        if (meta.ewayBillNo.isNotBlank()) obj.put("e", meta.ewayBillNo.trim())
        if (meta.lrDate.isNotBlank()) obj.put("ld", meta.lrDate.trim())
        if (meta.driverPhone.isNotBlank()) obj.put("dp", meta.driverPhone.trim())
        if (meta.podStatus != PodStatus.PENDING) obj.put("ps", meta.podStatus.name)
        if (meta.podDate.isNotBlank()) obj.put("pd", meta.podDate.trim())
        if (meta.receivedBy.isNotBlank()) obj.put("rb", meta.receivedBy.trim())

        if (obj.length() == 0) {
            return cleanPlain.take(MAX_BOX_DETAILS_LEN)
        }
        val trailer = "${if (cleanPlain.isNotEmpty()) "\n" else ""}$LOGISTICS_MARKER$obj"
        val maxPlain = (MAX_BOX_DETAILS_LEN - trailer.length).coerceAtLeast(0)
        return "${cleanPlain.take(maxPlain)}$trailer".take(MAX_BOX_DETAILS_LEN)
    }

    fun extractLinkedPackingNo(d: DispatchRecord?): String {
        if (d == null) return ""
        val meta = parseLogisticsMeta(d.boxDetailsText)
        if (meta.packingNo.isNotBlank()) return meta.packingNo
        val match = Regex("from\\s+packing\\s+([A-Z0-9/_-]+)", RegexOption.IGNORE_CASE).find(d.remark)
        return match?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    fun validateDispatchLogisticsMeta(
        meta: DispatchLogisticsMeta,
        dispatchDate: String = ""
    ): List<String> {
        val errors = mutableListOf<String>()
        if (meta.ewayBillNo.isNotBlank()) {
            val clean = meta.ewayBillNo.replace(Regex("\\s+"), "")
            if (!Regex("^\\d{12}$").matches(clean)) {
                errors += "E-Way Bill No. must be a valid 12-digit number."
            }
        }
        if (meta.driverPhone.isNotBlank()) {
            val digits = meta.driverPhone.filter { it.isDigit() }
            if (digits.length < 10) {
                errors += "Driver Phone must have at least 10 digits."
            }
        }
        fun validDate(d: String) = DATE_ISO_REGEX.matches(d) || DATE_DMY_REGEX.matches(d)
        if (meta.lrDate.isNotBlank() && !validDate(meta.lrDate)) {
            errors += "Invalid LR Date \"${meta.lrDate}\"."
        }
        if (meta.podDate.isNotBlank() && !validDate(meta.podDate)) {
            errors += "Invalid POD Delivery Date \"${meta.podDate}\"."
        }
        if (meta.podDate.isNotBlank() &&
            dispatchDate.isNotBlank() &&
            DATE_ISO_REGEX.matches(meta.podDate) &&
            DATE_ISO_REGEX.matches(dispatchDate) &&
            meta.podDate < dispatchDate
        ) {
            errors += "POD Date (${meta.podDate}) cannot be before Dispatch Date ($dispatchDate)."
        }
        if (meta.podStatus == PodStatus.DELIVERED && meta.podDate.isBlank() && meta.receivedBy.isBlank()) {
            errors += "Enter POD Date or Receiver Name when marking POD as DELIVERED."
        }
        return errors
    }

    fun computePackingSlipConsumption(
        packing: DispatchRecord,
        allDispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): PackingSlipConsumption {
        val packedQty = SalesValidation.roundQty(packing.totalQty.coerceAtLeast(0.0))
        val pkNoKey = SalesValidation.normKey(packing.dispatchNo)
        val pkProdKey = SalesValidation.normKey(packing.productName)
        val pkSoKey = SalesValidation.normKey(packing.soNo)
        val pkPrcKey = SalesValidation.normKey(packing.prcNo)
        if (pkNoKey.isBlank()) {
            return PackingSlipConsumption(packedQty, 0.0, packedQty, emptyList())
        }

        var dispatchedQty = 0.0
        val linkedChallans = mutableListOf<String>()

        allDispatches.forEach { d ->
            if (excludeDispatchId.isNotBlank() && d.id == excludeDispatchId) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "DELIVERY_CHALLAN") return@forEach
            if (d.status.trim().equals("CANCELLED", ignoreCase = true)) return@forEach

            val explicitPacking = SalesValidation.normKey(extractLinkedPackingNo(d))
            val matchesExplicit = explicitPacking == pkNoKey
            val matchesFallback = explicitPacking.isBlank() &&
                pkSoKey.isNotBlank() &&
                pkPrcKey.isNotBlank() &&
                SalesValidation.normKey(d.soNo) == pkSoKey &&
                SalesValidation.normKey(d.prcNo) == pkPrcKey

            if (!matchesExplicit && !matchesFallback) return@forEach

            val dcLines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
            var qty = if (dcLines.isNotEmpty() && pkProdKey.isNotBlank()) {
                val matchedSum = dcLines
                    .filter { SalesValidation.normKey(it.itemName) == pkProdKey }
                    .sumOf { it.qty.coerceAtLeast(0.0) }
                if (matchedSum <= 0.0 && dcLines.size == 1) dcLines.first().qty.coerceAtLeast(0.0) else matchedSum
            } else {
                d.totalQty.coerceAtLeast(0.0)
            }
            qty = SalesValidation.roundQty(qty)
            if (qty > 0.0) {
                dispatchedQty = SalesValidation.roundQty(dispatchedQty + qty)
                if (d.dispatchNo.isNotBlank()) linkedChallans += d.dispatchNo
            }
        }

        val remainingQty = SalesValidation.roundQty((packedQty - dispatchedQty).coerceAtLeast(0.0))
        return PackingSlipConsumption(packedQty, dispatchedQty, remainingQty, linkedChallans)
    }

    fun computeDispatchQueueRows(
        salesDocs: List<SalesDocRecord>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        dispatches: List<DispatchRecord>
    ): List<DispatchQueueRow> {
        val closedOrderStatuses = setOf("COMPLETED", "SHORT_CLOSED", "CANCELLED", "CLOSED", "REGRETTED")
        val openOrders = salesDocs.filter {
            it.docType.equals("SALES_ORDER", true) &&
                it.status.trim().uppercase(Locale.US) !in closedOrderStatuses
        }
        val rows = mutableListOf<DispatchQueueRow>()
        openOrders.forEach { order ->
            val lines = GvplSalesCatalog.parseSalesLines(order.itemsJson)
            val packedMap = SalesValidation.computeAlreadyPackedForSo(order.docNo, dispatches)
            val dispMap = ErpValidation.computeAlreadyDispatchedForSo(order.docNo, dispatches)

            lines.forEachIndexed { idx, line ->
                val k = SalesValidation.normKey(line.itemName)
                if (k.isBlank()) return@forEachIndexed
                val orderedQty = SalesValidation.roundQty(line.qty.coerceAtLeast(0.0))
                if (orderedQty <= 0.0) return@forEachIndexed

                val matchedItem = items.firstOrNull {
                    (line.itemId.isNotBlank() && it.id == line.itemId) ||
                        SalesValidation.normKey(it.itemName) == k
                }
                val fgStockQty = SalesValidation.roundQty((matchedItem?.stockQty ?: 0.0).coerceAtLeast(0.0))
                val (_, totalPassedQty) = ErpValidation.computeFinalQcPassSummary(line.itemName, qcRecords, items)
                val totalDispItem = ErpValidation.computeConsumedQtyByItem(line.itemName, dispatches, "DELIVERY_CHALLAN")
                val qcPassRemaining = SalesValidation.roundQty((totalPassedQty - totalDispItem).coerceAtLeast(0.0))

                val packedQtyForSo = SalesValidation.roundQty(packedMap[k] ?: 0.0)
                val dispatchedQtyForSo = SalesValidation.roundQty(dispMap[k] ?: 0.0)
                val remainingToDispatch = SalesValidation.roundQty((orderedQty - dispatchedQtyForSo).coerceAtLeast(0.0))
                if (remainingToDispatch <= SalesValidation.EPS) return@forEachIndexed

                val remainingToPack = SalesValidation.roundQty(
                    (orderedQty - max(packedQtyForSo, dispatchedQtyForSo)).coerceAtLeast(0.0)
                )
                val unpackedBatches = ErpValidation.computeUnpackedPrcBatches(line.itemName, items, prcs, dispatches)
                val unpackedBatchStock = SalesValidation.roundQty(unpackedBatches.sumOf { it.currentStock.coerceAtLeast(0.0) })
                val effDate = line.deliveryDate.ifBlank { order.deliveryDate }
                val dueDays = GvplSalesCatalog.computeDueDays(effDate)

                rows += DispatchQueueRow(
                    order = order,
                    lineIndex = idx,
                    line = line,
                    orderedQty = orderedQty,
                    fgStockQty = fgStockQty,
                    qcPassRemaining = qcPassRemaining,
                    packedQtyForSo = packedQtyForSo,
                    dispatchedQtyForSo = dispatchedQtyForSo,
                    remainingToPack = remainingToPack,
                    remainingToDispatch = remainingToDispatch,
                    unpackedBatchStock = unpackedBatchStock,
                    canPackNow = remainingToPack > SalesValidation.EPS &&
                        unpackedBatchStock > SalesValidation.EPS &&
                        qcPassRemaining > SalesValidation.EPS,
                    canDispatchNow = remainingToDispatch > SalesValidation.EPS &&
                        fgStockQty > SalesValidation.EPS &&
                        qcPassRemaining > SalesValidation.EPS,
                    effectiveDeliveryDate = effDate,
                    dueDays = dueDays,
                    dueStatus = SalesValidation.computeSalesDueStatus(dueDays, remainingToDispatch)
                )
            }
        }
        return rows.sortedBy { it.dueDays ?: 9999 }
    }

    fun computeChallanBatchesForItem(
        itemName: String,
        targetQty: Double,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): List<ChallanBatchRow> {
        val key = SalesValidation.normKey(itemName)
        if (key.isBlank()) return emptyList()
        val dispatchedByBatch = ErpValidation.computeDispatchedQtyByBatch(dispatches, excludeDispatchId)
        val candidates = mutableListOf<Triple<String, String, Double>>()

        prcs.forEach { p ->
            if (SalesValidation.normKey(p.productName) != key) return@forEach
            val completed = p.completedQty.coerceAtLeast(0.0)
            if (completed <= 0.0) return@forEach
            val batchId = p.batchNo.trim().ifBlank { p.prcNo.trim() }
            if (batchId.isBlank()) return@forEach
            val prevDisp = max(
                dispatchedByBatch[SalesValidation.normKey(batchId)] ?: 0.0,
                dispatchedByBatch[SalesValidation.normKey(p.prcNo)] ?: 0.0
            )
            val rem = SalesValidation.roundQty((completed - prevDisp).coerceAtLeast(0.0))
            if (rem > SalesValidation.EPS) {
                candidates += Triple("FG Store", batchId, rem)
            }
        }

        if (candidates.isEmpty()) {
            val item = items.firstOrNull { SalesValidation.normKey(it.itemName) == key }
            val fgStock = (item?.stockQty ?: 0.0).coerceAtLeast(0.0)
            if (fgStock > SalesValidation.EPS) {
                val code = item?.itemCode?.trim()?.ifBlank { "STOCK" } ?: "STOCK"
                candidates += Triple("FG Store", "FG-$code", SalesValidation.roundQty(fgStock))
            }
        }

        var left = targetQty.coerceAtLeast(0.0)
        return candidates.map { (loc, batchNo, stock) ->
            val take = SalesValidation.roundQty(min(left, stock))
            left = SalesValidation.roundQty((left - take).coerceAtLeast(0.0))
            ChallanBatchRow(location = loc, batchNo = batchNo, stock = stock, boxQty = take)
        }
    }

    fun buildChallanPrefillFromSoRemaining(
        so: SalesDocRecord,
        dispatches: List<DispatchRecord>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        excludeDispatchId: String = "",
        bomDefinitions: List<BomDefinitionRecord> = emptyList()
    ): RemainingSoChallanPlan {
        val rawLines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
        val alreadyDispatched = ErpValidation.computeAlreadyDispatchedForSo(so.docNo, dispatches, excludeDispatchId).toMutableMap()
        val openLines = mutableListOf<SalesLineItem>()
        val allBatches = mutableListOf<ChallanBatchRow>()
        val usedBatchKeys = mutableSetOf<String>()
        var skippedCount = 0
        var totalBoxes = 0
        var totalNetWt = 0.0
        var totalGrossWt = 0.0
        var firstPackingStandard = ""
        var firstPackingMaterial = ""
        var firstQtyPerBox = 0.0

        rawLines.forEach { l ->
            val k = SalesValidation.normKey(l.itemName)
            val prev = (alreadyDispatched[k] ?: 0.0).coerceAtLeast(0.0)
            val rem = SalesValidation.roundQty((l.qty - prev).coerceAtLeast(0.0))
            alreadyDispatched[k] = SalesValidation.roundQty(prev + rem)
            if (rem <= SalesValidation.EPS) {
                skippedCount += 1
                return@forEach
            }
            openLines += l.copy(qty = rem)
            val matchedItem = items.firstOrNull { SalesValidation.normKey(it.itemName) == k }
            val wb = ItemWorkbenchCatalog.resolveWorkbench(l.itemName, items, bomDefinitions)
            val std = wb?.packingStandards?.firstOrNull()
            val qpb = std?.qtyPerBox?.takeIf { it > 0.0 } ?: 10.0
            val lineBoxes = max(1, ceil(rem / max(1.0, qpb)).toInt())
            val unitWt = when {
                std != null && std.netWeightKg > 0.0 && std.qtyPerBox > 0.0 -> std.netWeightKg / std.qtyPerBox
                (matchedItem?.weightKg ?: 0.0) > 0.0 -> matchedItem?.weightKg ?: 0.0
                else -> l.fgWeightKg.coerceAtLeast(0.0)
            }
            val tarePerBox = if (std != null && std.grossWeightKg > std.netWeightKg && std.netWeightKg > 0.0) {
                std.grossWeightKg - std.netWeightKg
            } else {
                0.8
            }
            val lineNet = SalesValidation.roundQty(rem * unitWt)
            val lineGross = if (lineNet > 0.0) SalesValidation.roundQty(lineNet + lineBoxes * tarePerBox) else 0.0
            totalBoxes += lineBoxes
            totalNetWt = SalesValidation.roundQty(totalNetWt + lineNet)
            totalGrossWt = SalesValidation.roundQty(totalGrossWt + lineGross)
            if (firstPackingStandard.isBlank()) {
                firstPackingStandard = std?.packingType?.takeIf { it.isNotBlank() }
                    ?: matchedItem?.packingType?.takeIf { it.isNotBlank() && !it.equals("No", true) }
                    ?: ""
            }
            if (firstPackingMaterial.isBlank() && std != null && std.boxDimensions.isNotBlank()) {
                firstPackingMaterial = "${std.packingType.ifBlank { "Box" }} (${std.boxDimensions})"
            }
            if (firstQtyPerBox <= 0.0 && std != null && std.qtyPerBox > 0.0) {
                firstQtyPerBox = std.qtyPerBox
            }

            val batches = computeChallanBatchesForItem(l.itemName, rem, items, prcs, dispatches, excludeDispatchId)
            batches.forEach { b ->
                val bk = SalesValidation.normKey(b.batchNo)
                if (usedBatchKeys.add(bk)) allBatches += b
            }
        }

        return RemainingSoChallanPlan(
            lines = openLines,
            batches = allBatches,
            skippedCount = skippedCount,
            remainingTotalQty = SalesValidation.roundQty(openLines.sumOf { it.qty }),
            boxCount = max(1, totalBoxes),
            netWeightKg = totalNetWt,
            grossWeightKg = totalGrossWt,
            packingStandard = firstPackingStandard,
            packingMaterial = firstPackingMaterial,
            qtyPerBox = firstQtyPerBox
        )
    }

    fun buildChallanPrefillFromPacking(
        packing: DispatchRecord,
        allDispatches: List<DispatchRecord>,
        allSalesDocs: List<SalesDocRecord>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>
    ): PackingToChallanPrefill {
        val consumption = computePackingSlipConsumption(packing, allDispatches)
        val qtyToDispatch = consumption.remainingQty
        val packedTotal = max(1.0, if (consumption.packedQty > 0.0) consumption.packedQty else packing.totalQty)
        val ratio = min(1.0, qtyToDispatch / packedTotal)

        val matchedSo = packing.soNo.takeIf { it.isNotBlank() }?.let { soNo ->
            allSalesDocs.firstOrNull {
                it.docType.equals("SALES_ORDER", true) &&
                    SalesValidation.normKey(it.docNo) == SalesValidation.normKey(soNo)
            }
        }
        val soLines = matchedSo?.let { GvplSalesCatalog.parseSalesLines(it.itemsJson) } ?: emptyList()
        val matchedSoLine = soLines.firstOrNull { SalesValidation.normKey(it.itemName) == SalesValidation.normKey(packing.productName) }
        val matchedItem = items.firstOrNull { SalesValidation.normKey(it.itemName) == SalesValidation.normKey(packing.productName) }

        val challanLine = SalesLineItem(
            itemId = matchedSoLine?.itemId ?: matchedItem?.id.orEmpty(),
            itemCode = matchedSoLine?.itemCode ?: matchedItem?.itemCode.orEmpty(),
            itemName = packing.productName.ifBlank { matchedSoLine?.itemName.orEmpty() },
            partDrgNo = matchedSoLine?.partDrgNo.orEmpty(),
            materialGrade = matchedSoLine?.materialGrade ?: matchedItem?.materialGrade.orEmpty(),
            hsnCode = matchedSoLine?.hsnCode ?: matchedItem?.hsnCode?.ifBlank { "84818030" } ?: "84818030",
            uom = matchedSoLine?.uom ?: matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
            fgWeightKg = matchedSoLine?.fgWeightKg ?: matchedItem?.weightKg ?: 0.0,
            qty = qtyToDispatch,
            price = matchedSoLine?.price ?: matchedItem?.price ?: 0.0,
            discPercent = matchedSoLine?.discPercent ?: 0.0,
            gstPercent = matchedSoLine?.gstPercent ?: matchedItem?.gstPercent?.takeIf { it > 0.0 } ?: 18.0,
            revisionNo = matchedSoLine?.revisionNo.orEmpty(),
            drawingReceipt = matchedSoLine?.drawingReceipt ?: "NO",
            deliveryDate = matchedSo?.deliveryDate.orEmpty(),
            remark = "From Packing ${packing.dispatchNo}"
        )

        val pkBatches = GvplSalesCatalog.parsePackingBatches(packing.batchDetailsJson)
        val packedByBatch = ErpValidation.computePackedQtyByBatch(allDispatches)
        val dispByBatch = ErpValidation.computeDispatchedQtyByBatch(allDispatches)
        var dcBatches: List<ChallanBatchRow> = emptyList()

        if (pkBatches.isNotEmpty() && qtyToDispatch > 0.0) {
            var left = qtyToDispatch
            dcBatches = pkBatches
                .filter { it.packingQty > 0.0 }
                .mapNotNull { b ->
                    val bk = SalesValidation.normKey(b.batchNo)
                    val alreadyDisp = dispByBatch[bk] ?: 0.0
                    val maxAvail = SalesValidation.roundQty(((packedByBatch[bk] ?: b.packingQty) - alreadyDisp).coerceAtLeast(0.0))
                    val take = SalesValidation.roundQty(min(left, min(b.packingQty, if (maxAvail > 0.0) maxAvail else b.packingQty)))
                    left = SalesValidation.roundQty((left - take).coerceAtLeast(0.0))
                    if (take <= 0.0) null
                    else ChallanBatchRow(
                        location = "FG Store",
                        batchNo = b.batchNo,
                        stock = if (maxAvail > 0.0) maxAvail else b.currentStock.coerceAtLeast(0.0),
                        boxQty = take
                    )
                }
        }
        if (dcBatches.isEmpty() && qtyToDispatch > 0.0) {
            dcBatches = computeChallanBatchesForItem(
                itemName = packing.productName,
                targetQty = qtyToDispatch,
                items = items,
                prcs = prcs,
                dispatches = allDispatches
            )
        }

        val boxCount = if (packing.qtyPerBox > 0.0) {
            max(1, ceil(qtyToDispatch / packing.qtyPerBox).toInt())
        } else {
            max(1, (packing.boxCount.coerceAtLeast(1) * ratio).roundToInt())
        }
        val netWt = SalesValidation.roundQty((packing.netWeightKg.coerceAtLeast(0.0) * ratio))
        val grossWt = max(netWt, SalesValidation.roundQty((packing.grossWeightKg.coerceAtLeast(0.0) * ratio)))
        val logistics = DispatchLogisticsMeta(packingNo = packing.dispatchNo)

        val prefill = DispatchRecord(
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "",
            dispatchDate = GvplSalesCatalog.todayIso(),
            targetDate = packing.targetDate.ifBlank { matchedSo?.deliveryDate.orEmpty() },
            soNo = packing.soNo,
            prcNo = packing.prcNo,
            customerName = packing.customerName,
            customerGstin = packing.customerGstin.ifBlank { matchedSo?.customerGstin.orEmpty() },
            poNo = packing.poNo.ifBlank { matchedSo?.refNo.orEmpty() },
            poDate = packing.poDate.ifBlank { matchedSo?.refDate.orEmpty() },
            shipTo = packing.shipTo,
            productName = packing.productName,
            packingMaterial = packing.packingMaterial,
            qtyPerBox = packing.qtyPerBox,
            packingStandard = packing.packingStandard,
            boxCount = boxCount,
            totalQty = qtyToDispatch,
            netWeightKg = netWt,
            grossWeightKg = grossWt,
            boxDetailsText = serializeBoxDetailsWithLogistics(stripLogisticsMeta(packing.boxDetailsText), logistics),
            itemsJson = GvplSalesCatalog.serializeSalesLines(if (qtyToDispatch > 0.0) listOf(challanLine) else emptyList()),
            batchDetailsJson = GvplSalesCatalog.serializeChallanBatches(dcBatches),
            remark = "From Packing ${packing.dispatchNo}",
            status = "READY"
        )
        return PackingToChallanPrefill(prefill = prefill, consumption = consumption)
    }

    fun buildPackingPrefillFromQueueRow(
        row: DispatchQueueRow,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>,
        bomDefinitions: List<BomDefinitionRecord> = emptyList()
    ): DispatchRecord {
        val batches = ErpValidation.computeUnpackedPrcBatches(row.line.itemName, items, prcs, dispatches)
        var left = row.remainingToPack
        val allocated = batches.map { b ->
            val take = SalesValidation.roundQty(min(left, b.currentStock))
            left = SalesValidation.roundQty((left - take).coerceAtLeast(0.0))
            b.copy(packingQty = take)
        }
        val totalPack = SalesValidation.roundQty(allocated.sumOf { it.packingQty }).takeIf { it > 0.0 } ?: row.remainingToPack
        val matchedItem = items.firstOrNull { SalesValidation.normKey(it.itemName) == SalesValidation.normKey(row.line.itemName) }
        val wb = ItemWorkbenchCatalog.resolveWorkbench(row.line.itemName, items, bomDefinitions)
        val std = wb?.packingStandards?.firstOrNull()
        val qtyPerBox = std?.qtyPerBox?.takeIf { it > 0.0 } ?: 10.0
        val boxCount = max(1, ceil(totalPack / max(1.0, qtyPerBox)).toInt())
        val unitWt = when {
            std != null && std.netWeightKg > 0.0 && std.qtyPerBox > 0.0 -> std.netWeightKg / std.qtyPerBox
            (matchedItem?.weightKg ?: 0.0) > 0.0 -> matchedItem?.weightKg ?: 0.0
            else -> row.line.fgWeightKg
        }
        val tarePerBox = if (std != null && std.grossWeightKg > std.netWeightKg && std.netWeightKg > 0.0) {
            std.grossWeightKg - std.netWeightKg
        } else {
            0.8
        }
        val netWt = SalesValidation.roundQty(totalPack * unitWt)
        val packingStandard = std?.packingType?.takeIf { it.isNotBlank() }
            ?: matchedItem?.packingType?.takeIf { it.isNotBlank() && !it.equals("No", true) }
            ?: "Standard Box"
        val packingMaterial = if (std != null && std.boxDimensions.isNotBlank()) {
            "${std.packingType.ifBlank { "Box" }} (${std.boxDimensions})"
        } else {
            "18*11*12 inch Box"
        }

        return DispatchRecord(
            recordType = "PACKING",
            dispatchDate = GvplSalesCatalog.todayIso(),
            targetDate = row.effectiveDeliveryDate,
            soNo = row.order.docNo,
            customerName = row.order.customerName,
            customerGstin = row.order.customerGstin,
            poNo = row.order.refNo,
            poDate = row.order.refDate,
            shipTo = "",
            productName = row.line.itemName,
            packingMaterial = packingMaterial,
            packingStandard = packingStandard,
            qtyPerBox = qtyPerBox,
            boxCount = boxCount,
            totalQty = totalPack,
            netWeightKg = netWt,
            grossWeightKg = if (netWt > 0.0) SalesValidation.roundQty(netWt + boxCount * tarePerBox) else 0.0,
            batchDetailsJson = GvplSalesCatalog.serializePackingBatches(allocated),
            status = "PACKING",
            remark = "Against SO ${row.order.docNo}"
        )
    }

    fun findLinkedInvoiceForChallan(
        dc: DispatchRecord,
        financeVouchers: List<FinanceVoucherRecord>
    ): FinanceVoucherRecord? {
        val dcNoKey = SalesValidation.normKey(dc.dispatchNo)
        val invNoKey = SalesValidation.normKey(dc.invoiceNo)
        return financeVouchers.firstOrNull { v ->
            if (v.status.trim().equals("CANCELLED", true)) return@firstOrNull false
            val vt = v.voucherType.trim().uppercase(Locale.US)
            if (vt != "SALES_INVOICE" && vt != "EXPORT_INVOICE") return@firstOrNull false
            (dcNoKey.isNotBlank() && SalesValidation.normKey(v.refDocNo) == dcNoKey) ||
                (invNoKey.isNotBlank() && SalesValidation.normKey(v.voucherNo) == invNoKey)
        }
    }
}
