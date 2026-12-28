package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ValveSerialCounterEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@Composable
fun ValveSerialConfigSection(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val counters by viewModel.systemCounters.collectAsStateWithLifecycle()
    val serials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val canManage = remember(session) {
        session.isAdmin || viewModel.canCurrentUserWrite("Configuration") || viewModel.canCurrentUserModify("Configuration")
    }

    val activeDoc = remember(counters) {
        counters.firstOrNull { it.id == ValveSerialCounterEngine.COUNTER_DOC_ID }
            ?: counters.firstOrNull { it.counterType == "VALVE_SERIAL" }
    }
    val cloudCfg = remember(activeDoc) { ValveSerialCounterEngine.fromRecord(activeDoc) }

    var prefixText by remember { mutableStateOf(cloudCfg.prefix) }
    var padText by remember { mutableStateOf(cloudCfg.padLength.toString()) }
    var seqText by remember { mutableStateOf(cloudCfg.lastSeq.toString()) }
    var reasonText by remember { mutableStateOf("") }
    var dirty by remember { mutableStateOf(false) }

    LaunchedEffect(cloudCfg, dirty) {
        if (!dirty) {
            prefixText = cloudCfg.prefix
            padText = cloudCfg.padLength.toString()
            seqText = cloudCfg.lastSeq.toString()
        }
    }

    val cleanPrefix = ValveSerialCounterEngine.sanitizePrefix(prefixText)
    val safePad = ValveSerialCounterEngine.clampPadLength(padText.toIntOrNull() ?: cloudCfg.padLength)
    val safeSeq = (seqText.toLongOrNull() ?: cloudCfg.lastSeq).coerceAtLeast(0L)
    val highestExisting = remember(serials, cleanPrefix) {
        ValveSerialCounterEngine.inferHighestSeqForPrefix(serials, cleanPrefix)
    }
    val nextPreview = ValveSerialCounterEngine.formatValveSerial(cleanPrefix, safeSeq + 1L, safePad)
    val batchPreview = "${ValveSerialCounterEngine.formatValveSerial(cleanPrefix, safeSeq + 1L, safePad)} .. ${ValveSerialCounterEngine.formatValveSerial(cleanPrefix, safeSeq + 5L, safePad)}"
    val needsReason = safeSeq < cloudCfg.lastSeq || cleanPrefix != cloudCfg.prefix || safePad != cloudCfg.padLength

    GvplCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Valve Serial Numbers",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = t.textPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Atomic cloud counter for AUTO-serialized Sales Orders",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(label = "NEXT: $nextPreview", tone = BadgeTone.INFO)
            }

            ErpTextField(
                value = prefixText,
                onValueChange = { if (canManage) { prefixText = it.uppercase().take(24); dirty = true } },
                label = "Serial Prefix (max 24 chars)",
                enabled = canManage,
                modifier = Modifier.testTag("valve_serial_prefix_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ErpTextField(
                    value = padText,
                    onValueChange = { if (canManage) { padText = it.filter { ch -> ch.isDigit() }.take(1); dirty = true } },
                    label = "Pad Length (2-8)",
                    enabled = canManage,
                    modifier = Modifier.weight(1f).testTag("valve_serial_pad_input")
                )
                ErpTextField(
                    value = seqText,
                    onValueChange = { if (canManage) { seqText = it.filter { ch -> ch.isDigit() }.take(9); dirty = true } },
                    label = "Last Sequence #",
                    enabled = canManage,
                    modifier = Modifier.weight(1f).testTag("valve_serial_lastseq_input")
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Live Preview", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary, fontWeight = FontWeight.Bold)
                    Text(nextPreview, style = MonoCodeStyle, color = t.textPrimary, fontWeight = FontWeight.Bold)
                    Text("Next 5: $batchPreview", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    if (cloudCfg.lastReservedRange.isNotBlank()) {
                        Text("Last reserved: ${cloudCfg.lastReservedRange}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                    if (highestExisting > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Highest existing ($cleanPrefix): ${ValveSerialCounterEngine.formatValveSerial(cleanPrefix, highestExisting, safePad)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            if (canManage && highestExisting > safeSeq) {
                                TextButton(onClick = { seqText = highestExisting.toString(); dirty = true }) {
                                    Text("Sync #$highestExisting")
                                }
                            }
                        }
                    }
                }
            }

            if (canManage) {
                ErpTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it.take(300) },
                    label = if (needsReason) "Override Audit Reason (Required)" else "Audit Reason (Optional)",
                    modifier = Modifier.testTag("valve_serial_override_reason")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dirty) {
                        OutlinedButton(
                            onClick = {
                                prefixText = cloudCfg.prefix
                                padText = cloudCfg.padLength.toString()
                                seqText = cloudCfg.lastSeq.toString()
                                reasonText = ""
                                dirty = false
                            }
                        ) {
                            Text("Reset")
                        }
                    }
                    Button(
                        onClick = {
                            if (needsReason && reasonText.trim().length < 5) {
                                viewModel.showMessage("Enter an audit reason (min 5 chars) when changing format or lowering sequence.")
                            } else {
                                viewModel.saveValveSerialCounterConfig(cleanPrefix, safePad, safeSeq, reasonText.trim())
                                reasonText = ""
                                dirty = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                        modifier = Modifier.testTag("valve_serial_save_btn")
                    ) {
                        Text("Save Serial Config")
                    }
                }
            } else {
                Text(
                    "Read-only: Only Workspace Administrators or Configuration managers can edit serial numbering.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            if (cloudCfg.overrideAuditReason.isNotBlank()) {
                Text(
                    "Last override note: ${cloudCfg.overrideAuditReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
        }
    }
}
