package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

data class ShiftScheduleInfo(
    val shiftName: String,
    val startTime: String,
    val endTime: String,
    val lunchStart: String,
    val lunchEnd: String,
    val shiftMinutes: Int,
    val lunchMinutes: Int,
    val productionMinutes: Int
)

data class AttendanceHoursResult(
    val valid: Boolean,
    val workedMinutes: Int = 0,
    val workedHours: Double = 0.0,
    val suggestedOtHours: Double = 0.0,
    val error: String? = null
)

data class AttendanceValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList()
)

data class BulkRosterRow(
    val empCode: String,
    val employeeName: String,
    val department: String,
    val assignedShift: String,
    val status: String = "PRESENT",
    val checkInTime: String,
    val checkOutTime: String,
    val overtimeHours: Double = 0.0,
    val machineName: String = "",
    val remark: String = "",
    val selected: Boolean = true,
    val alreadyLogged: Boolean = false
)

data class AuditKpiSummary(
    val total: Int,
    val creates: Int,
    val updates: Int,
    val deletesAndApprovals: Int
)

object OperationsLogEngine {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase(Locale.US)

    private fun buildStrictDate(year: Int, month: Int, day: Int): Long? {
        if (year !in 1970..2100 || month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(Locale.US).apply {
            isLenient = false
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return runCatching { cal.timeInMillis }.getOrNull()
    }

    fun normalizeErpDateToIso(raw: String?): String {
        val token = raw.orEmpty().trim().split(" ").firstOrNull().orEmpty()
        if (token.isBlank()) return ""
        val isoMatch = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})$").find(token)
        if (isoMatch != null) {
            val y = isoMatch.groupValues[1].toInt()
            val m = isoMatch.groupValues[2].toInt()
            val d = isoMatch.groupValues[3].toInt()
            if (buildStrictDate(y, m, d) != null) {
                return "%04d-%02d-%02d".format(Locale.US, y, m, d)
            }
        }
        val dmyMatch = Regex("^(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4})$").find(token)
        if (dmyMatch != null) {
            val d = dmyMatch.groupValues[1].toInt()
            val m = dmyMatch.groupValues[2].toInt()
            val y = dmyMatch.groupValues[3].toInt()
            if (buildStrictDate(y, m, d) != null) {
                return "%04d-%02d-%02d".format(Locale.US, y, m, d)
            }
        }
        return ""
    }

    fun normalizeErpDateToDmy(raw: String?): String {
        val iso = normalizeErpDateToIso(raw)
        if (iso.isBlank()) return ""
        return "${iso.substring(8, 10)}-${iso.substring(5, 7)}-${iso.substring(0, 4)}"
    }

    fun resolveShiftSchedule(
        shiftName: String,
        configMasters: List<ConfigMasterRecord>
    ): ShiftScheduleInfo {
        val cleanName = shiftName.trim()
        val matched = configMasters.firstOrNull {
            it.masterType.equals("SHIFT", ignoreCase = true) &&
                !it.status.equals("INACTIVE", ignoreCase = true) &&
                norm(it.name) == norm(cleanName)
        }
        if (matched != null) {
            val start = matched.entryType.trim().ifBlank { "08:00" }
            val end = matched.calcType.trim().ifBlank { "17:00" }
            val lunchStart = matched.calcOn.trim()
            val lunchEnd = matched.amountEffect.trim()
            val sMin = ShiftMath.parseTimeToMinutes(start)
            val eMin = ShiftMath.parseTimeToMinutes(end)
            val lsMin = if (lunchStart.isNotBlank()) ShiftMath.parseTimeToMinutes(lunchStart) else null
            val leMin = if (lunchEnd.isNotBlank()) ShiftMath.parseTimeToMinutes(lunchEnd) else null

            val shiftMinutes = when {
                matched.numericA > 0 -> matched.numericA.roundToInt()
                sMin != null && eMin != null -> ((eMin - sMin + 1440) % 1440).let { if (it == 0) 1440 else it }
                else -> 540
            }
            val lunchMinutes = when {
                matched.numericB > 0 -> matched.numericB.roundToInt()
                lsMin != null && leMin != null && lsMin != leMin -> (leMin - lsMin + 1440) % 1440
                else -> 0
            }
            val productionMinutes = if (matched.numericC > 0) {
                matched.numericC.roundToInt()
            } else {
                (shiftMinutes - lunchMinutes).coerceAtLeast(60)
            }
            return ShiftScheduleInfo(
                shiftName = matched.name,
                startTime = start,
                endTime = end,
                lunchStart = lunchStart,
                lunchEnd = lunchEnd,
                shiftMinutes = shiftMinutes,
                lunchMinutes = lunchMinutes,
                productionMinutes = productionMinutes
            )
        }

        val isNight = Regex("night|shift\\s*c|shift\\s*b", RegexOption.IGNORE_CASE).containsMatchIn(cleanName)
        val start = if (isNight) "20:00" else "08:00"
        val end = if (isNight) "08:00" else "17:00"
        val lunchStart = if (isNight) "01:00" else "13:00"
        val lunchEnd = if (isNight) "01:45" else "13:45"
        val shiftMinutes = if (isNight) 720 else 540
        val lunchMinutes = 45
        return ShiftScheduleInfo(
            shiftName = cleanName.ifBlank { "Day Shift" },
            startTime = start,
            endTime = end,
            lunchStart = lunchStart,
            lunchEnd = lunchEnd,
            shiftMinutes = shiftMinutes,
            lunchMinutes = lunchMinutes,
            productionMinutes = shiftMinutes - lunchMinutes
        )
    }

