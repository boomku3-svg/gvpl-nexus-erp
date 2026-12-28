package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ConfigMasterRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.IbrEngine
import com.example.data.IbrPrefillDraft
import com.example.data.IbrSubTab
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.ProcessLogEnterpriseMeta
import com.example.data.V2vTransferEngine
import com.example.data.ProductionCatalog
import com.example.data.ProductionValidation
import com.example.services.EnterprisePrintDossiers
import com.example.services.PrintAndExportService
import com.example.services.ThermalLabelPayload
import com.example.services.ThermalLabelSize
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.CloudWindowFooterBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SearchableOption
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

private val PROD_SUB_TABS = listOf(
    "ORDER_DEMAND" to "Order Demand",
    "MRP" to "MRP",
    "SOP_DESK" to "SOP Desk",
    "STAGE_BOARD" to "Production Log",
    "QR_LOG" to "Production Log(QR)",
    "OUTSOURCE" to "Outsource",
    "PROCESS" to "Process",
    "REASON_MASTER" to "Reason Master",
    "TOOLING_DIES" to "Patterns & Dies",
    "PROD_SCHEDULE" to "Planning Schedule"
)

@Composable
fun OutsourceScreen(viewModel: ErpViewModel) {
    ProductionScreen(
        viewModel = viewModel,
        initialSection = "OUTSOURCE",
        onOpenQrScanner = {}
    )
}

