package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BomDefinitionRecord
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.GvplPurchaseCatalog
import com.example.data.IbrEngine
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.ProductionCatalog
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
import com.example.ui.icons.GvplIcons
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
    purchaseDocs: List<PurchaseDocRecord> = emptyList(),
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
    var errorText by remember { mutableStateOf<String?>(null) }
    val effectivePo = remember(fromPo, poNo, purchaseDocs) {
        fromPo ?: if (poNo.isNotBlank()) {
            purchaseDocs.firstOrNull { it.docType == "PO" && it.docNo.equals(poNo.trim(), true) }
        } else null
    }
    val effectivePoLines = remember(effectivePo) {
        effectivePo?.let { GvplPurchaseCatalog.parsePurchaseLineItems(it) }.orEmpty()
    }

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
        confirmEnabled = docNo.isNotBlank() && itemName.isNotBlank(),
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            if (q <= 0.0) {
                errorText = "Received Qty must be greater than 0."
                return@ErpFormDialog
            }
            if (editing == null && effectivePo != null) {
                val poErr = ErpValidation.validateGrnAgainstPo(
                    lines = listOf(itemName.trim() to q),
                    po = effectivePo,
                    poLines = effectivePoLines
                )
                if (poErr != null) {
                    errorText = poErr
                    return@ErpFormDialog
                }
            }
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
        StoreDialogErrorBanner(errorText)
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
            ErpTextField(poNo, { poNo = it; errorText = null }, "PO No.", modifier = Modifier.weight(1f))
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
            ErpTextField(qty, { qty = it; errorText = null }, "Received Qty *", modifier = Modifier.weight(1f))
            ErpTextField(price, { price = it }, "Unit Rate", modifier = Modifier.weight(1f))
        }
        if (effectivePo != null && editing == null) {
            val matchedLine = effectivePoLines.firstOrNull { it.itemName.trim().equals(itemName.trim(), true) }
            val pendCap = matchedLine?.let { (it.qty - it.receiveQty).coerceAtLeast(0.0) }
                ?: if (effectivePo.pendingQty > 0.0) effectivePo.pendingQty else (effectivePo.orderQty - effectivePo.receiveQty).coerceAtLeast(0.0)
            Text(
                text = "PO ${effectivePo.docNo} Pending Limit: ${ErpFormatters.qty(pendCap)} $uom",
                style = MaterialTheme.typography.labelSmall,
                color = LocalGvplTheme.current.accentPrimary
            )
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
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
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
    val initialBomLines = remember(forPrc, itemsList, bomDefinitions) {
        if (forPrc != null && mode == "RM_ISSUE") {
            ProductionCatalog.buildDefaultPrcMaterials(forPrc, itemsList, bomDefinitions)
        } else emptyList()
    }
    val initialPickedBom = remember(initialBomLines) {
        initialBomLines.firstOrNull { (it.requiredQty - it.issuedQty) > 0.001 } ?: initialBomLines.firstOrNull()
    }
    var docNo by remember { mutableStateOf(nextDocNo) }
    var txnDate by remember { mutableStateOf(today) }
    var prcNo by remember { mutableStateOf(forPrc?.prcNo ?: "") }
    var itemName by remember { mutableStateOf(initialPickedBom?.itemName ?: "") }
    var issuedTo by remember { mutableStateOf("") }
    var heatBatchNo by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("Raw Material Area") }
    var rack by remember { mutableStateOf("RM A-1") }
    var qty by remember {
        mutableStateOf(
            initialPickedBom?.let {
                (it.requiredQty - it.issuedQty).coerceAtLeast(1.0).toString()
            } ?: ""
        )
    }
    var returnable by remember { mutableStateOf(mode == "TOOL_ISSUE") }
    var remark by remember { mutableStateOf(if (forPrc != null) "Issued for ${forPrc.prcNo}" else "") }
    var qrBanner by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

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
        confirmEnabled = itemName.isNotBlank(),
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            if (q <= 0.0) {
                errorText = "Issue Qty must be greater than 0."
                return@ErpFormDialog
            }
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            if (matched != null) {
                val stkErr = ErpValidation.validateSingleQtyWithinCap(q, matched.stockQty, "Issue Qty", "Available Stock")
                if (stkErr != null) {
                    errorText = stkErr
                    return@ErpFormDialog
                }
            }
            if (batchRows.isNotEmpty() && heatBatchNo.isNotBlank()) {
                val matchedBatch = batchRows.firstOrNull {
                    it.heatBatchNo.equals(heatBatchNo.trim(), true) &&
                        (rack.isBlank() || it.rack.equals(rack.trim(), true))
                }
                if (matchedBatch != null) {
                    val batchErr = ErpValidation.validateSingleQtyWithinCap(q, matchedBatch.availableQty, "Issue Qty", "Batch Available Qty")
                    if (batchErr != null) {
                        errorText = batchErr
                        return@ErpFormDialog
                    }
                }
            }
            onSave(
                StoreTxnRecord(
                    txnType = mode,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    prcNo = prcNo.trim(),
                    itemName = itemName.trim(),
                    itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    location = location.trim().ifBlank { "Raw Material Area" },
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
        StoreDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Issue No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it }, "Date *", modifier = Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = { showQrScanner = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("issue_scan_qr_btn"),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, t.accentPrimary)
        ) {
            Icon(GvplIcons.QrScan, contentDescription = "Scan Material QR Label", tint = t.accentPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Scan Material / GRN / Rack QR", color = t.accentPrimary, style = MaterialTheme.typography.labelLarge)
        }
        if (qrBanner != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(qrBanner!!, style = MaterialTheme.typography.labelSmall, color = t.accentPrimary, modifier = Modifier.padding(8.dp))
            }
        }
        val selectedPrc = remember(prcNo, prcs) {
            if (mode == "RM_ISSUE" && prcNo.isNotBlank()) {
                prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), true) }
            } else null
        }
        val prcBomRows = remember(selectedPrc, itemsList, bomDefinitions) {
            selectedPrc?.let { ProductionCatalog.buildDefaultPrcMaterials(it, itemsList, bomDefinitions) } ?: emptyList()
        }
        if (mode == "RM_ISSUE") {
            ErpSearchableDropdownField(
                label = "PRC No. (Production Link)",
                selectedValue = prcNo,
                options = prcOptions,
                onSelect = { chosen ->
                    prcNo = chosen
                    prcs.firstOrNull { it.prcNo.equals(chosen, true) }?.let { rec ->
                        val mats = ProductionCatalog.buildDefaultPrcMaterials(rec, itemsList, bomDefinitions)
                        val firstPending = mats.firstOrNull { (it.requiredQty - it.issuedQty) > 0.001 } ?: mats.firstOrNull()
                        if (firstPending != null) {
                            itemName = firstPending.itemName
                            qty = (firstPending.requiredQty - firstPending.issuedQty).coerceAtLeast(1.0).toString()
                        }
                        if (remark.isBlank()) remark = "Issued for ${rec.prcNo}"
                    }
                },
                allowCustom = true,
                addNewLabel = "+ Create PRC in Production",
                onAddNew = { onNavigateToCreator("Material Issue", ErpDestination.PRODUCTION, "SOP_DESK") },
                testTag = "issue_prc_picker"
            )
            if (selectedPrc != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "PRC BOM Required Materials (${selectedPrc.productName}) — tap component to issue:",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.accentPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        if (prcBomRows.isEmpty()) {
                            Text(
                                "No BOM components linked on ${selectedPrc.prcNo}. Search raw material below.",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.warningInk
                            )
                        } else {
                            prcBomRows.forEach { bomLine ->
                                val pend = (bomLine.requiredQty - bomLine.issuedQty).coerceAtLeast(0.0)
                                val compStock = itemsList.firstOrNull { it.itemName.equals(bomLine.itemName, true) }?.stockQty ?: 0.0
                                val active = itemName.equals(bomLine.itemName, true)
                                Surface(
                                    onClick = {
                                        itemName = bomLine.itemName
                                        qty = (if (pend > 0.0) pend else bomLine.requiredQty).coerceAtLeast(1.0).toString()
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (active) t.accentContainer else t.cardSurface,
                                    border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bomLine.itemName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Req ${ErpFormatters.qty(bomLine.requiredQty)} • Iss ${ErpFormatters.qty(bomLine.issuedQty)} • Pend ${ErpFormatters.qty(pend)} ${bomLine.uom}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (pend > 0.0) t.warningInk else ForestGreen
                                            )
                                        }
                                        Text(
                                            "Stk ${ErpFormatters.qty(compStock)}",
                                            style = MonoCodeStyle,
                                            color = if (compStock < pend) MutedCrimson else ForestGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
                    Text("Location & Batch Stock Table (tap row to allocate):", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    batchRows.take(6).forEach { b ->
                        val isSelected = heatBatchNo.equals(b.heatBatchNo, true) && rack.equals(b.rack, true)
                        Surface(
                            onClick = {
                                heatBatchNo = b.heatBatchNo
                                rack = b.rack
                                location = b.location
                                if (qty.isBlank() && b.availableQty > 0.0) qty = b.availableQty.toString()
                            },
                            shape = RoundedCornerShape(4.dp),
                            color = if (isSelected) t.accentContainer else t.cardSurface,
                            border = BorderStroke(1.dp, if (isSelected) t.accentPrimary else t.border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${b.location} • ${b.rack} • ${b.heatBatchNo}", style = MonoCodeStyle, color = t.textPrimary, modifier = Modifier.weight(1f))
                                Text(
                                    "Avail: ${ErpFormatters.qty(b.availableQty)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (b.availableQty > 0.0) ForestGreen else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it; errorText = null }, "Issue Qty *", modifier = Modifier.weight(1f))
            ErpTextField(heatBatchNo, { heatBatchNo = it; errorText = null }, "Batch / Heat No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(location, { location = it }, "Store Area", modifier = Modifier.weight(1f))
            ErpTextField(rack, { rack = it }, "Rack / Bin", modifier = Modifier.weight(1f))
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

    if (showQrScanner) {
        QrScannerDialog(
            onCodeResolved = { raw ->
                showQrScanner = false
                val parsed = StoreCatalog.parseStoreQrPayload(raw)
                val matchedTxn = txns.firstOrNull {
                    (it.txnType == "GRN" || it.txnType == "OPENING_STOCK") && (
                        (parsed?.docNo?.isNotBlank() == true && it.docNo.equals(parsed.docNo, true)) ||
                            (parsed?.heatBatchNo?.isNotBlank() == true && it.heatBatchNo.equals(parsed.heatBatchNo, true))
                        )
                }
                val resolvedItem = matchedTxn?.itemName?.takeIf(String::isNotBlank)
                    ?: itemsList.firstOrNull {
                        (parsed?.itemName?.isNotBlank() == true && it.itemName.equals(parsed.itemName, true)) ||
                            it.itemCode.equals(raw.trim(), true) ||
                            it.itemName.equals(raw.trim(), true)
                    }?.itemName
                    ?: parsed?.itemName?.takeIf(String::isNotBlank)
                    ?: ""
                val resolvedBatch = matchedTxn?.heatBatchNo?.takeIf(String::isNotBlank) ?: parsed?.heatBatchNo.orEmpty()
                val resolvedRack = matchedTxn?.rack?.takeIf(String::isNotBlank) ?: parsed?.rack.orEmpty()
                val resolvedLoc = matchedTxn?.location?.takeIf(String::isNotBlank) ?: location
                if (resolvedItem.isNotBlank()) itemName = resolvedItem
                if (resolvedBatch.isNotBlank()) heatBatchNo = resolvedBatch
                if (resolvedRack.isNotBlank()) rack = resolvedRack
                if (resolvedLoc.isNotBlank()) location = resolvedLoc
                if (qty.isBlank() && (parsed?.qty ?: 0.0) > 0.0) qty = parsed!!.qty.toString()
                qrBanner = if (resolvedItem.isNotBlank()) {
                    "QR matched: $resolvedItem${if (resolvedBatch.isNotBlank()) " | Batch $resolvedBatch" else ""}${if (resolvedRack.isNotBlank()) " | Rack $resolvedRack" else ""}"
                } else {
                    "Scanned QR '$raw' — pick or confirm item below."
                }
            },
            onDismiss = { showQrScanner = false }
        )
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
    onConfirmReturn: (Double, String, String) -> Unit
) {
    val pending = (target.qty - target.returnQty).coerceAtLeast(0.0)
    var returnQty by remember { mutableStateOf(pending.toString()) }
    var returnedDate by remember { mutableStateOf(IbrEngine.todayIso()) }
    var remark by remember { mutableStateOf(target.remark) }

    ErpFormDialog(
        title = "${if (target.txnType == "OUT_CHALLAN") "Return Out Challan" else "Return Material"} — ${target.docNo}",
        confirmLabel = "Record Return",
        onDismiss = onDismiss,
        confirmEnabled = (returnQty.toDoubleOrNull() ?: 0.0) in 0.001..(pending + 0.001) && returnedDate.isNotBlank(),
        onConfirm = { onConfirmReturn(returnQty.toDoubleOrNull() ?: 0.0, remark, returnedDate) }
    ) {
        Text("${target.itemName} • Pending Return: ${ErpFormatters.qty(pending)}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(returnQty, { returnQty = it }, "Return Qty (Max ${ErpFormatters.qty(pending)}) *", modifier = Modifier.weight(1f))
            ErpTextField(returnedDate, { returnedDate = it }, "Return Date *", modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "Return Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun StoreInspectionDialog(
    target: StoreTxnRecord,
    txns: List<StoreTxnRecord> = emptyList(),
    @Suppress("UNUSED_PARAMETER") company: CompanyInfo = CompanyInfo(),
    isAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onComplete: (accepted: Double, rejected: Double, rack: String, remark: String, missed: Double, scrap: Double, transDate: String, location: String, andPrintTag: Boolean, adminOverride: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    val isLockedCompleted = target.status.equals("COMPLETED", ignoreCase = true)
    var pendingPrintTagConfirm by remember(target.id) { mutableStateOf<Boolean?>(null) }
    var transDate by remember { mutableStateOf(IbrEngine.todayIso()) }
    var okQty by remember { mutableStateOf(target.acceptedQty.takeIf { it > 0.0 }?.toString() ?: target.qty.toString()) }
    var missedQty by remember { mutableStateOf(target.missedQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var rejQty by remember { mutableStateOf(target.rejectedQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var scrapQty by remember { mutableStateOf(target.scrapQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var location by remember { mutableStateOf(target.location.ifBlank { "Raw Material Area" }) }
    var rack by remember { mutableStateOf(target.rack.ifBlank { "RM A-1" }) }
    var remark by remember { mutableStateOf(target.remark) }

    val locOptions = remember(txns) {
        val locs = txns.filter { it.txnType == "STORE_LOCATION" }
        if (locs.isEmpty()) {
            listOf(SearchableOption("RM A-1", "RM A-1 • Raw Material Area", "Main Store", "STORE"))
        } else {
            locs.map { loc ->
                val r = loc.rack.ifBlank { loc.docNo }
                SearchableOption(
                    value = r,
                    label = "$r • ${loc.location.ifBlank { loc.itemName }}",
                    sublabel = loc.itemName,
                    badge = if (loc.finalStore) "FINAL" else "STORE"
                )
            }
        }
    }

    val okVal = if (okQty.isBlank()) 0.0 else okQty.toDoubleOrNull() ?: -1.0
    val missVal = if (missedQty.isBlank()) 0.0 else missedQty.toDoubleOrNull() ?: -1.0
    val rejVal = if (rejQty.isBlank()) 0.0 else rejQty.toDoubleOrNull() ?: -1.0
    val scrapVal = if (scrapQty.isBlank()) 0.0 else scrapQty.toDoubleOrNull() ?: -1.0
    val breakdownCheck = if (target.qty > 0.0) {
        ErpValidation.validateBreakdownWithinLimit(
            parts = listOf("Accepted Qty" to okVal, "Missed Qty" to missVal, "Rejected Qty" to rejVal, "Scrap Qty" to scrapVal),
            maxQty = target.qty,
            docLabel = "Received Qty"
        )
    } else {
        val noNeg = okVal >= 0.0 && missVal >= 0.0 && rejVal >= 0.0 && scrapVal >= 0.0
        val sumPos = (okVal + missVal + rejVal + scrapVal) > 0.0
        com.example.data.QtyBreakdownCheck(
            valid = noNeg && sumPos,
            sum = StoreCatalog.round3(maxOf(0.0, okVal) + maxOf(0.0, missVal) + maxOf(0.0, rejVal) + maxOf(0.0, scrapVal)),
            remaining = 0.0,
            error = if (!noNeg) "Quantities cannot be negative." else if (!sumPos) "Enter at least one quantity greater than 0." else null
        )
    }
    val totalChecked = breakdownCheck.sum
    val isValid = breakdownCheck.valid

    ErpFormDialog(
        title = if (isLockedCompleted) "Admin Override Inspection — ${target.docNo}" else "Store Inspection — ${target.docNo}",
        confirmLabel = if (isLockedCompleted) "Override Inspection" else "Save Inspection",
        onDismiss = onDismiss,
        confirmEnabled = isValid && (!isLockedCompleted || isAdmin),
        onConfirm = {
            if (isLockedCompleted) {
                pendingPrintTagConfirm = false
            } else {
                onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, false, false)
            }
        }
    ) {
        if (!isValid) {
            StoreDialogErrorBanner(breakdownCheck.error)
        }
        if (isLockedCompleted) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (isAdmin) {
                        "Completed Record Locked: Saving will apply Admin Override (net accepted delta only) and log ADMIN_OVERRIDE."
                    } else {
                        "This Store Inspection is completed and locked. Only GVPL Admin can override."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = t.dangerInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        } else if (target.status.equals("PENDING", true) && target.acceptedQty <= 0.0) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "QC Quarantine Release: Accepted qty moves into usable Store balance and selected Location/Rack.",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.warningInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        Text("${target.itemName} • Batch: ${target.heatBatchNo.ifBlank { "-" }} • Received: ${ErpFormatters.qty(target.qty)} ${target.uom}", style = MaterialTheme.typography.bodySmall)
        ErpTextField(transDate, { transDate = it }, "Trans. Date *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(okQty, { okQty = it }, "Accepted (For Store) *", modifier = Modifier.weight(1f))
            ErpTextField(missedQty, { missedQty = it }, "Missed Qty", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(rejQty, { rejQty = it }, "Return / Rej Qty", modifier = Modifier.weight(1f))
            ErpTextField(scrapQty, { scrapQty = it }, "Scrap Qty", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricPill("Checked", ErpFormatters.qty(totalChecked), if (isValid) ForestGreen else MutedCrimson, Modifier.weight(1f))
            MetricPill("Received", ErpFormatters.qty(target.qty), GvplRoyalBlue, Modifier.weight(1f))
            MetricPill("Remaining", ErpFormatters.qty(breakdownCheck.remaining), t.textPrimary, Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Destination Rack / Location",
            selectedValue = rack,
            options = locOptions,
            onSelect = { chosenRack ->
                rack = chosenRack
                txns.firstOrNull { it.txnType == "STORE_LOCATION" && (it.rack.equals(chosenRack, true) || it.docNo.equals(chosenRack, true)) }?.let { loc ->
                    location = loc.location.ifBlank { loc.itemName }
                }
            },
            allowCustom = true,
            testTag = "insp_location_picker"
        )
        ErpTextField(location, { location = it }, "Store Area / Location Name")
        ErpTextField(remark, { remark = it }, "QC Inspection Notes", singleLine = false, minLines = 2)
        OutlinedButton(
            onClick = {
                if (isLockedCompleted) {
                    pendingPrintTagConfirm = true
                } else {
                    onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, true, false)
                }
            },
            enabled = isValid && (!isLockedCompleted || isAdmin),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("insp_save_and_print_tag_btn"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
            border = BorderStroke(1.dp, ForestGreen)
        ) {
            Icon(GvplIcons.QrScan, contentDescription = "Save and print QC Ok Tag", modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(8.dp))
            Text("Save & Print QC Ok Tag")
        }
    }
    pendingPrintTagConfirm?.let { printTag ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingPrintTagConfirm = null },
            title = { Text("Confirm Admin Override?") },
            text = {
                Text(
                    "Store inspection ${target.docNo} is already COMPLETED. " +
                        "Admin Override will adjust net Accepted Qty delta without duplicating prior stock movements and record ADMIN_OVERRIDE in the Audit Trail."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPrintTagConfirm = null
                        onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, printTag, true)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk)
                ) {
                    Text("Confirm Override")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingPrintTagConfirm = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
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
    txns: List<StoreTxnRecord> = emptyList(),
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
    var itemName by remember { mutableStateOf("") }
    var partyName by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("Main Store") }
    var rack by remember { mutableStateOf("RM A-1") }
    var heatBatchNo by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var returnable by remember { mutableStateOf(txnType == "OUT_CHALLAN") }
    var remark by remember { mutableStateOf("") }
    var qrBanner by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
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
    val batchRows = remember(itemName, txns, txnType) {
        if (txnType == "OUT_CHALLAN" || txnType == "MANUAL_REJECTION") {
            StoreCatalog.computeBatchStockForItem(itemName, txns)
        } else emptyList()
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
            val resolvedStatus = when {
                txnType == "OUT_CHALLAN" && returnable -> "PENDING_RETURN"
                txnType == "OUT_CHALLAN" -> "ISSUED"
                else -> "COMPLETED"
            }
            onSave(
                StoreTxnRecord(
                    txnType = txnType,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    partyName = partyName.trim(),
                    itemName = itemName.trim(),
                    itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    location = location.trim().ifBlank { "Main Store" },
                    rack = rack.trim(),
                    heatBatchNo = heatBatchNo.trim(),
                    qty = q,
                    rejectedQty = if (txnType == "MANUAL_REJECTION") q else 0.0,
                    returnable = returnable,
                    status = resolvedStatus,
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Doc No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it }, "Date *", modifier = Modifier.weight(1f))
        }
        if (txnType == "OUT_CHALLAN" || txnType == "MANUAL_REJECTION") {
            OutlinedButton(
                onClick = { showQrScanner = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("simple_scan_qr_btn"),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.accentPrimary)
            ) {
                Icon(GvplIcons.QrScan, contentDescription = "Scan Material QR Label", tint = t.accentPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Scan Material / GRN QR", color = t.accentPrimary, style = MaterialTheme.typography.labelLarge)
            }
            if (qrBanner != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.accentContainer,
                    border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(qrBanner!!, style = MaterialTheme.typography.labelSmall, color = t.accentPrimary, modifier = Modifier.padding(8.dp))
                }
            }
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
        if (batchRows.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Location & Batch Stock Table (tap row to pick batch):", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    batchRows.take(6).forEach { b ->
                        val isSelected = heatBatchNo.equals(b.heatBatchNo, true) && rack.equals(b.rack, true)
                        Surface(
                            onClick = {
                                heatBatchNo = b.heatBatchNo
                                rack = b.rack
                                location = b.location
                                if (qty.isBlank()) qty = b.availableQty.toString()
                            },
                            shape = RoundedCornerShape(4.dp),
                            color = if (isSelected) t.accentContainer else t.cardSurface,
                            border = BorderStroke(1.dp, if (isSelected) t.accentPrimary else t.border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${b.location} • ${b.rack} • ${b.heatBatchNo}", style = MonoCodeStyle, color = t.textPrimary, modifier = Modifier.weight(1f))
                                Text("Avail: ${ErpFormatters.qty(b.availableQty)}", style = MaterialTheme.typography.labelSmall, color = ForestGreen)
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Quantity *", modifier = Modifier.weight(1f))
            ErpTextField(heatBatchNo, { heatBatchNo = it }, "Batch / Heat No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(location, { location = it }, "Store Area", modifier = Modifier.weight(1f))
            ErpTextField(rack, { rack = it }, "Store Rack", modifier = Modifier.weight(1f))
        }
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

    if (showQrScanner) {
        QrScannerDialog(
            onCodeResolved = { raw ->
                showQrScanner = false
                val parsed = StoreCatalog.parseStoreQrPayload(raw)
                val matchedTxn = txns.firstOrNull {
                    (it.txnType == "GRN" || it.txnType == "OPENING_STOCK") && (
                        (parsed?.docNo?.isNotBlank() == true && it.docNo.equals(parsed.docNo, true)) ||
                            (parsed?.heatBatchNo?.isNotBlank() == true && it.heatBatchNo.equals(parsed.heatBatchNo, true))
                        )
                }
                val resolvedItem = matchedTxn?.itemName?.takeIf(String::isNotBlank)
                    ?: itemsList.firstOrNull {
                        (parsed?.itemName?.isNotBlank() == true && it.itemName.equals(parsed.itemName, true)) ||
                            it.itemCode.equals(raw.trim(), true) ||
                            it.itemName.equals(raw.trim(), true)
                    }?.itemName
                    ?: parsed?.itemName?.takeIf(String::isNotBlank)
                    ?: ""
                val resolvedBatch = matchedTxn?.heatBatchNo?.takeIf(String::isNotBlank) ?: parsed?.heatBatchNo.orEmpty()
                val resolvedRack = matchedTxn?.rack?.takeIf(String::isNotBlank) ?: parsed?.rack.orEmpty()
                val resolvedLoc = matchedTxn?.location?.takeIf(String::isNotBlank) ?: location
                if (resolvedItem.isNotBlank()) itemName = resolvedItem
                if (resolvedBatch.isNotBlank()) heatBatchNo = resolvedBatch
                if (resolvedRack.isNotBlank()) rack = resolvedRack
                if (resolvedLoc.isNotBlank()) location = resolvedLoc
                if (qty.isBlank() && (parsed?.qty ?: 0.0) > 0.0) qty = parsed!!.qty.toString()
                qrBanner = if (resolvedItem.isNotBlank()) {
                    "QR matched: $resolvedItem${if (resolvedBatch.isNotBlank()) " | Batch $resolvedBatch" else ""}${if (resolvedRack.isNotBlank()) " | Rack $resolvedRack" else ""}"
                } else {
                    "Scanned QR '$raw' — pick or confirm item below."
                }
            },
            onDismiss = { showQrScanner = false }
        )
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

@Composable
private fun StoreDialogErrorBanner(message: String?) {
    if (message.isNullOrBlank()) return
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MutedCrimson.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MutedCrimson.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("store_dialog_error_banner")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MutedCrimson,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

