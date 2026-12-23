package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AuditLogRecord
import com.example.data.BulkRosterRow
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.GvplMaintenanceCatalog
import com.example.data.MachineDowntimeRecord
import com.example.data.MaintenanceValidation
import com.example.data.OperationsLogEngine
import com.example.data.PrcRecord
import com.example.data.ShiftAttendanceRecord
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.KeyValueLine
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

@Composable
internal fun ShiftAttendanceFormDialog(
    initial: ShiftAttendanceRecord?,
    todayStr: String,
    defaultDepartment: String,
    defaultShift: String,
    employees: List<EmployeeRecord>,
    allShiftAttendance: List<ShiftAttendanceRecord>,
    configMasters: List<ConfigMasterRecord>,
    employeeOptions: List<SearchableOption>,
    departmentOptions: List<SearchableOption>,
    shiftOptions: List<SearchableOption>,
    machineOptions: List<SearchableOption>,
    onNavigateMaster: (label: String, dest: ErpDestination, sub: String) -> Unit,
    onSave: (ShiftAttendanceRecord, onSuccess: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val initialShift = initial?.shift?.ifBlank { defaultShift } ?: defaultShift
    val initialSched = remember(initialShift, configMasters) {
        OperationsLogEngine.resolveShiftSchedule(initialShift, configMasters)
    }

    var attDate by remember(initial?.id) {
        mutableStateOf(
            initial?.attendanceDate?.let { OperationsLogEngine.normalizeErpDateToDmy(it).ifBlank { it } }
                ?: todayStr
        )
    }
    var empCode by remember(initial?.id) { mutableStateOf(initial?.empCode ?: "") }
    var empName by remember(initial?.id) { mutableStateOf(initial?.employeeName ?: "") }
    var dept by remember(initial?.id) { mutableStateOf(initial?.department?.ifBlank { defaultDepartment } ?: defaultDepartment) }
    var shift by remember(initial?.id) { mutableStateOf(initialShift) }
    var checkIn by remember(initial?.id) {
        mutableStateOf(initial?.checkInTime?.ifBlank { initialSched.startTime } ?: initialSched.startTime)
    }
    var checkOut by remember(initial?.id) {
        mutableStateOf(initial?.checkOutTime?.ifBlank { initialSched.endTime } ?: initialSched.endTime)
    }
    var otHours by remember(initial?.id) { mutableStateOf((initial?.overtimeHours ?: 0.0).toString()) }
    var machine by remember(initial?.id) { mutableStateOf(initial?.machineName ?: "") }
    var status by remember(initial?.id) { mutableStateOf(initial?.status?.ifBlank { "PRESENT" } ?: "PRESENT") }
    var remark by remember(initial?.id) { mutableStateOf(initial?.remark ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val hoursPreview = remember(checkIn, checkOut, shift, status, configMasters) {
        OperationsLogEngine.computeAttendanceHours(
            checkInTime = checkIn,
            checkOutTime = checkOut,
            shiftName = shift,
            status = status,
            configMasters = configMasters
        )
    }
    val activeSchedule = remember(shift, configMasters) {
        OperationsLogEngine.resolveShiftSchedule(shift, configMasters)
    }

    fun recalcSuggestedOt(nextIn: String, nextOut: String, nextShift: String, nextStatus: String) {
        if (nextStatus == "ABSENT") {
            otHours = "0"
            return
        }
        val calc = OperationsLogEngine.computeAttendanceHours(nextIn, nextOut, nextShift, nextStatus, configMasters)
        if (calc.valid) {
            otHours = String.format(Locale.US, "%.2f", calc.suggestedOtHours).trimEnd('0').trimEnd('.').ifBlank { "0" }
        }
    }

    ErpFormDialog(
        title = if (initial == null) "Mark Shift Attendance" else "Edit Attendance — ${initial.employeeName}",
        confirmLabel = if (initial == null) "Save Attendance" else "Update Attendance",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            val normDate = OperationsLogEngine.normalizeErpDateToDmy(attDate).ifBlank { attDate.trim() }
            val otVal = if (status == "ABSENT") 0.0 else (otHours.toDoubleOrNull() ?: 0.0)
            val candidate = ShiftAttendanceRecord(
                id = initial?.id.orEmpty(),
                attendanceDate = normDate,
                empCode = empCode.trim().ifBlank { "EMP" },
                employeeName = empName.trim(),
                department = dept.trim().ifBlank { defaultDepartment },
                shift = shift.trim(),
                checkInTime = if (status == "ABSENT") "" else checkIn.trim(),
                checkOutTime = if (status == "ABSENT") "" else checkOut.trim(),
                overtimeHours = otVal,
                machineName = machine.trim(),
                status = status,
                remark = remark.trim()
            )
            val check = OperationsLogEngine.validateShiftAttendance(
                record = candidate,
                existingRecords = allShiftAttendance,
                editingId = initial?.id,
                configMasters = configMasters
            )
            if (!check.valid) {
                errorMsg = check.errors.firstOrNull() ?: "Invalid attendance entry."
                return@ErpFormDialog
            }
            errorMsg = null
            onSave(candidate, onDismiss)
        }
    ) {
        InlineValidationBanner(errorMsg)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = attDate,
                onValueChange = { attDate = it },
                label = "Date (dd-MM-yyyy) *",
                placeholder = "dd-MM-yyyy",
                modifier = Modifier.weight(1f).testTag("attendance_date_input")
            )
            ErpTextField(
                value = empCode,
                onValueChange = { empCode = it },
                label = "Emp Code",
                modifier = Modifier.weight(0.85f).testTag("attendance_code_input")
            )
        }
        ErpSearchableDropdownField(
            label = "Employee Name *",
            selectedValue = empName,
            options = employeeOptions,
            onSelect = { chosen ->
                empName = chosen
                employees.firstOrNull { it.name.equals(chosen, ignoreCase = true) }?.let { emp ->
                    if (emp.empCode.isNotBlank()) empCode = emp.empCode
                    if (emp.department.isNotBlank()) dept = emp.department
                    if (emp.shift.isNotBlank()) {
                        shift = emp.shift
                        if (initial == null && status != "ABSENT") {
                            val sched = OperationsLogEngine.resolveShiftSchedule(emp.shift, configMasters)
                            checkIn = sched.startTime
                            checkOut = sched.endTime
                            recalcSuggestedOt(sched.startTime, sched.endTime, emp.shift, status)
                        }
                    }
                }
            },
            placeholder = "Search employee...",
            allowCustom = true,
            addNewLabel = "Add Employee",
            onAddNew = { onNavigateMaster("User Master", ErpDestination.USER_MASTER, "USER_MASTER") },
            testTag = "attendance_emp_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Department",
                selectedValue = dept,
                options = departmentOptions,
                onSelect = { dept = it },
                placeholder = "Search dept...",
                allowCustom = true,
                addNewLabel = "Add Department",
                onAddNew = { onNavigateMaster("Department Master", ErpDestination.CONFIGURATION, "DEPARTMENT") },
                modifier = Modifier.weight(1f),
                testTag = "attendance_dept_picker"
            )
            ErpSearchableDropdownField(
                label = "Shift *",
                selectedValue = shift,
                options = shiftOptions,
                onSelect = { chosenShift ->
                    shift = chosenShift
                    if (status != "ABSENT") {
                        val sched = OperationsLogEngine.resolveShiftSchedule(chosenShift, configMasters)
                        checkIn = sched.startTime
                        checkOut = sched.endTime
                        recalcSuggestedOt(sched.startTime, sched.endTime, chosenShift, status)
                    }
                },
                placeholder = "Search shift...",
                allowCustom = true,
                addNewLabel = "Add Shift",
                onAddNew = { onNavigateMaster("Shift Master", ErpDestination.CONFIGURATION, "SHIFT") },
                modifier = Modifier.weight(1f),
                testTag = "attendance_shift_picker"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = checkIn,
                onValueChange = {
                    checkIn = it
                    recalcSuggestedOt(it, checkOut, shift, status)
                },
                label = "Check-In (HH:mm)",
                placeholder = "08:00",
                enabled = status != "ABSENT",
                modifier = Modifier.weight(1f).testTag("attendance_checkin_input")
            )
            ErpTextField(
                value = checkOut,
                onValueChange = {
                    checkOut = it
                    recalcSuggestedOt(checkIn, it, shift, status)
                },
                label = "Check-Out (HH:mm)",
                placeholder = "17:00",
                enabled = status != "ABSENT",
                modifier = Modifier.weight(1f).testTag("attendance_checkout_input")
            )
            ErpTextField(
                value = otHours,
                onValueChange = { otHours = it },
                label = "OT Hrs",
                keyboardType = KeyboardType.Decimal,
                enabled = status != "ABSENT",
                modifier = Modifier.weight(0.8f).testTag("attendance_ot_input")
            )
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Shift Rule: ${activeSchedule.shiftName} (${activeSchedule.startTime} - ${activeSchedule.endTime}, Lunch ${activeSchedule.lunchMinutes}m)",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textSecondary
                )
                Text(
                    text = when {
                        status == "ABSENT" -> "Absent — 0.00 worked hrs, 0.00 OT"
                        hoursPreview.valid -> "Net Worked: ${String.format(Locale.US, "%.2f", hoursPreview.workedHours)}h | Auto OT: ${String.format(Locale.US, "%.2f", hoursPreview.suggestedOtHours)}h"
                        else -> hoursPreview.error.orEmpty()
                    },
                    style = MonoCodeStyle,
                    color = if (hoursPreview.valid || status == "ABSENT") t.accentPrimary else t.dangerInk
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Assigned Machine",
                selectedValue = machine,
                options = machineOptions,
                onSelect = { machine = it },
                placeholder = "Search machine...",
                allowCustom = true,
                addNewLabel = "Add Machine",
                onAddNew = { onNavigateMaster("Machine Master", ErpDestination.CONFIGURATION, "MACHINE") },
                modifier = Modifier.weight(1f),
                testTag = "attendance_machine_picker"
            )
            ErpDropdownField(
                label = "Status",
                selectedValue = status,
                options = listOf("PRESENT", "OVERTIME", "LATE", "HALF_DAY", "ABSENT"),
                onSelect = { nextSt ->
                    status = nextSt
                    recalcSuggestedOt(checkIn, checkOut, shift, nextSt)
                },
                modifier = Modifier.weight(1f)
            )
        }
        ErpTextField(value = remark, onValueChange = { remark = it }, label = "Remark")
    }
}