@Composable
fun ProductionScreen(
    viewModel: ErpViewModel,
    initialQrQuery: String = "",
    onClearQrQuery: () -> Unit = {},
    onOpenQrScanner: () -> Unit,
    initialSection: String = "SOP_DESK"
) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val allProcessLogs by viewModel.allProcessLogs.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val toolingAssets by viewModel.toolingAssets.collectAsStateWithLifecycle()
    val allMachineDowntime by viewModel.allMachineDowntime.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val legacyFlags by viewModel.legacyFlags.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val pendingPrcPrefill by viewModel.pendingPrcPrefill.collectAsStateWithLifecycle()
    val agentDraftAction by viewModel.agentDraftAction.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val ibrLogs by viewModel.ibrLogs.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val vendorRates by viewModel.vendorRates.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()

    val prodRbac = remember(session) {
        ProductionValidation.buildRbacCapabilities(
            isAdmin = session.isAdmin,
            canWrite = viewModel.canCurrentUserWrite("Production"),
            canModify = viewModel.canCurrentUserModify("Production"),
            canDelete = viewModel.canCurrentUserDelete("Production")
        )
    }
    val canWrite = prodRbac.canWriteProduction
    val canModify = prodRbac.canModifyProduction
    val canDelete = prodRbac.canDeleteProduction
    val fy = selectedFy
    val today = remember { viewModel.todayStr() }

    var activeSection by remember(initialQrQuery, initialSection) {
        mutableStateOf(if (initialQrQuery.isNotBlank()) "QR_LOG" else initialSection)
    }
    var searchQuery by remember(initialQrQuery) { mutableStateOf(initialQrQuery) }

    // Sub-filters
    var sopStatusTab by remember { mutableStateOf("PLANNING") }
    var sopRouteFilter by remember { mutableStateOf("ALL") }
    var outsourceTab by remember { mutableStateOf("PENDING") }
    var reasonTab by remember { mutableStateOf("REJECTION_REASON") }
    var stageFilterForQr by remember { mutableStateOf("ALL") }

    LaunchedEffect(activeSection, sopStatusTab, outsourceTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.PRODUCTION,
            subTab = activeSection,
            searchQuery = searchQuery
        )
    }

    // QR Workbench state
    var qrActionTab by remember { mutableStateOf("ADD_LOG") }
    var selectedQrPrcId by remember { mutableStateOf("") }
    var qrStage by remember { mutableStateOf("Cutting") }
    var qrNextStage by remember { mutableStateOf("Forging") }
    var qrOkQty by remember { mutableStateOf("10") }
    var qrRejQty by remember { mutableStateOf("0") }
    var qrOperator by remember { mutableStateOf("") }
    var qrMachine by remember { mutableStateOf("") }
    var qrShift by remember { mutableStateOf("DAY SHIFT") }
    var qrReason by remember { mutableStateOf("") }
    var qrStartTime by remember { mutableStateOf("09:00") }
    var qrEndTime by remember { mutableStateOf("17:30") }
    var qrWipHeatLot by remember { mutableStateOf("") }
    var qrRemark by remember { mutableStateOf("") }
    var qrErrorText by remember { mutableStateOf<String?>(null) }
    var kioskExpanded by remember { mutableStateOf(false) }
    var kioskOperator by remember { mutableStateOf("") }
    var kioskSessionQty by remember { mutableStateOf("1") }
    var kioskRunning by remember { mutableStateOf(false) }
    var kioskStartMillis by remember { mutableStateOf(0L) }
    var kioskElapsedSec by remember { mutableStateOf(0) }
    var kioskStartClockText by remember { mutableStateOf("") }

    LaunchedEffect(kioskRunning, kioskStartMillis) {
        while (kioskRunning && kioskStartMillis > 0L) {
            kioskElapsedSec = ((System.currentTimeMillis() - kioskStartMillis) / 1000L).toInt().coerceAtLeast(0)
            kotlinx.coroutines.delay(1000L)
        }
    }

    // Dialog states
    var sopSplitPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var editingPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var showPrcDialog by remember { mutableStateOf(false) }
    var editingChallan by remember { mutableStateOf<OutsourceChallanRecord?>(null) }
    var prefillChallanPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var showChallanDialog by remember { mutableStateOf(false) }
    var receiveChallan by remember { mutableStateOf<OutsourceChallanRecord?>(null) }
    var grnScChallan by remember { mutableStateOf<OutsourceChallanRecord?>(null) }
    var editingProcess by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var showProcessDialog by remember { mutableStateOf(false) }
    var editingReason by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var showReasonDialog by remember { mutableStateOf(false) }
    var thermalPrcLabels by remember { mutableStateOf<List<ThermalLabelPayload>?>(null) }
    var showVendorRatesDialog by remember { mutableStateOf(false) }
    var selectedMrpItems by remember { mutableStateOf(setOf<String>()) }
    var showBulkMrpDialog by remember { mutableStateOf(false) }
    var mrpHistoryItemName by remember { mutableStateOf<String?>(null) }
    var toolingAddTrigger by remember { mutableStateOf(0) }
    var reqMaterialPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var routePrc by remember { mutableStateOf<PrcRecord?>(null) }
    var startGatePrc by remember { mutableStateOf<PrcRecord?>(null) }
    var confirmCompletePrc by remember { mutableStateOf<Pair<PrcRecord, List<String>>?>(null) }
    var confirmShortClosePrc by remember { mutableStateOf<PrcRecord?>(null) }
    var mrpBreakdownRow by remember { mutableStateOf<ProductionCatalog.MrpForecastRow?>(null) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val normalized = when (val u = sub.uppercase()) {
            "PRODUCTION_LOG" -> "STAGE_BOARD"
            else -> u
        }
        if (PROD_SUB_TABS.any { it.first == normalized }) {
            activeSection = normalized
            searchQuery = ""
        }
    }

    LaunchedEffect(pendingPrcPrefill) {
        val pre = pendingPrcPrefill ?: return@LaunchedEffect
        viewModel.consumePrcPrefill()
        activeSection = "SOP_DESK"
        editingPrc = pre
        showPrcDialog = true
    }

    LaunchedEffect(agentDraftAction) {
        val act = agentDraftAction ?: return@LaunchedEffect
        when (act.type.uppercase()) {
            "OPEN_PRC" -> {
                viewModel.consumeAgentDraftAction()
                activeSection = "SOP_DESK"
                val prod = act.payload["productName"].orEmpty()
                val qVal = act.payload["qty"]?.toDoubleOrNull() ?: 100.0
                editingPrc = PrcRecord(productName = prod, qty = if (qVal > 0.0) qVal else 100.0)
                showPrcDialog = true
            }
            "OPEN_OUTSOURCE" -> {
                viewModel.consumeAgentDraftAction()
                activeSection = "OUTSOURCE"
                val prcRef = act.payload["prcNo"].orEmpty()
                val procName = act.payload["processName"].orEmpty()
                val matchedPrc = allPrcs.firstOrNull { it.prcNo.equals(prcRef, ignoreCase = true) }
                prefillChallanPrc = matchedPrc
                editingChallan = if (matchedPrc == null && (prcRef.isNotBlank() || procName.isNotBlank())) {
                    OutsourceChallanRecord(prcNo = prcRef, processName = procName)
                } else null
                showChallanDialog = true
            }
        }
    }

    // Derived live datasets
    val processRecords = remember(configMasters) {
        configMasters.filter { it.masterType == "PROCESS_STAGE" }.sortedBy { it.code }
    }
    val stageOptions = remember(processRecords) {
        linkedSetOf<String>().apply {
            addAll(ProductionCatalog.STAGE_ORDER)
            processRecords.filter { it.status == "ACTIVE" }.forEach { add(it.name) }
        }.toList()
    }
    val orderDemandRows = remember(itemsList, allPrcs, allSalesDocs, allDispatches) {
        ProductionCatalog.computeOrderDemandRows(
            items = itemsList,
            prcs = allPrcs,
            salesDocs = allSalesDocs,
            dispatches = allDispatches
        )
    }
    val mrpRows = remember(
        itemsList,
        allPrcs,
        allPurchaseDocs,
        allStoreTxns,
        legacyFlags.legacySubstringMrpMatch,
        allSalesDocs,
        allDispatches,
        bomDefinitions
    ) {
        ProductionCatalog.computeMrpRows(
            items = itemsList,
            prcs = allPrcs,
            purchaseDocs = allPurchaseDocs,
            storeTxns = allStoreTxns,
            legacySubstringMatch = legacyFlags.legacySubstringMrpMatch,
            salesDocs = allSalesDocs,
            dispatches = allDispatches,
            bomDefinitions = bomDefinitions
        )
    }
    val stageCards = remember(configMasters, allPrcs, allQcRecords, allProcessLogs) {
        ProductionCatalog.computeStageBoardCards(configMasters, allPrcs, allQcRecords, allProcessLogs)
    }

    val openNewPrc: (String, Double) -> Unit = { prod, q ->
        editingPrc = PrcRecord(productName = prod, qty = if (q > 0.0) q else 100.0)
        showPrcDialog = true
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Section Toolbar + Search + Optional GVPL Defaults Button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionToolbar(
                title = "Production",
                subtitle = "Order Demand, MRP, SOP Desk, 18-Stage Log, QR Console & GST Sec 143 Outsource",
                searchQuery = searchQuery,
                onSearchChange = {
                    searchQuery = it
                    if (it.isBlank() && initialQrQuery.isNotBlank()) onClearQrQuery()
                },
                addButtonLabel = when (activeSection) {
                    "OUTSOURCE" -> if (canWrite) "Add Challan" else null
                    "PROCESS" -> if (canWrite) "Add Process" else null
                    "REASON_MASTER" -> if (canWrite) "Add Reason" else null
                    "TOOLING_DIES" -> if (canWrite) "Add Pattern / Die" else null
                    "PROD_SCHEDULE" -> null
                    else -> if (canWrite) "New PRC" else null
                },
                onAddClick = if (canWrite) {
                    {
                        when (activeSection) {
                            "OUTSOURCE" -> {
                                editingChallan = null
                                prefillChallanPrc = null
                                showChallanDialog = true
                            }
                            "PROCESS" -> {
                                editingProcess = null
                                showProcessDialog = true
                            }
                            "REASON_MASTER" -> {
                                editingReason = null
                                showReasonDialog = true
                            }
                            "TOOLING_DIES" -> toolingAddTrigger++
                            else -> {
                                editingPrc = null
                                showPrcDialog = true
                            }
                        }
                    }
                } else null,
                extraActionLabel = "Scan QR",
                extraActionIcon = GvplIcons.QrScan,
                onExtraAction = onOpenQrScanner,
                testTagPrefix = "production"
            )

            if (prodRbac.canLoadProductionDefaults && showSampleLoaders) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.seedProductionDefaults() },
                        enabled = !isSeeding,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("load_prod_defaults_btn")
                    ) {
                        Icon(
                            GvplIcons.DownloadCloud,
                            contentDescription = "Load GVPL Production Defaults",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isSeeding) "Loading GVPL Defaults..." else "Load GVPL Production Defaults",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // 8-Module Navigation Strip
            FilterChipStrip(
                options = PROD_SUB_TABS,
                selectedKey = activeSection,
                onSelect = { activeSection = it },
                testTagPrefix = "prod_section"
            )
        }

        when (activeSection) {
            // ---------------- 1. ORDER DEMAND ----------------
            "ORDER_DEMAND" -> {
                val filtered = remember(orderDemandRows, searchQuery) {
                    orderDemandRows.filter {
                        searchQuery.isBlank() || it.itemName.contains(searchQuery, true) || it.itemCode.contains(searchQuery, true)
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Order Demand Items",
                                subtitle = "Add Finish Goods or Semi-Finish items in Item Master to calculate live demand & shortages."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { row ->
                        GvplCard(modifier = Modifier.testTag("order_demand_${row.id}")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(row.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${row.itemCode.ifBlank { "-" }} • ${row.itemType.replace('_', ' ')}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textSecondary
                                    )
                                }
                                StatusBadge(
                                    label = if (row.shortageQty > 0) "SHORT ${row.shortageQty.toInt()}" else "COVERED",
                                    tone = if (row.shortageQty > 0) BadgeTone.DANGER else BadgeTone.SUCCESS
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricPill("Demand", ErpFormatters.qty(row.totalDemand), modifier = Modifier.weight(1f))
                                MetricPill("MRP/PRC", ErpFormatters.qty(row.mrpQty), modifier = Modifier.weight(1f))
                                MetricPill("RTD Stk", ErpFormatters.qty(row.rtdQty), modifier = Modifier.weight(1f))
                                MetricPill("Shortage", ErpFormatters.qty(row.shortageQty), modifier = Modifier.weight(1f))
                            }
                            if (canWrite) {
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        if (row.shortageQty <= 0.0) {
                                            viewModel.showMessage("No shortage for ${row.itemName}: already covered by RTD Stock and active WIP.")
                                        } else {
                                            val existingPlanning = allPrcs.firstOrNull {
                                                it.productName.equals(row.itemName, true) && it.status == "PLANNING"
                                            }
                                            if (existingPlanning != null) {
                                                viewModel.showMessage("Planning PRC ${existingPlanning.prcNo} already exists for ${row.itemName}.")
                                            } else {
                                                openNewPrc(row.itemName, row.shortageQty)
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Icon(GvplIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Create PRC")
                                }
                            }
                        }
                    }
                }
            }

            // ---------------- 2. MRP FORECAST ----------------
            "MRP" -> {
                val filtered = remember(mrpRows, searchQuery) {
                    mrpRows.filter {
                        searchQuery.isBlank() || it.itemName.contains(searchQuery, true) || it.itemCode.contains(searchQuery, true)
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (canWrite && selectedMrpItems.isNotEmpty()) {
                        item {
                            GvplCard(contentPadding = PaddingValues(10.dp), backgroundColor = t.accentContainer, borderColor = t.accentBorder) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${selectedMrpItems.size} shortage item(s) selected",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = t.accentPrimary
                                    )
                                    Button(
                                        onClick = { showBulkMrpDialog = true },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text("Bulk PR / PO")
                                    }
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No MRP Items",
                                subtitle = "Items added in Item Master appear here automatically with live Store stock, WIP, PR, and PO metrics."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { row ->
                        val eligibleBulk = canWrite && row.netShortage > 0.0 && row.itemType != "FINISH_GOODS"
                        GvplCard(modifier = Modifier.testTag("mrp_row_${row.id}")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    if (eligibleBulk) {
                                        Checkbox(
                                            checked = row.itemName in selectedMrpItems,
                                            onCheckedChange = { ck ->
                                                selectedMrpItems = if (ck) selectedMrpItems + row.itemName else selectedMrpItems - row.itemName
                                            }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(row.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${row.itemType.replace('_', ' ')} • ${row.materialGrade.ifBlank { row.itemCode }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textSecondary
                                        )
                                    }
                                }
                                val netLabel = when {
                                    row.netBalance < -0.001 -> "NET -${ErpFormatters.qty(-row.netBalance)} ${row.uom}"
                                    row.netBalance > 0.001 -> "+${ErpFormatters.qty(row.netBalance)} ${row.uom}"
                                    else -> "OK (0)"
                                }
                                Surface(
                                    onClick = { mrpBreakdownRow = row },
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("mrp_breakdown_btn_${row.id}")
                                ) {
                                    Box(contentAlignment = Alignment.CenterEnd) {
                                        StatusBadge(
                                            label = netLabel,
                                            tone = if (row.netBalance < -0.001) BadgeTone.DANGER else BadgeTone.SUCCESS
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricPill("Demand", ErpFormatters.qty(row.demand), modifier = Modifier.weight(1f))
                                MetricPill("Avail", ErpFormatters.qty(row.availableStock), modifier = Modifier.weight(1f))
                                MetricPill("WIP", ErpFormatters.qty(row.wipStock), modifier = Modifier.weight(1f))
                                MetricPill("PR/PO", "${row.prGenerated.toInt()}/${row.pendingPo.toInt()}", modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { mrpHistoryItemName = row.itemName },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.History, contentDescription = "PO and GRN history", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("History")
                                }
                                if (canWrite) {
                                    Button(
                                        onClick = {
                                            if (row.netShortage <= 0.0) {
                                                viewModel.showMessage("No net shortage for ${row.itemName}: already covered by Stock, WIP, PR, and PO.")
                                            } else {
                                                val existingPlanning = allPrcs.firstOrNull {
                                                    it.productName.equals(row.itemName, true) && it.status == "PLANNING"
                                                }
                                                if (existingPlanning != null) {
                                                    viewModel.showMessage("Planning PRC ${existingPlanning.prcNo} already exists for ${row.itemName}.")
                                                } else {
                                                    openNewPrc(row.itemName, row.netShortage)
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                    ) {
                                        Text("+ PRC")
                                    }
                                    Button(
                                        onClick = { viewModel.createPurchaseIndentFromMrp(row) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text("+ PR")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        EnterpriseOrderWiseMrpCard(viewModel = viewModel, canWrite = canWrite)
                    }
                }
            }

            // ---------------- 3. SOP DESK ----------------
            "SOP_DESK" -> {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChipStrip(
                        options = listOf(
                            "PLANNING" to "Planning (${prcs.count { it.status == "PLANNING" }})",
                            "IN_PROGRESS" to "In Progress (${prcs.count { it.status == "IN_PROGRESS" }})",
                            "COMPLETED" to "Completed (${prcs.count { it.status == "COMPLETED" }})",
                            "ON_HOLD" to "On Hold (${prcs.count { it.status == "ON_HOLD" }})",
                            "SHORT_CLOSED" to "Short Closed (${prcs.count { it.status == "SHORT_CLOSED" }})"
                        ),
                        selectedKey = sopStatusTab,
                        onSelect = { sopStatusTab = it },
                        testTagPrefix = "sop_status"
                    )
                    FilterChipStrip(
                        options = listOf("ALL" to "All Routes", "REGULAR" to "Regular", "REWORK" to "Rework"),
                        selectedKey = sopRouteFilter,
                        onSelect = { sopRouteFilter = it },
                        testTagPrefix = "sop_route"
                    )
                }
                val filtered = remember(prcs, sopStatusTab, sopRouteFilter, searchQuery) {
                    prcs.filter { p ->
                        p.status == sopStatusTab &&
                            (sopRouteFilter == "ALL" || (p.prcType.ifBlank { "REGULAR" }) == sopRouteFilter) &&
                            (searchQuery.isBlank() ||
                                p.prcNo.contains(searchQuery, true) ||
                                p.productName.contains(searchQuery, true) ||
                                p.customerName.contains(searchQuery, true) ||
                                p.batchNo.contains(searchQuery, true))
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No PRCs in ${sopStatusTab.replace('_', ' ')}",
                                subtitle = if (showSampleLoaders) "Tap + New PRC or Load GVPL Defaults to get started." else "Tap + New PRC to get started."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { prc ->
                        GvplCard(modifier = Modifier.testTag("prc_card_${prc.prcNo}")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(prc.prcNo, style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = GvplRoyalBlue)
                                StatusBadge(
                                    label = prc.status.replace('_', ' '),
                                    tone = when (prc.status) {
                                        "COMPLETED" -> BadgeTone.SUCCESS
                                        "IN_PROGRESS" -> BadgeTone.INFO
                                        "ON_HOLD" -> BadgeTone.WARNING
                                        "SHORT_CLOSED" -> BadgeTone.DANGER
                                        else -> BadgeTone.NEUTRAL
                                    }
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(prc.productName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            KeyValueLine("Customer", prc.customerName.ifBlank { "SELF" })
                            KeyValueLine("Date / Batch", "${prc.prcDate} • Batch ${prc.batchNo.ifBlank { "-" }} • Stage: ${prc.currentStage}")
                            KeyValueLine("Progress", "${ErpFormatters.qty(prc.completedQty)} / ${ErpFormatters.qty(prc.qty)} (Rej: ${ErpFormatters.qty(prc.rejectedQty)})")
                            if (prc.remark.isNotBlank() || prc.instruction.isNotBlank()) {
                                KeyValueLine("Note", prc.remark.ifBlank { prc.instruction })
                            }
                            val linkedIbrLog = remember(prc.prcNo, prc.soNo, prc.customerName, ibrLogs) {
                                val prcNoClean = prc.prcNo.trim()
                                val soNoClean = prc.soNo.trim()
                                ibrLogs.firstOrNull {
                                    (prcNoClean.isNotBlank() && it.prcNo.trim().equals(prcNoClean, true)) ||
                                        (soNoClean.isNotBlank() && it.orderNo.trim().equals(soNoClean, true) && it.clientName.equals(prc.customerName, true))
                                }
                            }
                            val prcIsIbr = remember(prc, itemsList, allSalesDocs, ibrLogs) {
                                IbrEngine.isPrcIbr(prc, itemsList, allSalesDocs, ibrLogs)
                            }
                            val prcIbrMatch = remember(prcIsIbr, linkedIbrLog, prc.productName, prc.customerName, prc.qty, ibrMtcs) {
                                if (prcIsIbr || linkedIbrLog != null) {
                                    IbrEngine.matchForOrderLine(prc.productName, prc.customerName, prc.qty, ibrMtcs)
                                } else {
                                    null
                                }
                            }
                            if (linkedIbrLog != null || (prcIsIbr && prcIbrMatch != null)) {
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    color = t.headerSurface,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (linkedIbrLog != null) {
                                                Text(
                                                    "IBR MTC: ${linkedIbrLog.mtcNo} (${IbrEngine.fmtQty(linkedIbrLog.qty)} sets)",
                                                    style = MonoCodeStyle,
                                                    color = t.successInk
                                                )
                                                Text(
                                                    "Status: ${linkedIbrLog.status}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t.textSecondary
                                                )
                                            } else if (prcIbrMatch != null) {
                                                Text(
                                                    "${if (prcIbrMatch.spec.nominalSizeMm > 0) "IBR ${prcIbrMatch.spec.calculatedForgingMm}mm" else "IBR"}: ${prcIbrMatch.statusLabel} (${prcIbrMatch.primaryMtcNo})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = t.accentPrimary
                                                )
                                                Text(
                                                    "${prcIbrMatch.primaryOwnerLabel} • ${prcIbrMatch.primaryCustodyLabel}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t.textSecondary
                                                )
                                            }
                                        }
                                        if (viewModel.canCurrentUserAccessIbrWrite()) {
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.navigateToIbr(
                                                        IbrPrefillDraft(
                                                            subTab = IbrSubTab.STOCK,
                                                            sourceModule = "PRODUCTION_PRC",
                                                            clientName = prc.customerName,
                                                            orderNo = prc.soNo,
                                                            prcNo = prc.prcNo,
                                                            description = prc.productName,
                                                            qty = IbrEngine.fmtQty(prc.qty)
                                                        )
                                                    )
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("Consume IBR", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canWrite && prc.status == "PLANNING") {
                                    Button(
                                        onClick = { startGatePrc = prc },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_start_gate_${prc.prcNo}")
                                    ) { Text("Start") }
                                    OutlinedButton(
                                        onClick = { reqMaterialPrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_req_mat_${prc.prcNo}")
                                    ) { Text("Mat.", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = { routePrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_set_route_${prc.prcNo}")
                                    ) { Text("Route", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = { sopSplitPrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_sop_split_${prc.prcNo}")
                                    ) { Text("SOP Split", style = MaterialTheme.typography.labelSmall) }
                                }
                                if (canWrite && prc.status == "IN_PROGRESS") {
                                    Button(
                                        onClick = {
                                            selectedQrPrcId = prc.id
                                            qrStage = prc.currentStage
                                            activeSection = "QR_LOG"
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("QR Log") }
                                    OutlinedButton(
                                        onClick = { reqMaterialPrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Mat.", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = { routePrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Route", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = { sopSplitPrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_sop_split_prog_${prc.prcNo}")
                                    ) { Text("SOP Split", style = MaterialTheme.typography.labelSmall) }
                                }
                                if (canModify && prc.status == "IN_PROGRESS") {
                                    OutlinedButton(
                                        onClick = { viewModel.savePrc(prc.copy(status = "ON_HOLD")) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Hold") }
                                    Button(
                                        onClick = {
                                            val nextCompleted = maxOf(
                                                prc.completedQty,
                                                (prc.qty - prc.rejectedQty).coerceAtLeast(0.0)
                                            )
                                            val check = ProductionValidation.validatePrcRecord(
                                                prcNo = prc.prcNo,
                                                prcDate = prc.prcDate,
                                                targetDate = prc.targetDate,
                                                soDate = prc.soDate,
                                                productName = prc.productName,
                                                qty = prc.qty,
                                                completedQty = nextCompleted,
                                                orderValue = prc.orderValue,
                                                status = "COMPLETED",
                                                existingPrcs = allPrcs,
                                                editingId = prc.id,
                                                qcRecords = allQcRecords,
                                                outsourceChallans = allOutsourceChallans
                                            )
                                            if (!check.valid) {
                                                viewModel.showMessage(check.errors.firstOrNull() ?: "Cannot complete ${prc.prcNo}.")
                                            } else if (check.warnings.isNotEmpty()) {
                                                confirmCompletePrc = prc to check.warnings
                                            } else {
                                                viewModel.savePrc(prc.copy(status = "COMPLETED", completedQty = nextCompleted))
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_complete_${prc.prcNo}")
                                    ) { Text("Complete") }
                                }
                                if (canModify && prc.status == "ON_HOLD") {
                                    Button(
                                        onClick = { viewModel.savePrc(prc.copy(status = "IN_PROGRESS")) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Resume") }
                                }
                                if (canModify && prc.status != "SHORT_CLOSED" && prc.status != "COMPLETED") {
                                    OutlinedButton(
                                        onClick = { confirmShortClosePrc = prc },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("prc_short_close_${prc.prcNo}")
                                    ) { Text("Short Close", style = MaterialTheme.typography.labelSmall) }
                                }
                                Spacer(Modifier.weight(1f))
                                AdaptiveRowActions(
                                    menuTag = "prc_actions_${prc.prcNo}",
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "label_${prc.id}",
                                                label = "Print PRC Thermal Traveler Label",
                                                shortLabel = "Label",
                                                icon = GvplIcons.QrScan,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "prc_label_${prc.prcNo}",
                                                onClick = {
                                                    thermalPrcLabels = listOf(
                                                        ThermalLabelPayload(
                                                            title = prc.productName,
                                                            code = prc.prcNo,
                                                            subtitle = "Cust: ${prc.customerName.ifBlank { "SELF" }} | Stage: ${prc.currentStage}",
                                                            heatOrBatch = "Batch: ${prc.batchNo.ifBlank { "-" }} | Heat: ${prc.heatNo.ifBlank { "-" }}",
                                                            qtyOrSpec = "Qty: ${ErpFormatters.qty(prc.qty)} | Done: ${ErpFormatters.qty(prc.completedQty)}",
                                                            dateText = prc.prcDate,
                                                            footerNote = "GVPL PRC SHOP-FLOOR TRAVELER"
                                                        )
                                                    )
                                                }
                                            )
                                        )
                                        add(
                                            ErpRowAction(
                                                id = "print_${prc.id}",
                                                label = "Print PRC Sheet",
                                                shortLabel = "Print",
                                                icon = GvplIcons.PrintDoc,
                                                tone = RowActionTone.INFO,
                                                iconOnlyInline = true,
                                                testTag = "prc_print_${prc.prcNo}",
                                                onClick = {
                                                    val html = PrintAndExportService.buildPrcSheetHtml(company, prc)
                                                    PrintAndExportService.printHtmlDocument(context, "PRC_${prc.prcNo}", html)
                                                }
                                            )
                                        )
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${prc.id}",
                                                    label = "Edit PRC",
                                                    shortLabel = "Edit",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.WARNING,
                                                    iconOnlyInline = true,
                                                    testTag = "prc_edit_${prc.prcNo}",
                                                    onClick = {
                                                        editingPrc = prc
                                                        showPrcDialog = true
                                                    }
                                                )
                                            )
                                            if (prc.status != "PLANNING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_${prc.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "prc_reverse_${prc.prcNo}",
                                                        onClick = { viewModel.reverseWorkflowRecord("prcs", prc.id, prc.prcNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${prc.id}",
                                                    label = "Delete PRC",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "prc_delete_${prc.prcNo}",
                                                    onClick = { viewModel.deleteRecord("prcs", prc.id, prc.prcNo) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                    item(key = "cloud_footer_prcs") {
                        CloudWindowFooterBar(
                            collectionName = "prcs",
                            meta = windowMetaMap["prcs"],
                            onLoadMore = { viewModel.loadMoreCollection("prcs") },
                            onSearchCloud = { viewModel.searchCloudHistory("prcs", it) }
                        )
                    }
                }
            }

            // ---------------- 4. PRODUCTION LOG (18+ STAGE BOARD) ----------------
            "STAGE_BOARD" -> {
                val filteredStages = remember(stageCards, searchQuery) {
                    stageCards.filter { searchQuery.isBlank() || it.stageName.contains(searchQuery, true) }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = filteredStages.chunked(2),
                        key = { pair -> pair.joinToString("|") { it.stageName } }
                    ) { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { card ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            stageFilterForQr = card.stageName
                                            qrStage = card.stageName
                                            activeSection = "QR_LOG"
                                        }
                                        .testTag("stage_card_${card.stageName}")
                                ) {
                                    Column {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    card.stageName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (card.activePrcCount > 0) {
                                                    StatusBadge("${card.activePrcCount} PRC", BadgeTone.INFO)
                                                }
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                                Column {
                                                    Text("IN", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                                    Text(card.inQty.toInt().toString(), style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = GvplRoyalBlue)
                                                }
                                                Column {
                                                    Text("OK", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                                    Text(card.okQty.toInt().toString(), style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = ForestGreen)
                                                }
                                                Column {
                                                    Text("PEND QC", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                                    Text(card.pendingQc.toInt().toString(), style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = WarmAmber)
                                                }
                                                Column {
                                                    Text("STOCK", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                                    Text(card.stock.toInt().toString(), style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                                }
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color(0xFF0284C7))
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                "Manufacturing →",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // ---------------- 5. PRODUCTION LOG (QR) WORKBENCH ----------------
            "QR_LOG" -> {
                val activePrcs = remember(allPrcs, stageFilterForQr, searchQuery) {
                    allPrcs.filter { p ->
                        p.status != "SHORT_CLOSED" &&
                            (stageFilterForQr == "ALL" || p.currentStage.equals(stageFilterForQr, ignoreCase = true)) &&
                            (searchQuery.isBlank() ||
                                p.prcNo.contains(searchQuery, true) ||
                                p.productName.contains(searchQuery, true) ||
                                p.batchNo.contains(searchQuery, true))
                    }
                }
                val selectedPrc = allPrcs.firstOrNull { it.id == selectedQrPrcId } ?: activePrcs.firstOrNull()

                val prcOptions = remember(activePrcs) {
                    activePrcs.map { p ->
                        SearchableOption(
                            value = p.id,
                            label = "${p.prcNo} — ${p.productName}",
                            sublabel = "Stage: ${p.currentStage} • ${p.customerName}",
                            badge = "${ErpFormatters.qty(p.completedQty)}/${ErpFormatters.qty(p.qty)}"
                        )
                    }
                }
                val operatorOptions = remember(employees) {
                    employees.filter { it.active }.map { SearchableOption(it.name, it.name, "${it.department} • ${it.designation}", it.empCode) }
                }
                val machineOptions = remember(configMasters, itemsList) {
                    val fromMaster = configMasters.filter { it.masterType == "MACHINE" && it.status == "ACTIVE" }
                        .map { SearchableOption(it.name, it.name, it.category.ifBlank { "Machine Master" }, it.code) }
                    val fromItems = itemsList.filter { it.itemType.equals("MACHINERY", true) || it.category.contains("Machin", true) }
                        .map { SearchableOption(it.itemName, it.itemName, it.category, it.itemCode) }
                    (fromMaster + fromItems).distinctBy { it.value.lowercase() }
                }
                val reasonOptions = remember(configMasters) {
                    configMasters.filter { it.masterType == "REJECTION_REASON" && it.status == "ACTIVE" }
                        .map { SearchableOption("${it.code} - ${it.name}", "${it.code} — ${it.name}", "", it.code) }
                }
                val shiftList = remember(configMasters) {
                    configMasters.filter { it.masterType == "SHIFT" && it.status == "ACTIVE" }.map { it.name }
                        .ifEmpty { listOf("DAY SHIFT", "NIGHT SHIFT", "GENERAL SHIFT") }
                }

                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        GvplCard(modifier = Modifier.testTag("wall_kiosk_timer_card")) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { kioskExpanded = !kioskExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Wall-Kiosk Operator Timer",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = GvplRoyalBlue
                                    )
                                    Text(
                                        if (kioskRunning) {
                                            val mins = kioskElapsedSec / 60
                                            val secs = kioskElapsedSec % 60
                                            "LIVE: ${String.format(java.util.Locale.US, "%02d:%02d", mins, secs)} • Started $kioskStartClockText"
                                        } else {
                                            "Tap to clock in operator and time active PRC stage"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (kioskRunning) ForestGreen else t.textSecondary
                                    )
                                }
                                StatusBadge(
                                    label = if (kioskRunning) "RUNNING" else if (kioskExpanded) "HIDE" else "OPEN",
                                    tone = if (kioskRunning) BadgeTone.SUCCESS else BadgeTone.INFO
                                )
                            }
                            if (kioskExpanded) {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(10.dp))
                                ErpSearchableDropdownField(
                                    label = "Kiosk Operator (Badge / Name)",
                                    selectedValue = kioskOperator,
                                    options = operatorOptions,
                                    onSelect = {
                                        kioskOperator = it
                                        if (qrOperator.isBlank()) qrOperator = it
                                    },
                                    allowCustom = true,
                                    testTag = "kiosk_operator_picker"
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ErpTextField(
                                        value = kioskSessionQty,
                                        onValueChange = { kioskSessionQty = it },
                                        label = "Session OK Qty",
                                        modifier = Modifier.weight(1f)
                                    )
                                    val mins = kioskElapsedSec / 60
                                    val secs = kioskElapsedSec % 60
                                    MetricPill(
                                        label = "Elapsed",
                                        value = String.format(java.util.Locale.US, "%02d:%02d", mins, secs),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                                            val nowMs = System.currentTimeMillis()
                                            kioskStartMillis = nowMs
                                            kioskElapsedSec = 0
                                            kioskStartClockText = fmt.format(java.util.Date(nowMs))
                                            qrStartTime = kioskStartClockText
                                            if (kioskOperator.isNotBlank()) qrOperator = kioskOperator
                                            kioskRunning = true
                                            qrErrorText = null
                                        },
                                        enabled = !kioskRunning && canWrite && selectedPrc != null,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("kiosk_start_clock_btn"),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text("Start Clock")
                                    }
                                    Button(
                                        onClick = {
                                            val prc = selectedPrc ?: return@Button
                                            val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                                            val endStr = fmt.format(java.util.Date())
                                            val startStr = kioskStartClockText.ifBlank { qrStartTime.ifBlank { endStr } }
                                            val elapsedMins = ((kioskElapsedSec + 59) / 60).coerceAtLeast(1)
                                            kioskRunning = false
                                            qrStartTime = startStr
                                            qrEndTime = endStr
                                            if (kioskOperator.isNotBlank()) qrOperator = kioskOperator

                                            val qtyParsed = kioskSessionQty.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                                            val check = ProductionValidation.validateQrStageLog(
                                                prc = prc,
                                                actionType = "ADD_LOG",
                                                stageName = qrStage.ifBlank { prc.currentStage },
                                                acceptedQty = qtyParsed,
                                                rejectedQty = 0.0,
                                                logDate = today
                                            )
                                            if (!check.valid) {
                                                qrErrorText = check.error
                                                return@Button
                                            }
                                            qrErrorText = null
                                            val encodedRemark = EnterpriseUpgradeEngine.mergeProcessLogMeta(
                                                plainRemark = "Kiosk Session (${elapsedMins}m)",
                                                meta = ProcessLogEnterpriseMeta(
                                                    startTime = startStr,
                                                    endTime = endStr,
                                                    wipHeatLot = qrWipHeatLot.trim()
                                                )
                                            ).take(390)
                                            viewModel.recordStageLogAndAdvance(
                                                prc = prc,
                                                actionType = "ADD_LOG",
                                                acceptedQty = qtyParsed,
                                                rejectedQty = 0.0,
                                                nextStage = prc.currentStage,
                                                operatorName = kioskOperator.ifBlank { qrOperator },
                                                machineName = qrMachine,
                                                remark = encodedRemark,
                                                shiftName = qrShift,
                                                stageNameOverride = qrStage.ifBlank { prc.currentStage },
                                                logDate = today
                                            )
                                            kioskElapsedSec = 0
                                            kioskStartMillis = 0L
                                        },
                                        enabled = kioskRunning && canWrite && selectedPrc != null,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("kiosk_stop_log_btn"),
                                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                    ) {
                                        Text("Stop & Log")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        FilterChipStrip(
                            options = listOf(
                                "ACCEPT" to "Accept",
                                "ADD_LOG" to "Add Log",
                                "CHALLAN_REQUEST" to "Challan Request",
                                "MOVEMENT" to "Movement"
                            ),
                            selectedKey = qrActionTab,
                            onSelect = { qrActionTab = it; qrErrorText = null },
                            testTagPrefix = "qr_action"
                        )
                    }
                    item {
                        GvplCard {
                            if (stageFilterForQr != "ALL") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusBadge("Stage Filter: $stageFilterForQr", BadgeTone.INFO)
                                    OutlinedButton(
                                        onClick = { stageFilterForQr = "ALL" },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Show All Stages") }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            ErpSearchableDropdownField(
                                label = "Select Active PRC (or tap QR button above)",
                                selectedValue = selectedPrc?.id ?: "",
                                options = prcOptions,
                                onSelect = { id ->
                                    selectedQrPrcId = id
                                    val p = allPrcs.firstOrNull { it.id == id }
                                    if (p != null) {
                                        qrStage = p.currentStage
                                        val idx = stageOptions.indexOfFirst { it.equals(p.currentStage, true) }
                                        qrNextStage = if (idx in 0 until stageOptions.lastIndex) stageOptions[idx + 1] else "Final Inspection"
                                        val openRem = ProductionValidation.computeOpenPrcRemaining(p)
                                        qrOkQty = ErpFormatters.qty(if (openRem > 0.0) openRem else 1.0)
                                    }
                                },
                                testTag = "qr_prc_picker"
                            )
                            if (selectedPrc != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "${selectedPrc.prcNo} • ${selectedPrc.productName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GvplRoyalBlue
                                )
                                KeyValueLine("Current Stage", "${selectedPrc.currentStage} • Done ${ErpFormatters.qty(selectedPrc.completedQty)}/${ErpFormatters.qty(selectedPrc.qty)}")
                                Spacer(Modifier.height(8.dp))
                                val stageSearchOptions = remember(stageOptions) {
                                    stageOptions.map { s -> SearchableOption(s, s, "Production Stage") }
                                }
                                val shiftSearchOptions = remember(shiftList) {
                                    shiftList.map { sh -> SearchableOption(sh, sh, "Plant Shift") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ErpSearchableDropdownField(
                                        label = "Stage",
                                        selectedValue = qrStage,
                                        options = stageSearchOptions,
                                        onSelect = { qrStage = it },
                                        allowCustom = true,
                                        addNewLabel = "+ Add Process Stage",
                                        onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.PRODUCTION, "PROCESS", fromSubSection = "QR_LOG") },
                                        modifier = Modifier.weight(1f),
                                        testTag = "qr_stage_picker"
                                    )
                                    if (qrActionTab == "MOVEMENT") {
                                        ErpSearchableDropdownField(
                                            label = "Next Stage",
                                            selectedValue = qrNextStage,
                                            options = stageSearchOptions,
                                            onSelect = { qrNextStage = it },
                                            allowCustom = true,
                                            addNewLabel = "+ Add Process Stage",
                                            onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.PRODUCTION, "PROCESS", fromSubSection = "QR_LOG") },
                                            modifier = Modifier.weight(1f),
                                            testTag = "qr_next_stage_picker"
                                        )
                                    } else {
                                        ErpSearchableDropdownField(
                                            label = "Shift",
                                            selectedValue = qrShift,
                                            options = shiftSearchOptions,
                                            onSelect = { qrShift = it },
                                            allowCustom = true,
                                            addNewLabel = "+ Add Shift",
                                            onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.USER_MASTER, "SHIFT", fromSubSection = "QR_LOG") },
                                            modifier = Modifier.weight(1f),
                                            testTag = "qr_shift_picker"
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ErpTextField(qrOkQty, { qrOkQty = it; qrErrorText = null }, if (qrActionTab == "CHALLAN_REQUEST") "Challan Qty *" else "OK Qty *", modifier = Modifier.weight(1f))
                                    if (qrActionTab != "CHALLAN_REQUEST") {
                                        ErpTextField(qrRejQty, { qrRejQty = it; qrErrorText = null }, "Rej Qty", modifier = Modifier.weight(1f))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                ErpSearchableDropdownField(
                                    label = "Operator",
                                    selectedValue = qrOperator,
                                    options = operatorOptions,
                                    onSelect = { qrOperator = it },
                                    allowCustom = true,
                                    addNewLabel = "+ Add Operator / Employee",
                                    onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.USER_MASTER, "USER_MASTER", fromSubSection = "QR_LOG") },
                                    testTag = "qr_operator_picker"
                                )
                                Spacer(Modifier.height(8.dp))
                                ErpSearchableDropdownField(
                                    label = "Machine",
                                    selectedValue = qrMachine,
                                    options = machineOptions,
                                    onSelect = { qrMachine = it },
                                    allowCustom = true,
                                    addNewLabel = "+ Add Machine in Item Master",
                                    onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.ITEM_MASTER, "MACHINE", fromSubSection = "QR_LOG") },
                                    testTag = "qr_machine_picker"
                                )
                                Spacer(Modifier.height(8.dp))
                                ErpSearchableDropdownField(
                                    label = "Rejection / Idle Reason",
                                    selectedValue = qrReason,
                                    options = reasonOptions,
                                    onSelect = { qrReason = it },
                                    allowCustom = true,
                                    addNewLabel = "+ Add Reason in Reason Master",
                                    onAddNew = { viewModel.navigateToMasterCreator("QR Workbench", ErpDestination.PRODUCTION, "REASON_MASTER", fromSubSection = "QR_LOG") },
                                    testTag = "qr_reason_picker"
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ErpTextField(qrStartTime, { qrStartTime = it }, "Start Time", modifier = Modifier.weight(1f))
                                    ErpTextField(qrEndTime, { qrEndTime = it }, "End Time", modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                ErpTextField(qrWipHeatLot, { qrWipHeatLot = it }, "WIP Heat / Lot No.")
                                Spacer(Modifier.height(8.dp))
                                ErpTextField(qrRemark, { qrRemark = it }, "Shop-Floor Remark")
                                if (!qrErrorText.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = t.dangerBg,
                                        border = BorderStroke(1.dp, t.dangerBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = qrErrorText!!,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = t.dangerInk,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (canWrite) {
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            val ok = if (qrOkQty.isBlank()) 0.0 else qrOkQty.toDoubleOrNull() ?: -1.0
                                            val rej = if (qrRejQty.isBlank()) 0.0 else qrRejQty.toDoubleOrNull() ?: -1.0
                                            val check = ProductionValidation.validateQrStageLog(
                                                prc = selectedPrc,
                                                actionType = qrActionTab,
                                                stageName = qrStage,
                                                nextStage = if (qrActionTab == "MOVEMENT") qrNextStage else "",
                                                acceptedQty = ok,
                                                rejectedQty = if (qrActionTab == "CHALLAN_REQUEST") 0.0 else rej,
                                                logDate = today
                                            )
                                            if (!check.valid) {
                                                qrErrorText = check.error
                                                return@Button
                                            }
                                            qrErrorText = null
                                            val encodedRemark = EnterpriseUpgradeEngine.mergeProcessLogMeta(
                                                plainRemark = qrRemark.ifBlank { if (qrActionTab == "CHALLAN_REQUEST") "Challan Request for $qrStage" else "" },
                                                meta = ProcessLogEnterpriseMeta(
                                                    startTime = qrStartTime.trim(),
                                                    endTime = qrEndTime.trim(),
                                                    wipHeatLot = qrWipHeatLot.trim()
                                                )
                                            )
                                            if (qrActionTab == "CHALLAN_REQUEST") {
                                                viewModel.recordStageLogAndAdvance(
                                                    prc = selectedPrc,
                                                    actionType = "CHALLAN_REQUEST",
                                                    acceptedQty = ok,
                                                    rejectedQty = 0.0,
                                                    nextStage = qrNextStage,
                                                    operatorName = qrOperator,
                                                    machineName = qrMachine.ifBlank { "Outsource Request" },
                                                    remark = encodedRemark,
                                                    shiftName = qrShift,
                                                    stageNameOverride = qrStage
                                                )
                                                prefillChallanPrc = selectedPrc
                                                editingChallan = null
                                                showChallanDialog = true
                                            } else {
                                                val parts = qrReason.split(" - ")
                                                val rCode = if (parts.size > 1) parts[0].trim() else ""
                                                val rText = if (parts.size > 1) parts.drop(1).joinToString(" - ").trim() else qrReason.trim()
                                                viewModel.recordStageLogAndAdvance(
                                                    prc = selectedPrc,
                                                    actionType = qrActionTab,
                                                    acceptedQty = ok,
                                                    rejectedQty = rej,
                                                    nextStage = if (qrActionTab == "MOVEMENT") qrNextStage else selectedPrc.currentStage,
                                                    operatorName = qrOperator,
                                                    machineName = qrMachine,
                                                    remark = encodedRemark,
                                                    shiftName = qrShift,
                                                    reasonCode = rCode,
                                                    reasonText = rText,
                                                    stageNameOverride = qrStage
                                                )
                                                qrRemark = ""
                                                qrReason = ""
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("qr_submit_btn"),
                                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                    ) {
                                        Text(
                                            when (qrActionTab) {
                                                "ACCEPT" -> "Accept Batch"
                                                "ADD_LOG" -> "Save Production Log"
                                                "CHALLAN_REQUEST" -> "Request & Open Outsource Challan"
                                                else -> "Record Stage Movement"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val matchingLogs = allProcessLogs.filter {
                        selectedPrc == null || it.prcId == selectedPrc.id || it.prcNo.equals(selectedPrc.prcNo, true)
                    }
                    item {
                        Text(
                            "Process Transaction History (${matchingLogs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(matchingLogs, key = { it.id }) { log ->
                        GvplCard {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${log.prcNo} • ${log.logDate}", style = MonoCodeStyle, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                AdaptiveRowActions(
                                    menuTag = "qr_log_actions_${log.id}",
                                    leadingInline = { StatusBadge(log.actionType, BadgeTone.INFO) },
                                    actions = if (canDelete) listOf(
                                        ErpRowAction(
                                            id = "delete_log_${log.id}",
                                            label = "Delete Process Log ${log.prcNo}",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            iconOnlyInline = true,
                                            testTag = "delete_log_${log.id}",
                                            onClick = { viewModel.deleteRecord("process_logs", log.id, "${log.prcNo} ${log.stageName}") }
                                        )
                                    ) else emptyList()
                                )
                            }
                            KeyValueLine("Stage", "${log.stageName}${if (log.nextStage.isNotBlank() && log.nextStage != log.stageName) " → ${log.nextStage}" else ""}")
                            KeyValueLine("OK / Rej", "${ErpFormatters.qty(log.acceptedQty)} OK / ${ErpFormatters.qty(log.rejectedQty)} Rej")
                            if (log.operatorName.isNotBlank() || log.machineName.isNotBlank()) {
                                KeyValueLine("By", listOf(log.operatorName, log.machineName, log.shiftName).filter { it.isNotBlank() }.joinToString(" • "))
                            }
                            val pMeta = remember(log.id, log.remark) { EnterpriseUpgradeEngine.parseProcessLogMeta(log.remark) }
                            val cleanNote = remember(log.id, log.remark) { EnterpriseUpgradeEngine.stripProcessLogMeta(log.remark) }
                            if (pMeta.startTime.isNotBlank() || pMeta.wipHeatLot.isNotBlank()) {
                                KeyValueLine(
                                    "Shift / Lot",
                                    listOfNotNull(
                                        if (pMeta.startTime.isNotBlank() || pMeta.endTime.isNotBlank()) "${pMeta.startTime}-${pMeta.endTime}" else null,
                                        pMeta.wipHeatLot.takeIf { it.isNotBlank() }?.let { "Lot: $it" }
                                    ).joinToString(" • "),
                                    isMono = true
                                )
                            }
                            if (log.reasonText.isNotBlank() || cleanNote.isNotBlank()) {
                                KeyValueLine("Note", listOf(log.reasonCode, log.reasonText, cleanNote).filter { it.isNotBlank() }.joinToString(" — "))
                            }
                        }
                    }
                }
            }

            // ---------------- 6. OUTSOURCE (JOB WORK CHALLANS — GST SEC 143) ----------------
            "OUTSOURCE" -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        FilterChipStrip(
                            options = listOf(
                                "PENDING" to "Pending (${outsourceChallans.count { it.status != "COMPLETED" }})",
                                "COMPLETED" to "Completed (${outsourceChallans.count { it.status == "COMPLETED" }})"
                            ),
                            selectedKey = outsourceTab,
                            onSelect = { outsourceTab = it },
                            testTagPrefix = "outsource_tab"
                        )
                    }
                    OutlinedButton(
                        onClick = { showVendorRatesDialog = true },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("open_vendor_rates_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Rate Contracts", style = MaterialTheme.typography.labelMedium)
                    }
                }
                val filtered = remember(outsourceChallans, outsourceTab, searchQuery) {
                    outsourceChallans.filter { c ->
                        (if (outsourceTab == "COMPLETED") c.status == "COMPLETED" else c.status != "COMPLETED") &&
                            (searchQuery.isBlank() ||
                                c.challanNo.contains(searchQuery, true) ||
                                c.vendorName.contains(searchQuery, true) ||
                                c.prcNo.contains(searchQuery, true) ||
                                c.productName.contains(searchQuery, true))
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No ${outsourceTab.lowercase().replaceFirstChar { it.uppercase() }} Outsource Challans",
                                subtitle = "Tap + Add Challan to issue a 2-page GST Section 143 Job Work Delivery Challan."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { vc ->
                        val scoMeta = remember(vc.id, vc.remark) { EnterpriseUpgradeEngine.parseOutsourceScoMeta(vc) }
                        val todayIso = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
                        val isOverdueSla = remember(vc, todayIso) { V2vTransferEngine.isChallanOverdue(vc, todayIso) }
                        GvplCard(modifier = Modifier.testTag("challan_card_${vc.challanNo}")) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(vc.challanNo, style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = GvplRoyalBlue)
                                    if (vc.transferType == "V2V_TRANSFER") {
                                        StatusBadge("V2V", BadgeTone.INFO)
                                    }
                                    if (isOverdueSla) {
                                        StatusBadge("SLA DUE", BadgeTone.DANGER)
                                    }
                                }
                                StatusBadge(vc.status, if (vc.status == "COMPLETED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(vc.vendorName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            KeyValueLine("PRC / Item", "${vc.prcNo} • ${vc.productName}")
                            KeyValueLine("Process / Date", "${vc.processName} • ${vc.challanDate}")
                            if (vc.sourceChallanNo.isNotBlank() || vc.nextChallanNo.isNotBlank()) {
                                val chain = buildString {
                                    if (vc.sourceChallanNo.isNotBlank()) append("From ${vc.sourceChallanNo}")
                                    if (vc.sourceChallanNo.isNotBlank() && vc.nextChallanNo.isNotBlank()) append(" -> ")
                                    if (vc.nextChallanNo.isNotBlank()) append("To ${vc.nextChallanNo}")
                                }
                                KeyValueLine("V2V Chain", chain, isMono = true)
                            }
                            KeyValueLine("SCO / DC / GRN-SC", "${scoMeta.scoNo.ifBlank { vc.challanNo }} | DC: ${scoMeta.dcNo.ifBlank { vc.challanNo }}${if (scoMeta.grnScNo.isNotBlank()) " | ${scoMeta.grnScNo}" else ""}", isMono = true)
                            KeyValueLine("Qty (OK/Rej/Pend)", "Sent ${vc.challanQty.toInt()} | ${vc.okQty.toInt()} OK / ${vc.rejQty.toInt()} Rej / ${vc.pendingQty.toInt()} Pend")
                            KeyValueLine("Approx Value", "₹${ErpFormatters.qty(vc.materialValue)} • HSN ${vc.hsnCode.ifBlank { "73261990" }} • SAC ${scoMeta.sacCode}")
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canWrite && vc.status != "COMPLETED") {
                                    Button(
                                        onClick = { receiveChallan = vc },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Inward")
                                    }
                                    OutlinedButton(
                                        onClick = { grnScChallan = vc },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("grn_sc_btn_${vc.challanNo}"),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("GRN-SC", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                if (canWrite) {
                                    OutlinedButton(
                                        onClick = { viewModel.generateJobWorkBillFromChallan(vc) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("jw_bill_${vc.challanNo}"),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Job-Work Bill", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { EnterprisePrintDossiers.printReturnableSubcontractDc(context, vc, company) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("print_dc_${vc.challanNo}"),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("DC", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.weight(1f))
                                AdaptiveRowActions(
                                    menuTag = "challan_actions_${vc.challanNo}",
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "print_${vc.id}",
                                                label = "Print 2-Page GST Sec 143 Challan",
                                                shortLabel = "Print",
                                                icon = GvplIcons.PrintDoc,
                                                tone = RowActionTone.INFO,
                                                iconOnlyInline = true,
                                                testTag = "print_challan_${vc.challanNo}",
                                                onClick = {
                                                    val vendorParty = parties.firstOrNull { it.companyName.equals(vc.vendorName, true) }
                                                    val itemMatch = itemsList.firstOrNull { it.itemName.equals(vc.productName, true) }
                                                    val html = PrintAndExportService.buildOutsourceChallanHtml(company, vc, vendorParty, itemMatch)
                                                    PrintAndExportService.printHtmlDocument(context, "Challan_${vc.challanNo}", html)
                                                }
                                            )
                                        )
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${vc.id}",
                                                    label = "Edit Challan",
                                                    shortLabel = "Edit",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.WARNING,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_challan_${vc.challanNo}",
                                                    onClick = {
                                                        editingChallan = vc
                                                        prefillChallanPrc = null
                                                        showChallanDialog = true
                                                    }
                                                )
                                            )
                                            if (vc.status == "COMPLETED") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_${vc.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "reverse_challan_${vc.challanNo}",
                                                        onClick = { viewModel.reverseWorkflowRecord("outsource_challans", vc.id, vc.challanNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${vc.id}",
                                                    label = "Delete Challan",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_challan_${vc.challanNo}",
                                                    onClick = { viewModel.deleteRecord("outsource_challans", vc.id, vc.challanNo) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                    item(key = "cloud_footer_outsource_challans") {
                        CloudWindowFooterBar(
                            collectionName = "outsource_challans",
                            meta = windowMetaMap["outsource_challans"],
                            onLoadMore = { viewModel.loadMoreCollection("outsource_challans") },
                            onSearchCloud = { viewModel.searchCloudHistory("outsource_challans", it) }
                        )
                    }
                }
            }

            // ---------------- 7. PROCESS MASTER ----------------
            "PROCESS" -> {
                val filtered = remember(processRecords, searchQuery) {
                    processRecords.filter {
                        searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.code.contains(searchQuery, true)
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Processes Configured",
                                subtitle = if (showSampleLoaders) "Tap GVPL Defaults to load all 18 GVPL manufacturing stages or + Add Process." else "Tap + Add Process to configure manufacturing stages."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { proc ->
                        GvplCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${proc.code} — ${proc.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Type: ${proc.category.ifBlank { "Other" }} • Line Inspection: ${if (proc.flagA) "Yes" else "No"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textSecondary
                                    )
                                    if (proc.subtitle.isNotBlank()) {
                                        Text(proc.subtitle, style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                                    }
                                }
                                AdaptiveRowActions(
                                    menuTag = "process_actions_${proc.id}",
                                    actions = buildList {
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_proc_${proc.id}",
                                                    label = "Edit Process",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.WARNING,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_proc_${proc.id}",
                                                    onClick = {
                                                        editingProcess = proc
                                                        showProcessDialog = true
                                                    }
                                                )
                                            )
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_proc_${proc.id}",
                                                    label = "Delete Process",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_proc_${proc.id}",
                                                    onClick = { viewModel.deleteRecord("config_masters", proc.id, proc.name) }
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

            // ---------------- 8. REASON MASTER (4 TABS) ----------------
            "REASON_MASTER" -> {
                Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    FilterChipStrip(
                        options = listOf(
                            "REJECTION_REASON" to "Rejection (${configMasters.count { it.masterType == "REJECTION_REASON" }})",
                            "IDLE_REASON" to "Idle (${configMasters.count { it.masterType == "IDLE_REASON" }})",
                            "REWORK_REASON" to "Rework (${configMasters.count { it.masterType == "REWORK_REASON" }})",
                            "NON_FEASIBILITY_REASON" to "Non Feasibility (${configMasters.count { it.masterType == "NON_FEASIBILITY_REASON" }})"
                        ),
                        selectedKey = reasonTab,
                        onSelect = { reasonTab = it },
                        testTagPrefix = "reason_tab"
                    )
                }
                val filtered = remember(configMasters, reasonTab, searchQuery) {
                    configMasters
                        .filter { it.masterType == reasonTab }
                        .filter { searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.code.contains(searchQuery, true) }
                        .sortedBy { it.code }
                }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Reasons Found",
                                subtitle = if (showSampleLoaders) "Tap GVPL Defaults to load all standard GVPL rejection, idle, rework & non-feasibility reasons." else "Tap + Add Reason to add standard rejection, idle, rework & non-feasibility reasons."
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { rsn ->
                        GvplCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(rsn.code, style = MonoCodeStyle, color = GvplRoyalBlue, fontWeight = FontWeight.Bold)
                                    Text(rsn.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                }
                                AdaptiveRowActions(
                                    menuTag = "reason_actions_${rsn.id}",
                                    actions = buildList {
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_rsn_${rsn.id}",
                                                    label = "Edit Reason",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.WARNING,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_rsn_${rsn.id}",
                                                    onClick = {
                                                        editingReason = rsn
                                                        showReasonDialog = true
                                                    }
                                                )
                                            )
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_rsn_${rsn.id}",
                                                    label = "Delete Reason",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_rsn_${rsn.id}",
                                                    onClick = { viewModel.deleteRecord("config_masters", rsn.id, rsn.name) }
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

            // ---------------- 9. PATTERNS, FORGING DIES & TOOL ROOM INSERTS ----------------
            "TOOLING_DIES" -> {
                ProductionToolingAndDiesSection(
                    assets = toolingAssets,
                    parties = parties,
                    employees = employees,
                    configMasters = configMasters,
                    prcs = allPrcs,
                    searchQuery = searchQuery,
                    canWrite = canWrite,
                    canModify = canModify,
                    canDelete = canDelete,
                    externalAddRequestCounter = toolingAddTrigger,
                    onSaveAsset = { viewModel.saveToolingAsset(it) },
                    onIncrementShots = { asset, delta -> viewModel.incrementToolingShots(asset, delta) },
                    onDeleteAsset = { viewModel.deleteToolingAsset(it) }
                )
            }

            // ---------------- 10. MACHINE & STAGE PRODUCTION PLANNING SCHEDULE ----------------
            "PROD_SCHEDULE" -> {
                ProductionScheduleSection(
                    prcs = allPrcs,
                    processLogs = allProcessLogs,
                    machineDowntime = allMachineDowntime,
                    stageOptions = stageOptions,
                    searchQuery = searchQuery,
                    canWrite = canWrite,
                    canModify = canModify,
                    onUpdatePrc = { viewModel.savePrc(it) }
                )
            }
        }
    }

    // ---------------- DIALOGS ----------------
    if (showPrcDialog) {
        PrcEditorDialog(
            initial = editingPrc,
            nextPrcNo = ProductionCatalog.nextPrcNumber(allPrcs, fy),
            today = today,
            itemsList = itemsList,
            parties = parties,
            stageOptions = stageOptions,
            existingPrcs = allPrcs,
            configMasters = configMasters,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showPrcDialog = false
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = activeSection)
            },
            onDismiss = { showPrcDialog = false },
            onSave = { prc ->
                viewModel.savePrc(prc)
                showPrcDialog = false
            }
        )
    }

    sopSplitPrc?.let { activePrc ->
        EnterpriseSopDeskSplitDialog(
            prc = activePrc,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            storeTxns = allStoreTxns,
            processLogs = allProcessLogs,
            outsourceChallans = allOutsourceChallans,
            qcRecords = allQcRecords,
            employees = employees,
            parties = parties,
            configMasters = configMasters,
            stageOptions = stageOptions,
            fy = fy,
            today = today,
            canWrite = canWrite,
            onDismiss = { sopSplitPrc = null },
            onAcceptSubmit = { stageName, actionType, okQty, rejQty, op, mc, sh, remarkEncoded ->
                viewModel.recordStageLogAndAdvance(
                    prc = activePrc,
                    actionType = actionType,
                    acceptedQty = okQty,
                    rejectedQty = rejQty,
                    nextStage = activePrc.currentStage,
                    operatorName = op,
                    machineName = mc,
                    remark = remarkEncoded,
                    shiftName = sh,
                    stageNameOverride = stageName,
                    logDate = today
                )
            },
            onChallanSubmit = { challan -> viewModel.saveOutsourceChallan(challan) },
            onJumpToMivIssue = { prc, itemName, qty ->
                sopSplitPrc = null
                viewModel.navigateToStoreIssue(prc, itemName, qty)
            },
            onToggleMaterialPicked = { updatedLines ->
                viewModel.savePrcRequiredMaterials(activePrc, updatedLines)
            }
        )
    }

    if (showChallanDialog) {
        OutsourceChallanEditorDialog(
            initial = editingChallan,
            prefillPrc = prefillChallanPrc,
            nextChallanNo = ProductionCatalog.nextOutsourceChallanNumber(allOutsourceChallans, fy),
            today = today,
            parties = parties,
            prcs = allPrcs,
            itemsList = itemsList,
            configMasters = configMasters,
            stageOptions = stageOptions,
            existingChallans = allOutsourceChallans,
            vendorRates = vendorRates,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showChallanDialog = false
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = activeSection)
            },
            onDismiss = { showChallanDialog = false },
            onSave = { vc ->
                viewModel.saveOutsourceChallan(vc)
                showChallanDialog = false
            }
        )
    }

    receiveChallan?.let { vc ->
        ReceiveJobworkDialog(
            challan = vc,
            today = today,
            stageOptions = stageOptions,
            parties = parties,
            onNavigateToCreator = { label, dest, sub ->
                receiveChallan = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = activeSection)
            },
            onDismiss = { receiveChallan = null },
            onConfirm = { inwDate, ok, rej, wp, nextProc, wtBefore, scrap, lost, wtAfter, rem ->
                viewModel.receiveOutsourceJobwork(
                    vc = vc,
                    addOkQty = ok,
                    addRejQty = rej,
                    addWpReturnQty = wp,
                    nextProcess = nextProc,
                    netWeightBefore = wtBefore,
                    scrapWeight = scrap,
                    processLost = lost,
                    netWeightAfter = wtAfter,
                    remark = rem,
                    inwardDate = inwDate
                )
                receiveChallan = null
            },
            onConfirmV2v = { trDate, ok, rej, wp, toVendor, nextProc, expRet, nextRate, wtBefore, scrap, lost, wtAfter, rem ->
                viewModel.transferOutsourceJobworkV2v(
                    vc = vc,
                    transferQty = ok,
                    rejQty = rej,
                    wpReturnQty = wp,
                    toVendorName = toVendor,
                    nextProcess = nextProc,
                    expectedReturnDate = expRet,
                    nextRate = nextRate,
                    netWeightBefore = wtBefore,
                    scrapWeight = scrap,
                    processLost = lost,
                    netWeightAfter = wtAfter,
                    remark = rem,
                    transferDate = trDate
                )
                receiveChallan = null
            }
        )
    }

    grnScChallan?.let { vc ->
        GrnScOffsetDialog(
            challan = vc,
            existingStoreTxns = allStoreTxns,
            fy = fy,
            today = today,
            onDismiss = { grnScChallan = null },
            onConfirm = { grnScNo, dcNo, lotHeatNo, inwDate, procQty, unprocQty, scrapQty, cutQty, holdQuar, rem, stdQty ->
                viewModel.completeGrnScOffset(
                    challan = vc,
                    grnScNo = grnScNo,
                    dcNo = dcNo,
                    lotHeatNo = lotHeatNo,
                    inwardDate = inwDate,
                    processedQty = procQty,
                    unprocessedQty = unprocQty,
                    declaredScrapQty = scrapQty,
                    cutSampleQty = cutQty,
                    holdInQuarantine = holdQuar,
                    remark = rem,
                    unprocessedStdQty = stdQty
                )
                grnScChallan = null
            }
        )
    }

    if (showProcessDialog) {
        val nextCode = "PRC-${String.format(java.util.Locale.US, "%02d", processRecords.size + 1)}"
        ProcessMasterDialog(
            initial = editingProcess,
            nextCode = nextCode,
            existingMasters = configMasters,
            onDismiss = { showProcessDialog = false },
            onSave = { rec ->
                viewModel.saveConfigMaster(rec)
                showProcessDialog = false
            }
        )
    }

    if (showReasonDialog) {
        val prefix = when (reasonTab) {
            "REJECTION_REASON" -> "RJ"
            "IDLE_REASON" -> "ID"
            "REWORK_REASON" -> "RW"
            else -> "NF"
        }
        val count = configMasters.count { it.masterType == reasonTab }
        ReasonMasterDialog(
            initial = editingReason,
            defaultType = reasonTab,
            nextCode = "$prefix - ${String.format(java.util.Locale.US, "%03d", count + 1)}",
            existingMasters = configMasters,
            onDismiss = { showReasonDialog = false },
            onSave = { rec ->
                viewModel.saveConfigMaster(rec)
                showReasonDialog = false
            }
        )
    }

    thermalPrcLabels?.let { labels ->
        ThermalLabelQuickDialog(
            labels = labels,
            defaultSize = ThermalLabelSize.TAG_50X25,
            onDismiss = { thermalPrcLabels = null }
        )
    }

    if (showVendorRatesDialog) {
        VendorRateContractsDialog(
            viewModel = viewModel,
            onDismiss = { showVendorRatesDialog = false }
        )
    }

    reqMaterialPrc?.let { target ->
        PrcRequiredMaterialDialog(
            prc = target,
            items = itemsList,
            bomDefinitions = bomDefinitions,
            stageOptions = stageOptions,
            onDismiss = { reqMaterialPrc = null },
            onSave = { lines ->
                viewModel.savePrcRequiredMaterials(target, lines)
                reqMaterialPrc = null
            }
        )
    }

    routePrc?.let { target ->
        PrcSetProcessesDialog(
            prc = target,
            items = itemsList,
            bomDefinitions = bomDefinitions,
            configMasters = configMasters,
            stageOptions = stageOptions,
            onDismiss = { routePrc = null },
            onSave = { steps ->
                viewModel.savePrcProcessRoute(target, steps)
                routePrc = null
            }
        )
    }

    startGatePrc?.let { target ->
        PrcStartGateDialog(
            prc = target,
            items = itemsList,
            bomDefinitions = bomDefinitions,
            configMasters = configMasters,
            isAdmin = prodRbac.isAdmin,
            onOpenMaterials = {
                startGatePrc = null
                reqMaterialPrc = target
            },
            onOpenRoute = {
                startGatePrc = null
                routePrc = target
            },
            onDismiss = { startGatePrc = null },
            onConfirmStart = { materials, steps, overrideReason ->
                viewModel.startPrcWithGate(target, materials, steps, overrideReason)
                startGatePrc = null
            }
        )
    }

    mrpBreakdownRow?.let { row ->
        val totalSupply = row.availableStock + row.wipStock + row.prGenerated + row.pendingPo
        AlertDialog(
            onDismissRequest = { mrpBreakdownRow = null },
            title = {
                Column {
                    Text("MRP Demand Breakdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(row.itemName, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricPill("Direct SO", ErpFormatters.qty(row.directDemand), modifier = Modifier.weight(1f))
                        MetricPill("BOM Expl.", ErpFormatters.qty(row.bomDemand), modifier = Modifier.weight(1f))
                        MetricPill("Total Dem.", ErpFormatters.qty(row.demand), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricPill("Supply", ErpFormatters.qty(totalSupply), modifier = Modifier.weight(1f))
                        MetricPill(
                            "Net Balance",
                            if (row.netBalance < -0.001) "-${ErpFormatters.qty(-row.netBalance)} ${row.uom}"
                            else "+${ErpFormatters.qty(row.netBalance.coerceAtLeast(0.0))} ${row.uom}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider()
                    if (row.demandBreakdown.isEmpty()) {
                        Text(
                            "No open Sales Order or exploded BOM demand lines contribute to this item right now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(
                                items = row.demandBreakdown,
                                key = { "${it.sourceType}::${it.refDoc}::${it.label}" }
                            ) { entry ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.rowStripe,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                entry.refDoc.ifBlank { entry.sourceType },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                entry.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "${ErpFormatters.qty(entry.qty)} ${row.uom}",
                                            style = MonoCodeStyle,
                                            fontWeight = FontWeight.Bold,
                                            color = if (entry.sourceType.contains("BOM", true)) WarmAmber else GvplRoyalBlue
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { mrpBreakdownRow = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    confirmCompletePrc?.let { (target, warnings) ->
        AlertDialog(
            onDismissRequest = { confirmCompletePrc = null },
            title = { Text("Complete ${target.prcNo} Anyway?") },
            text = {
                Text(warnings.joinToString("\n\n"))
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nextCompleted = maxOf(
                            target.completedQty,
                            (target.qty - target.rejectedQty).coerceAtLeast(0.0)
                        )
                        viewModel.savePrc(target.copy(status = "COMPLETED", completedQty = nextCompleted))
                        confirmCompletePrc = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) { Text("Mark Completed") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCompletePrc = null }) { Text("Cancel") }
            }
        )
    }

    confirmShortClosePrc?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmShortClosePrc = null },
            title = { Text("Short Close PRC?") },
            text = {
                Text("Are you sure you want to short close ${target.prcNo} (${target.productName})?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.savePrc(target.copy(status = "SHORT_CLOSED"))
                        confirmShortClosePrc = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MutedCrimson)
                ) { Text("Yes, Short Close") }
            },
            dismissButton = {
                TextButton(onClick = { confirmShortClosePrc = null }) { Text("No, Cancel") }
            }
        )
    }

    if (showBulkMrpDialog) {
        val chosenRows = mrpRows.filter { it.itemName in selectedMrpItems }
        BulkMrpPurchaseDialog(
            selectedRows = chosenRows,
            parties = parties,
            onDismiss = { showBulkMrpDialog = false },
            onCreateBulk = { mode, supplierName ->
                viewModel.createBulkPurchaseFromMrp(mode, chosenRows, supplierName) {
                    selectedMrpItems = emptySet()
                    showBulkMrpDialog = false
                }
            }
        )
    }

    mrpHistoryItemName?.let { itemName ->
        PrHistoryIntelligenceDialog(
            itemName = itemName,
            purchaseDocs = allPurchaseDocs,
            storeTxns = allStoreTxns,
            onDismiss = { mrpHistoryItemName = null }
        )
    }
}
