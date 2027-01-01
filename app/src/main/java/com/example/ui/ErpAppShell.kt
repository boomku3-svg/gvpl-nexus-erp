package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.R
import com.example.auth.isFirebaseReady
import com.example.auth.saveAndInitializeFirebaseJson
import com.example.auth.reauthenticateWithGoogleErp
import com.example.auth.signOutFromErp
import com.example.data.AccessStatus
import com.example.data.AiSettingsRepository
import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsState
import com.example.data.ChecksumVerifyResult
import com.example.data.CloudSyncLevel
import com.example.data.DisplayMode
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpRepository
import com.example.data.FinancialYearHelper
import com.example.data.OnboardingTourEngine
import com.example.ui.components.OnboardingTourDialog
import com.example.ui.components.AutoFixDiagnosticsDialog
import com.example.ui.components.BadgeTone
import com.example.ui.components.DostMascotMood
import com.example.ui.components.ErpConfirmDialog
import com.example.ui.components.GvplCard
import com.example.ui.components.GvplDostEmblem
import com.example.ui.components.LinkedRecordsBlockerDialog
import com.example.ui.components.StatusBadge
import com.example.viewmodel.ConfirmTone
import com.example.ui.icons.GvplIcons
import com.example.ui.screens.AccountMasterScreen
import com.example.ui.screens.AccountsBillingScreen
import com.example.data.EnterpriseUpgradeEngine
import com.example.ui.screens.AiAssistantDialog
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AiSettingsScreen
import com.example.ui.screens.AppLockPinGate
import com.example.ui.screens.ApprovalsInboxDialog
import com.example.ui.screens.VerifyPinDialog
import com.example.ui.screens.AppSettingsScreen
import com.example.ui.screens.AuthSignInScreen
import com.example.ui.screens.ConfigurationScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EngineeringToolsScreen
import com.example.ui.screens.ExplainSectionDialog
import com.example.ui.screens.GeminiScreenCopilotSheet
import com.example.ui.screens.SmartCommandPaletteDialog
import com.example.ui.screens.TrainMyAiDialog
import com.example.ui.screens.InAppUpdateModalDialog
import com.example.ui.screens.ItemMasterScreen
import com.example.ui.screens.MaintenanceSuiteScreen
import com.example.ui.screens.NpdScreen
import com.example.ui.screens.OperationsLogScreen
import com.example.ui.screens.UniversalQrLookupDialog
import com.example.ui.screens.OutsourceScreen
import com.example.ui.screens.PackingDispatchScreen
import com.example.ui.screens.PendingApprovalScreen
import com.example.ui.screens.ProductionScreen
import com.example.ui.screens.PurchaseScreen
import com.example.ui.screens.QrScannerDialog
import com.example.ui.screens.QualityNdtScreen
import com.example.ui.screens.ReportHubScreen
import com.example.ui.screens.CompletedArchiveScreen
import com.example.ui.screens.SalesSuiteScreen
import com.example.ui.screens.SmartAlertsScreen
import com.example.ui.screens.StoreScreen
import com.example.ui.screens.TeamChatScreen
import com.example.ui.screens.UserMasterScreen
import com.example.ui.theme.LocalCompactActionMenu
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.updater.ApkInstallResult
import com.example.updater.GitHubUpdater
import com.example.updater.ReleaseUpdateInfo
import com.example.updater.UpdateUiState
import com.example.viewmodel.ErpViewModel
import com.example.viewmodel.PendingDeleteEntry
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

