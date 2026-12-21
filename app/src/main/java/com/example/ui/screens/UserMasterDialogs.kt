package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.GvplUserCatalog
import com.example.data.UserMasterSection
import com.example.data.UserValidation
import com.example.data.WorkspaceMember
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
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
    existingEmployees: List<EmployeeRecord> = emptyList(),
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (EmployeeRecord, syncLinkedMember: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val isNew = initial.id.isBlank()

    var empCode by remember { mutableStateOf(initial.empCode) }
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(if (isNew) initial.category.ifBlank { "Office Staff" } else initial.category) }
    var department by remember { mutableStateOf(if (isNew) initial.department.ifBlank { "Administration" } else initial.department) }
    var designation by remember { mutableStateOf(if (isNew) initial.designation.ifBlank { "Operator" } else initial.designation) }
    var phone by remember { mutableStateOf(initial.phone) }
    var emergencyContact by remember { mutableStateOf(initial.emergencyContact) }
    var email by remember { mutableStateOf(initial.email) }
    var joiningDate by remember { mutableStateOf(if (isNew) initial.joiningDate.ifBlank { today } else initial.joiningDate) }
    var gender by remember { mutableStateOf(initial.gender.ifBlank { "Male" }) }
    var shift by remember { mutableStateOf(if (isNew) initial.shift.ifBlank { "Day Shift" } else initial.shift) }
    var address by remember { mutableStateOf(initial.address) }
    var linkedUid by remember { mutableStateOf(initial.linkedUid) }
    var role by remember { mutableStateOf(initial.role.ifBlank { "staff" }) }
    var active by remember { mutableStateOf(initial.active) }
    var pendingSyncChoice by remember { mutableStateOf<Pair<EmployeeRecord, WorkspaceMember>?>(null) }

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

    val draft = remember(
        initial, empCode, name, category, department, designation, shift,
        phone, emergencyContact, email, joiningDate, gender, address, active, linkedUid, role
    ) {
        initial.copy(
            empCode = empCode,
            name = name,
            category = category,
            department = department,
            designation = designation,
            shift = shift,
            phone = phone,
            emergencyContact = emergencyContact,
            email = email,
            joiningDate = joiningDate,
            gender = gender,
            address = address,
            active = active,
            linkedUid = linkedUid,
            role = role
        )
    }

    val validation = remember(draft, existingEmployees, members) {
        UserValidation.validateAndNormalizeEmployee(draft, existingEmployees, members)
    }

    ErpFormDialog(
        title = if (isNew) "Add Employee" else "Update Employee",
        confirmLabel = "Save",
        confirmEnabled = validation.isValid && pendingSyncChoice == null,
        onDismiss = onDismiss,
        onConfirm = {
            if (!validation.isValid) return@ErpFormDialog
            val normalized = validation.normalized
            val linkedMember = UserValidation.findLinkedMember(normalized, members)
            if (linkedMember != null) {
                val drift = UserValidation.evaluateSyncDrift(
                    emp = normalized,
                    member = linkedMember,
                    overrideEmpRole = normalized.role,
                    overrideEmpActive = normalized.active,
                    overrideEmpPerms = normalized.permissions
                )
                if (drift.hasDrift) {
                    pendingSyncChoice = normalized to linkedMember
                    return@ErpFormDialog
                }
            }
            onSave(normalized, true)
        }
    ) {
        val pending = pendingSyncChoice
        if (pending != null) {
            val (normEmp, linkedMem) = pending
            val drift = UserValidation.evaluateSyncDrift(
                emp = normEmp,
                member = linkedMem,
                overrideEmpRole = normEmp.role,
                overrideEmpActive = normEmp.active,
                overrideEmpPerms = normEmp.permissions
            )
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("emp_sync_overwrite_banner"),
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningInk)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Linked Cloud Account Differs",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.warningInk
                    )
                    Text(
                        text = "${linkedMem.displayName.ifBlank { linkedMem.email }} (${linkedMem.email}): ${drift.summary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    Text(
                        text = "Choose whether to overwrite the Google Cloud account with this employee's role/status or keep existing cloud rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                pendingSyncChoice = null
                                onSave(normEmp, true)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emp_sync_to_cloud_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                        ) {
                            Text("Sync to Cloud", color = Color.White, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                pendingSyncChoice = null
                                onSave(normEmp, false)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emp_keep_cloud_btn"),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.accentPrimary)
                        ) {
                            Text("Keep Cloud Rules", color = t.accentPrimary, maxLines = 1)
                        }
                    }
                    TextButton(
                        onClick = { pendingSyncChoice = null },
                        modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }

        if (validation.hardErrors.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("emp_validation_errors"),
                shape = RoundedCornerShape(8.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerInk)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Fix required issues before saving:",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.dangerInk
                    )
                    validation.hardErrors.forEach { err ->
                        Text("• $err", style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                    }
                }
            }
        }

        if (validation.softWarnings.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("emp_validation_warnings"),
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "Optional blanks / notices:",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.warningInk
                    )
                    validation.softWarnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.bodySmall, color = t.warningInk)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(empCode, { empCode = it }, "Emp. Code *", modifier = Modifier.weight(0.85f))
            ErpTextField(name, { name = it }, "Employee Name *", modifier = Modifier.weight(1.35f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Emp Category",
                selectedValue = category,
                options = remember(categoryOptions) { categoryOptions.map { SearchableOption(it, it) } },
                onSelect = { category = it },
                allowCustom = true,
                addNewLabel = "+ Add User Category",
                onAddNew = { onNavigateToCreator("Employee Form", ErpDestination.USER_MASTER, UserMasterSection.USER_CATEGORY.name) },
                modifier = Modifier.weight(1f),
                testTag = "emp_category_picker"
            )
            ErpSearchableDropdownField(
                label = "Department *",
                selectedValue = department,
                options = remember(deptOptions) { deptOptions.map { SearchableOption(it, it) } },
                onSelect = { department = it },
                allowCustom = true,
                addNewLabel = "+ Add Department",
                onAddNew = { onNavigateToCreator("Employee Form", ErpDestination.USER_MASTER, UserMasterSection.DEPARTMENT.name) },
                modifier = Modifier.weight(1f),
                testTag = "emp_dept_picker"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Designation *",
                selectedValue = designation,
                options = remember(desigOptions) { desigOptions.map { SearchableOption(it, it) } },
                onSelect = { designation = it },
                allowCustom = true,
                addNewLabel = "+ Add Designation",
                onAddNew = { onNavigateToCreator("Employee Form", ErpDestination.USER_MASTER, UserMasterSection.DESIGNATION.name) },
                modifier = Modifier.weight(1f),
                testTag = "emp_desig_picker"
            )
            ErpSearchableDropdownField(
                label = "Shift",
                selectedValue = shift,
                options = remember(shiftOptions) { shiftOptions.map { SearchableOption(it, it) } },
                onSelect = { shift = it },
                allowCustom = true,
                addNewLabel = "+ Add Shift",
                onAddNew = { onNavigateToCreator("Employee Form", ErpDestination.USER_MASTER, UserMasterSection.SHIFT.name) },
                modifier = Modifier.weight(1f),
                testTag = "emp_shift_picker"
            )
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
        ErpSearchableDropdownField(
            label = "Linked Cloud Account",
            selectedValue = selectedMemberLabel,
            options = remember(memberLabels) { memberLabels.map { SearchableOption(it, it) } },
            onSelect = { chosen ->
                if (chosen == "Not Linked") {
                    linkedUid = ""
                } else {
                    val found = members.firstOrNull { "${it.displayName.ifBlank { it.email }} (${it.email})" == chosen }
                    linkedUid = found?.uid.orEmpty()
                    if (found != null && email.isBlank()) email = found.email
                    if (found != null && found.role != "pending") role = found.role
                }
            },
            testTag = "emp_cloud_member_picker"
        )
        ErpDropdownField("Default Cloud Role", role, listOf("staff", "operator", "qc", "manager", "viewer", "admin"), { role = it })

        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
    existingConfigs: List<ConfigMasterRecord> = emptyList(),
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

    val defaultCode = remember(initial, masterType, existingConfigs) {
        initial?.code?.takeIf { it.isNotBlank() }
            ?: UserValidation.nextHrConfigCode(
                masterType,
                existingConfigs.filter { it.masterType.equals(masterType, ignoreCase = true) }.map { it.code }
            )
    }

    var code by remember { mutableStateOf(defaultCode) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var overTime by remember { mutableStateOf(if (initial?.flagA == true) "Yes" else "No") }
    var remark by remember { mutableStateOf(initial?.details.orEmpty()) }
    var startTime by remember { mutableStateOf(initial?.entryType.orEmpty().ifBlank { "08:00" }) }
    var endTime by remember { mutableStateOf(initial?.calcType.orEmpty().ifBlank { "20:00" }) }
    var lunchStart by remember { mutableStateOf(if (initial == null) "13:00" else initial.calcOn) }
    var lunchEnd by remember { mutableStateOf(if (initial == null) "14:00" else initial.amountEffect) }

    val shiftCheck = remember(startTime, endTime, lunchStart, lunchEnd) {
        UserValidation.validateShiftWindow(startTime, endTime, lunchStart, lunchEnd)
    }

    val draft = remember(initial, masterType, code, name, overTime, remark, startTime, endTime, lunchStart, lunchEnd) {
        val base = initial ?: ConfigMasterRecord(masterType = masterType)
        base.copy(
            masterType = masterType,
            code = code,
            name = name,
            flagA = if (masterType == "USER_CATEGORY") overTime == "Yes" else false,
            entryType = if (masterType == "SHIFT") startTime else "",
            calcType = if (masterType == "SHIFT") endTime else "",
            calcOn = if (masterType == "SHIFT") lunchStart else "",
            amountEffect = if (masterType == "SHIFT") lunchEnd else "",
            details = remark
        )
    }

    val validation = remember(draft, existingConfigs, lunchStart, lunchEnd) {
        UserValidation.validateHrConfigMaster(draft, existingConfigs, lunchStart, lunchEnd)
    }

    ErpFormDialog(
        title = "${if (initial == null) "Add" else "Edit"} $titleName",
        confirmLabel = "Save",
        confirmEnabled = validation.isValid,
        onDismiss = onDismiss,
        onConfirm = {
            if (validation.isValid) onSave(validation.normalized)
        }
    ) {
        if (validation.hardErrors.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("hr_validation_errors"),
                shape = RoundedCornerShape(8.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerInk)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Cannot save yet:",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.dangerInk
                    )
                    validation.hardErrors.forEach { err ->
                        Text("• $err", style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                    }
                }
            }
        }

        if (validation.softWarnings.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("hr_validation_warnings"),
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    validation.softWarnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.bodySmall, color = t.warningInk)
                    }
                }
            }
        }

        ErpTextField(code, { code = it }, "$titleName Code", placeholder = defaultCode)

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
                    ErpTextField(lunchStart, { lunchStart = it }, "Lunch Start (Optional)", placeholder = "13:00", modifier = Modifier.weight(1f))
                    ErpTextField(lunchEnd, { lunchEnd = it }, "Lunch End (Optional)", placeholder = "14:00", modifier = Modifier.weight(1f))
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, if (shiftCheck.isValid) t.border else t.dangerInk)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Auto-Calculated 24-Hour Shift Durations",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetricPill("Shift Hour", shiftCheck.metrics.shiftHourText, t.textPrimary, Modifier.weight(1f))
                            MetricPill("Lunch", shiftCheck.metrics.lunchTimeText, t.warningInk, Modifier.weight(1f))
                            MetricPill("Production", shiftCheck.metrics.productionTimeText, t.successInk, Modifier.weight(1f))
                        }
                        if (shiftCheck.hardError != null) {
                            Text(shiftCheck.hardError, style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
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
    var overwriteConfirmed by remember(toLabel) { mutableStateOf(false) }

    val fromSubj = subjects.firstOrNull { "${it.label} (${it.subtitle})" == fromLabel }
    val toSubj = subjects.firstOrNull { "${it.label} (${it.subtitle})" == toLabel }
    val fromCounts = remember(fromSubj) { GvplUserCatalog.countGranted(fromSubj?.permissions.orEmpty()) }
    val toCounts = remember(toSubj) { GvplUserCatalog.countGranted(toSubj?.permissions.orEmpty()) }
    val targetHasExisting = remember(toSubj) { UserValidation.hasMeaningfulPermissions(toSubj?.permissions) }

    val canConfirm = fromSubj != null &&
        toSubj != null &&
        fromSubj.key != toSubj.key &&
        (!targetHasExisting || overwriteConfirmed)

    ErpFormDialog(
        title = "Copy Permission",
        confirmLabel = if (targetHasExisting) "Confirm Overwrite" else "Copy & Save",
        confirmEnabled = canConfirm,
        onDismiss = onDismiss,
        onConfirm = {
            if (fromSubj != null && toSubj != null && canConfirm) onCopy(fromSubj, toSubj)
        }
    ) {
        val labelOptions = remember(labels) { labels.map { SearchableOption(it, it) } }
        ErpSearchableDropdownField("From User *", fromLabel, labelOptions, { fromLabel = it }, testTag = "copy_perm_from_picker")
        ErpSearchableDropdownField("To User *", toLabel, labelOptions, { toLabel = it }, placeholder = "Select Target User", testTag = "copy_perm_to_picker")
        if (fromSubj != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Will copy ${fromCounts.first}/${GvplUserCatalog.TOTAL_GENERAL_PAGES} General pages and ${fromCounts.second}/${GvplUserCatalog.TOTAL_REPORT_PAGES} Report permissions from ${fromSubj.label}.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
        if (toSubj != null && targetHasExisting) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("copy_perm_overwrite_warning"),
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningInk)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Overwrite Warning",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.warningInk
                    )
                    Text(
                        text = "${toSubj.label} already has ${toCounts.first} General and ${toCounts.second} Report permissions configured. Copying will replace all of them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Checkbox(
                            checked = overwriteConfirmed,
                            onCheckedChange = { overwriteConfirmed = it },
                            colors = CheckboxDefaults.colors(checkedColor = t.warningInk),
                            modifier = Modifier.testTag("copy_perm_overwrite_checkbox")
                        )
                        Text(
                            text = "I understand and want to overwrite ${toSubj.label}'s rules",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.warningInk
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuickMemberRoleDialog(
    member: WorkspaceMember,
    isSelfAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (role: String, active: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    var role by remember { mutableStateOf(if (member.role == "pending") "staff" else member.role) }
    var active by remember { mutableStateOf(if (member.role == "pending") true else member.active) }
    val wouldLockSelf = isSelfAdmin && (!active || role != "admin")

    ErpFormDialog(
        title = "Cloud Access: ${member.displayName.ifBlank { member.email }}",
        confirmLabel = if (role == "admin") "Grant Full Admin" else "Save Access",
        confirmEnabled = !wouldLockSelf,
        onDismiss = onDismiss,
        onConfirm = {
            if (!wouldLockSelf) onSave(role, active)
        }
    ) {
        if (isSelfAdmin) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningInk),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Safety Lock: You are editing your own active Admin account. Self-demotion and self-suspension are blocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        ErpDropdownField(
            label = "Workspace Role",
            selectedValue = role,
            options = listOf("admin", "manager", "staff", "operator", "qc", "viewer"),
            onSelect = { chosen ->
                if (!isSelfAdmin) {
                    role = chosen
                    if (chosen == "admin") active = true
                }
            },
            enabled = !isSelfAdmin
        )
        if (role == "admin") {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Full Admin Power: Grants complete RWMDA access across all ${GvplUserCatalog.TOTAL_GENERAL_PAGES} pages, ${GvplUserCatalog.TOTAL_REPORT_PAGES} reports, user approvals, locked-record overrides, force deletes, backups, and promoting other Admins. Primary Owner remains protected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Approve & Activate Cloud Access", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
            Switch(
                checked = active,
                enabled = !isSelfAdmin,
                onCheckedChange = { if (!isSelfAdmin) active = it }
            )
        }
        Text(
            text = "Tip: Use the User Permission tab for granular ${GvplUserCatalog.TOTAL_GENERAL_PAGES}-page + ${GvplUserCatalog.TOTAL_REPORT_PAGES}-report access control.",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
    }
}