    private fun intervalContainsLunch(
        inMin: Int,
        workedMins: Int,
        lunchStartMin: Int,
        lunchDurMin: Int
    ): Boolean {
        if (lunchDurMin <= 0 || workedMins <= lunchDurMin + 60) return false
        val shiftedLunch = (lunchStartMin - inMin + 1440) % 1440
        return shiftedLunch > 0 && shiftedLunch + lunchDurMin <= workedMins
    }

    fun computeAttendanceHours(
        checkInTime: String,
        checkOutTime: String,
        shiftName: String,
        status: String,
        configMasters: List<ConfigMasterRecord>
    ): AttendanceHoursResult {
        val statusUpper = status.trim().uppercase(Locale.US)
        if (statusUpper == "ABSENT") {
            return AttendanceHoursResult(valid = true, workedMinutes = 0, workedHours = 0.0, suggestedOtHours = 0.0)
        }

        val inMin = ShiftMath.parseTimeToMinutes(checkInTime)
        val outMin = ShiftMath.parseTimeToMinutes(checkOutTime)
        if (inMin == null || outMin == null) {
            return AttendanceHoursResult(
                valid = false,
                error = "Enter valid 24-hour Check-In and Check-Out times (HH:mm)."
            )
        }
        if (inMin == outMin) {
            return AttendanceHoursResult(
                valid = false,
                error = "Check-Out time must differ from Check-In time for non-absent attendance."
            )
        }

        val grossMins = (outMin - inMin + 1440) % 1440
        val schedule = resolveShiftSchedule(shiftName, configMasters)
        val lsMin = if (schedule.lunchStart.isNotBlank()) ShiftMath.parseTimeToMinutes(schedule.lunchStart) else null
        val lunchDed = if (
            statusUpper != "HALF_DAY" &&
            lsMin != null &&
            schedule.lunchMinutes > 0 &&
            intervalContainsLunch(inMin, grossMins, lsMin, schedule.lunchMinutes)
        ) {
            schedule.lunchMinutes
        } else 0

        val netMins = (grossMins - lunchDed).coerceAtLeast(0)
        val workedHours = ((netMins / 60.0) * 100.0).roundToInt() / 100.0
        val suggestedOtHours = if (statusUpper != "HALF_DAY" && netMins > schedule.productionMinutes) {
            (((netMins - schedule.productionMinutes) / 60.0) * 100.0).roundToInt() / 100.0
        } else 0.0

        return AttendanceHoursResult(
            valid = true,
            workedMinutes = netMins,
            workedHours = workedHours,
            suggestedOtHours = suggestedOtHours
        )
    }

