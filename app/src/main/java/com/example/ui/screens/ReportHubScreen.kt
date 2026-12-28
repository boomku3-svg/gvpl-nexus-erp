package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.data.EnterpriseEngines
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.FinancialYearHelper
import com.example.data.GvplMaintenanceCatalog
import com.example.data.GvplReportEngine
import com.example.data.GvplUserCatalog
import com.example.data.Phase3Engines
import com.example.data.ProductionCatalog
import com.example.data.ReportDataset
import com.example.data.ReportFilterState
import com.example.data.SerialSf7AndTraceEngine
import com.example.services.EnterprisePrintDossiers
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class ReportDetailField(
    val label: String,
    val value: String,
    val isBadge: Boolean = false
)

private data class ReportDetailSheetState(
    val title: String,
    val subtitle: String,
    val fields: List<ReportDetailField>
)

private val REPORT_DATE_PRESETS = listOf(
    "THIS_FY" to "This FY",
    "THIS_MONTH" to "This Month",
    "LAST_MONTH" to "Last Month",
    "LAST_30D" to "Last 30D",
    "CLEAR" to "Clear"
)

private fun resolveReportDatePreset(presetKey: String, fy: String): Pair<String, String> {
    val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    if (presetKey == "CLEAR") return "" to ""
    if (presetKey == "THIS_FY") {
        val bounds = FinancialYearHelper.getFyDateBounds(fy)
        return "01-04-${bounds.startYear}" to "31-03-${bounds.endYear}"
    }
    if (presetKey == "THIS_MONTH") {
        val start = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
        val end = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        return fmt.format(start.time) to fmt.format(end.time)
    }
    if (presetKey == "LAST_MONTH") {
        val start = Calendar.getInstance().apply {
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val end = Calendar.getInstance().apply {
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        return fmt.format(start.time) to fmt.format(end.time)
    }
    // LAST_30D
    val end = Calendar.getInstance()
    val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -29) }
    return fmt.format(start.time) to fmt.format(end.time)
}

