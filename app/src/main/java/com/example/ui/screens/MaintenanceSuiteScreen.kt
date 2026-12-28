package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ComputedDuePmRow
import com.example.data.ConfigMasterRecord
import com.example.data.GvplMaintenanceCatalog
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.MaintenanceSpareItem
import com.example.data.MaintenanceValidation
import com.example.data.Phase3Engines
import com.example.data.PmDueStatus
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpRowAction
import com.example.ui.components.GvplCard
import com.example.ui.components.KpiTile
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.SectionToolbar
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.viewmodel.ErpViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaintenanceSuiteScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val allDowntime by viewModel.allMachineDowntime.collectAsStateWithLifecycle()
    val allConfigs by viewModel.configMasters.collectAsStateWithLifecycle()
    val allItems by viewModel.items.collectAsStateWithLifecycle()
    val allParties by viewModel.parties.collectAsStateWithLifecycle()
    val allPrcs by viewModel.prcs.collectAsStateWithLifecycle()
    val allEmployees by viewModel.employees.collectAsStateWithLifecycle()
    val processLogs by viewModel.processLogs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()

    val rbac = remember(session) {
        MaintenanceValidation.buildRbacCapabilities(
            isAdmin = session.isAdmin,
            canWrite = viewModel.canCurrentUserWrite("Maintenance"),
            canModify = viewModel.canCurrentUserModify("Maintenance"),
            canDelete = viewModel.canCurrentUserDelete("Maintenance")
        )
    }
    val canWrite = rbac.canWriteMaintenance
    val canModify = rbac.canModifyMaintenance
    val canDelete = rbac.canDeleteMaintenance
    val canWriteStore = remember(session) { viewModel.canCurrentUserWrite("Store") }
    val canWritePurchase = remember(session) { viewModel.canCurrentUserWrite("Purchase") }

    val machines = remember(allConfigs) {
        allConfigs.filter { it.masterType == "MACHINE" }.sortedBy { it.name.lowercase() }
    }
    val idleReasons = remember(allConfigs) {
        allConfigs.filter { it.masterType == "IDLE_REASON" }.sortedBy { it.name.lowercase() }
    }
    val activities = remember(allConfigs) {
        allConfigs.filter { it.masterType == "MAINTENANCE_ACTIVITY" }.sortedBy { it.name.lowercase() }
    }
    val vendors = remember(allParties) {
        allParties.filter { it.partyType in listOf("VENDOR", "SUPPLIER", "BOTH") }
    }

    val breakdowns = remember(allDowntime) {
        allDowntime.filter { GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" }
    }
    val pmPlans = remember(allDowntime) {
        allDowntime.filter { GvplMaintenanceCatalog.effectiveRecordType(it) == "PM_PLAN" }
    }

    // Top 6 module tabs matching GVPL Maintenance Suite + Machine OEE Analytics
    val moduleTabs = listOf(
        "Machine Breakdown",
        "Preventive Activities",
        "Maintenance Plan",
        "Production Request",
        "Reports",
        "OEE Analytics"
    )
    var activeModuleTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    // Sub-tabs per section
    var breakdownSubTab by remember { mutableIntStateOf(0) } // 0=Maintenance (Open), 1=Completed
    var planSubTab by remember { mutableIntStateOf(0) } // 0=Due Maintenance, 1=Planned, 2=Completed
    var frequencyFilter by remember { mutableStateOf("All Frequency") }
    var selectedDueKeys by remember { mutableStateOf(setOf<String>()) }
    var prodReqSubTab by remember { mutableIntStateOf(0) } // 0=Plan Request, 1=Handover Request, 2=Acceptance
    var reportSubTab by remember { mutableIntStateOf(0) } // 0=Machine Report, 1=Log Book, 2=Breakdown Register

    LaunchedEffect(activeModuleTab, breakdownSubTab, planSubTab, frequencyFilter, searchQuery) {
        viewModel.reportScreenUiState(
            destination = com.example.data.ErpDestination.MAINTENANCE,
            subTab = moduleTabs.getOrElse(activeModuleTab) { "Machine Breakdown" },
            searchQuery = searchQuery
        )
    }

    // Dialog states
    var showBreakdownDialog by remember { mutableStateOf(false) }
    var editingBreakdown by remember { mutableStateOf<MachineDowntimeRecord?>(null) }
    var resolvingBreakdown by remember { mutableStateOf<MachineDowntimeRecord?>(null) }
    var issuingSpareFor by remember { mutableStateOf<MachineDowntimeRecord?>(null) }
    var showActivityDialog by remember { mutableStateOf(false) }
    var editingActivity by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var schedulingRows by remember { mutableStateOf<List<ComputedDuePmRow>?>(null) }
    var showAddManualPlan by remember { mutableStateOf(false) }
    var handoverCompletingRecord by remember { mutableStateOf<MachineDowntimeRecord?>(null) }

    val oeeRows = remember(allConfigs, allDowntime, processLogs) {
        Phase3Engines.computeMachineOee(allConfigs, allDowntime, processLogs)
    }

    val duePmRows = remember(machines, activities, allDowntime, frequencyFilter) {
        GvplMaintenanceCatalog.computeAutoDuePmRows(machines, activities, allDowntime, frequencyFilter)
    }
    val overdueDueCount = remember(duePmRows) { duePmRows.count { it.isOverdue } }
    val dueTodayDueCount = remember(duePmRows) { duePmRows.count { it.isDueToday } }
    val openBreakdowns = remember(breakdowns) { breakdowns.filter { it.status != "RESOLVED" } }
    val completedBreakdowns = remember(breakdowns) { breakdowns.filter { it.status == "RESOLVED" } }

    val plannedPmRecords = remember(pmPlans, frequencyFilter) {
        pmPlans.filter {
            val st = GvplMaintenanceCatalog.effectiveWorkflowStage(it)
            st in listOf("PLANNED", "PLAN_REQUEST", "HANDOVER", "ACCEPTANCE") &&
                (frequencyFilter == "All Frequency" || it.frequency.equals(frequencyFilter, true))
        }
    }
    val completedPmRecords = remember(pmPlans, frequencyFilter) {
        pmPlans.filter {
            GvplMaintenanceCatalog.effectiveWorkflowStage(it) == "COMPLETED" &&
                (frequencyFilter == "All Frequency" || it.frequency.equals(frequencyFilter, true))
        }
    }
    val planRequestRecords = remember(pmPlans) {
        pmPlans.filter { GvplMaintenanceCatalog.effectiveWorkflowStage(it) in listOf("PLAN_REQUEST", "PLANNED") }
    }
    val handoverRequestRecords = remember(pmPlans) {
        pmPlans.filter { GvplMaintenanceCatalog.effectiveWorkflowStage(it) == "HANDOVER" }
    }
    val acceptanceRecords = remember(pmPlans) {
        pmPlans.filter { GvplMaintenanceCatalog.effectiveWorkflowStage(it) == "ACCEPTANCE" }
    }

    val machineSummaries = remember(machines, activities, allDowntime) {
        GvplMaintenanceCatalog.buildMachineReportSummaries(machines, activities, allDowntime)
    }

    fun syncSparesToStoreOrPurchase(rec: MachineDowntimeRecord, spares: List<MaintenanceSpareItem>) {
        viewModel.syncMaintenanceSparesBatch(rec, spares)
    }

    val q = searchQuery.trim().lowercase()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live KPI Overview Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiTile(
                    title = "Open Breakdowns",
                    value = openBreakdowns.size.toString(),
                    subtitle = "${openBreakdowns.sumOf { it.downtimeMinutes }} min logged",
                    icon = GvplIcons.AlertTriangle,
                    accentColor = if (openBreakdowns.isNotEmpty()) t.dangerInk else t.successInk,
                    modifier = Modifier.weight(1f),
                    onClick = { activeModuleTab = 0; breakdownSubTab = 0 }
                )
                KpiTile(
                    title = "Due PM Plans",
                    value = duePmRows.size.toString(),
                    subtitle = "$overdueDueCount overdue • $dueTodayDueCount due today",
                    icon = GvplIcons.ClockPending,
                    accentColor = if (overdueDueCount > 0) t.dangerInk else if (dueTodayDueCount > 0) t.warningInk else t.accentPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { activeModuleTab = 2; planSubTab = 0 }
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiTile(
                    title = "Prod. Handovers",
                    value = (planRequestRecords.size + handoverRequestRecords.size + acceptanceRecords.size).toString(),
                    subtitle = "${planRequestRecords.size} req • ${handoverRequestRecords.size} work • ${acceptanceRecords.size} acc",
                    icon = GvplIcons.Production,
                    accentColor = t.accentPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { activeModuleTab = 3 }
                )
                KpiTile(
                    title = "PM Machines",
                    value = "${machines.count { it.flagA }} / ${machines.size}",
                    subtitle = "${activities.size} activities active",
                    icon = GvplIcons.WrenchMaintenance,
                    accentColor = t.successInk,
                    modifier = Modifier.weight(1f),
                    onClick = { activeModuleTab = 1 }
                )
            }
        }

        // 2. Top 5-Tab Maintenance Suite Selector
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                moduleTabs.forEachIndexed { idx, label ->
                    val selected = activeModuleTab == idx
                    Surface(
                        onClick = {
                            activeModuleTab = idx
                            selectedDueKeys = emptySet()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) t.accentPrimary else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mnt_module_tab_$idx")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else t.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // ==================== TAB 0: MACHINE BREAKDOWN ====================
        if (activeModuleTab == 0) {
            item {
                val activeList = if (breakdownSubTab == 0) openBreakdowns else completedBreakdowns
                SectionToolbar(
                    title = "Machine Breakdown",
                    subtitle = "Log shop-floor breakdowns linked to Machineries, PRCs, Idle Reasons, and Store Spares",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (canWrite) "Add Machine Breakdown" else null,
                    onAddClick = if (canWrite) {
                        { editingBreakdown = null; showBreakdownDialog = true }
                    } else null,
                    onExportCsv = {
                        val rows = activeList.mapIndexed { idx, r ->
                            listOf(
                                (idx + 1).toString(), r.logNo, r.startTime, r.endTime, r.prcNo,
                                r.machineName, r.idleReason.ifBlank { r.category },
                                r.downtimeMinutes.toString(), r.status, r.remark
                            )
                        }
                        PrintAndExportService.exportCsvAndShare(
                            context,
                            "gvpl_machine_breakdowns",
                            listOf("#", "Ref No", "Breakdown Time", "End Time", "PRC No", "Machine", "Idle Reason", "Downtime Min", "Status", "Remark"),
                            rows
                        )
                    },
                    testTagPrefix = "mnt_bd"
                )
            }
            item {
                MaintenanceSubTabRow(
                    tabs = listOf("Maintenance (${openBreakdowns.size})", "Completed (${completedBreakdowns.size})"),
                    selectedIndex = breakdownSubTab,
                    onSelect = { breakdownSubTab = it },
                    testTagPrefix = "mnt_bd_subtab"
                )
            }
            val filtered = (if (breakdownSubTab == 0) openBreakdowns else completedBreakdowns).filter { r ->
                q.isBlank() || listOf(r.logNo, r.machineName, r.prcNo, r.idleReason, r.category, r.remark, r.assignedTo)
                    .any { it.lowercase().contains(q) }
            }
            if (filtered.isEmpty()) {
                item {
                    MaintenanceEmptyCard(
                        title = if (breakdownSubTab == 0) "No Active Machine Breakdowns" else "No Completed Breakdowns",
                        subtitle = if (breakdownSubTab == 0) "All shop-floor machines are currently running smoothly." else "Completed breakdown records will appear here."
                    )
                }
            } else {
                itemsIndexed(filtered, key = { _, r -> r.id.ifBlank { r.logNo } }) { idx, rec ->
                    val spares = remember(rec.sparesJson) { GvplMaintenanceCatalog.parseSpares(rec.sparesJson) }
                    GvplCard(modifier = Modifier.testTag("mnt_bd_card_$idx")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${rec.machineName}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "${rec.logNo} • ${rec.idleReason.ifBlank { rec.category }}${if (rec.prcNo.isNotBlank()) " • PRC: ${rec.prcNo}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            StatusBadge(
                                label = if (rec.status == "RESOLVED") "COMPLETED" else rec.status,
                                tone = if (rec.status == "RESOLVED") BadgeTone.SUCCESS else BadgeTone.DANGER
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Start: ${rec.startTime.ifBlank { rec.logDate }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            if (rec.endTime.isNotBlank()) {
                                Text("End: ${rec.endTime}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            }
                            if (rec.downtimeMinutes > 0) {
                                Text("Downtime: ${rec.downtimeMinutes} min", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.warningInk)
                            }
                            if (rec.assignedTo.isNotBlank()) {
                                Text("Tech: ${rec.assignedTo}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            }
                            if (spares.isNotEmpty() || rec.spareCostTotal > 0.0) {
                                val costSuffix = if (rec.spareCostTotal > 0.0) " • ${ErpFormatters.inrCompact(rec.spareCostTotal)}" else ""
                                Text("Spares: ${spares.size} line(s)$costSuffix", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.accentPrimary)
                            }
                        }
                        if (rec.remark.isNotBlank() || rec.actionTaken.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = rec.actionTaken.ifBlank { rec.remark },
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = t.border)
                        Spacer(Modifier.height(8.dp))
                        AdaptiveRowActions(
                            actions = buildList {
                                if (rec.status != "RESOLVED" && canModify) {
                                    add(
                                        ErpRowAction(
                                            id = "resolve_bd_${rec.id}",
                                            label = "Complete & Log Spares",
                                            shortLabel = "Complete & Log Spares",
                                            icon = GvplIcons.Check,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.SUCCESS,
                                            testTag = "mnt_bd_resolve_$idx",
                                            onClick = { resolvingBreakdown = rec }
                                        )
                                    )
                                }
                                if (rec.status == "RESOLVED" && canModify) {
                                    add(
                                        ErpRowAction(
                                            id = "reverse_bd_${rec.id}",
                                            label = "Reverse Stage (Reopen Breakdown)",
                                            shortLabel = "Reverse Stage",
                                            icon = GvplIcons.RefreshSync,
                                            group = RowActionGroup.REVERSE,
                                            tone = RowActionTone.WARNING,
                                            testTag = "mnt_bd_reverse_$idx",
                                            onClick = { viewModel.reverseWorkflowRecord("machine_downtime", rec.id, rec.logNo.ifBlank { rec.machineName }) }
                                        )
                                    )
                                }
                                if (canModify) {
                                    add(
                                        ErpRowAction(
                                            id = "spare_bd_${rec.id}",
                                            label = "Issue Spare from Store",
                                            shortLabel = "Issue Spare",
                                            icon = GvplIcons.Store,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.DEFAULT,
                                            testTag = "mnt_bd_spare_$idx",
                                            onClick = { issuingSpareFor = rec }
                                        )
                                    )
                                    add(
                                        ErpRowAction(
                                            id = "edit_bd_${rec.id}",
                                            label = "Edit Breakdown",
                                            shortLabel = "Edit",
                                            icon = GvplIcons.EditPen,
                                            group = RowActionGroup.SAFE,
                                            tone = RowActionTone.PRIMARY,
                                            testTag = "mnt_bd_edit_$idx",
                                            onClick = { editingBreakdown = rec; showBreakdownDialog = true }
                                        )
                                    )
                                }
                                add(
                                    ErpRowAction(
                                        id = "print_bd_${rec.id}",
                                        label = "Print Breakdown Slip",
                                        shortLabel = "Print Slip",
                                        icon = GvplIcons.PrintDoc,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.DEFAULT,
                                        testTag = "mnt_bd_print_$idx",
                                        onClick = {
                                            val html = PrintAndExportService.buildBreakdownSlipHtml(company, rec)
                                            PrintAndExportService.printHtmlDocument(context, "GVPL_${rec.logNo}", html)
                                        }
                                    )
                                )
                                if (canDelete) {
                                    add(
                                        ErpRowAction(
                                            id = "del_bd_${rec.id}",
                                            label = "Delete Breakdown",
                                            shortLabel = "Delete",
                                            icon = GvplIcons.TrashDelete,
                                            group = RowActionGroup.DELETE,
                                            tone = RowActionTone.DANGER,
                                            iconOnlyInline = true,
                                            testTag = "mnt_bd_del_$idx",
                                            onClick = { viewModel.deleteMachineDowntime(rec) }
                                        )
                                    )
                                }
                            },
                            menuTag = "mnt_bd_actions_$idx"
                        )
                    }
                }
            }
        }

        // ==================== TAB 1: PREVENTIVE ACTIVITIES ====================
        if (activeModuleTab == 1) {
            item {
                SectionToolbar(
                    title = "Machine Activities",
                    subtitle = "Define recurring preventive checklists & multi-frequencies (Daily, Weekly, Monthly, Quarterly, Half Yearly, Yearly)",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (canWrite) "Add Activities" else null,
                    onAddClick = if (canWrite) {
                        { editingActivity = null; showActivityDialog = true }
                    } else null,
                    extraActionLabel = if (rbac.canLoadMaintenanceDefaults && activities.isEmpty() && showSampleLoaders) "Load Standard" else null,
                    extraActionIcon = GvplIcons.RefreshSync,
                    onExtraAction = if (rbac.canLoadMaintenanceDefaults && activities.isEmpty() && showSampleLoaders) {
                        { viewModel.seedDefaultPreventiveActivities() }
                    } else null,
                    testTagPrefix = "mnt_act"
                )
            }
            val filteredActs = activities.filter { a ->
                q.isBlank() || listOf(a.name, a.code, a.category, a.subtitle, a.details, a.refCode)
                    .any { it.lowercase().contains(q) }
            }
            if (filteredActs.isEmpty()) {
                item {
                    MaintenanceEmptyCard(
                        title = "No Preventive Activities Defined",
                        subtitle = if (rbac.canLoadMaintenanceDefaults && showSampleLoaders) {
                            "Tap + Add Activities (or Load Standard) to configure checklists like Lubrication Oil (Daily) and Machine Spindle (Quarterly)."
                        } else {
                            "Tap + Add Activities to configure checklists like Lubrication Oil (Daily) and Machine Spindle (Quarterly)."
                        }
                    )
                }
            } else {
                itemsIndexed(filteredActs, key = { _, a -> a.id.ifBlank { a.name } }) { idx, act ->
                    val freqs = remember(act) { GvplMaintenanceCatalog.parseFrequencies(act) }
                    GvplCard(modifier = Modifier.testTag("mnt_act_card_$idx")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${act.name}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                if (act.details.isNotBlank()) {
                                    Text(
                                        text = act.details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            AdaptiveRowActions(
                                actions = buildList {
                                    if (canModify) {
                                        add(
                                            ErpRowAction(
                                                id = "edit_act_${act.id}",
                                                label = "Edit Activity",
                                                shortLabel = "Edit",
                                                icon = GvplIcons.EditPen,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.WARNING,
                                                iconOnlyInline = true,
                                                testTag = "mnt_act_edit_$idx",
                                                onClick = { editingActivity = act; showActivityDialog = true }
                                            )
                                        )
                                    }
                                    if (canDelete) {
                                        add(
                                            ErpRowAction(
                                                id = "del_act_${act.id}",
                                                label = "Delete Activity",
                                                shortLabel = "Delete",
                                                icon = GvplIcons.TrashDelete,
                                                group = RowActionGroup.DELETE,
                                                tone = RowActionTone.DANGER,
                                                iconOnlyInline = true,
                                                testTag = "mnt_act_del_$idx",
                                                onClick = { viewModel.deleteRecord("config_masters", act.id, act.name) }
                                            )
                                        )
                                    }
                                },
                                menuTag = "mnt_act_actions_$idx"
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            freqs.forEach { freq ->
                                StatusBadge(freq, BadgeTone.INFO)
                            }
                            if (act.refCode.isNotBlank()) {
                                StatusBadge("Spare: ${act.refCode}", BadgeTone.NEUTRAL)
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB 2: MAINTENANCE PLAN ====================
        if (activeModuleTab == 2) {
            item {
                SectionToolbar(
                    title = "Maintenance Plan",
                    subtitle = "Auto-calculated PM schedule from PM-enabled Machineries x Preventive Activities",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    addButtonLabel = if (canWrite) "Add Plan" else null,
                    onAddClick = if (canWrite) {
                        { showAddManualPlan = true }
                    } else null,
                    onExportCsv = {
                        val rows = duePmRows.mapIndexed { idx, r ->
                            val statusText = when (r.dueStatus) {
                                PmDueStatus.OVERDUE -> "Overdue / Pending"
                                PmDueStatus.DUE_TODAY -> "Due Today"
                                else -> "Upcoming"
                            }
                            listOf((idx + 1).toString(), r.machineName, r.activityName, r.frequency, r.lastMaintenanceDate, r.dueDate, statusText)
                        }
                        PrintAndExportService.exportCsvAndShare(
                            context,
                            "gvpl_maintenance_plan",
                            listOf("#", "Machine", "Activity", "Frequency", "Last Maintenance Date", "Due Date", "Status"),
                            rows
                        )
                    },
                    testTagPrefix = "mnt_plan"
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1.4f)) {
                        MaintenanceSubTabRow(
                            tabs = listOf(
                                "Due (${duePmRows.size})",
                                "Planned (${plannedPmRecords.size})",
                                "Completed (${completedPmRecords.size})"
                            ),
                            selectedIndex = planSubTab,
                            onSelect = { planSubTab = it; selectedDueKeys = emptySet() },
                            testTagPrefix = "mnt_plan_subtab"
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ErpDropdownField(
                        label = "Frequency Filter",
                        selectedValue = frequencyFilter,
                        options = listOf("All Frequency") + GvplMaintenanceCatalog.FREQUENCIES,
                        onSelect = { frequencyFilter = it; selectedDueKeys = emptySet() },
                        modifier = Modifier.weight(1f)
                    )
                    if (planSubTab == 0 && selectedDueKeys.isNotEmpty() && canWrite) {
                        Button(
                            onClick = {
                                val chosen = duePmRows.filter { it.key in selectedDueKeys }
                                if (chosen.isNotEmpty()) schedulingRows = chosen
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mnt_bulk_schedule_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Icon(GvplIcons.AttendanceLog, contentDescription = "Bulk schedule", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bulk Schedule (${selectedDueKeys.size})")
                        }
                    }
                }
            }

            if (planSubTab == 0) {
                val filteredDue = duePmRows.filter { r ->
                    q.isBlank() || listOf(r.machineName, r.machineCode, r.activityName, r.frequency, r.dueDate)
                        .any { it.lowercase().contains(q) }
                }
                if (filteredDue.isEmpty()) {
                    item {
                        MaintenanceEmptyCard(
                            title = "No Due Preventive Maintenance",
                            subtitle = "Ensure Machineries have 'Preventive Maintenance Required = Yes' and Preventive Activities are added."
                        )
                    }
                } else {
                    itemsIndexed(filteredDue, key = { _, r -> r.key }) { idx, row ->
                        val checked = row.key in selectedDueKeys
                        GvplCard(
                            borderColor = when (row.dueStatus) {
                                PmDueStatus.OVERDUE -> t.dangerBorder
                                PmDueStatus.DUE_TODAY -> t.warningBorder
                                else -> t.border
                            },
                            modifier = Modifier.testTag("mnt_due_card_$idx")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedDueKeys = if (isChecked) selectedDueKeys + row.key else selectedDueKeys - row.key
                                    },
                                    modifier = Modifier.testTag("mnt_due_chk_$idx")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${row.machineName}${if (row.machineCode.isNotBlank()) " (${row.machineCode})" else ""}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = "${row.activityName} • ${row.frequency}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            text = "Last: ${row.lastMaintenanceDate}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textMeta
                                        )
                                        Text(
                                            text = "Due: ${row.dueDate}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = when (row.dueStatus) {
                                                PmDueStatus.OVERDUE -> t.dangerInk
                                                PmDueStatus.DUE_TODAY -> t.warningInk
                                                else -> t.textPrimary
                                            }
                                        )
                                    }
                                }
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusBadge(
                                        label = when (row.dueStatus) {
                                            PmDueStatus.OVERDUE -> "Overdue"
                                            PmDueStatus.DUE_TODAY -> "Due Today"
                                            else -> "Upcoming"
                                        },
                                        tone = when (row.dueStatus) {
                                            PmDueStatus.OVERDUE -> BadgeTone.DANGER
                                            PmDueStatus.DUE_TODAY -> BadgeTone.WARNING
                                            else -> BadgeTone.INFO
                                        }
                                    )
                                    if (canWrite) {
                                        Button(
                                            onClick = { schedulingRows = listOf(row) },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("mnt_due_sched_$idx"),
                                            shape = RoundedCornerShape(6.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                        ) {
                                            Text("Schedule", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val list = (if (planSubTab == 1) plannedPmRecords else completedPmRecords).filter { r ->
                    q.isBlank() || listOf(r.logNo, r.machineName, r.activityName, r.frequency, r.scheduleDate, r.assignedTo)
                        .any { it.lowercase().contains(q) }
                }
                if (list.isEmpty()) {
                    item {
                        MaintenanceEmptyCard(
                            title = if (planSubTab == 1) "No Planned PM Tasks" else "No Completed PM History",
                            subtitle = if (planSubTab == 1) "Schedule due tasks from the Due tab to send them to Production Request." else "Accepted preventive tasks will appear here."
                        )
                    }
                } else {
                    itemsIndexed(list, key = { _, r -> r.id.ifBlank { r.logNo } }) { idx, rec ->
                        val stage = GvplMaintenanceCatalog.effectiveWorkflowStage(rec)
                        GvplCard(modifier = Modifier.testTag("mnt_pm_card_$idx")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${rec.machineName} — ${rec.activityName}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = "${rec.logNo} • ${rec.frequency} • Schedule: ${rec.scheduleDate.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Text(
                                        text = "Last: ${rec.lastMaintenanceDate.ifBlank { "-" }} • Due: ${rec.dueDate.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta
                                    )
                                }
                                StatusBadge(
                                    label = stage,
                                    tone = if (stage == "COMPLETED") BadgeTone.SUCCESS else BadgeTone.INFO
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val html = PrintAndExportService.buildBreakdownSlipHtml(company, rec)
                                        PrintAndExportService.printHtmlDocument(context, "GVPL_${rec.logNo}", html)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(GvplIcons.PrintDoc, contentDescription = "Print PM sheet", modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Print Sheet", style = MaterialTheme.typography.labelSmall)
                                }
                                if (stage != "COMPLETED") {
                                    OutlinedButton(
                                        onClick = {
                                            activeModuleTab = 3
                                            prodReqSubTab = when (stage) {
                                                "HANDOVER" -> 1
                                                "ACCEPTANCE" -> 2
                                                else -> 0
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Open in Production Request", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB 3: PRODUCTION REQUEST (3-STAGE HANDOVER) ====================
        if (activeModuleTab == 3) {
            item {
                SectionToolbar(
                    title = "Production Request",
                    subtitle = "3-step machine handover workflow: Plan Request -> Handover Request -> Acceptance",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    testTagPrefix = "mnt_prodreq"
                )
            }
            item {
                MaintenanceSubTabRow(
                    tabs = listOf(
                        "Plan Request (${planRequestRecords.size})",
                        "Handover Request (${handoverRequestRecords.size})",
                        "Acceptance (${acceptanceRecords.size})"
                    ),
                    selectedIndex = prodReqSubTab,
                    onSelect = { prodReqSubTab = it },
                    testTagPrefix = "mnt_prodreq_subtab"
                )
            }
            val stageList = when (prodReqSubTab) {
                0 -> planRequestRecords
                1 -> handoverRequestRecords
                else -> acceptanceRecords
            }.filter { r ->
                q.isBlank() || listOf(r.logNo, r.machineName, r.activityName, r.frequency, r.scheduleDate, r.assignedTo)
                    .any { it.lowercase().contains(q) }
            }
            if (stageList.isEmpty()) {
                item {
                    MaintenanceEmptyCard(
                        title = when (prodReqSubTab) {
                            0 -> "No Pending Plan Requests"
                            1 -> "No Machines Under Maintenance Handover"
                            else -> "No Machines Awaiting Production Acceptance"
                        },
                        subtitle = "Schedule preventive tasks from Maintenance Plan to start the shop-floor handover loop."
                    )
                }
            } else {
                itemsIndexed(stageList, key = { _, r -> r.id.ifBlank { r.logNo } }) { idx, rec ->
                    GvplCard(modifier = Modifier.testTag("mnt_prodreq_card_$idx")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${rec.machineName}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "${rec.activityName} • ${rec.frequency}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            StatusBadge(
                                label = when (prodReqSubTab) {
                                    0 -> "PLAN REQUEST"
                                    1 -> "IN MAINTENANCE"
                                    else -> "READY TO ACCEPT"
                                },
                                tone = when (prodReqSubTab) {
                                    0 -> BadgeTone.WARNING
                                    1 -> BadgeTone.INFO
                                    else -> BadgeTone.SUCCESS
                                }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Last: ${rec.lastMaintenanceDate.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            Text("Due: ${rec.dueDate.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            Text("Scheduled: ${rec.scheduleDate.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.accentPrimary)
                            if (rec.assignedTo.isNotBlank()) {
                                Text("Tech: ${rec.assignedTo}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            }
                        }
                        if (rec.actionTaken.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Work Notes: ${rec.actionTaken}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = t.border)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (canModify) {
                                when (prodReqSubTab) {
                                    0 -> Button(
                                        onClick = {
                                            viewModel.saveMachineDowntime(
                                                rec.copy(
                                                    workflowStage = "HANDOVER",
                                                    status = "IN_REPAIR",
                                                    startTime = rec.startTime.ifBlank { GvplMaintenanceCatalog.nowTimestampDisplay() }
                                                )
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("mnt_handover_approve_$idx"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = "Approve handover", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Approve & Handover Machine")
                                    }
                                    1 -> Button(
                                        onClick = { handoverCompletingRecord = rec },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("mnt_handover_complete_$idx"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                                    ) {
                                        Icon(GvplIcons.WrenchMaintenance, contentDescription = "Complete PM work", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Complete Work & Log Spares")
                                    }
                                    else -> Button(
                                        onClick = {
                                            val todayDmy = GvplMaintenanceCatalog.todayDmy()
                                            val nextDue = GvplMaintenanceCatalog.computeNextDueDate(todayDmy, rec.frequency)
                                            viewModel.saveMachineDowntime(
                                                rec.copy(
                                                    workflowStage = "COMPLETED",
                                                    status = "RESOLVED",
                                                    lastMaintenanceDate = todayDmy,
                                                    dueDate = nextDue
                                                )
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("mnt_accept_close_$idx"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                    ) {
                                        Icon(GvplIcons.Check, contentDescription = "Accept machine", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Accept Machine & Close PM")
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val html = PrintAndExportService.buildBreakdownSlipHtml(company, rec)
                                    PrintAndExportService.printHtmlDocument(context, "GVPL_${rec.logNo}", html)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = "Print", modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Print")
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB 4: MAINTENANCE REPORTS & PRINTOUTS ====================
        if (activeModuleTab == 4) {
            item {
                val (reportTitle, headers, rows) = remember(reportSubTab, machineSummaries, allDowntime, breakdowns) {
                    when (reportSubTab) {
                        0 -> Triple(
                            "Machine Report",
                            listOf("#", "Code", "Machine", "Process", "PM Req", "Open BD", "Total BD", "Downtime (m)", "Done PM", "Due PM", "Next Due"),
                            machineSummaries.mapIndexed { i, m ->
                                listOf(
                                    (i + 1).toString(), m.machineCode, m.machineName, m.processStage,
                                    if (m.pmRequired) "Yes" else "No", m.openBreakdowns.toString(),
                                    m.totalBreakdowns.toString(), m.totalDowntimeMinutes.toString(),
                                    m.completedPmCount.toString(), m.duePmCount.toString(), m.nextDueDate
                                )
                            }
                        )
                        1 -> Triple(
                            "Maintenance Log Book",
                            listOf("#", "Ref No", "Type", "Date", "Machine", "Activity / Reason", "Downtime (m)", "Technician", "Status"),
                            allDowntime.mapIndexed { i, r ->
                                val isPm = GvplMaintenanceCatalog.effectiveRecordType(r) == "PM_PLAN"
                                listOf(
                                    (i + 1).toString(), r.logNo, if (isPm) "PM" else "Breakdown", r.logDate,
                                    r.machineName, if (isPm) r.activityName else r.idleReason.ifBlank { r.category },
                                    r.downtimeMinutes.toString(), r.assignedTo.ifBlank { r.reportedBy },
                                    if (isPm) GvplMaintenanceCatalog.effectiveWorkflowStage(r) else r.status
                                )
                            }
                        )
                        else -> Triple(
                            "Breakdown Maintenance Register",
                            listOf("#", "Ref No", "Breakdown Time", "End Time", "PRC No", "Machine", "Idle Reason", "Downtime (m)", "Action Taken", "Status"),
                            breakdowns.mapIndexed { i, r ->
                                listOf(
                                    (i + 1).toString(), r.logNo, r.startTime, r.endTime, r.prcNo,
                                    r.machineName, r.idleReason.ifBlank { r.category },
                                    r.downtimeMinutes.toString(), r.actionTaken.ifBlank { r.remark }, r.status
                                )
                            }
                        )
                    }
                }
                SectionToolbar(
                    title = reportTitle,
                    subtitle = "Official GVPL ISO-ready Maintenance Registers with CSV export & letterhead PDF print",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    extraActionLabel = "Print PDF",
                    extraActionIcon = GvplIcons.PrintDoc,
                    onExtraAction = {
                        val html = PrintAndExportService.buildMaintenanceReportHtml(
                            company = company,
                            reportTitle = reportTitle,
                            subtitle = "FY ${company.financialYear} • Ghanshyam Valves Pvt. Ltd.",
                            headers = headers,
                            rows = rows
                        )
                        PrintAndExportService.printHtmlDocument(context, "GVPL_${reportTitle.replace(" ", "_")}", html)
                    },
                    onExportCsv = {
                        PrintAndExportService.exportCsvAndShare(
                            context,
                            "gvpl_${reportTitle.lowercase().replace(" ", "_")}",
                            headers,
                            rows
                        )
                    },
                    testTagPrefix = "mnt_rpt"
                )
            }
            item {
                MaintenanceSubTabRow(
                    tabs = listOf("Machine Report", "Log Book", "Breakdown Register"),
                    selectedIndex = reportSubTab,
                    onSelect = { reportSubTab = it },
                    testTagPrefix = "mnt_rpt_subtab"
                )
            }

            if (reportSubTab == 0) {
                val filteredMs = machineSummaries.filter { m ->
                    q.isBlank() || m.machineName.lowercase().contains(q) || m.machineCode.lowercase().contains(q) || m.processStage.lowercase().contains(q)
                }
                if (filteredMs.isEmpty()) {
                    item { MaintenanceEmptyCard("No Machineries Registered", "Add machines in Item Master -> Machineries or via + Add Machine.") }
                } else {
                    itemsIndexed(filteredMs, key = { _, m -> "${m.machineCode}_${m.machineName}" }) { idx, m ->
                        GvplCard(modifier = Modifier.testTag("mnt_rpt_mc_$idx")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${m.machineName} (${m.machineCode})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                                    Text("Process: ${m.processStage} • PM Required: ${if (m.pmRequired) "Yes" else "No"}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                                }
                                StatusBadge(
                                    label = if (m.openBreakdowns > 0) "${m.openBreakdowns} Down" else "Healthy",
                                    tone = if (m.openBreakdowns > 0) BadgeTone.DANGER else BadgeTone.SUCCESS
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Breakdowns: ${m.totalBreakdowns}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                Text("Downtime: ${m.totalDowntimeMinutes} min", style = MaterialTheme.typography.labelSmall, color = t.warningInk)
                                Text("PM Done: ${m.completedPmCount}", style = MaterialTheme.typography.labelSmall, color = t.successInk)
                                Text("Due PM: ${m.duePmCount} (Next: ${m.nextDueDate})", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                            }
                        }
                    }
                }
            } else {
                val rptRecords = (if (reportSubTab == 1) allDowntime else breakdowns).filter { r ->
                    q.isBlank() || listOf(r.logNo, r.machineName, r.activityName, r.idleReason, r.prcNo, r.status)
                        .any { it.lowercase().contains(q) }
                }
                if (rptRecords.isEmpty()) {
                    item { MaintenanceEmptyCard("No Register Entries", "Maintenance logs will populate automatically as records are created.") }
                } else {
                    itemsIndexed(rptRecords, key = { _, r -> r.id.ifBlank { r.logNo } }) { idx, r ->
                        val isPm = GvplMaintenanceCatalog.effectiveRecordType(r) == "PM_PLAN"
                        GvplCard(modifier = Modifier.testTag("mnt_rpt_row_$idx")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.logNo} • ${r.machineName}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                                    Text(
                                        text = if (isPm) "PM: ${r.activityName} (${r.frequency})" else "BD: ${r.idleReason.ifBlank { r.category }} • ${r.downtimeMinutes} min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                                StatusBadge(if (isPm) GvplMaintenanceCatalog.effectiveWorkflowStage(r) else r.status)
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB 5: MACHINE OEE ANALYTICS ====================
        if (activeModuleTab == 5) {
            val filteredOee = oeeRows.filter { row ->
                q.isBlank() || row.machineName.lowercase().contains(q) || row.department.lowercase().contains(q)
            }
            val avgOee = if (oeeRows.isNotEmpty()) oeeRows.map { it.oeePct }.average() else 0.0
            val totalDowntimeMin = oeeRows.sumOf { it.downtimeMin }
            val totalSpareCost = oeeRows.sumOf { it.spareCostTotal }
            val totalBreakdowns = oeeRows.sumOf { it.breakdownCount }

            item {
                SectionToolbar(
                    title = "Machine OEE % Analytics",
                    subtitle = "Availability x Performance x Quality computed live from Breakdowns & Process Logs",
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onExportCsv = {
                        PrintAndExportService.exportCsvAndShare(
                            context,
                            "gvpl_machine_oee_analytics",
                            listOf("Machine", "Department", "Availability %", "Performance %", "Quality %", "OEE %", "Downtime Min", "Breakdowns", "Produced Qty", "Rejected Qty", "Spare Cost INR"),
                            filteredOee.map { r ->
                                listOf(
                                    r.machineName,
                                    r.department,
                                    ErpFormatters.pct(r.availabilityPct),
                                    ErpFormatters.pct(r.performancePct),
                                    ErpFormatters.pct(r.qualityPct),
                                    ErpFormatters.pct(r.oeePct),
                                    r.downtimeMin.toString(),
                                    r.breakdownCount.toString(),
                                    ErpFormatters.qty(r.producedQty),
                                    ErpFormatters.qty(r.rejectedQty),
                                    String.format(java.util.Locale.US, "%.2f", r.spareCostTotal)
                                )
                            }
                        )
                    },
                    testTagPrefix = "mnt_oee"
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        title = "Plant Avg OEE",
                        value = ErpFormatters.pct(avgOee),
                        subtitle = "${oeeRows.size} machines analyzed",
                        icon = GvplIcons.ValveProcess,
                        accentColor = if (avgOee >= 75.0) t.successInk else t.warningInk,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        title = "Spare Parts Cost",
                        value = ErpFormatters.inrCompact(totalSpareCost),
                        subtitle = "$totalBreakdowns BDs • $totalDowntimeMin min",
                        icon = GvplIcons.WrenchMaintenance,
                        accentColor = if (totalDowntimeMin > 0) t.dangerInk else t.accentPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (filteredOee.isEmpty()) {
                item {
                    MaintenanceEmptyCard(
                        title = "No Machines Found",
                        subtitle = "Add machines in Configuration or log shop-floor jobs to track live Machine OEE %."
                    )
                }
            } else {
                itemsIndexed(filteredOee, key = { _, r -> r.machineName }) { idx, row ->
                    val oeeTone = when {
                        row.oeePct >= 80.0 -> BadgeTone.SUCCESS
                        row.oeePct >= 65.0 -> BadgeTone.WARNING
                        else -> BadgeTone.DANGER
                    }
                    GvplCard(modifier = Modifier.testTag("mnt_oee_card_$idx")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.machineName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "${row.department} • Plan: ${row.plannedMin} min • Down: ${row.downtimeMin} min (${row.breakdownCount} BDs)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            StatusBadge(label = "OEE ${ErpFormatters.pct(row.oeePct)}", tone = oeeTone)
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Availability: ${ErpFormatters.pct(row.availabilityPct)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.accentPrimary)
                            Text("Performance: ${ErpFormatters.pct(row.performancePct)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.textPrimary)
                            Text("Quality: ${ErpFormatters.pct(row.qualityPct)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.successInk)
                            Text("Prod: ${ErpFormatters.qty(row.producedQty)} / Rej: ${ErpFormatters.qty(row.rejectedQty)}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            Text("Spares: ${ErpFormatters.inrCompact(row.spareCostTotal)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.warningInk)
                        }
                    }
                }
            }
        }
    }

    // ==================== DIALOGS ====================
    if (showBreakdownDialog) {
        AddEditBreakdownDialog(
            initial = editingBreakdown,
            existingRecords = allDowntime,
            machines = machines,
            idleReasons = idleReasons,
            prcs = allPrcs,
            employees = allEmployees,
            vendors = vendors,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            reportedByDefault = session.member?.displayName?.ifBlank { "Maintenance" } ?: "Maintenance",
            onSaveConfig = { viewModel.saveConfigMaster(it) },
            onSaveItem = { viewModel.saveItem(it) },
            onSaveParty = { viewModel.saveParty(it) },
            onSave = { viewModel.saveMachineDowntime(it) },
            onDismiss = { showBreakdownDialog = false; editingBreakdown = null }
        )
    }

    resolvingBreakdown?.let { target ->
        ResolveBreakdownDialog(
            record = target,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            allStoreTxns = allStoreTxns,
            allPurchaseDocs = allPurchaseDocs,
            canWriteStore = canWriteStore,
            canWritePurchase = canWritePurchase,
            onSaveConfig = { viewModel.saveConfigMaster(it) },
            onSaveItem = { viewModel.saveItem(it) },
            onSaveParty = { viewModel.saveParty(it) },
            onResolve = { updated, spares ->
                viewModel.saveMachineDowntime(updated) {
                    if (spares.any { !it.synced && it.syncedDocNo.isBlank() && it.source != "EXISTING" }) {
                        syncSparesToStoreOrPurchase(updated, spares)
                    }
                }
            },
            onDismiss = { resolvingBreakdown = null }
        )
    }

    if (showActivityDialog) {
        PreventiveActivityDialog(
            initial = editingActivity,
            existingActivities = activities,
            allItems = allItems,
            onSave = { viewModel.saveConfigMaster(it) },
            onDismiss = { showActivityDialog = false; editingActivity = null }
        )
    }

    schedulingRows?.let { rows ->
        SchedulePmDialog(
            rows = rows,
            existingRecords = allDowntime,
            employees = allEmployees,
            vendors = vendors,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            onSaveConfig = { viewModel.saveConfigMaster(it) },
            onSaveItem = { viewModel.saveItem(it) },
            onSaveParty = { viewModel.saveParty(it) },
            onConfirmSchedule = { schedDate, tech, vendor, remark ->
                viewModel.bulkSchedulePmPlans(rows, schedDate, tech, vendor, remark)
                selectedDueKeys = emptySet()
            },
            onDismiss = { schedulingRows = null }
        )
    }

    if (showAddManualPlan) {
        AddManualPmPlanDialog(
            machines = machines,
            activities = activities,
            existingRecords = allDowntime,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            reportedByDefault = session.member?.displayName?.ifBlank { "Maintenance" } ?: "Maintenance",
            onSaveConfig = { viewModel.saveConfigMaster(it) },
            onSaveItem = { viewModel.saveItem(it) },
            onSaveParty = { viewModel.saveParty(it) },
            onSave = { viewModel.saveMachineDowntime(it) },
            onDismiss = { showAddManualPlan = false }
        )
    }

    handoverCompletingRecord?.let { target ->
        HandoverWorkCompleteDialog(
            record = target,
            allConfigs = allConfigs,
            allItems = allItems,
            allParties = allParties,
            allStoreTxns = allStoreTxns,
            allPurchaseDocs = allPurchaseDocs,
            canWriteStore = canWriteStore,
            canWritePurchase = canWritePurchase,
            onSaveConfig = { viewModel.saveConfigMaster(it) },
            onSaveItem = { viewModel.saveItem(it) },
            onSaveParty = { viewModel.saveParty(it) },
            onCompleteWork = { updated, spares ->
                viewModel.saveMachineDowntime(updated) {
                    if (spares.any { !it.synced && it.syncedDocNo.isBlank() && it.source != "EXISTING" }) {
                        syncSparesToStoreOrPurchase(updated, spares)
                    }
                }
            },
            onDismiss = { handoverCompletingRecord = null }
        )
    }

    issuingSpareFor?.let { target ->
        val spareChoices = remember(allItems) {
            allItems.filter { it.itemType != "PRODUCT_GROUP" }.sortedBy { it.itemName.lowercase() }
        }
        var selectedItemName by remember(target.id) { mutableStateOf(spareChoices.firstOrNull()?.itemName ?: "") }
        var qtyStr by remember(target.id) { mutableStateOf("1") }
        var quickIssueError by remember(target.id) { mutableStateOf<String?>(null) }
        val selectedItem: ItemRecord? = remember(selectedItemName, spareChoices) {
            spareChoices.firstOrNull { it.itemName.equals(selectedItemName, true) }
        }
        val parsedQty = qtyStr.toDoubleOrNull() ?: 0.0
        val stockInsufficient = selectedItem != null && parsedQty > selectedItem.stockQty + MaintenanceValidation.EPS
        AlertDialog(
            onDismissRequest = { issuingSpareFor = null },
            containerColor = t.cardSurface,
            title = {
                Text(
                    text = "Issue Store Spare — ${target.machineName}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MaintenanceDialogErrorBanner(quickIssueError)
                    if (!canWriteStore) {
                        MaintenanceDialogErrorBanner("Access Denied: Store Write permission is required to deduct Store stock.")
                    }
                    Text(
                        text = "Auto-deducts Store stock, logs Store Issue (MI/...), and adds spare cost to ${target.logNo}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    ErpDropdownField(
                        label = "Select Spare / Store Item",
                        selectedValue = selectedItemName,
                        options = spareChoices.map { it.itemName },
                        onSelect = { selectedItemName = it; quickIssueError = null },
                        modifier = Modifier.testTag("mnt_issue_spare_item_dd")
                    )
                    if (selectedItem != null) {
                        Text(
                            text = "Available Stock: ${ErpFormatters.qty(selectedItem.stockQty)} ${selectedItem.uom.ifBlank { "NOS" }} • Std Rate: INR ${String.format(java.util.Locale.US, "%.2f", selectedItem.price)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stockInsufficient) t.dangerInk else t.accentPrimary
                        )
                    }
                    OutlinedTextField(
                        value = qtyStr,
                        onValueChange = { qtyStr = it; quickIssueError = null },
                        label = { Text("Issue Quantity") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mnt_issue_spare_qty_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = qtyStr.toDoubleOrNull() ?: 0.0
                        val item = selectedItem
                        val check = MaintenanceValidation.validateQuickIssueSpare(
                            record = target,
                            item = item,
                            qty = qty,
                            canModifyMaintenance = canModify,
                            canWriteStore = canWriteStore
                        )
                        if (!check.valid) {
                            quickIssueError = check.errors.first()
                            return@Button
                        }
                        viewModel.consumeSpareForBreakdown(target, item!!, qty)
                        issuingSpareFor = null
                    },
                    enabled = canWriteStore && selectedItem != null && parsedQty > 0.0 && !stockInsufficient,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("mnt_issue_spare_confirm_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text("Issue & Deduct Stock")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { issuingSpareFor = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MaintenanceSubTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val active = selectedIndex == idx
            Surface(
                onClick = { onSelect(idx) },
                shape = RoundedCornerShape(6.dp),
                color = if (active) t.accentContainer else t.cardSurface,
                border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_$idx")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (active) t.accentPrimary else t.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MaintenanceEmptyCard(title: String, subtitle: String) {
    val t = LocalGvplTheme.current
    GvplCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = GvplIcons.WrenchMaintenance,
                contentDescription = null,
                tint = t.textMeta,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = t.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
    }
}
