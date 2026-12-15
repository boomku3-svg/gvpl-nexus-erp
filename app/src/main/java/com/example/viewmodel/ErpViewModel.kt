package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccessStatus
import com.example.data.AgentAction
import com.example.data.AiKeyPreference
import com.example.data.AiSettingsRepository
import com.example.data.AiSettingsState
import com.example.data.AiTestResult
import com.example.data.AlertSeverity
import com.example.data.AuditLogRecord
import com.example.data.AutoFixUndoEntry
import com.example.data.CloudStorageManager
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.CustomFirebaseConfig
import com.example.data.DeleteBlockerState
import com.example.data.DiagnosticIssue
import com.example.data.DiagnosticPatch
import com.example.data.DispatchRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpDiagnostics
import com.example.data.ErpRepository
import com.example.data.ErpSmartAlert
import com.example.data.StorageTransferProgress
import com.example.data.StorageUsageReport
import com.example.data.FinancialYearHelper
import com.example.data.GvplPurchaseCatalog
import com.example.data.GvplUserCatalog
import com.example.data.IndentPrefillDraft
import com.example.data.ItemCountersSync
import com.example.data.ItemRecord
import com.example.data.LegacyFeatureFlags
import com.example.data.MachineDowntimeRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.QcRecord
import com.example.data.ReferentialIntegrity
import com.example.data.ResolvedAiCredentials
import com.example.data.ReturnJumpContext
import com.example.data.SalesDocRecord
import com.example.data.ScreenContextBuilder
import com.example.data.ScreenContextSnapshot
import com.example.data.ScreenCopilotLanguage
import com.example.data.ScreenCopilotMessage
import com.example.data.SharedAiConfig
import com.example.data.ShiftAttendanceRecord
import com.example.data.StoreCatalog
import com.example.data.StoreTxnRecord
import com.example.data.TeamMessageRecord
import com.example.data.WorkspaceIntegritySnapshot
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceMeta
import com.example.data.WorkspaceSession
import com.example.data.toCreateMap
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StageWorkload(
    val stageName: String,
    val pendingQc: Double,
    val pendingQty: Double,
    val stockQty: Double,
    val prcCount: Int
)

data class DashboardKpis(
    val totalOrders: Int = 0,
    val orderAvgValue: Double = 0.0,
    val conversionRatePct: Double = 0.0,
    val delayDispatchCount: Int = 0,
    val inventoryValue: Double = 0.0,
    val demandVsInventoryPct: Double = 0.0,
    val oeePct: Double = 0.0,
    val defectRatePct: Double = 0.0,
    val totalPendingOutsource: Double = 0.0,
    val monthlyOrderValues: List<Pair<String, Double>> = emptyList(),
    val stageWorkloads: List<StageWorkload> = emptyList()
)

data class AiChatMessage(
    val isUser: Boolean,
    val content: String,
    val timestamp: String,
    val actions: List<AgentAction> = emptyList(),
    val modelUsed: String = ""
)

