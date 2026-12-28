package com.example.data

import kotlin.math.max
import kotlin.math.round

data class OrderStageBreakdown(
    val rmPct: Int = 0,       // 0..100 raw (weighted 15%)
    val shopPct: Int = 0,     // 0..100 raw (weighted 45%)
    val qcPct: Int = 0,       // 0..100 raw (weighted 20%)
    val dispatchPct: Int = 0, // 0..100 raw (weighted 20%)
    val weightedPct: Int = 0  // 0..100 overall weighted %
)

data class OrderLineTracking360(
    val lineIndex: Int,
    val soLineKey: String,
    val line: SalesLineItem,
    val orderQty: Double,
    val rmIssuedQty: Double,
    val inProductionQty: Double,
    val completedPrcQty: Double,
    val atVendorQty: Double,
    val activeVendorName: String,
    val qcPassedQty: Double,
    val packedQty: Double,
    val dispatchedQty: Double,
    val serials: List<String>,
    val breakdown: OrderStageBreakdown,
    val bottleneckLabel: String,
    val bottleneckTone: String // danger | warn | info | success
)

data class OrderProfitabilitySummary(
    val soValue: Double = 0.0,
    val invoicedValue: Double = 0.0,
    val rmCost: Double = 0.0,
    val outsourceCost: Double = 0.0,
    val shopLaborCost: Double = 0.0,
    val totalEstimatedCost: Double = 0.0,
    val grossMargin: Double = 0.0,
    val marginPct: Double = 0.0
)

data class SalesOrder360Dossier(
    val order: SalesDocRecord,
    val lines: List<OrderLineTracking360>,
    val totalOrderQty: Double,
    val totalRmIssuedQty: Double,
    val totalWipQty: Double,
    val totalAtVendorQty: Double,
    val totalQcPassedQty: Double,
    val totalPackedQty: Double,
    val totalDispatchedQty: Double,
    val breakdown: OrderStageBreakdown,
    val bottleneckLabel: String,
    val bottleneckTone: String,
    val isFullyCompleted: Boolean,
    val linkedRmIssues: List<StoreTxnRecord>,
    val linkedPrcs: List<PrcRecord>,
    val linkedChallans: List<OutsourceChallanRecord>,
    val linkedQcs: List<QcRecord>,
    val linkedSerials: List<ValveSerialRecord>,
    val linkedPacking: List<DispatchRecord>,
    val linkedDispatches: List<DispatchRecord>,
    val linkedInvoices: List<FinanceVoucherRecord>,
    val heatNumbers: List<String>,
    val vendorNames: List<String>,
    val profitability: OrderProfitabilitySummary
)

data class OrderShortageAlert(
    val soNo: String,
    val customerName: String,
    val itemName: String,
    val openOrderQty: Double,
    val availableFgQty: Double,
    val inProductionWipQty: Double,
    val shortageQty: Double
)

object OrderTracking360Engine {
    const val WEIGHT_RM = 0.15
    const val WEIGHT_SHOP = 0.45
    const val WEIGHT_QC = 0.20
    const val WEIGHT_DISPATCH = 0.20

    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private fun norm(s: String?): String = s.orEmpty().trim().uppercase()
    private fun r2(v: Double): Double = round(v * 100.0) / 100.0
    private fun clampPct(ratio: Double): Int {
        if (!ratio.isFinite()) return 0
        return round(ratio.coerceIn(0.0, 1.0) * 100.0).toInt()
    }

    fun computeWeightedCompletion(
        rmRatio: Double,
        shopRatio: Double,
        qcRatio: Double,
        dispatchRatio: Double
    ): OrderStageBreakdown {
        val safeRm = if (rmRatio.isFinite()) rmRatio.coerceIn(0.0, 1.0) else 0.0
        val safeShop = if (shopRatio.isFinite()) shopRatio.coerceIn(0.0, 1.0) else 0.0
        val safeQc = if (qcRatio.isFinite()) qcRatio.coerceIn(0.0, 1.0) else 0.0
        val safeDisp = if (dispatchRatio.isFinite()) dispatchRatio.coerceIn(0.0, 1.0) else 0.0
        val weighted = safeRm * WEIGHT_RM + safeShop * WEIGHT_SHOP + safeQc * WEIGHT_QC + safeDisp * WEIGHT_DISPATCH
        return OrderStageBreakdown(
            rmPct = clampPct(safeRm),
            shopPct = clampPct(safeShop),
            qcPct = clampPct(safeQc),
            dispatchPct = clampPct(safeDisp),
            weightedPct = clampPct(weighted)
        )
    }

