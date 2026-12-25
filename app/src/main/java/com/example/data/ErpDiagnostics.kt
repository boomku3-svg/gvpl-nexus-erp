package com.example.data

import kotlin.math.abs

object ErpDiagnostics {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase()

    fun collectionToModuleKey(collectionName: String): String? = when (collectionName.trim().lowercase()) {
        "purchase_orders", "vendor_rates" -> "purchase"
        "items", "bom_definitions" -> "item_master"
        "parties" -> "account_master"
        "store_transactions", "gate_and_audit_records" -> "store"
        "prcs", "outsource_challans", "process_logs", "tooling_assets" -> "production"
        "qc_records",
        "qa_compliance",
        "qa_compliance_records",
        "capa_records",
        "valve_serials",
        "ibr_mtcs",
        "ibr_logs",
        "ibr_moves",
        "ibr_orders" -> "quality"
        "machine_downtime" -> "maintenance"
        "sales_docs", "dispatches", "crm_and_service_records" -> "sales"
        "payroll_records",
        "finance_vouchers",
        "shift_attendance",
        "factory_expenses",
        "banking_compliance_records" -> "finance_payroll"
        else -> null
    }

    fun sanitizePatchFields(fields: Map<String, Any>): Map<String, Any> =
        fields.filterKeys { it != "id" && it != "createdAt" && it != "createdBy" }

