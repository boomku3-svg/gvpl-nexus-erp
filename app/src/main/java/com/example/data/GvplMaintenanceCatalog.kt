package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class MaintenanceSpareItem(
    val itemName: String = "",
    val itemCode: String = "",
    val qty: Double = 1.0,
    val uom: String = "NOS",
    val source: String = "STORE_ISSUE" // STORE_ISSUE | PURCHASE_INDENT | EXISTING
)

data class ComputedDuePmRow(
    val key: String,
    val existingRecordId: String,
    val existingLogNo: String,
    val machineName: String,
    val machineCode: String,
    val activityName: String,
    val frequency: String,
    val lastMaintenanceDate: String,
    val dueDate: String,
    val scheduleDate: String,
    val workflowStage: String,
    val assignedTo: String,
    val remark: String,
    val isOverdue: Boolean
)

data class MachineReportSummary(
    val machineCode: String,
    val machineName: String,
    val processStage: String,
    val pmRequired: Boolean,
    val openBreakdowns: Int,
    val totalBreakdowns: Int,
    val totalDowntimeMinutes: Int,
    val completedPmCount: Int,
    val duePmCount: Int,
    val nextDueDate: String
)

object GvplMaintenanceCatalog {

    val FREQUENCIES = listOf("Daily", "Monthly", "Quarterly", "Half Yearly", "Yearly")
    val BREAKDOWN_CATEGORIES = listOf("MECHANICAL", "ELECTRICAL", "TOOLING", "POWER", "PREVENTIVE")
    val DEFAULT_IDLE_REASONS = listOf(
        "Spindle Bearing / Noise",
        "Hydraulic Pressure Drop",
        "Tool Turret / Chuck Jam",
        "Power / Drive Fault",
        "Coolant Pump Failure",
        "CNC Controller Alarm",
        "Lubrication System Fault"
    )

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun effectiveRecordType(record: MachineDowntimeRecord): String {
        val raw = record.recordType.trim().uppercase()
        if (raw == "PM_PLAN" || raw == "BREAKDOWN") return raw
        if (record.activityName.isNotBlank() || record.workflowStage.isNotBlank()) return "PM_PLAN"
        return "BREAKDOWN"
    }

    fun effectiveWorkflowStage(record: MachineDowntimeRecord): String {
        val raw = record.workflowStage.trim().uppercase()
        if (raw.isNotBlank()) return raw
        return when (record.status.uppercase()) {
            "RESOLVED" -> "COMPLETED"
            else -> if (record.scheduleDate.isNotBlank()) "PLANNED" else "DUE"
        }
    }

    fun parseFrequencies(activity: ConfigMasterRecord): List<String> {
        val raw = listOf(activity.subtitle, activity.category)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
        val parsed = raw.split(",", "|", "/")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return if (parsed.isEmpty()) listOf("Monthly") else parsed.distinct()
    }

