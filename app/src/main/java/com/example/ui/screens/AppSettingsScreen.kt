package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.auth.getInstalledApkSha1
import com.example.auth.reauthenticateWithGoogleErp
import com.example.data.AccentPalette
import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsRepository
import com.example.data.AppSettingsState
import com.example.data.DensityMode
import com.example.data.DisplayMode
import com.example.data.EnterpriseSecurityGuards
import com.example.data.ErpDestination
import com.example.data.OrientationLock
import com.example.data.Phase4Engines
import com.example.data.PresenceEngine
import com.example.data.ScreenCopilotLanguage
import com.example.data.SettingsResetCategory
import com.example.data.StepUpChallengeType
import com.example.data.StepUpSensitivity
import com.example.data.ThemeMode
import com.example.data.UploadFileKind
import com.example.ui.components.AdminDiagnosticsCard
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.updater.GitHubUpdater
import com.example.updater.ReleaseUpdateInfo
import com.example.viewmodel.ErpViewModel
import java.io.File
import java.util.Calendar
import kotlin.math.roundToInt

@Composable
fun AppSettingsScreen(
    viewModel: ErpViewModel,
    settings: AppSettingsState,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onResetSettings: () -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var activeCategory by remember { mutableStateOf("DISPLAY") }
    var showPinDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var pendingPinVerify by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var cacheRefreshKey by remember { mutableStateOf(0) }
    var notifPermissionGranted by remember(context) {
        mutableStateOf(GitHubUpdater.hasNotificationPermission(context))
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifPermissionGranted = granted
        viewModel.showMessage(
            if (granted) "Notification permission enabled for GitHub update alerts."
            else "Notification permission denied. Enable it in Android Settings to receive background update alerts."
        )
    }

    val installedSha1 = remember(context) { getInstalledApkSha1(context) ?: "Unavailable" }
    val legacyFlags by viewModel.legacyFlags.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val presenceSessions by viewModel.presenceSessions.collectAsStateWithLifecycle()
    val diagnosticIssues by viewModel.diagnosticIssues.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val allValveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val fromCacheCount by viewModel.fromCacheCollectionCount.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val activeDatabaseId by viewModel.activeDatabaseId.collectAsStateWithLifecycle()
    val activeProfileName by viewModel.activeProfileName.collectAsStateWithLifecycle()
    val isPrimaryCloudTarget by viewModel.isPrimaryCloudTarget.collectAsStateWithLifecycle()
    val lastServerSyncAt by viewModel.lastServerSyncAt.collectAsStateWithLifecycle()
    val syncErrorDetails by viewModel.syncErrorDetails.collectAsStateWithLifecycle()

    fun requireStepUp(action: String, sensitivity: StepUpSensitivity, onAuthorized: () -> Unit) {
        val hasPin = settings.pinLockEnabled && settings.pinHash.isNotBlank()
        val decision = EnterpriseSecurityGuards.resolveStepUpDecision(
            action = action,
            sensitivity = sensitivity,
            hasPinConfigured = hasPin,
            isAdmin = session.isAdmin
        )
        when (decision.required) {
            StepUpChallengeType.NONE -> onAuthorized()
            StepUpChallengeType.PIN -> {
                pendingPinVerify = Triple(action, decision.reason, onAuthorized)
            }
            StepUpChallengeType.GOOGLE_REAUTH -> {
                reauthenticateWithGoogleErp(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = onAuthorized,
                    onError = { err -> viewModel.showMessage(err) },
                    onCancelled = { viewModel.showMessage("Verification cancelled.") }
                )
            }
            StepUpChallengeType.DENIED -> {
                viewModel.showMessage(decision.reason)
            }
        }
    }

    fun requirePinThen(title: String, description: String, action: () -> Unit) {
        if (settings.pinLockEnabled && settings.pinHash.isNotBlank()) {
            pendingPinVerify = Triple(title, description, action)
        } else {
            action()
        }
    }

    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var showFyRolloverConfirm by remember { mutableStateOf(false) }
    var showGoLiveCleanupDialog by remember { mutableStateOf(false) }
    var goLiveIncludeMasters by remember { mutableStateOf(false) }
    var goLiveConfirmText by remember { mutableStateOf("") }

    val jsonRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val readResult = runCatching {
                val mimeType = context.contentResolver.getType(uri)
                val fileName = runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "backup.json"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read selected JSON backup file.")
                val check = EnterpriseSecurityGuards.validateUploadFile(
                    fileName = fileName,
                    mimeType = mimeType,
                    bytes = bytes,
                    allowedKinds = setOf(UploadFileKind.JSON),
                    maxBytes = 32L * 1024L * 1024L
                )
                if (!check.valid) {
                    error(check.reason)
                }
                bytes.toString(Charsets.UTF_8)
            }
            readResult.fold(
                onSuccess = { json ->
                    if (json.isNotBlank()) {
                        pendingRestoreJson = json
                    } else {
                        viewModel.showMessage("Selected JSON backup file is empty.")
                    }
                },
                onFailure = { err ->
                    viewModel.showMessage(err.localizedMessage ?: "Could not read selected JSON backup file.")
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GvplCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Settings & System Control",
                            style = MaterialTheme.typography.titleLarge,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Display, PC Mode, GitHub Auto-Updater, Alerts, PIN Security, Print & Cloud Backup",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(
                        label = "v${BuildConfig.VERSION_NAME}",
                        tone = BadgeTone.INFO
                    )
                }
            }
        }

        item {
            FilterChipStrip(
                options = listOf(
                    "DISPLAY" to "Display & PC Mode",
                    "STORAGE" to "Storage & Plans",
                    "UPDATES" to "GitHub Updates",
                    "ALERTS" to "Smart Alerts",
                    "SECURITY" to "Security & PIN",
                    "PRINT" to "Print & Export",
                    "DEFAULTS" to "ERP & Backup"
                ),
                selectedKey = activeCategory,
                onSelect = { activeCategory = it },
                testTagPrefix = "settings_cat"
            )
        }

        when (activeCategory) {
            "STORAGE" -> {
                item {
                    StorageAndPlansHubSection(
                        viewModel = viewModel,
                        settings = settings,
                        onUpdateSettings = onUpdateSettings
                    )
                }
            }

            "DISPLAY" -> {
                item {
                    SettingsSectionCard(
                        title = "Screen Mode & Auto Resolution",
                        subtitle = "Switch between Mobile and full desktop PC Mode on any phone or tablet."
                    ) {
                        SettingsOptionChips(
                            label = "Layout Mode",
                            options = DisplayMode.entries.map { it.name to it.label },
                            selectedKey = settings.displayMode.name,
                            onSelect = { key ->
                                onUpdateSettings { it.copy(displayMode = DisplayMode.valueOf(key)) }
                            },
                            testTagPrefix = "set_display_mode"
                        )
                        SettingsSliderRow(
                            label = "UI Zoom / Resolution Scale",
                            valueText = "${(settings.uiScale * 100).roundToInt()}%",
                            value = settings.uiScale,
                            valueRange = 0.75f..1.20f,
                            steps = 8,
                            onValueChange = { v -> onUpdateSettings { it.copy(uiScale = v) } }
                        )
                        SettingsSliderRow(
                            label = "Text / Font Scale",
                            valueText = "${(settings.fontScale * 100).roundToInt()}%",
                            value = settings.fontScale,
                            valueRange = 0.85f..1.30f,
                            steps = 8,
                            onValueChange = { v -> onUpdateSettings { it.copy(fontScale = v) } }
                        )
                        SettingsOptionChips(
                            label = "Information Density",
                            options = DensityMode.entries.map { it.name to it.label },
                            selectedKey = settings.densityMode.name,
                            onSelect = { key ->
                                onUpdateSettings { it.copy(densityMode = DensityMode.valueOf(key)) }
                            },
                            testTagPrefix = "set_density"
                        )
                        SettingsOptionChips(
                            label = "Screen Orientation Lock",
                            options = OrientationLock.entries.map { it.name to it.label },
                            selectedKey = settings.orientationLock.name,
                            onSelect = { key ->
                                onUpdateSettings { it.copy(orientationLock = OrientationLock.valueOf(key)) }
                            },
                            testTagPrefix = "set_orientation"
                        )
                    }
                }

                item {
                    SettingsSectionCard(
                        title = "Appearance & Theme",
                        subtitle = "Choose Light or Dark theme and GVPL accent palette."
                    ) {
                        SettingsOptionChips(
                            label = "Theme Mode",
                            options = ThemeMode.entries.map { it.name to it.label },
                            selectedKey = settings.themeMode.name,
                            onSelect = { key ->
                                onUpdateSettings { it.copy(themeMode = ThemeMode.valueOf(key)) }
                            },
                            testTagPrefix = "set_theme"
                        )
                        SettingsOptionChips(
                            label = "Accent Color Palette",
                            options = AccentPalette.entries.map { it.name to it.label },
                            selectedKey = settings.accentPalette.name,
                            onSelect = { key ->
                                onUpdateSettings { it.copy(accentPalette = AccentPalette.valueOf(key)) }
                            },
                            testTagPrefix = "set_accent"
                        )
                        SettingsSwitchRow(
                            title = "Top Bar Quick PC/Mobile Toggle",
                            subtitle = "Show 1-tap PC/Mobile switcher right in the header bar",
                            checked = settings.showTopBarQuickModeToggle,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showTopBarQuickModeToggle = v) } },
                            testTag = "sw_topbar_mode"
                        )
                        SettingsSwitchRow(
                            title = "PC Mode Sidebar Open by Default",
                            subtitle = "Keep desktop navigation rail expanded on launch",
                            checked = settings.pcSidebarDefaultOpen,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(pcSidebarDefaultOpen = v) } },
                            testTag = "sw_pc_sidebar"
                        )
                        SettingsSwitchRow(
                            title = "Keep Screen Awake on Shop Floor",
                            subtitle = "Prevent device sleep during PRC monitoring or QC tests",
                            checked = settings.keepScreenAwake,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(keepScreenAwake = v) } },
                            testTag = "sw_keep_awake"
                        )
                        SettingsSwitchRow(
                            title = "High-Contrast Structural Borders",
                            subtitle = "Crisper card and table grid lines for bright factory lighting",
                            checked = settings.highContrastBorders,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(highContrastBorders = v) } },
                            testTag = "sw_high_contrast"
                        )
                        SettingsSwitchRow(
                            title = "Show Status Badge Icons",
                            subtitle = "Display directional icons inside status pills",
                            checked = settings.showStatusIcons,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showStatusIcons = v) } },
                            testTag = "sw_status_icons"
                        )
                        SettingsSwitchRow(
                            title = "Compact Indian Number Format (L / Cr)",
                            subtitle = "Abbreviate large totals like INR 4.25 L or 1.10 Cr",
                            checked = settings.showCompactNumbers,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showCompactNumbers = v) } },
                            testTag = "sw_compact_nums"
                        )
                        SettingsSwitchRow(
                            title = "Show Currency Decimals (.00)",
                            subtitle = "Display exact paise / decimal values in rates & invoices",
                            checked = settings.showCurrencyDecimals,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showCurrencyDecimals = v) } },
                            testTag = "sw_decimals"
                        )
                        SettingsSwitchRow(
                            title = "Smooth UI Transitions",
                            subtitle = "Enable subtle screen transitions and feedback animations",
                            checked = settings.enableAnimations,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(enableAnimations = v) } },
                            testTag = "sw_animations"
                        )
                        SettingsSwitchRow(
                            title = "Compact Action Menu (Collapse Row Buttons)",
                            subtitle = "Collapse table & card row action buttons into one Actions menu",
                            checked = settings.compactActionMenu,
                            onCheckedChange = { v ->
                                onUpdateSettings { it.copy(compactActionMenu = v) }
                                viewModel.showMessage(
                                    if (v) "Compact Action Menu enabled."
                                    else "Compact Action Menu disabled — showing full action buttons."
                                )
                            },
                            testTag = "sw_compact_actions"
                        )
                        OutlinedButton(
                            onClick = { viewModel.requestReplayOnboardingTour() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_replay_onboarding_tour"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Icon(
                                imageVector = GvplIcons.ChevronRight,
                                contentDescription = null,
                                tint = t.accentPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Replay Role Onboarding Tour",
                                color = t.textPrimary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        ResetCategoryButton(
                            category = SettingsResetCategory.DISPLAY,
                            onReset = {
                                onUpdateSettings { AppSettingsEngine.resetCategory(it, SettingsResetCategory.DISPLAY) }
                                viewModel.showMessage("Reset Display & Theme settings to default.")
                            }
                        )
                    }
                }
            }

            "UPDATES" -> {
                item {
                    SettingsSectionCard(
                        title = "GitHub Push Auto-Updater",
                        subtitle = "Automatically notifies all staff phones after each GitHub push and installs updates in place without uninstalling."
                    ) {
                        val cacheStats = remember(context, cacheRefreshKey) {
                            GitHubUpdater.getUpdateCacheStats(context)
                        }
                        KeyValueLine("Installed Version", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", isMono = true)
                        KeyValueLine("Last Checked", settings.lastCheckedTimestamp, isMono = true)
                        KeyValueLine("Active APK SHA-1", installedSha1, isMono = true)
                        KeyValueLine(
                            "Cached Update APKs",
                            "${cacheStats.first} file(s) • ${AppSettingsEngine.formatBytes(cacheStats.second)}",
                            isMono = true
                        )
                        if (settings.skippedVersionCode > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusBadge(
                                    label = "SKIPPED BUILD ${settings.skippedVersionCode}",
                                    tone = BadgeTone.WARNING
                                )
                                OutlinedButton(
                                    onClick = {
                                        onUpdateSettings { it.copy(skippedVersionCode = 0) }
                                        viewModel.showMessage("Cleared skipped update version.")
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_clear_skipped_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.warningInk)
                                ) {
                                    Text("Clear Skip", color = t.warningInk)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onCheckUpdatesNow,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_check_update_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Icon(GvplIcons.DownloadCloud, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check for Updates")
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(installedSha1))
                                    viewModel.showMessage("Copied APK SHA-1 fingerprint to clipboard")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_copy_sha1_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text("Copy SHA-1", color = t.textPrimary)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!GitHubUpdater.hasNotificationPermission(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        val ok = GitHubUpdater.showUpdateAvailableNotification(
                                            context,
                                            ReleaseUpdateInfo(
                                                versionCode = BuildConfig.VERSION_CODE + 1,
                                                versionName = "${BuildConfig.VERSION_NAME}-test",
                                                apkUrl = "https://github.com/${settings.githubRepoOwner}/${settings.githubRepoName}/releases/download/latest/GVPL-Nexus-ERP.apk",
                                                releasePageUrl = "https://github.com/${settings.githubRepoOwner}/${settings.githubRepoName}/releases/tag/latest",
                                                releaseNotes = "Test update alert. Tap to open the in-app updater dialog."
                                            )
                                        )
                                        viewModel.showMessage(
                                            if (ok) "Test update notification sent! Check your status bar."
                                            else "Please allow notifications first."
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_test_update_notif_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary)
                            ) {
                                Icon(GvplIcons.BellAlert, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test Alert", color = t.accentPrimary, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val freed = GitHubUpdater.clearUpdateCache(context)
                                    cacheRefreshKey++
                                    viewModel.showMessage(
                                        if (freed > 0L) "Cleared cached APKs (${AppSettingsEngine.formatBytes(freed)} freed)."
                                        else "No cached APK files to remove."
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_apk_cache_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.warningInk)
                            ) {
                                Text("Clear Cached APKs", color = t.warningInk, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = t.border)

                        var repoOwner by remember(settings.githubRepoOwner) { mutableStateOf(settings.githubRepoOwner) }
                        var repoName by remember(settings.githubRepoName) { mutableStateOf(settings.githubRepoName) }
                        var repoError by remember { mutableStateOf<String?>(null) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ErpTextField(
                                value = repoOwner,
                                onValueChange = { repoOwner = it; repoError = null },
                                label = "GitHub Owner",
                                modifier = Modifier.weight(1f)
                            )
                            ErpTextField(
                                value = repoName,
                                onValueChange = { repoName = it; repoError = null },
                                label = "Repository Name",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (repoError != null) {
                            Text(repoError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val validation = AppSettingsEngine.validateGithubRepo(repoOwner, repoName)
                                    if (!validation.ok) {
                                        repoError = validation.errorMessage
                                    } else {
                                        repoError = null
                                        onUpdateSettings {
                                            it.copy(
                                                githubRepoOwner = validation.owner,
                                                githubRepoName = validation.repo
                                            )
                                        }
                                        viewModel.showMessage("Saved GitHub repository source (${validation.owner}/${validation.repo})")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_save_repo_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text("Save Repo Source", color = t.textPrimary, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    repoOwner = AppSettingsEngine.DEFAULT_GITHUB_OWNER
                                    repoName = AppSettingsEngine.DEFAULT_GITHUB_REPO
                                    repoError = null
                                    onUpdateSettings {
                                        it.copy(
                                            githubRepoOwner = AppSettingsEngine.DEFAULT_GITHUB_OWNER,
                                            githubRepoName = AppSettingsEngine.DEFAULT_GITHUB_REPO
                                        )
                                    }
                                    viewModel.showMessage("Reset GitHub repository source to default.")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_reset_repo_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text("Reset Default", color = t.textSecondary, maxLines = 1)
                            }
                        }

                        SettingsSwitchRow(
                            title = "Auto-Check Updates on App Open",
                            subtitle = "Automatically check GitHub Releases when GVPL Nexus ERP launches",
                            checked = settings.autoCheckUpdates,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoCheckUpdates = v) } },
                            testTag = "sw_auto_update"
                        )
                        SettingsSwitchRow(
                            title = "Background Release Notifications",
                            subtitle = "Alert device even when the app is closed after a GitHub push",
                            checked = settings.notifyOnNewRelease,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(notifyOnNewRelease = v) } },
                            testTag = "sw_notify_release"
                        )
                        SettingsOptionChips(
                            label = "Background Check Interval",
                            options = listOf(
                                "15" to "Every 15 min",
                                "30" to "Every 30 min",
                                "60" to "Hourly",
                                "0" to "Manual Only"
                            ),
                            selectedKey = settings.backgroundCheckIntervalMinutes.toString(),
                            onSelect = { key ->
                                val mins = key.toIntOrNull() ?: 15
                                onUpdateSettings { it.copy(backgroundCheckIntervalMinutes = mins) }
                                GitHubUpdater.scheduleBackgroundChecks(context, mins)
                            },
                            testTagPrefix = "set_bg_interval"
                        )
                        SettingsSwitchRow(
                            title = "Wi-Fi Only APK Download",
                            subtitle = "Warn before downloading large APK updates over mobile data",
                            checked = settings.wifiOnlyDownload,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(wifiOnlyDownload = v) } },
                            testTag = "sw_wifi_only"
                        )
                        ResetCategoryButton(
                            category = SettingsResetCategory.UPDATES,
                            onReset = {
                                onUpdateSettings { AppSettingsEngine.resetCategory(it, SettingsResetCategory.UPDATES) }
                                GitHubUpdater.scheduleBackgroundChecks(context, AppSettingsState().backgroundCheckIntervalMinutes)
                                viewModel.showMessage("Reset GitHub Updates settings to default.")
                            }
                        )
                    }
                }
            }

            "ALERTS" -> {
                item {
                    SettingsSectionCard(
                        title = "Android Notification Permission",
                        subtitle = "Required on Android 13+ for background GitHub update notifications."
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(
                                label = if (notifPermissionGranted) "PERMISSION GRANTED" else "PERMISSION NEEDED",
                                tone = if (notifPermissionGranted) BadgeTone.SUCCESS else BadgeTone.WARNING
                            )
                            if (!notifPermissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Button(
                                    onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_grant_notif_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                ) {
                                    Text("Allow Notifications")
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsSectionCard(
                        title = "Smart Plant Exception Alerts",
                        subtitle = "Control which live Firestore exceptions appear in the Top Bar Bell and Smart Alerts Center."
                    ) {
                        SettingsSwitchRow(
                            title = "Master Smart Alerts Monitoring",
                            subtitle = "Enable live plant exception detection across all ERP modules",
                            checked = settings.alertsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertsEnabled = v) } },
                            testTag = "sw_alerts_master"
                        )
                        SettingsSwitchRow(
                            title = "Low Stock & MRP Shortage Alerts",
                            subtitle = "Trigger alert when item stock drops below minimum reorder level",
                            checked = settings.alertLowStock,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertLowStock = v) } },
                            testTag = "sw_alert_stock"
                        )
                        SettingsSliderRow(
                            label = "Low-Stock Safety Threshold Multiplier",
                            valueText = "${String.format("%.1f", settings.lowStockMultiplier)}x Min Stock",
                            value = settings.lowStockMultiplier,
                            valueRange = 0.5f..2.5f,
                            steps = 7,
                            onValueChange = { v -> onUpdateSettings { it.copy(lowStockMultiplier = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Delayed PRC & Dispatch Alerts",
                            subtitle = "Flag delayed route cards and pending customer dispatches",
                            checked = settings.alertDelayedPrcDispatch,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertDelayedPrcDispatch = v) } },
                            testTag = "sw_alert_delayed"
                        )
                        SettingsSwitchRow(
                            title = "QC Hold & Hydrostatic Rejection Alerts",
                            subtitle = "Alert immediately when NDT or pressure test reports FAIL or HOLD",
                            checked = settings.alertQcHoldReject,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertQcHoldReject = v) } },
                            testTag = "sw_alert_qc"
                        )
                        SettingsSwitchRow(
                            title = "Pending Vendor Outsource Challans",
                            subtitle = "Track pending forging, machining, or heat-treatment job work",
                            checked = settings.alertPendingOutsource,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertPendingOutsource = v) } },
                            testTag = "sw_alert_outsource"
                        )
                        SettingsSwitchRow(
                            title = "Open Machine Breakdown Alerts",
                            subtitle = "Flag unresolved CNC, VMC, or hydro-test rig breakdowns",
                            checked = settings.alertMachineDowntime,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertMachineDowntime = v) } },
                            testTag = "sw_alert_downtime"
                        )
                        SettingsSwitchRow(
                            title = "Pending Staff RBAC Approvals",
                            subtitle = "Notify administrators when new employees request workspace access",
                            checked = settings.alertPendingApprovals,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertPendingApprovals = v) } },
                            testTag = "sw_alert_approvals"
                        )
                        SettingsSwitchRow(
                            title = "Alert Notification Sound",
                            subtitle = "Play default notification chime on critical alerts",
                            checked = settings.alertSoundEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertSoundEnabled = v) } },
                            testTag = "sw_alert_sound"
                        )
                        SettingsSwitchRow(
                            title = "Alert Vibration Feedback",
                            subtitle = "Vibrate device when update or critical alert arrives",
                            checked = settings.alertVibrateEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(alertVibrateEnabled = v) } },
                            testTag = "sw_alert_vibrate"
                        )
                        val nowMinutes = remember(settings.quietHoursEnabled, settings.quietHoursStart, settings.quietHoursEnd) {
                            val cal = Calendar.getInstance()
                            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                        }
                        val quietNow = AppSettingsEngine.isQuietHoursActive(
                            enabled = settings.quietHoursEnabled,
                            startHHmm = settings.quietHoursStart,
                            endHHmm = settings.quietHoursEnd,
                            currentMinutesOfDay = nowMinutes
                        )
                        SettingsSwitchRow(
                            title = "Quiet Hours Schedule",
                            subtitle = "Silence non-critical alerts between ${settings.quietHoursStart} and ${settings.quietHoursEnd}",
                            checked = settings.quietHoursEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(quietHoursEnabled = v) } },
                            testTag = "sw_quiet_hours"
                        )
                        StatusBadge(
                            label = if (quietNow) "QUIET ACTIVE NOW" else "ALERTS ACTIVE",
                            tone = if (quietNow) BadgeTone.WARNING else BadgeTone.SUCCESS
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                ErpDropdownField(
                                    label = "Quiet Start",
                                    selectedValue = settings.quietHoursStart,
                                    options = AppSettingsEngine.QUIET_HOUR_PRESETS,
                                    onSelect = { v -> onUpdateSettings { it.copy(quietHoursStart = v) } }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                ErpDropdownField(
                                    label = "Quiet End",
                                    selectedValue = settings.quietHoursEnd,
                                    options = AppSettingsEngine.QUIET_HOUR_PRESETS,
                                    onSelect = { v -> onUpdateSettings { it.copy(quietHoursEnd = v) } }
                                )
                            }
                        }
                        ResetCategoryButton(
                            category = SettingsResetCategory.ALERTS,
                            onReset = {
                                onUpdateSettings { AppSettingsEngine.resetCategory(it, SettingsResetCategory.ALERTS) }
                                viewModel.showMessage("Reset Smart Alerts settings to default.")
                            }
                        )
                    }
                }
            }

            "SECURITY" -> {
                item {
                    SettingsSectionCard(
                        title = "App Lock 4-Digit Security PIN",
                        subtitle = "Protect ERP screens and commercial rates on shared factory tablets or phones."
                    ) {
                        SettingsSwitchRow(
                            title = "Enable 4-Digit App Lock PIN",
                            subtitle = if (settings.pinHash.isNotBlank()) "PIN is configured with PBKDF2-SHA256" else "Set a 4-digit PIN before enabling",
                            checked = settings.pinLockEnabled,
                            onCheckedChange = { enable ->
                                if (enable && settings.pinHash.isBlank()) {
                                    showPinDialog = true
                                } else if (!enable && settings.pinHash.isNotBlank()) {
                                    requireStepUp(
                                        action = "Disable App Lock PIN",
                                        sensitivity = StepUpSensitivity.PIN_OR_REAUTH
                                    ) {
                                        onUpdateSettings { it.copy(pinLockEnabled = false) }
                                        viewModel.showMessage("App Lock PIN disabled.")
                                    }
                                } else {
                                    onUpdateSettings { it.copy(pinLockEnabled = enable) }
                                }
                            },
                            testTag = "sw_pin_lock"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (settings.pinHash.isNotBlank()) {
                                        requireStepUp(
                                            action = "Change Security PIN",
                                            sensitivity = StepUpSensitivity.PIN_OR_REAUTH
                                        ) {
                                            showPinDialog = true
                                        }
                                    } else {
                                        showPinDialog = true
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_set_pin_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary)
                            ) {
                                Text(
                                    text = if (settings.pinHash.isBlank()) "Set 4-Digit PIN" else "Change PIN",
                                    color = t.accentPrimary
                                )
                            }
                            if (settings.pinLockEnabled && settings.pinHash.isNotBlank()) {
                                Button(
                                    onClick = onLockNow,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_lock_now_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                ) {
                                    Text("Lock App Now")
                                }
                            }
                        }

                        SettingsOptionChips(
                            label = "Auto-Lock Inactivity Timeout",
                            options = listOf("0" to "Immediate", "1" to "1 min", "5" to "5 min", "15" to "15 min"),
                            selectedKey = settings.autoLockMinutes.toString(),
                            onSelect = { key ->
                                onUpdateSettings { it.copy(autoLockMinutes = key.toIntOrNull() ?: 5) }
                            },
                            testTagPrefix = "set_autolock"
                        )
                        SettingsSwitchRow(
                            title = "Require PIN Before Deleting Records",
                            subtitle = "Extra safeguard before deleting master or production records",
                            checked = settings.requirePinForDelete,
                            onCheckedChange = { v ->
                                if (!v && settings.pinLockEnabled && settings.pinHash.isNotBlank()) {
                                    requirePinThen(
                                        title = "Disable Delete PIN Gate",
                                        description = "Enter your current 4-digit PIN to turn off delete protection."
                                    ) {
                                        onUpdateSettings { it.copy(requirePinForDelete = false) }
                                    }
                                } else {
                                    onUpdateSettings { it.copy(requirePinForDelete = v) }
                                }
                            },
                            testTag = "sw_pin_delete"
                        )
                        SettingsSwitchRow(
                            title = "Require PIN Before Exporting Data",
                            subtitle = "Protect CSV and full JSON backups from unauthorized sharing",
                            checked = settings.requirePinForExport,
                            onCheckedChange = { v ->
                                if (!v && settings.pinLockEnabled && settings.pinHash.isNotBlank()) {
                                    requirePinThen(
                                        title = "Disable Export PIN Gate",
                                        description = "Enter your current 4-digit PIN to turn off export protection."
                                    ) {
                                        onUpdateSettings { it.copy(requirePinForExport = false) }
                                    }
                                } else {
                                    onUpdateSettings { it.copy(requirePinForExport = v) }
                                }
                            },
                            testTag = "sw_pin_export"
                        )
                        SettingsSwitchRow(
                            title = "Privacy Mask for Financial Values",
                            subtitle = "Hide INR values as 'INR ****' when showing screens to visitors",
                            checked = settings.maskFinancialValues,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(maskFinancialValues = v) } },
                            testTag = "sw_mask_finance"
                        )
                        SettingsSwitchRow(
                            title = "Cloud ERP Audit Trail Logging",
                            subtitle = "Record user actions and backups into Firestore Audit Logs",
                            checked = settings.enableAuditTrail,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(enableAuditTrail = v) } },
                            testTag = "sw_audit_trail"
                        )
                        HorizontalDivider(color = t.border)
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_signout_btn"),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.dangerBorder)
                        ) {
                            Icon(GvplIcons.SignOut, contentDescription = null, tint = t.dangerInk, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out of Google Workspace", color = t.dangerInk)
                        }
                    }
                }
                item {
                    val activeDevices = remember(presenceSessions, viewModel.currentPresenceSessionDocId, viewModel.currentPresenceSessionId) {
                        PresenceEngine.listActiveDeviceSessions(
                            sessions = presenceSessions,
                            currentSessionDocId = viewModel.currentPresenceSessionDocId,
                            currentSessionId = viewModel.currentPresenceSessionId
                        )
                    }
                    SettingsSectionCard(
                        title = "Active Logged-In Devices & Sessions",
                        subtitle = "Review connected Android, Web, and PC sessions. Administrators can revoke remote sessions immediately."
                    ) {
                        if (activeDevices.isEmpty()) {
                            Text(
                                text = "No active device sessions reported yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        } else {
                            activeDevices.forEach { dev ->
                                val platformIcon = when (dev.platform) {
                                    "android" -> GvplIcons.MobilePhone
                                    "desktop" -> GvplIcons.DesktopPc
                                    else -> GvplIcons.GlobeWorld
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.pageBackground,
                                    border = BorderStroke(1.dp, if (dev.isCurrentDevice) t.accentPrimary else t.border)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = platformIcon,
                                            contentDescription = PresenceEngine.formatPlatformBadgeLabel(dev.platform),
                                            tint = if (dev.isOnlineNow) t.accentPrimary else t.textMeta,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = dev.displayName,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = t.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                StatusBadge(
                                                    label = PresenceEngine.formatPlatformBadgeLabel(dev.platform),
                                                    tone = if (dev.isOnlineNow) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                                                )
                                            }
                                            Text(
                                                text = "${dev.role.uppercase()} | Last seen ${dev.lastSeenText}" +
                                                    if (dev.appVersion.isNotBlank()) " | v${dev.appVersion}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (dev.isCurrentDevice) {
                                            StatusBadge(label = "Current Device", tone = BadgeTone.INFO)
                                        } else if (session.isAdmin) {
                                            OutlinedButton(
                                                onClick = {
                                                    requireStepUp(
                                                        action = "Revoke Remote Session",
                                                        sensitivity = StepUpSensitivity.STRICT_ADMIN_REAUTH
                                                    ) {
                                                        viewModel.revokeRemoteSession(
                                                            sessionDocId = dev.docId,
                                                            targetLabel = "${dev.displayName} (${PresenceEngine.formatPlatformBadgeLabel(dev.platform)})"
                                                        )
                                                    }
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("revoke_session_${dev.sessionId}"),
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, t.dangerBorder),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text("Revoke", color = t.dangerInk, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "PRINT" -> {
                item {
                    SettingsSectionCard(
                        title = "Print Sheets, PDF & CSV Export",
                        subtitle = "Configure Purchase Orders, Job Challans, Hydrostatic Test Certificates, and CSV spreadsheets."
                    ) {
                        SettingsOptionChips(
                            label = "Default Print Paper Size",
                            options = listOf("A4" to "ISO A4", "LETTER" to "US Letter", "THERMAL_80" to "80mm Slip"),
                            selectedKey = settings.pdfPaperSize,
                            onSelect = { key -> onUpdateSettings { it.copy(pdfPaperSize = key) } },
                            testTagPrefix = "set_paper"
                        )
                        SettingsSwitchRow(
                            title = "Include GVPL GSTIN & Bank Details",
                            subtitle = "Print GSTIN, CIN, IFSC, and bank details on PO and Dispatch PDFs",
                            checked = settings.pdfIncludeGstinBank,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(pdfIncludeGstinBank = v) } },
                            testTag = "sw_pdf_gstin"
                        )
                        SettingsSwitchRow(
                            title = "Include QR Traceability Block on PRC Sheets",
                            subtitle = "Add PRC batch/heat identifier header on printed shop-floor sheets",
                            checked = settings.pdfIncludeQrHeader,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(pdfIncludeQrHeader = v) } },
                            testTag = "sw_pdf_qr"
                        )
                        var footerText by remember(settings.pdfFooterSignatory) { mutableStateOf(settings.pdfFooterSignatory) }
                        ErpTextField(
                            value = footerText,
                            onValueChange = { footerText = it },
                            label = "PDF Authorized Signatory Footer"
                        )
                        OutlinedButton(
                            onClick = {
                                onUpdateSettings { it.copy(pdfFooterSignatory = footerText.trim()) }
                                viewModel.showMessage("Saved PDF signatory footer")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Text("Save PDF Footer", color = t.textPrimary)
                        }
                        SettingsOptionChips(
                            label = "CSV Field Delimiter",
                            options = listOf("," to "Comma (,)", ";" to "Semicolon (;)"),
                            selectedKey = settings.csvDelimiter,
                            onSelect = { key -> onUpdateSettings { it.copy(csvDelimiter = key) } },
                            testTagPrefix = "set_csv_delim"
                        )
                        SettingsSwitchRow(
                            title = "Auto-Open Share Sheet After Export",
                            subtitle = "Immediately open WhatsApp / Email / Drive share chooser for CSV",
                            checked = settings.autoShareAfterExport,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoShareAfterExport = v) } },
                            testTag = "sw_auto_share"
                        )
                        SettingsSwitchRow(
                            title = "Append Date & Time to Export Filenames",
                            subtitle = "Avoid overwriting previous exports with timestamp suffixes",
                            checked = settings.includeTimestampInFilenames,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(includeTimestampInFilenames = v) } },
                            testTag = "sw_filename_ts"
                        )
                        ResetCategoryButton(
                            category = SettingsResetCategory.PRINT,
                            onReset = {
                                onUpdateSettings { AppSettingsEngine.resetCategory(it, SettingsResetCategory.PRINT) }
                                viewModel.showMessage("Reset Print & Export settings to default.")
                            }
                        )
                    }
                }
            }

            "DEFAULTS" -> {
                item {
                    SettingsSectionCard(
                        title = "Regional & Shop-Floor ERP Defaults",
                        subtitle = "Pre-fill common GVPL valve factory fields automatically when creating records."
                    ) {
                        SettingsOptionChips(
                            label = "Display Currency",
                            options = listOf("INR" to "INR (Rs)", "USD" to "USD ($)", "EUR" to "EUR"),
                            selectedKey = settings.currencySymbol,
                            onSelect = { key -> onUpdateSettings { it.copy(currencySymbol = key) } },
                            testTagPrefix = "set_currency"
                        )
                        SettingsOptionChips(
                            label = "Date Format",
                            options = listOf(
                                "dd-MM-yyyy" to "DD-MM-YYYY",
                                "yyyy-MM-dd" to "YYYY-MM-DD",
                                "dd MMM yyyy" to "12 Dec 2026"
                            ),
                            selectedKey = settings.dateFormatPattern,
                            onSelect = { key -> onUpdateSettings { it.copy(dateFormatPattern = key) } },
                            testTagPrefix = "set_datefmt"
                        )
                        ErpDropdownField(
                            label = "Default Store Location",
                            selectedValue = settings.defaultStoreLocation,
                            options = listOf("Main Store", "Forging Bay Store", "Casting Yard", "Finished Goods Store", "Tool Crib"),
                            onSelect = { v -> onUpdateSettings { it.copy(defaultStoreLocation = v) } }
                        )
                        SettingsOptionChips(
                            label = "Default Valve Category",
                            options = listOf("FORGED" to "Forged Steel", "CAST" to "Cast Steel"),
                            selectedKey = settings.defaultValveCategory,
                            onSelect = { key -> onUpdateSettings { it.copy(defaultValveCategory = key) } },
                            testTagPrefix = "set_valve_cat"
                        )
                        SettingsOptionChips(
                            label = "Default GST Rate",
                            options = listOf("5" to "5%", "12" to "12%", "18" to "18%", "28" to "28%"),
                            selectedKey = settings.defaultGstPercent,
                            onSelect = { key -> onUpdateSettings { it.copy(defaultGstPercent = key) } },
                            testTagPrefix = "set_gst"
                        )
                        ErpDropdownField(
                            label = "Default Factory Shift",
                            selectedValue = settings.defaultShift,
                            options = listOf("Day Shift", "Night Shift", "General Shift", "Shift A", "Shift B", "Shift C"),
                            onSelect = { v -> onUpdateSettings { it.copy(defaultShift = v) } }
                        )
                        ErpDropdownField(
                            label = "Default Department",
                            selectedValue = settings.defaultDepartment,
                            options = listOf("Production", "Machining", "Forging", "Quality & NDT", "Store", "Dispatch", "Maintenance"),
                            onSelect = { v -> onUpdateSettings { it.copy(defaultDepartment = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Auto-Generate Document Series Numbers",
                            subtitle = "Pre-fill PRC, GRN, PO, and QC report numbers automatically",
                            checked = settings.autoGenerateDocNumbers,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoGenerateDocNumbers = v) } },
                            testTag = "sw_auto_doc"
                        )
                        SettingsSwitchRow(
                            title = "Confirm Before Deleting Records",
                            subtitle = "Prompt confirmation before permanent Firestore record deletion",
                            checked = settings.confirmBeforeDelete,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(confirmBeforeDelete = v) } },
                            testTag = "sw_confirm_del"
                        )
                        SettingsSwitchRow(
                            title = "Show Sample & Default Data Loaders",
                            subtitle = "Display Load Sample ERP and GVPL Default Data buttons across Dashboard, Masters, Purchase, Store, Production, and Maintenance",
                            checked = settings.showSampleAndDefaultLoaders,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showSampleAndDefaultLoaders = v) } },
                            testTag = "sw_sample_default_loaders"
                        )
                        SettingsSwitchRow(
                            title = "Quick QR Scan Jump to Production",
                            subtitle = "Automatically filter Production PRCs when scanning a barcode/QR",
                            checked = settings.quickQrJumpToProduction,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(quickQrJumpToProduction = v) } },
                            testTag = "sw_qr_jump"
                        )
                        ResetCategoryButton(
                            category = SettingsResetCategory.DEFAULTS,
                            onReset = {
                                onUpdateSettings { AppSettingsEngine.resetCategory(it, SettingsResetCategory.DEFAULTS) }
                                viewModel.showMessage("Reset Regional & ERP Defaults to default.")
                            }
                        )
                    }
                }

                item {
                    SettingsSectionCard(
                        title = "Workspace Cloud Backup & Maintenance",
                        subtitle = "Export a complete JSON snapshot of your ERP data or clear local APK update cache."
                    ) {
                        Button(
                            onClick = {
                                if (settings.pinLockEnabled && settings.pinHash.isNotBlank() && settings.requirePinForExport) {
                                    requirePinThen(
                                        title = "Verify PIN to Export Backup",
                                        description = "Enter your 4-digit security PIN before exporting the full workspace JSON snapshot."
                                    ) {
                                        viewModel.exportFullWorkspaceJsonBackup(context)
                                    }
                                } else {
                                    viewModel.exportFullWorkspaceJsonBackup(context)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_export_backup_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Icon(GvplIcons.ExportCsv, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Export Full Workspace JSON Backup")
                        }
                        if (session.isAdmin) {
                            OutlinedButton(
                                onClick = { jsonRestoreLauncher.launch("application/json") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_restore_backup_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.warningInk)
                            ) {
                                Text("Restore Workspace JSON Backup (Admin)", color = t.warningInk)
                            }
                            OutlinedButton(
                                onClick = {
                                    goLiveIncludeMasters = false
                                    goLiveConfirmText = ""
                                    showGoLiveCleanupDialog = true
                                },
                                enabled = !isSeeding,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_go_live_cleanup_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.dangerBorder)
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = null, tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isSeeding) "Clearing Test Data..." else "Company Go-Live: Clear Test & Completed Data",
                                    color = t.dangerInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.pageBackground,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Cloud Account & Cache Diagnostics",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "Signed-in Email: ${viewModel.signedInEmail.ifBlank { session.member?.email.orEmpty().ifBlank { "-" } }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                Text(
                                    text = "Role: ${session.member?.role?.uppercase() ?: "UNKNOWN"} • Active: ${session.member?.active == true}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                Text(
                                    text = "Profile: $activeProfileName • Parity: ${if (isPrimaryCloudTarget) "Primary GVPL (Matched)" else "Custom / Mismatch"}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isPrimaryCloudTarget) t.successInk else t.warningInk
                                )
                                Text(
                                    text = "Project ID: ${activeProjectId.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Database ID: $activeDatabaseId",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Last Server Sync: ${lastServerSyncAt ?: "Not yet verified"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                Text(
                                    text = "Cache Mode: ${if (fromCacheCount > 0) "Offline Cache ($fromCacheCount collections)" else "Server Live"} • Pending Writes: $pendingSyncCount",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (fromCacheCount > 0 || pendingSyncCount > 0) t.warningInk else t.successInk
                                )
                                if (syncErrorDetails.isNotEmpty()) {
                                    Text(
                                        text = "Sync Errors (${syncErrorDetails.size}): " +
                                            syncErrorDetails.entries.take(3).joinToString(" | ") { "${it.key}: ${it.value}" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.dangerInk
                                    )
                                }
                                if (!isPrimaryCloudTarget) {
                                    OutlinedButton(
                                        onClick = { viewModel.resetToPrimaryCloudTarget() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_reset_primary_cloud_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.warningInk)
                                    ) {
                                        Text(
                                            text = "Reset to Primary GVPL Cloud",
                                            color = t.warningInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.clearLocalCacheAndResync(context.cacheDir) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_cache_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.warningInk)
                            ) {
                                Text(
                                    text = "Clear Cache & Reload Server",
                                    color = t.warningInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { showResetConfirm = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_reset_all_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.dangerBorder)
                            ) {
                                Text("Reset Settings", color = t.dangerInk)
                            }
                        }
                    }
                }

                item {
                    var showDemoLoadConfirm by remember { mutableStateOf(false) }
                    val isAdminUser = session.isAdmin
                    SettingsSectionCard(
                        title = "Enterprise Governance & Maker-Checker",
                        subtitle = "Auto-Approve is ON by default so operators work seamlessly. Turn ON Strict Maker-Checker to route entries to the Approvals Inbox."
                    ) {
                        SettingsSwitchRow(
                            title = "Strict Maker-Checker Mode",
                            subtitle = "Hold new SO, PO, MR/MIV, GRN, Subcontract, QC & Invoice entries in Approvals Inbox when Operator Mode is MAKER",
                            checked = settings.strictMakerCheckerEnabled,
                            onCheckedChange = { v ->
                                viewModel.updateEnterpriseSettings(strictMakerChecker = v)
                            },
                            testTag = "sw_strict_maker_checker"
                        )
                        SettingsOptionChips(
                            label = "Active Operator Mode (Header Switcher)",
                            options = listOf(
                                "APPROVER" to "APPROVER (Direct Post)",
                                "MAKER" to "MAKER (Submit for Approval)"
                            ),
                            selectedKey = settings.activeOperatorMode,
                            onSelect = { mode ->
                                viewModel.updateEnterpriseSettings(operatorMode = mode)
                            },
                            testTagPrefix = "app_set_op_mode"
                        )
                        SettingsOptionChips(
                            label = "Default Invoice Series Prefix",
                            options = listOf(
                                "GVPL/INV/" to "GVPL/INV/",
                                "GVPL/EXP/" to "GVPL/EXP/",
                                "GVPL/OS/" to "GVPL/OS/"
                            ),
                            selectedKey = settings.defaultInvoicePrefix,
                            onSelect = { px ->
                                viewModel.updateEnterpriseSettings(defaultInvoicePrefix = px)
                            },
                            testTagPrefix = "app_set_inv_prefix"
                        )
                        ErpTextField(
                            value = settings.defaultInvoicePrefix,
                            onValueChange = { viewModel.updateEnterpriseSettings(defaultInvoicePrefix = it.uppercase()) },
                            label = "Custom Invoice Prefix",
                            placeholder = "GVPL/INV/",
                            modifier = Modifier.testTag("settings_custom_inv_prefix")
                        )
                        HorizontalDivider(color = t.border)
                        Text(
                            text = "Dual Enterprise Demo Scenarios (Opt-In)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "Loads Scenario 1 (6\" 150# IBR Gate Valve full lifecycle) and Scenario 2 (2\" 300# Forged Gate Valve ready for live MRP run) without overwriting existing records.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                        OutlinedButton(
                            enabled = isAdminUser,
                            onClick = { showDemoLoadConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_load_enterprise_demo_btn"),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.accentPrimary)
                        ) {
                            Text(
                                text = if (isAdminUser) "Load Dual Enterprise Demo Scenarios" else "Admin Only: Load Demo Scenarios",
                                color = if (isAdminUser) t.accentPrimary else t.textMeta
                            )
                        }
                    }

                    if (showDemoLoadConfirm) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showDemoLoadConfirm = false },
                            title = { Text("Load Enterprise Demo Scenarios?", fontWeight = FontWeight.Bold) },
                            text = {
                                Text(
                                    "This will merge idempotent sample records (prefix demo_*) for Scenario 1 (IBR 6\" 150# Gate Valve) and Scenario 2 (2\" 300# Forged Gate Valve for MRP Run) across existing collections without deleting or overwriting your live data."
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showDemoLoadConfirm = false
                                        viewModel.loadEnterpriseDemoScenario()
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_load_demo_confirm_btn")
                                ) {
                                    Text("Load Demo Data")
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(
                                    onClick = { showDemoLoadConfirm = false },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }

                item {
                    val preview = remember(selectedFy, itemsList, allFinanceVouchers, allPrcs, allSalesDocs) {
                        Phase4Engines.computeFyRolloverPreview(
                            currentFy = selectedFy,
                            items = itemsList,
                            vouchers = allFinanceVouchers,
                            prcs = allPrcs,
                            salesDocs = allSalesDocs
                        )
                    }
                    SettingsSectionCard(
                        title = "Financial Year Closing & Rollover",
                        subtitle = "Carry forward closing stock valuation, open receivables/payables, and active PRCs/SOs to FY ${preview.nextFy}."
                    ) {
                        KeyValueLine("Active FY -> Next FY", "FY ${preview.currentFy} -> FY ${preview.nextFy}", isMono = true)
                        KeyValueLine("Closing Stock (${preview.stockItemCount} items)", "INR ${Phase4Engines.fmtInr(preview.totalClosingStockValue)}", isMono = true)
                        KeyValueLine("Receivable Carry-Forward (${preview.receivablePartyCount})", "INR ${Phase4Engines.fmtInr(preview.totalReceivableCarryForward)}", isMono = true)
                        KeyValueLine("Payable Carry-Forward (${preview.payablePartyCount})", "INR ${Phase4Engines.fmtInr(preview.totalPayableCarryForward)}", isMono = true)
                        KeyValueLine("Open Shop WIP / Open SOs", "${preview.openPrcCount} PRCs • ${preview.openSalesOrderCount} Sales Orders", isMono = true)
                        if (session.isAdmin) {
                            Button(
                                onClick = { showFyRolloverConfirm = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_fy_rollover_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Text("Roll Over FY ${preview.currentFy} -> FY ${preview.nextFy} (Admin)")
                            }
                        }
                    }
                }

                item {
                    SettingsSectionCard(
                        title = "AI Language, Copilot & ERP Health Tools",
                        subtitle = "Choose your preferred AI reply language, configure Gemini keys, and run 1-click ERP Auto-Fix diagnostics."
                    ) {
                        SettingsOptionChips(
                            label = "Preferred AI Output Language",
                            options = ScreenCopilotLanguage.entries.map { it.name to it.label },
                            selectedKey = aiSettings.aiLanguage.name,
                            onSelect = { key ->
                                val lang = ScreenCopilotLanguage.entries.firstOrNull { it.name == key } ?: ScreenCopilotLanguage.AUTO
                                viewModel.saveDostPreferences(aiLanguage = lang)
                            },
                            testTagPrefix = "app_set_ai_lang"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_open_ai_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary)
                            ) {
                                Icon(GvplIcons.AiAssistant, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("AI Settings", color = t.accentPrimary)
                            }
                            Button(
                                onClick = { viewModel.openAutoFixDialog() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_open_autofix_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Icon(GvplIcons.WrenchMaintenance, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Auto-Fix (${diagnosticIssues.size})")
                            }
                        }
                    }
                }

                item {
                    val idemSummary = remember(pendingSyncCount, allValveSerials.size, allQcRecords.size) {
                        viewModel.idempotencySummary()
                    }
                    AdminDiagnosticsCard(
                        isAdmin = session.isAdmin,
                        pinLockEnabled = settings.pinLockEnabled && settings.pinHash.isNotBlank(),
                        pendingSyncCount = pendingSyncCount,
                        fromCacheCount = fromCacheCount,
                        syncErrorCount = syncErrorDetails.size,
                        idempotencyDedupedHits = idemSummary.dedupedHits,
                        idempotencyTracked = idemSummary.totalTracked,
                        valveSerials = allValveSerials,
                        prcs = allPrcs,
                        outsourceChallans = allOutsourceChallans,
                        qcRecords = allQcRecords,
                        onNotify = { msg -> viewModel.showMessage(msg) }
                    )
                }

                if (session.isAdmin) {
                    item {
                        SettingsSectionCard(
                            title = "Legacy Features (Preserved)",
                            subtitle = "Previous behaviors preserved off by default so Admins can temporarily re-enable any rule without losing functionality."
                        ) {
                            SettingsSwitchRow(
                                title = "All-Years Unfiltered View",
                                subtitle = "Show transactions from all Financial Years together instead of scoping by FY",
                                checked = legacyFlags.legacyAllYearsUnfiltered,
                                onCheckedChange = { v ->
                                    viewModel.saveLegacyFlags(legacyFlags.copy(legacyAllYearsUnfiltered = v))
                                },
                                testTag = "sw_legacy_all_years"
                            )
                            SettingsSwitchRow(
                                title = "Legacy Substring MRP Matching",
                                subtitle = "Use loose substring matching between POs and Items instead of exact item matching",
                                checked = legacyFlags.legacySubstringMrpMatch,
                                onCheckedChange = { v ->
                                    viewModel.saveLegacyFlags(legacyFlags.copy(legacySubstringMrpMatch = v))
                                },
                                testTag = "sw_legacy_mrp_substr"
                            )
                            SettingsSwitchRow(
                                title = "Allow Admin Delete Without Blocker",
                                subtitle = "Permit Admins to delete masters even when linked in Items, PRCs, POs, or QC",
                                checked = legacyFlags.legacyAdminDeleteBypass,
                                onCheckedChange = { v ->
                                    viewModel.saveLegacyFlags(legacyFlags.copy(legacyAdminDeleteBypass = v))
                                },
                                testTag = "sw_legacy_delete_bypass"
                            )
                            SettingsSwitchRow(
                                title = "Static AI Brief Mode (No Actions)",
                                subtitle = "Disable AI Agent 1-tap action proposals and return text-only responses",
                                checked = legacyFlags.legacyStaticAiMode,
                                onCheckedChange = { v ->
                                    viewModel.saveLegacyFlags(legacyFlags.copy(legacyStaticAiMode = v))
                                },
                                testTag = "sw_legacy_static_ai"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf<String?>(null) }
        ErpFormDialog(
            title = "Set Security PIN (4–6 Digits)",
            confirmLabel = "Save PIN",
            onDismiss = { showPinDialog = false },
            onConfirm = {
                val p1 = newPin.filter { it.isDigit() }
                val p2 = confirmPin.filter { it.isDigit() }
                when {
                    !AppSettingsEngine.isValidPinDigits(p1) -> pinErr = "PIN must be 4 to 6 numeric digits."
                    AppSettingsEngine.isWeakPin(p1) -> pinErr = "PIN is too predictable (avoid 1234, 0000, repeated, or sequential digits)."
                    p1 != p2 -> pinErr = "Confirmation PIN does not match."
                    else -> {
                        val hashed = AppSettingsRepository.hashPinHardened(p1)
                        onUpdateSettings {
                            it.copy(
                                pinLockEnabled = true,
                                pinHash = hashed,
                                pinFailedAttempts = 0,
                                pinLockoutUntilMs = 0L
                            )
                        }
                        viewModel.showMessage("${p1.length}-Digit App Lock PIN enabled with PBKDF2-SHA256 protection.")
                        showPinDialog = false
                    }
                }
            }
        ) {
            ErpTextField(
                value = newPin,
                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) { newPin = it; pinErr = null } },
                label = "New Security PIN (4 to 6 digits)",
                placeholder = "e.g. 294716"
            )
            ErpTextField(
                value = confirmPin,
                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) { confirmPin = it; pinErr = null } },
                label = "Confirm Security PIN",
                placeholder = "Re-enter 4 to 6 digits"
            )
            Text(
                text = "Protected with salted PBKDF2-SHA256 (120,000 rounds) and brute-force lockout.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textMeta
            )
            if (pinErr != null) {
                Text(pinErr.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
            }
        }
    }

    if (showResetConfirm) {
        ErpFormDialog(
            title = "Reset General App Preferences?",
            confirmLabel = "Reset Defaults",
            onDismiss = { showResetConfirm = false },
            onConfirm = {
                onResetSettings()
                showResetConfirm = false
                viewModel.showMessage("Reset general preferences while keeping Cloud profile, Drive link, and PIN lock.")
            }
        ) {
            Text(
                text = "This resets Display, PC Mode, Theme, Update preferences, Alert filters, Print, and ERP defaults back to factory values. Your custom cloud backup profile, Google Drive link, active 4-digit PIN lock, and Cloud Firestore ERP records stay completely preserved.",
                style = MaterialTheme.typography.bodyMedium,
                color = t.textSecondary
            )
        }
    }

    pendingPinVerify?.let { (title, desc, action) ->
        VerifyPinDialog(
            title = title,
            description = desc,
            expectedPinHash = settings.pinHash,
            failedAttempts = settings.pinFailedAttempts,
            lockoutUntilMs = settings.pinLockoutUntilMs,
            onLockoutChanged = { tries, until ->
                onUpdateSettings { it.copy(pinFailedAttempts = tries, pinLockoutUntilMs = until) }
            },
            onReauthVerify = { onOk, onErr ->
                reauthenticateWithGoogleErp(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = onOk,
                    onError = onErr,
                    onCancelled = { onErr("Google verification cancelled.") }
                )
            },
            confirmLabel = "Verify",
            onDismiss = { pendingPinVerify = null },
            onVerified = {
                pendingPinVerify = null
                action()
            }
        )
    }

    pendingRestoreJson?.let { json ->
        val preview = remember(json) { AppSettingsEngine.parseBackupPreview(json) }
        ErpFormDialog(
            title = if (preview.ok) "Restore Workspace JSON Backup?" else "Invalid Backup File",
            confirmLabel = if (preview.ok) "Restore Now" else "Cannot Restore",
            confirmEnabled = preview.ok,
            onDismiss = { pendingRestoreJson = null },
            onConfirm = {
                if (preview.ok) {
                    val capturedJson = json
                    pendingRestoreJson = null
                    requireStepUp(
                        action = "Restore Workspace JSON Backup",
                        sensitivity = StepUpSensitivity.STRICT_ADMIN_REAUTH
                    ) {
                        viewModel.restoreWorkspaceBackupJson(capturedJson)
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!preview.ok) {
                    StatusBadge(label = "VALIDATION FAILED", tone = BadgeTone.DANGER)
                    Text(
                        text = preview.errorMessage.ifBlank { "Selected JSON file does not match the GVPL Nexus ERP backup schema." },
                        style = MaterialTheme.typography.bodySmall,
                        color = t.dangerInk
                    )
                } else {
                    StatusBadge(label = "SCHEMA VALIDATED", tone = BadgeTone.SUCCESS)
                    KeyValueLine("Schema Version", preview.schemaVersion.ifBlank { "Legacy" }, isMono = true)
                    if (preview.exportedAt.isNotBlank()) {
                        KeyValueLine("Exported At", preview.exportedAt, isMono = true)
                    }
                    KeyValueLine("Total Restorable Docs", "${preview.totalDocuments}", isMono = true)
                    if (preview.warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = t.warningBg,
                            border = BorderStroke(1.dp, t.warningBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                preview.warnings.take(4).forEach { w ->
                                    Text(w, style = MaterialTheme.typography.labelSmall, color = t.warningInk)
                                }
                            }
                        }
                    }
                    Text(
                        text = "Collection Breakdown",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = t.pageBackground,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            preview.collections.take(12).forEach { c ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (c.recognized) c.name else "${c.name} (ignored)",
                                        style = MonoCodeStyle,
                                        color = if (c.recognized) t.textPrimary else t.textMeta,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${c.count}",
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = if (c.recognized) t.accentPrimary else t.textMeta
                                    )
                                }
                            }
                            if (preview.collections.size > 12) {
                                Text(
                                    text = "+${preview.collections.size - 12} more collection(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textMeta
                                )
                            }
                        }
                    }
                    Text(
                        text = "This Admin action upserts the recognized collections above into your live Cloud Firestore workspace.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            }
        }
    }

    if (showFyRolloverConfirm) {
        val preview = remember(selectedFy, itemsList, allFinanceVouchers, allPrcs, allSalesDocs) {
            Phase4Engines.computeFyRolloverPreview(
                currentFy = selectedFy,
                items = itemsList,
                vouchers = allFinanceVouchers,
                prcs = allPrcs,
                salesDocs = allSalesDocs
            )
        }
        ErpFormDialog(
            title = "Roll Over FY ${preview.currentFy} -> FY ${preview.nextFy}?",
            confirmLabel = "Execute Rollover",
            onDismiss = { showFyRolloverConfirm = false },
            onConfirm = {
                val nextFy = preview.nextFy
                showFyRolloverConfirm = false
                requireStepUp(
                    action = "Execute Financial Year Rollover",
                    sensitivity = StepUpSensitivity.STRICT_ADMIN_REAUTH
                ) {
                    viewModel.executeFyCarryForward(nextFy)
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Confirm Financial Year closing carry-forward to FY ${preview.nextFy}. Open Stock (${preview.stockItemCount} items, INR ${Phase4Engines.fmtInr(preview.totalClosingStockValue)}), open Receivables/Payables, and ${preview.openPrcCount} open PRCs / ${preview.openSalesOrderCount} Sales Orders will carry into FY ${preview.nextFy}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textSecondary
                )
            }
        }
    }

    if (showGoLiveCleanupDialog) {
        ErpFormDialog(
            title = "Company Go-Live: Clear Test & Completed Data?",
            confirmLabel = if (isSeeding) "Clearing..." else "Clear Data",
            onDismiss = { if (!isSeeding) showGoLiveCleanupDialog = false },
            onConfirm = {
                if (goLiveConfirmText.trim().equals("CLEAR", ignoreCase = true)) {
                    val includeMasters = goLiveIncludeMasters
                    showGoLiveCleanupDialog = false
                    requireStepUp(
                        action = "Go-Live Cleanup",
                        sensitivity = StepUpSensitivity.STRICT_ADMIN_REAUTH
                    ) {
                        viewModel.clearWorkspaceForGoLive(includeMasters) {
                            onUpdateSettings { it.copy(showSampleAndDefaultLoaders = false) }
                        }
                    }
                } else {
                    viewModel.showMessage("Type CLEAR in the box below to confirm Go-Live cleanup.")
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Deletes all test & completed entries across Sales, Purchase, Store, Production, Quality, IBR, HR & Finance, resets Item stock counters to 0, and hides sample loaders. Your Company Info, Staff Logins & immutable Audit Trail remain 100% safe. (Recommended: Export JSON Backup first.)",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { goLiveIncludeMasters = !goLiveIncludeMasters },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = goLiveIncludeMasters,
                        onCheckedChange = { goLiveIncludeMasters = it }
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Also delete Items, Parties, Employees & Config Masters (Full Reset)",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                }
                ErpTextField(
                    value = goLiveConfirmText,
                    onValueChange = { goLiveConfirmText = it },
                    label = "Type CLEAR to confirm",
                    placeholder = "CLEAR"
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val t = LocalGvplTheme.current
    GvplCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = t.textPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = t.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = t.accentPrimary
            )
        )
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    val t = LocalGvplTheme.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = t.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                color = t.accentPrimary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = t.accentPrimary,
                activeTrackColor = t.accentPrimary,
                inactiveTrackColor = t.headerSurface
            )
        )
    }
}

@Composable
private fun SettingsOptionChips(
    label: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = t.textSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (key, title) ->
                val selected = key == selectedKey
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { onSelect(key) }
                        .testTag("${testTagPrefix}_${key.lowercase()}"),
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) t.accentPrimary else t.headerSurface,
                    border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else t.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetCategoryButton(
    category: SettingsResetCategory,
    onReset: () -> Unit
) {
    val t = LocalGvplTheme.current
    HorizontalDivider(color = t.border)
    OutlinedButton(
        onClick = onReset,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("settings_reset_cat_${category.name.lowercase()}"),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, t.border)
    ) {
        Text("Reset ${category.label} to Default", color = t.textSecondary)
    }
}
