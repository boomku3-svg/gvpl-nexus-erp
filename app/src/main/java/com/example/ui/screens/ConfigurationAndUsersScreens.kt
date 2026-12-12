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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.WorkspaceMember
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TableHeaderSurface
import com.example.viewmodel.ErpViewModel

@Composable
fun ConfigurationScreen(viewModel: ErpViewModel) {
    ConfigurationModuleScreen(viewModel = viewModel)
}

@Composable
fun UserMasterScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    val pendingMembers = remember(members) { members.filter { !it.active || it.role == "pending" } }
    val activeMembers = remember(members) {
        members.filter { it.active && it.role != "pending" }
            .sortedWith(compareByDescending<WorkspaceMember> { it.online }.thenBy { it.displayName.lowercase() })
    }

    var activeTab by remember { mutableStateOf(if (pendingMembers.isNotEmpty() && session.isAdmin) "RBAC" else "EMPLOYEES") }
    LaunchedEffect(pendingMembers.size, session.isAdmin) {
        if (pendingMembers.isNotEmpty() && session.isAdmin) {
            activeTab = "RBAC"
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    var editingEmp by remember { mutableStateOf<EmployeeRecord?>(null) }
    var showAddEmp by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<WorkspaceMember?>(null) }

    val filteredEmployees = remember(employees, searchQuery) {
        employees.filter {
            searchQuery.isBlank() ||
                it.name.contains(searchQuery, true) ||
                it.empCode.contains(searchQuery, true) ||
                it.department.contains(searchQuery, true) ||
                it.designation.contains(searchQuery, true)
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
            val rbacLabel = if (pendingMembers.isNotEmpty()) {
                "Cloud Access (${members.size} • ${pendingMembers.size} Pending)"
            } else {
                "Cloud Access & Permissions (${members.size})"
            }
            FilterChipStrip(
                options = listOf(
                    "EMPLOYEES" to "Employee Master (${employees.size})",
                    "RBAC" to rbacLabel
                ),
                selectedKey = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "user_master"
            )
        }

        if (activeTab == "EMPLOYEES") {
            item {
                SectionToolbar(
                    title = "GVPL Employee Directory",
                    subtitle = "Department, Designation, Shift & Active Status synced online",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = "Add Employee",
                    onAddClick = { showAddEmp = true },
                    onExportCsv = {
                        val res = PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_Employees",
                            headers = listOf("Emp Code", "Name", "Category", "Department", "Designation", "Shift", "Phone", "Email", "Role", "Status"),
                            rows = filteredEmployees.map {
                                listOf(it.empCode, it.name, it.category, it.department, it.designation, it.shift, it.phone, it.email, it.role, if (it.active) "ACTIVE" else "INACTIVE")
                            }
                        )
                        viewModel.showMessage(res.getOrElse { "CSV export failed" })
                    },
                    testTagPrefix = "employees"
                )
            }
            if (filteredEmployees.isEmpty()) {
                item {
                    EmptyStateCard("No employees found", "Add employee profiles or load GVPL sample records.")
                }
            } else {
                items(filteredEmployees, key = { it.id }) { emp ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(emp.empCode, style = MonoCodeStyle, color = t.accentPrimary)
                                    StatusBadge(label = if (emp.active) "ACTIVE" else "INACTIVE")
                                    StatusBadge(label = emp.role.uppercase(), tone = BadgeTone.INFO)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(emp.name, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                Text("${emp.designation} | ${emp.department} | ${emp.shift}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            IconButton(
                                onClick = { editingEmp = emp },
                                modifier = Modifier.testTag("edit_emp_${emp.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit employee", tint = t.accentPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("Contact", "${emp.phone} | ${emp.email}", isMono = true)
                    }
                }
            }
        } else {
            item {
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Text("Cloud Workspace Role-Based Access Control (RBAC)", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                    Text(
                        text = if (session.isAdmin) "Approve Google-signed-in staff members with 1 tap, customize RBAC permissions, or message online colleagues."
                        else "View active online workspace colleagues and your module permissions. Only Administrators can approve users.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            }

            // Highlight Pending Approval Requests at the very top for Admin
            if (pendingMembers.isNotEmpty()) {
                item {
                    Text(
                        text = "PENDING APPROVAL REQUESTS (${pendingMembers.size})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.warningInk
                    )
                }
                items(pendingMembers, key = { "pending_${it.uid.ifBlank { it.id }}" }) { m ->
                    GvplCard(
                        backgroundColor = t.warningBg,
                        borderColor = t.warningInk,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(label = "APPROVAL REQUESTED", tone = BadgeTone.WARNING)
                            if (m.online) {
                                StatusBadge(label = "ONLINE NOW", tone = BadgeTone.SUCCESS)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(m.displayName.ifBlank { m.email }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                        Text(m.email, style = MonoCodeStyle, color = t.textSecondary)
                        Text("UID: ${m.uid}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        if (session.isAdmin) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.quickApproveMember(m, "staff") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("quick_approve_staff_${m.uid}"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                ) {
                                    Text("Approve Staff", color = Color.White)
                                }
                                OutlinedButton(
                                    onClick = { editingMember = m },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("manage_rbac_${m.uid}"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) {
                                    Text("Custom Role", color = t.accentPrimary)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.rejectMemberRequest(m) },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("reject_member_${m.uid}"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.dangerInk)
                                ) {
                                    Text("Reject", color = t.dangerInk)
                                }
                            }
                        }
                    }
                }
            }

            if (activeMembers.isNotEmpty()) {
                item {
                    val onlineCount = activeMembers.count { it.online }
                    Text(
                        text = "ACTIVE WORKSPACE MEMBERS (${activeMembers.size} • $onlineCount ONLINE)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textSecondary
                    )
                }
            }

            items(activeMembers, key = { it.uid.ifBlank { it.id } }) { m ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusBadge(
                                    label = if (m.online) "ONLINE" else "OFFLINE",
                                    tone = if (m.online) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                                )
                                StatusBadge(label = m.role.uppercase(), tone = BadgeTone.INFO)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(m.displayName.ifBlank { m.email }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                            Text(m.email, style = MonoCodeStyle, color = t.textSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (m.uid != session.member?.uid) {
                                OutlinedButton(
                                    onClick = { viewModel.navigateTo(ErpDestination.TEAM_CHAT) },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("message_member_${m.uid}"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.successInk)
                                ) {
                                    Text("Chat", color = t.successInk)
                                }
                            }
                            if (session.isAdmin) {
                                OutlinedButton(
                                    onClick = { editingMember = m },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("manage_rbac_${m.uid}"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) {
                                    Text("Permissions", color = t.accentPrimary)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    KeyValueLine("Modules Assigned", "${m.permissions.size} ERP modules configured")
                    if (m.lastSeenText.isNotBlank()) {
                        KeyValueLine("Last Activity", if (m.online) "Online now (${m.lastSeenText})" else m.lastSeenText)
                    }
                }
            }
        }
    }

    if (showAddEmp || editingEmp != null) {
        val base = editingEmp ?: EmployeeRecord(empCode = "GVPL-${100 + employees.size + 1}")
        EmployeeFormDialog(
            initial = base,
            onDismiss = {
                showAddEmp = false
                editingEmp = null
            },
            onSave = {
                viewModel.saveEmployee(it)
                showAddEmp = false
                editingEmp = null
            }
        )
    }

    if (editingMember != null) {
        MemberRbacDialog(
            member = editingMember!!,
            onDismiss = { editingMember = null },
            onSave = { role, active, perms ->
                viewModel.updateMemberAccess(editingMember!!, role, active, perms)
                editingMember = null
            }
        )
    }
}

@Composable
private fun EmployeeFormDialog(
    initial: EmployeeRecord,
    onDismiss: () -> Unit,
    onSave: (EmployeeRecord) -> Unit
) {
    var empCode by remember { mutableStateOf(initial.empCode) }
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(initial.category) }
    var department by remember { mutableStateOf(initial.department) }
    var designation by remember { mutableStateOf(initial.designation) }
    var shift by remember { mutableStateOf(initial.shift) }
    var phone by remember { mutableStateOf(initial.phone) }
    var email by remember { mutableStateOf(initial.email) }
    var role by remember { mutableStateOf(initial.role) }
    var active by remember { mutableStateOf(initial.active) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Employee" else "Edit Employee",
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank() && empCode.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    empCode = empCode.trim(),
                    name = name.trim(),
                    category = category,
                    department = department,
                    designation = designation.trim(),
                    shift = shift,
                    phone = phone.trim(),
                    email = email.trim(),
                    role = role,
                    active = active
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(empCode, { empCode = it }, "Emp Code *", modifier = Modifier.weight(0.8f))
            ErpTextField(name, { name = it }, "Full Name *", modifier = Modifier.weight(1.2f))
        }
        ErpDropdownField("Category", category, listOf("Office Staff", "Shop Floor Operator", "QC Inspector", "Management"), { category = it })
        ErpDropdownField("Department", department, listOf("Administration", "Production", "Quality & NDT", "Store & Purchase", "Packing & Dispatch"), { department = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(designation, { designation = it }, "Designation", modifier = Modifier.weight(1f))
            ErpDropdownField("Shift", shift, listOf("Day Shift", "Night Shift", "General Shift"), { shift = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(phone, { phone = it }, "Mobile / Phone", modifier = Modifier.weight(1f))
            ErpTextField(email, { email = it }, "Email", modifier = Modifier.weight(1f))
        }
        ErpDropdownField("ERP Role", role, listOf("admin", "manager", "staff", "operator", "qc"), { role = it })
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Employee Active", style = MaterialTheme.typography.bodyMedium, color = DeepCharcoalInk)
            Switch(checked = active, onCheckedChange = { active = it })
        }
    }
}

@Composable
private fun MemberRbacDialog(
    member: WorkspaceMember,
    onDismiss: () -> Unit,
    onSave: (String, Boolean, Map<String, String>) -> Unit
) {
    var role by remember { mutableStateOf(if (member.role == "pending") "staff" else member.role) }
    var active by remember { mutableStateOf(if (member.role == "pending") true else member.active) }
    var perms by remember {
        mutableStateOf(
            ErpConstants.PERMISSION_MODULES.associateWith { mod ->
                member.permissions[mod] ?: "RW"
            }
        )
    }

    ErpFormDialog(
        title = "RBAC Permissions: ${member.displayName}",
        confirmLabel = "Save Access",
        onDismiss = onDismiss,
        onConfirm = { onSave(role, active, perms) }
    ) {
        ErpDropdownField("Workspace Role", role, listOf("admin", "manager", "staff", "operator", "qc"), { role = it })
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Approve & Activate Cloud Access", style = MaterialTheme.typography.bodyMedium, color = DeepCharcoalInk)
            Switch(checked = active, onCheckedChange = { active = it })
        }
        HorizontalDivider(color = StructuralBorder)
        Text("Module Matrix (R=Read, W=Write, M=Modify, D=Delete, A=Approve)", style = MaterialTheme.typography.labelMedium, color = MutedSlateInk)
        ErpConstants.PERMISSION_MODULES.forEach { moduleName ->
            val currentFlags = perms[moduleName] ?: ""
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TableHeaderSurface, RoundedCornerShape(6.dp))
                    .padding(8.dp)
            ) {
                Text(moduleName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = DeepCharcoalInk)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("R", "W", "M", "D", "A").forEach { flag ->
                        val checked = currentFlags.contains(flag)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    val updated = buildString {
                                        listOf("R", "W", "M", "D", "A").forEach { f ->
                                            if (if (f == flag) isChecked else currentFlags.contains(f)) append(f)
                                        }
                                    }
                                    perms = perms + (moduleName to updated)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = GvplRoyalBlue)
                            )
                            Text(flag, style = MaterialTheme.typography.labelSmall, color = DeepCharcoalInk)
                        }
                    }
                }
            }
        }
    }
}
