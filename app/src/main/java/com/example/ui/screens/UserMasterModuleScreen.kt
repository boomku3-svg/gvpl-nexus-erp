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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.reauthenticateWithGoogleErp
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseSecurityGuards
import com.example.data.ErpDestination
import com.example.data.GvplUserCatalog
import com.example.data.StepUpChallengeType
import com.example.data.StepUpSensitivity
import com.example.data.UserMasterSection
import com.example.data.UserValidation
import com.example.data.WorkspaceMember
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpRowAction
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private data class PendingMemberSyncConfirm(
    val member: WorkspaceMember,
    val linkedEmployee: EmployeeRecord,
    val role: String,
    val active: Boolean,
    val permissions: Map<String, String>,
    val driftSummary: String
)

private data class PendingEmpToggleConfirm(
    val employee: EmployeeRecord,
    val linkedMember: WorkspaceMember
)

@Composable
fun UserMasterModuleScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()

    var selectedSection by remember { mutableStateOf(UserMasterSection.USER_MASTER) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("ACTIVE") }
    var linkFilter by remember { mutableStateOf("ALL") }
    var showCloudPanel by remember { mutableStateOf(false) }
    var permTargetKey by remember { mutableStateOf("") }

    var showAddEmp by remember { mutableStateOf(false) }
    var editingEmp by remember { mutableStateOf<EmployeeRecord?>(null) }
    var editingMember by remember { mutableStateOf<WorkspaceMember?>(null) }
    var adminConfirmTarget by remember { mutableStateOf<Pair<WorkspaceMember, Boolean>?>(null) }
    var pendingAdminPinVerify by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var memberSyncConfirm by remember { mutableStateOf<PendingMemberSyncConfirm?>(null) }
    var empToggleConfirm by remember { mutableStateOf<PendingEmpToggleConfirm?>(null) }
    var showAddHrConfig by remember { mutableStateOf(false) }
    var editingHrConfig by remember { mutableStateOf<ConfigMasterRecord?>(null) }

    fun requireAdminStepUp(action: String, onAuthorized: () -> Unit) {
        val hasPin = appSettings.pinLockEnabled && appSettings.pinHash.isNotBlank()
        val decision = EnterpriseSecurityGuards.resolveStepUpDecision(
            action = action,
            sensitivity = StepUpSensitivity.STRICT_ADMIN_REAUTH,
            hasPinConfigured = hasPin,
            isAdmin = session.isAdmin
        )
        when (decision.required) {
            StepUpChallengeType.NONE -> onAuthorized()
            StepUpChallengeType.PIN -> pendingAdminPinVerify = Triple(action, decision.reason, onAuthorized)
            StepUpChallengeType.GOOGLE_REAUTH -> {
                reauthenticateWithGoogleErp(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = onAuthorized,
                    onError = { err -> viewModel.showMessage(err) },
                    onCancelled = { viewModel.showMessage("Admin verification cancelled.") }
                )
            }
            StepUpChallengeType.DENIED -> viewModel.showMessage(decision.reason)
        }
    }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        UserMasterSection.entries.firstOrNull { it.name.equals(sub, ignoreCase = true) }?.let {
            selectedSection = it
            searchQuery = ""
        }
    }

    val categories = remember(configMasters) { configMasters.filter { it.masterType == "USER_CATEGORY" } }
    val departments = remember(configMasters) { configMasters.filter { it.masterType == "DEPARTMENT" } }
    val designations = remember(configMasters) { configMasters.filter { it.masterType == "DESIGNATION" } }
    val shifts = remember(configMasters) { configMasters.filter { it.masterType == "SHIFT" } }

    val missingDefaultsCount = remember(configMasters) {
        val existingIds = configMasters.map { it.id }.toSet()
        val existingTypeNames = configMasters.map {
            "${it.masterType.trim().uppercase()}::${it.name.trim().lowercase()}"
        }.toSet()
        GvplUserCatalog.authenticUserMasterDefaults().count { (defId, rec) ->
            val key = "${rec.masterType.trim().uppercase()}::${rec.name.trim().lowercase()}"
            defId !in existingIds && key !in existingTypeNames
        }
    }

    val onlineUsers by viewModel.onlineUsers.collectAsStateWithLifecycle()
    val onlineByUid = remember(onlineUsers) { onlineUsers.associateBy { it.uid } }
    val activeEmployees = remember(employees) { employees.filter { it.active } }
    val inactiveEmployees = remember(employees) { employees.filter { !it.active } }
    val pendingMembers = remember(members) { members.filter { !it.active || it.role == "pending" } }
    val activeMembers = remember(members, onlineByUid) {
        members.filter { it.active && it.role != "pending" }
            .sortedWith(
                compareByDescending<WorkspaceMember> { it.uid in onlineByUid }
                    .thenBy { it.displayName.lowercase() }
            )
    }

    val employeeMetaById = remember(employees, members) {
        employees.associate { emp ->
            val matched = UserValidation.findLinkedMember(emp, members)
            val drift = UserValidation.evaluateSyncDrift(emp, matched)
            emp.id to (matched to drift)
        }
    }

    val baseByActive = remember(activeFilter, activeEmployees, inactiveEmployees) {
        if (activeFilter == "ACTIVE") activeEmployees else inactiveEmployees
    }

    val linkCounts = remember(baseByActive, employeeMetaById) {
        var linked = 0
        var unlinked = 0
        var drift = 0
        baseByActive.forEach { emp ->
            val (mem, d) = employeeMetaById[emp.id] ?: (null to null)
            if (mem != null) {
                linked++
                if (d?.hasDrift == true) drift++
            } else {
                unlinked++
            }
        }
        Triple(linked, unlinked, drift)
    }

    val filteredEmployees = remember(baseByActive, linkFilter, searchQuery, employeeMetaById) {
        baseByActive.filter { emp ->
            val (mem, drift) = employeeMetaById[emp.id] ?: (null to null)
            val linkOk = when (linkFilter) {
                "LINKED" -> mem != null
                "UNLINKED" -> mem == null
                "DRIFT" -> mem != null && drift?.hasDrift == true
                else -> true
            }
            val searchOk = searchQuery.isBlank() ||
                emp.name.contains(searchQuery, true) ||
                emp.empCode.contains(searchQuery, true) ||
                emp.department.contains(searchQuery, true) ||
                emp.designation.contains(searchQuery, true) ||
                emp.category.contains(searchQuery, true) ||
                emp.phone.contains(searchQuery, true) ||
                emp.email.contains(searchQuery, true)
            linkOk && searchOk
        }
    }

    val subjects = remember(employees, members) {
        val out = mutableListOf<AndroidPermissionSubject>()
        val linkedIds = mutableSetOf<String>()
        employees.forEach { emp ->
            val matched = UserValidation.findLinkedMember(emp, members)
            if (matched != null) linkedIds += matched.id.ifBlank { matched.uid }
            val merged = when {
                GvplUserCatalog.isGranularConfigured(emp.permissions) -> emp.permissions
                matched != null && GvplUserCatalog.isGranularConfigured(matched.permissions) -> matched.permissions
                emp.permissions.isNotEmpty() -> emp.permissions
                else -> matched?.permissions.orEmpty()
            }
            out += AndroidPermissionSubject(
                key = "emp:${emp.id}",
                label = emp.name,
                subtitle = "${emp.empCode} • ${emp.designation.ifBlank { emp.department }}",
                employee = emp,
                member = matched,
                permissions = merged
            )
        }
        members.forEach { mem ->
            val memKey = mem.id.ifBlank { mem.uid }
            if (memKey in linkedIds) return@forEach
            out += AndroidPermissionSubject(
                key = "mem:$memKey",
                label = mem.displayName.ifBlank { mem.email },
                subtitle = "Cloud • ${mem.email} • ${mem.role.uppercase()}",
                employee = null,
                member = mem,
                permissions = mem.permissions
            )
        }
        out
    }

    val hrSectionRecords = remember(selectedSection, categories, departments, designations, shifts, searchQuery) {
        val list = when (selectedSection) {
            UserMasterSection.USER_CATEGORY -> categories
            UserMasterSection.DEPARTMENT -> departments
            UserMasterSection.DESIGNATION -> designations
            UserMasterSection.SHIFT -> shifts
            else -> emptyList()
        }
        list.filter {
            searchQuery.isBlank() ||
                it.name.contains(searchQuery, true) ||
                it.details.contains(searchQuery, true) ||
                it.code.contains(searchQuery, true)
        }
    }

    fun requestMemberAccessUpdate(
        member: WorkspaceMember,
        role: String,
        active: Boolean,
        permissions: Map<String, String>
    ) {
        val linkedEmp = UserValidation.findLinkedEmployee(member, employees)
        if (linkedEmp != null) {
            val drift = UserValidation.evaluateSyncDrift(
                emp = linkedEmp,
                member = member.copy(role = role, active = active, permissions = permissions)
            )
            if (drift.hasDrift) {
                memberSyncConfirm = PendingMemberSyncConfirm(
                    member = member,
                    linkedEmployee = linkedEmp,
                    role = role,
                    active = active,
                    permissions = permissions,
                    driftSummary = drift.summary
                )
                return
            }
        }
        viewModel.updateMemberAccess(member, role, active, permissions, syncLinkedEmployee = true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 6-Module Strip
        item {
            val tabOptions = listOf(
                UserMasterSection.USER_MASTER.name to "User Master (${employees.size})",
                UserMasterSection.USER_PERMISSION.name to "User Permission",
                UserMasterSection.USER_CATEGORY.name to "User Category (${categories.size})",
                UserMasterSection.DEPARTMENT.name to "Departments (${departments.size})",
                UserMasterSection.DESIGNATION.name to "Designations (${designations.size})",
                UserMasterSection.SHIFT.name to "Shift (${shifts.size})"
            )
            FilterChipStrip(
                options = tabOptions,
                selectedKey = selectedSection.name,
                onSelect = { key ->
                    selectedSection = UserMasterSection.valueOf(key)
                    searchQuery = ""
                },
                testTagPrefix = "user_master_sec"
            )
        }

        // ===== 1. USER MASTER (Employees + Active/Inactive + Cloud Access) =====
        if (selectedSection == UserMasterSection.USER_MASTER) {
            if (!session.isAdmin) {
                item {
                    GvplCard(backgroundColor = t.warningBg, borderColor = t.warningBorder, contentPadding = PaddingValues(12.dp)) {
                        Text(
                            "View-only mode: Only Workspace Administrators can add, edit, deactivate, or manage users and access roles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.warningInk
                        )
                    }
                }
            }

            if (session.isAdmin && pendingMembers.isNotEmpty()) {
                item {
                    GvplCard(
                        backgroundColor = t.warningBg,
                        borderColor = t.warningInk,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${pendingMembers.size} Pending Google Sign-In Request${if (pendingMembers.size > 1) "s" else ""}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = t.warningInk
                                )
                                Text(
                                    "Review and approve new GVPL staff accounts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            Button(
                                onClick = { showCloudPanel = true },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("review_pending_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                            ) {
                                Text("Review", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Active / Inactive pills + Link/Drift quick filter + Cloud Access toggle
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { activeFilter = "ACTIVE" },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emp_filter_active"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeFilter == "ACTIVE") t.successInk else t.cardSurface,
                            contentColor = if (activeFilter == "ACTIVE") Color.White else t.successInk
                        ),
                        border = BorderStroke(1.dp, t.successInk)
                    ) {
                        Text("Active (${activeEmployees.size})")
                    }
                    Button(
                        onClick = { activeFilter = "INACTIVE" },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emp_filter_inactive"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeFilter == "INACTIVE") t.dangerInk else t.cardSurface,
                            contentColor = if (activeFilter == "INACTIVE") Color.White else t.dangerInk
                        ),
                        border = BorderStroke(1.dp, t.dangerInk)
                    ) {
                        Text("Inactive (${inactiveEmployees.size})")
                    }
                }
                Spacer(Modifier.height(8.dp))
                FilterChipStrip(
                    options = listOf(
                        "ALL" to "All (${baseByActive.size})",
                        "LINKED" to "Linked (${linkCounts.first})",
                        "UNLINKED" to "Unlinked (${linkCounts.second})",
                        "DRIFT" to "Drift (${linkCounts.third})"
                    ),
                    selectedKey = linkFilter,
                    onSelect = { linkFilter = it },
                    testTagPrefix = "emp_link_filter"
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showCloudPanel = !showCloudPanel },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("toggle_cloud_members_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Text(
                        text = if (showCloudPanel) "Hide Cloud Access & Approvals (${members.size})"
                        else "Cloud Access & Google Sign-In Approvals (${members.size}${if (pendingMembers.isNotEmpty()) " • ${pendingMembers.size} Pending" else ""})",
                        color = t.accentPrimary
                    )
                }
            }

            if (showCloudPanel) {
                if (pendingMembers.isNotEmpty()) {
                    items(pendingMembers, key = { "pending_${it.uid.ifBlank { it.id }}" }) { m ->
                        val preAssignedAdmin = remember(m, employees) {
                            employees.any { e ->
                                (e.linkedUid == m.uid || (m.email.isNotBlank() && e.email.equals(m.email, ignoreCase = true))) &&
                                    e.role.equals("admin", ignoreCase = true)
                            }
                        }
                        GvplCard(backgroundColor = t.warningBg, borderColor = t.warningInk, contentPadding = PaddingValues(14.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusBadge("APPROVAL REQUESTED", BadgeTone.WARNING)
                                if (preAssignedAdmin) StatusBadge("PRE-ASSIGNED ADMIN", BadgeTone.INFO)
                                if (m.uid in onlineByUid) StatusBadge("ONLINE", BadgeTone.SUCCESS)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(m.displayName.ifBlank { m.email }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                            Text(m.email, style = MonoCodeStyle, color = t.textSecondary)
                            if (session.isAdmin) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { viewModel.quickApproveMember(m, "staff") },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("approve_staff_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                    ) { Text("Approve Staff", color = Color.White, maxLines = 1) }
                                    Button(
                                        onClick = { adminConfirmTarget = m to true },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("approve_admin_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                    ) { Text("Make Admin", color = Color.White, maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { editingMember = m },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("role_member_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.accentPrimary)
                                    ) { Text("Role", color = t.accentPrimary) }
                                    OutlinedButton(
                                        onClick = { viewModel.rejectMemberRequest(m) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("reject_member_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.dangerInk)
                                    ) { Text("Reject", color = t.dangerInk) }
                                }
                            }
                        }
                    }
                }
                items(activeMembers, key = { "active_mem_${it.uid.ifBlank { it.id }}" }) { m ->
                    val effMode = remember(m.permissions, m.role) {
                        GvplUserCatalog.effectiveAccessMode(m.permissions, m.role)
                    }
                    val isProtectedOwner = remember(m, session.workspace?.ownerUid) {
                        viewModel.isProtectedOwnerMember(m)
                    }
                    val isSelfAdmin = m.uid == session.member?.uid && m.role.equals("admin", ignoreCase = true)
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val livePres = onlineByUid[m.uid]
                                        val onlineLabel = if (livePres != null) {
                                            "ONLINE (${livePres.platforms.joinToString("+") { com.example.data.PresenceEngine.formatPlatformBadgeLabel(it) }})"
                                        } else {
                                            "OFFLINE"
                                        }
                                        StatusBadge(onlineLabel, if (livePres != null) BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                                        StatusBadge(m.role.uppercase(), BadgeTone.INFO)
                                        if (isProtectedOwner) {
                                            StatusBadge("PRIMARY OWNER", BadgeTone.INFO)
                                        } else {
                                            StatusBadge(
                                                label = effMode,
                                                tone = when (effMode) {
                                                    "READ ONLY" -> BadgeTone.WARNING
                                                    "NO ACCESS" -> BadgeTone.DANGER
                                                    "FULL ADMIN" -> BadgeTone.INFO
                                                    else -> BadgeTone.SUCCESS
                                                }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(m.displayName.ifBlank { m.email }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text(m.email, style = MonoCodeStyle, color = t.textSecondary)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (m.uid != session.member?.uid) {
                                    OutlinedButton(
                                        onClick = { viewModel.navigateTo(ErpDestination.TEAM_CHAT) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.successInk)
                                    ) { Text("Chat", color = t.successInk) }
                                }
                                if (session.isAdmin && !isProtectedOwner) {
                                    val targetIsAdmin = m.role.equals("admin", ignoreCase = true)
                                    Button(
                                        onClick = { adminConfirmTarget = m to !targetIsAdmin },
                                        enabled = !isSelfAdmin,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("toggle_admin_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (targetIsAdmin) t.warningBg else t.accentPrimary
                                        )
                                    ) {
                                        Text(
                                            text = if (targetIsAdmin) "Remove Admin" else "Make Admin",
                                            color = if (targetIsAdmin) t.warningInk else Color.White,
                                            maxLines = 1
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { editingMember = m },
                                        enabled = !isSelfAdmin,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("edit_role_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.border)
                                    ) { Text("Role", color = if (isSelfAdmin) t.textSecondary else t.textPrimary) }
                                    OutlinedButton(
                                        onClick = {
                                            val linkedEmp = UserValidation.findLinkedEmployee(m, employees)
                                            permTargetKey = if (linkedEmp != null) "emp:${linkedEmp.id}" else "mem:${m.id.ifBlank { m.uid }}"
                                            selectedSection = UserMasterSection.USER_PERMISSION
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("open_perms_${m.uid}"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.accentPrimary)
                                    ) { Text("Perms", color = t.accentPrimary) }
                                } else if (isProtectedOwner) {
                                    Text(
                                        text = "Protected Primary Owner account — cannot be demoted or deleted.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.accentPrimary
                                    )
                                }
                            }
                            if (isSelfAdmin && !isProtectedOwner) {
                                Text(
                                    text = "Safety Lock: You cannot remove your own Admin role or suspend your active session.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.warningInk
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionToolbar(
                    title = "User Master (${if (activeFilter == "ACTIVE") "Active" else "Inactive"})",
                    subtitle = "Employee Code, Department, Designation, Category & Contact synced to cloud",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (session.isAdmin) "Add Employee" else null,
                    onAddClick = if (session.isAdmin) ({ showAddEmp = true }) else null,
                    onExportCsv = {
                        val res = PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_Employees_$activeFilter",
                            headers = listOf(
                                "Emp Code", "Employee Name", "Department", "Designation", "Category", "Shift",
                                "Contact No.", "Emergency Contact", "Email", "Joining Date", "Gender",
                                "Status", "Cloud Linked", "Role", "Access Mode"
                            ),
                            rows = filteredEmployees.map { emp ->
                                val mem = employeeMetaById[emp.id]?.first
                                val effMode = GvplUserCatalog.effectiveAccessMode(emp.permissions, mem?.role ?: emp.role)
                                listOf(
                                    emp.empCode, emp.name, emp.department, emp.designation, emp.category, emp.shift,
                                    emp.phone, emp.emergencyContact, emp.email, emp.joiningDate, emp.gender,
                                    if (emp.active) "ACTIVE" else "INACTIVE",
                                    if (mem != null) "YES" else "NO",
                                    (mem?.role ?: emp.role).uppercase(),
                                    effMode
                                )
                            }
                        )
                        viewModel.showMessage(res.getOrElse { "CSV export failed" })
                    },
                    testTagPrefix = "employees"
                )
            }

            if (filteredEmployees.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No matching ${activeFilter.lowercase()} employees",
                        subtitle = if (linkFilter != "ALL") "Try switching the Cloud Link filter back to All."
                        else if (activeFilter == "ACTIVE") "Tap Add Employee to create GVPL staff profiles."
                        else "Deactivated employees appear here."
                    )
                }
            } else {
                items(filteredEmployees, key = { it.id }) { emp ->
                    val (matchedMember, syncDrift) = employeeMetaById[emp.id] ?: (null to null)
                    val isOwnerEmp = matchedMember != null && viewModel.isProtectedOwnerMember(matchedMember)
                    val (gCount, rCount) = remember(emp.permissions) { GvplUserCatalog.countGranted(emp.permissions) }
                    val empEffMode = remember(emp.permissions, emp.role, matchedMember?.role) {
                        GvplUserCatalog.effectiveAccessMode(emp.permissions, matchedMember?.role ?: emp.role)
                    }
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(emp.empCode, style = MonoCodeStyle, color = t.accentPrimary)
                                    StatusBadge(if (emp.active) "ACTIVE" else "INACTIVE", if (emp.active) BadgeTone.SUCCESS else BadgeTone.DANGER)
                                    StatusBadge(
                                        label = empEffMode,
                                        tone = when (empEffMode) {
                                            "READ ONLY" -> BadgeTone.WARNING
                                            "NO ACCESS" -> BadgeTone.DANGER
                                            "FULL ADMIN" -> BadgeTone.INFO
                                            else -> BadgeTone.SUCCESS
                                        }
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(
                                        label = if (matchedMember != null) "CLOUD LINKED" else "UNLINKED",
                                        tone = if (matchedMember != null) BadgeTone.INFO else BadgeTone.NEUTRAL
                                    )
                                    if (syncDrift?.hasDrift == true) {
                                        StatusBadge("DRIFT", BadgeTone.WARNING)
                                    }
                                    if (isOwnerEmp) {
                                        StatusBadge("OWNER", BadgeTone.INFO)
                                    }
                                    if (gCount + rCount > 0) {
                                        StatusBadge("${gCount}P/${rCount}R", BadgeTone.INFO)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(emp.name, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                Text(
                                    "${emp.designation.ifBlank { "-" }} • ${emp.department.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            AdaptiveRowActions(
                                actions = buildList {
                                    add(
                                        ErpRowAction(
                                            id = "perm_emp_${emp.id}",
                                            label = "User Permissions",
                                            shortLabel = "Permissions",
                                            icon = GvplIcons.KeyLock,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.INFO,
                                            iconOnlyInline = true,
                                            testTag = "perm_emp_${emp.id}",
                                            onClick = {
                                                permTargetKey = "emp:${emp.id}"
                                                selectedSection = UserMasterSection.USER_PERMISSION
                                            }
                                        )
                                    )
                                    if (session.isAdmin) {
                                        add(
                                            ErpRowAction(
                                                id = "edit_emp_${emp.id}",
                                                label = "Edit Employee",
                                                shortLabel = "Edit",
                                                icon = GvplIcons.EditPen,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "edit_emp_${emp.id}",
                                                onClick = { editingEmp = emp }
                                            )
                                        )
                                        if (!isOwnerEmp) {
                                            add(
                                                ErpRowAction(
                                                    id = "del_emp_${emp.id}",
                                                    label = "Delete Employee",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "del_emp_${emp.id}",
                                                    onClick = { viewModel.deleteRecord("employees", emp.id, emp.name) }
                                                )
                                            )
                                        }
                                    }
                                },
                                menuTag = "emp_actions_${emp.id}"
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("Category / Shift", "${emp.category.ifBlank { "-" }} | ${emp.shift.ifBlank { "-" }}")
                        KeyValueLine("Contact No.", emp.phone.ifBlank { "-" }, isMono = true)
                        if (emp.email.isNotBlank()) {
                            KeyValueLine("Email ID", emp.email, isMono = true)
                        }
                        if (syncDrift?.hasDrift == true) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Drift: ${syncDrift.summary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.warningInk
                            )
                        }
                        if (session.isAdmin && !isOwnerEmp) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (matchedMember != null) {
                                        empToggleConfirm = PendingEmpToggleConfirm(emp, matchedMember)
                                    } else {
                                        viewModel.toggleEmployeeActive(emp, syncLinkedMember = true)
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("toggle_active_${emp.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, if (emp.active) t.dangerInk else t.successInk)
                            ) {
                                Text(
                                    text = if (emp.active) "Mark Inactive" else "Reactivate Employee",
                                    color = if (emp.active) t.dangerInk else t.successInk
                                )
                            }
                        }
                    }
                }
            }
        }

        // ===== 2. USER PERMISSION (Dynamic General Pages + Reports + Copy) =====
        if (selectedSection == UserMasterSection.USER_PERMISSION) {
            item {
                UserPermissionMatrixSection(
                    subjects = subjects,
                    initialTargetKey = permTargetKey,
                    isAdmin = session.isAdmin,
                    onSavePermissions = { subj, perms, onResult ->
                        viewModel.saveGranularPermissions(subj.employee, subj.member, perms, onResult)
                    },
                    onCopyPermissions = { from, to, onResult ->
                        viewModel.copyPermissions(from.permissions, to.employee, to.member, onResult)
                    }
                )
            }
        }

        // ===== 3-6. USER CATEGORY, DEPARTMENTS, DESIGNATIONS, SHIFT =====
        if (selectedSection in setOf(
                UserMasterSection.USER_CATEGORY,
                UserMasterSection.DEPARTMENT,
                UserMasterSection.DESIGNATION,
                UserMasterSection.SHIFT
            )
        ) {
            if (!session.isAdmin) {
                item {
                    GvplCard(backgroundColor = t.warningBg, borderColor = t.warningBorder, contentPadding = PaddingValues(12.dp)) {
                        Text(
                            "View-only mode: Only Workspace Administrators can modify HR configuration masters.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.warningInk
                        )
                    }
                }
            }

            if (session.isAdmin && showSampleLoaders && missingDefaultsCount > 0) {
                item {
                    OutlinedButton(
                        onClick = { viewModel.seedUserMasterDefaults() },
                        enabled = !isSeeding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("load_user_defaults_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.accentPrimary)
                    ) {
                        Text(
                            text = if (isSeeding) "Loading Missing GVPL Defaults..."
                            else "Load $missingDefaultsCount Missing GVPL Defaults",
                            color = t.accentPrimary
                        )
                    }
                }
            }

            item {
                val addLabel = when (selectedSection) {
                    UserMasterSection.USER_CATEGORY -> "Add Category"
                    UserMasterSection.DEPARTMENT -> "Add Department"
                    UserMasterSection.DESIGNATION -> "Add Designation"
                    else -> "Add Shift"
                }
                SectionToolbar(
                    title = selectedSection.label,
                    subtitle = "Live GVPL HR configuration synced between Android and Desktop",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (session.isAdmin) addLabel else null,
                    onAddClick = if (session.isAdmin) ({ showAddHrConfig = true }) else null,
                    onExportCsv = {
                        val headers = when (selectedSection) {
                            UserMasterSection.USER_CATEGORY -> listOf("Code", "Category Name", "Over Time")
                            UserMasterSection.SHIFT -> listOf("Code", "Shift Name", "Start Time", "End Time", "Production Time", "Lunch Time", "Shift Hour")
                            else -> listOf("Code", "${selectedSection.shortLabel} Name", "Remark")
                        }
                        val rows = hrSectionRecords.map { r ->
                            when (selectedSection) {
                                UserMasterSection.USER_CATEGORY -> listOf(r.code, r.name, if (r.flagA) "Yes" else "No")
                                UserMasterSection.SHIFT -> listOf(r.code, r.name, r.entryType, r.calcType, r.refCode, r.ledgerName, r.subtitle)
                                else -> listOf(r.code, r.name, r.details)
                            }
                        }
                        val res = PrintAndExportService.exportCsvAndShare(context, "GVPL_${selectedSection.name}", headers, rows)
                        viewModel.showMessage(res.getOrElse { "CSV export failed" })
                    },
                    testTagPrefix = selectedSection.name.lowercase()
                )
            }

            if (hrSectionRecords.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${selectedSection.label} records",
                        subtitle = if (showSampleLoaders && missingDefaultsCount > 0) "Tap Add or Load Missing GVPL Defaults to populate this section."
                        else "Tap Add to populate this section."
                    )
                }
            } else {
                items(hrSectionRecords, key = { it.id }) { rec ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (rec.code.isNotBlank()) {
                                    Text(rec.code, style = MonoCodeStyle, color = t.accentPrimary)
                                }
                                Text(rec.name, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                if (selectedSection == UserMasterSection.USER_CATEGORY) {
                                    Spacer(Modifier.height(4.dp))
                                    StatusBadge(
                                        label = "OVER TIME: ${if (rec.flagA) "YES" else "NO"}",
                                        tone = if (rec.flagA) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                                    )
                                } else if (selectedSection != UserMasterSection.SHIFT && rec.details.isNotBlank()) {
                                    Text(rec.details, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                            }
                            if (session.isAdmin) {
                                AdaptiveRowActions(
                                    actions = listOf(
                                        ErpRowAction(
                                            id = "edit_hr_${rec.id}",
                                            label = "Edit ${rec.name}",
                                            shortLabel = "Edit",
                                            icon = GvplIcons.EditPen,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.PRIMARY,
                                            iconOnlyInline = true,
                                            testTag = "edit_hr_${rec.id}",
                                            onClick = { editingHrConfig = rec }
                                        ),
                                        ErpRowAction(
                                            id = "del_hr_${rec.id}",
                                            label = "Delete ${rec.name}",
                                            shortLabel = "Delete",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            tone = RowActionTone.DANGER,
                                            iconOnlyInline = true,
                                            testTag = "del_hr_${rec.id}",
                                            onClick = { viewModel.deleteRecord("config_masters", rec.id, rec.name) }
                                        )
                                    ),
                                    menuTag = "hr_actions_${rec.id}"
                                )
                            }
                        }

                        if (selectedSection == UserMasterSection.SHIFT) {
                            Spacer(Modifier.height(8.dp))
                            KeyValueLine("Shift Timing", "${rec.entryType.ifBlank { "-" }} → ${rec.calcType.ifBlank { "-" }}", isMono = true)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricPill("Production", rec.refCode.ifBlank { "-" }, t.successInk, Modifier.weight(1f))
                                MetricPill("Lunch", rec.ledgerName.ifBlank { "-" }, t.warningInk, Modifier.weight(1f))
                                MetricPill("Shift Hour", rec.subtitle.ifBlank { "-" }, t.textPrimary, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddEmp || editingEmp != null) {
        val base = editingEmp ?: EmployeeRecord(empCode = UserValidation.nextEmpCode(employees.map { it.empCode }))
        EmployeeMasterFormDialog(
            initial = base,
            configMasters = configMasters,
            members = members,
            existingEmployees = employees,
            onNavigateToCreator = { label, dest, sub ->
                showAddEmp = false
                editingEmp = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = selectedSection.name)
            },
            onDismiss = {
                showAddEmp = false
                editingEmp = null
            },
            onSave = { savedEmp, syncLinkedMember ->
                viewModel.saveEmployee(savedEmp, syncLinkedMember = syncLinkedMember)
                showAddEmp = false
                editingEmp = null
            }
        )
    }

    if (editingMember != null) {
        val m = editingMember!!
        val isSelfAdmin = m.uid == session.member?.uid && m.role.equals("admin", ignoreCase = true)
        QuickMemberRoleDialog(
            member = m,
            isSelfAdmin = isSelfAdmin,
            onDismiss = { editingMember = null },
            onSave = { role, active ->
                editingMember = null
                requestMemberAccessUpdate(m, role, active, m.permissions)
            }
        )
    }

    if (adminConfirmTarget != null) {
        val (targetMember, makeAdmin) = adminConfirmTarget!!
        val targetLabel = targetMember.displayName.ifBlank { targetMember.email }
        AlertDialog(
            onDismissRequest = { adminConfirmTarget = null },
            title = {
                Text(
                    text = if (makeAdmin) "Grant Full Admin Access?" else "Remove Admin Role?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = if (makeAdmin) {
                        "$targetLabel (${targetMember.email}) will receive full unrestricted Admin powers across all ${GvplUserCatalog.TOTAL_GENERAL_PAGES} pages, ${GvplUserCatalog.TOTAL_REPORT_PAGES} reports, user approvals, locked-record overrides, force deletes, backups, and promoting other Admins. The Primary Owner remains protected."
                    } else {
                        "Remove Admin privileges from $targetLabel (${targetMember.email}) and switch their role to Standard Staff?"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val role = if (makeAdmin) "admin" else "staff"
                        val perms = GvplUserCatalog.buildRolePreset(role)
                        val label = if (makeAdmin) "Grant Admin Role" else "Remove Admin Role"
                        adminConfirmTarget = null
                        requireAdminStepUp(label) {
                            requestMemberAccessUpdate(targetMember, role, true, perms)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (makeAdmin) t.accentPrimary else t.warningInk
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_admin_toggle_btn")
                ) {
                    Text(if (makeAdmin) "Confirm Make Admin" else "Confirm Remove Admin", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { adminConfirmTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Cloud Member <-> Employee Sync Overwrite Confirmation
    val mSync = memberSyncConfirm
    if (mSync != null) {
        AlertDialog(
            onDismissRequest = { memberSyncConfirm = null },
            title = {
                Text(
                    text = "Sync Linked Employee Profile?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "Updating ${mSync.member.displayName.ifBlank { mSync.member.email }} creates differences with linked employee ${mSync.linkedEmployee.name} (${mSync.linkedEmployee.empCode}):\n\n${mSync.driftSummary}\n\nChoose whether to update both records or only the Cloud account.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateMemberAccess(mSync.member, mSync.role, mSync.active, mSync.permissions, syncLinkedEmployee = true)
                        memberSyncConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = t.warningInk),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("member_sync_both_btn")
                ) {
                    Text("Sync Both", color = Color.White)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { memberSyncConfirm = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            viewModel.updateMemberAccess(mSync.member, mSync.role, mSync.active, mSync.permissions, syncLinkedEmployee = false)
                            memberSyncConfirm = null
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("member_sync_cloud_only_btn")
                    ) { Text("Cloud Only") }
                }
            }
        )
    }

    // Employee Active Toggle <-> Linked Cloud Member Overwrite Confirmation
    val eToggle = empToggleConfirm
    if (eToggle != null) {
        val nextState = if (eToggle.employee.active) "INACTIVE" else "ACTIVE"
        AlertDialog(
            onDismissRequest = { empToggleConfirm = null },
            title = {
                Text(
                    text = "Mark Employee $nextState?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "${eToggle.employee.name} is linked to Google Cloud account ${eToggle.linkedMember.email}. Should we also set their Cloud Sign-In access to $nextState?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.toggleEmployeeActive(eToggle.employee, syncLinkedMember = true)
                        empToggleConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (eToggle.employee.active) t.dangerInk else t.successInk
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("emp_toggle_sync_both_btn")
                ) {
                    Text("Sync Both", color = Color.White)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { empToggleConfirm = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            viewModel.toggleEmployeeActive(eToggle.employee, syncLinkedMember = false)
                            empToggleConfirm = null
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("emp_toggle_emp_only_btn")
                    ) { Text("Employee Only") }
                }
            }
        )
    }

    if (showAddHrConfig || editingHrConfig != null) {
        HrConfigFormDialog(
            section = selectedSection,
            initial = editingHrConfig,
            existingConfigs = configMasters,
            onDismiss = {
                showAddHrConfig = false
                editingHrConfig = null
            },
            onSave = {
                viewModel.saveConfigMaster(it)
                showAddHrConfig = false
                editingHrConfig = null
            }
        )
    }

    pendingAdminPinVerify?.let { (title, desc, onAuthorized) ->
        VerifyPinDialog(
            title = title,
            description = desc,
            expectedPinHash = appSettings.pinHash,
            failedAttempts = appSettings.pinFailedAttempts,
            lockoutUntilMs = appSettings.pinLockoutUntilMs,
            onLockoutChanged = { tries, until ->
                viewModel.updateAppSettings { it.copy(pinFailedAttempts = tries, pinLockoutUntilMs = until) }
            },
            onReauthVerify = { onOk, onErr ->
                reauthenticateWithGoogleErp(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = onOk,
                    onError = onErr,
                    onCancelled = { onErr("Google verification cancelled.") }
                )
            },
            confirmLabel = "Verify & Apply",
            onDismiss = { pendingAdminPinVerify = null },
            onVerified = {
                pendingAdminPinVerify = null
                onAuthorized()
            }
        )
    }
}