    private fun resolveBottleneck(
        orderQty: Double,
        rmIssuedQty: Double,
        atVendorQty: Double,
        activeVendorName: String,
        overdueVendorCount: Int,
        completedPrcQty: Double,
        inProductionQty: Double,
        qcPassedQty: Double,
        packedQty: Double,
        dispatchedQty: Double,
        soStatus: String
    ): Pair<String, String> {
        val st = norm(soStatus)
        if (st == "COMPLETED" || (orderQty > 0.0 && dispatchedQty >= orderQty)) {
            return "Completed" to "success"
        }
        if (st == "CANCELLED" || st == "SHORT_CLOSED") {
            return (if (st == "CANCELLED") "Cancelled" else "Short Closed") to "warn"
        }
        if (orderQty <= 0.0) {
            return "No Line Qty" to "warn"
        }
        if (packedQty >= orderQty || (qcPassedQty >= orderQty && dispatchedQty < orderQty)) {
            return "Ready for Dispatch" to "info"
        }
        if (atVendorQty > 0.0) {
            val suffix = if (overdueVendorCount > 0) " (Overdue)" else ""
            val vName = activeVendorName.ifBlank { "Vendor" }
            return "At Vendor: $vName$suffix" to (if (overdueVendorCount > 0) "danger" else "warn")
        }
        if (completedPrcQty >= orderQty && qcPassedQty < orderQty) {
            return "Awaiting Hydro QC" to "info"
        }
        if (rmIssuedQty < orderQty && inProductionQty <= 0.0 && completedPrcQty <= 0.0) {
            val short = r2((orderQty - rmIssuedQty).coerceAtLeast(0.0))
            val shortTxt = if (short % 1.0 == 0.0) short.toInt().toString() else short.toString()
            return "RM Shortage: $shortTxt" to "danger"
        }
        if (inProductionQty > 0.0) {
            return "In Production (${inProductionQty.toInt()} WIP)" to "info"
        }
        if (qcPassedQty < orderQty && completedPrcQty > 0.0) {
            return "Awaiting Hydro QC" to "info"
        }
        return "Pending Planning" to "warn"
    }

    private fun isChallanOverdue(ch: OutsourceChallanRecord, todayIso: String): Boolean {
        if (ch.status != "PENDING" || ch.pendingQty <= 0.0) return false
        val due = ch.expectedReturnDate.ifBlank { ch.deliveryDate }.trim().take(10)
        if (!ISO_DATE_REGEX.matches(due)) return false
        return due < todayIso
    }

