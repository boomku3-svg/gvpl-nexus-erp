package com.example.ui.screens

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
    val activeProfile by viewModel.activeStorageProfile.collectAsStateWithLifecycle()
    val usageReport by viewModel.storageUsageReport.collectAsStateWithLifecycle()
    val usageLoading by viewModel.storageUsageLoading.collectAsStateWithLifecycle()
    val transferProgress by viewModel.storageTransferProgress.collectAsStateWithLifecycle()
    val customTestStatus by viewModel.customStorageTestStatus.collectAsStateWithLifecycle()
    val driveState by viewModel.driveVaultState.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()

    var showPlansDialog by remember { mutableStateOf(false) }
    var driveCategory by remember { mutableStateOf("PDF_VAULT") }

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
                if (usageLoading) "Scanning 18 collections..." else "${usageReport.totalDocs} docs (${String.format(Locale.US, "%.2f", usageReport.estimatedMb)} MB / 1,024 MB Spark)"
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
                color = if (usageReport.usagePercent > 80f) t.dangerInk else t.accentPrimary,
                trackColor = t.headerSurface
            )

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
                        text = "Save heavy PDFs (GA Drawings, MTCs, Purchase Bills, Invoices, TPI) directly in your GVPL_ERP_PDFs Drive folder so Firestore 1 GB stays empty.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = when {
                        driveState.connected -> "CONNECTED"
                        driveState.linkedEmail.isNotBlank() || driveState.folderUrl.isNotBlank() -> "LINK REMEMBERED"
                        else -> "NOT LINKED"
                    },
                    tone = when {
                        driveState.connected -> BadgeTone.SUCCESS
                        driveState.linkedEmail.isNotBlank() || driveState.folderUrl.isNotBlank() -> BadgeTone.WARNING
                        else -> BadgeTone.INFO
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(10.dp))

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

            Spacer(Modifier.height(10.dp))
            if (!driveState.connected) {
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
                            driveState.linkedEmail.isNotBlank() -> "Reconnect Drive (${driveState.linkedEmail})"
                            else -> "Connect Google Drive (5 TB)"
                        }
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
                        OutlinedButton(
                            onClick = { viewModel.disconnectGoogleDrive(context) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Unlink")
                        }
                    }
                }
            } else {
                com.example.ui.components.ErpDropdownField(
                    label = "Upload PDF Category",
                    selectedValue = driveCategory,
                    options = listOf("PDF_VAULT", "GA_DRAWING", "VENDOR_MTC", "PURCHASE_BILL", "SALES_INVOICE", "CALIBRATION_TPI"),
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
                        Icon(GvplIcons.AuditHistory, contentDescription = "Upload PDF to Drive", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (driveState.uploading) "Uploading..." else "Upload PDF to Drive")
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
                                .heightIn(min = 44.dp)
                                .testTag("storage_drive_open_folder_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Open Drive Folder")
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
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                GoogleDriveService.openDriveUrl(context, file.webViewLink).onFailure {
                                                    viewModel.showMessage(it.localizedMessage ?: "Cannot open file")
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 40.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp)
                                        ) {
                                            Text("Open", style = MaterialTheme.typography.labelSmall)
                                        }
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
                        text = "Connect your own secondary Firebase project, auto-transfer all 18 ERP collections, and switch active storage directly from Settings.",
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

            if (transferProgress.running || transferProgress.lastSummary.isNotBlank() || transferProgress.errorMessage != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = t.headerSurface,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (transferProgress.errorMessage != null) t.dangerInk else t.accentPrimary)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text(
                            text = transferProgress.errorMessage ?: transferProgress.phase.ifBlank { transferProgress.lastSummary },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (transferProgress.errorMessage != null) t.dangerInk else t.textPrimary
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
                                color = t.successInk
                            )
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

        // 3. Complete 18-Collection Offline JSON Backup & Restore (Play-Policy Compliant SAF)
        GvplCard {
            Text(
                text = "Disaster Recovery: Full JSON Backup & Restore",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textPrimary
            )
            Text(
                text = "Export all 18 ERP collections into a portable JSON file, or restore a backup into your active or backup Firebase database.",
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
                    highlights = "Run your own secondary Firebase project alongside Primary. Transfer all 18 collections and switch instantly from Settings.",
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
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("portal_firestore_btn"),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Firestore DB", style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(
                        onClick = { onOpenUrl(urls["STORAGE"].orEmpty()) },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("portal_storage_btn"),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Storage Buckets", style = MaterialTheme.typography.labelMedium) }
                }

                OutlinedButton(
                    onClick = { onOpenUrl(urls["AI_STUDIO"].orEmpty()) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("portal_ai_studio_btn"),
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
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag(testTag),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text(ctaLabel)
                }
            } else {
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag(testTag),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(ctaLabel)
                }
            }
        }
    }
}
