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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ApprovalStateValues
import com.example.data.CompanyInfo
import com.example.data.DispatchRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.GvplSalesCatalog
import com.example.data.GvplPurchaseCatalog
import com.example.data.IbrEngine
import com.example.data.IbrPrefillDraft
import com.example.data.IbrSubTab
import com.example.data.PackingDispatchEngine
import com.example.data.PodStatus
import com.example.data.PrcRecord
import com.example.data.ProductionCatalog
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.SalesDocRecord
import com.example.data.SalesDueStatus
import com.example.data.SalesFeasibilityEngine
import com.example.data.SalesValidation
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
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.StatusBadge
import com.example.ui.components.ThermalLabelQuickDialog
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

private enum class SalesSuiteTab(val label: String) {
    ENQUIRY("Sales Enquiry"),
    QUOTATION("Sales Quotation"),
    ORDER("Sales Order"),
    PACKING("Packing"),
    CHALLAN("Delivery Challan"),
    MONITORING("Order Monitoring"),
    CRM_FOLLOWUP("CRM Pipeline"),
    WARRANTY_SERVICE("Warranty & AMC")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesSuiteScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    var thermalLabels by remember { mutableStateOf<List<ThermalLabelPayload>?>(null) }
    val allItems by viewModel.items.collectAsStateWithLifecycle()
    val allParties by viewModel.parties.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val downtimeRecords by viewModel.machineDowntime.collectAsStateWithLifecycle()
    val allConfigs by viewModel.configMasters.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val crmServiceRecords by viewModel.crmServiceRecords.collectAsStateWithLifecycle()
    val valveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val qaComplianceRecords by viewModel.qaComplianceRecords.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    var cockpitDossier by remember { mutableStateOf<com.example.data.SalesOrder360Dossier?>(null) }
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSalesPrefill by viewModel.pendingSalesPrefill.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val ibrLogs by viewModel.ibrLogs.collectAsStateWithLifecycle()
    val allBoms by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    var crmAddTrigger by remember { mutableStateOf(0) }

    val fyShort = remember(selectedFy) { selectedFy.takeLast(5).ifBlank { "26-27" } }
    val isAdmin = session.isAdmin
    val canWrite = viewModel.canCurrentUserWrite("Packing & Dispatch")
    val canModify = viewModel.canCurrentUserModify("Packing & Dispatch")
    val canDelete = viewModel.canCurrentUserDelete("Packing & Dispatch")
    val actorName = session.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"

    val customers = remember(allParties) {
        allParties.filter { it.partyType in listOf("CUSTOMER", "BOTH", "LEAD") }.sortedBy { it.companyName.lowercase() }
    }
    val enquiries = remember(salesDocs) { salesDocs.filter { it.docType == "ENQUIRY" } }
    val quotations = remember(salesDocs) { salesDocs.filter { it.docType == "QUOTATION" } }
    val orders = remember(salesDocs) { salesDocs.filter { it.docType == "SALES_ORDER" } }
    val packingList = remember(dispatches) { dispatches.filter { GvplSalesCatalog.effectiveDispatchType(it) == "PACKING" } }
    val challanList = remember(dispatches) { dispatches.filter { GvplSalesCatalog.effectiveDispatchType(it) == "DELIVERY_CHALLAN" } }

    val monitorLines = remember(orders, allItems, allPrcs, allDispatches, dispatches) {
        val dispPool = allDispatches.ifEmpty { dispatches }
        GvplSalesCatalog.buildOrderMonitorLines(orders, allItems, allPrcs, dispPool)
    }

