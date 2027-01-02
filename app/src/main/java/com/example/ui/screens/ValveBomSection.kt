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
import androidx.compose.material3.Checkbox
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
import com.example.data.BomRollupEngine
import com.example.data.ItemRecord
import com.example.data.ItemValidation
import com.example.data.MrpAndBomTreeEngine
import com.example.data.MultiLevelBomStep
import com.example.data.Phase3Engines
import com.example.data.PrcRecord
import com.example.data.StoreTxnRecord
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpRowAction
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

@Composable
fun ValveBomSectionContent(
    viewModel: ErpViewModel,
    searchQuery: String,
    canWrite: Boolean,
    canDelete: Boolean,
    canModify: Boolean = canWrite,
    canWriteStore: Boolean = false
) {
    val extras = LocalGvplTheme.current
    val boms by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val prcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()

    var editingBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }
    var showCreateBom by remember { mutableStateOf(false) }
    var explodeBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }
    var workbenchBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }
    var treeBom by remember { mutableStateOf<BomDefinitionRecord?>(null) }

    val engineeringBoms = remember(boms) { MrpAndBomTreeEngine.extractEngineeringBoms(boms) }

    val filtered = remember(engineeringBoms, searchQuery) {
        engineeringBoms.filter {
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
            val rollup = remember(bom, items, boms) {
                BomRollupEngine.evaluateMultiLevelBomRollup(
                    rootItemName = bom.parentItemName,
                    rootQty = 1.0,
                    items = items,
                    bomDefinitions = boms
                )
            }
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
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (rollup.hasCycle) {
                                Surface(color = extras.dangerBg, shape = RoundedCornerShape(6.dp)) {
                                    Text("CYCLE", modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = extras.dangerInk, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                            Surface(
                                color = if (bom.status == "ACTIVE") extras.successBg else extras.warningBg,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(bom.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    val displayRollupCost = if (rollup.totalCost > 0.0) rollup.totalCost else bom.totalEstCost
                    Text(
                        "${lines.size} Component(s) | Roll-Up: INR ${String.format(Locale.US, "%,.2f", displayRollupCost)} | Wt: ${String.format(Locale.US, "%.3f", rollup.netWeightKg)} kg",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    lines.take(4).forEach { ln ->
                        Text(
                            "- ${ln.partName} (${ln.materialGrade.ifBlank { ln.componentType }}): ${ln.qtyPerValve} ${ln.uom} @ INR ${String.format(Locale.US, "%.2f", ln.unitCost)}${if (ln.scrapAllowancePct > 0.0) " (+${ln.scrapAllowancePct}% scrap)" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMeta
                        )
                    }
                    if (lines.size > 4) {
                        Text("+ ${lines.size - 4} more BOM components...", style = MaterialTheme.typography.labelSmall, color = extras.textMeta)
                    }

                    AdaptiveRowActions(
                        actions = buildList {
                            add(
                                ErpRowAction(
                                    id = "explode_bom_${bom.id}",
                                    label = "Explode for PRC",
                                    shortLabel = "Explode",
                                    icon = Icons.Default.PlayArrow,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.PRIMARY,
                                    testTag = "explode_bom_${bom.id}",
                                    onClick = { explodeBom = bom }
                                )
                            )
                            add(
                                ErpRowAction(
                                    id = "tree_bom_${bom.id}",
                                    label = "Multi-level BOM Tree",
                                    shortLabel = "Tree",
                                    icon = Icons.Default.AccountTree,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.INFO,
                                    testTag = "tree_bom_${bom.id}",
                                    onClick = { treeBom = bom }
                                )
                            )
                            add(
                                ErpRowAction(
                                    id = "workbench_bom_${bom.id}",
                                    label = "Open 6-tab Item Workbench",
                                    shortLabel = "Workbench",
                                    icon = Icons.Default.Build,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.DEFAULT,
                                    testTag = "workbench_bom_${bom.id}",
                                    onClick = { workbenchBom = bom }
                                )
                            )
                            if (canModify) {
                                add(
                                    ErpRowAction(
                                        id = "edit_bom_${bom.id}",
                                        label = "Edit BOM",
                                        shortLabel = "Edit",
                                        icon = Icons.Default.Edit,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.PRIMARY,
                                        iconOnlyInline = true,
                                        testTag = "edit_bom_${bom.id}",
                                        onClick = { editingBom = bom }
                                    )
                                )
                            }
                            if (canDelete) {
                                add(
                                    ErpRowAction(
                                        id = "delete_bom_${bom.id}",
                                        label = "Delete BOM",
                                        shortLabel = "Delete",
                                        icon = Icons.Default.Delete,
                                        group = RowActionGroup.DELETE,
                                        tone = RowActionTone.DANGER,
                                        iconOnlyInline = true,
                                        testTag = "delete_bom_${bom.id}",
                                        onClick = { viewModel.deleteBomDefinition(bom) }
                                    )
                                )
                            }
                        },
                        menuTag = "bom_actions_${bom.id}"
                    )
                }
            }
        }
    }

    if (showCreateBom || editingBom != null) {
        BomEditorDialog(
            initial = editingBom,
            items = items,
            existingBoms = engineeringBoms,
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
            storeTxns = storeTxns,
            hasStoreWrite = canWriteStore,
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

    treeBom?.let { bom ->
        MultiLevelBomTreeDialog(
            rootItemName = bom.parentItemName,
            items = items,
            bomDefinitions = boms,
            onDismiss = { treeBom = null }
        )
    }
}

@Composable
private fun BomEditorDialog(
    initial: BomDefinitionRecord?,
    items: List<ItemRecord>,
    existingBoms: List<BomDefinitionRecord>,
    onDismiss: () -> Unit,
    onSave: (BomDefinitionRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var productName by remember { mutableStateOf(initial?.parentItemName ?: "") }
    var productCode by remember { mutableStateOf(initial?.parentItemCode ?: "") }
    var drawingNo by remember {
        mutableStateOf(
            initial?.drawingNo ?: ItemValidation.nextSequentialCode(
                "GVPL-DWG",
                existingBoms.map { it.drawingNo },
                startAt = 1
            )
        )
    }
    var drawingRev by remember { mutableStateOf(initial?.drawingRev ?: "Rev 00") }
    var status by remember { mutableStateOf(initial?.status ?: "ACTIVE") }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }

    val lines = remember {
        mutableStateListOf<Phase3Engines.BomLine>().apply {
            val existing = Phase3Engines.parseBomLines(initial?.bomLinesJson.orEmpty())
            if (existing.isNotEmpty()) addAll(existing)
        }
    }

    var newPartName by remember { mutableStateOf("") }
    var newChildBomId by remember { mutableStateOf("") }
    var newGrade by remember { mutableStateOf("") }
    var newQty by remember { mutableStateOf("1") }
    var newCost by remember { mutableStateOf("") }
    var newScrapPct by remember { mutableStateOf("0") }
    var newUnitWeight by remember { mutableStateOf("") }
    var newStage by remember { mutableStateOf("Assembly") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val initialHeaderMeta = remember(initial) { MrpAndBomTreeEngine.parseMultiLevelHeaderMeta(initial) }
    var bomNumber by remember { mutableStateOf(initialHeaderMeta.bomNumber) }
    var bomType by remember { mutableStateOf(initialHeaderMeta.bomType) }
    var qapRef by remember { mutableStateOf(initialHeaderMeta.qapRef) }
    var leadTimeText by remember { mutableStateOf(initialHeaderMeta.leadTimeDays.toString()) }
    val routingSteps = remember {
        mutableStateListOf<MultiLevelBomStep>().apply {
            val matchedItem = initial?.let { b -> items.firstOrNull { it.itemName.equals(b.parentItemName, true) } }
            addAll(MrpAndBomTreeEngine.extractRoutingStepsFromBom(initial, matchedItem, items))
        }
    }
    var newStepName by remember { mutableStateOf("") }
    var newStepExec by remember { mutableStateOf("INSIDE") }
    var newStepLt by remember { mutableStateOf("1") }
    var newStepCost by remember { mutableStateOf("0") }
    var newStepQc by remember { mutableStateOf(false) }

    val candidateRecord = (initial ?: BomDefinitionRecord()).copy(
        parentItemCode = productCode,
        parentItemName = productName,
        drawingNo = drawingNo,
        drawingRev = drawingRev,
        bomLinesJson = Phase3Engines.serializeBomLines(lines),
        status = status,
        remark = remark
    )
    val validation = ItemValidation.validateValveBom(candidateRecord, existingBoms)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Structured Valve BOM" else "Edit Valve BOM") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!errorMsg.isNullOrBlank()) {
                    Surface(color = t.dangerBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(errorMsg.orEmpty(), color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                } else if (validation.softWarnings.isNotEmpty()) {
                    Surface(color = t.warningBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(validation.softWarnings.joinToString(" • "), color = t.warningInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
                OutlinedTextField(value = productName, onValueChange = { productName = it; errorMsg = null }, label = { Text("Finish Good Valve Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = productCode, onValueChange = { productCode = it.uppercase(); errorMsg = null }, label = { Text("Item Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = drawingNo, onValueChange = { drawingNo = it.uppercase(); errorMsg = null }, label = { Text("Drawing No *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = drawingRev, onValueChange = { drawingRev = it; errorMsg = null }, label = { Text("Rev") }, singleLine = true, modifier = Modifier.weight(0.7f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ACTIVE", "DRAFT", "OBSOLETE").forEach { st ->
                        FilterChip(selected = status == st, onClick = { status = st; errorMsg = null }, label = { Text(st) })
                    }
                }
                HorizontalDivider()
                Text("BOM Components (${lines.size}) — Total Cost: INR ${String.format(Locale.US, "%,.2f", lines.sumOf { it.lineCost })}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                if (lines.isEmpty()) {
                    Text("No components added yet. Pick from Item Master chips or type a part below.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                }
                lines.forEachIndexed { idx, ln ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${idx + 1}. ${ln.partName} (${ln.qtyPerValve} ${ln.uom} @ INR ${ln.unitCost}${if (ln.scrapAllowancePct > 0.0) ", +${ln.scrapAllowancePct}% scrap" else ""}${if (ln.unitWeightKg > 0.0) ", ${String.format(Locale.US, "%.3f", ln.unitWeightKg)} kg" else ""})",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { lines.removeAt(idx); errorMsg = null }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove Line ${ln.partName}", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                val partSuggestions = remember(items) {
                    items.filter { it.itemType != "PRODUCT_GROUP" && it.itemType != "FINISH_GOODS" }.take(12)
                }
                if (partSuggestions.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        partSuggestions.forEach { itm ->
                            FilterChip(
                                selected = newPartName.equals(itm.itemName, true),
                                onClick = {
                                    newPartName = itm.itemName
                                    newGrade = itm.materialGrade
                                    newCost = if (itm.price > 0.0) itm.price.toString() else ""
                                    newUnitWeight = if (itm.weightKg > 0.0) itm.weightKg.toString() else ""
                                    errorMsg = null
                                },
                                label = { Text(itm.itemName, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(value = newPartName, onValueChange = { newPartName = it; errorMsg = null }, label = { Text("Add Part Name (e.g., Gland Flange / Gasket)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = newGrade, onValueChange = { newGrade = it }, label = { Text("Grade") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newQty, onValueChange = { newQty = it; errorMsg = null }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(0.6f))
                    OutlinedTextField(value = newCost, onValueChange = { newCost = it; errorMsg = null }, label = { Text("Rate") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = newScrapPct, onValueChange = { newScrapPct = it; errorMsg = null }, label = { Text("Scrap %") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newUnitWeight, onValueChange = { newUnitWeight = it; errorMsg = null }, label = { Text("Unit Wt (kg)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                val childCandidates = remember(existingBoms, initial) {
                    existingBoms.filter { it.id != initial?.id && it.status != "OBSOLETE" }
                }
                if (childCandidates.isNotEmpty()) {
                    ErpDropdownField(
                        label = "Child Sub-Assembly BOM (Optional)",
                        selectedValue = childCandidates.firstOrNull { it.id == newChildBomId }?.let { "${it.parentItemName} (${it.drawingNo})" } ?: "Direct Purchase / None",
                        options = listOf("Direct Purchase / None") + childCandidates.map { "${it.parentItemName} (${it.drawingNo})" },
                        onSelect = { label ->
                            newChildBomId = childCandidates.firstOrNull { "${it.parentItemName} (${it.drawingNo})" == label }?.id.orEmpty()
                        }
                    )
                }
                OutlinedButton(
                    onClick = {
                        val part = newPartName.trim()
                        val qty = newQty.trim().toDoubleOrNull()
                        val rate = newCost.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 0.0
                        val scrap = newScrapPct.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 0.0
                        val unitWt = newUnitWeight.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 0.0
                        when {
                            part.isBlank() -> errorMsg = "Enter a Part Name before adding."
                            lines.any { it.partName.equals(part, true) } -> errorMsg = "\"$part\" is already added to this BOM."
                            qty == null || !qty.isFinite() || qty <= 0.0 -> errorMsg = "Qty per Valve must be a positive number."
                            !rate.isFinite() || rate < 0.0 -> errorMsg = "Rate cannot be negative."
                            !scrap.isFinite() || scrap < 0.0 || scrap > 100.0 -> errorMsg = "Scrap Allowance (%) must be between 0 and 100."
                            !unitWt.isFinite() || unitWt < 0.0 -> errorMsg = "Unit Weight (kg) cannot be negative."
                            else -> {
                                val matched = items.firstOrNull { it.itemName.equals(part, true) }
                                lines.add(
                                    Phase3Engines.BomLine(
                                        partCode = matched?.itemCode?.ifBlank { "PRT-${lines.size + 1}" } ?: "PRT-${lines.size + 1}",
                                        partName = part,
                                        componentType = matched?.itemType ?: if (newChildBomId.isNotBlank()) "SEMI_FINISH" else "RAW_MATERIAL",
                                        materialGrade = newGrade.trim().ifBlank { matched?.materialGrade.orEmpty() },
                                        qtyPerValve = qty,
                                        uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                                        unitCost = rate,
                                        stageUsed = newStage,
                                        remark = "",
                                        childBomId = newChildBomId,
                                        scrapAllowancePct = scrap,
                                        unitWeightKg = unitWt,
                                        weightUom = "KG"
                                    )
                                )
                                newPartName = ""
                                newChildBomId = ""
                                newGrade = ""
                                newQty = "1"
                                newCost = ""
                                newScrapPct = "0"
                                newUnitWeight = ""
                                errorMsg = null
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("+ Add Component Line") }

                HorizontalDivider()
                Text("Multi-Level BOM Governance & Lead Time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bomNumber, onValueChange = { bomNumber = it.uppercase() }, label = { Text("BOM No") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = leadTimeText, onValueChange = { leadTimeText = it }, label = { Text("LT Days") }, singleLine = true, modifier = Modifier.weight(0.6f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("MAIN_VALVE", "SUB_ASSEMBLY", "MACHINING").forEach { bt ->
                        FilterChip(selected = bomType == bt, onClick = { bomType = bt }, label = { Text(bt) })
                    }
                }
                OutlinedTextField(value = qapRef, onValueChange = { qapRef = it }, label = { Text("GAD / QAP Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                HorizontalDivider()
                Text("Process Routing Steps (${routingSteps.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                routingSteps.forEachIndexed { idx, st ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${st.processNo}: ${st.processName} [${st.executionType}, ${st.leadTimeDays}d]", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = { routingSteps.removeAt(idx) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove Routing Step ${st.processName}", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                OutlinedTextField(value = newStepName, onValueChange = { newStepName = it }, label = { Text("Operation (e.g. CNC Turning)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = newStepExec == "INSIDE", onClick = { newStepExec = "INSIDE" }, label = { Text("INSIDE") })
                    FilterChip(selected = newStepExec == "SUBCONTRACT", onClick = { newStepExec = "SUBCONTRACT" }, label = { Text("SUBCONTRACT") })
                    OutlinedTextField(value = newStepLt, onValueChange = { newStepLt = it }, label = { Text("Days") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newStepCost, onValueChange = { newStepCost = it }, label = { Text("Cost") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = newStepQc, onCheckedChange = { newStepQc = it })
                        Text("QC Gate", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = {
                            val op = newStepName.trim()
                            if (op.isNotBlank()) {
                                val nextIdx = routingSteps.size + 1
                                routingSteps.add(
                                    MultiLevelBomStep(
                                        seq = nextIdx,
                                        processNo = "OP-${nextIdx.toString().padStart(2, '0')}",
                                        processName = op,
                                        workCenter = if (newStepExec == "SUBCONTRACT") "Approved Subcontractor" else "In-House Machine Shop",
                                        executionType = newStepExec,
                                        requiresQcInspection = newStepQc,
                                        leadTimeDays = (newStepLt.toIntOrNull() ?: 1).coerceAtLeast(1),
                                        processCost = (newStepCost.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                                    )
                                )
                                newStepName = ""
                                newStepCost = "0"
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("+ Add Op") }
                }

                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Engineering Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!validation.isValid) {
                        errorMsg = validation.hardErrors.joinToString("\n")
                        return@Button
                    }
                    val matchedParent = items.firstOrNull { it.itemName.equals(validation.normalized.parentItemName, true) }
                    val wbObj = runCatching {
                        if (initial?.workbenchJson.isNullOrBlank()) JSONObject() else JSONObject(initial!!.workbenchJson)
                    }.getOrDefault(JSONObject())
                    wbObj.put("multiLevelHeader", JSONObject().apply {
                        put("bomNumber", bomNumber.trim().ifBlank { "BOM-${validation.normalized.drawingNo}" })
                        put("bomType", bomType)
                        put("effectiveFromDate", initialHeaderMeta.effectiveFromDate)
                        put("effectiveToDate", initialHeaderMeta.effectiveToDate)
                        put("gadRef", initialHeaderMeta.gadRef.ifBlank { validation.normalized.drawingNo })
                        put("qapRef", qapRef.trim())
                        put("leadTimeDays", (leadTimeText.toIntOrNull() ?: 7).coerceAtLeast(1))
                    })
                    wbObj.put("routingSteps", JSONArray().apply {
                        routingSteps.forEachIndexed { idx, s ->
                            put(JSONObject().apply {
                                put("seq", idx + 1)
                                put("processNo", s.processNo)
                                put("processName", s.processName)
                                put("workCenter", s.workCenter)
                                put("executionType", s.executionType)
                                put("requiresQcInspection", s.requiresQcInspection)
                                put("leadTimeDays", s.leadTimeDays)
                                put("processCost", s.processCost)
                            })
                        }
                    })
                    onSave(
                        validation.normalized.copy(
                            parentItemId = matchedParent?.id ?: (initial?.parentItemId ?: ""),
                            parentItemCode = validation.normalized.parentItemCode.ifBlank { matchedParent?.itemCode ?: "" },
                            workbenchJson = wbObj.toString().take(63500)
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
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
    storeTxns: List<StoreTxnRecord>,
    hasStoreWrite: Boolean,
    onDismiss: () -> Unit,
    onIssueStoreRm: (PrcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val activePrcs = remember(prcs) { prcs.filter { it.status != "COMPLETED" && it.status != "SHORT_CLOSED" } }
    var selectedPrc by remember { mutableStateOf(activePrcs.firstOrNull { it.productName.equals(bom.parentItemName, true) } ?: activePrcs.firstOrNull()) }
    val eval = remember(bom, selectedPrc, items, storeTxns, hasStoreWrite) {
        ItemValidation.evaluateBomPrcIssue(
            bom = bom,
            prc = selectedPrc,
            items = items,
            storeTxns = storeTxns,
            hasStoreWrite = hasStoreWrite
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("BOM Explosion & Store RM Auto-Issue") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("BOM: ${bom.parentItemName} (${bom.drawingNo} ${bom.drawingRev}) — ${bom.status}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (!eval.hardError.isNullOrBlank()) {
                    Surface(color = t.dangerBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(eval.hardError.orEmpty(), color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
                if (eval.warnings.isNotEmpty()) {
                    Surface(color = t.warningBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(eval.warnings.joinToString("\n"), color = t.warningInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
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
                    eval.exploded.forEach { row ->
                        Surface(
                            color = if (row.shortageQty > 0.0) t.dangerBg else t.successBg,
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
                enabled = eval.canIssue && selectedPrc != null,
                onClick = { selectedPrc?.let(onIssueStoreRm) }
            ) {
                Text(if (eval.alreadyIssuedCount > 0) "Issue Remaining RM" else "Confirm & Issue RM")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
