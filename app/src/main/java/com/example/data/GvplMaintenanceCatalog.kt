package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class PmDueStatus {
    OVERDUE,
    DUE_TODAY,
    UPCOMING
}

data class MaintenanceSpareItem(
    val itemName: String = "",
    val itemCode: String = "",
    val qty: Double = 1.0,
    val uom: String = "NOS",
    val source: String = "STORE_ISSUE", // STORE_ISSUE | PURCHASE_INDENT | EXISTING
    val unitCost: Double = 0.0,
    val synced: Boolean = false,
    val syncedDocNo: String = ""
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
    val isOverdue: Boolean,
    val isDueToday: Boolean = false,
    val dueStatus: PmDueStatus = if (isOverdue) PmDueStatus.OVERDUE else PmDueStatus.UPCOMING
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

data class ParsedMaintenanceTimestamp(
    val epochMs: Long,
    val hasDate: Boolean
)

object GvplMaintenanceCatalog {

    val FREQUENCIES = listOf("Daily", "Weekly", "Monthly", "Quarterly", "Half Yearly", "Yearly")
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

    private val STRICT_DATE_FORMATS = listOf(
        DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    )

    private val STRICT_DATETIME_FORMATS = listOf(
        DateTimeFormatter.ofPattern("dd-MM-uuuu hh:mm:ss a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu hh:mm a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu h:mm:ss a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu h:mm a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm:ss", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    )

    private val STRICT_TIME_FORMATS = listOf(
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("HH:mm", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("hh:mm a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("h:mm:ss a", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("h:mm a", Locale.US).withResolverStyle(ResolverStyle.STRICT)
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
                    val unitCost = when {
                        o.has("unitCost") -> o.optDouble("unitCost", 0.0)
                        o.has("rate") -> o.optDouble("rate", 0.0)
                        else -> 0.0
                    }.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                    val syncedDocNo = o.optString("syncedDocNo", "").trim()
                    val synced = o.optBoolean("synced", false) || syncedDocNo.isNotBlank()
                    add(
                        MaintenanceSpareItem(
                            itemName = name,
                            itemCode = o.optString("itemCode", ""),
                            qty = o.optDouble("qty", 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0,
                            uom = o.optString("uom", "NOS").ifBlank { "NOS" },
                            source = o.optString("source", "STORE_ISSUE").ifBlank { "STORE_ISSUE" },
                            unitCost = unitCost,
                            synced = synced,
                            syncedDocNo = syncedDocNo
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializeSpares(items: List<MaintenanceSpareItem>): String {
        val clean = items.filter { it.itemName.isNotBlank() }
        if (clean.isEmpty()) return ""
        val arr = JSONArray()
        clean.forEach { sp ->
            arr.put(
                JSONObject().apply {
                    put("itemName", sp.itemName.trim())
                    put("itemCode", sp.itemCode.trim())
                    put("qty", sp.qty)
                    put("uom", sp.uom.trim().ifBlank { "NOS" })
                    put("source", sp.source.trim().ifBlank { "STORE_ISSUE" })
                    if (sp.unitCost > 0.0) put("unitCost", sp.unitCost)
                    if (sp.synced || sp.syncedDocNo.isNotBlank()) put("synced", true)
                    if (sp.syncedDocNo.isNotBlank()) put("syncedDocNo", sp.syncedDocNo.trim())
                }
            )
        }
        return arr.toString()
    }

    fun computeSparesTotalCost(
        spares: List<MaintenanceSpareItem>,
        items: List<ItemRecord>
    ): Double {
        var total = 0.0
        spares.forEach { sp ->
            if (sp.qty.isFinite() && sp.qty > 0.0) {
                val rate = if (sp.unitCost > 0.0) sp.unitCost else {
                    items.firstOrNull { it.itemName.equals(sp.itemName.trim(), ignoreCase = true) }?.price ?: 0.0
                }
                if (rate.isFinite() && rate > 0.0) {
                    total += sp.qty * rate
                }
            }
        }
        return (total * 100.0).roundToLong() / 100.0
    }

    fun todayDmy(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    fun nowTimestampDisplay(): String =
        SimpleDateFormat("dd-MM-yyyy hh:mm:ss a", Locale.US).format(Date())

    fun parseStrictLocalDate(raw: String?): LocalDate? {
        val cleaned = raw.orEmpty().trim().substringBefore(" ")
        if (cleaned.isBlank()) return null
        for (fmt in STRICT_DATE_FORMATS) {
            val parsed = runCatching { LocalDate.parse(cleaned, fmt) }.getOrNull()
            if (parsed != null && parsed.year in 1970..2100) return parsed
        }
        return null
    }

    fun parseFlexibleDate(raw: String?): Date? {
        val ld = parseStrictLocalDate(raw) ?: return null
        return Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant())
    }

    fun parseMaintenanceDateTime(raw: String?): ParsedMaintenanceTimestamp? {
        val trimmed = raw.orEmpty().trim()
        if (trimmed.isBlank()) return null
        val normAp = trimmed.replace(Regex("""\b(am|pm)\b""", RegexOption.IGNORE_CASE)) {
            it.value.uppercase(Locale.US)
        }
        for (fmt in STRICT_DATETIME_FORMATS) {
            val dt = runCatching { LocalDateTime.parse(normAp, fmt) }.getOrNull()
            if (dt != null && dt.year in 1970..2100) {
                val ms = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                return ParsedMaintenanceTimestamp(ms, hasDate = true)
            }
        }
        for (fmt in STRICT_TIME_FORMATS) {
            val tm = runCatching { LocalTime.parse(normAp, fmt) }.getOrNull()
            if (tm != null) {
                val ms = (tm.toSecondOfDay() * 1000L)
                return ParsedMaintenanceTimestamp(ms, hasDate = false)
            }
        }
        return null
    }

    fun parseFlexibleDateTime(raw: String?): Date? {
        val parsed = parseMaintenanceDateTime(raw) ?: return null
        return Date(parsed.epochMs)
    }

    fun computeSignedDowntimeMinutes(startTime: String, endTime: String): Int? {
        val s = parseMaintenanceDateTime(startTime) ?: return null
        val e = parseMaintenanceDateTime(endTime) ?: return null
        if (s.hasDate != e.hasDate) return null
        return ((e.epochMs - s.epochMs) / 60000.0).roundToInt()
    }

    fun computeDowntimeMinutes(startTime: String, endTime: String): Int {
        val signed = computeSignedDowntimeMinutes(startTime, endTime) ?: return 0
        return signed.coerceAtLeast(0)
    }

    fun computeNextDueDate(lastDateStr: String, frequency: String): String {
        val base = parseStrictLocalDate(lastDateStr) ?: LocalDate.now()
        val next = when (frequency.trim().lowercase()) {
            "daily" -> base.plusDays(1)
            "weekly" -> base.plusDays(7)
            "monthly" -> base.plusMonths(1)
            "quarterly" -> base.plusMonths(3)
            "half yearly", "half-yearly" -> base.plusMonths(6)
            "yearly", "annual" -> base.plusYears(1)
            else -> base.plusMonths(1)
        }
        return next.format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US))
    }

    fun getPmDueStatus(dueDateStr: String, today: LocalDate = LocalDate.now()): PmDueStatus {
        val due = parseStrictLocalDate(dueDateStr) ?: return PmDueStatus.UPCOMING
        return when {
            due.isBefore(today) -> PmDueStatus.OVERDUE
            due.isEqual(today) -> PmDueStatus.DUE_TODAY
            else -> PmDueStatus.UPCOMING
        }
    }

    fun isDateOverdue(dueDateStr: String, today: LocalDate = LocalDate.now()): Boolean =
        getPmDueStatus(dueDateStr, today) == PmDueStatus.OVERDUE

    fun isDateDueToday(dueDateStr: String, today: LocalDate = LocalDate.now()): Boolean =
        getPmDueStatus(dueDateStr, today) == PmDueStatus.DUE_TODAY

    fun extractInstallDateFromMachine(machine: ConfigMasterRecord): String {
        val regex = Regex("""\b(\d{2}-\d{2}-\d{4}|\d{4}-\d{2}-\d{2})\b""")
        val found = regex.find(machine.details)?.value
        if (!found.isNullOrBlank()) {
            val d = parseStrictLocalDate(found)
            if (d != null) return d.format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US))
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
        frequencyFilter: String = "All Frequency",
        today: LocalDate = LocalDate.now()
    ): List<ComputedDuePmRow> {
        val pmRecords = allRecords.filter { effectiveRecordType(it) == "PM_PLAN" }
        val result = mutableListOf<ComputedDuePmRow>()
        val coveredKeys = mutableSetOf<String>()

        pmRecords.forEach { rec ->
            val stage = effectiveWorkflowStage(rec)
            val key = "${rec.machineName.trim().lowercase()}|${rec.activityName.trim().lowercase()}|${rec.frequency.trim().lowercase()}"
            if (stage in listOf("DUE", "PLANNED", "PLAN_REQUEST", "HANDOVER", "ACCEPTANCE")) {
                coveredKeys.add(key)
            }
            if (stage == "DUE") {
                val due = rec.dueDate.ifBlank { computeNextDueDate(rec.lastMaintenanceDate.ifBlank { rec.logDate }, rec.frequency) }
                val mc = machines.firstOrNull { it.name.equals(rec.machineName, ignoreCase = true) }
                val dueStatus = getPmDueStatus(due, today)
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
                        isOverdue = dueStatus == PmDueStatus.OVERDUE,
                        isDueToday = dueStatus == PmDueStatus.DUE_TODAY,
                        dueStatus = dueStatus
                    )
                )
            }
        }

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
                        val dueStatus = getPmDueStatus(dueDate, today)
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
                                isOverdue = dueStatus == PmDueStatus.OVERDUE,
                                isDueToday = dueStatus == PmDueStatus.DUE_TODAY,
                                dueStatus = dueStatus
                            )
                        )
                    }
                }
            }
        }

        fun statusRank(s: PmDueStatus) = when (s) {
            PmDueStatus.OVERDUE -> 2
            PmDueStatus.DUE_TODAY -> 1
            PmDueStatus.UPCOMING -> 0
        }

        return result
            .filter { frequencyFilter == "All Frequency" || it.frequency.equals(frequencyFilter, ignoreCase = true) }
            .sortedWith(
                compareByDescending<ComputedDuePmRow> { statusRank(it.dueStatus) }
                    .thenBy { it.machineName }
                    .thenBy { it.activityName }
            )
    }

    fun buildMachineReportSummaries(
        machines: List<ConfigMasterRecord>,
        activities: List<ConfigMasterRecord>,
        allRecords: List<MachineDowntimeRecord>,
        dateFrom: String = "",
        dateTo: String = ""
    ): List<MachineReportSummary> {
        val fromMs = parseFlexibleDate(dateFrom)?.time
        val toMs = parseFlexibleDate(dateTo)?.time?.let { it + 86_399_999L }
        fun inWin(raw: String?): Boolean {
            if (fromMs == null && toMs == null) return true
            val dt = parseFlexibleDate(raw) ?: return false
            val t = dt.time
            if (fromMs != null && t < fromMs) return false
            if (toMs != null && t > toMs) return false
            return true
        }
        val dueRows = computeAutoDuePmRows(machines, activities, allRecords)
        val breakdowns = allRecords.filter { effectiveRecordType(it) == "BREAKDOWN" && inWin(it.logDate) }
        val completedPms = allRecords.filter {
            effectiveRecordType(it) == "PM_PLAN" &&
                effectiveWorkflowStage(it) == "COMPLETED" &&
                inWin(it.lastMaintenanceDate.ifBlank { it.scheduleDate.ifBlank { it.logDate } })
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

    fun extractGaugeCodeFromPlan(plan: MachineDowntimeRecord): String {
        val explicit = plan.linkedGaugeCode.trim()
        if (explicit.isNotBlank()) return explicit
        val act = plan.activityName.trim()
        if (act.startsWith("Gauge Calibration:", ignoreCase = true)) {
            return act.substringAfter(":").trim()
        }
        return ""
    }

    fun findMatchingOpenGaugePlan(
        records: List<MachineDowntimeRecord>,
        gaugeCode: String
    ): MachineDowntimeRecord? {
        val cleanCode = gaugeCode.trim()
        if (cleanCode.isBlank()) return null
        return records.firstOrNull { m ->
            effectiveRecordType(m) == "PM_PLAN" &&
                effectiveWorkflowStage(m) != "COMPLETED" &&
                m.status != "RESOLVED" &&
                extractGaugeCodeFromPlan(m).equals(cleanCode, ignoreCase = true)
        }
    }
}
