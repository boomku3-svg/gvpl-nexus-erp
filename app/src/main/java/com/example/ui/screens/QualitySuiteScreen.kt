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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinancialYearHelper
import com.example.data.GvplQualityCatalog
import com.example.data.IbrEngine
import com.example.data.IbrPrefillDraft
import com.example.data.IbrSubTab
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.QualitySection
import com.example.data.QualityValidation
import com.example.data.StoreTxnRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private data class RejReviewTarget(
    val sourceType: String,
    val sourceDocId: String,
    val refNo: String,
    val productName: String,
    val processName: String,
    val pendingQty: Double,
    val partyName: String = "",
    val existingQc: QcRecord? = null
)

@Composable
fun QualitySuiteScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val allQc by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val valveSerials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val capaRecords by viewModel.capaRecords.collectAsStateWithLifecycle()
    val qaComplianceRecords by viewModel.qaComplianceRecords.collectAsStateWithLifecycle()
    val salesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val agentDraftAction by viewModel.agentDraftAction.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()

    val canWrite = remember(session) { viewModel.canCurrentUserWrite("Quality & NDT") }
    val canModify = remember(session) { viewModel.canCurrentUserModify("Quality & NDT") }
    val canDelete = remember(session) { viewModel.canCurrentUserDelete("Quality & NDT") }
    val rbac = remember(session, canWrite, canModify, canDelete) {
        QualityValidation.buildRbacCapabilities(session.isAdmin, canWrite, canModify, canDelete)
    }
    val inspectorName = session.member?.displayName?.ifBlank { "QA Engineer" } ?: "QA Engineer"

    var activeSection by remember { mutableStateOf(QualitySection.INWARD_QC) }
    var searchQuery by remember { mutableStateOf("") }

    // Sub-tabs
    var inwardTab by remember { mutableStateOf("PENDING") } // PENDING | DONE | TP_QC
    var rejSource by remember { mutableStateOf("MANUFACTURING") } // MANUFACTURING | GRN | MANUAL
    var rejTab by remember { mutableStateOf("PENDING") } // PENDING | REVIEWED
    var sarIprTab by remember { mutableStateOf("RUNNING") } // RUNNING | FILLED
    var sarIprTypeFilter by remember { mutableStateOf("ALL") } // ALL | IPR | SAR
    var vendorTab by remember { mutableStateOf("PENDING") } // PENDING | COMPLETED
    var pdiTab by remember { mutableStateOf("PENDING") } // PENDING | DONE
    var finalTab by remember { mutableStateOf("INWARD") } // INWARD | INPROGRESS | COMPLETED
    var gaugeTab by remember { mutableStateOf("IN_STOCK") }
    var challanTab by remember { mutableStateOf("PENDING") } // PENDING | COMPLETED

    // Dialog states
    var inspectingGrn by remember { mutableStateOf<StoreTxnRecord?>(null) }
    var showAddTpQc by remember { mutableStateOf(false) }
    var editingTpQc by remember { mutableStateOf<QcRecord?>(null) }
    var reviewingRej by remember { mutableStateOf<RejReviewTarget?>(null) }
    var sarIprDraft by remember { mutableStateOf<Pair<String, PrcRecord>?>(null) }
    var editingSarIpr by remember { mutableStateOf<QcRecord?>(null) }
    var inspectingVendorChallan by remember { mutableStateOf<OutsourceChallanRecord?>(null) }
    var editingVendorQc by remember { mutableStateOf<QcRecord?>(null) }
    var inspectingPdiPrc by remember { mutableStateOf<PrcRecord?>(null) }
    var editingPdiQc by remember { mutableStateOf<QcRecord?>(null) }
    var addingFinalLot by remember { mutableStateOf<Pair<PrcRecord, Double>?>(null) }
    var completingFinalLot by remember { mutableStateOf<QcRecord?>(null) }
    var showGaugeForm by remember { mutableStateOf(false) }
    var editingGauge by remember { mutableStateOf<QcRecord?>(null) }
    var dispatchingGauge by remember { mutableStateOf<QcRecord?>(null) }
    var completingChallan by remember { mutableStateOf<QcRecord?>(null) }

    LaunchedEffect(agentDraftAction) {
        if (agentDraftAction?.type.equals("OPEN_QC", ignoreCase = true)) {
            activeSection = QualitySection.HYDRO_NDT
        }
    }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection?.uppercase() ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        QualitySection.entries.firstOrNull { it.key.equals(sub, ignoreCase = true) }?.let {
            activeSection = it
        }
    }

    LaunchedEffect(activeSection, inwardTab, rejSource, rejTab, pdiTab, finalTab, searchQuery) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.QUALITY_NDT,
            subTab = activeSection.name,
            searchQuery = searchQuery
        )
    }

    val machines = remember(configMasters) { configMasters.filter { it.masterType == "MACHINE" } }
    val gaugeMasters = remember(configMasters) { configMasters.filter { it.masterType == "GAUGE" } }

    // Cross-module live derived datasets
    val grns = remember(storeTxns) { storeTxns.filter { it.txnType == "GRN" } }
    val inwardQcByGrnNo = remember(qcRecords) {
        qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "INWARD_QC" && it.refDocNo.isNotBlank() }
            .associateBy { it.refDocNo.trim().lowercase() }
    }
    val inwardDoneDocNos = inwardQcByGrnNo.keys
    val pendingInwardGrns = remember(grns, inwardDoneDocNos) {
        grns.filter { g ->
            val st = g.status.uppercase()
            st != "VERIFIED" && st != "COMPLETED" && st != "QC_DONE" && st != "INSPECTED" &&
                g.docNo.trim().lowercase() !in inwardDoneDocNos
        }
    }
    val doneInwardGrns = remember(grns, inwardDoneDocNos) {
        grns.filter { g ->
            val st = g.status.uppercase()
            st == "VERIFIED" || st == "COMPLETED" || st == "QC_DONE" || st == "INSPECTED" ||
                g.docNo.trim().lowercase() in inwardDoneDocNos
        }
    }
    val tpQcRecords = remember(qcRecords) { qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "TP_QC" } }

    val reviewedRejs = remember(qcRecords) { qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" } }
    val allReviewedRejs = remember(allQc) { allQc.filter { GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" } }
    val mfgPendingRejs = remember(processLogs, allReviewedRejs) {
        processLogs.filter { it.rejectedQty > 0.0 }.mapNotNull { log ->
            val reviewed = QualityValidation.computeReviewedQtyForSource(
                sourceDocId = log.id,
                sourceType = "MANUFACTURING",
                refDocNo = log.prcNo,
                reviewedRecords = allReviewedRejs
            )
            val pend = QualityValidation.roundQty((log.rejectedQty - reviewed).coerceAtLeast(0.0))
            if (pend > 0.0) Pair(log, pend) else null
        }
    }
    val grnPendingRejs = remember(grns, allReviewedRejs) {
        grns.filter { it.rejectedQty > 0.0 }.mapNotNull { g ->
            val reviewed = QualityValidation.computeReviewedQtyForSource(
                sourceDocId = g.id,
                sourceType = "GRN",
                refDocNo = g.docNo,
                reviewedRecords = allReviewedRejs
            )
            val pend = QualityValidation.roundQty((g.rejectedQty - reviewed).coerceAtLeast(0.0))
            if (pend > 0.0) Pair(g, pend) else null
        }
    }
    val manualPendingRejs = remember(storeTxns, allReviewedRejs) {
        storeTxns.filter { it.txnType == "MANUAL_REJECTION" && it.qty > 0.0 }.mapNotNull { m ->
            val reviewed = QualityValidation.computeReviewedQtyForSource(
                sourceDocId = m.id,
                sourceType = "MANUAL",
                refDocNo = m.docNo,
                reviewedRecords = allReviewedRejs
            )
            val pend = QualityValidation.roundQty((m.qty - reviewed).coerceAtLeast(0.0))
            if (pend > 0.0) Pair(m, pend) else null
        }
    }

    val runningPrcs = remember(prcs) {
        prcs.filter { !it.status.equals("COMPLETED", true) && !it.status.equals("SHORT_CLOSED", true) }
    }
    val sarIprReports = remember(qcRecords) {
        qcRecords.filter { val m = GvplQualityCatalog.effectiveModule(it); m == "SAR" || m == "IPR" }
    }

    val vendorQcReports = remember(qcRecords) { qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "VENDOR_INSPECTION" } }
    val allVendorQcReports = remember(allQc) { allQc.filter { GvplQualityCatalog.effectiveModule(it) == "VENDOR_INSPECTION" } }
    val pendingVendorChallans = remember(outsourceChallans, allVendorQcReports) {
        val doneNos = allVendorQcReports.map { it.refDocNo.trim().lowercase() }.toSet()
        outsourceChallans.filter { it.challanNo.trim().lowercase() !in doneNos }
    }

    val pdiReports = remember(qcRecords) { qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "PDI" } }
    val allPdiReports = remember(allQc) { allQc.filter { GvplQualityCatalog.effectiveModule(it) == "PDI" } }
    val pdiEligiblePrcs = remember(allPrcs) { allPrcs.filter { !it.status.equals("SHORT_CLOSED", true) } }
    val pendingPdiPrcs = remember(pdiEligiblePrcs, allPdiReports) {
        val donePrcNos = allPdiReports
            .mapNotNull { it.prcNo.ifBlank { it.refDocNo }.trim().lowercase().takeIf { ref -> ref.isNotBlank() } }
            .toSet()
        pdiEligiblePrcs.filter { it.prcNo.trim().lowercase() !in donePrcNos }
    }

    val finalLots = remember(qcRecords) {
        qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "FINAL_INSPECTION" || (it.qcModule == "FINAL_INSPECTION") }
    }
    val allFinalLots = remember(allQc) {
        allQc.filter { GvplQualityCatalog.effectiveModule(it) == "FINAL_INSPECTION" || (it.qcModule == "FINAL_INSPECTION") }
    }
    val finalInwardRows = remember(allPrcs, allFinalLots) {
        allPrcs.filter { p ->
            !p.status.equals("COMPLETED", true) && !p.status.equals("SHORT_CLOSED", true)
        }.mapNotNull { p ->
            val inProg = allFinalLots
                .filter { it.prcNo.equals(p.prcNo, true) && it.subStatus.equals("INPROGRESS", true) }
                .sumOf { (it.inspectedQty - it.acceptedQty - it.rejectedQty).coerceAtLeast(0.0) }
            val baseMoved = when {
                p.pendingQcQty > 0.0 -> p.pendingQcQty
                p.currentStage.equals("Final Inspection", true) ->
                    (p.qty - p.completedQty - p.rejectedQty).coerceAtLeast(0.0)
                else -> 0.0
            }
            val moved = maxOf(baseMoved, inProg)
            val pend = (moved - inProg).coerceAtLeast(0.0)
            if (pend > 0.0 || moved > 0.0) Triple(p, moved, pend) else null
        }
    }

    val gaugeStockRecords = remember(allQc) { allQc.filter { GvplQualityCatalog.effectiveModule(it) == "GAUGE_STOCK" } }
    val qcChallans = remember(allQc) { allQc.filter { GvplQualityCatalog.effectiveModule(it) == "QC_CHALLAN" } }
    val finalQcGaugeGate = remember(allQc, qaComplianceRecords) {
        QualityValidation.evaluateFinalQcGaugeGate(allQc, qaComplianceRecords)
    }

    Column(modifier = Modifier.fillMaxSize().background(t.pageBackground)) {
        // 9-Module Quality Navigation Strip
        Surface(color = t.cardSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                FilterChipStrip(
                    options = QualitySection.entries.map { sec ->
                        val count = when (sec) {
                            QualitySection.INWARD_QC -> pendingInwardGrns.size
                            QualitySection.REJECTION_REVIEW -> mfgPendingRejs.size + grnPendingRejs.size + manualPendingRejs.size
                            QualitySection.SAR_IPR -> runningPrcs.size
                            QualitySection.VENDOR_INSPECTION -> pendingVendorChallans.size
                            QualitySection.PDI -> pendingPdiPrcs.size
                            QualitySection.FINAL_INSPECTION -> finalInwardRows.count { it.third > 0.0 }
                            QualitySection.GAUGES_STOCK -> gaugeStockRecords.size
                            QualitySection.QC_CHALLAN -> qcChallans.count { it.subStatus != "COMPLETED" }
                            QualitySection.HYDRO_NDT -> qcRecords.count { GvplQualityCatalog.effectiveModule(it) == "HYDRO_NDT" }
                            QualitySection.SERIALS_MTC -> valveSerials.size
                            QualitySection.CAPA_8D -> capaRecords.count { it.status != "CLOSED" }
                            QualitySection.CALIBRATION -> qaComplianceRecords.count { it.recordType == "CALIBRATION" }
                            QualitySection.TPI_INSPECTION -> qaComplianceRecords.count { it.recordType == "TPI_INSPECTION" }
                            QualitySection.DOC_VAULT -> qaComplianceRecords.count { it.recordType == "DOC_VAULT" }
                            QualitySection.IBR -> ibrMtcs.size
                        }
                        sec.key to "${sec.shortLabel} ($count)"
                    },
                    selectedKey = activeSection.key,
                    onSelect = { key ->
                        QualitySection.entries.firstOrNull { it.key == key }?.let { activeSection = it }
                        searchQuery = ""
                    },
                    testTagPrefix = "quality_sec"
                )
            }
        }

        if (activeSection == QualitySection.IBR) {
            IbrSuiteScreen(viewModel)
        } else if (activeSection == QualitySection.HYDRO_NDT) {
            HydroNdtSubScreen(viewModel)
        } else if (activeSection == QualitySection.SERIALS_MTC) {
            ValveSerialMtcSection(viewModel)
        } else if (activeSection == QualitySection.CAPA_8D) {
            Capa8DSectionScreen(viewModel)
        } else if (activeSection in listOf(QualitySection.CALIBRATION, QualitySection.TPI_INSPECTION, QualitySection.DOC_VAULT)) {
            QualityCompliancePhase4Section(
                viewModel = viewModel,
                mode = activeSection.key,
                records = qaComplianceRecords,
                prcs = prcs,
                salesDocs = salesDocs,
                parties = parties,
                valveSerials = valveSerials,
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                canWrite = rbac.canWriteQuality,
                canModify = rbac.canModifyQuality,
                canDelete = rbac.canDeleteQuality,
                onSaveRecord = viewModel::saveQaComplianceRecord,
                onDeleteRecord = viewModel::deleteQaComplianceRecord
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (activeSection) {
                    QualitySection.INWARD_QC -> {
                        item {
                            FilterChipStrip(
                                options = listOf(
                                    "PENDING" to "Pending Inward (${pendingInwardGrns.size})",
                                    "DONE" to "Inward Done (${doneInwardGrns.size})",
                                    "TP_QC" to "Pending T.P. QC (${tpQcRecords.size})"
                                ),
                                selectedKey = inwardTab,
                                onSelect = { inwardTab = it },
                                testTagPrefix = "inward_qc_tab"
                            )
                        }
                        item {
                            SectionToolbar(
                                title = "Inward QC",
                                subtitle = "Connected live to Store Gate Inward (GRN) & Purchase Orders",
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                        addButtonLabel = if (rbac.canWriteQuality && inwardTab == "TP_QC") "Add T.P. QC" else null,
                                        onAddClick = if (rbac.canWriteQuality && inwardTab == "TP_QC") ({ editingTpQc = null; showAddTpQc = true }) else null,
                                        testTagPrefix = "inward_qc"
                                    )
                                }
                                if (inwardTab == "TP_QC") {
                                    val list = tpQcRecords.filter {
                                        searchQuery.isBlank() || it.reportNo.contains(searchQuery, true) || it.productName.contains(searchQuery, true) || it.partyName.contains(searchQuery, true)
                                    }
                                    if (list.isEmpty()) {
                                        item { EmptyStateCard("No Pending T.P. QC records", "Create a third-party inspection challan for external lab testing (PMI, RT, UT, IBR witness).", if (rbac.canWriteQuality) "Add T.P. QC" else null, if (rbac.canWriteQuality) ({ editingTpQc = null; showAddTpQc = true }) else null) }
                                    } else {
                                        items(list, key = { it.id }) { rec ->
                                            val d = GvplQualityCatalog.parseDetails(rec.detailsJson)
                                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                            Text(rec.reportNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                            StatusBadge(rec.subStatus.ifBlank { "PENDING" })
                                                        }
                                                        Text(rec.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                        Text("Agency: ${rec.partyName} | Test: ${d.testType.ifBlank { rec.testMethod }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                                    }
                                                    AdaptiveRowActions(
                                                        menuTag = "tp_qc_actions_${rec.reportNo}",
                                                        actions = buildList {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "print_${rec.id}",
                                                                    label = "Print T.P. QC",
                                                                    icon = GvplIcons.PrintDoc,
                                                                    iconOnlyInline = true,
                                                                    onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_${rec.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, rec)) }
                                                                )
                                                            )
                                                            if (rbac.canModifyQuality) {
                                                                if (rec.subStatus != "COMPLETED") {
                                                                    add(
                                                                        ErpRowAction(
                                                                            id = "pass_${rec.id}",
                                                                            label = "Mark Pass",
                                                                            shortLabel = "Pass",
                                                                            tone = RowActionTone.SUCCESS,
                                                                            onClick = { viewModel.saveQcRecord(rec.copy(subStatus = "COMPLETED", result = "PASS", acceptedQty = rec.samplingQty, rejectedQty = 0.0)) }
                                                                        )
                                                                    )
                                                                }
                                                                add(
                                                                    ErpRowAction(
                                                                        id = "edit_${rec.id}",
                                                                        label = "Edit T.P. QC",
                                                                        icon = GvplIcons.EditPen,
                                                                        tone = RowActionTone.PRIMARY,
                                                                        iconOnlyInline = true,
                                                                        onClick = { editingTpQc = rec; showAddTpQc = true }
                                                                    )
                                                                )
                                                                if (rec.subStatus == "COMPLETED" || rec.result != "PENDING") {
                                                                    add(
                                                                        ErpRowAction(
                                                                            id = "reverse_${rec.id}",
                                                                            label = "Reverse Stage",
                                                                            icon = GvplIcons.RotateBack,
                                                                            group = RowActionGroup.REVERSE,
                                                                            iconOnlyInline = true,
                                                                            onClick = { viewModel.reverseWorkflowRecord("qc_records", rec.id, rec.reportNo) }
                                                                        )
                                                                    )
                                                                }
                                                            }
                                                            if (rbac.canDeleteQuality) {
                                                                add(
                                                                    ErpRowAction(
                                                                        id = "delete_${rec.id}",
                                                                        label = "Delete T.P. QC",
                                                                        icon = GvplIcons.TrashDelete,
                                                                        group = RowActionGroup.DELETE,
                                                                        iconOnlyInline = true,
                                                                        onClick = { viewModel.deleteRecord("qc_records", rec.id, rec.reportNo) }
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                                KeyValueLine("Sample Qty / Batch", "${ErpFormatters.qty(rec.samplingQty)} | Batch: ${rec.batchNo.ifBlank { "-" }}")
                                            }
                                        }
                                    }
                                } else {
                                    val pool = if (inwardTab == "PENDING") pendingInwardGrns else doneInwardGrns
                                    val filtered = pool.filter {
                                        searchQuery.isBlank() || it.docNo.contains(searchQuery, true) || it.itemName.contains(searchQuery, true) || it.partyName.contains(searchQuery, true) || it.poNo.contains(searchQuery, true)
                                    }
                                    if (filtered.isEmpty()) {
                                        item { EmptyStateCard("No ${if (inwardTab == "PENDING") "Pending Inward" else "Inward Done"} GRNs", "Incoming GRNs logged in Store -> Gate Inward appear here automatically for Quality check.") }
                                    } else {
                                        items(filtered, key = { it.id }) { grn ->
                                            val linkedIqc = inwardQcByGrnNo[grn.docNo.trim().lowercase()]
                                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                            Text(grn.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                            StatusBadge(grn.grnType.ifBlank { "Purchase" }, BadgeTone.INFO)
                                                            StatusBadge(if (inwardTab == "PENDING") "PENDING" else (linkedIqc?.reportNo ?: "DONE"))
                                                        }
                                                        Spacer(Modifier.height(3.dp))
                                                        Text(grn.itemName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                        Text("${grn.partyName} • Date: ${grn.txnDate} • Loc: ${grn.rack.ifBlank { grn.location }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                                    }
                                                    AdaptiveRowActions(
                                                        menuTag = "inward_qc_actions_${grn.docNo}",
                                                        actions = buildList {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "print_${grn.id}",
                                                                    label = if (linkedIqc != null && inwardTab == "DONE") "Print IIR Certificate" else "Print Gate Receipt Note",
                                                                    icon = GvplIcons.PrintDoc,
                                                                    iconOnlyInline = true,
                                                                    onClick = {
                                                                        if (linkedIqc != null && inwardTab == "DONE") {
                                                                            PrintAndExportService.printHtmlDocument(context, "GVPL_${linkedIqc.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, linkedIqc))
                                                                        } else {
                                                                            val party = parties.firstOrNull { it.companyName.equals(grn.partyName, true) }
                                                                            PrintAndExportService.printHtmlDocument(context, "GVPL_${grn.docNo}", PrintAndExportService.buildOfficialGrnHtml(company, grn, party))
                                                                        }
                                                                    }
                                                                )
                                                            )
                                                            if (viewModel.canCurrentUserAccessIbrWrite() && IbrEngine.isStoreOrQcIbr(grn.itemName, grn.remark, itemsList, grn.poNo)) {
                                                                add(
                                                                    ErpRowAction(
                                                                        id = "ibr_${grn.id}",
                                                                        label = "Log IBR",
                                                                        tone = RowActionTone.INFO,
                                                                        onClick = {
                                                                            val qtyVal = grn.acceptedQty.takeIf { it > 0.0 } ?: grn.qty
                                                                            viewModel.navigateToIbr(
                                                                                IbrPrefillDraft(
                                                                                    subTab = IbrSubTab.INTAKE,
                                                                                    sourceModule = "INWARD_QC",
                                                                                    heatNo = grn.heatBatchNo,
                                                                                    invoiceNo = grn.challanInvNo.ifBlank { grn.docNo },
                                                                                    qty = IbrEngine.fmtQty(qtyVal),
                                                                                    description = grn.itemName
                                                                                )
                                                                            )
                                                                        }
                                                                    )
                                                                )
                                                            }
                                                            if (rbac.canWriteQuality && inwardTab == "PENDING") {
                                                                add(
                                                                    ErpRowAction(
                                                                        id = "inspect_${grn.id}",
                                                                        label = "Inspect",
                                                                        tone = RowActionTone.PRIMARY,
                                                                        onClick = { inspectingGrn = grn }
                                                                    )
                                                                )
                                                            } else if (inwardTab == "DONE") {
                                                                if (rbac.canOverrideCompletedQc) {
                                                                    add(
                                                                        ErpRowAction(
                                                                            id = "override_${grn.id}",
                                                                            label = "Override",
                                                                            tone = RowActionTone.WARNING,
                                                                            onClick = { inspectingGrn = grn }
                                                                        )
                                                                    )
                                                                }
                                                                if (rbac.canModifyQuality) {
                                                                    add(
                                                                        ErpRowAction(
                                                                            id = "reverse_${grn.id}",
                                                                            label = "Reverse Stage",
                                                                            icon = GvplIcons.RotateBack,
                                                                            group = RowActionGroup.REVERSE,
                                                                            iconOnlyInline = true,
                                                                            onClick = {
                                                                                if (linkedIqc != null) {
                                                                                    viewModel.reverseWorkflowRecord("qc_records", linkedIqc.id, linkedIqc.reportNo)
                                                                                } else {
                                                                                    viewModel.reverseWorkflowRecord("store_transactions", grn.id, grn.docNo)
                                                                                }
                                                                            }
                                                                        )
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            MetricPill("Receive", "${ErpFormatters.qty(grn.qty)} ${grn.uom}", t.textPrimary, Modifier.weight(1f))
                                            MetricPill("Ok Qty", ErpFormatters.qty(grn.acceptedQty), t.successInk, Modifier.weight(1f))
                                            MetricPill("Reject", ErpFormatters.qty(grn.rejectedQty), if (grn.rejectedQty > 0) t.dangerInk else t.textMeta, Modifier.weight(1f))
                                        }
                                        KeyValueLine("PO / Batch / Rate", "${grn.poNo.ifBlank { "-" }} | ${grn.heatBatchNo.ifBlank { "-" }} | Rs ${ErpFormatters.qty(grn.price)}")
                                    }
                                }
                            }
                        }
                    }

                    QualitySection.REJECTION_REVIEW -> {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(
                                    Triple("MANUFACTURING", "Manufacturing", mfgPendingRejs.size),
                                    Triple("GRN", "GRN", grnPendingRejs.size),
                                    Triple("MANUAL", "Manual", manualPendingRejs.size)
                                ).forEach { (key, title, cnt) ->
                                    val selected = rejSource == key
                                    Surface(
                                        onClick = { rejSource = key },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) t.accentContainer else t.cardSurface,
                                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                            Text("$cnt", style = MaterialTheme.typography.titleMedium, color = if (selected) t.accentPrimary else t.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            FilterChipStrip(
                                options = listOf("PENDING" to "Pending Review", "REVIEWED" to "Reviewed"),
                                selectedKey = rejTab,
                                onSelect = { rejTab = it },
                                testTagPrefix = "rej_tab"
                            )
                        }
                        item {
                            SectionToolbar(
                                title = "Rejection Review — $rejSource",
                                subtitle = "Disposition pending rejections into Rework, Scrap, Deviation, or Vendor Return",
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                addButtonLabel = if (canWrite && rejSource == "MANUAL") "Add Manual Review" else null,
                                onAddClick = if (canWrite && rejSource == "MANUAL") ({ reviewingRej = RejReviewTarget("MANUAL", "", "", "", "", 1.0) }) else null,
                                testTagPrefix = "rej_review"
                            )
                        }
                        if (rejTab == "PENDING" && rejSource == "MANUFACTURING") {
                            if (mfgPendingRejs.isEmpty()) {
                                item { EmptyStateCard("No pending Manufacturing rejections", "Any rejected qty logged in Production Process Logs appears here automatically.") }
                            } else {
                                items(mfgPendingRejs, key = { it.first.id }) { (log, pendQty) ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(log.prcNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(log.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Process: ${log.stageName} | Operator: ${log.operatorName} | Date: ${log.logDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (canWrite) {
                                                Button(
                                                    onClick = { reviewingRej = RejReviewTarget("MANUFACTURING", log.id, log.prcNo, log.productName, log.stageName, pendQty) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rej_review_mfg_${log.id}")
                                                ) {
                                                    Text("Review")
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            MetricPill("Rej Qty", ErpFormatters.qty(log.rejectedQty), t.dangerInk, Modifier.weight(1f))
                                            MetricPill("Pending", ErpFormatters.qty(pendQty), t.warningInk, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else if (rejTab == "PENDING" && rejSource == "GRN") {
                            if (grnPendingRejs.isEmpty()) {
                                item { EmptyStateCard("No pending GRN rejections", "Rejected quantities from Inward QC appear here automatically for disposition.") }
                            } else {
                                items(grnPendingRejs, key = { it.first.id }) { (g, pendQty) ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(g.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(g.itemName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Party: ${g.partyName} | Date: ${g.txnDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (canWrite) {
                                                Button(
                                                    onClick = { reviewingRej = RejReviewTarget("GRN", g.id, g.docNo, g.itemName, "Inward QC", pendQty, g.partyName) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rej_review_grn_${g.id}")
                                                ) {
                                                    Text("Review")
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            MetricPill("GRN Reject", ErpFormatters.qty(g.rejectedQty), t.dangerInk, Modifier.weight(1f))
                                            MetricPill("Pending", ErpFormatters.qty(pendQty), t.warningInk, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else if (rejTab == "PENDING" && rejSource == "MANUAL") {
                            if (manualPendingRejs.isEmpty()) {
                                item { EmptyStateCard("No pending Manual rejections", "Manual rejections logged from Store or Add Manual Review appear here.") }
                            } else {
                                items(manualPendingRejs, key = { it.first.id }) { (m, pendQty) ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(m.docNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(m.itemName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Store: ${m.location.ifBlank { m.partyName.ifBlank { "Manual" } }} | Date: ${m.txnDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (canWrite) {
                                                Button(
                                                    onClick = { reviewingRej = RejReviewTarget("MANUAL", m.id, m.docNo, m.itemName, "Manual Rejection", pendQty, m.partyName) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rej_review_manual_${m.id}")
                                                ) {
                                                    Text("Review")
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            MetricPill("Manual Rej", ErpFormatters.qty(m.qty), t.dangerInk, Modifier.weight(1f))
                                            MetricPill("Pending", ErpFormatters.qty(pendQty), t.warningInk, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            val list = reviewedRejs.filter {
                                val det = GvplQualityCatalog.parseDetails(it.detailsJson)
                                det.sourceType == rejSource && (searchQuery.isBlank() || it.productName.contains(searchQuery, true) || it.refDocNo.contains(searchQuery, true) || it.decision.contains(searchQuery, true))
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No reviewed rejections in $rejSource", if (rejSource == "MANUAL") "Use Add Manual Review to record a manual rejection disposition." else "Completed rejection reviews will appear here.") }
                            } else {
                                items(list, key = { it.id }) { r ->
                                    val det = GvplQualityCatalog.parseDetails(r.detailsJson)
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(r.refDocNo.ifBlank { r.reportNo }, style = MonoCodeStyle, color = t.accentPrimary)
                                                    StatusBadge(r.decision.ifBlank { r.result }, if (r.result == "PASS") BadgeTone.SUCCESS else BadgeTone.DANGER)
                                                    if (r.consequenceApplied) {
                                                        StatusBadge("LOCKED", BadgeTone.NEUTRAL)
                                                    } else {
                                                        StatusBadge("PARTIAL PENDING", BadgeTone.WARNING)
                                                    }
                                                }
                                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Date: ${r.inspectionDate} | Belongs To: ${det.rejBelongsTo} | Qty: ${ErpFormatters.qty(r.inspectedQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            val currentUid = session.member?.uid.orEmpty()
                                            val canRetryOwn = canWrite && currentUid.isNotBlank() && r.createdBy == currentUid
                                            AdaptiveRowActions(
                                                menuTag = "rej_actions_${r.id}",
                                                actions = buildList {
                                                    if ((canModify || canRetryOwn) && !r.consequenceApplied) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "retry_${r.id}",
                                                                label = "Retry Action",
                                                                tone = RowActionTone.WARNING,
                                                                onClick = { viewModel.retryRejectionReviewConsequence(r) }
                                                            )
                                                        )
                                                    }
                                                    if (rbac.canOverrideCompletedQc) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "override_${r.id}",
                                                                label = "Admin Override Review",
                                                                shortLabel = "Edit",
                                                                icon = GvplIcons.EditPen,
                                                                tone = RowActionTone.WARNING,
                                                                iconOnlyInline = true,
                                                                onClick = {
                                                                    val origQty = if (det.sourceDocId.isNotBlank()) {
                                                                        when (det.sourceType.uppercase()) {
                                                                            "MANUFACTURING" -> processLogs.firstOrNull { it.id == det.sourceDocId }?.rejectedQty ?: 0.0
                                                                            "GRN" -> storeTxns.firstOrNull { it.id == det.sourceDocId }?.rejectedQty ?: 0.0
                                                                            "MANUAL" -> storeTxns.firstOrNull { it.id == det.sourceDocId }?.qty ?: 0.0
                                                                            else -> 0.0
                                                                        }
                                                                    } else 0.0
                                                                    val otherReviewed = if (origQty > 0.0) {
                                                                        QualityValidation.computeReviewedQtyForSource(
                                                                            sourceDocId = det.sourceDocId,
                                                                            sourceType = det.sourceType,
                                                                            refDocNo = r.refDocNo,
                                                                            reviewedRecords = allQc,
                                                                            excludeReviewId = r.id
                                                                        )
                                                                    } else 0.0
                                                                    val maxPend = if (origQty > 0.0) (origQty - otherReviewed).coerceAtLeast(r.inspectedQty) else 0.0
                                                                    reviewingRej = RejReviewTarget(
                                                                        sourceType = det.sourceType.ifBlank { r.testMethod.ifBlank { "MANUAL" } },
                                                                        sourceDocId = det.sourceDocId,
                                                                        refNo = r.refDocNo.ifBlank { r.reportNo },
                                                                        productName = r.productName,
                                                                        processName = r.processName,
                                                                        pendingQty = maxPend,
                                                                        partyName = r.partyName,
                                                                        existingQc = r
                                                                    )
                                                                }
                                                            )
                                                        )
                                                    }
                                                    if (canModify) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "reverse_${r.id}",
                                                                label = "Reverse Stage",
                                                                icon = GvplIcons.RotateBack,
                                                                group = RowActionGroup.REVERSE,
                                                                iconOnlyInline = true,
                                                                onClick = { viewModel.reverseWorkflowRecord("qc_records", r.id, r.reportNo) }
                                                            )
                                                        )
                                                    }
                                                    if (canDelete) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "delete_${r.id}",
                                                                label = "Delete",
                                                                icon = GvplIcons.TrashDelete,
                                                                group = RowActionGroup.DELETE,
                                                                iconOnlyInline = true,
                                                                onClick = { viewModel.deleteRecord("qc_records", r.id, r.reportNo) }
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                        if (r.remarks.isNotBlank()) KeyValueLine("Note", r.remarks)
                                    }
                                }
                            }
                        }
                    }

                    QualitySection.SAR_IPR -> {
                        item {
                            FilterChipStrip(
                                options = listOf("RUNNING" to "Running Jobs (${runningPrcs.size})", "FILLED" to "Filled Reports (${sarIprReports.size})"),
                                selectedKey = sarIprTab,
                                onSelect = { sarIprTab = it },
                                testTagPrefix = "sar_ipr_tab"
                            )
                        }
                        if (sarIprTab == "FILLED") {
                            item {
                                FilterChipStrip(
                                    options = listOf("ALL" to "All Types", "IPR" to "Line Inspection (IPR)", "SAR" to "First Piece (SAR)"),
                                    selectedKey = sarIprTypeFilter,
                                    onSelect = { sarIprTypeFilter = it },
                                    testTagPrefix = "sar_ipr_type"
                                )
                            }
                        }
                        item {
                            SectionToolbar(
                                title = "SAR / IPR Inspection",
                                subtitle = "Connected live to Production SOP Desk Running Jobs",
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                testTagPrefix = "sar_ipr"
                            )
                        }
                        if (sarIprTab == "RUNNING") {
                            val filtered = runningPrcs.filter {
                                searchQuery.isBlank() || it.prcNo.contains(searchQuery, true) || it.productName.contains(searchQuery, true) || it.currentStage.contains(searchQuery, true)
                            }
                            if (filtered.isEmpty()) {
                                item { EmptyStateCard("No Running Jobs", "Active PRCs from Production -> SOP Desk appear here for SAR and IPR dimensional inspection.") }
                            } else {
                                items(filtered, key = { it.id }) { prc ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Text("${prc.prcNo} • ${prc.currentStage}", style = MonoCodeStyle, color = t.accentPrimary)
                                        Text(prc.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                        Text("PRC Date: ${prc.prcDate} | Batch: ${prc.batchNo.ifBlank { "-" }} | Qty: ${ErpFormatters.qty(prc.qty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                        if (canWrite) {
                                            Spacer(Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { sarIprDraft = "IPR" to prc }, modifier = Modifier.weight(1f)) { Text("Line Inspection (IPR)") }
                                                OutlinedButton(onClick = { sarIprDraft = "SAR" to prc }, modifier = Modifier.weight(1f)) { Text("First Piece (SAR)") }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val filtered = sarIprReports.filter {
                                (sarIprTypeFilter == "ALL" || GvplQualityCatalog.effectiveModule(it) == sarIprTypeFilter) &&
                                    (searchQuery.isBlank() || it.prcNo.contains(searchQuery, true) || it.productName.contains(searchQuery, true) || it.operatorName.contains(searchQuery, true))
                            }
                            if (filtered.isEmpty()) {
                                item { EmptyStateCard("No Filled SAR/IPR Reports", "Log a Line Inspection (IPR) or First Piece Inspection (SAR) from Running Jobs.") }
                            } else {
                                items(filtered, key = { it.id }) { r ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(r.reportNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                    StatusBadge(GvplQualityCatalog.effectiveModule(r), BadgeTone.INFO)
                                                    StatusBadge(r.result)
                                                }
                                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("PRC: ${r.prcNo} | ${r.inspectionDate} ${r.inspectionTime} | Op: ${r.operatorName.ifBlank { "-" }} | M/C: ${r.machineName.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            AdaptiveRowActions(
                                                menuTag = "sar_ipr_actions_${r.reportNo}",
                                                actions = buildList {
                                                    add(
                                                        ErpRowAction(
                                                            id = "print_${r.id}",
                                                            label = "Print Report",
                                                            icon = GvplIcons.PrintDoc,
                                                            iconOnlyInline = true,
                                                            onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_${r.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, r)) }
                                                        )
                                                    )
                                                    if (rbac.canModifyQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "edit_${r.id}",
                                                                label = "Edit SAR/IPR",
                                                                icon = GvplIcons.EditPen,
                                                                tone = RowActionTone.PRIMARY,
                                                                iconOnlyInline = true,
                                                                onClick = { editingSarIpr = r }
                                                            )
                                                        )
                                                        if (r.result != "PENDING" || r.subStatus == "COMPLETED") {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "reverse_${r.id}",
                                                                    label = "Reverse Stage",
                                                                    icon = GvplIcons.RotateBack,
                                                                    group = RowActionGroup.REVERSE,
                                                                    iconOnlyInline = true,
                                                                    onClick = { viewModel.reverseWorkflowRecord("qc_records", r.id, r.reportNo) }
                                                                )
                                                            )
                                                        }
                                                    }
                                                    if (rbac.canDeleteQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "delete_${r.id}",
                                                                label = "Delete",
                                                                icon = GvplIcons.TrashDelete,
                                                                group = RowActionGroup.DELETE,
                                                                iconOnlyInline = true,
                                                                onClick = { viewModel.deleteRecord("qc_records", r.id, r.reportNo) }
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
                    }

                    QualitySection.VENDOR_INSPECTION -> {
                        item {
                            FilterChipStrip(
                                options = listOf("PENDING" to "Pending (${pendingVendorChallans.size})", "COMPLETED" to "Completed (${vendorQcReports.size})"),
                                selectedKey = vendorTab,
                                onSelect = { vendorTab = it },
                                testTagPrefix = "vendor_qc_tab"
                            )
                        }
                        item {
                            SectionToolbar("Vendor Inspection", "Connected live to Production Outsource Jobwork Challans", searchQuery, { searchQuery = it }, testTagPrefix = "vendor_qc")
                        }
                        if (vendorTab == "PENDING") {
                            val list = pendingVendorChallans.filter {
                                searchQuery.isBlank() || it.challanNo.contains(searchQuery, true) || it.vendorName.contains(searchQuery, true) || it.productName.contains(searchQuery, true)
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No Pending Vendor Inspections", "Outsource jobwork challans from Production appear here for incoming vendor QC.") }
                            } else {
                                items(list, key = { it.id }) { ch ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${ch.prcNo} • ${ch.challanNo}", style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(ch.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Vendor: ${ch.vendorName} | Process: ${ch.processName} | Qty: ${ErpFormatters.qty(if (ch.okQty > 0) ch.okQty else ch.challanQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (rbac.canWriteQuality) {
                                                Button(
                                                    onClick = { inspectingVendorChallan = ch },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text("Inspect") }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val list = vendorQcReports.filter {
                                searchQuery.isBlank() || it.refDocNo.contains(searchQuery, true) || it.partyName.contains(searchQuery, true) || it.productName.contains(searchQuery, true)
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No Completed Vendor Inspections", "Inspected vendor jobwork lots will appear here.") }
                            } else {
                                items(list, key = { it.id }) { r ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${r.reportNo} (${r.refDocNo})", style = MonoCodeStyle, color = t.accentPrimary)
                                                    StatusBadge(r.result)
                                                }
                                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Vendor: ${r.partyName} | Acc: ${ErpFormatters.qty(r.acceptedQty)} | Rej: ${ErpFormatters.qty(r.rejectedQty)} | Sample: ${ErpFormatters.qty(r.samplingQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            AdaptiveRowActions(
                                                menuTag = "vendor_qc_actions_${r.reportNo}",
                                                actions = buildList {
                                                    add(
                                                        ErpRowAction(
                                                            id = "print_${r.id}",
                                                            label = "Print Vendor QC",
                                                            icon = GvplIcons.PrintDoc,
                                                            iconOnlyInline = true,
                                                            onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_${r.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, r)) }
                                                        )
                                                    )
                                                    if (rbac.canModifyQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "edit_${r.id}",
                                                                label = "Edit Vendor QC",
                                                                icon = GvplIcons.EditPen,
                                                                tone = RowActionTone.PRIMARY,
                                                                iconOnlyInline = true,
                                                                onClick = { editingVendorQc = r }
                                                            )
                                                        )
                                                        if (r.result != "PENDING" || r.subStatus == "COMPLETED") {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "reverse_${r.id}",
                                                                    label = "Reverse Stage",
                                                                    icon = GvplIcons.RotateBack,
                                                                    group = RowActionGroup.REVERSE,
                                                                    iconOnlyInline = true,
                                                                    onClick = { viewModel.reverseWorkflowRecord("qc_records", r.id, r.reportNo) }
                                                                )
                                                            )
                                                        }
                                                    }
                                                    if (rbac.canDeleteQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "delete_${r.id}",
                                                                label = "Delete Vendor QC",
                                                                icon = GvplIcons.TrashDelete,
                                                                group = RowActionGroup.DELETE,
                                                                iconOnlyInline = true,
                                                                onClick = { viewModel.deleteRecord("qc_records", r.id, r.reportNo) }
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
                    }

                    QualitySection.PDI -> {
                        item {
                            FilterChipStrip(
                                options = listOf("PENDING" to "Pending (${pendingPdiPrcs.size})", "DONE" to "PDI Done (${pdiReports.size})"),
                                selectedKey = pdiTab,
                                onSelect = { pdiTab = it },
                                testTagPrefix = "pdi_tab"
                            )
                        }
                        item {
                            SectionToolbar("Pre-Dispatch Inspection (PDI)", "Connected live to Customer Sales Orders & PRCs", searchQuery, { searchQuery = it }, testTagPrefix = "pdi")
                        }
                        if (pdiTab == "PENDING") {
                            val list = pendingPdiPrcs.filter {
                                searchQuery.isBlank() || it.soNo.contains(searchQuery, true) || it.customerName.contains(searchQuery, true) || it.productName.contains(searchQuery, true)
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No Pending PDI Orders", "Customer Sales Orders / PRCs waiting for Pre-Dispatch Inspection appear here automatically.") }
                            } else {
                                items(list, key = { it.id }) { p ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(p.soNo.ifBlank { p.prcNo }, style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(p.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Customer: ${p.customerName.ifBlank { "SELF" }} | Qty: ${ErpFormatters.qty(p.qty)} | Date: ${p.soDate.ifBlank { p.prcDate }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (rbac.canWriteQuality) {
                                                Button(
                                                    onClick = { inspectingPdiPrc = p },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text("PDI Check") }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val list = pdiReports.filter {
                                searchQuery.isBlank() || it.refDocNo.contains(searchQuery, true) || it.customerName.contains(searchQuery, true) || it.productName.contains(searchQuery, true)
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No Completed PDI Reports", "Complete a PDI Check from the Pending tab to generate printable PDI Reports.") }
                            } else {
                                items(list, key = { it.id }) { r ->
                                    val det = GvplQualityCatalog.parseDetails(r.detailsJson)
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${r.reportNo} • SO ${r.refDocNo}", style = MonoCodeStyle, color = t.accentPrimary)
                                                    StatusBadge(r.result)
                                                }
                                                Text(r.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Customer: ${r.customerName} | Cleared: ${ErpFormatters.qty(r.acceptedQty)} | Rej: ${ErpFormatters.qty(r.rejectedQty)} | Rev: ${det.revNo}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            AdaptiveRowActions(
                                                menuTag = "pdi_actions_${r.reportNo}",
                                                actions = buildList {
                                                    add(
                                                        ErpRowAction(
                                                            id = "print_${r.id}",
                                                            label = "Print PDI Report",
                                                            icon = GvplIcons.PrintDoc,
                                                            iconOnlyInline = true,
                                                            onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_PDI_${r.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, r)) }
                                                        )
                                                    )
                                                    if (rbac.canModifyQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "edit_${r.id}",
                                                                label = "Edit PDI Report",
                                                                icon = GvplIcons.EditPen,
                                                                tone = RowActionTone.PRIMARY,
                                                                iconOnlyInline = true,
                                                                onClick = { editingPdiQc = r }
                                                            )
                                                        )
                                                        if (r.result != "PENDING" || r.subStatus == "COMPLETED") {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "reverse_${r.id}",
                                                                    label = "Reverse Stage",
                                                                    icon = GvplIcons.RotateBack,
                                                                    group = RowActionGroup.REVERSE,
                                                                    iconOnlyInline = true,
                                                                    onClick = { viewModel.reverseWorkflowRecord("qc_records", r.id, r.reportNo) }
                                                                )
                                                            )
                                                        }
                                                    }
                                                    if (rbac.canDeleteQuality) {
                                                        add(
                                                            ErpRowAction(
                                                                id = "delete_${r.id}",
                                                                label = "Delete PDI Report",
                                                                icon = GvplIcons.TrashDelete,
                                                                group = RowActionGroup.DELETE,
                                                                iconOnlyInline = true,
                                                                onClick = { viewModel.deleteRecord("qc_records", r.id, r.reportNo) }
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
                    }

                    QualitySection.FINAL_INSPECTION -> {
                        val inprogLots = finalLots.filter { it.subStatus == "INPROGRESS" }
                        val compLots = finalLots.filter { it.subStatus == "COMPLETED" }
                        item {
                            FilterChipStrip(
                                options = listOf(
                                    "INWARD" to "Inward (${finalInwardRows.size})",
                                    "INPROGRESS" to "Inprogress (${inprogLots.size})",
                                    "COMPLETED" to "Completed (${compLots.size})"
                                ),
                                selectedKey = finalTab,
                                onSelect = { finalTab = it },
                                testTagPrefix = "final_qc_tab"
                            )
                        }
                        item {
                            SectionToolbar("Final Inspection (FIR)", "Add FIR Lots from Assembly PRCs -> Complete & Credit Finish Goods Stock", searchQuery, { searchQuery = it }, testTagPrefix = "final_qc")
                        }
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (finalQcGaugeGate.allowed) t.successBg else t.dangerBg,
                                border = BorderStroke(1.dp, if (finalQcGaugeGate.allowed) t.successBorder else t.dangerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (finalQcGaugeGate.allowed) {
                                            "Calibrated Gauge Gate Ready — ${finalQcGaugeGate.validGaugeCount} active calibrated gauge(s) available" +
                                                if (finalQcGaugeGate.overdueGaugeCount > 0) " (${finalQcGaugeGate.overdueGaugeCount} overdue)" else ""
                                        } else {
                                            finalQcGaugeGate.reason ?: "Calibrated gauge required before starting or completing Final QC."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (finalQcGaugeGate.allowed) t.successInk else t.dangerInk
                                    )
                                    if (!finalQcGaugeGate.allowed) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { activeSection = QualitySection.GAUGES_STOCK },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("Open Gauges Stock") }
                                            OutlinedButton(
                                                onClick = { activeSection = QualitySection.CALIBRATION },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("NABL Calibration") }
                                        }
                                    }
                                }
                            }
                        }
                        if (finalTab == "INWARD") {
                            val list = finalInwardRows.filter {
                                searchQuery.isBlank() || it.first.prcNo.contains(searchQuery, true) || it.first.productName.contains(searchQuery, true)
                            }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No Assembly Inward lots", "Active PRCs ready for Final Inspection appear here automatically.") }
                            } else {
                                items(list, key = { it.first.id }) { (prc, moved, pend) ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${prc.prcNo} • ${prc.currentStage.ifBlank { "Assembly" }}", style = MonoCodeStyle, color = t.accentPrimary)
                                                Text(prc.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("Moved: ${ErpFormatters.qty(moved)} | Pending: ${ErpFormatters.qty(pend)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            if (rbac.canWriteQuality && pend > 0.0) {
                                                Button(
                                                    onClick = { addingFinalLot = prc to pend },
                                                    enabled = finalQcGaugeGate.allowed,
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text("Add Lot") }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val pool = if (finalTab == "INPROGRESS") inprogLots else compLots
                            val list = pool.filter { searchQuery.isBlank() || it.reportNo.contains(searchQuery, true) || it.prcNo.contains(searchQuery, true) || it.productName.contains(searchQuery, true) }
                            if (list.isEmpty()) {
                                item { EmptyStateCard("No ${finalTab.lowercase()} FIR lots", "Create a lot from the Inward tab to track Final Inspection.") }
                            } else {
                                items(list, key = { it.id }) { lot ->
                                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${lot.reportNo} (${lot.prcNo})", style = MonoCodeStyle, color = t.accentPrimary)
                                                    StatusBadge(lot.subStatus.ifBlank { lot.result })
                                                }
                                                Text(lot.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                                Text("FIR Date: ${lot.inspectionDate} | Lot Qty: ${ErpFormatters.qty(lot.inspectedQty)} | Ok: ${ErpFormatters.qty(lot.acceptedQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                            }
                                            AdaptiveRowActions(
                                                menuTag = "final_lot_actions_${lot.reportNo}",
                                                actions = buildList {
                                                    if (rbac.canModifyQuality && lot.subStatus == "INPROGRESS") {
                                                        add(
                                                            ErpRowAction(
                                                                id = "complete_${lot.id}",
                                                                label = "Complete",
                                                                tone = RowActionTone.SUCCESS,
                                                                enabled = finalQcGaugeGate.allowed,
                                                                onClick = { completingFinalLot = lot }
                                                            )
                                                        )
                                                        if (rbac.canDeleteQuality) {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "delete_${lot.id}",
                                                                    label = "Delete FIR Lot",
                                                                    icon = GvplIcons.TrashDelete,
                                                                    group = RowActionGroup.DELETE,
                                                                    iconOnlyInline = true,
                                                                    onClick = { viewModel.deleteRecord("qc_records", lot.id, lot.reportNo) }
                                                                )
                                                            )
                                                        }
                                                    } else {
                                                        if (rbac.canOverrideCompletedQc && lot.subStatus.equals("COMPLETED", ignoreCase = true)) {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "override_${lot.id}",
                                                                    label = "Override",
                                                                    tone = RowActionTone.WARNING,
                                                                    onClick = { completingFinalLot = lot }
                                                                )
                                                            )
                                                        }
                                                        if (rbac.canModifyQuality && lot.subStatus.equals("COMPLETED", ignoreCase = true)) {
                                                            add(
                                                                ErpRowAction(
                                                                    id = "reverse_${lot.id}",
                                                                    label = "Reverse Stage",
                                                                    icon = GvplIcons.RotateBack,
                                                                    group = RowActionGroup.REVERSE,
                                                                    iconOnlyInline = true,
                                                                    onClick = { viewModel.reverseWorkflowRecord("qc_records", lot.id, lot.reportNo) }
                                                                )
                                                            )
                                                        }
                                                        add(
                                                            ErpRowAction(
                                                                id = "print_${lot.id}",
                                                                label = "Print FIR",
                                                                icon = GvplIcons.PrintDoc,
                                                                iconOnlyInline = true,
                                                                onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_${lot.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, lot)) }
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
                    }

                    QualitySection.GAUGES_STOCK -> {
                        item {
                            FilterChipStrip(
                                options = GvplQualityCatalog.GAUGE_TABS.map { (k, label) ->
                                    val cnt = gaugeStockRecords.count { g ->
                                        val d = GvplQualityCatalog.parseDetails(g.detailsJson)
                                        if (k == "DUE_CALIBRATION") g.subStatus != "REJECTED" && g.subStatus != "NON_USE" && GvplQualityCatalog.isGaugeDueForCalibration(d.dueDate)
                                        else g.subStatus.equals(k, true)
                                    }
                                    k to "$label ($cnt)"
                                },
                                selectedKey = gaugeTab,
                                onSelect = { gaugeTab = it },
                                testTagPrefix = "gauge_tab"
                            )
                        }
                        item {
                            SectionToolbar(
                                title = "Gauges & Instruments Stock",
                                subtitle = "Linked to Item Master Gauges & automatic Calibration QC Challans",
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                addButtonLabel = if (rbac.canWriteQuality) "Add Gauge" else null,
                                onAddClick = if (rbac.canWriteQuality) ({ editingGauge = null; showGaugeForm = true }) else null,
                                testTagPrefix = "gauge_stock"
                            )
                        }
                        val list = gaugeStockRecords.filter { g ->
                            val d = GvplQualityCatalog.parseDetails(g.detailsJson)
                            val tabMatch = if (gaugeTab == "DUE_CALIBRATION") g.subStatus != "REJECTED" && g.subStatus != "NON_USE" && GvplQualityCatalog.isGaugeDueForCalibration(d.dueDate)
                            else g.subStatus.equals(gaugeTab, true)
                            tabMatch && (searchQuery.isBlank() || g.refDocNo.contains(searchQuery, true) || g.productName.contains(searchQuery, true) || d.make.contains(searchQuery, true))
                        }
                        if (list.isEmpty()) {
                            item { EmptyStateCard("No gauges in this status", "Add calibrated gauges & instruments or dispatch them for calibration via QC Challan.", if (rbac.canWriteQuality) "Add Gauge" else null, if (rbac.canWriteQuality) ({ editingGauge = null; showGaugeForm = true }) else null) }
                        } else {
                            items(list, key = { it.id }) { g ->
                                val d = GvplQualityCatalog.parseDetails(g.detailsJson)
                                GvplCard(contentPadding = PaddingValues(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(d.gaugeCode.ifBlank { g.refDocNo }, style = MonoCodeStyle, color = t.accentPrimary)
                                                StatusBadge(g.subStatus.replace('_', ' '))
                                            }
                                            Text(g.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                            Text("Make: ${d.make.ifBlank { "-" }} | LC: ${d.leastCount} | Loc: ${d.location}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                        }
                                        AdaptiveRowActions(
                                            menuTag = "gauge_actions_${g.id}",
                                            actions = buildList {
                                                if (rbac.canWriteQuality && (g.subStatus == "IN_STOCK" || g.subStatus == "NEW_INWARD")) {
                                                    add(
                                                        ErpRowAction(
                                                            id = "challan_${g.id}",
                                                            label = "Challan",
                                                            tone = RowActionTone.INFO,
                                                            onClick = { dispatchingGauge = g }
                                                        )
                                                    )
                                                }
                                                if (rbac.canModifyQuality) {
                                                    add(
                                                        ErpRowAction(
                                                            id = "edit_${g.id}",
                                                            label = "Edit Gauge",
                                                            icon = GvplIcons.EditPen,
                                                            tone = RowActionTone.PRIMARY,
                                                            iconOnlyInline = true,
                                                            onClick = { editingGauge = g; showGaugeForm = true }
                                                        )
                                                    )
                                                }
                                                if (rbac.canDeleteQuality && g.subStatus != "IN_CALIBRATION" && g.subStatus != "ISSUED") {
                                                    add(
                                                        ErpRowAction(
                                                            id = "delete_${g.id}",
                                                            label = "Delete Gauge",
                                                            icon = GvplIcons.TrashDelete,
                                                            group = RowActionGroup.DELETE,
                                                            iconOnlyInline = true,
                                                            onClick = { viewModel.deleteRecord("qc_records", g.id, d.gaugeCode.ifBlank { g.refDocNo }) }
                                                        )
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    KeyValueLine("Cert / Cal / Due", "${d.certNo.ifBlank { "-" }} | ${d.calDate.ifBlank { "-" }} -> Due ${d.dueDate.ifBlank { "-" }}")
                                    if (g.subStatus == "REJECTED" && d.rejectReason.isNotBlank()) {
                                        KeyValueLine("Reject Reason", "${d.rejectDate} — ${d.rejectReason}")
                                    }
                                }
                            }
                        }
                    }

                    QualitySection.QC_CHALLAN -> {
                        val pendCh = qcChallans.filter { it.subStatus != "COMPLETED" }
                        val compCh = qcChallans.filter { it.subStatus == "COMPLETED" }
                        item {
                            FilterChipStrip(
                                options = listOf("PENDING" to "Pending (${pendCh.size})", "COMPLETED" to "Completed (${compCh.size})"),
                                selectedKey = challanTab,
                                onSelect = { challanTab = it },
                                testTagPrefix = "qc_challan_tab"
                            )
                        }
                        item {
                            SectionToolbar("QC Challan", "Calibration & Gauge Issue Challans synced with Gauges Stock", searchQuery, { searchQuery = it }, testTagPrefix = "qc_challan")
                        }
                        val pool = if (challanTab == "PENDING") pendCh else compCh
                        val list = pool.filter { searchQuery.isBlank() || it.reportNo.contains(searchQuery, true) || it.productName.contains(searchQuery, true) || it.partyName.contains(searchQuery, true) }
                        if (list.isEmpty()) {
                            item { EmptyStateCard("No ${challanTab.lowercase()} QC Challans", "Send a Gauge for Calibration or Issue from Gauges & Inst. Stock to generate a QC Challan.") }
                        } else {
                            items(list, key = { it.id }) { ch ->
                                val d = GvplQualityCatalog.parseDetails(ch.detailsJson)
                                GvplCard(contentPadding = PaddingValues(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(ch.reportNo, style = MonoCodeStyle, color = t.accentPrimary)
                                                StatusBadge(d.challanType.ifBlank { ch.testMethod }, BadgeTone.INFO)
                                                StatusBadge(ch.subStatus)
                                            }
                                            Text("${ch.refDocNo} — ${ch.productName}", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                            Text("Date: ${ch.inspectionDate} | Handover: ${d.handoverTo.ifBlank { "-" }} | Issue To: ${ch.partyName}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                        }
                                        AdaptiveRowActions(
                                            menuTag = "qc_challan_actions_${ch.reportNo}",
                                            actions = buildList {
                                                add(
                                                    ErpRowAction(
                                                        id = "print_${ch.id}",
                                                        label = "Print QC Challan",
                                                        icon = GvplIcons.PrintDoc,
                                                        iconOnlyInline = true,
                                                        onClick = { PrintAndExportService.printHtmlDocument(context, "GVPL_${ch.reportNo}", PrintAndExportService.buildQualitySuiteReportHtml(company, ch)) }
                                                    )
                                                )
                                                if (rbac.canModifyQuality && ch.subStatus != "COMPLETED") {
                                                    add(
                                                        ErpRowAction(
                                                            id = "receive_${ch.id}",
                                                            label = "Receive",
                                                            tone = RowActionTone.SUCCESS,
                                                            onClick = { completingChallan = ch }
                                                        )
                                                    )
                                                }
                                                if (rbac.canModifyQuality && ch.subStatus == "COMPLETED") {
                                                    add(
                                                        ErpRowAction(
                                                            id = "reverse_${ch.id}",
                                                            label = "Reverse Stage",
                                                            icon = GvplIcons.RotateBack,
                                                            group = RowActionGroup.REVERSE,
                                                            iconOnlyInline = true,
                                                            onClick = { viewModel.reverseWorkflowRecord("qc_records", ch.id, ch.reportNo) }
                                                        )
                                                    )
                                                }
                                                if (rbac.canDeleteQuality) {
                                                    add(
                                                        ErpRowAction(
                                                            id = "delete_${ch.id}",
                                                            label = "Delete QC Challan",
                                                            icon = GvplIcons.TrashDelete,
                                                            group = RowActionGroup.DELETE,
                                                            iconOnlyInline = true,
                                                            onClick = { viewModel.deleteRecord("qc_records", ch.id, ch.reportNo) }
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

                    QualitySection.IBR,
                    QualitySection.HYDRO_NDT,
                    QualitySection.SERIALS_MTC,
                    QualitySection.CAPA_8D,
                    QualitySection.CALIBRATION,
                    QualitySection.TPI_INSPECTION,
                    QualitySection.DOC_VAULT -> Unit
                }
            }
        }
    }

    // Active Modals
    inspectingGrn?.let { grn ->
        val linkedIqc = inwardQcByGrnNo[grn.docNo.trim().lowercase()]
        InwardQcInspectDialog(
            grn = grn,
            existingInwardQc = linkedIqc,
            isAdmin = rbac.canOverrideCompletedQc,
            onDismiss = { inspectingGrn = null },
            onComplete = { ok, rej, sh, loc, rem, adminOverride, extraDetails, cmmMeta ->
                viewModel.completeInwardQcFromGrn(grn, ok, rej, sh, loc, rem, adminOverride = adminOverride, extraDetails = extraDetails, cmmMeta = cmmMeta)
                inspectingGrn = null
            }
        )
    }

    if (showAddTpQc) {
        val nextNo = FinancialYearHelper.nextFyScopedDocNo("TPQC", selectedFy, allQc.map { it.reportNo }, 3)
        TpQcCreateDialog(
            nextChallanNo = nextNo,
            today = viewModel.todayStr(),
            itemsList = itemsList,
            parties = parties,
            editing = editingTpQc,
            existingQcRecords = allQc,
            onDismiss = { showAddTpQc = false; editingTpQc = null },
            onSave = { viewModel.saveQcRecord(it); showAddTpQc = false; editingTpQc = null }
        )
    }

    reviewingRej?.let { tgt ->
        val nextNo = FinancialYearHelper.nextFyScopedDocNo("REJ", selectedFy, allQc.map { it.reportNo }, 3)
        RejectionReviewDialog(
            sourceType = tgt.sourceType,
            refNoInitial = tgt.refNo,
            productInitial = tgt.productName,
            processInitial = tgt.processName,
            pendingQtyInitial = tgt.pendingQty,
            nextReportNo = nextNo,
            today = viewModel.todayStr(),
            itemsList = itemsList,
            machines = machines,
            employees = employees,
            inspectorName = inspectorName,
            onDismiss = { reviewingRej = null },
            onSave = { rec, adminOverride ->
                viewModel.saveRejectionReviewWithConsequence(
                    qc = rec,
                    sourceType = tgt.sourceType,
                    sourceDocId = tgt.sourceDocId,
                    partyNameHint = tgt.partyName,
                    adminOverride = adminOverride
                )
                reviewingRej = null
            },
            sourceDocId = tgt.sourceDocId,
            partyNameInitial = tgt.partyName,
            existingQc = tgt.existingQc,
            existingReviews = allQc,
            maxAvailableQty = if (tgt.existingQc != null) tgt.pendingQty else if (tgt.sourceType == "MANUAL" && tgt.sourceDocId.isBlank()) 0.0 else tgt.pendingQty,
            isAdmin = rbac.canOverrideCompletedQc
        )
    }

    sarIprDraft?.let { (type, prc) ->
        val nextNo = FinancialYearHelper.nextFyScopedDocNo(type, selectedFy, allQc.map { it.reportNo }, 3)
        SarIprInspectionDialog(
            inspectionType = type,
            prc = prc,
            nextReportNo = nextNo,
            today = viewModel.todayStr(),
            employees = employees,
            machines = machines,
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            existingQcRecords = allQc,
            onDismiss = { sarIprDraft = null },
            onSave = { viewModel.saveQcRecord(it); sarIprDraft = null }
        )
    }

    editingSarIpr?.let { existing ->
        SarIprInspectionDialog(
            inspectionType = GvplQualityCatalog.effectiveModule(existing),
            prc = prcs.firstOrNull { it.prcNo.equals(existing.prcNo, true) },
            nextReportNo = existing.reportNo,
            today = existing.inspectionDate.ifBlank { viewModel.todayStr() },
            employees = employees,
            machines = machines,
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            editing = existing,
            existingQcRecords = allQc,
            onDismiss = { editingSarIpr = null },
            onSave = { viewModel.saveQcRecord(it); editingSarIpr = null }
        )
    }

    inspectingVendorChallan?.let { ch ->
        val nextNo = FinancialYearHelper.nextFyScopedDocNo("VQC", selectedFy, allQc.map { it.reportNo }, 3)
        VendorInspectionDialog(
            challan = ch,
            nextReportNo = nextNo,
            today = viewModel.todayStr(),
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            existingQcRecords = allQc,
            onDismiss = { inspectingVendorChallan = null },
            onSave = { viewModel.saveQcRecord(it); inspectingVendorChallan = null }
        )
    }

    editingVendorQc?.let { existing ->
        VendorInspectionDialog(
            challan = outsourceChallans.firstOrNull { it.challanNo.equals(existing.refDocNo, true) },
            nextReportNo = existing.reportNo,
            today = existing.inspectionDate.ifBlank { viewModel.todayStr() },
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            editing = existing,
            existingQcRecords = allQc,
            onDismiss = { editingVendorQc = null },
            onSave = { viewModel.saveQcRecord(it); editingVendorQc = null }
        )
    }

    inspectingPdiPrc?.let { p ->
        val nextNo = FinancialYearHelper.nextFyScopedDocNo("PDI", selectedFy, allQc.map { it.reportNo }, 3)
        PdiInspectionDialog(
            soNo = p.soNo.ifBlank { p.prcNo },
            soDate = p.soDate.ifBlank { p.prcDate },
            customerName = p.customerName.ifBlank { "SELF" },
            itemName = p.productName,
            soQty = p.qty,
            prcNoDefault = p.prcNo,
            batchDefault = p.batchNo,
            nextReportNo = nextNo,
            today = viewModel.todayStr(),
            prcs = allPrcs,
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            existingQcRecords = allQc,
            onDismiss = { inspectingPdiPrc = null },
            onSave = { viewModel.saveQcRecord(it); inspectingPdiPrc = null }
        )
    }

    editingPdiQc?.let { existing ->
        val det = GvplQualityCatalog.parseDetails(existing.detailsJson)
        PdiInspectionDialog(
            soNo = det.soNo.ifBlank { existing.refDocNo },
            soDate = det.soDate,
            customerName = existing.customerName.ifBlank { "SELF" },
            itemName = existing.productName,
            soQty = existing.inspectedQty,
            prcNoDefault = existing.prcNo,
            batchDefault = existing.batchNo,
            nextReportNo = existing.reportNo,
            today = existing.inspectionDate.ifBlank { viewModel.todayStr() },
            prcs = allPrcs,
            gauges = gaugeMasters,
            itemsList = itemsList,
            bomDefinitions = bomDefinitions,
            inspectorName = inspectorName,
            editing = existing,
            existingQcRecords = allQc,
            onDismiss = { editingPdiQc = null },
            onSave = { viewModel.saveQcRecord(it); editingPdiQc = null }
        )
    }

    addingFinalLot?.let { (p, pend) ->
        val nextNo = FinancialYearHelper.nextFyScopedDocNo("FIR", selectedFy, allQc.map { it.reportNo }, 3)
        FinalInspectionAddLotDialog(
            prc = p,
            pendingQty = pend,
            nextFirNo = nextNo,
            today = viewModel.todayStr(),
            inspectorName = inspectorName,
            onDismiss = { addingFinalLot = null },
            onSave = { viewModel.saveQcRecord(it); addingFinalLot = null }
        )
    }

    completingFinalLot?.let { lot ->
        FinalInspectionCompleteDialog(
            lot = lot,
            isAdmin = rbac.canOverrideCompletedQc,
            onDismiss = { completingFinalLot = null },
            onComplete = { acc, rej, rem, adminOverride, cmmMeta ->
                viewModel.completeFinalInspectionLot(lot, acc, rej, rem, adminOverride = adminOverride, cmmMeta = cmmMeta)
                completingFinalLot = null
            }
        )
    }

    if (showGaugeForm) {
        GaugeStockFormDialog(
            editing = editingGauge,
            defaultStatus = if (gaugeTab == "DUE_CALIBRATION") "IN_STOCK" else gaugeTab,
            today = com.example.data.GvplMaintenanceCatalog.todayIso(),
            gaugeMasters = gaugeMasters,
            inspectorName = inspectorName,
            existingGauges = gaugeStockRecords,
            onDismiss = { showGaugeForm = false; editingGauge = null },
            onSave = { viewModel.saveQcRecord(it); showGaugeForm = false; editingGauge = null }
        )
    }

    dispatchingGauge?.let { g ->
        GaugeDispatchChallanDialog(
            gauge = g,
            parties = parties,
            employees = employees,
            onDismiss = { dispatchingGauge = null },
            onSend = { chType, handTo, issTo, rem ->
                viewModel.sendGaugeWithQcChallan(g, chType, handTo, issTo, rem)
                dispatchingGauge = null
            }
        )
    }

    completingChallan?.let { ch ->
        val chDet = GvplQualityCatalog.parseDetails(ch.detailsJson)
        val linkedG = gaugeStockRecords.firstOrNull {
            it.id == chDet.linkedGaugeRecordId ||
                (chDet.gaugeCode.isNotBlank() && it.refDocNo.equals(chDet.gaugeCode, true))
        }
        val freq = linkedG?.let { GvplQualityCatalog.parseDetails(it.detailsJson).frequencyMonths } ?: 12
        CompleteQcChallanDialog(
            challan = ch,
            today = com.example.data.GvplMaintenanceCatalog.todayIso(),
            defaultFreqMonths = freq,
            onDismiss = { completingChallan = null },
            onComplete = { cert, calDate, dueDate, rem ->
                viewModel.completeQcChallan(ch, cert, calDate, rem, dueDate)
                completingChallan = null
            }
        )
    }
}
