package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AiHumorLevel
import com.example.data.AiPersonaVibe
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpRemarkDomain
import com.example.data.OfflineErpBrain
import com.example.data.ScreenCopilotLanguage
import com.example.services.PrintAndExportService
import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.ui.components.AiActionPreviewCard
import com.example.ui.components.AiCommandPickerSheet
import com.example.ui.components.AiProviderQuickBadge
import com.example.ui.components.BadgeTone
import com.example.ui.components.CollapsibleThinkingBlock
import com.example.ui.components.DostMascotMood
import com.example.ui.components.GvplCard
import com.example.ui.components.GvplDostEmblem
import com.example.ui.components.NexusClarifyCard
import com.example.ui.components.NexusDeviceHubDialog
import com.example.ui.components.NexusPlanApprovalCard
import com.example.ui.components.MarkdownChatText
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenBg
import com.example.ui.theme.GvplBlueBorder
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedCrimsonBg
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TableHeaderSurface
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberBg
import com.example.viewmodel.ErpViewModel
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.Locale
import java.util.concurrent.Executors

@Composable
fun QrScannerDialog(
    onCodeResolved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var manualCode by remember { mutableStateOf("") }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (!granted) {
            cameraError = "Camera permission denied. Use manual PRC / Batch / Challan lookup below."
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(10.dp),
            color = CrispCardSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TableHeaderSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(GvplIcons.QrScan, contentDescription = null, tint = GvplRoyalBlue, modifier = Modifier.size(20.dp))
                        Text("QR & Barcode Lookup", style = MaterialTheme.typography.titleLarge, color = DeepCharcoalInk)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("qr_close_btn")) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close scanner", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider(color = StructuralBorder)
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (hasPermission && cameraError == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.5.dp, GvplRoyalBlue, RoundedCornerShape(8.dp))
                                .background(DeepCharcoalInk),
                            contentAlignment = Alignment.Center
                        ) {
                            CameraQrPreview(
                                onQrScanned = { code -> onCodeResolved(code) },
                                onCameraError = { err -> cameraError = err }
                            )
                            Box(
                                modifier = Modifier
                                    .size(150.dp)
                                    .border(2.dp, Color.White, RoundedCornerShape(8.dp))
                            )
                        }
                        Text(
                            text = "Point camera at a GVPL PRC travel sheet QR, Heat No. tag, or Outsource Challan barcode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlateInk
                        )
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp),
                            color = TableHeaderSurface,
                            border = BorderStroke(1.dp, StructuralBorder)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Camera Preview Unavailable", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                                Text(
                                    text = cameraError ?: "Grant camera permission to scan QR labels, or type a PRC / Batch code manually below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlateInk
                                )
                                if (!hasPermission) {
                                    OutlinedButton(
                                        onClick = { launcher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text("Request Camera Access")
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = StructuralBorder)
                    Text("Manual PRC / Batch / Challan Lookup", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_manual_input"),
                        placeholder = { Text("e.g. PRC/26-27/001 or B-26-101") },
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GvplRoyalBlue,
                            unfocusedBorderColor = StructuralBorder
                        )
                    )
                    Button(
                        onClick = {
                            if (manualCode.isNotBlank()) onCodeResolved(manualCode.trim())
                        },
                        enabled = manualCode.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("qr_manual_lookup_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                    ) {
                        Text("Lookup PRC / Record")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraQrPreview(
    onQrScanned: (String) -> Unit,
    onCameraError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var scannedOnce by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            scanner.close()
            executor.shutdown()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { imageProxy ->
                        val mediaImage = imageProxy.image
                        if (mediaImage != null && !scannedOnce) {
                            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                            scanner.process(image)
                                .addOnSuccessListener { barcodes ->
                                    val code = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                    if (!code.isNullOrBlank() && !scannedOnce) {
                                        scannedOnce = true
                                        onQrScanned(code)
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        } else {
                            imageProxy.close()
                        }
                    }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (e: Exception) {
                    onCameraError("Camera not available on this device (${e.localizedMessage ?: "no rear camera"}). Use manual entry below.")
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

@Composable
fun AiAssistantScreen(
    viewModel: ErpViewModel,
    onOpenSettings: () -> Unit,
    onOpenQrLookup: () -> Unit = {}
) {
    AiAssistantContent(
        viewModel = viewModel,
        isDialogMode = false,
        onOpenSettings = onOpenSettings,
        onOpenQrLookup = onOpenQrLookup,
        onDismiss = {}
    )
}

@Composable
fun AiAssistantDialog(
    viewModel: ErpViewModel,
    onOpenSettings: () -> Unit,
    onOpenQrLookup: () -> Unit = {},
    onDismiss: () -> Unit
) {
    AiAssistantContent(
        viewModel = viewModel,
        isDialogMode = true,
        onOpenSettings = onOpenSettings,
        onOpenQrLookup = onOpenQrLookup,
        onDismiss = onDismiss
    )
}

@Composable
private fun AiAssistantContent(
    viewModel: ErpViewModel,
    isDialogMode: Boolean,
    onOpenSettings: () -> Unit,
    onOpenQrLookup: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val resolvedCreds by viewModel.effectiveAiCredentials.collectAsStateWithLifecycle()
    val diagnosticIssues by viewModel.diagnosticIssues.collectAsStateWithLifecycle()
    val messages by viewModel.aiMessages.collectAsStateWithLifecycle()
    val isGenerating by viewModel.aiGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.aiStreamingText.collectAsStateWithLifecycle()
    val streamingReasoning by viewModel.aiStreamingReasoning.collectAsStateWithLifecycle()
    val aiProviderSettings by viewModel.aiProviderSettings.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val pendingVoiceReadout by viewModel.pendingVoiceReadout.collectAsStateWithLifecycle()
    val canWrite = com.example.data.AiActionExecutor.canUserWrite(session)

    var promptInput by remember { mutableStateOf("") }
    var showCommandPicker by remember { mutableStateOf(false) }
    var showTrainAiDialog by remember { mutableStateOf(false) }
    var showNexusHub by remember { mutableStateOf(false) }
    var teachDraft by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val nexusVault by viewModel.nexusVault.collectAsStateWithLifecycle()
    val nexusLanScanning by viewModel.nexusLanScanning.collectAsStateWithLifecycle()
    val nexusLanResult by viewModel.nexusLanResult.collectAsStateWithLifecycle()
    val nexusTvDiscovering by viewModel.nexusTvDiscovering.collectAsStateWithLifecycle()
    val nexusTvReport by viewModel.nexusTvReport.collectAsStateWithLifecycle()
    val nexusRepos by viewModel.nexusRepos.collectAsStateWithLifecycle()
    val nexusOnlineResults by viewModel.nexusOnlineResults.collectAsStateWithLifecycle()
    val nexusSearchingOnline by viewModel.nexusSearchingOnline.collectAsStateWithLifecycle()

    var ttsReady by remember { mutableStateOf(false) }
    var ttsState by remember { mutableIntStateOf(0) } // 0=IDLE, 1=SPEAKING, 2=PAUSED
    var speakingMsgId by remember { mutableStateOf<String?>(null) }
    var ttsChunks by remember { mutableStateOf<List<String>>(emptyList()) }
    var ttsChunkIndex by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun resolveSpeechLocale(text: String): Locale = when (aiSettings.aiLanguage) {
        ScreenCopilotLanguage.GUJARATI -> Locale("gu", "IN")
        ScreenCopilotLanguage.MARATHI -> Locale("mr", "IN")
        ScreenCopilotLanguage.TAMIL -> Locale("ta", "IN")
        ScreenCopilotLanguage.HINDI, ScreenCopilotLanguage.HINGLISH -> Locale("hi", "IN")
        ScreenCopilotLanguage.ENGLISH -> Locale("en", "IN")
        ScreenCopilotLanguage.AUTO -> when {
            text.any { it in '\u0A80'..'\u0AFF' } -> Locale("gu", "IN")
            text.any { it in '\u0B80'..'\u0BFF' } -> Locale("ta", "IN")
            text.any { it in '\u0900'..'\u097F' } -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
    }

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = engine?.setLanguage(Locale("en", "IN"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine?.language = Locale.US
                }
                ttsReady = true
            }
        }
        engine
    }

    fun speakChunk(msgId: String, chunks: List<String>, index: Int) {
        if (!ttsReady || index !in chunks.indices) {
            ttsState = 0
            speakingMsgId = null
            ttsChunkIndex = 0
            return
        }
        val chunk = chunks[index]
        val langResult = tts.setLanguage(resolveSpeechLocale(chunk))
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.US
        }
        tts.setSpeechRate(aiSettings.ttsSpeed)
        tts.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "${msgId}|${index}")
    }

    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    val parts = utteranceId?.split("|")
                    if (ttsState == 1 && parts?.getOrNull(0) == speakingMsgId && parts?.getOrNull(1)?.toIntOrNull() == ttsChunkIndex) {
                        val nextIdx = ttsChunkIndex + 1
                        if (nextIdx < ttsChunks.size && speakingMsgId != null) {
                            ttsChunkIndex = nextIdx
                            speakChunk(speakingMsgId!!, ttsChunks, nextIdx)
                        } else {
                            ttsState = 0
                            speakingMsgId = null
                            ttsChunkIndex = 0
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    ttsState = 0
                    speakingMsgId = null
                }
            }
        })
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    fun stopSpeaking() {
        runCatching { tts.stop() }
        ttsState = 0
        speakingMsgId = null
        ttsChunks = emptyList()
        ttsChunkIndex = 0
    }

    fun speakText(msgId: String, rawText: String) {
        if (!ttsReady) {
            viewModel.showMessage("Text-to-Speech initializing...")
            return
        }
        if (speakingMsgId == msgId && ttsState == 1) {
            runCatching { tts.stop() }
            ttsState = 2
            return
        }
        if (speakingMsgId == msgId && ttsState == 2 && ttsChunks.isNotEmpty()) {
            ttsState = 1
            speakChunk(msgId, ttsChunks, ttsChunkIndex.coerceIn(0, ttsChunks.lastIndex))
            return
        }
        val clean = rawText.replace(Regex("[#*|`_>\\-]"), " ").replace(Regex("\\s+"), " ").trim().take(2600)
        if (clean.isBlank()) return
        val chunks = clean.split(Regex("(?<=[.!?।])\\s+")).filter { it.isNotBlank() }.take(12)
            .ifEmpty { listOf(clean.take(300)) }
        tts.stop()
        speakingMsgId = msgId
        ttsChunks = chunks
        ttsChunkIndex = 0
        ttsState = 1
        speakChunk(msgId, chunks, 0)
    }

    LaunchedEffect(pendingVoiceReadout, ttsReady) {
        val pending = pendingVoiceReadout
        if (pending != null && ttsReady) {
            val consumed = viewModel.consumePendingVoiceReadout()
            if (consumed != null) speakText(consumed.first, consumed.second)
        }
    }

    LaunchedEffect(aiSettings.autoSpeak, messages.lastOrNull()?.id) {
        val latest = messages.lastOrNull()
        if (aiSettings.autoSpeak && latest != null && !latest.isUser && ttsReady && speakingMsgId != latest.id) {
            speakText(latest.id, latest.content)
        }
    }

    val renderAssistantSurface: @Composable () -> Unit = {
        Surface(
            modifier = if (isDialogMode) {
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .widthIn(max = 680.dp)
                    .heightIn(min = 440.dp, max = 760.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            },
            shape = RoundedCornerShape(12.dp),
            color = CrispCardSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TableHeaderSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        GvplDostEmblem(
                            size = 32.dp,
                            mood = if (isGenerating) DostMascotMood.THINKING else DostMascotMood.WITTY
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("GVPL Dost 3.0 Command Center", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${if (aiProviderSettings.isOpenAiCompatActive()) AiProviderEngine.resolveModelId(aiProviderSettings.activeCompatConfig()) else resolvedCreds.model} | ${aiSettings.personaVibe.shortLabel} | ${aiSettings.humorLevel.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlateInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    AiProviderQuickBadge(
                        settings = aiProviderSettings,
                        onSwitchProvider = viewModel::switchAiProvider,
                        onOpenSettings = {
                            stopSpeaking()
                            if (isDialogMode) onDismiss()
                            onOpenSettings()
                        },
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { showNexusHub = true },
                            modifier = Modifier.testTag("ai_dialog_nexus_btn")
                        ) {
                            Icon(GvplIcons.DesktopPc, contentDescription = "Nexus CLI and Devices Hub", tint = GvplRoyalBlue, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = { viewModel.openAutoFixDialog() },
                            modifier = Modifier.testTag("ai_dialog_autofix_btn")
                        ) {
                            Icon(
                                GvplIcons.WrenchMaintenance,
                                contentDescription = "Auto-Fix Scanner (${diagnosticIssues.size} issues)",
                                tint = if (diagnosticIssues.isNotEmpty()) MutedCrimson else GvplRoyalBlue,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { showTrainAiDialog = true },
                            modifier = Modifier.testTag("ai_dialog_train_btn")
                        ) {
                            Icon(GvplIcons.TrainCap, contentDescription = "Train My AI", tint = GvplRoyalBlue, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { showCommandPicker = true }) {
                            Icon(GvplIcons.MoreGrid, contentDescription = "Browse 108 AI Powers", tint = GvplRoyalBlue, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                if (isDialogMode) onDismiss()
                                viewModel.openExplainDialog()
                            },
                            modifier = Modifier.testTag("ai_dialog_guideline_btn")
                        ) {
                            Icon(GvplIcons.HelpBook, contentDescription = "Guideline", tint = GvplRoyalBlue, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                stopSpeaking()
                                if (isDialogMode) onDismiss()
                                onOpenSettings()
                            }
                        ) {
                            Icon(GvplIcons.Configuration, contentDescription = "Open AI Settings", tint = DeepCharcoalInk, modifier = Modifier.size(19.dp))
                        }
                        if (isDialogMode) {
                            IconButton(
                                onClick = {
                                    stopSpeaking()
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("ai_dialog_close_btn")
                            ) {
                                Icon(GvplIcons.CloseX, contentDescription = "Close assistant", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                HorizontalDivider(color = StructuralBorder)

                // Live Vibe, Humor & Output Language Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlatePaperBg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiPersonaVibe.entries.forEach { vibe ->
                        val selected = aiSettings.personaVibe == vibe
                        Surface(
                            onClick = { viewModel.saveDostPreferences(personaVibe = vibe) },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) GvplRoyalBlue else CrispCardSurface,
                            border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("assistant_vibe_${vibe.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
                                Text(
                                    text = vibe.shortLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) Color.White else DeepCharcoalInk
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            val levels = AiHumorLevel.entries
                            val next = levels[(levels.indexOf(aiSettings.humorLevel) + 1) % levels.size]
                            viewModel.saveDostPreferences(humorLevel = next)
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = CrispCardSurface,
                        border = BorderStroke(1.dp, StructuralBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("assistant_humor_cycle_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
                            Text(
                                text = "Humor: ${aiSettings.humorLevel.label}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = GvplRoyalBlue
                            )
                        }
                    }

                    ScreenCopilotLanguage.entries.forEach { lang ->
                        val selected = aiSettings.aiLanguage == lang
                        Surface(
                            onClick = { viewModel.saveDostPreferences(aiLanguage = lang) },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) GvplBlueContainer else CrispCardSurface,
                            border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("assistant_lang_${lang.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = lang.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) GvplRoyalBlue else DeepCharcoalInk
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = StructuralBorder)

                // Voice Playback Bar when active
                if (ttsState != 0) {
                    Surface(
                        color = GvplBlueContainer,
                        border = BorderStroke(1.dp, GvplBlueBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val id = speakingMsgId
                                        if (id != null) {
                                            if (ttsState == 1) {
                                                runCatching { tts.stop() }
                                                ttsState = 2
                                            } else {
                                                ttsState = 1
                                                speakChunk(id, ttsChunks, ttsChunkIndex.coerceIn(0, ttsChunks.lastIndex))
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (ttsState == 1) GvplIcons.PauseBars else GvplIcons.PlayArrow,
                                        contentDescription = if (ttsState == 1) "Pause voice" else "Resume voice",
                                        tint = GvplRoyalBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { stopSpeaking() }) {
                                    Icon(GvplIcons.StopSquare, contentDescription = "Stop voice", tint = MutedCrimson, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = if (ttsState == 1) "Speaking ${ttsChunkIndex + 1}/${ttsChunks.size.coerceAtLeast(1)}" else "Paused",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = GvplRoyalBlue
                                )
                            }
                            Surface(
                                onClick = {
                                    val opts = OfflineErpBrain.TTS_SPEED_OPTIONS
                                    val cur = opts.indexOfFirst { kotlin.math.abs(it - aiSettings.ttsSpeed) < 0.05f }.coerceAtLeast(0)
                                    viewModel.updateTtsSpeed(opts[(cur + 1) % opts.size])
                                },
                                shape = RoundedCornerShape(6.dp),
                                color = CrispCardSurface,
                                border = BorderStroke(1.dp, GvplBlueBorder),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text("${aiSettings.ttsSpeed}x", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = GvplRoyalBlue)
                                }
                            }
                        }
                    }
                }

                // 1-Click Remark + Voice + Auto-Fix + Quick Brief Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                onDismiss()
                                viewModel.openAutoFixDialog()
                            }
                            .testTag("ai_quick_autofix_chip"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (diagnosticIssues.isNotEmpty()) MutedCrimsonBg else ForestGreenBg,
                        border = BorderStroke(1.dp, if (diagnosticIssues.isNotEmpty()) MutedCrimson else ForestGreen)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                GvplIcons.WrenchMaintenance,
                                contentDescription = null,
                                tint = if (diagnosticIssues.isNotEmpty()) MutedCrimson else ForestGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Auto-Fix (${diagnosticIssues.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (diagnosticIssues.isNotEmpty()) MutedCrimson else ForestGreen
                            )
                        }
                    }

                    ErpRemarkDomain.entries.forEach { domain ->
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isGenerating) {
                                    viewModel.sendAiAssistantPrompt(
                                        prompt = "Generate a ready-to-save ${domain.label} ERP Remark from live plant metrics and make it clear for voice readout.",
                                        triggerVoiceOverride = true
                                    )
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = GvplBlueContainer,
                            border = BorderStroke(1.dp, GvplBlueBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(GvplIcons.SpeakerAudio, contentDescription = null, tint = GvplRoyalBlue, modifier = Modifier.size(14.dp))
                                Text("Remark: ${domain.label}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = GvplRoyalBlue)
                            }
                        }
                    }

                    listOf(
                        "Aaj subah factory mein sabse zaroori 3 kaam kaunse hain?",
                        "MRP Shortages aur Purchase Plan action card banao",
                        "QC / NDT Rejection & Hydrostatic Test Summary",
                        "Pending Outsource Jobwork Challans check karo"
                    ).forEach { quickPrompt ->
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isGenerating) {
                                    viewModel.sendAiAssistantPrompt(quickPrompt)
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = CrispCardSurface,
                            border = BorderStroke(1.dp, StructuralBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = quickPrompt,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = GvplRoyalBlue
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = StructuralBorder)

                // Transcript
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(SlatePaperBg),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (messages.isEmpty() && !isGenerating) {
                        item {
                            GvplCard(contentPadding = PaddingValues(14.dp)) {
                                Text("GVPL Dost 3.0 Ready (Cloud + Offline Brain)", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Ask in English, Hindi, Hinglish, Gujarati, Marathi, or Tamil, generate voiced ERP Remarks, or teach custom SOP rules via Train AI. Automatic fallback ensures zero downtime.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlateInk
                                )
                            }
                        }
                    } else {
                        items(
                            count = messages.size,
                            key = { idx -> "${idx}_${messages[idx].id}" }
                        ) { idx ->
                            val msg = messages[idx]
                            val isMsgSpeaking = speakingMsgId == msg.id && ttsState == 1
                            val isMsgPaused = speakingMsgId == msg.id && ttsState == 2
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = if (msg.isUser) GvplBlueContainer else CrispCardSurface,
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        msg.isUser -> GvplBlueBorder
                                        msg.isFallbackOffline -> WarmAmber.copy(alpha = 0.55f)
                                        else -> StructuralBorder
                                    }
                                )
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (msg.isUser) "You" else "GVPL Dost (${msg.modelUsed.ifBlank { resolvedCreds.model }})",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = when {
                                                msg.isUser -> GvplRoyalBlue
                                                msg.isFallbackOffline -> WarmAmber
                                                else -> ForestGreen
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(msg.timestamp, style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                    }

                                    if (!msg.isUser && msg.isFallbackOffline) {
                                        Spacer(Modifier.height(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = WarmAmberBg,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = msg.fallbackReason.ifBlank { "Offline Brain response from live ERP data" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = WarmAmber,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TextButton(
                                                    onClick = { viewModel.retryLastAssistantTurn() },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Retry Cloud", color = GvplRoyalBlue, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                                }
                                            }
                                        }
                                    }

                                    if (!msg.isUser && msg.fallbackReason.isNotBlank() && !msg.isFallbackOffline) {
                                        Spacer(Modifier.height(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = WarmAmberBg,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = msg.fallbackReason,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = WarmAmber,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    if (!msg.isUser && aiProviderSettings.activeCompatConfig().showThinkingProcess && msg.reasoningContent.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        CollapsibleThinkingBlock(
                                            reasoning = msg.reasoningContent,
                                            isStreaming = false,
                                            hasContent = msg.content.isNotBlank()
                                        )
                                    }

                                    Spacer(Modifier.height(6.dp))
                                    if (msg.isUser) {
                                        Text(msg.content, style = MaterialTheme.typography.bodySmall, color = DeepCharcoalInk)
                                    } else {
                                        MarkdownChatText(text = msg.content)
                                    }

                                    if (!msg.isUser) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { speakText(msg.id, msg.content) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = when {
                                                        isMsgSpeaking -> GvplIcons.PauseBars
                                                        isMsgPaused -> GvplIcons.PlayArrow
                                                        else -> GvplIcons.SpeakerAudio
                                                    },
                                                    contentDescription = "Voice readout",
                                                    tint = GvplRoyalBlue,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    when {
                                                        isMsgSpeaking -> "Pause"
                                                        isMsgPaused -> "Resume"
                                                        else -> "Speak"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = GvplRoyalBlue
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.recordAiMessageFeedback(
                                                        messageId = msg.id,
                                                        isScreenCopilot = false,
                                                        helpful = true,
                                                        titleHint = "Assistant Reply",
                                                        contentPreview = msg.content
                                                    )
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(GvplIcons.ThumbUp, contentDescription = "Helpful", tint = if (msg.feedback == "UP") ForestGreen else MutedSlateInk, modifier = Modifier.size(14.dp))
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.recordAiMessageFeedback(
                                                        messageId = msg.id,
                                                        isScreenCopilot = false,
                                                        helpful = false,
                                                        titleHint = "Assistant Correction",
                                                        contentPreview = msg.content
                                                    )
                                                    teachDraft = Triple("SOP Correction", "", "ALL")
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(GvplIcons.ThumbDown, contentDescription = "Needs Improvement", tint = if (msg.feedback == "DOWN") WarmAmber else MutedSlateInk, modifier = Modifier.size(14.dp))
                                            }
                                            OutlinedButton(
                                                onClick = { teachDraft = Triple("SOP / Rule", "", "ALL") },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(GvplIcons.TrainCap, contentDescription = "Teach AI", tint = GvplRoyalBlue, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Teach AI", style = MaterialTheme.typography.labelSmall, color = GvplRoyalBlue)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val html = "<html><body style='font-family:sans-serif;padding:18px;'><h2>${company.companyName} - Operational AI Brief</h2><pre style='white-space:pre-wrap;font-family:sans-serif;'>${msg.content}</pre></body></html>"
                                                    PrintAndExportService.printHtmlDocument(context, "GVPL_Operational_Brief", html)
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(GvplIcons.PrintDoc, contentDescription = "Print AI brief", tint = DeepCharcoalInk, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Print", style = MaterialTheme.typography.labelSmall, color = DeepCharcoalInk)
                                            }
                                        }
                                    }

                                    if (!msg.isUser && msg.actions.isNotEmpty()) {
                                        Spacer(Modifier.height(10.dp))
                                        HorizontalDivider(color = StructuralBorder)
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = "Proposed Action Preview Cards",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = GvplRoyalBlue
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            msg.actions.forEach { action ->
                                                val (actionAllowed, actionDenyReason) = com.example.data.AiActionExecutor.canExecuteAction(action.type, session)
                                                AiActionPreviewCard(
                                                    action = action,
                                                    canWrite = canWrite && actionAllowed,
                                                    denyReason = actionDenyReason.ifBlank { null },
                                                    onExecute = { edited ->
                                                        viewModel.executeConfirmedAiAction(
                                                            action = action,
                                                            editedPayload = edited,
                                                            onOpenQrLookup = onOpenQrLookup,
                                                            onDismissAssistant = onDismiss
                                                        )
                                                    },
                                                    onJumpToRecord = { dest, sub ->
                                                        viewModel.navigateTo(dest, sub)
                                                        onDismiss()
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    if (!msg.isUser && msg.clarify != null) {
                                        Spacer(Modifier.height(10.dp))
                                        NexusClarifyCard(
                                            clarify = msg.clarify,
                                            onOpenUrl = viewModel::openNexusExternalUrl,
                                            onVerifyGithubToken = viewModel::verifyAndSaveNexusGithubToken,
                                            onSubmit = { vals -> viewModel.submitNexusClarify(msg.id, vals) }
                                        )
                                    }

                                    if (!msg.isUser && msg.nexusPlan != null) {
                                        Spacer(Modifier.height(10.dp))
                                        NexusPlanApprovalCard(
                                            plan = msg.nexusPlan,
                                            lanScanResult = nexusLanResult,
                                            tvDiagnosticReport = nexusTvReport,
                                            onToggleStep = { stepId -> viewModel.toggleNexusPlanStep(msg.id, stepId) },
                                            onEditStepCommand = { stepId, cmd -> viewModel.editNexusPlanStepCommand(msg.id, stepId, cmd) },
                                            onApproveAndRun = { viewModel.approveAndRunNexusPlan(msg.id) },
                                            onApplySelfHeal = { viewModel.applyNexusSelfHeal(msg.id) },
                                            onCopyCommand = viewModel::copyNexusCommand,
                                            onOpenUrl = viewModel::openNexusExternalUrl,
                                            onOpenTvOnIp = { ip, appUrl ->
                                                viewModel.discoverTvsAndOpenYoutube(targetIp = ip, applicationUrl = appUrl)
                                            }
                                        )
                                    }

                                    if (!msg.isUser && msg.followUps.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            msg.followUps.forEach { q ->
                                                OutlinedButton(
                                                    onClick = { if (!isGenerating) viewModel.sendAiAssistantPrompt(q) },
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text(q, style = MaterialTheme.typography.labelSmall, color = GvplRoyalBlue)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isGenerating) {
                        val activeStream = streamingText
                        val activeReasoning = streamingReasoning
                        val showStreamCard = !activeStream.isNullOrEmpty() ||
                            (aiProviderSettings.activeCompatConfig().showThinkingProcess && !activeReasoning.isNullOrBlank())
                        if (showStreamCard) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = CrispCardSurface,
                                    border = BorderStroke(1.dp, GvplBlueBorder)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "GVPL Dost (${if (aiProviderSettings.isOpenAiCompatActive()) AiProviderEngine.getShortModelLabel(aiProviderSettings.activeCompatConfig()) else resolvedCreds.model})",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = ForestGreen
                                        )
                                        if (aiProviderSettings.activeCompatConfig().showThinkingProcess && !activeReasoning.isNullOrBlank()) {
                                            CollapsibleThinkingBlock(
                                                reasoning = activeReasoning,
                                                isStreaming = true,
                                                hasContent = !activeStream.isNullOrBlank()
                                            )
                                        }
                                        if (!activeStream.isNullOrEmpty()) {
                                            MarkdownChatText(text = activeStream)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                GvplDostEmblem(size = 22.dp, mood = DostMascotMood.THINKING)
                                Text(
                                    if (activeStream.isNullOrEmpty()) "GVPL Dost live Firestore padh raha hai..." else "Streaming response...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlateInk
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = StructuralBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_prompt_input"),
                        placeholder = { Text("Ask GVPL Dost about PRCs, remarks, shortages, QC...") },
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GvplRoyalBlue,
                            unfocusedBorderColor = StructuralBorder
                        )
                    )
                    if (isGenerating && aiProviderSettings.isOpenAiCompatActive()) {
                        Button(
                            onClick = { viewModel.stopActiveAiGeneration() },
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("ai_stop_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MutedCrimson)
                        ) {
                            Text("Stop")
                        }
                    } else {
                        Button(
                            onClick = {
                                if (promptInput.isNotBlank()) {
                                    viewModel.sendAiAssistantPrompt(promptInput)
                                    promptInput = ""
                                }
                            },
                            enabled = !isGenerating && promptInput.isNotBlank(),
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("ai_send_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                        ) {
                            Text("Send")
                        }
                    }
                }
            }
        }
    }

    if (isDialogMode) {
        Dialog(
            onDismissRequest = {
                stopSpeaking()
                onDismiss()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            renderAssistantSurface()
        }
    } else {
        renderAssistantSurface()
    }

    if (showCommandPicker) {
        AiCommandPickerSheet(
            favoriteIds = aiSettings.favoriteCommandIds,
            onToggleFavorite = { cmdId -> viewModel.toggleFavoriteCommand(cmdId) },
            onSelectCommand = { cmd ->
                if (!isGenerating) {
                    viewModel.sendAiAssistantPrompt(cmd.prompt)
                } else {
                    promptInput = cmd.prompt
                }
            },
            onDismiss = { showCommandPicker = false }
        )
    }

    if (showTrainAiDialog) {
        TrainMyAiDialog(
            viewModel = viewModel,
            onDismiss = { showTrainAiDialog = false }
        )
    }

    val activeTeach = teachDraft
    if (activeTeach != null) {
        TeachAiDialog(
            viewModel = viewModel,
            initialTitle = activeTeach.first,
            initialInstruction = activeTeach.second,
            initialModuleScope = activeTeach.third,
            onDismiss = { teachDraft = null }
        )
    }

    if (showNexusHub) {
        NexusDeviceHubDialog(
            vault = nexusVault,
            lanScanning = nexusLanScanning,
            lanResult = nexusLanResult,
            tvDiscovering = nexusTvDiscovering,
            tvReport = nexusTvReport,
            repos = nexusRepos,
            onlineResults = nexusOnlineResults,
            searchingOnline = nexusSearchingOnline,
            onDismiss = { showNexusHub = false },
            onVerifyAndSaveGithubToken = viewModel::verifyAndSaveNexusGithubToken,
            onClearGithubToken = viewModel::clearNexusGithubToken,
            onRefreshRepos = viewModel::refreshNexusGithubRepos,
            onInspectRepoInChat = { repo ->
                viewModel.sendAiAssistantPrompt("Inspect and prepare GitHub repository $repo")
            },
            onRunOnlineSearch = viewModel::searchOnlineForNexus,
            onScanLan = viewModel::scanLanDevices,
            onDiscoverTvAndLaunchYoutube = { q -> viewModel.discoverTvsAndOpenYoutube(videoQuery = q) },
            onLaunchTvIp = { ip, appUrl, q ->
                viewModel.discoverTvsAndOpenYoutube(videoQuery = q, targetIp = ip, applicationUrl = appUrl)
            },
            onOpenUrl = viewModel::openNexusExternalUrl,
            onResolveContacts = viewModel::resolvePhoneCandidatesForNexus,
            onDialNumber = viewModel::dialNexusPhone,
            onLaunchApp = viewModel::launchNexusExternalApp,
            onOpenWifiHotspot = viewModel::openNexusWifiOrHotspot
        )
    }
}
