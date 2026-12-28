package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.data.PrcRecord
import com.example.data.QaComplianceRecord
import com.example.data.QualityValidation
import com.example.data.SalesDocRecord
import com.example.data.TpiWitnessMeta
import com.example.data.ValveLifecycleEngine
import com.example.data.ValveSerialRecord
import com.example.services.ShareAndLabelService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.DriveAttachmentCardViewer
import com.example.ui.components.DriveAttachmentPickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.KpiTile
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SearchableOption
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QualityCompliancePhase4Section(
    viewModel: ErpViewModel,
    mode: String, // CALIBRATION | TPI_INSPECTION | DOC_VAULT
    records: List<QaComplianceRecord>,
    prcs: List<PrcRecord>,
    salesDocs: List<SalesDocRecord>,
    parties: List<PartyRecord>,
    valveSerials: List<ValveSerialRecord>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    canDelete: Boolean,
    onSaveRecord: (QaComplianceRecord) -> Unit,
    onDeleteRecord: (QaComplianceRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val companyInfo by viewModel.companyInfo.collectAsStateWithLifecycle()
    val q = searchQuery.trim()
    var statusFilter by remember(mode) { mutableStateOf("ALL") }
    var editing by remember(mode) { mutableStateOf<QaComplianceRecord?>(null) }
    var prefillStatus by remember(mode) { mutableStateOf<String?>(null) }
    var showDialog by remember(mode) { mutableStateOf(false) }
    var callLetterPreview by remember(mode) { mutableStateOf<Pair<String, String>?>(null) }

    val modeRecords = remember(records, mode) { records.filter { it.recordType == mode } }
    val filtered = remember(modeRecords, statusFilter, q, mode) {
        modeRecords.filter { r ->
            val effectiveStatus = if (mode == "CALIBRATION") computeCalibrationBadge(r) else r.status
            (statusFilter == "ALL" || effectiveStatus == statusFilter) &&
                (q.isBlank() ||
                    r.docNo.contains(q, true) ||
                    r.title.contains(q, true) ||
                    r.gaugeCode.contains(q, true) ||
                    r.nablCertNo.contains(q, true) ||
                    r.agencyName.contains(q, true) ||
                    r.prcNo.contains(q, true) ||
                    r.customerName.contains(q, true) ||
                    r.releaseNoteNo.contains(q, true))
        }
    }

    val headerMeta = when (mode) {
        "CALIBRATION" -> Triple(
            "NABL Gauge & Instrument Calibration",
            "Track ISO 17025 / NABL certificates, expiry alerts & calibration proof",
            "Add Calibration"
        )
        "TPI_INSPECTION" -> Triple(
            "Third-Party Inspection (TPI) & QAP Witness",
            "IBR, EIL, TUV, BV & Lloyds witness stages & release notes linked to 3.1 Dossier",
            "Schedule TPI"
        )
        else -> Triple(
            "Controlled Engineering Doc Vault",
            "GA Drawings, WPS/PQR, QAP & ISO 9001 SOP revisions with active control",
            "Add Document"
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("qa_phase4_${mode.lowercase()}"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (mode) {
                    "CALIBRATION" -> {
                        val overdue = modeRecords.count { computeCalibrationBadge(it) == "OVERDUE" }
                        val dueSoon = modeRecords.count { computeCalibrationBadge(it) == "DUE_SOON" }
                        KpiTile(
                            title = "Total NABL Gauges",
                            value = modeRecords.size.toString(),
                            subtitle = "${modeRecords.count { computeCalibrationBadge(it) == "VALID" }} valid",
                            icon = GvplIcons.QualityNdt,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Due / Overdue",
                            value = "${dueSoon + overdue}",
                            subtitle = "$overdue overdue • $dueSoon <=30d",
                            icon = GvplIcons.AlertTriangle,
                            accentColor = if (overdue > 0) t.dangerInk else if (dueSoon > 0) t.warningInk else t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    "TPI_INSPECTION" -> {
                        val released = modeRecords.count { it.status == "RELEASED" }
                        val pending = modeRecords.count { it.status in listOf("SCHEDULED", "HOLD") }
                        KpiTile(
                            title = "TPI Calls",
                            value = modeRecords.size.toString(),
                            subtitle = "$released IRN Released",
                            icon = GvplIcons.QualityNdt,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Scheduled / Hold",
                            value = pending.toString(),
                            subtitle = "${modeRecords.count { it.status == "WITNESSED" }} witnessed",
                            icon = GvplIcons.AlertTriangle,
                            accentColor = if (pending > 0) t.warningInk else t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    else -> {
                        val activeDocs = modeRecords.count { it.status == "ACTIVE" }
                        val obsDocs = modeRecords.count { it.status == "OBSOLETE" }
                        KpiTile(
                            title = "Controlled Docs",
                            value = modeRecords.size.toString(),
                            subtitle = "$activeDocs active revisions",
                            icon = GvplIcons.AuditHistory,
                            accentColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            title = "Obsolete / Archived",
                            value = obsDocs.toString(),
                            subtitle = "Superseded controlled docs",
                            icon = GvplIcons.AuditHistory,
                            accentColor = t.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            val chips = when (mode) {
                "CALIBRATION" -> listOf("ALL" to "All", "VALID" to "Valid", "DUE_SOON" to "Due <=30d", "OVERDUE" to "Overdue")
                "TPI_INSPECTION" -> listOf("ALL" to "All", "SCHEDULED" to "Scheduled", "WITNESSED" to "Witnessed", "RELEASED" to "Released", "HOLD" to "Hold")
                else -> listOf("ALL" to "All", "ACTIVE" to "Active", "OBSOLETE" to "Obsolete")
            }
            FilterChipStrip(
                options = chips,
                selectedKey = statusFilter,
                onSelect = { statusFilter = it },
                testTagPrefix = "qa_p4_filter_${mode.lowercase()}"
            )
        }

        item {
            SectionToolbar(
                title = headerMeta.first,
                subtitle = headerMeta.second,
                searchQuery = searchQuery,
                onSearchChange = onSearchChange,
                addButtonLabel = if (canWrite) headerMeta.third else null,
                onAddClick = if (canWrite) ({ editing = null; prefillStatus = null; showDialog = true }) else null,
                testTagPrefix = "qa_p4_${mode.lowercase()}"
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No ${headerMeta.first} records",
                    subtitle = headerMeta.second,
                    actionLabel = if (canWrite) headerMeta.third else null,
                    onAction = if (canWrite) ({ editing = null; prefillStatus = null; showDialog = true }) else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { rec ->
                val badgeLabel = if (mode == "CALIBRATION") computeCalibrationBadge(rec) else rec.status
                val tone = when (badgeLabel) {
                    "VALID", "RELEASED", "ACTIVE" -> BadgeTone.SUCCESS
                    "DUE_SOON", "SCHEDULED", "WITNESSED" -> BadgeTone.WARNING
                    "OVERDUE", "HOLD", "OBSOLETE" -> BadgeTone.DANGER
                    else -> BadgeTone.INFO
                }
                GvplCard(
                    contentPadding = PaddingValues(13.dp),
                    modifier = Modifier.testTag("qa_p4_card_${rec.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(rec.docNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                StatusBadge(badgeLabel.replace('_', ' '), tone)
                                if (mode == "CALIBRATION" && rec.dueDate.isNotBlank()) {
                                    val daysLeft = Phase4Engines.daysUntil(rec.dueDate)
                                    if (daysLeft != null) {
                                        StatusBadge(
                                            if (daysLeft < 0) "${-daysLeft}d overdue" else "${daysLeft}d left",
                                            if (daysLeft < 0) BadgeTone.DANGER else if (daysLeft <= 30) BadgeTone.WARNING else BadgeTone.INFO
                                        )
                                    }
                                }
                            }
                            Text(rec.title.ifBlank { rec.gaugeCode }, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                        }
                        AdaptiveRowActions(
                            actions = buildList {
                                if (canModify) {
                                    add(
                                        ErpRowAction(
                                            id = "edit_qa_p4_${rec.id}",
                                            label = "Edit QA Record",
                                            shortLabel = "Edit",
                                            icon = GvplIcons.EditPen,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.PRIMARY,
                                            iconOnlyInline = true,
                                            testTag = "edit_qa_p4_${rec.id}",
                                            onClick = { editing = rec; prefillStatus = null; showDialog = true }
                                        )
                                    )
                                }
                                if (canDelete) {
                                    add(
                                        ErpRowAction(
                                            id = "delete_qa_p4_${rec.id}",
                                            label = "Delete QA Record",
                                            shortLabel = "Delete",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            tone = RowActionTone.DANGER,
                                            iconOnlyInline = true,
                                            testTag = "delete_qa_p4_${rec.id}",
                                            onClick = { onDeleteRecord(rec) }
                                        )
                                    )
                                }
                            },
                            menuTag = "qa_p4_actions_${rec.id}"
                        )
                    }

                    when (mode) {
                        "CALIBRATION" -> {
                            KeyValueLine("Gauge Code / Category", "${rec.gaugeCode.ifBlank { "-" }} • ${rec.category.ifBlank { "-" }}", isMono = true)
                            KeyValueLine("NABL Cert / Lab", "${rec.nablCertNo.ifBlank { "-" }} • ${rec.agencyName.ifBlank { "-" }}")
                            KeyValueLine("Calibrated / Due Date", "${rec.lastDate.ifBlank { "-" }} -> Due ${rec.dueDate.ifBlank { "-" }}", isMono = true)
                        }
                        "TPI_INSPECTION" -> {
                            KeyValueLine("Agency / Customer", "${rec.agencyName.ifBlank { "-" }} • ${rec.customerName.ifBlank { "-" }}")
                            KeyValueLine("PRC / SO / Serial", "${rec.prcNo.ifBlank { "-" }} / ${rec.soNo.ifBlank { "-" }} / ${rec.valveSerialNo.ifBlank { "-" }}", isMono = true)
                            KeyValueLine("QAP Stage / Release Note", "${rec.qapStage.ifBlank { "-" }} • ${rec.releaseNoteNo.ifBlank { "Pending" }}")
                        }
                        else -> {
                            KeyValueLine("Doc Category / Revision", "${rec.docCategory.ifBlank { "-" }} • Rev ${rec.drawingRev.ifBlank { "R0" }}", isMono = true)
                            KeyValueLine("Effective Date / Owner", "${rec.effectiveDate.ifBlank { "-" }} • ${rec.ownerName.ifBlank { "-" }}")
                            if (rec.prcNo.isNotBlank() || rec.customerName.isNotBlank()) {
                                KeyValueLine("Linked Customer / PRC", "${rec.customerName.ifBlank { "-" }} / ${rec.prcNo.ifBlank { "-" }}")
                            }
                        }
                    }

                    if (rec.photoProofDataUrl.isNotBlank()) {
                        DriveAttachmentCardViewer(
                            value = rec.photoProofDataUrl,
                            onOpenError = { viewModel.showMessage(it) }
                        )
                    }
                    val cleanRemark = if (mode == "TPI_INSPECTION") {
                        ValveLifecycleEngine.stripTpiWitnessMeta(rec.remark)
                    } else {
                        rec.remark
                    }
                    if (cleanRemark.isNotBlank()) {
                        Text(cleanRemark, style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                    }

                    if (mode == "TPI_INSPECTION") {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                val tm = ValveLifecycleEngine.parseTpiWitnessMeta(rec.remark)
                                val compName = companyInfo?.companyName?.ifBlank { "Ghanshyam Valves Pvt. Ltd." }
                                    ?: "Ghanshyam Valves Pvt. Ltd."
                                val text = ValveLifecycleEngine.buildInspectionCallLetterText(compName, rec, tm)
                                callLetterPreview = "Call Letter: ${tm.callLetterNo.ifBlank { rec.docNo }}" to text
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("tpi_call_letter_${rec.id}")
                        ) {
                            Text("Inspection Call Letter")
                        }
                    }

                    if (canModify && mode == "TPI_INSPECTION" && rec.status != "RELEASED") {
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                if (rec.releaseNoteNo.isBlank()) {
                                    editing = rec
                                    prefillStatus = "RELEASED"
                                    showDialog = true
                                } else {
                                    onSaveRecord(rec.copy(status = "RELEASED"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("tpi_release_${rec.id}")
                        ) {
                            Text("Mark TPI Witnessed & Released")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        QaComplianceDialog(
            viewModel = viewModel,
            mode = mode,
            initial = editing,
            prefillStatus = prefillStatus,
            selectedFy = selectedFy,
            existingRecords = records,
            prcs = prcs,
            salesDocs = salesDocs,
            parties = parties,
            valveSerials = valveSerials,
            onDismiss = { showDialog = false; editing = null; prefillStatus = null },
            onSave = {
                onSaveRecord(it)
                showDialog = false
                editing = null
                prefillStatus = null
            }
        )
    }

    callLetterPreview?.let { (previewTitle, previewBody) ->
        TextPreviewShareDialog(
            title = previewTitle,
            bodyText = previewBody,
            onDismiss = { callLetterPreview = null },
            onShare = {
                ShareAndLabelService.shareViaWhatsApp(context, "", previewBody)
                callLetterPreview = null
            }
        )
    }
}

private fun computeCalibrationBadge(rec: QaComplianceRecord): String {
    val days = Phase4Engines.daysUntil(rec.dueDate) ?: return rec.status.ifBlank { "VALID" }
    return when {
        days < 0 -> "OVERDUE"
        days <= 30 -> "DUE_SOON"
        else -> "VALID"
    }
}

@Composable
private fun QaComplianceDialog(
    viewModel: ErpViewModel,
    mode: String,
    initial: QaComplianceRecord?,
    prefillStatus: String? = null,
    selectedFy: String,
    existingRecords: List<QaComplianceRecord>,
    prcs: List<PrcRecord>,
    salesDocs: List<SalesDocRecord>,
    parties: List<PartyRecord>,
    valveSerials: List<ValveSerialRecord>,
    onDismiss: () -> Unit,
    onSave: (QaComplianceRecord) -> Unit
) {
    var docNo by remember(initial?.id) { mutableStateOf(initial?.docNo ?: "") }
    var title by remember(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var category by remember(initial?.id) { mutableStateOf(initial?.category ?: if (mode == "CALIBRATION") "Pressure Gauge" else "") }
    var gaugeCode by remember(initial?.id) { mutableStateOf(initial?.gaugeCode ?: "") }
    var nablCertNo by remember(initial?.id) { mutableStateOf(initial?.nablCertNo ?: "") }
    var agencyName by remember(initial?.id) { mutableStateOf(initial?.agencyName ?: if (mode == "TPI_INSPECTION") "TUV India / IBR" else "") }
    var lastDate by remember(initial?.id) { mutableStateOf(initial?.lastDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var dueDate by remember(initial?.id) { mutableStateOf(initial?.dueDate ?: "") }
    var prcNo by remember(initial?.id) { mutableStateOf(initial?.prcNo ?: "") }
    var soNo by remember(initial?.id) { mutableStateOf(initial?.soNo ?: "") }
    var customerName by remember(initial?.id) { mutableStateOf(initial?.customerName ?: "") }
    var valveSerialNo by remember(initial?.id) { mutableStateOf(initial?.valveSerialNo ?: "") }
    var qapStage by remember(initial?.id) { mutableStateOf(initial?.qapStage ?: "Hydrostatic Witness (API 598)") }
    var releaseNoteNo by remember(initial?.id) { mutableStateOf(initial?.releaseNoteNo ?: "") }
    var drawingRev by remember(initial?.id) { mutableStateOf(initial?.drawingRev ?: "R0") }
    var docCategory by remember(initial?.id) { mutableStateOf(initial?.docCategory ?: "GA_DRAWING") }
    var effectiveDate by remember(initial?.id) { mutableStateOf(initial?.effectiveDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var ownerName by remember(initial?.id) { mutableStateOf(initial?.ownerName ?: "QA Head") }
    var photoDataUrl by remember(initial?.id) { mutableStateOf(initial?.photoProofDataUrl ?: "") }
    var status by remember(initial?.id, mode, prefillStatus) {
        mutableStateOf(
            prefillStatus ?: initial?.status ?: when (mode) {
                "CALIBRATION" -> "VALID"
                "TPI_INSPECTION" -> "SCHEDULED"
                else -> "ACTIVE"
            }
        )
    }
    var remark by remember(initial?.id, mode) {
        mutableStateOf(
            if (mode == "TPI_INSPECTION") {
                ValveLifecycleEngine.stripTpiWitnessMeta(initial?.remark)
            } else {
                initial?.remark ?: ""
            }
        )
    }
    var tpiMeta by remember(initial?.id, mode) {
        mutableStateOf(
            if (mode == "TPI_INSPECTION") {
                ValveLifecycleEngine.parseTpiWitnessMeta(initial?.remark)
            } else {
                TpiWitnessMeta()
            }
        )
    }
    var errorText by remember(initial?.id, prefillStatus) {
        mutableStateOf(
            if (prefillStatus == "RELEASED" && initial?.releaseNoteNo.isNullOrBlank()) {
                "Enter IRN / Release Note No. before marking TPI Witnessed as RELEASED."
            } else {
                null
            }
        )
    }

    val prcOpts = remember(prcs) { prcs.map { SearchableOption(it.prcNo, it.prcNo, it.productName) } }
    val soOpts = remember(salesDocs) {
        salesDocs.filter { it.docType == "SALES_ORDER" }.map { SearchableOption(it.docNo, it.docNo, it.customerName) }
    }
    val custOpts = remember(parties) {
        parties.filter { it.partyType in listOf("CUSTOMER", "BOTH") }.map { SearchableOption(it.companyName, it.companyName, it.city) }
    }
    val serialOpts = remember(valveSerials) {
        valveSerials.map { SearchableOption(it.serialNo, it.serialNo, "${it.prcNo} • ${it.productName}") }
    }

    ErpFormDialog(
        title = when (mode) {
            "CALIBRATION" -> if (initial == null) "Add NABL Calibration" else "Edit ${initial.docNo}"
            "TPI_INSPECTION" -> if (initial == null) "Schedule TPI Witness" else "Edit ${initial.docNo}"
            else -> if (initial == null) "Add Controlled Document" else "Edit ${initial.docNo}"
        },
        confirmLabel = "Save",
        onDismiss = onDismiss,
        onConfirm = {
            val pref = when (mode) {
                "CALIBRATION" -> "CAL"
                "TPI_INSPECTION" -> "TPI"
                else -> "DOC"
            }
            val effectiveDocNo = docNo.trim().ifBlank {
                "$pref/$selectedFy/${(existingRecords.size + 1).toString().padStart(3, '0')}"
            }
            val candidate = (initial ?: QaComplianceRecord()).copy(
                recordType = mode,
                docNo = effectiveDocNo,
                title = title.trim().ifBlank { gaugeCode.trim() },
                category = category.trim(),
                gaugeCode = gaugeCode.trim(),
                nablCertNo = nablCertNo.trim(),
                agencyName = agencyName.trim(),
                lastDate = lastDate.trim(),
                dueDate = dueDate.trim(),
                prcNo = prcNo.trim(),
                soNo = soNo.trim(),
                customerName = customerName.trim(),
                valveSerialNo = valveSerialNo.trim(),
                qapStage = qapStage.trim(),
                releaseNoteNo = releaseNoteNo.trim(),
                drawingRev = drawingRev.trim().ifBlank { "R0" },
                docCategory = docCategory.trim(),
                effectiveDate = effectiveDate.trim(),
                ownerName = ownerName.trim(),
                photoProofDataUrl = photoDataUrl,
                status = status,
                remark = if (mode == "TPI_INSPECTION") {
                    ValveLifecycleEngine.mergeTpiWitnessMeta(remark.trim(), tpiMeta)
                } else {
                    remark.trim()
                }
            )
            val check = QualityValidation.validateQaComplianceRecord(candidate, existingRecords)
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            onSave(candidate)
        }
    ) {
        QualityDialogErrorBanner(errorText)
        ErpTextField(docNo, { docNo = it }, "Ref / Doc No (Auto if blank)")
        ErpTextField(
            title,
            { title = it },
            when (mode) {
                "CALIBRATION" -> "Instrument / Gauge Name *"
                "TPI_INSPECTION" -> "Valve / Scope Title *"
                else -> "Document Title *"
            }
        )
        when (mode) {
            "CALIBRATION" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(gaugeCode, { gaugeCode = it }, "Gauge ID / Code *", modifier = Modifier.weight(1f))
                    ErpTextField(category, { category = it }, "Category", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(nablCertNo, { nablCertNo = it }, "NABL Cert No *", modifier = Modifier.weight(1f))
                    ErpTextField(agencyName, { agencyName = it }, "Calibration Lab", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(lastDate, { lastDate = it }, "Cal Date (dd-MM-yyyy) *", modifier = Modifier.weight(1f))
                    ErpTextField(dueDate, { dueDate = it }, "Due Date (dd-MM-yyyy) *", modifier = Modifier.weight(1f))
                }
                ErpDropdownField("Status", status, listOf("VALID", "DUE_SOON", "OVERDUE", "OUT_FOR_CAL"), { status = it })
            }
            "TPI_INSPECTION" -> {
                ErpTextField(agencyName, { agencyName = it }, "TPI Agency (IBR/EIL/TUV/BV/Lloyds)")
                ErpSearchableDropdownField("Customer", customerName, custOpts, { customerName = it }, allowCustom = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpSearchableDropdownField("PRC No", prcNo, prcOpts, { prcNo = it }, allowCustom = true, modifier = Modifier.weight(1f))
                    ErpSearchableDropdownField("Sales Order", soNo, soOpts, { soNo = it }, allowCustom = true, modifier = Modifier.weight(1f))
                }
                ErpSearchableDropdownField("Valve Serial No", valveSerialNo, serialOpts, { valveSerialNo = it }, allowCustom = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(qapStage, { qapStage = it }, "QAP Witness Stage", modifier = Modifier.weight(1f))
                    ErpTextField(releaseNoteNo, { releaseNoteNo = it }, "IRN / Release Note No", modifier = Modifier.weight(1f))
                }
                ErpDropdownField("TPI Status", status, listOf("SCHEDULED", "WITNESSED", "RELEASED", "HOLD"), { status = it })
                TpiWitnessHoldPointsSection(meta = tpiMeta, onChange = { tpiMeta = it })
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Doc Type", docCategory, listOf("GA_DRAWING", "WPS_PQR", "QAP_PLAN", "ISO_SOP"), { docCategory = it }, modifier = Modifier.weight(1f))
                    ErpTextField(drawingRev, { drawingRev = it }, "Rev No", modifier = Modifier.weight(0.6f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(effectiveDate, { effectiveDate = it }, "Effective Date", modifier = Modifier.weight(1f))
                    ErpTextField(ownerName, { ownerName = it }, "Owner / Approver", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpSearchableDropdownField("Customer (Opt)", customerName, custOpts, { customerName = it }, allowCustom = true, modifier = Modifier.weight(1f))
                    ErpSearchableDropdownField("PRC No (Opt)", prcNo, prcOpts, { prcNo = it }, allowCustom = true, modifier = Modifier.weight(1f))
                }
                ErpDropdownField("Doc Control Status", status, listOf("ACTIVE", "OBSOLETE"), { status = it })
            }
        }
        ErpTextField(remark, { remark = it }, "Remarks / Audit Note")
        DriveAttachmentPickerField(
            viewModel = viewModel,
            value = photoDataUrl,
            onValueChange = { photoDataUrl = it },
            categoryPrefix = mode,
            refNo = docNo,
            label = "Attach PDF / Certificate / Drawing (5 TB Drive)",
            testTagPrefix = "qa_p4_${mode.lowercase()}"
        )
    }
}
