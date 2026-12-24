package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.AiProviderEngine
import com.example.data.ApiKeyWizardEngine
import com.example.data.NvidiaProviderConfig
import com.example.data.WizardKeyAnalysisResult
import com.example.data.WizardProviderId
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun launchCustomTabSafely(context: Context, url: String, toolbarColorArgb: Int) {
    val uri = Uri.parse(url)
    try {
        val params = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColorArgb)
            .build()
        val intent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(params)
            .setShowTitle(true)
            .build()
        intent.launchUrl(context, uri)
    } catch (_: Exception) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

private fun readClipboardText(context: Context): String {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        } else {
            ""
        }
    }.getOrDefault("")
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

@Composable
fun QuickApiSetupWizardDialog(
    userEmail: String,
    nvidiaBaseConfig: NvidiaProviderConfig,
    openRouterBaseConfig: NvidiaProviderConfig = AiProviderEngine.defaultOpenRouterConfig(),
    initialProvider: WizardProviderId? = null,
    onDismiss: () -> Unit,
    onApplyGemini: (apiKey: String, model: String) -> Unit,
    onApplyNvidia: (apiKey: String, modelId: String) -> Unit,
    onApplyOpenRouter: ((apiKey: String, modelId: String) -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    var step by remember(initialProvider) { mutableIntStateOf(if (initialProvider != null) 1 else 0) } // 0=Pick, 1=Portal/Paste, 2=Probing, 3=Summary
    var provider by remember(initialProvider) { mutableStateOf(initialProvider) }
    var manualKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var inputHint by remember { mutableStateOf<String?>(null) }
    var mismatchTarget by remember { mutableStateOf<Pair<WizardProviderId, String>?>(null) }
    var progressText by remember { mutableStateOf("") }
    var analysisResult by remember { mutableStateOf<WizardKeyAnalysisResult?>(null) }
    var selectedModel by remember { mutableStateOf("") }
    var emailCopied by remember { mutableStateOf(false) }
    var keyCopied by remember { mutableStateOf(false) }
    var portalLaunched by remember { mutableStateOf(false) }
    var pendingResumeClipboardCheck by remember { mutableStateOf(false) }
    var lastAutoProbedKey by remember { mutableStateOf("") }
    var isProbing by remember { mutableStateOf(false) }

    val displayEmail = userEmail.trim().ifBlank { "Not signed in" }
    val toolbarArgb = t.accentPrimary.toArgb()

    fun startAnalysis(targetProvider: WizardProviderId, rawKey: String) {
        if (isProbing) return
        val detected = ApiKeyWizardEngine.detectApiKeyProvider(rawKey)
        if (detected.sanitized.isEmpty()) {
            inputHint = "Paste your API key first before running analysis."
            mismatchTarget = null
            return
        }
        val detectedProvider = detected.provider
        if (detectedProvider == null) {
            inputHint = detected.hint
            mismatchTarget = null
            return
        }
        if (detectedProvider != targetProvider && detected.isComplete) {
            mismatchTarget = detectedProvider to detected.sanitized
            inputHint = "You pasted a ${detectedProvider.label} key while setting up ${targetProvider.label}."
            return
        }
        if (!detected.isComplete) {
            inputHint = detected.hint
            mismatchTarget = null
            return
        }

        inputHint = null
        mismatchTarget = null
        manualKey = detected.sanitized
        step = 2
        isProbing = true
        analysisResult = null
        progressText = when (targetProvider) {
            WizardProviderId.GEMINI -> "Checking Google AI Studio key & available Gemini models..."
            WizardProviderId.OPENROUTER -> "Probing OpenRouter Free (Nemotron 3 Ultra 550B)..."
            WizardProviderId.NVIDIA_NEMOTRON -> "Probing NVIDIA Nemotron 3 Ultra 550B..."
        }

        scope.launch {
            val res = when (targetProvider) {
                WizardProviderId.GEMINI -> ApiKeyWizardEngine.analyzeGeminiKey(detected.sanitized) { status ->
                    progressText = status
                }
                WizardProviderId.OPENROUTER -> ApiKeyWizardEngine.analyzeOpenRouterKey(detected.sanitized, openRouterBaseConfig) { status ->
                    progressText = status
                }
                WizardProviderId.NVIDIA_NEMOTRON -> ApiKeyWizardEngine.analyzeNvidiaKey(detected.sanitized, nvidiaBaseConfig) { status ->
                    progressText = status
                }
            }
            analysisResult = res
            selectedModel = res.recommendedModel
            isProbing = false
            step = 3
        }
    }

    // Mark clipboard auto-detect pending when returning from Chrome Custom Tabs
    DisposableEffect(lifecycleOwner, step, provider, portalLaunched) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && portalLaunched && step == 1 && provider != null) {
                pendingResumeClipboardCheck = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Android 10+ requires window focus before reading clipboard; wait for focus + ~250ms delay
    LaunchedEffect(pendingResumeClipboardCheck, windowInfo.isWindowFocused, step, provider) {
        if (!pendingResumeClipboardCheck || !windowInfo.isWindowFocused || step != 1) return@LaunchedEffect
        val activeProvider = provider ?: return@LaunchedEffect
        delay(250)
        pendingResumeClipboardCheck = false
        val clip = ApiKeyWizardEngine.sanitizePastedApiKey(readClipboardText(context))
        if (clip.isNotBlank() && clip != lastAutoProbedKey) {
            val check = ApiKeyWizardEngine.detectApiKeyProvider(clip)
            if (check.provider != null && check.isComplete) {
                lastAutoProbedKey = clip
                startAnalysis(activeProvider, clip)
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = t.accentPrimary,
        unfocusedBorderColor = t.border,
        focusedTextColor = t.textPrimary,
        unfocusedTextColor = t.textPrimary,
        focusedLabelColor = t.accentPrimary,
        unfocusedLabelColor = t.textSecondary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("quick_api_wizard_dialog"),
            shape = RoundedCornerShape(16.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border),
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.NpdSpark,
                                contentDescription = null,
                                tint = t.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Quick API Setup Wizard",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = t.textPrimary
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text(
                                    text = "Account: $displayEmail",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (userEmail.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        copyTextToClipboard(context, "GVPL Account Email", userEmail.trim())
                                        emailCopied = true
                                        scope.launch {
                                            delay(2000)
                                            emailCopied = false
                                        }
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("wizard_copy_email_btn"),
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, t.accentBorder)
                                ) {
                                    Icon(
                                        imageVector = if (emailCopied) GvplIcons.Check else GvplIcons.CopyDoc,
                                        contentDescription = "Copy account email",
                                        tint = t.accentPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (emailCopied) "Copied" else "Copy",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.accentPrimary
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("wizard_close_btn")
                    ) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Close Quick API Setup Wizard",
                            tint = t.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = t.border)

                // 3-Step Visual Progress Bar
                if (step > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.pageBackground)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val labels = listOf(
                            "1. Sign In & Key",
                            "2. Analyze & Probe",
                            "3. Save & Activate"
                        )
                        labels.forEachIndexed { idx, label ->
                            val stepNum = idx + 1
                            val isDone = step > stepNum || (step == 3 && stepNum == 3 && analysisResult?.ok == true)
                            val isCurrent = step == stepNum
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .background(
                                            color = when {
                                                isDone -> t.successInk
                                                isCurrent -> t.accentPrimary
                                                else -> t.border
                                            },
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isCurrent || isDone) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        isDone -> t.successInk
                                        isCurrent -> t.accentPrimary
                                        else -> t.textMeta
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = t.border)
                }

                // Step Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "wizard_step_transition"
                    ) { currentStep ->
                        when (currentStep) {
                            0 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "Pick a provider to start the guided 3-step setup. Keys are stored strictly on this device for $displayEmail and never synced to Firestore.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )

                                WizardProviderCard(
                                    title = "Google AI Studio (Gemini)",
                                    subtitle = "aistudio.google.com/app/apikey",
                                    description = "Generates a personal Gemini key with auto model detection and instant Default AI activation.",
                                    badge = "GEMINI",
                                    accentColor = t.accentPrimary,
                                    bgColor = t.accentContainer,
                                    icon = GvplIcons.NpdSpark,
                                    testTag = "wizard_select_gemini",
                                    onClick = {
                                        provider = WizardProviderId.GEMINI
                                        manualKey = ""
                                        inputHint = null
                                        mismatchTarget = null
                                        portalLaunched = false
                                        lastAutoProbedKey = ""
                                        step = 1
                                    }
                                )

                                WizardProviderCard(
                                    title = "NVIDIA Nemotron (Ultra / Super)",
                                    subtitle = "build.nvidia.com/settings/api-keys",
                                    description = "OpenAI-compatible nvapi key setup with automatic Ultra 404 to Super VL fallback probing.",
                                    badge = "NVIDIA NIM",
                                    accentColor = t.successInk,
                                    bgColor = t.successBg,
                                    icon = GvplIcons.AiAssistant,
                                    testTag = "wizard_select_nvidia",
                                    onClick = {
                                        provider = WizardProviderId.NVIDIA_NEMOTRON
                                        manualKey = ""
                                        inputHint = null
                                        mismatchTarget = null
                                        portalLaunched = false
                                        lastAutoProbedKey = ""
                                        step = 1
                                    }
                                )

                                WizardProviderCard(
                                    title = "OpenRouter Free (Ultra 550B)",
                                    subtitle = "openrouter.ai/keys",
                                    description = "Free Nemotron 3 Ultra 550B access with an isolated key slot that preserves NVIDIA & Gemini keys.",
                                    badge = "FREE ULTRA",
                                    accentColor = t.infoInk,
                                    bgColor = t.infoBg,
                                    icon = GvplIcons.GlobeWorld,
                                    testTag = "wizard_select_openrouter",
                                    onClick = {
                                        provider = WizardProviderId.OPENROUTER
                                        manualKey = ""
                                        inputHint = null
                                        mismatchTarget = null
                                        portalLaunched = false
                                        lastAutoProbedKey = ""
                                        step = 1
                                    }
                                )
                            }

                            1 -> {
                                val p = provider ?: WizardProviderId.GEMINI
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = { step = 0 },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Change Provider")
                                        }
                                        StatusBadge(
                                            label = when (p) {
                                                WizardProviderId.GEMINI -> "GEMINI"
                                                WizardProviderId.OPENROUTER -> "OPENROUTER"
                                                WizardProviderId.NVIDIA_NEMOTRON -> "NVIDIA"
                                            },
                                            tone = if (p == WizardProviderId.NVIDIA_NEMOTRON) BadgeTone.SUCCESS else BadgeTone.INFO
                                        )
                                    }

                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = t.pageBackground,
                                        border = BorderStroke(1.dp, t.border)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "Quick Steps",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = t.textPrimary
                                            )
                                            Text(
                                                text = "1. Open ${
                                                    when (p) {
                                                        WizardProviderId.GEMINI -> "Google AI Studio"
                                                        WizardProviderId.OPENROUTER -> "OpenRouter Keys"
                                                        WizardProviderId.NVIDIA_NEMOTRON -> "NVIDIA Build"
                                                    }
                                                } in Chrome Custom Tabs and sign in with $displayEmail.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textSecondary
                                            )
                                            Text(
                                                text = when (p) {
                                                    WizardProviderId.GEMINI -> "2. Tap Create API Key and copy the key starting with AIza."
                                                    WizardProviderId.OPENROUTER -> "2. Tap Create Key and copy the key starting with sk-or-."
                                                    WizardProviderId.NVIDIA_NEMOTRON -> "2. Generate a key from API Keys and copy the key starting with nvapi-."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textSecondary
                                            )
                                            Text(
                                                text = "3. Return to GVPL Nexus ERP — your copied key will auto-detect and probe automatically.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textSecondary
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            portalLaunched = true
                                            launchCustomTabSafely(context, p.portalUrl, toolbarArgb)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("wizard_launch_portal_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = when (p) {
                                                WizardProviderId.NVIDIA_NEMOTRON -> t.successInk
                                                WizardProviderId.OPENROUTER -> t.infoInk
                                                WizardProviderId.GEMINI -> t.accentPrimary
                                            }
                                        )
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.KeyLock,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Open ${
                                                when (p) {
                                                    WizardProviderId.GEMINI -> "Google AI Studio"
                                                    WizardProviderId.OPENROUTER -> "OpenRouter"
                                                    WizardProviderId.NVIDIA_NEMOTRON -> "NVIDIA Build"
                                                }
                                            } Portal"
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val clip = ApiKeyWizardEngine.sanitizePastedApiKey(readClipboardText(context))
                                            if (clip.isBlank()) {
                                                inputHint = "Clipboard is empty. Copy your API key or paste it below."
                                            } else {
                                                lastAutoProbedKey = clip
                                                manualKey = clip
                                                startAnalysis(p, clip)
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("wizard_analyze_clipboard_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, t.border)
                                    ) {
                                        Text(
                                            text = "I've Copied My API Key — Analyze Now",
                                            color = t.textPrimary
                                        )
                                    }

                                    HorizontalDivider(color = t.border)

                                    OutlinedTextField(
                                        value = manualKey,
                                        onValueChange = {
                                            manualKey = it
                                            inputHint = null
                                            mismatchTarget = null
                                        },
                                        label = { Text("Or Paste API Key Manually") },
                                        placeholder = {
                                            Text(
                                                when (p) {
                                                    WizardProviderId.GEMINI -> "AIzaSy..."
                                                    WizardProviderId.OPENROUTER -> "sk-or-v1-..."
                                                    WizardProviderId.NVIDIA_NEMOTRON -> "nvapi-..."
                                                }
                                            )
                                        },
                                        singleLine = true,
                                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            TextButton(
                                                onClick = { showKey = !showKey },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(if (showKey) "Hide" else "Show")
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wizard_manual_key_input"),
                                        textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                        colors = fieldColors
                                    )

                                    Button(
                                        onClick = { startAnalysis(p, manualKey) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("wizard_paste_analyze_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = t.textPrimary)
                                    ) {
                                        Text("Paste & Analyze Key", color = t.cardSurface)
                                    }

                                    if (!inputHint.isNullOrBlank()) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(8.dp),
                                            color = t.warningBg,
                                            border = BorderStroke(1.dp, t.warningBorder)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = inputHint.orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = t.warningInk
                                                )
                                                mismatchTarget?.let { (detected, keyVal) ->
                                                    Button(
                                                        onClick = {
                                                            provider = detected
                                                            mismatchTarget = null
                                                            inputHint = null
                                                            startAnalysis(detected, keyVal)
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                            .testTag("wizard_switch_provider_btn"),
                                                        colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                                                    ) {
                                                        Text("Switch to ${detected.label} & Analyze")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            2 -> Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp)
                                    .testTag("wizard_probing_state"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = t.accentPrimary,
                                    strokeWidth = 3.dp
                                )
                                Text(
                                    text = "Analyzing Key & Probing Best Model",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary
                                )
                                Text(
                                    text = progressText.ifBlank { "Verifying API key securely on this device..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = t.pageBackground,
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Text(
                                        text = ApiKeyWizardEngine.maskWizardApiKey(manualKey),
                                        style = MonoCodeStyle.copy(color = t.textMeta),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            3 -> {
                                val res = analysisResult
                                if (res != null) {
                                    Column(
                                        modifier = Modifier.testTag("wizard_summary_card"),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (res.ok) t.successBg else t.dangerBg,
                                            border = BorderStroke(
                                                1.dp,
                                                if (res.ok) t.successBorder else t.dangerBorder
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            imageVector = if (res.ok) GvplIcons.Check else GvplIcons.AlertTriangle,
                                                            contentDescription = null,
                                                            tint = if (res.ok) t.successInk else t.dangerInk,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Column {
                                                            Text(
                                                                text = res.provider.label,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = t.textPrimary
                                                            )
                                                            Text(
                                                                text = res.message,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = if (res.ok) t.successInk else t.dangerInk
                                                            )
                                                        }
                                                    }
                                                    StatusBadge(
                                                        label = res.statusLabel.uppercase(),
                                                        tone = if (res.ok) BadgeTone.SUCCESS else BadgeTone.DANGER
                                                    )
                                                }

                                                if (res.latencyMs > 0) {
                                                    Text(
                                                        text = "Latency: ${res.latencyMs} ms",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = t.textSecondary
                                                    )
                                                }

                                                // Masked Key Preview + Copy Key
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = t.cardSurface,
                                                    border = BorderStroke(1.dp, t.border)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = "KEY PREVIEW (DEVICE-LOCAL)",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = t.textMeta
                                                            )
                                                            Text(
                                                                text = res.maskedKey,
                                                                style = MonoCodeStyle.copy(
                                                                    color = t.textPrimary,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            )
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                copyTextToClipboard(
                                                                    context,
                                                                    "API Key",
                                                                    res.sanitizedKey
                                                                )
                                                                keyCopied = true
                                                                scope.launch {
                                                                    delay(2000)
                                                                    keyCopied = false
                                                                }
                                                            },
                                                            modifier = Modifier
                                                                .heightIn(min = 48.dp)
                                                                .testTag("wizard_copy_key_btn"),
                                                            shape = RoundedCornerShape(8.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (keyCopied) GvplIcons.Check else GvplIcons.CopyDoc,
                                                                contentDescription = "Copy API key",
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                            Spacer(Modifier.width(4.dp))
                                                            Text(if (keyCopied) "Copied" else "Copy Key")
                                                        }
                                                    }
                                                }

                                                if (!res.fallbackNote.isNullOrBlank()) {
                                                    Surface(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = t.warningBg,
                                                        border = BorderStroke(1.dp, t.warningBorder)
                                                    ) {
                                                        Text(
                                                            text = res.fallbackNote.orEmpty(),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = t.warningInk,
                                                            modifier = Modifier.padding(10.dp)
                                                        )
                                                    }
                                                }

                                                if (res.ok) {
                                                    ErpDropdownField(
                                                        label = "Recommended Working Model",
                                                        selectedValue = selectedModel.ifBlank { res.recommendedModel },
                                                        options = res.availableModels,
                                                        onSelect = { selectedModel = it },
                                                        modifier = Modifier.testTag("wizard_model_dropdown")
                                                    )
                                                    Text(
                                                        text = when (res.provider) {
                                                            WizardProviderId.GEMINI -> "Applying saves this key to your account slot, switches Key Preference to Personal Key, and activates Default AI."
                                                            WizardProviderId.OPENROUTER -> "Applying saves this key to its separate OpenRouter account slot (leaving NVIDIA & Gemini untouched), activates OpenRouter Free, and keeps Auto-Fallback enabled."
                                                            WizardProviderId.NVIDIA_NEMOTRON -> "Applying saves this key to your account slot, activates NVIDIA Nemotron, and keeps Auto-Fallback to Default AI enabled."
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = t.textSecondary
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    step = 1
                                                    analysisResult = null
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Try Another Key")
                                            }
                                            Button(
                                                onClick = {
                                                    val chosenModel = selectedModel.ifBlank { res.recommendedModel }
                                                    when (res.provider) {
                                                        WizardProviderId.GEMINI -> onApplyGemini(res.sanitizedKey, chosenModel)
                                                        WizardProviderId.OPENROUTER -> onApplyOpenRouter?.invoke(res.sanitizedKey, chosenModel)
                                                        WizardProviderId.NVIDIA_NEMOTRON -> onApplyNvidia(res.sanitizedKey, chosenModel)
                                                    }
                                                    onDismiss()
                                                },
                                                enabled = res.ok,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("wizard_apply_activate_btn"),
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                            ) {
                                                Text("Apply & Activate")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardProviderCard(
    title: String,
    subtitle: String,
    description: String,
    badge: String,
    accentColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = t.pageBackground,
        border = BorderStroke(1.dp, t.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = bgColor,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = t.textPrimary
                    )
                    StatusBadge(
                        label = badge,
                        tone = if (badge == "NVIDIA NIM") BadgeTone.SUCCESS else BadgeTone.INFO
                    )
                }
                Text(
                    text = subtitle,
                    style = MonoCodeStyle.copy(color = t.textMeta)
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            Icon(
                imageVector = GvplIcons.ChevronRight,
                contentDescription = null,
                tint = t.textMeta,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
