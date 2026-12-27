package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CompanyInfo
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.QaComplianceRecord
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import com.example.data.SerialSf7AndTraceEngine
import com.example.data.StoreTxnRecord
import com.example.data.ValveLifecycleEngine
import com.example.data.ValveSerialRecord
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.components.StatusBadge
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun GrnScOffsetDialog(
    challan: OutsourceChallanRecord,
    existingStoreTxns: List<StoreTxnRecord>,
    fy: String,
    today: String,
    onDismiss: () -> Unit,
    onConfirm: (
        grnScNo: String,
        dcNo: String,
        lotHeatNo: String,
        inwardDate: String,
        processedQty: Double,
        unprocessedQty: Double,
        declaredScrapQty: Double,
        cutSampleQty: Double,
        holdInQuarantine: Boolean,
        remark: String,
        unprocessedStdQty: Double
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)
    val t = LocalGvplTheme.current
    val sco = remember(challan) { EnterpriseUpgradeEngine.parseOutsourceScoMeta(challan) }
    val alreadyReceived = remember(challan) { challan.okQty + challan.rejQty + challan.wpReturnQty }
    val initOpen = remember(challan) { (challan.challanQty - alreadyReceived).coerceAtLeast(0.0) }
    val nextNo = remember(existingStoreTxns, fy) {
        EnterpriseUpgradeEngine.buildNextMrOrMivDocNo("GRNSC", fy, existingStoreTxns.map { it.docNo })
    }

    var grnScNo by remember(challan.id) { mutableStateOf(nextNo) }
    var dcNo by remember(challan.id) { mutableStateOf(sco.dcNo.ifBlank { challan.challanNo }) }
    var lotHeatNo by remember(challan.id) { mutableStateOf(sco.lotHeatNo.ifBlank { challan.batchNo }) }
    var inwardDate by remember(challan.id) { mutableStateOf(today) }
    var processedQty by remember(challan.id) { mutableStateOf(if (initOpen > 0.0) initOpen.toString() else "0") }
    var unprocessedQty by remember(challan.id) { mutableStateOf("0") }
    var declaredScrapQty by remember(challan.id) { mutableStateOf("0") }
    var cutSampleQty by remember(challan.id) { mutableStateOf("0") }
    var unprocessedStdQty by remember(challan.id) { mutableStateOf("0") }
    var holdInQuarantine by remember(challan.id) { mutableStateOf(true) }
    var remark by remember(challan.id) { mutableStateOf("") }
    var errorText by remember(challan.id) { mutableStateOf<String?>(null) }

    val pQty = processedQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val uQty = unprocessedQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val dQty = declaredScrapQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val cQty = cutSampleQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val stdQty = unprocessedStdQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val jobAssessable = kotlin.math.round(pQty * challan.rate * 100.0) / 100.0
    val jobTotalGst = kotlin.math.round(jobAssessable * (1.0 + sco.gstPercent / 100.0) * 100.0) / 100.0

    val eval = SerialSf7AndTraceEngine.evaluateGrnScOffset(
        sentQty = challan.challanQty,
        alreadyReceivedQty = alreadyReceived,
        processedQty = pQty,
        unprocessedQty = uQty,
        declaredScrapQty = dQty,
        cutSampleQty = cQty,
        unprocessedStdQty = stdQty
    )

    ErpFormDialog(
        title = "GRN-SC 5-Bucket Offset - ${challan.challanNo}",
        confirmLabel = "Post GRN-SC",
        onDismiss = onDismiss,
        confirmEnabled = grnScNo.isNotBlank(),
        onConfirm = {
            if (!eval.ok) {
                errorText = eval.errorMessage
                return@ErpFormDialog
            }
            errorText = null
            onConfirm(
                grnScNo.trim(),
                dcNo.trim(),
                lotHeatNo.trim(),
                inwardDate.trim(),
                pQty,
                uQty,
                dQty,
                cQty,
                holdInQuarantine,
                remark.trim(),
                stdQty
            )
        }
    ) {
        if (!errorText.isNullOrBlank()) {
            Surface(
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(errorText!!, color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
            }
        }
        Text("${challan.vendorName} | ${challan.processName} | ${challan.productName}", style = MaterialTheme.typography.labelMedium, color = t.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            MetricPill("Sent", ErpFormatters.qty(challan.challanQty), modifier = Modifier.weight(1f))
            MetricPill("Offset", ErpFormatters.qty(alreadyReceived), modifier = Modifier.weight(1f))
            MetricPill("Open Bal", ErpFormatters.qty(eval.openDcBalance), modifier = Modifier.weight(1f))
            MetricPill("Remain", ErpFormatters.qty(eval.remainingDcAfterOffset), modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(grnScNo, { grnScNo = it }, "GRN-SC Doc No *", modifier = Modifier.weight(1f))
            ErpTextField(dcNo, { dcNo = it }, "Returnable DC", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(lotHeatNo, { lotHeatNo = it }, "Heat / Lot No", modifier = Modifier.weight(1f))
            ErpTextField(inwardDate, { inwardDate = it }, "Receipt Date", modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        Text("5-Bucket Conversion Accounting", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(processedQty, { processedQty = it; errorText = null }, "Processed OK", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            ErpTextField(unprocessedQty, { unprocessedQty = it; errorText = null }, "Unprocessed Ret", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(declaredScrapQty, { declaredScrapQty = it; errorText = null }, "Declared Scrap", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            ErpTextField(cutSampleQty, { cutSampleQty = it; errorText = null }, "Cut Sample", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        ErpTextField(unprocessedStdQty, { unprocessedStdQty = it; errorText = null }, "Unprocessed Std Material (RAW Return)", keyboardType = KeyboardType.Decimal)
        Surface(
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "SAC ${sco.sacCode.ifBlank { "998821" }} | Job Rate ${ErpFormatters.inr(challan.rate)} | Assessable ${ErpFormatters.inr(jobAssessable)} | +GST ${sco.gstPercent.toInt()}% = ${ErpFormatters.inr(jobTotalGst)}",
                style = MaterialTheme.typography.labelSmall,
                color = t.textSecondary,
                modifier = Modifier.padding(8.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { holdInQuarantine = !holdInQuarantine },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Route Processed Qty to QUARANTINE (IQC Hold)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = holdInQuarantine, onCheckedChange = { holdInQuarantine = it })
        }
        ErpTextField(remark, { remark = it }, "GRN-SC Remarks", singleLine = false, minLines = 2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Sf7BatchHeatmapDialog(
    prc: PrcRecord,
    serials: List<ValveSerialRecord>,
    salesDocs: List<SalesDocRecord>,
    qcRecords: List<QcRecord>,
    qaRecords: List<QaComplianceRecord>,
    company: CompanyInfo,
    isAdmin: Boolean,
    onPrintSf7Card: () -> Unit,
    onPrintApi598: () -> Unit,
    onDismiss: () -> Unit,
    onAdvance: (
        selectedSerials: List<ValveSerialRecord>,
        targetBitIndex: Int,
        result: String,
        gaugeId: String,
        gaugeValidTill: String,
        blastingStd: String,
        paintDftMicrons: Double,
        tpiStampNo: String,
        defectReason: String,
        overrideReason: String
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)
    val t = LocalGvplTheme.current
    var selectedIds by remember(prc.id, serials.size) {
        mutableStateOf(serials.filter { it.finalResult != "PASS" }.map { it.id }.toSet())
    }
    var targetBitIndex by remember(prc.id) { mutableIntStateOf(1) }
    var result by remember(prc.id) { mutableStateOf("PASS") }
    var gaugeId by remember(prc.id) { mutableStateOf("") }
    var gaugeValidTill by remember(prc.id) { mutableStateOf("") }
    var blastingStd by remember(prc.id) { mutableStateOf("Sa 2.5") }
    var paintDft by remember(prc.id) { mutableStateOf("150") }
    var tpiStampNo by remember(prc.id) { mutableStateOf("") }
    var defectReason by remember(prc.id) { mutableStateOf("") }
    var overrideReason by remember(prc.id) { mutableStateOf("") }
    var errorText by remember(prc.id) { mutableStateOf<String?>(null) }

    val selectedSerials = remember(serials, selectedIds) { serials.filter { it.id in selectedIds } }
    val targetStage = SerialSf7AndTraceEngine.SF7_STAGE_DEFS.getOrElse(targetBitIndex) { SerialSf7AndTraceEngine.SF7_STAGE_DEFS[1] }

    val gateBlockers = remember(selectedSerials, targetBitIndex, salesDocs, qcRecords, qaRecords) {
        selectedSerials.flatMap { s ->
            SerialSf7AndTraceEngine.evaluateSerialStageGate(s, targetBitIndex, salesDocs, qcRecords, qaRecords).blockers
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("7-Bit SF-Code Serial Tracker", fontWeight = FontWeight.Bold)
                Text("${prc.prcNo} | ${prc.productName} (${serials.size} serials)", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!errorText.isNullOrBlank()) {
                    Surface(
                        color = t.dangerBg,
                        border = BorderStroke(1.dp, t.dangerBorder),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(errorText!!, color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onPrintSf7Card, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("SF7 Job Card", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onPrintApi598, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("API 598 Chart", style = MaterialTheme.typography.labelSmall)
                    }
                }

                val unitCostRollup = remember(prc) {
                    if (prc.qty > 0.0 && prc.orderValue > 0.0) kotlin.math.round((prc.orderValue / prc.qty) * 100.0) / 100.0 else 0.0
                }
                if (unitCostRollup > 0.0) {
                    StatusBadge("Unit Cost: ${ErpFormatters.inr(unitCostRollup)} / PC", BadgeTone.INFO)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { selectedIds = serials.map { it.id }.toSet() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("All") }
                    TextButton(
                        onClick = { selectedIds = serials.filter { it.finalResult != "PASS" }.map { it.id }.toSet() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Pending") }
                    TextButton(
                        onClick = {
                            selectedIds = serials.filter {
                                it.finalResult == "PASS" && EnterpriseUpgradeEngine.inferSf7FromSerial(it).sfCode == "1111111"
                            }.map { it.id }.toSet()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Self-Cert") }
                    TextButton(
                        onClick = { selectedIds = emptySet() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Clear") }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    serials.forEach { s ->
                        val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                        val doneCount = SerialSf7AndTraceEngine.completedStagesFromSfCode(sf7.sfCode)
                        val checked = s.id in selectedIds
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (checked) t.accentContainer else t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.clickable {
                                selectedIds = if (checked) selectedIds - s.id else selectedIds + s.id
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { ck -> selectedIds = if (ck) selectedIds + s.id else selectedIds - s.id }
                                )
                                Text(s.serialNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold)
                                Text(sf7.sfCode, style = MonoCodeStyle, color = t.accentPrimary)
                                StatusBadge(sf7.warehouse.shortLabel, BadgeTone.INFO)
                                SerialSf7AndTraceEngine.SF7_STAGE_DEFS.forEachIndexed { idx, st ->
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                if (idx < doneCount) t.successBg else t.headerSurface,
                                                RoundedCornerShape(4.dp)
                                            )
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            st.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (idx < doneCount) t.successInk else t.textMeta
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Target Stage Bit (${selectedSerials.size} selected)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SerialSf7AndTraceEngine.SF7_STAGE_DEFS.drop(1).forEach { st ->
                        FilterChip(
                            selected = targetBitIndex == st.bitIndex,
                            onClick = { targetBitIndex = st.bitIndex; errorText = null },
                            label = { Text("${st.shortLabel} (${st.sfCode})") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ErpDropdownField("Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it }, modifier = Modifier.weight(1f))
                    ErpDropdownField("Blasting", blastingStd, ValveLifecycleEngine.BLASTING_STANDARDS, { blastingStd = it }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ErpTextField(gaugeId, { gaugeId = it }, "Cal. Gauge ID", modifier = Modifier.weight(1f))
                    ErpTextField(gaugeValidTill, { gaugeValidTill = it }, "Cal. Valid Till", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ErpTextField(paintDft, { paintDft = it }, "Paint DFT (um)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(tpiStampNo, { tpiStampNo = it }, "TPI Stamp No", modifier = Modifier.weight(1f))
                }
                ErpTextField(defectReason, { defectReason = it }, "Inspection / Defect Observation")

                if (result == "PASS" && gateBlockers.isNotEmpty()) {
                    Surface(
                        color = t.dangerBg,
                        border = BorderStroke(1.dp, t.dangerBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Compliance Gate Blocked (${gateBlockers.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.dangerInk)
                            gateBlockers.take(3).forEach { b ->
                                Text("- $b", style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                            }
                            if (isAdmin) {
                                ErpTextField(overrideReason, { overrideReason = it }, "Admin Override Reason (Logged)")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedSerials.isEmpty()) {
                        errorText = "Select at least one valve serial number."
                        return@Button
                    }
                    if (result == "PASS" && gateBlockers.isNotEmpty() && (!isAdmin || overrideReason.isBlank())) {
                        errorText = if (isAdmin) "Enter Admin Override Reason or resolve blockers." else gateBlockers.first()
                        return@Button
                    }
                    errorText = null
                    onAdvance(
                        selectedSerials,
                        targetBitIndex,
                        result,
                        gaugeId.trim(),
                        gaugeValidTill.trim(),
                        blastingStd,
                        paintDft.toDoubleOrNull() ?: 0.0,
                        tpiStampNo.trim(),
                        defectReason.trim(),
                        overrideReason.trim()
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("sf7_confirm_advance_btn")
            ) {
                Text("Advance ${selectedSerials.size} (${targetStage.shortLabel})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
        }
    )
}
