package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.ErpDestination
import com.example.data.GvplPurchaseCatalog
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@Composable
fun PurchaseIndentDialog(
    initial: PurchaseDocRecord,
    itemsList: List<ItemRecord>,
    configMasters: List<ConfigMasterRecord> = emptyList(),
    parties: List<PartyRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PurchaseDocRecord) -> Unit
) {
    var docNo by remember { mutableStateOf(initial.docNo) }
    var docDate by remember { mutableStateOf(initial.docDate) }
    var deliveryDate by remember { mutableStateOf(initial.deliveryDate) }
    var itemName by remember { mutableStateOf(initial.itemName) }
    var uom by remember { mutableStateOf(initial.uom.ifBlank { "NOS" }) }
    var qty by remember { mutableStateOf(if (initial.orderQty == 0.0) "" else initial.orderQty.toString()) }
    var status by remember { mutableStateOf(initial.status.ifBlank { "PENDING" }) }
    var remark by remember { mutableStateOf(initial.remark) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemNames = remember(itemsList) { itemsList.map { it.itemName }.distinct().sorted() }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Purchase Indent" else "Edit Indent — ${initial.docNo}",
        confirmLabel = "Save Indent",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val matchedItem = itemsList.firstOrNull { it.itemName.equals(itemName.trim(), ignoreCase = true) }
            val line = PurchaseLineItem(
                id = "ln_1",
                itemType = "Raw Material",
                itemName = itemName.trim(),
                hsnCode = matchedItem?.hsnCode.orEmpty(),
                materialGrade = matchedItem?.materialGrade.orEmpty(),
                uom = uom.ifBlank { "NOS" },
                qty = q,
                rate = matchedItem?.price ?: 0.0,
                gstPercent = matchedItem?.gstPercent?.takeIf { it > 0.0 } ?: 18.0,
                deliveryDate = deliveryDate.trim(),
                remark = remark.trim()
            )
            onSave(
                initial.copy(
                    docType = "INDENT",
                    docNo = docNo.trim(),
                    docDate = docDate.trim(),
                    deliveryDate = deliveryDate.trim(),
                    partyName = initial.partyName.ifBlank { "INTERNAL REQUISITION" },
                    itemName = itemName.trim(),
                    uom = uom.ifBlank { "NOS" },
                    orderQty = q,
                    pendingQty = q,
                    status = status,
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(line)),
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Indent No. *", modifier = Modifier.weight(1f))
            ErpTextField(docDate, { docDate = it }, "Indent Date *", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Search Item Master (Live Stock)",
            selectedValue = itemName,
            options = remember(itemsList) {
                itemsList.sortedBy { it.itemName }.map { it ->
                    SearchableOption(
                        value = it.itemName,
                        label = it.itemName,
                        sublabel = listOf(it.itemCode, it.itemType.replace('_', ' '), it.materialGrade).filter { s -> s.isNotBlank() }.joinToString(" • "),
                        badge = "${ErpFormatters.qty(it.stockQty)} ${it.uom}"
                    )
                }
            },
            onSelect = { chosen ->
                itemName = chosen
                val rec = itemsList.firstOrNull { it.itemName.equals(chosen, ignoreCase = true) }
                if (rec != null && rec.uom.isNotBlank()) uom = rec.uom
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("RAW_MATERIAL", q) },
            testTag = "indent_item_search_picker"
        )
        ErpTextField(itemName, { itemName = it }, "Item Description *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Required Qty *", modifier = Modifier.weight(1f))
            ErpDropdownField("Unit", uom, GvplPurchaseCatalog.PURCHASE_UOM_OPTIONS, { uom = it }, modifier = Modifier.weight(0.9f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(deliveryDate, { deliveryDate = it }, "Required By Date", modifier = Modifier.weight(1f))
            ErpDropdownField("Status", status, listOf("PENDING", "COMPLETED", "CLOSED"), { status = it }, modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "Requisition Remark", singleLine = false, minLines = 2)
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
fun PurchaseRfqFormDialog(
    initial: PurchaseDocRecord,
    parties: List<PartyRecord>,
    itemsList: List<ItemRecord>,
    configMasters: List<ConfigMasterRecord>,
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PurchaseDocRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val initialLines = remember(initial.id, initial.lineItemsText, initial.itemName) {
        GvplPurchaseCatalog.parsePurchaseLineItems(initial)
    }

    var docNo by remember { mutableStateOf(initial.docNo) }
    var docDate by remember { mutableStateOf(initial.docDate) }
    var partyName by remember { mutableStateOf(initial.partyName) }
    var gstin by remember { mutableStateOf(initial.gstin) }
    var indentRefNo by remember { mutableStateOf(initial.indentRefNo) }
    var remark by remember { mutableStateOf(initial.remark) }
    var termsText by remember {
        mutableStateOf(
            initial.termsText.ifBlank { GvplPurchaseCatalog.getDefaultPurchaseTerms(configMasters) }
        )
    }
    var lines by remember { mutableStateOf(initialLines) }

    var showLineEditor by remember { mutableStateOf(false) }
    var editingLineIndex by remember { mutableStateOf<Int?>(null) }
    var showTermsEditor by remember { mutableStateOf(false) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val suppliers = remember(parties) {
        parties.filter { it.partyType != "CUSTOMER" }.map { it.companyName }.distinct().sorted()
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Purchase Enquiry (RFQ)" else "Edit Enquiry — ${initial.docNo}",
        confirmLabel = "Save Enquiry",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && partyName.isNotBlank() && lines.isNotEmpty(),
        onConfirm = {
            val totalQty = lines.sumOf { it.qty }
            onSave(
                initial.copy(
                    docType = "RFQ",
                    docNo = docNo.trim(),
                    docDate = docDate.trim(),
                    partyName = partyName.trim(),
                    gstin = gstin.trim().uppercase(),
                    indentRefNo = indentRefNo.trim(),
                    itemName = GvplPurchaseCatalog.summarizeLineItemName(lines),
                    uom = lines.firstOrNull()?.uom ?: "NOS",
                    orderQty = GvplPurchaseCatalog.round2(totalQty),
                    pendingQty = GvplPurchaseCatalog.round2(totalQty),
                    termsText = termsText.trim(),
                    status = initial.status.ifBlank { "PENDING" },
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(lines),
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "Enquiry No. *", modifier = Modifier.weight(1f))
            ErpTextField(docDate, { docDate = it }, "Enquiry Date *", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Search & Select Supplier",
            selectedValue = partyName,
            options = remember(parties) {
                parties.filter { it.partyType != "CUSTOMER" }.sortedBy { it.companyName }.map { p ->
                    SearchableOption(
                        value = p.companyName,
                        label = p.companyName,
                        sublabel = listOf(p.city, p.gstin).filter { it.isNotBlank() }.joinToString(" • "),
                        badge = p.partyType
                    )
                }
            },
            onSelect = { chosen ->
                partyName = chosen
                val p = parties.firstOrNull { it.companyName.equals(chosen, ignoreCase = true) }
                if (p != null && p.gstin.isNotBlank()) gstin = p.gstin
            },
            allowCustom = true,
            addNewLabel = "+ Add Supplier Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("SUPPLIER", q) },
            testTag = "rfq_supplier_search_picker"
        )
        ErpTextField(partyName, { partyName = it }, "Supplier Name *")
        ErpTextField(indentRefNo, { indentRefNo = it }, "Linked Indent Ref No.")

        HorizontalDivider(color = t.border)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Item Details (${lines.size})", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
            Button(
                onClick = {
                    editingLineIndex = null
                    showLineEditor = true
                },
                modifier = Modifier.heightIn(min = 44.dp).testTag("rfq_add_item_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add RFQ item", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Item", style = MaterialTheme.typography.labelMedium)
            }
        }

        lines.forEachIndexed { idx, line ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${idx + 1}. ${line.itemName}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${line.itemType} | Qty: ${ErpFormatters.qty(line.qty)} ${line.uom}" +
                                if (line.remark.isNotBlank()) " | ${line.remark}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    Row {
                        IconButton(onClick = { editingLineIndex = idx; showLineEditor = true }, modifier = Modifier.size(40.dp)) {
                            Icon(GvplIcons.EditPen, contentDescription = "Edit RFQ line", tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { lines = lines.filterIndexed { i, _ -> i != idx } }, modifier = Modifier.size(40.dp)) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Delete RFQ line", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        ErpTextField(remark, { remark = it }, "Enquiry Remark", singleLine = false, minLines = 2)

        OutlinedButton(
            onClick = { showTermsEditor = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rfq_terms_btn"),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.accentPrimary)
        ) {
            Text("Terms & Conditions (${termsText.lines().count { it.isNotBlank() }} lines)", color = t.accentPrimary)
        }
    }

    if (showLineEditor) {
        val existing = editingLineIndex?.let { lines.getOrNull(it) }
        PurchaseLineItemDialog(
            initial = existing ?: PurchaseLineItem(id = "ln_${lines.size + 1}"),
            itemsList = itemsList,
            isRfqMode = true,
            parties = parties,
            configMasters = configMasters,
            onQuickAddItem = onQuickAddItem,
            onQuickAddConfig = onQuickAddConfig,
            onQuickAddParty = onQuickAddParty,
            onNavigateToCreator = { label, dest, sub ->
                showLineEditor = false
                onNavigateToCreator(label, dest, sub)
            },
            onDismiss = { showLineEditor = false },
            onSave = { savedLine ->
                val idx = editingLineIndex
                lines = if (idx != null && idx in lines.indices) {
                    lines.toMutableList().apply { this[idx] = savedLine }
                } else {
                    lines + savedLine
                }
                showLineEditor = false
            }
        )
    }

    if (showTermsEditor) {
        PurchaseTermsDialog(
            initialTerms = termsText,
            configMasters = configMasters,
            onNavigateToCreator = { label, dest, sub ->
                showTermsEditor = false
                onNavigateToCreator(label, dest, sub)
            },
            onDismiss = { showTermsEditor = false },
            onApply = {
                termsText = it
                showTermsEditor = false
            }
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
            onCreated = { created, _ -> partyName = created },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun RfqQuotationDialog(
    doc: PurchaseDocRecord,
    todayStr: String,
    onDismiss: () -> Unit,
    onSave: (PurchaseDocRecord) -> Unit
) {
    var rate by remember { mutableStateOf(if (doc.rate == 0.0) "" else doc.rate.toString()) }
    var moq by remember { mutableStateOf(doc.moq.toString()) }
    var leadTime by remember { mutableStateOf(doc.leadTimeDays.toString()) }
    var quotNo by remember { mutableStateOf(doc.quotNo) }
    var quotDate by remember { mutableStateOf(doc.quotDate.ifBlank { todayStr }) }
    var deliveryDate by remember { mutableStateOf(doc.deliveryDate.ifBlank { todayStr }) }
    var feasible by remember { mutableStateOf(doc.feasible.ifBlank { "Yes" }) }
    var quotRemark by remember { mutableStateOf(doc.quotRemark) }

    ErpFormDialog(
        title = "Record Quotation — ${doc.docNo}",
        confirmLabel = "Save Quotation",
        onDismiss = onDismiss,
        confirmEnabled = feasible == "No" || (rate.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            val quotedRate = rate.toDoubleOrNull() ?: 0.0
            val existingLines = GvplPurchaseCatalog.parsePurchaseLineItems(doc)
            val updatedLines = existingLines.map { l ->
                l.copy(rate = if (quotedRate > 0.0) quotedRate else l.rate, deliveryDate = deliveryDate.trim())
            }
            val nextStatus = if (feasible == "No") "REJECTED" else "QUOTATION_RECEIVED"
            onSave(
                doc.copy(
                    rate = quotedRate,
                    moq = moq.toDoubleOrNull() ?: 1.0,
                    leadTimeDays = leadTime.toIntOrNull() ?: 7,
                    quotNo = quotNo.trim(),
                    quotDate = quotDate.trim(),
                    deliveryDate = deliveryDate.trim(),
                    feasible = feasible,
                    quotRemark = quotRemark.trim(),
                    status = nextStatus,
                    lineItemsText = if (updatedLines.isNotEmpty()) GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines) else doc.lineItemsText
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(rate, { rate = it }, "Quoted Price (INR) *", modifier = Modifier.weight(1f))
            ErpTextField(moq, { moq = it }, "M.O.Q.", modifier = Modifier.weight(0.8f))
            ErpTextField(leadTime, { leadTime = it }, "Lead Days", modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(quotNo, { quotNo = it }, "Quot. No.", modifier = Modifier.weight(1f))
            ErpTextField(quotDate, { quotDate = it }, "Quot. Date", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(deliveryDate, { deliveryDate = it }, "Delivery Date", modifier = Modifier.weight(1f))
            ErpDropdownField("Feasible", feasible, listOf("Yes", "No"), { feasible = it }, modifier = Modifier.weight(0.9f))
        }
        ErpTextField(quotRemark, { quotRemark = it }, "Quotation Remark", singleLine = false, minLines = 2)
    }
}
