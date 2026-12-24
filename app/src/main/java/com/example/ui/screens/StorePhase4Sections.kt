package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CompanyInfo
import com.example.data.FinancialYearHelper
import com.example.data.GateAndAuditRecord
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.data.StoreValidation
import com.example.services.ShareAndLabelService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.KpiTile
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorePhase4Section(
    section: String, // GATE_CONTROL | PHYSICAL_AUDIT | SCRAP_REGISTER
    records: List<GateAndAuditRecord>,
    items: List<ItemRecord>,
    parties: List<PartyRecord>,
    company: CompanyInfo?,
    searchQuery: String,
    selectedFy: String = FinancialYearHelper.computeIndianFy(),
    isAdmin: Boolean,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    canDelete: Boolean,
    externalAddRequestCounter: Int,
    onSaveRecord: (GateAndAuditRecord) -> Unit,
    onApproveAudit: (GateAndAuditRecord, Boolean) -> Unit,
    onDeleteRecord: (GateAndAuditRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val q = searchQuery.trim()

    var gateFilter by remember { mutableStateOf("ALL") }
    var editingRec by remember { mutableStateOf<GateAndAuditRecord?>(null) }
    var dialogMode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalAddRequestCounter) {
        if (externalAddRequestCounter > 0) {
            editingRec = null
            dialogMode = when (section) {
                "PHYSICAL_AUDIT" -> "STOCK_AUDIT"
                "SCRAP_REGISTER" -> "SCRAP_REGISTER"
                else -> "RGP"
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (section) {
            "GATE_CONTROL" -> {
                val gateRows = remember(records, gateFilter, q) {
                    val types = if (gateFilter == "ALL") listOf("GATE_INWARD", "GATE_OUTWARD", "VISITOR", "RGP", "NRGP") else listOf(gateFilter)
                    records.filter {
                        it.recordType in types &&
                            (q.isBlank() || it.docNo.contains(q, true) || it.partyName.contains(q, true) || it.vehicleNo.contains(q, true) || it.itemName.contains(q, true))
                    }
                }
                val openRgpCount = records.count { it.recordType == "RGP" && it.status !in listOf("RETURNED", "CLOSED") }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        title = "Gate Logs & Passes",
                        value = gateRows.size.toString(),
                        subtitle = "Inward / Outward / Visitors / Passes",
                        icon = GvplIcons.PackingDispatch,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Open RGP Pending",
                        value = openRgpCount.toString(),
                        subtitle = "Returnable tools & dies outside",
                        icon = GvplIcons.AlertTriangle,
                        accentColor = if (openRgpCount > 0) t.warningInk else t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                }

                FilterChipStrip(
                    options = listOf(
                        "ALL" to "All Gate Logs",
                        "RGP" to "RGP",
                        "NRGP" to "NRGP",
                        "GATE_INWARD" to "Gate In",
                        "GATE_OUTWARD" to "Gate Out",
                        "VISITOR" to "Visitors"
                    ),
                    selectedKey = gateFilter,
                    onSelect = { gateFilter = it },
                    testTagPrefix = "store_gate_filter"
                )

                if (gateRows.isEmpty()) {
                    EmptyStateCard(
                        title = "No Gate Control / RGP Logs Yet",
                        subtitle = "Track truck inward/outward, security visitors, and Returnable/Non-Returnable Gate Passes (RGP/NRGP)."
                    )
                } else {
                    gateRows.forEach { rec ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${rec.docNo} • ${rec.recordType.replace('_', ' ')}", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(rec.partyName.ifBlank { rec.driverName.ifBlank { "Security Log" } }, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(
                                    label = rec.status,
                                    tone = when (rec.status) {
                                        "RETURNED", "CLOSED" -> BadgeTone.SUCCESS
                                        "OPEN" -> BadgeTone.WARNING
                                        else -> BadgeTone.INFO
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Date / Time", "${rec.entryDate} ${rec.entryTime} | Vehicle: ${rec.vehicleNo.ifBlank { "-" }}", isMono = true)
                            if (rec.itemName.isNotBlank()) KeyValueLine("Material / Qty", "${rec.itemName} (${rec.qty} ${rec.uom})")
                            if (rec.expectedReturnDate.isNotBlank()) KeyValueLine("Expected Return", rec.expectedReturnDate, isMono = true)
                            if (rec.remark.isNotBlank()) KeyValueLine("Purpose / Remark", rec.remark)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { ShareAndLabelService.printGatePassPdf(context, company, rec) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("gate_print_${rec.id}")
                                ) {
                                    Text("Print Gate Pass PDF")
                                }
                                if (canModify) {
                                    OutlinedButton(
                                        onClick = {
                                            editingRec = rec
                                            dialogMode = rec.recordType
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("gate_edit_${rec.id}")
                                    ) {
                                        Text("Edit")
                                    }
                                }
                                if (canModify && rec.recordType == "RGP" && rec.status !in listOf("RETURNED", "CLOSED")) {
                                    Button(
                                        onClick = { onSaveRecord(rec.copy(status = "RETURNED", actualReturnDate = Phase4Engines.todayStr())) },
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("gate_return_${rec.id}")
                                    ) {
                                        Text("Mark Returned")
                                    }
                                }
                                if (canDelete) {
                                    OutlinedButton(onClick = { onDeleteRecord(rec) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Delete", color = t.dangerInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "PHYSICAL_AUDIT" -> {
                val audits = remember(records, q) {
                    records.filter {
                        it.recordType == "STOCK_AUDIT" &&
                            (q.isBlank() || it.docNo.contains(q, true) || it.itemName.contains(q, true) || it.approvalStatus.contains(q, true))
                    }
                }
                val pendingCount = audits.count { it.approvalStatus == "PENDING" }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        title = "Pending Admin Approval",
                        value = pendingCount.toString(),
                        subtitle = "Variance adjustments require Admin approval",
                        icon = GvplIcons.AlertTriangle,
                        accentColor = if (pendingCount > 0) t.warningInk else t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Total Audit Logs",
                        value = audits.size.toString(),
                        subtitle = "Auto-posts STOCK_ADJUSTMENT",
                        icon = GvplIcons.AuditHistory,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (audits.isEmpty()) {
                    EmptyStateCard(
                        title = "No Physical Stock Audits Submitted",
                        subtitle = "Count physical rack stock vs system stock. Variance adjustments await Admin approval before changing Store balance."
                    )
                } else {
                    audits.forEach { aud ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${aud.docNo} • ${aud.entryDate}", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text(aud.itemName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge(
                                    label = aud.approvalStatus,
                                    tone = when (aud.approvalStatus) {
                                        "APPROVED" -> BadgeTone.SUCCESS
                                        "REJECTED" -> BadgeTone.DANGER
                                        else -> BadgeTone.WARNING
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("System Stock / Physical Count", "${aud.systemQty} ${aud.uom} -> ${aud.physicalQty} ${aud.uom}", isMono = true)
                            KeyValueLine("Variance", "${if (aud.varianceQty >= 0) "+" else ""}${aud.varianceQty} ${aud.uom}", isMono = true)
                            if (aud.approvedBy.isNotBlank()) KeyValueLine("Reviewed By", aud.approvedBy)
                            if (aud.remark.isNotBlank()) KeyValueLine("Audit Note", aud.remark)
                            if (isAdmin && aud.approvalStatus == "PENDING") {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onApproveAudit(aud, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("audit_approve_${aud.id}")
                                    ) {
                                        Text("Approve & Adjust Stock")
                                    }
                                    OutlinedButton(
                                        onClick = { onApproveAudit(aud, false) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("audit_reject_${aud.id}")
                                    ) {
                                        Text("Reject", color = t.dangerInk)
                                    }
                                    if (canDelete) {
                                        OutlinedButton(onClick = { onDeleteRecord(aud) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                            Text("Delete", color = t.dangerInk)
                                        }
                                    }
                                }
                            } else if (!isAdmin && aud.approvalStatus == "PENDING") {
                                Spacer(Modifier.height(4.dp))
                                Text("Waiting for GVPL Admin approval to post stock adjustment.", style = MaterialTheme.typography.labelSmall, color = t.warningInk)
                            } else if (isAdmin && canDelete) {
                                Spacer(Modifier.height(6.dp))
                                OutlinedButton(onClick = { onDeleteRecord(aud) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Delete", color = t.dangerInk)
                                }
                            }
                        }
                    }
                }
            }

            "SCRAP_REGISTER" -> {
                val scraps = remember(records, q) {
                    records.filter {
                        it.recordType == "SCRAP_REGISTER" &&
                            (q.isBlank() || it.docNo.contains(q, true) || it.itemName.contains(q, true) || it.alloyGrade.contains(q, true) || it.partyName.contains(q, true))
                    }
                }
                val totalNetKg = scraps.sumOf { it.netWeightKg }
                val totalVal = scraps.sumOf { it.totalValue }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        title = "Total Metal Scrap Wt",
                        value = "${Phase4Engines.fmtInr(totalNetKg)} Kg",
                        subtitle = "${scraps.size} weighbridge/drum entries",
                        icon = GvplIcons.Store,
                        accentColor = t.warningInk,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Scrap Recovery Value",
                        value = "INR ${Phase4Engines.fmtInr(totalVal)}",
                        subtitle = "SS304 / SS316 / A105 turnings & rejections",
                        icon = GvplIcons.AuditHistory,
                        accentColor = t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (scraps.isEmpty()) {
                    EmptyStateCard(
                        title = "No Scrap Register Entries",
                        subtitle = "Log SS 304, SS 316, Carbon Steel CNC turnings & rejected casting lots with Gross/Tare/Net weights."
                    )
                } else {
                    scraps.forEach { sc ->
                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${sc.docNo} • ${sc.entryDate}", style = MonoCodeStyle, color = t.accentPrimary)
                                    Text("${sc.itemName} (${sc.alloyGrade.ifBlank { "Alloy" }})", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                                }
                                StatusBadge("INR ${Phase4Engines.fmtInr(sc.totalValue)}", BadgeTone.SUCCESS)
                            }
                            Spacer(Modifier.height(6.dp))
                            KeyValueLine("Gross / Tare / Net Wt", "${sc.grossWeightKg} / ${sc.tareWeightKg} / ${sc.netWeightKg} Kg @ INR ${sc.ratePerUnit}/Kg", isMono = true)
                            if (sc.partyName.isNotBlank()) KeyValueLine("Scrap Buyer / Vehicle", "${sc.partyName} (${sc.vehicleNo.ifBlank { "-" }})")
                            if (canModify || canDelete) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (canModify) {
                                        OutlinedButton(
                                            onClick = {
                                                editingRec = sc
                                                dialogMode = "SCRAP_REGISTER"
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("scrap_edit_${sc.id}")
                                        ) {
                                            Text("Edit")
                                        }
                                    }
                                    if (canDelete) {
                                        OutlinedButton(onClick = { onDeleteRecord(sc) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                            Text("Delete", color = t.dangerInk)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    dialogMode?.let { mode ->
        StorePhase4Dialog(
            initialMode = mode,
            editing = editingRec,
            existingRecords = records,
            section = section,
            selectedFy = selectedFy,
            items = items,
            parties = parties,
            onSave = { rec ->
                onSaveRecord(rec)
                dialogMode = null
                editingRec = null
            },
            onDismiss = {
                dialogMode = null
                editingRec = null
            }
        )
    }
}

@Composable
private fun StorePhase4Dialog(
    initialMode: String,
    editing: GateAndAuditRecord?,
    existingRecords: List<GateAndAuditRecord>,
    section: String,
    selectedFy: String,
    items: List<ItemRecord>,
    parties: List<PartyRecord>,
    onSave: (GateAndAuditRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultDocNo = remember(editing, initialMode, existingRecords, selectedFy) {
        if (editing != null && editing.docNo.isNotBlank()) {
            editing.docNo
        } else {
            val pref = when (initialMode) {
                "GATE_INWARD" -> "GIN"
                "GATE_OUTWARD" -> "GOUT"
                "VISITOR" -> "VIS"
                "RGP" -> "RGP"
                "NRGP" -> "NRGP"
                "STOCK_AUDIT" -> "AUD"
                "SCRAP_REGISTER" -> "SCR"
                else -> "GATE"
            }
            FinancialYearHelper.nextFyScopedDocNo(
                pref,
                selectedFy,
                existingRecords.filter { it.recordType.equals(initialMode, true) }.map { it.docNo },
                3
            )
        }
    }

    var recordType by remember { mutableStateOf(editing?.recordType?.ifBlank { initialMode } ?: initialMode) }
    var docNo by remember { mutableStateOf(defaultDocNo) }
    var entryDate by remember { mutableStateOf(editing?.entryDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var partyName by remember { mutableStateOf(editing?.partyName ?: "") }
    var vehicleNo by remember { mutableStateOf(editing?.vehicleNo ?: "") }
    var driverName by remember { mutableStateOf(editing?.driverName ?: "") }
    var driverPhone by remember { mutableStateOf(editing?.driverPhone ?: "") }
    var refDocNo by remember { mutableStateOf(editing?.refDocNo ?: "") }
    var itemName by remember { mutableStateOf(editing?.itemName ?: "") }
    var alloyGrade by remember { mutableStateOf(editing?.alloyGrade?.ifBlank { "SS 304" } ?: "SS 304") }
    var qty by remember { mutableStateOf(editing?.qty?.let { if (it > 0.0) it.toString() else "1" } ?: "1") }
    var uom by remember { mutableStateOf(editing?.uom?.ifBlank { "NOS" } ?: "NOS") }
    var expectedReturnDate by remember { mutableStateOf(editing?.expectedReturnDate ?: "") }
    var systemQty by remember { mutableStateOf(editing?.systemQty?.toString() ?: "0") }
    var physicalQty by remember { mutableStateOf(editing?.physicalQty?.toString() ?: "0") }
    var grossWt by remember { mutableStateOf(editing?.grossWeightKg?.toString() ?: "0") }
    var tareWt by remember { mutableStateOf(editing?.tareWeightKg?.toString() ?: "0") }
    var ratePerKg by remember { mutableStateOf(editing?.ratePerUnit?.toString() ?: "0") }
    var remark by remember { mutableStateOf(editing?.remark ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val itemOptions = remember(items) {
        items.map { SearchableOption(it.itemName, it.itemName, "${it.itemCode} | Stock: ${it.stockQty} ${it.uom}") }
    }
    val partyOptions = remember(parties) {
        parties.map { SearchableOption(it.companyName, it.companyName, it.city) }
    }

    ErpFormDialog(
        title = when {
            editing != null -> "Edit ${recordType.replace('_', ' ')} — ${editing.docNo}"
            section == "PHYSICAL_AUDIT" -> "Submit Physical Stock Audit"
            section == "SCRAP_REGISTER" -> "Log Metal Scrap Entry"
            else -> "New Gate Log / RGP / NRGP"
        },
        onDismiss = onDismiss,
        confirmEnabled = if (section == "PHYSICAL_AUDIT" || section == "SCRAP_REGISTER") itemName.isNotBlank() else (partyName.isNotBlank() || driverName.isNotBlank()),
        onConfirm = {
            val g = grossWt.toDoubleOrNull() ?: 0.0
            val tr = tareWt.toDoubleOrNull() ?: 0.0
            val net = StoreValidation.roundQty((g - tr).coerceAtLeast(0.0))
            val rate = ratePerKg.toDoubleOrNull() ?: 0.0
            val liveSys = if (recordType == "STOCK_AUDIT") {
                items.firstOrNull { it.itemName.trim().equals(itemName.trim(), true) }?.stockQty ?: (systemQty.toDoubleOrNull() ?: 0.0)
            } else {
                systemQty.toDoubleOrNull() ?: 0.0
            }
            val phyQ = physicalQty.toDoubleOrNull() ?: 0.0
            val qVal = qty.toDoubleOrNull() ?: 0.0
            val candidate = (editing ?: GateAndAuditRecord(recordType = recordType)).copy(
                recordType = recordType,
                docNo = docNo.trim(),
                entryDate = entryDate.trim(),
                partyName = partyName.trim(),
                vehicleNo = vehicleNo.trim().uppercase(),
                driverName = driverName.trim(),
                driverPhone = driverPhone.trim(),
                refDocNo = refDocNo.trim(),
                itemName = itemName.trim(),
                alloyGrade = alloyGrade.trim(),
                qty = qVal,
                uom = uom.trim().ifBlank { "NOS" },
                grossWeightKg = g,
                tareWeightKg = tr,
                netWeightKg = net,
                ratePerUnit = rate,
                totalValue = if (recordType == "SCRAP_REGISTER") StoreValidation.roundQty(net * rate) else 0.0,
                expectedReturnDate = expectedReturnDate.trim(),
                systemQty = liveSys,
                physicalQty = phyQ,
                varianceQty = StoreValidation.roundQty(phyQ - liveSys),
                approvalStatus = if (recordType == "STOCK_AUDIT") editing?.approvalStatus?.takeIf { it.isNotBlank() } ?: "PENDING" else "NA",
                status = editing?.status?.ifBlank { "OPEN" } ?: "OPEN",
                remark = remark.trim()
            )
            val err = StoreValidation.validateGateAuditScrapInput(candidate, existingRecords)
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            onSave(candidate)
        }
    ) {
        if (!errorText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MutedCrimson.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, MutedCrimson.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedCrimson,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it; errorText = null }, "Document No. *", modifier = Modifier.weight(1f))
            ErpTextField(entryDate, { entryDate = it; errorText = null }, "Entry Date *", modifier = Modifier.weight(1f))
        }
        if (section == "GATE_CONTROL") {
            ErpDropdownField(
                label = "Entry Type",
                selectedValue = recordType,
                options = listOf("RGP", "NRGP", "GATE_INWARD", "GATE_OUTWARD", "VISITOR"),
                onSelect = { recordType = it; errorText = null },
                enabled = editing == null
            )
            ErpSearchableDropdownField("Party / Vendor / Visitor *", partyName, partyOptions, { partyName = it; errorText = null }, allowCustom = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No", modifier = Modifier.weight(1f))
                ErpTextField(refDocNo, { refDocNo = it }, "Challan / PO Ref", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(driverName, { driverName = it }, "Driver / Visitor Name", modifier = Modifier.weight(1f))
                ErpTextField(driverPhone, { driverPhone = it; errorText = null }, "Phone", modifier = Modifier.weight(1f))
            }
            ErpSearchableDropdownField("Material / Tool / Asset", itemName, itemOptions, { itemName = it }, allowCustom = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(qty, { qty = it; errorText = null }, "Qty", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.8f))
                ErpTextField(uom, { uom = it }, "UOM", modifier = Modifier.weight(0.7f))
                if (recordType == "RGP") {
                    ErpTextField(expectedReturnDate, { expectedReturnDate = it; errorText = null }, "Due Return", placeholder = "dd-MM-yyyy", modifier = Modifier.weight(1.2f))
                }
            }
        } else if (section == "PHYSICAL_AUDIT") {
            ErpSearchableDropdownField(
                label = "Store Item *",
                selectedValue = itemName,
                options = itemOptions,
                onSelect = { chosen ->
                    itemName = chosen
                    errorText = null
                    items.firstOrNull { it.itemName.equals(chosen, true) }?.let { it ->
                        systemQty = it.stockQty.toString()
                        uom = it.uom.ifBlank { "NOS" }
                    }
                },
                allowCustom = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(systemQty, {}, "System Stock (Auto)", keyboardType = KeyboardType.Decimal, enabled = false, modifier = Modifier.weight(1f))
                ErpTextField(physicalQty, { physicalQty = it; errorText = null }, "Physical Count *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(uom, { uom = it }, "UOM", modifier = Modifier.weight(0.6f))
            }
        } else {
            ErpDropdownField("Alloy / Material Grade", alloyGrade, listOf("SS 304", "SS 316", "A105 / Carbon Steel", "WCB / Casting", "Brass / Bronze", "Mixed Scrap"), { alloyGrade = it })
            ErpTextField(itemName, { itemName = it; errorText = null }, "Scrap Description *", placeholder = "e.g. CNC Turning Borings / Rejected Valve Bodies")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(grossWt, { grossWt = it; errorText = null }, "Gross Kg", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(tareWt, { tareWt = it; errorText = null }, "Tare Kg", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(ratePerKg, { ratePerKg = it; errorText = null }, "Rate / Kg", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField("Scrap Buyer / Yard", partyName, partyOptions, { partyName = it }, allowCustom = true, modifier = Modifier.weight(1.2f))
                ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No", modifier = Modifier.weight(0.8f))
            }
        }
        ErpTextField(remark, { remark = it }, "Remarks / Notes")
    }
}
