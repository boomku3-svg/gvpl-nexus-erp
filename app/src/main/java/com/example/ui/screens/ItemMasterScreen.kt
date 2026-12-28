package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BomSerializer
import com.example.data.ConfigMasterRecord
import com.example.data.ErpDestination
import com.example.data.GvplItemCatalog
import com.example.data.ImageThumbHelper
import com.example.data.ItemMasterSection
import com.example.data.ItemRecord
import com.example.data.ItemValidation
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.StoreTxnRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.CloudWindowFooterBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.components.rememberDebouncedValue
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@Composable
fun ItemMasterScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()

    var activeSection by remember { mutableStateOf(ItemMasterSection.FINISH_GOODS) }
    var enquiryFilter by remember { mutableStateOf("EXISTING") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ItemRecord?>(null) }
    var editingConfig by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var inspectingItem by remember { mutableStateOf<ItemRecord?>(null) }
    var workbenchItem by remember { mutableStateOf<ItemRecord?>(null) }
    var schedulingMachine by remember { mutableStateOf<ConfigMasterRecord?>(null) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        activeSection = ItemMasterSection.fromKey(sub)
        statusFilter = "ALL"
        searchQuery = ""
    }

    val canWriteItem = remember(session) { viewModel.canCurrentUserWrite("Item Master") }
    val canModifyItem = remember(session) { viewModel.canCurrentUserModify("Item Master") }
    val canDeleteItem = remember(session) { viewModel.canCurrentUserDelete("Item Master") }
    val canWriteStore = remember(session) { viewModel.canCurrentUserWrite("Store") }
    val canWritePurchase = remember(session) { viewModel.canCurrentUserWrite("Purchase") }
    val canWriteMaintenance = remember(session) { viewModel.canCurrentUserWrite("Maintenance") }

    val sectionOptions = remember(itemsList, configMasters, bomDefinitions) {
        ItemMasterSection.entries.map { sec ->
            val count = when {
                sec == ItemMasterSection.VALVE_BOM -> bomDefinitions.size
                sec.isConfigMaster -> configMasters.count { it.masterType == sec.key }
                else -> itemsList.count { it.itemType == sec.key }
            }
            sec.key to "${sec.label} ($count)"
        }
    }

    val fgExistingCount = remember(itemsList) {
        itemsList.count { it.itemType == "FINISH_GOODS" && it.enquiryStatus != "NEW_ENQUIRY" }
    }
    val fgEnquiryCount = remember(itemsList) {
        itemsList.count { it.itemType == "FINISH_GOODS" && it.enquiryStatus == "NEW_ENQUIRY" }
    }

    val sectionItemsBase = remember(itemsList, activeSection, enquiryFilter) {
        if (activeSection.isConfigMaster || activeSection == ItemMasterSection.VALVE_BOM) emptyList()
        else itemsList.filter { item ->
            item.itemType == activeSection.key &&
                (activeSection != ItemMasterSection.FINISH_GOODS ||
                    if (enquiryFilter == "NEW_ENQUIRY") item.enquiryStatus == "NEW_ENQUIRY"
                    else item.enquiryStatus != "NEW_ENQUIRY")
        }
    }

    val statusFilterOptions = remember(sectionItemsBase, activeSection) {
        if (activeSection == ItemMasterSection.PRODUCT_GROUP) emptyList()
        else {
            val activeCnt = sectionItemsBase.count { !ItemValidation.isDiscontinuedItem(it.mfgStatus) }
            val lowCnt = sectionItemsBase.count { ItemValidation.isLowOrShortageItem(it) }
            val discCnt = sectionItemsBase.count { ItemValidation.isDiscontinuedItem(it.mfgStatus) }
            val noHsnCnt = sectionItemsBase.count { ItemValidation.isMissingHsn(it) }
            listOf(
                "ALL" to "All (${sectionItemsBase.size})",
                "ACTIVE" to "Active ($activeCnt)",
                "LOW_SHORTAGE" to "Low/Short ($lowCnt)",
                "MISSING_HSN" to "No HSN ($noHsnCnt)",
                "DISCONTINUED" to "Discontinued ($discCnt)"
            )
        }
    }

    val debouncedSearch by rememberDebouncedValue(searchQuery)

    val filteredItems = remember(sectionItemsBase, activeSection, statusFilter, debouncedSearch) {
        if (activeSection.isConfigMaster) emptyList()
        else sectionItemsBase.filter { item ->
            val matchesStatus = when {
                activeSection == ItemMasterSection.PRODUCT_GROUP -> true
                statusFilter == "ACTIVE" -> !ItemValidation.isDiscontinuedItem(item.mfgStatus)
                statusFilter == "LOW_SHORTAGE" -> ItemValidation.isLowOrShortageItem(item)
                statusFilter == "DISCONTINUED" -> ItemValidation.isDiscontinuedItem(item.mfgStatus)
                statusFilter == "MISSING_HSN" -> ItemValidation.isMissingHsn(item)
                else -> true
            }
            matchesStatus &&
                (debouncedSearch.isBlank() ||
                    item.itemName.contains(debouncedSearch, true) ||
                    item.itemCode.contains(debouncedSearch, true) ||
                    item.category.contains(debouncedSearch, true) ||
                    item.groupName.contains(debouncedSearch, true) ||
                    item.customerName.contains(debouncedSearch, true) ||
                    item.materialGrade.contains(debouncedSearch, true) ||
                    item.hsnCode.contains(debouncedSearch, true) ||
                    item.makeBrand.contains(debouncedSearch, true) ||
                    item.bomSummary.contains(debouncedSearch, true))
        }
    }

    val filteredConfigs = remember(configMasters, activeSection, debouncedSearch) {
        if (!activeSection.isConfigMaster) emptyList()
        else configMasters.filter { cfg ->
            cfg.masterType == activeSection.key &&
                (debouncedSearch.isBlank() ||
                    cfg.name.contains(debouncedSearch, true) ||
                    cfg.code.contains(debouncedSearch, true) ||
                    cfg.category.contains(debouncedSearch, true) ||
                    cfg.parentGroup.contains(debouncedSearch, true) ||
                    cfg.subtitle.contains(debouncedSearch, true) ||
                    cfg.refCode.contains(debouncedSearch, true) ||
                    cfg.colorCode.contains(debouncedSearch, true) ||
                    cfg.expenseNames.contains(debouncedSearch, true) ||
                    cfg.details.contains(debouncedSearch, true))
        }
    }

    val supportsDefaults = activeSection in setOf(
        ItemMasterSection.ITEM_CATEGORY,
        ItemMasterSection.MATERIAL_GRADE,
        ItemMasterSection.SCRAP_GROUP
    )
    val missingDefaultsCount = remember(configMasters) {
        val existingIds = configMasters.map { it.id }.toSet()
        val existingKeys = configMasters.map { "${it.masterType.uppercase()}::${it.name.trim().lowercase()}" }.toSet()
        GvplItemCatalog.authenticItemMasterDefaults().count { (docId, rec) ->
            docId !in existingIds && "${rec.masterType.uppercase()}::${rec.name.trim().lowercase()}" !in existingKeys
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = sectionOptions,
                selectedKey = activeSection.key,
                onSelect = { key ->
                    activeSection = ItemMasterSection.fromKey(key)
                    statusFilter = "ALL"
                    searchQuery = ""
                },
                testTagPrefix = "item_section"
            )
        }

        if (activeSection == ItemMasterSection.FINISH_GOODS) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EnquiryTabPill(
                        label = "Existing ($fgExistingCount)",
                        selected = enquiryFilter == "EXISTING",
                        onClick = { enquiryFilter = "EXISTING" },
                        testTag = "fg_tab_existing",
                        modifier = Modifier.weight(1f)
                    )
                    EnquiryTabPill(
                        label = "New Enquiry ($fgEnquiryCount)",
                        selected = enquiryFilter == "NEW_ENQUIRY",
                        onClick = { enquiryFilter = "NEW_ENQUIRY" },
                        testTag = "fg_tab_new_enquiry",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!activeSection.isConfigMaster && activeSection != ItemMasterSection.VALVE_BOM && statusFilterOptions.isNotEmpty()) {
            item {
                FilterChipStrip(
                    options = statusFilterOptions,
                    selectedKey = statusFilter,
                    onSelect = { statusFilter = it },
                    testTagPrefix = "item_status"
                )
            }
        }

        if (activeSection != ItemMasterSection.VALVE_BOM) {
            item {
                val showLoadDefaults = showSampleLoaders && supportsDefaults && session.isAdmin && missingDefaultsCount > 0
                SectionToolbar(
                    title = activeSection.label,
                    subtitle = activeSection.subtitle,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (canWriteItem) activeSection.addLabel else null,
                    onAddClick = if (canWriteItem) ({ showAddDialog = true }) else null,
                    extraActionLabel = if (showLoadDefaults) {
                        if (isSeeding) "Loading..." else "Load $missingDefaultsCount Defaults"
                    } else null,
                    extraActionIcon = if (showLoadDefaults) GvplIcons.DownloadCloud else null,
                    onExtraAction = if (showLoadDefaults && !isSeeding) {
                        { viewModel.seedItemMasterDefaults() }
                    } else null,
                    onExportCsv = {
                        val res = exportActiveItemSectionCsv(
                            context = context,
                            section = activeSection,
                            items = filteredItems,
                            configs = filteredConfigs
                        )
                        viewModel.showMessage(res.getOrElse { "Export failed" })
                    },
                    testTagPrefix = "item_${activeSection.key.lowercase()}"
                )
            }
        }

        if (activeSection == ItemMasterSection.VALVE_BOM) {
            item {
                ValveBomSectionContent(
                    viewModel = viewModel,
                    searchQuery = searchQuery,
                    canWrite = canWriteItem,
                    canModify = canModifyItem,
                    canDelete = canDeleteItem,
                    canWriteStore = canWriteStore
                )
            }
        } else if (activeSection.isConfigMaster) {
            if (filteredConfigs.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${activeSection.label} records",
                        subtitle = if (!canWriteItem) {
                            "No records available in this category yet (Read-Only access)."
                        } else if (showSampleLoaders && supportsDefaults) {
                            "Tap '${activeSection.addLabel}' or use 'Load GVPL Defaults' to populate authentic GVPL masters."
                        } else {
                            "Tap '${activeSection.addLabel}' to add your first ${activeSection.label.lowercase()} record."
                        },
                        actionLabel = if (canWriteItem) activeSection.addLabel else null,
                        onAction = if (canWriteItem) ({ showAddDialog = true }) else null
                    )
                }
            } else {
                items(filteredConfigs, key = { it.id }) { cfg ->
                    ItemConfigMasterCard(
                        section = activeSection,
                        record = cfg,
                        canModify = canModifyItem,
                        canDelete = canDeleteItem,
                        onEdit = { editingConfig = cfg },
                        onDelete = { viewModel.deleteRecord("config_masters", cfg.id, cfg.name) },
                        onScheduleActivity = if (activeSection == ItemMasterSection.MACHINE && canWriteMaintenance) {
                            { schedulingMachine = cfg }
                        } else null
                    )
                }
            }
            item(key = "cloud_footer_config_masters") {
                CloudWindowFooterBar(
                    collectionName = "config_masters",
                    meta = windowMetaMap["config_masters"],
                    onLoadMore = { viewModel.loadMoreCollection("config_masters") },
                    onSearchCloud = { viewModel.searchCloudHistory("config_masters", it) }
                )
            }
        } else {
            if (filteredItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${activeSection.label} found",
                        subtitle = if (canWriteItem) {
                            "Tap '${activeSection.addLabel}' to create a cloud-synced record across phone, PC & Web."
                        } else {
                            "No records available yet (Read-Only access)."
                        },
                        actionLabel = if (canWriteItem) activeSection.addLabel else null,
                        onAction = if (canWriteItem) ({ showAddDialog = true }) else null
                    )
                }
            } else {
                items(filteredItems, key = { it.id }) { item ->
                    ItemInventoryCard(
                        section = activeSection,
                        item = item,
                        canModify = canModifyItem,
                        canDelete = canDeleteItem,
                        onEdit = { editingItem = item },
                        onDelete = { viewModel.deleteRecord("items", item.id, item.itemName) },
                        onInspectConnections = { inspectingItem = item },
                        onOpenWorkbench = if (activeSection == ItemMasterSection.FINISH_GOODS || activeSection == ItemMasterSection.SEMI_FINISH) {
                            { workbenchItem = item }
                        } else null,
                        onBuyIndent = if (canWritePurchase && activeSection != ItemMasterSection.PRODUCT_GROUP) {
                            { viewModel.requestPurchaseIndentForItem(item, sourceLabel = "Item Master") }
                        } else null,
                        onToggleDiscontinued = if (canModifyItem && activeSection != ItemMasterSection.PRODUCT_GROUP) {
                            { viewModel.toggleItemDiscontinued(item) }
                        } else null,
                        onConvertToExisting = if (canModifyItem && activeSection == ItemMasterSection.FINISH_GOODS && item.enquiryStatus == "NEW_ENQUIRY") {
                            { viewModel.saveItem(item.copy(enquiryStatus = "EXISTING")) }
                        } else null
                    )
                }
            }
            item(key = "cloud_footer_items") {
                CloudWindowFooterBar(
                    collectionName = "items",
                    meta = windowMetaMap["items"],
                    onLoadMore = { viewModel.loadMoreCollection("items") },
                    onSearchCloud = { viewModel.searchCloudHistory("items", it) }
                )
            }
        }
    }

    if (showAddDialog || editingItem != null || editingConfig != null) {
        if (activeSection.isConfigMaster || editingConfig != null) {
            val sec = editingConfig?.let { ItemMasterSection.fromKey(it.masterType) } ?: activeSection
            val base = editingConfig ?: ConfigMasterRecord(
                masterType = sec.key,
                code = nextConfigCode(sec, configMasters.filter { it.masterType == sec.key }.map { it.code }),
                status = "ACTIVE",
                symbol = if (sec == ItemMasterSection.SCRAP_GROUP) "KGS" else "NOS",
                effectIn = if (sec == ItemMasterSection.ITEM_CATEGORY) "No" else "",
                numericA = if (sec == ItemMasterSection.MACHINE || sec == ItemMasterSection.GAUGE) 18.0 else 0.0
            )
            ItemConfigFormDialog(
                section = sec,
                initial = base,
                allConfigs = configMasters,
                allItems = itemsList,
                allParties = parties,
                onSaveQuickConfig = { viewModel.saveConfigMaster(it) },
                onSaveQuickItem = { viewModel.saveItem(it) },
                onSaveQuickParty = { viewModel.saveParty(it) },
                onDismiss = {
                    showAddDialog = false
                    editingConfig = null
                },
                onSave = {
                    viewModel.saveConfigMaster(it)
                    showAddDialog = false
                    editingConfig = null
                }
            )
        } else {
            val sec = editingItem?.let { ItemMasterSection.fromKey(it.itemType) } ?: activeSection
            val base = editingItem ?: ItemRecord(
                itemType = sec.key,
                itemCode = nextItemCode(sec, itemsList.filter { it.itemType == sec.key }.map { it.itemCode }),
                enquiryStatus = if (sec == ItemMasterSection.FINISH_GOODS) enquiryFilter else "EXISTING",
                uom = if (sec == ItemMasterSection.RAW_MATERIAL) "KGS" else "NOS"
            )
            ItemInventoryFormDialog(
                section = sec,
                initial = base,
                allItems = itemsList,
                allConfigs = configMasters,
                allParties = parties,
                onSaveQuickConfig = { viewModel.saveConfigMaster(it) },
                onSaveQuickItem = { viewModel.saveItem(it) },
                onSaveQuickParty = { viewModel.saveParty(it) },
                onDismiss = {
                    showAddDialog = false
                    editingItem = null
                },
                onSave = {
                    viewModel.saveItem(it, enforceStrictRules = true)
                    showAddDialog = false
                    editingItem = null
                },
                onRequestIndentAfterSave = { saved, qty ->
                    viewModel.requestPurchaseIndentForItem(saved, qtyOverride = qty, sourceLabel = "Item Master")
                }
            )
        }
    }

    inspectingItem?.let { target ->
        ItemConnectionsDialog(
            item = target,
            allItems = itemsList,
            purchaseDocs = purchaseDocs,
            prcs = prcs,
            salesDocs = salesDocs,
            storeTxns = storeTxns,
            onRaisePurchaseIndent = {
                inspectingItem = null
                viewModel.requestPurchaseIndentForItem(target, sourceLabel = "Item Connections")
            },
            onOpenStoreStock = {
                inspectingItem = null
                viewModel.navigateTo(ErpDestination.STORE, "STOCK_REGISTER")
            },
            onOpenBomReport = {
                inspectingItem = null
                viewModel.navigateTo(ErpDestination.REPORTS, "rpt:store:bill_of_material")
            },
            onDismiss = { inspectingItem = null }
        )
    }

    workbenchItem?.let { target ->
        ItemDetailWorkbenchDialog(
            viewModel = viewModel,
            item = target,
            existingBom = null,
            canWrite = canWriteItem,
            onDismiss = { workbenchItem = null }
        )
    }

    schedulingMachine?.let { mc ->
        MachineActivityScheduleDialog(
            machine = mc,
            activities = configMasters.filter { it.masterType == "MAINTENANCE_ACTIVITY" },
            employees = employees,
            onDismiss = { schedulingMachine = null },
            onSave = { pm ->
                viewModel.saveMachineDowntime(pm)
                schedulingMachine = null
            }
        )
    }
}

