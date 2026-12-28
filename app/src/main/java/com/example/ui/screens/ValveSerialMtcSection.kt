package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.EnterpriseEngines
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.PrcRecord
import com.example.data.QualityValidation
import com.example.data.SerialAssemblyMeta
import com.example.data.ValveLifecycleEngine
import com.example.data.ValveSerialRecord
import com.example.services.EnterprisePrintDossiers
import com.example.services.ShareAndLabelService
import com.example.services.ThermalLabelPayload
import com.example.services.ThermalLabelSize
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpRowAction
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.components.ThermalLabelQuickDialog
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private val MTC_MATERIAL_GRADES = listOf(
    "ASTM A105",
    "ASTM A182 F316",
    "ASTM A182 F304",
    "ASTM A182 F11",
    "ASTM A182 F22",
    "ASTM A182 F51 Duplex",
    "ASTM A216 WCB",
    "ASTM A351 CF8M",
    "ASTM A351 CF8"
)

/**
 * Valve Serial Number Traceability & EN 10204 3.1 MTC Certificate Module.
 * Auto-generates sequential serials per PRC batch, manages API 598 Hydro/NDT/Final pass gates,
 * prints official EN 10204 3.1 MTC PDFs, prints thermal nameplate stickers, and shares via WhatsApp/Email.
 */