    fun buildSalesOrder360Dossier(
        order: SalesDocRecord,
        storeTxns: List<StoreTxnRecord>,
        prcs: List<PrcRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        qcRecords: List<QcRecord>,
        valveSerials: List<ValveSerialRecord>,
        dispatches: List<DispatchRecord>,
        financeVouchers: List<FinanceVoucherRecord>,
        todayIso: String = GvplSalesCatalog.todayIso()
    ): SalesOrder360Dossier {
        val soKey = norm(order.docNo)
        val parsedLines = GvplSalesCatalog.parseSalesLines(order.itemsJson)

        val linkedPrcs = prcs.filter { soKey.isNotEmpty() && norm(it.soNo) == soKey }
        val linkedPrcNos = linkedPrcs.map { norm(it.prcNo) }.filter { it.isNotEmpty() }.toSet()

        val linkedRmIssues = storeTxns.filter { t ->
            t.txnType == "RM_ISSUE" &&
                ((soKey.isNotEmpty() && norm(t.soNo) == soKey) || (t.prcNo.isNotBlank() && linkedPrcNos.contains(norm(t.prcNo))))
        }

        val linkedChallans = outsourceChallans.filter { c ->
            (soKey.isNotEmpty() && norm(c.soNo) == soKey) || (c.prcNo.isNotBlank() && linkedPrcNos.contains(norm(c.prcNo)))
        }

        val linkedQcs = qcRecords.filter { q ->
            (soKey.isNotEmpty() && norm(q.refDocNo) == soKey) || (q.prcNo.isNotBlank() && linkedPrcNos.contains(norm(q.prcNo)))
        }

        val linkedSerials = valveSerials.filter { s ->
            (soKey.isNotEmpty() && norm(s.soNo) == soKey) || (s.prcNo.isNotBlank() && linkedPrcNos.contains(norm(s.prcNo)))
        }

        val linkedDispAll = dispatches.filter { d ->
            (soKey.isNotEmpty() && norm(d.soNo) == soKey) || (d.prcNo.isNotBlank() && linkedPrcNos.contains(norm(d.prcNo)))
        }
        val linkedPacking = linkedDispAll.filter { GvplSalesCatalog.effectiveDispatchType(it) == "PACKING" }
        val linkedDispatches = linkedDispAll.filter {
            GvplSalesCatalog.effectiveDispatchType(it) == "DELIVERY_CHALLAN" && it.status != "CANCELLED"
        }

        val linkedInvoices = financeVouchers.filter { v ->
            (v.voucherType == "SALES_INVOICE" || v.voucherType == "EXPORT_INVOICE") &&
                v.status != "CANCELLED" &&
                ((soKey.isNotEmpty() && norm(v.soOrPoNo) == soKey) ||
                    (soKey.isNotEmpty() && norm(v.refDocNo) == soKey) ||
                    linkedDispatches.any { d -> d.dispatchNo.isNotBlank() && norm(v.refDocNo) == norm(d.dispatchNo) } ||
                    linkedDispatches.any { d -> d.invoiceNo.isNotBlank() && norm(v.voucherNo) == norm(d.invoiceNo) })
        }

        val lines = parsedLines.mapIndexed { idx, line ->
            val soLineKey = ValveSerialCounterEngine.makeSoLineKey(order.docNo, idx)
            val lineKeyNorm = norm(soLineKey)
            val itemKey = norm(line.itemName)
            val orderQty = line.qty.coerceAtLeast(0.0)

            val linePrcs = linkedPrcs.filter { p ->
                (p.soLineKey.isNotBlank() && norm(p.soLineKey) == lineKeyNorm) ||
                    (p.soLineKey.isBlank() && norm(p.productName) == itemKey)
            }
            val linePrcNos = linePrcs.map { norm(it.prcNo) }.filter { it.isNotEmpty() }.toSet()

            val lineRmIssuedQty = linkedRmIssues
                .filter { t ->
                    (t.soLineKey.isNotBlank() && norm(t.soLineKey) == lineKeyNorm) ||
                        (t.prcNo.isNotBlank() && linePrcNos.contains(norm(t.prcNo))) ||
                        (t.soLineKey.isBlank() && itemKey.isNotEmpty() && norm(t.itemName).contains(itemKey))
                }
                .sumOf { it.qty.coerceAtLeast(0.0) }

            val completedPrcQty = linePrcs.sumOf { p ->
                if (p.status == "COMPLETED") max(p.completedQty, p.qty).coerceAtLeast(0.0)
                else p.completedQty.coerceAtLeast(0.0)
            }
            val inProductionQty = linePrcs
                .filter { it.status != "COMPLETED" && it.status != "SHORT_CLOSED" }
                .sumOf { (it.qty - it.completedQty - it.rejectedQty).coerceAtLeast(0.0) }

            val linePendingChallans = linkedChallans.filter { c ->
                c.status == "PENDING" && c.pendingQty > 0.0 &&
                    ((c.soLineKey.isNotBlank() && norm(c.soLineKey) == lineKeyNorm) ||
                        (c.prcNo.isNotBlank() && linePrcNos.contains(norm(c.prcNo))) ||
                        norm(c.productName) == itemKey)
            }
            val atVendorQty = linePendingChallans.sumOf { it.pendingQty.coerceAtLeast(0.0) }
            val overdueVendorCount = linePendingChallans.count { isChallanOverdue(it, todayIso) }
            val activeVendorName = linePendingChallans.firstOrNull()?.vendorName.orEmpty()

            val lineSerials = linkedSerials.filter { s ->
                (s.soLineKey.isNotBlank() && norm(s.soLineKey) == lineKeyNorm) ||
                    (s.soLineKey.isBlank() && norm(s.productName) == itemKey)
            }

            val qcPassRecords = linkedQcs
                .filter { q -> q.result == "PASS" && ((q.prcNo.isNotBlank() && linePrcNos.contains(norm(q.prcNo))) || norm(q.productName) == itemKey) }
                .sumOf { it.acceptedQty.coerceAtLeast(0.0) }
            val qcPassSerials = lineSerials.count { it.hydroResult == "PASS" || it.finalResult == "PASS" }.toDouble()
            val qcPassedQty = max(qcPassRecords, qcPassSerials)

            val packedQty = linkedPacking
                .filter { d ->
                    norm(d.productName) == itemKey ||
                        (d.prcNo.isNotBlank() && linePrcNos.contains(norm(d.prcNo))) ||
                        (itemKey.isNotEmpty() && d.itemsJson.uppercase().contains(itemKey))
                }
                .sumOf { it.totalQty.coerceAtLeast(0.0) }

            val dispatchedQty = linkedDispatches
                .filter { d ->
                    norm(d.productName) == itemKey ||
                        (d.prcNo.isNotBlank() && linePrcNos.contains(norm(d.prcNo))) ||
                        (itemKey.isNotEmpty() && d.itemsJson.uppercase().contains(itemKey))
                }
                .sumOf { it.totalQty.coerceAtLeast(0.0) }

            val rmEffective = max(lineRmIssuedQty, completedPrcQty + inProductionQty)
            val isLineComplete = norm(order.status) == "COMPLETED" || (orderQty > 0.0 && dispatchedQty >= orderQty)
            val breakdown = if (isLineComplete) {
                computeWeightedCompletion(1.0, 1.0, 1.0, 1.0)
            } else {
                computeWeightedCompletion(
                    rmRatio = if (orderQty > 0.0) (rmEffective / orderQty).coerceIn(0.0, 1.0) else 0.0,
                    shopRatio = if (orderQty > 0.0) ((completedPrcQty + inProductionQty * 0.45) / orderQty).coerceIn(0.0, 1.0) else 0.0,
                    qcRatio = if (orderQty > 0.0) (qcPassedQty / orderQty).coerceIn(0.0, 1.0) else 0.0,
                    dispatchRatio = if (orderQty > 0.0) (max(dispatchedQty, packedQty * 0.5) / orderQty).coerceIn(0.0, 1.0) else 0.0
                )
            }
            val (bLabel, bTone) = resolveBottleneck(
                orderQty = orderQty,
                rmIssuedQty = rmEffective,
                atVendorQty = atVendorQty,
                activeVendorName = activeVendorName,
                overdueVendorCount = overdueVendorCount,
                completedPrcQty = completedPrcQty,
                inProductionQty = inProductionQty,
                qcPassedQty = qcPassedQty,
                packedQty = packedQty,
                dispatchedQty = dispatchedQty,
                soStatus = order.status
            )
            val serialsList = ValveSerialCounterEngine.parseSerialListText(
                (lineSerials.map { it.serialNo } + linePrcs.map { it.allocatedSerials }).joinToString(",")
            )

            OrderLineTracking360(
                lineIndex = idx,
                soLineKey = soLineKey,
                line = line,
                orderQty = orderQty,
                rmIssuedQty = lineRmIssuedQty,
                inProductionQty = inProductionQty,
                completedPrcQty = completedPrcQty,
                atVendorQty = atVendorQty,
                activeVendorName = activeVendorName,
                qcPassedQty = qcPassedQty,
                packedQty = packedQty,
                dispatchedQty = dispatchedQty,
                serials = serialsList,
                breakdown = breakdown,
                bottleneckLabel = bLabel,
                bottleneckTone = bTone
            )
        }

        val totalOrderQty = lines.sumOf { it.orderQty }
        val totalRmIssuedQty = linkedRmIssues.sumOf { it.qty.coerceAtLeast(0.0) }
        val totalCompletedPrcQty = linkedPrcs.sumOf { p ->
            if (p.status == "COMPLETED") max(p.completedQty, p.qty).coerceAtLeast(0.0)
            else p.completedQty.coerceAtLeast(0.0)
        }
        val totalWipQty = linkedPrcs
            .filter { it.status != "COMPLETED" && it.status != "SHORT_CLOSED" }
            .sumOf { (it.qty - it.completedQty - it.rejectedQty).coerceAtLeast(0.0) }
        val pendingChallans = linkedChallans.filter { it.status == "PENDING" && it.pendingQty > 0.0 }
        val totalAtVendorQty = pendingChallans.sumOf { it.pendingQty.coerceAtLeast(0.0) }
        val overdueVendorCount = pendingChallans.count { isChallanOverdue(it, todayIso) }

        val qcPassTotalRecords = linkedQcs.filter { it.result == "PASS" }.sumOf { it.acceptedQty.coerceAtLeast(0.0) }
        val qcPassTotalSerials = linkedSerials.count { it.hydroResult == "PASS" || it.finalResult == "PASS" }.toDouble()
        val totalQcPassedQty = max(qcPassTotalRecords, qcPassTotalSerials)
        val totalPackedQty = linkedPacking.sumOf { it.totalQty.coerceAtLeast(0.0) }
        val totalDispatchedQty = linkedDispatches.sumOf { it.totalQty.coerceAtLeast(0.0) }

        val rmTotalEff = max(totalRmIssuedQty, totalCompletedPrcQty + totalWipQty)
        val isOrderComplete = norm(order.status) == "COMPLETED" || (totalOrderQty > 0.0 && totalDispatchedQty >= totalOrderQty)
        val breakdown = if (isOrderComplete) {
            computeWeightedCompletion(1.0, 1.0, 1.0, 1.0)
        } else if (totalOrderQty > 0.0) {
            computeWeightedCompletion(
                rmRatio = lines.sumOf { (it.breakdown.rmPct / 100.0) * it.orderQty } / totalOrderQty,
                shopRatio = lines.sumOf { (it.breakdown.shopPct / 100.0) * it.orderQty } / totalOrderQty,
                qcRatio = lines.sumOf { (it.breakdown.qcPct / 100.0) * it.orderQty } / totalOrderQty,
                dispatchRatio = lines.sumOf { (it.breakdown.dispatchPct / 100.0) * it.orderQty } / totalOrderQty
            )
        } else {
            computeWeightedCompletion(0.0, 0.0, 0.0, 0.0)
        }
        val (overallLabel, overallTone) = resolveBottleneck(
            orderQty = totalOrderQty,
            rmIssuedQty = rmTotalEff,
            atVendorQty = totalAtVendorQty,
            activeVendorName = pendingChallans.firstOrNull()?.vendorName.orEmpty(),
            overdueVendorCount = overdueVendorCount,
            completedPrcQty = totalCompletedPrcQty,
            inProductionQty = totalWipQty,
            qcPassedQty = totalQcPassedQty,
            packedQty = totalPackedQty,
            dispatchedQty = totalDispatchedQty,
            soStatus = order.status
        )

        val soValue = (if (order.netAmount > 0.0) order.netAmount else order.subTotal).coerceAtLeast(0.0)
        val invoicedValue = linkedInvoices.sumOf { it.netAmount.coerceAtLeast(0.0) }
        val rmCost = linkedRmIssues.sumOf { (it.qty.coerceAtLeast(0.0) * it.price.coerceAtLeast(0.0)) }
        val outsourceCost = linkedChallans.sumOf { c ->
            val qtyForCost = if (c.okQty > 0.0) c.okQty else c.challanQty
            val rate = if (c.rate > 0.0) c.rate else c.approxRate
            val jobCost = (qtyForCost * rate).coerceAtLeast(0.0)
            if (c.transferType == "V2V_TRANSFER") max(jobCost, (c.carriedMaterialValue - c.materialValue).coerceAtLeast(0.0))
            else jobCost
        }
        val totalEstimatedCost = r2(rmCost + outsourceCost)
        val grossMargin = r2(soValue - totalEstimatedCost)
        val marginPct = if (soValue > 0.0) round((grossMargin / soValue) * 1000.0) / 10.0 else 0.0

        val heatSet = sortedSetOf<String>()
        linkedRmIssues.forEach { if (it.heatBatchNo.isNotBlank()) heatSet.add(it.heatBatchNo.trim().uppercase()) }
        linkedPrcs.forEach { if (it.heatNo.isNotBlank()) heatSet.add(it.heatNo.trim().uppercase()) }
        linkedQcs.forEach { if (it.heatNo.isNotBlank()) heatSet.add(it.heatNo.trim().uppercase()) }
        linkedSerials.forEach {
            if (it.bodyHeatNo.isNotBlank()) heatSet.add(it.bodyHeatNo.trim().uppercase())
            if (it.bonnetHeatNo.isNotBlank()) heatSet.add(it.bonnetHeatNo.trim().uppercase())
            if (it.trimHeatNo.isNotBlank()) heatSet.add(it.trimHeatNo.trim().uppercase())
        }

        val vendorSet = sortedSetOf<String>()
        linkedChallans.forEach {
            if (it.vendorName.isNotBlank()) vendorSet.add(it.vendorName.trim())
            if (it.fromVendorName.isNotBlank()) vendorSet.add(it.fromVendorName.trim())
        }

        val isFullyCompleted = order.status == "COMPLETED" || (totalOrderQty > 0.0 && totalDispatchedQty >= totalOrderQty)

        return SalesOrder360Dossier(
            order = order,
            lines = lines,
            totalOrderQty = totalOrderQty,
            totalRmIssuedQty = totalRmIssuedQty,
            totalWipQty = totalWipQty,
            totalAtVendorQty = totalAtVendorQty,
            totalQcPassedQty = totalQcPassedQty,
            totalPackedQty = totalPackedQty,
            totalDispatchedQty = totalDispatchedQty,
            breakdown = breakdown,
            bottleneckLabel = overallLabel,
            bottleneckTone = overallTone,
            isFullyCompleted = isFullyCompleted,
            linkedRmIssues = linkedRmIssues,
            linkedPrcs = linkedPrcs,
            linkedChallans = linkedChallans,
            linkedQcs = linkedQcs,
            linkedSerials = linkedSerials,
            linkedPacking = linkedPacking,
            linkedDispatches = linkedDispatches,
            linkedInvoices = linkedInvoices,
            heatNumbers = heatSet.toList(),
            vendorNames = vendorSet.toList(),
            profitability = OrderProfitabilitySummary(
                soValue = soValue,
                invoicedValue = invoicedValue,
                rmCost = r2(rmCost),
                outsourceCost = r2(outsourceCost),
                shopLaborCost = 0.0,
                totalEstimatedCost = totalEstimatedCost,
                grossMargin = grossMargin,
                marginPct = marginPct
            )
        )
    }

