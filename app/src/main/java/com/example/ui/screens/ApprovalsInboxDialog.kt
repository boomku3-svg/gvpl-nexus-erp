package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ApprovalInboxItem
import com.example.data.EnterpriseUpgradeEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private val INBOX_CATEGORIES = listOf(
    "ALL" to "All",
    "SALES_ORDER" to "Sales Orders",
    "MRP_RUN" to "MRP Runs",
    "PURCHASE" to "PR / PO",
    "GRN_IQC" to "GRN & IQC",
    "MR_MIV" to "MR / MIV",
    "SUBCONTRACT" to "Subcontract",
    "QC_SERIAL" to "QC Serials",
    "SALES_INVOICE" to "Invoices"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApprovalsInboxDialog(
    viewModel: ErpViewModel,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }

    val t = LocalGvplTheme.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()

    val inboxItems = remember(
        allSalesDocs, bomDefinitions, allPurchaseDocs, allStoreTxns,
        allOutsourceChallans, allQcRecords, allFinanceVouchers
    ) {
        EnterpriseUpgradeEngine.buildApprovalsInboxItems(
            salesDocs = allSalesDocs,
            bomDefinitions = bomDefinitions,
            purchaseDocs = allPurchaseDocs,
            storeTxns = allStoreTxns,
            outsourceChallans = allOutsourceChallans,
            qcRecords = allQcRecords,
            financeVouchers = allFinanceVouchers
        )
    }

    var selectedCategory by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var rejectTarget by remember { mutableStateOf<ApprovalInboxItem?>(null) }
    var rejectReason by remember { mutableStateOf("") }
    var rejectError by remember { mutableStateOf<String?>(null) }

    val isApproverMode = appSettings.activeOperatorMode.equals("APPROVER", ignoreCase = true) || session.isAdmin
    val countsByCat = remember(inboxItems) {
        inboxItems.groupingBy { it.category }.eachCount()
    }
    val filteredItems = remember(inboxItems, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        inboxItems.filter { item ->
            (selectedCategory == "ALL" || item.category == selectedCategory) &&
                (q.isBlank() ||
                    item.docNo.lowercase().contains(q) ||
                    item.title.lowercase().contains(q) ||
                    item.subtitle.lowercase().contains(q) ||
                    item.salesOrderRef.lowercase().contains(q))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(14.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Approvals Inbox (${inboxItems.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "Mode: ${appSettings.activeOperatorMode} | Strict Maker-Checker: ${if (appSettings.strictMakerCheckerEnabled) "ON" else "Auto-Approve"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("approvals_inbox_close_btn")
                    ) {
                        Text("Close")
                    }
                }

                // Role Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Operator Mode:",
                        style = MaterialTheme.typography.labelMedium,
                        color = t.textSecondary
                    )
                    listOf("MAKER", "APPROVER").forEach { mode ->
                        val active = appSettings.activeOperatorMode.equals(mode, ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.updateEnterpriseSettings(operatorMode = mode) },
                            label = { Text(mode, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (mode == "APPROVER") t.successBg else t.warningBg,
                                selectedLabelColor = if (mode == "APPROVER") t.successInk else t.warningInk
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inbox_mode_${mode.lowercase()}")
                        )
                    }
                }

                if (!isApproverMode) {
                    Surface(
                        color = t.warningBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Switch Operator Mode to APPROVER to approve or reject pending documents.",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.warningInk,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Doc No, Party, SO Ref...") },
                    singleLine = true,
                    leadingIcon = { Icon(GvplIcons.Search, contentDescription = "Search approvals", modifier = Modifier.size(18.dp)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("approvals_search_input")
                )

                // 8 Category Filter Tabs + ALL
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    INBOX_CATEGORIES.forEach { (key, label) ->
                        val count = if (key == "ALL") inboxItems.size else (countsByCat[key] ?: 0)
                        FilterChip(
                            selected = selectedCategory == key,
                            onClick = { selectedCategory = key },
                            label = { Text("$label ($count)", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = t.accentContainer,
                                selectedLabelColor = t.accentPrimary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inbox_cat_${key.lowercase()}")
                        )
                    }
                }

                HorizontalDivider(color = t.border)

                if (filteredItems.isEmpty()) {
                    EmptyStateCard(
                        title = "Approvals Queue Clear",
                        subtitle = if (inboxItems.isEmpty()) {
                            "No documents are waiting for Checker approval."
                        } else {
                            "No pending items match the selected category or search."
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredItems, key = { "${it.collectionName}_${it.id}_${it.docNo}" }) { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.headerSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.docNo,
                                                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                                color = t.accentPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = t.textPrimary
                                            )
                                            Text(
                                                text = item.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textSecondary
                                            )
                                        }
                                        StatusBadge(item.statusLabel.replace('_', ' '), BadgeTone.WARNING)
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StatusBadge(item.category.replace('_', ' '), BadgeTone.INFO)
                                        StatusBadge(item.qtyOrAmountLabel, BadgeTone.NEUTRAL)
                                        if (item.salesOrderRef.isNotBlank()) {
                                            StatusBadge("SO: ${item.salesOrderRef}", BadgeTone.INFO)
                                        }
                                        if (item.mrpRef.isNotBlank()) {
                                            StatusBadge("MRP: ${item.mrpRef}", BadgeTone.INFO)
                                        }
                                    }
                                    Text(
                                        text = "Date: ${item.docDate.ifBlank { "-" }} | By: ${item.requestedBy}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            enabled = isApproverMode,
                                            onClick = { viewModel.approveInboxItem(item, "Approved via Maker-Checker Inbox") },
                                            colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("inbox_approve_${item.id}")
                                        ) {
                                            Text("Approve")
                                        }
                                        OutlinedButton(
                                            enabled = isApproverMode,
                                            onClick = {
                                                rejectTarget = item
                                                rejectReason = ""
                                                rejectError = null
                                            },
                                            border = BorderStroke(1.dp, t.dangerBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("inbox_reject_${item.id}")
                                        ) {
                                            Text("Reject", color = t.dangerInk)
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

    rejectTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text("Reject ${target.docNo}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a mandatory rejection reason for ${target.title}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    OutlinedTextField(
                        value = rejectReason,
                        onValueChange = {
                            rejectReason = it
                            rejectError = null
                        },
                        label = { Text("Rejection Reason *") },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inbox_reject_reason_input")
                    )
                    rejectError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = t.dangerInk)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (rejectReason.trim().isEmpty()) {
                            rejectError = "Rejection reason is required."
                        } else {
                            viewModel.rejectInboxItem(target, rejectReason.trim())
                            rejectTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inbox_reject_confirm_btn")
                ) {
                    Text("Confirm Reject")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { rejectTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
