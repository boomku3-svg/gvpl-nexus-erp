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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BomDefinitionRecord
import com.example.data.IbrEngine
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.services.PrintAndExportService
import com.example.ui.components.DriveAttachmentPickerField
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.SearchableOption
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun ItemDetailWorkbenchDialog(
    viewModel: ErpViewModel,
    item: ItemRecord,
    existingBom: BomDefinitionRecord?,
    canWrite: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val allItems by viewModel.items.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()

    val resolvedBom = remember(existingBom, item, bomDefinitions) {
        existingBom ?: ItemWorkbenchCatalog.findBomForItem(item, bomDefinitions)
    }
    val processStages = remember(configMasters) { ItemWorkbenchCatalog.extractProcessStages(configMasters) }

    var activeTab by remember { mutableIntStateOf(0) }
    var drawingNo by remember(item.id, resolvedBom?.id) {
        mutableStateOf(
            resolvedBom?.drawingNo?.ifBlank { null }
                ?: if (item.itemCode.isNotBlank()) "DRG-${item.itemCode}" else "DRG-${item.itemName.take(10).uppercase()}"
        )
    }
    var drawingRev by remember(item.id, resolvedBom?.id) {
        mutableStateOf(resolvedBom?.drawingRev?.ifBlank { "Rev 00" } ?: "Rev 00")
    }
    var wb by remember(item.id, resolvedBom?.id) {
        mutableStateOf(
            ItemWorkbenchCatalog.parse(
                resolvedBom?.workbenchJson.orEmpty(),
                item,
                resolvedBom,
                allItems,
                processStages
            )
        )
    }

    var pickStage by remember { mutableStateOf(processStages.firstOrNull() ?: "Cutting") }
    var pickMatName by remember { mutableStateOf("") }
    var pickMatQty by remember { mutableStateOf("1") }
    var pickMatProcess by remember { mutableStateOf(wb.processes.firstOrNull()?.processName ?: "Cutting") }
    var pickMatAlt by remember { mutableStateOf("") }

    var newParamName by remember { mutableStateOf("") }
    var newSpec by remember { mutableStateOf("") }
    var newTol by remember { mutableStateOf("") }
    var newCheckMethod by remember { mutableStateOf("Digital Vernier") }
    var newSampleFreq by remember { mutableStateOf("5 Pcs / Lot") }
    var newParamStage by remember { mutableStateOf(wb.processes.firstOrNull()?.processName ?: "CNC Machining") }

    val componentItems = remember(allItems, item.id) {
        allItems.filter { it.itemType != "PRODUCT_GROUP" && it.id != item.id }
    }

    fun syncDetails(nextProcs: List<ItemWorkbenchCatalog.ProcessRow>) {
        val byName = wb.processDetails.associateBy { it.processName.lowercase() }
        val details = nextProcs.map { p ->
            val old = byName[p.processName.lowercase()]
            old?.copy(processNo = p.processNo) ?: ItemWorkbenchCatalog.ProcessDetailRow(
                processNo = p.processNo,
                processName = p.processName,
                finishWeightKg = item.weightKg
            )
        }
        wb = wb.copy(processes = nextProcs, processDetails = details)
    }

    val totalMatCost = wb.bomMaterials.sumOf { it.requiredQty * it.unitCost }
    val totalProcCost = wb.processDetails.sumOf { it.processCost }

    val tabs = listOf("1. Process", "2. Process Detail", "3. Material BOM", "4. Packing", "5. Revision", "6. Inspection")

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.96f),
        title = {
            Column {
                Text("Item Detail Workbench", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${item.itemCode.ifBlank { item.itemType }} — ${item.itemName}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = drawingNo,
                        onValueChange = { drawingNo = it.uppercase() },
                        label = { Text("Drawing No.") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = drawingRev,
                        onValueChange = { drawingRev = it },
                        label = { Text("Rev.") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Text(
                    "Est. Cost: INR ${String.format(Locale.US, "%,.2f", totalMatCost + totalProcCost)} (Mat: ${String.format(Locale.US, "%.2f", totalMatCost)} + Proc: ${String.format(Locale.US, "%.2f", totalProcCost)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = t.successInk,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val html = PrintAndExportService.buildItemInspectionParameterHtml(company, item, drawingNo, drawingRev, wb)
                            PrintAndExportService.printHtmlDocument(context, "Inspection_${item.itemCode.ifBlank { "Item" }}", html)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wb_insp_pdf_btn"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = "Inspection Parameter PDF", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Insp. PDF", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = {
                            val html = PrintAndExportService.buildItemBomDetailsHtml(company, item, drawingNo, drawingRev, wb)
                            PrintAndExportService.printHtmlDocument(context, "BOM_${item.itemCode.ifBlank { "Item" }}", html)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wb_bom_pdf_btn"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = "BOM Details PDF", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("BOM PDF", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tabs.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = activeTab == idx,
                            onClick = { activeTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("wb_tab_$idx")
                        )
                    }
                }
                HorizontalDivider(color = t.border)

                when (activeTab) {
                    0 -> {
                        ErpSearchableDropdownField(
                            label = "Add Process Stage",
                            selectedValue = pickStage,
                            options = processStages.map { SearchableOption(it, it) },
                            onSelect = { pickStage = it },
                            allowCustom = true
                        )
                        Button(
                            onClick = {
                                if (pickStage.isNotBlank()) {
                                    val seq = wb.processes.size + 1
                                    syncDetails(
                                        wb.processes + ItemWorkbenchCatalog.ProcessRow(
                                            seq = seq,
                                            processNo = "P${String.format(Locale.US, "%02d", seq)}",
                                            processName = pickStage.trim()
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wb_add_process_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add Process", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Process to Sequence")
                        }
                        wb.processes.forEachIndexed { idx, p ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                color = t.headerSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${p.seq}. [${p.processNo}] ${p.processName}", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                    IconButton(
                                        onClick = {
                                            if (idx > 0) {
                                                val list = wb.processes.toMutableList()
                                                val moved = list.removeAt(idx)
                                                list.add(idx - 1, moved)
                                                syncDetails(list.mapIndexed { r, row -> row.copy(seq = r + 1, processNo = "P${String.format(Locale.US, "%02d", r + 1)}") })
                                            }
                                        },
                                        enabled = idx > 0
                                    ) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp)) }
                                    IconButton(
                                        onClick = {
                                            if (idx < wb.processes.lastIndex) {
                                                val list = wb.processes.toMutableList()
                                                val moved = list.removeAt(idx)
                                                list.add(idx + 1, moved)
                                                syncDetails(list.mapIndexed { r, row -> row.copy(seq = r + 1, processNo = "P${String.format(Locale.US, "%02d", r + 1)}") })
                                            }
                                        },
                                        enabled = idx < wb.processes.lastIndex
                                    ) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp)) }
                                    IconButton(onClick = {
                                        val next = wb.processes.filterIndexed { i, _ -> i != idx }
                                            .mapIndexed { r, row -> row.copy(seq = r + 1, processNo = "P${String.format(Locale.US, "%02d", r + 1)}") }
                                        syncDetails(next)
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove Process", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        wb.processDetails.forEachIndexed { idx, pd ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                color = t.headerSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${pd.processNo} — ${pd.processName}", fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = "${pd.cycleTimeSec}",
                                            onValueChange = { v ->
                                                val d = v.toDoubleOrNull() ?: 0.0
                                                wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r -> if (i == idx) r.copy(cycleTimeSec = d) else r })
                                            },
                                            label = { Text("Cycle (s)") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = "${pd.finishWeightKg}",
                                            onValueChange = { v ->
                                                val d = v.toDoubleOrNull() ?: 0.0
                                                wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r -> if (i == idx) r.copy(finishWeightKg = d) else r })
                                            },
                                            label = { Text("Wt (kg)") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = "${pd.processCost}",
                                            onValueChange = { v ->
                                                val d = v.toDoubleOrNull() ?: 0.0
                                                wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r ->
                                                    if (i == idx) r.copy(processCost = d, costPerUnit = d / r.outputQty.coerceAtLeast(1.0)) else r
                                                })
                                            },
                                            label = { Text("Cost") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = "${pd.outputQty}",
                                            onValueChange = { v ->
                                                val d = (v.toDoubleOrNull() ?: 1.0).coerceAtLeast(1.0)
                                                wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r ->
                                                    if (i == idx) r.copy(outputQty = d, costPerUnit = r.processCost / d) else r
                                                })
                                            },
                                            label = { Text("Output Qty") },
                                            singleLine = true,
                                            modifier = Modifier.weight(0.8f)
                                        )
                                        OutlinedTextField(
                                            value = pd.wpsNo,
                                            onValueChange = { v ->
                                                wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r -> if (i == idx) r.copy(wpsNo = v) else r })
                                            },
                                            label = { Text("WPS No.") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.2f)
                                        )
                                    }
                                    DriveAttachmentPickerField(
                                        viewModel = viewModel,
                                        value = pd.drawingAttachment,
                                        onValueChange = { url ->
                                            wb = wb.copy(processDetails = wb.processDetails.mapIndexed { i, r -> if (i == idx) r.copy(drawingAttachment = url) else r })
                                        },
                                        categoryPrefix = "ItemProcessDrg",
                                        refNo = "${item.itemCode.ifBlank { item.itemName }}_${pd.processNo}",
                                        label = "Process Drawing / Setup PDF",
                                        testTagPrefix = "wb_proc_drg_$idx"
                                    )
                                }
                            }
                        }
                    }
                    2 -> {
                        ErpSearchableDropdownField(
                            label = "Component / Raw Material *",
                            selectedValue = pickMatName,
                            options = componentItems.map { SearchableOption(it.itemName, it.itemName, it.itemCode) },
                            onSelect = { pickMatName = it },
                            allowCustom = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pickMatQty,
                                onValueChange = { pickMatQty = it },
                                label = { Text("Req. Qty") },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                            ErpSearchableDropdownField(
                                label = "Required In Process",
                                selectedValue = pickMatProcess,
                                options = (wb.processes.map { it.processName }.ifEmpty { processStages }).map { SearchableOption(it, it) },
                                onSelect = { pickMatProcess = it },
                                allowCustom = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        ErpSearchableDropdownField(
                            label = "Alternative Of (Optional)",
                            selectedValue = pickMatAlt,
                            options = wb.bomMaterials.map { SearchableOption(it.componentName, it.componentName) },
                            onSelect = { pickMatAlt = it },
                            allowCustom = true
                        )
                        Button(
                            enabled = pickMatName.isNotBlank(),
                            onClick = {
                                val matched = componentItems.firstOrNull { it.itemName.equals(pickMatName.trim(), true) }
                                wb = wb.copy(
                                    bomMaterials = wb.bomMaterials + ItemWorkbenchCatalog.MaterialRow(
                                        partCode = matched?.itemCode?.ifBlank { "PRT-${wb.bomMaterials.size + 1}" } ?: "PRT-${wb.bomMaterials.size + 1}",
                                        componentName = pickMatName.trim(),
                                        requiredQty = (pickMatQty.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.001),
                                        uom = matched?.uom ?: "NOS",
                                        unitCost = matched?.price ?: 0.0,
                                        requiredInProcess = pickMatProcess.ifBlank { "Assembly" },
                                        alternativeOf = pickMatAlt.trim()
                                    )
                                )
                                pickMatName = ""
                                pickMatQty = "1"
                                pickMatAlt = ""
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wb_add_bom_mat_btn")
                        ) { Text("+ Add Material BOM Line") }

                        wb.bomMaterials.forEachIndexed { idx, m ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${idx + 1}. ${m.componentName}", fontWeight = FontWeight.Bold)
                                        Text(
                                            "Qty: ${m.requiredQty} ${m.uom} | Proc: ${m.requiredInProcess}${if (m.alternativeOf.isNotBlank()) " | Alt of: ${m.alternativeOf}" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                    IconButton(onClick = {
                                        wb = wb.copy(bomMaterials = wb.bomMaterials.filterIndexed { i, _ -> i != idx })
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Remove BOM row", tint = t.dangerInk) }
                                }
                            }
                        }
                    }
                    3 -> {
                        wb.packingStandards.forEachIndexed { idx, pk ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                color = t.headerSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = pk.packingType,
                                        onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(packingType = v) else r }) },
                                        label = { Text("Packing Type") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = "${pk.qtyPerBox}",
                                            onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(qtyPerBox = v.toDoubleOrNull() ?: 0.0) else r }) },
                                            label = { Text("Qty/Box") },
                                            singleLine = true,
                                            modifier = Modifier.weight(0.8f)
                                        )
                                        OutlinedTextField(
                                            value = pk.boxDimensions,
                                            onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(boxDimensions = v) else r }) },
                                            label = { Text("Dimensions") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.2f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = "${pk.netWeightKg}",
                                            onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(netWeightKg = v.toDoubleOrNull() ?: 0.0) else r }) },
                                            label = { Text("Net Wt Kg") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = "${pk.grossWeightKg}",
                                            onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(grossWeightKg = v.toDoubleOrNull() ?: 0.0) else r }) },
                                            label = { Text("Gross Wt Kg") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = pk.remark,
                                        onValueChange = { v -> wb = wb.copy(packingStandards = wb.packingStandards.mapIndexed { i, r -> if (i == idx) r.copy(remark = v) else r }) },
                                        label = { Text("Packing Remark") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                wb = wb.copy(packingStandards = wb.packingStandards + ItemWorkbenchCatalog.PackingRow(packingType = "Wooden Crate", qtyPerBox = 25.0))
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("+ Add Packing Standard") }
                    }
                    4 -> {
                        wb.revisions.forEachIndexed { idx, rev ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                color = t.headerSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = rev.revNo,
                                            onValueChange = { v -> wb = wb.copy(revisions = wb.revisions.mapIndexed { i, r -> if (i == idx) r.copy(revNo = v) else r }) },
                                            label = { Text("Rev No") },
                                            singleLine = true,
                                            modifier = Modifier.weight(0.8f)
                                        )
                                        OutlinedTextField(
                                            value = rev.revDate,
                                            onValueChange = { v -> wb = wb.copy(revisions = wb.revisions.mapIndexed { i, r -> if (i == idx) r.copy(revDate = v) else r }) },
                                            label = { Text("Rev Date") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.2f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = rev.changeRemark,
                                        onValueChange = { v -> wb = wb.copy(revisions = wb.revisions.mapIndexed { i, r -> if (i == idx) r.copy(changeRemark = v) else r }) },
                                        label = { Text("Engineering Change Remark") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    DriveAttachmentPickerField(
                                        viewModel = viewModel,
                                        value = rev.customerDrgFile,
                                        onValueChange = { url -> wb = wb.copy(revisions = wb.revisions.mapIndexed { i, r -> if (i == idx) r.copy(customerDrgFile = url) else r }) },
                                        categoryPrefix = "CustomerDrg",
                                        refNo = "${item.itemCode.ifBlank { item.itemName }}_${rev.revNo}",
                                        label = "Customer Drg. File (Google Drive)",
                                        testTagPrefix = "wb_cust_drg_$idx"
                                    )
                                    DriveAttachmentPickerField(
                                        viewModel = viewModel,
                                        value = rev.companyDrgFile,
                                        onValueChange = { url -> wb = wb.copy(revisions = wb.revisions.mapIndexed { i, r -> if (i == idx) r.copy(companyDrgFile = url) else r }) },
                                        categoryPrefix = "CompanyDrg",
                                        refNo = "${item.itemCode.ifBlank { item.itemName }}_${rev.revNo}",
                                        label = "Company Drg. File (Google Drive)",
                                        testTagPrefix = "wb_comp_drg_$idx"
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val nextRev = "Rev ${String.format(Locale.US, "%02d", wb.revisions.size)}"
                                drawingRev = nextRev
                                wb = wb.copy(revisions = wb.revisions + ItemWorkbenchCatalog.RevisionRow(revNo = nextRev, revDate = IbrEngine.todayIso()))
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("+ Add Revision") }
                    }
                    5 -> {
                        OutlinedTextField(
                            value = newParamName,
                            onValueChange = { newParamName = it },
                            label = { Text("Inspection Characteristic *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = newSpec, onValueChange = { newSpec = it }, label = { Text("Nominal Spec") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newTol, onValueChange = { newTol = it }, label = { Text("Tolerance") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = newCheckMethod, onValueChange = { newCheckMethod = it }, label = { Text("Check Method / Gauge") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newSampleFreq, onValueChange = { newSampleFreq = it }, label = { Text("Sample Freq") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        ErpSearchableDropdownField(
                            label = "Process Stage",
                            selectedValue = newParamStage,
                            options = (wb.processes.map { it.processName }.ifEmpty { processStages }).map { SearchableOption(it, it) },
                            onSelect = { newParamStage = it },
                            allowCustom = true
                        )
                        Button(
                            enabled = newParamName.isNotBlank(),
                            onClick = {
                                wb = wb.copy(
                                    inspectionParams = wb.inspectionParams + ItemWorkbenchCatalog.InspectionParamRow(
                                        paramName = newParamName.trim(),
                                        specification = newSpec.trim().ifBlank { "As per Drg" },
                                        tolerance = newTol.trim(),
                                        checkMethod = newCheckMethod.trim().ifBlank { "Gauge" },
                                        sampleFreq = newSampleFreq.trim().ifBlank { "5 Pcs / Lot" },
                                        stageName = newParamStage.ifBlank { "Final QC" }
                                    )
                                )
                                newParamName = ""
                                newSpec = ""
                                newTol = ""
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wb_add_insp_param_btn")
                        ) { Text("+ Add Inspection Parameter") }

                        wb.inspectionParams.forEachIndexed { idx, p ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${idx + 1}. ${p.paramName}", fontWeight = FontWeight.Bold)
                                        Text(
                                            "Spec: ${p.specification} (${p.tolerance.ifBlank { "-" }}) | ${p.checkMethod} | ${p.sampleFreq} [${p.stageName}]",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                    IconButton(onClick = {
                                        wb = wb.copy(inspectionParams = wb.inspectionParams.filterIndexed { i, _ -> i != idx })
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Remove parameter", tint = t.dangerInk) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (canWrite) {
                Button(
                    onClick = {
                        val latestRev = wb.revisions.lastOrNull()
                        val effRev = latestRev?.revNo?.ifBlank { drawingRev } ?: drawingRev
                        val base = resolvedBom ?: BomDefinitionRecord()
                        val rec = base.copy(
                            parentItemId = item.id,
                            parentItemCode = item.itemCode,
                            parentItemName = item.itemName,
                            drawingNo = drawingNo.trim().ifBlank { "DRG-${item.itemName.take(10).uppercase()}" },
                            drawingRev = effRev.ifBlank { "Rev 00" },
                            revisionDate = latestRev?.revDate?.ifBlank { IbrEngine.todayIso() } ?: IbrEngine.todayIso(),
                            bomLinesJson = ItemWorkbenchCatalog.toBomLinesJson(wb.bomMaterials, allItems),
                            workbenchJson = ItemWorkbenchCatalog.serialize(wb),
                            totalEstCost = totalMatCost + totalProcCost,
                            status = base.status.ifBlank { "ACTIVE" },
                            remark = base.remark.ifBlank { "${wb.processes.size} processes, ${wb.bomMaterials.size} BOM parts" }
                        )
                        viewModel.saveBomDefinition(rec)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("wb_save_btn")
                ) { Text("Save Workbench") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
        }
    )
}
