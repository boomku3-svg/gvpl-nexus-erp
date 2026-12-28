package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.data.Phase3Engines
import com.example.data.PurchaseValidation
import com.example.data.VendorRateRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.StatusBadge
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun VendorRateContractsDialog(
    viewModel: ErpViewModel,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val rates by viewModel.vendorRates.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val canWrite = remember(session) {
        viewModel.canCurrentUserWrite("Purchase") || viewModel.canCurrentUserWrite("Production")
    }
    val canModify = remember(session) {
        viewModel.canCurrentUserModify("Purchase") || viewModel.canCurrentUserModify("Production")
    }
    val canDelete = remember(session) {
        viewModel.canCurrentUserDelete("Purchase") || viewModel.canCurrentUserDelete("Production")
    }

    var showForm by remember { mutableStateOf(false) }
    var editingRate by remember { mutableStateOf<VendorRateRecord?>(null) }
    var vendorName by remember { mutableStateOf(parties.firstOrNull { it.partyType == "VENDOR" || it.partyType == "SUPPLIER" }?.companyName ?: "") }
    var processName by remember { mutableStateOf("CNC Turning") }
    var itemName by remember { mutableStateOf("") }
    var uom by remember { mutableStateOf("NOS") }
    var contractRate by remember { mutableStateOf("85") }
    var scrapPct by remember { mutableStateOf("2") }
    var validFrom by remember { mutableStateOf(viewModel.todayStr()) }
    var validTo by remember { mutableStateOf("2027-03-31") }
    var status by remember { mutableStateOf("ACTIVE") }
    var remark by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun resetForm() {
        editingRate = null
        vendorName = parties.firstOrNull { it.partyType == "VENDOR" || it.partyType == "SUPPLIER" }?.companyName ?: ""
        processName = "CNC Turning"
        itemName = ""
        uom = "NOS"
        contractRate = "85"
        scrapPct = "2"
        validFrom = viewModel.todayStr()
        validTo = "2027-03-31"
        status = "ACTIVE"
        remark = ""
        errorMsg = null
        showForm = false
    }

    fun startEdit(r: VendorRateRecord) {
        editingRate = r
        vendorName = r.vendorName
        processName = r.processName
        itemName = r.itemName
        uom = r.uom.ifBlank { "NOS" }
        contractRate = r.contractRate.toString()
        scrapPct = r.scrapAllowancePct.toString()
        validFrom = r.validFrom.ifBlank { viewModel.todayStr() }
        validTo = r.validTo
        status = if (r.status.equals("INACTIVE", true)) "INACTIVE" else "ACTIVE"
        remark = r.remark
        errorMsg = null
        showForm = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vendor Rate Contracts (${rates.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (canWrite && !showForm) {
                    TextButton(
                        onClick = {
                            editingRate = null
                            errorMsg = null
                            showForm = true
                        },
                        modifier = Modifier.testTag("add_vendor_rate_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Rate", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Rate")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Approved job-work contract rates auto-fill 1-Click Job-Work Purchase Bills from Outsource Challans.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )

                if (showForm) {
                    Surface(
                        color = t.headerSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (editingRate != null) "Edit Vendor Rate Contract" else "New Vendor Rate Contract",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (!errorMsg.isNullOrBlank()) {
                                Surface(
                                    color = MutedCrimson.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, MutedCrimson),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = errorMsg!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedCrimson,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                            OutlinedTextField(vendorName, { vendorName = it }, label = { Text("Vendor / Job-Worker Name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(processName, { processName = it }, label = { Text("Process Name (e.g. CNC Turning, Forging) *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(itemName, { itemName = it }, label = { Text("Item / Valve Component (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(contractRate, { contractRate = it }, label = { Text("Rate (INR)") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(uom, { uom = it }, label = { Text("UOM") }, modifier = Modifier.weight(0.7f), singleLine = true)
                                OutlinedTextField(scrapPct, { scrapPct = it }, label = { Text("Scrap %") }, modifier = Modifier.weight(0.7f), singleLine = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(validFrom, { validFrom = it }, label = { Text("Valid From") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(validTo, { validTo = it }, label = { Text("Valid To") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            ErpDropdownField("Contract Status", status, listOf("ACTIVE", "INACTIVE"), { status = it })
                            OutlinedTextField(remark, { remark = it }, label = { Text("Remarks / Terms") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { resetForm() }, modifier = Modifier.weight(1f)) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = {
                                        val check = PurchaseValidation.validateVendorRateContract(
                                            raw = (editingRate ?: VendorRateRecord()).copy(
                                                vendorName = vendorName,
                                                processName = processName,
                                                itemName = itemName,
                                                uom = uom,
                                                validFrom = validFrom,
                                                validTo = validTo,
                                                status = status,
                                                remark = remark
                                            ),
                                            contractRateText = contractRate,
                                            scrapPctText = scrapPct,
                                            editingId = editingRate?.id?.ifBlank { null },
                                            existingRates = rates
                                        )
                                        if (!check.isValid) {
                                            errorMsg = check.hardErrors.joinToString("\n")
                                            return@Button
                                        }
                                        if (check.softWarnings.isNotEmpty()) {
                                            viewModel.showMessage(check.softWarnings.first())
                                        }
                                        viewModel.saveVendorRate(check.normalized)
                                        resetForm()
                                    },
                                    enabled = vendorName.isNotBlank() && processName.isNotBlank(),
                                    modifier = Modifier.weight(1f).testTag("save_vendor_rate_btn")
                                ) {
                                    Text(if (editingRate != null) "Update Contract" else "Save Contract")
                                }
                            }
                        }
                    }
                }

                if (rates.isEmpty()) {
                    Text(
                        "No vendor rate contracts added yet. Tap Add Rate to define per-process job-work rates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textMeta,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    rates.forEach { rate ->
                        GvplCard(contentPadding = PaddingValues(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(rate.vendorName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                        StatusBadge(rate.status, if (rate.status.equals("ACTIVE", true)) BadgeTone.SUCCESS else BadgeTone.DANGER)
                                    }
                                    Text(
                                        "${rate.processName}${if (rate.itemName.isNotBlank()) " | ${rate.itemName}" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Text(
                                        "Rate: ${ErpFormatters.inr(rate.contractRate)} / ${rate.uom} | Scrap Allow: ${ErpFormatters.qty(rate.scrapAllowancePct)}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GvplRoyalBlue
                                    )
                                    if (rate.validFrom.isNotBlank() || rate.validTo.isNotBlank()) {
                                        Text(
                                            "Valid: ${rate.validFrom.ifBlank { "-" }} to ${rate.validTo.ifBlank { "-" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textMeta
                                        )
                                    }
                                }
                                AdaptiveRowActions(
                                    actions = buildList {
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "edit_rate_${rate.id}",
                                                    label = "Edit Rate Contract",
                                                    shortLabel = "Edit",
                                                    icon = Icons.Default.Edit,
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.PRIMARY,
                                                    iconOnlyInline = true,
                                                    testTag = "edit_rate_${rate.id}",
                                                    onClick = { startEdit(rate) }
                                                )
                                            )
                                            add(
                                                ErpRowAction(
                                                    id = "toggle_rate_${rate.id}",
                                                    label = if (rate.status.equals("ACTIVE", true)) "Mark Inactive" else "Mark Active",
                                                    shortLabel = if (rate.status.equals("ACTIVE", true)) "Deactivate" else "Activate",
                                                    icon = Icons.Default.PowerSettingsNew,
                                                    group = RowActionGroup.SAFE,
                                                    tone = if (rate.status.equals("ACTIVE", true)) RowActionTone.WARNING else RowActionTone.SUCCESS,
                                                    iconOnlyInline = true,
                                                    testTag = "toggle_rate_${rate.id}",
                                                    onClick = {
                                                        val nextStatus = if (rate.status.equals("ACTIVE", true)) "INACTIVE" else "ACTIVE"
                                                        viewModel.saveVendorRate(rate.copy(status = nextStatus))
                                                    }
                                                )
                                            )
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "del_rate_${rate.id}",
                                                    label = "Delete Rate Contract",
                                                    shortLabel = "Delete",
                                                    icon = Icons.Default.Delete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "del_rate_${rate.id}",
                                                    onClick = { viewModel.deleteVendorRate(rate) }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "rate_actions_${rate.id}"
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun VendorScorecardSection(
    viewModel: ErpViewModel,
    searchQuery: String
) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val qcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val outsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val rates by viewModel.vendorRates.collectAsStateWithLifecycle()
    var showRateContracts by remember { mutableStateOf(false) }

    val scorecards = remember(parties, purchaseDocs, qcRecords, outsourceChallans) {
        Phase3Engines.computeVendorScorecards(parties, purchaseDocs, qcRecords, outsourceChallans)
    }

    val filtered = remember(scorecards, searchQuery) {
        scorecards.filter {
            searchQuery.isBlank() ||
                it.vendorName.contains(searchQuery, true) ||
                it.gstin.contains(searchQuery, true) ||
                it.grade.equals(searchQuery.trim(), true)
        }
    }

    val gradeACount = scorecards.count { it.grade == "A" }
    val gradeBCount = scorecards.count { it.grade == "B" }
    val gradeCCount = scorecards.count { it.grade == "C" }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("avl_vendor_scorecard_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GvplCard(contentPadding = PaddingValues(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Approved Vendor List (AVL) & Quality Scorecard", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                    Text("Weighted ISO 9001 Formula: 40% On-Time Delivery + 60% QC Acceptance", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { showRateContracts = true },
                        modifier = Modifier.testTag("open_vendor_rates_btn")
                    ) {
                        Text("Rates (${rates.size})")
                    }
                    OutlinedButton(
                        onClick = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "GVPL_AVL_Vendor_Scorecard",
                                headers = listOf("Vendor Name", "Type", "Status", "GSTIN", "Total Orders", "Completed", "On-Time %", "QC Inspected", "QC Accepted", "QC Accept %", "Composite Score", "Grade"),
                                rows = filtered.map { sc ->
                                    listOf(
                                        sc.vendorName,
                                        sc.partyType,
                                        if (sc.isActive) "ACTIVE" else "INACTIVE",
                                        sc.gstin,
                                        "${sc.totalOrders}",
                                        "${sc.completedOrders}",
                                        String.format(Locale.US, "%.1f", sc.onTimePct),
                                        String.format(Locale.US, "%.2f", sc.qcInspectedQty),
                                        String.format(Locale.US, "%.2f", sc.qcAcceptedQty),
                                        String.format(Locale.US, "%.1f", sc.qcAcceptPct),
                                        String.format(Locale.US, "%.1f", sc.compositeScore),
                                        "Grade ${sc.grade}"
                                    )
                                }
                            )
                            viewModel.showMessage(res.getOrElse { "Export failed" })
                        },
                        modifier = Modifier.testTag("export_avl_csv_btn")
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Export AVL CSV", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AVL CSV")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricPill("Grade A (>=85)", "$gradeACount", ForestGreen, Modifier.weight(1f))
                MetricPill("Grade B (70-84)", "$gradeBCount", WarmAmber, Modifier.weight(1f))
                MetricPill("Grade C (<70)", "$gradeCCount", MutedCrimson, Modifier.weight(1f))
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateCard(
                title = "No Suppliers or Job-Workers Scored Yet",
                subtitle = "Add Suppliers/Vendors in Account Master or create Purchase Orders / Outsource Challans to compute live ISO AVL ratings."
            )
        } else {
            filtered.forEach { sc ->
                val badgeTone = when (sc.grade) {
                    "A" -> BadgeTone.SUCCESS
                    "B" -> BadgeTone.WARNING
                    else -> BadgeTone.DANGER
                }
                val scoreColor = when (sc.grade) {
                    "A" -> ForestGreen
                    "B" -> WarmAmber
                    else -> MutedCrimson
                }
                GvplCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(sc.vendorName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                if (!sc.isActive) {
                                    StatusBadge("INACTIVE", BadgeTone.DANGER)
                                }
                            }
                            Text(
                                "${sc.partyType}${if (sc.gstin.isNotBlank()) " | GSTIN: ${sc.gstin}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        StatusBadge(label = "GRADE ${sc.grade}", tone = badgeTone)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricPill("Score", "${String.format(Locale.US, "%.1f", sc.compositeScore)}%", scoreColor, Modifier.weight(1f))
                        MetricPill("On-Time (40%)", "${String.format(Locale.US, "%.1f", sc.onTimePct)}%", GvplRoyalBlue, Modifier.weight(1f))
                        MetricPill("QC Pass (60%)", "${String.format(Locale.US, "%.1f", sc.qcAcceptPct)}%", ForestGreen, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("PO / Challan Orders", "${sc.completedOrders} completed / ${sc.totalOrders} total")
                    KeyValueLine("QC Inspected / Accepted", "${ErpFormatters.qty(sc.qcAcceptedQty)} / ${ErpFormatters.qty(sc.qcInspectedQty)}")
                }
            }
        }
    }

    if (showRateContracts) {
        VendorRateContractsDialog(viewModel = viewModel, onDismiss = { showRateContracts = false })
    }
}
