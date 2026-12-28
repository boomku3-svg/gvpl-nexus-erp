package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.EnterpriseEngines
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.GvplPurchaseCatalog
import com.example.data.IbrEngine
import com.example.data.IbrPrefillDraft
import com.example.data.IbrSubTab
import com.example.data.ItemRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.StoreCatalog
import com.example.data.StoreTxnRecord
import com.example.data.StoreValidation
import com.example.services.PrintAndExportService
import com.example.services.ShareAndLabelService
import com.example.services.ThermalLabelPayload
import com.example.services.ThermalLabelSize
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
import com.example.ui.components.ThermalLabelQuickDialog
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel

@Composable
fun StoreModuleScreen(
    viewModel: ErpViewModel,
    onOpenQrScanner: () -> Unit
) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current
    val txns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val allTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val canWriteStore = remember(session) { viewModel.canCurrentUserWrite("Store") }
    val canModifyStore = remember(session) { viewModel.canCurrentUserModify("Store") }
    val canDeleteStore = remember(session) { viewModel.canCurrentUserDelete("Store") }
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val pendingStoreIssueDraft by viewModel.pendingStoreIssueDraft.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val valveSerials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val financeVouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()
    val gateAndAuditRecords by viewModel.gateAndAuditRecords.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()

    var section by remember { mutableStateOf("STOCK_REGISTER") }
    var search by remember { mutableStateOf("") }
    var grnSubTab by remember { mutableStateOf("COMPLETED") }
    var rmSubTab by remember { mutableStateOf("ISSUED") }
    var toolSubTab by remember { mutableStateOf("ALL") }
    var inspSubTab by remember { mutableStateOf("PENDING") }
    var prSubTab by remember { mutableStateOf("PENDING") }
    var itemTypeFilter by remember { mutableStateOf("ALL") }
    var stockBalanceFilter by remember { mutableStateOf("ALL") }
    var phase4AddTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val norm = sub.uppercase()
        if (norm == "PENDING_PO") {
            section = "GRN"
            grnSubTab = "PENDING_PO"
            search = ""
        } else if (StoreCatalog.STORE_SECTIONS.any { it.first.equals(norm, true) }) {
            section = norm
            search = ""
        }
    }

    LaunchedEffect(section, grnSubTab, rmSubTab, inspSubTab, search) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.STORE,
            subTab = section,
            searchQuery = search
        )
    }

    // Dialog states
    var showLocDialog by remember { mutableStateOf(false) }
    var editingLoc by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var historyItem by remember { mutableStateOf<ItemRecord?>(null) }
    var showGrnDialog by remember { mutableStateOf(false) }
    var editingGrn by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var grnFromPo by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var showIssueMode by remember { mutableStateOf<String?>(null) }
    var issueForPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var issuePrefillItem by remember { mutableStateOf<String?>(null) }
    var issuePrefillQty by remember { mutableStateOf<Double?>(null) }
    var returnTarget by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var inspectTarget by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var showPrDialog by remember { mutableStateOf(false) }
    var verifyItem by remember { mutableStateOf<ItemRecord?>(null) }
    var simpleEntryType by remember { mutableStateOf<String?>(null) }
    var editingSimple by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var thermalLabels by remember { mutableStateOf<List<ThermalLabelPayload>?>(null) }

    LaunchedEffect(pendingStoreIssueDraft) {
        val draft = pendingStoreIssueDraft ?: return@LaunchedEffect
        viewModel.consumePendingStoreIssueDraft()
        section = "RM_SF_ISSUE"
        issueForPrc = draft.prc
        issuePrefillItem = draft.itemName
        issuePrefillQty = draft.qty
        showIssueMode = "RM_ISSUE"
    }

    val clientForgingRows = remember(allTxns, allPrcs, dispatches, search) {
        EnterpriseEngines.computeClientForgingLedger(allTxns, allPrcs, dispatches).filter {
            search.isBlank() || it.customerName.contains(search, true) || it.itemName.contains(search, true) || it.latestHeatNo.contains(search, true)
        }
    }

    val locations = remember(txns) { txns.filter { it.txnType == "STORE_LOCATION" } }
    val grns = remember(txns) { txns.filter { it.txnType == "GRN" } }
    val rmIssues = remember(txns) { txns.filter { it.txnType == "RM_ISSUE" } }
    val toolIssues = remember(txns) { txns.filter { it.txnType == "TOOL_ISSUE" } }
    val inspections = remember(txns) { txns.filter { it.txnType == "INSPECTION" } }
    val verifications = remember(txns) { txns.filter { it.txnType == "STOCK_VERIFICATION" } }
    val rejections = remember(txns) { txns.filter { it.txnType == "MANUAL_REJECTION" } }
    val openings = remember(txns) { txns.filter { it.txnType == "OPENING_STOCK" } }
    val outChallans = remember(txns) { txns.filter { it.txnType == "OUT_CHALLAN" } }

    val pendingPos = remember(allPurchaseDocs, search) {
        allPurchaseDocs.filter { StoreValidation.isPoEligibleForGrn(it) }
            .filter { search.isBlank() || it.docNo.contains(search, true) || it.partyName.contains(search, true) || it.itemName.contains(search, true) }
    }
    val purchaseRequests = remember(purchaseDocs, search) {
        purchaseDocs.filter { it.docType == "INDENT" }
            .filter { search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) }
    }
    val activePrcs = remember(allPrcs, search) {
        allPrcs.filter { it.status !in listOf("COMPLETED", "CLOSED", "SHORT_CLOSED") }
            .filter { search.isBlank() || it.prcNo.contains(search, true) || it.productName.contains(search, true) }
    }
    val filteredItems = remember(itemsList, search, itemTypeFilter, stockBalanceFilter, section) {
        itemsList.filter { item ->
            val matchesSearch = search.isBlank() ||
                item.itemName.contains(search, true) ||
                item.itemCode.contains(search, true) ||
                item.materialGrade.contains(search, true)
            val matchesType = if (section != "STOCK_REGISTER" || itemTypeFilter == "ALL") {
                true
            } else {
                item.itemType.equals(itemTypeFilter, true)
            }
            val matchesBal = if (section != "STOCK_REGISTER") {
                true
            } else {
                when (stockBalanceFilter) {
                    "WITH_STOCK" -> item.stockQty > StoreValidation.EPS
                    "ZERO_STOCK" -> item.stockQty <= StoreValidation.EPS
                    else -> true
                }
            }
            matchesSearch && matchesType && matchesBal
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill("SKUs", "${itemsList.size}", GvplRoyalBlue, Modifier.weight(1f))
                MetricPill("GRNs", "${grns.size}", ForestGreen, Modifier.weight(1f))
                MetricPill("Pend PO", "${pendingPos.size}", WarmAmber, Modifier.weight(1f))
                MetricPill("IIR", "${inspections.count { it.status != "COMPLETED" }}", MutedCrimson, Modifier.weight(1f))
            }
        }
        item {
            FilterChipStrip(
                options = StoreCatalog.STORE_SECTIONS,
                selectedKey = section,
                onSelect = {
                    section = it
                    search = ""
                },
                testTagPrefix = "store_sec"
            )
        }
        item {
            SectionToolbar(
                title = StoreCatalog.STORE_SECTIONS.firstOrNull { it.first == section }?.second ?: "Store",
                subtitle = "Live connected with Item Master, Purchase POs & Production PRCs",
                searchQuery = search,
                onSearchChange = { search = it },
                addButtonLabel = if (section == "OPENING_STOCK") {
                    if (session.isAdmin) "Add Opening" else null
                } else if (canWriteStore) when (section) {
                    "STORE_LOCATION" -> "Add Location"
                    "GRN" -> "Add GRN"
                    "RM_SF_ISSUE" -> "Issue RM/SF"
                    "TOOL_ISSUE" -> "Issue Tool"
                    "PURCHASE_REQUEST" -> "Add Request"
                    "MANUAL_REJECTION" -> "Add Rejection"
                    "OUT_CHALLAN" -> "Out Challan"
                    "GATE_CONTROL" -> "Gate / RGP"
                    "PHYSICAL_AUDIT" -> "New Audit"
                    "SCRAP_REGISTER" -> "Log Scrap"
                    else -> "Add GRN"
                } else null,
                onAddClick = if (section == "OPENING_STOCK") {
                    if (session.isAdmin) ({ editingSimple = null; simpleEntryType = "OPENING_STOCK" }) else null
                } else if (canWriteStore) { {
                    when (section) {
                        "STORE_LOCATION" -> { editingLoc = null; showLocDialog = true }
                        "GRN" -> { editingGrn = null; grnFromPo = null; showGrnDialog = true }
                        "RM_SF_ISSUE" -> { issueForPrc = null; issuePrefillItem = null; issuePrefillQty = null; showIssueMode = "RM_ISSUE" }
                        "TOOL_ISSUE" -> { issueForPrc = null; issuePrefillItem = null; issuePrefillQty = null; showIssueMode = "TOOL_ISSUE" }
                        "PURCHASE_REQUEST" -> showPrDialog = true
                        "MANUAL_REJECTION", "OUT_CHALLAN" -> { editingSimple = null; simpleEntryType = section }
                        "GATE_CONTROL", "PHYSICAL_AUDIT", "SCRAP_REGISTER" -> phase4AddTrigger++
                        else -> { editingGrn = null; grnFromPo = null; showGrnDialog = true }
                    }
                } } else null,
                extraActionLabel = "QR Scan",
                extraActionIcon = GvplIcons.QrScan,
                onExtraAction = onOpenQrScanner,
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_Store_$section",
                        headers = listOf("Doc/Code", "Name", "Type", "Batch", "Rack", "Qty", "Status"),
                        rows = if (section == "STOCK_REGISTER") {
                            filteredItems.map { listOf(it.itemCode, it.itemName, it.itemType, "-", "-", "${it.stockQty}", it.uom) }
                        } else {
                            txns.map { listOf(it.docNo, it.itemName, it.txnType, it.heatBatchNo, it.rack, "${it.qty}", it.status) }
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "store_main"
            )
        }
        if (showSampleLoaders && session.isAdmin) {
            item {
                OutlinedButton(
                    onClick = { viewModel.seedStoreDefaults() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("store_load_defaults_btn"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Icon(GvplIcons.RefreshSync, contentDescription = "Load GVPL Store Defaults", tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Load GVPL Store Defaults (Locations, Opening Stock & Sample GRNs)", color = t.accentPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        when (section) {
            "STORE_LOCATION" -> {
                if (locations.isEmpty()) {
                    item {
                        EmptyStateCard(
                            "No Store Locations",
                            if (showSampleLoaders && session.isAdmin) "Add racks/bins or tap Load GVPL Store Defaults." else "Add racks/bins to organize store locations.",
                            if (canWriteStore) "Add Location" else null,
                            if (canWriteStore) ({ editingLoc = null; showLocDialog = true }) else null
                        )
                    }
                } else {
                    items(locations.filter { search.isBlank() || it.itemName.contains(search, true) || it.rack.contains(search, true) || it.location.contains(search, true) }, key = { it.id }) { loc ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(loc.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text("${loc.location} • Rack: ${loc.rack}", style = MonoCodeStyle, color = GvplRoyalBlue)
                                }
                                AdaptiveRowActions(
                                    menuTag = "loc_actions_${loc.id}",
                                    leadingInline = if (loc.finalStore) ({ StatusBadge("Final Store", BadgeTone.SUCCESS) }) else null,
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "label_${loc.id}",
                                                label = "Print Rack Thermal Label",
                                                icon = GvplIcons.QrScan,
                                                tone = RowActionTone.SUCCESS,
                                                iconOnlyInline = true,
                                                onClick = {
                                                    thermalLabels = listOf(
                                                        ThermalLabelPayload(
                                                            title = loc.itemName,
                                                            code = loc.rack.ifBlank { loc.docNo },
                                                            subtitle = loc.location,
                                                            qtyOrSpec = if (loc.finalStore) "FINAL STORE BIN" else "RACK BIN TAG",
                                                            footerNote = "GVPL STORE RACK LABEL"
                                                        )
                                                    )
                                                }
                                            )
                                        )
                                        if (canModifyStore) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${loc.id}",
                                                    label = "Edit location",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    onClick = { editingLoc = loc; showLocDialog = true }
                                                )
                                            )
                                        }
                                        if (canDeleteStore) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${loc.id}",
                                                    label = "Delete location ${loc.rack}",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    onClick = { viewModel.deleteStoreTxnWithReversal(loc) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            "STOCK_REGISTER" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "ALL" to "All Types",
                            "RAW_MATERIAL" to "Raw Material",
                            "SEMI_FINISH" to "Semi-Finish",
                            "FINISH_GOODS" to "Finish Goods",
                            "CONSUMABLE" to "Consumable",
                            "PACKING_MATERIAL" to "Packing"
                        ),
                        selectedKey = itemTypeFilter,
                        onSelect = { itemTypeFilter = it },
                        testTagPrefix = "stock_type"
                    )
                }
                item {
                    FilterChipStrip(
                        options = listOf(
                            "ALL" to "All Balances (${itemsList.size})",
                            "WITH_STOCK" to "In Stock (${itemsList.count { it.stockQty > StoreValidation.EPS }})",
                            "ZERO_STOCK" to "Zero Stock (${itemsList.count { it.stockQty <= StoreValidation.EPS }})"
                        ),
                        selectedKey = stockBalanceFilter,
                        onSelect = { stockBalanceFilter = it },
                        testTagPrefix = "stock_bal"
                    )
                }
                items(filteredItems, key = { it.id }) { item ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.itemCode.ifBlank { item.itemType }, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    if (item.stockQty <= item.minStockQty) StatusBadge("LOW", BadgeTone.WARNING)
                                }
                                Text(item.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                Text("Balance: ${ErpFormatters.qty(item.stockQty)} ${item.uom}", style = MaterialTheme.typography.labelLarge, color = ForestGreen)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { historyItem = item },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text("History", style = MaterialTheme.typography.labelMedium) }
                                if (canModifyStore) {
                                    Button(
                                        onClick = { verifyItem = item },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Verify", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }

            "STOCK_VERIFICATION" -> {
                if (verifications.isNotEmpty()) {
                    item {
                        Text(
                            "Verification History & Admin Approvals (${verifications.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = t.textPrimary
                        )
                    }
                    val filteredVerifications = verifications.filter {
                        search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) || it.status.contains(search, true)
                    }
                    items(filteredVerifications, key = { it.id }) { v ->
                        val curStatus = v.status.trim().uppercase().ifBlank { "APPROVED" }
                        val variance = StoreValidation.roundQty(v.qty - v.stockBefore)
                        val isPosted = StoreValidation.isStockVerificationPosted(v)
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${v.docNo} • ${v.txnDate}", style = MonoCodeStyle, color = GvplRoyalBlue)
                                        StatusBadge(
                                            curStatus,
                                            when (curStatus) {
                                                "PENDING_APPROVAL", "PENDING" -> BadgeTone.WARNING
                                                "REJECTED" -> BadgeTone.DANGER
                                                else -> BadgeTone.SUCCESS
                                            }
                                        )
                                    }
                                    Text(v.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text(
                                        "System: ${ErpFormatters.qty(v.stockBefore)} -> Physical: ${ErpFormatters.qty(v.qty)} ${v.uom} (Var: ${if (variance >= 0) "+" else ""}$variance)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                                AdaptiveRowActions(
                                    menuTag = "sv_actions_${v.docNo}",
                                    actions = if (session.isAdmin || (!isPosted && canDeleteStore)) listOf(
                                        ErpRowAction(
                                            id = "delete_${v.id}",
                                            label = "Delete verification ${v.docNo}",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            iconOnlyInline = true,
                                            onClick = { viewModel.deleteStoreTxnWithReversal(v) }
                                        )
                                    ) else emptyList()
                                )
                            }
                            if (session.isAdmin && curStatus in listOf("PENDING_APPROVAL", "PENDING")) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { viewModel.approveStockVerification(v, true) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("approve_sv_${v.docNo}"),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) { Text("Approve Variance") }
                                    OutlinedButton(
                                        onClick = { viewModel.approveStockVerification(v, false) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("reject_sv_${v.docNo}")
                                    ) { Text("Reject", color = MutedCrimson) }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("Items Available for Physical Verification", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                    }
                }
                items(filteredItems, key = { "sv_item_${it.id}" }) { item ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.itemCode.ifBlank { item.itemType }, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    if (item.stockQty <= item.minStockQty) StatusBadge("LOW", BadgeTone.WARNING)
                                }
                                Text(item.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                Text("System Balance: ${ErpFormatters.qty(item.stockQty)} ${item.uom}", style = MaterialTheme.typography.labelLarge, color = ForestGreen)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { historyItem = item },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text("History", style = MaterialTheme.typography.labelMedium) }
                                if (canModifyStore) {
                                    Button(
                                        onClick = { verifyItem = item },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Verify", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }

            "GRN" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "PENDING_PO" to "Pending PO (${pendingPos.size})",
                            "PENDING" to "Pending GRN (${grns.count { it.status == "PENDING" }})",
                            "COMPLETED" to "Completed (${grns.count { it.status != "PENDING" }})"
                        ),
                        selectedKey = grnSubTab,
                        onSelect = { grnSubTab = it },
                        testTagPrefix = "grn_tab"
                    )
                }
                if (grnSubTab == "PENDING_PO") {
                    if (pendingPos.isEmpty()) {
                        item {
                            EmptyStateCard(
                                "No Approved Pending POs",
                                "Only Approved Purchase Orders from Purchase appear here for 1-click GRN.",
                                if (canWriteStore) "Direct GRN" else null,
                                if (canWriteStore) ({ editingGrn = null; grnFromPo = null; showGrnDialog = true }) else null
                            )
                        }
                    } else {
                        items(pendingPos, key = { it.id }) { po ->
                            GvplCard(contentPadding = PaddingValues(14.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${po.docNo} • ${po.docDate}", style = MonoCodeStyle, color = GvplRoyalBlue)
                                        Text(po.partyName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                        Text(po.itemName, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                    if (canWriteStore) {
                                        Button(
                                            onClick = { editingGrn = null; grnFromPo = po; showGrnDialog = true },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("create_grn_from_po_${po.docNo}"),
                                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                        ) { Text("Create GRN") }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val list = grns.filter { if (grnSubTab == "PENDING") it.status == "PENDING" else it.status != "PENDING" }
                        .filter { search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) || it.partyName.contains(search, true) || it.heatBatchNo.contains(search, true) }
                    items(list, key = { it.id }) { g ->
                        val whMeta = remember(g.id, g.lineItemsText, g.status) { EnterpriseUpgradeEngine.parseStoreWarehouseMeta(g) }
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${g.docNo} • ${g.txnDate}", style = MonoCodeStyle, color = GvplRoyalBlue)
                                        StatusBadge(whMeta.warehouseBucket.shortLabel, if (whMeta.warehouseBucket.name == "QUARANTINE") BadgeTone.WARNING else BadgeTone.SUCCESS)
                                        if (whMeta.testCertNo.isNotBlank()) StatusBadge("MTC ${whMeta.testCertNo}", BadgeTone.INFO)
                                    }
                                    Text(g.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text("${g.partyName} • Batch: ${g.heatBatchNo.ifBlank { "-" }} • Qty: ${ErpFormatters.qty(g.qty)} ${g.uom}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                AdaptiveRowActions(
                                    menuTag = "grn_actions_${g.docNo}",
                                    actions = buildList {
                                        if (canModifyStore) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${g.id}",
                                                    label = "Edit GRN ${g.docNo}",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    onClick = { editingGrn = g; grnFromPo = null; showGrnDialog = true }
                                                )
                                            )
                                            if (g.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_${g.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "reverse_grn_${g.docNo}",
                                                        onClick = { viewModel.reverseWorkflowRecord("store_transactions", g.id, g.docNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDeleteStore) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${g.id}",
                                                    label = "Delete GRN & Reverse Stock",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    onClick = { viewModel.deleteStoreTxnWithReversal(g) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        val party = parties.firstOrNull { it.companyName.equals(g.partyName, true) }
                                        PrintAndExportService.printHtmlDocument(context, "GRN_${g.docNo}", PrintAndExportService.buildOfficialGrnHtml(company, g, party))
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("print_grn_${g.docNo}")
                                ) {
                                    Icon(GvplIcons.PrintDoc, contentDescription = "Print GRN", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("GRN PDF", style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = {
                                        thermalLabels = listOf(
                                            ThermalLabelPayload(
                                                title = g.itemName,
                                                code = g.docNo,
                                                subtitle = g.partyName,
                                                heatOrBatch = g.heatBatchNo.ifBlank { "BATCH-NA" },
                                                qtyOrSpec = "${ErpFormatters.qty(g.qty)} ${g.uom} | Rack: ${g.rack.ifBlank { g.location }}",
                                                dateText = g.txnDate,
                                                footerNote = "GVPL GRN HEAT TAG (${g.status})"
                                            )
                                        )
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("print_qr_tag_${g.docNo}"),
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                ) {
                                    Icon(GvplIcons.QrScan, contentDescription = "Print Thermal QR Tag", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("QC QR Tag", style = MaterialTheme.typography.labelMedium)
                                }
                                if (g.status == "PENDING" && canModifyStore) {
                                    Button(
                                        onClick = { inspectTarget = g },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("inspect_grn_${g.docNo}"),
                                        colors = ButtonDefaults.buttonColors(containerColor = WarmAmber)
                                    ) { Text("Inspect", style = MaterialTheme.typography.labelMedium) }
                                }
                                if (viewModel.canCurrentUserAccessIbrWrite() && IbrEngine.isStoreOrQcIbr(g.itemName, g.remark, itemsList, g.poNo)) {
                                    OutlinedButton(
                                        onClick = {
                                            val qtyVal = g.acceptedQty.takeIf { it > 0.0 } ?: g.qty
                                            viewModel.navigateToIbr(
                                                IbrPrefillDraft(
                                                    subTab = IbrSubTab.INTAKE,
                                                    sourceModule = "STORE_GRN",
                                                    heatNo = g.heatBatchNo,
                                                    invoiceNo = g.challanInvNo.ifBlank { g.docNo },
                                                    qty = IbrEngine.fmtQty(qtyVal),
                                                    description = g.itemName
                                                )
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("store_log_ibr_${g.docNo}")
                                    ) { Text("Log IBR", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }

            "RM_SF_ISSUE" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "PRC_MATERIAL" to "PRC Material (${activePrcs.size})",
                            "ISSUED" to "Issued (${rmIssues.size})",
                            "PENDING_RETURN" to "Pend Return (${rmIssues.count { it.returnable && it.qty > it.returnQty }})"
                        ),
                        selectedKey = rmSubTab,
                        onSelect = { rmSubTab = it },
                        testTagPrefix = "rm_tab"
                    )
                }
                if (rmSubTab == "PRC_MATERIAL") {
                    items(activePrcs, key = { it.id }) { prc ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prc.prcNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    Text(prc.productName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text("Qty: ${ErpFormatters.qty(prc.qty)} • Stage: ${prc.currentStage}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                if (canWriteStore) {
                                    Button(
                                        onClick = { issueForPrc = prc; issuePrefillItem = null; issuePrefillQty = null; showIssueMode = "RM_ISSUE" },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Issue RM") }
                                }
                            }
                        }
                    }
                } else {
                    val list = rmIssues.filter { if (rmSubTab == "PENDING_RETURN") it.returnable && it.qty > it.returnQty else true }
                        .filter { search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) || it.issuedTo.contains(search, true) || it.heatBatchNo.contains(search, true) }
                    items(list, key = { it.id }) { issue ->
                        StoreTxnSummaryCard(
                            txn = issue,
                            actionLabel = if (canModifyStore && issue.returnable && issue.qty > issue.returnQty) "Return" else null,
                            onAction = { returnTarget = issue },
                            onReverse = if (canModifyStore && issue.status != "PENDING") ({ viewModel.reverseWorkflowRecord("store_transactions", issue.id, issue.docNo) }) else null,
                            onDelete = if (canDeleteStore) ({ viewModel.deleteStoreTxnWithReversal(issue) }) else null
                        )
                    }
                }
            }

            "TOOL_ISSUE" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "ALL" to "All Tools (${toolIssues.size})",
                            "ISSUED" to "Issued (${toolIssues.count { !it.returnable || it.qty <= it.returnQty }})",
                            "PENDING_RETURN" to "Pend Return (${toolIssues.count { it.returnable && it.qty > it.returnQty }})"
                        ),
                        selectedKey = toolSubTab,
                        onSelect = { toolSubTab = it },
                        testTagPrefix = "tool_tab"
                    )
                }
                val filteredTools = toolIssues.filter {
                    when (toolSubTab) {
                        "PENDING_RETURN" -> it.returnable && it.qty > it.returnQty
                        "ISSUED" -> !it.returnable || it.qty <= it.returnQty
                        else -> true
                    }
                }.filter {
                    search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) || it.issuedTo.contains(search, true)
                }
                items(filteredTools, key = { it.id }) { issue ->
                    StoreTxnSummaryCard(
                        txn = issue,
                        actionLabel = if (canModifyStore && issue.returnable && issue.qty > issue.returnQty) "Return" else null,
                        onAction = { returnTarget = issue },
                        onReverse = if (canModifyStore && issue.status != "PENDING") ({ viewModel.reverseWorkflowRecord("store_transactions", issue.id, issue.docNo) }) else null,
                        onDelete = if (canDeleteStore) ({ viewModel.deleteStoreTxnWithReversal(issue) }) else null
                    )
                }
            }

            "INSPECTION" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "PENDING" to "Pending (${inspections.count { it.status != "COMPLETED" }})",
                            "COMPLETE" to "Complete (${inspections.count { it.status == "COMPLETED" }})"
                        ),
                        selectedKey = inspSubTab,
                        onSelect = { inspSubTab = it },
                        testTagPrefix = "insp_tab"
                    )
                }
                val list = inspections.filter { if (inspSubTab == "PENDING") it.status != "COMPLETED" else it.status == "COMPLETED" }
                    .filter { search.isBlank() || it.docNo.contains(search, true) || it.itemName.contains(search, true) || it.partyName.contains(search, true) }
                items(list, key = { it.id }) { ins ->
                    StoreTxnSummaryCard(
                        txn = ins,
                        actionLabel = when {
                            ins.status != "COMPLETED" && canModifyStore -> "Inspect"
                            ins.status == "COMPLETED" -> "QC QR Tag"
                            else -> null
                        },
                        onAction = {
                            if (ins.status != "COMPLETED") inspectTarget = ins
                            else PrintAndExportService.printHtmlDocument(context, "IIR_TAG_${ins.docNo}", PrintAndExportService.buildOfficialIirQrTagHtml(company, ins))
                        },
                        secondaryActionLabel = if (ins.status == "COMPLETED" && session.isAdmin) "Override" else null,
                        onSecondaryAction = { inspectTarget = ins },
                        onReverse = if (canModifyStore && ins.status != "PENDING") ({ viewModel.reverseWorkflowRecord("store_transactions", ins.id, ins.docNo) }) else null,
                        onDelete = if (canDeleteStore) ({ viewModel.deleteStoreTxnWithReversal(ins) }) else null
                    )
                }
            }

            "PURCHASE_REQUEST" -> {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "PENDING" to "Pending (${purchaseRequests.count { it.status == "PENDING" }})",
                            "COMPLETED" to "Completed (${purchaseRequests.count { it.status == "COMPLETED" || it.status == "APPROVED" }})",
                            "CLOSED" to "Closed (${purchaseRequests.count { it.status == "CLOSED" }})",
                            "ALL" to "All (${purchaseRequests.size})"
                        ),
                        selectedKey = prSubTab,
                        onSelect = { prSubTab = it },
                        testTagPrefix = "pr_tab"
                    )
                }
                val filteredPrs = purchaseRequests.filter { pr ->
                    when (prSubTab) {
                        "PENDING" -> pr.status == "PENDING"
                        "COMPLETED" -> pr.status == "COMPLETED" || pr.status == "APPROVED"
                        "CLOSED" -> pr.status == "CLOSED"
                        else -> true
                    }
                }
                items(filteredPrs, key = { it.id }) { pr ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${pr.docNo} • ${pr.docDate}", style = MonoCodeStyle, color = GvplRoyalBlue)
                                Text(pr.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                Text("Req Qty: ${ErpFormatters.qty(pr.orderQty)} ${pr.uom}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            AdaptiveRowActions(
                                menuTag = "pr_actions_${pr.docNo}",
                                leadingInline = { StatusBadge(pr.status, if (pr.status == "PENDING") BadgeTone.WARNING else BadgeTone.SUCCESS) },
                                actions = buildList {
                                    if (canModifyStore && pr.status == "PENDING") {
                                        add(
                                            ErpRowAction(
                                                id = "close_${pr.id}",
                                                label = "Close PR",
                                                shortLabel = "Close",
                                                tone = RowActionTone.DEFAULT,
                                                onClick = { viewModel.savePurchaseDoc(pr.copy(status = "CLOSED")) }
                                            )
                                        )
                                    }
                                    if (canModifyStore && pr.status != "PENDING") {
                                        add(
                                            ErpRowAction(
                                                id = "reverse_${pr.id}",
                                                label = "Reverse Stage",
                                                icon = GvplIcons.RotateBack,
                                                group = RowActionGroup.REVERSE,
                                                iconOnlyInline = true,
                                                testTag = "reverse_pr_${pr.docNo}",
                                                onClick = { viewModel.reverseWorkflowRecord("purchase_orders", pr.id, pr.docNo) }
                                            )
                                        )
                                    }
                                    if (canDeleteStore) {
                                        add(
                                            ErpRowAction(
                                                id = "delete_${pr.id}",
                                                label = "Delete Purchase Request ${pr.docNo}",
                                                icon = GvplIcons.TrashDelete,
                                                group = RowActionGroup.DELETE,
                                                iconOnlyInline = true,
                                                onClick = { viewModel.deleteRecord("purchase_orders", pr.id, pr.docNo) }
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            "MANUAL_REJECTION" -> items(rejections, key = { it.id }) { rej ->
                StoreTxnSummaryCard(
                    txn = rej,
                    actionLabel = if (canModifyStore) "Edit" else null,
                    onAction = { editingSimple = rej; simpleEntryType = "MANUAL_REJECTION" },
                    onReverse = if (canModifyStore && rej.status != "PENDING") ({ viewModel.reverseWorkflowRecord("store_transactions", rej.id, rej.docNo) }) else null,
                    onDelete = if (canDeleteStore) ({ viewModel.deleteStoreTxnWithReversal(rej) }) else null
                )
            }
            "OPENING_STOCK" -> {
                if (!session.isAdmin) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Read-Only View: Creating, editing, or deleting Opening Stock entries is restricted to GVPL Admin.",
                                style = MaterialTheme.typography.labelMedium,
                                color = t.warningInk,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
                items(openings, key = { it.id }) { op ->
                    StoreTxnSummaryCard(
                        txn = op,
                        actionLabel = if (session.isAdmin && canModifyStore) "Edit" else null,
                        onAction = { editingSimple = op; simpleEntryType = "OPENING_STOCK" },
                        onDelete = if (session.isAdmin) ({ viewModel.deleteStoreTxnWithReversal(op) }) else null
                    )
                }
            }
            "OUT_CHALLAN" -> {
                items(outChallans, key = { it.id }) { ch ->
                    val canRet = ch.returnable && StoreValidation.pendingReturnQty(ch) > StoreValidation.EPS && canModifyStore
                    StoreTxnSummaryCard(
                        txn = ch,
                        actionLabel = "Print",
                        onAction = {
                            PrintAndExportService.printHtmlDocument(context, "OUT_CHALLAN_${ch.docNo}", PrintAndExportService.buildStoreOutChallanHtml(company, ch))
                        },
                        secondaryActionLabel = when {
                            canRet -> "Return"
                            canModifyStore -> "Edit"
                            else -> null
                        },
                        onSecondaryAction = {
                            if (canRet) returnTarget = ch
                            else { editingSimple = ch; simpleEntryType = "OUT_CHALLAN" }
                        },
                        onEdit = if (canRet && canModifyStore) ({ editingSimple = ch; simpleEntryType = "OUT_CHALLAN" }) else null,
                        onReverse = if (canModifyStore && ch.status != "PENDING") ({ viewModel.reverseWorkflowRecord("store_transactions", ch.id, ch.docNo) }) else null,
                        onDelete = if (canDeleteStore) ({ viewModel.deleteStoreTxnWithReversal(ch) }) else null
                    )
                }
            }

            "CLIENT_FORGING" -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricPill("Clients", "${clientForgingRows.map { it.customerName }.distinct().size}", GvplRoyalBlue, Modifier.weight(1f))
                        MetricPill("Received", ErpFormatters.qty(clientForgingRows.sumOf { it.receivedQty }), ForestGreen, Modifier.weight(1f))
                        MetricPill("In WIP", ErpFormatters.qty(clientForgingRows.sumOf { it.wipIssuedQty }), WarmAmber, Modifier.weight(1f))
                        MetricPill("Balance", ErpFormatters.qty(clientForgingRows.sumOf { it.netBalanceQty }), t.accentPrimary, Modifier.weight(1f))
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            val csv = buildString {
                                appendLine("Customer,Item Name,UOM,Latest Heat No,Received Qty,In WIP Qty,Dispatched Qty,Rejected Qty,Net Balance Qty")
                                clientForgingRows.forEach { r ->
                                    appendLine("\"${r.customerName}\",\"${r.itemName}\",${r.uom},\"${r.latestHeatNo}\",${r.receivedQty},${r.wipIssuedQty},${r.dispatchedQty},${r.rejectedQty},${r.netBalanceQty}")
                                }
                            }
                            ShareAndLabelService.shareTextFile(context, "GVPL_Client_Forging_Ledger.csv", "text/csv", csv, "GVPL Client Forging Reconciliation")
                        },
                        modifier = Modifier.fillMaxWidth().testTag("export_client_forging_csv")
                    ) {
                        Text("Export Client Forging Reconciliation CSV")
                    }
                }
                if (clientForgingRows.isEmpty()) {
                    item {
                        EmptyStateCard(
                            "No Client-Supplied Forging Stock Yet",
                            "Log a GRN with Type = 'Client Forging' or 'Jobwork' (or create a Job-Work PRC) to track customer-supplied forging balances automatically.",
                            if (canWriteStore) "Log Client Forging GRN" else null,
                            if (canWriteStore) ({ editingGrn = null; grnFromPo = null; showGrnDialog = true }) else null
                        )
                    }
                } else {
                    itemsIndexed(clientForgingRows, key = { idx, it -> "cf_${idx}_${it.customerName}_${it.itemName}" }) { _, row ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(row.customerName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text(row.itemName, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                StatusBadge("Bal: ${ErpFormatters.qty(row.netBalanceQty)} ${row.uom}", if (row.netBalanceQty > 0) BadgeTone.INFO else BadgeTone.SUCCESS)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricPill("Recv", ErpFormatters.qty(row.receivedQty), ForestGreen, Modifier.weight(1f))
                                MetricPill("WIP", ErpFormatters.qty(row.wipIssuedQty), WarmAmber, Modifier.weight(1f))
                                MetricPill("Disp", ErpFormatters.qty(row.dispatchedQty), GvplRoyalBlue, Modifier.weight(1f))
                                MetricPill("Rej", ErpFormatters.qty(row.rejectedQty), if (row.rejectedQty > 0) MutedCrimson else t.textMeta, Modifier.weight(1f))
                            }
                            if (row.latestHeatNo.isNotBlank()) {
                                KeyValueLine("Latest Heat / Batch", row.latestHeatNo, isMono = true)
                            }
                        }
                    }
                }
            }

            "WAREHOUSE_LEDGER" -> {
                item {
                    EnterpriseWarehouseLedgerSection(
                        items = itemsList,
                        storeTxns = allTxns,
                        prcs = allPrcs,
                        outsourceChallans = outsourceChallans,
                        valveSerials = valveSerials,
                        financeVouchers = financeVouchers,
                        company = company,
                        searchQuery = search,
                        canWriteStore = canWriteStore,
                        defaultActorName = session.member?.displayName ?: "GVPL Store",
                        onInterUnitTransfer = { itemName, heatBatchNo, soRef, src, dest, qty, destUnit, ackBy, rem ->
                            viewModel.postInterUnitWarehouseTransfer(
                                itemName = itemName,
                                heatBatchNo = heatBatchNo,
                                salesOrderRef = soRef,
                                sourceBucket = src,
                                destBucket = dest,
                                qty = qty,
                                destUnitLabel = destUnit,
                                ackBy = ackBy,
                                remark = rem
                            )
                        }
                    )
                }
            }

            "GATE_CONTROL", "PHYSICAL_AUDIT", "SCRAP_REGISTER" -> {
                item {
                    StorePhase4Section(
                        section = section,
                        records = gateAndAuditRecords,
                        items = itemsList,
                        parties = parties,
                        company = company,
                        searchQuery = search,
                        selectedFy = selectedFy,
                        isAdmin = session.isAdmin,
                        canWrite = canWriteStore,
                        canModify = canModifyStore,
                        canDelete = canDeleteStore,
                        externalAddRequestCounter = phase4AddTrigger,
                        onSaveRecord = { viewModel.saveGateAuditRecord(it) },
                        onApproveAudit = { audit, approve -> viewModel.approveStockAudit(audit, approve) },
                        onDeleteRecord = { viewModel.deleteGateAuditRecord(it) }
                    )
                }
            }
        }
        item(key = "cloud_footer_store_transactions") {
            CloudWindowFooterBar(
                collectionName = "store_transactions",
                meta = windowMetaMap["store_transactions"],
                onLoadMore = { viewModel.loadMoreCollection("store_transactions") },
                onSearchCloud = { viewModel.searchCloudHistory("store_transactions", it) }
            )
        }
    }

    // Dialog wiring
    if (showLocDialog) {
        StoreLocationDialog(
            initial = editingLoc,
            nextDocNo = StoreCatalog.nextStoreDocNo(allTxns, "STORE_LOCATION"),
            today = viewModel.todayStr(),
            txns = allTxns,
            onDismiss = { showLocDialog = false },
            onSave = { viewModel.saveStoreTxn(it); showLocDialog = false }
        )
    }
    historyItem?.let { item ->
        ItemHistoryDialog(item = item, txns = allTxns, onDismiss = { historyItem = null })
    }
    if (showGrnDialog) {
        StoreGrnDialog(
            editing = editingGrn,
            fromPo = grnFromPo,
            nextDocNo = StoreCatalog.nextStoreDocNo(allTxns, "GRN"),
            today = viewModel.todayStr(),
            parties = parties,
            itemsList = itemsList,
            locations = locations,
            purchaseDocs = allPurchaseDocs,
            txns = allTxns,
            configMasters = configMasters,
            fy = selectedFy,
            autoGenDocNumbers = appSettings.autoGenerateDocNumbers,
            strictMakerChecker = appSettings.strictMakerCheckerEnabled,
            operatorMode = appSettings.activeOperatorMode,
            actorName = session.member?.displayName ?: "Storekeeper",
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showGrnDialog = false
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = { showGrnDialog = false },
            onSave = { viewModel.saveStoreTxn(it); showGrnDialog = false }
        )
    }
    showIssueMode?.let { mode ->
        StoreIssueDialog(
            mode = mode,
            forPrc = issueForPrc,
            nextDocNo = StoreCatalog.nextStoreDocNo(allTxns, mode),
            today = viewModel.todayStr(),
            itemsList = itemsList,
            employees = employees,
            txns = allTxns,
            prcs = allPrcs,
            bomDefinitions = bomDefinitions,
            parties = parties,
            configMasters = configMasters,
            prefillItemName = issuePrefillItem,
            prefillQty = issuePrefillQty,
            fy = selectedFy,
            strictMakerChecker = appSettings.strictMakerCheckerEnabled,
            operatorMode = appSettings.activeOperatorMode,
            actorName = session.member?.displayName ?: "Storekeeper",
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showIssueMode = null
                issuePrefillItem = null
                issuePrefillQty = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = { showIssueMode = null; issuePrefillItem = null; issuePrefillQty = null },
            onSave = { viewModel.saveStoreTxn(it); showIssueMode = null; issuePrefillItem = null; issuePrefillQty = null }
        )
    }
    returnTarget?.let { target ->
        StoreReturnDialog(
            target = target,
            onDismiss = { returnTarget = null },
            onConfirmReturn = { reuse, missed, broken, scrap, r, retDate ->
                viewModel.returnStoreIssue(target, reuse, r, retDate, missed, broken, scrap)
                returnTarget = null
            }
        )
    }
    inspectTarget?.let { target ->
        StoreInspectionDialog(
            target = target,
            txns = allTxns,
            company = company,
            isAdmin = session.isAdmin,
            onDismiss = { inspectTarget = null },
            onComplete = { ok, rej, rk, rem, miss, scr, dt, loc, andPrintTag, adminOverride, updatedLinesText ->
                viewModel.completeStoreInspection(
                    txn = target,
                    acceptedQty = ok,
                    rejectedQty = rej,
                    rack = rk,
                    remark = rem,
                    missedQty = miss,
                    scrapQty = scr,
                    transDate = dt,
                    location = loc,
                    adminOverride = adminOverride,
                    lineItemsText = updatedLinesText
                )
                if (andPrintTag) {
                    val printRec = target.copy(
                        txnDate = dt.ifBlank { target.txnDate },
                        acceptedQty = ok,
                        rejectedQty = rej,
                        missedQty = miss,
                        scrapQty = scr,
                        location = loc.ifBlank { target.location },
                        rack = rk.ifBlank { target.rack },
                        status = "COMPLETED",
                        remark = rem
                    )
                    PrintAndExportService.printHtmlDocument(
                        context,
                        "IIR_TAG_${printRec.docNo}",
                        PrintAndExportService.buildOfficialIirQrTagHtml(company, printRec)
                    )
                }
                inspectTarget = null
            }
        )
    }
    if (showPrDialog) {
        StorePurchaseRequestDialog(
            nextIndentNo = GvplPurchaseCatalog.nextPurchaseDocNo(allPurchaseDocs, "INDENT", selectedFy),
            today = viewModel.todayStr(),
            itemsList = itemsList,
            existingPurchaseDocs = allPurchaseDocs,
            parties = parties,
            configMasters = configMasters,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showPrDialog = false
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = { showPrDialog = false },
            onSaveIndent = { viewModel.savePurchaseDoc(it); showPrDialog = false }
        )
    }
    verifyItem?.let { item ->
        StoreVerifyDialog(
            item = item,
            nextDocNo = StoreCatalog.nextStoreDocNo(allTxns, "STOCK_VERIFICATION"),
            today = viewModel.todayStr(),
            txns = allTxns,
            onDismiss = { verifyItem = null },
            onConfirm = { viewModel.saveStoreTxn(it); verifyItem = null }
        )
    }
    simpleEntryType?.let { type ->
        StoreSimpleEntryDialog(
            txnType = type,
            editing = editingSimple,
            isAdmin = session.isAdmin,
            nextDocNo = editingSimple?.docNo ?: StoreCatalog.nextStoreDocNo(allTxns, type),
            today = viewModel.todayStr(),
            itemsList = itemsList,
            parties = parties,
            txns = allTxns,
            configMasters = configMasters,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                simpleEntryType = null
                editingSimple = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = { simpleEntryType = null; editingSimple = null },
            onSave = { viewModel.saveStoreTxn(it); simpleEntryType = null; editingSimple = null }
        )
    }
    thermalLabels?.let { payloads ->
        ThermalLabelQuickDialog(
            labels = payloads,
            defaultSize = ThermalLabelSize.TAG_50X25,
            onDismiss = { thermalLabels = null }
        )
    }
}

@Composable
private fun StoreTxnSummaryCard(
    txn: StoreTxnRecord,
    actionLabel: String?,
    onAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: () -> Unit = {},
    onEdit: (() -> Unit)? = null,
    onReverse: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val txnWh = remember(txn.id, txn.lineItemsText, txn.status) { EnterpriseUpgradeEngine.parseStoreWarehouseMeta(txn) }
    GvplCard(contentPadding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${txn.docNo} • ${txn.txnDate}", style = MonoCodeStyle, color = GvplRoyalBlue)
                    StatusBadge(
                        txn.status,
                        when (txn.status.uppercase()) {
                            "PENDING_RETURN", "PENDING", "PENDING_APPROVAL" -> BadgeTone.WARNING
                            "REJECTED" -> BadgeTone.DANGER
                            "COMPLETED", "VERIFIED", "APPROVED" -> BadgeTone.SUCCESS
                            else -> BadgeTone.INFO
                        }
                    )
                    if (txnWh.mrNo.isNotBlank()) StatusBadge("MR", BadgeTone.WARNING)
                    else if (txnWh.mivNo.isNotBlank()) StatusBadge("MIV", BadgeTone.INFO)
                }
                Text(txn.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
            }
            AdaptiveRowActions(
                menuTag = "store_txn_actions_${txn.docNo}",
                actions = buildList {
                    if (secondaryActionLabel != null) {
                        add(
                            ErpRowAction(
                                id = "sec_${txn.id}",
                                label = secondaryActionLabel,
                                tone = RowActionTone.DEFAULT,
                                onClick = onSecondaryAction
                            )
                        )
                    }
                    if (actionLabel != null) {
                        add(
                            ErpRowAction(
                                id = "pri_${txn.id}",
                                label = actionLabel,
                                tone = RowActionTone.PRIMARY,
                                onClick = onAction
                            )
                        )
                    }
                    if (onEdit != null) {
                        add(
                            ErpRowAction(
                                id = "edit_${txn.id}",
                                label = "Edit ${txn.docNo}",
                                shortLabel = "Edit",
                                icon = GvplIcons.EditPen,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                onClick = onEdit
                            )
                        )
                    }
                    if (onReverse != null) {
                        add(
                            ErpRowAction(
                                id = "reverse_${txn.id}",
                                label = "Reverse Stage",
                                icon = GvplIcons.RotateBack,
                                group = RowActionGroup.REVERSE,
                                iconOnlyInline = true,
                                testTag = "reverse_txn_${txn.docNo}",
                                onClick = onReverse
                            )
                        )
                    }
                    if (onDelete != null) {
                        add(
                            ErpRowAction(
                                id = "delete_${txn.id}",
                                label = "Delete ${txn.docNo}",
                                icon = GvplIcons.TrashDelete,
                                group = RowActionGroup.DELETE,
                                iconOnlyInline = true,
                                onClick = onDelete
                            )
                        )
                    }
                }
            )
        }
        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = t.border.copy(alpha = 0.5f))
        Spacer(Modifier.height(4.dp))
        KeyValueLine("Qty / Batch", "${ErpFormatters.qty(txn.qty)} ${txn.uom} | Batch: ${txn.heatBatchNo.ifBlank { "-" }}", isMono = true)
        if (txn.rack.isNotBlank() || txn.location.isNotBlank()) {
            KeyValueLine("Location / Rack", listOf(txn.location, txn.rack).filter { it.isNotBlank() }.joinToString(" • "))
        }
        if (txn.txnType == "INSPECTION" && (txn.acceptedQty > 0.0 || txn.missedQty > 0.0 || txn.rejectedQty > 0.0 || txn.scrapQty > 0.0)) {
            KeyValueLine(
                "QC Split",
                "OK: ${ErpFormatters.qty(txn.acceptedQty)} | Miss: ${ErpFormatters.qty(txn.missedQty)} | Rej: ${ErpFormatters.qty(txn.rejectedQty)} | Scrap: ${ErpFormatters.qty(txn.scrapQty)}",
                isMono = true
            )
        }
        if (txn.returnQty > 0.0 || txn.missedQty > 0.0 || txn.rejectedQty > 0.0 || txn.scrapQty > 0.0 || txn.returnedDate.isNotBlank()) {
            val splitParts = buildList {
                add("Reuse: ${ErpFormatters.qty(txn.returnQty)}")
                if (txn.missedQty > 0.0) add("Miss: ${ErpFormatters.qty(txn.missedQty)}")
                if (txn.rejectedQty > 0.0) add("Broken: ${ErpFormatters.qty(txn.rejectedQty)}")
                if (txn.scrapQty > 0.0) add("Scrap: ${ErpFormatters.qty(txn.scrapQty)}")
            }.joinToString(" | ")
            KeyValueLine(
                "Returned",
                "$splitParts ${txn.uom}${if (txn.returnedDate.isNotBlank()) " on ${txn.returnedDate}" else ""}",
                isMono = true
            )
        }
        if (txn.partyName.isNotBlank() || txn.issuedTo.isNotBlank()) {
            KeyValueLine("Party / Issued To", txn.partyName.ifBlank { txn.issuedTo })
        }
    }
}