    var activeTab by remember { mutableStateOf(SalesSuiteTab.ENQUIRY) }
    var searchQuery by remember { mutableStateOf("") }
    var enquirySubTab by remember { mutableStateOf("PENDING") }
    var quoteSubTab by remember { mutableStateOf("PENDING") }
    var orderSubTab by remember { mutableStateOf("PENDING") }
    var packingSubTab by remember { mutableStateOf("PACKED") }
    var monitorOnlyOverdue by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab, enquirySubTab, quoteSubTab, orderSubTab, packingSubTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.SALES,
            subTab = activeTab.name,
            searchQuery = searchQuery
        )
    }

    var editingDocType by remember { mutableStateOf<String?>(null) }
    var editingSalesDoc by remember { mutableStateOf<SalesDocRecord?>(null) }
    var prefillSourceDoc by remember { mutableStateOf<SalesDocRecord?>(null) }
    var showPackingDialog by remember { mutableStateOf(false) }
    var editingPacking by remember { mutableStateOf<DispatchRecord?>(null) }
    var showChallanDialog by remember { mutableStateOf(false) }
    var editingChallan by remember { mutableStateOf<DispatchRecord?>(null) }
    var pendingApprovalQuoteForSo by remember { mutableStateOf<SalesDocRecord?>(null) }
    var podDialogDc by remember { mutableStateOf<DispatchRecord?>(null) }
    var podDateInput by remember { mutableStateOf("") }
    var podReceiverInput by remember { mutableStateOf("") }
    val canCreateInvoice = remember(session) { isAdmin || viewModel.canCurrentUserWrite("Account Master") }

    val q = searchQuery.trim().lowercase()

    val openSalesEditor: (String, SalesDocRecord?, SalesDocRecord?) -> Unit = { type, edit, source ->
        editingDocType = type
        editingSalesDoc = edit
        prefillSourceDoc = source
    }

    LaunchedEffect(pendingSalesPrefill) {
        val src = pendingSalesPrefill ?: return@LaunchedEffect
        viewModel.consumeSalesPrefill()
        activeTab = SalesSuiteTab.QUOTATION
        openSalesEditor("QUOTATION", null, src)
    }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection?.uppercase() ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        when (sub) {
            "ENQUIRY" -> activeTab = SalesSuiteTab.ENQUIRY
            "QUOTATION" -> activeTab = SalesSuiteTab.QUOTATION
            "ORDER" -> activeTab = SalesSuiteTab.ORDER
            "PACKING", "PACKING_DISPATCH" -> activeTab = SalesSuiteTab.PACKING
            "CHALLAN", "DELIVERY_CHALLAN" -> activeTab = SalesSuiteTab.CHALLAN
            "MONITORING" -> activeTab = SalesSuiteTab.MONITORING
            "CRM_FOLLOWUP" -> activeTab = SalesSuiteTab.CRM_FOLLOWUP
            "WARRANTY_SERVICE" -> activeTab = SalesSuiteTab.WARRANTY_SERVICE
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Header + Primary Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Sales & Commercial Suite",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = t.textPrimary
                )
                Text(
                    "Enquiry -> Quotation -> Sales Order -> Packing -> Delivery Challan",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textMeta
                )
            }
            if (canWrite && activeTab != SalesSuiteTab.MONITORING) {
                Button(
                    onClick = {
                        when (activeTab) {
                            SalesSuiteTab.ENQUIRY -> openSalesEditor("ENQUIRY", null, null)
                            SalesSuiteTab.QUOTATION -> openSalesEditor("QUOTATION", null, null)
                            SalesSuiteTab.ORDER -> openSalesEditor("SALES_ORDER", null, null)
                            SalesSuiteTab.PACKING -> { editingPacking = null; showPackingDialog = true }
                            SalesSuiteTab.CHALLAN -> { editingChallan = null; showChallanDialog = true }
                            SalesSuiteTab.CRM_FOLLOWUP, SalesSuiteTab.WARRANTY_SERVICE -> { crmAddTrigger += 1 }
                            else -> Unit
                        }
                    },
                    modifier = Modifier.testTag("sales_primary_add_btn")
                ) {
                    Icon(GvplIcons.PlusAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when (activeTab) {
                            SalesSuiteTab.ENQUIRY -> "Add Enquiry"
                            SalesSuiteTab.QUOTATION -> "Add Quotation"
                            SalesSuiteTab.ORDER -> "Add Order"
                            SalesSuiteTab.PACKING -> "Add Packing"
                            SalesSuiteTab.CHALLAN -> "Add Challan"
                            SalesSuiteTab.CRM_FOLLOWUP -> "Add Lead"
                            SalesSuiteTab.WARRANTY_SERVICE -> "Add Warranty"
                            else -> "Add"
                        }
                    )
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
            SalesKpiPill("Enquiries", "${enquiries.count { it.status == "PENDING" }} Open", BadgeTone.INFO)
            SalesKpiPill("Quotations", "${quotations.count { it.status == "PENDING" }} Pending", BadgeTone.WARNING)
            SalesKpiPill("Sales Orders", "${orders.count { it.status in listOf("PENDING", "APPROVED") }} Active", BadgeTone.INFO)
            SalesKpiPill("Overdue", "${monitorLines.count { (it.dueDays ?: 0) < 0 && it.pendingQty > 0 }}", BadgeTone.DANGER)
            SalesKpiPill("Challans", "${challanList.size}", BadgeTone.SUCCESS)
        }

        // 6 Module Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SalesSuiteTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab; searchQuery = "" },
                    label = { Text(tab.label, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = t.accentPrimary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("sales_tab_${tab.name.lowercase()}")
                )
            }
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search doc no, customer, item, PO no...") },
            singleLine = true,
            leadingIcon = { Icon(GvplIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("sales_search_input")
        )

        // Sub-status Tabs per Module
        when (activeTab) {
            SalesSuiteTab.ENQUIRY -> {
                SalesSubTabBar(
                    options = listOf("PENDING" to "Pending", "COMPLETED" to "Completed", "REGRETTED" to "Regretted"),
                    selected = enquirySubTab,
                    onSelect = { enquirySubTab = it }
                )
            }
            SalesSuiteTab.QUOTATION -> {
                SalesSubTabBar(
                    options = listOf("PENDING" to "Pending", "APPROVED" to "Approved", "COMPLETED" to "Completed", "CANCELLED" to "Cancel"),
                    selected = quoteSubTab,
                    onSelect = { quoteSubTab = it }
                )
            }
            SalesSuiteTab.ORDER -> {
                SalesSubTabBar(
                    options = listOf("PENDING" to "Pending", "APPROVED" to "Approved", "COMPLETED" to "Completed", "SHORT_CLOSED" to "Short Close"),
                    selected = orderSubTab,
                    onSelect = { orderSubTab = it }
                )
            }
            SalesSuiteTab.PACKING -> {
                SalesSubTabBar(
                    options = listOf("PACKED" to "Packed", "COMPLETED" to "Completed"),
                    selected = packingSubTab,
                    onSelect = { packingSubTab = it }
                )
            }
            SalesSuiteTab.MONITORING -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !monitorOnlyOverdue,
                        onClick = { monitorOnlyOverdue = false },
                        label = { Text("All Lines (${monitorLines.size})") }
                    )
                    FilterChip(
                        selected = monitorOnlyOverdue,
                        onClick = { monitorOnlyOverdue = true },
                        label = { Text("Overdue Only") }
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = {
                            val html = PrintAndExportService.buildOrderMonitoringHtml(
                                company ?: CompanyInfo(),
                                if (monitorOnlyOverdue) monitorLines.filter { (it.dueDays ?: 0) < 0 && it.pendingQty > 0 } else monitorLines,
                                selectedFy
                            )
                            PrintAndExportService.printHtmlDocument(context, "GVPL Order Monitoring $selectedFy", html)
                        }
                    ) {
                        Icon(GvplIcons.PrintDoc, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF")
                    }
                }
            }
            else -> Unit
        }

        // Main Content List
        if (activeTab == SalesSuiteTab.CRM_FOLLOWUP || activeTab == SalesSuiteTab.WARRANTY_SERVICE) {
            SalesCrmAndWarrantySection(
                mode = if (activeTab == SalesSuiteTab.CRM_FOLLOWUP) "CRM_FOLLOWUP" else "WARRANTY_SERVICE",
                records = crmServiceRecords,
                customers = customers,
                salesDocs = salesDocs,
                serials = valveSerials,
                employees = employees,
                items = allItems,
                searchQuery = searchQuery,
                canWrite = canWrite,
                canModify = canModify,
                canDelete = canDelete,
                isAdmin = isAdmin,
                externalAddRequestCounter = crmAddTrigger,
                onSaveRecord = viewModel::saveCrmServiceRecord,
                onDeleteRecord = viewModel::deleteCrmServiceRecord
            )
        } else {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                SalesSuiteTab.ENQUIRY -> {
                    val filtered = enquiries.filter {
                        it.status.equals(enquirySubTab, true) &&
                            (q.isBlank() || it.docNo.lowercase().contains(q) || it.customerName.lowercase().contains(q) || it.itemsJson.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Sales Enquiries in $enquirySubTab", "Tap + Add Enquiry to capture customer valve requirements.") }
                    } else {
                        itemsIndexed(filtered, key = { idx, it -> "se_${idx}_${it.id.ifBlank { it.docNo }}" }) { idx, se ->
                            val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${se.docNo} | ${se.docDate}", fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text(se.customerName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.accentPrimary)
                                        }
                                        StatusBadge(
                                            se.feasibleStatus.ifBlank { "PENDING" },
                                            when (se.feasibleStatus) {
                                                "FEASIBLE" -> BadgeTone.SUCCESS
                                                "NOT_FEASIBLE" -> BadgeTone.DANGER
                                                else -> BadgeTone.WARNING
                                            }
                                        )
                                    }
                                    lines.take(3).forEach { ln ->
                                        Text(
                                            "- ${ln.itemName} (MOQ ${ErpFormatters.qty(ln.moqQty)} | Annual ${ErpFormatters.qty(ln.annualVol)} | Drg ${ln.drawingReceipt})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (lines.size > 3) {
                                        Text("+${lines.size - 3} more item(s)", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                    }
                                    val seClosed = SalesValidation.isClosedSalesDocStatus(se.status)
                                    val seLocked = seClosed && !isAdmin
                                    AdaptiveRowActions(
                                        menuTag = "se_actions_$idx",
                                        leadingInline = if (seClosed) {
                                            { StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO) }
                                        } else null,
                                        actions = buildList {
                                            if (canWrite && se.status == "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "se_to_sq_$idx",
                                                        label = "Create Quotation",
                                                        tone = RowActionTone.PRIMARY,
                                                        testTag = "se_to_sq_$idx",
                                                        onClick = {
                                                            val elig = SalesValidation.validateConversionEligibility(se, "QUOTATION", allSalesDocs)
                                                            if (!elig.valid) {
                                                                viewModel.showMessage(elig.errors.joinToString(" "))
                                                            } else {
                                                                openSalesEditor("QUOTATION", null, se)
                                                            }
                                                        }
                                                    )
                                                )
                                            }
                                            if (canModify && se.status == "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "se_feas_${se.id}",
                                                        label = if (se.feasibleStatus == "FEASIBLE") "Feasible OK" else "Mark Feasible",
                                                        tone = RowActionTone.SUCCESS,
                                                        onClick = {
                                                            val nextFeas = if (se.feasibleStatus == "FEASIBLE") "PENDING" else "FEASIBLE"
                                                            viewModel.saveSalesDoc(se.copy(feasibleStatus = nextFeas))
                                                        }
                                                    )
                                                )
                                                add(
                                                    ErpRowAction(
                                                        id = "se_regret_${se.id}",
                                                        label = "Regret",
                                                        tone = RowActionTone.WARNING,
                                                        onClick = { viewModel.saveSalesDoc(se.copy(status = "REGRETTED")) }
                                                    )
                                                )
                                            }
                                            if (canModify && !seLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "se_edit_${se.id}",
                                                        label = "Edit Enquiry",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        onClick = { openSalesEditor("ENQUIRY", se, null) }
                                                    )
                                                )
                                            }
                                            if (canModify && se.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "se_reverse_${se.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "se_reverse_${se.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("sales_docs", se.id, se.docNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !seLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "se_del_${se.id}",
                                                        label = "Delete Enquiry",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
                                                        onClick = { viewModel.deleteSalesDoc(se) }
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

                SalesSuiteTab.QUOTATION -> {
                    val filtered = quotations.filter {
                        it.status.equals(quoteSubTab, true) &&
                            (q.isBlank() || it.docNo.lowercase().contains(q) || it.customerName.lowercase().contains(q) || it.itemsJson.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Sales Quotations in $quoteSubTab", "Create a new quotation or convert a Sales Enquiry.") }
                    } else {
                        itemsIndexed(filtered, key = { idx, it -> "sq_${idx}_${it.id.ifBlank { it.docNo }}" }) { idx, sq ->
                            val lines = GvplSalesCatalog.parseSalesLines(sq.itemsJson)
                            val matchedCust = customers.firstOrNull { it.companyName.equals(sq.customerName, true) }
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(sq.docNo, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                                StatusBadge("Rev ${sq.revNo.ifBlank { "00" }}", BadgeTone.INFO)
                                            }
                                            Text("${sq.customerName} | ${sq.docDate}", style = MaterialTheme.typography.bodySmall, color = t.accentPrimary)
                                        }
                                        Text(
                                            "${sq.currency} ${String.format(Locale.US, "%.2f", sq.netAmount)}",
                                            fontWeight = FontWeight.Bold,
                                            color = t.textPrimary
                                        )
                                    }
                                    lines.take(3).forEach { ln ->
                                        Text(
                                            "- ${ln.itemName} (${ErpFormatters.qty(ln.qty)} × ${ln.price})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (sq.approvedBy.isNotBlank()) {
                                        Text("Approved by ${sq.approvedBy} (${sq.approvedDate})", style = MaterialTheme.typography.labelSmall, color = t.successInk)
                                    }
                                    val sqClosed = SalesValidation.isClosedSalesDocStatus(sq.status)
                                    val sqLocked = sqClosed && !isAdmin
                                    AdaptiveRowActions(
                                        menuTag = "sq_actions_$idx",
                                        leadingInline = if (sqClosed) {
                                            { StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO) }
                                        } else null,
                                        actions = buildList {
                                            if (canModify && sq.status == "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_approve_$idx",
                                                        label = "Approve",
                                                        tone = RowActionTone.SUCCESS,
                                                        testTag = "sq_approve_$idx",
                                                        onClick = {
                                                            viewModel.saveSalesDoc(
                                                                sq.copy(status = "APPROVED", approvedBy = actorName, approvedDate = GvplSalesCatalog.todayIso())
                                                            )
                                                        }
                                                    )
                                                )
                                            }
                                            if (canWrite && sq.status in listOf("PENDING", "APPROVED")) {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_to_so_$idx",
                                                        label = "Create Order",
                                                        tone = RowActionTone.PRIMARY,
                                                        testTag = "sq_to_so_$idx",
                                                        onClick = {
                                                            val elig = SalesValidation.validateConversionEligibility(sq, "SALES_ORDER", allSalesDocs)
                                                            if (!elig.valid) {
                                                                viewModel.showMessage(elig.errors.joinToString(" "))
                                                            } else if (sq.status.equals("APPROVED", ignoreCase = true)) {
                                                                openSalesEditor("SALES_ORDER", null, sq)
                                                            } else {
                                                                pendingApprovalQuoteForSo = sq
                                                            }
                                                        }
                                                    )
                                                )
                                            }
                                            add(
                                                ErpRowAction(
                                                    id = "sq_print_${sq.id}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    onClick = {
                                                        val html = PrintAndExportService.buildSalesQuotationHtml(company ?: CompanyInfo(), sq, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Quotation ${sq.docNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "sq_wa_${sq.id}",
                                                    label = "WhatsApp",
                                                    onClick = {
                                                        val msg = "GHANSHYAM VALVES PVT LTD - QUOTATION\nQuotation No: ${sq.docNo} (Rev ${sq.revNo.ifBlank { "00" }}) | Date: ${sq.docDate}\nCustomer: ${sq.customerName}\nTotal Value: ${sq.currency} ${String.format(Locale.US, "%.2f", sq.netAmount)}\nStatus: ${sq.status}"
                                                        ShareAndLabelService.shareViaWhatsApp(context, matchedCust?.mobile.orEmpty(), msg)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "sq_email_${sq.id}",
                                                    label = "Email",
                                                    onClick = {
                                                        val body = "Dear ${sq.customerName},\n\nPlease find Quotation ${sq.docNo} (Rev ${sq.revNo.ifBlank { "00" }}) dated ${sq.docDate}.\nTotal Value: ${sq.currency} ${String.format(Locale.US, "%.2f", sq.netAmount)}\n\nRegards,\nGhanshyam Valves Private Limited"
                                                        ShareAndLabelService.shareViaEmail(context, matchedCust?.email.orEmpty(), "Quotation ${sq.docNo} - GVPL", body)
                                                    }
                                                )
                                            )
                                            if (canModify && sq.status != "CANCELLED") {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_revise_${sq.id}",
                                                        label = "Revise",
                                                        onClick = {
                                                            val nextRev = GvplSalesCatalog.nextRevisionNo(sq.revNo)
                                                            openSalesEditor("QUOTATION", sq.copy(id = "", revNo = nextRev, docDate = GvplSalesCatalog.todayIso(), status = "PENDING", approvedBy = "", approvedDate = ""), null)
                                                        }
                                                    )
                                                )
                                            }
                                            if (canModify && !sqLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_edit_${sq.id}",
                                                        label = "Edit Quotation",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        onClick = { openSalesEditor("QUOTATION", sq, null) }
                                                    )
                                                )
                                            }
                                            if (canModify && sq.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_reverse_${sq.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "sq_reverse_${sq.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("sales_docs", sq.id, sq.docNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !sqLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "sq_del_${sq.id}",
                                                        label = "Delete Quotation",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
                                                        onClick = { viewModel.deleteSalesDoc(sq) }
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

                SalesSuiteTab.ORDER -> {
                    val filtered = orders.filter {
                        it.status.equals(orderSubTab, true) &&
                            (q.isBlank() || it.docNo.lowercase().contains(q) || it.customerName.lowercase().contains(q) || it.refNo.lowercase().contains(q) || it.itemsJson.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Sales Orders in $orderSubTab", "Add a Sales Order or import from an approved Quotation.") }
                    } else {
                        itemsIndexed(filtered, key = { idx, it -> "so_${idx}_${it.id.ifBlank { it.docNo }}" }) { idx, so ->
                            val soMon = monitorLines.filter { it.order.id == so.id }
                            val soLines = remember(so.id, so.itemsJson) { GvplSalesCatalog.parseSalesLines(so.itemsJson) }
                            val matchedCust = customers.firstOrNull { it.companyName.equals(so.customerName, true) }
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${so.docNo} | ${so.docDate}", fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text("${so.customerName}${if (so.refNo.isNotBlank()) " | PO: ${so.refNo}" else ""}", style = MaterialTheme.typography.bodySmall, color = t.accentPrimary)
                                        }
                                        Text("${so.currency} ${String.format(Locale.US, "%.2f", so.netAmount)}", fontWeight = FontWeight.Bold)
                                    }
                                    val so360 = remember(so, allStoreTxns, allPrcs, allOutsourceChallans, allQcRecords, valveSerials, allDispatches, allFinanceVouchers) {
                                        com.example.data.OrderTracking360Engine.buildSalesOrder360Dossier(
                                            order = so,
                                            storeTxns = allStoreTxns,
                                            prcs = allPrcs,
                                            outsourceChallans = allOutsourceChallans,
                                            qcRecords = allQcRecords,
                                            valveSerials = valveSerials,
                                            dispatches = allDispatches,
                                            financeVouchers = allFinanceVouchers
                                        )
                                    }
                                    com.example.ui.components.WeightedOrderProgressBar(
                                        pct = so360.breakdown.weightedPct,
                                        bottleneckLabel = so360.bottleneckLabel,
                                        bottleneckTone = so360.bottleneckTone
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (so.serialSummary.isNotBlank()) {
                                            Text(
                                                "SN: ${so.serialSummary}",
                                                style = com.example.ui.theme.MonoCodeStyle,
                                                color = t.textSecondary,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                        TextButton(
                                            onClick = { cockpitDossier = so360 },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("so_360_btn_${so.docNo}")
                                        ) {
                                            Text("360° Cockpit", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    soMon.forEach { ml ->
                                        Surface(
                                            color = t.headerSurface,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, t.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(ml.line.itemName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, color = t.textPrimary)
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    StatusBadge("Stock: ${ErpFormatters.qty(ml.stockQty)}", BadgeTone.INFO)
                                                    StatusBadge("Order: ${ErpFormatters.qty(ml.orderQty)}", BadgeTone.INFO)
                                                    StatusBadge("WIP: ${ErpFormatters.qty(ml.wipQty)}", BadgeTone.WARNING)
                                                    StatusBadge("Disp: ${ErpFormatters.qty(ml.dispatchQty)}", BadgeTone.SUCCESS)
                                                    StatusBadge("Pend: ${ErpFormatters.qty(ml.pendingQty)}", if (ml.pendingQty > 0) BadgeTone.DANGER else BadgeTone.SUCCESS)
                                                    ml.dueDays?.let { d ->
                                                        StatusBadge(if (d < 0) "Overdue ${-d}d" else "Due ${d}d", if (d < 0) BadgeTone.DANGER else BadgeTone.NEUTRAL)
                                                    }
                                                }
                                                val isLineIbr = remember(so, ml.line, soLines, allItems) {
                                                    IbrEngine.evaluateSalesOrderLineIbr(so, ml.line, soLines, allItems)
                                                }
                                                val ibrMatch = remember(isLineIbr, ml.line.itemName, so.customerName, ml.pendingQty, ibrMtcs) {
                                                    if (isLineIbr) IbrEngine.matchForOrderLine(ml.line.itemName, so.customerName, ml.pendingQty, ibrMtcs) else null
                                                }
                                                if (ibrMatch != null) {
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        StatusBadge(
                                                            "${if (ibrMatch.spec.nominalSizeMm > 0) "IBR Forging ${ibrMatch.spec.calculatedForgingMm}mm" else "IBR"} | ${IbrEngine.fmtQty(ibrMatch.totalAvailable)} sets",
                                                            when (ibrMatch.statusTone) {
                                                                "SUCCESS" -> BadgeTone.SUCCESS
                                                                "WARNING" -> BadgeTone.WARNING
                                                                else -> BadgeTone.DANGER
                                                            }
                                                        )
                                                        if (ibrMatch.candidates.isNotEmpty()) {
                                                            StatusBadge("${ibrMatch.primaryMtcNo} • ${ibrMatch.primaryOwnerLabel} • ${ibrMatch.primaryCustodyLabel}", BadgeTone.INFO)
                                                        }
                                                    }
                                                }
                                                if (canWrite && ml.pendingQty > 0 && so.status in listOf("PENDING", "APPROVED")) {
                                                    val shortQty = (ml.pendingQty - ml.stockQty - ml.wipQty).coerceAtLeast(0.0)
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        OutlinedButton(
                                                            onClick = { viewModel.createPrcFromSalesOrder(so, ml.line, ml.pendingQty) },
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                            modifier = Modifier.heightIn(min = 48.dp)
                                                        ) { Text("Plan PRC (${ErpFormatters.qty(ml.pendingQty)})", style = MaterialTheme.typography.labelSmall) }
                                                        if (shortQty > 0) {
                                                            OutlinedButton(
                                                                onClick = { viewModel.createPurchaseIndentFromSalesOrder(so, ml.line, shortQty) },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier.heightIn(min = 48.dp)
                                                            ) { Text("Raise Indent (${ErpFormatters.qty(shortQty)})", style = MaterialTheme.typography.labelSmall) }
                                                        }
                                                        if (isLineIbr) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    viewModel.navigateToIbr(
                                                                        IbrPrefillDraft(
                                                                            subTab = IbrSubTab.ORDERS,
                                                                            sourceModule = "SALES_ORDER",
                                                                            clientName = so.customerName,
                                                                            orderNo = so.docNo,
                                                                            description = ml.line.itemName,
                                                                            qty = IbrEngine.fmtQty(ml.pendingQty)
                                                                        )
                                                                    )
                                                                },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier.heightIn(min = 48.dp)
                                                            ) { Text("IBR Match", style = MaterialTheme.typography.labelSmall) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    val soClosed = SalesValidation.isClosedSalesDocStatus(so.status)
                                    val soLocked = soClosed && !isAdmin
                                    AdaptiveRowActions(
                                        menuTag = "so_actions_$idx",
                                        leadingInline = if (soClosed) {
                                            { StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO) }
                                        } else null,
                                        actions = buildList {
                                            if (canModify && so.status == "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "so_approve_$idx",
                                                        label = "Approve",
                                                        tone = RowActionTone.SUCCESS,
                                                        testTag = "so_approve_$idx",
                                                        onClick = {
                                                            val today = GvplSalesCatalog.todayIso()
                                                            val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                                                            val nextTerms = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                                                                so.termsAndConditions,
                                                                gov.copy(
                                                                    approvalState = ApprovalStateValues.APPROVED,
                                                                    approvedBy = actorName,
                                                                    approvedAt = today
                                                                )
                                                            )
                                                            viewModel.saveSalesDoc(so.copy(status = "APPROVED", approvedBy = actorName, approvedDate = today, termsAndConditions = nextTerms))
                                                        }
                                                    )
                                                )
                                            }
                                            add(
                                                ErpRowAction(
                                                    id = "so_print_${so.id}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    onClick = {
                                                        val html = PrintAndExportService.buildSalesOrderHtml(company ?: CompanyInfo(), so, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Sales Order ${so.docNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "so_wa_${so.id}",
                                                    label = "WhatsApp",
                                                    onClick = {
                                                        val msg = "GHANSHYAM VALVES PVT LTD - SALES ORDER\nSO No: ${so.docNo} | Date: ${so.docDate}\nCustomer: ${so.customerName}\nPO Ref: ${so.refNo.ifBlank { "-" }}\nNet Value: ${so.currency} ${String.format(Locale.US, "%.2f", so.netAmount)}"
                                                        ShareAndLabelService.shareViaWhatsApp(context, matchedCust?.mobile.orEmpty(), msg)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "so_email_${so.id}",
                                                    label = "Email",
                                                    onClick = {
                                                        val body = "Dear ${so.customerName},\n\nOrder Confirmation for Sales Order ${so.docNo} (PO Ref: ${so.refNo.ifBlank { "-" }}).\nNet Value: ${so.currency} ${String.format(Locale.US, "%.2f", so.netAmount)}\n\nRegards,\nGhanshyam Valves Private Limited"
                                                        ShareAndLabelService.shareViaEmail(context, matchedCust?.email.orEmpty(), "Sales Order Confirmation ${so.docNo} - GVPL", body)
                                                    }
                                                )
                                            )
                                            if (canModify && so.status in listOf("PENDING", "APPROVED")) {
                                                add(
                                                    ErpRowAction(
                                                        id = "so_sc_${so.id}",
                                                        label = "Short Close",
                                                        tone = RowActionTone.WARNING,
                                                        onClick = {
                                                            viewModel.requestConfirm(
                                                                title = "Short Close Sales Order?",
                                                                message = "Are you sure you want to short close Sales Order ${so.docNo}?",
                                                                confirmLabel = "Yes, Short Close",
                                                                cancelLabel = "No, Cancel",
                                                                tone = com.example.viewmodel.ConfirmTone.DANGER,
                                                                onConfirm = {
                                                                    val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                                                                    val orderQty = GvplSalesCatalog.parseSalesLines(so.itemsJson).sumOf { it.qty }
                                                                    val nextTerms = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                                                                        so.termsAndConditions,
                                                                        gov.copy(closeShortQty = maxOf(gov.closeShortQty, orderQty))
                                                                    )
                                                                    viewModel.saveSalesDoc(so.copy(status = "SHORT_CLOSED", termsAndConditions = nextTerms))
                                                                }
                                                            )
                                                        }
                                                    )
                                                )
                                            }
                                            if (canModify && !soLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "so_edit_${so.id}",
                                                        label = "Edit Order",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        onClick = { openSalesEditor("SALES_ORDER", so, null) }
                                                    )
                                                )
                                            }
                                            if (canModify && so.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "so_reverse_${so.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "so_reverse_${so.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("sales_docs", so.id, so.docNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !soLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "so_del_${so.id}",
                                                        label = "Delete Order",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
                                                        onClick = { viewModel.deleteSalesDoc(so) }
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

                SalesSuiteTab.PACKING -> {
                    val filtered = packingList.filter {
                        val isDone = it.status.equals("COMPLETED", true) || it.status.equals("DISPATCHED", true)
                        (if (packingSubTab == "COMPLETED") isDone else !isDone) &&
                            (q.isBlank() || it.dispatchNo.lowercase().contains(q) || it.productName.lowercase().contains(q) || it.soNo.lowercase().contains(q) || it.customerName.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Packing Lists in $packingSubTab", "Tap + Add Packing to pack finished valve stock into boxes.") }
                    } else {
                        itemsIndexed(filtered, key = { idx, it -> "pk_${idx}_${it.id.ifBlank { it.dispatchNo }}" }) { _, pk ->
                            val dispPool = allDispatches.ifEmpty { dispatches }
                            val cons = remember(pk, dispPool) {
                                PackingDispatchEngine.computePackingSlipConsumption(pk, dispPool)
                            }
                            val matchedCust = customers.firstOrNull { it.companyName.equals(pk.customerName, true) }
                            val pkClosed = SalesValidation.isClosedDispatchStatus("PACKING", pk.status)
                            val pkLocked = pkClosed && !isAdmin
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${pk.dispatchNo} | ${pk.dispatchDate}", fontWeight = FontWeight.Bold)
                                            Text(pk.productName.ifBlank { pk.customerName }, style = MaterialTheme.typography.bodySmall, color = t.accentPrimary)
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusBadge(pk.status, if (pk.status == "COMPLETED") BadgeTone.SUCCESS else BadgeTone.INFO)
                                            if (cons.remainingQty <= 0.001 && pk.totalQty > 0.0) {
                                                StatusBadge("FULLY DISPATCHED", BadgeTone.SUCCESS)
                                            }
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        StatusBadge("Qty/Box: ${ErpFormatters.qty(pk.qtyPerBox)}", BadgeTone.NEUTRAL)
                                        StatusBadge("Boxes: ${pk.boxCount}", BadgeTone.INFO)
                                        StatusBadge("Packed: ${ErpFormatters.qty(pk.totalQty)}", BadgeTone.INFO)
                                        StatusBadge("Disp: ${ErpFormatters.qty(cons.dispatchedQty)}", BadgeTone.SUCCESS)
                                        StatusBadge("Rem: ${ErpFormatters.qty(cons.remainingQty)}", if (cons.remainingQty > 0) BadgeTone.WARNING else BadgeTone.NEUTRAL)
                                        if (pk.soNo.isNotBlank()) StatusBadge("SO: ${pk.soNo}", BadgeTone.INFO)
                                    }
                                    if (cons.linkedChallanNos.isNotEmpty()) {
                                        KeyValueLine("Challans", cons.linkedChallanNos.joinToString(", "))
                                    }
                                    AdaptiveRowActions(
                                        menuTag = "pk_actions_${pk.id}",
                                        leadingInline = if (pkClosed) {
                                            { StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO) }
                                        } else null,
                                        actions = buildList {
                                            if (canWrite) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pk_to_dc_${pk.id}",
                                                        label = if (cons.remainingQty > 0.001) "Create DC" else "Dispatched",
                                                        tone = RowActionTone.PRIMARY,
                                                        enabled = cons.remainingQty > 0.001 && !pk.status.equals("CANCELLED", true),
                                                        testTag = "packing_to_dc_${pk.dispatchNo}",
                                                        onClick = {
                                                            val res = PackingDispatchEngine.buildChallanPrefillFromPacking(
                                                                packing = pk,
                                                                allDispatches = dispPool,
                                                                allSalesDocs = allSalesDocs,
                                                                items = allItems,
                                                                prcs = allPrcs
                                                            )
                                                            val cleanCust = if (pk.customerName == "FG Store Stock" || pk.customerName == "SELF STOCK") {
                                                                res.prefill.customerName
                                                            } else {
                                                                pk.customerName
                                                            }
                                                            val custMatch = customers.firstOrNull { it.companyName.equals(cleanCust, true) }
                                                            editingChallan = res.prefill.copy(
                                                                dispatchNo = GvplSalesCatalog.nextDispatchDocNo("DC", fyShort, dispPool),
                                                                customerName = if (cleanCust == "FG Store Stock" || cleanCust == "SELF STOCK") "" else cleanCust,
                                                                customerGstin = custMatch?.gstin ?: res.prefill.customerGstin,
                                                                shipTo = custMatch?.let { c ->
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
                                                    id = "pk_print_${pk.id}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    testTag = "packing_print_${pk.dispatchNo}",
                                                    onClick = {
                                                        val html = PrintAndExportService.buildPackingDispatchHtml(company ?: CompanyInfo(), pk, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Packing List ${pk.dispatchNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "pk_labels_${pk.id}",
                                                    label = "Box Labels",
                                                    onClick = {
                                                        val boxes = pk.boxCount.coerceIn(1, 50)
                                                        thermalLabels = (1..boxes).map { bIdx ->
                                                            ThermalLabelPayload(
                                                                title = pk.productName.ifBlank { pk.customerName },
                                                                code = "${pk.dispatchNo}-B$bIdx",
                                                                subtitle = "Customer: ${pk.customerName} | SO: ${pk.soNo.ifBlank { "-" }}",
                                                                heatOrBatch = "Box $bIdx of $boxes",
                                                                qtyOrSpec = "Qty/Box: ${ErpFormatters.qty(pk.qtyPerBox)} | Total: ${ErpFormatters.qty(pk.totalQty)}",
                                                                dateText = pk.dispatchDate,
                                                                footerNote = "GVPL PACKING BOX LABEL"
                                                            )
                                                        }
                                                    }
                                                )
                                            )
                                            if (canModify && !pkClosed) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pk_complete_${pk.id}",
                                                        label = "Mark Completed",
                                                        tone = RowActionTone.SUCCESS,
                                                        onClick = { viewModel.saveDispatch(pk.copy(status = "COMPLETED")) }
                                                    )
                                                )
                                            }
                                            if (canModify && !pkLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pk_edit_${pk.id}",
                                                        label = "Edit Packing",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        onClick = { editingPacking = pk; showPackingDialog = true }
                                                    )
                                                )
                                            }
                                            if (canModify && pk.status != "PACKING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "pk_reverse_${pk.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        onClick = { viewModel.reverseWorkflowRecord("dispatches", pk.id, pk.dispatchNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !pkLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "pk_del_${pk.id}",
                                                        label = "Delete Packing",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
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

                SalesSuiteTab.CHALLAN -> {
                    val filtered = challanList.filter {
                        val meta = PackingDispatchEngine.parseLogisticsMeta(it.boxDetailsText)
                        q.isBlank() ||
                            it.dispatchNo.lowercase().contains(q) ||
                            it.customerName.lowercase().contains(q) ||
                            it.soNo.lowercase().contains(q) ||
                            it.poNo.lowercase().contains(q) ||
                            it.lrNo.lowercase().contains(q) ||
                            meta.ewayBillNo.lowercase().contains(q)
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Delivery Challans", "Tap + Add Challan to dispatch finished valves against a Sales Order or Packing Slip.") }
                    } else {
                        itemsIndexed(filtered, key = { idx, it -> "dc_${idx}_${it.id.ifBlank { it.dispatchNo }}" }) { _, dc ->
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
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${dc.dispatchNo} | ${dc.dispatchDate}", fontWeight = FontWeight.Bold)
                                            Text(dc.customerName, style = MaterialTheme.typography.bodyMedium, color = t.accentPrimary)
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusBadge("${ErpFormatters.qty(dc.totalQty)} Qty | ${dc.boxCount} Box", BadgeTone.SUCCESS)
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
                                        StatusBadge(dc.status)
                                        if (meta.packingNo.isNotBlank()) StatusBadge("Pack: ${meta.packingNo}", BadgeTone.INFO)
                                        if (meta.ewayBillNo.isNotBlank()) StatusBadge("EWB: ${meta.ewayBillNo}", BadgeTone.INFO)
                                        if (invNo.isNotBlank()) StatusBadge("Inv: $invNo", BadgeTone.SUCCESS)
                                    }
                                    if (dc.soNo.isNotBlank() || dc.transportName.isNotBlank() || dc.lrNo.isNotBlank()) {
                                        Text(
                                            listOfNotNull(
                                                dc.soNo.takeIf { it.isNotBlank() }?.let { "SO: $it" },
                                                dc.poNo.takeIf { it.isNotBlank() }?.let { "PO: $it" },
                                                dc.transportName.takeIf { it.isNotBlank() }?.let { "Transport: $it" },
                                                dc.lrNo.takeIf { it.isNotBlank() }?.let { "LR: $it" }
                                            ).joinToString(" | "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textMeta
                                        )
                                    }
                                    dcLines.take(2).forEach { ln ->
                                        Text("- ${ln.itemName} (${ErpFormatters.qty(ln.qty)} ${ln.uom})", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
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
                                    val dcIbrLogs = remember(dc.customerName, dc.soNo, ibrLogs) {
                                        ibrLogs.filter { l ->
                                            if (dc.soNo.isNotBlank()) {
                                                l.orderNo.isNotBlank() && l.orderNo.equals(dc.soNo, true)
                                            } else {
                                                dc.customerName.isNotBlank() && l.clientName.equals(dc.customerName, true)
                                            }
                                        }
                                    }
                                    val dcCustodyMtcs = remember(dc.customerName, ibrMtcs) {
                                        ibrMtcs.filter { it.custodyLocation.equals(dc.customerName, true) }
                                    }
                                    val isIbrDc = remember(dc, dcIbrLogs, allItems, allSalesDocs, ibrLogs) {
                                        dcIbrLogs.isNotEmpty() || IbrEngine.isDispatchChallanIbr(dc, allItems, allSalesDocs, ibrLogs)
                                    }
                                    if (isIbrDc && (dcIbrLogs.isNotEmpty() || dcCustodyMtcs.isNotEmpty())) {
                                        val latestStatus = dcIbrLogs.firstOrNull()?.status ?: "MTC AT CLIENT"
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusBadge(
                                                "IBR: $latestStatus",
                                                if (latestStatus in listOf("OK", "INSPECTION OK", "MTC SENT", "MTC ALREADY THERE", "MTC AT CLIENT")) BadgeTone.SUCCESS else BadgeTone.WARNING
                                            )
                                            dcCustodyMtcs.firstOrNull()?.let { cm ->
                                                StatusBadge("Custody: ${cm.no} w/ ${dc.customerName}", BadgeTone.INFO)
                                            }
                                        }
                                    }
                                    AdaptiveRowActions(
                                        menuTag = "dc_actions_${dc.id}",
                                        leadingInline = if (dcClosed) {
                                            { StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO) }
                                        } else null,
                                        actions = buildList {
                                            if (canModify && meta.podStatus != PodStatus.DELIVERED && !dc.status.equals("CANCELLED", true)) {
                                                add(
                                                    ErpRowAction(
                                                        id = "dc_pod_${dc.id}",
                                                        label = "Mark POD",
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
                                                        id = "dc_inv_${dc.id}",
                                                        label = "Create Invoice",
                                                        tone = RowActionTone.PRIMARY,
                                                        onClick = { viewModel.createSalesInvoiceFromChallan(dc) }
                                                    )
                                                )
                                            }
                                            if (isIbrDc && viewModel.canCurrentUserAccessIbrWrite()) {
                                                add(
                                                    ErpRowAction(
                                                        id = "dc_ibr_${dc.id}",
                                                        label = "MTC Dispatch",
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
                                                    id = "dc_print_${dc.id}",
                                                    label = "Print PDF",
                                                    icon = GvplIcons.PrintDoc,
                                                    onClick = {
                                                        val html = PrintAndExportService.buildDeliveryChallanHtml(company ?: CompanyInfo(), dc, matchedCust)
                                                        PrintAndExportService.printHtmlDocument(context, "Delivery Challan ${dc.dispatchNo}", html)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "dc_label_${dc.id}",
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
                                                    id = "dc_wa_${dc.id}",
                                                    label = "WhatsApp",
                                                    onClick = {
                                                        val msg = "GHANSHYAM VALVES PVT LTD - DISPATCH UPDATE\nDC No: ${dc.dispatchNo} | Date: ${dc.dispatchDate}\nCustomer: ${dc.customerName}\nSO: ${dc.soNo.ifBlank { "-" }} | Qty: ${ErpFormatters.qty(dc.totalQty)} (${dc.boxCount} Box)\nTransport: ${dc.transportName.ifBlank { "-" }} | Vehicle: ${dc.vehicleNo.ifBlank { "-" }} | LR: ${dc.lrNo.ifBlank { "-" }}\nE-Way Bill: ${meta.ewayBillNo.ifBlank { "-" }}"
                                                        ShareAndLabelService.shareViaWhatsApp(context, matchedCust?.mobile.orEmpty(), msg)
                                                    }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "dc_email_${dc.id}",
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
                                                        id = "dc_edit_${dc.id}",
                                                        label = "Edit Challan",
                                                        icon = GvplIcons.EditPen,
                                                        tone = RowActionTone.WARNING,
                                                        iconOnlyInline = true,
                                                        onClick = { editingChallan = dc; showChallanDialog = true }
                                                    )
                                                )
                                            }
                                            if (canModify && dc.status != "PACKING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "dc_reverse_${dc.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        onClick = { viewModel.reverseWorkflowRecord("dispatches", dc.id, dc.dispatchNo) }
                                                    )
                                                )
                                            }
                                            if (canDelete && !dcLocked) {
                                                add(
                                                    ErpRowAction(
                                                        id = "dc_del_${dc.id}",
                                                        label = "Delete Challan",
                                                        icon = GvplIcons.TrashDelete,
                                                        group = RowActionGroup.DELETE,
                                                        iconOnlyInline = true,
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

                SalesSuiteTab.MONITORING -> {
                    val filtered = monitorLines.filter { ml ->
                        (!monitorOnlyOverdue || ((ml.dueDays ?: 0) < 0 && ml.pendingQty > 0)) &&
                            (q.isBlank() || ml.order.docNo.lowercase().contains(q) || ml.order.customerName.lowercase().contains(q) || ml.line.itemName.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyStateCard("No Order Monitoring Rows", "Create Sales Orders to track live Stock, WIP, Dispatch & Due Days.") }
                    } else {
                        itemsIndexed(filtered) { _, ml ->
                            GvplCard {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${ml.order.docNo} | ${ml.order.customerName}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                        when (SalesValidation.computeSalesDueStatus(ml.dueDays, ml.pendingQty)) {
                                            SalesDueStatus.OVERDUE -> StatusBadge("OVERDUE ${-(ml.dueDays ?: 0)}d", BadgeTone.DANGER)
                                            SalesDueStatus.DUE_TODAY -> StatusBadge("DUE TODAY", BadgeTone.WARNING)
                                            SalesDueStatus.UPCOMING -> StatusBadge("Due ${ml.dueDays}d", BadgeTone.SUCCESS)
                                            SalesDueStatus.NONE -> Unit
                                        }
                                    }
                                    Text(ml.line.itemName, style = MaterialTheme.typography.bodySmall, color = t.accentPrimary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        StatusBadge("Stock ${ErpFormatters.qty(ml.stockQty)}", BadgeTone.INFO)
                                        StatusBadge("Ord ${ErpFormatters.qty(ml.orderQty)}", BadgeTone.INFO)
                                        StatusBadge("WIP ${ErpFormatters.qty(ml.wipQty)}", BadgeTone.WARNING)
                                        StatusBadge("Disp ${ErpFormatters.qty(ml.dispatchQty)}", BadgeTone.SUCCESS)
                                        StatusBadge("Pend ${ErpFormatters.qty(ml.pendingQty)}", if (ml.pendingQty > 0) BadgeTone.DANGER else BadgeTone.SUCCESS)
                                    }
                                    val monLineIbr = remember(ml.order, ml.line, allItems) {
                                        val lines = GvplSalesCatalog.parseSalesLines(ml.order.itemsJson)
                                        IbrEngine.evaluateSalesOrderLineIbr(ml.order, ml.line, lines, allItems)
                                    }
                                    val monIbrMatch = remember(monLineIbr, ml.line.itemName, ml.order.customerName, ml.pendingQty, ibrMtcs) {
                                        if (monLineIbr) IbrEngine.matchForOrderLine(ml.line.itemName, ml.order.customerName, ml.pendingQty, ibrMtcs) else null
                                    }
                                    if (monIbrMatch != null) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            StatusBadge(
                                                "${if (monIbrMatch.spec.nominalSizeMm > 0) "IBR ${monIbrMatch.spec.calculatedForgingMm}mm" else "IBR"}: ${monIbrMatch.statusLabel} (${monIbrMatch.primaryMtcNo})",
                                                when (monIbrMatch.statusTone) {
                                                    "SUCCESS" -> BadgeTone.SUCCESS
                                                    "WARNING" -> BadgeTone.WARNING
                                                    else -> BadgeTone.DANGER
                                                },
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.navigateToIbr(
                                                        IbrPrefillDraft(
                                                            subTab = IbrSubTab.ORDERS,
                                                            sourceModule = "SALES_ORDER",
                                                            clientName = ml.order.customerName,
                                                            orderNo = ml.order.docNo,
                                                            description = ml.line.itemName,
                                                            qty = IbrEngine.fmtQty(ml.pendingQty)
                                                        )
                                                    )
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("IBR", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                SalesSuiteTab.CRM_FOLLOWUP, SalesSuiteTab.WARRANTY_SERVICE -> Unit
            }
        }
        }
    }

    thermalLabels?.let { payloads ->
        ThermalLabelQuickDialog(
            labels = payloads,
            defaultSize = ThermalLabelSize.BOX_100X50,
            onDismiss = { thermalLabels = null }
        )
    }

    pendingApprovalQuoteForSo?.let { pendingSq ->
        AlertDialog(
            onDismissRequest = { pendingApprovalQuoteForSo = null },
            title = { Text("Quotation Approval Required", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (canModify) {
                        "Quotation ${pendingSq.docNo} for ${pendingSq.customerName} is still PENDING. Approve it first before converting to a Sales Order?"
                    } else {
                        "Quotation ${pendingSq.docNo} is currently PENDING. Ask an authorized manager or approver to approve it before creating a Sales Order."
                    }
                )
            },
            confirmButton = {
                if (canModify) {
                    Button(
                        onClick = {
                            val approved = pendingSq.copy(
                                status = "APPROVED",
                                approvedBy = actorName,
                                approvedDate = GvplSalesCatalog.todayIso()
                            )
                            viewModel.saveSalesDoc(approved)
                            pendingApprovalQuoteForSo = null
                            openSalesEditor("SALES_ORDER", null, approved)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("approve_sq_before_so_btn")
                    ) {
                        Text("Approve & Convert")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingApprovalQuoteForSo = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (canModify) "Cancel" else "Close")
                }
            }
        )
    }

    editingDocType?.let { type ->
        val dispPool = allDispatches.ifEmpty { dispatches }
        SalesDocumentFormDialog(
            docType = type,
            initial = editingSalesDoc,
            prefillSource = prefillSourceDoc,
            allSalesDocs = allSalesDocs,
            customers = customers,
            items = allItems,
            allConfigs = allConfigs,
            allParties = allParties,
            allPurchaseDocs = allPurchaseDocs,
            downtimeRecords = downtimeRecords,
            allFinanceVouchers = allFinanceVouchers,
            allDispatches = dispPool,
            isAdmin = isAdmin,
            strictMakerCheckerEnabled = appSettings.strictMakerCheckerEnabled,
            operatorMode = appSettings.activeOperatorMode,
            actorName = actorName,
            fyShort = fyShort,
            onSaveConfig = viewModel::saveConfigMaster,
            onSaveItem = viewModel::saveItem,
            onSaveParty = viewModel::saveParty,
            onGenerateShortageIndents = { soNo, custName, shortages, meta ->
                val banner = SalesFeasibilityEngine.buildSpecialRequirementsBanner(meta, custName, soNo)
                val today = GvplSalesCatalog.todayIso()
                val existingList = allPurchaseDocs.toMutableList()
                var createdCount = 0
                var skippedCount = 0
                shortages.forEachIndexed { idx, row ->
                    val alreadyPending = existingList.any { doc ->
                        doc.docType == "INDENT" &&
                            doc.status.equals("PENDING", true) &&
                            doc.refNo.equals(soNo, true) &&
                            (doc.itemName.equals(row.itemName, true) ||
                                GvplPurchaseCatalog.parsePurchaseLineItems(doc).any { it.itemName.equals(row.itemName, true) })
                    }
                    if (alreadyPending) {
                        skippedCount += 1
                        return@forEachIndexed
                    }
                    val nextNo = GvplPurchaseCatalog.nextPurchaseDocNo(existingList, "INDENT", selectedFy)
                    val rate = row.item?.price ?: 0.0
                    val gst = row.item?.gstPercent ?: 18.0
                    val sub = row.shortageQty * rate
                    val indent = PurchaseDocRecord(
                        docType = "INDENT",
                        docNo = nextNo,
                        docDate = today,
                        deliveryDate = meta.estMinDate.ifBlank { today },
                        partyName = custName,
                        itemName = row.itemName,
                        uom = row.uom,
                        orderQty = row.shortageQty,
                        receiveQty = 0.0,
                        pendingQty = row.shortageQty,
                        rate = rate,
                        cgstPercent = gst / 2.0,
                        sgstPercent = gst / 2.0,
                        subTotal = sub,
                        netAmount = sub * (1.0 + gst / 100.0),
                        status = "PENDING",
                        refNo = soNo,
                        feasible = "YES",
                        lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(
                            listOf(
                                PurchaseLineItem(
                                    id = "so_ind_${System.currentTimeMillis()}_$idx",
                                    itemName = row.itemName,
                                    itemType = row.sourceType,
                                    materialGrade = row.item?.materialGrade ?: "",
                                    hsnCode = row.item?.hsnCode ?: "",
                                    uom = row.uom,
                                    qty = row.shortageQty,
                                    rate = rate,
                                    gstPercent = gst,
                                    deliveryDate = meta.estMinDate.ifBlank { today },
                                    remark = banner
                                )
                            )
                        ),
                        remark = "Auto-Shortage Indent | $banner".take(390)
                    )
                    existingList.add(indent)
                    viewModel.savePurchaseDoc(indent)
                    createdCount += 1
                }
                if (skippedCount > 0 && createdCount == 0) {
                    viewModel.showMessage("Pending shortage indent(s) already exist for $soNo.")
                }
            },
            onCreatePrcsFromOrder = { soNo, custName, orderLines, meta, targetDate ->
                val banner = SalesFeasibilityEngine.buildSpecialRequirementsBanner(meta, custName, soNo)
                val today = GvplSalesCatalog.todayIso()
                val existingPrcs = allPrcs.toMutableList()
                orderLines.forEach { ln ->
                    val alreadyOpen = existingPrcs.any { p ->
                        p.soNo.equals(soNo, true) &&
                            p.productName.equals(ln.itemName, true) &&
                            p.status in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")
                    }
                    if (alreadyOpen) return@forEach
                    val prcNo = ProductionCatalog.nextPrcNumber(existingPrcs, selectedFy)
                    val matched = allItems.firstOrNull { it.itemName.equals(ln.itemName, true) }
                    val basePrc = PrcRecord(
                        prcNo = prcNo,
                        prcDate = today,
                        targetDate = targetDate.ifBlank { today },
                        customerName = custName,
                        soNo = soNo,
                        soDate = today,
                        productName = ln.itemName,
                        valveCategory = if (matched?.category?.contains("CAST", true) == true) "CAST" else "FORGED",
                        prcType = if (meta.orderMode == "FORGING_SUPPLY_CLIENT") "JOBWORK" else "REGULAR",
                        mfgRoute = "REGULAR",
                        qty = ln.qty,
                        stageStockQty = ln.qty,
                        currentStage = "Cutting",
                        batchNo = "B-${prcNo.substringAfterLast('/')}",
                        orderValue = ln.qty * (ln.price.takeIf { it > 0.0 } ?: matched?.price ?: 0.0),
                        status = "PLANNING",
                        instruction = banner.take(390),
                        remark = if (meta.orderMode == "CUSTOMER_RESERVED") "CUSTOMER-RESERVED MATERIAL" else ""
                    )
                    val reqMats = ProductionCatalog.buildDefaultPrcMaterials(basePrc, allItems, allBoms)
                    val routeSteps = ProductionCatalog.buildDefaultPrcRoute(basePrc, allItems, allBoms, allConfigs)
                    val prc = basePrc.copy(
                        requiredMaterialsJson = ProductionCatalog.serializePrcRequiredMaterials(reqMats),
                        processRouteJson = ProductionCatalog.serializePrcProcessRoute(routeSteps),
                        issuedQty = 0.0
                    )
                    existingPrcs.add(prc)
                    viewModel.savePrc(prc)
                }
            },
            onSave = { rec, markSrcId ->
                viewModel.saveSalesDoc(rec, markSrcId)
                editingDocType = null
                editingSalesDoc = null
                prefillSourceDoc = null
            },
            onDismiss = {
                editingDocType = null
                editingSalesDoc = null
                prefillSourceDoc = null
            }
        )
    }

    if (showPackingDialog) {
        val dispPool = allDispatches.ifEmpty { dispatches }
        SalesPackingFormDialog(
            initial = editingPacking,
            allDispatches = dispPool,
            items = allItems,
            prcs = allPrcs,
            salesOrders = allSalesDocs.filter { it.docType == "SALES_ORDER" && it.status != "SHORT_CLOSED" && it.status != "CANCELLED" },
            bomDefinitions = allBoms,
            allConfigs = allConfigs,
            qcRecords = allQcRecords,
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
        val dispPool = allDispatches.ifEmpty { dispatches }
        DeliveryChallanFormDialog(
            viewModel = viewModel,
            initial = editingChallan,
            allDispatches = dispPool,
            salesOrders = allSalesDocs.filter { it.docType == "SALES_ORDER" && it.status != "COMPLETED" && it.status != "SHORT_CLOSED" && it.status != "CANCELLED" },
            customers = customers,
            items = allItems,
            allPrcs = allPrcs,
            bomDefinitions = allBoms,
            allConfigs = allConfigs,
            allParties = allParties,
            qcRecords = allQcRecords,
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

    podDialogDc?.let { dc ->
        AlertDialog(
            onDismissRequest = { podDialogDc = null },
            title = { Text("Confirm POD Delivery — ${dc.dispatchNo}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Record Proof of Delivery date and consignee receiver name.")
                    ErpTextField(
                        value = podDateInput,
                        onValueChange = { podDateInput = it },
                        label = "POD Delivery Date *",
                        placeholder = "yyyy-MM-dd",
                        modifier = Modifier.testTag("sales_pod_date_input")
                    )
                    ErpTextField(
                        value = podReceiverInput,
                        onValueChange = { podReceiverInput = it },
                        label = "Receiver Name *",
                        placeholder = "Consignee / Store keeper",
                        modifier = Modifier.testTag("sales_pod_receiver_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.markDispatchDeliveredPod(dc, podDateInput, podReceiverInput)
                        podDialogDc = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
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

    com.example.ui.components.SalesOrder360Dialog(
        dossier = cockpitDossier,
        onDismiss = { cockpitDossier = null }
    )
}

@Composable
private fun SalesKpiPill(label: String, value: String, tone: BadgeTone) {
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

@Composable
private fun SalesSubTabBar(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { (key, label) ->
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(key) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = t.accentContainer,
                    selectedLabelColor = t.accentPrimary
                )
            )
        }
    }
}
