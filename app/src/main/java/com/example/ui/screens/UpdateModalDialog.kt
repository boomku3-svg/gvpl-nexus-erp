package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.ui.components.BadgeTone
import com.example.ui.components.KeyValueLine
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.data.AppSettingsEngine
import com.example.data.ChecksumVerifyResult
import com.example.updater.GitHubUpdater
import com.example.updater.ReleaseUpdateInfo
import com.example.updater.UpdateUiState

@Composable
fun InAppUpdateModalDialog(
    state: UpdateUiState,
    onStartDownload: (ReleaseUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: (ReleaseUpdateInfo) -> Unit = { onLater() },
    onClearCachedApk: () -> Unit = {},
    onQuitApp: () -> Unit,
    onRetryCheck: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    Dialog(
        onDismissRequest = {
            if (state !is UpdateUiState.Downloading) onLater()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = state !is UpdateUiState.Downloading,
            dismissOnClickOutside = state !is UpdateUiState.Downloading
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(10.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = GvplIcons.DownloadCloud,
                        contentDescription = "App update",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GVPL Nexus ERP Update",
                            style = MaterialTheme.typography.titleMedium,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                }
                HorizontalDivider(color = t.border)

                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (state) {
                        is UpdateUiState.Checking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                    color = t.accentPrimary
                                )
                                Text(
                                    text = "Checking GitHub Releases for the latest GVPL Nexus ERP build...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = t.textSecondary
                                )
                            }
                        }

                        is UpdateUiState.UpToDate -> {
                            StatusBadge(label = "UP TO DATE", tone = BadgeTone.SUCCESS)
                            Text(
                                text = "You already have the latest release (v${state.currentVersionName}, Build ${state.currentVersionCode}).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = t.textPrimary
                            )
                            Text(
                                text = "Last checked: ${state.checkedAt}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textMeta
                            )
                        }

                        is UpdateUiState.UpdateAvailable -> {
                            val rel = state.release
                            StatusBadge(label = "NEW VERSION AVAILABLE", tone = BadgeTone.INFO)
                            KeyValueLine("New Version", "v${rel.versionName} (Build ${rel.versionCode})", isMono = true)
                            KeyValueLine("Package Size", GitHubUpdater.formatBytes(rel.sizeBytes), isMono = true)
                            if (rel.publishedAt.isNotBlank()) {
                                KeyValueLine("Published", rel.publishedAt.take(19).replace("T", " "), isMono = true)
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = t.headerSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Release Notes",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = rel.releaseNotes.ifBlank { "Bug fixes, performance upgrades, and new ERP capabilities." },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                            }
                            Text(
                                text = "This update downloads inside the app and installs directly over your existing GVPL Nexus ERP without uninstalling or clearing your saved data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textMeta
                            )
                        }

                        is UpdateUiState.Downloading -> {
                            val rel = state.release
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusBadge(label = "DOWNLOADING UPDATE", tone = BadgeTone.INFO)
                                if (state.routeLabel.isNotBlank()) {
                                    StatusBadge(label = state.routeLabel, tone = BadgeTone.NEUTRAL)
                                }
                            }
                            Text(
                                text = "Downloading v${rel.versionName} (Build ${rel.versionCode})...",
                                style = MaterialTheme.typography.titleSmall,
                                color = t.textPrimary
                            )
                            LinearProgressIndicator(
                                progress = { (state.progressPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = t.accentPrimary,
                                trackColor = t.headerSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${state.progressPct}%",
                                    style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                    color = t.accentPrimary
                                )
                                Text(
                                    text = "${GitHubUpdater.formatBytes(state.downloadedBytes)} / ${GitHubUpdater.formatBytes(state.totalBytes)}",
                                    style = MonoCodeStyle,
                                    color = t.textSecondary
                                )
                            }
                            Text(
                                text = "Supports IPv4 auto-resume and SHA-256 verified mirror failover if connection drops.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textMeta
                            )
                        }

                        is UpdateUiState.ReadyToInstall -> {
                            val rel = state.release
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusBadge(label = "DOWNLOAD COMPLETE", tone = BadgeTone.SUCCESS)
                                when (state.checksumStatus) {
                                    ChecksumVerifyResult.MATCH -> {
                                        val algo = state.checksumAlgorithm.label.takeIf { it != "NONE" } ?: "CHECKSUM"
                                        StatusBadge(label = "$algo OK", tone = BadgeTone.SUCCESS)
                                    }
                                    ChecksumVerifyResult.MISMATCH ->
                                        StatusBadge(label = "CHECKSUM MISMATCH", tone = BadgeTone.DANGER)
                                    ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH ->
                                        StatusBadge(label = "NO MANIFEST HASH", tone = BadgeTone.NEUTRAL)
                                }
                            }
                            Text(
                                text = "GVPL Nexus ERP v${rel.versionName} is downloaded and ready to install.",
                                style = MaterialTheme.typography.titleSmall,
                                color = t.textPrimary
                            )
                            if (state.needsPermissionPrompt) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = t.warningBg,
                                    border = BorderStroke(1.dp, t.warningBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Enable 'Allow from this source' in Android Settings so GVPL Nexus ERP can install updates directly, then tap Install Update Now again.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.warningInk,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = "Tap Install Update Now to upgrade cleanly in place without uninstalling.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                        }

                        is UpdateUiState.Error -> {
                            StatusBadge(label = "UPDATE NOTICE", tone = BadgeTone.DANGER)
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = t.dangerInk
                            )
                            if (state.release != null) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(state.release.releasePageUrl)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            if (intent.resolveActivity(context.packageManager) != null) {
                                                context.startActivity(intent)
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("update_open_browser_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.accentPrimary)
                                ) {
                                    Text("Open GitHub Release in Browser", color = t.accentPrimary)
                                }
                                val hasHash = AppSettingsEngine.hasVerifiableManifestHash(state.release.sha256, state.release.sha1)
                                val mirrorPrefix = AppSettingsEngine.MIRROR_PROXY_PREFIXES.firstOrNull()?.second
                                if (hasHash && mirrorPrefix != null && state.release.apkUrl.startsWith("https://github.com/", ignoreCase = true)) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("$mirrorPrefix${state.release.apkUrl}")).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                if (intent.resolveActivity(context.packageManager) != null) {
                                                    context.startActivity(intent)
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("update_open_mirror_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, t.border)
                                    ) {
                                        Text("Open Verified Mirror in Browser", color = t.textPrimary)
                                    }
                                }
                            }
                        }

                        UpdateUiState.Idle -> Unit
                    }
                }

                HorizontalDivider(color = t.border)

                // Footer action buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (state) {
                        is UpdateUiState.UpdateAvailable -> {
                            Button(
                                onClick = { onStartDownload(state.release) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("update_now_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Icon(GvplIcons.DownloadCloud, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Update Now (In-App)")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onSkipVersion(state.release) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("update_skip_version_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Text("Skip Version", color = t.textSecondary, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onLater,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("update_later_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Text("Later", color = t.textPrimary)
                                }
                                OutlinedButton(
                                    onClick = onQuitApp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("update_quit_btn"),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.dangerBorder)
                                ) {
                                    Text("Quit", color = t.dangerInk)
                                }
                            }
                        }

                        is UpdateUiState.Downloading -> {
                            OutlinedButton(
                                onClick = onCancelDownload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("update_cancel_download_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.dangerBorder)
                            ) {
                                Text("Cancel Download", color = t.dangerInk)
                            }
                        }

                        is UpdateUiState.ReadyToInstall -> {
                            Button(
                                onClick = onInstallNow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("update_install_now_btn"),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                            ) {
                                Text("Install Update Now", color = Color.White)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    onClick = onClearCachedApk,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("update_clear_cache_btn")
                                ) {
                                    Text("Clear APK", color = t.dangerInk, maxLines = 1)
                                }
                                TextButton(
                                    onClick = onLater,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Later", color = t.textSecondary)
                                }
                                TextButton(
                                    onClick = onQuitApp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Quit", color = t.dangerInk)
                                }
                            }
                        }

                        is UpdateUiState.Error -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onLater,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Text("Close", color = t.textPrimary)
                                }
                                Button(
                                    onClick = onRetryCheck,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                                ) {
                                    Text("Retry")
                                }
                            }
                        }

                        else -> {
                            Button(
                                onClick = onLater,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}
