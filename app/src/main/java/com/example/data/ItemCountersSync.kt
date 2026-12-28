package com.example.data

import kotlin.math.max

data class ItemCountersSnapshot(
    val poQty: Double,
    val wipQty: Double,
    val pendingQcQty: Double,
    val demandQty: Double
)

data class SalesOrderStatusUpdate(
    val so: SalesDocRecord,
    val nextStatus: String
)

private data class PrcQcAccumulator(
    val productName: String,
    val prcPending: Double,
    var firOpen: Double = 0.0
)

/**
 * Authoritative cross-module live counter engine for Item Master (poQty, wipQty, pendingQcQty, demandQty)
 * and Sales Order completion evaluation vs Delivery Challans. Mirrors desktop-web/src/lib/itemCountersSync.ts.
 */
object ItemCountersSync {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase()

    fun computeExpectedItemCounters(
        items: List<ItemRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        prcOrders: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        salesDocs: List<SalesDocRecord>,
        dispatchRecords: List<DispatchRecord>,
        storeTxns: List<StoreTxnRecord>
    ): Map<String, ItemCountersSnapshot> {
        val poMap = mutableMapOf<String, Double>()
        val wipMap = mutableMapOf<String, Double>()
        val qcMap = mutableMapOf<String, Double>()
        val demandMap = mutableMapOf<String, Double>()

        fun add(map: MutableMap<String, Double>, itemName: String?, qty: Double) {
            val k = norm(itemName)
            if (k.isBlank() || !qty.isFinite() || qty <= 0.0) return
            map[k] = StoreCatalog.round3((map[k] ?: 0.0) + qty)
        }

        // 1. Open PO & Pending Purchase Indent Qty -> poQty
        purchaseDocs.forEach { doc ->
            val isPendingIndent = doc.docType.equals("INDENT", ignoreCase = true) &&
                doc.status.equals("PENDING", ignoreCase = true)
            val isOpenPo = doc.docType.equals("PO", ignoreCase = true) &&
                (doc.status.equals("PENDING", ignoreCase = true) || doc.status.equals("APPROVED", ignoreCase = true))
            if (!isPendingIndent && !isOpenPo) return@forEach

            val lines = GvplPurchaseCatalog.parsePurchaseLineItems(doc)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    if (!ln.shortClosed) {
                        val open = max(0.0, ln.qty - ln.receiveQty)
                        add(poMap, ln.itemName, open)
                    }
                }
            } else if (doc.itemName.isNotBlank()) {
                val open = max(0.0, doc.orderQty - doc.receiveQty)
                add(poMap, doc.itemName, open)
            }
        }

        // 2. Open Production PRCs -> wipQty & base Final Inspection pendingQcQty
        val prcQcPendingByNo = mutableMapOf<String, PrcQcAccumulator>()
        prcOrders.forEach { prc ->
            if (prc.status in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")) {
                val openWip = max(0.0, prc.qty - prc.completedQty - prc.rejectedQty)
                add(wipMap, prc.productName, openWip)
            }
            if (prc.status != "COMPLETED" && prc.status != "SHORT_CLOSED") {
                val pKey = norm(prc.prcNo)
                if (pKey.isNotBlank()) {
                    prcQcPendingByNo[pKey] = PrcQcAccumulator(
                        productName = prc.productName,
                        prcPending = max(0.0, prc.pendingQcQty)
                    )
                }
            }
        }

        // 3a. Open Final Inspection QC lots (de-duplicated against prc.pendingQcQty)
        val unlinkedFirByItem = mutableMapOf<String, Double>()
        qcRecords.forEach { q ->
            val mod = GvplQualityCatalog.effectiveModule(q)
            if (mod != "FINAL_INSPECTION") return@forEach
            val isOpen = q.subStatus.equals("INPROGRESS", ignoreCase = true) ||
                q.result.equals("PENDING", ignoreCase = true) ||
                q.result.equals("HOLD", ignoreCase = true)
            if (!isOpen) return@forEach
            val rem = max(0.0, q.inspectedQty - q.acceptedQty - q.rejectedQty)
            if (rem <= 0.0) return@forEach
            val pKey = norm(q.prcNo)
            val prcEntry = if (pKey.isNotBlank()) prcQcPendingByNo[pKey] else null
            if (prcEntry != null) {
                prcEntry.firOpen = StoreCatalog.round3(prcEntry.firOpen + rem)
            } else {
                add(unlinkedFirByItem, q.productName, rem)
            }
        }

        prcQcPendingByNo.values.forEach { entry ->
            val effective = max(entry.prcPending, entry.firOpen)
            if (effective > 0.0) add(qcMap, entry.productName, effective)
        }
        unlinkedFirByItem.forEach { (key, qty) ->
            if (qty > 0.0) qcMap[key] = StoreCatalog.round3((qcMap[key] ?: 0.0) + qty)
        }

        // 3b. Open Inward QC GRNs (Quarantined GRNs not yet verified/inspected)
        val inwardDoneGrns = qcRecords
            .filter { q ->
                GvplQualityCatalog.effectiveModule(q) == "INWARD_QC" &&
                    q.refDocNo.isNotBlank() &&
                    !q.result.equals("PENDING", ignoreCase = true) &&
                    !q.result.equals("HOLD", ignoreCase = true) &&
                    !q.subStatus.equals("PENDING", ignoreCase = true)
            }
            .map { norm(it.refDocNo) }
            .toSet()

        storeTxns.forEach { txn ->
            if (txn.txnType != "GRN") return@forEach
            if (txn.status.equals("VERIFIED", ignoreCase = true) ||
                txn.status.equals("INSPECTED", ignoreCase = true) ||
                txn.status.equals("QC_DONE", ignoreCase = true) ||
                txn.status.equals("COMPLETED", ignoreCase = true) ||
                norm(txn.docNo) in inwardDoneGrns
            ) return@forEach

            val lines = StoreCatalog.parseStoreLineItems(txn)
            if (lines.isNotEmpty()) {
                lines.forEach { ln -> add(qcMap, ln.itemName, ln.qty) }
            } else if (txn.itemName.isNotBlank()) {
                add(qcMap, txn.itemName, txn.qty)
            }
        }

        // 3c. Open Outsource / Job-Work Vendor Inspection QC records
        qcRecords.forEach { q ->
            val mod = GvplQualityCatalog.effectiveModule(q)
            if (mod != "VENDOR_INSPECTION") return@forEach
            val isOpen = q.result.equals("PENDING", ignoreCase = true) || q.result.equals("HOLD", ignoreCase = true)
            if (!isOpen) return@forEach
            val rem = max(0.0, q.inspectedQty - q.acceptedQty - q.rejectedQty)
            if (rem > 0.0) add(qcMap, q.productName, rem)
        }

        // 4. Open Sales Order Demand minus Delivery Challans -> demandQty
        val dispatchedBySoItem = mutableMapOf<String, Double>()
        dispatchRecords.forEach { dc ->
            val dcSt = dc.status.uppercase()
            if (GvplSalesCatalog.effectiveDispatchType(dc) != "DELIVERY_CHALLAN" ||
                dc.soNo.isBlank() ||
                dcSt == "CANCELLED" ||
                dcSt == "PACKING"
            ) return@forEach

            val soKey = norm(dc.soNo)
            val lines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val k = "$soKey::${norm(ln.itemName)}"
                    dispatchedBySoItem[k] = StoreCatalog.round3((dispatchedBySoItem[k] ?: 0.0) + ln.qty)
                }
            } else if (dc.productName.isNotBlank()) {
                val k = "$soKey::${norm(dc.productName)}"
                dispatchedBySoItem[k] = StoreCatalog.round3((dispatchedBySoItem[k] ?: 0.0) + dc.totalQty)
            }
        }

        salesDocs.forEach { so ->
            if (!so.docType.equals("SALES_ORDER", ignoreCase = true)) return@forEach
            if (!so.status.equals("PENDING", ignoreCase = true) &&
                !so.status.equals("APPROVED", ignoreCase = true)
            ) return@forEach

            val soKey = norm(so.docNo)
            val orderedByItem = mutableMapOf<String, Double>()
            GvplSalesCatalog.parseSalesLines(so.itemsJson).forEach { ln ->
                val iKey = norm(ln.itemName)
                if (iKey.isNotBlank()) {
                    orderedByItem[iKey] = StoreCatalog.round3((orderedByItem[iKey] ?: 0.0) + ln.qty)
                }
            }
            orderedByItem.forEach { (iKey, orderedQty) ->
                val dispatchedQty = dispatchedBySoItem["$soKey::$iKey"] ?: 0.0
                val openDemand = max(0.0, StoreCatalog.round3(orderedQty - dispatchedQty))
                if (openDemand > 0.0) {
                    demandMap[iKey] = StoreCatalog.round3((demandMap[iKey] ?: 0.0) + openDemand)
                }
            }
        }

        return items.associate { it ->
            val key = norm(it.itemName)
            it.id to ItemCountersSnapshot(
                poQty = poMap[key] ?: 0.0,
                wipQty = wipMap[key] ?: 0.0,
                pendingQcQty = qcMap[key] ?: 0.0,
                demandQty = demandMap[key] ?: 0.0
            )
        }
    }

    /**
     * Computes authoritative live stockQty per normalized itemName from all Store transactions,
     * completed Final Inspection QC lots (FG additions), and non-cancelled Delivery Challans (FG deductions).
     * Items with zero ledger movements evaluate to 0.0 rather than retaining stale stock.
     */
    fun computeExpectedStockByItem(
        storeTxns: List<StoreTxnRecord>,
        qcRecords: List<QcRecord> = emptyList(),
        dispatchRecords: List<DispatchRecord> = emptyList()
    ): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        fun add(itemName: String?, delta: Double) {
            val k = norm(itemName)
            if (k.isBlank() || !delta.isFinite() || delta == 0.0) return
            map[k] = StoreCatalog.round3((map[k] ?: 0.0) + delta)
        }

        storeTxns.forEach { txn ->
            if (txn.txnType == "STORE_LOCATION") return@forEach
            if (txn.txnType == "INSPECTION") {
                if (txn.status.equals("COMPLETED", ignoreCase = true) && txn.itemName.isNotBlank()) {
                    val hasLinkedGrnWithAccepted = storeTxns.any { g ->
                        g.txnType == "GRN" &&
                            (norm(g.docNo) == norm(txn.challanInvNo) || g.id == txn.id) &&
                            g.acceptedQty > 0.0
                    }
                    val nonOk = (txn.rejectedQty + txn.missedQty + txn.scrapQty).coerceAtLeast(0.0)
                    if (!hasLinkedGrnWithAccepted && nonOk > 0.0) {
                        add(txn.itemName, -nonOk)
                    }
                }
                return@forEach
            }

            val lines = StoreCatalog.parseStoreLineItems(txn)
            var remainingRet = if (txn.txnType == "OUT_CHALLAN" || txn.txnType == "RM_ISSUE" || txn.txnType == "TOOL_ISSUE") {
                txn.returnQty.coerceAtLeast(0.0)
            } else 0.0

            val isGrnInspectionSplit = txn.txnType == "GRN" && (
                txn.acceptedQty > 0.0 || txn.rejectedQty > 0.0 || txn.missedQty > 0.0 || txn.scrapQty > 0.0
                )
            val totalGrnLineQty = if (txn.txnType == "GRN" && lines.isNotEmpty()) {
                lines.sumOf { max(0.0, it.qty) }
            } else 0.0

            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val retHere = if (txn.txnType == "OUT_CHALLAN" || txn.txnType == "RM_ISSUE" || txn.txnType == "TOOL_ISSUE") {
                        minOf(ln.qty, remainingRet).also { used ->
                            remainingRet = (remainingRet - used).coerceAtLeast(0.0)
                        }
                    } else 0.0

                    when (txn.txnType) {
                        "OPENING_STOCK" -> add(ln.itemName, ln.qty)
                        "GRN" -> {
                            val isQuarantined = txn.status.equals("PENDING", ignoreCase = true) && txn.acceptedQty <= 0.0
                            if (!isQuarantined) {
                                val effectiveQty = when {
                                    isGrnInspectionSplit && lines.size == 1 -> txn.acceptedQty
                                    isGrnInspectionSplit && totalGrnLineQty > 0.0 -> {
                                        val ratio = (txn.acceptedQty / totalGrnLineQty).coerceIn(0.0, 1.0)
                                        StoreCatalog.round3(ln.qty * ratio)
                                    }
                                    else -> ln.qty
                                }
                                add(ln.itemName, effectiveQty)
                            }
                        }
                        "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN" -> {
                            val stUp = txn.status.uppercase()
                            if (stUp !in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED", "REVERSED")) {
                                add(ln.itemName, -(ln.qty - retHere).coerceAtLeast(0.0))
                            }
                        }
                        "MANUAL_REJECTION" -> add(ln.itemName, -ln.qty)
                        "STOCK_VERIFICATION" -> {
                            if (StoreValidation.isStockVerificationPosted(txn)) {
                                add(ln.itemName, ln.qty - txn.stockBefore)
                            }
                        }
                        "STOCK_ADJUSTMENT" -> add(ln.itemName, ln.qty)
                    }
                }
            } else if (txn.itemName.isNotBlank()) {
                when (txn.txnType) {
                    "OPENING_STOCK" -> add(txn.itemName, txn.qty)
                    "GRN" -> {
                        val isQuarantined = txn.status.equals("PENDING", ignoreCase = true) && txn.acceptedQty <= 0.0
                        if (!isQuarantined) {
                            add(txn.itemName, if (isGrnInspectionSplit) txn.acceptedQty else txn.qty)
                        }
                    }
                    "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN" -> {
                        val stUp = txn.status.uppercase()
                        if (stUp !in setOf("PENDING", "PENDING_APPROVAL", "REJECTED", "CANCELLED", "REVERSED")) {
                            add(txn.itemName, -(txn.qty - txn.returnQty).coerceAtLeast(0.0))
                        }
                    }
                    "MANUAL_REJECTION" -> add(txn.itemName, -txn.qty)
                    "STOCK_VERIFICATION" -> {
                        if (StoreValidation.isStockVerificationPosted(txn)) {
                            val physical = if (txn.acceptedQty > 0.0) txn.acceptedQty else txn.qty
                            add(txn.itemName, physical - txn.stockBefore)
                        }
                    }
                    "STOCK_ADJUSTMENT" -> add(txn.itemName, txn.qty)
                }
            }
        }

        qcRecords.forEach { qc ->
            if (GvplQualityCatalog.effectiveModule(qc) != "FINAL_INSPECTION") return@forEach
            if (!qc.subStatus.equals("COMPLETED", ignoreCase = true)) return@forEach
            if (qc.acceptedQty > 0.0 && qc.productName.isNotBlank()) {
                add(qc.productName, qc.acceptedQty)
            }
        }

        dispatchRecords.forEach { dc ->
            val dcSt = dc.status.uppercase()
            if (GvplSalesCatalog.effectiveDispatchType(dc) != "DELIVERY_CHALLAN" ||
                dcSt == "CANCELLED" ||
                dcSt == "PACKING"
            ) return@forEach
            val lines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    if (ln.itemName.isNotBlank() && ln.qty > 0.0) add(ln.itemName, -ln.qty)
                }
            } else if (dc.productName.isNotBlank() && dc.totalQty > 0.0) {
                add(dc.productName, -dc.totalQty)
            }
        }

        return map.mapValues { (_, v) -> StoreCatalog.round3(v.coerceAtLeast(0.0)) }
    }

    fun evaluateSalesOrderCompletionUpdates(
        salesDocs: List<SalesDocRecord>,
        dispatchRecords: List<DispatchRecord>
    ): List<SalesOrderStatusUpdate> {
        val dispatchedBySoItem = mutableMapOf<String, Double>()
        val dispatchedTotalBySo = mutableMapOf<String, Double>()

        dispatchRecords.forEach { dc ->
            val dcSt = dc.status.uppercase()
            if (GvplSalesCatalog.effectiveDispatchType(dc) != "DELIVERY_CHALLAN" ||
                dc.soNo.isBlank() ||
                dcSt == "CANCELLED" ||
                dcSt == "PACKING"
            ) return@forEach

            val soKey = norm(dc.soNo)
            val lines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val k = "$soKey::${norm(ln.itemName)}"
                    dispatchedBySoItem[k] = StoreCatalog.round3((dispatchedBySoItem[k] ?: 0.0) + ln.qty)
                    dispatchedTotalBySo[soKey] = StoreCatalog.round3((dispatchedTotalBySo[soKey] ?: 0.0) + ln.qty)
                }
            } else if (dc.totalQty > 0.0) {
                dispatchedTotalBySo[soKey] = StoreCatalog.round3((dispatchedTotalBySo[soKey] ?: 0.0) + dc.totalQty)
                if (dc.productName.isNotBlank()) {
                    val k = "$soKey::${norm(dc.productName)}"
                    dispatchedBySoItem[k] = StoreCatalog.round3((dispatchedBySoItem[k] ?: 0.0) + dc.totalQty)
                }
            }
        }

        val updates = mutableListOf<SalesOrderStatusUpdate>()
        salesDocs.forEach { so ->
            if (!so.docType.equals("SALES_ORDER", ignoreCase = true) ||
                so.status.equals("SHORT_CLOSED", ignoreCase = true) ||
                so.status.equals("CANCELLED", ignoreCase = true)
            ) return@forEach

            val lines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
            if (lines.isEmpty()) return@forEach

            val soKey = norm(so.docNo)
            val anyDispatch = (dispatchedTotalBySo[soKey] ?: 0.0) > 0.0
            val orderedByItem = mutableMapOf<String, Double>()
            lines.forEach { ln ->
                val iKey = norm(ln.itemName)
                if (iKey.isNotBlank()) {
                    orderedByItem[iKey] = StoreCatalog.round3((orderedByItem[iKey] ?: 0.0) + ln.qty)
                }
            }
            if (orderedByItem.isEmpty()) return@forEach

            val allLinesFulfilled = orderedByItem.all { (iKey, orderedQty) ->
                val disp = dispatchedBySoItem["$soKey::$iKey"] ?: 0.0
                disp + 0.001 >= orderedQty
            }

            if (allLinesFulfilled && !so.status.equals("COMPLETED", ignoreCase = true)) {
                updates += SalesOrderStatusUpdate(so = so, nextStatus = "COMPLETED")
            } else if (!allLinesFulfilled && so.status.equals("COMPLETED", ignoreCase = true)) {
                updates += SalesOrderStatusUpdate(so = so, nextStatus = "APPROVED")
            }
        }
        return updates
    }
}
