package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.ErpDestination
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormatters
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.MetricPill
import com.example.ui.components.SalesTrendLineChart
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: ErpViewModel,
    onOpenAiAssistant: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenGlobalSearch: () -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {}
) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current
    val kpis by viewModel.dashboardKpis.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val workspace by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val smartAlerts by viewModel.smartAlerts.collectAsStateWithLifecycle()
    val attendance by viewModel.shiftAttendance.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val diagnosticIssues by viewModel.diagnosticIssues.collectAsStateWithLifecycle()
    var stageFilter by remember { mutableStateOf("ACTIVE") }

    val openBreakdowns = remember(downtime) { downtime.count { it.status != "RESOLVED" } }
    val presentStaff = remember(attendance) { attendance.count { it.status == "PRESENT" || it.status == "OVERTIME" } }
    val onlineUsers = remember(members) { members.count { it.active && it.role != "pending" && it.online } }
    val pendingApprovals = remember(members) { members.filter { !it.active || it.role == "pending" } }

    val visibleStages = remember(kpis.stageWorkloads, stageFilter) {
        if (stageFilter == "ACTIVE") {
            kpis.stageWorkloads.filter { it.pendingQc > 0 || it.pendingQty > 0 || it.stockQty > 0 }
                .ifEmpty { kpis.stageWorkloads.take(8) }
        } else {
            kpis.stageWorkloads
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Universal Global Search Bar
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onOpenGlobalSearch)
                    .testTag("dashboard_global_search_bar"),
                shape = RoundedCornerShape(8.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = GvplIcons.Search,
                        contentDescription = "Search across entire ERP",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Search Sales, PRCs, Heat Nos, Items, Vendors, QC...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = t.textMeta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadge(label = "v${BuildConfig.VERSION_NAME}", tone = BadgeTone.INFO)
                }
            }
        }

        // Admin Pending Staff Approval Requests Banner
        if (session.isAdmin && pendingApprovals.isNotEmpty()) {
            item {
                GvplCard(
                    backgroundColor = t.warningBg,
                    borderColor = t.warningInk,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${pendingApprovals.size} Pending Approval Request${if (pendingApprovals.size > 1) "s" else ""}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.warningInk
                            )
                            Text(
                                text = pendingApprovals.joinToString(", ") { it.displayName.ifBlank { it.email } },
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { viewModel.navigateTo(ErpDestination.USER_MASTER) },
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("dashboard_review_approvals_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                        ) {
                            Text("Approve", color = Color.White)
                        }
                    }
                }
            }
        }

        // ERP Health & Auto-Fix Banner
        if (diagnosticIssues.isNotEmpty()) {
            item {
                GvplCard(
                    backgroundColor = t.accentContainer,
                    borderColor = t.accentBorder,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ERP Health Monitor: ${diagnosticIssues.size} Issue${if (diagnosticIssues.size > 1) "s" else ""} Detected",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.accentPrimary
                            )
                            Text(
                                text = diagnosticIssues.firstOrNull()?.title ?: "Review & apply safe 1-click fixes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { viewModel.openAutoFixDialog() },
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("dashboard_autofix_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Text("Review & Fix")
                        }
                    }
                }
            }
        }

        // Workspace Banner & One-Tap Sample Seeder if empty (controlled in App Settings)
        if (showSampleLoaders && prcs.isEmpty() && items.isEmpty() && workspace?.seeded != true) {
            item {
                GvplCard(
                    backgroundColor = t.accentContainer,
                    borderColor = t.accentBorder,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Initialize GVPL Operational Dataset",
                                style = MaterialTheme.typography.titleMedium,
                                color = t.textPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Load authentic Ghanshyam Valves Pvt Ltd masters (HSN, ASTM grades, BOMs, PRCs, Outsource Challans, QC/NDT & Dispatch) to Cloud Firestore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = { viewModel.seedSampleData() },
                            enabled = !isSeeding,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("seed_sample_data_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            if (isSeeding) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Seeding...")
                            } else {
                                Text("Load Sample ERP")
                            }
                        }
                    }
                }
            }
        }

        // Plant Status, Quick Action Bar & Daily Digest Share
        item {
            GvplCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = company.companyName,
                            style = MaterialTheme.typography.titleMedium,
                            color = t.textPrimary
                        )
                        Text(
                            text = "GSTIN ${company.gstin} | FY ${company.financialYear} | ${session.member?.displayName ?: "Cloud User"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "CLOUD SYNCED", tone = BadgeTone.SUCCESS, icon = GvplIcons.Check)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPill(
                        label = "Smart Alerts",
                        value = "${smartAlerts.size} Active",
                        valueColor = if (smartAlerts.isNotEmpty()) t.dangerInk else t.successInk,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.navigateTo(ErpDestination.ALERTS_CENTER) }
                    )
                    MetricPill(
                        label = "Shift Present",
                        value = "$presentStaff Staff",
                        valueColor = t.accentPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.navigateTo(ErpDestination.OPERATIONS_LOG) }
                    )
                    MetricPill(
                        label = "Online Chat",
                        value = "$onlineUsers Online",
                        valueColor = if (onlineUsers > 0) t.successInk else t.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.navigateTo(ErpDestination.TEAM_CHAT) }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionChip("Auto-Fix (${diagnosticIssues.size})", GvplIcons.WrenchMaintenance, "qa_autofix") {
                        viewModel.openAutoFixDialog()
                    }
                    QuickActionChip("Team Chat", GvplIcons.TeamChat, "qa_team_chat") {
                        viewModel.navigateTo(ErpDestination.TEAM_CHAT)
                    }
                    QuickActionChip("Check Update", GvplIcons.DownloadCloud, "qa_check_update") {
                        onCheckUpdatesNow()
                    }
                    QuickActionChip("Share Digest", GvplIcons.ExportCsv, "qa_share_digest") {
                        val today = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
                        val digest = buildString {
                            appendLine("*${company.companyName} — Daily Plant Digest*")
                            appendLine("Date: $today | FY $selectedFy")
                            appendLine("--------------------------------")
                            appendLine("Total Orders / PRCs: ${kpis.totalOrders} (${prcs.count { it.status == "IN_PROGRESS" }} active)")
                            appendLine("Inventory Value: ${ErpFormatters.inrCompact(kpis.inventoryValue)} (${items.count { it.netShortage > 0 }} MRP shortages)")
                            appendLine("Plant OEE: ${ErpFormatters.pct(kpis.oeePct)} | QC Defect Rate: ${ErpFormatters.pct(kpis.defectRatePct)}")
                            appendLine("Delayed / Hold Dispatches: ${kpis.delayDispatchCount}")
                            appendLine("Pending Outsource Qty: ${ErpFormatters.qty(kpis.totalPendingOutsource)}")
                            appendLine("Shift Present: $presentStaff | Open Breakdowns: $openBreakdowns | Alerts: ${smartAlerts.size}")
                            appendLine("Generated via GVPL Nexus ERP v${BuildConfig.VERSION_NAME}")
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "GVPL Daily Plant Digest — $today")
                            putExtra(Intent.EXTRA_TEXT, digest)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share GVPL Plant Digest"))
                    }
                    QuickActionChip("New PRC", GvplIcons.Production, "qa_prc") {
                        viewModel.navigateTo(ErpDestination.PRODUCTION)
                    }
                    QuickActionChip("Scan QR", GvplIcons.QrScan, "qa_qr") {
                        onOpenQrScanner()
                    }
                    QuickActionChip("Valve Tools", GvplIcons.CalculatorTools, "qa_eng_tools") {
                        viewModel.navigateTo(ErpDestination.ENGINEERING_TOOLS)
                    }
                    QuickActionChip("GRN / Store", GvplIcons.Store, "qa_store") {
                        viewModel.navigateTo(ErpDestination.STORE)
                    }
                    QuickActionChip("Outsource VC", GvplIcons.Outsource, "qa_vc") {
                        viewModel.navigateTo(ErpDestination.OUTSOURCE)
                    }
                    QuickActionChip("QC / Hydro", GvplIcons.PressureGauge, "qa_qc") {
                        viewModel.navigateTo(ErpDestination.QUALITY_NDT)
                    }
                    QuickActionChip("Maintenance", GvplIcons.WrenchMaintenance, "qa_maintenance") {
                        viewModel.navigateTo(ErpDestination.MAINTENANCE)
                    }
                    QuickActionChip("Sales", GvplIcons.SalesOrder, "qa_sales") {
                        viewModel.navigateTo(ErpDestination.SALES)
                    }
                    QuickActionChip("NPD Desk", GvplIcons.NpdSpark, "qa_npd") {
                        viewModel.navigateTo(ErpDestination.NPD)
                    }
                    QuickActionChip("Reports (26)", GvplIcons.ReportChart, "qa_reports") {
                        viewModel.navigateTo(ErpDestination.REPORTS)
                    }
                    QuickActionChip("Dispatch", GvplIcons.PackingDispatch, "qa_dispatch") {
                        viewModel.navigateTo(ErpDestination.PACKING_DISPATCH)
                    }
                    QuickActionChip("AI Brief", GvplIcons.AiAssistant, "qa_ai") {
                        onOpenAiAssistant()
                    }
                }
            }
        }

        // 8 Core Executive KPIs (2x4 responsive rows)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Total Orders / PRCs",
                        value = ErpFormatters.count(kpis.totalOrders),
                        subtitle = "${prcs.count { it.status == "IN_PROGRESS" }} active on shop floor",
                        icon = GvplIcons.Production,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                    )
                    KpiTile(
                        title = "Order Avg. Value",
                        value = ErpFormatters.inrCompact(kpis.orderAvgValue),
                        subtitle = "FY ${company.financialYear} mean order",
                        icon = GvplIcons.Purchase,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Conversion Rate",
                        value = ErpFormatters.pct(kpis.conversionRatePct),
                        subtitle = "Active + Completed PRCs",
                        icon = GvplIcons.Check,
                        accentColor = t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Delay Dispatch / Hold",
                        value = ErpFormatters.count(kpis.delayDispatchCount),
                        subtitle = "Requires expediting",
                        icon = GvplIcons.AlertTriangle,
                        accentColor = if (kpis.delayDispatchCount > 0) t.dangerInk else t.successInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PACKING_DISPATCH) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Inventory / Stock Value",
                        value = ErpFormatters.inrCompact(kpis.inventoryValue),
                        subtitle = "${items.size} tracked SKUs & BOMs",
                        icon = GvplIcons.Store,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.STORE) }
                    )
                    KpiTile(
                        title = "Demand vs. Inventory",
                        value = ErpFormatters.pct(kpis.demandVsInventoryPct),
                        subtitle = "${items.count { it.netShortage > 0 }} items with MRP shortage",
                        icon = GvplIcons.ItemMaster,
                        accentColor = t.warningInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.ITEM_MASTER) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Plant OEE",
                        value = ErpFormatters.pct(kpis.oeePct),
                        subtitle = "Availability x Perf x Quality",
                        icon = GvplIcons.ValveProcess,
                        accentColor = t.successInk,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Defect / QC Rejection",
                        value = ErpFormatters.pct(kpis.defectRatePct),
                        subtitle = "Outsource pending: ${ErpFormatters.qty(kpis.totalPendingOutsource)}",
                        icon = GvplIcons.QualityNdt,
                        accentColor = if (kpis.defectRatePct > 3.0) t.dangerInk else t.successInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.QUALITY_NDT) }
                    )
                }
            }
        }

        // Executive MD Visual Analytics Charts (Revenue vs Cost, Rejections, Stage WIP, OEE & CAPA)
        item {
            MdAnalyticsChartsSection(viewModel = viewModel)
        }

        // Monthly Sales Analysis Chart (Apr - Mar)
        item {
            GvplCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sales & Order Value Analysis (Apr - Mar)",
                            style = MaterialTheme.typography.titleMedium,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Derived from live Firestore PRC & sales order book",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "FY ${company.financialYear}", tone = BadgeTone.INFO)
                }
                Spacer(Modifier.height(12.dp))
                SalesTrendLineChart(monthlyData = kpis.monthlyOrderValues)
            }
        }

        // Process Workload Analysis Table (Pending QC, Pending, Stock across Valve Stages)
        item {
            GvplCard(contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Process Analysis & Stage Workload",
                            style = MaterialTheme.typography.titleMedium,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Live Pending QC, Pending Qty, and Stage Stock across valve processes",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = { stageFilter = if (stageFilter == "ACTIVE") "ALL" else "ACTIVE" },
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("dashboard_stage_filter_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (stageFilter == "ACTIVE") "Show All 21" else "Active Only",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textPrimary
                        )
                    }
                }
                HorizontalDivider(color = t.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Process Stage",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        modifier = Modifier.weight(1.9f)
                    )
                    Text(
                        text = "Pend. QC",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        modifier = Modifier.weight(0.75f)
                    )
                    Text(
                        text = "Pending",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        modifier = Modifier.weight(0.75f)
                    )
                    Text(
                        text = "Stock",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        modifier = Modifier.weight(0.75f)
                    )
                }
                HorizontalDivider(color = t.border)
                visibleStages.forEachIndexed { idx, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (idx % 2 == 0) t.cardSurface else t.rowStripe)
                            .clickable { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1.9f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.forProcessStage(row.stageName),
                                contentDescription = null,
                                tint = t.accentPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = row.stageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = ErpFormatters.qty(row.pendingQc),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.pendingQc > 0) t.warningInk else t.textSecondary,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = ErpFormatters.qty(row.pendingQty),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.pendingQty > 0) t.accentPrimary else t.textSecondary,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = ErpFormatters.qty(row.stockQty),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.stockQty > 0) t.successInk else t.textSecondary,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                    if (idx < visibleStages.lastIndex) {
                        HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(6.dp),
        color = t.accentContainer,
        border = BorderStroke(1.dp, t.accentBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = t.accentPrimary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.accentPrimary
            )
        }
    }
}
