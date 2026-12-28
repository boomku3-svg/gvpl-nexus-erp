package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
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
import com.example.data.ErpDestination
import com.example.data.EnterpriseEngines
import com.example.data.GvplPurchaseCatalog
import com.example.data.PoBucketTab
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseValidation
import com.example.services.PrintAndExportService
import com.example.services.ShareAndLabelService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.CloudWindowFooterBar
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private data class ExpandedPoRow(
    val key: String,
    val doc: PurchaseDocRecord,
    val line: PurchaseLineItem,
    val lineIndex: Int,
    val totalLines: Int,
    val pendingQty: Double
)

@Composable
fun PurchaseModuleScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val docs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val allDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val pendingIndentPrefill by viewModel.pendingIndentPrefill.collectAsStateWithLifecycle()
    val agentDraftAction by viewModel.agentDraftAction.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()
    val canWritePurchase = remember(session) { viewModel.canCurrentUserWrite("Purchase") }
    val canModifyPurchase = remember(session) { viewModel.canCurrentUserModify("Purchase") }
    val canDeletePurchase = remember(session) { viewModel.canCurrentUserDelete("Purchase") }
    val canApprovePurchase = remember(session) { viewModel.canCurrentUserApprove("Purchase") }
    val isAdmin = session.isAdmin
    val actorName = session.member?.displayName?.ifBlank { "GVPL" } ?: "GVPL"

    var section by remember { mutableStateOf("PO") } // INDENT | RFQ | PO
    var indentStatusTab by remember { mutableStateOf("PENDING") }
    var rfqStatusTab by remember { mutableStateOf("PENDING") }
    var poStatusTab by remember { mutableStateOf("PENDING") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIndentIds by remember { mutableStateOf(setOf<String>()) }

    // Modal state
    var editingIndent by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var editingRfq by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var quotationRfq by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var editingPo by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var receivePo by remember { mutableStateOf<PurchaseDocRecord?>(null) }
    var conversionSourceDocs by remember { mutableStateOf<List<PurchaseDocRecord>>(emptyList()) }
    var historyItemName by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val norm = sub.uppercase()
        if (norm in listOf("INDENT", "RFQ", "PO", "AVL", "VENDOR_SCORECARD")) {
            section = if (norm == "VENDOR_SCORECARD") "AVL" else norm
            selectedIndentIds = emptySet()
        }
    }

    LaunchedEffect(section, indentStatusTab, rfqStatusTab, poStatusTab, searchQuery) {
        val statusTab = when (section) {
            "INDENT" -> indentStatusTab
            "RFQ" -> rfqStatusTab
            else -> poStatusTab
        }
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.PURCHASE,
            subTab = "$section ($statusTab)",
            searchQuery = searchQuery
        )
    }

    val effectiveDocs = remember(docs, allDocs) {
        if (docs.isNotEmpty()) docs else allDocs
    }
    val indents = remember(effectiveDocs) { effectiveDocs.filter { it.docType.equals("INDENT", true) } }
    val rfqs = remember(effectiveDocs) { effectiveDocs.filter { it.docType.equals("RFQ", true) } }
    val pos = remember(effectiveDocs) { effectiveDocs.filter { it.docType.equals("PO", true) } }

    val filteredIndents = remember(indents, indentStatusTab, searchQuery) {
        indents.filter { d ->
            d.status.trim().uppercase() == indentStatusTab && matchesSearch(d, searchQuery)
        }
    }

    val filteredRfqs = remember(rfqs, rfqStatusTab, searchQuery) {
        rfqs.filter { d ->
            val st = d.status.trim().uppercase()
            val feas = PurchaseDocRecord.normalizeFeasible(d.feasible)
            val tabOk = when (rfqStatusTab) {
                "REJECTED" -> st == "REJECTED" || feas.equals("NO", ignoreCase = true)
                else -> st == rfqStatusTab
            }
            tabOk && matchesSearch(d, searchQuery)
        }
    }

    // Per-line PO expansion matching GVPL ERP (APPROVED POs split completed/short-closed/open lines accurately)
    val allExpandedPoRows = remember(pos) {
        val out = mutableListOf<ExpandedPoRow>()
        pos.forEach { doc ->
            val lines = GvplPurchaseCatalog.parsePurchaseLineItems(doc)
            val effectiveLines = if (lines.isEmpty()) {
                listOf(
                    PurchaseLineItem(
                        id = "ln_1",
                        itemName = doc.itemName,
                        uom = doc.uom,
                        qty = doc.orderQty,
                        receiveQty = doc.receiveQty,
                        rate = doc.rate,
                        deliveryDate = doc.deliveryDate,
                        remark = doc.remark
                    )
                )
            } else lines

            effectiveLines.forEachIndexed { idx, line ->
                val pend = (line.qty - line.receiveQty).coerceAtLeast(0.0)
                out.add(ExpandedPoRow("${doc.id}_${line.id}_$idx", doc, line, idx, effectiveLines.size, pend))
            }
        }
        out
    }

    val expandedPoRows = remember(allExpandedPoRows, poStatusTab, searchQuery) {
        val bucket = when (poStatusTab) {
            "PENDING" -> PoBucketTab.PENDING
            "APPROVED" -> PoBucketTab.APPROVED
            "COMPLETED" -> PoBucketTab.COMPLETED
            "SHORT_CLOSE" -> PoBucketTab.SHORT_CLOSE
            else -> PoBucketTab.PENDING
        }
        val q = searchQuery.trim()
        allExpandedPoRows.filter { row ->
            val belongs = PurchaseValidation.poLineBucketMatches(row.doc.status, row.line, bucket)
            val queryOk = q.isBlank() ||
                row.doc.docNo.contains(q, true) ||
                row.doc.partyName.contains(q, true) ||
                row.line.itemName.contains(q, true) ||
                row.doc.indentRefNo.contains(q, true) ||
                row.line.remark.contains(q, true)
            belongs && queryOk
        }
    }

    val fy = selectedFy
    val today = viewModel.todayStr()

    LaunchedEffect(pendingIndentPrefill, fy) {
        val draft = pendingIndentPrefill ?: return@LaunchedEffect
        viewModel.consumeIndentPrefill()
        section = "INDENT"
        val qtyVal = if (draft.qty > 0.0) draft.qty else 10.0
        val matchedItem = itemsList.firstOrNull { it.itemName.equals(draft.itemName, ignoreCase = true) }
        editingIndent = PurchaseDocRecord(
            docType = "INDENT",
            docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "INDENT", fy),
            docDate = today,
            deliveryDate = today,
            itemName = draft.itemName,
            uom = draft.uom.ifBlank { matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS" },
            orderQty = qtyVal,
            pendingQty = qtyVal,
            status = "PENDING",
            remark = draft.remark
        )
    }

    LaunchedEffect(agentDraftAction, fy) {
        val act = agentDraftAction ?: return@LaunchedEffect
        if (act.type.equals("OPEN_PR", ignoreCase = true)) {
            viewModel.consumeAgentDraftAction()
            section = "INDENT"
            val itemName = act.payload["itemName"].orEmpty()
            val qtyVal = act.payload["qty"]?.toDoubleOrNull() ?: 10.0
            val matchedItem = itemsList.firstOrNull { it.itemName.equals(itemName, ignoreCase = true) }
            editingIndent = PurchaseDocRecord(
                docType = "INDENT",
                docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "INDENT", fy),
                docDate = today,
                deliveryDate = today,
                itemName = itemName,
                uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                orderQty = qtyVal,
                pendingQty = qtyVal,
                status = "PENDING",
                remark = act.payload["remark"].orEmpty()
            )
        }
    }

    fun startConvertIndentsTo(targetType: String) {
        val chosen = filteredIndents.filter { it.id in selectedIndentIds }
        if (chosen.isEmpty()) return
        val convertedLines = chosen.mapIndexed { idx, ind ->
            val parsed = GvplPurchaseCatalog.parsePurchaseLineItems(ind).firstOrNull()
            PurchaseLineItem(
                id = "ln_${idx + 1}",
                itemType = parsed?.itemType ?: "Raw Material",
                itemName = ind.itemName,
                hsnCode = parsed?.hsnCode.orEmpty(),
                materialGrade = parsed?.materialGrade.orEmpty(),
                uom = ind.uom.ifBlank { "NOS" },
                qty = ind.orderQty,
                rate = parsed?.rate ?: ind.rate,
                gstPercent = parsed?.gstPercent ?: 18.0,
                deliveryDate = ind.deliveryDate,
                remark = ind.remark
            )
        }
        val refs = chosen.joinToString(", ") { it.docNo }
        conversionSourceDocs = chosen
        if (targetType == "RFQ") {
            editingRfq = PurchaseDocRecord(
                docType = "RFQ",
                docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "RFQ", fy),
                docDate = today,
                indentRefNo = refs,
                itemName = GvplPurchaseCatalog.summarizeLineItemName(convertedLines),
                uom = convertedLines.firstOrNull()?.uom ?: "NOS",
                orderQty = convertedLines.sumOf { it.qty },
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(convertedLines),
                status = "PENDING"
            )
        } else {
            editingPo = PurchaseDocRecord(
                docType = "PO",
                docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "PO", fy),
                docDate = today,
                indentRefNo = refs,
                refNo = refs,
                refDate = today,
                itemName = GvplPurchaseCatalog.summarizeLineItemName(convertedLines),
                uom = convertedLines.firstOrNull()?.uom ?: "NOS",
                orderQty = convertedLines.sumOf { it.qty },
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(convertedLines),
                status = "PENDING"
            )
        }
    }

    fun startConvertRfqToPo(rfq: PurchaseDocRecord) {
        val rfqLines = GvplPurchaseCatalog.parsePurchaseLineItems(rfq).map { l ->
            l.copy(rate = if (l.rate > 0.0) l.rate else rfq.rate, deliveryDate = l.deliveryDate.ifBlank { rfq.deliveryDate })
        }
        conversionSourceDocs = listOf(rfq)
        editingPo = PurchaseDocRecord(
            docType = "PO",
            docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "PO", fy),
            docDate = today,
            deliveryDate = rfq.deliveryDate,
            partyName = rfq.partyName,
            gstin = rfq.gstin,
            refNo = rfq.quotNo.ifBlank { rfq.docNo },
            refDate = rfq.quotDate.ifBlank { rfq.docDate },
            indentRefNo = rfq.docNo,
            itemName = GvplPurchaseCatalog.summarizeLineItemName(rfqLines),
            uom = rfqLines.firstOrNull()?.uom ?: rfq.uom,
            orderQty = rfqLines.sumOf { it.qty },
            rate = rfq.rate,
            termsText = rfq.termsText,
            lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(rfqLines),
            remark = rfq.quotRemark.ifBlank { rfq.remark },
            status = "PENDING"
        )
    }

    fun togglePoLineShortClose(row: ExpandedPoRow) {
        val doc = row.doc
        val parsed = GvplPurchaseCatalog.parsePurchaseLineItems(doc).ifEmpty { listOf(row.line) }
        val targetNextClosed = !row.line.shortClosed
        val actionWord = if (targetNextClosed) "Short Close" else "Reopen"
        viewModel.requestConfirm(
            title = "$actionWord PO Line?",
            message = "$actionWord item \"${row.line.itemName}\" on ${doc.docNo}?",
            confirmLabel = "Yes, $actionWord",
            cancelLabel = "No, Cancel",
            tone = if (targetNextClosed) com.example.viewmodel.ConfirmTone.DANGER else com.example.viewmodel.ConfirmTone.PRIMARY,
            onConfirm = {
                val updatedLines = parsed.mapIndexed { idx, ln ->
                    if (idx == row.lineIndex) ln.copy(shortClosed = targetNextClosed) else ln
                }
                val allShortClosed = updatedLines.isNotEmpty() && updatedLines.all { it.shortClosed }
                val allDone = updatedLines.isNotEmpty() && updatedLines.all { it.shortClosed || (it.qty > 0.0 && it.receiveQty >= it.qty) }
                val nextStatus = when {
                    allShortClosed -> "SHORT_CLOSE"
                    allDone && updatedLines.any { !it.shortClosed } -> "COMPLETED"
                    else -> "APPROVED"
                }
                val isInterstate = GvplPurchaseCatalog.isInterstateTransaction(company.gstin, doc.gstin)
                val totals = GvplPurchaseCatalog.calculatePurchaseTotals(updatedLines, isInterstate, doc.tcsPercent, doc.tdsPercent)
                viewModel.savePurchaseDoc(
                    doc.copy(
                        receiveQty = totals.totalReceiveQty,
                        pendingQty = totals.totalPendingQty,
                        status = nextStatus,
                        lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines)
                    )
                )
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 4 Sub-module Switcher (Indent, RFQ, PO, AVL Scorecard)
        item {
            FilterChipStrip(
                options = listOf(
                    "INDENT" to "Purchase Indent (${indents.size})",
                    "RFQ" to "Purchase RFQ (${rfqs.size})",
                    "PO" to "Purchase Order (${pos.size})",
                    "AVL" to "AVL Scorecard"
                ),
                selectedKey = section,
                onSelect = {
                    section = it
                    selectedIndentIds = emptySet()
                },
                testTagPrefix = "purchase_section"
            )
        }

        // Toolbar for active sub-module
        item {
            val (title, subtitle, addLabel) = when (section) {
                "INDENT" -> Triple(
                    "Purchase Indent",
                    "Internal purchase requisitions with 1-click bulk conversion to RFQ or Purchase Order",
                    "Add Indent"
                )
                "RFQ" -> Triple(
                    "Purchase Desk (RFQ)",
                    "Supplier enquiries, quotation capture, feasibility review & 1-click PO conversion",
                    "Add Enquiry"
                )
                "AVL" -> Triple(
                    "Approved Vendor List (AVL)",
                    "Automated ISO 9001 Supplier & Job-Worker Scorecard (40% On-Time + 60% QC)",
                    ""
                )
                else -> Triple(
                    "Purchase Order",
                    "Multi-item POs with auto CGST/SGST vs IGST, TCS/TDS, receipt tracking & official GVPL PDF",
                    "Add Order"
                )
            }
            SectionToolbar(
                title = title,
                subtitle = subtitle,
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = if (canWritePurchase && addLabel.isNotBlank()) addLabel else null,
                onAddClick = if (canWritePurchase) { {
                    conversionSourceDocs = emptyList()
                    when (section) {
                        "INDENT" -> editingIndent = PurchaseDocRecord(
                            docType = "INDENT",
                            docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "INDENT", fy),
                            docDate = today,
                            deliveryDate = today,
                            status = "PENDING"
                        )
                        "RFQ" -> editingRfq = PurchaseDocRecord(
                            docType = "RFQ",
                            docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "RFQ", fy),
                            docDate = today,
                            status = "PENDING"
                        )
                        else -> editingPo = PurchaseDocRecord(
                            docType = "PO",
                            docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "PO", fy),
                            docDate = today,
                            status = "PENDING"
                        )
                    }
                } } else null,
                extraActionLabel = if (section == "PO" && showSampleLoaders && canWritePurchase) "Load Sample POs" else null,
                extraActionIcon = if (section == "PO" && showSampleLoaders && canWritePurchase) GvplIcons.DownloadCloud else null,
                onExtraAction = if (section == "PO" && showSampleLoaders && canWritePurchase) ({ viewModel.seedSamplePurchaseOrders() }) else null,
                onExportCsv = {
                    val res = when (section) {
                        "INDENT" -> PrintAndExportService.exportCsvAndShare(
                            context, "GVPL_Purchase_Indents",
                            listOf("Indent No", "Date", "Item Name", "UOM", "Qty", "Required By", "Status", "Remark"),
                            filteredIndents.map { listOf(it.docNo, it.docDate, it.itemName, it.uom, "${it.orderQty}", it.deliveryDate, it.status, it.remark) }
                        )
                        "RFQ" -> PrintAndExportService.exportCsvAndShare(
                            context, "GVPL_Purchase_RFQ",
                            listOf("Enquiry No", "Date", "Supplier", "Item", "Unit", "Qty", "MOQ", "Price", "Lead Days", "Quot No", "Quot Date", "Feasible", "Status"),
                            filteredRfqs.map { listOf(it.docNo, it.docDate, it.partyName, it.itemName, it.uom, "${it.orderQty}", "${it.moq}", "${it.rate}", "${it.leadTimeDays}", it.quotNo, it.quotDate, it.feasible, it.status) }
                        )
                        else -> PrintAndExportService.exportCsvAndShare(
                            context, "GVPL_Purchase_Orders_$poStatusTab",
                            listOf("PO No", "PO Date", "Party Name", "Item Name", "Order Qty", "Receive Qty", "Pending Qty", "Rate", "Net Payable", "Status"),
                            expandedPoRows.map { r ->
                                listOf(r.doc.docNo, r.doc.docDate, r.doc.partyName, r.line.itemName, "${r.line.qty}", "${r.line.receiveQty}", "${r.pendingQty}", "${r.line.rate}", "${r.doc.netAmount}", r.doc.status)
                            }
                        )
                    }
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "purchase_${section.lowercase()}"
            )
        }

        // Status Tabs per sub-module
        if (section != "AVL") {
            item {
                when (section) {
                    "INDENT" -> FilterChipStrip(
                        options = listOf(
                            "PENDING" to "Pending (${indents.count { it.status == "PENDING" }})",
                            "COMPLETED" to "Completed (${indents.count { it.status == "COMPLETED" }})",
                            "CLOSED" to "Closed (${indents.count { it.status == "CLOSED" }})"
                        ),
                        selectedKey = indentStatusTab,
                        onSelect = {
                            indentStatusTab = it
                            selectedIndentIds = emptySet()
                        },
                        testTagPrefix = "indent_status"
                    )
                    "RFQ" -> FilterChipStrip(
                        options = listOf(
                            "PENDING" to "Pending (${rfqs.count { it.status == "PENDING" }})",
                            "QUOTATION_RECEIVED" to "Quotation Received (${rfqs.count { it.status == "QUOTATION_RECEIVED" }})",
                            "APPROVED" to "Approved (${rfqs.count { it.status == "APPROVED" }})",
                            "COMPLETED" to "Completed (${rfqs.count { it.status == "COMPLETED" }})",
                            "REJECTED" to "Rejected / Not Feasible (${rfqs.count { it.status == "REJECTED" || it.feasible.equals("No", true) }})"
                        ),
                        selectedKey = rfqStatusTab,
                        onSelect = { rfqStatusTab = it },
                        testTagPrefix = "rfq_status"
                    )
                    else -> FilterChipStrip(
                        options = listOf(
                            "PENDING" to "Pending (${allExpandedPoRows.count { PurchaseValidation.poLineBucketMatches(it.doc.status, it.line, PoBucketTab.PENDING) }})",
                            "APPROVED" to "Approved (${allExpandedPoRows.count { PurchaseValidation.poLineBucketMatches(it.doc.status, it.line, PoBucketTab.APPROVED) }})",
                            "COMPLETED" to "Completed (${allExpandedPoRows.count { PurchaseValidation.poLineBucketMatches(it.doc.status, it.line, PoBucketTab.COMPLETED) }})",
                            "SHORT_CLOSE" to "Short Close (${allExpandedPoRows.count { PurchaseValidation.poLineBucketMatches(it.doc.status, it.line, PoBucketTab.SHORT_CLOSE) }})"
                        ),
                        selectedKey = poStatusTab,
                        onSelect = { poStatusTab = it },
                        testTagPrefix = "po_status"
                    )
                }
            }
        }

        // Bulk Indent Selection Bar (Pending tab only, requires Write RBAC)
        if (canWritePurchase && section == "INDENT" && indentStatusTab == "PENDING" && filteredIndents.isNotEmpty()) {
            item {
                GvplCard(contentPadding = PaddingValues(10.dp), backgroundColor = t.accentContainer, borderColor = t.accentBorder) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = selectedIndentIds.size == filteredIndents.size && filteredIndents.isNotEmpty(),
                                onCheckedChange = { all ->
                                    selectedIndentIds = if (all) filteredIndents.map { it.id }.toSet() else emptySet()
                                },
                                modifier = Modifier.testTag("indent_select_all_cb")
                            )
                            Text(
                                text = "${selectedIndentIds.size} selected",
                                style = MaterialTheme.typography.labelLarge,
                                color = t.accentPrimary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { startConvertIndentsTo("RFQ") },
                                enabled = selectedIndentIds.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 42.dp).testTag("indent_to_rfq_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Create RFQ", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
                            }
                            Button(
                                onClick = { startConvertIndentsTo("PO") },
                                enabled = selectedIndentIds.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 42.dp).testTag("indent_to_po_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Create PO", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Content List per Sub-Module
        when (section) {
            "AVL" -> {
                item {
                    VendorScorecardSection(viewModel = viewModel, searchQuery = searchQuery)
                }
            }
            "INDENT" -> {
                if (filteredIndents.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No ${indentStatusTab.lowercase()} indents",
                            subtitle = "Create an internal Purchase Indent and convert selected indents into RFQs or POs in 1 click.",
                            actionLabel = if (canWritePurchase) "Add Indent" else null,
                            onAction = {
                                editingIndent = PurchaseDocRecord(
                                    docType = "INDENT",
                                    docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "INDENT", fy),
                                    docDate = today,
                                    deliveryDate = today,
                                    status = "PENDING"
                                )
                            }
                        )
                    }
                } else {
                    items(filteredIndents, key = { it.id }) { ind ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    if (canWritePurchase && indentStatusTab == "PENDING") {
                                        Checkbox(
                                            checked = ind.id in selectedIndentIds,
                                            onCheckedChange = { ck ->
                                                selectedIndentIds = if (ck) selectedIndentIds + ind.id else selectedIndentIds - ind.id
                                            }
                                        )
                                    }
                                    Column {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(ind.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                            StatusBadge(ind.status)
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(ind.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                        Text("Date: ${GvplPurchaseCatalog.formatDateDmy(ind.docDate)} | Qty: ${ErpFormatters.qty(ind.orderQty)} ${ind.uom}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                }
                                AdaptiveRowActions(
                                    menuTag = "indent_actions_${ind.id}",
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "history_${ind.id}",
                                                label = "PO / GRN History",
                                                icon = Icons.Default.History,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "history_indent_${ind.id}",
                                                onClick = { historyItemName = ind.itemName }
                                            )
                                        )
                                        add(
                                            ErpRowAction(
                                                id = "print_${ind.id}",
                                                label = "Print Indent PDF",
                                                icon = GvplIcons.PrintDoc,
                                                iconOnlyInline = true,
                                                testTag = "print_indent_${ind.id}",
                                                onClick = {
                                                    val html = PrintAndExportService.buildPurchaseOrderHtml(company, ind, null)
                                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${ind.docNo.replace("/", "_")}", html)
                                                }
                                            )
                                        )
                                        if (canModifyPurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${ind.id}",
                                                    label = "Edit Indent",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_indent_${ind.id}",
                                                    onClick = { editingIndent = ind }
                                                )
                                            )
                                            if (ind.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_${ind.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "reverse_indent_${ind.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("purchase_orders", ind.id, ind.docNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDeletePurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${ind.id}",
                                                    label = "Delete Indent",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_indent_${ind.id}",
                                                    onClick = { viewModel.deleteRecord("purchase_orders", ind.id, ind.docNo) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                            if (ind.remark.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                KeyValueLine("Remark", ind.remark)
                            }
                            if (canModifyPurchase) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (ind.status == "PENDING") {
                                        OutlinedButton(
                                            onClick = { viewModel.savePurchaseDoc(ind.copy(status = "CLOSED")) },
                                            modifier = Modifier.heightIn(min = 40.dp),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text("Close Indent", style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { viewModel.savePurchaseDoc(ind.copy(status = "PENDING")) },
                                            modifier = Modifier.heightIn(min = 40.dp),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text("Reopen", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "RFQ" -> {
                if (filteredRfqs.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No RFQs in ${rfqStatusTab.replace("_", " ").lowercase()}",
                            subtitle = "Create a Purchase Enquiry, capture supplier quotations, approve, and convert to PO.",
                            actionLabel = if (canWritePurchase) "Add Enquiry" else null,
                            onAction = {
                                editingRfq = PurchaseDocRecord(
                                    docType = "RFQ",
                                    docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "RFQ", fy),
                                    docDate = today,
                                    status = "PENDING"
                                )
                            }
                        )
                    }
                } else {
                    items(filteredRfqs, key = { it.id }) { rfq ->
                        val rfqParty = parties.firstOrNull { it.companyName.equals(rfq.partyName, ignoreCase = true) }
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(rfq.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                        StatusBadge(rfq.status)
                                        if (rfq.feasible.isNotBlank()) {
                                            StatusBadge(
                                                label = "Feasible: ${rfq.feasible}",
                                                tone = if (rfq.feasible.equals("Yes", true)) BadgeTone.SUCCESS else BadgeTone.DANGER
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(rfq.partyName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text(
                                        text = "${rfq.itemName} | Enq Date: ${GvplPurchaseCatalog.formatDateDmy(rfq.docDate)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                                AdaptiveRowActions(
                                    menuTag = "rfq_actions_${rfq.id}",
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "print_${rfq.id}",
                                                label = "Print RFQ PDF",
                                                icon = GvplIcons.PrintDoc,
                                                iconOnlyInline = true,
                                                testTag = "print_rfq_${rfq.id}",
                                                onClick = {
                                                    val html = PrintAndExportService.buildPurchaseOrderHtml(company, rfq, rfqParty)
                                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${rfq.docNo.replace("/", "_")}", html)
                                                }
                                            )
                                        )
                                        if (canModifyPurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_${rfq.id}",
                                                    label = "Edit RFQ",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_rfq_${rfq.id}",
                                                    onClick = { editingRfq = rfq }
                                                )
                                            )
                                            if (rfq.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_${rfq.id}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "reverse_rfq_${rfq.id}",
                                                        onClick = { viewModel.reverseWorkflowRecord("purchase_orders", rfq.id, rfq.docNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDeletePurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_${rfq.id}",
                                                    label = "Delete RFQ",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_rfq_${rfq.id}",
                                                    onClick = { viewModel.deleteRecord("purchase_orders", rfq.id, rfq.docNo) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricPill("Qty", "${ErpFormatters.qty(rfq.orderQty)} ${rfq.uom}", t.textPrimary, Modifier.weight(1f))
                                MetricPill("Price", if (rfq.rate > 0) ErpFormatters.inr(rfq.rate) else "Awaiting", t.accentPrimary, Modifier.weight(1f))
                                MetricPill("MOQ / Lead", "${ErpFormatters.qty(rfq.moq)} / ${rfq.leadTimeDays}d", t.textSecondary, Modifier.weight(1f))
                            }
                            if (rfq.quotNo.isNotBlank() || rfq.quotRemark.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                KeyValueLine("Quotation", "${rfq.quotNo.ifBlank { "-" }} (${GvplPurchaseCatalog.formatDateDmy(rfq.quotDate)})")
                                if (rfq.quotRemark.isNotBlank()) KeyValueLine("Quot. Remark", rfq.quotRemark)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (canModifyPurchase && rfq.status in listOf("PENDING", "QUOTATION_RECEIVED")) {
                                    OutlinedButton(
                                        onClick = { quotationRfq = rfq },
                                        modifier = Modifier.heightIn(min = 42.dp).testTag("record_quot_${rfq.id}"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.accentPrimary)
                                    ) {
                                        Text("Record Quotation", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
                                    }
                                }
                                if (canApprovePurchase && rfq.status == "QUOTATION_RECEIVED") {
                                    Button(
                                        onClick = { viewModel.savePurchaseDoc(rfq.copy(status = "APPROVED", feasible = "Yes"), allowApproveAction = true) },
                                        modifier = Modifier.heightIn(min = 42.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                    ) {
                                        Text("Approve", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.savePurchaseDoc(rfq.copy(status = "REJECTED", feasible = "No"), allowApproveAction = true) },
                                        modifier = Modifier.heightIn(min = 42.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.dangerInk)
                                    ) {
                                        Text("Reject", style = MaterialTheme.typography.labelMedium, color = t.dangerInk)
                                    }
                                }
                                if (canWritePurchase && rfq.status == "APPROVED") {
                                    Button(
                                        onClick = { startConvertRfqToPo(rfq) },
                                        modifier = Modifier.heightIn(min = 42.dp).testTag("rfq_to_po_${rfq.id}"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                    ) {
                                        Text("Convert to PO", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                if (expandedPoRows.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Purchase Orders in ${poStatusTab.replace("_", " ").lowercase()}",
                            subtitle = if (showSampleLoaders) "Create a multi-item Purchase Order or tap 'Load Sample POs' to load PO/26-27/1 through PO/26-27/7." else "Create a multi-item Purchase Order or convert approved Indents/RFQs.",
                            actionLabel = if (canWritePurchase) "Add Purchase Order" else null,
                            onAction = {
                                editingPo = PurchaseDocRecord(
                                    docType = "PO",
                                    docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allDocs, "PO", fy),
                                    docDate = today,
                                    status = "PENDING"
                                )
                            }
                        )
                    }
                } else {
                    items(expandedPoRows, key = { it.key }) { row ->
                        val doc = row.doc
                        val line = row.line
                        val matchedParty = parties.firstOrNull { it.companyName.equals(doc.partyName, ignoreCase = true) }
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val needsMgmtApproval = EnterpriseEngines.requiresManagementApproval(doc)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(doc.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                        StatusBadge(doc.status)
                                        if (line.shortClosed && doc.status != "SHORT_CLOSE") {
                                            StatusBadge("LINE SHORT CLOSE", BadgeTone.WARNING)
                                        }
                                        if (needsMgmtApproval) {
                                            StatusBadge("MD APPROVAL >50K", BadgeTone.DANGER)
                                        }
                                        if (row.totalLines > 1) {
                                            StatusBadge("Line ${row.lineIndex + 1}/${row.totalLines}", BadgeTone.NEUTRAL)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(doc.partyName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                    Text(
                                        text = line.itemName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = t.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "PO Date: ${GvplPurchaseCatalog.formatDateDmy(doc.docDate)}" +
                                            if (line.materialGrade.isNotBlank()) " | ${line.materialGrade}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                                AdaptiveRowActions(
                                    menuTag = "po_actions_${row.key}",
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "print_po_${row.key}",
                                                label = "Print Official PO PDF",
                                                icon = GvplIcons.PrintDoc,
                                                iconOnlyInline = true,
                                                testTag = "print_po_${row.key}",
                                                onClick = {
                                                    val html = PrintAndExportService.buildPurchaseOrderHtml(company, doc, matchedParty)
                                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${doc.docNo.replace("/", "_")}", html)
                                                }
                                            )
                                        )
                                        if (canModifyPurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_po_${row.key}",
                                                    label = "Edit PO",
                                                    icon = GvplIcons.EditPen,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_po_${row.key}",
                                                    onClick = { editingPo = doc }
                                                )
                                            )
                                            if (doc.status != "PENDING") {
                                                add(
                                                    ErpRowAction(
                                                        id = "reverse_po_${row.key}",
                                                        label = "Reverse Stage",
                                                        icon = GvplIcons.RotateBack,
                                                        group = RowActionGroup.REVERSE,
                                                        iconOnlyInline = true,
                                                        testTag = "reverse_po_${row.key}",
                                                        onClick = { viewModel.reverseWorkflowRecord("purchase_orders", doc.id, doc.docNo) }
                                                    )
                                                )
                                            }
                                        }
                                        if (canDeletePurchase) {
                                            add(
                                                ErpRowAction(
                                                    id = "delete_po_${row.key}",
                                                    label = "Delete PO",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    iconOnlyInline = true,
                                                    testTag = "delete_po_${row.key}",
                                                    onClick = { viewModel.deleteRecord("purchase_orders", doc.id, doc.docNo) }
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricPill("Order", "${ErpFormatters.qty(line.qty)} ${line.uom}", t.textPrimary, Modifier.weight(1f))
                                MetricPill("Received", ErpFormatters.qty(line.receiveQty), t.successInk, Modifier.weight(1f))
                                MetricPill("Pending", ErpFormatters.qty(row.pendingQty), if (row.pendingQty > 0) t.warningInk else t.successInk, Modifier.weight(1f))
                                MetricPill("PO Total", ErpFormatters.inr(doc.netAmount), t.accentPrimary, Modifier.weight(1.25f))
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine(
                                label = "Tax & Rate",
                                value = "Rate ${ErpFormatters.inr(line.rate)} | " +
                                    if (doc.igstPercent > 0) "IGST ${doc.igstPercent}%" else "CGST ${doc.cgstPercent}% + SGST ${doc.sgstPercent}%",
                                isMono = true
                            )
                            if (doc.indentRefNo.isNotBlank()) {
                                KeyValueLine("Indent / Enq. Ref", doc.indentRefNo, isMono = true)
                            }
                            val note = line.remark.ifBlank { doc.remark }
                            if (note.isNotBlank()) {
                                KeyValueLine("Notes", note)
                            }
                            val createdAudit = "${doc.createdByName.ifBlank { "GVPL" }} · ${GvplPurchaseCatalog.formatAuditTimestamp(doc.createdAt, doc.docDate)}"
                            KeyValueLine("Created By/At", createdAudit)
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = t.border)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val html = PrintAndExportService.buildPurchaseOrderHtml(company, doc, matchedParty)
                                        PrintAndExportService.printHtmlDocument(context, "GVPL_${doc.docNo.replace("/", "_")}", html)
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) {
                                    Icon(GvplIcons.PrintDoc, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Print PO PDF", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val msg = "GHANSHYAM VALVES PVT LTD - PURCHASE ORDER\nPO No: ${doc.docNo} | Date: ${doc.docDate}\nSupplier: ${doc.partyName}\nItem: ${doc.itemName} (Qty ${ErpFormatters.qty(doc.orderQty)} ${doc.uom})\nNet Total: ${ErpFormatters.inr(doc.netAmount)}\nStatus: ${doc.status}"
                                        ShareAndLabelService.shareViaWhatsApp(context, matchedParty?.mobile.orEmpty(), msg)
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("whatsapp_po_${row.key}"),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text("WhatsApp", style = MaterialTheme.typography.labelMedium, color = t.successInk)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val body = "Dear ${doc.partyName},\n\nPlease find Purchase Order ${doc.docNo} dated ${doc.docDate}.\nItem: ${doc.itemName}\nOrder Qty: ${ErpFormatters.qty(doc.orderQty)} ${doc.uom}\nNet Payable: ${ErpFormatters.inr(doc.netAmount)}\nExpected Delivery: ${doc.deliveryDate.ifBlank { "As per schedule" }}\n\nRegards,\nGhanshyam Valves Private Limited"
                                        ShareAndLabelService.shareViaEmail(context, matchedParty?.email.orEmpty(), "Purchase Order ${doc.docNo} - GVPL", body)
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("email_po_${row.key}"),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text("Email", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
                                }
                                if (doc.status == "PENDING") {
                                    val needsAdmin = EnterpriseEngines.requiresManagementApproval(doc)
                                    val canApproveThisPo = PurchaseValidation.canApprovePurchaseDoc(
                                        docType = "PO",
                                        netAmount = doc.netAmount,
                                        hasApprovePerm = canApprovePurchase,
                                        isAdmin = isAdmin
                                    )
                                    if (canApproveThisPo) {
                                        Button(
                                            onClick = { viewModel.approvePurchaseOrder(doc) },
                                            modifier = Modifier.heightIn(min = 40.dp).testTag("approve_po_${row.key}"),
                                            shape = RoundedCornerShape(6.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                        ) {
                                            Text(if (needsAdmin) "MD Approve (>50K)" else "Approve PO", style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else {
                                        StatusBadge(
                                            label = if (needsAdmin) "Awaiting MD Approval" else "Awaiting Approve RBAC",
                                            tone = BadgeTone.WARNING
                                        )
                                    }
                                }
                                if (doc.status == "APPROVED") {
                                    if (isAdmin || canWritePurchase || canModifyPurchase) {
                                        Button(
                                            onClick = { receivePo = doc },
                                            modifier = Modifier.heightIn(min = 40.dp).testTag("receive_po_${row.key}"),
                                            shape = RoundedCornerShape(6.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                        ) {
                                            Text(if (isAdmin) "Receive / Override" else "Store GRN", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (canModifyPurchase) {
                                        if (row.totalLines > 1 || line.shortClosed) {
                                            OutlinedButton(
                                                onClick = { togglePoLineShortClose(row) },
                                                modifier = Modifier.heightIn(min = 40.dp).testTag("short_close_line_${row.key}"),
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, if (line.shortClosed) t.accentPrimary else t.warningInk)
                                            ) {
                                                Text(
                                                    text = if (line.shortClosed) "Reopen Line" else "Short Close Line",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (line.shortClosed) t.accentPrimary else t.warningInk
                                                )
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.requestConfirm(
                                                    title = "Short Close Purchase Order?",
                                                    message = "Are you sure you want to short close PO ${doc.docNo}?",
                                                    confirmLabel = "Yes, Short Close",
                                                    cancelLabel = "No, Cancel",
                                                    tone = com.example.viewmodel.ConfirmTone.DANGER,
                                                    onConfirm = { viewModel.savePurchaseDoc(doc.copy(status = "SHORT_CLOSE")) }
                                                )
                                            },
                                            modifier = Modifier.heightIn(min = 40.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, t.dangerInk)
                                        ) {
                                            Text("Short Close", style = MaterialTheme.typography.labelMedium, color = t.dangerInk)
                                        }
                                    }
                                }
                                if (canModifyPurchase && doc.status == "SHORT_CLOSE") {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.requestConfirm(
                                                title = "Reopen Purchase Order?",
                                                message = "Do you want to reopen PO ${doc.docNo} as APPROVED?",
                                                confirmLabel = "Yes, Reopen",
                                                cancelLabel = "No, Cancel",
                                                tone = com.example.viewmodel.ConfirmTone.PRIMARY,
                                                onConfirm = { viewModel.savePurchaseDoc(doc.copy(status = "APPROVED")) }
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 40.dp),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text("Reopen PO", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "cloud_footer_purchase_orders") {
            CloudWindowFooterBar(
                collectionName = "purchase_orders",
                meta = windowMetaMap["purchase_orders"],
                onLoadMore = { viewModel.loadMoreCollection("purchase_orders") },
                onSearchCloud = { viewModel.searchCloudHistory("purchase_orders", it) }
            )
        }
    }

    // Dialogs
    editingIndent?.let { ind ->
        PurchaseIndentDialog(
            initial = ind,
            itemsList = itemsList,
            existingDocs = allDocs,
            storeTxns = allStoreTxns,
            companyGstin = company.gstin,
            isAdmin = isAdmin,
            actorName = actorName,
            configMasters = configMasters,
            parties = parties,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onNavigateToCreator = { label, dest, sub ->
                editingIndent = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = { editingIndent = null },
            onSave = {
                viewModel.savePurchaseDoc(it)
                editingIndent = null
            }
        )
    }

    editingRfq?.let { rfq ->
        PurchaseRfqFormDialog(
            initial = rfq,
            parties = parties,
            itemsList = itemsList,
            configMasters = configMasters,
            existingDocs = allDocs,
            companyGstin = company.gstin,
            isAdmin = isAdmin,
            actorName = actorName,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onNavigateToCreator = { label, dest, sub ->
                editingRfq = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = {
                editingRfq = null
                conversionSourceDocs = emptyList()
            },
            onSave = { saved ->
                viewModel.savePurchaseDoc(saved)
                conversionSourceDocs.forEach { src ->
                    viewModel.savePurchaseDoc(src.copy(status = "COMPLETED"))
                }
                conversionSourceDocs = emptyList()
                selectedIndentIds = emptySet()
                editingRfq = null
                section = "RFQ"
            }
        )
    }

    quotationRfq?.let { rfq ->
        RfqQuotationDialog(
            doc = rfq,
            todayStr = today,
            onDismiss = { quotationRfq = null },
            onSave = {
                viewModel.savePurchaseDoc(it)
                quotationRfq = null
            }
        )
    }

    editingPo?.let { po ->
        PurchaseOrderFormDialog(
            initial = po,
            company = company,
            parties = parties,
            itemsList = itemsList,
            configMasters = configMasters,
            existingDocs = allDocs,
            isAdmin = isAdmin,
            actorName = actorName,
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                editingPo = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = section)
            },
            onDismiss = {
                editingPo = null
                conversionSourceDocs = emptyList()
            },
            onSave = { saved ->
                viewModel.savePurchaseDoc(saved)
                conversionSourceDocs.forEach { src ->
                    viewModel.savePurchaseDoc(src.copy(status = "COMPLETED"))
                }
                conversionSourceDocs = emptyList()
                selectedIndentIds = emptySet()
                editingPo = null
                section = "PO"
            }
        )
    }

    receivePo?.let { po ->
        PoReceiveQtyDialog(
            doc = po,
            companyGstin = company.gstin,
            storeTxns = storeTxns,
            isAdmin = isAdmin,
            onOpenStoreGrn = {
                receivePo = null
                viewModel.navigateTo(ErpDestination.STORE, "GRN")
            },
            onDismiss = { receivePo = null },
            onSave = {
                viewModel.savePurchaseDoc(it)
                receivePo = null
            }
        )
    }

    historyItemName?.let { itemName ->
        PrHistoryIntelligenceDialog(
            itemName = itemName,
            purchaseDocs = allDocs,
            storeTxns = allStoreTxns,
            onDismiss = { historyItemName = null }
        )
    }
}

private fun matchesSearch(doc: PurchaseDocRecord, query: String): Boolean {
    val q = query.trim()
    if (q.isBlank()) return true
    return doc.docNo.contains(q, true) ||
        doc.partyName.contains(q, true) ||
        doc.itemName.contains(q, true) ||
        doc.quotNo.contains(q, true) ||
        doc.remark.contains(q, true)
}
