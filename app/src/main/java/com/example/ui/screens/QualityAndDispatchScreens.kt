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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpDestination
import com.example.data.FinancialYearHelper
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.QualityDetails
import com.example.data.QualityValidation
import com.example.data.GvplQualityCatalog
import com.example.data.GoogleDriveService
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.DriveAttachmentCardViewer
import com.example.ui.components.DriveAttachmentPickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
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
                        AdaptiveRowActions(
                            actions = buildList {
                                add(
                                    ErpRowAction(
                                        id = "print_qc_${qc.id}",
                                        label = "Print QC Test Certificate PDF",
                                        shortLabel = "Print PDF",
                                        icon = GvplIcons.PrintDoc,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.DEFAULT,
                                        iconOnlyInline = true,
                                        testTag = "print_qc_${qc.id}",
                                        onClick = {
                                            val html = PrintAndExportService.buildQcCertificateHtml(company, qc)
                                            PrintAndExportService.printHtmlDocument(context, "GVPL_${qc.reportNo}", html)
                                        }
                                    )
                                )
                                if (rbac.canModifyQuality && !qc.result.equals("PENDING", true)) {
                                    add(
                                        ErpRowAction(
                                            id = "reverse_qc_${qc.id}",
                                            label = "Reverse Stage (Reopen Pending)",
                                            shortLabel = "Reverse Stage",
                                            icon = GvplIcons.RefreshSync,
                                            group = RowActionGroup.REVERSE,
                                            tone = RowActionTone.WARNING,
                                            testTag = "reverse_qc_${qc.id}",
                                            onClick = { viewModel.reverseWorkflowRecord("qc_records", qc.id, qc.reportNo) }
                                        )
                                    )
                                }
                                if (rbac.canModifyQuality) {
                                    add(
                                        ErpRowAction(
                                            id = "edit_qc_${qc.id}",
                                            label = "Edit QC Report",
                                            shortLabel = "Edit",
                                            icon = GvplIcons.EditPen,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.PRIMARY,
                                            iconOnlyInline = true,
                                            testTag = "edit_qc_${qc.id}",
                                            onClick = { editingQc = qc }
                                        )
                                    )
                                }
                                if (rbac.canDeleteQuality) {
                                    add(
                                        ErpRowAction(
                                            id = "delete_qc_${qc.id}",
                                            label = "Delete QC Report",
                                            shortLabel = "Delete",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            tone = RowActionTone.DANGER,
                                            iconOnlyInline = true,
                                            testTag = "delete_qc_${qc.id}",
                                            onClick = { viewModel.deleteRecord("qc_records", qc.id, qc.reportNo) }
                                        )
                                    )
                                }
                            },
                            menuTag = "hydro_qc_actions_${qc.id}"
                        )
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
    var lifecycleDetails by remember(initial.id) { mutableStateOf(GvplQualityCatalog.parseDetails(initial.detailsJson)) }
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
            val matchedPrc = if (prcNo.isNotBlank()) {
                prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), ignoreCase = true) }
            } else null
            val alreadyAcceptedForCat = if (matchedPrc != null) {
                existingQcRecords
                    .filter {
                        it.id != initial.id &&
                            it.prcNo.equals(matchedPrc.prcNo, ignoreCase = true) &&
                            it.testCategory.equals(category, ignoreCase = true)
                    }
                    .sumOf { it.acceptedQty.coerceAtLeast(0.0) }
            } else 0.0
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
                editingId = initial.id,
                prcQty = matchedPrc?.qty,
                alreadyAcceptedQty = alreadyAcceptedForCat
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
                    photoProofDataUrl = photoProofDataUrl,
                    detailsJson = GvplQualityCatalog.serializeDetails(lifecycleDetails)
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
                    errorText = null
                    prcs.firstOrNull { it.prcNo.equals(chosen, ignoreCase = true) }?.let { matched ->
                        if (matched.productName.isNotBlank()) productName = matched.productName
                        if (matched.batchNo.isNotBlank()) batchNo = matched.batchNo
                        if (matched.heatNo.isNotBlank()) heatNo = matched.heatNo
                        if (matched.customerName.isNotBlank()) customerName = matched.customerName
                        if (initial.id.isBlank() && matched.qty > 0.0) {
                            val passedBefore = existingQcRecords
                                .filter {
                                    it.prcNo.equals(matched.prcNo, ignoreCase = true) &&
                                        it.testCategory.equals(category, ignoreCase = true)
                                }
                                .sumOf { it.acceptedQty.coerceAtLeast(0.0) }
                            val rem = QualityValidation.roundQty((matched.qty - passedBefore).coerceAtLeast(0.0))
                            val defQty = if (rem > 0.0) rem else QualityValidation.roundQty(matched.qty)
                            inspected = defQty.toString().removeSuffix(".0")
                            accepted = defQty.toString().removeSuffix(".0")
                            rejected = "0"
                        }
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
        val activeMatchedPrc = prcs.firstOrNull { prcNo.isNotBlank() && it.prcNo.equals(prcNo.trim(), ignoreCase = true) }
        if (activeMatchedPrc != null && activeMatchedPrc.qty > 0.0) {
            val passedForCat = existingQcRecords
                .filter {
                    it.id != initial.id &&
                        it.prcNo.equals(activeMatchedPrc.prcNo, ignoreCase = true) &&
                        it.testCategory.equals(category, ignoreCase = true)
                }
                .sumOf { it.acceptedQty.coerceAtLeast(0.0) }
            val remForCat = QualityValidation.roundQty((activeMatchedPrc.qty - passedForCat).coerceAtLeast(0.0))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "PRC ${activeMatchedPrc.prcNo} Qty: ${ErpFormatters.qty(activeMatchedPrc.qty)} | Passed (${category.replace('_', ' ')}): ${ErpFormatters.qty(passedForCat)} | Remaining: ${ErpFormatters.qty(remForCat)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspected, { inspected = it; errorText = null }, "Insp Qty", modifier = Modifier.weight(1f))
            ErpTextField(accepted, { accepted = it; errorText = null }, "Pass Qty", modifier = Modifier.weight(1f))
            ErpTextField(rejected, { rejected = it; errorText = null }, "Rej Qty", modifier = Modifier.weight(1f))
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
        HydroNdtLifecycleSection(
            details = lifecycleDetails,
            itemName = productName,
            onChange = { lifecycleDetails = it },
            onApplyPressures = { sh, st, air, hold ->
                shellBar = sh.toString()
                seatBar = st.toString()
                pneuBar = air.toString()
                holdSec = hold.toString()
            }
        )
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
