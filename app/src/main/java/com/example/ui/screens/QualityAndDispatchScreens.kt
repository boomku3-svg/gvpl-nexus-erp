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
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.ConfigMasterRecord
import com.example.data.DispatchRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.FinancialYearHelper
import com.example.data.GoogleDriveService
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.QualityValidation
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.DriveAttachmentCardViewer
import com.example.ui.components.DriveAttachmentPickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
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
    QualitySuiteScreen(viewModel)
}

@Composable
fun HydroNdtSubScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val rawQcList by viewModel.qcRecords.collectAsStateWithLifecycle()
    val qcList = remember(rawQcList) {
        rawQcList.filter { com.example.data.GvplQualityCatalog.effectiveModule(it) == "HYDRO_NDT" }
    }
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val agentDraftAction by viewModel.agentDraftAction.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val canWriteQc = remember(session) { viewModel.canCurrentUserWrite("Quality & NDT") }
    val canModifyQc = remember(session) { viewModel.canCurrentUserModify("Quality & NDT") }
    val canDeleteQc = remember(session) { viewModel.canCurrentUserDelete("Quality & NDT") }
    val rbac = remember(session, canWriteQc, canModifyQc, canDeleteQc) {
        QualityValidation.buildRbacCapabilities(session.isAdmin, canWriteQc, canModifyQc, canDeleteQc)
    }

    var categoryTab by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var editingQc by remember { mutableStateOf<QcRecord?>(null) }

    LaunchedEffect(agentDraftAction, selectedFy, allPrcs, allQcRecords) {
        val act = agentDraftAction ?: return@LaunchedEffect
        if (act.type.equals("OPEN_QC", ignoreCase = true)) {
            viewModel.consumeAgentDraftAction()
            val reqPrc = act.payload["prcNo"].orEmpty().trim()
            val matchedPrc = if (reqPrc.isNotBlank()) {
                allPrcs.firstOrNull { it.prcNo.equals(reqPrc, ignoreCase = true) }
                    ?: prcs.firstOrNull { it.prcNo.equals(reqPrc, ignoreCase = true) }
            } else {
                prcs.firstOrNull() ?: allPrcs.firstOrNull()
            }
            editingQc = QcRecord(
                reportNo = FinancialYearHelper.nextFyScopedDocNo("QC", selectedFy, allQcRecords.map { it.reportNo }, 3),
                inspectionDate = viewModel.todayStr(),
                prcNo = matchedPrc?.prcNo ?: reqPrc,
                batchNo = matchedPrc?.batchNo ?: "",
                heatNo = matchedPrc?.heatNo ?: "",
                productName = matchedPrc?.productName ?: "",
                customerName = matchedPrc?.customerName ?: "",
                inspectorName = session.member?.displayName ?: "QA Engineer"
            )
            showAdd = false
        }
    }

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
                addButtonLabel = if (rbac.canWriteQuality) "New QC Report" else null,
                onAddClick = if (rbac.canWriteQuality) ({ showAdd = true }) else null,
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
                    subtitle = if (rbac.canWriteQuality) "Log Hydrostatic Shell/Seat pressure tests, Radiography, MPI, UT, DP, or PMI inspections." else "No QC/NDT records available yet (Read-Only access).",
                    actionLabel = if (rbac.canWriteQuality) "Log QC Test" else null,
                    onAction = if (rbac.canWriteQuality) ({ showAdd = true }) else null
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
                                if (qc.photoProofDataUrl.isNotBlank()) {
                                    StatusBadge(
                                        label = if (GoogleDriveService.parseDriveAttachment(qc.photoProofDataUrl) != null) "PDF (Drive)" else "Photo Proof",
                                        tone = BadgeTone.SUCCESS
                                    )
                                }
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
                            if (rbac.canModifyQuality) {
                                IconButton(
                                    onClick = { editingQc = qc },
                                    modifier = Modifier.testTag("edit_qc_${qc.id}")
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit QC report", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (rbac.canDeleteQuality) {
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
                    if (qc.photoProofDataUrl.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        DriveAttachmentCardViewer(
                            value = qc.photoProofDataUrl,
                            onOpenError = { viewModel.showMessage(it) }
                        )
                    }
                }
            }
        }
    }

    if (showAdd || editingQc != null) {
        val prcPool = if (prcs.isNotEmpty()) prcs else allPrcs
        val defaultPrc = prcPool.firstOrNull()
        val base = editingQc ?: QcRecord(
            reportNo = FinancialYearHelper.nextFyScopedDocNo("QC", selectedFy, allQcRecords.map { it.reportNo }, 3),
            inspectionDate = viewModel.todayStr(),
            prcNo = defaultPrc?.prcNo ?: "",
            batchNo = defaultPrc?.batchNo ?: "",
            heatNo = defaultPrc?.heatNo ?: "",
            productName = defaultPrc?.productName ?: "",
            customerName = defaultPrc?.customerName ?: "",
            inspectorName = session.member?.displayName ?: "QA Engineer"
        )
        QcFormDialog(
            viewModel = viewModel,
            initial = base,
            existingQcRecords = allQcRecords,
            prcs = prcPool,
            employees = employees,
            configMasters = configMasters,
            onNavigateToCreator = { label, dest, sub ->
                showAdd = false
                editingQc = null
                viewModel.navigateToMasterCreator(label, dest, sub)
            },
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
    viewModel: ErpViewModel,
    initial: QcRecord,
    existingQcRecords: List<QcRecord>,
    prcs: List<PrcRecord>,
    employees: List<EmployeeRecord>,
    configMasters: List<ConfigMasterRecord>,
    onNavigateToCreator: (String, ErpDestination, String?) -> Unit,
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
    var photoProofDataUrl by remember { mutableStateOf(initial.photoProofDataUrl) }
    var errorText by remember(initial.id) { mutableStateOf<String?>(null) }

    val prcOptions = remember(prcs) {
        prcs.filter { it.prcNo.isNotBlank() }.map { p ->
            SearchableOption(
                value = p.prcNo,
                label = "${p.prcNo} — ${p.productName}",
                sublabel = "Customer: ${p.customerName.ifBlank { "-" }} | Heat: ${p.heatNo.ifBlank { "-" }} | Batch: ${p.batchNo.ifBlank { "-" }}"
            )
        }
    }
    val inspectorOptions = remember(employees) {
        employees.filter { it.active }.map { emp ->
            SearchableOption(
                value = emp.name,
                label = emp.name,
                sublabel = "${emp.empCode} | ${emp.department.ifBlank { emp.designation }}"
            )
        }.distinctBy { it.value.lowercase() }
    }
    val methodOptions = remember(configMasters) {
        val defaults = listOf(
            "HYDROSTATIC_SHELL", "HYDROSTATIC_SEAT", "PNEUMATIC_SEAT",
            "RADIOGRAPHY", "MPI", "UT", "DP", "PMI",
            "LINE_INSPECTION", "FINAL_INSPECTION"
        )
        val fromConfig = configMasters
            .filter { it.status.equals("ACTIVE", ignoreCase = true) && it.masterType.equals("TEST_TYPE", ignoreCase = true) && it.name.isNotBlank() }
            .map { it.name.trim() }
        (fromConfig + defaults).distinct().map { SearchableOption(value = it, label = it) }
    }

    ErpFormDialog(
        title = if (initial.id.isBlank()) "Log QC / NDT / Hydro Test" else "Edit QC Report ${initial.reportNo}",
        onDismiss = onDismiss,
        onConfirm = {
            val shellVal = if (shellBar.isBlank()) 0.0 else shellBar.toDoubleOrNull() ?: -1.0
            val seatVal = if (seatBar.isBlank()) 0.0 else seatBar.toDoubleOrNull() ?: -1.0
            val pneuVal = if (pneuBar.isBlank()) 0.0 else pneuBar.toDoubleOrNull() ?: -1.0
            val holdVal = if (holdSec.isBlank()) 0 else holdSec.toIntOrNull() ?: -1
            val inspVal = if (inspected.isBlank()) 0.0 else inspected.toDoubleOrNull() ?: -1.0
            val accVal = if (accepted.isBlank()) 0.0 else accepted.toDoubleOrNull() ?: -1.0
            val rejVal = if (rejected.isBlank()) 0.0 else rejected.toDoubleOrNull() ?: -1.0
            val check = QualityValidation.validateHydroNdtRecord(
                reportNo = reportNo.trim(),
                inspectionDate = date.trim(),
                productName = productName.trim(),
                testCategory = category,
                shellPressureBar = shellVal,
                seatPressureBar = seatVal,
                pneumaticPressureBar = pneuVal,
                holdTimeSec = holdVal,
                inspectedQty = inspVal,
                acceptedQty = accVal,
                rejectedQty = rejVal,
                existingQcRecords = existingQcRecords,
                editingId = initial.id
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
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
                    shellPressureBar = shellVal,
                    seatPressureBar = seatVal,
                    pneumaticPressureBar = pneuVal,
                    holdTimeSec = holdVal,
                    inspectedQty = inspVal,
                    acceptedQty = accVal,
                    rejectedQty = rejVal,
                    inspectorName = inspector.trim(),
                    result = result,
                    remarks = remarks.trim(),
                    photoProofDataUrl = photoProofDataUrl
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(reportNo, { reportNo = it }, "Report No. *", modifier = Modifier.weight(1f))
            ErpTextField(date, { date = it }, "Test Date", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "PRC No.",
                selectedValue = prcNo,
                options = prcOptions,
                onSelect = { chosen ->
                    prcNo = chosen
                    prcs.firstOrNull { it.prcNo.equals(chosen, ignoreCase = true) }?.let { matched ->
                        if (matched.productName.isNotBlank()) productName = matched.productName
                        if (matched.batchNo.isNotBlank()) batchNo = matched.batchNo
                        if (matched.heatNo.isNotBlank()) heatNo = matched.heatNo
                        if (matched.customerName.isNotBlank()) customerName = matched.customerName
                    }
                },
                placeholder = "Search PRC...",
                allowCustom = true,
                addNewLabel = "Create PRC in Production",
                onAddNew = { onNavigateToCreator("Production SOP Desk", ErpDestination.PRODUCTION, "SOP_DESK") },
                modifier = Modifier.weight(1f),
                testTag = "qc_prc_picker"
            )
            ErpTextField(batchNo, { batchNo = it }, "Batch No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(productName, { productName = it }, "Valve / Component *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(heatNo, { heatNo = it }, "Heat No.", modifier = Modifier.weight(1f))
            ErpTextField(customerName, { customerName = it }, "Customer", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Category", category, listOf("HYDRO_PNEUMATIC", "NDT", "FINAL_INSPECTION"), { category = it }, modifier = Modifier.weight(1f))
            ErpSearchableDropdownField(
                label = "Method",
                selectedValue = method,
                options = methodOptions,
                onSelect = { method = it },
                placeholder = "Search test method...",
                allowCustom = true,
                addNewLabel = "Add Test Type",
                onAddNew = { onNavigateToCreator("Test Types", ErpDestination.CONFIGURATION, "TEST_TYPE") },
                modifier = Modifier.weight(1f),
                testTag = "qc_method_picker"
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
            ErpSearchableDropdownField(
                label = "QA Inspector",
                selectedValue = inspector,
                options = inspectorOptions,
                onSelect = { inspector = it },
                placeholder = "Search employee...",
                allowCustom = true,
                addNewLabel = "Add Employee",
                onAddNew = { onNavigateToCreator("User Master", ErpDestination.USER_MASTER, "USER_MASTER") },
                modifier = Modifier.weight(1f),
                testTag = "qc_inspector_picker"
            )
            ErpDropdownField("Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it }, modifier = Modifier.weight(0.8f))
        }
        ErpTextField(remarks, { remarks = it }, "Observations / Zero-Leakage Notes", singleLine = false, minLines = 2)
        DriveAttachmentPickerField(
            viewModel = viewModel,
            value = photoProofDataUrl,
            onValueChange = { photoProofDataUrl = it },
            categoryPrefix = "QC_HYDRO_NDT",
            refNo = reportNo,
            label = "Attach Hydro / NDT Report PDF or Gauge Photo (5 TB Drive)",
            testTagPrefix = "qc_hydro"
        )
    }
}

@Composable
fun PackingDispatchScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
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

    val canWriteDispatch = remember(session) { viewModel.canCurrentUserWrite("Packing & Dispatch") }
    val canModifyDispatch = remember(session) { viewModel.canCurrentUserModify("Packing & Dispatch") }
    val canDeleteDispatch = remember(session) { viewModel.canCurrentUserDelete("Packing & Dispatch") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GvplCard(contentPadding = PaddingValues(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sales Enquiry, Quotation, Order, Packing & Delivery Challan", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                        Text("Use the full Sales Suite for end-to-end commercial orders, packing lists & official GVPL Delivery Challan PDFs.", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.navigateTo(ErpDestination.SALES) },
                        modifier = Modifier.testTag("dispatch_open_sales_suite_btn")
                    ) {
                        Text("Open Sales Suite")
                    }
                }
            }
        }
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
                addButtonLabel = if (canWriteDispatch) "New Dispatch" else null,
                onAddClick = if (canWriteDispatch) ({ showAdd = true }) else null,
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
                    subtitle = if (canWriteDispatch) "Create a box-wise packing list and printable dispatch gate pass." else "No packing or dispatch records available yet (Read-Only access).",
                    actionLabel = if (canWriteDispatch) "Create Dispatch" else null,
                    onAction = if (canWriteDispatch) ({ showAdd = true }) else null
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
                                if (dsp.photoProofDataUrl.isNotBlank()) {
                                    StatusBadge(
                                        label = if (GoogleDriveService.parseDriveAttachment(dsp.photoProofDataUrl) != null) "PDF (Drive)" else "Photo Proof",
                                        tone = BadgeTone.SUCCESS
                                    )
                                }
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
                            if (canModifyDispatch) {
                                IconButton(
                                    onClick = { editingDsp = dsp },
                                    modifier = Modifier.testTag("edit_dsp_${dsp.id}")
                                ) {
                                    Icon(GvplIcons.EditPen, contentDescription = "Edit dispatch", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (canDeleteDispatch) {
                                IconButton(onClick = { viewModel.deleteDispatchWithReversal(dsp) }) {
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
                    if (dsp.photoProofDataUrl.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        DriveAttachmentCardViewer(
                            value = dsp.photoProofDataUrl,
                            onOpenError = { viewModel.showMessage(it) }
                        )
                    }
                }
            }
        }
    }

    if (showAdd || editingDsp != null) {
        val prcPool = if (prcs.isNotEmpty()) prcs else allPrcs
        val defaultPrc = prcPool.firstOrNull()
        val base = editingDsp ?: DispatchRecord(
            dispatchNo = FinancialYearHelper.nextFyScopedDocNo("DSP", selectedFy, allDispatches.map { it.dispatchNo }, 3),
            dispatchDate = viewModel.todayStr(),
            targetDate = viewModel.todayStr(),
            prcNo = defaultPrc?.prcNo ?: "",
            customerName = defaultPrc?.customerName ?: "",
            soNo = defaultPrc?.soNo ?: ""
        )
        DispatchFormDialog(
            viewModel = viewModel,
            initial = base,
            prcs = prcPool,
            parties = parties,
            itemsList = itemsList,
            configMasters = configMasters,
            onQuickAddItem = { viewModel.saveItem(it) },
            onQuickAddParty = { viewModel.saveParty(it) },
            onQuickAddConfig = { viewModel.saveConfigMaster(it) },
            onNavigateToCreator = { label, dest, sub ->
                showAdd = false
                editingDsp = null
                viewModel.navigateToMasterCreator(label, dest, sub)
            },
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
    viewModel: ErpViewModel,
    initial: DispatchRecord,
    prcs: List<PrcRecord>,
    parties: List<PartyRecord>,
    itemsList: List<ItemRecord>,
    configMasters: List<ConfigMasterRecord>,
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (String, ErpDestination, String?) -> Unit,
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
    var photoProofDataUrl by remember { mutableStateOf(initial.photoProofDataUrl) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val customerOptions = remember(parties) {
        parties.filter { it.partyType == "CUSTOMER" || it.partyType == "BOTH" || it.partyType.isBlank() }
            .ifEmpty { parties }
            .map { p ->
                SearchableOption(
                    value = p.companyName,
                    label = p.companyName,
                    sublabel = listOfNotNull(
                        p.gstin.takeIf { it.isNotBlank() },
                        p.city.takeIf { it.isNotBlank() }
                    ).joinToString(" | ")
                )
            }
            .distinctBy { it.value.lowercase() }
    }
    val prcOptions = remember(prcs) {
        prcs.filter { it.prcNo.isNotBlank() }.map { p ->
            SearchableOption(
                value = p.prcNo,
                label = "${p.prcNo} — ${p.productName}",
                sublabel = "Customer: ${p.customerName.ifBlank { "-" }} | Qty: ${ErpFormatters.qty(p.qty)}"
            )
        }
    }
    val packingOptions = remember(itemsList) {
        val preferred = itemsList.filter { it.itemType == "PACKING_MATERIAL" }
        val others = itemsList.filter { it.itemType != "PACKING_MATERIAL" }
        (preferred + others).map { item ->
            SearchableOption(
                value = item.itemName,
                label = item.itemName,
                sublabel = "${item.itemType} | Stock: ${ErpFormatters.qty(item.stockQty)} ${item.uom}"
            )
        }.distinctBy { it.value.lowercase() }
    }
    val transportOptions = remember(configMasters) {
        configMasters
            .filter { it.status.equals("ACTIVE", ignoreCase = true) && it.masterType.equals("TRANSPORT", ignoreCase = true) && it.name.isNotBlank() }
            .map { SearchableOption(value = it.name, label = it.name, sublabel = it.code.ifBlank { it.subtitle }) }
            .distinctBy { it.value.lowercase() }
    }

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
                    status = status,
                    photoProofDataUrl = photoProofDataUrl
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
        ErpSearchableDropdownField(
            label = "Customer Name *",
            selectedValue = customer,
            options = customerOptions,
            onSelect = { customer = it },
            placeholder = "Search customer...",
            allowCustom = true,
            addNewLabel = "+ Add Customer Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("CUSTOMER", q) },
            testTag = "dispatch_customer_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "PRC No.",
                selectedValue = prcNo,
                options = prcOptions,
                onSelect = { chosen ->
                    prcNo = chosen
                    prcs.firstOrNull { it.prcNo.equals(chosen, ignoreCase = true) }?.let { matched ->
                        if (customer.isBlank() && matched.customerName.isNotBlank()) customer = matched.customerName
                    }
                },
                placeholder = "Search PRC...",
                allowCustom = true,
                addNewLabel = "Create PRC",
                onAddNew = { onNavigateToCreator("Production SOP Desk", ErpDestination.PRODUCTION, "SOP_DESK") },
                modifier = Modifier.weight(1f),
                testTag = "dispatch_prc_picker"
            )
            ErpTextField(invoiceNo, { invoiceNo = it }, "Tax Invoice No.", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Packing Material (Crate / Box / End Caps)",
            selectedValue = packingMaterial,
            options = packingOptions,
            onSelect = { packingMaterial = it },
            placeholder = "Search packing item...",
            allowCustom = true,
            addNewLabel = "+ Add Packing Material Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("PACKING_MATERIAL", q) },
            testTag = "dispatch_packing_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(boxCount, { boxCount = it }, "Boxes", modifier = Modifier.weight(0.7f))
            ErpTextField(totalQty, { totalQty = it }, "Valve Qty", modifier = Modifier.weight(0.9f))
            ErpTextField(netWt, { netWt = it }, "Net kg", modifier = Modifier.weight(1f))
            ErpTextField(grossWt, { grossWt = it }, "Gross kg", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Transporter",
                selectedValue = transport,
                options = transportOptions,
                onSelect = { transport = it },
                placeholder = "Search transporter...",
                allowCustom = true,
                addNewLabel = "Add Transport",
                onAddNew = { onNavigateToCreator("Transport Master", ErpDestination.CONFIGURATION, "TRANSPORT") },
                modifier = Modifier.weight(1f),
                testTag = "dispatch_transport_picker"
            )
            ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No.", modifier = Modifier.weight(1f))
        }
        ErpTextField(lrNo, { lrNo = it }, "LR / Consignment No.")
        ErpTextField(boxDetails, { boxDetails = it }, "Box-Wise Packing List Details", singleLine = false, minLines = 3)
        DriveAttachmentPickerField(
            viewModel = viewModel,
            value = photoProofDataUrl,
            onValueChange = { photoProofDataUrl = it },
            categoryPrefix = "DISPATCH_LR",
            refNo = dispatchNo,
            label = "Attach Crate / LR / Packing PDF or Photo (5 TB Drive)",
            testTagPrefix = "dispatch_lr"
        )
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.Customer -> customer = created
                    is QuickAddTarget.SubItem -> packingMaterial = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }
}
