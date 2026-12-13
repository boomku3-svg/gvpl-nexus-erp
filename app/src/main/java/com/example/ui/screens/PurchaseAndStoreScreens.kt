package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.PurchaseDocRecord
import com.example.data.StoreTxnRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel

@Composable
fun PurchaseScreen(viewModel: ErpViewModel) {
    PurchaseModuleScreen(viewModel = viewModel)
}


@Composable
fun StoreScreen(
    viewModel: ErpViewModel,
    onOpenQrScanner: () -> Unit
) {
    val context = LocalContext.current
    val txns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var storeTab by remember { mutableStateOf("STOCK_REGISTER") }
    var searchQuery by remember { mutableStateOf("") }
    var showAddTxn by remember { mutableStateOf(false) }
    var editingTxn by remember { mutableStateOf<StoreTxnRecord?>(null) }

    val filteredTxns = remember(txns, storeTab, searchQuery) {
        txns.filter {
            (storeTab == "ALL_TXN" || it.txnType == storeTab) &&
                (searchQuery.isBlank() ||
                    it.docNo.contains(searchQuery, true) ||
                    it.itemName.contains(searchQuery, true) ||
                    it.heatBatchNo.contains(searchQuery, true) ||
                    it.prcNo.contains(searchQuery, true) ||
                    it.partyName.contains(searchQuery, true))
        }
    }

    val filteredStock = remember(itemsList, searchQuery) {
        itemsList.filter {
            searchQuery.isBlank() ||
                it.itemName.contains(searchQuery, true) ||
                it.itemCode.contains(searchQuery, true) ||
                it.materialGrade.contains(searchQuery, true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf(
                    "STOCK_REGISTER" to "Stock Register",
                    "GRN" to "Gate Inward / GRN",
                    "RM_ISSUE" to "RM / SF Issue",
                    "TOOL_ISSUE" to "Tool Issue",
                    "OUT_CHALLAN" to "Out Challan",
                    "MANUAL_REJECTION" to "Manual Rejection",
                    "OPENING_STOCK" to "Opening Stock",
                    "STOCK_VERIFICATION" to "Stock Verification",
                    "LOCATIONS" to "Store Locations"
                ),
                selectedKey = storeTab,
                onSelect = { storeTab = it },
                testTagPrefix = "store"
            )
        }
        item {
            SectionToolbar(
                title = "Store & Inventory Control",
                subtitle = "Heat/Batch traceable GRNs, PRC material issues, tool returns & live stock register",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = if (storeTab in listOf("STOCK_REGISTER", "LOCATIONS")) "New Store Entry" else "Add ${storeTab.replace("_", " ")}",
                onAddClick = { showAddTxn = true },
                extraActionLabel = "QR Lookup",
                extraActionIcon = GvplIcons.QrScan,
                onExtraAction = onOpenQrScanner,
                onExportCsv = {
                    val res = if (storeTab == "STOCK_REGISTER") {
                        PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_Stock_Register",
                            headers = listOf("Item Code", "Item Name", "Category", "Grade", "UOM", "Stock Qty", "WIP Qty", "Min Stock", "Rate", "Stock Value"),
                            rows = filteredStock.map {
                                listOf(it.itemCode, it.itemName, it.itemType, it.materialGrade, it.uom, "${it.stockQty}", "${it.wipQty}", "${it.minStockQty}", "${it.price}", "${it.stockQty * it.price}")
                            }
                        )
                    } else {
                        PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_Store_${storeTab}",
                            headers = listOf("Doc No", "Type", "Date", "Item", "Heat/Batch", "PO/PRC", "Location", "Rack", "Qty", "Rate", "Status"),
                            rows = filteredTxns.map {
                                listOf(it.docNo, it.txnType, it.txnDate, it.itemName, it.heatBatchNo, it.prcNo.ifBlank { it.poNo }, it.location, it.rack, "${it.qty}", "${it.price}", it.status)
                            }
                        )
                    }
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "store"
            )
        }

        if (storeTab == "STOCK_REGISTER") {
            items(filteredStock, key = { it.id }) { item ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(item.itemCode, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = item.itemType, tone = BadgeTone.INFO)
                                if (item.stockQty <= item.minStockQty) {
                                    StatusBadge(label = "LOW STOCK", tone = BadgeTone.WARNING)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.itemName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text(item.materialGrade.ifBlank { item.category }, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricPill("Balance", "${ErpFormatters.qty(item.stockQty)} ${item.uom}", ForestGreen, Modifier.weight(1f))
                        MetricPill("WIP", ErpFormatters.qty(item.wipQty), GvplRoyalBlue, Modifier.weight(1f))
                        MetricPill("Value", ErpFormatters.inrCompact(item.stockQty * item.price), DeepCharcoalInk, Modifier.weight(1.2f))
                    }
                }
            }
        } else if (storeTab == "LOCATIONS") {
            val locations = listOf(
                Triple("Main Store", "Racks: MS-A1, MS-A2, MS-B1 | Consumables, Valves, Hardware", "Final & General Store"),
                Triple("Raw Material", "Racks: RM-A1, RM-B2, RM-C1 | ASTM A105 Bars, CF8M/WCB Castings", "Heat-Traceable Yard"),
                Triple("Final Store", "Racks: FS-01, FS-02, FS-DISPATCH | Tested & Certified Valves", "Dispatch Ready")
            )
            items(locations) { (loc, racks, desc) ->
                val locCount = txns.count { it.location.equals(loc, true) }
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(loc, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = GvplRoyalBlue)
                        }
                        StatusBadge(label = "$locCount Movements", tone = BadgeTone.INFO)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(racks, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                }
            }
        } else {
            if (filteredTxns.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${storeTab.replace("_", " ")} transactions",
                        subtitle = "Log a store movement with Heat/Batch No. and rack location.",
                        actionLabel = "Log Entry",
                        onAction = { showAddTxn = true }
                    )
                }
            } else {
                items(filteredTxns, key = { it.id }) { txn ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(txn.docNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    StatusBadge(label = txn.status)
                                    if (txn.returnable) {
                                        StatusBadge(label = "RETURNABLE", tone = BadgeTone.WARNING)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(txn.itemName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                Text("${txn.location} (${txn.rack}) | Date: ${txn.txnDate}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                            }
                            Row {
                                IconButton(onClick = { editingTxn = txn }) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit store txn", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                }
                                if (session.isAdmin) {
                                    IconButton(onClick = { viewModel.deleteRecord("store_transactions", txn.id, txn.docNo) }) {
                                        Icon(GvplIcons.TrashDelete, contentDescription = "Delete store txn", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = StructuralBorder.copy(alpha = 0.6f))
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("Heat / Batch No.", txn.heatBatchNo, isMono = true)
                        KeyValueLine("Qty / Rate", "${ErpFormatters.qty(txn.qty)} | ${ErpFormatters.inr(txn.price)}", isMono = true)
                        if (txn.poNo.isNotBlank() || txn.prcNo.isNotBlank()) {
                            KeyValueLine("PO / PRC Link", listOf(txn.poNo, txn.prcNo).filter { it.isNotBlank() }.joinToString(" / "), isMono = true)
                        }
                        if (txn.partyName.isNotBlank() || txn.issuedTo.isNotBlank()) {
                            KeyValueLine("Party / Issued To", txn.partyName.ifBlank { txn.issuedTo })
                        }
                    }
                }
            }
        }
    }

    if (showAddTxn || editingTxn != null) {
        val defaultTxnType = when (storeTab) {
            "GRN", "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN", "MANUAL_REJECTION", "OPENING_STOCK", "STOCK_VERIFICATION" -> storeTab
            else -> "GRN"
        }
        val prefix = when (defaultTxnType) {
            "GRN" -> "GI"
            "RM_ISSUE" -> "ISU"
            "TOOL_ISSUE" -> "TIS"
            "OUT_CHALLAN" -> "OCH"
            "MANUAL_REJECTION" -> "REJ"
            else -> "STK"
        }
        val base = editingTxn ?: StoreTxnRecord(
            txnType = defaultTxnType,
            docNo = "$prefix/26-27/${101 + txns.size}",
            txnDate = viewModel.todayStr(),
            itemName = itemsList.firstOrNull()?.itemName ?: "",
            prcNo = prcs.firstOrNull()?.prcNo ?: ""
        )
        StoreTxnFormDialog(
            initial = base,
            itemNames = itemsList.map { it.itemName },
            prcNos = prcs.map { it.prcNo },
            onDismiss = {
                showAddTxn = false
                editingTxn = null
            },
            onSave = {
                viewModel.saveStoreTxn(it)
                showAddTxn = false
                editingTxn = null
            }
        )
    }
}

@Composable
private fun StoreTxnFormDialog(
    initial: StoreTxnRecord,
    itemNames: List<String>,
    prcNos: List<String>,
    onDismiss: () -> Unit,
    onSave: (StoreTxnRecord) -> Unit
) {
    var txnType by remember { mutableStateOf(initial.txnType) }
    var docNo by remember { mutableStateOf(initial.docNo) }
    var txnDate by remember { mutableStateOf(initial.txnDate) }
    var itemName by remember { mutableStateOf(initial.itemName) }
    var partyName by remember { mutableStateOf(initial.partyName) }
    var poNo by remember { mutableStateOf(initial.poNo) }
    var prcNo by remember { mutableStateOf(initial.prcNo) }
    var challanInvNo by remember { mutableStateOf(initial.challanInvNo) }
    var heatBatchNo by remember { mutableStateOf(initial.heatBatchNo) }
    var location by remember { mutableStateOf(initial.location) }
    var rack by remember { mutableStateOf(initial.rack) }
    var qty by remember { mutableStateOf(if (initial.qty == 0.0) "" else initial.qty.toString()) }
    var price by remember { mutableStateOf(if (initial.price == 0.0) "" else initial.price.toString()) }
    var issuedTo by remember { mutableStateOf(initial.issuedTo) }
    var returnable by remember { mutableStateOf(initial.returnable) }
    var status by remember { mutableStateOf(initial.status) }
    var remark by remember { mutableStateOf(initial.remark) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Record Store Transaction" else "Edit Store Transaction",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && itemName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    txnType = txnType,
                    docNo = docNo.trim(),
                    txnDate = txnDate.trim(),
                    itemName = itemName.trim(),
                    partyName = partyName.trim(),
                    poNo = poNo.trim(),
                    prcNo = prcNo.trim(),
                    challanInvNo = challanInvNo.trim(),
                    heatBatchNo = heatBatchNo.trim(),
                    location = location,
                    rack = rack.trim(),
                    qty = qty.toDoubleOrNull() ?: 0.0,
                    price = price.toDoubleOrNull() ?: 0.0,
                    issuedTo = issuedTo.trim(),
                    returnable = returnable,
                    status = status,
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                "Type",
                txnType,
                listOf("GRN", "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN", "MANUAL_REJECTION", "OPENING_STOCK", "STOCK_VERIFICATION"),
                { txnType = it },
                modifier = Modifier.weight(1.1f)
            )
            ErpTextField(docNo, { docNo = it }, "Doc No. *", modifier = Modifier.weight(0.9f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(txnDate, { txnDate = it }, "Date", modifier = Modifier.weight(1f))
            ErpTextField(heatBatchNo, { heatBatchNo = it }, "Heat / Batch No.", modifier = Modifier.weight(1f))
        }
        if (itemNames.isNotEmpty()) {
            ErpDropdownField("Select Item", itemName, itemNames, { itemName = it })
        }
        ErpTextField(itemName, { itemName = it }, "Item Description *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Quantity", modifier = Modifier.weight(1f))
            ErpTextField(price, { price = it }, "Unit Rate (INR)", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Store Location", location, listOf("Main Store", "Raw Material", "Final Store"), { location = it }, modifier = Modifier.weight(1f))
            ErpTextField(rack, { rack = it }, "Rack / Bin", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(poNo, { poNo = it }, "PO No.", modifier = Modifier.weight(1f))
            if (prcNos.isNotEmpty()) {
                ErpDropdownField("PRC Link", prcNo, listOf("") + prcNos, { prcNo = it }, modifier = Modifier.weight(1f))
            } else {
                ErpTextField(prcNo, { prcNo = it }, "PRC No.", modifier = Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(partyName, { partyName = it }, "Supplier / Vendor", modifier = Modifier.weight(1f))
            ErpTextField(challanInvNo, { challanInvNo = it }, "Challan / Inv No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(issuedTo, { issuedTo = it }, "Issued To / Operator", modifier = Modifier.weight(1f))
            ErpDropdownField("Status", status, listOf("COMPLETED", "ISSUED", "PENDING_RETURN", "VERIFIED"), { status = it }, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Returnable Material / Tool", style = MaterialTheme.typography.bodyMedium, color = DeepCharcoalInk)
            Switch(checked = returnable, onCheckedChange = { returnable = it })
        }
        ErpTextField(remark, { remark = it }, "Remarks", singleLine = false, minLines = 2)
    }
}
