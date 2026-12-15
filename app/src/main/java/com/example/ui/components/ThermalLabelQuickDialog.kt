package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.services.ShareAndLabelService
import com.example.services.ThermalLabelPayload
import com.example.services.ThermalLabelSize
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

/**
 * Reusable Thermal QR + Barcode Sticker Print Dialog supporting both
 * 100x50mm (Packing Box / Valve Nameplate) and 50x25mm (GRN Heat Tag / Rack Bin / PRC Traveler).
 */
@Composable
fun ThermalLabelQuickDialog(
    labels: List<ThermalLabelPayload>,
    defaultSize: ThermalLabelSize = ThermalLabelSize.TAG_50X25,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    var selectedSize by remember { mutableStateOf(defaultSize) }
    val preview = labels.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Thermal QR & Barcode Label Studio",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select thermal sticker roll size (${labels.size} label${if (labels.size == 1) "" else "s"} queued):",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThermalLabelSize.entries.forEach { sz ->
                        val active = selectedSize == sz
                        Surface(
                            onClick = { selectedSize = sz },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) t.accentContainer else t.cardSurface,
                            border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("thermal_size_${sz.name.lowercase()}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = sz.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) t.accentPrimary else t.textPrimary
                                )
                                Text(
                                    text = if (sz == ThermalLabelSize.BOX_100X50) {
                                        "Large barcode + 21x21 QR for dispatch boxes & valve plates"
                                    } else {
                                        "Compact tag for GRN heat batches, rack bins & shop travelers"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                    }
                }

                if (preview != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Label Preview",
                        style = MaterialTheme.typography.labelMedium,
                        color = t.textSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.pageBackground,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(preview.footerNote, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            Text(preview.code, style = MonoCodeStyle, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                            Text(preview.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                            if (preview.subtitle.isNotBlank()) {
                                Text(preview.subtitle, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            if (preview.heatOrBatch.isNotBlank()) {
                                Text("Heat/Batch: ${preview.heatOrBatch}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            if (preview.qtyOrSpec.isNotBlank()) {
                                Text("Spec/Qty: ${preview.qtyOrSpec}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Close")
                }
                Button(
                    onClick = {
                        ShareAndLabelService.printThermalLabels(context, labels, selectedSize)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("thermal_print_confirm_btn")
                ) {
                    Text("Print ${selectedSize.widthMm}x${selectedSize.heightMm}mm")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
