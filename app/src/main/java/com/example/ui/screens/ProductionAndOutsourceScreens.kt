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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.data.ErpConstants
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel

@Composable
fun ProductionScreen(
    viewModel: ErpViewModel,
    initialQrQuery: String = "",
    onClearQrQuery: () -> Unit = {},
    onOpenQrScanner: () -> Unit
) {
    val context = LocalContext.current
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val kpis by viewModel.dashboardKpis.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var prodTab by remember(initialQrQuery) {
        mutableStateOf(if (initialQrQuery.isNotBlank()) "QR_LOG" else "PRC_DESK")
    }
    var prcStatusFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember(initialQrQuery) { mutableStateOf(initialQrQuery) }
    var showAddPrc by remember { mutableStateOf(false) }
    var prefillPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var loggingPrc by remember { mutableStateOf<PrcRecord?>(null) }

    val filteredPrcs = remember(prcs, prcStatusFilter, searchQuery) {
        prcs.filter {
            (prcStatusFilter == "ALL" || it.status == prcStatusFilter) &&
                (searchQuery.isBlank() ||
                    it.prcNo.contains(searchQuery, true) ||
                    it.productName.contains(searchQuery, true) ||
                    it.batchNo.contains(searchQuery, true) ||
                    it.heatNo.contains(searchQuery, true) ||
                    it.customerName.contains(searchQuery, true) ||
                    it.currentStage.contains(searchQuery, true))
        }
    }

    val mrpItems = remember(itemsList, searchQuery) {
        itemsList.filter {
            (it.demandQty > 0.0 || it.itemType == "FINISH_GOODS" || it.itemType == "RAW_MATERIAL") &&
                (searchQuery.isBlank() || it.itemName.contains(searchQuery, true) || it.materialGrade.contains(searchQuery, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf(
                    "PRC_DESK" to "SOP Desk / PRC (${prcs.size})",
                    "MRP" to "Order Demand & MRP",
                    "STAGES" to "21-Stage Board",
                    "QR_LOG" to "Production Log (QR)"
                ),
                selectedKey = prodTab,
                onSelect = {
                    prodTab = it
                    if (it != "QR_LOG" && initialQrQuery.isNotBlank()) onClearQrQuery()
                },
                testTagPrefix = "prod"
            )
        }

        if (prodTab == "PRC_DESK") {
            item {
                FilterChipStrip(
                    options = listOf(
                        "ALL" to "All PRCs",
                        "PLANNING" to "Planning",
                        "IN_PROGRESS" to "In Progress",
                        "COMPLETED" to "Completed",
                        "ON_HOLD" to "On Hold",
                        "SHORT_CLOSED" to "Short Closed"
                    ),
                    selectedKey = prcStatusFilter,
                    onSelect = { prcStatusFilter = it },
                    testTagPrefix = "prc_status"
                )
            }
        }

        item {
            SectionToolbar(
                title = when (prodTab) {
                    "MRP" -> "Order Demand & MRP Shortage"
                    "STAGES" -> "21-Stage Cast & Forged Valve Board"
                    "QR_LOG" -> "Shop Floor QR Production Log"
                    else -> "SOP Desk & Process Route Cards (PRC)"
                },
                subtitle = "A-to-Z Cast & Forged valve routing from Round Bar / Casting to Final Testing",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "New PRC",
                onAddClick = {
                    prefillPrc = null
                    showAddPrc = true
                },
                extraActionLabel = "Scan QR",
                extraActionIcon = GvplIcons.QrScan,
                onExtraAction = onOpenQrScanner,
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_PRCs",
                        headers = listOf("PRC No", "Date", "Customer", "SO No", "Product", "Route", "Batch", "Heat", "Qty", "Completed", "Rejected", "Current Stage", "Status"),
                        rows = filteredPrcs.map {
                            listOf(it.prcNo, it.prcDate, it.customerName, it.soNo, it.productName, it.valveCategory, it.batchNo, it.heatNo, "${it.qty}", "${it.completedQty}", "${it.rejectedQty}", it.currentStage, it.status)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "prod"
            )
        }

        when (prodTab) {
            "PRC_DESK" -> {
                if (filteredPrcs.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Process Route Cards found",
                            subtitle = "Create a new Forged or Cast Valve PRC to start shop-floor routing.",
                            actionLabel = "Create PRC",
                            onAction = { showAddPrc = true }
                        )
                    }
                } else {
                    items(filteredPrcs, key = { it.id }) { prc ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(prc.prcNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                        StatusBadge(label = prc.valveCategory, tone = BadgeTone.INFO)
                                        StatusBadge(label = prc.status)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(prc.productName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                    Text("${prc.customerName} | SO: ${prc.soNo.ifBlank { "-" }} | Target: ${prc.targetDate}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                                }
                                Row {
                                    IconButton(
                                        onClick = {
                                            val html = PrintAndExportService.buildPrcSheetHtml(company, prc)
                                            PrintAndExportService.printHtmlDocument(context, "GVPL_${prc.prcNo}", html)
                                        },
                                        modifier = Modifier.testTag("print_prc_${prc.id}")
                                    ) {
                                        Icon(GvplIcons.PrintDoc, contentDescription = "Print PRC Route Sheet", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            prefillPrc = prc
                                            showAddPrc = true
                                        },
                                        modifier = Modifier.testTag("edit_prc_${prc.id}")
                                    ) {
                                        Icon(GvplIcons.EditPen, contentDescription = "Edit PRC", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricPill("Order Qty", ErpFormatters.qty(prc.qty), DeepCharcoalInk, Modifier.weight(1f))
                                MetricPill("Completed", ErpFormatters.qty(prc.completedQty), ForestGreen, Modifier.weight(1f))
                                MetricPill("Rejected", ErpFormatters.qty(prc.rejectedQty), if (prc.rejectedQty > 0) MutedCrimson else MutedSlateInk, Modifier.weight(1f))
                                MetricPill("Pend. QC", ErpFormatters.qty(prc.pendingQcQty), WarmAmber, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            KeyValueLine("Active Stage", prc.currentStage)
                            KeyValueLine("Batch / Heat No.", "${prc.batchNo} / ${prc.heatNo}", isMono = true)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { loggingPrc = prc },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("log_stage_${prc.id}"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Text("Log Stage / Advance")
                                }
                                if (session.isAdmin) {
                                    OutlinedButton(
                                        onClick = { viewModel.deleteRecord("prcs", prc.id, prc.prcNo) },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, MutedCrimson)
                                    ) {
                                        Text("Delete", color = MutedCrimson)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "MRP" -> {
                items(mrpItems, key = { it.id }) { item ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.itemCode, style = MonoCodeStyle, color = GvplRoyalBlue)
                                    StatusBadge(
                                        label = if (item.netShortage > 0) "SHORTAGE" else "COVERED",
                                        tone = if (item.netShortage > 0) BadgeTone.DANGER else BadgeTone.SUCCESS
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(item.itemName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                Text(item.materialGrade, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                            }
                            if (item.netShortage > 0.0) {
                                Button(
                                    onClick = {
                                        val isCast = item.itemName.contains("Cast", true) || item.materialGrade.contains("WCB", true) || item.materialGrade.contains("CF8", true)
                                        prefillPrc = PrcRecord(
                                            prcNo = "PRC/26-27/${101 + prcs.size}",
                                            prcDate = viewModel.todayStr(),
                                            targetDate = viewModel.todayStr(),
                                            productName = item.itemName,
                                            valveCategory = if (isCast) "CAST" else "FORGED",
                                            qty = item.netShortage,
                                            currentStage = if (isCast) "Shot Blasting" else "Cutting",
                                            batchNo = "B-26-${200 + prcs.size}",
                                            orderValue = item.netShortage * item.price
                                        )
                                        showAddPrc = true
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("mrp_create_prc_${item.id}"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("+ New PRC")
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetricPill("Demand", ErpFormatters.qty(item.demandQty), DeepCharcoalInk, Modifier.weight(1f))
                            MetricPill("Avail.", ErpFormatters.qty(item.stockQty), ForestGreen, Modifier.weight(1f))
                            MetricPill("WIP", ErpFormatters.qty(item.wipQty), GvplRoyalBlue, Modifier.weight(1f))
                            MetricPill("PO/QC", ErpFormatters.qty(item.poQty + item.pendingQcQty), WarmAmber, Modifier.weight(1f))
                            MetricPill("Shortage", ErpFormatters.qty(item.netShortage), if (item.netShortage > 0) MutedCrimson else ForestGreen, Modifier.weight(1f))
                        }
                    }
                }
            }

            "STAGES" -> {
                items(kpis.stageWorkloads, key = { it.stageName }) { stage ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = GvplIcons.forProcessStage(stage.stageName),
                                    contentDescription = null,
                                    tint = GvplRoyalBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(stage.stageName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                    Text("${stage.prcCount} active PRCs at this operation", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                                }
                            }
                            StatusBadge(
                                label = if (stage.pendingQty > 0 || stage.pendingQc > 0) "ACTIVE" else "IDLE",
                                tone = if (stage.pendingQty > 0 || stage.pendingQc > 0) BadgeTone.INFO else BadgeTone.NEUTRAL
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricPill("Pending QC", ErpFormatters.qty(stage.pendingQc), WarmAmber, Modifier.weight(1f))
                            MetricPill("Pending Qty", ErpFormatters.qty(stage.pendingQty), GvplRoyalBlue, Modifier.weight(1f))
                            MetricPill("Stage Stock", ErpFormatters.qty(stage.stockQty), ForestGreen, Modifier.weight(1f))
                        }
                    }
                }
            }

            "QR_LOG" -> {
                // Quick PRC Lookup Card
                item {
                    val matchedPrc = filteredPrcs.firstOrNull()
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("QR / Manual PRC Stage Entry", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                                Text(
                                    if (matchedPrc != null) "Matched ${matchedPrc.prcNo} (${matchedPrc.productName}) at ${matchedPrc.currentStage}"
                                    else "Scan a PRC QR label or type PRC / Batch No. in the search bar above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlateInk
                                )
                            }
                            if (matchedPrc != null) {
                                Button(
                                    onClick = { loggingPrc = matchedPrc },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("qr_quick_log_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Text("Record Qty")
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "Recent Process Transaction History (${processLogs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = DeepCharcoalInk
                    )
                }
                items(processLogs.filter {
                    searchQuery.isBlank() || it.prcNo.contains(searchQuery, true) || it.batchNo.contains(searchQuery, true) || it.stageName.contains(searchQuery, true)
                }, key = { it.id }) { log ->
                    GvplCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(log.prcNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = log.actionType, tone = BadgeTone.INFO)
                            }
                            Text(log.logDate, style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("${log.stageName} -> ${log.nextStage.ifBlank { "Hold" }}", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                        Text("${log.productName} | Operator: ${log.operatorName} | Machine: ${log.machineName.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("Accept / Rej / Pending", "${ErpFormatters.qty(log.acceptedQty)} OK | ${ErpFormatters.qty(log.rejectedQty)} Rej | ${ErpFormatters.qty(log.pendingQty)} Rem", isMono = true)
                    }
                }
            }
        }
    }

    if (showAddPrc) {
        val base = prefillPrc ?: PrcRecord(
            prcNo = "PRC/26-27/${101 + prcs.size}",
            prcDate = viewModel.todayStr(),
            targetDate = viewModel.todayStr(),
            customerName = parties.firstOrNull { it.partyType == "CUSTOMER" }?.companyName ?: "SELF",
            productName = itemsList.firstOrNull { it.itemType == "FINISH_GOODS" }?.itemName ?: "",
            batchNo = "B-26-${201 + prcs.size}",
            heatNo = "HT-A105-${880 + prcs.size}"
        )
        PrcFormDialog(
            initial = base,
            customers = listOf("SELF") + parties.filter { it.partyType == "CUSTOMER" }.map { it.companyName },
            products = itemsList.map { it.itemName },
            onDismiss = {
                showAddPrc = false
                prefillPrc = null
            },
            onSave = {
                viewModel.savePrc(it)
                showAddPrc = false
                prefillPrc = null
            }
        )
    }

    if (loggingPrc != null) {
        StageLogDialog(
            prc = loggingPrc!!,
            onDismiss = { loggingPrc = null },
            onSave = { action, okQty, rejQty, nextStage, op, machine, remark ->
                viewModel.recordStageLogAndAdvance(loggingPrc!!, action, okQty, rejQty, nextStage, op, machine, remark)
                loggingPrc = null
            }
        )
    }
}

@Composable
private fun PrcFormDialog(
    initial: PrcRecord,
    customers: List<String>,
    products: List<String>,
    onDismiss: () -> Unit,
    onSave: (PrcRecord) -> Unit
) {
    var prcNo by remember { mutableStateOf(initial.prcNo) }
    var prcDate by remember { mutableStateOf(initial.prcDate) }
    var targetDate by remember { mutableStateOf(initial.targetDate) }
    var customerName by remember { mutableStateOf(initial.customerName) }
    var soNo by remember { mutableStateOf(initial.soNo) }
    var custPoNo by remember { mutableStateOf(initial.custPoNo) }
    var productName by remember { mutableStateOf(initial.productName) }
    var valveCategory by remember { mutableStateOf(initial.valveCategory) }
    var mfgRoute by remember { mutableStateOf(initial.mfgRoute) }
    var batchNo by remember { mutableStateOf(initial.batchNo) }
    var heatNo by remember { mutableStateOf(initial.heatNo) }
    var qty by remember { mutableStateOf(if (initial.qty == 0.0) "" else initial.qty.toString()) }
    var currentStage by remember { mutableStateOf(initial.currentStage) }
    var status by remember { mutableStateOf(initial.status) }
    var orderValue by remember { mutableStateOf(if (initial.orderValue == 0.0) "" else initial.orderValue.toString()) }
    var instruction by remember { mutableStateOf(initial.instruction) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Create Process Route Card (PRC)" else "Edit PRC ${initial.prcNo}",
        onDismiss = onDismiss,
        confirmEnabled = prcNo.isNotBlank() && productName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    prcNo = prcNo.trim(),
                    prcDate = prcDate.trim(),
                    targetDate = targetDate.trim(),
                    customerName = customerName.trim(),
                    soNo = soNo.trim(),
                    custPoNo = custPoNo.trim(),
                    productName = productName.trim(),
                    valveCategory = valveCategory,
                    mfgRoute = mfgRoute,
                    batchNo = batchNo.trim(),
                    heatNo = heatNo.trim(),
                    qty = qty.toDoubleOrNull() ?: 0.0,
                    currentStage = currentStage,
                    status = status,
                    orderValue = orderValue.toDoubleOrNull() ?: 0.0,
                    instruction = instruction.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(prcNo, { prcNo = it }, "PRC No. *", modifier = Modifier.weight(1.1f))
            ErpDropdownField("Valve Route", valveCategory, listOf("FORGED", "CAST"), { valveCategory = it }, modifier = Modifier.weight(0.9f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(prcDate, { prcDate = it }, "PRC Date", modifier = Modifier.weight(1f))
            ErpTextField(targetDate, { targetDate = it }, "Target Date", modifier = Modifier.weight(1f))
        }
        if (customers.isNotEmpty()) {
            ErpDropdownField("Customer", customerName, customers, { customerName = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(soNo, { soNo = it }, "SO No.", modifier = Modifier.weight(1f))
            ErpTextField(custPoNo, { custPoNo = it }, "Customer PO", modifier = Modifier.weight(1f))
        }
        if (products.isNotEmpty()) {
            ErpDropdownField("Select Valve / Part", productName, products, { productName = it })
        }
        ErpTextField(productName, { productName = it }, "Product / Valve Description *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(batchNo, { batchNo = it }, "Batch No.", modifier = Modifier.weight(1f))
            ErpTextField(heatNo, { heatNo = it }, "Heat No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qty, { qty = it }, "Order Qty", modifier = Modifier.weight(1f))
            ErpTextField(orderValue, { orderValue = it }, "Order Value (INR)", modifier = Modifier.weight(1f))
        }
        ErpDropdownField("Current Process Stage", currentStage, ErpConstants.PROCESS_STAGES, { currentStage = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Status", status, listOf("PLANNING", "IN_PROGRESS", "COMPLETED", "ON_HOLD", "SHORT_CLOSED"), { status = it }, modifier = Modifier.weight(1f))
            ErpDropdownField("Mfg. Type", mfgRoute, listOf("REGULAR", "REWORK", "PROTOTYPE"), { mfgRoute = it }, modifier = Modifier.weight(1f))
        }
        ErpTextField(instruction, { instruction = it }, "Manufacturing / NDT Instructions", singleLine = false, minLines = 2)
    }
}

@Composable
private fun StageLogDialog(
    prc: PrcRecord,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double, String, String, String, String) -> Unit
) {
    val route = if (prc.valveCategory == "CAST") ErpConstants.CAST_VALVE_ROUTE else ErpConstants.FORGED_VALVE_ROUTE
    val currentIdx = route.indexOfFirst { it.equals(prc.currentStage, true) }
    val suggestedNext = if (currentIdx in 0 until route.lastIndex) route[currentIdx + 1] else "Final Inspection"

    var actionType by remember { mutableStateOf("ACCEPT") }
    var acceptedQty by remember { mutableStateOf(((prc.qty - prc.completedQty).coerceAtLeast(1.0)).toInt().toString()) }
    var rejectedQty by remember { mutableStateOf("0") }
    var nextStage by remember { mutableStateOf(suggestedNext) }
    var operatorName by remember { mutableStateOf("") }
    var machineName by remember { mutableStateOf("CNC1") }
    var remark by remember { mutableStateOf("") }

    ErpFormDialog(
        title = "Stage Log: ${prc.prcNo}",
        confirmLabel = "Record & Advance",
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                actionType,
                acceptedQty.toDoubleOrNull() ?: 0.0,
                rejectedQty.toDoubleOrNull() ?: 0.0,
                nextStage,
                operatorName.trim(),
                machineName.trim(),
                remark.trim()
            )
        }
    ) {
        KeyValueLine("Product", prc.productName)
        KeyValueLine("Current Stage", prc.currentStage)
        ErpDropdownField("Action Type", actionType, listOf("ACCEPT", "PRODUCTION_LOG", "MOVEMENT", "CHALLAN_REQ"), { actionType = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(acceptedQty, { acceptedQty = it }, "Accept / OK Qty", modifier = Modifier.weight(1f))
            ErpTextField(rejectedQty, { rejectedQty = it }, "Reject Qty", modifier = Modifier.weight(1f))
        }
        ErpDropdownField("Move To Next Stage", nextStage, ErpConstants.PROCESS_STAGES, { nextStage = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(operatorName, { operatorName = it }, "Operator Name", modifier = Modifier.weight(1f))
            ErpTextField(machineName, { machineName = it }, "Machine (e.g. CNC1)", modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "Stage Remarks", singleLine = false, minLines = 2)
    }
}

@Composable
fun OutsourceScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val challans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var statusTab by remember { mutableStateOf("PENDING") }
    var searchQuery by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var editingVc by remember { mutableStateOf<OutsourceChallanRecord?>(null) }

    val filtered = remember(challans, statusTab, searchQuery) {
        challans.filter {
            (statusTab == "ALL" || it.status == statusTab) &&
                (searchQuery.isBlank() ||
                    it.challanNo.contains(searchQuery, true) ||
                    it.vendorName.contains(searchQuery, true) ||
                    it.prcNo.contains(searchQuery, true) ||
                    it.processName.contains(searchQuery, true) ||
                    it.batchNo.contains(searchQuery, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FilterChipStrip(
                options = listOf(
                    "PENDING" to "Pending (${challans.count { it.status == "PENDING" }})",
                    "COMPLETED" to "Completed (${challans.count { it.status == "COMPLETED" }})",
                    "ALL" to "All Challans"
                ),
                selectedKey = statusTab,
                onSelect = { statusTab = it },
                testTagPrefix = "vc"
            )
        }
        item {
            SectionToolbar(
                title = "Outsource / Jobwork Challans",
                subtitle = "Vendor Challans (VC), OK/Rej/WP Return reconciliation, material valuation & PDF print",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "New Challan",
                onAddClick = { showAdd = true },
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_Outsource_Challans",
                        headers = listOf("VC No", "Date", "Vendor", "PRC", "Process", "Batch", "Challan Qty", "OK", "Rej", "WP Return", "Pending", "Rate", "Mat Wt", "Mat Price", "Pre-Process", "Mat Value", "Transport", "Vehicle", "Status"),
                        rows = filtered.map {
                            listOf(it.challanNo, it.challanDate, it.vendorName, it.prcNo, it.processName, it.batchNo, "${it.challanQty}", "${it.okQty}", "${it.rejQty}", "${it.wpReturnQty}", "${it.pendingQty}", "${it.rate}", "${it.materialWeight}", "${it.materialPrice}", "${it.preProcessCost}", "${it.materialValue}", it.transportName, it.vehicleNo, it.status)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "vc"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No outsource challans found",
                    subtitle = "Create a Jobwork Challan for Forging, Heat Treatment, Shot Blasting, EP, or CNC machining.",
                    actionLabel = "Create Challan",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { vc ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(vc.challanNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = vc.processName, tone = BadgeTone.INFO)
                                StatusBadge(label = vc.status)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(vc.vendorName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text("${vc.productName} | PRC: ${vc.prcNo} | Batch: ${vc.batchNo}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    val html = PrintAndExportService.buildOutsourceChallanHtml(company, vc)
                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${vc.challanNo}", html)
                                },
                                modifier = Modifier.testTag("print_vc_${vc.id}")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print Outsource Challan", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { editingVc = vc },
                                modifier = Modifier.testTag("edit_vc_${vc.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Update challan return", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                            }
                            if (session.isAdmin) {
                                IconButton(onClick = { viewModel.deleteRecord("outsource_challans", vc.id, vc.challanNo) }) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Delete challan", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MetricPill("Challan", ErpFormatters.qty(vc.challanQty), DeepCharcoalInk, Modifier.weight(1f))
                        MetricPill("OK", ErpFormatters.qty(vc.okQty), ForestGreen, Modifier.weight(1f))
                        MetricPill("Rej/WP", "${ErpFormatters.qty(vc.rejQty)}/${ErpFormatters.qty(vc.wpReturnQty)}", MutedCrimson, Modifier.weight(1f))
                        MetricPill("Pending", ErpFormatters.qty(vc.pendingQty), if (vc.pendingQty > 0) WarmAmber else ForestGreen, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    KeyValueLine("Rate / Mat. Value", "${ErpFormatters.inr(vc.rate)} | ${ErpFormatters.inr(vc.materialValue)}", isMono = true)
                    KeyValueLine("Wt / Price / Pre-Proc", "${vc.materialWeight} kg | INR ${vc.materialPrice} | INR ${vc.preProcessCost}", isMono = true)
                    KeyValueLine("Transport / Vehicle", "${vc.transportName.ifBlank { "-" }} | ${vc.vehicleNo.ifBlank { "-" }}")
                }
            }
        }
    }

    if (showAdd || editingVc != null) {
        val base = editingVc ?: OutsourceChallanRecord(
            challanNo = "VC/26-27/${101 + challans.size}",
            challanDate = viewModel.todayStr(),
            deliveryDate = viewModel.todayStr(),
            vendorName = parties.firstOrNull { it.partyType == "VENDOR" }?.companyName ?: "",
            prcNo = prcs.firstOrNull()?.prcNo ?: "",
            productName = prcs.firstOrNull()?.productName ?: "",
            batchNo = prcs.firstOrNull()?.batchNo ?: ""
        )
        OutsourceFormDialog(
            initial = base,
            vendors = parties.filter { it.partyType == "VENDOR" }.map { it.companyName },
            prcNos = prcs.map { it.prcNo },
            onDismiss = {
                showAdd = false
                editingVc = null
            },
            onSave = {
                viewModel.saveOutsourceChallan(it)
                showAdd = false
                editingVc = null
            }
        )
    }
}

@Composable
private fun OutsourceFormDialog(
    initial: OutsourceChallanRecord,
    vendors: List<String>,
    prcNos: List<String>,
    onDismiss: () -> Unit,
    onSave: (OutsourceChallanRecord) -> Unit
) {
    var challanNo by remember { mutableStateOf(initial.challanNo) }
    var challanDate by remember { mutableStateOf(initial.challanDate) }
    var vendorName by remember { mutableStateOf(initial.vendorName) }
    var prcNo by remember { mutableStateOf(initial.prcNo) }
    var productName by remember { mutableStateOf(initial.productName) }
    var processName by remember { mutableStateOf(initial.processName) }
    var batchNo by remember { mutableStateOf(initial.batchNo) }
    var challanQty by remember { mutableStateOf(if (initial.challanQty == 0.0) "" else initial.challanQty.toString()) }
    var okQty by remember { mutableStateOf(initial.okQty.toString()) }
    var rejQty by remember { mutableStateOf(initial.rejQty.toString()) }
    var wpReturnQty by remember { mutableStateOf(initial.wpReturnQty.toString()) }
    var rate by remember { mutableStateOf(initial.rate.toString()) }
    var matWt by remember { mutableStateOf(initial.materialWeight.toString()) }
    var matPrice by remember { mutableStateOf(initial.materialPrice.toString()) }
    var preCost by remember { mutableStateOf(initial.preProcessCost.toString()) }
    var transport by remember { mutableStateOf(initial.transportName) }
    var vehicleNo by remember { mutableStateOf(initial.vehicleNo) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Create Outsource Challan" else "Update Challan / Return",
        onDismiss = onDismiss,
        confirmEnabled = challanNo.isNotBlank() && vendorName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    challanNo = challanNo.trim(),
                    challanDate = challanDate.trim(),
                    vendorName = vendorName.trim(),
                    prcNo = prcNo.trim(),
                    productName = productName.trim(),
                    processName = processName,
                    batchNo = batchNo.trim(),
                    challanQty = challanQty.toDoubleOrNull() ?: 0.0,
                    okQty = okQty.toDoubleOrNull() ?: 0.0,
                    rejQty = rejQty.toDoubleOrNull() ?: 0.0,
                    wpReturnQty = wpReturnQty.toDoubleOrNull() ?: 0.0,
                    rate = rate.toDoubleOrNull() ?: 0.0,
                    materialWeight = matWt.toDoubleOrNull() ?: 0.0,
                    materialPrice = matPrice.toDoubleOrNull() ?: 0.0,
                    preProcessCost = preCost.toDoubleOrNull() ?: 0.0,
                    transportName = transport.trim(),
                    vehicleNo = vehicleNo.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(challanNo, { challanNo = it }, "VC No. *", modifier = Modifier.weight(1f))
            ErpTextField(challanDate, { challanDate = it }, "Date", modifier = Modifier.weight(1f))
        }
        if (vendors.isNotEmpty()) {
            ErpDropdownField("Select Vendor", vendorName, vendors, { vendorName = it })
        }
        ErpTextField(vendorName, { vendorName = it }, "Jobwork Vendor Name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (prcNos.isNotEmpty()) {
                ErpDropdownField("PRC No.", prcNo, prcNos, { prcNo = it }, modifier = Modifier.weight(1f))
            } else {
                ErpTextField(prcNo, { prcNo = it }, "PRC No.", modifier = Modifier.weight(1f))
            }
            ErpTextField(batchNo, { batchNo = it }, "Batch No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(productName, { productName = it }, "Product / Valve Part")
        ErpDropdownField("Outsource Process", processName, ErpConstants.PROCESS_STAGES, { processName = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(challanQty, { challanQty = it }, "Challan Qty", modifier = Modifier.weight(1f))
            ErpTextField(okQty, { okQty = it }, "OK Recv", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(rejQty, { rejQty = it }, "Rej Qty", modifier = Modifier.weight(1f))
            ErpTextField(wpReturnQty, { wpReturnQty = it }, "W.P. Return", modifier = Modifier.weight(1f))
            ErpTextField(rate, { rate = it }, "Job Rate", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(matWt, { matWt = it }, "Mat Wt (kg)", modifier = Modifier.weight(1f))
            ErpTextField(matPrice, { matPrice = it }, "Mat Price", modifier = Modifier.weight(1f))
            ErpTextField(preCost, { preCost = it }, "Pre-Proc", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(transport, { transport = it }, "Transport", modifier = Modifier.weight(1f))
            ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No.", modifier = Modifier.weight(1f))
        }
    }
}