@Composable
fun ValveSerialMtcSection(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val serials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val qaComplianceRecords by viewModel.qaComplianceRecords.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    val canWrite = remember(session) { viewModel.canCurrentUserWrite("Quality & NDT") }
    val canModify = remember(session) { viewModel.canCurrentUserModify("Quality & NDT") }
    val canDelete = remember(session) { viewModel.canCurrentUserDelete("Quality & NDT") }
    val rbac = remember(session, canWrite, canModify, canDelete) {
        QualityValidation.buildRbacCapabilities(session.isAdmin, canWrite, canModify, canDelete)
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedPrcFilter by remember { mutableStateOf("ALL") }
    var showGenerateDialog by remember { mutableStateOf(false) }
    var editingSerial by remember { mutableStateOf<ValveSerialRecord?>(null) }
    var sf7ModalBatch by remember { mutableStateOf<Pair<PrcRecord, List<ValveSerialRecord>>?>(null) }
    var labelDialogPayloads by remember { mutableStateOf<List<ThermalLabelPayload>?>(null) }
    var nameplatePreviewText by remember { mutableStateOf<String?>(null) }

    val prcOptions = remember(serials) {
        listOf("ALL") + serials.map { it.prcNo }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }

    val filteredSerials = remember(serials, searchQuery, selectedPrcFilter) {
        serials.filter { s ->
            val prcOk = selectedPrcFilter == "ALL" || s.prcNo.equals(selectedPrcFilter, true)
            val qOk = searchQuery.isBlank() ||
                s.serialNo.contains(searchQuery, true) ||
                s.prcNo.contains(searchQuery, true) ||
                s.productName.contains(searchQuery, true) ||
                s.customerName.contains(searchQuery, true) ||
                s.bodyHeatNo.contains(searchQuery, true) ||
                s.mtcNo.contains(searchQuery, true)
            prcOk && qOk
        }
    }

    val groupedByPrc = remember(filteredSerials) {
        filteredSerials.groupBy { it.prcNo.ifBlank { "UNLINKED" } }
    }

    val passedCount = remember(serials) { serials.count { it.finalResult == "PASS" } }
    val pendingCount = remember(serials) { serials.count { it.finalResult == "PENDING" } }
    val failedCount = remember(serials) { serials.count { it.finalResult == "FAIL" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionToolbar(
                title = "Valve Serials & EN 10204 3.1 MTC",
                subtitle = "Sequential PRC batch serials, Body/Bonnet/Trim heat traceability & certified MTC PDF",
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                addButtonLabel = if (rbac.canWriteQuality) "Generate Batch Serials" else null,
                onAddClick = if (rbac.canWriteQuality) ({ showGenerateDialog = true }) else null,
                testTagPrefix = "valve_serial_mtc"
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricPill("Total Serials", "${serials.size}", t.textPrimary, Modifier.weight(1f))
                MetricPill("Final PASS", "$passedCount", t.successInk, Modifier.weight(1f))
                MetricPill("Pending", "$pendingCount", t.warningInk, Modifier.weight(1f))
                MetricPill("Failed", "$failedCount", if (failedCount > 0) t.dangerInk else t.textMeta, Modifier.weight(1f))
            }
        }

        if (prcOptions.size > 1) {
            item {
                FilterChipStrip(
                    options = prcOptions.map { it to if (it == "ALL") "All PRCs (${serials.size})" else it },
                    selectedKey = selectedPrcFilter,
                    onSelect = { selectedPrcFilter = it },
                    testTagPrefix = "serial_prc_filter"
                )
            }
        }

        if (filteredSerials.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Valve Serial Numbers Generated Yet",
                    subtitle = "Tap 'Generate Batch Serials' to auto-assign sequential valve serial numbers (GVPL/26-27/PRC...-001..N) with Heat Nos and EN 10204 3.1 chemical/mechanical specs.",
                    actionLabel = if (rbac.canWriteQuality) "Generate Batch Serials" else null,
                    onAction = if (rbac.canWriteQuality) ({ showGenerateDialog = true }) else null
                )
            }
        } else {
            // Batch MTC Certificate Cards per PRC
            groupedByPrc.forEach { (prcNo, batchSerials) ->
                val linkedPrc = prcs.firstOrNull { it.prcNo.equals(prcNo, true) }
                val first = batchSerials.first()
                val custParty = parties.firstOrNull { it.companyName.equals(first.customerName, true) }
                val batchPassed = batchSerials.count { it.finalResult == "PASS" }

                item(key = "batch_hdr_$prcNo") {
                    GvplCard(contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(first.mtcNo.ifBlank { "MTC-$prcNo" }, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                    StatusBadge("$batchPassed/${batchSerials.size} PASS", if (batchPassed == batchSerials.size) BadgeTone.SUCCESS else BadgeTone.WARNING)
                                }
                                Text(first.productName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                Text(
                                    "PRC: $prcNo | Customer: ${first.customerName.ifBlank { "SELF" }} | Grade: ${first.materialGrade}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        KeyValueLine("Heat Nos (Body/Bonnet/Trim)", "${first.bodyHeatNo} / ${first.bonnetHeatNo} / ${first.trimHeatNo}")
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    ShareAndLabelService.printEn10204MtcPdf(context, company, batchSerials, linkedPrc)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("print_mtc_pdf_$prcNo")
                            ) {
                                Text("Print 3.1 MTC PDF", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    labelDialogPayloads = batchSerials.map { s ->
                                        ThermalLabelPayload(
                                            title = s.productName,
                                            code = s.serialNo,
                                            subtitle = "${s.materialGrade} | ${s.customerName.ifBlank { "GVPL" }}",
                                            heatOrBatch = "B:${s.bodyHeatNo} / BN:${s.bonnetHeatNo}",
                                            qtyOrSpec = "Hydro ${s.shellTestBar.toInt()}/${s.seatTestBar.toInt()} bar | ${s.finalResult}",
                                            dateText = s.mtcDate,
                                            footerNote = "GVPL EN 10204 3.1 VALVE TAG"
                                        )
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Print Nameplates", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    nameplatePreviewText = batchSerials.joinToString("\n\n--------------------------------\n\n") { s ->
                                        val asm = ValveLifecycleEngine.parseSerialAssemblyMeta(s.remark)
                                        ValveLifecycleEngine.buildSsNameplateText(company.companyName.ifBlank { "GVPL" }, s, asm)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("ss_nameplate_preview_$prcNo")
                            ) {
                                Text("SS Nameplate", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val msg = buildString {
                                        append("GHANSHYAM VALVES PVT LTD - EN 10204 3.1 MTC\n")
                                        append("MTC No: ${first.mtcNo}\n")
                                        append("PRC: $prcNo | SO: ${first.soNo.ifBlank { "-" }}\n")
                                        append("Product: ${first.productName} (${first.materialGrade})\n")
                                        append("Serial Range: ${batchSerials.first().serialNo} to ${batchSerials.last().serialNo} (${batchSerials.size} NOS)\n")
                                        append("Body/Bonnet Heat: ${first.bodyHeatNo} / ${first.bonnetHeatNo}\n")
                                        append("Hydro Shell/Seat: ${first.shellTestBar}/${first.seatTestBar} bar | Certified PASS: $batchPassed/${batchSerials.size}")
                                    }
                                    ShareAndLabelService.shareViaWhatsApp(context, custParty?.mobile.orEmpty(), msg)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("WhatsApp MTC", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    val body = "Dear ${first.customerName.ifBlank { "Customer" }},\n\nPlease find EN 10204 3.1 MTC summary for PRC $prcNo (${first.productName}, Grade ${first.materialGrade}).\nMTC No: ${first.mtcNo}\nSerial Numbers: ${batchSerials.joinToString(", ") { it.serialNo }}\nBody Heat: ${first.bodyHeatNo} | Bonnet Heat: ${first.bonnetHeatNo}\nHydro Test: ${first.shellTestBar} / ${first.seatTestBar} bar\n\nRegards,\nGhanshyam Valves Private Limited"
                                    ShareAndLabelService.shareViaEmail(context, custParty?.email.orEmpty(), "EN 10204 3.1 MTC ${first.mtcNo} - $prcNo", body)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Email MTC", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    val linkedDispatch = dispatches.firstOrNull {
                                        (first.dcNo.isNotBlank() && it.dispatchNo.equals(first.dcNo, true)) ||
                                            (first.prcNo.isNotBlank() && it.prcNo.equals(first.prcNo, true))
                                    }
                                    ShareAndLabelService.printCompleteQualityDossierPdf(
                                        context = context,
                                        company = company,
                                        serial = first,
                                        prc = linkedPrc,
                                        qcRecords = qcRecords,
                                        qaRecords = qaComplianceRecords,
                                        dispatch = linkedDispatch
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("print_dossier_pdf_$prcNo")
                            ) {
                                Text("Dossier PDF", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val effPrc = linkedPrc ?: PrcRecord(
                                        prcNo = prcNo,
                                        prcDate = first.mtcDate,
                                        customerName = first.customerName,
                                        soNo = first.soNo,
                                        productName = first.productName,
                                        qty = batchSerials.size.toDouble(),
                                        heatNo = first.bodyHeatNo
                                    )
                                    sf7ModalBatch = effPrc to batchSerials
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1.2f).heightIn(min = 48.dp).testTag("sf7_heatmap_btn_$prcNo")
                            ) {
                                Text("SF7 Heatmap", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    val effPrc = linkedPrc ?: PrcRecord(
                                        prcNo = prcNo,
                                        prcDate = first.mtcDate,
                                        customerName = first.customerName,
                                        soNo = first.soNo,
                                        productName = first.productName,
                                        qty = batchSerials.size.toDouble(),
                                        heatNo = first.bodyHeatNo
                                    )
                                    EnterprisePrintDossiers.printSf7JobCardDossier(context, effPrc, batchSerials, company)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sf7_card_btn_$prcNo")
                            ) {
                                Text("SF7 Card", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    EnterprisePrintDossiers.printApi598AndHeatCorrelation(context, batchSerials, qcRecords, company, prcNo)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("api598_chart_btn_$prcNo")
                            ) {
                                Text("API 598 Chart", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                items(batchSerials, key = { it.id }) { s ->
                    GvplCard(contentPadding = PaddingValues(11.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val sf7 = remember(s.id, s.remark, s.hydroResult, s.finalResult, s.packingNo, s.invoiceNo) {
                                    EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(s.serialNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    StatusBadge("SF:${sf7.sfCode}", BadgeTone.INFO)
                                    StatusBadge(sf7.warehouse.shortLabel, BadgeTone.NEUTRAL)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge("Hydro: ${s.hydroResult}", toneForResult(s.hydroResult))
                                    StatusBadge("Final: ${s.finalResult}", toneForResult(s.finalResult))
                                }
                                Text(
                                    "Heat B:${s.bodyHeatNo.ifBlank { "-" }} | BN:${s.bonnetHeatNo.ifBlank { "-" }} | T:${s.trimHeatNo.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                Text(
                                    "API 598: Shell ${s.shellTestBar} / Seat ${s.seatTestBar} / Air ${s.airTestBar} bar (${s.holdTimeSec}s) | NDT: ${s.ndtStatus}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textMeta
                                )
                            }
                            AdaptiveRowActions(
                                actions = buildList {
                                    add(
                                        ErpRowAction(
                                            id = "dossier_${s.id}",
                                            label = "Print Quality Dossier",
                                            shortLabel = "Dossier",
                                            icon = GvplIcons.PrintDoc,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.INFO,
                                            iconOnlyInline = true,
                                            testTag = "serial_dossier_${s.serialNo}",
                                            onClick = {
                                                val linkedDispatch = dispatches.firstOrNull {
                                                    (s.dcNo.isNotBlank() && it.dispatchNo.equals(s.dcNo, true)) ||
                                                        (s.prcNo.isNotBlank() && it.prcNo.equals(s.prcNo, true))
                                                }
                                                ShareAndLabelService.printCompleteQualityDossierPdf(
                                                    context = context,
                                                    company = company,
                                                    serial = s,
                                                    prc = linkedPrc,
                                                    qcRecords = qcRecords,
                                                    qaRecords = qaComplianceRecords,
                                                    dispatch = linkedDispatch
                                                )
                                            }
                                        )
                                    )
                                    if (rbac.canModifyQuality && s.finalResult != "PASS") {
                                        add(
                                            ErpRowAction(
                                                id = "pass_serial_${s.id}",
                                                label = "Pass All",
                                                shortLabel = "Pass All",
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.SUCCESS,
                                                testTag = "serial_pass_${s.serialNo}",
                                                onClick = {
                                                    viewModel.saveValveSerial(
                                                        s.copy(hydroResult = "PASS", ndtStatus = "PASS", finalResult = "PASS")
                                                    )
                                                }
                                            )
                                        )
                                    }
                                    if (rbac.canModifyQuality) {
                                        add(
                                            ErpRowAction(
                                                id = "edit_serial_${s.id}",
                                                label = "Edit Serial",
                                                shortLabel = "Edit",
                                                icon = GvplIcons.EditPen,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "edit_serial_${s.serialNo}",
                                                onClick = { editingSerial = s }
                                            )
                                        )
                                    }
                                    if (rbac.canDeleteQuality) {
                                        add(
                                            ErpRowAction(
                                                id = "del_serial_${s.id}",
                                                label = "Delete Serial",
                                                shortLabel = "Delete",
                                                icon = GvplIcons.TrashDelete,
                                                group = RowActionGroup.DELETE,
                                                tone = RowActionTone.DANGER,
                                                iconOnlyInline = true,
                                                testTag = "del_serial_${s.serialNo}",
                                                onClick = { viewModel.deleteValveSerial(s) }
                                            )
                                        )
                                    }
                                },
                                menuTag = "serial_actions_${s.serialNo}"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGenerateDialog) {
        GenerateValveSerialsDialog(
            prcs = prcs,
            onDismiss = { showGenerateDialog = false },
            onGenerate = { prc, count, bodyHeat, bonnetHeat, trimHeat, grade ->
                viewModel.generateBatchSerialsForPrc(prc, count, bodyHeat, bonnetHeat, trimHeat, grade)
                showGenerateDialog = false
            }
        )
    }

    editingSerial?.let { rec ->
        EditValveSerialDialog(
            record = rec,
            onDismiss = { editingSerial = null },
            onSave = { updated ->
                viewModel.saveValveSerial(updated)
                editingSerial = null
            }
        )
    }

    labelDialogPayloads?.let { payloads ->
        ThermalLabelQuickDialog(
            labels = payloads,
            defaultSize = ThermalLabelSize.BOX_100X50,
            onDismiss = { labelDialogPayloads = null }
        )
    }
    nameplatePreviewText?.let { text ->
        TextPreviewShareDialog(
            title = "SS Nameplate Preview",
            bodyText = text,
            onDismiss = { nameplatePreviewText = null },
            onShare = {
                ShareAndLabelService.shareViaWhatsApp(context, "", text)
                nameplatePreviewText = null
            }
        )
    }

    sf7ModalBatch?.let { (batchPrc, batchList) ->
        Sf7BatchHeatmapDialog(
            prc = batchPrc,
            serials = batchList,
            salesDocs = viewModel.allSalesDocs.collectAsStateWithLifecycle().value,
            qcRecords = qcRecords,
            qaRecords = qaComplianceRecords,
            company = company,
            isAdmin = rbac.isAdmin,
            onPrintSf7Card = { EnterprisePrintDossiers.printSf7JobCardDossier(context, batchPrc, batchList, company) },
            onPrintApi598 = { EnterprisePrintDossiers.printApi598AndHeatCorrelation(context, batchList, qcRecords, company, batchPrc.prcNo) },
            onDismiss = { sf7ModalBatch = null },
            onAdvance = { selSerials, bitIdx, res, gaugeId, gaugeValid, blastStd, dft, stamp, defect, override ->
                viewModel.advanceSerialsSf7Stage(
                    prc = batchPrc,
                    serials = selSerials,
                    targetBitIndex = bitIdx,
                    result = res,
                    gaugeId = gaugeId,
                    gaugeValidTill = gaugeValid,
                    blastingStd = blastStd,
                    paintDftMicrons = dft,
                    tpiStampNo = stamp,
                    defectReason = defect,
                    overrideReason = override
                )
                sf7ModalBatch = null
            }
        )
    }
}

private fun toneForResult(status: String): BadgeTone = when (status.uppercase()) {
    "PASS", "OK" -> BadgeTone.SUCCESS
    "FAIL", "REJECT" -> BadgeTone.DANGER
    else -> BadgeTone.WARNING
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenerateValveSerialsDialog(
    prcs: List<PrcRecord>,
    onDismiss: () -> Unit,
    onGenerate: (PrcRecord, Int, String, String, String, String) -> Unit
) {
    var selectedPrc by remember { mutableStateOf(prcs.firstOrNull()) }
    var prcExpanded by remember { mutableStateOf(false) }
    var gradeExpanded by remember { mutableStateOf(false) }
    var countText by remember(selectedPrc?.id) { mutableStateOf((selectedPrc?.qty?.toInt()?.coerceIn(1, 50) ?: 5).toString()) }
    var materialGrade by remember { mutableStateOf("ASTM A105") }
    var bodyHeat by remember(selectedPrc?.id) { mutableStateOf(selectedPrc?.heatNo?.ifBlank { selectedPrc?.batchNo ?: "" } ?: "") }
    var bonnetHeat by remember(selectedPrc?.id) { mutableStateOf(selectedPrc?.heatNo?.ifBlank { selectedPrc?.batchNo ?: "" } ?: "") }
    var trimHeat by remember { mutableStateOf("F6A-STD") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val preset = remember(materialGrade) { EnterpriseEngines.materialGradeMtcPreset(materialGrade) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Auto-Generate PRC Valve Serials", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QualityDialogErrorBanner(errorText)
                if (prcs.isEmpty()) {
                    Text("No PRC batches found. Create a PRC in Production first.")
                } else {
                    ExposedDropdownMenuBox(expanded = prcExpanded, onExpandedChange = { prcExpanded = !prcExpanded }) {
                        OutlinedTextField(
                            value = selectedPrc?.let { "${it.prcNo} - ${it.productName}" } ?: "Select PRC",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("PRC Batch") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = prcExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = prcExpanded, onDismissRequest = { prcExpanded = false }) {
                            prcs.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text("${p.prcNo} | ${p.productName} (${p.qty.toInt()} NOS)") },
                                    onClick = {
                                        selectedPrc = p
                                        prcExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = countText,
                        onValueChange = { countText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Serial Qty to Generate (1 - 200)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    ExposedDropdownMenuBox(expanded = gradeExpanded, onExpandedChange = { gradeExpanded = !gradeExpanded }) {
                        OutlinedTextField(
                            value = materialGrade,
                            onValueChange = { materialGrade = it },
                            label = { Text("Material Grade (Auto Chemical/Mech Preset)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = gradeExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = gradeExpanded, onDismissRequest = { gradeExpanded = false }) {
                            MTC_MATERIAL_GRADES.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text(g) },
                                    onClick = {
                                        materialGrade = g
                                        gradeExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = bodyHeat,
                        onValueChange = { bodyHeat = it },
                        label = { Text("Body Forging / Casting Heat No") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bonnetHeat,
                        onValueChange = { bonnetHeat = it },
                        label = { Text("Bonnet Heat No") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = trimHeat,
                        onValueChange = { trimHeat = it },
                        label = { Text("Stem / Trim Heat No") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Preset Hydro: Shell ${preset.defaultShellBar} bar / Seat ${preset.defaultSeatBar} bar\nChem: ${preset.chemical}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedPrc != null,
                onClick = {
                    val prc = selectedPrc ?: return@Button
                    val count = countText.toIntOrNull()
                    if (count == null || count !in 1..200) {
                        errorText = "Serial Qty to Generate must be between 1 and 200."
                        return@Button
                    }
                    if (materialGrade.isBlank()) {
                        errorText = "Material Grade is required."
                        return@Button
                    }
                    errorText = null
                    onGenerate(prc, count, bodyHeat.trim(), bonnetHeat.trim(), trimHeat.trim(), materialGrade.trim())
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_generate_serials_btn")
            ) {
                Text("Generate Serials")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditValveSerialDialog(
    record: ValveSerialRecord,
    onDismiss: () -> Unit,
    onSave: (ValveSerialRecord) -> Unit
) {
    var bodyHeat by remember { mutableStateOf(record.bodyHeatNo) }
    var bonnetHeat by remember { mutableStateOf(record.bonnetHeatNo) }
    var trimHeat by remember { mutableStateOf(record.trimHeatNo) }
    var shellBar by remember { mutableStateOf(record.shellTestBar.toString()) }
    var seatBar by remember { mutableStateOf(record.seatTestBar.toString()) }
    var airBar by remember { mutableStateOf(record.airTestBar.toString()) }
    var hydroResult by remember { mutableStateOf(record.hydroResult) }
    var ndtStatus by remember { mutableStateOf(record.ndtStatus) }
    var finalResult by remember { mutableStateOf(record.finalResult) }
    var dcNo by remember { mutableStateOf(record.dcNo) }
    var invoiceNo by remember { mutableStateOf(record.invoiceNo) }
    var asmMeta by remember(record.id) { mutableStateOf(ValveLifecycleEngine.parseSerialAssemblyMeta(record.remark)) }
    var errorText by remember(record.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update ${record.serialNo}", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QualityDialogErrorBanner(errorText)
                OutlinedTextField(value = bodyHeat, onValueChange = { bodyHeat = it }, label = { Text("Body Heat No") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = bonnetHeat, onValueChange = { bonnetHeat = it }, label = { Text("Bonnet Heat No") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = trimHeat, onValueChange = { trimHeat = it }, label = { Text("Trim Heat No") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = shellBar, onValueChange = { shellBar = it }, label = { Text("Shell bar") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = seatBar, onValueChange = { seatBar = it }, label = { Text("Seat bar") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = airBar, onValueChange = { airBar = it }, label = { Text("Air bar") }, modifier = Modifier.weight(1f))
                }
                FilterChipStrip(
                    options = listOf("PENDING" to "Hydro Pending", "PASS" to "Hydro PASS", "FAIL" to "Hydro FAIL"),
                    selectedKey = hydroResult,
                    onSelect = { hydroResult = it; errorText = null },
                    testTagPrefix = "edit_serial_hydro"
                )
                FilterChipStrip(
                    options = listOf("PENDING" to "NDT Pending", "PASS" to "NDT PASS", "N/A" to "NDT N/A", "FAIL" to "NDT FAIL"),
                    selectedKey = ndtStatus,
                    onSelect = { ndtStatus = it; errorText = null },
                    testTagPrefix = "edit_serial_ndt"
                )
                FilterChipStrip(
                    options = listOf("PENDING" to "Final Pending", "PASS" to "Final PASS", "FAIL" to "Final FAIL"),
                    selectedKey = finalResult,
                    onSelect = { finalResult = it; errorText = null },
                    testTagPrefix = "edit_serial_final"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dcNo, onValueChange = { dcNo = it }, label = { Text("DC No") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = invoiceNo, onValueChange = { invoiceNo = it }, label = { Text("Invoice No") }, modifier = Modifier.weight(1f))
                }
                SerialAssemblySectionPanel(
                    meta = asmMeta,
                    onChange = { asmMeta = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shellVal = if (shellBar.isBlank()) 0.0 else shellBar.toDoubleOrNull() ?: -1.0
                    val seatVal = if (seatBar.isBlank()) 0.0 else seatBar.toDoubleOrNull() ?: -1.0
                    val airVal = if (airBar.isBlank()) 0.0 else airBar.toDoubleOrNull() ?: -1.0
                    val candidate = record.copy(
                        bodyHeatNo = bodyHeat.trim(),
                        bonnetHeatNo = bonnetHeat.trim(),
                        trimHeatNo = trimHeat.trim(),
                        shellTestBar = shellVal,
                        seatTestBar = seatVal,
                        airTestBar = airVal,
                        hydroResult = hydroResult,
                        ndtStatus = ndtStatus,
                        finalResult = finalResult,
                        dcNo = dcNo.trim(),
                        invoiceNo = invoiceNo.trim(),
                        remark = ValveLifecycleEngine.mergeSerialAssemblyMeta(
                            ValveLifecycleEngine.stripSerialAssemblyMeta(record.remark),
                            asmMeta
                        )
                    )
                    val check = QualityValidation.validateValveSerialRecord(candidate)
                    if (!check.valid) {
                        errorText = check.errors.first()
                        return@Button
                    }
                    errorText = null
                    onSave(candidate)
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}
