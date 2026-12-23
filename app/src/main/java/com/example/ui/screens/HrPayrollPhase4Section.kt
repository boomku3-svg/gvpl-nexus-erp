package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CompanyInfo
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseEngines
import com.example.data.PayrollRecord
import com.example.data.Phase4Engines
import com.example.data.ProcessLogRecord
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
import com.example.ui.components.SearchableOption
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HrPayrollPhase4Section(
    payrollRecords: List<PayrollRecord>,
    employees: List<EmployeeRecord>,
    processLogs: List<ProcessLogRecord>,
    company: CompanyInfo?,
    isAdmin: Boolean,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    canDelete: Boolean,
    onAutoGenerateMonth: (String) -> Unit,
    onSavePayroll: (PayrollRecord) -> Unit,
    onDeletePayroll: (PayrollRecord) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var subTab by remember { mutableStateOf("SLIPS") }
    var monthKey by remember { mutableStateOf(Phase4Engines.currentMonthKey()) }
    var search by remember { mutableStateOf("") }

    var editingRec by remember { mutableStateOf<PayrollRecord?>(null) }
    var dialogMode by remember { mutableStateOf<String?>(null) }

    val slips = remember(payrollRecords, monthKey, search) {
        val q = search.trim()
        payrollRecords.filter {
            it.recordType == "PAYROLL_SLIP" &&
                (monthKey.isBlank() || monthKey.equals("ALL", true) || it.monthKey == monthKey.trim()) &&
                (q.isBlank() || it.employeeName.contains(q, true) || it.empCode.contains(q, true) || it.docNo.contains(q, true))
        }
    }
    val upads = remember(payrollRecords, search) {
        val q = search.trim()
        payrollRecords.filter {
            it.recordType == "ADVANCE_UPAD" &&
                (q.isBlank() || it.employeeName.contains(q, true) || it.empCode.contains(q, true) || it.docNo.contains(q, true))
        }
    }
    val leaves = remember(payrollRecords, search) {
        val q = search.trim()
        payrollRecords.filter {
            it.recordType == "LEAVE_ENTRY" &&
                (q.isBlank() || it.employeeName.contains(q, true) || it.leaveType.contains(q, true) || it.docNo.contains(q, true))
        }
    }
    val holidays = remember(payrollRecords, search) {
        val q = search.trim()
        payrollRecords.filter {
            it.recordType == "HOLIDAY" &&
                (q.isBlank() || it.remark.contains(q, true) || it.recordDate.contains(q, true) || it.docNo.contains(q, true))
        }
    }
    val operatorRows = remember(processLogs, search) {
        val q = search.trim()
        val all = EnterpriseEngines.computeOperatorEfficiency(processLogs)
        if (q.isBlank()) all else all.filter { it.operatorName.contains(q, true) || it.primaryMachine.contains(q, true) }
    }

    val empOptions = remember(employees) {
        employees.filter { it.active }.map {
            SearchableOption(
                value = it.name,
                label = it.name,
                sublabel = "${it.empCode} | ${it.department.ifBlank { it.designation }}"
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilterChipStrip(
            options = listOf(
                "SLIPS" to "Salary Slips (${slips.size})",
                "UPAD" to "Upad / Advance (${upads.size})",
                "LEAVES" to "Leaves (${leaves.size})",
                "HOLIDAYS" to "Holidays (${holidays.size})",
                "EFFICIENCY" to "Operator Efficiency (${operatorRows.size})"
            ),
            selectedKey = subTab,
            onSelect = {
                subTab = it
                search = ""
            },
            testTagPrefix = "hr_phase4_tab"
        )

        when (subTab) {
            "SLIPS" -> {
                val totalNet = slips.sumOf { it.netPayable }
                val totalGross = slips.sumOf { it.grossSalary }
                val totalStat = slips.sumOf { it.pfAmount + it.esicAmount + it.ptAmount }
                val totalUpadDed = slips.sumOf { it.advanceDeducted }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        title = "Net Payroll Payable",
                        value = "INR ${Phase4Engines.fmtInr(totalNet)}",
                        subtitle = "${slips.size} slip(s) • Gross ${Phase4Engines.fmtInr(totalGross)}",
                        icon = GvplIcons.AttendanceLog,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "PF + ESIC + PT / Upad",
                        value = "INR ${Phase4Engines.fmtInr(totalStat)}",
                        subtitle = "Upad recovered: INR ${Phase4Engines.fmtInr(totalUpadDed)}",
                        icon = GvplIcons.AuditHistory,
                        accentColor = t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                }

                GvplCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ErpTextField(
                                value = monthKey,
                                onValueChange = { monthKey = it },
                                label = "Payroll Month (YYYY-MM or ALL)",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canWrite) {
                                Button(
                                    onClick = {
                                        val mk = monthKey.trim().takeUnless { it.isBlank() || it.equals("ALL", true) }
                                            ?: Phase4Engines.currentMonthKey()
                                        onAutoGenerateMonth(mk)
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hr_auto_generate_payroll_btn")
                                ) {
                                    Text("Auto-Generate Monthly Slips")
                                }
                                OutlinedButton(
                                    onClick = {
                                        editingRec = null
                                        dialogMode = "PAYROLL_SLIP"
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hr_manual_slip_btn")
                                ) {
                                    Text("+ Manual Slip")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val mk = if (monthKey.equals("ALL", true)) "" else monthKey.trim()
                                    val csv = Phase4Engines.buildMiracleSalaryJournalCsv(payrollRecords, mk)
                                    ShareAndLabelService.shareTextFile(
                                        context = context,
                                        fileName = "Miracle_Salary_Journal_${mk.ifBlank { "ALL" }}.csv",
                                        mimeType = "text/csv",
                                        content = csv,
                                        subject = "GVPL Miracle Salary Journal ($mk)"
                                    )
                                    onShowMessage("Exported Miracle Salary Journal CSV")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("hr_export_miracle_salary_btn")
                            ) {
                                Text("Export Miracle Salary CSV")
                            }
                        }
                    }
                }

                SectionToolbar(
                    title = "Monthly Salary Slips (OT + Upad + PF/ESIC/PT)",
                    subtitle = "Calculated from Shift Attendance, 1.5x OT, open Upad advances, EPF 12%, ESIC 0.75%, and Gujarat PT",
                    searchQuery = search,
                    onSearchChange = { search = it },
                    testTagPrefix = "hr_slips"
                )

                if (slips.isEmpty()) {
                    EmptyStateCard(
                        title = "No Salary Slips for ${monthKey.ifBlank { "Selection" }}",
                        subtitle = "Tap Auto-Generate Monthly Slips to calculate Present, OT, Upad deduction, PF & ESIC for all active staff."
                    )
                } else {
                    slips.forEach { slip ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${slip.docNo} • ${slip.monthKey}", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text("${slip.employeeName} (${slip.empCode})", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(
                                    label = slip.status,
                                    tone = when (slip.status) {
                                        "PAID" -> BadgeTone.SUCCESS
                                        "APPROVED" -> BadgeTone.INFO
                                        else -> BadgeTone.WARNING
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Attendance / OT", "P: ${slip.presentDays}d | A: ${slip.absentDays}d | L: ${slip.leaveDays}d | OT: ${slip.otHours}h", isMono = true)
                            KeyValueLine("Earnings", "Basic INR ${Phase4Engines.fmtInr(slip.basicSalary)} + OT INR ${Phase4Engines.fmtInr(slip.otAmount)} + Allow INR ${Phase4Engines.fmtInr(slip.allowances)} = Gross INR ${Phase4Engines.fmtInr(slip.grossSalary)}", isMono = true)
                            KeyValueLine("Deductions", "PF INR ${Phase4Engines.fmtInr(slip.pfAmount)} | ESIC INR ${Phase4Engines.fmtInr(slip.esicAmount)} | PT INR ${Phase4Engines.fmtInr(slip.ptAmount)} | Upad INR ${Phase4Engines.fmtInr(slip.advanceDeducted)}", isMono = true)
                            KeyValueLine("Net Payable", "INR ${Phase4Engines.fmtInr(slip.netPayable)} (${slip.paymentMode})", isMono = true)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { ShareAndLabelService.printPayslipPdf(context, company, slip) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hr_print_payslip_${slip.id}")
                                ) {
                                    Text("Print Payslip PDF")
                                }
                                if (canModify && slip.status != "PAID") {
                                    Button(
                                        onClick = { onSavePayroll(slip.copy(status = "PAID", paymentRef = "NEFT-${Phase4Engines.todayStr()}")) },
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("hr_mark_paid_${slip.id}")
                                    ) {
                                        Text("Mark Paid")
                                    }
                                }
                                if (canModify) {
                                    OutlinedButton(
                                        onClick = {
                                            editingRec = slip
                                            dialogMode = "PAYROLL_SLIP"
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("hr_edit_slip_${slip.id}")
                                    ) {
                                        Text("Edit")
                                    }
                                }
                                if (canDelete) {
                                    OutlinedButton(
                                        onClick = { onDeletePayroll(slip) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("hr_delete_slip_${slip.id}")
                                    ) {
                                        Text("Delete", color = t.dangerInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "UPAD" -> {
                val totalOpenUpad = upads.filter { it.status != "SETTLED" }.sumOf { (it.advanceAmount - it.advanceDeducted).coerceAtLeast(0.0) }
                SectionToolbar(
                    title = "Worker Upad / Salary Advance Ledger",
                    subtitle = "Outstanding recoverable Upad balance: INR ${Phase4Engines.fmtInr(totalOpenUpad)}",
                    searchQuery = search,
                    onSearchChange = { search = it },
                    addButtonLabel = if (canWrite) "Issue Upad" else null,
                    onAddClick = {
                        editingRec = null
                        dialogMode = "ADVANCE_UPAD"
                    },
                    testTagPrefix = "hr_upad"
                )
                if (upads.isEmpty()) {
                    EmptyStateCard(
                        title = "No Upad / Advances Recorded",
                        subtitle = "Log worker salary advances here. Monthly payroll auto-deducts open Upad balances."
                    )
                } else {
                    upads.forEach { rec ->
                        val remaining = (rec.advanceAmount - rec.advanceDeducted).coerceAtLeast(0.0)
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${rec.docNo} • ${rec.recordDate}", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text("${rec.employeeName} (${rec.empCode})", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(rec.status, if (rec.status == "SETTLED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Advance / Deducted / Balance", "INR ${Phase4Engines.fmtInr(rec.advanceAmount)} / INR ${Phase4Engines.fmtInr(rec.advanceDeducted)} / Bal INR ${Phase4Engines.fmtInr(remaining)}", isMono = true)
                            if (rec.remark.isNotBlank()) KeyValueLine("Remark", rec.remark)
                            if ((canModify && rec.status != "SETTLED") || canDelete) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (canModify && rec.status != "SETTLED") {
                                        OutlinedButton(
                                            onClick = { onSavePayroll(rec.copy(status = "SETTLED", advanceDeducted = rec.advanceAmount)) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("hr_settle_upad_${rec.id}")
                                        ) {
                                            Text("Mark Settled")
                                        }
                                    }
                                    if (canDelete) {
                                        OutlinedButton(
                                            onClick = { onDeletePayroll(rec) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("hr_delete_upad_${rec.id}")
                                        ) {
                                            Text("Delete", color = t.dangerInk)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "LEAVES" -> {
                SectionToolbar(
                    title = "Employee Leave Requests & Approvals",
                    subtitle = "Approved CL / SL / EL days feed directly into Monthly Payroll calculations",
                    searchQuery = search,
                    onSearchChange = { search = it },
                    addButtonLabel = if (canWrite) "Apply Leave" else null,
                    onAddClick = {
                        editingRec = null
                        dialogMode = "LEAVE_ENTRY"
                    },
                    testTagPrefix = "hr_leaves"
                )
                if (leaves.isEmpty()) {
                    EmptyStateCard(
                        title = "No Leave Entries Yet",
                        subtitle = "Staff can submit CL, SL, EL, or LWP requests for supervisor/Admin approval."
                    )
                } else {
                    leaves.forEach { rec ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${rec.docNo} • ${rec.leaveType} (${rec.leaveDays}d)", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text("${rec.employeeName} (${rec.department})", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(
                                    label = rec.status,
                                    tone = when (rec.status) {
                                        "APPROVED" -> BadgeTone.SUCCESS
                                        "REJECTED" -> BadgeTone.DANGER
                                        else -> BadgeTone.WARNING
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Leave Dates", "${rec.fromDate} to ${rec.toDate} (Month: ${rec.monthKey})", isMono = true)
                            if (rec.remark.isNotBlank()) KeyValueLine("Reason", rec.remark)
                            if ((isAdmin && rec.status == "PENDING") || canDelete) {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isAdmin && rec.status == "PENDING") {
                                        Button(
                                            onClick = { onSavePayroll(rec.copy(status = "APPROVED")) },
                                            colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("hr_approve_leave_${rec.id}")
                                        ) {
                                            Text("Approve Leave")
                                        }
                                        OutlinedButton(
                                            onClick = { onSavePayroll(rec.copy(status = "REJECTED")) },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("hr_reject_leave_${rec.id}")
                                        ) {
                                            Text("Reject", color = t.dangerInk)
                                        }
                                    }
                                    if (canDelete) {
                                        OutlinedButton(
                                            onClick = { onDeletePayroll(rec) },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("hr_delete_leave_${rec.id}")
                                        ) {
                                            Text("Delete", color = t.dangerInk)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "HOLIDAYS" -> {
                SectionToolbar(
                    title = "GVPL Plant Holiday Calendar",
                    subtitle = "Declared paid holidays & factory maintenance shutdown dates",
                    searchQuery = search,
                    onSearchChange = { search = it },
                    addButtonLabel = if (isAdmin || canWrite) "Add Holiday" else null,
                    onAddClick = {
                        editingRec = null
                        dialogMode = "HOLIDAY"
                    },
                    testTagPrefix = "hr_holidays"
                )
                if (holidays.isEmpty()) {
                    EmptyStateCard(
                        title = "No Holidays Configured",
                        subtitle = "Add annual Gujarat/National plant holidays (Diwali, Uttarayan, Republic Day, Independence Day)."
                    )
                } else {
                    holidays.forEach { rec ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.recordDate, style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(rec.remark.ifBlank { rec.employeeName.ifBlank { "Plant Holiday" } }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(rec.department.ifBlank { "ALL PLANT" }, BadgeTone.INFO)
                            }
                            if (canDelete) {
                                Spacer(Modifier.height(6.dp))
                                OutlinedButton(onClick = { onDeletePayroll(rec) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Remove", color = t.dangerInk)
                                }
                            }
                        }
                    }
                }
            }

            "EFFICIENCY" -> {
                SectionToolbar(
                    title = "Operator Efficiency Leaderboard",
                    subtitle = "Ranked by Accepted Qty from shop-floor Production Process Logs (Yield % vs Rejection %)",
                    searchQuery = search,
                    onSearchChange = { search = it },
                    testTagPrefix = "hr_efficiency"
                )
                if (operatorRows.isEmpty()) {
                    EmptyStateCard(
                        title = "No Shop-Floor Operator Logs Yet",
                        subtitle = "Log production quantities in Production QR Workbench to populate operator efficiency rankings."
                    )
                } else {
                    operatorRows.forEachIndexed { idx, op ->
                        GvplCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("#${idx + 1}  ${op.operatorName}", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text("Primary Machine: ${op.primaryMachine} | Logs: ${op.logCount}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                StatusBadge(
                                    label = "Yield ${String.format(Locale.US, "%.1f", op.qualityYieldPct)}%",
                                    tone = when {
                                        op.qualityYieldPct >= 97.0 -> BadgeTone.SUCCESS
                                        op.qualityYieldPct >= 92.0 -> BadgeTone.WARNING
                                        else -> BadgeTone.DANGER
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine(
                                "Accepted / Rejected / Total",
                                "${String.format(Locale.US, "%.0f", op.acceptedQty)} OK / ${String.format(Locale.US, "%.0f", op.rejectedQty)} Rej (${String.format(Locale.US, "%.1f", op.rejectionPct)}%) / ${String.format(Locale.US, "%.0f", op.totalProduced)} Total",
                                isMono = true
                            )
                        }
                    }
                }
            }
        }
    }

    dialogMode?.let { mode ->
        HrPayrollRecordDialog(
            recordType = mode,
            initial = editingRec,
            defaultMonthKey = monthKey.takeUnless { it.equals("ALL", true) } ?: Phase4Engines.currentMonthKey(),
            empOptions = empOptions,
            employees = employees,
            onSave = { rec ->
                onSavePayroll(rec)
                dialogMode = null
                editingRec = null
            },
            onDismiss = {
                dialogMode = null
                editingRec = null
            }
        )
    }
}

@Composable
private fun HrPayrollRecordDialog(
    recordType: String,
    initial: PayrollRecord?,
    defaultMonthKey: String,
    empOptions: List<SearchableOption>,
    employees: List<EmployeeRecord>,
    onSave: (PayrollRecord) -> Unit,
    onDismiss: () -> Unit
) {
    var employeeName by remember { mutableStateOf(initial?.employeeName ?: "") }
    var empCode by remember { mutableStateOf(initial?.empCode ?: "") }
    var department by remember { mutableStateOf(initial?.department ?: "Production") }
    var monthKey by remember { mutableStateOf(initial?.monthKey?.ifBlank { defaultMonthKey } ?: defaultMonthKey) }
    var recordDate by remember { mutableStateOf(initial?.recordDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var presentDays by remember { mutableStateOf((initial?.presentDays ?: 26.0).toString()) }
    var absentDays by remember { mutableStateOf((initial?.absentDays ?: 0.0).toString()) }
    var otHours by remember { mutableStateOf((initial?.otHours ?: 0.0).toString()) }
    var basicSalary by remember { mutableStateOf((initial?.basicSalary ?: 18000.0).toString()) }
    var otAmount by remember { mutableStateOf((initial?.otAmount ?: 0.0).toString()) }
    var allowances by remember { mutableStateOf((initial?.allowances ?: 1800.0).toString()) }
    var advanceAmount by remember { mutableStateOf((initial?.advanceAmount ?: 0.0).toString()) }
    var advanceDeducted by remember { mutableStateOf((initial?.advanceDeducted ?: 0.0).toString()) }
    var pfAmount by remember { mutableStateOf((initial?.pfAmount ?: 1800.0).toString()) }
    var esicAmount by remember { mutableStateOf((initial?.esicAmount ?: 0.0).toString()) }
    var ptAmount by remember { mutableStateOf((initial?.ptAmount ?: 200.0).toString()) }
    var leaveType by remember { mutableStateOf(initial?.leaveType?.ifBlank { "CL" } ?: "CL") }
    var fromDate by remember { mutableStateOf(initial?.fromDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var toDate by remember { mutableStateOf(initial?.toDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var leaveDays by remember { mutableStateOf((initial?.leaveDays ?: 1.0).toString()) }
    var paymentMode by remember { mutableStateOf(initial?.paymentMode?.ifBlank { "BANK" } ?: "BANK") }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }

    val title = when (recordType) {
        "ADVANCE_UPAD" -> "Issue Employee Upad / Advance"
        "LEAVE_ENTRY" -> "Submit Leave Request"
        "HOLIDAY" -> "Add Factory Holiday"
        else -> if (initial == null) "Manual Salary Slip" else "Edit Salary Slip (${initial.docNo})"
    }

    val basicNum = basicSalary.toDoubleOrNull() ?: 0.0
    val otNum = otAmount.toDoubleOrNull() ?: 0.0
    val allowNum = allowances.toDoubleOrNull() ?: 0.0
    val grossCalc = basicNum + otNum + allowNum
    val dedCalc = (pfAmount.toDoubleOrNull() ?: 0.0) +
        (esicAmount.toDoubleOrNull() ?: 0.0) +
        (ptAmount.toDoubleOrNull() ?: 0.0) +
        (advanceDeducted.toDoubleOrNull() ?: 0.0)
    val netCalc = (grossCalc - dedCalc).coerceAtLeast(0.0)

    ErpFormDialog(
        title = title,
        onDismiss = onDismiss,
        confirmEnabled = if (recordType == "HOLIDAY") remark.isNotBlank() && recordDate.isNotBlank() else employeeName.isNotBlank(),
        onConfirm = {
            val base = initial ?: PayrollRecord(recordType = recordType)
            val saved = when (recordType) {
                "ADVANCE_UPAD" -> base.copy(
                    recordType = recordType,
                    monthKey = monthKey.trim(),
                    recordDate = recordDate.trim(),
                    empCode = empCode.trim(),
                    employeeName = employeeName.trim(),
                    department = department.trim(),
                    advanceAmount = advanceAmount.toDoubleOrNull() ?: 0.0,
                    advanceDeducted = advanceDeducted.toDoubleOrNull() ?: 0.0,
                    paymentMode = paymentMode,
                    status = initial?.status?.ifBlank { "OPEN" } ?: "OPEN",
                    remark = remark.trim()
                )
                "LEAVE_ENTRY" -> base.copy(
                    recordType = recordType,
                    monthKey = monthKey.trim(),
                    recordDate = recordDate.trim(),
                    empCode = empCode.trim(),
                    employeeName = employeeName.trim(),
                    department = department.trim(),
                    leaveType = leaveType,
                    fromDate = fromDate.trim(),
                    toDate = toDate.trim(),
                    leaveDays = leaveDays.toDoubleOrNull() ?: 1.0,
                    status = initial?.status?.ifBlank { "PENDING" } ?: "PENDING",
                    remark = remark.trim()
                )
                "HOLIDAY" -> base.copy(
                    recordType = recordType,
                    monthKey = monthKey.trim(),
                    recordDate = recordDate.trim(),
                    employeeName = remark.trim(),
                    department = department.trim().ifBlank { "ALL PLANT" },
                    status = "DECLARED",
                    remark = remark.trim()
                )
                else -> base.copy(
                    recordType = "PAYROLL_SLIP",
                    monthKey = monthKey.trim(),
                    recordDate = recordDate.trim(),
                    empCode = empCode.trim(),
                    employeeName = employeeName.trim(),
                    department = department.trim(),
                    presentDays = presentDays.toDoubleOrNull() ?: 26.0,
                    absentDays = absentDays.toDoubleOrNull() ?: 0.0,
                    otHours = otHours.toDoubleOrNull() ?: 0.0,
                    basicSalary = basicNum,
                    otAmount = otNum,
                    allowances = allowNum,
                    grossSalary = grossCalc,
                    advanceDeducted = advanceDeducted.toDoubleOrNull() ?: 0.0,
                    pfAmount = pfAmount.toDoubleOrNull() ?: 0.0,
                    esicAmount = esicAmount.toDoubleOrNull() ?: 0.0,
                    ptAmount = ptAmount.toDoubleOrNull() ?: 0.0,
                    netPayable = netCalc,
                    paymentMode = paymentMode,
                    status = initial?.status?.ifBlank { "GENERATED" } ?: "GENERATED",
                    remark = remark.trim()
                )
            }
            onSave(saved)
        }
    ) {
        if (recordType != "HOLIDAY") {
            ErpSearchableDropdownField(
                label = "Employee *",
                selectedValue = employeeName,
                options = empOptions,
                onSelect = { chosen ->
                    employeeName = chosen
                    employees.firstOrNull { it.name.equals(chosen, true) }?.let { e ->
                        empCode = e.empCode
                        department = e.department.ifBlank { "Production" }
                    }
                },
                allowCustom = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(empCode, { empCode = it }, "Emp Code", modifier = Modifier.weight(0.9f))
                ErpTextField(monthKey, { monthKey = it }, "Month (YYYY-MM)", modifier = Modifier.weight(1.1f))
            }
        }
        when (recordType) {
            "PAYROLL_SLIP" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(presentDays, { presentDays = it }, "Present Days", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(absentDays, { absentDays = it }, "Absent", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(otHours, { otHours = it }, "OT Hrs", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(basicSalary, { basicSalary = it }, "Earned Basic", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(otAmount, { otAmount = it }, "OT Pay", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(allowances, { allowances = it }, "Allowances", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(pfAmount, { pfAmount = it }, "EPF (12%)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(esicAmount, { esicAmount = it }, "ESIC (0.75%)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(ptAmount, { ptAmount = it }, "PT (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(advanceDeducted, { advanceDeducted = it }, "Upad Deducted", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpDropdownField("Payment Mode", paymentMode, listOf("BANK", "CASH", "CHEQUE", "UPI"), { paymentMode = it }, modifier = Modifier.weight(1f))
                }
                Surface(shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, LocalGvplTheme.current.border), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Gross: INR ${Phase4Engines.fmtInr(grossCalc)} | Deductions: INR ${Phase4Engines.fmtInr(dedCalc)} | Net Payable: INR ${Phase4Engines.fmtInr(netCalc)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            "ADVANCE_UPAD" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(advanceAmount, { advanceAmount = it }, "Advance / Upad Amount (INR) *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpDropdownField("Mode", paymentMode, listOf("CASH", "BANK", "UPI"), { paymentMode = it }, modifier = Modifier.weight(0.8f))
                }
                ErpTextField(recordDate, { recordDate = it }, "Issue Date (dd-MM-yyyy)")
            }
            "LEAVE_ENTRY" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Leave Type", leaveType, listOf("CL", "SL", "EL", "LWP"), { leaveType = it }, modifier = Modifier.weight(1f))
                    ErpTextField(leaveDays, { leaveDays = it }, "Days", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.8f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(fromDate, { fromDate = it }, "From Date", modifier = Modifier.weight(1f))
                    ErpTextField(toDate, { toDate = it }, "To Date", modifier = Modifier.weight(1f))
                }
            }
            "HOLIDAY" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(recordDate, { recordDate = it }, "Holiday Date (dd-MM-yyyy) *", modifier = Modifier.weight(1f))
                    ErpTextField(department, { department = it }, "Applicable Dept", modifier = Modifier.weight(1f))
                }
            }
        }
        ErpTextField(remark, { remark = it }, if (recordType == "HOLIDAY") "Holiday Name / Occasion *" else "Remark / Reason")
    }
}
