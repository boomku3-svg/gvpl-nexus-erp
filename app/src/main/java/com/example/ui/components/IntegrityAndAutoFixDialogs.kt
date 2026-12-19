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
    var showForceConfirm by remember(state.recordId) { mutableStateOf(false) }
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
                border = BorderStroke(1.5.dp, t.dangerBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.dangerBg)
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
                                imageVector = GvplIcons.AlertTriangle,
                                contentDescription = "Deletion blocked warning",
                                tint = t.dangerInk,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "Delete Blocked — Record In Use",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.dangerInk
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
                            text = "This record is actively referenced in ${state.links.size} linked ERP record(s). Remove or unlink these references first so manufacturing, GST, and inventory history never break.",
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
                        horizontalArrangement = if (isAdmin && onForceDelete != null) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isAdmin && onForceDelete != null) {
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
    if (showForceConfirm && isAdmin && onForceDelete != null) {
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
    onClose: () -> Unit
) {
    val t = LocalGvplTheme.current
    val fixableIds = remember(issues) {
        issues.filter { it.autoFixable && it.patches.isNotEmpty() }.map { it.id }.toSet()
    }
    var selectedIds by remember(issues) { mutableStateOf(fixableIds) }

    LaunchedEffect(fixableIds) {
        selectedIds = fixableIds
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
                    .widthIn(max = 680.dp)
                    .heightIn(max = 680.dp),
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
                                    text = "${issues.size} check(s) found • ${fixableIds.size} safe auto-fixable",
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
                                        enabled = !isApplying,
                                        modifier = Modifier
                                            .heightIn(min = 44.dp)
                                            .testTag("autofix_undo_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.accentPrimary)
                                    ) {
                                        Text("Undo Last Fix", color = t.accentPrimary)
                                    }
                                }
                            }
                        }

                        if (issues.isEmpty()) {
                            EmptyStateCard(
                                title = "All ERP Data Healthy",
                                subtitle = "Zero Purchase-to-GRN mismatches, broken master links, or PRC math errors detected across Firestore.",
                                actionLabel = "Close",
                                onAction = onClose
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .heightIn(max = 380.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(issues, key = { it.id }) { issue ->
                                    val isChecked = issue.id in selectedIds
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
                                            .clickable(enabled = issue.autoFixable) {
                                                selectedIds = if (isChecked) selectedIds - issue.id else selectedIds + issue.id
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
                                                    if (issue.autoFixable) {
                                                        Checkbox(
                                                            checked = isChecked,
                                                            onCheckedChange = { checked ->
                                                                selectedIds = if (checked) selectedIds + issue.id else selectedIds - issue.id
                                                            },
                                                            colors = CheckboxDefaults.colors(checkedColor = t.accentPrimary)
                                                        )
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            StatusBadge(label = issue.severity.name, tone = tone)
                                                            StatusBadge(
                                                                label = if (issue.autoFixable) "AUTO-FIXABLE" else "REVIEW",
                                                                tone = if (issue.autoFixable) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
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
                        if (fixableIds.isNotEmpty()) {
                            Button(
                                onClick = { onApplyFixes(selectedIds) },
                                enabled = !isApplying && selectedIds.isNotEmpty(),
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
                                    Text("Apply ${selectedIds.size} Safe Fix${if (selectedIds.size == 1) "" else "es"}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
