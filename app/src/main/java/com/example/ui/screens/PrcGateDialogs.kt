package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import com.example.data.BomDefinitionRecord
import com.example.data.ConfigMasterRecord
import com.example.data.ItemRecord
import com.example.data.PrcRecord
import com.example.data.ProductionCatalog
import com.example.data.ProductionValidation
import com.example.data.StoreCatalog
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson

@Composable
fun PrcRequiredMaterialDialog(
    prc: PrcRecord,
    items: List<ItemRecord>,
    bomDefinitions: List<BomDefinitionRecord>,
    stageOptions: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<ProductionCatalog.PrcRequiredMaterialLine>) -> Unit
) {
    val t = LocalGvplTheme.current
    var lines by remember(prc.id, prc.requiredMaterialsJson) {
        mutableStateOf(ProductionCatalog.buildDefaultPrcMaterials(prc, items, bomDefinitions))
    }
    var addItemName by remember { mutableStateOf("") }
    var addQtyPerPc by remember { mutableStateOf("1") }
    var addStage by remember { mutableStateOf(prc.currentStage.ifBlank { "Cutting" }) }
    var addError by remember { mutableStateOf<String?>(null) }

    val materialOptions = remember(items) {
        items.filter { it.itemType != "PRODUCT_GROUP" && it.itemType != "FINISH_GOODS" }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemType.replace('_', ' ')} • ${it.materialGrade.ifBlank { it.itemCode }}",
                badge = "Stk: ${ErpFormatters.qty(it.stockQty)} ${it.uom.ifBlank { "NOS" }}"
            )
        }
    }

    ErpFormDialog(
        title = "Required Material — ${prc.prcNo}",
        confirmLabel = "Save Materials",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = { onSave(lines) }
    ) {
        Text(
            "${prc.productName} • Batch Qty: ${ErpFormatters.qty(prc.qty)}",
            style = MaterialTheme.typography.labelMedium,
            color = t.textSecondary
        )
        if (lines.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No BOM materials linked yet. Add components below or configure BOM inside Item Detail Workbench.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk,
                    modifier = Modifier.padding(10.dp)
                )
            }
        } else {
            lines.forEachIndexed { idx, line ->
                val matched = items.firstOrNull { it.itemName.equals(line.itemName, true) }
                val pending = (line.requiredQty - line.issuedQty).coerceAtLeast(0.0)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(line.itemName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${line.itemCode.ifBlank { "-" }} • Stage: ${line.requiredInProcess} • Stock: ${ErpFormatters.qty(matched?.stockQty ?: 0.0)} ${line.uom}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary
                                )
                            }
                            IconButton(
                                onClick = { lines = lines.filterIndexed { i, _ -> i != idx } },
                                modifier = Modifier.testTag("prc_mat_remove_$idx")
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove ${line.itemName}", tint = MutedCrimson)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpTextField(
                                value = line.qtyPerPc.toString(),
                                onValueChange = { raw ->
                                    val perPc = raw.toDoubleOrNull() ?: 0.0
                                    lines = lines.mapIndexed { i, item ->
                                        if (i == idx) item.copy(
                                            qtyPerPc = perPc,
                                            requiredQty = StoreCatalog.round3(perPc * prc.qty.coerceAtLeast(1.0))
                                        ) else item
                                    }
                                },
                                label = "Qty / Pc",
                                modifier = Modifier.weight(1f)
                            )
                            ErpTextField(
                                value = line.requiredQty.toString(),
                                onValueChange = { raw ->
                                    val req = raw.toDoubleOrNull() ?: 0.0
                                    lines = lines.mapIndexed { i, item ->
                                        if (i == idx) item.copy(requiredQty = req) else item
                                    }
                                },
                                label = "Required (${line.uom})",
                                modifier = Modifier.weight(1f)
                            )
                            Column(
                                modifier = Modifier.weight(0.9f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("Issued / Pend", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                Text(
                                    "${ErpFormatters.qty(line.issuedQty)} / ${ErpFormatters.qty(pending)}",
                                    style = MonoCodeStyle,
                                    color = if (pending > 0.0) t.warningInk else ForestGreen
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text("Add Material Component", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        ErpSearchableDropdownField(
            label = "Component / Raw Material",
            selectedValue = addItemName,
            options = materialOptions,
            onSelect = { addItemName = it },
            allowCustom = true,
            testTag = "prc_mat_add_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(addQtyPerPc, { addQtyPerPc = it; addError = null }, "Qty / Pc *", modifier = Modifier.weight(1f))
            ErpSearchableDropdownField(
                label = "Stage",
                selectedValue = addStage,
                options = stageOptions.map { SearchableOption(it, it) },
                onSelect = { addStage = it },
                allowCustom = true,
                modifier = Modifier.weight(1f),
                testTag = "prc_mat_add_stage"
            )
        }
        if (!addError.isNullOrBlank()) {
            Text(
                text = addError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MutedCrimson
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    val name = addItemName.trim()
                    val parsedPerPc = addQtyPerPc.toDoubleOrNull() ?: -1.0
                    if (name.isBlank()) {
                        addError = "Select a raw material or component item first."
                        return@OutlinedButton
                    }
                    if (!parsedPerPc.isFinite() || parsedPerPc <= 0.0) {
                        addError = "Qty / Pc must be greater than 0."
                        return@OutlinedButton
                    }
                    addError = null
                    val comp = items.firstOrNull { it.itemName.equals(name, true) }
                    val req = StoreCatalog.round3(parsedPerPc * prc.qty.coerceAtLeast(1.0))
                    lines = lines + ProductionCatalog.PrcRequiredMaterialLine(
                        itemName = name,
                        itemCode = comp?.itemCode.orEmpty(),
                        itemType = comp?.itemType ?: "RAW_MATERIAL",
                        uom = comp?.uom?.ifBlank { "NOS" } ?: "NOS",
                        qtyPerPc = parsedPerPc,
                        requiredQty = req,
                        issuedQty = 0.0,
                        requiredInProcess = addStage.ifBlank { "Cutting" }
                    )
                    addItemName = ""
                    addQtyPerPc = "1"
                },
                enabled = addItemName.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("prc_mat_add_btn")
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Line")
            }
            OutlinedButton(
                onClick = {
                    val blankPrc = prc.copy(requiredMaterialsJson = "")
                    lines = ProductionCatalog.buildDefaultPrcMaterials(blankPrc, items, bomDefinitions)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("prc_mat_reload_bom_btn")
            ) {
                Text("Reload Item BOM")
            }
        }
    }
}

@Composable
fun PrcSetProcessesDialog(
    prc: PrcRecord,
    items: List<ItemRecord>,
    bomDefinitions: List<BomDefinitionRecord>,
    configMasters: List<ConfigMasterRecord>,
    stageOptions: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<ProductionCatalog.PrcProcessStep>) -> Unit
) {
    val t = LocalGvplTheme.current
    var steps by remember(prc.id, prc.processRouteJson) {
        mutableStateOf(ProductionCatalog.buildDefaultPrcRoute(prc, items, bomDefinitions, configMasters))
    }
    var addStage by remember { mutableStateOf("") }

    ErpFormDialog(
        title = "Set Process Route — ${prc.prcNo}",
        confirmLabel = "Save Process Route",
        onDismiss = onDismiss,
        confirmEnabled = steps.isNotEmpty(),
        onConfirm = {
            val normalized = steps.mapIndexed { idx, s -> s.copy(seq = idx + 1) }
            val hasInitial = normalized.any { it.isInitial }
            val finalized = if (hasInitial) normalized else normalized.mapIndexed { idx, s -> s.copy(isInitial = idx == 0) }
            onSave(finalized)
        }
    ) {
        Text(
            "All route steps start enabled. Uncheck to skip, reorder, toggle Job/Vendor mode, and set preferred vendor & SLA days.",
            style = MaterialTheme.typography.labelMedium,
            color = t.textSecondary
        )
        steps.forEachIndexed { idx, step ->
            val isEnabled = step.enabled
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    !isEnabled -> t.headerSurface.copy(alpha = 0.55f)
                    step.isInitial -> t.accentPrimary.copy(alpha = 0.08f)
                    else -> t.headerSurface
                },
                border = BorderStroke(1.dp, if (step.isInitial && isEnabled) t.accentPrimary else t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isEnabled,
                            onCheckedChange = { chk ->
                                steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(enabled = chk, isInitial = if (chk) s.isInitial else false) else s }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        RadioButton(
                            selected = step.isInitial && isEnabled,
                            enabled = isEnabled,
                            onClick = {
                                steps = steps.mapIndexed { i, s -> s.copy(isInitial = i == idx) }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("prc_route_initial_$idx")
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${idx + 1}. ${step.processName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (step.isInitial && isEnabled) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                buildString {
                                    if (!isEnabled) append("Skipped")
                                    else append(if (step.isInitial) "Initial Stage" else "Sequence Step")
                                    append(if (step.isOutsource) " • VENDOR" else " • IN-HOUSE")
                                    if (step.isOutsource && step.slaDays > 0) append(" • ${step.slaDays}d SLA")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (step.isInitial && isEnabled) t.accentPrimary else t.textSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val mutable = steps.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx - 1, item)
                                    steps = mutable
                                }
                            },
                            enabled = idx > 0
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up ${step.processName}")
                        }
                        IconButton(
                            onClick = {
                                if (steps.size > 1) {
                                    val remaining = steps.filterIndexed { i, _ -> i != idx }
                                    steps = if (remaining.any { it.isInitial }) remaining else remaining.mapIndexed { i, s -> s.copy(isInitial = i == 0) }
                                }
                            },
                            enabled = steps.size > 1
                        ) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove ${step.processName}", tint = MutedCrimson)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = step.isOutsource,
                                onCheckedChange = { chk ->
                                    steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(isOutsource = chk) else s }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            Text("Vendor", style = MaterialTheme.typography.labelSmall)
                        }
                        if (step.isOutsource && isEnabled) {
                            ErpTextField(
                                value = step.preferredVendor,
                                onValueChange = { v ->
                                    steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(preferredVendor = v) else s }
                                },
                                label = "Vendor",
                                modifier = Modifier.weight(1.4f)
                            )
                            ErpTextField(
                                value = if (step.slaDays > 0) step.slaDays.toString() else "",
                                onValueChange = { v ->
                                    val d = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                                    steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(slaDays = d) else s }
                                },
                                label = "SLA d",
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            ErpSearchableDropdownField(
                label = "Add Process Stage",
                selectedValue = addStage,
                options = stageOptions.map { SearchableOption(it, it) },
                onSelect = { addStage = it },
                allowCustom = true,
                modifier = Modifier.weight(1f),
                testTag = "prc_route_add_stage"
            )
            OutlinedButton(
                onClick = {
                    val stage = addStage.trim()
                    if (stage.isNotBlank() && steps.none { it.processName.equals(stage, true) }) {
                        steps = steps + ProductionCatalog.PrcProcessStep(
                            seq = steps.size + 1,
                            processName = stage,
                            isInitial = steps.isEmpty(),
                            isOutsource = false
                        )
                        addStage = ""
                    }
                },
                enabled = addStage.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("prc_route_add_btn")
            ) { Text("+ Add") }
        }
    }
}

@Composable
fun PrcStartGateDialog(
    prc: PrcRecord,
    items: List<ItemRecord>,
    bomDefinitions: List<BomDefinitionRecord>,
    configMasters: List<ConfigMasterRecord>,
    isAdmin: Boolean = false,
    onOpenMaterials: () -> Unit,
    onOpenRoute: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmStart: (
        materials: List<ProductionCatalog.PrcRequiredMaterialLine>,
        steps: List<ProductionCatalog.PrcProcessStep>,
        overrideReason: String
    ) -> Unit
) {
    val t = LocalGvplTheme.current
    val materials = remember(prc, items, bomDefinitions) {
        ProductionCatalog.buildDefaultPrcMaterials(prc, items, bomDefinitions)
    }
    var steps by remember(prc, items, bomDefinitions, configMasters) {
        mutableStateOf(ProductionCatalog.buildDefaultPrcRoute(prc, items, bomDefinitions, configMasters))
    }
    var materialsConfirmed by remember(prc.id) { mutableStateOf(false) }
    var adminOverride by remember(prc.id) { mutableStateOf(false) }
    var overrideReason by remember(prc.id) { mutableStateOf("") }
    val initialStep = steps.firstOrNull { it.isInitial } ?: steps.firstOrNull()
    val bomSummary = remember(materials, items) {
        ProductionValidation.evaluatePrcStartGateBom(materials, items)
    }
    val gateEval = remember(prc, materials, isAdmin, adminOverride, overrideReason) {
        ProductionValidation.evaluatePrcStartGateRequirements(
            prc = prc,
            materials = materials,
            isAdmin = isAdmin,
            adminOverride = adminOverride,
            overrideReason = overrideReason
        )
    }

    ErpFormDialog(
        title = "Start Production Gate — ${prc.prcNo}",
        confirmLabel = "Confirm & Start PRC",
        onDismiss = onDismiss,
        confirmEnabled = steps.isNotEmpty() && materialsConfirmed && gateEval.canStart,
        onConfirm = {
            if (steps.isNotEmpty() && materialsConfirmed && gateEval.canStart) {
                val reason = if (gateEval.requiresOverride) overrideReason.trim() else ""
                onConfirmStart(materials, steps, reason)
            }
        }
    ) {
        Text(
            "${prc.productName} • Qty: ${ErpFormatters.qty(prc.qty)} • Batch: ${prc.batchNo.ifBlank { "-" }}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (gateEval.requiresOverride) t.dangerBg else t.successBg,
            border = BorderStroke(1.dp, if (gateEval.requiresOverride) t.dangerInk.copy(alpha = 0.45f) else t.successInk.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Start Gate Readiness Checklist",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (gateEval.requiresOverride) t.dangerInk else t.successInk
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(
                        if (gateEval.hasSavedRoute) "Route: Saved" else "Route: Missing",
                        if (gateEval.hasSavedRoute) BadgeTone.SUCCESS else BadgeTone.DANGER
                    )
                    StatusBadge(
                        if (gateEval.hasIssuedMaterial) "RM Issue: Recorded" else "RM Issue: None",
                        if (gateEval.hasIssuedMaterial) BadgeTone.SUCCESS else BadgeTone.DANGER
                    )
                }
                if (gateEval.missingReasons.isNotEmpty()) {
                    gateEval.missingReasons.forEach { reason ->
                        Text("• $reason", style = MaterialTheme.typography.labelSmall, color = t.dangerInk)
                    }
                    if (!isAdmin) {
                        Text(
                            "Complete the missing steps above (or ask an Admin to override with a reason) before starting.",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = t.dangerInk
                        )
                    }
                }
                if (isAdmin && gateEval.requiresOverride) {
                    Surface(
                        onClick = { adminOverride = !adminOverride },
                        shape = RoundedCornerShape(6.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, if (adminOverride) t.dangerInk else t.border),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = adminOverride, onCheckedChange = null, modifier = Modifier.minimumInteractiveComponentSize())
                            Text(
                                "Admin Override — Start without saved route / issued Store RM",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = t.dangerInk
                            )
                        }
                    }
                    if (adminOverride) {
                        ErpTextField(
                            value = overrideReason,
                            onValueChange = { overrideReason = it },
                            label = "Admin Override Reason (min 5 characters) *"
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1. Required Material BOM (${materials.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = onOpenMaterials,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("gate_edit_materials_btn")
                    ) { Text("Edit Materials") }
                }
                if (bomSummary.warnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = t.warningBg,
                        border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Store RM Warning (Requires Issue or Admin Override)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.warningInk
                            )
                            bomSummary.warnings.forEach { w ->
                                Text("• $w", style = MaterialTheme.typography.labelSmall, color = t.warningInk)
                            }
                        }
                    }
                }
                if (materials.isEmpty()) {
                    StatusBadge("No BOM rows linked (raw cutting or custom batch)", BadgeTone.WARNING)
                } else {
                    materials.take(5).forEach { m ->
                        val matched = items.firstOrNull { it.itemName.equals(m.itemName, true) }
                        val stk = matched?.stockQty ?: 0.0
                        val short = (m.requiredQty - m.issuedQty - stk).coerceAtLeast(0.0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                m.itemName,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Req ${ErpFormatters.qty(m.requiredQty)} | Stk ${ErpFormatters.qty(stk)} ${m.uom}",
                                style = MonoCodeStyle,
                                color = if (short > 0.0) t.warningInk else ForestGreen
                            )
                        }
                    }
                    if (materials.size > 5) {
                        Text("+ ${materials.size - 5} more material rows", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                    }
                }
                Surface(
                    onClick = { materialsConfirmed = !materialsConfirmed },
                    shape = RoundedCornerShape(6.dp),
                    color = if (materialsConfirmed) t.successBg else t.cardSurface,
                    border = BorderStroke(1.dp, if (materialsConfirmed) t.successInk.copy(alpha = 0.6f) else t.border),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("gate_materials_confirm_chk")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = materialsConfirmed,
                            onCheckedChange = null,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        Text(
                            "I confirm Required Material has been reviewed/issued for this stage.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (materialsConfirmed) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (materialsConfirmed) t.successInk else t.textPrimary
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("2. Initial Stage & Process Route (${steps.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = onOpenRoute,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("gate_edit_route_btn")
                    ) { Text("Set Processes") }
                }
                Text(
                    "Starting at: ${initialStep?.processName ?: prc.currentStage}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ForestGreen,
                    fontWeight = FontWeight.Bold
                )
                steps.forEachIndexed { idx, s ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = s.isInitial,
                            onClick = {
                                steps = steps.mapIndexed { i, st -> st.copy(isInitial = i == idx) }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        Text(
                            "${idx + 1}. ${s.processName}${if (s.isOutsource) " (Outsource)" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (s.isInitial) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}
