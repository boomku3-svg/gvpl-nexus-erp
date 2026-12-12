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
    val context = LocalContext.current
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val masters by viewModel.configMasters.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()

    var activeSection by remember { mutableStateOf("COMPANY") }
    var selectedMasterType by remember { mutableStateOf("HSN") }
    var searchQuery by remember { mutableStateOf("") }
    var editingMaster by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var showAddMaster by remember { mutableStateOf(false) }

    val filteredMasters = remember(masters, selectedMasterType, searchQuery) {
        masters.filter {
            it.masterType == selectedMasterType &&
                (searchQuery.isBlank() ||
                    it.name.contains(searchQuery, true) ||
                    it.code.contains(searchQuery, true) ||
                    it.subtitle.contains(searchQuery, true) ||
                    it.details.contains(searchQuery, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf("COMPANY" to "Company Profile & Bank", "MASTERS" to "ERP Masters (19 Types)"),
                selectedKey = activeSection,
                onSelect = { activeSection = it },
                testTagPrefix = "config_section"
            )
        }

        if (activeSection == "COMPANY") {
            item {
                CompanyProfileEditorCard(
                    company = company,
                    isAdmin = session.isAdmin,
                    isSeeding = isSeeding,
                    onSave = { viewModel.saveCompanyInfo(it) },
                    onSeedSample = { viewModel.seedSampleData() },
                    onClearSample = { viewModel.clearSampleData() }
                )
            }
        } else {
            item {
                FilterChipStrip(
                    options = ErpConstants.CONFIG_MASTER_TYPES,
                    selectedKey = selectedMasterType,
                    onSelect = { selectedMasterType = it },
                    testTagPrefix = "config_master"
                )
            }
            item {
                val typeTitle = ErpConstants.CONFIG_MASTER_TYPES.firstOrNull { it.first == selectedMasterType }?.second ?: selectedMasterType
                SectionToolbar(
                    title = typeTitle,
                    subtitle = "${filteredMasters.size} cloud records synced in $typeTitle",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = "Add Entry",
                    onAddClick = { showAddMaster = true },
                    onExportCsv = {
                        val res = PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_${selectedMasterType}_Master",
                            headers = listOf("Code", "Name", "Subtitle", "Category", "ValA", "ValB", "ValC", "Color", "Ref", "Details", "Status"),
                            rows = filteredMasters.map {
                                listOf(it.code, it.name, it.subtitle, it.category, "${it.numericA}", "${it.numericB}", "${it.numericC}", it.colorCode, it.refCode, it.details, it.status)
                            }
                        )
                        viewModel.showMessage(res.getOrElse { "CSV export failed: ${it.localizedMessage}" })
                    },
                    testTagPrefix = "config_master"
                )
            }
            if (filteredMasters.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No records found in $selectedMasterType",
                        subtitle = "Add a new master record or load the GVPL sample dataset from Company Profile.",
                        actionLabel = "Add Record",
                        onAction = { showAddMaster = true }
                    )
                }
            } else {
                items(filteredMasters, key = { it.id }) { rec ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (rec.code.isNotBlank()) {
                                        Text(rec.code, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    }
                                    StatusBadge(label = rec.status)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(rec.name, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                if (rec.subtitle.isNotBlank()) {
                                    Text(rec.subtitle, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                                }
                            }
                            Row {
                                IconButton(
                                    onClick = { editingMaster = rec },
                                    modifier = Modifier.testTag("edit_master_${rec.id}")
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit master", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                }
                                if (session.isAdmin) {
                                    IconButton(
                                        onClick = { viewModel.deleteRecord("config_masters", rec.id, rec.name) },
                                        modifier = Modifier.testTag("delete_master_${rec.id}")
                                    ) {
                                        Icon(GvplIcons.TrashDelete, contentDescription = "Delete master", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        if (rec.masterType == "HSN" || rec.masterType == "TAX") {
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("CGST / SGST / IGST", "${rec.numericA}% / ${rec.numericB}% / ${rec.numericC}%", isMono = true)
                        }
                        if (rec.colorCode.isNotBlank() || rec.refCode.isNotBlank()) {
                            KeyValueLine("Colour / Scrap Link", "${rec.colorCode.ifBlank { "-" }} | ${rec.refCode.ifBlank { "-" }}")
                        }
                        if (rec.details.isNotBlank()) {
                            KeyValueLine("Details", rec.details)
                        }
                    }
                }
            }
        }
    }

    if (showAddMaster || editingMaster != null) {
        val base = editingMaster ?: ConfigMasterRecord(masterType = selectedMasterType)
        ConfigMasterFormDialog(
            initial = base,
            onDismiss = {
                showAddMaster = false
                editingMaster = null
            },
            onSave = {
                viewModel.saveConfigMaster(it)
                showAddMaster = false
                editingMaster = null
            }
        )
    }
}

@Composable
private fun CompanyProfileEditorCard(
    company: CompanyInfo,
    isAdmin: Boolean,
    isSeeding: Boolean,
    onSave: (CompanyInfo) -> Unit,
    onSeedSample: () -> Unit,
    onClearSample: () -> Unit
) {
    var form by remember { mutableStateOf(company) }
    LaunchedEffect(company.id, company.gstin, company.financialYear) { form = company }

    GvplCard(contentPadding = PaddingValues(16.dp)) {
        Text("Company Statutory & Bank Information", style = MaterialTheme.typography.titleLarge, color = DeepCharcoalInk)
        Text("Synced across all printable PRCs, POs, Outsource Challans, QC Certificates & Gate Passes.", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ErpTextField(form.companyName, { form = form.copy(companyName = it) }, "Company Legal Name")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.contactPerson, { form = form.copy(contactPerson = it) }, "Contact Person", modifier = Modifier.weight(1f))
                ErpTextField(form.phone, { form = form.copy(phone = it) }, "Phone", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.email, { form = form.copy(email = it) }, "Email", modifier = Modifier.weight(1f))
                ErpTextField(form.pincode, { form = form.copy(pincode = it) }, "Pincode", modifier = Modifier.weight(0.6f))
            }
            ErpTextField(form.address, { form = form.copy(address = it) }, "Works Address (Padavala - Rajkot)", singleLine = false, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.gstin, { form = form.copy(gstin = it) }, "GSTIN", modifier = Modifier.weight(1f))
                ErpTextField(form.panNo, { form = form.copy(panNo = it) }, "PAN No.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.udyamRegNo, { form = form.copy(udyamRegNo = it) }, "Udyam Reg No.", modifier = Modifier.weight(1f))
                ErpTextField(form.cinNo, { form = form.copy(cinNo = it) }, "CIN No.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.msmeRegNo, { form = form.copy(msmeRegNo = it) }, "MSME No.", modifier = Modifier.weight(1f))
                ErpTextField(form.iecNo, { form = form.copy(iecNo = it) }, "IEC Code", modifier = Modifier.weight(1f))
            }
            HorizontalDivider(color = StructuralBorder)
            Text("Bank Account Details", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.bankName, { form = form.copy(bankName = it) }, "Bank Name", modifier = Modifier.weight(1f))
                ErpTextField(form.ifscCode, { form = form.copy(ifscCode = it) }, "IFSC Code", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.accountNo, { form = form.copy(accountNo = it) }, "Account No.", modifier = Modifier.weight(1f))
                ErpTextField(form.swiftCode, { form = form.copy(swiftCode = it) }, "SWIFT Code", modifier = Modifier.weight(1f))
            }
            Button(
                onClick = { onSave(form) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("save_company_info_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
            ) {
                Text("Save Company Info to Firestore")
            }
            if (isAdmin) {
                HorizontalDivider(color = StructuralBorder)
                Text("Workspace Dataset Controls (Admin)", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSeedSample,
                        enabled = !isSeeding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("config_seed_sample_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, GvplRoyalBlue)
                    ) {
                        Text("Load GVPL Sample", color = GvplRoyalBlue)
                    }
                    OutlinedButton(
                        onClick = onClearSample,
                        enabled = !isSeeding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("config_clear_sample_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MutedCrimson)
                    ) {
                        Text("Clear Sample Data", color = MutedCrimson)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigMasterFormDialog(
    initial: ConfigMasterRecord,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    var code by remember { mutableStateOf(initial.code) }
    var name by remember { mutableStateOf(initial.name) }
    var subtitle by remember { mutableStateOf(initial.subtitle) }
    var category by remember { mutableStateOf(initial.category) }
    var numA by remember { mutableStateOf(if (initial.numericA == 0.0) "" else initial.numericA.toString()) }
    var numB by remember { mutableStateOf(if (initial.numericB == 0.0) "" else initial.numericB.toString()) }
    var numC by remember { mutableStateOf(if (initial.numericC == 0.0) "" else initial.numericC.toString()) }
    var colorCode by remember { mutableStateOf(initial.colorCode) }
    var refCode by remember { mutableStateOf(initial.refCode) }
    var details by remember { mutableStateOf(initial.details) }
    var status by remember { mutableStateOf(initial.status) }

    ErpFormDialog(
        title = "${if (initial.id.isBlank()) "Add" else "Edit"} ${initial.masterType} Master",
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    code = code.trim(),
                    name = name.trim(),
                    subtitle = subtitle.trim(),
                    category = category.trim(),
                    numericA = numA.toDoubleOrNull() ?: 0.0,
                    numericB = numB.toDoubleOrNull() ?: 0.0,
                    numericC = numC.toDoubleOrNull() ?: 0.0,
                    colorCode = colorCode.trim(),
                    refCode = refCode.trim(),
                    details = details.trim(),
                    status = status
                )
            )
        }
    ) {
        ErpTextField(code, { code = it }, "Code (HSN / ID / Symbol)")
        ErpTextField(name, { name = it }, "Name / Description *")
        ErpTextField(subtitle, { subtitle = it }, "Subtitle / Specification")
        ErpTextField(category, { category = it }, "Category / Group")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(numA, { numA = it }, "CGST% / Val A", modifier = Modifier.weight(1f))
            ErpTextField(numB, { numB = it }, "SGST% / Val B", modifier = Modifier.weight(1f))
            ErpTextField(numC, { numC = it }, "IGST% / Val C", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(colorCode, { colorCode = it }, "Colour Code", modifier = Modifier.weight(1f))
            ErpTextField(refCode, { refCode = it }, "Scrap / Ref Link", modifier = Modifier.weight(1f))
        }
        ErpDropdownField("Status", status, listOf("ACTIVE", "INACTIVE"), { status = it })
        ErpTextField(details, { details = it }, "Remarks / Details", singleLine = false, minLines = 2)
    }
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
