package com.example.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class MaintenanceRbacCapabilities(
    val isAdmin: Boolean,
    val canWriteMaintenance: Boolean,
    val canModifyMaintenance: Boolean,
    val canDeleteMaintenance: Boolean,
    val canLoadMaintenanceDefaults: Boolean
)

data class MaintenanceValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

object MaintenanceValidation {
    const val EPS = 0.001

    fun normKey(v: String?): String = v.orEmpty().trim().lowercase(Locale.US)

    fun roundCost(v: Double): Double {
        if (!v.isFinite()) return 0.0
        return (v * 100.0).roundToLong() / 100.0
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canWrite: Boolean,
        canModify: Boolean,
        canDelete: Boolean
    ): MaintenanceRbacCapabilities = MaintenanceRbacCapabilities(
        isAdmin = isAdmin,
        canWriteMaintenance = isAdmin || canWrite,
        canModifyMaintenance = isAdmin || canModify,
        canDeleteMaintenance = isAdmin || canDelete,
        canLoadMaintenanceDefaults = isAdmin
    )

    fun isOpenPmStage(stage: String): Boolean =
        stage.trim().uppercase(Locale.US) in setOf("DUE", "PLANNED", "PLAN_REQUEST", "HANDOVER", "ACCEPTANCE")

    fun buildPmPlanKey(machineName: String, activityName: String, frequency: String): String =
        "${normKey(machineName)}|${normKey(activityName)}|${normKey(frequency)}"