    fun parseSpares(json: String?): List<MaintenanceSpareItem> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("itemName", "").trim()
                    if (name.isBlank()) continue
                    add(
                        MaintenanceSpareItem(
                            itemName = name,
                            itemCode = o.optString("itemCode", ""),
                            qty = o.optDouble("qty", 1.0).takeIf { it > 0.0 } ?: 1.0,
                            uom = o.optString("uom", "NOS").ifBlank { "NOS" },
                            source = o.optString("source", "STORE_ISSUE").ifBlank { "STORE_ISSUE" }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializeSpares(items: List<MaintenanceSpareItem>): String {
        if (items.isEmpty()) return ""
        val arr = JSONArray()
        items.filter { it.itemName.isNotBlank() }.forEach { sp ->
            arr.put(
                JSONObject().apply {
                    put("itemName", sp.itemName.trim())
                    put("itemCode", sp.itemCode.trim())
                    put("qty", sp.qty)
                    put("uom", sp.uom.trim().ifBlank { "NOS" })
                    put("source", sp.source.trim().ifBlank { "STORE_ISSUE" })
                }
            )
        }
        return arr.toString().take(7900)
    }

    fun todayDmy(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    fun nowTimestampDisplay(): String =
        SimpleDateFormat("dd-MM-yyyy hh:mm:ss a", Locale.US).format(Date())

    fun parseFlexibleDate(raw: String?): Date? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().substringBefore(" ")
        val patterns = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy")
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val d = sdf.parse(cleaned)
                if (d != null) return d
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun parseFlexibleDateTime(raw: String?): Date? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val patterns = listOf(
            "dd-MM-yyyy hh:mm:ss a",
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
            "yyyy-MM-dd HH:mm",
            "HH:mm"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val d = sdf.parse(trimmed)
                if (d != null) return d
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun computeDowntimeMinutes(startTime: String, endTime: String): Int {
        val s = parseFlexibleDateTime(startTime) ?: return 0
        val e = parseFlexibleDateTime(endTime) ?: return 0
        val diff = ((e.time - s.time) / 60000L).toInt()
        return diff.coerceAtLeast(0)
    }

    fun computeNextDueDate(lastDateStr: String, frequency: String): String {
        val base = parseFlexibleDate(lastDateStr) ?: Date()
        val cal = Calendar.getInstance().apply { time = base }
        when (frequency.trim().lowercase()) {
            "daily" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "weekly" -> cal.add(Calendar.DAY_OF_YEAR, 7)
            "monthly" -> cal.add(Calendar.MONTH, 1)
            "quarterly" -> cal.add(Calendar.MONTH, 3)
            "half yearly", "half-yearly" -> cal.add(Calendar.MONTH, 6)
            "yearly", "annual" -> cal.add(Calendar.YEAR, 1)
            else -> cal.add(Calendar.MONTH, 1)
        }
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(cal.time)
    }

    fun isDateOverdue(dueDateStr: String): Boolean {
        val due = parseFlexibleDate(dueDateStr) ?: return false
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        return due.before(todayStart) || due == todayStart
    }

    fun extractInstallDateFromMachine(machine: ConfigMasterRecord): String {
        val regex = Regex("""\b(\d{2}-\d{2}-\d{4}|\d{4}-\d{2}-\d{2})\b""")
        val found = regex.find(machine.details)?.value
        if (!found.isNullOrBlank()) {
            val d = parseFlexibleDate(found)
            if (d != null) return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(d)
        }
        return todayDmy()
    }

    fun nextMaintenanceDocNo(
        prefix: String,
        fy: String,
        records: List<MachineDowntimeRecord>
    ): String {
        val normPrefix = "$prefix/$fy/"
        var maxSeq = 0
        records.forEach { r ->
            if (r.logNo.startsWith(normPrefix, ignoreCase = true)) {
                val tail = r.logNo.substring(normPrefix.length).trim().toIntOrNull()
                if (tail != null && tail > maxSeq) maxSeq = tail
            }
        }
        return "$normPrefix${(maxSeq + 1).toString().padStart(3, '0')}"
    }

    fun computeAutoDuePmRows(
        machines: List<ConfigMasterRecord>,
        activities: List<ConfigMasterRecord>,
        allRecords: List<MachineDowntimeRecord>,
        frequencyFilter: String = "All Frequency"
    ): List<ComputedDuePmRow> {
        val pmRecords = allRecords.filter { effectiveRecordType(it) == "PM_PLAN" }
        val result = mutableListOf<ComputedDuePmRow>()
        val coveredKeys = mutableSetOf<String>()

        // 1. Existing DUE PM records stored in Firestore
        pmRecords.forEach { rec ->
            val stage = effectiveWorkflowStage(rec)
            val key = "${rec.machineName.trim().lowercase()}|${rec.activityName.trim().lowercase()}|${rec.frequency.trim().lowercase()}"
            if (stage in listOf("DUE", "PLANNED", "PLAN_REQUEST", "HANDOVER", "ACCEPTANCE")) {
                coveredKeys.add(key)
            }
            if (stage == "DUE") {
                val due = rec.dueDate.ifBlank { computeNextDueDate(rec.lastMaintenanceDate.ifBlank { rec.logDate }, rec.frequency) }
                val mc = machines.firstOrNull { it.name.equals(rec.machineName, ignoreCase = true) }
                result.add(
                    ComputedDuePmRow(
                        key = "rec_${rec.id}",
                        existingRecordId = rec.id,
                        existingLogNo = rec.logNo,
                        machineName = rec.machineName,
                        machineCode = mc?.code.orEmpty(),
                        activityName = rec.activityName,
                        frequency = rec.frequency.ifBlank { "Monthly" },
                        lastMaintenanceDate = rec.lastMaintenanceDate.ifBlank { rec.logDate },
                        dueDate = due,
                        scheduleDate = rec.scheduleDate,
                        workflowStage = "DUE",
                        assignedTo = rec.assignedTo,
                        remark = rec.remark,
                        isOverdue = isDateOverdue(due)
                    )
                )
            }
        }

        // 2. Auto-generated Due rows from PM-enabled Machineries x Active Preventive Activities
        val pmMachines = machines.filter { it.status != "INACTIVE" && it.flagA }
        val activeActs = activities.filter { it.status != "INACTIVE" }
        pmMachines.forEach { mc ->
            val installDate = extractInstallDateFromMachine(mc)
            activeActs.forEach { act ->
                parseFrequencies(act).forEach { freq ->
                    val key = "${mc.name.trim().lowercase()}|${act.name.trim().lowercase()}|${freq.trim().lowercase()}"
                    if (key !in coveredKeys) {
                        val lastCompleted = pmRecords
                            .filter {
                                effectiveWorkflowStage(it) == "COMPLETED" &&
                                    it.machineName.equals(mc.name, ignoreCase = true) &&
                                    it.activityName.equals(act.name, ignoreCase = true) &&
                                    it.frequency.equals(freq, ignoreCase = true)
                            }
                            .maxByOrNull { parseFlexibleDate(it.lastMaintenanceDate.ifBlank { it.logDate })?.time ?: 0L }
                        val lastDate = lastCompleted?.lastMaintenanceDate?.ifBlank { lastCompleted.logDate } ?: installDate
                        val dueDate = computeNextDueDate(lastDate, freq)
                        result.add(
                            ComputedDuePmRow(
                                key = "auto_$key",
                                existingRecordId = "",
                                existingLogNo = "",
                                machineName = mc.name,
                                machineCode = mc.code,
                                activityName = act.name,
                                frequency = freq,
                                lastMaintenanceDate = lastDate,
                                dueDate = dueDate,
                                scheduleDate = "",
                                workflowStage = "DUE",
                                assignedTo = "",
                                remark = "",
                                isOverdue = isDateOverdue(dueDate)
                            )
                        )
                    }
                }
            }
        }

        return result
            .filter { frequencyFilter == "All Frequency" || it.frequency.equals(frequencyFilter, ignoreCase = true) }
            .sortedWith(compareByDescending<ComputedDuePmRow> { it.isOverdue }.thenBy { it.machineName }.thenBy { it.activityName })
    }

    fun buildMachineReportSummaries(
        machines: List<ConfigMasterRecord>,
        activities: List<ConfigMasterRecord>,
        allRecords: List<MachineDowntimeRecord>
    ): List<MachineReportSummary> {
        val dueRows = computeAutoDuePmRows(machines, activities, allRecords)
        val breakdowns = allRecords.filter { effectiveRecordType(it) == "BREAKDOWN" }
        val completedPms = allRecords.filter {
            effectiveRecordType(it) == "PM_PLAN" && effectiveWorkflowStage(it) == "COMPLETED"
        }
        return machines.map { mc ->
            val mcBds = breakdowns.filter { it.machineName.equals(mc.name, ignoreCase = true) }
            val mcDue = dueRows.filter { it.machineName.equals(mc.name, ignoreCase = true) }
            val mcDonePm = completedPms.count { it.machineName.equals(mc.name, ignoreCase = true) }
            val nextDue = mcDue.minByOrNull { parseFlexibleDate(it.dueDate)?.time ?: Long.MAX_VALUE }?.dueDate ?: "-"
            MachineReportSummary(
                machineCode = mc.code.ifBlank { "-" },
                machineName = mc.name,
                processStage = mc.refCode.ifBlank { mc.category.ifBlank { "Shop Floor" } },
                pmRequired = mc.flagA,
                openBreakdowns = mcBds.count { it.status != "RESOLVED" },
                totalBreakdowns = mcBds.size,
                totalDowntimeMinutes = mcBds.sumOf { it.downtimeMinutes },
                completedPmCount = mcDonePm,
                duePmCount = mcDue.size,
                nextDueDate = nextDue
            )
        }.sortedByDescending { it.openBreakdowns * 10000 + it.totalDowntimeMinutes }
    }
}
