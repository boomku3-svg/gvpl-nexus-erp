package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CompanyInfo
import com.example.data.IbrEngine
import com.example.data.IbrLogRecord
import com.example.data.IbrMoveRecord
import com.example.data.IbrMtcRecord
import com.example.data.IbrOrderRecord
import com.example.data.IbrRemarkItem
import com.example.data.IbrSubTab
import com.example.data.UnifiedIbrOrderRow
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.DriveAttachmentCardViewer
import com.example.ui.components.DriveAttachmentPickerField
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
import com.example.ui.components.MetricPill
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SearchableOption
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IbrSuiteScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val mtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val logs by viewModel.ibrLogs.collectAsStateWithLifecycle()
    val moves by viewModel.ibrMoves.collectAsStateWithLifecycle()
    val manualOrders by viewModel.ibrOrders.collectAsStateWithLifecycle()
    val salesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val pendingIbrPrefill by viewModel.pendingIbrPrefill.collectAsStateWithLifecycle()

    val canWrite = remember(session) { viewModel.canCurrentUserAccessIbrWrite() }
    val canModify = remember(session) { viewModel.canCurrentUserAccessIbrModify() }
    val canDelete = remember(session) {
        session.isAdmin ||
            viewModel.canCurrentUserDelete("Quality & NDT") ||
            viewModel.canCurrentUserDelete("Store") ||
            viewModel.canCurrentUserDelete("Production") ||
            viewModel.canCurrentUserDelete("Packing & Dispatch")
    }
    val isAdminOrMgr = remember(session) { viewModel.isIbrAdminOrManager() }
    val actorName = session.member?.displayName?.ifBlank { "GVPL User" } ?: "GVPL Admin"

    var activeTab by remember { mutableStateOf(IbrSubTab.DASHBOARD) }
    var searchQuery by remember { mutableStateOf("") }
    var lowStockThresholdStr by remember { mutableStateOf("5") }
    val lowStockThreshold = lowStockThresholdStr.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 5.0

    // Stock filters & bulk selection
    var stockFilter by remember { mutableStateOf("ALL") } // ALL | IN_STOCK | LOW_STOCK | RESERVED | AT_OFFICE | DISPATCHED
    var stockSort by remember { mutableStateOf("NO") } // NO | AVAIL | MAT | LOC
    var bulkMode by remember { mutableStateOf(false) }
    var selectedMtcIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Order & Log filters
    var orderFilter by remember { mutableStateOf("ALL") } // ALL | OPEN | FULFILLED | LIVE_ERP_SO | MANUAL_IBR
    var logStatusFilter by remember { mutableStateOf("ALL") }

    // Intake / Edit form state
    var editingMtc by remember { mutableStateOf<IbrMtcRecord?>(null) }
    var formNo by remember { mutableStateOf("") }
    var formCertDate by remember { mutableStateOf(IbrEngine.todayIso()) }
    var formHeatNo by remember { mutableStateOf("") }
    var formMaterial by remember { mutableStateOf("ASTM A105") }
    var formInvoiceNo by remember { mutableStateOf("") }
    var formQty by remember { mutableStateOf("") }
    var formDesc by remember { mutableStateOf("") }
    var formClientLock by remember { mutableStateOf("") }
    var formPinned by remember { mutableStateOf(false) }
    var formRemark by remember { mutableStateOf("") }
    var formDocs by remember { mutableStateOf<List<String>>(emptyList()) }
    var draftDocSlot by remember { mutableStateOf("") }
    var adminOverrideUnlocked by remember { mutableStateOf(false) }
    var pendingUnlockMtc by remember { mutableStateOf<IbrMtcRecord?>(null) }

    // Modal Dialog States
    var showPendingQueueModal by remember { mutableStateOf(false) }
    var releaseTargetMtc by remember { mutableStateOf<IbrMtcRecord?>(null) }
    var releasePrefillClient by remember { mutableStateOf("") }
    var releasePrefillOrder by remember { mutableStateOf("") }
    var releasePrefillSr by remember { mutableStateOf("") }
    var releasePrefillQty by remember { mutableStateOf("") }
    var releasePrefillSource by remember { mutableStateOf("QUALITY_IBR") }
    var releasePrefillPrc by remember { mutableStateOf("") }
    var releasePrefillManualOrderId by remember { mutableStateOf<String?>(null) }

    var dispatchTargetMtc by remember { mutableStateOf<IbrMtcRecord?>(null) }
    var showDispatchPickerDialog by remember { mutableStateOf(false) }
    var showAddOrderDialog by remember { mutableStateOf(false) }
    var verifyQcTargetLog by remember { mutableStateOf<IbrLogRecord?>(null) }
    var selectedTraceMtcId by remember { mutableStateOf("") }
    var traceRemarkDraft by remember { mutableStateOf("") }

    val customerOptions = remember(parties) {
        parties.filter { it.partyType in listOf("CUSTOMER", "BOTH", "LEAD") }
            .sortedBy { it.companyName.lowercase(Locale.US) }
            .map { SearchableOption(value = it.companyName, label = it.companyName, sublabel = it.city, badge = it.partyType) }
    }
    val fgItemOptions = remember(items) {
        items.filter { it.itemType == "FINISH_GOODS" || it.itemType == "PRODUCT_GROUP" }
            .sortedBy { it.itemName.lowercase(Locale.US) }
            .map {
                SearchableOption(
                    value = it.itemName,
                    label = it.itemName,
                    sublabel = listOf(it.itemCode, it.category, it.materialGrade).filter { s -> s.isNotBlank() }.joinToString(" • "),
                    badge = if (it.itemType == "PRODUCT_GROUP") "GROUP" else "${IbrEngine.fmtQty(it.stockQty)} ${it.uom}"
                )
            }
    }

    val loadMtcIntoIntake: (IbrMtcRecord?, Boolean) -> Unit = { mtc, isDuplicate ->
        if (mtc == null) {
            editingMtc = null
            formNo = ""
            formCertDate = IbrEngine.todayIso()
            formHeatNo = ""
            formMaterial = "ASTM A105"
            formInvoiceNo = ""
            formQty = ""
            formDesc = ""
            formClientLock = ""
            formPinned = false
            formRemark = ""
            formDocs = emptyList()
            draftDocSlot = ""
        } else {
            editingMtc = if (isDuplicate) null else mtc
            formNo = if (isDuplicate) "${mtc.no}-COPY" else mtc.no
            formCertDate = if (isDuplicate) IbrEngine.todayIso() else mtc.certDate
            formHeatNo = mtc.heatNo
            formMaterial = mtc.material
            formInvoiceNo = mtc.invoiceNo
            formQty = IbrEngine.fmtQty(mtc.qty)
            formDesc = mtc.description
            formClientLock = mtc.clientLock
            formPinned = mtc.pinned
            formRemark = ""
            formDocs = if (isDuplicate) emptyList() else IbrEngine.parseDocs(mtc.docsJson)
            draftDocSlot = ""
        }
        activeTab = IbrSubTab.INTAKE
    }

    // Consume external cross-module navigation prefill
    LaunchedEffect(pendingIbrPrefill) {
        val draft = pendingIbrPrefill ?: return@LaunchedEffect
        viewModel.consumePendingIbrPrefill()
        activeTab = draft.subTab
        searchQuery = ""
        when (draft.subTab) {
            IbrSubTab.INTAKE -> {
                editingMtc = null
                formNo = draft.mtcNo
                formCertDate = IbrEngine.todayIso()
                formHeatNo = draft.heatNo
                formMaterial = draft.material.ifBlank { "ASTM A105" }
                formInvoiceNo = draft.invoiceNo
                formQty = draft.qty
                formDesc = draft.description
                formClientLock = draft.clientName
                formPinned = false
                formRemark = if (draft.sourceModule.isNotBlank()) "Logged from ${draft.sourceModule}" else ""
                formDocs = emptyList()
                draftDocSlot = ""
            }
            IbrSubTab.STOCK -> {
                val matchedMtc = if (draft.description.isNotBlank()) {
                    IbrEngine.matchForOrderLine(draft.description, draft.clientName, draft.qty.toDoubleOrNull() ?: 1.0, mtcs).candidates.firstOrNull()?.mtc
                } else null
                if (matchedMtc != null) {
                    releaseTargetMtc = matchedMtc
                    releasePrefillClient = draft.clientName
                    releasePrefillOrder = draft.orderNo
                    releasePrefillSr = draft.srNo
                    releasePrefillQty = draft.qty
                    releasePrefillSource = draft.sourceModule.ifBlank { "QUALITY_IBR" }
                    releasePrefillPrc = draft.prcNo
                    releasePrefillManualOrderId = null
                } else if (draft.description.isNotBlank()) {
                    val spec = IbrEngine.parseOrderSpec(draft.description)
                    if (spec.calculatedForgingMm > 0) searchQuery = "${spec.calculatedForgingMm}mm"
                }
            }
            IbrSubTab.ORDERS -> {
                if (draft.orderNo.isNotBlank()) searchQuery = draft.orderNo
                else if (draft.clientName.isNotBlank()) searchQuery = draft.clientName
            }
            IbrSubTab.DISPATCH -> {
                if (draft.clientName.isNotBlank()) {
                    val pendingLog = logs.firstOrNull {
                        it.clientName.equals(draft.clientName, true) && it.status == "MTC SEND PENDING"
                    }
                    val officeMtc = pendingLog?.let { pl -> mtcs.firstOrNull { it.id == pl.mtcId && it.custodyLocation.equals("OFFICE", true) } }
                    if (officeMtc != null) {
                        dispatchTargetMtc = officeMtc
                        releasePrefillClient = draft.clientName
                        releasePrefillOrder = draft.orderNo
                    } else {
                        searchQuery = draft.clientName
                    }
                }
            }
            else -> Unit
        }
    }

    // Back button inside secondary IBR sub-tabs returns to IBR Dashboard
    BackHandler(enabled = activeTab != IbrSubTab.DASHBOARD) {
        activeTab = IbrSubTab.DASHBOARD
        searchQuery = ""
    }

    val analytics = remember(mtcs, logs, moves, lowStockThreshold) {
        IbrEngine.computeDashboardAnalytics(mtcs, logs, moves, lowStockThreshold)
    }

    val unifiedOrders = remember(manualOrders, salesDocs, logs, items) {
        IbrEngine.buildUnifiedOrders(manualOrders, salesDocs, logs, items)
    }

    val resolvedTraceMtc = remember(mtcs, selectedTraceMtcId) {
        mtcs.firstOrNull { it.id == selectedTraceMtcId } ?: mtcs.firstOrNull()
    }

    Column(modifier = Modifier.fillMaxSize().background(t.pageBackground)) {
        // 7-Tab Sub-Navigation Strip inside Quality -> IBR
        Surface(color = t.headerSurface, border = BorderStroke(1.dp, t.border), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                FilterChipStrip(
                    options = IbrSubTab.entries.map { tab ->
                        val label = when (tab) {
                            IbrSubTab.STOCK -> "${tab.shortLabel} (${mtcs.size})"
                            IbrSubTab.ORDERS -> "${tab.shortLabel} (${unifiedOrders.count { it.status == "Open" }})"
                            IbrSubTab.DISPATCH -> "${tab.shortLabel} (${analytics.activeDispatches.size})"
                            IbrSubTab.LOGS -> "${tab.shortLabel} (${logs.size})"
                            else -> tab.shortLabel
                        }
                        tab.key to label
                    },
                    selectedKey = activeTab.key,
                    onSelect = { key ->
                        IbrSubTab.entries.firstOrNull { it.key == key }?.let { activeTab = it }
                        searchQuery = ""
                    },
                    testTagPrefix = "ibr_subtab"
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                // ---------------- 1. IBR DASHBOARD ----------------
                IbrSubTab.DASHBOARD -> {
                    item {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("IBR Forging & MTC Control Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    Text("Live vault custody, 30-day burn velocity, pending MTC queue & stock alerts", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                if (canWrite) {
                                    Button(
                                        onClick = { loadMtcIntoIntake(null, false) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("ibr_dash_new_mtc_btn")
                                    ) {
                                        Icon(GvplIcons.Plus, contentDescription = "Log New MTC", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("New MTC")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiTile(
                                title = "In-Stock Balance",
                                value = "${IbrEngine.fmtQty(analytics.inStockBalance)} Sets",
                                subtitle = "${analytics.totalVaultCount} MTC certs in vault",
                                icon = GvplIcons.ItemMaster,
                                accentColor = t.accentPrimary,
                                modifier = Modifier.weight(1f).testTag("ibr_kpi_instock"),
                                onClick = { activeTab = IbrSubTab.STOCK }
                            )
                            KpiTile(
                                title = "Total Consumed",
                                value = "${IbrEngine.fmtQty(analytics.totalConsumption)} Sets",
                                subtitle = "${logs.size} release logs",
                                icon = GvplIcons.Production,
                                accentColor = t.successInk,
                                modifier = Modifier.weight(1f).testTag("ibr_kpi_consumed"),
                                onClick = { activeTab = IbrSubTab.LOGS }
                            )
                        }
                    }

                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiTile(
                                title = "MTC Pending Send",
                                value = "${analytics.mtcPendingSendCount}",
                                subtitle = "Tap to inspect queue",
                                icon = GvplIcons.SendArrow,
                                accentColor = if (analytics.mtcPendingSendCount > 0) t.warningInk else t.successInk,
                                modifier = Modifier.weight(1f).testTag("ibr_kpi_pending_send"),
                                onClick = { showPendingQueueModal = true }
                            )
                            KpiTile(
                                title = "Est. Restock Days",
                                value = analytics.estRestockDays?.let { "${it}d" } ?: "—",
                                subtitle = "Velocity: ${analytics.stockVelocity}",
                                icon = GvplIcons.ClockPending,
                                accentColor = if (analytics.stockVelocity == "High") t.dangerInk else t.accentPrimary,
                                modifier = Modifier.weight(1f).testTag("ibr_kpi_restock_days")
                            )
                        }
                    }

                    // Burn Rate & Threshold Analytics Card
                    item {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("30-Day Burn Rate & Projections", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                StatusBadge(
                                    label = "${analytics.stockVelocity} Velocity",
                                    tone = if (analytics.stockVelocity == "High") BadgeTone.DANGER else BadgeTone.INFO
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricPill("Daily Burn", "${String.format(Locale.US, "%.2f", analytics.dailyBurnRate)}/d", t.accentPrimary, Modifier.weight(1f))
                                MetricPill("7-Day Proj.", "${String.format(Locale.US, "%.1f", analytics.weeklyProjection)} sets", t.textPrimary, Modifier.weight(1f))
                                MetricPill("Oldest Cert", "${analytics.oldestRecordDays}d", t.textSecondary, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Low Stock Alert Threshold (Sets):", style = MaterialTheme.typography.bodySmall, color = t.textSecondary, modifier = Modifier.weight(1f))
                                ErpTextField(
                                    value = lowStockThresholdStr,
                                    onValueChange = { lowStockThresholdStr = it },
                                    label = "Threshold",
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.width(120.dp).testTag("ibr_threshold_input")
                                )
                            }
                            if (analytics.inspectionPendingCount > 0) {
                                Spacer(Modifier.height(6.dp))
                                StatusBadge(
                                    label = "${analytics.inspectionPendingCount} Ghanshyam Valves QC Inspection Pending",
                                    tone = BadgeTone.WARNING
                                )
                            }
                        }
                    }

                    // Critical Low Stock Alert List
                    if (analytics.criticalLowStockMtcs.isNotEmpty()) {
                        item {
                            GvplCard(
                                contentPadding = PaddingValues(12.dp),
                                borderColor = t.dangerBorder
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(GvplIcons.AlertTriangle, contentDescription = "Low Stock Warning", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                                    Text("Low Stock Alerts (< ${IbrEngine.fmtQty(lowStockThreshold)} Sets)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.dangerInk)
                                }
                                Spacer(Modifier.height(8.dp))
                                analytics.criticalLowStockMtcs.take(6).forEach { m ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${m.no} • ${m.material}", style = MonoCodeStyle, color = t.textPrimary)
                                            Text(m.description, style = MaterialTheme.typography.bodySmall, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        StatusBadge("${IbrEngine.fmtQty(IbrEngine.availableQty(m))} left", BadgeTone.DANGER)
                                    }
                                }
                            }
                        }
                    }

                    // Material Stock Breakdown Bars
                    if (analytics.materialBreakdown.isNotEmpty()) {
                        item {
                            val maxMat = analytics.materialBreakdown.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Text("Material Stock Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                Spacer(Modifier.height(8.dp))
                                analytics.materialBreakdown.forEach { (mat, qty) ->
                                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(mat, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                            Text("${IbrEngine.fmtQty(qty)} sets", style = MonoCodeStyle, color = t.accentPrimary)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { (qty / maxMat).toFloat().coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                            color = t.accentPrimary,
                                            trackColor = t.headerSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Top 5 Clients
                    if (analytics.topClients.isNotEmpty()) {
                        item {
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Text("Top 5 Consumption Clients", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                analytics.topClients.forEachIndexed { idx, (client, qty) ->
                                    KeyValueLine("${idx + 1}. $client", "${IbrEngine.fmtQty(qty)} Sets", isMono = true)
                                }
                            }
                        }
                    }

                    // Pinned MTCs
                    if (analytics.pinnedMtcs.isNotEmpty()) {
                        item {
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Text("Pinned MTC Certificates (${analytics.pinnedMtcs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                analytics.pinnedMtcs.forEach { m ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedTraceMtcId = m.id
                                                activeTab = IbrSubTab.TRACE
                                            }
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${m.no} (${m.material})", style = MonoCodeStyle, color = t.accentPrimary)
                                            Text(m.description, style = MaterialTheme.typography.bodySmall, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        StatusBadge("Bal: ${IbrEngine.fmtQty(IbrEngine.availableQty(m))}", BadgeTone.INFO)
                                    }
                                    HorizontalDivider(color = t.border.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }

                    // Active Custody Dispatches
                    if (analytics.activeDispatches.isNotEmpty()) {
                        item {
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Active External MTC Custody (${analytics.activeDispatches.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    OutlinedButton(onClick = { activeTab = IbrSubTab.DISPATCH }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Manage")
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                analytics.activeDispatches.take(5).forEach { mv ->
                                    KeyValueLine("${mv.mtcNo} -> ${mv.clientName}", "Out since ${mv.dispatchDate}")
                                }
                            }
                        }
                    }
                }

                // ---------------- 2. FORGE / MTC INTAKE ----------------
                IbrSubTab.INTAKE -> {
                    item {
                        val isEditing = editingMtc != null
                        val editGuard = remember(editingMtc, logs, isAdminOrMgr) {
                            editingMtc?.let { IbrEngine.canEditMtc(it, logs, isAdminOrMgr) }
                        }
                        val editLocked = editGuard != null && !editGuard.allowed && !(adminOverrideUnlocked && session.isAdmin)

                        GvplCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isEditing) "Edit IBR MTC: ${editingMtc?.no}" else "Forge / MTC Certificate Intake",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = "New certificates default to OFFICE physical custody. Upload PDFs via 5 TB Google Drive or attach scan photos.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                                if (isEditing) {
                                    OutlinedButton(
                                        onClick = {
                                            adminOverrideUnlocked = false
                                            loadMtcIntoIntake(null, false)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("New Entry") }
                                }
                            }

                            if (editLocked) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = t.dangerBg,
                                    border = BorderStroke(1.dp, t.dangerBorder),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = editGuard?.reason ?: "Locked for editing.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.dangerInk,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (session.isAdmin && editingMtc != null) {
                                            Spacer(Modifier.width(8.dp))
                                            OutlinedButton(
                                                onClick = { pendingUnlockMtc = editingMtc },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                border = BorderStroke(1.dp, t.dangerInk)
                                            ) {
                                                Text("Unlock", color = t.dangerInk)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            ErpTextField(
                                value = formNo,
                                onValueChange = { formNo = it },
                                label = "MTC Serial Identifier *",
                                placeholder = "e.g. GVPL/IBR/25/104",
                                enabled = !editLocked,
                                modifier = Modifier.testTag("ibr_intake_no")
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErpTextField(
                                    value = formCertDate,
                                    onValueChange = { formCertDate = it },
                                    label = "Certification Date (YYYY-MM-DD)",
                                    enabled = !editLocked,
                                    modifier = Modifier.weight(1f).testTag("ibr_intake_date")
                                )
                                ErpTextField(
                                    value = formHeatNo,
                                    onValueChange = { formHeatNo = it },
                                    label = "Heat / Melt No.",
                                    enabled = !editLocked,
                                    modifier = Modifier.weight(1f).testTag("ibr_intake_heat")
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            ErpDropdownField(
                                label = "Material Specification",
                                selectedValue = if (formMaterial in IbrEngine.MATERIAL_SPECS) formMaterial else "CUSTOM",
                                options = IbrEngine.MATERIAL_SPECS + "CUSTOM",
                                onSelect = { sel ->
                                    if (sel != "CUSTOM") formMaterial = sel
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                            ErpTextField(
                                value = formMaterial,
                                onValueChange = { formMaterial = it },
                                label = "Exact Material Spec Grade",
                                enabled = !editLocked,
                                modifier = Modifier.testTag("ibr_intake_mat")
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErpTextField(
                                    value = formInvoiceNo,
                                    onValueChange = { formInvoiceNo = it },
                                    label = "Purchase Invoice No.",
                                    enabled = !editLocked,
                                    modifier = Modifier.weight(1f).testTag("ibr_intake_inv")
                                )
                                ErpTextField(
                                    value = formQty,
                                    onValueChange = { formQty = it },
                                    label = "Inward Qty (Sets) *",
                                    keyboardType = KeyboardType.Number,
                                    enabled = !editLocked,
                                    modifier = Modifier.weight(1f).testTag("ibr_intake_qty")
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            ErpTextField(
                                value = formDesc,
                                onValueChange = { formDesc = it },
                                label = "Item / Forging Description *",
                                placeholder = "e.g. 20mm 800# Gate Valve Body & Bonnet Forging",
                                singleLine = false,
                                minLines = 2,
                                enabled = !editLocked,
                                modifier = Modifier.testTag("ibr_intake_desc")
                            )
                            Spacer(Modifier.height(8.dp))

                            // Client Lock Selector with Open option
                            ErpSearchableDropdownField(
                                label = "Client-Specific Reservation Lock (Optional)",
                                selectedValue = formClientLock,
                                options = listOf(SearchableOption("", "Open (Any Client)", "No restriction")) + customerOptions,
                                onSelect = { if (!editLocked) formClientLock = it },
                                allowCustom = true,
                                placeholder = "Open (Any Client) — or pick reserved client",
                                testTag = "ibr_intake_lock_picker"
                            )

                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !editLocked) { formPinned = !formPinned }
                            ) {
                                Checkbox(checked = formPinned, onCheckedChange = { if (!editLocked) formPinned = it })
                                Text("Pin MTC to IBR Dashboard for quick monitoring", style = MaterialTheme.typography.bodySmall, color = t.textPrimary)
                            }

                            if (!isEditing) {
                                Spacer(Modifier.height(6.dp))
                                ErpTextField(
                                    value = formRemark,
                                    onValueChange = { formRemark = it },
                                    label = "Initial Intake Remark (Optional)",
                                    modifier = Modifier.testTag("ibr_intake_remark")
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            Text("Scanned MTC Certificates (${formDocs.size} attached)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = t.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            DriveAttachmentPickerField(
                                viewModel = viewModel,
                                value = draftDocSlot,
                                onValueChange = { uploaded ->
                                    if (uploaded.isNotBlank()) {
                                        formDocs = (formDocs + uploaded).distinct()
                                        draftDocSlot = ""
                                    }
                                },
                                categoryPrefix = "IBR_MTC",
                                refNo = formNo.ifBlank { "MTC" },
                                label = "Attach Scanned MTC PDF or Photo",
                                testTagPrefix = "ibr_mtc_doc"
                            )
                            if (formDocs.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                formDocs.forEachIndexed { idx, docVal ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            DriveAttachmentCardViewer(value = docVal, onOpenError = viewModel::showMessage)
                                        }
                                        IconButton(onClick = { formDocs = formDocs.filterIndexed { i, _ -> i != idx } }) {
                                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove attached doc", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        loadMtcIntoIntake(null, false)
                                        activeTab = IbrSubTab.STOCK
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) { Text("Cancel") }
                                Button(
                                    onClick = {
                                        val qtyVal = formQty.toDoubleOrNull() ?: 0.0
                                        val existing = editingMtc
                                        val remarksJson = if (existing != null) {
                                            existing.remarksJson
                                        } else if (formRemark.isNotBlank()) {
                                            IbrEngine.serializeRemarks(listOf(IbrRemarkItem(formRemark.trim(), actorName, IbrEngine.todayIso())))
                                        } else "[]"

                                        val rec = IbrMtcRecord(
                                            id = existing?.id.orEmpty(),
                                            no = formNo.trim(),
                                            certDate = formCertDate.trim().ifBlank { IbrEngine.todayIso() },
                                            heatNo = formHeatNo.trim(),
                                            material = formMaterial.trim().ifBlank { "ASTM A105" },
                                            invoiceNo = formInvoiceNo.trim(),
                                            qty = qtyVal,
                                            used = existing?.used ?: 0.0,
                                            description = formDesc.trim(),
                                            custodyLocation = existing?.custodyLocation ?: "OFFICE",
                                            clientLock = formClientLock.trim(),
                                            pinned = formPinned,
                                            remarksJson = remarksJson,
                                            docsJson = IbrEngine.serializeDocs(formDocs)
                                        )
                                        viewModel.saveIbrMtc(
                                            mtc = rec,
                                            onSuccess = {
                                                adminOverrideUnlocked = false
                                                loadMtcIntoIntake(null, false)
                                                activeTab = IbrSubTab.STOCK
                                            },
                                            adminOverride = adminOverrideUnlocked && session.isAdmin
                                        )
                                    },
                                    enabled = (if (isEditing) canModify else canWrite) && !editLocked,
                                    modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("ibr_intake_save_btn")
                                ) {
                                    Text(if (isEditing) "Update MTC" else "Save MTC to Vault")
                                }
                            }
                        }
                    }
                }

                // ---------------- 3. CENTRAL STOCK LEDGER ----------------
                IbrSubTab.STOCK -> {
                    item {
                        SectionToolbar(
                            title = "Central MTC Stock Ledger",
                            subtitle = "Track inward/used/available sets, client locks, custody location & guarded edits",
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            addButtonLabel = if (canWrite) "New MTC" else null,
                            onAddClick = if (canWrite) ({ loadMtcIntoIntake(null, false) }) else null,
                            extraActionLabel = if (bulkMode) "Done Select" else "Bulk Select",
                            extraActionIcon = GvplIcons.Check,
                            onExtraAction = {
                                bulkMode = !bulkMode
                                if (!bulkMode) selectedMtcIds = emptySet()
                            },
                            onExportCsv = {
                                val headers = listOf("MTC No", "Cert Date", "Heat No", "Material", "Invoice No", "Inward", "Used", "Available", "Custody", "Client Lock", "Description")
                                val rows = mtcs.map { m ->
                                    listOf(m.no, m.certDate, m.heatNo, m.material, m.invoiceNo, IbrEngine.fmtQty(m.qty), IbrEngine.fmtQty(m.used), IbrEngine.fmtQty(IbrEngine.availableQty(m)), m.custodyLocation, m.clientLock.ifBlank { "Open" }, m.description)
                                }
                                PrintAndExportService.exportCsvAndShare(context, "GVPL_IBR_Stock", headers, rows)
                            },
                            testTagPrefix = "ibr_stock"
                        )
                    }

                    item {
                        FilterChipStrip(
                            options = listOf(
                                "ALL" to "All (${mtcs.size})",
                                "IN_STOCK" to "In Stock (${mtcs.count { IbrEngine.availableQty(it) > 0.0 }})",
                                "LOW_STOCK" to "Low Stock (${mtcs.count { val av = IbrEngine.availableQty(it); av > 0.0 && av < lowStockThreshold }})",
                                "RESERVED" to "Client Locked (${mtcs.count { it.clientLock.isNotBlank() }})",
                                "AT_OFFICE" to "At OFFICE (${mtcs.count { it.custodyLocation.equals("OFFICE", true) }})",
                                "DISPATCHED" to "Dispatched (${mtcs.count { !it.custodyLocation.equals("OFFICE", true) }})"
                            ),
                            selectedKey = stockFilter,
                            onSelect = { stockFilter = it },
                            testTagPrefix = "ibr_stock_filter"
                        )
                        Spacer(Modifier.height(4.dp))
                        FilterChipStrip(
                            options = listOf(
                                "NO" to "Sort: MTC No",
                                "AVAIL" to "Sort: High Balance",
                                "MAT" to "Sort: Material",
                                "LOC" to "Sort: Custody"
                            ),
                            selectedKey = stockSort,
                            onSelect = { stockSort = it },
                            testTagPrefix = "ibr_stock_sort"
                        )
                    }

                    if (bulkMode && selectedMtcIds.isNotEmpty()) {
                        item {
                            val selectedMtcs = mtcs.filter { it.id in selectedMtcIds }
                            GvplCard(contentPadding = PaddingValues(10.dp), borderColor = t.accentPrimary) {
                                Text("${selectedMtcs.size} MTC(s) selected", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (canModify) {
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.bulkReturnIbrCustodyToOffice(selectedMtcs) {
                                                    selectedMtcIds = emptySet()
                                                    bulkMode = false
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Return Custody to OFFICE") }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val headers = listOf("MTC No", "Heat No", "Material", "Inward", "Used", "Avail", "Custody", "Lock", "Description")
                                            val rows = selectedMtcs.map { m ->
                                                listOf(m.no, m.heatNo, m.material, IbrEngine.fmtQty(m.qty), IbrEngine.fmtQty(m.used), IbrEngine.fmtQty(IbrEngine.availableQty(m)), m.custodyLocation, m.clientLock.ifBlank { "Open" }, m.description)
                                            }
                                            PrintAndExportService.exportCsvAndShare(context, "GVPL_IBR_Selected", headers, rows)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Export Selected CSV") }
                                    if (canDelete) {
                                        Button(
                                            onClick = {
                                                viewModel.bulkDeleteIbrMtcs(selectedMtcs) {
                                                    selectedMtcIds = emptySet()
                                                    bulkMode = false
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Delete Selected") }
                                    }
                                }
                            }
                        }
                    }

                    val filtered = mtcs.filter { m ->
                        val avail = IbrEngine.availableQty(m)
                        val matchFilter = when (stockFilter) {
                            "IN_STOCK" -> avail > 0.0
                            "LOW_STOCK" -> avail > 0.0 && avail < lowStockThreshold
                            "RESERVED" -> m.clientLock.isNotBlank()
                            "AT_OFFICE" -> m.custodyLocation.equals("OFFICE", true)
                            "DISPATCHED" -> !m.custodyLocation.equals("OFFICE", true)
                            else -> true
                        }
                        val matchSearch = searchQuery.isBlank() ||
                            m.no.contains(searchQuery, true) ||
                            m.heatNo.contains(searchQuery, true) ||
                            m.material.contains(searchQuery, true) ||
                            m.description.contains(searchQuery, true) ||
                            m.custodyLocation.contains(searchQuery, true) ||
                            m.clientLock.contains(searchQuery, true)
                        matchFilter && matchSearch
                    }.let { list ->
                        when (stockSort) {
                            "AVAIL" -> list.sortedByDescending { IbrEngine.availableQty(it) }
                            "MAT" -> list.sortedBy { it.material.lowercase(Locale.US) }
                            "LOC" -> list.sortedBy { it.custodyLocation.lowercase(Locale.US) }
                            else -> list.sortedBy { it.no.lowercase(Locale.US) }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No IBR MTCs Found",
                                subtitle = "Log a new forged IBR MTC certificate in Forge / MTC Intake or adjust filters.",
                                actionLabel = if (canWrite) "Add MTC Certificate" else null,
                                onAction = if (canWrite) ({ loadMtcIntoIntake(null, false) }) else null
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { m ->
                            val avail = IbrEngine.availableQty(m)
                            val isLow = avail > 0.0 && avail < lowStockThreshold
                            val isSelected = m.id in selectedMtcIds
                            val canEditCheck = IbrEngine.canEditMtc(m, logs, isAdminOrMgr)
                            val canDelCheck = IbrEngine.canDeleteMtc(m, logs, moves)

                            GvplCard(
                                contentPadding = PaddingValues(12.dp),
                                borderColor = when {
                                    isSelected -> t.accentPrimary
                                    isLow -> t.dangerBorder
                                    else -> Color.Unspecified
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (bulkMode) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { checked ->
                                                selectedMtcIds = if (checked) selectedMtcIds + m.id else selectedMtcIds - m.id
                                            }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(m.no, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                            StatusBadge(m.material, BadgeTone.INFO)
                                            if (isLow) StatusBadge("LOW", BadgeTone.DANGER)
                                        }
                                        Text(m.description, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                    }
                                    if (canModify) {
                                        IconButton(onClick = { viewModel.toggleIbrMtcPin(m) }) {
                                            Icon(
                                                imageVector = if (m.pinned) GvplIcons.Check else GvplIcons.Plus,
                                                contentDescription = if (m.pinned) "Unpin MTC" else "Pin MTC",
                                                tint = if (m.pinned) t.accentPrimary else t.textMeta,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusBadge(
                                        label = if (m.custodyLocation.equals("OFFICE", true)) "Custody: OFFICE" else "Custody: ${m.custodyLocation}",
                                        tone = if (m.custodyLocation.equals("OFFICE", true)) BadgeTone.SUCCESS else BadgeTone.WARNING
                                    )
                                    StatusBadge(
                                        label = if (m.clientLock.isNotBlank()) "Locked: ${m.clientLock}" else "Open (Any Client)",
                                        tone = if (m.clientLock.isNotBlank()) BadgeTone.INFO else BadgeTone.NEUTRAL
                                    )
                                    if (m.pinned) StatusBadge("Pinned", BadgeTone.INFO)
                                }

                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricPill("Inward", IbrEngine.fmtQty(m.qty), t.textPrimary, Modifier.weight(1f))
                                    MetricPill("Used", IbrEngine.fmtQty(m.used), t.textSecondary, Modifier.weight(1f))
                                    MetricPill("Avail", IbrEngine.fmtQty(avail), if (avail <= 0.0) t.dangerInk else t.successInk, Modifier.weight(1f))
                                }
                                KeyValueLine("Heat / Inv / Date", "${m.heatNo.ifBlank { "-" }} | ${m.invoiceNo.ifBlank { "-" }} | ${m.certDate}")

                                Spacer(Modifier.height(8.dp))
                                AdaptiveRowActions(
                                    actions = buildList {
                                        if (canWrite && avail > 0.0) {
                                            add(
                                                ErpRowAction(
                                                    id = "ibr_consume_${m.id}",
                                                    label = "Release / Consume",
                                                    shortLabel = "Release / Consume",
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.PRIMARY,
                                                    testTag = "ibr_consume_${m.no}",
                                                    onClick = {
                                                        releaseTargetMtc = m
                                                        releasePrefillClient = m.clientLock
                                                        releasePrefillOrder = ""
                                                        releasePrefillSr = ""
                                                        releasePrefillQty = ""
                                                        releasePrefillSource = "QUALITY_IBR"
                                                        releasePrefillPrc = ""
                                                        releasePrefillManualOrderId = null
                                                    }
                                                )
                                            )
                                        }
                                        if (canWrite && m.custodyLocation.equals("OFFICE", true)) {
                                            add(
                                                ErpRowAction(
                                                    id = "ibr_dispatch_${m.id}",
                                                    label = "Dispatch MTC",
                                                    shortLabel = "Dispatch MTC",
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.INFO,
                                                    testTag = "ibr_dispatch_${m.no}",
                                                    onClick = {
                                                        dispatchTargetMtc = m
                                                        releasePrefillClient = m.clientLock
                                                        releasePrefillOrder = ""
                                                    }
                                                )
                                            )
                                        }
                                        add(
                                            ErpRowAction(
                                                id = "ibr_trace_${m.id}",
                                                label = "Traceability Tree",
                                                shortLabel = "Trace",
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.DEFAULT,
                                                testTag = "ibr_trace_${m.no}",
                                                onClick = {
                                                    selectedTraceMtcId = m.id
                                                    activeTab = IbrSubTab.TRACE
                                                }
                                            )
                                        )
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "ibr_edit_${m.id}",
                                                    label = when {
                                                        canEditCheck.allowed -> "Edit MTC"
                                                        session.isAdmin -> "Unlock MTC"
                                                        else -> "Locked"
                                                    },
                                                    shortLabel = when {
                                                        canEditCheck.allowed -> "Edit"
                                                        session.isAdmin -> "Unlock"
                                                        else -> "Locked"
                                                    },
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.PRIMARY,
                                                    testTag = "ibr_edit_${m.no}",
                                                    onClick = {
                                                        if (canEditCheck.allowed) {
                                                            adminOverrideUnlocked = false
                                                            loadMtcIntoIntake(m, false)
                                                        } else if (session.isAdmin) {
                                                            pendingUnlockMtc = m
                                                        } else {
                                                            viewModel.showMessage(canEditCheck.reason ?: "Edit locked.")
                                                        }
                                                    }
                                                )
                                            )
                                        }
                                        if (canWrite) {
                                            add(
                                                ErpRowAction(
                                                    id = "ibr_dup_${m.id}",
                                                    label = "Duplicate MTC",
                                                    shortLabel = "Duplicate",
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.DEFAULT,
                                                    testTag = "ibr_dup_${m.no}",
                                                    onClick = { loadMtcIntoIntake(m, true) }
                                                )
                                            )
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "ibr_del_${m.id}",
                                                    label = "Delete MTC",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "ibr_del_${m.no}",
                                                    onClick = {
                                                        if (canDelCheck.allowed) viewModel.deleteIbrMtc(m)
                                                        else viewModel.showMessage(canDelCheck.reason ?: "Delete blocked.")
                                                    }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "ibr_mtc_actions_${m.id}"
                                )
                            }
                        }
                    }
                }

                // ---------------- 4. SALES ORDERS & AUTO-SIZE MATCHING ----------------
                IbrSubTab.ORDERS -> {
                    item {
                        SectionToolbar(
                            title = "IBR Sales Orders & Forging Match",
                            subtitle = "Live ERP Sales Orders + Manual IBR Orders with automatic Size-Ladder & Client-Lock matching",
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            addButtonLabel = if (canWrite) "Add IBR Order" else null,
                            onAddClick = if (canWrite) ({ showAddOrderDialog = true }) else null,
                            testTagPrefix = "ibr_orders"
                        )
                    }

                    item {
                        FilterChipStrip(
                            options = listOf(
                                "ALL" to "All (${unifiedOrders.size})",
                                "OPEN" to "Open (${unifiedOrders.count { it.status == "Open" }})",
                                "FULFILLED" to "Fulfilled (${unifiedOrders.count { it.status == "Fulfilled" }})",
                                "LIVE_ERP_SO" to "Live ERP SO (${unifiedOrders.count { it.source == "LIVE_ERP_SO" }})",
                                "MANUAL_IBR" to "Manual IBR (${unifiedOrders.count { it.source == "MANUAL_IBR" }})"
                            ),
                            selectedKey = orderFilter,
                            onSelect = { orderFilter = it },
                            testTagPrefix = "ibr_order_filter"
                        )
                    }

                    val filteredOrders = unifiedOrders.filter { o ->
                        val matchTab = when (orderFilter) {
                            "OPEN" -> o.status == "Open"
                            "FULFILLED" -> o.status == "Fulfilled"
                            "LIVE_ERP_SO" -> o.source == "LIVE_ERP_SO"
                            "MANUAL_IBR" -> o.source == "MANUAL_IBR"
                            else -> true
                        }
                        val matchQ = searchQuery.isBlank() ||
                            o.orderNo.contains(searchQuery, true) ||
                            o.clientName.contains(searchQuery, true) ||
                            o.description.contains(searchQuery, true) ||
                            o.poNo.contains(searchQuery, true)
                        matchTab && matchQ
                    }

                    if (filteredOrders.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Matching IBR Orders",
                                subtitle = "Only Sales Orders with IBR-marked items, Item Master IBR tags, or IBR requirements appear automatically, or add a manual IBR order.",
                                actionLabel = if (canWrite) "Add Manual IBR Order" else null,
                                onAction = if (canWrite) ({ showAddOrderDialog = true }) else null
                            )
                        }
                    } else {
                        items(filteredOrders, key = { it.rowKey }) { ord ->
                            val match = remember(ord, mtcs) {
                                IbrEngine.matchForOrderLine(
                                    description = ord.description,
                                    clientName = ord.clientName,
                                    pendingQty = ord.pending,
                                    mtcs = mtcs,
                                    specificClientOverride = ord.specificClient
                                )
                            }
                            val tone = when (match.statusTone) {
                                "SUCCESS" -> BadgeTone.SUCCESS
                                "WARNING" -> BadgeTone.WARNING
                                else -> BadgeTone.DANGER
                            }

                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(ord.orderNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                            StatusBadge(if (ord.source == "LIVE_ERP_SO") "LIVE ERP SO" else "MANUAL IBR", BadgeTone.INFO)
                                            StatusBadge(ord.status, if (ord.status == "Fulfilled") BadgeTone.SUCCESS else BadgeTone.WARNING)
                                        }
                                        Text(ord.clientName, style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                        Text(ord.description, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                    if (canDelete && ord.source == "MANUAL_IBR" && ord.manualRecord != null) {
                                        AdaptiveRowActions(
                                            actions = listOf(
                                                ErpRowAction(
                                                    id = "del_ibr_ord_${ord.rowKey}",
                                                    label = "Delete Manual IBR Order",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "del_ibr_ord_${ord.rowKey}",
                                                    onClick = { viewModel.deleteIbrOrder(ord.manualRecord) }
                                                )
                                            ),
                                            menuTag = "ibr_ord_actions_${ord.rowKey}"
                                        )
                                    }
                                }

                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (match.spec.nominalSizeMm > 0) {
                                        StatusBadge("Nominal ${match.spec.nominalSizeMm}mm -> Forging ${match.spec.calculatedForgingMm}mm", BadgeTone.INFO)
                                    } else {
                                        StatusBadge("No MM Size Detected", BadgeTone.NEUTRAL)
                                    }
                                    if (match.spec.materialKey.isNotBlank()) StatusBadge(match.spec.materialKey, BadgeTone.NEUTRAL)
                                    StatusBadge("${match.statusLabel} (${IbrEngine.fmtQty(match.totalAvailable)})", tone)
                                }

                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricPill("Order Qty", IbrEngine.fmtQty(ord.qty), t.textPrimary, Modifier.weight(1f))
                                    MetricPill("Pending", IbrEngine.fmtQty(ord.pending), if (ord.pending > 0.0) t.warningInk else t.successInk, Modifier.weight(1f))
                                    MetricPill("MTC Avail", IbrEngine.fmtQty(match.totalAvailable), t.accentPrimary, Modifier.weight(1f))
                                }

                                if (match.candidates.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                                    Spacer(Modifier.height(6.dp))
                                    Text("Matching MTC Candidates (${match.candidates.size}):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = t.textSecondary)
                                    match.candidates.take(3).forEach { cand ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${cand.mtc.no} • ${cand.mtc.heatNo.ifBlank { "-" }} (${IbrEngine.fmtQty(cand.available)} sets)", style = MonoCodeStyle, color = t.textPrimary)
                                                Text("${cand.ownershipLabel} | ${cand.custodyLabel}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                            }
                                            if (canWrite && ord.pending > 0.0) {
                                                OutlinedButton(
                                                    onClick = {
                                                        releaseTargetMtc = cand.mtc
                                                        releasePrefillClient = ord.clientName
                                                        releasePrefillOrder = ord.orderNo
                                                        releasePrefillSr = ord.srNo
                                                        releasePrefillQty = IbrEngine.fmtQty(minOf(ord.pending, cand.available))
                                                        releasePrefillSource = if (ord.source == "LIVE_ERP_SO") "SALES_ORDER" else "QUALITY_IBR"
                                                        releasePrefillPrc = ""
                                                        releasePrefillManualOrderId = ord.manualRecord?.id
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text("Allocate") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------------- 5. LOGISTICS & MTC CUSTODY DISPATCH ----------------
                IbrSubTab.DISPATCH -> {
                    item {
                        SectionToolbar(
                            title = "Physical MTC Custody & Logistics",
                            subtitle = "Track physical IBR certificates dispatched from OFFICE & print returnable gate passes",
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            addButtonLabel = if (canWrite) "Dispatch MTC" else null,
                            onAddClick = if (canWrite) ({ showDispatchPickerDialog = true }) else null,
                            testTagPrefix = "ibr_dispatch"
                        )
                    }

                    val activeMoves = moves.filter { !it.returned && (searchQuery.isBlank() || it.mtcNo.contains(searchQuery, true) || it.clientName.contains(searchQuery, true) || it.invoiceNo.contains(searchQuery, true)) }
                    val returnedMoves = moves.filter { it.returned && (searchQuery.isBlank() || it.mtcNo.contains(searchQuery, true) || it.clientName.contains(searchQuery, true) || it.invoiceNo.contains(searchQuery, true)) }

                    item {
                        Text("Active External Custody (${activeMoves.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                    }

                    if (activeMoves.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "All Physical MTCs at OFFICE",
                                subtitle = "No original IBR certificates are currently dispatched to customers or agencies.",
                                actionLabel = if (canWrite) "Dispatch Original MTC" else null,
                                onAction = if (canWrite) ({ showDispatchPickerDialog = true }) else null
                            )
                        }
                    } else {
                        items(activeMoves, key = { it.id }) { mv ->
                            val relMtc = mtcs.firstOrNull { it.id == mv.mtcId }
                            GvplCard(contentPadding = PaddingValues(12.dp), borderColor = t.warningBorder) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${mv.mtcNo} -> ${mv.clientName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                        Text("Rec: ${mv.recNo.ifBlank { "-" }} | Inv: ${mv.invoiceNo.ifBlank { "-" }} | Dispatched: ${mv.dispatchDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                    StatusBadge("OUT WITH CLIENT", BadgeTone.WARNING)
                                }
                                KeyValueLine("PO No / Date", "${mv.poNo.ifBlank { "-" }} | ${mv.poDate.ifBlank { "-" }}")
                                Spacer(Modifier.height(8.dp))
                                AdaptiveRowActions(
                                    actions = buildList {
                                        add(
                                            ErpRowAction(
                                                id = "gatepass_ibr_${mv.id}",
                                                label = "Print Gate Pass",
                                                shortLabel = "Gate Pass",
                                                icon = GvplIcons.PrintDoc,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.DEFAULT,
                                                testTag = "gatepass_ibr_${mv.id}",
                                                onClick = {
                                                    PrintAndExportService.printHtmlDocument(
                                                        context,
                                                        "IBR_GatePass_${mv.mtcNo}",
                                                        IbrEngine.buildGatePassHtml(company ?: CompanyInfo(), mv, relMtc)
                                                    )
                                                }
                                            )
                                        )
                                        if (canModify) {
                                            add(
                                                ErpRowAction(
                                                    id = "return_ibr_${mv.id}",
                                                    label = "Mark Returned",
                                                    shortLabel = "Mark Returned",
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.SUCCESS,
                                                    testTag = "return_ibr_${mv.id}",
                                                    onClick = { viewModel.returnIbrCustodyToOffice(mv) }
                                                )
                                            )
                                        }
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "del_ibr_move_${mv.id}",
                                                    label = "Delete Custody Record",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "del_ibr_move_${mv.id}",
                                                    onClick = { viewModel.deleteIbrMove(mv) }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "ibr_move_actions_${mv.id}"
                                )
                            }
                        }
                    }

                    if (returnedMoves.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(4.dp))
                            Text("Returned to OFFICE History (${returnedMoves.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textSecondary)
                        }
                        items(returnedMoves, key = { it.id }) { mv ->
                            val relMtc = mtcs.firstOrNull { it.id == mv.mtcId }
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${mv.mtcNo} • ${mv.clientName}", style = MonoCodeStyle, color = t.textPrimary)
                                        Text("Out: ${mv.dispatchDate} -> Returned: ${mv.returnDate}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusBadge("RETURNED", BadgeTone.SUCCESS)
                                        AdaptiveRowActions(
                                            actions = buildList {
                                                add(
                                                    ErpRowAction(
                                                        id = "print_ret_ibr_${mv.id}",
                                                        label = "Print Returned Gate Pass",
                                                        shortLabel = "Print",
                                                        icon = GvplIcons.PrintDoc,
                                                        group = RowActionGroup.SAFE,
                                                        tone = RowActionTone.DEFAULT,
                                                        iconOnlyInline = true,
                                                        testTag = "print_ret_ibr_${mv.id}",
                                                        onClick = {
                                                            PrintAndExportService.printHtmlDocument(
                                                                context,
                                                                "IBR_GatePass_${mv.mtcNo}",
                                                                IbrEngine.buildGatePassHtml(company ?: CompanyInfo(), mv, relMtc)
                                                            )
                                                        }
                                                    )
                                                )
                                                if (canDelete) {
                                                    add(
                                                        ErpRowAction(
                                                            id = "del_ret_ibr_${mv.id}",
                                                            label = "Delete Returned Custody Record",
                                                            shortLabel = "Delete",
                                                            icon = GvplIcons.TrashDelete,
                                                            group = RowActionGroup.DELETE,
                                                            tone = RowActionTone.DANGER,
                                                            iconOnlyInline = true,
                                                            testTag = "del_ret_ibr_${mv.id}",
                                                            onClick = { viewModel.deleteIbrMove(mv) }
                                                        )
                                                    )
                                                }
                                            },
                                            menuTag = "ibr_ret_move_actions_${mv.id}"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------------- 6. CONSUMPTION & QC INSPECTION LOGS ----------------
                IbrSubTab.LOGS -> {
                    item {
                        SectionToolbar(
                            title = "Consumption & QC Inspection Logs",
                            subtitle = "Release history, Ghanshyam Valves internal QC verification, printable slips & 3s Undo reversal",
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onExportCsv = {
                                val headers = listOf("Date", "MTC No", "Client", "Order No", "SR/PRC", "Qty", "Status", "Sent Date", "Ins Date", "Ins Report")
                                val rows = logs.map { l ->
                                    listOf(l.logDate, l.mtcNo, l.clientName, l.orderNo, l.srNo.ifBlank { l.prcNo }, IbrEngine.fmtQty(l.qty), l.status, l.sentDate, l.insDate, l.insNo)
                                }
                                PrintAndExportService.exportCsvAndShare(context, "GVPL_IBR_Logs", headers, rows)
                            },
                            testTagPrefix = "ibr_logs"
                        )
                    }

                    item {
                        FilterChipStrip(
                            options = listOf("ALL" to "All (${logs.size})") + IbrEngine.LOG_STATUSES.map { st ->
                                st to "${st.replace("MTC ", "")} (${logs.count { it.status == st }})"
                            },
                            selectedKey = logStatusFilter,
                            onSelect = { logStatusFilter = it },
                            testTagPrefix = "ibr_log_status"
                        )
                    }

                    val filteredLogs = logs.filter { l ->
                        val matchSt = logStatusFilter == "ALL" || l.status == logStatusFilter
                        val matchQ = searchQuery.isBlank() ||
                            l.mtcNo.contains(searchQuery, true) ||
                            l.clientName.contains(searchQuery, true) ||
                            l.orderNo.contains(searchQuery, true) ||
                            l.insNo.contains(searchQuery, true) ||
                            l.prcNo.contains(searchQuery, true)
                        matchSt && matchQ
                    }

                    if (filteredLogs.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Consumption Logs Found",
                                subtitle = "Release IBR stock from Central Stock Ledger or Matching Orders to generate consumption & QC logs."
                            )
                        }
                    } else {
                        items(filteredLogs, key = { it.id }) { l ->
                            val relMtc = mtcs.firstOrNull { it.id == l.mtcId }
                            val stTone = when (l.status) {
                                "OK", "INSPECTION OK", "MTC ALREADY THERE" -> BadgeTone.SUCCESS
                                "MTC SENT" -> BadgeTone.INFO
                                "INSPECTION PENDING", "MTC SEND PENDING" -> BadgeTone.WARNING
                                else -> BadgeTone.NEUTRAL
                            }
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(l.mtcNo, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                            StatusBadge(l.status, stTone)
                                        }
                                        Text("${l.clientName} • ${IbrEngine.fmtQty(l.qty)} Sets", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                        Text("Date: ${l.logDate} | Order: ${l.orderNo.ifBlank { "-" }} | SR/PRC: ${l.srNo.ifBlank { l.prcNo.ifBlank { "-" } }}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                    }
                                }
                                if (l.insNo.isNotBlank() || l.sentDate.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    KeyValueLine(
                                        "QC / Dispatch Info",
                                        listOfNotNull(
                                            l.insNo.takeIf { it.isNotBlank() }?.let { "QC: $it (${l.insDate})" },
                                            l.sentDate.takeIf { it.isNotBlank() }?.let { "Sent: $it" }
                                        ).joinToString(" | ")
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                AdaptiveRowActions(
                                    actions = buildList {
                                        if (canModify && l.status == "INSPECTION PENDING") {
                                            add(
                                                ErpRowAction(
                                                    id = "verify_ibr_log_${l.id}",
                                                    label = "Verify QC",
                                                    shortLabel = "Verify QC",
                                                    group = RowActionGroup.SAFE,
                                                    tone = RowActionTone.SUCCESS,
                                                    testTag = "verify_ibr_log_${l.id}",
                                                    onClick = { verifyQcTargetLog = l }
                                                )
                                            )
                                        }
                                        add(
                                            ErpRowAction(
                                                id = "print_ibr_log_${l.id}",
                                                label = "Print Consumption Slip",
                                                shortLabel = "Print Slip",
                                                icon = GvplIcons.PrintDoc,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.DEFAULT,
                                                testTag = "print_ibr_log_${l.id}",
                                                onClick = {
                                                    PrintAndExportService.printHtmlDocument(
                                                        context,
                                                        "IBR_Slip_${l.mtcNo}",
                                                        IbrEngine.buildConsumptionSlipHtml(company ?: CompanyInfo(), l, relMtc)
                                                    )
                                                }
                                            )
                                        )
                                        if (canDelete) {
                                            add(
                                                ErpRowAction(
                                                    id = "del_ibr_log_${l.id}",
                                                    label = "Delete Log & Reverse Stock",
                                                    shortLabel = "Delete",
                                                    icon = GvplIcons.TrashDelete,
                                                    group = RowActionGroup.DELETE,
                                                    tone = RowActionTone.DANGER,
                                                    iconOnlyInline = true,
                                                    testTag = "del_ibr_log_${l.id}",
                                                    onClick = { viewModel.deleteIbrLogWithReversal(l) }
                                                )
                                            )
                                        }
                                    },
                                    menuTag = "ibr_log_actions_${l.id}"
                                )
                            }
                        }
                    }
                }

                // ---------------- 7. TRACEABILITY & REPORTS ----------------
                IbrSubTab.TRACE -> {
                    item {
                        GvplCard(contentPadding = PaddingValues(12.dp)) {
                            Text("End-to-End MTC Traceability & Audit Tree", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                            Spacer(Modifier.height(8.dp))
                            ErpSearchableDropdownField(
                                label = "Select IBR MTC Certificate",
                                selectedValue = resolvedTraceMtc?.id.orEmpty(),
                                options = mtcs.map { m ->
                                    SearchableOption(
                                        value = m.id,
                                        label = "${m.no} (${m.material})",
                                        sublabel = "Heat: ${m.heatNo.ifBlank { "-" }} | Avail: ${IbrEngine.fmtQty(IbrEngine.availableQty(m))}",
                                        badge = m.custodyLocation
                                    )
                                },
                                onSelect = { selectedTraceMtcId = it },
                                testTag = "ibr_trace_picker"
                            )
                        }
                    }

                    if (resolvedTraceMtc == null) {
                        item {
                            EmptyStateCard(
                                title = "No MTC Certificate Selected",
                                subtitle = "Add an IBR MTC certificate first to inspect full lifecycle traceability and QR code."
                            )
                        }
                    } else {
                        val m = resolvedTraceMtc
                        val mLogs = logs.filter { it.mtcId == m.id }
                        val mMoves = moves.filter { it.mtcId == m.id }
                        val mRemarks = IbrEngine.parseRemarks(m.remarksJson)
                        val mDocs = IbrEngine.parseDocs(m.docsJson)
                        val qrPayload = "GVPL ERP | MTC: ${m.no} | HEAT: ${m.heatNo} | AUTH: IBR"

                        item {
                            GvplCard(contentPadding = PaddingValues(14.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IbrQrCanvasPreview(payload = qrPayload, sizeDp = 86.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(m.no, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                                        Text("${m.material} • Heat: ${m.heatNo.ifBlank { "-" }}", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                                        Text(m.description, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusBadge("Custody: ${m.custodyLocation}", if (m.custodyLocation.equals("OFFICE", true)) BadgeTone.SUCCESS else BadgeTone.WARNING)
                                            StatusBadge(if (m.clientLock.isNotBlank()) "Locked: ${m.clientLock}" else "Open", if (m.clientLock.isNotBlank()) BadgeTone.INFO else BadgeTone.NEUTRAL)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricPill("Inward", IbrEngine.fmtQty(m.qty), t.textPrimary, Modifier.weight(1f))
                                    MetricPill("Used", IbrEngine.fmtQty(m.used), t.textSecondary, Modifier.weight(1f))
                                    MetricPill("Balance", IbrEngine.fmtQty(IbrEngine.availableQty(m)), t.successInk, Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            PrintAndExportService.printHtmlDocument(
                                                context,
                                                "IBR_Trace_${m.no}",
                                                IbrEngine.buildTraceabilityReportHtml(company ?: CompanyInfo(), m, logs, moves)
                                            )
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(GvplIcons.PrintDoc, contentDescription = "Print Traceability Certificate", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Print Certificate")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val headers = listOf("Event Type", "Date", "Client / Party", "Reference", "Qty", "Status")
                                            val rows = buildList {
                                                add(listOf("INTAKE", m.certDate, "OFFICE", m.invoiceNo.ifBlank { m.no }, "+${IbrEngine.fmtQty(m.qty)}", "CERTIFIED"))
                                                mLogs.forEach { l -> add(listOf("CONSUME", l.logDate, l.clientName, l.orderNo.ifBlank { l.srNo }, "-${IbrEngine.fmtQty(l.qty)}", l.status)) }
                                                mMoves.forEach { mv -> add(listOf("CUSTODY", mv.dispatchDate, mv.clientName, mv.invoiceNo.ifBlank { mv.recNo }, "-", if (mv.returned) "Returned ${mv.returnDate}" else "Out")) }
                                            }
                                            PrintAndExportService.exportCsvAndShare(context, "GVPL_IBR_Trace_${m.no}", headers, rows)
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(GvplIcons.ExportCsv, contentDescription = "Export Trace CSV", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Export CSV")
                                    }
                                }
                            }
                        }

                        // Attached Scanned MTC Vault Docs
                        if (mDocs.isNotEmpty()) {
                            item {
                                GvplCard(contentPadding = PaddingValues(12.dp)) {
                                    Text("Scanned Certificates & Proof (${mDocs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    Spacer(Modifier.height(6.dp))
                                    mDocs.forEach { doc ->
                                        DriveAttachmentCardViewer(value = doc, onOpenError = viewModel::showMessage)
                                        Spacer(Modifier.height(4.dp))
                                    }
                                }
                            }
                        }

                        // Remarks + Append Note
                        item {
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Text("Traceability Remarks (${mRemarks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                if (mRemarks.isEmpty()) {
                                    Text("No remarks logged yet.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                                } else {
                                    mRemarks.forEach { rm ->
                                        KeyValueLine("${rm.by} (${rm.date})", rm.text)
                                    }
                                }
                                if (canModify) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        ErpTextField(
                                            value = traceRemarkDraft,
                                            onValueChange = { traceRemarkDraft = it },
                                            label = "Add Audit Remark",
                                            modifier = Modifier.weight(1f).testTag("ibr_trace_remark_input")
                                        )
                                        Button(
                                            onClick = {
                                                viewModel.addIbrMtcRemark(m, traceRemarkDraft) {
                                                    traceRemarkDraft = ""
                                                }
                                            },
                                            enabled = traceRemarkDraft.isNotBlank(),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Add") }
                                    }
                                }
                            }
                        }

                        // Lifecycle Tree Timeline
                        item {
                            GvplCard(contentPadding = PaddingValues(12.dp)) {
                                Text("Full Lifecycle Timeline", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                                Spacer(Modifier.height(8.dp))
                                TraceTimelineNode("1. Inward Certification", "${m.certDate} • Inv ${m.invoiceNo.ifBlank { "-" }} • +${IbrEngine.fmtQty(m.qty)} sets at OFFICE", BadgeTone.SUCCESS)
                                mLogs.forEach { l ->
                                    TraceTimelineNode("Consumption -> ${l.clientName}", "${l.logDate} • -${IbrEngine.fmtQty(l.qty)} sets • Ord: ${l.orderNo.ifBlank { "-" }} • ${l.status}", BadgeTone.INFO)
                                }
                                mMoves.forEach { mv ->
                                    TraceTimelineNode(
                                        "Physical Custody -> ${mv.clientName}",
                                        "Out ${mv.dispatchDate} • Rec: ${mv.recNo.ifBlank { "-" }} • ${if (mv.returned) "Returned ${mv.returnDate}" else "Out With Client"}",
                                        if (mv.returned) BadgeTone.SUCCESS else BadgeTone.WARNING
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------------- DIALOGS ----------------

    if (showPendingQueueModal) {
        ErpFormDialog(
            title = "MTC Pending Send Queue (${analytics.pendingSendLogs.size})",
            confirmLabel = "Open Custody Dispatch",
            onDismiss = { showPendingQueueModal = false },
            onConfirm = {
                showPendingQueueModal = false
                activeTab = IbrSubTab.DISPATCH
            }
        ) {
            if (analytics.pendingSendLogs.isEmpty()) {
                Text("All released MTCs are delivered or verified!", style = MaterialTheme.typography.bodyMedium, color = t.successInk)
            } else {
                analytics.pendingSendLogs.forEach { pl ->
                    GvplCard(contentPadding = PaddingValues(10.dp)) {
                        Text("${pl.mtcNo} -> ${pl.clientName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Date: ${pl.logDate} | Qty: ${IbrEngine.fmtQty(pl.qty)} | Status: ${pl.status}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                }
            }
        }
    }

    releaseTargetMtc?.let { mtc ->
        var client by remember(mtc.id, releasePrefillClient) { mutableStateOf(releasePrefillClient.ifBlank { mtc.clientLock }) }
        var orderNo by remember(mtc.id, releasePrefillOrder) { mutableStateOf(releasePrefillOrder) }
        var srNo by remember(mtc.id, releasePrefillSr) { mutableStateOf(releasePrefillSr) }
        var qtyStr by remember(mtc.id, releasePrefillQty) { mutableStateOf(releasePrefillQty) }
        var logDate by remember(mtc.id) { mutableStateOf(IbrEngine.todayIso()) }

        ErpFormDialog(
            title = "Release Material: ${mtc.no}",
            confirmLabel = "Confirm Release",
            onDismiss = { releaseTargetMtc = null },
            onConfirm = {
                viewModel.consumeIbrMaterial(
                    mtc = mtc,
                    clientName = client,
                    orderNo = orderNo,
                    srNo = srNo,
                    qty = qtyStr.toDoubleOrNull() ?: 0.0,
                    logDate = logDate,
                    manualOrderId = releasePrefillManualOrderId,
                    sourceModule = releasePrefillSource,
                    prcNo = releasePrefillPrc
                ) {
                    releaseTargetMtc = null
                }
            }
        ) {
            Text("Available Balance: ${IbrEngine.fmtQty(IbrEngine.availableQty(mtc))} sets | Custody: ${mtc.custodyLocation}", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
            if (mtc.clientLock.isNotBlank()) {
                StatusBadge("Strictly Locked to: ${mtc.clientLock}", BadgeTone.WARNING)
            }
            ErpSearchableDropdownField(
                label = "Client / Project Entity *",
                selectedValue = client,
                options = customerOptions + SearchableOption("Ghanshyam Valves Pvt Ltd", "Ghanshyam Valves Pvt Ltd", "Internal QC flow"),
                onSelect = { client = it },
                allowCustom = true,
                testTag = "ibr_release_client"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = orderNo, onValueChange = { orderNo = it }, label = "Order / PO No.", modifier = Modifier.weight(1f))
                ErpTextField(value = srNo, onValueChange = { srNo = it }, label = "SR / Line No.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = "Qty to Deduct *", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                ErpTextField(value = logDate, onValueChange = { logDate = it }, label = "Release Date", modifier = Modifier.weight(1f))
            }
        }
    }

    if (showDispatchPickerDialog && dispatchTargetMtc == null) {
        val officeMtcs = mtcs.filter { it.custodyLocation.trim().equals("OFFICE", true) }
        var pickedId by remember { mutableStateOf(officeMtcs.firstOrNull()?.id.orEmpty()) }
        ErpFormDialog(
            title = "Select MTC at OFFICE to Dispatch",
            confirmLabel = "Continue Dispatch",
            confirmEnabled = pickedId.isNotBlank(),
            onDismiss = { showDispatchPickerDialog = false },
            onConfirm = {
                val found = officeMtcs.firstOrNull { it.id == pickedId }
                showDispatchPickerDialog = false
                if (found != null) dispatchTargetMtc = found
            }
        ) {
            if (officeMtcs.isEmpty()) {
                Text("No physical MTC certificates are currently in OFFICE custody.", color = t.warningInk)
            } else {
                ErpSearchableDropdownField(
                    label = "MTC Certificate at OFFICE",
                    selectedValue = pickedId,
                    options = officeMtcs.map { SearchableOption(it.id, "${it.no} (${it.material})", it.description) },
                    onSelect = { pickedId = it },
                    testTag = "ibr_dispatch_pick_mtc"
                )
            }
        }
    }

    dispatchTargetMtc?.let { mtc ->
        var recNo by remember(mtc.id) { mutableStateOf("") }
        var invNo by remember(mtc.id) { mutableStateOf("") }
        var client by remember(mtc.id, releasePrefillClient) { mutableStateOf(releasePrefillClient.ifBlank { mtc.clientLock }) }
        var poNo by remember(mtc.id, releasePrefillOrder) { mutableStateOf(releasePrefillOrder) }
        var poDate by remember(mtc.id) { mutableStateOf("") }
        var dispDate by remember(mtc.id) { mutableStateOf(IbrEngine.todayIso()) }

        ErpFormDialog(
            title = "Dispatch Original MTC: ${mtc.no}",
            confirmLabel = "Dispatch Physical MTC",
            onDismiss = { dispatchTargetMtc = null },
            onConfirm = {
                viewModel.dispatchIbrCustody(mtc, recNo, invNo, client, poNo, poDate, dispDate) {
                    dispatchTargetMtc = null
                }
            }
        ) {
            ErpSearchableDropdownField(
                label = "Recipient Client / Agency *",
                selectedValue = client,
                options = customerOptions,
                onSelect = { client = it },
                allowCustom = true,
                testTag = "ibr_disp_client"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = recNo, onValueChange = { recNo = it }, label = "Record / Courier No.", modifier = Modifier.weight(1f))
                ErpTextField(value = invNo, onValueChange = { invNo = it }, label = "Dispatch Invoice No.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = poNo, onValueChange = { poNo = it }, label = "Customer PO No.", modifier = Modifier.weight(1f))
                ErpTextField(value = poDate, onValueChange = { poDate = it }, label = "PO Date", modifier = Modifier.weight(1f))
            }
            ErpTextField(value = dispDate, onValueChange = { dispDate = it }, label = "Dispatch Date")
        }
    }

    if (showAddOrderDialog) {
        var ordNo by remember { mutableStateOf("") }
        var srNo by remember { mutableStateOf("") }
        var ordDate by remember { mutableStateOf(IbrEngine.todayIso()) }
        var poNo by remember { mutableStateOf("") }
        var poDate by remember { mutableStateOf("") }
        var client by remember { mutableStateOf("") }
        var itemPick by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var qtyStr by remember { mutableStateOf("1") }
        var specClient by remember { mutableStateOf("") }
        var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

        val matchPreview = remember(desc, client, qtyStr, mtcs, specClient) {
            if (desc.isBlank()) null
            else IbrEngine.matchForOrderLine(desc, client, qtyStr.toDoubleOrNull() ?: 0.0, mtcs, specClient)
        }

        ErpFormDialog(
            title = "Add Manual IBR Order",
            confirmLabel = "Save IBR Order",
            onDismiss = { showAddOrderDialog = false },
            onConfirm = {
                val qty = qtyStr.toDoubleOrNull() ?: 0.0
                viewModel.saveIbrOrder(
                    IbrOrderRecord(
                        orderNo = ordNo,
                        srNo = srNo,
                        orderDate = ordDate,
                        poNo = poNo,
                        poDate = poDate,
                        clientName = client,
                        description = desc,
                        qty = qty,
                        pending = qty,
                        specificClient = specClient,
                        status = "Open"
                    )
                ) {
                    showAddOrderDialog = false
                }
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = ordNo, onValueChange = { ordNo = it }, label = "Order No. *", modifier = Modifier.weight(1f))
                ErpTextField(value = srNo, onValueChange = { srNo = it }, label = "SR No.", modifier = Modifier.weight(1f))
            }
            ErpSearchableDropdownField(
                label = "Client Name *",
                selectedValue = client,
                options = customerOptions,
                onSelect = { client = it },
                allowCustom = true,
                addNewLabel = "+ Add Customer Inline",
                onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("CUSTOMER", q) },
                testTag = "ibr_order_client"
            )
            ErpSearchableDropdownField(
                label = "Select Valve Item / Product Group *",
                selectedValue = itemPick,
                options = fgItemOptions,
                onSelect = { chosen ->
                    itemPick = chosen
                    if (chosen.isNotBlank()) desc = chosen
                },
                allowCustom = true,
                addNewLabel = "+ Add Finish Good Inline",
                onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("FINISH_GOODS", q) },
                testTag = "ibr_order_item_picker"
            )
            ErpTextField(
                value = desc,
                onValueChange = { desc = it },
                label = "Valve Description (e.g. 15mm Gate Valve 800# A105 FB) *",
                singleLine = false,
                minLines = 2
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = "Qty (Sets) *", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                ErpTextField(value = ordDate, onValueChange = { ordDate = it }, label = "Order Date", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = poNo, onValueChange = { poNo = it }, label = "Customer PO", modifier = Modifier.weight(1f))
                ErpTextField(value = poDate, onValueChange = { poDate = it }, label = "PO Date", modifier = Modifier.weight(1f))
            }
            ErpSearchableDropdownField(
                label = "Specific MTC Lock Filter (Optional)",
                selectedValue = specClient,
                options = listOf(SearchableOption(value = "", label = "Open / Any Customer Lock")) + customerOptions,
                onSelect = { specClient = it },
                allowCustom = true,
                testTag = "ibr_order_specific_lock"
            )
            if (matchPreview != null) {
                val top = matchPreview.candidates.firstOrNull()
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (top != null) t.accentContainer else t.headerSurface,
                    border = BorderStroke(1.dp, if (top != null) t.accentPrimary else t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Auto-Match: ${if (matchPreview.spec.calculatedForgingMm > 0) "Forging ${matchPreview.spec.calculatedForgingMm}mm" else "Spec Scan"} | ${matchPreview.candidates.size} MTC(s) | Avail ${IbrEngine.fmtQty(matchPreview.totalAvailable)} sets",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = if (top != null) "Top Match: ${top.mtc.no} (${top.mtc.material} • Avail ${IbrEngine.fmtQty(top.available)} sets)"
                            else "No matching free MTC yet — order will wait in deficit until forging intake.",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                }
            }
        }

        quickTarget?.let { target ->
            QuickAddMasterDialog(
                target = target,
                allConfigs = configMasters,
                allItems = items,
                allParties = parties,
                onSaveConfig = { viewModel.saveConfigMaster(it) },
                onSaveItem = { viewModel.saveItem(it) },
                onSaveParty = { viewModel.saveParty(it) },
                onCreated = { created, _ ->
                    when (target) {
                        is QuickAddTarget.Customer -> client = created
                        is QuickAddTarget.SubItem -> {
                            itemPick = created
                            desc = created
                        }
                        else -> Unit
                    }
                },
                onDismiss = { quickTarget = null }
            )
        }
    }

    verifyQcTargetLog?.let { log ->
        var insDate by remember(log.id) { mutableStateOf(IbrEngine.todayIso()) }
        var insNo by remember(log.id) { mutableStateOf("") }
        ErpFormDialog(
            title = "Verify Internal QC: ${log.mtcNo}",
            confirmLabel = "Mark INSPECTION OK",
            onDismiss = { verifyQcTargetLog = null },
            onConfirm = {
                viewModel.verifyIbrInspection(log, insDate, insNo) {
                    verifyQcTargetLog = null
                }
            }
        ) {
            Text("Client: ${log.clientName} | Qty: ${IbrEngine.fmtQty(log.qty)} sets", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            ErpTextField(value = insNo, onValueChange = { insNo = it }, label = "Internal QC Inspection Report No. *")
            ErpTextField(value = insDate, onValueChange = { insDate = it }, label = "Inspection Date")
        }
    }

    pendingUnlockMtc?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingUnlockMtc = null },
            title = { Text("Confirm Admin MTC Unlock?") },
            text = {
                Text(
                    "IBR MTC ${target.no} has active consumption logs or external custody (${target.custodyLocation}). " +
                        "Unlocking allows Admin Override edits (logged as ADMIN_OVERRIDE in Audit Trail). Quantity cannot drop below used sets (${IbrEngine.fmtQty(target.used)})."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingUnlockMtc = null
                        adminOverrideUnlocked = true
                        loadMtcIntoIntake(target, false)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk)
                ) { Text("Unlock for Admin Edit") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingUnlockMtc = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TraceTimelineNode(title: String, detail: String, tone: BadgeTone) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        StatusBadge(
            label = when (tone) {
                BadgeTone.SUCCESS -> "OK"
                BadgeTone.WARNING -> "OUT"
                BadgeTone.DANGER -> "!"
                else -> "LOG"
            },
            tone = tone
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
        }
    }
}

@Composable
private fun IbrQrCanvasPreview(payload: String, sizeDp: Dp = 84.dp) {
    val grid = remember(payload) { IbrEngine.buildQrGrid(payload) }
    val n = grid.size
    Surface(
        color = Color.White,
        border = BorderStroke(1.dp, LocalGvplTheme.current.border),
        shape = RoundedCornerShape(6.dp)
    ) {
        Canvas(modifier = Modifier.size(sizeDp).padding(6.dp)) {
            val cellW = size.width / n.toFloat()
            val cellH = size.height / n.toFloat()
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (grid[r][c]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(c * cellW, r * cellH),
                            size = Size(cellW + 0.4f, cellH + 0.4f)
                        )
                    }
                }
            }
        }
    }
}
