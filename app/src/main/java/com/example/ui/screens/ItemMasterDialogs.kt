package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BomLine
import com.example.data.BomSerializer
import com.example.data.ConfigMasterRecord
import com.example.data.ErpConstants
import com.example.data.GvplItemCatalog
import com.example.data.ImageThumbHelper
import com.example.data.ItemMasterSection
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemInventoryFormDialog(
    section: ItemMasterSection,
    initial: ItemRecord,
    allItems: List<ItemRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allParties: List<PartyRecord>,
    onSaveQuickConfig: (ConfigMasterRecord) -> Unit,
    onSaveQuickItem: (ItemRecord) -> Unit,
    onSaveQuickParty: (PartyRecord) -> Unit,
    onDismiss: () -> Unit,
    onSave: (ItemRecord) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = LocalGvplTheme.current

    var itemCode by remember { mutableStateOf(initial.itemCode) }
    var itemName by remember { mutableStateOf(initial.itemName) }
    var attachedGroups by remember { mutableStateOf(BomSerializer.parseGroups(initial.groupName)) }
    var customerName by remember { mutableStateOf(initial.customerName) }
    var enquiryStatus by remember { mutableStateOf(initial.enquiryStatus.ifBlank { "EXISTING" }) }
    var materialGrade by remember { mutableStateOf(initial.materialGrade) }
    var category by remember { mutableStateOf(initial.category) }
    var uom by remember { mutableStateOf(initial.uom.ifBlank { "NOS" }) }
    var hsnCode by remember { mutableStateOf(initial.hsnCode) }
    var gstPercent by remember { mutableStateOf(initial.gstPercent.toString()) }
    var price by remember { mutableStateOf(initial.price.toString()) }
    var weightKg by remember { mutableStateOf(initial.weightKg.toString()) }
    var minStockQty by remember { mutableStateOf(initial.minStockQty.toString()) }
    var stockQty by remember { mutableStateOf(initial.stockQty.toString()) }
    var mfgStatus by remember { mutableStateOf(initial.mfgStatus.ifBlank { "Regular" }) }
    var makeBrand by remember { mutableStateOf(initial.makeBrand) }
    var packingType by remember { mutableStateOf(initial.packingType.ifBlank { "Box" }) }
    var remark by remember { mutableStateOf(initial.remark) }
    var imageThumb by remember { mutableStateOf(initial.imageThumb) }
    var isCompressingImg by remember { mutableStateOf(false) }
    var imgError by remember { mutableStateOf<String?>(null) }

    // BOM state shared for both PRODUCT_GROUP (kit items) & FINISH_GOODS (direct valve sub-items)
    var bomLines by remember { mutableStateOf(BomSerializer.parse(initial.bomSummary)) }
    var selectedBomItem by remember { mutableStateOf("") }
    var bomLineQty by remember { mutableStateOf("1") }

    // Stacked inline popups (never close parent form)
    var editingKitGroup by remember { mutableStateOf<String?>(null) }
    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var quickAddCallback by remember { mutableStateOf<(String, Double?) -> Unit>({ _, _ -> }) }

    fun openQuickAdd(target: QuickAddTarget, onDone: (String, Double?) -> Unit) {
        quickAddTarget = target
        quickAddCallback = onDone
    }

    fun attachGroupName(name: String) {
        val clean = name.trim()
        if (clean.isNotBlank() && attachedGroups.none { it.equals(clean, true) }) {
            attachedGroups = attachedGroups + clean
        }
    }

    // Lookup options from live Firestore masters + workspace cloud dynamic options
    val productGroupOptions = remember(allItems) {
        allItems.filter { it.itemType == "PRODUCT_GROUP" }
            .map {
                val partCount = BomSerializer.parse(it.bomSummary).size
                SearchableOption(it.itemName, it.itemName, it.itemCode, "$partCount PARTS")
            }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label.lowercase() }
    }
    val customerOptions = remember(allParties) {
        allParties.filter { it.partyType == "CUSTOMER" || it.partyType == "LEAD" }
            .map { SearchableOption(it.companyName, it.companyName, listOf(it.city, it.gstin).filter { s -> s.isNotBlank() }.joinToString(" • "), it.partyType) }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label.lowercase() }
    }
    val gradeOptions = remember(allConfigs) {
        allConfigs.filter { it.masterType == "MATERIAL_GRADE" }
            .map { SearchableOption(it.name, it.name, it.parentGroup, it.colorCode.ifBlank { it.code }) }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label.lowercase() }
    }
    val hsnRecords = remember(allConfigs) { allConfigs.filter { it.masterType == "HSN" } }
    val hsnOptions = remember(hsnRecords) {
        hsnRecords.filter { it.code.isNotBlank() }
            .map { SearchableOption(it.code, it.code, it.details.ifBlank { it.name }, "${it.numericA.toInt()}%") }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label }
    }
    val parentSectionLabel = remember(section) {
        when (section) {
            ItemMasterSection.FINISH_GOODS -> "Finish Goods"
            ItemMasterSection.RAW_MATERIAL -> "Raw Material"
            ItemMasterSection.CONSUMABLE -> "Consumable"
            ItemMasterSection.SEMI_FINISH -> "Semi Finish"
            ItemMasterSection.PACKING_MATERIAL -> "Packing Material"
            else -> "NA"
        }
    }
    val categoryOptions = remember(allConfigs, parentSectionLabel) {
        val allCats = allConfigs.filter { it.masterType == "ITEM_CATEGORY" }
        val preferred = allCats.filter { it.parentGroup.equals(parentSectionLabel, true) || it.name.equals(parentSectionLabel, true) }
        val rest = allCats.filterNot { it in preferred }
        (preferred + rest)
            .distinctBy { it.name.lowercase() }
            .map { SearchableOption(it.name, it.name, it.parentGroup, it.code) }
    }
    val uomOptions = remember(allConfigs, uom) {
        (GvplItemCatalog.defaultUnits + allConfigs.filter { it.masterType == "UOM" }.map { it.name } + listOfNotNull(uom.takeIf { it.isNotBlank() }))
            .distinctBy { it.lowercase() }
            .map { SearchableOption(it, it) }
    }
    val mfgStatusOptions = remember(allConfigs, mfgStatus) {
        (GvplItemCatalog.mfgStatuses + allConfigs.filter { it.masterType == "MFG_STATUS" }.map { it.name } + listOfNotNull(mfgStatus.takeIf { it.isNotBlank() }))
            .distinctBy { it.lowercase() }
            .map { SearchableOption(it, it) }
    }
    val packingTypeOptions = remember(allConfigs, packingType) {
        (GvplItemCatalog.packingTypes + allConfigs.filter { it.masterType == "PACKING_TYPE" }.map { it.name } + listOfNotNull(packingType.takeIf { it.isNotBlank() }))
            .distinctBy { it.lowercase() }
            .map { SearchableOption(it, it) }
    }
    val bomCandidateItems = remember(allItems) {
        allItems.filter { it.itemType != "PRODUCT_GROUP" && it.itemType != "FINISH_GOODS" }
            .map { SearchableOption(it.itemName, it.itemName, listOf(it.itemCode, it.itemType.replace('_', ' '), it.materialGrade).filter { s -> s.isNotBlank() }.joinToString(" • "), "${ErpFormatters.qty(it.stockQty)} ${it.uom}") }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label.lowercase() }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isCompressingImg = true
                imgError = null
                val res = withContext(Dispatchers.IO) {
                    ImageThumbHelper.compressUriToDataUrl(context, uri)
                }
                isCompressingImg = false
                res.fold(
                    onSuccess = { imageThumb = it },
                    onFailure = { imgError = it.localizedMessage ?: "Could not compress image" }
                )
            }
        }
    }

    val decodedThumb = remember(imageThumb) { ImageThumbHelper.decodeDataUrlToBitmap(imageThumb) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add ${section.label}" else "Edit ${section.label}",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && !isCompressingImg,
        onConfirm = {
            onSave(
                initial.copy(
                    itemType = section.key,
                    itemCode = itemCode.trim(),
                    itemName = itemName.trim(),
                    groupName = if (section == ItemMasterSection.FINISH_GOODS) BomSerializer.serializeGroups(attachedGroups) else "",
                    customerName = customerName.trim(),
                    enquiryStatus = if (section == ItemMasterSection.FINISH_GOODS) enquiryStatus else "EXISTING",
                    materialGrade = materialGrade.trim(),
                    category = category.trim(),
                    uom = uom.trim().ifBlank { "NOS" },
                    hsnCode = hsnCode.trim(),
                    gstPercent = gstPercent.toDoubleOrNull() ?: 18.0,
                    price = price.toDoubleOrNull() ?: 0.0,
                    weightKg = weightKg.toDoubleOrNull() ?: 0.0,
                    minStockQty = minStockQty.toDoubleOrNull() ?: 0.0,
                    stockQty = stockQty.toDoubleOrNull() ?: 0.0,
                    mfgStatus = mfgStatus.trim(),
                    makeBrand = makeBrand.trim(),
                    packingType = packingType.trim(),
                    bomSummary = if (section == ItemMasterSection.PRODUCT_GROUP || section == ItemMasterSection.FINISH_GOODS) {
                        BomSerializer.serialize(bomLines)
                    } else {
                        initial.bomSummary
                    },
                    imageThumb = imageThumb,
                    remark = remark.trim()
                )
            )
        }
    ) {
        if (section == ItemMasterSection.PRODUCT_GROUP) {
            ErpTextField(itemName, { itemName = it }, "Group Name *", placeholder = "e.g. Gate Valve 2\" 800# Kit")
            HorizontalDivider(color = t.border)
            Text("BOM Kit Builder", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
            BomLineEditorSection(
                selectedItem = selectedBomItem,
                onSelectItem = { selectedBomItem = it },
                qtyText = bomLineQty,
                onQtyChange = { bomLineQty = it },
                candidateOptions = bomCandidateItems,
                bomLines = bomLines,
                onUpdateLines = { bomLines = it },
                onQuickCreateSubItem = {
                    openQuickAdd(QuickAddTarget.SubItem("SEMI_FINISH")) { created, _ ->
                        selectedBomItem = created
                    }
                },
                emptyMessage = "No items added to this BOM kit yet.",
                testTagPrefix = "pg_bom"
            )
        } else {
            if (section == ItemMasterSection.FINISH_GOODS) {
                ErpDropdownField(
                    label = "Product Status Tab",
                    selectedValue = if (enquiryStatus == "NEW_ENQUIRY") "New Enquiry" else "Existing",
                    options = listOf("Existing", "New Enquiry"),
                    onSelect = { enquiryStatus = if (it == "New Enquiry") "NEW_ENQUIRY" else "EXISTING" }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ErpTextField(itemCode, { itemCode = it }, "Item Code", modifier = Modifier.weight(0.8f))
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = uom,
                    options = uomOptions,
                    onSelect = { uom = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNew = { openQuickAdd(QuickAddTarget.Uom) { created, _ -> uom = created } },
                    modifier = Modifier.weight(1.2f),
                    testTag = "item_uom_picker"
                )
            }
            ErpTextField(itemName, { itemName = it }, "Item Name *")

            if (section == ItemMasterSection.FINISH_GOODS) {
                HorizontalDivider(color = t.border)
                Text("1. Product Groups / Sub-Assemblies (${attachedGroups.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                ErpSearchableDropdownField(
                    label = "Attach Product Group",
                    selectedValue = "",
                    placeholder = "Tap to select & attach group...",
                    options = productGroupOptions,
                    onSelect = { chosen -> attachGroupName(chosen) },
                    allowCustom = true,
                    addNewLabel = "+ Create New Product Group",
                    onAddNew = { openQuickAdd(QuickAddTarget.ProductGroup) { created, _ -> attachGroupName(created) } },
                    testTag = "item_group_picker"
                )
                if (attachedGroups.isEmpty()) {
                    Text("No Product Groups attached yet.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        attachedGroups.forEachIndexed { idx, grp ->
                            val grpParts = allItems.firstOrNull { it.itemType == "PRODUCT_GROUP" && it.itemName.equals(grp, true) }
                                ?.let { BomSerializer.parse(it.bomSummary).size } ?: 0
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = t.accentContainer,
                                border = BorderStroke(1.dp, t.accentBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Text(grp, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$grpParts kit parts", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                                    }
                                    IconButton(
                                        onClick = { editingKitGroup = grp },
                                        modifier = Modifier.testTag("fg_edit_kit_$idx")
                                    ) {
                                        Icon(GvplIcons.EditPen, contentDescription = "Inspect or edit $grp kit", tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { attachedGroups = attachedGroups.filterIndexed { i, _ -> i != idx } },
                                        modifier = Modifier.testTag("fg_remove_kit_$idx")
                                    ) {
                                        Icon(GvplIcons.TrashDelete, contentDescription = "Detach $grp", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = t.border)
                Text("2. Direct Valve Sub-Items / BOM Parts (${bomLines.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                BomLineEditorSection(
                    selectedItem = selectedBomItem,
                    onSelectItem = { selectedBomItem = it },
                    qtyText = bomLineQty,
                    onQtyChange = { bomLineQty = it },
                    candidateOptions = bomCandidateItems,
                    bomLines = bomLines,
                    onUpdateLines = { bomLines = it },
                    onQuickCreateSubItem = {
                        openQuickAdd(QuickAddTarget.SubItem("SEMI_FINISH")) { created, _ ->
                            selectedBomItem = created
                        }
                    },
                    emptyMessage = "No direct sub-items linked yet.",
                    testTagPrefix = "fg_bom"
                )
                HorizontalDivider(color = t.border)
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                ErpSearchableDropdownField(
                    label = "Customer Name",
                    selectedValue = customerName,
                    options = customerOptions,
                    onSelect = { customerName = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Customer / Lead",
                    onAddNew = { openQuickAdd(QuickAddTarget.Customer) { created, _ -> customerName = created } },
                    testTag = "item_customer_picker"
                )
            }

            if (section != ItemMasterSection.PACKING_MATERIAL) {
                ErpSearchableDropdownField(
                    label = "Material Grade",
                    selectedValue = materialGrade,
                    options = gradeOptions,
                    onSelect = { materialGrade = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Material Grade",
                    onAddNew = { openQuickAdd(QuickAddTarget.MaterialGrade) { created, _ -> materialGrade = created } },
                    testTag = "item_grade_picker"
                )
            }

            ErpSearchableDropdownField(
                label = "Category *",
                selectedValue = category,
                options = categoryOptions,
                onSelect = { category = it },
                allowCustom = true,
                addNewLabel = "+ Add Item Category",
                onAddNew = { openQuickAdd(QuickAddTarget.ItemCategory(parentSectionLabel)) { created, _ -> category = created } },
                testTag = "item_category_picker"
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ErpSearchableDropdownField(
                    label = "HSN Code",
                    selectedValue = hsnCode,
                    options = hsnOptions,
                    onSelect = { chosen ->
                        hsnCode = chosen
                        hsnRecords.firstOrNull { it.code == chosen }?.takeIf { it.numericA > 0.0 }?.let { gstPercent = it.numericA.toString() }
                    },
                    allowCustom = true,
                    addNewLabel = "+ Add HSN Code",
                    onAddNew = {
                        openQuickAdd(QuickAddTarget.Hsn) { created, gst ->
                            hsnCode = created
                            if (gst != null && gst > 0.0) gstPercent = gst.toString()
                        }
                    },
                    modifier = Modifier.weight(1.3f),
                    testTag = "item_hsn_picker"
                )
                ErpTextField(gstPercent, { gstPercent = it }, "GST %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.7f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(price, { price = it }, "Price (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(weightKg, { weightKg = it }, "Weight (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(minStockQty, { minStockQty = it }, "Min. Stock Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(stockQty, { stockQty = it }, "Current Stock", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }

            if (section == ItemMasterSection.CONSUMABLE) {
                ErpTextField(makeBrand, { makeBrand = it }, "Make / Brand")
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                ErpSearchableDropdownField(
                    label = "MFG Status",
                    selectedValue = mfgStatus,
                    options = mfgStatusOptions,
                    onSelect = { mfgStatus = it },
                    allowCustom = true,
                    addNewLabel = "+ Add MFG Status",
                    onAddNew = { openQuickAdd(QuickAddTarget.MfgStatus) { created, _ -> mfgStatus = created } },
                    testTag = "item_mfg_status_picker"
                )
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH || section == ItemMasterSection.PACKING_MATERIAL) {
                ErpSearchableDropdownField(
                    label = "Packing Type",
                    selectedValue = packingType,
                    options = packingTypeOptions,
                    onSelect = { packingType = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Packing Type",
                    onAddNew = { openQuickAdd(QuickAddTarget.PackingType) { created, _ -> packingType = created } },
                    testTag = "item_packing_type_picker"
                )
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (decodedThumb != null) {
                            Image(
                                bitmap = decodedThumb.asImageBitmap(),
                                contentDescription = "Selected product thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, t.border, RoundedCornerShape(6.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(t.cardSurface)
                                    .border(1.dp, t.border, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(GvplIcons.ItemMaster, contentDescription = null, tint = t.textMeta, modifier = Modifier.size(22.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Product Image (Auto-Compressed)", style = MaterialTheme.typography.labelLarge, color = t.textPrimary)
                            Text(
                                text = if (imageThumb.isNotBlank()) "Synced thumbnail (${imageThumb.length / 1024} KB)" else "Optional thumbnail synced to PC & Web",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            if (imgError != null) {
                                Text(imgError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    enabled = !isCompressingImg,
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("pick_product_image_btn"),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    if (isCompressingImg) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Compressing...")
                                    } else {
                                        Text(if (imageThumb.isNotBlank()) "Change Photo" else "Pick Photo")
                                    }
                                }
                                if (imageThumb.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { imageThumb = "" },
                                        modifier = Modifier.heightIn(min = 40.dp).testTag("remove_product_image_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.dangerBorder)
                                    ) {
                                        Text("Remove", color = t.dangerInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
        }
    }

    editingKitGroup?.let { grp ->
        GroupKitEditorDialog(
            groupName = grp,
            allItems = allItems,
            allConfigs = allConfigs,
            allParties = allParties,
            onSaveConfig = onSaveQuickConfig,
            onSaveItem = onSaveQuickItem,
            onSaveParty = onSaveQuickParty,
            onDismiss = { editingKitGroup = null }
        )
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveQuickConfig,
            onSaveItem = onSaveQuickItem,
            onSaveParty = onSaveQuickParty,
            onCreated = quickAddCallback,
            onDismiss = { quickAddTarget = null }
        )
    }
}

@Composable
private fun BomLineEditorSection(
    selectedItem: String,
    onSelectItem: (String) -> Unit,
    qtyText: String,
    onQtyChange: (String) -> Unit,
    candidateOptions: List<SearchableOption>,
    bomLines: List<BomLine>,
    onUpdateLines: (List<BomLine>) -> Unit,
    onQuickCreateSubItem: () -> Unit,
    emptyMessage: String,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    var editingIdx by remember { mutableStateOf<Int?>(null) }
    var editingQty by remember { mutableStateOf("1") }

    ErpSearchableDropdownField(
        label = "Select Sub-Item / Part",
        selectedValue = selectedItem,
        options = candidateOptions,
        onSelect = onSelectItem,
        allowCustom = true,
        addNewLabel = "+ Create New Sub-Item",
        onAddNew = onQuickCreateSubItem,
        testTag = "${testTagPrefix}_item_picker"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ErpTextField(
            value = qtyText,
            onValueChange = onQtyChange,
            label = "Qty",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = {
                val qtyVal = qtyText.toDoubleOrNull() ?: 1.0
                val clean = selectedItem.trim()
                if (clean.isNotBlank() && qtyVal > 0.0) {
                    val idx = bomLines.indexOfFirst { it.itemName.equals(clean, true) }
                    val updated = if (idx >= 0) {
                        bomLines.mapIndexed { i, row -> if (i == idx) row.copy(qty = qtyVal) else row }
                    } else {
                        bomLines + BomLine(clean, qtyVal)
                    }
                    onUpdateLines(updated)
                    onSelectItem("")
                    onQtyChange("1")
                }
            },
            enabled = selectedItem.isNotBlank(),
            modifier = Modifier.heightIn(min = 48.dp).testTag("${testTagPrefix}_add_btn"),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
        ) {
            Icon(GvplIcons.Plus, contentDescription = "Add BOM line", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add")
        }
    }
    if (bomLines.isEmpty()) {
        Text(emptyMessage, style = MaterialTheme.typography.bodySmall, color = t.textMeta)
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
                        Text("${idx + 1}. ${line.itemName}", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (editingIdx == idx) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                ErpTextField(editingQty, { editingQty = it }, "Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.width(100.dp))
                                IconButton(
                                    onClick = {
                                        val q = editingQty.toDoubleOrNull()
                                        if (q != null && q > 0.0) {
                                            onUpdateLines(bomLines.mapIndexed { i, r -> if (i == idx) r.copy(qty = q) else r })
                                            editingIdx = null
                                        }
                                    },
                                    modifier = Modifier.testTag("${testTagPrefix}_save_$idx")
                                ) {
                                    Icon(GvplIcons.Check, contentDescription = "Save BOM qty", tint = t.successInk, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { editingIdx = null }) {
                                    Icon(GvplIcons.CloseX, contentDescription = "Cancel qty edit", tint = t.textSecondary, modifier = Modifier.size(16.dp))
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
                                modifier = Modifier.testTag("${testTagPrefix}_edit_$idx")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit BOM qty", tint = t.accentPrimary, modifier = Modifier.size(17.dp))
                            }
                        }
                        IconButton(
                            onClick = {
                                if (editingIdx == idx) editingIdx = null
                                onUpdateLines(bomLines.filterIndexed { i, _ -> i != idx })
                            },
                            modifier = Modifier.testTag("${testTagPrefix}_del_$idx")
                        ) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove BOM item", tint = t.dangerInk, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemConfigFormDialog(
    section: ItemMasterSection,
    initial: ConfigMasterRecord,
    allConfigs: List<ConfigMasterRecord>,
    allItems: List<ItemRecord> = emptyList(),
    allParties: List<PartyRecord> = emptyList(),
    onSaveQuickConfig: (ConfigMasterRecord) -> Unit,
    onSaveQuickItem: (ItemRecord) -> Unit,
    onSaveQuickParty: (PartyRecord) -> Unit,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var code by remember { mutableStateOf(initial.code) }
    var name by remember { mutableStateOf(initial.name) }
    var parentGroup by remember { mutableStateOf(initial.parentGroup.ifBlank { if (section == ItemMasterSection.ITEM_CATEGORY) "NA" else "" }) }
    var category by remember { mutableStateOf(initial.category) }
    var subtitle by remember { mutableStateOf(initial.subtitle) }
    var refCode by remember { mutableStateOf(initial.refCode) }
    var entryType by remember { mutableStateOf(initial.entryType) }
    var symbol by remember { mutableStateOf(initial.symbol.ifBlank { "NOS" }) }
    var ledgerName by remember { mutableStateOf(initial.ledgerName) }
    var numericA by remember { mutableStateOf(initial.numericA.toString()) }
    var numericB by remember { mutableStateOf(initial.numericB.toString()) }
    var flagA by remember { mutableStateOf(initial.flagA) }
    var flagB by remember { mutableStateOf(initial.flagB) }
    var effectIn by remember { mutableStateOf(initial.effectIn.ifBlank { "No" }) }
    var colorCode by remember { mutableStateOf(initial.colorCode) }
    var details by remember { mutableStateOf(initial.details) }
    var selectedProcesses by remember {
        mutableStateOf(initial.expenseNames.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet())
    }

    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var quickAddCallback by remember { mutableStateOf<(String, Double?) -> Unit>({ _, _ -> }) }
    fun openQuickAdd(target: QuickAddTarget, onDone: (String, Double?) -> Unit) {
        quickAddTarget = target
        quickAddCallback = onDone
    }

    val hsnRecords = remember(allConfigs) { allConfigs.filter { it.masterType == "HSN" } }
    val hsnOptions = remember(hsnRecords) {
        hsnRecords.filter { it.code.isNotBlank() }
            .map { SearchableOption(it.code, it.code, it.details.ifBlank { it.name }, "${it.numericA.toInt()}%") }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label }
    }
    val parentCategoryOptions = remember(allConfigs) {
        (listOf(SearchableOption("NA", "NA", "Top-level category")) +
            allConfigs.filter { it.masterType == "ITEM_CATEGORY" }
                .distinctBy { it.name.lowercase() }
                .sortedBy { it.name.lowercase() }
                .map { SearchableOption(it.name, it.name, it.parentGroup, it.code) })
    }
    val categoryOptions = remember(allConfigs) {
        allConfigs.filter { it.masterType == "ITEM_CATEGORY" }
            .distinctBy { it.name.lowercase() }
            .sortedBy { it.name.lowercase() }
            .map { SearchableOption(it.name, it.name, it.parentGroup, it.code) }
    }
    val scrapGroupOptions = remember(allConfigs) {
        (listOf(SearchableOption("Scrap & Waste", "Scrap & Waste", "Default scrap group")) +
            allConfigs.filter { it.masterType == "SCRAP_GROUP" }
                .filter { !it.name.equals("Scrap & Waste", true) }
                .distinctBy { it.name.lowercase() }
                .sortedBy { it.name.lowercase() }
                .map { SearchableOption(it.name, it.name, it.symbol) })
    }
    val uomOptions = remember(allConfigs, symbol) {
        (GvplItemCatalog.defaultUnits + allConfigs.filter { it.masterType == "UOM" }.map { it.name } + listOfNotNull(symbol.takeIf { it.isNotBlank() }))
            .distinctBy { it.lowercase() }
            .map { SearchableOption(it, it) }
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add ${section.label}" else "Edit ${section.label}",
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    masterType = section.key,
                    code = code.trim(),
                    name = name.trim(),
                    parentGroup = parentGroup.trim(),
                    category = category.trim(),
                    subtitle = subtitle.trim(),
                    refCode = refCode.trim(),
                    entryType = entryType.trim(),
                    symbol = symbol.trim(),
                    ledgerName = ledgerName.trim(),
                    numericA = numericA.toDoubleOrNull() ?: 0.0,
                    numericB = numericB.toDoubleOrNull() ?: 0.0,
                    flagA = flagA,
                    flagB = flagB,
                    effectIn = effectIn.trim(),
                    colorCode = colorCode.trim(),
                    expenseNames = selectedProcesses.joinToString(", "),
                    details = details.trim(),
                    status = initial.status.ifBlank { "ACTIVE" }
                )
            )
        }
    ) {
        when (section) {
            ItemMasterSection.ITEM_CATEGORY -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpTextField(code, { code = it }, "Code *", modifier = Modifier.weight(0.7f))
                    ErpSearchableDropdownField(
                        label = "Parent Category *",
                        selectedValue = parentGroup,
                        options = parentCategoryOptions,
                        onSelect = { parentGroup = it },
                        allowCustom = true,
                        addNewLabel = "+ Add Parent Category",
                        onAddNew = { openQuickAdd(QuickAddTarget.ItemCategory("NA")) { created, _ -> parentGroup = created } },
                        modifier = Modifier.weight(1.3f),
                        testTag = "cat_parent_picker"
                    )
                }
                ErpTextField(name, { name = it }, "Category Name *")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { flagA = !flagA }) {
                        Checkbox(checked = flagA, onCheckedChange = { flagA = it })
                        Text("Final Category", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { flagB = !flagB }) {
                        Checkbox(checked = flagB, onCheckedChange = { flagB = it })
                        Text("Is Returnable?", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                    }
                }
                ErpDropdownField("Dimensional Inspection", effectIn, listOf("No", "Yes"), { effectIn = it })
                ErpTextField(details, { details = it }, "Remark", singleLine = false, minLines = 2)
            }

            ItemMasterSection.MACHINE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Machine Code", modifier = Modifier.weight(0.85f))
                    ErpTextField(refCode, { refCode = it }, "Serial No.", modifier = Modifier.weight(1f))
                }
                ErpTextField(name, { name = it }, "Machine Name *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(subtitle, { subtitle = it }, "Make / Brand", modifier = Modifier.weight(1f))
                    ErpTextField(entryType, { entryType = it }, "Installed On", placeholder = "DD-MM-YYYY", modifier = Modifier.weight(1f))
                }
                ErpSearchableDropdownField(
                    label = "Category",
                    selectedValue = category,
                    placeholder = "Machineries",
                    options = categoryOptions,
                    onSelect = { category = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Item Category",
                    onAddNew = { openQuickAdd(QuickAddTarget.ItemCategory("Machineries")) { created, _ -> category = created } },
                    testTag = "machine_category_picker"
                )
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNew = { openQuickAdd(QuickAddTarget.Uom) { created, _ -> symbol = created } },
                    testTag = "machine_uom_picker"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpSearchableDropdownField(
                        label = "HSN Code",
                        selectedValue = ledgerName,
                        options = hsnOptions,
                        onSelect = { chosen ->
                            ledgerName = chosen
                            hsnRecords.firstOrNull { it.code == chosen }?.takeIf { it.numericA > 0 }?.let { numericA = it.numericA.toString() }
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add HSN Code",
                        onAddNew = {
                            openQuickAdd(QuickAddTarget.Hsn) { created, gst ->
                                ledgerName = created
                                if (gst != null && gst > 0.0) numericA = gst.toString()
                            }
                        },
                        modifier = Modifier.weight(1.3f),
                        testTag = "machine_hsn_picker"
                    )
                    ErpTextField(numericA, { numericA = it }, "GST %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.7f))
                }
                ErpTextField(numericB, { numericB = it }, "Machine Price (INR)", keyboardType = KeyboardType.Decimal)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { flagA = !flagA }) {
                    Checkbox(checked = flagA, onCheckedChange = { flagA = it })
                    Text("Preventive Maintenance Required?", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                }
                Text("Assigned Manufacturing Processes", style = MaterialTheme.typography.labelLarge, color = t.textPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ErpConstants.PROCESS_STAGES.forEach { stage ->
                        val active = stage in selectedProcesses
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clickable {
                                    selectedProcesses = if (active) selectedProcesses - stage else selectedProcesses + stage
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = if (active) t.accentPrimary else t.headerSurface,
                            border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border)
                        ) {
                            Text(
                                text = stage,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) MaterialTheme.colorScheme.onPrimary else t.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                ErpTextField(details, { details = it }, "Specification", singleLine = false, minLines = 2)
            }

            ItemMasterSection.GAUGE -> {
                ErpTextField(name, { name = it }, "Gauge / Instrument Name *")
                ErpSearchableDropdownField(
                    label = "Category",
                    selectedValue = category,
                    placeholder = "Gauges & Instruments",
                    options = categoryOptions,
                    onSelect = { category = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Item Category",
                    onAddNew = { openQuickAdd(QuickAddTarget.ItemCategory("Gauges & Instruments")) { created, _ -> category = created } },
                    testTag = "gauge_category_picker"
                )
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNew = { openQuickAdd(QuickAddTarget.Uom) { created, _ -> symbol = created } },
                    testTag = "gauge_uom_picker"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpSearchableDropdownField(
                        label = "HSN Code",
                        selectedValue = ledgerName,
                        options = hsnOptions,
                        onSelect = { chosen ->
                            ledgerName = chosen
                            hsnRecords.firstOrNull { it.code == chosen }?.takeIf { it.numericA > 0 }?.let { numericA = it.numericA.toString() }
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add HSN Code",
                        onAddNew = {
                            openQuickAdd(QuickAddTarget.Hsn) { created, gst ->
                                ledgerName = created
                                if (gst != null && gst > 0.0) numericA = gst.toString()
                            }
                        },
                        modifier = Modifier.weight(1.3f),
                        testTag = "gauge_hsn_picker"
                    )
                    ErpTextField(numericA, { numericA = it }, "GST %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.7f))
                }
                ErpTextField(numericB, { numericB = it }, "Price (INR)", keyboardType = KeyboardType.Decimal)
                ErpTextField(details, { details = it }, "Remark / Calibration Notes", singleLine = false, minLines = 2)
            }

            ItemMasterSection.MATERIAL_GRADE -> {
                ErpTextField(name, { name = it }, "Material Grade *", placeholder = "e.g. ASTM A 182 Gr. F-316/L")
                ErpSearchableDropdownField(
                    label = "Scrap Group *",
                    selectedValue = parentGroup.ifBlank { "Scrap & Waste" },
                    options = scrapGroupOptions,
                    onSelect = { parentGroup = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Scrap Group",
                    onAddNew = { openQuickAdd(QuickAddTarget.ScrapGroup) { created, _ -> parentGroup = created } },
                    testTag = "grade_scrap_picker"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpDropdownField(
                        label = "Colour Code",
                        selectedValue = colorCode,
                        options = GvplItemCatalog.colourCodeOptions,
                        onSelect = { colorCode = it },
                        modifier = Modifier.weight(1f)
                    )
                    val swatch = GvplItemCatalog.colorForGradeCode(colorCode)
                    if (swatch != null) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(1.dp, t.border, CircleShape)
                        )
                    }
                }
            }

            ItemMasterSection.SCRAP_GROUP -> {
                ErpTextField(name, { name = it }, "Scrap Group Name *", placeholder = "e.g. Scrap & Waste")
                ErpSearchableDropdownField(
                    label = "Unit *",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNew = { openQuickAdd(QuickAddTarget.Uom) { created, _ -> symbol = created } },
                    testTag = "scrap_uom_picker"
                )
            }

            else -> Unit
        }
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = onSaveQuickConfig,
            onSaveItem = onSaveQuickItem,
            onSaveParty = onSaveQuickParty,
            onCreated = quickAddCallback,
            onDismiss = { quickAddTarget = null }
        )
    }
}
