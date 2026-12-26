package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BomDefinitionRecord
import com.example.data.BomTreeNode
import com.example.data.ItemRecord
import com.example.data.MrpAndBomTreeEngine
import com.example.data.MultiLevelBomStep
import com.example.data.PartyRecord
import com.example.data.ProductionCatalog
import com.example.data.PurchaseDocRecord
import com.example.data.StoreTxnRecord
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale
import kotlin.math.max

private data class BomRoutingGroup(
    val bomNo: String,
    val itemName: String,
    val level: Int,
    val steps: List<MultiLevelBomStep>
)

@Composable
fun MultiLevelBomTreeDialog(
    rootItemName: String,
    items: List<ItemRecord>,
    bomDefinitions: List<BomDefinitionRecord>,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var tab by remember { mutableStateOf("ITEM_TREE") }
    var rootQtyText by remember { mutableStateOf("1") }
    val rootQty = max(1.0, rootQtyText.toDoubleOrNull() ?: 1.0)

    val tree = remember(rootItemName, rootQty, items, bomDefinitions) {
        MrpAndBomTreeEngine.buildMultiLevelBomTree(
            rootItemName = rootItemName,
            rootQty = rootQty,
            items = items,
            bomDefinitions = bomDefinitions
        )
    }

    val flatNodes = remember(tree) {
        val list = mutableListOf<BomTreeNode>()
        fun walk(n: BomTreeNode) {
            list += n
            n.children.forEach(::walk)
        }
        walk(tree)
        list
    }
    val hasCycle = remember(flatNodes) { flatNodes.any { it.isCycle } }
    val totalEstCost = remember(flatNodes) {
        flatNodes.filter { it.children.isEmpty() }.sumOf { it.cumulativeQty * it.unitCost }
    }
    val routingGroups = remember(flatNodes, items, bomDefinitions) {
        val engBoms = MrpAndBomTreeEngine.extractEngineeringBoms(bomDefinitions)
        val seen = mutableSetOf<String>()
        val groups = mutableListOf<BomRoutingGroup>()
        flatNodes.forEach { n ->
            if (n.childBomId.isNotBlank() || n.level == 0) {
                val key = n.childBomId.ifBlank { n.itemName }
                if (seen.add(key)) {
                    val matchedItem = items.firstOrNull { it.itemName.equals(n.itemName, true) }
                    val bom = MrpAndBomTreeEngine.findBomForTarget(n.itemName, n.partCode, items, engBoms, n.childBomId)
                    val steps = MrpAndBomTreeEngine.extractRoutingStepsFromBom(bom, matchedItem, items)
                    if (steps.isNotEmpty()) {
                        groups += BomRoutingGroup(
                            bomNo = n.childBomNo.ifBlank { bom?.drawingNo ?: n.partCode },
                            itemName = n.itemName,
                            level = n.level,
                            steps = steps
                        )
                    }
                }
            }
        }
        groups
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Multi-Level BOM Tree — $rootItemName") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = tab == "ITEM_TREE",
                        onClick = { tab = "ITEM_TREE" },
                        label = { Text("Item Tree (${flatNodes.size})") }
                    )
                    FilterChip(
                        selected = tab == "ROUTING",
                        onClick = { tab = "ROUTING" },
                        label = { Text("Routing (${routingGroups.sumOf { it.steps.size }})") }
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ErpTextField(
                        value = rootQtyText,
                        onValueChange = { rootQtyText = it },
                        label = "Parent Qty",
                        modifier = Modifier.weight(0.55f)
                    )
                    MetricPill(
                        label = "Roll-Up Cost",
                        value = "INR ${String.format(Locale.US, "%,.2f", totalEstCost)}",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (hasCycle) {
                    Surface(color = t.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Circular BOM dependency detected. Break the loop before releasing MRP.",
                            color = t.dangerInk,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (tab == "ITEM_TREE") {
                    flatNodes.forEach { n ->
                        val bg = when {
                            n.isCycle -> t.dangerBg
                            n.level == 0 -> t.accentContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (n.level * 12).dp)
                        ) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "L${n.level} • ${n.itemName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        n.executionType,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = t.accentPrimary
                                    )
                                }
                                Text(
                                    "Qty: ${ErpFormatters.qty(n.cumulativeQty)} ${n.uom} (${n.qtyPerParent}/parent) | Stage: ${n.stageUsed} | LT: ${n.leadTimeDays}d",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                if (n.childBomNo.isNotBlank()) {
                                    Text("Child BOM: ${n.childBomNo}", style = MonoCodeStyle, color = t.accentPrimary)
                                }
                            }
                        }
                    }
                } else {
                    if (routingGroups.isEmpty()) {
                        Text(
                            "No process routing operations configured on this BOM hierarchy yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    } else {
                        routingGroups.forEach { grp ->
                            Surface(
                                color = t.accentContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "L${grp.level} — ${grp.itemName} (${grp.bomNo})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    grp.steps.forEach { st ->
                                        Text(
                                            "${st.processNo}: ${st.processName} [${st.executionType}] • ${st.leadTimeDays}d • INR ${String.format(Locale.US, "%.2f", st.processCost)}${if (st.requiresQcInspection) " • QC" else ""}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PrHistoryIntelligenceDialog(
    itemName: String,
    purchaseDocs: List<PurchaseDocRecord>,
    storeTxns: List<StoreTxnRecord>,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val intel = remember(itemName, purchaseDocs, storeTxns) {
        MrpAndBomTreeEngine.buildPrHistoryIntelligence(itemName, purchaseDocs, storeTxns)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PO & GRN Details — $itemName") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricPill("Last PO", "${intel.lastPoNo} (${intel.lastPoDate})", modifier = Modifier.weight(1f))
                    MetricPill("Last Rate", "INR ${String.format(Locale.US, "%.2f", intel.lastUnitRate)}", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricPill("Open PR", ErpFormatters.qty(intel.openPrQty), modifier = Modifier.weight(1f))
                    MetricPill("Open PO", ErpFormatters.qty(intel.openPoQty), modifier = Modifier.weight(1f))
                }
                Text("Last Supplier: ${intel.lastSupplier}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text("Last GRN: ${intel.lastGrnNo} (${intel.lastGrnDate}) • Heat: ${intel.lastHeatNos}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)

                HorizontalDivider()
                Text("Recent Purchase Orders (${intel.recentPos.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (intel.recentPos.isEmpty()) {
                    Text("No PO history found.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                } else {
                    intel.recentPos.forEach { po ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Text("${po.docNo} (${po.docDate}) — ${po.partyName.ifBlank { "-" }}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Qty: ${po.qty} | Rate: INR ${String.format(Locale.US, "%.2f", po.rate)} | Pend: ${po.pendingQty}${if (po.soRef.isNotBlank()) " | SO: ${po.soRef}" else ""}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Recent Store GRNs (${intel.recentGrns.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (intel.recentGrns.isEmpty()) {
                    Text("No GRN history found.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                } else {
                    intel.recentGrns.forEach { grn ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Text("${grn.docNo} (${grn.txnDate}) — ${grn.partyName.ifBlank { "-" }}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text("Recv: ${grn.qty} | Acc: ${grn.acceptedQty} | Heat: ${grn.heatNo}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun BulkMrpPurchaseDialog(
    selectedRows: List<ProductionCatalog.MrpForecastRow>,
    parties: List<PartyRecord>,
    onDismiss: () -> Unit,
    onCreateBulk: (mode: String, supplierName: String) -> Unit
) {
    val suppliers = remember(parties) {
        parties.filter { it.partyType in listOf("SUPPLIER", "VENDOR", "BOTH") }
    }
    var mode by remember { mutableStateOf("PR") }
    var supplierName by remember { mutableStateOf(suppliers.firstOrNull()?.companyName.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk Procurement (${selectedRows.size} Shortage Items)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == "PR",
                        onClick = { mode = "PR" },
                        label = { Text("Consolidated PR (Indent)") }
                    )
                    FilterChip(
                        selected = mode == "PO",
                        onClick = { mode = "PO" },
                        label = { Text("Consolidated PO") }
                    )
                }
                if (mode == "PO") {
                    ErpSearchableDropdownField(
                        label = "Approved Supplier *",
                        selectedValue = supplierName,
                        options = suppliers.map {
                            SearchableOption(
                                value = it.companyName,
                                label = it.companyName,
                                sublabel = it.gstin.ifBlank { it.city }
                            )
                        },
                        onSelect = { supplierName = it },
                        allowCustom = true
                    )
                }
                Text(
                    "Items: ${selectedRows.joinToString(", ") { "${it.itemName} (${ErpFormatters.qty(it.netShortage)})" }}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreateBulk(mode, supplierName.trim()) },
                enabled = selectedRows.isNotEmpty() && (mode == "PR" || supplierName.isNotBlank()),
                colors = ButtonDefaults.buttonColors(containerColor = if (mode == "PO") GvplRoyalBlue else ForestGreen),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (mode == "PO") "Create Bulk PO" else "Create Bulk PR")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
