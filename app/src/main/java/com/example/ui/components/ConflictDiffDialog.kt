package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ConflictAnalysisResult
import com.example.data.ConflictDiffEngine
import com.example.data.FieldDiffItem
import com.example.data.FieldDiffKind
import com.example.data.FieldResolutionChoice
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

/**
 * Interactive side-by-side / stacked field diff dialog for simultaneous
 * Store, QC, Production, or Sales edits on Android.
 * Enforces >= 48.dp touch targets on all selection controls.
 */
@Composable
fun ConflictDiffDialog(
    analysis: ConflictAnalysisResult,
    saving: Boolean = false,
    onApplyMerge: (List<FieldDiffItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var items by remember(analysis) { mutableStateOf(analysis.items) }
    var showUnchanged by remember { mutableStateOf(false) }

    val visibleItems = remember(items, showUnchanged) {
        if (showUnchanged) items else items.filter { it.kind != FieldDiffKind.SAME }
    }
    val conflictCount = remember(items) { items.count { it.kind == FieldDiffKind.CONFLICT } }
    val mineCount = remember(items) { items.count { it.kind != FieldDiffKind.SAME && it.resolution == FieldResolutionChoice.MINE } }
    val serverCount = remember(items) { items.count { it.kind != FieldDiffKind.SAME && it.resolution == FieldResolutionChoice.SERVER } }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .testTag("conflict_diff_dialog"),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.warningBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.warningBg)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Simultaneous Edit — Review & Merge",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.warningInk
                        )
                        Text(
                            text = "${analysis.label} (${analysis.entityType}) | $conflictCount conflicts | Mine $mineCount / Server $serverCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                    IconButton(
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier.testTag("conflict_diff_close_btn")
                    ) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close conflict review", tint = t.textPrimary, modifier = Modifier.size(18.dp))
                    }
                }

                HorizontalDivider(color = t.border)

                // Bulk Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.pageBackground)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { items = ConflictDiffEngine.setBulkResolution(items, FieldResolutionChoice.MINE) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("conflict_keep_all_mine_btn")
                    ) {
                        Text("Keep All Mine", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { items = ConflictDiffEngine.setBulkResolution(items, FieldResolutionChoice.SERVER) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("conflict_use_all_server_btn")
                    ) {
                        Text("Use All Server", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (showUnchanged) "Changed Only" else "Show All",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.accentPrimary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { showUnchanged = !showUnchanged }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }

                HorizontalDivider(color = t.border)

                // Field Rows
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleItems, key = { it.key }) { item ->
                        val isSame = item.kind == FieldDiffKind.SAME
                        val isConflict = item.kind == FieldDiffKind.CONFLICT
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isConflict) t.dangerBg.copy(alpha = 0.4f) else t.pageBackground,
                            border = BorderStroke(1.dp, if (isConflict) t.dangerBorder else t.border)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.label} (${item.category})",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary
                                    )
                                    StatusBadge(
                                        label = when (item.kind) {
                                            FieldDiffKind.CONFLICT -> "CONFLICT"
                                            FieldDiffKind.SERVER_ONLY -> "SERVER"
                                            FieldDiffKind.LOCAL_ONLY -> "MINE"
                                            FieldDiffKind.SAME -> "SAME"
                                        },
                                        tone = when (item.kind) {
                                            FieldDiffKind.CONFLICT -> BadgeTone.DANGER
                                            FieldDiffKind.SERVER_ONLY -> BadgeTone.WARNING
                                            FieldDiffKind.LOCAL_ONLY -> BadgeTone.SUCCESS
                                            FieldDiffKind.SAME -> BadgeTone.NEUTRAL
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DiffOptionBox(
                                        label = "Mine",
                                        value = item.localValue,
                                        selected = !isSame && item.resolution == FieldResolutionChoice.MINE,
                                        enabled = !isSame,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            items = ConflictDiffEngine.setFieldResolution(
                                                items, item.key, FieldResolutionChoice.MINE
                                            )
                                        }
                                    )
                                    DiffOptionBox(
                                        label = "Server",
                                        value = item.serverValue,
                                        selected = !isSame && item.resolution == FieldResolutionChoice.SERVER,
                                        enabled = !isSame,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            items = ConflictDiffEngine.setFieldResolution(
                                                items, item.key, FieldResolutionChoice.SERVER
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = t.border)

                // Footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("conflict_cancel_btn")
                    ) {
                        Text("Back to Edit")
                    }
                    Spacer(Modifier.size(8.dp))
                    Button(
                        enabled = !saving,
                        onClick = { onApplyMerge(items) },
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("conflict_apply_merge_btn")
                    ) {
                        Text(if (saving) "Applying..." else "Apply Merged Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffOptionBox(
    label: String,
    value: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) t.accentPrimary.copy(alpha = 0.12f) else t.cardSurface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) t.accentPrimary else t.border)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = if (selected) "$label (Selected)" else label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (selected) t.accentPrimary else t.textMeta
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MonoCodeStyle,
                color = t.textPrimary
            )
        }
    }
}
