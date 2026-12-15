package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.EnterpriseEngines
import com.example.data.GvplMaintenanceCatalog
import com.example.data.GvplReportEngine
import com.example.data.GvplUserCatalog
import com.example.data.ProductionCatalog
import com.example.data.ReportDataset
import com.example.data.ReportFilterState
import com.example.services.PrintAndExportService
import com.example.services.ShareAndLabelService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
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
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportHubScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val machineDowntimes by viewModel.machineDowntime.collectAsStateWithLifecycle()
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

    var hubMode by remember { mutableStateOf("REGISTERS") } // REGISTERS | COSTING
    var selectedReportKey by remember {
        mutableStateOf(allAllowedKeys.firstOrNull() ?: "rpt:purchase:enquiry_register")
    }
    var hubSearch by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(ReportFilterState()) }
    var showFilters by remember { mutableStateOf(false) }

    val prcCostRows = remember(prcs, items, storeTxns, outsourceChallans, processLogs, salesDocs, hubSearch) {
        EnterpriseEngines.computePrcJobCosting(prcs, items, storeTxns, outsourceChallans, processLogs, salesDocs)
            .filter {
                hubSearch.isBlank() || it.prcNo.contains(hubSearch, true) || it.productName.contains(hubSearch, true) || it.customerName.contains(hubSearch, true)
            }
    }

    val expandedModules = remember {
        mutableStateMapOf(
            "purchase" to true,
            "store" to true,
            "production" to false,
            "quality" to false,
            "maintenance" to false,
            "sales" to true
        )
    }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        if (sub.startsWith("rpt:") && sub in allAllowedKeys) {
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

    val result = remember(
        selectedReportKey, company, items, parties, purchaseDocs, storeTxns, prcs,
        processLogs, outsourceChallans, qcRecords, dispatches, salesDocs, machineDowntimes, configMasters, selectedFy, filters
    ) {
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
                selectedFy = selectedFy
            ),
            filters = filters
        )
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

    val partyOptions = remember(parties, purchaseDocs, outsourceChallans, salesDocs, caps.partyLabel) {
        val names = linkedSetOf<String>()
        parties.forEach { if (it.companyName.isNotBlank()) names.add(it.companyName.trim()) }
        purchaseDocs.forEach { if (it.partyName.isNotBlank()) names.add(it.partyName.trim()) }
        outsourceChallans.forEach { if (it.vendorName.isNotBlank()) names.add(it.vendorName.trim()) }
        salesDocs.forEach { if (it.customerName.isNotBlank()) names.add(it.customerName.trim()) }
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

    if (allAllowedKeys.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                title = "No Report Permissions Granted",
                subtitle = "Ask an Administrator to assign Read permissions in User Master."
            )
        }
        return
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
                    "COSTING" to "PRC Job Costing & Margin (${prcCostRows.size})"
                ),
                selectedKey = hubMode,
                onSelect = { hubMode = it; hubSearch = "" },
                testTagPrefix = "report_hub_mode"
            )
        }

        if (hubMode == "COSTING") {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = hubSearch,
                        onValueChange = { hubSearch = it },
                        singleLine = true,
                        placeholder = { Text("Filter PRC, Valve, Customer...") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val csv = buildString {
                                appendLine("PRC No,Product,Customer,Qty,RM BOM Cost,Outsource Cost,Machining/Labour,Rejection Cost,Scrap Recovery,Actual Total Cost,Actual Unit Cost,Selling Revenue,Net Profit,Margin %")
                                prcCostRows.forEach { r ->
                                    appendLine("\"${r.prcNo}\",\"${r.productName}\",\"${r.customerName}\",${r.qty},${r.rawMaterialCost},${r.outsourceCost},${r.machiningLabourCost},${r.rejectionCost},${r.scrapRecovery},${r.actualTotalCost},${r.actualUnitCost},${r.sellingRevenue},${r.netProfit},${String.format(Locale.US, "%.2f", r.marginPercent)}")
                                }
                            }
                            ShareAndLabelService.shareTextFile(context, "GVPL_PRC_Job_Costing_Margin.csv", "text/csv", csv, "GVPL PRC Job Costing & Margin")
                        },
                        modifier = Modifier.testTag("export_job_costing_csv")
                    ) { Text("Export CSV") }
                }
            }
            if (prcCostRows.isEmpty()) {
                item {
                    EmptyStateCard("No PRC Job Costing Data", "Create PRCs in Production and log RM Issues / Outsource Challans / Process Logs to compute actual valve unit cost & margin.")
                }
            } else {
                items(prcCostRows, key = { it.prcNo }) { r ->
                    val tone = when {
                        r.marginPercent < 0 -> BadgeTone.DANGER
                        r.marginPercent < 12 -> BadgeTone.WARNING
                        else -> BadgeTone.SUCCESS
                    }
                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.prcNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                Text("${r.customerName} | Qty: ${ErpFormatters.qty(r.qty)} (Rej: ${ErpFormatters.qty(r.rejectedQty)})", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                            StatusBadge(String.format(Locale.US, "%.1f%% Margin", r.marginPercent), tone)
                        }
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("RM BOM / Outsource / Machine", "${ErpFormatters.inr(r.rawMaterialCost)} / ${ErpFormatters.inr(r.outsourceCost)} / ${ErpFormatters.inr(r.machiningLabourCost)}")
                        KeyValueLine("Rejection / -Bhukki Recovery", "${ErpFormatters.inr(r.rejectionCost)} / -${ErpFormatters.inr(r.scrapRecovery)}")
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
                                    text = "FY $selectedFy • 6 Modules • Live Synced Register & PDF Exports",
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
                        placeholder = { Text("Search across all 26 reports...") },
                        modifier = Modifier.fillMaxWidth().testTag("report_hub_search_input")
                    )

                    // Collapsible 6-module Report Picker Accordions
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
                                Icon(GvplIcons.Search, contentDescription = "Filters", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (showFilters) "Hide Filters" else "Filters")
                            }
                            OutlinedButton(
                                onClick = { filters = ReportFilterState() },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("report_reset_filters_btn")
                            ) {
                                Text("Reset")
                            }
                        }
                    }

                    if (caps.bomMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    }

                    if (caps.ratingScope) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

                    if (showFilters) {
                        HorizontalDivider(color = t.border)
                        ErpTextField(
                            label = "Quick Filter Text",
                            value = filters.search,
                            onValueChange = { filters = filters.copy(search = it) },
                            placeholder = "Search doc no, item, party, batch...",
                            modifier = Modifier.testTag("report_filter_search")
                        )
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

        // Horizontal Scrollable Tabular Output
        item {
            if (result.rows.isEmpty()) {
                EmptyStateCard(
                    title = "No Report Records Match",
                    subtitle = "Adjust Item, Party, Machine or Date Range filters."
                )
            } else {
                GvplCard(contentPadding = PaddingValues(0.dp)) {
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

                        // Data Rows (capped safely for smooth mobile scrolling; CSV/PDF always exports all)
                        val visibleRows = result.rows.take(150)
                        visibleRows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier
                                    .background(if (idx % 2 == 0) t.cardSurface else t.pageBackground.copy(alpha = 0.45f))
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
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

                        if (result.rows.size > 150) {
                            Text(
                                text = "Showing first 150 of ${result.rows.size} rows. Use CSV or Official PDF for the complete register.",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.accentPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
