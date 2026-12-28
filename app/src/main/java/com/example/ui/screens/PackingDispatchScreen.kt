package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CompanyInfo
import com.example.data.DispatchRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.GvplSalesCatalog
import com.example.data.IbrEngine
import com.example.data.IbrPrefillDraft
import com.example.data.IbrSubTab
import com.example.data.PackingDispatchEngine
import com.example.data.PodStatus
import com.example.data.SalesDueStatus
import com.example.data.SalesValidation
import com.example.data.SerialSf7AndTraceEngine
import com.example.services.PrintAndExportService
import com.example.services.ShareAndLabelService
import com.example.services.ThermalLabelPayload
import com.example.services.ThermalLabelSize
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.DriveAttachmentCardViewer
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.StatusBadge
import com.example.ui.components.ThermalLabelQuickDialog
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private enum class PackingDispatchTab(val label: String) {
    QUEUE("Dispatch Queue"),
    PACKING("Packing Lists"),
    CHALLAN("Challans & POD"),
    READINESS("QC & Materials")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackingDispatchScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val ibrLogs by viewModel.ibrLogs.collectAsStateWithLifecycle()
    val qaComplianceRecords by viewModel.qaComplianceRecords.collectAsStateWithLifecycle()
    val valveSerials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val allValveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()

    val fyShort = remember(selectedFy) { selectedFy.takeLast(5).ifBlank { "26-27" } }
    val isAdmin = session.isAdmin
    val canWrite = remember(session) { viewModel.canCurrentUserWrite("Packing & Dispatch") }
    val canModify = remember(session) { viewModel.canCurrentUserModify("Packing & Dispatch") }
    val canDelete = remember(session) { viewModel.canCurrentUserDelete("Packing & Dispatch") }
    val canCreateInvoice = remember(session) { isAdmin || viewModel.canCurrentUserWrite("Account Master") }

    var activeTab by remember { mutableStateOf(PackingDispatchTab.QUEUE) }
    var searchQuery by remember { mutableStateOf("") }
    var overdueOnly by remember { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf("ALL") }

    var showPackingDialog by remember { mutableStateOf(false) }
    var editingPacking by remember { mutableStateOf<DispatchRecord?>(null) }
    var showChallanDialog by remember { mutableStateOf(false) }
    var editingChallan by remember { mutableStateOf<DispatchRecord?>(null) }
    var thermalLabels by remember { mutableStateOf<List<ThermalLabelPayload>?>(null) }
    var podDialogDc by remember { mutableStateOf<DispatchRecord?>(null) }
    var podDateInput by remember { mutableStateOf("") }
    var podReceiverInput by remember { mutableStateOf("") }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection?.uppercase() ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        when (sub) {
            "QUEUE", "DISPATCH_QUEUE" -> activeTab = PackingDispatchTab.QUEUE
            "PACKING", "PACKING_LISTS" -> activeTab = PackingDispatchTab.PACKING
            "CHALLAN", "DELIVERY_CHALLAN", "POD" -> activeTab = PackingDispatchTab.CHALLAN
            "READINESS", "QC", "STOCK" -> activeTab = PackingDispatchTab.READINESS
        }
    }

    LaunchedEffect(activeTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = ErpDestination.PACKING_DISPATCH,
            subTab = activeTab.name,
            searchQuery = searchQuery
        )
    }

    val orders = remember(salesDocs) { salesDocs.filter { it.docType == "SALES_ORDER" } }
    val customers = remember(parties) {
        parties.filter { it.partyType in listOf("CUSTOMER", "BOTH", "LEAD") }
            .sortedBy { it.companyName.lowercase() }
    }
    val packings = remember(dispatches) {
        dispatches.filter { GvplSalesCatalog.effectiveDispatchType(it) == "PACKING" }
    }
    val challans = remember(dispatches) {
        dispatches.filter { GvplSalesCatalog.effectiveDispatchType(it) == "DELIVERY_CHALLAN" }
    }
    val prcPool = remember(allPrcs, prcs) { allPrcs.ifEmpty { prcs } }
    val dispatchPool = remember(allDispatches, dispatches) { allDispatches.ifEmpty { dispatches } }
    val salesPool = remember(allSalesDocs, salesDocs) { allSalesDocs.ifEmpty { salesDocs } }
    val qcPool = remember(allQcRecords, qcRecords) { allQcRecords.ifEmpty { qcRecords } }
    val serialPool = remember(allValveSerials, valveSerials) { allValveSerials.ifEmpty { valveSerials } }
    val soDispatchBuckets = remember(salesPool, allFinanceVouchers, prcPool, serialPool, qaComplianceRecords) {
        SerialSf7AndTraceEngine.computePendingSoDispatchBuckets(
            salesDocs = salesPool,
            financeVouchers = allFinanceVouchers,
            prcOrders = prcPool,
            valveSerials = serialPool,
            qaRecords = qaComplianceRecords
        )
    }

    val queueRows = remember(salesDocs, items, prcPool, qcPool, dispatchPool) {
        PackingDispatchEngine.computeDispatchQueueRows(
            salesDocs = salesDocs,
            items = items,
            prcs = prcPool,
            qcRecords = qcPool,
            dispatches = dispatchPool
        )
    }

    val packingMaterials = remember(items) { items.filter { it.itemType == "PACKING_MATERIAL" } }
    val fgReadiness = remember(items, qcPool, prcPool, dispatchPool) {
        items.filter { it.itemType == "FINISH_GOODS" || it.itemType == "SEMI_FINISH" }.map { fg ->
            val qcSummary = ErpValidation.computeFinalQcPassSummary(fg.itemName, qcPool, items)
            val dispQty = ErpValidation.computeConsumedQtyByItem(fg.itemName, dispatchPool, "DELIVERY_CHALLAN")
            val qcRem = (qcSummary.second - dispQty).coerceAtLeast(0.0)
            val unpacked = ErpValidation.computeUnpackedPrcBatches(fg.itemName, items, prcPool, dispatchPool)
                .sumOf { it.currentStock }
            Triple(fg, qcSummary.second to qcRem, unpacked)
        }
    }

    val q = searchQuery.trim().lowercase()

    val filteredQueue = remember(queueRows, overdueOnly, q) {
        queueRows.filter { row ->
            (!overdueOnly || ((row.dueDays ?: 0) < 0 && row.remainingToDispatch > 0.0)) &&
                (q.isBlank() ||
                    row.order.docNo.lowercase().contains(q) ||
                    row.order.customerName.lowercase().contains(q) ||
                    row.order.refNo.lowercase().contains(q) ||
                    row.line.itemName.lowercase().contains(q))
        }
    }

    val filteredPackings = remember(packings, statusFilter, q) {
        packings.filter { p ->
            (statusFilter == "ALL" || p.status.equals(statusFilter, true)) &&
                (q.isBlank() ||
                    p.dispatchNo.lowercase().contains(q) ||
                    p.customerName.lowercase().contains(q) ||
                    p.productName.lowercase().contains(q) ||
                    p.soNo.lowercase().contains(q))
        }
    }

    val filteredChallans = remember(challans, statusFilter, q) {
        challans.filter { dc ->
            val meta = PackingDispatchEngine.parseLogisticsMeta(dc.boxDetailsText)
            val matchesFilter = when (statusFilter) {
                "ALL" -> true
                "POD_PENDING" -> meta.podStatus != PodStatus.DELIVERED && !dc.status.equals("CANCELLED", true)
                "POD_DELIVERED" -> meta.podStatus == PodStatus.DELIVERED
                else -> dc.status.equals(statusFilter, true)
            }
            matchesFilter && (q.isBlank() ||
                dc.dispatchNo.lowercase().contains(q) ||
                dc.customerName.lowercase().contains(q) ||
                dc.soNo.lowercase().contains(q) ||
                dc.poNo.lowercase().contains(q) ||
                dc.lrNo.lowercase().contains(q) ||
                meta.ewayBillNo.lowercase().contains(q) ||
                meta.packingNo.lowercase().contains(q))
        }
    }

    val filteredReadiness = remember(fgReadiness, q) {
        fgReadiness.filter { (item, _, _) ->
            q.isBlank() ||
                item.itemName.lowercase().contains(q) ||
                item.itemCode.lowercase().contains(q)
        }
    }

    val openDispatchQty = remember(queueRows) { queueRows.sumOf { it.remainingToDispatch } }
    val overdueCount = remember(queueRows) { queueRows.count { (it.dueDays ?: 0) < 0 && it.remainingToDispatch > 0.0 } }
    val pendingPodCount = remember(challans) {
        challans.count {
            !it.status.equals("CANCELLED", true) &&
                PackingDispatchEngine.parseLogisticsMeta(it.boxDetailsText).podStatus != PodStatus.DELIVERED
        }
    }
    val unbilledCount = remember(challans, allFinanceVouchers) {
        challans.count {
            !it.status.equals("CANCELLED", true) &&
                PackingDispatchEngine.findLinkedInvoiceForChallan(it, allFinanceVouchers) == null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Header + Top Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Packing & Dispatch Control",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = t.textPrimary
                )
                Text(
                    "Dispatch Queue -> Final QC Packing -> Challan, E-Way & POD -> Tax Invoice",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textMeta
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { viewModel.navigateTo(ErpDestination.SALES, "ORDER") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pd_open_sales_orders_btn")
                ) {
                    Text("Sales Orders")
                }
                OutlinedButton(
                    onClick = {
                        val res = when (activeTab) {
                            PackingDispatchTab.QUEUE -> PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_Dispatch_Queue",
                                listOf("SO No", "Customer", "Item", "Ordered", "FG Stock", "QC Pass Rem", "Packed", "Dispatched", "Rem Dispatch", "Due Days"),
                                filteredQueue.map {
                                    listOf(it.order.docNo, it.order.customerName, it.line.itemName, "${it.orderedQty}", "${it.fgStockQty}", "${it.qcPassRemaining}", "${it.packedQtyForSo}", "${it.dispatchedQtyForSo}", "${it.remainingToDispatch}", "${it.dueDays ?: ""}")
                                }
                            )
                            PackingDispatchTab.PACKING -> PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_Packing_Lists",
                                listOf("Packing No", "Date", "SO No", "Customer", "Product", "Boxes", "Packed", "Dispatched", "Remaining", "Status"),
                                filteredPackings.map { p ->
                                    val cons = PackingDispatchEngine.computePackingSlipConsumption(p, dispatchPool)
                                    listOf(p.dispatchNo, p.dispatchDate, p.soNo, p.customerName, p.productName, "${p.boxCount}", "${p.totalQty}", "${cons.dispatchedQty}", "${cons.remainingQty}", p.status)
                                }
                            )
                            PackingDispatchTab.CHALLAN -> PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_Challans_POD",
                                listOf("DC No", "Date", "SO No", "Customer", "Transport", "Vehicle", "LR No", "E-Way Bill", "Qty", "POD Status", "POD Date", "Receiver", "Invoice", "Status"),
                                filteredChallans.map { dc ->
                                    val meta = PackingDispatchEngine.parseLogisticsMeta(dc.boxDetailsText)
                                    val inv = PackingDispatchEngine.findLinkedInvoiceForChallan(dc, allFinanceVouchers)
                                    listOf(dc.dispatchNo, dc.dispatchDate, dc.soNo, dc.customerName, dc.transportName, dc.vehicleNo, dc.lrNo, meta.ewayBillNo, "${dc.totalQty}", meta.podStatus.name, meta.podDate, meta.receivedBy, inv?.voucherNo ?: dc.invoiceNo, dc.status)
                                }
                            )
                            PackingDispatchTab.READINESS -> PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_Dispatch_Readiness",
                                listOf("Item Code", "Item Name", "FG Stock", "Final QC Pass", "QC Balance", "Unpacked Batch Qty"),
                                filteredReadiness.map { (fg, qcPair, unpacked) ->
                                    listOf(fg.itemCode, fg.itemName, "${fg.stockQty}", "${qcPair.first}", "${qcPair.second}", "$unpacked")
                                }
                            )
                        }
                        viewModel.showMessage(res.getOrElse { "Export failed" })
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pd_export_csv_btn")
                ) {
                    Icon(GvplIcons.ExportCsv, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
            }
        }

        // Primary Add Actions Row when user can write
        if (canWrite) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        editingPacking = null
                        showPackingDialog = true
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pd_new_packing_btn")
                ) {
                    Icon(GvplIcons.PlusAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Packing")
                }
                Button(
                    onClick = {
                        editingChallan = null
                        showChallanDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pd_new_challan_btn")
                ) {
                    Icon(GvplIcons.PlusAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Delivery Challan")
                }
            }
        }

        // KPI Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PdKpiPill("Open Queue", "${ErpFormatters.qty(openDispatchQty)} NOS", BadgeTone.INFO)
            PdKpiPill("Overdue SO", "$overdueCount Lines", if (overdueCount > 0) BadgeTone.DANGER else BadgeTone.SUCCESS)
            PdKpiPill("Pack Lists", "${packings.size}", BadgeTone.INFO)
            PdKpiPill("Pending POD", "$pendingPodCount", if (pendingPodCount > 0) BadgeTone.WARNING else BadgeTone.SUCCESS)
            PdKpiPill("Unbilled DC", "$unbilledCount", if (unbilledCount > 0) BadgeTone.WARNING else BadgeTone.SUCCESS)
        }

        // 4 Workspace Tabs
        FilterChipStrip(
            options = PackingDispatchTab.entries.map { tab ->
                val count = when (tab) {
                    PackingDispatchTab.QUEUE -> queueRows.size
                    PackingDispatchTab.PACKING -> packings.size
                    PackingDispatchTab.CHALLAN -> challans.size
                    PackingDispatchTab.READINESS -> fgReadiness.size
                }
                tab.name to "${tab.label} ($count)"
            },
            selectedKey = activeTab.name,
            onSelect = { key ->
                activeTab = PackingDispatchTab.valueOf(key)
                statusFilter = "ALL"
            },
            testTagPrefix = "pd"
        )

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search SO, Packing No, DC, LR, E-Way Bill, Customer...") },
            singleLine = true,
            leadingIcon = { Icon(GvplIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("pd_search_input")
        )

        // Secondary Tab Filters
        when (activeTab) {
            PackingDispatchTab.QUEUE -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !overdueOnly,
                        onClick = { overdueOnly = false },
                        label = { Text("All Open (${queueRows.size})") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = overdueOnly,
                        onClick = { overdueOnly = true },
                        label = { Text("Overdue Only ($overdueCount)") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
            PackingDispatchTab.PACKING -> {
                FilterChipStrip(
                    options = listOf(
                        "ALL" to "All",
                        "PACKING" to "Packing",
                        "PACKED" to "Packed",
                        "COMPLETED" to "Completed",
                        "CANCELLED" to "Cancelled"
                    ),
                    selectedKey = statusFilter,
                    onSelect = { statusFilter = it },
                    testTagPrefix = "pd_pk_filter"
                )
                Spacer(Modifier.height(6.dp))
            }
            PackingDispatchTab.CHALLAN -> {
                FilterChipStrip(
                    options = listOf(
                        "ALL" to "All",
                        "READY" to "Ready",
                        "DISPATCHED" to "Dispatched",
                        "POD_PENDING" to "POD Pending",
                        "POD_DELIVERED" to "POD Delivered",
                        "COMPLETED" to "Completed",
                        "CANCELLED" to "Cancelled"
                    ),
                    selectedKey = statusFilter,
                    onSelect = { statusFilter = it },
                    testTagPrefix = "pd_dc_filter"
                )
                Spacer(Modifier.height(6.dp))
            }
            PackingDispatchTab.READINESS -> Unit
        }

        // Main Workspace List
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                PackingDispatchTab.QUEUE -> {
                    if (soDispatchBuckets.isNotEmpty()) {
                        item(key = "so_5bucket_card") {
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("5-Bucket Pending SO Dispatch & Dossier Gate", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                        StatusBadge("${soDispatchBuckets.size} SOs", BadgeTone.INFO)
                                    }
                                    soDispatchBuckets.take(12).forEach { b ->
                                        val soDoc = salesPool.firstOrNull { it.id == b.soId }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, t.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text("${b.soNo} | ${b.customerName}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                                                        Text("Del: ${b.deliveryDate.ifBlank { "-" }} | FG Ready Serials: ${b.fgAvailableSerialCount}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                                    }
                                                    if (b.isIbrOrder) {
                                                        StatusBadge("IBR", BadgeTone.WARNING)
                                                    }
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    MetricPill("Order", ErpFormatters.qty(b.orderQty), modifier = Modifier.weight(1f))
                                                    MetricPill("Invoiced", ErpFormatters.qty(b.invoicedQty), t.successInk, Modifier.weight(1f))
                                                    MetricPill("WIP", ErpFormatters.qty(b.inProcessQty), t.accentPrimary, Modifier.weight(1f))
                                                    MetricPill("Close-Short", ErpFormatters.qty(b.closeShortQty), t.textMeta, Modifier.weight(1f))
                                                    MetricPill("Due", ErpFormatters.qty(b.dueQty), if (b.dueQty > 0.0) t.warningInk else t.successInk, Modifier.weight(1f))
                                                }
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    StatusBadge(if (b.dossierReady) "Dossier Ready" else "Dossier Pending", if (b.dossierReady) BadgeTone.SUCCESS else BadgeTone.DANGER)
                                                    b.dossierMissing.forEach { miss ->
                                                        StatusBadge("Missing: $miss", BadgeTone.WARNING)
                                                    }
                                                    StatusBadge(b.approvalState, if (b.approvalState == "PENDING_APPROVAL") BadgeTone.WARNING else BadgeTone.INFO)
                                                }
                                                if (canModify && soDoc != null && b.dueQty > 0.0) {
                                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                                        OutlinedButton(
                                                            onClick = {
                                                                viewModel.requestConfirm(
                                                                    title = "Short-Close Remaining SO Qty?",
                                                                    message = "Short-close ${ErpFormatters.qty(b.dueQty)} remaining qty on ${b.soNo}?",
                                                                    confirmLabel = "Short Close",
                                                                    cancelLabel = "Cancel",
                                                                    tone = com.example.viewmodel.ConfirmTone.DANGER,
                                                                    onConfirm = {
                                                                        val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(soDoc)
                                                                        val nextClose = maxOf(gov.closeShortQty, (b.orderQty - b.invoicedQty).coerceAtLeast(0.0))
                                                                        val nextTerms = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                                                                            soDoc.termsAndConditions,
                                                                            gov.copy(closeShortQty = nextClose)
                                                                        )
                                                                        viewModel.saveSalesDoc(soDoc.copy(status = "SHORT_CLOSED", termsAndConditions = nextTerms))
                                                                    }
                                                                )
                                                            },
                                                            modifier = Modifier.heightIn(min = 48.dp).testTag("pd_short_close_${b.soNo}")
                                                        ) {
                                                            Text("Short-Close (${ErpFormatters.qty(b.dueQty)})")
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
                    if (filteredQueue.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "Dispatch Queue Clear",
                                subtitle = "No open Sales Order lines awaiting packing or delivery challan."
                            )
                        }
                    } else {
                        itemsIndexed(filteredQueue, key = { idx, r -> "q_${idx}_${r.order.id}_${r.lineIndex}" }) { _, r ->
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${r.order.docNo} | ${r.order.customerName}", fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text(r.line.itemName, style = MaterialTheme.typography.bodyMedium, color = t.accentPrimary)
                                            if (r.order.refNo.isNotBlank() || r.effectiveDeliveryDate.isNotBlank()) {
                                                Text(
                                                    "PO: ${r.order.refNo.ifBlank { "-" }} | Del Date: ${r.effectiveDeliveryDate.ifBlank { "-" }}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t.textMeta
                                                )
                                            }
                                        }
                                        when (r.dueStatus) {
                                            SalesDueStatus.OVERDUE -> StatusBadge("OVERDUE ${-(r.dueDays ?: 0)}d", BadgeTone.DANGER)
                                            SalesDueStatus.DUE_TODAY -> StatusBadge("DUE TODAY", BadgeTone.WARNING)
                                            SalesDueStatus.UPCOMING -> StatusBadge("Due ${r.dueDays}d", BadgeTone.SUCCESS)
                                            SalesDueStatus.NONE -> Unit
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MetricPill("Ordered", ErpFormatters.qty(r.orderedQty), modifier = Modifier.weight(1f))
                                        MetricPill("FG Stock", ErpFormatters.qty(r.fgStockQty), if (r.fgStockQty > 0) t.successInk else t.dangerInk, Modifier.weight(1f))
                                        MetricPill("QC Pass", ErpFormatters.qty(r.qcPassRemaining), if (r.qcPassRemaining > 0) t.successInk else t.dangerInk, Modifier.weight(1f))
                                        MetricPill("Rem Disp", ErpFormatters.qty(r.remainingToDispatch), t.warningInk, Modifier.weight(1f))
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        StatusBadge("Packed: ${ErpFormatters.qty(r.packedQtyForSo)}", BadgeTone.INFO)
                                        StatusBadge("Dispatched: ${ErpFormatters.qty(r.dispatchedQtyForSo)}", BadgeTone.SUCCESS)
                                        StatusBadge("Unpacked Batch: ${ErpFormatters.qty(r.unpackedBatchStock)}", if (r.unpackedBatchStock > 0) BadgeTone.INFO else BadgeTone.NEUTRAL)
                                    }
                                    if (canWrite) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                enabled = r.canPackNow,
                                                onClick = {
                                                    val prefill = PackingDispatchEngine.buildPackingPrefillFromQueueRow(r, items, prcPool, dispatchPool, bomDefinitions)
                                                    editingPacking = prefill.copy(
                                                        dispatchNo = GvplSalesCatalog.nextDispatchDocNo("PP", fyShort, dispatchPool)
                                                    )
                                                    showPackingDialog = true
                                                },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pd_pack_rem_${r.order.docNo}_${r.lineIndex}")
                                            ) {
                                                Text("Pack Rem (${ErpFormatters.qty(r.remainingToPack)})")
                                            }
                                            Button(
                                                enabled = r.canDispatchNow,
                                                onClick = {
                                                    val plan = PackingDispatchEngine.buildChallanPrefillFromSoRemaining(
                                                        so = r.order,
                                                        dispatches = dispatchPool,
                                                        items = items,
                                                        prcs = prcPool,
                                                        bomDefinitions = bomDefinitions
                                                    )
                                                    if (plan.lines.isEmpty()) {
                                                        viewModel.showMessage("Sales Order ${r.order.docNo} has 0 remaining undispatched quantity.")
                                                    } else {
                                                        val cust = customers.firstOrNull { it.companyName.equals(r.order.customerName, true) }
                                                        editingChallan = DispatchRecord(
                                                            recordType = "DELIVERY_CHALLAN",
                                                            dispatchNo = GvplSalesCatalog.nextDispatchDocNo("DC", fyShort, dispatchPool),
                                                            dispatchDate = GvplSalesCatalog.todayIso(),
                                                            targetDate = r.effectiveDeliveryDate,
                                                            soNo = r.order.docNo,
                                                            prcNo = plan.batches.firstOrNull()?.batchNo.orEmpty(),
                                                            customerName = r.order.customerName,
                                                            customerGstin = cust?.gstin ?: r.order.customerGstin,
                                                            poNo = r.order.refNo,
                                                            poDate = r.order.refDate,
                                                            shipTo = cust?.let { c ->
                                                                listOfNotNull(c.address.takeIf { it.isNotBlank() }, c.city.takeIf { it.isNotBlank() }).joinToString(", ")
                                                            }.orEmpty(),
                                                            productName = plan.lines.firstOrNull()?.itemName ?: r.line.itemName,
                                                            packingStandard = plan.packingStandard,
                                                            packingMaterial = plan.packingMaterial,
                                                            qtyPerBox = plan.qtyPerBox,
                                                            totalQty = plan.remainingTotalQty,
                                                            boxCount = plan.boxCount.coerceAtLeast(1),
                                                            netWeightKg = plan.netWeightKg,
                                                            grossWeightKg = plan.grossWeightKg,
                                                            itemsJson = GvplSalesCatalog.serializeSalesLines(plan.lines),
                                                            batchDetailsJson = GvplSalesCatalog.serializeChallanBatches(plan.batches),
                                                            status = "READY",
                                                            remark = "Remaining dispatch from ${r.order.docNo}"
                                                        )
                                                        showChallanDialog = true
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pd_dispatch_so_${r.order.docNo}_${r.lineIndex}")
                                            ) {
                                                Text("Dispatch")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                PackingDispatchTab.PACKING -> {
                    if (filteredPackings.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Packing Lists Found",
                                subtitle = "Create a Packing Entry against an open Sales Order or FG store batch stock.",
                                actionLabel = if (canWrite) "New Packing" else null,
                                onAction = if (canWrite) ({ editingPacking = null; showPackingDialog = true }) else null
                            )
                        }
                    } else {
                        itemsIndexed(filteredPackings, key = { idx, p -> "pk_${idx}_${p.id.ifBlank { p.dispatchNo }}" }) { _, pk ->
                            val cons = remember(pk, dispatchPool) {
                                PackingDispatchEngine.computePackingSlipConsumption(pk, dispatchPool)
                            }
                            val pkClosed = SalesValidation.isClosedDispatchStatus("PACKING", pk.status)
                            val pkLocked = pkClosed && !isAdmin
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${pk.dispatchNo} | ${pk.dispatchDate}", fontWeight = FontWeight.Bold, style = MonoCodeStyle, color = t.accentPrimary)
                                            Text(pk.productName.ifBlank { pk.customerName }, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                            Text("${pk.customerName}${if (pk.soNo.isNotBlank()) " | SO: ${pk.soNo}" else ""}", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusBadge(pk.status)
                                            if (cons.remainingQty <= 0.001 && pk.totalQty > 0.0) {
                                                StatusBadge("FULLY DISPATCHED", BadgeTone.SUCCESS)
                                            }
                                            if (pkClosed) {
                                                StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO)
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MetricPill("Boxes", "${pk.boxCount}", modifier = Modifier.weight(0.8f))
                                        MetricPill("Packed", ErpFormatters.qty(pk.totalQty), t.accentPrimary, Modifier.weight(1f))
                                        MetricPill("Dispatched", ErpFormatters.qty(cons.dispatchedQty), t.successInk, Modifier.weight(1f))
                                        MetricPill("Remaining", ErpFormatters.qty(cons.remainingQty), if (cons.remainingQty > 0) t.warningInk else t.textMeta, Modifier.weight(1f))
                                    }
                                    if (cons.linkedChallanNos.isNotEmpty()) {
                                        KeyValueLine("Linked Challans", cons.linkedChallanNos.joinToString(", "))
                                    }
                                    AdaptiveRowActions(
                                        menuTag = "pd_pk_actions_${pk.id}",
                                        actions = buildList {
                                            if (canWrite) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_pk_to_dc_${pk.dispatchNo}",
                                                        label = if (cons.remainingQty > 0.001) "Create DC" else "Dispatched",
                                                        tone = RowActionTone.PRIMARY,
                                                        enabled = cons.remainingQty > 0.001 && !pk.status.equals("CANCELLED", true),
                                                        testTag = "pd_pk_to_dc_${pk.dispatchNo}",
                                                        onClick = {
                                                            val res = PackingDispatchEngine.buildChallanPrefillFromPacking(
                                                                packing = pk,
                                                                allDispatches = dispatchPool,
                                                                allSalesDocs = salesPool,
                                                                items = items,
                                                                prcs = prcPool
                                                            )
                                                            val cleanCust = if (pk.customerName == "FG Store Stock" || pk.customerName == "SELF STOCK") {
                                                                res.prefill.customerName
                                                            } else {
                                                                pk.customerName
                                                            }
                                                            val matchedCust = customers.firstOrNull { it.companyName.equals(cleanCust, true) }
                                                            editingChallan = res.prefill.copy(
                                                                dispatchNo = GvplSalesCatalog.nextDispatchDocNo("DC", fyShort, dispatchPool),
                                                                customerName = if (cleanCust == "FG Store Stock" || cleanCust == "SELF STOCK") "" else cleanCust,
                                                                customerGstin = matchedCust?.gstin ?: res.prefill.customerGstin,
                                                                shipTo = matchedCust?.let { c ->
                                                                    listOfNotNull(c.address.takeIf { it.isNotBlank() }, c.city.takeIf { it.isNotBlank() }).joinToString(", ")
                                                                } ?: res.prefill.shipTo
                                                            )
                                                            showChallanDialog = true
                                                        }
                                                    )
                                                )
                                            }
                                            add(
                                                ErpRowAction(
                                                    id = "pd_pk_print_${pk.dispatchNo}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    testTag = "pd_pk_print_${pk.dispatchNo}",
                                                    onClick = {
                                                        val matchedCust = customers.firstOrNull { it.companyName.equals(pk.customerName, true) }
                                                        val html = PrintAndExportService.buildPackingDispatchHtml(company ?: CompanyInfo(), pk, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Packing List ${pk.dispatchNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "pd_pk_labels_${pk.id}",
                                                    label = "Box Labels",
                                                    onClick = {
                                                        val boxes = pk.boxCount.coerceIn(1, 50)
                                                        thermalLabels = (1..boxes).map { idx ->
                                                            ThermalLabelPayload(
                                                                title = pk.productName.ifBlank { pk.customerName },
                                                                code = "${pk.dispatchNo}-B$idx",
                                                                subtitle = "Customer: ${pk.customerName} | SO: ${pk.soNo.ifBlank { "-" }}",
                                                                heatOrBatch = "Box $idx of $boxes",
                                                                qtyOrSpec = "Qty/Box: ${ErpFormatters.qty(pk.qtyPerBox)} | Total: ${ErpFormatters.qty(pk.totalQty)}",
                                                                dateText = pk.dispatchDate,
                                                                footerNote = "GVPL PACKING BOX LABEL"
                                                            )
                                                        }
                                                    }
                                                )
                                            )
                                            if (canModify && !pkLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_pk_edit_${pk.id}",
                                                        label = "Edit Packing",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_pk_edit_${pk.id}",
                                                        onClick = { editingPacking = pk; showPackingDialog = true }
                                                    )
                                                )
                                            }
                                            if (canModify && pk.status != "PACKING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_pk_rev_${pk.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_pk_rev_${pk.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("dispatches", pk.id, pk.dispatchNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !pkLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_pk_del_${pk.id}",
                                                        label = "Delete Packing",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_pk_del_${pk.id}",
                                                        onClick = { viewModel.deleteDispatchWithReversal(pk) }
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

                PackingDispatchTab.CHALLAN -> {
                    if (filteredChallans.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Delivery Challans Found",
                                subtitle = "Create a Delivery Challan from Dispatch Queue or Packing Lists.",
                                actionLabel = if (canWrite) "New Delivery Challan" else null,
                                onAction = if (canWrite) ({ editingChallan = null; showChallanDialog = true }) else null
                            )
                        }
                    } else {
                        itemsIndexed(filteredChallans, key = { idx, c -> "dc_${idx}_${c.id.ifBlank { c.dispatchNo }}" }) { _, dc ->
                            val matchedCust = customers.firstOrNull { it.companyName.equals(dc.customerName, true) }
                            val dcLines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)
                            val meta = remember(dc.boxDetailsText) { PackingDispatchEngine.parseLogisticsMeta(dc.boxDetailsText) }
                            val linkedInv = remember(dc, allFinanceVouchers) {
                                PackingDispatchEngine.findLinkedInvoiceForChallan(dc, allFinanceVouchers)
                            }
                            val invNo = linkedInv?.voucherNo ?: dc.invoiceNo
                            val dcClosed = SalesValidation.isClosedDispatchStatus("DELIVERY_CHALLAN", dc.status) ||
                                meta.podStatus == PodStatus.DELIVERED ||
                                invNo.isNotBlank()
                            val dcLocked = dcClosed && !isAdmin

                            val dcIbrLogs = remember(dc.customerName, dc.soNo, ibrLogs) {
                                ibrLogs.filter { l ->
                                    if (dc.soNo.isNotBlank()) l.orderNo.equals(dc.soNo, true)
                                    else l.clientName.equals(dc.customerName, true)
                                }
                            }
                            val isIbrDc = remember(dc, dcIbrLogs, items, salesPool, ibrLogs) {
                                dcIbrLogs.isNotEmpty() || IbrEngine.isDispatchChallanIbr(dc, items, salesPool, ibrLogs)
                            }

                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${dc.dispatchNo} | ${dc.dispatchDate}", fontWeight = FontWeight.Bold, style = MonoCodeStyle, color = t.accentPrimary)
                                            Text(dc.customerName, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                            Text(
                                                listOfNotNull(
                                                    dc.soNo.takeIf { it.isNotBlank() }?.let { "SO: $it" },
                                                    dc.poNo.takeIf { it.isNotBlank() }?.let { "PO: $it" },
                                                    meta.packingNo.takeIf { it.isNotBlank() }?.let { "Pack: $it" }
                                                ).joinToString(" | ").ifBlank { "Direct Dispatch" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusBadge(dc.status)
                                            StatusBadge(
                                                "POD: ${meta.podStatus.name}",
                                                when (meta.podStatus) {
                                                    PodStatus.DELIVERED -> BadgeTone.SUCCESS
                                                    PodStatus.IN_TRANSIT -> BadgeTone.INFO
                                                    PodStatus.PENDING -> BadgeTone.WARNING
                                                }
                                            )
                                        }
                                    }

                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        StatusBadge("${ErpFormatters.qty(dc.totalQty)} NOS | ${dc.boxCount} Box", BadgeTone.INFO)
                                        if (meta.ewayBillNo.isNotBlank()) StatusBadge("EWB: ${meta.ewayBillNo}", BadgeTone.INFO)
                                        if (invNo.isNotBlank()) StatusBadge("Inv: $invNo", BadgeTone.SUCCESS)
                                        if (dcClosed) StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.NEUTRAL)
                                    }

                                    dcLines.take(2).forEach { ln ->
                                        Text("- ${ln.itemName} (${ErpFormatters.qty(ln.qty)} ${ln.uom})", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                    if (dc.transportName.isNotBlank() || dc.vehicleNo.isNotBlank() || dc.lrNo.isNotBlank()) {
                                        KeyValueLine(
                                            "Transport / Veh / LR",
                                            "${dc.transportName.ifBlank { "-" }} | ${dc.vehicleNo.ifBlank { "-" }} | LR ${dc.lrNo.ifBlank { "-" }}${if (meta.lrDate.isNotBlank()) " (${meta.lrDate})" else ""}"
                                        )
                                    }
                                    if (meta.podStatus == PodStatus.DELIVERED && (meta.podDate.isNotBlank() || meta.receivedBy.isNotBlank())) {
                                        KeyValueLine("POD Delivered", "${meta.podDate.ifBlank { "-" }} | Recv: ${meta.receivedBy.ifBlank { "-" }}")
                                    }
                                    if (dc.photoProofDataUrl.isNotBlank()) {
                                        DriveAttachmentCardViewer(
                                            value = dc.photoProofDataUrl,
                                            onOpenError = { viewModel.showMessage(it) }
                                        )
                                    }

                                    AdaptiveRowActions(
                                        menuTag = "pd_dc_actions_${dc.id}",
                                        actions = buildList {
                                            if (canModify && meta.podStatus != PodStatus.DELIVERED && !dc.status.equals("CANCELLED", true)) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_mark_pod_${dc.dispatchNo}",
                                                        label = "Mark POD",
                                                        testTag = "pd_mark_pod_${dc.dispatchNo}",
                                                        onClick = {
                                                            podDialogDc = dc
                                                            podDateInput = meta.podDate.ifBlank { GvplSalesCatalog.todayIso() }
                                                            podReceiverInput = meta.receivedBy
                                                        }
                                                    )
                                                )
                                            }
                                            if (invNo.isBlank() && !dc.status.equals("CANCELLED", true) && canCreateInvoice) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_create_inv_${dc.dispatchNo}",
                                                        label = "Create Tax Invoice",
                                                        tone = RowActionTone.PRIMARY,
                                                        testTag = "pd_create_inv_${dc.dispatchNo}",
                                                        onClick = { viewModel.createSalesInvoiceFromChallan(dc) }
                                                    )
                                                )
                                            }
                                            if (isIbrDc && viewModel.canCurrentUserAccessIbrWrite()) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_dc_ibr_${dc.id}",
                                                        label = "MTC Custody",
                                                        onClick = {
                                                            viewModel.navigateToIbr(
                                                                IbrPrefillDraft(
                                                                    subTab = IbrSubTab.DISPATCH,
                                                                    sourceModule = "PACKING_DISPATCH",
                                                                    clientName = dc.customerName,
                                                                    orderNo = dc.soNo
                                                                )
                                                            )
                                                        }
                                                    )
                                                )
                                            }
                                            add(
                                                ErpRowAction(
                                                    id = "pd_dc_print_${dc.dispatchNo}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    testTag = "pd_dc_print_${dc.dispatchNo}",
                                                    onClick = {
                                                        val html = PrintAndExportService.buildDeliveryChallanHtml(company ?: CompanyInfo(), dc, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Delivery Challan ${dc.dispatchNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "pd_dc_label_${dc.id}",
                                                    label = "Box Label",
                                                    onClick = {
                                                        thermalLabels = listOf(
                                                            ThermalLabelPayload(
                                                                title = dc.customerName,
                                                                code = dc.dispatchNo,
                                                                subtitle = "SO: ${dc.soNo.ifBlank { "-" }} | PO: ${dc.poNo.ifBlank { "-" }}",
                                                                heatOrBatch = dc.transportName.ifBlank { "DISPATCH" },
                                                                qtyOrSpec = "${ErpFormatters.qty(dc.totalQty)} NOS | ${dc.boxCount} Box | Veh: ${dc.vehicleNo.ifBlank { "-" }}",
                                                                dateText = dc.dispatchDate,
                                                                footerNote = "GVPL DISPATCH CHALLAN LABEL"
                                                            )
                                                        )
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "pd_dc_wa_${dc.id}",
                                                    label = "WhatsApp",
                                                    onClick = {
                                                        val msg = "GHANSHYAM VALVES PVT LTD - DISPATCH UPDATE\nDC No: ${dc.dispatchNo} | Date: ${dc.dispatchDate}\nCustomer: ${dc.customerName}\nSO: ${dc.soNo.ifBlank { "-" }} | Qty: ${ErpFormatters.qty(dc.totalQty)} (${dc.boxCount} Box)\nTransport: ${dc.transportName.ifBlank { "-" }} | Vehicle: ${dc.vehicleNo.ifBlank { "-" }} | LR: ${dc.lrNo.ifBlank { "-" }}\nE-Way Bill: ${meta.ewayBillNo.ifBlank { "-" }}"
                                                        ShareAndLabelService.shareViaWhatsApp(context, matchedCust?.mobile.orEmpty(), msg)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "pd_dc_email_${dc.id}",
                                                    label = "Email",
                                                    onClick = {
                                                        val body = "Dear ${dc.customerName},\n\nYour shipment under Delivery Challan ${dc.dispatchNo} dated ${dc.dispatchDate} has been dispatched.\nSO No: ${dc.soNo.ifBlank { "-" }}\nTotal Qty: ${ErpFormatters.qty(dc.totalQty)} (${dc.boxCount} Boxes)\nTransport / Vehicle / LR: ${dc.transportName.ifBlank { "-" }} / ${dc.vehicleNo.ifBlank { "-" }} / ${dc.lrNo.ifBlank { "-" }}\nE-Way Bill: ${meta.ewayBillNo.ifBlank { "-" }}\n\nRegards,\nGhanshyam Valves Private Limited"
                                                        ShareAndLabelService.shareViaEmail(context, matchedCust?.email.orEmpty(), "Dispatch Advice ${dc.dispatchNo} - GVPL", body)
                                                    }
                                                )
                                            )
                                            if (canModify && !dcLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_dc_edit_${dc.id}",
                                                        label = "Edit Challan",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_dc_edit_${dc.id}",
                                                        onClick = { editingChallan = dc; showChallanDialog = true }
                                                    )
                                                )
                                            }
                                            if (canModify && dc.status != "PACKING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_dc_rev_${dc.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_dc_rev_${dc.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("dispatches", dc.id, dc.dispatchNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !dcLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pd_dc_del_${dc.id}",
                                                        label = "Delete Challan",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
                                                        testTag = "pd_dc_del_${dc.id}",
                                                        onClick = { viewModel.deleteDispatchWithReversal(dc) }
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

                PackingDispatchTab.READINESS -> {
                    if (packingMaterials.isNotEmpty()) {
                        item {
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Packing Material Stock (Crates, Boxes, End Caps & Labels)", fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    packingMaterials.forEach { pm ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(pm.itemName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Text("Min: ${ErpFormatters.qty(pm.minStockQty)} ${pm.uom}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                            }
                                            StatusBadge(
                                                "${ErpFormatters.qty(pm.stockQty)} ${pm.uom}",
                                                if (pm.stockQty <= pm.minStockQty) BadgeTone.DANGER else BadgeTone.SUCCESS
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (filteredReadiness.isEmpty()) {
                        item { EmptyStateCard("No Finish Goods Items", "Add Finish Goods items to monitor Final QC Pass and unpacked batch availability.") }
                    } else {
                        items(filteredReadiness, key = { (fg, _, _) -> "rd_${fg.id.ifBlank { fg.itemName }}" }) { (fg, qcPair, unpacked) ->
                            val (qcPassTotal, qcRem) = qcPair
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(fg.itemName, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text("${fg.itemCode.ifBlank { "FG" }} | Packing: ${fg.packingType.ifBlank { "Standard" }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                        }
                                        StatusBadge(
                                            if (fg.stockQty > 0 && qcRem > 0) "DISPATCH READY" else "QC / STOCK HOLD",
                                            if (fg.stockQty > 0 && qcRem > 0) BadgeTone.SUCCESS else BadgeTone.WARNING
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MetricPill("FG Stock", ErpFormatters.qty(fg.stockQty), if (fg.stockQty > 0) t.successInk else t.dangerInk, Modifier.weight(1f))
                                        MetricPill("QC Pass", ErpFormatters.qty(qcPassTotal), t.accentPrimary, Modifier.weight(1f))
                                        MetricPill("QC Bal", ErpFormatters.qty(qcRem), if (qcRem > 0) t.successInk else t.dangerInk, Modifier.weight(1f))
                                        MetricPill("Unpacked", ErpFormatters.qty(unpacked), if (unpacked > 0) t.accentPrimary else t.textMeta, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    podDialogDc?.let { dc ->
        AlertDialog(
            onDismissRequest = { podDialogDc = null },
            title = { Text("Confirm POD Delivery — ${dc.dispatchNo}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Record Proof of Delivery date and consignee receiver name. Once marked DELIVERED, edits are locked for non-Admin users.")
                    ErpTextField(
                        value = podDateInput,
                        onValueChange = { podDateInput = it },
                        label = "POD Delivery Date *",
                        placeholder = "yyyy-MM-dd",
                        modifier = Modifier.testTag("pd_pod_date_input")
                    )
                    ErpTextField(
                        value = podReceiverInput,
                        onValueChange = { podReceiverInput = it },
                        label = "Receiver Name *",
                        placeholder = "Consignee / Store keeper",
                        modifier = Modifier.testTag("pd_pod_receiver_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.markDispatchDeliveredPod(dc, podDateInput, podReceiverInput)
                        podDialogDc = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pd_pod_confirm_btn")
                ) { Text("Mark Delivered") }
            },
            dismissButton = {
                TextButton(
                    onClick = { podDialogDc = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    thermalLabels?.let { payloads ->
        ThermalLabelQuickDialog(
            labels = payloads,
            defaultSize = ThermalLabelSize.BOX_100X50,
            onDismiss = { thermalLabels = null }
        )
    }

    if (showPackingDialog) {
        SalesPackingFormDialog(
            initial = editingPacking,
            allDispatches = dispatchPool,
            items = items,
            prcs = prcPool,
            salesOrders = orders,
            bomDefinitions = bomDefinitions,
            allConfigs = configMasters,
            qcRecords = qcPool,
            allFinanceVouchers = allFinanceVouchers,
            isAdmin = isAdmin,
            fyShort = fyShort,
            onSave = { rec ->
                viewModel.saveDispatch(rec, syncStockAndOrder = false)
                showPackingDialog = false
            },
            onDismiss = { showPackingDialog = false }
        )
    }

    if (showChallanDialog) {
        DeliveryChallanFormDialog(
            viewModel = viewModel,
            initial = editingChallan,
            allDispatches = dispatchPool,
            salesOrders = orders,
            customers = customers,
            items = items,
            allPrcs = prcPool,
            bomDefinitions = bomDefinitions,
            allConfigs = configMasters,
            allParties = parties,
            qcRecords = qcPool,
            qaComplianceRecords = qaComplianceRecords,
            valveSerials = valveSerials,
            companyName = company?.companyName?.ifBlank { "Ghanshyam Valves Pvt. Ltd." } ?: "Ghanshyam Valves Pvt. Ltd.",
            allFinanceVouchers = allFinanceVouchers,
            isAdmin = isAdmin,
            fyShort = fyShort,
            onSaveConfig = viewModel::saveConfigMaster,
            onSaveItem = viewModel::saveItem,
            onSaveParty = viewModel::saveParty,
            onSave = { rec ->
                viewModel.saveDispatch(rec, syncStockAndOrder = true)
                showChallanDialog = false
            },
            onDismiss = { showChallanDialog = false }
        )
    }
}

@Composable
private fun PdKpiPill(label: String, value: String, tone: BadgeTone) {
    val t = LocalGvplTheme.current
    Surface(
        color = t.cardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, t.border)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
            Spacer(Modifier.height(2.dp))
            StatusBadge(value, tone)
        }
    }
}