@Composable
private fun EnquiryTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) t.accentContainer else t.cardSurface,
        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) t.accentPrimary else t.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemInventoryCard(
    section: ItemMasterSection,
    item: ItemRecord,
    canModify: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onInspectConnections: () -> Unit,
    onOpenWorkbench: (() -> Unit)?,
    onBuyIndent: (() -> Unit)?,
    onToggleDiscontinued: (() -> Unit)?,
    onConvertToExisting: (() -> Unit)?
) {
    val t = LocalGvplTheme.current
    val decodedThumb = remember(item.imageThumb) {
        ImageThumbHelper.decodeDataUrlToBitmap(item.imageThumb)
    }
    val bomLines = remember(item.bomSummary) { BomSerializer.parse(item.bomSummary) }
    val attachedGroups = remember(item.groupName) { BomSerializer.parseGroups(item.groupName) }

    GvplCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (decodedThumb != null) {
                Image(
                    bitmap = decodedThumb.asImageBitmap(),
                    contentDescription = "Product thumbnail for ${item.itemName}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, t.border, RoundedCornerShape(8.dp))
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.itemCode.isNotBlank()) {
                        Text(item.itemCode, style = MonoCodeStyle, color = t.accentPrimary)
                    }
                    if (section == ItemMasterSection.FINISH_GOODS && item.enquiryStatus == "NEW_ENQUIRY") {
                        StatusBadge(label = "NEW ENQUIRY", tone = BadgeTone.WARNING)
                    } else if (section == ItemMasterSection.PRODUCT_GROUP) {
                        StatusBadge(label = "${bomLines.size} BOM PARTS", tone = BadgeTone.INFO)
                    } else if (item.mfgStatus.isNotBlank() && (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH)) {
                        StatusBadge(label = item.mfgStatus, tone = BadgeTone.INFO)
                    }
                    if (section == ItemMasterSection.FINISH_GOODS && bomLines.isNotEmpty()) {
                        StatusBadge(label = "+${bomLines.size} DIRECT BOM PARTS", tone = BadgeTone.SUCCESS)
                    }
                    if (section != ItemMasterSection.PRODUCT_GROUP && ItemValidation.isDiscontinuedItem(item.mfgStatus)) {
                        StatusBadge(label = "DISCONTINUED", tone = BadgeTone.NEUTRAL)
                    } else if (item.netShortage > 0.0) {
                        StatusBadge(label = "SHORTAGE", tone = BadgeTone.DANGER)
                    } else if (ItemValidation.isLowOrShortageItem(item)) {
                        StatusBadge(label = "LOW STOCK", tone = BadgeTone.WARNING)
                    }
                    if (ItemValidation.isMissingHsn(item)) {
                        StatusBadge(label = "NO HSN", tone = BadgeTone.WARNING)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.itemName,
                    style = MaterialTheme.typography.titleMedium,
                    color = t.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val metaLine = listOfNotNull(
                    item.category.takeIf { it.isNotBlank() },
                    item.materialGrade.takeIf { it.isNotBlank() }
                ).joinToString(" | ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (attachedGroups.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        attachedGroups.forEach { grp ->
                            StatusBadge(label = "Kit: $grp", tone = BadgeTone.NEUTRAL)
                        }
                    }
                }
            }
            AdaptiveRowActions(
                actions = buildList {
                    if (canModify) {
                        add(
                            ErpRowAction(
                                id = "edit_${item.id}",
                                label = "Edit ${item.itemName}",
                                shortLabel = "Edit",
                                icon = GvplIcons.EditPen,
                                group = RowActionGroup.SAFE,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "edit_item_${item.id}",
                                onClick = onEdit
                            )
                        )
                    }
                    if (canDelete) {
                        add(
                            ErpRowAction(
                                id = "delete_${item.id}",
                                label = "Delete ${item.itemName}",
                                shortLabel = "Delete",
                                icon = GvplIcons.TrashDelete,
                                group = RowActionGroup.DELETE,
                                tone = RowActionTone.DANGER,
                                iconOnlyInline = true,
                                testTag = "delete_item_${item.id}",
                                onClick = onDelete
                            )
                        )
                    }
                },
                menuTag = "item_actions_${item.id}"
            )
        }

        if (section == ItemMasterSection.PRODUCT_GROUP) {
            if (bomLines.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = t.border)
                Spacer(Modifier.height(8.dp))
                bomLines.take(6).forEach { line ->
                    KeyValueLine(
                        label = line.itemName,
                        value = "Qty ${ErpFormatters.qty(line.qty)}",
                        isMono = true
                    )
                }
                if (bomLines.size > 6) {
                    Text(
                        text = "+ ${bomLines.size - 6} more kit items (tap edit to view all)",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricPill("Price", ErpFormatters.inr(item.price), t.textPrimary, Modifier.weight(1f))
                MetricPill("HSN / GST", "${item.hsnCode.ifBlank { "-" }} (${ErpFormatters.qty(item.gstPercent)}%)", t.accentPrimary, Modifier.weight(1f))
                MetricPill("Stock", "${ErpFormatters.qty(item.stockQty)} ${item.uom}", t.successInk, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            if (item.customerName.isNotBlank()) {
                KeyValueLine("Customer", item.customerName)
            }
            if (item.makeBrand.isNotBlank()) {
                KeyValueLine("Make / Brand", item.makeBrand)
            }
            KeyValueLine(
                label = "Weight / Min Stock",
                value = "${ErpFormatters.qty(item.weightKg)} kg  |  Min ${ErpFormatters.qty(item.minStockQty)} ${item.uom}",
                isMono = true
            )
            if (item.packingType.isNotBlank() && (section == ItemMasterSection.FINISH_GOODS || section == ItemMasterSection.SEMI_FINISH || section == ItemMasterSection.PACKING_MATERIAL)) {
                KeyValueLine("Packing Type", item.packingType)
            }
            if (item.remark.isNotBlank()) {
                KeyValueLine("Remark", item.remark)
            }
        }

        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Updated ${GvplItemCatalog.formatTimestamp(item.updatedAt ?: item.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = onInspectConnections,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("inspect_item_${item.id}"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.border),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(GvplIcons.Search, contentDescription = "Where used links", tint = t.textSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Links", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
            }
            if (onOpenWorkbench != null) {
                OutlinedButton(
                    onClick = onOpenWorkbench,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("workbench_item_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(GvplIcons.Configuration, contentDescription = "Open 6-tab item workbench", tint = t.accentPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Workbench", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.accentPrimary)
                }
            }
            if (onBuyIndent != null) {
                OutlinedButton(
                    onClick = onBuyIndent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("buy_item_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(GvplIcons.Purchase, contentDescription = "Buy item / Raise Purchase Indent", tint = t.accentPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Buy / Indent", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.accentPrimary)
                }
            }
            if (onToggleDiscontinued != null) {
                val isDisc = ItemValidation.isDiscontinuedItem(item.mfgStatus)
                OutlinedButton(
                    onClick = onToggleDiscontinued,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("toggle_disc_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (isDisc) t.successInk else t.border),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isDisc) "Reactivate" else "Discontinue",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isDisc) t.successInk else t.textSecondary
                    )
                }
            }
            if (onConvertToExisting != null) {
                OutlinedButton(
                    onClick = onConvertToExisting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("convert_enquiry_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.successInk),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(GvplIcons.Check, contentDescription = "Move to Existing", tint = t.successInk, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Move to Existing", style = MaterialTheme.typography.labelSmall, color = t.successInk)
                }
            }
        }
    }
}

@Composable
private fun ItemConnectionsDialog(
    item: ItemRecord,
    allItems: List<ItemRecord>,
    purchaseDocs: List<PurchaseDocRecord>,
    prcs: List<PrcRecord>,
    salesDocs: List<SalesDocRecord>,
    storeTxns: List<StoreTxnRecord>,
    onRaisePurchaseIndent: () -> Unit,
    onOpenStoreStock: () -> Unit,
    onOpenBomReport: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val parentBoms = remember(item, allItems) {
        allItems.filter { other ->
            other.id != item.id && (
                BomSerializer.parse(other.bomSummary).any { it.itemName.equals(item.itemName, true) } ||
                    (item.itemType == "PRODUCT_GROUP" && BomSerializer.parseGroups(other.groupName).any { it.equals(item.itemName, true) })
                )
        }
    }
    val linkedPurchase = remember(item, purchaseDocs) {
        purchaseDocs.filter {
            it.itemName.equals(item.itemName, true) || it.lineItemsText.contains(item.itemName, true)
        }
    }
    val linkedPrcs = remember(item, prcs) {
        prcs.filter { it.productName.equals(item.itemName, true) }
    }
    val linkedSales = remember(item, salesDocs) {
        salesDocs.filter { it.itemsJson.contains(item.itemName, true) }
    }
    val linkedStore = remember(item, storeTxns) {
        storeTxns.filter { it.itemName.equals(item.itemName, true) }
    }

    com.example.ui.components.ErpFormDialog(
        title = "Where Used & Connections",
        onDismiss = onDismiss,
        confirmLabel = "Done",
        onConfirm = onDismiss
    ) {
        Text(
            text = "${item.itemCode.ifBlank { item.itemType }} — ${item.itemName}",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = t.textPrimary
        )
        Text(
            text = "Stock: ${ErpFormatters.qty(item.stockQty)} ${item.uom} | Min: ${ErpFormatters.qty(item.minStockQty)} | Rate: ${ErpFormatters.inr(item.price)}",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        HorizontalDivider(color = t.border)

        KeyValueLine("Parent BOMs / Kits", if (parentBoms.isEmpty()) "None" else parentBoms.joinToString(", ") { it.itemName })
        KeyValueLine("Purchase Indents / RFQ / PO", if (linkedPurchase.isEmpty()) "None" else "${linkedPurchase.size} docs (${linkedPurchase.take(3).joinToString { "${it.docType} ${it.docNo}" }})")
        KeyValueLine("Production PRCs", if (linkedPrcs.isEmpty()) "None" else "${linkedPrcs.size} PRCs (${linkedPrcs.take(3).joinToString { it.prcNo }})")
        KeyValueLine("Sales SE / SQ / SO", if (linkedSales.isEmpty()) "None" else "${linkedSales.size} docs (${linkedSales.take(3).joinToString { it.docNo }})")
        KeyValueLine("Store Movements", if (linkedStore.isEmpty()) "None" else "${linkedStore.size} transactions")

        HorizontalDivider(color = t.border)
        if (item.itemType != "PRODUCT_GROUP") {
            androidx.compose.material3.Button(
                onClick = onRaisePurchaseIndent,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("item_conn_raise_indent"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(GvplIcons.Purchase, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Need to Buy -> Raise Purchase Indent")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onOpenStoreStock,
                modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("item_conn_store_stock"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Stock Ledger", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onOpenBomReport,
                modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("item_conn_bom_report"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("BOM Cost Report", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ItemConfigMasterCard(
    section: ItemMasterSection,
    record: ConfigMasterRecord,
    canModify: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onScheduleActivity: (() -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val gradeSwatch = remember(record.colorCode) { GvplItemCatalog.colorForGradeCode(record.colorCode) }

    GvplCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (record.code.isNotBlank()) {
                        Text(record.code, style = MonoCodeStyle, color = t.accentPrimary)
                    }
                    when (section) {
                        ItemMasterSection.ITEM_CATEGORY -> {
                            if (record.flagA) StatusBadge(label = "FINAL", tone = BadgeTone.SUCCESS)
                            if (record.flagB) StatusBadge(label = "RETURNABLE", tone = BadgeTone.INFO)
                            if (record.effectIn.equals("Yes", true)) StatusBadge(label = "DIM. INSP", tone = BadgeTone.WARNING)
                        }
                        ItemMasterSection.MACHINE -> {
                            StatusBadge(
                                label = if (record.flagA) "PM ENABLED" else "NO PM",
                                tone = if (record.flagA) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                            )
                        }
                        ItemMasterSection.MATERIAL_GRADE -> {
                            if (record.colorCode.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(t.headerSurface)
                                        .border(1.dp, t.border, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    if (gradeSwatch != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(gradeSwatch)
                                                .border(1.dp, t.border, CircleShape)
                                        )
                                    }
                                    Text(
                                        text = record.colorCode.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textPrimary
                                    )
                                }
                            }
                        }
                        ItemMasterSection.SCRAP_GROUP -> {
                            if (record.symbol.isNotBlank()) {
                                StatusBadge(label = "UNIT: ${record.symbol}", tone = BadgeTone.INFO)
                            }
                        }
                        else -> Unit
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = record.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = t.textPrimary
                )
            }
            AdaptiveRowActions(
                actions = buildList {
                    if (canModify) {
                        add(
                            ErpRowAction(
                                id = "edit_cfg_${record.id}",
                                label = "Edit ${record.name}",
                                shortLabel = "Edit",
                                icon = GvplIcons.EditPen,
                                group = RowActionGroup.SAFE,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "edit_cfg_${record.id}",
                                onClick = onEdit
                            )
                        )
                    }
                    if (canDelete) {
                        add(
                            ErpRowAction(
                                id = "delete_cfg_${record.id}",
                                label = "Delete ${record.name}",
                                shortLabel = "Delete",
                                icon = GvplIcons.TrashDelete,
                                group = RowActionGroup.DELETE,
                                tone = RowActionTone.DANGER,
                                iconOnlyInline = true,
                                testTag = "delete_cfg_${record.id}",
                                onClick = onDelete
                            )
                        )
                    }
                },
                menuTag = "cfg_actions_${record.id}"
            )
        }

        Spacer(Modifier.height(6.dp))
        when (section) {
            ItemMasterSection.ITEM_CATEGORY -> {
                KeyValueLine("Parent Category", record.parentGroup.ifBlank { "NA" })
                KeyValueLine("Dimensional Inspection", record.effectIn.ifBlank { "No" })
                if (record.details.isNotBlank()) KeyValueLine("Remark", record.details)
            }
            ItemMasterSection.MACHINE -> {
                if (record.subtitle.isNotBlank()) KeyValueLine("Make / Brand", record.subtitle)
                if (record.refCode.isNotBlank() || record.entryType.isNotBlank()) {
                    KeyValueLine("Serial No. / Installed", "${record.refCode.ifBlank { "-" }} | ${record.entryType.ifBlank { "-" }}", isMono = true)
                }
                KeyValueLine("Category / UOM", "${record.category.ifBlank { "-" }} | ${record.symbol.ifBlank { "NOS" }}")
                KeyValueLine("HSN / GST / Price", "${record.ledgerName.ifBlank { "-" }} (${ErpFormatters.qty(record.numericA)}%) | ${ErpFormatters.inr(record.numericB)}", isMono = true)
                if (record.expenseNames.isNotBlank()) KeyValueLine("Process Stages", record.expenseNames)
                if (record.details.isNotBlank()) KeyValueLine("Specification", record.details)
            }
            ItemMasterSection.GAUGE -> {
                KeyValueLine("Category / UOM", "${record.category.ifBlank { "-" }} | ${record.symbol.ifBlank { "NOS" }}")
                KeyValueLine("HSN / GST / Price", "${record.ledgerName.ifBlank { "-" }} (${ErpFormatters.qty(record.numericA)}%) | ${ErpFormatters.inr(record.numericB)}", isMono = true)
                if (record.details.isNotBlank()) KeyValueLine("Remark", record.details)
            }
            ItemMasterSection.MATERIAL_GRADE -> {
                KeyValueLine("Scrap Group", record.parentGroup.ifBlank { "-" })
                KeyValueLine("Colour Code", record.colorCode.ifBlank { "None" })
            }
            ItemMasterSection.SCRAP_GROUP -> {
                KeyValueLine("Unit", record.symbol.ifBlank { "NOS" })
            }
            else -> Unit
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Updated ${GvplItemCatalog.formatTimestamp(record.updatedAt ?: record.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
            if (section == ItemMasterSection.MACHINE && onScheduleActivity != null) {
                OutlinedButton(
                    onClick = onScheduleActivity,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("machine_pm_${record.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        GvplIcons.WrenchMaintenance,
                        contentDescription = "Schedule PM Activity",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Machine Activity",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.accentPrimary
                    )
                }
            }
        }
    }
}

private fun nextItemCode(section: ItemMasterSection, existingCodes: List<String>): String {
    val prefix = when (section) {
        ItemMasterSection.FINISH_GOODS -> "FG"
        ItemMasterSection.PRODUCT_GROUP -> "PG"
        ItemMasterSection.RAW_MATERIAL -> "RM"
        ItemMasterSection.CONSUMABLE -> "CON"
        ItemMasterSection.SEMI_FINISH -> "SF"
        ItemMasterSection.PACKING_MATERIAL -> "PKG"
        else -> "SKU"
    }
    return ItemValidation.nextSequentialCode(prefix, existingCodes)
}

private fun nextConfigCode(section: ItemMasterSection, existingCodes: List<String>): String {
    val prefix = when (section) {
        ItemMasterSection.ITEM_CATEGORY -> "CAT"
        ItemMasterSection.MACHINE -> "MCH"
        ItemMasterSection.GAUGE -> "GAU"
        ItemMasterSection.MATERIAL_GRADE -> "GRD"
        ItemMasterSection.SCRAP_GROUP -> "SCR"
        else -> "CFG"
    }
    return ItemValidation.nextSequentialCode(prefix, existingCodes)
}

private fun exportActiveItemSectionCsv(
    context: android.content.Context,
    section: ItemMasterSection,
    items: List<ItemRecord>,
    configs: List<ConfigMasterRecord>
): Result<String> {
    val prefix = "GVPL_${section.key}"
    return when (section) {
        ItemMasterSection.ITEM_CATEGORY -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Code", "Category Name", "Parent Category", "Final", "Returnable", "Dim Inspection", "Remark"),
            configs.map { listOf(it.code, it.name, it.parentGroup, if (it.flagA) "Yes" else "No", if (it.flagB) "Yes" else "No", it.effectIn, it.details) }
        )
        ItemMasterSection.MACHINE -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Machine Code", "Machine Name", "Make/Brand", "Serial No", "Installed On", "Category", "UOM", "HSN", "GST%", "Price", "PM", "Process", "Spec"),
            configs.map { listOf(it.code, it.name, it.subtitle, it.refCode, it.entryType, it.category, it.symbol, it.ledgerName, "${it.numericA}", "${it.numericB}", if (it.flagA) "Yes" else "No", it.expenseNames, it.details) }
        )
        ItemMasterSection.GAUGE -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Item Name", "Category", "UOM", "HSN", "GST%", "Price", "Remark"),
            configs.map { listOf(it.name, it.category, it.symbol, it.ledgerName, "${it.numericA}", "${it.numericB}", it.details) }
        )
        ItemMasterSection.MATERIAL_GRADE -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Material Grade", "Scrap Group", "Colour Code"),
            configs.map { listOf(it.name, it.parentGroup, it.colorCode) }
        )
        ItemMasterSection.SCRAP_GROUP -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Scrap Group Name", "Unit"),
            configs.map { listOf(it.name, it.symbol) }
        )
        ItemMasterSection.PRODUCT_GROUP -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Group Name", "BOM Parts"),
            items.map { listOf(it.itemName, it.bomSummary.replace("\n", "; ")) }
        )
        else -> PrintAndExportService.exportCsvAndShare(
            context, prefix,
            listOf("Code", "Name", "Status", "Group", "Customer", "Category", "Grade", "UOM", "HSN", "GST%", "Price", "Weight(Kg)", "Min Stock", "Stock", "WIP", "Demand", "Shortage", "MFG Status", "Make/Brand", "Packing", "Remark"),
            items.map {
                listOf(it.itemCode, it.itemName, it.enquiryStatus, it.groupName, it.customerName, it.category, it.materialGrade, it.uom, it.hsnCode, "${it.gstPercent}", "${it.price}", "${it.weightKg}", "${it.minStockQty}", "${it.stockQty}", "${it.wipQty}", "${it.demandQty}", "${it.netShortage}", it.mfgStatus, it.makeBrand, it.packingType, it.remark)
            }
        )
    }
}
