package com.example.data

import kotlin.math.abs

object ErpDiagnostics {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase()

    private fun computeLedgerStockByItem(storeTxns: List<StoreTxnRecord>): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        fun add(itemName: String?, delta: Double) {
            val k = norm(itemName)
            if (k.isBlank()) return
            map[k] = StoreCatalog.round3((map[k] ?: 0.0) + delta)
        }

        storeTxns.forEach { txn ->
            if (txn.txnType == "STORE_LOCATION" || txn.txnType == "INSPECTION") return@forEach
            val lines = StoreCatalog.parseStoreLineItems(txn)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    when (txn.txnType) {
                        "OPENING_STOCK" -> add(ln.itemName, ln.qty)
                        "GRN" -> {
                            // Quarantined PENDING GRNs have not entered usable Store stock yet
                            val isQuarantined = txn.status.equals("PENDING", true) && txn.acceptedQty <= 0.0
                            if (!isQuarantined) {
                                val effectiveQty = if (lines.size == 1 && txn.acceptedQty > 0.0) txn.acceptedQty else ln.qty
                                add(ln.itemName, effectiveQty)
                            }
                        }
                        "RM_ISSUE", "TOOL_ISSUE", "MANUAL_REJECTION", "OUT_CHALLAN" -> {
                            val netOut = (ln.qty - txn.returnQty).coerceAtLeast(0.0)
                            add(ln.itemName, -netOut)
                        }
                        "STOCK_VERIFICATION" -> {
                            map[norm(ln.itemName)] = StoreCatalog.round3(ln.qty.coerceAtLeast(0.0))
                        }
                    }
                }
            } else if (txn.txnType == "STOCK_VERIFICATION" && txn.acceptedQty > 0.0) {
                map[norm(txn.itemName)] = StoreCatalog.round3(txn.acceptedQty)
            }
        }
        return map
    }

    fun scanErpHealth(snapshot: WorkspaceIntegritySnapshot): List<DiagnosticIssue> {
        val issues = mutableListOf<DiagnosticIssue>()

        // 1. Purchase Order receiveQty / pendingQty / status desync vs Store GRNs
        val grns = snapshot.storeTxns.filter { it.txnType == "GRN" && it.poNo.isNotBlank() }
        snapshot.purchaseDocs.filter { it.docType == "PO" }.forEach { po ->
            val poGrns = grns.filter { norm(it.poNo) == norm(po.docNo) }
            if (poGrns.isEmpty()) {
                val expectedPending = StoreCatalog.round3((po.orderQty - po.receiveQty).coerceAtLeast(0.0))
                if (abs(po.pendingQty - expectedPending) > 0.01) {
                    issues.add(
                        DiagnosticIssue(
                            id = "po-math-${po.id}",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.PURCHASE_SYNC,
                            title = "PO Pending Qty mismatch on ${po.docNo}",
                            description = "Order ${po.orderQty} - Received ${po.receiveQty} != stored Pending ${po.pendingQty}.",
                            beforeSummary = "Pending: ${po.pendingQty}, Status: ${po.status}",
                            afterSummary = "Pending: $expectedPending",
                            autoFixable = true,
                            patches = listOf(
                                DiagnosticPatch(
                                    collectionName = "purchase_orders",
                                    docId = po.id,
                                    docRef = po.docNo,
                                    fields = mapOf("pendingQty" to expectedPending),
                                    previousFields = mapOf("pendingQty" to po.pendingQty)
                                )
                            )
                        )
                    )
                }
                return@forEach
            }

            val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
            val recvByItem = mutableMapOf<String, Double>()
            var totalGrnQty = 0.0
            poGrns.forEach { g ->
                val gLines = StoreCatalog.parseStoreLineItems(g)
                if (gLines.isNotEmpty()) {
                    gLines.forEach { ln ->
                        totalGrnQty += ln.qty
                        val k = norm(ln.itemName)
                        recvByItem[k] = (recvByItem[k] ?: 0.0) + ln.qty
                    }
                } else {
                    totalGrnQty += g.qty
                    val k = norm(g.itemName)
                    recvByItem[k] = (recvByItem[k] ?: 0.0) + g.qty
                }
            }

            val updatedLines = lines.map { ln ->
                val r = StoreCatalog.round3(recvByItem[norm(ln.itemName)] ?: ln.receiveQty)
                ln.copy(receiveQty = r)
            }
            val expectedOrder = if (updatedLines.isNotEmpty()) updatedLines.sumOf { it.qty } else po.orderQty
            val expectedRecv = StoreCatalog.round3(
                if (updatedLines.isNotEmpty()) updatedLines.sumOf { it.receiveQty } else totalGrnQty
            )
            val expectedPending = StoreCatalog.round3((expectedOrder - expectedRecv).coerceAtLeast(0.0))
            val expectedStatus = when {
                expectedPending <= 0.001 && expectedOrder > 0.0 -> "COMPLETED"
                po.status == "COMPLETED" && expectedPending > 0.001 -> "PENDING"
                else -> po.status
            }

            if (abs(po.receiveQty - expectedRecv) > 0.01 ||
                abs(po.pendingQty - expectedPending) > 0.01 ||
                po.status != expectedStatus
            ) {
                issues.add(
                    DiagnosticIssue(
                        id = "po-grn-sync-${po.id}",
                        severity = DiagnosticSeverity.CRITICAL,
                        category = DiagnosticCategory.PURCHASE_SYNC,
                        title = "PO ${po.docNo} out of sync with ${poGrns.size} GRN(s)",
                        description = "Store GRNs total $expectedRecv, while PO shows Received ${po.receiveQty} and Pending ${po.pendingQty}.",
                        beforeSummary = "Recv: ${po.receiveQty}, Pend: ${po.pendingQty}, Status: ${po.status}",
                        afterSummary = "Recv: $expectedRecv, Pend: $expectedPending, Status: $expectedStatus",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "purchase_orders",
                                docId = po.id,
                                docRef = po.docNo,
                                fields = mapOf(
                                    "receiveQty" to expectedRecv,
                                    "pendingQty" to expectedPending,
                                    "status" to expectedStatus,
                                    "lineItemsText" to GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines)
                                ),
                                previousFields = mapOf(
                                    "receiveQty" to po.receiveQty,
                                    "pendingQty" to po.pendingQty,
                                    "status" to po.status,
                                    "lineItemsText" to po.lineItemsText
                                )
                            )
                        )
                    )
                )
            }
        }

        // 2. Store Ledger vs Item.stockQty drift
        val ledgerMap = computeLedgerStockByItem(snapshot.storeTxns)
        snapshot.items.forEach { item ->
            val ledgerVal = ledgerMap[norm(item.itemName)] ?: return@forEach
            val safeLedger = ledgerVal.coerceAtLeast(0.0)
            if (abs(item.stockQty - safeLedger) > 0.01) {
                issues.add(
                    DiagnosticIssue(
                        id = "stock-drift-${item.id}",
                        severity = DiagnosticSeverity.CRITICAL,
                        category = DiagnosticCategory.STOCK_LEDGER,
                        title = "Stock mismatch: ${item.itemName}",
                        description = "Item Master shows ${item.stockQty} ${item.uom}, Store ledger nets to $safeLedger ${item.uom}.",
                        beforeSummary = "stockQty: ${item.stockQty} ${item.uom}",
                        afterSummary = "stockQty: $safeLedger ${item.uom}",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "items",
                                docId = item.id,
                                docRef = item.itemCode.ifBlank { item.itemName },
                                fields = mapOf("stockQty" to safeLedger),
                                previousFields = mapOf("stockQty" to item.stockQty)
                            )
                        )
                    )
                )
            }
        }

        // 3. PRC completedQty / status consistency & clamping
        snapshot.prcOrders.forEach { prc ->
            val clamped = prc.completedQty.coerceIn(0.0, prc.qty.coerceAtLeast(0.0))
            val expectedStatus = when {
                prc.qty > 0.0 && clamped >= prc.qty && prc.status != "SHORT_CLOSED" -> "COMPLETED"
                prc.status == "COMPLETED" && clamped < prc.qty -> "IN_PROGRESS"
                else -> prc.status
            }
            if (abs(prc.completedQty - clamped) > 0.01 || prc.status != expectedStatus) {
                issues.add(
                    DiagnosticIssue(
                        id = "prc-math-${prc.id}",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.PRC_MATH,
                        title = "PRC ${prc.prcNo} status/quantity mismatch",
                        description = "Order Qty ${prc.qty}, Completed ${prc.completedQty}, Status ${prc.status} are inconsistent.",
                        beforeSummary = "Completed: ${prc.completedQty}, Status: ${prc.status}",
                        afterSummary = "Completed: $clamped, Status: $expectedStatus",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "prcs",
                                docId = prc.id,
                                docRef = prc.prcNo,
                                fields = mapOf("completedQty" to clamped, "status" to expectedStatus),
                                previousFields = mapOf("completedQty" to prc.completedQty, "status" to prc.status)
                            )
                        )
                    )
                )
            }
        }

        // 4. Outsource Challan pendingQty & status sync
        snapshot.outsourceChallans.forEach { oc ->
            val done = oc.okQty + oc.rejQty + oc.wpReturnQty
            val expectedPending = StoreCatalog.round3((oc.challanQty - done).coerceAtLeast(0.0))
            val expectedStatus = if (expectedPending <= 0.001 && oc.challanQty > 0.0) "COMPLETED" else "PENDING"
            if (abs(oc.pendingQty - expectedPending) > 0.01 || oc.status != expectedStatus) {
                issues.add(
                    DiagnosticIssue(
                        id = "oc-math-${oc.id}",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.PRC_MATH,
                        title = "Outsource Challan ${oc.challanNo} balance mismatch",
                        description = "Sent ${oc.challanQty}, Returned $done -> Pending should be $expectedPending ($expectedStatus).",
                        beforeSummary = "Pending: ${oc.pendingQty}, Status: ${oc.status}",
                        afterSummary = "Pending: $expectedPending, Status: $expectedStatus",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "outsource_challans",
                                docId = oc.id,
                                docRef = oc.challanNo,
                                fields = mapOf("pendingQty" to expectedPending, "status" to expectedStatus),
                                previousFields = mapOf("pendingQty" to oc.pendingQty, "status" to oc.status)
                            )
                        )
                    )
                )
            }
        }

        // 5. Broken references (Items -> Material Grade, PRCs -> Item Master)
        val itemNames = snapshot.items.map { norm(it.itemName) }.toSet()
        val gradeNames = snapshot.configMasters.filter { it.masterType == "MATERIAL_GRADE" }.map { norm(it.name) }.toSet()
        val gradeCodes = snapshot.configMasters.filter { it.masterType == "MATERIAL_GRADE" }.map { norm(it.code) }.toSet()

        snapshot.items.forEach { it ->
            if (it.materialGrade.isNotBlank() && norm(it.materialGrade) !in gradeNames && norm(it.materialGrade) !in gradeCodes) {
                issues.add(
                    DiagnosticIssue(
                        id = "missing-grade-${it.id}",
                        severity = DiagnosticSeverity.INFO,
                        category = DiagnosticCategory.BROKEN_LINK,
                        title = "Unregistered Material Grade on ${it.itemName}",
                        description = "Material Grade \"${it.materialGrade}\" does not exist in Material Grade master.",
                        beforeSummary = "materialGrade: \"${it.materialGrade}\" (missing in Config)",
                        afterSummary = "Add Material Grade in Item Master -> Material Grade",
                        autoFixable = false,
                        patches = emptyList()
                    )
                )
            }
        }

        snapshot.prcOrders.forEach { prc ->
            if (prc.productName.isNotBlank() && norm(prc.productName) !in itemNames) {
                issues.add(
                    DiagnosticIssue(
                        id = "orphan-prc-item-${prc.id}",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.BROKEN_LINK,
                        title = "PRC ${prc.prcNo} builds unlisted item",
                        description = "Product \"${prc.productName}\" is not in Item Master yet.",
                        beforeSummary = "productName: \"${prc.productName}\"",
                        afterSummary = "Add product in Item Master to enable automatic FG stock & BOM tracking",
                        autoFixable = false,
                        patches = emptyList()
                    )
                )
            }
        }

        // 6. Duplicate Store Doc Nos & Duplicate Item Codes
        snapshot.storeTxns.groupBy { "${it.txnType}::${norm(it.docNo)}" }.forEach { (key, list) ->
            if (list.size > 1 && key.substringAfter("::").isNotBlank()) {
                val txnType = key.substringBefore("::")
                val docNo = key.substringAfter("::").uppercase()
                issues.add(
                    DiagnosticIssue(
                        id = "dup-store-$key",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.DOC_NUMBERING,
                        title = "Duplicate Store Doc No: $docNo",
                        description = "${list.size} $txnType records share document number \"$docNo\".",
                        beforeSummary = "${list.size} records with $docNo",
                        afterSummary = "Re-number duplicate entries or keep a single verified entry",
                        autoFixable = false,
                        patches = emptyList()
                    )
                )
            }
        }

        snapshot.items.filter { it.itemCode.isNotBlank() }.groupBy { norm(it.itemCode) }.forEach { (code, list) ->
            if (list.size > 1) {
                issues.add(
                    DiagnosticIssue(
                        id = "dup-itemcode-$code",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.DUPLICATE_MASTER,
                        title = "Duplicate Item Code \"${code.uppercase()}\" (${list.size} items)",
                        description = "Shared by: ${list.joinToString(", ") { it.itemName }}",
                        beforeSummary = "${list.size} items using code ${code.uppercase()}",
                        afterSummary = "Assign unique item codes in Item Master",
                        autoFixable = false,
                        patches = emptyList()
                    )
                )
            }
        }

        // 8. Reconcile Item Master poQty, wipQty, pendingQcQty & demandQty against live orders/PRCs/QC/DCs
        if (snapshot.items.isNotEmpty() && (
                snapshot.purchaseDocs.isNotEmpty() ||
                    snapshot.prcOrders.isNotEmpty() ||
                    snapshot.qcRecords.isNotEmpty() ||
                    snapshot.salesDocs.isNotEmpty() ||
                    snapshot.dispatchRecords.isNotEmpty()
                )
        ) {
            val expectedCounters = ItemCountersSync.computeExpectedItemCounters(
                items = snapshot.items,
                purchaseDocs = snapshot.purchaseDocs,
                prcOrders = snapshot.prcOrders,
                qcRecords = snapshot.qcRecords,
                salesDocs = snapshot.salesDocs,
                dispatchRecords = snapshot.dispatchRecords,
                storeTxns = snapshot.storeTxns
            )
            snapshot.items.forEach { it ->
                val exp = expectedCounters[it.id] ?: return@forEach
                val changed = mutableMapOf<String, Any>()
                val prev = mutableMapOf<String, Any>()
                if (abs(it.poQty - exp.poQty) > 0.01) {
                    changed["poQty"] = exp.poQty
                    prev["poQty"] = it.poQty
                }
                if (abs(it.wipQty - exp.wipQty) > 0.01) {
                    changed["wipQty"] = exp.wipQty
                    prev["wipQty"] = it.wipQty
                }
                if (abs(it.pendingQcQty - exp.pendingQcQty) > 0.01) {
                    changed["pendingQcQty"] = exp.pendingQcQty
                    prev["pendingQcQty"] = it.pendingQcQty
                }
                if (abs(it.demandQty - exp.demandQty) > 0.01) {
                    changed["demandQty"] = exp.demandQty
                    prev["demandQty"] = it.demandQty
                }
                if (changed.isNotEmpty()) {
                    issues.add(
                        DiagnosticIssue(
                            id = "item-counters-${it.id}",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.STOCK_LEDGER,
                            title = "Operational counter sync: ${it.itemName}",
                            description = "PO/WIP/QC/Demand counters on ${it.itemName} differ from live Purchase, Production, Quality & Sales documents.",
                            beforeSummary = "PO:${it.poQty}, WIP:${it.wipQty}, QC:${it.pendingQcQty}, Demand:${it.demandQty}",
                            afterSummary = "PO:${exp.poQty}, WIP:${exp.wipQty}, QC:${exp.pendingQcQty}, Demand:${exp.demandQty}",
                            autoFixable = true,
                            patches = listOf(
                                DiagnosticPatch(
                                    collectionName = "items",
                                    docId = it.id,
                                    docRef = it.itemCode.ifBlank { it.itemName },
                                    fields = changed,
                                    previousFields = prev
                                )
                            )
                        )
                    )
                }
            }
        }

        // 9. Sales Order completion sync vs Delivery Challans
        if (snapshot.salesDocs.isNotEmpty() || snapshot.dispatchRecords.isNotEmpty()) {
            ItemCountersSync.evaluateSalesOrderCompletionUpdates(snapshot.salesDocs, snapshot.dispatchRecords)
                .forEach { (so, nextStatus) ->
                    issues.add(
                        DiagnosticIssue(
                            id = "so-dc-sync-${so.id}",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.PURCHASE_SYNC,
                            title = "Sales Order ${so.docNo} status out of sync with Dispatch",
                            description = "Delivery Challans indicate ${so.docNo} should be marked $nextStatus.",
                            beforeSummary = "Status: ${so.status}",
                            afterSummary = "Status: $nextStatus",
                            autoFixable = true,
                            patches = listOf(
                                DiagnosticPatch(
                                    collectionName = "sales_docs",
                                    docId = so.id,
                                    docRef = so.docNo,
                                    fields = mapOf("status" to nextStatus),
                                    previousFields = mapOf("status" to so.status)
                                )
                            )
                        )
                    )
                }
        }

        // 10. Legacy Final Inspection records missing qcModule or subStatus
        snapshot.qcRecords.forEach { q ->
            if (q.testCategory.equals("FINAL_INSPECTION", ignoreCase = true) &&
                (q.qcModule.isBlank() || q.subStatus.isBlank())
            ) {
                val nextSubStatus = if (q.result.equals("PASS", true) || q.result.equals("FAIL", true)) "COMPLETED" else "INPROGRESS"
                val nextResult = if (q.result.equals("HOLD", true) && q.subStatus.isBlank()) "PENDING" else q.result
                issues.add(
                    DiagnosticIssue(
                        id = "qc-fir-norm-${q.id}",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.PRC_MATH,
                        title = "Normalize legacy FIR record ${q.reportNo}",
                        description = "Final Inspection QC doc ${q.reportNo} is missing qcModule/subStatus metadata for FIR tabs.",
                        beforeSummary = "qcModule:${q.qcModule.ifBlank { "-" }}, subStatus:${q.subStatus.ifBlank { "-" }}, result:${q.result}",
                        afterSummary = "qcModule:FINAL_INSPECTION, subStatus:$nextSubStatus, result:$nextResult",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "qc_records",
                                docId = q.id,
                                docRef = q.reportNo,
                                fields = mapOf("qcModule" to "FINAL_INSPECTION", "subStatus" to nextSubStatus, "result" to nextResult),
                                previousFields = mapOf("qcModule" to q.qcModule, "subStatus" to q.subStatus, "result" to q.result)
                            )
                        )
                    )
                )
            }
        }

        // 11. Normalize Purchase feasible values to YES / NO for cross-platform Android <-> PC sync safety
        snapshot.purchaseDocs.forEach { doc ->
            val raw = doc.feasible.trim().uppercase()
            if (raw != "YES" && raw != "NO") {
                val normalized = PurchaseDocRecord.normalizeFeasible(doc.feasible)
                issues.add(
                    DiagnosticIssue(
                        id = "purchase-feasible-norm-${doc.id}",
                        severity = DiagnosticSeverity.WARNING,
                        category = DiagnosticCategory.PURCHASE_SYNC,
                        title = "Normalize feasible flag on ${doc.docNo}",
                        description = "Purchase document ${doc.docNo} has legacy feasible value \"${doc.feasible}\". Standardizing to \"$normalized\" prevents sync mismatch.",
                        beforeSummary = "feasible: \"${doc.feasible}\"",
                        afterSummary = "feasible: \"$normalized\"",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "purchase_orders",
                                docId = doc.id,
                                docRef = doc.docNo,
                                fields = mapOf("feasible" to normalized),
                                previousFields = mapOf("feasible" to doc.feasible)
                            )
                        )
                    )
                )
            }
        }

        // 12. Strict QC Quarantine Queue summary for GRNs awaiting Inward QC
        val quarantinedGrns = snapshot.storeTxns.filter {
            it.txnType == "GRN" && it.status.equals("PENDING", true)
        }
        if (quarantinedGrns.isNotEmpty()) {
            issues.add(
                DiagnosticIssue(
                    id = "qc-quarantine-pending-grns",
                    severity = DiagnosticSeverity.INFO,
                    category = DiagnosticCategory.STOCK_LEDGER,
                    title = "${quarantinedGrns.size} GRN(s) awaiting Inward QC release",
                    description = "GRNs in Strict QC Quarantine: ${quarantinedGrns.take(5).joinToString(", ") { it.docNo }}. Complete Inward QC to release stock into usable Store inventory.",
                    beforeSummary = "${quarantinedGrns.size} PENDING GRN(s) held in QC",
                    afterSummary = "Inspect in Quality -> Inward QC",
                    autoFixable = false,
                    patches = emptyList()
                )
            )
        }

        return issues
    }
}
