package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AutoFixUndoEntry
import com.example.data.DeleteBlockerState
import com.example.data.DiagnosticIssue
import com.example.data.DiagnosticSeverity
import com.example.data.LinkedRecordRef
import com.example.data.SelfHealActivityEntry
import com.example.data.SelfHealStatus
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun LinkedRecordsBlockerDialog(
    state: DeleteBlockerState,
    isAdmin: Boolean = false,
    onForceDelete: (() -> Unit)? = null,
    onJumpToRecord: (LinkedRecordRef) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val isReverseMode = state.mode.equals("REVERSE", ignoreCase = true)
    val accentInk = if (isReverseMode) t.warningInk else t.dangerInk
    val accentBg = if (isReverseMode) t.warningBg else t.dangerBg
    val accentBorder = if (isReverseMode) t.warningBorder else t.dangerBorder
    var showForceConfirm by remember(state.recordId, state.mode) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .heightIn(max = 620.dp),
                shape = RoundedCornerShape(10.dp),
                color = t.cardSurface,
                border = BorderStroke(1.5.dp, accentBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentBg)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isReverseMode) GvplIcons.RotateBack else GvplIcons.AlertTriangle,
                                contentDescription = if (isReverseMode) "Reverse blocked warning" else "Deletion blocked warning",
                                tint = accentInk,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = if (isReverseMode) "Reverse Blocked — Downstream Linked" else "Delete Blocked — Record In Use",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accentInk
                                )
                                Text(
                                    text = state.targetLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("delete_blocker_close_btn")
                        ) {
                            Icon(GvplIcons.CloseX, contentDescription = "Close dialog", tint = t.textPrimary)
                        }
                    }

                    HorizontalDivider(color = t.border)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isReverseMode) {
                                "This entry has ${state.links.size} linked downstream record(s). Reverse those downstream stages first so stock, GST balances, and valve serials remain 100% consistent."
                            } else {
                                "This record is actively referenced in ${state.links.size} linked ERP record(s). Remove or unlink these references first so manufacturing, GST, and inventory history never break."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.links, key = { "${it.collectionName}_${it.recordId}_${it.docRef}" }) { link ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.headerSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                StatusBadge(label = link.module, tone = BadgeTone.INFO)
                                                Text(
                                                    text = link.docRef,
                                                    style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                                    color = t.accentPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = link.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { onJumpToRecord(link) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("blocker_jump_${link.recordId}"),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, t.accentPrimary),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text("Go", color = t.accentPrimary)
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = GvplIcons.ChevronRight,
                                                contentDescription = "Open ${link.module}",
                                                tint = t.accentPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = t.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = if (!isReverseMode && isAdmin && onForceDelete != null) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isReverseMode && isAdmin && onForceDelete != null) {
                            OutlinedButton(
                                onClick = { showForceConfirm = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("delete_blocker_force_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.dangerInk),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = t.dangerInk)
                            ) {
                                Text("Force Delete Anyway")
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("delete_blocker_ok_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Text("Understood")
                        }
                    }
                }
            }
        }
    }
    if (!isReverseMode && showForceConfirm && isAdmin && onForceDelete != null) {
        AlertDialog(
            onDismissRequest = { showForceConfirm = false },
            title = {
                Text(
                    "Force Delete Linked Record?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    "\"${state.targetLabel}\" is referenced by ${state.links.size} linked ERP record(s). " +
                        "Admin Force Delete bypasses the referential integrity guard and records an ADMIN_FORCE_DELETE entry in the Audit Trail.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showForceConfirm = false
                        onForceDelete()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_force_delete_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk)
                ) {
                    Text("Confirm Force Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showForceConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun AutoFixDiagnosticsDialog(
    issues: List<DiagnosticIssue>,
    isApplying: Boolean,
    lastUndo: AutoFixUndoEntry?,
    onApplyFixes: (Set<String>) -> Unit,
    onUndoLast: () -> Unit,
    onClose: () -> Unit,
    auditLogs: List<com.example.data.AuditLogRecord> = emptyList(),
    canApplyIssue: (DiagnosticIssue) -> Boolean = { true },
    canUndoLast: Boolean = true,
    selfHealActivity: List<SelfHealActivityEntry> = emptyList(),
    isSelfHealing: Boolean = false,
    onRunSelfHeal: (() -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    var activeTab by remember { mutableStateOf("ISSUES") } // ISSUES | HISTORY
    var severityFilter by remember { mutableStateOf("ALL") }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var selectionOverrides by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    val fixableIssues = remember(issues) {
        issues.filter { it.autoFixable && it.patches.isNotEmpty() }
    }
    val permittedFixableIds = remember(fixableIssues, canApplyIssue) {
        fixableIssues.filter { canApplyIssue(it) }.map { it.id }.toSet()
    }
    fun isSelected(id: String): Boolean = selectionOverrides[id] ?: true
    val selectedIds = remember(permittedFixableIds, selectionOverrides) {
        permittedFixableIds.filter { isSelected(it) }.toSet()
    }

    val autoFixHistory = remember(auditLogs) {
        auditLogs.filter {
            it.module.contains("Auto-Fix", ignoreCase = true)
        }.take(40)
    }

    val filteredIssues = remember(issues, severityFilter, categoryFilter) {
        issues.filter { issue ->
            (severityFilter == "ALL" || issue.severity.name == severityFilter) &&
                (categoryFilter == "ALL" || issue.category.name == categoryFilter)
        }
    }

    val critCount = issues.count { it.severity == DiagnosticSeverity.CRITICAL }
    val warnCount = issues.count { it.severity == DiagnosticSeverity.WARNING }
    val infoCount = issues.count { it.severity == DiagnosticSeverity.INFO }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
                    .heightIn(max = 720.dp),
                shape = RoundedCornerShape(10.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.headerSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = GvplIcons.WrenchMaintenance,
                                contentDescription = "ERP Auto-Fix Diagnostics",
                                tint = t.accentPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "ERP Health & Auto-Fix Engine",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "${issues.size} check(s) found • ${fixableIssues.size} auto-fixable (${permittedFixableIds.size} permitted)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("autofix_close_btn")
                        ) {
                            Icon(GvplIcons.CloseX, contentDescription = "Close Auto-Fix", tint = t.textPrimary)
                        }
                    }

                    HorizontalDivider(color = t.border)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { activeTab = "ISSUES" },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("autofix_tab_issues"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (activeTab == "ISSUES") t.accentPrimary else t.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (activeTab == "ISSUES") t.accentContainer else t.cardSurface
                                )
                            ) {
                                Text(
                                    text = "Issues (${issues.size})",
                                    color = if (activeTab == "ISSUES") t.accentPrimary else t.textSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = { activeTab = "HISTORY" },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("autofix_tab_history"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (activeTab == "HISTORY") t.accentPrimary else t.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (activeTab == "HISTORY") t.accentContainer else t.cardSurface
                                )
                            ) {
                                Text(
                                    text = "History (${autoFixHistory.size + selfHealActivity.size})",
                                    color = if (activeTab == "HISTORY") t.accentPrimary else t.textSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (lastUndo != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = t.accentContainer,
                                border = BorderStroke(1.dp, t.accentBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Last Fix (${lastUndo.appliedAt})",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = t.accentPrimary
                                        )
                                        Text(
                                            text = lastUndo.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textPrimary
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onUndoLast,
                                        enabled = !isApplying && canUndoLast,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("autofix_undo_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, if (canUndoLast) t.accentPrimary else t.border)
                                    ) {
                                        Text(
                                            text = if (canUndoLast) "Undo Last Fix" else "Locked",
                                            color = if (canUndoLast) t.accentPrimary else t.textMeta
                                        )
                                    }
                                }
                            }
                        }

                        if (activeTab == "HISTORY") {
                            if (autoFixHistory.isEmpty() && selfHealActivity.isEmpty()) {
                                EmptyStateCard(
                                    title = "No Auto-Fix History Yet",
                                    subtitle = "Every applied Auto-Fix batch, autonomous Self-Heal sweep, and Undo rollback is logged here.",
                                    actionLabel = "View Issues",
                                    onAction = { activeTab = "ISSUES" }
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f, fill = false)
                                        .heightIn(max = 380.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(selfHealActivity, key = { "heal_${it.id}" }) { entry ->
                                        val healTone = when (entry.status) {
                                            SelfHealStatus.APPLIED -> BadgeTone.SUCCESS
                                            SelfHealStatus.PARTIAL -> BadgeTone.WARNING
                                            SelfHealStatus.NO_ISSUES -> BadgeTone.INFO
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = t.headerSurface,
                                            border = BorderStroke(1.dp, t.accentBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    StatusBadge(
                                                        label = "SELF-HEAL • ${entry.trigger.name.replace('_', ' ')}",
                                                        tone = healTone
                                                    )
                                                    Text(
                                                        text = entry.timestamp,
                                                        style = MonoCodeStyle,
                                                        color = t.textMeta
                                                    )
                                                }
                                                Text(
                                                    text = entry.summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = t.textPrimary
                                                )
                                                Text(
                                                    text = "Integrity: ${entry.fixedIssues} • Legacy: ${entry.repairedLegacyDocs} • Retried: ${entry.retriedCollections}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t.textMeta
                                                )
                                            }
                                        }
                                    }
                                    items(autoFixHistory, key = { it.id.ifBlank { "${it.logTime}_${it.docRef}_${it.summary}" } }) { log ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = t.headerSurface,
                                            border = BorderStroke(1.dp, t.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    StatusBadge(
                                                        label = log.docRef.ifBlank { log.action },
                                                        tone = if (log.docRef.contains("Undo", true)) BadgeTone.WARNING else BadgeTone.SUCCESS
                                                    )
                                                    Text(
                                                        text = log.logTime,
                                                        style = MonoCodeStyle,
                                                        color = t.textMeta
                                                    )
                                                }
                                                Text(
                                                    text = log.summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = t.textPrimary
                                                )
                                                if (log.actorName.isNotBlank()) {
                                                    Text(
                                                        text = "By ${log.actorName}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = t.textMeta
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusBadge(
                                    label = "$critCount Critical",
                                    tone = if (critCount > 0) BadgeTone.DANGER else BadgeTone.NEUTRAL
                                )
                                StatusBadge(
                                    label = "$warnCount Warning",
                                    tone = if (warnCount > 0) BadgeTone.WARNING else BadgeTone.NEUTRAL
                                )
                                StatusBadge(
                                    label = "$infoCount Info",
                                    tone = BadgeTone.INFO
                                )
                            }

                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(listOf("ALL", "CRITICAL", "WARNING", "INFO")) { sev ->
                                    val active = severityFilter == sev
                                    Surface(
                                        onClick = { severityFilter = sev },
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (active) t.accentPrimary else t.headerSurface,
                                        border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = sev,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (active) Color.White else t.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            val categories = remember(issues) {
                                listOf("ALL") + issues.map { it.category.name }.distinct().sorted()
                            }
                            if (categories.size > 2) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(categories) { cat ->
                                        val active = categoryFilter == cat
                                        Surface(
                                            onClick = { categoryFilter = cat },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (active) t.accentContainer else t.pageBackground,
                                            border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = cat.replace("_", " "),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (active) t.accentPrimary else t.textMeta
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (filteredIssues.isEmpty()) {
                                EmptyStateCard(
                                    title = if (issues.isEmpty()) "All ERP Data Healthy" else "No Matching Issues",
                                    subtitle = if (issues.isEmpty()) {
                                        "Zero Purchase-to-GRN mismatches, broken master links, or PRC math errors detected across Firestore."
                                    } else {
                                        "Try clearing severity or category filters."
                                    },
                                    actionLabel = if (issues.isEmpty()) "Close" else "Reset Filters",
                                    onAction = {
                                        if (issues.isEmpty()) {
                                            onClose()
                                        } else {
                                            severityFilter = "ALL"
                                            categoryFilter = "ALL"
                                        }
                                    }
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f, fill = false)
                                        .heightIn(max = 360.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(filteredIssues, key = { it.id }) { issue ->
                                        val permitted = issue.autoFixable && issue.patches.isNotEmpty() && canApplyIssue(issue)
                                        val isChecked = permitted && isSelected(issue.id)
                                        val tone = when (issue.severity) {
                                            DiagnosticSeverity.CRITICAL -> BadgeTone.DANGER
                                            DiagnosticSeverity.WARNING -> BadgeTone.WARNING
                                            DiagnosticSeverity.INFO -> BadgeTone.INFO
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = t.headerSurface,
                                            border = BorderStroke(1.dp, if (isChecked) t.accentBorder else t.border),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = permitted) {
                                                    selectionOverrides = selectionOverrides + (issue.id to !isChecked)
                                                }
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        if (issue.autoFixable && issue.patches.isNotEmpty()) {
                                                            Checkbox(
                                                                checked = isChecked,
                                                                enabled = permitted,
                                                                onCheckedChange = { checked ->
                                                                    selectionOverrides = selectionOverrides + (issue.id to checked)
                                                                },
                                                                colors = CheckboxDefaults.colors(checkedColor = t.accentPrimary)
                                                            )
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                StatusBadge(label = issue.severity.name, tone = tone)
                                                                StatusBadge(
                                                                    label = when {
                                                                        !issue.autoFixable -> "REVIEW"
                                                                        permitted -> "AUTO-FIXABLE"
                                                                        else -> "LOCKED"
                                                                    },
                                                                    tone = when {
                                                                        !issue.autoFixable -> BadgeTone.NEUTRAL
                                                                        permitted -> BadgeTone.SUCCESS
                                                                        else -> BadgeTone.WARNING
                                                                    }
                                                                )
                                                            }
                                                            Spacer(Modifier.height(4.dp))
                                                            Text(
                                                                text = issue.title,
                                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                                color = t.textPrimary
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = issue.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = t.textSecondary
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = t.cardSurface,
                                                    border = BorderStroke(1.dp, t.border),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Text(
                                                            text = "Before: ${issue.beforeSummary}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = t.dangerInk
                                                        )
                                                        Text(
                                                            text = "After: ${issue.afterSummary}",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = t.successInk
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = t.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onClose,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Close", color = t.textSecondary)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onRunSelfHeal != null) {
                                OutlinedButton(
                                    onClick = onRunSelfHeal,
                                    enabled = !isApplying && !isSelfHealing,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("autofix_run_self_heal_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) {
                                    Text(
                                        text = if (isSelfHealing) "Healing..." else "Run AI Self-Heal",
                                        color = t.accentPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (activeTab == "ISSUES" && permittedFixableIds.isNotEmpty()) {
                                Button(
                                    onClick = { onApplyFixes(selectedIds) },
                                    enabled = !isApplying && !isSelfHealing && selectedIds.isNotEmpty(),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("autofix_apply_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                ) {
                                    if (isApplying) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Applying...")
                                    } else {
                                        Text("Apply ${selectedIds.size} Fix${if (selectedIds.size == 1) "" else "es"}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