    fun canApplyIssue(issue: DiagnosticIssue, session: WorkspaceSession): Boolean {
        if (session.isAdmin) return true
        if (!GvplUserCatalog.hasAnyWriteAccess(session.member, session.isAdmin)) return false
        if (issue.patches.isEmpty()) return false
        return issue.patches.all { patch ->
            val col = patch.collectionName.trim().lowercase()
            if (col == "process_logs") return@all false
            val mod = collectionToModuleKey(col) ?: return@all false
            GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, mod, 'M')
        }
    }

    fun selectSafeAutoHealIssues(
        issues: List<DiagnosticIssue>,
        session: WorkspaceSession
    ): List<DiagnosticIssue> {
        val seenDocs = HashSet<String>()
        val selected = mutableListOf<DiagnosticIssue>()
        for (issue in issues) {
            if (!issue.autoFixable || !issue.safeAutoApply || issue.patches.isEmpty()) continue
            if (!canApplyIssue(issue, session)) continue
            val overlaps = issue.patches.any { "${it.collectionName}:${it.docId}" in seenDocs }
            if (overlaps) continue
            issue.patches.forEach { seenDocs.add("${it.collectionName}:${it.docId}") }
            selected.add(issue)
        }
        return selected
    }

    fun buildLegacyDiagnosticIssues(
        legacyPatches: Collection<QueuedLegacySchemaPatch>,
        maxIssues: Int = 50
    ): List<DiagnosticIssue> = legacyPatches.take(maxIssues).map { patch ->
        DiagnosticIssue(
            id = "legacy-${patch.collectionName}-${patch.docId}",
            severity = DiagnosticSeverity.INFO,
            category = DiagnosticCategory.LEGACY_SCHEMA,
            title = "Normalize legacy schema on ${patch.collectionName}/${patch.docRef}",
            description = "Safely upgrades legacy field types or missing sync timestamp (${patch.reason}) without altering createdAt/createdBy.",
            beforeSummary = patch.reason,
            afterSummary = "Canonical GVPL schema + updatedAt synced",
            autoFixable = true,
            patches = listOf(
                DiagnosticPatch(
                    collectionName = patch.collectionName,
                    docId = patch.docId,
                    docRef = patch.docRef,
                    fields = patch.fields,
                    previousFields = patch.previousFields
                )
            ),
            safeAutoApply = true,
            source = "LEGACY_SCHEMA"
        )
    }

    fun canRunAutonomousHealSweep(
        nowMs: Long,
        lastSweepAtMs: Long,
        cooldownMs: Long,
        inFlight: Boolean,
        isDeviceOffline: Boolean,
        canWrite: Boolean,
        safeIssueCount: Int,
        erroredCollectionsCount: Int
    ): Boolean {
        if (inFlight || isDeviceOffline) return false
        if (lastSweepAtMs > 0L && nowMs - lastSweepAtMs < cooldownMs) return false
        val hasWritableFixes = canWrite && safeIssueCount > 0
        val hasRetryableListeners = erroredCollectionsCount > 0
        return hasWritableFixes || hasRetryableListeners
    }

    fun appendSelfHealLog(
        existing: List<SelfHealActivityEntry>,
        entry: SelfHealActivityEntry,
        maxItems: Int = 30
    ): List<SelfHealActivityEntry> = (listOf(entry) + existing).take(maxItems)

    fun normalizeFeasibleStrict(raw: String): String {
        val cleaned = raw.trim().lowercase()
        return if (cleaned == "false" || cleaned == "0" || cleaned == "no" || cleaned == "n" || cleaned == "not_feasible") "NO" else "YES"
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

            val hasNamedGrnItems = recvByItem.keys.any { it.isNotBlank() }
            val updatedLines = lines.map { ln ->
                val r = StoreCatalog.round3(
                    if (hasNamedGrnItems) (recvByItem[norm(ln.itemName)] ?: 0.0) else ln.receiveQty
                )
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

        // 2. Authoritative Ledger (Store + FIR + Delivery Challan) vs Item.stockQty drift (0.0 when no movements exist)
        val ledgerMap = ItemCountersSync.computeExpectedStockByItem(
            storeTxns = snapshot.storeTxns,
            qcRecords = snapshot.qcRecords,
            dispatchRecords = snapshot.dispatchRecords
        )
        snapshot.items.forEach { item ->
            val safeLedger = (ledgerMap[norm(item.itemName)] ?: 0.0).coerceAtLeast(0.0)
            if (abs(item.stockQty - safeLedger) > 0.01) {
                issues.add(
                    DiagnosticIssue(
                        id = "stock-drift-${item.id}",
                        severity = DiagnosticSeverity.CRITICAL,
                        category = DiagnosticCategory.STOCK_LEDGER,
                        title = "Stock mismatch: ${item.itemName}",
                        description = "Item Master shows ${item.stockQty} ${item.uom}, Store + QC + Dispatch ledgers net to $safeLedger ${item.uom}.",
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

        // 4. Outsource Challan pendingQty, status sync & over-return warning
        snapshot.outsourceChallans.forEach { oc ->
            val done = oc.okQty + oc.rejQty + oc.wpReturnQty
            if (oc.challanQty > 0.0 && done > oc.challanQty + 0.01) {
                issues.add(
                    DiagnosticIssue(
                        id = "oc-overreturn-${oc.id}",
                        severity = DiagnosticSeverity.CRITICAL,
                        category = DiagnosticCategory.PRC_MATH,
                        title = "Over-returned Outsource Challan ${oc.challanNo}",
                        description = "Returned qty ($done) exceeds sent challan qty (${oc.challanQty}). Verify return entries manually.",
                        beforeSummary = "Sent: ${oc.challanQty}, Returned: $done",
                        afterSummary = "Correct OK/Rej/WP return qty in Outsource desk",
                        autoFixable = false,
                        patches = emptyList()
                    )
                )
            }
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
                val normalized = normalizeFeasibleStrict(doc.feasible)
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

        // 13. Negative stock / minStockQty checks on Item Master
        snapshot.items.forEach { item ->
            val fields = mutableMapOf<String, Any>()
            val prev = mutableMapOf<String, Any>()
            if (item.stockQty < -0.001) {
                fields["stockQty"] = 0.0
                prev["stockQty"] = item.stockQty
            }
            if (item.minStockQty < -0.001) {
                fields["minStockQty"] = 0.0
                prev["minStockQty"] = item.minStockQty
            }
            if (fields.isNotEmpty()) {
                issues.add(
                    DiagnosticIssue(
                        id = "item-neg-${item.id}",
                        severity = DiagnosticSeverity.CRITICAL,
                        category = DiagnosticCategory.STOCK_LEDGER,
                        title = "Negative quantity on ${item.itemName}",
                        description = "Item Master contains negative stock (${item.stockQty}) or minimum stock (${item.minStockQty}).",
                        beforeSummary = "Stock: ${item.stockQty}, Min: ${item.minStockQty}",
                        afterSummary = "Clamp negative values to 0",
                        autoFixable = true,
                        patches = listOf(
                            DiagnosticPatch(
                                collectionName = "items",
                                docId = item.id,
                                docRef = item.itemCode.ifBlank { item.itemName },
                                fields = fields,
                                previousFields = prev
                            )
                        )
                    )
                )
            }
        }

        // 14. Duplicate PO, SO, PRC & Dispatch document numbers
        snapshot.purchaseDocs.filter { it.docNo.isNotBlank() }
            .groupBy { "${it.docType.uppercase()}::${norm(it.docNo)}" }
            .forEach { (key, list) ->
                if (list.size > 1) {
                    val docType = key.substringBefore("::")
                    val docNo = key.substringAfter("::").uppercase()
                    issues.add(
                        DiagnosticIssue(
                            id = "dup-po-$key",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.DOC_NUMBERING,
                            title = "Duplicate $docType Doc No: $docNo",
                            description = "${list.size} $docType records share document number \"$docNo\".",
                            beforeSummary = "${list.size} records with $docNo",
                            afterSummary = "Re-number duplicate document in Purchase",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }
        snapshot.salesDocs.filter { it.docNo.isNotBlank() }
            .groupBy { "${it.docType.uppercase()}::${norm(it.docNo)}" }
            .forEach { (key, list) ->
                if (list.size > 1) {
                    val docType = key.substringBefore("::")
                    val docNo = key.substringAfter("::").uppercase()
                    issues.add(
                        DiagnosticIssue(
                            id = "dup-sales-$key",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.DOC_NUMBERING,
                            title = "Duplicate $docType Doc No: $docNo",
                            description = "${list.size} $docType records share document number \"$docNo\".",
                            beforeSummary = "${list.size} records with $docNo",
                            afterSummary = "Re-number duplicate document in Sales",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }
        snapshot.prcOrders.filter { it.prcNo.isNotBlank() }
            .groupBy { norm(it.prcNo) }
            .forEach { (prcNo, list) ->
                if (list.size > 1) {
                    issues.add(
                        DiagnosticIssue(
                            id = "dup-prc-$prcNo",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.DOC_NUMBERING,
                            title = "Duplicate PRC No: ${prcNo.uppercase()}",
                            description = "${list.size} production cards share PRC number \"${prcNo.uppercase()}\".",
                            beforeSummary = "${list.size} PRCs with ${prcNo.uppercase()}",
                            afterSummary = "Re-number duplicate PRC in Production",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }
        snapshot.dispatchRecords.filter { it.dispatchNo.isNotBlank() }
            .groupBy { norm(it.dispatchNo) }
            .forEach { (dspNo, list) ->
                if (list.size > 1) {
                    issues.add(
                        DiagnosticIssue(
                            id = "dup-dsp-$dspNo",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.DOC_NUMBERING,
                            title = "Duplicate Dispatch No: ${dspNo.uppercase()}",
                            description = "${list.size} dispatch records share number \"${dspNo.uppercase()}\".",
                            beforeSummary = "${list.size} dispatches with ${dspNo.uppercase()}",
                            afterSummary = "Re-number duplicate challan in Dispatch",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }

        // 15. Orphan QC & Dispatch references pointing to missing PRC numbers
        val prcNos = snapshot.prcOrders.map { norm(it.prcNo) }.filter { it.isNotBlank() }.toSet()
        if (prcNos.isNotEmpty()) {
            snapshot.qcRecords.forEach { qc ->
                if (qc.prcNo.isNotBlank() && norm(qc.prcNo) !in prcNos) {
                    issues.add(
                        DiagnosticIssue(
                            id = "orphan-qc-prc-${qc.id}",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.BROKEN_LINK,
                            title = "QC ${qc.reportNo} links missing PRC ${qc.prcNo}",
                            description = "No active PRC matches \"${qc.prcNo}\". Verify PRC traceability link.",
                            beforeSummary = "prcNo: \"${qc.prcNo}\" (not found)",
                            afterSummary = "Update PRC No in Quality & NDT",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }
            snapshot.dispatchRecords.forEach { dsp ->
                if (dsp.prcNo.isNotBlank() && norm(dsp.prcNo) !in prcNos) {
                    issues.add(
                        DiagnosticIssue(
                            id = "orphan-dsp-prc-${dsp.id}",
                            severity = DiagnosticSeverity.WARNING,
                            category = DiagnosticCategory.BROKEN_LINK,
                            title = "Dispatch ${dsp.dispatchNo} links missing PRC ${dsp.prcNo}",
                            description = "No active PRC matches \"${dsp.prcNo}\". Verify dispatch traceability link.",
                            beforeSummary = "prcNo: \"${dsp.prcNo}\" (not found)",
                            afterSummary = "Update PRC No in Packing & Dispatch",
                            autoFixable = false,
                            patches = emptyList()
                        )
                    )
                }
            }
        }

        return issues
    }
}
