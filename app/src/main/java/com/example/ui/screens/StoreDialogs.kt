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
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ApprovalStateValues
import com.example.data.BomDefinitionRecord
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.StoreWarehouseMeta
import com.example.data.WarehouseBucket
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
import com.example.data.StoreStockCheckLine
import com.example.data.StoreTxnRecord
import com.example.data.StoreValidation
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
    txns: List<StoreTxnRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    var docNo by remember { mutableStateOf(initial?.docNo ?: nextDocNo) }
    var storeName by remember { mutableStateOf(initial?.itemName ?: "Main Store") }
    var area by remember { mutableStateOf(initial?.location ?: "General Store") }
    var rack by remember { mutableStateOf(initial?.rack ?: "") }
    var finalStore by remember { mutableStateOf(initial?.finalStore ?: false) }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (initial == null) "Add Store Location" else "Edit Store Location",
        confirmLabel = "Save Location",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && storeName.isNotBlank() && rack.isNotBlank(),
        onConfirm = {
            val err = StoreValidation.validateStoreLocationInput(
                docNo = docNo,
                areaName = area.ifBlank { storeName },
                rack = rack,
                existingTxns = txns,
                excludeId = initial?.id.orEmpty()
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            onSave(
                (initial ?: StoreTxnRecord(txnType = "STORE_LOCATION", docNo = docNo.trim(), txnDate = today)).copy(
                    txnType = "STORE_LOCATION",
                    docNo = docNo.trim(),
                    txnDate = initial?.txnDate?.ifBlank { today } ?: today,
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
        StoreDialogErrorBanner(errorText)
        ErpTextField(docNo, { docNo = it; errorText = null }, "Location Code (Doc No.) *")
        ErpTextField(storeName, { storeName = it; errorText = null }, "Store Name *")
        ErpDropdownField(
            label = "Store Area",
            selectedValue = area,
            options = listOf("General Store", "Raw Material Area", "Final Store", "Tooling Store", "Packing Area"),
            onSelect = { area = it; errorText = null }
        )
        ErpTextField(rack, { rack = it; errorText = null }, "Rack / Bin Code * (e.g. RM A-1)")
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

private data class GrnDraftLine(
    val id: String,
    val itemName: String = "",
    val uom: String = "NOS",
    val qtyText: String = "",
    val rateText: String = "",
    val heatBatchNo: String = "",
    val rack: String = "RM A-1"
)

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
    txns: List<StoreTxnRecord> = emptyList(),
    configMasters: List<ConfigMasterRecord> = emptyList(),
    fy: String = "26-27",
    autoGenDocNumbers: Boolean = true,
    strictMakerChecker: Boolean = false,
    operatorMode: String = "APPROVER",
    actorName: String = "Storekeeper",
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    val existingWhMeta = remember(editing) {
        editing?.let { EnterpriseUpgradeEngine.parseStoreWarehouseMeta(it) } ?: StoreWarehouseMeta()
    }
    val initialDraftLines = remember(editing, fromPo, autoGenDocNumbers) {
        when {
            editing != null -> {
                val parsed = StoreCatalog.parseStoreLineItems(editing)
                if (parsed.isNotEmpty()) {
                    parsed.mapIndexed { idx, ln ->
                        GrnDraftLine(
                            id = ln.id.ifBlank { "ln_${idx + 1}" },
                            itemName = ln.itemName,
                            uom = ln.uom.ifBlank { "NOS" },
                            qtyText = if (ln.qty > 0.0) ln.qty.toString() else "",
                            rateText = if (ln.price > 0.0) ln.price.toString() else "",
                            heatBatchNo = ln.heatBatchNo,
                            rack = ln.rack.ifBlank { editing.rack.ifBlank { "RM A-1" } }
                        )
                    }
                } else {
                    listOf(
                        GrnDraftLine(
                            id = "ln_1",
                            itemName = editing.itemName,
                            uom = editing.uom.ifBlank { "NOS" },
                            qtyText = if (editing.qty > 0.0) editing.qty.toString() else "",
                            rateText = if (editing.price > 0.0) editing.price.toString() else "",
                            heatBatchNo = editing.heatBatchNo,
                            rack = editing.rack.ifBlank { "RM A-1" }
                        )
                    )
                }
            }
            fromPo != null -> {
                val pLines = GvplPurchaseCatalog.parsePurchaseLineItems(fromPo)
                    .filter { !it.shortClosed }
                val openLines = pLines.filter { StoreValidation.roundQty(it.qty - it.receiveQty) > StoreValidation.EPS }
                val src = openLines.ifEmpty { pLines }
                if (src.isNotEmpty()) {
                    src.mapIndexed { idx, pl ->
                        val pend = StoreValidation.roundQty((pl.qty - pl.receiveQty).coerceAtLeast(0.0))
                        GrnDraftLine(
                            id = pl.id.ifBlank { "ln_${idx + 1}" },
                            itemName = pl.itemName,
                            uom = pl.uom.ifBlank { "NOS" },
                            qtyText = if (pend > 0.0) pend.toString() else "",
                            rateText = if (pl.rate > 0.0) pl.rate.toString() else "",
                            heatBatchNo = if (autoGenDocNumbers) EnterpriseUpgradeEngine.generateLotHeatNumber("HT", txns.size + idx) else "",
                            rack = "RM A-1"
                        )
                    }
                } else {
                    val pend = StoreValidation.roundQty((fromPo.orderQty - fromPo.receiveQty).coerceAtLeast(0.0))
                    listOf(
                        GrnDraftLine(
                            id = "ln_1",
                            itemName = fromPo.itemName,
                            uom = fromPo.uom.ifBlank { "NOS" },
                            qtyText = if (pend > 0.0) pend.toString() else "",
                            rateText = if (fromPo.rate > 0.0) fromPo.rate.toString() else "",
                            heatBatchNo = if (autoGenDocNumbers) EnterpriseUpgradeEngine.generateLotHeatNumber("HT", txns.size) else "",
                            rack = "RM A-1"
                        )
                    )
                }
            }
            else -> listOf(
                GrnDraftLine(
                    id = "ln_1",
                    heatBatchNo = if (autoGenDocNumbers) EnterpriseUpgradeEngine.generateLotHeatNumber("HT", txns.size) else ""
                )
            )
        }
    }

    var docNo by remember { mutableStateOf(editing?.docNo ?: nextDocNo) }
    var txnDate by remember { mutableStateOf(editing?.txnDate?.ifBlank { today } ?: today) }
    var grnType by remember { mutableStateOf(editing?.grnType?.ifBlank { "Purchase" } ?: "Purchase") }
    var partyName by remember { mutableStateOf(editing?.partyName ?: fromPo?.partyName ?: "") }
    var poNo by remember { mutableStateOf(editing?.poNo ?: fromPo?.docNo ?: "") }
    var challanInvNo by remember { mutableStateOf(editing?.challanInvNo ?: "") }
    var challanInvDate by remember { mutableStateOf(editing?.challanInvDate?.ifBlank { today } ?: today) }
    var inspectionMode by remember {
        mutableStateOf(
            if (editing != null && editing.status == "COMPLETED" && existingWhMeta.warehouseBucket == WarehouseBucket.RAW) "SELF_CERTIFIED" else "QC_REQUIRED"
        )
    }
    var testCertNo by remember { mutableStateOf(existingWhMeta.testCertNo) }
    var salesOrderRef by remember { mutableStateOf(existingWhMeta.salesOrderRef) }
    var draftLines by remember { mutableStateOf(initialDraftLines) }
    var remark by remember { mutableStateOf(editing?.remark ?: fromPo?.remark ?: "") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var quickTargetLineIdx by remember { mutableStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val approvedPos = remember(purchaseDocs) {
        purchaseDocs.filter { StoreValidation.isPoEligibleForGrn(it) }
    }
    val poPickerOptions = remember(approvedPos) {
        approvedPos.sortedByDescending { it.docNo }.map { po ->
            val pLines = GvplPurchaseCatalog.parsePurchaseLineItems(po).filter { !it.shortClosed }
            val pend = if (pLines.isNotEmpty()) {
                pLines.sumOf { (it.qty - it.receiveQty).coerceAtLeast(0.0) }
            } else {
                (po.orderQty - po.receiveQty).coerceAtLeast(0.0)
            }
            SearchableOption(
                value = po.docNo,
                label = "${po.docNo} • ${po.partyName}",
                sublabel = po.itemName,
                badge = "Pend ${ErpFormatters.qty(pend)}"
            )
        }
    }
    val effectivePo = remember(fromPo, poNo, purchaseDocs) {
        when {
            poNo.isNotBlank() -> purchaseDocs.firstOrNull { it.docType == "PO" && it.docNo.equals(poNo.trim(), true) }
            fromPo != null -> fromPo
            else -> null
        }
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
        confirmEnabled = docNo.isNotBlank() && draftLines.any { it.itemName.isNotBlank() },
        onConfirm = {
            val activeDrafts = draftLines.filter { it.itemName.isNotBlank() || it.qtyText.isNotBlank() }
            if (activeDrafts.isEmpty()) {
                errorText = "Add at least one item line with GRN Qty > 0."
                return@ErpFormDialog
            }
            val pairs = activeDrafts.map { it.itemName.trim() to (it.qtyText.toDoubleOrNull() ?: 0.0) }
            val prices = activeDrafts.map { it.rateText.toDoubleOrNull() ?: 0.0 }
            val err = StoreValidation.validateStoreGrnInput(
                docNo = docNo,
                txnDate = txnDate,
                challanInvNo = challanInvNo,
                challanInvDate = challanInvDate,
                partyName = partyName,
                lines = pairs,
                linePrices = prices,
                po = effectivePo,
                poLines = effectivePoLines,
                existingTxns = txns,
                excludeGrnId = editing?.id.orEmpty(),
                poNoInput = poNo,
                requireParty = false
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            val builtLines = activeDrafts.mapIndexed { idx, dl ->
                val q = StoreValidation.roundQty(dl.qtyText.toDoubleOrNull() ?: 0.0)
                val r = dl.rateText.toDoubleOrNull() ?: 0.0
                val matchedItem = itemsList.firstOrNull { it.itemName.equals(dl.itemName.trim(), true) }
                StoreLineItem(
                    id = dl.id.ifBlank { "ln_${idx + 1}" },
                    itemName = dl.itemName.trim(),
                    itemCategory = matchedItem?.itemType ?: "RAW_MATERIAL",
                    uom = dl.uom.ifBlank { matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS" },
                    poNo = poNo.trim(),
                    location = "Raw Material Area",
                    rack = dl.rack.trim().ifBlank { "RM A-1" },
                    heatBatchNo = dl.heatBatchNo.trim(),
                    qty = q,
                    price = r,
                    remark = remark.trim()
                )
            }
            val totalQty = StoreValidation.roundQty(builtLines.sumOf { it.qty })
            val weightedPrice = if (totalQty > 0.0) {
                StoreValidation.roundQty(builtLines.sumOf { it.qty * it.price } / totalQty)
            } else {
                builtLines.firstOrNull()?.price ?: 0.0
            }
            val firstLine = builtLines.first()
            val summaryItemName = if (builtLines.size == 1) {
                firstLine.itemName
            } else {
                "${firstLine.itemName} (+${builtLines.size - 1} items)"
            }
            val rawSerialized = StoreCatalog.serializeStoreLineItems(builtLines)
            val isSelfCert = inspectionMode == "SELF_CERTIFIED"
            val targetBucket = if (editing != null) existingWhMeta.warehouseBucket
                else if (isSelfCert) WarehouseBucket.RAW
                else WarehouseBucket.QUARANTINE
            val decision = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = strictMakerChecker,
                operatorMode = operatorMode,
                actorName = actorName,
                nowStamp = today
            )
            val resolvedStatus = when {
                editing != null -> editing.status
                isSelfCert && decision.approvalState != ApprovalStateValues.PENDING_APPROVAL -> "COMPLETED"
                else -> "PENDING"
            }
            val resolvedAccepted = when {
                editing != null -> editing.acceptedQty
                resolvedStatus == "COMPLETED" -> totalQty
                else -> 0.0
            }
            val encodedLines = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                rawSerialized,
                existingWhMeta.copy(
                    warehouseBucket = targetBucket,
                    testCertNo = testCertNo.trim(),
                    salesOrderRef = salesOrderRef.trim(),
                    approvalState = if (isSelfCert) decision.approvalState else ApprovalStateValues.PENDING_APPROVAL,
                    approvedBy = if (isSelfCert) decision.approvedBy else "",
                    approvedAt = if (isSelfCert) decision.approvedAt else ""
                )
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
                    itemName = summaryItemName,
                    itemCategory = firstLine.itemCategory,
                    uom = firstLine.uom,
                    location = if (targetBucket == WarehouseBucket.QUARANTINE) "QUARANTINE" else "Raw Material Area",
                    rack = firstLine.rack,
                    heatBatchNo = firstLine.heatBatchNo,
                    qty = totalQty,
                    acceptedQty = resolvedAccepted,
                    rejectedQty = editing?.rejectedQty ?: 0.0,
                    price = weightedPrice,
                    lineItemsText = encodedLines,
                    status = resolvedStatus,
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
                color = if (inspectionMode == "SELF_CERTIFIED") tGrn.accentContainer else tGrn.warningBg,
                border = BorderStroke(1.dp, (if (inspectionMode == "SELF_CERTIFIED") tGrn.accentPrimary else tGrn.warningInk).copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (inspectionMode == "SELF_CERTIFIED") {
                        "Self-Certified Release: Stock posts directly into RAW Approved Warehouse upon save."
                    } else {
                        "Strict QC Quarantine: Incoming stock is held in QUARANTINE (Pending IQC) until inspected and released."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inspectionMode == "SELF_CERTIFIED") tGrn.accentPrimary else tGrn.warningInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, "GI / GRN No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it; errorText = null }, "GI Date *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("GRN Type", grnType, StoreCatalog.GRN_TYPES, { grnType = it }, modifier = Modifier.weight(1f))
            ErpDropdownField("Inspection Mode", inspectionMode, listOf("QC_REQUIRED", "SELF_CERTIFIED"), { inspectionMode = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(testCertNo, { testCertNo = it }, "Test Cert / MTC No.", modifier = Modifier.weight(1f))
            ErpTextField(salesOrderRef, { salesOrderRef = it }, "Sales Order Ref", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Approved PO No. (leave blank for Direct GRN)",
            selectedValue = poNo,
            options = poPickerOptions,
            onSelect = { chosenPoNo ->
                poNo = chosenPoNo
                errorText = null
                val poRec = purchaseDocs.firstOrNull { it.docType == "PO" && it.docNo.equals(chosenPoNo.trim(), true) }
                if (poRec != null && editing == null) {
                    if (poRec.partyName.isNotBlank()) partyName = poRec.partyName
                    val pLines = GvplPurchaseCatalog.parsePurchaseLineItems(poRec).filter { !it.shortClosed }
                    val openLines = pLines.filter { StoreValidation.roundQty(it.qty - it.receiveQty) > StoreValidation.EPS }
                    val src = openLines.ifEmpty { pLines }
                    if (src.isNotEmpty()) {
                        draftLines = src.mapIndexed { idx, pl ->
                            val pend = StoreValidation.roundQty((pl.qty - pl.receiveQty).coerceAtLeast(0.0))
                            GrnDraftLine(
                                id = pl.id.ifBlank { "ln_${idx + 1}" },
                                itemName = pl.itemName,
                                uom = pl.uom.ifBlank { "NOS" },
                                qtyText = if (pend > 0.0) pend.toString() else "",
                                rateText = if (pl.rate > 0.0) pl.rate.toString() else "",
                                rack = "RM A-1"
                            )
                        }
                    }
                }
            },
            allowCustom = true,
            testTag = "grn_po_picker"
        )
        ErpSearchableDropdownField(
            label = "Search Supplier / Party",
            selectedValue = partyName,
            options = partyOptions,
            onSelect = { partyName = it; errorText = null },
            allowCustom = true,
            addNewLabel = "+ Add Supplier Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("SUPPLIER", q) },
            testTag = "grn_party_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(challanInvNo, { challanInvNo = it; errorText = null }, "Challan / Inv No. *", modifier = Modifier.weight(1f))
            ErpTextField(challanInvDate, { challanInvDate = it; errorText = null }, "Challan Date", modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        Text("GRN Material Lines (${draftLines.size})", style = MaterialTheme.typography.labelLarge, color = LocalGvplTheme.current.accentPrimary)
        draftLines.forEachIndexed { idx, line ->
            val tCard = LocalGvplTheme.current
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tCard.headerSurface,
                border = BorderStroke(1.dp, tCard.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Item Line #${idx + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        if (draftLines.size > 1) {
                            IconButton(
                                onClick = {
                                    draftLines = draftLines.filterIndexed { i, _ -> i != idx }
                                    errorText = null
                                }
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove line", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    ErpSearchableDropdownField(
                        label = "Search Item from Item Master *",
                        selectedValue = line.itemName,
                        options = itemOptions,
                        onSelect = { chosen ->
                            val rec = itemsList.firstOrNull { it.itemName.equals(chosen, true) }
                            draftLines = draftLines.mapIndexed { i, cur ->
                                if (i != idx) cur else cur.copy(
                                    itemName = chosen,
                                    uom = rec?.uom?.ifBlank { cur.uom } ?: cur.uom,
                                    rateText = if (cur.rateText.isBlank() && (rec?.price ?: 0.0) > 0.0) rec!!.price.toString() else cur.rateText
                                )
                            }
                            errorText = null
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add New Item to Item Master",
                        onAddNewWithQuery = { q ->
                            quickTargetLineIdx = idx
                            quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q)
                        },
                        testTag = if (idx == 0) "grn_item_picker" else "grn_item_picker_$idx"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(
                            value = line.qtyText,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(qtyText = v) else cur }
                                errorText = null
                            },
                            label = "Received Qty *",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = line.rateText,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(rateText = v) else cur }
                                errorText = null
                            },
                            label = "Unit Rate",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (effectivePo != null && line.itemName.isNotBlank()) {
                        val matchedPoLines = effectivePoLines.filter { !it.shortClosed && it.itemName.trim().equals(line.itemName.trim(), true) }
                        val pendCap = if (matchedPoLines.isNotEmpty()) {
                            matchedPoLines.sumOf { (it.qty - it.receiveQty).coerceAtLeast(0.0) }
                        } else if (effectivePoLines.isEmpty()) {
                            (effectivePo.orderQty - effectivePo.receiveQty).coerceAtLeast(0.0)
                        } else 0.0
                        Text(
                            text = "PO ${effectivePo.docNo} Pending Limit: ${ErpFormatters.qty(pendCap)} ${line.uom}",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalGvplTheme.current.accentPrimary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                        ErpTextField(
                            value = line.heatBatchNo,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(heatBatchNo = v) else cur }
                            },
                            label = "Batch / Heat No.",
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val nextLot = EnterpriseUpgradeEngine.generateLotHeatNumber("HT", txns.size + idx)
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(heatBatchNo = nextLot) else cur }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("Gen") }
                    }
                    ErpSearchableDropdownField(
                        label = "Rack / Location",
                        selectedValue = line.rack,
                        options = rackSearchOptions,
                        onSelect = { v ->
                            draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(rack = v) else cur }
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add Store Location",
                        onAddNew = { onNavigateToCreator("GRN", ErpDestination.STORE, "STORE_LOCATION") },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = if (idx == 0) "grn_rack_picker" else "grn_rack_picker_$idx"
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                val nextIdx = draftLines.size
                draftLines = draftLines + GrnDraftLine(
                    id = "ln_${nextIdx + 1}",
                    heatBatchNo = if (autoGenDocNumbers) EnterpriseUpgradeEngine.generateLotHeatNumber("HT", txns.size + nextIdx) else ""
                )
                errorText = null
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(GvplIcons.Plus, contentDescription = "Add GRN Item Line", modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            Text("Add Another Item Line")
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
                    is QuickAddTarget.SubItem -> {
                        draftLines = draftLines.mapIndexed { i, cur ->
                            if (i == quickTargetLineIdx) cur.copy(itemName = created) else cur
                        }
                    }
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
    prefillItemName: String? = null,
    prefillQty: Double? = null,
    fy: String = "26-27",
    strictMakerChecker: Boolean = false,
    operatorMode: String = "APPROVER",
    actorName: String = "Storekeeper",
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
    var docFlow by remember { mutableStateOf(if (mode == "RM_ISSUE") "MIV" else "MIV") }
    var receiverType by remember { mutableStateOf("WIP") }
    var salesOrderRef by remember { mutableStateOf(forPrc?.soNo ?: "") }
    var docNo by remember {
        mutableStateOf(
            if (mode == "RM_ISSUE") EnterpriseUpgradeEngine.buildNextMrOrMivDocNo("MIV", fy, txns.map { it.docNo })
            else nextDocNo
        )
    }
    var txnDate by remember { mutableStateOf(today) }
    var prcNo by remember { mutableStateOf(forPrc?.prcNo ?: "") }
    var itemName by remember {
        mutableStateOf(prefillItemName?.takeIf { it.isNotBlank() } ?: initialPickedBom?.itemName ?: "")
    }
    var issuedTo by remember { mutableStateOf("") }
    var heatBatchNo by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("Raw Material Area") }
    var rack by remember { mutableStateOf("RM A-1") }
    var qty by remember {
        mutableStateOf(
            prefillQty?.takeIf { it > 0.0 }?.let { StoreValidation.roundQty(it).toString() }
                ?: initialPickedBom?.let {
                    val pend = (it.requiredQty - it.issuedQty).coerceAtLeast(0.0)
                    if (pend > 0.001) StoreValidation.roundQty(pend).toString() else ""
                } ?: ""
        )
    }
    var returnable by remember { mutableStateOf(mode == "TOOL_ISSUE") }
    var remark by remember { mutableStateOf(if (forPrc != null) "Issued for ${forPrc.prcNo}" else "") }
    var qrBanner by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val selectedPrcForFilter = remember(mode, prcNo, prcs) {
        if (mode == "RM_ISSUE" && prcNo.isNotBlank()) {
            prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), true) }
        } else null
    }
    val prcBomRowsForFilter = remember(selectedPrcForFilter, itemsList, bomDefinitions) {
        selectedPrcForFilter?.let { ProductionCatalog.buildDefaultPrcMaterials(it, itemsList, bomDefinitions) } ?: emptyList()
    }
    val prcReqNames = remember(prcBomRowsForFilter) {
        prcBomRowsForFilter.map { it.itemName.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    val eligibleItems = remember(itemsList, mode, prcReqNames) {
        itemsList.filter {
            when {
                mode == "TOOL_ISSUE" -> it.itemType == "CONSUMABLE"
                it.itemType in setOf("RAW_MATERIAL", "SEMI_FINISH", "PACKING_MATERIAL") -> true
                it.itemType == "CONSUMABLE" -> it.itemName.trim().lowercase() in prcReqNames
                else -> false
            }
        }
    }
    val itemOptions = remember(eligibleItems) {
        eligibleItems.sortedBy { it.itemName }.map {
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

    val isMrRequest = mode == "RM_ISSUE" && docFlow == "MR"
    ErpFormDialog(
        title = when {
            mode == "TOOL_ISSUE" -> "Issue Tool / Consumable"
            isMrRequest -> "Raise Material Request (MR)"
            else -> "Issue Material Voucher (MIV)"
        },
        confirmLabel = if (isMrRequest) "Submit MR Request" else "Confirm Issue",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank(),
        onConfirm = {
            if (docNo.isBlank()) {
                errorText = "Doc No. is required."
                return@ErpFormDialog
            }
            if (StoreValidation.findDuplicateStoreDocNo(docNo, mode, txns) != null) {
                errorText = "Doc No. \"${docNo.trim()}\" already exists."
                return@ErpFormDialog
            }
            if (StoreValidation.parseStrictDateMillis(txnDate) == null) {
                errorText = "Valid Date is required."
                return@ErpFormDialog
            }
            val q = qty.toDoubleOrNull() ?: 0.0
            if (q <= 0.0) {
                errorText = "Qty must be greater than 0."
                return@ErpFormDialog
            }
            if (!isMrRequest) {
                val stkErr = StoreValidation.validateStoreStockIssue(
                    txnType = mode,
                    entries = listOf(
                        StoreStockCheckLine(
                            itemName = itemName.trim(),
                            qty = q,
                            location = location.trim(),
                            rack = rack.trim(),
                            heatBatchNo = heatBatchNo.trim()
                        )
                    ),
                    items = itemsList,
                    storeTxns = txns
                )
                if (stkErr != null) {
                    errorText = stkErr
                    return@ErpFormDialog
                }
            }
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            StoreValidation.validateIssueItemType(mode, matched, prcReqNames)?.let { msg ->
                errorText = msg
                return@ErpFormDialog
            }
            val decision = if (isMrRequest) {
                com.example.data.ApprovalDecision(ApprovalStateValues.PENDING_APPROVAL, "", "")
            } else {
                EnterpriseUpgradeEngine.resolveTransactionApproval(
                    strictMakerCheckerEnabled = strictMakerChecker,
                    operatorMode = operatorMode,
                    actorName = actorName,
                    nowStamp = today
                )
            }
            val targetBucket = if (receiverType == "SUBCONTRACTOR") WarehouseBucket.SUBCONTRACT_VENDOR else WarehouseBucket.WIP
            val whEncoded = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                "",
                StoreWarehouseMeta(
                    warehouseBucket = targetBucket,
                    mrNo = if (isMrRequest) docNo.trim() else "",
                    mivNo = if (!isMrRequest && mode == "RM_ISSUE") docNo.trim() else "",
                    receiverType = receiverType,
                    salesOrderRef = salesOrderRef.trim(),
                    approvalState = decision.approvalState,
                    approvedBy = decision.approvedBy,
                    approvedAt = decision.approvedAt
                )
            )
            val savedStatus = when {
                isMrRequest -> "PENDING"
                decision.approvalState == ApprovalStateValues.PENDING_APPROVAL -> "PENDING"
                returnable -> "PENDING_RETURN"
                else -> "ISSUED"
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
                    qty = StoreValidation.roundQty(q),
                    returnable = if (isMrRequest) false else returnable,
                    issuedTo = issuedTo.trim(),
                    allocationTarget = if (salesOrderRef.isNotBlank() || prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), true) }?.soNo?.isNotBlank() == true) "SALES_ORDER" else "GENERAL_STOCK",
                    soNo = salesOrderRef.trim().ifBlank { prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), true) }?.soNo.orEmpty() }.take(60),
                    lineItemsText = whEncoded,
                    status = savedStatus,
                    remark = remark.trim()
                )
            )
        }
    ) {
        StoreDialogErrorBanner(errorText)
        if (mode == "RM_ISSUE") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Issue Flow",
                    selectedValue = docFlow,
                    options = listOf("MIV", "MR"),
                    onSelect = { nextFlow ->
                        docFlow = nextFlow
                        docNo = EnterpriseUpgradeEngine.buildNextMrOrMivDocNo(nextFlow, fy, txns.map { it.docNo })
                    },
                    modifier = Modifier.weight(1f)
                )
                ErpDropdownField(
                    label = "Receiver",
                    selectedValue = receiverType,
                    options = listOf("WIP", "SUBCONTRACTOR"),
                    onSelect = { receiverType = it },
                    modifier = Modifier.weight(1f)
                )
            }
            ErpTextField(salesOrderRef, { salesOrderRef = it }, "Sales Order Ref")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, if (isMrRequest) "MR Doc No. *" else "MIV / Issue No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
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
                            val pendQ = (firstPending.requiredQty - firstPending.issuedQty).coerceAtLeast(0.0)
                            qty = if (pendQ > 0.001) StoreValidation.roundQty(pendQ).toString() else ""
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
                                        qty = if (pend > 0.001) StoreValidation.roundQty(pend).toString() else ""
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
                val resolvedMaster = if (resolvedItem.isNotBlank()) {
                    itemsList.firstOrNull { it.itemName.equals(resolvedItem.trim(), true) }
                } else null
                StoreValidation.validateIssueItemType(mode, resolvedMaster, prcReqNames)?.let { msg ->
                    errorText = msg
                    qrBanner = null
                    return@QrScannerDialog
                }
                errorText = null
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
    onConfirmReturn: (reuseQty: Double, missedQty: Double, brokenQty: Double, scrapQty: Double, remark: String, returnedDate: String) -> Unit
) {
    val t = LocalGvplTheme.current
    val isTool = target.txnType.equals("TOOL_ISSUE", ignoreCase = true)
    val pending = StoreValidation.pendingReturnQty(target)
    val prevClosed = StoreValidation.roundQty(target.qty - pending)
    var returnQty by remember(target.id) { mutableStateOf(pending.toString()) }
    var missedQty by remember(target.id) { mutableStateOf("0") }
    var brokenQty by remember(target.id) { mutableStateOf("0") }
    var scrapQty by remember(target.id) { mutableStateOf("0") }
    var returnedDate by remember(target.id) { mutableStateOf(IbrEngine.todayIso()) }
    var remark by remember(target.id) { mutableStateOf(target.remark) }
    var errorText by remember(target.id) { mutableStateOf<String?>(null) }

    val rqVal = returnQty.toDoubleOrNull() ?: 0.0
    val mqVal = if (isTool) (missedQty.toDoubleOrNull() ?: 0.0) else 0.0
    val bqVal = if (isTool) (brokenQty.toDoubleOrNull() ?: 0.0) else 0.0
    val sqVal = if (isTool) (scrapQty.toDoubleOrNull() ?: 0.0) else 0.0
    val totalSplit = StoreValidation.roundQty(rqVal + mqVal + bqVal + sqVal)

    ErpFormDialog(
        title = when (target.txnType.uppercase()) {
            "OUT_CHALLAN" -> "Return Out Challan — ${target.docNo}"
            "TOOL_ISSUE" -> "Tool Store Inspection & Return — ${target.docNo}"
            else -> "Return Material — ${target.docNo}"
        },
        confirmLabel = if (isTool) "Record 4-Way Split" else "Record Return",
        onDismiss = onDismiss,
        confirmEnabled = returnedDate.isNotBlank() && totalSplit > 0.0,
        onConfirm = {
            val rq = if (returnQty.isBlank()) 0.0 else (returnQty.toDoubleOrNull() ?: -1.0)
            val mq = if (!isTool || missedQty.isBlank()) 0.0 else (missedQty.toDoubleOrNull() ?: -1.0)
            val bq = if (!isTool || brokenQty.isBlank()) 0.0 else (brokenQty.toDoubleOrNull() ?: -1.0)
            val sq = if (!isTool || scrapQty.isBlank()) 0.0 else (scrapQty.toDoubleOrNull() ?: -1.0)
            val err = StoreValidation.validateStoreReturnInput(
                returnedQty = rq,
                previouslyReturned = prevClosed,
                originalQty = target.qty,
                txnDate = target.txnDate,
                returnedDate = returnedDate,
                missedQty = mq,
                brokenQty = bq,
                scrapQty = sq
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            onConfirmReturn(
                StoreValidation.roundQty(rq),
                StoreValidation.roundQty(mq),
                StoreValidation.roundQty(bq),
                StoreValidation.roundQty(sq),
                remark,
                returnedDate.trim()
            )
        }
    ) {
        StoreDialogErrorBanner(errorText)
        Text("${target.itemName} • Issued: ${ErpFormatters.qty(target.qty)} • Pending: ${ErpFormatters.qty(pending)} ${target.uom}", style = MaterialTheme.typography.bodySmall)
        if (isTool) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Only Reuse qty restores Store Stock. Broken + Scrap auto-log to Scrap Register; Missed logs to Audit Trail.",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textPrimary,
                    modifier = Modifier.padding(8.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(returnQty, { returnQty = it; errorText = null }, "For Reuse (Restores Stock) *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(missedQty, { missedQty = it; errorText = null }, "Missed / Lost", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(brokenQty, { brokenQty = it; errorText = null }, "Broken (Scrap Reg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(scrapQty, { scrapQty = it; errorText = null }, "Scrap (Scrap Reg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricPill("Accounted", ErpFormatters.qty(totalSplit), if (totalSplit <= pending + StoreValidation.EPS) ForestGreen else MutedCrimson, Modifier.weight(1f))
                MetricPill("Pending", ErpFormatters.qty(pending), GvplRoyalBlue, Modifier.weight(1f))
            }
            ErpTextField(returnedDate, { returnedDate = it; errorText = null }, "Return / Inspection Date *")
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(returnQty, { returnQty = it; errorText = null }, "Return Qty (Max ${ErpFormatters.qty(pending)}) *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(returnedDate, { returnedDate = it; errorText = null }, "Return Date *", modifier = Modifier.weight(1f))
            }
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
    onComplete: (accepted: Double, rejected: Double, rack: String, remark: String, missed: Double, scrap: Double, transDate: String, location: String, andPrintTag: Boolean, adminOverride: Boolean, updatedLineItemsText: String) -> Unit
) {
    val t = LocalGvplTheme.current
    val existingWh = remember(target.id) { EnterpriseUpgradeEngine.parseStoreWarehouseMeta(target) }
    val isLockedCompleted = target.status.equals("COMPLETED", ignoreCase = true)
    var pendingPrintTagConfirm by remember(target.id) { mutableStateOf<Boolean?>(null) }
    var transDate by remember { mutableStateOf(IbrEngine.todayIso()) }
    var okQty by remember { mutableStateOf(target.acceptedQty.takeIf { it > 0.0 }?.toString() ?: target.qty.toString()) }
    var missedQty by remember { mutableStateOf(target.missedQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var rejQty by remember { mutableStateOf(target.rejectedQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var scrapQty by remember { mutableStateOf(target.scrapQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var location by remember { mutableStateOf(target.location.ifBlank { "Raw Material Area" }) }
    var rack by remember { mutableStateOf(target.rack.ifBlank { "RM A-1" }) }
    var releaseWarehouse by remember {
        mutableStateOf(
            if (existingWh.warehouseBucket in listOf(WarehouseBucket.RAW, WarehouseBucket.SFG, WarehouseBucket.FG)) existingWh.warehouseBucket
            else WarehouseBucket.RAW
        )
    }
    var testCertNo by remember { mutableStateOf(existingWh.testCertNo) }
    var remark by remember { mutableStateOf(target.remark) }

    fun buildUpdatedLineItems(): String = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
        target.lineItemsText,
        existingWh.copy(
            warehouseBucket = releaseWarehouse,
            testCertNo = testCertNo.trim(),
            approvalState = ApprovalStateValues.APPROVED
        )
    )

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
    val dateError = if (transDate.isBlank() || StoreValidation.parseStrictDateMillis(transDate) == null) {
        "Valid Trans. Date is required (dd-MM-yyyy or yyyy-MM-dd)."
    } else null
    val combinedError = dateError ?: breakdownCheck.error
    val isValid = combinedError == null

    ErpFormDialog(
        title = if (isLockedCompleted) "Admin Override Inspection — ${target.docNo}" else "Store Inspection — ${target.docNo}",
        confirmLabel = if (isLockedCompleted) "Override Inspection" else "Save Inspection",
        onDismiss = onDismiss,
        confirmEnabled = isValid && (!isLockedCompleted || isAdmin),
        onConfirm = {
            if (isLockedCompleted) {
                pendingPrintTagConfirm = false
            } else {
                onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, false, false, buildUpdatedLineItems())
            }
        }
    ) {
        if (!isValid) {
            StoreDialogErrorBanner(combinedError)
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Release Bucket",
                selectedValue = releaseWarehouse.id,
                options = listOf(WarehouseBucket.RAW.id, WarehouseBucket.SFG.id, WarehouseBucket.FG.id),
                onSelect = { releaseWarehouse = WarehouseBucket.fromId(it) },
                modifier = Modifier.weight(1f)
            )
            ErpTextField(testCertNo, { testCertNo = it }, "Test Cert / MTC No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "QC Inspection Notes", singleLine = false, minLines = 2)
        OutlinedButton(
            onClick = {
                if (isLockedCompleted) {
                    pendingPrintTagConfirm = true
                } else {
                    onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, true, false, buildUpdatedLineItems())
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
                        onComplete(okVal, rejVal, rack, remark, missVal, scrapVal, transDate, location, printTag, true, buildUpdatedLineItems())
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
    existingPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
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
    var docDate by remember { mutableStateOf(today) }
    var itemName by remember { mutableStateOf("") }
    var uom by remember { mutableStateOf("NOS") }
    var qty by remember { mutableStateOf("10") }
    var reqDate by remember { mutableStateOf(today) }
    var remark by remember { mutableStateOf("") }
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

    ErpFormDialog(
        title = "Add Store Purchase Request",
        confirmLabel = "Send to Purchase",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && itemName.isNotBlank(),
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val err = StoreValidation.validateStorePurchaseRequestInput(
                docNo = docNo,
                docDate = docDate,
                deliveryDate = reqDate,
                lines = listOf(itemName.trim() to q),
                existingPurchaseDocs = existingPurchaseDocs
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            val matched = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), true) }
            val ln = PurchaseLineItem(
                id = "ln_1",
                itemType = "Raw Material",
                itemName = itemName.trim(),
                hsnCode = matched?.hsnCode.orEmpty(),
                materialGrade = matched?.materialGrade.orEmpty(),
                uom = uom.ifBlank { "NOS" },
                qty = StoreValidation.roundQty(q),
                rate = matched?.price ?: 0.0,
                gstPercent = matched?.gstPercent?.takeIf { it > 0.0 } ?: 18.0,
                deliveryDate = reqDate.trim(),
                remark = remark.trim()
            )
            onSaveIndent(
                PurchaseDocRecord(
                    docType = "INDENT",
                    docNo = docNo.trim(),
                    docDate = docDate.trim(),
                    deliveryDate = reqDate.trim(),
                    partyName = "STORE REQUISITION",
                    refNo = "STORE_REQ",
                    refDate = docDate.trim(),
                    itemName = itemName.trim(),
                    uom = uom.ifBlank { "NOS" },
                    orderQty = StoreValidation.roundQty(q),
                    pendingQty = StoreValidation.roundQty(q),
                    status = "PENDING",
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(ln)),
                    remark = remark.trim()
                )
            )
        }
    ) {
        StoreDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, "Request / Indent No. *", modifier = Modifier.weight(1f))
            ErpTextField(docDate, { docDate = it; errorText = null }, "Request Date *", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Search Item to Purchase *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = { chosen ->
                itemName = chosen
                itemsList.firstOrNull { it.itemName.equals(chosen, true) }?.uom?.takeIf(String::isNotBlank)?.let { uom = it }
                errorText = null
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q) },
            testTag = "pr_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it; errorText = null }, "Required Qty *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            ErpDropdownField("UOM", uom, GvplPurchaseCatalog.PURCHASE_UOM_OPTIONS, { uom = it }, modifier = Modifier.weight(0.9f))
        }
        ErpTextField(reqDate, { reqDate = it; errorText = null }, "Required By Date")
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
    txns: List<StoreTxnRecord> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (StoreTxnRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var docNo by remember { mutableStateOf(nextDocNo) }
    var txnDate by remember { mutableStateOf(today) }
    var physicalQty by remember { mutableStateOf(item.stockQty.toString()) }
    var rack by remember { mutableStateOf("RM A-1") }
    var remark by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    val variance = StoreCatalog.round3((physicalQty.toDoubleOrNull() ?: 0.0) - item.stockQty)

    ErpFormDialog(
        title = "Verify Stock — ${item.itemCode}",
        confirmLabel = "Submit for Approval",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && physicalQty.toDoubleOrNull() != null,
        onConfirm = {
            val pq = physicalQty.toDoubleOrNull() ?: -1.0
            val err = StoreValidation.validateStockVerificationInput(
                docNo = docNo,
                txnDate = txnDate,
                itemName = item.itemName,
                physicalQty = pq,
                existingTxns = txns
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            onConfirm(
                StoreTxnRecord(
                    txnType = "STOCK_VERIFICATION",
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    itemName = item.itemName,
                    itemCategory = item.itemType,
                    uom = item.uom.ifBlank { "NOS" },
                    location = "Main Store",
                    rack = rack.trim(),
                    qty = StoreValidation.roundQty(pq),
                    stockBefore = item.stockQty,
                    lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                        "",
                        StoreWarehouseMeta(
                            warehouseBucket = WarehouseBucket.RAW,
                            approvalState = ApprovalStateValues.PENDING_APPROVAL
                        )
                    ),
                    status = "PENDING",
                    remark = remark.trim().ifBlank { "Physical count variance: ${if (variance >= 0) "+" else ""}$variance" }
                )
            )
        }
    ) {
        StoreDialogErrorBanner(errorText)
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.warningBg,
            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Admin Approval Required: Stock Verification logs a physical count snapshot. Inventory balance updates only after GVPL Admin approves the variance.",
                style = MaterialTheme.typography.labelSmall,
                color = t.warningInk,
                modifier = Modifier.padding(8.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, "Verify Doc No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
        }
        Text(item.itemName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        Text("System Stock: ${ErpFormatters.qty(item.stockQty)} ${item.uom} • Variance: ${if (variance >= 0) "+" else ""}$variance", style = MaterialTheme.typography.bodySmall)
        ErpTextField(physicalQty, { physicalQty = it; errorText = null }, "Physical Count Qty *", keyboardType = KeyboardType.Decimal)
        ErpTextField(rack, { rack = it }, "Rack / Bin")
        ErpTextField(remark, { remark = it }, "Verification Remark", singleLine = false, minLines = 2)
    }
}

private data class SimpleLineDraft(
    val id: String,
    val itemName: String = "",
    val qtyText: String = "",
    val heatBatchNo: String = "",
    val location: String = "Main Store",
    val rack: String = "RM A-1"
)

@Composable
fun StoreSimpleEntryDialog(
    txnType: String, // MANUAL_REJECTION, OPENING_STOCK, OUT_CHALLAN
    editing: StoreTxnRecord? = null,
    isAdmin: Boolean = false,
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
    val initialSimpleLines = remember(editing, txnType) {
        if (editing != null) {
            val parsed = StoreCatalog.parseStoreLineItems(editing)
            if (parsed.isNotEmpty()) {
                parsed.mapIndexed { idx, ln ->
                    SimpleLineDraft(
                        id = ln.id.ifBlank { "ln_${idx + 1}" },
                        itemName = ln.itemName,
                        qtyText = if (ln.qty > 0.0) ln.qty.toString() else "",
                        heatBatchNo = ln.heatBatchNo.ifBlank { editing.heatBatchNo },
                        location = ln.location.ifBlank { editing.location.ifBlank { "Main Store" } },
                        rack = ln.rack.ifBlank { editing.rack.ifBlank { "RM A-1" } }
                    )
                }
            } else {
                listOf(
                    SimpleLineDraft(
                        id = "ln_1",
                        itemName = editing.itemName,
                        qtyText = if (editing.qty > 0.0) editing.qty.toString() else "",
                        heatBatchNo = editing.heatBatchNo,
                        location = editing.location.ifBlank { "Main Store" },
                        rack = editing.rack.ifBlank { "RM A-1" }
                    )
                )
            }
        } else {
            listOf(SimpleLineDraft(id = "ln_1"))
        }
    }

    var docNo by remember { mutableStateOf(editing?.docNo ?: nextDocNo) }
    var txnDate by remember { mutableStateOf(editing?.txnDate?.ifBlank { today } ?: today) }
    var partyName by remember { mutableStateOf(editing?.partyName ?: "") }
    var draftLines by remember { mutableStateOf(initialSimpleLines) }
    var activeLineIdx by remember { mutableStateOf(0) }
    var rateText by remember { mutableStateOf(editing?.price?.let { if (it > 0.0) it.toString() else "" } ?: "") }
    var returnable by remember { mutableStateOf(editing?.returnable ?: (txnType == "OUT_CHALLAN")) }
    var remark by remember { mutableStateOf(editing?.remark ?: "") }
    var qrBanner by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val supportsMultiLine = txnType == "OUT_CHALLAN" || txnType == "MANUAL_REJECTION"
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
        title = when {
            editing != null && txnType == "OUT_CHALLAN" -> "Edit Out Challan — ${editing.docNo}"
            editing != null && txnType == "OPENING_STOCK" -> "Edit Opening Stock — ${editing.docNo}"
            editing != null -> "Edit Entry — ${editing.docNo}"
            txnType == "MANUAL_REJECTION" -> "Add Manual Rejection"
            txnType == "OPENING_STOCK" -> "Add Opening Stock"
            else -> "Add Out Challan"
        },
        confirmLabel = "Save Entry",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && draftLines.any { it.itemName.isNotBlank() } && (txnType != "OPENING_STOCK" || isAdmin),
        onConfirm = {
            if (txnType == "OPENING_STOCK") {
                val first = draftLines.firstOrNull() ?: SimpleLineDraft(id = "ln_1")
                val q = first.qtyText.toDoubleOrNull() ?: 0.0
                val p = rateText.toDoubleOrNull() ?: 0.0
                val err = StoreValidation.validateOpeningStockInput(
                    docNo = docNo,
                    txnDate = txnDate,
                    itemName = first.itemName,
                    qty = q,
                    price = p,
                    existingTxns = txns,
                    excludeId = editing?.id.orEmpty(),
                    isAdmin = isAdmin
                )
                if (err != null) {
                    errorText = err
                    return@ErpFormDialog
                }
                val matched = itemsList.firstOrNull { it.itemName.equals(first.itemName.trim(), true) }
                onSave(
                    (editing ?: StoreTxnRecord(txnType = "OPENING_STOCK")).copy(
                        txnType = "OPENING_STOCK",
                        docNo = docNo.trim(),
                        txnDate = txnDate.trim(),
                        partyName = partyName.trim(),
                        itemName = first.itemName.trim(),
                        itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                        uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                        location = first.location.trim().ifBlank { "Main Store" },
                        rack = first.rack.trim().ifBlank { "RM A-1" },
                        heatBatchNo = first.heatBatchNo.trim(),
                        qty = StoreValidation.roundQty(q),
                        price = p,
                        status = "COMPLETED",
                        remark = remark.trim()
                    )
                )
                return@ErpFormDialog
            }

            if (docNo.isBlank()) {
                errorText = "Doc No. is required."
                return@ErpFormDialog
            }
            if (StoreValidation.findDuplicateStoreDocNo(docNo, txnType, txns, editing?.id.orEmpty()) != null) {
                errorText = "Doc No. \"${docNo.trim()}\" already exists."
                return@ErpFormDialog
            }
            if (StoreValidation.parseStrictDateMillis(txnDate) == null) {
                errorText = "Valid Date is required."
                return@ErpFormDialog
            }
            val activeLines = draftLines.filter { it.itemName.isNotBlank() || it.qtyText.isNotBlank() }
            if (activeLines.isEmpty()) {
                errorText = "Add at least one item line with quantity greater than 0."
                return@ErpFormDialog
            }
            val checkLines = activeLines.map {
                StoreStockCheckLine(
                    itemName = it.itemName.trim(),
                    qty = it.qtyText.toDoubleOrNull() ?: 0.0,
                    location = it.location.trim(),
                    rack = it.rack.trim(),
                    heatBatchNo = it.heatBatchNo.trim()
                )
            }
            val stkErr = StoreValidation.validateStoreStockIssue(
                txnType = txnType,
                entries = checkLines,
                items = itemsList,
                storeTxns = txns,
                excludeTxnId = editing?.id.orEmpty()
            )
            if (stkErr != null) {
                errorText = stkErr
                return@ErpFormDialog
            }
            val builtLines = activeLines.mapIndexed { idx, dl ->
                val q = StoreValidation.roundQty(dl.qtyText.toDoubleOrNull() ?: 0.0)
                val matched = itemsList.firstOrNull { it.itemName.equals(dl.itemName.trim(), true) }
                StoreLineItem(
                    id = dl.id.ifBlank { "ln_${idx + 1}" },
                    itemName = dl.itemName.trim(),
                    itemCategory = matched?.itemType ?: "RAW_MATERIAL",
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    location = dl.location.trim().ifBlank { "Main Store" },
                    rack = dl.rack.trim().ifBlank { "RM A-1" },
                    heatBatchNo = dl.heatBatchNo.trim(),
                    qty = q,
                    returnable = returnable,
                    remark = remark.trim()
                )
            }
            val totalQty = StoreValidation.roundQty(builtLines.sumOf { it.qty })
            val firstLine = builtLines.first()
            val summaryName = if (builtLines.size == 1) {
                firstLine.itemName
            } else {
                "${firstLine.itemName} (+${builtLines.size - 1} items)"
            }
            val prevRet = editing?.returnQty ?: 0.0
            val resolvedStatus = when {
                txnType == "OUT_CHALLAN" && returnable && prevRet >= totalQty - StoreValidation.EPS -> "COMPLETED"
                txnType == "OUT_CHALLAN" && returnable -> "PENDING_RETURN"
                txnType == "OUT_CHALLAN" -> "ISSUED"
                else -> "COMPLETED"
            }
            onSave(
                (editing ?: StoreTxnRecord(txnType = txnType)).copy(
                    txnType = txnType,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    partyName = partyName.trim(),
                    itemName = summaryName,
                    itemCategory = firstLine.itemCategory,
                    uom = firstLine.uom,
                    location = firstLine.location,
                    rack = firstLine.rack,
                    heatBatchNo = firstLine.heatBatchNo,
                    qty = totalQty,
                    returnQty = prevRet,
                    rejectedQty = if (txnType == "MANUAL_REJECTION") totalQty else (editing?.rejectedQty ?: 0.0),
                    returnable = returnable,
                    lineItemsText = StoreCatalog.serializeStoreLineItems(builtLines),
                    status = resolvedStatus,
                    remark = remark.trim()
                )
            )
        }
    ) {
        StoreDialogErrorBanner(errorText)
        if (txnType == "OPENING_STOCK" && !isAdmin) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Admin Only: Opening Stock balances can only be added or edited by GVPL Admin.",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.dangerInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, "Doc No. *", modifier = Modifier.weight(1f))
            ErpTextField(txnDate, { txnDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
        }
        if (supportsMultiLine) {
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
        draftLines.forEachIndexed { idx, line ->
            val batchRows = remember(line.itemName, txns, txnType) {
                if (supportsMultiLine) StoreCatalog.computeBatchStockForItem(line.itemName, txns) else emptyList()
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (supportsMultiLine && draftLines.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Item Line #${idx + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            IconButton(
                                onClick = {
                                    draftLines = draftLines.filterIndexed { i, _ -> i != idx }
                                    errorText = null
                                }
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove line", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    ErpSearchableDropdownField(
                        label = "Search Item from Master *",
                        selectedValue = line.itemName,
                        options = itemOptions,
                        onSelect = { chosen ->
                            draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(itemName = chosen) else cur }
                            activeLineIdx = idx
                            errorText = null
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add New Item to Item Master",
                        onAddNewWithQuery = { q ->
                            activeLineIdx = idx
                            quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q)
                        },
                        testTag = if (idx == 0) "simple_item_picker" else "simple_item_picker_$idx"
                    )
                    if (batchRows.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Location & Batch Stock Table (tap row to pick batch):", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                                batchRows.take(6).forEach { b ->
                                    val isSelected = line.heatBatchNo.equals(b.heatBatchNo, true) && line.rack.equals(b.rack, true)
                                    Surface(
                                        onClick = {
                                            draftLines = draftLines.mapIndexed { i, cur ->
                                                if (i != idx) cur else cur.copy(
                                                    heatBatchNo = b.heatBatchNo,
                                                    rack = b.rack,
                                                    location = b.location,
                                                    qtyText = if (cur.qtyText.isBlank() && b.availableQty > 0.0) b.availableQty.toString() else cur.qtyText
                                                )
                                            }
                                            errorText = null
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isSelected) t.accentContainer else t.headerSurface,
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
                                                color = if (b.availableQty > 0.0) ForestGreen else MutedCrimson
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(
                            value = line.qtyText,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(qtyText = v) else cur }
                                errorText = null
                            },
                            label = "Quantity *",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = line.heatBatchNo,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(heatBatchNo = v) else cur }
                                errorText = null
                            },
                            label = "Batch / Heat No.",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(
                            value = line.location,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(location = v) else cur }
                            },
                            label = "Store Area",
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = line.rack,
                            onValueChange = { v ->
                                draftLines = draftLines.mapIndexed { i, cur -> if (i == idx) cur.copy(rack = v) else cur }
                            },
                            label = "Store Rack",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        if (supportsMultiLine) {
            OutlinedButton(
                onClick = {
                    draftLines = draftLines + SimpleLineDraft(id = "ln_${draftLines.size + 1}")
                    activeLineIdx = draftLines.lastIndex
                    errorText = null
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add Item Line", modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Add Another Item Line")
            }
        }
        if (txnType == "OPENING_STOCK") {
            ErpTextField(rateText, { rateText = it; errorText = null }, "Unit Rate", keyboardType = KeyboardType.Decimal)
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
                val resolvedLoc = matchedTxn?.location?.takeIf(String::isNotBlank) ?: "Main Store"
                val targetIdx = activeLineIdx.coerceIn(0, draftLines.lastIndex)
                draftLines = draftLines.mapIndexed { i, cur ->
                    if (i != targetIdx) cur else cur.copy(
                        itemName = if (resolvedItem.isNotBlank()) resolvedItem else cur.itemName,
                        heatBatchNo = if (resolvedBatch.isNotBlank()) resolvedBatch else cur.heatBatchNo,
                        rack = if (resolvedRack.isNotBlank()) resolvedRack else cur.rack,
                        location = resolvedLoc,
                        qtyText = if (cur.qtyText.isBlank() && (parsed?.qty ?: 0.0) > 0.0) parsed!!.qty.toString() else cur.qtyText
                    )
                }
                errorText = null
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
                    is QuickAddTarget.SubItem -> {
                        val targetIdx = activeLineIdx.coerceIn(0, draftLines.lastIndex)
                        draftLines = draftLines.mapIndexed { i, cur -> if (i == targetIdx) cur.copy(itemName = created) else cur }
                    }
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

