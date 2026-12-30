package com.example.data

/**
 * Pure 3-way optimistic conflict-detection and field-by-field merge engine.
 * Parity counterpart to Web `conflictDiffEngine.ts`.
 * Zero extra Firestore reads: compares Baseline (opened snapshot) vs Mine vs Server.
 */
enum class FieldDiffKind {
    SAME,
    LOCAL_ONLY,
    SERVER_ONLY,
    CONFLICT
}

enum class FieldResolutionChoice {
    MINE,
    SERVER
}

data class FieldDiffSpec(
    val key: String,
    val label: String,
    val category: String = "General"
)

data class ConflictBaselineSnapshot(
    val entityType: String,
    val entityId: String,
    val label: String,
    val baseFields: Map<String, String>,
    val baseUpdatedAtMs: Long = 0L,
    val capturedAtMs: Long = System.currentTimeMillis()
)

data class FieldDiffItem(
    val key: String,
    val label: String,
    val category: String,
    val baseValue: String,
    val localValue: String,
    val serverValue: String,
    val kind: FieldDiffKind,
    val resolution: FieldResolutionChoice
)

data class ConflictAnalysisResult(
    val entityType: String,
    val entityId: String,
    val label: String,
    val hasConflict: Boolean,
    val hasServerChanges: Boolean,
    val conflictCount: Int,
    val autoMergedCount: Int,
    val localOnlyCount: Int,
    val serverOnlyCount: Int,
    val items: List<FieldDiffItem>
)

object ConflictDiffEngine {

    private fun normalize(value: String?): String = value?.trim().orEmpty()

    fun displayValue(value: String?): String {
        val trimmed = normalize(value)
        return if (trimmed.isEmpty()) "(empty)" else trimmed
    }

    /**
     * Captures an immutable baseline snapshot when an edit session opens.
     * Restoring a local draft must NOT replace this snapshot so stale drafts
     * still trigger conflict detection against newer server edits.
     */
    fun createBaseline(
        entityType: String,
        entityId: String,
        label: String,
        recordFields: Map<String, String>,
        updatedAtMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): ConflictBaselineSnapshot {
        return ConflictBaselineSnapshot(
            entityType = entityType,
            entityId = entityId,
            label = label,
            baseFields = recordFields.toMap(),
            baseUpdatedAtMs = updatedAtMs,
            capturedAtMs = nowMs
        )
    }

    fun analyze(
        baseline: ConflictBaselineSnapshot,
        localFields: Map<String, String>,
        serverFields: Map<String, String>,
        specs: List<FieldDiffSpec>
    ): ConflictAnalysisResult {
        val items = mutableListOf<FieldDiffItem>()
        var conflictCount = 0
        var localOnlyCount = 0
        var serverOnlyCount = 0

        for (spec in specs) {
            val baseVal = normalize(baseline.baseFields[spec.key])
            val localVal = normalize(localFields[spec.key])
            val serverVal = normalize(serverFields[spec.key])

            val localChanged = localVal != baseVal
            val serverChanged = serverVal != baseVal
            val sameNow = localVal == serverVal

            val kind: FieldDiffKind
            val defaultChoice: FieldResolutionChoice

            when {
                sameNow -> {
                    kind = FieldDiffKind.SAME
                    defaultChoice = FieldResolutionChoice.MINE
                }
                localChanged && !serverChanged -> {
                    kind = FieldDiffKind.LOCAL_ONLY
                    defaultChoice = FieldResolutionChoice.MINE
                    localOnlyCount++
                }
                !localChanged && serverChanged -> {
                    kind = FieldDiffKind.SERVER_ONLY
                    defaultChoice = FieldResolutionChoice.SERVER
                    serverOnlyCount++
                }
                else -> {
                    kind = FieldDiffKind.CONFLICT
                    defaultChoice = FieldResolutionChoice.MINE
                    conflictCount++
                }
            }

            items += FieldDiffItem(
                key = spec.key,
                label = spec.label,
                category = spec.category,
                baseValue = displayValue(baseVal),
                localValue = displayValue(localVal),
                serverValue = displayValue(serverVal),
                kind = kind,
                resolution = defaultChoice
            )
        }

        return ConflictAnalysisResult(
            entityType = baseline.entityType,
            entityId = baseline.entityId,
            label = baseline.label,
            hasConflict = conflictCount > 0,
            hasServerChanges = serverOnlyCount > 0 || conflictCount > 0,
            conflictCount = conflictCount,
            autoMergedCount = localOnlyCount + serverOnlyCount,
            localOnlyCount = localOnlyCount,
            serverOnlyCount = serverOnlyCount,
            items = items
        )
    }

