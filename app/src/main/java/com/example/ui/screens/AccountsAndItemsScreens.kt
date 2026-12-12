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
import com.example.data.ItemRecord
import com.example.data.PartyRecord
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
import com.example.viewmodel.ErpViewModel

@Composable
fun AccountMasterScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var partyTypeFilter by remember { mutableStateOf("CUSTOMER") }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingParty by remember { mutableStateOf<PartyRecord?>(null) }

    val filtered = remember(parties, partyTypeFilter, searchQuery) {
        parties.filter {
            (partyTypeFilter == "ALL" || it.partyType == partyTypeFilter) &&
                (searchQuery.isBlank() ||
                    it.companyName.contains(searchQuery, true) ||
                    it.partyCode.contains(searchQuery, true) ||
                    it.gstin.contains(searchQuery, true) ||
                    it.contactPerson.contains(searchQuery, true) ||
                    it.city.contains(searchQuery, true))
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
                    "CUSTOMER" to "Customers (${parties.count { it.partyType == "CUSTOMER" }})",
                    "SUPPLIER" to "Suppliers (${parties.count { it.partyType == "SUPPLIER" }})",
                    "VENDOR" to "Jobwork Vendors (${parties.count { it.partyType == "VENDOR" }})",
                    "ALL" to "All Parties"
                ),
                selectedKey = partyTypeFilter,
                onSelect = { partyTypeFilter = it },
                testTagPrefix = "party"
            )
        }
        item {
            SectionToolbar(
                title = "Account Master (Parties)",
                subtitle = "${filtered.size} synced accounts with GSTIN, PAN & credit terms",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "Add Party",
                onAddClick = { showAddDialog = true },
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_Parties_${partyTypeFilter}",
                        headers = listOf("Code", "Type", "Company Name", "Contact", "Mobile", "WhatsApp", "Email", "GSTIN", "PAN", "Credit Days", "City", "State"),
                        rows = filtered.map {
                            listOf(it.partyCode, it.partyType, it.companyName, it.contactPerson, it.mobile, it.whatsapp, it.email, it.gstin, it.pan, "${it.creditDays}", it.city, it.state)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "party"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No parties in this ledger",
                    subtitle = "Create a new Customer, Supplier, or Jobwork Vendor.",
                    actionLabel = "Add Party",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { party ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(party.partyCode, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = party.partyType, tone = BadgeTone.INFO)
                                StatusBadge(label = "${party.creditDays}d Credit", tone = BadgeTone.NEUTRAL)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(party.companyName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text("${party.contactPerson} | ${party.city}, ${party.state}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        Row {
                            IconButton(
                                onClick = { editingParty = party },
                                modifier = Modifier.testTag("edit_party_${party.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit party", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                            }
                            if (session.isAdmin) {
                                IconButton(
                                    onClick = { viewModel.deleteRecord("parties", party.id, party.companyName) },
                                    modifier = Modifier.testTag("delete_party_${party.id}")
                                ) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Delete party", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = StructuralBorder.copy(alpha = 0.7f))
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("GSTIN / PAN", "${party.gstin} / ${party.pan}", isMono = true)
                    KeyValueLine("Mobile / Email", "${party.mobile} | ${party.email}")
                    if (party.address.isNotBlank()) {
                        KeyValueLine("Address", party.address)
                    }
                }
            }
        }
    }

    if (showAddDialog || editingParty != null) {
        val defaultType = if (partyTypeFilter == "ALL") "CUSTOMER" else partyTypeFilter
        val base = editingParty ?: PartyRecord(
            partyType = defaultType,
            partyCode = "${defaultType.take(3)}-${101 + parties.size}"
        )
        PartyFormDialog(
            initial = base,
            onDismiss = {
                showAddDialog = false
                editingParty = null
            },
            onSave = {
                viewModel.saveParty(it)
                showAddDialog = false
                editingParty = null
            }
        )
    }
}

@Composable
private fun PartyFormDialog(
    initial: PartyRecord,
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    var partyType by remember { mutableStateOf(initial.partyType) }
    var partyCode by remember { mutableStateOf(initial.partyCode) }
    var companyName by remember { mutableStateOf(initial.companyName) }
    var contactPerson by remember { mutableStateOf(initial.contactPerson) }
    var mobile by remember { mutableStateOf(initial.mobile) }
    var whatsapp by remember { mutableStateOf(initial.whatsapp) }
    var email by remember { mutableStateOf(initial.email) }
    var gstin by remember { mutableStateOf(initial.gstin) }
    var pan by remember { mutableStateOf(initial.pan) }
    var creditDays by remember { mutableStateOf(initial.creditDays.toString()) }
    var city by remember { mutableStateOf(initial.city) }
    var state by remember { mutableStateOf(initial.state) }
    var address by remember { mutableStateOf(initial.address) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Party Account" else "Edit Party Account",
        onDismiss = onDismiss,
        confirmEnabled = companyName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    partyType = partyType,
                    partyCode = partyCode.trim(),
                    companyName = companyName.trim(),
                    contactPerson = contactPerson.trim(),
                    mobile = mobile.trim(),
                    whatsapp = whatsapp.trim(),
                    email = email.trim(),
                    gstin = gstin.trim(),
                    pan = pan.trim(),
                    creditDays = creditDays.toIntOrNull() ?: 30,
                    city = city.trim(),
                    state = state.trim(),
                    address = address.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Party Type", partyType, listOf("CUSTOMER", "SUPPLIER", "VENDOR"), { partyType = it }, modifier = Modifier.weight(1f))
            ErpTextField(partyCode, { partyCode = it }, "Party Code", modifier = Modifier.weight(0.8f))
        }
        ErpTextField(companyName, { companyName = it }, "Company Name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(contactPerson, { contactPerson = it }, "Contact Person", modifier = Modifier.weight(1f))
            ErpTextField(creditDays, { creditDays = it }, "Credit Days", modifier = Modifier.weight(0.6f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(mobile, { mobile = it }, "Mobile", modifier = Modifier.weight(1f))
            ErpTextField(whatsapp, { whatsapp = it }, "WhatsApp", modifier = Modifier.weight(1f))
        }
        ErpTextField(email, { email = it }, "Email")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(gstin, { gstin = it }, "GSTIN", modifier = Modifier.weight(1f))
            ErpTextField(pan, { pan = it }, "PAN", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(city, { city = it }, "City", modifier = Modifier.weight(1f))
            ErpTextField(state, { state = it }, "State", modifier = Modifier.weight(1f))
        }
        ErpTextField(address, { address = it }, "Billing / Works Address", singleLine = false, minLines = 2)
    }
}

@Composable
fun ItemMasterScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var typeFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ItemRecord?>(null) }

    val filtered = remember(itemsList, typeFilter, searchQuery) {
        itemsList.filter {
            (typeFilter == "ALL" || it.itemType == typeFilter) &&
                (searchQuery.isBlank() ||
                    it.itemName.contains(searchQuery, true) ||
                    it.itemCode.contains(searchQuery, true) ||
                    it.materialGrade.contains(searchQuery, true) ||
                    it.hsnCode.contains(searchQuery, true) ||
                    it.bomSummary.contains(searchQuery, true))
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
                    "ALL" to "All SKUs (${itemsList.size})",
                    "FINISH_GOODS" to "Finish Goods / BOMs",
                    "RAW_MATERIAL" to "Raw Material",
                    "SEMI_FINISH" to "Semi Finish",
                    "CONSUMABLE" to "Consumable",
                    "PACKING_MATERIAL" to "Packing Material"
                ),
                selectedKey = typeFilter,
                onSelect = { typeFilter = it },
                testTagPrefix = "item"
            )
        }
        item {
            SectionToolbar(
                title = "Item Master & Valve BOMs",
                subtitle = "ASTM material grades, HSN/GST mapping, stock, WIP & BOM part structure",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "Add Item / BOM",
                onAddClick = { showAddDialog = true },
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_Items_BOMs",
                        headers = listOf("Code", "Type", "Item Name", "Category", "Material Grade", "HSN", "GST%", "UOM", "Price", "Stock", "WIP", "Demand", "Net Shortage", "BOM"),
                        rows = filtered.map {
                            listOf(it.itemCode, it.itemType, it.itemName, it.category, it.materialGrade, it.hsnCode, "${it.gstPercent}", it.uom, "${it.price}", "${it.stockQty}", "${it.wipQty}", "${it.demandQty}", "${it.netShortage}", it.bomSummary)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "item"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No items matching filter",
                    subtitle = "Add Finished Valve Assemblies, Raw Material bars/castings, Semi Finish parts, or Packing boxes.",
                    actionLabel = "Add Item",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { item ->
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
                                if (item.netShortage > 0.0) {
                                    StatusBadge(label = "SHORTAGE", tone = BadgeTone.DANGER)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.itemName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text("${item.materialGrade.ifBlank { item.category }} | HSN ${item.hsnCode} (${item.gstPercent}% GST)", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        Row {
                            IconButton(
                                onClick = { editingItem = item },
                                modifier = Modifier.testTag("edit_item_${item.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit item", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                            }
                            if (session.isAdmin) {
                                IconButton(
                                    onClick = { viewModel.deleteRecord("items", item.id, item.itemName) },
                                    modifier = Modifier.testTag("delete_item_${item.id}")
                                ) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Delete item", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPill("Stock", "${ErpFormatters.qty(item.stockQty)} ${item.uom}", ForestGreen, Modifier.weight(1f))
                        MetricPill("WIP", ErpFormatters.qty(item.wipQty), GvplRoyalBlue, Modifier.weight(1f))
                        MetricPill("Demand", ErpFormatters.qty(item.demandQty), DeepCharcoalInk, Modifier.weight(1f))
                        MetricPill("Shortage", ErpFormatters.qty(item.netShortage), if (item.netShortage > 0) MutedCrimson else ForestGreen, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    KeyValueLine("Unit Rate / Weight", "${ErpFormatters.inr(item.price)} | ${item.weightKg} kg", isMono = true)
                    if (item.bomSummary.isNotBlank()) {
                        KeyValueLine("Valve BOM Parts", item.bomSummary)
                    }
                }
            }
        }
    }

    if (showAddDialog || editingItem != null) {
        val base = editingItem ?: ItemRecord(
            itemType = if (typeFilter == "ALL") "FINISH_GOODS" else typeFilter,
            itemCode = "SKU-${101 + itemsList.size}"
        )
        ItemFormDialog(
            initial = base,
            onDismiss = {
                showAddDialog = false
                editingItem = null
            },
            onSave = {
                viewModel.saveItem(it)
                showAddDialog = false
                editingItem = null
            }
        )
    }
}

@Composable
private fun ItemFormDialog(
    initial: ItemRecord,
    onDismiss: () -> Unit,
    onSave: (ItemRecord) -> Unit
) {
    var itemType by remember { mutableStateOf(initial.itemType) }
    var itemCode by remember { mutableStateOf(initial.itemCode) }
    var itemName by remember { mutableStateOf(initial.itemName) }
    var category by remember { mutableStateOf(initial.category) }
    var grade by remember { mutableStateOf(initial.materialGrade) }
    var hsn by remember { mutableStateOf(initial.hsnCode) }
    var gst by remember { mutableStateOf(initial.gstPercent.toString()) }
    var uom by remember { mutableStateOf(initial.uom) }
    var price by remember { mutableStateOf(initial.price.toString()) }
    var weight by remember { mutableStateOf(initial.weightKg.toString()) }
    var stock by remember { mutableStateOf(initial.stockQty.toString()) }
    var wip by remember { mutableStateOf(initial.wipQty.toString()) }
    var demand by remember { mutableStateOf(initial.demandQty.toString()) }
    var bomSummary by remember { mutableStateOf(initial.bomSummary) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Item / BOM" else "Edit Item / BOM",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    itemType = itemType,
                    itemCode = itemCode.trim(),
                    itemName = itemName.trim(),
                    category = category.trim(),
                    materialGrade = grade.trim(),
                    hsnCode = hsn.trim(),
                    gstPercent = gst.toDoubleOrNull() ?: 18.0,
                    uom = uom.trim(),
                    price = price.toDoubleOrNull() ?: 0.0,
                    weightKg = weight.toDoubleOrNull() ?: 0.0,
                    stockQty = stock.toDoubleOrNull() ?: 0.0,
                    wipQty = wip.toDoubleOrNull() ?: 0.0,
                    demandQty = demand.toDoubleOrNull() ?: 0.0,
                    bomSummary = bomSummary.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Item Type", itemType, listOf("FINISH_GOODS", "RAW_MATERIAL", "SEMI_FINISH", "CONSUMABLE", "PACKING_MATERIAL"), { itemType = it }, modifier = Modifier.weight(1.2f))
            ErpTextField(itemCode, { itemCode = it }, "Item Code", modifier = Modifier.weight(0.8f))
        }
        ErpTextField(itemName, { itemName = it }, "Item / Valve Description *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(category, { category = it }, "Category / Group", modifier = Modifier.weight(1f))
            ErpTextField(grade, { grade = it }, "ASTM Grade (e.g. A105)", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(hsn, { hsn = it }, "HSN Code", modifier = Modifier.weight(1f))
            ErpTextField(gst, { gst = it }, "GST %", modifier = Modifier.weight(0.7f))
            ErpDropdownField("UOM", uom, listOf("NOS", "KG", "SET", "MTR", "BOX"), { uom = it }, modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(price, { price = it }, "Rate (INR)", modifier = Modifier.weight(1f))
            ErpTextField(weight, { weight = it }, "Unit Wt (kg)", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(stock, { stock = it }, "Stock Qty", modifier = Modifier.weight(1f))
            ErpTextField(wip, { wip = it }, "WIP Qty", modifier = Modifier.weight(1f))
            ErpTextField(demand, { demand = it }, "Demand Qty", modifier = Modifier.weight(1f))
        }
        ErpTextField(bomSummary, { bomSummary = it }, "BOM Breakdown (Valve Body + Trim + Studs + Gasket)", singleLine = false, minLines = 2)
    }
}
