package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettingsState
import com.example.data.EnterpriseEngines
import com.example.data.ErpDestination
import com.example.data.FinancialYearHelper
import com.example.data.MachineDowntimeRecord
import com.example.data.ShiftAttendanceRecord
import com.example.services.PrintAndExportService
import com.example.services.ShareAndLabelService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.KpiTile
import com.example.ui.components.PcResponsiveTable
import com.example.ui.components.SearchableOption
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OperationsLogScreen(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState,
    isPcLayout: Boolean
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val attendance by viewModel.shiftAttendance.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()
    val allMachineDowntime by viewModel.allMachineDowntime.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val companyInfo by viewModel.companyInfo.collectAsStateWithLifecycle()
    val payrollRecords by viewModel.payrollRecords.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf("ATTENDANCE") }
    var search by remember { mutableStateOf("") }
    var showAddAttendance by remember { mutableStateOf(false) }
    var showAddDowntime by remember { mutableStateOf(false) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val norm = sub.uppercase()
        if (norm in listOf("ATTENDANCE", "DOWNTIME", "PAYROLL", "AUDIT")) {
            activeTab = norm
            search = ""
        }
    }

    val todayStr = remember { SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date()) }

    val employeeOptions = remember(employees) {
        employees.filter { it.active }.map { emp ->
            SearchableOption(
                value = emp.name,
                label = emp.name,
                sublabel = "${emp.empCode} | ${emp.department.ifBlank { emp.designation }} | ${emp.shift.ifBlank { "Day Shift" }}"
            )
        }.distinctBy { it.value.lowercase() }
    }
    val departmentOptions = remember(configMasters) {
        val defaults = listOf("Production", "Machining", "Forging", "Quality & NDT", "Store", "Dispatch", "Maintenance")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", ignoreCase = true) && it.masterType.equals("DEPARTMENT", ignoreCase = true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct().map { SearchableOption(value = it, label = it) }
    }
    val shiftOptions = remember(configMasters) {
        val defaults = listOf("Day Shift", "Night Shift", "General Shift", "Shift A", "Shift B", "Shift C")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", ignoreCase = true) && it.masterType.equals("SHIFT", ignoreCase = true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct().map { SearchableOption(value = it, label = it) }
    }
    val machineOptions = remember(configMasters) {
        val defaults = listOf("CNC Turning #1", "VMC-02 (Forged Body)", "Forging Press #1", "Hydro-Test Rig #1")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", ignoreCase = true) && it.masterType.equals("MACHINE", ignoreCase = true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct().map { SearchableOption(value = it, label = it) }
    }

    val filteredAttendance = remember(attendance, search) {
        val q = search.trim()
        if (q.isBlank()) attendance
        else attendance.filter {
            it.employeeName.contains(q, true) ||
                it.empCode.contains(q, true) ||
                it.department.contains(q, true) ||
                it.machineName.contains(q, true) ||
                it.status.contains(q, true)
        }
    }

    val filteredDowntime = remember(downtime, search) {
        val q = search.trim()
        if (q.isBlank()) downtime
        else downtime.filter {
            it.logNo.contains(q, true) ||
                it.machineName.contains(q, true) ||
                it.category.contains(q, true) ||
                it.rootCause.contains(q, true) ||
                it.status.contains(q, true)
        }
    }

    val filteredAudit = remember(auditLogs, search) {
        val q = search.trim()
        if (q.isBlank()) auditLogs
        else auditLogs.filter {
            it.module.contains(q, true) ||
                it.action.contains(q, true) ||
                it.docRef.contains(q, true) ||
                it.actorEmail.contains(q, true) ||
                it.summary.contains(q, true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf(
                    "ATTENDANCE" to "Shift Attendance (${attendance.size})",
                    "PAYROLL" to "HR Payroll & Leaves (${payrollRecords.size})",
                    "DOWNTIME" to "Machine Downtime (${downtime.size})",
                    "AUDIT" to "ERP Audit Trail (${auditLogs.size})"
                ),
                selectedKey = activeTab,
                onSelect = {
                    activeTab = it
                    search = ""
                },
                testTagPrefix = "ops_tab"
            )
        }

        when (activeTab) {
            "ATTENDANCE" -> {
                item {
                    val presentCount = attendance.count { it.status == "PRESENT" || it.status == "OVERTIME" }
                    val otTotal = attendance.sumOf { it.overtimeHours }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiTile(
                            title = "Present / OT",
                            value = presentCount.toString(),
                            subtitle = "${attendance.size} total shift logs",
                            icon = GvplIcons.AttendanceLog,
                            accentColor = t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Total Overtime",
                            value = "${String.format(Locale.US, "%.1f", otTotal)} hrs",
                            subtitle = "Cloud-synced shop floor",
                            icon = GvplIcons.AuditHistory,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    SectionToolbar(
                        title = "Shift Attendance Register",
                        subtitle = "Track daily check-in, machine assignment, and overtime hours in Cloud Firestore",
                        searchQuery = search,
                        onSearchChange = { search = it },
                        addButtonLabel = "Mark Attendance",
                        onAddClick = { showAddAttendance = true },
                        onExportCsv = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_Shift_Attendance",
                                headers = listOf("Date", "Emp Code", "Name", "Department", "Shift", "In", "Out", "OT Hrs", "Machine", "Status"),
                                rows = filteredAttendance.map {
                                    listOf(
                                        it.attendanceDate, it.empCode, it.employeeName, it.department,
                                        it.shift, it.checkInTime, it.checkOutTime, it.overtimeHours.toString(),
                                        it.machineName, it.status
                                    )
                                }
                            )
                            viewModel.showMessage(res.getOrElse { "Export failed: ${it.localizedMessage}" })
                        },
                        testTagPrefix = "attendance"
                    )
                }
                if (filteredAttendance.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Shift Attendance Entries",
                            subtitle = "Tap Mark Attendance to log employee shift check-in and machine assignment.",
                            actionLabel = "Mark Attendance",
                            onAction = { showAddAttendance = true }
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "Emp Code" to 100.dp,
                                "Employee Name" to 160.dp,
                                "Date" to 100.dp,
                                "Shift" to 100.dp,
                                "In / Out" to 110.dp,
                                "OT Hrs" to 70.dp,
                                "Machine" to 130.dp,
                                "Status" to 100.dp
                            ),
                            rows = filteredAttendance.map {
                                listOf(
                                    it.empCode, it.employeeName, it.attendanceDate, it.shift,
                                    "${it.checkInTime}-${it.checkOutTime}", "${it.overtimeHours}h",
                                    it.machineName, it.status
                                )
                            }
                        )
                    }
                } else {
                    items(filteredAttendance, key = { it.id }) { rec ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.empCode.ifBlank { "EMP" }, style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(rec.employeeName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(label = rec.status)
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Date & Shift", "${rec.attendanceDate} | ${rec.shift}")
                            KeyValueLine("Department", rec.department)
                            KeyValueLine("In / Out / OT", "${rec.checkInTime} - ${rec.checkOutTime} (OT: ${rec.overtimeHours} hrs)", isMono = true)
                            if (rec.machineName.isNotBlank()) KeyValueLine("Machine", rec.machineName)
                            if (rec.remark.isNotBlank()) KeyValueLine("Remark", rec.remark)
                        }
                    }
                }
            }

            "PAYROLL" -> {
                item {
                    HrPayrollPhase4Section(
                        payrollRecords = payrollRecords,
                        employees = employees,
                        processLogs = processLogs,
                        company = companyInfo,
                        isAdmin = session.isAdmin,
                        canWrite = viewModel.canCurrentUserWrite("Shift Attendance"),
                        canDelete = viewModel.canCurrentUserDelete("Shift Attendance"),
                        onAutoGenerateMonth = viewModel::autoGenerateMonthlyPayroll,
                        onSavePayroll = viewModel::savePayrollRecord,
                        onDeletePayroll = viewModel::deletePayrollRecord,
                        onShowMessage = viewModel::showMessage
                    )
                }
            }

            "DOWNTIME" -> {
                item {
                    val openCount = downtime.count { it.status != "RESOLVED" }
                    val totalMins = downtime.sumOf { it.downtimeMinutes }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiTile(
                            title = "Open Breakdowns",
                            value = openCount.toString(),
                            subtitle = "Active maintenance queue",
                            icon = GvplIcons.WrenchMaintenance,
                            accentColor = if (openCount > 0) t.dangerInk else t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Total Downtime",
                            value = "$totalMins min",
                            subtitle = "${String.format(Locale.US, "%.1f", totalMins / 60.0)} hrs lost",
                            icon = GvplIcons.AlertTriangle,
                            accentColor = t.warningInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    SectionToolbar(
                        title = "Machine Downtime & Breakdowns",
                        subtitle = "Log CNC, VMC, Forging Press, and Hydro-Test Rig breakdowns with root cause tracking",
                        searchQuery = search,
                        onSearchChange = { search = it },
                        addButtonLabel = "Log Downtime",
                        onAddClick = { showAddDowntime = true },
                        onExportCsv = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_Machine_Downtime",
                                headers = listOf("Log No", "Date", "Machine", "Dept", "Category", "Start", "End", "Minutes", "Root Cause", "Action", "Status"),
                                rows = filteredDowntime.map {
                                    listOf(
                                        it.logNo, it.logDate, it.machineName, it.department,
                                        it.category, it.startTime, it.endTime, it.downtimeMinutes.toString(),
                                        it.rootCause, it.actionTaken, it.status
                                    )
                                }
                            )
                            viewModel.showMessage(res.getOrElse { "Export failed: ${it.localizedMessage}" })
                        },
                        extraActionLabel = "Open Maintenance Suite",
                        extraActionIcon = GvplIcons.WrenchMaintenance,
                        onExtraAction = { viewModel.navigateTo(com.example.data.ErpDestination.MAINTENANCE) },
                        testTagPrefix = "downtime"
                    )
                }
                if (filteredDowntime.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Zero Machine Breakdowns Logged",
                            subtitle = "All CNC, VMC, and hydro-testing stations are operational.",
                            actionLabel = "Log Downtime",
                            onAction = { showAddDowntime = true }
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "Log No" to 110.dp,
                                "Machine" to 150.dp,
                                "Category" to 110.dp,
                                "Date" to 95.dp,
                                "Duration" to 85.dp,
                                "Root Cause" to 190.dp,
                                "Status" to 100.dp
                            ),
                            rows = filteredDowntime.map {
                                listOf(
                                    it.logNo, it.machineName, it.category, it.logDate,
                                    "${it.downtimeMinutes} min", it.rootCause, it.status
                                )
                            }
                        )
                    }
                } else {
                    items(filteredDowntime, key = { it.id }) { dt ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dt.logNo.ifBlank { "DT" }, style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(dt.machineName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(label = dt.status)
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Category & Dept", "${dt.category} | ${dt.department}")
                            KeyValueLine("Time Window", "${dt.logDate} (${dt.startTime} - ${dt.endTime})", isMono = true)
                            KeyValueLine("Downtime Lost", "${dt.downtimeMinutes} minutes", isMono = true)
                            KeyValueLine("Root Cause", dt.rootCause)
                            if (dt.actionTaken.isNotBlank()) KeyValueLine("Action Taken", dt.actionTaken)
                            if (dt.status != "RESOLVED") {
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        viewModel.saveMachineDowntime(
                                            dt.copy(
                                                status = "RESOLVED",
                                                actionTaken = dt.actionTaken.ifBlank { "Maintenance completed & machine verified" }
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                        .testTag("resolve_downtime_${dt.id}"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.successBorder)
                                ) {
                                    Text("Mark Breakdown Resolved", color = t.successInk)
                                }
                            }
                        }
                    }
                }
            }

            "AUDIT" -> {
                item {
                    SectionToolbar(
                        title = "Cloud ERP Audit Trail",
                        subtitle = "Chronological history of operations, attendance, maintenance, and backup exports",
                        searchQuery = search,
                        onSearchChange = { search = it },
                        onExportCsv = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_Audit_Logs",
                                headers = listOf("Timestamp", "Actor", "Email", "Module", "Action", "Doc Ref", "Summary"),
                                rows = filteredAudit.map {
                                    listOf(it.logTime, it.actorName, it.actorEmail, it.module, it.action, it.docRef, it.summary)
                                }
                            )
                            viewModel.showMessage(res.getOrElse { "Export failed: ${it.localizedMessage}" })
                        },
                        testTagPrefix = "audit"
                    )
                }
                if (filteredAudit.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Audit Trail Ready",
                            subtitle = "New attendance logs, machine downtime updates, and backup exports will appear here automatically."
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "Time" to 130.dp,
                                "Module" to 130.dp,
                                "Action" to 90.dp,
                                "Ref" to 110.dp,
                                "User" to 150.dp,
                                "Summary" to 260.dp
                            ),
                            rows = filteredAudit.map {
                                listOf(it.logTime, it.module, it.action, it.docRef, it.actorName.ifBlank { it.actorEmail }, it.summary)
                            }
                        )
                    }
                } else {
                    items(filteredAudit, key = { it.id }) { log ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(log.module, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = t.textPrimary)
                                StatusBadge(label = log.action)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(log.summary, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            KeyValueLine("By / Time", "${log.actorName.ifBlank { log.actorEmail }} | ${log.logTime}", isMono = true)
                            if (log.docRef.isNotBlank()) KeyValueLine("Document Ref", log.docRef, isMono = true)
                        }
                    }
                }
            }
        }
    }

    if (showAddAttendance) {
        val defaultEmp = employees.firstOrNull()
        var empCode by remember { mutableStateOf(defaultEmp?.empCode ?: "GVPL-101") }
        var empName by remember { mutableStateOf(defaultEmp?.name ?: "") }
        var dept by remember { mutableStateOf(defaultEmp?.department?.ifBlank { null } ?: appSettings.defaultDepartment) }
        var shift by remember { mutableStateOf(defaultEmp?.shift?.ifBlank { null } ?: appSettings.defaultShift) }
        var checkIn by remember { mutableStateOf("08:00") }
        var checkOut by remember { mutableStateOf("17:00") }
        var otHours by remember { mutableStateOf("0") }
        var machine by remember { mutableStateOf(machineOptions.firstOrNull()?.value ?: "CNC Turning #1") }
        var status by remember { mutableStateOf("PRESENT") }
        var remark by remember { mutableStateOf("") }

        ErpFormDialog(
            title = "Mark Shift Attendance",
            onDismiss = { showAddAttendance = false },
            confirmEnabled = empName.isNotBlank(),
            onConfirm = {
                viewModel.saveShiftAttendance(
                    ShiftAttendanceRecord(
                        attendanceDate = todayStr,
                        empCode = empCode.trim().ifBlank { "GVPL-EMP" },
                        employeeName = empName.trim(),
                        department = dept,
                        shift = shift,
                        checkInTime = checkIn.trim(),
                        checkOutTime = checkOut.trim(),
                        overtimeHours = otHours.toDoubleOrNull() ?: 0.0,
                        machineName = machine.trim(),
                        status = status,
                        remark = remark.trim()
                    )
                )
                showAddAttendance = false
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = empCode, onValueChange = { empCode = it }, label = "Emp Code", modifier = Modifier.weight(0.75f))
                ErpSearchableDropdownField(
                    label = "Employee Name *",
                    selectedValue = empName,
                    options = employeeOptions,
                    onSelect = { chosen ->
                        empName = chosen
                        employees.firstOrNull { it.name.equals(chosen, ignoreCase = true) }?.let { emp ->
                            if (emp.empCode.isNotBlank()) empCode = emp.empCode
                            if (emp.department.isNotBlank()) dept = emp.department
                            if (emp.shift.isNotBlank()) shift = emp.shift
                        }
                    },
                    placeholder = "Search employee...",
                    allowCustom = true,
                    addNewLabel = "Add Employee",
                    onAddNew = {
                        showAddAttendance = false
                        viewModel.navigateToMasterCreator("User Master", ErpDestination.USER_MASTER, "USER_MASTER", fromSubSection = activeTab)
                    },
                    modifier = Modifier.weight(1.25f),
                    testTag = "attendance_emp_picker"
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField(
                    label = "Department",
                    selectedValue = dept,
                    options = departmentOptions,
                    onSelect = { dept = it },
                    placeholder = "Search dept...",
                    allowCustom = true,
                    addNewLabel = "Add Department",
                    onAddNew = {
                        showAddAttendance = false
                        viewModel.navigateToMasterCreator("Department Master", ErpDestination.CONFIGURATION, "DEPARTMENT", fromSubSection = activeTab)
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "attendance_dept_picker"
                )
                ErpSearchableDropdownField(
                    label = "Shift",
                    selectedValue = shift,
                    options = shiftOptions,
                    onSelect = { shift = it },
                    placeholder = "Search shift...",
                    allowCustom = true,
                    addNewLabel = "Add Shift",
                    onAddNew = {
                        showAddAttendance = false
                        viewModel.navigateToMasterCreator("Shift Master", ErpDestination.CONFIGURATION, "SHIFT", fromSubSection = activeTab)
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "attendance_shift_picker"
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = checkIn, onValueChange = { checkIn = it }, label = "Check-In", modifier = Modifier.weight(1f))
                ErpTextField(value = checkOut, onValueChange = { checkOut = it }, label = "Check-Out", modifier = Modifier.weight(1f))
                ErpTextField(value = otHours, onValueChange = { otHours = it }, label = "OT Hrs", modifier = Modifier.weight(0.8f))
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
                    onAddNew = {
                        showAddAttendance = false
                        viewModel.navigateToMasterCreator("Machine Master", ErpDestination.CONFIGURATION, "MACHINE", fromSubSection = activeTab)
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "attendance_machine_picker"
                )
                ErpDropdownField(
                    label = "Status",
                    selectedValue = status,
                    options = listOf("PRESENT", "OVERTIME", "LATE", "HALF_DAY", "ABSENT"),
                    onSelect = { status = it },
                    modifier = Modifier.weight(1f)
                )
            }
            ErpTextField(value = remark, onValueChange = { remark = it }, label = "Remark")
        }
    }

    if (showAddDowntime) {
        val nextLogNo = remember(selectedFy, allMachineDowntime) {
            FinancialYearHelper.nextFyScopedDocNo("DT", selectedFy, allMachineDowntime.map { it.logNo }, 3)
        }
        var logNo by remember(nextLogNo) { mutableStateOf(nextLogNo) }
        var machine by remember { mutableStateOf(machineOptions.firstOrNull()?.value ?: "VMC-02 (Forged Body)") }
        var dept by remember { mutableStateOf(departmentOptions.firstOrNull()?.value ?: "Machining") }
        var category by remember { mutableStateOf("MECHANICAL") }
        var startTime by remember { mutableStateOf("10:15") }
        var endTime by remember { mutableStateOf("11:00") }
        var mins by remember { mutableStateOf("45") }
        var rootCause by remember { mutableStateOf("") }
        var actionTaken by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("OPEN") }

        ErpFormDialog(
            title = "Log Machine Downtime",
            onDismiss = { showAddDowntime = false },
            confirmEnabled = machine.isNotBlank() && rootCause.isNotBlank(),
            onConfirm = {
                viewModel.saveMachineDowntime(
                    MachineDowntimeRecord(
                        recordType = "BREAKDOWN",
                        logNo = logNo.trim().ifBlank { nextLogNo },
                        logDate = todayStr,
                        machineName = machine.trim(),
                        department = dept,
                        category = category,
                        prcNo = "",
                        startTime = startTime.trim(),
                        endTime = endTime.trim(),
                        downtimeMinutes = mins.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        reportedBy = viewModel.session.value.member?.displayName ?: "Supervisor",
                        rootCause = rootCause.trim(),
                        idleReason = rootCause.trim(),
                        actionTaken = actionTaken.trim(),
                        status = status
                    )
                )
                showAddDowntime = false
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = logNo, onValueChange = { logNo = it }, label = "Log No.", modifier = Modifier.weight(0.9f))
                ErpSearchableDropdownField(
                    label = "Machine Name *",
                    selectedValue = machine,
                    options = machineOptions,
                    onSelect = { machine = it },
                    placeholder = "Search machine...",
                    allowCustom = true,
                    addNewLabel = "Add Machine",
                    onAddNew = {
                        showAddDowntime = false
                        viewModel.navigateToMasterCreator("Machine Master", ErpDestination.CONFIGURATION, "MACHINE", fromSubSection = activeTab)
                    },
                    modifier = Modifier.weight(1.1f),
                    testTag = "downtime_machine_picker"
                )
            }
            ErpSearchableDropdownField(
                label = "Department",
                selectedValue = dept,
                options = departmentOptions,
                onSelect = { dept = it },
                placeholder = "Search dept...",
                allowCustom = true,
                addNewLabel = "Add Department",
                onAddNew = {
                    showAddDowntime = false
                    viewModel.navigateToMasterCreator("Department Master", ErpDestination.CONFIGURATION, "DEPARTMENT", fromSubSection = activeTab)
                },
                testTag = "downtime_dept_picker"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Category",
                    selectedValue = category,
                    options = listOf("MECHANICAL", "ELECTRICAL", "TOOLING", "POWER", "PREVENTIVE"),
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = startTime, onValueChange = { startTime = it }, label = "Start Time", modifier = Modifier.weight(1f))
                ErpTextField(value = endTime, onValueChange = { endTime = it }, label = "End Time", modifier = Modifier.weight(1f))
                ErpTextField(value = mins, onValueChange = { mins = it }, label = "Minutes", modifier = Modifier.weight(0.8f))
            }
            ErpTextField(value = rootCause, onValueChange = { rootCause = it }, label = "Root Cause / Breakdown Issue *", minLines = 2, singleLine = false)
            ErpTextField(value = actionTaken, onValueChange = { actionTaken = it }, label = "Corrective Action Taken", minLines = 2, singleLine = false)
        }
    }
}
