package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ComputedDuePmRow
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.GvplMaintenanceCatalog
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.MaintenanceSpareItem
import com.example.data.MaintenanceValidation
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.StoreTxnRecord
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import java.util.Locale

@Composable
internal fun MaintenanceDialogErrorBanner(message: String?) {
    if (message.isNullOrBlank()) return
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = t.dangerBg,
        border = BorderStroke(1.dp, t.dangerBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mnt_dialog_error_banner")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = t.dangerInk,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
internal fun MaintenanceSparesEditor(
    spares: List<MaintenanceSpareItem>,
    onChange: (List<MaintenanceSpareItem>) -> Unit,
    allItems: List<ItemRecord>,
    onQuickAddSpareItem: (String) -> Unit,
    allStoreTxns: List<StoreTxnRecord> = emptyList(),
    allPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
    canWriteStore: Boolean = true,
    canWritePurchase: Boolean = true,
    refDocNo: String = ""
) {
    val t = LocalGvplTheme.current
    var pickSpare by remember { mutableStateOf("") }
    var pickQty by remember { mutableStateOf("1") }
    var pickSource by remember { mutableStateOf(if (canWriteStore) "STORE_ISSUE" else "EXISTING") }
    var lineError by remember { mutableStateOf<String?>(null) }

    val itemOptions = remember(allItems) {
        allItems.filter { it.itemType != "PRODUCT_GROUP" }
            .sortedBy { it.itemName.lowercase() }
            .map {
                val stockBadge = "${ErpFormatters.qty(it.stockQty)} ${it.uom.ifBlank { "NOS" }}"
                SearchableOption(
                    value = it.itemName,
                    label = it.itemName,
                    sublabel = listOf(it.itemCode, it.category, it.materialGrade)
                        .filter { s -> s.isNotBlank() }
                        .joinToString(" • "),
                    badge = stockBadge
                )
            }
    }

    val matchedItem = remember(pickSpare, allItems) {
        allItems.firstOrNull { it.itemName.equals(pickSpare.trim(), ignoreCase = true) }
    }
    val pendingSameItemQty = remember(spares, pickSpare) {
        spares
            .filter {
                !it.synced &&
                    it.syncedDocNo.isBlank() &&
                    it.source == "STORE_ISSUE" &&
                    it.itemName.equals(pickSpare.trim(), ignoreCase = true)
            }
            .sumOf { it.qty }
    }
    val availableAfterStaged = remember(matchedItem, pendingSameItemQty) {
        ((matchedItem?.stockQty ?: 0.0) - pendingSameItemQty).coerceAtLeast(0.0)
    }
    val reqQty = pickQty.toDoubleOrNull() ?: 0.0
    val isShortage = matchedItem != null && availableAfterStaged + MaintenanceValidation.EPS < reqQty
    val totalSparesCost = remember(spares, allItems) {
        GvplMaintenanceCatalog.computeSparesTotalCost(spares, allItems)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = t.headerSurface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Spare Parts Used (Store Issue / Indent Sync)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (totalSparesCost > 0.0) {
                    StatusBadge(
                        label = "INR ${String.format(Locale.US, "%.2f", totalSparesCost)}",
                        tone = BadgeTone.INFO
                    )
                }
            }
            MaintenanceDialogErrorBanner(lineError)
            ErpSearchableDropdownField(
                label = "Select Spare / Consumable Item",
                selectedValue = pickSpare,
                placeholder = "Search Item Master or tap + to add new...",
                options = itemOptions,
                onSelect = { chosen ->
                    pickSpare = chosen
                    lineError = null
                    val m = allItems.firstOrNull { it.itemName.equals(chosen, true) }
                    if (m != null) {
                        val qVal = pickQty.toDoubleOrNull() ?: 1.0
                        val staged = spares
                            .filter { !it.synced && it.syncedDocNo.isBlank() && it.source == "STORE_ISSUE" && it.itemName.equals(chosen, true) }
                            .sumOf { it.qty }
                        val rem = m.stockQty - staged
                        pickSource = if (rem + MaintenanceValidation.EPS < qVal) {
                            if (canWritePurchase) "PURCHASE_INDENT" else "EXISTING"
                        } else if (canWriteStore) {
                            "STORE_ISSUE"
                        } else {
                            "EXISTING"
                        }
                    }
                },
                allowCustom = true,
                addNewLabel = "+ Create Spare Item in Item Master",
                onAddNewWithQuery = onQuickAddSpareItem,
                testTag = "mnt_spare_picker"
            )
            if (matchedItem != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remaining Stock: ${ErpFormatters.qty(availableAfterStaged)} ${matchedItem.uom.ifBlank { "NOS" }} • Rate: INR ${String.format(Locale.US, "%.2f", matchedItem.price)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isShortage) t.dangerInk else t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                    if (isShortage) {
                        StatusBadge("Low Stock", BadgeTone.WARNING)
                    } else {
                        StatusBadge("In Stock", BadgeTone.SUCCESS)
                    }
                }
            }
            if ((pickSource == "STORE_ISSUE" && !canWriteStore) || (pickSource == "PURCHASE_INDENT" && !canWritePurchase)) {
                Text(
                    text = if (pickSource == "STORE_ISSUE") {
                        "Store Write permission required for Store Issue (choose Log Only if needed)."
                    } else {
                        "Purchase Write permission required for Purchase Indent (choose Log Only if needed)."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = t.dangerInk
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ErpTextField(
                    value = pickQty,
                    onValueChange = { pickQty = it; lineError = null },
                    label = "Qty",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(0.75f)
                )
                ErpDropdownField(
                    label = "Action on Save",
                    selectedValue = when (pickSource) {
                        "PURCHASE_INDENT" -> "Raise Purchase Indent"
                        "EXISTING" -> "Log Only"
                        else -> "Issue from Store"
                    },
                    options = listOf("Issue from Store", "Raise Purchase Indent", "Log Only"),
                    onSelect = { choice ->
                        lineError = null
                        pickSource = when (choice) {
                            "Raise Purchase Indent" -> "PURCHASE_INDENT"
                            "Log Only" -> "EXISTING"
                            else -> "STORE_ISSUE"
                        }
                    },
                    modifier = Modifier.weight(1.35f)
                )
            }
            Button(
                onClick = {
                    val clean = pickSpare.trim()
                    val q = pickQty.toDoubleOrNull() ?: 0.0
                    if (clean.isBlank()) {
                        lineError = "Select or enter a spare item name."
                        return@Button
                    }
                    if (!q.isFinite() || q <= 0.0) {
                        lineError = "Spare quantity must be greater than 0."
                        return@Button
                    }
                    val m = allItems.firstOrNull { it.itemName.equals(clean, true) }
                    val candidate = MaintenanceSpareItem(
                        itemName = m?.itemName ?: clean,
                        itemCode = m?.itemCode.orEmpty(),
                        qty = q,
                        uom = m?.uom?.ifBlank { "NOS" } ?: "NOS",
                        source = pickSource,
                        unitCost = m?.price ?: 0.0
                    )
                    val batchCheck = MaintenanceValidation.validateMaintenanceSparesBatch(
                        spares = spares + candidate,
                        items = allItems,
                        canWriteStore = canWriteStore,
                        canWritePurchase = canWritePurchase,
                        existingStoreTxns = allStoreTxns,
                        existingPurchaseDocs = allPurchaseDocs,
                        refDocNo = refDocNo
                    )
                    if (!batchCheck.valid) {
                        lineError = batchCheck.errors.first()
                        return@Button
                    }
                    lineError = null
                    onChange(spares + candidate)
                    pickSpare = ""
                    pickQty = "1"
                },
                enabled = pickSpare.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("mnt_spare_add_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add spare part", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Spare Part Line")
            }

            if (spares.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                spares.forEachIndexed { idx, sp ->
                    val rate = if (sp.unitCost > 0.0) sp.unitCost else {
                        allItems.firstOrNull { it.itemName.equals(sp.itemName.trim(), true) }?.price ?: 0.0
                    }
                    val lineCost = MaintenanceValidation.roundCost(sp.qty * rate)
                    val isLocked = sp.synced || sp.syncedDocNo.isNotBlank()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${sp.itemName}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("${ErpFormatters.qty(sp.qty)} ${sp.uom} • ")
                                    append(
                                        when (sp.source) {
                                            "PURCHASE_INDENT" -> "Raise Purchase Indent"
                                            "EXISTING" -> "Logged Only"
                                            else -> "Issue from Store"
                                        }
                                    )
                                    if (lineCost > 0.0) {
                                        append(" • INR ${String.format(Locale.US, "%.2f", lineCost)}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )
                        }
                        if (isLocked) {
                            StatusBadge(
                                label = sp.syncedDocNo.ifBlank { "Synced" },
                                tone = BadgeTone.SUCCESS
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    lineError = null
                                    onChange(spares.filterIndexed { i, _ -> i != idx })
                                },
                                modifier = Modifier.testTag("mnt_spare_del_$idx")
                            ) {
                                Icon(
                                    GvplIcons.TrashDelete,
                                    contentDescription = "Remove spare",
                                    tint = t.dangerInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditBreakdownDialog(
    initial: MachineDowntimeRecord?,
    existingRecords: List<MachineDowntimeRecord>,
    machines: List<ConfigMasterRecord>,
    idleReasons: List<ConfigMasterRecord>,
    prcs: List<PrcRecord>,
    employees: List<EmployeeRecord>,
    vendors: List<PartyRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    reportedByDefault: String,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onSave: (MachineDowntimeRecord) -> Unit,
    onDismiss: () -> Unit
) {
    var breakdownTime by remember(initial?.id) {
        mutableStateOf(initial?.startTime?.ifBlank { GvplMaintenanceCatalog.nowTimestampDisplay() } ?: GvplMaintenanceCatalog.nowTimestampDisplay())
    }
    var prcNo by remember(initial?.id) { mutableStateOf(initial?.prcNo.orEmpty()) }
    var machineName by remember(initial?.id) { mutableStateOf(initial?.machineName.orEmpty()) }
    var department by remember(initial?.id) { mutableStateOf(initial?.department?.ifBlank { "Production" } ?: "Production") }
    var idleReason by remember(initial?.id) { mutableStateOf(initial?.idleReason.orEmpty()) }
    var category by remember(initial?.id) { mutableStateOf(initial?.category?.ifBlank { "MECHANICAL" } ?: "MECHANICAL") }
    var assignedTo by remember(initial?.id) { mutableStateOf(initial?.assignedTo.orEmpty()) }
    var vendorName by remember(initial?.id) { mutableStateOf(initial?.vendorName.orEmpty()) }
    var remark by remember(initial?.id) { mutableStateOf(initial?.remark.orEmpty()) }
    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember(initial?.id) { mutableStateOf<String?>(null) }

    val machineOptions = remember(machines) {
        machines.map {
            SearchableOption(
                value = it.name,
                label = if (it.code.isNotBlank()) "${it.code} - ${it.name}" else it.name,
                sublabel = it.refCode.ifBlank { it.category },
                badge = if (it.flagA) "PM" else "MC"
            )
        }
    }
    val prcOptions = remember(prcs) {
        prcs.map {
            SearchableOption(
                value = it.prcNo,
                label = it.prcNo,
                sublabel = listOf(it.productName, it.customerName).filter { s -> s.isNotBlank() }.joinToString(" • "),
                badge = it.status
            )
        }
    }
    val reasonOptions = remember(idleReasons) {
        val custom = idleReasons.map {
            SearchableOption(it.name, it.name, it.category.ifBlank { "Idle Reason" }, it.code)
        }
        val defaults = GvplMaintenanceCatalog.DEFAULT_IDLE_REASONS.map {
            SearchableOption(it, it, "Standard Breakdown Reason")
        }
        (custom + defaults).distinctBy { it.value.lowercase() }
    }
    val employeeOptions = remember(employees) {
        employees.filter { it.active }.map {
            SearchableOption(it.name, it.name, it.department.ifBlank { it.designation }, it.empCode)
        }
    }
    val vendorOptions = remember(vendors) {
        vendors.filter { it.active }.map {
            SearchableOption(it.companyName, it.companyName, it.city, it.partyType)
        }
    }

    ErpFormDialog(
        title = if (initial == null) "Add Machine Breakdown" else "Edit Breakdown (${initial.logNo})",
        confirmLabel = if (initial == null) "Log Breakdown" else "Save Changes",
        confirmEnabled = machineName.isNotBlank() && breakdownTime.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            val base = initial ?: MachineDowntimeRecord(
                reportedBy = reportedByDefault,
                status = "OPEN",
                recordType = "BREAKDOWN"
            )
            val candidate = base.copy(
                recordType = "BREAKDOWN",
                startTime = breakdownTime.trim(),
                prcNo = prcNo.trim(),
                machineName = machineName.trim(),
                department = department.trim().ifBlank { "Production" },
                idleReason = idleReason.trim(),
                category = category.trim().ifBlank { "MECHANICAL" },
                assignedTo = assignedTo.trim(),
                vendorName = vendorName.trim(),
                remark = remark.trim(),
                rootCause = base.rootCause.ifBlank { idleReason.trim() }
            )
            val check = MaintenanceValidation.validateBreakdownSave(
                record = candidate,
                existingRecords = existingRecords,
                editingId = initial?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            onSave(candidate)
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        ErpTextField(
            value = breakdownTime,
            onValueChange = { breakdownTime = it; errorText = null },
            label = "Breakdown Time *",
            placeholder = "dd-MM-yyyy hh:mm:ss AM/PM"
        )
        ErpSearchableDropdownField(
            label = "PRC No. (Production Link)",
            selectedValue = prcNo,
            placeholder = "Select running PRC (Optional)...",
            options = prcOptions,
            onSelect = { prcNo = it; errorText = null },
            allowCustom = true,
            testTag = "mnt_bd_prc_picker"
        )
        ErpSearchableDropdownField(
            label = "Machine *",
            selectedValue = machineName,
            placeholder = "Select Machine or tap + Add...",
            options = machineOptions,
            onSelect = { chosen ->
                machineName = chosen
                errorText = null
                machines.firstOrNull { it.name.equals(chosen, true) }?.let { mc ->
                    if (mc.refCode.isNotBlank()) department = mc.refCode
                }
            },
            allowCustom = true,
            addNewLabel = "+ Add Machine to Machineries",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.Machine(q) },
            testTag = "mnt_bd_machine_picker"
        )
        ErpSearchableDropdownField(
            label = "Idle Reason *",
            selectedValue = idleReason,
            placeholder = "Select Idle / Breakdown Reason...",
            options = reasonOptions,
            onSelect = { idleReason = it; errorText = null },
            allowCustom = true,
            addNewLabel = "+ Add Idle Reason to Reason Master",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.IdleReason(q) },
            testTag = "mnt_bd_reason_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Category",
                selectedValue = category,
                options = GvplMaintenanceCatalog.BREAKDOWN_CATEGORIES,
                onSelect = { category = it; errorText = null },
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = department,
                onValueChange = { department = it },
                label = "Process / Dept",
                modifier = Modifier.weight(1f)
            )
        }
        ErpSearchableDropdownField(
            label = "Assigned Technician (Employee)",
            selectedValue = assignedTo,
            placeholder = "Select internal technician...",
            options = employeeOptions,
            onSelect = { assignedTo = it },
            allowCustom = true,
            testTag = "mnt_bd_tech_picker"
        )
        ErpSearchableDropdownField(
            label = "External Agency / Vendor (Optional)",
            selectedValue = vendorName,
            placeholder = "Select repair agency...",
            options = vendorOptions,
            onSelect = { vendorName = it },
            allowCustom = true,
            addNewLabel = "+ Add Maintenance Vendor",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.Customer("VENDOR", q) },
            testTag = "mnt_bd_vendor_picker"
        )
        ErpTextField(
            value = remark,
            onValueChange = { remark = it },
            label = "Remark",
            placeholder = "Symptoms, operator observations...",
            singleLine = false,
            minLines = 2
        )
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.Machine -> machineName = created
                    is QuickAddTarget.IdleReason -> idleReason = created
                    is QuickAddTarget.Customer -> vendorName = created
                    else -> Unit
                }
            },
            onDismiss = { quickAddTarget = null }
        )
    }
}

@Composable
fun ResolveBreakdownDialog(
    record: MachineDowntimeRecord,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    allStoreTxns: List<StoreTxnRecord> = emptyList(),
    allPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
    canWriteStore: Boolean = true,
    canWritePurchase: Boolean = true,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onResolve: (MachineDowntimeRecord, List<MaintenanceSpareItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultEnd = remember(record.id) {
        record.endTime.ifBlank { GvplMaintenanceCatalog.nowTimestampDisplay() }
    }
    var endTime by remember(record.id) { mutableStateOf(defaultEnd) }
    var downtimeText by remember(record.id) {
        val autoMins = GvplMaintenanceCatalog.computeDowntimeMinutes(record.startTime, defaultEnd)
        mutableStateOf((if (record.downtimeMinutes > 0) record.downtimeMinutes else autoMins).toString())
    }
    var rootCause by remember(record.id) { mutableStateOf(record.rootCause.ifBlank { record.idleReason }) }
    var actionTaken by remember(record.id) { mutableStateOf(record.actionTaken) }
    var remark by remember(record.id) { mutableStateOf(record.remark) }
    var spares by remember(record.id) { mutableStateOf(GvplMaintenanceCatalog.parseSpares(record.sparesJson)) }
    var quickSpareQuery by remember { mutableStateOf<String?>(null) }
    var errorText by remember(record.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Complete Breakdown: ${record.machineName}",
        confirmLabel = "Mark Completed",
        confirmEnabled = endTime.isNotBlank() && actionTaken.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            val mins = downtimeText.trim().toIntOrNull() ?: 0
            val check = MaintenanceValidation.validateResolveBreakdown(
                startTime = record.startTime,
                endTime = endTime,
                downtimeMinutes = mins,
                actionTaken = actionTaken,
                spares = spares,
                items = allItems,
                canWriteStore = canWriteStore,
                canWritePurchase = canWritePurchase,
                existingStoreTxns = allStoreTxns,
                existingPurchaseDocs = allPurchaseDocs,
                refDocNo = record.logNo
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            val totalCost = GvplMaintenanceCatalog.computeSparesTotalCost(spares, allItems)
            val updated = record.copy(
                endTime = endTime.trim(),
                downtimeMinutes = mins,
                rootCause = rootCause.trim(),
                actionTaken = actionTaken.trim(),
                remark = remark.trim(),
                sparesJson = GvplMaintenanceCatalog.serializeSpares(spares),
                spareCostTotal = totalCost,
                status = "RESOLVED"
            )
            onResolve(updated, spares)
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        Text(
            text = "Ref: ${record.logNo} • Started: ${record.startTime.ifBlank { record.logDate }}",
            style = MaterialTheme.typography.labelMedium,
            color = LocalGvplTheme.current.textSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = endTime,
                onValueChange = {
                    endTime = it
                    errorText = null
                    val calc = GvplMaintenanceCatalog.computeSignedDowntimeMinutes(record.startTime, it)
                    if (calc != null && calc > 0) downtimeText = calc.toString()
                },
                label = "End Time *",
                modifier = Modifier.weight(1.35f)
            )
            ErpTextField(
                value = downtimeText,
                onValueChange = { downtimeText = it; errorText = null },
                label = "Downtime (min) *",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(0.75f)
            )
        }
        ErpTextField(
            value = rootCause,
            onValueChange = { rootCause = it },
            label = "Root Cause",
            placeholder = "Identified mechanical/electrical cause"
        )
        ErpTextField(
            value = actionTaken,
            onValueChange = { actionTaken = it; errorText = null },
            label = "Corrective Action Taken *",
            placeholder = "Replaced bearing, calibrated spindle...",
            singleLine = false,
            minLines = 2
        )
        ErpTextField(
            value = remark,
            onValueChange = { remark = it },
            label = "Closing Remark"
        )
        MaintenanceSparesEditor(
            spares = spares,
            onChange = { spares = it; errorText = null },
            allItems = allItems,
            onQuickAddSpareItem = { q -> quickSpareQuery = q },
            allStoreTxns = allStoreTxns,
            allPurchaseDocs = allPurchaseDocs,
            canWriteStore = canWriteStore,
            canWritePurchase = canWritePurchase,
            refDocNo = record.logNo
        )
    }

    quickSpareQuery?.let { q ->
        QuickAddMasterDialog(
            target = QuickAddTarget.SubItem("CONSUMABLE", q),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ ->
                spares = spares + MaintenanceSpareItem(
                    itemName = created,
                    qty = 1.0,
                    uom = "NOS",
                    source = if (canWritePurchase) "PURCHASE_INDENT" else "EXISTING"
                )
            },
            onDismiss = { quickSpareQuery = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreventiveActivityDialog(
    initial: ConfigMasterRecord?,
    existingActivities: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    onSave: (ConfigMasterRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var activityName by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var selectedFreqs by remember(initial?.id) {
        mutableStateOf(
            if (initial != null) GvplMaintenanceCatalog.parseFrequencies(initial).toSet()
            else setOf("Monthly")
        )
    }
    var checklist by remember(initial?.id) { mutableStateOf(initial?.details.orEmpty()) }
    var defaultSpare by remember(initial?.id) { mutableStateOf(initial?.refCode.orEmpty()) }
    var errorText by remember(initial?.id) { mutableStateOf<String?>(null) }

    val spareOptions = remember(allItems) {
        allItems.filter { it.itemType != "PRODUCT_GROUP" }
            .sortedBy { it.itemName.lowercase() }
            .map { SearchableOption(it.itemName, it.itemName, it.category, it.uom) }
    }

    ErpFormDialog(
        title = if (initial == null) "Add Machine Activity" else "Edit Machine Activity",
        confirmLabel = if (initial == null) "Save Activity" else "Update Activity",
        confirmEnabled = activityName.isNotBlank() && selectedFreqs.isNotEmpty(),
        onDismiss = onDismiss,
        onConfirm = {
            val orderedFreqs = GvplMaintenanceCatalog.FREQUENCIES
                .filter { it in selectedFreqs }
                .ifEmpty { selectedFreqs.toList() }
            val check = MaintenanceValidation.validatePreventiveActivity(
                name = activityName,
                frequencies = orderedFreqs,
                existingActivities = existingActivities,
                editingId = initial?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            val freqJoined = orderedFreqs.joinToString(", ")
            val codeVal = initial?.code?.ifBlank { null }
                ?: "ACT-${activityName.trim().replace(Regex("[^A-Za-z0-9]"), "").take(6).uppercase().ifBlank { "PM" }}"
            val base = initial ?: ConfigMasterRecord(masterType = "MAINTENANCE_ACTIVITY", status = "ACTIVE")
            onSave(
                base.copy(
                    masterType = "MAINTENANCE_ACTIVITY",
                    code = codeVal,
                    name = activityName.trim(),
                    category = freqJoined,
                    subtitle = freqJoined,
                    refCode = defaultSpare.trim(),
                    details = checklist.trim(),
                    status = "ACTIVE"
                )
            )
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        ErpTextField(
            value = activityName,
            onValueChange = { activityName = it; errorText = null },
            label = "Activities *",
            placeholder = "e.g. Lubrication Oil, Machine Spindle"
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Frequency * (Select one or more)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GvplMaintenanceCatalog.FREQUENCIES.forEach { freq ->
                    val selected = freq in selectedFreqs
                    FilterChip(
                        selected = selected,
                        onClick = {
                            errorText = null
                            selectedFreqs = if (selected) selectedFreqs - freq else selectedFreqs + freq
                        },
                        label = { Text(freq, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = t.accentPrimary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mnt_freq_chip_${freq.lowercase().replace(" ", "_")}")
                    )
                }
            }
        }
        ErpSearchableDropdownField(
            label = "Default Spare / Consumable (Optional)",
            selectedValue = defaultSpare,
            placeholder = "Link spare from Item Master...",
            options = spareOptions,
            onSelect = { defaultSpare = it },
            allowCustom = true,
            testTag = "mnt_act_spare_picker"
        )
        ErpTextField(
            value = checklist,
            onValueChange = { checklist = it },
            label = "Checklist / Inspection Steps",
            placeholder = "Points to inspect during preventive check...",
            singleLine = false,
            minLines = 2
        )
    }
}

@Composable
fun SchedulePmDialog(
    rows: List<ComputedDuePmRow>,
    existingRecords: List<MachineDowntimeRecord>,
    employees: List<EmployeeRecord>,
    vendors: List<PartyRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onConfirmSchedule: (scheduleDate: String, assignedTo: String, vendorName: String, remark: String) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var scheduleDate by remember(rows) { mutableStateOf(GvplMaintenanceCatalog.todayDmy()) }
    var assignedTo by remember(rows) { mutableStateOf(rows.firstOrNull()?.assignedTo.orEmpty()) }
    var vendorName by remember(rows) { mutableStateOf("") }
    var remark by remember(rows) { mutableStateOf(rows.firstOrNull()?.remark.orEmpty()) }
    var quickVendorQuery by remember { mutableStateOf<String?>(null) }
    var errorText by remember(rows) { mutableStateOf<String?>(null) }

    val empOptions = remember(employees) {
        employees.filter { it.active }.map {
            SearchableOption(it.name, it.name, it.department, it.empCode)
        }
    }
    val vendorOptions = remember(vendors) {
        vendors.filter { it.active }.map {
            SearchableOption(it.companyName, it.companyName, it.city, it.partyType)
        }
    }

    ErpFormDialog(
        title = if (rows.size == 1) "Schedule Maintenance" else "Bulk Schedule (${rows.size} Tasks)",
        confirmLabel = "Confirm & Send to Production",
        confirmEnabled = scheduleDate.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            val check = MaintenanceValidation.validateSchedulePmRows(
                rows = rows,
                scheduleDate = scheduleDate,
                existingRecords = existingRecords
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            onConfirmSchedule(scheduleDate.trim(), assignedTo.trim(), vendorName.trim(), remark.trim())
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.accentContainer,
            border = BorderStroke(1.dp, t.accentBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.take(5).forEach { r ->
                    Text(
                        text = "${r.machineName} • ${r.activityName} (${r.frequency}) — Due ${r.dueDate}",
                        style = MaterialTheme.typography.labelMedium,
                        color = t.accentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (rows.size > 5) {
                    Text(
                        text = "+ ${rows.size - 5} more selected tasks",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary
                    )
                }
            }
        }
        ErpTextField(
            value = scheduleDate,
            onValueChange = { scheduleDate = it; errorText = null },
            label = "Schedule Date *",
            placeholder = "dd-MM-yyyy"
        )
        ErpSearchableDropdownField(
            label = "Assigned Technician",
            selectedValue = assignedTo,
            placeholder = "Select technician from User Master...",
            options = empOptions,
            onSelect = { assignedTo = it },
            allowCustom = true,
            testTag = "mnt_sched_tech_picker"
        )
        ErpSearchableDropdownField(
            label = "External Service Agency (Optional)",
            selectedValue = vendorName,
            placeholder = "Select agency or tap + Add...",
            options = vendorOptions,
            onSelect = { vendorName = it },
            allowCustom = true,
            addNewLabel = "+ Add Service Agency",
            onAddNewWithQuery = { q -> quickVendorQuery = q },
            testTag = "mnt_sched_vendor_picker"
        )
        ErpTextField(
            value = remark,
            onValueChange = { remark = it },
            label = "Plan Notes",
            placeholder = "Shutdown window, safety instructions...",
            singleLine = false,
            minLines = 2
        )
    }

    quickVendorQuery?.let { q ->
        QuickAddMasterDialog(
            target = QuickAddTarget.Customer("VENDOR", q),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ -> vendorName = created },
            onDismiss = { quickVendorQuery = null }
        )
    }
}

@Composable
fun AddManualPmPlanDialog(
    machines: List<ConfigMasterRecord>,
    activities: List<ConfigMasterRecord>,
    existingRecords: List<MachineDowntimeRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    reportedByDefault: String,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onSave: (MachineDowntimeRecord) -> Unit,
    onDismiss: () -> Unit
) {
    var machineName by remember { mutableStateOf("") }
    var activityName by remember { mutableStateOf("") }
    var frequency by remember { mutableStateOf("Monthly") }
    var lastDate by remember { mutableStateOf(GvplMaintenanceCatalog.todayDmy()) }
    var dueDate by remember { mutableStateOf(GvplMaintenanceCatalog.computeNextDueDate(GvplMaintenanceCatalog.todayDmy(), "Monthly")) }
    var remark by remember { mutableStateOf("") }
    var quickMachineQuery by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val machineOptions = remember(machines) {
        machines.map { SearchableOption(it.name, "${it.code.ifBlank { "MC" }} - ${it.name}", it.refCode, if (it.flagA) "PM" else "MC") }
    }
    val activityOptions = remember(activities) {
        activities.map { SearchableOption(it.name, it.name, it.category.ifBlank { it.subtitle }, it.code) }
    }

    ErpFormDialog(
        title = "Add Preventive Maintenance Plan",
        confirmLabel = "Add to Due List",
        confirmEnabled = machineName.isNotBlank() && activityName.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            val check = MaintenanceValidation.validateManualPmPlan(
                machineName = machineName,
                activityName = activityName,
                frequency = frequency,
                lastMaintenanceDate = lastDate,
                dueDate = dueDate,
                existingRecords = existingRecords
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            onSave(
                MachineDowntimeRecord(
                    recordType = "PM_PLAN",
                    machineName = machineName.trim(),
                    department = machines.firstOrNull { it.name.equals(machineName, true) }?.refCode?.ifBlank { "Production" } ?: "Production",
                    category = "PREVENTIVE",
                    reportedBy = reportedByDefault,
                    activityName = activityName.trim(),
                    frequency = frequency,
                    lastMaintenanceDate = lastDate.trim(),
                    dueDate = dueDate.trim(),
                    workflowStage = "DUE",
                    status = "OPEN",
                    remark = remark.trim()
                )
            )
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        ErpSearchableDropdownField(
            label = "Machine *",
            selectedValue = machineName,
            placeholder = "Select Machine or tap + Add...",
            options = machineOptions,
            onSelect = { machineName = it; errorText = null },
            allowCustom = true,
            addNewLabel = "+ Add Machine to Machineries",
            onAddNewWithQuery = { q -> quickMachineQuery = q },
            testTag = "mnt_plan_machine_picker"
        )
        ErpSearchableDropdownField(
            label = "Preventive Activity *",
            selectedValue = activityName,
            placeholder = "Select Activity...",
            options = activityOptions,
            onSelect = { chosen ->
                activityName = chosen
                errorText = null
                activities.firstOrNull { it.name.equals(chosen, true) }?.let { act ->
                    val firstFreq = GvplMaintenanceCatalog.parseFrequencies(act).firstOrNull() ?: "Monthly"
                    frequency = firstFreq
                    if (GvplMaintenanceCatalog.parseStrictLocalDate(lastDate) != null) {
                        dueDate = GvplMaintenanceCatalog.computeNextDueDate(lastDate, firstFreq)
                    }
                }
            },
            allowCustom = true,
            testTag = "mnt_plan_activity_picker"
        )
        ErpDropdownField(
            label = "Frequency *",
            selectedValue = frequency,
            options = GvplMaintenanceCatalog.FREQUENCIES,
            onSelect = {
                frequency = it
                errorText = null
                if (GvplMaintenanceCatalog.parseStrictLocalDate(lastDate) != null) {
                    dueDate = GvplMaintenanceCatalog.computeNextDueDate(lastDate, it)
                }
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = lastDate,
                onValueChange = {
                    lastDate = it
                    errorText = null
                    if (GvplMaintenanceCatalog.parseStrictLocalDate(it) != null) {
                        dueDate = GvplMaintenanceCatalog.computeNextDueDate(it, frequency)
                    }
                },
                label = "Last Maint. Date",
                placeholder = "dd-MM-yyyy",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = dueDate,
                onValueChange = { dueDate = it; errorText = null },
                label = "Due Date *",
                placeholder = "dd-MM-yyyy",
                modifier = Modifier.weight(1f)
            )
        }
        ErpTextField(value = remark, onValueChange = { remark = it }, label = "Remark")
    }

    quickMachineQuery?.let { q ->
        QuickAddMasterDialog(
            target = QuickAddTarget.Machine(q),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ -> machineName = created },
            onDismiss = { quickMachineQuery = null }
        )
    }
}

@Composable
fun HandoverWorkCompleteDialog(
    record: MachineDowntimeRecord,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    allStoreTxns: List<StoreTxnRecord> = emptyList(),
    allPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
    canWriteStore: Boolean = true,
    canWritePurchase: Boolean = true,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onCompleteWork: (MachineDowntimeRecord, List<MaintenanceSpareItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var actionTaken by remember(record.id) { mutableStateOf(record.actionTaken.ifBlank { "Preventive checklist completed & machine tested." }) }
    var durationMins by remember(record.id) {
        mutableStateOf((if (record.downtimeMinutes > 0) record.downtimeMinutes else 30).toString())
    }
    var remark by remember(record.id) { mutableStateOf(record.remark) }
    var spares by remember(record.id) { mutableStateOf(GvplMaintenanceCatalog.parseSpares(record.sparesJson)) }
    var quickSpareQuery by remember { mutableStateOf<String?>(null) }
    var errorText by remember(record.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Complete PM Work: ${record.machineName}",
        confirmLabel = "Submit for Production Acceptance",
        confirmEnabled = actionTaken.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            val mins = durationMins.trim().toIntOrNull() ?: 0
            val check = MaintenanceValidation.validateHandoverComplete(
                record = record,
                actionTaken = actionTaken,
                durationMinutes = mins,
                spares = spares,
                items = allItems,
                canWriteStore = canWriteStore,
                canWritePurchase = canWritePurchase,
                existingStoreTxns = allStoreTxns,
                existingPurchaseDocs = allPurchaseDocs
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            val totalCost = GvplMaintenanceCatalog.computeSparesTotalCost(spares, allItems)
            val updated = record.copy(
                actionTaken = actionTaken.trim(),
                downtimeMinutes = mins,
                remark = remark.trim(),
                sparesJson = GvplMaintenanceCatalog.serializeSpares(spares),
                spareCostTotal = totalCost,
                workflowStage = "ACCEPTANCE",
                status = "IN_REPAIR",
                endTime = GvplMaintenanceCatalog.nowTimestampDisplay()
            )
            onCompleteWork(updated, spares)
            onDismiss()
        }
    ) {
        MaintenanceDialogErrorBanner(errorText)
        Text(
            text = "${record.activityName} (${record.frequency}) • Scheduled ${record.scheduleDate}",
            style = MaterialTheme.typography.labelMedium,
            color = LocalGvplTheme.current.textSecondary
        )
        ErpTextField(
            value = actionTaken,
            onValueChange = { actionTaken = it; errorText = null },
            label = "Checklist & Work Completed *",
            singleLine = false,
            minLines = 2
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = durationMins,
                onValueChange = { durationMins = it; errorText = null },
                label = "Time Spent (min) *",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(0.9f)
            )
            ErpTextField(
                value = remark,
                onValueChange = { remark = it },
                label = "Handover Remark",
                modifier = Modifier.weight(1.2f)
            )
        }
        MaintenanceSparesEditor(
            spares = spares,
            onChange = { spares = it; errorText = null },
            allItems = allItems,
            onQuickAddSpareItem = { q -> quickSpareQuery = q },
            allStoreTxns = allStoreTxns,
            allPurchaseDocs = allPurchaseDocs,
            canWriteStore = canWriteStore,
            canWritePurchase = canWritePurchase,
            refDocNo = record.logNo
        )
    }

    quickSpareQuery?.let { q ->
        QuickAddMasterDialog(
            target = QuickAddTarget.SubItem("CONSUMABLE", q),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ ->
                spares = spares + MaintenanceSpareItem(
                    itemName = created,
                    qty = 1.0,
                    uom = "NOS",
                    source = if (canWritePurchase) "PURCHASE_INDENT" else "EXISTING"
                )
            },
            onDismiss = { quickSpareQuery = null }
        )
    }
}
