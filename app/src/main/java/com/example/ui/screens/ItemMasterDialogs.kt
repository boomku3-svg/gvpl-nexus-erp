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
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpConstants
import com.example.data.GvplItemCatalog
import com.example.data.GvplMaintenanceCatalog
import com.example.data.GvplValveEngineeringCatalog
import com.example.data.ImageThumbHelper
import com.example.data.ItemEngineeringMeta
import com.example.data.ItemMasterSection
import com.example.data.ItemPolicyMeta
import com.example.data.ItemRecord
import com.example.data.ItemValidation
import com.example.data.MachineDowntimeRecord
import com.example.data.PartyRecord
import com.example.data.ValveRoutingStep
import com.example.data.WarehouseBucket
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
    onSave: (ItemRecord) -> Unit,
    onRequestIndentAfterSave: ((ItemRecord, Double) -> Unit)? = null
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
    var uom by remember {
        mutableStateOf(
            initial.uom.ifBlank {
                when (section) {
                    ItemMasterSection.RAW_MATERIAL -> "KGS"
                    ItemMasterSection.PRODUCT_GROUP -> "SET"
                    else -> "NOS"
                }
            }
        )
    }
    var hsnCode by remember { mutableStateOf(initial.hsnCode) }
    var gstPercent by remember {
        mutableStateOf(
            if (initial.id.isBlank()) {
                if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.RAW_MATERIAL) "18" else "0"
            } else {
                val g = initial.gstPercent
                if (g == g.toLong().toDouble()) g.toLong().toString() else g.toString()
            }
        )
    }
    var price by remember { mutableStateOf(initial.price.toString()) }
    var weightKg by remember { mutableStateOf(initial.weightKg.toString()) }
    var minStockQty by remember { mutableStateOf(initial.minStockQty.toString()) }
    var stockQty by remember { mutableStateOf(initial.stockQty.toString()) }
    var mfgStatus by remember {
        mutableStateOf(
            if (initial.id.isBlank()) {
                if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) "Regular" else ""
            } else {
                initial.mfgStatus
            }
        )
    }
    var makeBrand by remember { mutableStateOf(initial.makeBrand) }
    var packingType by remember { mutableStateOf(initial.packingType.ifBlank { "No" }) }
    var remark by remember { mutableStateOf(initial.remark) }
    var imageThumb by remember { mutableStateOf(initial.imageThumb) }
    var isCompressingImg by remember { mutableStateOf(false) }
    var imgError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var raiseIndentAfterSave by remember { mutableStateOf(false) }
    var indentQtyText by remember {
        val def = (initial.minStockQty - initial.stockQty).let { if (it > 0) it else 10.0 }
        mutableStateOf(if (def == def.toLong().toDouble()) def.toLong().toString() else def.toString())
    }

    // BOM & Valve Engineering Metadata (shared for PRODUCT_GROUP, FINISH_GOODS & SEMI_FINISH multi-level BOM)
    val initialMeta = remember(initial.bomSummary) { GvplValveEngineeringCatalog.parseEngMeta(initial.bomSummary) }
    var valveType by remember { mutableStateOf(initialMeta.valveType) }
    var valveSize by remember { mutableStateOf(initialMeta.size.ifBlank { "15MM" }) }
    var pressureClass by remember { mutableStateOf(initialMeta.pressureClass.ifBlank { "800#" }) }
    var endConnection by remember { mutableStateOf(initialMeta.endConnection.ifBlank { "SW (Socket Weld)" }) }
    var rmWeightKgPerPc by remember { mutableStateOf(if (initialMeta.rmWeightKgPerPc > 0.0) initialMeta.rmWeightKgPerPc.toString() else "") }
    var routingDaysText by remember { mutableStateOf(if (initialMeta.totalRoutingDays > 0.0) initialMeta.totalRoutingDays.toString() else "") }
    var routingSteps by remember { mutableStateOf(initialMeta.routingSteps) }

    var bomLines by remember { mutableStateOf(BomSerializer.parse(initial.bomSummary)) }
    var selectedBomItem by remember { mutableStateOf("") }
    var bomLineQty by remember { mutableStateOf("1") }
    var policy by remember(initial.id, initial.bomSummary, section) {
        mutableStateOf(
            if (initial.id.isNotBlank() || initial.bomSummary.isNotBlank()) {
                EnterpriseUpgradeEngine.parseItemPolicyMeta(initial.copy(itemType = section.key))
            } else {
                EnterpriseUpgradeEngine.defaultPolicyForItemType(section.key)
            }
        )
    }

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
            .map {
                val isInv = it.numericC > it.numericA && kotlin.math.abs((it.numericA + it.numericB) - it.numericC) < 0.01
                val igst = if (isInv) it.numericC else it.numericA
                val desc = it.details.ifBlank { it.name }
                val label = if (desc.isNotBlank()) "${it.code} - $desc" else it.code
                SearchableOption(it.code, label, desc, "${igst.toInt()}% GST")
            }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.value }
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
            .map { SearchableOption(it.uppercase(), GvplItemCatalog.uomDisplayLabel(it)) }
    }
    val gstSelectOptions = remember(gstPercent) {
        val base = GvplItemCatalog.gstRateOptions
        val cur = gstPercent.trim().ifBlank { "0" }
        val extra = if (base.none { it.first == cur }) listOf(cur to GvplItemCatalog.formatGstLabel(cur)) else emptyList()
        base + extra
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
    val rolledUpGroupPartsCount = remember(attachedGroups, allItems) {
        attachedGroups.sumOf { grp ->
            allItems.firstOrNull { it.itemType == "PRODUCT_GROUP" && it.itemName.equals(grp, true) }
                ?.let { BomSerializer.parse(it.bomSummary).size } ?: 0
        }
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

    val isEditingExisting = initial.id.isNotBlank()
    val liveValidation = remember(
        section, initial, itemCode, itemName, attachedGroups, customerName, enquiryStatus,
        materialGrade, category, uom, hsnCode, gstPercent, price, weightKg, minStockQty,
        stockQty, mfgStatus, makeBrand, packingType, bomLines, allItems
    ) {
        val candidate = initial.copy(
            itemType = section.key,
            itemCode = itemCode,
            itemName = itemName,
            groupName = if (section == ItemMasterSection.FINISH_GOODS) BomSerializer.serializeGroups(attachedGroups) else "",
            customerName = customerName,
            enquiryStatus = if (section == ItemMasterSection.FINISH_GOODS) enquiryStatus else "EXISTING",
            materialGrade = materialGrade,
            category = if (section == ItemMasterSection.PRODUCT_GROUP) "Product Group" else category,
            uom = uom,
            hsnCode = hsnCode,
            mfgStatus = mfgStatus,
            makeBrand = makeBrand,
            packingType = packingType,
            bomSummary = BomSerializer.serialize(bomLines)
        )
        ItemValidation.validateAndNormalizeItem(
            raw = candidate,
            existingItems = allItems,
            gstPercentText = gstPercent,
            priceText = price,
            weightKgText = weightKg,
            minStockQtyText = minStockQty,
            stockQtyText = if (isEditingExisting) null else stockQty,
            lockStockOnEdit = true
        )
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add ${section.label}" else "Update ${section.label}",
        onDismiss = onDismiss,
        confirmEnabled = !isCompressingImg,
        onConfirm = {
            if (!liveValidation.isValid) {
                formError = liveValidation.hardErrors.joinToString("\n")
                return@ErpFormDialog
            }
            // Auto-commit any pending picked BOM sub-item so nothing selected is accidentally lost on Save
            val supportsBom = section == ItemMasterSection.PRODUCT_GROUP || section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH
            val finalBomLines = if (supportsBom) {
                val pendingName = selectedBomItem.trim()
                val pendingQty = bomLineQty.toDoubleOrNull() ?: 1.0
                if (pendingName.isNotBlank() && pendingQty > 0.0) {
                    val idx = bomLines.indexOfFirst { it.itemName.equals(pendingName, true) }
                    if (idx >= 0) bomLines.mapIndexed { i, r -> if (i == idx) r.copy(qty = pendingQty) else r }
                    else bomLines + BomLine(pendingName, pendingQty)
                } else bomLines
            } else bomLines

            val builtEngMeta = if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                val rmWt = rmWeightKgPerPc.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
                if (rmWeightKgPerPc.isNotBlank() && (rmWt == null || !rmWt.isFinite() || rmWt < 0.0)) {
                    formError = "RM Weight / Pc must be a valid non-negative number."
                    return@ErpFormDialog
                }
                val rDays = routingDaysText.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
                if (routingDaysText.isNotBlank() && (rDays == null || !rDays.isFinite() || rDays < 0.0)) {
                    formError = "Total Routing Days must be a valid non-negative number."
                    return@ErpFormDialog
                }
                ItemEngineeringMeta(
                    valveType = valveType.trim(),
                    size = if (valveType.isNotBlank()) valveSize.trim() else "",
                    pressureClass = if (valveType.isNotBlank()) pressureClass.trim() else "",
                    endConnection = if (valveType.isNotBlank()) endConnection.trim() else "",
                    rmWeightKgPerPc = rmWt ?: 0.0,
                    totalRoutingDays = rDays ?: routingSteps.sumOf { it.days },
                    routingSteps = routingSteps
                )
            } else null

            formError = null
            val baseBomSummary = if (supportsBom) {
                GvplValveEngineeringCatalog.serializeBomWithMeta(finalBomLines, builtEngMeta)
            } else {
                initial.bomSummary
            }
            val builtRecord = liveValidation.normalized.copy(
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(baseBomSummary, policy),
                imageThumb = if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) imageThumb else "",
                remark = remark.trim()
            )
            onSave(builtRecord)
            if (raiseIndentAfterSave && section != ItemMasterSection.PRODUCT_GROUP) {
                val reqQty = indentQtyText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 10.0
                onRequestIndentAfterSave?.invoke(builtRecord, reqQty)
            }
        }
    ) {
        if (!formError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item_form_error_banner")
            ) {
                Text(
                    text = formError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.dangerInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        } else if (liveValidation.softWarnings.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item_form_warning_banner")
            ) {
                Text(
                    text = "Optional blanks: " + liveValidation.softWarnings.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        if (section == ItemMasterSection.PRODUCT_GROUP) {
            ErpTextField(itemName, { itemName = it; formError = null }, "Group Name *", placeholder = "e.g. 15MM RB GATE VALVE 800# A-105 SOCKET WELD")
            HorizontalDivider(color = t.border)
            Text("Product Group BOM Parts (${bomLines.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
            BomLineEditorSection(
                selectedItem = selectedBomItem,
                onSelectItem = { selectedBomItem = it },
                qtyText = bomLineQty,
                onQtyChange = { bomLineQty = it },
                candidateOptions = bomCandidateItems,
                bomLines = bomLines,
                onUpdateLines = { bomLines = it },
                onQuickCreateSubItem = { q, onCreatedName ->
                    openQuickAdd(QuickAddTarget.SubItem("SEMI_FINISH", initialQuery = q)) { created, _ ->
                        onCreatedName(created)
                    }
                },
                emptyMessage = "No items added to this Product Group yet. Select an item above and tap + Add.",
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
                ErpTextField(itemCode, { itemCode = it; formError = null }, "Item Code", modifier = Modifier.weight(0.8f))
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = uom,
                    options = uomOptions,
                    onSelect = { uom = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.Uom(initialQuery = q)) { created, _ -> uom = created } },
                    modifier = Modifier.weight(1.2f),
                    testTag = "item_uom_picker"
                )
            }
            ErpTextField(itemName, { itemName = it; formError = null }, "Item Name *")

            if (section == ItemMasterSection.FINISH_GOODS) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.accentBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "GVPL Valve Engineering Catalog & Auto-BOM (34 Types)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                        ErpSearchableDropdownField(
                            label = "Valve Type",
                            selectedValue = valveType,
                            placeholder = "Select Valve Type (FB Ball, Gate, Y-Globe, Knife Gate, Strainer...)",
                            options = GvplValveEngineeringCatalog.valveTypes.map {
                                SearchableOption(it.label, it.label, it.categoryName, it.family)
                            },
                            onSelect = { valveType = it },
                            testTag = "valve_type_picker"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ErpDropdownField(
                                label = "Size",
                                selectedValue = valveSize,
                                options = GvplValveEngineeringCatalog.valveSizes,
                                onSelect = { valveSize = it },
                                modifier = Modifier.weight(1f)
                            )
                            ErpDropdownField(
                                label = "Class / Rating",
                                selectedValue = pressureClass,
                                options = GvplValveEngineeringCatalog.pressureClasses,
                                onSelect = { pressureClass = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        ErpDropdownField(
                            label = "End Connection",
                            selectedValue = endConnection,
                            options = GvplValveEngineeringCatalog.endConnections,
                            onSelect = { endConnection = it }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ErpTextField(
                                value = rmWeightKgPerPc,
                                onValueChange = { rmWeightKgPerPc = it },
                                label = "Raw Bar Wt (Kg/Pc)",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(1f)
                            )
                            ErpTextField(
                                value = routingDaysText,
                                onValueChange = { routingDaysText = it },
                                label = "Std Routing (Days)",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = {
                                val chosenType = valveType.ifBlank { GvplValveEngineeringCatalog.valveTypes.first().label }
                                val tpl = GvplValveEngineeringCatalog.buildValveTemplate(
                                    valveTypeLabel = chosenType,
                                    size = valveSize,
                                    pressureClass = pressureClass,
                                    endConnection = endConnection,
                                    materialGrade = materialGrade
                                )
                                valveType = tpl.meta.valveType
                                if (itemCode.isBlank()) itemCode = tpl.suggestedCode
                                if (itemName.isBlank()) itemName = tpl.suggestedName
                                category = tpl.categoryName
                                if (hsnCode.isBlank()) hsnCode = tpl.hsnCode
                                weightKg = tpl.estimatedWeightKg.toString()
                                rmWeightKgPerPc = tpl.rmWeightKgPerPc.toString()
                                routingDaysText = tpl.meta.totalRoutingDays.toString()
                                routingSteps = tpl.meta.routingSteps
                                bomLines = tpl.bomLines
                                formError = null
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("load_valve_template_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Load Standard Valve BOM, Weight & Process Routing")
                        }
                        if (routingSteps.isNotEmpty()) {
                            Text(
                                text = "Routing (${routingSteps.size} stages • ${routingDaysText.ifBlank { routingSteps.sumOf { it.days }.toString() }}d): " +
                                    routingSteps.joinToString(" -> ") { "${it.stage} (${it.days}d${if (it.outsourced) " JW" else ""})" },
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                    }
                }
                HorizontalDivider(color = t.border)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.accentContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, t.accentBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Complete Valve Assembly BOM",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "${attachedGroups.size} Product Groups ($rolledUpGroupPartsCount kit parts) + ${bomLines.size} Direct Sub-Items",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        Text(
                            text = "${rolledUpGroupPartsCount + bomLines.size} PARTS",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                    }
                }

                Text("1. Group Name / Product Groups (${attachedGroups.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                ErpSearchableDropdownField(
                    label = "Attach Product Group",
                    selectedValue = "",
                    placeholder = "Select Product Group or tap + to create...",
                    options = productGroupOptions,
                    onSelect = { chosen -> attachGroupName(chosen) },
                    allowCustom = true,
                    addNewLabel = "+ Create New Product Group",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.ProductGroup(initialQuery = q)) { created, _ -> attachGroupName(created) } },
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
                                        Icon(GvplIcons.EditPen, contentDescription = "Inspect or edit $grp kit", tint = t.warningInk, modifier = Modifier.size(16.dp))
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
                    onQuickCreateSubItem = { q, onCreatedName ->
                        openQuickAdd(QuickAddTarget.SubItem("SEMI_FINISH", initialQuery = q)) { created, _ ->
                            onCreatedName(created)
                        }
                    },
                    emptyMessage = "No direct sub-items linked yet. Add individual parts here alongside Product Groups.",
                    testTagPrefix = "fg_bom"
                )
                HorizontalDivider(color = t.border)
            }

            if (section == ItemMasterSection.SEMI_FINISH) {
                HorizontalDivider(color = t.border)
                Text("Multi-Level Sub-BOM (Raw Bar / Forging / Components) (${bomLines.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(rmWeightKgPerPc, { rmWeightKgPerPc = it }, "Raw Material Wt (Kg/Pc)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(routingDaysText, { routingDaysText = it }, "Machining Cycle (Days)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                BomLineEditorSection(
                    selectedItem = selectedBomItem,
                    onSelectItem = { selectedBomItem = it },
                    qtyText = bomLineQty,
                    onQtyChange = { bomLineQty = it },
                    candidateOptions = bomCandidateItems,
                    bomLines = bomLines,
                    onUpdateLines = { bomLines = it },
                    onQuickCreateSubItem = { q, onCreatedName ->
                        openQuickAdd(QuickAddTarget.SubItem("RAW_MATERIAL", initialQuery = q)) { created, _ ->
                            onCreatedName(created)
                        }
                    },
                    emptyMessage = "Link Raw Material (Round Bar / Forging kg) so Sales Orders auto-explode multi-level shortages.",
                    testTagPrefix = "sfg_bom"
                )
                HorizontalDivider(color = t.border)
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                ErpSearchableDropdownField(
                    label = "Customer Name",
                    selectedValue = customerName,
                    placeholder = "Select Party or tap + to add...",
                    options = customerOptions,
                    onSelect = { customerName = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Customer / Lead",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.Customer(initialQuery = q)) { created, _ -> customerName = created } },
                    testTag = "item_customer_picker"
                )
            }

            if (section != ItemMasterSection.PACKING_MATERIAL) {
                ErpSearchableDropdownField(
                    label = "Material Grade",
                    selectedValue = materialGrade,
                    placeholder = "Select Material Grade or tap + to add...",
                    options = gradeOptions,
                    onSelect = { materialGrade = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Material Grade",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.MaterialGrade(initialQuery = q)) { created, _ -> materialGrade = created } },
                    testTag = "item_grade_picker"
                )
            }

            ErpSearchableDropdownField(
                label = "Category *",
                selectedValue = category,
                placeholder = "Select Category or tap + to add...",
                options = categoryOptions,
                onSelect = { category = it; formError = null },
                allowCustom = true,
                addNewLabel = "+ Add Item Category",
                onAddNewWithQuery = { q ->
                    openQuickAdd(QuickAddTarget.ItemCategory(parentSectionLabel, initialQuery = q)) { created, _ ->
                        category = created
                        formError = null
                    }
                },
                testTag = "item_category_picker"
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ErpSearchableDropdownField(
                    label = "HSN Code",
                    selectedValue = hsnCode,
                    placeholder = "Select HSN Code...",
                    options = hsnOptions,
                    onSelect = { chosen ->
                        hsnCode = chosen
                        hsnRecords.firstOrNull { it.code.equals(chosen, true) }?.let {
                            val isInv = it.numericC > it.numericA && kotlin.math.abs((it.numericA + it.numericB) - it.numericC) < 0.01
                            val g = if (isInv) it.numericC else it.numericA
                            gstPercent = if (g == g.toLong().toDouble()) g.toLong().toString() else g.toString()
                        }
                    },
                    allowCustom = true,
                    addNewLabel = "+ Add HSN Code",
                    onAddNewWithQuery = { q ->
                        openQuickAdd(QuickAddTarget.Hsn(initialQuery = q)) { created, gst ->
                            hsnCode = created
                            if (gst != null) {
                                gstPercent = if (gst == gst.toLong().toDouble()) gst.toLong().toString() else gst.toString()
                            }
                        }
                    },
                    modifier = Modifier.weight(1.25f),
                    testTag = "item_hsn_picker"
                )
                ErpDropdownField(
                    label = "GST (%)",
                    selectedValue = GvplItemCatalog.formatGstLabel(gstPercent),
                    options = gstSelectOptions.map { it.second },
                    onSelect = { chosenLabel ->
                        gstPercent = gstSelectOptions.firstOrNull { it.second == chosenLabel }?.first ?: "0"
                    },
                    modifier = Modifier.weight(0.75f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(price, { price = it }, "Price (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                if (section != ItemMasterSection.CONSUMABLE) {
                    ErpTextField(weightKg, { weightKg = it }, "Weight (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                } else {
                    ErpTextField(makeBrand, { makeBrand = it }, "Make / Brand", modifier = Modifier.weight(1f))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                ErpTextField(minStockQty, { minStockQty = it; formError = null }, "Min. Stock Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                if (isEditingExisting) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = t.pageBackground,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("item_stock_locked_box")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = "Current Stock (Locked)",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )
                            Text(
                                text = "${ErpFormatters.qty(initial.stockQty)} ${uom.ifBlank { "NOS" }}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "Update via Store Stock Adjustment",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary
                            )
                        }
                    }
                } else {
                    ErpTextField(stockQty, { stockQty = it; formError = null }, "Opening Stock Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH) {
                ErpSearchableDropdownField(
                    label = "MFG Status",
                    selectedValue = mfgStatus,
                    placeholder = "Select MFG Status...",
                    options = mfgStatusOptions,
                    onSelect = { mfgStatus = it },
                    allowCustom = true,
                    addNewLabel = "+ Add MFG Status",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.MfgStatus(initialQuery = q)) { created, _ -> mfgStatus = created } },
                    testTag = "item_mfg_status_picker"
                )
            }

            if (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH || section == ItemMasterSection.PACKING_MATERIAL) {
                ErpSearchableDropdownField(
                    label = "Packing Type",
                    selectedValue = packingType,
                    placeholder = "Select Packing Type...",
                    options = packingTypeOptions,
                    onSelect = { packingType = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Packing Type",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.PackingType(initialQuery = q)) { created, _ -> packingType = created } },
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

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Planning, Tracking & QC Policy Rules",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpDropdownField(
                            label = "Procurement",
                            selectedValue = policy.procurementType,
                            options = listOf("PURCHASE", "MANUFACTURE"),
                            onSelect = { policy = policy.copy(procurementType = it) },
                            modifier = Modifier.weight(1f)
                        )
                        ErpDropdownField(
                            label = "Tracking Rule",
                            selectedValue = policy.trackingRule,
                            options = listOf("LOT_HEAT", "SERIALIZED", "NONE"),
                            onSelect = { policy = policy.copy(trackingRule = it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpDropdownField(
                            label = "QC Policy",
                            selectedValue = policy.qcPolicy,
                            options = listOf("QC_REQUIRED", "SELF_CERTIFIED"),
                            onSelect = { policy = policy.copy(qcPolicy = it) },
                            modifier = Modifier.weight(1f)
                        )
                        ErpDropdownField(
                            label = "Warehouse",
                            selectedValue = policy.defaultSourceWarehouse.id,
                            options = WarehouseBucket.SEVEN_BUCKETS.map { it.id },
                            onSelect = { policy = policy.copy(defaultSourceWarehouse = WarehouseBucket.fromId(it)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(
                            value = policy.lotPrefixRule,
                            onValueChange = { policy = policy.copy(lotPrefixRule = it) },
                            label = "Lot Prefix",
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = policy.leadTimeDays.toString(),
                            onValueChange = { v -> policy = policy.copy(leadTimeDays = v.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0) },
                            label = "Lead Time (Days)",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
            if (onRequestIndentAfterSave != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (raiseIndentAfterSave) t.accentContainer else t.headerSurface,
                    border = BorderStroke(1.dp, if (raiseIndentAfterSave) t.accentBorder else t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { raiseIndentAfterSave = !raiseIndentAfterSave }
                        ) {
                            Checkbox(
                                checked = raiseIndentAfterSave,
                                onCheckedChange = { raiseIndentAfterSave = it }
                            )
                            Text(
                                text = "Need to buy? Raise Purchase Indent after saving",
                                style = MaterialTheme.typography.labelLarge,
                                color = t.textPrimary
                            )
                        }
                        if (raiseIndentAfterSave) {
                            ErpTextField(
                                value = indentQtyText,
                                onValueChange = { indentQtyText = it },
                                label = "Indent Qty ($uom)",
                                keyboardType = KeyboardType.Decimal
                            )
                        }
                    }
                }
            }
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
    onQuickCreateSubItem: (initialQuery: String, onCreated: (String) -> Unit) -> Unit,
    emptyMessage: String,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    var editingIdx by remember { mutableStateOf<Int?>(null) }
    var editingItemName by remember { mutableStateOf("") }
    var editingQty by remember { mutableStateOf("1") }

    ErpSearchableDropdownField(
        label = "Item Name *",
        selectedValue = selectedItem,
        placeholder = "Select Item or tap + to add directly...",
        options = candidateOptions,
        onSelect = onSelectItem,
        allowCustom = true,
        addNewLabel = "+ Create New Sub-Item",
        onAddNewWithQuery = { q -> onQuickCreateSubItem(q) { created -> onSelectItem(created) } },
        testTag = "${testTagPrefix}_item_picker"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ErpTextField(
            value = qtyText,
            onValueChange = onQtyChange,
            label = "Qty *",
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
            colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
        ) {
            Icon(GvplIcons.Plus, contentDescription = "Add BOM line", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add")
        }
    }
    if (bomLines.isEmpty()) {
        Text(emptyMessage, style = MaterialTheme.typography.bodySmall, color = t.textMeta)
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
                                options = candidateOptions,
                                onSelect = { editingItemName = it },
                                allowCustom = true,
                                addNewLabel = "+ Create New Sub-Item",
                                onAddNewWithQuery = { q -> onQuickCreateSubItem(q) { created -> editingItemName = created } },
                                testTag = "${testTagPrefix}_edit_item_$idx"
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
                                            onUpdateLines(bomLines.mapIndexed { i, r -> if (i == idx) r.copy(itemName = nm, qty = q) else r })
                                            editingIdx = null
                                        }
                                    },
                                    modifier = Modifier.testTag("${testTagPrefix}_save_$idx")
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
                            Row(modifier = Modifier.width(96.dp), horizontalArrangement = Arrangement.End) {
                                IconButton(
                                    onClick = {
                                        editingIdx = idx
                                        editingItemName = line.itemName
                                        editingQty = ErpFormatters.qty(line.qty)
                                    },
                                    modifier = Modifier.size(48.dp).testTag("${testTagPrefix}_edit_$idx")
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit BOM row", tint = t.warningInk, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (editingIdx == idx) editingIdx = null
                                        onUpdateLines(bomLines.filterIndexed { i, _ -> i != idx })
                                    },
                                    modifier = Modifier.size(48.dp).testTag("${testTagPrefix}_del_$idx")
                                ) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Remove BOM item", tint = t.dangerInk, modifier = Modifier.size(16.dp))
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

    var configError by remember { mutableStateOf<String?>(null) }

    val hsnRecords = remember(allConfigs) { allConfigs.filter { it.masterType == "HSN" } }
    val hsnOptions = remember(hsnRecords) {
        hsnRecords.filter { it.code.isNotBlank() }
            .map {
                val desc = it.details.ifBlank { it.name }
                val label = if (desc.isNotBlank()) "${it.code} - $desc" else it.code
                SearchableOption(it.code, label, desc, "${it.numericA.toInt()}% GST")
            }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.value }
    }
    val parentCategoryOptions = remember(allConfigs) {
        val roots = listOf(SearchableOption("NA", "NA (Root Category)", "Top-level category")) +
            GvplItemCatalog.rootCategoryNames.map { SearchableOption(it, it, "Standard Root") }
        val custom = allConfigs.filter { it.masterType == "ITEM_CATEGORY" && it.id != initial.id }
            .sortedBy { it.name.lowercase() }
            .map { SearchableOption(it.name, it.name, it.parentGroup, it.code) }
        (roots + custom).distinctBy { it.value.lowercase() }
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
            .map { SearchableOption(it.uppercase(), GvplItemCatalog.uomDisplayLabel(it)) }
    }

    val liveConfigValidation = remember(section, initial, code, name, parentGroup, category, subtitle, refCode, entryType, symbol, ledgerName, numericA, numericB, flagA, flagB, effectIn, colorCode, selectedProcesses, details, allConfigs) {
        val candidate = initial.copy(
            masterType = section.key,
            code = code,
            name = name,
            parentGroup = parentGroup,
            category = category,
            subtitle = subtitle,
            refCode = refCode,
            entryType = entryType,
            symbol = symbol,
            ledgerName = ledgerName,
            numericB = numericB.toDoubleOrNull() ?: 0.0,
            flagA = flagA,
            flagB = flagB,
            effectIn = effectIn,
            colorCode = colorCode,
            expenseNames = selectedProcesses.joinToString(", "),
            details = details,
            status = initial.status.ifBlank { "ACTIVE" }
        )
        ItemValidation.validateItemConfigMaster(
            raw = candidate,
            existingConfigs = allConfigs,
            gstText = if (section == ItemMasterSection.MACHINE || section == ItemMasterSection.GAUGE) numericA else null
        )
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Add ${section.label}" else "Update ${section.label}",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            if (!liveConfigValidation.isValid) {
                configError = liveConfigValidation.hardErrors.joinToString("\n")
                return@ErpFormDialog
            }
            if ((section == ItemMasterSection.MACHINE || section == ItemMasterSection.GAUGE) && numericB.isNotBlank()) {
                val parsedPrice = numericB.trim().toDoubleOrNull()
                if (parsedPrice == null || !parsedPrice.isFinite() || parsedPrice < 0.0) {
                    configError = "Price must be a valid non-negative number."
                    return@ErpFormDialog
                }
            }
            configError = null
            onSave(liveConfigValidation.normalized)
        }
    ) {
        if (!configError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = configError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.dangerInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        } else if (liveConfigValidation.softWarnings.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Optional blanks: " + liveConfigValidation.softWarnings.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
        when (section) {
            ItemMasterSection.ITEM_CATEGORY -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpTextField(name, { name = it; configError = null }, "Category Name *", modifier = Modifier.weight(1.3f))
                    ErpDropdownField(
                        label = "Final Category",
                        selectedValue = if (flagA) "Yes" else "No",
                        options = listOf("No", "Yes"),
                        onSelect = { flagA = it == "Yes" },
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpSearchableDropdownField(
                        label = "Parent Category *",
                        selectedValue = parentGroup,
                        placeholder = "Select Parent Category...",
                        options = parentCategoryOptions,
                        onSelect = { parentGroup = it },
                        allowCustom = true,
                        addNewLabel = "+ Add Parent Category",
                        onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.ItemCategory("NA", initialQuery = q)) { created, _ -> parentGroup = created } },
                        modifier = Modifier.weight(1.3f),
                        testTag = "cat_parent_picker"
                    )
                    ErpTextField(code, { code = it; configError = null }, "Code *", modifier = Modifier.weight(0.7f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField(
                        label = "Is Returnable?",
                        selectedValue = if (flagB) "Yes" else "No",
                        options = listOf("No", "Yes"),
                        onSelect = { flagB = it == "Yes" },
                        modifier = Modifier.weight(1f)
                    )
                    ErpDropdownField(
                        label = "Dimensional Inspection",
                        selectedValue = effectIn,
                        options = listOf("No", "Yes"),
                        onSelect = { effectIn = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                ErpTextField(details, { details = it }, "Remark", singleLine = false, minLines = 2)
            }

            ItemMasterSection.MACHINE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(code, { code = it }, "Machine Code", modifier = Modifier.weight(0.85f))
                    ErpTextField(refCode, { refCode = it }, "Serial No.", modifier = Modifier.weight(1f))
                }
                ErpTextField(name, { name = it; configError = null }, "Machine Name *")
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
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.ItemCategory("Machineries", initialQuery = q)) { created, _ -> category = created } },
                    testTag = "machine_category_picker"
                )
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.Uom(initialQuery = q)) { created, _ -> symbol = created } },
                    testTag = "machine_uom_picker"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpSearchableDropdownField(
                        label = "HSN Code",
                        selectedValue = ledgerName,
                        options = hsnOptions,
                        onSelect = { chosen ->
                            ledgerName = chosen
                            hsnRecords.firstOrNull { it.code.equals(chosen, true) }?.takeIf { it.numericA > 0 }?.let { numericA = it.numericA.toString() }
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add HSN Code",
                        onAddNewWithQuery = { q ->
                            openQuickAdd(QuickAddTarget.Hsn(initialQuery = q)) { created, gst ->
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
                ErpTextField(name, { name = it; configError = null }, "Gauge / Instrument Name *")
                ErpSearchableDropdownField(
                    label = "Category",
                    selectedValue = category,
                    placeholder = "Gauges & Instruments",
                    options = categoryOptions,
                    onSelect = { category = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Item Category",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.ItemCategory("Gauges & Instruments", initialQuery = q)) { created, _ -> category = created } },
                    testTag = "gauge_category_picker"
                )
                ErpSearchableDropdownField(
                    label = "UOM",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.Uom(initialQuery = q)) { created, _ -> symbol = created } },
                    testTag = "gauge_uom_picker"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ErpSearchableDropdownField(
                        label = "HSN Code",
                        selectedValue = ledgerName,
                        options = hsnOptions,
                        onSelect = { chosen ->
                            ledgerName = chosen
                            hsnRecords.firstOrNull { it.code.equals(chosen, true) }?.takeIf { it.numericA > 0 }?.let { numericA = it.numericA.toString() }
                        },
                        allowCustom = true,
                        addNewLabel = "+ Add HSN Code",
                        onAddNewWithQuery = { q ->
                            openQuickAdd(QuickAddTarget.Hsn(initialQuery = q)) { created, gst ->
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
                ErpTextField(name, { name = it; configError = null }, "Material Grade *", placeholder = "e.g. ASTM A 182 Gr. F-316/L")
                ErpSearchableDropdownField(
                    label = "Scrap Group *",
                    selectedValue = parentGroup.ifBlank { "Scrap & Waste" },
                    options = scrapGroupOptions,
                    onSelect = { parentGroup = it },
                    allowCustom = true,
                    addNewLabel = "+ Add Scrap Group",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.ScrapGroup(initialQuery = q)) { created, _ -> parentGroup = created } },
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
                ErpTextField(name, { name = it; configError = null }, "Scrap Group Name *", placeholder = "e.g. Scrap & Waste")
                ErpSearchableDropdownField(
                    label = "Unit *",
                    selectedValue = symbol,
                    options = uomOptions,
                    onSelect = { symbol = it.uppercase() },
                    allowCustom = true,
                    addNewLabel = "+ Add New UOM",
                    onAddNewWithQuery = { q -> openQuickAdd(QuickAddTarget.Uom(initialQuery = q)) { created, _ -> symbol = created } },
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

@Composable
fun MachineActivityScheduleDialog(
    machine: ConfigMasterRecord,
    activities: List<ConfigMasterRecord>,
    employees: List<EmployeeRecord>,
    onDismiss: () -> Unit,
    onSave: (MachineDowntimeRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val activityOptions = remember(activities) {
        activities.filter { it.status != "INACTIVE" }
            .sortedBy { it.name }
            .map { act ->
                com.example.ui.components.SearchableOption(
                    value = act.name,
                    label = act.name,
                    sublabel = act.subtitle.ifBlank { act.category.ifBlank { "Preventive Check" } }
                )
            }
    }
    val empOptions = remember(employees) {
        employees.sortedBy { it.name }.map { emp ->
            com.example.ui.components.SearchableOption(
                value = emp.name,
                label = emp.name,
                sublabel = "${emp.empCode} | ${emp.department}"
            )
        }
    }

    var activityName by remember(machine.id) { mutableStateOf(activityOptions.firstOrNull()?.value ?: "General Preventive Check") }
    var frequency by remember(machine.id) { mutableStateOf("Monthly") }
    var scheduleDate by remember(machine.id) { mutableStateOf(GvplMaintenanceCatalog.todayIso()) }
    var dueDate by remember(machine.id) {
        mutableStateOf(GvplMaintenanceCatalog.computeNextDueDate(GvplMaintenanceCatalog.todayIso(), "Monthly"))
    }
    var assignedTo by remember(machine.id) { mutableStateOf("") }
    var remark by remember(machine.id) { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Machine Activity — ${machine.name}",
        confirmLabel = "Schedule PM Plan",
        onDismiss = onDismiss,
        onConfirm = {
            if (activityName.isBlank()) {
                errorText = "Maintenance Activity Name is required."
                return@ErpFormDialog
            }
            onSave(
                MachineDowntimeRecord(
                    recordType = "PM_PLAN",
                    machineName = machine.name,
                    department = "Production",
                    category = "PREVENTIVE",
                    status = "OPEN",
                    workflowStage = "PLANNED",
                    activityName = activityName.trim(),
                    frequency = frequency.trim().ifBlank { "Monthly" },
                    lastMaintenanceDate = GvplMaintenanceCatalog.todayDmy(),
                    scheduleDate = scheduleDate.trim().ifBlank { GvplMaintenanceCatalog.todayIso() },
                    dueDate = dueDate.trim().ifBlank {
                        GvplMaintenanceCatalog.computeNextDueDate(scheduleDate.trim(), frequency)
                    },
                    assignedTo = assignedTo.trim(),
                    remark = remark.trim()
                )
            )
        }
    ) {
        if (errorText != null) {
            Text(
                text = errorText.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = t.dangerInk
            )
        }
        Text(
            text = "Machine: ${machine.code.ifBlank { "MCH" }} | ${machine.name} | Process: ${machine.expenseNames.ifBlank { "Shop Floor" }}",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        ErpSearchableDropdownField(
            label = "Preventive Activity *",
            selectedValue = activityName,
            options = activityOptions,
            onSelect = { chosen ->
                activityName = chosen
                errorText = null
                activities.firstOrNull { it.name.equals(chosen, true) }?.let { act ->
                    val freqs = GvplMaintenanceCatalog.parseFrequencies(act)
                    if (freqs.isNotEmpty()) {
                        frequency = freqs.first()
                        dueDate = GvplMaintenanceCatalog.computeNextDueDate(scheduleDate, frequency)
                    }
                }
            },
            allowCustom = true,
            testTag = "machine_pm_activity_picker"
        )
        ErpDropdownField(
            label = "Frequency",
            selectedValue = frequency,
            options = GvplMaintenanceCatalog.FREQUENCIES,
            onSelect = { chosen ->
                frequency = chosen
                dueDate = GvplMaintenanceCatalog.computeNextDueDate(scheduleDate, chosen)
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = scheduleDate,
                onValueChange = { scheduleDate = it },
                label = "Schedule Date (YYYY-MM-DD)",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = dueDate,
                onValueChange = { dueDate = it },
                label = "Next Due Date",
                modifier = Modifier.weight(1f)
            )
        }
        ErpSearchableDropdownField(
            label = "Assigned Technician / Engineer",
            selectedValue = assignedTo,
            options = empOptions,
            onSelect = { assignedTo = it },
            allowCustom = true,
            testTag = "machine_pm_assignee_picker"
        )
        ErpTextField(
            value = remark,
            onValueChange = { remark = it },
            label = "Checklist / PM Notes",
            singleLine = false,
            minLines = 2
        )
    }
}