    fun setBulkResolution(
        items: List<FieldDiffItem>,
        choice: FieldResolutionChoice
    ): List<FieldDiffItem> = items.map { item ->
        if (item.kind == FieldDiffKind.SAME) item else item.copy(resolution = choice)
    }

    fun setFieldResolution(
        items: List<FieldDiffItem>,
        key: String,
        choice: FieldResolutionChoice
    ): List<FieldDiffItem> = items.map { item ->
        if (item.key == key) item.copy(resolution = choice) else item
    }

    /**
     * Merges resolved field values onto the latest server field map so unrelated
     * fields outside [items] stay untouched.
     */
    fun applyResolutions(
        serverFields: Map<String, String>,
        items: List<FieldDiffItem>
    ): Map<String, String> {
        val merged = serverFields.toMutableMap()
        for (item in items) {
            if (item.kind == FieldDiffKind.SAME) continue
            val chosen = if (item.resolution == FieldResolutionChoice.MINE) {
                item.localValue
            } else {
                item.serverValue
            }
            merged[item.key] = if (chosen == "(empty)") "" else chosen
        }
        return merged
    }

    val SALES_ORDER_FIELDS = listOf(
        FieldDiffSpec("customerName", "Customer Name", "Party"),
        FieldDiffSpec("refNo", "Customer PO / Ref No.", "Reference"),
        FieldDiffSpec("docDate", "Document Date", "Reference"),
        FieldDiffSpec("dueDate", "Delivery Due Date", "Schedule"),
        FieldDiffSpec("status", "Order Status", "Workflow"),
        FieldDiffSpec("netAmount", "Net Amount (INR)", "Commercials"),
        FieldDiffSpec("paymentTerms", "Payment Terms", "Commercials"),
        FieldDiffSpec("remark", "Remarks / Dispatch Note", "Notes")
    )

    val PRC_ORDER_FIELDS = listOf(
        FieldDiffSpec("productName", "Product / Valve", "Specification"),
        FieldDiffSpec("heatNo", "Heat / Cast No.", "Traceability"),
        FieldDiffSpec("batchNo", "Batch No.", "Traceability"),
        FieldDiffSpec("qty", "Order Qty", "Quantities"),
        FieldDiffSpec("completedQty", "Completed Qty", "Quantities"),
        FieldDiffSpec("rejectedQty", "Rejected Qty", "Quantities"),
        FieldDiffSpec("currentStage", "Current Stage", "Workflow"),
        FieldDiffSpec("status", "PRC Status", "Workflow"),
        FieldDiffSpec("dueDate", "Target Date", "Schedule"),
        FieldDiffSpec("remark", "Production Remark", "Notes")
    )

    val QC_RECORD_FIELDS = listOf(
        FieldDiffSpec("heatNo", "Heat No.", "Traceability"),
        FieldDiffSpec("testMethod", "Test Method / Std", "Inspection"),
        FieldDiffSpec("shellPressureBar", "Shell Pressure (bar)", "Pressure Test"),
        FieldDiffSpec("seatPressureBar", "Seat Pressure (bar)", "Pressure Test"),
        FieldDiffSpec("holdTimeSec", "Hold Time (sec)", "Pressure Test"),
        FieldDiffSpec("result", "Inspection Result", "Sign-off"),
        FieldDiffSpec("inspectorName", "Inspector", "Sign-off"),
        FieldDiffSpec("remark", "QC Observations", "Notes")
    )

    val OUTSOURCE_CHALLAN_FIELDS = listOf(
        FieldDiffSpec("vendorName", "Subcontract Vendor", "Vendor"),
        FieldDiffSpec("processName", "Operation / Process", "Vendor"),
        FieldDiffSpec("challanQty", "Challan Qty", "Quantities"),
        FieldDiffSpec("okQty", "OK Return Qty", "Quantities"),
        FieldDiffSpec("rejQty", "Rejected Qty", "Quantities"),
        FieldDiffSpec("pendingQty", "Pending Qty", "Quantities"),
        FieldDiffSpec("transportName", "Transporter", "Transport"),
        FieldDiffSpec("vehicleNo", "Vehicle No.", "Transport"),
        FieldDiffSpec("status", "DC Status", "Workflow"),
        FieldDiffSpec("remark", "DC Remark", "Notes")
    )