class ErpViewModel(
    private val repository: ErpRepository,
    private val aiRepository: AiSettingsRepository
) : ViewModel() {

    private val _session = MutableStateFlow(WorkspaceSession(status = AccessStatus.LOADING))
    val session: StateFlow<WorkspaceSession> = _session.asStateFlow()

    private val _activeDestination = MutableStateFlow(ErpDestination.DASHBOARD)
    val activeDestination: StateFlow<ErpDestination> = _activeDestination.asStateFlow()

    private val _globalSearch = MutableStateFlow("")
    val globalSearch: StateFlow<String> = _globalSearch.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isSeeding = MutableStateFlow(false)
    val isSeeding: StateFlow<Boolean> = _isSeeding.asStateFlow()

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError: StateFlow<String?> = _streamError.asStateFlow()

    // Live Firestore streams (only subscribed after authorization via UI mounting)
    private fun <T> Flow<List<T>>.safeListState(): StateFlow<List<T>> = this
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            _streamError.value = (fsError ?: error).localizedMessage ?: "Cloud sync error"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val workspaceMeta: StateFlow<WorkspaceMeta?> = repository.observeWorkspaceMeta()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val sharedAiConfig: StateFlow<SharedAiConfig?> = repository.observeSharedAiConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val legacyFlags: StateFlow<LegacyFeatureFlags> = sharedAiConfig
        .let { flow ->
            combine(flow, _session) { cfg, _ -> cfg?.legacyFeatureFlags ?: LegacyFeatureFlags() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LegacyFeatureFlags())
        }

    private val _selectedFinancialYear = MutableStateFlow(FinancialYearHelper.computeIndianFy())
    val selectedFinancialYear: StateFlow<String> = _selectedFinancialYear.asStateFlow()
    private var fyUserSelected = false
    private var autoRolledTargetFy: String? = null

    val companyInfoList: StateFlow<List<CompanyInfo>> = repository.observeCompanyInfo().safeListState()
    val configMasters: StateFlow<List<ConfigMasterRecord>> = repository.observeConfigMasters().safeListState()
    val employees: StateFlow<List<EmployeeRecord>> = repository.observeEmployees().safeListState()
    val members: StateFlow<List<WorkspaceMember>> = repository.observeMembers().safeListState()
    val parties: StateFlow<List<PartyRecord>> = repository.observeParties().safeListState()
    val items: StateFlow<List<ItemRecord>> = repository.observeItems().safeListState()

    // Unfiltered transactional streams (used for FY discovery, numbering, referential integrity & Auto-Fix)
    val allPurchaseDocs: StateFlow<List<PurchaseDocRecord>> = repository.observePurchaseDocs().safeListState()
    val allStoreTxns: StateFlow<List<StoreTxnRecord>> = repository.observeStoreTxns().safeListState()
    val allPrcs: StateFlow<List<PrcRecord>> = repository.observePrcs().safeListState()
    val allProcessLogs: StateFlow<List<ProcessLogRecord>> = repository.observeProcessLogs().safeListState()
    val allOutsourceChallans: StateFlow<List<OutsourceChallanRecord>> = repository.observeOutsourceChallans().safeListState()
    val allQcRecords: StateFlow<List<QcRecord>> = repository.observeQcRecords().safeListState()
    val allSalesDocs: StateFlow<List<SalesDocRecord>> = repository.observeSalesDocs().safeListState()
    val allDispatches: StateFlow<List<DispatchRecord>> = repository.observeDispatches().safeListState()
    val allShiftAttendance: StateFlow<List<ShiftAttendanceRecord>> = repository.observeShiftAttendance().safeListState()
    val allMachineDowntime: StateFlow<List<MachineDowntimeRecord>> = repository.observeMachineDowntime().safeListState()
    val auditLogs: StateFlow<List<AuditLogRecord>> = repository.observeAuditLogs().safeListState()
    val teamMessages: StateFlow<List<TeamMessageRecord>> = repository.observeTeamMessages().safeListState()

    private fun <T> Flow<List<T>>.filterByFy(
        docNoOf: (T) -> String?,
        dateOf: (T) -> String?,
        keepPredicate: (T) -> Boolean = { false }
    ): StateFlow<List<T>> = combine(this, selectedFinancialYear, legacyFlags) { list, fy, flags ->
        if (flags.legacyAllYearsUnfiltered) list
        else list.filter { keepPredicate(it) || FinancialYearHelper.belongsToFy(fy, docNoOf(it), dateOf(it)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Financial Year scoped transactional views (Masters & live stockQty remain persistent across all years)
    val purchaseDocs: StateFlow<List<PurchaseDocRecord>> = allPurchaseDocs.filterByFy({ it.docNo }, { it.docDate })
    val storeTxns: StateFlow<List<StoreTxnRecord>> = allStoreTxns.filterByFy(
        docNoOf = { it.docNo },
        dateOf = { it.txnDate },
        keepPredicate = { it.txnType == "STORE_LOCATION" }
    )
    val prcs: StateFlow<List<PrcRecord>> = allPrcs.filterByFy({ it.prcNo }, { it.prcDate })
    val processLogs: StateFlow<List<ProcessLogRecord>> = allProcessLogs.filterByFy({ it.prcNo }, { it.logDate })
    val outsourceChallans: StateFlow<List<OutsourceChallanRecord>> = allOutsourceChallans.filterByFy({ it.challanNo }, { it.challanDate })
    val qcRecords: StateFlow<List<QcRecord>> = allQcRecords.filterByFy({ it.reportNo }, { it.inspectionDate })
    val salesDocs: StateFlow<List<SalesDocRecord>> = allSalesDocs.filterByFy({ it.docNo }, { it.docDate })
    val dispatches: StateFlow<List<DispatchRecord>> = allDispatches.filterByFy({ it.dispatchNo }, { it.dispatchDate })
    val shiftAttendance: StateFlow<List<ShiftAttendanceRecord>> = allShiftAttendance.filterByFy({ null }, { it.attendanceDate })
    val machineDowntime: StateFlow<List<MachineDowntimeRecord>> = allMachineDowntime.filterByFy({ it.logNo }, { it.logDate })

    val availableFinancialYears: StateFlow<List<String>> = combine(
        combine(workspaceMeta, allPurchaseDocs, allPrcs, allStoreTxns, allOutsourceChallans) { ws, pos, prcList, txns, vcs ->
            listOf<Any?>(ws, pos, prcList, txns, vcs)
        },
        combine(allSalesDocs, allDispatches, allQcRecords, allMachineDowntime, allShiftAttendance) { sls, dsp, qc, mnt, att ->
            listOf<Any>(sls, dsp, qc, mnt, att)
        }
    ) { left, right ->
        @Suppress("UNCHECKED_CAST")
        val ws = left[0] as? WorkspaceMeta
        @Suppress("UNCHECKED_CAST")
        val pos = left[1] as List<PurchaseDocRecord>
        @Suppress("UNCHECKED_CAST")
        val prcList = left[2] as List<PrcRecord>
        @Suppress("UNCHECKED_CAST")
        val txns = left[3] as List<StoreTxnRecord>
        @Suppress("UNCHECKED_CAST")
        val vcs = left[4] as List<OutsourceChallanRecord>
        @Suppress("UNCHECKED_CAST")
        val sls = right[0] as List<SalesDocRecord>
        @Suppress("UNCHECKED_CAST")
        val dsp = right[1] as List<DispatchRecord>
        @Suppress("UNCHECKED_CAST")
        val qc = right[2] as List<QcRecord>
        @Suppress("UNCHECKED_CAST")
        val mnt = right[3] as List<MachineDowntimeRecord>
        @Suppress("UNCHECKED_CAST")
        val att = right[4] as List<ShiftAttendanceRecord>

        val pairs = buildList {
            pos.forEach { add(it.docNo to it.docDate) }
            prcList.forEach { add(it.prcNo to it.prcDate) }
            txns.filter { it.txnType != "STORE_LOCATION" }.forEach { add(it.docNo to it.txnDate) }
            vcs.forEach { add(it.challanNo to it.challanDate) }
            sls.forEach { add(it.docNo to it.docDate) }
            dsp.forEach { add(it.dispatchNo to it.dispatchDate) }
            qc.forEach { add(it.reportNo to it.inspectionDate) }
            mnt.forEach { add(it.logNo to it.logDate) }
            att.forEach { add(null to it.attendanceDate) }
        }
        FinancialYearHelper.buildAvailableFys(pairs, ws?.financialYear)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ErpConstants.FINANCIAL_YEARS)

    val smartAlerts: StateFlow<List<ErpSmartAlert>> = combine(
        combine(items, prcs, qcRecords, configMasters) { i, p, q, cfg -> listOf<Any>(i, p, q, cfg) },
        combine(outsourceChallans, dispatches, machineDowntime, members, salesDocs) { vc, d, m, mem, sls ->
            listOf<Any>(vc, d, m, mem, sls)
        }
    ) { left, right ->
        @Suppress("UNCHECKED_CAST")
        val itemList = left[0] as List<ItemRecord>
        @Suppress("UNCHECKED_CAST")
        val prcList = left[1] as List<PrcRecord>
        @Suppress("UNCHECKED_CAST")
        val qcList = left[2] as List<QcRecord>
        @Suppress("UNCHECKED_CAST")
        val cfgList = left[3] as List<ConfigMasterRecord>
        @Suppress("UNCHECKED_CAST")
        val vcList = right[0] as List<OutsourceChallanRecord>
        @Suppress("UNCHECKED_CAST")
        val dispatchList = right[1] as List<DispatchRecord>
        @Suppress("UNCHECKED_CAST")
        val downtimeList = right[2] as List<MachineDowntimeRecord>
        @Suppress("UNCHECKED_CAST")
        val memberList = right[3] as List<WorkspaceMember>
        @Suppress("UNCHECKED_CAST")
        val salesList = right[4] as List<SalesDocRecord>

        val alerts = mutableListOf<ErpSmartAlert>()

        // 1. Low Stock / Net Shortage
        itemList.filter { it.stockQty <= it.minStockQty || it.netShortage > 0.0 }.forEach { item ->
            val critical = item.stockQty <= 0.0 || item.netShortage > 0.0
            alerts += ErpSmartAlert(
                id = "stock_${item.id}",
                title = "Low Stock: ${item.itemName}",
                message = "Available ${item.stockQty} ${item.uom} (Min ${item.minStockQty}, Shortage ${item.netShortage})",
                category = "Inventory",
                severity = if (critical) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.ITEM_MASTER,
                badgeCode = item.itemCode.ifBlank { "STOCK" }
            )
        }

        // 2. On-Hold PRCs
        prcList.filter { it.status == "ON_HOLD" }.forEach { prc ->
            alerts += ErpSmartAlert(
                id = "prc_${prc.id}",
                title = "PRC On Hold: ${prc.prcNo}",
                message = "${prc.productName} for ${prc.customerName} is halted at ${prc.currentStage}.",
                category = "Production",
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.PRODUCTION,
                badgeCode = prc.prcNo
            )
        }

        // 3. QC Failures / Holds
        qcList.filter { it.result == "FAIL" || it.result == "HOLD" }.forEach { qc ->
            alerts += ErpSmartAlert(
                id = "qc_${qc.id}",
                title = "QC ${qc.result}: ${qc.reportNo}",
                message = "${qc.productName} (${qc.testMethod}) — ${qc.rejectedQty.toInt()} rejected on ${qc.prcNo}.",
                category = "Quality",
                severity = if (qc.result == "FAIL") AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.QUALITY_NDT,
                badgeCode = qc.reportNo
            )
        }

        // 4. Delayed Dispatches & Overdue Sales Orders / Pending Quotations
        dispatchList.filter { it.status == "DELAYED" }.forEach { dsp ->
            alerts += ErpSmartAlert(
                id = "dsp_${dsp.id}",
                title = "Delayed Dispatch: ${dsp.dispatchNo}",
                message = "${dsp.customerName} (${dsp.boxCount} boxes) target ${dsp.targetDate}.",
                category = "Sales & Logistics",
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.SALES,
                badgeCode = dsp.dispatchNo
            )
        }
        salesList.filter { it.docType == "QUOTATION" && it.status == "PENDING" }.take(5).forEach { sq ->
            alerts += ErpSmartAlert(
                id = "sq_pend_${sq.id}",
                title = "Pending Quotation: ${sq.docNo}",
                message = "${sq.customerName} (Rev ${sq.revNo}) awaiting approval.",
                category = "Sales",
                severity = AlertSeverity.WARNING,
                targetDestination = ErpDestination.SALES,
                badgeCode = sq.docNo
            )
        }
        salesList.filter { it.docType == "SALES_ORDER" && it.status in listOf("PENDING", "APPROVED") }.forEach { so ->
            val due = com.example.data.GvplSalesCatalog.computeDueDays(so.deliveryDate)
            if (due != null && due < 0) {
                alerts += ErpSmartAlert(
                    id = "so_due_${so.id}",
                    title = "Overdue Sales Order: ${so.docNo}",
                    message = "${so.customerName} delivery was due ${-due} day(s) ago (${so.deliveryDate}).",
                    category = "Sales",
                    severity = AlertSeverity.CRITICAL,
                    targetDestination = ErpDestination.SALES,
                    badgeCode = "OVERDUE"
                )
            }
        }

        // 5. Open Machine Breakdowns & Overdue Preventive Maintenance
        downtimeList.filter {
            com.example.data.GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" &&
                it.status != "RESOLVED" && it.status != "COMPLETED"
        }.forEach { dt ->
            alerts += ErpSmartAlert(
                id = "dt_${dt.id}",
                title = "Machine Breakdown: ${dt.machineName}",
                message = "${dt.idleReason.ifBlank { dt.category }} (${dt.downtimeMinutes} min) — ${dt.remark.ifBlank { dt.rootCause.ifBlank { "Maintenance required" } }}",
                category = "Maintenance",
                severity = if (dt.status == "OPEN") AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.MAINTENANCE,
                badgeCode = dt.logNo
            )
        }
        val machines = cfgList.filter { it.masterType == "MACHINE" }
        val activities = cfgList.filter { it.masterType == "MAINTENANCE_ACTIVITY" }
        val overduePms = com.example.data.GvplMaintenanceCatalog
            .computeAutoDuePmRows(machines, activities, downtimeList)
            .filter { it.isOverdue }
            .take(8)
        overduePms.forEach { pm ->
            alerts += ErpSmartAlert(
                id = "pm_due_${pm.key}",
                title = "Overdue PM: ${pm.machineName}",
                message = "${pm.activityName} (${pm.frequency}) due on ${pm.dueDate}. Schedule in Maintenance Plan.",
                category = "Maintenance",
                severity = AlertSeverity.WARNING,
                targetDestination = ErpDestination.MAINTENANCE,
                badgeCode = "PM DUE"
            )
        }

        // 6. Pending Outsource Challans
        vcList.filter { it.status == "PENDING" && it.pendingQty > 0.0 }.forEach { vc ->
            alerts += ErpSmartAlert(
                id = "vc_${vc.id}",
                title = "Pending Outsource: ${vc.challanNo}",
                message = "${vc.vendorName} (${vc.processName}) — ${vc.pendingQty.toInt()} pcs pending return.",
                category = "Outsource",
                severity = AlertSeverity.WARNING,
                targetDestination = ErpDestination.OUTSOURCE,
                badgeCode = vc.challanNo
            )
        }

        // 7. Pending Staff Approvals (Critical so Admin notices immediately!)
        memberList.filter { !it.active || it.role == "pending" }.forEach { mem ->
            alerts += ErpSmartAlert(
                id = "mem_${mem.uid}",
                title = "Approval Request: ${mem.displayName.ifBlank { mem.email }}",
                message = "${mem.email} is waiting for Admin approval in User Master & RBAC.",
                category = "Security",
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.USER_MASTER,
                badgeCode = "APPROVE"
            )
        }

        alerts.sortedBy { it.severity.ordinal }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val companyInfo: StateFlow<CompanyInfo> = combine(companyInfoList, selectedFinancialYear) { list, fy ->
        val base = list.firstOrNull() ?: CompanyInfo()
        base.copy(financialYear = fy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CompanyInfo())

    // Live Derived Dashboard KPIs
    val dashboardKpis: StateFlow<DashboardKpis> = combine(
        prcs,
        items,
        qcRecords,
        dispatches,
        outsourceChallans
    ) { prcList, itemList, qcList, dispatchList, vcList ->
        val totalOrders = prcList.size
        val totalOrderValue = prcList.sumOf { it.orderValue }
        val avgOrderValue = if (totalOrders > 0) totalOrderValue / totalOrders else 0.0
        val completedOrActive = prcList.count { it.status == "COMPLETED" || it.status == "IN_PROGRESS" }
        val conversionRate = if (totalOrders > 0) (completedOrActive * 100.0 / totalOrders) else 0.0
        val delayedCount = dispatchList.count { it.status == "DELAYED" } +
            prcList.count { it.status == "ON_HOLD" }

        val stockValue = itemList.sumOf { it.stockQty * it.price }
        val totalDemand = itemList.sumOf { it.demandQty }
        val totalStock = itemList.sumOf { it.stockQty }
        val demandVsInv = if (totalDemand > 0.0) (totalStock * 100.0 / totalDemand) else 0.0

        val totalInspected = qcList.sumOf { it.inspectedQty }
        val totalRejected = qcList.sumOf { it.rejectedQty } + prcList.sumOf { it.rejectedQty }
        val totalProduced = prcList.sumOf { it.completedQty }.coerceAtLeast(totalInspected)
        val defectRate = if (totalProduced > 0.0) (totalRejected * 100.0 / totalProduced).coerceIn(0.0, 100.0) else 0.0

        val totalPlannedQty = prcList.sumOf { it.qty }
        val completionRatio = if (totalPlannedQty > 0.0) (prcList.sumOf { it.completedQty } / totalPlannedQty) else 0.0
        val qualityRatio = (1.0 - defectRate / 100.0).coerceIn(0.0, 1.0)
        val oee = if (totalOrders > 0) ((0.85 * (0.55 + 0.45 * completionRatio) * qualityRatio) * 100.0).coerceIn(0.0, 99.0) else 0.0

        val stageList = ErpConstants.PROCESS_STAGES.map { stage ->
            val matchingPrcs = prcList.filter { it.currentStage.equals(stage, ignoreCase = true) }
            val matchingVcs = vcList.filter { it.processName.equals(stage, ignoreCase = true) && it.status == "PENDING" }
            val pending = matchingPrcs.sumOf { (it.qty - it.completedQty).coerceAtLeast(0.0) } +
                matchingVcs.sumOf { it.pendingQty }
            StageWorkload(
                stageName = stage,
                pendingQc = matchingPrcs.sumOf { it.pendingQcQty },
                pendingQty = pending,
                stockQty = matchingPrcs.sumOf { it.stageStockQty },
                prcCount = matchingPrcs.size
            )
        }

        // Monthly sales analysis trend (Apr - Mar) anchored to live order values
        val scale = if (totalOrderValue > 0) totalOrderValue / 1947900.0 else 0.0
        val monthly = listOf(
            "Apr" to 120000.0 * scale,
            "May" to 545000.0 * scale,
            "Jun" to 188700.0 * scale,
            "Jul" to 360000.0 * scale,
            "Aug" to 145000.0 * scale,
            "Sep" to 210000.0 * scale,
            "Oct" to 290000.0 * scale,
            "Nov" to 425000.0 * scale,
            "Dec" to (totalOrderValue * 0.34),
            "Jan" to 0.0,
            "Feb" to 0.0,
            "Mar" to 0.0
        )

        DashboardKpis(
            totalOrders = totalOrders,
            orderAvgValue = avgOrderValue,
            conversionRatePct = conversionRate,
            delayDispatchCount = delayedCount,
            inventoryValue = stockValue,
            demandVsInventoryPct = demandVsInv,
            oeePct = oee,
            defectRatePct = defectRate,
            totalPendingOutsource = vcList.filter { it.status == "PENDING" }.sumOf { it.pendingQty },
            monthlyOrderValues = monthly,
            stageWorkloads = stageList
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardKpis())

    // AI Settings, Dual-Key Resolution, Integrity & Auto-Fix
    val aiSettings: StateFlow<AiSettingsState> = aiRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AiSettingsState())

    val effectiveAiCredentials: StateFlow<ResolvedAiCredentials> = combine(aiSettings, sharedAiConfig) { local, shared ->
        aiRepository.resolveEffectiveCredentials(local, shared)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        ResolvedAiCredentials("", ErpConstants.AI_MODELS.first(), "Firebase AI Logic (Built-in)", useFirebaseAi = true)
    )

    private val _aiTestResult = MutableStateFlow<AiTestResult?>(null)
    val aiTestResult: StateFlow<AiTestResult?> = _aiTestResult.asStateFlow()

    private val _aiTesting = MutableStateFlow(false)
    val aiTesting: StateFlow<Boolean> = _aiTesting.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _aiGenerating = MutableStateFlow(false)
    val aiGenerating: StateFlow<Boolean> = _aiGenerating.asStateFlow()

    private val _aiStreamingText = MutableStateFlow<String?>(null)
    val aiStreamingText: StateFlow<String?> = _aiStreamingText.asStateFlow()

    // Embedded Top-Bar Gemini Screen Analysis & Report Copilot state
    private val _screenSubSectionHint = MutableStateFlow("")
    private val _screenFilterHint = MutableStateFlow("")
    private val _screenExtraSummaryHint = MutableStateFlow("")

    private val _screenCopilotMessages = MutableStateFlow<List<ScreenCopilotMessage>>(emptyList())
    val screenCopilotMessages: StateFlow<List<ScreenCopilotMessage>> = _screenCopilotMessages.asStateFlow()

    private val _screenCopilotGenerating = MutableStateFlow(false)
    val screenCopilotGenerating: StateFlow<Boolean> = _screenCopilotGenerating.asStateFlow()

    private val _screenCopilotStreamingText = MutableStateFlow<String?>(null)
    val screenCopilotStreamingText: StateFlow<String?> = _screenCopilotStreamingText.asStateFlow()

    private val _screenCopilotLanguage = MutableStateFlow(ScreenCopilotLanguage.AUTO)
    val screenCopilotLanguage: StateFlow<ScreenCopilotLanguage> = _screenCopilotLanguage.asStateFlow()

    private val _lastAnalyzedScreenKey = MutableStateFlow("")
    val lastAnalyzedScreenKey: StateFlow<String> = _lastAnalyzedScreenKey.asStateFlow()

    private val _deleteBlockerState = MutableStateFlow<DeleteBlockerState?>(null)
    val deleteBlockerState: StateFlow<DeleteBlockerState?> = _deleteBlockerState.asStateFlow()

    private val _pendingReturnContext = MutableStateFlow<ReturnJumpContext?>(null)
    val pendingReturnContext: StateFlow<ReturnJumpContext?> = _pendingReturnContext.asStateFlow()

    private val _pendingSubSection = MutableStateFlow<String?>(null)
    val pendingSubSection: StateFlow<String?> = _pendingSubSection.asStateFlow()

    private val _pendingIndentPrefill = MutableStateFlow<IndentPrefillDraft?>(null)
    val pendingIndentPrefill: StateFlow<IndentPrefillDraft?> = _pendingIndentPrefill.asStateFlow()

    private val _pendingSalesPrefill = MutableStateFlow<SalesDocRecord?>(null)
    val pendingSalesPrefill: StateFlow<SalesDocRecord?> = _pendingSalesPrefill.asStateFlow()

    private val _pendingPrcPrefill = MutableStateFlow<PrcRecord?>(null)
    val pendingPrcPrefill: StateFlow<PrcRecord?> = _pendingPrcPrefill.asStateFlow()

    private val _agentDraftAction = MutableStateFlow<AgentAction?>(null)
    val agentDraftAction: StateFlow<AgentAction?> = _agentDraftAction.asStateFlow()

    private val _showAutoFixDialog = MutableStateFlow(false)
    val showAutoFixDialog: StateFlow<Boolean> = _showAutoFixDialog.asStateFlow()

    private val _isApplyingAutoFix = MutableStateFlow(false)
    val isApplyingAutoFix: StateFlow<Boolean> = _isApplyingAutoFix.asStateFlow()

    private val _lastAutoFixUndo = MutableStateFlow<AutoFixUndoEntry?>(null)
    val lastAutoFixUndo: StateFlow<AutoFixUndoEntry?> = _lastAutoFixUndo.asStateFlow()

    private val integritySnapshot: StateFlow<WorkspaceIntegritySnapshot> = combine(
        combine(configMasters, items, parties, employees) { cfg, itm, pty, emp ->
            listOf<Any>(cfg, itm, pty, emp)
        },
        combine(allPurchaseDocs, allStoreTxns, allPrcs, allProcessLogs, allSalesDocs) { po, st, prc, pl, sd ->
            listOf<Any>(po, st, prc, pl, sd)
        },
        combine(allOutsourceChallans, allQcRecords, allDispatches, allShiftAttendance, allMachineDowntime) { oc, qc, dp, sa, md ->
            listOf<Any>(oc, qc, dp, sa, md)
        }
    ) { g1, g2, g3 ->
        @Suppress("UNCHECKED_CAST")
        WorkspaceIntegritySnapshot(
            configMasters = g1[0] as List<ConfigMasterRecord>,
            items = g1[1] as List<ItemRecord>,
            parties = g1[2] as List<PartyRecord>,
            employees = g1[3] as List<EmployeeRecord>,
            purchaseDocs = g2[0] as List<PurchaseDocRecord>,
            storeTxns = g2[1] as List<StoreTxnRecord>,
            prcOrders = g2[2] as List<PrcRecord>,
            processLogs = g2[3] as List<ProcessLogRecord>,
            salesDocs = g2[4] as List<SalesDocRecord>,
            outsourceChallans = g3[0] as List<OutsourceChallanRecord>,
            qcRecords = g3[1] as List<QcRecord>,
            dispatchRecords = g3[2] as List<DispatchRecord>,
            shiftAttendance = g3[3] as List<ShiftAttendanceRecord>,
            machineDowntime = g3[4] as List<MachineDowntimeRecord>
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WorkspaceIntegritySnapshot())

    val diagnosticIssues: StateFlow<List<DiagnosticIssue>> = combine(integritySnapshot, _session) { snap, _ ->
        ErpDiagnostics.scanErpHealth(snap)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        refreshSession()
        observeOwnApprovalChanges()
        observeWorkspaceFyRollover()
    }

    private fun observeWorkspaceFyRollover() {
        viewModelScope.launch {
            combine(workspaceMeta, _session) { ws, sess -> ws to sess }.collect { (ws, sess) ->
                val calFy = FinancialYearHelper.computeIndianFy()
                if (ws != null && ws.financialYear.isNotBlank()) {
                    if (ws.financialYear < calFy && sess.isAdmin && autoRolledTargetFy != calFy) {
                        autoRolledTargetFy = calFy
                        _selectedFinancialYear.value = calFy
                        repository.updateFinancialYear(calFy).onSuccess {
                            showMessage("New Financial Year FY $calFy started automatically (Masters & Stock carried forward).")
                            repository.recordAuditLog("Configuration", "SETTINGS", "FY $calFy", "Automatic April 1 FY rollover from ${ws.financialYear} to $calFy")
                        }
                    } else if (!fyUserSelected) {
                        _selectedFinancialYear.value = if (ws.financialYear < calFy) calFy else ws.financialYear
                    }
                }
            }
        }
    }

    private fun observeOwnApprovalChanges() {
        viewModelScope.launch {
            repository.observeMyMemberDoc().collect { liveMember ->
                if (liveMember == null) return@collect
                val current = _session.value
                val isBootstrap = liveMember.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
                if (current.status == AccessStatus.PENDING_APPROVAL && liveMember.active && liveMember.role != "pending") {
                    refreshSession()
                } else if (current.status == AccessStatus.AUTHORIZED) {
                    if (!isBootstrap && (!liveMember.active || liveMember.role == "pending")) {
                        _session.value = current.copy(
                            status = AccessStatus.PENDING_APPROVAL,
                            member = liveMember,
                            isAdmin = false
                        )
                    } else {
                        _session.value = current.copy(
                            member = liveMember,
                            isAdmin = isBootstrap || liveMember.role == "admin"
                        )
                    }
                }
            }
        }
    }

    fun setOnlinePresence(isOnline: Boolean) {
        viewModelScope.launch {
            repository.updateMyOnlinePresence(isOnline)
        }
    }

    fun refreshSession() {
        viewModelScope.launch {
            _session.value = WorkspaceSession(status = AccessStatus.LOADING)
            val result = repository.ensureWorkspaceSession()
            result.fold(
                onSuccess = { _session.value = it },
                onFailure = { err ->
                    _session.value = WorkspaceSession(
                        status = AccessStatus.ERROR,
                        errorMessage = err.localizedMessage ?: "Failed to connect to GVPL cloud workspace."
                    )
                }
            )
        }
    }

    fun navigateTo(destination: ErpDestination, subSection: String? = null) {
        val targetDest = when (destination) {
            ErpDestination.OUTSOURCE -> ErpDestination.PRODUCTION
            ErpDestination.PACKING_DISPATCH -> ErpDestination.SALES
            else -> destination
        }
        if (targetDest != _activeDestination.value) {
            _screenSubSectionHint.value = ""
            _screenFilterHint.value = ""
            _screenExtraSummaryHint.value = ""
        }
        when (destination) {
            ErpDestination.OUTSOURCE -> {
                _pendingSubSection.value = subSection?.takeIf { it.isNotBlank() } ?: "OUTSOURCE"
                _activeDestination.value = ErpDestination.PRODUCTION
            }
            ErpDestination.PACKING_DISPATCH -> {
                _pendingSubSection.value = subSection?.takeIf { it.isNotBlank() } ?: "PACKING"
                _activeDestination.value = ErpDestination.SALES
            }
            else -> {
                if (!subSection.isNullOrBlank()) {
                    _pendingSubSection.value = subSection
                }
                _activeDestination.value = destination
            }
        }
    }

    fun reportScreenUiState(
        destination: ErpDestination,
        subTab: String = "",
        searchQuery: String = "",
        extraSummary: String = ""
    ) {
        if (_activeDestination.value != destination) return
        _screenSubSectionHint.value = subTab
        _screenFilterHint.value = searchQuery
        _screenExtraSummaryHint.value = extraSummary
    }

    fun navigateToMasterCreator(
        fromLabel: String,
        targetDestination: ErpDestination,
        targetSubSection: String? = null,
        fromDestination: ErpDestination = _activeDestination.value,
        fromSubSection: String? = null
    ) {
        _pendingReturnContext.value = ReturnJumpContext(
            fromLabel = fromLabel,
            fromDestination = fromDestination,
            subSection = fromSubSection
        )
        _pendingSubSection.value = targetSubSection
        _activeDestination.value = targetDestination
        showMessage("Add new master record, then tap Return to $fromLabel")
    }

    fun returnFromMasterCreator() {
        val ctx = _pendingReturnContext.value ?: return
        _pendingReturnContext.value = null
        if (!ctx.subSection.isNullOrBlank()) {
            _pendingSubSection.value = ctx.subSection
        }
        _activeDestination.value = ctx.fromDestination
    }

    fun clearPendingReturnContext() {
        _pendingReturnContext.value = null
    }

    fun consumePendingSubSection(): String? {
        val sub = _pendingSubSection.value
        _pendingSubSection.value = null
        return sub
    }

    fun consumeAgentDraftAction(): AgentAction? {
        val act = _agentDraftAction.value
        _agentDraftAction.value = null
        return act
    }

    fun requestPurchaseIndent(draft: IndentPrefillDraft) {
        _pendingIndentPrefill.value = draft
        _pendingSubSection.value = "INDENT"
        _activeDestination.value = ErpDestination.PURCHASE
    }

    fun requestPurchaseIndentForItem(
        item: ItemRecord,
        qtyOverride: Double? = null,
        sourceLabel: String = "Item Master"
    ) {
        val mappedType = when (item.itemType.uppercase()) {
            "CONSUMABLE" -> "Consumable"
            "PACKING_MATERIAL" -> "Packing"
            "SEMI_FINISH" -> "Semi-Finish"
            "FINISH_GOODS" -> "Finish Goods"
            else -> "Raw Material"
        }
        val shortage = (item.minStockQty - item.stockQty).coerceAtLeast(0.0)
        val suggestedQty = when {
            qtyOverride != null && qtyOverride > 0.0 -> qtyOverride
            item.netShortage > 0.0 -> item.netShortage
            shortage > 0.0 -> shortage
            else -> 10.0
        }
        requestPurchaseIndent(
            IndentPrefillDraft(
                itemName = item.itemName,
                itemType = mappedType,
                uom = item.uom.ifBlank { "NOS" },
                qty = suggestedQty,
                remark = "Requested from $sourceLabel (Avail: ${item.stockQty} ${item.uom.ifBlank { "NOS" }})",
                sourceLabel = sourceLabel
            )
        )
    }

    fun consumeIndentPrefill(): IndentPrefillDraft? {
        val v = _pendingIndentPrefill.value
        _pendingIndentPrefill.value = null
        return v
    }

    fun requestSalesQuotationFromEnquiry(enquiry: SalesDocRecord) {
        _pendingSalesPrefill.value = enquiry
        _activeDestination.value = ErpDestination.SALES
    }

    fun consumeSalesPrefill(): SalesDocRecord? {
        val v = _pendingSalesPrefill.value
        _pendingSalesPrefill.value = null
        return v
    }

    fun requestSamplePrcFromEnquiry(enquiry: SalesDocRecord, itemName: String, qty: Double) {
        val matched = items.value.firstOrNull { it.itemName.equals(itemName, true) }
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        val nextSeq = allPrcs.value.size + 1
        _pendingPrcPrefill.value = PrcRecord(
            prcNo = "PRC/$fyShort/$nextSeq",
            prcDate = todayStr(),
            targetDate = enquiry.deliveryDate.ifBlank { todayStr() },
            customerName = enquiry.customerName.ifBlank { "SELF" },
            soNo = enquiry.docNo,
            soDate = enquiry.docDate,
            custPoNo = enquiry.refNo,
            productName = itemName,
            valveCategory = if (matched?.category?.contains("CAST", true) == true) "CAST" else "FORGED",
            mfgRoute = "NPD",
            qty = if (qty > 0.0) qty else 1.0,
            currentStage = "Cutting",
            status = "PLANNING",
            instruction = "NPD Sample Development for ${enquiry.docNo}",
            remark = "Sample PRC raised from NPD Feasibility (${enquiry.docNo})"
        )
        _pendingSubSection.value = "SOP_DESK"
        _activeDestination.value = ErpDestination.PRODUCTION
    }

    fun consumePrcPrefill(): PrcRecord? {
        val v = _pendingPrcPrefill.value
        _pendingPrcPrefill.value = null
        return v
    }

    fun canAccessDestination(dest: ErpDestination): Boolean {
        val s = _session.value
        return GvplUserCatalog.canAccessDestination(s.member, s.isAdmin, dest)
    }

    fun setGlobalSearch(query: String) {
        _globalSearch.value = query
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun canCurrentUserWrite(module: String): Boolean {
        val s = _session.value
        return GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, module, 'W')
    }

    fun canCurrentUserModify(module: String): Boolean {
        val s = _session.value
        return GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, module, 'M')
    }

    fun canCurrentUserDelete(module: String): Boolean {
        val s = _session.value
        return GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, module, 'D')
    }

    fun isReadOnlySession(): Boolean {
        val s = _session.value
        if (s.status != AccessStatus.AUTHORIZED) return false
        return !GvplUserCatalog.hasAnyWriteAccess(s.member, s.isAdmin)
    }

    private fun requireModuleAction(module: String, action: Char): Boolean {
        val s = _session.value
        val allowed = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, module, action)
        if (!allowed) {
            val verb = when (action.uppercaseChar()) {
                'W' -> "create"
                'M' -> "modify"
                'D' -> "delete"
                'A' -> "approve"
                else -> "access"
            }
            showMessage("Read-Only / Access Denied: You do not have permission to $verb records in $module.")
        }
        return allowed
    }

    fun todayStr(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    fun seedSampleData() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedSampleDataset()
            _isSeeding.value = false
            res.fold(
                onSuccess = { showMessage("Loaded Ghanshyam Valves Pvt Ltd operational sample records to Firestore.") },
                onFailure = { showMessage("Seed failed: ${it.localizedMessage}") }
            )
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.clearAllSampleRecords()
            _isSeeding.value = false
            res.fold(
                onSuccess = { showMessage("Cleared operational sample records from cloud workspace.") },
                onFailure = { showMessage("Clear failed: ${it.localizedMessage}") }
            )
        }
    }

    fun updateFinancialYear(fy: String) {
        val cleanFy = fy.trim()
        if (cleanFy.isBlank()) return
        fyUserSelected = true
        _selectedFinancialYear.value = cleanFy
        viewModelScope.launch {
            if (_session.value.isAdmin) {
                repository.updateFinancialYear(cleanFy).fold(
                    onSuccess = { showMessage("Switched workspace Financial Year to FY $cleanFy (All Masters & Stock preserved)") },
                    onFailure = { showMessage("Viewing FY $cleanFy locally") }
                )
            } else {
                showMessage("Viewing FY $cleanFy transactions (All Masters & Stock preserved)")
            }
        }
    }

    // --- CRUD OPERATIONS ---

    fun saveCompanyInfo(info: CompanyInfo) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can modify Company Info.")
            return
        }
        viewModelScope.launch {
            val updateFields = mapOf(
                "companyName" to info.companyName,
                "slogan" to info.slogan,
                "contactPerson" to info.contactPerson,
                "email" to info.email,
                "phone" to info.phone,
                "country" to info.country,
                "state" to info.state,
                "city" to info.city,
                "pincode" to info.pincode,
                "address" to info.address,
                "deliveryCountry" to info.deliveryCountry,
                "deliveryState" to info.deliveryState,
                "deliveryCity" to info.deliveryCity,
                "deliveryPincode" to info.deliveryPincode,
                "deliveryAddress" to info.deliveryAddress,
                "udyamRegNo" to info.udyamRegNo,
                "cinNo" to info.cinNo,
                "msmeRegNo" to info.msmeRegNo,
                "iecNo" to info.iecNo,
                "gstin" to info.gstin,
                "panNo" to info.panNo,
                "bankName" to info.bankName,
                "bankBranch" to info.bankBranch,
                "accountName" to info.accountName,
                "accountNo" to info.accountNo,
                "ifscCode" to info.ifscCode,
                "swiftCode" to info.swiftCode,
                "financialYear" to info.financialYear
            )
            repository.saveDocument("company_info", "main", { u, m -> info.toCreateMap(u, m) }, updateFields)
                .fold(
                    onSuccess = {
                        showMessage("Company configuration saved to Firestore.")
                        repository.recordAuditLog("Configuration", "UPDATE", "Company Info", "Updated company & delivery profile")
                    },
                    onFailure = { showMessage("Save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun saveConfigMaster(record: ConfigMasterRecord) {
        val act = if (record.id.isBlank()) 'W' else 'M'
        val isNpdReason = record.masterType == "NON_FEASIBILITY_REASON"
        val allowed = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Configuration", act) ||
            (act != 'D' && (
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Item Master", act) ||
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "User Master", act)
            )) ||
            (record.masterType in listOf("MAINTENANCE_ACTIVITY", "IDLE_REASON", "MACHINE") &&
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Maintenance", act)) ||
            (isNpdReason && GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "NPD", act))
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to save master records.")
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "masterType" to record.masterType,
                "code" to record.code,
                "name" to record.name,
                "subtitle" to record.subtitle,
                "category" to record.category,
                "status" to record.status,
                "numericA" to record.numericA,
                "numericB" to record.numericB,
                "numericC" to record.numericC,
                "flagA" to record.flagA,
                "flagB" to record.flagB,
                "colorCode" to record.colorCode,
                "refCode" to record.refCode,
                "details" to record.details,
                "entryType" to record.entryType,
                "calcType" to record.calcType,
                "calcOn" to record.calcOn,
                "amountEffect" to record.amountEffect,
                "position" to record.position,
                "ledgerName" to record.ledgerName,
                "parentGroup" to record.parentGroup,
                "nature" to record.nature,
                "effectIn" to record.effectIn,
                "taxNames" to record.taxNames,
                "expenseNames" to record.expenseNames,
                "symbol" to record.symbol
            )
            repository.saveDocument("config_masters", record.id.ifBlank { null }, { u, m -> record.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val label = record.name.ifBlank { record.code }
                        showMessage("Saved $label")
                        repository.recordAuditLog("Configuration", if (record.id.isBlank()) "CREATE" else "UPDATE", record.masterType, "Saved $label")
                    },
                    onFailure = { showMessage("Save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun seedConfigurationDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedConfigurationDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count authentic GVPL Configuration defaults to Firestore.")
                        repository.recordAuditLog("Configuration", "SETTINGS", "GVPL Defaults", "Added $count missing GVPL Configuration records")
                    } else {
                        showMessage("All authentic GVPL Configuration defaults are already present.")
                    }
                },
                onFailure = { showMessage("Default load failed: ${it.localizedMessage}") }
            )
        }
    }

    fun saveCurrencyRatesBatch(updates: List<Triple<String, ConfigMasterRecord, Double>>) {
        if (updates.isEmpty()) {
            showMessage("No currency rate changes to save.")
            return
        }
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.saveCurrencyRatesBatch(updates)
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    showMessage("Saved $count currency exchange rate${if (count == 1) "" else "s"} to Firestore.")
                    repository.recordAuditLog("Configuration", "UPDATE", "Currency Master", "Batch updated $count INR exchange rates")
                },
                onFailure = { showMessage("Currency save failed: ${it.localizedMessage}") }
            )
        }
    }

    fun saveEmployee(emp: EmployeeRecord) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can add or modify Employees.")
            return
        }
        viewModelScope.launch {
            val allMembers = members.value
            val linkedMember = allMembers.firstOrNull { m ->
                (emp.linkedUid.isNotBlank() && (m.uid == emp.linkedUid || m.id == emp.linkedUid)) ||
                    (emp.email.isNotBlank() && m.email.equals(emp.email.trim(), ignoreCase = true))
            }
            val resolvedUid = emp.linkedUid.ifBlank { linkedMember?.uid.orEmpty() }
            val updates = mapOf(
                "empCode" to emp.empCode,
                "name" to emp.name,
                "category" to emp.category,
                "department" to emp.department,
                "designation" to emp.designation,
                "shift" to emp.shift,
                "phone" to emp.phone,
                "emergencyContact" to emp.emergencyContact,
                "email" to emp.email,
                "joiningDate" to emp.joiningDate,
                "gender" to emp.gender,
                "address" to emp.address,
                "active" to emp.active,
                "linkedUid" to resolvedUid,
                "role" to emp.role,
                "permissions" to emp.permissions
            )
            repository.saveDocument("employees", emp.id.ifBlank { null }, { u, m -> emp.copy(linkedUid = resolvedUid).toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        // Sync role & active state to linked Google Sign-In member (never demote bootstrapped admin)
                        if (linkedMember != null && !linkedMember.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)) {
                            val syncedRole = emp.role.ifBlank { linkedMember.role.ifBlank { "staff" } }
                            val syncedPerms = if (emp.permissions.isNotEmpty()) emp.permissions else linkedMember.permissions
                            repository.approveOrUpdateMember(
                                targetUid = linkedMember.uid.ifBlank { linkedMember.id },
                                role = syncedRole,
                                active = emp.active,
                                permissions = syncedPerms,
                                empCode = emp.empCode.ifBlank { linkedMember.empCode },
                                department = emp.department.ifBlank { linkedMember.department },
                                designation = emp.designation.ifBlank { linkedMember.designation }
                            )
                        }
                        showMessage("Saved employee ${emp.empCode} — ${emp.name}")
                        repository.recordAuditLog("User Master", if (emp.id.isBlank()) "CREATE" else "UPDATE", emp.empCode, "Saved employee ${emp.name}")
                    },
                    onFailure = { showMessage("Employee save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun toggleEmployeeActive(emp: EmployeeRecord) {
        if (emp.id.isBlank()) return
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can activate or deactivate Employees.")
            return
        }
        saveEmployee(emp.copy(active = !emp.active))
    }

    fun seedUserMasterDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedUserMasterDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count GVPL User Master defaults (Categories, Departments, Designations & Shifts).")
                        repository.recordAuditLog("User Master", "SETTINGS", "GVPL Defaults", "Added $count User Master HR defaults")
                    } else {
                        showMessage("All GVPL User Master defaults are already loaded.")
                    }
                },
                onFailure = { showMessage("User Master defaults failed: ${it.localizedMessage}") }
            )
        }
    }

    fun saveGranularPermissions(
        emp: EmployeeRecord?,
        member: WorkspaceMember?,
        permissions: Map<String, String>
    ) {
        viewModelScope.launch {
            val allMembers = members.value
            val resolvedMember = member ?: emp?.let { e ->
                allMembers.firstOrNull { m ->
                    (e.linkedUid.isNotBlank() && (m.uid == e.linkedUid || m.id == e.linkedUid)) ||
                        (e.email.isNotBlank() && m.email.equals(e.email.trim(), ignoreCase = true))
                }
            }
            val label = emp?.name?.ifBlank { resolvedMember?.displayName } ?: resolvedMember?.displayName ?: "User"
            repository.saveUserPermissions(
                employeeId = emp?.id?.ifBlank { null },
                memberUid = resolvedMember?.uid?.ifBlank { resolvedMember.id },
                permissions = permissions
            ).fold(
                onSuccess = {
                    val syncNote = if (emp != null && resolvedMember != null) " & synced to Google Sign-In" else ""
                    showMessage("Saved permissions for $label$syncNote.")
                    repository.recordAuditLog("User Permission", "APPROVE", emp?.empCode ?: resolvedMember?.email ?: label, "Updated granular permissions for $label")
                },
                onFailure = { showMessage("Permission save failed: ${it.localizedMessage}") }
            )
        }
    }

    fun copyPermissions(
        fromPermissions: Map<String, String>,
        toEmp: EmployeeRecord?,
        toMember: WorkspaceMember?
    ) {
        saveGranularPermissions(toEmp, toMember, fromPermissions)
    }

    fun canAccess(permKey: String, action: Char = 'R'): Boolean {
        val s = _session.value
        return GvplUserCatalog.hasPermission(s.member, s.isAdmin, permKey, action)
    }

    fun updateMemberAccess(
        member: WorkspaceMember,
        role: String,
        active: Boolean,
        permissions: Map<String, String>
    ) {
        viewModelScope.launch {
            repository.approveOrUpdateMember(
                targetUid = member.uid,
                role = role,
                active = active,
                permissions = permissions,
                empCode = member.empCode.ifBlank { "GVPL-USR" },
                department = member.department.ifBlank { "Production" },
                designation = member.designation.ifBlank { role.replaceFirstChar { it.uppercase() } }
            ).fold(
                onSuccess = {
                    val label = if (active) "Approved ${member.displayName} as ${role.uppercase()}" else "Updated access for ${member.displayName}"
                    showMessage(label)
                    repository.recordAuditLog("User RBAC", "APPROVE", member.email, label)
                },
                onFailure = { showMessage("RBAC update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun quickApproveMember(member: WorkspaceMember, role: String = "staff") {
        val defaultPerms = GvplUserCatalog.buildRolePreset(role)
        updateMemberAccess(
            member = member.copy(
                empCode = if (member.empCode.isBlank() || member.empCode == "PENDING") "GVPL-${(100..999).random()}" else member.empCode,
                department = if (member.department.isBlank() || member.department == "Unassigned") "Production" else member.department,
                designation = if (member.designation.isBlank() || member.designation == "Pending Approval") role.replaceFirstChar { it.uppercase() } else member.designation
            ),
            role = role,
            active = true,
            permissions = defaultPerms
        )
    }

    fun rejectMemberRequest(member: WorkspaceMember) {
        viewModelScope.launch {
            repository.rejectMemberRequest(member.uid).fold(
                onSuccess = {
                    showMessage("Removed access request for ${member.displayName.ifBlank { member.email }}")
                    repository.recordAuditLog("User RBAC", "DELETE", member.email, "Rejected pending access request")
                },
                onFailure = { showMessage("Unable to remove request: ${it.localizedMessage}") }
            )
        }
    }

    fun sendTeamMessage(
        channel: String,
        recipientUid: String,
        recipientName: String,
        messageText: String,
        priority: String = "NORMAL"
    ) {
        val clean = messageText.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val senderRole = _session.value.member?.role ?: "staff"
            repository.sendTeamMessage(
                channel = channel,
                recipientUid = recipientUid,
                recipientName = recipientName,
                messageText = clean,
                priority = priority,
                senderRole = senderRole
            ).fold(
                onSuccess = {
                    repository.updateMyOnlinePresence(true)
                },
                onFailure = { showMessage("Message failed: ${it.localizedMessage}") }
            )
        }
    }

    fun deleteTeamMessage(msg: TeamMessageRecord) {
        if (msg.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteTeamMessage(msg.id).fold(
                onSuccess = { showMessage("Message deleted") },
                onFailure = { showMessage("Delete failed: ${it.localizedMessage}") }
            )
        }
    }

    fun saveParty(party: PartyRecord) {
        if (!requireModuleAction("Account Master", if (party.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val updates = mapOf(
                "partyType" to party.partyType,
                "partyCode" to party.partyCode,
                "companyName" to party.companyName,
                "salesExecutive" to party.salesExecutive,
                "contactPerson" to party.contactPerson,
                "designation" to party.designation,
                "mobile" to party.mobile,
                "whatsapp" to party.whatsapp,
                "email" to party.email,
                "gstin" to party.gstin,
                "pan" to party.pan,
                "creditDays" to party.creditDays,
                "registrationType" to party.registrationType,
                "currency" to party.currency.ifBlank { "INR" },
                "distanceKm" to party.distanceKm,
                "country" to party.country,
                "state" to party.state,
                "city" to party.city,
                "pincode" to party.pincode,
                "address" to party.address,
                "extraContacts" to party.extraContacts,
                "gstDetails" to party.gstDetails,
                "vendorProcesses" to party.vendorProcesses,
                "active" to party.active
            )
            val isNew = party.id.isBlank()
            repository.saveDocument("parties", party.id.ifBlank { null }, { u, m -> party.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val typeLabel = when (party.partyType) {
                            "LEAD" -> "lead"
                            else -> party.partyType.lowercase()
                        }
                        showMessage("Saved $typeLabel: ${party.companyName}")
                        repository.recordAuditLog(
                            module = "Account Master",
                            action = if (isNew) "CREATE" else "UPDATE",
                            docRef = party.partyCode.ifBlank { party.partyType },
                            summary = "${if (isNew) "Added" else "Updated"} $typeLabel ${party.companyName}"
                        )
                    },
                    onFailure = { showMessage("Party save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun convertLeadToCustomer(lead: PartyRecord) {
        if (lead.id.isBlank()) return
        saveParty(lead.copy(partyType = "CUSTOMER"))
    }

    fun seedAccountDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedAccountDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count authentic GVPL accounts (Customers, Suppliers & Vendors) to Firestore.")
                        repository.recordAuditLog("Account Master", "SETTINGS", "GVPL Accounts", "Loaded $count authentic GVPL accounts")
                    } else {
                        showMessage("All 26 authentic GVPL accounts are already present.")
                    }
                },
                onFailure = { showMessage("Account defaults load failed: ${it.localizedMessage}") }
            )
        }
    }

    private fun <T> upsertOptimistic(list: List<T>, savedId: String, record: T, idOf: (T) -> String): List<T> =
        if (list.any { idOf(it) == savedId }) list.map { if (idOf(it) == savedId) record else it } else listOf(record) + list

    private suspend fun applyItemStockDeltas(deltasByName: Map<String, Double>) {
        if (deltasByName.isEmpty()) return
        val currentItems = items.value
        val patches = mutableListOf<DiagnosticPatch>()
        deltasByName.forEach { (key, rawDelta) ->
            val normKey = key.trim().lowercase()
            if (normKey.isBlank() || kotlin.math.abs(rawDelta) <= 0.0001) return@forEach
            val match = currentItems.firstOrNull {
                it.itemName.trim().equals(normKey, ignoreCase = true) ||
                    it.itemCode.trim().equals(normKey, ignoreCase = true)
            } ?: return@forEach
            val nextStock = StoreCatalog.round3((match.stockQty + rawDelta).coerceAtLeast(0.0))
            if (kotlin.math.abs(nextStock - match.stockQty) > 0.0001) {
                patches += DiagnosticPatch(
                    collectionName = "items",
                    docId = match.id,
                    docRef = match.itemCode.ifBlank { match.itemName },
                    fields = mapOf("stockQty" to nextStock),
                    previousFields = mapOf("stockQty" to match.stockQty)
                )
            }
        }
        if (patches.isNotEmpty()) {
            repository.applyDiagnosticPatchesBatch(patches)
        }
    }

    private suspend fun syncItemOperationalCounters(
        purchaseDocsOverride: List<PurchaseDocRecord>? = null,
        prcsOverride: List<PrcRecord>? = null,
        qcRecordsOverride: List<QcRecord>? = null,
        salesDocsOverride: List<SalesDocRecord>? = null,
        dispatchesOverride: List<DispatchRecord>? = null,
        storeTxnsOverride: List<StoreTxnRecord>? = null
    ) {
        val currentItems = items.value
        if (currentItems.isEmpty()) return
        val expected = ItemCountersSync.computeExpectedItemCounters(
            items = currentItems,
            purchaseDocs = purchaseDocsOverride ?: allPurchaseDocs.value,
            prcOrders = prcsOverride ?: allPrcs.value,
            qcRecords = qcRecordsOverride ?: allQcRecords.value,
            salesDocs = salesDocsOverride ?: allSalesDocs.value,
            dispatchRecords = dispatchesOverride ?: allDispatches.value,
            storeTxns = storeTxnsOverride ?: allStoreTxns.value
        )
        val patches = mutableListOf<DiagnosticPatch>()
        currentItems.forEach { it ->
            val exp = expected[it.id] ?: return@forEach
            val changed = mutableMapOf<String, Any>()
            val prev = mutableMapOf<String, Any>()
            if (kotlin.math.abs(it.poQty - exp.poQty) > 0.001) {
                changed["poQty"] = exp.poQty
                prev["poQty"] = it.poQty
            }
            if (kotlin.math.abs(it.wipQty - exp.wipQty) > 0.001) {
                changed["wipQty"] = exp.wipQty
                prev["wipQty"] = it.wipQty
            }
            if (kotlin.math.abs(it.pendingQcQty - exp.pendingQcQty) > 0.001) {
                changed["pendingQcQty"] = exp.pendingQcQty
                prev["pendingQcQty"] = it.pendingQcQty
            }
            if (kotlin.math.abs(it.demandQty - exp.demandQty) > 0.001) {
                changed["demandQty"] = exp.demandQty
                prev["demandQty"] = it.demandQty
            }
            if (changed.isNotEmpty()) {
                patches += DiagnosticPatch(
                    collectionName = "items",
                    docId = it.id,
                    docRef = it.itemCode.ifBlank { it.itemName },
                    fields = changed,
                    previousFields = prev
                )
            }
        }
        if (patches.isNotEmpty()) {
            repository.applyDiagnosticPatchesBatch(patches)
        }
    }

    fun saveItem(item: ItemRecord) {
        val act = if (item.id.isBlank()) 'W' else 'M'
        val allowed = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Item Master", act) ||
            (act == 'M' && (
                canCurrentUserWrite("Store") ||
                canCurrentUserWrite("Purchase") ||
                canCurrentUserWrite("Production") ||
                canCurrentUserWrite("Quality & NDT") ||
                canCurrentUserWrite("Maintenance") ||
                canCurrentUserWrite("Packing & Dispatch") ||
                canCurrentUserWrite("NPD") ||
                canCurrentUserModify("NPD")
            ))
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to ${if (act == 'W') "create" else "modify"} items.")
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "itemType" to item.itemType,
                "itemCode" to item.itemCode,
                "itemName" to item.itemName,
                "category" to item.category,
                "groupName" to item.groupName,
                "customerName" to item.customerName,
                "enquiryStatus" to item.enquiryStatus.ifBlank { "EXISTING" },
                "materialGrade" to item.materialGrade,
                "uom" to item.uom,
                "hsnCode" to item.hsnCode,
                "gstPercent" to item.gstPercent,
                "price" to item.price,
                "weightKg" to item.weightKg,
                "minStockQty" to item.minStockQty,
                "stockQty" to item.stockQty,
                "wipQty" to item.wipQty,
                "demandQty" to item.demandQty,
                "poQty" to item.poQty,
                "pendingQcQty" to item.pendingQcQty,
                "mfgStatus" to item.mfgStatus,
                "makeBrand" to item.makeBrand,
                "packingType" to item.packingType,
                "bomSummary" to item.bomSummary,
                "imageThumb" to item.imageThumb,
                "remark" to item.remark
            )
            val isNew = item.id.isBlank()
            repository.saveDocument("items", item.id.ifBlank { null }, { u, m -> item.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved ${item.itemType.replace("_", " ").lowercase()}: ${item.itemName}")
                        repository.recordAuditLog(
                            module = "Item Master",
                            action = if (isNew) "CREATE" else "UPDATE",
                            docRef = item.itemCode.ifBlank { item.itemType },
                            summary = "${if (isNew) "Added" else "Updated"} ${item.itemName}"
                        )
                    },
                    onFailure = { showMessage("Item save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun seedItemMasterDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedItemMasterDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count authentic GVPL Item Master defaults (Categories, ASTM Grades & Scrap Groups).")
                        repository.recordAuditLog("Item Master", "SETTINGS", "GVPL Defaults", "Loaded $count Item Master defaults")
                    } else {
                        showMessage("All authentic GVPL Item Master defaults are already present.")
                    }
                },
                onFailure = { showMessage("Item defaults load failed: ${it.localizedMessage}") }
            )
        }
    }

    fun savePurchaseDoc(doc: PurchaseDocRecord) {
        if (!requireModuleAction("Purchase", if (doc.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val actorName = _session.value.member?.displayName?.ifBlank { "GVPL" } ?: "GVPL"
            val hasMultiLines = doc.lineItemsText.trim().startsWith("[")
            val computed = if (hasMultiLines) {
                val lines = com.example.data.GvplPurchaseCatalog.parsePurchaseLineItems(doc)
                val isInterstate = com.example.data.GvplPurchaseCatalog.isInterstateTransaction(
                    companyInfo.value.gstin,
                    doc.gstin
                )
                val totals = com.example.data.GvplPurchaseCatalog.calculatePurchaseTotals(
                    lines = lines,
                    isInterstate = isInterstate,
                    tcsPercent = doc.tcsPercent,
                    tdsPercent = doc.tdsPercent
                )
                doc.copy(
                    itemName = doc.itemName.ifBlank { com.example.data.GvplPurchaseCatalog.summarizeLineItemName(lines) },
                    uom = doc.uom.ifBlank { lines.firstOrNull()?.uom ?: "NOS" },
                    orderQty = totals.totalQty,
                    receiveQty = totals.totalReceiveQty,
                    pendingQty = totals.totalPendingQty,
                    rate = lines.firstOrNull()?.rate ?: doc.rate,
                    discount = totals.discountTotal,
                    cgstPercent = totals.effectiveCgstPercent,
                    sgstPercent = totals.effectiveSgstPercent,
                    igstPercent = totals.effectiveIgstPercent,
                    tcsAmount = totals.tcsAmount,
                    tdsAmount = totals.tdsAmount,
                    roundOff = totals.roundOff,
                    subTotal = totals.subTotal,
                    netAmount = totals.netAmount,
                    createdByName = doc.createdByName.ifBlank { actorName },
                    updatedByName = actorName
                )
            } else {
                val subTotal = com.example.data.GvplPurchaseCatalog.round2((doc.orderQty * doc.rate) - doc.discount)
                val taxPct = doc.cgstPercent + doc.sgstPercent + doc.igstPercent
                val taxAmt = com.example.data.GvplPurchaseCatalog.round2(subTotal * (taxPct / 100.0))
                val net = com.example.data.GvplPurchaseCatalog.round2(subTotal + taxAmt + doc.tcsAmount - doc.tdsAmount + doc.roundOff)
                val pending = (doc.orderQty - doc.receiveQty).coerceAtLeast(0.0)
                doc.copy(
                    subTotal = subTotal,
                    netAmount = net,
                    pendingQty = pending,
                    createdByName = doc.createdByName.ifBlank { actorName },
                    updatedByName = actorName
                )
            }
            val updates = mapOf(
                "docType" to computed.docType,
                "docNo" to computed.docNo,
                "docDate" to computed.docDate,
                "deliveryDate" to computed.deliveryDate,
                "partyName" to computed.partyName,
                "gstin" to computed.gstin,
                "refNo" to computed.refNo,
                "refDate" to computed.refDate,
                "indentRefNo" to computed.indentRefNo,
                "deliveryAddress" to computed.deliveryAddress,
                "deliveryPincode" to computed.deliveryPincode,
                "itemName" to computed.itemName,
                "uom" to computed.uom,
                "orderQty" to computed.orderQty,
                "receiveQty" to computed.receiveQty,
                "pendingQty" to computed.pendingQty,
                "rate" to computed.rate,
                "discount" to computed.discount,
                "cgstPercent" to computed.cgstPercent,
                "sgstPercent" to computed.sgstPercent,
                "igstPercent" to computed.igstPercent,
                "tcsPercent" to computed.tcsPercent,
                "tcsAmount" to computed.tcsAmount,
                "tdsPercent" to computed.tdsPercent,
                "tdsAmount" to computed.tdsAmount,
                "roundOff" to computed.roundOff,
                "subTotal" to computed.subTotal,
                "netAmount" to computed.netAmount,
                "leadTimeDays" to computed.leadTimeDays,
                "moq" to computed.moq,
                "quotNo" to computed.quotNo,
                "quotDate" to computed.quotDate,
                "feasible" to computed.feasible,
                "quotRemark" to computed.quotRemark,
                "termsText" to computed.termsText,
                "status" to computed.status,
                "lineItemsText" to computed.lineItemsText,
                "remark" to computed.remark,
                "createdByName" to computed.createdByName,
                "updatedByName" to computed.updatedByName
            )
            val isNew = computed.id.isBlank()
            repository.saveDocument("purchase_orders", computed.id.ifBlank { null }, { u, m -> computed.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        showMessage("Saved ${computed.docType} ${computed.docNo}")
                        val nextDocs = upsertOptimistic(allPurchaseDocs.value, savedId, computed.copy(id = savedId)) { it.id }
                        syncItemOperationalCounters(purchaseDocsOverride = nextDocs)
                        repository.recordAuditLog(
                            module = "Purchase",
                            action = if (isNew) "CREATE" else "UPDATE",
                            docRef = computed.docNo,
                            summary = "${if (isNew) "Created" else "Updated"} ${computed.docType} ${computed.docNo} (${computed.status})"
                        )
                    },
                    onFailure = { showMessage("Purchase save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun seedSamplePurchaseOrders() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedSamplePurchaseOrders()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count authentic GVPL sample Purchase Orders (PO/26-27/1 to PO/26-27/7).")
                        repository.recordAuditLog("Purchase", "SETTINGS", "Sample POs", "Loaded $count authentic GVPL sample POs")
                    } else {
                        showMessage("All 7 authentic GVPL sample Purchase Orders are already loaded.")
                    }
                },
                onFailure = { showMessage("Sample PO load failed: ${it.localizedMessage}") }
            )
        }
    }

    fun saveStoreTxn(txn: StoreTxnRecord) {
        if (!requireModuleAction("Store", if (txn.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val updates = mapOf(
                "txnType" to txn.txnType,
                "docNo" to txn.docNo,
                "txnDate" to txn.txnDate,
                "grnType" to txn.grnType,
                "partyName" to txn.partyName,
                "poNo" to txn.poNo,
                "prcNo" to txn.prcNo,
                "challanInvNo" to txn.challanInvNo,
                "challanInvDate" to txn.challanInvDate,
                "itemName" to txn.itemName,
                "itemCategory" to txn.itemCategory,
                "uom" to txn.uom,
                "location" to txn.location,
                "rack" to txn.rack,
                "heatBatchNo" to txn.heatBatchNo,
                "qty" to txn.qty,
                "returnQty" to txn.returnQty,
                "acceptedQty" to txn.acceptedQty,
                "rejectedQty" to txn.rejectedQty,
                "stockBefore" to txn.stockBefore,
                "price" to txn.price,
                "returnable" to txn.returnable,
                "finalStore" to txn.finalStore,
                "issuedTo" to txn.issuedTo,
                "lineItemsText" to txn.lineItemsText,
                "status" to txn.status,
                "remark" to txn.remark
            )
            repository.saveDocument("store_transactions", txn.id.ifBlank { null }, { u, m -> txn.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val nextTxns = upsertOptimistic(allStoreTxns.value, savedId, txn.copy(id = savedId)) { it.id }
                        var nextDocsOverride: List<PurchaseDocRecord>? = null
                        if (txn.id.isBlank()) {
                            val lines = StoreCatalog.parseStoreLineItems(txn)
                            val deltas = mutableMapOf<String, Double>()
                            lines.forEach { ln ->
                                val key = ln.itemName.trim().lowercase()
                                if (key.isNotBlank()) {
                                    when (txn.txnType) {
                                        "OPENING_STOCK" -> deltas[key] = (deltas[key] ?: 0.0) + ln.qty
                                        "GRN" -> {
                                            // Strict QC Quarantine: PENDING GRNs wait in Inward QC until verified
                                            if (!txn.status.equals("PENDING", ignoreCase = true)) {
                                                deltas[key] = (deltas[key] ?: 0.0) + ln.qty
                                            }
                                        }
                                        "RM_ISSUE", "TOOL_ISSUE", "MANUAL_REJECTION", "OUT_CHALLAN" ->
                                            deltas[key] = (deltas[key] ?: 0.0) - ln.qty
                                        "STOCK_VERIFICATION" -> {
                                            val curStock = items.value.firstOrNull {
                                                it.itemName.equals(ln.itemName, ignoreCase = true)
                                            }?.stockQty ?: 0.0
                                            deltas[key] = (ln.qty.coerceAtLeast(0.0) - curStock)
                                        }
                                    }
                                }
                            }
                            if (deltas.isNotEmpty()) {
                                applyItemStockDeltas(deltas)
                            }
                            if (txn.txnType == "GRN" && txn.poNo.isNotBlank()) {
                                val updatedPo = applyGrnToPurchaseOrder(txn.poNo, lines)
                                if (updatedPo != null) {
                                    nextDocsOverride = upsertOptimistic(allPurchaseDocs.value, updatedPo.id, updatedPo) { it.id }
                                }
                            }
                        }
                        if (txn.txnType == "GRN" || nextDocsOverride != null) {
                            syncItemOperationalCounters(
                                storeTxnsOverride = nextTxns,
                                purchaseDocsOverride = nextDocsOverride
                            )
                        }
                        val notice = if (txn.txnType == "GRN" && txn.status.equals("PENDING", ignoreCase = true)) {
                            "GRN ${txn.docNo} logged into QC Quarantine (releases to Store after Inward QC)"
                        } else {
                            "Recorded ${txn.txnType.replace('_', ' ')} ${txn.docNo}"
                        }
                        showMessage(notice)
                    },
                    onFailure = { showMessage("Store entry failed: ${it.localizedMessage}") }
                )
        }
    }

    private suspend fun applyGrnToPurchaseOrder(
        poNo: String,
        receivedLines: List<com.example.data.StoreLineItem>,
        sign: Double = 1.0
    ): PurchaseDocRecord? {
        val po = allPurchaseDocs.value.firstOrNull {
            it.docType == "PO" && it.docNo.equals(poNo.trim(), ignoreCase = true)
        } ?: return null
        val existingLines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
        val updatedLines = existingLines.map { pl ->
            val deltaQty = receivedLines
                .filter { it.itemName.equals(pl.itemName, ignoreCase = true) }
                .sumOf { it.qty } * sign
            if (deltaQty != 0.0) {
                pl.copy(receiveQty = StoreCatalog.round3((pl.receiveQty + deltaQty).coerceAtLeast(0.0)))
            } else pl
        }
        val totalOrd = if (updatedLines.isNotEmpty()) updatedLines.sumOf { it.qty } else po.orderQty
        val totalRec = if (updatedLines.isNotEmpty()) {
            updatedLines.sumOf { it.receiveQty }
        } else {
            val sumDelta = receivedLines.sumOf { it.qty } * sign
            (po.receiveQty + sumDelta).coerceAtLeast(0.0)
        }
        val totalPend = StoreCatalog.round3((totalOrd - totalRec).coerceAtLeast(0.0))
        val nextStatus = when {
            totalPend <= 0.001 && totalOrd > 0.0 -> "COMPLETED"
            po.status == "COMPLETED" && totalPend > 0.001 -> "PENDING"
            else -> po.status
        }
        val serializedLines = if (updatedLines.isNotEmpty()) GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines) else po.lineItemsText
        val updatedPo = po.copy(
            receiveQty = StoreCatalog.round3(totalRec),
            pendingQty = totalPend,
            status = nextStatus,
            lineItemsText = serializedLines
        )
        val res = repository.saveDocument(
            "purchase_orders",
            updatedPo.id,
            { u, m -> updatedPo.toCreateMap(u, m) },
            mapOf(
                "receiveQty" to updatedPo.receiveQty,
                "pendingQty" to updatedPo.pendingQty,
                "status" to updatedPo.status,
                "lineItemsText" to updatedPo.lineItemsText
            )
        )
        return if (res.isSuccess) updatedPo else null
    }

    fun deleteStoreTxnWithReversal(txn: StoreTxnRecord) {
        if (txn.id.isBlank()) return
        if (!requireModuleAction("Store", 'D')) return
        if (txn.txnType == "STORE_LOCATION") {
            deleteRecord("store_transactions", txn.id, txn.docNo)
            return
        }
        viewModelScope.launch {
            repository.deleteDocument("store_transactions", txn.id).fold(
                onSuccess = {
                    val lines = StoreCatalog.parseStoreLineItems(txn)
                    val deltas = mutableMapOf<String, Double>()
                    lines.forEach { ln ->
                        val key = ln.itemName.trim().lowercase()
                        if (key.isBlank()) return@forEach
                        when (txn.txnType) {
                            "GRN", "OPENING_STOCK" -> deltas[key] = (deltas[key] ?: 0.0) - ln.qty
                            "RM_ISSUE", "TOOL_ISSUE", "MANUAL_REJECTION", "OUT_CHALLAN" -> {
                                val netOut = (ln.qty - txn.returnQty).coerceAtLeast(0.0)
                                deltas[key] = (deltas[key] ?: 0.0) + netOut
                            }
                            "STOCK_VERIFICATION" -> {
                                val curStock = items.value.firstOrNull {
                                    it.itemName.equals(ln.itemName, ignoreCase = true)
                                }?.stockQty ?: 0.0
                                if (txn.stockBefore > 0.0 || kotlin.math.abs(curStock - ln.qty) <= 0.01) {
                                    deltas[key] = (txn.stockBefore - curStock)
                                }
                            }
                        }
                    }
                    if (txn.txnType == "STOCK_VERIFICATION" && lines.isEmpty() && txn.itemName.isNotBlank()) {
                        val key = txn.itemName.trim().lowercase()
                        val curStock = items.value.firstOrNull {
                            it.itemName.equals(txn.itemName, ignoreCase = true)
                        }?.stockQty ?: 0.0
                        deltas[key] = txn.stockBefore - curStock
                    }
                    applyItemStockDeltas(deltas)
                    var nextDocsOverride: List<PurchaseDocRecord>? = null
                    if (txn.txnType == "GRN" && txn.poNo.isNotBlank()) {
                        val updatedPo = applyGrnToPurchaseOrder(txn.poNo, lines, sign = -1.0)
                        if (updatedPo != null) {
                            nextDocsOverride = upsertOptimistic(allPurchaseDocs.value, updatedPo.id, updatedPo) { it.id }
                        }
                    }
                    syncItemOperationalCounters(
                        storeTxnsOverride = allStoreTxns.value.filter { it.id != txn.id },
                        purchaseDocsOverride = nextDocsOverride
                    )
                    showMessage("Deleted ${txn.docNo} and reversed Item stock / PO links.")
                    repository.recordAuditLog("Store", "DELETE", txn.docNo, "Deleted ${txn.txnType} ${txn.docNo} with reversal")
                },
                onFailure = { showMessage("Delete failed (Admin required): ${it.localizedMessage}") }
            )
        }
    }

    fun returnStoreIssue(txn: StoreTxnRecord, returnQtyNow: Double, remark: String) {
        if (returnQtyNow <= 0.0) return
        if (!requireModuleAction("Store", 'M')) return
        val nextReturned = StoreCatalog.round3(txn.returnQty + returnQtyNow)
        val nextStatus = if (nextReturned >= txn.qty - 0.001) "COMPLETED" else "PENDING_RETURN"
        saveStoreTxn(txn.copy(returnQty = nextReturned, status = nextStatus, remark = remark.trim()))
        viewModelScope.launch {
            applyItemStockDeltas(mapOf(txn.itemName to returnQtyNow))
        }
    }

    fun completeStoreInspection(txn: StoreTxnRecord, acceptedQty: Double, rejectedQty: Double, rack: String, remark: String) {
        if (!requireModuleAction("Store", 'M')) return
        val wasQuarantined = txn.txnType == "GRN" &&
            txn.status.equals("PENDING", ignoreCase = true) &&
            txn.acceptedQty <= 0.0
        val updatedTxn = txn.copy(
            acceptedQty = acceptedQty,
            rejectedQty = rejectedQty,
            rack = rack.trim().ifBlank { txn.rack },
            status = "VERIFIED",
            remark = remark.trim()
        )
        viewModelScope.launch {
            repository.saveDocument(
                "store_transactions",
                updatedTxn.id.ifBlank { null },
                { u, m -> updatedTxn.toCreateMap(u, m) },
                mapOf(
                    "acceptedQty" to updatedTxn.acceptedQty,
                    "rejectedQty" to updatedTxn.rejectedQty,
                    "rack" to updatedTxn.rack,
                    "status" to updatedTxn.status,
                    "remark" to updatedTxn.remark
                )
            ).onSuccess { savedId ->
                if (wasQuarantined) {
                    // Release approved OK quantity from Strict QC Quarantine into usable Store stock
                    val lines = StoreCatalog.parseStoreLineItems(txn)
                    val deltas = mutableMapOf<String, Double>()
                    if (lines.size > 1 && kotlin.math.abs(acceptedQty - txn.qty) <= 0.001) {
                        lines.forEach { ln ->
                            val k = ln.itemName.trim().lowercase()
                            if (k.isNotBlank() && ln.qty > 0.0) deltas[k] = (deltas[k] ?: 0.0) + ln.qty
                        }
                    } else if (acceptedQty > 0.0 && txn.itemName.isNotBlank()) {
                        deltas[txn.itemName.trim().lowercase()] = acceptedQty
                    }
                    if (deltas.isNotEmpty()) applyItemStockDeltas(deltas)
                } else if (rejectedQty > 0.0 && txn.itemName.isNotBlank()) {
                    // Legacy pre-quarantine GRN already credited full qty on receipt
                    applyItemStockDeltas(mapOf(txn.itemName.trim().lowercase() to -rejectedQty))
                }
                val nextTxns = upsertOptimistic(allStoreTxns.value, savedId, updatedTxn.copy(id = savedId)) { it.id }
                syncItemOperationalCounters(storeTxnsOverride = nextTxns)
                showMessage(
                    if (wasQuarantined) {
                        "Inward QC passed: Released +${StoreCatalog.round3(acceptedQty)} ${txn.uom} from QC Quarantine to usable Store stock"
                    } else {
                        "Verified ${updatedTxn.txnType.replace('_', ' ')} ${updatedTxn.docNo}"
                    }
                )
            }.onFailure {
                showMessage("Store inspection failed: ${it.localizedMessage}")
            }
        }
    }

    fun seedStoreDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedStoreDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count authentic GVPL Store records (Locations, Opening Stock & GRNs).")
                        repository.recordAuditLog("Store", "SETTINGS", "Store Defaults", "Loaded $count GVPL Store defaults")
                    } else {
                        showMessage("GVPL Store defaults are already loaded.")
                    }
                },
                onFailure = { showMessage("Store defaults failed: ${it.localizedMessage}") }
            )
        }
    }

    fun seedProductionDefaults() {
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.seedProductionDefaults()
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    if (count > 0) {
                        showMessage("Loaded $count GVPL Production defaults (18 Processes, Reasons, PRCs & Challans).")
                        repository.recordAuditLog("Production", "SETTINGS", "Production Defaults", "Loaded $count GVPL Production defaults")
                    } else {
                        showMessage("GVPL Production defaults are already loaded.")
                    }
                },
                onFailure = { showMessage("Production defaults failed: ${it.localizedMessage}") }
            )
        }
    }

    fun createPurchaseIndentFromMrp(row: ProductionCatalog.MrpForecastRow) {
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val indentNo = FinancialYearHelper.nextFyScopedDocNo(
            prefix = "PR",
            fy = fy,
            existingDocNos = allPurchaseDocs.value.filter { it.docType == "INDENT" }.map { it.docNo },
            padDigits = 3
        )
        val qty = if (row.netShortage > 0.0) row.netShortage else maxOf(1.0, row.demand)
        val rate = row.price
        val line = PurchaseLineItem(
            id = "ln_1",
            itemType = when (row.itemType) {
                "FINISH_GOODS" -> "Finish Goods"
                "SEMI_FINISH" -> "Semi Finish"
                "CONSUMABLE" -> "Consumable"
                "PACKING_MATERIAL" -> "Packing Material"
                else -> "Raw Material"
            },
            itemName = row.itemName,
            hsnCode = row.hsnCode,
            materialGrade = row.materialGrade,
            uom = row.uom.ifBlank { "NOS" },
            qty = qty,
            rate = rate,
            gstPercent = 18.0,
            deliveryDate = todayStr(),
            remark = "MRP Auto Indent"
        )
        val subTotal = qty * rate
        val comp = companyInfo.value
        val actor = session.value.member?.displayName ?: "GVPL"
        savePurchaseDoc(
            PurchaseDocRecord(
                docType = "INDENT",
                docNo = indentNo,
                docDate = todayStr(),
                deliveryDate = todayStr(),
                partyName = "MRP AUTO INDENT",
                refNo = row.itemCode.ifBlank { "MRP" },
                refDate = todayStr(),
                indentRefNo = indentNo,
                deliveryAddress = comp.deliveryAddress.ifBlank { comp.address },
                deliveryPincode = comp.deliveryPincode.ifBlank { comp.pincode },
                itemName = row.itemName,
                uom = row.uom.ifBlank { "NOS" },
                orderQty = qty,
                receiveQty = 0.0,
                pendingQty = qty,
                rate = rate,
                cgstPercent = 9.0,
                sgstPercent = 9.0,
                subTotal = subTotal,
                netAmount = subTotal * 1.18,
                leadTimeDays = 7,
                moq = 1.0,
                feasible = "YES",
                termsText = "Raised automatically from Production MRP shortage.",
                status = "PENDING",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(line)),
                remark = "MRP Shortage Indent (Avail: ${row.availableStock}, Demand: ${row.demand})",
                createdByName = actor,
                updatedByName = actor
            )
        )
    }

    fun savePrc(prc: PrcRecord) {
        if (!requireModuleAction("Production", if (prc.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val updates = mapOf(
                "prcNo" to prc.prcNo,
                "prcDate" to prc.prcDate,
                "targetDate" to prc.targetDate,
                "customerName" to prc.customerName,
                "soNo" to prc.soNo,
                "soDate" to prc.soDate,
                "custPoNo" to prc.custPoNo,
                "productName" to prc.productName,
                "valveCategory" to prc.valveCategory,
                "mfgRoute" to prc.mfgRoute,
                "prcType" to prc.prcType,
                "batchNo" to prc.batchNo,
                "heatNo" to prc.heatNo,
                "qty" to prc.qty,
                "completedQty" to prc.completedQty,
                "rejectedQty" to prc.rejectedQty,
                "currentStage" to prc.currentStage,
                "pendingQcQty" to prc.pendingQcQty,
                "stageStockQty" to prc.stageStockQty,
                "status" to prc.status,
                "revisionNo" to prc.revisionNo,
                "instruction" to prc.instruction,
                "remark" to prc.remark,
                "orderValue" to prc.orderValue
            )
            repository.saveDocument("prcs", prc.id.ifBlank { null }, { u, m -> prc.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val nextPrcs = upsertOptimistic(allPrcs.value, savedId, prc.copy(id = savedId)) { it.id }
                        syncItemOperationalCounters(prcsOverride = nextPrcs)
                        showMessage("Saved PRC ${prc.prcNo}")
                    },
                    onFailure = { showMessage("PRC save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun recordStageLogAndAdvance(
        prc: PrcRecord,
        actionType: String,
        acceptedQty: Double,
        rejectedQty: Double,
        nextStage: String,
        operatorName: String,
        machineName: String,
        remark: String,
        shiftName: String = "DAY SHIFT",
        reasonCode: String = "",
        reasonText: String = "",
        stageNameOverride: String = ""
    ) {
        if (!requireModuleAction("Production", 'W')) return
        viewModelScope.launch {
            val activeStage = stageNameOverride.ifBlank { prc.currentStage }
            val effectiveNext = if (actionType == "MOVEMENT" && nextStage.isNotBlank()) nextStage else prc.currentStage
            val newRejected = StoreCatalog.round3(prc.rejectedQty + rejectedQty)
            val pendingAfter = (prc.qty - prc.completedQty - newRejected).coerceAtLeast(0.0)
            val log = ProcessLogRecord(
                prcId = prc.id,
                prcNo = prc.prcNo,
                productName = prc.productName,
                batchNo = prc.batchNo,
                stageName = activeStage,
                processFrom = prc.currentStage,
                nextStage = effectiveNext,
                actionType = actionType,
                logDate = todayStr(),
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                pendingQty = pendingAfter,
                operatorName = operatorName.ifBlank { session.value.member?.displayName ?: "Operator" },
                machineName = machineName,
                shiftName = shiftName,
                reasonCode = reasonCode,
                reasonText = reasonText,
                remark = remark
            )
            val logRes = repository.saveDocument("process_logs", null, { u, m -> log.toCreateMap(u, m) })
            if (logRes.isSuccess) {
                val movedToFinal = actionType == "MOVEMENT" && effectiveNext == "Final Inspection"
                val updatedStatus = when {
                    prc.status == "PLANNING" -> "IN_PROGRESS"
                    else -> prc.status
                }
                val updatedPrc = prc.copy(
                    currentStage = effectiveNext,
                    rejectedQty = newRejected,
                    pendingQcQty = if (movedToFinal) StoreCatalog.round3(prc.pendingQcQty + acceptedQty) else prc.pendingQcQty,
                    stageStockQty = if (actionType == "ACCEPT") acceptedQty else pendingAfter,
                    status = updatedStatus
                )
                val prcUpdates = mapOf(
                    "currentStage" to updatedPrc.currentStage,
                    "rejectedQty" to updatedPrc.rejectedQty,
                    "pendingQcQty" to updatedPrc.pendingQcQty,
                    "stageStockQty" to updatedPrc.stageStockQty,
                    "status" to updatedPrc.status
                )
                repository.saveDocument("prcs", updatedPrc.id, { u, m -> updatedPrc.toCreateMap(u, m) }, prcUpdates)
                var nextQcOverride: List<QcRecord>? = null
                if (movedToFinal) {
                    val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                    val repNo = FinancialYearHelper.nextFyScopedDocNo(
                        prefix = "QC",
                        fy = fy,
                        existingDocNos = allQcRecords.value.map { it.reportNo },
                        padDigits = 3
                    )
                    val firQc = QcRecord(
                        reportNo = repNo,
                        inspectionDate = todayStr(),
                        prcNo = prc.prcNo,
                        batchNo = prc.batchNo,
                        heatNo = prc.heatNo,
                        productName = prc.productName,
                        customerName = prc.customerName,
                        testCategory = "FINAL_INSPECTION",
                        testMethod = "API 598 FINAL",
                        standardSpec = "API 598 / ASME B16.34",
                        inspectedQty = acceptedQty,
                        acceptedQty = 0.0,
                        rejectedQty = 0.0,
                        inspectorName = session.value.member?.displayName ?: "GVPL QC",
                        result = "PENDING",
                        remarks = "Auto-queued from Production Movement (${prc.prcNo})",
                        qcModule = "FINAL_INSPECTION",
                        subStatus = "INPROGRESS",
                        refDocNo = repNo,
                        processName = activeStage,
                        machineName = machineName,
                        operatorName = operatorName.ifBlank { session.value.member?.displayName ?: "Operator" }
                    )
                    val qcRes = repository.saveDocument("qc_records", null, { u, m -> firQc.toCreateMap(u, m) })
                    qcRes.onSuccess { qId ->
                        nextQcOverride = upsertOptimistic(allQcRecords.value, qId, firQc.copy(id = qId)) { it.id }
                    }
                }
                val nextPrcs = upsertOptimistic(allPrcs.value, updatedPrc.id, updatedPrc) { it.id }
                syncItemOperationalCounters(prcsOverride = nextPrcs, qcRecordsOverride = nextQcOverride)
                showMessage("Logged $actionType for ${prc.prcNo} (${acceptedQty.toInt()} OK, ${rejectedQty.toInt()} Rej)")
            } else {
                showMessage("Log failed: ${logRes.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun saveOutsourceChallan(vc: OutsourceChallanRecord) {
        if (!requireModuleAction("Production", if (vc.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val pending = (vc.challanQty - vc.okQty - vc.rejQty - vc.wpReturnQty).coerceAtLeast(0.0)
            val approxRate = if (vc.approxRate > 0.0) vc.approxRate else vc.challanQty * vc.rate
            val computedMatVal = (vc.challanQty * vc.materialWeight * vc.materialPrice) + approxRate + vc.preProcessCost
            val matVal = if (vc.materialValue > 0.0 && computedMatVal <= 0.0) vc.materialValue else computedMatVal
            val status = if (pending <= 0.0 && vc.challanQty > 0.0) "COMPLETED" else "PENDING"
            val computed = vc.copy(
                pendingQty = pending,
                approxRate = approxRate,
                materialValue = matVal,
                status = status
            )
            val updates = mapOf(
                "challanNo" to computed.challanNo,
                "challanDate" to computed.challanDate,
                "deliveryDate" to computed.deliveryDate,
                "vendorName" to computed.vendorName,
                "prcNo" to computed.prcNo,
                "productName" to computed.productName,
                "processName" to computed.processName,
                "batchNo" to computed.batchNo,
                "hsnCode" to computed.hsnCode,
                "materialGrade" to computed.materialGrade,
                "descriptionOfGoods" to computed.descriptionOfGoods,
                "challanQty" to computed.challanQty,
                "okQty" to computed.okQty,
                "rejQty" to computed.rejQty,
                "wpReturnQty" to computed.wpReturnQty,
                "pendingQty" to computed.pendingQty,
                "rate" to computed.rate,
                "approxRate" to computed.approxRate,
                "materialWeight" to computed.materialWeight,
                "materialPrice" to computed.materialPrice,
                "preProcessCost" to computed.preProcessCost,
                "materialValue" to computed.materialValue,
                "nextProcess" to computed.nextProcess,
                "nextProcessQty" to computed.nextProcessQty,
                "netWeightBefore" to computed.netWeightBefore,
                "scrapWeight" to computed.scrapWeight,
                "processLost" to computed.processLost,
                "netWeightAfter" to computed.netWeightAfter,
                "transportName" to computed.transportName,
                "vehicleNo" to computed.vehicleNo,
                "status" to computed.status,
                "remark" to computed.remark
            )
            repository.saveDocument("outsource_challans", computed.id.ifBlank { null }, { u, m -> computed.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { showMessage("Saved Outsource Challan ${computed.challanNo}") },
                    onFailure = { showMessage("Challan save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun receiveOutsourceJobwork(
        vc: OutsourceChallanRecord,
        addOkQty: Double,
        addRejQty: Double,
        addWpReturnQty: Double,
        nextProcess: String,
        netWeightBefore: Double,
        scrapWeight: Double,
        processLost: Double,
        netWeightAfter: Double,
        remark: String
    ) {
        val totalOk = vc.okQty + addOkQty
        val totalRej = vc.rejQty + addRejQty
        val totalWp = vc.wpReturnQty + addWpReturnQty
        val updatedVc = vc.copy(
            okQty = totalOk,
            rejQty = totalRej,
            wpReturnQty = totalWp,
            nextProcess = nextProcess,
            nextProcessQty = totalOk,
            netWeightBefore = netWeightBefore,
            scrapWeight = scrapWeight,
            processLost = processLost,
            netWeightAfter = netWeightAfter,
            remark = remark.ifBlank { vc.remark }
        )
        saveOutsourceChallan(updatedVc)
        val linkedPrc = allPrcs.value.firstOrNull { it.prcNo.equals(vc.prcNo, ignoreCase = true) }
        if (linkedPrc != null) {
            recordStageLogAndAdvance(
                prc = linkedPrc,
                actionType = "MOVEMENT",
                acceptedQty = addOkQty,
                rejectedQty = addRejQty,
                nextStage = nextProcess.ifBlank { linkedPrc.currentStage },
                operatorName = vc.vendorName,
                machineName = "Outsource Jobwork",
                remark = "Inward from ${vc.challanNo}${if (remark.isNotBlank()) " — $remark" else ""}",
                stageNameOverride = vc.processName
            )
        }
        // Auto-post recoverable Bhukki / Turning Scrap into Store Scrap ledger when scrapWeight > 0
        if (scrapWeight > 0.0) {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val scrapDocNo = FinancialYearHelper.nextFyScopedDocNo(
                "SCR",
                fy,
                allStoreTxns.value.map { it.docNo },
                3
            )
            val scrapItemName = items.value.firstOrNull {
                it.itemName.contains("bhukki", ignoreCase = true) ||
                    (it.itemName.contains("scrap", ignoreCase = true) && it.category.contains("scrap", ignoreCase = true))
            }?.itemName ?: "Turning / Cutting Scrap (Bhukki)"
            val scrapLine = com.example.data.StoreLineItem(
                id = "scr_${System.currentTimeMillis()}",
                itemName = scrapItemName,
                itemCategory = "SCRAP",
                uom = "KG",
                location = "Scrap Yard",
                rack = "SCRAP-01",
                heatBatchNo = vc.batchNo,
                qty = StoreCatalog.round3(scrapWeight),
                remark = "Auto-posted Bhukki from Jobwork ${vc.challanNo} (${vc.vendorName})"
            )
            saveStoreTxn(
                StoreTxnRecord(
                    txnType = "OPENING_STOCK",
                    docNo = scrapDocNo,
                    txnDate = todayStr(),
                    grnType = "Jobwork",
                    partyName = vc.vendorName,
                    prcNo = vc.prcNo,
                    challanInvNo = vc.challanNo,
                    itemName = scrapItemName,
                    itemCategory = "SCRAP",
                    uom = "KG",
                    location = "Scrap Yard",
                    rack = "SCRAP-01",
                    heatBatchNo = vc.batchNo,
                    qty = StoreCatalog.round3(scrapWeight),
                    acceptedQty = StoreCatalog.round3(scrapWeight),
                    lineItemsText = StoreCatalog.serializeStoreLineItems(listOf(scrapLine)),
                    status = "COMPLETED",
                    remark = "Bhukki / Recoverable Scrap from ${vc.challanNo} (${vc.processName}); Process Loss: ${StoreCatalog.round3(processLost)} kg"
                )
            )
        }
        // Strict Job-Work QC Gate: auto-queue received outsourced parts into Vendor Inspection QC
        if (addOkQty > 0.0) {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val vqcNo = FinancialYearHelper.nextFyScopedDocNo("VQC", fy, allQcRecords.value.map { it.reportNo }, 3)
            saveQcRecord(
                QcRecord(
                    reportNo = vqcNo,
                    inspectionDate = todayStr(),
                    prcNo = vc.prcNo,
                    batchNo = vc.batchNo,
                    productName = vc.productName,
                    customerName = vc.vendorName,
                    testCategory = "VENDOR_INSPECTION",
                    testMethod = vc.processName.ifBlank { "JOBWORK_QC" },
                    standardSpec = "GVPL Outsource Mass-Balance & Dimensional QC",
                    inspectedQty = StoreCatalog.round3(addOkQty),
                    acceptedQty = 0.0,
                    rejectedQty = 0.0,
                    inspectorName = session.value.member?.displayName ?: "QA Engineer",
                    result = "PENDING",
                    remarks = "Auto-queued from Jobwork ${vc.challanNo} (${vc.vendorName}). Wt: ${StoreCatalog.round3(netWeightBefore)}kg -> ${StoreCatalog.round3(netWeightAfter)}kg, Bhukki: ${StoreCatalog.round3(scrapWeight)}kg, Loss: ${StoreCatalog.round3(processLost)}kg",
                    qcModule = "VENDOR_INSPECTION",
                    subStatus = "PENDING",
                    refDocNo = vc.challanNo,
                    partyName = vc.vendorName,
                    processName = vc.processName
                )
            )
        }
    }

    fun saveQcRecord(qc: QcRecord) {
        if (!requireModuleAction("Quality & NDT", if (qc.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val updates = mapOf(
                "reportNo" to qc.reportNo.trim().take(60),
                "inspectionDate" to qc.inspectionDate.trim().take(32),
                "prcNo" to qc.prcNo.trim().take(60),
                "batchNo" to qc.batchNo.trim().take(60),
                "heatNo" to qc.heatNo.trim().take(60),
                "productName" to qc.productName.trim().take(220),
                "customerName" to qc.customerName.trim().take(180),
                "testCategory" to qc.testCategory,
                "testMethod" to qc.testMethod.trim().take(80),
                "standardSpec" to qc.standardSpec.trim().take(120),
                "shellPressureBar" to qc.shellPressureBar,
                "seatPressureBar" to qc.seatPressureBar,
                "pneumaticPressureBar" to qc.pneumaticPressureBar,
                "holdTimeSec" to qc.holdTimeSec,
                "inspectedQty" to qc.inspectedQty,
                "acceptedQty" to qc.acceptedQty,
                "rejectedQty" to qc.rejectedQty,
                "inspectorName" to qc.inspectorName.trim().take(120),
                "result" to qc.result,
                "remarks" to qc.remarks.trim().take(500),
                "qcModule" to qc.qcModule.trim().ifBlank { "HYDRO_NDT" }.take(40),
                "subStatus" to qc.subStatus.trim().take(40),
                "refDocNo" to qc.refDocNo.trim().take(80),
                "partyName" to qc.partyName.trim().take(180),
                "processName" to qc.processName.trim().take(80),
                "machineName" to qc.machineName.trim().take(100),
                "operatorName" to qc.operatorName.trim().take(120),
                "inspectionTime" to qc.inspectionTime.trim().take(24),
                "samplingQty" to qc.samplingQty,
                "decision" to qc.decision.trim().take(60),
                "detailsJson" to qc.detailsJson.take(16000),
                "reportImageThumb" to qc.reportImageThumb.take(90000)
            )
            repository.saveDocument("qc_records", qc.id.ifBlank { null }, { u, m -> qc.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val nextQc = upsertOptimistic(allQcRecords.value, savedId, qc.copy(id = savedId)) { it.id }
                        syncItemOperationalCounters(qcRecordsOverride = nextQc)
                        showMessage("Saved Quality Record ${qc.reportNo} (${qc.result})")
                    },
                    onFailure = { showMessage("Quality save failed: ${it.localizedMessage}") }
                )
        }
    }

    /**
     * Cross-module Inward QC completion:
     * 1. Saves INWARD_QC record in qc_records.
     * 2. Updates the linked Store GRN status, acceptedQty, rejectedQty, and rack/location.
     * 3. Adjusts Item Master stock for rejected/short quantities relative to received GRN stock.
     */
    fun completeInwardQcFromGrn(
        grn: StoreTxnRecord,
        okQty: Double,
        rejectQty: Double,
        shortQty: Double,
        location: String,
        remark: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'W')) return
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val reportNo = FinancialYearHelper.nextFyScopedDocNo("IQC", fy, allQcRecords.value.map { it.reportNo }, 3)
        val details = com.example.data.QualityDetails(
            grnId = grn.id,
            grnType = grn.grnType.ifBlank { "Purchase" },
            poNo = grn.poNo,
            challanNo = grn.challanInvNo,
            challanDate = grn.challanInvDate,
            location = location.ifBlank { grn.rack.ifBlank { grn.location } },
            uom = grn.uom.ifBlank { "NOS" },
            price = grn.price,
            shortQty = shortQty
        )
        val qcRecord = QcRecord(
            reportNo = reportNo,
            inspectionDate = todayStr(),
            prcNo = grn.prcNo,
            batchNo = grn.heatBatchNo,
            heatNo = grn.heatBatchNo,
            productName = grn.itemName,
            customerName = grn.partyName,
            testCategory = "INWARD_QC",
            testMethod = "INWARD_RECEIVING_QC",
            standardSpec = grn.poNo.ifBlank { "GVPL Inward Spec" },
            inspectedQty = grn.qty,
            acceptedQty = okQty,
            rejectedQty = rejectQty,
            inspectorName = session.value.member?.displayName ?: "QA Engineer",
            result = when {
                rejectQty > 0.0 && okQty <= 0.0 -> "FAIL"
                rejectQty > 0.0 || shortQty > 0.0 -> "HOLD"
                else -> "PASS"
            },
            remarks = remark.trim(),
            qcModule = "INWARD_QC",
            subStatus = "DONE",
            refDocNo = grn.docNo,
            partyName = grn.partyName,
            detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(details)
        )
        saveQcRecord(qcRecord)
        // Sync back into Store GRN & stock
        val deduction = (rejectQty + shortQty).coerceAtLeast(0.0)
        completeStoreInspection(grn, okQty, deduction, location, remark)
    }

    /**
     * Cross-module Final Inspection Lot completion:
     * Saves the FIR completion in qc_records, updates PRC completedQty / pendingQcQty / status, credits FG Item stock, and syncs live counters.
     */
    fun completeFinalInspectionLot(
        lot: QcRecord,
        acceptedQty: Double,
        rejectedQty: Double,
        remark: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'M')) return
        val existingDetails = com.example.data.GvplQualityCatalog.parseDetails(lot.detailsJson)
        val updatedDetails = existingDetails.copy(movementQty = acceptedQty)
        val wasCompleted = lot.subStatus.equals("COMPLETED", ignoreCase = true)
        val completedLot = lot.copy(
            acceptedQty = acceptedQty,
            rejectedQty = rejectedQty,
            result = if (rejectedQty > 0.0 && acceptedQty <= 0.0) "FAIL" else "PASS",
            subStatus = "COMPLETED",
            qcModule = "FINAL_INSPECTION",
            remarks = remark.trim().ifBlank { lot.remarks },
            detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(updatedDetails)
        )
        viewModelScope.launch {
            val qcUpdates = mapOf(
                "acceptedQty" to completedLot.acceptedQty,
                "rejectedQty" to completedLot.rejectedQty,
                "result" to completedLot.result,
                "subStatus" to completedLot.subStatus,
                "qcModule" to completedLot.qcModule,
                "remarks" to completedLot.remarks,
                "detailsJson" to completedLot.detailsJson
            )
            repository.saveDocument("qc_records", completedLot.id.ifBlank { null }, { u, m -> completedLot.toCreateMap(u, m) }, qcUpdates)
                .fold(
                    onSuccess = { savedQcId ->
                        var nextPrcsOverride: List<PrcRecord>? = null
                        if (!wasCompleted && (acceptedQty > 0.0 || rejectedQty > 0.0)) {
                            val matchedPrc = allPrcs.value.firstOrNull { it.prcNo.equals(lot.prcNo, ignoreCase = true) }
                            if (matchedPrc != null) {
                                val nextCompleted = if (matchedPrc.qty > 0.0) {
                                    StoreCatalog.round3((matchedPrc.completedQty + acceptedQty).coerceIn(0.0, matchedPrc.qty))
                                } else {
                                    StoreCatalog.round3((matchedPrc.completedQty + acceptedQty).coerceAtLeast(0.0))
                                }
                                val nextPendingQc = StoreCatalog.round3((matchedPrc.pendingQcQty - acceptedQty - rejectedQty).coerceAtLeast(0.0))
                                val nextRej = StoreCatalog.round3(matchedPrc.rejectedQty + rejectedQty)
                                val nextStatus = if (matchedPrc.qty > 0.0 && (nextCompleted + nextRej) >= matchedPrc.qty && nextPendingQc <= 0.001) {
                                    "COMPLETED"
                                } else {
                                    matchedPrc.status
                                }
                                val updatedPrc = matchedPrc.copy(
                                    completedQty = nextCompleted,
                                    pendingQcQty = nextPendingQc,
                                    rejectedQty = nextRej,
                                    status = nextStatus
                                )
                                repository.saveDocument(
                                    "prcs",
                                    updatedPrc.id,
                                    { u, m -> updatedPrc.toCreateMap(u, m) },
                                    mapOf(
                                        "completedQty" to updatedPrc.completedQty,
                                        "pendingQcQty" to updatedPrc.pendingQcQty,
                                        "rejectedQty" to updatedPrc.rejectedQty,
                                        "status" to updatedPrc.status
                                    )
                                )
                                nextPrcsOverride = upsertOptimistic(allPrcs.value, updatedPrc.id, updatedPrc) { it.id }
                            }
                            if (acceptedQty > 0.0 && lot.productName.isNotBlank()) {
                                applyItemStockDeltas(mapOf(lot.productName to acceptedQty))
                            }
                        }
                        val nextQc = upsertOptimistic(allQcRecords.value, savedQcId, completedLot.copy(id = savedQcId)) { it.id }
                        syncItemOperationalCounters(prcsOverride = nextPrcsOverride, qcRecordsOverride = nextQc)
                        showMessage("Completed Final Inspection ${completedLot.reportNo} (${acceptedQty.toInt()} OK, ${rejectedQty.toInt()} Rej)")
                    },
                    onFailure = { showMessage("Final inspection save failed: ${it.localizedMessage}") }
                )
        }
    }

    /**
     * Cross-module Gauge -> QC Challan dispatch:
     * Moves a Gauge to IN_CALIBRATION (or ISSUED) and automatically logs a Pending QC Challan.
     */
    fun sendGaugeWithQcChallan(
        gauge: QcRecord,
        challanType: String,
        handoverTo: String,
        issueTo: String,
        remark: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'W')) return
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val chNo = FinancialYearHelper.nextFyScopedDocNo("QCH", fy, allQcRecords.value.map { it.reportNo }, 3)
        val gDet = com.example.data.GvplQualityCatalog.parseDetails(gauge.detailsJson)
        val targetStatus = if (challanType.equals("Calibration", ignoreCase = true)) "IN_CALIBRATION" else "ISSUED"
        val updatedGaugeDetails = gDet.copy(
            challanNo = chNo,
            challanDate = todayStr(),
            challanType = challanType,
            handoverTo = handoverTo.trim(),
            issueTo = issueTo.trim()
        )
        saveQcRecord(
            gauge.copy(
                subStatus = targetStatus,
                partyName = issueTo.trim(),
                operatorName = handoverTo.trim(),
                remarks = remark.trim().ifBlank { gauge.remarks },
                detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(updatedGaugeDetails)
            )
        )
        val chDetails = com.example.data.QualityDetails(
            challanNo = chNo,
            challanDate = todayStr(),
            challanType = challanType,
            handoverTo = handoverTo.trim(),
            issueTo = issueTo.trim(),
            gaugeCode = gDet.gaugeCode.ifBlank { gauge.refDocNo },
            linkedGaugeRecordId = gauge.id
        )
        saveQcRecord(
            QcRecord(
                reportNo = chNo,
                inspectionDate = todayStr(),
                productName = gauge.productName,
                testCategory = "QC_CHALLAN",
                testMethod = challanType,
                inspectorName = session.value.member?.displayName ?: "QA Engineer",
                result = "PENDING",
                remarks = remark.trim(),
                qcModule = "QC_CHALLAN",
                subStatus = "PENDING",
                refDocNo = gDet.gaugeCode.ifBlank { gauge.refDocNo },
                partyName = issueTo.trim(),
                operatorName = handoverTo.trim(),
                detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(chDetails)
            )
        )
    }

    /**
     * Completes a Pending QC Challan and automatically returns any linked Gauge back to IN_STOCK with refreshed calibration dates.
     */
    fun completeQcChallan(
        challan: QcRecord,
        certNo: String,
        calDate: String,
        remark: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'M')) return
        val chDet = com.example.data.GvplQualityCatalog.parseDetails(challan.detailsJson)
        saveQcRecord(
            challan.copy(
                subStatus = "COMPLETED",
                result = "PASS",
                remarks = remark.trim().ifBlank { challan.remarks },
                detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(
                    chDet.copy(certNo = certNo.trim(), calDate = calDate.trim())
                )
            )
        )
        val linkedGauge = allQcRecords.value.firstOrNull {
            com.example.data.GvplQualityCatalog.effectiveModule(it) == "GAUGE_STOCK" &&
                (it.id == chDet.linkedGaugeRecordId ||
                    (chDet.gaugeCode.isNotBlank() && it.refDocNo.equals(chDet.gaugeCode, ignoreCase = true)))
        }
        if (linkedGauge != null) {
            val gDet = com.example.data.GvplQualityCatalog.parseDetails(linkedGauge.detailsJson)
            val effectiveCalDate = calDate.trim().ifBlank { todayStr() }
            val nextDue = com.example.data.GvplQualityCatalog.computeNextDueDate(effectiveCalDate, gDet.frequencyMonths)
            saveQcRecord(
                linkedGauge.copy(
                    subStatus = "IN_STOCK",
                    result = "PASS",
                    detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(
                        gDet.copy(
                            certNo = certNo.trim().ifBlank { gDet.certNo },
                            calDate = effectiveCalDate,
                            dueDate = nextDue,
                            planDate = nextDue
                        )
                    )
                )
            )
        }
    }

    fun saveDispatch(dsp: DispatchRecord, syncStockAndOrder: Boolean = false) {
        if (!requireModuleAction("Packing & Dispatch", if (dsp.id.isBlank()) 'W' else 'M')) return
        val isCreate = dsp.id.isBlank()
        val prevDispatch = if (!isCreate) allDispatches.value.firstOrNull { it.id == dsp.id } else null
        val normalizedType = com.example.data.GvplSalesCatalog.effectiveDispatchType(dsp)
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        val normalized = dsp.copy(
            recordType = normalizedType,
            dispatchNo = dsp.dispatchNo.ifBlank {
                val pfx = if (normalizedType == "PACKING") "PP" else "DC"
                com.example.data.GvplSalesCatalog.nextDispatchDocNo(pfx, fyShort, allDispatches.value)
            },
            dispatchDate = dsp.dispatchDate.ifBlank { com.example.data.GvplSalesCatalog.todayIso() }
        )
        viewModelScope.launch {
            val updates = mapOf(
                "dispatchNo" to normalized.dispatchNo,
                "dispatchDate" to normalized.dispatchDate,
                "targetDate" to normalized.targetDate,
                "prcNo" to normalized.prcNo,
                "customerName" to normalized.customerName,
                "soNo" to normalized.soNo,
                "invoiceNo" to normalized.invoiceNo,
                "packingMaterial" to normalized.packingMaterial,
                "boxCount" to normalized.boxCount,
                "totalQty" to normalized.totalQty,
                "netWeightKg" to normalized.netWeightKg,
                "grossWeightKg" to normalized.grossWeightKg,
                "transportName" to normalized.transportName,
                "vehicleNo" to normalized.vehicleNo,
                "lrNo" to normalized.lrNo,
                "boxDetailsText" to normalized.boxDetailsText,
                "status" to normalized.status,
                "remark" to normalized.remark,
                "recordType" to normalized.recordType,
                "productName" to normalized.productName,
                "qtyPerBox" to normalized.qtyPerBox,
                "packingStandard" to normalized.packingStandard,
                "customerGstin" to normalized.customerGstin,
                "poNo" to normalized.poNo,
                "poDate" to normalized.poDate,
                "shipTo" to normalized.shipTo,
                "itemsJson" to normalized.itemsJson,
                "batchDetailsJson" to normalized.batchDetailsJson
            )
            repository.saveDocument("dispatches", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val savedDispatch = normalized.copy(id = savedId)
                        val combinedDispatches = upsertOptimistic(allDispatches.value, savedId, savedDispatch) { it.id }
                        val label = if (normalizedType == "PACKING") "Packing ${normalized.dispatchNo}" else "Delivery Challan ${normalized.dispatchNo}"
                        showMessage("Saved $label")
                        repository.recordAuditLog(
                            module = "Sales",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = normalized.dispatchNo,
                            summary = "$label for ${normalized.customerName} (Qty ${normalized.totalQty})"
                        )
                        var updatedSalesList = allSalesDocs.value
                        if (syncStockAndOrder && normalizedType == "DELIVERY_CHALLAN") {
                            val deltas = mutableMapOf<String, Double>()
                            fun accumulateDispatch(rec: DispatchRecord, sign: Double) {
                                if (rec.status.equals("CANCELLED", ignoreCase = true)) return
                                val lines = com.example.data.GvplSalesCatalog.parseSalesLines(rec.itemsJson)
                                if (lines.isNotEmpty()) {
                                    lines.forEach { ln ->
                                        val key = ln.itemName.trim().lowercase()
                                        if (key.isNotBlank() && ln.qty > 0.0) {
                                            deltas[key] = (deltas[key] ?: 0.0) + (ln.qty * sign)
                                        }
                                    }
                                } else if (rec.productName.isNotBlank() && rec.totalQty > 0.0) {
                                    val key = rec.productName.trim().lowercase()
                                    deltas[key] = (deltas[key] ?: 0.0) + (rec.totalQty * sign)
                                }
                            }
                            if (prevDispatch != null) accumulateDispatch(prevDispatch, +1.0)
                            accumulateDispatch(savedDispatch, -1.0)
                            applyItemStockDeltas(deltas)

                            val soUpdates = ItemCountersSync.evaluateSalesOrderCompletionUpdates(updatedSalesList, combinedDispatches)
                            soUpdates.forEach { (so, nextStatus) ->
                                repository.saveDocument(
                                    "sales_docs",
                                    so.id,
                                    { u, m -> so.copy(status = nextStatus).toCreateMap(u, m) },
                                    mapOf("status" to nextStatus)
                                )
                                updatedSalesList = updatedSalesList.map { if (it.id == so.id) so.copy(status = nextStatus) else it }
                            }
                        }
                        syncItemOperationalCounters(
                            dispatchesOverride = combinedDispatches,
                            salesDocsOverride = updatedSalesList
                        )
                    },
                    onFailure = { showMessage("Dispatch save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteDispatchWithReversal(dsp: DispatchRecord) {
        if (dsp.id.isBlank()) return
        if (!requireModuleAction("Packing & Dispatch", 'D')) return
        viewModelScope.launch {
            repository.deleteDocument("dispatches", dsp.id).fold(
                onSuccess = {
                    val remainingDispatches = allDispatches.value.filter { it.id != dsp.id }
                    var updatedSalesList = allSalesDocs.value
                    val isDc = com.example.data.GvplSalesCatalog.effectiveDispatchType(dsp) == "DELIVERY_CHALLAN"
                    if (isDc && !dsp.status.equals("CANCELLED", ignoreCase = true)) {
                        val deltas = mutableMapOf<String, Double>()
                        val lines = com.example.data.GvplSalesCatalog.parseSalesLines(dsp.itemsJson)
                        if (lines.isNotEmpty()) {
                            lines.forEach { ln ->
                                val key = ln.itemName.trim().lowercase()
                                if (key.isNotBlank() && ln.qty > 0.0) {
                                    deltas[key] = (deltas[key] ?: 0.0) + ln.qty
                                }
                            }
                        } else if (dsp.productName.isNotBlank() && dsp.totalQty > 0.0) {
                            val key = dsp.productName.trim().lowercase()
                            deltas[key] = (deltas[key] ?: 0.0) + dsp.totalQty
                        }
                        applyItemStockDeltas(deltas)

                        if (dsp.soNo.isNotBlank()) {
                            val linkedSo = updatedSalesList.firstOrNull {
                                it.docType.equals("SALES_ORDER", true) && it.docNo.equals(dsp.soNo, true)
                            }
                            if (linkedSo != null && linkedSo.status.equals("COMPLETED", true)) {
                                val mon = com.example.data.GvplSalesCatalog.buildOrderMonitorLines(
                                    listOf(linkedSo), items.value, allPrcs.value, remainingDispatches
                                )
                                if (mon.any { it.pendingQty > 0.001 }) {
                                    repository.saveDocument(
                                        "sales_docs",
                                        linkedSo.id,
                                        { u, m -> linkedSo.copy(status = "APPROVED").toCreateMap(u, m) },
                                        mapOf("status" to "APPROVED")
                                    )
                                    updatedSalesList = updatedSalesList.map {
                                        if (it.id == linkedSo.id) linkedSo.copy(status = "APPROVED") else it
                                    }
                                }
                            }
                        }
                    }
                    syncItemOperationalCounters(
                        dispatchesOverride = remainingDispatches,
                        salesDocsOverride = updatedSalesList
                    )
                    showMessage("Deleted ${dsp.dispatchNo}${if (isDc) " & reversed FG stock" else ""}")
                    repository.recordAuditLog("Sales", "DELETE", dsp.dispatchNo, "Deleted ${dsp.dispatchNo} with stock & SO reversal")
                },
                onFailure = { showMessage("Delete failed (Admin required): ${it.localizedMessage}") }
            )
        }
    }

    fun saveSalesDoc(doc: SalesDocRecord, markSourceCompletedId: String? = null) {
        val reqAct = if (doc.id.isBlank()) 'W' else 'M'
        val npdAllowed = doc.docType.equals("ENQUIRY", true) && !doc.id.isBlank() &&
            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "NPD", 'M')
        if (!npdAllowed && !requireModuleAction("Packing & Dispatch", reqAct)) return
        val actor = _session.value.member?.displayName?.ifBlank { "GVPL Sales" } ?: "GVPL Sales"
        val isCreate = doc.id.isBlank()
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        val prefix = when (doc.docType.uppercase()) {
            "QUOTATION" -> "SQ"
            "SALES_ORDER" -> "SO"
            else -> "SE"
        }
        val normalized = doc.copy(
            docNo = doc.docNo.ifBlank { com.example.data.GvplSalesCatalog.nextSalesDocNo(prefix, fyShort, allSalesDocs.value) },
            docDate = doc.docDate.ifBlank { com.example.data.GvplSalesCatalog.todayIso() },
            revNo = doc.revNo.ifBlank { "00" },
            createdByName = doc.createdByName.ifBlank { actor },
            updatedByName = actor
        )
        viewModelScope.launch {
            val updates = mapOf(
                "docType" to normalized.docType,
                "docNo" to normalized.docNo,
                "docDate" to normalized.docDate,
                "revNo" to normalized.revNo,
                "customerName" to normalized.customerName,
                "customerGstin" to normalized.customerGstin,
                "currency" to normalized.currency,
                "gstType" to normalized.gstType,
                "refNo" to normalized.refNo,
                "refDate" to normalized.refDate,
                "deliveryDate" to normalized.deliveryDate,
                "sourceDocId" to normalized.sourceDocId,
                "sourceDocNo" to normalized.sourceDocNo,
                "feasibleStatus" to normalized.feasibleStatus,
                "status" to normalized.status,
                "itemsJson" to normalized.itemsJson,
                "subTotal" to normalized.subTotal,
                "freightAmount" to normalized.freightAmount,
                "packingAmount" to normalized.packingAmount,
                "cgstAmount" to normalized.cgstAmount,
                "sgstAmount" to normalized.sgstAmount,
                "igstAmount" to normalized.igstAmount,
                "roundOffAmount" to normalized.roundOffAmount,
                "netAmount" to normalized.netAmount,
                "termsAndConditions" to normalized.termsAndConditions,
                "approvedBy" to normalized.approvedBy,
                "approvedDate" to normalized.approvedDate,
                "createdByName" to normalized.createdByName,
                "updatedByName" to normalized.updatedByName,
                "remark" to normalized.remark
            )
            repository.saveDocument("sales_docs", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        showMessage("Saved ${normalized.docType.replace('_', ' ')} ${normalized.docNo}")
                        repository.recordAuditLog(
                            module = "Sales",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = normalized.docNo,
                            summary = "${normalized.docType} ${normalized.docNo} (${normalized.customerName}) -> ${normalized.status}"
                        )
                        var nextSalesDocs = upsertOptimistic(allSalesDocs.value, savedId, normalized.copy(id = savedId)) { it.id }
                        // Update source Enquiry/Quotation status to COMPLETED if converted
                        if (!markSourceCompletedId.isNullOrBlank()) {
                            val src = allSalesDocs.value.firstOrNull { it.id == markSourceCompletedId }
                            if (src != null && src.status != "COMPLETED") {
                                repository.saveDocument(
                                    "sales_docs",
                                    src.id,
                                    { u, m -> src.copy(status = "COMPLETED").toCreateMap(u, m) },
                                    mapOf("status" to "COMPLETED", "updatedByName" to actor)
                                )
                                nextSalesDocs = nextSalesDocs.map { if (it.id == src.id) src.copy(status = "COMPLETED") else it }
                            }
                        }
                        if (normalized.docType == "SALES_ORDER") {
                            syncItemOperationalCounters(salesDocsOverride = nextSalesDocs)
                        }
                    },
                    onFailure = { showMessage("Sales save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteSalesDoc(doc: SalesDocRecord) {
        if (!requireModuleAction("Packing & Dispatch", 'D')) return
        if (doc.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteDocument("sales_docs", doc.id)
                .fold(
                    onSuccess = {
                        if (doc.docType == "SALES_ORDER") {
                            syncItemOperationalCounters(salesDocsOverride = allSalesDocs.value.filter { it.id != doc.id })
                        }
                        showMessage("Deleted ${doc.docNo}")
                        repository.recordAuditLog("Sales", "DELETE", doc.docNo, "Deleted ${doc.docType} ${doc.docNo}")
                    },
                    onFailure = { showMessage("Delete failed: ${it.localizedMessage}") }
                )
        }
    }

    fun approveNpdEnquiry(
        enquiry: SalesDocRecord,
        engineeringNote: String = "",
        promoteNewItems: Boolean = true
    ) {
        val s = _session.value
        val canNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'M') ||
            GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M')
        if (!canNpd) {
            showMessage("Read-Only / Access Denied: You do not have permission to approve NPD enquiries.")
            return
        }
        val actor = s.member?.displayName?.ifBlank { "GVPL NPD" } ?: "GVPL NPD"
        val cleanNote = engineeringNote.trim()
        val combinedRemark = buildString {
            append(enquiry.remark.trim())
            if (cleanNote.isNotBlank()) {
                if (isNotEmpty()) append(" | ")
                append("NPD Feasible ($actor): $cleanNote")
            }
        }
        val updated = enquiry.copy(
            feasibleStatus = "FEASIBLE",
            status = if (enquiry.status == "REGRETTED") "PENDING" else enquiry.status,
            approvedBy = actor,
            approvedDate = todayStr(),
            updatedByName = actor,
            remark = combinedRemark
        )
        viewModelScope.launch {
            repository.saveDocument(
                "sales_docs",
                updated.id,
                { u, m -> updated.toCreateMap(u, m) },
                mapOf(
                    "feasibleStatus" to updated.feasibleStatus,
                    "status" to updated.status,
                    "approvedBy" to updated.approvedBy,
                    "approvedDate" to updated.approvedDate,
                    "updatedByName" to actor,
                    "remark" to updated.remark
                )
            ).fold(
                onSuccess = {
                    var promoted = 0
                    if (promoteNewItems) {
                        val lines = com.example.data.GvplSalesCatalog.parseSalesLines(enquiry.itemsJson)
                        lines.forEach { ln ->
                            val matched = items.value.firstOrNull {
                                (ln.itemId.isNotBlank() && it.id == ln.itemId) || it.itemName.equals(ln.itemName, true)
                            }
                            if (matched != null && matched.enquiryStatus.equals("NEW_ENQUIRY", true)) {
                                repository.saveDocument(
                                    "items",
                                    matched.id,
                                    { u, m -> matched.copy(enquiryStatus = "EXISTING").toCreateMap(u, m) },
                                    mapOf("enquiryStatus" to "EXISTING")
                                )
                                promoted++
                            }
                        }
                    }
                    val suffix = if (promoted > 0) " ($promoted New Enquiry item(s) promoted to Existing)" else ""
                    showMessage("Approved NPD Feasibility for ${enquiry.docNo}$suffix")
                    repository.recordAuditLog(
                        module = "NPD",
                        action = "APPROVE",
                        docRef = enquiry.docNo,
                        summary = "Marked ${enquiry.docNo} (${enquiry.customerName}) FEASIBLE$suffix"
                    )
                },
                onFailure = { showMessage("NPD approval failed: ${it.localizedMessage}") }
            )
        }
    }

    fun rejectNpdEnquiry(
        enquiry: SalesDocRecord,
        reason: String,
        details: String = ""
    ) {
        val s = _session.value
        val canNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'M') ||
            GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M')
        if (!canNpd) {
            showMessage("Read-Only / Access Denied: You do not have permission to reject NPD enquiries.")
            return
        }
        val cleanReason = reason.trim().ifBlank { "Engineering Non-Feasible" }
        val cleanDetails = details.trim()
        val actor = s.member?.displayName?.ifBlank { "GVPL NPD" } ?: "GVPL NPD"
        val note = if (cleanDetails.isNotBlank()) "Non-Feasible ($cleanReason): $cleanDetails" else "Non-Feasible: $cleanReason"
        val combinedRemark = listOf(enquiry.remark.trim(), note).filter { it.isNotBlank() }.joinToString(" | ")
        viewModelScope.launch {
            repository.saveDocument(
                "sales_docs",
                enquiry.id,
                { u, m -> enquiry.copy(feasibleStatus = "NOT_FEASIBLE", status = "REGRETTED", updatedByName = actor, remark = combinedRemark).toCreateMap(u, m) },
                mapOf(
                    "feasibleStatus" to "NOT_FEASIBLE",
                    "status" to "REGRETTED",
                    "updatedByName" to actor,
                    "remark" to combinedRemark
                )
            ).fold(
                onSuccess = {
                    showMessage("Marked ${enquiry.docNo} as Not Feasible ($cleanReason)")
                    repository.recordAuditLog(
                        module = "NPD",
                        action = "REJECT",
                        docRef = enquiry.docNo,
                        summary = "Rejected ${enquiry.docNo} — $cleanReason"
                    )
                },
                onFailure = { showMessage("NPD reject failed: ${it.localizedMessage}") }
            )
        }
    }

    fun createPrcFromSalesOrder(order: SalesDocRecord, line: com.example.data.SalesLineItem, planQty: Double) {
        if (planQty <= 0.0) return
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val prcNo = ProductionCatalog.nextPrcNumber(allPrcs.value, fy)
        val matched = items.value.firstOrNull {
            (line.itemId.isNotBlank() && it.id == line.itemId) || it.itemName.equals(line.itemName, true)
        }
        savePrc(
            PrcRecord(
                prcNo = prcNo,
                prcDate = com.example.data.GvplSalesCatalog.todayIso(),
                targetDate = line.deliveryDate.ifBlank { order.deliveryDate },
                soNo = order.docNo,
                soDate = order.docDate,
                custPoNo = order.refNo,
                customerName = order.customerName,
                productName = line.itemName,
                valveCategory = matched?.category ?: "",
                mfgRoute = "REGULAR",
                prcType = "REGULAR",
                qty = planQty,
                completedQty = 0.0,
                currentStage = "Cutting",
                stageStockQty = planQty,
                status = "PLANNING",
                revisionNo = "R0",
                orderValue = planQty * line.price,
                instruction = "Code: ${line.itemCode.ifBlank { matched?.itemCode ?: "-" }} | Grade: ${line.materialGrade.ifBlank { matched?.materialGrade ?: "-" }}",
                remark = "Planned directly from Sales Order ${order.docNo} (Cust PO: ${order.refNo})"
            )
        )
    }

    fun createPurchaseIndentFromSalesOrder(order: SalesDocRecord, line: com.example.data.SalesLineItem, shortQty: Double) {
        if (shortQty <= 0.0) return
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val indentNo = GvplPurchaseCatalog.nextPurchaseDocNo(allPurchaseDocs.value, "INDENT", fy)
        val matched = items.value.firstOrNull {
            (line.itemId.isNotBlank() && it.id == line.itemId) || it.itemName.equals(line.itemName, true)
        }
        val uom = line.uom.ifBlank { matched?.uom ?: "NOS" }
        val rate = line.price.takeIf { it > 0.0 } ?: (matched?.price ?: 0.0)
        val gst = line.gstPercent.takeIf { it >= 0.0 } ?: (matched?.gstPercent ?: 18.0)
        val delDate = line.deliveryDate.ifBlank { order.deliveryDate.ifBlank { com.example.data.GvplSalesCatalog.todayIso() } }
        val purLine = PurchaseLineItem(
            id = "ln_1",
            itemType = when (matched?.itemType) {
                "FINISH_GOODS" -> "Finish Goods"
                "SEMI_FINISH" -> "Semi Finish"
                "CONSUMABLE" -> "Consumable"
                "PACKING_MATERIAL" -> "Packing Material"
                else -> "Raw Material"
            },
            itemName = line.itemName,
            hsnCode = line.hsnCode.ifBlank { matched?.hsnCode ?: "" },
            materialGrade = line.materialGrade.ifBlank { matched?.materialGrade ?: "" },
            uom = uom,
            qty = shortQty,
            rate = rate,
            gstPercent = gst,
            deliveryDate = delDate,
            remark = "From Sales Order ${order.docNo}"
        )
        val subTotal = GvplPurchaseCatalog.round2(shortQty * rate)
        savePurchaseDoc(
            PurchaseDocRecord(
                docType = "INDENT",
                docNo = indentNo,
                docDate = com.example.data.GvplSalesCatalog.todayIso(),
                deliveryDate = delDate,
                partyName = order.customerName.ifBlank { "Sales Dept" },
                refNo = order.docNo,
                refDate = order.docDate,
                itemName = line.itemName,
                uom = uom,
                orderQty = shortQty,
                pendingQty = shortQty,
                rate = rate,
                cgstPercent = gst / 2.0,
                sgstPercent = gst / 2.0,
                subTotal = subTotal,
                netAmount = GvplPurchaseCatalog.round2(subTotal * (1.0 + gst / 100.0)),
                status = "PENDING",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(purLine)),
                remark = "Material shortfall for Sales Order ${order.docNo} (${order.customerName}) FY ${fy.takeLast(5)}"
            )
        )
    }

    fun deleteRecord(collectionName: String, docId: String, label: String) {
        val moduleKey = GvplUserCatalog.collectionToModuleKey(collectionName)
        if (!requireModuleAction(moduleKey, 'D')) return
        val sess = _session.value
        val bypass = sess.isAdmin && legacyFlags.value.legacyAdminDeleteBypass
        if (!bypass) {
            val (resolvedLabel, links) = ReferentialIntegrity.findLinkedRecordsForMaster(
                collectionName = collectionName,
                recordId = docId,
                snapshot = integritySnapshot.value
            )
            if (links.isNotEmpty()) {
                _deleteBlockerState.value = DeleteBlockerState(
                    collectionName = collectionName,
                    recordId = docId,
                    targetLabel = resolvedLabel.ifBlank { label },
                    links = links
                )
                return
            }
        }
        viewModelScope.launch {
            repository.deleteDocument(collectionName, docId).fold(
                onSuccess = {
                    when (collectionName) {
                        "purchase_orders" -> syncItemOperationalCounters(purchaseDocsOverride = allPurchaseDocs.value.filter { it.id != docId })
                        "prcs" -> syncItemOperationalCounters(prcsOverride = allPrcs.value.filter { it.id != docId })
                        "qc_records" -> syncItemOperationalCounters(qcRecordsOverride = allQcRecords.value.filter { it.id != docId })
                        "sales_docs" -> syncItemOperationalCounters(salesDocsOverride = allSalesDocs.value.filter { it.id != docId })
                        "dispatches" -> syncItemOperationalCounters(dispatchesOverride = allDispatches.value.filter { it.id != docId })
                        "store_transactions" -> syncItemOperationalCounters(storeTxnsOverride = allStoreTxns.value.filter { it.id != docId })
                    }
                    showMessage("Deleted $label")
                    repository.recordAuditLog(collectionName, "DELETE", label, "Deleted $label")
                },
                onFailure = { showMessage("Delete failed (Admin required): ${it.localizedMessage}") }
            )
        }
    }

    fun dismissDeleteBlocker() {
        _deleteBlockerState.value = null
    }

    // --- ERP HEALTH DIAGNOSTICS & AUTO-FIX ---

    fun openAutoFixDialog() {
        _showAutoFixDialog.value = true
    }

    fun closeAutoFixDialog() {
        _showAutoFixDialog.value = false
    }

    fun applyAutoFixIssues(selectedIds: Set<String>? = null) {
        val fixable = diagnosticIssues.value.filter {
            it.autoFixable && it.patches.isNotEmpty() && (selectedIds == null || it.id in selectedIds)
        }
        if (fixable.isEmpty()) {
            showMessage("No auto-fixable issues selected.")
            return
        }
        val patches = fixable.flatMap { it.patches }
        val undoTime = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
        viewModelScope.launch {
            _isApplyingAutoFix.value = true
            repository.applyDiagnosticPatchesBatch(patches).fold(
                onSuccess = { count ->
                    _lastAutoFixUndo.value = AutoFixUndoEntry(
                        appliedAt = undoTime,
                        patches = patches,
                        summary = "${fixable.size} issue(s) across $count record(s)"
                    )
                    showMessage("Auto-Fixed ${fixable.size} ERP issue(s) ($count record(s) synced).")
                    repository.recordAuditLog("Auto-Fix", "UPDATE", "$count patches", "Applied safe ERP repairs: ${fixable.joinToString { it.title }.take(300)}")
                },
                onFailure = { showMessage("Auto-Fix failed: ${it.localizedMessage}") }
            )
            _isApplyingAutoFix.value = false
        }
    }

    fun undoLastAutoFix() {
        val undo = _lastAutoFixUndo.value ?: return
        val revertPatches = undo.patches.map { p ->
            DiagnosticPatch(
                collectionName = p.collectionName,
                docId = p.docId,
                docRef = p.docRef,
                fields = p.previousFields,
                previousFields = p.fields
            )
        }
        viewModelScope.launch {
            _isApplyingAutoFix.value = true
            repository.applyDiagnosticPatchesBatch(revertPatches).fold(
                onSuccess = { count ->
                    _lastAutoFixUndo.value = null
                    showMessage("Reverted last Auto-Fix ($count record(s) restored).")
                    repository.recordAuditLog("Auto-Fix", "UPDATE", "Undo $count", "Reverted Auto-Fix applied at ${undo.appliedAt}")
                },
                onFailure = { showMessage("Undo failed: ${it.localizedMessage}") }
            )
            _isApplyingAutoFix.value = false
        }
    }

    // --- AI SETTINGS, SHARED WORKSPACE KEY, LEGACY FLAGS & OPERATIONAL AGENT ---

    fun saveAiSettings(
        apiKey: String,
        model: String,
        keyPreference: AiKeyPreference = aiSettings.value.keyPreference,
        agentEnabled: Boolean = aiSettings.value.agentEnabled
    ) {
        viewModelScope.launch {
            aiRepository.saveSettings(apiKey, model, keyPreference, agentEnabled)
            showMessage("Saved device AI Settings (Model: $model)")
        }
    }

    fun saveSharedAiConfig(
        sharedApiKey: String,
        defaultModel: String,
        workspaceKeyEnabled: Boolean,
        aiAgentEnabled: Boolean
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Admins can update Shared Workspace AI Key.")
            return
        }
        viewModelScope.launch {
            val current = sharedAiConfig.value ?: SharedAiConfig()
            val actor = _session.value.member?.displayName ?: "Admin"
            repository.saveSharedAiConfig(
                current.copy(
                    sharedApiKey = sharedApiKey.trim(),
                    defaultModel = defaultModel.ifBlank { ErpConstants.AI_MODELS.first() },
                    workspaceKeyEnabled = workspaceKeyEnabled,
                    aiAgentEnabled = aiAgentEnabled
                ),
                updatedByName = actor
            ).fold(
                onSuccess = {
                    showMessage("Saved Shared Workspace AI Config to Firestore.")
                    repository.recordAuditLog("AI Settings", "SETTINGS", "ai_config/main", "Updated workspace AI config (sharedKeyEnabled=$workspaceKeyEnabled)")
                },
                onFailure = { showMessage("Failed to save Workspace AI Config: ${it.localizedMessage}") }
            )
        }
    }

    fun saveLegacyFlags(flags: LegacyFeatureFlags) {
        if (!_session.value.isAdmin) {
            showMessage("Admin role required to change Legacy Feature toggles.")
            return
        }
        viewModelScope.launch {
            val current = sharedAiConfig.value ?: SharedAiConfig()
            val actor = _session.value.member?.displayName ?: "Admin"
            repository.saveSharedAiConfig(
                current.copy(legacyFeatureFlags = flags),
                updatedByName = actor
            ).fold(
                onSuccess = {
                    showMessage("Saved Legacy Feature toggles to Firestore.")
                    repository.recordAuditLog("App Settings", "SETTINGS", "Legacy Flags", "Updated disabled-by-default legacy toggles")
                },
                onFailure = { showMessage("Legacy toggle save failed: ${it.localizedMessage}") }
            )
        }
    }

    fun clearAiApiKey() {
        viewModelScope.launch {
            aiRepository.clearApiKey()
            _aiTestResult.value = null
            showMessage("Cleared personal Gemini API Key on this device")
        }
    }

    fun testAiConnection(apiKey: String, model: String, forceFirebaseAi: Boolean = false) {
        viewModelScope.launch {
            _aiTesting.value = true
            val resolved = effectiveAiCredentials.value
            val useFb = forceFirebaseAi || (apiKey.isBlank() && resolved.useFirebaseAi)
            val effectiveKey = if (useFb) "" else apiKey.trim().ifBlank { resolved.apiKey }
            _aiTestResult.value = aiRepository.testConnection(effectiveKey, model, useFirebaseAi = useFb)
            _aiTesting.value = false
        }
    }

    fun buildLiveErpContextSnapshot(): String {
        val k = dashboardKpis.value
        val fmt = DecimalFormat("#,##0.00")
        val topShortages = items.value
            .filter { it.netShortage > 0.0 }
            .sortedByDescending { it.netShortage }
            .take(8)
            .joinToString("\n") { "- ${it.itemName}: Demand ${it.demandQty}, Stock ${it.stockQty}, WIP ${it.wipQty}, Net Shortage ${it.netShortage} ${it.uom}" }
        val activePrcs = prcs.value.take(10).joinToString("\n") {
            "- ${it.prcNo} (${it.status}) | ${it.customerName} | ${it.productName} | Stage: ${it.currentStage} | Qty: ${it.completedQty}/${it.qty} (Rej: ${it.rejectedQty})"
        }
        val openVcs = outsourceChallans.value.filter { it.status == "PENDING" }.joinToString("\n") {
            "- ${it.challanNo} | Vendor: ${it.vendorName} | ${it.processName} | Pending: ${it.pendingQty}/${it.challanQty} | Mat Value: INR ${fmt.format(it.materialValue)}"
        }
        val qcSummary = qcRecords.value.take(6).joinToString("\n") {
            "- ${it.reportNo} | ${it.prcNo} | ${it.testMethod} | Insp: ${it.inspectedQty}, Pass: ${it.acceptedQty}, Rej: ${it.rejectedQty} | Result: ${it.result}"
        }
        val diagSummary = diagnosticIssues.value.take(8).joinToString("\n") {
            "- [${it.severity}] ${it.title}: ${it.beforeSummary} -> ${it.afterSummary}"
        }
        return """
            Company: ${companyInfo.value.companyName} (FY ${selectedFinancialYear.value}, Rajkot)
            Totals: Items=${items.value.size}, Parties=${parties.value.size}, ConfigMasters=${configMasters.value.size}, PRCs=${prcs.value.size}, POs=${purchaseDocs.value.size}
            KPIs: Total Orders=${k.totalOrders}, Avg Order Value=INR ${fmt.format(k.orderAvgValue)}, Conversion=${fmt.format(k.conversionRatePct)}%, Delay Dispatches=${k.delayDispatchCount}, Stock Value=INR ${fmt.format(k.inventoryValue)}, OEE=${fmt.format(k.oeePct)}%, Defect Rate=${fmt.format(k.defectRatePct)}%
            Active PRCs:
            ${activePrcs.ifBlank { "None" }}
            MRP Shortages:
            ${topShortages.ifBlank { "No shortages" }}
            Pending Outsource Challans:
            ${openVcs.ifBlank { "None" }}
            Recent QC/NDT & Hydrostatic Tests:
            ${qcSummary.ifBlank { "None" }}
            ERP Health Diagnostics (${diagnosticIssues.value.size}):
            ${diagSummary.ifBlank { "All Healthy" }}
        """.trimIndent()
    }

    fun sendAiAssistantPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        val nowTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        _aiMessages.value = _aiMessages.value + AiChatMessage(isUser = true, content = clean, timestamp = nowTime)
        viewModelScope.launch {
            _aiGenerating.value = true
            _aiStreamingText.value = null
            val resolved = effectiveAiCredentials.value
            val useAgent = aiSettings.value.agentEnabled &&
                (sharedAiConfig.value?.aiAgentEnabled ?: true) &&
                !legacyFlags.value.legacyStaticAiMode

            val result = aiRepository.streamAgentResponse(
                apiKey = resolved.apiKey,
                model = resolved.model,
                erpContextSummary = buildLiveErpContextSnapshot(),
                userPrompt = clean,
                agentEnabled = useAgent,
                useFirebaseAi = resolved.useFirebaseAi,
                onPartialText = { partial ->
                    _aiStreamingText.value = partial
                }
            )
            _aiStreamingText.value = null
            _aiGenerating.value = false
            val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val msg = result.fold(
                onSuccess = { res ->
                    AiChatMessage(
                        isUser = false,
                        content = res.text,
                        timestamp = replyTime,
                        actions = res.actions,
                        modelUsed = res.modelUsed
                    )
                },
                onFailure = { err ->
                    AiChatMessage(
                        isUser = false,
                        content = "AI Assistant Error (${resolved.model}): ${err.localizedMessage ?: "Verify connection or check AI Settings."}",
                        timestamp = replyTime,
                        modelUsed = resolved.model
                    )
                }
            )
            _aiMessages.value = _aiMessages.value + msg
        }
    }

    fun executeAgentAction(action: AgentAction, onDismissAssistant: () -> Unit = {}) {
        when (action.type.uppercase()) {
            "OPEN_AUTOFIX" -> {
                onDismissAssistant()
                openAutoFixDialog()
            }
            "NAVIGATE" -> {
                onDismissAssistant()
                navigateTo(action.destination ?: ErpDestination.DASHBOARD, action.subSection)
            }
            "OPEN_PR" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.PURCHASE, "INDENT")
            }
            "OPEN_PRC" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.PRODUCTION, "SOP_DESK")
            }
            "OPEN_OUTSOURCE" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.PRODUCTION, "OUTSOURCE")
            }
            "OPEN_QC" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.QUALITY_NDT)
            }
            "OPEN_MAINTENANCE" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.MAINTENANCE)
            }
            "OPEN_SALES" -> {
                _agentDraftAction.value = action
                onDismissAssistant()
                navigateTo(ErpDestination.SALES)
            }
            else -> {
                onDismissAssistant()
                action.destination?.let { navigateTo(it, action.subSection) }
            }
        }
    }

    fun clearAiChat() {
        _aiMessages.value = emptyList()
    }

    fun setScreenCopilotLanguage(language: ScreenCopilotLanguage) {
        _screenCopilotLanguage.value = language
    }

    fun clearScreenCopilotChat() {
        _screenCopilotMessages.value = emptyList()
        _lastAnalyzedScreenKey.value = ""
    }

    fun currentScreenContextSnapshot(): ScreenContextSnapshot = ScreenContextBuilder.build(
        destination = _activeDestination.value,
        financialYear = selectedFinancialYear.value,
        companyInfo = companyInfo.value,
        subSectionHint = _screenSubSectionHint.value,
        searchHint = _screenFilterHint.value,
        extraSummaryHint = _screenExtraSummaryHint.value,
        items = items.value,
        parties = parties.value,
        configMasters = configMasters.value,
        employees = employees.value,
        members = members.value,
        purchaseDocs = purchaseDocs.value,
        storeTxns = storeTxns.value,
        prcs = prcs.value,
        processLogs = processLogs.value,
        outsourceChallans = outsourceChallans.value,
        qcRecords = qcRecords.value,
        salesDocs = salesDocs.value,
        dispatches = dispatches.value,
        shiftAttendance = shiftAttendance.value,
        machineDowntime = machineDowntime.value,
        diagnostics = diagnosticIssues.value,
        smartAlerts = smartAlerts.value
    )

    fun analyzeCurrentScreenIfNeeded(force: Boolean = false, attachedBitmap: Bitmap? = null) {
        if (_screenCopilotGenerating.value) return
        val snapshot = currentScreenContextSnapshot()
        if (!force && _screenCopilotMessages.value.isNotEmpty() && _lastAnalyzedScreenKey.value == snapshot.screenKey) {
            return
        }
        val autoPrompt =
            "Is screen par jo live data aur active controls dikh rahe hain uska Executive Summary, Key Findings / Data Breakdown table, aur koi missing field, mismatch, alert ya next action item ho toh structured report banao."
        sendScreenCopilotPrompt(
            prompt = autoPrompt,
            attachedBitmap = attachedBitmap,
            isAutoAnalysis = true
        )
    }

    fun sendScreenCopilotPrompt(
        prompt: String,
        attachedBitmap: Bitmap? = null,
        isAutoAnalysis: Boolean = false
    ) {
        val clean = prompt.trim()
        if (clean.isBlank() || _screenCopilotGenerating.value) return
        val resolved = effectiveAiCredentials.value
        val snapshot = currentScreenContextSnapshot()
        val nowTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val previewThumb = attachedBitmap?.let { bmp ->
            val maxDim = 280f
            val scale = minOf(1f, maxDim / maxOf(bmp.width, bmp.height).toFloat())
            if (scale < 1f) {
                Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * scale).toInt()), maxOf(1, (bmp.height * scale).toInt()), true)
            } else {
                bmp
            }
        }

        val userDisplayText = if (isAutoAnalysis) "Auto-Analyze Screen: ${snapshot.screenTitle}" else clean
        val historyForCall = _screenCopilotMessages.value
        _screenCopilotMessages.value = _screenCopilotMessages.value + ScreenCopilotMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            content = userDisplayText,
            timestamp = nowTime,
            screenTitle = snapshot.screenTitle,
            thumbnail = previewThumb
        )
        _lastAnalyzedScreenKey.value = snapshot.screenKey

        viewModelScope.launch {
            _screenCopilotGenerating.value = true
            _screenCopilotStreamingText.value = null
            val useAgent = aiSettings.value.agentEnabled &&
                (sharedAiConfig.value?.aiAgentEnabled ?: true) &&
                !legacyFlags.value.legacyStaticAiMode

            val result = aiRepository.streamScreenCopilotResponse(
                apiKey = resolved.apiKey,
                model = resolved.model,
                screenContext = snapshot.contextText,
                userPrompt = clean,
                history = historyForCall,
                attachedBitmap = attachedBitmap,
                agentEnabled = useAgent,
                languageMode = _screenCopilotLanguage.value,
                useFirebaseAi = resolved.useFirebaseAi,
                onPartialText = { partial ->
                    _screenCopilotStreamingText.value = partial
                }
            )
            _screenCopilotStreamingText.value = null
            _screenCopilotGenerating.value = false

            val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val msg = result.fold(
                onSuccess = { res ->
                    ScreenCopilotMessage(
                        id = "a_${System.currentTimeMillis()}",
                        isUser = false,
                        content = res.text,
                        timestamp = replyTime,
                        screenTitle = snapshot.screenTitle,
                        questionAsked = if (isAutoAnalysis) "Auto Screen Analysis" else clean,
                        actions = res.actions,
                        modelUsed = res.modelUsed
                    )
                },
                onFailure = { err ->
                    ScreenCopilotMessage(
                        id = "e_${System.currentTimeMillis()}",
                        isUser = false,
                        content = "Screen analysis error (${resolved.model}): ${err.localizedMessage ?: "Verify connection or check AI Settings."}",
                        timestamp = replyTime,
                        screenTitle = snapshot.screenTitle,
                        modelUsed = resolved.model,
                        isError = true
                    )
                }
            )
            _screenCopilotMessages.value = _screenCopilotMessages.value + msg
        }
    }

    // --- SHIFT ATTENDANCE, MACHINE DOWNTIME, AUDIT LOGS & FULL BACKUP ---

    fun saveShiftAttendance(record: ShiftAttendanceRecord) {
        if (!requireModuleAction("Production", if (record.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val updates = mapOf(
                "attendanceDate" to record.attendanceDate,
                "empCode" to record.empCode,
                "employeeName" to record.employeeName,
                "department" to record.department,
                "shift" to record.shift,
                "checkInTime" to record.checkInTime,
                "checkOutTime" to record.checkOutTime,
                "overtimeHours" to record.overtimeHours,
                "machineName" to record.machineName,
                "status" to record.status,
                "remark" to record.remark
            )
            val isCreate = record.id.isBlank()
            repository.saveDocument("shift_attendance", record.id.ifBlank { null }, { u, m -> record.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved attendance for ${record.employeeName} (${record.status})")
                        repository.recordAuditLog(
                            module = "Shift Attendance",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = record.empCode,
                            summary = "${record.employeeName} marked ${record.status} (${record.shift}, OT ${record.overtimeHours}h)"
                        )
                    },
                    onFailure = { showMessage("Attendance save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun saveMachineDowntime(record: MachineDowntimeRecord) {
        if (!requireModuleAction("Maintenance", if (record.id.isBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val normalizedType = com.example.data.GvplMaintenanceCatalog.effectiveRecordType(record)
            val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
            val normalized = record.copy(
                recordType = normalizedType,
                logNo = record.logNo.ifBlank {
                    val prefix = if (normalizedType == "PM_PLAN") "PM" else "BD"
                    com.example.data.GvplMaintenanceCatalog.nextMaintenanceDocNo(prefix, fyShort, machineDowntime.value)
                },
                logDate = record.logDate.ifBlank { com.example.data.GvplMaintenanceCatalog.todayIso() }
            )
            val updates = mapOf(
                "logNo" to normalized.logNo,
                "logDate" to normalized.logDate,
                "machineName" to normalized.machineName,
                "department" to normalized.department,
                "category" to normalized.category,
                "startTime" to normalized.startTime,
                "endTime" to normalized.endTime,
                "downtimeMinutes" to normalized.downtimeMinutes,
                "reportedBy" to normalized.reportedBy,
                "rootCause" to normalized.rootCause,
                "actionTaken" to normalized.actionTaken,
                "status" to normalized.status,
                "recordType" to normalized.recordType,
                "prcNo" to normalized.prcNo,
                "idleReason" to normalized.idleReason,
                "activityName" to normalized.activityName,
                "frequency" to normalized.frequency,
                "lastMaintenanceDate" to normalized.lastMaintenanceDate,
                "dueDate" to normalized.dueDate,
                "scheduleDate" to normalized.scheduleDate,
                "workflowStage" to normalized.workflowStage,
                "assignedTo" to normalized.assignedTo,
                "vendorName" to normalized.vendorName,
                "sparesJson" to normalized.sparesJson,
                "remark" to normalized.remark
            )
            val isCreate = normalized.id.isBlank()
            repository.saveDocument("machine_downtime", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val label = if (normalizedType == "PM_PLAN") "PM Plan ${normalized.logNo}" else "Breakdown ${normalized.logNo}"
                        showMessage("Saved $label (${normalized.machineName})")
                        repository.recordAuditLog(
                            module = "Maintenance",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = normalized.logNo,
                            summary = "${normalized.machineName} ${normalized.activityName.ifBlank { normalized.category }} -> ${normalized.status}${if (normalized.workflowStage.isNotBlank()) " (${normalized.workflowStage})" else ""}"
                        )
                    },
                    onFailure = { showMessage("Maintenance save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteMachineDowntime(record: MachineDowntimeRecord) {
        if (!requireModuleAction("Maintenance", 'D')) return
        if (record.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteDocument("machine_downtime", record.id)
                .fold(
                    onSuccess = {
                        showMessage("Deleted maintenance entry ${record.logNo}")
                        repository.recordAuditLog(
                            module = "Maintenance",
                            action = "DELETE",
                            docRef = record.logNo,
                            summary = "Deleted ${record.recordType} for ${record.machineName}"
                        )
                    },
                    onFailure = { showMessage("Delete failed: ${it.localizedMessage}") }
                )
        }
    }

    fun bulkSchedulePmPlans(
        rows: List<com.example.data.ComputedDuePmRow>,
        scheduleDate: String,
        assignedTo: String,
        vendorName: String,
        remark: String
    ) {
        if (!requireModuleAction("Maintenance", 'W')) return
        if (rows.isEmpty()) return
        val actor = _session.value.member?.displayName?.ifBlank { "Maintenance" } ?: "Maintenance"
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        viewModelScope.launch {
            var count = 0
            val existingList = machineDowntime.value.toMutableList()
            rows.forEach { row ->
                val existingDoc = if (row.existingRecordId.isNotBlank()) {
                    existingList.firstOrNull { it.id == row.existingRecordId }
                } else null
                val base = existingDoc ?: MachineDowntimeRecord(
                    logNo = com.example.data.GvplMaintenanceCatalog.nextMaintenanceDocNo("PM", fyShort, existingList),
                    logDate = com.example.data.GvplMaintenanceCatalog.todayIso(),
                    machineName = row.machineName,
                    department = "Production",
                    category = "PREVENTIVE",
                    reportedBy = actor,
                    recordType = "PM_PLAN",
                    activityName = row.activityName,
                    frequency = row.frequency,
                    lastMaintenanceDate = row.lastMaintenanceDate,
                    dueDate = row.dueDate
                )
                val updated = base.copy(
                    recordType = "PM_PLAN",
                    scheduleDate = scheduleDate.trim(),
                    assignedTo = assignedTo.trim(),
                    vendorName = vendorName.trim(),
                    remark = remark.trim(),
                    status = "IN_REPAIR",
                    workflowStage = "PLAN_REQUEST"
                )
                val updates = mapOf(
                    "logNo" to updated.logNo,
                    "logDate" to updated.logDate,
                    "machineName" to updated.machineName,
                    "department" to updated.department,
                    "category" to updated.category,
                    "startTime" to updated.startTime,
                    "endTime" to updated.endTime,
                    "downtimeMinutes" to updated.downtimeMinutes,
                    "reportedBy" to updated.reportedBy,
                    "rootCause" to updated.rootCause,
                    "actionTaken" to updated.actionTaken,
                    "status" to updated.status,
                    "recordType" to updated.recordType,
                    "prcNo" to updated.prcNo,
                    "idleReason" to updated.idleReason,
                    "activityName" to updated.activityName,
                    "frequency" to updated.frequency,
                    "lastMaintenanceDate" to updated.lastMaintenanceDate,
                    "dueDate" to updated.dueDate,
                    "scheduleDate" to updated.scheduleDate,
                    "workflowStage" to updated.workflowStage,
                    "assignedTo" to updated.assignedTo,
                    "vendorName" to updated.vendorName,
                    "sparesJson" to updated.sparesJson,
                    "remark" to updated.remark
                )
                val res = repository.saveDocument("machine_downtime", updated.id.ifBlank { null }, { u, m -> updated.toCreateMap(u, m) }, updates)
                if (res.isSuccess) {
                    count++
                    existingList.add(updated)
                }
            }
            if (count > 0) {
                showMessage("Scheduled $count Preventive Maintenance plan(s) for $scheduleDate -> sent to Production Request.")
                repository.recordAuditLog("Maintenance", "SCHEDULE", "PM-BULK", "Bulk scheduled $count PM tasks for $scheduleDate")
            }
        }
    }

    fun syncMaintenanceSparesBatch(
        rec: MachineDowntimeRecord,
        spares: List<com.example.data.MaintenanceSpareItem>
    ) {
        val validSpares = spares.filter { it.itemName.isNotBlank() && it.qty > 0.0 }
        if (validSpares.isEmpty()) return
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val fyShort = fy.takeLast(5).ifBlank { "26-27" }
        val todayIso = com.example.data.GvplMaintenanceCatalog.todayIso()
        val refDocNo = rec.logNo.ifBlank { "MNT" }
        val defaultIssuedTo = rec.assignedTo.ifBlank { _session.value.member?.displayName ?: "Maintenance" }
        viewModelScope.launch {
            val workingStore = allStoreTxns.value.toMutableList()
            val workingPurchase = allPurchaseDocs.value.toMutableList()
            val stockDeltas = mutableMapOf<String, Double>()
            var storeCount = 0
            var indentCount = 0

            validSpares.forEach { sp ->
                val matched = items.value.firstOrNull { it.itemName.equals(sp.itemName.trim(), true) }
                val uom = sp.uom.ifBlank { matched?.uom?.ifBlank { "NOS" } ?: "NOS" }
                when (sp.source) {
                    "STORE_ISSUE" -> {
                        if (!canCurrentUserWrite("Store")) return@forEach
                        val nextNo = FinancialYearHelper.nextFyScopedDocNo(
                            prefix = "MI",
                            fy = fyShort,
                            existingDocNos = workingStore.filter { it.txnType == "TOOL_ISSUE" }.map { it.docNo },
                            padDigits = 3
                        )
                        val txn = StoreTxnRecord(
                            txnType = "TOOL_ISSUE",
                            docNo = nextNo,
                            txnDate = todayIso,
                            partyName = rec.machineName.trim(),
                            prcNo = refDocNo,
                            itemName = sp.itemName.trim(),
                            itemCategory = matched?.category?.ifBlank { "Maintenance Spares" } ?: "Maintenance Spares",
                            uom = uom,
                            qty = sp.qty,
                            stockBefore = matched?.stockQty ?: 0.0,
                            price = matched?.price ?: 0.0,
                            issuedTo = defaultIssuedTo,
                            status = "ISSUED",
                            remark = "Maintenance spare issued for ${rec.machineName} (Ref: $refDocNo)"
                        )
                        repository.saveDocument("store_transactions", null, { u, m -> txn.toCreateMap(u, m) }).onSuccess { sid ->
                            workingStore.add(txn.copy(id = sid))
                            val k = sp.itemName.trim().lowercase()
                            stockDeltas[k] = (stockDeltas[k] ?: 0.0) - sp.qty
                            storeCount++
                        }
                    }
                    "PURCHASE_INDENT" -> {
                        if (!canCurrentUserWrite("Purchase")) return@forEach
                        val indNo = GvplPurchaseCatalog.nextPurchaseDocNo(workingPurchase, "INDENT", fy)
                        val rate = matched?.price ?: 0.0
                        val gst = matched?.gstPercent ?: 18.0
                        val sub = GvplPurchaseCatalog.round2(sp.qty * rate)
                        val line = PurchaseLineItem(
                            id = "ln_1",
                            itemType = when (matched?.itemType) {
                                "RAW_MATERIAL" -> "Raw Material"
                                "SEMI_FINISH" -> "Semi Finish"
                                "FINISH_GOODS" -> "Finish Goods"
                                "PACKING_MATERIAL" -> "Packing Material"
                                else -> "Consumable"
                            },
                            itemName = sp.itemName.trim(),
                            hsnCode = matched?.hsnCode ?: "",
                            materialGrade = matched?.materialGrade ?: "",
                            uom = uom,
                            qty = sp.qty,
                            rate = rate,
                            gstPercent = gst,
                            deliveryDate = todayIso,
                            remark = "Maintenance Spare for ${rec.machineName} ($refDocNo)"
                        )
                        val ind = PurchaseDocRecord(
                            docType = "INDENT",
                            docNo = indNo,
                            docDate = todayIso,
                            deliveryDate = todayIso,
                            partyName = "Maintenance Dept",
                            refNo = refDocNo,
                            refDate = todayIso,
                            itemName = sp.itemName.trim(),
                            uom = uom,
                            orderQty = sp.qty,
                            pendingQty = sp.qty,
                            rate = rate,
                            cgstPercent = gst / 2.0,
                            sgstPercent = gst / 2.0,
                            subTotal = sub,
                            netAmount = GvplPurchaseCatalog.round2(sub * (1.0 + gst / 100.0)),
                            status = "PENDING",
                            lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(line)),
                            remark = "Maintenance Spare Requirement for ${rec.machineName} ($refDocNo)"
                        )
                        repository.saveDocument("purchase_orders", null, { u, m -> ind.toCreateMap(u, m) }).onSuccess { pid ->
                            workingPurchase.add(ind.copy(id = pid))
                            indentCount++
                        }
                    }
                }
            }
            if (stockDeltas.isNotEmpty()) {
                applyItemStockDeltas(stockDeltas)
            }
            if (indentCount > 0 || storeCount > 0) {
                syncItemOperationalCounters(
                    purchaseDocsOverride = workingPurchase,
                    storeTxnsOverride = workingStore
                )
                showMessage("Synced maintenance spares: $storeCount Store Issue(s), $indentCount Purchase Indent(s)")
            }
        }
    }

    fun issueMaintenanceSpareFromStore(
        itemName: String,
        qty: Double,
        uom: String,
        machineName: String,
        refDocNo: String,
        issuedTo: String
    ) {
        if (itemName.isBlank() || qty <= 0.0) return
        val matched = items.value.firstOrNull { it.itemName.equals(itemName.trim(), true) }
        val nextNo = FinancialYearHelper.nextFyScopedDocNo(
            prefix = "MI",
            fy = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" },
            existingDocNos = allStoreTxns.value.filter { it.txnType == "TOOL_ISSUE" }.map { it.docNo },
            padDigits = 3
        )
        saveStoreTxn(
            StoreTxnRecord(
                txnType = "TOOL_ISSUE",
                docNo = nextNo,
                txnDate = com.example.data.GvplMaintenanceCatalog.todayIso(),
                partyName = machineName.trim(),
                prcNo = refDocNo.trim(),
                itemName = itemName.trim(),
                itemCategory = matched?.category?.ifBlank { "Maintenance Spares" } ?: "Maintenance Spares",
                uom = uom.ifBlank { matched?.uom?.ifBlank { "NOS" } ?: "NOS" },
                qty = qty,
                stockBefore = matched?.stockQty ?: 0.0,
                price = matched?.price ?: 0.0,
                issuedTo = issuedTo.trim().ifBlank { _session.value.member?.displayName ?: "Maintenance" },
                status = "ISSUED",
                remark = "Maintenance spare issued for $machineName (Ref: $refDocNo)"
            )
        )
    }

    fun createMaintenancePurchaseIndent(
        itemName: String,
        qty: Double,
        uom: String,
        machineName: String,
        refDocNo: String
    ) {
        if (itemName.isBlank() || qty <= 0.0) return
        val matched = items.value.firstOrNull { it.itemName.equals(itemName.trim(), true) }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val indentNo = GvplPurchaseCatalog.nextPurchaseDocNo(allPurchaseDocs.value, "INDENT", fy)
        val rate = matched?.price ?: 0.0
        val gst = matched?.gstPercent ?: 18.0
        val uomClean = uom.ifBlank { matched?.uom?.ifBlank { "NOS" } ?: "NOS" }
        val todayIso = com.example.data.GvplMaintenanceCatalog.todayIso()
        val line = PurchaseLineItem(
            id = "ln_1",
            itemType = "Consumable",
            itemName = itemName.trim(),
            hsnCode = matched?.hsnCode ?: "",
            materialGrade = matched?.materialGrade ?: "",
            uom = uomClean,
            qty = qty,
            rate = rate,
            gstPercent = gst,
            deliveryDate = todayIso,
            remark = "Maintenance Spare for $machineName ($refDocNo)"
        )
        val sub = GvplPurchaseCatalog.round2(qty * rate)
        savePurchaseDoc(
            PurchaseDocRecord(
                docType = "INDENT",
                docNo = indentNo,
                docDate = todayIso,
                deliveryDate = todayIso,
                partyName = "Maintenance Dept",
                refNo = refDocNo.trim(),
                refDate = todayIso,
                itemName = itemName.trim(),
                uom = uomClean,
                orderQty = qty,
                pendingQty = qty,
                rate = rate,
                cgstPercent = gst / 2.0,
                sgstPercent = gst / 2.0,
                subTotal = sub,
                netAmount = GvplPurchaseCatalog.round2(sub * (1.0 + gst / 100.0)),
                status = "PENDING",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(listOf(line)),
                remark = "Maintenance Spare Requirement for $machineName ($refDocNo)"
            )
        )
    }

    fun seedDefaultPreventiveActivities() {
        if (!requireModuleAction("Maintenance", 'W')) return
        val existing = configMasters.value
            .filter { it.masterType == "MAINTENANCE_ACTIVITY" }
            .map { it.name.trim().lowercase() }
            .toSet()
        val defaults = listOf(
            Triple("Lubrication Oil", "Daily", "Check & top up spindle and guideway lubrication oil level"),
            Triple("Machine Spindle", "Quarterly", "Inspect spindle runout, bearing noise, drawbar clamp force"),
            Triple("Hydraulic Pressure & Filter", "Monthly", "Check hydraulic oil temperature, pressure gauge, and return filter"),
            Triple("Electrical Panel & Earthing", "Half Yearly", "Clean control cabinet filters, tighten terminals, test earth continuity"),
            Triple("Full Overhaul & Calibration", "Yearly", "Complete geometric accuracy check, backlash calibration, safety interlocks")
        )
        var added = 0
        defaults.forEachIndexed { idx, (name, freq, details) ->
            if (name.lowercase() !in existing) {
                saveConfigMaster(
                    ConfigMasterRecord(
                        masterType = "MAINTENANCE_ACTIVITY",
                        code = "ACT-${101 + idx}",
                        name = name,
                        category = freq,
                        details = details,
                        status = "ACTIVE"
                    )
                )
                added++
            }
        }
        if (added == 0) {
            showMessage("Standard GVPL Preventive Activities are already loaded.")
        }
    }

    fun recordCustomAudit(module: String, action: String, docRef: String, summary: String) {
        viewModelScope.launch {
            repository.recordAuditLog(module, action, docRef, summary)
        }
    }

    // ==================== CLOUD STORAGE HUB, FAILOVER & AUTO DATA TRANSFER ====================

    val activeStorageProfile: StateFlow<String> = repository.activeProfileName

    private val _storageUsageReport = MutableStateFlow(StorageUsageReport())
    val storageUsageReport: StateFlow<StorageUsageReport> = _storageUsageReport.asStateFlow()

    private val _storageUsageLoading = MutableStateFlow(false)
    val storageUsageLoading: StateFlow<Boolean> = _storageUsageLoading.asStateFlow()

    private val _storageTransferProgress = MutableStateFlow(StorageTransferProgress())
    val storageTransferProgress: StateFlow<StorageTransferProgress> = _storageTransferProgress.asStateFlow()

    private val _customStorageTestStatus = MutableStateFlow<String?>(null)
    val customStorageTestStatus: StateFlow<String?> = _customStorageTestStatus.asStateFlow()

    fun refreshStorageUsage() {
        viewModelScope.launch {
            _storageUsageLoading.value = true
            val res = CloudStorageManager.measureLiveStorageUsage(repository.getActiveFirestore())
            _storageUsageLoading.value = false
            res.fold(
                onSuccess = { report -> _storageUsageReport.value = report },
                onFailure = { showMessage("Storage usage check failed: ${it.localizedMessage}") }
            )
        }
    }

    fun testCustomStorageApi(context: Context, cfg: CustomFirebaseConfig) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to test or configure custom Firebase storage.")
            return
        }
        viewModelScope.launch {
            _customStorageTestStatus.value = "Testing connection to ${cfg.projectId.trim()}..."
            val res = CloudStorageManager.testSecondaryConnection(context, cfg)
            res.fold(
                onSuccess = { msg ->
                    _customStorageTestStatus.value = msg
                    showMessage(msg)
                },
                onFailure = { err ->
                    val msg = "Connection failed: ${err.localizedMessage ?: "Check Firebase credentials and Firestore rules"}"
                    _customStorageTestStatus.value = msg
                    showMessage(msg)
                }
            )
        }
    }

    fun transferDataToCustomStorage(
        context: Context,
        cfg: CustomFirebaseConfig,
        onSummarySaved: (String) -> Unit = {}
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to run Auto Data Transfer.")
            return
        }
        if (!cfg.isComplete()) {
            showMessage("Enter Project ID, API Key, and App ID before transferring data.")
            return
        }
        viewModelScope.launch {
            try {
                val targetDb = CloudStorageManager.getOrCreateSecondaryFirestore(context, cfg)
                val sourceDb = repository.getActiveFirestore()
                val res = CloudStorageManager.transferAllWorkspaceData(sourceDb, targetDb) { progress ->
                    _storageTransferProgress.value = progress
                }
                res.fold(
                    onSuccess = { count ->
                        val ts = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
                        val summary = "$count docs transferred to ${cfg.projectId.trim()} ($ts)"
                        onSummarySaved(summary)
                        repository.recordAuditLog("Cloud Storage", "TRANSFER", cfg.projectId.trim(), summary)
                        showMessage("Auto Data Transfer complete: $summary")
                    },
                    onFailure = { err ->
                        showMessage("Data transfer failed: ${err.localizedMessage}")
                    }
                )
            } catch (e: Exception) {
                _storageTransferProgress.value = StorageTransferProgress(
                    running = false,
                    phase = "Transfer failed",
                    errorMessage = e.localizedMessage
                )
                showMessage("Data transfer failed: ${e.localizedMessage}")
            }
        }
    }

    fun switchActiveStorageProfile(
        context: Context,
        targetProfile: String,
        cfg: CustomFirebaseConfig,
        onProfileSaved: (String) -> Unit = {}
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to switch active cloud storage.")
            return
        }
        viewModelScope.launch {
            if (targetProfile == "PRIMARY") {
                repository.resetToDefaultFirestore()
                onProfileSaved("PRIMARY")
                refreshStorageUsage()
                showMessage("Switched active storage to Primary GVPL Firebase (${CloudStorageManager.PRIMARY_PROJECT_ID}). Gemini AI Logic stays active.")
            } else {
                if (!cfg.isComplete()) {
                    showMessage("Configure and test your Custom Firebase Project ID, API Key & App ID first.")
                    return@launch
                }
                val probe = CloudStorageManager.testSecondaryConnection(context, cfg)
                probe.fold(
                    onSuccess = {
                        val customDb = CloudStorageManager.getOrCreateSecondaryFirestore(context, cfg)
                        repository.switchFirestore(customDb, "CUSTOM_BACKUP")
                        onProfileSaved("CUSTOM_BACKUP")
                        refreshStorageUsage()
                        showMessage("Switched active database to Custom Backup Firebase (${cfg.projectId.trim()}). Google Sign-In & Gemini AI Logic remain active.")
                    },
                    onFailure = { err ->
                        showMessage("Cannot switch: backup database unreachable (${err.localizedMessage}). Staying on Primary.")
                    }
                )
            }
        }
    }

    fun exportFullWorkspaceJsonBackup(
        context: Context,
        onBackupTimestamp: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val res = CloudStorageManager.exportAllCollectionsJson(
                    sourceDb = repository.getActiveFirestore(),
                    activeProfile = activeStorageProfile.value
                )
                val jsonText = res.getOrThrow()
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val prettyTs = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
                val file = File(dir, "GVPL_ERP_Full_Backup_$ts.json")
                file.writeText(jsonText)
                onBackupTimestamp(prettyTs)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "GVPL Nexus ERP Full 18-Collection Backup ($ts)")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Export GVPL ERP Full JSON Backup"))
                repository.recordAuditLog("Backup", "EXPORT", file.name, "Exported complete 18-collection workspace JSON backup")
                showMessage("Exported full 18-collection backup: ${file.name}")
            } catch (e: Exception) {
                showMessage("Backup export failed: ${e.localizedMessage}")
            }
        }
    }

    fun restoreWorkspaceFromJsonUri(context: Context, uri: Uri) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to restore a workspace JSON backup.")
            return
        }
        viewModelScope.launch {
            try {
                val jsonText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException("Unable to read selected JSON file.")
                val res = CloudStorageManager.restoreAllCollectionsFromJson(
                    targetDb = repository.getActiveFirestore(),
                    jsonText = jsonText
                ) { progress ->
                    _storageTransferProgress.value = progress
                }
                res.fold(
                    onSuccess = { count ->
                        refreshStorageUsage()
                        repository.recordAuditLog("Backup", "RESTORE", "JSON", "Restored $count documents into ${activeStorageProfile.value}")
                        showMessage("Restored $count documents into active cloud storage.")
                    },
                    onFailure = { err ->
                        showMessage("Restore failed: ${err.localizedMessage}")
                    }
                )
            } catch (e: Exception) {
                showMessage("Restore failed: ${e.localizedMessage}")
            }
        }
    }
}