private fun statusOptionsForReport(reportKey: String): List<SearchableOption> {
    val statuses = when (reportKey) {
        "rpt:purchase:enquiry_register" -> listOf("PENDING", "QUOTED", "APPROVED", "CLOSED")
        "rpt:purchase:purchase_order_monitoring" -> listOf("OPEN", "PARTIAL_GRN", "COMPLETED", "CLOSED")
        "rpt:production:prc_register" -> listOf("IN_PROGRESS", "COMPLETED", "HOLD", "CLOSED")
        "rpt:production:outsource_register" -> listOf("OPEN", "PARTIAL", "COMPLETED")
        "rpt:maintenance:maintenance_log_book" -> listOf("SCHEDULED", "IN_PROGRESS", "COMPLETED", "OVERDUE")
        "rpt:maintenance:breakdown_maintenance_register" -> listOf("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED")
        "rpt:sales:order_monitoring" -> listOf("OPEN", "PARTIAL", "DISPATCHED", "COMPLETED")
        "rpt:sales:quotation_pipeline" -> listOf("PENDING", "SUBMITTED", "WON", "LOST", "CLOSED")
        "rpt:sales:dispatch_pod_register" -> listOf("PENDING", "IN_TRANSIT", "DELIVERED", "POD_VERIFIED", "DISPUTED")
        "rpt:accounts:gst_aging_register" -> listOf("UNPAID", "PARTIAL", "PAID", "OVERDUE")
        "rpt:npd:feasibility_pipeline" -> listOf("PENDING", "ACCEPTED", "REJECTED", "FEASIBLE", "NOT_FEASIBLE")
        else -> emptyList()
    }
    return listOf(SearchableOption("", "All Statuses")) + statuses.map { SearchableOption(it, it.replace("_", " ")) }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ReportHubScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val prcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val processLogs by viewModel.allProcessLogs.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val qcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val dispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val salesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val machineDowntimes by viewModel.allMachineDowntime.collectAsStateWithLifecycle()
    val financeVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val allValveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val qaComplianceRecords by viewModel.qaComplianceRecords.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val ibrLogs by viewModel.ibrLogs.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()

    val accessibleModules = remember(session) {
        GvplUserCatalog.REPORT_PERMISSION_MODULES.mapNotNull { mod ->
            val allowed = mod.reports.filter { r ->
                session.isAdmin || GvplUserCatalog.hasPermission(session.member, session.isAdmin, r.key, 'R')
            }
            if (allowed.isEmpty()) null else mod.copy(reports = allowed)
        }
    }

    val allAllowedKeys = remember(accessibleModules) {
        accessibleModules.flatMap { m -> m.reports.map { it.key } }
    }

    var hubMode by remember { mutableStateOf("REGISTERS") } // REGISTERS | COSTING | TRACE360
    var traceQuery by remember { mutableStateOf("") }
    var traceUnitFilter by remember { mutableStateOf("ALL") }
    var traceItemFilter by remember { mutableStateOf("") }
    var traceSerialFilter by remember { mutableStateOf("") }
    val traceDossier = remember(
        traceQuery, salesDocs, purchaseDocs, storeTxns, prcs, processLogs,
        outsourceChallans, qcRecords, qaComplianceRecords, allValveSerials,
        dispatches, financeVouchers, ibrMtcs, ibrLogs
    ) {
        SerialSf7AndTraceEngine.build360TraceabilityDossier(
            rawQuery = traceQuery,
            salesDocs = salesDocs,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns,
            prcOrders = prcs,
            processLogs = processLogs,
            outsourceChallans = outsourceChallans,
            qcRecords = qcRecords,
            qaComplianceRecords = qaComplianceRecords,
            valveSerials = allValveSerials,
            dispatchRecords = dispatches,
            financeVouchers = financeVouchers,
            ibrMtcs = ibrMtcs,
            ibrLogs = ibrLogs
        )
    }
    var selectedReportKey by remember {
        mutableStateOf(allAllowedKeys.firstOrNull() ?: "rpt:purchase:enquiry_register")
    }
    var hubSearch by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(ReportFilterState()) }
    var showFilters by remember { mutableStateOf(false) }

    // PRC Job Costing filters
    var costingDateFrom by remember { mutableStateOf("") }
    var costingDateTo by remember { mutableStateOf("") }
    var costingStatus by remember { mutableStateOf("") }
    var costingScopeByFy by remember { mutableStateOf(true) }
    var showCostingFilters by remember { mutableStateOf(false) }

    // Pagination state for Registers table
    var pageSize by remember { mutableIntStateOf(50) }
    var currentPage by remember { mutableIntStateOf(1) }

    // Row Detail Bottom Sheet
    var detailSheet by remember { mutableStateOf<ReportDetailSheetState?>(null) }

    val prcCostRows = remember(
        prcs, items, storeTxns, outsourceChallans, processLogs, salesDocs,
        configMasters, purchaseDocs, costingDateFrom, costingDateTo,
        costingStatus, selectedFy, costingScopeByFy, hubSearch
    ) {
        EnterpriseEngines.computePrcJobCosting(
            prcs = prcs,
            items = items,
            storeTxns = storeTxns,
            outsourceChallans = outsourceChallans,
            processLogs = processLogs,
            salesDocs = salesDocs,
            configMasters = configMasters,
            purchaseDocs = purchaseDocs,
            dateFrom = costingDateFrom,
            dateTo = costingDateTo,
            statusFilter = costingStatus,
            selectedFy = selectedFy,
            scopeByFy = costingScopeByFy
        ).filter {
            hubSearch.isBlank() ||
                it.prcNo.contains(hubSearch, true) ||
                it.productName.contains(hubSearch, true) ||
                it.customerName.contains(hubSearch, true) ||
                it.costBasis.contains(hubSearch, true)
        }
    }

    val expandedModules = remember {
        mutableStateMapOf(
            "purchase" to true,
            "store" to true,
            "production" to false,
            "quality" to false,
            "maintenance" to false,
            "sales" to true,
            "accounts" to true,
            "npd" to true
        )
    }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        if (sub.startsWith("rpt:") && sub in allAllowedKeys) {
            hubMode = "REGISTERS"
            selectedReportKey = sub
            val parent = accessibleModules.firstOrNull { m -> m.reports.any { it.key == sub } }
            if (parent != null) expandedModules[parent.id] = true
        }
    }

    LaunchedEffect(allAllowedKeys) {
        if (allAllowedKeys.isNotEmpty() && selectedReportKey !in allAllowedKeys) {
            selectedReportKey = allAllowedKeys.first()
        }
    }

    val caps = remember(selectedReportKey) { GvplReportEngine.filterCapabilities(selectedReportKey) }

    // Auto-reset incompatible filters when switching reports so hidden filter values never suppress rows
    LaunchedEffect(selectedReportKey) {
        val nextCaps = GvplReportEngine.filterCapabilities(selectedReportKey)
        filters = ReportFilterState(
            search = filters.search,
            itemName = "",
            partyName = "",
            machineName = "",
            operatorName = "",
            processName = "",
            reasonName = "",
            dateFrom = if (nextCaps.dateRange) filters.dateFrom else "",
            dateTo = if (nextCaps.dateRange) filters.dateTo else "",
            statusFilter = "",
            scopeByFy = if (nextCaps.scopeByFy) filters.scopeByFy else true,
            bomMode = "ACTUAL_BOM",
            ratingScope = "PURCHASE"
        )
        currentPage = 1
    }

    LaunchedEffect(filters, selectedReportKey, pageSize) {
        currentPage = 1
    }

    var result by remember {
        mutableStateOf(
            GvplReportEngine.generate(
                reportKey = selectedReportKey,
                ds = ReportDataset(
                    companyInfo = company,
                    items = items,
                    parties = parties,
                    purchaseDocs = purchaseDocs,
                    storeTxns = storeTxns,
                    prcs = prcs,
                    processLogs = processLogs,
                    outsourceChallans = outsourceChallans,
                    qcRecords = qcRecords,
                    dispatches = dispatches,
                    salesDocs = salesDocs,
                    machineDowntimes = machineDowntimes,
                    configMasters = configMasters,
                    financeVouchers = financeVouchers,
                    selectedFy = selectedFy,
                    bomDefinitions = bomDefinitions
                ),
                filters = filters
            )
        )
    }

    LaunchedEffect(
        selectedReportKey, company, items, bomDefinitions, parties, purchaseDocs, storeTxns, prcs,
        processLogs, outsourceChallans, qcRecords, dispatches, salesDocs,
        machineDowntimes, financeVouchers, configMasters, selectedFy, filters
    ) {
        val dataset = ReportDataset(
            companyInfo = company,
            items = items,
            parties = parties,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns,
            prcs = prcs,
            processLogs = processLogs,
            outsourceChallans = outsourceChallans,
            qcRecords = qcRecords,
            dispatches = dispatches,
            salesDocs = salesDocs,
            machineDowntimes = machineDowntimes,
            configMasters = configMasters,
            financeVouchers = financeVouchers,
            selectedFy = selectedFy,
            bomDefinitions = bomDefinitions
        )
        val startedAt = System.currentTimeMillis()
        val computed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            GvplReportEngine.generate(
                reportKey = selectedReportKey,
                ds = dataset,
                filters = filters
            )
        }
        com.example.data.AppObservability.tracker.recordOperation(
            operation = "report:${selectedReportKey.substringAfterLast(':')}",
            durationMs = System.currentTimeMillis() - startedAt,
            ok = true
        )
        result = computed
    }

    val totalRows = result.rows.size
    val totalPages = max(1, ceil(totalRows.toDouble() / pageSize.toDouble()).toInt())
    val safePage = currentPage.coerceIn(1, totalPages)
    val startIdx = (safePage - 1) * pageSize
    val endIdx = min(totalRows, startIdx + pageSize)
    val pagedRows = remember(result.rows, startIdx, endIdx) {
        if (startIdx < endIdx) result.rows.subList(startIdx, endIdx) else emptyList()
    }

    LaunchedEffect(selectedReportKey, hubSearch, result.title, result.rows.size) {
        val previewRows = result.rows.take(12).joinToString("\n") { row ->
            row.cells.values.joinToString(" | ")
        }
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.REPORTS,
            subTab = result.title,
            searchQuery = hubSearch,
            extraSummary = buildString {
                appendLine("Selected Report: ${result.title} (${result.rows.size} rows)")
                appendLine("Columns: ${result.columns.joinToString(" | ") { it.label }}")
                if (previewRows.isNotBlank()) {
                    appendLine("Top Rows:\n$previewRows")
                }
            }.trim()
        )
    }

    val itemOptions = remember(items, selectedReportKey) {
        val isBom = selectedReportKey == "rpt:store:bill_of_material"
        val list = if (isBom) {
            items.filter { it.itemType in listOf("FINISH_GOODS", "SEMI_FINISH", "PRODUCT_GROUP") }
        } else {
            items.filter { it.itemType != "PRODUCT_GROUP" }
        }
        buildList {
            add(SearchableOption("", if (isBom) "Default Valve BOM" else "All Items"))
            list.distinctBy { it.itemName.trim().lowercase() }.forEach { it ->
                add(SearchableOption(it.itemName, it.itemName, "${it.itemCode} • ${it.materialGrade}", it.itemType.replace("_", " ")))
            }
        }
    }

    val partyOptions = remember(parties, purchaseDocs, outsourceChallans, salesDocs, financeVouchers, caps.partyLabel) {
        val names = linkedSetOf<String>()
        parties.forEach { if (it.companyName.isNotBlank()) names.add(it.companyName.trim()) }
        purchaseDocs.forEach { if (it.partyName.isNotBlank()) names.add(it.partyName.trim()) }
        outsourceChallans.forEach { if (it.vendorName.isNotBlank()) names.add(it.vendorName.trim()) }
        salesDocs.forEach { if (it.customerName.isNotBlank()) names.add(it.customerName.trim()) }
        financeVouchers.forEach { if (it.partyName.isNotBlank()) names.add(it.partyName.trim()) }
        buildList {
            add(SearchableOption("", "All ${caps.partyLabel}s"))
            names.sorted().forEach { n ->
                val pType = parties.firstOrNull { it.companyName.equals(n, true) }?.partyType ?: "PARTY"
                add(SearchableOption(n, n, badge = pType))
            }
        }
    }

    val machineOptions = remember(configMasters, processLogs, machineDowntimes) {
        val set = linkedSetOf<String>()
        configMasters.filter { it.masterType == "MACHINE" }.forEach { if (it.name.isNotBlank()) set.add(it.name.trim()) }
        processLogs.forEach { if (it.machineName.isNotBlank()) set.add(it.machineName.trim()) }
        machineDowntimes.forEach { if (it.machineName.isNotBlank()) set.add(it.machineName.trim()) }
        listOf(SearchableOption("", "All Machines")) + set.sorted().map { SearchableOption(it, it) }
    }

    val operatorOptions = remember(processLogs) {
        val set = processLogs.mapNotNull { it.operatorName.trim().takeIf { n -> n.isNotBlank() } }.distinct().sorted()
        listOf(SearchableOption("", "All Operators")) + set.map { SearchableOption(it, it) }
    }

    val processOptions = remember(configMasters) {
        val set = linkedSetOf<String>().apply {
            addAll(ProductionCatalog.STAGE_ORDER)
            configMasters.filter { it.masterType == "PROCESS_STAGE" }.forEach { if (it.name.isNotBlank()) add(it.name.trim()) }
        }
        listOf(SearchableOption("", "All Stages / Processes")) + set.map { SearchableOption(it, it) }
    }

    val reasonOptions = remember(configMasters) {
        val set = linkedSetOf<String>().apply {
            addAll(ProductionCatalog.defaultReasons().map { it.second.name })
            addAll(GvplMaintenanceCatalog.DEFAULT_IDLE_REASONS)
            configMasters.filter { it.masterType in listOf("REJECTION_REASON", "IDLE_REASON") }
                .forEach { if (it.name.isNotBlank()) add(it.name.trim()) }
        }
        listOf(SearchableOption("", "All Reasons")) + set.sorted().map { SearchableOption(it, it) }
    }

    val statusOptions = remember(selectedReportKey) { statusOptionsForReport(selectedReportKey) }
    val costingStatusOptions = remember {
        listOf(
            SearchableOption("", "All PRC Statuses"),
            SearchableOption("IN_PROGRESS", "IN PROGRESS"),
            SearchableOption("COMPLETED", "COMPLETED"),
            SearchableOption("HOLD", "HOLD"),
            SearchableOption("CLOSED", "CLOSED")
        )
    }

    if (allAllowedKeys.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                title = "No Report Permissions Granted",
                subtitle = "Ask an Administrator to assign Read permissions in User Master."
            )
        }
        return
    }

    val traceItemOptions = remember(items) {
        items.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode.ifBlank { it.itemType }} | Stock: ${ErpFormatters.qty(it.stockQty)} ${it.uom}"
            )
        }
    }
    val traceSerialOptions = remember(allValveSerials, traceItemFilter) {
        allValveSerials
            .filter { traceItemFilter.isBlank() || it.productName.equals(traceItemFilter.trim(), true) }
            .map {
                SearchableOption(
                    value = it.serialNo,
                    label = it.serialNo,
                    sublabel = "${it.productName} | ${it.prcNo.ifBlank { "-" }} | Heat: ${it.bodyHeatNo.ifBlank { "-" }}"
                )
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf(
                    "REGISTERS" to "Standard Registers (${allAllowedKeys.size})",
                    "COSTING" to "PRC Job Costing & Margin (${prcCostRows.size})",
                    "TRACE360" to "360 Traceability"
                ),
                selectedKey = hubMode,
                onSelect = { hubMode = it; hubSearch = "" },
                testTagPrefix = "report_hub_mode"
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { viewModel.navigateTo(ErpDestination.COMPLETED_ARCHIVE) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("report_hub_open_archive_btn")
            ) {
                Icon(GvplIcons.AuditHistory, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open 360 Completed Archive")
            }
        }

        if (hubMode == "TRACE360") {
            item {
                GvplCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("360 End-to-End Traceability Explorer", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                            StatusBadge("MATCH: ${traceDossier.matchedType}", if (traceDossier.matchedType == "NONE") BadgeTone.NEUTRAL else BadgeTone.SUCCESS)
                        }
                        ErpTextField(
                            value = traceQuery,
                            onValueChange = { traceQuery = it },
                            label = "Serial, Heat No., SO, PRC, GRN, or Invoice No.",
                            modifier = Modifier.fillMaxWidth().testTag("trace360_query_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpDropdownField(
                                label = "Unit",
                                selectedValue = traceUnitFilter,
                                options = listOf("ALL", "UNIT_1 (Shapar)", "UNIT_2 (Veraval)"),
                                onSelect = { traceUnitFilter = it },
                                modifier = Modifier.weight(1f).testTag("trace360_unit_picker")
                            )
                            ErpSearchableDropdownField(
                                label = "Item Quick-Pick",
                                selectedValue = traceItemFilter,
                                options = traceItemOptions,
                                onSelect = { chosen ->
                                    traceItemFilter = chosen
                                    if (chosen.isNotBlank()) {
                                        val linkedSerial = allValveSerials.firstOrNull { it.productName.equals(chosen.trim(), true) }
                                        val linkedPrc = prcs.firstOrNull { it.productName.equals(chosen.trim(), true) }
                                        when {
                                            linkedSerial != null -> {
                                                traceSerialFilter = linkedSerial.serialNo
                                                traceQuery = linkedSerial.serialNo
                                            }
                                            linkedPrc != null -> traceQuery = linkedPrc.prcNo
                                            else -> traceQuery = chosen
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "trace360_item_picker"
                            )
                        }
                        ErpSearchableDropdownField(
                            label = "Valve Serial No. Quick-Pick",
                            selectedValue = traceSerialFilter,
                            options = traceSerialOptions,
                            onSelect = { chosen ->
                                traceSerialFilter = chosen
                                if (chosen.isNotBlank()) traceQuery = chosen
                            },
                            testTag = "trace360_serial_picker"
                        )
                        Text("${traceDossier.headline} (Scope: $traceUnitFilter)", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                        Button(
                            enabled = traceDossier.matchedType != "NONE",
                            onClick = {
                                EnterprisePrintDossiers.print360TraceabilityDossier(context, traceDossier, company ?: com.example.data.CompanyInfo())
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trace360_print_btn")
                        ) {
                            Icon(GvplIcons.PrintDoc, contentDescription = "Print Traceability Dossier", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Print 360 Traceability Dossier PDF")
                        }
                    }
                }
            }
            if (traceDossier.matchedType != "NONE") {
                item {
                    val panel1: @Composable () -> Unit = {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Panel 1: Invoice & Customer", fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    StatusBadge(if (traceDossier.salesSection.isIbr) "IBR" else "STD", BadgeTone.INFO)
                                }
                                Text("Customers: ${traceDossier.salesSection.customers.joinToString().ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                traceDossier.salesSection.salesOrders.forEach { so ->
                                    Text("${so.docNo} | ${so.customerName} | ${so.docDate} | ${so.status}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.fgAndDispatchSection.invoices.forEach { v ->
                                    Text("Inv ${v.voucherNo} | ${v.partyName} | ${ErpFormatters.inr(v.netAmount)}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (traceDossier.salesSection.salesOrders.isEmpty() && traceDossier.fgAndDispatchSection.invoices.isEmpty()) {
                                    Text("No linked Sales Orders or Invoices.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                                }
                            }
                        }
                    }
                    val panel2: @Composable () -> Unit = {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Panel 2: BOM, Heat/MTC & DCs", fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    StatusBadge("DCs: ${traceDossier.subcontractSection.dcCount}", BadgeTone.INFO)
                                }
                                Text("Heats: ${traceDossier.procurementAndRawSection.heatNumbers.joinToString().ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                bomDefinitions
                                    .filter { b -> traceDossier.manufacturingAndQaSection.prcs.any { it.productName.equals(b.parentItemName, true) } }
                                    .take(2)
                                    .forEach { b ->
                                        val bLines = Phase3Engines.parseBomLines(b.bomLinesJson)
                                        Text("BOM ${b.parentItemName} (${bLines.size} parts)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    }
                                traceDossier.procurementAndRawSection.purchaseDocs.forEach { po ->
                                    Text("${po.docNo} (${po.docType}) | ${po.partyName}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.procurementAndRawSection.storeTxns.forEach { tx ->
                                    Text("${tx.docNo} (${tx.txnType}) | ${tx.itemName} | ${ErpFormatters.qty(tx.qty)} ${tx.uom}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.procurementAndRawSection.ibrMtcs.forEach { m ->
                                    Text("MTC ${m.no} | Heat: ${m.heatNo}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.subcontractSection.challans.forEach { ch ->
                                    Text("DC ${ch.challanNo} | ${ch.vendorName} | ${ch.processName} (${ch.status})", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    val panel3: @Composable () -> Unit = {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Panel 3: Prod, Kiosk & QC/NCR", fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    StatusBadge("PRCs: ${traceDossier.manufacturingAndQaSection.prcs.size}", BadgeTone.INFO)
                                }
                                traceDossier.manufacturingAndQaSection.prcs.forEach { p ->
                                    Text("${p.prcNo} | ${p.productName} | Qty: ${ErpFormatters.qty(p.qty)} | ${p.status}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.manufacturingAndQaSection.processLogs.forEach { log ->
                                    val pMeta = EnterpriseUpgradeEngine.parseProcessLogMeta(log.remark)
                                    val clockStr = if (pMeta.startTime.isNotBlank() || pMeta.endTime.isNotBlank()) " (${pMeta.startTime}->${pMeta.endTime})" else ""
                                    Text("${log.prcNo} | ${log.stageName} | ${log.operatorName}$clockStr | OK ${ErpFormatters.qty(log.acceptedQty)}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.manufacturingAndQaSection.qcRecords.forEach { q ->
                                    val cmm = EnterpriseUpgradeEngine.parseCmmCheckMeta(q.detailsJson)
                                    val ncr = if (cmm.defectDisposition != "NONE") " | NCR: ${cmm.defectDisposition}" else ""
                                    Text("${q.reportNo} (${q.testCategory}) | ${q.result} | ${cmm.testBenchStation}$ncr", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.manufacturingAndQaSection.tpiRecords.forEach { r ->
                                    Text("${r.docNo} (${r.recordType}) | ${r.status}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    val panel4: @Composable () -> Unit = {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Panel 4: FG & SF-7 (1111111)", fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    StatusBadge("Serials: ${traceDossier.fgAndDispatchSection.serials.size}", BadgeTone.SUCCESS)
                                }
                                traceDossier.fgAndDispatchSection.serials.forEach { s ->
                                    val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                                    val done = SerialSf7AndTraceEngine.completedStagesFromSfCode(sf7.sfCode)
                                    Text("${s.serialNo} | ${sf7.sfCode} ($done/7) | WH: ${sf7.warehouse} | Hydro: ${s.hydroResult}", style = MaterialTheme.typography.bodySmall)
                                }
                                traceDossier.fgAndDispatchSection.dispatches.forEach { d ->
                                    Text("${d.recordType.ifBlank { "DISP" }} ${d.dispatchNo} | ${d.customerName} | Qty ${ErpFormatters.qty(d.totalQty)} (${d.status})", style = MaterialTheme.typography.bodySmall)
                                }
                                if (traceDossier.fgAndDispatchSection.serials.isEmpty() && traceDossier.fgAndDispatchSection.dispatches.isEmpty()) {
                                    Text("No FG Serials or Dispatches linked yet.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                                }
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth >= 600.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Box(Modifier.weight(1f)) { panel1() }
                                    Box(Modifier.weight(1f)) { panel2() }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Box(Modifier.weight(1f)) { panel3() }
                                    Box(Modifier.weight(1f)) { panel4() }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                panel1()
                                panel2()
                                panel3()
                                panel4()
                            }
                        }
                    }
                }
            }
        } else if (hubMode == "COSTING") {
            val totalRev = prcCostRows.sumOf { it.sellingRevenue }
            val totalCost = prcCostRows.sumOf { it.actualTotalCost }
            val totalProfit = totalRev - totalCost
            val avgMargin = if (totalRev > 0) (totalProfit / totalRev) * 100.0 else 0.0

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricPill("Revenue", ErpFormatters.inr(totalRev), t.accentPrimary, Modifier.weight(1f))
                    MetricPill("Actual Cost", ErpFormatters.inr(totalCost), t.warningInk, Modifier.weight(1f))
                    MetricPill("Net Profit", ErpFormatters.inr(totalProfit), if (totalProfit >= 0) t.successInk else t.dangerInk, Modifier.weight(1f))
                    MetricPill("Margin %", String.format(Locale.US, "%.1f%%", avgMargin), if (avgMargin >= 15) t.successInk else if (avgMargin >= 0) t.warningInk else t.dangerInk, Modifier.weight(1f))
                }
            }
            item {
                GvplCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = hubSearch,
                                onValueChange = { hubSearch = it },
                                singleLine = true,
                                leadingIcon = { Icon(GvplIcons.Search, contentDescription = "Search PRC Costing", modifier = Modifier.size(18.dp)) },
                                placeholder = { Text("Filter PRC, Valve, Customer, Basis...") },
                                modifier = Modifier.weight(1f).testTag("costing_search_input")
                            )
                            OutlinedButton(
                                onClick = { showCostingFilters = !showCostingFilters },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("costing_toggle_filters_btn")
                            ) {
                                Text(if (showCostingFilters) "Hide" else "Filters")
                            }
                        }

                        // FY Scope + CSV / Official PDF Export Row
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = costingScopeByFy,
                                onClick = { costingScopeByFy = true },
                                label = { Text("Active FY ($selectedFy)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = t.accentPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("costing_scope_active_fy")
                            )
                            FilterChip(
                                selected = !costingScopeByFy,
                                onClick = { costingScopeByFy = false },
                                label = { Text("All Financial Years") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = t.accentPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("costing_scope_all_fy")
                            )
                            OutlinedButton(
                                onClick = {
                                    val reportRes = GvplReportEngine.buildPrcJobCostingReportResult(
                                        rows = prcCostRows,
                                        selectedFy = selectedFy,
                                        scopeByFy = costingScopeByFy,
                                        statusFilter = costingStatus
                                    )
                                    val headers = reportRes.columns.map { it.label }
                                    val rowsCsv = reportRes.rows.map { r -> reportRes.columns.map { c -> r.cells[c.key] ?: "" } }
                                    val res = PrintAndExportService.exportCsvAndShare(
                                        context,
                                        "gvpl_prc_job_costing_margin",
                                        headers,
                                        rowsCsv
                                    )
                                    res.onSuccess { viewModel.showMessage(it) }
                                        .onFailure { viewModel.showMessage("CSV Export failed: ${it.localizedMessage}") }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("export_job_costing_csv")
                            ) {
                                Icon(GvplIcons.ExportCsv, contentDescription = "Export PRC Costing CSV", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("CSV")
                            }
                            Button(
                                onClick = {
                                    val reportRes = GvplReportEngine.buildPrcJobCostingReportResult(
                                        rows = prcCostRows,
                                        selectedFy = selectedFy,
                                        scopeByFy = costingScopeByFy,
                                        statusFilter = costingStatus
                                    )
                                    val costingFilterState = ReportFilterState(
                                        dateFrom = costingDateFrom,
                                        dateTo = costingDateTo,
                                        statusFilter = costingStatus,
                                        scopeByFy = costingScopeByFy
                                    )
                                    val html = GvplReportEngine.buildBrandedReportHtml(reportRes, costingFilterState, company, selectedFy)
                                    PrintAndExportService.printHtmlDocument(context, "PRC Job Costing & Margin — GVPL", html)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("export_job_costing_pdf")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print PRC Costing Official PDF", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Official PDF")
                            }
                        }

                        if (showCostingFilters) {
                            HorizontalDivider(color = t.border)
                            ErpSearchableDropdownField(
                                label = "PRC Status",
                                selectedValue = costingStatus,
                                options = costingStatusOptions,
                                onSelect = { costingStatus = it },
                                testTag = "costing_filter_status"
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                REPORT_DATE_PRESETS.forEach { (key, label) ->
                                    OutlinedButton(
                                        onClick = {
                                            val (f, to) = resolveReportDatePreset(key, selectedFy)
                                            costingDateFrom = f
                                            costingDateTo = to
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("costing_preset_$key")
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ErpTextField(
                                    label = "From Date (dd-MM-yyyy)",
                                    value = costingDateFrom,
                                    onValueChange = { costingDateFrom = it },
                                    placeholder = "01-04-2026",
                                    modifier = Modifier.weight(1f).testTag("costing_filter_date_from")
                                )
                                ErpTextField(
                                    label = "To Date (dd-MM-yyyy)",
                                    value = costingDateTo,
                                    onValueChange = { costingDateTo = it },
                                    placeholder = "31-03-2027",
                                    modifier = Modifier.weight(1f).testTag("costing_filter_date_to")
                                )
                            }
                        }
                    }
                }
            }
            if (prcCostRows.isEmpty()) {
                item {
                    EmptyStateCard("No PRC Job Costing Data", "Adjust FY/Date/Status filters or log RM Issues, Outsource Challans & Process Logs to compute actual valve unit cost & margin.")
                }
            } else {
                items(prcCostRows, key = { it.prcNo }) { r ->
                    val tone = when {
                        r.marginPercent < 0 -> BadgeTone.DANGER
                        r.marginPercent < 12 -> BadgeTone.WARNING
                        else -> BadgeTone.SUCCESS
                    }
                    GvplCard(
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                detailSheet = ReportDetailSheetState(
                                    title = "${r.prcNo} — ${r.productName}",
                                    subtitle = "${r.customerName} • Status: ${r.status} • Basis: ${r.costBasis}",
                                    fields = listOf(
                                        ReportDetailField("PRC Number", r.prcNo),
                                        ReportDetailField("PRC Date", r.prcDate.ifBlank { "-" }),
                                        ReportDetailField("Status", r.status, isBadge = true),
                                        ReportDetailField("Product", r.productName),
                                        ReportDetailField("Customer", r.customerName),
                                        ReportDetailField("Planned Qty", ErpFormatters.qty(r.qty)),
                                        ReportDetailField("Completed Qty", ErpFormatters.qty(r.completedQty)),
                                        ReportDetailField("Rejected Qty", ErpFormatters.qty(r.rejectedQty)),
                                        ReportDetailField("RM Cost Basis", r.costBasis, isBadge = true),
                                        ReportDetailField("Raw Material Cost", ErpFormatters.inr(r.rawMaterialCost)),
                                        ReportDetailField("Outsource Jobwork Cost", ErpFormatters.inr(r.outsourceCost)),
                                        ReportDetailField("Machining / Labour Cost", ErpFormatters.inr(r.machiningLabourCost)),
                                        ReportDetailField("Rejection Cost", ErpFormatters.inr(r.rejectionCost)),
                                        ReportDetailField("Scrap / Bhukki Recovery", "-${ErpFormatters.inr(r.scrapRecovery)}"),
                                        ReportDetailField("Actual Total Cost", ErpFormatters.inr(r.actualTotalCost)),
                                        ReportDetailField("Actual Unit Cost", "${ErpFormatters.inr(r.actualUnitCost)} / pc"),
                                        ReportDetailField("Selling Revenue", ErpFormatters.inr(r.sellingRevenue)),
                                        ReportDetailField("Net Profit", ErpFormatters.inr(r.netProfit)),
                                        ReportDetailField("Margin %", String.format(Locale.US, "%.2f%%", r.marginPercent))
                                    )
                                )
                            }
                            .testTag("costing_card_${r.prcNo}")
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.prcNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                Text("${r.customerName} | ${r.prcDate.ifBlank { "-" }} | Qty: ${ErpFormatters.qty(r.qty)} (Rej: ${ErpFormatters.qty(r.rejectedQty)})", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StatusBadge(String.format(Locale.US, "%.1f%% Margin", r.marginPercent), tone)
                                StatusBadge(
                                    r.costBasis,
                                    when (r.costBasis) {
                                        "ACTUAL_RM" -> BadgeTone.SUCCESS
                                        "BOM_ESTIMATE" -> BadgeTone.INFO
                                        else -> BadgeTone.WARNING
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("RM / Outsource / Machine", "${ErpFormatters.inr(r.rawMaterialCost)} / ${ErpFormatters.inr(r.outsourceCost)} / ${ErpFormatters.inr(r.machiningLabourCost)}")
                        KeyValueLine("Rejection / -Scrap Recovery", "${ErpFormatters.inr(r.rejectionCost)} / -${ErpFormatters.inr(r.scrapRecovery)}")
                        KeyValueLine("Actual Unit / Total Cost", "${ErpFormatters.inr(r.actualUnitCost)}/pc | Total ${ErpFormatters.inr(r.actualTotalCost)}", isMono = true)
                        KeyValueLine("Revenue vs Net Profit", "${ErpFormatters.inr(r.sellingRevenue)} -> Profit ${ErpFormatters.inr(r.netProfit)}", isMono = true)
                    }
                }
            }
            return@LazyColumn
        }

        // Header + Actions
        item {
            GvplCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = GvplIcons.ReportChart,
                                contentDescription = "Report Hub",
                                tint = t.accentPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "GVPL Report Hub (${allAllowedKeys.size} Reports)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "${if (filters.scopeByFy || !caps.scopeByFy) "FY $selectedFy" else "All Financial Years"} • ${accessibleModules.size} Modules • Live Synced Register & PDF Exports",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val headers = result.columns.map { it.label }
                                    val rowsCsv = result.rows.map { r -> result.columns.map { c -> r.cells[c.key] ?: "" } }
                                    val res = PrintAndExportService.exportCsvAndShare(
                                        context,
                                        "gvpl_${selectedReportKey.replace(Regex("[^a-zA-Z0-9]+"), "_")}",
                                        headers,
                                        rowsCsv
                                    )
                                    res.onSuccess { viewModel.showMessage(it) }
                                        .onFailure { viewModel.showMessage("CSV Export failed: ${it.localizedMessage}") }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("report_export_csv_btn")
                            ) {
                                Icon(GvplIcons.ExportCsv, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("CSV")
                            }
                            Button(
                                onClick = {
                                    val html = GvplReportEngine.buildBrandedReportHtml(result, filters, company, selectedFy)
                                    PrintAndExportService.printHtmlDocument(context, "${result.title} — GVPL", html)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("report_print_pdf_btn")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print Official PDF", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = hubSearch,
                        onValueChange = { hubSearch = it },
                        singleLine = true,
                        leadingIcon = { Icon(GvplIcons.Search, contentDescription = "Search Reports", modifier = Modifier.size(18.dp)) },
                        placeholder = { Text("Search across all ${allAllowedKeys.size} reports...") },
                        modifier = Modifier.fillMaxWidth().testTag("report_hub_search_input")
                    )

                    // Collapsible Module Report Picker Accordions
                    val q = hubSearch.trim().lowercase()
                    accessibleModules.forEach { mod ->
                        val modReports = if (q.isBlank()) mod.reports else mod.reports.filter {
                            it.label.contains(q, true) || mod.label.contains(q, true)
                        }
                        if (modReports.isNotEmpty()) {
                            val isOpen = q.isNotBlank() || (expandedModules[mod.id] == true)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = t.pageBackground,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Surface(
                                        onClick = { expandedModules[mod.id] = !(expandedModules[mod.id] ?: false) },
                                        color = t.headerSurface,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("report_mod_${mod.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${mod.label} (${modReports.size})",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = t.textPrimary
                                            )
                                            Text(
                                                text = if (isOpen) "Hide" else "Show",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.accentPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (isOpen) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            modReports.forEach { rpt ->
                                                val selected = rpt.key == selectedReportKey
                                                FilterChip(
                                                    selected = selected,
                                                    onClick = { selectedReportKey = rpt.key },
                                                    label = { Text(rpt.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = t.accentPrimary,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                                    ),
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_pick_${rpt.key}")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active Report Banner + Filter Toggle + Filters
        item {
            GvplCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = result.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = t.textPrimary
                            )
                            Text(
                                text = result.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { showFilters = !showFilters },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("report_toggle_filters_btn")
                            ) {
                                Icon(GvplIcons.Search, contentDescription = "Toggle Filters", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (showFilters) "Hide Filters" else "Filters")
                            }
                            OutlinedButton(
                                onClick = { filters = ReportFilterState() },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("report_reset_filters_btn")
                            ) {
                                Icon(GvplIcons.RefreshSync, contentDescription = "Reset Filters", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    }

                    // Always-available Scope & Mode toggles when applicable
                    if (caps.scopeByFy || caps.bomMode || caps.ratingScope) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (caps.scopeByFy) {
                                FilterChip(
                                    selected = filters.scopeByFy,
                                    onClick = { filters = filters.copy(scopeByFy = true) },
                                    label = { Text("Active FY ($selectedFy)") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = t.accentPrimary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_scope_active_fy")
                                )
                                FilterChip(
                                    selected = !filters.scopeByFy,
                                    onClick = { filters = filters.copy(scopeByFy = false) },
                                    label = { Text("All Financial Years") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = t.accentPrimary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_scope_all_fy")
                                )
                            }
                            if (caps.bomMode) {
                                FilterChip(
                                    selected = filters.bomMode == "ACTUAL_BOM",
                                    onClick = { filters = filters.copy(bomMode = "ACTUAL_BOM") },
                                    label = { Text("Actual BOM (PO/GRN)") },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("bom_mode_actual")
                                )
                                FilterChip(
                                    selected = filters.bomMode == "OLD_COST",
                                    onClick = { filters = filters.copy(bomMode = "OLD_COST") },
                                    label = { Text("Old Master Price") },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("bom_mode_old")
                                )
                            }
                            if (caps.ratingScope) {
                                FilterChip(
                                    selected = filters.ratingScope == "PURCHASE",
                                    onClick = { filters = filters.copy(ratingScope = "PURCHASE") },
                                    label = { Text("Purchase Suppliers") },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rating_scope_purchase")
                                )
                                FilterChip(
                                    selected = filters.ratingScope == "JOBWORK",
                                    onClick = { filters = filters.copy(ratingScope = "JOBWORK") },
                                    label = { Text("Jobwork Vendors") },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rating_scope_jobwork")
                                )
                            }
                        }
                    }

                    if (showFilters) {
                        HorizontalDivider(color = t.border)
                        ErpTextField(
                            label = "Quick Filter Text",
                            value = filters.search,
                            onValueChange = { filters = filters.copy(search = it) },
                            placeholder = "Search doc no, item, party, batch...",
                            modifier = Modifier.testTag("report_filter_search")
                        )
                        if (caps.status && statusOptions.size > 1) {
                            ErpSearchableDropdownField(
                                label = "Filter by Status",
                                selectedValue = filters.statusFilter,
                                options = statusOptions,
                                onSelect = { filters = filters.copy(statusFilter = it) },
                                testTag = "report_filter_status"
                            )
                        }
                        if (caps.item) {
                            ErpSearchableDropdownField(
                                label = if (selectedReportKey == "rpt:store:bill_of_material") "Finish Goods Valve (BOM)" else "Filter by Item",
                                selectedValue = filters.itemName,
                                options = itemOptions,
                                onSelect = { filters = filters.copy(itemName = it) },
                                testTag = "report_filter_item"
                            )
                        }
                        if (caps.party) {
                            ErpSearchableDropdownField(
                                label = "Filter by ${caps.partyLabel}",
                                selectedValue = filters.partyName,
                                options = partyOptions,
                                onSelect = { filters = filters.copy(partyName = it) },
                                testTag = "report_filter_party"
                            )
                        }
                        if (caps.machine) {
                            ErpSearchableDropdownField(
                                label = "Filter by Machine",
                                selectedValue = filters.machineName,
                                options = machineOptions,
                                onSelect = { filters = filters.copy(machineName = it) },
                                testTag = "report_filter_machine"
                            )
                        }
                        if (caps.operator) {
                            ErpSearchableDropdownField(
                                label = "Filter by Operator",
                                selectedValue = filters.operatorName,
                                options = operatorOptions,
                                onSelect = { filters = filters.copy(operatorName = it) },
                                testTag = "report_filter_operator"
                            )
                        }
                        if (caps.process) {
                            ErpSearchableDropdownField(
                                label = "Filter by Process / Stage",
                                selectedValue = filters.processName,
                                options = processOptions,
                                onSelect = { filters = filters.copy(processName = it) },
                                testTag = "report_filter_process"
                            )
                        }
                        if (caps.reason) {
                            ErpSearchableDropdownField(
                                label = "Filter by Defect / Idle Reason",
                                selectedValue = filters.reasonName,
                                options = reasonOptions,
                                onSelect = { filters = filters.copy(reasonName = it) },
                                testTag = "report_filter_reason"
                            )
                        }
                        if (caps.dateRange) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                REPORT_DATE_PRESETS.forEach { (key, label) ->
                                    OutlinedButton(
                                        onClick = {
                                            val (f, to) = resolveReportDatePreset(key, selectedFy)
                                            filters = filters.copy(dateFrom = f, dateTo = to)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("report_preset_$key")
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ErpTextField(
                                    label = "From Date (dd-MM-yyyy)",
                                    value = filters.dateFrom,
                                    onValueChange = { filters = filters.copy(dateFrom = it) },
                                    placeholder = "01-04-2026",
                                    modifier = Modifier.weight(1f).testTag("report_filter_date_from")
                                )
                                ErpTextField(
                                    label = "To Date (dd-MM-yyyy)",
                                    value = filters.dateTo,
                                    onValueChange = { filters = filters.copy(dateTo = it) },
                                    placeholder = "31-03-2027",
                                    modifier = Modifier.weight(1f).testTag("report_filter_date_to")
                                )
                            }
                        }
                    }

                    if (result.bomHeaderSummary.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = t.accentContainer,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = result.bomHeaderSummary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = t.accentPrimary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Summary KPI Cards
        if (result.summaryMetrics.isNotEmpty()) {
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2
                ) {
                    result.summaryMetrics.forEach { m ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = m.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = m.value,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (m.sub.isNotBlank()) {
                                    Text(
                                        text = m.sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pareto 80/20 Visual Bars Card
        if (result.paretoBars.isNotEmpty()) {
            item {
                val maxQty = max(1.0, result.paretoBars.maxOf { it.qty })
                GvplCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Pareto 80/20 Vital Few Defect Breakdown",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                        result.paretoBars.forEach { b ->
                            val frac = ((b.qty / maxQty).toFloat()).coerceIn(0.05f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = b.reason,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${b.qty.roundToInt()} (${GvplReportEngine.fmt2(b.pct)}% | Cum ${GvplReportEngine.fmt2(b.cumPct)}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (b.vital) t.dangerInk else t.textSecondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(t.pageBackground)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (b.vital) t.dangerInk else t.accentPrimary)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Paginated Horizontal Scrollable Tabular Output + Row Drill-Down
        item {
            if (result.rows.isEmpty()) {
                EmptyStateCard(
                    title = "No Report Records Match",
                    subtitle = "Adjust Item, Party, Machine, Status, FY Scope or Date Range filters."
                )
            } else {
                GvplCard(contentPadding = PaddingValues(0.dp)) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(t.headerSurface)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Showing ${startIdx + 1}-$endIdx of $totalRows rows (tap row for detail)",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(25, 50, 100).forEach { sz ->
                                    FilterChip(
                                        selected = pageSize == sz,
                                        onClick = { pageSize = sz },
                                        label = { Text("$sz") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = t.accentPrimary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("report_pagesize_$sz")
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = t.border)

                        val hScroll = rememberScrollState()
                        Column(modifier = Modifier.horizontalScroll(hScroll)) {
                            // Header Row
                            Row(
                                modifier = Modifier
                                    .background(t.headerSurface)
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                result.columns.forEach { col ->
                                    Text(
                                        text = col.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = t.textSecondary,
                                        textAlign = if (col.alignRight) TextAlign.End else TextAlign.Start,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(124.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = t.border)

                            // Paginated Data Rows
                            pagedRows.forEachIndexed { idx, row ->
                                Row(
                                    modifier = Modifier
                                        .background(if (idx % 2 == 0) t.cardSurface else t.pageBackground.copy(alpha = 0.45f))
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            detailSheet = ReportDetailSheetState(
                                                title = result.title,
                                                subtitle = "Row ${startIdx + idx + 1} of $totalRows • ${result.subtitle}",
                                                fields = result.columns.map { col ->
                                                    ReportDetailField(
                                                        label = col.label,
                                                        value = row.cells[col.key] ?: "-",
                                                        isBadge = row.statusCellKey == col.key
                                                    )
                                                }
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                        .testTag("report_row_${startIdx + idx}"),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    result.columns.forEach { col ->
                                        val cellVal = row.cells[col.key] ?: "-"
                                        if (row.statusCellKey == col.key) {
                                            Box(modifier = Modifier.width(124.dp)) {
                                                StatusBadge(label = cellVal)
                                            }
                                        } else {
                                            Text(
                                                text = cellVal,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textPrimary,
                                                textAlign = if (col.alignRight) TextAlign.End else TextAlign.Start,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(124.dp)
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = t.border.copy(alpha = 0.5f))
                            }
                        }

                        if (totalPages > 1) {
                            HorizontalDivider(color = t.border)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(t.headerSurface)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { if (safePage > 1) currentPage = safePage - 1 },
                                    enabled = safePage > 1,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_page_prev")
                                ) {
                                    Text("Prev")
                                }
                                Text(
                                    text = "Page $safePage of $totalPages",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary
                                )
                                OutlinedButton(
                                    onClick = { if (safePage < totalPages) currentPage = safePage + 1 },
                                    enabled = safePage < totalPages,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_page_next")
                                ) {
                                    Text("Next")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Row Detail Inspection Bottom Sheet
    val activeDetail = detailSheet
    if (activeDetail != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { detailSheet = null },
            sheetState = sheetState,
            containerColor = t.cardSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeDetail.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                        Text(
                            text = activeDetail.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    IconButton(
                        onClick = { detailSheet = null },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("report_detail_close_btn")
                    ) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Close Row Detail",
                            tint = t.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                HorizontalDivider(color = t.border)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeDetail.fields.forEach { f ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.pageBackground,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = f.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = t.textSecondary,
                                    modifier = Modifier.weight(0.45f)
                                )
                                Spacer(Modifier.width(8.dp))
                                if (f.isBadge) {
                                    StatusBadge(label = f.value)
                                } else {
                                    Text(
                                        text = f.value.ifBlank { "-" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = t.textPrimary,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.55f)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
