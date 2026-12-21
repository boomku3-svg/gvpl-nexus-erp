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
import com.example.data.ConfigMasterRecord
import com.example.data.ErpDestination
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.NpdQueueBucket
import com.example.data.NpdValidation
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GvplCard
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel

private enum class NpdTab(val label: String) {
    PENDING("Pending"),
    ACCEPTED("Accepted"),
    REJECTED("Rejected"),
    NEW_ITEMS("New Items"),
    SAMPLE_PRCS("Sample PRCs"),
    ALL("All")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NpdScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()

    val rbac = remember(session) { viewModel.currentNpdRbac() }

    val enquiries = remember(salesDocs) {
        salesDocs.filter { it.docType.equals("ENQUIRY", true) }
    }
    val pendingEnquiries = remember(enquiries) {
        enquiries.filter { NpdValidation.classifyEnquiryQueue(it) == NpdQueueBucket.PENDING }
    }
    val acceptedEnquiries = remember(enquiries) {
        enquiries.filter { NpdValidation.classifyEnquiryQueue(it) == NpdQueueBucket.ACCEPTED }
    }
    val rejectedEnquiries = remember(enquiries) {
        enquiries.filter { NpdValidation.classifyEnquiryQueue(it) == NpdQueueBucket.REJECTED }
    }
    val newEnquiryItems = remember(items) {
        items.filter { it.enquiryStatus.equals("NEW_ENQUIRY", true) }
    }
    val samplePrcs = remember(allPrcs) {
        allPrcs.filter { it.mfgRoute.equals("NPD", true) }
    }
    val activeSamplePrcCount = remember(samplePrcs) {
        samplePrcs.count { it.status.uppercase() in NpdValidation.ACTIVE_PRC_STATUSES }
    }