@Composable
internal fun BulkShiftRosterDialog(
    todayStr: String,
    shiftNames: List<String>,
    departmentNames: List<String>,
    employees: List<EmployeeRecord>,
    allShiftAttendance: List<ShiftAttendanceRecord>,
    configMasters: List<ConfigMasterRecord>,
    onSaveBatch: (List<ShiftAttendanceRecord>, onSuccess: (Int) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var rosterDate by remember { mutableStateOf(todayStr) }
    var rosterShift by remember { mutableStateOf(shiftNames.firstOrNull() ?: "Day Shift") }
    var rosterDept by remember { mutableStateOf("ALL") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var rows by remember {
        mutableStateOf(
            OperationsLogEngine.buildBulkRosterRows(
                attendanceDate = todayStr,
                shiftName = shiftNames.firstOrNull() ?: "Day Shift",
                departmentFilter = "ALL",
                employees = employees,
                existingAttendance = allShiftAttendance,
                configMasters = configMasters
            )
        )
    }

    fun rebuildRows(nextDate: String, nextShift: String, nextDept: String) {
        rows = OperationsLogEngine.buildBulkRosterRows(
            attendanceDate = nextDate,
            shiftName = nextShift,
            departmentFilter = nextDept,
            employees = employees,
            existingAttendance = allShiftAttendance,
            configMasters = configMasters
        )
    }

    val selectedCount = rows.count { it.selected && !it.alreadyLogged }

    ErpFormDialog(
        title = "Bulk Daily Shift Roster",
        confirmLabel = "Save Selected ($selectedCount)",
        onDismiss = onDismiss,
        confirmEnabled = selectedCount > 0,
        onConfirm = {
            val chosen = rows.filter { it.selected && !it.alreadyLogged }
            if (chosen.isEmpty()) {
                errorMsg = "Select at least one employee who has not been logged yet."
                return@ErpFormDialog
            }
            val normDate = OperationsLogEngine.normalizeErpDateToDmy(rosterDate).ifBlank { rosterDate.trim() }
            if (OperationsLogEngine.normalizeErpDateToIso(normDate).isBlank()) {
                errorMsg = "Enter a valid Attendance Date (dd-MM-yyyy)."
                return@ErpFormDialog
            }
            val batch = chosen.map { r ->
                ShiftAttendanceRecord(
                    attendanceDate = normDate,
                    empCode = r.empCode.ifBlank { "EMP" },
                    employeeName = r.employeeName,
                    department = r.department.ifBlank { "Production" },
                    shift = rosterShift,
                    checkInTime = if (r.status == "ABSENT") "" else r.checkInTime,
                    checkOutTime = if (r.status == "ABSENT") "" else r.checkOutTime,
                    overtimeHours = if (r.status == "ABSENT") 0.0 else r.overtimeHours,
                    machineName = r.machineName,
                    status = r.status,
                    remark = r.remark.ifBlank { "Bulk Shift Roster" }
                )
            }
            errorMsg = null
            onSaveBatch(batch) { onDismiss() }
        }
    ) {
        InlineValidationBanner(errorMsg)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = rosterDate,
                onValueChange = {
                    rosterDate = it
                    rebuildRows(it, rosterShift, rosterDept)
                },
                label = "Date (dd-MM-yyyy)",
                modifier = Modifier.weight(1f).testTag("roster_date_input")
            )
            ErpDropdownField(
                label = "Shift",
                selectedValue = rosterShift,
                options = shiftNames.ifEmpty { listOf("Day Shift", "Night Shift", "General Shift") },
                onSelect = {
                    rosterShift = it
                    rebuildRows(rosterDate, it, rosterDept)
                },
                modifier = Modifier.weight(1f)
            )
        }
        ErpDropdownField(
            label = "Department Filter",
            selectedValue = rosterDept,
            options = listOf("ALL") + departmentNames,
            onSelect = {
                rosterDept = it
                rebuildRows(rosterDate, rosterShift, it)
            }
        )
        if (rows.isEmpty()) {
            Text(
                text = "No active employees match the selected department.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { idx, row ->
                    RosterEmployeeRow(
                        row = row,
                        shiftName = rosterShift,
                        configMasters = configMasters,
                        onUpdate = { updated ->
                            rows = rows.toMutableList().apply { set(idx, updated) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RosterEmployeeRow(
    row: BulkRosterRow,
    shiftName: String,
    configMasters: List<ConfigMasterRecord>,
    onUpdate: (BulkRosterRow) -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (row.alreadyLogged) t.headerSurface else t.cardSurface,
        border = BorderStroke(1.dp, t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(
                    checked = row.selected,
                    enabled = !row.alreadyLogged,
                    onCheckedChange = { onUpdate(row.copy(selected = it)) },
                    modifier = Modifier.testTag("roster_check_${row.empCode.ifBlank { row.employeeName }}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.employeeName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (row.alreadyLogged) t.textMeta else t.textPrimary
                    )
                    Text(
                        text = "${row.empCode.ifBlank { "EMP" }} | ${row.department}${if (row.alreadyLogged) " | ALREADY LOGGED" else ""}",
                        style = MonoCodeStyle,
                        color = t.textSecondary
                    )
                }
            }
            if (!row.alreadyLogged && row.selected) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ErpDropdownField(
                        label = "Status",
                        selectedValue = row.status,
                        options = listOf("PRESENT", "LATE", "HALF_DAY", "ABSENT", "OVERTIME"),
                        onSelect = { nextSt ->
                            val calc = OperationsLogEngine.computeAttendanceHours(
                                row.checkInTime, row.checkOutTime, shiftName, nextSt, configMasters
                            )
                            onUpdate(
                                row.copy(
                                    status = nextSt,
                                    overtimeHours = if (nextSt == "ABSENT") 0.0 else if (calc.valid) calc.suggestedOtHours else row.overtimeHours
                                )
                            )
                        },
                        modifier = Modifier.weight(1.1f)
                    )
                    ErpTextField(
                        value = row.checkInTime,
                        onValueChange = { v ->
                            val calc = OperationsLogEngine.computeAttendanceHours(
                                v, row.checkOutTime, shiftName, row.status, configMasters
                            )
                            onUpdate(row.copy(checkInTime = v, overtimeHours = if (calc.valid) calc.suggestedOtHours else row.overtimeHours))
                        },
                        label = "In",
                        enabled = row.status != "ABSENT",
                        modifier = Modifier.weight(0.75f)
                    )
                    ErpTextField(
                        value = row.checkOutTime,
                        onValueChange = { v ->
                            val calc = OperationsLogEngine.computeAttendanceHours(
                                row.checkInTime, v, shiftName, row.status, configMasters
                            )
                            onUpdate(row.copy(checkOutTime = v, overtimeHours = if (calc.valid) calc.suggestedOtHours else row.overtimeHours))
                        },
                        label = "Out",
                        enabled = row.status != "ABSENT",
                        modifier = Modifier.weight(0.75f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MachineBreakdownFormDialog(
    initial: MachineDowntimeRecord?,
    forceResolve: Boolean,
    todayStr: String,
    fyShort: String,
    reportedByName: String,
    allMachineDowntime: List<MachineDowntimeRecord>,
    prcs: List<PrcRecord>,
    machineOptions: List<SearchableOption>,
    departmentOptions: List<SearchableOption>,
    idleReasonOptions: List<SearchableOption>,
    onNavigateMaster: (label: String, dest: ErpDestination, sub: String) -> Unit,
    onSave: (MachineDowntimeRecord, onSuccess: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val nextLogNo = remember(fyShort, allMachineDowntime, initial?.id) {
        initial?.logNo?.ifBlank { null } ?: GvplMaintenanceCatalog.nextMaintenanceDocNo("BD", fyShort, allMachineDowntime)
    }

    var logNo by remember(nextLogNo) { mutableStateOf(nextLogNo) }
    var logDate by remember(initial?.id) {
        mutableStateOf(
            initial?.logDate?.let { OperationsLogEngine.normalizeErpDateToDmy(it).ifBlank { it } }
                ?: todayStr
        )
    }
    var machine by remember(initial?.id) { mutableStateOf(initial?.machineName ?: "") }
    var dept by remember(initial?.id) { mutableStateOf(initial?.department?.ifBlank { "Machining" } ?: "Machining") }
    var category by remember(initial?.id) { mutableStateOf(initial?.category?.ifBlank { "MECHANICAL" } ?: "MECHANICAL") }
    var prcNo by remember(initial?.id) { mutableStateOf(initial?.prcNo ?: "") }
    var idleReason by remember(initial?.id) { mutableStateOf(initial?.idleReason?.ifBlank { initial.rootCause } ?: "") }
    var startTime by remember(initial?.id) { mutableStateOf(initial?.startTime?.ifBlank { "09:00" } ?: "09:00") }
    var endTime by remember(initial?.id) { mutableStateOf(initial?.endTime?.ifBlank { "09:30" } ?: "09:30") }
    var mins by remember(initial?.id) { mutableStateOf((initial?.downtimeMinutes ?: 30).toString()) }
    var rootCause by remember(initial?.id) { mutableStateOf(initial?.rootCause?.ifBlank { initial.idleReason } ?: "") }
    var actionTaken by remember(initial?.id, forceResolve) {
        mutableStateOf(
            if (forceResolve) initial?.actionTaken?.ifBlank { "Maintenance completed & machine verified" }
                ?: "Maintenance completed & machine verified"
            else initial?.actionTaken ?: ""
        )
    }
    var status by remember(initial?.id, forceResolve) {
        mutableStateOf(if (forceResolve) "RESOLVED" else initial?.status?.ifBlank { "OPEN" } ?: "OPEN")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val prcOptions = remember(prcs) {
        prcs.filter { !it.status.equals("CANCELLED", true) }.map { p ->
            SearchableOption(value = p.prcNo, label = "${p.prcNo} — ${p.productName}", sublabel = p.status)
        }
    }

    ErpFormDialog(
        title = when {
            forceResolve && initial != null -> "Resolve Breakdown — ${initial.logNo}"
            initial != null -> "Edit Breakdown — ${initial.logNo}"
            else -> "Log Machine Breakdown"
        },
        confirmLabel = when {
            forceResolve -> "Mark Resolved"
            initial != null -> "Update Breakdown"
            else -> "Save Breakdown"
        },
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            val normDate = OperationsLogEngine.normalizeErpDateToDmy(logDate).ifBlank { logDate.trim() }
            val resolvedDocNo = logNo.trim().ifBlank { nextLogNo }
            val parsedMins = mins.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val effectiveIdle = idleReason.trim().ifBlank { rootCause.trim() }
            val effectiveCause = rootCause.trim().ifBlank { idleReason.trim() }

            val candidate = (initial ?: MachineDowntimeRecord()).copy(
                recordType = "BREAKDOWN",
                logNo = resolvedDocNo,
                logDate = normDate,
                machineName = machine.trim(),
                department = dept.trim().ifBlank { "Machining" },
                category = category,
                prcNo = prcNo.trim(),
                startTime = startTime.trim(),
                endTime = endTime.trim(),
                downtimeMinutes = parsedMins,
                reportedBy = initial?.reportedBy?.ifBlank { reportedByName } ?: reportedByName,
                rootCause = effectiveCause,
                idleReason = effectiveIdle,
                actionTaken = actionTaken.trim(),
                status = status
            )
            val bdCheck = MaintenanceValidation.validateBreakdownSave(
                record = candidate,
                existingRecords = allMachineDowntime,
                editingId = initial?.id.orEmpty()
            )
            if (!bdCheck.valid) {
                errorMsg = bdCheck.errors.firstOrNull() ?: "Invalid breakdown entry."
                return@ErpFormDialog
            }
            if (status == "RESOLVED" && actionTaken.isBlank()) {
                errorMsg = "Corrective Action Taken is required when resolving a breakdown."
                return@ErpFormDialog
            }
            errorMsg = null
            onSave(candidate, onDismiss)
        }
    ) {
        InlineValidationBanner(errorMsg)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = logNo,
                onValueChange = { logNo = it },
                label = "Breakdown No.",
                enabled = initial == null,
                modifier = Modifier.weight(0.95f)
            )
            ErpTextField(
                value = logDate,
                onValueChange = { logDate = it },
                label = "Date (dd-MM-yyyy) *",
                modifier = Modifier.weight(1.05f)
            )
        }
        ErpSearchableDropdownField(
            label = "Machine Name *",
            selectedValue = machine,
            options = machineOptions,
            onSelect = { machine = it },
            placeholder = "Search machine...",
            allowCustom = true,
            addNewLabel = "Add Machine",
            onAddNew = { onNavigateMaster("Machine Master", ErpDestination.CONFIGURATION, "MACHINE") },
            testTag = "downtime_machine_picker"
        )
        ErpSearchableDropdownField(
            label = "Department",
            selectedValue = dept,
            options = departmentOptions,
            onSelect = { dept = it },
            placeholder = "Search dept...",
            allowCustom = true,
            addNewLabel = "Add Department",
            onAddNew = { onNavigateMaster("Department Master", ErpDestination.CONFIGURATION, "DEPARTMENT") },
            testTag = "downtime_dept_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Category",
                selectedValue = category,
                options = GvplMaintenanceCatalog.BREAKDOWN_CATEGORIES,
                onSelect = { category = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Status",
                selectedValue = status,
                options = listOf("OPEN", "IN_REPAIR", "RESOLVED"),
                onSelect = { status = it },
                modifier = Modifier.weight(1f)
            )
        }
        ErpSearchableDropdownField(
            label = "PRC No. (Optional)",
            selectedValue = prcNo,
            options = prcOptions,
            onSelect = { prcNo = it },
            placeholder = "Link active PRC...",
            allowCustom = true,
            testTag = "downtime_prc_picker"
        )
        ErpSearchableDropdownField(
            label = "Idle / Breakdown Reason",
            selectedValue = idleReason,
            options = idleReasonOptions,
            onSelect = { chosen ->
                idleReason = chosen
                if (rootCause.isBlank()) rootCause = chosen
            },
            placeholder = "Select reason...",
            allowCustom = true,
            testTag = "downtime_reason_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = startTime,
                onValueChange = { v ->
                    startTime = v
                    val autoMin = GvplMaintenanceCatalog.computeDowntimeMinutes(v, endTime)
                    if (autoMin > 0) mins = autoMin.toString()
                },
                label = "Start Time *",
                placeholder = "09:00",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = endTime,
                onValueChange = { v ->
                    endTime = v
                    val autoMin = GvplMaintenanceCatalog.computeDowntimeMinutes(startTime, v)
                    if (autoMin > 0) mins = autoMin.toString()
                },
                label = "End Time",
                placeholder = "09:30",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = mins,
                onValueChange = { mins = it },
                label = "Minutes",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(0.8f)
            )
        }
        ErpTextField(
            value = rootCause,
            onValueChange = { rootCause = it },
            label = "Root Cause / Breakdown Issue *",
            minLines = 2,
            singleLine = false
        )
        ErpTextField(
            value = actionTaken,
            onValueChange = { actionTaken = it },
            label = "Corrective Action Taken",
            minLines = 2,
            singleLine = false
        )
    }
}

@Composable
internal fun AuditEventDetailDialog(
    log: AuditLogRecord,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    ErpFormDialog(
        title = "Audit Event Details",
        confirmLabel = "Close",
        onDismiss = onDismiss,
        onConfirm = onDismiss
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(log.docRef.ifBlank { "SYSTEM EVENT" }, style = MonoCodeStyle, color = t.accentPrimary)
                Text(log.logTime, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
            StatusBadge(label = log.action)
        }
        HorizontalDivider(color = t.border)
        KeyValueLine("Module", log.module)
        KeyValueLine("Actor Name", log.actorName.ifBlank { "-" })
        KeyValueLine("Actor Email", log.actorEmail.ifBlank { "-" }, isMono = true)
        Spacer(Modifier.height(4.dp))
        Text("Event Summary", style = MaterialTheme.typography.labelMedium, color = t.textSecondary)
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = log.summary.ifBlank { "No summary recorded." },
                style = MaterialTheme.typography.bodyMedium,
                color = t.textPrimary,
                modifier = Modifier.padding(12.dp)
            )
        }
        Text("Record ID: ${log.id}", style = MonoCodeStyle, color = t.textMeta)
    }
}

@Composable
private fun InlineValidationBanner(message: String?) {
    if (message.isNullOrBlank()) return
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = t.dangerBg,
        border = BorderStroke(1.dp, t.dangerBorder),
        modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = t.dangerInk,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
