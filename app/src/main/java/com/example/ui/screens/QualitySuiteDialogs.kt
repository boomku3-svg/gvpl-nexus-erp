package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BomDefinitionRecord
import com.example.data.CmmDimensionalCheckMeta
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpValidation
import com.example.data.GvplQualityCatalog
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.data.OutsourceChallanRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.QcParameterRow
import com.example.data.QcRecord
import com.example.data.QualityDetails
import com.example.data.QualityValidation
import com.example.data.StoreTxnRecord
import com.example.data.ComplianceGateResult
import com.example.data.ValveLifecycleEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
private fun CmmDimensionalAndNcrPanel(
    title: String,
    meta: CmmDimensionalCheckMeta,
    hasRejections: Boolean,
    showBenchAndGauge: Boolean,
    onChange: (CmmDimensionalCheckMeta) -> Unit
) {
    val t = LocalGvplTheme.current
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = t.headerSurface,
        border = BorderStroke(1.dp, if (!meta.tolerancePass) t.dangerBorder else t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.textPrimary)
                    Text(
                        "${if (meta.tolerancePass) "Tolerance PASS" else "Tolerance FAIL"} • Bench: ${meta.testBenchStation}${if (meta.defectDisposition != "NONE") " • NCR: ${meta.defectDisposition}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!meta.tolerancePass) t.dangerInk else t.textSecondary
                    )
                }
                StatusBadge(if (expanded) "HIDE" else "OPEN", if (meta.tolerancePass) BadgeTone.INFO else BadgeTone.DANGER)
            }
            if (expanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(meta.flangeOdMm, { onChange(meta.copy(flangeOdMm = it)) }, "Flange OD (mm)", modifier = Modifier.weight(1f))
                    ErpTextField(meta.pcdMm, { onChange(meta.copy(pcdMm = it)) }, "PCD (mm)", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(meta.boreIdMm, { onChange(meta.copy(boreIdMm = it)) }, "Bore ID (mm)", modifier = Modifier.weight(1f))
                    ErpTextField(meta.faceToFaceMm, { onChange(meta.copy(faceToFaceMm = it)) }, "Face-to-Face (mm)", modifier = Modifier.weight(1f))
                }
                ErpTextField(meta.surfaceFinishRa, { onChange(meta.copy(surfaceFinishRa = it)) }, "Surface Finish Ra (um)")
                if (showBenchAndGauge) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpDropdownField(
                            label = "Test Bench Station",
                            selectedValue = meta.testBenchStation,
                            options = listOf("Station-1 (API 598)", "Station-2 (Hydro/Pneumatic)", "CMM-Bridge-01", "Custom Bench"),
                            onSelect = { onChange(meta.copy(testBenchStation = it)) },
                            modifier = Modifier.weight(1f)
                        )
                        ErpDropdownField(
                            label = "Gauge Cal Status",
                            selectedValue = meta.gaugeCalStatus,
                            options = listOf("VALID", "DUE_SOON", "CALIBRATION_HOLD"),
                            onSelect = { onChange(meta.copy(gaugeCalStatus = it)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onChange(meta.copy(tolerancePass = !meta.tolerancePass)) },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CMM Dimensional Tolerance PASS", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = meta.tolerancePass, onCheckedChange = { onChange(meta.copy(tolerancePass = it)) })
                }
                if (hasRejections || !meta.tolerancePass || meta.defectDisposition != "NONE") {
                    ErpDropdownField(
                        label = "Defect / NCR Disposition",
                        selectedValue = meta.defectDisposition,
                        options = listOf("NONE", "REWORK", "SCRAP", "USE_AS_IS"),
                        onSelect = { onChange(meta.copy(defectDisposition = it)) }
                    )
                }
            }
        }
    }
}