    fun validateShiftAttendance(
        record: ShiftAttendanceRecord,
        existingRecords: List<ShiftAttendanceRecord>,
        editingId: String? = null,
        configMasters: List<ConfigMasterRecord> = emptyList()
    ): AttendanceValidationResult {
        val errors = mutableListOf<String>()
        val empName = record.employeeName.trim()
        val empCode = record.empCode.trim()
        val dateIso = normalizeErpDateToIso(record.attendanceDate)
        val shift = record.shift.trim()
        val statusUpper = record.status.trim().uppercase(Locale.US)
        val ot = record.overtimeHours
        val editKey = (editingId ?: record.id).trim()

        if (empName.isBlank()) errors += "Employee name is required."
        if (dateIso.isBlank()) errors += "Valid Attendance Date is required (dd-MM-yyyy or yyyy-MM-dd)."
        if (shift.isBlank()) errors += "Shift is required."

        if (!ot.isFinite() || ot < 0.0) {
            errors += "Overtime hours cannot be negative."
        } else if (ot > 16.0) {
            errors += "Overtime hours cannot exceed 16 hours in a single shift."
        }

        if (statusUpper == "ABSENT") {
            if (ot > 0.0) {
                errors += "Absent employees cannot have Overtime hours."
            }
        } else {
            val hrs = computeAttendanceHours(
                checkInTime = record.checkInTime,
                checkOutTime = record.checkOutTime,
                shiftName = shift,
                status = statusUpper,
                configMasters = configMasters
            )
            if (!hrs.valid && !hrs.error.isNullOrBlank()) {
                errors += hrs.error
            }
        }

        if (empName.isNotBlank() && dateIso.isNotBlank() && shift.isNotBlank()) {
            val dup = existingRecords.firstOrNull { existing ->
                if (existing.id == editKey) return@firstOrNull false
                if (normalizeErpDateToIso(existing.attendanceDate) != dateIso) return@firstOrNull false
                if (norm(existing.shift) != norm(shift)) return@firstOrNull false
                val sameCode = empCode.isNotBlank() && existing.empCode.trim().isNotBlank() &&
                    norm(existing.empCode) == norm(empCode)
                val sameName = norm(existing.employeeName) == norm(empName)
                sameCode || sameName
            }
            if (dup != null) {
                val displayDate = normalizeErpDateToDmy(dateIso).ifBlank { dateIso }
                errors += "Attendance already logged for $empName on $displayDate ($shift). Edit the existing entry instead."
            }
        }

        return AttendanceValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun buildBulkRosterRows(
        attendanceDate: String,
        shiftName: String,
        departmentFilter: String = "ALL",
        employees: List<EmployeeRecord>,
        existingAttendance: List<ShiftAttendanceRecord>,
        configMasters: List<ConfigMasterRecord>
    ): List<BulkRosterRow> {
        val targetIso = normalizeErpDateToIso(attendanceDate)
        val schedule = resolveShiftSchedule(shiftName, configMasters)
        val deptKey = norm(departmentFilter)

        return employees
            .filter { it.active }
            .filter { deptKey.isBlank() || deptKey == "all" || norm(it.department) == deptKey }
            .sortedBy { it.name.lowercase(Locale.US) }
            .map { emp ->
                val alreadyLogged = existingAttendance.any { ex ->
                    if (normalizeErpDateToIso(ex.attendanceDate) != targetIso) return@any false
                    if (norm(ex.shift) != norm(shiftName)) return@any false
                    val sameCode = emp.empCode.isNotBlank() && ex.empCode.isNotBlank() &&
                        norm(emp.empCode) == norm(ex.empCode)
                    sameCode || norm(ex.employeeName) == norm(emp.name)
                }
                val empShift = emp.shift.trim()
                val matchesShift = empShift.isBlank() || norm(empShift) == norm(shiftName)
                BulkRosterRow(
                    empCode = emp.empCode,
                    employeeName = emp.name,
                    department = emp.department.ifBlank { "Production" },
                    assignedShift = empShift.ifBlank { shiftName },
                    status = "PRESENT",
                    checkInTime = schedule.startTime,
                    checkOutTime = schedule.endTime,
                    overtimeHours = 0.0,
                    machineName = "",
                    remark = "",
                    selected = !alreadyLogged && matchesShift,
                    alreadyLogged = alreadyLogged
                )
            }
    }

    fun filterBreakdownsOnly(records: List<MachineDowntimeRecord>): List<MachineDowntimeRecord> =
        records.filter { GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" }

    fun nextPayrollDocNo(
        prefix: String,
        monthKey: String,
        existingRecords: List<PayrollRecord>
    ): String {
        val head = "$prefix/$monthKey/"
        val maxSeq = existingRecords
            .filter { it.docNo.startsWith(head, ignoreCase = true) }
            .mapNotNull { it.docNo.substring(head.length).toIntOrNull() }
            .maxOrNull() ?: 0
        return "$head${(maxSeq + 1).toString().padStart(3, '0')}"
    }

    fun parseAuditLogTimestampMs(log: AuditLogRecord): Long {
        val raw = log.logTime.trim()
        if (raw.isNotBlank()) {
            val patterns = listOf(
                "dd-MM-yyyy HH:mm:ss",
                "dd-MM-yyyy HH:mm",
                "dd/MM/yyyy HH:mm:ss",
                "dd/MM/yyyy HH:mm",
                "dd-MM-yyyy hh:mm:ss a",
                "dd-MM-yyyy hh:mm a",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm",
                "dd-MM-yyyy",
                "yyyy-MM-dd"
            )
            for (pat in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pat, Locale.US).apply { isLenient = false }.parse(raw)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return log.createdAt?.toDate()?.time ?: 0L
    }

    fun sortAuditLogsNewestFirst(logs: List<AuditLogRecord>): List<AuditLogRecord> =
        logs.sortedByDescending { parseAuditLogTimestampMs(it) }

    fun filterAuditLogs(
        logs: List<AuditLogRecord>,
        query: String = "",
        moduleFilter: String = "ALL",
        actionFilter: String = "ALL",
        actorFilter: String = "ALL",
        fromDate: String = "",
        toDate: String = ""
    ): List<AuditLogRecord> {
        val q = norm(query)
        val modKey = norm(moduleFilter)
        val actKey = norm(actionFilter)
        val usrKey = norm(actorFilter)
        val fromIso = if (fromDate.isNotBlank()) normalizeErpDateToIso(fromDate) else ""
        val toIso = if (toDate.isNotBlank()) normalizeErpDateToIso(toDate) else ""

        return logs.filter { log ->
            if (modKey.isNotBlank() && modKey != "all" && norm(log.module) != modKey) return@filter false
            if (actKey.isNotBlank() && actKey != "all" && norm(log.action) != actKey) return@filter false
            if (usrKey.isNotBlank() && usrKey != "all") {
                val actorDisp = norm(log.actorName.ifBlank { log.actorEmail })
                if (actorDisp != usrKey && norm(log.actorEmail) != usrKey) return@filter false
            }
            if (fromIso.isNotBlank() || toIso.isNotBlank()) {
                val logIso = normalizeErpDateToIso(log.logTime)
                if (logIso.isBlank()) return@filter false
                if (fromIso.isNotBlank() && logIso < fromIso) return@filter false
                if (toIso.isNotBlank() && logIso > toIso) return@filter false
            }
            if (q.isNotBlank()) {
                val hay = "${log.logTime} ${log.actorName} ${log.actorEmail} ${log.module} ${log.action} ${log.docRef} ${log.summary}".lowercase(Locale.US)
                if (!hay.contains(q)) return@filter false
            }
            true
        }
    }

    fun computeAuditKpis(logs: List<AuditLogRecord>): AuditKpiSummary {
        var creates = 0
        var updates = 0
        var deletesAndApprovals = 0
        logs.forEach { log ->
            when (log.action.trim().uppercase(Locale.US)) {
                "CREATE" -> creates++
                "UPDATE", "SETTINGS" -> updates++
                "DELETE", "CANCEL", "APPROVE", "REJECT", "REOPEN", "PURGE" -> deletesAndApprovals++
            }
        }
        return AuditKpiSummary(
            total = logs.size,
            creates = creates,
            updates = updates,
            deletesAndApprovals = deletesAndApprovals
        )
    }
}
