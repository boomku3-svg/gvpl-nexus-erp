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
        FieldDiffSpec("remark", "Remarks / Dispatch Note", "Notes")
    )

    val QC_RECORD_FIELDS = listOf(
        FieldDiffSpec("heatNo", "Heat No.", "Traceability"),
        FieldDiffSpec("testMethod", "Test Method / Std", "Inspection"),
        FieldDiffSpec("shellPressureBar", "Shell Pressure (bar)", "Pressure Test"),
        FieldDiffSpec("seatPressureBar", "Seat Pressure (bar)", "Pressure Test"),
        FieldDiffSpec("result", "Inspection Result", "Sign-off"),
        FieldDiffSpec("inspectorName", "Inspector", "Sign-off"),
        FieldDiffSpec("remark", "QC Observations", "Notes")
    )
}
