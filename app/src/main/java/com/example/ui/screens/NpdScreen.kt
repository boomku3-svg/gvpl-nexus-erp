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
import androidx.compose.material3.Checkbox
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
import com.example.data.GvplUserCatalog
import com.example.data.IndentPrefillDraft
import com.example.data.ItemRecord
import com.example.data.SalesDocRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel

private enum class NpdTab(val label: String) {
    PENDING("Pending"),
    ACCEPTED("Accepted"),
    REJECTED("Rejected")
}

private val DEFAULT_NF_REASONS = listOf(
    "NF - 001 — Manufacturing facility not available.",
    "NF - 002 — Critical Parts",
    "NF - 003 — Customer's stringent requirement",
    "NF - 004 — Not suitable for our machines."
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NpdScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()

    val canModifyNpd = remember(session) {
        GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, "NPD", 'M') ||
            GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, "Packing & Dispatch", 'M')
    }
    val canCreateSalesOrPrc = remember(session) {
        viewModel.canCurrentUserWrite("Packing & Dispatch") || viewModel.canCurrentUserWrite("Production")
    }

    val enquiries = remember(salesDocs) {
        salesDocs.filter { it.docType.equals("ENQUIRY", true) }
    }
    val newEnquiryItemCount = remember(items) {
        items.count { it.enquiryStatus.equals("NEW_ENQUIRY", true) }
    }

    var activeTab by remember { mutableStateOf(NpdTab.PENDING) }
    var searchQuery by remember { mutableStateOf("") }
    var approveTarget by remember { mutableStateOf<SalesDocRecord?>(null) }
    var rejectTarget by remember { mutableStateOf<SalesDocRecord?>(null) }

    LaunchedEffect(activeTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.NPD,
            subTab = activeTab.label,
            searchQuery = searchQuery
        )
    }

    val pendingEnquiries = remember(enquiries) {
        enquiries.filter {
            it.feasibleStatus.equals("PENDING", true) && !it.status.equals("REGRETTED", true)
        }
    }
    val acceptedEnquiries = remember(enquiries) {
        enquiries.filter { it.feasibleStatus.equals("FEASIBLE", true) }
    }
    val rejectedEnquiries = remember(enquiries) {
        enquiries.filter {
            it.feasibleStatus.equals("NOT_FEASIBLE", true) || it.status.equals("REGRETTED", true)
        }
    }

    val currentList = remember(activeTab, pendingEnquiries, acceptedEnquiries, rejectedEnquiries, searchQuery) {
        val base = when (activeTab) {
            NpdTab.PENDING -> pendingEnquiries
            NpdTab.ACCEPTED -> acceptedEnquiries
            NpdTab.REJECTED -> rejectedEnquiries
        }
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) base
        else base.filter { se ->
            se.docNo.lowercase().contains(q) ||
                se.customerName.lowercase().contains(q) ||
                se.itemsJson.lowercase().contains(q) ||
                se.remark.lowercase().contains(q)
        }
    }

    val nfReasonOptions = remember(configMasters) {
        val fromCfg = configMasters
            .filter { it.masterType == "NON_FEASIBILITY_REASON" && it.status != "INACTIVE" }
            .map {
                val label = listOf(it.code, it.name).filter { s -> s.isNotBlank() }.joinToString(" — ")
                SearchableOption(value = label, label = label, badge = it.code.ifBlank { "NF" })
            }
        fromCfg.ifEmpty {
            DEFAULT_NF_REASONS.map { SearchableOption(value = it, label = it, badge = "NF") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Header + Export / Print actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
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
                    text = "Engineering review synced with Sales Enquiries, Item Master, Sample PRC & Purchase",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textMeta
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val rows = currentList.map { se ->
                            val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
                            val totalQty = lines.sumOf { it.qty }
                            listOf(
                                se.docNo,
                                se.docDate,
                                se.customerName,
                                lines.joinToString("; ") { "${it.itemName} (${it.qty.toInt()} ${it.uom})" },
                                totalQty.toInt().toString(),
                                se.feasibleStatus,
                                se.status,
                                se.remark
                            )
                        }
                        PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_NPD_${activeTab.name}_$selectedFy",
                            headers = listOf("Enq. No.", "Enq. Date", "Customer Name", "Item Details", "Total Qty", "Feasibility", "Status", "Engineering Remark"),
                            rows = rows
                        ).onSuccess { viewModel.showMessage(it) }
                    },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("npd_csv_btn")
                ) {
                    Icon(GvplIcons.Download, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
                OutlinedButton(
                    onClick = {
                        val html = buildNpdFeasibilityPrintHtml(company, currentList, activeTab.label, selectedFy)
                        PrintAndExportService.printHtmlDocument(context, "GVPL NPD Feasibility (${activeTab.label})", html)
                    },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("npd_pdf_btn")
                ) {
                    Icon(GvplIcons.PrintDoc, contentDescription = "Print Feasibility Register", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PDF")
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
            NpdKpiPill("Pending Review", "${pendingEnquiries.size}", BadgeTone.WARNING)
            NpdKpiPill("Accepted (Feasible)", "${acceptedEnquiries.size}", BadgeTone.SUCCESS)
            NpdKpiPill("Rejected", "${rejectedEnquiries.size}", BadgeTone.DANGER)
            NpdKpiPill("New Enquiry Items", "$newEnquiryItemCount", if (newEnquiryItemCount > 0) BadgeTone.INFO else BadgeTone.NEUTRAL)
        }

        // 3 Queue Tabs: Pending | Accepted | Rejected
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
                }
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text("${tab.label} ($count)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = t.accentPrimary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("npd_tab_${tab.name.lowercase()}")
                )
            }
        }

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search enquiry no, customer, valve item, drawing, grade...") },
            singleLine = true,
            leadingIcon = { Icon(GvplIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("npd_search_input")
        )

        // List
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (currentList.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${activeTab.label} Sales Enquiries",
                        subtitle = if (activeTab == NpdTab.PENDING) {
                            "New customer enquiries logged in Sales will automatically queue here for NPD engineering feasibility."
                        } else {
                            "Review pending enquiries to accept feasible items or record non-feasibility reasons."
                        }
                    )
                }
            } else {
                itemsIndexed(currentList, key = { _, it -> it.id.ifBlank { it.docNo } }) { idx, se ->
                    val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
                    val totalQty = lines.sumOf { it.qty }
                    val newItemsInEnq = lines.count { ln ->
                        items.any {
                            ((ln.itemId.isNotBlank() && it.id == ln.itemId) || it.itemName.equals(ln.itemName, true)) &&
                                it.enquiryStatus.equals("NEW_ENQUIRY", true)
                        }
                    }
                    GvplCard(
                        modifier = Modifier.testTag("npd_card_$idx")
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${se.docNo} | ${se.docDate}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = se.customerName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = t.accentPrimary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusBadge(
                                        label = when {
                                            se.feasibleStatus.equals("FEASIBLE", true) -> "FEASIBLE"
                                            se.feasibleStatus.equals("NOT_FEASIBLE", true) || se.status.equals("REGRETTED", true) -> "NOT FEASIBLE"
                                            else -> "PENDING REVIEW"
                                        },
                                        tone = when {
                                            se.feasibleStatus.equals("FEASIBLE", true) -> BadgeTone.SUCCESS
                                            se.feasibleStatus.equals("NOT_FEASIBLE", true) || se.status.equals("REGRETTED", true) -> BadgeTone.DANGER
                                            else -> BadgeTone.WARNING
                                        }
                                    )
                                    if (newItemsInEnq > 0) {
                                        StatusBadge("$newItemsInEnq NEW ENQUIRY ITEM", BadgeTone.INFO)
                                    }
                                }
                            }

                            HorizontalDivider(color = t.border.copy(alpha = 0.6f))

                            // Line items breakdown
                            lines.forEach { ln ->
                                val matched = items.firstOrNull {
                                    (ln.itemId.isNotBlank() && it.id == ln.itemId) || it.itemName.equals(ln.itemName, true)
                                }
                                Surface(
                                    color = t.headerSurface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = ln.itemName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = t.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${ErpFormatters.qty(ln.qty)} ${ln.uom}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = t.accentPrimary
                                            )
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (ln.partDrgNo.isNotBlank()) StatusBadge("Drg: ${ln.partDrgNo}", BadgeTone.NEUTRAL)
                                            if (ln.materialGrade.isNotBlank()) StatusBadge("Grade: ${ln.materialGrade}", BadgeTone.NEUTRAL)
                                            StatusBadge("Drawing: ${ln.drawingReceipt}", if (ln.drawingReceipt == "YES") BadgeTone.SUCCESS else BadgeTone.WARNING)
                                            if (ln.toolCost > 0.0) StatusBadge("Tool: ${ErpFormatters.inrCompact(ln.toolCost)}", BadgeTone.INFO)
                                            if (matched != null) {
                                                StatusBadge(
                                                    label = "${matched.enquiryStatus} | Stk ${matched.stockQty.toInt()}",
                                                    tone = if (matched.enquiryStatus == "NEW_ENQUIRY") BadgeTone.INFO else BadgeTone.NEUTRAL
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (se.remark.isNotBlank()) {
                                Text(
                                    text = "Remarks: ${se.remark}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }

                            Text(
                                text = "Total Qty: ${ErpFormatters.qty(totalQty)} | Ref: ${se.refNo.ifBlank { "-" }} | Target: ${se.deliveryDate.ifBlank { "-" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )

                            // Actions row
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (canModifyNpd && !se.feasibleStatus.equals("FEASIBLE", true)) {
                                    Button(
                                        onClick = { approveTarget = se },
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                        modifier = Modifier.heightIn(min = 44.dp).testTag("npd_accept_btn_$idx")
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Accept Feasible")
                                    }
                                }
                                if (canModifyNpd && !se.feasibleStatus.equals("NOT_FEASIBLE", true)) {
                                    OutlinedButton(
                                        onClick = { rejectTarget = se },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = t.dangerInk),
                                        border = BorderStroke(1.dp, t.dangerInk),
                                        modifier = Modifier.heightIn(min = 44.dp).testTag("npd_reject_btn_$idx")
                                    ) {
                                        Icon(GvplIcons.CloseX, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reject")
                                    }
                                }
                                if (se.feasibleStatus.equals("FEASIBLE", true) && canCreateSalesOrPrc) {
                                    OutlinedButton(
                                        onClick = { viewModel.requestSalesQuotationFromEnquiry(se) },
                                        modifier = Modifier.heightIn(min = 44.dp).testTag("npd_quote_btn_$idx")
                                    ) {
                                        Icon(GvplIcons.SalesOrder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Create Quotation")
                                    }
                                    val firstLine = lines.firstOrNull()
                                    if (firstLine != null) {
                                        OutlinedButton(
                                            onClick = { viewModel.requestSamplePrcFromEnquiry(se, firstLine.itemName, firstLine.qty) },
                                            modifier = Modifier.heightIn(min = 44.dp).testTag("npd_sample_prc_btn_$idx")
                                        ) {
                                            Icon(GvplIcons.Production, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Sample PRC (NPD)")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.requestPurchaseIndent(
                                                    IndentPrefillDraft(
                                                        itemName = firstLine.itemName,
                                                        itemType = "Raw Material",
                                                        uom = firstLine.uom.ifBlank { "NOS" },
                                                        qty = firstLine.qty.coerceAtLeast(1.0),
                                                        remark = "NPD Tooling / Sample RM for ${se.docNo} (${se.customerName})",
                                                        sourceLabel = "NPD Feasibility"
                                                    )
                                                )
                                            },
                                            modifier = Modifier.heightIn(min = 44.dp).testTag("npd_indent_btn_$idx")
                                        ) {
                                            Icon(GvplIcons.Purchase, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Raise Purchase Indent")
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
        NpdAcceptDialog(
            enquiry = target,
            items = items,
            onConfirm = { note, promote ->
                viewModel.approveNpdEnquiry(target, note, promote)
                approveTarget = null
            },
            onDismiss = { approveTarget = null }
        )
    }

    rejectTarget?.let { target ->
        NpdRejectDialog(
            enquiry = target,
            reasonOptions = nfReasonOptions,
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
            onConfirm = { reason, details ->
                viewModel.rejectNpdEnquiry(target, reason, details)
                rejectTarget = null
            },
            onDismiss = { rejectTarget = null }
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

@Composable
private fun NpdAcceptDialog(
    enquiry: SalesDocRecord,
    items: List<ItemRecord>,
    onConfirm: (note: String, promoteNewItems: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val lines = remember(enquiry) { GvplSalesCatalog.parseSalesLines(enquiry.itemsJson) }
    val newEnquiryMatches = remember(lines, items) {
        lines.mapNotNull { ln ->
            items.firstOrNull {
                ((ln.itemId.isNotBlank() && it.id == ln.itemId) || it.itemName.equals(ln.itemName, true)) &&
                    it.enquiryStatus.equals("NEW_ENQUIRY", true)
            }
        }.distinctBy { it.id }
    }

    var engineeringNote by remember { mutableStateOf("") }
    var promoteNewItems by remember { mutableStateOf(true) }

    ErpFormDialog(
        title = "Approve NPD Feasibility — ${enquiry.docNo}",
        confirmLabel = "Mark Feasible",
        onDismiss = onDismiss,
        onConfirm = { onConfirm(engineeringNote, promoteNewItems) }
    ) {
        Text(
            text = "Customer: ${enquiry.customerName}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = t.textPrimary
        )
        lines.forEach { ln ->
            val matched = items.firstOrNull { it.itemName.equals(ln.itemName, true) }
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(
                        "${ln.itemName} (${ln.qty.toInt()} ${ln.uom})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textPrimary
                    )
                    Text(
                        "BOM: ${matched?.bomSummary?.ifBlank { "Standard route" } ?: "Not linked"} | Stock: ${matched?.stockQty?.toInt() ?: 0}",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }
            }
        }
        if (newEnquiryMatches.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = promoteNewItems,
                    onCheckedChange = { promoteNewItems = it }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Promote ${newEnquiryMatches.size} NEW_ENQUIRY item(s) to EXISTING",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textPrimary
                    )
                    Text(
                        newEnquiryMatches.joinToString(", ") { it.itemName },
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }
            }
        }
        ErpTextField(
            value = engineeringNote,
            onValueChange = { engineeringNote = it },
            label = "Engineering Feasibility Notes / Tooling Remarks",
            singleLine = false,
            minLines = 2
        )
    }
}

@Composable
private fun NpdRejectDialog(
    enquiry: SalesDocRecord,
    reasonOptions: List<SearchableOption>,
    onQuickAddReason: (code: String, name: String) -> Unit,
    onConfirm: (reason: String, details: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedReason by remember { mutableStateOf(reasonOptions.firstOrNull()?.value.orEmpty()) }
    var details by remember { mutableStateOf("") }
    var showAddReason by remember { mutableStateOf(false) }
    var newReasonCode by remember { mutableStateOf("NF - ${reasonOptions.size + 1}".padEnd(6)) }
    var newReasonName by remember { mutableStateOf("") }

    ErpFormDialog(
        title = "Reject Enquiry (Not Feasible) — ${enquiry.docNo}",
        confirmLabel = "Confirm Rejection",
        confirmEnabled = selectedReason.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = { onConfirm(selectedReason, details) }
    ) {
        ErpSearchableDropdownField(
            label = "Non-Feasibility Reason *",
            selectedValue = selectedReason,
            options = reasonOptions,
            onSelect = { selectedReason = it },
            placeholder = "Search reason...",
            onAddNewWithQuery = { query ->
                newReasonName = query
                showAddReason = true
            },
            addNewLabel = "+ Add Non-Feasibility Reason"
        )
        if (showAddReason) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(newReasonCode, { newReasonCode = it }, "Code", modifier = Modifier.weight(0.35f))
                ErpTextField(newReasonName, { newReasonName = it }, "Reason Description", modifier = Modifier.weight(0.65f))
            }
            Button(
                onClick = {
                    val code = newReasonCode.trim().ifBlank { "NF" }
                    val name = newReasonName.trim()
                    if (name.isNotBlank()) {
                        onQuickAddReason(code, name)
                        selectedReason = "$code — $name"
                        showAddReason = false
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
            ) {
                Text("Save Reason to Master")
            }
        }
        ErpTextField(
            value = details,
            onValueChange = { details = it },
            label = "Technical Justification / Customer Feedback",
            singleLine = false,
            minLines = 2
        )
    }
}

private fun buildNpdFeasibilityPrintHtml(
    company: CompanyInfo,
    list: List<SalesDocRecord>,
    statusTitle: String,
    fy: String
): String {
    fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    val rowsHtml = if (list.isEmpty()) {
        "<tr><td colspan='7' style='text-align:center;color:#64748b;padding:16px;'>No enquiries in ${esc(statusTitle)} queue.</td></tr>"
    } else {
        list.mapIndexed { idx, se ->
            val lines = GvplSalesCatalog.parseSalesLines(se.itemsJson)
            val itemsSummary = lines.joinToString("<br/>") {
                "${esc(it.itemName)} (${it.qty.toInt()} ${esc(it.uom)}, Drg: ${esc(it.drawingReceipt)})"
            }
            val totalQty = lines.sumOf { it.qty }.toInt()
            """
            <tr>
              <td>${idx + 1}</td>
              <td><strong>${esc(se.docNo)}</strong><br/>${esc(se.docDate)}</td>
              <td>${esc(se.customerName)}</td>
              <td>$itemsSummary</td>
              <td style="text-align:right;font-weight:bold;">$totalQty</td>
              <td><strong>${esc(se.feasibleStatus)}</strong><br/>${esc(se.status)}</td>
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
                  <th>Enquiry No. & Date</th>
                  <th>Customer Name</th>
                  <th>Item Details & Drawing Status</th>
                  <th style="text-align:right;">Total Qty</th>
                  <th>Feasibility / Status</th>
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
