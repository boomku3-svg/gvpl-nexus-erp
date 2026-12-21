package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.NpdRbacCapabilities
import com.example.data.NpdValidation
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NpdApproveDialog(
    enquiry: SalesDocRecord,
    items: List<ItemRecord>,
    rbac: NpdRbacCapabilities,
    onConfirm: (
        note: String,
        promoteNewItems: Boolean,
        lines: List<SalesLineItem>,
        targetDate: String,
        estLeadTimeDays: Double,
        overrideReason: String,
        onDone: (Boolean) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val initialLines = remember(enquiry) {
        GvplSalesCatalog.parseSalesLines(enquiry.itemsJson).map { ln ->
            ln.copy(feasibilityStatus = ln.feasibilityStatus.ifBlank { "PENDING" })
        }
    }
    val lineStates = remember(enquiry) {
        mutableStateListOf<SalesLineItem>().apply { addAll(initialLines) }
    }
    val newEnquiryMatches = remember(lineStates.toList(), items) {
        NpdValidation.findMatchingNewEnquiryItems(lineStates.toList(), items)
    }

    var engineeringNote by remember { mutableStateOf("") }
    var targetDate by remember { mutableStateOf(enquiry.deliveryDate) }
    var overallLeadText by remember {
        val mx = initialLines.maxOfOrNull { it.estLeadTimeDays } ?: 0.0
        mutableStateOf(if (mx > 0.0) NpdValidation.formatQty(mx) else "")
    }
    var overrideReason by remember { mutableStateOf("") }
    var promoteNewItems by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    val isLocked = remember(enquiry) { NpdValidation.isClosedLockedEnquiry(enquiry) }

    val liveValidation = remember(lineStates.toList(), targetDate, overallLeadText, overrideReason, rbac) {
        NpdValidation.validateApproveDecision(
            enquiry = enquiry,
            lines = lineStates.toList(),
            targetDate = targetDate,
            estLeadTimeDays = overallLeadText.trim().toDoubleOrNull() ?: 0.0,
            overrideReason = overrideReason,
            rbac = rbac
        )
    }

    ErpFormDialog(
        title = "NPD Feasibility Review — ${enquiry.docNo}",
        confirmLabel = if (submitting) "Saving..." else "Mark Feasible",
        confirmEnabled = !submitting && rbac.canDecideNpd,
        onDismiss = { if (!submitting) onDismiss() },
        onConfirm = {
            if (submitting) return@ErpFormDialog
            val leadParsed = if (overallLeadText.isBlank()) 0.0 else overallLeadText.trim().toDoubleOrNull()
            if (leadParsed == null || leadParsed < 0.0) {
                errorText = "Estimated overall lead time must be a non-negative number."
                return@ErpFormDialog
            }
            if (!liveValidation.valid) {
                errorText = liveValidation.errors.firstOrNull() ?: "Fix validation errors before approving."
                return@ErpFormDialog
            }
            submitting = true
            onConfirm(
                engineeringNote,
                promoteNewItems,
                lineStates.toList(),
                targetDate,
                leadParsed,
                overrideReason
            ) { ok ->
                submitting = false
                if (ok) onDismiss()
            }
        }
    ) {
        Text(
            text = "Customer: ${enquiry.customerName}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = t.textPrimary
        )

        if (isLocked) {
            Surface(
                color = t.warningBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Enquiry is ${enquiry.status} (locked). ${if (rbac.canReopenOrOverride) "Admin override reason is required." else "Only Admin can override."}",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(
                value = targetDate,
                onValueChange = {
                    targetDate = it
                    errorText = ""
                },
                label = "Target Date (dd-MM-yyyy)",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = overallLeadText,
                onValueChange = {
                    overallLeadText = it
                    errorText = ""
                },
                label = "Lead Time (Days)",
                modifier = Modifier.weight(0.75f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Per-Line Feasibility (${lineStates.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = t.textSecondary
            )
            OutlinedButton(
                onClick = {
                    for (i in lineStates.indices) {
                        lineStates[i] = lineStates[i].copy(feasibilityStatus = "FEASIBLE")
                    }
                    errorText = ""
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("npd_mark_all_feasible_btn")
            ) {
                Text("Mark All Feasible")
            }
        }

        lineStates.forEachIndexed { idx, ln ->
            val matched = (ln.itemId.takeIf { it.isNotBlank() }?.let { id -> items.firstOrNull { it.id == id } })
                ?: items.firstOrNull { NpdValidation.normKey(it.itemName) == NpdValidation.normKey(ln.itemName) }
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${idx + 1}. ${ln.itemName} (${NpdValidation.formatQty(ln.qty)} ${ln.uom})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textPrimary
                    )
                    Text(
                        "BOM: ${matched?.bomSummary?.ifBlank { "Standard route" } ?: "Not linked"} | Stock: ${NpdValidation.formatQty(matched?.stockQty ?: 0.0)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("PENDING", "FEASIBLE", "NOT_FEASIBLE").forEach { st ->
                            FilterChip(
                                selected = ln.feasibilityStatus.equals(st, true),
                                onClick = {
                                    lineStates[idx] = ln.copy(feasibilityStatus = st)
                                    errorText = ""
                                },
                                label = { Text(if (st == "NOT_FEASIBLE") "Not Feas." else st.lowercase().replaceFirstChar { it.uppercase() }) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ErpTextField(
                            value = if (ln.toolCost == 0.0) "" else NpdValidation.formatQty(ln.toolCost),
                            onValueChange = { txt ->
                                val parsed = if (txt.isBlank()) 0.0 else txt.toDoubleOrNull()
                                if (parsed != null) lineStates[idx] = lineStates[idx].copy(toolCost = parsed)
                                errorText = ""
                            },
                            label = "Tooling (₹)",
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = if (ln.estLeadTimeDays == 0.0) "" else NpdValidation.formatQty(ln.estLeadTimeDays),
                            onValueChange = { txt ->
                                val parsed = if (txt.isBlank()) 0.0 else txt.toDoubleOrNull()
                                if (parsed != null) lineStates[idx] = lineStates[idx].copy(estLeadTimeDays = parsed)
                                errorText = ""
                            },
                            label = "Lead (d)",
                            modifier = Modifier.weight(0.8f)
                        )
                        FilterChip(
                            selected = ln.drawingReceipt.equals("YES", true),
                            onClick = {
                                val nextDrg = if (ln.drawingReceipt.equals("YES", true)) "NO" else "YES"
                                lineStates[idx] = lineStates[idx].copy(drawingReceipt = nextDrg)
                            },
                            label = { Text("Drg: ${if (ln.drawingReceipt.equals("YES", true)) "YES" else "NO"}") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    ErpTextField(
                        value = ln.feasibilityNote,
                        onValueChange = { lineStates[idx] = lineStates[idx].copy(feasibilityNote = it) },
                        label = "Line Note (optional)"
                    )
                }
            }
        }

        if (newEnquiryMatches.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = promoteNewItems,
                    onCheckedChange = { promoteNewItems = it }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Promote ${newEnquiryMatches.size} NEW_ENQUIRY item(s) to EXISTING",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textPrimary
                    )
                    Text(
                        newEnquiryMatches.joinToString(", ") { it.itemName },
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }
            }
        }

        ErpTextField(
            value = engineeringNote,
            onValueChange = { engineeringNote = it },
            label = "Engineering Feasibility Notes / Tooling Remarks",
            singleLine = false,
            minLines = 2
        )

        if (isLocked && rbac.canReopenOrOverride) {
            ErpTextField(
                value = overrideReason,
                onValueChange = {
                    overrideReason = it
                    errorText = ""
                },
                label = "Admin Override Reason *"
            )
        }

        if (liveValidation.warnings.isNotEmpty()) {
            Text(
                text = liveValidation.warnings.first(),
                style = MaterialTheme.typography.labelSmall,
                color = t.warningInk
            )
        }
        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.labelSmall,
                color = t.dangerInk,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun NpdRejectDialog(
    enquiry: SalesDocRecord,
    reasonOptions: List<SearchableOption>,
    configMasters: List<ConfigMasterRecord>,
    salesDocs: List<SalesDocRecord>,
    prcs: List<PrcRecord>,
    rbac: NpdRbacCapabilities,
    onQuickAddReason: (code: String, name: String) -> Unit,
    onConfirm: (reason: String, details: String, overrideReason: String, onDone: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var selectedReason by remember { mutableStateOf(reasonOptions.firstOrNull()?.value.orEmpty()) }
    var details by remember { mutableStateOf("") }
    var overrideReason by remember { mutableStateOf("") }
    var showAddReason by remember { mutableStateOf(false) }
    var newReasonCode by remember { mutableStateOf(NpdValidation.nextNfReasonCode(configMasters)) }
    var newReasonName by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    val links = remember(enquiry, salesDocs, prcs) {
        NpdValidation.findEnquiryLinkedDocs(enquiry, salesDocs, prcs, emptyList())
    }
    val needsOverride = NpdValidation.isClosedLockedEnquiry(enquiry) ||
        links.activeQuotation != null ||
        links.activeSamplePrcs.isNotEmpty()

    ErpFormDialog(
        title = "Reject Enquiry (Not Feasible) — ${enquiry.docNo}",
        confirmLabel = if (submitting) "Rejecting..." else "Confirm Rejection",
        confirmEnabled = !submitting && rbac.canDecideNpd,
        onDismiss = { if (!submitting) onDismiss() },
        onConfirm = {
            if (submitting) return@ErpFormDialog
            val check = NpdValidation.validateRejectDecision(
                enquiry = enquiry,
                reason = selectedReason,
                salesDocs = salesDocs,
                prcs = prcs,
                overrideReason = overrideReason,
                rbac = rbac
            )
            if (!check.valid) {
                errorText = check.errors.firstOrNull() ?: "Rejection blocked."
                return@ErpFormDialog
            }
            submitting = true
            onConfirm(selectedReason, details, overrideReason) { ok ->
                submitting = false
                if (ok) onDismiss()
            }
        }
    ) {
        if (needsOverride) {
            Surface(
                color = t.dangerBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    links.activeQuotation?.let {
                        Text("Active Quotation: ${it.docNo}", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                    }
                    if (links.activeSamplePrcs.isNotEmpty()) {
                        Text(
                            "Active Sample PRC: ${links.activeSamplePrcs.joinToString(", ") { it.prcNo }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textPrimary
                        )
                    }
                    if (NpdValidation.isClosedLockedEnquiry(enquiry)) {
                        Text("Locked Status: ${enquiry.status}", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                    }
                    Text(
                        if (rbac.canReopenOrOverride) "Admin override reason is required." else "Only Admin can reject with active downstream documents.",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.dangerInk,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        ErpSearchableDropdownField(
            label = "Non-Feasibility Reason *",
            selectedValue = selectedReason,
            options = reasonOptions,
            onSelect = {
                selectedReason = it
                errorText = ""
            },
            placeholder = "Search reason...",
            onAddNewWithQuery = if (rbac.canManageNfReasons) {
                { query ->
                    newReasonCode = NpdValidation.nextNfReasonCode(configMasters)
                    newReasonName = query
                    showAddReason = true
                }
            } else null,
            addNewLabel = "+ Add Non-Feasibility Reason"
        )
        if (showAddReason && rbac.canManageNfReasons) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(newReasonCode, { newReasonCode = it }, "Code", modifier = Modifier.weight(0.38f))
                ErpTextField(newReasonName, { newReasonName = it }, "Reason Description *", modifier = Modifier.weight(0.62f))
            }
            Button(
                onClick = {
                    val check = NpdValidation.validateNfReasonSave(
                        code = newReasonCode,
                        name = newReasonName,
                        configMasters = configMasters,
                        rbac = rbac
                    )
                    if (!check.valid) {
                        errorText = check.errors.firstOrNull() ?: "Invalid NF reason."
                        return@Button
                    }
                    val code = newReasonCode.trim().ifBlank { NpdValidation.nextNfReasonCode(configMasters) }
                    val name = newReasonName.trim()
                    onQuickAddReason(code, name)
                    selectedReason = "$code — $name"
                    newReasonName = ""
                    showAddReason = false
                    errorText = ""
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text("Save Reason to Master")
            }
        }
        ErpTextField(
            value = details,
            onValueChange = { details = it },
            label = "Technical Justification / Customer Feedback",
            singleLine = false,
            minLines = 2
        )
        if (needsOverride && rbac.canReopenOrOverride) {
            ErpTextField(
                value = overrideReason,
                onValueChange = {
                    overrideReason = it
                    errorText = ""
                },
                label = "Admin Override Reason *"
            )
        }
        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.labelSmall,
                color = t.dangerInk,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun NpdReopenDialog(
    enquiry: SalesDocRecord,
    rbac: NpdRbacCapabilities,
    onConfirm: (reason: String, onDone: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var reason by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    ErpFormDialog(
        title = "Reopen Enquiry — ${enquiry.docNo}",
        confirmLabel = if (submitting) "Reopening..." else "Reopen to Pending",
        confirmEnabled = !submitting && rbac.canReopenOrOverride,
        onDismiss = { if (!submitting) onDismiss() },
        onConfirm = {
            if (submitting) return@ErpFormDialog
            val check = NpdValidation.validateReopenDecision(enquiry, reason, rbac)
            if (!check.valid) {
                errorText = check.errors.firstOrNull() ?: "Cannot reopen."
                return@ErpFormDialog
            }
            submitting = true
            onConfirm(reason.trim()) { ok ->
                submitting = false
                if (ok) onDismiss()
            }
        }
    ) {
        Text(
            text = "Admin Action: resets feasibility and line statuses back to PENDING and logs the reason in audit history.",
            style = MaterialTheme.typography.bodySmall,
            color = t.textMeta
        )
        ErpTextField(
            value = reason,
            onValueChange = {
                reason = it
                errorText = ""
            },
            label = "Reopen Reason * (min 3 chars)",
            singleLine = false,
            minLines = 2
        )
        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.labelSmall,
                color = t.dangerInk,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun NpdHandoffLinePickerDialog(
    isSamplePrc: Boolean,
    enquiry: SalesDocRecord,
    prcs: List<PrcRecord>,
    purchaseDocs: List<PurchaseDocRecord>,
    rbac: NpdRbacCapabilities,
    onConfirm: (line: SalesLineItem, qty: Double) -> Boolean,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val lines = remember(enquiry) { GvplSalesCatalog.parseSalesLines(enquiry.itemsJson) }
    val initialIdx = remember(lines) {
        lines.indexOfFirst { !it.feasibilityStatus.equals("NOT_FEASIBLE", true) }.takeIf { it >= 0 } ?: 0
    }
    var selectedIdx by remember(enquiry) { mutableIntStateOf(initialIdx) }
    var qtyText by remember(enquiry) {
        mutableStateOf(NpdValidation.formatQty(lines.getOrNull(initialIdx)?.qty?.takeIf { it > 0.0 } ?: 1.0))
    }
    var errorText by remember { mutableStateOf("") }

    ErpFormDialog(
        title = if (isSamplePrc) "Raise Sample PRC — ${enquiry.docNo}" else "Raise Purchase Indent — ${enquiry.docNo}",
        confirmLabel = if (isSamplePrc) "Open Sample PRC" else "Open Indent",
        confirmEnabled = lines.isNotEmpty(),
        onDismiss = onDismiss,
        onConfirm = {
            val line = lines.getOrNull(selectedIdx)
            if (line == null) {
                errorText = "Select an enquiry line item."
                return@ErpFormDialog
            }
            val qty = qtyText.trim().toDoubleOrNull() ?: 0.0
            val check = if (isSamplePrc) {
                NpdValidation.validateSamplePrcHandoff(enquiry, line.itemName, qty, prcs, rbac)
            } else {
                NpdValidation.validateIndentHandoff(enquiry, line.itemName, qty, purchaseDocs, rbac)
            }
            if (!check.valid) {
                errorText = check.errors.firstOrNull() ?: "Handoff blocked."
                return@ErpFormDialog
            }
            if (onConfirm(line, qty)) onDismiss()
        }
    ) {
        lines.forEachIndexed { idx, ln ->
            val selected = idx == selectedIdx
            val blockErr = remember(ln, prcs, purchaseDocs, rbac) {
                val res = if (isSamplePrc) {
                    NpdValidation.validateSamplePrcHandoff(enquiry, ln.itemName, ln.qty.coerceAtLeast(1.0), prcs, rbac)
                } else {
                    NpdValidation.validateIndentHandoff(enquiry, ln.itemName, ln.qty.coerceAtLeast(1.0), purchaseDocs, rbac)
                }
                if (res.valid) null else res.errors.firstOrNull()
            }
            Surface(
                color = if (selected) t.accentPrimary.copy(alpha = 0.12f) else t.headerSurface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selectedIdx = idx
                        qtyText = NpdValidation.formatQty(if (ln.qty > 0.0) ln.qty else 1.0)
                        errorText = ""
                    }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${idx + 1}. ${ln.itemName}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = t.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(
                            ln.feasibilityStatus.ifBlank { "PENDING" },
                            when (ln.feasibilityStatus.uppercase()) {
                                "FEASIBLE" -> BadgeTone.SUCCESS
                                "NOT_FEASIBLE" -> BadgeTone.DANGER
                                else -> BadgeTone.WARNING
                            }
                        )
                    }
                    Text(
                        "Qty: ${NpdValidation.formatQty(ln.qty)} ${ln.uom} | Drg: ${ln.drawingReceipt}" +
                            if (ln.toolCost > 0.0) " | Tool: ₹${NpdValidation.formatQty(ln.toolCost)}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                    if (blockErr != null) {
                        Text(
                            text = blockErr,
                            style = MaterialTheme.typography.labelSmall,
                            color = t.dangerInk
                        )
                    }
                }
            }
        }
        ErpTextField(
            value = qtyText,
            onValueChange = {
                qtyText = it
                errorText = ""
            },
            label = if (isSamplePrc) "Sample PRC Quantity *" else "Purchase Indent Quantity *"
        )
        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.labelSmall,
                color = t.dangerInk,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
