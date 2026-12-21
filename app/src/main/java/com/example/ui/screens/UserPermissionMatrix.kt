package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GvplUserCatalog
import com.example.data.PermissionModuleDef
import com.example.data.ReportModuleDef
import com.example.data.UserValidation
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.GvplCard
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.theme.LocalGvplTheme

@Composable
fun UserPermissionMatrixSection(
    subjects: List<AndroidPermissionSubject>,
    initialTargetKey: String,
    isAdmin: Boolean,
    onSavePermissions: (AndroidPermissionSubject, Map<String, String>, onResult: (Boolean) -> Unit) -> Unit,
    onCopyPermissions: (from: AndroidPermissionSubject, to: AndroidPermissionSubject, onResult: (Boolean) -> Unit) -> Unit
) {
    val t = LocalGvplTheme.current
    var permMode by remember { mutableStateOf("GENERAL") }
    var selectedKey by remember { mutableStateOf(initialTargetKey.ifBlank { subjects.firstOrNull()?.key.orEmpty() }) }
    var pendingSwitchKey by remember { mutableStateOf<String?>(null) }
    var copyOpen by remember { mutableStateOf(false) }

    LaunchedEffect(initialTargetKey, subjects) {
        if (initialTargetKey.isNotBlank() && subjects.any { it.key == initialTargetKey }) {
            selectedKey = initialTargetKey
        } else if (selectedKey.isBlank() && subjects.isNotEmpty()) {
            selectedKey = subjects.first().key
        }
    }

    val activeSubject = remember(subjects, selectedKey) {
        subjects.firstOrNull { it.key == selectedKey }
    }

    val permsFingerprint = remember(activeSubject?.permissions) {
        UserValidation.permissionFingerprint(activeSubject?.permissions)
    }
    var draft by remember(activeSubject?.key) {
        mutableStateOf(activeSubject?.permissions.orEmpty())
    }
    var dirty by remember(activeSubject?.key) { mutableStateOf(false) }

    LaunchedEffect(activeSubject?.key, permsFingerprint) {
        if (!dirty && activeSubject != null) {
            draft = activeSubject.permissions
        }
    }

    var expandedGeneral by remember {
        mutableStateOf(setOf("configuration", "user_master"))
    }
    var expandedReports by remember {
        mutableStateOf(setOf("purchase", "production"))
    }

    val (genCount, rptCount) = remember(draft) { GvplUserCatalog.countGranted(draft) }
    val draftNormalized = remember(draft) { GvplUserCatalog.summarizeModulePermissions(draft) }
    val effectiveMode = remember(draftNormalized, activeSubject?.member?.role) {
        GvplUserCatalog.effectiveAccessMode(draftNormalized, activeSubject?.member?.role)
    }

    val syncDrift = remember(activeSubject) {
        UserValidation.evaluateSyncDrift(activeSubject?.employee, activeSubject?.member)
    }

    fun toggleAction(pageKey: String, action: Char, checked: Boolean) {
        val flags = GvplUserCatalog.parsePermFlags(draft[pageKey])
        if (checked) {
            flags.add(action)
            if (action != 'R') flags.add('R')
        } else {
            flags.remove(action)
            if (action == 'R') flags.clear()
        }
        val next = draft.toMutableMap()
        val serialized = GvplUserCatalog.serializePermFlags(flags)
        if (serialized.isNotEmpty()) next[pageKey] = serialized else next.remove(pageKey)
        draft = next
        dirty = true
    }

    fun toggleGeneralModuleAll(mod: PermissionModuleDef, checked: Boolean) {
        val next = draft.toMutableMap()
        mod.pages.forEach { p ->
            if (checked) next[p.key] = if (p.hasApprove) "RWMDA" else "RWMD"
            else next.remove(p.key)
        }
        draft = next
        dirty = true
    }

    fun toggleReportModuleAll(mod: ReportModuleDef, checked: Boolean) {
        val next = draft.toMutableMap()
        mod.reports.forEach { r ->
            if (checked) next[r.key] = "R" else next.remove(r.key)
        }
        draft = next
        dirty = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Top Controls Card
        GvplCard(contentPadding = PaddingValues(14.dp)) {
            val subjectOptions = remember(subjects) {
                subjects.map { SearchableOption(value = it.key, label = "${it.label} — ${it.subtitle}") }
            }

            ErpSearchableDropdownField(
                label = "Select Employee / Cloud Member",
                selectedValue = activeSubject?.key.orEmpty(),
                options = subjectOptions,
                onSelect = { chosenKey ->
                    val target = subjects.firstOrNull { it.key == chosenKey } ?: return@ErpSearchableDropdownField
                    if (target.key == selectedKey) return@ErpSearchableDropdownField
                    if (dirty) {
                        pendingSwitchKey = target.key
                    } else {
                        selectedKey = target.key
                    }
                },
                placeholder = "Search employee or cloud member",
                modifier = Modifier.testTag("perm_subject_dropdown")
            )

            // Unsaved-changes confirmation banner when switching users
            val switchTargetKey = pendingSwitchKey
            if (switchTargetKey != null) {
                val targetName = subjects.firstOrNull { it.key == switchTargetKey }?.label ?: "selected user"
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("perm_unsaved_switch_banner"),
                    shape = RoundedCornerShape(8.dp),
                    color = t.warningBg,
                    border = BorderStroke(1.dp, t.warningInk)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Unsaved Changes",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.warningInk
                        )
                        Text(
                            text = "You have unsaved permission edits for ${activeSubject?.label ?: "this user"}. Switch to $targetName and discard edits?",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { pendingSwitchKey = null },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("perm_stay_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary)
                            ) { Text("Stay Here", color = t.accentPrimary, maxLines = 1) }
                            Button(
                                onClick = {
                                    dirty = false
                                    selectedKey = switchTargetKey
                                    pendingSwitchKey = null
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("perm_discard_switch_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk)
                            ) { Text("Discard & Switch", color = Color.White, maxLines = 1) }
                        }
                    }
                }
            }

            // Permission Drift Banner
            if (activeSubject != null && syncDrift.hasDrift) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("perm_drift_banner"),
                    shape = RoundedCornerShape(8.dp),
                    color = t.warningBg,
                    border = BorderStroke(1.dp, t.warningInk)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Permission Drift Detected",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.warningInk
                        )
                        Text(
                            text = syncDrift.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textPrimary
                        )
                        if (isAdmin) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        draft = activeSubject.employee?.permissions.orEmpty()
                                        dirty = true
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("perm_load_emp_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.warningInk)
                                ) { Text("Load Employee Rules", color = t.warningInk, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                OutlinedButton(
                                    onClick = {
                                        draft = activeSubject.member?.permissions.orEmpty()
                                        dirty = true
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("perm_load_cloud_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) { Text("Load Cloud Rules", color = t.accentPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { permMode = "GENERAL" },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("perm_mode_general"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (permMode == "GENERAL") t.accentPrimary else t.headerSurface,
                        contentColor = if (permMode == "GENERAL") Color.White else t.textPrimary
                    )
                ) {
                    Text("General ($genCount/${GvplUserCatalog.TOTAL_GENERAL_PAGES})")
                }
                Button(
                    onClick = { permMode = "REPORT" },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("perm_mode_report"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (permMode == "REPORT") t.accentPrimary else t.headerSurface,
                        contentColor = if (permMode == "REPORT") Color.White else t.textPrimary
                    )
                ) {
                    Text("Report ($rptCount/${GvplUserCatalog.TOTAL_REPORT_PAGES})")
                }
                if (isAdmin) {
                    OutlinedButton(
                        onClick = { copyOpen = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("perm_copy_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.accentPrimary)
                    ) {
                        Text("Copy Permission", color = t.accentPrimary)
                    }
                }
            }

            if (activeSubject != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(
                        label = "EFFECTIVE: $effectiveMode",
                        tone = when (effectiveMode) {
                            "READ ONLY" -> BadgeTone.WARNING
                            "NO ACCESS" -> BadgeTone.DANGER
                            "FULL ADMIN" -> BadgeTone.INFO
                            else -> BadgeTone.SUCCESS
                        }
                    )
                    if (activeSubject.member != null) {
                        StatusBadge(label = "CLOUD: ${activeSubject.member.role.uppercase()}", tone = BadgeTone.INFO)
                    } else {
                        StatusBadge(label = "DIRECTORY PROFILE", tone = BadgeTone.NEUTRAL)
                    }
                    if (syncDrift.hasDrift) {
                        StatusBadge(label = "SYNC DRIFT", tone = BadgeTone.WARNING)
                    }
                    if (dirty) {
                        StatusBadge(label = "UNSAVED", tone = BadgeTone.WARNING)
                    }
                }
            }

            if (isAdmin && activeSubject != null) {
                Spacer(Modifier.height(10.dp))
                Text("Quick Role Presets", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "admin" to "Full Admin",
                        "manager" to "Manager",
                        "staff" to "Staff",
                        "operator" to "Operator",
                        "qc" to "QC",
                        "viewer" to "Read Only",
                        "clear" to "Clear"
                    ).forEach { (presetId, label) ->
                        OutlinedButton(
                            onClick = {
                                draft = GvplUserCatalog.buildRolePreset(presetId)
                                dirty = true
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("perm_preset_$presetId"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (presetId == "clear") t.dangerInk else t.border)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (presetId == "clear") t.dangerInk else t.textPrimary
                            )
                        }
                    }
                }
            }
        }

        if (!isAdmin) {
            GvplCard(backgroundColor = t.warningBg, borderColor = t.warningBorder, contentPadding = PaddingValues(12.dp)) {
                Text(
                    "View-only mode: Only GVPL Administrators can edit and save user permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk
                )
            }
        }

        // GENERAL PERMISSION ACCORDIONS (11 modules, dynamic page count)
        if (permMode == "GENERAL") {
            GvplUserCatalog.GENERAL_PERMISSION_MODULES.forEach { mod ->
                val isOpen = mod.id in expandedGeneral
                val grantedCount = mod.pages.count { GvplUserCatalog.parsePermFlags(draft[it.key]).isNotEmpty() }
                val allChecked = mod.pages.all { p ->
                    val f = GvplUserCatalog.parsePermFlags(draft[p.key])
                    val base = 'R' in f && 'W' in f && 'M' in f && 'D' in f
                    if (p.hasApprove) base && 'A' in f else base
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(t.accentPrimary)
                                .clickable {
                                    expandedGeneral = if (isOpen) expandedGeneral - mod.id else expandedGeneral + mod.id
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("perm_mod_${mod.id}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (isOpen) "−" else "+",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "${mod.label} ($grantedCount/${mod.pages.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = allChecked,
                                    enabled = isAdmin,
                                    onCheckedChange = { toggleGeneralModuleAll(mod, it) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Color.White,
                                        uncheckedColor = Color.White,
                                        checkmarkColor = t.accentPrimary
                                    )
                                )
                                Text("All", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }

                        if (isOpen) {
                            mod.pages.forEachIndexed { idx, page ->
                                val flags = GvplUserCatalog.parsePermFlags(draft[page.key])
                                if (idx > 0) HorizontalDivider(color = t.border)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${page.label}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val actions = if (page.hasApprove) {
                                            listOf('R' to "Read", 'W' to "Write", 'M' to "Modify", 'D' to "Delete", 'A' to "Approve")
                                        } else {
                                            listOf('R' to "Read", 'W' to "Write", 'M' to "Modify", 'D' to "Delete")
                                        }
                                        actions.forEach { (act, lbl) ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(
                                                    checked = act in flags,
                                                    enabled = isAdmin,
                                                    onCheckedChange = { toggleAction(page.key, act, it) },
                                                    colors = CheckboxDefaults.colors(checkedColor = t.accentPrimary)
                                                )
                                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // REPORT PERMISSION ACCORDIONS (6 modules, dynamic report count)
            GvplUserCatalog.REPORT_PERMISSION_MODULES.forEach { mod ->
                val isOpen = mod.id in expandedReports
                val grantedCount = mod.reports.count { 'R' in GvplUserCatalog.parsePermFlags(draft[it.key]) }
                val allChecked = mod.reports.all { 'R' in GvplUserCatalog.parsePermFlags(draft[it.key]) }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(t.accentPrimary)
                                .clickable {
                                    expandedReports = if (isOpen) expandedReports - mod.id else expandedReports + mod.id
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("rpt_mod_${mod.id}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (isOpen) "−" else "+",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "${mod.label} Reports ($grantedCount/${mod.reports.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = allChecked,
                                    enabled = isAdmin,
                                    onCheckedChange = { toggleReportModuleAll(mod, it) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Color.White,
                                        uncheckedColor = Color.White,
                                        checkmarkColor = t.accentPrimary
                                    )
                                )
                                Text("All", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }

                        if (isOpen) {
                            mod.reports.forEachIndexed { idx, rpt ->
                                val checked = 'R' in GvplUserCatalog.parsePermFlags(draft[rpt.key])
                                if (idx > 0) HorizontalDivider(color = t.border)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${rpt.label}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = t.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = checked,
                                            enabled = isAdmin,
                                            onCheckedChange = { toggleAction(rpt.key, 'R', it) },
                                            colors = CheckboxDefaults.colors(checkedColor = t.accentPrimary)
                                        )
                                        Text("Read", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Save Permission CTA Button
        if (isAdmin && activeSubject != null) {
            Button(
                onClick = {
                    onSavePermissions(activeSubject, draft) { ok ->
                        if (ok) dirty = false
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("save_permission_btn"),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
            ) {
                Text(
                    text = "SAVE PERMISSION (${activeSubject.label})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }

    if (copyOpen) {
        CopyPermissionDialog(
            subjects = subjects,
            defaultFromKey = selectedKey,
            onDismiss = { copyOpen = false },
            onCopy = { from, to ->
                onCopyPermissions(from, to) { ok ->
                    if (ok) {
                        dirty = false
                        selectedKey = to.key
                        copyOpen = false
                    }
                }
            }
        )
    }
}
