package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.GvplUserCatalog
import com.example.data.ShiftMath
import com.example.data.UserMasterSection
import com.example.data.WorkspaceMember
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.theme.LocalGvplTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AndroidPermissionSubject(
    val key: String,
    val label: String,
    val subtitle: String,
    val employee: EmployeeRecord?,
    val member: WorkspaceMember?,
    val permissions: Map<String, String>
)

@Composable
fun EmployeeMasterFormDialog(
    initial: EmployeeRecord,
    configMasters: List<ConfigMasterRecord>,
    members: List<WorkspaceMember>,
    onDismiss: () -> Unit,
    onSave: (EmployeeRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    var empCode by remember { mutableStateOf(initial.empCode) }
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(initial.category.ifBlank { "Office Staff" }) }
    var department by remember { mutableStateOf(initial.department.ifBlank { "Administration" }) }
    var designation by remember { mutableStateOf(initial.designation.ifBlank { "Operator" }) }
    var phone by remember { mutableStateOf(initial.phone) }
    var emergencyContact by remember { mutableStateOf(initial.emergencyContact) }
    var email by remember { mutableStateOf(initial.email) }
    var joiningDate by remember { mutableStateOf(initial.joiningDate.ifBlank { today }) }
    var gender by remember { mutableStateOf(initial.gender.ifBlank { "Male" }) }
    var shift by remember { mutableStateOf(initial.shift.ifBlank { "Day Shift" }) }
    var address by remember { mutableStateOf(initial.address) }
    var linkedUid by remember { mutableStateOf(initial.linkedUid) }
    var role by remember { mutableStateOf(initial.role.ifBlank { "staff" }) }
    var active by remember { mutableStateOf(initial.active) }

    val categoryOptions = remember(configMasters, category) {
        val base = configMasters.filter { it.masterType == "USER_CATEGORY" }.map { it.name }.ifEmpty {
            listOf("Office Staff", "Worker", "Quality Inspector")
        }
        (listOf(category) + base).filter { it.isNotBlank() }.distinct()
    }
    val deptOptions = remember(configMasters, department) {
        val base = configMasters.filter { it.masterType == "DEPARTMENT" }.map { it.name }.ifEmpty {
            listOf("Administration", "Production", "Quality Control", "Store", "Purchase", "Sales", "Maintenance", "Dispatch")
        }
        (listOf(department) + base).filter { it.isNotBlank() }.distinct()
    }
    val desigOptions = remember(configMasters, designation) {
        val base = configMasters.filter { it.masterType == "DESIGNATION" }.map { it.name }.ifEmpty {
            listOf("Managing Director", "Production Supervisor", "QC Manager", "Sales Executive", "Purchase Executive", "Operator", "Helper", "Setter")
        }
        (listOf(designation) + base).filter { it.isNotBlank() }.distinct()
    }
    val shiftOptions = remember(configMasters, shift) {
        val base = configMasters.filter { it.masterType == "SHIFT" }.map { it.name }.ifEmpty {
            listOf("Day Shift", "Night Shift")
        }
        (listOf(shift) + base).filter { it.isNotBlank() }.distinct()
    }

    val memberLabels = remember(members) {
        listOf("Not Linked") + members.map { "${it.displayName.ifBlank { it.email }} (${it.email})" }
    }
    val selectedMemberLabel = remember(linkedUid, members) {
        members.firstOrNull { it.uid == linkedUid || it.id == linkedUid }
            ?.let { "${it.displayName.ifBlank { it.email }} (${it.email})" }
            ?: "Not Linked"
    }

    val canSave = empCode.isNotBlank() && name.isNotBlank() && department.isNotBlank() &&
        designation.isNotBlank() && phone.isNotBlank()

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Employee" else "Update Employee",
        confirmLabel = "Save",
        confirmEnabled = canSave,
        onDismiss = onDismiss,
        onConfirm = {
            val matchedByEmail = if (linkedUid.isBlank() && email.isNotBlank()) {
                members.firstOrNull { it.email.equals(email.trim(), ignoreCase = true) }?.uid.orEmpty()
            } else {
                linkedUid
            }
            onSave(
                initial.copy(
                    empCode = empCode.trim(),
                    name = name.trim(),
                    category = category.trim(),
                    department = department.trim(),
                    designation = designation.trim(),
                    shift = shift.trim(),
                    phone = phone.trim(),
                    emergencyContact = emergencyContact.trim(),
                    email = email.trim(),
                    joiningDate = joiningDate.trim(),
                    gender = gender,
                    address = address.trim(),
                    active = active,
                    linkedUid = matchedByEmail,
                    role = role
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(empCode, { empCode = it }, "Emp. Code *", modifier = Modifier.weight(0.85f))
            ErpTextField(name, { name = it }, "Employee Name *", modifier = Modifier.weight(1.35f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Emp Category", category, categoryOptions, { category = it }, modifier = Modifier.weight(1f))
            ErpDropdownField("Department *", department, deptOptions, { department = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Designation *", designation, desigOptions, { designation = it }, modifier = Modifier.weight(1f))
            ErpDropdownField("Shift", shift, shiftOptions, { shift = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(phone, { phone = it }, "Phone No. (Login ID) *", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
            ErpTextField(emergencyContact, { emergencyContact = it }, "Emergency Contact", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
        }
        ErpTextField(email, { email = it }, "Email ID", keyboardType = KeyboardType.Email)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(joiningDate, { joiningDate = it }, "Joining Date (YYYY-MM-DD)", modifier = Modifier.weight(1.1f))
            ErpDropdownField("Gender", gender, listOf("Male", "Female", "Other"), { gender = it }, modifier = Modifier.weight(0.9f))
        }
        ErpTextField(address, { address = it }, "Address", singleLine = false, minLines = 2)

        HorizontalDivider(color = t.border)
        Text(
            text = "Google Sign-In Cloud Link (Optional)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = t.accentPrimary
        )
        ErpDropdownField(
            label = "Linked Cloud Account",
            selectedValue = selectedMemberLabel,
            options = memberLabels,
            onSelect = { chosen ->
                if (chosen == "Not Linked") {
                    linkedUid = ""
                } else {
                    val found = members.firstOrNull { "${it.displayName.ifBlank { it.email }} (${it.email})" == chosen }
                    linkedUid = found?.uid.orEmpty()
                    if (found != null && email.isBlank()) email = found.email
                    if (found != null && found.role != "pending") role = found.role
                }
            }
        )
        ErpDropdownField("Default Cloud Role", role, listOf("staff", "operator", "qc", "manager", "viewer", "admin"), { role = it })

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Employee Active", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
            Switch(checked = active, onCheckedChange = { active = it })
        }
    }
}

@Composable
fun HrConfigFormDialog(
    section: UserMasterSection,
    initial: ConfigMasterRecord?,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val masterType = when (section) {
        UserMasterSection.USER_CATEGORY -> "USER_CATEGORY"
        UserMasterSection.DEPARTMENT -> "DEPARTMENT"
        UserMasterSection.DESIGNATION -> "DESIGNATION"
        else -> "SHIFT"
    }
    val titleName = when (section) {
        UserMasterSection.USER_CATEGORY -> "User Category"
        UserMasterSection.DEPARTMENT -> "Department"
        UserMasterSection.DESIGNATION -> "Designation"
        else -> "Shift"
    }

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var overTime by remember { mutableStateOf(if (initial?.flagA == true) "Yes" else "No") }
    var remark by remember { mutableStateOf(initial?.details.orEmpty()) }
    var startTime by remember { mutableStateOf(initial?.entryType.orEmpty().ifBlank { "08:00" }) }
    var endTime by remember { mutableStateOf(initial?.calcType.orEmpty().ifBlank { "20:00" }) }
    var lunchStart by remember { mutableStateOf(initial?.calcOn.orEmpty().ifBlank { "13:00" }) }
    var lunchEnd by remember { mutableStateOf(initial?.amountEffect.orEmpty().ifBlank { "14:00" }) }

    val shiftMetrics = remember(startTime, endTime, lunchStart, lunchEnd) {
        ShiftMath.compute(startTime, endTime, lunchStart, lunchEnd)
    }

    val canSave = name.isNotBlank() && (masterType != "SHIFT" || shiftMetrics.isValid)

    ErpFormDialog(
        title = "${if (initial == null) "Add" else "Edit"} $titleName",
        confirmLabel = "Save",
        confirmEnabled = canSave,
        onDismiss = onDismiss,
        onConfirm = {
            val base = initial ?: ConfigMasterRecord(
                masterType = masterType,
                code = "${masterType.take(4)}-${System.currentTimeMillis().toString().takeLast(4)}"
            )
            onSave(
                base.copy(
                    masterType = masterType,
                    name = name.trim(),
                    subtitle = if (masterType == "SHIFT") shiftMetrics.shiftHourText else "",
                    status = "ACTIVE",
                    numericA = if (masterType == "SHIFT") shiftMetrics.shiftMinutes.toDouble() else 0.0,
                    numericB = if (masterType == "SHIFT") shiftMetrics.lunchMinutes.toDouble() else 0.0,
                    numericC = if (masterType == "SHIFT") shiftMetrics.productionMinutes.toDouble() else 0.0,
                    flagA = if (masterType == "USER_CATEGORY") overTime == "Yes" else false,
                    refCode = if (masterType == "SHIFT") shiftMetrics.productionTimeText else "",
                    ledgerName = if (masterType == "SHIFT") shiftMetrics.lunchTimeText else "",
                    entryType = if (masterType == "SHIFT") startTime.trim() else "",
                    calcType = if (masterType == "SHIFT") endTime.trim() else "",
                    calcOn = if (masterType == "SHIFT") lunchStart.trim() else "",
                    amountEffect = if (masterType == "SHIFT") lunchEnd.trim() else "",
                    details = when (masterType) {
                        "USER_CATEGORY" -> "Overtime: $overTime"
                        "SHIFT" -> "${startTime.trim()} to ${endTime.trim()} (Lunch ${lunchStart.trim()}-${lunchEnd.trim()})"
                        else -> remark.trim()
                    }
                )
            )
        }
    ) {
        when (section) {
            UserMasterSection.USER_CATEGORY -> {
                ErpTextField(name, { name = it }, "Category Name *", placeholder = "e.g. Office Staff, Worker")
                ErpDropdownField("Over Time", overTime, listOf("No", "Yes"), { overTime = it })
            }
            UserMasterSection.DEPARTMENT, UserMasterSection.DESIGNATION -> {
                ErpTextField(name, { name = it }, "$titleName Name *")
                ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
            }
            else -> {
                ErpTextField(name, { name = it }, "Shift Name *", placeholder = "e.g. Day Shift, Night Shift")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(startTime, { startTime = it }, "Shift Start (HH:mm) *", placeholder = "08:00", modifier = Modifier.weight(1f))
                    ErpTextField(endTime, { endTime = it }, "Shift End (HH:mm) *", placeholder = "20:00", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(lunchStart, { lunchStart = it }, "Lunch Start (HH:mm) *", placeholder = "13:00", modifier = Modifier.weight(1f))
                    ErpTextField(lunchEnd, { lunchEnd = it }, "Lunch End (HH:mm) *", placeholder = "14:00", modifier = Modifier.weight(1f))
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Auto-Calculated 24-Hour Shift Durations",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetricPill("Shift Hour", shiftMetrics.shiftHourText, t.textPrimary, Modifier.weight(1f))
                            MetricPill("Lunch", shiftMetrics.lunchTimeText, t.warningInk, Modifier.weight(1f))
                            MetricPill("Production", shiftMetrics.productionTimeText, t.successInk, Modifier.weight(1f))
                        }
                        if (!shiftMetrics.isValid && shiftMetrics.error != null) {
                            Text(shiftMetrics.error, style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CopyPermissionDialog(
    subjects: List<AndroidPermissionSubject>,
    defaultFromKey: String,
    onDismiss: () -> Unit,
    onCopy: (from: AndroidPermissionSubject, to: AndroidPermissionSubject) -> Unit
) {
    val t = LocalGvplTheme.current
    val labels = remember(subjects) { subjects.map { "${it.label} (${it.subtitle})" } }
    var fromLabel by remember(defaultFromKey, subjects) {
        val found = subjects.firstOrNull { it.key == defaultFromKey } ?: subjects.firstOrNull()
        mutableStateOf(found?.let { "${it.label} (${it.subtitle})" }.orEmpty())
    }
    var toLabel by remember { mutableStateOf("") }

    val fromSubj = subjects.firstOrNull { "${it.label} (${it.subtitle})" == fromLabel }
    val toSubj = subjects.firstOrNull { "${it.label} (${it.subtitle})" == toLabel }
    val counts = remember(fromSubj) { GvplUserCatalog.countGranted(fromSubj?.permissions.orEmpty()) }

    ErpFormDialog(
        title = "Copy Permission",
        confirmLabel = "Copy & Save",
        confirmEnabled = fromSubj != null && toSubj != null && fromSubj.key != toSubj.key,
        onDismiss = onDismiss,
        onConfirm = {
            if (fromSubj != null && toSubj != null) onCopy(fromSubj, toSubj)
        }
    ) {
        ErpDropdownField("From User *", fromLabel, labels, { fromLabel = it })
        ErpDropdownField("To User *", toLabel.ifBlank { "Select Target User" }, labels, { toLabel = it })
        if (fromSubj != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Will copy ${counts.first} General page rules and ${counts.second} Report permissions from ${fromSubj.label}.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
    }
}

@Composable
fun QuickMemberRoleDialog(
    member: WorkspaceMember,
    onDismiss: () -> Unit,
    onSave: (role: String, active: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    var role by remember { mutableStateOf(if (member.role == "pending") "staff" else member.role) }
    var active by remember { mutableStateOf(if (member.role == "pending") true else member.active) }

    ErpFormDialog(
        title = "Cloud Access: ${member.displayName.ifBlank { member.email }}",
        confirmLabel = "Save Access",
        onDismiss = onDismiss,
        onConfirm = { onSave(role, active) }
    ) {
        ErpDropdownField("Workspace Role", role, listOf("admin", "manager", "staff", "operator", "qc", "viewer"), { role = it })
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Approve & Activate Cloud Access", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
            Switch(checked = active, onCheckedChange = { active = it })
        }
        Text(
            text = "Tip: Use the User Permission tab for granular 71-page + 26-report access control.",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
    }
}
