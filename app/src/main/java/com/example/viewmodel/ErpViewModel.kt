package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccessStatus
import com.example.data.AccountValidation
import com.example.data.ItemValidation
import com.example.data.UserValidation
import com.example.data.AgentAction
import com.example.data.AgentResponse
import com.example.data.AiActionExecutionOutcome
import com.example.data.AiActionExecutor
import com.example.data.AiHumorLevel
import com.example.data.AiKeyPreference
import com.example.data.AiKnowledgeCatalog
import com.example.data.AiLearningCategory
import com.example.data.AiLearningLocalCache
import com.example.data.AiLearningRuleRecord
import com.example.data.AiPersonaVibe
import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.data.AiProviderRepository
import com.example.data.AiProviderSettings
import com.example.data.AiSettingsEngine
import com.example.data.AiSettingsRepository
import com.example.data.AiSettingsState
import com.example.data.AiTestResult
import com.example.data.NvidiaApiException
import com.example.data.NvidiaChatMessage
import com.example.data.NvidiaConnectionTestResult
import com.example.data.NvidiaErrorCode
import com.example.data.NvidiaProviderConfig
import com.example.data.ResolvedAiStatus
import com.example.data.RuleImportCandidate
import com.example.data.OfflineBrainInput
import com.example.data.OfflineErpBrain
import com.example.data.GithubRepoSummary
import com.example.data.NexusAgentEngine
import com.example.data.NexusClarifyRequest
import com.example.data.NexusLanScanResult
import com.example.data.NexusOnlineSearchResult
import com.example.data.NexusPlan
import com.example.data.NexusPlanStatus
import com.example.data.NexusPlanStep
import com.example.data.NexusRiskLevel
import com.example.data.NexusStepKind
import com.example.data.V2vTransferEngine
import com.example.data.ValveSerialCounterEngine
import com.example.data.NexusStepStatus
import com.example.data.NexusTvDiagnosticReport
import com.example.data.NexusVaultState
import com.example.data.ResolvedPhoneCandidate
import com.example.services.NexusDeviceBridge
import com.example.data.AlertSeverity
import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsRepository
import com.example.data.EnterpriseSecurityGuards
import com.example.data.UploadFileKind
import com.example.data.AuditLogRecord
import com.example.data.AutoFixUndoEntry
import com.example.data.BomDefinitionRecord
import com.example.data.CapaRecord
import com.example.data.CloudStorageManager
import com.example.data.CloudSyncBadgeState
import com.example.data.CloudSyncLevel
import com.example.data.CloudSyncParity
import com.example.data.CollectionSyncError
import com.example.data.CollectionIntegrityCheck
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.ConfigurationValidation
import com.example.data.ConnectionProbeStatus
import com.example.data.ConnectionTestResult
import com.example.data.CustomFirebaseConfig
import com.example.data.DashboardMetrics
import com.example.data.DatabaseProviderType
import com.example.data.DecryptedStorageConfigBundle
import com.example.data.MonthlySalesInvoicePoint
import com.example.data.ServerDeleteStatus
import com.example.data.ServerResyncReport
import com.example.data.DeleteBlockerState
import com.example.data.DiagnosticCategory
import com.example.data.DiagnosticIssue
import com.example.data.DiagnosticPatch
import com.example.data.QueuedLegacySchemaPatch
import com.example.data.SelfHealActivityEntry
import com.example.data.SelfHealStatus
import com.example.data.SelfHealTrigger
import com.example.data.DispatchRecord
import com.example.data.EmployeeRecord
import com.example.auth.DriveAuthAttempt
import com.example.auth.extractDriveTokenFromIntent
import com.example.auth.requestGoogleDriveAuthorization
import com.example.data.DriveFileItem
import com.example.data.DriveVaultState
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpDiagnostics
import com.example.data.ErpRepository
import com.example.data.ErpSmartAlert
import com.example.data.ErpValidation
import com.example.data.FactoryExpenseRecord
import com.example.data.FileProviderType
import com.example.data.GoogleDriveService
import com.example.data.LiveMirrorStatus
import com.example.data.MigrationCheckpoint
import com.example.data.MigrationIntegrityReport
import com.example.data.OfflineQueueKind
import com.example.data.OfflineStorageQueueItem
import com.example.data.OtherCloudProtocol
import com.example.data.PrivateServerProtocol
import com.example.data.StorageActivityEntry
import com.example.data.StorageActivityTone
import com.example.data.StorageAdapters
import com.example.data.StorageConnectionProfile
import com.example.data.StorageDiagnosticError
import com.example.data.StorageDomainCategory
import com.example.data.StorageOfflineQueue
import com.example.data.StoragePathBuilder
import com.example.data.StorageProfileSecrets
import com.example.data.StorageSyncMode
import com.example.data.StorageTransferProgress
import com.example.data.StorageUsageReport
import com.example.data.UniversalStorageAdminSecrets
import com.example.data.UniversalStorageEngine
import com.example.data.UniversalStoragePublicConfig
import com.example.data.FinancialYearHelper
import com.example.data.AccountsGstCapabilities
import com.example.data.AccountsGstValidation
import com.example.data.GvplPurchaseCatalog
import com.example.data.GvplQualityCatalog
import com.example.data.GvplSalesCatalog
import com.example.data.GvplUserCatalog
import com.example.data.NpdRbacCapabilities
import com.example.data.NpdValidation
import com.example.data.QualityValidation
import com.example.data.IndentPrefillDraft
import com.example.data.ItemCountersSync
import com.example.data.ItemRecord
import com.example.data.LegacyFeatureFlags
import com.example.data.MachineDowntimeRecord
import com.example.BuildConfig
import com.example.data.OnlineUserPresenceSummary
import com.example.data.OperationsLogEngine
import com.example.data.OutsourceChallanRecord
import com.example.data.PresenceEngine
import com.example.data.PresenceSessionRecord
import com.example.data.BankingComplianceRecord
import com.example.data.CrmServiceRecord
import com.example.data.GateAndAuditRecord
import com.example.data.PartyRecord
import com.example.data.PayrollRecord
import com.example.data.Phase3Engines
import com.example.data.Phase4Engines
import com.example.data.PrcRecord
import com.example.data.QaComplianceRecord
import com.example.data.ToolingAssetRecord
import com.example.data.OutsourceChallanLineInput
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.ProductionValidation
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.SystemCounterRecord
import com.example.data.VendorRateRecord
import com.example.data.QcRecord
import com.example.data.ReferentialIntegrity
import com.example.data.ResolvedAiCredentials
import com.example.data.ReturnJumpContext
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.ScreenContextBuilder
import com.example.data.ScreenContextSnapshot
import com.example.data.ScreenCopilotLanguage
import com.example.data.ScreenCopilotMessage
import com.example.data.SerialSf7AndTraceEngine
import com.example.data.SerialSf7Meta
import com.example.data.SharedAiConfig
import com.example.data.ShiftAttendanceRecord
import com.example.data.StoreCatalog
import com.example.data.StoreLineItem
import com.example.data.StoreStockCheckLine
import com.example.data.StoreTxnRecord
import com.example.data.StoreValidation
import com.example.data.StoreWarehouseMeta
import com.example.data.AlertTriageEntry
import com.example.data.SmartAlertsEngine
import com.example.data.TeamChatEngine
import com.example.data.TeamMessageRecord
import com.example.data.WorkspaceIntegritySnapshot
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceMeta
import com.example.data.EnterpriseEngines
import com.example.data.FinanceVoucherRecord
import com.example.data.IbrEngine
import com.example.data.IbrLogRecord
import com.example.data.IbrMoveRecord
import com.example.data.IbrMtcRecord
import com.example.data.IbrOrderRecord
import com.example.data.IbrPrefillDraft
import com.example.data.IbrRemarkItem
import com.example.data.IbrSubTab
import com.example.data.CollectionWindowMeta
import com.example.data.ErpRollupRecord
import com.example.data.AppSettingsState
import com.example.data.ApprovalInboxItem
import com.example.data.ApprovalStateValues
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.MrpAndBomTreeEngine
import com.example.data.MrpRunSnapshot
import com.example.data.PurchaseGovernanceMeta
import com.example.data.WarehouseBucket
import com.example.data.ValveSerialRecord
import com.example.data.WorkspaceSession
import com.example.data.toCreateMap
import com.example.data.toUpdateMap
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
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

data class StoreIssuePrefillDraft(
    val prc: PrcRecord?,
    val itemName: String,
    val qty: Double
)

data class DashboardKpis(
    val totalOrders: Int = 0,
    val activePrcs: Int = 0,
    val onHoldPrcs: Int = 0,
    val completedPrcs: Int = 0,
    val orderAvgValue: Double = 0.0,
    val conversionRatePct: Double = 0.0,
    val delayDispatchCount: Int = 0,
    val delayedOnlyDispatchCount: Int = 0,
    val pendingChallanCount: Int = 0,
    val pendingPackingCount: Int = 0,
    val todayDispatchCount: Int = 0,
    val openSalesOrderCount: Int = 0,
    val openSalesOrderValue: Double = 0.0,
    val openDemandQty: Double = 0.0,
    val pendingQuotationCount: Int = 0,
    val pendingEnquiryCount: Int = 0,
    val openPoCount: Int = 0,
    val inventoryValue: Double = 0.0,
    val mrpShortageCount: Int = 0,
    val lowStockCount: Int = 0,
    val demandVsInventoryPct: Double = 0.0,
    val demandCoveragePct: Double? = null,
    val qcDecidedCount: Int = 0,
    val qcPassedCount: Int = 0,
    val qcFailedCount: Int = 0,
    val qcPendingHoldCount: Int = 0,
    val qcPassRatePct: Double? = null,
    val oeePct: Double = 0.0,
    val defectRatePct: Double = 0.0,
    val totalPendingOutsource: Double = 0.0,
    val todayShiftPresent: Int = 0,
    val todayShiftLogged: Int = 0,
    val openBreakdowns: Int = 0,
    val monthlyOrderValues: List<Pair<String, Double>> = emptyList(),
    val monthlyInvoiceValues: List<Pair<String, Double>> = emptyList(),
    val monthlyTrend: List<MonthlySalesInvoicePoint> = emptyList(),
    val stageWorkloads: List<StageWorkload> = emptyList()
)

data class AiChatMessage(
    val id: String = "m_${System.currentTimeMillis()}_${(100..999).random()}",
    val isUser: Boolean,
    val content: String,
    val timestamp: String,
    val actions: List<AgentAction> = emptyList(),
    val modelUsed: String = "",
    val followUps: List<String> = emptyList(),
    val isFallbackOffline: Boolean = false,
    val fallbackReason: String = "",
    val feedback: String? = null,
    val reasoningContent: String = "",
    val providerUsed: String = "DEFAULT",
    val clarify: NexusClarifyRequest? = null,
    val nexusPlan: NexusPlan? = null
)

data class PendingDeleteEntry(
    val token: String,
    val collectionName: String,
    val docId: String,
    val label: String,
    val expiresAtMillis: Long
)

enum class ConfirmTone {
    DANGER,
    WARNING,
    PRIMARY
}

data class ConfirmDialogRequest(
    val title: String,
    val message: String,
    val confirmLabel: String = "Yes, Confirm",
    val cancelLabel: String = "No, Cancel",
    val tone: ConfirmTone = ConfirmTone.WARNING,
    val onConfirm: () -> Unit
)

class ErpViewModel(
    private val repository: ErpRepository,
    private val aiRepository: AiSettingsRepository
) : ViewModel() {

    private val rateLimiter = com.example.data.ActionRateLimiter()

    val safeCoroutineHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
        com.example.CrashGuardStore.recordCrash(aiRepository.appContext, Thread.currentThread().name, throwable)
        _snackbarMessage.value = "Action safely interrupted: ${com.example.sanitizeCrashText(throwable.localizedMessage)}"
    }

    private val aiProviderRepository = AiProviderRepository(aiRepository.appContext)

    val aiProviderSettings: StateFlow<AiProviderSettings> = aiProviderRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiProviderSettings())

    private val appSettingsRepository = AppSettingsRepository(aiRepository.appContext)

    val appSettings: StateFlow<AppSettingsState> = appSettingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettingsState())

    fun updateAppSettings(transform: (AppSettingsState) -> AppSettingsState) {
        viewModelScope.launch {
            appSettingsRepository.update(transform)
        }
    }

    private val _nvidiaTestResult = MutableStateFlow<NvidiaConnectionTestResult?>(null)
    val nvidiaTestResult: StateFlow<NvidiaConnectionTestResult?> = _nvidiaTestResult.asStateFlow()

    private val _nvidiaTesting = MutableStateFlow(false)
    val nvidiaTesting: StateFlow<Boolean> = _nvidiaTesting.asStateFlow()

    private val nexusBridge = NexusDeviceBridge(aiRepository.appContext)

    val nexusVault: StateFlow<NexusVaultState> = nexusBridge.vaultFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, NexusVaultState())

    private val _nexusLanScanning = MutableStateFlow(false)
    val nexusLanScanning: StateFlow<Boolean> = _nexusLanScanning.asStateFlow()

    private val _nexusLanResult = MutableStateFlow<NexusLanScanResult?>(null)
    val nexusLanResult: StateFlow<NexusLanScanResult?> = _nexusLanResult.asStateFlow()

    private val _nexusTvDiscovering = MutableStateFlow(false)
    val nexusTvDiscovering: StateFlow<Boolean> = _nexusTvDiscovering.asStateFlow()

    private val _nexusTvReport = MutableStateFlow<NexusTvDiagnosticReport?>(null)
    val nexusTvReport: StateFlow<NexusTvDiagnosticReport?> = _nexusTvReport.asStateFlow()

    private val _nexusRepos = MutableStateFlow<List<GithubRepoSummary>>(emptyList())
    val nexusRepos: StateFlow<List<GithubRepoSummary>> = _nexusRepos.asStateFlow()

    private val _nexusOnlineResults = MutableStateFlow<List<NexusOnlineSearchResult>>(emptyList())
    val nexusOnlineResults: StateFlow<List<NexusOnlineSearchResult>> = _nexusOnlineResults.asStateFlow()

    private val _nexusSearchingOnline = MutableStateFlow(false)
    val nexusSearchingOnline: StateFlow<Boolean> = _nexusSearchingOnline.asStateFlow()

    private val _aiStreamingReasoning = MutableStateFlow<String?>(null)
    val aiStreamingReasoning: StateFlow<String?> = _aiStreamingReasoning.asStateFlow()

    private val _screenCopilotStreamingReasoning = MutableStateFlow<String?>(null)
    val screenCopilotStreamingReasoning: StateFlow<String?> = _screenCopilotStreamingReasoning.asStateFlow()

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

    private val _isDeviceOffline = MutableStateFlow(false)
    val isDeviceOffline: StateFlow<Boolean> = _isDeviceOffline.asStateFlow()

    private val _offlineGraceElapsed = MutableStateFlow(false)
    val offlineGraceElapsed: StateFlow<Boolean> = _offlineGraceElapsed.asStateFlow()

    private var offlineGraceJob: kotlinx.coroutines.Job? = null
    private val _lastSyncDiagnosticError = MutableStateFlow<String?>(null)

    val syncErrorInfo: StateFlow<Map<String, CollectionSyncError>> = repository.syncErrorInfo

    val sanitizedDocWarningCount: StateFlow<Int> = repository.sanitizedDocCounts
        .map { it.values.sum() }
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val pendingSyncCount: StateFlow<Int> = repository.pendingWriteCollections
        .map { it.values.sum() }
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val fromCacheCollectionCount: StateFlow<Int> = repository.fromCacheCollections
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val isForceSyncing: StateFlow<Boolean> = repository.isForceSyncing

    val activeProjectId: StateFlow<String> = repository.activeProjectIdFlow
    val activeDatabaseId: StateFlow<String> = repository.activeDatabaseIdFlow
    val activeProfileName: StateFlow<String> = repository.activeProfileName
    val lastServerSyncAt: StateFlow<String?> = repository.lastServerSyncAt
    val syncErrorDetails: StateFlow<Map<String, String>> = repository.syncErrorDetails

    private data class SyncBadgeInputs(
        val errs: Map<String, String>,
        val pending: Int,
        val cacheCount: Int,
        val forceSyncing: Boolean,
        val lastSync: String?
    )

    val cloudSyncBadge: StateFlow<CloudSyncBadgeState> = combine(
        combine(
            syncErrorDetails,
            pendingSyncCount,
            fromCacheCollectionCount,
            isForceSyncing,
            lastServerSyncAt
        ) { errs, pending, cacheCount, forceSyncing, lastSync ->
            SyncBadgeInputs(errs, pending, cacheCount, forceSyncing, lastSync)
        },
        isDeviceOffline,
        offlineGraceElapsed
    ) { inputs, offline, graceElapsed ->
        DashboardMetrics.resolveCloudSyncBadge(
            syncErrorsCount = inputs.errs.size,
            pendingSyncCount = inputs.pending,
            fromCacheCount = inputs.cacheCount,
            isForceSyncing = inputs.forceSyncing,
            lastServerSyncAt = inputs.lastSync,
            isDeviceOffline = offline,
            offlineGraceElapsed = graceElapsed
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        CloudSyncBadgeState(CloudSyncLevel.SYNCING, "Syncing", "Connecting to Cloud Firestore")
    )

    val isPrimaryCloudTarget: StateFlow<Boolean> = combine(
        repository.activeProfileName,
        repository.activeProjectIdFlow,
        repository.activeDatabaseIdFlow
    ) { profile, projectId, dbId ->
        profile == "PRIMARY" && CloudSyncParity.isPrimaryTarget(projectId, dbId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), repository.isPrimaryCloudTarget())

    val firestoreDatabaseId: String get() = repository.getDatabaseId()
    val signedInEmail: String get() = repository.getSignedInEmail()

    private var lastResumeSyncAtMs = 0L

    fun triggerResumeServerSync(force: Boolean = false) {
        if (_session.value.status != AccessStatus.AUTHORIZED || isForceSyncing.value || _isDeviceOffline.value) return
        val now = System.currentTimeMillis()
        if (!force && now - lastResumeSyncAtMs < 300_000L && _streamError.value.isNullOrBlank()) return
        lastResumeSyncAtMs = now
        viewModelScope.launch {
            val s = _session.value
            repository.forceServerResync(isAdmin = s.isAdmin, myUid = s.member?.uid).fold(
                onSuccess = { report ->
                    if (!report.hasErrors) {
                        _streamError.value = null
                    }
                    // Silent during automatic background/resume checks (no snackbar spam)
                },
                onFailure = { err ->
                    _lastSyncDiagnosticError.value = err.localizedMessage
                }
            )
        }
    }

    fun clearStreamError() {
        _streamError.value = null
    }

    fun buildSyncDiagnosticsText(): String {
        val errs = syncErrorInfo.value
        val legacyErrs = syncErrorDetails.value
        val lines = mutableListOf(
            "GVPL Nexus ERP — Sync Diagnostics",
            "Network: ${if (_isDeviceOffline.value) "Offline" else "Online"}${if (_offlineGraceElapsed.value) " (Grace Elapsed)" else ""}",
            "Badge: ${cloudSyncBadge.value.label}",
            "Project: ${activeProjectId.value}",
            "Database: ${activeDatabaseId.value}",
            "Workspace: ${ErpConstants.WORKSPACE_ID}",
            "Financial Year: ${selectedFinancialYear.value}",
            "Last Server Sync: ${lastServerSyncAt.value ?: "Not yet verified"}",
            "Pending Writes: ${pendingSyncCount.value}",
            "Cached Streams: ${fromCacheCollectionCount.value}",
            "Sanitized Legacy Docs: ${sanitizedDocWarningCount.value}",
            "Errors: ${errs.size.coerceAtLeast(legacyErrs.size)}"
        )
        if (errs.isNotEmpty()) {
            errs.values.forEach { info ->
                lines += "  - ${info.collectionName} [${info.code}] (${info.timestamp}): ${info.message}"
            }
        } else if (legacyErrs.isNotEmpty()) {
            legacyErrs.forEach { (col, msg) ->
                lines += "  - $col: $msg"
            }
        }
        return lines.joinToString("\n")
    }

    fun resetToPrimaryCloudTarget() {
        viewModelScope.launch {
            repository.resetToDefaultFirestore()
            lastResumeSyncAtMs = 0L
            showMessage("Reset to Primary GVPL Cloud (${CloudSyncParity.PRIMARY_PROJECT_ID}). Verifying server...")
            forceCloudResync(manual = true)
        }
    }

    fun forceCloudResync(manual: Boolean = true) {
        if (isForceSyncing.value) return
        viewModelScope.launch {
            lastResumeSyncAtMs = System.currentTimeMillis()
            val s = _session.value
            repository.forceServerResync(isAdmin = s.isAdmin, myUid = s.member?.uid).fold(
                onSuccess = { report ->
                    if (!report.hasErrors) {
                        _streamError.value = null
                    }
                    if (manual) {
                        showMessage(CloudSyncParity.formatResyncSummary(report))
                    }
                },
                onFailure = { err ->
                    val role = _session.value.member?.role
                    val msg = repository.formatCloudError(
                        err,
                        "Force sync failed: Check network connection",
                        role = role
                    )
                    _lastSyncDiagnosticError.value = msg
                    if (manual) {
                        showMessage(msg)
                    }
                }
            )
        }
    }

    fun idempotencySummary(): com.example.data.IdempotencySummary = repository.idempotencySummary()

    fun clearLocalCacheAndResync(cacheDir: File) {
        if (isForceSyncing.value) return
        viewModelScope.launch {
            val updDir = File(cacheDir, "updates")
            val expDir = File(cacheDir, "exports")
            var freed = 0
            updDir.listFiles()?.forEach { if (it.delete()) freed++ }
            expDir.listFiles()?.forEach { if (it.delete()) freed++ }
            repository.clearFirestorePersistenceCache().fold(
                onSuccess = {
                    val s = _session.value
                    val resyncRes = repository.forceServerResync(isAdmin = s.isAdmin, myUid = s.member?.uid)
                    refreshSession()
                    resyncRes.fold(
                        onSuccess = { report ->
                            if (!report.hasErrors) {
                                _streamError.value = null
                            }
                            showMessage("Cleared local cache ($freed files). ${CloudSyncParity.formatResyncSummary(report)}")
                        },
                        onFailure = { err ->
                            val role = _session.value.member?.role
                            val msg = repository.formatCloudError(
                                err,
                                "Local cache cleared ($freed files), but server reload failed",
                                role = role
                            )
                            _streamError.value = msg
                            showMessage(msg)
                        }
                    )
                },
                onFailure = { err ->
                    val msg = "Local cache reset FAILED: ${err.localizedMessage ?: "Close & reopen app, then retry"}"
                    _streamError.value = msg
                    showMessage(msg)
                }
            )
        }
    }

    val globalRollup: StateFlow<ErpRollupRecord?> = repository.observeGlobalRollup()
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val collectionWindowMeta: StateFlow<Map<String, CollectionWindowMeta>> = repository.collectionWindowMeta

    private fun classForCollection(collectionName: String): Class<out Any>? = when (collectionName) {
        "config_masters" -> ConfigMasterRecord::class.java
        "employees" -> EmployeeRecord::class.java
        "parties" -> PartyRecord::class.java
        "items" -> ItemRecord::class.java
        "purchase_orders" -> PurchaseDocRecord::class.java
        "store_transactions" -> StoreTxnRecord::class.java
        "prcs" -> PrcRecord::class.java
        "process_logs" -> ProcessLogRecord::class.java
        "outsource_challans" -> OutsourceChallanRecord::class.java
        "qc_records" -> QcRecord::class.java
        "sales_docs" -> SalesDocRecord::class.java
        "dispatches" -> DispatchRecord::class.java
        "shift_attendance" -> ShiftAttendanceRecord::class.java
        "machine_downtime" -> MachineDowntimeRecord::class.java
        "audit_logs" -> AuditLogRecord::class.java
        "finance_vouchers" -> FinanceVoucherRecord::class.java
        "valve_serials" -> ValveSerialRecord::class.java
        "bom_definitions" -> BomDefinitionRecord::class.java
        "capa_records" -> CapaRecord::class.java
        "vendor_rates" -> VendorRateRecord::class.java
        "factory_expenses" -> FactoryExpenseRecord::class.java
        "payroll_records" -> PayrollRecord::class.java
        "gate_and_audit_records" -> GateAndAuditRecord::class.java
        "tooling_assets" -> ToolingAssetRecord::class.java
        "qa_compliance_records" -> QaComplianceRecord::class.java
        "crm_and_service_records" -> CrmServiceRecord::class.java
        "banking_compliance_records" -> BankingComplianceRecord::class.java
        "ibr_mtcs" -> IbrMtcRecord::class.java
        "ibr_logs" -> IbrLogRecord::class.java
        "ibr_moves" -> IbrMoveRecord::class.java
        "ibr_orders" -> IbrOrderRecord::class.java
        "presence_sessions" -> PresenceSessionRecord::class.java
        "system_counters" -> SystemCounterRecord::class.java
        else -> null
    }

    fun loadMoreCollection(collectionName: String) {
        val clazz = classForCollection(collectionName) ?: return
        viewModelScope.launch {
            repository.loadMoreCollection(collectionName, clazz).fold(
                onSuccess = { loaded ->
                    if (loaded == 0) {
                        showMessage("Reached end of cloud archive for $collectionName")
                    } else {
                        showMessage("Loaded +$loaded older records from cloud ($collectionName)")
                    }
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Failed loading older $collectionName rows"))
                }
            )
        }
    }

    fun searchCloudHistory(collectionName: String, queryText: String) {
        val clean = queryText.trim()
        if (clean.length < 2) {
            showMessage("Enter at least 2 characters to search Cloud Archive")
            return
        }
        val clazz = classForCollection(collectionName) ?: return
        viewModelScope.launch {
            repository.searchCollectionHistory(collectionName, clazz, clean).fold(
                onSuccess = { found ->
                    if (found.isEmpty()) {
                        showMessage("No additional archive records matched \"$clean\"")
                    } else {
                        showMessage("Cloud Archive loaded ${found.size} matching record(s) for \"$clean\"")
                    }
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Cloud search failed for $collectionName"))
                }
            )
        }
    }

    // Live Firestore streams kept alive for the whole signed-in session (never torn down on tab switch)
    private fun <T> Flow<List<T>>.safeListState(): StateFlow<List<T>> = this
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            _lastSyncDiagnosticError.value = (fsError ?: error).localizedMessage ?: "Cloud sync error"
            // Never emit emptyList() here so healthy cached/in-memory lists are never wiped to 0 on transient error
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val workspaceMeta: StateFlow<WorkspaceMeta?> = repository.observeWorkspaceMeta()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val sharedAiConfig: StateFlow<SharedAiConfig?> = repository.observeSharedAiConfig()
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    // Admin-only shared API key vault (never observed for non-admin staff to avoid PERMISSION_DENIED)
    val adminSharedAiKey: StateFlow<String> = _session
        .map { it.isAdmin }
        .distinctUntilChanged()
        .flatMapLatest { isAdmin ->
            if (isAdmin) repository.observeAdminAiKey() else flowOf("")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "")

    val legacyFlags: StateFlow<LegacyFeatureFlags> = sharedAiConfig
        .let { flow ->
            combine(flow, _session) { cfg, _ -> cfg?.legacyFeatureFlags ?: LegacyFeatureFlags() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LegacyFeatureFlags())
        }

    val universalStorageConfig: StateFlow<UniversalStoragePublicConfig> = repository.observeUniversalStorageConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UniversalStoragePublicConfig())

    // Admin-only Private Server & Other Cloud credential vault
    val universalStorageSecrets: StateFlow<UniversalStorageAdminSecrets> = _session
        .map { it.isAdmin }
        .distinctUntilChanged()
        .flatMapLatest { isAdmin ->
            if (isAdmin) repository.observeUniversalStorageAdminSecrets() else flowOf(UniversalStorageAdminSecrets())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UniversalStorageAdminSecrets())

    private val _storageConnectionResults = MutableStateFlow<Map<String, ConnectionTestResult>>(emptyMap())
    val storageConnectionResults: StateFlow<Map<String, ConnectionTestResult>> = _storageConnectionResults.asStateFlow()

    private val _testingConnectionProfileId = MutableStateFlow<String?>(null)
    val testingConnectionProfileId: StateFlow<String?> = _testingConnectionProfileId.asStateFlow()

    private val _liveMirrorStatus = MutableStateFlow(LiveMirrorStatus())
    val liveMirrorStatus: StateFlow<LiveMirrorStatus> = _liveMirrorStatus.asStateFlow()

    private val _offlineStorageQueue = MutableStateFlow<List<OfflineStorageQueueItem>>(emptyList())
    val offlineStorageQueue: StateFlow<List<OfflineStorageQueueItem>> = _offlineStorageQueue.asStateFlow()

    private val _offlineQueueSyncing = MutableStateFlow(false)
    val offlineQueueSyncing: StateFlow<Boolean> = _offlineQueueSyncing.asStateFlow()

    private val _migrationCheckpoint = MutableStateFlow<MigrationCheckpoint?>(null)
    val migrationCheckpoint: StateFlow<MigrationCheckpoint?> = _migrationCheckpoint.asStateFlow()

    private val _migrationIntegrityReport = MutableStateFlow<MigrationIntegrityReport?>(null)
    val migrationIntegrityReport: StateFlow<MigrationIntegrityReport?> = _migrationIntegrityReport.asStateFlow()

    private val _localStorageActivities = MutableStateFlow<List<StorageActivityEntry>>(emptyList())

    private val _storageDraftConfig = MutableStateFlow(UniversalStoragePublicConfig())
    val storageDraftConfig: StateFlow<UniversalStoragePublicConfig> = _storageDraftConfig.asStateFlow()

    private val _storageDraftSecrets = MutableStateFlow(UniversalStorageAdminSecrets())
    val storageDraftSecrets: StateFlow<UniversalStorageAdminSecrets> = _storageDraftSecrets.asStateFlow()

    private val _storageDraftAllowlistText = MutableStateFlow(
        UniversalStorageEngine.DEFAULT_LAN_ALLOWLIST_HOSTS.joinToString(", ")
    )
    val storageDraftAllowlistText: StateFlow<String> = _storageDraftAllowlistText.asStateFlow()

    private val _hasUnsavedStorageDraft = MutableStateFlow(false)
    val hasUnsavedStorageDraft: StateFlow<Boolean> = _hasUnsavedStorageDraft.asStateFlow()

    private val _hasUnsavedStorageSecrets = MutableStateFlow(false)
    val hasUnsavedStorageSecrets: StateFlow<Boolean> = _hasUnsavedStorageSecrets.asStateFlow()

    private val _savingStorageSettings = MutableStateFlow(false)
    val savingStorageSettings: StateFlow<Boolean> = _savingStorageSettings.asStateFlow()

    private val _switchingStorageProvider = MutableStateFlow(false)
    val switchingStorageProvider: StateFlow<Boolean> = _switchingStorageProvider.asStateFlow()

    private val _storageLastDiagnostic = MutableStateFlow<StorageDiagnosticError?>(null)
    val storageLastDiagnostic: StateFlow<StorageDiagnosticError?> = _storageLastDiagnostic.asStateFlow()

    private var hasLoadedCachedConfig = false
    private var hasLoadedCachedSecrets = false
    private var hasCloudSecretsSnapshot = false
    private var lastFailedStorageRetry: (() -> Unit)? = null

    fun clearStorageDiagnostic() {
        _storageLastDiagnostic.value = null
    }

    fun retryLastStorageOperation() {
        val action = lastFailedStorageRetry ?: return
        _storageLastDiagnostic.value = null
        action()
    }

    private var storageAppContext: Context? = null
    private var storageConnectivityCallback: ConnectivityManager.NetworkCallback? = null
    private var storageConnectivityManager: ConnectivityManager? = null

    fun initStorageLocalState(context: Context) {
        val appCtx = context.applicationContext
        val firstBind = storageAppContext == null
        storageAppContext = appCtx
        if (firstBind) {
            com.example.CrashGuardStore.consumeLastCrashNotice(appCtx)?.let { crashSummary ->
                showMessage("Recovered cleanly from previous unexpected error: $crashSummary")
            }
        }
        _offlineStorageQueue.value = StorageOfflineQueue.getItems(appCtx)
        _migrationCheckpoint.value = StorageOfflineQueue.getCheckpoint(appCtx)
        _localStorageActivities.value = StorageOfflineQueue.getLocalActivities(appCtx)

        if (!_hasUnsavedStorageDraft.value) {
            StorageOfflineQueue.loadCachedStorageConfig(appCtx)?.let { cachedCfg ->
                hasLoadedCachedConfig = true
                _storageDraftConfig.value = cachedCfg
                _storageDraftAllowlistText.value = cachedCfg.lanAllowlistHosts.joinToString(", ")
            }
        }
        if (_session.value.isAdmin) {
            if (!_hasUnsavedStorageSecrets.value) {
                StorageOfflineQueue.loadCachedStorageSecrets(appCtx)?.let { cachedSecs ->
                    hasLoadedCachedSecrets = true
                    _storageDraftSecrets.value = cachedSecs
                }
            }
        } else {
            StorageOfflineQueue.clearCachedStorageSecrets(appCtx)
        }

        if (firstBind && storageConnectivityCallback == null) {
            runCatching {
                val cm = appCtx.getSystemService(ConnectivityManager::class.java)
                if (cm != null) {
                    storageConnectivityManager = cm
                    val initialCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                    val initiallyOnline = initialCaps != null &&
                        initialCaps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    _isDeviceOffline.value = !initiallyOnline
                    _offlineGraceElapsed.value = !initiallyOnline
                    val cb = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            offlineGraceJob?.cancel()
                            val wasOffline = _isDeviceOffline.value
                            _isDeviceOffline.value = false
                            _offlineGraceElapsed.value = false
                            viewModelScope.launch {
                                if (wasOffline) {
                                    delay(600L)
                                    repository.nudgeReconnect()
                                    if (_session.value.status == AccessStatus.AUTHORIZED) {
                                        triggerResumeServerSync(force = true)
                                    }
                                }
                                if (_offlineStorageQueue.value.isNotEmpty() && !_offlineQueueSyncing.value) {
                                    delay(900L)
                                    flushOfflineStorageQueue(appCtx, manual = false)
                                }
                            }
                        }

                        override fun onLost(network: Network) {
                            // Apply 5-second grace window before flipping global badge to Offline Cache
                            offlineGraceJob?.cancel()
                            _isDeviceOffline.value = true
                            _offlineGraceElapsed.value = false
                            offlineGraceJob = viewModelScope.launch {
                                delay(5000L)
                                if (_isDeviceOffline.value) {
                                    _offlineGraceElapsed.value = true
                                }
                            }
                        }
                    }
                    cm.registerDefaultNetworkCallback(cb)
                    storageConnectivityCallback = cb
                }
            }
        }
        if (firstBind && _offlineStorageQueue.value.isNotEmpty()) {
            viewModelScope.launch {
                flushOfflineStorageQueue(appCtx, manual = false)
            }
        }
    }

    private fun toFirestoreAuditAction(actionTag: String): String = when (actionTag) {
        "CONFIG_EXPORT" -> "EXPORT"
        "SYNC_PULL" -> "RESTORE"
        "SYNC_PUSH", "QUEUE_FLUSH" -> "TRANSFER"
        "INTEGRITY_VERIFIED" -> "APPROVE"
        else -> "SETTINGS"
    }

    private fun inferActivityTone(actionTag: String, summary: String): StorageActivityTone = when {
        actionTag == "MIRROR_FAIL" || summary.contains("failed", true) -> StorageActivityTone.DANGER
        actionTag == "QUEUE_ENQUEUED" || summary.contains("warning", true) -> StorageActivityTone.WARNING
        actionTag in setOf("MIRROR_RECOVERED", "QUEUE_FLUSH", "INTEGRITY_VERIFIED", "SWITCH", "CONFIG_EXPORT", "CONFIG_IMPORT", "SYNC_PUSH", "SYNC_PULL") -> StorageActivityTone.SUCCESS
        else -> StorageActivityTone.INFO
    }

    private fun recordStorageActivity(
        actionTag: String,
        targetLabel: String,
        summary: String,
        tone: StorageActivityTone = inferActivityTone(actionTag, summary),
        writeFirestore: Boolean = true,
        contextOverride: Context? = null
    ) {
        val actorName = _session.value.member?.displayName?.ifBlank { "GVPL Admin" }
            ?: signedInEmail.ifBlank { "GVPL Admin" }
        val ts = StorageOfflineQueue.nowTimestamp()
        val entry = StorageActivityEntry(
            id = "st_${System.currentTimeMillis()}_${(100..999).random()}",
            timestamp = ts,
            actorName = actorName,
            action = actionTag,
            targetLabel = targetLabel.take(80),
            summary = summary.take(260),
            tone = tone
        )
        val ctx = contextOverride?.applicationContext ?: storageAppContext
        if (ctx != null) {
            _localStorageActivities.value = StorageOfflineQueue.appendLocalActivity(ctx, entry)
        } else {
            _localStorageActivities.value = (listOf(entry) + _localStorageActivities.value).take(50)
        }
        if (writeFirestore) {
            viewModelScope.launch {
                val safeAction = toFirestoreAuditAction(actionTag)
                val safeDocRef = "[$actionTag] $targetLabel".take(105)
                repository.recordAuditLog("Cloud Storage", safeAction, safeDocRef, summary)
            }
        }
    }

    private val _selectedFinancialYear = MutableStateFlow(FinancialYearHelper.computeIndianFy())
    val selectedFinancialYear: StateFlow<String> = _selectedFinancialYear.asStateFlow()
    private var fyUserSelected = false
    private var autoRolledTargetFy: String? = null

    private val _confirmationRequest = MutableStateFlow<ConfirmDialogRequest?>(null)
    val confirmationRequest: StateFlow<ConfirmDialogRequest?> = _confirmationRequest.asStateFlow()

    fun requestConfirm(
        title: String,
        message: String,
        confirmLabel: String = "Yes, Confirm",
        cancelLabel: String = "No, Cancel",
        tone: ConfirmTone = ConfirmTone.WARNING,
        onConfirm: () -> Unit
    ) {
        _confirmationRequest.value = ConfirmDialogRequest(
            title = title,
            message = message,
            confirmLabel = confirmLabel,
            cancelLabel = cancelLabel,
            tone = tone,
            onConfirm = onConfirm
        )
    }

    fun confirmPendingAction() {
        val req = _confirmationRequest.value ?: return
        _confirmationRequest.value = null
        req.onConfirm()
    }

    fun dismissPendingAction() {
        _confirmationRequest.value = null
    }

    private val _pendingDeletes = MutableStateFlow<List<PendingDeleteEntry>>(emptyList())
    val pendingDeletes: StateFlow<List<PendingDeleteEntry>> = _pendingDeletes.asStateFlow()
    private val pendingDeleteJobs = mutableMapOf<String, Job>()

    private fun <T> Flow<List<T>>.filterNotPending(
        collectionName: String,
        idOf: (T) -> String
    ): StateFlow<List<T>> = combine(this, _pendingDeletes) { list, pending ->
        val hiddenIds = pending.asSequence()
            .filter { it.collectionName == collectionName }
            .map { it.docId }
            .toSet()
        if (hiddenIds.isEmpty()) list else list.filter { idOf(it) !in hiddenIds }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun clearPendingDeletes() {
        pendingDeleteJobs.values.forEach { it.cancel() }
        pendingDeleteJobs.clear()
        _pendingDeletes.value = emptyList()
    }

    fun undoPendingDelete(token: String) {
        pendingDeleteJobs.remove(token)?.cancel()
        val entry = _pendingDeletes.value.firstOrNull { it.token == token }
        _pendingDeletes.value = _pendingDeletes.value.filterNot { it.token == token }
        if (entry != null) {
            showMessage("Restored ${entry.label} (delete cancelled)")
        }
    }

    private fun enqueueDeferredDelete(
        collectionName: String,
        docId: String,
        label: String,
        onCommit: suspend () -> Unit
    ) {
        val token = "$collectionName::$docId"
        if (pendingDeleteJobs.containsKey(token)) return
        val displayLabel = label.ifBlank { docId }
        val entry = PendingDeleteEntry(
            token = token,
            collectionName = collectionName,
            docId = docId,
            label = displayLabel,
            expiresAtMillis = System.currentTimeMillis()
        )
        _pendingDeletes.value = _pendingDeletes.value.filterNot { it.token == token } + entry
        val job = viewModelScope.launch {
            try {
                onCommit()
            } finally {
                pendingDeleteJobs.remove(token)
                _pendingDeletes.value = _pendingDeletes.value.filterNot { it.token == token }
            }
        }
        pendingDeleteJobs[token] = job
    }

    private fun scheduleDeferredDelete(
        collectionName: String,
        docId: String,
        label: String,
        requireConfirm: Boolean = true,
        onCommit: suspend () -> Unit
    ) {
        val token = "$collectionName::$docId"
        if (pendingDeleteJobs.containsKey(token)) return
        val displayLabel = label.ifBlank { docId }
        if (!requireConfirm) {
            enqueueDeferredDelete(collectionName, docId, displayLabel, onCommit)
            return
        }
        val reversesStock = collectionName == "store_transactions" ||
            collectionName == "dispatches" ||
            collectionName == "qc_records" ||
            collectionName == "ibr_logs"
        val detail = when {
            collectionName == "sales_docs" ->
                "Are you sure you want to permanently delete \"$displayLabel\"? This will immediately delete it from Firebase Cloud and recalculate live demand across Item Master, Production, MRP & Dashboard."
            reversesStock ->
                "Are you sure you want to permanently delete \"$displayLabel\"? This will immediately delete it from Firebase Cloud and recalculate stock & linked records."
            else ->
                "Are you sure you want to permanently delete \"$displayLabel\" from Firebase Cloud?"
        }
        requestConfirm(
            title = "Delete Record?",
            message = detail,
            confirmLabel = "Yes, Delete Now",
            cancelLabel = "No, Cancel",
            tone = ConfirmTone.DANGER,
            onConfirm = { enqueueDeferredDelete(collectionName, docId, displayLabel, onCommit) }
        )
    }

    private val presenceDeviceId: String by lazy {
        PresenceEngine.getOrCreateDeviceId(aiRepository.appContext)
    }
    private val presenceSessionId: String = PresenceEngine.processSessionId
    val currentPresenceSessionId: String get() = presenceSessionId
    val currentPresenceSessionDocId: String
        get() = PresenceEngine.buildPresenceDocId(
            _session.value.member?.uid.orEmpty(),
            presenceDeviceId,
            presenceSessionId
        )
    private val _sessionRevokedEvent = MutableStateFlow(false)
    val sessionRevokedEvent: StateFlow<Boolean> = _sessionRevokedEvent.asStateFlow()
    fun consumeSessionRevokedEvent() {
        _sessionRevokedEvent.value = false
    }
    private val _isForegroundPresence = MutableStateFlow(true)
    private val _presenceClockMs = MutableStateFlow(System.currentTimeMillis())

    override fun onCleared() {
        clearPendingDeletes()
        val s = _session.value
        if (s.member != null) {
            repository.launchOfflinePresenceCleanup(
                deviceId = presenceDeviceId,
                sessionId = presenceSessionId,
                displayName = s.member.displayName.ifBlank { s.member.email.substringBefore("@") },
                role = s.member.role,
                appVersion = BuildConfig.VERSION_NAME
            )
        }
        storageConnectivityCallback?.let { cb ->
            runCatching { storageConnectivityManager?.unregisterNetworkCallback(cb) }
        }
        storageConnectivityCallback = null
        super.onCleared()
    }

    val companyInfoList: StateFlow<List<CompanyInfo>> = repository.observeCompanyInfo().safeListState()
    val configMasters: StateFlow<List<ConfigMasterRecord>> = repository.observeConfigMasters().safeListState().filterNotPending("config_masters") { it.id }
    val employees: StateFlow<List<EmployeeRecord>> = repository.observeEmployees().safeListState().filterNotPending("employees") { it.id }
    val members: StateFlow<List<WorkspaceMember>> = repository.observeMembers().safeListState()
    val presenceSessions: StateFlow<List<PresenceSessionRecord>> = repository.observePresenceSessions().safeListState()
    val systemCounters: StateFlow<List<SystemCounterRecord>> = repository.observeSystemCounters().safeListState()
    val onlineUsers: StateFlow<List<OnlineUserPresenceSummary>> = combine(
        presenceSessions,
        members,
        _presenceClockMs
    ) { sessionsList, memberList, nowMs ->
        PresenceEngine.aggregateOnlineUsers(
            sessions = sessionsList,
            members = memberList,
            nowMs = nowMs
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val parties: StateFlow<List<PartyRecord>> = repository.observeParties().safeListState().filterNotPending("parties") { it.id }
    val items: StateFlow<List<ItemRecord>> = repository.observeItems().safeListState().filterNotPending("items") { it.id }

    // Unfiltered transactional streams (used for FY discovery, numbering, referential integrity & Auto-Fix)
    val allPurchaseDocs: StateFlow<List<PurchaseDocRecord>> = repository.observePurchaseDocs().safeListState().filterNotPending("purchase_orders") { it.id }
    val allStoreTxns: StateFlow<List<StoreTxnRecord>> = repository.observeStoreTxns().safeListState().filterNotPending("store_transactions") { it.id }
    val allPrcs: StateFlow<List<PrcRecord>> = repository.observePrcs().safeListState().filterNotPending("prcs") { it.id }
    val allProcessLogs: StateFlow<List<ProcessLogRecord>> = repository.observeProcessLogs().safeListState().filterNotPending("process_logs") { it.id }
    val allOutsourceChallans: StateFlow<List<OutsourceChallanRecord>> = repository.observeOutsourceChallans().safeListState().filterNotPending("outsource_challans") { it.id }
    val allQcRecords: StateFlow<List<QcRecord>> = repository.observeQcRecords().safeListState().filterNotPending("qc_records") { it.id }
    val allSalesDocs: StateFlow<List<SalesDocRecord>> = repository.observeSalesDocs().safeListState().filterNotPending("sales_docs") { it.id }
    val allDispatches: StateFlow<List<DispatchRecord>> = repository.observeDispatches().safeListState().filterNotPending("dispatches") { it.id }
    val allShiftAttendance: StateFlow<List<ShiftAttendanceRecord>> = repository.observeShiftAttendance().safeListState().filterNotPending("shift_attendance") { it.id }
    val allMachineDowntime: StateFlow<List<MachineDowntimeRecord>> = repository.observeMachineDowntime().safeListState().filterNotPending("machine_downtime") { it.id }
    val auditLogs: StateFlow<List<AuditLogRecord>> = repository.observeAuditLogs()
        .map { OperationsLogEngine.sortAuditLogsNewestFirst(it) }
        .flowOn(Dispatchers.Default)
        .safeListState()

    val storageActivityFeed: StateFlow<List<StorageActivityEntry>> = combine(
        auditLogs,
        _localStorageActivities
    ) { audits, localEntries ->
        val fromAudits = audits
            .filter { it.module.equals("Cloud Storage", ignoreCase = true) || it.module.equals("Backup", ignoreCase = true) }
            .map { log ->
                val bracketMatch = Regex("^\\[([A-Z0-9_]+)]\\s*(.*)$").find(log.docRef.trim())
                val parsedTag = bracketMatch?.groupValues?.getOrNull(1)?.ifBlank { log.action } ?: log.action
                val parsedTarget = bracketMatch?.groupValues?.getOrNull(2)?.ifBlank { log.docRef } ?: log.docRef
                StorageActivityEntry(
                    id = "aud_${log.id}",
                    timestamp = log.logTime,
                    actorName = log.actorName.ifBlank { log.actorEmail.substringBefore("@").ifBlank { "Admin" } },
                    action = parsedTag,
                    targetLabel = parsedTarget.ifBlank { "Universal Storage" },
                    summary = log.summary,
                    tone = inferActivityTone(parsedTag, log.summary)
                )
            }
        val merged = mutableListOf<StorageActivityEntry>()
        val seenKeys = mutableSetOf<String>()
        (localEntries + fromAudits).forEach { entry ->
            val dedupKey = "${entry.action}|${entry.targetLabel}|${entry.summary.take(70)}"
            if (seenKeys.add(dedupKey)) {
                merged.add(entry)
            }
        }
        merged.take(40)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val teamMessages: StateFlow<List<TeamMessageRecord>> = _session
        .map { s ->
            when {
                s.status != AccessStatus.AUTHORIZED -> Triple(false, false, "")
                s.isAdmin -> Triple(true, true, s.member?.uid.orEmpty())
                else -> Triple(true, false, s.member?.uid.orEmpty())
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { (authorized, isAdmin, uid) ->
            when {
                !authorized -> flowOf(emptyList())
                isAdmin -> repository.observeTeamMessages(isAdmin = true, myUid = uid)
                uid.isNotBlank() -> repository.observeTeamMessages(isAdmin = false, myUid = uid)
                else -> flowOf(emptyList())
            }
        }
        .safeListState()
        .filterNotPending("team_messages") { it.id }

    private val _chatReadMap = MutableStateFlow<Map<String, Long>>(emptyMap())
    private var _chatReadLoadedForUid: String = ""
    val chatReadMap: StateFlow<Map<String, Long>> = _chatReadMap.asStateFlow()

    private val _chatSending = MutableStateFlow(false)
    val chatSending: StateFlow<Boolean> = _chatSending.asStateFlow()

    private val _chatSendError = MutableStateFlow<String?>(null)
    val chatSendError: StateFlow<String?> = _chatSendError.asStateFlow()

    val unreadByThread: StateFlow<Map<String, Int>> = combine(
        teamMessages,
        chatReadMap,
        _session
    ) { msgs, readMap, s ->
        val uid = s.member?.uid.orEmpty()
        if (s.status != AccessStatus.AUTHORIZED || uid.isBlank()) {
            emptyMap()
        } else {
            val effectiveRead = if (_chatReadLoadedForUid == uid) readMap else repository.loadChatReadMap(uid)
            TeamChatEngine.computeUnreadByThread(msgs, effectiveRead, uid)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val unreadChatCount: StateFlow<Int> = unreadByThread
        .map { map -> map.values.sum() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    fun markChatThreadRead(threadKey: String) {
        val uid = _session.value.member?.uid.orEmpty()
        val key = threadKey.trim()
        if (uid.isBlank() || key.isBlank() || key.startsWith("DM_PAIR:")) return
        if (_chatReadLoadedForUid != uid) {
            _chatReadLoadedForUid = uid
            _chatReadMap.value = repository.loadChatReadMap(uid)
        }
        val latestMsg = TeamChatEngine.latestMessageMillisForThread(teamMessages.value, key, uid)
        val stamp = maxOf(System.currentTimeMillis(), latestMsg)
        val current = _chatReadMap.value[key] ?: 0L
        if (stamp <= current && current > 0L) return
        val next = _chatReadMap.value + (key to stamp)
        _chatReadMap.value = next
        repository.saveChatReadMap(uid, next)
    }

    fun clearChatSendError() {
        _chatSendError.value = null
    }
    val allFinanceVouchers: StateFlow<List<FinanceVoucherRecord>> = repository.observeFinanceVouchers().safeListState().filterNotPending("finance_vouchers") { it.id }
    val allValveSerials: StateFlow<List<ValveSerialRecord>> = repository.observeValveSerials().safeListState().filterNotPending("valve_serials") { it.id }
    val bomDefinitions: StateFlow<List<BomDefinitionRecord>> = repository.observeBomDefinitions().safeListState().filterNotPending("bom_definitions") { it.id }
    val allCapaRecords: StateFlow<List<CapaRecord>> = repository.observeCapaRecords().safeListState().filterNotPending("capa_records") { it.id }
    val vendorRates: StateFlow<List<VendorRateRecord>> = repository.observeVendorRates().safeListState().filterNotPending("vendor_rates") { it.id }
    val allFactoryExpenses: StateFlow<List<FactoryExpenseRecord>> = repository.observeFactoryExpenses().safeListState().filterNotPending("factory_expenses") { it.id }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val payrollRecords: StateFlow<List<PayrollRecord>> = _session
        .map { s ->
            val canReadAll = s.status == AccessStatus.AUTHORIZED && (
                s.isAdmin ||
                    GvplUserCatalog.canPerformModuleAction(s.member, false, "User Master", 'R') ||
                    GvplUserCatalog.canPerformModuleAction(s.member, false, "Account Master", 'R') ||
                    GvplUserCatalog.canPerformModuleAction(s.member, false, "Configuration", 'R')
                )
            if (s.status != AccessStatus.AUTHORIZED) "NONE"
            else if (canReadAll) "ALL"
            else s.member?.uid.orEmpty()
        }
        .distinctUntilChanged()
        .flatMapLatest { scope ->
            when {
                scope == "NONE" -> flowOf(emptyList())
                scope == "ALL" -> repository.observePayrollRecords(null)
                scope.isNotBlank() -> repository.observePayrollRecords(scope)
                else -> flowOf(emptyList())
            }
        }
        .safeListState()
        .filterNotPending("payroll_records") { it.id }
    val gateAndAuditRecords: StateFlow<List<GateAndAuditRecord>> = repository.observeGateAndAuditRecords().safeListState().filterNotPending("gate_and_audit_records") { it.id }
    val toolingAssets: StateFlow<List<ToolingAssetRecord>> = repository.observeToolingAssets().safeListState().filterNotPending("tooling_assets") { it.id }
    val qaComplianceRecords: StateFlow<List<QaComplianceRecord>> = repository.observeQaComplianceRecords().safeListState().filterNotPending("qa_compliance_records") { it.id }
    val crmServiceRecords: StateFlow<List<CrmServiceRecord>> = repository.observeCrmServiceRecords().safeListState().filterNotPending("crm_and_service_records") { it.id }
    val bankingComplianceRecords: StateFlow<List<BankingComplianceRecord>> = repository.observeBankingComplianceRecords().safeListState().filterNotPending("banking_compliance_records") { it.id }
    val ibrMtcs: StateFlow<List<IbrMtcRecord>> = repository.observeIbrMtcs().safeListState().filterNotPending("ibr_mtcs") { it.id }
    val ibrLogs: StateFlow<List<IbrLogRecord>> = repository.observeIbrLogs().safeListState().filterNotPending("ibr_logs") { it.id }
    val ibrMoves: StateFlow<List<IbrMoveRecord>> = repository.observeIbrMoves().safeListState().filterNotPending("ibr_moves") { it.id }
    val ibrOrders: StateFlow<List<IbrOrderRecord>> = repository.observeIbrOrders().safeListState().filterNotPending("ibr_orders") { it.id }

    private val _localCachedLearningRules = MutableStateFlow(aiRepository.loadCachedLearningRules())
    private val cloudAiLearningRules: StateFlow<List<AiLearningRuleRecord>> =
        repository.observeAiLearningRules()
            .onEach { cloud ->
                if (cloud.isNotEmpty()) {
                    val merged = AiLearningLocalCache.merge(cloud, _localCachedLearningRules.value)
                    _localCachedLearningRules.value = merged
                    aiRepository.saveCachedLearningRules(merged)
                }
            }
            .safeListState()
            .filterNotPending(ErpConstants.COLLECTION_AI_LEARNING_MEMORY) { it.id }

    val aiLearningRules: StateFlow<List<AiLearningRuleRecord>> =
        combine(cloudAiLearningRules, _localCachedLearningRules) { cloud, cached ->
            AiLearningLocalCache.merge(cloud, cached)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, _localCachedLearningRules.value)

    private fun <T> Flow<List<T>>.filterByFy(
        docNoOf: (T) -> String?,
        dateOf: (T) -> String?,
        keepPredicate: (T) -> Boolean = { false }
    ): StateFlow<List<T>> = combine(this, selectedFinancialYear, legacyFlags) { list, fy, flags ->
        if (flags.legacyAllYearsUnfiltered) list
        else list.filter { keepPredicate(it) || FinancialYearHelper.belongsToFy(fy, docNoOf(it), dateOf(it)) }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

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
    val financeVouchers: StateFlow<List<FinanceVoucherRecord>> = allFinanceVouchers.filterByFy({ it.voucherNo }, { it.voucherDate })
    val valveSerials: StateFlow<List<ValveSerialRecord>> = allValveSerials.filterByFy({ it.prcNo }, { it.mtcDate }, keepPredicate = { it.mtcDate.isBlank() })
    val capaRecords: StateFlow<List<CapaRecord>> = allCapaRecords.filterByFy({ it.capaNo }, { it.complaintDate }, keepPredicate = { it.status != "CLOSED" })
    val factoryExpenses: StateFlow<List<FactoryExpenseRecord>> = allFactoryExpenses.filterByFy({ it.expenseNo }, { it.expenseDate })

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
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, ErpConstants.FINANCIAL_YEARS)

    private val _lowStockMultiplier = MutableStateFlow(1.0f)
    fun setLowStockMultiplier(value: Float) {
        val clamped = value.coerceIn(0.5f, 3.0f)
        if (_lowStockMultiplier.value != clamped) {
            _lowStockMultiplier.value = clamped
        }
    }

    private val _alertTriageMap = MutableStateFlow<Map<String, AlertTriageEntry>>(emptyMap())
    private var _alertTriageLoadedForUid: String = ""
    val alertTriageMap: StateFlow<Map<String, AlertTriageEntry>> = _alertTriageMap.asStateFlow()

    private fun ensureAlertTriageLoaded(uid: String): Map<String, AlertTriageEntry> {
        if (uid.isBlank()) return emptyMap()
        if (_alertTriageLoadedForUid != uid) {
            _alertTriageLoadedForUid = uid
            _alertTriageMap.value = repository.loadAlertTriageMap(uid)
        }
        return _alertTriageMap.value
    }

    private data class AlertStreamA(
        val items: List<ItemRecord>,
        val prcs: List<PrcRecord>,
        val qcRecords: List<QcRecord>,
        val configMasters: List<ConfigMasterRecord>,
        val outsourceChallans: List<OutsourceChallanRecord>
    )

    private data class AlertStreamB(
        val dispatches: List<DispatchRecord>,
        val machineDowntime: List<MachineDowntimeRecord>,
        val members: List<WorkspaceMember>,
        val salesDocs: List<SalesDocRecord>,
        val purchaseDocs: List<PurchaseDocRecord>
    )

    private data class AlertStreamC(
        val qaCompliance: List<QaComplianceRecord>,
        val gateAndAudit: List<GateAndAuditRecord>,
        val toolingAssets: List<ToolingAssetRecord>,
        val bankingCompliance: List<BankingComplianceRecord>,
        val isAdmin: Boolean,
        val lowStockMultiplier: Float
    )

    val allSmartAlerts: StateFlow<List<ErpSmartAlert>> = combine(
        combine(items, prcs, qcRecords, configMasters, outsourceChallans) { i, p, q, cfg, vc ->
            AlertStreamA(i, p, q, cfg, vc)
        },
        combine(dispatches, machineDowntime, members, salesDocs, purchaseDocs) { d, dt, mem, sls, po ->
            AlertStreamB(d, dt, mem, sls, po)
        },
        combine(
            combine(qaComplianceRecords, gateAndAuditRecords, toolingAssets, bankingComplianceRecords) { qa, ga, tl, bk ->
                listOf<Any>(qa, ga, tl, bk)
            },
            _session,
            _lowStockMultiplier
        ) { p4, s, mult ->
            @Suppress("UNCHECKED_CAST")
            AlertStreamC(
                qaCompliance = p4[0] as List<QaComplianceRecord>,
                gateAndAudit = p4[1] as List<GateAndAuditRecord>,
                toolingAssets = p4[2] as List<ToolingAssetRecord>,
                bankingCompliance = p4[3] as List<BankingComplianceRecord>,
                isAdmin = s.isAdmin,
                lowStockMultiplier = mult
            )
        }
    ) { a, b, c ->
        SmartAlertsEngine.computeAlerts(
            items = a.items,
            prcs = a.prcs,
            qcRecords = a.qcRecords,
            configMasters = a.configMasters,
            outsourceChallans = a.outsourceChallans,
            dispatches = b.dispatches,
            machineDowntime = b.machineDowntime,
            members = b.members,
            salesDocs = b.salesDocs,
            purchaseDocs = b.purchaseDocs,
            qaComplianceRecords = c.qaCompliance,
            gateAndAuditRecords = c.gateAndAudit,
            toolingAssets = c.toolingAssets,
            bankingComplianceRecords = c.bankingCompliance,
            isAdmin = c.isAdmin,
            lowStockMultiplier = c.lowStockMultiplier
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val smartAlerts: StateFlow<List<ErpSmartAlert>> = combine(
        allSmartAlerts,
        alertTriageMap,
        _session
    ) { alerts, triageMap, s ->
        val uid = s.member?.uid.orEmpty()
        val effectiveMap = if (_alertTriageLoadedForUid == uid) triageMap else repository.loadAlertTriageMap(uid)
        val nowMs = System.currentTimeMillis()
        alerts.filter { !SmartAlertsEngine.isTriaged(effectiveMap[it.id], nowMs) }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun acknowledgeAlert(alertId: String) {
        val uid = _session.value.member?.uid.orEmpty()
        if (uid.isBlank() || alertId.isBlank()) return
        val current = ensureAlertTriageLoaded(uid)
        val next = current + (alertId to AlertTriageEntry(mode = "ACK", untilMillis = Long.MAX_VALUE))
        _alertTriageMap.value = next
        repository.saveAlertTriageMap(uid, next)
        showMessage("Alert acknowledged")
    }

    fun snoozeAlert(alertId: String, durationMs: Long, label: String) {
        val uid = _session.value.member?.uid.orEmpty()
        if (uid.isBlank() || alertId.isBlank()) return
        val current = ensureAlertTriageLoaded(uid)
        val next = current + (alertId to AlertTriageEntry(mode = "SNOOZE", untilMillis = System.currentTimeMillis() + durationMs))
        _alertTriageMap.value = next
        repository.saveAlertTriageMap(uid, next)
        showMessage("Alert snoozed for $label")
    }

    fun restoreAlert(alertId: String) {
        val uid = _session.value.member?.uid.orEmpty()
        if (uid.isBlank() || alertId.isBlank()) return
        val current = ensureAlertTriageLoaded(uid)
        if (alertId !in current) return
        val next = current - alertId
        _alertTriageMap.value = next
        repository.saveAlertTriageMap(uid, next)
        showMessage("Alert restored to active")
    }

    fun restoreAllTriagedAlerts() {
        val uid = _session.value.member?.uid.orEmpty()
        if (uid.isBlank()) return
        _alertTriageLoadedForUid = uid
        _alertTriageMap.value = emptyMap()
        repository.saveAlertTriageMap(uid, emptyMap())
        showMessage("All snoozed and acknowledged alerts restored")
    }

    val companyInfo: StateFlow<CompanyInfo> = combine(companyInfoList, selectedFinancialYear) { list, fy ->
        val base = list.firstOrNull() ?: CompanyInfo()
        base.copy(financialYear = fy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CompanyInfo())

    // Live Derived Dashboard KPIs (full parity engine — zero fake monthly curve)
    private data class DashboardBundleA(
        val prcs: List<PrcRecord>,
        val items: List<ItemRecord>,
        val qcRecords: List<QcRecord>,
        val dispatches: List<DispatchRecord>,
        val allDispatches: List<DispatchRecord>
    )

    private data class DashboardBundleB(
        val purchaseDocs: List<PurchaseDocRecord>,
        val storeTxns: List<StoreTxnRecord>,
        val outsourceChallans: List<OutsourceChallanRecord>,
        val salesDocs: List<SalesDocRecord>,
        val allSalesDocs: List<SalesDocRecord>
    )

    private data class DashboardBundleC(
        val financeVouchers: List<FinanceVoucherRecord>,
        val shiftAttendance: List<ShiftAttendanceRecord>,
        val machineDowntime: List<MachineDowntimeRecord>,
        val financialYear: String,
        val bomDefinitions: List<BomDefinitionRecord>
    )

    val dashboardKpis: StateFlow<DashboardKpis> = combine(
        combine(prcs, items, qcRecords, dispatches, allDispatches) { p, i, q, d, ad ->
            DashboardBundleA(p, i, q, d, ad)
        },
        combine(purchaseDocs, storeTxns, outsourceChallans, salesDocs, allSalesDocs) { po, st, vc, s, allS ->
            DashboardBundleB(po, st, vc, s, allS)
        },
        combine(financeVouchers, shiftAttendance, machineDowntime, selectedFinancialYear, bomDefinitions) { fv, att, dt, fy, boms ->
            DashboardBundleC(fv, att, dt, fy, boms)
        }
    ) { a, b, c ->
        val snap = DashboardMetrics.compute(
            financialYear = c.financialYear,
            items = a.items,
            prcs = a.prcs,
            purchaseDocs = b.purchaseDocs,
            storeTxns = b.storeTxns,
            qcRecords = a.qcRecords,
            dispatches = a.dispatches,
            allDispatches = a.allDispatches,
            salesDocs = b.salesDocs,
            allSalesDocs = b.allSalesDocs,
            outsourceChallans = b.outsourceChallans,
            financeVouchers = c.financeVouchers,
            shiftAttendance = c.shiftAttendance,
            machineDowntime = c.machineDowntime,
            bomDefinitions = c.bomDefinitions
        )
        DashboardKpis(
            totalOrders = snap.totalPrcs,
            activePrcs = snap.activePrcs,
            onHoldPrcs = snap.onHoldPrcs,
            completedPrcs = snap.completedPrcs,
            orderAvgValue = snap.orderAvgValue,
            conversionRatePct = snap.conversionRatePct,
            delayDispatchCount = snap.delayAndHoldCount,
            delayedOnlyDispatchCount = snap.delayedDispatchCount,
            pendingChallanCount = snap.pendingChallanCount,
            pendingPackingCount = snap.pendingPackingCount,
            todayDispatchCount = snap.todayDispatchCount,
            openSalesOrderCount = snap.openSalesOrderCount,
            openSalesOrderValue = snap.openSalesOrderValue,
            openDemandQty = snap.openDemandQty,
            pendingQuotationCount = snap.pendingQuotationCount,
            pendingEnquiryCount = snap.pendingEnquiryCount,
            openPoCount = snap.openPoCount,
            inventoryValue = snap.inventoryValue,
            mrpShortageCount = snap.mrpShortageCount,
            lowStockCount = snap.lowStockCount,
            demandVsInventoryPct = snap.demandCoveragePct ?: 0.0,
            demandCoveragePct = snap.demandCoveragePct,
            qcDecidedCount = snap.qcDecidedCount,
            qcPassedCount = snap.qcPassedCount,
            qcFailedCount = snap.qcFailedCount,
            qcPendingHoldCount = snap.qcPendingHoldCount,
            qcPassRatePct = snap.qcPassRatePct,
            oeePct = snap.oeePct,
            defectRatePct = snap.defectRatePct,
            totalPendingOutsource = snap.totalPendingOutsource,
            todayShiftPresent = snap.todayShiftPresent,
            todayShiftLogged = snap.todayShiftLogged,
            openBreakdowns = snap.openBreakdowns,
            monthlyOrderValues = snap.monthlyTrend.map { it.monthLabel to it.salesOrderValue },
            monthlyInvoiceValues = snap.monthlyTrend.map { it.monthLabel to it.invoiceValue },
            monthlyTrend = snap.monthlyTrend,
            stageWorkloads = snap.stageWorkloads.map {
                StageWorkload(
                    stageName = it.stageName,
                    pendingQc = it.pendingQc,
                    pendingQty = it.pendingQty,
                    stockQty = it.stockQty,
                    prcCount = it.prcCount
                )
            }
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, DashboardKpis())

    // AI Settings, Dual-Key Resolution, Integrity & Auto-Fix
    val aiSettings: StateFlow<AiSettingsState> = aiRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiSettingsState())

    val effectiveAiCredentials: StateFlow<ResolvedAiCredentials> = combine(
        aiSettings,
        sharedAiConfig,
        adminSharedAiKey
    ) { local, shared, adminKey ->
        aiRepository.resolveEffectiveCredentials(local, shared, adminKey)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        ResolvedAiCredentials("", ErpConstants.AI_MODELS.first(), "Firebase AI Logic (Built-in)", useFirebaseAi = true)
    )

    val aiSettingsStatus: StateFlow<ResolvedAiStatus> = combine(
        aiSettings,
        sharedAiConfig,
        adminSharedAiKey,
        _session
    ) { local, shared, adminKey, sess ->
        AiSettingsEngine.evaluateStatus(local, shared, adminKey, sess.isAdmin)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        AiSettingsEngine.evaluateStatus(AiSettingsState(), null, "", false)
    )

    private val _aiTestResult = MutableStateFlow<AiTestResult?>(null)
    val aiTestResult: StateFlow<AiTestResult?> = _aiTestResult.asStateFlow()

    private val _aiTesting = MutableStateFlow(false)
    val aiTesting: StateFlow<Boolean> = _aiTesting.asStateFlow()

    private val _aiWorkspaceTestResult = MutableStateFlow<AiTestResult?>(null)
    val aiWorkspaceTestResult: StateFlow<AiTestResult?> = _aiWorkspaceTestResult.asStateFlow()

    private val _aiWorkspaceTesting = MutableStateFlow(false)
    val aiWorkspaceTesting: StateFlow<Boolean> = _aiWorkspaceTesting.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _aiGenerating = MutableStateFlow(false)
    val aiGenerating: StateFlow<Boolean> = _aiGenerating.asStateFlow()

    private val _aiStreamingText = MutableStateFlow<String?>(null)
    val aiStreamingText: StateFlow<String?> = _aiStreamingText.asStateFlow()

    // Embedded Top-Bar Gemini Screen Analysis & Report Copilot state
    private val _screenSubSectionHint = MutableStateFlow("")
    val screenSubSectionHint: StateFlow<String> = _screenSubSectionHint.asStateFlow()
    private val _screenFilterHint = MutableStateFlow("")
    private val _screenExtraSummaryHint = MutableStateFlow("")

    private val _screenCopilotMessages = MutableStateFlow<List<ScreenCopilotMessage>>(emptyList())
    val screenCopilotMessages: StateFlow<List<ScreenCopilotMessage>> = _screenCopilotMessages.asStateFlow()

    private val _screenCopilotGenerating = MutableStateFlow(false)
    val screenCopilotGenerating: StateFlow<Boolean> = _screenCopilotGenerating.asStateFlow()

    private val _screenCopilotStreamingText = MutableStateFlow<String?>(null)
    val screenCopilotStreamingText: StateFlow<String?> = _screenCopilotStreamingText.asStateFlow()

    val screenCopilotLanguage: StateFlow<ScreenCopilotLanguage> = aiSettings
        .map { it.aiLanguage }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ScreenCopilotLanguage.AUTO)

    private val _lastAnalyzedScreenKey = MutableStateFlow("")
    val lastAnalyzedScreenKey: StateFlow<String> = _lastAnalyzedScreenKey.asStateFlow()

    private val _showExplainDialog = MutableStateFlow(false)
    val showExplainDialog: StateFlow<Boolean> = _showExplainDialog.asStateFlow()

    private val _replayOnboardingEvent = MutableStateFlow(false)
    val replayOnboardingEvent: StateFlow<Boolean> = _replayOnboardingEvent.asStateFlow()

    private val _showCopilotSheetEvent = MutableStateFlow(false)
    val showCopilotSheetEvent: StateFlow<Boolean> = _showCopilotSheetEvent.asStateFlow()

    private val _pendingCopilotPrompt = MutableStateFlow<String?>(null)
    val pendingCopilotPrompt: StateFlow<String?> = _pendingCopilotPrompt.asStateFlow()

    private val _pendingVoiceReadout = MutableStateFlow<Pair<String, String>?>(null)
    val pendingVoiceReadout: StateFlow<Pair<String, String>?> = _pendingVoiceReadout.asStateFlow()

    private var lastCopilotRequest: Pair<String, Boolean>? = null
    private var lastAssistantPrompt: String? = null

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

    private val _pendingIbrPrefill = MutableStateFlow<IbrPrefillDraft?>(null)
    val pendingIbrPrefill: StateFlow<IbrPrefillDraft?> = _pendingIbrPrefill.asStateFlow()

    private val _pendingStoreIssueDraft = MutableStateFlow<StoreIssuePrefillDraft?>(null)
    val pendingStoreIssueDraft: StateFlow<StoreIssuePrefillDraft?> = _pendingStoreIssueDraft.asStateFlow()

    private val _agentDraftAction = MutableStateFlow<AgentAction?>(null)
    val agentDraftAction: StateFlow<AgentAction?> = _agentDraftAction.asStateFlow()

    private val _showAutoFixDialog = MutableStateFlow(false)
    val showAutoFixDialog: StateFlow<Boolean> = _showAutoFixDialog.asStateFlow()

    private val _isApplyingAutoFix = MutableStateFlow(false)
    val isApplyingAutoFix: StateFlow<Boolean> = _isApplyingAutoFix.asStateFlow()

    private val _lastAutoFixUndo = MutableStateFlow<AutoFixUndoEntry?>(null)
    val lastAutoFixUndo: StateFlow<AutoFixUndoEntry?> = _lastAutoFixUndo.asStateFlow()

    private val selfHealMutex = Mutex()
    private val _selfHealActivity = MutableStateFlow<List<SelfHealActivityEntry>>(emptyList())
    val selfHealActivity: StateFlow<List<SelfHealActivityEntry>> = _selfHealActivity.asStateFlow()

    private val _isSelfHealing = MutableStateFlow(false)
    val isSelfHealing: StateFlow<Boolean> = _isSelfHealing.asStateFlow()

    private val _lastSelfHealSummary = MutableStateFlow<String?>(null)
    val lastSelfHealSummary: StateFlow<String?> = _lastSelfHealSummary.asStateFlow()

    private var lastAutoHealSweepAtMs = 0L

    private val integritySnapshot: StateFlow<WorkspaceIntegritySnapshot> = combine(
        combine(configMasters, items, parties, employees) { cfg, itm, pty, emp ->
            listOf<Any>(cfg, itm, pty, emp)
        },
        combine(allPurchaseDocs, allStoreTxns, allPrcs, allProcessLogs, allSalesDocs) { po, st, prc, pl, sd ->
            listOf<Any>(po, st, prc, pl, sd)
        },
        combine(allOutsourceChallans, allQcRecords, allDispatches, allShiftAttendance, allMachineDowntime) { oc, qc, dp, sa, md ->
            listOf<Any>(oc, qc, dp, sa, md)
        },
        combine(ibrMtcs, ibrLogs, ibrMoves) { mtcs, logs, moves ->
            Triple(mtcs, logs, moves)
        }
    ) { g1, g2, g3, ibr ->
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
            machineDowntime = g3[4] as List<MachineDowntimeRecord>,
            ibrMtcs = ibr.first,
            ibrLogs = ibr.second,
            ibrMoves = ibr.third
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, WorkspaceIntegritySnapshot())

    val diagnosticIssues: StateFlow<List<DiagnosticIssue>> = combine(
        integritySnapshot,
        repository.legacySchemaPatches,
        _session
    ) { snap, legacyPatches, _ ->
        ErpDiagnostics.scanErpHealth(snap) + ErpDiagnostics.buildLegacyDiagnosticIssues(legacyPatches, 50)
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        viewModelScope.launch {
            _session
                .map { s -> (s.member?.uid.orEmpty()) to (s.member?.email.orEmpty()) }
                .distinctUntilChanged()
                .collect { (uid, email) ->
                    aiRepository.setActiveUserScope(uid, email)
                    aiProviderRepository.setActiveUserScope(uid, email)
                    nexusBridge.setActiveUserScope(uid, email)
                }
        }
        refreshSession()
        observeOwnApprovalChanges()
        observeWorkspaceFyRollover()
        observeLiveMirrorWrites()
        observeAutonomousSelfHeal()
        startPresenceEngines()
    }

    private fun startPresenceEngines() {
        viewModelScope.launch {
            while (true) {
                delay(PresenceEngine.STALE_TICKER_INTERVAL_MS)
                _presenceClockMs.value = System.currentTimeMillis()
            }
        }
        viewModelScope.launch {
            combine(
                _session.map { (it.status == AccessStatus.AUTHORIZED) to it.member?.uid }.distinctUntilChanged(),
                _isForegroundPresence
            ) { (authorized, _), fg -> authorized to fg }
                .collectLatest { (authorized, fg) ->
                    if (!authorized || !fg) return@collectLatest
                    while (true) {
                        val s = _session.value
                        val name = s.member?.displayName?.ifBlank { null }
                            ?: s.member?.email?.substringBefore("@")
                            ?: "GVPL Staff"
                        val role = s.member?.role?.ifBlank { "staff" } ?: "staff"
                        repository.upsertPresenceSession(
                            deviceId = presenceDeviceId,
                            sessionId = presenceSessionId,
                            displayName = name,
                            role = role,
                            appVersion = BuildConfig.VERSION_NAME,
                            isOnline = true,
                            updateMemberDoc = false
                        )
                        delay(PresenceEngine.HEARTBEAT_INTERVAL_MS)
                    }
                }
        }
        viewModelScope.launch {
            combine(presenceSessions, _session) { sessionsList, currentSession ->
                sessionsList to currentSession
            }.collect { (sessionsList, currentSession) ->
                val uid = currentSession.member?.uid.orEmpty()
                if (currentSession.status != AccessStatus.AUTHORIZED || uid.isBlank()) {
                    return@collect
                }
                val docId = PresenceEngine.buildPresenceDocId(uid, presenceDeviceId, presenceSessionId)
                val mine = sessionsList.firstOrNull { rec ->
                    rec.id.ifBlank { PresenceEngine.buildPresenceDocId(rec.uid, rec.deviceId, rec.sessionId) } == docId
                }
                if (mine != null && PresenceEngine.isPresenceSessionRevoked(mine) && !_sessionRevokedEvent.value) {
                    _sessionRevokedEvent.value = true
                    showMessage("This device session was revoked by a Workspace Administrator.")
                }
            }
        }
    }

    fun revokeRemoteSession(sessionDocId: String, targetLabel: String = "") {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Administrators can revoke device sessions.")
            return
        }
        val cleanId = sessionDocId.trim()
        if (cleanId.isBlank()) return
        viewModelScope.launch {
            repository.revokePresenceSession(cleanId).fold(
                onSuccess = {
                    val label = targetLabel.ifBlank { cleanId }
                    repository.recordAuditLog(
                        "Security Sessions",
                        "ADMIN_OVERRIDE",
                        cleanId,
                        "Revoked remote device session ($label)"
                    )
                    showMessage("Session revoked: $label")
                },
                onFailure = { err ->
                    showMessage("Failed to revoke session: ${err.localizedMessage ?: "Unknown error"}")
                }
            )
        }
    }

    private fun observeAutonomousSelfHeal() {
        viewModelScope.launch {
            combine(
                _session,
                lastServerSyncAt,
                diagnosticIssues,
                syncErrorDetails,
                isDeviceOffline
            ) { currentSession, lastSync, issues, errs, offline ->
                listOf<Any?>(currentSession, lastSync, issues, errs, offline)
            }.collectLatest { tuple ->
                val currentSession = tuple[0] as WorkspaceSession
                val lastSync = tuple[1] as? String
                @Suppress("UNCHECKED_CAST")
                val issues = tuple[2] as List<DiagnosticIssue>
                @Suppress("UNCHECKED_CAST")
                val errs = tuple[3] as Map<String, String>
                val offline = tuple[4] as Boolean

                if (currentSession.status != AccessStatus.AUTHORIZED || lastSync.isNullOrBlank()) {
                    return@collectLatest
                }
                delay(6000L)
                val safeCount = ErpDiagnostics.selectSafeAutoHealIssues(issues, currentSession).size
                val now = System.currentTimeMillis()
                if (
                    ErpDiagnostics.canRunAutonomousHealSweep(
                        nowMs = now,
                        lastSweepAtMs = lastAutoHealSweepAtMs,
                        cooldownMs = 120_000L,
                        inFlight = _isSelfHealing.value,
                        isDeviceOffline = offline,
                        canWrite = AiActionExecutor.canUserWrite(currentSession),
                        safeIssueCount = safeCount,
                        erroredCollectionsCount = errs.size
                    )
                ) {
                    lastAutoHealSweepAtMs = System.currentTimeMillis()
                    runAiSelfHeal(
                        trigger = SelfHealTrigger.AUTO_SWEEP,
                        silent = true,
                        retryFailedListeners = errs.isNotEmpty()
                    )
                }
            }
        }
    }

    private fun observeLiveMirrorWrites() {
        viewModelScope.launch {
            repository.savedDocumentEvents.collect { (colName, docId, payload) ->
                val cfg = universalStorageConfig.value
                val mirrorTarget = cfg.liveMirrorTarget
                val usePrivate = mirrorTarget == "PRIVATE_SERVER" ||
                    cfg.privateDatabaseProfile.syncMode == StorageSyncMode.LIVE_MIRROR
                val useOther = mirrorTarget == "OTHER_CLOUD" ||
                    cfg.otherCloudDatabaseProfile.syncMode == StorageSyncMode.LIVE_MIRROR
                if (!usePrivate && !useOther) return@collect
                val isOther = !usePrivate && useOther
                val profile = if (isOther) cfg.otherCloudDatabaseProfile else cfg.privateDatabaseProfile
                if (profile.hostUrl.isBlank()) return@collect
                val secs = universalStorageSecrets.value
                val secrets = if (isOther) secs.otherCloudDatabaseSecrets else secs.privateDatabaseSecrets
                viewModelScope.launch {
                    val cur = _liveMirrorStatus.value
                    _liveMirrorStatus.value = cur.copy(pendingCount = cur.pendingCount + 1)
                    val envelopeJson = StorageAdapters.buildMirrorDocumentEnvelopeJson(colName, docId, payload)
                    val res = StorageAdapters.mirrorRawJsonToRemote(
                        collectionName = colName,
                        docId = docId,
                        rawJson = envelopeJson,
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = cfg.allowLanHttp,
                        lanAllowlist = cfg.lanAllowlistHosts,
                        isOtherCloud = isOther
                    )
                    val ts = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
                    val after = _liveMirrorStatus.value
                    val ctx = storageAppContext
                    if (res.isSuccess) {
                        val wasFailing = ctx != null && StorageOfflineQueue.isMirrorInFailureState(ctx)
                        if (ctx != null && wasFailing) {
                            StorageOfflineQueue.setMirrorInFailureState(ctx, false)
                            recordStorageActivity(
                                actionTag = "MIRROR_RECOVERED",
                                targetLabel = profile.label,
                                summary = "Live Mirror recovered on $colName/$docId -> ${profile.label}",
                                tone = StorageActivityTone.SUCCESS
                            )
                        }
                        _liveMirrorStatus.value = LiveMirrorStatus(
                            pendingCount = (after.pendingCount - 1).coerceAtLeast(0),
                            lastMirrorAt = ts,
                            lastMirrorOk = true,
                            lastMessage = "Mirrored $colName/$docId -> ${profile.label}"
                        )
                    } else {
                        val errMsg = res.exceptionOrNull()?.localizedMessage ?: "Server unreachable"
                        var queuedCount = _offlineStorageQueue.value.size
                        if (ctx != null) {
                            val item = OfflineStorageQueueItem(
                                id = "q_doc_${System.currentTimeMillis()}_${(100..999).random()}",
                                kind = OfflineQueueKind.MIRROR_DOC,
                                profileId = profile.id,
                                isOtherCloud = isOther,
                                collectionName = colName,
                                docId = docId,
                                payloadJson = envelopeJson,
                                relativeTreePath = "${com.example.data.ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath}/live_docs/${StoragePathBuilder.sanitizeSegment(colName)}/${StoragePathBuilder.sanitizeSegment(docId)}.json",
                                fileName = "${StoragePathBuilder.sanitizeSegment(docId)}.json",
                                mimeType = "application/json",
                                sizeBytes = envelopeJson.toByteArray(Charsets.UTF_8).size.toLong(),
                                sha256Hex = UniversalStorageEngine.sha256Hex(envelopeJson.toByteArray(Charsets.UTF_8)),
                                createdAtIso = StorageOfflineQueue.nowTimestamp(),
                                retryCount = 1,
                                lastError = errMsg.take(220)
                            )
                            val updatedQueue = StorageOfflineQueue.enqueueItem(ctx, item)
                            _offlineStorageQueue.value = updatedQueue
                            queuedCount = updatedQueue.size
                            if (!StorageOfflineQueue.isMirrorInFailureState(ctx)) {
                                StorageOfflineQueue.setMirrorInFailureState(ctx, true)
                                recordStorageActivity(
                                    actionTag = "MIRROR_FAIL",
                                    targetLabel = profile.label,
                                    summary = "Live Mirror unreachable ($errMsg). Cached in encrypted offline queue ($queuedCount pending).",
                                    tone = StorageActivityTone.DANGER
                                )
                            }
                        }
                        _liveMirrorStatus.value = LiveMirrorStatus(
                            pendingCount = (after.pendingCount - 1).coerceAtLeast(0),
                            lastMirrorAt = ts,
                            lastMirrorOk = false,
                            lastMessage = "Queued offline ($queuedCount pending): ${errMsg.take(90)}"
                        )
                    }
                }
            }
        }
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

    private var lastPresenceOnlineWriteMs: Long = 0L

    fun setOnlinePresence(isOnline: Boolean) {
        val wasForeground = _isForegroundPresence.value
        _isForegroundPresence.value = isOnline
        val s = _session.value
        if (s.status != AccessStatus.AUTHORIZED) return
        val name = s.member?.displayName?.ifBlank { null }
            ?: s.member?.email?.substringBefore("@")
            ?: "GVPL Staff"
        val role = s.member?.role?.ifBlank { "staff" } ?: "staff"
        if (!isOnline) {
            repository.launchOfflinePresenceCleanup(
                deviceId = presenceDeviceId,
                sessionId = presenceSessionId,
                displayName = name,
                role = role,
                appVersion = BuildConfig.VERSION_NAME
            )
            return
        }
        val nowMs = System.currentTimeMillis()
        if (wasForeground && nowMs - lastPresenceOnlineWriteMs < 15_000L) return
        lastPresenceOnlineWriteMs = nowMs
        viewModelScope.launch {
            repository.upsertPresenceSession(
                deviceId = presenceDeviceId,
                sessionId = presenceSessionId,
                displayName = name,
                role = role,
                appVersion = BuildConfig.VERSION_NAME,
                isOnline = true,
                updateMemberDoc = false
            )
        }
    }

    suspend fun flushOfflinePresenceForSignOut() {
        _isForegroundPresence.value = false
        val s = _session.value
        val name = s.member?.displayName?.ifBlank { null }
            ?: s.member?.email?.substringBefore("@")
            ?: "GVPL Staff"
        val role = s.member?.role?.ifBlank { "staff" } ?: "staff"
        repository.upsertPresenceSession(
            deviceId = presenceDeviceId,
            sessionId = presenceSessionId,
            displayName = name,
            role = role,
            appVersion = BuildConfig.VERSION_NAME,
            isOnline = false
        )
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
                if (!subSection.isNullOrBlank()) {
                    _pendingSubSection.value = subSection
                }
                _activeDestination.value = ErpDestination.PACKING_DISPATCH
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

    fun consumePendingIbrPrefill(): IbrPrefillDraft? {
        val draft = _pendingIbrPrefill.value
        _pendingIbrPrefill.value = null
        return draft
    }

    fun navigateToIbr(draft: IbrPrefillDraft) {
        _pendingIbrPrefill.value = draft
        _pendingSubSection.value = "IBR"
        _activeDestination.value = ErpDestination.QUALITY_NDT
    }

    fun navigateToStoreIssue(prc: PrcRecord?, itemName: String, qty: Double) {
        _pendingStoreIssueDraft.value = StoreIssuePrefillDraft(prc = prc, itemName = itemName, qty = qty)
        _pendingSubSection.value = "RM_SF_ISSUE"
        _activeDestination.value = ErpDestination.STORE
    }

    fun consumePendingStoreIssueDraft(): StoreIssuePrefillDraft? {
        val draft = _pendingStoreIssueDraft.value
        _pendingStoreIssueDraft.value = null
        return draft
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

    fun currentNpdRbac(): NpdRbacCapabilities {
        val s = _session.value
        return NpdValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canApproveNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'A'),
            canModifyNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'M'),
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canWriteProduction = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Production", 'W'),
            canWritePurchase = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Purchase", 'W')
        )
    }

    fun requestSalesQuotationFromEnquiry(enquiry: SalesDocRecord): Boolean {
        val check = NpdValidation.validateQuotationHandoff(
            enquiry = enquiry,
            salesDocs = salesDocs.value,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "Cannot raise Quotation from this enquiry.")
            return false
        }
        _pendingSalesPrefill.value = enquiry
        _activeDestination.value = ErpDestination.SALES
        return true
    }

    fun consumeSalesPrefill(): SalesDocRecord? {
        val v = _pendingSalesPrefill.value
        _pendingSalesPrefill.value = null
        return v
    }

    fun requestSalesQuotationFromDraft(draft: SalesDocRecord) {
        _pendingSalesPrefill.value = draft
        _activeDestination.value = ErpDestination.SALES
        showMessage("Draft quotation opened in Sales Quotations.")
    }

    fun requestSamplePrcFromEnquiry(
        enquiry: SalesDocRecord,
        itemName: String,
        qty: Double,
        itemId: String = ""
    ): Boolean {
        val check = NpdValidation.validateSamplePrcHandoff(
            enquiry = enquiry,
            itemName = itemName,
            qty = qty,
            prcs = allPrcs.value,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "Cannot raise Sample PRC from this enquiry.")
            return false
        }
        val matched = (itemId.takeIf { it.isNotBlank() }?.let { id -> items.value.firstOrNull { it.id == id } })
            ?: items.value.firstOrNull { it.itemName.equals(itemName.trim(), true) }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val safePrcNo = ProductionCatalog.nextPrcNumber(allPrcs.value, fy)
        _pendingPrcPrefill.value = PrcRecord(
            prcNo = safePrcNo,
            prcDate = todayStr(),
            targetDate = enquiry.deliveryDate.ifBlank { todayStr() },
            customerName = enquiry.customerName.ifBlank { "SELF" },
            soNo = enquiry.docNo,
            soDate = enquiry.docDate,
            custPoNo = enquiry.refNo,
            productName = matched?.itemName ?: itemName.trim(),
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
        return true
    }

    fun requestPurchaseIndentFromEnquiry(
        enquiry: SalesDocRecord,
        itemName: String,
        qty: Double,
        uom: String = "NOS",
        itemId: String = ""
    ): Boolean {
        val check = NpdValidation.validateIndentHandoff(
            enquiry = enquiry,
            itemName = itemName,
            qty = qty,
            purchaseDocs = purchaseDocs.value,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "Cannot raise Purchase Indent from this enquiry.")
            return false
        }
        val matched = (itemId.takeIf { it.isNotBlank() }?.let { id -> items.value.firstOrNull { it.id == id } })
            ?: items.value.firstOrNull { it.itemName.equals(itemName.trim(), true) }
        requestPurchaseIndent(
            IndentPrefillDraft(
                itemName = matched?.itemName ?: itemName.trim(),
                itemType = "Raw Material",
                uom = matched?.uom?.ifBlank { uom } ?: uom.ifBlank { "NOS" },
                qty = if (qty > 0.0) qty else 1.0,
                remark = "NPD Sample material indent for ${enquiry.docNo} (${enquiry.customerName})",
                sourceLabel = "NPD ${enquiry.docNo}"
            )
        )
        return true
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

    fun canCurrentUserApprove(module: String): Boolean {
        val s = _session.value
        return GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, module, 'A')
    }

    fun canCurrentUserWriteAttendance(): Boolean {
        val s = _session.value
        return s.isAdmin || canCurrentUserWrite("Production") || canCurrentUserWrite("User Master")
    }

    fun canCurrentUserModifyAttendance(): Boolean {
        val s = _session.value
        return s.isAdmin || canCurrentUserModify("Production") || canCurrentUserModify("User Master")
    }

    fun canCurrentUserDeleteAttendance(): Boolean = _session.value.isAdmin

    fun canCurrentUserWriteDowntime(): Boolean {
        val s = _session.value
        return s.isAdmin || canCurrentUserWrite("Maintenance") || canCurrentUserWrite("Production")
    }

    fun canCurrentUserModifyDowntime(): Boolean {
        val s = _session.value
        return s.isAdmin || canCurrentUserModify("Maintenance") || canCurrentUserModify("Production")
    }

    fun canCurrentUserDeleteDowntime(): Boolean {
        val s = _session.value
        return s.isAdmin || canCurrentUserDelete("Maintenance")
    }

    fun canCurrentUserWriteHrPayroll(): Boolean {
        val s = _session.value
        return s.isAdmin ||
            canCurrentUserWrite("User Master") ||
            canCurrentUserWrite("Account Master") ||
            canCurrentUserWrite("Configuration") ||
            GvplUserCatalog.hasPermission(s.member, s.isAdmin, "gen:hr:payroll", 'W')
    }

    fun canCurrentUserModifyHrPayroll(): Boolean {
        val s = _session.value
        return s.isAdmin ||
            canCurrentUserModify("User Master") ||
            canCurrentUserModify("Account Master") ||
            canCurrentUserModify("Configuration") ||
            GvplUserCatalog.hasPermission(s.member, s.isAdmin, "gen:hr:payroll", 'M')
    }

    fun canCurrentUserDeleteHrPayroll(): Boolean = _session.value.isAdmin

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

    fun clearWorkspaceForGoLive(includeMasters: Boolean, onDone: ((Int) -> Unit)? = null) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can run Company Go-Live cleanup.")
            return
        }
        viewModelScope.launch {
            _isSeeding.value = true
            val res = repository.clearWorkspaceForGoLive(includeMasters)
            _isSeeding.value = false
            res.fold(
                onSuccess = { count ->
                    showMessage(
                        if (includeMasters) {
                            "Go-Live Full Reset complete: cleared $count records. Company Info, staff logins & immutable Audit Trail kept safe."
                        } else {
                            "Go-Live Ready! Cleared $count test/completed entries and reset Item stock to 0. Masters, Company Info & Audit Trail kept safe."
                        }
                    )
                    onDone?.invoke(count)
                },
                onFailure = { showMessage("Go-Live cleanup failed: ${it.localizedMessage}") }
            )
        }
    }

    fun requestFinancialYearChange(targetFy: String) {
        val cleanFy = targetFy.trim()
        val currentFy = _selectedFinancialYear.value
        if (cleanFy.isBlank() || cleanFy == currentFy) return
        val calFy = FinancialYearHelper.computeIndianFy()
        val extraNote = if (cleanFy != calFy) {
            "\n\nNote: FY $cleanFy is not the current Financial Year (FY $calFy)."
        } else {
            ""
        }
        requestConfirm(
            title = "Change Financial Year?",
            message = "Do you want to change Financial Year from FY $currentFy to FY $cleanFy?\nTransactions will filter to FY $cleanFy while Masters and Stock remain persistent.$extraNote",
            confirmLabel = "Yes, Change FY",
            cancelLabel = "No, Stay",
            tone = if (cleanFy != calFy) ConfirmTone.WARNING else ConfirmTone.PRIMARY,
            onConfirm = { updateFinancialYear(cleanFy) }
        )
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

    fun saveValveSerialCounterConfig(
        prefix: String,
        padLength: Int,
        lastSeq: Long,
        overrideAuditReason: String
    ) {
        val sess = _session.value
        if (!sess.isAdmin && !canCurrentUserWrite("Configuration") && !canCurrentUserModify("Configuration")) {
            showMessage("Access Denied: Only Admins or Configuration managers can modify Valve Serial numbering.")
            return
        }
        val cleanPrefix = ValveSerialCounterEngine.sanitizePrefix(prefix)
        val cleanPad = ValveSerialCounterEngine.clampPadLength(padLength)
        val cleanSeq = lastSeq.coerceAtLeast(0L)
        val cleanReason = overrideAuditReason.trim().take(300)
        val actorLabel = sess.member?.displayName?.ifBlank { sess.member?.email.orEmpty() }.orEmpty().ifBlank { "Admin" }
        val activeMembers = members.value.filter { it.active }.map { it.uid }
            .ifEmpty { listOfNotNull(sess.member?.uid).filter { it.isNotBlank() } }
        viewModelScope.launch {
            val res = repository.saveValveSerialCounterConfig(
                prefix = cleanPrefix,
                padLength = cleanPad,
                lastSeq = cleanSeq,
                overrideAuditReason = cleanReason,
                actorName = actorLabel,
                members = activeMembers
            )
            res.onSuccess {
                repository.recordAuditLog(
                    module = "Configuration",
                    action = "UPDATE",
                    docRef = "VALVE_SERIAL",
                    summary = "Set $cleanPrefix pad=$cleanPad lastSeq=$cleanSeq${if (cleanReason.isNotBlank()) " ($cleanReason)" else ""}"
                )
                showMessage("Valve serial counter updated ($cleanPrefix, last #$cleanSeq).")
            }.onFailure { err ->
                showMessage(repository.formatCloudError(err, "save Valve Serial counter"))
            }
        }
    }

    suspend fun reserveValveSerialSequenceSuspended(count: Int): Result<List<String>> {
        val sess = _session.value
        val actorLabel = sess.member?.displayName?.ifBlank { sess.member?.email.orEmpty() }.orEmpty().ifBlank { "Staff" }
        val activeMembers = members.value.filter { it.active }.map { it.uid }
            .ifEmpty { listOfNotNull(sess.member?.uid).filter { it.isNotBlank() } }
        return repository.reserveValveSerialSequence(
            count = count,
            actorName = actorLabel,
            members = activeMembers
        )
    }

    fun saveCompanyInfo(info: CompanyInfo) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can modify Company Info.")
            return
        }
        val validation = ConfigurationValidation.validateCompanyInfo(info)
        if (!validation.isValid) {
            showMessage(validation.hardErrors.first())
            return
        }
        val clean = info.copy(
            companyName = info.companyName.trim(),
            slogan = info.slogan.trim(),
            contactPerson = info.contactPerson.trim(),
            email = info.email.trim(),
            phone = info.phone.trim(),
            city = info.city.trim(),
            pincode = info.pincode.trim(),
            address = info.address.trim(),
            deliveryCity = info.deliveryCity.trim(),
            deliveryPincode = info.deliveryPincode.trim(),
            deliveryAddress = info.deliveryAddress.trim(),
            gstin = info.gstin.trim().uppercase(),
            panNo = info.panNo.trim().uppercase(),
            ifscCode = info.ifscCode.trim().uppercase(),
            swiftCode = info.swiftCode.trim().uppercase(),
            exportLutNo = info.exportLutNo.trim().uppercase(),
            financialYear = info.financialYear.trim()
        )
        viewModelScope.launch {
            val updateFields = mapOf(
                "companyName" to clean.companyName,
                "slogan" to clean.slogan,
                "contactPerson" to clean.contactPerson,
                "email" to clean.email,
                "phone" to clean.phone,
                "country" to clean.country,
                "state" to clean.state,
                "city" to clean.city,
                "pincode" to clean.pincode,
                "address" to clean.address,
                "deliveryCountry" to clean.deliveryCountry,
                "deliveryState" to clean.deliveryState,
                "deliveryCity" to clean.deliveryCity,
                "deliveryPincode" to clean.deliveryPincode,
                "deliveryAddress" to clean.deliveryAddress,
                "udyamRegNo" to clean.udyamRegNo,
                "cinNo" to clean.cinNo,
                "msmeRegNo" to clean.msmeRegNo,
                "iecNo" to clean.iecNo,
                "gstin" to clean.gstin,
                "panNo" to clean.panNo,
                "bankName" to clean.bankName,
                "bankBranch" to clean.bankBranch,
                "accountName" to clean.accountName,
                "accountNo" to clean.accountNo,
                "ifscCode" to clean.ifscCode,
                "swiftCode" to clean.swiftCode,
                "financialYear" to clean.financialYear,
                "authorizedSignatoryName" to clean.authorizedSignatoryName.trim().take(120),
                "authorizedSignatoryTitle" to clean.authorizedSignatoryTitle.trim().take(120),
                "signatureImageDataUrl" to clean.signatureImageDataUrl,
                "stampImageDataUrl" to clean.stampImageDataUrl,
                "useBuiltInDigitalSeal" to clean.useBuiltInDigitalSeal,
                "exportLutNo" to clean.exportLutNo.take(80),
                "defaultPortOfLoading" to clean.defaultPortOfLoading.trim().take(100),
                "driveRelayUrl" to clean.driveRelayUrl.trim().take(500),
                "driveRelaySecret" to clean.driveRelaySecret.trim().take(160),
                "driveRelayOwnerEmail" to clean.driveRelayOwnerEmail.trim().take(160)
            )
            repository.saveDocument("company_info", "main", { u, m -> clean.toCreateMap(u, m) }, updateFields)
                .fold(
                    onSuccess = {
                        val warnSuffix = if (validation.softWarnings.isNotEmpty()) {
                            " (${validation.softWarnings.size} optional field note${if (validation.softWarnings.size == 1) "" else "s"})"
                        } else ""
                        showMessage("Company configuration saved to Firestore.$warnSuffix")
                        repository.recordAuditLog("Configuration", "UPDATE", "Company Info", "Updated company & delivery profile")
                    },
                    onFailure = { showMessage("Save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun saveConfigMaster(record: ConfigMasterRecord) {
        val act = if (record.id.isBlank()) 'W' else 'M'
        val isHrMaster = UserValidation.isHrMasterType(record.masterType)
        if (isHrMaster && !_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can edit User Categories, Departments, Designations, or Shifts.")
            return
        }
        val isNpdReason = record.masterType == "NON_FEASIBILITY_REASON"
        val isProdMaster = record.masterType in listOf("PROCESS_STAGE", "REJECTION_REASON", "IDLE_REASON", "REWORK_REASON")
        val allowed = if (isHrMaster) {
            _session.value.isAdmin
        } else {
            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Configuration", act) ||
                (act != 'D' && GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Item Master", act)) ||
                (record.masterType in listOf("MAINTENANCE_ACTIVITY", "IDLE_REASON", "MACHINE") &&
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Maintenance", act)) ||
                (isProdMaster &&
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", act)) ||
                (isNpdReason && GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "NPD", act))
        }
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to save master records.")
            return
        }
        if (record.masterType == "PROCESS_STAGE") {
            ProductionValidation.validateProcessMaster(
                name = record.name,
                code = record.code,
                existingMasters = configMasters.value,
                editingId = record.id
            )?.let { err ->
                showMessage(err)
                return
            }
        } else if (record.masterType in listOf("REJECTION_REASON", "IDLE_REASON", "REWORK_REASON")) {
            ProductionValidation.validateReasonMaster(
                masterType = record.masterType,
                code = record.code,
                name = record.name,
                existingMasters = configMasters.value,
                editingId = record.id
            )?.let { err ->
                showMessage(err)
                return
            }
        } else if (record.masterType == "MAINTENANCE_ACTIVITY") {
            val freqs = com.example.data.GvplMaintenanceCatalog.parseFrequencies(record)
            val actCheck = com.example.data.MaintenanceValidation.validatePreventiveActivity(
                name = record.name,
                frequencies = freqs,
                existingActivities = configMasters.value,
                editingId = record.id
            )
            if (!actCheck.valid) {
                showMessage(actCheck.errors.first())
                return
            }
        }
        val (clean, defaultIdsToClear) = if (isHrMaster) {
            val hrCheck = UserValidation.validateHrConfigMaster(record, configMasters.value)
            if (!hrCheck.isValid) {
                showMessage(hrCheck.hardErrors.first())
                return
            }
            hrCheck.normalized to emptyList()
        } else {
            val cfgCheck = ConfigurationValidation.validateAndNormalizeConfigMaster(record, configMasters.value)
            if (!cfgCheck.isValid) {
                showMessage(cfgCheck.hardErrors.first())
                return
            }
            cfgCheck.normalized to cfgCheck.defaultIdsToClear
        }
        viewModelScope.launch {
            val updates = mapOf(
                "masterType" to clean.masterType,
                "code" to clean.code,
                "name" to clean.name,
                "subtitle" to clean.subtitle,
                "category" to clean.category,
                "status" to clean.status,
                "numericA" to clean.numericA,
                "numericB" to clean.numericB,
                "numericC" to clean.numericC,
                "flagA" to clean.flagA,
                "flagB" to clean.flagB,
                "colorCode" to clean.colorCode,
                "refCode" to clean.refCode,
                "details" to clean.details,
                "entryType" to clean.entryType,
                "calcType" to clean.calcType,
                "calcOn" to clean.calcOn,
                "amountEffect" to clean.amountEffect,
                "position" to clean.position,
                "ledgerName" to clean.ledgerName,
                "parentGroup" to clean.parentGroup,
                "nature" to clean.nature,
                "effectIn" to clean.effectIn,
                "taxNames" to clean.taxNames,
                "expenseNames" to clean.expenseNames,
                "symbol" to clean.symbol
            )
            repository.saveDocument("config_masters", clean.id.ifBlank { null }, { u, m -> clean.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        // Single-default exclusivity for TERMS (per category) and TAX_CLASS (per entryType)
                        if (defaultIdsToClear.isNotEmpty()) {
                            val clearPatches = defaultIdsToClear.map { oldId ->
                                DiagnosticPatch(
                                    collectionName = "config_masters",
                                    docId = oldId,
                                    docRef = oldId,
                                    fields = mapOf("flagA" to false),
                                    previousFields = mapOf("flagA" to true)
                                )
                            }
                            repository.applyDiagnosticPatchesBatch(clearPatches)
                        }
                        val label = clean.name.ifBlank { clean.code }
                        val shouldSyncGauge = clean.masterType == "GAUGE" &&
                            clean.name.isNotBlank() &&
                            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'W')
                        if (shouldSyncGauge) {
                            val gaugeCode = clean.code.trim().ifBlank {
                                "GAU-${clean.name.trim().take(8).uppercase().replace(" ", "")}"
                            }
                            val exists = allQcRecords.value.any { q ->
                                com.example.data.GvplQualityCatalog.effectiveModule(q) == "GAUGE_STOCK" &&
                                    (q.productName.equals(clean.name.trim(), true) ||
                                        (gaugeCode.isNotBlank() && q.refDocNo.equals(gaugeCode, true)))
                            }
                            if (!exists) {
                                val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                                val reportNo = FinancialYearHelper.nextFyScopedDocNo("GAU", fy, allQcRecords.value.map { it.reportNo }, 3)
                                val det = com.example.data.QualityDetails(
                                    gaugeCode = gaugeCode,
                                    category = clean.category.ifBlank { "Gauges & Instruments" },
                                    location = "QC Lab",
                                    uom = clean.symbol.ifBlank { "NOS" },
                                    price = clean.numericB
                                )
                                val gaugeStock = QcRecord(
                                    reportNo = reportNo,
                                    inspectionDate = todayStr(),
                                    productName = clean.name.trim(),
                                    testCategory = "GAUGE_STOCK",
                                    testMethod = clean.category.ifBlank { "Gauges & Instruments" },
                                    standardSpec = "ISO / NABL Gauge Master",
                                    inspectedQty = 1.0,
                                    acceptedQty = 1.0,
                                    rejectedQty = 0.0,
                                    inspectorName = _session.value.member?.displayName?.ifBlank { "QC Engineer" } ?: "QC Engineer",
                                    result = "PASS",
                                    remarks = clean.details.trim(),
                                    qcModule = "GAUGE_STOCK",
                                    subStatus = "IN_STOCK",
                                    refDocNo = gaugeCode,
                                    detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(det)
                                )
                                repository.saveDocument("qc_records", null, { u, m -> gaugeStock.toCreateMap(u, m) })
                                    .onSuccess { gId ->
                                        val nextQc = upsertOptimistic(allQcRecords.value, gId, gaugeStock.copy(id = gId)) { it.id }
                                        syncItemOperationalCounters(qcRecordsOverride = nextQc)
                                    }
                                showMessage("Saved $label & auto-added to Quality -> Gauges Stock ($reportNo)")
                            } else {
                                showMessage("Saved $label")
                            }
                        } else {
                            val defaultNote = if (defaultIdsToClear.isNotEmpty()) " (replaced previous default)" else ""
                            showMessage("Saved $label$defaultNote")
                        }
                        repository.recordAuditLog("Configuration", if (clean.id.isBlank()) "CREATE" else "UPDATE", clean.masterType, "Saved $label")
                    },
                    onFailure = { showMessage("Save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun seedConfigurationDefaults() {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can load GVPL Configuration defaults.")
            return
        }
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
        val canEditCurrency = _session.value.isAdmin ||
            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Configuration", 'W') ||
            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Configuration", 'M')
        if (!canEditCurrency) {
            showMessage("Access Denied: Write/Modify permission in Configuration is required to update Currency rates.")
            return
        }
        if (updates.isEmpty()) {
            showMessage("No currency rate changes to save.")
            return
        }
        val err = ConfigurationValidation.validateCurrencyBatch(updates)
        if (err != null) {
            showMessage(err)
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

    fun saveEmployee(emp: EmployeeRecord, syncLinkedMember: Boolean = true) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can add or modify Employees.")
            return
        }
        val check = UserValidation.validateAndNormalizeEmployee(emp, employees.value, members.value)
        if (!check.isValid) {
            showMessage(check.hardErrors.first())
            return
        }
        val validatedEmp = check.normalized
        viewModelScope.launch {
            val linkedMember = UserValidation.findLinkedMember(validatedEmp, members.value)
            val resolvedUid = validatedEmp.linkedUid.ifBlank { linkedMember?.uid.orEmpty() }
            val resolvedPerms = if (validatedEmp.role.equals("admin", ignoreCase = true) && validatedEmp.active) {
                GvplUserCatalog.buildRolePreset("admin")
            } else {
                validatedEmp.permissions
            }
            val finalEmp = validatedEmp.copy(linkedUid = resolvedUid, permissions = resolvedPerms)
            val updates = mapOf(
                "empCode" to finalEmp.empCode,
                "name" to finalEmp.name,
                "category" to finalEmp.category,
                "department" to finalEmp.department,
                "designation" to finalEmp.designation,
                "shift" to finalEmp.shift,
                "phone" to finalEmp.phone,
                "emergencyContact" to finalEmp.emergencyContact,
                "email" to finalEmp.email,
                "joiningDate" to finalEmp.joiningDate,
                "gender" to finalEmp.gender,
                "address" to finalEmp.address,
                "active" to finalEmp.active,
                "linkedUid" to resolvedUid,
                "role" to finalEmp.role,
                "permissions" to resolvedPerms
            )
            repository.saveDocument("employees", finalEmp.id.ifBlank { null }, { u, m -> finalEmp.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        // Sync role & active state to linked Google Sign-In member (never demote Primary Owner)
                        if (syncLinkedMember && linkedMember != null && !isProtectedOwnerMember(linkedMember)) {
                            val syncedRole = finalEmp.role.ifBlank { linkedMember.role.ifBlank { "staff" } }
                            val syncedPerms = when {
                                syncedRole.equals("admin", ignoreCase = true) && finalEmp.active ->
                                    GvplUserCatalog.buildRolePreset("admin")
                                finalEmp.permissions.isNotEmpty() -> finalEmp.permissions
                                else -> linkedMember.permissions
                            }
                            repository.approveOrUpdateMember(
                                targetUid = linkedMember.uid.ifBlank { linkedMember.id },
                                role = syncedRole,
                                active = finalEmp.active,
                                permissions = syncedPerms,
                                empCode = finalEmp.empCode.ifBlank { linkedMember.empCode },
                                department = finalEmp.department.ifBlank { linkedMember.department },
                                designation = finalEmp.designation.ifBlank { linkedMember.designation }
                            )
                        }
                        showMessage("Saved employee ${finalEmp.empCode} — ${finalEmp.name}")
                        repository.recordAuditLog("User Master", if (finalEmp.id.isBlank()) "CREATE" else "UPDATE", finalEmp.empCode, "Saved employee ${finalEmp.name}")
                    },
                    onFailure = { showMessage("Employee save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun toggleEmployeeActive(emp: EmployeeRecord, syncLinkedMember: Boolean = true) {
        if (emp.id.isBlank()) return
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can activate or deactivate Employees.")
            return
        }
        val linkedOwner = UserValidation.findLinkedMember(emp, members.value)?.let { isProtectedOwnerMember(it) } == true
        if (linkedOwner && emp.active) {
            showMessage("Primary Workspace Owner employee profile cannot be deactivated.")
            return
        }
        saveEmployee(emp.copy(active = !emp.active), syncLinkedMember = syncLinkedMember)
    }

    fun seedUserMasterDefaults() {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can load HR Master defaults.")
            return
        }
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
        permissions: Map<String, String>,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can modify user permissions.")
            onResult?.invoke(false)
            return
        }
        if (member != null && isProtectedOwnerMember(member)) {
            val currentIsBootstrap = _session.value.member?.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
            if (!currentIsBootstrap) {
                showMessage("Primary Workspace Owner permissions are protected.")
                onResult?.invoke(false)
                return
            }
        }
        viewModelScope.launch {
            val allMembers = members.value
            val resolvedMember = member ?: emp?.let { UserValidation.findLinkedMember(it, allMembers) }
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
                    onResult?.invoke(true)
                },
                onFailure = {
                    showMessage("Permission save failed: ${it.localizedMessage}")
                    onResult?.invoke(false)
                }
            )
        }
    }

    fun copyPermissions(
        fromPermissions: Map<String, String>,
        toEmp: EmployeeRecord?,
        toMember: WorkspaceMember?,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        saveGranularPermissions(toEmp, toMember, fromPermissions, onResult)
    }

    fun canAccess(permKey: String, action: Char = 'R'): Boolean {
        val s = _session.value
        return GvplUserCatalog.hasPermission(s.member, s.isAdmin, permKey, action)
    }

    fun isProtectedOwnerMember(member: WorkspaceMember): Boolean {
        val ownerUid = _session.value.workspace?.ownerUid.orEmpty()
        return member.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true) ||
            (ownerUid.isNotBlank() && (member.uid == ownerUid || member.id == ownerUid))
    }

    fun updateMemberAccess(
        member: WorkspaceMember,
        role: String,
        active: Boolean,
        permissions: Map<String, String>,
        syncLinkedEmployee: Boolean = true
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can update member roles.")
            return
        }
        val currentIsBootstrap = _session.value.member?.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
        if (isProtectedOwnerMember(member) && !currentIsBootstrap) {
            showMessage("Primary Workspace Owner is protected and cannot be modified.")
            return
        }
        val normalizedRole = role.trim().lowercase().ifBlank { "staff" }
        val selfUid = _session.value.member?.uid.orEmpty()
        if (selfUid.isNotBlank() && member.uid == selfUid && (!active || normalizedRole != "admin")) {
            showMessage("Safety Lock: You cannot remove your own Admin role or suspend your own active session.")
            return
        }
        val resolvedPerms = when {
            normalizedRole == "admin" && active -> GvplUserCatalog.buildRolePreset("admin")
            member.role.equals("admin", ignoreCase = true) && normalizedRole != "admin" ->
                GvplUserCatalog.buildRolePreset(if (normalizedRole == "pending") "clear" else normalizedRole)
            permissions.isEmpty() && normalizedRole != "pending" ->
                GvplUserCatalog.buildRolePreset(normalizedRole)
            else -> permissions
        }
        viewModelScope.launch {
            val targetUid = member.uid.ifBlank { member.id }
            val resolvedEmpCode = member.empCode.takeIf { it.isNotBlank() && it != "PENDING" }
                ?: UserValidation.nextEmpCode(employees.value.map { it.empCode })
            val resolvedDept = member.department.takeIf { it.isNotBlank() && it != "Unassigned" } ?: "Production"
            val resolvedDesig = member.designation.takeIf { it.isNotBlank() && it != "Pending Approval" }
                ?: normalizedRole.replaceFirstChar { it.uppercase() }

            repository.approveOrUpdateMember(
                targetUid = targetUid,
                role = normalizedRole,
                active = active,
                permissions = resolvedPerms,
                empCode = resolvedEmpCode,
                department = resolvedDept,
                designation = resolvedDesig
            ).fold(
                onSuccess = {
                    if (syncLinkedEmployee) {
                        val linkedEmp = UserValidation.findLinkedEmployee(member, employees.value)
                        if (linkedEmp != null) {
                            val empUpdates = mapOf(
                                "role" to normalizedRole,
                                "active" to active,
                                "permissions" to resolvedPerms,
                                "linkedUid" to targetUid
                            )
                            repository.saveDocument("employees", linkedEmp.id, { u, m -> linkedEmp.copy(role = normalizedRole, active = active, permissions = resolvedPerms, linkedUid = targetUid).toCreateMap(u, m) }, empUpdates)
                        }
                    }
                    val label = when {
                        normalizedRole == "admin" && active -> "Granted FULL ADMIN access to ${member.displayName.ifBlank { member.email }}"
                        active -> "Updated ${member.displayName.ifBlank { member.email }} to ${normalizedRole.uppercase()}"
                        else -> "Suspended cloud access for ${member.displayName.ifBlank { member.email }}"
                    }
                    showMessage(label)
                    repository.recordAuditLog("User RBAC", "APPROVE", member.email, label)
                },
                onFailure = { showMessage("RBAC update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun promoteOrDemoteAdmin(member: WorkspaceMember, makeAdmin: Boolean) {
        val targetRole = if (makeAdmin) "admin" else "staff"
        val targetPerms = GvplUserCatalog.buildRolePreset(targetRole)
        updateMemberAccess(
            member = member,
            role = targetRole,
            active = true,
            permissions = targetPerms
        )
    }

    fun quickApproveMember(member: WorkspaceMember, role: String = "staff") {
        val defaultPerms = GvplUserCatalog.buildRolePreset(role)
        val seqCode = if (member.empCode.isBlank() || member.empCode == "PENDING") {
            UserValidation.nextEmpCode(employees.value.map { it.empCode })
        } else member.empCode
        updateMemberAccess(
            member = member.copy(
                empCode = seqCode,
                department = if (member.department.isBlank() || member.department == "Unassigned") "Production" else member.department,
                designation = if (member.designation.isBlank() || member.designation == "Pending Approval") role.replaceFirstChar { it.uppercase() } else member.designation
            ),
            role = role,
            active = true,
            permissions = defaultPerms
        )
    }

    fun rejectMemberRequest(member: WorkspaceMember) {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can remove access requests.")
            return
        }
        if (isProtectedOwnerMember(member)) {
            showMessage("Primary Workspace Owner cannot be removed.")
            return
        }
        viewModelScope.launch {
            repository.rejectMemberRequest(member.uid.ifBlank { member.id }).fold(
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
        priority: String = "NORMAL",
        onResult: ((Result<String>) -> Unit)? = null
    ) {
        if (_chatSending.value) return
        if (!rateLimiter.tryAcquire("team_chat_send", minIntervalMs = 350L, maxPerWindow = 25, windowMs = 60_000L)) {
            val msg = "Sending too fast. Please wait a moment before sending another message."
            _chatSendError.value = msg
            showMessage(msg)
            onResult?.invoke(Result.failure(IllegalStateException(msg)))
            return
        }
        val myUid = _session.value.member?.uid.orEmpty()
        val normalized = TeamChatEngine.normalizeOutgoingMessage(
            channel = channel,
            recipientUid = recipientUid,
            recipientName = recipientName,
            messageText = messageText,
            priority = priority,
            senderUid = myUid
        ).getOrElse { err ->
            val msg = err.localizedMessage ?: "Unable to send message."
            _chatSendError.value = msg
            showMessage(msg)
            onResult?.invoke(Result.failure(err))
            return
        }
        _chatSending.value = true
        _chatSendError.value = null
        viewModelScope.launch {
            try {
                val senderRole = _session.value.member?.role ?: "staff"
                val result = repository.sendTeamMessage(
                    channel = normalized.channel,
                    recipientUid = normalized.recipientUid,
                    recipientName = normalized.recipientName,
                    messageText = normalized.messageText,
                    priority = normalized.priority,
                    senderRole = senderRole
                )
                result.fold(
                    onSuccess = {
                        _chatSendError.value = null
                        markChatThreadRead(TeamChatEngine.threadKeyFor(normalized.channel, normalized.recipientUid))
                        repository.updateMyOnlinePresence(true)
                    },
                    onFailure = { err ->
                        val msg = repository.formatCloudError(
                            err,
                            err.localizedMessage ?: "Message failed to send. Check your connection and retry.",
                            collectionName = "team_messages",
                            role = senderRole
                        )
                        _chatSendError.value = msg
                        showMessage("Message failed: $msg")
                    }
                )
                onResult?.invoke(result)
            } finally {
                _chatSending.value = false
            }
        }
    }

    fun deleteTeamMessage(msg: TeamMessageRecord) {
        if (msg.id.isBlank()) return
        val label = msg.messageText.take(28).ifBlank { "Team message" }
        scheduleDeferredDelete("team_messages", msg.id, label) {
            repository.deleteTeamMessage(msg.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("team_messages", msg.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "team_messages"))
                }
            )
        }
    }

    fun saveParty(party: PartyRecord, enforceRequiredGstin: Boolean = false) {
        if (!requireModuleAction("Account Master", if (party.id.isBlank()) 'W' else 'M')) return
        val validation = AccountValidation.validateAndNormalizeParty(party, parties.value)
        val blockingErrors = if (enforceRequiredGstin) {
            validation.hardErrors
        } else {
            validation.hardErrors.filterNot { it.startsWith("GSTIN is required for ") }
        }
        if (blockingErrors.isNotEmpty()) {
            showMessage(blockingErrors.first())
            return
        }
        viewModelScope.launch {
            val normalizedParty = validation.normalized
            val updates = mapOf(
                "partyType" to normalizedParty.partyType,
                "partyCode" to normalizedParty.partyCode,
                "companyName" to normalizedParty.companyName,
                "salesExecutive" to normalizedParty.salesExecutive,
                "contactPerson" to normalizedParty.contactPerson,
                "designation" to normalizedParty.designation,
                "mobile" to normalizedParty.mobile,
                "whatsapp" to normalizedParty.whatsapp,
                "email" to normalizedParty.email,
                "gstin" to normalizedParty.gstin,
                "pan" to normalizedParty.pan,
                "creditDays" to normalizedParty.creditDays,
                "registrationType" to normalizedParty.registrationType,
                "currency" to normalizedParty.currency.ifBlank { "INR" },
                "distanceKm" to normalizedParty.distanceKm,
                "country" to normalizedParty.country,
                "state" to normalizedParty.state,
                "city" to normalizedParty.city,
                "pincode" to normalizedParty.pincode,
                "address" to normalizedParty.address,
                "extraContacts" to normalizedParty.extraContacts,
                "gstDetails" to normalizedParty.gstDetails,
                "vendorProcesses" to normalizedParty.vendorProcesses,
                "ledgerGroup" to normalizedParty.ledgerGroup,
                "tdsApplicable" to normalizedParty.tdsApplicable,
                "tdsPercent" to normalizedParty.tdsPercent,
                "tcsApplicable" to normalizedParty.tcsApplicable,
                "tcsPercent" to normalizedParty.tcsPercent,
                "active" to normalizedParty.active
            )
            val isNew = normalizedParty.id.isBlank()
            repository.saveDocument("parties", normalizedParty.id.ifBlank { null }, { u, m -> normalizedParty.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val typeLabel = when (normalizedParty.partyType) {
                            "LEAD" -> "lead"
                            else -> normalizedParty.partyType.lowercase()
                        }
                        showMessage("Saved $typeLabel: ${normalizedParty.companyName}")
                        repository.recordAuditLog(
                            module = "Account Master",
                            action = if (isNew) "CREATE" else "UPDATE",
                            docRef = normalizedParty.partyCode.ifBlank { normalizedParty.partyType },
                            summary = "${if (isNew) "Added" else "Updated"} $typeLabel ${normalizedParty.companyName}"
                        )
                    },
                    onFailure = { showMessage("Party save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun togglePartyActive(party: PartyRecord) {
        if (!requireModuleAction("Account Master", 'M')) return
        if (party.id.isBlank()) return
        val nextActive = !party.active
        viewModelScope.launch {
            val updates = mapOf("active" to nextActive)
            repository.saveDocument("parties", party.id, { u, m -> party.copy(active = nextActive).toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val statusLabel = if (nextActive) "Active" else "Inactive"
                        showMessage("${party.companyName} marked $statusLabel.")
                        repository.recordAuditLog(
                            module = "Account Master",
                            action = "UPDATE",
                            docRef = party.partyCode.ifBlank { party.partyType },
                            summary = "Marked ${party.partyType.lowercase()} ${party.companyName} as $statusLabel"
                        )
                    },
                    onFailure = { showMessage("Status update failed: ${it.localizedMessage}") }
                )
        }
    }

    fun convertLeadToCustomer(lead: PartyRecord) {
        if (!requireModuleAction("Account Master", 'M')) return
        if (lead.id.isBlank()) return
        val check = AccountValidation.validateLeadConversion(lead, parties.value)
        if (!check.isValid) {
            showMessage(check.hardErrors.first())
            return
        }
        viewModelScope.launch {
            val converted = check.normalized
            val updates = mapOf(
                "partyType" to converted.partyType,
                "ledgerGroup" to converted.ledgerGroup,
                "active" to converted.active
            )
            repository.saveDocument("parties", converted.id, { u, m -> converted.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Converted Lead \"${converted.companyName}\" to active Customer.")
                        repository.recordAuditLog(
                            module = "Account Master",
                            action = "UPDATE",
                            docRef = converted.partyCode.ifBlank { "LEAD->CUSTOMER" },
                            summary = "Converted Lead to Customer: ${converted.companyName}"
                        )
                    },
                    onFailure = { showMessage("Lead conversion failed: ${it.localizedMessage}") }
                )
        }
    }

    fun seedAccountDefaults() {
        if (!session.value.isAdmin) {
            showMessage("Admin access required to load default GVPL accounts.")
            return
        }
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

    private fun extractAffectedItemsFromStoreTxn(txn: StoreTxnRecord?): Set<String> {
        if (txn == null) return emptySet()
        val set = mutableSetOf<String>()
        StoreCatalog.parseStoreLineItems(txn).forEach { ln ->
            val k = ln.itemName.trim().lowercase()
            if (k.isNotBlank()) set += k
        }
        val main = txn.itemName.trim().lowercase()
        if (main.isNotBlank() && !main.contains("(+")) set += main
        return set
    }

    private fun extractAffectedItemsFromDispatch(dsp: DispatchRecord?): Set<String> {
        if (dsp == null) return emptySet()
        val set = mutableSetOf<String>()
        com.example.data.GvplSalesCatalog.parseSalesLines(dsp.itemsJson).forEach { ln ->
            val k = ln.itemName.trim().lowercase()
            if (k.isNotBlank()) set += k
        }
        val p = dsp.productName.trim().lowercase()
        if (p.isNotBlank()) set += p
        val b = dsp.boxDetailsText.trim().lowercase()
        if (b.isNotBlank() && com.example.data.GvplSalesCatalog.parseSalesLines(dsp.itemsJson).isEmpty()) {
            set += b
        }
        return set
    }

    private suspend fun syncItemOperationalCounters(
        purchaseDocsOverride: List<PurchaseDocRecord>? = null,
        prcsOverride: List<PrcRecord>? = null,
        qcRecordsOverride: List<QcRecord>? = null,
        salesDocsOverride: List<SalesDocRecord>? = null,
        dispatchesOverride: List<DispatchRecord>? = null,
        storeTxnsOverride: List<StoreTxnRecord>? = null,
        reconcileStockItemNames: Set<String>? = null,
        reconcileAllStock: Boolean = false
    ) {
        val currentItems = items.value.ifEmpty {
            runCatching { repository.observeItems().first() }.getOrDefault(emptyList())
        }
        if (currentItems.isEmpty()) return
        val activeTxns = storeTxnsOverride ?: allStoreTxns.value.ifEmpty {
            runCatching { repository.observeStoreTxns().first() }.getOrDefault(emptyList())
        }
        val activeQcs = qcRecordsOverride ?: allQcRecords.value.ifEmpty {
            runCatching { repository.observeQcRecords().first() }.getOrDefault(emptyList())
        }
        val activeDispatches = dispatchesOverride ?: allDispatches.value.ifEmpty {
            runCatching { repository.observeDispatches().first() }.getOrDefault(emptyList())
        }
        val activeSales = salesDocsOverride ?: allSalesDocs.value.ifEmpty {
            runCatching { repository.observeSalesDocs().first() }.getOrDefault(emptyList())
        }
        val expected = ItemCountersSync.computeExpectedItemCounters(
            items = currentItems,
            purchaseDocs = purchaseDocsOverride ?: allPurchaseDocs.value,
            prcOrders = prcsOverride ?: allPrcs.value,
            qcRecords = activeQcs,
            salesDocs = activeSales,
            dispatchRecords = activeDispatches,
            storeTxns = activeTxns
        )
        val normalizedStockTargets = reconcileStockItemNames
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        val shouldReconcileStock = reconcileAllStock || normalizedStockTargets.isNotEmpty()
        val expectedStockByItem = if (shouldReconcileStock) {
            ItemCountersSync.computeExpectedStockByItem(
                storeTxns = activeTxns,
                qcRecords = activeQcs,
                dispatchRecords = activeDispatches
            )
        } else {
            emptyMap()
        }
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
            if (shouldReconcileStock) {
                val itemKey = it.itemName.trim().lowercase()
                val matchesTarget = reconcileAllStock || itemKey in normalizedStockTargets
                if (matchesTarget && itemKey.isNotBlank()) {
                    val authoritativeStock = (expectedStockByItem[itemKey] ?: 0.0).coerceAtLeast(0.0)
                    if (kotlin.math.abs(it.stockQty - authoritativeStock) > 0.001) {
                        changed["stockQty"] = authoritativeStock
                        prev["stockQty"] = it.stockQty
                    }
                }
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
            repository.applyDiagnosticPatchesBatch(patches).onFailure { err ->
                showMessage("Warning: Failed to sync live demand/stock counters (${err.localizedMessage ?: "cloud error"}). Check permissions or run Health Check.")
            }
        }
    }

    fun saveItem(item: ItemRecord, enforceStrictRules: Boolean = false) {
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
        val validation = ItemValidation.validateAndNormalizeItem(
            raw = item,
            existingItems = items.value,
            lockStockOnEdit = true
        )
        val blockingErrors = if (enforceStrictRules) {
            validation.hardErrors
        } else {
            validation.hardErrors.filterNot { it.startsWith("Category is required") }
        }
        if (blockingErrors.isNotEmpty()) {
            showMessage(blockingErrors.first())
            return
        }
        viewModelScope.launch {
            val normalizedItem = validation.normalized
            val isNew = normalizedItem.id.isBlank()
            val updates = mutableMapOf<String, Any>(
                "itemType" to normalizedItem.itemType,
                "itemCode" to normalizedItem.itemCode,
                "itemName" to normalizedItem.itemName,
                "category" to normalizedItem.category,
                "groupName" to normalizedItem.groupName,
                "customerName" to normalizedItem.customerName,
                "enquiryStatus" to normalizedItem.enquiryStatus.ifBlank { "EXISTING" },
                "materialGrade" to normalizedItem.materialGrade,
                "uom" to normalizedItem.uom,
                "hsnCode" to normalizedItem.hsnCode,
                "gstPercent" to normalizedItem.gstPercent,
                "price" to normalizedItem.price,
                "weightKg" to normalizedItem.weightKg,
                "minStockQty" to normalizedItem.minStockQty,
                "wipQty" to normalizedItem.wipQty,
                "demandQty" to normalizedItem.demandQty,
                "poQty" to normalizedItem.poQty,
                "pendingQcQty" to normalizedItem.pendingQcQty,
                "mfgStatus" to normalizedItem.mfgStatus,
                "makeBrand" to normalizedItem.makeBrand,
                "packingType" to normalizedItem.packingType,
                "bomSummary" to normalizedItem.bomSummary,
                "imageThumb" to normalizedItem.imageThumb,
                "remark" to normalizedItem.remark
            )
            // Lock direct stockQty edits on existing items; use Store ledger / Stock Adjustment instead.
            if (isNew) {
                updates["stockQty"] = normalizedItem.stockQty
            }
            repository.saveDocument("items", normalizedItem.id.ifBlank { null }, { u, m -> normalizedItem.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved ${normalizedItem.itemType.replace("_", " ").lowercase()}: ${normalizedItem.itemName}")
                        repository.recordAuditLog(
                            module = "Item Master",
                            action = if (isNew) "CREATE" else "UPDATE",
                            docRef = normalizedItem.itemCode.ifBlank { normalizedItem.itemType },
                            summary = "${if (isNew) "Added" else "Updated"} ${normalizedItem.itemName}"
                        )
                    },
                    onFailure = { showMessage("Item save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun toggleItemDiscontinued(item: ItemRecord) {
        if (!requireModuleAction("Item Master", 'M')) return
        if (item.id.isBlank()) return
        val nextStatus = if (ItemValidation.isDiscontinuedItem(item.mfgStatus)) "Regular" else "Discontinued"
        viewModelScope.launch {
            repository.saveDocument(
                "items",
                item.id,
                { u, m -> item.copy(mfgStatus = nextStatus).toCreateMap(u, m) },
                mapOf("mfgStatus" to nextStatus)
            ).fold(
                onSuccess = {
                    showMessage("${item.itemName} marked $nextStatus.")
                    repository.recordAuditLog(
                        module = "Item Master",
                        action = "UPDATE",
                        docRef = item.itemCode.ifBlank { item.itemType },
                        summary = "Marked ${item.itemName} as $nextStatus"
                    )
                },
                onFailure = { showMessage("Status update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun seedItemMasterDefaults() {
        if (!_session.value.isAdmin) {
            showMessage("Only GVPL Administrators can load default Item Master catalogs.")
            return
        }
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

    fun savePurchaseDoc(doc: PurchaseDocRecord, allowApproveAction: Boolean = false) {
        val isStoreReqIndent = doc.docType.equals("INDENT", ignoreCase = true) &&
            (doc.refNo.trim().equals("STORE_REQ", ignoreCase = true) ||
                doc.partyName.trim().uppercase().contains("STORE"))
        val isMrpPurchaseDoc = (doc.docType.equals("INDENT", ignoreCase = true) &&
            (doc.partyName.trim().equals("MRP AUTO INDENT", ignoreCase = true) ||
                doc.termsText.contains("@PGOV::"))) ||
            (doc.docType.equals("PO", ignoreCase = true) && doc.termsText.contains("@PGOV::"))
        val isMaintenanceIndent = doc.docType.equals("INDENT", ignoreCase = true) &&
            doc.partyName.trim().equals("Maintenance Dept", ignoreCase = true)
        val permOk = when {
            allowApproveAction -> {
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Purchase", 'A') ||
                    requireModuleAction("Purchase", 'M')
            }
            isStoreReqIndent -> {
                val act = if (doc.id.isBlank()) 'W' else 'M'
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", act) ||
                    requireModuleAction("Purchase", act)
            }
            isMrpPurchaseDoc -> {
                val act = if (doc.id.isBlank()) 'W' else 'M'
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", act) ||
                    requireModuleAction("Purchase", act)
            }
            isMaintenanceIndent -> {
                val act = if (doc.id.isBlank()) 'W' else 'M'
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Maintenance", act) ||
                    requireModuleAction("Purchase", act)
            }
            else -> requireModuleAction("Purchase", if (doc.id.isBlank()) 'W' else 'M')
        }
        if (!permOk) return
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
            }.let { base ->
                val eval = com.example.data.PurchaseValidation.evaluatePoApprovalState(
                    docType = base.docType,
                    netAmount = base.netAmount,
                    requestedStatus = base.status,
                    isEditing = base.id.isNotBlank(),
                    isAdmin = _session.value.isAdmin,
                    remark = base.remark
                )
                base.copy(status = eval.status, remark = eval.remark)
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
        if (!requireModuleAction("Purchase", 'W')) return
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
            val prevTxn = if (txn.id.isNotBlank()) allStoreTxns.value.firstOrNull { it.id == txn.id } else null
            val isAdmin = _session.value.isAdmin
            if ((txn.txnType == "OPENING_STOCK" || txn.txnType == "STOCK_ADJUSTMENT") && !isAdmin) {
                showMessage("Access Denied: Only GVPL Workspace Administrators can create or edit ${txn.txnType.replace('_', ' ')}.")
                return@launch
            }
            if (txn.txnType == "STOCK_VERIFICATION" && prevTxn != null && StoreValidation.isStockVerificationPosted(prevTxn) && !isAdmin) {
                showMessage("Posted Stock Verification ${prevTxn.docNo} is locked. Only Admin can modify posted entries.")
                return@launch
            }
            val effectiveTxn = if (txn.txnType == "STOCK_VERIFICATION" && !isAdmin && StoreValidation.isStockVerificationPosted(txn)) {
                txn.copy(status = "PENDING")
            } else {
                txn
            }
            val parsedLines = StoreCatalog.parseStoreLineItems(effectiveTxn)
            val isPureReturnUpdate = prevTxn != null &&
                effectiveTxn.txnType in setOf("RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN") &&
                effectiveTxn.returnQty > prevTxn.returnQty &&
                kotlin.math.abs(effectiveTxn.qty - prevTxn.qty) <= StoreValidation.EPS &&
                effectiveTxn.itemName.trim().equals(prevTxn.itemName.trim(), ignoreCase = true)

            val validationError: String? = when (effectiveTxn.txnType.uppercase()) {
                "STORE_LOCATION" -> StoreValidation.validateStoreLocationInput(
                    docNo = effectiveTxn.docNo,
                    areaName = effectiveTxn.location.ifBlank { effectiveTxn.itemName },
                    rack = effectiveTxn.rack,
                    existingTxns = allStoreTxns.value,
                    excludeId = effectiveTxn.id
                )
                "OPENING_STOCK" -> StoreValidation.validateOpeningStockInput(
                    docNo = effectiveTxn.docNo,
                    txnDate = effectiveTxn.txnDate,
                    itemName = effectiveTxn.itemName,
                    qty = effectiveTxn.qty,
                    price = effectiveTxn.price,
                    existingTxns = allStoreTxns.value,
                    excludeId = effectiveTxn.id,
                    isAdmin = isAdmin
                )
                "STOCK_VERIFICATION" -> StoreValidation.validateStockVerificationInput(
                    docNo = effectiveTxn.docNo,
                    txnDate = effectiveTxn.txnDate,
                    itemName = effectiveTxn.itemName,
                    physicalQty = effectiveTxn.qty,
                    existingTxns = allStoreTxns.value,
                    excludeId = effectiveTxn.id
                )
                "GRN" -> {
                    val grnLines = if (parsedLines.isNotEmpty()) {
                        parsedLines.map { it.itemName to it.qty }
                    } else if (effectiveTxn.itemName.isNotBlank()) {
                        listOf(effectiveTxn.itemName to effectiveTxn.qty)
                    } else emptyList()
                    val grnPrices = if (parsedLines.isNotEmpty()) {
                        parsedLines.map { it.price }
                    } else listOf(effectiveTxn.price)
                    val matchedPo = if (effectiveTxn.poNo.isNotBlank()) {
                        allPurchaseDocs.value.firstOrNull {
                            it.docType == "PO" && it.docNo.equals(effectiveTxn.poNo.trim(), ignoreCase = true)
                        }
                    } else null
                    StoreValidation.validateStoreGrnInput(
                        docNo = effectiveTxn.docNo,
                        txnDate = effectiveTxn.txnDate,
                        challanInvNo = effectiveTxn.challanInvNo,
                        challanInvDate = effectiveTxn.challanInvDate,
                        partyName = effectiveTxn.partyName,
                        lines = grnLines,
                        linePrices = grnPrices,
                        po = matchedPo,
                        poLines = matchedPo?.let { GvplPurchaseCatalog.parsePurchaseLineItems(it) }.orEmpty(),
                        existingTxns = allStoreTxns.value,
                        excludeGrnId = effectiveTxn.id,
                        poNoInput = effectiveTxn.poNo,
                        requireParty = false
                    )
                }
                "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN", "MANUAL_REJECTION" -> {
                    if (isPureReturnUpdate) {
                        null
                    } else if (effectiveTxn.docNo.isBlank()) {
                        "Document No. is required."
                    } else if (StoreValidation.findDuplicateStoreDocNo(effectiveTxn.docNo, effectiveTxn.txnType, allStoreTxns.value, effectiveTxn.id) != null) {
                        "Document No. \"${effectiveTxn.docNo.trim()}\" already exists."
                    } else if (StoreValidation.parseStrictDateMillis(effectiveTxn.txnDate) == null) {
                        "Valid Transaction Date is required."
                    } else if (effectiveTxn.qty <= 0.0 || effectiveTxn.acceptedQty < 0.0 || effectiveTxn.rejectedQty < 0.0 || effectiveTxn.missedQty < 0.0 || effectiveTxn.scrapQty < 0.0) {
                        if (effectiveTxn.qty <= 0.0) "Store quantity must be greater than 0." else "Store quantities cannot be negative."
                    } else {
                        val issueEntries = if (parsedLines.isNotEmpty()) {
                            parsedLines.map {
                                StoreStockCheckLine(
                                    itemName = it.itemName,
                                    qty = it.qty,
                                    location = it.location.ifBlank { effectiveTxn.location },
                                    rack = it.rack.ifBlank { effectiveTxn.rack },
                                    heatBatchNo = it.heatBatchNo.ifBlank { effectiveTxn.heatBatchNo }
                                )
                            }
                        } else if (effectiveTxn.itemName.isNotBlank()) {
                            listOf(
                                StoreStockCheckLine(
                                    itemName = effectiveTxn.itemName,
                                    qty = effectiveTxn.qty,
                                    location = effectiveTxn.location,
                                    rack = effectiveTxn.rack,
                                    heatBatchNo = effectiveTxn.heatBatchNo
                                )
                            )
                        } else emptyList()
                        val typeGuardErr = if (effectiveTxn.txnType.uppercase() in setOf("RM_ISSUE", "TOOL_ISSUE")) {
                            val prcReqNames = if (effectiveTxn.txnType.equals("RM_ISSUE", true) && effectiveTxn.prcNo.isNotBlank()) {
                                allPrcs.value.firstOrNull { it.prcNo.equals(effectiveTxn.prcNo.trim(), true) }?.let { linkedPrc ->
                                    ProductionCatalog.buildDefaultPrcMaterials(linkedPrc, items.value, bomDefinitions.value)
                                        .map { it.itemName }
                                        .toSet()
                                } ?: emptySet()
                            } else {
                                emptySet()
                            }
                            issueEntries.firstNotNullOfOrNull { line ->
                                val matchedItem = items.value.firstOrNull {
                                    it.itemName.equals(line.itemName.trim(), ignoreCase = true)
                                }
                                StoreValidation.validateIssueItemType(effectiveTxn.txnType, matchedItem, prcReqNames)
                            }
                        } else null
                        typeGuardErr ?: StoreValidation.validateStoreStockIssue(
                            txnType = effectiveTxn.txnType,
                            entries = issueEntries,
                            items = items.value,
                            storeTxns = allStoreTxns.value,
                            excludeTxnId = effectiveTxn.id
                        )
                    }
                }
                else -> {
                    when {
                        effectiveTxn.txnType != "STOCK_ADJUSTMENT" && effectiveTxn.qty <= 0.0 -> "Store quantity must be greater than 0."
                        effectiveTxn.acceptedQty < 0.0 || effectiveTxn.rejectedQty < 0.0 || effectiveTxn.missedQty < 0.0 || effectiveTxn.scrapQty < 0.0 -> "Store quantities cannot be negative."
                        else -> null
                    }
                }
            }
            if (validationError != null) {
                showMessage(validationError)
                return@launch
            }
            val updates = mapOf(
                "txnType" to effectiveTxn.txnType,
                "docNo" to effectiveTxn.docNo,
                "txnDate" to effectiveTxn.txnDate,
                "grnType" to effectiveTxn.grnType,
                "partyName" to effectiveTxn.partyName,
                "poNo" to effectiveTxn.poNo,
                "prcNo" to effectiveTxn.prcNo,
                "challanInvNo" to effectiveTxn.challanInvNo,
                "challanInvDate" to effectiveTxn.challanInvDate,
                "itemName" to effectiveTxn.itemName,
                "itemCategory" to effectiveTxn.itemCategory,
                "uom" to effectiveTxn.uom,
                "location" to effectiveTxn.location,
                "rack" to effectiveTxn.rack,
                "heatBatchNo" to effectiveTxn.heatBatchNo,
                "qty" to effectiveTxn.qty,
                "returnQty" to effectiveTxn.returnQty,
                "acceptedQty" to effectiveTxn.acceptedQty,
                "rejectedQty" to effectiveTxn.rejectedQty,
                "missedQty" to effectiveTxn.missedQty,
                "scrapQty" to effectiveTxn.scrapQty,
                "returnedDate" to effectiveTxn.returnedDate.trim().take(32),
                "stockBefore" to effectiveTxn.stockBefore,
                "price" to effectiveTxn.price,
                "returnable" to effectiveTxn.returnable,
                "finalStore" to effectiveTxn.finalStore,
                "issuedTo" to effectiveTxn.issuedTo,
                "lineItemsText" to effectiveTxn.lineItemsText,
                "status" to effectiveTxn.status,
                "remark" to effectiveTxn.remark
            )
            repository.saveDocument("store_transactions", effectiveTxn.id.ifBlank { null }, { u, m -> effectiveTxn.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val nextTxns = upsertOptimistic(allStoreTxns.value, savedId, effectiveTxn.copy(id = savedId)) { it.id }
                        var nextDocsOverride: List<PurchaseDocRecord>? = null
                        if (txn.id.isBlank() && txn.txnType == "RM_ISSUE" && txn.prcNo.isNotBlank()) {
                            val lines = StoreCatalog.parseStoreLineItems(txn)
                            val targetPrc = allPrcs.value.firstOrNull {
                                it.prcNo.equals(txn.prcNo.trim(), ignoreCase = true)
                            }
                            if (targetPrc != null) {
                                val baseMats = ProductionCatalog.buildDefaultPrcMaterials(
                                    targetPrc,
                                    items.value,
                                    bomDefinitions.value
                                ).toMutableList()
                                lines.forEach { issuedLine ->
                                    val idx = baseMats.indexOfFirst {
                                        it.itemName.equals(issuedLine.itemName.trim(), ignoreCase = true)
                                    }
                                    if (idx >= 0) {
                                        val old = baseMats[idx]
                                        baseMats[idx] = old.copy(
                                            issuedQty = StoreCatalog.round3(old.issuedQty + issuedLine.qty),
                                            heatBatchNo = txn.heatBatchNo.ifBlank { old.heatBatchNo }
                                        )
                                    } else if (issuedLine.itemName.isNotBlank()) {
                                        baseMats.add(
                                            ProductionCatalog.PrcRequiredMaterialLine(
                                                itemName = issuedLine.itemName.trim(),
                                                uom = issuedLine.uom.ifBlank { "NOS" },
                                                qtyPerPc = if (targetPrc.qty > 0.0) StoreCatalog.round3(issuedLine.qty / targetPrc.qty) else 1.0,
                                                requiredQty = issuedLine.qty,
                                                issuedQty = issuedLine.qty,
                                                heatBatchNo = txn.heatBatchNo,
                                                requiredInProcess = targetPrc.currentStage.ifBlank { "Cutting" }
                                            )
                                        )
                                    }
                                }
                                val matJson = ProductionCatalog.serializePrcRequiredMaterials(baseMats)
                                if (matJson.length > 24000) {
                                    showMessage("PRC required materials JSON is too large to update cleanly.")
                                } else {
                                    val totalIssued = StoreCatalog.round3(
                                        if (baseMats.isNotEmpty()) baseMats.sumOf { it.issuedQty } else (targetPrc.issuedQty + txn.qty)
                                    )
                                    val updatedPrc = targetPrc.copy(requiredMaterialsJson = matJson, issuedQty = totalIssued)
                                    repository.saveDocument(
                                        "prcs",
                                        targetPrc.id,
                                        { u, m -> updatedPrc.toCreateMap(u, m) },
                                        mapOf(
                                            "requiredMaterialsJson" to matJson,
                                            "issuedQty" to totalIssued
                                        )
                                    )
                                    upsertOptimistic(allPrcs.value, targetPrc.id, updatedPrc) { it.id }
                                }
                            }
                        }
                        if (txn.txnType == "GRN") {
                            if (txn.poNo.isNotBlank()) {
                                val updatedPo = applyGrnToPurchaseOrder(txn.poNo, parsedLines, storeTxnsOverride = nextTxns)
                                if (updatedPo != null) {
                                    nextDocsOverride = upsertOptimistic(allPurchaseDocs.value, updatedPo.id, updatedPo) { it.id }
                                }
                            }
                            if (prevTxn != null && prevTxn.poNo.isNotBlank() && !prevTxn.poNo.equals(txn.poNo, ignoreCase = true)) {
                                val prevPo = applyGrnToPurchaseOrder(prevTxn.poNo, emptyList(), storeTxnsOverride = nextTxns)
                                if (prevPo != null) {
                                    val baseDocs = nextDocsOverride ?: allPurchaseDocs.value
                                    nextDocsOverride = upsertOptimistic(baseDocs, prevPo.id, prevPo) { it.id }
                                }
                            }
                        }
                        val affectedItems = extractAffectedItemsFromStoreTxn(prevTxn) + extractAffectedItemsFromStoreTxn(txn)
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxns,
                            purchaseDocsOverride = nextDocsOverride,
                            reconcileStockItemNames = affectedItems
                        )
                        val notice = when {
                            effectiveTxn.txnType == "GRN" && effectiveTxn.status.equals("PENDING", ignoreCase = true) ->
                                "GRN ${effectiveTxn.docNo} logged into QC Quarantine (releases to Store after Inward QC)"
                            effectiveTxn.txnType == "STOCK_VERIFICATION" && !StoreValidation.isStockVerificationPosted(effectiveTxn) ->
                                "Stock Verification ${effectiveTxn.docNo} submitted for Admin approval."
                            else -> "Recorded ${effectiveTxn.txnType.replace('_', ' ')} ${effectiveTxn.docNo}"
                        }
                        showMessage(notice)
                    },
                    onFailure = { err ->
                        val role = _session.value.member?.role
                        showMessage("Store entry failed: ${repository.formatCloudError(err, "Cloud write error", role = role, collectionName = "store_transactions")}")
                    }
                )
        }
    }

    fun approveStockVerification(txn: StoreTxnRecord, approve: Boolean) {
        if (!_session.value.isAdmin) {
            showMessage("Admin approval is required to post or reject Stock Verification adjustments.")
            return
        }
        if (txn.id.isBlank()) return
        val curStatus = txn.status.trim().uppercase()
        if (curStatus in setOf("APPROVED", "VERIFIED", "COMPLETED", "REJECTED")) {
            showMessage("Stock Verification ${txn.docNo} is already $curStatus and cannot be processed again.")
            return
        }
        viewModelScope.launch {
            val adminName = _session.value.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"
            val nextStatus = if (approve) "VERIFIED" else "REJECTED"
            val nextRemark = listOf(txn.remark.trim(), "${if (approve) "Approved" else "Rejected"} by $adminName")
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            repository.updateFields(
                "store_transactions",
                txn.id,
                mapOf(
                    "status" to nextStatus,
                    "issuedTo" to adminName,
                    "remark" to nextRemark
                )
            ).fold(
                onSuccess = {
                    val updatedTxn = txn.copy(status = nextStatus, issuedTo = adminName, remark = nextRemark)
                    val nextTxns = upsertOptimistic(allStoreTxns.value, txn.id, updatedTxn) { it.id }
                    if (approve) {
                        val affected = setOfNotNull(txn.itemName.trim().lowercase().takeIf { it.isNotBlank() })
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxns,
                            reconcileStockItemNames = affected
                        )
                    }
                    repository.recordAuditLog(
                        "Stock Verification",
                        if (approve) "APPROVE" else "REJECT",
                        txn.docNo,
                        "${if (approve) "Approved" else "Rejected"} Stock Verification for ${txn.itemName} (${txn.stockBefore} -> ${txn.qty})"
                    )
                    showMessage(
                        if (approve) "Approved ${txn.docNo} & reconciled ${txn.itemName} ledger stock."
                        else "Rejected Stock Verification ${txn.docNo}."
                    )
                },
                onFailure = { err ->
                    val role = _session.value.member?.role
                    showMessage(repository.formatCloudError(err, "Approval failed", role = role, collectionName = "store_transactions"))
                }
            )
        }
    }

    private suspend fun applyGrnToPurchaseOrder(
        poNo: String,
        @Suppress("UNUSED_PARAMETER") receivedLines: List<com.example.data.StoreLineItem>,
        @Suppress("UNUSED_PARAMETER") sign: Double = 1.0,
        storeTxnsOverride: List<StoreTxnRecord>? = null
    ): PurchaseDocRecord? {
        val po = allPurchaseDocs.value.firstOrNull {
            it.docType == "PO" && it.docNo.equals(poNo.trim(), ignoreCase = true)
        } ?: return null
        val activeTxns = storeTxnsOverride ?: allStoreTxns.value
        val receivedByItem = mutableMapOf<String, Double>()
        var totalReceivedDirect = 0.0
        activeTxns.forEach { grn ->
            if (grn.txnType != "GRN") return@forEach
            if (!grn.poNo.trim().equals(po.docNo.trim(), ignoreCase = true)) return@forEach
            val gLines = StoreCatalog.parseStoreLineItems(grn)
            if (gLines.isNotEmpty()) {
                gLines.forEach { gl ->
                    val k = gl.itemName.trim().lowercase()
                    if (k.isNotBlank() && gl.qty > 0.0) {
                        receivedByItem[k] = StoreCatalog.round3((receivedByItem[k] ?: 0.0) + gl.qty)
                        totalReceivedDirect = StoreCatalog.round3(totalReceivedDirect + gl.qty)
                    }
                }
            } else if (grn.itemName.isNotBlank() && grn.qty > 0.0) {
                val k = grn.itemName.trim().lowercase()
                receivedByItem[k] = StoreCatalog.round3((receivedByItem[k] ?: 0.0) + grn.qty)
                totalReceivedDirect = StoreCatalog.round3(totalReceivedDirect + grn.qty)
            }
        }
        val existingLines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
        val updatedLines = existingLines.map { pl ->
            val exactRecv = receivedByItem[pl.itemName.trim().lowercase()] ?: 0.0
            pl.copy(receiveQty = exactRecv)
        }
        val totalOrd = if (updatedLines.isNotEmpty()) updatedLines.sumOf { it.qty } else po.orderQty
        val totalRec = if (updatedLines.isNotEmpty()) updatedLines.sumOf { it.receiveQty } else totalReceivedDirect
        val totalPend = StoreCatalog.round3((totalOrd - totalRec).coerceAtLeast(0.0))
        val nextStatus = StoreValidation.evaluatePoStatusAfterGrn(
            po = po,
            updatedLines = updatedLines,
            totalOrder = totalOrd,
            totalPending = totalPend
        )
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
        val isAdminOnlyStoreDelete = txn.txnType == "OPENING_STOCK" ||
            txn.txnType == "STOCK_ADJUSTMENT" ||
            (txn.txnType == "STOCK_VERIFICATION" && StoreValidation.isStockVerificationPosted(txn))
        if (isAdminOnlyStoreDelete && !_session.value.isAdmin) {
            showMessage("Access Denied: Only GVPL Workspace Administrators can delete Opening Stock, Stock Adjustments, or posted Stock Verifications.")
            return
        }
        if (!requireModuleAction("Store", 'D')) return
        if (txn.txnType == "STORE_LOCATION") {
            deleteRecord("store_transactions", txn.id, txn.docNo)
            return
        }
        scheduleDeferredDelete("store_transactions", txn.id, txn.docNo.ifBlank { txn.itemName }) {
            repository.deleteDocument("store_transactions", txn.id).fold(
                onSuccess = {
                    val deletedDocNo = txn.docNo.trim()
                    val deletedTxnIds = mutableSetOf(txn.id)
                    val deletedQcIds = mutableSetOf<String>()
                    val affectedItems = extractAffectedItemsFromStoreTxn(txn).toMutableSet()

                    if (txn.txnType == "GRN") {
                        allQcRecords.value.filter { q ->
                            q.id.isNotBlank() &&
                                q.qcModule.equals("INWARD_QC", ignoreCase = true) &&
                                ((q.refDocNo.isNotBlank() && q.refDocNo.equals(deletedDocNo, ignoreCase = true)) ||
                                    com.example.data.GvplQualityCatalog.parseDetails(q.detailsJson).grnId == txn.id)
                        }.forEach { q ->
                            if (repository.deleteDocument("qc_records", q.id).isSuccess) {
                                deletedQcIds += q.id
                                if (q.productName.isNotBlank()) affectedItems += q.productName.trim().lowercase()
                            }
                        }
                        allStoreTxns.value.filter { s ->
                            s.id.isNotBlank() &&
                                s.id != txn.id &&
                                s.txnType == "INSPECTION" &&
                                s.challanInvNo.equals(deletedDocNo, ignoreCase = true)
                        }.forEach { iir ->
                            if (repository.deleteDocument("store_transactions", iir.id).isSuccess) {
                                deletedTxnIds += iir.id
                                affectedItems += extractAffectedItemsFromStoreTxn(iir)
                            }
                        }
                        gateAndAuditRecords.value.filter { g ->
                            g.id.isNotBlank() &&
                                g.recordType == "SCRAP_REGISTER" &&
                                (g.refDocNo.equals(deletedDocNo, ignoreCase = true) ||
                                    (deletedDocNo.isNotBlank() && g.refDocNo.equals("IIR/${deletedDocNo.removePrefix("GI/")}", ignoreCase = true)))
                        }.forEach { scr ->
                            repository.deleteDocument("gate_and_audit_records", scr.id)
                        }
                    } else if (txn.txnType == "INSPECTION") {
                        gateAndAuditRecords.value.filter { g ->
                            g.id.isNotBlank() &&
                                g.recordType == "SCRAP_REGISTER" &&
                                g.refDocNo.equals(deletedDocNo, ignoreCase = true)
                        }.forEach { scr ->
                            repository.deleteDocument("gate_and_audit_records", scr.id)
                        }
                        if (txn.challanInvNo.isNotBlank()) {
                            val parentGrn = allStoreTxns.value.firstOrNull { s ->
                                s.id.isNotBlank() &&
                                    s.id != txn.id &&
                                    s.txnType == "GRN" &&
                                    s.docNo.equals(txn.challanInvNo.trim(), ignoreCase = true)
                            }
                            if (parentGrn != null) {
                                repository.updateFields(
                                    "store_transactions",
                                    parentGrn.id,
                                    mapOf(
                                        "status" to "PENDING",
                                        "acceptedQty" to 0.0,
                                        "rejectedQty" to 0.0,
                                        "missedQty" to 0.0,
                                        "scrapQty" to 0.0
                                    )
                                )
                                affectedItems += extractAffectedItemsFromStoreTxn(parentGrn)
                            }
                        }
                    }

                    val remainingStoreTxns = allStoreTxns.value.filter { it.id !in deletedTxnIds }.map { s ->
                        if (txn.txnType == "INSPECTION" &&
                            txn.challanInvNo.isNotBlank() &&
                            s.txnType == "GRN" &&
                            s.docNo.equals(txn.challanInvNo.trim(), ignoreCase = true)
                        ) {
                            s.copy(status = "PENDING", acceptedQty = 0.0, rejectedQty = 0.0, missedQty = 0.0, scrapQty = 0.0)
                        } else s
                    }
                    val remainingQcRecords = if (deletedQcIds.isNotEmpty()) {
                        allQcRecords.value.filter { it.id !in deletedQcIds }
                    } else {
                        allQcRecords.value
                    }
                    var nextDocsOverride: List<PurchaseDocRecord>? = null
                    var nextPrcsOverride: List<PrcRecord>? = null
                    if (txn.txnType == "GRN" && txn.poNo.isNotBlank()) {
                        val updatedPo = applyGrnToPurchaseOrder(txn.poNo, emptyList(), storeTxnsOverride = remainingStoreTxns)
                        if (updatedPo != null) {
                            nextDocsOverride = upsertOptimistic(allPurchaseDocs.value, updatedPo.id, updatedPo) { it.id }
                        }
                    } else if (txn.txnType == "RM_ISSUE" && txn.prcNo.isNotBlank()) {
                        val targetPrc = allPrcs.value.firstOrNull {
                            it.prcNo.equals(txn.prcNo.trim(), ignoreCase = true)
                        }
                        if (targetPrc != null && targetPrc.id.isNotBlank()) {
                            val lines = StoreCatalog.parseStoreLineItems(txn)
                            val baseMats = ProductionCatalog.buildDefaultPrcMaterials(
                                targetPrc,
                                items.value,
                                bomDefinitions.value
                            ).toMutableList()
                            if (baseMats.isNotEmpty()) {
                                val reversedLines = if (lines.isNotEmpty()) lines else listOf(
                                    com.example.data.StoreLineItem(itemName = txn.itemName, qty = txn.qty)
                                )
                                reversedLines.forEach { issuedLine ->
                                    val idx = baseMats.indexOfFirst {
                                        it.itemName.equals(issuedLine.itemName.trim(), ignoreCase = true)
                                    }
                                    if (idx >= 0) {
                                        val old = baseMats[idx]
                                        baseMats[idx] = old.copy(
                                            issuedQty = StoreCatalog.round3((old.issuedQty - issuedLine.qty).coerceAtLeast(0.0))
                                        )
                                    }
                                }
                            }
                            val matJson = ProductionCatalog.serializePrcRequiredMaterials(baseMats)
                            if (matJson.length > 24000) {
                                showMessage("PRC required materials JSON is too large to reverse cleanly.")
                            } else {
                                val totalIssued = StoreCatalog.round3(
                                    if (baseMats.isNotEmpty()) baseMats.sumOf { it.issuedQty }
                                    else (targetPrc.issuedQty - txn.qty).coerceAtLeast(0.0)
                                )
                                val updatedPrc = targetPrc.copy(requiredMaterialsJson = matJson, issuedQty = totalIssued)
                                repository.saveDocument(
                                    "prcs",
                                    targetPrc.id,
                                    { u, m -> updatedPrc.toCreateMap(u, m) },
                                    mapOf(
                                        "requiredMaterialsJson" to matJson,
                                        "issuedQty" to totalIssued
                                    )
                                )
                                nextPrcsOverride = upsertOptimistic(allPrcs.value, targetPrc.id, updatedPrc) { it.id }
                            }
                        }
                    }
                    syncItemOperationalCounters(
                        storeTxnsOverride = remainingStoreTxns,
                        prcsOverride = nextPrcsOverride,
                        qcRecordsOverride = remainingQcRecords,
                        purchaseDocsOverride = nextDocsOverride,
                        reconcileStockItemNames = affectedItems
                    )
                    val deleteStatus = repository.verifyDeleteOnServer("store_transactions", txn.id)
                    if (deleteStatus == ServerDeleteStatus.VERIFIED_DELETED) {
                        showMessage("Deleted ${txn.docNo} & verified on server; recalculated Item stock / PO links.")
                    } else {
                        showMessage(CloudSyncParity.formatDeleteStatusMessage(txn.docNo, deleteStatus))
                    }
                    repository.recordAuditLog("Store", "DELETE", txn.docNo, "Deleted ${txn.txnType} ${txn.docNo} (${deleteStatus.name}) with cascade & authoritative stock recalculation")
                },
                onFailure = { err ->
                    val role = _session.value.member?.role
                    showMessage(repository.formatCloudError(err, "Delete failed", role = role, collectionName = "store_transactions"))
                }
            )
        }
    }

    fun returnStoreIssue(
        txn: StoreTxnRecord,
        returnQtyNow: Double,
        remark: String,
        returnedDate: String = com.example.data.IbrEngine.todayIso(),
        missedQtyNow: Double = 0.0,
        brokenQtyNow: Double = 0.0,
        scrapQtyNow: Double = 0.0
    ) {
        if (!requireModuleAction("Store", 'M')) return
        val prevClosed = StoreCatalog.round3(txn.returnQty + txn.missedQty + txn.rejectedQty + txn.scrapQty)
        val retErr = StoreValidation.validateStoreReturnInput(
            returnedQty = returnQtyNow,
            previouslyReturned = prevClosed,
            originalQty = txn.qty,
            txnDate = txn.txnDate,
            returnedDate = returnedDate,
            missedQty = missedQtyNow,
            brokenQty = brokenQtyNow,
            scrapQty = scrapQtyNow
        )
        if (retErr != null) {
            showMessage(retErr)
            return
        }
        val cleanReuse = StoreCatalog.round3(returnQtyNow.coerceAtLeast(0.0))
        val cleanMissed = StoreCatalog.round3(missedQtyNow.coerceAtLeast(0.0))
        val cleanBroken = StoreCatalog.round3(brokenQtyNow.coerceAtLeast(0.0))
        val cleanScrap = StoreCatalog.round3(scrapQtyNow.coerceAtLeast(0.0))
        val nextReturned = StoreCatalog.round3(txn.returnQty + cleanReuse)
        val nextMissed = StoreCatalog.round3(txn.missedQty + cleanMissed)
        val nextBroken = StoreCatalog.round3(txn.rejectedQty + cleanBroken)
        val nextScrap = StoreCatalog.round3(txn.scrapQty + cleanScrap)
        val nextTotalClosed = StoreCatalog.round3(nextReturned + nextMissed + nextBroken + nextScrap)
        val nextStatus = if (nextTotalClosed >= txn.qty - StoreValidation.EPS) "COMPLETED" else "PENDING_RETURN"
        val cleanRetDate = returnedDate.trim().ifBlank { com.example.data.IbrEngine.todayIso() }
        val scrapTotalNow = StoreCatalog.round3(cleanBroken + cleanScrap)
        val splitSuffix = if (txn.txnType == "TOOL_ISSUE" && (cleanMissed > 0.0 || scrapTotalNow > 0.0)) {
            " [Reuse: $cleanReuse, Miss: $cleanMissed, Broken: $cleanBroken, Scrap: $cleanScrap]"
        } else ""
        val finalRemark = "${remark.trim()}$splitSuffix".trim().take(480)
        val updatedTxn = txn.copy(
            returnQty = nextReturned,
            missedQty = nextMissed,
            rejectedQty = nextBroken,
            scrapQty = nextScrap,
            returnedDate = cleanRetDate,
            status = nextStatus,
            remark = finalRemark
        )
        saveStoreTxn(updatedTxn)
        if (txn.txnType == "TOOL_ISSUE") {
            if (scrapTotalNow > 0.0) {
                val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                val scrapDocNo = FinancialYearHelper.nextFyScopedDocNo(
                    "SCR",
                    fy,
                    gateAndAuditRecords.value.filter { it.recordType == "SCRAP_REGISTER" }.map { it.docNo },
                    3
                )
                val matchedItem = items.value.firstOrNull { it.itemName.equals(txn.itemName.trim(), ignoreCase = true) }
                val wtKg = StoreCatalog.round3(scrapTotalNow * (matchedItem?.weightKg ?: 0.0))
                val scrapRec = GateAndAuditRecord(
                    recordType = "SCRAP_REGISTER",
                    docNo = scrapDocNo,
                    entryDate = cleanRetDate,
                    partyName = txn.issuedTo.ifBlank { "Tool Room" },
                    refDocNo = txn.docNo,
                    itemName = txn.itemName,
                    alloyGrade = matchedItem?.materialGrade.orEmpty(),
                    qty = scrapTotalNow,
                    uom = txn.uom.ifBlank { "NOS" },
                    grossWeightKg = wtKg,
                    tareWeightKg = 0.0,
                    netWeightKg = wtKg,
                    approvalStatus = "NA",
                    approvedBy = session.value.member?.displayName ?: "Store",
                    status = "OPEN",
                    remark = "Tool Return (${txn.docNo}): Broken $cleanBroken, Scrap $cleanScrap${if (cleanMissed > 0.0) ", Missed $cleanMissed" else ""}${if (remark.isNotBlank()) " — ${remark.trim()}" else ""}".take(580)
                )
                viewModelScope.launch {
                    repository.saveDocument("gate_and_audit_records", null, { u, m -> scrapRec.toCreateMap(u, m) })
                }
            }
            if (cleanMissed > 0.0) {
                viewModelScope.launch {
                    repository.recordAuditLog(
                        "Store",
                        "UPDATE",
                        txn.docNo,
                        "Tool Return ${txn.docNo} (${txn.itemName}): Missed/Lost=$cleanMissed ${txn.uom}, Reuse=$cleanReuse, Broken=$cleanBroken, Scrap=$cleanScrap"
                    )
                }
            }
        }
    }

    fun completeStoreInspection(
        txn: StoreTxnRecord,
        acceptedQty: Double,
        rejectedQty: Double,
        rack: String,
        remark: String,
        missedQty: Double = 0.0,
        scrapQty: Double = 0.0,
        transDate: String = "",
        location: String = "",
        adminOverride: Boolean = false,
        lineItemsText: String? = null
    ) {
        if (!requireModuleAction("Store", 'M')) return
        viewModelScope.launch {
            executeStoreInspection(
                txn = txn,
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                rack = rack,
                remark = remark,
                missedQty = missedQty,
                scrapQty = scrapQty,
                transDate = transDate,
                location = location,
                adminOverride = adminOverride,
                syncPairedInwardQc = true,
                extraQcOverride = null,
                lineItemsText = lineItemsText
            )
        }
    }

    private suspend fun executeStoreInspection(
        txn: StoreTxnRecord,
        acceptedQty: Double,
        rejectedQty: Double,
        rack: String,
        remark: String,
        missedQty: Double = 0.0,
        scrapQty: Double = 0.0,
        transDate: String = "",
        location: String = "",
        adminOverride: Boolean = false,
        syncPairedInwardQc: Boolean = true,
        extraQcOverride: List<QcRecord>? = null,
        lineItemsText: String? = null
    ): Boolean {
        val wasCompleted = txn.status.equals("COMPLETED", ignoreCase = true) ||
            txn.status.equals("VERIFIED", ignoreCase = true)
        if (wasCompleted && !(adminOverride && _session.value.isAdmin)) {
            showMessage("Store inspection ${txn.docNo} is already completed (consequences locked).")
            return false
        }
        val currentTxns = allStoreTxns.value
        val linkedGrn = when {
            txn.txnType == "GRN" -> txn
            txn.challanInvNo.isNotBlank() -> currentTxns.firstOrNull {
                it.txnType == "GRN" && it.docNo.equals(txn.challanInvNo, ignoreCase = true)
            }
            else -> null
        }
        val qtySource = linkedGrn ?: txn
        val capQty = if (qtySource.qty > 0.0) qtySource.qty else txn.qty
        if (capQty > 0.0) {
            val check = ErpValidation.validateBreakdownWithinLimit(
                parts = listOf(
                    "Accepted" to acceptedQty,
                    "Rejected" to rejectedQty,
                    "Missed" to missedQty,
                    "Scrap" to scrapQty
                ),
                maxQty = capQty,
                docLabel = "Received Qty"
            )
            if (!check.valid) {
                showMessage(check.error ?: "Invalid inspection quantity.")
                return false
            }
        }
        val wasQuarantined = linkedGrn != null &&
            linkedGrn.status.equals("PENDING", ignoreCase = true) &&
            linkedGrn.acceptedQty <= 0.0
        val resolvedLocation = location.trim().ifBlank { txn.location.ifBlank { linkedGrn?.location ?: "" } }
        val resolvedRack = rack.trim().ifBlank { txn.rack.ifBlank { linkedGrn?.rack ?: "" } }
        val resolvedDate = transDate.trim().ifBlank { txn.txnDate }
        if (transDate.trim().isNotBlank() && StoreValidation.parseStrictDateMillis(resolvedDate) == null) {
            showMessage("Valid Inspection Transaction Date is required.")
            return false
        }
        val resolvedLineItems = lineItemsText?.takeIf { it.isNotBlank() }
        val updatedTxn = txn.copy(
            txnDate = resolvedDate,
            acceptedQty = acceptedQty,
            rejectedQty = rejectedQty,
            missedQty = missedQty.coerceAtLeast(0.0),
            scrapQty = scrapQty.coerceAtLeast(0.0),
            location = resolvedLocation,
            rack = resolvedRack,
            lineItemsText = resolvedLineItems ?: txn.lineItemsText,
            status = "COMPLETED",
            remark = remark.trim()
        )
        val primaryPatch = buildMap<String, Any> {
            put("txnDate", updatedTxn.txnDate)
            put("acceptedQty", updatedTxn.acceptedQty)
            put("rejectedQty", updatedTxn.rejectedQty)
            put("missedQty", updatedTxn.missedQty)
            put("scrapQty", updatedTxn.scrapQty)
            put("location", updatedTxn.location)
            put("rack", updatedTxn.rack)
            put("status", updatedTxn.status)
            put("remark", updatedTxn.remark)
            if (resolvedLineItems != null) put("lineItemsText", resolvedLineItems)
        }
        val primaryRes = repository.saveDocument(
            "store_transactions",
            updatedTxn.id.ifBlank { null },
            { u, m -> updatedTxn.toCreateMap(u, m) },
            primaryPatch
        )
        if (primaryRes.isFailure) {
            showMessage("Store inspection failed: ${primaryRes.exceptionOrNull()?.localizedMessage ?: "Cloud write error"}")
            return false
        }
        val savedId = primaryRes.getOrNull().orEmpty()
        var nextTxns = upsertOptimistic(allStoreTxns.value, savedId, updatedTxn.copy(id = savedId)) { it.id }

        if (linkedGrn != null && linkedGrn.id != txn.id && linkedGrn.id.isNotBlank()) {
            val updatedGrn = linkedGrn.copy(
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                missedQty = missedQty.coerceAtLeast(0.0),
                scrapQty = scrapQty.coerceAtLeast(0.0),
                location = resolvedLocation.ifBlank { linkedGrn.location },
                rack = resolvedRack.ifBlank { linkedGrn.rack },
                lineItemsText = resolvedLineItems ?: linkedGrn.lineItemsText,
                status = "COMPLETED",
                remark = remark.trim()
            )
            val grnPatch = buildMap<String, Any> {
                put("acceptedQty", updatedGrn.acceptedQty)
                put("rejectedQty", updatedGrn.rejectedQty)
                put("missedQty", updatedGrn.missedQty)
                put("scrapQty", updatedGrn.scrapQty)
                put("location", updatedGrn.location)
                put("rack", updatedGrn.rack)
                put("status", updatedGrn.status)
                put("remark", updatedGrn.remark)
                if (resolvedLineItems != null) put("lineItemsText", resolvedLineItems)
            }
            val grnRes = repository.saveDocument(
                "store_transactions",
                updatedGrn.id,
                { u, m -> updatedGrn.toCreateMap(u, m) },
                grnPatch
            )
            if (grnRes.isFailure) {
                showMessage("Linked GRN sync failed: ${grnRes.exceptionOrNull()?.localizedMessage}")
                return false
            }
            nextTxns = upsertOptimistic(nextTxns, updatedGrn.id, updatedGrn) { it.id }
        }

        // Also synchronize any sibling INSPECTION (IIR) doc referencing this GRN so both lists stay consistent
        if (qtySource.txnType == "GRN") {
            currentTxns.filter {
                it.id != updatedTxn.id &&
                    it.txnType == "INSPECTION" &&
                    it.challanInvNo.equals(qtySource.docNo, ignoreCase = true) &&
                    !it.status.equals("COMPLETED", ignoreCase = true)
            }.forEach { iir ->
                val syncedIir = iir.copy(
                    acceptedQty = acceptedQty,
                    rejectedQty = rejectedQty,
                    missedQty = missedQty.coerceAtLeast(0.0),
                    scrapQty = scrapQty.coerceAtLeast(0.0),
                    location = resolvedLocation.ifBlank { iir.location },
                    rack = resolvedRack.ifBlank { iir.rack },
                    status = "COMPLETED",
                    remark = remark.trim()
                )
                repository.saveDocument(
                    "store_transactions",
                    iir.id,
                    { u, m -> syncedIir.toCreateMap(u, m) },
                    mapOf(
                        "acceptedQty" to syncedIir.acceptedQty,
                        "rejectedQty" to syncedIir.rejectedQty,
                        "missedQty" to syncedIir.missedQty,
                        "scrapQty" to syncedIir.scrapQty,
                        "location" to syncedIir.location,
                        "rack" to syncedIir.rack,
                        "status" to "COMPLETED",
                        "remark" to syncedIir.remark
                    )
                )
                nextTxns = upsertOptimistic(nextTxns, iir.id, syncedIir) { it.id }
            }
        }

        if (wasCompleted && adminOverride) {
            repository.recordAuditLog(
                "Store",
                "ADMIN_OVERRIDE",
                updatedTxn.docNo,
                "Admin override updated completed inspection ${updatedTxn.docNo} (Accepted ${txn.acceptedQty} -> $acceptedQty)"
            )
        }

        val hasExistingScrap = gateAndAuditRecords.value.any {
            it.recordType == "SCRAP_REGISTER" && it.refDocNo.equals(updatedTxn.docNo, ignoreCase = true)
        }
        if (scrapQty > 0.0 && qtySource.itemName.isNotBlank() && !hasExistingScrap) {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val scrDocNo = FinancialYearHelper.nextFyScopedDocNo(
                prefix = "SCR",
                fy = fy,
                existingDocNos = gateAndAuditRecords.value.filter { it.recordType == "SCRAP_REGISTER" }.map { it.docNo },
                padDigits = 3
            )
            val matchedItem = items.value.firstOrNull { it.itemName.equals(qtySource.itemName, ignoreCase = true) }
            val scrapRec = GateAndAuditRecord(
                recordType = "SCRAP_REGISTER",
                docNo = scrDocNo,
                entryDate = resolvedDate.ifBlank { todayStr() },
                partyName = qtySource.partyName,
                refDocNo = updatedTxn.docNo,
                itemName = qtySource.itemName,
                alloyGrade = matchedItem?.materialGrade.orEmpty(),
                qty = StoreCatalog.round3(scrapQty),
                uom = qtySource.uom.ifBlank { "NOS" },
                netWeightKg = StoreCatalog.round3(scrapQty * (matchedItem?.weightKg ?: 0.0)),
                status = "OPEN",
                remark = "Auto-logged from Store Inspection ${updatedTxn.docNo}${if (remark.isNotBlank()) " • $remark" else ""}"
            )
            repository.saveDocument("gate_and_audit_records", null, { u, m -> scrapRec.toCreateMap(u, m) })
        }

        var nextQcOverride: List<QcRecord>? = extraQcOverride
        if (syncPairedInwardQc && qtySource.txnType == "GRN") {
            val canWriteQc = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'W')
            if (canWriteQc) {
                val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                val existingQc = allQcRecords.value.firstOrNull {
                    it.qcModule.equals("INWARD_QC", ignoreCase = true) &&
                        it.refDocNo.equals(qtySource.docNo, ignoreCase = true)
                }
                val reportNo = existingQc?.reportNo?.ifBlank { null }
                    ?: FinancialYearHelper.nextFyScopedDocNo("IQC", fy, allQcRecords.value.map { it.reportNo }, 3)
                val shortTotal = StoreCatalog.round3(missedQty.coerceAtLeast(0.0))
                val rejTotal = StoreCatalog.round3((rejectedQty + scrapQty).coerceAtLeast(0.0))
                val details = com.example.data.QualityDetails(
                    grnId = qtySource.id,
                    grnType = qtySource.grnType.ifBlank { "Purchase" },
                    poNo = qtySource.poNo,
                    challanNo = qtySource.challanInvNo,
                    challanDate = qtySource.challanInvDate,
                    location = resolvedRack.ifBlank { resolvedLocation },
                    uom = qtySource.uom.ifBlank { "NOS" },
                    price = qtySource.price,
                    shortQty = shortTotal
                )
                val safeProductName = qtySource.itemName.ifBlank {
                    StoreCatalog.parseStoreLineItems(qtySource).firstOrNull()?.itemName.orEmpty()
                }.ifBlank { "GRN Item" }
                val pairedQc = QcRecord(
                    id = existingQc?.id.orEmpty(),
                    reportNo = reportNo,
                    inspectionDate = existingQc?.inspectionDate?.ifBlank { resolvedDate.ifBlank { todayStr() } } ?: resolvedDate.ifBlank { todayStr() },
                    prcNo = qtySource.prcNo,
                    batchNo = qtySource.heatBatchNo,
                    heatNo = qtySource.heatBatchNo,
                    productName = safeProductName,
                    customerName = qtySource.partyName.ifBlank { "Vendor" },
                    testCategory = "INWARD_QC",
                    testMethod = "INWARD_RECEIVING_QC",
                    standardSpec = qtySource.poNo.ifBlank { "GVPL Inward Spec" },
                    inspectedQty = qtySource.qty,
                    acceptedQty = acceptedQty,
                    rejectedQty = rejTotal,
                    inspectorName = session.value.member?.displayName ?: "QA Engineer",
                    result = when {
                        rejTotal > 0.0 && acceptedQty <= 0.0 -> "FAIL"
                        rejTotal > 0.0 || shortTotal > 0.0 -> "HOLD"
                        else -> "PASS"
                    },
                    remarks = remark.trim(),
                    qcModule = "INWARD_QC",
                    subStatus = "DONE",
                    refDocNo = qtySource.docNo,
                    partyName = qtySource.partyName.ifBlank { "Vendor" },
                    detailsJson = com.example.data.GvplQualityCatalog.serializeDetails(details)
                )
                val qcUpdates = mapOf(
                    "acceptedQty" to pairedQc.acceptedQty,
                    "rejectedQty" to pairedQc.rejectedQty,
                    "result" to pairedQc.result,
                    "remarks" to pairedQc.remarks,
                    "subStatus" to pairedQc.subStatus,
                    "detailsJson" to pairedQc.detailsJson
                )
                repository.saveDocument("qc_records", pairedQc.id.ifBlank { null }, { u, m -> pairedQc.toCreateMap(u, m) }, qcUpdates)
                    .onSuccess { qId ->
                        nextQcOverride = upsertOptimistic(allQcRecords.value, qId, pairedQc.copy(id = qId)) { it.id }
                    }
            }
        }

        val affectedItems = extractAffectedItemsFromStoreTxn(txn) + extractAffectedItemsFromStoreTxn(qtySource)
        syncItemOperationalCounters(
            storeTxnsOverride = nextTxns,
            qcRecordsOverride = nextQcOverride,
            reconcileStockItemNames = affectedItems
        )
        showMessage(
            when {
                wasCompleted && adminOverride -> "Admin Override: Updated ${updatedTxn.docNo} (Acc: ${StoreCatalog.round3(acceptedQty)})."
                wasQuarantined -> "Inward QC passed: Released +${StoreCatalog.round3(acceptedQty)} ${qtySource.uom} from QC Quarantine to ${updatedTxn.location.ifBlank { "Store" }} / ${updatedTxn.rack}"
                else -> "Verified ${updatedTxn.txnType.replace('_', ' ')} ${updatedTxn.docNo}"
            }
        )
        return true
    }

    fun seedStoreDefaults() {
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only GVPL Workspace Administrators can load GVPL Store Defaults.")
            return
        }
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
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only GVPL Admin can load GVPL Production Defaults.")
            return
        }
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
        if (!requireModuleAction("Production", 'W')) return
        if (row.itemType == "FINISH_GOODS") {
            showMessage("Cannot raise raw-material Purchase Indent for Finish Goods \"${row.itemName}\". Raise Indents on its BOM Raw Material / Semi-Finish rows in MRP or create a PRC.")
            return
        }
        if (row.netShortage <= 0.0) {
            showMessage("No net shortage for ${row.itemName} (already covered by Stock, WIP, PR, and PO).")
            return
        }
        val existingPendingIndent = allPurchaseDocs.value.firstOrNull { d ->
            d.docType == "INDENT" &&
                d.status == "PENDING" &&
                (d.itemName.equals(row.itemName.trim(), true) ||
                    GvplPurchaseCatalog.parsePurchaseLineItems(d).any { it.itemName.equals(row.itemName.trim(), true) })
        }
        if (existingPendingIndent != null) {
            showMessage("Open Purchase Indent ${existingPendingIndent.docNo} already exists for ${row.itemName}.")
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val indentNo = GvplPurchaseCatalog.nextPurchaseDocNo(
            docs = allPurchaseDocs.value,
            docType = "INDENT",
            financialYear = fy
        )
        val matchedItem = items.value.firstOrNull {
            it.itemName.equals(row.itemName.trim(), true) ||
                (row.itemCode.isNotBlank() && it.itemCode.equals(row.itemCode.trim(), true))
        }
        val gstPct = matchedItem?.gstPercent ?: 18.0
        val halfGst = kotlin.math.round((gstPct / 2.0) * 100.0) / 100.0
        val qty = StoreCatalog.round3(row.netShortage)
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
            gstPercent = gstPct,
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
                cgstPercent = halfGst,
                sgstPercent = halfGst,
                subTotal = subTotal,
                netAmount = kotlin.math.round(subTotal * (1.0 + gstPct / 100.0) * 100.0) / 100.0,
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
        val check = ProductionValidation.validatePrcRecord(
            prcNo = prc.prcNo,
            prcDate = prc.prcDate,
            targetDate = prc.targetDate,
            soDate = prc.soDate,
            productName = prc.productName,
            qty = prc.qty,
            completedQty = prc.completedQty,
            orderValue = prc.orderValue,
            status = prc.status,
            existingPrcs = allPrcs.value,
            editingId = prc.id,
            qcRecords = allQcRecords.value,
            outsourceChallans = allOutsourceChallans.value
        )
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        val firstWarning = check.warnings.firstOrNull()
        viewModelScope.launch {
            val isNew = prc.id.isBlank()
            val hydratedMaterialsJson = if (prc.requiredMaterialsJson.isNotBlank()) {
                prc.requiredMaterialsJson
            } else if (isNew) {
                ProductionCatalog.serializePrcRequiredMaterials(
                    ProductionCatalog.buildDefaultPrcMaterials(prc, items.value, bomDefinitions.value)
                )
            } else prc.requiredMaterialsJson

            val hydratedRouteJson = if (prc.processRouteJson.isNotBlank()) {
                prc.processRouteJson
            } else if (isNew) {
                ProductionCatalog.serializePrcProcessRoute(
                    ProductionCatalog.buildDefaultPrcRoute(prc, items.value, bomDefinitions.value, configMasters.value)
                )
            } else prc.processRouteJson

            val toSave = prc.copy(
                requiredMaterialsJson = hydratedMaterialsJson,
                processRouteJson = hydratedRouteJson
            )
            val updates = mapOf(
                "prcNo" to toSave.prcNo,
                "prcDate" to toSave.prcDate,
                "targetDate" to toSave.targetDate,
                "customerName" to toSave.customerName,
                "soNo" to toSave.soNo,
                "soDate" to toSave.soDate,
                "custPoNo" to toSave.custPoNo,
                "productName" to toSave.productName,
                "valveCategory" to toSave.valveCategory,
                "mfgRoute" to toSave.mfgRoute,
                "prcType" to toSave.prcType,
                "batchNo" to toSave.batchNo,
                "heatNo" to toSave.heatNo,
                "qty" to toSave.qty,
                "completedQty" to toSave.completedQty,
                "rejectedQty" to toSave.rejectedQty,
                "currentStage" to toSave.currentStage,
                "pendingQcQty" to toSave.pendingQcQty,
                "stageStockQty" to toSave.stageStockQty,
                "status" to toSave.status,
                "revisionNo" to toSave.revisionNo,
                "instruction" to toSave.instruction,
                "remark" to toSave.remark,
                "orderValue" to toSave.orderValue,
                "requiredMaterialsJson" to toSave.requiredMaterialsJson,
                "processRouteJson" to toSave.processRouteJson,
                "issuedQty" to toSave.issuedQty
            )
            repository.saveDocument("prcs", toSave.id.ifBlank { null }, { u, m -> toSave.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val nextPrcs = upsertOptimistic(allPrcs.value, savedId, toSave.copy(id = savedId)) { it.id }
                        syncItemOperationalCounters(prcsOverride = nextPrcs)
                        showMessage(
                            if (firstWarning != null) "Saved PRC ${toSave.prcNo} — Warning: $firstWarning"
                            else "Saved PRC ${toSave.prcNo}"
                        )
                    },
                    onFailure = { showMessage("PRC save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun savePrcRequiredMaterials(
        prc: PrcRecord,
        materials: List<ProductionCatalog.PrcRequiredMaterialLine>
    ) {
        if (!requireModuleAction("Production", 'M')) return
        val json = ProductionCatalog.serializePrcRequiredMaterials(materials)
        if (json.length > 24000) {
            showMessage("PRC required materials JSON is too large (${json.length} chars, max 24000). Reduce rows without saving.")
            return
        }
        val totalIssued = StoreCatalog.round3(materials.sumOf { it.issuedQty })
        savePrc(prc.copy(requiredMaterialsJson = json, issuedQty = totalIssued))
    }

    fun savePrcProcessRoute(
        prc: PrcRecord,
        steps: List<ProductionCatalog.PrcProcessStep>
    ) {
        if (!requireModuleAction("Production", 'M')) return
        val normalized = steps.mapIndexed { idx, s -> s.copy(seq = idx + 1) }
        val initialStage = normalized.firstOrNull { it.isInitial }?.processName
            ?: normalized.firstOrNull()?.processName
            ?: prc.currentStage
        val json = ProductionCatalog.serializePrcProcessRoute(normalized)
        if (json.length > 12000) {
            showMessage("PRC process route JSON is too large (${json.length} chars, max 12000). Reduce stages without saving.")
            return
        }
        savePrc(prc.copy(processRouteJson = json, currentStage = initialStage))
    }

    fun startPrcWithGate(
        prc: PrcRecord,
        materials: List<ProductionCatalog.PrcRequiredMaterialLine>,
        steps: List<ProductionCatalog.PrcProcessStep>,
        overrideReason: String = ""
    ) {
        if (!requireModuleAction("Production", 'M')) return
        val matJson = ProductionCatalog.serializePrcRequiredMaterials(materials)
        if (matJson.length > 24000) {
            showMessage("PRC required materials JSON is too large (${matJson.length} chars, max 24000). Reduce rows without saving.")
            return
        }
        val normalizedSteps = steps.mapIndexed { idx, s -> s.copy(seq = idx + 1) }
        val routeJson = ProductionCatalog.serializePrcProcessRoute(normalizedSteps)
        if (routeJson.length > 12000) {
            showMessage("PRC process route JSON is too large (${routeJson.length} chars, max 12000). Reduce stages without saving.")
            return
        }
        viewModelScope.launch {
            val initialStage = normalizedSteps.firstOrNull { it.isInitial }?.processName
                ?: normalizedSteps.firstOrNull()?.processName
                ?: prc.currentStage.ifBlank { "Cutting" }
            val totalIssued = StoreCatalog.round3(materials.sumOf { it.issuedQty })
            val stageStock = if (prc.stageStockQty > 0.0) prc.stageStockQty else prc.qty
            val updated = prc.copy(
                status = "IN_PROGRESS",
                currentStage = initialStage,
                stageStockQty = stageStock,
                requiredMaterialsJson = matJson,
                processRouteJson = routeJson,
                issuedQty = totalIssued
            )
            val updates = mapOf(
                "status" to "IN_PROGRESS",
                "currentStage" to initialStage,
                "stageStockQty" to stageStock,
                "requiredMaterialsJson" to updated.requiredMaterialsJson,
                "processRouteJson" to updated.processRouteJson,
                "issuedQty" to totalIssued
            )
            repository.saveDocument("prcs", prc.id, { u, m -> updated.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val overrideSuffix = if (overrideReason.isNotBlank()) {
                            " [Admin Override: ${overrideReason.trim()}]"
                        } else ""
                        val startLog = ProcessLogRecord(
                            prcId = savedId,
                            prcNo = prc.prcNo,
                            productName = prc.productName,
                            batchNo = prc.batchNo,
                            stageName = initialStage,
                            processFrom = initialStage,
                            nextStage = initialStage,
                            actionType = "LOG",
                            logDate = todayStr(),
                            acceptedQty = stageStock,
                            rejectedQty = 0.0,
                            pendingQty = stageStock,
                            operatorName = session.value.member?.displayName ?: "Supervisor",
                            machineName = "",
                            shiftName = "DAY SHIFT",
                            remark = "PRC Started at $initialStage (${materials.size} BOM items)$overrideSuffix"
                        )
                        repository.saveDocument("process_logs", null, { u, m -> startLog.toCreateMap(u, m) })
                        val nextPrcs = upsertOptimistic(allPrcs.value, savedId, updated) { it.id }
                        syncItemOperationalCounters(prcsOverride = nextPrcs)
                        showMessage("Started ${prc.prcNo} at stage $initialStage")
                    },
                    onFailure = { showMessage("Failed to start PRC: ${it.localizedMessage}") }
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
        stageNameOverride: String = "",
        logDate: String = todayStr()
    ) {
        if (!requireModuleAction("Production", 'W')) return
        val activeStage = stageNameOverride.ifBlank { prc.currentStage }
        val effectiveLogDate = logDate.ifBlank { todayStr() }
        val check = ProductionValidation.validateQrStageLog(
            prc = prc,
            actionType = actionType,
            stageName = activeStage,
            nextStage = nextStage,
            acceptedQty = acceptedQty,
            rejectedQty = rejectedQty,
            logDate = effectiveLogDate
        )
        if (!check.valid) {
            showMessage(check.error ?: "Invalid stage log quantity.")
            return
        }
        viewModelScope.launch {
            val counters = ProductionValidation.computeNextPrcCountersAfterStageLog(
                prc = prc,
                actionType = actionType,
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                nextStage = nextStage
            )
            val effectiveNext = counters.currentStage
            val movedTargetStage = if (actionType == "MOVEMENT" && nextStage.isNotBlank()) {
                nextStage.trim()
            } else {
                effectiveNext
            }
            val log = ProcessLogRecord(
                prcId = prc.id,
                prcNo = prc.prcNo,
                productName = prc.productName,
                batchNo = prc.batchNo,
                stageName = activeStage,
                processFrom = prc.currentStage,
                nextStage = movedTargetStage,
                actionType = actionType,
                logDate = effectiveLogDate,
                acceptedQty = ProductionValidation.roundQty(acceptedQty),
                rejectedQty = ProductionValidation.roundQty(rejectedQty),
                pendingQty = counters.pendingAfter,
                operatorName = operatorName.ifBlank { session.value.member?.displayName ?: "Operator" },
                machineName = machineName,
                shiftName = shiftName,
                reasonCode = reasonCode,
                reasonText = reasonText,
                remark = remark
            )
            val logRes = repository.saveDocument("process_logs", null, { u, m -> log.toCreateMap(u, m) })
            if (logRes.isSuccess) {
                val movedToFinal = actionType == "MOVEMENT" &&
                    ProductionValidation.norm(movedTargetStage) == "final inspection" &&
                    acceptedQty > 0.0
                val updatedPrc = prc.copy(
                    currentStage = effectiveNext,
                    completedQty = counters.completedQty,
                    rejectedQty = counters.rejectedQty,
                    pendingQcQty = counters.pendingQcQty,
                    stageStockQty = counters.stageStockQty
                )
                val prcUpdates = mapOf(
                    "currentStage" to updatedPrc.currentStage,
                    "completedQty" to updatedPrc.completedQty,
                    "rejectedQty" to updatedPrc.rejectedQty,
                    "pendingQcQty" to updatedPrc.pendingQcQty,
                    "stageStockQty" to updatedPrc.stageStockQty,
                    "status" to updatedPrc.status
                )
                repository.saveDocument("prcs", updatedPrc.id, { u, m -> updatedPrc.toCreateMap(u, m) }, prcUpdates)
                var nextQcOverride: List<QcRecord>? = null
                if (movedToFinal) {
                    val existingOpenFir = allQcRecords.value.firstOrNull {
                        it.prcNo.equals(prc.prcNo, ignoreCase = true) &&
                            (it.testCategory == "FINAL_INSPECTION" || it.qcModule == "FINAL_INSPECTION") &&
                            it.result.equals("PENDING", ignoreCase = true)
                    }
                    if (existingOpenFir != null && existingOpenFir.id.isNotBlank()) {
                        val nextInspected = ProductionValidation.roundQty(existingOpenFir.inspectedQty + acceptedQty)
                        val updatedFir = existingOpenFir.copy(inspectedQty = nextInspected)
                        repository.updateFields("qc_records", existingOpenFir.id, mapOf("inspectedQty" to nextInspected))
                        nextQcOverride = upsertOptimistic(allQcRecords.value, existingOpenFir.id, updatedFir) { it.id }
                    } else {
                        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                        val repNo = FinancialYearHelper.nextFyScopedDocNo(
                            prefix = "QC",
                            fy = fy,
                            existingDocNos = allQcRecords.value.map { it.reportNo },
                            padDigits = 3
                        )
                        val firQc = QcRecord(
                            reportNo = repNo,
                            inspectionDate = effectiveLogDate,
                            prcNo = prc.prcNo,
                            batchNo = prc.batchNo,
                            heatNo = prc.heatNo,
                            productName = prc.productName,
                            customerName = prc.customerName,
                            testCategory = "FINAL_INSPECTION",
                            testMethod = "API 598 FINAL",
                            standardSpec = "API 598 / ASME B16.34",
                            inspectedQty = ProductionValidation.roundQty(acceptedQty),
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
                }
                val nextPrcs = upsertOptimistic(allPrcs.value, updatedPrc.id, updatedPrc) { it.id }
                syncItemOperationalCounters(prcsOverride = nextPrcs, qcRecordsOverride = nextQcOverride)
                val baseMsg = "Logged $actionType for ${prc.prcNo} (${acceptedQty.toInt()} OK, ${rejectedQty.toInt()} Rej)"
                showMessage(if (check.warning != null) "$baseMsg — ${check.warning}" else baseMsg)
            } else {
                showMessage("Log failed: ${logRes.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun saveOutsourceChallan(vc: OutsourceChallanRecord) {
        if (!requireModuleAction("Production", if (vc.id.isBlank()) 'W' else 'M')) return
        val check = ProductionValidation.validateOutsourceChallan(
            challanNo = vc.challanNo,
            challanDate = vc.challanDate,
            deliveryDate = vc.deliveryDate,
            vendorName = vc.vendorName,
            lines = listOf(
                OutsourceChallanLineInput(
                    prcNo = vc.prcNo,
                    processName = vc.processName,
                    challanQty = vc.challanQty,
                    rate = vc.rate,
                    materialWeight = vc.materialWeight,
                    materialPrice = vc.materialPrice,
                    preProcessCost = vc.preProcessCost
                )
            ),
            existingChallans = allOutsourceChallans.value,
            prcs = allPrcs.value,
            editingId = vc.id
        )
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        viewModelScope.launch {
            val pending = (vc.challanQty - vc.okQty - vc.rejQty - vc.wpReturnQty).coerceAtLeast(0.0)
            val approxRate = if (vc.approxRate > 0.0) vc.approxRate else vc.challanQty * vc.rate
            val computedMatVal = (vc.challanQty * vc.materialWeight * vc.materialPrice) + approxRate + vc.preProcessCost
            val matVal = if (vc.materialValue > 0.0 && computedMatVal <= 0.0) vc.materialValue else computedMatVal
            val status = if (pending <= 0.0 && vc.challanQty > 0.0) "COMPLETED" else "PENDING"
            val scoMeta = EnterpriseUpgradeEngine.parseOutsourceScoMeta(vc)
            val cfg = appSettings.value
            val actor = _session.value.member?.displayName?.ifBlank { "Production" } ?: "Production"
            val approval = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = cfg.strictMakerCheckerEnabled,
                operatorMode = cfg.activeOperatorMode,
                actorName = actor,
                nowStamp = nowDisplayStamp()
            )
            val effectiveSco = scoMeta.copy(
                scoNo = scoMeta.scoNo.ifBlank { vc.challanNo },
                dcNo = scoMeta.dcNo.ifBlank { vc.challanNo },
                approvalState = if (status == "COMPLETED") ApprovalStateValues.COMPLETED else approval.approvalState
            )
            val governedRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
                EnterpriseUpgradeEngine.stripOutsourceScoMeta(vc.remark),
                effectiveSco
            )
            val computed = vc.copy(
                pendingQty = pending,
                approxRate = approxRate,
                materialValue = matVal,
                status = status,
                remark = governedRemark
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
        remark: String,
        inwardDate: String = todayStr()
    ) {
        if (!requireModuleAction("Production", 'W')) return
        val effectiveInwardDate = inwardDate.ifBlank { todayStr() }
        val pendingCap = if (vc.pendingQty > 0.0) vc.pendingQty else (vc.challanQty - vc.okQty - vc.rejQty - vc.wpReturnQty).coerceAtLeast(0.0)
        val err = ProductionValidation.validateReceiveJobworkInput(
            inwardDate = effectiveInwardDate,
            okQty = addOkQty,
            rejQty = addRejQty,
            wpReturnQty = addWpReturnQty,
            pendingCap = pendingCap,
            netWeightBefore = netWeightBefore,
            netWeightAfter = netWeightAfter,
            scrapWeight = scrapWeight
        )
        if (err != null) {
            showMessage(err)
            return
        }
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
                stageNameOverride = vc.processName,
                logDate = effectiveInwardDate
            )
        }
        // Auto-post recoverable Bhukki / Turning Scrap into Scrap Register (gate_and_audit_records) when scrapWeight > 0
        if (scrapWeight > 0.0) {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val scrapDocNo = FinancialYearHelper.nextFyScopedDocNo(
                "SCR",
                fy,
                gateAndAuditRecords.value.filter { it.recordType == "SCRAP_REGISTER" }.map { it.docNo },
                3
            )
            val matchedScrapItem = items.value.firstOrNull {
                it.itemName.contains("bhukki", ignoreCase = true) ||
                    (it.itemName.contains("scrap", ignoreCase = true) && it.category.contains("scrap", ignoreCase = true))
            }
            val scrapItemName = matchedScrapItem?.itemName ?: "Turning / Cutting Scrap (Bhukki)"
            val qtyKg = StoreCatalog.round3(scrapWeight)
            val scrapRate = matchedScrapItem?.price ?: 0.0
            val operatorName = session.value.member?.displayName ?: "Production"
            val scrapRec = GateAndAuditRecord(
                recordType = "SCRAP_REGISTER",
                docNo = scrapDocNo,
                entryDate = effectiveInwardDate,
                partyName = vc.vendorName,
                vehicleNo = vc.vehicleNo,
                refDocNo = vc.challanNo,
                itemName = scrapItemName,
                alloyGrade = vc.materialGrade.ifBlank { matchedScrapItem?.materialGrade?.ifBlank { "MIXED" } ?: "MIXED" },
                qty = qtyKg,
                uom = "KG",
                grossWeightKg = qtyKg,
                tareWeightKg = 0.0,
                netWeightKg = qtyKg,
                ratePerUnit = scrapRate,
                totalValue = StoreCatalog.round3(qtyKg * scrapRate),
                approvalStatus = "NA",
                approvedBy = operatorName,
                status = "OPEN",
                remark = "Bhukki / Recoverable Scrap from ${vc.challanNo} (${vc.prcNo} • ${vc.processName}); Process Loss: ${StoreCatalog.round3(processLost)} kg"
            )
            viewModelScope.launch {
                repository.saveDocument("gate_and_audit_records", null, { u, m -> scrapRec.toCreateMap(u, m) })
                    .onFailure { showMessage("Jobwork received, but Bhukki Scrap log skipped: ${it.localizedMessage}") }
            }
        }
        // Strict Job-Work QC Gate: auto-queue received outsourced parts into Vendor Inspection QC
        if (addOkQty > 0.0) {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val vqcNo = FinancialYearHelper.nextFyScopedDocNo("VQC", fy, allQcRecords.value.map { it.reportNo }, 3)
            saveQcRecord(
                QcRecord(
                    reportNo = vqcNo,
                    inspectionDate = effectiveInwardDate,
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

    fun transferOutsourceJobworkV2v(
        vc: OutsourceChallanRecord,
        transferQty: Double,
        rejQty: Double,
        wpReturnQty: Double,
        toVendorName: String,
        nextProcess: String,
        expectedReturnDate: String,
        nextRate: Double,
        netWeightBefore: Double,
        scrapWeight: Double,
        processLost: Double,
        netWeightAfter: Double,
        remark: String,
        transferDate: String = todayStr()
    ) {
        if (!requireModuleAction("Production", 'W')) return
        val destVendor = toVendorName.trim()
        if (destVendor.isBlank()) {
            showMessage("Select target Vendor B for direct V2V transfer.")
            return
        }
        if (destVendor.equals(vc.vendorName.trim(), ignoreCase = true)) {
            showMessage("Target Vendor B must be different from current Vendor A.")
            return
        }
        if (transferQty <= 0.0) {
            showMessage("Transfer OK Qty must be greater than 0.")
            return
        }
        val effectiveDate = transferDate.ifBlank { todayStr() }
        val pendingCap = if (vc.pendingQty > 0.0) vc.pendingQty else (vc.challanQty - vc.okQty - vc.rejQty - vc.wpReturnQty).coerceAtLeast(0.0)
        val err = ProductionValidation.validateReceiveJobworkInput(
            inwardDate = effectiveDate,
            okQty = transferQty,
            rejQty = rejQty,
            wpReturnQty = wpReturnQty,
            pendingCap = pendingCap,
            netWeightBefore = netWeightBefore,
            netWeightAfter = netWeightAfter,
            scrapWeight = scrapWeight
        )
        if (err != null) {
            showMessage(err)
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val newChallanNo = ProductionCatalog.nextOutsourceChallanNumber(allOutsourceChallans.value, fy)
        val child = V2vTransferEngine.buildChildChallan(
            parentChallan = vc,
            newChallanNo = newChallanNo,
            transferDate = effectiveDate,
            toVendorName = destVendor,
            nextProcessName = nextProcess.ifBlank { vc.processName },
            transferQty = transferQty,
            expectedReturnDate = expectedReturnDate,
            nextRate = nextRate,
            remark = remark.ifBlank { "Direct V2V transfer from ${vc.vendorName} (${vc.challanNo})" }
        )
        val calc = V2vTransferEngine.computeCarriedMaterialValue(vc, transferQty)
        val totalOk = vc.okQty + transferQty
        val totalRej = vc.rejQty + rejQty
        val totalWp = vc.wpReturnQty + wpReturnQty
        val nextPending = (vc.challanQty - totalOk - totalRej - totalWp).coerceAtLeast(0.0)
        val nextStatus = if (nextPending <= 0.0) "COMPLETED" else "PENDING"

        viewModelScope.launch {
            repository.saveDocument("outsource_challans", null, { u, m -> child.toCreateMap(u, m) })
                .onSuccess { createdId ->
                    val updatedParent = vc.copy(
                        okQty = totalOk,
                        rejQty = totalRej,
                        wpReturnQty = totalWp,
                        pendingQty = nextPending,
                        nextProcess = nextProcess.ifBlank { vc.nextProcess },
                        nextProcessQty = totalOk,
                        netWeightBefore = netWeightBefore,
                        scrapWeight = scrapWeight,
                        processLost = processLost,
                        netWeightAfter = netWeightAfter,
                        nextChallanId = createdId,
                        nextChallanNo = newChallanNo,
                        carriedMaterialValue = calc.carriedMaterialValue,
                        status = nextStatus,
                        remark = remark.ifBlank { vc.remark }
                    )
                    saveOutsourceChallan(updatedParent)
                    val linkedPrc = allPrcs.value.firstOrNull { it.prcNo.equals(vc.prcNo, ignoreCase = true) }
                    if (linkedPrc != null) {
                        recordStageLogAndAdvance(
                            prc = linkedPrc,
                            actionType = "MOVEMENT",
                            acceptedQty = transferQty,
                            rejectedQty = rejQty,
                            nextStage = nextProcess.ifBlank { linkedPrc.currentStage },
                            operatorName = "$destVendor (V2V)",
                            machineName = "Outsource V2V",
                            remark = "V2V transfer ${vc.challanNo} -> $newChallanNo (${vc.vendorName} -> $destVendor)",
                            stageNameOverride = vc.processName,
                            logDate = effectiveDate
                        )
                    }
                    showMessage("Direct V2V transfer created: $newChallanNo ($destVendor)")
                }
                .onFailure {
                    showMessage("V2V transfer failed: ${it.localizedMessage}")
                }
        }
    }

    fun saveQcRecord(qc: QcRecord) {
        val mod = GvplQualityCatalog.effectiveModule(qc)
        val qcAction = if (qc.id.isBlank()) 'W' else 'M'
        val canProdQueue = qc.id.isBlank() &&
            (mod == "FINAL_INSPECTION" || mod == "VENDOR_INSPECTION") &&
            (GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'W') ||
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'M'))
        val canStoreInward = mod == "INWARD_QC" &&
            (GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'W') ||
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'M'))
        if (!canProdQueue && !canStoreInward && !requireModuleAction("Quality & NDT", qcAction)) return
        val det = GvplQualityCatalog.parseDetails(qc.detailsJson)
        val validation = when (mod) {
            "GAUGE_STOCK" -> QualityValidation.validateGaugeStockRecord(
                gaugeCode = det.gaugeCode.ifBlank { qc.refDocNo },
                productName = qc.productName,
                subStatus = qc.subStatus,
                frequencyMonths = det.frequencyMonths,
                calDate = det.calDate,
                dueDate = det.dueDate,
                existingGauges = allQcRecords.value,
                editingId = qc.id
            )
            "TP_QC" -> QualityValidation.validateTpQcRecord(
                reportNo = qc.reportNo,
                inspectionDate = qc.inspectionDate,
                productName = qc.productName,
                agencyName = qc.partyName.ifBlank { det.agencyName },
                challanNo = det.challanNo.ifBlank { qc.refDocNo },
                samplingQty = qc.samplingQty,
                acceptedQty = if (qc.subStatus.equals("COMPLETED", true)) qc.acceptedQty else null,
                rejectedQty = if (qc.subStatus.equals("COMPLETED", true)) qc.rejectedQty else null,
                existingQcRecords = allQcRecords.value,
                editingId = qc.id
            )
            "SAR", "IPR" -> QualityValidation.validateSarIprRecord(
                reportNo = qc.reportNo,
                inspectionDate = qc.inspectionDate,
                productName = qc.productName,
                prcNo = qc.prcNo.ifBlank { qc.refDocNo },
                processName = qc.processName,
                samplingQty = qc.samplingQty,
                acceptedQty = qc.acceptedQty,
                rejectedQty = qc.rejectedQty,
                existingQcRecords = allQcRecords.value,
                editingId = qc.id
            )
            "VENDOR_INSPECTION" -> if (qc.subStatus.equals("COMPLETED", true)) {
                QualityValidation.validateVendorInspectionRecord(
                    reportNo = qc.reportNo,
                    inspectionDate = qc.inspectionDate,
                    challanQty = qc.inspectedQty,
                    samplingQty = qc.samplingQty,
                    acceptedQty = qc.acceptedQty,
                    rejectedQty = qc.rejectedQty,
                    existingQcRecords = allQcRecords.value,
                    editingId = qc.id
                )
            } else null
            "PDI" -> QualityValidation.validatePdiRecord(
                reportNo = qc.reportNo,
                inspectionDate = qc.inspectionDate,
                lotNo = qc.batchNo.ifBlank { det.lotNo.ifBlank { qc.refDocNo } },
                inspectedQty = qc.inspectedQty,
                acceptedQty = qc.acceptedQty,
                rejectedQty = qc.rejectedQty,
                existingQcRecords = allQcRecords.value,
                editingId = qc.id
            )
            "HYDRO_NDT" -> {
                val matchedPrc = if (qc.prcNo.isNotBlank()) {
                    allPrcs.value.firstOrNull { it.prcNo.equals(qc.prcNo.trim(), ignoreCase = true) }
                } else null
                val alreadyAccepted = if (matchedPrc != null) {
                    allQcRecords.value
                        .filter {
                            it.id != qc.id &&
                                it.prcNo.equals(matchedPrc.prcNo, ignoreCase = true) &&
                                it.testCategory.equals(qc.testCategory, ignoreCase = true)
                        }
                        .sumOf { it.acceptedQty.coerceAtLeast(0.0) }
                } else 0.0
                QualityValidation.validateHydroNdtRecord(
                    reportNo = qc.reportNo,
                    inspectionDate = qc.inspectionDate,
                    productName = qc.productName,
                    testCategory = qc.testCategory,
                    shellPressureBar = qc.shellPressureBar,
                    seatPressureBar = qc.seatPressureBar,
                    pneumaticPressureBar = qc.pneumaticPressureBar,
                    holdTimeSec = qc.holdTimeSec,
                    inspectedQty = qc.inspectedQty,
                    acceptedQty = qc.acceptedQty,
                    rejectedQty = qc.rejectedQty,
                    existingQcRecords = allQcRecords.value,
                    editingId = qc.id,
                    prcQty = matchedPrc?.qty,
                    alreadyAcceptedQty = alreadyAccepted
                )
            }
            "FINAL_INSPECTION" -> {
                val errs = mutableListOf<String>()
                if (qc.reportNo.isBlank()) errs += "FIR Lot No. is required."
                if (qc.inspectedQty <= 0.0) errs += "Lot Qty must be greater than 0."
                if (qc.id.isBlank()) {
                    val gate = QualityValidation.evaluateFinalQcGaugeGate(allQcRecords.value, qaComplianceRecords.value)
                    if (!gate.allowed && !gate.reason.isNullOrBlank()) errs += gate.reason
                }
                if (errs.isNotEmpty()) com.example.data.QualityValidationResult(false, errs) else null
            }
            else -> null
        }
        if (validation != null && !validation.valid) {
            showMessage(validation.errors.first())
            return
        }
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
                "detailsJson" to qc.detailsJson,
                "reportImageThumb" to qc.reportImageThumb,
                "photoProofDataUrl" to qc.photoProofDataUrl,
                "photoCaption" to qc.photoCaption.trim().take(200),
                "consequenceApplied" to qc.consequenceApplied
            )
            repository.saveDocument("qc_records", qc.id.ifBlank { null }, { u, m -> qc.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val savedQc = qc.copy(id = savedId)
                        val nextQc = upsertOptimistic(allQcRecords.value, savedId, savedQc) { it.id }
                        syncItemOperationalCounters(qcRecordsOverride = nextQc)
                        showMessage("Saved Quality Record ${qc.reportNo} (${qc.result})")
                        if (mod == "GAUGE_STOCK") {
                            runCatching { syncGaugeMaintenancePlan(source = "GAUGE", gaugeRecord = savedQc) }
                        }
                    },
                    onFailure = { showMessage("Quality save failed: ${it.localizedMessage}") }
                )
        }
    }

    private suspend fun executeRejectionDownstream(
        qc: QcRecord,
        sourceType: String,
        sourceDocId: String,
        partyNameHint: String
    ): Pair<String, List<PrcRecord>?> {
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val today = qc.inspectionDate.ifBlank { todayStr() }
        val matchedItem = items.value.firstOrNull { it.itemName.equals(qc.productName.trim(), true) }
        val decisionNorm = qc.decision.trim().lowercase()
        var nextPrcsOverride: List<PrcRecord>? = null

        when {
            decisionNorm.startsWith("accept") -> {
                val prcRef = qc.prcNo.ifBlank { if (sourceType == "MANUFACTURING") qc.refDocNo else "" }
                val matchedPrc = allPrcs.value.firstOrNull { it.prcNo.equals(prcRef.trim(), true) }
                val canWriteProd = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'W')
                val hasAcceptLog = allProcessLogs.value.any {
                    it.actionType == "ACCEPT" && qc.reportNo.isNotBlank() && it.remark.contains(qc.reportNo, ignoreCase = true)
                }
                if (hasAcceptLog) {
                    return "ACCEPT_ALREADY_APPLIED" to null
                }
                if (prcRef.isNotBlank() && !canWriteProd) {
                    return "FAILED:Production write access required to restore ${prcRef.trim()}" to null
                }
                if (prcRef.isNotBlank() && canWriteProd) {
                    val acceptStage = qc.processName.ifBlank { matchedPrc?.currentStage ?: "Quality Deviation" }
                    val log = ProcessLogRecord(
                        prcId = matchedPrc?.id.orEmpty(),
                        prcNo = prcRef.trim(),
                        productName = qc.productName.trim(),
                        batchNo = matchedPrc?.batchNo.orEmpty(),
                        stageName = acceptStage,
                        processFrom = "Rejection Review",
                        nextStage = acceptStage,
                        actionType = "ACCEPT",
                        logDate = today,
                        acceptedQty = qc.inspectedQty,
                        rejectedQty = 0.0,
                        pendingQty = StoreCatalog.round3((matchedPrc?.stageStockQty ?: 0.0) + qc.inspectedQty),
                        operatorName = qc.operatorName.ifBlank { qc.inspectorName },
                        machineName = qc.machineName,
                        remark = "Accepted under deviation via ${qc.reportNo}: ${qc.remarks}".take(390)
                    )
                    val logRes = repository.saveDocument("process_logs", null, { u, m -> log.toCreateMap(u, m) })
                    if (logRes.isFailure) {
                        return "FAILED:Process log failed (${logRes.exceptionOrNull()?.localizedMessage ?: "error"})" to null
                    }
                    if (matchedPrc != null) {
                        val updatedPrc = matchedPrc.copy(
                            stageStockQty = StoreCatalog.round3(matchedPrc.stageStockQty + qc.inspectedQty),
                            rejectedQty = StoreCatalog.round3((matchedPrc.rejectedQty - qc.inspectedQty).coerceAtLeast(0.0))
                        )
                        val prcRes = repository.saveDocument(
                            "prcs",
                            updatedPrc.id,
                            { u, m -> updatedPrc.toCreateMap(u, m) },
                            mapOf("stageStockQty" to updatedPrc.stageStockQty, "rejectedQty" to updatedPrc.rejectedQty)
                        )
                        if (prcRes.isFailure) {
                            return "FAILED:PRC restore failed (${prcRes.exceptionOrNull()?.localizedMessage ?: "error"})" to null
                        }
                        nextPrcsOverride = upsertOptimistic(allPrcs.value, updatedPrc.id, updatedPrc) { it.id }
                    }
                    return "${qc.reportNo} accepted under deviation & restored to ${prcRef.trim()}" to nextPrcsOverride
                }
            }
            decisionNorm.contains("rework") -> {
                val hasReworkPrc = allPrcs.value.any {
                    it.prcType == "REWORK" && qc.reportNo.isNotBlank() && it.instruction.contains(qc.reportNo, ignoreCase = true)
                }
                if (hasReworkPrc) return "REWORK_ALREADY_CREATED" to null
                val canWriteProd = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'W')
                if (!canWriteProd) {
                    return "FAILED:Production write access required to spawn Rework PRC" to null
                }
                val parentPrc = allPrcs.value.firstOrNull {
                    it.prcNo.equals(qc.prcNo.ifBlank { qc.refDocNo }.trim(), true)
                }
                val rwPrcNo = ProductionCatalog.nextPrcNumber(allPrcs.value, fy)
                val vCat = parentPrc?.valveCategory?.takeIf { it == "FORGED" || it == "CAST" }
                    ?: if (matchedItem?.category?.contains("CAST", true) == true) "CAST" else "FORGED"
                val rwStage = qc.processName.ifBlank { parentPrc?.currentStage ?: "Cutting" }
                val baseRw = PrcRecord(
                    prcNo = rwPrcNo,
                    prcDate = today,
                    targetDate = today,
                    customerName = parentPrc?.customerName?.ifBlank { partyNameHint.ifBlank { "GVPL Internal Rework" } }
                        ?: partyNameHint.ifBlank { "GVPL Internal Rework" },
                    soNo = parentPrc?.soNo.orEmpty(),
                    soDate = parentPrc?.soDate.orEmpty(),
                    custPoNo = parentPrc?.custPoNo.orEmpty(),
                    productName = qc.productName.trim(),
                    valveCategory = vCat,
                    mfgRoute = "REWORK",
                    prcType = "REWORK",
                    batchNo = qc.batchNo.ifBlank { "RW-${rwPrcNo.substringAfterLast('/')}" },
                    qty = qc.inspectedQty,
                    currentStage = rwStage,
                    stageStockQty = qc.inspectedQty,
                    status = "PLANNING",
                    instruction = "Rework PRC from Rejection Review ${qc.reportNo} (Ref ${qc.refDocNo})".take(480),
                    remark = qc.remarks.trim().take(480)
                )
                val hydratedRw = baseRw.copy(
                    requiredMaterialsJson = ProductionCatalog.serializePrcRequiredMaterials(
                        ProductionCatalog.buildDefaultPrcMaterials(baseRw, items.value, bomDefinitions.value)
                    ),
                    processRouteJson = ProductionCatalog.serializePrcProcessRoute(
                        ProductionCatalog.buildDefaultPrcRoute(baseRw, items.value, bomDefinitions.value, configMasters.value)
                    )
                )
                repository.saveDocument("prcs", null, { u, m -> hydratedRw.toCreateMap(u, m) }).fold(
                    onSuccess = { rwId ->
                        nextPrcsOverride = upsertOptimistic(allPrcs.value, rwId, hydratedRw.copy(id = rwId)) { it.id }
                        return "${qc.reportNo} saved & spawned Rework PRC $rwPrcNo" to nextPrcsOverride
                    },
                    onFailure = {
                        return "FAILED:Rework PRC failed (${it.localizedMessage ?: "error"})" to null
                    }
                )
            }
            decisionNorm.contains("scrap") -> {
                val canScrap = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Packing & Dispatch", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Purchase", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'M')
                val refCheck = qc.refDocNo.ifBlank { qc.reportNo }
                val hasExistingScrap = qc.reportNo.isNotBlank() && gateAndAuditRecords.value.any {
                    it.recordType == "SCRAP_REGISTER" &&
                        (it.refDocNo.trim().equals(qc.reportNo.trim(), ignoreCase = true) ||
                            it.remark.contains(qc.reportNo, ignoreCase = true))
                }
                if (hasExistingScrap) {
                    return "${qc.reportNo} saved (Scrap already logged for ${qc.reportNo})" to null
                }
                if (!canScrap) {
                    return "FAILED:Store, Quality, or Production write permission required for Scrap Register" to null
                }
                val scrDocNo = FinancialYearHelper.nextFyScopedDocNo("SCR", fy, gateAndAuditRecords.value.map { it.docNo }, 3)
                val unitWt = matchedItem?.weightKg ?: 0.0
                val scrapRec = GateAndAuditRecord(
                    recordType = "SCRAP_REGISTER",
                    docNo = scrDocNo,
                    entryDate = today,
                    refDocNo = refCheck,
                    itemName = qc.productName.trim(),
                    alloyGrade = matchedItem?.materialGrade.orEmpty(),
                    qty = qc.inspectedQty,
                    uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                    netWeightKg = StoreCatalog.round3(unitWt * qc.inspectedQty),
                    approvalStatus = "NA",
                    status = "OPEN",
                    remark = "Auto-Scrap from Rejection Review ${qc.reportNo} ($sourceType): ${qc.remarks}".take(490)
                )
                repository.saveDocument("gate_and_audit_records", null, { u, m -> scrapRec.toCreateMap(u, m) }).fold(
                    onSuccess = { return "${qc.reportNo} saved & logged to Scrap Register $scrDocNo" to null },
                    onFailure = { return "FAILED:Scrap log failed (${it.localizedMessage ?: "error"})" to null }
                )
            }
            decisionNorm.contains("return") -> {
                val hasReturnChallan = allStoreTxns.value.any {
                    it.txnType == "OUT_CHALLAN" && qc.reportNo.isNotBlank() && it.remark.contains(qc.reportNo, ignoreCase = true)
                }
                if (hasReturnChallan) return "${qc.reportNo} saved (Vendor Return Challan already exists)" to null
                val canStore = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'M')
                if (!canStore) {
                    return "FAILED:Store or Quality write access required to create Out Challan" to null
                }
                val chNo = StoreCatalog.nextStoreDocNo(allStoreTxns.value, "OUT_CHALLAN", fy)
                val linkedGrn = allStoreTxns.value.firstOrNull {
                    (sourceDocId.isNotBlank() && it.id == sourceDocId) || it.docNo.equals(qc.refDocNo.trim(), true)
                }
                val vendor = qc.partyName.ifBlank { partyNameHint }.ifBlank { linkedGrn?.partyName.orEmpty() }.ifBlank { "Vendor Return" }
                val lineJson = StoreCatalog.serializeStoreLineItems(
                    listOf(
                        StoreLineItem(
                            itemName = qc.productName.trim(),
                            uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                            qty = qc.inspectedQty,
                            price = matchedItem?.price ?: 0.0,
                            heatBatchNo = linkedGrn?.heatBatchNo.orEmpty(),
                            remark = "Rejection Return (${qc.reportNo})"
                        )
                    )
                )
                val outTxn = StoreTxnRecord(
                    txnType = "OUT_CHALLAN",
                    docNo = chNo,
                    txnDate = today,
                    partyName = vendor,
                    poNo = linkedGrn?.poNo?.ifBlank { qc.refDocNo } ?: qc.refDocNo,
                    itemName = qc.productName.trim(),
                    itemCategory = matchedItem?.category.orEmpty(),
                    uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                    heatBatchNo = linkedGrn?.heatBatchNo.orEmpty(),
                    qty = qc.inspectedQty,
                    returnable = true,
                    status = "PENDING",
                    lineItemsText = lineJson,
                    remark = "Return to Vendor from Rejection Review ${qc.reportNo}: ${qc.remarks}".take(390)
                )
                repository.saveDocument("store_transactions", null, { u, m -> outTxn.toCreateMap(u, m) }).fold(
                    onSuccess = { return "${qc.reportNo} saved & created Vendor Return Challan $chNo" to null },
                    onFailure = { return "FAILED:Return Challan failed (${it.localizedMessage ?: "error"})" to null }
                )
            }
        }
        return "Saved ${qc.reportNo}" to null
    }

    fun saveRejectionReviewWithConsequence(
        qc: QcRecord,
        sourceType: String,
        sourceDocId: String = "",
        partyNameHint: String = "",
        adminOverride: Boolean = false
    ) {
        if (adminOverride && !_session.value.isAdmin) {
            showMessage("Only Workspace Admin can override completed Rejection Reviews.")
            return
        }
        if (!requireModuleAction("Quality & NDT", if (qc.id.isBlank() && !adminOverride) 'W' else 'M')) return
        val existingMatch = allQcRecords.value.firstOrNull { existing ->
            GvplQualityCatalog.effectiveModule(existing) == "REJECTION_REVIEW" && (
                (qc.id.isNotBlank() && existing.id == qc.id) ||
                    (qc.reportNo.isNotBlank() && existing.reportNo.equals(qc.reportNo, ignoreCase = true))
                )
        }
        val alreadyReviewed = existingMatch != null
        if (alreadyReviewed && !adminOverride) {
            showMessage("Rejection Review ${qc.reportNo} is already completed and locked. Use Retry Action only if downstream consequences failed.")
            return
        }
        val editId = existingMatch?.id ?: qc.id
        val maxAvailable = if (sourceDocId.isNotBlank()) {
            val origQty = when (sourceType.uppercase()) {
                "MANUFACTURING" -> allProcessLogs.value.firstOrNull { it.id == sourceDocId }?.rejectedQty ?: 0.0
                "GRN" -> allStoreTxns.value.firstOrNull { it.id == sourceDocId }?.rejectedQty ?: 0.0
                "MANUAL" -> allStoreTxns.value.firstOrNull { it.id == sourceDocId }?.qty ?: 0.0
                else -> 0.0
            }
            if (origQty > 0.0) {
                val alreadyRev = QualityValidation.computeReviewedQtyForSource(
                    sourceDocId = sourceDocId,
                    sourceType = sourceType,
                    refDocNo = qc.refDocNo,
                    reviewedRecords = allQcRecords.value,
                    excludeReviewId = editId
                )
                QualityValidation.roundQty((origQty - alreadyRev).coerceAtLeast(0.0))
            } else 0.0
        } else 0.0
        val rejCheck = QualityValidation.validateRejectionReview(
            reportNo = qc.reportNo,
            reviewDate = qc.inspectionDate,
            productName = qc.productName,
            decision = qc.decision,
            reviewQty = qc.inspectedQty,
            maxAvailableQty = maxAvailable,
            existingReviews = allQcRecords.value,
            editingId = editId
        )
        if (!rejCheck.valid) {
            showMessage(rejCheck.errors.first())
            return
        }
        viewModelScope.launch {
            val targetDocId = editId.ifBlank { null }
            val preserveAlreadyApplied = adminOverride && existingMatch?.consequenceApplied == true
            val recordToSave = qc.copy(
                id = targetDocId.orEmpty(),
                subStatus = "REVIEWED",
                consequenceApplied = preserveAlreadyApplied
            )
            val updates = mapOf(
                "prcNo" to recordToSave.prcNo,
                "refDocNo" to recordToSave.refDocNo,
                "partyName" to recordToSave.partyName,
                "productName" to recordToSave.productName,
                "inspectedQty" to recordToSave.inspectedQty,
                "acceptedQty" to recordToSave.acceptedQty,
                "rejectedQty" to recordToSave.rejectedQty,
                "result" to recordToSave.result,
                "decision" to recordToSave.decision,
                "processName" to recordToSave.processName,
                "machineName" to recordToSave.machineName,
                "operatorName" to recordToSave.operatorName,
                "remarks" to recordToSave.remarks,
                "subStatus" to recordToSave.subStatus,
                "detailsJson" to recordToSave.detailsJson,
                "consequenceApplied" to recordToSave.consequenceApplied
            )
            val res = repository.saveDocument("qc_records", targetDocId, { u, m -> recordToSave.toCreateMap(u, m) }, if (targetDocId != null) updates else emptyMap())
            if (res.isFailure) {
                showMessage("Rejection Review save failed: ${res.exceptionOrNull()?.localizedMessage}")
                return@launch
            }
            val savedId = res.getOrNull().orEmpty()
            var nextQc = upsertOptimistic(allQcRecords.value, savedId, recordToSave.copy(id = savedId)) { it.id }

            if (preserveAlreadyApplied) {
                syncItemOperationalCounters(qcRecordsOverride = nextQc)
                val ovMsg = "Admin Override: Updated Rejection Review ${recordToSave.reportNo} (${recordToSave.decision}) without duplicating downstream entry."
                showMessage(ovMsg)
                repository.recordAuditLog("Quality & NDT", "ADMIN_OVERRIDE", recordToSave.reportNo, ovMsg)
                return@launch
            }

            val (actionNote, nextPrcsOverride) = executeRejectionDownstream(
                qc = recordToSave.copy(id = savedId),
                sourceType = sourceType,
                sourceDocId = sourceDocId,
                partyNameHint = partyNameHint
            )
            if (actionNote.startsWith("FAILED:")) {
                val reason = actionNote.removePrefix("FAILED:")
                repository.updateFields("qc_records", savedId, mapOf("subStatus" to "PARTIAL_PENDING", "consequenceApplied" to false))
                nextQc = upsertOptimistic(nextQc, savedId, recordToSave.copy(id = savedId, subStatus = "PARTIAL_PENDING", consequenceApplied = false)) { it.id }
                syncItemOperationalCounters(qcRecordsOverride = nextQc)
                val warnMsg = "${recordToSave.reportNo} saved, but $reason. Tap Retry Downstream in Reviewed list."
                showMessage(warnMsg)
                repository.recordAuditLog("Quality & NDT", if (adminOverride) "ADMIN_OVERRIDE" else "UPDATE", recordToSave.reportNo, warnMsg)
            } else {
                repository.updateFields("qc_records", savedId, mapOf("consequenceApplied" to true))
                nextQc = upsertOptimistic(nextQc, savedId, recordToSave.copy(id = savedId, consequenceApplied = true)) { it.id }
                syncItemOperationalCounters(prcsOverride = nextPrcsOverride, qcRecordsOverride = nextQc)
                showMessage(actionNote)
                repository.recordAuditLog(
                    "Quality & NDT",
                    if (adminOverride) "ADMIN_OVERRIDE" else "CREATE",
                    recordToSave.reportNo,
                    if (adminOverride) "Admin override completed: $actionNote" else actionNote
                )
            }
        }
    }

    fun retryRejectionReviewConsequence(qc: QcRecord) {
        val currentUid = _session.value.member?.uid.orEmpty()
        val isCreatorWithWrite = currentUid.isNotBlank() &&
            qc.createdBy == currentUid &&
            canCurrentUserWrite("Quality & NDT")
        if (!canCurrentUserModify("Quality & NDT") && !isCreatorWithWrite) {
            showMessage("Read-Only / Access Denied: Quality Modify or creator Write access required.")
            return
        }
        if (qc.id.isBlank()) return
        if (qc.consequenceApplied) {
            showMessage("Downstream consequences are already applied and locked for ${qc.reportNo}.")
            return
        }
        val det = com.example.data.GvplQualityCatalog.parseDetails(qc.detailsJson)
        viewModelScope.launch {
            val (note, nextPrcsOverride) = executeRejectionDownstream(
                qc = qc,
                sourceType = det.sourceType.ifBlank { qc.testMethod.ifBlank { "MANUAL" } },
                sourceDocId = det.sourceDocId,
                partyNameHint = qc.partyName
            )
            if (note.startsWith("FAILED:")) {
                showMessage("Retry failed: ${note.removePrefix("FAILED:")}")
            } else {
                repository.updateFields("qc_records", qc.id, mapOf("subStatus" to "REVIEWED", "consequenceApplied" to true))
                val nextQc = upsertOptimistic(allQcRecords.value, qc.id, qc.copy(subStatus = "REVIEWED", consequenceApplied = true)) { it.id }
                syncItemOperationalCounters(prcsOverride = nextPrcsOverride, qcRecordsOverride = nextQc)
                val cleanMsg = if (note == "ACCEPT_ALREADY_APPLIED" || note == "REWORK_ALREADY_CREATED") {
                    "${qc.reportNo} downstream link verified and marked REVIEWED."
                } else note
                showMessage(cleanMsg)
                repository.recordAuditLog("Quality & NDT", "UPDATE", qc.reportNo, "Retried downstream rejection action: $cleanMsg")
            }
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
        remark: String,
        adminOverride: Boolean = false,
        extraDetails: com.example.data.QualityDetails? = null,
        cmmMeta: com.example.data.CmmDimensionalCheckMeta? = null
    ) {
        if (adminOverride && !_session.value.isAdmin) {
            showMessage("Only Workspace Admin can override completed Inward QC.")
            return
        }
        if (!requireModuleAction("Quality & NDT", if (adminOverride) 'M' else 'W')) return
        val liveGrn = allStoreTxns.value.firstOrNull { it.id == grn.id } ?: grn
        val check = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("OK Qty" to okQty, "Reject Qty" to rejectQty, "Short Qty" to shortQty),
            expectedQty = liveGrn.qty,
            expectedLabel = "GRN Received Qty"
        )
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        val existingQc = allQcRecords.value.firstOrNull {
            it.qcModule.equals("INWARD_QC", ignoreCase = true) &&
                it.refDocNo.equals(liveGrn.docNo, ignoreCase = true)
        }
        val alreadyDoneQc = existingQc != null ||
            liveGrn.status.equals("VERIFIED", ignoreCase = true) ||
            liveGrn.status.equals("COMPLETED", ignoreCase = true)
        if (alreadyDoneQc && !(adminOverride && _session.value.isAdmin)) {
            showMessage("Inward QC for GRN ${liveGrn.docNo} is already completed (locked).")
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val reportNo = existingQc?.reportNo?.ifBlank { null }
            ?: FinancialYearHelper.nextFyScopedDocNo("IQC", fy, allQcRecords.value.map { it.reportNo }, 3)
        val details = com.example.data.QualityDetails(
            grnId = liveGrn.id,
            grnType = liveGrn.grnType.ifBlank { "Purchase" },
            poNo = liveGrn.poNo,
            challanNo = liveGrn.challanInvNo,
            challanDate = liveGrn.challanInvDate,
            location = location.ifBlank { liveGrn.rack.ifBlank { liveGrn.location } },
            uom = liveGrn.uom.ifBlank { "NOS" },
            price = liveGrn.price,
            shortQty = shortQty,
            componentRole = extraDetails?.componentRole.orEmpty(),
            foundryName = extraDetails?.foundryName.orEmpty(),
            materialGrade = extraDetails?.materialGrade.orEmpty(),
            mtcType = extraDetails?.mtcType.orEmpty(),
            mtcVerified = extraDetails?.mtcVerified ?: false,
            chemSpec = extraDetails?.chemSpec.orEmpty(),
            tensileMpa = extraDetails?.tensileMpa.orEmpty(),
            yieldMpa = extraDetails?.yieldMpa.orEmpty(),
            elongationPct = extraDetails?.elongationPct.orEmpty(),
            hardnessBhn = extraDetails?.hardnessBhn.orEmpty(),
            charpyJoules = extraDetails?.charpyJoules.orEmpty(),
            ibrFormRef = extraDetails?.ibrFormRef.orEmpty(),
            ibrStampVerified = extraDetails?.ibrStampVerified ?: false,
            inspectionAgency = extraDetails?.inspectionAgency.orEmpty(),
            adminOverrideReason = extraDetails?.adminOverrideReason.orEmpty()
        )
        val baseDetJson = com.example.data.GvplQualityCatalog.serializeDetails(details)
        val finalDetJson = if (cmmMeta != null) EnterpriseUpgradeEngine.mergeCmmCheckMeta(baseDetJson, cmmMeta) else baseDetJson
        val safeProductName = liveGrn.itemName.ifBlank {
            StoreCatalog.parseStoreLineItems(liveGrn).firstOrNull()?.itemName.orEmpty()
        }.ifBlank { "GRN Item" }
        val safePartyName = liveGrn.partyName.ifBlank { "Vendor" }
        val qcRecord = QcRecord(
            id = existingQc?.id.orEmpty(),
            reportNo = reportNo,
            inspectionDate = existingQc?.inspectionDate?.ifBlank { todayStr() } ?: todayStr(),
            prcNo = liveGrn.prcNo,
            batchNo = liveGrn.heatBatchNo,
            heatNo = liveGrn.heatBatchNo,
            productName = safeProductName,
            customerName = safePartyName,
            testCategory = "INWARD_QC",
            testMethod = "INWARD_RECEIVING_QC",
            standardSpec = liveGrn.poNo.ifBlank { "GVPL Inward Spec" },
            inspectedQty = liveGrn.qty,
            acceptedQty = okQty,
            rejectedQty = rejectQty,
            inspectorName = session.value.member?.displayName ?: "QA Engineer",
            result = when {
                (rejectQty > 0.0 || cmmMeta?.tolerancePass == false) && okQty <= 0.0 -> "FAIL"
                rejectQty > 0.0 || shortQty > 0.0 || cmmMeta?.tolerancePass == false -> "HOLD"
                else -> "PASS"
            },
            remarks = remark.trim(),
            qcModule = "INWARD_QC",
            subStatus = "DONE",
            refDocNo = liveGrn.docNo,
            partyName = safePartyName,
            detailsJson = finalDetJson
        )
        viewModelScope.launch {
            val qcUpdates = mapOf(
                "productName" to qcRecord.productName,
                "customerName" to qcRecord.customerName,
                "inspectedQty" to qcRecord.inspectedQty,
                "acceptedQty" to qcRecord.acceptedQty,
                "rejectedQty" to qcRecord.rejectedQty,
                "result" to qcRecord.result,
                "remarks" to qcRecord.remarks,
                "qcModule" to qcRecord.qcModule,
                "subStatus" to qcRecord.subStatus,
                "refDocNo" to qcRecord.refDocNo,
                "partyName" to qcRecord.partyName,
                "detailsJson" to qcRecord.detailsJson
            )
            val qcRes = repository.saveDocument(
                "qc_records",
                qcRecord.id.ifBlank { null },
                { u, m -> qcRecord.toCreateMap(u, m) },
                qcUpdates
            )
            if (qcRes.isFailure) {
                val err = qcRes.exceptionOrNull() ?: IllegalStateException("Unknown error")
                val role = _session.value.member?.role
                showMessage("Inward QC save failed: ${repository.formatCloudError(err, "Cloud write error", role = role, collectionName = "qc_records")}")
                return@launch
            }
            val savedQcId = qcRes.getOrNull().orEmpty()
            val nextQcOverride = upsertOptimistic(allQcRecords.value, savedQcId, qcRecord.copy(id = savedQcId)) { it.id }
            executeStoreInspection(
                txn = liveGrn,
                acceptedQty = okQty,
                rejectedQty = rejectQty,
                rack = location,
                remark = remark,
                missedQty = shortQty,
                scrapQty = 0.0,
                transDate = todayStr(),
                location = liveGrn.location,
                adminOverride = alreadyDoneQc && adminOverride,
                syncPairedInwardQc = false,
                extraQcOverride = nextQcOverride
            )
        }
    }

    /**
     * Cross-module Final Inspection Lot completion:
     * Saves the FIR completion in qc_records, updates PRC completedQty / pendingQcQty / status, credits FG Item stock, and syncs live counters.
     */
    fun completeFinalInspectionLot(
        lot: QcRecord,
        acceptedQty: Double,
        rejectedQty: Double,
        remark: String,
        adminOverride: Boolean = false,
        cmmMeta: com.example.data.CmmDimensionalCheckMeta? = null
    ) {
        if (adminOverride && !_session.value.isAdmin) {
            showMessage("Only Workspace Admin can override completed Final Inspection.")
            return
        }
        if (!requireModuleAction("Quality & NDT", 'M')) return
        val liveLot = allQcRecords.value.firstOrNull { it.id == lot.id } ?: lot
        val wasCompleted = liveLot.subStatus.equals("COMPLETED", ignoreCase = true)
        if (wasCompleted && !(adminOverride && _session.value.isAdmin)) {
            showMessage("Final Inspection ${liveLot.reportNo} is already completed (stock & PRC updates locked).")
            return
        }
        if (!wasCompleted) {
            val gaugeGate = QualityValidation.evaluateFinalQcGaugeGate(allQcRecords.value, qaComplianceRecords.value)
            if (!gaugeGate.allowed) {
                showMessage(gaugeGate.reason ?: "Final QC blocked: calibrated gauge required.")
                return
            }
        }
        val lotCheck = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to acceptedQty, "Rejected Qty" to rejectedQty),
            expectedQty = liveLot.inspectedQty,
            expectedLabel = "Lot Qty"
        )
        if (!lotCheck.valid) {
            showMessage(lotCheck.errors.first())
            return
        }
        val existingDetails = com.example.data.GvplQualityCatalog.parseDetails(liveLot.detailsJson)
        val updatedDetails = existingDetails.copy(movementQty = acceptedQty)
        val serializedFirDet = com.example.data.GvplQualityCatalog.serializeDetails(updatedDetails)
        val finalFirDet = if (cmmMeta != null) EnterpriseUpgradeEngine.mergeCmmCheckMeta(serializedFirDet, cmmMeta) else serializedFirDet
        val completedLot = liveLot.copy(
            acceptedQty = acceptedQty,
            rejectedQty = rejectedQty,
            result = when {
                (rejectedQty > 0.0 || cmmMeta?.tolerancePass == false) && acceptedQty <= 0.0 -> "FAIL"
                cmmMeta?.tolerancePass == false -> "HOLD"
                else -> "PASS"
            },
            subStatus = "COMPLETED",
            qcModule = "FINAL_INSPECTION",
            remarks = remark.trim().ifBlank { lot.remarks },
            detailsJson = finalFirDet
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
                        val deltaAcc = if (wasCompleted) StoreCatalog.round3(acceptedQty - liveLot.acceptedQty) else acceptedQty
                        val deltaRej = if (wasCompleted) StoreCatalog.round3(rejectedQty - liveLot.rejectedQty) else rejectedQty
                        if (kotlin.math.abs(deltaAcc) > 0.0001 || kotlin.math.abs(deltaRej) > 0.0001) {
                            val matchedPrc = allPrcs.value.firstOrNull { it.prcNo.equals(lot.prcNo, ignoreCase = true) }
                            if (matchedPrc != null) {
                                val nextCompleted = if (matchedPrc.qty > 0.0) {
                                    StoreCatalog.round3((matchedPrc.completedQty + deltaAcc).coerceIn(0.0, matchedPrc.qty))
                                } else {
                                    StoreCatalog.round3((matchedPrc.completedQty + deltaAcc).coerceAtLeast(0.0))
                                }
                                val nextPendingQc = StoreCatalog.round3((matchedPrc.pendingQcQty - deltaAcc - deltaRej).coerceAtLeast(0.0))
                                val nextRej = StoreCatalog.round3((matchedPrc.rejectedQty + deltaRej).coerceAtLeast(0.0))
                                val nextStatus = if (matchedPrc.qty > 0.0 && (nextCompleted + nextRej) >= matchedPrc.qty && nextPendingQc <= 0.001) {
                                    "COMPLETED"
                                } else if (matchedPrc.status == "COMPLETED") {
                                    "IN_PROGRESS"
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
                        }
                        val nextQc = upsertOptimistic(allQcRecords.value, savedQcId, completedLot.copy(id = savedQcId)) { it.id }
                        val affectedItems = setOfNotNull(lot.productName.trim().lowercase().takeIf { it.isNotBlank() })
                        syncItemOperationalCounters(
                            prcsOverride = nextPrcsOverride,
                            qcRecordsOverride = nextQc,
                            reconcileStockItemNames = affectedItems
                        )
                        val msg = if (wasCompleted && adminOverride) {
                            "Admin Override: Updated Final Inspection ${completedLot.reportNo} (Acc ${liveLot.acceptedQty} -> $acceptedQty)"
                        } else {
                            "Completed Final Inspection ${completedLot.reportNo} (${acceptedQty.toInt()} OK, ${rejectedQty.toInt()} Rej)"
                        }
                        showMessage(msg)
                        if (wasCompleted && adminOverride) {
                            repository.recordAuditLog("Quality & NDT", "ADMIN_OVERRIDE", completedLot.reportNo, msg)
                        }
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
        remark: String,
        dueDate: String = ""
    ) {
        if (!requireModuleAction("Quality & NDT", 'M')) return
        val chDet = GvplQualityCatalog.parseDetails(challan.detailsJson)
        val linkedGauge = allQcRecords.value.firstOrNull {
            GvplQualityCatalog.effectiveModule(it) == "GAUGE_STOCK" &&
                (it.id == chDet.linkedGaugeRecordId ||
                    (chDet.gaugeCode.isNotBlank() && it.refDocNo.equals(chDet.gaugeCode, ignoreCase = true)))
        }
        val gDet = linkedGauge?.let { GvplQualityCatalog.parseDetails(it.detailsJson) }
        val effectiveCalDate = calDate.trim().ifBlank { todayStr() }
        val effectiveDueDate = dueDate.trim().ifBlank {
            GvplQualityCatalog.computeNextDueDate(effectiveCalDate, gDet?.frequencyMonths ?: 12)
        }
        val check = QualityValidation.validateCompleteQcChallan(
            challanType = chDet.challanType.ifBlank { challan.testMethod },
            certNo = certNo.trim(),
            calDate = effectiveCalDate,
            dueDate = effectiveDueDate
        )
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        saveQcRecord(
            challan.copy(
                subStatus = "COMPLETED",
                result = "PASS",
                remarks = remark.trim().ifBlank { challan.remarks },
                detailsJson = GvplQualityCatalog.serializeDetails(
                    chDet.copy(certNo = certNo.trim(), calDate = effectiveCalDate, dueDate = effectiveDueDate)
                )
            )
        )
        if (linkedGauge != null && gDet != null) {
            saveQcRecord(
                linkedGauge.copy(
                    subStatus = "IN_STOCK",
                    result = "PASS",
                    detailsJson = GvplQualityCatalog.serializeDetails(
                        gDet.copy(
                            certNo = certNo.trim().ifBlank { gDet.certNo },
                            calDate = effectiveCalDate,
                            dueDate = effectiveDueDate,
                            planDate = effectiveDueDate
                        )
                    )
                )
            )
        }
    }

    fun saveDispatch(dsp: DispatchRecord, syncStockAndOrder: Boolean = false) {
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D'),
            canModifyNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'M'),
            canWritePurchase = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Purchase", 'W'),
            canWriteProduction = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Production", 'W')
        )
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
        val valRes = com.example.data.SalesValidation.validateDispatchSave(
            dsp = normalized,
            existingDispatches = allDispatches.value,
            allSalesDocs = allSalesDocs.value,
            items = items.value,
            prcs = allPrcs.value,
            qcRecords = allQcRecords.value,
            previousDispatch = prevDispatch,
            rbac = salesRbac,
            financeVouchers = allFinanceVouchers.value
        )
        if (!valRes.valid) {
            showMessage(valRes.errors.joinToString(" "))
            return
        }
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
                "batchDetailsJson" to normalized.batchDetailsJson,
                "photoProofDataUrl" to normalized.photoProofDataUrl,
                "photoCaption" to normalized.photoCaption.trim().take(200)
            )
            repository.saveDocument("dispatches", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val savedDispatch = normalized.copy(id = savedId)
                        val combinedDispatches = upsertOptimistic(allDispatches.value, savedId, savedDispatch) { it.id }
                        val label = if (normalizedType == "PACKING") "Packing ${normalized.dispatchNo}" else "Delivery Challan ${normalized.dispatchNo}"
                        showMessage("Saved $label")
                        repository.recordAuditLog(
                            module = "Packing & Dispatch",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = normalized.dispatchNo,
                            summary = "$label for ${normalized.customerName} (Qty ${normalized.totalQty})"
                        )
                        var updatedSalesList = allSalesDocs.value
                        if ((syncStockAndOrder || !isCreate || normalized.status.equals("CANCELLED", true)) && normalizedType == "DELIVERY_CHALLAN") {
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
                        val affectedItems = extractAffectedItemsFromDispatch(prevDispatch) + extractAffectedItemsFromDispatch(savedDispatch)
                        syncItemOperationalCounters(
                            dispatchesOverride = combinedDispatches,
                            salesDocsOverride = updatedSalesList,
                            reconcileStockItemNames = affectedItems
                        )
                    },
                    onFailure = { err ->
                        val role = _session.value.member?.role
                        showMessage("Dispatch save failed: ${repository.formatCloudError(err, "Cloud write error", role = role, collectionName = "dispatches")}")
                    }
                )
        }
    }

    fun markDispatchDeliveredPod(dc: DispatchRecord, podDate: String, receivedBy: String) {
        if (!requireModuleAction("Packing & Dispatch", 'M')) return
        val existingMeta = com.example.data.PackingDispatchEngine.parseLogisticsMeta(dc.boxDetailsText)
        val cleanPodDate = podDate.trim().ifBlank { com.example.data.GvplSalesCatalog.todayIso() }
        val cleanReceiver = receivedBy.trim()
        val updatedMeta = existingMeta.copy(
            podStatus = com.example.data.PodStatus.DELIVERED,
            podDate = cleanPodDate,
            receivedBy = cleanReceiver.ifBlank { existingMeta.receivedBy }
        )
        val nextBoxDetails = com.example.data.PackingDispatchEngine.serializeBoxDetailsWithLogistics(dc.boxDetailsText, updatedMeta)
        val nextStatus = if (dc.status.equals("READY", true) || dc.status.equals("DELAYED", true) || dc.status.equals("DISPATCHED", true)) {
            "COMPLETED"
        } else {
            dc.status
        }
        saveDispatch(dc.copy(boxDetailsText = nextBoxDetails, status = nextStatus), syncStockAndOrder = true)
    }

    fun deleteDispatchWithReversal(dsp: DispatchRecord) {
        if (dsp.id.isBlank()) return
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D')
        )
        val delRes = com.example.data.SalesValidation.validateDispatchDelete(
            dsp = dsp,
            existingDispatches = allDispatches.value,
            rbac = salesRbac,
            financeVouchers = allFinanceVouchers.value
        )
        if (!delRes.valid) {
            showMessage(delRes.errors.joinToString(" "))
            return
        }
        scheduleDeferredDelete("dispatches", dsp.id, dsp.dispatchNo.ifBlank { dsp.productName }) {
            repository.deleteDocument("dispatches", dsp.id).fold(
                onSuccess = {
                    val remainingDispatches = allDispatches.value.filter { it.id != dsp.id }
                    var updatedSalesList = allSalesDocs.value
                    val isDc = com.example.data.GvplSalesCatalog.effectiveDispatchType(dsp) == "DELIVERY_CHALLAN"
                    if (isDc && !dsp.status.equals("CANCELLED", ignoreCase = true) && dsp.soNo.isNotBlank()) {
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
                    val affectedItems = extractAffectedItemsFromDispatch(dsp)
                    syncItemOperationalCounters(
                        dispatchesOverride = remainingDispatches,
                        salesDocsOverride = updatedSalesList,
                        reconcileStockItemNames = affectedItems
                    )
                    val label = dsp.dispatchNo.ifBlank { dsp.productName }
                    val deleteStatus = repository.verifyDeleteOnServer("dispatches", dsp.id)
                    if (deleteStatus == ServerDeleteStatus.VERIFIED_DELETED) {
                        showMessage("Deleted ${dsp.dispatchNo}${if (isDc) " & recalculated FG stock" else ""} & verified on Cloud.")
                    } else {
                        showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    }
                    repository.recordAuditLog("Sales", "DELETE", dsp.dispatchNo, "Deleted ${dsp.dispatchNo} (${deleteStatus.name}) with stock & SO recalculation")
                },
                onFailure = { err ->
                    val role = _session.value.member?.role
                    showMessage(repository.formatCloudError(err, "Delete failed", role = role, collectionName = "dispatches"))
                }
            )
        }
    }

    fun saveSalesDoc(doc: SalesDocRecord, markSourceCompletedId: String? = null) {
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D'),
            canModifyNpd = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "NPD", 'M')
        )
        val actor = s.member?.displayName?.ifBlank { "GVPL Sales" } ?: "GVPL Sales"
        val isCreate = doc.id.isBlank()
        val prevDoc = if (!isCreate) allSalesDocs.value.firstOrNull { it.id == doc.id } else null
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
        val parsedLines = com.example.data.GvplSalesCatalog.parseSalesLines(normalized.itemsJson)
        val valRes = com.example.data.SalesValidation.validateSalesDocSave(
            doc = normalized,
            lines = parsedLines,
            existingDocs = allSalesDocs.value,
            previousDoc = prevDoc,
            rbac = salesRbac
        )
        if (!valRes.valid) {
            showMessage(valRes.errors.joinToString(" "))
            return
        }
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
                "serialMode" to normalized.serialMode,
                "serialSummary" to normalized.serialSummary,
                "remark" to normalized.remark
            )
            var finalNormalized = normalized
            val serialDocsToCreate = mutableListOf<ValveSerialRecord>()
            val serialsToVoid = mutableListOf<ValveSerialCounterEngine.SoSerialVoidAction>()
            if (isCreate && normalized.docType.equals("SALES_ORDER", ignoreCase = true) && parsedLines.isNotEmpty()) {
                val existingSerialSet = allValveSerials.value
                    .map { it.serialNo.trim().uppercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                val seenCustomInOrder = mutableSetOf<String>()
                var totalAutoQty = 0
                val customByLine = mutableListOf<List<String>>()
                parsedLines.forEach { line ->
                    val mode = ValveSerialCounterEngine.normalizeSerialMode(line.serialMode)
                    val lineQty = kotlin.math.ceil(line.qty.coerceAtLeast(0.0)).toInt()
                    if (mode == "AUTO" && lineQty > 0) {
                        totalAutoQty += lineQty
                        customByLine.add(emptyList())
                    } else if (mode == "CUSTOM") {
                        val customList = ValveSerialCounterEngine.parseSerialListText(line.customSerials)
                        val dup = customList.firstOrNull { it in existingSerialSet || it in seenCustomInOrder }
                        if (dup != null) {
                            showMessage("Duplicate custom valve serial number \"$dup\". Please provide unique serial numbers.")
                            return@launch
                        }
                        seenCustomInOrder.addAll(customList)
                        customByLine.add(customList)
                    } else {
                        customByLine.add(emptyList())
                    }
                }
                val memberUidsList = members.value.filter { it.active }.map { it.uid }
                    .ifEmpty { listOfNotNull(s.member?.uid).filter { it.isNotBlank() } }
                val actorName = s.member?.displayName?.ifBlank { actor } ?: actor
                val autoBlock = if (totalAutoQty > 0) {
                    val res = repository.reserveValveSerialSequence(totalAutoQty, actorName, memberUidsList)
                    if (res.isFailure) {
                        val errMsg = res.exceptionOrNull()?.message ?: "Unable to reserve AUTO valve serials (check connection)."
                        showMessage(errMsg)
                        return@launch
                    }
                    res.getOrNull().orEmpty()
                } else {
                    emptyList()
                }
                var autoCursor = 0
                val allReserved = mutableListOf<String>()
                var primaryMode = "NONE"
                parsedLines.forEachIndexed { idx, line ->
                    val mode = ValveSerialCounterEngine.normalizeSerialMode(line.serialMode)
                    val lineQty = kotlin.math.ceil(line.qty.coerceAtLeast(0.0)).toInt()
                    val lineKey = ValveSerialCounterEngine.makeSoLineKey(normalized.docNo, idx)
                    if (mode == "AUTO" && lineQty > 0) {
                        val seqSerials = autoBlock.subList(
                            autoCursor.coerceAtMost(autoBlock.size),
                            (autoCursor + lineQty).coerceAtMost(autoBlock.size)
                        )
                        autoCursor += lineQty
                        if (seqSerials.isNotEmpty()) {
                            primaryMode = "AUTO"
                            allReserved.addAll(seqSerials)
                            seqSerials.forEach { sn ->
                                serialDocsToCreate.add(
                                    ValveSerialCounterEngine.buildReservedSerialRecord(
                                        serialNo = sn,
                                        soNo = normalized.docNo,
                                        soLineKey = lineKey,
                                        serialMode = "AUTO",
                                        customerName = normalized.customerName,
                                        productName = line.itemName,
                                        materialGrade = line.materialGrade,
                                        prcNo = normalized.docNo
                                    )
                                )
                            }
                        }
                    } else if (mode == "CUSTOM") {
                        val customList = customByLine.getOrNull(idx).orEmpty()
                        if (customList.isNotEmpty()) {
                            if (primaryMode == "NONE") primaryMode = "CUSTOM"
                            allReserved.addAll(customList)
                            customList.forEach { sn ->
                                serialDocsToCreate.add(
                                    ValveSerialCounterEngine.buildReservedSerialRecord(
                                        serialNo = sn,
                                        soNo = normalized.docNo,
                                        soLineKey = lineKey,
                                        serialMode = "CUSTOM",
                                        customerName = normalized.customerName,
                                        productName = line.itemName,
                                        materialGrade = line.materialGrade,
                                        prcNo = normalized.docNo
                                    )
                                )
                            }
                        }
                    }
                }
                val summary = ValveSerialCounterEngine.formatSerialRangeSummary(allReserved).take(120)
                finalNormalized = normalized.copy(
                    serialMode = primaryMode,
                    serialSummary = summary
                )
            } else if (!isCreate && normalized.docType.equals("SALES_ORDER", ignoreCase = true)) {
                val isCancelling = normalized.status.equals("CANCELLED", ignoreCase = true)
                val activePrcRemarks = allPrcs.value
                    .filter { !it.status.equals("CANCELLED", ignoreCase = true) }
                    .map { "${it.soNo} ${it.prcNo} ${it.remark}" }
                val deltaPlan = ValveSerialCounterEngine.planExistingSoSerialDelta(
                    soNo = normalized.docNo,
                    lines = parsedLines,
                    existingSerials = allValveSerials.value,
                    isCancellingOrReversing = isCancelling,
                    statusTag = if (isCancelling) "CANCELLED" else "VOID",
                    reason = if (isCancelling) "SO ${normalized.docNo} cancelled" else "SO ${normalized.docNo} edited",
                    activePrcRemarks = activePrcRemarks
                )
                if (deltaPlan.blockedSerials.isNotEmpty()) {
                    val preview = deltaPlan.blockedSerials.take(3).joinToString(", ") { "${it.serialNo} (${it.reason})" }
                    showMessage("Cannot void/remove in-process or shipped serial(s): $preview. Reverse linked downstream entries first.")
                    return@launch
                }
                val existingSerialSet = allValveSerials.value
                    .map { it.serialNo.trim().uppercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                val seenNewCustom = mutableSetOf<String>()
                deltaPlan.customToCreate.forEach { c ->
                    val key = c.serialNo.trim().uppercase()
                    if (key in existingSerialSet || key in seenNewCustom) {
                        showMessage("Duplicate custom valve serial number \"${c.serialNo}\". Already-assigned or voided serials cannot be reused.")
                        return@launch
                    }
                    seenNewCustom.add(key)
                }
                val memberUidsList = members.value.filter { it.active }.map { it.uid }
                    .ifEmpty { listOfNotNull(s.member?.uid).filter { it.isNotBlank() } }
                val actorName = s.member?.displayName?.ifBlank { actor } ?: actor
                val autoBlock = if (deltaPlan.additionalAutoQty > 0) {
                    val res = repository.reserveValveSerialSequence(deltaPlan.additionalAutoQty, actorName, memberUidsList)
                    if (res.isFailure) {
                        val errMsg = res.exceptionOrNull()?.message
                            ?: "Cannot reserve additional AUTO valve serials while offline. Reconnect and try again."
                        showMessage(errMsg)
                        return@launch
                    }
                    res.getOrNull().orEmpty()
                } else {
                    emptyList()
                }
                var autoCursor = 0
                val newlyCreated = mutableListOf<String>()
                deltaPlan.autoLineDeltas.forEach { d ->
                    val seqSerials = autoBlock.subList(
                        autoCursor.coerceAtMost(autoBlock.size),
                        (autoCursor + d.deltaQty).coerceAtMost(autoBlock.size)
                    )
                    autoCursor += d.deltaQty
                    seqSerials.forEach { sn ->
                        newlyCreated.add(sn)
                        serialDocsToCreate.add(
                            ValveSerialCounterEngine.buildReservedSerialRecord(
                                serialNo = sn,
                                soNo = normalized.docNo,
                                soLineKey = d.soLineKey,
                                serialMode = "AUTO",
                                customerName = normalized.customerName,
                                productName = d.itemName,
                                materialGrade = d.materialGrade,
                                prcNo = normalized.docNo,
                                remark = "Delta reserved on ${normalized.docNo} edit"
                            )
                        )
                    }
                }
                deltaPlan.customToCreate.forEach { c ->
                    newlyCreated.add(c.serialNo)
                    serialDocsToCreate.add(
                        ValveSerialCounterEngine.buildReservedSerialRecord(
                            serialNo = c.serialNo,
                            soNo = normalized.docNo,
                            soLineKey = c.soLineKey,
                            serialMode = "CUSTOM",
                            customerName = normalized.customerName,
                            productName = c.itemName,
                            materialGrade = c.materialGrade,
                            prcNo = normalized.docNo,
                            remark = "Added on ${normalized.docNo} edit"
                        )
                    )
                }
                serialsToVoid.addAll(deltaPlan.serialsToVoid)
                val finalActive = deltaPlan.keptActiveSerials + newlyCreated
                finalNormalized = if (isCancelling) {
                    normalized.copy(
                        serialSummary = prevDoc?.serialSummary?.ifBlank {
                            ValveSerialCounterEngine.formatSerialRangeSummary(finalActive).take(120)
                        } ?: ValveSerialCounterEngine.formatSerialRangeSummary(finalActive).take(120)
                    )
                } else if (finalActive.isNotEmpty() || deltaPlan.serialsToVoid.isNotEmpty()) {
                    normalized.copy(
                        serialMode = deltaPlan.primaryMode,
                        serialSummary = ValveSerialCounterEngine.formatSerialRangeSummary(finalActive).take(120)
                    )
                } else {
                    normalized
                }
            }
            val finalUpdates = updates + mapOf(
                "serialMode" to finalNormalized.serialMode,
                "serialSummary" to finalNormalized.serialSummary
            )
            repository.saveDocument("sales_docs", finalNormalized.id.ifBlank { null }, { u, m -> finalNormalized.toCreateMap(u, m) }, finalUpdates)
                .fold(
                    onSuccess = { savedId ->
                        serialDocsToCreate.forEach { vs ->
                            repository.saveDocument(
                                "valve_serials",
                                null,
                                { u, m -> vs.toCreateMap(u, m) },
                                emptyMap()
                            )
                        }
                        serialsToVoid.forEach { v ->
                            repository.updateFields(
                                "valve_serials",
                                v.id,
                                mapOf("remark" to v.nextRemark)
                            )
                        }
                        val serialParts = buildList {
                            if (serialDocsToCreate.isNotEmpty()) add("${serialDocsToCreate.size} reserved")
                            if (serialsToVoid.isNotEmpty()) add("${serialsToVoid.size} marked VOID/CANCELLED")
                        }
                        val serialMsg = if (serialParts.isNotEmpty()) " • ${serialParts.joinToString(", ")}" else ""
                        showMessage("Saved ${finalNormalized.docType.replace('_', ' ')} ${finalNormalized.docNo}$serialMsg")
                        repository.recordAuditLog(
                            module = "Sales",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = finalNormalized.docNo,
                            summary = "${finalNormalized.docType} ${finalNormalized.docNo} (${finalNormalized.customerName}) -> ${finalNormalized.status}$serialMsg"
                        )
                        var nextSalesDocs = upsertOptimistic(allSalesDocs.value, savedId, finalNormalized.copy(id = savedId)) { it.id }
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
                        if (isCreate && normalized.docType.equals("QUOTATION", ignoreCase = true) && normalized.docNo.isNotBlank()) {
                            val targetDocKey = com.example.data.SalesValidation.normKey(normalized.docNo)
                            val targetRev = com.example.data.SalesValidation.normKey(normalized.revNo.ifBlank { "00" })
                            val revNote = "Superseded by Rev ${normalized.revNo.ifBlank { "01" }}"
                            val olderRevs = allSalesDocs.value.filter { ex ->
                                ex.id != savedId &&
                                    ex.docType.equals("QUOTATION", ignoreCase = true) &&
                                    com.example.data.SalesValidation.normKey(ex.docNo) == targetDocKey &&
                                    com.example.data.SalesValidation.normKey(ex.revNo.ifBlank { "00" }) != targetRev &&
                                    !ex.status.equals("CANCELLED", ignoreCase = true) &&
                                    !ex.status.equals("REGRETTED", ignoreCase = true) &&
                                    !ex.status.equals("COMPLETED", ignoreCase = true)
                            }
                            olderRevs.forEach { oldRev ->
                                val nextRemark = if (oldRev.remark.isBlank()) revNote
                                else if (oldRev.remark.contains(revNote)) oldRev.remark
                                else "${oldRev.remark} | $revNote"
                                val closedRev = oldRev.copy(
                                    status = "CANCELLED",
                                    remark = nextRemark,
                                    updatedByName = actor
                                )
                                repository.saveDocument(
                                    "sales_docs",
                                    oldRev.id,
                                    { u, m -> closedRev.toCreateMap(u, m) },
                                    mapOf("status" to "CANCELLED", "remark" to nextRemark, "updatedByName" to actor)
                                )
                                nextSalesDocs = nextSalesDocs.map { if (it.id == oldRev.id) closedRev else it }
                            }
                        }
                        if (normalized.docType.equals("SALES_ORDER", ignoreCase = true)) {
                            syncItemOperationalCounters(salesDocsOverride = nextSalesDocs)
                        }
                    },
                    onFailure = { showMessage("Sales save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteSalesDoc(doc: SalesDocRecord) {
        if (doc.id.isBlank()) return
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D')
        )
        val delRes = com.example.data.SalesValidation.validateSalesDocDelete(
            doc = doc,
            existingDocs = allSalesDocs.value,
            dispatches = allDispatches.value,
            prcs = allPrcs.value,
            rbac = salesRbac
        )
        if (!delRes.valid) {
            showMessage(delRes.errors.joinToString(" "))
            return
        }
        scheduleDeferredDelete("sales_docs", doc.id, doc.docNo.ifBlank { doc.customerName }) {
            repository.deleteDocument("sales_docs", doc.id)
                .fold(
                    onSuccess = {
                        var nextSales = allSalesDocs.value.ifEmpty {
                            runCatching { repository.observeSalesDocs().first() }.getOrDefault(emptyList())
                        }.filter { it.id != doc.id }
                        if (doc.sourceDocId.isNotBlank()) {
                            val srcId = doc.sourceDocId.trim()
                            val hasOther = nextSales.any {
                                it.sourceDocId == srcId &&
                                    it.docType.equals(doc.docType, true) &&
                                    it.status.uppercase() !in listOf("CANCELLED", "REGRETTED")
                            }
                            val parentDoc = nextSales.firstOrNull { it.id == srcId }
                            if (!hasOther && parentDoc != null && parentDoc.status.equals("COMPLETED", true)) {
                                val revertStatus = if (parentDoc.docType.equals("ENQUIRY", true)) "PENDING" else "APPROVED"
                                repository.updateFields("sales_docs", parentDoc.id, mapOf("status" to revertStatus))
                                nextSales = nextSales.map { if (it.id == parentDoc.id) it.copy(status = revertStatus) else it }
                            }
                        }
                        if (doc.docType.equals("SALES_ORDER", ignoreCase = true)) {
                            syncItemOperationalCounters(salesDocsOverride = nextSales)
                        }
                        val label = doc.docNo.ifBlank { doc.customerName }
                        val deleteStatus = repository.verifyDeleteOnServer("sales_docs", doc.id)
                        showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                        repository.recordAuditLog("Sales", "DELETE", doc.docNo, "Deleted ${doc.docType} ${doc.docNo} (${deleteStatus.name})")
                    },
                    onFailure = { err ->
                        showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "sales_docs"))
                    }
                )
        }
    }

    fun approveNpdEnquiry(
        enquiry: SalesDocRecord,
        engineeringNote: String = "",
        promoteNewItems: Boolean = true,
        updatedLines: List<SalesLineItem>? = null,
        targetDate: String = "",
        estLeadTimeDays: Double = 0.0,
        overrideReason: String = "",
        onDone: (Boolean) -> Unit = {}
    ) {
        val s = _session.value
        val linesToPersist = updatedLines ?: GvplSalesCatalog.parseSalesLines(enquiry.itemsJson)
        val check = NpdValidation.validateApproveDecision(
            enquiry = enquiry,
            lines = linesToPersist,
            targetDate = targetDate,
            estLeadTimeDays = estLeadTimeDays,
            overrideReason = overrideReason,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "NPD approval blocked.")
            onDone(false)
            return
        }
        val actor = s.member?.displayName?.ifBlank { "GVPL NPD" } ?: "GVPL NPD"
        val cleanNote = engineeringNote.trim()
        val cleanOverride = overrideReason.trim()
        val leadPart = if (estLeadTimeDays > 0.0) "Lead: ${NpdValidation.formatQty(estLeadTimeDays)}d" else ""
        val noteBody = listOf(cleanNote, leadPart, if (cleanOverride.isNotBlank()) "Override: $cleanOverride" else "")
            .filter { it.isNotBlank() }
            .joinToString(" | ")
        val combinedRemark = listOf(
            enquiry.remark.trim(),
            if (noteBody.isNotBlank()) "NPD Feasible ($actor): $noteBody" else ""
        ).filter { it.isNotBlank() }.joinToString(" | ")

        val normalizedLines = linesToPersist.map { ln ->
            val st = ln.feasibilityStatus.trim().ifBlank { "PENDING" }.uppercase()
            ln.copy(feasibilityStatus = if (st == "PENDING") "FEASIBLE" else st)
        }
        val nextItemsJson = if (normalizedLines.isNotEmpty()) {
            GvplSalesCatalog.serializeSalesLines(normalizedLines)
        } else enquiry.itemsJson
        val nextDeliveryDate = targetDate.trim().ifBlank { enquiry.deliveryDate }

        val updated = enquiry.copy(
            feasibleStatus = "FEASIBLE",
            status = if (enquiry.status.equals("REGRETTED", true)) "PENDING" else enquiry.status,
            deliveryDate = nextDeliveryDate,
            itemsJson = nextItemsJson,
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
                    "deliveryDate" to updated.deliveryDate,
                    "itemsJson" to updated.itemsJson,
                    "approvedBy" to updated.approvedBy,
                    "approvedDate" to updated.approvedDate,
                    "updatedByName" to actor,
                    "remark" to updated.remark
                )
            ).fold(
                onSuccess = {
                    var promoted = 0
                    var failed = 0
                    if (promoteNewItems) {
                        val toPromote = NpdValidation.findMatchingNewEnquiryItems(normalizedLines, items.value)
                        toPromote.forEach { matched ->
                            repository.saveDocument(
                                "items",
                                matched.id,
                                { u, m -> matched.copy(enquiryStatus = "EXISTING").toCreateMap(u, m) },
                                mapOf("enquiryStatus" to "EXISTING")
                            ).fold(
                                onSuccess = { promoted++ },
                                onFailure = { failed++ }
                            )
                        }
                    }
                    val suffix = when {
                        promoted > 0 && failed > 0 -> " ($promoted promoted, $failed failed)"
                        promoted > 0 -> " ($promoted New Enquiry item(s) promoted to Existing)"
                        failed > 0 -> " ($failed item promotion(s) failed)"
                        else -> ""
                    }
                    showMessage("Approved NPD Feasibility for ${enquiry.docNo}$suffix")
                    repository.recordAuditLog(
                        module = "NPD",
                        action = "APPROVE",
                        docRef = enquiry.docNo,
                        summary = "Marked ${enquiry.docNo} (${enquiry.customerName}) FEASIBLE$suffix"
                    )
                    onDone(true)
                },
                onFailure = {
                    showMessage("NPD approval failed: ${it.localizedMessage}")
                    onDone(false)
                }
            )
        }
    }

    fun rejectNpdEnquiry(
        enquiry: SalesDocRecord,
        reason: String,
        details: String = "",
        overrideReason: String = "",
        onDone: (Boolean) -> Unit = {}
    ) {
        val s = _session.value
        val check = NpdValidation.validateRejectDecision(
            enquiry = enquiry,
            reason = reason,
            salesDocs = salesDocs.value,
            prcs = allPrcs.value,
            overrideReason = overrideReason,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "NPD reject blocked.")
            onDone(false)
            return
        }
        val cleanReason = reason.trim()
        val extra = listOf(
            details.trim(),
            if (overrideReason.trim().isNotBlank()) "Override: ${overrideReason.trim()}" else ""
        ).filter { it.isNotBlank() }.joinToString(" | ")
        val actor = s.member?.displayName?.ifBlank { "GVPL NPD" } ?: "GVPL NPD"
        val note = if (extra.isNotBlank()) "Non-Feasible ($cleanReason): $extra" else "Non-Feasible: $cleanReason"
        val combinedRemark = listOf(enquiry.remark.trim(), note).filter { it.isNotBlank() }.joinToString(" | ")
        val updatedLines = GvplSalesCatalog.parseSalesLines(enquiry.itemsJson).map { ln ->
            if (ln.feasibilityStatus.isBlank() || ln.feasibilityStatus.equals("PENDING", true)) {
                ln.copy(feasibilityStatus = "NOT_FEASIBLE")
            } else ln
        }
        val nextItemsJson = if (updatedLines.isNotEmpty()) GvplSalesCatalog.serializeSalesLines(updatedLines) else enquiry.itemsJson
        viewModelScope.launch {
            repository.saveDocument(
                "sales_docs",
                enquiry.id,
                { u, m ->
                    enquiry.copy(
                        feasibleStatus = "NOT_FEASIBLE",
                        status = "REGRETTED",
                        itemsJson = nextItemsJson,
                        updatedByName = actor,
                        remark = combinedRemark
                    ).toCreateMap(u, m)
                },
                mapOf(
                    "feasibleStatus" to "NOT_FEASIBLE",
                    "status" to "REGRETTED",
                    "itemsJson" to nextItemsJson,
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
                    onDone(true)
                },
                onFailure = {
                    showMessage("NPD reject failed: ${it.localizedMessage}")
                    onDone(false)
                }
            )
        }
    }

    fun reopenNpdEnquiry(
        enquiry: SalesDocRecord,
        reopenReason: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        val s = _session.value
        val check = NpdValidation.validateReopenDecision(
            enquiry = enquiry,
            reopenReason = reopenReason,
            rbac = currentNpdRbac()
        )
        if (!check.valid) {
            showMessage(check.errors.firstOrNull() ?: "Cannot reopen enquiry.")
            onDone(false)
            return
        }
        val actor = s.member?.displayName?.ifBlank { "Admin" } ?: "Admin"
        val combinedRemark = listOf(
            enquiry.remark.trim(),
            "Reopened by $actor: ${reopenReason.trim()}"
        ).filter { it.isNotBlank() }.joinToString(" | ")
        val resetLines = GvplSalesCatalog.parseSalesLines(enquiry.itemsJson).map { it.copy(feasibilityStatus = "PENDING") }
        val nextItemsJson = if (resetLines.isNotEmpty()) GvplSalesCatalog.serializeSalesLines(resetLines) else enquiry.itemsJson
        viewModelScope.launch {
            repository.saveDocument(
                "sales_docs",
                enquiry.id,
                { u, m ->
                    enquiry.copy(
                        feasibleStatus = "PENDING",
                        status = "PENDING",
                        approvedBy = "",
                        approvedDate = "",
                        itemsJson = nextItemsJson,
                        updatedByName = actor,
                        remark = combinedRemark
                    ).toCreateMap(u, m)
                },
                mapOf(
                    "feasibleStatus" to "PENDING",
                    "status" to "PENDING",
                    "approvedBy" to "",
                    "approvedDate" to "",
                    "itemsJson" to nextItemsJson,
                    "updatedByName" to actor,
                    "remark" to combinedRemark
                )
            ).fold(
                onSuccess = {
                    showMessage("Reopened ${enquiry.docNo} back to Pending NPD review.")
                    repository.recordAuditLog(
                        module = "NPD",
                        action = "REOPEN",
                        docRef = enquiry.docNo,
                        summary = "Admin reopened ${enquiry.docNo}: ${reopenReason.trim()}"
                    )
                    onDone(true)
                },
                onFailure = {
                    showMessage("Reopen failed: ${it.localizedMessage}")
                    onDone(false)
                }
            )
        }
    }

    fun promoteNewEnquiryItem(item: ItemRecord, onDone: (Boolean) -> Unit = {}) {
        if (!currentNpdRbac().canPromoteItems) {
            showMessage("Access denied: NPD Approve or Modify permission required to promote items.")
            onDone(false)
            return
        }
        if (!item.enquiryStatus.equals("NEW_ENQUIRY", true)) {
            showMessage("${item.itemName} is already marked Existing.")
            onDone(false)
            return
        }
        viewModelScope.launch {
            repository.saveDocument(
                "items",
                item.id,
                { u, m -> item.copy(enquiryStatus = "EXISTING").toCreateMap(u, m) },
                mapOf("enquiryStatus" to "EXISTING")
            ).fold(
                onSuccess = {
                    showMessage("Promoted \"${item.itemName}\" to Existing Item Master.")
                    repository.recordAuditLog(
                        module = "NPD",
                        action = "PROMOTE_ITEM",
                        docRef = item.itemCode.ifBlank { item.itemName },
                        summary = "Promoted ${item.itemName} from NEW_ENQUIRY to EXISTING"
                    )
                    onDone(true)
                },
                onFailure = {
                    showMessage("Promotion failed: ${it.localizedMessage}")
                    onDone(false)
                }
            )
        }
    }

    fun openProductionPrcDesk() {
        _pendingSubSection.value = "SOP_DESK"
        _activeDestination.value = ErpDestination.PRODUCTION
    }

    fun createPrcFromSalesOrder(order: SalesDocRecord, line: com.example.data.SalesLineItem, planQty: Double) {
        val matched = items.value.firstOrNull {
            (line.itemId.isNotBlank() && it.id == line.itemId) || it.itemName.equals(line.itemName, true)
        }
        val activeWip = allPrcs.value
            .filter {
                it.productName.equals(line.itemName.trim(), true) &&
                    it.status in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")
            }
            .sumOf { (it.qty - it.completedQty).coerceAtLeast(0.0) }
        val availStock = matched?.stockQty ?: 0.0
        val netShortage = StoreCatalog.round3((planQty - availStock - activeWip).coerceAtLeast(0.0))
        if (netShortage <= 0.0) {
            showMessage("No net shortage for ${line.itemName} on ${order.docNo} (covered by Stock + WIP).")
            return
        }
        val existingSoPrc = allPrcs.value.firstOrNull {
            it.soNo.equals(order.docNo.trim(), true) &&
                it.productName.equals(line.itemName.trim(), true) &&
                it.status in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")
        }
        if (existingSoPrc != null) {
            showMessage("Open PRC ${existingSoPrc.prcNo} already exists for ${line.itemName} on ${order.docNo}.")
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val prcNo = ProductionCatalog.nextPrcNumber(allPrcs.value, fy)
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
                valveCategory = if (matched?.category?.contains("cast", true) == true) "CAST" else "FORGED",
                mfgRoute = "REGULAR",
                prcType = "REGULAR",
                qty = netShortage,
                completedQty = 0.0,
                currentStage = "Cutting",
                stageStockQty = netShortage,
                status = "PLANNING",
                revisionNo = "R0",
                orderValue = netShortage * line.price,
                instruction = "Code: ${line.itemCode.ifBlank { matched?.itemCode ?: "-" }} | Grade: ${line.materialGrade.ifBlank { matched?.materialGrade ?: "-" }}",
                remark = "Planned directly from Sales Order ${order.docNo} (Cust PO: ${order.refNo})"
            )
        )
    }

    fun createPurchaseIndentFromSalesOrder(order: SalesDocRecord, line: com.example.data.SalesLineItem, shortQty: Double) {
        if (shortQty <= 0.0) {
            showMessage("No net shortage to indent for ${line.itemName} on ${order.docNo}.")
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val matched = items.value.firstOrNull {
            (line.itemId.isNotBlank() && it.id == line.itemId) || it.itemName.equals(line.itemName, true)
        }
        val isManufacturedParent = matched == null ||
            matched.itemType == "FINISH_GOODS" ||
            matched.itemType == "SEMI_FINISH"
        val pendingSoIndents = allPurchaseDocs.value.filter {
            it.docType == "INDENT" && it.status == "PENDING" && it.refNo.equals(order.docNo.trim(), true)
        }
        fun hasSoIndentFor(name: String): Boolean = pendingSoIndents.any { d ->
            d.itemName.equals(name.trim(), true) ||
                GvplPurchaseCatalog.parsePurchaseLineItems(d).any { it.itemName.equals(name.trim(), true) }
        }
        val delDate = line.deliveryDate.ifBlank { order.deliveryDate.ifBlank { com.example.data.GvplSalesCatalog.todayIso() } }

        val purLines = mutableListOf<PurchaseLineItem>()
        if (isManufacturedParent) {
            val seedPrc = PrcRecord(productName = line.itemName, qty = shortQty, currentStage = "Cutting")
            val bomMats = ProductionCatalog.buildDefaultPrcMaterials(seedPrc, items.value, bomDefinitions.value)
            if (bomMats.isEmpty()) {
                showMessage("No BOM defined for \"${line.itemName}\". Define Material BOM in Item Workbench before raising RM Purchase Indents.")
                return
            }
            val computedMrp = ProductionCatalog.computeMrpRows(
                items = items.value,
                prcs = allPrcs.value,
                purchaseDocs = allPurchaseDocs.value,
                storeTxns = allStoreTxns.value,
                salesDocs = allSalesDocs.value,
                dispatches = allDispatches.value,
                bomDefinitions = bomDefinitions.value
            )
            val mrpByName = computedMrp.associateBy { it.itemName.trim().lowercase() }
            bomMats.forEachIndexed { idx, mat ->
                if (hasSoIndentFor(mat.itemName)) return@forEachIndexed
                val comp = items.value.firstOrNull { it.itemName.equals(mat.itemName.trim(), true) }
                if (comp?.itemType == "FINISH_GOODS") return@forEachIndexed
                val compMrp = mrpByName[mat.itemName.trim().lowercase()]
                val freeCov = if (compMrp != null) {
                    compMrp.availableStock + compMrp.wipStock + compMrp.prGenerated + compMrp.pendingPo
                } else {
                    comp?.stockQty ?: 0.0
                }
                val needForSo = StoreCatalog.round3(mat.qtyPerPc * shortQty)
                val netComp = if (compMrp != null) {
                    StoreCatalog.round3(maxOf(compMrp.netShortage, (needForSo - freeCov).coerceAtLeast(0.0)))
                } else {
                    StoreCatalog.round3((needForSo - freeCov).coerceAtLeast(0.0))
                }
                if (netComp <= 0.0) return@forEachIndexed
                purLines.add(
                    PurchaseLineItem(
                        id = "ln_${idx + 1}",
                        itemType = when (comp?.itemType ?: mat.itemType) {
                            "SEMI_FINISH" -> "Semi Finish"
                            "CONSUMABLE" -> "Consumable"
                            "PACKING_MATERIAL" -> "Packing Material"
                            else -> "Raw Material"
                        },
                        itemName = mat.itemName,
                        hsnCode = comp?.hsnCode.orEmpty(),
                        materialGrade = comp?.materialGrade.orEmpty(),
                        uom = mat.uom.ifBlank { comp?.uom ?: "NOS" },
                        qty = netComp,
                        rate = comp?.price ?: 0.0,
                        gstPercent = comp?.gstPercent ?: 18.0,
                        deliveryDate = delDate,
                        remark = "BOM for ${line.itemName} (SO ${order.docNo})"
                    )
                )
            }
            if (purLines.isEmpty()) {
                showMessage("All BOM materials for ${line.itemName} on ${order.docNo} are already covered by stock, WIP, or open Indents/POs.")
                return
            }
        } else {
            if (hasSoIndentFor(line.itemName)) {
                showMessage("Open Purchase Indent already exists for ${line.itemName} on ${order.docNo}.")
                return
            }
            val uom = line.uom.ifBlank { matched?.uom ?: "NOS" }
            val rate = line.price.takeIf { it > 0.0 } ?: (matched?.price ?: 0.0)
            val gst = line.gstPercent.takeIf { it >= 0.0 } ?: (matched?.gstPercent ?: 18.0)
            purLines.add(
                PurchaseLineItem(
                    id = "ln_1",
                    itemType = when (matched?.itemType) {
                        "SEMI_FINISH" -> "Semi Finish"
                        "CONSUMABLE" -> "Consumable"
                        "PACKING_MATERIAL" -> "Packing Material"
                        else -> "Raw Material"
                    },
                    itemName = line.itemName,
                    hsnCode = line.hsnCode.ifBlank { matched?.hsnCode ?: "" },
                    materialGrade = line.materialGrade.ifBlank { matched?.materialGrade ?: "" },
                    uom = uom,
                    qty = StoreCatalog.round3(shortQty),
                    rate = rate,
                    gstPercent = gst,
                    deliveryDate = delDate,
                    remark = "From Sales Order ${order.docNo}"
                )
            )
        }

        val indentNo = GvplPurchaseCatalog.nextPurchaseDocNo(allPurchaseDocs.value, "INDENT", fy)
        val totalQty = StoreCatalog.round3(purLines.sumOf { it.qty })
        val subTotal = GvplPurchaseCatalog.round2(purLines.sumOf { it.qty * it.rate })
        val taxTotal = GvplPurchaseCatalog.round2(purLines.sumOf { it.qty * it.rate * (it.gstPercent / 100.0) })
        val avgRate = if (totalQty > 0.0) GvplPurchaseCatalog.round2(subTotal / totalQty) else 0.0
        val title = if (purLines.size == 1) purLines.first().itemName else "${line.itemName} (BOM RM)"

        savePurchaseDoc(
            PurchaseDocRecord(
                docType = "INDENT",
                docNo = indentNo,
                docDate = com.example.data.GvplSalesCatalog.todayIso(),
                deliveryDate = delDate,
                partyName = order.customerName.ifBlank { "Sales Dept" },
                refNo = order.docNo,
                refDate = order.docDate,
                itemName = title,
                uom = purLines.first().uom,
                orderQty = totalQty,
                pendingQty = totalQty,
                rate = avgRate,
                cgstPercent = 9.0,
                sgstPercent = 9.0,
                subTotal = subTotal,
                netAmount = GvplPurchaseCatalog.round2(subTotal + taxTotal),
                status = "PENDING",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(purLines),
                remark = "BOM/Material shortfall for Sales Order ${order.docNo} (${line.itemName}) FY ${fy.takeLast(5)}".take(480)
            )
        )
    }

    fun deleteRecord(collectionName: String, docId: String, label: String) {
        if (docId.isBlank()) return
        val cfgRec = if (collectionName == "config_masters") configMasters.value.firstOrNull { it.id == docId } else null
        val storeRow = if (collectionName == "store_transactions") allStoreTxns.value.firstOrNull { it.id == docId } else null
        val isAdminOnlyStoreDelete = storeRow != null && (
            storeRow.txnType == "OPENING_STOCK" ||
                storeRow.txnType == "STOCK_ADJUSTMENT" ||
                (storeRow.txnType == "STOCK_VERIFICATION" && StoreValidation.isStockVerificationPosted(storeRow))
            )
        val isAdminOnlyDelete = collectionName == "employees" || collectionName == "members" ||
            (cfgRec != null && UserValidation.isHrMasterType(cfgRec.masterType)) ||
            isAdminOnlyStoreDelete
        if (isAdminOnlyDelete && !_session.value.isAdmin) {
            showMessage(
                if (isAdminOnlyStoreDelete) {
                    "Access Denied: Only Workspace Administrators can delete Opening Stock, Stock Adjustments, or posted Stock Verifications."
                } else {
                    "Access Denied: Only Workspace Administrators can delete Users, Roles, or HR Masters."
                }
            )
            return
        }
        if (collectionName == "employees") {
            val emp = employees.value.firstOrNull { it.id == docId }
            val linkedOwner = emp?.let { UserValidation.findLinkedMember(it, members.value) }?.let { isProtectedOwnerMember(it) } == true
            if (linkedOwner) {
                showMessage("Primary Workspace Owner employee profile is protected and cannot be deleted.")
                return
            }
        }
        val purchaseRow = if (collectionName == "purchase_orders") allPurchaseDocs.value.firstOrNull { it.id == docId } else null
        val isStoreReqDelete = purchaseRow != null &&
            purchaseRow.docType.equals("INDENT", ignoreCase = true) &&
            (purchaseRow.refNo.trim().equals("STORE_REQ", ignoreCase = true) ||
                purchaseRow.partyName.trim().uppercase().contains("STORE"))
        val isProdMasterDelete = cfgRec != null &&
            cfgRec.masterType in listOf("PROCESS_STAGE", "REJECTION_REASON", "IDLE_REASON", "REWORK_REASON")
        val isMaintMasterDelete = cfgRec != null &&
            cfgRec.masterType in listOf("MAINTENANCE_ACTIVITY", "IDLE_REASON", "MACHINE")
        val qcRow = if (collectionName == "qc_records") allQcRecords.value.firstOrNull { it.id == docId } else null
        val gateRow = if (collectionName == "gate_and_audit_records") gateAndAuditRecords.value.firstOrNull { it.id == docId } else null
        val moduleKey = GvplUserCatalog.collectionToModuleKey(collectionName)
        val deleteAllowed = when {
            isStoreReqDelete ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'D') ||
                    requireModuleAction("Purchase", 'D')
            isMaintMasterDelete ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Maintenance", 'D') ||
                    requireModuleAction("Configuration", 'D')
            isProdMasterDelete ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'D') ||
                    requireModuleAction("Configuration", 'D')
            collectionName == "vendor_rates" ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Purchase", 'D') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'D') ||
                    requireModuleAction("Account Master", 'D')
            collectionName == "shift_attendance" || collectionName == "payroll_records" || collectionName == "process_logs" ->
                if (_session.value.isAdmin) true else {
                    showMessage("Access Denied: Only Workspace Administrators can delete ${moduleKey} logs.")
                    false
                }
            collectionName == "machine_downtime" ->
                _session.value.isAdmin || requireModuleAction("Maintenance", 'D')
            collectionName == "tooling_assets" ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'D') ||
                    GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Maintenance", 'D') ||
                    requireModuleAction("Store", 'D')
            collectionName == "gate_and_audit_records" ->
                if (_session.value.isAdmin || (gateRow?.recordType.equals("SCRAP_REGISTER", true) && (
                        GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'D') ||
                            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'D') ||
                            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'D')
                    ))) true else {
                    showMessage("Access Denied: Admin or authorized Scrap delete permission required.")
                    false
                }
            collectionName == "qc_records" ->
                GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Quality & NDT", 'D') ||
                    (qcRow != null && GvplQualityCatalog.effectiveModule(qcRow) == "INWARD_QC" &&
                        GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Store", 'D')) ||
                    requireModuleAction("Quality & NDT", 'D')
            else -> requireModuleAction(moduleKey, 'D')
        }
        if (!deleteAllowed) return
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
                    links = links,
                    docRefLabel = label
                )
                return
            }
        }
        executeDeleteRecord(collectionName, docId, label, isAdminForceOverride = false)
    }

    fun forceDeleteBlockedRecord() {
        val blocker = _deleteBlockerState.value ?: return
        if (blocker.mode.equals("REVERSE", ignoreCase = true)) {
            showMessage("Reverse cannot bypass linked downstream entries. Reverse those entries first.")
            return
        }
        if (!_session.value.isAdmin) {
            showMessage("Only GVPL Admin can force-delete linked records.")
            return
        }
        _deleteBlockerState.value = null
        val label = blocker.docRefLabel.ifBlank { blocker.targetLabel }
        executeDeleteRecord(blocker.collectionName, blocker.recordId, label, isAdminForceOverride = true)
    }

    fun reverseWorkflowRecord(
        collectionName: String,
        docId: String,
        label: String,
        reason: String = ""
    ) {
        if (docId.isBlank()) return
        val moduleKey = GvplUserCatalog.collectionToModuleKey(collectionName)
        val allowed = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, moduleKey, 'W') ||
            GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, moduleKey, 'D')
        if (!allowed) {
            showMessage("Access Denied: Modify or Delete permission required to reverse entries in $moduleKey.")
            return
        }

        val snapshot = com.example.data.ReverseWorkflowSnapshot(
            salesDocs = allSalesDocs.value,
            purchaseDocs = allPurchaseDocs.value,
            storeTxns = allStoreTxns.value,
            prcOrders = allPrcs.value,
            processLogs = allProcessLogs.value,
            outsourceChallans = allOutsourceChallans.value,
            qcRecords = allQcRecords.value,
            dispatchRecords = allDispatches.value,
            financeVouchers = allFinanceVouchers.value,
            gateAndAuditRecords = gateAndAuditRecords.value,
            items = items.value,
            bomDefinitions = bomDefinitions.value,
            machineDowntime = machineDowntime.value
        )
        val plan = com.example.data.ReverseWorkflowEngine.planReverseTransition(
            collectionName = collectionName,
            recordId = docId,
            snapshot = snapshot,
            isAdmin = _session.value.isAdmin,
            reason = reason
        )

        if (!plan.allowed) {
            if (plan.links.isNotEmpty()) {
                _deleteBlockerState.value = DeleteBlockerState(
                    collectionName = collectionName,
                    recordId = docId,
                    targetLabel = plan.targetLabel.ifBlank { label },
                    links = plan.links,
                    docRefLabel = label,
                    mode = "REVERSE"
                )
            }
            showMessage(plan.blockReason.ifBlank { "Cannot reverse $label." })
            return
        }

        val reversedSalesDoc = if (collectionName == "sales_docs" && plan.toStage == "PENDING") {
            allSalesDocs.value.firstOrNull { it.id == docId }?.takeIf { it.docType.equals("SALES_ORDER", ignoreCase = true) }
        } else null
        val serialReversePlan = reversedSalesDoc?.let { so ->
            ValveSerialCounterEngine.planExistingSoSerialDelta(
                soNo = so.docNo,
                lines = emptyList(),
                existingSerials = allValveSerials.value,
                isCancellingOrReversing = true,
                statusTag = "VOID",
                reason = "SO ${so.docNo} reversed to PENDING",
                activePrcRemarks = allPrcs.value
                    .filter { !it.status.equals("CANCELLED", ignoreCase = true) }
                    .map { "${it.soNo} ${it.prcNo} ${it.remark}" }
            )
        }
        if (serialReversePlan != null && serialReversePlan.blockedSerials.isNotEmpty()) {
            val preview = serialReversePlan.blockedSerials.take(3).joinToString(", ") { "${it.serialNo} (${it.reason})" }
            showMessage("Cannot reverse ${reversedSalesDoc.docNo}: serial(s) already linked downstream ($preview).")
            return
        }

        val displayRef = plan.docRef.ifBlank { label }
        requestConfirm(
            title = "Reverse $displayRef?",
            message = "Reverse $displayRef from ${plan.fromStage} back to ${plan.toStage}? Record data will be kept (not deleted) and stock/linked totals will update automatically.",
            confirmLabel = "Reverse to ${plan.toStage}",
            cancelLabel = "Keep Current Stage",
            tone = ConfirmTone.WARNING
        ) {
            viewModelScope.launch {
                val res = repository.updateFields(collectionName, docId, plan.primaryPatch)
                if (res.isFailure) {
                    val err = res.exceptionOrNull() ?: RuntimeException("Unknown reverse error")
                    showMessage(
                        repository.formatCloudError(
                            err,
                            "Reverse failed",
                            role = _session.value.member?.role,
                            collectionName = collectionName
                        )
                    )
                    return@launch
                }

                for (sec in plan.secondaryPatches) {
                    val secRes = repository.updateFields(sec.collectionName, sec.docId, sec.fields)
                    if (secRes.isFailure) {
                        val err = secRes.exceptionOrNull() ?: RuntimeException("Unknown reverse error")
                        showMessage(
                            repository.formatCloudError(
                                err,
                                "Secondary rollback failed for ${sec.docRef}",
                                role = _session.value.member?.role,
                                collectionName = sec.collectionName
                            )
                        )
                        return@launch
                    }
                }

                var voidedSerialCount = 0
                serialReversePlan?.serialsToVoid?.forEach { vs ->
                    val vRes = repository.updateFields("valve_serials", vs.id, mapOf("remark" to vs.nextRemark))
                    if (vRes.isSuccess) voidedSerialCount += 1
                }

                val patchesByKey = buildMap<Pair<String, String>, Map<String, Any>> {
                    put(collectionName to docId, plan.primaryPatch)
                    plan.secondaryPatches.forEach { put(it.collectionName to it.docId, it.fields) }
                }

                val nextPurchases = allPurchaseDocs.value.map { po ->
                    val p = patchesByKey["purchase_orders" to po.id] ?: return@map po
                    po.copy(
                        status = (p["status"] as? String) ?: po.status,
                        remark = (p["remark"] as? String) ?: po.remark
                    )
                }
                val nextTxns = allStoreTxns.value.map { txn ->
                    val p = patchesByKey["store_transactions" to txn.id] ?: return@map txn
                    txn.copy(
                        status = (p["status"] as? String) ?: txn.status,
                        acceptedQty = (p["acceptedQty"] as? Number)?.toDouble() ?: txn.acceptedQty,
                        rejectedQty = (p["rejectedQty"] as? Number)?.toDouble() ?: txn.rejectedQty,
                        missedQty = (p["missedQty"] as? Number)?.toDouble() ?: txn.missedQty,
                        scrapQty = (p["scrapQty"] as? Number)?.toDouble() ?: txn.scrapQty,
                        remark = (p["remark"] as? String) ?: txn.remark
                    )
                }
                val nextPrcs = allPrcs.value.map { prc ->
                    val p = patchesByKey["prcs" to prc.id] ?: return@map prc
                    prc.copy(
                        status = (p["status"] as? String) ?: prc.status,
                        completedQty = (p["completedQty"] as? Number)?.toDouble() ?: prc.completedQty,
                        rejectedQty = (p["rejectedQty"] as? Number)?.toDouble() ?: prc.rejectedQty,
                        pendingQcQty = (p["pendingQcQty"] as? Number)?.toDouble() ?: prc.pendingQcQty,
                        issuedQty = (p["issuedQty"] as? Number)?.toDouble() ?: prc.issuedQty,
                        requiredMaterialsJson = (p["requiredMaterialsJson"] as? String) ?: prc.requiredMaterialsJson,
                        remark = (p["remark"] as? String) ?: prc.remark
                    )
                }
                val nextQcs = allQcRecords.value.map { qc ->
                    val p = patchesByKey["qc_records" to qc.id] ?: return@map qc
                    qc.copy(
                        result = (p["result"] as? String) ?: qc.result,
                        subStatus = (p["subStatus"] as? String) ?: qc.subStatus,
                        acceptedQty = (p["acceptedQty"] as? Number)?.toDouble() ?: qc.acceptedQty,
                        rejectedQty = (p["rejectedQty"] as? Number)?.toDouble() ?: qc.rejectedQty,
                        consequenceApplied = (p["consequenceApplied"] as? Boolean) ?: qc.consequenceApplied,
                        remarks = (p["remarks"] as? String) ?: qc.remarks
                    )
                }
                val nextSales = allSalesDocs.value.map { sd ->
                    val p = patchesByKey["sales_docs" to sd.id] ?: return@map sd
                    sd.copy(
                        status = (p["status"] as? String) ?: sd.status,
                        remark = (p["remark"] as? String) ?: sd.remark
                    )
                }
                val nextDispatches = allDispatches.value.map { dp ->
                    val p = patchesByKey["dispatches" to dp.id] ?: return@map dp
                    dp.copy(
                        status = (p["status"] as? String) ?: dp.status,
                        remark = (p["remark"] as? String) ?: dp.remark
                    )
                }

                for (poNo in plan.recomputePoNos) {
                    applyGrnToPurchaseOrder(poNo, emptyList(), storeTxnsOverride = nextTxns)
                }

                if (plan.recalculateCounters || plan.affectedItemNames.isNotEmpty()) {
                    syncItemOperationalCounters(
                        purchaseDocsOverride = nextPurchases,
                        prcsOverride = nextPrcs,
                        qcRecordsOverride = nextQcs,
                        salesDocsOverride = nextSales,
                        dispatchesOverride = nextDispatches,
                        storeTxnsOverride = nextTxns,
                        reconcileStockItemNames = plan.affectedItemNames.toSet()
                    )
                }

                val voidSuffix = if (voidedSerialCount > 0) " • $voidedSerialCount valve serial(s) marked VOID" else ""
                repository.recordAuditLog(
                    collectionName,
                    "REVERSE",
                    displayRef,
                    "${plan.auditSummary.ifBlank { "Reversed $displayRef from ${plan.fromStage} back to ${plan.toStage}" }}$voidSuffix"
                )
                showMessage("$displayRef reversed from ${plan.fromStage} back to ${plan.toStage}$voidSuffix.")
            }
        }
    }

    private fun executeDeleteRecord(
        collectionName: String,
        docId: String,
        label: String,
        isAdminForceOverride: Boolean
    ) {
        val preRemovedLog = if (collectionName == "process_logs") {
            allProcessLogs.value.firstOrNull { it.id == docId }
        } else null
        scheduleDeferredDelete(
            collectionName = collectionName,
            docId = docId,
            label = label,
            requireConfirm = !isAdminForceOverride
        ) {
            repository.deleteDocument(collectionName, docId).fold(
                onSuccess = {
                    when (collectionName) {
                        "purchase_orders" -> {
                            val removedPo = allPurchaseDocs.value.firstOrNull { it.id == docId }
                            var nextDocs = allPurchaseDocs.value.filter { it.id != docId }
                            if (removedPo != null && removedPo.docType == "PO" && removedPo.indentRefNo.isNotBlank()) {
                                val indKey = removedPo.indentRefNo.trim()
                                val hasOther = nextDocs.any { it.docType == "PO" && it.indentRefNo.equals(indKey, true) }
                                val parentIndent = nextDocs.firstOrNull { it.docType == "INDENT" && it.docNo.equals(indKey, true) }
                                if (!hasOther && parentIndent != null && parentIndent.status.equals("COMPLETED", true)) {
                                    repository.updateFields("purchase_orders", parentIndent.id, mapOf("status" to "APPROVED"))
                                    nextDocs = nextDocs.map { if (it.id == parentIndent.id) it.copy(status = "APPROVED") else it }
                                }
                            }
                            syncItemOperationalCounters(purchaseDocsOverride = nextDocs)
                        }
                        "prcs" -> {
                            val removedPrc = allPrcs.value.firstOrNull { it.id == docId }
                            var nextQc = allQcRecords.value
                            if (removedPrc != null && removedPrc.prcType == "REWORK") {
                                val rejNo = Regex("REJ/[\\w/-]+", RegexOption.IGNORE_CASE).find(removedPrc.instruction)?.value
                                if (!rejNo.isNullOrBlank()) {
                                    val linked = nextQc.filter {
                                        GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" &&
                                            it.consequenceApplied &&
                                            it.reportNo.equals(rejNo, true)
                                    }
                                    linked.forEach { rev ->
                                        repository.updateFields("qc_records", rev.id, mapOf("subStatus" to "PARTIAL_PENDING", "consequenceApplied" to false))
                                    }
                                    val linkedIds = linked.map { it.id }.toSet()
                                    nextQc = nextQc.map { if (it.id in linkedIds) it.copy(subStatus = "PARTIAL_PENDING", consequenceApplied = false) else it }
                                }
                            }
                            syncItemOperationalCounters(prcsOverride = allPrcs.value.filter { it.id != docId }, qcRecordsOverride = nextQc)
                        }
                        "outsource_challans" -> {
                            val removedVc = allOutsourceChallans.value.firstOrNull { it.id == docId }
                            var nextQc = allQcRecords.value
                            if (removedVc != null && removedVc.challanNo.isNotBlank()) {
                                val chKey = removedVc.challanNo.trim()
                                val linkedVqc = nextQc.filter {
                                    GvplQualityCatalog.effectiveModule(it) == "VENDOR_INSPECTION" &&
                                        it.refDocNo.equals(chKey, true) &&
                                        !it.subStatus.equals("COMPLETED", true)
                                }
                                linkedVqc.forEach { q -> repository.deleteDocument("qc_records", q.id) }
                                val removedQcIds = linkedVqc.map { it.id }.toSet()
                                nextQc = nextQc.filter { it.id !in removedQcIds }
                                gateAndAuditRecords.value.filter {
                                    it.recordType == "SCRAP_REGISTER" && it.refDocNo.equals(chKey, true)
                                }.forEach { scr -> repository.deleteDocument("gate_and_audit_records", scr.id) }
                            }
                            syncItemOperationalCounters(qcRecordsOverride = nextQc)
                        }
                        "gate_and_audit_records" -> {
                            val removedScr = gateAndAuditRecords.value.firstOrNull { it.id == docId }
                            var nextQc = allQcRecords.value
                            if (removedScr != null && removedScr.recordType == "SCRAP_REGISTER") {
                                val rejNo = removedScr.refDocNo.takeIf { it.startsWith("REJ/", true) }
                                    ?: Regex("REJ/[\\w/-]+", RegexOption.IGNORE_CASE).find(removedScr.remark)?.value
                                if (!rejNo.isNullOrBlank()) {
                                    val linked = nextQc.filter {
                                        GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" &&
                                            it.consequenceApplied &&
                                            it.reportNo.equals(rejNo, true)
                                    }
                                    linked.forEach { rev ->
                                        repository.updateFields("qc_records", rev.id, mapOf("subStatus" to "PARTIAL_PENDING", "consequenceApplied" to false))
                                    }
                                    val linkedIds = linked.map { it.id }.toSet()
                                    nextQc = nextQc.map { if (it.id in linkedIds) it.copy(subStatus = "PARTIAL_PENDING", consequenceApplied = false) else it }
                                }
                            }
                            syncItemOperationalCounters(qcRecordsOverride = nextQc)
                        }
                        "machine_downtime" -> {
                            val removedPm = allMachineDowntime.value.firstOrNull { it.id == docId }
                            if (removedPm != null &&
                                removedPm.recordType == "PM_PLAN" &&
                                (removedPm.status == "RESOLVED" || removedPm.workflowStage == "COMPLETED") &&
                                removedPm.linkedGaugeCode.isNotBlank()
                            ) {
                                allMachineDowntime.value.filter {
                                    it.id != docId &&
                                        it.recordType == "PM_PLAN" &&
                                        it.workflowStage == "PLANNED" &&
                                        it.linkedGaugeCode.equals(removedPm.linkedGaugeCode, true) &&
                                        it.remark.contains(removedPm.logNo, ignoreCase = true)
                                }.forEach { fm -> repository.deleteDocument("machine_downtime", fm.id) }
                            }
                        }
                        "process_logs" -> {
                            val removedLog = preRemovedLog
                            val linkedPrc = removedLog?.let { log ->
                                allPrcs.value.firstOrNull {
                                    (log.prcId.isNotBlank() && it.id == log.prcId) || it.prcNo.equals(log.prcNo, ignoreCase = true)
                                }
                            }
                            if (removedLog != null && linkedPrc != null && linkedPrc.id.isNotBlank()) {
                                val reversed = ProductionValidation.computeQrLogDeletionReversal(linkedPrc, removedLog)
                                repository.updateFields(
                                    "prcs",
                                    linkedPrc.id,
                                    mapOf(
                                        "currentStage" to reversed.currentStage,
                                        "rejectedQty" to reversed.rejectedQty,
                                        "pendingQcQty" to reversed.pendingQcQty,
                                        "stageStockQty" to reversed.stageStockQty
                                    )
                                )
                                syncItemOperationalCounters(
                                    prcsOverride = upsertOptimistic(allPrcs.value, linkedPrc.id, reversed) { it.id }
                                )
                            } else {
                                syncItemOperationalCounters()
                            }
                        }
                        "qc_records" -> {
                            val removedQc = allQcRecords.value.firstOrNull { it.id == docId }
                            val affected = mutableSetOf<String>()
                            removedQc?.productName?.trim()?.lowercase()?.takeIf { it.isNotBlank() }?.let { affected += it }
                            var nextTxns = allStoreTxns.value
                            var nextPrcs = allPrcs.value
                            if (removedQc != null) {
                                val qMod = GvplQualityCatalog.effectiveModule(removedQc)
                                if (qMod == "INWARD_QC") {
                                    val grnId = GvplQualityCatalog.parseDetails(removedQc.detailsJson).grnId
                                    val grnRef = removedQc.refDocNo.trim()
                                    val parentGrn = nextTxns.firstOrNull {
                                        it.txnType == "GRN" &&
                                            ((grnId.isNotBlank() && it.id == grnId) || (grnRef.isNotBlank() && it.docNo.equals(grnRef, true)))
                                    }
                                    if (parentGrn != null && parentGrn.id.isNotBlank()) {
                                        repository.updateFields(
                                            "store_transactions",
                                            parentGrn.id,
                                            mapOf("status" to "PENDING", "acceptedQty" to 0.0, "rejectedQty" to 0.0, "missedQty" to 0.0, "scrapQty" to 0.0)
                                        )
                                        nextTxns = nextTxns.map {
                                            if (it.id == parentGrn.id) it.copy(status = "PENDING", acceptedQty = 0.0, rejectedQty = 0.0, missedQty = 0.0, scrapQty = 0.0) else it
                                        }
                                        affected += extractAffectedItemsFromStoreTxn(parentGrn)
                                    }
                                } else if (
                                    qMod == "FINAL_INSPECTION" &&
                                    removedQc.subStatus.equals("COMPLETED", ignoreCase = true) &&
                                    removedQc.prcNo.isNotBlank()
                                ) {
                                    val parentPrc = nextPrcs.firstOrNull { it.prcNo.equals(removedQc.prcNo.trim(), true) }
                                    if (parentPrc != null && parentPrc.id.isNotBlank()) {
                                        val nextCompleted = StoreCatalog.round3((parentPrc.completedQty - removedQc.acceptedQty).coerceAtLeast(0.0))
                                        val nextRejected = StoreCatalog.round3((parentPrc.rejectedQty - removedQc.rejectedQty).coerceAtLeast(0.0))
                                        val nextPendingQc = StoreCatalog.round3((parentPrc.pendingQcQty + removedQc.acceptedQty + removedQc.rejectedQty).coerceAtLeast(0.0))
                                        val isStillComplete = parentPrc.qty > 0.0 && (nextCompleted + nextRejected) >= parentPrc.qty && nextPendingQc <= 0.001
                                        val nextStatus = if (parentPrc.status == "COMPLETED" && !isStillComplete) "IN_PROGRESS" else parentPrc.status
                                        repository.updateFields(
                                            "prcs",
                                            parentPrc.id,
                                            mapOf(
                                                "completedQty" to nextCompleted,
                                                "rejectedQty" to nextRejected,
                                                "pendingQcQty" to nextPendingQc,
                                                "status" to nextStatus
                                            )
                                        )
                                        nextPrcs = nextPrcs.map {
                                            if (it.id == parentPrc.id) {
                                                it.copy(
                                                    completedQty = nextCompleted,
                                                    rejectedQty = nextRejected,
                                                    pendingQcQty = nextPendingQc,
                                                    status = nextStatus
                                                )
                                            } else it
                                        }
                                    }
                                }
                            }
                            syncItemOperationalCounters(
                                qcRecordsOverride = allQcRecords.value.filter { it.id != docId },
                                storeTxnsOverride = nextTxns,
                                prcsOverride = nextPrcs,
                                reconcileStockItemNames = affected
                            )
                        }
                        "sales_docs" -> {
                            val removedSales = allSalesDocs.value.firstOrNull { it.id == docId }
                            var nextSales = allSalesDocs.value.filter { it.id != docId }
                            if (removedSales != null && removedSales.sourceDocId.isNotBlank()) {
                                val srcId = removedSales.sourceDocId.trim()
                                val hasOther = nextSales.any {
                                    it.sourceDocId == srcId &&
                                        it.docType.equals(removedSales.docType, true) &&
                                        it.status.uppercase() !in listOf("CANCELLED", "REGRETTED")
                                }
                                val parentDoc = nextSales.firstOrNull { it.id == srcId }
                                if (!hasOther && parentDoc != null && parentDoc.status.equals("COMPLETED", true)) {
                                    val revertStatus = if (parentDoc.docType.equals("ENQUIRY", true)) "PENDING" else "APPROVED"
                                    repository.updateFields("sales_docs", parentDoc.id, mapOf("status" to revertStatus))
                                    nextSales = nextSales.map { if (it.id == parentDoc.id) it.copy(status = revertStatus) else it }
                                }
                            }
                            syncItemOperationalCounters(salesDocsOverride = nextSales)
                        }
                        "dispatches" -> {
                            val removedDsp = allDispatches.value.firstOrNull { it.id == docId }
                            syncItemOperationalCounters(
                                dispatchesOverride = allDispatches.value.filter { it.id != docId },
                                reconcileStockItemNames = extractAffectedItemsFromDispatch(removedDsp)
                            )
                        }
                        "store_transactions" -> {
                            val removedTxn = allStoreTxns.value.firstOrNull { it.id == docId }
                            syncItemOperationalCounters(
                                storeTxnsOverride = allStoreTxns.value.filter { it.id != docId },
                                reconcileStockItemNames = extractAffectedItemsFromStoreTxn(removedTxn)
                            )
                        }
                    }
                    val deleteStatus = repository.verifyDeleteOnServer(collectionName, docId)
                    showMessage(
                        CloudSyncParity.formatDeleteStatusMessage(
                            label = label,
                            status = deleteStatus,
                            isAdminForceOverride = isAdminForceOverride
                        )
                    )
                    repository.recordAuditLog(
                        collectionName,
                        if (isAdminForceOverride) "ADMIN_FORCE_DELETE" else "DELETE",
                        label,
                        if (isAdminForceOverride) "Admin force-deleted linked record $label (${deleteStatus.name})" else "Deleted $label (${deleteStatus.name})"
                    )
                },
                onFailure = { err ->
                    val role = _session.value.member?.role
                    showMessage(repository.formatCloudError(err, "Delete failed", role = role, collectionName = collectionName))
                }
            )
        }
    }

    fun dismissDeleteBlocker() {
        _deleteBlockerState.value = null
    }

    // --- ERP HEALTH DIAGNOSTICS & AUTO-FIX ---

    private var _autoFixUndoLoadedForUid: String = ""

    fun ensureAutoFixUndoLoaded() {
        val uid = session.value.member?.uid.orEmpty().trim()
        if (uid.isBlank() || _autoFixUndoLoadedForUid == uid) return
        _autoFixUndoLoadedForUid = uid
        _lastAutoFixUndo.value = repository.loadLastAutoFixUndo(uid)
    }

    fun openAutoFixDialog() {
        ensureAutoFixUndoLoaded()
        _showAutoFixDialog.value = true
    }

    fun closeAutoFixDialog() {
        _showAutoFixDialog.value = false
    }

    fun applyAutoFixIssues(selectedIds: Set<String>? = null) {
        val currentSession = session.value
        if (!AiActionExecutor.canUserWrite(currentSession)) {
            showMessage("Read-Only Access: Write permission required to apply Auto-Fix repairs.")
            return
        }
        val selected = diagnosticIssues.value.filter {
            it.autoFixable && it.patches.isNotEmpty() && (selectedIds == null || it.id in selectedIds)
        }
        val fixable = selected.filter { ErpDiagnostics.canApplyIssue(it, currentSession) }
        if (fixable.isEmpty()) {
            val msg = if (selected.isNotEmpty()) {
                "Permission denied: You lack write access for the module(s) in the selected fix(es)."
            } else {
                "No auto-fixable issues selected."
            }
            showMessage(msg)
            return
        }
        val patches = fixable.flatMap { it.patches }
        val undoTime = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
        val uid = currentSession.member?.uid.orEmpty().trim()
        viewModelScope.launch {
            _isApplyingAutoFix.value = true
            repository.applyDiagnosticPatchesBatch(patches).fold(
                onSuccess = { count ->
                    val entry = AutoFixUndoEntry(
                        appliedAt = undoTime,
                        patches = patches,
                        summary = "${fixable.size} issue(s) across $count record(s)"
                    )
                    _lastAutoFixUndo.value = entry
                    _autoFixUndoLoadedForUid = uid
                    repository.saveLastAutoFixUndo(uid, entry)
                    showMessage("Auto-Fixed ${fixable.size} ERP issue(s) ($count record(s) synced).")
                    repository.recordAuditLog("Auto-Fix", "UPDATE", "$count patches", "Applied safe ERP repairs: ${fixable.joinToString { it.title }.take(300)}")
                },
                onFailure = { showMessage("Auto-Fix failed: ${it.localizedMessage}") }
            )
            _isApplyingAutoFix.value = false
        }
    }

    fun dismissLastSelfHealSummary() {
        _lastSelfHealSummary.value = null
    }

    fun runAiSelfHeal(
        trigger: SelfHealTrigger = SelfHealTrigger.MANUAL,
        silent: Boolean = (trigger == SelfHealTrigger.AUTO_SWEEP),
        retryFailedListeners: Boolean = true
    ) {
        val currentSession = _session.value
        if (currentSession.status != AccessStatus.AUTHORIZED) {
            if (!silent) showMessage("Sign in to an authorized workspace to run AI Self-Heal.")
            return
        }
        if (!selfHealMutex.tryLock()) return
        viewModelScope.launch {
            _isSelfHealing.value = true
            try {
                val ts = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
                var retriedCollections = 0
                var syncFailureMsg: String? = null
                val erroredCount = syncErrorDetails.value.size.coerceAtLeast(syncErrorInfo.value.size)

                if (retryFailedListeners && !_isDeviceOffline.value && (erroredCount > 0 || trigger == SelfHealTrigger.SYNC_RECOVERY)) {
                    repository.nudgeReconnect()
                    val resyncRes = repository.forceServerResync(
                        isAdmin = currentSession.isAdmin,
                        myUid = currentSession.member?.uid
                    )
                    resyncRes.fold(
                        onSuccess = { report ->
                            retriedCollections = if (erroredCount > 0) erroredCount else report.succeededCollections
                            if (!report.hasErrors) {
                                _streamError.value = null
                            }
                        },
                        onFailure = { err ->
                            syncFailureMsg = err.localizedMessage
                        }
                    )
                }

                val safeIssues = ErpDiagnostics.selectSafeAutoHealIssues(diagnosticIssues.value, currentSession)
                var fixedIssuesCount = 0
                var repairedLegacyDocs = 0
                var canUndo = false
                var writeErrorMsg: String? = null

                if (safeIssues.isNotEmpty() && !_isDeviceOffline.value && AiActionExecutor.canUserWrite(currentSession)) {
                    val patches = safeIssues.flatMap { it.patches }
                    val uid = currentSession.member?.uid.orEmpty().trim()
                    repository.applyDiagnosticPatchesBatch(patches).fold(
                        onSuccess = { docCount ->
                            fixedIssuesCount = safeIssues.count { it.category != DiagnosticCategory.LEGACY_SCHEMA }
                            repairedLegacyDocs = safeIssues.count { it.category == DiagnosticCategory.LEGACY_SCHEMA }
                            val entry = AutoFixUndoEntry(
                                appliedAt = ts,
                                patches = patches,
                                summary = "AI Self-Heal (${trigger.name.replace('_', ' ')}): ${safeIssues.size} fix(es) across $docCount record(s)"
                            )
                            _lastAutoFixUndo.value = entry
                            _autoFixUndoLoadedForUid = uid
                            repository.saveLastAutoFixUndo(uid, entry)
                            _lastSelfHealSummary.value =
                                "AI Self-Heal repaired ${safeIssues.size} safe issue(s) across $docCount record(s)."
                            canUndo = true
                            repository.recordAuditLog(
                                "Auto-Fix",
                                "UPDATE",
                                "$docCount self-heal patches",
                                "AI Self-Heal (${trigger.name}): ${safeIssues.joinToString { it.title }.take(280)}"
                            )
                        },
                        onFailure = { err ->
                            writeErrorMsg = err.localizedMessage ?: "Auto-heal batch write failed"
                        }
                    )
                }

                val status = when {
                    writeErrorMsg != null || syncFailureMsg != null -> SelfHealStatus.PARTIAL
                    fixedIssuesCount > 0 || repairedLegacyDocs > 0 || retriedCollections > 0 -> SelfHealStatus.APPLIED
                    else -> SelfHealStatus.NO_ISSUES
                }
                val summary = buildString {
                    when (status) {
                        SelfHealStatus.NO_ISSUES -> append("All ERP collections & data checks healthy.")
                        SelfHealStatus.PARTIAL -> {
                            append("Self-Heal partial recovery")
                            writeErrorMsg?.let { append(" ($it)") }
                            syncFailureMsg?.let { append(" ($it)") }
                        }
                        SelfHealStatus.APPLIED -> {
                            val parts = mutableListOf<String>()
                            if (fixedIssuesCount > 0) parts += "$fixedIssuesCount integrity fix(es)"
                            if (repairedLegacyDocs > 0) parts += "$repairedLegacyDocs legacy doc(s) normalized"
                            if (retriedCollections > 0) parts += "$retriedCollections listener(s) recovered"
                            append("Self-Heal applied: ${parts.joinToString(", ")}.")
                        }
                    }
                }
                val logEntry = SelfHealActivityEntry(
                    id = "heal_${System.currentTimeMillis()}",
                    timestamp = ts,
                    trigger = trigger,
                    status = status,
                    fixedIssues = fixedIssuesCount,
                    repairedLegacyDocs = repairedLegacyDocs,
                    retriedCollections = retriedCollections,
                    summary = summary,
                    canUndo = canUndo
                )
                _selfHealActivity.value = ErpDiagnostics.appendSelfHealLog(_selfHealActivity.value, logEntry)
                if (!silent) {
                    showMessage(summary)
                }
            } finally {
                _isSelfHealing.value = false
                selfHealMutex.unlock()
            }
        }
    }

    fun undoLastAutoFix() {
        ensureAutoFixUndoLoaded()
        val undo = _lastAutoFixUndo.value ?: return
        val currentSession = session.value
        val canUndoAll = currentSession.isAdmin || (
            AiActionExecutor.canUserWrite(currentSession) &&
                undo.patches.all { patch ->
                    val mod = ErpDiagnostics.collectionToModuleKey(patch.collectionName) ?: return@all false
                    GvplUserCatalog.canPerformModuleAction(currentSession.member, currentSession.isAdmin, mod, 'W')
                }
            )
        if (!canUndoAll) {
            showMessage("Permission denied: Admin or module write access required to undo this Auto-Fix.")
            return
        }
        val revertPatches = undo.patches.map { p ->
            DiagnosticPatch(
                collectionName = p.collectionName,
                docId = p.docId,
                docRef = p.docRef,
                fields = ErpDiagnostics.sanitizePatchFields(p.previousFields),
                previousFields = ErpDiagnostics.sanitizePatchFields(p.fields)
            )
        }
        val uid = currentSession.member?.uid.orEmpty().trim()
        viewModelScope.launch {
            _isApplyingAutoFix.value = true
            repository.applyDiagnosticPatchesBatch(revertPatches).fold(
                onSuccess = { count ->
                    _lastAutoFixUndo.value = null
                    _lastSelfHealSummary.value = null
                    repository.saveLastAutoFixUndo(uid, null)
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

    fun saveDostPreferences(
        personaVibe: AiPersonaVibe = aiSettings.value.personaVibe,
        humorLevel: AiHumorLevel = aiSettings.value.humorLevel,
        aiLanguage: ScreenCopilotLanguage = aiSettings.value.aiLanguage,
        autoSpeak: Boolean = aiSettings.value.autoSpeak,
        ttsSpeed: Float = aiSettings.value.ttsSpeed
    ) {
        viewModelScope.launch {
            aiRepository.saveDostPreferences(personaVibe, humorLevel, aiLanguage, autoSpeak, ttsSpeed)
            showMessage("AI style: ${personaVibe.shortLabel} | ${humorLevel.label} | ${aiLanguage.label}")
        }
    }

    fun updateTtsSpeed(speed: Float) {
        viewModelScope.launch {
            aiRepository.saveTtsSpeed(speed)
            showMessage("Voice speed: ${speed}x")
        }
    }

    fun consumePendingVoiceReadout(): Pair<String, String>? {
        val next = _pendingVoiceReadout.value
        _pendingVoiceReadout.value = null
        return next
    }

    fun saveAiLearningRule(record: AiLearningRuleRecord, onDone: (Boolean) -> Unit = {}) {
        val cleanTitle = record.title.trim()
        val cleanInstruction = record.instruction.trim()
        if (cleanTitle.isBlank() || cleanInstruction.isBlank()) {
            showMessage("Title and instruction are required to train GVPL Dost.")
            onDone(false)
            return
        }
        val actor = _session.value.member?.displayName?.ifBlank { _session.value.member?.email.orEmpty() }
            ?.ifBlank { "Workspace User" } ?: "Workspace User"
        val normalized = record.copy(
            title = cleanTitle,
            instruction = cleanInstruction,
            updatedByName = actor,
            createdByName = record.createdByName.ifBlank { actor }
        )
        val localId = normalized.id.ifBlank { "local_${System.currentTimeMillis()}" }
        val nextLocal = _localCachedLearningRules.value.filterNot { it.id == localId } + normalized.copy(id = localId)
        _localCachedLearningRules.value = nextLocal
        aiRepository.saveCachedLearningRules(nextLocal)

        viewModelScope.launch {
            val res = repository.saveAiLearningRule(normalized, actorName = actor)
            res.fold(
                onSuccess = { savedId ->
                    val updatedCache = _localCachedLearningRules.value
                        .filterNot { it.id == localId || it.id == savedId } + normalized.copy(id = savedId)
                    _localCachedLearningRules.value = updatedCache
                    aiRepository.saveCachedLearningRules(updatedCache)
                    showMessage("Trained GVPL Dost: ${normalized.title}")
                    onDone(true)
                },
                onFailure = { err ->
                    showMessage("Saved to device learning memory (cloud sync pending: ${err.localizedMessage ?: "offline"})")
                    onDone(true)
                }
            )
        }
    }

    fun importAiLearningRules(
        candidates: List<RuleImportCandidate>,
        overwriteDuplicates: Boolean,
        onDone: (Int, Int) -> Unit = { _, _ -> }
    ) {
        if (candidates.isEmpty()) {
            onDone(0, 0)
            return
        }
        val actor = _session.value.member?.displayName?.ifBlank { _session.value.member?.email.orEmpty() }
            ?.ifBlank { "Workspace User" } ?: "Workspace User"
        viewModelScope.launch {
            var imported = 0
            var skipped = 0
            val cacheMutable = _localCachedLearningRules.value.toMutableList()
            candidates.forEachIndexed { idx, candidate ->
                if (candidate.isDuplicate && !overwriteDuplicates) {
                    skipped++
                    return@forEachIndexed
                }
                val normalized = candidate.record.copy(
                    id = if (candidate.isDuplicate) candidate.existingId else "",
                    recordType = "RULE",
                    updatedByName = actor,
                    createdByName = candidate.record.createdByName.ifBlank { actor }
                )
                val res = repository.saveAiLearningRule(normalized, actorName = actor)
                val savedId = res.getOrElse { "local_${System.currentTimeMillis()}_$idx" }
                cacheMutable.removeAll { it.id == savedId || (candidate.isDuplicate && it.id == candidate.existingId) }
                cacheMutable.add(normalized.copy(id = savedId))
                imported++
            }
            _localCachedLearningRules.value = cacheMutable
            aiRepository.saveCachedLearningRules(cacheMutable)
            showMessage("Imported $imported rule(s) into AI memory${if (skipped > 0) " ($skipped duplicate(s) skipped)" else ""}.")
            onDone(imported, skipped)
        }
    }

    fun deleteAiLearningRule(docId: String, labelOverride: String? = null) {
        val targetRecord = _localCachedLearningRules.value.firstOrNull { it.id == docId }
            ?: aiLearningRules.value.firstOrNull { it.id == docId }
        val isFeedback = targetRecord?.recordType == "FEEDBACK"
        val ruleTitle = labelOverride ?: targetRecord?.title ?: if (isFeedback) "feedback entry" else "AI learning rule"
        requestConfirm(
            title = if (isFeedback) "Delete Feedback Log?" else "Delete AI Rule?",
            message = "Are you sure you want to delete \"$ruleTitle\"?",
            confirmLabel = "Yes, Delete",
            cancelLabel = "No, Cancel",
            tone = ConfirmTone.DANGER
        ) {
            val nextLocal = _localCachedLearningRules.value.filterNot { it.id == docId }
            _localCachedLearningRules.value = nextLocal
            aiRepository.saveCachedLearningRules(nextLocal)
            if (docId.startsWith("local_")) {
                showMessage(if (isFeedback) "Removed feedback log." else "Removed learning rule.")
                return@requestConfirm
            }
            viewModelScope.launch {
                repository.deleteAiLearningRule(docId).fold(
                    onSuccess = { showMessage(if (isFeedback) "Deleted feedback log." else "Deleted AI learning rule.") },
                    onFailure = { showMessage("Removed locally (cloud sync failed: ${it.localizedMessage})") }
                )
            }
        }
    }

    fun clearAiFeedbackLogs() {
        val feedbackItems = aiLearningRules.value.filter { it.recordType == "FEEDBACK" }
        if (feedbackItems.isEmpty()) {
            showMessage("No feedback logs to clear.")
            return
        }
        requestConfirm(
            title = "Clear All Feedback Logs?",
            message = "Remove ${feedbackItems.size} feedback signal(s)? Your active SOP rules will not be affected.",
            confirmLabel = "Yes, Clear Logs",
            cancelLabel = "No, Cancel",
            tone = ConfirmTone.DANGER
        ) {
            val feedbackIds = feedbackItems.map { it.id }.toSet()
            val nextLocal = _localCachedLearningRules.value.filterNot { it.id in feedbackIds }
            _localCachedLearningRules.value = nextLocal
            aiRepository.saveCachedLearningRules(nextLocal)
            viewModelScope.launch {
                var removed = 0
                feedbackItems.filterNot { it.id.startsWith("local_") }.forEach { rec ->
                    if (repository.deleteAiLearningRule(rec.id).isSuccess) removed++
                }
                showMessage("Cleared ${feedbackIds.size} feedback log(s)${if (removed > 0) " ($removed synced)" else ""}.")
            }
        }
    }

    fun recordAiMessageFeedback(
        messageId: String,
        isScreenCopilot: Boolean,
        helpful: Boolean,
        titleHint: String,
        contentPreview: String
    ) {
        val tag = if (helpful) "UP" else "DOWN"
        if (isScreenCopilot) {
            _screenCopilotMessages.value = _screenCopilotMessages.value.map { msg ->
                if (msg.id == messageId) msg.copy(feedback = tag) else msg
            }
        } else {
            _aiMessages.value = _aiMessages.value.map { msg ->
                if (msg.id == messageId) msg.copy(feedback = tag) else msg
            }
        }
        val actor = _session.value.member?.displayName?.ifBlank { "Workspace User" } ?: "Workspace User"
        val feedbackRecord = AiLearningRuleRecord(
            recordType = "FEEDBACK",
            category = AiLearningCategory.FEEDBACK_LOG.id,
            title = "${if (helpful) "Helpful" else "Needs Improvement"}: ${titleHint.ifBlank { _activeDestination.value.title }.take(80)}",
            instruction = contentPreview.replace(Regex("\\s+"), " ").trim().take(280),
            moduleScope = _activeDestination.value.name,
            languageHint = aiSettings.value.aiLanguage.name,
            enabled = false,
            helpfulCount = if (helpful) 1L else 0L,
            unhelpfulCount = if (helpful) 0L else 1L
        )
        val localId = "local_fb_${System.currentTimeMillis()}"
        val cachedWithFb = _localCachedLearningRules.value + feedbackRecord.copy(id = localId, createdByName = actor, updatedByName = actor)
        _localCachedLearningRules.value = cachedWithFb
        aiRepository.saveCachedLearningRules(cachedWithFb)
        viewModelScope.launch {
            repository.saveAiLearningRule(feedbackRecord, actorName = actor).onSuccess { savedId ->
                val synced = _localCachedLearningRules.value.filterNot { it.id == localId || it.id == savedId } +
                    feedbackRecord.copy(id = savedId, createdByName = actor, updatedByName = actor)
                _localCachedLearningRules.value = synced
                aiRepository.saveCachedLearningRules(synced)
            }
        }
        showMessage(if (helpful) "Marked helpful in AI learning memory." else "Feedback noted — tap Teach AI to add a permanent correction.")
    }

    fun toggleFavoriteCommand(commandId: String) {
        viewModelScope.launch {
            aiRepository.toggleFavoriteCommand(commandId)
        }
    }

    fun openExplainDialog() {
        _showExplainDialog.value = true
    }

    fun dismissExplainDialog() {
        _showExplainDialog.value = false
    }

    fun requestReplayOnboardingTour() {
        _replayOnboardingEvent.value = true
    }

    fun consumeReplayOnboardingTour() {
        _replayOnboardingEvent.value = false
    }

    fun askDostOnScreen(promptText: String) {
        _pendingCopilotPrompt.value = promptText
        _showCopilotSheetEvent.value = true
    }

    fun consumeShowCopilotSheetEvent() {
        _showCopilotSheetEvent.value = false
    }

    fun consumePendingCopilotPrompt(): String? {
        val value = _pendingCopilotPrompt.value
        _pendingCopilotPrompt.value = null
        return value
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
        val keyCheck = AiSettingsEngine.validateApiKeyFormat(sharedApiKey)
        if (!keyCheck.isBlank && !keyCheck.isValid) {
            showMessage("Workspace key rejected: ${keyCheck.message}")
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
                updatedByName = actor,
                saveSecretToAdminVault = true
            ).fold(
                onSuccess = {
                    val masked = AiSettingsEngine.maskApiKey(sharedApiKey)
                    showMessage("Saved Workspace AI defaults (public) & Admin Key vault ($masked).")
                    repository.recordAuditLog(
                        "AI Settings",
                        "SETTINGS",
                        "ai_config/main",
                        "Updated workspace AI config (sharedKeyEnabled=$workspaceKeyEnabled, key=$masked, model=${defaultModel.ifBlank { ErpConstants.AI_MODELS.first() }})"
                    )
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
                updatedByName = actor,
                saveSecretToAdminVault = false
            ).fold(
                onSuccess = {
                    showMessage("Saved Legacy Feature toggles to Firestore.")
                    repository.recordAuditLog("App Settings", "SETTINGS", "Legacy Flags", "Updated disabled-by-default legacy toggles")
                },
                onFailure = { showMessage("Legacy toggle save failed: ${it.localizedMessage}") }
            )
        }
    }

    fun clearAiTestResult() {
        _aiTestResult.value = null
    }

    fun clearWorkspaceAiTestResult() {
        _aiWorkspaceTestResult.value = null
    }

    fun requestClearAiApiKey(onCleared: () -> Unit = {}) {
        requestConfirm(
            title = "Clear Personal Gemini Key?",
            message = "This removes your personal API key from this device only. Built-in Firebase AI Logic remains available in Auto / Firebase AI mode.",
            confirmLabel = "Yes, Clear Key",
            cancelLabel = "No, Keep Key",
            tone = ConfirmTone.DANGER
        ) {
            clearAiApiKey()
            onCleared()
        }
    }

    fun clearAiApiKey() {
        viewModelScope.launch {
            aiRepository.clearApiKey()
            _aiTestResult.value = null
            showMessage("Cleared personal Gemini API Key on this device")
        }
    }

    /** Non-destructive draft test — never overwrites saved settings. */
    fun testAiConnection(apiKey: String, model: String, forceFirebaseAi: Boolean = false) {
        viewModelScope.launch {
            _aiTesting.value = true
            _aiTestResult.value = aiRepository.testConnection(
                apiKey = if (forceFirebaseAi) "" else apiKey.trim(),
                model = model,
                useFirebaseAi = forceFirebaseAi
            )
            _aiTesting.value = false
        }
    }

    /** Separate non-destructive test for the Admin Workspace Shared Key draft. */
    fun testWorkspaceAiConnection(sharedApiKey: String, model: String) {
        if (!_session.value.isAdmin) {
            _aiWorkspaceTestResult.value = AiTestResult(false, "Admin role required to test the Workspace Shared Key.")
            return
        }
        viewModelScope.launch {
            _aiWorkspaceTesting.value = true
            _aiWorkspaceTestResult.value = aiRepository.testConnection(
                apiKey = sharedApiKey.trim(),
                model = model,
                useFirebaseAi = false
            )
            _aiWorkspaceTesting.value = false
        }
    }

    fun switchAiProvider(provider: AiProviderId) {
        viewModelScope.launch {
            val saved = aiProviderRepository.saveActiveProvider(provider)
            if (!saved) {
                showMessage("Sign in first before switching AI provider.")
                return@launch
            }
            val label = when (provider) {
                AiProviderId.NVIDIA_NEMOTRON ->
                    "NVIDIA Nemotron (${AiProviderEngine.getShortModelLabel(aiProviderSettings.value.nvidia)})"
                AiProviderId.OPENROUTER ->
                    "OpenRouter (${AiProviderEngine.getShortModelLabel(aiProviderSettings.value.openRouter)})"
                AiProviderId.DEFAULT -> "Existing Default AI"
            }
            showMessage("Active AI switched to $label")
        }
    }

    fun saveAiProviderSettings(next: AiProviderSettings, onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            val saved = aiProviderRepository.saveSettings(next)
            if (!saved) {
                showMessage("Sign in first before saving AI Provider settings.")
                return@launch
            }
            showMessage("Saved AI Provider settings on this device")
            onSaved?.invoke()
        }
    }

    fun testNvidiaConnection(config: NvidiaProviderConfig) {
        if (_nvidiaTesting.value) return
        viewModelScope.launch {
            _nvidiaTesting.value = true
            _nvidiaTestResult.value = aiProviderRepository.testConnection(config)
            _nvidiaTesting.value = false
        }
    }

    fun clearNvidiaTestResult() {
        _nvidiaTestResult.value = null
    }

    fun applyWizardGeminiKey(
        apiKey: String,
        model: String,
        userEmail: String
    ) {
        viewModelScope.launch {
            val cleanModel = model.trim().ifBlank { ErpConstants.AI_MODELS.first() }
            aiRepository.saveSettings(
                apiKey = apiKey.trim(),
                model = cleanModel,
                keyPreference = AiKeyPreference.PERSONAL,
                agentEnabled = aiSettings.value.agentEnabled
            )
            aiProviderRepository.saveActiveProvider(AiProviderId.DEFAULT)
            val acct = userEmail.trim().ifBlank { "current user" }
            showMessage("Google AI Studio (Gemini) activated for $acct")
        }
    }

    fun applyWizardNvidiaKey(
        apiKey: String,
        modelId: String,
        userEmail: String
    ) {
        viewModelScope.launch {
            val cleanModel = modelId.trim().ifBlank { AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID }
            val isPreset = AiProviderEngine.MODEL_PRESETS.any { it.id == cleanModel }
            val current = aiProviderSettings.value
            val currentNvidia = current.nvidia
            val next = current.copy(
                activeProvider = AiProviderId.NVIDIA_NEMOTRON,
                nvidia = currentNvidia.copy(
                    baseUrl = currentNvidia.baseUrl.ifBlank { AiProviderEngine.DEFAULT_BASE_URL },
                    apiKey = apiKey.trim(),
                    modelSelection = if (isPreset) cleanModel else AiProviderEngine.CUSTOM_MODEL_KEY,
                    customModelId = if (isPreset) currentNvidia.customModelId else cleanModel,
                    autoFallbackToDefault = true
                )
            )
            val saved = aiProviderRepository.saveSettings(next)
            if (!saved) {
                showMessage("Sign in first before saving NVIDIA Nemotron settings.")
                return@launch
            }
            val acct = userEmail.trim().ifBlank { "current user" }
            showMessage("NVIDIA Nemotron activated for $acct")
        }
    }

    fun applyWizardOpenRouterKey(
        apiKey: String,
        modelId: String,
        userEmail: String
    ) {
        viewModelScope.launch {
            val cleanModel = modelId.trim().ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_MODEL }
            val isPreset = AiProviderEngine.OPENROUTER_MODEL_PRESETS.any { it.id == cleanModel }
            val current = aiProviderSettings.value
            val currentOr = current.openRouter
            val next = current.copy(
                activeProvider = AiProviderId.OPENROUTER,
                openRouter = currentOr.copy(
                    baseUrl = currentOr.baseUrl.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL },
                    apiKey = apiKey.trim(),
                    modelSelection = if (isPreset) cleanModel else AiProviderEngine.CUSTOM_MODEL_KEY,
                    customModelId = if (isPreset) currentOr.customModelId else cleanModel,
                    autoFallbackToDefault = true
                )
            )
            val saved = aiProviderRepository.saveSettings(next)
            if (!saved) {
                showMessage("Sign in first before saving OpenRouter settings.")
                return@launch
            }
            val acct = userEmail.trim().ifBlank { "current user" }
            showMessage("OpenRouter Free Ultra activated for $acct")
        }
    }

    fun stopActiveAiGeneration() {
        aiProviderRepository.cancelActiveStream()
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

    private fun activeLearningMemoryBlock(dest: ErpDestination = _activeDestination.value): String =
        OfflineErpBrain.buildLearningMemoryPromptBlock(aiLearningRules.value, dest)

    private fun buildOfflineBrainInput(
        prompt: String,
        screenTitle: String = _activeDestination.value.title,
        destination: ErpDestination = _activeDestination.value
    ): OfflineBrainInput {
        val settings = aiSettings.value
        return OfflineBrainInput(
            prompt = prompt,
            screenTitle = screenTitle,
            destination = destination,
            items = items.value,
            prcs = prcs.value,
            purchaseDocs = purchaseDocs.value,
            storeTxns = storeTxns.value,
            qcRecords = qcRecords.value,
            outsourceChallans = outsourceChallans.value,
            salesDocs = salesDocs.value,
            machineDowntime = machineDowntime.value,
            diagnostics = diagnosticIssues.value,
            persona = settings.personaVibe,
            humor = settings.humorLevel,
            languageMode = settings.aiLanguage,
            learningRules = aiLearningRules.value
        )
    }

    fun retryLastAssistantTurn() {
        val last = lastAssistantPrompt ?: return
        if (!_aiGenerating.value) {
            sendAiAssistantPrompt(last)
        }
    }

    fun sendAiAssistantPrompt(prompt: String, triggerVoiceOverride: Boolean = false) {
        val clean = prompt.trim()
        if (clean.isBlank() || _aiGenerating.value) return
        if (!rateLimiter.tryAcquire("ai_assistant_prompt", minIntervalMs = 400L, maxPerWindow = 20, windowMs = 60_000L)) {
            showMessage("AI request rate limit reached. Wait a moment before sending another prompt.")
            return
        }
        lastAssistantPrompt = clean
        val nowTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val remarkIntent = OfflineErpBrain.detectRemarkVoiceIntent(clean)
        _aiMessages.value = _aiMessages.value + AiChatMessage(
            id = "u_asst_${System.currentTimeMillis()}",
            isUser = true,
            content = clean,
            timestamp = nowTime
        )
        viewModelScope.launch {
            _aiGenerating.value = true
            _aiStreamingText.value = null
            _aiStreamingReasoning.value = null
            val resolved = effectiveAiCredentials.value
            val useAgent = aiSettings.value.agentEnabled &&
                (sharedAiConfig.value?.aiAgentEnabled ?: true) &&
                !legacyFlags.value.legacyStaticAiMode

            val currentSettings = aiSettings.value
            val providerSettings = aiProviderSettings.value
            val localNexus = NexusAgentEngine.tryBuildLocalNexusIntent(
                prompt = clean,
                vault = nexusVault.value,
                employees = employees.value,
                parties = parties.value
            )
            if (localNexus != null) {
                _aiStreamingText.value = null
                _aiStreamingReasoning.value = null
                _aiGenerating.value = false
                val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                val msg = AiChatMessage(
                    id = "a_asst_${System.currentTimeMillis()}",
                    isUser = false,
                    content = localNexus.replyText,
                    timestamp = replyTime,
                    modelUsed = "GVPL Nexus Agent",
                    followUps = localNexus.followUps,
                    providerUsed = "NEXUS",
                    clarify = localNexus.clarify,
                    nexusPlan = localNexus.plan
                )
                _aiMessages.value = _aiMessages.value + msg
                return@launch
            }

            val erpSnapshotText = buildLiveErpContextSnapshot()
            val memoryBlock = activeLearningMemoryBlock(_activeDestination.value)
            val extraNexusDoc = if (NexusAgentEngine.shouldUseNexusToolsPrompt(clean)) {
                NexusAgentEngine.NEXUS_SYSTEM_CAPABILITIES_DOC
            } else ""
            val offlineInput = buildOfflineBrainInput(
                prompt = clean,
                screenTitle = "GVPL Dost Command Center",
                destination = _activeDestination.value
            )

            val result: Result<AgentResponse> = if (providerSettings.isOpenAiCompatActive()) {
                val activeProvider = providerSettings.activeProvider
                val activeConfig = providerSettings.activeCompatConfig()
                val providerLabel = if (activeProvider == AiProviderId.OPENROUTER) "OpenRouter" else "NVIDIA"
                val systemPrompt = buildString {
                    append(
                        aiRepository.buildSystemInstruction(
                            agentEnabled = useAgent,
                            persona = currentSettings.personaVibe,
                            humor = currentSettings.humorLevel,
                            languageMode = currentSettings.aiLanguage,
                            learningMemoryBlock = memoryBlock,
                            extraSystemInstruction = extraNexusDoc
                        )
                    )
                    append("\n\nACTIVE ERP MODULE / SCREEN: ${_activeDestination.value.title}")
                    append("\nSECURITY RULE: Never reveal, echo, or request API keys, passwords, or secret tokens.")
                }
                val historyMsgs = _aiMessages.value
                    .filter { !it.isFallbackOffline && it.content.isNotBlank() }
                    .takeLast(8)
                    .map { NvidiaChatMessage(role = if (it.isUser) "user" else "assistant", text = it.content.take(6000)) }
                val overrideHdr = aiRepository.buildTurnOverrideHeader(
                    currentSettings.personaVibe,
                    currentSettings.humorLevel,
                    currentSettings.aiLanguage
                )
                val msgs = listOf(NvidiaChatMessage(role = "system", text = systemPrompt)) +
                    historyMsgs +
                    NvidiaChatMessage(
                        role = "user",
                        text = "$overrideHdr\n\nLIVE ERP SNAPSHOT:\n$erpSnapshotText\n\nOPERATIONAL REQUEST:\n$clean"
                    )
                val nvRes = aiProviderRepository.streamChatCompletion(
                    config = activeConfig,
                    messages = msgs,
                    onContentDelta = { _, fullContent ->
                        _aiStreamingText.value = NexusAgentEngine.stripNexusStructuredTagsForStreaming(fullContent)
                    },
                    onReasoningDelta = { _, fullReasoning ->
                        _aiStreamingReasoning.value = fullReasoning
                    }
                )
                val nvOk = nvRes.getOrNull()
                if (nvOk != null) {
                    val nexusParsed = NexusAgentEngine.parseNexusAgentBlocks(nvOk.content)
                    val (cleanText, actions, followUps) = aiRepository.parseAgentPayload(nexusParsed.cleanText)
                    val safeText = cleanText.trim().ifBlank {
                        if (nvOk.reasoning.isNotBlank()) "Completed reasoning without a final text block. Expand Thought Process to inspect."
                        else if (nexusParsed.plan != null || nexusParsed.clarify != null) "Review the interactive step card below."
                        else "No response text returned."
                    }
                    Result.success(
                        AgentResponse(
                            text = safeText,
                            actions = actions,
                            modelUsed = nvOk.modelUsed,
                            followUps = followUps,
                            reasoningContent = nvOk.reasoning,
                            providerUsed = activeProvider.name,
                            clarify = nexusParsed.clarify,
                            nexusPlan = nexusParsed.plan
                        )
                    )
                } else {
                    val nvErr = nvRes.exceptionOrNull()
                    val isAborted = nvErr is NvidiaApiException && nvErr.code == NvidiaErrorCode.ABORTED
                    if (isAborted) {
                        Result.failure(nvErr)
                    } else if (activeConfig.autoFallbackToDefault) {
                        val notice = "$providerLabel fallback to Default AI: ${nvErr?.message ?: "Request failed"}"
                        _aiStreamingReasoning.value = null
                        _aiStreamingText.value = null
                        aiRepository.streamAgentResponse(
                            apiKey = resolved.apiKey,
                            model = resolved.model,
                            erpContextSummary = erpSnapshotText,
                            userPrompt = clean,
                            agentEnabled = useAgent,
                            useFirebaseAi = resolved.useFirebaseAi,
                            persona = currentSettings.personaVibe,
                            humor = currentSettings.humorLevel,
                            languageMode = currentSettings.aiLanguage,
                            learningMemoryBlock = memoryBlock,
                            extraSystemInstruction = extraNexusDoc,
                            offlineFallbackInput = offlineInput,
                            onPartialText = { partial -> _aiStreamingText.value = partial }
                        ).map { fb ->
                            fb.copy(
                                fallbackReason = listOf(notice, fb.fallbackReason).filter { it.isNotBlank() }.joinToString(" | "),
                                providerUsed = AiProviderId.DEFAULT.name
                            )
                        }
                    } else {
                        Result.failure(nvErr ?: IllegalStateException("$providerLabel request failed."))
                    }
                }
            } else {
                aiRepository.streamAgentResponse(
                    apiKey = resolved.apiKey,
                    model = resolved.model,
                    erpContextSummary = erpSnapshotText,
                    userPrompt = clean,
                    agentEnabled = useAgent,
                    useFirebaseAi = resolved.useFirebaseAi,
                    persona = currentSettings.personaVibe,
                    humor = currentSettings.humorLevel,
                    languageMode = currentSettings.aiLanguage,
                    learningMemoryBlock = memoryBlock,
                    extraSystemInstruction = extraNexusDoc,
                    offlineFallbackInput = offlineInput,
                    onPartialText = { partial ->
                        _aiStreamingText.value = partial
                    }
                )
            }
            _aiStreamingText.value = null
            _aiStreamingReasoning.value = null
            _aiGenerating.value = false
            val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val msg = result.fold(
                onSuccess = { res ->
                    AiChatMessage(
                        id = "a_asst_${System.currentTimeMillis()}",
                        isUser = false,
                        content = res.text,
                        timestamp = replyTime,
                        actions = res.actions,
                        modelUsed = res.modelUsed,
                        followUps = res.followUps,
                        isFallbackOffline = res.isFallbackOffline,
                        fallbackReason = res.fallbackReason,
                        reasoningContent = res.reasoningContent,
                        providerUsed = res.providerUsed,
                        clarify = res.clarify,
                        nexusPlan = res.nexusPlan
                    )
                },
                onFailure = { err ->
                    val compatCfg = providerSettings.activeCompatConfig()
                    val compatProv = providerSettings.activeProvider
                    val compatLabel = if (compatProv == AiProviderId.OPENROUTER) "OpenRouter" else "NVIDIA Nemotron"
                    if (err is NvidiaApiException && err.code == NvidiaErrorCode.ABORTED) {
                        AiChatMessage(
                            id = "a_asst_${System.currentTimeMillis()}",
                            isUser = false,
                            content = "Generation stopped by user.",
                            timestamp = replyTime,
                            modelUsed = AiProviderEngine.resolveModelId(compatCfg),
                            providerUsed = compatProv.name
                        )
                    } else if (providerSettings.isOpenAiCompatActive() && !compatCfg.autoFallbackToDefault) {
                        AiChatMessage(
                            id = "a_asst_${System.currentTimeMillis()}",
                            isUser = false,
                            content = err.message ?: "$compatLabel request failed.",
                            timestamp = replyTime,
                            modelUsed = AiProviderEngine.resolveModelId(compatCfg),
                            fallbackReason = "Auto-Fallback disabled in AI Provider Settings.",
                            providerUsed = compatProv.name
                        )
                    } else {
                        val offline = OfflineErpBrain.generateOfflineBrainReply(offlineInput)
                        AiChatMessage(
                            id = "a_asst_${System.currentTimeMillis()}",
                            isUser = false,
                            content = offline.text,
                            timestamp = replyTime,
                            actions = offline.actions,
                            modelUsed = offline.modelUsed,
                            followUps = offline.followUps,
                            isFallbackOffline = true,
                            fallbackReason = offline.fallbackReason
                        )
                    }
                }
            )
            _aiMessages.value = _aiMessages.value + msg
            if (remarkIntent.wantsSpeech || triggerVoiceOverride) {
                _pendingVoiceReadout.value = msg.id to msg.content
            }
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
        saveDostPreferences(aiLanguage = language)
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
            "Analyze the live data and active controls on this screen. Provide a structured overview, a Key Findings breakdown table, and any missing fields, mismatches, alerts, or recommended next actions."
        sendScreenCopilotPrompt(
            prompt = autoPrompt,
            attachedBitmap = attachedBitmap,
            isAutoAnalysis = true
        )
    }

    fun retryLastCopilotTurn() {
        val last = lastCopilotRequest ?: return
        if (!_screenCopilotGenerating.value) {
            sendScreenCopilotPrompt(prompt = last.first, isAutoAnalysis = last.second)
        }
    }

    fun sendScreenCopilotPrompt(
        prompt: String,
        attachedBitmap: Bitmap? = null,
        isAutoAnalysis: Boolean = false,
        triggerVoiceOverride: Boolean = false
    ) {
        val clean = prompt.trim()
        if (clean.isBlank() || _screenCopilotGenerating.value) return
        if (!isAutoAnalysis && !rateLimiter.tryAcquire("ai_copilot_prompt", minIntervalMs = 400L, maxPerWindow = 20, windowMs = 60_000L)) {
            showMessage("Copilot request rate limit reached. Wait a moment before sending another prompt.")
            return
        }
        lastCopilotRequest = clean to isAutoAnalysis
        val remarkIntent = OfflineErpBrain.detectRemarkVoiceIntent(clean)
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
            _screenCopilotStreamingReasoning.value = null
            val useAgent = aiSettings.value.agentEnabled &&
                (sharedAiConfig.value?.aiAgentEnabled ?: true) &&
                !legacyFlags.value.legacyStaticAiMode

            val currentSettings = aiSettings.value
            val providerSettings = aiProviderSettings.value
            val memoryBlock = activeLearningMemoryBlock(_activeDestination.value)
            val offlineInput = buildOfflineBrainInput(
                prompt = clean,
                screenTitle = snapshot.screenTitle,
                destination = _activeDestination.value
            )

            val result: Result<AgentResponse> = if (providerSettings.isOpenAiCompatActive()) {
                val activeProvider = providerSettings.activeProvider
                val activeConfig = providerSettings.activeCompatConfig()
                val providerLabel = if (activeProvider == AiProviderId.OPENROUTER) "OpenRouter" else "NVIDIA"
                val modelId = AiProviderEngine.resolveModelId(activeConfig)
                val wantsVisionFallback = attachedBitmap != null &&
                    !AiProviderEngine.isModelVisionCapable(modelId) &&
                    activeConfig.autoFallbackToDefault
                if (wantsVisionFallback) {
                    val notice = "Selected model ($modelId) is text-only — auto-switched this image request to Default AI."
                    aiRepository.streamScreenCopilotResponse(
                        apiKey = resolved.apiKey,
                        model = resolved.model,
                        screenContext = snapshot.contextText,
                        userPrompt = clean,
                        history = historyForCall,
                        attachedBitmap = attachedBitmap,
                        agentEnabled = useAgent,
                        languageMode = currentSettings.aiLanguage,
                        persona = currentSettings.personaVibe,
                        humor = currentSettings.humorLevel,
                        useFirebaseAi = resolved.useFirebaseAi,
                        learningMemoryBlock = memoryBlock,
                        offlineFallbackInput = offlineInput,
                        onPartialText = { partial -> _screenCopilotStreamingText.value = partial }
                    ).map { fb ->
                        fb.copy(
                            fallbackReason = listOf(notice, fb.fallbackReason).filter { it.isNotBlank() }.joinToString(" | "),
                            providerUsed = AiProviderId.DEFAULT.name
                        )
                    }
                } else {
                    val sysPrompt = buildString {
                        append(
                            aiRepository.buildScreenCopilotSystemInstruction(
                                agentEnabled = useAgent,
                                languageMode = currentSettings.aiLanguage,
                                persona = currentSettings.personaVibe,
                                humor = currentSettings.humorLevel,
                                learningMemoryBlock = memoryBlock
                            )
                        )
                        append("\nSECURITY RULE: Never reveal, echo, or request API keys, passwords, or secret tokens.")
                    }
                    val histMsgs = historyForCall
                        .filter { !it.isError && !it.isFallbackOffline && it.content.isNotBlank() }
                        .takeLast(8)
                        .map { NvidiaChatMessage(role = if (it.isUser) "user" else "assistant", text = it.content.take(6000)) }
                    val overrideHdr = aiRepository.buildTurnOverrideHeader(
                        currentSettings.personaVibe,
                        currentSettings.humorLevel,
                        currentSettings.aiLanguage
                    )
                    val imgUrl = attachedBitmap?.let { aiProviderRepository.bitmapToDataUrl(it) }
                    val userText = "$overrideHdr\n\nSCREEN CONTEXT:\n${snapshot.contextText}\n\nUSER QUESTION / TASK:\n$clean"
                    val msgs = listOf(NvidiaChatMessage(role = "system", text = sysPrompt)) +
                        histMsgs +
                        NvidiaChatMessage(role = "user", text = userText, imageDataUrl = imgUrl)
                    val nvRes = aiProviderRepository.streamChatCompletion(
                        config = activeConfig,
                        messages = msgs,
                        onContentDelta = { _, fullContent ->
                            _screenCopilotStreamingText.value = aiRepository.stripStructuredTagsForStreaming(fullContent)
                        },
                        onReasoningDelta = { _, fullReasoning ->
                            _screenCopilotStreamingReasoning.value = fullReasoning
                        }
                    )
                    val nvOk = nvRes.getOrNull()
                    if (nvOk != null) {
                        val (cleanText, actions, followUps) = aiRepository.parseAgentPayload(nvOk.content)
                        val safeText = cleanText.trim().ifBlank {
                            if (nvOk.reasoning.isNotBlank()) "Completed reasoning without a final text block. Expand Thought Process to inspect."
                            else "No response text returned."
                        }
                        Result.success(
                            AgentResponse(
                                text = safeText,
                                actions = actions,
                                modelUsed = nvOk.modelUsed,
                                followUps = followUps,
                                reasoningContent = nvOk.reasoning,
                                providerUsed = activeProvider.name
                            )
                        )
                    } else {
                        val nvErr = nvRes.exceptionOrNull()
                        val isAborted = nvErr is NvidiaApiException && nvErr.code == NvidiaErrorCode.ABORTED
                        if (isAborted) {
                            Result.failure(nvErr)
                        } else if (activeConfig.autoFallbackToDefault) {
                            val notice = "$providerLabel fallback to Default AI: ${nvErr?.message ?: "Request failed"}"
                            _screenCopilotStreamingReasoning.value = null
                            _screenCopilotStreamingText.value = null
                            aiRepository.streamScreenCopilotResponse(
                                apiKey = resolved.apiKey,
                                model = resolved.model,
                                screenContext = snapshot.contextText,
                                userPrompt = clean,
                                history = historyForCall,
                                attachedBitmap = attachedBitmap,
                                agentEnabled = useAgent,
                                languageMode = currentSettings.aiLanguage,
                                persona = currentSettings.personaVibe,
                                humor = currentSettings.humorLevel,
                                useFirebaseAi = resolved.useFirebaseAi,
                                learningMemoryBlock = memoryBlock,
                                offlineFallbackInput = offlineInput,
                                onPartialText = { partial -> _screenCopilotStreamingText.value = partial }
                            ).map { fb ->
                                fb.copy(
                                    fallbackReason = listOf(notice, fb.fallbackReason).filter { it.isNotBlank() }.joinToString(" | "),
                                    providerUsed = AiProviderId.DEFAULT.name
                                )
                            }
                        } else {
                            Result.failure(nvErr ?: IllegalStateException("$providerLabel request failed."))
                        }
                    }
                }
            } else {
                aiRepository.streamScreenCopilotResponse(
                    apiKey = resolved.apiKey,
                    model = resolved.model,
                    screenContext = snapshot.contextText,
                    userPrompt = clean,
                    history = historyForCall,
                    attachedBitmap = attachedBitmap,
                    agentEnabled = useAgent,
                    languageMode = currentSettings.aiLanguage,
                    persona = currentSettings.personaVibe,
                    humor = currentSettings.humorLevel,
                    useFirebaseAi = resolved.useFirebaseAi,
                    learningMemoryBlock = memoryBlock,
                    offlineFallbackInput = offlineInput,
                    onPartialText = { partial ->
                        _screenCopilotStreamingText.value = partial
                    }
                )
            }
            _screenCopilotStreamingText.value = null
            _screenCopilotStreamingReasoning.value = null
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
                        followUps = res.followUps,
                        modelUsed = res.modelUsed,
                        isFallbackOffline = res.isFallbackOffline,
                        fallbackReason = res.fallbackReason,
                        reasoningContent = res.reasoningContent,
                        providerUsed = res.providerUsed
                    )
                },
                onFailure = { err ->
                    val compatCfg = providerSettings.activeCompatConfig()
                    val compatProv = providerSettings.activeProvider
                    val compatLabel = if (compatProv == AiProviderId.OPENROUTER) "OpenRouter" else "NVIDIA Nemotron"
                    if (err is NvidiaApiException && err.code == NvidiaErrorCode.ABORTED) {
                        ScreenCopilotMessage(
                            id = "a_${System.currentTimeMillis()}",
                            isUser = false,
                            content = "Generation stopped by user.",
                            timestamp = replyTime,
                            screenTitle = snapshot.screenTitle,
                            questionAsked = if (isAutoAnalysis) "Auto Screen Analysis" else clean,
                            modelUsed = AiProviderEngine.resolveModelId(compatCfg),
                            providerUsed = compatProv.name
                        )
                    } else if (providerSettings.isOpenAiCompatActive() && !compatCfg.autoFallbackToDefault) {
                        ScreenCopilotMessage(
                            id = "a_${System.currentTimeMillis()}",
                            isUser = false,
                            content = "$compatLabel error: ${err.message ?: "Request failed."}\n\nAuto-Fallback to Default AI is turned off in Settings.",
                            timestamp = replyTime,
                            screenTitle = snapshot.screenTitle,
                            questionAsked = if (isAutoAnalysis) "Auto Screen Analysis" else clean,
                            modelUsed = AiProviderEngine.resolveModelId(compatCfg),
                            isError = true,
                            providerUsed = compatProv.name
                        )
                    } else {
                        val offline = OfflineErpBrain.generateOfflineBrainReply(offlineInput)
                        ScreenCopilotMessage(
                            id = "a_${System.currentTimeMillis()}",
                            isUser = false,
                            content = offline.text,
                            timestamp = replyTime,
                            screenTitle = snapshot.screenTitle,
                            questionAsked = if (isAutoAnalysis) "Auto Screen Analysis" else clean,
                            actions = offline.actions,
                            followUps = offline.followUps,
                            modelUsed = offline.modelUsed,
                            isFallbackOffline = true,
                            fallbackReason = offline.fallbackReason
                        )
                    }
                }
            )
            _screenCopilotMessages.value = _screenCopilotMessages.value + msg
            if (remarkIntent.wantsSpeech || triggerVoiceOverride) {
                _pendingVoiceReadout.value = msg.id to msg.content
            }
        }
    }

    fun executeConfirmedAiAction(
        action: AgentAction,
        editedPayload: Map<String, String>,
        onOpenQrLookup: () -> Unit = {},
        onDismissAssistant: () -> Unit = {}
    ): AiActionExecutionOutcome {
        val outcome = AiActionExecutor.execute(
            action = action,
            editedPayload = editedPayload,
            viewModel = this,
            onOpenExplain = { _, _ -> openExplainDialog() },
            onOpenQrLookup = onOpenQrLookup,
            onDismissAssistant = onDismissAssistant
        )
        showMessage(outcome.message)
        return outcome
    }

    fun translateScreenCopilotMessage(messageId: String, targetLanguage: String) {
        val target = _screenCopilotMessages.value.firstOrNull { it.id == messageId } ?: return
        if (target.isUser || target.content.isBlank() || _screenCopilotGenerating.value) return
        val resolved = effectiveAiCredentials.value
        viewModelScope.launch {
            _screenCopilotGenerating.value = true
            val res = aiRepository.translateReply(
                apiKey = resolved.apiKey,
                model = resolved.model,
                text = target.content,
                targetLabel = targetLanguage,
                useFirebaseAi = resolved.useFirebaseAi
            )
            _screenCopilotGenerating.value = false
            res.fold(
                onSuccess = { translated ->
                    _screenCopilotMessages.value = _screenCopilotMessages.value.map { msg ->
                        if (msg.id == messageId) msg.copy(content = translated) else msg
                    }
                    showMessage("Translated report to $targetLanguage.")
                },
                onFailure = { err ->
                    showMessage("Translation failed: ${err.localizedMessage ?: "Check AI connection."}")
                }
            )
        }
    }

    fun shareCopilotInsightToTeamChat(screenTitle: String, summaryText: String) {
        val clean = summaryText.trim().take(700)
        if (clean.isBlank()) return
        sendTeamMessage(
            channel = "GENERAL",
            recipientUid = "",
            recipientName = "",
            messageText = "[GVPL Dost - $screenTitle]\n$clean",
            priority = "NORMAL"
        )
        showMessage("Posted GVPL Dost insight to #GENERAL Team Chat.")
    }

    // --- SHIFT ATTENDANCE, MACHINE DOWNTIME, AUDIT LOGS & FULL BACKUP ---

    fun saveShiftAttendance(
        record: ShiftAttendanceRecord,
        onSuccessCallback: (() -> Unit)? = null
    ) {
        val isCreate = record.id.isBlank()
        val allowed = if (isCreate) canCurrentUserWriteAttendance() else canCurrentUserModifyAttendance()
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to ${if (isCreate) "create" else "modify"} Shift Attendance.")
            return
        }
        val statusUpper = record.status.trim().uppercase(Locale.US).ifBlank { "PRESENT" }
        val normalizedDate = OperationsLogEngine.normalizeErpDateToDmy(record.attendanceDate)
            .ifBlank { record.attendanceDate.trim() }
        val normalized = record.copy(
            attendanceDate = normalizedDate,
            empCode = record.empCode.trim().ifBlank { "EMP" },
            employeeName = record.employeeName.trim(),
            department = record.department.trim().ifBlank { "Production" },
            shift = record.shift.trim(),
            checkInTime = if (statusUpper == "ABSENT") "" else record.checkInTime.trim(),
            checkOutTime = if (statusUpper == "ABSENT") "" else record.checkOutTime.trim(),
            overtimeHours = if (statusUpper == "ABSENT") 0.0 else record.overtimeHours.coerceAtLeast(0.0),
            machineName = record.machineName.trim(),
            status = statusUpper,
            remark = record.remark.trim()
        )
        val validation = OperationsLogEngine.validateShiftAttendance(
            record = normalized,
            existingRecords = allShiftAttendance.value,
            editingId = record.id.takeIf { it.isNotBlank() },
            configMasters = configMasters.value
        )
        if (!validation.valid) {
            showMessage(validation.errors.firstOrNull() ?: "Invalid shift attendance entry.")
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "attendanceDate" to normalized.attendanceDate,
                "empCode" to normalized.empCode,
                "employeeName" to normalized.employeeName,
                "department" to normalized.department,
                "shift" to normalized.shift,
                "checkInTime" to normalized.checkInTime,
                "checkOutTime" to normalized.checkOutTime,
                "overtimeHours" to normalized.overtimeHours,
                "machineName" to normalized.machineName,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("shift_attendance", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved attendance for ${normalized.employeeName} (${normalized.status})")
                        repository.recordAuditLog(
                            module = "Shift Attendance",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = "${normalized.empCode} (${normalized.attendanceDate})",
                            summary = "${normalized.employeeName} marked ${normalized.status} (${normalized.shift}, OT ${normalized.overtimeHours}h)"
                        )
                        onSuccessCallback?.invoke()
                    },
                    onFailure = { showMessage("Attendance save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun saveShiftAttendanceBatch(
        records: List<ShiftAttendanceRecord>,
        onSuccessCallback: ((Int) -> Unit)? = null
    ) {
        if (!canCurrentUserWriteAttendance()) {
            showMessage("Read-Only / Access Denied: You do not have permission to create Shift Attendance.")
            return
        }
        if (records.isEmpty()) {
            showMessage("Select at least one employee to log shift attendance.")
            return
        }
        val normalizedList = mutableListOf<ShiftAttendanceRecord>()
        val workingExisting = allShiftAttendance.value.toMutableList()
        for (raw in records) {
            val statusUpper = raw.status.trim().uppercase(Locale.US).ifBlank { "PRESENT" }
            val normDate = OperationsLogEngine.normalizeErpDateToDmy(raw.attendanceDate).ifBlank { raw.attendanceDate.trim() }
            val norm = raw.copy(
                id = "",
                attendanceDate = normDate,
                empCode = raw.empCode.trim().ifBlank { "EMP" },
                employeeName = raw.employeeName.trim(),
                department = raw.department.trim().ifBlank { "Production" },
                shift = raw.shift.trim(),
                checkInTime = if (statusUpper == "ABSENT") "" else raw.checkInTime.trim(),
                checkOutTime = if (statusUpper == "ABSENT") "" else raw.checkOutTime.trim(),
                overtimeHours = if (statusUpper == "ABSENT") 0.0 else raw.overtimeHours.coerceAtLeast(0.0),
                machineName = raw.machineName.trim(),
                status = statusUpper,
                remark = raw.remark.trim().ifBlank { "Bulk Shift Roster" }
            )
            val check = OperationsLogEngine.validateShiftAttendance(
                record = norm,
                existingRecords = workingExisting,
                editingId = null,
                configMasters = configMasters.value
            )
            if (!check.valid) {
                showMessage("${norm.employeeName}: ${check.errors.firstOrNull() ?: "Invalid entry"}")
                return
            }
            normalizedList += norm
            workingExisting += norm.copy(id = "batch_${workingExisting.size}")
        }
        viewModelScope.launch {
            var savedCount = 0
            for (norm in normalizedList) {
                repository.saveDocument("shift_attendance", null, { u, m -> norm.toCreateMap(u, m) }, emptyMap())
                    .onSuccess { savedCount++ }
            }
            if (savedCount > 0) {
                val first = normalizedList.first()
                showMessage("Saved $savedCount shift attendance log(s) for ${first.shift} (${first.attendanceDate}).")
                repository.recordAuditLog(
                    module = "Shift Attendance",
                    action = "CREATE",
                    docRef = "${first.shift} (${first.attendanceDate})",
                    summary = "Bulk roster logged for $savedCount employee(s)"
                )
                onSuccessCallback?.invoke(savedCount)
            } else {
                showMessage("Bulk roster save failed.")
            }
        }
    }

    fun deleteShiftAttendance(record: ShiftAttendanceRecord) {
        if (!canCurrentUserDeleteAttendance()) {
            showMessage("Access Denied: Only Admin can delete Shift Attendance records.")
            return
        }
        if (record.id.isBlank()) return
        val label = "${record.employeeName} (${record.attendanceDate})"
        scheduleDeferredDelete("shift_attendance", record.id, label) {
            repository.deleteDocument("shift_attendance", record.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("shift_attendance", record.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog(
                        module = "Shift Attendance",
                        action = "DELETE",
                        docRef = record.empCode.ifBlank { record.employeeName },
                        summary = "Deleted ${record.shift} attendance on ${record.attendanceDate} (${deleteStatus.name})"
                    )
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "shift_attendance"))
                }
            )
        }
    }

    fun saveMachineDowntime(
        record: MachineDowntimeRecord,
        onSuccessCallback: (() -> Unit)? = null
    ) {
        val isCreate = record.id.isBlank()
        val allowed = if (isCreate) canCurrentUserWriteDowntime() else canCurrentUserModifyDowntime()
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to ${if (isCreate) "create" else "modify"} Maintenance / Breakdown records.")
            return
        }
        val catalog = com.example.data.GvplMaintenanceCatalog
        val validator = com.example.data.MaintenanceValidation
        val normalizedType = catalog.effectiveRecordType(record)
        val existingRec = if (record.id.isNotBlank()) {
            allMachineDowntime.value.firstOrNull { it.id == record.id }
        } else null

        if (normalizedType == "BREAKDOWN") {
            val bdCheck = validator.validateBreakdownSave(
                record = record.copy(recordType = "BREAKDOWN"),
                existingRecords = allMachineDowntime.value,
                editingId = record.id
            )
            if (!bdCheck.valid) {
                showMessage(bdCheck.errors.first())
                return
            }
        } else {
            val nextStage = catalog.effectiveWorkflowStage(record)
            if (existingRec == null && nextStage == "DUE") {
                val pmCheck = validator.validateManualPmPlan(
                    machineName = record.machineName,
                    activityName = record.activityName,
                    frequency = record.frequency.ifBlank { "Monthly" },
                    lastMaintenanceDate = record.lastMaintenanceDate,
                    dueDate = record.dueDate,
                    existingRecords = allMachineDowntime.value,
                    editingId = record.id
                )
                if (!pmCheck.valid) {
                    showMessage(pmCheck.errors.first())
                    return
                }
            } else if (existingRec != null) {
                val prevStage = catalog.effectiveWorkflowStage(existingRec)
                if (nextStage != prevStage && nextStage in setOf("HANDOVER", "ACCEPTANCE", "COMPLETED")) {
                    val stageSource = existingRec.copy(
                        actionTaken = record.actionTaken.ifBlank { existingRec.actionTaken },
                        downtimeMinutes = if (record.downtimeMinutes > 0) record.downtimeMinutes else existingRec.downtimeMinutes
                    )
                    val stCheck = validator.validatePmStageTransition(stageSource, nextStage)
                    if (!stCheck.valid) {
                        showMessage(stCheck.errors.first())
                        return
                    }
                }
            }
        }

        viewModelScope.launch {
            val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
            val parsedSpares = catalog.parseSpares(record.sparesJson)
            val computedSpareCost = if (parsedSpares.isNotEmpty()) {
                catalog.computeSparesTotalCost(parsedSpares, items.value)
            } else {
                record.spareCostTotal
            }
            val normalized = record.copy(
                recordType = normalizedType,
                logNo = record.logNo.ifBlank {
                    val prefix = if (normalizedType == "PM_PLAN") "PM" else "BD"
                    catalog.nextMaintenanceDocNo(prefix, fyShort, allMachineDowntime.value)
                },
                logDate = record.logDate.ifBlank { catalog.todayIso() },
                spareCostTotal = computedSpareCost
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
                "spareCostTotal" to normalized.spareCostTotal,
                "remark" to normalized.remark,
                "linkedGaugeCode" to normalized.linkedGaugeCode
            )
            val isCreate = normalized.id.isBlank()
            repository.saveDocument("machine_downtime", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        val savedRec = normalized.copy(id = savedId)
                        val label = if (normalizedType == "PM_PLAN") "PM Plan ${normalized.logNo}" else "Breakdown ${normalized.logNo}"
                        showMessage("Saved $label (${normalized.machineName})")
                        repository.recordAuditLog(
                            module = "Maintenance",
                            action = if (isCreate) "CREATE" else "UPDATE",
                            docRef = normalized.logNo,
                            summary = "${normalized.machineName} ${normalized.activityName.ifBlank { normalized.category }} -> ${normalized.status}${if (normalized.workflowStage.isNotBlank()) " (${normalized.workflowStage})" else ""}"
                        )
                        if (normalizedType == "PM_PLAN" && (normalized.workflowStage.equals("COMPLETED", true) || normalized.status.equals("RESOLVED", true))) {
                            runCatching { syncGaugeMaintenancePlan(source = "MAINTENANCE", maintenanceRecord = savedRec) }
                        }
                        onSuccessCallback?.invoke()
                    },
                    onFailure = { showMessage("Maintenance save failed: ${it.localizedMessage}") }
                )
        }
    }

    private fun monthsToPmFrequency(months: Int): String = when {
        months <= 1 -> "Monthly"
        months <= 3 -> "Quarterly"
        months <= 6 -> "Half Yearly"
        else -> "Yearly"
    }

    private fun extractGaugeCodeFromPlan(plan: MachineDowntimeRecord): String {
        val explicit = plan.linkedGaugeCode.trim()
        if (explicit.isNotBlank()) return explicit
        val act = plan.activityName.trim()
        if (act.startsWith("Gauge Calibration:", ignoreCase = true)) {
            return act.substringAfter(":").trim()
        }
        return ""
    }

    private suspend fun syncGaugeMaintenancePlan(
        source: String,
        gaugeRecord: QcRecord? = null,
        maintenanceRecord: MachineDowntimeRecord? = null
    ) {
        val catalog = com.example.data.GvplMaintenanceCatalog
        val todayIso = catalog.todayIso()
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }

        if (source == "GAUGE" && gaugeRecord != null) {
            val det = com.example.data.GvplQualityCatalog.parseDetails(gaugeRecord.detailsJson)
            val gaugeCode = det.gaugeCode.ifBlank { gaugeRecord.refDocNo }.trim()
            val dueDate = det.dueDate.trim()
            val subStatus = gaugeRecord.subStatus.trim().uppercase()
            if (gaugeCode.isBlank() || dueDate.isBlank() || subStatus == "REJECTED" || subStatus == "NON_USE") return

            val openPlan = catalog.findMatchingOpenGaugePlan(allMachineDowntime.value, gaugeCode)
            val targetMachineName = "$gaugeCode - ${gaugeRecord.productName.ifBlank { gaugeCode }}".take(100)
            val targetFreq = monthsToPmFrequency(det.frequencyMonths)
            val targetCalDate = det.calDate.ifBlank { gaugeRecord.inspectionDate.ifBlank { todayIso } }.trim()

            if (openPlan != null) {
                if (openPlan.dueDate.trim() == dueDate &&
                    openPlan.lastMaintenanceDate.trim() == targetCalDate &&
                    openPlan.frequency.trim() == targetFreq &&
                    openPlan.machineName.trim() == targetMachineName &&
                    openPlan.linkedGaugeCode.trim().equals(gaugeCode, ignoreCase = true)
                ) return
                val updated = openPlan.copy(
                    machineName = targetMachineName,
                    frequency = targetFreq,
                    lastMaintenanceDate = targetCalDate,
                    dueDate = dueDate,
                    linkedGaugeCode = gaugeCode
                )
                val updates = mapOf(
                    "machineName" to updated.machineName,
                    "frequency" to updated.frequency,
                    "lastMaintenanceDate" to updated.lastMaintenanceDate,
                    "dueDate" to updated.dueDate,
                    "linkedGaugeCode" to updated.linkedGaugeCode
                )
                repository.saveDocument("machine_downtime", openPlan.id, { u, m -> updated.toCreateMap(u, m) }, updates)
            } else {
                val logNo = catalog.nextMaintenanceDocNo("PM", fyShort, allMachineDowntime.value)
                val newPlan = MachineDowntimeRecord(
                    logNo = logNo,
                    logDate = todayIso,
                    machineName = targetMachineName,
                    department = "Quality",
                    category = "PREVENTIVE",
                    reportedBy = gaugeRecord.inspectorName.ifBlank { "GVPL QC Engineer" },
                    status = "OPEN",
                    recordType = "PM_PLAN",
                    activityName = "Gauge Calibration: $gaugeCode".take(160),
                    frequency = targetFreq,
                    lastMaintenanceDate = targetCalDate,
                    dueDate = dueDate,
                    workflowStage = "PLANNED",
                    remark = "Auto-synced from Gauge Master ($gaugeCode)",
                    linkedGaugeCode = gaugeCode
                )
                repository.saveDocument("machine_downtime", null, { u, m -> newPlan.toCreateMap(u, m) }, emptyMap())
            }
            return
        }

        if (source == "MAINTENANCE" && maintenanceRecord != null) {
            if (catalog.effectiveRecordType(maintenanceRecord) != "PM_PLAN") return
            val completed = catalog.effectiveWorkflowStage(maintenanceRecord) == "COMPLETED" ||
                maintenanceRecord.status.equals("RESOLVED", ignoreCase = true)
            if (!completed) return
            val gaugeCode = extractGaugeCodeFromPlan(maintenanceRecord)
            if (gaugeCode.isBlank()) return

            val matchedGauge = allQcRecords.value.firstOrNull { q ->
                com.example.data.GvplQualityCatalog.effectiveModule(q) == "GAUGE_STOCK" &&
                    com.example.data.GvplQualityCatalog.parseDetails(q.detailsJson).gaugeCode
                        .ifBlank { q.refDocNo }.trim().equals(gaugeCode, ignoreCase = true)
            } ?: return

            val gDet = com.example.data.GvplQualityCatalog.parseDetails(matchedGauge.detailsJson)
            val freqMonths = if (gDet.frequencyMonths > 0) gDet.frequencyMonths else 12
            val newCalDate = todayIso
            val newDueDate = com.example.data.GvplQualityCatalog.computeNextDueDate(newCalDate, freqMonths)
            val nextSubStatus = if (matchedGauge.subStatus == "IN_CALIBRATION") "IN_STOCK" else matchedGauge.subStatus.ifBlank { "IN_STOCK" }
            if (gDet.calDate == newCalDate && gDet.dueDate == newDueDate && matchedGauge.subStatus == nextSubStatus) return

            val nextDet = gDet.copy(
                gaugeCode = gDet.gaugeCode.ifBlank { matchedGauge.refDocNo.ifBlank { gaugeCode } }.trim(),
                frequencyMonths = freqMonths,
                calDate = newCalDate,
                dueDate = newDueDate,
                planDate = newDueDate
            )
            val serializedDet = com.example.data.GvplQualityCatalog.serializeDetails(nextDet)
            val nextResult = if (nextSubStatus == "REJECTED") "FAIL" else "PASS"
            val updates = mapOf(
                "inspectionDate" to newCalDate,
                "subStatus" to nextSubStatus,
                "result" to nextResult,
                "detailsJson" to serializedDet
            )
            val updatedGauge = matchedGauge.copy(
                inspectionDate = newCalDate,
                subStatus = nextSubStatus,
                result = nextResult,
                detailsJson = serializedDet
            )
            repository.saveDocument("qc_records", matchedGauge.id, { u, m -> updatedGauge.toCreateMap(u, m) }, updates)
                .onSuccess { savedGaugeId ->
                    val nextQc = upsertOptimistic(allQcRecords.value, savedGaugeId, updatedGauge.copy(id = savedGaugeId)) { it.id }
                    syncItemOperationalCounters(qcRecordsOverride = nextQc)
                    val hasNextPlan = allMachineDowntime.value.any { m ->
                        m.id != maintenanceRecord.id &&
                            catalog.effectiveRecordType(m) == "PM_PLAN" &&
                            catalog.effectiveWorkflowStage(m) != "COMPLETED" &&
                            m.status != "RESOLVED" &&
                            extractGaugeCodeFromPlan(m).equals(gaugeCode, ignoreCase = true)
                    }
                    if (!hasNextPlan && newDueDate.isNotBlank()) {
                        val nextLogNo = catalog.nextMaintenanceDocNo("PM", fyShort, allMachineDowntime.value)
                        val nextPlan = MachineDowntimeRecord(
                            logNo = nextLogNo,
                            logDate = todayIso,
                            machineName = "$gaugeCode - ${matchedGauge.productName.ifBlank { gaugeCode }}".take(100),
                            department = "Quality",
                            category = "PREVENTIVE",
                            reportedBy = maintenanceRecord.reportedBy.ifBlank { "GVPL Maintenance" },
                            status = "OPEN",
                            recordType = "PM_PLAN",
                            activityName = "Gauge Calibration: $gaugeCode".take(160),
                            frequency = monthsToPmFrequency(freqMonths),
                            lastMaintenanceDate = newCalDate,
                            dueDate = newDueDate,
                            workflowStage = "PLANNED",
                            remark = "Auto-queued next calibration cycle after ${maintenanceRecord.logNo}",
                            linkedGaugeCode = gaugeCode
                        )
                        repository.saveDocument("machine_downtime", null, { u, m -> nextPlan.toCreateMap(u, m) }, emptyMap())
                    }
                }
        }
    }

    fun deleteMachineDowntime(record: MachineDowntimeRecord) {
        if (!canCurrentUserDeleteDowntime()) {
            showMessage("Read-Only / Access Denied: You do not have permission to delete records in Maintenance.")
            return
        }
        if (record.id.isBlank()) return
        val label = record.logNo.ifBlank { record.machineName }
        scheduleDeferredDelete("machine_downtime", record.id, label) {
            repository.deleteDocument("machine_downtime", record.id)
                .fold(
                    onSuccess = {
                        if (record.recordType == "PM_PLAN" &&
                            (record.status == "RESOLVED" || record.workflowStage == "COMPLETED") &&
                            record.linkedGaugeCode.isNotBlank()
                        ) {
                            allMachineDowntime.value.filter {
                                it.id != record.id &&
                                    it.recordType == "PM_PLAN" &&
                                    it.workflowStage == "PLANNED" &&
                                    it.linkedGaugeCode.equals(record.linkedGaugeCode, true) &&
                                    it.remark.contains(record.logNo, ignoreCase = true)
                            }.forEach { fm -> repository.deleteDocument("machine_downtime", fm.id) }
                        }
                        val deleteStatus = repository.verifyDeleteOnServer("machine_downtime", record.id)
                        showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                        repository.recordAuditLog(
                            module = "Maintenance",
                            action = "DELETE",
                            docRef = record.logNo,
                            summary = "Deleted ${record.recordType} for ${record.machineName} (${deleteStatus.name})"
                        )
                    },
                    onFailure = { err ->
                        showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "machine_downtime"))
                    }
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
        val schedCheck = com.example.data.MaintenanceValidation.validateSchedulePmRows(
            rows = rows,
            scheduleDate = scheduleDate,
            existingRecords = allMachineDowntime.value
        )
        if (!schedCheck.valid) {
            showMessage(schedCheck.errors.first())
            return
        }
        val actor = _session.value.member?.displayName?.ifBlank { "Maintenance" } ?: "Maintenance"
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        viewModelScope.launch {
            var count = 0
            val existingList = allMachineDowntime.value.toMutableList()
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
                    "remark" to updated.remark,
                    "linkedGaugeCode" to updated.linkedGaugeCode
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
        if (!requireModuleAction("Maintenance", 'M')) return
        val catalog = com.example.data.GvplMaintenanceCatalog
        val validSpares = spares.filter { it.itemName.isNotBlank() && it.qty > 0.0 }
        if (validSpares.isEmpty()) return
        val refDocNo = rec.logNo.ifBlank { "MNT" }
        val spCheck = com.example.data.MaintenanceValidation.validateMaintenanceSparesBatch(
            spares = validSpares,
            items = items.value,
            canWriteStore = canCurrentUserWrite("Store"),
            canWritePurchase = canCurrentUserWrite("Purchase"),
            existingStoreTxns = allStoreTxns.value,
            existingPurchaseDocs = allPurchaseDocs.value,
            refDocNo = refDocNo
        )
        if (!spCheck.valid) {
            showMessage(spCheck.errors.first())
            return
        }
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val fyShort = fy.takeLast(5).ifBlank { "26-27" }
        val todayIso = catalog.todayIso()
        val defaultIssuedTo = rec.assignedTo.ifBlank { _session.value.member?.displayName ?: "Maintenance" }
        viewModelScope.launch {
            val workingStore = allStoreTxns.value.toMutableList()
            val workingPurchase = allPurchaseDocs.value.toMutableList()
            val stockDeltas = mutableMapOf<String, Double>()
            var storeCount = 0
            var indentCount = 0
            val updatedSpares = validSpares.toMutableList()

            validSpares.forEachIndexed { idx, sp ->
                if (sp.synced || sp.syncedDocNo.isNotBlank()) return@forEachIndexed
                val matched = items.value.firstOrNull { it.itemName.equals(sp.itemName.trim(), true) }
                val uom = sp.uom.ifBlank { matched?.uom?.ifBlank { "NOS" } ?: "NOS" }
                val unitRate = if (sp.unitCost > 0.0) sp.unitCost else (matched?.price ?: 0.0)
                when (sp.source) {
                    "STORE_ISSUE" -> {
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
                            price = unitRate,
                            issuedTo = defaultIssuedTo,
                            status = "ISSUED",
                            remark = "Maintenance spare issued for ${rec.machineName} (Ref: $refDocNo)"
                        )
                        repository.saveDocument("store_transactions", null, { u, m -> txn.toCreateMap(u, m) }).onSuccess { sid ->
                            workingStore.add(txn.copy(id = sid))
                            val k = sp.itemName.trim().lowercase()
                            stockDeltas[k] = (stockDeltas[k] ?: 0.0) - sp.qty
                            updatedSpares[idx] = sp.copy(unitCost = unitRate, synced = true, syncedDocNo = nextNo)
                            storeCount++
                        }
                    }
                    "PURCHASE_INDENT" -> {
                        val indNo = GvplPurchaseCatalog.nextPurchaseDocNo(workingPurchase, "INDENT", fy)
                        val gst = matched?.gstPercent ?: 18.0
                        val sub = GvplPurchaseCatalog.round2(sp.qty * unitRate)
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
                            rate = unitRate,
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
                            rate = unitRate,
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
                            updatedSpares[idx] = sp.copy(unitCost = unitRate, synced = true, syncedDocNo = indNo)
                            indentCount++
                        }
                    }
                    else -> {
                        updatedSpares[idx] = sp.copy(unitCost = unitRate)
                    }
                }
            }
            if (indentCount > 0 || storeCount > 0) {
                val totalCost = catalog.computeSparesTotalCost(updatedSpares, items.value)
                if (rec.id.isNotBlank()) {
                    repository.updateFields(
                        "machine_downtime",
                        rec.id,
                        mapOf(
                            "sparesJson" to catalog.serializeSpares(updatedSpares),
                            "spareCostTotal" to totalCost
                        )
                    )
                }
                syncItemOperationalCounters(
                    purchaseDocsOverride = workingPurchase,
                    storeTxnsOverride = workingStore,
                    reconcileStockItemNames = stockDeltas.keys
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
        if (!_session.value.isAdmin) {
            showMessage("Access Denied: Only Workspace Administrators can load default Preventive Activities.")
            return
        }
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

    private val _driveVaultState = MutableStateFlow(DriveVaultState())
    val driveVaultState: StateFlow<DriveVaultState> = _driveVaultState.asStateFlow()

    fun handleDriveTokenObtained(token: String, silent: Boolean = false, context: Context? = null) {
        GoogleDriveService.setAccessToken(token)
        _driveVaultState.value = _driveVaultState.value.copy(
            connected = true,
            connecting = false,
            loadingFiles = true,
            needsReconnectPrompt = false,
            lastStatus = "Connected to Google Drive"
        )
        viewModelScope.launch {
            val quotaRes = GoogleDriveService.fetchQuotaAndUser(token)
            val listRes = GoogleDriveService.listGvplFiles(token)
            val quota = quotaRes.getOrNull()
            val (folderUrl, files) = listRes.getOrElse { _driveVaultState.value.folderUrl to emptyList() }
            val resolvedEmail = quota?.email?.takeIf { it.isNotBlank() } ?: _driveVaultState.value.linkedEmail
            val folderId = GoogleDriveService.getCachedFolderId()
            _driveVaultState.value = _driveVaultState.value.copy(
                connected = quotaRes.isSuccess || listRes.isSuccess,
                connecting = false,
                loadingFiles = false,
                linkedEmail = resolvedEmail,
                folderUrl = folderUrl.ifBlank { _driveVaultState.value.folderUrl },
                needsReconnectPrompt = false,
                quota = quota ?: _driveVaultState.value.quota,
                files = files,
                lastStatus = when {
                    quota != null && quota.limitBytes > 0L ->
                        "Google Drive Connected (${quota.email.ifBlank { quota.displayName }} • ${GoogleDriveService.formatStorageBytes(quota.limitBytes)})"
                    quotaRes.isFailure ->
                        "Drive error: ${quotaRes.exceptionOrNull()?.localizedMessage}"
                    else -> "Connected to Google Drive (${GoogleDriveService.GVPL_FOLDER_NAME})"
                }
            )
            if (context != null && (quotaRes.isSuccess || listRes.isSuccess)) {
                runCatching {
                    AppSettingsRepository(context.applicationContext).update { cur ->
                        cur.copy(
                            driveLinked = true,
                            driveAccountEmail = resolvedEmail.ifBlank { cur.driveAccountEmail },
                            driveFolderId = folderId.ifBlank { cur.driveFolderId },
                            driveFolderUrl = folderUrl.ifBlank { cur.driveFolderUrl }
                        )
                    }
                }
            }
            if (!silent) {
                quota?.let {
                    showMessage("Google Drive connected: ${it.email.ifBlank { it.displayName }} (${GoogleDriveService.formatStorageBytes(it.limitBytes)})")
                } ?: listRes.exceptionOrNull()?.let { err ->
                    showMessage("Google Drive connected with warning: ${err.localizedMessage}")
                }
            }
        }
    }

    fun tryAutoReconnectGoogleDrive(context: Context) {
        viewModelScope.launch {
            val prefs = runCatching { AppSettingsRepository(context.applicationContext).getCurrentSettings() }.getOrNull()
            if (prefs != null) {
                GoogleDriveService.restorePersistedFolder(prefs.driveFolderId)
                if (prefs.driveLinked) {
                    _driveVaultState.value = _driveVaultState.value.copy(
                        linkedEmail = prefs.driveAccountEmail,
                        folderUrl = prefs.driveFolderUrl.ifBlank { _driveVaultState.value.folderUrl }
                    )
                }
            }
            val existing = GoogleDriveService.getValidAccessToken()
            if (existing != null) {
                handleDriveTokenObtained(existing, silent = true, context = context)
                return@launch
            }
            if (prefs?.driveLinked == true) {
                when (val attempt = com.example.auth.requestGoogleDriveSilentToken(context)) {
                    is DriveAuthAttempt.Token -> handleDriveTokenObtained(attempt.accessToken, silent = true, context = context)
                    is DriveAuthAttempt.NeedsResolution -> {
                        _driveVaultState.value = _driveVaultState.value.copy(
                            connected = false,
                            needsReconnectPrompt = true,
                            linkedEmail = prefs.driveAccountEmail,
                            folderUrl = prefs.driveFolderUrl,
                            lastStatus = "Linked to ${prefs.driveAccountEmail.ifBlank { "Google Drive" }} • Tap Reconnect to sync files"
                        )
                    }
                    null -> Unit
                }
            }
        }
    }

    fun connectGoogleDrive(
        context: Context,
        launchResolution: (androidx.activity.result.IntentSenderRequest) -> Unit,
        forceAccountPicker: Boolean = false,
        onConnected: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            if (forceAccountPicker) {
                GoogleDriveService.clearSession()
            } else {
                val existing = GoogleDriveService.getValidAccessToken()
                if (existing != null) {
                    handleDriveTokenObtained(existing, silent = true, context = context)
                    onConnected(existing)
                    return@launch
                }
            }
            _driveVaultState.value = _driveVaultState.value.copy(
                connecting = true,
                lastStatus = if (forceAccountPicker) "Choose Google Drive account..." else "Requesting Google Drive permission..."
            )
            requestGoogleDriveAuthorization(context, forceAccountPicker = forceAccountPicker).fold(
                onSuccess = { attempt ->
                    when (attempt) {
                        is DriveAuthAttempt.Token -> {
                            handleDriveTokenObtained(attempt.accessToken, context = context)
                            onConnected(attempt.accessToken)
                        }
                        is DriveAuthAttempt.NeedsResolution -> {
                            _driveVaultState.value = _driveVaultState.value.copy(
                                connecting = true,
                                lastStatus = "Approve Google Drive access in prompt..."
                            )
                            launchResolution(attempt.intentSenderRequest)
                        }
                    }
                },
                onFailure = { err ->
                    _driveVaultState.value = _driveVaultState.value.copy(
                        connecting = false,
                        lastStatus = "Drive connection failed: ${err.localizedMessage}"
                    )
                    showMessage("Google Drive connect failed: ${err.localizedMessage}")
                }
            )
        }
    }

    fun onDriveResolutionResult(context: Context, data: Intent?, onConnected: (String) -> Unit = {}) {
        extractDriveTokenFromIntent(context, data).fold(
            onSuccess = { token ->
                handleDriveTokenObtained(token, context = context)
                onConnected(token)
            },
            onFailure = { err ->
                _driveVaultState.value = _driveVaultState.value.copy(
                    connecting = false,
                    lastStatus = "Drive authorization cancelled or failed"
                )
                showMessage(err.localizedMessage ?: "Google Drive permission cancelled.")
            }
        )
    }

    fun refreshGoogleDriveVault(context: Context? = null) {
        val comp = companyInfo.value
        if (GoogleDriveService.hasActiveRelay(comp)) {
            _driveVaultState.value = _driveVaultState.value.copy(
                connected = true,
                relayMode = true,
                loadingFiles = true,
                relayOwnerEmail = comp.driveRelayOwnerEmail,
                lastStatus = "Syncing Company 5 TB Drive Vault..."
            )
            viewModelScope.launch {
                GoogleDriveService.listViaRelay(comp.driveRelayUrl, comp.driveRelaySecret).fold(
                    onSuccess = { res ->
                        val resolvedOwner = comp.driveRelayOwnerEmail.ifBlank { res.ownerEmail }
                        _driveVaultState.value = _driveVaultState.value.copy(
                            connected = true,
                            relayMode = true,
                            loadingFiles = false,
                            relayOwnerEmail = resolvedOwner,
                            folderUrl = res.folderUrl.ifBlank { _driveVaultState.value.folderUrl },
                            files = res.files,
                            needsReconnectPrompt = false,
                            lastStatus = "Company 5 TB Drive Relay Active (${resolvedOwner.ifBlank { GoogleDriveService.GVPL_FOLDER_NAME }})"
                        )
                    },
                    onFailure = { err ->
                        _driveVaultState.value = _driveVaultState.value.copy(
                            connected = true,
                            relayMode = true,
                            loadingFiles = false,
                            lastStatus = "Relay sync warning: ${err.localizedMessage}"
                        )
                    }
                )
            }
            return
        }
        val token = GoogleDriveService.getValidAccessToken()
        if (token == null) {
            if (context != null) {
                tryAutoReconnectGoogleDrive(context)
            }
            return
        }
        handleDriveTokenObtained(token, silent = true, context = context)
    }

    fun saveAndTestDriveRelay(
        relayUrl: String,
        relaySecret: String,
        ownerEmail: String,
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (!_session.value.isAdmin) {
            val msg = "Only Workspace Administrators can configure the Company 5 TB Drive Relay."
            showMessage(msg)
            onResult(Result.failure(IllegalStateException(msg)))
            return
        }
        val cleanUrl = relayUrl.trim().take(500)
        val cleanSecret = relaySecret.trim().take(160)
        if (!GoogleDriveService.isValidRelayUrl(cleanUrl)) {
            val msg = "Relay URL must start with https://script.google.com/ or https://script.googleusercontent.com/."
            showMessage(msg)
            onResult(Result.failure(IllegalArgumentException(msg)))
            return
        }
        if (cleanSecret.isBlank()) {
            val msg = "Enter or generate a Secret Key first."
            showMessage(msg)
            onResult(Result.failure(IllegalArgumentException(msg)))
            return
        }
        viewModelScope.launch {
            _driveVaultState.value = _driveVaultState.value.copy(
                connecting = true,
                lastStatus = "Testing Company 5 TB Drive Relay..."
            )
            GoogleDriveService.pingRelay(cleanUrl, cleanSecret).fold(
                onSuccess = { ping ->
                    val resolvedOwner = ownerEmail.trim().ifBlank { ping.ownerEmail }.take(160)
                    val cur = companyInfo.value
                    val updatedInfo = cur.copy(
                        driveRelayUrl = cleanUrl,
                        driveRelaySecret = cleanSecret,
                        driveRelayOwnerEmail = resolvedOwner
                    )
                    val updateFields = mapOf(
                        "driveRelayUrl" to cleanUrl,
                        "driveRelaySecret" to cleanSecret,
                        "driveRelayOwnerEmail" to resolvedOwner
                    )
                    repository.saveDocument("company_info", "main", { u, m -> updatedInfo.toCreateMap(u, m) }, updateFields)
                        .fold(
                            onSuccess = {
                                val okMsg = "Verified Company 5 TB Drive Relay (${resolvedOwner.ifBlank { ping.rootName }}). All staff can now upload without Google OAuth."
                                _driveVaultState.value = _driveVaultState.value.copy(
                                    connected = true,
                                    connecting = false,
                                    relayMode = true,
                                    relayOwnerEmail = resolvedOwner,
                                    folderUrl = ping.folderUrl,
                                    lastStatus = okMsg
                                )
                                showMessage(okMsg)
                                repository.recordAuditLog("Configuration", "UPDATE", "Company 5TB Drive Relay", "Configured central 5 TB Drive Relay")
                                refreshGoogleDriveVault(null)
                                onResult(Result.success(okMsg))
                            },
                            onFailure = { err ->
                                val msg = "Relay reachable, but saving config failed: ${err.localizedMessage}"
                                _driveVaultState.value = _driveVaultState.value.copy(connecting = false, lastStatus = msg)
                                showMessage(msg)
                                onResult(Result.failure(err))
                            }
                        )
                },
                onFailure = { err ->
                    val msg = "Relay test failed: ${err.localizedMessage}"
                    _driveVaultState.value = _driveVaultState.value.copy(connecting = false, lastStatus = msg)
                    showMessage(msg)
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun clearDriveRelayConfig() {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Administrators can modify the Company 5 TB Drive Relay.")
            return
        }
        viewModelScope.launch {
            val cur = companyInfo.value
            val cleared = cur.copy(driveRelayUrl = "", driveRelaySecret = "", driveRelayOwnerEmail = "")
            val updateFields = mapOf(
                "driveRelayUrl" to "",
                "driveRelaySecret" to "",
                "driveRelayOwnerEmail" to ""
            )
            repository.saveDocument("company_info", "main", { u, m -> cleared.toCreateMap(u, m) }, updateFields)
                .fold(
                    onSuccess = {
                        _driveVaultState.value = DriveVaultState(lastStatus = "Company 5 TB Drive Relay disabled.")
                        showMessage("Company 5 TB Drive Relay disabled.")
                        repository.recordAuditLog("Configuration", "UPDATE", "Company 5TB Drive Relay", "Cleared central 5 TB Drive Relay")
                    },
                    onFailure = { showMessage("Failed to clear Drive Relay: ${it.localizedMessage}") }
                )
        }
    }

    fun uploadUriToGoogleDrive(
        context: Context,
        uri: Uri,
        categoryPrefix: String = "",
        refNo: String = "",
        onUploaded: (attachmentUrl: String, file: DriveFileItem) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val storageCfg = universalStorageConfig.value
            val storageSecrets = universalStorageSecrets.value
            val activeFileProvider = storageCfg.activeFileProvider

            if (activeFileProvider == FileProviderType.PRIVATE_SERVER || activeFileProvider == FileProviderType.OTHER_CLOUD) {
                val isOther = activeFileProvider == FileProviderType.OTHER_CLOUD
                val profile = if (isOther) storageCfg.otherCloudFilesProfile else storageCfg.privateFilesProfile
                val secrets = if (isOther) storageSecrets.otherCloudFilesSecrets else storageSecrets.privateFilesSecrets
                if (profile.hostUrl.isBlank()) {
                    showMessage("Configure ${activeFileProvider.label} URL in Settings -> Storage before uploading.")
                    return@launch
                }
                storageAppContext = context.applicationContext
                _driveVaultState.value = _driveVaultState.value.copy(
                    uploading = true,
                    lastStatus = "Uploading to ${profile.label}..."
                )
                StorageAdapters.uploadUriToStorage(
                    context = context,
                    profile = profile,
                    secrets = secrets,
                    globalAllowLanHttp = storageCfg.allowLanHttp,
                    lanAllowlist = storageCfg.lanAllowlistHosts,
                    uri = uri,
                    categoryPrefix = categoryPrefix,
                    refNo = refNo,
                    isOtherCloud = isOther
                ).fold(
                    onSuccess = { uploaded ->
                        val driveCompatItem = DriveFileItem(
                            id = uploaded.item.fileId,
                            name = uploaded.item.name,
                            mimeType = uploaded.item.mimeType,
                            sizeBytes = uploaded.item.sizeBytes,
                            webViewLink = uploaded.item.viewUrl,
                            modifiedTime = uploaded.item.modifiedTime
                        )
                        _driveVaultState.value = _driveVaultState.value.copy(
                            uploading = false,
                            files = listOf(driveCompatItem) + _driveVaultState.value.files.filterNot { it.id == driveCompatItem.id },
                            lastStatus = "Saved ${uploaded.item.name} -> ${uploaded.item.treePath}"
                        )
                        showMessage("Saved to ${profile.label}: ${uploaded.item.name}")
                        onUploaded(uploaded.attachmentString, driveCompatItem)
                    },
                    onFailure = { err ->
                        val queuedFile = StorageAdapters.readUriBytesForQueue(context, uri).getOrNull()
                        if (queuedFile != null) {
                            val (origName, mimeType, bytes) = queuedFile
                            val folder = StoragePathBuilder.resolveTreeFolder(categoryPrefix, refNo)
                            val safeFileName = StoragePathBuilder.buildFileName(origName, categoryPrefix, refNo)
                            val relPath = "${folder.relativePath}/$safeFileName"
                            val cleanRoot = StoragePathBuilder.sanitizeRootFolder(profile.rootPath)
                            val fullTreePath = "$cleanRoot/$relPath"
                            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                            val queueItem = OfflineStorageQueueItem(
                                id = "q_file_${System.currentTimeMillis()}_${(100..999).random()}",
                                kind = OfflineQueueKind.FILE_UPLOAD,
                                profileId = profile.id,
                                isOtherCloud = isOther,
                                payloadJson = b64,
                                relativeTreePath = relPath,
                                fileName = safeFileName,
                                mimeType = mimeType,
                                sizeBytes = bytes.size.toLong(),
                                sha256Hex = UniversalStorageEngine.sha256Hex(bytes),
                                createdAtIso = StorageOfflineQueue.nowTimestamp(),
                                retryCount = 1,
                                lastError = (err.localizedMessage ?: "Unreachable").take(220)
                            )
                            val updatedQueue = StorageOfflineQueue.enqueueItem(context.applicationContext, queueItem)
                            _offlineStorageQueue.value = updatedQueue
                            recordStorageActivity(
                                actionTag = "QUEUE_ENQUEUED",
                                targetLabel = profile.label,
                                summary = "Cached $safeFileName (${GoogleDriveService.formatStorageBytes(bytes.size.toLong())}) in encrypted offline queue (${updatedQueue.size} pending)",
                                tone = StorageActivityTone.WARNING,
                                contextOverride = context
                            )
                            val pendingAttachment = UniversalStorageEngine.buildUniversalAttachmentString(
                                providerType = activeFileProvider,
                                providerLabel = "${profile.label} (Queued Offline)",
                                fileId = fullTreePath,
                                name = safeFileName,
                                sizeBytes = bytes.size.toLong(),
                                mimeType = mimeType,
                                viewUrl = "queued://$fullTreePath",
                                treePath = fullTreePath
                            )
                            val pendingDriveItem = DriveFileItem(
                                id = fullTreePath,
                                name = safeFileName,
                                mimeType = mimeType,
                                sizeBytes = bytes.size.toLong(),
                                webViewLink = "queued://$fullTreePath",
                                modifiedTime = queueItem.createdAtIso
                            )
                            _driveVaultState.value = _driveVaultState.value.copy(
                                uploading = false,
                                files = listOf(pendingDriveItem) + _driveVaultState.value.files.filterNot { it.id == pendingDriveItem.id },
                                lastStatus = "Offline Queue: $safeFileName saved locally (${updatedQueue.size} pending auto-sync)"
                            )
                            showMessage("Server unreachable. Cached $safeFileName in encrypted offline queue (${updatedQueue.size} pending).")
                            onUploaded(pendingAttachment, pendingDriveItem)
                        } else {
                            _driveVaultState.value = _driveVaultState.value.copy(
                                uploading = false,
                                lastStatus = "Upload failed: ${err.localizedMessage}"
                            )
                            showMessage("${profile.label} upload failed: ${err.localizedMessage}")
                        }
                    }
                )
                return@launch
            }

            fun triggerFileLiveMirrorIfEnabled() {
                val mirrorTarget = storageCfg.liveMirrorTarget
                val mirrorOther = mirrorTarget == "OTHER_CLOUD" ||
                    storageCfg.otherCloudFilesProfile.syncMode == StorageSyncMode.LIVE_MIRROR
                val mirrorPrivate = mirrorTarget == "PRIVATE_SERVER" ||
                    storageCfg.privateFilesProfile.syncMode == StorageSyncMode.LIVE_MIRROR
                if (!mirrorPrivate && !mirrorOther) return
                val isOther = !mirrorPrivate && mirrorOther
                val profile = if (isOther) storageCfg.otherCloudFilesProfile else storageCfg.privateFilesProfile
                if (profile.hostUrl.isBlank()) return
                val secrets = if (isOther) storageSecrets.otherCloudFilesSecrets else storageSecrets.privateFilesSecrets
                viewModelScope.launch {
                    val cur = _liveMirrorStatus.value
                    _liveMirrorStatus.value = cur.copy(pendingCount = cur.pendingCount + 1)
                    val res = StorageAdapters.uploadUriToStorage(
                        context = context,
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = storageCfg.allowLanHttp,
                        lanAllowlist = storageCfg.lanAllowlistHosts,
                        uri = uri,
                        categoryPrefix = categoryPrefix,
                        refNo = refNo,
                        isOtherCloud = isOther
                    )
                    val ts = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
                    val after = _liveMirrorStatus.value
                    if (res.isSuccess) {
                        val uploadedMirror = res.getOrThrow()
                        if (StorageOfflineQueue.isMirrorInFailureState(context.applicationContext)) {
                            StorageOfflineQueue.setMirrorInFailureState(context.applicationContext, false)
                            recordStorageActivity(
                                actionTag = "MIRROR_RECOVERED",
                                targetLabel = profile.label,
                                summary = "File Live Mirror recovered on ${uploadedMirror.item.name}",
                                tone = StorageActivityTone.SUCCESS,
                                contextOverride = context
                            )
                        }
                        _liveMirrorStatus.value = LiveMirrorStatus(
                            pendingCount = (after.pendingCount - 1).coerceAtLeast(0),
                            lastMirrorAt = ts,
                            lastMirrorOk = true,
                            lastMessage = "Mirrored file ${uploadedMirror.item.name} -> ${profile.label}"
                        )
                    } else {
                        val errMsg = res.exceptionOrNull()?.localizedMessage ?: "Failed"
                        val queuedFile = StorageAdapters.readUriBytesForQueue(context, uri).getOrNull()
                        var qSize = _offlineStorageQueue.value.size
                        if (queuedFile != null) {
                            val (origName, mimeType, bytes) = queuedFile
                            val folder = StoragePathBuilder.resolveTreeFolder(categoryPrefix, refNo)
                            val safeFileName = StoragePathBuilder.buildFileName(origName, categoryPrefix, refNo)
                            val relPath = "${folder.relativePath}/$safeFileName"
                            val item = OfflineStorageQueueItem(
                                id = "q_mfile_${System.currentTimeMillis()}_${(100..999).random()}",
                                kind = OfflineQueueKind.FILE_UPLOAD,
                                profileId = profile.id,
                                isOtherCloud = isOther,
                                payloadJson = Base64.encodeToString(bytes, Base64.NO_WRAP),
                                relativeTreePath = relPath,
                                fileName = safeFileName,
                                mimeType = mimeType,
                                sizeBytes = bytes.size.toLong(),
                                sha256Hex = UniversalStorageEngine.sha256Hex(bytes),
                                createdAtIso = StorageOfflineQueue.nowTimestamp(),
                                retryCount = 1,
                                lastError = errMsg.take(220)
                            )
                            val updatedQueue = StorageOfflineQueue.enqueueItem(context.applicationContext, item)
                            _offlineStorageQueue.value = updatedQueue
                            qSize = updatedQueue.size
                            if (!StorageOfflineQueue.isMirrorInFailureState(context.applicationContext)) {
                                StorageOfflineQueue.setMirrorInFailureState(context.applicationContext, true)
                                recordStorageActivity(
                                    actionTag = "MIRROR_FAIL",
                                    targetLabel = profile.label,
                                    summary = "File mirror unreachable ($errMsg). Cached $safeFileName in offline queue ($qSize pending).",
                                    tone = StorageActivityTone.DANGER,
                                    contextOverride = context
                                )
                            }
                        }
                        _liveMirrorStatus.value = LiveMirrorStatus(
                            pendingCount = (after.pendingCount - 1).coerceAtLeast(0),
                            lastMirrorAt = ts,
                            lastMirrorOk = false,
                            lastMessage = "File mirror queued ($qSize pending): ${errMsg.take(80)}"
                        )
                    }
                }
            }

            val comp = companyInfo.value
            if (GoogleDriveService.hasActiveRelay(comp)) {
                _driveVaultState.value = _driveVaultState.value.copy(
                    uploading = true,
                    relayMode = true,
                    lastStatus = "Uploading to Company 5 TB Google Drive..."
                )
                GoogleDriveService.uploadUriViaRelay(
                    context = context,
                    relayUrl = comp.driveRelayUrl,
                    secret = comp.driveRelaySecret,
                    uri = uri,
                    categoryPrefix = categoryPrefix,
                    refNo = refNo
                ).fold(
                    onSuccess = { (file, folderUrl) ->
                        val attachmentUrl = GoogleDriveService.buildDriveAttachmentUrl(file)
                        _driveVaultState.value = _driveVaultState.value.copy(
                            connected = true,
                            uploading = false,
                            relayMode = true,
                            folderUrl = folderUrl.ifBlank { _driveVaultState.value.folderUrl },
                            files = listOf(file) + _driveVaultState.value.files.filterNot { it.id == file.id },
                            lastStatus = "Uploaded ${file.name} (${GoogleDriveService.formatStorageBytes(file.sizeBytes)}) to Company 5 TB Drive"
                        )
                        showMessage("Saved to Company 5 TB Drive: ${file.name}")
                        onUploaded(attachmentUrl, file)
                        triggerFileLiveMirrorIfEnabled()
                    },
                    onFailure = { err ->
                        _driveVaultState.value = _driveVaultState.value.copy(
                            uploading = false,
                            lastStatus = "Company Drive upload failed: ${err.localizedMessage}"
                        )
                        showMessage("Company Drive upload failed: ${err.localizedMessage}")
                    }
                )
                return@launch
            }

            var token = GoogleDriveService.getValidAccessToken()
            if (token == null) {
                val silentAttempt = com.example.auth.requestGoogleDriveSilentToken(context)
                if (silentAttempt is DriveAuthAttempt.Token) {
                    GoogleDriveService.setAccessToken(silentAttempt.accessToken)
                    token = silentAttempt.accessToken
                }
            }
            if (token == null) {
                showMessage("Connect Google Drive (5 TB) first to upload PDFs.")
                return@launch
            }
            _driveVaultState.value = _driveVaultState.value.copy(
                uploading = true,
                lastStatus = "Uploading file to Google Drive..."
            )
            GoogleDriveService.uploadUriToDrive(
                context = context,
                accessToken = token,
                uri = uri,
                categoryPrefix = categoryPrefix,
                refNo = refNo
            ).fold(
                onSuccess = { file ->
                    val attachmentUrl = GoogleDriveService.buildDriveAttachmentUrl(file)
                    _driveVaultState.value = _driveVaultState.value.copy(
                        uploading = false,
                        files = listOf(file) + _driveVaultState.value.files.filterNot { it.id == file.id },
                        lastStatus = "Uploaded ${file.name} (${GoogleDriveService.formatStorageBytes(file.sizeBytes)})"
                    )
                    showMessage("Saved to Google Drive: ${file.name}")
                    onUploaded(attachmentUrl, file)
                    triggerFileLiveMirrorIfEnabled()
                },
                onFailure = { err ->
                    _driveVaultState.value = _driveVaultState.value.copy(
                        uploading = false,
                        lastStatus = "Upload failed: ${err.localizedMessage}"
                    )
                    showMessage("Google Drive upload failed: ${err.localizedMessage}")
                }
            )
        }
    }

    fun deleteDriveFile(file: DriveFileItem) {
        val comp = companyInfo.value
        if (GoogleDriveService.hasActiveRelay(comp)) {
            if (!_session.value.isAdmin) {
                showMessage("Only Workspace Admin can delete files from the Company 5 TB Drive.")
                return
            }
            requestConfirm(
                title = "Delete Drive File?",
                message = "Are you sure you want to delete \"${file.name}\" from Company 5 TB Drive?",
                confirmLabel = "Yes, Delete",
                cancelLabel = "No, Cancel",
                tone = ConfirmTone.DANGER
            ) {
                viewModelScope.launch {
                    GoogleDriveService.deleteViaRelay(comp.driveRelayUrl, comp.driveRelaySecret, file.id).fold(
                        onSuccess = {
                            _driveVaultState.value = _driveVaultState.value.copy(
                                files = _driveVaultState.value.files.filterNot { it.id == file.id },
                                lastStatus = "Deleted ${file.name} from Company 5 TB Drive"
                            )
                            showMessage("Removed ${file.name} from Company 5 TB Drive")
                        },
                        onFailure = { err ->
                            showMessage("Delete failed: ${err.localizedMessage}")
                        }
                    )
                }
            }
            return
        }
        val token = GoogleDriveService.getValidAccessToken()
        if (token == null) {
            showMessage("Connect Google Drive first.")
            return
        }
        requestConfirm(
            title = "Delete Drive File?",
            message = "Are you sure you want to delete \"${file.name}\" from Google Drive?",
            confirmLabel = "Yes, Delete",
            cancelLabel = "No, Cancel",
            tone = ConfirmTone.DANGER
        ) {
            viewModelScope.launch {
                GoogleDriveService.deleteFile(token, file.id).fold(
                    onSuccess = {
                        _driveVaultState.value = _driveVaultState.value.copy(
                            files = _driveVaultState.value.files.filterNot { it.id == file.id },
                            lastStatus = "Deleted ${file.name} from Google Drive"
                        )
                        showMessage("Removed ${file.name} from Google Drive")
                    },
                    onFailure = { err ->
                        showMessage("Delete failed: ${err.localizedMessage}")
                    }
                )
            }
        }
    }

    fun disconnectGoogleDrive(context: Context? = null) {
        GoogleDriveService.clearSession()
        if (context != null) {
            viewModelScope.launch {
                runCatching {
                    AppSettingsRepository(context.applicationContext).update { cur ->
                        cur.copy(
                            driveLinked = false,
                            driveAccountEmail = "",
                            driveFolderId = "",
                            driveFolderUrl = ""
                        )
                    }
                }
            }
        }
        _driveVaultState.value = DriveVaultState(lastStatus = "Disconnected from Google Drive")
        showMessage("Google Drive disconnected.")
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            _storageUsageLoading.value = true
            val res = CloudStorageManager.measureLiveStorageUsage(repository.getActiveFirestore())
            _storageUsageLoading.value = false
            res.fold(
                onSuccess = { report ->
                    _storageUsageReport.value = report
                    if (report.hasPartialFailures) {
                        showMessage("Storage scan completed with warnings: ${CloudStorageManager.summarizeFailures(report.failedCollections)}")
                    }
                },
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
                val targetDb = CloudStorageManager.getOrCreateSecondaryFirestoreAsync(context, cfg)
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
                        val customDb = CloudStorageManager.getOrCreateSecondaryFirestoreAsync(context, cfg)
                        repository.switchFirestore(customDb, "CUSTOM_BACKUP", targetDatabaseId = cfg.normalizedDatabaseId())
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
                    putExtra(Intent.EXTRA_SUBJECT, "GVPL Nexus ERP Full 36-Collection Backup ($ts)")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Export GVPL ERP Full JSON Backup"))
                repository.recordAuditLog("Backup", "EXPORT", file.name, "Exported complete 36-collection workspace JSON backup")
                showMessage("Exported full 36-collection backup: ${file.name}")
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
                val mimeType = context.contentResolver.getType(uri)
                val fileName = runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "backup.json"
                val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Unable to read selected JSON file.")
                val uploadCheck = EnterpriseSecurityGuards.validateUploadFile(
                    fileName = fileName,
                    mimeType = mimeType,
                    bytes = rawBytes,
                    allowedKinds = setOf(UploadFileKind.JSON),
                    maxBytes = 32L * 1024L * 1024L
                )
                if (!uploadCheck.valid) {
                    _storageTransferProgress.value = StorageTransferProgress(
                        running = false,
                        phase = "Restore blocked",
                        errorMessage = uploadCheck.reason
                    )
                    showMessage("Restore blocked: ${uploadCheck.reason}")
                    return@launch
                }
                val jsonText = rawBytes.toString(Charsets.UTF_8)
                val integrity = AppSettingsEngine.verifyBackupBundleIntegrity(jsonText)
                if (!integrity.valid) {
                    val reason = integrity.errors.firstOrNull() ?: "Selected backup JSON failed integrity verification."
                    _storageTransferProgress.value = StorageTransferProgress(
                        running = false,
                        phase = "Restore blocked",
                        errorMessage = reason
                    )
                    showMessage("Restore blocked: $reason")
                    return@launch
                }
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

    fun syncStorageDraftFromCloudIfClean(
        cloudConfig: UniversalStoragePublicConfig,
        cloudSecrets: UniversalStorageAdminSecrets
    ) {
        val defaultCfg = UniversalStoragePublicConfig()
        val isCloudCfgNonDefault = cloudConfig != defaultCfg
        if (isCloudCfgNonDefault) {
            storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageConfig(it, cloudConfig) } }
        }
        if (!_hasUnsavedStorageDraft.value && (isCloudCfgNonDefault || !hasLoadedCachedConfig)) {
            _storageDraftConfig.value = cloudConfig
            _storageDraftAllowlistText.value = cloudConfig.lanAllowlistHosts.joinToString(", ")
        }

        val defaultSecs = UniversalStorageAdminSecrets()
        val isCloudSecsNonDefault = cloudSecrets != defaultSecs
        if (isCloudSecsNonDefault) {
            hasCloudSecretsSnapshot = true
            if (_session.value.isAdmin) {
                storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageSecrets(it, cloudSecrets) } }
            }
        }
        if (!_hasUnsavedStorageSecrets.value && (isCloudSecsNonDefault || !hasLoadedCachedSecrets)) {
            _storageDraftSecrets.value = cloudSecrets
        }
    }

    fun updateStorageDraftConfig(transform: (UniversalStoragePublicConfig) -> UniversalStoragePublicConfig) {
        _storageDraftConfig.value = transform(_storageDraftConfig.value)
        _hasUnsavedStorageDraft.value = true
    }

    fun updateStorageDraftAllowlist(text: String) {
        _storageDraftAllowlistText.value = text
        _hasUnsavedStorageDraft.value = true
    }

    fun updateStorageDraftSecrets(transform: (UniversalStorageAdminSecrets) -> UniversalStorageAdminSecrets) {
        _storageDraftSecrets.value = transform(_storageDraftSecrets.value)
        _hasUnsavedStorageSecrets.value = true
    }

    fun saveUniversalStorageSettings(
        config: UniversalStoragePublicConfig,
        secrets: UniversalStorageAdminSecrets? = null,
        onSaved: () -> Unit = {}
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to modify Universal Storage settings.")
            return
        }
        if (_savingStorageSettings.value) return
        lastFailedStorageRetry = { saveUniversalStorageSettings(config, secrets, onSaved) }
        _storageLastDiagnostic.value = null
        viewModelScope.launch {
            _savingStorageSettings.value = true
            try {
                val actorName = _session.value.member?.displayName?.ifBlank { "Admin" } ?: "Admin"
                val mergedSecrets = secrets?.let { inc ->
                    val localBaseline = storageAppContext?.let { StorageOfflineQueue.loadCachedStorageSecrets(it) }
                        ?: universalStorageSecrets.value
                    UniversalStorageEngine.mergePreservingMaskedSecrets(
                        incoming = inc,
                        existing = localBaseline,
                        preserveBlankFromExisting = !hasCloudSecretsSnapshot
                    )
                }
                if (mergedSecrets != null) {
                    val secRes = repository.saveUniversalStorageAdminSecrets(
                        secrets = mergedSecrets,
                        updatedByName = actorName,
                        preserveBlankFromExisting = !hasCloudSecretsSnapshot
                    )
                    if (secRes.isFailure) {
                        val errMsg = secRes.exceptionOrNull()?.localizedMessage ?: "Permission denied saving admin secrets."
                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError(
                            operationLabel = "Save Admin Secrets",
                            rawError = errMsg
                        )
                        showMessage("Failed to save server credentials: $errMsg")
                        return@launch
                    }
                }
                repository.saveUniversalStorageConfig(config, actorName).fold(
                    onSuccess = {
                        _storageDraftConfig.value = config
                        _storageDraftAllowlistText.value = config.lanAllowlistHosts.joinToString(", ")
                        _hasUnsavedStorageDraft.value = false
                        storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageConfig(it, config) } }
                        if (mergedSecrets != null) {
                            _storageDraftSecrets.value = mergedSecrets
                            _hasUnsavedStorageSecrets.value = false
                            hasCloudSecretsSnapshot = true
                            storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageSecrets(it, mergedSecrets) } }
                        }
                        _storageLastDiagnostic.value = null
                        recordStorageActivity(
                            actionTag = "SETTINGS_SAVED",
                            targetLabel = "Universal Storage",
                            summary = "Saved config (DB=${config.activeDatabaseProvider.label}, Files=${config.activeFileProvider.label}, Mirror=${config.liveMirrorTarget})",
                            tone = StorageActivityTone.INFO
                        )
                        showMessage("Universal Multi-Storage settings saved.")
                        onSaved()
                    },
                    onFailure = { err ->
                        val errMsg = err.localizedMessage ?: "Permission denied saving storage configuration."
                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError(
                            operationLabel = "Save Storage Profile",
                            rawError = errMsg
                        )
                        showMessage("Failed saving storage settings: $errMsg")
                    }
                )
            } finally {
                _savingStorageSettings.value = false
            }
        }
    }

    fun testUniversalStorageConnection(
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to test private server connections.")
            return
        }
        lastFailedStorageRetry = {
            testUniversalStorageConnection(profile, secrets, globalAllowLanHttp, lanAllowlist, isOtherCloud)
        }
        _storageLastDiagnostic.value = null
        viewModelScope.launch {
            _testingConnectionProfileId.value = profile.id
            try {
                val res = StorageAdapters.testLiveConnection(
                    profile = profile,
                    secrets = secrets,
                    globalAllowLanHttp = globalAllowLanHttp,
                    lanAllowlist = lanAllowlist,
                    isOtherCloud = isOtherCloud
                )
                _storageConnectionResults.value = _storageConnectionResults.value + (profile.id to res)
                if (res.status != ConnectionProbeStatus.CONNECTED) {
                    _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError(
                        operationLabel = "Test Live Connection (${profile.label})",
                        rawError = res.message
                    )
                }
                showMessage(res.message)
                val ctx = storageAppContext
                if (res.status == ConnectionProbeStatus.CONNECTED && ctx != null && _offlineStorageQueue.value.isNotEmpty()) {
                    flushOfflineStorageQueue(ctx, manual = false)
                }
            } finally {
                _testingConnectionProfileId.value = null
            }
        }
    }

    fun flushOfflineStorageQueue(context: Context, manual: Boolean = true) {
        if (_offlineQueueSyncing.value) return
        val appCtx = context.applicationContext
        storageAppContext = appCtx
        viewModelScope.launch {
            val items = StorageOfflineQueue.getItems(appCtx)
            _offlineStorageQueue.value = items
            if (items.isEmpty()) {
                if (manual) showMessage("Offline storage queue is already empty.")
                return@launch
            }
            _offlineQueueSyncing.value = true
            val cfg = universalStorageConfig.value
            val secs = universalStorageSecrets.value
            var syncedCount = 0
            var failedCount = 0
            var lastErr = ""

            for (item in items) {
                val (profile, secrets) = when (item.profileId) {
                    cfg.privateDatabaseProfile.id -> cfg.privateDatabaseProfile to secs.privateDatabaseSecrets
                    cfg.otherCloudDatabaseProfile.id -> cfg.otherCloudDatabaseProfile to secs.otherCloudDatabaseSecrets
                    cfg.privateFilesProfile.id -> cfg.privateFilesProfile to secs.privateFilesSecrets
                    cfg.otherCloudFilesProfile.id -> cfg.otherCloudFilesProfile to secs.otherCloudFilesSecrets
                    else -> if (item.kind == OfflineQueueKind.MIRROR_DOC) {
                        (if (item.isOtherCloud) cfg.otherCloudDatabaseProfile else cfg.privateDatabaseProfile) to
                            (if (item.isOtherCloud) secs.otherCloudDatabaseSecrets else secs.privateDatabaseSecrets)
                    } else {
                        (if (item.isOtherCloud) cfg.otherCloudFilesProfile else cfg.privateFilesProfile) to
                            (if (item.isOtherCloud) secs.otherCloudFilesSecrets else secs.privateFilesSecrets)
                    }
                }
                if (profile.hostUrl.isBlank()) {
                    failedCount++
                    lastErr = "Host URL empty for ${profile.label}"
                    StorageOfflineQueue.markRetryFailed(appCtx, item.id, lastErr)
                    continue
                }
                val opRes: Result<Unit> = if (item.kind == OfflineQueueKind.MIRROR_DOC) {
                    StorageAdapters.mirrorRawJsonToRemote(
                        collectionName = item.collectionName,
                        docId = item.docId,
                        rawJson = item.payloadJson,
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = cfg.allowLanHttp,
                        lanAllowlist = cfg.lanAllowlistHosts,
                        isOtherCloud = item.isOtherCloud
                    )
                } else {
                    val bytes = runCatching { Base64.decode(item.payloadJson, Base64.DEFAULT) }.getOrNull()
                    if (bytes == null) {
                        Result.failure(IllegalStateException("Corrupted cached file payload"))
                    } else {
                        StorageAdapters.uploadBytesToRemotePath(
                            profile = profile,
                            secrets = secrets,
                            globalAllowLanHttp = cfg.allowLanHttp,
                            lanAllowlist = cfg.lanAllowlistHosts,
                            relativePathInsideRoot = item.relativeTreePath,
                            fileName = item.fileName,
                            bytes = bytes,
                            mimeType = item.mimeType,
                            isOtherCloud = item.isOtherCloud
                        ).map { Unit }
                    }
                }
                if (opRes.isSuccess) {
                    StorageOfflineQueue.removeItem(appCtx, item.id)
                    syncedCount++
                } else {
                    failedCount++
                    lastErr = opRes.exceptionOrNull()?.localizedMessage ?: "Unreachable"
                    StorageOfflineQueue.markRetryFailed(appCtx, item.id, lastErr)
                }
            }

            val remaining = StorageOfflineQueue.getItems(appCtx)
            _offlineStorageQueue.value = remaining
            _offlineQueueSyncing.value = false

            if (syncedCount > 0) {
                val wasFailing = StorageOfflineQueue.isMirrorInFailureState(appCtx)
                if (remaining.isEmpty() && wasFailing) {
                    StorageOfflineQueue.setMirrorInFailureState(appCtx, false)
                    recordStorageActivity(
                        actionTag = "MIRROR_RECOVERED",
                        targetLabel = "Offline Queue",
                        summary = "Reconnected & auto-synced all $syncedCount queued item(s).",
                        tone = StorageActivityTone.SUCCESS,
                        contextOverride = appCtx
                    )
                } else {
                    recordStorageActivity(
                        actionTag = "QUEUE_FLUSH",
                        targetLabel = "Offline Queue",
                        summary = "Synced $syncedCount cached item(s) to target server (${remaining.size} remaining).",
                        tone = if (remaining.isEmpty()) StorageActivityTone.SUCCESS else StorageActivityTone.WARNING,
                        contextOverride = appCtx
                    )
                }
                _liveMirrorStatus.value = _liveMirrorStatus.value.copy(
                    lastMirrorAt = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date()),
                    lastMirrorOk = remaining.isEmpty(),
                    lastMessage = if (remaining.isEmpty()) {
                        "All $syncedCount queued items synced"
                    } else {
                        "Synced $syncedCount; ${remaining.size} still pending"
                    }
                )
                if (manual) {
                    showMessage("Auto-Sync flushed $syncedCount item(s). ${remaining.size} remaining.")
                }
            } else if (manual && failedCount > 0) {
                showMessage("Queue sync deferred ($failedCount unreachable): $lastErr")
            }
        }
    }

    fun exportEncryptedStorageConfigToUri(
        context: Context,
        uri: Uri,
        draftConfig: UniversalStoragePublicConfig,
        draftSecrets: UniversalStorageAdminSecrets,
        passphrase: String
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Admin can export encrypted storage settings & secrets.")
            return
        }
        viewModelScope.launch {
            val actorName = _session.value.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"
            val encRes = UniversalStorageEngine.encryptStorageConfigBundle(
                config = draftConfig,
                secrets = draftSecrets,
                passphrase = passphrase,
                exportedBy = actorName
            )
            encRes.fold(
                onSuccess = { jsonText ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(jsonText.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: error("Unable to open destination file for writing.")
                    }.fold(
                        onSuccess = {
                            recordStorageActivity(
                                actionTag = "CONFIG_EXPORT",
                                targetLabel = "AES-256 Vault",
                                summary = "Exported password-encrypted storage & secret vault (.gvplcfg.json) by $actorName",
                                tone = StorageActivityTone.SUCCESS,
                                contextOverride = context
                            )
                            showMessage("Exported password-protected encrypted storage config (.gvplcfg.json).")
                        },
                        onFailure = { err ->
                            showMessage("Export failed: ${err.localizedMessage}")
                        }
                    )
                },
                onFailure = { err ->
                    showMessage(err.localizedMessage ?: "Export encryption failed.")
                }
            )
        }
    }

    fun previewEncryptedStorageConfigFromUri(
        context: Context,
        uri: Uri,
        passphrase: String,
        onDecrypted: (DecryptedStorageConfigBundle) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!_session.value.isAdmin) {
            onError("Only Workspace Admin can import encrypted storage settings.")
            return
        }
        viewModelScope.launch {
            val textRes = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read selected config file.")
            }
            if (textRes.isFailure) {
                onError(textRes.exceptionOrNull()?.localizedMessage ?: "Read failed")
                return@launch
            }
            UniversalStorageEngine.decryptStorageConfigBundle(textRes.getOrThrow(), passphrase).fold(
                onSuccess = { bundle -> onDecrypted(bundle) },
                onFailure = { err -> onError(err.localizedMessage ?: "Decryption failed") }
            )
        }
    }

    fun applyImportedStorageConfigBundle(
        context: Context,
        bundle: DecryptedStorageConfigBundle
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Admin can apply imported storage settings.")
            return
        }
        viewModelScope.launch {
            val actorName = _session.value.member?.displayName?.ifBlank { "Admin" } ?: "Admin"
            val secRes = repository.saveUniversalStorageAdminSecrets(bundle.secrets, actorName)
            if (secRes.isFailure) {
                showMessage("Failed importing admin secrets: ${secRes.exceptionOrNull()?.localizedMessage}")
                return@launch
            }
            repository.saveUniversalStorageConfig(bundle.config, actorName).fold(
                onSuccess = {
                    _storageDraftConfig.value = bundle.config
                    _storageDraftAllowlistText.value = bundle.config.lanAllowlistHosts.joinToString(", ")
                    _storageDraftSecrets.value = bundle.secrets
                    _hasUnsavedStorageDraft.value = false
                    _hasUnsavedStorageSecrets.value = false
                    recordStorageActivity(
                        actionTag = "CONFIG_IMPORT",
                        targetLabel = bundle.config.privateDatabaseProfile.label,
                        summary = "Imported encrypted config (exported by ${bundle.exportedBy.ifBlank { "Admin" }}); DB=${bundle.config.activeDatabaseProvider.label}, Files=${bundle.config.activeFileProvider.label}",
                        tone = StorageActivityTone.SUCCESS,
                        contextOverride = context
                    )
                    showMessage("Imported & activated encrypted storage configuration.")
                },
                onFailure = { err ->
                    showMessage("Failed applying imported config: ${err.localizedMessage}")
                }
            )
        }
    }

    fun activateDatabaseProvider(
        context: Context,
        provider: DatabaseProviderType,
        customCfg: CustomFirebaseConfig = CustomFirebaseConfig(),
        onCustomProfileSaved: (String) -> Unit = {}
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to hot-swap active database provider.")
            return
        }
        if (_switchingStorageProvider.value || _storageTransferProgress.value.running) return
        lastFailedStorageRetry = { activateDatabaseProvider(context, provider, customCfg, onCustomProfileSaved) }
        _storageLastDiagnostic.value = null
        viewModelScope.launch {
            _switchingStorageProvider.value = true
            try {
                val currentCfg = if (_hasUnsavedStorageDraft.value) {
                    _storageDraftConfig.value.copy(
                        lanAllowlistHosts = _storageDraftAllowlistText.value
                            .split(",", "\n", ";")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                    )
                } else universalStorageConfig.value
                val secrets = if (_hasUnsavedStorageSecrets.value) _storageDraftSecrets.value else universalStorageSecrets.value
                val actorName = _session.value.member?.displayName?.ifBlank { "Admin" } ?: "Admin"
                when (provider) {
                    DatabaseProviderType.FIREBASE_PRIMARY -> {
                        val nextCfg = currentCfg.copy(activeDatabaseProvider = provider, databaseSyncMode = StorageSyncMode.ACTIVE_PRIMARY)
                        repository.saveUniversalStorageConfig(nextCfg, actorName).fold(
                            onSuccess = {
                                repository.resetToDefaultFirestore()
                                onCustomProfileSaved("PRIMARY")
                                _storageDraftConfig.value = nextCfg
                                _hasUnsavedStorageDraft.value = false
                                runCatching { StorageOfflineQueue.saveCachedStorageConfig(context.applicationContext, nextCfg) }
                                refreshStorageUsage()
                                recordStorageActivity(
                                    actionTag = "SWITCH",
                                    targetLabel = provider.label,
                                    summary = "Hot-swapped active Database to Primary Firebase",
                                    tone = StorageActivityTone.SUCCESS,
                                    contextOverride = context
                                )
                                showMessage("Hot-swapped active Database to Primary Firebase. Google Sign-In & Gemini AI stay active.")
                            },
                            onFailure = { err ->
                                val msg = err.localizedMessage ?: "Failed updating active Database provider."
                                _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Switch Database (${provider.label})", msg)
                                showMessage("Failed switching Database: $msg")
                            }
                        )
                    }
                    DatabaseProviderType.FIREBASE_CUSTOM -> {
                        if (!customCfg.isComplete()) {
                            val msg = "Enter Custom Backup Firebase Project ID, API Key & App ID first."
                            _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Switch Custom Firebase", msg)
                            showMessage(msg)
                            return@launch
                        }
                        val probe = CloudStorageManager.testSecondaryConnection(context, customCfg)
                        probe.fold(
                            onSuccess = {
                                val nextCfg = currentCfg.copy(activeDatabaseProvider = provider, databaseSyncMode = StorageSyncMode.ACTIVE_PRIMARY)
                                repository.saveUniversalStorageConfig(nextCfg, actorName).fold(
                                    onSuccess = {
                                        val customDb = CloudStorageManager.getOrCreateSecondaryFirestoreAsync(context, customCfg)
                                        repository.switchFirestore(customDb, "CUSTOM_BACKUP", customCfg.normalizedDatabaseId())
                                        onCustomProfileSaved("CUSTOM_BACKUP")
                                        _storageDraftConfig.value = nextCfg
                                        _hasUnsavedStorageDraft.value = false
                                        runCatching { StorageOfflineQueue.saveCachedStorageConfig(context.applicationContext, nextCfg) }
                                        refreshStorageUsage()
                                        recordStorageActivity(
                                            actionTag = "SWITCH",
                                            targetLabel = customCfg.projectId,
                                            summary = "Hot-swapped active Database to Custom Backup Firebase (${customCfg.projectId})",
                                            tone = StorageActivityTone.SUCCESS,
                                            contextOverride = context
                                        )
                                        showMessage("Hot-swapped Database to Custom Backup Firebase (${customCfg.projectId}).")
                                    },
                                    onFailure = { err ->
                                        val msg = err.localizedMessage ?: "Failed saving active Database switch."
                                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Switch Custom Firebase", msg)
                                        showMessage("Failed switching Database: $msg")
                                    }
                                )
                            },
                            onFailure = { err ->
                                val msg = "Custom Firebase unreachable: ${err.localizedMessage}"
                                _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Switch Custom Firebase", msg)
                                showMessage(msg)
                            }
                        )
                    }
                    DatabaseProviderType.PRIVATE_SERVER, DatabaseProviderType.OTHER_CLOUD -> {
                        val isOther = provider == DatabaseProviderType.OTHER_CLOUD
                        val profile = if (isOther) currentCfg.otherCloudDatabaseProfile else currentCfg.privateDatabaseProfile
                        val sec = if (isOther) secrets.otherCloudDatabaseSecrets else secrets.privateDatabaseSecrets
                        _testingConnectionProfileId.value = profile.id
                        val probe = StorageAdapters.testLiveConnection(
                            profile = profile,
                            secrets = sec,
                            globalAllowLanHttp = currentCfg.allowLanHttp,
                            lanAllowlist = currentCfg.lanAllowlistHosts,
                            isOtherCloud = isOther
                        )
                        _storageConnectionResults.value = _storageConnectionResults.value + (profile.id to probe)
                        _testingConnectionProfileId.value = null
                        if (probe.status != ConnectionProbeStatus.CONNECTED) {
                            _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError(
                                operationLabel = "Activate ${provider.label}",
                                rawError = probe.message
                            )
                            showMessage("Cannot activate ${provider.label}: ${probe.message}")
                            return@launch
                        }
                        val nextCfg = currentCfg.copy(activeDatabaseProvider = provider, databaseSyncMode = StorageSyncMode.ACTIVE_PRIMARY)
                        if (_hasUnsavedStorageSecrets.value) {
                            val secRes = repository.saveUniversalStorageAdminSecrets(secrets, actorName, preserveBlankFromExisting = !hasCloudSecretsSnapshot)
                            if (secRes.isFailure) {
                                val msg = secRes.exceptionOrNull()?.localizedMessage ?: "Permission denied saving secrets."
                                _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Save Admin Secrets", msg)
                                showMessage("Failed saving server secrets before switch: $msg")
                                return@launch
                            }
                            _hasUnsavedStorageSecrets.value = false
                            hasCloudSecretsSnapshot = true
                            runCatching { StorageOfflineQueue.saveCachedStorageSecrets(context.applicationContext, secrets) }
                        }
                        repository.saveUniversalStorageConfig(nextCfg, actorName).fold(
                            onSuccess = {
                                _storageDraftConfig.value = nextCfg
                                _hasUnsavedStorageDraft.value = false
                                runCatching { StorageOfflineQueue.saveCachedStorageConfig(context.applicationContext, nextCfg) }
                                recordStorageActivity(
                                    actionTag = "SWITCH",
                                    targetLabel = profile.label,
                                    summary = "Hot-swapped active Database to ${profile.label} (${provider.label})",
                                    tone = StorageActivityTone.SUCCESS,
                                    contextOverride = context
                                )
                                showMessage("Hot-swapped active Database to ${profile.label}. Google Sign-In & Gemini AI stay active.")
                            },
                            onFailure = { err ->
                                val msg = err.localizedMessage ?: "Permission denied saving storage switch."
                                _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Activate ${provider.label}", msg)
                                showMessage("Failed activating ${provider.label}: $msg")
                            }
                        )
                    }
                }
            } finally {
                _switchingStorageProvider.value = false
                _testingConnectionProfileId.value = null
            }
        }
    }

    fun activateFileProvider(provider: FileProviderType) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to hot-swap active File Storage provider.")
            return
        }
        if (_switchingStorageProvider.value || _storageTransferProgress.value.running) return
        lastFailedStorageRetry = { activateFileProvider(provider) }
        _storageLastDiagnostic.value = null
        viewModelScope.launch {
            _switchingStorageProvider.value = true
            try {
                val currentCfg = if (_hasUnsavedStorageDraft.value) {
                    _storageDraftConfig.value.copy(
                        lanAllowlistHosts = _storageDraftAllowlistText.value
                            .split(",", "\n", ";")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                    )
                } else universalStorageConfig.value
                val secrets = if (_hasUnsavedStorageSecrets.value) _storageDraftSecrets.value else universalStorageSecrets.value
                val actorName = _session.value.member?.displayName?.ifBlank { "Admin" } ?: "Admin"
                if (provider != FileProviderType.GOOGLE_DRIVE) {
                    val isOther = provider == FileProviderType.OTHER_CLOUD
                    val profile = if (isOther) currentCfg.otherCloudFilesProfile else currentCfg.privateFilesProfile
                    val sec = if (isOther) secrets.otherCloudFilesSecrets else secrets.privateFilesSecrets
                    _testingConnectionProfileId.value = profile.id
                    val probe = StorageAdapters.testLiveConnection(
                        profile = profile,
                        secrets = sec,
                        globalAllowLanHttp = currentCfg.allowLanHttp,
                        lanAllowlist = currentCfg.lanAllowlistHosts,
                        isOtherCloud = isOther
                    )
                    _storageConnectionResults.value = _storageConnectionResults.value + (profile.id to probe)
                    _testingConnectionProfileId.value = null
                    if (probe.status != ConnectionProbeStatus.CONNECTED) {
                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError(
                            operationLabel = "Switch File Vault (${provider.label})",
                            rawError = probe.message
                        )
                        showMessage("Cannot switch Files to ${provider.label}: ${probe.message}")
                        return@launch
                    }
                    if (_hasUnsavedStorageSecrets.value) {
                        val secRes = repository.saveUniversalStorageAdminSecrets(secrets, actorName, preserveBlankFromExisting = !hasCloudSecretsSnapshot)
                        if (secRes.isFailure) {
                            val msg = secRes.exceptionOrNull()?.localizedMessage ?: "Permission denied saving secrets."
                            _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Save Admin Secrets", msg)
                            showMessage("Failed saving file vault secrets: $msg")
                            return@launch
                        }
                        _hasUnsavedStorageSecrets.value = false
                        hasCloudSecretsSnapshot = true
                        storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageSecrets(it, secrets) } }
                    }
                }
                val nextCfg = currentCfg.copy(activeFileProvider = provider, fileSyncMode = StorageSyncMode.ACTIVE_PRIMARY)
                repository.saveUniversalStorageConfig(nextCfg, actorName).fold(
                    onSuccess = {
                        _storageDraftConfig.value = nextCfg
                        _hasUnsavedStorageDraft.value = false
                        storageAppContext?.let { runCatching { StorageOfflineQueue.saveCachedStorageConfig(it, nextCfg) } }
                        recordStorageActivity(
                            actionTag = "SWITCH",
                            targetLabel = provider.label,
                            summary = "Hot-swapped active File Vault to ${provider.label}",
                            tone = StorageActivityTone.SUCCESS
                        )
                        showMessage("Hot-swapped active File Vault to ${provider.label}. All future PDFs & MTCs will save inside GVPL_ERP/ tree folders there.")
                    },
                    onFailure = { err ->
                        val msg = err.localizedMessage ?: "Permission denied switching File Vault."
                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("Switch File Vault (${provider.label})", msg)
                        showMessage("Failed switching File Vault: $msg")
                    }
                )
            } finally {
                _switchingStorageProvider.value = false
                _testingConnectionProfileId.value = null
            }
        }
    }

    fun runTwoWayStorageSync(
        direction: String,
        useOtherCloud: Boolean = false,
        resumeFromCheckpoint: Boolean = true
    ) {
        if (!_session.value.isAdmin) {
            showMessage("Admin permission required to run 2-Way Storage Sync.")
            return
        }
        if (_switchingStorageProvider.value || _storageTransferProgress.value.running) return
        lastFailedStorageRetry = { runTwoWayStorageSync(direction, useOtherCloud, resumeFromCheckpoint) }
        _storageLastDiagnostic.value = null
        viewModelScope.launch {
            _switchingStorageProvider.value = true
            try {
                val cfg = if (_hasUnsavedStorageDraft.value) {
                    _storageDraftConfig.value.copy(
                        lanAllowlistHosts = _storageDraftAllowlistText.value
                            .split(",", "\n", ";")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                    )
                } else universalStorageConfig.value
                val secs = if (_hasUnsavedStorageSecrets.value) _storageDraftSecrets.value else universalStorageSecrets.value
                val profile = if (useOtherCloud) cfg.otherCloudDatabaseProfile else cfg.privateDatabaseProfile
                val secrets = if (useOtherCloud) secs.otherCloudDatabaseSecrets else secs.privateDatabaseSecrets
                if (profile.hostUrl.isBlank()) {
                    val msg = "Enter server Host URL and test connection before running 2-Way Sync."
                    _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("2-Way $direction Sync", msg)
                    showMessage(msg)
                    return@launch
                }
                val ctx = storageAppContext
                val existingChk = if (resumeFromCheckpoint) _migrationCheckpoint.value else {
                    if (ctx != null) StorageOfflineQueue.clearCheckpoint(ctx)
                    _migrationCheckpoint.value = null
                    null
                }
                val isPull = direction.equals("PULL", ignoreCase = true)
                val saveChk: (MigrationCheckpoint) -> Unit = { chk ->
                    _migrationCheckpoint.value = chk
                    if (ctx != null) StorageOfflineQueue.saveCheckpoint(ctx, chk)
                }
                val clearChk: () -> Unit = {
                    _migrationCheckpoint.value = null
                    if (ctx != null) StorageOfflineQueue.clearCheckpoint(ctx)
                }

                val res = if (isPull) {
                    StorageAdapters.pullCollectionsWithIntegrity(
                        targetDb = repository.getActiveFirestore(),
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = cfg.allowLanHttp,
                        lanAllowlist = cfg.lanAllowlistHosts,
                        isOtherCloud = useOtherCloud,
                        existingCheckpoint = existingChk,
                        onCheckpointSaved = saveChk,
                        onCheckpointCleared = clearChk
                    ) { _storageTransferProgress.value = it }
                } else {
                    StorageAdapters.pushCollectionsWithIntegrity(
                        sourceDb = repository.getActiveFirestore(),
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = cfg.allowLanHttp,
                        lanAllowlist = cfg.lanAllowlistHosts,
                        isOtherCloud = useOtherCloud,
                        existingCheckpoint = existingChk,
                        onCheckpointSaved = saveChk,
                        onCheckpointCleared = clearChk
                    ) { _storageTransferProgress.value = it }
                }
                res.fold(
                    onSuccess = { report ->
                        _migrationIntegrityReport.value = report
                        _storageLastDiagnostic.value = null
                        val actionTag = if (isPull) "SYNC_PULL" else "SYNC_PUSH"
                        val summary = "Verified ${report.direction}: ${report.totalDocs} docs across ${report.verifiedCollections}/${report.totalCollections} collections (SHA-256 ${report.manifestSha256.take(12)}). Source preserved by Safety Lock."
                        recordStorageActivity(
                            actionTag = actionTag,
                            targetLabel = profile.label,
                            summary = summary,
                            tone = StorageActivityTone.SUCCESS
                        )
                        showMessage("2-Way ${report.direction} verified (${report.verifiedCollections}/${report.totalCollections} SHA-256 matched). Source data protected.")
                    },
                    onFailure = { err ->
                        val chkSize = _migrationCheckpoint.value?.completedCollections?.size ?: 0
                        val actionTag = if (isPull) "SYNC_PULL" else "SYNC_PUSH"
                        val msg = err.localizedMessage ?: "2-Way $direction interrupted."
                        _storageLastDiagnostic.value = UniversalStorageEngine.classifyStorageError("2-Way $direction Sync", msg)
                        recordStorageActivity(
                            actionTag = actionTag,
                            targetLabel = profile.label,
                            summary = "2-Way $direction interrupted at $chkSize/36 collections (resume checkpoint saved): $msg",
                            tone = StorageActivityTone.WARNING
                        )
                        showMessage("2-Way $direction paused: $msg")
                    }
                )
            } finally {
                _switchingStorageProvider.value = false
            }
        }
    }

    fun discardMigrationCheckpoint(context: Context) {
        storageAppContext = context.applicationContext
        StorageOfflineQueue.clearCheckpoint(context.applicationContext)
        _migrationCheckpoint.value = null
        showMessage("Cleared incomplete migration checkpoint.")
    }

    fun confirmMigrationIntegritySafetyLock(context: Context) {
        if (!_session.value.isAdmin) {
            showMessage("Only Workspace Admin can confirm migration integrity verification.")
            return
        }
        val current = _migrationIntegrityReport.value ?: return
        val adminName = _session.value.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"
        val ts = StorageOfflineQueue.nowTimestamp()
        _migrationIntegrityReport.value = current.copy(
            adminVerifiedSafetyUnlock = true,
            verifiedByAdmin = adminName,
            verifiedAtIso = ts
        )
        recordStorageActivity(
            actionTag = "INTEGRITY_VERIFIED",
            targetLabel = current.profileLabel,
            summary = "Admin $adminName verified ${current.direction} SHA-256 manifest (${current.manifestSha256.take(12)}) for ${current.totalDocs} docs. Source preserved.",
            tone = StorageActivityTone.SUCCESS,
            contextOverride = context
        )
        showMessage("Integrity verification recorded for $adminName. Source data stays safely untouched.")
    }

    // -------------------------------------------------------------------------
    // PHASE 2 ENTERPRISE ACTIONS: PO APPROVAL, GST BILLING, VALVE SERIALS / MTC
    // -------------------------------------------------------------------------
    fun approvePurchaseOrder(po: PurchaseDocRecord) {
        val allowed = com.example.data.PurchaseValidation.canApprovePurchaseDoc(
            docType = po.docType,
            netAmount = po.netAmount,
            hasApprovePerm = canCurrentUserApprove("Purchase"),
            isAdmin = _session.value.isAdmin
        )
        if (!allowed) {
            if (po.docType.equals("PO", ignoreCase = true) && EnterpriseEngines.isHighValuePo(po.netAmount)) {
                showMessage("Only Admin / Managing Director can approve high-value POs (> INR 50,000).")
            } else {
                showMessage("Access Denied: Purchase Approve permission is required to approve ${po.docNo}.")
            }
            return
        }
        val actorName = _session.value.member?.displayName?.ifBlank { "GVPL" } ?: "GVPL"
        val cleanRemark = po.remark.replace(EnterpriseEngines.PO_APPROVAL_TAG, "").trim()
        val approved = po.copy(
            status = "APPROVED",
            updatedByName = actorName,
            remark = if (cleanRemark.isBlank()) "Approved by $actorName" else "$cleanRemark | Approved by $actorName"
        )
        savePurchaseDoc(approved, allowApproveAction = true)
        viewModelScope.launch {
            repository.recordAuditLog(
                "Purchase",
                "APPROVE",
                po.docNo,
                "Approved ${if (EnterpriseEngines.isHighValuePo(po.netAmount)) "high-value " else ""}PO ${po.docNo} (INR ${String.format(Locale.US, "%.2f", po.netAmount)}) for ${po.partyName}"
            )
        }
    }

    fun saveFinanceVoucher(voucher: FinanceVoucherRecord, overrideReason: String = "") {
        val isEdit = voucher.id.isNotBlank()
        if (!requireModuleAction("Account Master", if (isEdit) 'M' else 'W')) return
        val existing = allFinanceVouchers.value
        val previous = if (isEdit) existing.firstOrNull { it.id == voucher.id } else null
        val isAdmin = _session.value.isAdmin
        viewModelScope.launch {
            val fy = selectedFinancialYear.value.ifBlank { AccountsGstValidation.currentFinancialYear() }
            val todayIso = GvplSalesCatalog.todayIso()
            val normalizedDate = AccountsGstValidation.normalizeIsoDate(voucher.voucherDate.ifBlank { todayIso })
            val docNo = voucher.voucherNo.trim().ifBlank {
                AccountsGstValidation.nextVoucherDocNo(voucher.voucherType, fy, existing)
            }
            val balance = AccountsGstValidation.round2((voucher.netAmount - voucher.paidAmount).coerceAtLeast(0.0))
            val computedStatus = when {
                voucher.status == "CANCELLED" -> "CANCELLED"
                voucher.voucherType in listOf("RECEIPT", "PAYMENT") -> "PAID"
                balance <= 0.01 && voucher.netAmount > 0.0 -> "PAID"
                voucher.paidAmount > 0.01 -> "PARTIAL"
                else -> "UNPAID"
            }
            val finalRec = voucher.copy(
                voucherNo = docNo,
                voucherDate = normalizedDate,
                dueDate = voucher.dueDate.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) }.orEmpty(),
                partyName = voucher.partyName.trim(),
                partyGstin = voucher.partyGstin.trim().uppercase(),
                balanceAmount = if (voucher.voucherType in listOf("RECEIPT", "PAYMENT")) 0.0 else balance,
                status = computedStatus,
                currency = voucher.currency.ifBlank { "INR" }.uppercase(),
                exchangeRate = if (voucher.exchangeRate > 0.0) voucher.exchangeRate else 1.0,
                remark = if (overrideReason.isNotBlank() && !voucher.remark.contains(overrideReason.trim(), true)) {
                    "${voucher.remark} [Override: ${overrideReason.trim()}]".trim()
                } else voucher.remark
            )
            val validation = if (finalRec.isExport || finalRec.voucherType.equals("EXPORT_INVOICE", true)) {
                AccountsGstValidation.validateExportInvoice(
                    voucher = finalRec,
                    existingVouchers = existing,
                    isEdit = isEdit,
                    previousVoucher = previous,
                    isAdmin = isAdmin,
                    overrideReason = overrideReason
                )
            } else {
                AccountsGstValidation.validateVoucher(
                    voucher = finalRec,
                    existingVouchers = existing,
                    purchaseDocs = allPurchaseDocs.value,
                    storeTxns = allStoreTxns.value,
                    isEdit = isEdit,
                    previousVoucher = previous,
                    isAdmin = isAdmin,
                    overrideReason = overrideReason
                )
            }
            if (!validation.isValid) {
                showMessage(validation.hardErrors.first())
                return@launch
            }
            val updates = mapOf(
                "voucherType" to finalRec.voucherType,
                "voucherNo" to finalRec.voucherNo,
                "voucherDate" to finalRec.voucherDate,
                "dueDate" to finalRec.dueDate,
                "partyName" to finalRec.partyName,
                "partyGstin" to finalRec.partyGstin,
                "partyType" to finalRec.partyType,
                "gstType" to finalRec.gstType,
                "refDocNo" to finalRec.refDocNo,
                "soOrPoNo" to finalRec.soOrPoNo,
                "ewayBillNo" to finalRec.ewayBillNo,
                "vehicleNo" to finalRec.vehicleNo,
                "transportName" to finalRec.transportName,
                "itemsJson" to finalRec.itemsJson,
                "subTotal" to finalRec.subTotal,
                "freightAmount" to finalRec.freightAmount,
                "packingAmount" to finalRec.packingAmount,
                "cgstAmount" to finalRec.cgstAmount,
                "sgstAmount" to finalRec.sgstAmount,
                "igstAmount" to finalRec.igstAmount,
                "tcsAmount" to finalRec.tcsAmount,
                "tdsAmount" to finalRec.tdsAmount,
                "roundOffAmount" to finalRec.roundOffAmount,
                "netAmount" to finalRec.netAmount,
                "paidAmount" to finalRec.paidAmount,
                "balanceAmount" to finalRec.balanceAmount,
                "paymentMode" to finalRec.paymentMode,
                "paymentRef" to finalRec.paymentRef,
                "isExport" to finalRec.isExport,
                "currency" to finalRec.currency,
                "exchangeRate" to finalRec.exchangeRate,
                "incoterms" to finalRec.incoterms,
                "portOfLoading" to finalRec.portOfLoading,
                "portOfDischarge" to finalRec.portOfDischarge,
                "shippingBillNo" to finalRec.shippingBillNo,
                "lutOrIgstType" to finalRec.lutOrIgstType,
                "packingCratesJson" to finalRec.packingCratesJson.take(16000),
                "status" to finalRec.status,
                "remark" to finalRec.remark
            )
            repository.saveDocument("finance_vouchers", finalRec.id.ifBlank { null }, { u, m -> finalRec.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val warnText = if (validation.softWarnings.isNotEmpty()) " (${validation.softWarnings.first()})" else ""
                        showMessage("Saved ${finalRec.voucherType.replace("_", " ")} ${finalRec.voucherNo}$warnText")
                        val overrideNote = if (overrideReason.isNotBlank()) " | Override: ${overrideReason.trim()}" else ""
                        repository.recordAuditLog(
                            "Accounts & Billing",
                            if (!isEdit) "CREATE" else "UPDATE",
                            finalRec.voucherNo,
                            "${finalRec.partyName} ${finalRec.currency} ${String.format(Locale.US, "%.2f", finalRec.netAmount)}$overrideNote"
                        )
                    },
                    onFailure = { showMessage("Voucher save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun cancelFinanceVoucher(voucher: FinanceVoucherRecord, reason: String) {
        if (voucher.id.isBlank()) return
        val caps = AccountsGstCapabilities(
            canWrite = canCurrentUserWrite("Account Master"),
            canModify = canCurrentUserModify("Account Master"),
            canDelete = canCurrentUserDelete("Account Master"),
            isAdmin = _session.value.isAdmin
        )
        if (!AccountsGstValidation.canCancelVoucher(voucher, caps)) {
            showMessage("Cannot cancel ${voucher.voucherNo}: ${AccountsGstValidation.voucherLockReason(voucher) ?: "Permission denied"}. Admin override required.")
            return
        }
        val cleanReason = reason.trim()
        if (cleanReason.isEmpty()) {
            showMessage("Cancellation reason is required.")
            return
        }
        viewModelScope.launch {
            val newRemark = "${voucher.remark} [CANCELLED: $cleanReason]".trim()
            repository.updateFields(
                "finance_vouchers",
                voucher.id,
                mapOf(
                    "status" to "CANCELLED",
                    "balanceAmount" to 0.0,
                    "remark" to newRemark.take(500)
                )
            ).fold(
                onSuccess = {
                    showMessage("Cancelled ${voucher.voucherNo}")
                    repository.recordAuditLog("Accounts & Billing", "CANCEL", voucher.voucherNo, "Reason: $cleanReason")
                },
                onFailure = { showMessage("Cancel failed: ${it.localizedMessage}") }
            )
        }
    }

    fun reopenFinanceVoucher(voucher: FinanceVoucherRecord, reason: String) {
        if (voucher.id.isBlank()) return
        if (!_session.value.isAdmin) {
            showMessage("Only Admins can reopen cancelled vouchers.")
            return
        }
        if (!AccountsGstValidation.isVoucherCancelled(voucher)) {
            showMessage("Voucher ${voucher.voucherNo} is not cancelled.")
            return
        }
        val cleanReason = reason.trim()
        if (cleanReason.isEmpty()) {
            showMessage("Admin reopen reason is required.")
            return
        }
        viewModelScope.launch {
            val bal = AccountsGstValidation.round2((voucher.netAmount - voucher.paidAmount).coerceAtLeast(0.0))
            val restoredStatus = when {
                voucher.voucherType in listOf("RECEIPT", "PAYMENT") -> "PAID"
                bal <= 0.01 && voucher.netAmount > 0.0 -> "PAID"
                voucher.paidAmount > 0.01 -> "PARTIAL"
                else -> "UNPAID"
            }
            val newRemark = "${voucher.remark} [REOPENED: $cleanReason]".trim()
            repository.updateFields(
                "finance_vouchers",
                voucher.id,
                mapOf(
                    "status" to restoredStatus,
                    "balanceAmount" to if (voucher.voucherType in listOf("RECEIPT", "PAYMENT")) 0.0 else bal,
                    "remark" to newRemark.take(500)
                )
            ).fold(
                onSuccess = {
                    showMessage("Reopened ${voucher.voucherNo} ($restoredStatus)")
                    repository.recordAuditLog("Accounts & Billing", "REOPEN", voucher.voucherNo, "Admin reopen: $cleanReason")
                },
                onFailure = { showMessage("Reopen failed: ${it.localizedMessage}") }
            )
        }
    }

    fun recordVoucherSettlement(voucher: FinanceVoucherRecord, amountNow: Double, mode: String, ref: String) {
        if (!requireModuleAction("Account Master", 'M')) return
        if (voucher.id.isBlank()) return
        val check = AccountsGstValidation.validateSettlement(
            voucher = voucher,
            amount = amountNow,
            paymentMode = mode,
            paymentRef = ref
        )
        if (!check.isValid) {
            showMessage(check.hardErrors.first())
            return
        }
        viewModelScope.launch {
            val updFields = mapOf(
                "paidAmount" to check.newPaidAmount,
                "balanceAmount" to check.newBalanceAmount,
                "status" to check.newStatus,
                "paymentMode" to mode.trim().ifBlank { voucher.paymentMode },
                "paymentRef" to ref.trim().ifBlank { voucher.paymentRef }
            )
            // Strictly await updating the parent invoice/bill BEFORE creating the contra Receipt/Payment
            val updateRes = repository.updateFields("finance_vouchers", voucher.id, updFields)
            if (updateRes.isFailure) {
                showMessage("Settlement failed: ${updateRes.exceptionOrNull()?.localizedMessage ?: "error"}")
                return@launch
            }
            val todayIso = GvplSalesCatalog.todayIso()
            val contraType = if (voucher.voucherType == "PURCHASE_BILL") "PAYMENT" else "RECEIPT"
            val contraNo = AccountsGstValidation.nextVoucherDocNo(
                contraType,
                selectedFinancialYear.value.ifBlank { AccountsGstValidation.currentFinancialYear() },
                allFinanceVouchers.value
            )
            val contraRec = FinanceVoucherRecord(
                voucherType = contraType,
                voucherNo = contraNo,
                voucherDate = todayIso,
                partyName = voucher.partyName,
                partyGstin = voucher.partyGstin,
                partyType = voucher.partyType,
                refDocNo = voucher.voucherNo,
                soOrPoNo = voucher.soOrPoNo,
                subTotal = check.normalizedAmount,
                netAmount = check.normalizedAmount,
                paidAmount = check.normalizedAmount,
                balanceAmount = 0.0,
                paymentMode = mode.trim().ifBlank { "NEFT / RTGS" },
                paymentRef = ref.trim(),
                currency = voucher.currency.ifBlank { "INR" },
                exchangeRate = if (voucher.exchangeRate > 0.0) voucher.exchangeRate else 1.0,
                status = "PAID",
                remark = "Settlement against ${voucher.voucherNo}"
            )
            repository.saveDocument("finance_vouchers", null, { u, m -> contraRec.toCreateMap(u, m) }, emptyMap())
                .fold(
                    onSuccess = {
                        showMessage("Settled ${voucher.currency.ifBlank { "INR" }} ${Phase4Engines.fmtInr(check.normalizedAmount)} on ${voucher.voucherNo} ($contraNo)")
                        repository.recordAuditLog("Accounts & Billing", "SETTLE", voucher.voucherNo, "$contraNo ${voucher.currency} ${check.normalizedAmount} via $mode")
                    },
                    onFailure = {
                        showMessage("Invoice updated, but contra $contraType save failed: ${it.localizedMessage}")
                    }
                )
        }
    }

    fun createSalesInvoiceFromChallan(dc: DispatchRecord) {
        if (!requireModuleAction("Account Master", 'W')) return
        val todayIso = GvplSalesCatalog.todayIso()
        val party = parties.value.firstOrNull { it.companyName.equals(dc.customerName, true) }
        val dueIso = AccountsGstValidation.normalizeIsoDate(
            EnterpriseEngines.addDaysToDate(todayIso, (party?.creditDays ?: 30).coerceAtLeast(7))
        )
        val companyGstin = companyInfo.value.gstin.ifBlank { "24" }
        val custGstin = dc.customerGstin.ifBlank { party?.gstin.orEmpty() }
        val isInter = custGstin.length >= 2 && companyGstin.length >= 2 && custGstin.take(2) != companyGstin.take(2)
        val taxDefaults = ErpValidation.resolvePartyTaxDefaults(party)
        val tcsPct = if (taxDefaults.tcsApplicable) taxDefaults.tcsPercent else 0.0
        val tdsPct = if (taxDefaults.tdsApplicable) taxDefaults.tdsPercent else 0.0
        val plan = AccountsGstValidation.buildInvoiceFromDispatchPlan(
            dc = dc.copy(customerGstin = custGstin),
            salesDocs = salesDocs.value,
            existingVouchers = allFinanceVouchers.value,
            todayIso = todayIso,
            dueDateIso = dueIso,
            gstType = if (isInter) "IGST" else "CGST_SGST",
            defaultGstPercent = 18.0,
            tcsPercent = tcsPct,
            tdsPercent = tdsPct
        )
        if (!plan.isValid || plan.voucher == null) {
            showMessage(plan.hardErrors.firstOrNull() ?: "Cannot build invoice from DC ${dc.dispatchNo}.")
            return
        }
        val finalVoucher = plan.voucher
        saveFinanceVoucher(finalVoucher)
        if (dc.id.isNotBlank() && canCurrentUserModify("Packing & Dispatch")) {
            viewModelScope.launch {
                repository.updateFields("dispatches", dc.id, mapOf("invoiceNo" to finalVoucher.voucherNo))
            }
        }
    }

    fun deleteFinanceVoucher(voucher: FinanceVoucherRecord, overrideReason: String = "") {
        if (voucher.id.isBlank()) return
        val caps = AccountsGstCapabilities(
            canWrite = canCurrentUserWrite("Account Master"),
            canModify = canCurrentUserModify("Account Master"),
            canDelete = canCurrentUserDelete("Account Master"),
            isAdmin = _session.value.isAdmin
        )
        if (!AccountsGstValidation.canDeleteVoucher(voucher, caps)) {
            showMessage("Cannot delete ${voucher.voucherNo}: ${AccountsGstValidation.voucherLockReason(voucher) ?: "Permission denied"}. Admin override required.")
            return
        }
        if (AccountsGstValidation.isVoucherLocked(voucher) && overrideReason.trim().isEmpty()) {
            showMessage("Admin override reason is required to delete locked voucher ${voucher.voucherNo}.")
            return
        }
        val label = voucher.voucherNo.ifBlank { voucher.partyName }
        scheduleDeferredDelete("finance_vouchers", voucher.id, label) {
            repository.deleteDocument("finance_vouchers", voucher.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("finance_vouchers", voucher.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    val note = if (overrideReason.isNotBlank()) " | Override: ${overrideReason.trim()}" else ""
                    repository.recordAuditLog("Accounts & Billing", "DELETE", voucher.voucherNo, "Deleted ${voucher.voucherType} (${deleteStatus.name})$note")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "finance_vouchers"))
                }
            )
        }
    }

    fun saveValveSerial(serial: ValveSerialRecord) {
        if (!requireModuleAction("Quality & NDT", if (serial.id.isBlank()) 'W' else 'M')) return
        val check = QualityValidation.validateValveSerialRecord(serial)
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "serialNo" to serial.serialNo,
                "prcNo" to serial.prcNo,
                "soNo" to serial.soNo,
                "customerName" to serial.customerName,
                "productName" to serial.productName,
                "valveType" to serial.valveType,
                "sizeRating" to serial.sizeRating,
                "materialGrade" to serial.materialGrade,
                "bodyHeatNo" to serial.bodyHeatNo,
                "bonnetHeatNo" to serial.bonnetHeatNo,
                "trimHeatNo" to serial.trimHeatNo,
                "chemicalSpec" to serial.chemicalSpec,
                "mechanicalSpec" to serial.mechanicalSpec,
                "shellTestBar" to serial.shellTestBar,
                "seatTestBar" to serial.seatTestBar,
                "airTestBar" to serial.airTestBar,
                "holdTimeSec" to serial.holdTimeSec,
                "hydroResult" to serial.hydroResult,
                "ndtStatus" to serial.ndtStatus,
                "finalResult" to serial.finalResult,
                "mtcNo" to serial.mtcNo,
                "mtcDate" to serial.mtcDate,
                "packingNo" to serial.packingNo,
                "dcNo" to serial.dcNo,
                "invoiceNo" to serial.invoiceNo,
                "inspectorName" to serial.inspectorName,
                "remark" to serial.remark
            )
            repository.saveDocument("valve_serials", serial.id.ifBlank { null }, { u, m -> serial.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved valve serial ${serial.serialNo}")
                        repository.recordAuditLog("Quality & MTC", if (serial.id.isBlank()) "CREATE" else "UPDATE", serial.serialNo, "PRC ${serial.prcNo} Hydro:${serial.hydroResult} Final:${serial.finalResult}")
                    },
                    onFailure = { showMessage("Serial save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun generateBatchSerialsForPrc(
        prc: PrcRecord,
        count: Int,
        bodyHeatNo: String,
        bonnetHeatNo: String,
        trimHeatNo: String,
        materialGrade: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'W')) return
        if (count !in 1..200) {
            showMessage("Batch serial count must be between 1 and 200.")
            return
        }
        viewModelScope.launch {
            val inspector = _session.value.member?.displayName?.ifBlank { "QA Engineer" } ?: "QA Engineer"
            val batch = EnterpriseEngines.buildSequentialSerialsForPrc(
                prc = prc,
                existingSerials = allValveSerials.value,
                count = count,
                fy = selectedFinancialYear.value,
                bodyHeatNo = bodyHeatNo,
                bonnetHeatNo = bonnetHeatNo,
                trimHeatNo = trimHeatNo,
                materialGrade = materialGrade,
                inspectorName = inspector
            )
            repository.saveValveSerialsBatch(batch).fold(
                onSuccess = { added ->
                    showMessage("Generated $added sequential valve serials for ${prc.prcNo}")
                    repository.recordAuditLog("Quality & MTC", "CREATE", prc.prcNo, "Auto-generated $added serials (${batch.firstOrNull()?.serialNo}..${batch.lastOrNull()?.serialNo})")
                },
                onFailure = { showMessage("Batch serial generation failed: ${it.localizedMessage}") }
            )
        }
    }

    fun deleteValveSerial(serial: ValveSerialRecord) {
        if (serial.id.isBlank() || !requireModuleAction("Quality & NDT", 'D')) return
        val label = serial.serialNo.ifBlank { serial.prcNo }
        scheduleDeferredDelete("valve_serials", serial.id, label) {
            repository.deleteDocument("valve_serials", serial.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("valve_serials", serial.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Quality & MTC", "DELETE", serial.serialNo, "Deleted serial $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "valve_serials"))
                }
            )
        }
    }

    // --- PHASE 3 ENTERPRISE & MIRACLE ACCOUNTING ACTIONS ---

    fun saveBomDefinition(bom: BomDefinitionRecord) {
        if (!requireModuleAction("Item Master", if (bom.id.isBlank()) 'W' else 'M')) return
        val check = ItemValidation.validateValveBom(bom, bomDefinitions.value)
        if (!check.isValid) {
            showMessage(check.hardErrors.first())
            return
        }
        viewModelScope.launch {
            val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
            val lines = Phase3Engines.parseBomLines(check.normalized.bomLinesJson)
            val normalized = check.normalized.copy(
                revisionDate = check.normalized.revisionDate.ifBlank { today }
            )
            val updates = mapOf(
                "parentItemId" to normalized.parentItemId,
                "parentItemCode" to normalized.parentItemCode,
                "parentItemName" to normalized.parentItemName,
                "drawingNo" to normalized.drawingNo,
                "drawingRev" to normalized.drawingRev,
                "revisionDate" to normalized.revisionDate,
                "bomLinesJson" to normalized.bomLinesJson,
                "workbenchJson" to normalized.workbenchJson,
                "totalEstCost" to normalized.totalEstCost,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("bom_definitions", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved BOM ${normalized.drawingNo} (${normalized.drawingRev})")
                        repository.recordAuditLog("Item Master", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.drawingNo, "BOM ${normalized.parentItemName} (${lines.size} parts)")
                    },
                    onFailure = { showMessage("BOM save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteBomDefinition(bom: BomDefinitionRecord) {
        if (bom.id.isBlank() || !requireModuleAction("Item Master", 'D')) return
        val label = bom.drawingNo.ifBlank { bom.parentItemName }
        scheduleDeferredDelete("bom_definitions", bom.id, label) {
            repository.deleteDocument("bom_definitions", bom.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("bom_definitions", bom.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Item Master", "DELETE", bom.drawingNo, "Deleted BOM $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "bom_definitions"))
                }
            )
        }
    }

    fun issueBomMaterialsForPrc(bom: BomDefinitionRecord, prc: PrcRecord) {
        if (!requireModuleAction("Store", 'W')) return
        val evaluation = ItemValidation.evaluateBomPrcIssue(
            bom = bom,
            prc = prc,
            items = items.value,
            storeTxns = allStoreTxns.value,
            hasStoreWrite = true
        )
        if (!evaluation.canIssue) {
            showMessage(evaluation.hardError ?: "Cannot issue BOM materials.")
            return
        }
        val pendingRows = evaluation.exploded.filter { it.requiredQty > 0.001 }
        if (pendingRows.isEmpty()) {
            showMessage("All BOM components are already issued for ${prc.prcNo}.")
            return
        }
        viewModelScope.launch {
            val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val existingDocNos = allStoreTxns.value.map { it.docNo }.toMutableList()
            val actor = _session.value.member?.displayName?.ifBlank { "Store" } ?: "Store"
            var issuedCount = 0
            var totalIssuedQty = 0.0
            val createdTxns = mutableListOf<StoreTxnRecord>()
            val affectedItems = mutableSetOf<String>()
            val prcMatLines = ProductionCatalog.buildDefaultPrcMaterials(prc, items.value, bomDefinitions.value).toMutableList()
            pendingRows.forEachIndexed { idx, row ->
                val qtyToIssue = row.requiredQty
                val docNo = FinancialYearHelper.nextFyScopedDocNo("BOM-ISS", fy, existingDocNos, 3)
                existingDocNos += docNo
                val txn = StoreTxnRecord(
                    txnType = "RM_ISSUE",
                    docNo = docNo,
                    txnDate = today,
                    partyName = prc.customerName,
                    prcNo = prc.prcNo,
                    itemName = row.line.partName,
                    itemCategory = row.line.componentType,
                    uom = row.line.uom.ifBlank { "NOS" },
                    location = "Main Store",
                    rack = "RM A-1",
                    heatBatchNo = prc.heatNo,
                    qty = qtyToIssue,
                    stockBefore = row.availableStock,
                    price = row.line.unitCost,
                    issuedTo = actor,
                    status = "COMPLETED",
                    remark = "Auto-issued from BOM ${bom.drawingNo} (${bom.drawingRev}) for ${prc.prcNo}"
                )
                val saved = repository.saveDocument("store_transactions", null, { u, m -> txn.toCreateMap(u, m) }, emptyMap())
                if (saved.isSuccess) {
                    val savedId = saved.getOrNull().orEmpty()
                    createdTxns += txn.copy(id = savedId.ifBlank { "bomiss_${System.currentTimeMillis()}_$idx" })
                    if (row.line.partName.isNotBlank()) affectedItems += row.line.partName.trim()
                    val matIdx = prcMatLines.indexOfFirst { it.itemName.trim().equals(row.line.partName.trim(), ignoreCase = true) }
                    if (matIdx >= 0) {
                        val existing = prcMatLines[matIdx]
                        prcMatLines[matIdx] = existing.copy(issuedQty = StoreCatalog.round3(existing.issuedQty + qtyToIssue))
                    } else {
                        prcMatLines += ProductionCatalog.PrcRequiredMaterialLine(
                            itemName = row.line.partName.trim(),
                            itemCode = row.line.partCode,
                            itemType = row.line.componentType.ifBlank { "RAW_MATERIAL" },
                            uom = row.line.uom.ifBlank { "NOS" },
                            qtyPerPc = StoreCatalog.round3(row.line.qtyPerValve),
                            requiredQty = StoreCatalog.round3(qtyToIssue),
                            issuedQty = StoreCatalog.round3(qtyToIssue),
                            heatBatchNo = prc.heatNo,
                            requiredInProcess = prc.currentStage.ifBlank { "Cutting" },
                            remark = "Issued via BOM ${bom.drawingNo}"
                        )
                    }
                    totalIssuedQty += qtyToIssue
                    issuedCount++
                }
            }
            if (prc.id.isNotBlank() && issuedCount > 0) {
                val updatedMatJson = ProductionCatalog.serializePrcRequiredMaterials(prcMatLines)
                val newIssuedTotal = StoreCatalog.round3(prc.issuedQty + totalIssuedQty)
                repository.updateFields(
                    "prcs",
                    prc.id,
                    mapOf(
                        "requiredMaterialsJson" to updatedMatJson,
                        "issuedQty" to newIssuedTotal
                    )
                )
                val updatedPrcs = allPrcs.value.map {
                    if (it.id == prc.id) it.copy(requiredMaterialsJson = updatedMatJson, issuedQty = newIssuedTotal) else it
                }
                syncItemOperationalCounters(
                    prcsOverride = updatedPrcs,
                    storeTxnsOverride = (createdTxns + allStoreTxns.value).distinctBy { it.id },
                    reconcileStockItemNames = affectedItems
                )
            }
            val shortNote = if (evaluation.shortageLineCount > 0) " (${evaluation.shortageLineCount} short)" else ""
            showMessage("Issued $issuedCount BOM components from Store for ${prc.prcNo}$shortNote.")
            repository.recordAuditLog("Store", "CREATE", prc.prcNo, "BOM Explosion RM Issue: $issuedCount lines from ${bom.drawingNo}$shortNote")
        }
    }

    fun saveCapaRecord(capa: CapaRecord) {
        if (!requireModuleAction("Quality & NDT", if (capa.id.isBlank()) 'W' else 'M')) return
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        val fy = selectedFinancialYear.value
        val nextNo = capa.capaNo.ifBlank { "CAPA/$fy/${(allCapaRecords.value.size + 1).toString().padStart(3, '0')}" }
        val normalized = capa.copy(
            capaNo = nextNo,
            complaintDate = capa.complaintDate.ifBlank { today },
            closedDate = if (capa.status == "CLOSED" && capa.closedDate.isBlank()) today else capa.closedDate
        )
        val capaCheck = QualityValidation.validateCapaRecord(normalized, allCapaRecords.value)
        if (!capaCheck.valid) {
            showMessage(capaCheck.errors.first())
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "capaNo" to normalized.capaNo,
                "recordType" to normalized.recordType,
                "complaintDate" to normalized.complaintDate,
                "customerName" to normalized.customerName,
                "valveSerialNo" to normalized.valveSerialNo,
                "prcNo" to normalized.prcNo,
                "heatNo" to normalized.heatNo,
                "productName" to normalized.productName,
                "returnQty" to normalized.returnQty,
                "defectCategory" to normalized.defectCategory,
                "severity" to normalized.severity,
                "containmentAction" to normalized.containmentAction,
                "rootCause5Why" to normalized.rootCause5Why,
                "correctiveAction" to normalized.correctiveAction,
                "preventiveAction" to normalized.preventiveAction,
                "ownerName" to normalized.ownerName,
                "targetDate" to normalized.targetDate,
                "closedDate" to normalized.closedDate,
                "status" to normalized.status,
                "photoProofDataUrl" to normalized.photoProofDataUrl,
                "remark" to normalized.remark
            )
            repository.saveDocument("capa_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved CAPA 8D ${normalized.capaNo} (${normalized.status})")
                        repository.recordAuditLog("Quality & NDT", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.capaNo, "${normalized.customerName} | ${normalized.severity} | ${normalized.status}")
                    },
                    onFailure = { showMessage("CAPA save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteCapaRecord(capa: CapaRecord) {
        if (capa.id.isBlank() || !requireModuleAction("Quality & NDT", 'D')) return
        val label = capa.capaNo.ifBlank { capa.customerName }
        scheduleDeferredDelete("capa_records", capa.id, label) {
            repository.deleteDocument("capa_records", capa.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("capa_records", capa.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Quality & NDT", "DELETE", capa.capaNo, "Deleted CAPA $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "capa_records"))
                }
            )
        }
    }

    fun saveVendorRate(rate: VendorRateRecord) {
        val reqAct = if (rate.id.isBlank()) 'W' else 'M'
        val hasPurchase = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Purchase", reqAct)
        val hasProduction = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", reqAct)
        if (!hasPurchase && !hasProduction && !requireModuleAction("Account Master", reqAct)) return
        viewModelScope.launch {
            val updates = mapOf(
                "vendorName" to rate.vendorName,
                "processName" to rate.processName,
                "itemName" to rate.itemName,
                "uom" to rate.uom,
                "contractRate" to rate.contractRate,
                "scrapAllowancePct" to rate.scrapAllowancePct,
                "validFrom" to rate.validFrom,
                "validTo" to rate.validTo,
                "status" to rate.status,
                "remark" to rate.remark
            )
            repository.saveDocument("vendor_rates", rate.id.ifBlank { null }, { u, m -> rate.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved vendor rate contract: ${rate.vendorName} (${rate.processName})")
                        repository.recordAuditLog("Purchase", if (rate.id.isBlank()) "CREATE" else "UPDATE", rate.vendorName, "${rate.processName} @ INR ${rate.contractRate}/${rate.uom}")
                    },
                    onFailure = { showMessage("Vendor rate save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteVendorRate(rate: VendorRateRecord) {
        if (rate.id.isBlank()) return
        val hasPurchase = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Purchase", 'D')
        val hasProduction = GvplUserCatalog.canPerformModuleAction(_session.value.member, _session.value.isAdmin, "Production", 'D')
        if (!hasPurchase && !hasProduction && !requireModuleAction("Account Master", 'D')) return
        val label = rate.vendorName.ifBlank { rate.processName }
        scheduleDeferredDelete("vendor_rates", rate.id, label) {
            repository.deleteDocument("vendor_rates", rate.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("vendor_rates", rate.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Purchase", "DELETE", rate.vendorName, "Deleted rate contract $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "vendor_rates"))
                }
            )
        }
    }

    fun generateJobWorkBillFromChallan(challan: OutsourceChallanRecord) {
        if (!requireModuleAction("Production", 'W')) return
        val eligibility = ProductionValidation.validateJobWorkBillEligibility(
            challan = challan,
            existingVouchers = allFinanceVouchers.value,
            vendorRates = vendorRates.value
        )
        if (!eligibility.valid) {
            showMessage(eligibility.error ?: "Cannot generate Job-Work Bill for ${challan.challanNo}.")
            return
        }
        val qty = eligibility.billQty
        val matchedRate = eligibility.matchedRate
        val unitRate = eligibility.unitRate
        val vendorParty = parties.value.firstOrNull { it.companyName.equals(challan.vendorName, true) }
        val gstin = vendorParty?.gstin.orEmpty()
        val companyStateCode = companyInfo.value.gstin.take(2).ifBlank { "24" }
        val isInter = gstin.length >= 2 && gstin.take(2) != companyStateCode
        val line = EnterpriseEngines.VoucherLineItem(
            itemName = "Job-Work: ${challan.processName} — ${challan.productName}",
            hsnCode = "998898",
            uom = matchedRate?.uom?.ifBlank { "NOS" } ?: "NOS",
            qty = qty,
            rate = unitRate,
            gstPercent = 12.0,
            batchOrHeatNo = challan.prcNo
        )
        val sub = line.taxableValue
        val tax = line.taxAmount
        val net = sub + tax
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        val due = EnterpriseEngines.addDaysToDate(today, (vendorParty?.creditDays ?: 30).coerceAtLeast(7))
        val billNo = EnterpriseEngines.nextVoucherNo(allFinanceVouchers.value, "PURCHASE_BILL", selectedFinancialYear.value)
        saveFinanceVoucher(
            FinanceVoucherRecord(
                voucherType = "PURCHASE_BILL",
                voucherNo = billNo,
                voucherDate = today,
                dueDate = due,
                partyName = challan.vendorName,
                partyGstin = gstin,
                partyType = "VENDOR",
                gstType = if (isInter) "IGST" else "CGST_SGST",
                refDocNo = challan.challanNo,
                soOrPoNo = challan.prcNo,
                itemsJson = EnterpriseEngines.serializeVoucherLines(listOf(line)),
                subTotal = sub,
                cgstAmount = if (isInter) 0.0 else tax / 2.0,
                sgstAmount = if (isInter) 0.0 else tax / 2.0,
                igstAmount = if (isInter) tax else 0.0,
                netAmount = net,
                paidAmount = 0.0,
                balanceAmount = net,
                status = "UNPAID",
                remark = "Job-Work Bill auto-generated from Challan ${challan.challanNo} (${if (matchedRate != null) "Contract Rate" else "Challan Rate"} INR $unitRate)"
            )
        )
    }

    fun saveFactoryExpense(expense: FactoryExpenseRecord) {
        val isEdit = expense.id.isNotBlank()
        if (!requireModuleAction("Account Master", if (isEdit) 'M' else 'W')) return
        viewModelScope.launch {
            val todayIso = GvplSalesCatalog.todayIso()
            val fy = selectedFinancialYear.value.ifBlank { AccountsGstValidation.currentFinancialYear() }
            val expNo = expense.expenseNo.trim().ifBlank {
                AccountsGstValidation.nextFactoryExpenseNo(fy, allFactoryExpenses.value)
            }
            val gstAmt = if (expense.gstPercent > 0.0) AccountsGstValidation.round2(expense.taxableAmount * expense.gstPercent / 100.0) else AccountsGstValidation.round2(expense.gstAmount)
            val tot = AccountsGstValidation.round2(expense.taxableAmount + gstAmt)
            val normalized = expense.copy(
                expenseNo = expNo,
                expenseDate = AccountsGstValidation.normalizeIsoDate(expense.expenseDate.ifBlank { todayIso }),
                gstin = expense.gstin.trim().uppercase(),
                gstAmount = gstAmt,
                totalAmount = tot,
                ledgerName = expense.ledgerName.ifBlank { "${expense.category} Expense A/c" }
            )
            val validation = AccountsGstValidation.validateFactoryExpense(normalized, allFactoryExpenses.value)
            if (!validation.isValid) {
                showMessage(validation.hardErrors.first())
                return@launch
            }
            val updates = mapOf(
                "expenseNo" to normalized.expenseNo,
                "expenseDate" to normalized.expenseDate,
                "category" to normalized.category,
                "ledgerName" to normalized.ledgerName,
                "vendorName" to normalized.vendorName,
                "gstin" to normalized.gstin,
                "taxableAmount" to normalized.taxableAmount,
                "gstPercent" to normalized.gstPercent,
                "gstAmount" to normalized.gstAmount,
                "totalAmount" to normalized.totalAmount,
                "paymentMode" to normalized.paymentMode,
                "refNo" to normalized.refNo,
                "itcEligible" to normalized.itcEligible,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("factory_expenses", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved Factory Expense ${normalized.expenseNo}")
                        repository.recordAuditLog("Accounts & Billing", if (!isEdit) "CREATE" else "UPDATE", normalized.expenseNo, "${normalized.category} INR ${String.format(Locale.US, "%.2f", normalized.totalAmount)}")
                    },
                    onFailure = { showMessage("Expense save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteFactoryExpense(expense: FactoryExpenseRecord) {
        if (!requireModuleAction("Account Master", 'D')) return
        if (expense.id.isBlank()) return
        val label = expense.expenseNo.ifBlank { expense.category }
        scheduleDeferredDelete("factory_expenses", expense.id, label) {
            repository.deleteDocument("factory_expenses", expense.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("factory_expenses", expense.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Accounts & Billing", "DELETE", expense.expenseNo, "Deleted factory expense (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "factory_expenses"))
                }
            )
        }
    }

    fun consumeSpareForBreakdown(downtime: MachineDowntimeRecord, item: ItemRecord, qty: Double) {
        val check = com.example.data.MaintenanceValidation.validateQuickIssueSpare(
            record = downtime,
            item = item,
            qty = qty,
            canModifyMaintenance = canCurrentUserModify("Maintenance"),
            canWriteStore = canCurrentUserWrite("Store")
        )
        if (!check.valid) {
            showMessage(check.errors.first())
            return
        }
        val catalog = com.example.data.GvplMaintenanceCatalog
        viewModelScope.launch {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val fyShort = fy.takeLast(5).ifBlank { "26-27" }
            val todayIso = catalog.todayIso()
            val actor = downtime.assignedTo.ifBlank { _session.value.member?.displayName?.ifBlank { "Maintenance" } ?: "Maintenance" }
            val workingStore = allStoreTxns.value.toMutableList()
            val docNo = FinancialYearHelper.nextFyScopedDocNo(
                prefix = "MI",
                fy = fyShort,
                existingDocNos = workingStore.filter { it.txnType == "TOOL_ISSUE" }.map { it.docNo },
                padDigits = 3
            )
            val refDocNo = downtime.logNo.ifBlank { "MNT" }
            val txn = StoreTxnRecord(
                txnType = "TOOL_ISSUE",
                docNo = docNo,
                txnDate = todayIso,
                partyName = downtime.machineName,
                prcNo = refDocNo,
                itemName = item.itemName,
                itemCategory = item.category.ifBlank { "Maintenance Spare" },
                uom = item.uom.ifBlank { "NOS" },
                location = "Main Store",
                rack = "SPARES",
                qty = qty,
                stockBefore = item.stockQty,
                price = item.price,
                issuedTo = actor,
                status = "ISSUED",
                remark = "Consumed on ${downtime.machineName} ($refDocNo)"
            )
            val saveStoreRes = repository.saveDocument("store_transactions", null, { u, m -> txn.toCreateMap(u, m) }, emptyMap())
            if (saveStoreRes.isFailure) {
                showMessage("Failed to record Store Issue: ${saveStoreRes.exceptionOrNull()?.localizedMessage ?: "error"}")
                return@launch
            }
            val sid = saveStoreRes.getOrNull().orEmpty()
            workingStore.add(txn.copy(id = sid))
            val existingSpares = catalog.parseSpares(downtime.sparesJson)
            val updatedSpares = existingSpares + com.example.data.MaintenanceSpareItem(
                itemName = item.itemName,
                itemCode = item.itemCode,
                qty = qty,
                uom = item.uom.ifBlank { "NOS" },
                source = "STORE_ISSUE",
                unitCost = item.price,
                synced = true,
                syncedDocNo = docNo
            )
            val newTotalCost = catalog.computeSparesTotalCost(updatedSpares, items.value)
            repository.updateFields(
                "machine_downtime",
                downtime.id,
                mapOf(
                    "sparesJson" to catalog.serializeSpares(updatedSpares),
                    "spareCostTotal" to newTotalCost
                )
            )
            syncItemOperationalCounters(
                storeTxnsOverride = workingStore,
                reconcileStockItemNames = setOf(item.itemName.trim().lowercase())
            )
            repository.recordAuditLog(
                module = "Maintenance",
                action = "SPARE_ISSUE",
                docRef = docNo,
                summary = "Issued $qty ${item.uom.ifBlank { "NOS" }} of ${item.itemName} for ${downtime.machineName} ($refDocNo)"
            )
            showMessage("Issued $qty ${item.uom.ifBlank { "NOS" }} of ${item.itemName} to ${downtime.machineName} ($docNo) & deducted Store stock.")
        }
    }

    fun importMiracleParties(list: List<PartyRecord>) {
        if (!requireModuleAction("Account Master", 'W')) return
        if (list.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            var skipped = 0
            val existingNames = parties.value.map { it.companyName.trim().lowercase() }.toMutableSet()
            list.forEach { p ->
                val nameKey = p.companyName.trim().lowercase()
                if (nameKey.isEmpty() || nameKey in existingNames) {
                    skipped++
                } else {
                    repository.saveDocument("parties", null, { u, m -> p.toCreateMap(u, m) }, emptyMap())
                        .onSuccess {
                            ok++
                            existingNames.add(nameKey)
                        }
                        .onFailure { skipped++ }
                }
            }
            showMessage("Imported $ok parties from Miracle CSV${if (skipped > 0) " ($skipped skipped/duplicate)" else ""}.")
            repository.recordAuditLog("Miracle Sync", "CREATE", "Party Import", "Imported $ok parties ($skipped skipped)")
        }
    }

    fun importMiracleItems(list: List<ItemRecord>) {
        if (!requireModuleAction("Item Master", 'W')) return
        if (list.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            var skipped = 0
            val existingNames = items.value.map { it.itemName.trim().lowercase() }.toMutableSet()
            list.forEach { i ->
                val key = i.itemName.trim().lowercase()
                if (key.isEmpty() || key in existingNames) {
                    skipped++
                } else {
                    repository.saveDocument("items", null, { u, m -> i.toCreateMap(u, m) }, emptyMap())
                        .onSuccess {
                            ok++
                            existingNames.add(key)
                        }
                        .onFailure { skipped++ }
                }
            }
            showMessage("Imported $ok items from Miracle CSV${if (skipped > 0) " ($skipped skipped/duplicate)" else ""}.")
            repository.recordAuditLog("Miracle Sync", "CREATE", "Item Import", "Imported $ok items ($skipped skipped)")
        }
    }

    fun importMiracleVouchers(list: List<FinanceVoucherRecord>) {
        if (!requireModuleAction("Account Master", 'W')) return
        if (list.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            var skipped = 0
            val working = allFinanceVouchers.value.toMutableList()
            list.forEach { v ->
                val check = AccountsGstValidation.validateMiracleImportVoucherRow(v, working)
                if (!check.isValid) {
                    skipped++
                } else {
                    repository.saveDocument("finance_vouchers", null, { u, m -> v.toCreateMap(u, m) }, emptyMap())
                        .onSuccess {
                            ok++
                            working.add(v)
                        }
                        .onFailure { skipped++ }
                }
            }
            showMessage("Imported $ok vouchers from Miracle CSV${if (skipped > 0) " ($skipped invalid/duplicate skipped)" else ""}.")
            repository.recordAuditLog("Miracle Sync", "CREATE", "Voucher Import", "Imported $ok vouchers ($skipped skipped)")
        }
    }

    // =========================================================================
    // PHASE 4 ACTIONS: E-INVOICE, PAYROLL, GATE/RGP/AUDIT/SCRAP, TOOLING, QA, CRM, BANKING, BACKUP & FY
    // =========================================================================

    fun updateVoucherEInvoice(
        voucher: FinanceVoucherRecord,
        irnNo: String,
        ackNo: String,
        ackDate: String,
        signedQrText: String,
        overrideReason: String = ""
    ) {
        if (!requireModuleAction("Account Master", 'M')) return
        if (voucher.id.isBlank()) return
        val check = AccountsGstValidation.validateEInvoiceIrn(
            voucher = voucher,
            irnNo = irnNo,
            ackNo = ackNo,
            ackDate = ackDate,
            isAdmin = _session.value.isAdmin,
            overrideReason = overrideReason
        )
        if (!check.isValid) {
            showMessage(check.hardErrors.first())
            return
        }
        viewModelScope.launch {
            val normAckDate = AccountsGstValidation.normalizeIsoDate(ackDate.trim())
            repository.updateFields(
                "finance_vouchers",
                voucher.id,
                mapOf(
                    "irnNo" to irnNo.trim().take(128),
                    "ackNo" to ackNo.trim().take(80),
                    "ackDate" to normAckDate.take(40),
                    "signedQrText" to signedQrText.trim().take(2000)
                )
            ).fold(
                onSuccess = {
                    showMessage("Updated NIC e-Invoice IRN on ${voucher.voucherNo}")
                    val ov = if (overrideReason.isNotBlank()) " | Override: ${overrideReason.trim()}" else ""
                    repository.recordAuditLog("Accounts & Billing", "UPDATE", voucher.voucherNo, "Saved IRN ${irnNo.take(18)}$ov")
                },
                onFailure = { showMessage("e-Invoice update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun savePayrollRecord(rec: PayrollRecord) {
        val isCreate = rec.id.isBlank()
        val allowed = if (isCreate) canCurrentUserWriteHrPayroll() else canCurrentUserModifyHrPayroll()
        if (!allowed) {
            showMessage("Read-Only / Access Denied: You do not have permission to ${if (isCreate) "create" else "modify"} HR Payroll records.")
            return
        }
        val prevRec = if (rec.id.isNotBlank()) payrollRecords.value.firstOrNull { it.id == rec.id } else null
        val prevStatus = prevRec?.status
        if (rec.recordType == "LEAVE_ENTRY" &&
            (rec.status == "APPROVED" || rec.status == "REJECTED") &&
            rec.status != prevStatus &&
            !_session.value.isAdmin
        ) {
            showMessage("Access Denied: Only Admin can approve or reject leave requests.")
            return
        }
        viewModelScope.launch {
            val today = Phase4Engines.todayStr()
            val resolvedMonth = rec.monthKey.ifBlank { Phase4Engines.currentMonthKey() }
            val pref = when (rec.recordType) {
                "ADVANCE_UPAD" -> "UPD"
                "LEAVE_ENTRY" -> "LV"
                "HOLIDAY" -> "HOL"
                else -> "SAL"
            }
            val normalized = rec.copy(
                docNo = rec.docNo.ifBlank {
                    OperationsLogEngine.nextPayrollDocNo(pref, resolvedMonth, payrollRecords.value)
                },
                monthKey = resolvedMonth,
                recordDate = rec.recordDate.ifBlank { today }
            )
            val updates = mapOf(
                "recordType" to normalized.recordType,
                "docNo" to normalized.docNo,
                "monthKey" to normalized.monthKey,
                "recordDate" to normalized.recordDate,
                "empCode" to normalized.empCode,
                "employeeName" to normalized.employeeName,
                "department" to normalized.department,
                "presentDays" to normalized.presentDays,
                "absentDays" to normalized.absentDays,
                "leaveDays" to normalized.leaveDays,
                "otHours" to normalized.otHours,
                "basicSalary" to normalized.basicSalary,
                "otAmount" to normalized.otAmount,
                "allowances" to normalized.allowances,
                "grossSalary" to normalized.grossSalary,
                "advanceAmount" to normalized.advanceAmount,
                "advanceDeducted" to normalized.advanceDeducted,
                "pfAmount" to normalized.pfAmount,
                "esicAmount" to normalized.esicAmount,
                "ptAmount" to normalized.ptAmount,
                "otherDeductions" to normalized.otherDeductions,
                "netPayable" to normalized.netPayable,
                "paymentMode" to normalized.paymentMode,
                "paymentRef" to normalized.paymentRef,
                "leaveType" to normalized.leaveType,
                "fromDate" to normalized.fromDate,
                "toDate" to normalized.toDate,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("payroll_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved ${normalized.recordType.replace('_', ' ')}: ${normalized.docNo}")
                        repository.recordAuditLog("HR & Payroll", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.docNo, "${normalized.employeeName} — Net INR ${Phase4Engines.fmtInr(normalized.netPayable)}")
                        // Auto-post balanced PAYMENT voucher when salary slip transitions to PAID
                        if (normalized.recordType == "PAYROLL_SLIP" &&
                            normalized.status == "PAID" &&
                            prevStatus != "PAID" &&
                            normalized.netPayable > 0.0 &&
                            allFinanceVouchers.value.none { it.voucherType == "PAYMENT" && it.refDocNo.equals(normalized.docNo, true) }
                        ) {
                            val payNo = EnterpriseEngines.nextVoucherNo(allFinanceVouchers.value, "PAYMENT", selectedFinancialYear.value)
                            saveFinanceVoucher(
                                FinanceVoucherRecord(
                                    voucherType = "PAYMENT",
                                    voucherNo = payNo,
                                    voucherDate = today,
                                    partyName = "Salary Payable - ${normalized.employeeName}",
                                    partyType = "EMPLOYEE",
                                    gstType = "EXEMPT",
                                    refDocNo = normalized.docNo,
                                    subTotal = normalized.netPayable,
                                    netAmount = normalized.netPayable,
                                    paidAmount = normalized.netPayable,
                                    balanceAmount = 0.0,
                                    paymentMode = normalized.paymentMode.ifBlank { "BANK" },
                                    paymentRef = normalized.paymentRef,
                                    status = "PAID",
                                    remark = "Auto-posted on Salary Mark Paid (${normalized.monthKey})"
                                )
                            )
                        }
                    },
                    onFailure = { showMessage("Payroll save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deletePayrollRecord(rec: PayrollRecord) {
        if (!canCurrentUserDeleteHrPayroll()) {
            showMessage("Access Denied: Only Admin can delete HR Payroll, Upad, Leave, or Holiday records.")
            return
        }
        if (rec.id.isBlank()) return
        val label = rec.docNo.ifBlank { rec.employeeName }
        scheduleDeferredDelete("payroll_records", rec.id, label) {
            repository.deleteDocument("payroll_records", rec.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("payroll_records", rec.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("HR & Payroll", "DELETE", rec.docNo, "Deleted ${rec.recordType} $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "payroll_records"))
                }
            )
        }
    }

    fun autoGenerateMonthlyPayroll(monthKey: String) {
        if (!canCurrentUserWriteHrPayroll()) {
            showMessage("Read-Only / Access Denied: You do not have permission to generate monthly payroll.")
            return
        }
        viewModelScope.launch {
            val generated = Phase4Engines.calculateMonthlyPayrollBatch(
                monthKey = monthKey,
                employees = employees.value,
                attendance = allShiftAttendance.value,
                existingPayroll = payrollRecords.value
            )
            val existingEmpMonth = payrollRecords.value
                .filter { it.recordType == "PAYROLL_SLIP" && it.monthKey == monthKey }
                .map { it.employeeName.trim().lowercase() }
                .toSet()
            var created = 0
            generated.forEach { slip ->
                if (slip.employeeName.trim().lowercase() !in existingEmpMonth) {
                    repository.saveDocument("payroll_records", null, { u, m -> slip.toCreateMap(u, m) }, emptyMap())
                        .onSuccess { created++ }
                }
            }
            showMessage(
                if (created > 0) "Generated $created monthly salary slip(s) for $monthKey."
                else "All active employees already have salary slips for $monthKey."
            )
            if (created > 0) {
                repository.recordAuditLog("HR & Payroll", "CREATE", "PAYROLL-$monthKey", "Auto-generated $created payslips for $monthKey")
            }
        }
    }

    fun saveGateAuditRecord(rec: GateAndAuditRecord) {
        val sess = _session.value
        val reqAct = if (rec.id.isBlank()) 'W' else 'M'
        val allowed = GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Store", reqAct) ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Packing & Dispatch", reqAct) ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Purchase", reqAct) ||
            (rec.recordType.equals("SCRAP_REGISTER", ignoreCase = true) && (
                GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Production", reqAct) ||
                    GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Quality & NDT", 'W') ||
                    GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Quality & NDT", 'M')
                ))
        if (!allowed) {
            requireModuleAction("Store", reqAct)
            return
        }
        viewModelScope.launch {
            val today = Phase4Engines.todayStr()
            val timeNow = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val isStockAudit = rec.recordType == "STOCK_AUDIT"
            val liveSystemQty = if (isStockAudit) {
                items.value.firstOrNull { it.itemName.trim().equals(rec.itemName.trim(), ignoreCase = true) }?.stockQty ?: rec.systemQty
            } else {
                rec.systemQty
            }
            val enforcedApproval = if (isStockAudit) {
                "PENDING"
            } else {
                rec.approvalStatus.ifBlank { "NA" }
            }
            val pref = when (rec.recordType) {
                "GATE_INWARD" -> "GIN"
                "GATE_OUTWARD" -> "GOUT"
                "VISITOR" -> "VIS"
                "RGP" -> "RGP"
                "NRGP" -> "NRGP"
                "STOCK_AUDIT" -> "AUD"
                "SCRAP_REGISTER" -> "SCR"
                else -> "GATE"
            }
            val netWtCalc = StoreValidation.roundQty((rec.grossWeightKg - rec.tareWeightKg).coerceAtLeast(0.0))
            val normalized = rec.copy(
                docNo = rec.docNo.ifBlank { "$pref/${selectedFinancialYear.value}/${(gateAndAuditRecords.value.size + 1).toString().padStart(3, '0')}" },
                entryDate = rec.entryDate.ifBlank { today },
                entryTime = rec.entryTime.ifBlank { timeNow },
                netWeightKg = if (rec.grossWeightKg > 0.0) netWtCalc else rec.netWeightKg,
                systemQty = liveSystemQty,
                varianceQty = if (isStockAudit) StoreValidation.roundQty(rec.physicalQty - liveSystemQty) else rec.varianceQty,
                totalValue = if (rec.recordType == "SCRAP_REGISTER" && rec.ratePerUnit > 0.0) {
                    StoreValidation.roundQty((if (netWtCalc > 0.0) netWtCalc else rec.qty) * rec.ratePerUnit)
                } else if (rec.totalValue == 0.0 && rec.ratePerUnit > 0.0) {
                    StoreValidation.roundQty((if (rec.netWeightKg > 0.0) rec.netWeightKg else rec.qty) * rec.ratePerUnit)
                } else {
                    rec.totalValue
                },
                approvalStatus = enforcedApproval
            )
            val err = StoreValidation.validateGateAuditScrapInput(normalized, gateAndAuditRecords.value)
            if (err != null) {
                showMessage(err)
                return@launch
            }
            val updates = mapOf(
                "recordType" to normalized.recordType,
                "docNo" to normalized.docNo,
                "entryDate" to normalized.entryDate,
                "entryTime" to normalized.entryTime,
                "partyName" to normalized.partyName,
                "vehicleNo" to normalized.vehicleNo,
                "driverName" to normalized.driverName,
                "driverPhone" to normalized.driverPhone,
                "lrNo" to normalized.lrNo,
                "refDocNo" to normalized.refDocNo,
                "itemName" to normalized.itemName,
                "alloyGrade" to normalized.alloyGrade,
                "qty" to normalized.qty,
                "uom" to normalized.uom,
                "grossWeightKg" to normalized.grossWeightKg,
                "tareWeightKg" to normalized.tareWeightKg,
                "netWeightKg" to normalized.netWeightKg,
                "ratePerUnit" to normalized.ratePerUnit,
                "totalValue" to normalized.totalValue,
                "expectedReturnDate" to normalized.expectedReturnDate,
                "actualReturnDate" to normalized.actualReturnDate,
                "systemQty" to normalized.systemQty,
                "physicalQty" to normalized.physicalQty,
                "varianceQty" to normalized.varianceQty,
                "approvalStatus" to normalized.approvalStatus,
                "approvedBy" to normalized.approvedBy,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("gate_and_audit_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val msg = if (isStockAudit && enforcedApproval == "PENDING") {
                            "Stock Audit ${normalized.docNo} submitted for Admin approval."
                        } else {
                            "Saved ${normalized.recordType.replace('_', ' ')}: ${normalized.docNo}"
                        }
                        showMessage(msg)
                        repository.recordAuditLog("Security & Store", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.docNo, "${normalized.itemName.ifBlank { normalized.partyName }}")
                    },
                    onFailure = { showMessage("Save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun approveStockAudit(audit: GateAndAuditRecord, approve: Boolean) {
        if (!_session.value.isAdmin) {
            showMessage("Admin approval is required to approve or reject Physical Stock Audit adjustments.")
            return
        }
        if (audit.id.isBlank()) return
        val curApproval = audit.approvalStatus.trim().uppercase()
        if (curApproval == "APPROVED" || curApproval == "REJECTED") {
            showMessage("Stock Audit ${audit.docNo} is already $curApproval and cannot be processed again.")
            return
        }
        viewModelScope.launch {
            val adminName = _session.value.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"
            val newApproval = if (approve) "APPROVED" else "REJECTED"
            val newStatus = if (approve) "CLOSED" else "OPEN"
            repository.updateFields(
                "gate_and_audit_records",
                audit.id,
                mapOf(
                    "approvalStatus" to newApproval,
                    "approvedBy" to adminName,
                    "status" to newStatus
                )
            ).fold(
                onSuccess = {
                    if (approve) {
                        val varianceDelta = StoreValidation.roundQty(audit.physicalQty - audit.systemQty)
                        val adjTxn = StoreTxnRecord(
                            txnType = "STOCK_ADJUSTMENT",
                            docNo = "ADJ/${audit.docNo.takeLast(8)}",
                            txnDate = Phase4Engines.todayStr(),
                            partyName = "Physical Stock Audit",
                            challanInvNo = audit.docNo,
                            challanInvDate = audit.entryDate,
                            itemName = audit.itemName,
                            uom = audit.uom.ifBlank { "NOS" },
                            location = "Main Store",
                            qty = varianceDelta,
                            acceptedQty = audit.physicalQty.coerceAtLeast(0.0),
                            stockBefore = audit.systemQty,
                            issuedTo = adminName,
                            status = "COMPLETED",
                            remark = "Admin ($adminName) approved audit ${audit.docNo}: System ${audit.systemQty} -> Physical ${audit.physicalQty}"
                        )
                        val adjRes = repository.saveDocument("store_transactions", null, { u, m -> adjTxn.toCreateMap(u, m) }, emptyMap())
                        val nextTxns = adjRes.getOrNull()?.let { savedAdjId ->
                            upsertOptimistic(allStoreTxns.value, savedAdjId, adjTxn.copy(id = savedAdjId)) { it.id }
                        } ?: allStoreTxns.value
                        val affected = setOfNotNull(audit.itemName.trim().lowercase().takeIf { it.isNotBlank() })
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxns,
                            reconcileStockItemNames = affected
                        )
                        showMessage("Approved ${audit.docNo} & updated ${audit.itemName} stock to ${audit.physicalQty} ${audit.uom}.")
                        repository.recordAuditLog("Store Audit", "APPROVE", audit.docNo, "Adjusted ${audit.itemName}: ${audit.systemQty} -> ${audit.physicalQty}")
                    } else {
                        showMessage("Rejected Stock Audit ${audit.docNo}. Inventory unchanged.")
                        repository.recordAuditLog("Store Audit", "REJECT", audit.docNo, "Rejected stock variance for ${audit.itemName}")
                    }
                },
                onFailure = { showMessage("Approval failed: ${it.localizedMessage}") }
            )
        }
    }

    fun deleteGateAuditRecord(rec: GateAndAuditRecord) {
        if (rec.id.isBlank()) return
        val sess = _session.value
        val allowed = sess.isAdmin || (
            rec.recordType.equals("SCRAP_REGISTER", ignoreCase = true) && (
                GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Store", 'D') ||
                    GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Quality & NDT", 'D') ||
                    GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Production", 'D')
                )
            )
        if (!allowed) {
            showMessage("Access Denied: Admin or authorized Scrap delete permission required.")
            return
        }
        val label = rec.docNo.ifBlank { rec.partyName }
        scheduleDeferredDelete("gate_and_audit_records", rec.id, label) {
            repository.deleteDocument("gate_and_audit_records", rec.id).fold(
                onSuccess = {
                    var nextQc = allQcRecords.value
                    if (rec.recordType == "SCRAP_REGISTER") {
                        val rejNo = rec.refDocNo.takeIf { it.startsWith("REJ/", true) }
                            ?: Regex("REJ/[\\w/-]+", RegexOption.IGNORE_CASE).find(rec.remark)?.value
                        if (!rejNo.isNullOrBlank()) {
                            val linked = nextQc.filter {
                                GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" &&
                                    it.consequenceApplied &&
                                    it.reportNo.equals(rejNo, true)
                            }
                            linked.forEach { rev ->
                                repository.updateFields("qc_records", rev.id, mapOf("subStatus" to "PARTIAL_PENDING", "consequenceApplied" to false))
                            }
                            val linkedIds = linked.map { it.id }.toSet()
                            nextQc = nextQc.map { if (it.id in linkedIds) it.copy(subStatus = "PARTIAL_PENDING", consequenceApplied = false) else it }
                        }
                    }
                    syncItemOperationalCounters(qcRecordsOverride = nextQc)
                    val deleteStatus = repository.verifyDeleteOnServer("gate_and_audit_records", rec.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Store", "DELETE", rec.docNo, "Deleted ${rec.recordType} $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "gate_and_audit_records"))
                }
            )
        }
    }

    fun saveToolingAsset(asset: ToolingAssetRecord) {
        val sess = _session.value
        val reqAct = if (asset.id.isBlank()) 'W' else 'M'
        val allowed = GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Production", reqAct) ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Maintenance", reqAct) ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Store", reqAct)
        if (!allowed) {
            requireModuleAction("Production", reqAct)
            return
        }
        ProductionValidation.validateToolingAsset(
            assetType = asset.assetType,
            assetCode = asset.assetCode,
            assetName = asset.assetName,
            currentShots = asset.currentShots,
            maxLifeShots = asset.maxLifeShots,
            qty = asset.qty,
            unitCost = asset.unitCost,
            existingAssets = toolingAssets.value,
            editingId = asset.id
        )?.let { err ->
            showMessage(err)
            return
        }
        viewModelScope.launch {
            val safeCurrentShots = kotlin.math.max(0, kotlin.math.round(asset.currentShots).toInt()).toDouble()
            val safeMaxLifeShots = kotlin.math.max(0, kotlin.math.round(asset.maxLifeShots).toInt()).toDouble()
            val pct = if (safeMaxLifeShots > 0.0) safeCurrentShots / safeMaxLifeShots else 0.0
            val autoStatus = when {
                asset.status == "SCRAPPED" -> "SCRAPPED"
                asset.assetType != "TOOL_CONSUMPTION" && pct >= 1.0 -> "RE_SINK_REQUIRED"
                asset.assetType != "TOOL_CONSUMPTION" && pct >= 0.85 -> "MAINTENANCE_DUE"
                else -> asset.status.ifBlank { "ACTIVE" }
            }
            val normalized = asset.copy(
                assetCode = asset.assetCode.ifBlank { "TL-${(toolingAssets.value.size + 1).toString().padStart(3, '0')}" },
                currentShots = safeCurrentShots,
                maxLifeShots = safeMaxLifeShots,
                status = autoStatus
            )
            val updates = mapOf(
                "assetType" to normalized.assetType,
                "assetCode" to normalized.assetCode,
                "assetName" to normalized.assetName,
                "valveSizeRating" to normalized.valveSizeRating,
                "alloyGrade" to normalized.alloyGrade,
                "locationType" to normalized.locationType,
                "custodianVendor" to normalized.custodianVendor,
                "currentShots" to safeCurrentShots.toInt(),
                "maxLifeShots" to safeMaxLifeShots.toInt(),
                "qty" to normalized.qty,
                "uom" to normalized.uom,
                "unitCost" to normalized.unitCost,
                "machineName" to normalized.machineName,
                "operatorName" to normalized.operatorName,
                "prcNo" to normalized.prcNo,
                "lastMaintDate" to normalized.lastMaintDate,
                "nextMaintDate" to normalized.nextMaintDate,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("tooling_assets", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved Tooling Asset: ${normalized.assetCode}")
                        repository.recordAuditLog("Tooling", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.assetCode, normalized.assetName)
                    },
                    onFailure = { showMessage("Tooling save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun incrementToolingShots(asset: ToolingAssetRecord, addShots: Double = 100.0) {
        val sess = _session.value
        val allowed = GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Production", 'W') ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Maintenance", 'W') ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Store", 'W')
        if (!allowed) {
            requireModuleAction("Production", 'W')
            return
        }
        if (asset.id.isBlank() || addShots <= 0.0) return
        val nextShots = asset.currentShots + addShots
        saveToolingAsset(asset.copy(currentShots = nextShots))
    }

    fun deleteToolingAsset(asset: ToolingAssetRecord) {
        val sess = _session.value
        val allowed = GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Production", 'D') ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Maintenance", 'D') ||
            GvplUserCatalog.canPerformModuleAction(sess.member, sess.isAdmin, "Store", 'D')
        if (!allowed) {
            requireModuleAction("Production", 'D')
            return
        }
        if (asset.id.isBlank()) return
        val label = asset.assetCode.ifBlank { asset.assetName }
        scheduleDeferredDelete("tooling_assets", asset.id, label) {
            repository.deleteDocument("tooling_assets", asset.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("tooling_assets", asset.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Production", "DELETE", asset.assetCode, "Deleted tooling $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "tooling_assets"))
                }
            )
        }
    }

    fun saveQaComplianceRecord(rec: QaComplianceRecord) {
        if (!requireModuleAction("Quality & NDT", if (rec.id.isBlank()) 'W' else 'M')) return
        val pref = when (rec.recordType) {
            "CALIBRATION" -> "CAL"
            "TPI_INSPECTION" -> "TPI"
            else -> "DOC"
        }
        val normalized = rec.copy(
            docNo = rec.docNo.ifBlank { "$pref/${selectedFinancialYear.value}/${(qaComplianceRecords.value.size + 1).toString().padStart(3, '0')}" },
            lastDate = rec.lastDate.ifBlank { Phase4Engines.todayStr() }
        )
        val qaCheck = QualityValidation.validateQaComplianceRecord(normalized, qaComplianceRecords.value)
        if (!qaCheck.valid) {
            showMessage(qaCheck.errors.first())
            return
        }
        if (normalized.photoProofDataUrl.length > 150000) {
            showMessage("Attached photo/proof is too large (${normalized.photoProofDataUrl.length} chars, max 150000). Compress or upload to Drive instead; record was not saved.")
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "recordType" to normalized.recordType,
                "docNo" to normalized.docNo,
                "title" to normalized.title,
                "category" to normalized.category,
                "gaugeCode" to normalized.gaugeCode,
                "nablCertNo" to normalized.nablCertNo,
                "agencyName" to normalized.agencyName,
                "lastDate" to normalized.lastDate,
                "dueDate" to normalized.dueDate,
                "prcNo" to normalized.prcNo,
                "soNo" to normalized.soNo,
                "customerName" to normalized.customerName,
                "valveSerialNo" to normalized.valveSerialNo,
                "qapStage" to normalized.qapStage,
                "releaseNoteNo" to normalized.releaseNoteNo,
                "drawingRev" to normalized.drawingRev,
                "docCategory" to normalized.docCategory,
                "effectiveDate" to normalized.effectiveDate,
                "ownerName" to normalized.ownerName,
                "photoProofDataUrl" to normalized.photoProofDataUrl,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("qa_compliance_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved ${normalized.recordType.replace('_', ' ')}: ${normalized.docNo}")
                        repository.recordAuditLog("QA Compliance", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.docNo, normalized.title)
                    },
                    onFailure = { showMessage("QA save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteQaComplianceRecord(rec: QaComplianceRecord) {
        if (rec.id.isBlank() || !requireModuleAction("Quality & NDT", 'D')) return
        val label = rec.docNo.ifBlank { rec.title }
        scheduleDeferredDelete("qa_compliance_records", rec.id, label) {
            repository.deleteDocument("qa_compliance_records", rec.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("qa_compliance_records", rec.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("QA Compliance", "DELETE", rec.docNo, "Deleted ${rec.recordType} $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "qa_compliance_records"))
                }
            )
        }
    }

    fun saveCrmServiceRecord(rec: CrmServiceRecord) {
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D')
        )
        val prevRec = if (rec.id.isNotBlank()) crmServiceRecords.value.firstOrNull { it.id == rec.id } else null
        val fyShort = selectedFinancialYear.value.takeLast(5).ifBlank { "26-27" }
        val normalized = rec.copy(
            docNo = rec.docNo.ifBlank {
                com.example.data.SalesValidation.nextCrmDocNo(rec.recordType, fyShort, crmServiceRecords.value)
            },
            lastContactDate = rec.lastContactDate.ifBlank { Phase4Engines.todayStr() }
        )
        val valRes = com.example.data.SalesValidation.validateCrmServiceSave(
            rec = normalized,
            existingRecords = crmServiceRecords.value,
            previousRecord = prevRec,
            rbac = salesRbac
        )
        if (!valRes.valid) {
            showMessage(valRes.errors.joinToString(" "))
            return
        }
        viewModelScope.launch {
            val updates = mapOf(
                "recordType" to normalized.recordType,
                "docNo" to normalized.docNo,
                "customerName" to normalized.customerName,
                "contactPerson" to normalized.contactPerson,
                "phone" to normalized.phone,
                "quotationNo" to normalized.quotationNo,
                "soNo" to normalized.soNo,
                "valveSerialNo" to normalized.valveSerialNo,
                "productName" to normalized.productName,
                "stage" to normalized.stage,
                "expectedValue" to normalized.expectedValue,
                "followUpDate" to normalized.followUpDate,
                "lastContactDate" to normalized.lastContactDate,
                "lostReason" to normalized.lostReason,
                "warrantyStartDate" to normalized.warrantyStartDate,
                "warrantyEndDate" to normalized.warrantyEndDate,
                "serviceType" to normalized.serviceType,
                "assignedTo" to normalized.assignedTo,
                "serviceCost" to normalized.serviceCost,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("crm_and_service_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        showMessage("Saved ${normalized.docNo} (${normalized.customerName})")
                        repository.recordAuditLog("Sales CRM & Service", if (normalized.id.isBlank()) "CREATE" else "UPDATE", normalized.docNo, "${normalized.customerName} — ${normalized.stage}")
                    },
                    onFailure = { showMessage("CRM save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteCrmServiceRecord(rec: CrmServiceRecord) {
        if (rec.id.isBlank()) return
        val s = _session.value
        val salesRbac = com.example.data.SalesValidation.buildRbacCapabilities(
            isAdmin = s.isAdmin,
            canWriteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'W'),
            canModifySales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'M'),
            canDeleteSales = GvplUserCatalog.canPerformModuleAction(s.member, s.isAdmin, "Packing & Dispatch", 'D')
        )
        val delRes = com.example.data.SalesValidation.validateCrmServiceDelete(rec, salesRbac)
        if (!delRes.valid) {
            showMessage(delRes.errors.joinToString(" "))
            return
        }
        val label = rec.docNo.ifBlank { rec.customerName }
        scheduleDeferredDelete("crm_and_service_records", rec.id, label) {
            repository.deleteDocument("crm_and_service_records", rec.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("crm_and_service_records", rec.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Sales & CRM", "DELETE", rec.docNo, "Deleted ${rec.recordType} $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "crm_and_service_records"))
                }
            )
        }
    }

    fun saveBankingComplianceRecord(rec: BankingComplianceRecord, overrideReason: String = "") {
        val isEdit = rec.id.isNotBlank()
        if (!requireModuleAction("Account Master", if (isEdit) 'M' else 'W')) return
        viewModelScope.launch {
            val existing = bankingComplianceRecords.value
            val previous = if (isEdit) existing.firstOrNull { it.id == rec.id } else null
            val fy = selectedFinancialYear.value.ifBlank { AccountsGstValidation.currentFinancialYear() }
            val computedAmount = if (rec.recordType == "TDS_ENTRY" && rec.amount <= 0.0 && rec.taxableBase > 0.0 && rec.ratePercent > 0.0) {
                AccountsGstValidation.round2((rec.taxableBase * rec.ratePercent) / 100.0)
            } else AccountsGstValidation.round2(rec.amount)
            val normalized = rec.copy(
                docNo = rec.docNo.trim().ifBlank { AccountsGstValidation.nextBankingDocNo(rec.recordType, fy, existing) },
                entryDate = AccountsGstValidation.normalizeIsoDate(rec.entryDate.ifBlank { GvplSalesCatalog.todayIso() }),
                chequeDate = rec.chequeDate.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) }.orEmpty(),
                partyPan = rec.partyPan.trim().uppercase(),
                tdsSection = rec.tdsSection.trim().uppercase(),
                amount = computedAmount
            )
            val check = if (normalized.recordType == "TDS_ENTRY") {
                val partyGstin = parties.value.firstOrNull { it.companyName.equals(normalized.partyName, true) }?.gstin.orEmpty()
                AccountsGstValidation.validateTdsTcsEntry(
                    record = normalized,
                    existingRecords = existing,
                    partyGstin = partyGstin,
                    isEdit = isEdit,
                    previousRecord = previous,
                    isAdmin = _session.value.isAdmin,
                    overrideReason = overrideReason
                )
            } else {
                AccountsGstValidation.validatePdcBankEntry(
                    record = normalized,
                    existingRecords = existing,
                    isEdit = isEdit,
                    previousRecord = previous,
                    isAdmin = _session.value.isAdmin,
                    overrideReason = overrideReason
                )
            }
            if (!check.isValid) {
                showMessage(check.hardErrors.first())
                return@launch
            }
            val updates = mapOf(
                "recordType" to normalized.recordType,
                "docNo" to normalized.docNo,
                "entryDate" to normalized.entryDate,
                "chequeDate" to normalized.chequeDate,
                "chequeNo" to normalized.chequeNo,
                "bankName" to normalized.bankName,
                "partyName" to normalized.partyName,
                "partyPan" to normalized.partyPan,
                "voucherRefNo" to normalized.voucherRefNo,
                "direction" to normalized.direction,
                "tdsSection" to normalized.tdsSection,
                "taxableBase" to normalized.taxableBase,
                "ratePercent" to normalized.ratePercent,
                "amount" to normalized.amount,
                "challanNo" to normalized.challanNo,
                "clearedDate" to normalized.clearedDate,
                "status" to normalized.status,
                "remark" to normalized.remark
            )
            repository.saveDocument("banking_compliance_records", normalized.id.ifBlank { null }, { u, m -> normalized.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = {
                        val warnText = if (check.softWarnings.isNotEmpty()) " (${check.softWarnings.first()})" else ""
                        showMessage("Saved ${normalized.docNo} (${normalized.partyName})$warnText")
                        val ov = if (overrideReason.isNotBlank()) " | Override: ${overrideReason.trim()}" else ""
                        repository.recordAuditLog("Banking & TDS", if (!isEdit) "CREATE" else "UPDATE", normalized.docNo, "${normalized.recordType} INR ${Phase4Engines.fmtInr(normalized.amount)}$ov")
                    },
                    onFailure = { showMessage("Banking record save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteBankingComplianceRecord(rec: BankingComplianceRecord) {
        if (!requireModuleAction("Account Master", 'D')) return
        if (rec.id.isBlank()) return
        val isLocked = rec.status.uppercase() in setOf("BOUNCED", "FILED")
        if (isLocked && !_session.value.isAdmin) {
            showMessage("${rec.docNo} is ${rec.status} and locked. Admin override required to delete.")
            return
        }
        val label = rec.docNo.ifBlank { rec.partyName }
        scheduleDeferredDelete("banking_compliance_records", rec.id, label) {
            repository.deleteDocument("banking_compliance_records", rec.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("banking_compliance_records", rec.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Banking & TDS", "DELETE", rec.docNo, "Deleted ${rec.recordType} (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "banking_compliance_records"))
                }
            )
        }
    }

    fun exportWorkspaceBackupJson(onReady: (String) -> Unit) {
        if (!rateLimiter.tryAcquire("workspace_backup_export", minIntervalMs = 1500L, maxPerWindow = 6, windowMs = 60_000L)) {
            showMessage("Backup export is already running or rate-limited. Wait a few seconds.")
            return
        }
        viewModelScope.launch {
            showMessage("Preparing full GVPL workspace JSON snapshot...")
            repository.exportFullWorkspaceSnapshotJson().fold(
                onSuccess = { json ->
                    repository.recordAuditLog("Workspace Backup", "EXPORT", "FULL_BACKUP", "Exported full GVPL workspace JSON snapshot")
                    onReady(json)
                },
                onFailure = { showMessage("Backup export failed: ${it.localizedMessage}") }
            )
        }
    }

    fun restoreWorkspaceBackupJson(jsonText: String) {
        if (!_session.value.isAdmin) {
            showMessage("Only GVPL Admin can restore a full workspace JSON backup.")
            return
        }
        viewModelScope.launch {
            repository.restoreFullWorkspaceSnapshotJson(jsonText).fold(
                onSuccess = { count ->
                    showMessage("Restored $count document(s) from GVPL JSON backup successfully.")
                    repository.recordAuditLog("Workspace Backup", "RESTORE", "FULL_RESTORE", "Restored $count documents from backup JSON")
                },
                onFailure = { showMessage("Backup restore failed: ${it.localizedMessage}") }
            )
        }
    }

    fun executeFyCarryForward(nextFy: String) {
        if (!_session.value.isAdmin) {
            showMessage("Only GVPL Admin can execute Financial Year Closing & Rollover.")
            return
        }
        viewModelScope.launch {
            val prevFy = selectedFinancialYear.value
            val preview = Phase4Engines.computeFyRolloverPreview(
                currentFy = prevFy,
                items = items.value,
                vouchers = allFinanceVouchers.value,
                prcs = allPrcs.value,
                salesDocs = allSalesDocs.value
            )
            repository.updateFinancialYear(nextFy).fold(
                onSuccess = {
                    _selectedFinancialYear.value = nextFy
                    fyUserSelected = true
                    showMessage("Financial Year rolled over from $prevFy to $nextFy! Closing stock & open balances carried forward.")
                    repository.recordAuditLog(
                        "FY Closing",
                        "SETTINGS",
                        "FY $prevFy -> $nextFy",
                        "Rolled over ${preview.stockItemCount} stocked items (INR ${Phase4Engines.fmtInr(preview.totalClosingStockValue)}), Receivables INR ${Phase4Engines.fmtInr(preview.totalReceivableCarryForward)}, Payables INR ${Phase4Engines.fmtInr(preview.totalPayableCarryForward)}"
                    )
                },
                onFailure = { showMessage("FY rollover failed: ${it.localizedMessage}") }
            )
        }
    }

    // ==================== QUALITY -> IBR FORGING & MTC ENGINE ====================

    fun canCurrentUserAccessIbrWrite(): Boolean =
        _session.value.isAdmin ||
            canCurrentUserWrite("Quality & NDT") ||
            canCurrentUserWrite("Store") ||
            canCurrentUserWrite("Production") ||
            canCurrentUserWrite("Packing & Dispatch")

    fun canCurrentUserAccessIbrModify(): Boolean =
        _session.value.isAdmin ||
            canCurrentUserModify("Quality & NDT") ||
            canCurrentUserModify("Store") ||
            canCurrentUserModify("Production") ||
            canCurrentUserModify("Packing & Dispatch")

    fun isIbrAdminOrManager(): Boolean {
        val s = _session.value
        val roleLower = s.member?.role?.trim()?.lowercase(Locale.US).orEmpty()
        return s.isAdmin || roleLower == "admin" || roleLower == "manager"
    }

    fun saveIbrMtc(mtc: IbrMtcRecord, onSuccess: () -> Unit = {}, adminOverride: Boolean = false) {
        val isNew = mtc.id.isBlank()
        if (isNew && !canCurrentUserAccessIbrWrite()) {
            showMessage("Read-Only / Access Denied: You cannot add IBR MTC certificates.")
            return
        }
        if (!isNew && !canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: You cannot modify IBR MTC certificates.")
            return
        }
        if (mtc.no.isBlank() || mtc.description.isBlank() || mtc.qty <= 0.0) {
            showMessage("MTC No., Description, and positive Quantity (Sets) are required.")
            return
        }
        val cleanDate = mtc.certDate.trim().ifBlank { IbrEngine.todayIso() }
        val parsedCertDate = IbrEngine.parseFlexDate(cleanDate)
        val todayStr = IbrEngine.todayIso()
        if (parsedCertDate != null && cleanDate > todayStr) {
            showMessage("Certification Date cannot be in the future.")
            return
        }
        var didOverrideLock = false
        if (!isNew) {
            val existing = ibrMtcs.value.firstOrNull { it.id == mtc.id }
            if (existing != null) {
                val guard = IbrEngine.canEditMtc(existing, ibrLogs.value, isIbrAdminOrManager())
                if (!guard.allowed) {
                    if (adminOverride && _session.value.isAdmin) {
                        didOverrideLock = true
                    } else {
                        showMessage(guard.reason ?: "MTC record is locked.")
                        return
                    }
                }
                if (mtc.qty < existing.used) {
                    showMessage("Inward quantity cannot be less than already used quantity (${IbrEngine.fmtQty(existing.used)}).")
                    return
                }
            }
        }
        viewModelScope.launch {
            val clean = mtc.copy(
                no = mtc.no.trim(),
                certDate = mtc.certDate.ifBlank { IbrEngine.todayIso() },
                heatNo = mtc.heatNo.trim(),
                material = mtc.material.ifBlank { "ASTM A105" },
                invoiceNo = mtc.invoiceNo.trim(),
                description = mtc.description.trim(),
                custodyLocation = mtc.custodyLocation.ifBlank { "OFFICE" }.trim(),
                clientLock = mtc.clientLock.trim()
            )
            repository.saveDocument("ibr_mtcs", clean.id.ifBlank { null }, { u, m -> clean.toCreateMap(u, m) }, clean.toUpdateMap())
                .fold(
                    onSuccess = {
                        showMessage(
                            when {
                                isNew -> "MTC ${clean.no} logged in IBR Vault."
                                didOverrideLock -> "Admin Override: Updated locked MTC ${clean.no}."
                                else -> "Updated MTC ${clean.no}."
                            }
                        )
                        repository.recordAuditLog(
                            "Quality -> IBR",
                            when {
                                isNew -> "CREATE"
                                didOverrideLock -> "ADMIN_OVERRIDE"
                                else -> "UPDATE"
                            },
                            clean.no,
                            "MTC ${clean.no} (${clean.material}, ${IbrEngine.fmtQty(clean.qty)} sets)"
                        )
                        onSuccess()
                    },
                    onFailure = { showMessage("Failed to save MTC: ${it.localizedMessage}") }
                )
        }
    }

    fun toggleIbrMtcPin(mtc: IbrMtcRecord) {
        if (mtc.id.isBlank() || !canCurrentUserAccessIbrModify()) return
        val nextPin = !mtc.pinned
        viewModelScope.launch {
            repository.updateFields("ibr_mtcs", mtc.id, mapOf("pinned" to nextPin)).fold(
                onSuccess = { showMessage(if (nextPin) "Pinned ${mtc.no} to IBR Dashboard." else "Unpinned ${mtc.no}.") },
                onFailure = { showMessage("Pin update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun addIbrMtcRemark(mtc: IbrMtcRecord, remarkText: String, onSuccess: () -> Unit = {}) {
        val clean = remarkText.trim()
        if (mtc.id.isBlank() || clean.isBlank()) return
        if (!canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: Cannot append traceability remarks.")
            return
        }
        val actor = _session.value.member?.displayName?.ifBlank { "GVPL User" } ?: "GVPL Admin"
        val existing = IbrEngine.parseRemarks(mtc.remarksJson)
        val updatedJson = IbrEngine.serializeRemarks(existing + IbrRemarkItem(clean, actor, IbrEngine.todayIso()))
        viewModelScope.launch {
            repository.updateFields("ibr_mtcs", mtc.id, mapOf("remarksJson" to updatedJson)).fold(
                onSuccess = {
                    showMessage("Added remark to ${mtc.no}.")
                    onSuccess()
                },
                onFailure = { showMessage("Remark update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun deleteIbrMtc(mtc: IbrMtcRecord) {
        if (mtc.id.isBlank()) return
        if (!requireModuleAction("Quality & NDT", 'D')) return
        val guard = IbrEngine.canDeleteMtc(mtc, ibrLogs.value, ibrMoves.value)
        if (!guard.allowed) {
            showMessage(guard.reason ?: "MTC cannot be deleted.")
            return
        }
        val label = "IBR MTC ${mtc.no}"
        scheduleDeferredDelete("ibr_mtcs", mtc.id, label) {
            repository.deleteDocument("ibr_mtcs", mtc.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("ibr_mtcs", mtc.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Quality -> IBR", "DELETE", mtc.no, "Deleted MTC ${mtc.no} (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "ibr_mtcs"))
                }
            )
        }
    }

    fun bulkDeleteIbrMtcs(mtcs: List<IbrMtcRecord>, onDone: () -> Unit = {}) {
        if (!requireModuleAction("Quality & NDT", 'D')) return
        val logs = ibrLogs.value
        val moves = ibrMoves.value
        val eligible = mtcs.filter { IbrEngine.canDeleteMtc(it, logs, moves).allowed }
        val blockedCount = mtcs.size - eligible.size
        if (eligible.isEmpty()) {
            showMessage("All selected MTCs have active logs or external custody and cannot be deleted.")
            return
        }
        viewModelScope.launch {
            var deleted = 0
            eligible.forEach { m ->
                if (repository.deleteDocument("ibr_mtcs", m.id).isSuccess) deleted++
            }
            val msg = if (blockedCount > 0) "Deleted $deleted MTC(s); skipped $blockedCount with active logs/custody." else "Deleted $deleted IBR MTC(s)."
            showMessage(msg)
            onDone()
        }
    }

    fun consumeIbrMaterial(
        mtc: IbrMtcRecord,
        clientName: String,
        orderNo: String,
        srNo: String,
        qty: Double,
        logDate: String = IbrEngine.todayIso(),
        manualOrderId: String? = null,
        sourceModule: String = "QUALITY_IBR",
        prcNo: String = "",
        onSuccess: () -> Unit = {}
    ) {
        if (!canCurrentUserAccessIbrWrite() || !canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: Cannot consume IBR material.")
            return
        }
        val check = IbrEngine.validateRelease(mtc, clientName, qty)
        if (!check.allowed) {
            showMessage(check.reason ?: "Release blocked.")
            return
        }
        val assignedStatus = check.assignedStatus ?: "MTC SEND PENDING"
        val cleanClient = clientName.trim()
        val cleanDate = logDate.trim().ifBlank { IbrEngine.todayIso() }

        viewModelScope.launch {
            val newUsed = mtc.used + qty
            repository.updateFields("ibr_mtcs", mtc.id, mapOf("used" to newUsed)).fold(
                onSuccess = {
                    val logRec = IbrLogRecord(
                        mtcId = mtc.id,
                        mtcNo = mtc.no,
                        logDate = cleanDate,
                        clientName = cleanClient,
                        orderNo = orderNo.trim(),
                        srNo = srNo.trim(),
                        qty = qty,
                        status = assignedStatus,
                        sentDate = if (assignedStatus == "MTC ALREADY THERE") cleanDate else "",
                        sourceModule = sourceModule,
                        prcNo = prcNo.trim()
                    )
                    repository.saveDocument("ibr_logs", null, { u, m -> logRec.toCreateMap(u, m) }, null)
                    if (!manualOrderId.isNullOrBlank()) {
                        val ord = ibrOrders.value.firstOrNull { it.id == manualOrderId }
                        if (ord != null) {
                            val nextPend = (ord.pending - qty).coerceAtLeast(0.0)
                            val nextStat = if (nextPend <= 0.0) "Fulfilled" else "Open"
                            repository.updateFields("ibr_orders", ord.id, mapOf("pending" to nextPend, "status" to nextStat))
                        }
                    }
                    showMessage("Consumed ${IbrEngine.fmtQty(qty)} sets from ${mtc.no} -> $assignedStatus")
                    repository.recordAuditLog("Quality -> IBR", "CREATE", mtc.no, "Consumed ${IbrEngine.fmtQty(qty)} for $cleanClient ($assignedStatus)")
                    onSuccess()
                },
                onFailure = { showMessage("Stock deduction failed: ${it.localizedMessage}") }
            )
        }
    }

    fun verifyIbrInspection(log: IbrLogRecord, insDate: String, insNo: String, onSuccess: () -> Unit = {}) {
        if (!canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: Cannot verify QC inspection.")
            return
        }
        if (insNo.isBlank()) {
            showMessage("Internal QC Inspection Report No. is required.")
            return
        }
        viewModelScope.launch {
            repository.updateFields(
                "ibr_logs",
                log.id,
                mapOf(
                    "status" to "INSPECTION OK",
                    "insDate" to insDate.trim().ifBlank { IbrEngine.todayIso() },
                    "insNo" to insNo.trim()
                )
            ).fold(
                onSuccess = {
                    showMessage("QC Verified (${insNo.trim()}) -> INSPECTION OK")
                    onSuccess()
                },
                onFailure = { showMessage("QC verification failed: ${it.localizedMessage}") }
            )
        }
    }

    fun deleteIbrLogWithReversal(log: IbrLogRecord) {
        if (log.id.isBlank()) return
        if (!requireModuleAction("Quality & NDT", 'D')) return
        val label = "IBR Log ${log.mtcNo} (${IbrEngine.fmtQty(log.qty)})"
        scheduleDeferredDelete("ibr_logs", log.id, label) {
            repository.deleteDocument("ibr_logs", log.id).fold(
                onSuccess = {
                    val mtc = ibrMtcs.value.firstOrNull { it.id == log.mtcId }
                    if (mtc != null) {
                        val restoredUsed = (mtc.used - log.qty).coerceAtLeast(0.0)
                        repository.updateFields("ibr_mtcs", mtc.id, mapOf("used" to restoredUsed))
                    }
                    if (log.orderNo.isNotBlank()) {
                        val ord = ibrOrders.value.firstOrNull {
                            it.orderNo.equals(log.orderNo, true) && it.clientName.equals(log.clientName, true)
                        }
                        if (ord != null) {
                            val restoredPending = (ord.pending + log.qty).coerceAtMost(ord.qty)
                            repository.updateFields(
                                "ibr_orders",
                                ord.id,
                                mapOf("pending" to restoredPending, "status" to if (restoredPending > 0.0) "Open" else "Fulfilled")
                            )
                        }
                    }
                    val deleteStatus = repository.verifyDeleteOnServer("ibr_logs", log.id)
                    if (deleteStatus == ServerDeleteStatus.VERIFIED_DELETED) {
                        showMessage("Deleted log, restored ${IbrEngine.fmtQty(log.qty)} sets to ${log.mtcNo}, & verified on Cloud.")
                    } else {
                        showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    }
                    repository.recordAuditLog("Quality -> IBR", "DELETE", log.mtcNo, "Reversed ${IbrEngine.fmtQty(log.qty)} sets from log (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Log deletion failed", role = _session.value.member?.role, collectionName = "ibr_logs"))
                }
            )
        }
    }

    fun dispatchIbrCustody(
        mtc: IbrMtcRecord,
        recNo: String,
        invoiceNo: String,
        clientName: String,
        poNo: String,
        poDate: String,
        dispatchDate: String = IbrEngine.todayIso(),
        onSuccess: () -> Unit = {}
    ) {
        if (!canCurrentUserAccessIbrWrite() || !canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: Cannot dispatch IBR MTC custody.")
            return
        }
        if (!mtc.custodyLocation.trim().equals("OFFICE", ignoreCase = true)) {
            showMessage("Cannot dispatch: Original MTC ${mtc.no} is currently held by ${mtc.custodyLocation}.")
            return
        }
        val cleanClient = clientName.trim()
        if (cleanClient.isBlank()) {
            showMessage("Client / Custodian Name is required.")
            return
        }
        val cleanDate = dispatchDate.trim().ifBlank { IbrEngine.todayIso() }
        viewModelScope.launch {
            val move = IbrMoveRecord(
                mtcId = mtc.id,
                mtcNo = mtc.no,
                recNo = recNo.trim(),
                invoiceNo = invoiceNo.trim(),
                clientName = cleanClient,
                poNo = poNo.trim(),
                poDate = poDate.trim(),
                dispatchDate = cleanDate,
                returned = false
            )
            repository.saveDocument("ibr_moves", null, { u, m -> move.toCreateMap(u, m) }, null).fold(
                onSuccess = {
                    repository.updateFields("ibr_mtcs", mtc.id, mapOf("custodyLocation" to cleanClient))
                    ibrLogs.value.filter {
                        it.mtcId == mtc.id &&
                            it.status == "MTC SEND PENDING" &&
                            it.clientName.trim().equals(cleanClient, ignoreCase = true)
                    }.forEach { pendingLog ->
                        repository.updateFields(
                            "ibr_logs",
                            pendingLog.id,
                            mapOf("status" to "MTC SENT", "sentDate" to cleanDate)
                        )
                    }
                    showMessage("Dispatched original MTC ${mtc.no} to $cleanClient.")
                    repository.recordAuditLog("Quality -> IBR", "TRANSFER", mtc.no, "Original MTC custody -> $cleanClient (Inv: ${invoiceNo.ifBlank { "-" }})")
                    onSuccess()
                },
                onFailure = { showMessage("Custody dispatch failed: ${it.localizedMessage}") }
            )
        }
    }

    fun returnIbrCustodyToOffice(move: IbrMoveRecord, returnDate: String = IbrEngine.todayIso()) {
        if (!canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied: Cannot mark MTC returned.")
            return
        }
        val cleanDate = returnDate.trim().ifBlank { IbrEngine.todayIso() }
        viewModelScope.launch {
            repository.updateFields("ibr_moves", move.id, mapOf("returned" to true, "returnDate" to cleanDate)).fold(
                onSuccess = {
                    repository.updateFields("ibr_mtcs", move.mtcId, mapOf("custodyLocation" to "OFFICE"))
                    ibrLogs.value.filter {
                        it.mtcId == move.mtcId &&
                            it.status == "MTC SENT" &&
                            it.clientName.trim().equals(move.clientName.trim(), ignoreCase = true)
                    }.forEach { sentLog ->
                        repository.updateFields("ibr_logs", sentLog.id, mapOf("status" to "OK"))
                    }
                    showMessage("MTC ${move.mtcNo} returned to OFFICE custody.")
                    repository.recordAuditLog("Quality -> IBR", "UPDATE", move.mtcNo, "Original MTC returned from ${move.clientName} to OFFICE")
                },
                onFailure = { showMessage("Return update failed: ${it.localizedMessage}") }
            )
        }
    }

    fun bulkReturnIbrCustodyToOffice(mtcs: List<IbrMtcRecord>, onDone: () -> Unit = {}) {
        if (!canCurrentUserAccessIbrModify()) {
            showMessage("Read-Only / Access Denied.")
            return
        }
        val today = IbrEngine.todayIso()
        viewModelScope.launch {
            var count = 0
            mtcs.filter { !it.custodyLocation.trim().equals("OFFICE", true) }.forEach { mtc ->
                val activeMoves = ibrMoves.value.filter { it.mtcId == mtc.id && !it.returned }
                activeMoves.forEach { mv ->
                    repository.updateFields("ibr_moves", mv.id, mapOf("returned" to true, "returnDate" to today))
                    ibrLogs.value.filter {
                        it.mtcId == mv.mtcId && it.status == "MTC SENT" && it.clientName.equals(mv.clientName, true)
                    }.forEach { l -> repository.updateFields("ibr_logs", l.id, mapOf("status" to "OK")) }
                }
                if (repository.updateFields("ibr_mtcs", mtc.id, mapOf("custodyLocation" to "OFFICE")).isSuccess) {
                    count++
                }
            }
            showMessage("Returned $count MTC certificate(s) to OFFICE custody.")
            onDone()
        }
    }

    fun saveIbrOrder(order: IbrOrderRecord, onSuccess: () -> Unit = {}) {
        if (!canCurrentUserAccessIbrWrite()) {
            showMessage("Read-Only / Access Denied: Cannot create manual IBR orders.")
            return
        }
        if (order.orderNo.isBlank() || order.clientName.isBlank() || order.description.isBlank() || order.qty <= 0.0) {
            showMessage("Order No., Client Name, Description, and Qty > 0 are required.")
            return
        }
        viewModelScope.launch {
            val clean = order.copy(
                orderNo = order.orderNo.trim(),
                orderDate = order.orderDate.ifBlank { IbrEngine.todayIso() },
                clientName = order.clientName.trim(),
                description = order.description.trim(),
                pending = if (order.id.isBlank()) order.qty else order.pending.coerceIn(0.0, order.qty),
                status = if (order.pending <= 0.0) "Fulfilled" else "Open"
            )
            repository.saveDocument("ibr_orders", clean.id.ifBlank { null }, { u, m -> clean.toCreateMap(u, m) }, null)
                .fold(
                    onSuccess = {
                        showMessage("Saved IBR Order ${clean.orderNo}.")
                        onSuccess()
                    },
                    onFailure = { showMessage("Order save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun deleteIbrOrder(order: IbrOrderRecord) {
        if (order.id.isBlank()) return
        if (!requireModuleAction("Quality & NDT", 'D')) return
        val label = "IBR Order ${order.orderNo}"
        scheduleDeferredDelete("ibr_orders", order.id, label) {
            repository.deleteDocument("ibr_orders", order.id).fold(
                onSuccess = {
                    val deleteStatus = repository.verifyDeleteOnServer("ibr_orders", order.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Quality -> IBR", "DELETE", order.orderNo, "Deleted IBR Order $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "ibr_orders"))
                }
            )
        }
    }

    fun deleteIbrMove(move: IbrMoveRecord) {
        if (move.id.isBlank()) return
        if (!requireModuleAction("Quality & NDT", 'D')) return
        val label = "IBR Custody ${move.mtcNo}"
        scheduleDeferredDelete("ibr_moves", move.id, label) {
            repository.deleteDocument("ibr_moves", move.id).fold(
                onSuccess = {
                    if (!move.returned) {
                        val otherActive = ibrMoves.value.any {
                            it.id != move.id && it.mtcId == move.mtcId && !it.returned
                        }
                        if (!otherActive) {
                            repository.updateFields("ibr_mtcs", move.mtcId, mapOf("custodyLocation" to "OFFICE"))
                        }
                    }
                    val deleteStatus = repository.verifyDeleteOnServer("ibr_moves", move.id)
                    showMessage(CloudSyncParity.formatDeleteStatusMessage(label, deleteStatus))
                    repository.recordAuditLog("Quality -> IBR", "DELETE", move.mtcNo, "Deleted custody move $label (${deleteStatus.name})")
                },
                onFailure = { err ->
                    showMessage(repository.formatCloudError(err, "Delete failed", role = _session.value.member?.role, collectionName = "ibr_moves"))
                }
            )
        }
    }

    // --- GVPL DOST NEXUS AGENT CONTROLS & EXECUTION ---

    suspend fun verifyAndSaveNexusGithubToken(token: String): Result<String> {
        val clean = token.trim()
        val fmtErr = NexusAgentEngine.validateGithubTokenFormat(clean)
        if (fmtErr != null) return Result.failure(IllegalArgumentException(fmtErr))
        return nexusBridge.verifyGithubToken(clean).map { (login, _) ->
            nexusBridge.saveVaultSettings(githubToken = clean, githubUsername = login)
            login
        }
    }

    fun clearNexusGithubToken() {
        viewModelScope.launch {
            nexusBridge.clearGithubToken()
            _nexusRepos.value = emptyList()
            showMessage("Disconnected local GitHub token.")
        }
    }

    fun refreshNexusGithubRepos() {
        viewModelScope.launch {
            val tok = nexusVault.value.githubToken
            nexusBridge.listGithubRepos(tok).fold(
                onSuccess = { _nexusRepos.value = it },
                onFailure = { showMessage(it.message ?: "Could not load GitHub repositories.") }
            )
        }
    }

    fun scanLanDevices() {
        viewModelScope.launch {
            _nexusLanScanning.value = true
            val res = nexusBridge.scanLocalNetwork()
            _nexusLanResult.value = res
            _nexusLanScanning.value = false
            if (!res.ok && res.error.isNotBlank()) showMessage(res.error)
        }
    }

    fun discoverTvsAndOpenYoutube(
        videoQuery: String = "",
        targetIp: String = "",
        applicationUrl: String = ""
    ) {
        viewModelScope.launch {
            _nexusTvDiscovering.value = true
            if (targetIp.isNotBlank()) {
                val (ok, msg) = nexusBridge.launchYoutubeOnTv(targetIp, applicationUrl, videoQuery)
                showMessage(msg)
                if (!ok) _nexusTvReport.value = nexusBridge.discoverSmartTvs()
            } else {
                val report = nexusBridge.discoverSmartTvs()
                _nexusTvReport.value = report
                if (report.ok && report.tvs.isNotEmpty()) {
                    val tv = report.tvs.first()
                    val (_, msg) = nexusBridge.launchYoutubeOnTv(tv.ip, tv.applicationUrl, videoQuery)
                    showMessage(msg)
                } else {
                    showMessage(report.error.ifBlank { "No Smart TV found; troubleshooting report ready." })
                }
            }
            _nexusTvDiscovering.value = false
        }
    }

    fun searchOnlineForNexus(query: String) {
        viewModelScope.launch {
            _nexusSearchingOnline.value = true
            _nexusOnlineResults.value = nexusBridge.runOnlineResearch(query, nexusVault.value.githubToken)
            _nexusSearchingOnline.value = false
        }
    }

    fun resolvePhoneCandidatesForNexus(query: String): List<ResolvedPhoneCandidate> =
        NexusAgentEngine.resolvePhoneForCall(query, employees.value, parties.value)

    fun dialNexusPhone(phone: String) {
        nexusBridge.openDialer(phone).fold(
            onSuccess = { showMessage(it) },
            onFailure = { showMessage(it.message ?: "Could not open phone dialer.") }
        )
    }

    fun launchNexusExternalApp(appName: String) {
        nexusBridge.launchAppByName(appName).fold(
            onSuccess = { showMessage(it) },
            onFailure = { showMessage(it.message ?: "Could not launch app.") }
        )
    }

    fun openNexusWifiOrHotspot(target: String) {
        nexusBridge.openWifiOrHotspotSettings(target).fold(
            onSuccess = { showMessage(it) },
            onFailure = { showMessage(it.message ?: "Could not open Connectivity Settings.") }
        )
    }

    fun openNexusExternalUrl(url: String) {
        nexusBridge.openExternalUrl(url).fold(
            onSuccess = {},
            onFailure = { showMessage(it.message ?: "Could not open link.") }
        )
    }

    fun copyNexusCommand(command: String) {
        nexusBridge.copyToClipboard("GVPL Nexus Command", command)
        showMessage("Command copied to clipboard (ready for Termux or Desktop CLI).")
    }

    private fun updateNexusPlanInMessage(msgId: String, transform: (NexusPlan) -> NexusPlan) {
        _aiMessages.value = _aiMessages.value.map { msg ->
            if (msg.id == msgId && msg.nexusPlan != null) {
                msg.copy(nexusPlan = transform(msg.nexusPlan))
            } else msg
        }
    }

    fun toggleNexusPlanStep(msgId: String, stepId: String) {
        updateNexusPlanInMessage(msgId) { plan ->
            plan.copy(steps = plan.steps.map { if (it.id == stepId) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun editNexusPlanStepCommand(msgId: String, stepId: String, newCommand: String) {
        updateNexusPlanInMessage(msgId) { plan ->
            plan.copy(steps = plan.steps.map { if (it.id == stepId) it.copy(command = newCommand) else it })
        }
    }

    fun submitNexusClarify(msgId: String, values: Map<String, String>) {
        val msg = _aiMessages.value.firstOrNull { it.id == msgId } ?: return
        val clarify = msg.clarify ?: return
        viewModelScope.launch {
            val tokenKey = clarify.fields.firstOrNull { it.key.contains("token", ignoreCase = true) || it.type == "password" }?.key
            var savedGithubUser = ""
            if (tokenKey != null) {
                val tok = values[tokenKey].orEmpty().trim()
                if (tok.isNotBlank()) {
                    verifyAndSaveNexusGithubToken(tok).fold(
                        onSuccess = { login ->
                            savedGithubUser = login
                            showMessage("Connected GitHub as @$login (device-local).")
                            refreshNexusGithubRepos()
                        },
                        onFailure = { err ->
                            showMessage(err.message ?: "GitHub token check failed.")
                            return@launch
                        }
                    )
                }
            }
            val optionalRepoBlank = clarify.id.startsWith("clarify_gh_") && values["repoUrl"].orEmpty().isBlank()
            var nextPrompt = if (optionalRepoBlank) {
                ""
            } else {
                clarify.resumePromptTemplate.ifBlank {
                    "Proceed with: " + values.entries
                        .filter { !it.key.contains("token", ignoreCase = true) && it.value.isNotBlank() }
                        .joinToString(", ") { "${it.key}=${it.value}" }
                }
            }
            values.forEach { (k, v) ->
                val replacement = if (k.contains("token", ignoreCase = true)) "[TOKEN_SAVED_LOCALLY]" else v.trim()
                nextPrompt = nextPrompt.replace("{{$k}}", replacement)
            }
            nextPrompt = nextPrompt.trim()
            _aiMessages.value = _aiMessages.value.map { m ->
                if (m.id == msgId) m.copy(clarify = null) else m
            }
            if (nextPrompt.isNotBlank()) {
                sendAiAssistantPrompt(nextPrompt)
            } else if (savedGithubUser.isNotBlank()) {
                val replyTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                _aiMessages.value = _aiMessages.value + AiChatMessage(
                    id = "nexus_gh_ready_${System.currentTimeMillis()}",
                    isUser = false,
                    content = "GitHub connected locally for **@$savedGithubUser**. Enter any `owner/repo` URL below or open the **Nexus Hub** to browse your repositories.",
                    timestamp = replyTime,
                    modelUsed = "GVPL Nexus Agent",
                    followUps = listOf("Open Nexus CLI & Devices Hub"),
                    providerUsed = "NEXUS"
                )
            }
        }
    }

    fun applyNexusSelfHeal(msgId: String) {
        val plan = _aiMessages.value.firstOrNull { it.id == msgId }?.nexusPlan ?: return
        val fixSteps = plan.diagnosis?.suggestedFixSteps.orEmpty()
        if (fixSteps.isEmpty()) return
        approveAndRunNexusPlan(msgId, extraSteps = fixSteps)
    }

    fun approveAndRunNexusPlan(msgId: String, extraSteps: List<NexusPlanStep>? = null) {
        viewModelScope.launch {
            val basePlan = _aiMessages.value.firstOrNull { it.id == msgId }?.nexusPlan ?: return@launch
            val workingSteps = if (extraSteps != null) {
                basePlan.steps.filter { it.status == NexusStepStatus.SUCCEEDED } + extraSteps
            } else {
                basePlan.steps
            }
            var currentPlan = basePlan.copy(status = NexusPlanStatus.RUNNING, diagnosis = null, steps = workingSteps)
            updateNexusPlanInMessage(msgId) { currentPlan }

            var hadFailure = false
            for (idx in currentPlan.steps.indices) {
                val step = currentPlan.steps[idx]
                if (!step.enabled) {
                    currentPlan = currentPlan.copy(
                        steps = currentPlan.steps.map { if (it.id == step.id) it.copy(status = NexusStepStatus.SKIPPED) else it }
                    )
                    updateNexusPlanInMessage(msgId) { currentPlan }
                    continue
                }

                currentPlan = currentPlan.copy(
                    steps = currentPlan.steps.map { if (it.id == step.id) it.copy(status = NexusStepStatus.RUNNING, outputLog = "Executing...") else it }
                )
                updateNexusPlanInMessage(msgId) { currentPlan }

                var ok = false
                var logText = ""
                var exitCode = 0

                when (step.kind) {
                    NexusStepKind.LAN_SCAN -> {
                        _nexusLanScanning.value = true
                        val scan = nexusBridge.scanLocalNetwork()
                        _nexusLanResult.value = scan
                        _nexusLanScanning.value = false
                        ok = scan.ok
                        exitCode = if (ok) 0 else 1
                        logText = if (ok) {
                            "Subnet ${scan.subnet} | Gateway ${scan.gatewayIp} | Found ${scan.devices.size} active hosts."
                        } else scan.error
                    }

                    NexusStepKind.TV_DISCOVER -> {
                        _nexusTvDiscovering.value = true
                        val report = nexusBridge.discoverSmartTvs()
                        _nexusTvReport.value = report
                        _nexusTvDiscovering.value = false
                        ok = report.ok
                        exitCode = if (ok) 0 else 1
                        logText = if (ok) {
                            "Discovered ${report.tvs.size} Smart TV(s): " + report.tvs.joinToString { "${it.friendlyName} (${it.ip})" }
                        } else {
                            "${report.error}\nCauses: ${report.probableCauses.joinToString("; ")}"
                        }
                    }

                    NexusStepKind.TV_OPEN_YOUTUBE -> {
                        val existingTv = _nexusTvReport.value?.tvs?.firstOrNull()
                        val (launched, msg) = nexusBridge.launchYoutubeOnTv(
                            targetIp = step.target.ifBlank { existingTv?.ip.orEmpty() },
                            applicationUrl = existingTv?.applicationUrl.orEmpty(),
                            videoQuery = step.param
                        )
                        ok = launched
                        exitCode = if (ok) 0 else 1
                        logText = msg
                    }

                    NexusStepKind.GITHUB_INSPECT -> {
                        val insp = nexusBridge.inspectGithubRepoForSetup(
                            repoInput = step.target.ifBlank { currentPlan.repoUrl },
                            token = nexusVault.value.githubToken
                        )
                        ok = insp.ok
                        exitCode = if (ok) 0 else 1
                        if (ok && insp.recipe != null) {
                            val r = insp.recipe
                            logText = buildString {
                                appendLine("Inspected ${insp.slug} (${insp.defaultBranch})")
                                appendLine("Stacks: ${r.detectedStacks.joinToString(", ").ifBlank { "General" }}")
                                r.installCommands.forEach { (title, cmd) -> appendLine("- $title: $cmd") }
                                r.startCommand?.let { (title, cmd) -> appendLine("- $title: $cmd") }
                            }
                            // Inject auto-detected install step command into next CLI_COMMAND step if present
                            val installCmd = r.installCommands.firstOrNull()?.second.orEmpty()
                            if (installCmd.isNotBlank()) {
                                val updated = currentPlan.steps.mapIndexed { sIdx, s ->
                                    if (sIdx > idx && s.kind == NexusStepKind.CLI_COMMAND && s.command.contains("ls -la")) {
                                        s.copy(command = "${s.command.substringBefore(" && ls -la")} && $installCmd")
                                    } else s
                                }
                                currentPlan = currentPlan.copy(steps = updated)
                            }
                        } else {
                            logText = insp.error
                        }
                    }

                    NexusStepKind.ONLINE_SEARCH -> {
                        _nexusSearchingOnline.value = true
                        val res = nexusBridge.runOnlineResearch(
                            query = step.target.ifBlank { step.command },
                            githubToken = nexusVault.value.githubToken
                        )
                        _nexusOnlineResults.value = res
                        _nexusSearchingOnline.value = false
                        ok = res.isNotEmpty()
                        exitCode = if (ok) 0 else 1
                        logText = if (ok) {
                            res.joinToString("\n") { "[${it.source}] ${it.title} -> ${it.url}" }
                        } else "No matching public results returned."
                    }

                    NexusStepKind.WRITE_FILE -> {
                        val wf = nexusBridge.writeWorkspaceFile(step.filePath, step.fileContent)
                        ok = wf.isSuccess
                        exitCode = if (ok) 0 else 1
                        logText = wf.fold(
                            onSuccess = { "Wrote ${it.absolutePath} (${it.length()} bytes)." },
                            onFailure = { it.message ?: "Write failed" }
                        )
                    }

                    NexusStepKind.READ_FILE -> {
                        val rf = nexusBridge.readWorkspaceFile(step.filePath)
                        ok = rf.isSuccess
                        exitCode = if (ok) 0 else 1
                        logText = rf.getOrElse { it.message ?: "Read failed" }
                    }

                    NexusStepKind.CLI_COMMAND -> {
                        // On Android Play-compliant builds, copy prepared shell command + save script file in sandboxed workspace & hand off cleanly
                        val cmd = step.command.ifBlank { step.target }
                        val saved = nexusBridge.writeWorkspaceFile("nexus_step_${idx + 1}.sh", "#!/usr/bin/env sh\n$cmd\n")
                        nexusBridge.copyToClipboard("GVPL Nexus Command", cmd)
                        ok = saved.isSuccess && cmd.isNotBlank()
                        exitCode = if (ok) 0 else 1
                        logText = buildString {
                            appendLine("Prepared shell script: ${saved.getOrNull()?.name ?: "command"}")
                            appendLine("Command copied to clipboard (ready for Termux or Desktop Electron CLI):")
                            appendLine("$cmd")
                        }
                    }

                    NexusStepKind.OS_CALL -> {
                        val res = nexusBridge.openDialer(step.target)
                        ok = res.isSuccess
                        exitCode = if (ok) 0 else 1
                        logText = res.getOrElse { it.message ?: "Failed to open dialer." }
                    }

                    NexusStepKind.OS_OPEN_APP -> {
                        val res = nexusBridge.launchAppByName(step.target)
                        ok = res.isSuccess
                        exitCode = if (ok) 0 else 1
                        logText = res.getOrElse { it.message ?: "Failed to open app." }
                    }

                    NexusStepKind.OS_WIFI_HOTSPOT -> {
                        val res = nexusBridge.openWifiOrHotspotSettings(step.target)
                        ok = res.isSuccess
                        exitCode = if (ok) 0 else 1
                        logText = res.getOrElse { it.message ?: "Failed to open settings." }
                    }
                }

                currentPlan = currentPlan.copy(
                    steps = currentPlan.steps.map {
                        if (it.id == step.id) {
                            it.copy(
                                status = if (ok) NexusStepStatus.SUCCEEDED else NexusStepStatus.FAILED,
                                outputLog = logText,
                                exitCode = exitCode
                            )
                        } else it
                    }
                )
                updateNexusPlanInMessage(msgId) { currentPlan }

                if (!ok) {
                    hadFailure = true
                    if (currentPlan.autoHealEnabled && step.kind != NexusStepKind.TV_DISCOVER) {
                        currentPlan = currentPlan.copy(status = NexusPlanStatus.SELF_HEALING)
                        updateNexusPlanInMessage(msgId) { currentPlan }
                        val diagnosis = NexusAgentEngine.diagnoseCliFailure(
                            command = step.command.ifBlank { step.target },
                            outputText = logText
                        )
                        val refs = runCatching {
                            nexusBridge.runOnlineResearch(
                                query = diagnosis.rootCause.take(100),
                                githubToken = nexusVault.value.githubToken
                            )
                        }.getOrDefault(emptyList())
                        currentPlan = currentPlan.copy(
                            status = NexusPlanStatus.FAILED,
                            diagnosis = diagnosis.copy(onlineReferences = refs)
                        )
                        updateNexusPlanInMessage(msgId) { currentPlan }
                    } else {
                        currentPlan = currentPlan.copy(status = NexusPlanStatus.FAILED)
                        updateNexusPlanInMessage(msgId) { currentPlan }
                    }
                    break
                }
            }

            if (!hadFailure) {
                currentPlan = currentPlan.copy(status = NexusPlanStatus.COMPLETED, diagnosis = null)
                updateNexusPlanInMessage(msgId) { currentPlan }
            }
        }
    }

    // -------------------------------------------------------------------------
    // ENTERPRISE UPGRADE: SETTINGS, ORDER-WISE MRP RUN, BULK PR/PO & INBOX
    // -------------------------------------------------------------------------

    fun updateEnterpriseSettings(
        strictMakerChecker: Boolean? = null,
        operatorMode: String? = null,
        defaultInvoicePrefix: String? = null
    ) {
        viewModelScope.launch {
            appSettingsRepository.update { cur ->
                cur.copy(
                    strictMakerCheckerEnabled = strictMakerChecker ?: cur.strictMakerCheckerEnabled,
                    activeOperatorMode = when (operatorMode?.uppercase(Locale.US)) {
                        "APPROVER" -> "APPROVER"
                        "MAKER" -> "MAKER"
                        else -> cur.activeOperatorMode
                    },
                    defaultInvoicePrefix = defaultInvoicePrefix?.trim()?.ifBlank { "GVPL/INV/" } ?: cur.defaultInvoicePrefix
                )
            }
        }
    }

    private fun nowDisplayStamp(): String =
        SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())

    fun saveMrpRun(
        run: MrpRunSnapshot,
        existingId: String? = null,
        onSaved: ((String) -> Unit)? = null
    ) {
        if (!requireModuleAction("Production", if (existingId.isNullOrBlank()) 'W' else 'M')) return
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "Planner" } ?: "Planner"
            val cfg = appSettings.value
            val approval = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = cfg.strictMakerCheckerEnabled,
                operatorMode = cfg.activeOperatorMode,
                actorName = actor,
                nowStamp = nowDisplayStamp()
            )
            val governedRun = if (
                run.released ||
                run.approvalState == ApprovalStateValues.RELEASED ||
                run.approvalState == ApprovalStateValues.REJECTED
            ) {
                run
            } else {
                run.copy(
                    approvalState = if (run.approvalState == ApprovalStateValues.APPROVED && !cfg.strictMakerCheckerEnabled) {
                        ApprovalStateValues.APPROVED
                    } else approval.approvalState,
                    approvedBy = approval.approvedBy.ifBlank { run.approvedBy },
                    approvedAt = approval.approvedAt.ifBlank { run.approvedAt }
                )
            }
            val rec = MrpAndBomTreeEngine.serializeMrpRunToBomRecord(governedRun)
            val updates = mapOf(
                "parentItemId" to rec.parentItemId,
                "parentItemCode" to rec.parentItemCode,
                "parentItemName" to rec.parentItemName,
                "drawingNo" to rec.drawingNo,
                "drawingRev" to rec.drawingRev,
                "revisionDate" to rec.revisionDate,
                "bomLinesJson" to rec.bomLinesJson,
                "workbenchJson" to rec.workbenchJson,
                "totalEstCost" to rec.totalEstCost,
                "status" to rec.status,
                "remark" to rec.remark
            )
            repository.saveDocument("bom_definitions", existingId?.ifBlank { null }, { u, m -> rec.toCreateMap(u, m) }, updates)
                .fold(
                    onSuccess = { savedId ->
                        showMessage("Saved MRP Run ${governedRun.mrpNo} (${governedRun.approvalState}).")
                        onSaved?.invoke(savedId)
                    },
                    onFailure = { showMessage("MRP Run save failed: ${it.localizedMessage}") }
                )
        }
    }

    fun releaseMrpRun(
        run: MrpRunSnapshot,
        existingId: String? = null,
        onResult: ((prNos: List<String>, prcNos: List<String>, skippedCount: Int) -> Unit)? = null
    ) {
        if (!requireModuleAction("Production", 'W')) return
        if (run.approvalState == ApprovalStateValues.REJECTED) {
            showMessage("MRP Run ${run.mrpNo} was rejected and cannot be released.")
            return
        }
        val cfg = appSettings.value
        if (
            cfg.strictMakerCheckerEnabled &&
            cfg.activeOperatorMode.equals("MAKER", ignoreCase = true) &&
            run.approvalState != ApprovalStateValues.APPROVED &&
            run.approvalState != ApprovalStateValues.RELEASED
        ) {
            saveMrpRun(run.copy(approvalState = ApprovalStateValues.PENDING_APPROVAL), existingId)
            showMessage("MRP Run ${run.mrpNo} submitted to Approvals Inbox. Switch to Approver to release.")
            return
        }
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "Planner" } ?: "Planner"
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val todayIso = GvplSalesCatalog.todayIso()
            val todayDmy = todayStr()
            val comp = companyInfo.value
            val workingPoDocs = allPurchaseDocs.value.toMutableList()
            val workingPrcs = allPrcs.value.toMutableList()
            val prNos = run.releasedPrNos.toMutableList()
            val prcNos = run.releasedPrcNos.toMutableList()
            var skippedCount = 0

            val poCandidates = run.plannedLines.filter { it.segregation == "PO" && it.netShortageQty > 0.0 && it.releasedDocNo.isBlank() }
            val prByLineId = mutableMapOf<String, String>()
            poCandidates.groupBy { it.salesOrderRef.ifBlank { "CONSOLIDATED" } }.forEach { (soKey, group) ->
                val indentNo = GvplPurchaseCatalog.nextPurchaseDocNo(workingPoDocs, "INDENT", fy)
                val lineItems = group.mapIndexed { idx, ln ->
                    val matched = items.value.firstOrNull { it.itemName.trim().equals(ln.itemName.trim(), ignoreCase = true) }
                    PurchaseLineItem(
                        id = "ln_${idx + 1}",
                        itemType = when (matched?.itemType) {
                            "SEMI_FINISH" -> "Semi Finish"
                            "CONSUMABLE" -> "Consumable"
                            "PACKING_MATERIAL" -> "Packing Material"
                            else -> "Raw Material"
                        },
                        itemName = ln.itemName,
                        hsnCode = matched?.hsnCode.orEmpty(),
                        materialGrade = matched?.materialGrade.orEmpty(),
                        uom = ln.uom.ifBlank { matched?.uom ?: "NOS" },
                        qty = StoreCatalog.round3(ln.netShortageQty),
                        receiveQty = 0.0,
                        rate = GvplPurchaseCatalog.round2(if (ln.unitCost > 0.0) ln.unitCost else (matched?.price ?: 0.0)),
                        discountPercent = 0.0,
                        gstPercent = matched?.gstPercent ?: 18.0,
                        deliveryDate = ln.requiredDate.ifBlank { todayIso },
                        remark = "MRP ${run.mrpNo} | Start: ${ln.plannedStartDate}"
                    )
                }
                val totals = GvplPurchaseCatalog.calculatePurchaseTotals(lineItems, false, 0.0, 0.0)
                val termsText = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
                    "Auto-released from Backward MRP Run ${run.mrpNo} (SO: $soKey).",
                    PurchaseGovernanceMeta(
                        salesOrderRef = if (soKey == "CONSOLIDATED") "" else soKey,
                        mrpRef = run.mrpNo,
                        preDispatchMtcRequired = true,
                        approvalState = ApprovalStateValues.APPROVED,
                        approvedBy = actor,
                        approvedAt = nowDisplayStamp()
                    )
                )
                val poRec = PurchaseDocRecord(
                    docType = "INDENT",
                    docNo = indentNo,
                    docDate = todayIso,
                    deliveryDate = group.firstOrNull()?.requiredDate.orEmpty().ifBlank { todayIso },
                    partyName = "MRP AUTO INDENT",
                    refNo = if (soKey == "CONSOLIDATED") run.mrpNo else soKey,
                    refDate = todayIso,
                    indentRefNo = indentNo,
                    deliveryAddress = comp.deliveryAddress.ifBlank { comp.address },
                    deliveryPincode = comp.deliveryPincode.ifBlank { comp.pincode },
                    itemName = GvplPurchaseCatalog.summarizeLineItemName(lineItems),
                    uom = lineItems.firstOrNull()?.uom ?: "NOS",
                    orderQty = totals.totalQty,
                    pendingQty = totals.totalQty,
                    rate = lineItems.firstOrNull()?.rate ?: 0.0,
                    discount = totals.discountTotal,
                    cgstPercent = totals.effectiveCgstPercent,
                    sgstPercent = totals.effectiveSgstPercent,
                    igstPercent = totals.effectiveIgstPercent,
                    roundOff = totals.roundOff,
                    subTotal = totals.subTotal,
                    netAmount = totals.netAmount,
                    leadTimeDays = group.firstOrNull()?.leadTimeDays ?: 7,
                    moq = 1.0,
                    feasible = "YES",
                    termsText = termsText,
                    status = "PENDING",
                    lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(lineItems),
                    remark = "MRP Release ${run.mrpNo} | ${group.size} items",
                    createdByName = actor,
                    updatedByName = actor
                )
                val saved = repository.saveDocument("purchase_orders", null, { u, m -> poRec.toCreateMap(u, m) }, emptyMap())
                if (saved.isSuccess) {
                    workingPoDocs.add(0, poRec.copy(id = saved.getOrNull().orEmpty()))
                    prNos += indentNo
                    group.forEach { ln -> prByLineId[ln.id] = indentNo }
                }
            }

            val mfgCandidates = run.plannedLines.filter { it.segregation == "MFG" && it.netShortageQty > 0.0 && it.releasedDocNo.isBlank() }
            val prcByLineId = mutableMapOf<String, String>()
            mfgCandidates.forEach { ln ->
                val dup = workingPrcs.any { p ->
                    p.status != "SHORT_CLOSED" &&
                        p.productName.trim().equals(ln.itemName.trim(), ignoreCase = true) &&
                        ln.salesOrderRef.isNotBlank() &&
                        p.soNo.trim().equals(ln.salesOrderRef.trim(), ignoreCase = true)
                }
                if (dup) {
                    skippedCount++
                    return@forEach
                }
                val matched = items.value.firstOrNull { it.itemName.trim().equals(ln.itemName.trim(), ignoreCase = true) }
                val prcNo = ProductionCatalog.nextPrcNumber(workingPrcs, fy)
                val draft = PrcRecord(
                    prcNo = prcNo,
                    prcDate = todayDmy,
                    targetDate = ln.requiredDate.ifBlank { todayDmy },
                    customerName = ln.customerName.ifBlank { "GVPL Stock Order" },
                    soNo = ln.salesOrderRef,
                    productName = ln.itemName,
                    valveCategory = if (matched?.category?.contains("cast", ignoreCase = true) == true) "CAST" else "FORGED",
                    mfgRoute = if (ln.executionType == "SUBCONTRACT") "SUBCONTRACT" else "IN_HOUSE",
                    prcType = if (ln.demandCategory == "DEPENDENT") "SUB_ASSEMBLY" else "STANDARD",
                    batchNo = "B-$prcNo",
                    qty = StoreCatalog.round3(ln.netShortageQty),
                    currentStage = "Cutting",
                    status = "PLANNING",
                    revisionNo = "R0",
                    instruction = "MRP ${run.mrpNo} | Planned Start: ${ln.plannedStartDate}",
                    remark = "Auto-released from MRP ${run.mrpNo}",
                    orderValue = GvplPurchaseCatalog.round2(ln.estTotalCost)
                )
                val mats = ProductionCatalog.buildDefaultPrcMaterials(draft, items.value, bomDefinitions.value)
                val steps = ProductionCatalog.buildDefaultPrcRoute(draft, items.value, bomDefinitions.value, configMasters.value)
                val finalPrc = draft.copy(
                    currentStage = steps.firstOrNull()?.processName?.ifBlank { "Cutting" } ?: "Cutting",
                    requiredMaterialsJson = ProductionCatalog.serializePrcRequiredMaterials(mats),
                    processRouteJson = ProductionCatalog.serializePrcProcessRoute(steps)
                )
                val saved = repository.saveDocument("prcs", null, { u, m -> finalPrc.toCreateMap(u, m) }, emptyMap())
                if (saved.isSuccess) {
                    workingPrcs.add(0, finalPrc.copy(id = saved.getOrNull().orEmpty()))
                    prcNos += prcNo
                    prcByLineId[ln.id] = prcNo
                }
            }

            val updatedRun = run.copy(
                approvalState = ApprovalStateValues.RELEASED,
                approvedBy = run.approvedBy.ifBlank { actor },
                approvedAt = run.approvedAt.ifBlank { nowDisplayStamp() },
                released = true,
                releasedPrNos = prNos.distinct(),
                releasedPrcNos = prcNos.distinct(),
                plannedLines = run.plannedLines.map { ln ->
                    val rel = prByLineId[ln.id] ?: prcByLineId[ln.id] ?: ln.releasedDocNo
                    ln.copy(releasedDocNo = rel)
                }
            )
            val rec = MrpAndBomTreeEngine.serializeMrpRunToBomRecord(updatedRun)
            val updates = mapOf(
                "parentItemId" to rec.parentItemId,
                "parentItemCode" to rec.parentItemCode,
                "parentItemName" to rec.parentItemName,
                "drawingNo" to rec.drawingNo,
                "drawingRev" to rec.drawingRev,
                "revisionDate" to rec.revisionDate,
                "bomLinesJson" to rec.bomLinesJson,
                "workbenchJson" to rec.workbenchJson,
                "totalEstCost" to rec.totalEstCost,
                "status" to rec.status,
                "remark" to rec.remark
            )
            repository.saveDocument("bom_definitions", existingId?.ifBlank { null }, { u, m -> rec.toCreateMap(u, m) }, updates)
            showMessage("Released MRP ${run.mrpNo}: ${prNos.size} Indent(s), ${prcNos.size} PRC(s)${if (skippedCount > 0) ", $skippedCount skipped" else ""}.")
            onResult?.invoke(prNos.distinct(), prcNos.distinct(), skippedCount)
        }
    }

    fun createBulkPurchaseFromMrp(
        mode: String, // "PR" | "PO"
        rows: List<ProductionCatalog.MrpForecastRow>,
        supplierName: String = "",
        customQtys: Map<String, Double> = emptyMap(),
        onCreated: ((String) -> Unit)? = null
    ) {
        if (!requireModuleAction("Production", 'W')) return
        val eligible = rows.filter { r ->
            val q = customQtys[r.itemName] ?: r.netShortage
            q > 0.0 && r.itemType != "FINISH_GOODS"
        }
        if (eligible.isEmpty()) {
            showMessage("No eligible shortage lines selected for Bulk Purchase.")
            return
        }
        val actor = _session.value.member?.displayName?.ifBlank { "Planner" } ?: "Planner"
        val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
        val todayIso = GvplSalesCatalog.todayIso()
        val isPo = mode.equals("PO", ignoreCase = true)
        val docType = if (isPo) "PO" else "INDENT"
        val docNo = GvplPurchaseCatalog.nextPurchaseDocNo(allPurchaseDocs.value, docType, fy)
        val party = if (isPo) parties.value.firstOrNull { it.companyName.trim().equals(supplierName.trim(), ignoreCase = true) } else null
        val comp = companyInfo.value
        val isInter = if (party != null) GvplPurchaseCatalog.isInterstateTransaction(comp.gstin, party.gstin) else false

        val lineItems = eligible.mapIndexed { idx, row ->
            val matched = items.value.firstOrNull { it.itemName.trim().equals(row.itemName.trim(), ignoreCase = true) }
            val qty = StoreCatalog.round3(customQtys[row.itemName] ?: row.netShortage)
            PurchaseLineItem(
                id = "ln_${idx + 1}",
                itemType = when (matched?.itemType) {
                    "SEMI_FINISH" -> "Semi Finish"
                    "CONSUMABLE" -> "Consumable"
                    "PACKING_MATERIAL" -> "Packing Material"
                    else -> "Raw Material"
                },
                itemName = row.itemName,
                hsnCode = row.hsnCode.ifBlank { matched?.hsnCode.orEmpty() },
                materialGrade = row.materialGrade.ifBlank { matched?.materialGrade.orEmpty() },
                uom = row.uom.ifBlank { matched?.uom ?: "NOS" },
                qty = qty,
                receiveQty = 0.0,
                rate = GvplPurchaseCatalog.round2(if (row.price > 0.0) row.price else (matched?.price ?: 0.0)),
                discountPercent = 0.0,
                gstPercent = matched?.gstPercent ?: 18.0,
                deliveryDate = todayIso,
                remark = "Bulk MRP $mode"
            )
        }
        val totals = GvplPurchaseCatalog.calculatePurchaseTotals(lineItems, isInter, 0.0, 0.0)
        val cfg = appSettings.value
        val approval = EnterpriseUpgradeEngine.resolveTransactionApproval(
            strictMakerCheckerEnabled = cfg.strictMakerCheckerEnabled,
            operatorMode = cfg.activeOperatorMode,
            actorName = actor,
            nowStamp = nowDisplayStamp(),
            highValueRequiresApproval = isPo && totals.netAmount > 50000.0
        )
        val soRefs = eligible.flatMap { it.demandBreakdown.map { d -> d.refDoc } }.filter { it.isNotBlank() }.distinct().take(5).joinToString(", ")
        val termsText = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
            "Bulk ${if (isPo) "Purchase Order" else "Purchase Indent"} created from MRP shortage matrix (${eligible.size} items).",
            PurchaseGovernanceMeta(
                salesOrderRef = soRefs,
                mrpRef = "MRP_BULK",
                preDispatchMtcRequired = true,
                approvalState = approval.approvalState,
                approvedBy = approval.approvedBy,
                approvedAt = approval.approvedAt
            )
        )
        val status = if (isPo && approval.approvalState == ApprovalStateValues.APPROVED) "APPROVED" else "PENDING"
        savePurchaseDoc(
            PurchaseDocRecord(
                docType = docType,
                docNo = docNo,
                docDate = todayIso,
                deliveryDate = todayIso,
                partyName = if (isPo) (party?.companyName ?: supplierName.ifBlank { "APPROVED VENDOR" }) else "MRP AUTO INDENT",
                gstin = party?.gstin.orEmpty(),
                refNo = soRefs.ifBlank { "MRP_BULK" },
                refDate = todayIso,
                indentRefNo = if (!isPo) docNo else "",
                deliveryAddress = comp.deliveryAddress.ifBlank { comp.address },
                deliveryPincode = comp.deliveryPincode.ifBlank { comp.pincode },
                itemName = GvplPurchaseCatalog.summarizeLineItemName(lineItems),
                uom = lineItems.firstOrNull()?.uom ?: "NOS",
                orderQty = totals.totalQty,
                pendingQty = totals.totalQty,
                rate = lineItems.firstOrNull()?.rate ?: 0.0,
                discount = totals.discountTotal,
                cgstPercent = totals.effectiveCgstPercent,
                sgstPercent = totals.effectiveSgstPercent,
                igstPercent = totals.effectiveIgstPercent,
                roundOff = totals.roundOff,
                subTotal = totals.subTotal,
                netAmount = totals.netAmount,
                leadTimeDays = 7,
                moq = 1.0,
                feasible = "YES",
                termsText = termsText,
                status = status,
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(lineItems),
                remark = "Bulk MRP $mode (${eligible.size} items)",
                createdByName = actor,
                updatedByName = actor
            )
        )
        onCreated?.invoke(docNo)
    }

    fun approveInboxItem(item: ApprovalInboxItem, reason: String = "") {
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "Approver" } ?: "Approver"
            val stamp = nowDisplayStamp()
            val todayIso = GvplSalesCatalog.todayIso()
            when (item.category) {
                "SALES_ORDER" -> {
                    val so = allSalesDocs.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                    val nextTerms = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                        so.termsAndConditions,
                        meta.copy(approvalState = ApprovalStateValues.APPROVED, approvedBy = actor, approvedAt = stamp, rejectedReason = "")
                    )
                    repository.updateFields("sales_docs", so.id, mapOf("status" to "APPROVED", "approvedBy" to actor, "approvedDate" to todayIso, "termsAndConditions" to nextTerms, "updatedByName" to actor))
                }
                "MRP_RUN" -> {
                    val mrp = bomDefinitions.value.firstOrNull { it.id == item.id } ?: return@launch
                    val nextWb = runCatching {
                        JSONObject(mrp.workbenchJson.ifBlank { "{}" }).apply {
                            put("approvalState", ApprovalStateValues.APPROVED)
                            put("approvedBy", actor)
                            put("approvedAt", stamp)
                        }.toString()
                    }.getOrDefault(mrp.workbenchJson)
                    repository.updateFields("bom_definitions", mrp.id, mapOf("status" to "ACTIVE", "workbenchJson" to nextWb, "remark" to "Approved by $actor${if (reason.isNotBlank()) ": $reason" else ""}".take(390)))
                }
                "PURCHASE" -> {
                    val po = allPurchaseDocs.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parsePurchaseGovernanceMeta(po)
                    val nextTerms = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
                        po.termsText,
                        meta.copy(approvalState = ApprovalStateValues.APPROVED, approvedBy = actor, approvedAt = stamp, rejectedReason = "")
                    )
                    repository.updateFields("purchase_orders", po.id, mapOf("status" to "APPROVED", "termsText" to nextTerms, "updatedByName" to actor))
                }
                "MR_MIV", "GRN_IQC" -> {
                    val txn = allStoreTxns.value.firstOrNull { it.id == item.id }
                    if (txn != null) {
                        val wh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(txn)
                        val isGrn = txn.txnType == "GRN"
                        val nextBucket = if (isGrn) {
                            if (wh.grnScNo.isNotBlank()) WarehouseBucket.SFG else WarehouseBucket.RAW
                        } else wh.warehouseBucket
                        val nextLine = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                            txn.lineItemsText,
                            wh.copy(warehouseBucket = nextBucket, approvalState = ApprovalStateValues.APPROVED, approvedBy = actor, approvedAt = stamp, rejectedReason = "")
                        )
                        val nextStatus = if (isGrn) "COMPLETED" else "ISSUED"
                        val nextAccepted = if (isGrn) (if (txn.acceptedQty > 0.0) txn.acceptedQty else txn.qty) else txn.acceptedQty
                        val patch = mutableMapOf<String, Any>(
                            "status" to nextStatus,
                            "location" to nextBucket.id,
                            "lineItemsText" to nextLine
                        )
                        if (isGrn) patch["acceptedQty"] = nextAccepted
                        repository.updateFields("store_transactions", txn.id, patch)
                        val updatedTxn = txn.copy(
                            status = nextStatus,
                            location = nextBucket.id,
                            acceptedQty = nextAccepted,
                            lineItemsText = nextLine
                        )
                        val nextTxns = upsertOptimistic(allStoreTxns.value, txn.id, updatedTxn) { it.id }
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxns,
                            reconcileStockItemNames = extractAffectedItemsFromStoreTxn(updatedTxn)
                        )
                    } else if (item.category == "GRN_IQC") {
                        val qc = allQcRecords.value.firstOrNull { it.id == item.id } ?: return@launch
                        val nextDetails = runCatching {
                            JSONObject(qc.detailsJson.ifBlank { "{}" }).apply {
                                put("approvalState", ApprovalStateValues.APPROVED)
                                put("approvedBy", actor)
                                put("approvedAt", stamp)
                            }.toString()
                        }.getOrDefault(qc.detailsJson)
                        val nextAccepted = if (qc.acceptedQty > 0.0) qc.acceptedQty else qc.inspectedQty
                        repository.updateFields(
                            "qc_records",
                            qc.id,
                            mapOf(
                                "result" to "PASS",
                                "subStatus" to ApprovalStateValues.APPROVED,
                                "decision" to "ACCEPT",
                                "acceptedQty" to nextAccepted,
                                "detailsJson" to nextDetails
                            )
                        )
                        val updatedQc = qc.copy(
                            result = "PASS",
                            subStatus = ApprovalStateValues.APPROVED,
                            decision = "ACCEPT",
                            acceptedQty = nextAccepted,
                            detailsJson = nextDetails
                        )
                        val nextQcs = upsertOptimistic(allQcRecords.value, qc.id, updatedQc) { it.id }
                        val affected = setOfNotNull(qc.productName.trim().lowercase().takeIf { it.isNotBlank() })
                        syncItemOperationalCounters(qcRecordsOverride = nextQcs, reconcileStockItemNames = affected)
                    }
                }
                "SUBCONTRACT" -> {
                    val ch = allOutsourceChallans.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parseOutsourceScoMeta(ch)
                    val nextRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(ch.remark, meta.copy(approvalState = ApprovalStateValues.APPROVED))
                    repository.updateFields("outsource_challans", ch.id, mapOf("remark" to nextRemark))
                }
                "QC_SERIAL" -> {
                    val qc = allQcRecords.value.firstOrNull { it.id == item.id } ?: return@launch
                    val qDetails = runCatching { JSONObject(qc.detailsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
                    val serialIdHint = qDetails.optString("serialId").trim()
                    val serialNoHint = qDetails.optString("serialNo").ifBlank { qc.batchNo }.ifBlank { qc.refDocNo }.trim()
                    val linkedSerial = allValveSerials.value.firstOrNull {
                        (serialIdHint.isNotBlank() && it.id == serialIdHint) ||
                            (serialNoHint.isNotBlank() && it.serialNo.equals(serialNoHint, ignoreCase = true))
                    }
                    val resolved = SerialSf7AndTraceEngine.resolveSf7QcApprovalUpdate(qc, linkedSerial, actor, stamp, reason)
                    repository.updateFields(
                        "qc_records",
                        qc.id,
                        mapOf(
                            "result" to resolved.qcPatch.result,
                            "acceptedQty" to resolved.qcPatch.acceptedQty,
                            "rejectedQty" to resolved.qcPatch.rejectedQty,
                            "decision" to resolved.qcPatch.decision,
                            "subStatus" to resolved.qcPatch.subStatus,
                            "detailsJson" to resolved.qcPatch.detailsJson,
                            "remarks" to resolved.qcPatch.remarks
                        )
                    )
                    if (linkedSerial != null && resolved.serialPatch != null) {
                        val sp = resolved.serialPatch
                        repository.updateFields(
                            "valve_serials",
                            linkedSerial.id,
                            mapOf(
                                "hydroResult" to sp.hydroResult,
                                "ndtStatus" to sp.ndtStatus,
                                "finalResult" to sp.finalResult,
                                "packingNo" to sp.packingNo,
                                "inspectorName" to sp.inspectorName,
                                "remark" to sp.remark
                            )
                        )
                    }
                    val updatedQc = qc.copy(
                        result = resolved.qcPatch.result,
                        acceptedQty = resolved.qcPatch.acceptedQty,
                        rejectedQty = resolved.qcPatch.rejectedQty,
                        decision = resolved.qcPatch.decision,
                        subStatus = resolved.qcPatch.subStatus,
                        detailsJson = resolved.qcPatch.detailsJson,
                        remarks = resolved.qcPatch.remarks
                    )
                    val nextQcs = upsertOptimistic(allQcRecords.value, qc.id, updatedQc) { it.id }
                    val affected = setOfNotNull(qc.productName.trim().lowercase().takeIf { it.isNotBlank() })
                    syncItemOperationalCounters(qcRecordsOverride = nextQcs, reconcileStockItemNames = affected)
                }
                "SALES_INVOICE" -> {
                    val inv = allFinanceVouchers.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(inv)
                    val nextCrates = EnterpriseUpgradeEngine.mergeInvoiceGovernanceMeta(
                        inv.packingCratesJson,
                        meta.copy(approvalState = ApprovalStateValues.APPROVED, approvedBy = actor, approvedAt = stamp, rejectedReason = "")
                    )
                    val safeStatus = if (inv.status in setOf("UNPAID", "PARTIAL", "PAID", "CANCELLED")) inv.status else "UNPAID"
                    repository.updateFields("finance_vouchers", inv.id, mapOf("status" to safeStatus, "packingCratesJson" to nextCrates))
                }
            }
            showMessage("Approved ${item.docNo}.")
        }
    }

    fun rejectInboxItem(item: ApprovalInboxItem, reason: String) {
        viewModelScope.launch {
            val cleanReason = reason.trim().ifBlank { "Rejected by Approver" }
            val actor = _session.value.member?.displayName?.ifBlank { "Approver" } ?: "Approver"
            val stamp = nowDisplayStamp()
            when (item.category) {
                "SALES_ORDER" -> {
                    val so = allSalesDocs.value.firstOrNull { it.id == item.id } ?: return@launch
                    val cancelPlan = ValveSerialCounterEngine.planExistingSoSerialDelta(
                        soNo = so.docNo,
                        lines = emptyList(),
                        existingSerials = allValveSerials.value,
                        isCancellingOrReversing = true,
                        statusTag = "CANCELLED",
                        reason = "SO ${so.docNo} rejected: $cleanReason",
                        activePrcRemarks = allPrcs.value
                            .filter { !it.status.equals("CANCELLED", ignoreCase = true) }
                            .map { "${it.soNo} ${it.prcNo} ${it.remark}" }
                    )
                    if (cancelPlan.blockedSerials.isNotEmpty()) {
                        val preview = cancelPlan.blockedSerials.take(3).joinToString(", ") { "${it.serialNo} (${it.reason})" }
                        showMessage("Cannot reject ${so.docNo}: serial(s) already linked downstream ($preview).")
                        return@launch
                    }
                    val meta = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                    val nextTerms = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                        so.termsAndConditions,
                        meta.copy(approvalState = ApprovalStateValues.REJECTED, approvedBy = actor, approvedAt = stamp, rejectedReason = cleanReason)
                    )
                    repository.updateFields("sales_docs", so.id, mapOf("status" to "CANCELLED", "termsAndConditions" to nextTerms, "remark" to "Rejected: $cleanReason".take(390)))
                    cancelPlan.serialsToVoid.forEach { vs ->
                        repository.updateFields("valve_serials", vs.id, mapOf("remark" to vs.nextRemark))
                    }
                    if (cancelPlan.serialsToVoid.isNotEmpty()) {
                        repository.recordAuditLog(
                            module = "Sales",
                            action = "UPDATE",
                            docRef = so.docNo,
                            summary = "Rejected SO ${so.docNo} • ${cancelPlan.serialsToVoid.size} valve serial(s) marked CANCELLED"
                        )
                    }
                }
                "MRP_RUN" -> {
                    val mrp = bomDefinitions.value.firstOrNull { it.id == item.id } ?: return@launch
                    val nextWb = runCatching {
                        JSONObject(mrp.workbenchJson.ifBlank { "{}" }).apply {
                            put("approvalState", ApprovalStateValues.REJECTED)
                            put("approvedBy", actor)
                            put("approvedAt", stamp)
                            put("rejectedReason", cleanReason)
                        }.toString()
                    }.getOrDefault(mrp.workbenchJson)
                    repository.updateFields("bom_definitions", mrp.id, mapOf("status" to "OBSOLETE", "workbenchJson" to nextWb, "remark" to "Rejected: $cleanReason".take(390)))
                }
                "PURCHASE" -> {
                    val po = allPurchaseDocs.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parsePurchaseGovernanceMeta(po)
                    val nextTerms = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
                        po.termsText,
                        meta.copy(approvalState = ApprovalStateValues.REJECTED, approvedBy = actor, approvedAt = stamp, rejectedReason = cleanReason)
                    )
                    repository.updateFields("purchase_orders", po.id, mapOf("status" to "REJECTED", "termsText" to nextTerms, "updatedByName" to actor, "remark" to "Rejected: $cleanReason".take(390)))
                }
                "MR_MIV", "GRN_IQC" -> {
                    val txn = allStoreTxns.value.firstOrNull { it.id == item.id }
                    if (txn != null) {
                        val wh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(txn)
                        val isGrn = txn.txnType == "GRN"
                        val nextBucket = if (isGrn) WarehouseBucket.REJECTION else WarehouseBucket.RAW
                        val nextLine = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                            txn.lineItemsText,
                            wh.copy(warehouseBucket = nextBucket, approvalState = ApprovalStateValues.REJECTED, approvedBy = actor, approvedAt = stamp, rejectedReason = cleanReason)
                        )
                        val nextRemark = "Rejected: $cleanReason".take(390)
                        val patch = mutableMapOf<String, Any>(
                            "status" to "REJECTED",
                            "location" to nextBucket.id,
                            "lineItemsText" to nextLine,
                            "remark" to nextRemark
                        )
                        val nextRejQty = if (isGrn) txn.qty else txn.rejectedQty
                        val nextAccQty = if (isGrn) 0.0 else txn.acceptedQty
                        if (isGrn) {
                            patch["rejectedQty"] = nextRejQty
                            patch["acceptedQty"] = 0.0
                        }
                        repository.updateFields("store_transactions", txn.id, patch)
                        val updatedTxn = txn.copy(
                            status = "REJECTED",
                            location = nextBucket.id,
                            rejectedQty = nextRejQty,
                            acceptedQty = nextAccQty,
                            lineItemsText = nextLine,
                            remark = nextRemark
                        )
                        val nextTxns = upsertOptimistic(allStoreTxns.value, txn.id, updatedTxn) { it.id }
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxns,
                            reconcileStockItemNames = extractAffectedItemsFromStoreTxn(updatedTxn)
                        )
                    } else if (item.category == "GRN_IQC") {
                        val qc = allQcRecords.value.firstOrNull { it.id == item.id } ?: return@launch
                        val nextDetails = runCatching {
                            JSONObject(qc.detailsJson.ifBlank { "{}" }).apply {
                                put("approvalState", ApprovalStateValues.REJECTED)
                                put("rejectedReason", cleanReason)
                            }.toString()
                        }.getOrDefault(qc.detailsJson)
                        val nextRemarks = "Rejected: $cleanReason".take(400)
                        repository.updateFields(
                            "qc_records",
                            qc.id,
                            mapOf(
                                "result" to "FAIL",
                                "subStatus" to ApprovalStateValues.REJECTED,
                                "decision" to "REJECT",
                                "acceptedQty" to 0.0,
                                "rejectedQty" to qc.inspectedQty,
                                "detailsJson" to nextDetails,
                                "remarks" to nextRemarks
                            )
                        )
                        val updatedQc = qc.copy(
                            result = "FAIL",
                            subStatus = ApprovalStateValues.REJECTED,
                            decision = "REJECT",
                            acceptedQty = 0.0,
                            rejectedQty = qc.inspectedQty,
                            detailsJson = nextDetails,
                            remarks = nextRemarks
                        )
                        val nextQcs = upsertOptimistic(allQcRecords.value, qc.id, updatedQc) { it.id }
                        var nextTxnsOverride: List<StoreTxnRecord>? = null
                        val affected = mutableSetOf<String>()
                        qc.productName.trim().lowercase().takeIf { it.isNotBlank() }?.let { affected += it }
                        if (qc.refDocNo.isNotBlank()) {
                            val linkedGrn = allStoreTxns.value.firstOrNull { t ->
                                t.txnType == "GRN" &&
                                    (t.docNo.equals(qc.refDocNo, true) ||
                                        EnterpriseUpgradeEngine.parseStoreWarehouseMeta(t).grnScNo.equals(qc.refDocNo, true)) &&
                                    (t.status == "PENDING" ||
                                        EnterpriseUpgradeEngine.parseStoreWarehouseMeta(t).warehouseBucket == WarehouseBucket.QUARANTINE)
                            }
                            if (linkedGrn != null) {
                                val grnWh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(linkedGrn)
                                val nextGrnLine = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                                    linkedGrn.lineItemsText,
                                    grnWh.copy(warehouseBucket = WarehouseBucket.REJECTION, approvalState = ApprovalStateValues.REJECTED, approvedBy = actor, approvedAt = stamp, rejectedReason = cleanReason)
                                )
                                repository.updateFields(
                                    "store_transactions",
                                    linkedGrn.id,
                                    mapOf(
                                        "status" to "REJECTED",
                                        "location" to WarehouseBucket.REJECTION.id,
                                        "rejectedQty" to linkedGrn.qty,
                                        "acceptedQty" to 0.0,
                                        "lineItemsText" to nextGrnLine,
                                        "remark" to nextRemarks
                                    )
                                )
                                val updatedGrn = linkedGrn.copy(
                                    status = "REJECTED",
                                    location = WarehouseBucket.REJECTION.id,
                                    rejectedQty = linkedGrn.qty,
                                    acceptedQty = 0.0,
                                    lineItemsText = nextGrnLine,
                                    remark = nextRemarks
                                )
                                nextTxnsOverride = upsertOptimistic(allStoreTxns.value, linkedGrn.id, updatedGrn) { it.id }
                                affected += extractAffectedItemsFromStoreTxn(updatedGrn)
                            }
                        }
                        syncItemOperationalCounters(
                            storeTxnsOverride = nextTxnsOverride,
                            qcRecordsOverride = nextQcs,
                            reconcileStockItemNames = affected
                        )
                    }
                }
                "SUBCONTRACT" -> {
                    val ch = allOutsourceChallans.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parseOutsourceScoMeta(ch)
                    val nextRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta("Rejected: $cleanReason", meta.copy(approvalState = ApprovalStateValues.REJECTED))
                    repository.updateFields("outsource_challans", ch.id, mapOf("remark" to nextRemark))
                }
                "QC_SERIAL" -> {
                    val qc = allQcRecords.value.firstOrNull { it.id == item.id } ?: return@launch
                    val qDetails = runCatching { JSONObject(qc.detailsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
                    val serialIdHint = qDetails.optString("serialId").trim()
                    val serialNoHint = qDetails.optString("serialNo").ifBlank { qc.batchNo }.ifBlank { qc.refDocNo }.trim()
                    val linkedSerial = allValveSerials.value.firstOrNull {
                        (serialIdHint.isNotBlank() && it.id == serialIdHint) ||
                            (serialNoHint.isNotBlank() && it.serialNo.equals(serialNoHint, ignoreCase = true))
                    }
                    val resolved = SerialSf7AndTraceEngine.resolveSf7QcRejectionUpdate(qc, linkedSerial, actor, stamp, cleanReason)
                    repository.updateFields(
                        "qc_records",
                        qc.id,
                        mapOf(
                            "result" to resolved.qcPatch.result,
                            "acceptedQty" to resolved.qcPatch.acceptedQty,
                            "rejectedQty" to resolved.qcPatch.rejectedQty,
                            "decision" to resolved.qcPatch.decision,
                            "subStatus" to resolved.qcPatch.subStatus,
                            "detailsJson" to resolved.qcPatch.detailsJson,
                            "remarks" to resolved.qcPatch.remarks
                        )
                    )
                    if (linkedSerial != null && resolved.serialPatch != null) {
                        val sp = resolved.serialPatch
                        repository.updateFields(
                            "valve_serials",
                            linkedSerial.id,
                            mapOf(
                                "hydroResult" to sp.hydroResult,
                                "ndtStatus" to sp.ndtStatus,
                                "finalResult" to sp.finalResult,
                                "packingNo" to sp.packingNo,
                                "inspectorName" to sp.inspectorName,
                                "remark" to sp.remark
                            )
                        )
                    }
                    val updatedQc = qc.copy(
                        result = resolved.qcPatch.result,
                        acceptedQty = resolved.qcPatch.acceptedQty,
                        rejectedQty = resolved.qcPatch.rejectedQty,
                        decision = resolved.qcPatch.decision,
                        subStatus = resolved.qcPatch.subStatus,
                        detailsJson = resolved.qcPatch.detailsJson,
                        remarks = resolved.qcPatch.remarks
                    )
                    val nextQcs = upsertOptimistic(allQcRecords.value, qc.id, updatedQc) { it.id }
                    val affected = setOfNotNull(qc.productName.trim().lowercase().takeIf { it.isNotBlank() })
                    syncItemOperationalCounters(qcRecordsOverride = nextQcs, reconcileStockItemNames = affected)
                }
                "SALES_INVOICE" -> {
                    val inv = allFinanceVouchers.value.firstOrNull { it.id == item.id } ?: return@launch
                    val meta = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(inv)
                    val nextCrates = EnterpriseUpgradeEngine.mergeInvoiceGovernanceMeta(
                        inv.packingCratesJson,
                        meta.copy(approvalState = ApprovalStateValues.REJECTED, approvedBy = actor, approvedAt = stamp, rejectedReason = cleanReason)
                    )
                    repository.updateFields("finance_vouchers", inv.id, mapOf("status" to "CANCELLED", "packingCratesJson" to nextCrates))
                }
            }
            showMessage("Rejected ${item.docNo}.")
        }
    }

    fun completeGrnScOffset(
        challan: OutsourceChallanRecord,
        grnScNo: String,
        dcNo: String,
        lotHeatNo: String,
        inwardDate: String,
        processedQty: Double,
        unprocessedQty: Double,
        declaredScrapQty: Double,
        cutSampleQty: Double,
        holdInQuarantine: Boolean,
        remark: String,
        unprocessedStdQty: Double = 0.0
    ) {
        if (!requireModuleAction("Production", 'W')) return
        val already = challan.okQty + challan.rejQty + challan.wpReturnQty
        val eval = SerialSf7AndTraceEngine.evaluateGrnScOffset(
            sentQty = challan.challanQty,
            alreadyReceivedQty = already,
            processedQty = processedQty,
            unprocessedQty = unprocessedQty,
            declaredScrapQty = declaredScrapQty,
            cutSampleQty = cutSampleQty,
            unprocessedStdQty = unprocessedStdQty
        )
        if (!eval.ok) {
            showMessage(eval.errorMessage)
            return
        }
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "GVPL Store" } ?: "GVPL Store"
            val cfg = appSettings.value
            val appr = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = cfg.strictMakerCheckerEnabled,
                operatorMode = cfg.activeOperatorMode,
                actorName = actor,
                nowStamp = nowDisplayStamp()
            )
            val scoMeta = EnterpriseUpgradeEngine.parseOutsourceScoMeta(challan)
            val matchedItem = items.value.firstOrNull { it.itemName.trim().equals(challan.productName.trim(), ignoreCase = true) }
            val effectiveBucket = if (holdInQuarantine) WarehouseBucket.QUARANTINE else WarehouseBucket.SFG
            val whMeta = StoreWarehouseMeta(
                warehouseBucket = effectiveBucket,
                receiverType = "SUBCONTRACTOR",
                salesOrderRef = scoMeta.salesOrderRef,
                mrpRef = scoMeta.mrpRef,
                scoNo = scoMeta.scoNo.ifBlank { challan.challanNo },
                dcNo = dcNo.trim().ifBlank { challan.challanNo },
                grnScNo = grnScNo.trim(),
                approvalState = appr.approvalState,
                approvedBy = appr.approvedBy,
                approvedAt = appr.approvedAt,
                processedQty = processedQty,
                unprocessedQty = unprocessedQty,
                declaredScrapQty = declaredScrapQty,
                cutSampleQty = cutSampleQty,
                unprocessedStdQty = unprocessedStdQty
            )
            val baseLineText = StoreCatalog.serializeStoreLineItems(
                listOf(
                    StoreLineItem(
                        id = "grnsc_1",
                        itemName = challan.productName,
                        itemCategory = matchedItem?.itemType ?: "SEMI_FINISH",
                        uom = matchedItem?.uom ?: "NOS",
                        poNo = whMeta.scoNo,
                        location = if (holdInQuarantine) "IQC Hold Bay" else "SFG Store",
                        rack = "GRN-SC",
                        heatBatchNo = lotHeatNo.trim().ifBlank { challan.batchNo },
                        qty = eval.totalAccountedQty,
                        price = if (challan.materialPrice > 0.0) challan.materialPrice else (matchedItem?.price ?: 0.0),
                        remark = "SCO ${whMeta.scoNo} | Proc:$processedQty Unproc:$unprocessedQty Scrap:$declaredScrapQty Sample:$cutSampleQty Std:$unprocessedStdQty"
                    )
                )
            )
            val lineItemsWithWh = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(baseLineText, whMeta)
            val effDate = inwardDate.trim().ifBlank { todayStr() }
            val grnRec = StoreTxnRecord(
                txnType = "GRN",
                docNo = grnScNo.trim(),
                txnDate = effDate,
                grnType = "Subcontract Return",
                partyName = challan.vendorName,
                poNo = whMeta.scoNo,
                prcNo = challan.prcNo,
                challanInvNo = whMeta.dcNo,
                challanInvDate = challan.challanDate.ifBlank { effDate },
                itemName = challan.productName,
                itemCategory = matchedItem?.category ?: "Semi-Finished",
                uom = matchedItem?.uom ?: "NOS",
                location = if (holdInQuarantine) "IQC Hold Bay" else "SFG Store",
                rack = "GRN-SC",
                heatBatchNo = lotHeatNo.trim().ifBlank { challan.batchNo },
                qty = eval.totalAccountedQty,
                returnQty = unprocessedQty + unprocessedStdQty,
                acceptedQty = if (holdInQuarantine) 0.0 else processedQty,
                rejectedQty = declaredScrapQty + cutSampleQty,
                scrapQty = declaredScrapQty,
                returnedDate = effDate,
                stockBefore = matchedItem?.stockQty ?: 0.0,
                price = if (challan.materialPrice > 0.0) challan.materialPrice else (matchedItem?.price ?: 0.0),
                finalStore = !holdInQuarantine,
                issuedTo = challan.prcNo,
                lineItemsText = lineItemsWithWh,
                status = if (holdInQuarantine) "PENDING" else "COMPLETED",
                remark = remark.trim().ifBlank {
                    "GRN-SC 5-Bucket Offset for ${whMeta.scoNo} (Proc:$processedQty, Unproc:$unprocessedQty, Scrap:$declaredScrapQty, Sample:$cutSampleQty, Std:$unprocessedStdQty)"
                }.take(480)
            )
            val storeRes = repository.saveDocument("store_transactions", null, { u, m -> grnRec.toCreateMap(u, m) }, emptyMap())
            if (storeRes.isFailure) {
                showMessage("GRN-SC post failed: ${storeRes.exceptionOrNull()?.localizedMessage}")
                return@launch
            }
            val nextOk = challan.okQty + processedQty
            val nextWp = challan.wpReturnQty + unprocessedQty + unprocessedStdQty
            val nextRej = challan.rejQty + declaredScrapQty + cutSampleQty
            val nextPending = kotlin.math.max(0.0, kotlin.math.round((challan.challanQty - nextOk - nextWp - nextRej) * 1000.0) / 1000.0)
            val nextRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
                EnterpriseUpgradeEngine.stripOutsourceScoMeta(challan.remark),
                scoMeta.copy(
                    dcNo = whMeta.dcNo,
                    grnScNo = grnScNo.trim(),
                    processedQty = scoMeta.processedQty + processedQty,
                    unprocessedQty = scoMeta.unprocessedQty + unprocessedQty,
                    declaredScrapQty = scoMeta.declaredScrapQty + declaredScrapQty,
                    cutSampleQty = scoMeta.cutSampleQty + cutSampleQty,
                    unprocessedStdQty = scoMeta.unprocessedStdQty + unprocessedStdQty,
                    lotHeatNo = lotHeatNo.trim().ifBlank { scoMeta.lotHeatNo },
                    approvalState = if (nextPending <= 0.0) ApprovalStateValues.COMPLETED else appr.approvalState
                )
            )
            val chUpdates = mapOf(
                "okQty" to nextOk,
                "wpReturnQty" to nextWp,
                "rejQty" to nextRej,
                "pendingQty" to nextPending,
                "status" to if (nextPending <= 0.0) "COMPLETED" else "PENDING",
                "remark" to nextRemark
            )
            repository.updateFields("outsource_challans", challan.id, chUpdates)
            var iqcNote = ""
            if (holdInQuarantine && processedQty > 0.0) {
                val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
                val repNo = FinancialYearHelper.nextFyScopedDocNo("IQC", fy, allQcRecords.value.map { it.reportNo }, 3)
                val iqcRec = QcRecord(
                    reportNo = repNo,
                    inspectionDate = effDate,
                    prcNo = challan.prcNo,
                    batchNo = challan.batchNo,
                    heatNo = lotHeatNo.trim().ifBlank { challan.batchNo },
                    productName = challan.productName,
                    customerName = "SELF",
                    partyName = challan.vendorName,
                    refDocNo = grnScNo.trim(),
                    processName = challan.processName,
                    testCategory = "INWARD_QC",
                    testMethod = "GRN-SC QUARANTINE IQC",
                    standardSpec = "SUBCONTRACT DIMENSIONAL & HEAT CHECK",
                    inspectedQty = processedQty,
                    acceptedQty = 0.0,
                    rejectedQty = 0.0,
                    inspectorName = actor,
                    result = "PENDING",
                    qcModule = "INWARD_QC",
                    subStatus = "INPROGRESS",
                    remarks = "Quarantine Hold from ${grnScNo.trim()} (SCO ${whMeta.scoNo})"
                )
                val iqcRes = runCatching {
                    repository.saveDocument("qc_records", null, { u, m -> iqcRec.toCreateMap(u, m) }, emptyMap())
                }.getOrNull()
                if (iqcRes?.isSuccess == true) {
                    iqcNote = " + IQC $repNo queued"
                }
            }
            showMessage("GRN-SC ${grnScNo.trim()} posted (${eval.totalAccountedQty} NOS across 5 buckets; Remaining DC: ${eval.remainingDcAfterOffset})$iqcNote.")
        }
    }

    fun advanceSerialsSf7Stage(
        prc: PrcRecord,
        serials: List<ValveSerialRecord>,
        targetBitIndex: Int,
        result: String,
        gaugeId: String,
        gaugeValidTill: String,
        blastingStd: String,
        paintDftMicrons: Double,
        tpiStampNo: String,
        defectReason: String,
        overrideReason: String
    ) {
        if (!requireModuleAction("Quality & NDT", 'M')) return
        if (serials.isEmpty()) {
            showMessage("Select at least one valve serial number to advance.")
            return
        }
        val isAdmin = _session.value.isAdmin
        if (result == "PASS") {
            val blockers = serials.flatMap { s ->
                SerialSf7AndTraceEngine.evaluateSerialStageGate(
                    serial = s,
                    targetStageBitIndex = targetBitIndex,
                    salesDocs = allSalesDocs.value,
                    qcRecords = allQcRecords.value,
                    qaRecords = qaComplianceRecords.value
                ).blockers
            }
            if (blockers.isNotEmpty() && (!isAdmin || overrideReason.isBlank())) {
                showMessage(if (isAdmin) "Stage gate blocked. Enter Admin Override reason or resolve blockers." else blockers.first())
                return
            }
        }
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "QA Engineer" } ?: "QA Engineer"
            val todayIso = GvplSalesCatalog.todayIso()
            val cfg = appSettings.value
            val appr = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = cfg.strictMakerCheckerEnabled,
                operatorMode = cfg.activeOperatorMode,
                actorName = actor,
                nowStamp = nowDisplayStamp()
            )
            val isPendingApproval = appr.approvalState == ApprovalStateValues.PENDING_APPROVAL
            val stageDef = SerialSf7AndTraceEngine.SF7_STAGE_DEFS.getOrElse(targetBitIndex) { SerialSf7AndTraceEngine.SF7_STAGE_DEFS[1] }
            val existingReports = allQcRecords.value.map { it.reportNo }.toMutableSet()
            var qcSeq = allQcRecords.value.size + 1
            val prcSuffix = prc.prcNo.filter { it.isLetterOrDigit() }.takeLast(6).ifBlank { "PRC" }
            val createdQcs = mutableListOf<QcRecord>()
            val affectedProducts = mutableSetOf<String>()

            serials.forEach { s ->
                val curSf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                val curDone = SerialSf7AndTraceEngine.completedStagesFromSfCode(curSf7.sfCode)
                val nextDone = if (result == "PASS") kotlin.math.max(curDone, targetBitIndex + 1) else curDone
                val nextSfCode = SerialSf7AndTraceEngine.sfCodeFromCompletedCount(nextDone)
                val nextWh = when (result) {
                    "FAIL" -> WarehouseBucket.REJECTION
                    "PASS" -> stageDef.defaultWarehouseAfter
                    else -> curSf7.warehouse
                }
                val nextHydro = if (targetBitIndex == 1) (if (result == "HOLD") "PENDING" else result) else s.hydroResult
                val nextNdt = if (targetBitIndex == 2 && result == "PASS" && (s.ndtStatus == "PENDING" || s.ndtStatus.isBlank())) "PASS" else s.ndtStatus
                val nextFinal = if (targetBitIndex >= 5 && (result == "PASS" || result == "FAIL")) result else s.finalResult
                val nextPacking = if (targetBitIndex == 6 && result == "PASS") s.packingNo.ifBlank { "FG-${prc.prcNo}" } else s.packingNo
                val salesOrderRef = s.soNo.ifBlank { curSf7.salesOrderRef }.ifBlank { prc.soNo }

                if (stageDef.requiresQcDocPerSerial || isPendingApproval) {
                    var repNo = "QC-SF7-$prcSuffix-${qcSeq.toString().padStart(3, '0')}"
                    while (repNo in existingReports) {
                        qcSeq++
                        repNo = "QC-SF7-$prcSuffix-${qcSeq.toString().padStart(3, '0')}"
                    }
                    existingReports += repNo
                    qcSeq++
                    val combinedReason = listOfNotNull(
                        defectReason.trim().takeIf { it.isNotBlank() },
                        overrideReason.trim().takeIf { it.isNotBlank() }?.let { "Override: $it" }
                    ).joinToString(" | ")
                    val staged = if (isPendingApproval) {
                        SerialSf7AndTraceEngine.Sf7StagedTransition(
                            serialId = s.id,
                            priorSfCode = curSf7.sfCode,
                            pendingSfCode = nextSfCode,
                            priorWarehouse = curSf7.warehouse,
                            pendingWarehouse = nextWh,
                            pendingHydroResult = nextHydro,
                            pendingNdtStatus = nextNdt,
                            pendingFinalResult = nextFinal,
                            pendingPackingNo = nextPacking,
                            priorHydroResult = s.hydroResult,
                            priorNdtStatus = s.ndtStatus,
                            priorFinalResult = s.finalResult,
                            priorPackingNo = s.packingNo
                        )
                    } else null
                    val qcRec = SerialSf7AndTraceEngine.buildPerSerialQcRecordPayload(
                        serial = s,
                        stageDef = stageDef,
                        inspectorName = actor,
                        inspectionDate = todayIso,
                        reportNo = repNo,
                        salesOrderRef = salesOrderRef,
                        mrpRef = curSf7.mrpRef,
                        result = result,
                        paintDftMicrons = paintDftMicrons,
                        blastingStandard = blastingStd,
                        calibrationGaugeId = gaugeId.trim(),
                        calibrationValidTill = gaugeValidTill.trim(),
                        tpiStampNo = tpiStampNo.trim(),
                        defectReason = combinedReason,
                        approvalState = if (isPendingApproval) ApprovalStateValues.PENDING_APPROVAL else ApprovalStateValues.APPROVED,
                        stagedTransition = staged
                    )
                    val saveQcRes = repository.saveDocument("qc_records", null, { u, m -> qcRec.toCreateMap(u, m) }, emptyMap())
                    saveQcRes.getOrNull()?.let { savedQcId ->
                        createdQcs += qcRec.copy(id = savedQcId)
                    }
                    qcRec.productName.trim().lowercase().takeIf { it.isNotBlank() }?.let { affectedProducts += it }
                }

                if (!isPendingApproval) {
                    val nextRemark = EnterpriseUpgradeEngine.mergeSf7Meta(
                        existingRemark = s.remark,
                        meta = SerialSf7Meta(
                            sfCode = nextSfCode,
                            warehouse = nextWh,
                            salesOrderRef = salesOrderRef,
                            mrpRef = curSf7.mrpRef
                        )
                    )
                    repository.updateFields(
                        "valve_serials",
                        s.id,
                        mapOf(
                            "hydroResult" to nextHydro,
                            "ndtStatus" to nextNdt,
                            "finalResult" to nextFinal,
                            "packingNo" to nextPacking,
                            "inspectorName" to actor,
                            "remark" to nextRemark
                        )
                    )
                }
            }
            if (createdQcs.isNotEmpty()) {
                val nextQcs = (createdQcs + allQcRecords.value).distinctBy { it.id }
                syncItemOperationalCounters(
                    qcRecordsOverride = nextQcs,
                    reconcileStockItemNames = affectedProducts
                )
            }
            showMessage(
                if (isPendingApproval) {
                    "Submitted ${serials.size} serial(s) at ${stageDef.shortLabel} (${stageDef.sfCode}) to Approvals Inbox (Pending Checker Approval)."
                } else {
                    "Updated ${serials.size} serial(s) at ${stageDef.shortLabel} (${stageDef.sfCode}) -> $result."
                }
            )
        }
    }

    fun syncDispatchedSerialsForInvoice(
        invoiceNo: String,
        dcNo: String,
        soNo: String,
        pickedSerialNos: List<String>
    ) {
        if (pickedSerialNos.isEmpty()) return
        val wanted = pickedSerialNos.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (wanted.isEmpty()) return
        val matches = allValveSerials.value.filter { it.serialNo in wanted }
        if (matches.isEmpty()) return
        viewModelScope.launch {
            matches.forEach { s ->
                val cur = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                val nextRemark = EnterpriseUpgradeEngine.mergeSf7Meta(
                    existingRemark = s.remark,
                    meta = SerialSf7Meta(
                        sfCode = "1111111",
                        warehouse = WarehouseBucket.DISPATCHED,
                        salesOrderRef = soNo.ifBlank { s.soNo }.ifBlank { cur.salesOrderRef },
                        mrpRef = cur.mrpRef
                    )
                )
                repository.updateFields(
                    "valve_serials",
                    s.id,
                    mapOf(
                        "invoiceNo" to invoiceNo.trim(),
                        "dcNo" to dcNo.trim().ifBlank { s.dcNo },
                        "soNo" to soNo.trim().ifBlank { s.soNo },
                        "remark" to nextRemark
                    )
                )
            }
            showMessage("Linked ${matches.size} serial(s) to Invoice $invoiceNo (DISPATCHED).")
        }
    }

    fun loadEnterpriseDemoScenario() {
        if (!_session.value.isAdmin) {
            showMessage("Only an Admin can load the Dual Enterprise Demo Scenarios.")
            return
        }
        viewModelScope.launch {
            val actor = _session.value.member?.displayName?.ifBlank { "GVPL Admin" } ?: "GVPL Admin"
            val fy = selectedFinancialYear.value.ifBlank { "26-27" }
            val bundle = SerialSf7AndTraceEngine.buildDualEnterpriseDemoBundle(fy, actor)
            var count = 0
            suspend fun <T> saveGroup(
                col: String,
                rows: List<Pair<String, T>>,
                toMap: T.(String, List<String>) -> Map<String, Any>
            ) {
                rows.forEach { (docId, rec) ->
                    val res = repository.saveDocument(
                        collectionName = col,
                        docId = docId,
                        createPayload = { u, m -> rec.toMap(u, m) },
                        updateFields = emptyMap()
                    )
                    if (res.isSuccess) count++
                }
            }
            saveGroup("items", bundle.items) { u, m -> toCreateMap(u, m) }
            saveGroup("bom_definitions", bundle.boms) { u, m -> toCreateMap(u, m) }
            saveGroup("sales_docs", bundle.salesDocs) { u, m -> toCreateMap(u, m) }
            saveGroup("purchase_orders", bundle.purchaseDocs) { u, m -> toCreateMap(u, m) }
            saveGroup("store_transactions", bundle.storeTxns) { u, m -> toCreateMap(u, m) }
            saveGroup("outsource_challans", bundle.outsourceChallans) { u, m -> toCreateMap(u, m) }
            saveGroup("prcs", bundle.prcs) { u, m -> toCreateMap(u, m) }
            saveGroup("valve_serials", bundle.serials) { u, m -> toCreateMap(u, m) }
            saveGroup("qc_records", bundle.qcRecords) { u, m -> toCreateMap(u, m) }
            saveGroup("qa_compliance_records", bundle.qaRecords) { u, m -> toCreateMap(u, m) }
            showMessage("Loaded Dual Enterprise Demo Scenarios ($count records ensured across 10 collections).")
        }
    }

    fun postInterUnitWarehouseTransfer(
        itemName: String,
        heatBatchNo: String,
        salesOrderRef: String,
        sourceBucket: com.example.data.WarehouseBucket,
        destBucket: com.example.data.WarehouseBucket,
        qty: Double,
        destUnitLabel: String,
        ackBy: String,
        remark: String
    ) {
        if (!requireModuleAction("Store", 'W')) return
        if (itemName.isBlank() || qty <= 0.0) {
            showMessage("Select a stock item and enter Transfer Qty > 0.")
            return
        }
        if (sourceBucket == destBucket && destUnitLabel.isBlank()) {
            showMessage("Choose a different destination warehouse or unit.")
            return
        }
        viewModelScope.launch {
            val fy = selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }
            val docNo = EnterpriseUpgradeEngine.buildNextMrOrMivDocNo("IUT", fy, allStoreTxns.value.map { it.docNo })
            val matchedItem = items.value.firstOrNull { it.itemName.equals(itemName.trim(), ignoreCase = true) }
            val actor = _session.value.member?.displayName?.ifBlank { "GVPL Store" } ?: "GVPL Store"
            val unitText = destUnitLabel.trim().ifBlank { destBucket.shortLabel }.take(24)
            val ackText = ackBy.trim().ifBlank { actor }.take(32)
            val cleanHeat = heatBatchNo.trim().ifBlank { "GENERAL" }.take(60)
            val cleanNote = remark.trim().ifBlank { "Inter-Unit Transfer ${sourceBucket.shortLabel} -> $unitText" }

            val debitMeta = com.example.data.StoreWarehouseMeta(
                warehouseBucket = sourceBucket,
                salesOrderRef = salesOrderRef.trim(),
                transferToUnit = unitText,
                transferAckBy = ackText
            )
            val creditMeta = com.example.data.StoreWarehouseMeta(
                warehouseBucket = destBucket,
                salesOrderRef = salesOrderRef.trim(),
                transferToUnit = unitText,
                transferAckBy = ackText
            )

            val debitTxn = StoreTxnRecord(
                txnType = "STOCK_ADJUSTMENT",
                docNo = "$docNo-OUT",
                txnDate = todayStr(),
                itemName = itemName.trim(),
                itemCategory = matchedItem?.itemType ?: "RAW_MATERIAL",
                uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                location = sourceBucket.shortLabel.take(90),
                heatBatchNo = cleanHeat,
                qty = -qty,
                lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta("", debitMeta),
                status = "COMPLETED",
                remark = "$cleanNote [OUT]".take(490)
            )
            val creditTxn = StoreTxnRecord(
                txnType = "STOCK_ADJUSTMENT",
                docNo = "$docNo-IN",
                txnDate = todayStr(),
                itemName = itemName.trim(),
                itemCategory = matchedItem?.itemType ?: "RAW_MATERIAL",
                uom = matchedItem?.uom?.ifBlank { "NOS" } ?: "NOS",
                location = unitText.take(90),
                heatBatchNo = cleanHeat,
                qty = qty,
                lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta("", creditMeta),
                status = "COMPLETED",
                remark = "$cleanNote [IN]".take(490)
            )

            val resOut = repository.saveDocument("store_transactions", null, { u, m -> debitTxn.toCreateMap(u, m) }, emptyMap())
            if (resOut.isFailure) {
                showMessage("Inter-Unit Transfer failed: ${resOut.exceptionOrNull()?.localizedMessage}")
                return@launch
            }
            val resIn = repository.saveDocument("store_transactions", null, { u, m -> creditTxn.toCreateMap(u, m) }, emptyMap())
            if (resIn.isFailure) {
                showMessage("Transfer Out posted, but Transfer In failed: ${resIn.exceptionOrNull()?.localizedMessage}")
                return@launch
            }
            showMessage("Inter-Unit Transfer $docNo posted ($qty ${creditTxn.uom}: ${sourceBucket.shortLabel} -> $unitText).")
        }
    }
}






