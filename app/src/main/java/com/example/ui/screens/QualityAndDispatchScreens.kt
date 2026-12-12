package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DispatchRecord
import com.example.data.QcRecord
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
fun QualityNdtScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val qcList by viewModel.qcRecords.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var categoryTab by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var editingQc by remember { mutableStateOf<QcRecord?>(null) }

    val filtered = remember(qcList, categoryTab, searchQuery) {
        qcList.filter {
            (categoryTab == "ALL" || it.testCategory == categoryTab) &&
                (searchQuery.isBlank() ||
                    it.reportNo.contains(searchQuery, true) ||
                    it.prcNo.contains(searchQuery, true) ||
                    it.productName.contains(searchQuery, true) ||
                    it.testMethod.contains(searchQuery, true) ||
                    it.heatNo.contains(searchQuery, true))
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
                    "ALL" to "All Reports (${qcList.size})",
                    "HYDRO_PNEUMATIC" to "Hydrostatic / Pneumatic",
                    "NDT" to "NDT (RT / MPI / UT / DP / PMI)",
                    "FINAL_INSPECTION" to "Line / Final Inspection"
                ),
                selectedKey = categoryTab,
                onSelect = { categoryTab = it },
                testTagPrefix = "qc"
            )
        }
        item {
            SectionToolbar(
                title = "Quality, NDT & Valve Pressure Testing",
                subtitle = "API 598 Shell/Seat Hydrostatic tests, RT/MPI/UT/DP/PMI logs & Printable Test Certificates",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "New QC Report",
                onAddClick = { showAdd = true },
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_QC_NDT_Reports",
                        headers = listOf("Report No", "Date", "PRC", "Batch", "Heat", "Product", "Category", "Method", "Standard", "Shell Bar", "Seat Bar", "Pneu Bar", "Hold Sec", "Insp", "Pass", "Rej", "Inspector", "Result"),
                        rows = filtered.map {
                            listOf(it.reportNo, it.inspectionDate, it.prcNo, it.batchNo, it.heatNo, it.productName, it.testCategory, it.testMethod, it.standardSpec, "${it.shellPressureBar}", "${it.seatPressureBar}", "${it.pneumaticPressureBar}", "${it.holdTimeSec}", "${it.inspectedQty}", "${it.acceptedQty}", "${it.rejectedQty}", it.inspectorName, it.result)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "qc"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No QC / NDT records found",
                    subtitle = "Log Hydrostatic Shell/Seat pressure tests, Radiography, MPI, UT, DP, or PMI inspections.",
                    actionLabel = "Log QC Test",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { qc ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(qc.reportNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = qc.testMethod, tone = BadgeTone.INFO)
                                StatusBadge(label = qc.result)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(qc.productName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text("PRC: ${qc.prcNo} | Batch: ${qc.batchNo} | Heat: ${qc.heatNo}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    val html = PrintAndExportService.buildQcCertificateHtml(company, qc)
                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${qc.reportNo}", html)
                                },
                                modifier = Modifier.testTag("print_qc_${qc.id}")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print QC Test Certificate PDF", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { editingQc = qc },
                                modifier = Modifier.testTag("edit_qc_${qc.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit QC report", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                            }
                            if (session.isAdmin) {
                                IconButton(onClick = { viewModel.deleteRecord("qc_records", qc.id, qc.reportNo) }) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Delete QC report", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (qc.testCategory == "HYDRO_PNEUMATIC") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetricPill("Shell Bar", ErpFormatters.qty(qc.shellPressureBar), GvplRoyalBlue, Modifier.weight(1f))
                            MetricPill("Seat Bar", ErpFormatters.qty(qc.seatPressureBar), GvplRoyalBlue, Modifier.weight(1f))
                            MetricPill("Pneu Bar", ErpFormatters.qty(qc.pneumaticPressureBar), DeepCharcoalInk, Modifier.weight(1f))
                            MetricPill("Hold Sec", "${qc.holdTimeSec}s", DeepCharcoalInk, Modifier.weight(0.8f))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricPill("Inspected", ErpFormatters.qty(qc.inspectedQty), DeepCharcoalInk, Modifier.weight(1f))
                        MetricPill("Accepted", ErpFormatters.qty(qc.acceptedQty), ForestGreen, Modifier.weight(1f))
                        MetricPill("Rejected", ErpFormatters.qty(qc.rejectedQty), if (qc.rejectedQty > 0) MutedCrimson else MutedSlateInk, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("Standard / Inspector", "${qc.standardSpec} | ${qc.inspectorName}")
                    if (qc.remarks.isNotBlank()) {
                        KeyValueLine("Remarks", qc.remarks)
                    }
                }
            }
        }
    }

    if (showAdd || editingQc != null) {
        val defaultPrc = prcs.firstOrNull()
        val base = editingQc ?: QcRecord(
            reportNo = "QC/26-27/${101 + qcList.size}",
            inspectionDate = viewModel.todayStr(),
            prcNo = defaultPrc?.prcNo ?: "",
            batchNo = defaultPrc?.batchNo ?: "",
            heatNo = defaultPrc?.heatNo ?: "",
            productName = defaultPrc?.productName ?: "",
            customerName = defaultPrc?.customerName ?: "",
            inspectorName = session.member?.displayName ?: "QA Engineer"
        )
        QcFormDialog(
            initial = base,
            prcNos = prcs.map { it.prcNo },
            onDismiss = {
                showAdd = false
                editingQc = null
            },
            onSave = {
                viewModel.saveQcRecord(it)
                showAdd = false
                editingQc = null
            }
        )
    }
}

@Composable
private fun QcFormDialog(
    initial: QcRecord,
    prcNos: List<String>,
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    var reportNo by remember { mutableStateOf(initial.reportNo) }
    var date by remember { mutableStateOf(initial.inspectionDate) }
    var prcNo by remember { mutableStateOf(initial.prcNo) }
    var batchNo by remember { mutableStateOf(initial.batchNo) }
    var heatNo by remember { mutableStateOf(initial.heatNo) }
    var productName by remember { mutableStateOf(initial.productName) }
    var customerName by remember { mutableStateOf(initial.customerName) }
    var category by remember { mutableStateOf(initial.testCategory) }
    var method by remember { mutableStateOf(initial.testMethod) }
    var standardSpec by remember { mutableStateOf(initial.standardSpec) }
    var shellBar by remember { mutableStateOf(initial.shellPressureBar.toString()) }
    var seatBar by remember { mutableStateOf(initial.seatPressureBar.toString()) }
    var pneuBar by remember { mutableStateOf(initial.pneumaticPressureBar.toString()) }
    var holdSec by remember { mutableStateOf(initial.holdTimeSec.toString()) }
    var inspected by remember { mutableStateOf(if (initial.inspectedQty == 0.0) "" else initial.inspectedQty.toString()) }
    var accepted by remember { mutableStateOf(if (initial.acceptedQty == 0.0) "" else initial.acceptedQty.toString()) }
    var rejected by remember { mutableStateOf(initial.rejectedQty.toString()) }
    var inspector by remember { mutableStateOf(initial.inspectorName) }
    var result by remember { mutableStateOf(initial.result) }
    var remarks by remember { mutableStateOf(initial.remarks) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Log QC / NDT / Hydro Test" else "Edit QC Report ${initial.reportNo}",
        onDismiss = onDismiss,
        confirmEnabled = reportNo.isNotBlank() && productName.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    reportNo = reportNo.trim(),
                    inspectionDate = date.trim(),
                    prcNo = prcNo.trim(),
                    batchNo = batchNo.trim(),
                    heatNo = heatNo.trim(),
                    productName = productName.trim(),
                    customerName = customerName.trim(),
                    testCategory = category,
                    testMethod = method,
                    standardSpec = standardSpec.trim(),
                    shellPressureBar = shellBar.toDoubleOrNull() ?: 0.0,
                    seatPressureBar = seatBar.toDoubleOrNull() ?: 0.0,
                    pneumaticPressureBar = pneuBar.toDoubleOrNull() ?: 0.0,
                    holdTimeSec = holdSec.toIntOrNull() ?: 60,
                    inspectedQty = inspected.toDoubleOrNull() ?: 0.0,
                    acceptedQty = accepted.toDoubleOrNull() ?: 0.0,
                    rejectedQty = rejected.toDoubleOrNull() ?: 0.0,
                    inspectorName = inspector.trim(),
                    result = result,
                    remarks = remarks.trim()
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(reportNo, { reportNo = it }, "Report No. *", modifier = Modifier.weight(1f))
            ErpTextField(date, { date = it }, "Test Date", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (prcNos.isNotEmpty()) {
                ErpDropdownField("PRC No.", prcNo, prcNos, { prcNo = it }, modifier = Modifier.weight(1f))
            } else {
                ErpTextField(prcNo, { prcNo = it }, "PRC No.", modifier = Modifier.weight(1f))
            }
            ErpTextField(batchNo, { batchNo = it }, "Batch No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(productName, { productName = it }, "Valve / Component *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(heatNo, { heatNo = it }, "Heat No.", modifier = Modifier.weight(1f))
            ErpTextField(customerName, { customerName = it }, "Customer", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Category", category, listOf("HYDRO_PNEUMATIC", "NDT", "FINAL_INSPECTION"), { category = it }, modifier = Modifier.weight(1f))
            ErpDropdownField(
                "Method",
                method,
                listOf("HYDROSTATIC_SHELL", "HYDROSTATIC_SEAT", "PNEUMATIC_SEAT", "RADIOGRAPHY", "MPI", "UT", "DP", "PMI", "LINE_INSPECTION", "FINAL_INSPECTION"),
                { method = it },
                modifier = Modifier.weight(1f)
            )
        }
        ErpTextField(standardSpec, { standardSpec = it }, "Standard Spec (API 598 / ASME B16.34)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(shellBar, { shellBar = it }, "Shell Bar", modifier = Modifier.weight(1f))
            ErpTextField(seatBar, { seatBar = it }, "Seat Bar", modifier = Modifier.weight(1f))
            ErpTextField(pneuBar, { pneuBar = it }, "Pneu Bar", modifier = Modifier.weight(1f))
            ErpTextField(holdSec, { holdSec = it }, "Hold s", modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspected, { inspected = it }, "Insp Qty", modifier = Modifier.weight(1f))
            ErpTextField(accepted, { accepted = it }, "Pass Qty", modifier = Modifier.weight(1f))
            ErpTextField(rejected, { rejected = it }, "Rej Qty", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspector, { inspector = it }, "QA Inspector", modifier = Modifier.weight(1f))
            ErpDropdownField("Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it }, modifier = Modifier.weight(0.8f))
        }
        ErpTextField(remarks, { remarks = it }, "Observations / Zero-Leakage Notes", singleLine = false, minLines = 2)
    }
}

@Composable
fun PackingDispatchScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var statusFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var editingDsp by remember { mutableStateOf<DispatchRecord?>(null) }

    val packingStock = remember(itemsList) { itemsList.filter { it.itemType == "PACKING_MATERIAL" } }
    val filtered = remember(dispatches, statusFilter, searchQuery) {
        dispatches.filter {
            (statusFilter == "ALL" || it.status == statusFilter) &&
                (searchQuery.isBlank() ||
                    it.dispatchNo.contains(searchQuery, true) ||
                    it.customerName.contains(searchQuery, true) ||
                    it.prcNo.contains(searchQuery, true) ||
                    it.invoiceNo.contains(searchQuery, true) ||
                    it.lrNo.contains(searchQuery, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (packingStock.isNotEmpty()) {
            item {
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Text("Packing Material Stock (Boxes, Crates, End Caps & Labels)", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        packingStock.take(3).forEach { pk ->
                            MetricPill(
                                label = pk.itemName.take(18),
                                value = "${ErpFormatters.qty(pk.stockQty)} ${pk.uom}",
                                valueColor = if (pk.stockQty <= pk.minStockQty) WarmAmber else ForestGreen,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        item {
            FilterChipStrip(
                options = listOf(
                    "ALL" to "All Dispatches (${dispatches.size})",
                    "PACKING" to "Packing",
                    "READY" to "Ready",
                    "DISPATCHED" to "Dispatched",
                    "DELAYED" to "Delayed"
                ),
                selectedKey = statusFilter,
                onSelect = { statusFilter = it },
                testTagPrefix = "dispatch"
            )
        }
        item {
            SectionToolbar(
                title = "Packing Lists & Dispatch Gate Passes",
                subtitle = "Box-wise packing breakdown, Net/Gross weight, Transport/LR & Printable Gate Pass PDF",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = "New Dispatch",
                onAddClick = { showAdd = true },
                onExportCsv = {
                    val res = PrintAndExportService.exportCsvAndShare(
                        context = context,
                        fileNamePrefix = "GVPL_Packing_Dispatch",
                        headers = listOf("Dispatch No", "Date", "Target", "Customer", "PRC", "Invoice", "Packing Material", "Boxes", "Total Qty", "Net Wt kg", "Gross Wt kg", "Transport", "Vehicle", "LR No", "Status"),
                        rows = filtered.map {
                            listOf(it.dispatchNo, it.dispatchDate, it.targetDate, it.customerName, it.prcNo, it.invoiceNo, it.packingMaterial, "${it.boxCount}", "${it.totalQty}", "${it.netWeightKg}", "${it.grossWeightKg}", it.transportName, it.vehicleNo, it.lrNo, it.status)
                        }
                    )
                    viewModel.showMessage(res.getOrElse { "Export failed" })
                },
                testTagPrefix = "dispatch"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No packing or dispatch records",
                    subtitle = "Create a box-wise packing list and printable dispatch gate pass.",
                    actionLabel = "Create Dispatch",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { dsp ->
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(dsp.dispatchNo, style = MonoCodeStyle, color = GvplRoyalBlue)
                                StatusBadge(label = dsp.status)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(dsp.customerName, style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                            Text("PRC: ${dsp.prcNo} | Inv: ${dsp.invoiceNo.ifBlank { "-" }} | Date: ${dsp.dispatchDate}", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    val html = PrintAndExportService.buildPackingDispatchHtml(company, dsp)
                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${dsp.dispatchNo}", html)
                                },
                                modifier = Modifier.testTag("print_dsp_${dsp.id}")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print Packing List & Gate Pass", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { editingDsp = dsp },
                                modifier = Modifier.testTag("edit_dsp_${dsp.id}")
                            ) {
                                Icon(GvplIcons.EditPen, contentDescription = "Edit dispatch", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                            }
                            if (session.isAdmin) {
                                IconButton(onClick = { viewModel.deleteRecord("dispatches", dsp.id, dsp.dispatchNo) }) {
                                    Icon(GvplIcons.TrashDelete, contentDescription = "Delete dispatch", tint = MutedCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MetricPill("Boxes", "${dsp.boxCount}", DeepCharcoalInk, Modifier.weight(0.8f))
                        MetricPill("Qty", ErpFormatters.qty(dsp.totalQty), GvplRoyalBlue, Modifier.weight(0.9f))
                        MetricPill("Net Wt", "${ErpFormatters.qty(dsp.netWeightKg)} kg", DeepCharcoalInk, Modifier.weight(1f))
                        MetricPill("Gross Wt", "${ErpFormatters.qty(dsp.grossWeightKg)} kg", ForestGreen, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = StructuralBorder.copy(alpha = 0.6f))
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("Packing Material", dsp.packingMaterial)
                    KeyValueLine("Transport / Vehicle / LR", "${dsp.transportName} | ${dsp.vehicleNo.ifBlank { "-" }} | ${dsp.lrNo.ifBlank { "-" }}")
                    if (dsp.boxDetailsText.isNotBlank()) {
                        KeyValueLine("Box Breakdown", dsp.boxDetailsText)
                    }
                }
            }
        }
    }

    if (showAdd || editingDsp != null) {
        val defaultPrc = prcs.firstOrNull()
        val base = editingDsp ?: DispatchRecord(
            dispatchNo = "DSP/26-27/${101 + dispatches.size}",
            dispatchDate = viewModel.todayStr(),
            targetDate = viewModel.todayStr(),
            prcNo = defaultPrc?.prcNo ?: "",
            customerName = defaultPrc?.customerName ?: "",
            soNo = defaultPrc?.soNo ?: ""
        )
        DispatchFormDialog(
            initial = base,
            prcNos = prcs.map { it.prcNo },
            onDismiss = {
                showAdd = false
                editingDsp = null
            },
            onSave = {
                viewModel.saveDispatch(it)
                showAdd = false
                editingDsp = null
            }
        )
    }
}

@Composable
private fun DispatchFormDialog(
    initial: DispatchRecord,
    prcNos: List<String>,
    onDismiss: () -> Unit,
    onSave: (DispatchRecord) -> Unit
) {
    var dispatchNo by remember { mutableStateOf(initial.dispatchNo) }
    var date by remember { mutableStateOf(initial.dispatchDate) }
    var targetDate by remember { mutableStateOf(initial.targetDate) }
    var prcNo by remember { mutableStateOf(initial.prcNo) }
    var customer by remember { mutableStateOf(initial.customerName) }
    var invoiceNo by remember { mutableStateOf(initial.invoiceNo) }
    var packingMaterial by remember { mutableStateOf(initial.packingMaterial) }
    var boxCount by remember { mutableStateOf(initial.boxCount.toString()) }
    var totalQty by remember { mutableStateOf(if (initial.totalQty == 0.0) "" else initial.totalQty.toString()) }
    var netWt by remember { mutableStateOf(if (initial.netWeightKg == 0.0) "" else initial.netWeightKg.toString()) }
    var grossWt by remember { mutableStateOf(if (initial.grossWeightKg == 0.0) "" else initial.grossWeightKg.toString()) }
    var transport by remember { mutableStateOf(initial.transportName) }
    var vehicleNo by remember { mutableStateOf(initial.vehicleNo) }
    var lrNo by remember { mutableStateOf(initial.lrNo) }
    var boxDetails by remember { mutableStateOf(initial.boxDetailsText) }
    var status by remember { mutableStateOf(initial.status) }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Create Packing & Dispatch" else "Edit Dispatch ${initial.dispatchNo}",
        onDismiss = onDismiss,
        confirmEnabled = dispatchNo.isNotBlank() && customer.isNotBlank(),
        onConfirm = {
            onSave(
                initial.copy(
                    dispatchNo = dispatchNo.trim(),
                    dispatchDate = date.trim(),
                    targetDate = targetDate.trim(),
                    prcNo = prcNo.trim(),
                    customerName = customer.trim(),
                    invoiceNo = invoiceNo.trim(),
                    packingMaterial = packingMaterial.trim(),
                    boxCount = boxCount.toIntOrNull() ?: 1,
                    totalQty = totalQty.toDoubleOrNull() ?: 0.0,
                    netWeightKg = netWt.toDoubleOrNull() ?: 0.0,
                    grossWeightKg = grossWt.toDoubleOrNull() ?: 0.0,
                    transportName = transport.trim(),
                    vehicleNo = vehicleNo.trim(),
                    lrNo = lrNo.trim(),
                    boxDetailsText = boxDetails.trim(),
                    status = status
                )
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(dispatchNo, { dispatchNo = it }, "Dispatch No. *", modifier = Modifier.weight(1f))
            ErpDropdownField("Status", status, listOf("PACKING", "READY", "DISPATCHED", "DELAYED"), { status = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(date, { date = it }, "Dispatch Date", modifier = Modifier.weight(1f))
            ErpTextField(targetDate, { targetDate = it }, "Target Date", modifier = Modifier.weight(1f))
        }
        ErpTextField(customer, { customer = it }, "Customer Name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (prcNos.isNotEmpty()) {
                ErpDropdownField("PRC No.", prcNo, prcNos, { prcNo = it }, modifier = Modifier.weight(1f))
            } else {
                ErpTextField(prcNo, { prcNo = it }, "PRC No.", modifier = Modifier.weight(1f))
            }
            ErpTextField(invoiceNo, { invoiceNo = it }, "Tax Invoice No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(packingMaterial, { packingMaterial = it }, "Packing Material (Crate / Box / End Caps)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(boxCount, { boxCount = it }, "Boxes", modifier = Modifier.weight(0.7f))
            ErpTextField(totalQty, { totalQty = it }, "Valve Qty", modifier = Modifier.weight(0.9f))
            ErpTextField(netWt, { netWt = it }, "Net kg", modifier = Modifier.weight(1f))
            ErpTextField(grossWt, { grossWt = it }, "Gross kg", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(transport, { transport = it }, "Transporter", modifier = Modifier.weight(1f))
            ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(lrNo, { lrNo = it }, "LR / Consignment No.")
        ErpTextField(boxDetails, { boxDetails = it }, "Box-Wise Packing List Details", singleLine = false, minLines = 3)
    }
}
