package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.SalesOrder360Dossier
import com.example.ui.components.ErpFormatters
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun WeightedOrderProgressBar(
    pct: Int,
    bottleneckLabel: String,
    bottleneckTone: String,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    val safePct = pct.coerceIn(0, 100)
    val badgeTone = when (bottleneckTone) {
        "success" -> BadgeTone.SUCCESS
        "danger" -> BadgeTone.DANGER
        "warn" -> BadgeTone.WARNING
        else -> BadgeTone.INFO
    }
    val fillColor = when (bottleneckTone) {
        "success" -> t.successInk
        "danger" -> t.dangerInk
        "warn" -> t.warningInk
        else -> t.accentPrimary
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$safePct%", style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.textPrimary)
            StatusBadge(label = bottleneckLabel, tone = badgeTone)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(t.border)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safePct / 100f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(fillColor)
            )
        }
    }
}

@Composable
fun SalesOrder360DossierContent(dossier: SalesOrder360Dossier) {
    val t = LocalGvplTheme.current
    val prof = dossier.profitability
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Weighted Progress (RM 15% + Shop 45% + QC 20% + Dispatch 20%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textSecondary
                )
                WeightedOrderProgressBar(
                    pct = dossier.breakdown.weightedPct,
                    bottleneckLabel = dossier.bottleneckLabel,
                    bottleneckTone = dossier.bottleneckTone
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StageChipCell("RM 15%", "${dossier.breakdown.rmPct}%", Modifier.weight(1f))
                    StageChipCell("Shop 45%", "${dossier.breakdown.shopPct}%", Modifier.weight(1f))
                    StageChipCell("QC 20%", "${dossier.breakdown.qcPct}%", Modifier.weight(1f))
                    StageChipCell("Disp 20%", "${dossier.breakdown.dispatchPct}%", Modifier.weight(1f))
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Profitability Summary", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                KeyValueLine("SO Value", ErpFormatters.inr(prof.soValue))
                KeyValueLine("RM Cost", ErpFormatters.inr(prof.rmCost))
                KeyValueLine("Outsource Cost", ErpFormatters.inr(prof.outsourceCost))
                KeyValueLine("Est. Total Cost", ErpFormatters.inr(prof.totalEstimatedCost))
                KeyValueLine(
                    "Gross Margin",
                    "${ErpFormatters.inr(prof.grossMargin)} (${prof.marginPct}%)"
                )
            }
        }

        Text("Order Lines (${dossier.lines.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
        dossier.lines.forEach { ln ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ln.line.itemName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${ln.soLineKey} • Qty: ${ErpFormatters.qty(ln.orderQty)} ${ln.line.uom} • Serial: ${ln.line.serialMode.ifBlank { "NONE" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    WeightedOrderProgressBar(ln.breakdown.weightedPct, ln.bottleneckLabel, ln.bottleneckTone)
                    if (ln.serials.isNotEmpty()) {
                        Text(
                            "Serials (${ln.serials.size}): ${ln.serials.joinToString(", ")}",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = t.border)
        Text("Linked Lifecycle Records", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
        KeyValueLine("RM Issues", "${dossier.linkedRmIssues.size}")
        KeyValueLine("PRCs", "${dossier.linkedPrcs.size} (${dossier.linkedPrcs.joinToString(", ") { it.prcNo }.ifBlank { "-" }})")
        KeyValueLine("Outsource Challans", "${dossier.linkedChallans.size} (${dossier.vendorNames.joinToString(", ").ifBlank { "-" }})")
        KeyValueLine("QC / Hydro Reports", "${dossier.linkedQcs.size}")
        KeyValueLine("Valve Serials", "${dossier.linkedSerials.size}")
        KeyValueLine("Packing / Dispatches", "${dossier.linkedPacking.size} / ${dossier.linkedDispatches.size}")
        KeyValueLine("Invoices", "${dossier.linkedInvoices.size} (${ErpFormatters.inr(prof.invoicedValue)})")
        if (dossier.heatNumbers.isNotEmpty()) {
            KeyValueLine("Heat Nos", dossier.heatNumbers.joinToString(", "))
        }
    }
}

@Composable
private fun StageChipCell(title: String, pct: String, modifier: Modifier = Modifier) {
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = t.cardSurface,
        border = BorderStroke(1.dp, t.border),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = t.textSecondary, maxLines = 1)
            Text(pct, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.textPrimary)
        }
    }
}

@Composable
fun SalesOrder360Dialog(
    dossier: SalesOrder360Dossier?,
    onDismiss: () -> Unit,
    onPrintDossier: ((SalesOrder360Dossier) -> Unit)? = null
) {
    if (dossier == null) return
    val t = LocalGvplTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("360° Order Cockpit — ${dossier.order.docNo}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${dossier.order.customerName} • Delivery: ${dossier.order.deliveryDate.ifBlank { "-" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SalesOrder360DossierContent(dossier)
            }
        },
        confirmButton = {
            if (onPrintDossier != null) {
                Button(
                    onClick = { onPrintDossier(dossier) },
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    modifier = Modifier.testTag("so_360_print_btn")
                ) {
                    Text("Print Dossier")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
