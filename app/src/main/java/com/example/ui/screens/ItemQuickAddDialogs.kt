package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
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
import com.example.data.BomLine
import com.example.data.BomSerializer
import com.example.data.ConfigMasterRecord
import com.example.data.GvplItemCatalog
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

sealed interface QuickAddTarget {
    data class ItemCategory(val suggestedParent: String = "NA") : QuickAddTarget
    data object ProductGroup : QuickAddTarget
    data class SubItem(val defaultItemType: String = "SEMI_FINISH") : QuickAddTarget
    data object Customer : QuickAddTarget
    data object MaterialGrade : QuickAddTarget
    data object Hsn : QuickAddTarget
    data object Uom : QuickAddTarget
    data object MfgStatus : QuickAddTarget
    data object PackingType : QuickAddTarget
    data object ScrapGroup : QuickAddTarget
}

@Composable
fun QuickAddMasterDialog(
    target: QuickAddTarget,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord>,
    allParties: List<PartyRecord>,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onCreated: (createdValue: String, gstPercent: Double?) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var name by remember(target) { mutableStateOf("") }
    var code by remember(target) {
        mutableStateOf(
            when (target) {
                is QuickAddTarget.ItemCategory -> "CAT-${101 + allConfigs.count { it.masterType == "ITEM_CATEGORY" }}"
                else -> ""
            }
        )
    }
    var secondary by remember(target) {
        mutableStateOf(
            when (target) {
                is QuickAddTarget.ItemCategory -> target.suggestedParent.ifBlank { "NA" }
                QuickAddTarget.MaterialGrade -> allConfigs.firstOrNull { it.masterType == "SCRAP_GROUP" }?.name ?: "Scrap & Waste"
                QuickAddTarget.Customer -> "CUSTOMER"
                else -> ""
            }
        )
    }
    var subItemType by remember(target) {
        mutableStateOf(if (target is QuickAddTarget.SubItem) target.defaultItemType else "SEMI_FINISH")
    }
    var extraA by remember(target) {
        mutableStateOf(
            when (target) {
                is QuickAddTarget.ItemCategory -> "No"
                QuickAddTarget.ScrapGroup -> "KGS"
                else -> ""
            }
        )
    }
    var extraB by remember(target) {
        mutableStateOf(
            if (target is QuickAddTarget.SubItem && target.defaultItemType == "RAW_MATERIAL") "KGS" else "NOS"
        )
    }
    var extraC by remember(target) { mutableStateOf("") }
    var gstText by remember(target) { mutableStateOf("18") }
    var priceText by remember(target) { mutableStateOf("0") }
    var flagA by remember(target) { mutableStateOf(false) }
    var flagB by remember(target) { mutableStateOf(false) }
    var notes by remember(target) { mutableStateOf("") }

    val categories = remember(allConfigs) {
        allConfigs.filter { it.masterType == "ITEM_CATEGORY" }
            .distinctBy { it.name.lowercase() }
            .sortedBy { it.name.lowercase() }
    }
    val scrapGroups = remember(allConfigs) {
        (listOf(SearchableOption("Scrap & Waste", "Scrap & Waste", "Default")) +
            allConfigs.filter { it.masterType == "SCRAP_GROUP" && !it.name.equals("Scrap & Waste", true) }
                .distinctBy { it.name.lowercase() }
                .map { SearchableOption(it.name, it.name, it.symbol) })
    }
    val uomList = remember(allConfigs) {
        (GvplItemCatalog.defaultUnits + allConfigs.filter { it.masterType == "UOM" }.map { it.name })
            .distinctBy { it.lowercase() }
    }
    val hsnList = remember(allConfigs) {
        allConfigs.filter { it.masterType == "HSN" && it.code.isNotBlank() }
    }

    val dialogTitle = when (target) {
        is QuickAddTarget.ItemCategory -> "Quick Add Item Category"
        QuickAddTarget.ProductGroup -> "Quick Add Product Group"
        is QuickAddTarget.SubItem -> "Quick Add Valve Sub-Item"
        QuickAddTarget.Customer -> "Quick Add Customer / Lead"
        QuickAddTarget.MaterialGrade -> "Quick Add Material Grade"
        QuickAddTarget.Hsn -> "Quick Add HSN Code"
        QuickAddTarget.Uom -> "Quick Add UOM (Cloud)"
        QuickAddTarget.MfgStatus -> "Quick Add MFG Status (Cloud)"
        QuickAddTarget.PackingType -> "Quick Add Packing Type (Cloud)"
        QuickAddTarget.ScrapGroup -> "Quick Add Scrap Group"
    }

    val canConfirm = when (target) {
        is QuickAddTarget.ItemCategory -> name.isNotBlank() && code.isNotBlank()
        QuickAddTarget.Hsn -> code.isNotBlank()
        QuickAddTarget.MaterialGrade -> name.isNotBlank() && secondary.isNotBlank()
        else -> name.isNotBlank()
    }

    ErpFormDialog(
        title = dialogTitle,
        confirmLabel = "Save & Select",
        onDismiss = onDismiss,
        confirmEnabled = canConfirm,
        onConfirm = {
            when (target) {
                is QuickAddTarget.ItemCategory -> {
                    val clean = name.trim()
                    val existing = categories.firstOrNull { it.name.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.name, null)
                    } else {
                        onSaveConfig(
                            ConfigMasterRecord(
                                masterType = "ITEM_CATEGORY",
                                code = code.trim().uppercase(),
                                name = clean,
                                parentGroup = secondary.trim().ifBlank { "NA" },
                                flagA = flagA,
                                flagB = flagB,
                                effectIn = extraA.ifBlank { "No" },
                                details = notes.trim(),
                                status = "ACTIVE"
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                QuickAddTarget.ProductGroup -> {
                    val clean = name.trim()
                    val existing = allItems.firstOrNull { it.itemType == "PRODUCT_GROUP" && it.itemName.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.itemName, null)
                    } else {
                        onSaveItem(
                            ItemRecord(
                                itemType = "PRODUCT_GROUP",
                                itemCode = "PG-${101 + allItems.count { it.itemType == "PRODUCT_GROUP" }}",
                                itemName = clean,
                                category = "Product Group",
                                uom = "SET",
                                remark = notes.trim()
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                is QuickAddTarget.SubItem -> {
                    val clean = name.trim()
                    val existing = allItems.firstOrNull { it.itemName.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.itemName, null)
                    } else {
                        val fallbackCat = when (subItemType) {
                            "RAW_MATERIAL" -> "Raw Material"
                            "CONSUMABLE" -> "Consumable"
                            "PACKING_MATERIAL" -> "Packing Material"
                            else -> "Semi Finish"
                        }
                        onSaveItem(
                            ItemRecord(
                                itemType = subItemType,
                                itemCode = code.trim().uppercase(),
                                itemName = clean,
                                category = secondary.trim().ifBlank { fallbackCat },
                                materialGrade = extraA.trim(),
                                uom = extraB.trim().ifBlank { "NOS" },
                                hsnCode = extraC.trim(),
                                gstPercent = gstText.toDoubleOrNull() ?: 18.0,
                                price = priceText.toDoubleOrNull() ?: 0.0,
                                mfgStatus = if (subItemType == "SEMI_FINISH") "Regular" else "",
                                remark = notes.trim()
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                QuickAddTarget.Customer -> {
                    val clean = name.trim()
                    val existing = allParties.firstOrNull { it.companyName.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.companyName, null)
                    } else {
                        onSaveParty(
                            PartyRecord(
                                partyType = if (secondary == "LEAD") "LEAD" else "CUSTOMER",
                                companyName = clean,
                                city = extraA.trim().ifBlank { "Rajkot" },
                                mobile = extraB.trim(),
                                gstin = extraC.trim().uppercase(),
                                currency = "INR",
                                country = "India",
                                state = "Gujarat",
                                active = true
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                QuickAddTarget.MaterialGrade -> {
                    val clean = name.trim()
                    onSaveConfig(
                        ConfigMasterRecord(
                            masterType = "MATERIAL_GRADE",
                            code = clean.replace(Regex("[^A-Za-z0-9]"), "").take(14).uppercase(),
                            name = clean,
                            parentGroup = secondary.trim().ifBlank { "Scrap & Waste" },
                            colorCode = extraA.trim().uppercase(),
                            status = "ACTIVE"
                        )
                    )
                    onCreated(clean, null)
                }
                QuickAddTarget.Hsn -> {
                    val cleanCode = code.trim()
                    val gstVal = gstText.toDoubleOrNull() ?: 18.0
                    val existing = hsnList.firstOrNull { it.code.equals(cleanCode, true) }
                    if (existing != null) {
                        onCreated(existing.code, existing.numericA)
                    } else {
                        onSaveConfig(
                            ConfigMasterRecord(
                                masterType = "HSN",
                                code = cleanCode,
                                name = name.trim().ifBlank { "HSN $cleanCode" },
                                category = "Products",
                                numericA = gstVal,
                                numericB = gstVal / 2.0,
                                numericC = gstVal / 2.0,
                                details = name.trim(),
                                status = "ACTIVE"
                            )
                        )
                        onCreated(cleanCode, gstVal)
                    }
                }
                QuickAddTarget.ScrapGroup -> {
                    val clean = name.trim()
                    onSaveConfig(
                        ConfigMasterRecord(
                            masterType = "SCRAP_GROUP",
                            code = clean.replace(Regex("[^A-Za-z0-9]"), "").take(12).uppercase(),
                            name = clean,
                            symbol = extraA.trim().ifBlank { "KGS" },
                            status = "ACTIVE"
                        )
                    )
                    onCreated(clean, null)
                }
                QuickAddTarget.Uom, QuickAddTarget.MfgStatus, QuickAddTarget.PackingType -> {
                    val mType = when (target) {
                        QuickAddTarget.Uom -> "UOM"
                        QuickAddTarget.MfgStatus -> "MFG_STATUS"
                        else -> "PACKING_TYPE"
                    }
                    val finalVal = if (target == QuickAddTarget.Uom) name.trim().uppercase() else name.trim()
                    onSaveConfig(
                        ConfigMasterRecord(
                            masterType = mType,
                            code = finalVal.replace(Regex("[^A-Za-z0-9_-]"), "").take(20).uppercase().ifBlank { "OPT" },
                            name = finalVal,
                            category = "Item Master",
                            symbol = if (target == QuickAddTarget.Uom) finalVal else "",
                            status = "ACTIVE"
                        )
                    )
                    onCreated(finalVal, null)
                }
            }
            onDismiss()
        }
    ) {
        when (target) {
            is QuickAddTarget.ItemCategory -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Code *", modifier = Modifier.weight(0.75f))
                    ErpSearchableDropdownField(
                        label = "Parent Category *",
                        selectedValue = secondary,
                        options = listOf(SearchableOption("NA", "NA (Root Category)")) +
                            categories.map { SearchableOption(it.name, it.name, it.parentGroup, it.code) },
                        onSelect = { secondary = it },
                        allowCustom = true,
                        modifier = Modifier.weight(1.25f),
                        testTag = "quick_cat_parent"
                    )
                }
                ErpTextField(name, { name = it }, "Category Name *", placeholder = "e.g. CHECK VALVE")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { flagA = !flagA }) {
                        Checkbox(checked = flagA, onCheckedChange = { flagA = it })
                        Text("Final Category", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { flagB = !flagB }) {
                        Checkbox(checked = flagB, onCheckedChange = { flagB = it })
                        Text("Returnable", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                    }
                }
                ErpDropdownField("Dimensional Inspection", extraA, listOf("No", "Yes"), { extraA = it })
                ErpTextField(notes, { notes = it }, "Remark", singleLine = false, minLines = 2)
            }

            QuickAddTarget.ProductGroup -> {
                ErpTextField(name, { name = it }, "Product Group Name *", placeholder = "e.g. 15MM RB GATE TRIM-SS316+")
                ErpTextField(notes, { notes = it }, "Kit Notes (Optional)", singleLine = false, minLines = 2)
            }

            is QuickAddTarget.SubItem -> {
                val typeLabels = mapOf(
                    "SEMI_FINISH" to "Semi Finish (Body / Bonnet / Plug)",
                    "RAW_MATERIAL" to "Raw Material (Bar / Casting)",
                    "CONSUMABLE" to "Consumable (Bolt / Gasket / Stem)",
                    "PACKING_MATERIAL" to "Packing Material (Box / Crate)"
                )
                ErpDropdownField(
                    label = "Sub-Item Module *",
                    selectedValue = typeLabels[subItemType] ?: "Semi Finish",
                    options = typeLabels.values.toList(),
                    onSelect = { chosen ->
                        subItemType = typeLabels.entries.firstOrNull { it.value == chosen }?.key ?: "SEMI_FINISH"
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Code", modifier = Modifier.weight(0.75f))
                    ErpTextField(name, { name = it }, "Item Name *", modifier = Modifier.weight(1.35f))
                }
                ErpSearchableDropdownField(
                    label = "Category *",
                    selectedValue = secondary,
                    options = categories.map { SearchableOption(it.name, it.name, it.parentGroup, it.code) },
                    onSelect = { secondary = it },
                    allowCustom = true,
                    testTag = "quick_sub_category"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("UOM", extraB, uomList, { extraB = it }, modifier = Modifier.weight(0.9f))
                    ErpTextField(gstText, { gstText = it }, "GST %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.7f))
                    ErpTextField(priceText, { priceText = it }, "Price", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.9f))
                }
                ErpSearchableDropdownField(
                    label = "HSN Code",
                    selectedValue = extraC,
                    options = hsnList.map { SearchableOption(it.code, it.code, it.name, "${it.numericA.toInt()}%") },
                    onSelect = { chosen ->
                        extraC = chosen
                        hsnList.firstOrNull { it.code.equals(chosen, true) }?.let { gstText = it.numericA.toString() }
                    },
                    allowCustom = true,
                    testTag = "quick_sub_hsn"
                )
            }

            QuickAddTarget.Customer -> {
                ErpTextField(name, { name = it }, "Customer Company Name *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Party Type", secondary, listOf("CUSTOMER", "LEAD"), { secondary = it }, modifier = Modifier.weight(0.9f))
                    ErpTextField(extraA, { extraA = it }, "City", placeholder = "Rajkot", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(extraB, { extraB = it }, "Mobile", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
                    ErpTextField(extraC, { extraC = it }, "GSTIN", modifier = Modifier.weight(1.1f))
                }
            }

            QuickAddTarget.MaterialGrade -> {
                ErpTextField(name, { name = it }, "Material Grade *", placeholder = "e.g. ASTM A 182 Gr. F-321")
                ErpSearchableDropdownField(
                    label = "Scrap Group *",
                    selectedValue = secondary,
                    options = scrapGroups,
                    onSelect = { secondary = it },
                    allowCustom = true,
                    testTag = "quick_grade_scrap"
                )
                ErpDropdownField("Colour Code", extraA, GvplItemCatalog.colourCodeOptions, { extraA = it })
            }

            QuickAddTarget.Hsn -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "HSN Code *", placeholder = "84818030", modifier = Modifier.weight(1.1f))
                    ErpTextField(gstText, { gstText = it }, "GST % *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.75f))
                }
                ErpTextField(name, { name = it }, "Description", placeholder = "Industrial Valves")
            }

            QuickAddTarget.ScrapGroup -> {
                ErpTextField(name, { name = it }, "Scrap Group Name *", placeholder = "e.g. Brass Scrap")
                ErpDropdownField("Unit *", extraA, uomList, { extraA = it })
            }

            QuickAddTarget.Uom -> {
                ErpTextField(name, { name = it }, "UOM Code / Symbol *", placeholder = "e.g. FT, INCH, ROLL")
            }

            QuickAddTarget.MfgStatus -> {
                ErpTextField(name, { name = it }, "MFG Status Name *", placeholder = "e.g. Export Priority")
            }

            QuickAddTarget.PackingType -> {
                ErpTextField(name, { name = it }, "Packing Type Name *", placeholder = "e.g. Seaworthy Crate")
            }
        }
    }
}

@Composable
fun GroupKitEditorDialog(
    groupName: String,
    allItems: List<ItemRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allParties: List<PartyRecord>,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val existingGroup = remember(groupName, allItems) {
        allItems.firstOrNull { it.itemType == "PRODUCT_GROUP" && it.itemName.equals(groupName.trim(), true) }
    }
    var bomLines by remember(groupName, existingGroup?.id) {
        mutableStateOf(BomSerializer.parse(existingGroup?.bomSummary.orEmpty()))
    }
    var pickItem by remember { mutableStateOf("") }
    var pickQty by remember { mutableStateOf("1") }
    var editingIdx by remember { mutableStateOf<Int?>(null) }
    var editingQty by remember { mutableStateOf("1") }
    var showQuickSubItem by remember { mutableStateOf(false) }

    val candidateItems = remember(allItems) {
        allItems.filter { it.itemType != "PRODUCT_GROUP" && it.itemType != "FINISH_GOODS" }
            .map {
                SearchableOption(
                    value = it.itemName,
                    label = it.itemName,
                    sublabel = listOf(it.itemCode, it.itemType.replace('_', ' '), it.materialGrade).filter { s -> s.isNotBlank() }.joinToString(" • "),
                    badge = it.uom.ifBlank { "NOS" }
                )
            }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label.lowercase() }
    }

    ErpFormDialog(
        title = "Kit: $groupName",
        confirmLabel = "Save Kit BOM",
        onDismiss = onDismiss,
        onConfirm = {
            val payload = (existingGroup ?: ItemRecord(
                itemType = "PRODUCT_GROUP",
                itemCode = "PG-${101 + allItems.count { it.itemType == "PRODUCT_GROUP" }}",
                itemName = groupName,
                category = "Product Group",
                uom = "SET"
            )).copy(bomSummary = BomSerializer.serialize(bomLines))
            onSaveItem(payload)
            onDismiss()
        }
    ) {
        ErpSearchableDropdownField(
            label = "Add Sub-Item / Component",
            selectedValue = pickItem,
            options = candidateItems,
            onSelect = { pickItem = it },
            allowCustom = true,
            addNewLabel = "+ Create New Sub-Item",
            onAddNew = { showQuickSubItem = true },
            testTag = "kit_editor_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ErpTextField(pickQty, { pickQty = it }, "Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    val qtyVal = pickQty.toDoubleOrNull() ?: 1.0
                    val clean = pickItem.trim()
                    if (clean.isNotBlank() && qtyVal > 0.0) {
                        val existingIdx = bomLines.indexOfFirst { it.itemName.equals(clean, true) }
                        bomLines = if (existingIdx >= 0) {
                            bomLines.mapIndexed { idx, row -> if (idx == existingIdx) row.copy(qty = qtyVal) else row }
                        } else {
                            bomLines + BomLine(clean, qtyVal)
                        }
                        pickItem = ""
                        pickQty = "1"
                    }
                },
                enabled = pickItem.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("kit_editor_add_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add part", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        HorizontalDivider(color = t.border)
        if (bomLines.isEmpty()) {
            Text("No parts inside this group yet.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
        } else {
            bomLines.forEachIndexed { idx, line ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${line.itemName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (editingIdx == idx) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    ErpTextField(
                                        value = editingQty,
                                        onValueChange = { editingQty = it },
                                        label = "Qty",
                                        keyboardType = KeyboardType.Decimal,
                                        modifier = Modifier.width(100.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            val q = editingQty.toDoubleOrNull()
                                            if (q != null && q > 0.0) {
                                                bomLines = bomLines.mapIndexed { i, r -> if (i == idx) r.copy(qty = q) else r }
                                                editingIdx = null
                                            }
                                        },
                                        modifier = Modifier.testTag("kit_line_save_$idx")
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = "Save qty", tint = t.successInk, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { editingIdx = null }) {
                                        Icon(GvplIcons.CloseX, contentDescription = "Cancel edit", tint = t.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else {
                                Text("Qty: ${ErpFormatters.qty(line.qty)}", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                            }
                        }
                        Row {
                            if (editingIdx != idx) {
                                IconButton(
                                    onClick = {
                                        editingIdx = idx
                                        editingQty = ErpFormatters.qty(line.qty)
                                    },
                                    modifier = Modifier.testTag("kit_line_edit_$idx")
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit qty", tint = t.accentPrimary, modifier = Modifier.size(17.dp))
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (editingIdx == idx) editingIdx = null
                                    bomLines = bomLines.filterIndexed { i, _ -> i != idx }
                                },
                                modifier = Modifier.testTag("kit_line_del_$idx")
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove part", tint = t.dangerInk, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickSubItem) {
        QuickAddMasterDialog(
            target = QuickAddTarget.SubItem("SEMI_FINISH"),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ -> pickItem = created },
            onDismiss = { showQuickSubItem = false }
        )
    }
}
