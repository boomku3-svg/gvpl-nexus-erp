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
import com.example.ui.components.AiActionPreviewCard
import com.example.ui.components.AiCommandPickerSheet
import com.example.ui.components.BadgeTone
import com.example.ui.components.DostMascotMood
import com.example.ui.components.GvplCard
import com.example.ui.components.GvplDostEmblem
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
fun AiSettingsScreen(
    viewModel: ErpViewModel,
    onOpenAiAssistant: () -> Unit
) {
    val settings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val sharedConfig by viewModel.sharedAiConfig.collectAsStateWithLifecycle()
    val resolvedCreds by viewModel.effectiveAiCredentials.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val testResult by viewModel.aiTestResult.collectAsStateWithLifecycle()
    val isTesting by viewModel.aiTesting.collectAsStateWithLifecycle()
    val learningRules by viewModel.aiLearningRules.collectAsStateWithLifecycle()
    var showTrainAiDialog by remember { mutableStateOf(false) }

    var apiKeyInput by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var selectedModel by remember(settings.selectedModel) { mutableStateOf(settings.selectedModel) }
    var keyPref by remember(settings.keyPreference) { mutableStateOf(settings.keyPreference) }
    var agentEnabledInput by remember(settings.agentEnabled) { mutableStateOf(settings.agentEnabled) }
    var showKey by remember { mutableStateOf(false) }

    var sharedKeyInput by remember(sharedConfig?.sharedApiKey) { mutableStateOf(sharedConfig?.sharedApiKey.orEmpty()) }
    var sharedModelInput by remember(sharedConfig?.defaultModel) {
        mutableStateOf(sharedConfig?.defaultModel?.ifBlank { ErpConstants.AI_MODELS.first() } ?: ErpConstants.AI_MODELS.first())
    }
    var workspaceKeyEnabled by remember(sharedConfig?.workspaceKeyEnabled) { mutableStateOf(sharedConfig?.workspaceKeyEnabled == true) }
    var sharedAgentEnabled by remember(sharedConfig?.aiAgentEnabled) { mutableStateOf(sharedConfig?.aiAgentEnabled ?: true) }
    var showSharedKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val aiReady = resolvedCreds.useFirebaseAi || resolvedCreds.apiKey.isNotBlank()
                Column(modifier = Modifier.weight(1f)) {
                    Text("Gemini AI Settings & Copilot", style = MaterialTheme.typography.titleLarge, color = DeepCharcoalInk)
                    Text(
                        "Built-in Firebase AI Logic works automatically with zero API key, or optionally configure a personal or workspace-shared key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlateInk
                    )
                }
                StatusBadge(
                    label = if (aiReady) "READY" else "NO KEY",
                    tone = if (aiReady) BadgeTone.SUCCESS else BadgeTone.WARNING
                )
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = GvplBlueContainer,
                border = BorderStroke(1.dp, GvplBlueBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Active Key Source: ${resolvedCreds.sourceLabel}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = GvplRoyalBlue
                    )
                    Text(
                        text = "Active Model: ${resolvedCreds.model}",
                        style = MonoCodeStyle,
                        color = DeepCharcoalInk
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Key Resolution Priority", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.example.data.AiKeyPreference.entries.forEach { pref ->
                    val isSelected = keyPref == pref
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { keyPref = pref }
                            .testTag("ai_key_pref_${pref.name.lowercase()}"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (isSelected) GvplRoyalBlue else StructuralBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { keyPref = pref },
                                colors = RadioButtonDefaults.colors(selectedColor = GvplRoyalBlue)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("Personal Gemini API Key (AIza...)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_api_key_input"),
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    OutlinedButton(
                        onClick = { showKey = !showKey },
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .testTag("ai_toggle_key_visibility_btn"),
                        shape = RoundedCornerShape(4.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        border = BorderStroke(1.dp, StructuralBorder)
                    ) {
                        Text(if (showKey) "Hide" else "Show", style = MaterialTheme.typography.labelSmall, color = DeepCharcoalInk)
                    }
                },
                shape = RoundedCornerShape(6.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GvplRoyalBlue,
                    unfocusedBorderColor = StructuralBorder
                )
            )

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { agentEnabledInput = !agentEnabledInput }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Live Agent Action Proposals", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DeepCharcoalInk)
                    Text("Allow Copilot to propose 1-tap PRs, PRCs, Challans & Auto-Fix jumps", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                }
                androidx.compose.material3.Switch(
                    checked = agentEnabledInput,
                    onCheckedChange = { agentEnabledInput = it },
                    modifier = Modifier.testTag("ai_agent_enabled_switch")
                )
            }

            Spacer(Modifier.height(14.dp))
            Text("Select Gemini Model", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ErpConstants.AI_MODELS.forEach { modelName ->
                    val isSelected = selectedModel == modelName
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedModel = modelName }
                            .testTag("ai_model_${modelName.replace(".", "_")}"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (isSelected) GvplRoyalBlue else StructuralBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedModel = modelName },
                                colors = RadioButtonDefaults.colors(selectedColor = GvplRoyalBlue)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = modelName,
                                style = MonoCodeStyle.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                color = if (isSelected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.saveAiSettings(apiKeyInput, selectedModel, keyPref, agentEnabledInput) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("ai_save_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Text("Save")
                }
                val canTestAi = keyPref == com.example.data.AiKeyPreference.FIREBASE_AI ||
                    keyPref == com.example.data.AiKeyPreference.AUTO ||
                    apiKeyInput.isNotBlank() ||
                    resolvedCreds.apiKey.isNotBlank()
                OutlinedButton(
                    onClick = {
                        val useFbTest = keyPref == com.example.data.AiKeyPreference.FIREBASE_AI ||
                            (keyPref == com.example.data.AiKeyPreference.AUTO && apiKeyInput.isBlank() && resolvedCreds.useFirebaseAi)
                        viewModel.saveAiSettings(apiKeyInput, selectedModel, keyPref, agentEnabledInput)
                        viewModel.testAiConnection(
                            apiKey = if (useFbTest) "" else apiKeyInput,
                            model = selectedModel,
                            forceFirebaseAi = useFbTest
                        )
                    },
                    enabled = !isTesting && canTestAi,
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 48.dp)
                        .testTag("ai_test_connection_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, GvplRoyalBlue)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GvplRoyalBlue)
                        Spacer(Modifier.width(6.dp))
                        Text("Testing...", color = GvplRoyalBlue)
                    } else {
                        Text("Test Connection", color = GvplRoyalBlue)
                    }
                }
                OutlinedButton(
                    onClick = {
                        apiKeyInput = ""
                        viewModel.clearAiApiKey()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_clear_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, MutedCrimson)
                ) {
                    Text("Clear", color = MutedCrimson)
                }
            }

            if (testResult != null) {
                val res = testResult!!
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp),
                    color = if (res.success) ForestGreenBg else MutedCrimsonBg,
                    border = BorderStroke(1.dp, if (res.success) ForestGreen.copy(alpha = 0.4f) else MutedCrimson.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (res.success) "Connection Verified (${res.latencyMs} ms)" else "Connection Test Failed",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (res.success) ForestGreen else MutedCrimson
                        )
                        Text(
                            text = res.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = DeepCharcoalInk
                        )
                    }
                }
            }
        }

        if (session.isAdmin) {
            GvplCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Workspace Shared AI Key (Team-Wide)", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                        Text(
                            "Managed by Admins in Cloud Firestore so staff on PC, Web, or Mobile can use Copilot without entering a personal key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlateInk
                        )
                    }
                    StatusBadge(
                        label = if (workspaceKeyEnabled && sharedKeyInput.isNotBlank()) "ACTIVE" else "OFF",
                        tone = if (workspaceKeyEnabled && sharedKeyInput.isNotBlank()) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                    )
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = sharedKeyInput,
                    onValueChange = { sharedKeyInput = it },
                    label = { Text("Shared Workspace Gemini Key") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_shared_key_input"),
                    singleLine = true,
                    visualTransformation = if (showSharedKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        OutlinedButton(
                            onClick = { showSharedKey = !showSharedKey },
                            modifier = Modifier.padding(end = 6.dp),
                            shape = RoundedCornerShape(4.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            border = BorderStroke(1.dp, StructuralBorder)
                        ) {
                            Text(if (showSharedKey) "Hide" else "Show", style = MaterialTheme.typography.labelSmall, color = DeepCharcoalInk)
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GvplRoyalBlue,
                        unfocusedBorderColor = StructuralBorder
                    )
                )

                Spacer(Modifier.height(10.dp))
                com.example.ui.components.ErpDropdownField(
                    label = "Workspace Default Model",
                    selectedValue = sharedModelInput,
                    options = ErpConstants.AI_MODELS,
                    onSelect = { sharedModelInput = it }
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { workspaceKeyEnabled = !workspaceKeyEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Shared Key for All Staff", style = MaterialTheme.typography.bodyMedium, color = DeepCharcoalInk)
                        Text("Allows team devices in Auto or Workspace mode to call Gemini", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                    }
                    androidx.compose.material3.Switch(
                        checked = workspaceKeyEnabled,
                        onCheckedChange = { workspaceKeyEnabled = it },
                        modifier = Modifier.testTag("ai_shared_enable_switch")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sharedAgentEnabled = !sharedAgentEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Workspace Agent Tooling", style = MaterialTheme.typography.bodyMedium, color = DeepCharcoalInk)
                        Text("Enable 1-click AI form prefill & navigation across workspace", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                    }
                    androidx.compose.material3.Switch(
                        checked = sharedAgentEnabled,
                        onCheckedChange = { sharedAgentEnabled = it },
                        modifier = Modifier.testTag("ai_shared_agent_switch")
                    )
                }

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        viewModel.saveSharedAiConfig(
                            sharedApiKey = sharedKeyInput,
                            defaultModel = sharedModelInput,
                            workspaceKeyEnabled = workspaceKeyEnabled,
                            aiAgentEnabled = sharedAgentEnabled
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ai_save_shared_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Text("Save Shared Workspace AI Config")
                }
            }
        }

        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GvplDostEmblem(size = 34.dp, mood = DostMascotMood.WITTY)
                Column(modifier = Modifier.weight(1f)) {
                    Text("GVPL Dost Personality, Language & Voice", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                    Text(
                        "Customize tone, strictness, output language, and voice across Android and Copilot screens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlateInk
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Conversation Style", style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiPersonaVibe.entries.forEach { vibe ->
                    val selected = settings.personaVibe == vibe
                    Surface(
                        onClick = { viewModel.saveDostPreferences(personaVibe = vibe) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = vibe.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Humor & Strictness Level", style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiHumorLevel.entries.forEach { level ->
                    val selected = settings.humorLevel == level
                    Surface(
                        onClick = { viewModel.saveDostPreferences(humorLevel = level) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = level.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Default AI Output Language", style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
            Spacer(Modifier.height(4.dp))
            Text(
                "Choose which language GVPL Dost and Screen Copilot must reply in.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlateInk
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScreenCopilotLanguage.entries.forEach { lang ->
                    val selected = settings.aiLanguage == lang
                    Surface(
                        onClick = { viewModel.saveDostPreferences(aiLanguage = lang) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_lang_${lang.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = lang.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.saveDostPreferences(autoSpeak = !settings.autoSpeak) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto-Speak GVPL Dost Replies (Voice TTS)", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DeepCharcoalInk)
                    Text("Automatically read new AI insights aloud in Screen Copilot", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                }
                androidx.compose.material3.Switch(
                    checked = settings.autoSpeak,
                    onCheckedChange = { viewModel.saveDostPreferences(autoSpeak = it) }
                )
            }

            Spacer(Modifier.height(10.dp))
            Text("Voice Playback Speed (TTS)", style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OfflineErpBrain.TTS_SPEED_OPTIONS.forEach { spd ->
                    val selected = kotlin.math.abs(settings.ttsSpeed - spd) < 0.05f
                    Surface(
                        onClick = { viewModel.updateTtsSpeed(spd) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) GvplBlueContainer else CrispCardSurface,
                        border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_tts_speed_${spd}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${spd}x",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) GvplRoyalBlue else DeepCharcoalInk
                            )
                        }
                    }
                }
            }
        }

        GvplCard(contentPadding = PaddingValues(16.dp)) {
            val activeRuleCount = learningRules.count { it.enabled && it.recordType == "RULE" }
            val helpfulCount = learningRules.count { it.recordType == "FEEDBACK" && it.helpfulCount > 0L }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Train My AI — Knowledge Memory", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                    Text(
                        "Teach GVPL Dost custom company SOPs, valve grades, IBR check rules, and remark formats (synced across workspace + local cache).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlateInk
                    )
                }
                StatusBadge(label = "$activeRuleCount ACTIVE", tone = BadgeTone.INFO)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Active Rules: $activeRuleCount | Positive Feedback Signals: $helpfulCount",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlateInk
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { showTrainAiDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_train_ai_from_settings_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
            ) {
                Icon(GvplIcons.TrainCap, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Train My AI Panel")
            }
        }

        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Text("GVPL Operational Assistant", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
            Spacer(Modifier.height(4.dp))
            Text(
                "Analyze live Firestore PRCs, MRP shortages, pending jobwork challans, QC/NDT rejection rates, propose 1-tap actions, and run ERP Auto-Fix.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlateInk
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenAiAssistant,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_ai_assistant_from_settings_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Icon(GvplIcons.AiAssistant, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Assistant")
                }
                OutlinedButton(
                    onClick = { viewModel.openAutoFixDialog() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_autofix_from_ai_settings_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, GvplRoyalBlue)
                ) {
                    Icon(GvplIcons.WrenchMaintenance, contentDescription = null, tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Run Auto-Fix", color = GvplRoyalBlue)
                }
            }
        }
    }

    if (showTrainAiDialog) {
        TrainMyAiDialog(
            viewModel = viewModel,
            onDismiss = { showTrainAiDialog = false }
        )
    }
}

@Composable
fun AiAssistantDialog(
    viewModel: ErpViewModel,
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
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val pendingVoiceReadout by viewModel.pendingVoiceReadout.collectAsStateWithLifecycle()
    val canWrite = com.example.data.AiActionExecutor.canUserWrite(session)

    var promptInput by remember { mutableStateOf("") }
    var showCommandPicker by remember { mutableStateOf(false) }
    var showTrainAiDialog by remember { mutableStateOf(false) }
    var teachDraft by remember { mutableStateOf<Triple<String, String, String>?>(null) }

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

    Dialog(
        onDismissRequest = {
            stopSpeaking()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .widthIn(max = 680.dp)
                .heightIn(min = 440.dp, max = 760.dp),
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
                                "${resolvedCreds.model} | ${aiSettings.personaVibe.shortLabel} | ${aiSettings.humorLevel.label} | ${aiSettings.aiLanguage.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlateInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                onDismiss()
                                viewModel.openExplainDialog()
                            },
                            modifier = Modifier.testTag("ai_dialog_guideline_btn")
                        ) {
                            Icon(GvplIcons.HelpBook, contentDescription = "Guideline", tint = GvplRoyalBlue, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                stopSpeaking()
                                onDismiss()
                                onOpenSettings()
                            }
                        ) {
                            Icon(GvplIcons.Configuration, contentDescription = "Open AI Settings", tint = DeepCharcoalInk, modifier = Modifier.size(19.dp))
                        }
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

                                    Spacer(Modifier.height(6.dp))
                                    Text(msg.content, style = MaterialTheme.typography.bodySmall, color = DeepCharcoalInk)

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
                        if (!activeStream.isNullOrEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = CrispCardSurface,
                                    border = BorderStroke(1.dp, GvplBlueBorder)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "GVPL Dost (${resolvedCreds.model})",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = ForestGreen
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(activeStream, style = MaterialTheme.typography.bodySmall, color = DeepCharcoalInk)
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
}
