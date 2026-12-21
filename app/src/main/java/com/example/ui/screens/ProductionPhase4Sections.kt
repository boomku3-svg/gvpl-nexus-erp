package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionValidation
import com.example.data.ToolingAssetRecord
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.KpiTile
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductionToolingAndDiesSection(
    assets: List<ToolingAssetRecord>,
    parties: List<PartyRecord>,
    employees: List<EmployeeRecord>,
    configMasters: List<ConfigMasterRecord>,
    prcs: List<PrcRecord>,
    searchQuery: String,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    canDelete: Boolean,
    externalAddRequestCounter: Int,
    onSaveAsset: (ToolingAssetRecord) -> Unit,
    onIncrementShots: (ToolingAssetRecord, Double) -> Unit,
    onDeleteAsset: (ToolingAssetRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val q = searchQuery.trim()
    var typeFilter by remember { mutableStateOf("ALL") }
    var editingAsset by remember { mutableStateOf<ToolingAssetRecord?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    LaunchedEffect(externalAddRequestCounter) {
        if (externalAddRequestCounter > 0) {
            editingAsset = if (typeFilter == "TOOL_CONSUMPTION") {
                ToolingAssetRecord(assetType = "TOOL_CONSUMPTION")
            } else null
            showDialog = true
        }
    }

    val filtered = remember(assets, typeFilter, q) {
        assets.filter {
            (typeFilter == "ALL" || it.assetType == typeFilter) &&
                (q.isBlank() || it.assetCode.contains(q, true) || it.assetName.contains(q, true) ||
                    it.custodianVendor.contains(q, true) || it.machineName.contains(q, true) || it.prcNo.contains(q, true))
        }
    }

    val diePatterns = remember(assets) { assets.filter { it.assetType != "TOOL_CONSUMPTION" } }
    val maintAlerts = remember(diePatterns) {
        diePatterns.count {
            it.status in listOf("MAINTENANCE_DUE", "RE_SINK_REQUIRED") ||
                (it.maxLifeShots > 0.0 && it.currentShots / it.maxLifeShots >= 0.85)
        }
    }
    val toolSpend = remember(assets) {
        assets.filter { it.assetType == "TOOL_CONSUMPTION" }.sumOf { it.qty * it.unitCost }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile(
                    title = "Patterns & Dies",
                    value = diePatterns.size.toString(),
                    subtitle = "$maintAlerts need re-sink / maint",
                    icon = GvplIcons.Production,
                    accentColor = if (maintAlerts > 0) t.warningInk else t.accentPrimary,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    title = "Tool Room Spend",
                    value = "INR ${Phase4Engines.fmtInr(toolSpend)}",
                    subtitle = "Carbide inserts & cutters logged",
                    icon = GvplIcons.AuditHistory,
                    accentColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            FilterChipStrip(
                options = listOf(
                    "ALL" to "All (${assets.size})",
                    "FOUNDRY_PATTERN" to "Patterns",
                    "FORGING_DIE" to "Forging Dies",
                    "FIXTURE_MOULD" to "Fixtures",
                    "TOOL_CONSUMPTION" to "Insert / Cutter Log"
                ),
                selectedKey = typeFilter,
                onSelect = { typeFilter = it },
                testTagPrefix = "tooling_filter"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Tooling, Dies or Insert Logs Yet",
                    subtitle = "Track Foundry Patterns at vendor foundries, Forging Die shot life (85%/100% alerts), and CNC Carbide Insert consumption.",
                    actionLabel = if (canWrite) "Add Tooling / Insert Log" else null,
                    onAction = if (canWrite) { { editingAsset = null; showDialog = true } } else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { a ->
                val isConsumption = a.assetType == "TOOL_CONSUMPTION"
                val pct = if (a.maxLifeShots > 0.0) (a.currentShots / a.maxLifeShots).toFloat().coerceIn(0f, 1f) else 0f
                GvplCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.testTag("tooling_card_${a.id}")) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${a.assetCode} • ${a.assetType.replace('_', ' ')}", style = MonoCodeStyle, color = t.accentPrimary)
                            Text(a.assetName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                        }
                        if (isConsumption) {
                            StatusBadge("INR ${Phase4Engines.fmtInr(a.qty * a.unitCost)}", BadgeTone.INFO)
                        } else {
                            StatusBadge(
                                label = a.status.replace('_', ' '),
                                tone = when (a.status) {
                                    "RE_SINK_REQUIRED", "SCRAPPED" -> BadgeTone.DANGER
                                    "MAINTENANCE_DUE" -> BadgeTone.WARNING
                                    else -> BadgeTone.SUCCESS
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (isConsumption) {
                        KeyValueLine("Machine / Operator", "${a.machineName.ifBlank { "-" }} • ${a.operatorName.ifBlank { "-" }}")
                        KeyValueLine("Qty / Rate / PRC", "${a.qty} ${a.uom} @ INR ${a.unitCost} | PRC: ${a.prcNo.ifBlank { "-" }}", isMono = true)
                    } else {
                        if (a.valveSizeRating.isNotBlank() || a.alloyGrade.isNotBlank()) {
                            KeyValueLine("Valve Spec / Alloy", "${a.valveSizeRating} • ${a.alloyGrade}")
                        }
                        KeyValueLine("Location / Custodian", "${a.locationType.replace('_', ' ')}${if (a.custodianVendor.isNotBlank()) " — ${a.custodianVendor}" else ""}")
                        KeyValueLine("Shot Life Usage", "${a.currentShots.toInt()} / ${a.maxLifeShots.toInt()} shots (${(pct * 100).toInt()}%)", isMono = true)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { pct },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = when {
                                pct >= 1f -> t.dangerInk
                                pct >= 0.85f -> t.warningInk
                                else -> t.successInk
                            }
                        )
                    }
                    if (a.remark.isNotBlank()) KeyValueLine("Note", a.remark)
                    if (canWrite || canModify || canDelete) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (canWrite && !isConsumption && a.status != "SCRAPPED") {
                                Button(
                                    onClick = { onIncrementShots(a, 100.0) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("tooling_add_shots_${a.id}")
                                ) { Text("+100 Shots") }
                            }
                            if (canModify && !isConsumption && a.status != "ACTIVE" && a.status != "SCRAPPED") {
                                OutlinedButton(
                                    onClick = {
                                        onSaveAsset(a.copy(currentShots = 0.0, lastMaintDate = Phase4Engines.todayStr(), status = "ACTIVE"))
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Re-Sink / Reset Shots") }
                            }
                            if (canModify) {
                                OutlinedButton(
                                    onClick = { editingAsset = a; showDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Edit") }
                            }
                            if (canDelete) {
                                OutlinedButton(
                                    onClick = { onDeleteAsset(a) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Delete", color = t.dangerInk) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ToolingAssetDialog(
            initial = editingAsset,
            existingAssets = assets,
            parties = parties,
            employees = employees,
            configMasters = configMasters,
            prcs = prcs,
            onDismiss = { showDialog = false },
            onSave = {
                onSaveAsset(it)
                showDialog = false
            }
        )
    }
}

@Composable
private fun ToolingAssetDialog(
    initial: ToolingAssetRecord?,
    existingAssets: List<ToolingAssetRecord> = emptyList(),
    parties: List<PartyRecord>,
    employees: List<EmployeeRecord>,
    configMasters: List<ConfigMasterRecord>,
    prcs: List<PrcRecord>,
    onDismiss: () -> Unit,
    onSave: (ToolingAssetRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var assetType by remember { mutableStateOf(initial?.assetType?.ifBlank { "FOUNDRY_PATTERN" } ?: "FOUNDRY_PATTERN") }
    var assetCode by remember { mutableStateOf(initial?.assetCode.orEmpty()) }
    var assetName by remember { mutableStateOf(initial?.assetName.orEmpty()) }
    var valveSizeRating by remember { mutableStateOf(initial?.valveSizeRating.orEmpty()) }
    var alloyGrade by remember { mutableStateOf(initial?.alloyGrade.orEmpty()) }
    var locationType by remember { mutableStateOf(initial?.locationType?.ifBlank { "IN_PLANT" } ?: "IN_PLANT") }
    var custodianVendor by remember { mutableStateOf(initial?.custodianVendor.orEmpty()) }
    var currentShots by remember { mutableStateOf((initial?.currentShots ?: 0.0).toInt().toString()) }
    var maxLifeShots by remember { mutableStateOf((initial?.maxLifeShots ?: 5000.0).toInt().toString()) }
    var qty by remember { mutableStateOf((initial?.qty ?: 1.0).toString()) }
    var uom by remember { mutableStateOf(initial?.uom?.ifBlank { "NOS" } ?: "NOS") }
    var unitCost by remember { mutableStateOf((initial?.unitCost ?: 0.0).toString()) }
    var machineName by remember { mutableStateOf(initial?.machineName.orEmpty()) }
    var operatorName by remember { mutableStateOf(initial?.operatorName.orEmpty()) }
    var prcNo by remember { mutableStateOf(initial?.prcNo.orEmpty()) }
    var status by remember { mutableStateOf(initial?.status?.ifBlank { "ACTIVE" } ?: "ACTIVE") }
    var remark by remember { mutableStateOf(initial?.remark.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val vendorOpts = remember(parties) { parties.map { SearchableOption(it.companyName, it.companyName, it.city) } }
    val empOpts = remember(employees) { employees.filter { it.active }.map { SearchableOption(it.name, it.name, it.empCode) } }
    val machineOpts = remember(configMasters) {
        configMasters.filter { it.masterType == "MACHINE" && it.status == "ACTIVE" }.map { SearchableOption(it.name, it.name, it.code) }
    }
    val prcOpts = remember(prcs) { prcs.map { SearchableOption(it.prcNo, it.prcNo, it.productName) } }

    ErpFormDialog(
        title = if (initial?.id?.isNotBlank() == true) "Edit Tooling / Insert Record" else "Add Pattern, Die or Tool Insert",
        onDismiss = onDismiss,
        confirmEnabled = assetName.isNotBlank(),
        onConfirm = {
            val shotsVal = if (currentShots.isBlank()) 0.0 else currentShots.toDoubleOrNull() ?: -1.0
            val maxShotsVal = if (maxLifeShots.isBlank()) 5000.0 else maxLifeShots.toDoubleOrNull() ?: 0.0
            val qtyVal = if (qty.isBlank()) 0.0 else qty.toDoubleOrNull() ?: -1.0
            val costVal = if (unitCost.isBlank()) 0.0 else unitCost.toDoubleOrNull() ?: -1.0
            val err = ProductionValidation.validateToolingAsset(
                assetType = assetType,
                assetCode = assetCode.trim(),
                assetName = assetName.trim(),
                currentShots = shotsVal,
                maxLifeShots = maxShotsVal,
                qty = qtyVal,
                unitCost = costVal,
                existingAssets = existingAssets,
                editingId = initial?.id.orEmpty()
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            errorText = null
            onSave(
                (initial ?: ToolingAssetRecord()).copy(
                    assetType = assetType,
                    assetCode = assetCode.trim(),
                    assetName = assetName.trim(),
                    valveSizeRating = valveSizeRating.trim(),
                    alloyGrade = alloyGrade.trim(),
                    locationType = locationType,
                    custodianVendor = custodianVendor.trim(),
                    currentShots = shotsVal,
                    maxLifeShots = maxShotsVal,
                    qty = qtyVal,
                    uom = uom.trim().ifBlank { "NOS" },
                    unitCost = costVal,
                    machineName = machineName.trim(),
                    operatorName = operatorName.trim(),
                    prcNo = prcNo.trim(),
                    lastMaintDate = initial?.lastMaintDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr(),
                    status = status,
                    remark = remark.trim()
                )
            )
        }
    ) {
        if (!errorText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.dangerInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        ErpDropdownField(
            label = "Record Type",
            selectedValue = assetType,
            options = listOf("FOUNDRY_PATTERN", "FORGING_DIE", "FIXTURE_MOULD", "TOOL_CONSUMPTION"),
            onSelect = { assetType = it; errorText = null }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(assetCode, { assetCode = it; errorText = null }, "Code (Auto if blank)", modifier = Modifier.weight(0.8f))
            ErpTextField(assetName, { assetName = it; errorText = null }, if (assetType == "TOOL_CONSUMPTION") "Insert / Cutter *" else "Pattern / Die Name *", modifier = Modifier.weight(1.4f))
        }
        if (assetType == "TOOL_CONSUMPTION") {
            ErpSearchableDropdownField("CNC / VMC Machine", machineName, machineOpts, { machineName = it }, allowCustom = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField("Operator", operatorName, empOpts, { operatorName = it }, allowCustom = true, modifier = Modifier.weight(1f))
                ErpSearchableDropdownField("PRC No", prcNo, prcOpts, { prcNo = it }, allowCustom = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(qty, { qty = it; errorText = null }, "Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(uom, { uom = it }, "UOM", modifier = Modifier.weight(0.7f))
                ErpTextField(unitCost, { unitCost = it; errorText = null }, "Rate (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(valveSizeRating, { valveSizeRating = it }, "Valve Size / Class", placeholder = "e.g. 25MM 800# Globe", modifier = Modifier.weight(1f))
                ErpTextField(alloyGrade, { alloyGrade = it }, "Alloy / Steel", placeholder = "e.g. CF8M / A105 / H13", modifier = Modifier.weight(1f))
            }
            ErpDropdownField(
                label = "Location",
                selectedValue = locationType,
                options = listOf("IN_PLANT", "VENDOR_FOUNDRY", "TOOL_ROOM", "UNDER_REPAIR"),
                onSelect = { locationType = it }
            )
            ErpSearchableDropdownField("Foundry / Die Vendor Custodian", custodianVendor, vendorOpts, { custodianVendor = it }, allowCustom = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(currentShots, { currentShots = it; errorText = null }, "Current Shots", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                ErpTextField(maxLifeShots, { maxLifeShots = it; errorText = null }, "Max Life Shots", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            }
            if (initial?.id?.isNotBlank() == true) {
                ErpDropdownField(
                    label = "Asset Status",
                    selectedValue = status,
                    options = listOf("ACTIVE", "MAINTENANCE_DUE", "RE_SINK_REQUIRED", "SCRAPPED"),
                    onSelect = { status = it }
                )
            }
        }
        ErpTextField(remark, { remark = it }, "Remarks / Maintenance Note")
    }
}

@Composable
fun ProductionScheduleSection(
    prcs: List<PrcRecord>,
    processLogs: List<ProcessLogRecord>,
    machineDowntime: List<MachineDowntimeRecord>,
    stageOptions: List<String>,
    searchQuery: String,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    onUpdatePrc: (PrcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val q = searchQuery.trim()
    var reschedulingPrc by remember { mutableStateOf<PrcRecord?>(null) }

    val openBreakdowns = remember(machineDowntime) {
        machineDowntime.filter { it.recordType != "PM_PLAN" && it.status != "RESOLVED" }
    }
    val scheduledPrcs = remember(prcs, q) {
        val visible = prcs.filter { it.status !in listOf("COMPLETED", "SHORT_CLOSED") }
            .filter { q.isBlank() || it.prcNo.contains(q, true) || it.productName.contains(q, true) || it.customerName.contains(q, true) || it.currentStage.contains(q, true) }
        ProductionValidation.sortScheduledPrcsChronologically(visible)
    }

    val stageCounts = remember(scheduledPrcs) {
        scheduledPrcs.groupBy { it.currentStage.ifBlank { "Cutting" } }.mapValues { it.value.size }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile(
                    title = "Active Shop Schedule",
                    value = scheduledPrcs.size.toString(),
                    subtitle = "${stageCounts.size} active production stages",
                    icon = GvplIcons.Production,
                    accentColor = t.accentPrimary,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    title = "Open Machine Stops",
                    value = openBreakdowns.size.toString(),
                    subtitle = if (openBreakdowns.isEmpty()) "All CNC/VMC lines healthy" else openBreakdowns.joinToString(", ") { it.machineName }.take(40),
                    icon = GvplIcons.AlertTriangle,
                    accentColor = if (openBreakdowns.isEmpty()) t.successInk else t.dangerInk,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (openBreakdowns.isNotEmpty()) {
            item {
                GvplCard(contentPadding = PaddingValues(12.dp)) {
                    Text("Breakdown / Downtime Alert", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.dangerInk)
                    openBreakdowns.take(4).forEach { bd ->
                        Text("• ${bd.machineName} (${bd.category}): ${bd.rootCause.ifBlank { bd.idleReason.ifBlank { bd.status } }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                }
            }
        }
        if (scheduledPrcs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Active PRCs in Schedule",
                    subtitle = "Create a Production Route Card (PRC) in SOP Desk to schedule machine & stage targets."
                )
            }
        } else {
            items(scheduledPrcs, key = { it.id }) { prc ->
                val lastLog = processLogs.firstOrNull { it.prcNo.equals(prc.prcNo, true) }
                val progress = if (prc.qty > 0.0) (prc.completedQty / prc.qty).toFloat().coerceIn(0f, 1f) else 0f
                val isMachineDown = lastLog?.machineName?.isNotBlank() == true &&
                    openBreakdowns.any { it.machineName.equals(lastLog.machineName, ignoreCase = true) }
                GvplCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.testTag("schedule_prc_${prc.id}")) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${prc.prcNo} • Due: ${prc.targetDate.ifBlank { "TBD" }}", style = MonoCodeStyle, color = t.accentPrimary)
                            Text(prc.productName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (isMachineDown) {
                                StatusBadge("DOWN", BadgeTone.DANGER)
                            }
                            StatusBadge(
                                label = prc.currentStage,
                                tone = if (prc.status == "ON_HOLD") BadgeTone.WARNING else BadgeTone.INFO
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    KeyValueLine("Customer / SO", "${prc.customerName} (${prc.soNo.ifBlank { "Stock" }})")
                    KeyValueLine("Qty Progress", "${prc.completedQty.toInt()} / ${prc.qty.toInt()} done • Machine: ${lastLog?.machineName?.ifBlank { "Unassigned" } ?: "Unassigned"}", isMono = true)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp), color = t.successInk)
                    if (canModify) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { reschedulingPrc = prc },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("schedule_edit_${prc.id}")
                        ) {
                            Text("Reschedule Stage / Target Date")
                        }
                    }
                }
            }
        }
    }

    reschedulingPrc?.let { target ->
        var nextStage by remember(target.id) { mutableStateOf(target.currentStage) }
        var nextDate by remember(target.id) { mutableStateOf(target.targetDate) }
        var nextStatus by remember(target.id) { mutableStateOf(target.status) }
        var nextNote by remember(target.id) { mutableStateOf(target.instruction) }
        var reschedError by remember(target.id) { mutableStateOf<String?>(null) }
        ErpFormDialog(
            title = "Reschedule ${target.prcNo}",
            onDismiss = { reschedulingPrc = null },
            onConfirm = {
                val err = ProductionValidation.validateScheduleReschedule(
                    prcDate = target.prcDate,
                    targetDate = nextDate.trim(),
                    nextStage = nextStage.trim()
                )
                if (err != null) {
                    reschedError = err
                    return@ErpFormDialog
                }
                reschedError = null
                onUpdatePrc(
                    target.copy(
                        currentStage = nextStage.trim(),
                        targetDate = nextDate.trim(),
                        status = nextStatus,
                        instruction = nextNote.trim()
                    )
                )
                reschedulingPrc = null
            }
        ) {
            if (!reschedError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.dangerBg,
                    border = BorderStroke(1.dp, t.dangerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = reschedError!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = t.dangerInk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            ErpSearchableDropdownField(
                label = "Assigned Stage",
                selectedValue = nextStage,
                options = remember(stageOptions) { stageOptions.map { SearchableOption(it, it) } },
                onSelect = { nextStage = it; reschedError = null },
                allowCustom = true
            )
            ErpTextField(nextDate, { nextDate = it; reschedError = null }, "Target Delivery Date", placeholder = "dd-MM-yyyy")
            ErpDropdownField("Schedule Status", nextStatus, listOf("PLANNING", "IN_PROGRESS", "ON_HOLD"), { nextStatus = it })
            ErpTextField(nextNote, { nextNote = it }, "Planner Instruction / Priority Note")
        }
    }
}
