package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BomDefinitionRecord
import com.example.data.ItemRecord
import com.example.data.Phase3Engines
import com.example.data.PrcRecord
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun ValveBomSectionContent(
    viewModel: ErpViewModel,
    searchQuery: String,
    canWrite: Boolean,
    canDelete: Boolean
) {
    val extras = LocalGvplTheme.current
    val boms by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()

    var editingBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }
    var showCreateBom by remember { mutableStateOf(false) }
    var explodeBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }
    var workbenchBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }

    val filtered = remember(boms, searchQuery) {
        boms.filter {
            searchQuery.isBlank() ||
                it.parentItemName.contains(searchQuery, true) ||
                it.parentItemCode.contains(searchQuery, true) ||
                it.drawingNo.contains(searchQuery, true) ||
                it.remark.contains(searchQuery, true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Structured Valve BOM & Drawing Revisions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Multi-level valve parts list (Body, Bonnet, Stem, Seat, Gland, Bolts) with 1-tap PRC RM Auto-Issue.", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                }
                if (canWrite) {
                    Button(onClick = { showCreateBom = true }, modifier = Modifier.testTag("add_valve_bom_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add BOM", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add BOM")
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Text(
                "No Structured Valve BOMs defined yet. Tap Add BOM to link raw material & trim components with Drawing Revision.",
                style = MaterialTheme.typography.bodyMedium,
                color = extras.textMeta,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        }

        filtered.forEach { bom ->
            val lines = remember(bom.bomLinesJson) { Phase3Engines.parseBomLines(bom.bomLinesJson) }
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.AccountTree, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text(bom.parentItemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Dwg: ${bom.drawingNo.ifBlank { "-" }} (${bom.drawingRev}) | Code: ${bom.parentItemCode.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extras.textMeta
                                )
                            }
                        }
                        Surface(
                            color = if (bom.status == "ACTIVE") extras.successBg else extras.warningBg,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(bom.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        "${lines.size} Component(s) | Est. Unit Cost: INR ${String.format(Locale.US, "%,.2f", bom.totalEstCost)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    lines.take(4).forEach { ln ->
                        Text(
                            "- ${ln.partName} (${ln.materialGrade.ifBlank { ln.componentType }}): ${ln.qtyPerValve} ${ln.uom} @ INR ${String.format(Locale.US, "%.2f", ln.unitCost)} [${ln.stageUsed}]",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMeta
                        )
                    }
                    if (lines.size > 4) {
                        Text("+ ${lines.size - 4} more BOM components...", style = MaterialTheme.typography.labelSmall, color = extras.textMeta)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { explodeBom = bom }, modifier = Modifier.heightIn(min = 48.dp).testTag("explode_bom_${bom.id}")) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Explode for PRC", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Explode for PRC")
                        }
                        OutlinedButton(onClick = { workbenchBom = bom }, modifier = Modifier.heightIn(min = 48.dp).testTag("workbench_bom_${bom.id}")) {
                            Icon(Icons.Default.Build, contentDescription = "Open 6-tab item workbench", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Workbench")
                        }
                        if (canWrite) {
                            IconButton(onClick = { editingBom = bom }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit BOM")
                            }
                        }
                        if (canDelete) {
                            IconButton(onClick = { viewModel.deleteBomDefinition(bom) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete BOM", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateBom || editingBom != null) {
        BomEditorDialog(
            initial = editingBom,
            items = items,
            onDismiss = {
                showCreateBom = false
                editingBom = null
            },
            onSave = { rec ->
                viewModel.saveBomDefinition(rec)
                showCreateBom = false
                editingBom = null
            }
        )
    }

    explodeBom?.let { bom ->
        BomPrcExplosionDialog(
            bom = bom,
            prcs = prcs,
            items = items,
            onDismiss = { explodeBom = null },
            onIssueStoreRm = { prc ->
                viewModel.issueBomMaterialsForPrc(bom, prc)
                explodeBom = null
            }
        )
    }

    workbenchBom?.let { bom ->
        val matchedItem = items.firstOrNull {
            it.id == bom.parentItemId || it.itemName.equals(bom.parentItemName, true)
        } ?: ItemRecord(
            id = bom.parentItemId,
            itemType = "FINISH_GOODS",
            itemCode = bom.parentItemCode,
            itemName = bom.parentItemName,
            category = "Valves",
            uom = "NOS",
            hsnCode = "84818030",
            gstPercent = 18.0,
            price = bom.totalEstCost,
            mfgStatus = "Inhouse",
            remark = bom.remark
        )
        ItemDetailWorkbenchDialog(
            viewModel = viewModel,
            item = matchedItem,
            existingBom = bom,
            canWrite = canWrite,
            onDismiss = { workbenchBom = null }
        )
    }
}

@Composable
private fun BomEditorDialog(
    initial: BomDefinitionRecord?,
    items: List<ItemRecord>,
    onDismiss: () -> Unit,
    onSave: (BomDefinitionRecord) -> Unit
) {
    var productName by remember { mutableStateOf(initial?.parentItemName ?: items.firstOrNull { it.itemType == "FINISH_GOODS" }?.itemName ?: "") }
    var productCode by remember { mutableStateOf(initial?.parentItemCode ?: "") }
    var drawingNo by remember { mutableStateOf(initial?.drawingNo ?: "GVPL-DWG-001") }
    var drawingRev by remember { mutableStateOf(initial?.drawingRev ?: "Rev 00") }
    var status by remember { mutableStateOf(initial?.status ?: "ACTIVE") }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }

    val lines = remember {
        mutableStateListOf<Phase3Engines.BomLine>().apply {
            val existing = Phase3Engines.parseBomLines(initial?.bomLinesJson.orEmpty())
            if (existing.isNotEmpty()) addAll(existing)
            else {
                add(Phase3Engines.BomLine("RM-BODY", "Forged A105 Valve Body", "RAW_MATERIAL", "ASTM A105", 1.0, "NOS", 480.0, "Cutting"))
                add(Phase3Engines.BomLine("RM-BONNET", "Forged A105 Bonnet", "RAW_MATERIAL", "ASTM A105", 1.0, "NOS", 260.0, "Machining"))
                add(Phase3Engines.BomLine("TR-STEM", "SS 410 Valve Stem & Trim Kit", "CONSUMABLE", "SS 410", 1.0, "SET", 190.0, "Assembly"))
            }
        }
    }

    var newPartName by remember { mutableStateOf("") }
    var newGrade by remember { mutableStateOf("SS 316") }
    var newQty by remember { mutableStateOf("1") }
    var newCost by remember { mutableStateOf("120") }
    var newStage by remember { mutableStateOf("Assembly") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Structured Valve BOM" else "Edit Valve BOM") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = productName, onValueChange = { productName = it }, label = { Text("Finish Good Valve Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = productCode, onValueChange = { productCode = it.uppercase() }, label = { Text("Item Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = drawingNo, onValueChange = { drawingNo = it.uppercase() }, label = { Text("Drawing No *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = drawingRev, onValueChange = { drawingRev = it }, label = { Text("Rev") }, singleLine = true, modifier = Modifier.weight(0.7f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ACTIVE", "DRAFT", "OBSOLETE").forEach { st ->
                        FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st) })
                    }
                }
                HorizontalDivider()
                Text("BOM Components (${lines.size}) — Total Cost: INR ${String.format(Locale.US, "%,.2f", lines.sumOf { it.lineCost })}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                lines.forEachIndexed { idx, ln ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${idx + 1}. ${ln.partName} (${ln.qtyPerValve} ${ln.uom} @ INR ${ln.unitCost})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = { lines.removeAt(idx) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove Line", modifier = Modifier.size(16.dp))
                        }
                    }
                }
                OutlinedTextField(value = newPartName, onValueChange = { newPartName = it }, label = { Text("Add Part Name (e.g., Gland Flange / Gasket)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = newGrade, onValueChange = { newGrade = it }, label = { Text("Grade") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newQty, onValueChange = { newQty = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(0.6f))
                    OutlinedTextField(value = newCost, onValueChange = { newCost = it }, label = { Text("Rate") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                OutlinedButton(
                    enabled = newPartName.isNotBlank(),
                    onClick = {
                        lines.add(
                            Phase3Engines.BomLine(
                                partCode = "PRT-${lines.size + 1}",
                                partName = newPartName.trim(),
                                componentType = "RAW_MATERIAL",
                                materialGrade = newGrade.trim(),
                                qtyPerValve = newQty.toDoubleOrNull()?.coerceAtLeast(0.01) ?: 1.0,
                                uom = "NOS",
                                unitCost = newCost.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                stageUsed = newStage
                            )
                        )
                        newPartName = ""
                    }
                ) { Text("+ Add Component Line") }
                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Engineering Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = productName.isNotBlank() && lines.isNotEmpty(),
                onClick = {
                    val base = initial ?: BomDefinitionRecord()
                    val matchedParent = items.firstOrNull { it.itemName.equals(productName.trim(), true) }
                    onSave(
                        base.copy(
                            parentItemId = matchedParent?.id ?: base.parentItemId,
                            parentItemCode = productCode.trim().ifBlank { matchedParent?.itemCode ?: "" },
                            parentItemName = productName.trim(),
                            drawingNo = drawingNo.trim(),
                            drawingRev = drawingRev.trim(),
                            bomLinesJson = Phase3Engines.serializeBomLines(lines),
                            totalEstCost = lines.sumOf { it.lineCost },
                            status = status,
                            remark = remark.trim()
                        )
                    )
                }
            ) { Text("Save Valve BOM") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BomPrcExplosionDialog(
    bom: BomDefinitionRecord,
    prcs: List<PrcRecord>,
    items: List<ItemRecord>,
    onDismiss: () -> Unit,
    onIssueStoreRm: (PrcRecord) -> Unit
) {
    val activePrcs = remember(prcs) { prcs.filter { it.status != "COMPLETED" && it.status != "SHORT_CLOSED" } }
    var selectedPrc by remember { mutableStateOf(activePrcs.firstOrNull { it.productName.equals(bom.parentItemName, true) } ?: activePrcs.firstOrNull()) }
    val exploded = remember(bom, selectedPrc, items) {
        if (selectedPrc != null) Phase3Engines.explodeBomForPrc(bom, selectedPrc!!.qty, items) else emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("BOM Explosion & Store RM Auto-Issue") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("BOM: ${bom.parentItemName} (${bom.drawingNo} ${bom.drawingRev})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (activePrcs.isEmpty()) {
                    Text("No active PRC batches found. Create a PRC in Production first.", color = MaterialTheme.colorScheme.error)
                } else {
                    Text("Select Target PRC Batch:", style = MaterialTheme.typography.labelSmall)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        activePrcs.take(8).forEach { prc ->
                            FilterChip(
                                selected = selectedPrc?.id == prc.id,
                                onClick = { selectedPrc = prc },
                                label = { Text("${prc.prcNo} (${prc.qty.toInt()} NOS)") }
                            )
                        }
                    }
                    HorizontalDivider()
                    exploded.forEach { row ->
                        Surface(
                            color = if (row.shortageQty > 0.0) LocalGvplTheme.current.dangerBg else LocalGvplTheme.current.successBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Text(row.line.partName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Req: ${row.requiredQty} ${row.line.uom} | Store Avail: ${row.availableStock} | Shortage: ${row.shortageQty}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedPrc != null && exploded.isNotEmpty(),
                onClick = { selectedPrc?.let(onIssueStoreRm) }
            ) { Text("Issue Store RM for PRC") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
