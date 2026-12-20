package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.GvplPurchaseCatalog
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.KeyValueLine
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.TabularNumberStyle

@Composable
fun PurchaseOrderFormDialog(
    initial: PurchaseDocRecord,
    company: CompanyInfo,
    parties: List<PartyRecord>,
    itemsList: List<ItemRecord>,
    configMasters: List<ConfigMasterRecord>,
    onQuickAddParty: (PartyRecord) -> Unit,
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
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
    var refNo by remember { mutableStateOf(initial.refNo) }
    var refDate by remember { mutableStateOf(initial.refDate) }
    var indentRefNo by remember { mutableStateOf(initial.indentRefNo) }
    var deliveryDate by remember { mutableStateOf(initial.deliveryDate) }
    var deliveryAddress by remember {
        mutableStateOf(
            initial.deliveryAddress.ifBlank {
                company.deliveryAddress.ifBlank { GvplPurchaseCatalog.DEFAULT_DELIVERY_ADDRESS }
            }
        )
    }
    var deliveryPincode by remember {
        mutableStateOf(
            initial.deliveryPincode.ifBlank {
                company.deliveryPincode.ifBlank { GvplPurchaseCatalog.DEFAULT_DELIVERY_PINCODE }
            }
        )
    }
    var status by remember { mutableStateOf(initial.status.ifBlank { "PENDING" }) }
    var tcsPercentText by remember { mutableStateOf(if (initial.tcsPercent == 0.0) "0" else initial.tcsPercent.toString()) }
    var tdsPercentText by remember { mutableStateOf(if (initial.tdsPercent == 0.0) "0" else initial.tdsPercent.toString()) }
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
    var quickPartyType by remember { mutableStateOf<String?>(null) }

    val matchedParty = remember(parties, partyName) {
        parties.firstOrNull { it.companyName.equals(partyName.trim(), ignoreCase = true) }
    }
    val isInterstate = remember(company.gstin, gstin, matchedParty?.state) {
        GvplPurchaseCatalog.isInterstateTransaction(company.gstin, gstin, matchedParty?.state)
    }
    val tcsPct = tcsPercentText.toDoubleOrNull() ?: 0.0
    val tdsPct = tdsPercentText.toDoubleOrNull() ?: 0.0
    val totals = remember(lines, isInterstate, tcsPct, tdsPct) {
        GvplPurchaseCatalog.calculatePurchaseTotals(lines, isInterstate, tcsPct, tdsPct)
    }

    val partyOptions = remember(parties) {
        parties.map { it.companyName }.distinct().sorted()
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add Purchase Order" else "Edit Purchase Order — ${initial.docNo}",
        confirmLabel = "Save PO",
        onDismiss = onDismiss,
        confirmEnabled = docNo.isNotBlank() && partyName.isNotBlank() && lines.isNotEmpty(),
        onConfirm = {
            val serialized = GvplPurchaseCatalog.serializePurchaseLineItems(lines)
            val effectiveDelDate = deliveryDate.trim().ifBlank { lines.firstOrNull()?.deliveryDate.orEmpty() }
            onSave(
                initial.copy(
                    docType = "PO",
                    docNo = docNo.trim(),
                    docDate = docDate.trim(),
                    deliveryDate = effectiveDelDate,
                    partyName = partyName.trim(),
                    gstin = gstin.trim().uppercase(),
                    refNo = refNo.trim(),
                    refDate = refDate.trim(),
                    indentRefNo = indentRefNo.trim(),
                    deliveryAddress = deliveryAddress.trim(),
                    deliveryPincode = deliveryPincode.trim(),
                    itemName = GvplPurchaseCatalog.summarizeLineItemName(lines),
                    uom = lines.firstOrNull()?.uom ?: "NOS",
                    orderQty = totals.totalQty,
                    receiveQty = totals.totalReceiveQty,
                    pendingQty = totals.totalPendingQty,
                    rate = lines.firstOrNull()?.rate ?: 0.0,
                    discount = totals.discountTotal,
                    cgstPercent = totals.effectiveCgstPercent,
                    sgstPercent = totals.effectiveSgstPercent,
                    igstPercent = totals.effectiveIgstPercent,
                    tcsPercent = totals.tcsPercent,
                    tcsAmount = totals.tcsAmount,
                    tdsPercent = totals.tdsPercent,
                    tdsAmount = totals.tdsAmount,
                    roundOff = totals.roundOff,
                    subTotal = totals.subTotal,
                    netAmount = totals.netAmount,
                    termsText = termsText.trim(),
                    status = status,
                    lineItemsText = serialized,
                    remark = remark.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "PO No. *", modifier = Modifier.weight(1f))
            ErpTextField(docDate, { docDate = it }, "PO Date *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(refNo, { refNo = it }, "Ref. No.", modifier = Modifier.weight(1f))
            ErpTextField(refDate, { refDate = it }, "Ref. Date", modifier = Modifier.weight(1f))
        }

        // Supplier selection + inline + Supplier / + Customer quick create
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Party / Supplier *",
                style = MaterialTheme.typography.labelLarge,
                color = t.textPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { quickPartyType = "SUPPLIER" },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("po_quick_add_supplier"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Text("+ Supplier", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                }
                OutlinedButton(
                    onClick = { quickPartyType = "CUSTOMER" },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("po_quick_add_customer"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Text("+ Customer", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                }
            }
        }
        ErpSearchableDropdownField(
            label = "Search & Select Party (Auto-fills GSTIN)",
            selectedValue = partyName,
            options = remember(parties) {
                parties.sortedBy { it.companyName }.map { p ->
                    SearchableOption(
                        value = p.companyName,
                        label = p.companyName,
                        sublabel = listOf(p.partyType, p.city, p.gstin).filter { it.isNotBlank() }.joinToString(" • "),
                        badge = p.state.ifBlank { p.partyType }
                    )
                }
            },
            onSelect = { chosen ->
                partyName = chosen
                val p = parties.firstOrNull { it.companyName.equals(chosen, ignoreCase = true) }
                if (p != null) {
                    if (p.gstin.isNotBlank()) gstin = p.gstin
                    val taxDefaults = ErpValidation.resolvePartyTaxDefaults(p)
                    tdsPercentText = if (taxDefaults.tdsApplicable && taxDefaults.tdsPercent > 0.0) taxDefaults.tdsPercent.toString() else "0"
                    tcsPercentText = if (taxDefaults.tcsApplicable && taxDefaults.tcsPercent > 0.0) taxDefaults.tcsPercent.toString() else "0"
                }
            },
            allowCustom = true,
            addNewLabel = "+ Add Supplier Inline",
            onAddNewWithQuery = { _ -> quickPartyType = "SUPPLIER" },
            testTag = "po_party_search_picker"
        )
        ErpTextField(partyName, { partyName = it }, "Party / Supplier Name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ErpTextField(gstin, { gstin = it.uppercase() }, "Supplier GSTIN", modifier = Modifier.weight(1.2f))
            StatusBadge(
                label = if (isInterstate) "IGST Interstate" else "CGST + SGST (GJ)",
                tone = if (isInterstate) BadgeTone.WARNING else BadgeTone.INFO
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(indentRefNo, { indentRefNo = it }, "Indent / Enq. Ref", modifier = Modifier.weight(1f))
            ErpDropdownField(
                label = "PO Status",
                selectedValue = status,
                options = if (status in listOf("APPROVED", "COMPLETED")) listOf("PENDING", "APPROVED", "COMPLETED", "SHORT_CLOSE") else listOf("PENDING", "SHORT_CLOSE"),
                onSelect = { status = it },
                modifier = Modifier.weight(1f)
            )
        }
        ErpTextField(deliveryAddress, { deliveryAddress = it }, "Delivery Address", singleLine = false, minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(deliveryPincode, { deliveryPincode = it }, "Delivery Pincode", modifier = Modifier.weight(0.9f))
            ErpTextField(deliveryDate, { deliveryDate = it }, "Expected Delivery", modifier = Modifier.weight(1.1f))
        }

        HorizontalDivider(color = t.border)

        // Multi-item section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Order Items (${lines.size})",
                style = MaterialTheme.typography.titleMedium,
                color = t.textPrimary
            )
            Button(
                onClick = {
                    editingLineIndex = null
                    showLineEditor = true
                },
                modifier = Modifier.heightIn(min = 44.dp).testTag("po_add_item_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add item", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Item", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (lines.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tap '+ Add Item' to add one or more items with HSN, Grade, Qty, Rate, Discount & GST.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            lines.forEachIndexed { idx, line ->
                val calc = GvplPurchaseCatalog.calculateLineAmounts(line, isInterstate)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${line.itemName}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        editingLineIndex = idx
                                        showLineEditor = true
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit line item", tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { lines = lines.filterIndexed { i, _ -> i != idx } },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Remove line item", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Text(
                            text = "HSN: ${line.hsnCode.ifBlank { "-" }} | Grade: ${line.materialGrade.ifBlank { "-" }} | ${ErpFormatters.qty(line.qty)} ${line.uom} × ${ErpFormatters.inr(line.rate)} | GST ${line.gstPercent}%",
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = t.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (line.remark.isNotBlank()) "Note: ${line.remark}" else "Deliv: ${line.deliveryDate.ifBlank { "-" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textMeta
                            )
                            Text(
                                text = "Taxable: ${ErpFormatters.inr(calc.taxableAmount)}",
                                style = MaterialTheme.typography.labelMedium.merge(TabularNumberStyle),
                                color = t.accentPrimary
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = t.border)

        // TCS / TDS + Live Summary Card
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(tcsPercentText, { tcsPercentText = it }, "TCS %", modifier = Modifier.weight(1f))
            ErpTextField(tdsPercentText, { tdsPercentText = it }, "TDS %", modifier = Modifier.weight(1f))
        }
        matchedParty?.let { mp ->
            val resolved = ErpValidation.resolvePartyTaxDefaults(mp)
            Text(
                text = "Party Settings (${resolved.ledgerGroup}): TDS ${if (resolved.tdsApplicable) "${resolved.tdsPercent}%" else "Off"} • TCS ${if (resolved.tcsApplicable) "${resolved.tcsPercent}%" else "Off"}",
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
        }

        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.accentContainer,
            border = BorderStroke(1.dp, t.accentBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                KeyValueLine("Sub Total (Taxable)", ErpFormatters.inr(totals.subTotal), isMono = true)
                if (isInterstate) {
                    KeyValueLine("IGST (${totals.effectiveIgstPercent}%)", ErpFormatters.inr(totals.igstTotal), isMono = true)
                } else {
                    KeyValueLine("CGST (${totals.effectiveCgstPercent}%)", ErpFormatters.inr(totals.cgstTotal), isMono = true)
                    KeyValueLine("SGST (${totals.effectiveSgstPercent}%)", ErpFormatters.inr(totals.sgstTotal), isMono = true)
                }
                if (totals.tcsAmount > 0.0) KeyValueLine("TCS (+)", ErpFormatters.inr(totals.tcsAmount), isMono = true)
                if (totals.tdsAmount > 0.0) KeyValueLine("TDS (-)", "-${ErpFormatters.inr(totals.tdsAmount)}", isMono = true)
                KeyValueLine("Round Off", ErpFormatters.inr(totals.roundOff), isMono = true)
                HorizontalDivider(color = t.accentBorder, modifier = Modifier.padding(vertical = 3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Grand Total", style = MaterialTheme.typography.titleMedium, color = t.accentPrimary)
                    Text(
                        text = ErpFormatters.inr(totals.netAmount),
                        style = MaterialTheme.typography.titleMedium.merge(MonoCodeStyle).copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                }
                Text(
                    text = "In Words: ${totals.amountInWords}",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
        }

        ErpTextField(remark, { remark = it }, "Order Note / Remarks", singleLine = false, minLines = 2)

        OutlinedButton(
            onClick = { showTermsEditor = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("po_terms_btn"),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.accentPrimary)
        ) {
            Text("Terms & Conditions (${termsText.lines().count { it.isNotBlank() }} lines)", color = t.accentPrimary)
        }
    }

    if (showLineEditor) {
        val existing = editingLineIndex?.let { lines.getOrNull(it) }
        PurchaseLineItemDialog(
            initial = existing ?: PurchaseLineItem(
                id = "ln_${lines.size + 1}",
                deliveryDate = deliveryDate
            ),
            itemsList = itemsList,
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

    if (quickPartyType != null) {
        QuickAddPartyDialog(
            partyType = quickPartyType!!,
            onDismiss = { quickPartyType = null },
            onSave = { newParty ->
                onQuickAddParty(newParty)
                partyName = newParty.companyName
                if (newParty.gstin.isNotBlank()) gstin = newParty.gstin
                val taxDefaults = ErpValidation.resolvePartyTaxDefaults(newParty)
                tdsPercentText = if (taxDefaults.tdsApplicable && taxDefaults.tdsPercent > 0.0) taxDefaults.tdsPercent.toString() else "0"
                tcsPercentText = if (taxDefaults.tcsApplicable && taxDefaults.tcsPercent > 0.0) taxDefaults.tcsPercent.toString() else "0"
                quickPartyType = null
            }
        )
    }
}

@Composable
fun PurchaseLineItemDialog(
    initial: PurchaseLineItem,
    itemsList: List<ItemRecord>,
    isRfqMode: Boolean = false,
    parties: List<PartyRecord> = emptyList(),
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PurchaseLineItem) -> Unit
) {
    var itemType by remember { mutableStateOf(initial.itemType.ifBlank { "Raw Material" }) }
    var itemName by remember { mutableStateOf(initial.itemName) }
    var hsnCode by remember { mutableStateOf(initial.hsnCode) }
    var materialGrade by remember { mutableStateOf(initial.materialGrade) }
    var uom by remember { mutableStateOf(initial.uom.ifBlank { "NOS" }) }
    var qty by remember { mutableStateOf(if (initial.qty == 0.0) "" else initial.qty.toString()) }
    var rate by remember { mutableStateOf(if (initial.rate == 0.0) "" else initial.rate.toString()) }
    var discountPct by remember { mutableStateOf(if (initial.discountPercent == 0.0) "0" else initial.discountPercent.toString()) }
    var gstPct by remember { mutableStateOf(initial.gstPercent.toString()) }
    var deliveryDate by remember { mutableStateOf(initial.deliveryDate) }
    var remark by remember { mutableStateOf(initial.remark) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemNames = remember(itemsList) { itemsList.map { it.itemName }.distinct().sorted() }
    val hsnOptions = remember(configMasters) {
        configMasters.filter { it.masterType == "HSN" && (it.code.isNotBlank() || it.name.isNotBlank()) }.map { c ->
            val hsnVal = c.code.ifBlank { c.name }
            val isInv = c.numericC > c.numericA && kotlin.math.abs((c.numericA + c.numericB) - c.numericC) < 0.01
            val igst = if (isInv) c.numericC else c.numericA
            val desc = c.details.ifBlank { c.name }
            SearchableOption(hsnVal, if (desc.isNotBlank() && desc != hsnVal) "$hsnVal - $desc" else hsnVal, c.subtitle.ifBlank { "GST $igst%" }, "${igst.toInt()}%")
        }
    }
    val gradeOptions = remember(configMasters) {
        configMasters.filter { it.masterType == "MATERIAL_GRADE" && it.name.isNotBlank() }.map { c ->
            SearchableOption(c.name, c.name, c.subtitle.ifBlank { c.category }, c.code)
        }
    }

    ErpFormDialog(
        title = if (initial.itemName.isBlank()) "Add Order Item" else "Edit Order Item",
        confirmLabel = "Add Item",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && (qty.toDoubleOrNull() ?: 0.0) > 0.0,
        onConfirm = {
            onSave(
                initial.copy(
                    itemType = itemType,
                    itemName = itemName.trim(),
                    hsnCode = hsnCode.trim(),
                    materialGrade = materialGrade.trim(),
                    uom = uom.trim().ifBlank { "NOS" },
                    qty = qty.toDoubleOrNull() ?: 0.0,
                    rate = rate.toDoubleOrNull() ?: 0.0,
                    discountPercent = discountPct.toDoubleOrNull() ?: 0.0,
                    gstPercent = gstPct.toDoubleOrNull() ?: 18.0,
                    deliveryDate = deliveryDate.trim(),
                    remark = remark.trim()
                )
            )
        }
    ) {
        ErpDropdownField("Item Type", itemType, GvplPurchaseCatalog.PURCHASE_ITEM_TYPES, { itemType = it })
        ErpSearchableDropdownField(
            label = "Search Item Master (Live Stock & Auto-fill)",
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
                if (rec != null) {
                    if (rec.hsnCode.isNotBlank()) hsnCode = rec.hsnCode
                    if (rec.materialGrade.isNotBlank()) materialGrade = rec.materialGrade
                    if (rec.uom.isNotBlank()) uom = rec.uom
                    if (rec.gstPercent > 0.0) gstPct = rec.gstPercent.toString()
                    if (rec.price > 0.0 && rate.isBlank()) rate = rec.price.toString()
                    itemType = when (rec.itemType) {
                        "RAW_MATERIAL" -> "Raw Material"
                        "SEMI_FINISH" -> "Semi Finish"
                        "CONSUMABLE" -> "Consumables"
                        "PACKING_MATERIAL" -> "Packing Material"
                        "FINISH_GOODS" -> "Finish Goods"
                        else -> itemType
                    }
                }
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q ->
                val defaultType = when {
                    itemType.contains("Semi", true) -> "SEMI_FINISH"
                    itemType.contains("Consum", true) -> "CONSUMABLE"
                    itemType.contains("Pack", true) -> "PACKING_MATERIAL"
                    itemType.contains("Finish", true) -> "FINISH_GOODS"
                    else -> "RAW_MATERIAL"
                }
                quickTarget = QuickAddTarget.SubItem(defaultType, q)
            },
            testTag = "po_item_search_picker"
        )
        ErpTextField(itemName, { itemName = it }, "Item Description *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Qty *", modifier = Modifier.weight(1f))
            ErpDropdownField("Unit", uom, GvplPurchaseCatalog.PURCHASE_UOM_OPTIONS, { uom = it }, modifier = Modifier.weight(0.9f))
        }
        if (!isRfqMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(rate, { rate = it }, "Price / Rate (INR)", modifier = Modifier.weight(1f))
                ErpTextField(discountPct, { discountPct = it }, "Disc. %", modifier = Modifier.weight(0.8f))
                ErpTextField(gstPct, { gstPct = it }, "GST %", modifier = Modifier.weight(0.8f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField(
                    label = "HSN Code",
                    selectedValue = hsnCode,
                    options = hsnOptions,
                    onSelect = { chosen ->
                        hsnCode = chosen
                        configMasters.firstOrNull { it.masterType == "HSN" && (it.code.equals(chosen, true) || it.name.equals(chosen, true)) }
                            ?.takeIf { it.numericA > 0.0 }?.let { gstPct = it.numericA.toString() }
                    },
                    allowCustom = true,
                    addNewLabel = "+ Add HSN Code",
                    onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Hsn(q) },
                    modifier = Modifier.weight(1f),
                    testTag = "po_line_hsn_picker"
                )
                ErpSearchableDropdownField(
                    label = "Material Grade",
                    selectedValue = materialGrade,
                    options = gradeOptions,
                    onSelect = { materialGrade = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Material Grade",
                    onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.MaterialGrade(q) },
                    modifier = Modifier.weight(1f),
                    testTag = "po_line_grade_picker"
                )
            }
            ErpTextField(deliveryDate, { deliveryDate = it }, "Item Delivery Date (DD-MM-YYYY)")
        }
        ErpTextField(remark, { remark = it }, "Item Note / Remark")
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
            onCreated = { created, createdGst ->
                when (target) {
                    is QuickAddTarget.SubItem -> itemName = created
                    is QuickAddTarget.Hsn -> {
                        hsnCode = created
                        if (createdGst != null && createdGst > 0.0) gstPct = createdGst.toString()
                    }
                    is QuickAddTarget.MaterialGrade -> materialGrade = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }
}

@Composable
fun PurchaseTermsDialog(
    initialTerms: String,
    configMasters: List<ConfigMasterRecord>,
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    var text by remember { mutableStateOf(initialTerms) }

    ErpFormDialog(
        title = "Terms & Conditions",
        confirmLabel = "Apply Terms",
        onDismiss = onDismiss,
        onConfirm = { onApply(text.trim()) }
    ) {
        OutlinedButton(
            onClick = { text = GvplPurchaseCatalog.getDefaultPurchaseTerms(configMasters) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.accentPrimary)
        ) {
            Text("Load Default Purchase Terms from Configuration", color = t.accentPrimary)
        }
        OutlinedButton(
            onClick = { onNavigateToCreator("Purchase Terms", ErpDestination.CONFIGURATION, "TERMS") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.border)
        ) {
            Text("+ Add / Edit Terms in Configuration", color = t.textPrimary)
        }
        ErpTextField(
            value = text,
            onValueChange = { text = it },
            label = "Terms & Conditions (printed on PO PDF)",
            singleLine = false,
            minLines = 6
        )
    }
}

@Composable
private fun QuickAddPartyDialog(
    partyType: String,
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    var companyName by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var contactPerson by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Rajkot") }
    var state by remember { mutableStateOf("Gujarat") }
    var address by remember { mutableStateOf("") }

    ErpFormDialog(
        title = "Quick Add ${if (partyType == "CUSTOMER") "Customer" else "Supplier"}",
        confirmLabel = "Save & Select",
        onDismiss = onDismiss,
        confirmEnabled = companyName.isNotBlank(),
        onConfirm = {
            onSave(
                PartyRecord(
                    partyType = partyType,
                    partyCode = "${if (partyType == "CUSTOMER") "C" else "S"}-${(100..999).random()}",
                    companyName = companyName.trim().uppercase(),
                    gstin = gstin.trim().uppercase(),
                    contactPerson = contactPerson.trim(),
                    mobile = mobile.trim(),
                    city = city.trim(),
                    state = state.trim(),
                    country = "India",
                    address = address.trim(),
                    active = true
                )
            )
        }
    ) {
        ErpTextField(companyName, { companyName = it }, "Company Name *")
        ErpTextField(gstin, { gstin = it.uppercase() }, "GSTIN (e.g. 24...)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(contactPerson, { contactPerson = it }, "Contact Person", modifier = Modifier.weight(1f))
            ErpTextField(mobile, { mobile = it }, "Mobile", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(city, { city = it }, "City", modifier = Modifier.weight(1f))
            ErpTextField(state, { state = it }, "State", modifier = Modifier.weight(1f))
        }
        ErpTextField(address, { address = it }, "Address", singleLine = false, minLines = 2)
    }
}

@Composable
fun PoReceiveQtyDialog(
    doc: PurchaseDocRecord,
    companyGstin: String,
    onDismiss: () -> Unit,
    onSave: (PurchaseDocRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val initialLines = remember(doc.id, doc.lineItemsText) { GvplPurchaseCatalog.parsePurchaseLineItems(doc) }
    var receiveInputs by remember(initialLines) {
        mutableStateOf(initialLines.map { it.receiveQty.toString() })
    }

    ErpFormDialog(
        title = "Update Receive Qty — ${doc.docNo}",
        confirmLabel = "Update Receipt",
        onDismiss = onDismiss,
        onConfirm = {
            val updatedLines = initialLines.mapIndexed { idx, line ->
                val v = (receiveInputs.getOrNull(idx)?.toDoubleOrNull() ?: line.receiveQty)
                    .coerceIn(0.0, line.qty)
                line.copy(receiveQty = GvplPurchaseCatalog.round2(v))
            }
            val isInterstate = GvplPurchaseCatalog.isInterstateTransaction(companyGstin, doc.gstin)
            val totals = GvplPurchaseCatalog.calculatePurchaseTotals(updatedLines, isInterstate, doc.tcsPercent, doc.tdsPercent)
            val allReceived = updatedLines.isNotEmpty() && updatedLines.all { it.receiveQty >= it.qty }
            val nextStatus = when {
                allReceived -> "COMPLETED"
                doc.status == "COMPLETED" -> "APPROVED"
                else -> doc.status
            }
            onSave(
                doc.copy(
                    receiveQty = totals.totalReceiveQty,
                    pendingQty = totals.totalPendingQty,
                    status = nextStatus,
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines)
                )
            )
        }
    ) {
        OutlinedButton(
            onClick = { receiveInputs = initialLines.map { it.qty.toString() } },
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.successInk)
        ) {
            Text("Mark All Items Fully Received", color = t.successInk)
        }
        initialLines.forEachIndexed { idx, line ->
            val currentVal = receiveInputs.getOrNull(idx) ?: "0"
            val entered = (currentVal.toDoubleOrNull() ?: 0.0).coerceIn(0.0, line.qty)
            val pending = (line.qty - entered).coerceAtLeast(0.0)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${idx + 1}. ${line.itemName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = t.textPrimary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ErpTextField(
                            value = currentVal,
                            onValueChange = { nv ->
                                receiveInputs = receiveInputs.toMutableList().apply { this[idx] = nv }
                            },
                            label = "Receive Qty (Order: ${ErpFormatters.qty(line.qty)} ${line.uom})",
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(
                            label = if (pending <= 0.0) "FULL" else "Pend: ${ErpFormatters.qty(pending)}",
                            tone = if (pending <= 0.0) BadgeTone.SUCCESS else BadgeTone.WARNING
                        )
                    }
                }
            }
        }
    }
}
