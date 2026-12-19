package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlertSeverity
import com.example.data.AppSettingsState
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@Composable
fun SmartAlertsScreen(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState
) {
    val t = LocalGvplTheme.current
    val allAlerts by viewModel.smartAlerts.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    var filterCat by remember { mutableStateOf("ALL") }

    val enabledAlerts = remember(allAlerts, appSettings) {
        if (!appSettings.alertsEnabled) emptyList()
        else allAlerts.filter { alert ->
            when (alert.category) {
                "Inventory" -> appSettings.alertLowStock
                "Production", "Logistics" -> appSettings.alertDelayedPrcDispatch
                "Quality" -> appSettings.alertQcHoldReject
                "Outsource" -> appSettings.alertPendingOutsource
                "Maintenance" -> appSettings.alertMachineDowntime
                "Security" -> appSettings.alertPendingApprovals
                else -> true
            }
        }
    }

    val filtered = remember(enabledAlerts, filterCat) {
        if (filterCat == "ALL") enabledAlerts
        else enabledAlerts.filter {
            it.category.equals(filterCat, true) || it.severity.name.equals(filterCat, true)
        }
    }

    val criticalCount = enabledAlerts.count { it.severity == AlertSeverity.CRITICAL }
    val warningCount = enabledAlerts.count { it.severity == AlertSeverity.WARNING }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                    title = "Warnings & Pending",
                    value = warningCount.toString(),
                    subtitle = "${enabledAlerts.size} total active",
                    icon = GvplIcons.BellAlert,
                    accentColor = t.warningInk,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            FilterChipStrip(
                options = listOf(
                    "ALL" to "All (${enabledAlerts.size})",
                    "CRITICAL" to "Critical ($criticalCount)",
                    "Inventory" to "Stock",
                    "Production" to "PRC",
                    "Quality" to "QC/NDT",
                    "Maintenance" to "Machines",
                    "Outsource" to "Vendors",
                    "Security" to "Approvals"
                ),
                selectedKey = filterCat,
                onSelect = { filterCat = it },
                testTagPrefix = "alerts_filter"
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (appSettings.alertsEnabled) "All Plant Operations Clear" else "Smart Alerts Paused",
                    subtitle = if (appSettings.alertsEnabled) {
                        "No critical stock shortages, QC rejections, delayed PRCs, or open machine breakdowns."
                    } else {
                        "Re-enable Smart Alerts inside App Settings to monitor real-time ERP exceptions."
                    }
                )
            }
        } else {
            items(filtered, key = { it.id }) { alert ->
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            StatusBadge(label = alert.severity.name, tone = tone)
                            StatusBadge(label = alert.category, tone = BadgeTone.NEUTRAL)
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
                    Spacer(Modifier.height(8.dp))
                    val matchedLowStockItem = remember(alert, itemsList) {
                        if (alert.category == "Inventory") {
                            itemsList.firstOrNull {
                                (alert.badgeCode.isNotBlank() && it.itemCode.equals(alert.badgeCode, true)) ||
                                    alert.title.contains(it.itemName, true)
                            }
                        } else null
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Open ${alert.targetDestination.title}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = t.accentPrimary
                            )
                            Icon(
                                imageVector = GvplIcons.ChevronRight,
                                contentDescription = null,
                                tint = t.accentPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (matchedLowStockItem != null && viewModel.canCurrentUserWrite("Purchase")) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    viewModel.requestPurchaseIndentForItem(
                                        item = matchedLowStockItem,
                                        sourceLabel = "Low Stock Alert"
                                    )
                                },
                                modifier = Modifier.testTag("alert_raise_indent_${matchedLowStockItem.id}"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Raise Purchase Indent",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.accentPrimary
                                )
                            }
                        } else if (session.isAdmin && alert.id.startsWith("po_approval_")) {
                            val poId = alert.id.removePrefix("po_approval_")
                            val matchedPo = purchaseDocs.firstOrNull { it.id == poId }
                            if (matchedPo != null) {
                                androidx.compose.material3.Button(
                                    onClick = { viewModel.approvePurchaseOrder(matchedPo) },
                                    modifier = Modifier.testTag("alert_approve_po_${matchedPo.id}"),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "MD Approve PO",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
