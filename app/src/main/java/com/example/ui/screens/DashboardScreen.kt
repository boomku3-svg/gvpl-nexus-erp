package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ErpDestination
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormatters
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.SalesTrendLineChart
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplBlueBorder
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.SubtleRowStripe
import com.example.ui.theme.TableHeaderSurface
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel

@Composable
fun DashboardScreen(
    viewModel: ErpViewModel,
    onOpenAiAssistant: () -> Unit,
    onOpenQrScanner: () -> Unit
) {
    val kpis by viewModel.dashboardKpis.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val workspace by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    var stageFilter by remember { mutableStateOf("ACTIVE") }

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
            .background(SlatePaperBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Workspace Banner & One-Tap Sample Seeder if empty
        if (prcs.isEmpty() && items.isEmpty() && workspace?.seeded != true) {
            item {
                GvplCard(
                    backgroundColor = GvplBlueContainer,
                    borderColor = GvplBlueBorder,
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
                                color = DeepCharcoalInk
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Load authentic Ghanshyam Valves Pvt Ltd masters (HSN, ASTM grades, BOMs, PRCs, Outsource Challans, QC/NDT & Dispatch) to Cloud Firestore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlateInk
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
                            colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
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

        // Plant Status & Quick Action Bar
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
                            color = DeepCharcoalInk
                        )
                        Text(
                            text = "GSTIN ${company.gstin} | FY ${company.financialYear} | ${session.member?.displayName ?: "Cloud User"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlateInk
                        )
                    }
                    StatusBadge(label = "CLOUD SYNCED", tone = BadgeTone.SUCCESS, icon = GvplIcons.Check)
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionChip("New PRC", GvplIcons.Production, "qa_prc") {
                        viewModel.navigateTo(ErpDestination.PRODUCTION)
                    }
                    QuickActionChip("Scan QR", GvplIcons.QrScan, "qa_qr") {
                        onOpenQrScanner()
                    }
                    QuickActionChip("GRN / Store", GvplIcons.Store, "qa_store") {
                        viewModel.navigateTo(ErpDestination.STORE)
                    }
                    QuickActionChip("Outsource VC", GvplIcons.Outsource, "qa_vc") {
                        viewModel.navigateTo(ErpDestination.OUTSOURCE)
                    }
                    QuickActionChip("QC / Hydro Test", GvplIcons.PressureGauge, "qa_qc") {
                        viewModel.navigateTo(ErpDestination.QUALITY_NDT)
                    }
                    QuickActionChip("Packing & Dispatch", GvplIcons.PackingDispatch, "qa_dispatch") {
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
                        accentColor = GvplRoyalBlue,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.PRODUCTION) }
                    )
                    KpiTile(
                        title = "Order Avg. Value",
                        value = ErpFormatters.inrCompact(kpis.orderAvgValue),
                        subtitle = "FY ${company.financialYear} mean order",
                        icon = GvplIcons.Purchase,
                        accentColor = GvplRoyalBlue,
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
                        accentColor = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Delay Dispatch / Hold",
                        value = ErpFormatters.count(kpis.delayDispatchCount),
                        subtitle = "Requires expediting",
                        icon = GvplIcons.AlertTriangle,
                        accentColor = if (kpis.delayDispatchCount > 0) MutedCrimson else ForestGreen,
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
                        accentColor = GvplRoyalBlue,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.STORE) }
                    )
                    KpiTile(
                        title = "Demand vs. Inventory",
                        value = ErpFormatters.pct(kpis.demandVsInventoryPct),
                        subtitle = "${items.count { it.netShortage > 0 }} items with MRP shortage",
                        icon = GvplIcons.ItemMaster,
                        accentColor = WarmAmber,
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
                        accentColor = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Defect / QC Rejection",
                        value = ErpFormatters.pct(kpis.defectRatePct),
                        subtitle = "Outsource pending: ${ErpFormatters.qty(kpis.totalPendingOutsource)}",
                        icon = GvplIcons.QualityNdt,
                        accentColor = if (kpis.defectRatePct > 3.0) MutedCrimson else ForestGreen,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(ErpDestination.QUALITY_NDT) }
                    )
                }
            }
        }

        // Monthly Sales Analysis Chart (Apr - Mar)
        item {
            GvplCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Sales & Order Value Analysis (Apr - Mar)",
                            style = MaterialTheme.typography.titleMedium,
                            color = DeepCharcoalInk
                        )
                        Text(
                            text = "Derived from live Firestore PRC & sales order book",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlateInk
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
                            color = DeepCharcoalInk
                        )
                        Text(
                            text = "Live Pending QC, Pending Qty, and Stage Stock across valve processes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlateInk
                        )
                    }
                    OutlinedButton(
                        onClick = { stageFilter = if (stageFilter == "ACTIVE") "ALL" else "ACTIVE" },
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("dashboard_stage_filter_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, StructuralBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (stageFilter == "ACTIVE") "Show All 21" else "Active Only",
                            style = MaterialTheme.typography.labelSmall,
                            color = DeepCharcoalInk
                        )
                    }
                }
                HorizontalDivider(color = StructuralBorder)
                // Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TableHeaderSurface)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Process Stage",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DeepCharcoalInk,
                        modifier = Modifier.weight(1.9f)
                    )
                    Text(
                        text = "Pend. QC",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DeepCharcoalInk,
                        modifier = Modifier.weight(0.75f)
                    )
                    Text(
                        text = "Pending",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DeepCharcoalInk,
                        modifier = Modifier.weight(0.75f)
                    )
                    Text(
                        text = "Stock",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DeepCharcoalInk,
                        modifier = Modifier.weight(0.75f)
                    )
                }
                HorizontalDivider(color = StructuralBorder)
                visibleStages.forEachIndexed { idx, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (idx % 2 == 0) CrispCardSurface else SubtleRowStripe)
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
                                tint = GvplRoyalBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = row.stageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = DeepCharcoalInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = ErpFormatters.qty(row.pendingQc),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.pendingQc > 0) WarmAmber else MutedSlateInk,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = ErpFormatters.qty(row.pendingQty),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.pendingQty > 0) GvplRoyalBlue else MutedSlateInk,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = ErpFormatters.qty(row.stockQty),
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (row.stockQty > 0) ForestGreen else MutedSlateInk,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                    if (idx < visibleStages.lastIndex) {
                        HorizontalDivider(color = StructuralBorder.copy(alpha = 0.6f))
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
    Surface(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(6.dp),
        color = GvplBlueContainer,
        border = BorderStroke(1.dp, GvplBlueBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GvplRoyalBlue,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = GvplRoyalBlue
            )
        }
    }
}
