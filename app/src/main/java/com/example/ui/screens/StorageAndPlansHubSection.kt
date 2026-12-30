package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettingsState
import com.example.data.CloudStorageManager
import com.example.data.CustomFirebaseConfig
import com.example.data.GoogleDriveService
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun StorageAndPlansHubSection(
    viewModel: ErpViewModel,
    settings: AppSettingsState,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val companyInfo by viewModel.companyInfo.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeStorageProfile.collectAsStateWithLifecycle()
    val usageReport by viewModel.storageUsageReport.collectAsStateWithLifecycle()
    val usageLoading by viewModel.storageUsageLoading.collectAsStateWithLifecycle()
    val transferProgress by viewModel.storageTransferProgress.collectAsStateWithLifecycle()
    val customTestStatus by viewModel.customStorageTestStatus.collectAsStateWithLifecycle()
    val driveState by viewModel.driveVaultState.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()

    var showPlansDialog by remember { mutableStateOf(false) }
    var driveCategory by remember { mutableStateOf("PDF_VAULT") }

    val relayActive = GoogleDriveService.hasActiveRelay(companyInfo)
    var relayOwnerEmail by remember(companyInfo.driveRelayOwnerEmail) {
        mutableStateOf(companyInfo.driveRelayOwnerEmail)
    }
    var relayUrl by remember(companyInfo.driveRelayUrl) {
        mutableStateOf(companyInfo.driveRelayUrl)
    }
    var relaySecret by remember(companyInfo.driveRelaySecret) {
        mutableStateOf(companyInfo.driveRelaySecret.ifBlank { GoogleDriveService.generateRelaySecret() })
    }
    var showRelaySecret by remember { mutableStateOf(false) }
    var showRelayGuide by remember { mutableStateOf(false) }
    var relayStatusMsg by remember { mutableStateOf("") }

    var customProjectId by remember(settings.customFirebaseProjectId) { mutableStateOf(settings.customFirebaseProjectId) }
    var customApiKey by remember(settings.customFirebaseApiKey) { mutableStateOf(settings.customFirebaseApiKey) }
    var customAppId by remember(settings.customFirebaseAppId) { mutableStateOf(settings.customFirebaseAppId) }
    var customDatabaseId by remember(settings.customFirebaseDatabaseId) { mutableStateOf(settings.customFirebaseDatabaseId.ifBlank { "(default)" }) }
    var customBucket by remember(settings.customFirebaseStorageBucket) { mutableStateOf(settings.customFirebaseStorageBucket) }

    val activeProjectId = if (activeProfile == "CUSTOM_BACKUP" && customProjectId.isNotBlank()) {
        customProjectId.trim()
    } else {
        CloudStorageManager.PRIMARY_PROJECT_ID
    }

    val currentCustomConfig = CustomFirebaseConfig(
        apiKey = customApiKey.trim(),
        projectId = customProjectId.trim(),
        appId = customAppId.trim(),
        databaseId = customDatabaseId.trim().ifBlank { "(default)" },
        storageBucket = customBucket.trim()
    )

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDriveResolutionResult(context, result.data)
    }

    val drivePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.uploadUriToGoogleDrive(context, uri, categoryPrefix = driveCategory)
        }
    }

    val restoreJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreWorkspaceFromJsonUri(context, uri)
        }
    }

    LaunchedEffect(Unit) {
        if (usageReport.measuredAt.isBlank()) {
            viewModel.refreshStorageUsage()
        }
    }

    LaunchedEffect(relayActive, companyInfo.driveRelayUrl, companyInfo.driveRelaySecret) {
        viewModel.refreshGoogleDriveVault(context)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Unified Firebase + Gemini Cloud Status & Live Storage Telemetry
        GvplCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unified Firebase + Gemini Cloud Hub",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Firebase Firestore & Gemini AI Logic stay merged and active together with live failover.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = if (activeProfile == "PRIMARY") "PRIMARY CLOUD" else "CUSTOM BACKUP",
                    tone = if (activeProfile == "PRIMARY") BadgeTone.SUCCESS else BadgeTone.WARNING
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(10.dp))

            KeyValueLine("Active Firebase Project", activeProjectId, isMono = true)
            KeyValueLine("Gemini AI Engine", "Firebase AI Logic (${aiSettings.selectedModel}) + Active Fallback")
            KeyValueLine(
                "Measured Footprint",
                if (usageLoading) "Scanning 36 collections..." else "${usageReport.totalDocs} docs (${String.format(Locale.US, "%.2f", usageReport.estimatedMb)} MB / 1,024 MB Spark)"
            )
            if (usageReport.measuredAt.isNotBlank()) {
                KeyValueLine("Last Telemetry Scan", usageReport.measuredAt, isMono = true)
            }

            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (usageReport.usagePercent / 100f).coerceIn(0.02f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (usageReport.usagePercent > 80f || usageReport.hasPartialFailures) t.dangerInk else t.accentPrimary,
                trackColor = t.headerSurface
            )

            if (usageReport.hasPartialFailures) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Warning: ${usageReport.failedCollections.size} collection(s) failed during usage scan (${CloudStorageManager.summarizeFailures(usageReport.failedCollections)}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk
                )
            }

            if (usageReport.stats.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                val topStats = usageReport.stats.filter { it.docCount > 0 }.take(4)
                if (topStats.isNotEmpty()) {
                    Text(
                        text = "Top Active Collections",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    topStats.forEach { stat ->
                        KeyValueLine(
                            label = stat.label,
                            value = "${stat.docCount} docs (${String.format(Locale.US, "%.1f", stat.estimatedBytes / 1024.0)} KB)",
                            isMono = true
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showPlansDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_open_plans_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Icon(GvplIcons.DownloadCloud, contentDescription = "Open storage purchase plans", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Storage Plans & Purchase")
                }
                OutlinedButton(
                    onClick = { viewModel.refreshStorageUsage() },
                    enabled = !usageLoading,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("storage_refresh_usage_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(GvplIcons.RefreshSync, contentDescription = "Refresh storage usage", modifier = Modifier.size(16.dp))
                }
            }
        }

        // 1A. Universal Multi-Storage & Private Server Manager
        UniversalStorageManagerCard(
            viewModel = viewModel,
            settings = settings,
            customConfig = currentCustomConfig,
            onUpdateSettings = onUpdateSettings
        )

        // 1B. Google Drive (5 TB) PDF & Engineering Vault
        GvplCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Google Drive (5 TB) PDF Vault",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Save heavy PDFs and photos (GA Drawings, MTCs, Purchase Bills, Invoices, TPI) directly in your GVPL_ERP_PDFs Drive folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = when {
                        relayActive -> "COMPANY 5TB RELAY"
                        driveState.connected -> "CONNECTED"
                        driveState.linkedEmail.isNotBlank() || driveState.folderUrl.isNotBlank() -> "LINK REMEMBERED"
                        else -> "NOT LINKED"
                    },
                    tone = when {
                        relayActive || driveState.connected -> BadgeTone.SUCCESS
                        driveState.linkedEmail.isNotBlank() || driveState.folderUrl.isNotBlank() -> BadgeTone.WARNING
                        else -> BadgeTone.INFO
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(10.dp))

            if (relayActive) {
                val resolvedOwner = companyInfo.driveRelayOwnerEmail.ifBlank { driveState.relayOwnerEmail }.ifBlank { "Company 5 TB Drive" }
                KeyValueLine("Central Drive Owner", resolvedOwner)
                KeyValueLine("Folder Organization", "${GoogleDriveService.GVPL_FOLDER_NAME} (Auto Subfolders)")
                KeyValueLine("Saved ERP Files", "${driveState.files.size} files (0 MB Firestore)", isMono = true)
            } else {
                val quota = driveState.quota
                if (quota != null) {
                    KeyValueLine("Drive Account", quota.email.ifBlank { quota.displayName })
                    val limitStr = if (quota.limitBytes > 0L) GoogleDriveService.formatStorageBytes(quota.limitBytes) else "Unlimited"
                    KeyValueLine(
                        "Drive Storage Plan",
                        "${GoogleDriveService.formatStorageBytes(quota.usageBytes)} / $limitStr",
                        isMono = true
                    )
                    KeyValueLine("Saved ERP PDFs", "${driveState.files.size} files in ${GoogleDriveService.GVPL_FOLDER_NAME}", isMono = true)
                    if (quota.limitBytes > 0L) {
                        Spacer(Modifier.height(6.dp))
                        val pct = (quota.usageBytes.toFloat() / quota.limitBytes.toFloat()).coerceIn(0.01f, 1f)
                        LinearProgressIndicator(
                            progress = { pct },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = t.successInk,
                            trackColor = t.headerSurface
                        )
                    }
                } else {
                    if (driveState.linkedEmail.isNotBlank()) {
                        KeyValueLine("Remembered Account", driveState.linkedEmail)
                    }
                    if (driveState.lastStatus.isNotBlank()) {
                        Text(
                            text = driveState.lastStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            if (!relayActive && !driveState.connected) {
                if (session.isAdmin) {
                    Button(
                        onClick = {
                            viewModel.connectGoogleDrive(
                                context = context,
                                launchResolution = { req -> driveResolutionLauncher.launch(req) }
                            )
                        },
                        enabled = !driveState.connecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("storage_connect_drive_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                    ) {
                        Icon(GvplIcons.DownloadCloud, contentDescription = "Connect Google Drive", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                driveState.connecting -> "Connecting Google Drive..."
                                driveState.linkedEmail.isNotBlank() -> "Reconnect Personal Drive (${driveState.linkedEmail})"
                                else -> "Connect Personal Drive (Admin)"
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.connectGoogleDrive(
                                context = context,
                                launchResolution = { req -> driveResolutionLauncher.launch(req) },
                                forceAccountPicker = true
                            )
                        },
                        enabled = !driveState.connecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("storage_switch_drive_account_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Switch Drive Account")
                    }
                } else {
                    Text(
                        text = "Company 5 TB Drive Relay is not configured yet. Ask your Workspace Admin to set up the Central Relay so all staff can upload without Google OAuth errors.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.warningInk
                    )
                }
                if (driveState.folderUrl.isNotBlank() || driveState.linkedEmail.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (driveState.folderUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    GoogleDriveService.openDriveUrl(context, driveState.folderUrl).onFailure {
                                        viewModel.showMessage(it.localizedMessage ?: "Cannot open Drive folder")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Open Linked Folder")
                            }
                        }
                        if (session.isAdmin && driveState.linkedEmail.isNotBlank()) {
                            OutlinedButton(
                                onClick = { viewModel.disconnectGoogleDrive(context) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Unlink")
                            }
                        }
                    }
                }
            } else {
                com.example.ui.components.ErpDropdownField(
                    label = "Upload PDF Category",
                    selectedValue = driveCategory,
                    options = listOf("PDF_VAULT", "GA_DRAWING", "VENDOR_MTC", "PURCHASE_BILL", "SALES_INVOICE", "PRODUCTION_PRC", "CALIBRATION_TPI"),
                    onSelect = { driveCategory = it }
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { drivePdfLauncher.launch(arrayOf("application/pdf", "image/*")) },
                        enabled = !driveState.uploading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("storage_drive_upload_pdf_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                    ) {
                        Icon(GvplIcons.AuditHistory, contentDescription = "Upload PDF or Photo to Drive", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (driveState.uploading) {
                                "Uploading..."
                            } else if (relayActive) {
                                "Upload PDF / Photo to 5 TB"
                            } else {
                                "Upload PDF to Drive"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.refreshGoogleDriveVault(context) },
                        enabled = !driveState.loadingFiles,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("storage_drive_refresh_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(GvplIcons.RefreshSync, contentDescription = "Refresh Drive files", modifier = Modifier.size(16.dp))
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (driveState.folderUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                GoogleDriveService.openDriveUrl(context, driveState.folderUrl).onFailure {
                                    viewModel.showMessage(it.localizedMessage ?: "Cannot open Drive folder")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("storage_drive_open_folder_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Open GVPL Folder")
                        }
                    }
                    if (!relayActive) {
                        if (session.isAdmin) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.connectGoogleDrive(
                                        context = context,
                                        launchResolution = { req -> driveResolutionLauncher.launch(req) },
                                        forceAccountPicker = true
                                    )
                                },
                                enabled = !driveState.connecting,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("storage_switch_connected_drive_btn"),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Switch Account")
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.disconnectGoogleDrive(context) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("storage_drive_disconnect_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Disconnect")
                        }
                    }
                }

                if (driveState.files.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Recent Files in ${GoogleDriveService.GVPL_FOLDER_NAME}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        driveState.files.take(10).forEach { file ->
                            Surface(
                                color = t.headerSurface,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = "${GoogleDriveService.formatStorageBytes(file.sizeBytes)} • ${file.mimeType}",
                                            style = MonoCodeStyle,
                                            color = t.textSecondary
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(
                                            onClick = {
                                                GoogleDriveService.openDriveUrl(context, file.webViewLink).onFailure {
                                                    viewModel.showMessage(it.localizedMessage ?: "Cannot open file")
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp)
                                        ) {
                                            Text("Open", style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (!relayActive || session.isAdmin) {
                                            androidx.compose.material3.IconButton(
                                                onClick = { viewModel.deleteDriveFile(file) }
                                            ) {
                                                Icon(GvplIcons.TrashDelete, contentDescription = "Delete Drive file", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (session.isAdmin) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = t.border)
                Spacer(Modifier.height(12.dp))

                Surface(
                    color = t.headerSurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Admin Setup: Company 5 TB Shared Drive Relay",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "Deploy once from your 5 TB account so all staff upload into your GVPL_ERP_PDFs folder without Google OAuth 403 errors.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            StatusBadge(
                                label = if (relayActive) "ACTIVE" else "SETUP NEEDED",
                                tone = if (relayActive) BadgeTone.SUCCESS else BadgeTone.WARNING
                            )
                        }

                        ErpTextField(
                            value = relayOwnerEmail,
                            onValueChange = { relayOwnerEmail = it },
                            label = "5 TB Drive Owner Email (Display Label)",
                            placeholder = "boomku3@gmail.com"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            ErpTextField(
                                value = if (showRelaySecret) relaySecret else "*".repeat(relaySecret.length.coerceIn(0, 24)),
                                onValueChange = { if (showRelaySecret) relaySecret = it },
                                label = "Relay Secret Key (Admin Only)",
                                placeholder = "gvpl_relay_...",
                                enabled = showRelaySecret,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { showRelaySecret = !showRelaySecret },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (showRelaySecret) "Hide" else "Show")
                            }
                            OutlinedButton(
                                onClick = {
                                    relaySecret = GoogleDriveService.generateRelaySecret()
                                    showRelaySecret = true
                                    viewModel.showMessage("Generated new Relay Secret Key. Copy updated Apps Script.")
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Generate")
                            }
                        }

                        ErpTextField(
                            value = relayUrl,
                            onValueChange = { relayUrl = it },
                            label = "Google Apps Script Web App URL (/exec)",
                            placeholder = "https://script.google.com/macros/s/AKfycb.../exec"
                        )

                        if (relayStatusMsg.isNotBlank()) {
                            Text(
                                text = relayStatusMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cleanSec = relaySecret.trim().ifBlank {
                                        GoogleDriveService.generateRelaySecret().also { relaySecret = it }
                                    }
                                    val scriptCode = GoogleDriveService.buildAppsScriptTemplate(cleanSec)
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("GVPL Drive Relay Script", scriptCode))
                                    viewModel.showMessage("Google Apps Script copied to clipboard.")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("storage_copy_apps_script_btn"),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Icon(GvplIcons.CopyDoc, contentDescription = "Copy Apps Script", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Apps Script")
                            }
                            OutlinedButton(
                                onClick = { showRelayGuide = !showRelayGuide },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(if (showRelayGuide) "Hide Guide" else "Setup Guide")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    relayStatusMsg = "Testing Company 5 TB Drive Relay..."
                                    viewModel.saveAndTestDriveRelay(relayUrl, relaySecret, relayOwnerEmail) { res ->
                                        relayStatusMsg = res.fold(
                                            onSuccess = { it },
                                            onFailure = { it.localizedMessage ?: "Relay test failed" }
                                        )
                                    }
                                },
                                enabled = !driveState.connecting,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("storage_save_test_relay_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                            ) {
                                Icon(GvplIcons.ShieldLock, contentDescription = "Save and Test 5TB Drive Relay", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (driveState.connecting) "Testing..." else "Save & Test 5 TB Relay")
                            }
                            if (relayActive) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.clearDriveRelayConfig()
                                        relayUrl = ""
                                        relayOwnerEmail = ""
                                        relayStatusMsg = "Relay disabled."
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text("Clear", color = t.dangerInk)
                                }
                            }
                        }

                        if (showRelayGuide) {
                            Surface(
                                color = t.cardSurface,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "One-Time 2-Minute Setup (Admin Only):",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = "1. Open https://script.google.com signed in as your 5 TB Google account (e.g. boomku3@gmail.com) and create a New Project.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Text(
                                        text = "2. Tap Copy Apps Script above, paste into Code.gs (replacing existing code), and Save.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Text(
                                        text = "3. Click Deploy -> New deployment -> Web app. Choose Execute as: Me and Who has access: Anyone, then authorize Drive access.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                    Text(
                                        text = "4. Copy the /exec Web App URL, paste above, and tap Save & Test 5 TB Relay.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Custom Storage API, Auto Data Transfer & Live Primary/Backup Switch
        GvplCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom Firebase Storage API & Auto Data Transfer",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Connect your own secondary Firebase project, auto-transfer all 36 ERP collections, and switch active storage directly from Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = if (session.isAdmin) "ADMIN" else "READ ONLY",
                    tone = if (session.isAdmin) BadgeTone.INFO else BadgeTone.WARNING
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(10.dp))

            ErpTextField(
                value = customProjectId,
                onValueChange = { customProjectId = it },
                label = "Custom Firebase Project ID",
                placeholder = "e.g. gvpl-erp-backup-prod",
                enabled = session.isAdmin
            )
            Spacer(Modifier.height(8.dp))
            ErpTextField(
                value = customApiKey,
                onValueChange = { customApiKey = it },
                label = "Custom Firebase API Key",
                placeholder = "AIzaSy...",
                enabled = session.isAdmin
            )
            Spacer(Modifier.height(8.dp))
            ErpTextField(
                value = customAppId,
                onValueChange = { customAppId = it },
                label = "Custom Firebase App ID",
                placeholder = "1:1234567890:android:abcdef123456",
                enabled = session.isAdmin
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = customDatabaseId,
                    onValueChange = { customDatabaseId = it },
                    label = "Firestore Database ID",
                    placeholder = "(default)",
                    enabled = session.isAdmin,
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = customBucket,
                    onValueChange = { customBucket = it },
                    label = "Storage Bucket (Optional)",
                    placeholder = "project.firebasestorage.app",
                    enabled = session.isAdmin,
                    modifier = Modifier.weight(1f)
                )
            }

            if (customTestStatus != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = t.headerSurface,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Text(
                        text = customTestStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (transferProgress.running || transferProgress.lastSummary.isNotBlank() || transferProgress.errorMessage != null || transferProgress.failedCollections.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val hasFailures = transferProgress.errorMessage != null || transferProgress.failedCollections.isNotEmpty()
                Surface(
                    color = t.headerSurface,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (hasFailures) t.dangerInk else t.accentPrimary)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text(
                            text = transferProgress.errorMessage ?: transferProgress.phase.ifBlank { transferProgress.lastSummary },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (hasFailures) t.dangerInk else t.textPrimary
                        )
                        if (transferProgress.running) {
                            Spacer(Modifier.height(6.dp))
                            val pct = (transferProgress.collectionIndex.toFloat() / transferProgress.totalCollections.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 1f)
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = t.accentPrimary,
                                trackColor = t.cardSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Copied ${transferProgress.copiedDocs} documents so far...",
                                style = MonoCodeStyle,
                                color = t.textSecondary
                            )
                        } else if (transferProgress.lastSummary.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = transferProgress.lastSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasFailures) t.warningInk else t.successInk
                            )
                        }
                        if (transferProgress.failedCollections.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Per-Collection Failure Breakdown (${transferProgress.failedCollections.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = t.dangerInk
                            )
                            transferProgress.failedCollections.entries.take(6).forEach { (colKey, errMsg) ->
                                Text(
                                    text = "$colKey: $errMsg",
                                    style = MonoCodeStyle,
                                    color = t.textSecondary
                                )
                            }
                            if (transferProgress.failedCollections.size > 6) {
                                Text(
                                    text = "...and ${transferProgress.failedCollections.size - 6} more failed collection(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                        }
                        if (!transferProgress.running && hasFailures && session.isAdmin && currentCustomConfig.isComplete()) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    viewModel.transferDataToCustomStorage(context, currentCustomConfig) { summary ->
                                        onUpdateSettings { it.copy(lastTransferSummary = summary) }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("storage_retry_transfer_btn"),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Retry Transfer")
                            }
                        }
                    }
                }
            }

            if (settings.lastTransferSummary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                KeyValueLine("Last Transfer", settings.lastTransferSummary)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                customFirebaseProjectId = currentCustomConfig.projectId,
                                customFirebaseApiKey = currentCustomConfig.apiKey,
                                customFirebaseAppId = currentCustomConfig.appId,
                                customFirebaseDatabaseId = currentCustomConfig.normalizedDatabaseId(),
                                customFirebaseStorageBucket = currentCustomConfig.storageBucket
                            )
                        }
                        viewModel.testCustomStorageApi(context, currentCustomConfig)
                    },
                    enabled = session.isAdmin && !transferProgress.running,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_test_custom_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("Save & Test API")
                }
                Button(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                customFirebaseProjectId = currentCustomConfig.projectId,
                                customFirebaseApiKey = currentCustomConfig.apiKey,
                                customFirebaseAppId = currentCustomConfig.appId,
                                customFirebaseDatabaseId = currentCustomConfig.normalizedDatabaseId(),
                                customFirebaseStorageBucket = currentCustomConfig.storageBucket
                            )
                        }
                        viewModel.transferDataToCustomStorage(context, currentCustomConfig) { summary ->
                            onUpdateSettings { it.copy(lastTransferSummary = summary) }
                        }
                    },
                    enabled = session.isAdmin && !transferProgress.running && currentCustomConfig.isComplete(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_auto_transfer_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text(if (transferProgress.running) "Transferring..." else "Auto-Transfer Data")
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(10.dp))

            Text(
                text = "Active Storage Failover Switch (Zero Downtime)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = t.textPrimary
            )
            Text(
                text = "If Primary Firebase hits quota or goes offline, switch directly to your Custom Backup Firebase while keeping Google Sign-In and Gemini AI active.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.switchActiveStorageProfile(context, "PRIMARY", currentCustomConfig) { prof ->
                            onUpdateSettings { it.copy(activeStorageProfile = prof) }
                        }
                    },
                    enabled = session.isAdmin && activeProfile != "PRIMARY",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_use_primary_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeProfile == "PRIMARY") t.successInk else t.accentPrimary
                    )
                ) {
                    Text(if (activeProfile == "PRIMARY") "Primary Active" else "Switch to Primary")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.switchActiveStorageProfile(context, "CUSTOM_BACKUP", currentCustomConfig) { prof ->
                            onUpdateSettings { it.copy(activeStorageProfile = prof) }
                        }
                    },
                    enabled = session.isAdmin && activeProfile != "CUSTOM_BACKUP" && currentCustomConfig.isComplete(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_use_backup_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (activeProfile == "CUSTOM_BACKUP") t.warningInk else t.accentPrimary)
                ) {
                    Text(
                        text = if (activeProfile == "CUSTOM_BACKUP") "Backup Active" else "Switch to Backup",
                        color = if (activeProfile == "CUSTOM_BACKUP") t.warningInk else t.accentPrimary
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Auto-Failover Health Guard",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Alert Admins immediately if Primary storage approaches 80% quota or fails",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                Switch(
                    checked = settings.autoFailoverEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoFailoverEnabled = v) } },
                    modifier = Modifier.testTag("sw_auto_failover"),
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = t.accentPrimary)
                )
            }
        }

        // 3. Complete 36-Collection Offline JSON Backup & Restore (Play-Policy Compliant SAF)
        GvplCard {
            Text(
                text = "Disaster Recovery: Full JSON Backup & Restore",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textPrimary
            )
            Text(
                text = "Export all 36 ERP collections into a portable JSON file, or restore a backup into your active or backup Firebase database.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
            Spacer(Modifier.height(8.dp))
            KeyValueLine("Last JSON Backup", settings.lastCloudBackupTime, isMono = true)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.exportFullWorkspaceJsonBackup(context) { ts ->
                            onUpdateSettings { it.copy(lastCloudBackupTime = ts) }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_export_json_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Icon(GvplIcons.ExportCsv, contentDescription = "Export JSON backup", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = { restoreJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    enabled = session.isAdmin && !transferProgress.running,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("storage_restore_json_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Icon(GvplIcons.DownloadCloud, contentDescription = "Restore JSON backup", tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore JSON", color = t.accentPrimary)
                }
            }
        }
    }

    if (showPlansDialog) {
        StoragePlansModalDialog(
            projectId = activeProjectId,
            usageMb = usageReport.estimatedMb,
            totalDocs = usageReport.totalDocs,
            onOpenUrl = { url ->
                CloudStorageManager.openSafeHttpsUrl(context, url).onFailure {
                    viewModel.showMessage("Could not open link: ${it.localizedMessage}")
                }
            },
            onDismiss = { showPlansDialog = false }
        )
    }
}

@Composable
private fun StoragePlansModalDialog(
    projectId: String,
    usageMb: Double,
    totalDocs: Int,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val urls = remember(projectId) { CloudStorageManager.buildFirebaseConsoleUrls(projectId) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Firebase & Gemini Storage Plans",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "Project: $projectId ($totalDocs docs, ${String.format(Locale.US, "%.2f", usageMb)} MB used)",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                }

                HorizontalDivider(color = t.border)

                StoragePlanOptionCard(
                    name = "Spark Plan (Free Tier)",
                    price = "Rs. 0 / month",
                    badge = "CURRENT BASE",
                    badgeTone = BadgeTone.INFO,
                    highlights = "1 GiB Firestore storage, 50K reads/day, 20K writes/day, Firebase Auth & Gemini AI Logic starter quota.",
                    ctaLabel = "View Spark Usage",
                    onClick = { onOpenUrl(urls["BILLING"].orEmpty()) },
                    testTag = "plan_spark_btn"
                )

                StoragePlanOptionCard(
                    name = "Blaze Plan (Pay-As-You-Go)",
                    price = "Pay Only For Usage",
                    badge = "RECOMMENDED FOR ERP",
                    badgeTone = BadgeTone.SUCCESS,
                    highlights = "Unlimited Firestore scaling (~$0.18/GiB/mo), Cloud Storage buckets (~$0.026/GB/mo), no daily lockout, high-throughput Gemini AI Logic.",
                    ctaLabel = "Upgrade on Official Firebase Billing",
                    isPrimary = true,
                    onClick = { onOpenUrl(urls["BILLING"].orEmpty()) },
                    testTag = "plan_blaze_btn"
                )

                StoragePlanOptionCard(
                    name = "Dedicated Enterprise Backup",
                    price = "Custom Firebase Project",
                    badge = "FAILOVER READY",
                    badgeTone = BadgeTone.WARNING,
                    highlights = "Run your own secondary Firebase project alongside Primary. Transfer all 36 collections and switch instantly from Settings.",
                    ctaLabel = "Open Google Cloud Billing",
                    onClick = { onOpenUrl(urls["GCP_BILLING"].orEmpty()) },
                    testTag = "plan_gcp_billing_btn"
                )

                HorizontalDivider(color = t.border)

                Text(
                    text = "Direct Official Console Portals",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = t.textSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onOpenUrl(urls["FIRESTORE"].orEmpty()) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("portal_firestore_btn"),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Firestore DB", style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(
                        onClick = { onOpenUrl(urls["STORAGE"].orEmpty()) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("portal_storage_btn"),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Storage Buckets", style = MaterialTheme.typography.labelMedium) }
                }

                OutlinedButton(
                    onClick = { onOpenUrl(urls["AI_STUDIO"].orEmpty()) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("portal_ai_studio_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(GvplIcons.AiAssistant, contentDescription = "Open Gemini AI Studio", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gemini AI Studio Billing & Quota")
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("close_storage_plans_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun StoragePlanOptionCard(
    name: String,
    price: String,
    badge: String,
    badgeTone: BadgeTone,
    highlights: String,
    ctaLabel: String,
    isPrimary: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = t.headerSurface,
        border = BorderStroke(1.dp, if (isPrimary) t.accentPrimary else t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                    Text(price, style = MonoCodeStyle, color = t.accentPrimary)
                }
                StatusBadge(label = badge, tone = badgeTone)
            }
            Text(highlights, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            if (isPrimary) {
                Button(
                    onClick = onClick,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(testTag),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text(ctaLabel)
                }
            } else {
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(testTag),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(ctaLabel)
                }
            }
        }
    }
}
