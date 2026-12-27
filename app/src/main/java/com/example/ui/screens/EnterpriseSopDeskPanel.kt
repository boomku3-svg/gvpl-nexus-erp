package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BomDefinitionRecord
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.data.OutsourceChallanRecord
import com.example.data.OutsourceScoMeta
import com.example.data.PartyRecord
import com.example.data.ProcessLogEnterpriseMeta
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.QcRecord
import com.example.data.PrcRecord
import com.example.data.SerialSf7AndTraceEngine
import com.example.data.SopDeskStageRow
import com.example.data.StoreTxnRecord
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.MetricPill
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.WarmAmber

@Composable
fun EnterpriseSopDeskSplitDialog(
    prc: PrcRecord,
    itemsList: List<ItemRecord>,
    bomDefinitions: List<BomDefinitionRecord>,
    storeTxns: List<StoreTxnRecord>,
    processLogs: List<ProcessLogRecord>,
    outsourceChallans: List<OutsourceChallanRecord>,
    qcRecords: List<QcRecord>,
    employees: List<EmployeeRecord>,
    parties: List<PartyRecord>,
    configMasters: List<ConfigMasterRecord>,
    stageOptions: List<String>,
    fy: String,
    today: String,
    canWrite: Boolean,
    onDismiss: () -> Unit,
    onAcceptSubmit: (
        stageName: String,
        actionType: String,
        okQty: Double,
        rejQty: Double,
        operatorName: String,
        machineName: String,
        shiftName: String,
        remarkEncoded: String
    ) -> Unit,
    onChallanSubmit: (OutsourceChallanRecord) -> Unit,
    onJumpToMivIssue: (prc: PrcRecord, itemName: String, qty: Double) -> Unit,
    onToggleMaterialPicked: (List<ProductionCatalog.PrcRequiredMaterialLine>) -> Unit = {}
) {
    BackHandler { onDismiss() }
    val t = LocalGvplTheme.current
    var acceptStage by remember { mutableStateOf<SopDeskStageRow?>(null) }
    var challanStage by remember { mutableStateOf<SopDeskStageRow?>(null) }

    val stageRows = remember(prc, processLogs, outsourceChallans, qcRecords, stageOptions) {
        SerialSf7AndTraceEngine.buildSopDeskStageRows(
            prc = prc,
            processLogs = processLogs,
            outsourceChallans = outsourceChallans,
            qcRecords = qcRecords,
            defaultStages = stageOptions
        )
    }

    val bomMaterials = remember(prc, itemsList, bomDefinitions) {
        val matchedItem = itemsList.firstOrNull { it.itemName.equals(prc.productName, true) }
        val bomDef = matchedItem?.let { ItemWorkbenchCatalog.findBomForItem(it, bomDefinitions) }
            ?: bomDefinitions.firstOrNull {
                !it.drawingRev.equals("MRP_RUN", true) && it.parentItemName.equals(prc.productName, true)
            }
        val wb = ItemWorkbenchCatalog.buildDefault(matchedItem, bomDef, itemsList, stageOptions)
        wb.bomMaterials
    }

    val basePrcMaterials = remember(prc, itemsList, bomDefinitions) {
        ProductionCatalog.buildDefaultPrcMaterials(prc, itemsList, bomDefinitions)
    }
    val materialCards = remember(prc, itemsList, storeTxns, bomMaterials, basePrcMaterials) {
        SerialSf7AndTraceEngine.buildSopMaterialCards(
            prc = prc,
            items = itemsList,
            storeTxns = storeTxns,
            bomMaterials = bomMaterials,
            prcMaterials = basePrcMaterials
        )
    }
    val pickedCount = remember(materialCards) { materialCards.count { it.pickedBy.isNotBlank() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .padding(vertical = 18.dp),
            shape = RoundedCornerShape(14.dp),
            color = t.pageBackground,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Surface(color = t.headerSurface, border = BorderStroke(1.dp, t.border)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SOP Desk Split Workbench — ${prc.prcNo}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = GvplRoyalBlue
                            )
                            Text(
                                "${prc.productName} • SO: ${prc.soNo.ifBlank { "SELF" }} • Target: ${ErpFormatters.qty(prc.qty)} NOS",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary
                            )
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("sop_split_close_btn")
                        ) { Text("Close") }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 580.dp)
                ) {
                    item {
                        Text(
                            "1. Process Matrix (IN = Log, OK = Accept)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                    }
                    items(stageRows, key = { "st_${it.seq}_${it.stageName}" }) { row ->
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${row.seq}. ${row.stageName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusBadge(
                                    if (row.prodReqQty <= 0.001) "DONE" else "REQ ${ErpFormatters.qty(row.prodReqQty)}",
                                    if (row.prodReqQty <= 0.001) BadgeTone.SUCCESS else BadgeTone.INFO
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricPill("Outsrc", ErpFormatters.qty(row.outsourcedQty), WarmAmber, Modifier.weight(1f))
                                MetricPill("IN", ErpFormatters.qty(row.inQty), GvplRoyalBlue, Modifier.weight(1f))
                                MetricPill("OK", ErpFormatters.qty(row.okQty), ForestGreen, Modifier.weight(1f))
                                MetricPill("Rej", ErpFormatters.qty(row.rejQty + row.rejFoundQty), MutedCrimson, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricPill("Pend", ErpFormatters.qty(row.pendingProdQty), t.textSecondary, Modifier.weight(1f))
                                MetricPill("Stock", ErpFormatters.qty(row.stockQty), ForestGreen, Modifier.weight(1f))
                                MetricPill("ProdReq", ErpFormatters.qty(row.prodReqQty), GvplRoyalBlue, Modifier.weight(1f))
                            }
                            if (canWrite) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { acceptStage = row },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sop_accept_${row.seq}")
                                    ) { Text("Accept / Log") }
                                    OutlinedButton(
                                        onClick = { challanStage = row },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sop_challan_${row.seq}")
                                    ) { Text("Challan") }
                                }
                            }
                        }
                    }

                    item {
                        HorizontalDivider(color = t.border)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "2. Bin-Sorted Material Picking (${materialCards.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = t.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (materialCards.isNotEmpty()) {
                                StatusBadge("Picked $pickedCount/${materialCards.size}", if (pickedCount == materialCards.size) BadgeTone.SUCCESS else BadgeTone.INFO)
                            }
                        }
                    }

                    if (materialCards.isEmpty()) {
                        item {
                            Text(
                                "No BOM material cards linked for ${prc.productName}. Define BOM components in Item Master.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                    } else {
                        items(materialCards, key = { "mat_${it.rackBin}_${it.itemName}_${it.stageUsed}" }) { card ->
                            val isPicked = card.pickedBy.isNotBlank()
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(card.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Bin: ${card.rackBin} • Stage: ${card.stageUsed} • ${card.uom}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textSecondary
                                        )
                                        if (isPicked) {
                                            Text(
                                                "Picked by ${card.pickedBy} (${card.pickedAt})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ForestGreen
                                            )
                                        }
                                    }
                                    StatusBadge(
                                        if (card.urQty > 0.001) "UR ${ErpFormatters.qty(card.urQty)}" else "ISSUED",
                                        if (card.urQty > 0.001) BadgeTone.WARNING else BadgeTone.SUCCESS
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    MetricPill("RO", ErpFormatters.qty(card.roQty), GvplRoyalBlue, Modifier.weight(1f))
                                    MetricPill("SO", ErpFormatters.qty(card.soQty), ForestGreen, Modifier.weight(1f))
                                    MetricPill("UR", ErpFormatters.qty(card.urQty), WarmAmber, Modifier.weight(1f))
                                    MetricPill("RS", ErpFormatters.qty(card.rsQty), t.textSecondary, Modifier.weight(1f))
                                }
                                if (canWrite) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = {
                                                val updated = basePrcMaterials.map { line ->
                                                    if (line.itemName.trim().equals(card.itemName.trim(), ignoreCase = true)) {
                                                        line.copy(
                                                            rackBin = line.rackBin.ifBlank { card.rackBin },
                                                            pickedBy = if (isPicked) "" else "Floor Picker",
                                                            pickedAt = if (isPicked) "" else today
                                                        )
                                                    } else line
                                                }
                                                onToggleMaterialPicked(updated)
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sop_pick_${card.itemName.take(12)}")
                                        ) { Text(if (isPicked) "Picked" else "Mark Picked") }
                                        if (card.urQty > 0.001) {
                                            Button(
                                                onClick = { onJumpToMivIssue(prc, card.itemName, card.urQty) },
                                                colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue),
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sop_miv_${card.itemName.take(12)}")
                                            ) { Text("MIV (${ErpFormatters.qty(card.urQty)})") }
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

    acceptStage?.let { row ->
        AcceptForProductionDialog(
            prc = prc,
            stageRow = row,
            employees = employees,
            configMasters = configMasters,
            onDismiss = { acceptStage = null },
            onSubmit = { actionType, okQty, rejQty, op, mc, sh, encodedRemark ->
                onAcceptSubmit(row.stageName, actionType, okQty, rejQty, op, mc, sh, encodedRemark)
                acceptStage = null
            }
        )
    }

    challanStage?.let { row ->
        ChallanRequestForProcessDialog(
            prc = prc,
            stageRow = row,
            parties = parties,
            existingChallans = outsourceChallans,
            fy = fy,
            today = today,
            onDismiss = { challanStage = null },
            onSubmit = { challan ->
                onChallanSubmit(challan)
                challanStage = null
            }
        )
    }
}

@Composable
private fun AcceptForProductionDialog(
    prc: PrcRecord,
    stageRow: SopDeskStageRow,
    employees: List<EmployeeRecord>,
    configMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSubmit: (actionType: String, okQty: Double, rejQty: Double, operatorName: String, machineName: String, shiftName: String, remarkEncoded: String) -> Unit
) {
    BackHandler { onDismiss() }
    val empOptions = remember(employees) {
        employees.filter { it.active }.map { SearchableOption(it.name, it.name, "${it.department} • ${it.designation}", it.empCode) }
    }
    val machineOptions = remember(configMasters) {
        configMasters.filter { it.masterType == "MACHINE" && it.status == "ACTIVE" }
            .map { SearchableOption(it.name, it.name, it.category, it.code) }
    }
    val shifts = remember(configMasters) {
        configMasters.filter { it.masterType == "SHIFT" && it.status == "ACTIVE" }.map { it.name }
            .ifEmpty { listOf("DAY SHIFT", "NIGHT SHIFT", "GENERAL SHIFT") }
    }

    var actionType by remember { mutableStateOf("ACCEPT") }
    var okQty by remember { mutableStateOf(ErpFormatters.qty(if (stageRow.prodReqQty > 0.0) stageRow.prodReqQty else prc.qty)) }
    var rejQty by remember { mutableStateOf("0") }
    var operatorName by remember { mutableStateOf("") }
    var machineName by remember { mutableStateOf("") }
    var shiftName by remember { mutableStateOf(shifts.first()) }
    var startTime by remember { mutableStateOf("09:00") }
    var endTime by remember { mutableStateOf("17:30") }
    var wipHeatLot by remember { mutableStateOf(prc.heatNo.ifBlank { prc.batchNo }) }
    var remark by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Accept / Log — ${stageRow.stageName}",
        confirmLabel = if (actionType == "ACCEPT") "Accept Batch (OK)" else "Log Production (IN)",
        onDismiss = onDismiss,
        onConfirm = {
            val ok = okQty.toDoubleOrNull() ?: 0.0
            val rej = rejQty.toDoubleOrNull() ?: 0.0
            if (ok <= 0.0 && rej <= 0.0) {
                err = "Enter OK Qty or Rejection Qty > 0."
                return@ErpFormDialog
            }
            val encoded = EnterpriseUpgradeEngine.mergeProcessLogMeta(
                plainRemark = remark.ifBlank { "${stageRow.stageName} ${if (actionType == "ACCEPT") "Accepted" else "Logged"}" },
                meta = ProcessLogEnterpriseMeta(
                    startTime = startTime.trim(),
                    endTime = endTime.trim(),
                    wipHeatLot = wipHeatLot.trim()
                )
            )
            onSubmit(actionType, ok, rej, operatorName.trim(), machineName.trim(), shiftName, encoded)
        }
    ) {
        if (err != null) {
            Text(err!!, style = MaterialTheme.typography.labelMedium, color = MutedCrimson)
        }
        ErpDropdownField("Action Mode", actionType, listOf("ACCEPT", "LOG"), { actionType = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(okQty, { okQty = it; err = null }, if (actionType == "ACCEPT") "OK Qty *" else "IN Qty *", modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            ErpTextField(rejQty, { rejQty = it; err = null }, "Rej Qty", modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(startTime, { startTime = it }, "Start Time", modifier = Modifier.weight(1f))
            ErpTextField(endTime, { endTime = it }, "End Time", modifier = Modifier.weight(1f))
        }
        ErpTextField(wipHeatLot, { wipHeatLot = it }, "WIP Heat / Lot No.")
        ErpDropdownField("Shift", shiftName, shifts, { shiftName = it })
        ErpSearchableDropdownField("Operator", operatorName, empOptions, { operatorName = it }, allowCustom = true)
        ErpSearchableDropdownField("Machine", machineName, machineOptions, { machineName = it }, allowCustom = true)
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@Composable
private fun ChallanRequestForProcessDialog(
    prc: PrcRecord,
    stageRow: SopDeskStageRow,
    parties: List<PartyRecord>,
    existingChallans: List<OutsourceChallanRecord>,
    fy: String,
    today: String,
    onDismiss: () -> Unit,
    onSubmit: (OutsourceChallanRecord) -> Unit
) {
    BackHandler { onDismiss() }
    val vendorOptions = remember(parties) {
        parties.sortedBy { it.companyName }.map { SearchableOption(it.companyName, it.companyName, it.city, it.partyType) }
    }
    var scoNo by remember { mutableStateOf(ProductionCatalog.nextOutsourceChallanNumber(existingChallans, fy)) }
    var vendorName by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf(ErpFormatters.qty(if (stageRow.prodReqQty > 0.0) stageRow.prodReqQty else prc.qty)) }
    var rateText by remember { mutableStateOf("0") }
    var sacCode by remember { mutableStateOf("998821") }
    var gstText by remember { mutableStateOf("18") }
    var targetDate by remember { mutableStateOf(today) }
    var remark by remember { mutableStateOf("Job-Work Challan from SOP Desk") }
    var err by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Challan Request — ${stageRow.stageName}",
        confirmLabel = "Create Subcontract SCO",
        onDismiss = onDismiss,
        onConfirm = {
            val q = qtyText.toDoubleOrNull() ?: 0.0
            if (vendorName.isBlank()) {
                err = "Select a Subcontract Vendor."
                return@ErpFormDialog
            }
            if (q <= 0.0) {
                err = "Challan Qty must be greater than 0."
                return@ErpFormDialog
            }
            val r = rateText.toDoubleOrNull() ?: 0.0
            val gst = gstText.toDoubleOrNull() ?: 18.0
            val encodedRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
                plainRemark = remark.trim(),
                meta = OutsourceScoMeta(
                    scoNo = scoNo.trim(),
                    sacCode = sacCode.trim().ifBlank { "998821" },
                    gstPercent = gst,
                    salesOrderRef = prc.soNo,
                    dcNo = scoNo.trim(),
                    lotHeatNo = prc.heatNo.ifBlank { prc.batchNo }
                )
            )
            onSubmit(
                OutsourceChallanRecord(
                    challanNo = scoNo.trim(),
                    challanDate = today,
                    deliveryDate = targetDate.trim(),
                    vendorName = vendorName.trim(),
                    prcNo = prc.prcNo,
                    productName = prc.productName,
                    batchNo = prc.batchNo,
                    materialGrade = prc.valveCategory,
                    processName = stageRow.stageName,
                    challanQty = q,
                    pendingQty = q,
                    rate = r,
                    materialValue = q * r,
                    status = "PENDING",
                    remark = encodedRemark
                )
            )
        }
    ) {
        if (err != null) {
            Text(err!!, style = MaterialTheme.typography.labelMedium, color = MutedCrimson)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(scoNo, { scoNo = it }, "SCO / Challan No. *", modifier = Modifier.weight(1f))
            ErpTextField(targetDate, { targetDate = it }, "Return Date", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField("Subcontract Vendor *", vendorName, vendorOptions, { vendorName = it; err = null }, allowCustom = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(qtyText, { qtyText = it; err = null }, "Qty *", modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            ErpTextField(rateText, { rateText = it }, "Rate", modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(sacCode, { sacCode = it }, "SAC Code", modifier = Modifier.weight(1f))
            ErpTextField(gstText, { gstText = it }, "GST %", modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}
