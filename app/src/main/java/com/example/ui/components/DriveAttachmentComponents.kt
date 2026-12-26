package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FileProviderType
import com.example.data.GoogleDriveService
import com.example.data.Phase3Engines
import com.example.data.UniversalStorageEngine
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

fun openUniversalAttachmentUrl(
    context: Context,
    rawUrl: String,
    allowLanHttp: Boolean
): Result<Unit> {
    val clean = rawUrl.trim()
    if (clean.startsWith("https://", ignoreCase = true)) {
        return GoogleDriveService.openDriveUrl(context, clean)
    }
    return runCatching {
        val uri = Uri.parse(clean)
        val host = uri.host.orEmpty()
        require(
            allowLanHttp &&
                uri.scheme.equals("http", ignoreCase = true) &&
                UniversalStorageEngine.isPrivateLanHost(host)
        ) {
            "Insecure HTTP URL blocked unless LAN HTTP is enabled for a private local server."
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

@Composable
fun DriveAttachmentPickerField(
    viewModel: ErpViewModel,
    value: String,
    onValueChange: (String) -> Unit,
    categoryPrefix: String,
    refNo: String = "",
    label: String = "PDF / Certificate / Drawing (Cloud / Server Vault)",
    allowInlinePhotoFallback: Boolean = true,
    testTagPrefix: String = "drive_attach"
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val companyInfo by viewModel.companyInfo.collectAsStateWithLifecycle()
    val driveState by viewModel.driveVaultState.collectAsStateWithLifecycle()
    val storageCfg by viewModel.universalStorageConfig.collectAsStateWithLifecycle()

    val activeFileProvider = storageCfg.activeFileProvider
    val usesRemoteFileServer = activeFileProvider != FileProviderType.GOOGLE_DRIVE
    val relayActive = GoogleDriveService.hasActiveRelay(companyInfo)
    val parsedAttachment = UniversalStorageEngine.parseUniversalAttachment(value)
    val hasInlineImage = value.startsWith("data:image/")

    val driveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.uploadUriToGoogleDrive(
                context = context,
                uri = uri,
                categoryPrefix = categoryPrefix,
                refNo = refNo
            ) { attachmentUrl, _ ->
                onValueChange(attachmentUrl)
            }
        }
    }

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDriveResolutionResult(context, result.data) {
            driveDocLauncher.launch(arrayOf("application/pdf", "image/*"))
        }
    }

    val inlinePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val compressed = Phase3Engines.compressImageUriToBase64DataUrl(context, uri, 520, 72)
            if (compressed != null) {
                onValueChange(compressed)
                viewModel.showMessage("Photo proof attached.")
            } else {
                viewModel.showMessage("Image is too large even after compression. Select a smaller photo or upload to Drive.")
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = t.headerSurface,
        border = BorderStroke(1.dp, t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textSecondary
            )

            if (usesRemoteFileServer) {
                val activeLabel = if (activeFileProvider == FileProviderType.OTHER_CLOUD) {
                    storageCfg.otherCloudFilesProfile.label.ifBlank { "Other Cloud Vault" }
                } else {
                    storageCfg.privateFilesProfile.label.ifBlank { "Private Server Vault" }
                }
                StatusBadge(
                    label = "Active Vault: $activeLabel",
                    tone = BadgeTone.INFO
                )
            } else if (relayActive) {
                StatusBadge(
                    label = buildString {
                        append("Company 5 TB Vault")
                        if (companyInfo.driveRelayOwnerEmail.isNotBlank()) {
                            append(" • ${companyInfo.driveRelayOwnerEmail}")
                        }
                    },
                    tone = BadgeTone.SUCCESS
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (usesRemoteFileServer || relayActive || GoogleDriveService.getValidAccessToken() != null) {
                            driveDocLauncher.launch(arrayOf("application/pdf", "image/*"))
                        } else {
                            viewModel.connectGoogleDrive(
                                context = context,
                                launchResolution = { req -> driveResolutionLauncher.launch(req) },
                                onConnected = { driveDocLauncher.launch(arrayOf("application/pdf", "image/*")) }
                            )
                        }
                    },
                    enabled = !driveState.uploading && !driveState.connecting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_drive_pdf_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                ) {
                    Icon(GvplIcons.DownloadCloud, contentDescription = "Upload PDF or Photo to storage vault", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            driveState.uploading -> "Uploading..."
                            driveState.connecting -> "Connecting..."
                            parsedAttachment != null -> "Replace Attached File"
                            usesRemoteFileServer -> "Upload PDF / Photo to Server"
                            relayActive -> "Upload PDF / Photo"
                            else -> "Upload PDF (Drive)"
                        }
                    )
                }

                if (allowInlinePhotoFallback) {
                    OutlinedButton(
                        onClick = {
                            inlinePhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_quick_photo_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(GvplIcons.ImagePhoto, contentDescription = "Attach quick photo", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Photo")
                    }
                }
            }

            if (parsedAttachment != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.successInk.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = parsedAttachment.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = t.successInk
                            )
                            Text(
                                text = buildString {
                                    append(parsedAttachment.providerLabel)
                                    if (parsedAttachment.sizeBytes > 0L) {
                                        append(" • ${GoogleDriveService.formatStorageBytes(parsedAttachment.sizeBytes)}")
                                    }
                                    if (parsedAttachment.treePath.isNotBlank()) {
                                        append(" • ${parsedAttachment.treePath}")
                                    }
                                },
                                style = MonoCodeStyle,
                                color = t.textSecondary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (parsedAttachment.viewUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        openUniversalAttachmentUrl(
                                            context = context,
                                            rawUrl = parsedAttachment.viewUrl,
                                            allowLanHttp = storageCfg.allowLanHttp
                                        ).onFailure {
                                            viewModel.showMessage(it.localizedMessage ?: "Cannot open file")
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("${testTagPrefix}_open_pdf_btn"),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Text("Open PDF", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            IconButton(
                                onClick = { onValueChange("") },
                                modifier = Modifier.testTag("${testTagPrefix}_clear_btn")
                            ) {
                                Icon(GvplIcons.TrashDelete, contentDescription = "Remove attachment", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            } else if (hasInlineImage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(label = "Photo Scan Attached", tone = BadgeTone.SUCCESS)
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(GvplIcons.TrashDelete, contentDescription = "Remove photo", tint = t.dangerInk, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun DriveAttachmentCardViewer(
    value: String,
    onOpenError: (String) -> Unit,
    allowLanHttp: Boolean = true
) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val parsed = UniversalStorageEngine.parseUniversalAttachment(value)
    if (parsed != null) {
        OutlinedButton(
            onClick = {
                if (parsed.viewUrl.isBlank()) {
                    onOpenError("File saved at ${parsed.treePath} (${parsed.providerLabel})")
                } else {
                    openUniversalAttachmentUrl(context, parsed.viewUrl, allowLanHttp).onFailure {
                        onOpenError(it.localizedMessage ?: "Cannot open attached file")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, t.successInk.copy(alpha = 0.6f))
        ) {
            Icon(GvplIcons.AuditHistory, contentDescription = "Open attached file", tint = t.successInk, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Open (${parsed.providerLabel}): ${parsed.name}${if (parsed.sizeBytes > 0) " (${GoogleDriveService.formatStorageBytes(parsed.sizeBytes)})" else ""}",
                color = t.successInk,
                style = MaterialTheme.typography.labelMedium
            )
        }
    } else if (value.startsWith("data:image/")) {
        StatusBadge(label = "Attachment Stored in Cloud", tone = BadgeTone.SUCCESS)
    }
}