    var activeTab by remember { mutableStateOf(NpdTab.PENDING) }
    var searchQuery by remember { mutableStateOf("") }
    var approveTarget by remember { mutableStateOf<SalesDocRecord?>(null) }
    var rejectTarget by remember { mutableStateOf<SalesDocRecord?>(null) }
    var reopenTarget by remember { mutableStateOf<SalesDocRecord?>(null) }
    var handoffTarget by remember { mutableStateOf<Pair<Boolean, SalesDocRecord>?>(null) } // true=Sample PRC, false=Indent
    var promotingItemId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = ErpDestination.NPD,
            subTab = activeTab.label,
            searchQuery = searchQuery
        )
    }

    val filteredEnquiries = remember(activeTab, enquiries, pendingEnquiries, acceptedEnquiries, rejectedEnquiries, searchQuery) {
        val base = when (activeTab) {
            NpdTab.PENDING -> pendingEnquiries
            NpdTab.ACCEPTED -> acceptedEnquiries
            NpdTab.REJECTED -> rejectedEnquiries
            NpdTab.ALL -> enquiries
            else -> emptyList()
        }
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) base
        else base.filter { se ->
            listOf(se.docNo, se.customerName, se.itemsJson, se.remark, se.refNo, se.status, se.feasibleStatus)
                .joinToString(" ").lowercase().contains(q)
        }
    }

    val filteredNewItems = remember(newEnquiryItems, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) newEnquiryItems
        else newEnquiryItems.filter {
            listOf(it.itemCode, it.itemName, it.category, it.materialGrade, it.bomSummary).joinToString(" ").lowercase().contains(q)
        }
    }

    val filteredSamplePrcs = remember(samplePrcs, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) samplePrcs
        else samplePrcs.filter {
            listOf(it.prcNo, it.soNo, it.customerName, it.productName, it.currentStage, it.status).joinToString(" ").lowercase().contains(q)
        }
    }

    val nfReasonOptions = remember(configMasters) {
        val fromCfg = configMasters
            .filter { it.masterType == "NON_FEASIBILITY_REASON" && !it.status.equals("INACTIVE", true) }
            .map {
                val label = listOf(it.code, it.name).filter { s -> s.isNotBlank() }.joinToString(" — ")
                SearchableOption(value = label, label = label, badge = it.code.ifBlank { "NF" })
            }
        fromCfg.ifEmpty {
            NpdValidation.DEFAULT_NF_REASONS.map { SearchableOption(value = it, label = it, badge = "NF") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NPD — Sales Enquiry Feasibility",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = t.textPrimary
                )
                Text(
                    text = "Per-line feasibility, tooling cost, Item Master promotion, Sample PRCs & Indents",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textMeta
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        when (activeTab) {
                            NpdTab.NEW_ITEMS -> {
                                val rows = filteredNewItems.map { it ->
                                    listOf(
                                        it.itemCode,
                                        it.itemName,
                                        it.category,
                                        it.materialGrade,
                                        it.bomSummary,
                                        NpdValidation.extractEnquiryRefsForItem(it, enquiries).joinToString(", ") { e -> e.docNo },
                                        it.enquiryStatus
                                    )
                                }
                                PrintAndExportService.exportCsvAndShare(
                                    context = context,
                                    fileNamePrefix = "GVPL_NPD_NEW_ITEMS_$selectedFy",
                                    headers = listOf("Code", "Item Name", "Category", "Grade", "BOM Summary", "Enquiries", "Status"),
                                    rows = rows
                                ).onSuccess { viewModel.showMessage(it) }
                            }
                            NpdTab.SAMPLE_PRCS -> {
                                val rows = filteredSamplePrcs.map { p ->
                                    listOf(
                                        p.prcNo,
                                        p.soNo,
                                        p.customerName,
                                        p.productName,
                                        NpdValidation.formatQty(p.qty),
                                        p.currentStage,
                                        p.status
                                    )
                                }
                                PrintAndExportService.exportCsvAndShare(
                                    context = context,
                                    fileNamePrefix = "GVPL_NPD_SAMPLE_PRCS_$selectedFy",
                                    headers = listOf("PRC No", "Enquiry", "Customer", "Product", "Qty", "Stage", "Status"),
                                    rows = rows
                                ).onSuccess { viewModel.showMessage(it) }
                            }
                            else -> {
                                val rows = filteredEnquiries.map { se ->
                                    val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
                                    val links = NpdValidation.findEnquiryLinkedDocs(se, salesDocs, allPrcs, purchaseDocs)
                                    listOf(
                                        se.docNo,
                                        se.docDate,
                                        se.customerName,
                                        lines.joinToString("; ") { "${it.itemName} (${NpdValidation.formatQty(it.qty)} ${it.uom}, ${it.feasibilityStatus})" },
                                        NpdValidation.formatQty(lines.sumOf { it.qty }),
                                        se.feasibleStatus,
                                        se.status,
                                        links.activeQuotation?.docNo ?: "-",
                                        links.samplePrcs.joinToString(", ") { it.prcNo }.ifBlank { "-" },
                                        se.remark
                                    )
                                }
                                PrintAndExportService.exportCsvAndShare(
                                    context = context,
                                    fileNamePrefix = "GVPL_NPD_${activeTab.name}_$selectedFy",
                                    headers = listOf("Enq. No.", "Enq. Date", "Customer", "Items", "Total Qty", "Feasibility", "Status", "Quotation", "Sample PRCs", "Remark"),
                                    rows = rows
                                ).onSuccess { viewModel.showMessage(it) }
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("npd_csv_btn")
                ) {
                    Icon(GvplIcons.Download, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
                if (activeTab != NpdTab.NEW_ITEMS && activeTab != NpdTab.SAMPLE_PRCS) {
                    OutlinedButton(
                        onClick = {
                            val html = buildNpdFeasibilityPrintHtml(
                                company = company,
                                list = filteredEnquiries,
                                salesDocs = salesDocs,
                                prcs = allPrcs,
                                purchaseDocs = purchaseDocs,
                                statusTitle = activeTab.label,
                                fy = selectedFy
                            )
                            PrintAndExportService.printHtmlDocument(context, "GVPL NPD Feasibility (${activeTab.label})", html)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("npd_pdf_btn")
                    ) {
                        Icon(GvplIcons.PrintDoc, contentDescription = "Print Feasibility Register", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF")
                    }
                }
            }
        }

        if (!rbac.canDecideNpd) {
            Surface(
                color = t.warningBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = "Read-Only View: NPD Approve or Modify permission required for decisions. Admin required to reopen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary,
                    modifier = Modifier.padding(10.dp)
                )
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
            NpdKpiPill("Pending", "${pendingEnquiries.size}", BadgeTone.WARNING)
            NpdKpiPill("Accepted", "${acceptedEnquiries.size}", BadgeTone.SUCCESS)
            NpdKpiPill("Rejected", "${rejectedEnquiries.size}", BadgeTone.DANGER)
            NpdKpiPill("New Items", "${newEnquiryItems.size}", if (newEnquiryItems.isNotEmpty()) BadgeTone.INFO else BadgeTone.NEUTRAL)
            NpdKpiPill("Sample PRCs", "${samplePrcs.size} ($activeSamplePrcCount open)", BadgeTone.INFO)
        }

        // 6 Queue Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NpdTab.entries.forEach { tab ->
                val count = when (tab) {
                    NpdTab.PENDING -> pendingEnquiries.size
                    NpdTab.ACCEPTED -> acceptedEnquiries.size
                    NpdTab.REJECTED -> rejectedEnquiries.size
                    NpdTab.NEW_ITEMS -> newEnquiryItems.size
                    NpdTab.SAMPLE_PRCS -> samplePrcs.size
                    NpdTab.ALL -> enquiries.size
                }
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text("${tab.label} ($count)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = t.accentPrimary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("npd_tab_${tab.name.lowercase()}")
                )
            }
        }

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search enquiry, customer, item, drawing, PRC...") },
            singleLine = true,
            leadingIcon = { Icon(GvplIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("npd_search_input")
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                NpdTab.NEW_ITEMS -> {
                    if (filteredNewItems.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No New Enquiry Items",
                                subtitle = "Items flagged NEW_ENQUIRY in Item Master appear here until promoted to EXISTING."
                            )
                        }
                    } else {
                        itemsIndexed(filteredNewItems, key = { _, it -> it.id.ifBlank { it.itemCode } }) { _, item ->
                            val refs = remember(item, enquiries) { NpdValidation.extractEnquiryRefsForItem(item, enquiries) }
                            GvplCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text(
                                                "${item.itemCode.ifBlank { "NO-CODE" }} • ${item.category.ifBlank { "Valve" }} • Grade: ${item.materialGrade.ifBlank { "—" }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                        }
                                        StatusBadge("NEW_ENQUIRY", BadgeTone.INFO)
                                    }
                                    if (refs.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            refs.forEach { e ->
                                                StatusBadge("${e.docNo} (${e.feasibleStatus})", BadgeTone.NEUTRAL)
                                            }
                                        }
                                    }
                                    if (rbac.canPromoteItems) {
                                        Button(
                                            onClick = {
                                                if (promotingItemId != null) return@Button
                                                promotingItemId = item.id
                                                viewModel.promoteNewEnquiryItem(item) { promotingItemId = null }
                                            },
                                            enabled = promotingItemId != item.id,
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("npd_promote_item_${item.id}")
                                        ) {
                                            Icon(GvplIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (promotingItemId == item.id) "Promoting..." else "Promote to Existing")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                NpdTab.SAMPLE_PRCS -> {
                    if (filteredSamplePrcs.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No NPD Sample PRCs Yet",
                                subtitle = "Raise a Sample PRC from any Accepted enquiry to track prototype manufacturing here."
                            )
                        }
                    } else {
                        itemsIndexed(filteredSamplePrcs, key = { _, it -> it.id.ifBlank { it.prcNo } }) { _, prc ->
                            GvplCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prc.prcNo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                            Text("${prc.productName} • Enq: ${prc.soNo.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = t.textPrimary)
                                            Text(
                                                "${prc.customerName} • Qty: ${NpdValidation.formatQty(prc.qty)} • Stage: ${prc.currentStage.ifBlank { "—" }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                        }
                                        StatusBadge(
                                            prc.status.ifBlank { "PLANNING" },
                                            when (prc.status.uppercase()) {
                                                "COMPLETED" -> BadgeTone.SUCCESS
                                                "CANCELLED", "SHORT_CLOSED" -> BadgeTone.DANGER
                                                else -> BadgeTone.INFO
                                            }
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.openProductionPrcDesk() },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Open in Production PRC Desk")
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (filteredEnquiries.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No ${activeTab.label} Sales Enquiries",
                                subtitle = if (activeTab == NpdTab.PENDING) {
                                    "New customer enquiries logged in Sales will automatically queue here for NPD engineering feasibility."
                                } else {
                                    "Review pending enquiries to accept feasible items, record non-feasibility reasons, or reopen via Admin."
                                }
                            )
                        }
                    } else {
                        itemsIndexed(filteredEnquiries, key = { _, it -> it.id.ifBlank { it.docNo } }) { _, se ->
                            val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
                            val links = remember(se, salesDocs, allPrcs, purchaseDocs) {
                                NpdValidation.findEnquiryLinkedDocs(se, salesDocs, allPrcs, purchaseDocs)
                            }
                            val isCancelled = NpdValidation.isCancelledEnquiry(se)
                            val isLocked = NpdValidation.isClosedLockedEnquiry(se)
                            val isFeasible = se.feasibleStatus.equals("FEASIBLE", true)
                            val isNotFeasible = se.feasibleStatus.equals("NOT_FEASIBLE", true) || se.status.equals("REGRETTED", true)
                            val canEditDecision = rbac.canDecideNpd && (!isLocked || rbac.canReopenOrOverride)
                            val newItemsCount = remember(lines, items) {
                                NpdValidation.findMatchingNewEnquiryItems(lines, items).size
                            }
                            val totalToolCost = lines.sumOf { it.toolCost }

                            GvplCard(modifier = Modifier.fillMaxWidth().testTag("npd_card_${se.docNo}")) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(se.docNo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                            Text(se.customerName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                            Text(
                                                "${se.docDate}${if (se.refNo.isNotBlank()) " • Ref: ${se.refNo}" else ""}${if (se.deliveryDate.isNotBlank()) " • Target: ${se.deliveryDate}" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                        }
                                        StatusBadge(
                                            label = if (isCancelled) "CANCELLED" else se.feasibleStatus.ifBlank { "PENDING" },
                                            tone = when {
                                                isCancelled -> BadgeTone.NEUTRAL
                                                isFeasible -> BadgeTone.SUCCESS
                                                isNotFeasible -> BadgeTone.DANGER
                                                else -> BadgeTone.WARNING
                                            }
                                        )
                                    }

                                    // Linked Docs badges
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (newItemsCount > 0) StatusBadge("$newItemsCount NEW ITEM(S)", BadgeTone.INFO)
                                        if (totalToolCost > 0.0) StatusBadge("Tool: ₹${NpdValidation.formatQty(totalToolCost)}", BadgeTone.NEUTRAL)
                                        links.activeQuotation?.let { StatusBadge("QT: ${it.docNo}", BadgeTone.INFO) }
                                        if (links.samplePrcs.isNotEmpty()) {
                                            StatusBadge("PRC: ${links.samplePrcs.size} (${links.activeSamplePrcs.size} open)", BadgeTone.INFO)
                                        }
                                        if (links.indents.isNotEmpty()) {
                                            StatusBadge("IND: ${links.indents.size} (${links.activeIndents.size} open)", BadgeTone.WARNING)
                                        }
                                    }

                                    // Line items preview
                                    lines.take(3).forEach { ln ->
                                        Text(
                                            "• ${ln.itemName} — ${NpdValidation.formatQty(ln.qty)} ${ln.uom} (Drg: ${ln.drawingReceipt}, ${ln.feasibilityStatus.ifBlank { "PENDING" }})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                    if (lines.size > 3) {
                                        Text("+${lines.size - 3} more line(s)", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                    }

                                    if (se.remark.isNotBlank()) {
                                        Text(se.remark, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                    }

                                    HorizontalDivider(color = t.border)

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (canEditDecision && (!isFeasible || isLocked)) {
                                            Button(
                                                onClick = { approveTarget = se },
                                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_approve_${se.docNo}")
                                            ) {
                                                Text(if (isFeasible) "Edit Review" else "Feasible")
                                            }
                                        }
                                        if (canEditDecision && isFeasible && !isLocked) {
                                            OutlinedButton(
                                                onClick = { approveTarget = se },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Review Lines")
                                            }
                                        }
                                        if (canEditDecision && !isNotFeasible && !isCancelled) {
                                            Button(
                                                onClick = { rejectTarget = se },
                                                colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk),
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_reject_${se.docNo}")
                                            ) {
                                                Text("Reject")
                                            }
                                        }
                                        if (!isCancelled && !isNotFeasible && isFeasible && rbac.canWriteSales && links.activeQuotation == null) {
                                            Button(
                                                onClick = { viewModel.requestSalesQuotationFromEnquiry(se) },
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_quote_${se.docNo}")
                                            ) {
                                                Text("Quotation")
                                            }
                                        }
                                        if (!isCancelled && !isNotFeasible && isFeasible && lines.isNotEmpty() && rbac.canWriteProduction) {
                                            OutlinedButton(
                                                onClick = { handoffTarget = true to se },
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_sample_prc_${se.docNo}")
                                            ) {
                                                Text("Sample PRC")
                                            }
                                        }
                                        if (!isCancelled && !isNotFeasible && isFeasible && lines.isNotEmpty() && rbac.canWritePurchase) {
                                            OutlinedButton(
                                                onClick = { handoffTarget = false to se },
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_indent_${se.docNo}")
                                            ) {
                                                Text("Indent")
                                            }
                                        }
                                        if (rbac.canReopenOrOverride && (isFeasible || isNotFeasible || isLocked)) {
                                            OutlinedButton(
                                                onClick = { reopenTarget = se },
                                                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_reopen_${se.docNo}")
                                            ) {
                                                Text("Reopen")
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
    }

    approveTarget?.let { target ->
        NpdApproveDialog(
            enquiry = target,
            items = items,
            rbac = rbac,
            onConfirm = { note, promote, updatedLines, targetDate, leadDays, overrideReason, onDone ->
                viewModel.approveNpdEnquiry(
                    enquiry = target,
                    engineeringNote = note,
                    promoteNewItems = promote,
                    updatedLines = updatedLines,
                    targetDate = targetDate,
                    estLeadTimeDays = leadDays,
                    overrideReason = overrideReason,
                    onDone = onDone
                )
            },
            onDismiss = { approveTarget = null }
        )
    }

    rejectTarget?.let { target ->
        NpdRejectDialog(
            enquiry = target,
            reasonOptions = nfReasonOptions,
            configMasters = configMasters,
            salesDocs = salesDocs,
            prcs = allPrcs,
            rbac = rbac,
            onQuickAddReason = { code, name ->
                viewModel.saveConfigMaster(
                    ConfigMasterRecord(
                        masterType = "NON_FEASIBILITY_REASON",
                        code = code,
                        name = name,
                        category = "NON_FEASIBILITY_REASON",
                        status = "ACTIVE"
                    )
                )
            },
            onConfirm = { reason, details, overrideReason, onDone ->
                viewModel.rejectNpdEnquiry(target, reason, details, overrideReason, onDone)
            },
            onDismiss = { rejectTarget = null }
        )
    }

    reopenTarget?.let { target ->
        NpdReopenDialog(
            enquiry = target,
            rbac = rbac,
            onConfirm = { reason, onDone ->
                viewModel.reopenNpdEnquiry(target, reason, onDone)
            },
            onDismiss = { reopenTarget = null }
        )
    }

    handoffTarget?.let { (isSamplePrc, target) ->
        NpdHandoffLinePickerDialog(
            isSamplePrc = isSamplePrc,
            enquiry = target,
            prcs = allPrcs,
            purchaseDocs = purchaseDocs,
            rbac = rbac,
            onConfirm = { line, qty ->
                if (isSamplePrc) {
                    viewModel.requestSamplePrcFromEnquiry(target, line.itemName, qty, line.itemId)
                } else {
                    viewModel.requestPurchaseIndentFromEnquiry(target, line.itemName, qty, line.uom.ifBlank { "NOS" }, line.itemId)
                }
            },
            onDismiss = { handoffTarget = null }
        )
    }
}

@Composable
private fun NpdKpiPill(label: String, value: String, tone: BadgeTone) {
    val t = LocalGvplTheme.current
    Surface(
        color = t.cardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, t.border)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
            Spacer(Modifier.height(2.dp))
            StatusBadge(value, tone)
        }
    }
}

private fun buildNpdFeasibilityPrintHtml(
    company: CompanyInfo,
    list: List<SalesDocRecord>,
    salesDocs: List<SalesDocRecord>,
    prcs: List<PrcRecord>,
    purchaseDocs: List<PurchaseDocRecord>,
    statusTitle: String,
    fy: String
): String {
    val esc = NpdValidation::escapeHtml
    val rowsHtml = if (list.isEmpty()) {
        "<tr><td colspan='8' style='text-align:center;color:#64748b;padding:16px;'>No enquiries in ${esc(statusTitle)} queue.</td></tr>"
    } else {
        list.mapIndexed { idx, se ->
            val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
            val links = NpdValidation.findEnquiryLinkedDocs(se, salesDocs, prcs, purchaseDocs)
            val itemsSummary = lines.joinToString("<br/>") {
                "${esc(it.itemName)} (${esc(NpdValidation.formatQty(it.qty))} ${esc(it.uom)}, Drg: ${esc(it.drawingReceipt)}, ${esc(it.feasibilityStatus.ifBlank { "PENDING" })})"
            }
            val totalQty = NpdValidation.formatQty(lines.sumOf { it.qty })
            val linkSummary = listOfNotNull(
                links.activeQuotation?.let { "QT: ${esc(it.docNo)}" },
                links.samplePrcs.takeIf { it.isNotEmpty() }?.let { "PRC: ${esc(it.joinToString(", ") { p -> p.prcNo })}" },
                links.indents.takeIf { it.isNotEmpty() }?.let { "IND: ${esc(it.joinToString(", ") { d -> d.docNo })}" }
            ).joinToString("<br/>").ifBlank { "-" }
            """
            <tr>
              <td>${idx + 1}</td>
              <td><strong>${esc(se.docNo)}</strong><br/>${esc(se.docDate)}</td>
              <td>${esc(se.customerName)}</td>
              <td>$itemsSummary</td>
              <td style="text-align:right;font-weight:bold;">$totalQty</td>
              <td><strong>${esc(se.feasibleStatus)}</strong><br/>${esc(se.status)}</td>
              <td>$linkSummary</td>
              <td>${esc(se.remark.ifBlank { "-" })}</td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")
    }
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8" />
          <style>
            @page { size: A4 landscape; margin: 10mm; }
            body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; color: #0f172a; font-size: 11px; margin: 0; }
            .wrap { border: 1.5px solid #1e293b; padding: 10px; }
            .lh img { width: 100%; height: auto; display: block; border-bottom: 1.5px solid #1e293b; margin-bottom: 8px; }
            .hdr { display: flex; justify-content: space-between; align-items: center; background: #f1f5f9; padding: 8px 10px; border: 1px solid #cbd5e1; margin-bottom: 10px; }
            table { width: 100%; border-collapse: collapse; }
            th, td { border: 1px solid #475569; padding: 6px; vertical-align: top; }
            th { background: #e2e8f0; text-align: left; }
          </style>
        </head>
        <body>
          <div class="wrap">
            <div class="lh"><img src="__GVPL_LETTERHEAD_DATA_URI__" alt="${esc(company.companyName)}" /></div>
            <div class="hdr">
              <div><strong>NPD SALES ENQUIRY FEASIBILITY REGISTER — ${esc(statusTitle.uppercase())}</strong></div>
              <div>FY ${esc(fy)} | ${esc(company.companyName)}</div>
            </div>
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Enquiry No. &amp; Date</th>
                  <th>Customer Name</th>
                  <th>Item Details &amp; Feasibility</th>
                  <th style="text-align:right;">Total Qty</th>
                  <th>Status</th>
                  <th>Linked Docs</th>
                  <th>Engineering Remarks</th>
                </tr>
              </thead>
              <tbody>$rowsHtml</tbody>
            </table>
          </div>
        </body>
        </html>
    """.trimIndent()
}