@Composable
fun InwardQcInspectDialog(
    grn: StoreTxnRecord,
    existingInwardQc: QcRecord? = null,
    isAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onComplete: (okQty: Double, rejectQty: Double, shortQty: Double, location: String, remark: String, adminOverride: Boolean, extraDetails: QualityDetails?, cmmMeta: CmmDimensionalCheckMeta?) -> Unit
) {
    val t = LocalGvplTheme.current
    val stUpper = grn.status.uppercase()
    val isLocked = stUpper == "VERIFIED" || stUpper == "COMPLETED" || stUpper == "QC_DONE" || stUpper == "INSPECTED"
    val existingDet = remember(existingInwardQc?.id) { existingInwardQc?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }
    var pendingOverrideValues by remember(grn.id) { mutableStateOf<List<Double>?>(null) }
    var okQtyText by remember(grn.id, existingInwardQc?.id) {
        val initOk = if (isLocked && existingInwardQc != null) existingInwardQc.acceptedQty
        else grn.acceptedQty.takeIf { it > 0.0 } ?: grn.qty
        mutableStateOf(initOk.toString())
    }
    var rejectQtyText by remember(grn.id, existingInwardQc?.id) {
        val initRej = if (isLocked && existingInwardQc != null) existingInwardQc.rejectedQty
        else grn.rejectedQty.takeIf { it > 0.0 } ?: 0.0
        mutableStateOf(initRej.toString())
    }
    var shortQtyText by remember(grn.id, existingInwardQc?.id) {
        val initSh = if (isLocked && existingDet != null) existingDet.shortQty else grn.missedQty.coerceAtLeast(0.0)
        mutableStateOf(initSh.toString())
    }
    var location by remember(grn.id, existingInwardQc?.id) {
        mutableStateOf(
            existingDet?.location?.ifBlank { null }
                ?: grn.rack.ifBlank { grn.location.ifBlank { "RM A-1" } }
        )
    }
    var remark by remember(grn.id, existingInwardQc?.id) {
        mutableStateOf(existingInwardQc?.remarks?.ifBlank { grn.remark } ?: grn.remark)
    }
    var lifecycleDetails by remember(grn.id, existingInwardQc?.id) {
        mutableStateOf(existingDet ?: QualityDetails())
    }
    var cmmMeta by remember(grn.id, existingInwardQc?.id) {
        mutableStateOf(EnterpriseUpgradeEngine.parseCmmCheckMeta(existingInwardQc?.detailsJson))
    }
    var pendingMtcGate by remember(grn.id) { mutableStateOf<ComplianceGateResult?>(null) }
    var errorText by remember(grn.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (isLocked) "Admin Override Inward QC — ${grn.docNo}" else "Inward QC Inspection — ${grn.docNo}",
        confirmLabel = if (isLocked) "Override Inward QC" else "Complete Inward QC",
        onDismiss = onDismiss,
        confirmEnabled = !isLocked || isAdmin,
        onConfirm = {
            val ok = if (okQtyText.isBlank()) 0.0 else okQtyText.toDoubleOrNull() ?: -1.0
            val rej = if (rejectQtyText.isBlank()) 0.0 else rejectQtyText.toDoubleOrNull() ?: -1.0
            val sh = if (shortQtyText.isBlank()) 0.0 else shortQtyText.toDoubleOrNull() ?: -1.0
            val check = QualityValidation.validateExactQtyBreakdown(
                parts = listOf("Ok Qty" to ok, "Reject Qty" to rej, "Short Qty" to sh),
                expectedQty = grn.qty,
                expectedLabel = "GRN Qty"
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            if (isLocked) {
                pendingOverrideValues = listOf(ok, rej, sh)
            } else {
                val res = when {
                    rej > 0.0 && ok <= 0.0 -> "FAIL"
                    rej > 0.0 || sh > 0.0 -> "HOLD"
                    else -> "PASS"
                }
                val hasMeta = lifecycleDetails.mtcType.isNotBlank() || lifecycleDetails.inspectionAgency.isNotBlank() || lifecycleDetails.foundryName.isNotBlank() || lifecycleDetails.ibrFormRef.isNotBlank()
                if (res == "PASS" && hasMeta) {
                    val gate = ValveLifecycleEngine.evaluateInwardMtcGate(
                        mtcVerified = lifecycleDetails.mtcVerified,
                        foundryName = lifecycleDetails.foundryName,
                        inspectionAgency = lifecycleDetails.inspectionAgency,
                        ibrFormRef = lifecycleDetails.ibrFormRef,
                        ibrStampVerified = lifecycleDetails.ibrStampVerified,
                        result = res
                    )
                    if (!gate.allowed) {
                        pendingMtcGate = gate
                        return@ErpFormDialog
                    }
                }
                onComplete(ok, rej, sh, location, remark, false, lifecycleDetails, cmmMeta)
            }
        }
    ) {
        QualityDialogErrorBanner(errorText)
        if (isLocked) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (isAdmin) {
                        "GRN ${grn.docNo} is already verified. Admin Override updates the IQC record and adjusts only net stock delta (logged as ADMIN_OVERRIDE)."
                    } else {
                        "Inward QC is completed and locked. Only GVPL Admin can override."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = t.dangerInk,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(grn.itemName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text(
                    "Party: ${grn.partyName} | PO: ${grn.poNo.ifBlank { "-" }} | Received: ${ErpFormatters.qty(grn.qty)} ${grn.uom}",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(okQtyText, { okQtyText = it; errorText = null }, "Ok Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejectQtyText, { rejectQtyText = it; errorText = null }, "Reject Qty", modifier = Modifier.weight(1f))
            ErpTextField(shortQtyText, { shortQtyText = it; errorText = null }, "Short Qty", modifier = Modifier.weight(1f))
        }
        val liveOk = if (okQtyText.isBlank()) 0.0 else okQtyText.toDoubleOrNull() ?: -1.0
        val liveRej = if (rejectQtyText.isBlank()) 0.0 else rejectQtyText.toDoubleOrNull() ?: -1.0
        val liveSh = if (shortQtyText.isBlank()) 0.0 else shortQtyText.toDoubleOrNull() ?: -1.0
        val liveCheck = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Ok Qty" to liveOk, "Reject Qty" to liveRej, "Short Qty" to liveSh),
            expectedQty = grn.qty,
            expectedLabel = "GRN Qty"
        )
        val liveSum = QualityValidation.roundQty(
            listOf(liveOk, liveRej, liveSh).sumOf { if (it.isFinite() && it >= 0.0) it else 0.0 }
        )
        val liveDiff = QualityValidation.roundQty(grn.qty - liveSum)
        Text(
            text = "Checked Total: ${ErpFormatters.qty(liveSum)} / GRN ${ErpFormatters.qty(grn.qty)} | Diff: ${ErpFormatters.qty(liveDiff)} ${grn.uom}",
            style = MaterialTheme.typography.labelSmall,
            color = if (liveCheck.valid) t.successInk else t.dangerInk
        )
        ErpTextField(location, { location = it }, "Store Location / Rack")
        InwardMtcComplianceSection(
            details = lifecycleDetails,
            onChange = { lifecycleDetails = it }
        )
        CmmDimensionalAndNcrPanel(
            title = "Incoming Dimensional Check & NCR Disposition",
            meta = cmmMeta,
            hasRejections = (rejectQtyText.toDoubleOrNull() ?: 0.0) > 0.0,
            showBenchAndGauge = false,
            onChange = { cmmMeta = it }
        )
        ErpTextField(remark, { remark = it }, "QC Inspection Remark", singleLine = false, minLines = 2)
    }
    pendingOverrideValues?.let { vals ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingOverrideValues = null },
            title = { Text("Confirm Admin Inward QC Override?") },
            text = { Text("Update completed Inward QC for ${grn.docNo} with net stock delta only? This action is logged in the Audit Trail.") },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        pendingOverrideValues = null
                        onComplete(vals[0], vals[1], vals[2], location, remark, true, lifecycleDetails, cmmMeta)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Confirm Override") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingOverrideValues = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
    pendingMtcGate?.let { gate ->
        ComplianceGateDialog(
            title = "Inward MTC / IBR Compliance Gate",
            gate = gate,
            isAdmin = isAdmin,
            onDismiss = { pendingMtcGate = null },
            onConfirmOverride = { reason ->
                pendingMtcGate = null
                val ok = if (okQtyText.isBlank()) 0.0 else okQtyText.toDoubleOrNull() ?: 0.0
                val rej = if (rejectQtyText.isBlank()) 0.0 else rejectQtyText.toDoubleOrNull() ?: 0.0
                val sh = if (shortQtyText.isBlank()) 0.0 else shortQtyText.toDoubleOrNull() ?: 0.0
                onComplete(
                    ok, rej, sh, location,
                    listOf(remark.trim(), "MTC ADMIN OVERRIDE: $reason").filter { it.isNotBlank() }.joinToString(" | "),
                    false,
                    lifecycleDetails.copy(adminOverrideReason = reason),
                    cmmMeta
                )
            }
        )
    }
}

@Composable
fun TpQcCreateDialog(
    nextChallanNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    parties: List<PartyRecord>,
    editing: QcRecord? = null,
    existingQcRecords: List<QcRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val initDet = remember(editing?.id) { editing?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }
    var challanNo by remember(editing?.id) { mutableStateOf(editing?.reportNo?.ifBlank { nextChallanNo } ?: nextChallanNo) }
    var inspDate by remember(editing?.id) { mutableStateOf(editing?.inspectionDate?.ifBlank { today } ?: today) }
    var agencyName by remember(editing?.id) { mutableStateOf(editing?.partyName?.ifBlank { initDet?.agencyName.orEmpty() } ?: "") }
    var inspectionType by remember(editing?.id) { mutableStateOf(editing?.standardSpec?.ifBlank { "Inward Material" } ?: "Inward Material") }
    var testType by remember(editing?.id) { mutableStateOf(initDet?.testType?.ifBlank { editing?.testMethod.orEmpty() } ?: GvplQualityCatalog.TP_TEST_TYPES.first()) }
    var itemName by remember(editing?.id) { mutableStateOf(editing?.productName.orEmpty()) }
    var sampleQtyText by remember(editing?.id) { mutableStateOf(editing?.samplingQty?.takeIf { it > 0.0 }?.toString() ?: "1") }
    var acceptedQtyText by remember(editing?.id) { mutableStateOf(editing?.acceptedQty?.takeIf { it > 0.0 }?.toString() ?: "0") }
    var rejectedQtyText by remember(editing?.id) { mutableStateOf(editing?.rejectedQty?.takeIf { it > 0.0 }?.toString() ?: "0") }
    var subStatus by remember(editing?.id) { mutableStateOf(editing?.subStatus?.ifBlank { "PENDING" } ?: "PENDING") }
    var result by remember(editing?.id) { mutableStateOf(editing?.result?.ifBlank { "PENDING" } ?: "PENDING") }
    var batchNo by remember(editing?.id) { mutableStateOf(editing?.batchNo.orEmpty()) }
    var remark by remember(editing?.id) { mutableStateOf(editing?.remarks.orEmpty()) }
    var errorText by remember(editing?.id) { mutableStateOf<String?>(null) }

    val agencyOptions = remember(parties) {
        parties.map { SearchableOption(it.companyName, it.companyName, "${it.partyType} • ${it.city}") }
    }
    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(it.itemName, it.itemName, "${it.itemCode} • ${it.materialGrade}", "${ErpFormatters.qty(it.stockQty)} ${it.uom}")
        }
    }

    ErpFormDialog(
        title = if (editing == null) "Send to Third-Party QC (T.P. QC)" else "Edit T.P. QC — ${editing.reportNo}",
        confirmLabel = if (editing == null) "Create T.P. QC" else "Update T.P. QC",
        onDismiss = onDismiss,
        onConfirm = {
            val qty = sampleQtyText.toDoubleOrNull() ?: 0.0
            val acc = if (subStatus == "COMPLETED") (acceptedQtyText.toDoubleOrNull() ?: 0.0) else null
            val rej = if (subStatus == "COMPLETED") (rejectedQtyText.toDoubleOrNull() ?: 0.0) else null
            val check = QualityValidation.validateTpQcRecord(
                reportNo = challanNo,
                inspectionDate = inspDate,
                productName = itemName,
                agencyName = agencyName,
                challanNo = challanNo,
                samplingQty = qty,
                acceptedQty = acc,
                rejectedQty = rej,
                existingQcRecords = existingQcRecords,
                editingId = editing?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            val det = (initDet ?: QualityDetails()).copy(
                challanNo = challanNo.trim(),
                agencyName = agencyName.trim(),
                testType = testType.trim(),
                valSinceMin = initDet?.valSinceMin?.ifBlank { "0 min" } ?: "0 min"
            )
            onSave(
                (editing ?: QcRecord()).copy(
                    reportNo = challanNo.trim(),
                    inspectionDate = inspDate.trim().ifBlank { today },
                    batchNo = batchNo.trim(),
                    productName = itemName.trim(),
                    testCategory = "TP_QC",
                    testMethod = testType.trim(),
                    standardSpec = inspectionType,
                    inspectedQty = qty,
                    samplingQty = qty,
                    acceptedQty = acc ?: (editing?.acceptedQty ?: 0.0),
                    rejectedQty = rej ?: (editing?.rejectedQty ?: 0.0),
                    result = if (subStatus == "COMPLETED" && result == "PENDING") "PASS" else result,
                    remarks = remark.trim(),
                    qcModule = "TP_QC",
                    subStatus = subStatus,
                    refDocNo = challanNo.trim(),
                    partyName = agencyName.trim(),
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(challanNo, { challanNo = it; errorText = null }, "Challan / Report No. *", modifier = Modifier.weight(1f))
            ErpTextField(inspDate, { inspDate = it; errorText = null }, "Date *", modifier = Modifier.weight(0.9f))
        }
        ErpSearchableDropdownField("Name of Agency *", agencyName, agencyOptions, { agencyName = it; errorText = null }, allowCustom = true)
        ErpDropdownField("Inspection Type", inspectionType, listOf("Inward Material", "In-Process Sample", "Final Valve Witness"), { inspectionType = it })
        ErpDropdownField("Test Type", testType, GvplQualityCatalog.TP_TEST_TYPES, { testType = it })
        ErpSearchableDropdownField("Item Name *", itemName, itemOptions, { itemName = it; errorText = null }, allowCustom = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(sampleQtyText, { sampleQtyText = it; errorText = null }, "Sample Qty *", modifier = Modifier.weight(1f))
            ErpTextField(batchNo, { batchNo = it }, "Batch / Heat No", modifier = Modifier.weight(1f))
        }
        if (editing != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField("Status", subStatus, listOf("PENDING", "COMPLETED"), { subStatus = it }, modifier = Modifier.weight(1f))
                ErpDropdownField("Result", result, listOf("PENDING", "PASS", "FAIL", "HOLD"), { result = it }, modifier = Modifier.weight(1f))
            }
            if (subStatus == "COMPLETED") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(acceptedQtyText, { acceptedQtyText = it; errorText = null }, "Accepted Qty", modifier = Modifier.weight(1f))
                    ErpTextField(rejectedQtyText, { rejectedQtyText = it; errorText = null }, "Rejected Qty", modifier = Modifier.weight(1f))
                }
            }
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun RejectionReviewDialog(
    sourceType: String, // MANUFACTURING | GRN | MANUAL
    refNoInitial: String,
    productInitial: String,
    processInitial: String,
    pendingQtyInitial: Double,
    nextReportNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    machines: List<ConfigMasterRecord>,
    employees: List<EmployeeRecord>,
    inspectorName: String,
    onDismiss: () -> Unit,
    onSave: (QcRecord, Boolean) -> Unit,
    sourceDocId: String = "",
    partyNameInitial: String = "",
    existingQc: QcRecord? = null,
    existingReviews: List<QcRecord> = emptyList(),
    maxAvailableQty: Double = if (existingQc == null && sourceType != "MANUAL") pendingQtyInitial else 0.0,
    isAdmin: Boolean = false
) {
    val initDet = remember(existingQc) { existingQc?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }
    val isOverrideEdit = existingQc != null
    var pendingOverrideRecord by remember(existingQc?.id) { mutableStateOf<QcRecord?>(null) }
    var refNo by remember(existingQc?.id) { mutableStateOf(existingQc?.refDocNo?.ifBlank { refNoInitial } ?: refNoInitial) }
    var productName by remember(existingQc?.id) { mutableStateOf(existingQc?.productName?.ifBlank { productInitial } ?: productInitial) }
    var processName by remember(existingQc?.id) { mutableStateOf(existingQc?.processName?.ifBlank { processInitial } ?: processInitial) }
    var decision by remember(existingQc?.id) { mutableStateOf(existingQc?.decision?.ifBlank { GvplQualityCatalog.REJECTION_DECISIONS.first() } ?: GvplQualityCatalog.REJECTION_DECISIONS.first()) }
    var reviewedQtyText by remember(existingQc?.id) { mutableStateOf(existingQc?.inspectedQty?.toString() ?: if (pendingQtyInitial > 0) pendingQtyInitial.toString() else "1") }
    var rejFound by remember(existingQc?.id) { mutableStateOf(initDet?.rejFound?.ifBlank { "Visual / Dimensional" } ?: "Visual / Dimensional") }
    var rejBelongsTo by remember(existingQc?.id) { mutableStateOf(initDet?.rejBelongsTo?.ifBlank { GvplQualityCatalog.REJECTION_BELONGS_TO.first() } ?: GvplQualityCatalog.REJECTION_BELONGS_TO.first()) }
    var machineName by remember(existingQc?.id) { mutableStateOf(existingQc?.machineName.orEmpty()) }
    var operatorName by remember(existingQc?.id) { mutableStateOf(existingQc?.operatorName.orEmpty()) }
    var note by remember(existingQc?.id) { mutableStateOf(existingQc?.remarks.orEmpty()) }
    var errorText by remember(existingQc?.id) { mutableStateOf<String?>(null) }

    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map { SearchableOption(it.itemName, it.itemName, it.itemCode, it.uom) }
    }
    val machineOptions = remember(machines) {
        machines.map { SearchableOption(it.name, it.name, it.code) }
    }
    val empOptions = remember(employees) {
        employees.map { SearchableOption(it.name, it.name, "${it.empCode} • ${it.department}") }
    }

    val isLockedConsequence = existingQc != null && !isAdmin
    ErpFormDialog(
        title = if (isOverrideEdit) (if (isAdmin) "Admin Override Rejection — ${existingQc.reportNo}" else "Reviewed Rejection — ${existingQc.reportNo}") else "Rejection Review ($sourceType)",
        confirmLabel = if (isOverrideEdit) (if (isAdmin) "Admin Override & Save" else "Locked") else "Save Decision",
        onDismiss = onDismiss,
        confirmEnabled = !isLockedConsequence,
        onConfirm = {
            if (isLockedConsequence) {
                errorText = "Reviewed rejections are locked. Only Workspace Admin can override completed Rejection Reviews."
                return@ErpFormDialog
            }
            val qty = reviewedQtyText.toDoubleOrNull() ?: 0.0
            val reportNoToUse = existingQc?.reportNo?.ifBlank { nextReportNo } ?: nextReportNo
            val reviewDateToUse = existingQc?.inspectionDate?.ifBlank { today } ?: today
            val check = QualityValidation.validateRejectionReview(
                reportNo = reportNoToUse,
                reviewDate = reviewDateToUse,
                productName = productName,
                decision = decision,
                reviewQty = qty,
                maxAvailableQty = maxAvailableQty,
                existingReviews = existingReviews,
                editingId = existingQc?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            val isPass = decision.startsWith("Accept", ignoreCase = true)
            val det = QualityDetails(
                sourceType = initDet?.sourceType?.ifBlank { sourceType } ?: sourceType,
                sourceDocId = initDet?.sourceDocId?.ifBlank { sourceDocId.trim() } ?: sourceDocId.trim(),
                rejFound = rejFound.trim(),
                rejBelongsTo = rejBelongsTo.trim()
            )
            val built = QcRecord(
                id = existingQc?.id.orEmpty(),
                reportNo = reportNoToUse,
                inspectionDate = reviewDateToUse,
                prcNo = if (sourceType == "MANUFACTURING") refNo.trim() else "",
                productName = productName.trim(),
                testCategory = "REJECTION_REVIEW",
                testMethod = sourceType,
                inspectedQty = qty,
                acceptedQty = if (isPass) qty else 0.0,
                rejectedQty = if (isPass) 0.0 else qty,
                inspectorName = inspectorName,
                result = if (isPass) "PASS" else "FAIL",
                remarks = note.trim(),
                qcModule = "REJECTION_REVIEW",
                subStatus = "REVIEWED",
                refDocNo = refNo.trim().ifBlank { nextReportNo },
                partyName = partyNameInitial.trim(),
                processName = processName.trim(),
                machineName = machineName.trim(),
                operatorName = operatorName.trim(),
                decision = decision,
                detailsJson = GvplQualityCatalog.serializeDetails(det),
                consequenceApplied = existingQc?.consequenceApplied ?: false
            )
            if (isOverrideEdit) {
                pendingOverrideRecord = built
            } else {
                onSave(built, false)
            }
        }
    ) {
        QualityDialogErrorBanner(errorText)
        if (isLockedConsequence) {
            StatusBadge("Rejection Review Locked (Read-Only)", BadgeTone.NEUTRAL)
        } else if (isOverrideEdit) {
            StatusBadge("Admin Override Mode — Downstream Entry Not Duplicated", BadgeTone.WARNING)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(refNo, { refNo = it }, if (sourceType == "GRN") "GRN No." else "PRC / Ref No.", modifier = Modifier.weight(1f))
            ErpTextField(reviewedQtyText, { reviewedQtyText = it; errorText = null }, "Reviewed Qty *", modifier = Modifier.weight(0.9f))
        }
        ErpSearchableDropdownField("Product / Item *", productName, itemOptions, { productName = it; errorText = null }, allowCustom = true)
        ErpDropdownField("Decision *", decision, GvplQualityCatalog.REJECTION_DECISIONS, { decision = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(rejFound, { rejFound = it }, "Rej/Rw Found", modifier = Modifier.weight(1f))
            ErpDropdownField("Belongs To", rejBelongsTo, GvplQualityCatalog.REJECTION_BELONGS_TO, { rejBelongsTo = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField("Machine", machineName, machineOptions, { machineName = it }, allowCustom = true, modifier = Modifier.weight(1f))
            ErpSearchableDropdownField("Operator", operatorName, empOptions, { operatorName = it }, allowCustom = true, modifier = Modifier.weight(1f))
        }
        ErpTextField(processName, { processName = it }, "Process / Stage")
        ErpTextField(note, { note = it }, "Review Note", singleLine = false, minLines = 2)
    }

    pendingOverrideRecord?.let { ov ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingOverrideRecord = null },
            title = { Text("Confirm Admin Rejection Review Override?") },
            text = {
                Text(
                    if (existingQc?.consequenceApplied == true) {
                        "Rejection Review ${ov.reportNo} is completed and locked. Overriding updates review fields and records an ADMIN_OVERRIDE audit log without duplicating downstream Rework/Scrap/RTV actions."
                    } else {
                        "Override Rejection Review ${ov.reportNo} and execute downstream consequence? This action is logged in the Audit Trail."
                    }
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        pendingOverrideRecord = null
                        onSave(ov, true)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Confirm Override") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingOverrideRecord = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun SarIprInspectionDialog(
    inspectionType: String, // "SAR" or "IPR"
    prc: PrcRecord?,
    nextReportNo: String,
    today: String,
    employees: List<EmployeeRecord>,
    machines: List<ConfigMasterRecord>,
    gauges: List<ConfigMasterRecord>,
    itemsList: List<ItemRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    inspectorName: String,
    editing: QcRecord? = null,
    existingQcRecords: List<QcRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val effType = editing?.let { GvplQualityCatalog.effectiveModule(it) }?.takeIf { it == "SAR" || it == "IPR" } ?: inspectionType
    val refPrcNo = prc?.prcNo ?: editing?.prcNo.orEmpty()
    val refProduct = prc?.productName ?: editing?.productName.orEmpty()
    val refBatch = prc?.batchNo ?: editing?.batchNo.orEmpty()
    val refHeat = prc?.heatNo ?: editing?.heatNo.orEmpty()
    val refCustomer = prc?.customerName ?: editing?.customerName.orEmpty()
    val initDet = remember(editing?.id) { editing?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }

    var inspDate by remember(editing?.id) { mutableStateOf(editing?.inspectionDate?.ifBlank { today } ?: today) }
    var inspTime by remember(editing?.id) { mutableStateOf(editing?.inspectionTime?.ifBlank { "10:00" } ?: "10:00") }
    var processName by remember(editing?.id) { mutableStateOf(editing?.processName?.ifBlank { prc?.currentStage ?: "Cutting" } ?: prc?.currentStage?.ifBlank { "Cutting" } ?: "Cutting") }
    var operatorName by remember(editing?.id) { mutableStateOf(editing?.operatorName.orEmpty()) }
    var machineName by remember(editing?.id) { mutableStateOf(editing?.machineName.orEmpty()) }
    var samplingQtyText by remember(editing?.id) { mutableStateOf(editing?.samplingQty?.takeIf { it > 0.0 }?.toString() ?: if (effType == "SAR") "1" else "5") }
    var result by remember(editing?.id) { mutableStateOf(editing?.result?.ifBlank { "PASS" } ?: "PASS") }
    var remarks by remember(editing?.id) { mutableStateOf(editing?.remarks.orEmpty()) }
    var errorText by remember(editing?.id) { mutableStateOf<String?>(null) }

    val workbenchData = remember(refProduct, itemsList, bomDefinitions) {
        ItemWorkbenchCatalog.resolveWorkbench(refProduct, itemsList, bomDefinitions)
    }
    val hasWorkbenchParams = workbenchData?.inspectionParams?.isNotEmpty() == true
    var paramRows by remember(editing?.id, refProduct, processName, itemsList, bomDefinitions) {
        val existingParams = initDet?.parameters.orEmpty()
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(workbenchData?.inspectionParams.orEmpty(), processName)
        mutableStateOf(existingParams.ifEmpty { wbRows })
    }

    val empOptions = remember(employees) { employees.map { SearchableOption(it.name, it.name, "${it.empCode} • ${it.department}") } }
    val machineOptions = remember(machines) { machines.map { SearchableOption(it.name, it.name, it.code) } }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = if (editing != null) "Edit $effType — ${editing.reportNo}" else if (effType == "SAR") "First Piece Inspection (SAR)" else "Line Inspection (IPR)",
        confirmLabel = if (editing != null) "Update $effType Report" else "Save $effType Report",
        onDismiss = onDismiss,
        onConfirm = {
            val sQty = samplingQtyText.toDoubleOrNull() ?: 0.0
            val reportNoToUse = editing?.reportNo?.ifBlank { nextReportNo } ?: nextReportNo
            val check = QualityValidation.validateSarIprRecord(
                reportNo = reportNoToUse,
                inspectionDate = inspDate,
                productName = refProduct,
                prcNo = refPrcNo,
                processName = processName,
                samplingQty = sQty,
                acceptedQty = if (result == "PASS") sQty else 0.0,
                rejectedQty = if (result == "FAIL") sQty else 0.0,
                existingQcRecords = existingQcRecords,
                editingId = editing?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            if (!hasWorkbenchParams && paramRows.none { it.parameter.isNotBlank() && it.result.isNotBlank() }) {
                errorText = "Inspection parameters are Not defined in Item Workbench — enter at least 1 manual parameter with Result."
                return@ErpFormDialog
            }
            if (paramRows.any { it.parameter.isNotBlank() && it.result.isBlank() }) {
                errorText = "Select Result (OK / NOT OK / DEV) for every parameter row."
                return@ErpFormDialog
            }
            val cleanRows = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() || it.reading.isNotBlank() }
            val det = (initDet ?: QualityDetails()).copy(parameters = cleanRows)
            onSave(
                (editing ?: QcRecord()).copy(
                    reportNo = reportNoToUse,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = refPrcNo,
                    batchNo = refBatch,
                    heatNo = refHeat,
                    productName = refProduct,
                    customerName = refCustomer,
                    testCategory = effType,
                    testMethod = if (effType == "SAR") "FIRST_PIECE_SAR" else "LINE_INSPECTION_IPR",
                    inspectedQty = sQty,
                    acceptedQty = if (result == "PASS") sQty else 0.0,
                    rejectedQty = if (result == "FAIL") sQty else 0.0,
                    inspectorName = editing?.inspectorName?.ifBlank { inspectorName } ?: inspectorName,
                    result = result,
                    remarks = remarks.trim(),
                    qcModule = effType,
                    subStatus = "COMPLETED",
                    refDocNo = refPrcNo,
                    processName = processName.trim(),
                    machineName = machineName.trim(),
                    operatorName = operatorName.trim(),
                    inspectionTime = inspTime.trim(),
                    samplingQty = sQty,
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("$refPrcNo • $refProduct", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("Process: $processName | Batch: ${refBatch.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
            ErpTextField(inspTime, { inspTime = it }, "Time *", modifier = Modifier.weight(0.8f))
            ErpTextField(samplingQtyText, { samplingQtyText = it; errorText = null }, "Sample Qty *", modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ErpTextField(processName, { processName = it; errorText = null }, "Process Stage *", modifier = Modifier.weight(1f))
            if (hasWorkbenchParams) {
                OutlinedButton(
                    onClick = {
                        val refreshed = ItemWorkbenchCatalog.toQcParameterRows(workbenchData?.inspectionParams.orEmpty(), processName)
                        if (refreshed.isNotEmpty()) paramRows = refreshed
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Sync Stage Specs")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField("Operator", operatorName, empOptions, { operatorName = it }, allowCustom = true, modifier = Modifier.weight(1f))
            ErpSearchableDropdownField("Machine", machineName, machineOptions, { machineName = it }, allowCustom = true, modifier = Modifier.weight(1f))
        }
        if (!hasWorkbenchParams) {
            Surface(shape = RoundedCornerShape(6.dp), color = t.warningBg, border = BorderStroke(1.dp, t.warningBorder), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Inspection Parameters: Not defined in Item Workbench — add parameter row(s) manually with Result.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.warningInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        QualityParameterRowsEditor(
            rows = paramRows,
            gaugeOptions = gaugeOptions,
            multiSample = false,
            blankDefaultResult = !hasWorkbenchParams,
            onChange = { paramRows = it; errorText = null }
        )
        ErpDropdownField("Overall Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it })
        ErpTextField(remarks, { remarks = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun VendorInspectionDialog(
    challan: OutsourceChallanRecord? = null,
    nextReportNo: String,
    today: String,
    gauges: List<ConfigMasterRecord>,
    itemsList: List<ItemRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    inspectorName: String,
    editing: QcRecord? = null,
    existingQcRecords: List<QcRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val initDet = remember(editing?.id) { editing?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }
    val refChallanNo = challan?.challanNo ?: editing?.refDocNo.orEmpty()
    val refChallanDate = challan?.challanDate ?: initDet?.challanDate.orEmpty()
    val refProduct = challan?.productName ?: editing?.productName.orEmpty()
    val refProcess = challan?.processName ?: editing?.processName.orEmpty()
    val refVendor = challan?.vendorName ?: editing?.partyName.orEmpty()
    val refPrc = challan?.prcNo ?: editing?.prcNo.orEmpty()
    val refBatch = challan?.batchNo ?: editing?.batchNo.orEmpty()
    val qty = challan?.let { if (it.okQty > 0) it.okQty else it.challanQty } ?: editing?.inspectedQty ?: 0.0

    var inspDate by remember(editing?.id) { mutableStateOf(editing?.inspectionDate?.ifBlank { today } ?: today) }
    var samplingQtyText by remember(editing?.id) {
        val defaultSamp = editing?.samplingQty?.takeIf { it > 0.0 } ?: if (qty > 0.0) minOf(5.0, qty) else 1.0
        mutableStateOf(defaultSamp.toString())
    }
    var acceptedQtyText by remember(editing?.id) {
        mutableStateOf(editing?.acceptedQty?.toString() ?: qty.toString())
    }
    var rejectedQtyText by remember(editing?.id) {
        mutableStateOf(editing?.rejectedQty?.toString() ?: "0")
    }
    var result by remember(editing?.id) { mutableStateOf(editing?.result?.ifBlank { "PASS" } ?: "PASS") }
    var remarks by remember(editing?.id) { mutableStateOf(editing?.remarks.orEmpty()) }
    var errorText by remember(editing?.id) { mutableStateOf<String?>(null) }
    val workbenchData = remember(refProduct, itemsList, bomDefinitions) {
        ItemWorkbenchCatalog.resolveWorkbench(refProduct, itemsList, bomDefinitions)
    }
    val hasWorkbenchParams = workbenchData?.inspectionParams?.isNotEmpty() == true
    var paramRows by remember(editing?.id, refProduct, refProcess, itemsList, bomDefinitions) {
        val existingParams = initDet?.parameters.orEmpty()
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(workbenchData?.inspectionParams.orEmpty(), refProcess)
        mutableStateOf(existingParams.ifEmpty { wbRows })
    }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = if (editing != null) "Edit Vendor QC — ${editing.reportNo}" else "Vendor Inspection — $refChallanNo",
        confirmLabel = if (editing != null) "Update Inspection" else "Save Inspection",
        onDismiss = onDismiss,
        onConfirm = {
            val sQty = samplingQtyText.toDoubleOrNull() ?: 0.0
            val acc = if (acceptedQtyText.isBlank()) 0.0 else acceptedQtyText.toDoubleOrNull() ?: -1.0
            val rej = if (rejectedQtyText.isBlank()) 0.0 else rejectedQtyText.toDoubleOrNull() ?: -1.0
            val reportNoToUse = editing?.reportNo?.ifBlank { nextReportNo } ?: nextReportNo
            val check = QualityValidation.validateVendorInspectionRecord(
                reportNo = reportNoToUse,
                inspectionDate = inspDate,
                challanQty = qty,
                samplingQty = sQty,
                acceptedQty = acc,
                rejectedQty = rej,
                existingQcRecords = existingQcRecords,
                editingId = editing?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            if (!hasWorkbenchParams && paramRows.none { it.parameter.isNotBlank() && it.result.isNotBlank() }) {
                errorText = "Inspection parameters are Not defined in Item Workbench — enter at least 1 manual parameter with Result."
                return@ErpFormDialog
            }
            if (paramRows.any { it.parameter.isNotBlank() && it.result.isBlank() }) {
                errorText = "Select Result (OK / NOT OK / DEV) for every parameter row."
                return@ErpFormDialog
            }
            val det = (initDet ?: QualityDetails()).copy(
                challanNo = refChallanNo,
                challanDate = refChallanDate,
                parameters = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() }
            )
            val resolvedResult = when {
                rej > 0.0 && acc <= 0.0 -> "FAIL"
                rej > 0.0 -> "HOLD"
                else -> result
            }
            onSave(
                (editing ?: QcRecord()).copy(
                    reportNo = reportNoToUse,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = refPrc,
                    batchNo = refBatch,
                    productName = refProduct,
                    testCategory = "VENDOR_INSPECTION",
                    testMethod = "VENDOR_JOBWORK_QC",
                    inspectedQty = qty,
                    acceptedQty = acc,
                    rejectedQty = rej,
                    inspectorName = editing?.inspectorName?.ifBlank { inspectorName } ?: inspectorName,
                    result = resolvedResult,
                    remarks = remarks.trim(),
                    qcModule = "VENDOR_INSPECTION",
                    subStatus = "COMPLETED",
                    refDocNo = refChallanNo,
                    partyName = refVendor,
                    processName = refProcess,
                    samplingQty = sQty,
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("$refProduct ($refProcess)", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("Vendor: $refVendor | PRC: $refPrc | Challan Qty: ${ErpFormatters.qty(qty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
            ErpTextField(samplingQtyText, { samplingQtyText = it; errorText = null }, "Sampling Qty *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(acceptedQtyText, { acceptedQtyText = it; errorText = null }, "Accepted Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejectedQtyText, { rejectedQtyText = it; errorText = null }, "Rejected Qty", modifier = Modifier.weight(1f))
        }
        if (!hasWorkbenchParams) {
            Surface(shape = RoundedCornerShape(6.dp), color = t.warningBg, border = BorderStroke(1.dp, t.warningBorder), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Inspection Parameters: Not defined in Item Workbench — add parameter row(s) manually with Result.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.warningInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        QualityParameterRowsEditor(rows = paramRows, gaugeOptions = gaugeOptions, multiSample = true, blankDefaultResult = !hasWorkbenchParams, onChange = { paramRows = it; errorText = null })
        ErpDropdownField("Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it })
        ErpTextField(remarks, { remarks = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun PdiInspectionDialog(
    soNo: String,
    soDate: String,
    customerName: String,
    itemName: String,
    soQty: Double,
    prcNoDefault: String,
    batchDefault: String,
    nextReportNo: String,
    today: String,
    prcs: List<PrcRecord>,
    gauges: List<ConfigMasterRecord>,
    itemsList: List<ItemRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    inspectorName: String,
    editing: QcRecord? = null,
    existingQcRecords: List<QcRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val initDet = remember(editing?.id) { editing?.let { GvplQualityCatalog.parseDetails(it.detailsJson) } }
    val effInspectedQty = editing?.inspectedQty?.takeIf { it > 0.0 } ?: soQty
    var inspDate by remember(editing?.id) { mutableStateOf(editing?.inspectionDate?.ifBlank { today } ?: today) }
    var batchNo by remember(editing?.id) { mutableStateOf(editing?.batchNo?.ifBlank { batchDefault } ?: batchDefault) }
    var prcNo by remember(editing?.id) { mutableStateOf(editing?.prcNo?.ifBlank { prcNoDefault } ?: prcNoDefault) }
    var revNo by remember(editing?.id) { mutableStateOf(initDet?.revNo?.ifBlank { "00" } ?: "00") }
    var samplingQtyText by remember(editing?.id) {
        val defaultSamp = editing?.samplingQty?.takeIf { it > 0.0 } ?: if (effInspectedQty > 0.0) minOf(5.0, effInspectedQty) else 1.0
        mutableStateOf(defaultSamp.toString())
    }
    var clearedQtyText by remember(editing?.id) { mutableStateOf(editing?.acceptedQty?.toString() ?: effInspectedQty.toString()) }
    var rejectedQtyText by remember(editing?.id) { mutableStateOf(editing?.rejectedQty?.toString() ?: "0") }
    var result by remember(editing?.id) { mutableStateOf(editing?.result?.ifBlank { "PASS" } ?: "PASS") }
    var remarks by remember(editing?.id) { mutableStateOf(editing?.remarks.orEmpty()) }
    val workbenchData = remember(itemName, itemsList, bomDefinitions) {
        ItemWorkbenchCatalog.resolveWorkbench(itemName, itemsList, bomDefinitions)
    }
    val hasWorkbenchParams = workbenchData?.inspectionParams?.isNotEmpty() == true
    var paramRows by remember(editing?.id, itemName, itemsList, bomDefinitions) {
        val existingParams = initDet?.parameters.orEmpty()
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(workbenchData?.inspectionParams.orEmpty())
        mutableStateOf(existingParams.ifEmpty { wbRows })
    }
    var errorText by remember(editing?.id) { mutableStateOf<String?>(null) }

    val batchOptions = remember(prcs) {
        prcs.filter { it.batchNo.isNotBlank() || it.prcNo.isNotBlank() }.map {
            val b = it.batchNo.ifBlank { it.prcNo }
            SearchableOption(b, b, "${it.prcNo} • ${it.productName}")
        }
    }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = if (editing != null) "Edit PDI — ${editing.reportNo}" else "PDI Inspection — $soNo",
        confirmLabel = if (editing != null) "Update PDI Inspection" else "Save PDI Inspection",
        onDismiss = onDismiss,
        onConfirm = {
            if (revNo.isBlank()) {
                errorText = "Rev No. is required."
                return@ErpFormDialog
            }
            val sQty = samplingQtyText.toDoubleOrNull() ?: 0.0
            val acc = if (clearedQtyText.isBlank()) 0.0 else clearedQtyText.toDoubleOrNull() ?: -1.0
            val rej = if (rejectedQtyText.isBlank()) 0.0 else rejectedQtyText.toDoubleOrNull() ?: -1.0
            val reportNoToUse = editing?.reportNo?.ifBlank { nextReportNo } ?: nextReportNo
            if (sQty <= 0.0) {
                errorText = "Sampling Qty must be greater than 0."
                return@ErpFormDialog
            }
            if (effInspectedQty > 0.0 && sQty > effInspectedQty + QualityValidation.EPS) {
                errorText = "Sampling Qty (${QualityValidation.roundQty(sQty)}) cannot exceed Inspected Qty (${QualityValidation.roundQty(effInspectedQty)})."
                return@ErpFormDialog
            }
            val check = QualityValidation.validatePdiRecord(
                reportNo = reportNoToUse,
                inspectionDate = inspDate,
                lotNo = batchNo.ifBlank { prcNo.ifBlank { soNo } },
                inspectedQty = effInspectedQty,
                acceptedQty = acc,
                rejectedQty = rej,
                existingQcRecords = existingQcRecords,
                editingId = editing?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            if (!hasWorkbenchParams && paramRows.none { it.parameter.isNotBlank() && it.result.isNotBlank() }) {
                errorText = "Inspection parameters are Not defined in Item Workbench — enter at least 1 manual parameter with Result."
                return@ErpFormDialog
            }
            if (paramRows.any { it.parameter.isNotBlank() && it.result.isBlank() }) {
                errorText = "Select Result (OK / NOT OK / DEV) for every parameter row."
                return@ErpFormDialog
            }
            val det = (initDet ?: QualityDetails()).copy(
                soNo = initDet?.soNo?.ifBlank { soNo } ?: soNo,
                soDate = initDet?.soDate?.ifBlank { soDate } ?: soDate,
                revNo = revNo.trim(),
                parameters = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() }
            )
            val resolvedResult = when {
                rej > 0.0 && acc <= 0.0 -> "FAIL"
                rej > 0.0 -> "HOLD"
                else -> result
            }
            onSave(
                (editing ?: QcRecord()).copy(
                    reportNo = reportNoToUse,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = prcNo.trim(),
                    batchNo = batchNo.trim(),
                    productName = itemName,
                    customerName = customerName,
                    testCategory = "PDI",
                    testMethod = "PRE_DISPATCH_INSPECTION",
                    inspectedQty = effInspectedQty,
                    acceptedQty = acc,
                    rejectedQty = rej,
                    inspectorName = editing?.inspectorName?.ifBlank { inspectorName } ?: inspectorName,
                    result = resolvedResult,
                    remarks = remarks.trim(),
                    qcModule = "PDI",
                    subStatus = "DONE",
                    refDocNo = editing?.refDocNo?.ifBlank { soNo } ?: soNo,
                    partyName = customerName,
                    samplingQty = sQty,
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(itemName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("Customer: $customerName | SO/PRC: $soNo | Lot Qty: ${ErpFormatters.qty(effInspectedQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it; errorText = null }, "Date *", modifier = Modifier.weight(1f))
            ErpSearchableDropdownField("Batch / Lot No. *", batchNo, batchOptions, { b ->
                batchNo = b
                errorText = null
                prcs.firstOrNull { it.batchNo.equals(b, true) || it.prcNo.equals(b, true) }?.let { prcNo = it.prcNo }
            }, allowCustom = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(revNo, { revNo = it; errorText = null }, "Rev No. *", modifier = Modifier.weight(1f))
            ErpTextField(samplingQtyText, { samplingQtyText = it; errorText = null }, "Sampling Qty *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(clearedQtyText, { clearedQtyText = it; errorText = null }, "Cleared Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejectedQtyText, { rejectedQtyText = it; errorText = null }, "Rejected Qty", modifier = Modifier.weight(1f))
        }
        if (!hasWorkbenchParams) {
            Surface(shape = RoundedCornerShape(6.dp), color = t.warningBg, border = BorderStroke(1.dp, t.warningBorder), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Inspection Parameters: Not defined in Item Workbench — add parameter row(s) manually with Result.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.warningInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        QualityParameterRowsEditor(rows = paramRows, gaugeOptions = gaugeOptions, multiSample = true, blankDefaultResult = !hasWorkbenchParams, onChange = { paramRows = it; errorText = null })
        ErpDropdownField("Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it })
        ErpTextField(remarks, { remarks = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun FinalInspectionAddLotDialog(
    prc: PrcRecord,
    pendingQty: Double,
    nextFirNo: String,
    today: String,
    inspectorName: String,
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var firDate by remember { mutableStateOf(today) }
    var lotQtyText by remember { mutableStateOf(pendingQty.coerceAtLeast(1.0).toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Add Lot [Pending Qty : ${ErpFormatters.qty(pendingQty)}]",
        confirmLabel = "Create FIR Lot",
        onDismiss = onDismiss,
        onConfirm = {
            if (firDate.isBlank() || QualityValidation.parseStrictDate(firDate) == null) {
                errorText = "FIR Date must be a valid date."
                return@ErpFormDialog
            }
            val q = lotQtyText.toDoubleOrNull() ?: 0.0
            val capErr = if (pendingQty > 0.0) {
                ErpValidation.validateSingleQtyWithinCap(q, pendingQty, "Lot Qty", "Pending Qty")
            } else if (q <= 0.0) {
                "Enter a valid positive Lot Qty."
            } else null
            if (capErr != null) {
                errorText = capErr
                return@ErpFormDialog
            }
            val det = QualityDetails(lotNo = nextFirNo, processFrom = prc.currentStage.ifBlank { "Assembly" }, movementQty = 0.0)
            onSave(
                QcRecord(
                    reportNo = nextFirNo,
                    inspectionDate = firDate.trim().ifBlank { today },
                    prcNo = prc.prcNo,
                    batchNo = prc.batchNo,
                    heatNo = prc.heatNo,
                    productName = prc.productName,
                    customerName = prc.customerName,
                    testCategory = "FINAL_INSPECTION",
                    testMethod = "FINAL_LOT_FIR",
                    inspectedQty = q,
                    acceptedQty = 0.0,
                    rejectedQty = 0.0,
                    inspectorName = inspectorName,
                    result = "PENDING",
                    qcModule = "FINAL_INSPECTION",
                    subStatus = "INPROGRESS",
                    refDocNo = nextFirNo,
                    processName = prc.currentStage.ifBlank { "Assembly" },
                    samplingQty = q,
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Product: ${prc.productName}", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("PRC No: ${prc.prcNo} | Pending Qty: ${ErpFormatters.qty(pendingQty)} | Stage: ${prc.currentStage.ifBlank { "Assembly" }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(firDate, { firDate = it; errorText = null }, "FIR Date *", modifier = Modifier.weight(1f))
            ErpTextField(lotQtyText, { lotQtyText = it; errorText = null }, "Lot Qty *", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun FinalInspectionCompleteDialog(
    lot: QcRecord,
    isAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onComplete: (acceptedQty: Double, rejectedQty: Double, remark: String, adminOverride: Boolean, cmmMeta: CmmDimensionalCheckMeta?) -> Unit
) {
    val t = LocalGvplTheme.current
    val isLocked = lot.subStatus.equals("COMPLETED", ignoreCase = true)
    var pendingOverridePair by remember(lot.id) { mutableStateOf<Pair<Double, Double>?>(null) }
    var accText by remember(lot.id) { mutableStateOf(if (isLocked) lot.acceptedQty.toString() else lot.inspectedQty.toString()) }
    var rejText by remember(lot.id) { mutableStateOf(if (isLocked) lot.rejectedQty.toString() else "0") }
    var remark by remember(lot.id) { mutableStateOf(lot.remarks) }
    var cmmMeta by remember(lot.id) { mutableStateOf(EnterpriseUpgradeEngine.parseCmmCheckMeta(lot.detailsJson)) }
    var errorText by remember(lot.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (isLocked) "Admin Override FIR — ${lot.reportNo}" else "Complete Final Inspection — ${lot.reportNo}",
        confirmLabel = if (isLocked) "Override FIR" else "Complete & Credit Stock",
        onDismiss = onDismiss,
        confirmEnabled = !isLocked || isAdmin,
        onConfirm = {
            val acc = if (accText.isBlank()) 0.0 else accText.toDoubleOrNull() ?: -1.0
            val rej = if (rejText.isBlank()) 0.0 else rejText.toDoubleOrNull() ?: -1.0
            val check = QualityValidation.validateExactQtyBreakdown(
                parts = listOf("Accepted Qty" to acc, "Rejected Qty" to rej),
                expectedQty = lot.inspectedQty,
                expectedLabel = "Lot Qty"
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            if (isLocked) {
                pendingOverridePair = acc to rej
            } else {
                onComplete(acc, rej, remark, false, cmmMeta)
            }
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Text("${lot.productName} (${lot.prcNo}) • Lot Qty: ${ErpFormatters.qty(lot.inspectedQty)}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(accText, { accText = it; errorText = null }, "Accepted / Ok Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejText, { rejText = it; errorText = null }, "Rejected Qty", modifier = Modifier.weight(1f))
        }
        val liveAcc = if (accText.isBlank()) 0.0 else accText.toDoubleOrNull() ?: -1.0
        val liveRej = if (rejText.isBlank()) 0.0 else rejText.toDoubleOrNull() ?: -1.0
        val liveCheck = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to liveAcc, "Rejected Qty" to liveRej),
            expectedQty = lot.inspectedQty,
            expectedLabel = "Lot Qty"
        )
        val liveSum = QualityValidation.roundQty(
            (if (liveAcc.isFinite() && liveAcc >= 0.0) liveAcc else 0.0) +
                (if (liveRej.isFinite() && liveRej >= 0.0) liveRej else 0.0)
        )
        val liveDiff = QualityValidation.roundQty(lot.inspectedQty - liveSum)
        Text(
            text = "Checked: ${ErpFormatters.qty(liveSum)} / Lot ${ErpFormatters.qty(lot.inspectedQty)} | Diff: ${ErpFormatters.qty(liveDiff)}",
            style = MaterialTheme.typography.labelSmall,
            color = if (liveCheck.valid) t.successInk else t.dangerInk
        )
        CmmDimensionalAndNcrPanel(
            title = "Pre-Packing CMM Dimensional QC & NCR",
            meta = cmmMeta,
            hasRejections = liveRej > 0.0,
            showBenchAndGauge = true,
            onChange = { cmmMeta = it }
        )
        ErpTextField(remark, { remark = it }, "Final Inspection Remark", singleLine = false, minLines = 2)
    }
    pendingOverridePair?.let { (acc, rej) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingOverridePair = null },
            title = { Text("Confirm Admin FIR Override?") },
            text = { Text("Final Inspection ${lot.reportNo} is COMPLETED. Overriding will adjust FG stock & PRC by the net quantity difference only and log ADMIN_OVERRIDE.") },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        pendingOverridePair = null
                        onComplete(acc, rej, remark, true, cmmMeta)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Confirm Override") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingOverridePair = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun GaugeStockFormDialog(
    editing: QcRecord?,
    defaultStatus: String,
    today: String,
    gaugeMasters: List<ConfigMasterRecord>,
    inspectorName: String,
    existingGauges: List<QcRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val initDet = remember(editing) { GvplQualityCatalog.parseDetails(editing?.detailsJson) }
    var code by remember { mutableStateOf(initDet.gaugeCode.ifBlank { editing?.refDocNo.orEmpty() }) }
    var description by remember { mutableStateOf(editing?.productName.orEmpty()) }
    var category by remember { mutableStateOf(initDet.category.ifBlank { "Gauges & Instruments" }) }
    var make by remember { mutableStateOf(initDet.make) }
    var leastCount by remember { mutableStateOf(initDet.leastCount.ifBlank { "0.01 mm" }) }
    var permissibleError by remember { mutableStateOf(initDet.permissibleError.ifBlank { "±0.02 mm" }) }
    var mfgSrNo by remember { mutableStateOf(initDet.mfgSrNo) }
    var required by remember { mutableStateOf(initDet.required.ifBlank { "Yes" }) }
    var freqMonthsText by remember { mutableStateOf(initDet.frequencyMonths.toString()) }
    var location by remember { mutableStateOf(initDet.location.ifBlank { "QC Lab" }) }
    var certNo by remember { mutableStateOf(initDet.certNo) }
    var calDate by remember { mutableStateOf(initDet.calDate.ifBlank { today }) }
    var dueDate by remember { mutableStateOf(initDet.dueDate.ifBlank { GvplQualityCatalog.computeNextDueDate(today, 12) }) }
    var subStatus by remember { mutableStateOf(editing?.subStatus?.ifBlank { defaultStatus } ?: defaultStatus) }
    var rejectReason by remember { mutableStateOf(initDet.rejectReason) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val masterOptions = remember(gaugeMasters) {
        gaugeMasters.map { SearchableOption(it.name, it.name, "${it.code} • ${it.category}") }
    }

    ErpFormDialog(
        title = if (editing == null) "Add Gauge / Instrument Stock" else "Edit Gauge — $code",
        confirmLabel = "Save Gauge",
        onDismiss = onDismiss,
        onConfirm = {
            val rawFreq = freqMonthsText.toIntOrNull() ?: 0
            val finalDue = dueDate.trim().ifBlank {
                if (rawFreq in 1..120) GvplQualityCatalog.computeNextDueDate(calDate, rawFreq) else ""
            }
            val check = QualityValidation.validateGaugeStockRecord(
                gaugeCode = code,
                productName = description,
                subStatus = subStatus,
                frequencyMonths = rawFreq,
                calDate = calDate,
                dueDate = finalDue,
                existingGauges = existingGauges,
                editingId = editing?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            val freq = rawFreq.coerceIn(1, 120)
            val det = initDet.copy(
                gaugeCode = code.trim().uppercase(),
                category = category.trim(),
                make = make.trim(),
                leastCount = leastCount.trim(),
                permissibleError = permissibleError.trim(),
                mfgSrNo = mfgSrNo.trim(),
                required = required,
                frequencyMonths = freq,
                location = location.trim(),
                certNo = certNo.trim(),
                calDate = calDate.trim(),
                dueDate = finalDue,
                planDate = finalDue,
                rejectDate = if (subStatus == "REJECTED") today else initDet.rejectDate,
                rejectReason = rejectReason.trim()
            )
            onSave(
                (editing ?: QcRecord()).copy(
                    reportNo = code.trim().uppercase(),
                    inspectionDate = calDate.trim().ifBlank { today },
                    productName = description.trim(),
                    testCategory = "GAUGE_STOCK",
                    testMethod = "CALIBRATION",
                    inspectorName = inspectorName,
                    result = if (subStatus == "REJECTED") "FAIL" else "PASS",
                    remarks = rejectReason.trim(),
                    qcModule = "GAUGE_STOCK",
                    subStatus = subStatus,
                    refDocNo = code.trim().uppercase(),
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(code, { code = it; errorText = null }, "Gauge Code *", modifier = Modifier.weight(0.9f))
            ErpDropdownField("Status", subStatus, listOf("IN_STOCK", "NEW_INWARD", "ISSUED", "IN_CALIBRATION", "REJECTED", "NON_USE"), { subStatus = it; errorText = null }, modifier = Modifier.weight(1.1f))
        }
        ErpSearchableDropdownField(
            label = "Gauge Description * (from Item Master)",
            selectedValue = description,
            options = masterOptions,
            onSelect = { picked ->
                description = picked
                errorText = null
                gaugeMasters.firstOrNull { it.name.equals(picked, true) }?.let { gm ->
                    if (code.isBlank() && gm.code.isNotBlank()) code = gm.code
                    if (gm.category.isNotBlank()) category = gm.category
                }
            },
            allowCustom = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(make, { make = it }, "Make", modifier = Modifier.weight(1f))
            ErpTextField(mfgSrNo, { mfgSrNo = it }, "Mfg Sr No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(leastCount, { leastCount = it }, "Least Count", modifier = Modifier.weight(1f))
            ErpTextField(permissibleError, { permissibleError = it }, "Permissible Error", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(freqMonthsText, { freqMonthsText = it; errorText = null }, "Freq (Months)", modifier = Modifier.weight(0.8f))
            ErpTextField(location, { location = it }, "Location", modifier = Modifier.weight(1.2f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(certNo, { certNo = it }, "Certificate No", modifier = Modifier.weight(1f))
            ErpDropdownField("Required", required, listOf("Yes", "No"), { required = it }, modifier = Modifier.weight(0.7f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(calDate, { calDate = it; errorText = null }, "Cal Date", modifier = Modifier.weight(1f))
            ErpTextField(dueDate, { dueDate = it; errorText = null }, "Due Date *", modifier = Modifier.weight(1f))
        }
        if (subStatus == "REJECTED") {
            ErpTextField(rejectReason, { rejectReason = it }, "Reject Reason", singleLine = false, minLines = 2)
        }
    }
}

@Composable
fun GaugeDispatchChallanDialog(
    gauge: QcRecord,
    parties: List<PartyRecord>,
    employees: List<EmployeeRecord>,
    onDismiss: () -> Unit,
    onSend: (challanType: String, handoverTo: String, issueTo: String, remark: String) -> Unit
) {
    var challanType by remember { mutableStateOf("Calibration") }
    var handoverTo by remember { mutableStateOf("") }
    var issueTo by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val empOptions = remember(employees) { employees.map { SearchableOption(it.name, it.name, "${it.empCode} • ${it.department}") } }
    val issueTargets = remember(parties, employees, challanType) {
        if (challanType == "Calibration" || challanType == "Third-Party Testing") {
            parties.map { SearchableOption(it.companyName, it.companyName, "${it.partyType} • ${it.city}") }
        } else {
            employees.map { SearchableOption(it.name, it.name, "${it.empCode} • ${it.department}") }
        }
    }

    ErpFormDialog(
        title = "Create QC Challan — ${gauge.refDocNo}",
        confirmLabel = "Generate QC Challan",
        onDismiss = onDismiss,
        onConfirm = {
            if (issueTo.isBlank()) {
                errorText = "Select Issue To (Calibration Lab / Employee)."
                return@ErpFormDialog
            }
            onSend(challanType, handoverTo, issueTo, remark)
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Text("${gauge.refDocNo} — ${gauge.productName}", style = MaterialTheme.typography.titleSmall)
        ErpDropdownField("Challan Type", challanType, GvplQualityCatalog.QC_CHALLAN_TYPES, { challanType = it })
        ErpSearchableDropdownField("Handover To", handoverTo, empOptions, { handoverTo = it }, allowCustom = true)
        ErpSearchableDropdownField("Issue To *", issueTo, issueTargets, { issueTo = it; errorText = null }, allowCustom = true)
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun CompleteQcChallanDialog(
    challan: QcRecord,
    today: String,
    defaultFreqMonths: Int = 12,
    onDismiss: () -> Unit,
    onComplete: (certNo: String, calDate: String, dueDate: String, remark: String) -> Unit
) {
    val chDet = remember(challan.id) { GvplQualityCatalog.parseDetails(challan.detailsJson) }
    var certNo by remember(challan.id) { mutableStateOf(chDet.certNo) }
    var calDate by remember(challan.id) { mutableStateOf(today) }
    var dueDate by remember(challan.id) { mutableStateOf(GvplQualityCatalog.computeNextDueDate(today, defaultFreqMonths)) }
    var remark by remember(challan.id) { mutableStateOf(challan.remarks) }
    var errorText by remember(challan.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Receive & Complete QC Challan — ${challan.reportNo}",
        confirmLabel = "Mark Completed",
        onDismiss = onDismiss,
        onConfirm = {
            val check = QualityValidation.validateCompleteQcChallan(
                challanType = chDet.challanType.ifBlank { challan.testMethod },
                certNo = certNo.trim(),
                calDate = calDate.trim(),
                dueDate = dueDate.trim()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            onComplete(certNo, calDate, dueDate, remark)
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Text("${challan.refDocNo} — ${challan.productName}", style = MaterialTheme.typography.titleSmall)
        Text("Linked gauge (if any) will automatically return to In Stock with refreshed Calibration Due Date.", style = MaterialTheme.typography.bodySmall)
        ErpTextField(certNo, { certNo = it; errorText = null }, "Calibration Cert No. *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(calDate, { calDate = it; errorText = null }, "Cal / Return Date *", modifier = Modifier.weight(1f))
            ErpTextField(dueDate, { dueDate = it; errorText = null }, "Next Due Date *", modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "Completion Remark", singleLine = false, minLines = 2)
    }
}

@Composable
private fun QualityParameterRowsEditor(
    rows: List<QcParameterRow>,
    gaugeOptions: List<SearchableOption>,
    multiSample: Boolean,
    blankDefaultResult: Boolean = false,
    onChange: (List<QcParameterRow>) -> Unit
) {
    val t = LocalGvplTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Dimensional Parameters (${rows.size})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
            OutlinedButton(
                onClick = { onChange(rows + QcParameterRow(result = if (blankDefaultResult) "" else "OK")) }
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add Row")
            }
        }
        if (rows.isEmpty()) {
            Text(
                "Tap \"Add Row\" to log bore, OD, length, thread gauge, or pressure checks.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
        rows.forEachIndexed { idx, row ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Param #${idx + 1}", style = MonoCodeStyle, color = t.accentPrimary)
                        if (rows.size > 1 || blankDefaultResult) {
                            IconButton(onClick = { onChange(rows.filterIndexed { i, _ -> i != idx }) }) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove row", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ErpTextField(row.parameter, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(parameter = v) else r }) }, "Parameter", modifier = Modifier.weight(1f))
                        ErpTextField(row.specification, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(specification = v) else r }) }, "Spec", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ErpTextField(row.tolMin, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(tolMin = v) else r }) }, "Tol Min", modifier = Modifier.weight(1f))
                        ErpTextField(row.tolMax, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(tolMax = v) else r }) }, "Tol Max", modifier = Modifier.weight(1f))
                        ErpDropdownField("Result", row.result, listOf("OK", "NOT OK", "DEV"), { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(result = v) else r }) }, modifier = Modifier.weight(1f))
                    }
                    ErpSearchableDropdownField(
                        label = "Instrument / Gauge",
                        selectedValue = row.instrument,
                        options = gaugeOptions,
                        onSelect = { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(instrument = v) else r }) },
                        allowCustom = true
                    )
                    if (multiSample) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ErpTextField(row.s1, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(s1 = v) else r }) }, "S1", modifier = Modifier.weight(1f))
                            ErpTextField(row.s2, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(s2 = v) else r }) }, "S2", modifier = Modifier.weight(1f))
                            ErpTextField(row.s3, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(s3 = v) else r }) }, "S3", modifier = Modifier.weight(1f))
                            ErpTextField(row.s4, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(s4 = v) else r }) }, "S4", modifier = Modifier.weight(1f))
                            ErpTextField(row.s5, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(s5 = v) else r }) }, "S5", modifier = Modifier.weight(1f))
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ErpTextField(row.reading, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(reading = v) else r }) }, "Reading", modifier = Modifier.weight(1f))
                            ErpTextField(row.remark, { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(remark = v) else r }) }, "Remark", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QualityDialogErrorBanner(message: String?) {
    if (message.isNullOrBlank()) return
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = t.dangerBg,
        border = BorderStroke(1.dp, t.dangerBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = t.dangerInk,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
