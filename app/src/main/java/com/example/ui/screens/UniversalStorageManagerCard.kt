package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettingsState
import com.example.data.ConnectionProbeStatus
import com.example.data.CustomFirebaseConfig
import com.example.data.DatabaseProviderType
import com.example.data.DecryptedStorageConfigBundle
import com.example.data.ErpTreeFolder
import com.example.data.FileProviderType
import com.example.data.GoogleDriveService
import com.example.data.OtherCloudProtocol
import com.example.data.PrivateServerProtocol
import com.example.data.StorageActivityTone
import com.example.data.StorageConnectionProfile
import com.example.data.StoragePathBuilder
import com.example.data.StorageProfileSecrets
import com.example.data.StorageSyncMode
import com.example.data.UniversalStorageEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UniversalStorageManagerCard(
    viewModel: ErpViewModel,
    settings: AppSettingsState,
    customConfig: CustomFirebaseConfig,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val cloudConfig by viewModel.universalStorageConfig.collectAsStateWithLifecycle()
    val cloudSecrets by viewModel.universalStorageSecrets.collectAsStateWithLifecycle()
    val probeResults by viewModel.storageConnectionResults.collectAsStateWithLifecycle()
    val testingId by viewModel.testingConnectionProfileId.collectAsStateWithLifecycle()
    val liveMirror by viewModel.liveMirrorStatus.collectAsStateWithLifecycle()
    val transferProgress by viewModel.storageTransferProgress.collectAsStateWithLifecycle()
    val offlineQueue by viewModel.offlineStorageQueue.collectAsStateWithLifecycle()
    val offlineQueueSyncing by viewModel.offlineQueueSyncing.collectAsStateWithLifecycle()
    val migrationCheckpoint by viewModel.migrationCheckpoint.collectAsStateWithLifecycle()
    val migrationIntegrityReport by viewModel.migrationIntegrityReport.collectAsStateWithLifecycle()
    val storageActivityFeed by viewModel.storageActivityFeed.collectAsStateWithLifecycle()

    val draftConfig by viewModel.storageDraftConfig.collectAsStateWithLifecycle()
    val draftSecrets by viewModel.storageDraftSecrets.collectAsStateWithLifecycle()
    val allowlistText by viewModel.storageDraftAllowlistText.collectAsStateWithLifecycle()
    val isSavingStorage by viewModel.savingStorageSettings.collectAsStateWithLifecycle()
    val isSwitchingProvider by viewModel.switchingStorageProvider.collectAsStateWithLifecycle()
    val lastDiagnostic by viewModel.storageLastDiagnostic.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.initStorageLocalState(context)
    }

    LaunchedEffect(cloudConfig, cloudSecrets) {
        viewModel.syncStorageDraftFromCloudIfClean(cloudConfig, cloudSecrets)
    }

    var activeTab by remember { mutableStateOf("DATABASE") } // DATABASE or FILES
    var editingTarget by remember { mutableStateOf("PRIVATE_SERVER") } // PRIVATE_SERVER or OTHER_CLOUD
    var showTokenSecret by remember { mutableStateOf(false) }
    var showS3Secret by remember { mutableStateOf(false) }
    var showTreePreview by remember { mutableStateOf(false) }
    var showStarterKit by remember { mutableStateOf(false) }
    var showIntegrityDetails by remember { mutableStateOf(false) }
    var expandActivityLog by remember { mutableStateOf(false) }

    // Encrypted Vault Export / Import state
    var showExportVaultDialog by remember { mutableStateOf(false) }
    var exportPassphrase by remember { mutableStateOf("") }
    var exportConfirmPassphrase by remember { mutableStateOf("") }
    var exportVaultError by remember { mutableStateOf<String?>(null) }

    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var importPassphrase by remember { mutableStateOf("") }
    var importVaultError by remember { mutableStateOf<String?>(null) }
    var previewedBundle by remember { mutableStateOf<DecryptedStorageConfigBundle?>(null) }

    val parseAllowlistFn: () -> List<String> = {
        allowlistText
            .split(",", "\n", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    val createVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val finalConfig = draftConfig.copy(lanAllowlistHosts = parseAllowlistFn())
            viewModel.exportEncryptedStorageConfigToUri(
                context = context,
                uri = uri,
                draftConfig = finalConfig,
                draftSecrets = draftSecrets,
                passphrase = exportPassphrase
            )
            exportPassphrase = ""
            exportConfirmPassphrase = ""
            showExportVaultDialog = false
        }
    }

    val openVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            importPassphrase = ""
            importVaultError = null
            previewedBundle = null
        }
    }

    val isDbTab = activeTab == "DATABASE"
    val isOtherCloud = editingTarget == "OTHER_CLOUD"

    val currentProfile: StorageConnectionProfile = when {
        isDbTab && !isOtherCloud -> draftConfig.privateDatabaseProfile
        isDbTab && isOtherCloud -> draftConfig.otherCloudDatabaseProfile
        !isDbTab && !isOtherCloud -> draftConfig.privateFilesProfile
        else -> draftConfig.otherCloudFilesProfile
    }

    val currentSecrets: StorageProfileSecrets = when {
        isDbTab && !isOtherCloud -> draftSecrets.privateDatabaseSecrets
        isDbTab && isOtherCloud -> draftSecrets.otherCloudDatabaseSecrets
        !isDbTab && !isOtherCloud -> draftSecrets.privateFilesSecrets
        else -> draftSecrets.otherCloudFilesSecrets
    }

    fun updateCurrentProfile(transform: (StorageConnectionProfile) -> StorageConnectionProfile) {
        viewModel.updateStorageDraftConfig { cur ->
            when {
                isDbTab && !isOtherCloud -> cur.copy(privateDatabaseProfile = transform(cur.privateDatabaseProfile))
                isDbTab && isOtherCloud -> cur.copy(otherCloudDatabaseProfile = transform(cur.otherCloudDatabaseProfile))
                !isDbTab && !isOtherCloud -> cur.copy(privateFilesProfile = transform(cur.privateFilesProfile))
                else -> cur.copy(otherCloudFilesProfile = transform(cur.otherCloudFilesProfile))
            }
        }
    }

    fun updateCurrentSecrets(transform: (StorageProfileSecrets) -> StorageProfileSecrets) {
        viewModel.updateStorageDraftSecrets { cur ->
            when {
                isDbTab && !isOtherCloud -> cur.copy(privateDatabaseSecrets = transform(cur.privateDatabaseSecrets))
                isDbTab && isOtherCloud -> cur.copy(otherCloudDatabaseSecrets = transform(cur.otherCloudDatabaseSecrets))
                !isDbTab && !isOtherCloud -> cur.copy(privateFilesSecrets = transform(cur.privateFilesSecrets))
                else -> cur.copy(otherCloudFilesSecrets = transform(cur.otherCloudFilesSecrets))
            }
        }
    }

    fun parseAllowlist(): List<String> = allowlistText
        .split(",", "\n", ";")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()

    val probeResult = probeResults[currentProfile.id]
    val isTestingThis = testingId == currentProfile.id

    GvplCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Universal Multi-Storage & Private Server Manager",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary
                )
                Text(
                    text = "Pre-built zero-recode connectors for Private Server (PC, Phone, Pi 5, NAS), WebDAV, S3, SFTP/LAN Gateway, Supabase, Firebase, and 5 TB Drive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            StatusBadge(
                label = if (session.isAdmin) "HOT-SWAP READY" else "READ ONLY",
                tone = if (session.isAdmin) BadgeTone.SUCCESS else BadgeTone.WARNING
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(10.dp))

        // Active Telemetry Summary Strip
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KeyValueLine("Active Database (JSON)", cloudConfig.activeDatabaseProvider.label, isMono = true)
                KeyValueLine("Active File Vault (PDFs)", cloudConfig.activeFileProvider.label, isMono = true)
                KeyValueLine(
                    "Live Mirror / Backup",
                    if (cloudConfig.liveMirrorTarget == "NONE") "Off (Manual / Standby)" else "${cloudConfig.liveMirrorTarget} (${liveMirror.lastMessage})"
                )
                KeyValueLine("Google Sign-In & Gemini AI", "Always Active (Uninterrupted)")
            }
        }

        Spacer(Modifier.height(8.dp))

        // Local Encrypted Offline Queue & Auto-Sync Status Bar
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (offlineQueue.isEmpty()) t.headerSurface else t.warningBg,
            border = BorderStroke(1.dp, if (offlineQueue.isEmpty()) t.border else t.warningBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (offlineQueue.isEmpty()) GvplIcons.Check else GvplIcons.ClockPending,
                            contentDescription = "Offline queue status",
                            tint = if (offlineQueue.isEmpty()) t.successInk else t.warningInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Encrypted Offline Queue & Auto-Sync",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary
                        )
                    }
                    StatusBadge(
                        label = when {
                            offlineQueueSyncing -> "SYNCING..."
                            offlineQueue.isEmpty() -> "QUEUE CLEAR"
                            else -> "${offlineQueue.size} PENDING SYNC"
                        },
                        tone = when {
                            offlineQueueSyncing -> BadgeTone.INFO
                            offlineQueue.isEmpty() -> BadgeTone.SUCCESS
                            else -> BadgeTone.WARNING
                        },
                        modifier = Modifier.testTag("universal_offline_queue_badge")
                    )
                }
                if (offlineQueue.isEmpty()) {
                    Text(
                        text = "Unreachable Private Server entries and PDF/document uploads auto-cache locally in AES-256 storage and auto-sync when connectivity returns.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                } else {
                    val queuedBytes = offlineQueue.sumOf { it.sizeBytes.coerceAtLeast(it.payloadJson.length.toLong()) }
                    val latest = offlineQueue.last()
                    Text(
                        text = "${offlineQueue.size} queued item(s) (${GoogleDriveService.formatStorageBytes(queuedBytes)}) • Latest: ${latest.fileName.ifBlank { "${latest.collectionName}/${latest.docId}" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    if (latest.lastError.isNotBlank()) {
                        Text(
                            text = "Last retry note: ${latest.lastError}",
                            style = MonoCodeStyle,
                            color = t.warningInk
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = { viewModel.flushOfflineStorageQueue(context, manual = true) },
                        enabled = !offlineQueueSyncing,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("universal_sync_queue_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(GvplIcons.RefreshSync, contentDescription = "Sync offline queue now", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (offlineQueueSyncing) "Syncing Queue..." else "Sync Queue Now")
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Domain Mode Tabs: (A) Database vs (B) Files
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = isDbTab,
                onClick = { activeTab = "DATABASE" },
                label = { Text("(A) Database / JSON") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_tab_database"),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = t.accentPrimary.copy(alpha = 0.16f),
                    selectedLabelColor = t.accentPrimary
                )
            )
            FilterChip(
                selected = !isDbTab,
                onClick = { activeTab = "FILES" },
                label = { Text("(B) Files / PDFs / MTCs") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_tab_files"),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = t.accentPrimary.copy(alpha = 0.16f),
                    selectedLabelColor = t.accentPrimary
                )
            )
        }

        Spacer(Modifier.height(8.dp))

        // Instant One-Tap Hot-Swap Provider Switcher
        Text(
            text = if (isDbTab) "Instant Hot-Swap Active Database Provider" else "Instant Hot-Swap Active File Vault Provider",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = t.textPrimary
        )
        Spacer(Modifier.height(6.dp))

        if (isDbTab) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                DatabaseProviderType.entries.forEach { provider ->
                    val isActive = cloudConfig.activeDatabaseProvider == provider
                    FilterChip(
                        selected = isActive,
                        enabled = session.isAdmin,
                        onClick = {
                            if (provider == DatabaseProviderType.PRIVATE_SERVER) {
                                editingTarget = "PRIVATE_SERVER"
                            } else if (provider == DatabaseProviderType.OTHER_CLOUD) {
                                editingTarget = "OTHER_CLOUD"
                            }
                            viewModel.activateDatabaseProvider(
                                context = context,
                                provider = provider,
                                customCfg = customConfig
                            ) { prof ->
                                onUpdateSettings { it.copy(activeStorageProfile = prof) }
                            }
                        },
                        label = {
                            Text(if (isActive) "${provider.label} [ACTIVE]" else provider.label)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hotswap_db_${provider.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = t.successInk.copy(alpha = 0.18f),
                            selectedLabelColor = t.successInk
                        )
                    )
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FileProviderType.entries.forEach { provider ->
                    val isActive = cloudConfig.activeFileProvider == provider
                    FilterChip(
                        selected = isActive,
                        enabled = session.isAdmin,
                        onClick = {
                            if (provider == FileProviderType.PRIVATE_SERVER) {
                                editingTarget = "PRIVATE_SERVER"
                            } else if (provider == FileProviderType.OTHER_CLOUD) {
                                editingTarget = "OTHER_CLOUD"
                            }
                            viewModel.activateFileProvider(provider)
                        },
                        label = {
                            Text(if (isActive) "${provider.label} [ACTIVE]" else provider.label)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hotswap_files_${provider.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = t.successInk.copy(alpha = 0.18f),
                            selectedLabelColor = t.successInk
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(10.dp))

        // Target Server Profile Editor Selector: Private Server vs Other Cloud
        Text(
            text = if (isDbTab) "Configure Database Server Connector" else "Configure File Vault Server Connector",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = t.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !isOtherCloud,
                onClick = { editingTarget = "PRIVATE_SERVER" },
                label = { Text("Private Server (Self-Hosted)") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("edit_target_private_server")
            )
            FilterChip(
                selected = isOtherCloud,
                onClick = { editingTarget = "OTHER_CLOUD" },
                label = { Text("Other Cloud (Supabase/Webhook)") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("edit_target_other_cloud")
            )
        }

        Spacer(Modifier.height(8.dp))

        // Protocol Selector Chips
        Text(
            text = "Protocol Adapter",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = t.textSecondary
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (!isOtherCloud) {
                PrivateServerProtocol.entries.forEach { proto ->
                    FilterChip(
                        selected = currentProfile.protocol == proto,
                        enabled = session.isAdmin,
                        onClick = { updateCurrentProfile { it.copy(protocol = proto) } },
                        label = { Text(proto.label) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("proto_${proto.name.lowercase()}")
                    )
                }
            } else {
                OtherCloudProtocol.entries.forEach { proto ->
                    FilterChip(
                        selected = currentProfile.otherCloudProtocol == proto,
                        enabled = session.isAdmin,
                        onClick = { updateCurrentProfile { it.copy(otherCloudProtocol = proto) } },
                        label = { Text(proto.label) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("other_proto_${proto.name.lowercase()}")
                    )
                }
            }
        }

        if (!isOtherCloud && currentProfile.protocol == PrivateServerProtocol.SFTP_FTP_GATEWAY) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "LAN HTTP Gateway Bridge Mode: Android connects to the Node.js HTTP/HTTPS bridge (default port 8787) exposing GET /api/health, POST /api/files/upload, and POST /api/db/collections/:name. Do not enter raw sftp:// URLs or SSH port 22.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Connection Form Fields
        ErpTextField(
            value = currentProfile.label,
            onValueChange = { v -> updateCurrentProfile { it.copy(label = v) } },
            label = "Server Display Label",
            placeholder = "GVPL Office NAS / Raspberry Pi 5 SSD",
            enabled = session.isAdmin
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = currentProfile.hostUrl,
                onValueChange = { v -> updateCurrentProfile { it.copy(hostUrl = v) } },
                label = "Host URL / IP / Tunnel Domain",
                placeholder = "https://nas.gvpl.in or http://raspberrypi.local",
                enabled = session.isAdmin,
                modifier = Modifier.weight(2f)
            )
            ErpTextField(
                value = currentProfile.port,
                onValueChange = { v -> updateCurrentProfile { it.copy(port = v) } },
                label = "Port",
                placeholder = "8787 / 443",
                keyboardType = KeyboardType.Number,
                enabled = session.isAdmin,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = currentProfile.usernameOrClientId,
                onValueChange = { v -> updateCurrentProfile { it.copy(usernameOrClientId = v) } },
                label = if (!isOtherCloud && currentProfile.protocol == PrivateServerProtocol.S3_COMPATIBLE) {
                    "S3 Access Key ID"
                } else {
                    "Username / Client ID"
                },
                placeholder = "gvpl_admin",
                enabled = session.isAdmin,
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = currentProfile.rootPath,
                onValueChange = { v -> updateCurrentProfile { it.copy(rootPath = v) } },
                label = "Root Folder Path",
                placeholder = StoragePathBuilder.DEFAULT_ROOT_FOLDER,
                enabled = session.isAdmin,
                modifier = Modifier.weight(1f)
            )
        }

        val needsBucketOrRegion = (!isOtherCloud && currentProfile.protocol == PrivateServerProtocol.S3_COMPATIBLE) ||
            (isOtherCloud && currentProfile.otherCloudProtocol == OtherCloudProtocol.SUPABASE_REST)
        if (needsBucketOrRegion) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = currentProfile.bucketOrContainer,
                    onValueChange = { v -> updateCurrentProfile { it.copy(bucketOrContainer = v) } },
                    label = "Bucket / Container",
                    placeholder = "gvpl-erp",
                    enabled = session.isAdmin,
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = currentProfile.region,
                    onValueChange = { v -> updateCurrentProfile { it.copy(region = v) } },
                    label = "Region",
                    placeholder = "us-east-1 / auto",
                    enabled = session.isAdmin,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (session.isAdmin) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                ErpTextField(
                    value = if (showTokenSecret) currentSecrets.passwordOrToken else "*".repeat(currentSecrets.passwordOrToken.length.coerceIn(0, 20)),
                    onValueChange = { v -> if (showTokenSecret) updateCurrentSecrets { it.copy(passwordOrToken = v) } },
                    label = if (currentSecrets.passwordOrToken.isNotBlank()) {
                        "Password / API Token (Saved in Vault)"
                    } else {
                        "Password / API Key / Bearer Token (Admin Vault)"
                    },
                    placeholder = "Paste server token or password",
                    enabled = showTokenSecret,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { showTokenSecret = !showTokenSecret },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (showTokenSecret) "Hide" else "Edit")
                }
            }

            if (!isOtherCloud && currentProfile.protocol == PrivateServerProtocol.S3_COMPATIBLE) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    ErpTextField(
                        value = if (showS3Secret) currentSecrets.secretAccessKey else "*".repeat(currentSecrets.secretAccessKey.length.coerceIn(0, 20)),
                        onValueChange = { v -> if (showS3Secret) updateCurrentSecrets { it.copy(secretAccessKey = v) } },
                        label = "S3 Secret Access Key (Admin Vault)",
                        placeholder = "MinIO / R2 / AWS Secret Key",
                        enabled = showS3Secret,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { showS3Secret = !showS3Secret },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (showS3Secret) "Hide" else "Edit")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            ErpTextField(
                value = currentSecrets.customHeadersJson,
                onValueChange = { v -> updateCurrentSecrets { it.copy(customHeadersJson = v) } },
                label = "Custom Headers JSON (Optional)",
                placeholder = "{\"X-CF-Access-Token\":\"...\"}",
                singleLine = false,
                minLines = 2
            )
        } else {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tokens, passwords, and S3 secret keys are stored in the Admin-Only Vault (hidden for staff accounts).",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }

        Spacer(Modifier.height(8.dp))

        // Security & LAN HTTP Allowlist Toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Require HTTPS / TLS Encryption",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = t.textPrimary
                )
                Text(
                    text = "Recommended for internet access via Cloudflare Tunnel, Tailscale, or Reverse Proxy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            Switch(
                checked = currentProfile.useTls,
                enabled = session.isAdmin,
                onCheckedChange = { v -> updateCurrentProfile { it.copy(useTls = v) } },
                modifier = Modifier.testTag("sw_storage_use_tls"),
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = t.accentPrimary)
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Allow Local LAN HTTP (Office Wi-Fi Only)",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = t.textPrimary
                )
                Text(
                    text = "Permits cleartext http:// only for RFC1918 LAN IPs (192.168.x.x, 10.x.x.x, *.local, Tailscale 100.x).",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            Switch(
                checked = draftConfig.allowLanHttp || currentProfile.allowLanHttp,
                enabled = session.isAdmin,
                onCheckedChange = { v ->
                    viewModel.updateStorageDraftConfig { cur ->
                        val updated = cur.copy(allowLanHttp = v)
                        when {
                            isDbTab && !isOtherCloud -> updated.copy(privateDatabaseProfile = updated.privateDatabaseProfile.copy(allowLanHttp = v))
                            isDbTab && isOtherCloud -> updated.copy(otherCloudDatabaseProfile = updated.otherCloudDatabaseProfile.copy(allowLanHttp = v))
                            !isDbTab && !isOtherCloud -> updated.copy(privateFilesProfile = updated.privateFilesProfile.copy(allowLanHttp = v))
                            else -> updated.copy(otherCloudFilesProfile = updated.otherCloudFilesProfile.copy(allowLanHttp = v))
                        }
                    }
                },
                modifier = Modifier.testTag("sw_allow_lan_http"),
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = t.accentPrimary)
            )
        }

        AnimatedVisibility(visible = draftConfig.allowLanHttp || currentProfile.allowLanHttp) {
            Column(modifier = Modifier.padding(top = 6.dp)) {
                ErpTextField(
                    value = allowlistText,
                    onValueChange = { viewModel.updateStorageDraftAllowlist(it) },
                    label = "Allowed LAN HTTP Hosts (Optional Allowlist)",
                    placeholder = "127.0.0.1, localhost, 192.168.1.50, raspberrypi.local",
                    enabled = session.isAdmin
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Sync Mode & Live Mirror Selector
        Text(
            text = "Sync Mode & Live Mirror Target",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = t.textSecondary
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StorageSyncMode.entries.forEach { mode ->
                FilterChip(
                    selected = currentProfile.syncMode == mode,
                    enabled = session.isAdmin,
                    onClick = {
                        viewModel.updateStorageDraftConfig { cur ->
                            val updatedProfile = when {
                                isDbTab && !isOtherCloud -> cur.copy(privateDatabaseProfile = cur.privateDatabaseProfile.copy(syncMode = mode))
                                isDbTab && isOtherCloud -> cur.copy(otherCloudDatabaseProfile = cur.otherCloudDatabaseProfile.copy(syncMode = mode))
                                !isDbTab && !isOtherCloud -> cur.copy(privateFilesProfile = cur.privateFilesProfile.copy(syncMode = mode))
                                else -> cur.copy(otherCloudFilesProfile = cur.otherCloudFilesProfile.copy(syncMode = mode))
                            }
                            if (mode == StorageSyncMode.LIVE_MIRROR) {
                                updatedProfile.copy(liveMirrorTarget = if (isOtherCloud) "OTHER_CLOUD" else "PRIVATE_SERVER")
                            } else if (updatedProfile.liveMirrorTarget == (if (isOtherCloud) "OTHER_CLOUD" else "PRIVATE_SERVER")) {
                                updatedProfile.copy(liveMirrorTarget = "NONE")
                            } else {
                                updatedProfile
                            }
                        }
                    },
                    label = { Text(mode.label) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sync_mode_${mode.name.lowercase()}")
                )
            }
        }

        if (probeResult != null) {
            Spacer(Modifier.height(8.dp))
            val probeColor = when (probeResult.status) {
                ConnectionProbeStatus.CONNECTED -> t.successInk
                ConnectionProbeStatus.LAN_BLOCKED, ConnectionProbeStatus.AUTH_ERROR -> t.warningInk
                else -> t.dangerInk
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, probeColor.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Probe: ${probeResult.status.label}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = probeColor
                        )
                        Text(
                            text = "${probeResult.latencyMs} ms",
                            style = MonoCodeStyle,
                            color = t.textPrimary
                        )
                    }
                    Text(
                        text = probeResult.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    val freeStr = probeResult.freeBytes?.let { GoogleDriveService.formatStorageBytes(it) } ?: "Not reported"
                    KeyValueLine("Permissions / Free Space", "Read=${probeResult.canRead}, Write=${probeResult.canWrite} | Free=$freeStr", isMono = true)
                }
            }
        }

        if (transferProgress.running || transferProgress.lastSummary.isNotBlank() || transferProgress.errorMessage != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, if (transferProgress.errorMessage != null) t.dangerInk else t.accentPrimary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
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
                    }
                }
            }
        }

        val diag = lastDiagnostic
        if (diag != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("universal_diagnostic_card")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadge(label = diag.category.label.uppercase(), tone = BadgeTone.DANGER)
                        Text(
                            text = "${diag.operationLabel} • ${diag.timestamp}",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                    Text(
                        text = diag.detail,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = t.dangerInk
                    )
                    Text(
                        text = "Fix: ${diag.suggestedFix}",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.retryLastStorageOperation() },
                            enabled = session.isAdmin && !isSavingStorage && !isSwitchingProvider && !transferProgress.running,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("universal_diagnostic_retry_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Icon(GvplIcons.RefreshSync, contentDescription = "Retry operation", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                        OutlinedButton(
                            onClick = { viewModel.clearStorageDiagnostic() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("universal_diagnostic_dismiss_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Primary Actions: Test Live Connection + Save Server Profile
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val allowHosts = parseAllowlist()
                    viewModel.testUniversalStorageConnection(
                        profile = currentProfile,
                        secrets = currentSecrets,
                        globalAllowLanHttp = draftConfig.allowLanHttp,
                        lanAllowlist = allowHosts,
                        isOtherCloud = isOtherCloud
                    )
                },
                enabled = session.isAdmin && !isTestingThis && !isSwitchingProvider,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_test_connection_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(GvplIcons.RefreshSync, contentDescription = "Test Live Connection", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isTestingThis) "Testing..." else "Test Live Connection")
            }

            Button(
                onClick = {
                    val finalConfig = draftConfig.copy(lanAllowlistHosts = parseAllowlist())
                    viewModel.saveUniversalStorageSettings(finalConfig, draftSecrets)
                },
                enabled = session.isAdmin && !isSavingStorage && !isSwitchingProvider,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_save_profile_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(GvplIcons.ShieldLock, contentDescription = "Save Server Profile", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isSavingStorage) "Saving..." else "Save Profile")
            }
        }

        Spacer(Modifier.height(8.dp))

        // 2-Way Data Migration Controls (Push Cloud -> Server / Pull Server -> Cloud)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val finalConfig = draftConfig.copy(lanAllowlistHosts = parseAllowlist())
                    viewModel.saveUniversalStorageSettings(finalConfig, draftSecrets) {
                        viewModel.runTwoWayStorageSync("PUSH", useOtherCloud = isOtherCloud, resumeFromCheckpoint = false)
                    }
                },
                enabled = session.isAdmin && !transferProgress.running && !isSavingStorage && !isSwitchingProvider,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_push_sync_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Push 36 Cols -> Server")
            }
            OutlinedButton(
                onClick = {
                    val finalConfig = draftConfig.copy(lanAllowlistHosts = parseAllowlist())
                    viewModel.saveUniversalStorageSettings(finalConfig, draftSecrets) {
                        viewModel.runTwoWayStorageSync("PULL", useOtherCloud = isOtherCloud, resumeFromCheckpoint = false)
                    }
                },
                enabled = session.isAdmin && !transferProgress.running && !isSavingStorage && !isSwitchingProvider,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_pull_sync_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Pull Server -> Cloud")
            }
        }

        // Resumable Migration Checkpoint Banner (if paused mid-transfer)
        val activeChk = migrationCheckpoint
        if (activeChk != null && !transferProgress.running) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Incomplete ${activeChk.direction} Checkpoint Saved",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = t.warningInk
                        )
                        StatusBadge(
                            label = "${activeChk.completedCollections.size}/${activeChk.totalCollections} COLS",
                            tone = BadgeTone.WARNING
                        )
                    }
                    Text(
                        text = "${activeChk.copiedDocs} docs transferred to ${activeChk.profileLabel} (${activeChk.updatedAtIso}). Resume cleanly from the next pending collection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textPrimary
                    )
                    if (activeChk.lastError.isNotBlank()) {
                        Text(
                            text = activeChk.lastError,
                            style = MonoCodeStyle,
                            color = t.dangerInk
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.runTwoWayStorageSync(
                                    direction = activeChk.direction,
                                    useOtherCloud = activeChk.isOtherCloud,
                                    resumeFromCheckpoint = true
                                )
                            },
                            enabled = session.isAdmin,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("universal_resume_sync_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Icon(GvplIcons.RefreshSync, contentDescription = "Resume migration", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Resume (${activeChk.completedCollections.size}/${activeChk.totalCollections})")
                        }
                        OutlinedButton(
                            onClick = { viewModel.discardMigrationCheckpoint(context) },
                            enabled = session.isAdmin,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("universal_discard_checkpoint_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Discard checkpoint", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Discard")
                        }
                    }
                }
            }
        }

        // Migration SHA-256 Integrity Report & Source Safety Lock
        val integrityReport = migrationIntegrityReport
        if (integrityReport != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(
                    1.dp,
                    if (integrityReport.allChecksumsMatched) t.successBorder else t.warningBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SHA-256 Integrity & Source Safety Lock (${integrityReport.direction})",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(
                            label = if (integrityReport.allChecksumsMatched) "SHA-256 VERIFIED" else "PARTIAL MATCH",
                            tone = if (integrityReport.allChecksumsMatched) BadgeTone.SUCCESS else BadgeTone.WARNING
                        )
                    }
                    KeyValueLine(
                        "Collections Verified",
                        "${integrityReport.verifiedCollections}/${integrityReport.totalCollections} (${integrityReport.totalDocs} docs • ${GoogleDriveService.formatStorageBytes(integrityReport.totalBytes)})",
                        isMono = true
                    )
                    KeyValueLine("Manifest SHA-256", integrityReport.manifestSha256.take(24) + "...", isMono = true)
                    if (integrityReport.resumedFromCount > 0) {
                        KeyValueLine("Resumed From Checkpoint", "${integrityReport.resumedFromCount} collections reused", isMono = true)
                    }

                    // Source Safety Lock Guarantee
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (integrityReport.adminVerifiedSafetyUnlock) t.successBg else t.warningBg,
                        border = BorderStroke(1.dp, if (integrityReport.adminVerifiedSafetyUnlock) t.successBorder else t.warningBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = GvplIcons.ShieldLock,
                                    contentDescription = "Source data safety lock",
                                    tint = if (integrityReport.adminVerifiedSafetyUnlock) t.successInk else t.warningInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (integrityReport.adminVerifiedSafetyUnlock) {
                                        "INTEGRITY CONFIRMED BY ${integrityReport.verifiedByAdmin.uppercase()} (${integrityReport.verifiedAtIso})"
                                    } else {
                                        "SOURCE DATA PROTECTED (SAFETY LOCK ACTIVE)"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (integrityReport.adminVerifiedSafetyUnlock) t.successInk else t.warningInk
                                )
                            }
                            Text(
                                text = "Source collections and remote documents are NEVER auto-deleted after migration. Confirm verification once you have checked your target backup.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            if (session.isAdmin && !integrityReport.adminVerifiedSafetyUnlock) {
                                Button(
                                    onClick = { viewModel.confirmMigrationIntegritySafetyLock(context) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("universal_confirm_integrity_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                ) {
                                    Icon(GvplIcons.Check, contentDescription = "Confirm integrity verified", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Confirm Integrity Verified")
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showIntegrityDetails = !showIntegrityDetails },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("universal_toggle_integrity_details_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(if (showIntegrityDetails) "Hide Collection Checksums" else "View Collection SHA-256 Details (${integrityReport.collectionChecks.size})")
                    }

                    AnimatedVisibility(visible = showIntegrityDetails) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            integrityReport.collectionChecks.forEach { chk ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${chk.collection} (${chk.docCount} docs, ${GoogleDriveService.formatStorageBytes(chk.byteSize)})",
                                        style = MonoCodeStyle,
                                        color = t.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${chk.targetSha256.ifBlank { chk.sourceSha256 }.take(10)} • ${if (chk.verified) "OK" else "CHK"}",
                                        style = MonoCodeStyle,
                                        color = if (chk.verified) t.successInk else t.warningInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Admin-Only Encrypted Config Export / Import (.gvplcfg.json)
        if (session.isAdmin) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        exportPassphrase = ""
                        exportConfirmPassphrase = ""
                        exportVaultError = null
                        showExportVaultDialog = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("universal_export_config_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(GvplIcons.KeyLock, contentDescription = "Export encrypted storage vault", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export Encrypted Vault")
                }
                OutlinedButton(
                    onClick = { openVaultLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("universal_import_config_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(GvplIcons.DownloadCloud, contentDescription = "Import encrypted storage vault", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Encrypted Vault")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Tree Folder Structure Preview + Self-Hosted Server Starter Kit Toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showTreePreview = !showTreePreview },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_toggle_tree_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(if (showTreePreview) "Hide Tree Folders" else "GVPL_ERP/ Tree (14)")
            }
            OutlinedButton(
                onClick = { showStarterKit = !showStarterKit },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universal_toggle_starter_kit_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(if (showStarterKit) "Hide Server Kit" else "Server & SFTP Kit")
            }
        }

        AnimatedVisibility(visible = showTreePreview) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val cleanRoot = StoragePathBuilder.sanitizeRootFolder(currentProfile.rootPath)
                    Text(
                        text = "Standardized Tree Folder Structure ($cleanRoot/)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    ErpTreeFolder.entries.forEach { folder ->
                        Text(
                            text = "$cleanRoot/${folder.relativePath}/",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showStarterKit) {
            val kitCode = remember(currentProfile.rootPath) {
                UniversalStorageEngine.buildSelfHostedGatewayStarterKit(currentProfile.rootPath)
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Self-Hosted Node.js + SFTP/LAN Gateway Kit",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("GVPL Server Starter Kit", kitCode))
                                viewModel.showMessage("Server & SFTP Gateway starter script copied to clipboard.")
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("universal_copy_kit_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(GvplIcons.CopyDoc, contentDescription = "Copy server starter kit", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                    }
                    Text(
                        text = "Run this lightweight gateway on Raspberry Pi 5 (with 1 TB NVMe SSD), office PC, NAS, or Android Termux, then enter your Cloudflare Tunnel / Tailscale HTTPS or LAN IP above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    Text(
                        text = kitCode,
                        style = MonoCodeStyle,
                        color = t.textPrimary,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = t.border)
        Spacer(Modifier.height(8.dp))

        // Compact Read-Only Storage Activity / Audit Log
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = GvplIcons.AuditHistory,
                            contentDescription = "Storage activity log",
                            tint = t.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Storage Activity & Failover Audit Log (Read-Only)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary
                        )
                    }
                    StatusBadge(label = "${storageActivityFeed.size} EVENTS", tone = BadgeTone.INFO)
                }
                if (storageActivityFeed.isEmpty()) {
                    Text(
                        text = "No storage switches, mirror failovers, or migrations logged yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                } else {
                    val visibleCount = if (expandActivityLog) 20 else 5
                    storageActivityFeed.take(visibleCount).forEach { entry ->
                        val tone = when (entry.tone) {
                            StorageActivityTone.SUCCESS -> BadgeTone.SUCCESS
                            StorageActivityTone.WARNING -> BadgeTone.WARNING
                            StorageActivityTone.DANGER -> BadgeTone.DANGER
                            StorageActivityTone.INFO -> BadgeTone.INFO
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusBadge(label = entry.action, tone = tone)
                                    Text(
                                        text = "${entry.timestamp} • ${entry.actorName}",
                                        style = MonoCodeStyle,
                                        color = t.textSecondary
                                    )
                                }
                                Text(
                                    text = "${entry.targetLabel}: ${entry.summary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textPrimary
                                )
                            }
                        }
                    }
                    if (storageActivityFeed.size > 5) {
                        OutlinedButton(
                            onClick = { expandActivityLog = !expandActivityLog },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("universal_toggle_activity_log_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(if (expandActivityLog) "Show Compact (Latest 5)" else "Show More (${storageActivityFeed.size.coerceAtMost(20)} Events)")
                        }
                    }
                }
            }
        }
    }

    // Export Encrypted Vault Dialog
    if (showExportVaultDialog) {
        ErpFormDialog(
            title = "Export Encrypted Storage Vault (.gvplcfg.json)",
            confirmLabel = "Choose File & Encrypt",
            onDismiss = { showExportVaultDialog = false },
            onConfirm = {
                val clean = exportPassphrase.trim()
                when {
                    clean.length < 6 -> exportVaultError = "Enter a password of at least 6 characters."
                    clean != exportConfirmPassphrase.trim() -> exportVaultError = "Passwords do not match."
                    else -> {
                        exportVaultError = null
                        createVaultLauncher.launch("gvpl_storage_vault.gvplcfg.json")
                    }
                }
            }
        ) {
            Text(
                text = "Your active Database/File profiles, LAN allowlist, and Admin-Only tokens/passwords will be encrypted using PBKDF2-HMAC-SHA256 + AES-256-GCM. Works on both Android and Desktop Web.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
            ErpTextField(
                value = exportPassphrase,
                onValueChange = { exportPassphrase = it },
                label = "Encryption Password (min 6 chars)",
                keyboardType = KeyboardType.Password
            )
            ErpTextField(
                value = exportConfirmPassphrase,
                onValueChange = { exportConfirmPassphrase = it },
                label = "Confirm Encryption Password",
                keyboardType = KeyboardType.Password
            )
            if (exportVaultError != null) {
                Text(
                    text = exportVaultError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.dangerInk
                )
            }
        }
    }

    // Import Encrypted Vault Dialog (Decrypt -> Preview -> Confirm & Apply)
    val importUri = pendingImportUri
    if (importUri != null) {
        val decrypted = previewedBundle
        ErpFormDialog(
            title = if (decrypted == null) "Decrypt Storage Vault (.gvplcfg.json)" else "Confirm Storage Vault Import",
            confirmLabel = if (decrypted == null) "Decrypt & Preview" else "Confirm & Apply",
            onDismiss = {
                pendingImportUri = null
                previewedBundle = null
                importPassphrase = ""
                importVaultError = null
            },
            onConfirm = {
                if (decrypted == null) {
                    viewModel.previewEncryptedStorageConfigFromUri(
                        context = context,
                        uri = importUri,
                        passphrase = importPassphrase,
                        onDecrypted = { bundle ->
                            importVaultError = null
                            previewedBundle = bundle
                        },
                        onError = { err ->
                            importVaultError = err
                        }
                    )
                } else {
                    viewModel.applyImportedStorageConfigBundle(context, decrypted)
                    pendingImportUri = null
                    previewedBundle = null
                    importPassphrase = ""
                }
            }
        ) {
            if (decrypted == null) {
                Text(
                    text = "Enter the encryption password used when exporting this .gvplcfg.json vault file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                ErpTextField(
                    value = importPassphrase,
                    onValueChange = { importPassphrase = it },
                    label = "Vault Password",
                    keyboardType = KeyboardType.Password
                )
                if (importVaultError != null) {
                    Text(
                        text = importVaultError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.dangerInk
                    )
                }
            } else {
                Text(
                    text = "Decryption succeeded. Review the cloned settings before replacing your current configuration:",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.successInk
                )
                KeyValueLine("Exported By", decrypted.exportedBy.ifBlank { "GVPL Admin" })
                KeyValueLine("Exported At", decrypted.exportedAt.ifBlank { "-" }, isMono = true)
                KeyValueLine("Database Provider", decrypted.config.activeDatabaseProvider.label, isMono = true)
                KeyValueLine("File Provider", decrypted.config.activeFileProvider.label, isMono = true)
                KeyValueLine("Private DB Host", decrypted.config.privateDatabaseProfile.hostUrl.ifBlank { "(empty)" }, isMono = true)
                KeyValueLine("Private Files Host", decrypted.config.privateFilesProfile.hostUrl.ifBlank { "(empty)" }, isMono = true)
                KeyValueLine("Live Mirror Target", decrypted.config.liveMirrorTarget, isMono = true)
            }
        }
    }
}
