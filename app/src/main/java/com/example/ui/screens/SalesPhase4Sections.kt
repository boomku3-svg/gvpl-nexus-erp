package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.CrmServiceRecord
import com.example.data.EmployeeRecord
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.data.SalesDocRecord
import com.example.data.SalesValidation
import com.example.data.ValveSerialRecord
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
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
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesCrmAndWarrantySection(
    mode: String, // CRM_FOLLOWUP | WARRANTY_SERVICE
    records: List<CrmServiceRecord>,
    customers: List<PartyRecord>,
    salesDocs: List<SalesDocRecord>,
    serials: List<ValveSerialRecord>,
    employees: List<EmployeeRecord>,
    items: List<ItemRecord>,
    searchQuery: String,
    canWrite: Boolean,
    canModify: Boolean = canWrite,
    canDelete: Boolean,
    isAdmin: Boolean = false,
    externalAddRequestCounter: Int,
    onSaveRecord: (CrmServiceRecord) -> Unit,
    onDeleteRecord: (CrmServiceRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val q = searchQuery.trim()
    var stageFilter by remember(mode) { mutableStateOf("ALL") }
    var editing by remember(mode) { mutableStateOf<CrmServiceRecord?>(null) }
    var showDialog by remember(mode) { mutableStateOf(false) }
    var lostTarget by remember(mode) { mutableStateOf<CrmServiceRecord?>(null) }

    LaunchedEffect(externalAddRequestCounter) {
        if (externalAddRequestCounter > 0) {
            editing = null
            showDialog = true
        }
    }

    val modeRecords = remember(records, mode) { records.filter { it.recordType == mode } }
    val filtered = remember(modeRecords, stageFilter, q) {
        modeRecords.filter { r ->
            (stageFilter == "ALL" || r.stage == stageFilter || r.status == stageFilter) &&
                (q.isBlank() ||
                    r.docNo.contains(q, true) ||
                    r.customerName.contains(q, true) ||
                    r.productName.contains(q, true) ||
                    r.quotationNo.contains(q, true) ||
                    r.soNo.contains(q, true) ||
                    r.valveSerialNo.contains(q, true) ||
                    r.assignedTo.contains(q, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sales_p4_${mode.lowercase()}"),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mode == "CRM_FOLLOWUP") {
                    val pipelineVal = modeRecords.filter { it.status == "OPEN" }.sumOf { it.expectedValue }
                    val wonVal = modeRecords.filter { it.status == "WON" }.sumOf { it.expectedValue }
                    KpiTile(
                        title = "Open CRM Pipeline",
                        value = "INR ${Phase4Engines.fmtInr(pipelineVal)}",
                        subtitle = "${modeRecords.count { it.status == "OPEN" }} active follow-ups",
                        icon = GvplIcons.SalesOrder,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Converted / Won",
                        value = "INR ${Phase4Engines.fmtInr(wonVal)}",
                        subtitle = "${modeRecords.count { it.status == "WON" }} won • ${modeRecords.count { it.status == "LOST" }} lost",
                        icon = GvplIcons.Check,
                        accentColor = t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    val activeWrn = modeRecords.count { it.status in listOf("ACTIVE", "OPEN") }
                    val totalServiceCost = modeRecords.sumOf { it.serviceCost }
                    KpiTile(
                        title = "Active Warranty / AMC",
                        value = activeWrn.toString(),
                        subtitle = "${modeRecords.count { it.stage == "AMC_ACTIVE" }} AMC • ${modeRecords.count { it.stage == "SERVICE_OPEN" }} open calls",
                        icon = GvplIcons.WrenchMaintenance,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Service Cost Logged",
                        value = "INR ${Phase4Engines.fmtInr(totalServiceCost)}",
                        subtitle = "${modeRecords.count { it.status == "CLOSED" }} resolved tickets",
                        icon = GvplIcons.Accounts,
                        accentColor = t.warningInk,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            val chips = if (mode == "CRM_FOLLOWUP") {
                listOf("ALL" to "All", "LEAD" to "Lead", "QUOTED" to "Quoted", "NEGOTIATION" to "Negotiation", "WON" to "Won", "LOST" to "Lost")
            } else {
                listOf("ALL" to "All", "UNDER_WARRANTY" to "Warranty", "AMC_ACTIVE" to "AMC", "SERVICE_OPEN" to "Open Ticket", "RESOLVED" to "Resolved")
            }
            FilterChipStrip(
                options = chips,
                selectedKey = stageFilter,
                onSelect = { stageFilter = it },
                testTagPrefix = "sales_p4_filter_${mode.lowercase()}"
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (mode == "CRM_FOLLOWUP") "No CRM Lead Follow-Ups" else "No Warranty or AMC Records",
                    subtitle = if (mode == "CRM_FOLLOWUP") {
                        "Track sales quotation follow-ups, expected deal value, and Won/Lost analysis."
                    } else {
                        "Track supplied valve serial warranty dates, AMC contracts, and after-sales service visits."
                    },
                    actionLabel = if (canWrite) (if (mode == "CRM_FOLLOWUP") "Add Lead Follow-Up" else "Log Warranty / Service") else null,
                    onAction = if (canWrite) ({ editing = null; showDialog = true }) else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { rec ->
                val tone = when (rec.status) {
                    "WON", "ACTIVE", "CLOSED" -> BadgeTone.SUCCESS
                    "LOST", "EXPIRED" -> BadgeTone.DANGER
                    else -> BadgeTone.WARNING
                }
                val followUpDue = mode == "CRM_FOLLOWUP" && rec.status == "OPEN" && (Phase4Engines.daysUntil(rec.followUpDate) ?: 1) < 0
                val isLocked = SalesValidation.isClosedCrmStatus(rec.status) && !isAdmin
                val canEditRec = canModify && !isLocked
                val canDelRec = canDelete && !isLocked
                GvplCard(
                    contentPadding = PaddingValues(13.dp),
                    modifier = Modifier.testTag("sales_p4_card_${rec.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(rec.docNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                StatusBadge(rec.stage.replace('_', ' '), tone)
                                if (followUpDue) {
                                    StatusBadge("FOLLOW-UP DUE", BadgeTone.DANGER)
                                }
                                if (SalesValidation.isClosedCrmStatus(rec.status)) {
                                    StatusBadge(if (isAdmin) "ADMIN OVERRIDE" else "LOCKED", if (isAdmin) BadgeTone.WARNING else BadgeTone.INFO)
                                }
                            }
                            Text(rec.customerName, style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                            if (rec.productName.isNotBlank()) {
                                Text(rec.productName, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                            }
                        }
                        AdaptiveRowActions(
                            actions = buildList {
                                if (canEditRec) {
                                    add(
                                        ErpRowAction(
                                            id = "edit_sales_p4_${rec.id}",
                                            label = "Edit Record",
                                            shortLabel = "Edit",
                                            icon = GvplIcons.EditPen,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.PRIMARY,
                                            iconOnlyInline = true,
                                            testTag = "edit_sales_p4_${rec.id}",
                                            onClick = { editing = rec; showDialog = true }
                                        )
                                    )
                                }
                                if (canDelRec) {
                                    add(
                                        ErpRowAction(
                                            id = "delete_sales_p4_${rec.id}",
                                            label = "Delete Record",
                                            shortLabel = "Delete",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            tone = RowActionTone.DANGER,
                                            iconOnlyInline = true,
                                            testTag = "delete_sales_p4_${rec.id}",
                                            onClick = { onDeleteRecord(rec) }
                                        )
                                    )
                                }
                            },
                            menuTag = "sales_p4_actions_${rec.id}"
                        )
                    }

                    if (mode == "CRM_FOLLOWUP") {
                        KeyValueLine("Contact / Phone", "${rec.contactPerson.ifBlank { "-" }} • ${rec.phone.ifBlank { "-" }}")
                        KeyValueLine("Quote / Expected Value", "${rec.quotationNo.ifBlank { "-" }} • INR ${Phase4Engines.fmtInr(rec.expectedValue)}", isMono = true)
                        KeyValueLine("Next Follow-up / Owner", "${rec.followUpDate.ifBlank { "-" }} • ${rec.assignedTo.ifBlank { "-" }}")
                        if (rec.lostReason.isNotBlank()) {
                            KeyValueLine("Lost Reason", rec.lostReason)
                        }
                        if (canModify && rec.status == "OPEN") {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSaveRecord(rec.copy(stage = "WON", status = "WON")) },
                                    colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("crm_won_${rec.id}")
                                ) {
                                    Text("Mark Won")
                                }
                                OutlinedButton(
                                    onClick = { lostTarget = rec },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("crm_lost_${rec.id}")
                                ) {
                                    Text("Mark Lost", color = t.dangerInk)
                                }
                            }
                        }
                    } else {
                        KeyValueLine("Valve Serial / SO", "${rec.valveSerialNo.ifBlank { "-" }} • SO: ${rec.soNo.ifBlank { "-" }}", isMono = true)
                        KeyValueLine("Warranty Window", "${rec.warrantyStartDate.ifBlank { "-" }} -> ${rec.warrantyEndDate.ifBlank { "-" }}", isMono = true)
                        KeyValueLine("Service Type / Engineer", "${rec.serviceType.ifBlank { "-" }} • ${rec.assignedTo.ifBlank { "-" }} (INR ${Phase4Engines.fmtInr(rec.serviceCost)})")
                        if (canModify && rec.status != "CLOSED") {
                            Spacer(Modifier.height(6.dp))
                            Button(
                                onClick = { onSaveRecord(rec.copy(stage = "RESOLVED", status = "CLOSED")) },
                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wrn_resolve_${rec.id}")
                            ) {
                                Text("Close & Mark Resolved")
                            }
                        }
                    }

                    if (rec.remark.isNotBlank()) {
                        Text(rec.remark, style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                    }
                }
            }
        }
    }

    lostTarget?.let { target ->
        var reason by remember(target.id) { mutableStateOf(target.lostReason) }
        var reasonErr by remember(target.id) { mutableStateOf<String?>(null) }
        ErpFormDialog(
            title = "Mark ${target.docNo} as LOST",
            confirmLabel = "Confirm Lost",
            onDismiss = { lostTarget = null },
            onConfirm = {
                if (reason.trim().isBlank()) {
                    reasonErr = "Please enter the Lost Reason (e.g. Price, Lead Time, Spec mismatch)."
                    return@ErpFormDialog
                }
                onSaveRecord(target.copy(stage = "LOST", status = "LOST", lostReason = reason.trim()))
                lostTarget = null
            }
        ) {
            if (reasonErr != null) {
                Surface(
                    color = t.dangerInk.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, t.dangerInk.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(reasonErr!!, color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
            }
            ErpTextField(reason, { reason = it; reasonErr = null }, "Lost Reason *")
        }
    }

    if (showDialog) {
        CrmAndWarrantyDialog(
            mode = mode,
            initial = editing,
            existingRecords = records,
            customers = customers,
            salesDocs = salesDocs,
            serials = serials,
            employees = employees,
            items = items,
            onDismiss = { showDialog = false; editing = null },
            onSave = {
                onSaveRecord(it)
                showDialog = false
                editing = null
            }
        )
    }
}

@Composable
private fun CrmAndWarrantyDialog(
    mode: String,
    initial: CrmServiceRecord?,
    existingRecords: List<CrmServiceRecord>,
    customers: List<PartyRecord>,
    salesDocs: List<SalesDocRecord>,
    serials: List<ValveSerialRecord>,
    employees: List<EmployeeRecord>,
    items: List<ItemRecord>,
    onDismiss: () -> Unit,
    onSave: (CrmServiceRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    var formError by remember(initial?.id) { mutableStateOf<String?>(null) }
    var customerName by remember(initial?.id) { mutableStateOf(initial?.customerName ?: "") }
    var contactPerson by remember(initial?.id) { mutableStateOf(initial?.contactPerson ?: "") }
    var phone by remember(initial?.id) { mutableStateOf(initial?.phone ?: "") }
    var quotationNo by remember(initial?.id) { mutableStateOf(initial?.quotationNo ?: "") }
    var soNo by remember(initial?.id) { mutableStateOf(initial?.soNo ?: "") }
    var valveSerialNo by remember(initial?.id) { mutableStateOf(initial?.valveSerialNo ?: "") }
    var productName by remember(initial?.id) { mutableStateOf(initial?.productName ?: "") }
    var stage by remember(initial?.id, mode) {
        mutableStateOf(initial?.stage ?: if (mode == "CRM_FOLLOWUP") "LEAD" else "UNDER_WARRANTY")
    }
    var expectedValue by remember(initial?.id) { mutableStateOf(if ((initial?.expectedValue ?: 0.0) > 0) initial!!.expectedValue.toString() else "") }
    var followUpDate by remember(initial?.id) { mutableStateOf(initial?.followUpDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var lostReason by remember(initial?.id) { mutableStateOf(initial?.lostReason ?: "") }
    var warrantyStartDate by remember(initial?.id) { mutableStateOf(initial?.warrantyStartDate?.ifBlank { Phase4Engines.todayStr() } ?: Phase4Engines.todayStr()) }
    var warrantyEndDate by remember(initial?.id) { mutableStateOf(initial?.warrantyEndDate ?: "") }
    var serviceType by remember(initial?.id) { mutableStateOf(initial?.serviceType ?: "Warranty Inspection") }
    var assignedTo by remember(initial?.id) { mutableStateOf(initial?.assignedTo ?: "") }
    var serviceCost by remember(initial?.id) { mutableStateOf(if ((initial?.serviceCost ?: 0.0) > 0) initial!!.serviceCost.toString() else "0") }
    var status by remember(initial?.id, mode) {
        mutableStateOf(initial?.status ?: if (mode == "CRM_FOLLOWUP") "OPEN" else "ACTIVE")
    }
    var remark by remember(initial?.id) { mutableStateOf(initial?.remark ?: "") }

    val custOpts = remember(customers) {
        customers.map { SearchableOption(it.companyName, it.companyName, it.mobile) }
    }
    val quoteOpts = remember(salesDocs) {
        salesDocs.filter { it.docType == "QUOTATION" }.map { SearchableOption(it.docNo, it.docNo, "${it.customerName} • INR ${Phase4Engines.fmtInr(it.netAmount)}") }
    }
    val soOpts = remember(salesDocs) {
        salesDocs.filter { it.docType == "SALES_ORDER" }.map { SearchableOption(it.docNo, it.docNo, it.customerName) }
    }
    val serialOpts = remember(serials) {
        serials.map { SearchableOption(it.serialNo, it.serialNo, "${it.customerName} • ${it.productName}") }
    }
    val itemOpts = remember(items) {
        items.filter {
            it.itemType.equals("FINISH_GOODS", true) ||
                it.itemType.equals("FINISHED_GOODS", true) ||
                it.itemType.equals("Finish Goods", true) ||
                it.category.contains("VALVE", true)
        }
            .ifEmpty { items }
            .map { SearchableOption(it.itemName, it.itemName, it.itemCode) }
    }
    val empOpts = remember(employees) {
        employees.filter { it.active }.map { SearchableOption(it.name, it.name, it.department) }
    }

    ErpFormDialog(
        title = if (mode == "CRM_FOLLOWUP") {
            if (initial == null) "Add CRM Lead Follow-Up" else "Edit ${initial.docNo}"
        } else {
            if (initial == null) "Log Valve Warranty / AMC" else "Edit ${initial.docNo}"
        },
        confirmLabel = "Save",
        onDismiss = onDismiss,
        onConfirm = {
            val candidate = (initial ?: CrmServiceRecord()).copy(
                recordType = mode,
                customerName = customerName.trim(),
                contactPerson = contactPerson.trim(),
                phone = phone.trim(),
                quotationNo = quotationNo.trim(),
                soNo = soNo.trim(),
                valveSerialNo = valveSerialNo.trim(),
                productName = productName.trim(),
                stage = stage,
                expectedValue = expectedValue.toDoubleOrNull() ?: if (expectedValue.isBlank()) 0.0 else Double.NaN,
                followUpDate = followUpDate.trim(),
                lostReason = lostReason.trim(),
                warrantyStartDate = warrantyStartDate.trim(),
                warrantyEndDate = warrantyEndDate.trim(),
                serviceType = serviceType.trim(),
                assignedTo = assignedTo.trim(),
                serviceCost = serviceCost.toDoubleOrNull() ?: if (serviceCost.isBlank()) 0.0 else Double.NaN,
                status = status,
                remark = remark.trim()
            )
            val valRes = SalesValidation.validateCrmServiceSave(
                rec = candidate,
                existingRecords = existingRecords,
                previousRecord = initial
            )
            if (!valRes.valid) {
                formError = valRes.errors.joinToString("\n")
                return@ErpFormDialog
            }
            formError = null
            onSave(candidate)
        }
    ) {
        formError?.let { err ->
            Surface(
                color = t.dangerInk.copy(alpha = 0.12f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.dangerInk.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().testTag("crm_form_error")
            ) {
                Text(err, color = t.dangerInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }
        ErpSearchableDropdownField(
            label = "Customer *",
            selectedValue = customerName,
            options = custOpts,
            onSelect = { name ->
                customerName = name
                customers.firstOrNull { it.companyName.equals(name, true) }?.let { c ->
                    if (contactPerson.isBlank()) contactPerson = c.contactPerson
                    if (phone.isBlank()) phone = c.mobile
                }
            },
            allowCustom = true
        )
        ErpSearchableDropdownField("Valve / Product", productName, itemOpts, { productName = it }, allowCustom = true)

        if (mode == "CRM_FOLLOWUP") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(contactPerson, { contactPerson = it }, "Contact Person", modifier = Modifier.weight(1f))
                ErpTextField(phone, { phone = it }, "Phone / WhatsApp", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
            }
            ErpSearchableDropdownField(
                label = "Linked Quotation",
                selectedValue = quotationNo,
                options = quoteOpts,
                onSelect = { qNo ->
                    quotationNo = qNo
                    salesDocs.firstOrNull { it.docNo.equals(qNo, true) }?.let { qDoc ->
                        if (customerName.isBlank()) customerName = qDoc.customerName
                        if (expectedValue.isBlank()) expectedValue = qDoc.netAmount.toString()
                    }
                },
                allowCustom = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField("Stage", stage, listOf("LEAD", "QUOTED", "NEGOTIATION", "WON", "LOST"), {
                    stage = it
                    status = when (it) {
                        "WON" -> "WON"
                        "LOST" -> "LOST"
                        else -> "OPEN"
                    }
                }, modifier = Modifier.weight(1f))
                ErpTextField(expectedValue, { expectedValue = it }, "Deal Value (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(followUpDate, { followUpDate = it }, "Follow-Up Date", modifier = Modifier.weight(1f))
                ErpSearchableDropdownField("Assigned Rep", assignedTo, empOpts, { assignedTo = it }, allowCustom = true, modifier = Modifier.weight(1f))
            }
            if (stage == "LOST") {
                ErpTextField(lostReason, { lostReason = it }, "Lost Reason (Price / Lead Time / Spec)")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField(
                    label = "Valve Serial No",
                    selectedValue = valveSerialNo,
                    options = serialOpts,
                    onSelect = { sNo ->
                        valveSerialNo = sNo
                        serials.firstOrNull { it.serialNo.equals(sNo, true) }?.let { s ->
                            if (customerName.isBlank()) customerName = s.customerName
                            if (productName.isBlank()) productName = s.productName
                            if (soNo.isBlank()) soNo = s.soNo
                        }
                    },
                    allowCustom = true,
                    modifier = Modifier.weight(1f)
                )
                ErpSearchableDropdownField("Sales Order No", soNo, soOpts, { soNo = it }, allowCustom = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(warrantyStartDate, { warrantyStartDate = it }, "Warranty Start", modifier = Modifier.weight(1f))
                ErpTextField(warrantyEndDate, { warrantyEndDate = it }, "Warranty / AMC End", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField("Stage", stage, listOf("UNDER_WARRANTY", "AMC_ACTIVE", "SERVICE_OPEN", "RESOLVED"), {
                    stage = it
                    status = if (it == "RESOLVED") "CLOSED" else "ACTIVE"
                }, modifier = Modifier.weight(1f))
                ErpTextField(serviceCost, { serviceCost = it }, "Service Cost (INR)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(serviceType, { serviceType = it }, "Service / AMC Type", modifier = Modifier.weight(1f))
                ErpSearchableDropdownField("Service Engineer", assignedTo, empOpts, { assignedTo = it }, allowCustom = true, modifier = Modifier.weight(1f))
            }
        }
        ErpTextField(remark, { remark = it }, "Notes / Action Summary")
    }
}