    private fun fmtConflictNum(v: Double): String =
        if (!v.isFinite()) "" else if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    fun salesDocToConflictFields(doc: SalesDocRecord): Map<String, String> {
        val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(doc)
        return mapOf(
            "customerName" to doc.customerName,
            "refNo" to doc.refNo,
            "docDate" to doc.docDate,
            "dueDate" to doc.deliveryDate,
            "status" to doc.status,
            "netAmount" to fmtConflictNum(doc.netAmount),
            "paymentTerms" to gov.paymentTerms,
            "remark" to ValveLifecycleEngine.stripSalesQapMeta(doc.remark)
        )
    }

    fun applySalesDocResolutions(
        server: SalesDocRecord,
        localCandidate: SalesDocRecord,
        resolvedItems: List<FieldDiffItem>
    ): SalesDocRecord {
        val choiceMap = resolvedItems.filter { it.kind != FieldDiffKind.SAME }.associate { it.key to it.resolution }
        fun <T> pick(key: String, mine: T, srv: T): T =
            if (choiceMap[key] == FieldResolutionChoice.SERVER) srv else mine

        val localGov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(localCandidate)
        val serverGov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(server)
        val chosenTerms = pick("paymentTerms", localGov.paymentTerms, serverGov.paymentTerms)
        val baseTerms = SalesFeasibilityEngine.stripOrderMeta(EnterpriseUpgradeEngine.stripSalesGovernanceMeta(localCandidate.termsAndConditions))
        val orderMeta = SalesFeasibilityEngine.parseOrderMeta(localCandidate.termsAndConditions)
        val mergedWithOrder = SalesFeasibilityEngine.serializeTermsWithMeta(baseTerms, orderMeta)
        val finalTerms = if (localCandidate.docType == "SALES_ORDER") {
            EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(mergedWithOrder, localGov.copy(paymentTerms = chosenTerms))
        } else {
            mergedWithOrder
        }
        val localQap = ValveLifecycleEngine.parseSalesQapMeta(localCandidate.remark)
        val chosenRemarkPlain = pick(
            "remark",
            ValveLifecycleEngine.stripSalesQapMeta(localCandidate.remark),
            ValveLifecycleEngine.stripSalesQapMeta(server.remark)
        )
        return localCandidate.copy(
            customerName = pick("customerName", localCandidate.customerName, server.customerName),
            refNo = pick("refNo", localCandidate.refNo, server.refNo),
            docDate = pick("docDate", localCandidate.docDate, server.docDate),
            deliveryDate = pick("dueDate", localCandidate.deliveryDate, server.deliveryDate),
            status = pick("status", localCandidate.status, server.status),
            subTotal = pick("netAmount", localCandidate.subTotal, server.subTotal),
            freightAmount = pick("netAmount", localCandidate.freightAmount, server.freightAmount),
            packingAmount = pick("netAmount", localCandidate.packingAmount, server.packingAmount),
            cgstAmount = pick("netAmount", localCandidate.cgstAmount, server.cgstAmount),
            sgstAmount = pick("netAmount", localCandidate.sgstAmount, server.sgstAmount),
            igstAmount = pick("netAmount", localCandidate.igstAmount, server.igstAmount),
            roundOffAmount = pick("netAmount", localCandidate.roundOffAmount, server.roundOffAmount),
            netAmount = pick("netAmount", localCandidate.netAmount, server.netAmount),
            itemsJson = pick("netAmount", localCandidate.itemsJson, server.itemsJson),
            termsAndConditions = finalTerms,
            remark = ValveLifecycleEngine.mergeSalesQapMeta(chosenRemarkPlain, localQap)
        )
    }