@Composable
fun ErpRootApp(
    appSettings: AppSettingsState = AppSettingsState(),
    settingsLoaded: Boolean = true,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit = {},
    onResetSettings: () -> Unit = {},
    updateNotificationTrigger: Int = 0,
    onQuitApp: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var firebaseReady by remember(context) { mutableStateOf(isFirebaseReady(context)) }

    // Global In-App GitHub Updater State (works even on Sign-In screen if notification tapped)
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    fun triggerUpdateCheck(manualOrNotification: Boolean) {
        scope.launch {
            if (manualOrNotification) {
                showUpdateDialog = true
                updateState = UpdateUiState.Checking
            }
            val result = GitHubUpdater.fetchLatestRelease(
                repoOwner = appSettings.githubRepoOwner,
                repoName = appSettings.githubRepoName
            )
            val checkedAt = GitHubUpdater.nowTimestamp()
            onUpdateSettings { it.copy(lastCheckedTimestamp = checkedAt) }

            result.fold(
                onSuccess = { release ->
                    val isNewer = GitHubUpdater.isReleaseNewerThanInstalled(release)
                    if (isNewer) {
                        if (AppSettingsEngine.shouldShowUpdate(
                                remoteVersionCode = release.versionCode,
                                currentVersionCode = BuildConfig.VERSION_CODE,
                                skippedVersionCode = appSettings.skippedVersionCode,
                                manualOrNotification = manualOrNotification,
                                remoteVersionName = release.versionName,
                                currentVersionName = BuildConfig.VERSION_NAME
                            )
                        ) {
                            updateState = UpdateUiState.UpdateAvailable(release)
                            showUpdateDialog = true
                        }
                    } else if (manualOrNotification) {
                        updateState = UpdateUiState.UpToDate(
                            currentVersionName = BuildConfig.VERSION_NAME,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            checkedAt = checkedAt
                        )
                        showUpdateDialog = true
                    }
                },
                onFailure = { err ->
                    if (manualOrNotification) {
                        updateState = UpdateUiState.Error(
                            message = err.localizedMessage ?: "Unable to contact GitHub Releases. Check internet connection."
                        )
                        showUpdateDialog = true
                    }
                }
            )
        }
    }

    fun startApkDownload(release: ReleaseUpdateInfo) {
        if (appSettings.wifiOnlyDownload && !GitHubUpdater.isOnWifi(context)) {
            updateState = UpdateUiState.Error(
                message = "Wi-Fi Only Download is enabled in App Settings. Connect to Wi-Fi or disable the toggle to download over mobile data.",
                release = release
            )
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            var activeRoute = "Connecting (IPv4)..."
            var lastPct = 0
            var lastDl = 0L
            var lastTotal = release.sizeBytes
            updateState = UpdateUiState.Downloading(release, lastPct, lastDl, lastTotal, activeRoute)
            val res = GitHubUpdater.downloadApk(
                context = context,
                release = release,
                onRouteChange = { route ->
                    activeRoute = route
                    updateState = UpdateUiState.Downloading(release, lastPct, lastDl, lastTotal, activeRoute)
                }
            ) { pct, dl, total ->
                lastPct = pct
                lastDl = dl
                lastTotal = total
                updateState = UpdateUiState.Downloading(release, pct, dl, total, activeRoute)
            }
            res.fold(
                onSuccess = { file ->
                    val check = GitHubUpdater.verifyDownloadedApkChecksumDetailed(
                        apkFile = file,
                        expectedSha256 = release.sha256,
                        expectedSha1 = release.sha1
                    )
                    if (check.status == ChecksumVerifyResult.MISMATCH) {
                        file.delete()
                        updateState = UpdateUiState.Error(
                            message = "Security check failed: downloaded APK ${check.algorithm.label} checksum did not match the release manifest " +
                                "(expected ${check.expectedHash.take(12)}..., got ${check.actualHash.take(12)}...). The cached file was removed.",
                            release = release
                        )
                    } else {
                        updateState = UpdateUiState.ReadyToInstall(
                            release = release,
                            apkFile = file,
                            needsPermissionPrompt = false,
                            checksumStatus = check.status,
                            checksumAlgorithm = check.algorithm
                        )
                    }
                },
                onFailure = { err ->
                    if (err !is CancellationException) {
                        updateState = UpdateUiState.Error(
                            message = err.localizedMessage ?: "Failed to download APK from GitHub Releases.",
                            release = release
                        )
                    }
                }
            )
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, updateState) {
        val current = updateState
        if (current !is UpdateUiState.ReadyToInstall || !current.needsPermissionPrompt) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && GitHubUpdater.canInstallUnknownApps(context)) {
                updateState = current.copy(needsPermissionPrompt = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Respond when user taps a background update notification
    LaunchedEffect(updateNotificationTrigger) {
        if (updateNotificationTrigger > 0) {
            triggerUpdateCheck(manualOrNotification = true)
        }
    }

    // Auto-check on launch only after DataStore settings finish loading
    LaunchedEffect(settingsLoaded, appSettings.autoCheckUpdates) {
        if (!settingsLoaded) return@LaunchedEffect
        if (appSettings.autoCheckUpdates && updateNotificationTrigger == 0) {
            triggerUpdateCheck(manualOrNotification = false)
        }
    }

    // Request POST_NOTIFICATIONS once on Android 13+ so GitHub push background alerts work
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !GitHubUpdater.hasNotificationPermission(context)) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (!firebaseReady) {
        FirebaseSetupMissingScreen(
            onConfigured = { firebaseReady = isFirebaseReady(context) }
        )
    } else {
        var currentUserUid by remember {
            mutableStateOf(
                try {
                    Firebase.auth.currentUser?.uid
                } catch (_: Exception) {
                    null
                }
            )
        }

        DisposableEffect(Unit) {
            val auth = try {
                Firebase.auth
            } catch (_: Exception) {
                null
            }
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                currentUserUid = firebaseAuth.currentUser?.uid
            }
            auth?.addAuthStateListener(listener)
            onDispose { auth?.removeAuthStateListener(listener) }
        }

        val uid = currentUserUid
        if (uid == null) {
            AuthSignInScreen(
                onSignedIn = {
                    currentUserUid = try {
                        Firebase.auth.currentUser?.uid
                    } catch (_: Exception) {
                        null
                    }
                }
            )
        } else {
            // App Lock 4-Digit Security PIN Gate with inactivity auto-lock timeout
            var isPinUnlocked by remember(uid, appSettings.pinLockEnabled) {
                mutableStateOf(!(appSettings.pinLockEnabled && appSettings.pinHash.isNotBlank()))
            }
            var lastBackgroundedAtMs by remember(uid) { mutableLongStateOf(0L) }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, appSettings.pinLockEnabled, appSettings.pinHash, appSettings.autoLockMinutes) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            lastBackgroundedAtMs = System.currentTimeMillis()
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            val stoppedAt = lastBackgroundedAtMs
                            if (stoppedAt > 0L) {
                                val elapsed = System.currentTimeMillis() - stoppedAt
                                if (AppSettingsEngine.shouldAutoLockOnResume(
                                        pinLockEnabled = appSettings.pinLockEnabled,
                                        pinHash = appSettings.pinHash,
                                        autoLockMinutes = appSettings.autoLockMinutes,
                                        backgroundedDurationMs = elapsed
                                    )
                                ) {
                                    isPinUnlocked = false
                                }
                                lastBackgroundedAtMs = 0L
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            if (appSettings.pinLockEnabled && appSettings.pinHash.isNotBlank() && !isPinUnlocked) {
                AppLockPinGate(
                    expectedPinHash = appSettings.pinHash,
                    failedAttempts = appSettings.pinFailedAttempts,
                    lockoutUntilMs = appSettings.pinLockoutUntilMs,
                    onLockoutChanged = { tries, until ->
                        onUpdateSettings { it.copy(pinFailedAttempts = tries, pinLockoutUntilMs = until) }
                    },
                    onUnlocked = { isPinUnlocked = true },
                    onReauthUnlock = { onOk, onErr ->
                        reauthenticateWithGoogleErp(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onSuccess = onOk,
                            onError = onErr,
                            onCancelled = { onErr("Google verification cancelled.") }
                        )
                    },
                    onEmergencySignOut = {
                        onUpdateSettings { it.copy(pinLockEnabled = false) }
                        signOutFromErp(context, credentialManager, scope) {
                            currentUserUid = null
                        }
                    }
                )
            } else {
                key(uid) {
                    val viewModel: ErpViewModel = viewModel(
                        key = uid,
                        factory = object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return ErpViewModel(
                                    repository = ErpRepository(context.applicationContext),
                                    aiRepository = AiSettingsRepository(context.applicationContext)
                                ) as T
                            }
                        }
                    )
                    AuthenticatedErpHost(
                        viewModel = viewModel,
                        appSettings = appSettings,
                        onUpdateSettings = onUpdateSettings,
                        onResetSettings = onResetSettings,
                        onCheckUpdatesNow = { triggerUpdateCheck(manualOrNotification = true) },
                        onLockNow = { isPinUnlocked = false },
                        onSignOut = {
                            viewModel.clearPendingDeletes()
                            scope.launch {
                                viewModel.flushOfflinePresenceForSignOut()
                                signOutFromErp(context, credentialManager, scope) {
                                    currentUserUid = null
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showUpdateDialog && updateState !is UpdateUiState.Idle) {
        InAppUpdateModalDialog(
            state = updateState,
            onStartDownload = { rel -> startApkDownload(rel) },
            onCancelDownload = {
                downloadJob?.cancel()
                downloadJob = null
                val rel = (updateState as? UpdateUiState.Downloading)?.release
                if (rel != null) {
                    updateState = UpdateUiState.UpdateAvailable(rel)
                } else {
                    showUpdateDialog = false
                    updateState = UpdateUiState.Idle
                }
            },
            onInstallNow = {
                val ready = updateState as? UpdateUiState.ReadyToInstall ?: return@InAppUpdateModalDialog
                when (
                    GitHubUpdater.installDownloadedApk(
                        context = context,
                        apkFile = ready.apkFile,
                        expectedSha1 = ready.release.sha1,
                        expectedSha256 = ready.release.sha256
                    )
                ) {
                    ApkInstallResult.LAUNCHED -> {
                        // System package installer launched cleanly over current app
                    }
                    ApkInstallResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                        updateState = ready.copy(needsPermissionPrompt = true)
                    }
                    ApkInstallResult.CHECKSUM_MISMATCH -> {
                        updateState = UpdateUiState.Error(
                            message = "APK checksum mismatch detected during pre-install check. The cached file was removed for safety.",
                            release = ready.release
                        )
                    }
                    ApkInstallResult.FAILED -> {
                        val certErr = GitHubUpdater.validateApkArchiveError(context, ready.apkFile, ready.release.versionCode)
                        updateState = UpdateUiState.Error(
                            message = certErr ?: "Unable to launch Android installer. You can open the GitHub Release in your browser instead.",
                            release = ready.release
                        )
                    }
                }
            },
            onLater = {
                showUpdateDialog = false
                updateState = UpdateUiState.Idle
            },
            onSkipVersion = { rel ->
                onUpdateSettings { it.copy(skippedVersionCode = rel.versionCode) }
                showUpdateDialog = false
                updateState = UpdateUiState.Idle
            },
            onClearCachedApk = {
                GitHubUpdater.clearUpdateCache(context)
                showUpdateDialog = false
                updateState = UpdateUiState.Idle
            },
            onQuitApp = onQuitApp,
            onRetryCheck = { triggerUpdateCheck(manualOrNotification = true) }
        )
    }
}

@Composable
private fun FirebaseSetupMissingScreen(
    onConfigured: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    var jsonInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GvplCard(contentPadding = PaddingValues(20.dp)) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.accentContainer,
                        border = BorderStroke(1.dp, t.accentBorder),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.gvpl_logo),
                            contentDescription = "GVPL Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                    Column {
                        Text("GVPL Nexus ERP", style = MaterialTheme.typography.titleLarge, color = t.textPrimary)
                        StatusBadge(label = "CONNECT FIREBASE", tone = BadgeTone.WARNING)
                    }
                }
                Text(
                    text = "This GitHub-built APK does not have app/google-services.json bundled yet. Paste your google-services.json below to connect immediately, or add GOOGLE_SERVICES_JSON in GitHub Actions Secrets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = {
                        jsonInput = it
                        errorText = null
                    },
                    label = { Text("Paste app/google-services.json") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("firebase_json_input"),
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(6.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = t.accentPrimary,
                        unfocusedBorderColor = t.border,
                        focusedTextColor = t.textPrimary,
                        unfocusedTextColor = t.textPrimary
                    )
                )
                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.dangerInk
                    )
                }
                Button(
                    onClick = {
                        val res = saveAndInitializeFirebaseJson(context, jsonInput)
                        res.fold(
                            onSuccess = { onConfigured() },
                            onFailure = { errorText = "Invalid google-services.json: ${it.localizedMessage}" }
                        )
                    },
                    enabled = jsonInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("firebase_connect_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text("Connect Firebase & Continue")
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedErpHost(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onResetSettings: () -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val t = LocalGvplTheme.current
    val session by viewModel.session.collectAsStateWithLifecycle()

    when (session.status) {
        AccessStatus.LOADING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(t.pageBackground),
                contentAlignment = Alignment.Center
            ) {
                com.example.ui.components.ErpScreenSkeletonLoader(
                    statusLabel = "Connecting to GVPL Nexus Cloud Workspace..."
                )
            }
        }
        AccessStatus.PENDING_APPROVAL, AccessStatus.ERROR -> {
            PendingApprovalScreen(
                member = session.member,
                errorMessage = session.errorMessage,
                onRefresh = { viewModel.refreshSession() },
                onSignOut = onSignOut
            )
        }
        AccessStatus.AUTHORIZED -> {
            val hostContext = LocalContext.current
            LaunchedEffect(Unit) {
                viewModel.initStorageLocalState(hostContext)
                viewModel.tryAutoReconnectGoogleDrive(hostContext)
                viewModel.triggerResumeServerSync()
            }
            AdaptiveErpShell(
                viewModel = viewModel,
                appSettings = appSettings,
                onUpdateSettings = onUpdateSettings,
                onResetSettings = onResetSettings,
                onCheckUpdatesNow = onCheckUpdatesNow,
                onLockNow = onLockNow,
                onSignOut = onSignOut
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaptiveErpShell(
    viewModel: ErpViewModel,
    appSettings: AppSettingsState,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onResetSettings: () -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val t = LocalGvplTheme.current
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val streamError by viewModel.streamError.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val fromCacheCount by viewModel.fromCacheCollectionCount.collectAsStateWithLifecycle()
    val isForceSyncing by viewModel.isForceSyncing.collectAsStateWithLifecycle()
    val isPrimaryCloudTarget by viewModel.isPrimaryCloudTarget.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val activeDatabaseId by viewModel.activeDatabaseId.collectAsStateWithLifecycle()
    val lastServerSyncAt by viewModel.lastServerSyncAt.collectAsStateWithLifecycle()
    val syncErrorDetails by viewModel.syncErrorDetails.collectAsStateWithLifecycle()
    val syncErrorInfo by viewModel.syncErrorInfo.collectAsStateWithLifecycle()
    val cloudSyncBadge by viewModel.cloudSyncBadge.collectAsStateWithLifecycle()
    val isDeviceOffline by viewModel.isDeviceOffline.collectAsStateWithLifecycle()
    val sanitizedDocWarningCount by viewModel.sanitizedDocWarningCount.collectAsStateWithLifecycle()
    val smartAlerts by viewModel.smartAlerts.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val onlineUsers by viewModel.onlineUsers.collectAsStateWithLifecycle()
    val unreadChatCount by viewModel.unreadChatCount.collectAsStateWithLifecycle()
    val availableFinancialYears by viewModel.availableFinancialYears.collectAsStateWithLifecycle()
    val selectedFinancialYear by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val diagnosticIssues by viewModel.diagnosticIssues.collectAsStateWithLifecycle()
    val deleteBlockerState by viewModel.deleteBlockerState.collectAsStateWithLifecycle()
    val confirmationRequest by viewModel.confirmationRequest.collectAsStateWithLifecycle()
    val showAutoFixDialog by viewModel.showAutoFixDialog.collectAsStateWithLifecycle()
    val isApplyingAutoFix by viewModel.isApplyingAutoFix.collectAsStateWithLifecycle()
    val lastAutoFixUndo by viewModel.lastAutoFixUndo.collectAsStateWithLifecycle()
    val selfHealActivity by viewModel.selfHealActivity.collectAsStateWithLifecycle()
    val isSelfHealing by viewModel.isSelfHealing.collectAsStateWithLifecycle()
    val lastSelfHealSummary by viewModel.lastSelfHealSummary.collectAsStateWithLifecycle()
    val pendingReturnContext by viewModel.pendingReturnContext.collectAsStateWithLifecycle()
    val pendingDeletes by viewModel.pendingDeletes.collectAsStateWithLifecycle()
    val showExplainDialog by viewModel.showExplainDialog.collectAsStateWithLifecycle()
    val showCopilotSheetEvent by viewModel.showCopilotSheetEvent.collectAsStateWithLifecycle()
    val screenSubSectionHint by viewModel.screenSubSectionHint.collectAsStateWithLifecycle()
    val copilotGenerating by viewModel.screenCopilotGenerating.collectAsStateWithLifecycle()
    val sessionRevoked by viewModel.sessionRevokedEvent.collectAsStateWithLifecycle()
    val replayOnboarding by viewModel.replayOnboardingEvent.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val shellContext = LocalContext.current

    LaunchedEffect(sessionRevoked) {
        if (sessionRevoked) {
            viewModel.consumeSessionRevokedEvent()
            onSignOut()
        }
    }

    val onlineStaffCount = onlineUsers.size
    val pendingApprovalCount = remember(members) {
        members.count { !it.active || it.role == "pending" }
    }
    val inboxSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val inboxBoms by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val inboxPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val inboxStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val inboxOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val inboxQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val inboxFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val pendingInboxCount = remember(
        inboxSalesDocs, inboxBoms, inboxPurchaseDocs, inboxStoreTxns,
        inboxOutsourceChallans, inboxQcRecords, inboxFinanceVouchers
    ) {
        EnterpriseUpgradeEngine.buildApprovalsInboxItems(
            salesDocs = inboxSalesDocs,
            bomDefinitions = inboxBoms,
            purchaseDocs = inboxPurchaseDocs,
            storeTxns = inboxStoreTxns,
            outsourceChallans = inboxOutsourceChallans,
            qcRecords = inboxQcRecords,
            financeVouchers = inboxFinanceVouchers
        ).size
    }

    // Track online/offline presence automatically as the app moves foreground/background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setOnlinePresence(true)
                    viewModel.triggerResumeServerSync()
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> viewModel.setOnlinePresence(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.setOnlinePresence(true)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setOnlinePresence(false)
        }
    }

    LaunchedEffect(appSettings.lowStockMultiplier) {
        viewModel.setLowStockMultiplier(appSettings.lowStockMultiplier)
    }

    val activeAlertCount = remember(smartAlerts, appSettings) {
        smartAlerts.count { alert ->
            com.example.data.SmartAlertsEngine.isCategoryEnabled(alert.category, appSettings)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showQrScanner by remember { mutableStateOf(false) }
    var showQrLookup by remember { mutableStateOf(false) }
    var showAiAssistant by remember { mutableStateOf(false) }
    var showScreenCopilot by remember { mutableStateOf(false) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var showTrainAiDialog by remember { mutableStateOf(false) }
    var showApprovalsInbox by remember { mutableStateOf(false) }
    var showOnboardingTour by remember { mutableStateOf(false) }
    var showSyncDiagnosticsDialog by remember { mutableStateOf(false) }
    val activeOnboardingUid = session.member?.uid?.ifBlank { null }
    val activeOnboardingProfile = remember(session.member?.role, session.member?.department, session.isAdmin) {
        OnboardingTourEngine.resolveTourProfile(
            role = session.member?.role,
            department = session.member?.department,
            isAdmin = session.isAdmin
        )
    }
    LaunchedEffect(session.status, activeOnboardingUid) {
        if (session.status == AccessStatus.AUTHORIZED && !activeOnboardingUid.isNullOrBlank()) {
            if (!OnboardingTourEngine.isTourCompleted(shellContext, activeOnboardingUid)) {
                showOnboardingTour = true
            }
        }
    }
    LaunchedEffect(replayOnboarding) {
        if (replayOnboarding) {
            OnboardingTourEngine.resetTourForReplay(shellContext, activeOnboardingUid)
            showOnboardingTour = true
            viewModel.consumeReplayOnboardingTour()
        }
    }
    var syncDiagCopied by remember { mutableStateOf(false) }
    var dismissedSyncBannerSignature by remember { mutableStateOf<String?>(null) }
    var dataHealthDismissed by remember { mutableStateOf(false) }
    var qrLookupQuery by remember { mutableStateOf("") }
    var showFyDropdown by remember { mutableStateOf(false) }
    var desktopSidebarExpanded by remember(appSettings.pcSidebarDefaultOpen) {
        mutableStateOf(appSettings.pcSidebarDefaultOpen)
    }

    BackHandler(enabled = activeDestination != ErpDestination.DASHBOARD) {
        viewModel.navigateTo(ErpDestination.DASHBOARD)
    }

    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(streamError) {
        if (!streamError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("Sync notice: $streamError")
            viewModel.clearStreamError()
        }
    }

    LaunchedEffect(showCopilotSheetEvent) {
        if (showCopilotSheetEvent) {
            showScreenCopilot = true
            viewModel.consumeShowCopilotSheetEvent()
        }
    }

    val navigateAndCloseDrawer: (ErpDestination) -> Unit = { dest ->
        viewModel.navigateTo(dest)
        scope.launch { if (drawerState.isOpen) drawerState.close() }
    }

    CompositionLocalProvider(
        LocalShowSampleAndDefaultLoaders provides appSettings.showSampleAndDefaultLoaders,
        LocalCompactActionMenu provides appSettings.compactActionMenu
    ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideViewport = maxWidth >= 840.dp
        val isPcLayout = when (appSettings.displayMode) {
            DisplayMode.PC -> true
            DisplayMode.MOBILE -> false
            DisplayMode.AUTO -> isWideViewport
        }
        val sidebarWidth = if (isWideViewport) 264.dp else 210.dp

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                containerColor = t.pageBackground,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        UndoDeleteBannerStack(
                            pendingDeletes = pendingDeletes,
                            onUndo = { token -> viewModel.undoPendingDelete(token) }
                        )
                        SnackbarHost(snackbarHostState)
                    }
                },
                topBar = {
                    Surface(
                        color = t.cardSurface,
                        shadowElevation = 0.dp
                    ) {
                        Column {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = t.cardSurface,
                                    titleContentColor = t.textPrimary
                                ),
                                navigationIcon = {
                                    IconButton(
                                        onClick = {
                                            if (isPcLayout) {
                                                desktopSidebarExpanded = !desktopSidebarExpanded
                                            } else {
                                                scope.launch { drawerState.open() }
                                            }
                                        },
                                        modifier = Modifier.testTag("nav_drawer_toggle_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.MenuDrawer,
                                            contentDescription = "Open ERP navigation menu",
                                            tint = t.textPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                },
                                title = {
                                    Column {
                                        Text(
                                            text = activeDestination.title,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = t.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isPcLayout) "GVPL ERP • PC Mode" else "GVPL Nexus ERP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.accentPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                actions = {
                                    // Debounced Cloud Sync Pill -> Opens Sync Status & Diagnostics Sheet (48dp target)
                                    val syncTint = when (cloudSyncBadge.level) {
                                        CloudSyncLevel.ERROR -> t.dangerInk
                                        CloudSyncLevel.PARTIAL, CloudSyncLevel.CACHE, CloudSyncLevel.PENDING -> t.warningInk
                                        CloudSyncLevel.SYNCING -> t.accentPrimary
                                        CloudSyncLevel.LIVE -> t.successInk
                                    }
                                    val syncBg = when (cloudSyncBadge.level) {
                                        CloudSyncLevel.ERROR -> t.dangerBg
                                        CloudSyncLevel.PARTIAL, CloudSyncLevel.CACHE, CloudSyncLevel.PENDING -> t.warningBg
                                        CloudSyncLevel.SYNCING -> t.accentContainer
                                        CloudSyncLevel.LIVE -> t.successBg
                                    }
                                    val syncBorderColor = when (cloudSyncBadge.level) {
                                        CloudSyncLevel.ERROR -> t.dangerBorder
                                        CloudSyncLevel.PARTIAL, CloudSyncLevel.CACHE, CloudSyncLevel.PENDING -> t.warningInk.copy(alpha = 0.5f)
                                        CloudSyncLevel.SYNCING -> t.accentBorder
                                        CloudSyncLevel.LIVE -> t.successInk.copy(alpha = 0.35f)
                                    }
                                    Surface(
                                        onClick = {
                                            syncDiagCopied = false
                                            showSyncDiagnosticsDialog = true
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = syncBg,
                                        border = BorderStroke(1.dp, syncBorderColor),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(end = 4.dp)
                                            .testTag("topbar_force_sync_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isForceSyncing) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp,
                                                    color = t.accentPrimary
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = GvplIcons.RefreshSync,
                                                    contentDescription = "Open Sync Status & Diagnostics (${cloudSyncBadge.detail})",
                                                    tint = syncTint,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                            Text(
                                                text = cloudSyncBadge.label,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = syncTint
                                            )
                                        }
                                    }

                                    // 1-Tap Maker / Approver Role Toggle (Enterprise Maker-Checker)
                                    val isApproverOp = appSettings.activeOperatorMode.equals("APPROVER", ignoreCase = true)
                                    Surface(
                                        onClick = {
                                            val nextMode = if (isApproverOp) "MAKER" else "APPROVER"
                                            viewModel.updateEnterpriseSettings(operatorMode = nextMode)
                                            viewModel.showMessage("Operator mode: $nextMode")
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isApproverOp) t.successBg else t.warningBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isApproverOp) t.successInk.copy(alpha = 0.45f) else t.warningInk.copy(alpha = 0.45f)
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(end = 3.dp)
                                            .testTag("topbar_operator_mode_btn")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (isApproverOp) "APPR" else "MKR",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (isApproverOp) t.successInk else t.warningInk
                                            )
                                        }
                                    }

                                    // Global Approvals Inbox button with live pending badge
                                    Surface(
                                        onClick = { showApprovalsInbox = true },
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (pendingInboxCount > 0) t.warningBg else t.headerSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (pendingInboxCount > 0) t.warningInk.copy(alpha = 0.5f) else t.border
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(end = 3.dp)
                                            .testTag("topbar_approvals_inbox_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = GvplIcons.Check,
                                                contentDescription = "Open Approvals Inbox ($pendingInboxCount pending)",
                                                tint = if (pendingInboxCount > 0) t.warningInk else t.textPrimary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "$pendingInboxCount",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (pendingInboxCount > 0) t.warningInk else t.textPrimary
                                            )
                                        }
                                    }

                                    // 1-Tap PC / Mobile / Auto Mode Switcher
                                    if (appSettings.showTopBarQuickModeToggle) {
                                        Surface(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clickable {
                                                    val next = when (appSettings.displayMode) {
                                                        DisplayMode.AUTO -> DisplayMode.PC
                                                        DisplayMode.PC -> DisplayMode.MOBILE
                                                        DisplayMode.MOBILE -> DisplayMode.AUTO
                                                    }
                                                    onUpdateSettings { it.copy(displayMode = next) }
                                                    viewModel.showMessage("Display mode: ${next.label}")
                                                }
                                                .testTag("topbar_mode_toggle_btn"),
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isPcLayout) t.accentContainer else t.headerSurface,
                                            border = BorderStroke(1.dp, if (isPcLayout) t.accentBorder else t.border)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPcLayout) GvplIcons.DesktopPc else GvplIcons.MobilePhone,
                                                    contentDescription = "Switch PC or Mobile Mode",
                                                    tint = if (isPcLayout) t.accentPrimary else t.textPrimary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = when (appSettings.displayMode) {
                                                        DisplayMode.PC -> "PC"
                                                        DisplayMode.MOBILE -> "MOB"
                                                        DisplayMode.AUTO -> "AUTO"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isPcLayout) t.accentPrimary else t.textPrimary
                                                )
                                            }
                                        }
                                    }

                                    // Smart Command Palette & Global Search button
                                    IconButton(
                                        onClick = { showGlobalSearch = true },
                                        modifier = Modifier.testTag("topbar_command_palette_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.Search,
                                            contentDescription = "Open Smart Command Palette and Search",
                                            tint = if (showGlobalSearch) t.accentPrimary else t.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Universal Thermal QR / Barcode Lookup button
                                    IconButton(
                                        onClick = { showQrLookup = true },
                                        modifier = Modifier.testTag("topbar_qr_lookup_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.QrScan,
                                            contentDescription = "Universal QR and Barcode Lookup",
                                            tint = if (showQrLookup) t.accentPrimary else t.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Guideline (?) Contextual Section Guide button
                                    IconButton(
                                        onClick = { viewModel.openExplainDialog() },
                                        modifier = Modifier.testTag("topbar_guideline_explain_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.HelpBook,
                                            contentDescription = "Guideline - Open Section Guide",
                                            tint = if (showExplainDialog) t.accentPrimary else t.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Top-Bar GVPL Dost Screen Analysis & Report Copilot button
                                    Surface(
                                        onClick = { showScreenCopilot = !showScreenCopilot },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (showScreenCopilot) t.accentPrimary else t.headerSurface,
                                        border = BorderStroke(1.dp, if (showScreenCopilot) t.accentPrimary else t.border),
                                        modifier = Modifier
                                            .padding(end = 2.dp)
                                            .size(48.dp)
                                            .testTag("topbar_gemini_screen_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            GvplDostEmblem(
                                                size = 24.dp,
                                                mood = if (copilotGenerating) DostMascotMood.THINKING else DostMascotMood.WITTY,
                                                active = showScreenCopilot,
                                                description = "Open GVPL Dost Screen Copilot"
                                            )
                                        }
                                    }

                                    // Live Online Team Chat shortcut with unread count (priority) or green online badge
                                    IconButton(
                                        onClick = { viewModel.navigateTo(ErpDestination.TEAM_CHAT) },
                                        modifier = Modifier.testTag("topbar_team_chat_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = GvplIcons.TeamChat,
                                                contentDescription = if (unreadChatCount > 0) "Open Team Chat, $unreadChatCount unread messages" else "Open Online Team Chat",
                                                tint = when {
                                                    activeDestination == ErpDestination.TEAM_CHAT -> t.accentPrimary
                                                    unreadChatCount > 0 -> t.successInk
                                                    else -> t.textPrimary
                                                },
                                                modifier = Modifier.size(20.dp)
                                            )
                                            val showUnread = unreadChatCount > 0
                                            val badgeCount = if (showUnread) unreadChatCount else onlineStaffCount
                                            if (badgeCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(16.dp)
                                                        .clip(CircleShape)
                                                        .background(if (showUnread) t.dangerInk else t.successInk),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                                                        color = Color.White,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Smart Alerts Bell with live count badge
                                    IconButton(
                                        onClick = { viewModel.navigateTo(ErpDestination.ALERTS_CENTER) },
                                        modifier = Modifier.testTag("topbar_alerts_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = GvplIcons.BellAlert,
                                                contentDescription = "Smart Alerts Center",
                                                tint = if (activeAlertCount > 0) t.dangerInk else t.textPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            if (activeAlertCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(15.dp)
                                                        .clip(CircleShape)
                                                        .background(t.dangerInk),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = if (activeAlertCount > 9) "9+" else activeAlertCount.toString(),
                                                        color = Color.White,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // ERP Auto-Fix Diagnostics shortcut with issue count badge
                                    IconButton(
                                        onClick = { viewModel.openAutoFixDialog() },
                                        modifier = Modifier.testTag("topbar_autofix_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = GvplIcons.WrenchMaintenance,
                                                contentDescription = "ERP Health & Auto-Fix",
                                                tint = if (diagnosticIssues.isNotEmpty()) t.warningInk else t.textPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            if (diagnosticIssues.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(15.dp)
                                                        .clip(CircleShape)
                                                        .background(t.warningInk),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = if (diagnosticIssues.size > 9) "9+" else diagnosticIssues.size.toString(),
                                                        color = Color.White,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Financial Year Switcher (compact on phones)
                                    if (isWideViewport || !appSettings.showTopBarQuickModeToggle) {
                                        Box {
                                            Surface(
                                                modifier = Modifier
                                                    .clickable { showFyDropdown = true }
                                                    .testTag("fy_selector_btn"),
                                                shape = RoundedCornerShape(6.dp),
                                                color = t.headerSurface,
                                                border = BorderStroke(1.dp, t.border)
                                            ) {
                                                Text(
                                                    text = "FY $selectedFinancialYear",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = t.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showFyDropdown,
                                                onDismissRequest = { showFyDropdown = false },
                                                containerColor = t.cardSurface
                                            ) {
                                                availableFinancialYears.forEach { fy ->
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = if (fy == selectedFinancialYear) "FY $fy (Active)" else "FY $fy",
                                                                color = if (fy == selectedFinancialYear) t.accentPrimary else t.textPrimary,
                                                                fontWeight = if (fy == selectedFinancialYear) FontWeight.Bold else FontWeight.Normal
                                                            )
                                                        },
                                                        onClick = {
                                                            showFyDropdown = false
                                                            viewModel.requestFinancialYearChange(fy)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = { showQrScanner = true },
                                        modifier = Modifier.testTag("topbar_qr_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.QrScan,
                                            contentDescription = "Scan PRC QR code",
                                            tint = t.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.navigateTo(ErpDestination.APP_SETTINGS) },
                                        modifier = Modifier.testTag("topbar_settings_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.SettingsGear,
                                            contentDescription = "Open App Settings",
                                            tint = t.accentPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            )
                            HorizontalDivider(color = t.border)
                        }
                    }
                },
                bottomBar = {
                    if (!isPcLayout) {
                        Column {
                            HorizontalDivider(color = t.border)
                            NavigationBar(
                                containerColor = t.cardSurface,
                                windowInsets = WindowInsets.navigationBars,
                                tonalElevation = 0.dp
                            ) {
                                val bottomItems = listOf(
                                    Triple(ErpDestination.DASHBOARD, "Dashboard", GvplIcons.Dashboard),
                                    Triple(ErpDestination.STORE, "Store", GvplIcons.Store),
                                    Triple(ErpDestination.PRODUCTION, "Production", GvplIcons.Production),
                                    Triple(ErpDestination.QUALITY_NDT, "Quality", GvplIcons.QualityNdt)
                                )
                                bottomItems.forEach { (dest, label, icon) ->
                                    val selected = activeDestination == dest
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.navigateTo(dest) },
                                        modifier = Modifier.testTag("bottom_nav_${dest.name.lowercase()}"),
                                        icon = {
                                            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
                                        },
                                        label = {
                                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = t.accentPrimary,
                                            selectedTextColor = t.accentPrimary,
                                            indicatorColor = t.accentContainer,
                                            unselectedIconColor = t.textSecondary,
                                            unselectedTextColor = t.textSecondary
                                        )
                                    )
                                }
                                NavigationBarItem(
                                    selected = activeDestination !in listOf(
                                        ErpDestination.DASHBOARD,
                                        ErpDestination.STORE,
                                        ErpDestination.PRODUCTION,
                                        ErpDestination.QUALITY_NDT
                                    ),
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("bottom_nav_more"),
                                    icon = {
                                        Icon(GvplIcons.MoreGrid, contentDescription = "More modules", modifier = Modifier.size(20.dp))
                                    },
                                    label = {
                                        Text("More", style = MaterialTheme.typography.labelSmall)
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = t.accentPrimary,
                                        selectedTextColor = t.accentPrimary,
                                        indicatorColor = t.accentContainer,
                                        unselectedIconColor = t.textSecondary,
                                        unselectedTextColor = t.textSecondary
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    val currentIndianFy = remember { FinancialYearHelper.computeIndianFy() }
                    val isNonCurrentFy = selectedFinancialYear != currentIndianFy
                    if (isNonCurrentFy) {
                        Surface(
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("non_current_fy_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = GvplIcons.AlertTriangle,
                                    contentDescription = "Non-current Financial Year warning",
                                    tint = t.warningInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Viewing FY $selectedFinancialYear (${if (selectedFinancialYear < currentIndianFy) "Past" else "Future"} Year) — Transactions are filtered to this year.",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.warningInk,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.requestFinancialYearChange(currentIndianFy) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("switch_to_current_fy_btn")
                                ) {
                                    Text(
                                        text = "Switch to FY $currentIndianFy",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.warningInk
                                    )
                                }
                            }
                        }
                    }

                    if (!isPrimaryCloudTarget) {
                        Surface(
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("db_mismatch_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = GvplIcons.AlertTriangle,
                                    contentDescription = "Database mismatch warning",
                                    tint = t.warningInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Custom Cloud Target Active ($activeProjectId / $activeDatabaseId) — PC & Phone entries will not match Primary GVPL Cloud.",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.warningInk,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.resetToPrimaryCloudTarget() },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("reset_primary_cloud_btn")
                                ) {
                                    Text(
                                        text = "Reset Primary",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.warningInk
                                    )
                                }
                            }
                        }
                    }

                    val syncErrorSignature = remember(syncErrorInfo, syncErrorDetails) {
                        com.example.data.DashboardMetrics.buildSyncErrorSignature(
                            errorInfoCodes = syncErrorInfo.mapValues { it.value.code },
                            fallbackErrorKeys = syncErrorDetails.keys
                        )
                    }
                    LaunchedEffect(syncErrorSignature) {
                        if (syncErrorSignature.isBlank()) {
                            dismissedSyncBannerSignature = null
                        }
                    }
                    val showSyncErrorBanner = com.example.data.DashboardMetrics.shouldShowPartialSyncBanner(
                        currentSignature = syncErrorSignature,
                        dismissedSignature = dismissedSyncBannerSignature
                    )
                    if (showSyncErrorBanner && syncErrorDetails.isNotEmpty()) {
                        val firstErr = syncErrorDetails.entries.first()
                        val isAllFailed = cloudSyncBadge.level == CloudSyncLevel.ERROR
                        Surface(
                            color = if (isAllFailed) t.dangerBg else t.warningBg,
                            border = BorderStroke(1.dp, if (isAllFailed) t.dangerBorder else t.warningInk.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    syncDiagCopied = false
                                    showSyncDiagnosticsDialog = true
                                }
                                .testTag("sync_error_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = GvplIcons.AlertTriangle,
                                    contentDescription = "Partial sync issue",
                                    tint = if (isAllFailed) t.dangerInk else t.warningInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isAllFailed) {
                                        "Sync error on ${syncErrorDetails.size} collection(s) (${firstErr.key}). Tap for diagnostics."
                                    } else {
                                        "Partial Sync: ${syncErrorDetails.size} collection issue (${firstErr.key}). Other collections remain live."
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isAllFailed) t.dangerInk else t.warningInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        syncDiagCopied = false
                                        showSyncDiagnosticsDialog = true
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("retry_sync_banner_btn")
                                ) {
                                    Text(
                                        text = "Details",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isAllFailed) t.dangerInk else t.warningInk
                                    )
                                }
                                TextButton(
                                    onClick = { dismissedSyncBannerSignature = syncErrorSignature },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hide_sync_banner_btn")
                                ) {
                                    Text(
                                        text = "Hide",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isAllFailed) t.dangerInk else t.warningInk
                                    )
                                }
                            }
                        }
                    }

                    val isReadOnly = remember(session) { viewModel.isReadOnlySession() }
                    if (isReadOnly) {
                        Surface(
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("readonly_mode_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = GvplIcons.ShieldLock,
                                    contentDescription = "Read-Only Mode",
                                    tint = t.warningInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "READ-ONLY MODE — Viewing permitted only. Add, Edit, and Delete actions are blocked.",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.warningInk,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (sanitizedDocWarningCount > 0 && !dataHealthDismissed) {
                        Surface(
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Data Health Shield: Auto-sanitized $sanitizedDocWarningCount legacy cloud record(s) safely.",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.warningInk,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { dataHealthDismissed = true },
                                    modifier = Modifier.testTag("dismiss_data_health_btn")
                                ) {
                                    Icon(
                                        GvplIcons.CloseX,
                                        contentDescription = "Dismiss data health notice",
                                        tint = t.warningInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    val canUndoLastAutoFix = remember(lastAutoFixUndo, session) {
                        lastAutoFixUndo?.let { entry ->
                            session.isAdmin || (
                                com.example.data.AiActionExecutor.canUserWrite(session) &&
                                    entry.patches.all { patch ->
                                        val mod = com.example.data.ErpDiagnostics.collectionToModuleKey(patch.collectionName) ?: return@all false
                                        com.example.data.GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, mod, 'W')
                                    }
                                )
                        } ?: false
                    }

                    val healBannerText = lastSelfHealSummary
                    if (!healBannerText.isNullOrBlank()) {
                        Surface(
                            color = t.accentContainer,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_self_heal_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = healBannerText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.accentPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (lastAutoFixUndo != null && canUndoLastAutoFix) {
                                        TextButton(
                                            onClick = { viewModel.undoLastAutoFix() },
                                            enabled = !isApplyingAutoFix && !isSelfHealing,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ai_self_heal_undo_btn")
                                        ) {
                                            Text("Undo", color = t.accentPrimary, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(
                                        onClick = { viewModel.openAutoFixDialog() },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_self_heal_log_btn")
                                    ) {
                                        Text("Log", color = t.textPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                    IconButton(
                                        onClick = { viewModel.dismissLastSelfHealSummary() },
                                        modifier = Modifier.testTag("dismiss_self_heal_btn")
                                    ) {
                                        Icon(
                                            GvplIcons.CloseX,
                                            contentDescription = "Dismiss AI Self-Heal notice",
                                            tint = t.accentPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val returnCtx = pendingReturnContext
                    if (returnCtx != null) {
                        Surface(
                            color = t.accentContainer,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Creating master for ${returnCtx.fromLabel}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Button(
                                        onClick = { viewModel.returnFromMasterCreator() },
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .testTag("return_to_caller_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Return to ${returnCtx.fromLabel}", maxLines = 1)
                                    }
                                    IconButton(
                                        onClick = { viewModel.clearPendingReturnContext() },
                                        modifier = Modifier.testTag("dismiss_return_banner_btn")
                                    ) {
                                        Icon(GvplIcons.CloseX, contentDescription = "Dismiss return banner", tint = t.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when (activeDestination) {
                            ErpDestination.DASHBOARD -> DashboardScreen(
                                viewModel = viewModel,
                                onOpenAiAssistant = { showAiAssistant = true },
                                onOpenQrScanner = { showQrScanner = true },
                                onOpenGlobalSearch = { showGlobalSearch = true },
                                onCheckUpdatesNow = onCheckUpdatesNow,
                                onOpenApprovalsInbox = { showApprovalsInbox = true }
                            )
                            ErpDestination.TEAM_CHAT -> TeamChatScreen(viewModel)
                            ErpDestination.ALERTS_CENTER -> SmartAlertsScreen(
                                viewModel = viewModel,
                                appSettings = appSettings
                            )
                            ErpDestination.AI_ASSISTANT -> AiAssistantScreen(
                                viewModel = viewModel,
                                onOpenSettings = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
                                onOpenQrLookup = { showQrLookup = true }
                            )
                            ErpDestination.CONFIGURATION -> ConfigurationScreen(viewModel)
                            ErpDestination.ACCOUNT_MASTER -> AccountMasterScreen(viewModel)
                            ErpDestination.ITEM_MASTER -> ItemMasterScreen(viewModel)
                            ErpDestination.USER_MASTER -> UserMasterScreen(viewModel)
                            ErpDestination.PURCHASE -> PurchaseScreen(viewModel)
                            ErpDestination.STORE -> StoreScreen(viewModel, onOpenQrScanner = { showQrScanner = true })
                            ErpDestination.PRODUCTION -> ProductionScreen(
                                viewModel = viewModel,
                                initialQrQuery = qrLookupQuery,
                                onClearQrQuery = { qrLookupQuery = "" },
                                onOpenQrScanner = { showQrScanner = true }
                            )
                            ErpDestination.OUTSOURCE -> OutsourceScreen(viewModel)
                            ErpDestination.QUALITY_NDT -> QualityNdtScreen(viewModel)
                            ErpDestination.MAINTENANCE -> MaintenanceSuiteScreen(viewModel)
                            ErpDestination.SALES -> SalesSuiteScreen(viewModel)
                            ErpDestination.ACCOUNTS_BILLING -> AccountsBillingScreen(viewModel)
                            ErpDestination.NPD -> NpdScreen(viewModel)
                            ErpDestination.PACKING_DISPATCH -> PackingDispatchScreen(viewModel)
                            ErpDestination.REPORTS -> ReportHubScreen(viewModel)
                            ErpDestination.COMPLETED_ARCHIVE -> CompletedArchiveScreen(viewModel)
                            ErpDestination.OPERATIONS_LOG -> OperationsLogScreen(
                                viewModel = viewModel,
                                appSettings = appSettings,
                                isPcLayout = isPcLayout
                            )
                            ErpDestination.ENGINEERING_TOOLS -> EngineeringToolsScreen(viewModel)
                            ErpDestination.AI_SETTINGS -> AiSettingsScreen(
                                viewModel = viewModel,
                                onOpenAiAssistant = { showAiAssistant = true }
                            )
                            ErpDestination.APP_SETTINGS -> AppSettingsScreen(
                                viewModel = viewModel,
                                settings = appSettings,
                                onUpdateSettings = onUpdateSettings,
                                onResetSettings = onResetSettings,
                                onCheckUpdatesNow = onCheckUpdatesNow,
                                onLockNow = onLockNow,
                                onSignOut = {
                                    viewModel.requestConfirm(
                                        title = "Sign Out?",
                                        message = "Do you want to sign out of ${session.member?.displayName ?: "your GVPL account"}?",
                                        confirmLabel = "Yes, Sign Out",
                                        cancelLabel = "No, Stay",
                                        tone = ConfirmTone.DANGER,
                                        onConfirm = onSignOut
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        if (isPcLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (desktopSidebarExpanded) {
                    ErpSidebarContent(
                        activeDestination = activeDestination,
                        userName = session.member?.displayName ?: "GVPL Staff",
                        userRole = session.member?.role ?: "staff",
                        financialYear = selectedFinancialYear,
                        availableFinancialYears = availableFinancialYears,
                        alertCount = activeAlertCount,
                        onlineCount = onlineStaffCount,
                        unreadChatCount = unreadChatCount,
                        pendingApprovalCount = if (session.isAdmin) pendingApprovalCount else 0,
                        onSelect = navigateAndCloseDrawer,
                        onOpenAi = { showAiAssistant = true },
                        onSwitchFy = { fy -> viewModel.requestFinancialYearChange(fy) },
                        onSignOut = {
                            viewModel.requestConfirm(
                                title = "Sign Out?",
                                message = "Do you want to sign out of ${session.member?.displayName ?: "your GVPL account"}?",
                                confirmLabel = "Yes, Sign Out",
                                cancelLabel = "No, Stay",
                                tone = ConfirmTone.DANGER,
                                onConfirm = onSignOut
                            )
                        },
                        canAccessDestination = { dest -> viewModel.canAccessDestination(dest) },
                        modifier = Modifier
                            .width(sidebarWidth)
                            .fillMaxHeight()
                    )
                    VerticalDivider(color = t.border)
                }
                Box(modifier = Modifier.weight(1f)) {
                    mainScaffold()
                }
                if (showScreenCopilot) {
                    GeminiScreenCopilotSheet(
                        viewModel = viewModel,
                        isPcLayout = true,
                        onOpenAiSettings = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
                        onOpenQrLookup = { showQrLookup = true },
                        onDismiss = { showScreenCopilot = false }
                    )
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = t.cardSurface,
                        modifier = Modifier.width(292.dp)
                    ) {
                        ErpSidebarContent(
                            activeDestination = activeDestination,
                            userName = session.member?.displayName ?: "GVPL Staff",
                            userRole = session.member?.role ?: "staff",
                            financialYear = selectedFinancialYear,
                            availableFinancialYears = availableFinancialYears,
                            alertCount = activeAlertCount,
                            onlineCount = onlineStaffCount,
                            unreadChatCount = unreadChatCount,
                            pendingApprovalCount = if (session.isAdmin) pendingApprovalCount else 0,
                            onSelect = navigateAndCloseDrawer,
                            onOpenAi = {
                                scope.launch { drawerState.close() }
                                showAiAssistant = true
                            },
                            onSwitchFy = { fy -> viewModel.requestFinancialYearChange(fy) },
                            onSignOut = {
                                scope.launch { drawerState.close() }
                                viewModel.requestConfirm(
                                    title = "Sign Out?",
                                    message = "Do you want to sign out of ${session.member?.displayName ?: "your GVPL account"}?",
                                    confirmLabel = "Yes, Sign Out",
                                    cancelLabel = "No, Stay",
                                    tone = ConfirmTone.DANGER,
                                    onConfirm = onSignOut
                                )
                            },
                            canAccessDestination = { dest -> viewModel.canAccessDestination(dest) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    mainScaffold()
                    if (showScreenCopilot) {
                        GeminiScreenCopilotSheet(
                            viewModel = viewModel,
                            isPcLayout = false,
                            onOpenAiSettings = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
                            onOpenQrLookup = { showQrLookup = true },
                            onDismiss = { showScreenCopilot = false }
                        )
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onCodeResolved = { code ->
                showQrScanner = false
                qrLookupQuery = code
                if (appSettings.quickQrJumpToProduction) {
                    viewModel.navigateTo(ErpDestination.PRODUCTION)
                }
                viewModel.showMessage("Resolved code: $code")
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showQrLookup) {
        UniversalQrLookupDialog(
            viewModel = viewModel,
            initialCode = qrLookupQuery,
            onOpenCameraScanner = { showQrScanner = true },
            onDismiss = { showQrLookup = false }
        )
    }

    if (showAiAssistant) {
        AiAssistantDialog(
            viewModel = viewModel,
            onOpenSettings = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
            onOpenQrLookup = { showQrLookup = true },
            onDismiss = { showAiAssistant = false }
        )
    }

    if (showExplainDialog) {
        ExplainSectionDialog(
            activeDestination = activeDestination,
            subSectionHint = screenSubSectionHint,
            onAskDostLive = { promptText -> viewModel.askDostOnScreen(promptText) },
            onDismiss = { viewModel.dismissExplainDialog() }
        )
    }

    if (showGlobalSearch) {
        SmartCommandPaletteDialog(
            viewModel = viewModel,
            onNavigate = { dest, subSection -> viewModel.navigateTo(dest, subSection = subSection) },
            onRunAiPrompt = { promptText -> viewModel.askDostOnScreen(promptText) },
            onOpenTrainAi = { showTrainAiDialog = true },
            onOpenAutoFix = { viewModel.openAutoFixDialog() },
            onOpenGuideline = { viewModel.openExplainDialog() },
            onDismiss = { showGlobalSearch = false }
        )
    }

    if (showTrainAiDialog) {
        TrainMyAiDialog(
            viewModel = viewModel,
            onDismiss = { showTrainAiDialog = false }
        )
    }

    if (showApprovalsInbox) {
        ApprovalsInboxDialog(
            viewModel = viewModel,
            onDismiss = { showApprovalsInbox = false }
        )
    }

    if (showOnboardingTour) {
        OnboardingTourDialog(
            profile = activeOnboardingProfile,
            onJumpToDestination = { dest -> viewModel.navigateTo(dest) },
            onSkipOrComplete = {
                OnboardingTourEngine.markTourCompleted(shellContext, activeOnboardingUid)
                showOnboardingTour = false
            }
        )
    }

    if (showSyncDiagnosticsDialog) {
        val diagContext = LocalContext.current
        val currentDiagSig = remember(syncErrorInfo, syncErrorDetails) {
            com.example.data.DashboardMetrics.buildSyncErrorSignature(
                errorInfoCodes = syncErrorInfo.mapValues { it.value.code },
                fallbackErrorKeys = syncErrorDetails.keys
            )
        }
        val isBannerCurrentlyHidden = currentDiagSig.isNotBlank() && dismissedSyncBannerSignature == currentDiagSig
        AlertDialog(
            onDismissRequest = { showSyncDiagnosticsDialog = false },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Sync Status & Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(cloudSyncBadge.detail, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.rowStripe,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                "Network: ${if (isDeviceOffline) "Offline (auto-reconnecting)" else "Online"}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDeviceOffline) t.warningInk else t.successInk
                            )
                            Text("Database: $activeDatabaseId", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            Text("Project: $activeProjectId", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            Text("Workspace: ${ErpConstants.WORKSPACE_ID}  •  FY: $selectedFinancialYear", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            Text("Last Server Sync: ${lastServerSyncAt ?: "Not yet verified"}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            Text(
                                "Pending Writes: $pendingSyncCount  •  Cached Streams: $fromCacheCount  •  Coerced Legacy Docs: $sanitizedDocWarningCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary
                            )
                            val openCircuits = remember(showSyncDiagnosticsDialog) {
                                com.example.data.NetworkResilience.circuitBreaker.openCircuitsSnapshot()
                            }
                            val obs = remember(showSyncDiagnosticsDialog, openCircuits) {
                                com.example.data.AppObservability.tracker.snapshot(openCircuits)
                            }
                            val idem = remember(showSyncDiagnosticsDialog) {
                                viewModel.idempotencySummary()
                            }
                            Text(
                                "Telemetry: ${obs.totalOps} ops • p50 ${obs.p50Ms}ms • p95 ${obs.p95Ms}ms • Slow(>=800ms): ${obs.slowOps} • Errs: ${obs.errorOps} • Deduped: ${idem.dedupedHits}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (obs.slowOps > 0 || obs.errorOps > 0) t.warningInk else t.textSecondary
                            )
                            if (obs.openCircuits.isNotEmpty()) {
                                Text(
                                    "Open Circuits: ${obs.openCircuits.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.dangerInk
                                )
                            }
                        }
                    }

                    if (syncErrorInfo.isEmpty() && syncErrorDetails.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.successBg,
                            border = BorderStroke(1.dp, t.successInk.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "All 34 synced collections are healthy with no active errors.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.successInk,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else {
                        Text(
                            "Failing Collections (${syncErrorInfo.size.coerceAtLeast(syncErrorDetails.size)})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = t.dangerInk
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val entries = if (syncErrorInfo.isNotEmpty()) {
                                syncErrorInfo.values.map { Triple(it.collectionName, "${it.code} • ${it.timestamp}", it.message) }
                            } else {
                                syncErrorDetails.entries.map { Triple(it.key, "ERROR", it.value) }
                            }
                            entries.forEach { (colName, meta, msg) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.dangerBg,
                                    border = BorderStroke(1.dp, t.dangerBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("$colName ($meta)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = t.dangerInk)
                                        Text(msg, style = MaterialTheme.typography.bodySmall, color = t.textPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    val latestHeal = selfHealActivity.firstOrNull()
                    if (latestHeal != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.accentContainer,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "Last AI Self-Heal (${latestHeal.timestamp} • ${latestHeal.trigger.name.replace('_', ' ')})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = t.accentPrimary
                                )
                                Text(
                                    latestHeal.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textPrimary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                val cb = diagContext.getSystemService(android.content.ClipboardManager::class.java)
                                cb?.setPrimaryClip(
                                    android.content.ClipData.newPlainText(
                                        "GVPL Sync Diagnostics",
                                        viewModel.buildSyncDiagnosticsText()
                                    )
                                )
                                syncDiagCopied = true
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sync_diag_copy_btn")
                        ) {
                            Text(
                                when {
                                    syncDiagCopied -> "Copied"
                                    isBannerCurrentlyHidden -> "Copy"
                                    else -> "Copy Diagnostics"
                                },
                                maxLines = 1
                            )
                        }
                        if (isBannerCurrentlyHidden) {
                            TextButton(
                                onClick = { dismissedSyncBannerSignature = null },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sync_diag_show_banner_btn")
                            ) {
                                Text("Show Banner", maxLines = 1)
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { showSyncDiagnosticsDialog = false },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Close", maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.runAiSelfHeal(
                                    trigger = com.example.data.SelfHealTrigger.SYNC_RECOVERY,
                                    silent = false,
                                    retryFailedListeners = true
                                )
                            },
                            enabled = !isForceSyncing && !isSelfHealing,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_diag_self_heal_btn"),
                            border = BorderStroke(1.dp, t.accentPrimary)
                        ) {
                            Text(if (isSelfHealing) "Healing..." else "Auto-Heal", maxLines = 1)
                        }
                        Button(
                            onClick = { viewModel.forceCloudResync(manual = true) },
                            enabled = !isForceSyncing && !isSelfHealing,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_diag_force_sync_btn")
                        ) {
                            Text(if (isForceSyncing) "Syncing..." else "Force Sync", maxLines = 1)
                        }
                    }
                }
            }
        )
    }

    val activeBlocker = deleteBlockerState
    if (activeBlocker != null) {
        LinkedRecordsBlockerDialog(
            state = activeBlocker,
            isAdmin = session.isAdmin,
            onForceDelete = if (session.isAdmin && !activeBlocker.mode.equals("REVERSE", ignoreCase = true)) {
                ({ viewModel.forceDeleteBlockedRecord() })
            } else {
                null
            },
            onJumpToRecord = { link ->
                viewModel.dismissDeleteBlocker()
                viewModel.navigateTo(link.targetDestination, link.targetSubSection)
            },
            onDismiss = { viewModel.dismissDeleteBlocker() }
        )
    }

    if (showAutoFixDialog) {
        val autoFixAuditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
        val canUndoLast = lastAutoFixUndo?.let { entry ->
            session.isAdmin || (
                com.example.data.AiActionExecutor.canUserWrite(session) &&
                    entry.patches.all { patch ->
                        val mod = com.example.data.ErpDiagnostics.collectionToModuleKey(patch.collectionName) ?: return@all false
                        com.example.data.GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, mod, 'W')
                    }
                )
        } ?: false
        AutoFixDiagnosticsDialog(
            issues = diagnosticIssues,
            isApplying = isApplyingAutoFix,
            lastUndo = lastAutoFixUndo,
            auditLogs = autoFixAuditLogs,
            canApplyIssue = { issue -> com.example.data.ErpDiagnostics.canApplyIssue(issue, session) },
            canUndoLast = canUndoLast,
            selfHealActivity = selfHealActivity,
            isSelfHealing = isSelfHealing,
            onRunSelfHeal = {
                viewModel.runAiSelfHeal(
                    trigger = com.example.data.SelfHealTrigger.MANUAL,
                    silent = false,
                    retryFailedListeners = true
                )
            },
            onApplyFixes = { ids -> viewModel.applyAutoFixIssues(ids) },
            onUndoLast = { viewModel.undoLastAutoFix() },
            onClose = { viewModel.closeAutoFixDialog() }
        )
    }

    var pendingPinConfirmAction by remember { mutableStateOf(false) }
    val activeConfirm = confirmationRequest
    if (activeConfirm != null) {
        if (pendingPinConfirmAction && appSettings.pinLockEnabled && appSettings.pinHash.isNotBlank()) {
            VerifyPinDialog(
                title = "Verify PIN to Delete",
                description = "Enter your 4 to 6 digit security PIN to confirm '${activeConfirm.title}'.",
                expectedPinHash = appSettings.pinHash,
                failedAttempts = appSettings.pinFailedAttempts,
                lockoutUntilMs = appSettings.pinLockoutUntilMs,
                onLockoutChanged = { tries, until ->
                    onUpdateSettings { it.copy(pinFailedAttempts = tries, pinLockoutUntilMs = until) }
                },
                confirmLabel = "Verify & Proceed",
                onDismiss = {
                    pendingPinConfirmAction = false
                    viewModel.dismissPendingAction()
                },
                onVerified = {
                    pendingPinConfirmAction = false
                    viewModel.confirmPendingAction()
                }
            )
        } else {
            ErpConfirmDialog(
                request = activeConfirm,
                onConfirm = {
                    val needsPin = activeConfirm.tone == ConfirmTone.DANGER &&
                        appSettings.pinLockEnabled &&
                        appSettings.pinHash.isNotBlank() &&
                        appSettings.requirePinForDelete
                    if (needsPin) {
                        pendingPinConfirmAction = true
                    } else {
                        viewModel.confirmPendingAction()
                    }
                },
                onDismiss = {
                    pendingPinConfirmAction = false
                    viewModel.dismissPendingAction()
                }
            )
        }
    }
    }
}

@Composable
private fun UndoDeleteBannerStack(
    pendingDeletes: List<PendingDeleteEntry>,
    onUndo: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(pendingDeletes.isNotEmpty()) {
        if (pendingDeletes.isNotEmpty()) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(80L)
            }
        }
    }

    AnimatedVisibility(
        visible = pendingDeletes.isNotEmpty(),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            pendingDeletes.forEach { entry ->
                val remainingMs = (entry.expiresAtMillis - nowMillis).coerceIn(0L, 3000L)
                val secondsLeft = ceil(remainingMs / 1000.0).toInt().coerceIn(1, 3)
                val progress = (remainingMs / 3000f).coerceIn(0f, 1f)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (t.isDark) Color(0xFF1E293B) else Color(0xFF0F172A),
                    border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.7f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("undo_delete_banner_${entry.docId}")
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.TrashDelete,
                                contentDescription = "Pending delete",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Deleted ${entry.label}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Removing from cloud in ${secondsLeft}s...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFCBD5E1),
                                    maxLines = 1
                                )
                            }
                            TextButton(
                                onClick = { onUndo(entry.token) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("undo_delete_btn"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "UNDO",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFFFBBF24)
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                            color = Color(0xFFFBBF24),
                            trackColor = Color(0xFF334155)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErpSidebarContent(
    activeDestination: ErpDestination,
    userName: String,
    userRole: String,
    financialYear: String,
    availableFinancialYears: List<String>,
    alertCount: Int,
    onlineCount: Int,
    unreadChatCount: Int = 0,
    pendingApprovalCount: Int,
    onSelect: (ErpDestination) -> Unit,
    onOpenAi: () -> Unit,
    onSwitchFy: (String) -> Unit,
    onSignOut: () -> Unit,
    canAccessDestination: (ErpDestination) -> Boolean = { true },
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Column(
        modifier = modifier
            .background(t.cardSurface)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.size(44.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.gvpl_logo),
                    contentDescription = "GVPL Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.padding(6.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("GVPL Nexus ERP", style = MaterialTheme.typography.titleMedium, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("v${BuildConfig.VERSION_NAME} • FY $financialYear", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Quick FY switcher + AI Assistant shortcut inside Drawer/Sidebar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableFinancialYears.forEach { fy ->
                    val selected = fy == financialYear
                    Surface(
                        modifier = Modifier
                            .clickable { onSwitchFy(fy) },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) t.accentContainer else t.headerSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentBorder else t.border)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "FY $fy",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) t.accentPrimary else t.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Surface(
                modifier = Modifier
                    .clickable(onClick = onOpenAi)
                    .testTag("drawer_ai_btn"),
                shape = RoundedCornerShape(6.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(GvplIcons.AiAssistant, contentDescription = "AI Assistant", tint = t.accentPrimary, modifier = Modifier.size(14.dp))
                    Text("AI", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                }
            }
        }

        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(4.dp))

        val grouped = ErpDestination.entries.filter(canAccessDestination).groupBy { it.group }
        grouped.forEach { (groupTitle, destinations) ->
            Text(
                text = groupTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = t.textMeta,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp)
            )
            destinations.forEach { dest ->
                val selected = dest == activeDestination
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clickable { onSelect(dest) }
                        .testTag("drawer_nav_${dest.name.lowercase()}"),
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) t.accentContainer else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, t.accentBorder) else null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = iconForDestination(dest),
                            contentDescription = null,
                            tint = if (selected) t.accentPrimary else t.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = dest.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) t.accentPrimary else t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (dest == ErpDestination.ALERTS_CENTER && alertCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.dangerInk
                            ) {
                                Text(
                                    text = alertCount.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        } else if (dest == ErpDestination.TEAM_CHAT && (unreadChatCount > 0 || onlineCount > 0)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (unreadChatCount > 0) t.dangerInk else t.successInk
                            ) {
                                Text(
                                    text = if (unreadChatCount > 0) {
                                        if (unreadChatCount > 99) "99+" else unreadChatCount.toString()
                                    } else {
                                        "$onlineCount ON"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        } else if (dest == ErpDestination.USER_MASTER && pendingApprovalCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.warningInk
                            ) {
                                Text(
                                    text = "$pendingApprovalCount REQ",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(userName, style = MaterialTheme.typography.labelMedium, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Role: ${userRole.uppercase()}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
            }
            IconButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("drawer_sign_out_btn")
            ) {
                Icon(GvplIcons.SignOut, contentDescription = "Sign out", tint = t.dangerInk, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun iconForDestination(dest: ErpDestination): ImageVector = when (dest) {
    ErpDestination.DASHBOARD -> GvplIcons.Dashboard
    ErpDestination.TEAM_CHAT -> GvplIcons.TeamChat
    ErpDestination.ALERTS_CENTER -> GvplIcons.BellAlert
    ErpDestination.AI_ASSISTANT -> GvplIcons.AiAssistant
    ErpDestination.CONFIGURATION -> GvplIcons.Configuration
    ErpDestination.ACCOUNT_MASTER -> GvplIcons.Accounts
    ErpDestination.ITEM_MASTER -> GvplIcons.ItemMaster
    ErpDestination.USER_MASTER -> GvplIcons.UserMaster
    ErpDestination.PURCHASE -> GvplIcons.Purchase
    ErpDestination.STORE -> GvplIcons.Store
    ErpDestination.PRODUCTION -> GvplIcons.Production
    ErpDestination.OUTSOURCE -> GvplIcons.Outsource
    ErpDestination.QUALITY_NDT -> GvplIcons.QualityNdt
    ErpDestination.MAINTENANCE -> GvplIcons.WrenchMaintenance
    ErpDestination.SALES -> GvplIcons.SalesOrder
    ErpDestination.ACCOUNTS_BILLING -> GvplIcons.Accounts
    ErpDestination.NPD -> GvplIcons.NpdSpark
    ErpDestination.PACKING_DISPATCH -> GvplIcons.PackingDispatch
    ErpDestination.REPORTS -> GvplIcons.ReportChart
    ErpDestination.COMPLETED_ARCHIVE -> GvplIcons.AuditHistory
    ErpDestination.OPERATIONS_LOG -> GvplIcons.AttendanceLog
    ErpDestination.ENGINEERING_TOOLS -> GvplIcons.CalculatorTools
    ErpDestination.AI_SETTINGS -> GvplIcons.AiAssistant
    ErpDestination.APP_SETTINGS -> GvplIcons.SettingsGear
}
