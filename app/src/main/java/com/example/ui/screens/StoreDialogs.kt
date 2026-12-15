package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.GvplPurchaseCatalog
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.StoreCatalog
import com.example.data.StoreLineItem
import com.example.data.StoreTxnRecord
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson

@Composable
fun StoreLocationDialog(
    initial: StoreTxnRecord?,
    nextDocNo: String,
    today: String,
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    var storeName by remember { mutableStateOf(initial?.itemName ?: "Main Store") }
    var area by remember { mutableStateOf(initial?.location ?: "General Store") }
    var rack by remember { mutableStateOf(initial?.rack ?: "") }
    var finalStore by remember { mutableStateOf(initial?.finalStore ?: false) }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }

    ErpFormDialog(
        title = if (initial == null) "Add Store Location" else "Edit Store Location",
        confirmLabel = "Save Location",
        onDismiss = onDismiss,
        confirmEnabled = storeName.isNotBlank() && rack.isNotBlank(),
        onConfirm = {
            onSave(
                (initial ?: StoreTxnRecord(txnType = "STORE_LOCATION", docNo = nextDocNo, txnDate = today)).copy(
                    txnType = "STORE_LOCATION",
                    itemName = storeName.trim(),
                    itemCategory = area.trim(),
                    location = area.trim().ifBlank { storeName.trim() },
                    rack = rack.trim(),
                    finalStore = finalStore,
                    status = "ACTIVE",
                    remark = remark.trim()
                )
            )
        }
    ) {
        ErpTextField(storeName, { storeName = it }, "Store Name *")
        ErpDropdownField(
            label = "Store Area",
            selectedValue = area,
            options = listOf("General Store", "Raw Material Area", "Final Store", "Tooling Store", "Packing Area"),
            onSelect = { area = it }
        )
        ErpTextField(rack, { rack = it }, "Rack / Bin Code * (e.g. RM A-1)")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Final Dispatch Store", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = finalStore, onCheckedChange = { finalStore = it })
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun StoreGrnDialog(
    editing: StoreTxnRecord?,
    fromPo: PurchaseDocRecord?,
    nextDocNo: String,
    today: String,
    parties: List<PartyRecord>,
    itemsList: List<ItemRecord>,
    locations: List<StoreTxnRecord>,
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    val poLines = remember(fromPo) { fromPo?.let { GvplPurchaseCatalog.parsePurchaseLineItems(it) }.orEmpty() }
    val firstPoLine = poLines.firstOrNull { (it.qty - it.receiveQty) > 0.0 } ?: poLines.firstOrNull()

    var docNo by remember { mutableStateOf(editing?.docNo ?: nextDocNo) }
    var txnDate by remember { mutableStateOf(editing?.txnDate?.ifBlank { today } ?: today) }
    var grnType by remember { mutableStateOf(editing?.grnType?.ifBlank { "Purchase" } ?: "Purchase") }
    var partyName by remember { mutableStateOf(editing?.partyName ?: fromPo?.partyName ?: "") }
    var poNo by remember { mutableStateOf(editing?.poNo ?: fromPo?.docNo ?: "") }
    var challanInvNo by remember { mutableStateOf(editing?.challanInvNo ?: "") }
    var challanInvDate by remember { mutableStateOf(editing?.challanInvDate?.ifBlank { today } ?: today) }
    var itemName by remember { mutableStateOf(editing?.itemName ?: firstPoLine?.itemName ?: "") }
    var uom by remember { mutableStateOf(editing?.uom?.ifBlank { "NOS" } ?: firstPoLine?.uom ?: "NOS") }
    var heatBatchNo by remember { mutableStateOf(editing?.heatBatchNo ?: "") }
    var rack by remember { mutableStateOf(editing?.rack?.ifBlank { "RM A-1" } ?: "RM A-1") }
    var qty by remember {
        mutableStateOf(
            when {
                editing != null -> editing.qty.toString()
                firstPoLine != null -> (firstPoLine.qty - firstPoLine.receiveQty).coerceAtLeast(0.0).toString()
                else -> ""
            }
        )
    }
    var price by remember { mutableStateOf((editing?.price ?: firstPoLine?.rate ?: 0.0).let { if (it == 0.0) "" else it.toString() }) }
    var remark by remember { mutableStateOf(editing?.remark ?: fromPo?.remark ?: "") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode} • ${it.itemType.replace('_', ' ')}",
                badge = "${ErpFormatters.qty(it.stockQty)} ${it.uom}"
            )
        }
    }
    val partyOptions = remember(parties) {
        parties.sortedBy { it.companyName }.map {
            SearchableOption(value = it.companyName, label = it.companyName, sublabel = "${it.partyType} • ${it.city}")
        }
    }
    val rackSearchOptions = remember(locations) {
        val base = locations.mapNotNull { it.rack.takeIf(String::isNotBlank) }.distinct()
        val list = if (base.isEmpty()) listOf("RM A-1", "MS-A1", "TC-01") else base
        list.map { r ->
            val loc = locations.firstOrNull { it.rack.equals(r, true) }
            SearchableOption(
                value = r,
                label = r,
                sublabel = loc?.let { "${it.itemName} • ${it.location}" } ?: "Default Store Rack",
                badge = if (loc?.finalStore == true) "FINAL" else "STORE"
            )
        }
    }

    ErpFormDialog(
        title = when {
            editing != null -> "Edit GRN — ${editing.docNo}"
            fromPo != null -> "Create GRN from ${fromPo.docNo}"
            else -> "Add Gate Inward (GRN)"
        },
        confirmLabel = "Save GRN",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val r = price.toDoubleOrNull() ?: 0.0
            val matchedItem = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            val ln = StoreLineItem(
                id = "ln_1",
                itemName = itemName.trim(),
                itemCategory = matchedItem?.itemType ?: "RAW_MATERIAL",
                uom = uom.ifBlank { "NOS" },
                poNo = poNo.trim(),
                location = "Raw Material Area",
                rack = rack.trim(),
                heatBatchNo = heatBatchNo.trim(),
                qty = q,
                price = r,
                remark = remark.trim()
            )
            onSave(
                (editing ?: StoreTxnRecord(txnType = "GRN")).copy(
                    txnType = "GRN",
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    grnType = grnType,
                    partyName = partyName.trim(),
                    poNo = poNo.trim(),
                    challanInvNo = challanInvNo.trim(),
                    challanInvDate = challanInvDate.trim(),
                    itemName = itemName.trim(),
                    itemCategory = matchedItem?.itemType ?: "RAW_MATERIAL",
                    uom = uom.ifBlank { "NOS" },
                    location = "Raw Material Area",
                    rack = rack.trim(),
                    heatBatchNo = heatBatchNo.trim(),
                    qty = q,
                    acceptedQty = editing?.acceptedQty ?: 0.0,
                    rejectedQty = editing?.rejectedQty ?: 0.0,
                    price = r,
                    lineItemsText = StoreCatalog.serializeStoreLineItems(listOf(ln)),
                    status = editing?.status ?: "PENDING",
                    remark = remark.trim()
                )
            )
        }
    ) {
        if (editing == null) {
            val tGrn = LocalGvplTheme.current
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = tGrn.warningBg,
                border = BorderStroke(1.dp, tGrn.warningInk.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Strict QC Quarantine: Incoming stock is held in Inward QC (Pending QC) until inspected and approved, then automatically released to usable Store stock.",
                    style = MaterialTheme.typography.labelSmall,
                    color = tGrn.warningInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "GI / GRN No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it }, "GI Date *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("GRN Type", grnType, StoreCatalog.GRN_TYPES, { grnType = it }, modifier = Modifier.weight(1f))
            ErpTextField(poNo, { poNo = it }, "PO No.", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Search Supplier / Party",
            selectedValue = partyName,
            options = partyOptions,
            onSelect = { partyName = it },
            allowCustom = true,
            addNewLabel = "+ Add Supplier Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("SUPPLIER", q) },
            testTag = "grn_party_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(challanInvNo, { challanInvNo = it }, "Challan / Inv No.", modifier = Modifier.weight(1f))
            ErpTextField(challanInvDate, { challanInvDate = it }, "Challan Date", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Search Item from Item Master *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = { chosen ->
                itemName = chosen
                itemsList.firstOrNull { it.itemName.equals(chosen, true) }?.let { rec ->
                    if (rec.uom.isNotBlank()) uom = rec.uom
                    if (rec.price > 0.0 && price.isBlank()) price = rec.price.toString()
                }
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q) },
            testTag = "grn_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Received Qty *", modifier = Modifier.weight(1f))
            ErpTextField(price, { price = it }, "Unit Rate", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(heatBatchNo, { heatBatchNo = it }, "Batch / Heat No.", modifier = Modifier.weight(1f))
            ErpSearchableDropdownField(
                label = "Rack / Location",
                selectedValue = rack,
                options = rackSearchOptions,
                onSelect = { rack = it },
                allowCustom = true,
                addNewLabel = "+ Add Store Location",
                onAddNew = { onNavigateToCreator("GRN", ErpDestination.STORE, "STORE_LOCATION") },
                modifier = Modifier.weight(1f),
                testTag = "grn_rack_picker"
            )
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.SubItem -> itemName = created
                    is QuickAddTarget.Customer -> partyName = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun StoreIssueDialog(
    mode: String, // RM_ISSUE or TOOL_ISSUE
    forPrc: PrcRecord?,
    nextDocNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    employees: List<EmployeeRecord>,
    txns: List<StoreTxnRecord>,
    prcs: List<PrcRecord> = emptyList(),
    parties: List<PartyRecord> = emptyList(),
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var docNo by remember { mutableStateOf(nextDocNo) }
    var txnDate by remember { mutableStateOf(today) }
    var prcNo by remember { mutableStateOf(forPrc?.prcNo ?: "") }
    var itemName by remember { mutableStateOf(forPrc?.productName ?: "") }
    var issuedTo by remember { mutableStateOf("") }
    var heatBatchNo by remember { mutableStateOf("") }
    var rack by remember { mutableStateOf("RM A-1") }
    var qty by remember { mutableStateOf(forPrc?.qty?.takeIf { it > 0 }?.toString() ?: "") }
    var returnable by remember { mutableStateOf(mode == "TOOL_ISSUE") }
    var remark by remember { mutableStateOf("") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode} • ${it.itemType.replace('_', ' ')}",
                badge = "Stock ${ErpFormatters.qty(it.stockQty)} ${it.uom}"
            )
        }
    }
    val empOptions = remember(employees) {
        employees.sortedBy { it.name }.map {
            SearchableOption(value = it.name, label = it.name, sublabel = "${it.department} • ${it.designation}")
        }
    }
    val prcOptions = remember(prcs) {
        prcs.sortedByDescending { it.prcNo }.map { p ->
            SearchableOption(
                value = p.prcNo,
                label = "${p.prcNo} • ${p.productName}",
                sublabel = "${p.customerName} • ${p.currentStage}",
                badge = "${ErpFormatters.qty(p.qty)} NOS"
            )
        }
    }
    val batchRows = remember(itemName, txns) { StoreCatalog.computeBatchStockForItem(itemName, txns) }

    ErpFormDialog(
        title = if (mode == "TOOL_ISSUE") "Issue Tool / Consumable" else "Issue RM / Semi-Finish",
        confirmLabel = "Confirm Issue",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            onSave(
                StoreTxnRecord(
                    txnType = mode,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    prcNo = prcNo.trim(),
                    itemName = itemName.trim(),
                    itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    location = "Raw Material Area",
                    rack = rack.trim(),
                    heatBatchNo = heatBatchNo.trim(),
                    qty = q,
                    returnable = returnable,
                    issuedTo = issuedTo.trim(),
                    status = if (returnable) "PENDING_RETURN" else "ISSUED",
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Issue No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it }, "Date *", modifier = Modifier.weight(1f))
        }
        if (mode == "RM_ISSUE") {
            ErpSearchableDropdownField(
                label = "PRC No. (Production Link)",
                selectedValue = prcNo,
                options = prcOptions,
                onSelect = { chosen ->
                    prcNo = chosen
                    prcs.firstOrNull { it.prcNo.equals(chosen, true) }?.let { rec ->
                        if (itemName.isBlank() && rec.productName.isNotBlank()) itemName = rec.productName
                        if (qty.isBlank() && rec.qty > 0.0) qty = rec.qty.toString()
                    }
                },
                allowCustom = true,
                addNewLabel = "+ Create PRC in Production",
                onAddNew = { onNavigateToCreator("Material Issue", ErpDestination.PRODUCTION, "SOP_DESK") },
                testTag = "issue_prc_picker"
            )
        }
        ErpSearchableDropdownField(
            label = "Search Item to Issue *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = { itemName = it },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q ->
                quickTarget = QuickAddTarget.SubItem(if (mode == "TOOL_ISSUE") "CONSUMABLE" else "RAW_MATERIAL", q)
            },
            testTag = "issue_item_picker"
        )
        if (batchRows.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Available Batch Stock (tap batch to auto-fill):", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    batchRows.take(4).forEach { b ->
                        Surface(
                            onClick = {
                                heatBatchNo = b.heatBatchNo
                                rack = b.rack
                            },
                            shape = RoundedCornerShape(4.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${b.rack} • Batch ${b.heatBatchNo}", style = MonoCodeStyle, color = t.textPrimary)
                                Text("Avail: ${ErpFormatters.qty(b.availableQty)}", style = MaterialTheme.typography.labelSmall, color = ForestGreen)
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Issue Qty *", modifier = Modifier.weight(1f))
            ErpTextField(heatBatchNo, { heatBatchNo = it }, "Batch / Heat No.", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Issued To (Employee / Operator)",
            selectedValue = issuedTo,
            options = empOptions,
            onSelect = { issuedTo = it },
            allowCustom = true,
            addNewLabel = "+ Add Employee / Operator",
            onAddNew = { onNavigateToCreator("Material Issue", ErpDestination.USER_MASTER, "USER_MASTER") },
            testTag = "issue_emp_picker"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Returnable (track Pending Return)", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = returnable, onCheckedChange = { returnable = it })
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ -> itemName = created },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun StoreReturnDialog(
    target: StoreTxnRecord,
    onDismiss: () -> Unit,
    onConfirmReturn: (Double, String) -> Unit
) {
    val pending = (target.qty - target.returnQty).coerceAtLeast(0.0)
    var returnQty by remember { mutableStateOf(pending.toString()) }
    var remark by remember { mutableStateOf(target.remark) }

    ErpFormDialog(
        title = "Return Material — ${target.docNo}",
        confirmLabel = "Record Return",
        onDismiss = onDismiss,
        confirmEnabled = (returnQty.toDoubleOrNull() ?: 0.0) in 0.001..(pending + 0.001),
        onConfirm = { onConfirmReturn(returnQty.toDoubleOrNull() ?: 0.0, remark) }
    ) {
        Text("${target.itemName} • Pending Return: ${ErpFormatters.qty(pending)}", style = MaterialTheme.typography.bodySmall)
        ErpTextField(returnQty, { returnQty = it }, "Return Qty (Max ${ErpFormatters.qty(pending)}) *")
        ErpTextField(remark, { remark = it }, "Return Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun StoreInspectionDialog(
    target: StoreTxnRecord,
    onDismiss: () -> Unit,
    onComplete: (Double, Double, String, String) -> Unit
) {
    var okQty by remember { mutableStateOf(target.qty.toString()) }
    var rejQty by remember { mutableStateOf("0") }
    var rack by remember { mutableStateOf(target.rack.ifBlank { "RM A-1" }) }
    var remark by remember { mutableStateOf(target.remark) }

    ErpFormDialog(
        title = "Store Inspection — ${target.docNo}",
        confirmLabel = "Complete Inspection",
        onDismiss = onDismiss,
        confirmEnabled = ((okQty.toDoubleOrNull() ?: 0.0) + (rejQty.toDoubleOrNull() ?: 0.0)) > 0.0,
        onConfirm = {
            onComplete(okQty.toDoubleOrNull() ?: 0.0, rejQty.toDoubleOrNull() ?: 0.0, rack, remark)
        }
    ) {
        Text("${target.itemName} • Batch: ${target.heatBatchNo.ifBlank { "-" }} • Received: ${ErpFormatters.qty(target.qty)}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(okQty, { okQty = it }, "Accepted (OK) Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejQty, { rejQty = it }, "Rejected Qty", modifier = Modifier.weight(1f))
        }
        ErpTextField(rack, { rack = it }, "Put-away Rack / Location")
        ErpTextField(remark, { remark = it }, "QC Inspection Notes", singleLine = false, minLines = 2)
    }
}

@Composable
fun StorePurchaseRequestDialog(
    nextIndentNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    parties: List<PartyRecord> = emptyList(),
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSaveIndent: (PurchaseDocRecord) -> Unit
) {
    var docNo by remember { mutableStateOf(nextIndentNo) }
    var itemName by remember { mutableStateOf("") }
    var uom by remember { mutableStateOf("NOS") }
    var qty by remember { mutableStateOf("10") }
    var reqDate by remember { mutableStateOf(today) }
    var remark by remember { mutableStateOf("") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode} • ${it.itemType.replace('_', ' ')}",
                badge = "Stock ${ErpFormatters.qty(it.stockQty)} ${it.uom}"
            )
        }
    }

    ErpFormDialog(
        title = "Add Store Purchase Request",
        confirmLabel = "Send to Purchase",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            val ln = PurchaseLineItem(
                id = "ln_1",
                itemType = "Raw Material",
                itemName = itemName.trim(),
                hsnCode = matched?.hsnCode.orEmpty(),
                materialGrade = matched?.materialGrade.orEmpty(),
                uom = uom.ifBlank { "NOS" },
                qty = q,
                rate = matched?.price ?: 0.0,
                gstPercent = matched?.gstPercent?.takeIf { it > 0.0 } ?: 18.0,
                deliveryDate = reqDate.trim(),
                remark = remark.trim()
            )
            onSaveIndent(
                PurchaseDocRecord(
                    docType = "INDENT",
                    docNo = docNo.trim(),
                    docDate = today,
                    deliveryDate = reqDate.trim(),
                    partyName = "STORE REQUISITION",
                    itemName = itemName.trim(),
                    uom = uom.ifBlank { "NOS" },
                    orderQty = q,
                    pendingQty = q,
                    status = "PENDING",
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(ln)),
                    remark = remark.trim()
                )
            )
        }
    ) {
        ErpTextField(docNo, { docNo = it }, "Request / Indent No. *")
        ErpSearchableDropdownField(
            label = "Search Item to Purchase *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = { chosen ->
                itemName = chosen
                itemsList.firstOrNull { it.itemName.equals(chosen, true) }?.uom?.takeIf(String::isNotBlank)?.let { uom = it }
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q) },
            testTag = "pr_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Required Qty *", modifier = Modifier.weight(1f))
            ErpDropdownField("UOM", uom, GvplPurchaseCatalog.PURCHASE_UOM_OPTIONS, { uom = it }, modifier = Modifier.weight(0.9f))
        }
        ErpTextField(reqDate, { reqDate = it }, "Required By Date")
        ErpTextField(remark, { remark = it }, "Store Remark", singleLine = false, minLines = 2)
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ -> itemName = created },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun StoreVerifyDialog(
    item: ItemRecord,
    nextDocNo: String,
    today: String,
    onDismiss: () -> Unit,
    onConfirm: (StoreTxnRecord) -> Unit
) {
    var physicalQty by remember { mutableStateOf(item.stockQty.toString()) }
    var rack by remember { mutableStateOf("RM A-1") }
    var remark by remember { mutableStateOf("") }
    val variance = StoreCatalog.round3((physicalQty.toDoubleOrNull() ?: 0.0) - item.stockQty)

    ErpFormDialog(
        title = "Verify Stock — ${item.itemCode}",
        confirmLabel = "Apply Verification",
        onDismiss = onDismiss,
        confirmEnabled = physicalQty.toDoubleOrNull() != null,
        onConfirm = {
            onConfirm(
                StoreTxnRecord(
                    txnType = "STOCK_VERIFICATION",
                    docNo = nextDocNo,
                    txnDate = today,
                    itemName = item.itemName,
                    itemCategory = item.itemType,
                    uom = item.uom.ifBlank { "NOS" },
                    location = "Main Store",
                    rack = rack.trim(),
                    qty = physicalQty.toDoubleOrNull() ?: 0.0,
                    stockBefore = item.stockQty,
                    status = "VERIFIED",
                    remark = remark.trim().ifBlank { "Physical count variance: $variance" }
                )
            )
        }
    ) {
        Text(item.itemName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        Text("System Stock: ${ErpFormatters.qty(item.stockQty)} ${item.uom} • Variance: ${if (variance >= 0) "+" else ""}$variance", style = MaterialTheme.typography.bodySmall)
        ErpTextField(physicalQty, { physicalQty = it }, "Physical Count Qty *")
        ErpTextField(rack, { rack = it }, "Rack / Bin")
        ErpTextField(remark, { remark = it }, "Verification Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun StoreSimpleEntryDialog(
    txnType: String, // MANUAL_REJECTION, OPENING_STOCK, OUT_CHALLAN
    nextDocNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    parties: List<PartyRecord>,
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    var docNo by remember { mutableStateOf(nextDocNo) }
    var txnDate by remember { mutableStateOf(today) }
    var itemName by remember { mutableStateOf("") }
    var partyName by remember { mutableStateOf("") }
    var rack by remember { mutableStateOf("RM A-1") }
    var heatBatchNo by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var returnable by remember { mutableStateOf(txnType == "OUT_CHALLAN") }
    var remark by remember { mutableStateOf("") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode} • ${it.itemType.replace('_', ' ')}",
                badge = "${ErpFormatters.qty(it.stockQty)} ${it.uom}"
            )
        }
    }
    val partyOptions = remember(parties) {
        parties.sortedBy { it.companyName }.map { SearchableOption(it.companyName, it.companyName, it.partyType) }
    }

    ErpFormDialog(
        title = when (txnType) {
            "MANUAL_REJECTION" -> "Add Manual Rejection"
            "OPENING_STOCK" -> "Add Opening Stock"
            else -> "Add Out Challan"
        },
        confirmLabel = "Save Entry",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            onSave(
                StoreTxnRecord(
                    txnType = txnType,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    partyName = partyName.trim(),
                    itemName = itemName.trim(),
                    itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    location = "Main Store",
                    rack = rack.trim(),
                    heatBatchNo = heatBatchNo.trim(),
                    qty = q,
                    rejectedQty = if (txnType == "MANUAL_REJECTION") q else 0.0,
                    returnable = returnable,
                    status = "COMPLETED",
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Doc No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it }, "Date *", modifier = Modifier.weight(1f))
        }
        if (txnType == "OUT_CHALLAN") {
            ErpSearchableDropdownField(
                label = "Search Party / Vendor",
                selectedValue = partyName,
                options = partyOptions,
                onSelect = { partyName = it },
                allowCustom = true,
                addNewLabel = "+ Add Party / Vendor Inline",
                onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("VENDOR", q) },
                testTag = "oc_party_picker"
            )
        }
        ErpSearchableDropdownField(
            label = "Search Item from Master *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = { itemName = it },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q) },
            testTag = "simple_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Quantity *", modifier = Modifier.weight(1f))
            ErpTextField(heatBatchNo, { heatBatchNo = it }, "Batch / Heat No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(rack, { rack = it }, "Store Rack / Location")
        if (txnType == "OUT_CHALLAN") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Returnable Out Challan", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = returnable, onCheckedChange = { returnable = it })
            }
        }
        ErpTextField(remark, { remark = it }, "Reason / Remark", singleLine = false, minLines = 2)
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.SubItem -> itemName = created
                    is QuickAddTarget.Customer -> partyName = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun ItemHistoryDialog(
    item: ItemRecord,
    txns: List<StoreTxnRecord>,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val ledger = remember(item.itemName, txns) { StoreCatalog.computeItemHistoryLedger(item.itemName, txns) }

    ErpFormDialog(
        title = "Item History — ${item.itemCode}",
        confirmLabel = "Done",
        onDismiss = onDismiss,
        onConfirm = onDismiss
    ) {
        Text(item.itemName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Opening", ErpFormatters.qty(ledger.openingStock), GvplRoyalBlue, Modifier.weight(1f))
            MetricPill("Inward", "+${ErpFormatters.qty(ledger.totalInward)}", ForestGreen, Modifier.weight(1f))
            MetricPill("Closing", ErpFormatters.qty(ledger.closingStock), t.textPrimary, Modifier.weight(1f))
        }
        HorizontalDivider(color = t.border)
        if (ledger.rows.isEmpty()) {
            Text("No store movements recorded yet for this item.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
        } else {
            ledger.rows.take(25).forEach { r ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${r.transTypeLabel} • ${r.docNo}", style = MonoCodeStyle, color = GvplRoyalBlue)
                            Text(r.txnDate, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${r.location} / ${r.heatBatchNo}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            val deltaLabel = if (r.inward > 0) "+${ErpFormatters.qty(r.inward)}" else "-${ErpFormatters.qty(r.outward)}"
                            val tone = if (r.inward > 0) BadgeTone.SUCCESS else BadgeTone.DANGER
                            StatusBadge(label = "$deltaLabel → Bal ${ErpFormatters.qty(r.balance)}", tone = tone)
                        }
                    }
                }
            }
        }
    }
}
