package com.example.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccessStatus
import com.example.data.AiSettingsRepository
import com.example.data.AiSettingsState
import com.example.data.AiTestResult
import com.example.data.AlertSeverity
import com.example.data.AuditLogRecord
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.DispatchRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpRepository
import com.example.data.ErpSmartAlert
import com.example.data.GvplUserCatalog
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.PurchaseDocRecord
import com.example.data.QcRecord
import com.example.data.ShiftAttendanceRecord
import com.example.data.StoreTxnRecord
import com.example.data.TeamMessageRecord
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
    val timestamp: String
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

    val companyInfoList: StateFlow<List<CompanyInfo>> = repository.observeCompanyInfo().safeListState()
    val configMasters: StateFlow<List<ConfigMasterRecord>> = repository.observeConfigMasters().safeListState()
    val employees: StateFlow<List<EmployeeRecord>> = repository.observeEmployees().safeListState()
    val members: StateFlow<List<WorkspaceMember>> = repository.observeMembers().safeListState()
    val parties: StateFlow<List<PartyRecord>> = repository.observeParties().safeListState()
    val items: StateFlow<List<ItemRecord>> = repository.observeItems().safeListState()
    val purchaseDocs: StateFlow<List<PurchaseDocRecord>> = repository.observePurchaseDocs().safeListState()
    val storeTxns: StateFlow<List<StoreTxnRecord>> = repository.observeStoreTxns().safeListState()
    val prcs: StateFlow<List<PrcRecord>> = repository.observePrcs().safeListState()
    val processLogs: StateFlow<List<ProcessLogRecord>> = repository.observeProcessLogs().safeListState()
    val outsourceChallans: StateFlow<List<OutsourceChallanRecord>> = repository.observeOutsourceChallans().safeListState()
    val qcRecords: StateFlow<List<QcRecord>> = repository.observeQcRecords().safeListState()
    val dispatches: StateFlow<List<DispatchRecord>> = repository.observeDispatches().safeListState()
    val shiftAttendance: StateFlow<List<ShiftAttendanceRecord>> = repository.observeShiftAttendance().safeListState()
    val machineDowntime: StateFlow<List<MachineDowntimeRecord>> = repository.observeMachineDowntime().safeListState()
    val auditLogs: StateFlow<List<AuditLogRecord>> = repository.observeAuditLogs().safeListState()
    val teamMessages: StateFlow<List<TeamMessageRecord>> = repository.observeTeamMessages().safeListState()

    val smartAlerts: StateFlow<List<ErpSmartAlert>> = combine(
        combine(items, prcs, qcRecords) { i, p, q -> Triple(i, p, q) },
        combine(outsourceChallans, dispatches, machineDowntime, members) { vc, d, m, mem ->
            listOf<Any>(vc, d, m, mem)
        }
    ) { (itemList, prcList, qcList), right ->
        @Suppress("UNCHECKED_CAST")
        val vcList = right[0] as List<OutsourceChallanRecord>
        @Suppress("UNCHECKED_CAST")
        val dispatchList = right[1] as List<DispatchRecord>
        @Suppress("UNCHECKED_CAST")
        val downtimeList = right[2] as List<MachineDowntimeRecord>
        @Suppress("UNCHECKED_CAST")
        val memberList = right[3] as List<WorkspaceMember>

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

        // 4. Delayed Dispatches
        dispatchList.filter { it.status == "DELAYED" }.forEach { dsp ->
            alerts += ErpSmartAlert(
                id = "dsp_${dsp.id}",
                title = "Delayed Dispatch: ${dsp.dispatchNo}",
                message = "${dsp.customerName} (${dsp.boxCount} boxes) target ${dsp.targetDate}.",
                category = "Logistics",
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.PACKING_DISPATCH,
                badgeCode = dsp.dispatchNo
            )
        }

        // 5. Open Machine Downtime
        downtimeList.filter { it.status != "RESOLVED" }.forEach { dt ->
            alerts += ErpSmartAlert(
                id = "dt_${dt.id}",
                title = "Machine Down: ${dt.machineName}",
                message = "${dt.category} (${dt.downtimeMinutes} min) — ${dt.rootCause.ifBlank { "Maintenance required" }}",
                category = "Maintenance",
                severity = if (dt.status == "OPEN") AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.OPERATIONS_LOG,
                badgeCode = dt.logNo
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

    val companyInfo: StateFlow<CompanyInfo> = combine(companyInfoList, workspaceMeta) { list, ws ->
        val base = list.firstOrNull() ?: CompanyInfo()
        if (ws != null) base.copy(financialYear = ws.financialYear) else base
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

    // AI Settings & Operational Assistant
    val aiSettings: StateFlow<AiSettingsState> = aiRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AiSettingsState())

    private val _aiTestResult = MutableStateFlow<AiTestResult?>(null)
    val aiTestResult: StateFlow<AiTestResult?> = _aiTestResult.asStateFlow()

    private val _aiTesting = MutableStateFlow(false)
    val aiTesting: StateFlow<Boolean> = _aiTesting.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _aiGenerating = MutableStateFlow(false)
    val aiGenerating: StateFlow<Boolean> = _aiGenerating.asStateFlow()

    init {
        refreshSession()
        observeOwnApprovalChanges()
    }

    private fun observeOwnApprovalChanges() {
        viewModelScope.launch {
            repository.observeMyMemberDoc().collect { liveMember ->
                if (liveMember != null &&
                    _session.value.status == AccessStatus.PENDING_APPROVAL &&
                    liveMember.active &&
                    liveMember.role != "pending"
                ) {
                    refreshSession()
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

    fun navigateTo(destination: ErpDestination) {
        _activeDestination.value = destination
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
        if (s.isAdmin) return true
        val flags = s.member?.permissions?.get(module) ?: return s.member?.role in listOf("manager", "staff", "operator", "qc")
        return flags.contains("W") || flags.contains("M")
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
        viewModelScope.launch {
            repository.updateFinancialYear(fy).fold(
                onSuccess = { showMessage("Switched financial year to FY $fy") },
                onFailure = { showMessage("Unable to switch FY: ${it.localizedMessage}") }
            )
        }
    }

    // --- CRUD OPERATIONS ---

    fun saveCompanyInfo(info: CompanyInfo) {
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
        viewModelScope.launch {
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
                "linkedUid" to emp.linkedUid,
                "role" to emp.role,
                "permissions" to emp.permissions
            )
            repository.saveDocument("employees", emp.id.ifBlank { null }, { u, m -> emp.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved employee ${emp.empCode} — ${emp.name}")
                        repository.recordAuditLog("User Master", if (emp.id.isBlank()) "CREATE" else "UPDATE", emp.empCode, "Saved employee ${emp.name}")
                    },
                    onFailure = { showMessage("Employee save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun toggleEmployeeActive(emp: EmployeeRecord) {
        if (emp.id.isBlank()) return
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
        val defaultFlags = when (role) {
            "admin" -> "RWMDA"
            "manager" -> "RWMA"
            "viewer" -> "R"
            else -> "RWM"
        }
        val defaultPerms = ErpConstants.PERMISSION_MODULES.associateWith { defaultFlags }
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

    fun saveItem(item: ItemRecord) {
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
                    onSuccess = {
                        showMessage("Saved ${computed.docType} ${computed.docNo}")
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
                    onSuccess = {
                        // Cross-module sync for new transactions: update Item Master stock & linked PO receipt status
                        if (txn.id.isBlank()) {
                            val lines = com.example.data.StoreCatalog.parseStoreLineItems(txn)
                            lines.forEach { ln ->
                                val matchingItem = items.value.firstOrNull {
                                    it.itemName.equals(ln.itemName, ignoreCase = true)
                                }
                                if (matchingItem != null) {
                                    val newStock = when (txn.txnType) {
                                        "GRN", "OPENING_STOCK" -> (matchingItem.stockQty + ln.qty).coerceAtLeast(0.0)
                                        "RM_ISSUE", "TOOL_ISSUE", "MANUAL_REJECTION", "OUT_CHALLAN" ->
                                            (matchingItem.stockQty - ln.qty).coerceAtLeast(0.0)
                                        "STOCK_VERIFICATION" -> ln.qty.coerceAtLeast(0.0)
                                        else -> matchingItem.stockQty
                                    }
                                    if (newStock != matchingItem.stockQty) {
                                        saveItem(matchingItem.copy(stockQty = com.example.data.StoreCatalog.round3(newStock)))
                                    }
                                }
                            }
                            if (txn.txnType == "GRN" && txn.poNo.isNotBlank()) {
                                applyGrnToPurchaseOrder(txn.poNo, lines)
                            }
                        }
                        showMessage("Recorded ${txn.txnType.replace('_', ' ')} ${txn.docNo}")
                    },
                    onFailure = { showMessage("Store entry failed: ${it.localizedMessage}") }
                )
        }
    }

    private fun applyGrnToPurchaseOrder(poNo: String, receivedLines: List<com.example.data.StoreLineItem>) {
        val po = purchaseDocs.value.firstOrNull {
            it.docType == "PO" && it.docNo.equals(poNo.trim(), ignoreCase = true)
        } ?: return
        val existingLines = com.example.data.GvplPurchaseCatalog.parsePurchaseLineItems(po)
        val updatedLines = existingLines.map { pl ->
            val addQty = receivedLines
                .filter { it.itemName.equals(pl.itemName, ignoreCase = true) }
                .sumOf { it.qty }
            if (addQty > 0.0) {
                pl.copy(receiveQty = com.example.data.StoreCatalog.round3(pl.receiveQty + addQty))
            } else pl
        }
        val totalOrd = updatedLines.sumOf { it.qty }
        val totalRec = updatedLines.sumOf { it.receiveQty }
        val totalPend = (totalOrd - totalRec).coerceAtLeast(0.0)
        val nextStatus = if (totalPend <= 0.001 && totalOrd > 0.0) "COMPLETED" else po.status
        savePurchaseDoc(
            po.copy(
                receiveQty = com.example.data.StoreCatalog.round3(totalRec),
                pendingQty = com.example.data.StoreCatalog.round3(totalPend),
                status = nextStatus,
                lineItemsText = com.example.data.GvplPurchaseCatalog.serializePurchaseLineItems(updatedLines)
            )
        )
    }

    fun returnStoreIssue(txn: StoreTxnRecord, returnQtyNow: Double, remark: String) {
        if (returnQtyNow <= 0.0) return
        val nextReturned = com.example.data.StoreCatalog.round3(txn.returnQty + returnQtyNow)
        val nextStatus = if (nextReturned >= txn.qty - 0.001) "COMPLETED" else "PENDING_RETURN"
        saveStoreTxn(txn.copy(returnQty = nextReturned, status = nextStatus, remark = remark.trim()))
        val matchingItem = items.value.firstOrNull { it.itemName.equals(txn.itemName, ignoreCase = true) }
        if (matchingItem != null) {
            saveItem(matchingItem.copy(stockQty = com.example.data.StoreCatalog.round3(matchingItem.stockQty + returnQtyNow)))
        }
    }

    fun completeStoreInspection(txn: StoreTxnRecord, acceptedQty: Double, rejectedQty: Double, rack: String, remark: String) {
        saveStoreTxn(
            txn.copy(
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                rack = rack.trim().ifBlank { txn.rack },
                status = "COMPLETED",
                remark = remark.trim()
            )
        )
        if (rejectedQty > 0.0) {
            val matchingItem = items.value.firstOrNull { it.itemName.equals(txn.itemName, ignoreCase = true) }
            if (matchingItem != null) {
                saveItem(
                    matchingItem.copy(
                        stockQty = com.example.data.StoreCatalog.round3((matchingItem.stockQty - rejectedQty).coerceAtLeast(0.0))
                    )
                )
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
        val fy = companyInfo.value.financialYear.ifBlank { "26-27" }
        val existingIndents = purchaseDocs.value.count { it.docType == "INDENT" }
        val indentNo = "PR/$fy/${String.format(java.util.Locale.US, "%03d", existingIndents + 1)}"
        val qty = if (row.netShortage > 0.0) row.netShortage else maxOf(1.0, row.demand)
        val rate = row.price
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
                lineItemsText = "${row.itemName} | $qty ${row.uom} @ $rate",
                remark = "MRP Shortage Indent (Avail: ${row.availableStock}, Demand: ${row.demand})",
                createdByName = actor,
                updatedByName = actor
            )
        )
    }

    fun savePrc(prc: PrcRecord) {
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
                    onSuccess = { showMessage("Saved PRC ${prc.prcNo}") },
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
        viewModelScope.launch {
            val activeStage = stageNameOverride.ifBlank { prc.currentStage }
            val effectiveNext = if (actionType == "MOVEMENT" && nextStage.isNotBlank()) nextStage else prc.currentStage
            val newCompleted = if (actionType == "ADD_LOG" || (actionType == "MOVEMENT" && effectiveNext == "Final Inspection")) {
                (prc.completedQty + acceptedQty).coerceAtMost(prc.qty)
            } else {
                prc.completedQty
            }
            val newRejected = prc.rejectedQty + rejectedQty
            val pendingAfter = (prc.qty - newCompleted - newRejected).coerceAtLeast(0.0)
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
                val updatedStatus = when {
                    effectiveNext == "Final Inspection" && pendingAfter == 0.0 -> "COMPLETED"
                    prc.status == "PLANNING" -> "IN_PROGRESS"
                    else -> prc.status
                }
                val updatedPrc = prc.copy(
                    currentStage = effectiveNext,
                    completedQty = newCompleted,
                    rejectedQty = newRejected,
                    pendingQcQty = if (actionType == "MOVEMENT" && effectiveNext == "Final Inspection") prc.pendingQcQty + acceptedQty else prc.pendingQcQty,
                    stageStockQty = if (actionType == "ACCEPT") acceptedQty else pendingAfter,
                    status = updatedStatus
                )
                savePrc(updatedPrc)
                if (actionType == "MOVEMENT" && effectiveNext == "Final Inspection") {
                    val fy = companyInfo.value.financialYear.ifBlank { "26-27" }
                    val repNo = "QC/$fy/${String.format(java.util.Locale.US, "%03d", qcRecords.value.size + 1)}"
                    saveQcRecord(
                        QcRecord(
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
                            remarks = "Auto-queued from Production Movement (${prc.prcNo})"
                        )
                    )
                }
                showMessage("Logged $actionType for ${prc.prcNo} (${acceptedQty.toInt()} OK, ${rejectedQty.toInt()} Rej)")
            } else {
                showMessage("Log failed: ${logRes.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun saveOutsourceChallan(vc: OutsourceChallanRecord) {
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
        val linkedPrc = prcs.value.firstOrNull { it.prcNo.equals(vc.prcNo, ignoreCase = true) }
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
    }

    fun saveQcRecord(qc: QcRecord) {
        viewModelScope.launch {
            val updates = mapOf(
                "reportNo" to qc.reportNo,
                "inspectionDate" to qc.inspectionDate,
                "prcNo" to qc.prcNo,
                "batchNo" to qc.batchNo,
                "heatNo" to qc.heatNo,
                "productName" to qc.productName,
                "customerName" to qc.customerName,
                "testCategory" to qc.testCategory,
                "testMethod" to qc.testMethod,
                "standardSpec" to qc.standardSpec,
                "shellPressureBar" to qc.shellPressureBar,
                "seatPressureBar" to qc.seatPressureBar,
                "pneumaticPressureBar" to qc.pneumaticPressureBar,
                "holdTimeSec" to qc.holdTimeSec,
                "inspectedQty" to qc.inspectedQty,
                "acceptedQty" to qc.acceptedQty,
                "rejectedQty" to qc.rejectedQty,
                "inspectorName" to qc.inspectorName,
                "result" to qc.result,
                "remarks" to qc.remarks
            )
            repository.saveDocument("qc_records", qc.id.ifBlank { null }, { u, m -> qc.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { showMessage("Saved QC/NDT Report ${qc.reportNo} (${qc.result})") },
                    onFailure = { showMessage("QC save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun saveDispatch(dsp: DispatchRecord) {
        viewModelScope.launch {
            val updates = mapOf(
                "dispatchNo" to dsp.dispatchNo,
                "dispatchDate" to dsp.dispatchDate,
                "targetDate" to dsp.targetDate,
                "prcNo" to dsp.prcNo,
                "customerName" to dsp.customerName,
                "soNo" to dsp.soNo,
                "invoiceNo" to dsp.invoiceNo,
                "packingMaterial" to dsp.packingMaterial,
                "boxCount" to dsp.boxCount,
                "totalQty" to dsp.totalQty,
                "netWeightKg" to dsp.netWeightKg,
                "grossWeightKg" to dsp.grossWeightKg,
                "transportName" to dsp.transportName,
                "vehicleNo" to dsp.vehicleNo,
                "lrNo" to dsp.lrNo,
                "boxDetailsText" to dsp.boxDetailsText,
                "status" to dsp.status,
                "remark" to dsp.remark
            )
            repository.saveDocument("dispatches", dsp.id.ifBlank { null }, { u, m -> dsp.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { showMessage("Saved Dispatch ${dsp.dispatchNo}") },
                    onFailure = { showMessage("Dispatch save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteRecord(collectionName: String, docId: String, label: String) {
        viewModelScope.launch {
            repository.deleteDocument(collectionName, docId).fold(
                onSuccess = { showMessage("Deleted $label") },
                onFailure = { showMessage("Delete failed (Admin required): ${it.localizedMessage}") }
            )
        }
    }

    // --- AI SETTINGS & OPERATIONAL ASSISTANT ---

    fun saveAiSettings(apiKey: String, model: String) {
        viewModelScope.launch {
            aiRepository.saveSettings(apiKey, model)
            showMessage("Saved AI Settings (Model: $model)")
        }
    }

    fun clearAiApiKey() {
        viewModelScope.launch {
            aiRepository.clearApiKey()
            _aiTestResult.value = null
            showMessage("Cleared saved Gemini API Key")
        }
    }

    fun testAiConnection(apiKey: String, model: String) {
        viewModelScope.launch {
            _aiTesting.value = true
            _aiTestResult.value = aiRepository.testConnection(apiKey, model)
            _aiTesting.value = false
        }
    }

    fun buildLiveErpContextSnapshot(): String {
        val k = dashboardKpis.value
        val fmt = DecimalFormat("#,##0.00")
        val topShortages = items.value
            .filter { it.netShortage > 0.0 }
            .sortedByDescending { it.netShortage }
            .take(5)
            .joinToString("\n") { "- ${it.itemName}: Demand ${it.demandQty}, Stock ${it.stockQty}, WIP ${it.wipQty}, Net Shortage ${it.netShortage} ${it.uom}" }
        val activePrcs = prcs.value.take(8).joinToString("\n") {
            "- ${it.prcNo} (${it.status}) | ${it.customerName} | ${it.productName} | Stage: ${it.currentStage} | Qty: ${it.completedQty}/${it.qty} (Rej: ${it.rejectedQty})"
        }
        val openVcs = outsourceChallans.value.filter { it.status == "PENDING" }.joinToString("\n") {
            "- ${it.challanNo} | Vendor: ${it.vendorName} | ${it.processName} | Pending: ${it.pendingQty}/${it.challanQty} | Mat Value: INR ${fmt.format(it.materialValue)}"
        }
        val qcSummary = qcRecords.value.take(6).joinToString("\n") {
            "- ${it.reportNo} | ${it.prcNo} | ${it.testMethod} | Insp: ${it.inspectedQty}, Pass: ${it.acceptedQty}, Rej: ${it.rejectedQty} | Result: ${it.result}"
        }
        val dispatchSummary = dispatches.value.take(5).joinToString("\n") {
            "- ${it.dispatchNo} (${it.status}) | ${it.customerName} | Boxes: ${it.boxCount} | Net/Gross: ${it.netWeightKg}/${it.grossWeightKg} kg"
        }
        return """
            Company: ${companyInfo.value.companyName} (FY ${companyInfo.value.financialYear}, Rajkot)
            KPIs: Total Orders=${k.totalOrders}, Avg Order Value=INR ${fmt.format(k.orderAvgValue)}, Conversion=${fmt.format(k.conversionRatePct)}%, Delay Dispatches=${k.delayDispatchCount}, Stock Value=INR ${fmt.format(k.inventoryValue)}, Demand vs Inv=${fmt.format(k.demandVsInventoryPct)}%, OEE=${fmt.format(k.oeePct)}%, Defect Rate=${fmt.format(k.defectRatePct)}%
            Active PRCs:
            ${activePrcs.ifBlank { "None" }}
            MRP Shortages:
            ${topShortages.ifBlank { "No shortages" }}
            Pending Outsource Challans:
            ${openVcs.ifBlank { "None" }}
            Recent QC/NDT & Hydrostatic Tests:
            ${qcSummary.ifBlank { "None" }}
            Packing & Dispatch:
            ${dispatchSummary.ifBlank { "None" }}
        """.trimIndent()
    }

    fun sendAiAssistantPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        val nowTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        _aiMessages.value = _aiMessages.value + AiChatMessage(isUser = true, content = clean, timestamp = nowTime)
        viewModelScope.launch {
            _aiGenerating.value = true
            val settings = aiSettings.value
            val result = aiRepository.generateOperationalResponse(
                apiKey = settings.apiKey,
                model = settings.selectedModel,
                erpContextSummary = buildLiveErpContextSnapshot(),
                userPrompt = clean
            )
            _aiGenerating.value = false
            val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val replyText = result.fold(
                onSuccess = { it },
                onFailure = { "AI Assistant Error (${settings.selectedModel}): ${it.localizedMessage ?: "Check your Gemini API key in AI Settings."}" }
            )
            _aiMessages.value = _aiMessages.value + AiChatMessage(isUser = false, content = replyText, timestamp = replyTime)
        }
    }

    fun clearAiChat() {
        _aiMessages.value = emptyList()
    }

    // --- SHIFT ATTENDANCE, MACHINE DOWNTIME, AUDIT LOGS & FULL BACKUP ---

    fun saveShiftAttendance(record: ShiftAttendanceRecord) {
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
        viewModelScope.launch {
            val updates = mapOf(
                "logNo" to record.logNo,
                "logDate" to record.logDate,
                "machineName" to record.machineName,
                "department" to record.department,
                "category" to record.category,
                "startTime" to record.startTime,
                "endTime" to record.endTime,
                "downtimeMinutes" to record.downtimeMinutes,
                "reportedBy" to record.reportedBy,
                "rootCause" to record.rootCause,
                "actionTaken" to record.actionTaken,
                "status" to record.status
            )
            val isCreate = record.id.isBlank()
            repository.saveDocument("machine_downtime", record.id.ifBlank { null }, { u, m -> record.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved downtime ${record.logNo} (${record.machineName})")
                        repository.recordAuditLog(
                            module = "Machine Downtime",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = record.logNo,
                            summary = "${record.machineName} ${record.category} (${record.downtimeMinutes} min) -> ${record.status}"
                        )
                    },
                    onFailure = { showMessage("Downtime save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun recordCustomAudit(module: String, action: String, docRef: String, summary: String) {
        viewModelScope.launch {
            repository.recordAuditLog(module, action, docRef, summary)
        }
    }

    fun exportFullWorkspaceJsonBackup(context: Context) {
        viewModelScope.launch {
            try {
                val root = JSONObject().apply {
                    put("app", "GVPL Nexus ERP")
                    put("exportedAt", SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date()))
                    put("company", companyInfo.value.companyName)
                    put("financialYear", companyInfo.value.financialYear)
                    put("counts", JSONObject().apply {
                        put("items", items.value.size)
                        put("parties", parties.value.size)
                        put("purchaseDocs", purchaseDocs.value.size)
                        put("storeTxns", storeTxns.value.size)
                        put("prcs", prcs.value.size)
                        put("outsourceChallans", outsourceChallans.value.size)
                        put("qcRecords", qcRecords.value.size)
                        put("dispatches", dispatches.value.size)
                        put("employees", employees.value.size)
                        put("shiftAttendance", shiftAttendance.value.size)
                        put("machineDowntime", machineDowntime.value.size)
                    })
                    put("items", JSONArray().apply {
                        items.value.forEach { i ->
                            put(JSONObject().apply {
                                put("code", i.itemCode); put("name", i.itemName); put("type", i.itemType)
                                put("stockQty", i.stockQty); put("minStockQty", i.minStockQty); put("price", i.price)
                            })
                        }
                    })
                    put("prcs", JSONArray().apply {
                        prcs.value.forEach { p ->
                            put(JSONObject().apply {
                                put("prcNo", p.prcNo); put("customer", p.customerName); put("product", p.productName)
                                put("stage", p.currentStage); put("qty", p.qty); put("completed", p.completedQty); put("status", p.status)
                            })
                        }
                    })
                    put("qcRecords", JSONArray().apply {
                        qcRecords.value.forEach { q ->
                            put(JSONObject().apply {
                                put("reportNo", q.reportNo); put("prcNo", q.prcNo); put("method", q.testMethod); put("result", q.result)
                            })
                        }
                    })
                    put("dispatches", JSONArray().apply {
                        dispatches.value.forEach { d ->
                            put(JSONObject().apply {
                                put("dispatchNo", d.dispatchNo); put("customer", d.customerName); put("boxes", d.boxCount); put("status", d.status)
                            })
                        }
                    })
                }
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val file = File(dir, "GVPL_ERP_Backup_$ts.json")
                file.writeText(root.toString(2))
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "GVPL Nexus ERP Full Backup ($ts)")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Export GVPL ERP JSON Backup"))
                repository.recordAuditLog("Backup", "EXPORT", file.name, "Exported full workspace JSON backup (${items.value.size} items, ${prcs.value.size} PRCs)")
                showMessage("Exported workspace backup: ${file.name}")
            } catch (e: Exception) {
                showMessage("Backup export failed: ${e.localizedMessage}")
            }
        }
    }
}
