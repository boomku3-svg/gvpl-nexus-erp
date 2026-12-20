package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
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
import com.example.data.StoreTxnRecord
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun InwardQcInspectDialog(
    grn: StoreTxnRecord,
    isAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onComplete: (okQty: Double, rejectQty: Double, shortQty: Double, location: String, remark: String, adminOverride: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    val stUpper = grn.status.uppercase()
    val isLocked = stUpper == "VERIFIED" || stUpper == "COMPLETED" || stUpper == "QC_DONE" || stUpper == "INSPECTED"
    var pendingOverrideValues by remember(grn.id) { mutableStateOf<List<Double>?>(null) }
    var okQtyText by remember(grn.id) { mutableStateOf(grn.acceptedQty.takeIf { it > 0.0 }?.toString() ?: grn.qty.toString()) }
    var rejectQtyText by remember(grn.id) { mutableStateOf(grn.rejectedQty.takeIf { it > 0.0 }?.toString() ?: "0") }
    var shortQtyText by remember(grn.id) { mutableStateOf("0") }
    var location by remember(grn.id) { mutableStateOf(grn.rack.ifBlank { grn.location.ifBlank { "RM A-1" } }) }
    var remark by remember(grn.id) { mutableStateOf(grn.remark) }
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
            val check = ErpValidation.validateBreakdownWithinLimit(
                parts = listOf("Ok Qty" to ok, "Reject Qty" to rej, "Short Qty" to sh),
                maxQty = grn.qty,
                docLabel = "GRN Qty"
            )
            if (!check.valid) {
                errorText = check.error
                return@ErpFormDialog
            }
            if (isLocked) {
                pendingOverrideValues = listOf(ok, rej, sh)
            } else {
                onComplete(ok, rej, sh, location, remark, false)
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
        val liveCheck = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf(
                "Ok Qty" to (if (okQtyText.isBlank()) 0.0 else okQtyText.toDoubleOrNull() ?: -1.0),
                "Reject Qty" to (if (rejectQtyText.isBlank()) 0.0 else rejectQtyText.toDoubleOrNull() ?: -1.0),
                "Short Qty" to (if (shortQtyText.isBlank()) 0.0 else shortQtyText.toDoubleOrNull() ?: -1.0)
            ),
            maxQty = grn.qty,
            docLabel = "GRN Qty"
        )
        Text(
            text = "Checked Total: ${ErpFormatters.qty(liveCheck.sum)} / GRN ${ErpFormatters.qty(grn.qty)} | Remaining: ${ErpFormatters.qty(liveCheck.remaining)} ${grn.uom}",
            style = MaterialTheme.typography.labelSmall,
            color = if (liveCheck.valid) t.successInk else t.dangerInk
        )
        ErpTextField(location, { location = it }, "Store Location / Rack")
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
                        onComplete(vals[0], vals[1], vals[2], location, remark, true)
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
}

@Composable
fun TpQcCreateDialog(
    nextChallanNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    parties: List<PartyRecord>,
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    var challanNo by remember { mutableStateOf(nextChallanNo) }
    var agencyName by remember { mutableStateOf("") }
    var inspectionType by remember { mutableStateOf("Inward Material") }
    var testType by remember { mutableStateOf(GvplQualityCatalog.TP_TEST_TYPES.first()) }
    var itemName by remember { mutableStateOf("") }
    var sampleQtyText by remember { mutableStateOf("1") }
    var batchNo by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val agencyOptions = remember(parties) {
        parties.map { SearchableOption(it.companyName, it.companyName, "${it.partyType} • ${it.city}") }
    }
    val itemOptions = remember(itemsList) {
        itemsList.sortedBy { it.itemName }.map {
            SearchableOption(it.itemName, it.itemName, "${it.itemCode} • ${it.materialGrade}", "${ErpFormatters.qty(it.stockQty)} ${it.uom}")
        }
    }

    ErpFormDialog(
        title = "Send to Third-Party QC (T.P. QC)",
        confirmLabel = "Create T.P. QC",
        onDismiss = onDismiss,
        onConfirm = {
            if (agencyName.isBlank() || itemName.isBlank()) {
                errorText = "Agency Name and Item Name are required."
                return@ErpFormDialog
            }
            val qty = sampleQtyText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 1.0
            val det = QualityDetails(
                challanNo = challanNo.trim(),
                agencyName = agencyName.trim(),
                testType = testType.trim(),
                valSinceMin = "0 min"
            )
            onSave(
                QcRecord(
                    reportNo = challanNo.trim(),
                    inspectionDate = today,
                    batchNo = batchNo.trim(),
                    productName = itemName.trim(),
                    testCategory = "TP_QC",
                    testMethod = testType.trim(),
                    standardSpec = inspectionType,
                    inspectedQty = qty,
                    samplingQty = qty,
                    result = "PENDING",
                    remarks = remark.trim(),
                    qcModule = "TP_QC",
                    subStatus = "PENDING",
                    refDocNo = challanNo.trim(),
                    partyName = agencyName.trim(),
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        ErpTextField(challanNo, { challanNo = it }, "Challan No. *")
        ErpSearchableDropdownField("Name of Agency *", agencyName, agencyOptions, { agencyName = it; errorText = null }, allowCustom = true)
        ErpDropdownField("Inspection Type", inspectionType, listOf("Inward Material", "In-Process Sample", "Final Valve Witness"), { inspectionType = it })
        ErpDropdownField("Test Type", testType, GvplQualityCatalog.TP_TEST_TYPES, { testType = it })
        ErpSearchableDropdownField("Item Name *", itemName, itemOptions, { itemName = it; errorText = null }, allowCustom = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(sampleQtyText, { sampleQtyText = it }, "Sample Qty *", modifier = Modifier.weight(1f))
            ErpTextField(batchNo, { batchNo = it }, "Batch / Heat No", modifier = Modifier.weight(1f))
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

    ErpFormDialog(
        title = if (isOverrideEdit) "Admin Override Review — ${existingQc?.reportNo}" else "Rejection Review ($sourceType)",
        confirmLabel = if (isOverrideEdit) "Override Review" else "Save Decision",
        onDismiss = onDismiss,
        confirmEnabled = !isOverrideEdit || isAdmin,
        onConfirm = {
            if (productName.isBlank()) {
                errorText = "Product / Item Name is required."
                return@ErpFormDialog
            }
            val qty = reviewedQtyText.toDoubleOrNull() ?: 0.0
            if (qty <= 0.0) {
                errorText = "Reviewed Qty must be greater than 0."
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
                reportNo = existingQc?.reportNo?.ifBlank { nextReportNo } ?: nextReportNo,
                inspectionDate = existingQc?.inspectionDate?.ifBlank { today } ?: today,
                prcNo = existingQc?.prcNo?.ifBlank { if (sourceType == "MANUFACTURING") refNo.trim() else "" }
                    ?: if (sourceType == "MANUFACTURING") refNo.trim() else "",
                productName = productName.trim(),
                testCategory = "REJECTION_REVIEW",
                testMethod = existingQc?.testMethod?.ifBlank { sourceType } ?: sourceType,
                inspectedQty = qty,
                acceptedQty = if (isPass) qty else 0.0,
                rejectedQty = if (isPass) 0.0 else qty,
                inspectorName = inspectorName,
                result = if (isPass) "PASS" else "FAIL",
                remarks = note.trim(),
                qcModule = "REJECTION_REVIEW",
                subStatus = existingQc?.subStatus?.ifBlank { "REVIEWED" } ?: "REVIEWED",
                refDocNo = refNo.trim().ifBlank { nextReportNo },
                partyName = existingQc?.partyName?.ifBlank { partyNameInitial.trim() } ?: partyNameInitial.trim(),
                processName = processName.trim(),
                machineName = machineName.trim(),
                operatorName = operatorName.trim(),
                decision = decision,
                detailsJson = GvplQualityCatalog.serializeDetails(det)
            )
            if (isOverrideEdit) {
                pendingOverrideRecord = built
            } else {
                onSave(built, false)
            }
        }
    ) {
        QualityDialogErrorBanner(errorText)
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
    pendingOverrideRecord?.let { rec ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingOverrideRecord = null },
            title = { Text("Confirm Admin Review Override?") },
            text = { Text("Update completed Rejection Review ${rec.reportNo} metadata without duplicating downstream scrap/rework/return documents? Logged as ADMIN_OVERRIDE.") },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        pendingOverrideRecord = null
                        onSave(rec, true)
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
    prc: PrcRecord,
    nextReportNo: String,
    today: String,
    employees: List<EmployeeRecord>,
    machines: List<ConfigMasterRecord>,
    gauges: List<ConfigMasterRecord>,
    itemsList: List<ItemRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    inspectorName: String,
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var inspDate by remember { mutableStateOf(today) }
    var inspTime by remember { mutableStateOf("10:00") }
    var processName by remember { mutableStateOf(prc.currentStage.ifBlank { "Cutting" }) }
    var operatorName by remember { mutableStateOf("") }
    var machineName by remember { mutableStateOf("") }
    var samplingQtyText by remember { mutableStateOf(if (inspectionType == "SAR") "1" else "5") }
    var result by remember { mutableStateOf("PASS") }
    var remarks by remember { mutableStateOf("") }
    val workbenchData = remember(prc.productName, itemsList, bomDefinitions) {
        ItemWorkbenchCatalog.resolveWorkbench(prc.productName, itemsList, bomDefinitions)
    }
    var paramRows by remember(prc.id, prc.productName, prc.currentStage, itemsList, bomDefinitions) {
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(workbenchData?.inspectionParams.orEmpty(), prc.currentStage)
        mutableStateOf(
            wbRows.ifEmpty {
                listOf(QcParameterRow(parameter = "OD / Bore", specification = "As per Drg", tolMin = "-0.10", tolMax = "+0.10", result = "OK"))
            }
        )
    }

    val empOptions = remember(employees) { employees.map { SearchableOption(it.name, it.name, "${it.empCode} • ${it.department}") } }
    val machineOptions = remember(machines) { machines.map { SearchableOption(it.name, it.name, it.code) } }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = if (inspectionType == "SAR") "First Piece Inspection (SAR)" else "Line Inspection (IPR)",
        confirmLabel = "Save $inspectionType Report",
        onDismiss = onDismiss,
        onConfirm = {
            val sQty = samplingQtyText.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0
            val cleanRows = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() || it.reading.isNotBlank() }
            val det = QualityDetails(parameters = cleanRows)
            onSave(
                QcRecord(
                    reportNo = nextReportNo,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = prc.prcNo,
                    batchNo = prc.batchNo,
                    heatNo = prc.heatNo,
                    productName = prc.productName,
                    customerName = prc.customerName,
                    testCategory = inspectionType,
                    testMethod = if (inspectionType == "SAR") "FIRST_PIECE_SAR" else "LINE_INSPECTION_IPR",
                    inspectedQty = sQty,
                    acceptedQty = if (result == "PASS") sQty else 0.0,
                    rejectedQty = if (result == "FAIL") sQty else 0.0,
                    inspectorName = inspectorName,
                    result = result,
                    remarks = remarks.trim(),
                    qcModule = inspectionType,
                    subStatus = "COMPLETED",
                    refDocNo = prc.prcNo,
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
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${prc.prcNo} • ${prc.productName}", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("Process: $processName | Batch: ${prc.batchNo.ifBlank { "-" }} | PRC Date: ${prc.prcDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it }, "Date *", modifier = Modifier.weight(1f))
            ErpTextField(inspTime, { inspTime = it }, "Time *", modifier = Modifier.weight(0.8f))
            ErpTextField(samplingQtyText, { samplingQtyText = it }, "Sample Qty", modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ErpTextField(processName, { processName = it }, "Process Stage", modifier = Modifier.weight(1f))
            if (workbenchData?.inspectionParams?.isNotEmpty() == true) {
                OutlinedButton(
                    onClick = {
                        val refreshed = ItemWorkbenchCatalog.toQcParameterRows(workbenchData.inspectionParams, processName)
                        if (refreshed.isNotEmpty()) paramRows = refreshed
                    }
                ) {
                    Text("Sync Stage Specs")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField("Operator", operatorName, empOptions, { operatorName = it }, allowCustom = true, modifier = Modifier.weight(1f))
            ErpSearchableDropdownField("Machine", machineName, machineOptions, { machineName = it }, allowCustom = true, modifier = Modifier.weight(1f))
        }
        QualityParameterRowsEditor(
            rows = paramRows,
            gaugeOptions = gaugeOptions,
            multiSample = false,
            onChange = { paramRows = it }
        )
        ErpDropdownField("Overall Result", result, listOf("PASS", "HOLD", "FAIL"), { result = it })
        ErpTextField(remarks, { remarks = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
fun VendorInspectionDialog(
    challan: OutsourceChallanRecord,
    nextReportNo: String,
    today: String,
    gauges: List<ConfigMasterRecord>,
    itemsList: List<ItemRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    inspectorName: String,
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var inspDate by remember { mutableStateOf(today) }
    var samplingQtyText by remember { mutableStateOf("5") }
    var result by remember { mutableStateOf("PASS") }
    var remarks by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var paramRows by remember(challan.id, challan.productName, challan.processName, itemsList, bomDefinitions) {
        val wb = ItemWorkbenchCatalog.resolveWorkbench(challan.productName, itemsList, bomDefinitions)
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(wb?.inspectionParams.orEmpty(), challan.processName)
        mutableStateOf(
            wbRows.ifEmpty {
                listOf(QcParameterRow(parameter = "Dimension Check", specification = "As per Drg", result = "OK"))
            }
        )
    }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = "Vendor Inspection — ${challan.challanNo}",
        confirmLabel = "Save Inspection",
        onDismiss = onDismiss,
        onConfirm = {
            val qty = if (challan.okQty > 0) challan.okQty else challan.challanQty
            val sQty = samplingQtyText.toDoubleOrNull() ?: 0.0
            val capErr = if (qty > 0.0) {
                ErpValidation.validateSingleQtyWithinCap(sQty, qty, "Sampling Qty", "Inspected Qty")
            } else if (sQty <= 0.0) {
                "Sampling Qty must be greater than 0."
            } else null
            if (capErr != null) {
                errorText = capErr
                return@ErpFormDialog
            }
            val det = QualityDetails(
                challanNo = challan.challanNo,
                challanDate = challan.challanDate,
                parameters = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() }
            )
            onSave(
                QcRecord(
                    reportNo = nextReportNo,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = challan.prcNo,
                    batchNo = challan.batchNo,
                    productName = challan.productName,
                    testCategory = "VENDOR_INSPECTION",
                    testMethod = "VENDOR_JOBWORK_QC",
                    inspectedQty = qty,
                    acceptedQty = if (result == "PASS") qty else 0.0,
                    rejectedQty = if (result == "FAIL") qty else 0.0,
                    inspectorName = inspectorName,
                    result = result,
                    remarks = remarks.trim(),
                    qcModule = "VENDOR_INSPECTION",
                    subStatus = "COMPLETED",
                    refDocNo = challan.challanNo,
                    partyName = challan.vendorName,
                    processName = challan.processName,
                    samplingQty = sQty,
                    detailsJson = GvplQualityCatalog.serializeDetails(det)
                )
            )
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Surface(shape = RoundedCornerShape(6.dp), color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${challan.productName} (${challan.processName})", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                Text("Vendor: ${challan.vendorName} | PRC: ${challan.prcNo} | Qty: ${ErpFormatters.qty(if (challan.okQty > 0) challan.okQty else challan.challanQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it }, "Date *", modifier = Modifier.weight(1f))
            ErpTextField(samplingQtyText, { samplingQtyText = it; errorText = null }, "Sampling Qty *", modifier = Modifier.weight(1f))
        }
        QualityParameterRowsEditor(rows = paramRows, gaugeOptions = gaugeOptions, multiSample = true, onChange = { paramRows = it })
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
    onDismiss: () -> Unit,
    onSave: (QcRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var inspDate by remember { mutableStateOf(today) }
    var batchNo by remember { mutableStateOf(batchDefault) }
    var prcNo by remember { mutableStateOf(prcNoDefault) }
    var revNo by remember { mutableStateOf("00") }
    var samplingQtyText by remember { mutableStateOf("5") }
    var result by remember { mutableStateOf("PASS") }
    var remarks by remember { mutableStateOf("") }
    var paramRows by remember(itemName, itemsList, bomDefinitions) {
        val wb = ItemWorkbenchCatalog.resolveWorkbench(itemName, itemsList, bomDefinitions)
        val wbRows = ItemWorkbenchCatalog.toQcParameterRows(wb?.inspectionParams.orEmpty())
        mutableStateOf(
            wbRows.ifEmpty {
                listOf(QcParameterRow(parameter = "End-to-End / Visual", specification = "ASME B16.10", result = "OK"))
            }
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val batchOptions = remember(prcs) {
        prcs.filter { it.batchNo.isNotBlank() || it.prcNo.isNotBlank() }.map {
            val b = it.batchNo.ifBlank { it.prcNo }
            SearchableOption(b, b, "${it.prcNo} • ${it.productName}")
        }
    }
    val gaugeOptions = remember(gauges) { gauges.map { SearchableOption(it.name, it.name, it.code) } }

    ErpFormDialog(
        title = "PDI Inspection — $soNo",
        confirmLabel = "Save PDI Inspection",
        onDismiss = onDismiss,
        onConfirm = {
            if (revNo.isBlank()) {
                errorText = "Rev No. is required."
                return@ErpFormDialog
            }
            val sQty = samplingQtyText.toDoubleOrNull() ?: 0.0
            val capErr = if (soQty > 0.0) {
                ErpValidation.validateSingleQtyWithinCap(sQty, soQty, "Sampling Qty", "SO Qty")
            } else if (sQty <= 0.0) {
                "Sampling Qty must be greater than 0."
            } else null
            if (capErr != null) {
                errorText = capErr
                return@ErpFormDialog
            }
            val det = QualityDetails(
                soNo = soNo,
                soDate = soDate,
                revNo = revNo.trim(),
                parameters = paramRows.filter { it.parameter.isNotBlank() || it.specification.isNotBlank() }
            )
            onSave(
                QcRecord(
                    reportNo = nextReportNo,
                    inspectionDate = inspDate.trim().ifBlank { today },
                    prcNo = prcNo.trim(),
                    batchNo = batchNo.trim(),
                    productName = itemName,
                    customerName = customerName,
                    testCategory = "PDI",
                    testMethod = "PRE_DISPATCH_INSPECTION",
                    inspectedQty = soQty,
                    acceptedQty = if (result == "PASS") soQty else 0.0,
                    rejectedQty = if (result == "FAIL") soQty else 0.0,
                    inspectorName = inspectorName,
                    result = result,
                    remarks = remarks.trim(),
                    qcModule = "PDI",
                    subStatus = "DONE",
                    refDocNo = soNo,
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
                Text("Customer: $customerName | SO: $soNo | SO Qty: ${ErpFormatters.qty(soQty)}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(inspDate, { inspDate = it }, "Date *", modifier = Modifier.weight(1f))
            ErpSearchableDropdownField("Batch No. *", batchNo, batchOptions, { b ->
                batchNo = b
                prcs.firstOrNull { it.batchNo.equals(b, true) || it.prcNo.equals(b, true) }?.let { prcNo = it.prcNo }
            }, allowCustom = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(revNo, { revNo = it; errorText = null }, "Rev No. *", modifier = Modifier.weight(1f))
            ErpTextField(samplingQtyText, { samplingQtyText = it; errorText = null }, "Sampling Qty *", modifier = Modifier.weight(1f))
        }
        QualityParameterRowsEditor(rows = paramRows, gaugeOptions = gaugeOptions, multiSample = true, onChange = { paramRows = it })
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
            ErpTextField(firDate, { firDate = it }, "FIR Date *", modifier = Modifier.weight(1f))
            ErpTextField(lotQtyText, { lotQtyText = it; errorText = null }, "Lot Qty *", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun FinalInspectionCompleteDialog(
    lot: QcRecord,
    isAdmin: Boolean = false,
    onDismiss: () -> Unit,
    onComplete: (acceptedQty: Double, rejectedQty: Double, remark: String, adminOverride: Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    val isLocked = lot.subStatus.equals("COMPLETED", ignoreCase = true)
    var pendingOverridePair by remember(lot.id) { mutableStateOf<Pair<Double, Double>?>(null) }
    var accText by remember(lot.id) { mutableStateOf(if (isLocked) lot.acceptedQty.toString() else lot.inspectedQty.toString()) }
    var rejText by remember(lot.id) { mutableStateOf(if (isLocked) lot.rejectedQty.toString() else "0") }
    var remark by remember(lot.id) { mutableStateOf(lot.remarks) }
    var errorText by remember(lot.id) { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (isLocked) "Admin Override FIR — ${lot.reportNo}" else "Complete Final Inspection — ${lot.reportNo}",
        confirmLabel = if (isLocked) "Override FIR" else "Complete & Credit Stock",
        onDismiss = onDismiss,
        confirmEnabled = !isLocked || isAdmin,
        onConfirm = {
            val acc = if (accText.isBlank()) 0.0 else accText.toDoubleOrNull() ?: -1.0
            val rej = if (rejText.isBlank()) 0.0 else rejText.toDoubleOrNull() ?: -1.0
            val check = ErpValidation.validateBreakdownWithinLimit(
                parts = listOf("Accepted Qty" to acc, "Rejected Qty" to rej),
                maxQty = lot.inspectedQty,
                docLabel = "Lot Qty"
            )
            if (!check.valid) {
                errorText = check.error
                return@ErpFormDialog
            }
            if (isLocked) {
                pendingOverridePair = acc to rej
            } else {
                onComplete(acc, rej, remark, false)
            }
        }
    ) {
        QualityDialogErrorBanner(errorText)
        Text("${lot.productName} (${lot.prcNo}) • Lot Qty: ${ErpFormatters.qty(lot.inspectedQty)}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(accText, { accText = it; errorText = null }, "Accepted / Ok Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejText, { rejText = it; errorText = null }, "Rejected Qty", modifier = Modifier.weight(1f))
        }
        val liveCheck = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf(
                "Accepted Qty" to (if (accText.isBlank()) 0.0 else accText.toDoubleOrNull() ?: -1.0),
                "Rejected Qty" to (if (rejText.isBlank()) 0.0 else rejText.toDoubleOrNull() ?: -1.0)
            ),
            maxQty = lot.inspectedQty,
            docLabel = "Lot Qty"
        )
        Text(
            text = "Checked: ${ErpFormatters.qty(liveCheck.sum)} / Lot ${ErpFormatters.qty(lot.inspectedQty)} | Remaining: ${ErpFormatters.qty(liveCheck.remaining)}",
            style = MaterialTheme.typography.labelSmall,
            color = if (liveCheck.valid) t.successInk else t.dangerInk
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
                        onComplete(acc, rej, remark, true)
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
            if (code.isBlank() || description.isBlank()) {
                errorText = "Gauge Code and Description are required."
                return@ErpFormDialog
            }
            val freq = freqMonthsText.toIntOrNull()?.coerceIn(1, 120) ?: 12
            val finalDue = dueDate.trim().ifBlank { GvplQualityCatalog.computeNextDueDate(calDate, freq) }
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
            ErpDropdownField("Status", subStatus, listOf("IN_STOCK", "NEW_INWARD", "ISSUED", "IN_CALIBRATION", "REJECTED", "NON_USE"), { subStatus = it }, modifier = Modifier.weight(1.1f))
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
            ErpTextField(freqMonthsText, { freqMonthsText = it }, "Freq (Months)", modifier = Modifier.weight(0.8f))
            ErpTextField(location, { location = it }, "Location", modifier = Modifier.weight(1.2f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(certNo, { certNo = it }, "Certificate No", modifier = Modifier.weight(1f))
            ErpDropdownField("Required", required, listOf("Yes", "No"), { required = it }, modifier = Modifier.weight(0.7f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(calDate, { calDate = it }, "Cal Date", modifier = Modifier.weight(1f))
            ErpTextField(dueDate, { dueDate = it }, "Due Date", modifier = Modifier.weight(1f))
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
    onDismiss: () -> Unit,
    onComplete: (certNo: String, calDate: String, remark: String) -> Unit
) {
    var certNo by remember { mutableStateOf("") }
    var calDate by remember { mutableStateOf(today) }
    var remark by remember { mutableStateOf(challan.remarks) }

    ErpFormDialog(
        title = "Receive & Complete QC Challan — ${challan.reportNo}",
        confirmLabel = "Mark Completed",
        onDismiss = onDismiss,
        onConfirm = { onComplete(certNo, calDate, remark) }
    ) {
        Text("${challan.refDocNo} — ${challan.productName}", style = MaterialTheme.typography.titleSmall)
        Text("Linked gauge (if any) will automatically return to In Stock with refreshed Calibration Due Date.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(certNo, { certNo = it }, "Calibration Cert No.", modifier = Modifier.weight(1f))
            ErpTextField(calDate, { calDate = it }, "Cal / Return Date", modifier = Modifier.weight(1f))
        }
        ErpTextField(remark, { remark = it }, "Completion Remark", singleLine = false, minLines = 2)
    }
}

@Composable
private fun QualityParameterRowsEditor(
    rows: List<QcParameterRow>,
    gaugeOptions: List<SearchableOption>,
    multiSample: Boolean,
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
                onClick = { onChange(rows + QcParameterRow(result = "OK")) }
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add Row")
            }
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
                        if (rows.size > 1) {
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
                        ErpDropdownField("Result", row.result, listOf("OK", "NOT OK"), { v -> onChange(rows.mapIndexed { i, r -> if (i == idx) r.copy(result = v) else r }) }, modifier = Modifier.weight(1f))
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
private fun QualityDialogErrorBanner(message: String?) {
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