    fun validateBreakdownSave(
        record: MachineDowntimeRecord,
        existingRecords: List<MachineDowntimeRecord>,
        editingId: String? = null
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        val machine = record.machineName.trim()
        val startStr = record.startTime.trim()
        val reason = record.idleReason.trim()
        val category = record.category.trim()
        val logNo = record.logNo.trim()
        val editKey = (editingId ?: record.id).trim()

        if (machine.isBlank()) {
            errors += "Machine is required."
        }
        if (startStr.isBlank()) {
            errors += "Breakdown Start Time is required."
        } else if (GvplMaintenanceCatalog.parseMaintenanceDateTime(startStr) == null) {
            errors += "Breakdown Start Time must be a valid timestamp (e.g. dd-MM-yyyy hh:mm:ss AM/PM or HH:mm)."
        }
        if (reason.isBlank() && category.isBlank()) {
            errors += "Idle Reason or Breakdown Category is required."
        }

        if (logNo.isNotBlank()) {
            val dupNo = existingRecords.firstOrNull {
                it.id != editKey && normKey(it.logNo) == normKey(logNo)
            }
            if (dupNo != null) {
                errors += "Duplicate breakdown reference number \"$logNo\"."
            }
        }

        if (machine.isNotBlank() && record.status != "RESOLVED") {
            val targetReasonKey = normKey(reason.ifBlank { category })
            val dupOpen = existingRecords.firstOrNull { r ->
                if (r.id == editKey) return@firstOrNull false
                if (GvplMaintenanceCatalog.effectiveRecordType(r) != "BREAKDOWN") return@firstOrNull false
                if (r.status == "RESOLVED") return@firstOrNull false
                if (normKey(r.machineName) != normKey(machine)) return@firstOrNull false
                normKey(r.idleReason.ifBlank { r.category }) == targetReasonKey
            }
            if (dupOpen != null) {
                errors += "An active breakdown (${dupOpen.logNo.ifBlank { "OPEN" }}) already exists for \"$machine\" with reason \"${reason.ifBlank { category }}\"."
            }
        }

        val endStr = record.endTime.trim()
        if (endStr.isNotBlank() || record.status == "RESOLVED") {
            if (endStr.isBlank()) {
                errors += "End Time is required for a completed breakdown."
            } else if (GvplMaintenanceCatalog.parseMaintenanceDateTime(endStr) == null) {
                errors += "End Time must be a valid timestamp (e.g. dd-MM-yyyy hh:mm:ss AM/PM or HH:mm)."
            } else if (startStr.isNotBlank() && GvplMaintenanceCatalog.parseMaintenanceDateTime(startStr) != null) {
                val signed = GvplMaintenanceCatalog.computeSignedDowntimeMinutes(startStr, endStr)
                when {
                    signed == null -> errors += "Start Time and End Time formats must both include dates or both be time-of-day."
                    signed < 0 -> errors += "End Time cannot be earlier than Breakdown Start Time."
                    record.status == "RESOLVED" && record.downtimeMinutes <= 0 ->
                        errors += "Downtime duration must be greater than 0 minutes to close a breakdown."
                }
            }
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateResolveBreakdown(
        startTime: String,
        endTime: String,
        downtimeMinutes: Int,
        actionTaken: String,
        spares: List<MaintenanceSpareItem> = emptyList(),
        items: List<ItemRecord> = emptyList(),
        canWriteStore: Boolean = true,
        canWritePurchase: Boolean = true,
        existingStoreTxns: List<StoreTxnRecord> = emptyList(),
        existingPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
        refDocNo: String = ""
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()

        if (startTime.trim().isBlank()) {
            errors += "Original breakdown start time is missing."
        } else if (GvplMaintenanceCatalog.parseMaintenanceDateTime(startTime) == null) {
            errors += "Breakdown start time is invalid."
        }

        if (endTime.trim().isBlank()) {
            errors += "End Time is required."
        } else if (GvplMaintenanceCatalog.parseMaintenanceDateTime(endTime) == null) {
            errors += "End Time must be a valid timestamp (e.g. dd-MM-yyyy hh:mm:ss AM/PM)."
        } else if (startTime.trim().isNotBlank() && GvplMaintenanceCatalog.parseMaintenanceDateTime(startTime) != null) {
            val signed = GvplMaintenanceCatalog.computeSignedDowntimeMinutes(startTime, endTime)
            when {
                signed == null -> errors += "Start Time and End Time must use matching date/time formats."
                signed < 0 -> errors += "End Time cannot be earlier than Breakdown Start Time."
                signed == 0 && downtimeMinutes <= 0 ->
                    errors += "End Time must be after Start Time (downtime must be greater than 0 minutes)."
            }
        }

        if (downtimeMinutes <= 0) {
            errors += "Downtime duration must be greater than 0 minutes."
        }

        if (actionTaken.trim().isBlank()) {
            errors += "Corrective Action Taken is required."
        }

        if (spares.isNotEmpty()) {
            val spCheck = validateMaintenanceSparesBatch(
                spares = spares,
                items = items,
                canWriteStore = canWriteStore,
                canWritePurchase = canWritePurchase,
                existingStoreTxns = existingStoreTxns,
                existingPurchaseDocs = existingPurchaseDocs,
                refDocNo = refDocNo
            )
            errors += spCheck.errors
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validatePreventiveActivity(
        name: String,
        frequencies: List<String>,
        existingActivities: List<ConfigMasterRecord>,
        editingId: String? = null
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        val cleanName = name.trim()
        val allowedFreqs = GvplMaintenanceCatalog.FREQUENCIES.map { it.lowercase(Locale.US) }.toSet()

        if (cleanName.isBlank()) {
            errors += "Activity name is required."
        } else {
            val dup = existingActivities.firstOrNull {
                it.masterType == "MAINTENANCE_ACTIVITY" &&
                    it.id != editingId.orEmpty() &&
                    normKey(it.name) == normKey(cleanName)
            }
            if (dup != null) {
                errors += "Preventive activity \"$cleanName\" already exists."
            }
        }

        if (frequencies.isEmpty()) {
            errors += "Select at least one maintenance frequency."
        } else {
            val bad = frequencies.filter { it.trim().lowercase(Locale.US) !in allowedFreqs }
            if (bad.isNotEmpty()) {
                errors += "Unsupported frequency: ${bad.joinToString(", ")}."
            }
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateManualPmPlan(
        machineName: String,
        activityName: String,
        frequency: String,
        lastMaintenanceDate: String,
        dueDate: String,
        existingRecords: List<MachineDowntimeRecord>,
        editingId: String? = null
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()

        if (machineName.trim().isBlank()) errors += "Machine is required."
        if (activityName.trim().isBlank()) errors += "Preventive Activity is required."

        val freqValid = GvplMaintenanceCatalog.FREQUENCIES.any { it.equals(frequency.trim(), ignoreCase = true) }
        if (!freqValid) {
            errors += "Select a valid PM frequency (Daily, Weekly, Monthly, Quarterly, Half Yearly, Yearly)."
        }

        val lastParsed = if (lastMaintenanceDate.trim().isNotBlank()) {
            GvplMaintenanceCatalog.parseStrictLocalDate(lastMaintenanceDate)
        } else null
        if (lastMaintenanceDate.trim().isNotBlank() && lastParsed == null) {
            errors += "Last Maintenance Date must be a valid calendar date (dd-MM-yyyy)."
        }

        val dueParsed = GvplMaintenanceCatalog.parseStrictLocalDate(dueDate)
        if (dueDate.trim().isBlank() || dueParsed == null) {
            errors += "Due Date is required and must be a valid calendar date (dd-MM-yyyy)."
        }
        if (lastParsed != null && dueParsed != null && dueParsed.isBefore(lastParsed)) {
            errors += "Due Date cannot be earlier than Last Maintenance Date."
        }

        if (machineName.trim().isNotBlank() && activityName.trim().isNotBlank() && freqValid) {
            val targetKey = buildPmPlanKey(machineName, activityName, frequency)
            val dup = existingRecords.firstOrNull { r ->
                if (r.id == editingId.orEmpty()) return@firstOrNull false
                if (GvplMaintenanceCatalog.effectiveRecordType(r) != "PM_PLAN") return@firstOrNull false
                if (!isOpenPmStage(GvplMaintenanceCatalog.effectiveWorkflowStage(r))) return@firstOrNull false
                buildPmPlanKey(r.machineName, r.activityName, r.frequency) == targetKey
            }
            if (dup != null) {
                errors += "An active PM plan (${dup.logNo.ifBlank { GvplMaintenanceCatalog.effectiveWorkflowStage(dup) }}) already exists for ${machineName.trim()} — ${activityName.trim()} ($frequency)."
            }
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateSchedulePmRows(
        rows: List<ComputedDuePmRow>,
        scheduleDate: String,
        existingRecords: List<MachineDowntimeRecord>
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()

        if (rows.isEmpty()) {
            errors += "Select at least one due PM task to schedule."
        }
        if (scheduleDate.trim().isBlank() || GvplMaintenanceCatalog.parseStrictLocalDate(scheduleDate) == null) {
            errors += "Schedule Date is required and must be a valid calendar date (dd-MM-yyyy)."
        }

        val batchKeys = mutableSetOf<String>()
        for (row in rows) {
            val key = buildPmPlanKey(row.machineName, row.activityName, row.frequency)
            if (!batchKeys.add(key)) {
                errors += "Duplicate task selected in batch: ${row.machineName} — ${row.activityName} (${row.frequency})."
                continue
            }
            val conflict = existingRecords.firstOrNull { r ->
                if (row.existingRecordId.isNotBlank() && r.id == row.existingRecordId) return@firstOrNull false
                if (GvplMaintenanceCatalog.effectiveRecordType(r) != "PM_PLAN") return@firstOrNull false
                val st = GvplMaintenanceCatalog.effectiveWorkflowStage(r)
                if (st == "COMPLETED") return@firstOrNull false
                if (st == "DUE" && row.existingRecordId.isBlank()) {
                    return@firstOrNull buildPmPlanKey(r.machineName, r.activityName, r.frequency) == key
                }
                if (st in setOf("PLANNED", "PLAN_REQUEST", "HANDOVER", "ACCEPTANCE")) {
                    return@firstOrNull buildPmPlanKey(r.machineName, r.activityName, r.frequency) == key
                }
                false
            }
            if (conflict != null) {
                errors += "${row.machineName} — ${row.activityName} (${row.frequency}) already has an active plan (${conflict.logNo.ifBlank { GvplMaintenanceCatalog.effectiveWorkflowStage(conflict) }})."
            }
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateHandoverComplete(
        record: MachineDowntimeRecord,
        actionTaken: String,
        durationMinutes: Int,
        spares: List<MaintenanceSpareItem> = emptyList(),
        items: List<ItemRecord> = emptyList(),
        canWriteStore: Boolean = true,
        canWritePurchase: Boolean = true,
        existingStoreTxns: List<StoreTxnRecord> = emptyList(),
        existingPurchaseDocs: List<PurchaseDocRecord> = emptyList()
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        val curStage = GvplMaintenanceCatalog.effectiveWorkflowStage(record)
        if (curStage != "HANDOVER") {
            errors += "PM task must be in HANDOVER stage before work completion (current stage: $curStage)."
        }
        if (actionTaken.trim().isBlank()) {
            errors += "Checklist & Work Completed notes are required."
        }
        if (durationMinutes <= 0) {
            errors += "Duration must be greater than 0 minutes."
        }
        if (spares.isNotEmpty()) {
            val spCheck = validateMaintenanceSparesBatch(
                spares = spares,
                items = items,
                canWriteStore = canWriteStore,
                canWritePurchase = canWritePurchase,
                existingStoreTxns = existingStoreTxns,
                existingPurchaseDocs = existingPurchaseDocs,
                refDocNo = record.logNo
            )
            errors += spCheck.errors
        }
        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validatePmStageTransition(
        record: MachineDowntimeRecord,
        targetStage: String
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        val current = GvplMaintenanceCatalog.effectiveWorkflowStage(record)
        val target = targetStage.trim().uppercase(Locale.US)

        if (GvplMaintenanceCatalog.effectiveRecordType(record) != "PM_PLAN") {
            errors += "Workflow transitions only apply to Preventive Maintenance plans."
            return MaintenanceValidationResult(valid = false, errors = errors)
        }

        when (target) {
            "HANDOVER" -> {
                if (current !in setOf("DUE", "PLANNED", "PLAN_REQUEST")) {
                    errors += "Cannot handover task from stage \"$current\"."
                }
            }
            "ACCEPTANCE" -> {
                if (current != "HANDOVER") {
                    errors += "Cannot submit for acceptance from stage \"$current\"."
                }
                if (record.actionTaken.trim().isBlank()) {
                    errors += "Work completed notes are required before Production Acceptance."
                }
                if (record.downtimeMinutes <= 0) {
                    errors += "Duration must be greater than 0 minutes before Production Acceptance."
                }
            }
            "COMPLETED" -> {
                if (current != "ACCEPTANCE") {
                    errors += "Machine must complete PM work and reach ACCEPTANCE stage before closing (current: $current)."
                }
                if (record.actionTaken.trim().isBlank()) {
                    errors += "Cannot close PM task without completed checklist/work notes."
                }
            }
            else -> errors += "Unsupported target stage \"$targetStage\"."
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateMaintenanceSparesBatch(
        spares: List<MaintenanceSpareItem>,
        items: List<ItemRecord>,
        canWriteStore: Boolean,
        canWritePurchase: Boolean,
        existingStoreTxns: List<StoreTxnRecord> = emptyList(),
        existingPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
        refDocNo: String = ""
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        val requestedByItemKey = linkedMapOf<String, Triple<String, Double, ItemRecord>>()

        for (sp in spares) {
            if (sp.synced || sp.syncedDocNo.trim().isNotBlank()) continue
            val name = sp.itemName.trim()
            val qty = sp.qty
            if (name.isBlank()) {
                errors += "Spare item name is required."
                continue
            }
            if (!qty.isFinite() || qty <= 0.0) {
                errors += "Spare quantity for \"$name\" must be greater than 0."
                continue
            }

            when (sp.source.trim().uppercase(Locale.US)) {
                "STORE_ISSUE" -> {
                    if (!canWriteStore) {
                        errors += "Access Denied: Store Write permission is required to issue \"$name\" from Store."
                        continue
                    }
                    val matched = items.firstOrNull { normKey(it.itemName) == normKey(name) }
                    if (matched == null) {
                        errors += "Spare \"$name\" was not found in Store Item Master. Create the item or select Raise Purchase Indent."
                        continue
                    }
                    if (refDocNo.trim().isNotBlank()) {
                        val alreadyInLedger = existingStoreTxns.any {
                            it.txnType == "TOOL_ISSUE" &&
                                normKey(it.prcNo) == normKey(refDocNo) &&
                                normKey(it.itemName) == normKey(name) &&
                                abs(it.qty - qty) <= EPS
                        }
                        if (alreadyInLedger) {
                            errors += "Duplicate Store Issue blocked: \"$name\" ($qty) is already issued against $refDocNo."
                            continue
                        }
                    }
                    val key = normKey(matched.itemName)
                    val cur = requestedByItemKey[key]
                    requestedByItemKey[key] = Triple(matched.itemName, (cur?.second ?: 0.0) + qty, matched)
                }
                "PURCHASE_INDENT" -> {
                    if (!canWritePurchase) {
                        errors += "Access Denied: Purchase Write permission is required to raise an indent for \"$name\"."
                        continue
                    }
                    if (refDocNo.trim().isNotBlank()) {
                        val alreadyIndented = existingPurchaseDocs.any {
                            it.docType == "INDENT" &&
                                normKey(it.refNo) == normKey(refDocNo) &&
                                normKey(it.itemName) == normKey(name) &&
                                abs(it.orderQty - qty) <= EPS
                        }
                        if (alreadyIndented) {
                            errors += "Duplicate Purchase Indent blocked: \"$name\" ($qty) is already indented for $refDocNo."
                        }
                    }
                }
            }
        }

        requestedByItemKey.values.forEach { (displayName, totalQty, item) ->
            val avail = item.stockQty
            if (totalQty > avail + EPS) {
                errors += "Insufficient Store stock for \"$displayName\": requested $totalQty ${item.uom.ifBlank { "NOS" }}, available $avail ${item.uom.ifBlank { "NOS" }}. Switch source to Raise Purchase Indent or reduce qty."
            }
        }

        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateQuickIssueSpare(
        record: MachineDowntimeRecord?,
        item: ItemRecord?,
        qty: Double,
        canModifyMaintenance: Boolean,
        canWriteStore: Boolean
    ): MaintenanceValidationResult {
        val errors = mutableListOf<String>()
        if (!canModifyMaintenance) {
            errors += "Access Denied: Maintenance Modify permission is required to issue spares."
        }
        if (!canWriteStore) {
            errors += "Access Denied: Store Write permission is required to deduct Store stock."
        }
        if (record == null || record.id.isBlank()) {
            errors += "Select a saved breakdown or PM record."
        }
        if (item == null) {
            errors += "Select a valid Store item."
        }
        if (!qty.isFinite() || qty <= 0.0) {
            errors += "Enter a valid positive issue quantity."
        }
        if (item != null && qty.isFinite() && qty > 0.0 && qty > item.stockQty + EPS) {
            errors += "Insufficient Store stock for \"${item.itemName}\": available ${item.stockQty} ${item.uom.ifBlank { "NOS" }}, requested $qty."
        }
        return MaintenanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }
}
