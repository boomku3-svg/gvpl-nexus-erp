package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlertSeverity
import com.example.data.AppSettingsState
import com.example.data.SmartAlertsEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartAlertsScreen(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState
) {
    val t = LocalGvplTheme.current
    val allAlerts by viewModel.allSmartAlerts.collectAsStateWithLifecycle()
    val triageMap by viewModel.alertTriageMap.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var showTriaged by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var severityFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Refresh countdown labels & auto-surface expired snoozes once per minute
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val enabledAlerts = remember(allAlerts, appSettings) {
        allAlerts.filter { SmartAlertsEngine.isCategoryEnabled(it.category, appSettings) }
    }

    val activeAlerts = remember(enabledAlerts, triageMap, nowMs) {
        enabledAlerts.filter { !SmartAlertsEngine.isTriaged(triageMap[it.id], nowMs) }
    }
    val triagedAlerts = remember(enabledAlerts, triageMap, nowMs) {
        enabledAlerts.filter { SmartAlertsEngine.isTriaged(triageMap[it.id], nowMs) }
    }

    val filtered = remember(enabledAlerts, triageMap, showTriaged, categoryFilter, severityFilter, searchQuery, nowMs) {
        SmartAlertsEngine.filterAlerts(
            alerts = enabledAlerts,
            triageMap = triageMap,
            showTriaged = showTriaged,
            categoryFilter = categoryFilter,
            severityFilter = severityFilter,
            searchQuery = searchQuery,
            nowMs = nowMs
        )
    }

    val criticalCount = activeAlerts.count { it.severity == AlertSeverity.CRITICAL }
    val warningCount = activeAlerts.count { it.severity == AlertSeverity.WARNING }
    val hasActiveFilter = categoryFilter != "ALL" || severityFilter != "ALL" || searchQuery.isNotBlank()

    val availableCategories = remember(session.isAdmin, enabledAlerts) {
        SmartAlertsEngine.ALL_CATEGORIES.filter { cat ->
            (cat != SmartAlertsEngine.CAT_APPROVALS || session.isAdmin) &&
                (enabledAlerts.any { it.category == cat } || categoryFilter == cat)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // KPI Summary Strip
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile(
                    title = "Critical Alerts",
                    value = criticalCount.toString(),
                    subtitle = "Immediate plant action",
                    icon = GvplIcons.AlertTriangle,
                    accentColor = t.dangerInk,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    title = "Warnings",
                    value = warningCount.toString(),
                    subtitle = "${activeAlerts.size} active • ${triagedAlerts.size} snoozed/ack",
                    icon = GvplIcons.BellAlert,
                    accentColor = t.warningInk,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Active vs Snoozed/Acknowledged Toggle + Restore All
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlertFilterPill(
                    label = "Active (${activeAlerts.size})",
                    selected = !showTriaged,
                    activeColor = t.accentPrimary,
                    onClick = { showTriaged = false },
                    testTag = "alerts_tab_active"
                )
                AlertFilterPill(
                    label = "Snoozed / Ack (${triagedAlerts.size})",
                    selected = showTriaged,
                    activeColor = t.warningInk,
                    onClick = { showTriaged = true },
                    testTag = "alerts_tab_triaged"
                )
                Spacer(Modifier.weight(1f))
                if (showTriaged && triagedAlerts.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { viewModel.restoreAllTriagedAlerts() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("alerts_restore_all_btn"),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, t.accentBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Restore All",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary
                        )
                    }
                }
            }
        }

        // Live Search Input + Severity Filter Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search alerts, item code, PRC, customer...",
                            color = t.textMeta,
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = GvplIcons.Search,
                            contentDescription = "Search alerts",
                            tint = t.textMeta,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("alerts_search_clear_btn")
                            ) {
                                Icon(
                                    imageVector = GvplIcons.CloseX,
                                    contentDescription = "Clear search",
                                    tint = t.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = t.accentPrimary,
                        unfocusedBorderColor = t.border,
                        focusedTextColor = t.textPrimary,
                        unfocusedTextColor = t.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alerts_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlertFilterPill(
                        label = "All Severity",
                        selected = severityFilter == "ALL",
                        activeColor = t.accentPrimary,
                        onClick = { severityFilter = "ALL" },
                        testTag = "alerts_sev_all"
                    )
                    AlertFilterPill(
                        label = "Critical",
                        selected = severityFilter == "CRITICAL",
                        activeColor = t.dangerInk,
                        onClick = { severityFilter = "CRITICAL" },
                        testTag = "alerts_sev_critical"
                    )
                    AlertFilterPill(
                        label = "Warning",
                        selected = severityFilter == "WARNING",
                        activeColor = t.warningInk,
                        onClick = { severityFilter = "WARNING" },
                        testTag = "alerts_sev_warning"
                    )
                    if (hasActiveFilter) {
                        AlertFilterPill(
                            label = "Reset",
                            selected = false,
                            activeColor = t.accentPrimary,
                            onClick = {
                                categoryFilter = "ALL"
                                severityFilter = "ALL"
                                searchQuery = ""
                            },
                            testTag = "alerts_reset_filters_btn"
                        )
                    }
                }

                // Canonical Category Chips (all active categories, Approvals hidden for non-admins)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AlertFilterPill(
                        label = "All Categories",
                        selected = categoryFilter == "ALL",
                        activeColor = t.accentPrimary,
                        onClick = { categoryFilter = "ALL" },
                        testTag = "alerts_cat_all"
                    )
                    availableCategories.forEach { cat ->
                        AlertFilterPill(
                            label = cat,
                            selected = categoryFilter == cat,
                            activeColor = t.accentPrimary,
                            onClick = { categoryFilter = cat },
                            testTag = "alerts_cat_${cat.lowercase().replace(" ", "_").replace("&", "and")}"
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = when {
                        !appSettings.alertsEnabled -> "Smart Alerts Paused"
                        hasActiveFilter -> "No Matching Alerts"
                        showTriaged -> "No Snoozed or Acknowledged Alerts"
                        else -> "All Plant Operations Clear"
                    },
                    subtitle = when {
                        !appSettings.alertsEnabled -> "Re-enable Smart Alerts inside App Settings to monitor real-time ERP exceptions."
                        hasActiveFilter -> "No alerts match your current search, severity, or category filter."
                        showTriaged -> "Alerts you acknowledge or snooze will appear here until restored or expired."
                        else -> "Zero active stock shortages, QC rejections, delayed PRCs/dispatches, or open breakdowns."
                    },
                    actionLabel = if (hasActiveFilter) "Reset Filters" else null,
                    onAction = if (hasActiveFilter) {
                        {
                            categoryFilter = "ALL"
                            severityFilter = "ALL"
                            searchQuery = ""
                        }
                    } else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { alert ->
                val triage = triageMap[alert.id]
                val tone = when (alert.severity) {
                    AlertSeverity.CRITICAL -> BadgeTone.DANGER
                    AlertSeverity.WARNING -> BadgeTone.WARNING
                    AlertSeverity.INFO -> BadgeTone.INFO
                }
                val accentBorder = when (alert.severity) {
                    AlertSeverity.CRITICAL -> t.dangerBorder
                    AlertSeverity.WARNING -> t.warningBorder
                    AlertSeverity.INFO -> t.accentBorder
                }
                val matchedLowStockItem = remember(alert, itemsList) {
                    when {
                        alert.targetItemId.isNotBlank() -> itemsList.firstOrNull { it.id == alert.targetItemId }
                        alert.category == SmartAlertsEngine.CAT_INVENTORY -> itemsList.firstOrNull {
                            alert.badgeCode.isNotBlank() && it.itemCode.equals(alert.badgeCode, true)
                        }
                        else -> null
                    }
                }
                val matchedPo = remember(alert, purchaseDocs) {
                    when {
                        alert.targetPoId.isNotBlank() -> purchaseDocs.firstOrNull { it.id == alert.targetPoId }
                        alert.id.startsWith("po_approval_") -> purchaseDocs.firstOrNull { it.id == alert.id.removePrefix("po_approval_") }
                        else -> null
                    }
                }

                GvplCard(
                    modifier = Modifier
                        .clickable { viewModel.navigateTo(alert.targetDestination) }
                        .testTag("alert_card_${alert.id}"),
                    borderColor = accentBorder
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            StatusBadge(label = alert.severity.name, tone = tone)
                            StatusBadge(label = alert.category, tone = BadgeTone.NEUTRAL)
                            if (showTriaged && triage != null) {
                                val badgeText = if (triage.mode == "ACK") {
                                    "ACK"
                                } else {
                                    "SNOOZED ${SmartAlertsEngine.formatSnoozeRemaining(triage.untilMillis, nowMs)}"
                                }
                                StatusBadge(label = badgeText, tone = BadgeTone.INFO)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = t.headerSurface,
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Text(
                                text = alert.badgeCode,
                                style = MonoCodeStyle,
                                color = t.accentPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = alert.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = alert.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    Spacer(Modifier.height(10.dp))

                    // Action Row (all >= 48.dp touch targets)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.navigateTo(alert.targetDestination) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("alert_open_${alert.id}"),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.border),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Open ${alert.targetDestination.title}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = t.accentPrimary
                            )
                        }

                        if (matchedLowStockItem != null && viewModel.canCurrentUserWrite("Purchase")) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.requestPurchaseIndentForItem(
                                        item = matchedLowStockItem,
                                        sourceLabel = "Low Stock Alert"
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_raise_indent_${matchedLowStockItem.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Raise Indent",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.accentPrimary
                                )
                            }
                        }

                        if (session.isAdmin && matchedPo != null) {
                            Button(
                                onClick = { viewModel.approvePurchaseOrder(matchedPo) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_approve_po_${matchedPo.id}"),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "MD Approve PO",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        if (showTriaged) {
                            OutlinedButton(
                                onClick = { viewModel.restoreAlert(alert.id) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_restore_${alert.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.successInk.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Restore",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.successInk
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.acknowledgeAlert(alert.id) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_ack_${alert.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Ack",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textPrimary
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.snoozeAlert(alert.id, SmartAlertsEngine.SNOOZE_4H_MS, "4h")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_snooze4_${alert.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Snooze 4h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.snoozeAlert(alert.id, SmartAlertsEngine.SNOOZE_24H_MS, "24h")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("alert_snooze24_${alert.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Snooze 24h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertFilterPill(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(24.dp),
        color = if (selected) activeColor else t.cardSurface,
        border = BorderStroke(1.dp, if (selected) activeColor else t.border)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) Color.White else t.textPrimary,
                maxLines = 1
            )
        }
    }
}