    fun prcToConflictFields(prc: PrcRecord): Map<String, String> = mapOf(
        "productName" to prc.productName,
        "heatNo" to prc.heatNo,
        "batchNo" to prc.batchNo,
        "qty" to fmtConflictNum(prc.qty),
        "completedQty" to fmtConflictNum(prc.completedQty),
        "rejectedQty" to fmtConflictNum(prc.rejectedQty),
        "currentStage" to prc.currentStage,
        "status" to prc.status,
        "dueDate" to prc.targetDate,
        "remark" to prc.remark
    )

    fun applyPrcResolutions(
        server: PrcRecord,
        localCandidate: PrcRecord,
        resolvedItems: List<FieldDiffItem>
    ): PrcRecord {
        val choiceMap = resolvedItems.filter { it.kind != FieldDiffKind.SAME }.associate { it.key to it.resolution }
        fun <T> pick(key: String, mine: T, srv: T): T =
            if (choiceMap[key] == FieldResolutionChoice.SERVER) srv else mine
        return localCandidate.copy(
            productName = pick("productName", localCandidate.productName, server.productName),
            heatNo = pick("heatNo", localCandidate.heatNo, server.heatNo),
            batchNo = pick("batchNo", localCandidate.batchNo, server.batchNo),
            qty = pick("qty", localCandidate.qty, server.qty),
            completedQty = pick("completedQty", localCandidate.completedQty, server.completedQty),
            rejectedQty = pick("rejectedQty", localCandidate.rejectedQty, server.rejectedQty),
            currentStage = pick("currentStage", localCandidate.currentStage, server.currentStage),
            status = pick("status", localCandidate.status, server.status),
            targetDate = pick("dueDate", localCandidate.targetDate, server.targetDate),
            remark = pick("remark", localCandidate.remark, server.remark),
            issuedQty = maxOf(localCandidate.issuedQty, server.issuedQty),
            pendingQcQty = server.pendingQcQty,
            stageStockQty = server.stageStockQty
        )
    }

    fun challanToConflictFields(challan: OutsourceChallanRecord): Map<String, String> = mapOf(
        "vendorName" to challan.vendorName,
        "processName" to challan.processName,
        "challanQty" to fmtConflictNum(challan.challanQty),
        "okQty" to fmtConflictNum(challan.okQty),
        "rejQty" to fmtConflictNum(challan.rejQty),
        "pendingQty" to fmtConflictNum(challan.pendingQty),
        "transportName" to challan.transportName,
        "vehicleNo" to challan.vehicleNo,
        "status" to challan.status,
        "remark" to EnterpriseUpgradeEngine.stripOutsourceScoMeta(challan.remark)
    )

    fun applyChallanResolutions(
        server: OutsourceChallanRecord,
        localCandidate: OutsourceChallanRecord,
        resolvedItems: List<FieldDiffItem>
    ): OutsourceChallanRecord {
        val choiceMap = resolvedItems.filter { it.kind != FieldDiffKind.SAME }.associate { it.key to it.resolution }
        fun <T> pick(key: String, mine: T, srv: T): T =
            if (choiceMap[key] == FieldResolutionChoice.SERVER) srv else mine
        val chosenQty = pick("challanQty", localCandidate.challanQty, server.challanQty)
        val sco = EnterpriseUpgradeEngine.parseOutsourceScoMeta(localCandidate)
        val chosenRemarkPlain = pick(
            "remark",
            EnterpriseUpgradeEngine.stripOutsourceScoMeta(localCandidate.remark),
            EnterpriseUpgradeEngine.stripOutsourceScoMeta(server.remark)
        )
        return localCandidate.copy(
            vendorName = pick("vendorName", localCandidate.vendorName, server.vendorName),
            processName = pick("processName", localCandidate.processName, server.processName),
            challanQty = chosenQty,
            okQty = pick("okQty", localCandidate.okQty, server.okQty),
            rejQty = pick("rejQty", localCandidate.rejQty, server.rejQty),
            pendingQty = pick("pendingQty", localCandidate.pendingQty, server.pendingQty),
            transportName = pick("transportName", localCandidate.transportName, server.transportName),
            vehicleNo = pick("vehicleNo", localCandidate.vehicleNo, server.vehicleNo),
            status = pick("status", localCandidate.status, server.status),
            approxRate = chosenQty * localCandidate.rate,
            netWeightBefore = chosenQty * localCandidate.materialWeight,
            remark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(chosenRemarkPlain, sco)
        )
    }
}
