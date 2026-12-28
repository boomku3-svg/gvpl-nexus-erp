package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import com.example.data.AuditLogRecord
import com.example.data.ErpDestination
import com.example.data.GvplMaintenanceCatalog
import com.example.data.MachineDowntimeRecord
import com.example.data.OperationsLogEngine
import com.example.data.ShiftAttendanceRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.CloudWindowFooterBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.KpiTile
import com.example.ui.components.PcResponsiveTable
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OperationsLogScreen(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState,
    isPcLayout: Boolean
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    val attendance by viewModel.shiftAttendance.collectAsStateWithLifecycle()
    val allShiftAttendance by viewModel.allShiftAttendance.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()
    val allMachineDowntime by viewModel.allMachineDowntime.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val companyInfo by viewModel.companyInfo.collectAsStateWithLifecycle()
    val payrollRecords by viewModel.payrollRecords.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()

    val canWriteAtt = viewModel.canCurrentUserWriteAttendance()
    val canModifyAtt = viewModel.canCurrentUserModifyAttendance()
    val canDeleteAtt = viewModel.canCurrentUserDeleteAttendance()

    val canWriteDt = viewModel.canCurrentUserWriteDowntime()
    val canModifyDt = viewModel.canCurrentUserModifyDowntime()
    val canDeleteDt = viewModel.canCurrentUserDeleteDowntime()

    val canWriteHr = viewModel.canCurrentUserWriteHrPayroll()
    val canModifyHr = viewModel.canCurrentUserModifyHrPayroll()
    val canDeleteHr = viewModel.canCurrentUserDeleteHrPayroll()

    var activeTab by remember { mutableStateOf("ATTENDANCE") }
    var search by remember { mutableStateOf("") }

    // Attendance dialog states
    var showAttDialog by remember { mutableStateOf(false) }
    var editingAtt by remember { mutableStateOf<ShiftAttendanceRecord?>(null) }
    var showRosterDialog by remember { mutableStateOf(false) }

    // Breakdown dialog states
    var showDtDialog by remember { mutableStateOf(false) }
    var editingDt by remember { mutableStateOf<MachineDowntimeRecord?>(null) }
    var forceResolveDt by remember { mutableStateOf(false) }

    // Audit filters & detail state
    var audModule by remember { mutableStateOf("ALL") }
    var audAction by remember { mutableStateOf("ALL") }
    var audActor by remember { mutableStateOf("ALL") }
    var audFromDate by remember { mutableStateOf("") }
    var audToDate by remember { mutableStateOf("") }
    var selectedAudit by remember { mutableStateOf<AuditLogRecord?>(null) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val norm = sub.uppercase(Locale.US)
        if (norm in listOf("ATTENDANCE", "DOWNTIME", "PAYROLL", "AUDIT")) {
            activeTab = norm
            search = ""
        }
    }

    val todayStr = remember { SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date()) }
    val fyShort = remember(selectedFy) { selectedFy.takeLast(5).ifBlank { "26-27" } }

    val employeeOptions = remember(employees) {
        employees.filter { it.active }.map { emp ->
            SearchableOption(
                value = emp.name,
                label = emp.name,
                sublabel = "${emp.empCode} | ${emp.department.ifBlank { emp.designation }} | ${emp.shift.ifBlank { "Day Shift" }}"
            )
        }.distinctBy { it.value.lowercase(Locale.US) }
    }
    val departmentNames = remember(configMasters) {
        val defaults = listOf("Production", "Machining", "Forging", "Quality & NDT", "Store", "Dispatch", "Maintenance")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", true) && it.masterType.equals("DEPARTMENT", true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct()
    }
    val departmentOptions = remember(departmentNames) {
        departmentNames.map { SearchableOption(value = it, label = it) }
    }
    val shiftNames = remember(configMasters) {
        val defaults = listOf("Day Shift", "Night Shift", "General Shift", "Shift A", "Shift B", "Shift C")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", true) && it.masterType.equals("SHIFT", true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct()
    }
    val shiftOptions = remember(shiftNames, configMasters) {
        shiftNames.map { name ->
            val sched = OperationsLogEngine.resolveShiftSchedule(name, configMasters)
            SearchableOption(value = name, label = name, sublabel = "${sched.startTime} - ${sched.endTime}")
        }
    }
    val machineOptions = remember(configMasters) {
        val defaults = listOf("CNC Turning #1", "VMC-02 (Forged Body)", "Forging Press #1", "Hydro-Test Rig #1")
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", true) && it.masterType.equals("MACHINE", true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct().map { SearchableOption(value = it, label = it) }
    }
    val idleReasonOptions = remember(configMasters) {
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", true) && it.masterType.equals("IDLE_REASON", true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + GvplMaintenanceCatalog.DEFAULT_IDLE_REASONS).distinct().map { SearchableOption(value = it, label = it) }
    }

    val breakdowns = remember(downtime) { OperationsLogEngine.filterBreakdownsOnly(downtime) }
    val sortedAudit = remember(auditLogs) { OperationsLogEngine.sortAuditLogsNewestFirst(auditLogs) }

    val auditModules = remember(sortedAudit) {
        listOf("ALL") + sortedAudit.map { it.module }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val auditActions = remember(sortedAudit) {
        listOf("ALL") + sortedAudit.map { it.action }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val auditActors = remember(sortedAudit) {
        listOf("ALL") + sortedAudit.map { it.actorName.ifBlank { it.actorEmail }.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filteredAttendance = remember(attendance, search) {
        val q = search.trim()
        if (q.isBlank()) attendance
        else attendance.filter {
            it.employeeName.contains(q, true) ||
                it.empCode.contains(q, true) ||
                it.department.contains(q, true) ||
                it.machineName.contains(q, true) ||
                it.shift.contains(q, true) ||
                it.status.contains(q, true)
        }
    }

    val filteredBreakdowns = remember(breakdowns, search) {
        val q = search.trim()
        if (q.isBlank()) breakdowns
        else breakdowns.filter {
            it.logNo.contains(q, true) ||
                it.machineName.contains(q, true) ||
                it.category.contains(q, true) ||
                it.prcNo.contains(q, true) ||
                it.rootCause.contains(q, true) ||
                it.idleReason.contains(q, true) ||
                it.status.contains(q, true)
        }
    }

    val filteredAudit = remember(sortedAudit, search, audModule, audAction, audActor, audFromDate, audToDate) {
        OperationsLogEngine.filterAuditLogs(
            logs = sortedAudit,
            query = search,
            moduleFilter = audModule,
            actionFilter = audAction,
            actorFilter = audActor,
            fromDate = audFromDate,
            toDate = audToDate
        )
    }

    val auditKpis = remember(filteredAudit) { OperationsLogEngine.computeAuditKpis(filteredAudit) }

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
                    "DOWNTIME" to "Machine Downtime (${breakdowns.size})",
                    "AUDIT" to "ERP Audit Trail (${sortedAudit.size})"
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
                    val presentCount = attendance.count { it.status in setOf("PRESENT", "OVERTIME", "LATE") }
                    val otTotal = attendance.sumOf { it.overtimeHours }
                    val absentHalf = attendance.count { it.status == "ABSENT" || it.status == "HALF_DAY" }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            title = "Present / OT",
                            value = presentCount.toString(),
                            subtitle = "${attendance.size} total logs",
                            icon = GvplIcons.AttendanceLog,
                            accentColor = t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Total OT",
                            value = "${String.format(Locale.US, "%.1f", otTotal)}h",
                            subtitle = "Synced to Payroll",
                            icon = GvplIcons.ClockPending,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Half / Absent",
                            value = absentHalf.toString(),
                            subtitle = "LWP impact",
                            icon = GvplIcons.AlertTriangle,
                            accentColor = if (absentHalf > 0) t.warningInk else t.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    SectionToolbar(
                        title = "Shift Attendance Register",
                        subtitle = "In/Out/OT math synced with Shift Master and Monthly Payroll",
                        searchQuery = search,
                        onSearchChange = { search = it },
                        addButtonLabel = if (canWriteAtt) "Mark Attendance" else null,
                        onAddClick = {
                            editingAtt = null
                            showAttDialog = true
                        },
                        extraActionLabel = if (canWriteAtt) "Bulk Roster" else null,
                        extraActionIcon = GvplIcons.UserMaster,
                        onExtraAction = { showRosterDialog = true },
                        onExportCsv = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_Shift_Attendance",
                                headers = listOf("Date", "Emp Code", "Name", "Department", "Shift", "In", "Out", "OT Hrs", "Machine", "Status"),
                                rows = filteredAttendance.map {
                                    listOf(
                                        OperationsLogEngine.normalizeErpDateToDmy(it.attendanceDate).ifBlank { it.attendanceDate },
                                        it.empCode, it.employeeName, it.department, it.shift,
                                        it.checkInTime, it.checkOutTime, it.overtimeHours.toString(),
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
                            subtitle = "Tap Mark Attendance or Bulk Roster to log employee shifts.",
                            actionLabel = if (canWriteAtt) "Mark Attendance" else null,
                            onAction = if (canWriteAtt) {
                                {
                                    editingAtt = null
                                    showAttDialog = true
                                }
                            } else null
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "Emp Code" to 95.dp,
                                "Employee Name" to 155.dp,
                                "Date" to 95.dp,
                                "Shift" to 100.dp,
                                "In / Out" to 105.dp,
                                "OT Hrs" to 70.dp,
                                "Machine" to 125.dp,
                                "Status" to 95.dp
                            ),
                            rows = filteredAttendance.map {
                                listOf(
                                    it.empCode,
                                    it.employeeName,
                                    OperationsLogEngine.normalizeErpDateToDmy(it.attendanceDate).ifBlank { it.attendanceDate },
                                    it.shift,
                                    if (it.status == "ABSENT") "-" else "${it.checkInTime}-${it.checkOutTime}",
                                    "${String.format(Locale.US, "%.2f", it.overtimeHours)}h",
                                    it.machineName.ifBlank { "-" },
                                    it.status
                                )
                            },
                            onRowClick = if (canModifyAtt) {
                                { idx ->
                                    editingAtt = filteredAttendance.getOrNull(idx)
                                    showAttDialog = editingAtt != null
                                }
                            } else null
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
                            KeyValueLine(
                                "Date & Shift",
                                "${OperationsLogEngine.normalizeErpDateToDmy(rec.attendanceDate).ifBlank { rec.attendanceDate }} | ${rec.shift}"
                            )
                            KeyValueLine("Department", rec.department)
                            KeyValueLine(
                                "In / Out / OT",
                                if (rec.status == "ABSENT") "ABSENT (0.00 hrs)"
                                else "${rec.checkInTime} - ${rec.checkOutTime} (OT: ${String.format(Locale.US, "%.2f", rec.overtimeHours)} hrs)",
                                isMono = true
                            )
                            if (rec.machineName.isNotBlank()) KeyValueLine("Machine", rec.machineName)
                            if (rec.remark.isNotBlank()) KeyValueLine("Remark", rec.remark)
                            if (canModifyAtt || canDeleteAtt) {
                                Spacer(Modifier.height(8.dp))
                                AdaptiveRowActions(
                                    actions = buildList {
                                        if (canModifyAtt) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_att_${rec.id}",
                                                    label = "Edit Attendance",
                                                    shortLabel = "Edit",
                                                    icon = GvplIcons.EditPen,
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.PRIMARY,
                                                    testTag = "edit_attendance_${rec.id}",
                                                    onClick = {
                                                        editingAtt = rec
                                                        showAttDialog = true
                                                    }
                                                )
                                            )
                                        }
                                        if (canDeleteAtt) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_att_${rec.id}",
                                                    label = "Delete Attendance",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    testTag = "delete_attendance_${rec.id}",
                                                    onClick = { viewModel.deleteShiftAttendance(rec) }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "att_actions_${rec.id}"
                                )
                            }
                        }
                    }
                }
                item(key = "cloud_footer_shift_attendance") {
                    CloudWindowFooterBar(
                        collectionName = "shift_attendance",
                        meta = windowMetaMap["shift_attendance"],
                        onLoadMore = { viewModel.loadMoreCollection("shift_attendance") },
                        onSearchCloud = { viewModel.searchCloudHistory("shift_attendance", it) }
                    )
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
                        canWrite = canWriteHr,
                        canModify = canModifyHr,
                        canDelete = canDeleteHr,
                        onAutoGenerateMonth = viewModel::autoGenerateMonthlyPayroll,
                        onSavePayroll = viewModel::savePayrollRecord,
                        onDeletePayroll = viewModel::deletePayrollRecord,
                        onShowMessage = viewModel::showMessage
                    )
                }
            }

            "DOWNTIME" -> {
                item {
                    val openCount = breakdowns.count { it.status != "RESOLVED" }
                    val resolvedCount = breakdowns.count { it.status == "RESOLVED" }
                    val totalMins = breakdowns.sumOf { it.downtimeMinutes }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            title = "Open BD",
                            value = openCount.toString(),
                            subtitle = "PM excluded",
                            icon = GvplIcons.WrenchMaintenance,
                            accentColor = if (openCount > 0) t.dangerInk else t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Downtime",
                            value = "${totalMins}m",
                            subtitle = "${String.format(Locale.US, "%.1f", totalMins / 60.0)} hrs",
                            icon = GvplIcons.AlertTriangle,
                            accentColor = t.warningInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Resolved",
                            value = resolvedCount.toString(),
                            subtitle = "${breakdowns.size} total",
                            icon = GvplIcons.Check,
                            accentColor = t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    SectionToolbar(
                        title = "Machine Downtime & Breakdowns",
                        subtitle = "Breakdown logs only (BD series) synced with Maintenance Suite",
                        searchQuery = search,
                        onSearchChange = { search = it },
                        addButtonLabel = if (canWriteDt) "Log Breakdown" else null,
                        onAddClick = {
                            editingDt = null
                            forceResolveDt = false
                            showDtDialog = true
                        },
                        onExportCsv = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_Machine_Breakdowns",
                                headers = listOf("Log No", "Date", "Machine", "Dept", "Category", "PRC No", "Start", "End", "Minutes", "Root Cause", "Action", "Status"),
                                rows = filteredBreakdowns.map {
                                    listOf(
                                        it.logNo, it.logDate, it.machineName, it.department, it.category,
                                        it.prcNo, it.startTime, it.endTime, it.downtimeMinutes.toString(),
                                        it.rootCause.ifBlank { it.idleReason }, it.actionTaken, it.status
                                    )
                                }
                            )
                            viewModel.showMessage(res.getOrElse { "Export failed: ${it.localizedMessage}" })
                        },
                        extraActionLabel = "Open Maintenance",
                        extraActionIcon = GvplIcons.WrenchMaintenance,
                        onExtraAction = { viewModel.navigateTo(ErpDestination.MAINTENANCE) },
                        testTagPrefix = "downtime"
                    )
                }
                if (filteredBreakdowns.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Zero Machine Breakdowns Logged",
                            subtitle = "All CNC, VMC, and hydro-testing stations are operational.",
                            actionLabel = if (canWriteDt) "Log Breakdown" else null,
                            onAction = if (canWriteDt) {
                                {
                                    editingDt = null
                                    forceResolveDt = false
                                    showDtDialog = true
                                }
                            } else null
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "BD No" to 110.dp,
                                "Machine" to 145.dp,
                                "Category" to 105.dp,
                                "PRC No" to 105.dp,
                                "Date" to 95.dp,
                                "Duration" to 85.dp,
                                "Root Cause" to 170.dp,
                                "Status" to 95.dp
                            ),
                            rows = filteredBreakdowns.map {
                                listOf(
                                    it.logNo, it.machineName, it.category, it.prcNo.ifBlank { "-" },
                                    OperationsLogEngine.normalizeErpDateToDmy(it.logDate).ifBlank { it.logDate },
                                    "${it.downtimeMinutes} min",
                                    it.rootCause.ifBlank { it.idleReason },
                                    it.status
                                )
                            },
                            onRowClick = if (canModifyDt) {
                                { idx ->
                                    editingDt = filteredBreakdowns.getOrNull(idx)
                                    forceResolveDt = false
                                    showDtDialog = editingDt != null
                                }
                            } else null
                        )
                    }
                } else {
                    items(filteredBreakdowns, key = { it.id }) { dt ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dt.logNo.ifBlank { "BD" }, style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(dt.machineName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(label = dt.status)
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Category & Dept", "${dt.category} | ${dt.department}")
                            if (dt.prcNo.isNotBlank()) KeyValueLine("PRC No.", dt.prcNo, isMono = true)
                            KeyValueLine(
                                "Time Window",
                                "${OperationsLogEngine.normalizeErpDateToDmy(dt.logDate).ifBlank { dt.logDate }} (${dt.startTime} - ${dt.endTime.ifBlank { "OPEN" }})",
                                isMono = true
                            )
                            KeyValueLine("Downtime Lost", "${dt.downtimeMinutes} minutes", isMono = true)
                            KeyValueLine("Root Cause", dt.rootCause.ifBlank { dt.idleReason })
                            if (dt.actionTaken.isNotBlank()) KeyValueLine("Action Taken", dt.actionTaken)
                            if (canModifyDt || canDeleteDt) {
                                Spacer(Modifier.height(8.dp))
                                AdaptiveRowActions(
                                    actions = buildList {
                                        if (canModifyDt && dt.status != "RESOLVED") {
                                            add(
                                                ErpRowAction(
                                                    id = "resolve_dt_${dt.id}",
                                                    label = "Resolve Breakdown",
                                                    shortLabel = "Resolve",
                                                    icon = GvplIcons.Check,
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.SUCCESS,
                                                    testTag = "resolve_downtime_${dt.id}",
                                                    onClick = {
                                                        editingDt = dt
                                                        forceResolveDt = true
                                                        showDtDialog = true
                                                    }
                                                )
                                            )
                                        }
                                        if (canModifyDt && dt.status == "RESOLVED") {
                                            add(
                                                ErpRowAction(
                                                    id = "reverse_dt_${dt.id}",
                                                    label = "Reverse Stage (Reopen Breakdown)",
                                                    shortLabel = "Reverse Stage",
                                                    icon = GvplIcons.RefreshSync,
                                                    group = RowActionGroup.REVERSE,
                                                    tone = RowActionTone.WARNING,
                                                    testTag = "reverse_downtime_${dt.id}",
                                                    onClick = {
                                                        viewModel.reverseWorkflowRecord("machine_downtime", dt.id, dt.logNo.ifBlank { dt.machineName })
                                                    }
                                                )
                                            )
                                        }
                                        if (canModifyDt) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_dt_${dt.id}",
                                                    label = "Edit Breakdown",
                                                    shortLabel = "Edit",
                                                    icon = GvplIcons.EditPen,
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.PRIMARY,
                                                    testTag = "edit_downtime_${dt.id}",
                                                    onClick = {
                                                        editingDt = dt
                                                        forceResolveDt = false
                                                        showDtDialog = true
                                                    }
                                                )
                                            )
                                        }
                                        if (canDeleteDt) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_dt_${dt.id}",
                                                    label = "Delete Breakdown",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    testTag = "delete_downtime_${dt.id}",
                                                    onClick = { viewModel.deleteMachineDowntime(dt) }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "dt_actions_${dt.id}"
                                )
                            }
                        }
                    }
                }
                item(key = "cloud_footer_machine_downtime") {
                    CloudWindowFooterBar(
                        collectionName = "machine_downtime",
                        meta = windowMetaMap["machine_downtime"],
                        onLoadMore = { viewModel.loadMoreCollection("machine_downtime") },
                        onSearchCloud = { viewModel.searchCloudHistory("machine_downtime", it) }
                    )
                }
            }

            "AUDIT" -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            title = "Filtered",
                            value = auditKpis.total.toString(),
                            subtitle = "Newest first",
                            icon = GvplIcons.AuditHistory,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Creates",
                            value = auditKpis.creates.toString(),
                            subtitle = "New docs",
                            icon = GvplIcons.Plus,
                            accentColor = t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Updates",
                            value = auditKpis.updates.toString(),
                            subtitle = "Changes",
                            icon = GvplIcons.EditPen,
                            accentColor = t.warningInk,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Critical",
                            value = auditKpis.deletesAndApprovals.toString(),
                            subtitle = "Del / Approve",
                            icon = GvplIcons.ShieldLock,
                            accentColor = t.dangerInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    GvplCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErpDropdownField(
                                    label = "Module",
                                    selectedValue = audModule,
                                    options = auditModules,
                                    onSelect = { audModule = it },
                                    modifier = Modifier.weight(1f)
                                )
                                ErpDropdownField(
                                    label = "Action",
                                    selectedValue = audAction,
                                    options = auditActions,
                                    onSelect = { audAction = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            ErpDropdownField(
                                label = "User / Actor",
                                selectedValue = audActor,
                                options = auditActors,
                                onSelect = { audActor = it }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErpTextField(
                                    value = audFromDate,
                                    onValueChange = { audFromDate = it },
                                    label = "From (dd-MM-yyyy)",
                                    placeholder = "01-04-2026",
                                    modifier = Modifier.weight(1f)
                                )
                                ErpTextField(
                                    value = audToDate,
                                    onValueChange = { audToDate = it },
                                    label = "To (dd-MM-yyyy)",
                                    placeholder = "31-03-2027",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    audModule = "ALL"
                                    audAction = "ALL"
                                    audActor = "ALL"
                                    audFromDate = ""
                                    audToDate = ""
                                    search = ""
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("audit_reset_filters_btn"),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Icon(GvplIcons.RefreshSync, contentDescription = "Reset audit filters", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Reset Filters")
                            }
                        }
                    }
                }
                item {
                    SectionToolbar(
                        title = "Cloud ERP Audit Trail",
                        subtitle = "Chronological governance history — tap any row to inspect details",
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
                            title = "No Matching Audit Events",
                            subtitle = "Adjust your filters or wait for new attendance, breakdown, and ERP updates."
                        )
                    }
                } else if (isPcLayout) {
                    item {
                        PcResponsiveTable(
                            headers = listOf(
                                "Time" to 135.dp,
                                "Module" to 125.dp,
                                "Action" to 90.dp,
                                "Ref" to 110.dp,
                                "User" to 145.dp,
                                "Summary" to 250.dp
                            ),
                            rows = filteredAudit.map {
                                listOf(it.logTime, it.module, it.action, it.docRef.ifBlank { "-" }, it.actorName.ifBlank { it.actorEmail }, it.summary)
                            },
                            onRowClick = { idx ->
                                selectedAudit = filteredAudit.getOrNull(idx)
                            }
                        )
                    }
                } else {
                    items(filteredAudit, key = { it.id }) { log ->
                        GvplCard(
                            modifier = Modifier
                                .clickable { selectedAudit = log }
                                .testTag("audit_row_${log.id}")
                        ) {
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
                item(key = "cloud_footer_audit_logs") {
                    CloudWindowFooterBar(
                        collectionName = "audit_logs",
                        meta = windowMetaMap["audit_logs"],
                        onLoadMore = { viewModel.loadMoreCollection("audit_logs") },
                        onSearchCloud = { viewModel.searchCloudHistory("audit_logs", it) }
                    )
                }
            }
        }
    }

    if (showAttDialog) {
        ShiftAttendanceFormDialog(
            initial = editingAtt,
            todayStr = todayStr,
            defaultDepartment = appSettings.defaultDepartment,
            defaultShift = appSettings.defaultShift,
            employees = employees,
            allShiftAttendance = allShiftAttendance,
            configMasters = configMasters,
            employeeOptions = employeeOptions,
            departmentOptions = departmentOptions,
            shiftOptions = shiftOptions,
            machineOptions = machineOptions,
            onNavigateMaster = { label, dest, sub ->
                showAttDialog = false
                editingAtt = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = activeTab)
            },
            onSave = { rec, onSuccess ->
                viewModel.saveShiftAttendance(rec, onSuccessCallback = onSuccess)
            },
            onDismiss = {
                showAttDialog = false
                editingAtt = null
            }
        )
    }

    if (showRosterDialog) {
        BulkShiftRosterDialog(
            todayStr = todayStr,
            shiftNames = shiftNames,
            departmentNames = departmentNames,
            employees = employees,
            allShiftAttendance = allShiftAttendance,
            configMasters = configMasters,
            onSaveBatch = { batch, onSuccess ->
                viewModel.saveShiftAttendanceBatch(batch, onSuccessCallback = onSuccess)
            },
            onDismiss = { showRosterDialog = false }
        )
    }

    if (showDtDialog) {
        MachineBreakdownFormDialog(
            initial = editingDt,
            forceResolve = forceResolveDt,
            todayStr = todayStr,
            fyShort = fyShort,
            reportedByName = session.member?.displayName ?: "Supervisor",
            allMachineDowntime = allMachineDowntime,
            prcs = prcs,
            machineOptions = machineOptions,
            departmentOptions = departmentOptions,
            idleReasonOptions = idleReasonOptions,
            onNavigateMaster = { label, dest, sub ->
                showDtDialog = false
                editingDt = null
                forceResolveDt = false
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = activeTab)
            },
            onSave = { rec, onSuccess ->
                viewModel.saveMachineDowntime(rec, onSuccessCallback = onSuccess)
            },
            onDismiss = {
                showDtDialog = false
                editingDt = null
                forceResolveDt = false
            }
        )
    }

    selectedAudit?.let { log ->
        AuditEventDetailDialog(
            log = log,
            onDismiss = { selectedAudit = null }
        )
    }
}
