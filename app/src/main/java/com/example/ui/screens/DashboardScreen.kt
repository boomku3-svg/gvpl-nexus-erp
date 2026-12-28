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
import com.example.data.CloudSyncLevel
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.GvplSalesCatalog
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
    onCheckUpdatesNow: () -> Unit = {},
    onOpenApprovalsInbox: () -> Unit = {}
) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current
    val kpis by viewModel.dashboardKpis.collectAsStateWithLifecycle()
    val cloudSync by viewModel.cloudSyncBadge.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val workspace by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val smartAlerts by viewModel.smartAlerts.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val diagnosticIssues by viewModel.diagnosticIssues.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    var stageFilter by remember { mutableStateOf("ACTIVE") }

    val onlineUsersList by viewModel.onlineUsers.collectAsStateWithLifecycle()
    val onlineUsers = onlineUsersList.size
    val pendingApprovals = remember(members) { members.filter { !it.active || it.role == "pending" } }

    val syncBadgeTone = when (cloudSync.level) {
        CloudSyncLevel.LIVE -> BadgeTone.SUCCESS
        CloudSyncLevel.ERROR -> BadgeTone.DANGER
        CloudSyncLevel.CACHE, CloudSyncLevel.PARTIAL, CloudSyncLevel.PENDING, CloudSyncLevel.SYNCING -> BadgeTone.WARNING
    }
    val syncBadgeIcon = when (cloudSync.level) {
        CloudSyncLevel.LIVE -> GvplIcons.Check
        CloudSyncLevel.ERROR -> GvplIcons.AlertTriangle
        CloudSyncLevel.CACHE, CloudSyncLevel.PARTIAL, CloudSyncLevel.PENDING, CloudSyncLevel.SYNCING -> GvplIcons.ClockPending
    }

    val activeStageWorkloads = remember(kpis.stageWorkloads) {
        kpis.stageWorkloads.filter { it.pendingQc > 0 || it.pendingQty > 0 || it.stockQty > 0 }
    }
    val visibleStages = remember(kpis.stageWorkloads, activeStageWorkloads, stageFilter) {
        if (stageFilter == "ACTIVE") activeStageWorkloads else kpis.stageWorkloads
    }
    val topBottleneckStage = remember(kpis.stageWorkloads) {
        kpis.stageWorkloads
            .filter { (it.pendingQty + it.pendingQc) > 0.0 }
            .maxByOrNull { it.pendingQty + it.pendingQc }
    }
    val orderAgingSummary = remember(allSalesDocs, allDispatches) {
        val soDateMap = allSalesDocs
            .filter { it.docType == "SALES_ORDER" && it.docNo.isNotBlank() }
            .mapNotNull { so ->
                val dt = GvplSalesCatalog.parseAnyDate(so.docDate)
                if (dt != null) so.docNo.trim().lowercase(Locale.US) to dt.time else null
            }.toMap()
        val dispatchedDays = allDispatches
            .filter { !it.recordType.equals("PACKING", true) && it.soNo.isNotBlank() }
            .mapNotNull { dc ->
                val soMs = soDateMap[dc.soNo.trim().lowercase(Locale.US)]
                val dcDt = GvplSalesCatalog.parseAnyDate(dc.dispatchDate)
                if (soMs != null && dcDt != null) {
                    ((dcDt.time - soMs) / 86400000L).coerceAtLeast(0L).toDouble()
                } else null
            }
        if (dispatchedDays.isNotEmpty()) {
            Triple(dispatchedDays.average(), dispatchedDays.size, "Dispatched SOs")
        } else {
            val nowMs = System.currentTimeMillis()
            val openDays = allSalesDocs
                .filter { it.docType == "SALES_ORDER" && it.status !in listOf("COMPLETED", "CLOSED", "CANCELLED") }
                .mapNotNull { so ->
                    GvplSalesCatalog.parseAnyDate(so.docDate)?.let {
                        ((nowMs - it.time) / 86400000L).coerceAtLeast(0L).toDouble()
                    }
                }
            if (openDays.isNotEmpty()) {
                Triple(openDays.average(), openDays.size, "Open SO Aging")
            } else {
                Triple(null, 0, "No SO Dates")
            }
        }
    }
    val openApprovalQueue = remember(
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

    val demandDisplayValue = kpis.demandCoveragePct?.let { ErpFormatters.pct(it) } ?: "No Demand"
    val demandSubtitle = if (kpis.openDemandQty > 0.0) {
        "${kpis.mrpShortageCount} MRP shortages • ${ErpFormatters.qty(kpis.openDemandQty)} open qty"
    } else {
        "${kpis.mrpShortageCount} MRP shortages • No open SOs"
    }

    val qcDisplayValue = kpis.qcPassRatePct?.let { ErpFormatters.pct(it) } ?: "—"
    val qcSubtitle = if (kpis.qcDecidedCount > 0) {
        "${kpis.qcPassedCount}/${kpis.qcDecidedCount} passed • ${ErpFormatters.pct(kpis.defectRatePct)} defect"
    } else {
        "0 decided • ${kpis.qcPendingHoldCount} pending/hold"
    }

    val dispatchSubtitle = buildString {
        append("${kpis.pendingPackingCount} packed")
        if (kpis.todayDispatchCount > 0) append(" • ${kpis.todayDispatchCount} today")
        if (kpis.delayedOnlyDispatchCount > 0) append(" • ${kpis.delayedOnlyDispatchCount} delayed")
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
                                .heightIn(min = 48.dp)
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
                                .heightIn(min = 48.dp)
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

        // Plant Status, Truthful Cloud Sync, Today's Shift/Breakdowns & Quick Actions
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
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.triggerResumeServerSync(force = true) }
                            .testTag("dashboard_cloud_sync_badge"),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            StatusBadge(
                                label = cloudSync.label,
                                tone = syncBadgeTone,
                                icon = syncBadgeIcon
                            )
                        }
                    }
                }
                Text(
                    text = cloudSync.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (cloudSync.level == CloudSyncLevel.ERROR) t.dangerInk else t.textMeta
                )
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
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.navigateTo(ErpDestination.ALERTS_CENTER) }
                    )
                    MetricPill(
                        label = "Today's Shift",
                        value = "${kpis.todayShiftPresent} Present",
                        valueColor = t.accentPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.navigateTo(ErpDestination.OPERATIONS_LOG) }
                    )
                    MetricPill(
                        label = "Breakdowns",
                        value = "${kpis.openBreakdowns} Open",
                        valueColor = if (kpis.openBreakdowns > 0) t.dangerInk else t.successInk,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.navigateTo(ErpDestination.MAINTENANCE) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPill(
                        label = "Online Chat",
                        value = "$onlineUsers Online",
                        valueColor = if (onlineUsers > 0) t.successInk else t.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.navigateTo(ErpDestination.TEAM_CHAT) }
                    )
                    MetricPill(
                        label = "Approvals",
                        value = "${pendingApprovals.size} Pending",
                        valueColor = if (pendingApprovals.isNotEmpty()) t.warningInk else t.successInk,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.navigateTo(ErpDestination.USER_MASTER) }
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
                    QuickActionChip("Share Digest", GvplIcons.ExportCsv, "qa_share_digest") {
                        val today = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
                        val digest = buildString {
                            appendLine("*${company.companyName} — Daily Plant Digest*")
                            appendLine("Date: $today | FY $selectedFy")
                            appendLine("Sync: ${cloudSync.label}")
                            appendLine("--------------------------------")
                            appendLine("Open Sales Orders: ${kpis.openSalesOrderCount} (${ErpFormatters.inrCompact(kpis.openSalesOrderValue)} | ${ErpFormatters.qty(kpis.openDemandQty)} open qty)")
                            appendLine("Pending Quotations: ${kpis.pendingQuotationCount} | Open POs: ${kpis.openPoCount}")
                            appendLine("Active PRCs: ${kpis.activePrcs}/${kpis.totalOrders} (${kpis.onHoldPrcs} on hold)")
                            appendLine("Inventory Value: ${ErpFormatters.inrCompact(kpis.inventoryValue)} (${kpis.mrpShortageCount} live MRP shortages)")
                            appendLine("QC Pass Rate: $qcDisplayValue (${kpis.qcPassedCount}/${kpis.qcDecidedCount} decided) | Defect: ${ErpFormatters.pct(kpis.defectRatePct)}")
                            appendLine("Pending Dispatches: ${kpis.pendingChallanCount} open DCs | ${kpis.pendingPackingCount} packed | ${kpis.todayDispatchCount} today")
                            appendLine("Plant OEE: ${ErpFormatters.pct(kpis.oeePct)} | Outsource Pending: ${ErpFormatters.qty(kpis.totalPendingOutsource)}")
                            appendLine("Today's Shift Present: ${kpis.todayShiftPresent} | Open Breakdowns: ${kpis.openBreakdowns} | Alerts: ${smartAlerts.size}")
                            appendLine("Generated via GVPL Nexus ERP v${BuildConfig.VERSION_NAME}")
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "GVPL Daily Plant Digest — $today")
                            putExtra(Intent.EXTRA_TEXT, digest)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share GVPL Plant Digest"))
                    }
                    QuickActionChip("Team Chat", GvplIcons.TeamChat, "qa_team_chat") {
                        viewModel.navigateTo(ErpDestination.TEAM_CHAT)
                    }
                    QuickActionChip("Check Update", GvplIcons.DownloadCloud, "qa_check_update") {
                        onCheckUpdatesNow()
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

        // 10 Parity Executive Operational KPIs (all clickable)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Open Sales Orders",
                        value = ErpFormatters.count(kpis.openSalesOrderCount),
                        subtitle = "${ErpFormatters.inrCompact(kpis.openSalesOrderValue)} • ${ErpFormatters.qty(kpis.openDemandQty)} qty",
                        icon = GvplIcons.SalesOrder,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.SALES) }
                    )
                    KpiTile(
                        title = "Pending Quotations",
                        value = ErpFormatters.count(kpis.pendingQuotationCount),
                        subtitle = "${kpis.pendingEnquiryCount} pending enquiries",
                        icon = GvplIcons.ReportChart,
                        accentColor = if (kpis.pendingQuotationCount > 0) t.warningInk else t.successInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.SALES) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Active Production PRCs",
                        value = ErpFormatters.count(kpis.activePrcs),
                        subtitle = "${kpis.totalOrders} total • ${kpis.onHoldPrcs} on hold",
                        icon = GvplIcons.Production,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                    )
                    KpiTile(
                        title = "Open Purchase Orders",
                        value = ErpFormatters.count(kpis.openPoCount),
                        subtitle = "Pending & approved POs only",
                        icon = GvplIcons.Purchase,
                        accentColor = if (kpis.openPoCount > 0) t.warningInk else t.successInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PURCHASE) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Inventory Value",
                        value = ErpFormatters.inrCompact(kpis.inventoryValue),
                        subtitle = "${items.size} SKUs • ${kpis.lowStockCount} below min",
                        icon = GvplIcons.Store,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.STORE) }
                    )
                    KpiTile(
                        title = "FG Coverage & MRP",
                        value = demandDisplayValue,
                        subtitle = demandSubtitle,
                        icon = GvplIcons.ItemMaster,
                        accentColor = if (kpis.mrpShortageCount > 0) t.dangerInk else t.successInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.ITEM_MASTER) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "QC Pass Rate",
                        value = qcDisplayValue,
                        subtitle = qcSubtitle,
                        icon = GvplIcons.QualityNdt,
                        accentColor = when {
                            kpis.qcPassRatePct == null -> t.textSecondary
                            kpis.qcPassRatePct!! >= 95.0 -> t.successInk
                            kpis.qcPassRatePct!! >= 85.0 -> t.warningInk
                            else -> t.dangerInk
                        },
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.QUALITY_NDT) }
                    )
                    KpiTile(
                        title = "Pending Dispatches",
                        value = ErpFormatters.count(kpis.pendingChallanCount),
                        subtitle = dispatchSubtitle,
                        icon = GvplIcons.PackingDispatch,
                        accentColor = if (kpis.delayedOnlyDispatchCount > 0) t.dangerInk else t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PACKING_DISPATCH) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Plant OEE",
                        value = ErpFormatters.pct(kpis.oeePct),
                        subtitle = "Outsource pending: ${ErpFormatters.qty(kpis.totalPendingOutsource)}",
                        icon = GvplIcons.ValveProcess,
                        accentColor = if (kpis.oeePct >= 75.0) t.successInk else t.warningInk,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.OUTSOURCE) }
                    )
                    KpiTile(
                        title = "PRC Avg. Value",
                        value = ErpFormatters.inrCompact(kpis.orderAvgValue),
                        subtitle = "Conv. ${ErpFormatters.pct(kpis.conversionRatePct)} • ${kpis.completedPrcs} done",
                        icon = GvplIcons.Production,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Top WIP Bottleneck",
                        value = topBottleneckStage?.stageName ?: "Clear",
                        subtitle = if (topBottleneckStage != null) {
                            "${ErpFormatters.qty(topBottleneckStage.pendingQty)} pend • ${ErpFormatters.qty(topBottleneckStage.pendingQc)} QC"
                        } else {
                            "Zero WIP/QC stage backlog"
                        },
                        icon = GvplIcons.ValveProcess,
                        accentColor = if (topBottleneckStage != null) t.warningInk else t.successInk,
                        modifier = Modifier.weight(1f).testTag("kpi_wip_bottleneck"),
                        onClick = { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                    )
                    KpiTile(
                        title = "Order-to-Dispatch",
                        value = orderAgingSummary.first?.let { String.format(Locale.US, "%.1f d", it) } ?: "—",
                        subtitle = "${orderAgingSummary.third} (${orderAgingSummary.second})",
                        icon = GvplIcons.ClockPending,
                        accentColor = t.accentPrimary,
                        modifier = Modifier.weight(1f).testTag("kpi_order_aging"),
                        onClick = { viewModel.navigateTo(ErpDestination.PACKING_DISPATCH) }
                    )
                }
                KpiTile(
                    title = "Open Approval Queue",
                    value = ErpFormatters.count(openApprovalQueue.size + pendingApprovals.size),
                    subtitle = "${openApprovalQueue.size} maker-checker docs • ${pendingApprovals.size} staff requests",
                    icon = GvplIcons.AlertTriangle,
                    accentColor = if ((openApprovalQueue.size + pendingApprovals.size) > 0) t.warningInk else t.successInk,
                    modifier = Modifier.fillMaxWidth().testTag("kpi_approval_queue"),
                    onClick = { onOpenApprovalsInbox() }
                )
            }
        }

        // Executive MD Visual Analytics Charts (Revenue vs Cost, Rejections, Stage WIP, OEE & CAPA)
        item {
            MdAnalyticsChartsSection(viewModel = viewModel)
        }

        // Real Dated Monthly Sales Orders & Invoices Chart (Apr - Mar)
        item {
            GvplCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sales Orders & Invoices Trend (Apr - Mar)",
                            style = MaterialTheme.typography.titleMedium,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Actual dated Sales Orders and Tax/Export Invoices for FY $selectedFy",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "FY $selectedFy", tone = BadgeTone.INFO)
                }
                Spacer(Modifier.height(12.dp))
                SalesTrendLineChart(
                    monthlyData = kpis.monthlyOrderValues,
                    invoiceMonthlyData = kpis.monthlyInvoiceValues
                )
            }
        }

        // Process Workload Analysis Table (Active PRCs, packed/dispatched deducted)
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
                            text = "Open active PRCs & pending outsource (packed/dispatched deducted)",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = { stageFilter = if (stageFilter == "ACTIVE") "ALL" else "ACTIVE" },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("dashboard_stage_filter_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (stageFilter == "ACTIVE") "Show All ${kpis.stageWorkloads.size}" else "Active Only",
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
                if (visibleStages.isEmpty()) {
                    Text(
                        text = "No active stage backlog right now. Tap \"Show All ${kpis.stageWorkloads.size}\" to inspect every stage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textMeta,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    visibleStages.forEachIndexed { idx, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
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

        // Smart Alerts, Online Team & Recent Audit Trail (parity with PC)
        item {
            GvplCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Smart Alerts (${smartAlerts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    OutlinedButton(
                        onClick = { viewModel.navigateTo(ErpDestination.ALERTS_CENTER) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text("View All", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (smartAlerts.isEmpty()) {
                    Text(
                        text = "No active operational alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textMeta
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        smartAlerts.take(4).forEach { alert ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .background(t.headerSurface, RoundedCornerShape(6.dp))
                                    .clickable { viewModel.navigateTo(alert.targetDestination) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = alert.title,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = alert.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusBadge(
                                    label = alert.severity.name,
                                    tone = if (alert.severity.name == "CRITICAL") BadgeTone.DANGER else BadgeTone.WARNING
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            GvplCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Audit Trail",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    OutlinedButton(
                        onClick = { viewModel.navigateTo(ErpDestination.OPERATIONS_LOG) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text("Open Logs", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (auditLogs.isEmpty()) {
                    Text(
                        text = "Actions taken on Android or Desktop appear here live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textMeta
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        auditLogs.take(5).forEach { log ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(t.headerSurface, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${log.module} — ${log.docRef}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(label = log.action, tone = BadgeTone.INFO)
                                }
                                Text(
                                    text = log.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${log.actorName} • ${log.logTime}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textMeta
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
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(6.dp),
        color = t.accentContainer,
        border = BorderStroke(1.dp, t.accentBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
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
