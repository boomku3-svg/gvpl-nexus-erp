package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Phase3Engines
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel

@Composable
fun UniversalQrLookupDialog(
    viewModel: ErpViewModel,
    initialCode: String = "",
    onOpenCameraScanner: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val storeTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val valveSerials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val vouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()

    var rawCode by remember(initialCode) { mutableStateOf(initialCode) }

    val resolved = remember(rawCode, storeTxns, prcs, valveSerials, dispatches, items, vouchers) {
        Phase3Engines.resolveUniversalQr(
            rawCode = rawCode,
            storeTxns = storeTxns,
            prcs = prcs,
            valveSerials = valveSerials,
            dispatches = dispatches,
            items = items,
            vouchers = vouchers
        )
    }

    val quickHints = remember(valveSerials, prcs, storeTxns, dispatches, vouchers, items) {
        buildList {
            valveSerials.firstOrNull()?.serialNo?.takeIf { it.isNotBlank() }?.let { add(it) }
            prcs.firstOrNull()?.prcNo?.takeIf { it.isNotBlank() }?.let { add(it) }
            storeTxns.firstOrNull { it.docNo.isNotBlank() }?.docNo?.let { add(it) }
            dispatches.firstOrNull { it.dispatchNo.isNotBlank() }?.dispatchNo?.let { add(it) }
            vouchers.firstOrNull { it.voucherNo.isNotBlank() }?.voucherNo?.let { add(it) }
            items.firstOrNull { it.itemCode.isNotBlank() }?.itemCode?.let { add(it) }
        }.distinct().take(6)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = t.cardSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = GvplIcons.QrScan,
                    contentDescription = "Universal QR Traceability",
                    tint = t.accentPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Universal QR / Barcode Lookup",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Valve Serial, 3.1 MTC, PRC, GRN, Rack Bin, DC, Invoice or Item",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = rawCode,
                    onValueChange = { rawCode = it },
                    label = { Text("Scan or Enter Code") },
                    placeholder = { Text("e.g. GVPL/26-27/0001, PRC-001, GRN-001, BIN:A-01") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_lookup_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenCameraScanner()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("qr_lookup_camera_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(GvplIcons.QrScan, contentDescription = "Scan with camera", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera Scan", style = MaterialTheme.typography.labelMedium)
                    }
                    if (rawCode.isNotBlank()) {
                        OutlinedButton(
                            onClick = { rawCode = "" },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Clear", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (quickHints.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Quick Tap Live Codes:",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickHints.forEach { hint ->
                                Surface(
                                    onClick = { rawCode = hint },
                                    shape = RoundedCornerShape(6.dp),
                                    color = t.headerSurface,
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Text(
                                        text = hint,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.accentPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (resolved != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.headerSurface,
                        border = BorderStroke(1.dp, t.accentBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_lookup_result_card")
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
                                StatusBadge(label = resolved.entityType, tone = BadgeTone.INFO)
                                StatusBadge(label = resolved.status, tone = BadgeTone.SUCCESS)
                            }
                            Text(
                                text = resolved.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            if (resolved.subtitle.isNotBlank()) {
                                Text(
                                    text = resolved.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            HorizontalDivider(color = t.border)
                            resolved.details.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else if (rawCode.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.warningBg,
                        border = BorderStroke(1.dp, t.warningInk),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No matching Valve Serial, PRC, GRN, Rack Bin, Dispatch, Invoice, or Item found for \"$rawCode\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (resolved != null) {
                Button(
                    onClick = {
                        viewModel.navigateTo(resolved.targetDestination)
                        onDismiss()
                    },
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("qr_lookup_open_module_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("Open ${resolved.targetDestination.title}")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