    fun computeSalesOrderShortages(
        salesDocs: List<SalesDocRecord>,
        prcs: List<PrcRecord>,
        dispatches: List<DispatchRecord>,
        fgStockByItem: Map<String, Double>
    ): List<OrderShortageAlert> {
        val openOrders = salesDocs.filter { d ->
            d.docType == "SALES_ORDER" &&
                d.status !in setOf("COMPLETED", "CANCELLED", "SHORT_CLOSED", "REGRETTED")
        }
        val out = mutableListOf<OrderShortageAlert>()
        for (order in openOrders) {
            val soKey = norm(order.docNo)
            val lines = GvplSalesCatalog.parseSalesLines(order.itemsJson)
            val orderPrcs = prcs.filter { soKey.isNotEmpty() && norm(it.soNo) == soKey }
            val orderDisps = dispatches.filter { d ->
                soKey.isNotEmpty() && norm(d.soNo) == soKey &&
                    GvplSalesCatalog.effectiveDispatchType(d) == "DELIVERY_CHALLAN" &&
                    d.status != "CANCELLED"
            }
            for (line in lines) {
                val itemKey = norm(line.itemName)
                if (itemKey.isEmpty()) continue
                val dispatchedQty = orderDisps
                    .filter { d -> norm(d.productName) == itemKey || d.itemsJson.uppercase().contains(itemKey) }
                    .sumOf { it.totalQty.coerceAtLeast(0.0) }
                val openOrderQty = (line.qty - dispatchedQty).coerceAtLeast(0.0)
                if (openOrderQty <= 0.0) continue
                val wipQty = orderPrcs
                    .filter { it.status != "SHORT_CLOSED" && norm(it.productName) == itemKey }
                    .sumOf { (it.qty - it.rejectedQty).coerceAtLeast(0.0) }
                val fgQty = (fgStockByItem[itemKey] ?: 0.0).coerceAtLeast(0.0)
                val shortageQty = r2(openOrderQty - fgQty - wipQty)
                if (shortageQty > 0.0) {
                    out.add(
                        OrderShortageAlert(
                            soNo = order.docNo,
                            customerName = order.customerName,
                            itemName = line.itemName,
                            openOrderQty = openOrderQty,
                            availableFgQty = fgQty,
                            inProductionWipQty = wipQty,
                            shortageQty = shortageQty
                        )
                    )
                }
            }
        }
        return out
    }
}
