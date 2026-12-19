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
    val initialQuery: String

    data class ItemCategory(
        val suggestedParent: String = "NA",
        override val initialQuery: String = ""
    ) : QuickAddTarget

    data class ProductGroup(override val initialQuery: String = "") : QuickAddTarget

    data class SubItem(
        val defaultItemType: String = "SEMI_FINISH",
        override val initialQuery: String = ""
    ) : QuickAddTarget

    data class Customer(
        val defaultPartyType: String = "CUSTOMER",
        override val initialQuery: String = ""
    ) : QuickAddTarget
    data class MaterialGrade(override val initialQuery: String = "") : QuickAddTarget
    data class Hsn(override val initialQuery: String = "") : QuickAddTarget
    data class Uom(override val initialQuery: String = "") : QuickAddTarget
    data class MfgStatus(override val initialQuery: String = "") : QuickAddTarget
    data class PackingType(override val initialQuery: String = "") : QuickAddTarget
    data class ScrapGroup(override val initialQuery: String = "") : QuickAddTarget
    data class Machine(override val initialQuery: String = "") : QuickAddTarget
    data class IdleReason(override val initialQuery: String = "") : QuickAddTarget
    data class Transport(override val initialQuery: String = "") : QuickAddTarget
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
    val prefill = target.initialQuery.trim()
    var name by remember(target) {
        mutableStateOf(if (target is QuickAddTarget.Hsn) "" else prefill)
    }
    var code by remember(target) {
        mutableStateOf(
            when (target) {
                is QuickAddTarget.ItemCategory -> {
                    val cleaned = prefill.replace(Regex("[^A-Za-z0-9]"), "").take(6).uppercase()
                    cleaned.ifBlank { "CAT-${101 + allConfigs.count { it.masterType == "ITEM_CATEGORY" }}" }
                }
                is QuickAddTarget.Hsn -> prefill
                is QuickAddTarget.Machine -> {
                    val cleaned = prefill.replace(Regex("[^A-Za-z0-9]"), "").take(8).uppercase()
                    cleaned.ifBlank { "MC-${101 + allConfigs.count { it.masterType == "MACHINE" }}" }
                }
                is QuickAddTarget.IdleReason -> {
                    "IDL-${101 + allConfigs.count { it.masterType == "IDLE_REASON" }}"
                }
                is QuickAddTarget.Transport -> {
                    "TRN-${101 + allConfigs.count { it.masterType == "TRANSPORT" }}"
                }
                else -> ""
            }
        )
    }
    var secondary by remember(target) {
        mutableStateOf(
            when (target) {
                is QuickAddTarget.ItemCategory -> target.suggestedParent.ifBlank { "NA" }
                is QuickAddTarget.MaterialGrade -> allConfigs.firstOrNull { it.masterType == "SCRAP_GROUP" }?.name ?: "Scrap & Waste"
                is QuickAddTarget.Customer -> target.defaultPartyType.ifBlank { "CUSTOMER" }
                is QuickAddTarget.Machine -> "CNC Turning"
                is QuickAddTarget.IdleReason -> "Mechanical"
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
                is QuickAddTarget.ScrapGroup -> "KGS"
                is QuickAddTarget.Machine -> java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())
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
    var flagA by remember(target) { mutableStateOf(target is QuickAddTarget.Machine) }
    var flagB by remember(target) { mutableStateOf(false) }
    var notes by remember(target) { mutableStateOf("") }

    val categories = remember(allConfigs) {
        allConfigs.filter { it.masterType == "ITEM_CATEGORY" }
            .distinctBy { it.name.lowercase() }
            .sortedBy { it.name.lowercase() }
    }
    val parentCategoryPickerOptions = remember(categories) {
        val base = listOf(SearchableOption("NA", "NA (Root Category)")) +
            GvplItemCatalog.rootCategoryNames.map { SearchableOption(it, it, "Standard Root") }
        val custom = categories.map { SearchableOption(it.name, it.name, it.parentGroup, it.code) }
        (base + custom).distinctBy { it.value.lowercase() }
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
        is QuickAddTarget.ProductGroup -> "Quick Add Product Group"
        is QuickAddTarget.SubItem -> "Quick Add Item (Item Master)"
        is QuickAddTarget.Customer -> if (target.defaultPartyType in listOf("SUPPLIER", "VENDOR")) "Quick Add Supplier / Vendor" else "Quick Add Customer / Party"
        is QuickAddTarget.MaterialGrade -> "Quick Add Material Grade"
        is QuickAddTarget.Hsn -> "Quick Add HSN Code"
        is QuickAddTarget.Uom -> "Quick Add UOM (Cloud)"
        is QuickAddTarget.MfgStatus -> "Quick Add MFG Status (Cloud)"
        is QuickAddTarget.PackingType -> "Quick Add Packing Type (Cloud)"
        is QuickAddTarget.ScrapGroup -> "Quick Add Scrap Group"
        is QuickAddTarget.Machine -> "Quick Add Machine (Machineries)"
        is QuickAddTarget.IdleReason -> "Quick Add Idle / Breakdown Reason"
        is QuickAddTarget.Transport -> "Quick Add Transport Master"
    }

    val canConfirm = when (target) {
        is QuickAddTarget.ItemCategory -> name.isNotBlank() && code.isNotBlank()
        is QuickAddTarget.Hsn -> code.isNotBlank()
        is QuickAddTarget.MaterialGrade -> name.isNotBlank() && secondary.isNotBlank()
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
                is QuickAddTarget.ProductGroup -> {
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
                            "FINISH_GOODS" -> "Finish Goods"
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
                                packingType = "No",
                                remark = notes.trim()
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                is QuickAddTarget.Customer -> {
                    val clean = name.trim()
                    val existing = allParties.firstOrNull { it.companyName.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.companyName, null)
                    } else {
                        onSaveParty(
                            PartyRecord(
                                partyType = secondary.ifBlank { target.defaultPartyType }.ifBlank { "CUSTOMER" },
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
                is QuickAddTarget.MaterialGrade -> {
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
                is QuickAddTarget.Hsn -> {
                    val cleanCode = code.trim()
                    val gstVal = gstText.toDoubleOrNull() ?: 18.0
                    val existing = hsnList.firstOrNull { it.code.equals(cleanCode, true) }
                    if (existing != null) {
                        val isInv = existing.numericC > existing.numericA && kotlin.math.abs((existing.numericA + existing.numericB) - existing.numericC) < 0.01
                        onCreated(existing.code, if (isInv) existing.numericC else existing.numericA)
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
                is QuickAddTarget.ScrapGroup -> {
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
                is QuickAddTarget.Uom, is QuickAddTarget.MfgStatus, is QuickAddTarget.PackingType -> {
                    val mType = when (target) {
                        is QuickAddTarget.Uom -> "UOM"
                        is QuickAddTarget.MfgStatus -> "MFG_STATUS"
                        else -> "PACKING_TYPE"
                    }
                    val finalVal = if (target is QuickAddTarget.Uom) name.trim().uppercase() else name.trim()
                    onSaveConfig(
                        ConfigMasterRecord(
                            masterType = mType,
                            code = finalVal.replace(Regex("[^A-Za-z0-9_-]"), "").take(20).uppercase().ifBlank { "OPT" },
                            name = finalVal,
                            category = "Item Master",
                            symbol = if (target is QuickAddTarget.Uom) finalVal else "",
                            status = "ACTIVE"
                        )
                    )
                    onCreated(finalVal, null)
                }
                is QuickAddTarget.Machine -> {
                    val clean = name.trim()
                    val existing = allConfigs.firstOrNull { it.masterType == "MACHINE" && it.name.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.name, null)
                    } else {
                        val detailsStr = listOfNotNull(
                            extraA.trim().takeIf { it.isNotBlank() }?.let { "Install: $it" },
                            notes.trim().takeIf { it.isNotBlank() }
                        ).joinToString(" | ")
                        onSaveConfig(
                            ConfigMasterRecord(
                                masterType = "MACHINE",
                                code = code.trim().uppercase().ifBlank { "MC-${101 + allConfigs.count { it.masterType == "MACHINE" }}" },
                                name = clean,
                                category = "Machineries",
                                refCode = secondary.trim().ifBlank { "CNC Turning" },
                                flagA = flagA,
                                details = detailsStr,
                                status = "ACTIVE"
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                is QuickAddTarget.IdleReason -> {
                    val clean = name.trim()
                    val existing = allConfigs.firstOrNull { it.masterType == "IDLE_REASON" && it.name.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.name, null)
                    } else {
                        onSaveConfig(
                            ConfigMasterRecord(
                                masterType = "IDLE_REASON",
                                code = code.trim().uppercase().ifBlank { "IDL-${101 + allConfigs.count { it.masterType == "IDLE_REASON" }}" },
                                name = clean,
                                category = secondary.trim().ifBlank { "Mechanical" },
                                details = notes.trim(),
                                status = "ACTIVE"
                            )
                        )
                        onCreated(clean, null)
                    }
                }
                is QuickAddTarget.Transport -> {
                    val clean = name.trim()
                    val existing = allConfigs.firstOrNull { it.masterType == "TRANSPORT" && it.name.equals(clean, true) }
                    if (existing != null) {
                        onCreated(existing.name, null)
                    } else {
                        onSaveConfig(
                            ConfigMasterRecord(
                                masterType = "TRANSPORT",
                                code = code.trim().uppercase().ifBlank { "TRN-${101 + allConfigs.count { it.masterType == "TRANSPORT" }}" },
                                name = clean,
                                subtitle = extraA.trim(), // Transport ID / GSTIN
                                category = "Transport",
                                details = notes.trim(),
                                status = "ACTIVE"
                            )
                        )
                        onCreated(clean, null)
                    }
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
                        options = parentCategoryPickerOptions,
                        onSelect = { secondary = it },
                        allowCustom = true,
                        modifier = Modifier.weight(1.25f),
                        testTag = "quick_cat_parent"
                    )
                }
                ErpTextField(name, { name = it }, "Category Name *", placeholder = "e.g. CHECK VALVE")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField(
                        label = "Final Category",
                        selectedValue = if (flagA) "Yes" else "No",
                        options = listOf("No", "Yes"),
                        onSelect = { flagA = it == "Yes" },
                        modifier = Modifier.weight(1f)
                    )
                    ErpDropdownField(
                        label = "Is Returnable?",
                        selectedValue = if (flagB) "Yes" else "No",
                        options = listOf("No", "Yes"),
                        onSelect = { flagB = it == "Yes" },
                        modifier = Modifier.weight(1f)
                    )
                }
                ErpDropdownField("Dimensional Inspection", extraA, listOf("No", "Yes"), { extraA = it })
                ErpTextField(notes, { notes = it }, "Remark", singleLine = false, minLines = 2)
            }

            is QuickAddTarget.ProductGroup -> {
                ErpTextField(name, { name = it }, "Product Group Name *", placeholder = "e.g. 15MM RB GATE TRIM-SS316+")
                ErpTextField(notes, { notes = it }, "Kit Notes (Optional)", singleLine = false, minLines = 2)
            }

            is QuickAddTarget.SubItem -> {
                val typeLabels = mapOf(
                    "RAW_MATERIAL" to "Raw Material (Bar / Casting)",
                    "SEMI_FINISH" to "Semi Finish (Body / Bonnet / Plug)",
                    "FINISH_GOODS" to "Finish Goods (Valve)",
                    "CONSUMABLE" to "Consumable (Bolt / Gasket / Stem)",
                    "PACKING_MATERIAL" to "Packing Material (Box / Crate)"
                )
                ErpDropdownField(
                    label = "Item Module *",
                    selectedValue = typeLabels[subItemType] ?: "Raw Material (Bar / Casting)",
                    options = typeLabels.values.toList(),
                    onSelect = { chosen ->
                        subItemType = typeLabels.entries.firstOrNull { it.value == chosen }?.key ?: "RAW_MATERIAL"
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
                    options = hsnList.map {
                        val isInv = it.numericC > it.numericA && kotlin.math.abs((it.numericA + it.numericB) - it.numericC) < 0.01
                        val igst = if (isInv) it.numericC else it.numericA
                        SearchableOption(it.code, "${it.code} - ${it.name}", it.details, "${igst.toInt()}%")
                    },
                    onSelect = { chosen ->
                        extraC = chosen
                        hsnList.firstOrNull { it.code.equals(chosen, true) }?.let {
                            val isInv = it.numericC > it.numericA && kotlin.math.abs((it.numericA + it.numericB) - it.numericC) < 0.01
                            gstText = (if (isInv) it.numericC else it.numericA).toString()
                        }
                    },
                    allowCustom = true,
                    testTag = "quick_sub_hsn"
                )
            }

            is QuickAddTarget.Customer -> {
                ErpTextField(name, { name = it }, "Party / Company Name *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Party Type", secondary, listOf("CUSTOMER", "SUPPLIER", "VENDOR", "BOTH", "LEAD"), { secondary = it }, modifier = Modifier.weight(0.9f))
                    ErpTextField(extraA, { extraA = it }, "City", placeholder = "Rajkot", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(extraB, { extraB = it }, "Mobile", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
                    ErpTextField(extraC, { extraC = it }, "GSTIN", modifier = Modifier.weight(1.1f))
                }
            }

            is QuickAddTarget.MaterialGrade -> {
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

            is QuickAddTarget.Hsn -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "HSN Code *", placeholder = "84818030", modifier = Modifier.weight(1.1f))
                    ErpTextField(gstText, { gstText = it }, "GST % *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.75f))
                }
                ErpTextField(name, { name = it }, "Description", placeholder = "Industrial Valves")
            }

            is QuickAddTarget.ScrapGroup -> {
                ErpTextField(name, { name = it }, "Scrap Group Name *", placeholder = "e.g. Brass Scrap")
                ErpDropdownField("Unit *", extraA, uomList, { extraA = it })
            }

            is QuickAddTarget.Uom -> {
                ErpTextField(name, { name = it }, "UOM Code / Symbol *", placeholder = "e.g. FT, INCH, ROLL")
            }

            is QuickAddTarget.MfgStatus -> {
                ErpTextField(name, { name = it }, "MFG Status Name *", placeholder = "e.g. Export Priority")
            }

            is QuickAddTarget.PackingType -> {
                ErpTextField(name, { name = it }, "Packing Type Name *", placeholder = "e.g. Seaworthy Crate")
            }

            is QuickAddTarget.Machine -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Machine Code *", placeholder = "e.g. CNC1", modifier = Modifier.weight(0.85f))
                    ErpTextField(name, { name = it }, "Machine Name *", placeholder = "e.g. CNC Turning 01", modifier = Modifier.weight(1.35f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField(
                        label = "Process Stage",
                        selectedValue = secondary,
                        options = com.example.data.ErpConstants.PROCESS_STAGES,
                        onSelect = { secondary = it },
                        modifier = Modifier.weight(1.1f)
                    )
                    ErpTextField(
                        value = extraA,
                        onValueChange = { extraA = it },
                        label = "Install Date",
                        placeholder = "dd-MM-yyyy",
                        modifier = Modifier.weight(0.9f)
                    )
                }
                ErpDropdownField(
                    label = "Preventive Maintenance Required?",
                    selectedValue = if (flagA) "Yes" else "No",
                    options = listOf("Yes", "No"),
                    onSelect = { flagA = it == "Yes" }
                )
                ErpTextField(notes, { notes = it }, "Location / Notes", singleLine = false, minLines = 2)
            }

            is QuickAddTarget.IdleReason -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Reason Code", modifier = Modifier.weight(0.75f))
                    ErpDropdownField(
                        label = "Category",
                        selectedValue = secondary,
                        options = com.example.data.GvplMaintenanceCatalog.BREAKDOWN_CATEGORIES,
                        onSelect = { secondary = it },
                        modifier = Modifier.weight(1.15f)
                    )
                }
                ErpTextField(name, { name = it }, "Idle / Breakdown Reason *", placeholder = "e.g. Spindle Vibration / Chuck Jam")
                ErpTextField(notes, { notes = it }, "Notes (Optional)", singleLine = false, minLines = 2)
            }

            is QuickAddTarget.Transport -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Transport Code", modifier = Modifier.weight(0.8f))
                    ErpTextField(extraA, { extraA = it }, "Transporter ID / GSTIN", modifier = Modifier.weight(1.2f))
                }
                ErpTextField(name, { name = it }, "Transport Name *", placeholder = "e.g. CHAUDHARY PARCEL")
                ErpTextField(notes, { notes = it }, "Branch / Contact / Address", singleLine = false, minLines = 2)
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
    var editingItemName by remember { mutableStateOf("") }
    var editingQty by remember { mutableStateOf("1") }
    var quickSubItemQuery by remember { mutableStateOf<String?>(null) }
    var quickSubItemTargetIsEditRow by remember { mutableStateOf(false) }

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
        title = "Kit BOM: $groupName",
        confirmLabel = "Save Kit BOM",
        onDismiss = onDismiss,
        onConfirm = {
            val pendingClean = pickItem.trim()
            val pendingQty = pickQty.toDoubleOrNull() ?: 1.0
            val finalLines = if (pendingClean.isNotBlank() && pendingQty > 0.0) {
                val idx = bomLines.indexOfFirst { it.itemName.equals(pendingClean, true) }
                if (idx >= 0) bomLines.mapIndexed { i, r -> if (i == idx) r.copy(qty = pendingQty) else r }
                else bomLines + BomLine(pendingClean, pendingQty)
            } else bomLines
            val payload = (existingGroup ?: ItemRecord(
                itemType = "PRODUCT_GROUP",
                itemCode = "PG-${101 + allItems.count { it.itemType == "PRODUCT_GROUP" }}",
                itemName = groupName,
                category = "Product Group",
                uom = "SET"
            )).copy(bomSummary = BomSerializer.serialize(finalLines))
            onSaveItem(payload)
            onDismiss()
        }
    ) {
        ErpSearchableDropdownField(
            label = "Item Name *",
            selectedValue = pickItem,
            placeholder = "Select Item or tap + to add directly...",
            options = candidateItems,
            onSelect = { pickItem = it },
            allowCustom = true,
            addNewLabel = "+ Create New Sub-Item",
            onAddNewWithQuery = { q ->
                quickSubItemTargetIsEditRow = false
                quickSubItemQuery = q
            },
            testTag = "kit_editor_item_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ErpTextField(pickQty, { pickQty = it }, "Qty *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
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
                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
            ) {
                Icon(GvplIcons.Plus, contentDescription = "Add part", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        HorizontalDivider(color = t.border)
        if (bomLines.isEmpty()) {
            Text("No parts inside this group yet. Select an item above and tap + Add.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
        } else {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(color = t.headerSurface, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textSecondary, modifier = Modifier.width(24.dp))
                            Text("Item Name", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textSecondary, modifier = Modifier.weight(1f))
                            Text("Qty.", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textSecondary, modifier = Modifier.width(58.dp))
                            Text("Action", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textSecondary, modifier = Modifier.width(80.dp))
                        }
                    }
                    HorizontalDivider(color = t.border)
                    bomLines.forEachIndexed { idx, line ->
                        if (editingIdx == idx) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ErpSearchableDropdownField(
                                    label = "Edit Item #${idx + 1}",
                                    selectedValue = editingItemName,
                                    options = candidateItems,
                                    onSelect = { editingItemName = it },
                                    allowCustom = true,
                                    addNewLabel = "+ Create New Sub-Item",
                                    onAddNewWithQuery = { q ->
                                        quickSubItemTargetIsEditRow = true
                                        quickSubItemQuery = q
                                    },
                                    testTag = "kit_line_item_edit_$idx"
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ErpTextField(
                                        value = editingQty,
                                        onValueChange = { editingQty = it },
                                        label = "Qty *",
                                        keyboardType = KeyboardType.Decimal,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val q = editingQty.toDoubleOrNull()
                                            val nm = editingItemName.trim()
                                            if (nm.isNotBlank() && q != null && q > 0.0) {
                                                bomLines = bomLines.mapIndexed { i, r -> if (i == idx) r.copy(itemName = nm, qty = q) else r }
                                                editingIdx = null
                                            }
                                        },
                                        modifier = Modifier.testTag("kit_line_save_$idx")
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = "Save BOM row", tint = t.successInk, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { editingIdx = null }) {
                                        Icon(GvplIcons.CloseX, contentDescription = "Cancel edit", tint = t.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelMedium, color = t.textMeta, modifier = Modifier.width(24.dp))
                                Text(
                                    text = line.itemName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = t.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Text(
                                    text = GvplItemCatalog.formatBomQty(line.qty),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.accentPrimary,
                                    modifier = Modifier.width(58.dp)
                                )
                                Row(modifier = Modifier.width(80.dp), horizontalArrangement = Arrangement.End) {
                                    IconButton(
                                        onClick = {
                                            editingIdx = idx
                                            editingItemName = line.itemName
                                            editingQty = ErpFormatters.qty(line.qty)
                                        },
                                        modifier = Modifier.size(40.dp).testTag("kit_line_edit_$idx")
                                    ) {
                                        Icon(GvplIcons.EditPen, contentDescription = "Edit BOM row", tint = t.warningInk, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editingIdx == idx) editingIdx = null
                                            bomLines = bomLines.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(40.dp).testTag("kit_line_del_$idx")
                                    ) {
                                        Icon(GvplIcons.TrashDelete, contentDescription = "Remove part", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        if (idx < bomLines.lastIndex) {
                            HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }

    quickSubItemQuery?.let { q ->
        QuickAddMasterDialog(
            target = QuickAddTarget.SubItem("SEMI_FINISH", initialQuery = q),
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { created, _ ->
                if (quickSubItemTargetIsEditRow) editingItemName = created else pickItem = created
            },
            onDismiss = { quickSubItemQuery = null }
        )
    }
}
