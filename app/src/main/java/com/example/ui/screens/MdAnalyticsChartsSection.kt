package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ErpDestination
import com.example.data.Phase3Engines
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormatters
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.ErpViewModel
import kotlin.math.max

@Composable
fun MdAnalyticsChartsSection(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val vouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()
    val expenses by viewModel.factoryExpenses.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val capas by viewModel.capaRecords.collectAsStateWithLifecycle()
    val configs by viewModel.configMasters.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()

    val oeeRows = remember(configs, downtime, processLogs) {
        Phase3Engines.computeMachineOee(configs, downtime, processLogs)
    }
    val analytics = remember(vouchers, expenses, prcs, qcRecords, processLogs, capas, oeeRows) {
        Phase3Engines.buildMdAnalytics(vouchers, expenses, prcs, qcRecords, processLogs, capas, oeeRows)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("md_analytics_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Executive MD Financial & Plant KPI Strip (2x2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiTile(
                title = "Gross Margin %",
                value = ErpFormatters.pct(analytics.grossMarginPct),
                subtitle = "Rev ${ErpFormatters.inrCompact(analytics.totalRevenueInr)}",
                icon = GvplIcons.ReportChart,
                accentColor = if (analytics.grossMarginPct >= 15.0) t.successInk else t.warningInk,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.navigateTo(ErpDestination.ACCOUNTS_BILLING) }
            )
            KpiTile(
                title = "Export Revenue",
                value = ErpFormatters.inrCompact(analytics.exportRevenueInr),
                subtitle = "USD/EUR/GBP INR eq.",
                icon = GvplIcons.PackingDispatch,
                accentColor = t.accentPrimary,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.navigateTo(ErpDestination.ACCOUNTS_BILLING) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiTile(
                title = "Avg Machine OEE",
                value = ErpFormatters.pct(analytics.avgOeePct),
                subtitle = "${oeeRows.size} machines tracked",
                icon = GvplIcons.WrenchMaintenance,
                accentColor = if (analytics.avgOeePct >= 75.0) t.successInk else t.warningInk,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.navigateTo(ErpDestination.MAINTENANCE) }
            )
            KpiTile(
                title = "Open CAPA 8D",
                value = analytics.openCapaCount.toString(),
                subtitle = "Customer RMA & ISO",
                icon = GvplIcons.QualityNdt,
                accentColor = if (analytics.openCapaCount > 0) t.dangerInk else t.successInk,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.navigateTo(ErpDestination.QUALITY_NDT) }
            )
        }

        // 6-Month Revenue vs Purchase & Expense Grouped Bar Chart (Compose Canvas)
        GvplCard(
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.testTag("md_revenue_expense_chart")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MD Executive: 6-Month Revenue vs Cost",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Sales + Exports vs Purchase Bills + Factory Expenses (INR)",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = "Cost ${ErpFormatters.inrCompact(analytics.totalPurchaseInr + analytics.totalExpensesInr)}",
                    tone = BadgeTone.WARNING
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendDot(color = t.accentPrimary, label = "Revenue (${ErpFormatters.inrCompact(analytics.totalRevenueInr)})")
                ChartLegendDot(color = t.warningInk, label = "Purchase + Expenses")
            }
            Spacer(Modifier.height(12.dp))
            MonthlyRevenueCostBarChart(series = analytics.monthlySeries)
        }

        // Top Rejection Reasons & Active Production Stage WIP Load
        GvplCard(
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.testTag("md_rejection_wip_card")
        ) {
            Text(
                text = "Top Rejection Reasons & Active Stage WIP",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = t.textPrimary
            )
            Spacer(Modifier.height(10.dp))

            Text(
                text = "TOP REJECTION CAUSES (QC + SHOP-FLOOR)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = t.dangerInk
            )
            Spacer(Modifier.height(6.dp))
            if (analytics.topRejections.isEmpty()) {
                Text(
                    text = "Zero rejections logged in current financial year.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textMeta
                )
            } else {
                val maxRej = max(1.0, analytics.topRejections.maxOf { it.value })
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    analytics.topRejections.forEach { item ->
                        HorizontalMetricBarRow(
                            label = item.label,
                            valueText = "${ErpFormatters.qty(item.value)} NOS",
                            progress = (item.value / maxRej).toFloat().coerceIn(0f, 1f),
                            barColor = t.dangerInk
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "ACTIVE STAGE WIP LOAD (PENDING QTY)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = t.accentPrimary
            )
            Spacer(Modifier.height(6.dp))
            if (analytics.stageLoads.isEmpty()) {
                Text(
                    text = "No active PRC WIP backlog on shop-floor stages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textMeta
                )
            } else {
                val maxStage = max(1.0, analytics.stageLoads.maxOf { it.value })
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    analytics.stageLoads.forEach { st ->
                        HorizontalMetricBarRow(
                            label = st.label,
                            valueText = "${ErpFormatters.qty(st.value)} NOS",
                            progress = (st.value / maxStage).toFloat().coerceIn(0f, 1f),
                            barColor = t.accentPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    val t = LocalGvplTheme.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = t.textSecondary
        )
    }
}

@Composable
private fun MonthlyRevenueCostBarChart(series: List<Phase3Engines.MonthlyFinanceBar>) {
    val t = LocalGvplTheme.current
    val maxVal = remember(series) {
        max(1.0, series.maxOfOrNull { max(it.revenueInr, it.expenseAndPurchaseInr) } ?: 1.0)
    }
    val revColor = t.accentPrimary
    val costColor = t.warningInk
    val gridColor = t.border

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            val w = size.width
            val h = size.height
            val topPad = 8.dp.toPx()
            val usableH = (h - topPad).coerceAtLeast(1f)

            // 4 horizontal gridlines
            for (i in 0..3) {
                val y = topPad + (usableH * i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (series.isEmpty()) return@Canvas
            val groupW = w / series.size
            val barW = (groupW * 0.30f).coerceIn(6.dp.toPx(), 24.dp.toPx())
            val gap = 3.dp.toPx()
            val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            series.forEachIndexed { index, bar ->
                val centerX = groupW * index + groupW / 2f
                val revH = ((bar.revenueInr / maxVal).toFloat() * usableH).coerceIn(0f, usableH)
                val costH = ((bar.expenseAndPurchaseInr / maxVal).toFloat() * usableH).coerceIn(0f, usableH)

                if (revH > 1f) {
                    drawRoundRect(
                        color = revColor,
                        topLeft = Offset(centerX - barW - gap / 2f, h - revH),
                        size = Size(barW, revH),
                        cornerRadius = radius
                    )
                }
                if (costH > 1f) {
                    drawRoundRect(
                        color = costColor,
                        topLeft = Offset(centerX + gap / 2f, h - costH),
                        size = Size(barW, costH),
                        cornerRadius = radius
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            series.forEach { bar ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = bar.monthLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = ErpFormatters.inrCompact(bar.revenueInr),
                        style = TabularNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = t.accentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HorizontalMetricBarRow(
    label: String,
    valueText: String,
    progress: Float,
    barColor: Color
) {
    val t = LocalGvplTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = t.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueText,
                style = TabularNumberStyle.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = MaterialTheme.typography.labelSmall.fontSize
                ),
                color = barColor
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = barColor,
            trackColor = t.headerSurface
        )
    }
}
