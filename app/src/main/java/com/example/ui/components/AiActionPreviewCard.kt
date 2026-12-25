package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AgentAction
import com.example.data.AiActionExecutionOutcome
import com.example.data.AiActionExecutor
import com.example.data.ErpDestination
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun AiActionPreviewCard(
    action: AgentAction,
    canWrite: Boolean,
    onExecute: (editedPayload: Map<String, String>) -> AiActionExecutionOutcome,
    onJumpToRecord: (ErpDestination, String?) -> Unit,
    modifier: Modifier = Modifier,
    moduleLabel: String? = null,
    denyReason: String? = null
) {
    val t = LocalGvplTheme.current
    val isWrite = remember(action.type) { AiActionExecutor.isWriteAction(action.type) }
    val resolvedModuleLabel = remember(action.type, moduleLabel) {
        moduleLabel ?: AiActionExecutor.requiredModuleForAction(action.type)?.let {
            AiActionExecutor.moduleDisplayName(it)
        }
    }
    val effectiveCanWrite = canWrite && denyReason.isNullOrBlank()

    if (!isWrite) {
        OutlinedButton(
            onClick = { onExecute(action.payload) },
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("ai_action_nav_${action.type.lowercase()}"),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, t.accentPrimary)
        ) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.accentPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = GvplIcons.ChevronRight,
                contentDescription = action.label,
                tint = t.accentPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
        return
    }

    val fieldValues = remember(action) {
        mutableStateMapOf<String, String>().apply {
            putAll(action.payload)
        }
    }
    var isEditing by remember(action) { mutableStateOf(false) }
    var outcome by remember(action) { mutableStateOf<AiActionExecutionOutcome?>(null) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = when {
            outcome?.ok == true -> t.successBg
            !effectiveCanWrite -> t.warningBg
            else -> t.accentContainer
        },
        border = BorderStroke(
            1.dp,
            when {
                outcome?.ok == true -> t.successBorder
                !effectiveCanWrite -> t.warningBorder
                else -> t.accentBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_action_preview_${action.type.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (outcome?.ok == true) "SAVED TO ERP" else "PREVIEW ACTION CARD",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 10.sp),
                            color = when {
                                outcome?.ok == true -> t.successInk
                                !effectiveCanWrite -> t.warningInk
                                else -> t.accentPrimary
                            }
                        )
                        if (!resolvedModuleLabel.isNullOrBlank()) {
                            StatusBadge(
                                label = resolvedModuleLabel.uppercase(),
                                tone = if (effectiveCanWrite) BadgeTone.INFO else BadgeTone.WARNING
                            )
                        }
                    }
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                }
                if (fieldValues.isNotEmpty() && outcome?.ok != true && effectiveCanWrite) {
                    TextButton(
                        onClick = { isEditing = !isEditing },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.EditPen,
                            contentDescription = "Edit Action Card Fields",
                            tint = t.accentPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isEditing) "Done" else "Edit",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                    }
                }
            }

            if (fieldValues.isNotEmpty()) {
                HorizontalDivider(color = if (outcome?.ok == true) t.successBorder else t.accentBorder)
                if (isEditing && outcome?.ok != true) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        fieldValues.keys.toList().forEach { key ->
                            OutlinedTextField(
                                value = fieldValues[key].orEmpty(),
                                onValueChange = { fieldValues[key] = it },
                                label = { Text(formatFieldLabel(key), style = MaterialTheme.typography.labelSmall) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = t.accentPrimary,
                                    unfocusedBorderColor = t.border,
                                    focusedContainerColor = t.cardSurface,
                                    unfocusedContainerColor = t.cardSurface
                                )
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        fieldValues.entries.forEach { (key, value) ->
                            if (value.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = formatFieldLabel(key),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta,
                                        modifier = Modifier.weight(0.42f)
                                    )
                                    Text(
                                        text = value,
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                                        color = t.textPrimary,
                                        modifier = Modifier.weight(0.58f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val currentOutcome = outcome
            if (currentOutcome != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (currentOutcome.ok) t.cardSurface else t.dangerBg,
                    border = BorderStroke(1.dp, if (currentOutcome.ok) t.successBorder else t.dangerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentOutcome.message,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (currentOutcome.ok) t.successInk else t.dangerInk,
                            modifier = Modifier.weight(1f)
                        )
                        val jumpDest = currentOutcome.jumpDestination
                        if (currentOutcome.ok && jumpDest != null) {
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { onJumpToRecord(jumpDest, currentOutcome.jumpSubSection) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                                border = BorderStroke(1.dp, t.accentPrimary)
                            ) {
                                Text(
                                    currentOutcome.ctaLabel ?: "Open",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = t.accentPrimary
                                )
                            }
                        }
                    }
                }
            }

            if (outcome?.ok != true) {
                if (!effectiveCanWrite) {
                    Text(
                        text = denyReason?.takeIf { it.isNotBlank() }
                            ?: "Read-Only Account: Write permission required to save records.",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.warningInk
                    )
                }
                Button(
                    onClick = { outcome = onExecute(fieldValues.toMap()) },
                    enabled = effectiveCanWrite,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ai_confirm_save_${action.type.lowercase()}")
                ) {
                    Icon(GvplIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (effectiveCanWrite) "Confirm & Save to ERP" else "Permission Required",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

private fun formatFieldLabel(key: String): String {
    return key
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace("_", " ")
        .replaceFirstChar { it.uppercase() }
}
