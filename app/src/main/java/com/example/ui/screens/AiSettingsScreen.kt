package com.example.ui.screens

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AiConfigReadiness
import com.example.data.AiHumorLevel
import com.example.data.AiKeyPreference
import com.example.data.AiPersonaVibe
import com.example.data.AiSettingsEngine
import com.example.data.ErpConstants
import com.example.data.LegacyFeatureFlags
import com.example.data.OfflineErpBrain
import com.example.data.ScreenCopilotLanguage
import com.example.ui.components.AiProviderSettingsCard
import com.example.ui.components.BadgeTone
import com.example.ui.components.DostMascotMood
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.GvplCard
import com.example.ui.components.GvplDostEmblem
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.util.Locale

private fun resolveVoiceLocale(language: ScreenCopilotLanguage): Locale = when (language) {
    ScreenCopilotLanguage.GUJARATI -> Locale("gu", "IN")
    ScreenCopilotLanguage.MARATHI -> Locale("mr", "IN")
    ScreenCopilotLanguage.TAMIL -> Locale("ta", "IN")
    ScreenCopilotLanguage.HINDI, ScreenCopilotLanguage.HINGLISH -> Locale("hi", "IN")
    ScreenCopilotLanguage.ENGLISH, ScreenCopilotLanguage.AUTO -> Locale("en", "IN")
}

@Composable
fun AiSettingsScreen(
    viewModel: ErpViewModel,
    onOpenAiAssistant: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val settings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val sharedConfig by viewModel.sharedAiConfig.collectAsStateWithLifecycle()
    val adminSharedKey by viewModel.adminSharedAiKey.collectAsStateWithLifecycle()
    val status by viewModel.aiSettingsStatus.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val testResult by viewModel.aiTestResult.collectAsStateWithLifecycle()
    val isTesting by viewModel.aiTesting.collectAsStateWithLifecycle()
    val wsTestResult by viewModel.aiWorkspaceTestResult.collectAsStateWithLifecycle()
    val isWsTesting by viewModel.aiWorkspaceTesting.collectAsStateWithLifecycle()
    val learningRules by viewModel.aiLearningRules.collectAsStateWithLifecycle()
    val legacyFlags by viewModel.legacyFlags.collectAsStateWithLifecycle()
    val aiProviderSettings by viewModel.aiProviderSettings.collectAsStateWithLifecycle()
    val nvidiaTestResult by viewModel.nvidiaTestResult.collectAsStateWithLifecycle()
    val isNvidiaTesting by viewModel.nvidiaTesting.collectAsStateWithLifecycle()

    var showTrainAiDialog by remember { mutableStateOf(false) }

    // Personal draft state (safe editing — Test Connection probes draft without saving)
    var apiKeyInput by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var selectedModel by remember(settings.selectedModel) { mutableStateOf(settings.selectedModel) }
    var keyPref by remember(settings.keyPreference) { mutableStateOf(settings.keyPreference) }
    var agentEnabledInput by remember(settings.agentEnabled) { mutableStateOf(settings.agentEnabled) }
    var showKey by remember { mutableStateOf(false) }

    // Workspace Admin draft state (syncs when cloud updates unless user has unsaved edits)
    val effectiveCloudAdminKey = adminSharedKey.ifBlank { sharedConfig?.sharedApiKey.orEmpty() }
    val cloudDefaultModel = sharedConfig?.defaultModel?.ifBlank { ErpConstants.AI_MODELS.first() }
        ?: ErpConstants.AI_MODELS.first()
    val cloudWsEnabled = sharedConfig?.workspaceKeyEnabled == true
    val cloudWsAgentEnabled = sharedConfig?.aiAgentEnabled ?: true

    var sharedKeyInput by remember { mutableStateOf(effectiveCloudAdminKey) }
    var sharedModelInput by remember { mutableStateOf(cloudDefaultModel) }
    var workspaceKeyEnabled by remember { mutableStateOf(cloudWsEnabled) }
    var sharedAgentEnabled by remember { mutableStateOf(cloudWsAgentEnabled) }
    var wsDirty by remember { mutableStateOf(false) }
    var showSharedKey by remember { mutableStateOf(false) }

    LaunchedEffect(effectiveCloudAdminKey, cloudDefaultModel, cloudWsEnabled, cloudWsAgentEnabled) {
        if (!wsDirty) {
            sharedKeyInput = effectiveCloudAdminKey
            sharedModelInput = cloudDefaultModel
            workspaceKeyEnabled = cloudWsEnabled
            sharedAgentEnabled = cloudWsAgentEnabled
        }
    }

    // Legacy compatibility flags draft state
    var flagsDraft by remember { mutableStateOf(legacyFlags) }
    var flagsDirty by remember { mutableStateOf(false) }
    LaunchedEffect(legacyFlags) {
        if (!flagsDirty) flagsDraft = legacyFlags
    }

    // Live personal validation
    val personalKeyCheck = remember(apiKeyInput) { AiSettingsEngine.validateApiKeyFormat(apiKeyInput) }
    val sharedKeyCheck = remember(sharedKeyInput) { AiSettingsEngine.validateApiKeyFormat(sharedKeyInput) }
    val personalDirty = apiKeyInput.trim() != settings.apiKey.trim() ||
        selectedModel != settings.selectedModel ||
        keyPref != settings.keyPreference ||
        agentEnabledInput != settings.agentEnabled

    // Android TextToSpeech preview engine for Test Voice
    var ttsReady by remember { mutableStateOf(false) }
    var ttsSpeaking by remember { mutableStateOf(false) }
    var ttsStatusNote by remember { mutableStateOf<String?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { initStatus ->
            mainHandler.post {
                if (initStatus == TextToSpeech.SUCCESS) {
                    val res = engine?.setLanguage(Locale("en", "IN"))
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine?.language = Locale.US
                    }
                    ttsReady = true
                } else {
                    ttsStatusNote = "Text-to-Speech engine unavailable on this device."
                }
            }
        }
        engine
    }

    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post { ttsSpeaking = true }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post { ttsSpeaking = false }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    ttsSpeaking = false
                    ttsStatusNote = "Voice playback failed. Install the selected language pack in Android TTS settings."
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

    fun playVoiceSample() {
        if (!ttsReady) {
            ttsStatusNote = "Text-to-Speech is still initializing. Please wait a moment."
            return
        }
        if (ttsSpeaking) {
            runCatching { tts.stop() }
            ttsSpeaking = false
            return
        }
        ttsStatusNote = null
        val desiredLocale = resolveVoiceLocale(settings.aiLanguage)
        val langRes = tts.setLanguage(desiredLocale)
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.US
            ttsStatusNote = "${settings.aiLanguage.label} voice pack not installed — previewing with English fallback."
        }
        tts.setSpeechRate(settings.ttsSpeed.coerceIn(0.6f, 2.0f))
        val phrase = AiSettingsEngine.sampleVoicePhrase(settings.aiLanguage)
        tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "gvpl_voice_test_${System.currentTimeMillis()}")
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = t.accentPrimary,
        unfocusedBorderColor = t.border,
        focusedTextColor = t.textPrimary,
        unfocusedTextColor = t.textPrimary,
        focusedLabelColor = t.accentPrimary,
        unfocusedLabelColor = t.textSecondary
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val currentAccountEmail = session.member?.email.orEmpty()
        AiProviderSettingsCard(
            savedSettings = aiProviderSettings,
            testResult = nvidiaTestResult,
            isTesting = isNvidiaTesting,
            onSwitchProvider = viewModel::switchAiProvider,
            onSaveSettings = { next -> viewModel.saveAiProviderSettings(next) },
            onTestConnection = viewModel::testNvidiaConnection,
            onClearTestResult = viewModel::clearNvidiaTestResult,
            userEmail = currentAccountEmail,
            onApplyGeminiWizard = { key, model ->
                viewModel.applyWizardGeminiKey(key, model, currentAccountEmail)
                apiKeyInput = key
                selectedModel = model
                keyPref = AiKeyPreference.PERSONAL
            },
            onApplyNvidiaWizard = { key, modelId ->
                viewModel.applyWizardNvidiaKey(key, modelId, currentAccountEmail)
            },
            onApplyOpenRouterWizard = { key, modelId ->
                viewModel.applyWizardOpenRouterKey(key, modelId, currentAccountEmail)
            }
        )

        // 1. STATUS & PERSONAL KEY CARD
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Gemini AI Settings & Copilot",
                        style = MaterialTheme.typography.titleLarge,
                        color = t.textPrimary
                    )
                    Text(
                        "Built-in Firebase AI Logic works automatically with zero API key, or optionally configure a personal key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = status.readiness.badgeLabel,
                    tone = when (status.readiness) {
                        AiConfigReadiness.READY, AiConfigReadiness.FIREBASE_AI -> BadgeTone.SUCCESS
                        AiConfigReadiness.WARNING, AiConfigReadiness.NEEDS_KEY -> BadgeTone.WARNING
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Active Key Source: ${status.credentials.sourceLabel}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                    Text(
                        text = "Active Model: ${status.credentials.model}",
                        style = MonoCodeStyle,
                        color = t.textPrimary
                    )
                    if (settings.apiKey.isNotBlank()) {
                        Text(
                            text = "Saved Personal Key: ${AiSettingsEngine.maskApiKey(settings.apiKey)}",
                            style = MonoCodeStyle,
                            color = t.textSecondary
                        )
                    }
                }
            }

            if (status.warnings.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_warning_banner"),
                    shape = RoundedCornerShape(8.dp),
                    color = t.warningBg,
                    border = BorderStroke(1.dp, t.warningBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Configuration Notice",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.warningInk
                        )
                        status.warnings.forEach { warn ->
                            Text(
                                text = "- $warn",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Key Resolution Priority", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AiKeyPreference.entries.forEach { pref ->
                    val isSelected = keyPref == pref
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyPref = pref
                                viewModel.clearAiTestResult()
                            }
                            .testTag("ai_key_pref_${pref.name.lowercase()}"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (isSelected) t.accentPrimary else t.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    keyPref = pref
                                    viewModel.clearAiTestResult()
                                },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = t.accentPrimary,
                                    unselectedColor = t.textSecondary
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) t.accentPrimary else t.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = {
                    apiKeyInput = it
                    viewModel.clearAiTestResult()
                },
                label = { Text("Personal Gemini API Key (AIza...)") },
                supportingText = if (!personalKeyCheck.isBlank && personalKeyCheck.message.isNotBlank()) {
                    {
                        Text(
                            text = personalKeyCheck.message,
                            color = if (personalKeyCheck.isValid) t.warningInk else t.dangerInk
                        )
                    }
                } else null,
                isError = !personalKeyCheck.isBlank && !personalKeyCheck.isValid,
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
                            .heightIn(min = 48.dp)
                            .testTag("ai_toggle_key_visibility_btn"),
                        shape = RoundedCornerShape(4.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text(
                            if (showKey) "Hide" else "Show",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textPrimary
                        )
                    }
                },
                shape = RoundedCornerShape(6.dp),
                colors = fieldColors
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
                    Text(
                        "Live Agent Action Proposals",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        "Allow Copilot to propose 1-tap PRs, PRCs, Challans & Auto-Fix jumps",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                Switch(
                    checked = agentEnabledInput,
                    onCheckedChange = { agentEnabledInput = it },
                    modifier = Modifier.testTag("ai_agent_enabled_switch")
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Select Gemini Model", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                if (personalDirty) {
                    StatusBadge(label = "UNSAVED DRAFT", tone = BadgeTone.WARNING)
                }
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ErpConstants.AI_MODELS.forEach { modelName ->
                    val isSelected = selectedModel == modelName
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedModel = modelName
                                viewModel.clearAiTestResult()
                            }
                            .testTag("ai_model_${modelName.replace(".", "_")}"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (isSelected) t.accentPrimary else t.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    selectedModel = modelName
                                    viewModel.clearAiTestResult()
                                },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = t.accentPrimary,
                                    unselectedColor = t.textSecondary
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = modelName,
                                style = MonoCodeStyle.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                color = if (isSelected) t.accentPrimary else t.textPrimary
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
                    onClick = {
                        if (!personalKeyCheck.isBlank && !personalKeyCheck.isValid) {
                            viewModel.showMessage(personalKeyCheck.message)
                            return@Button
                        }
                        viewModel.saveAiSettings(apiKeyInput, selectedModel, keyPref, agentEnabledInput)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("ai_save_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text("Save", color = Color.White)
                }

                // Non-destructive draft test — never overwrites saved settings!
                val useFbTest = keyPref == AiKeyPreference.FIREBASE_AI ||
                    (keyPref == AiKeyPreference.AUTO && apiKeyInput.isBlank())
                val probeKey = when {
                    useFbTest -> ""
                    keyPref == AiKeyPreference.WORKSPACE -> effectiveCloudAdminKey
                    else -> apiKeyInput.trim()
                }
                val canTestAi = useFbTest || (probeKey.isNotBlank() && AiSettingsEngine.validateApiKeyFormat(probeKey).isValid)
                OutlinedButton(
                    onClick = {
                        viewModel.testAiConnection(
                            apiKey = probeKey,
                            model = selectedModel,
                            forceFirebaseAi = useFbTest
                        )
                    },
                    enabled = !isTesting && canTestAi,
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("ai_test_connection_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (canTestAi) t.accentPrimary else t.border)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = t.accentPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Testing...", color = t.accentPrimary)
                    } else {
                        Text(
                            if (useFbTest) "Test Firebase AI" else "Test Draft",
                            color = if (canTestAi) t.accentPrimary else t.textMeta
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        viewModel.requestClearAiApiKey {
                            apiKeyInput = ""
                        }
                    },
                    enabled = apiKeyInput.isNotBlank() || settings.apiKey.isNotBlank(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_clear_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (apiKeyInput.isNotBlank() || settings.apiKey.isNotBlank()) t.dangerInk else t.border)
                ) {
                    Text(
                        "Clear",
                        color = if (apiKeyInput.isNotBlank() || settings.apiKey.isNotBlank()) t.dangerInk else t.textMeta
                    )
                }
            }

            if (testResult != null) {
                val res = testResult!!
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_personal_test_result"),
                    shape = RoundedCornerShape(6.dp),
                    color = if (res.success) t.successBg else t.dangerBg,
                    border = BorderStroke(1.dp, if (res.success) t.successBorder else t.dangerBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (res.success) {
                                "Connection Verified (${res.latencyMs} ms${if (res.modelUsed.isNotBlank()) " • ${res.modelUsed}" else ""})"
                            } else {
                                "Connection Test Failed"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (res.success) t.successInk else t.dangerInk
                        )
                        Text(
                            text = res.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textPrimary
                        )
                    }
                }
            }
        }

        // 2. WORKSPACE SHARED AI CONFIG (Admin Editor / Non-Admin Read-Only Status)
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Workspace Shared AI Config",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    Text(
                        if (session.isAdmin) {
                            "Public defaults sync to all active staff safely while your shared API key stays strictly in the Admin-only vault."
                        } else {
                            "Synced defaults from Workspace Admin. Secret keys stay protected in the Admin-only vault; staff use built-in Firebase AI Logic."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = if (cloudWsEnabled) "SHARED ON" else "SHARED OFF",
                    tone = if (cloudWsEnabled) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                )
            }

            if (session.isAdmin) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = sharedKeyInput,
                    onValueChange = {
                        sharedKeyInput = it
                        wsDirty = true
                        viewModel.clearWorkspaceAiTestResult()
                    },
                    label = { Text("Admin-Only Shared Gemini Key") },
                    supportingText = if (!sharedKeyCheck.isBlank && sharedKeyCheck.message.isNotBlank()) {
                        {
                            Text(
                                text = sharedKeyCheck.message,
                                color = if (sharedKeyCheck.isValid) t.warningInk else t.dangerInk
                            )
                        }
                    } else null,
                    isError = !sharedKeyCheck.isBlank && !sharedKeyCheck.isValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_shared_key_input"),
                    singleLine = true,
                    visualTransformation = if (showSharedKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        OutlinedButton(
                            onClick = { showSharedKey = !showSharedKey },
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .heightIn(min = 48.dp)
                                .testTag("ai_shared_toggle_key_visibility_btn"),
                            shape = RoundedCornerShape(4.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Text(
                                if (showSharedKey) "Hide" else "Show",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textPrimary
                            )
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    colors = fieldColors
                )

                Spacer(Modifier.height(10.dp))
                ErpDropdownField(
                    label = "Workspace Default Model",
                    selectedValue = sharedModelInput,
                    options = ErpConstants.AI_MODELS,
                    onSelect = {
                        sharedModelInput = it
                        wsDirty = true
                        viewModel.clearWorkspaceAiTestResult()
                    },
                    modifier = Modifier.testTag("ai_shared_model_dropdown")
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            workspaceKeyEnabled = !workspaceKeyEnabled
                            wsDirty = true
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Mark Shared Workspace AI Enabled", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                        Text("Indicates admin key is configured in the Admin vault", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                    Switch(
                        checked = workspaceKeyEnabled,
                        onCheckedChange = {
                            workspaceKeyEnabled = it
                            wsDirty = true
                        },
                        modifier = Modifier.testTag("ai_shared_enable_switch")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            sharedAgentEnabled = !sharedAgentEnabled
                            wsDirty = true
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Workspace Agent Tooling", style = MaterialTheme.typography.bodyMedium, color = t.textPrimary)
                        Text("Enable 1-click AI form prefill & navigation across workspace", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                    Switch(
                        checked = sharedAgentEnabled,
                        onCheckedChange = {
                            sharedAgentEnabled = it
                            wsDirty = true
                        },
                        modifier = Modifier.testTag("ai_shared_agent_switch")
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!sharedKeyCheck.isBlank && !sharedKeyCheck.isValid) {
                                viewModel.showMessage(sharedKeyCheck.message)
                                return@Button
                            }
                            viewModel.saveSharedAiConfig(
                                sharedApiKey = sharedKeyInput,
                                defaultModel = sharedModelInput,
                                workspaceKeyEnabled = workspaceKeyEnabled,
                                aiAgentEnabled = sharedAgentEnabled
                            )
                            wsDirty = false
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_save_shared_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                    ) {
                        Text("Save Workspace Config", color = Color.White)
                    }
                    val canTestWs = sharedKeyInput.isNotBlank() && sharedKeyCheck.isValid
                    OutlinedButton(
                        onClick = {
                            viewModel.testWorkspaceAiConnection(sharedKeyInput, sharedModelInput)
                        },
                        enabled = !isWsTesting && canTestWs,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_test_shared_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (canTestWs) t.accentPrimary else t.border)
                    ) {
                        if (isWsTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = t.accentPrimary
                            )
                        } else {
                            Text(
                                "Test Key",
                                color = if (canTestWs) t.accentPrimary else t.textMeta
                            )
                        }
                    }
                }
                if (wsDirty) {
                    TextButton(
                        onClick = {
                            sharedKeyInput = effectiveCloudAdminKey
                            sharedModelInput = cloudDefaultModel
                            workspaceKeyEnabled = cloudWsEnabled
                            sharedAgentEnabled = cloudWsAgentEnabled
                            wsDirty = false
                            viewModel.clearWorkspaceAiTestResult()
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                            .testTag("ai_reset_shared_btn")
                    ) {
                        Text("Reset Unsaved Changes", color = t.textSecondary)
                    }
                }
                if (wsTestResult != null) {
                    val res = wsTestResult!!
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_workspace_test_result"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (res.success) t.successBg else t.dangerBg,
                        border = BorderStroke(1.dp, if (res.success) t.successBorder else t.dangerBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (res.success) {
                                    "Workspace Key Verified (${res.latencyMs} ms)"
                                } else {
                                    "Workspace Key Test Failed"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (res.success) t.successInk else t.dangerInk
                            )
                            Text(res.message, style = MaterialTheme.typography.bodySmall, color = t.textPrimary)
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_non_admin_workspace_status"),
                    shape = RoundedCornerShape(8.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Workspace Default Model: $cloudDefaultModel",
                            style = MonoCodeStyle,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Agent Tooling: ${if (cloudWsAgentEnabled) "Enabled" else "Disabled by Admin"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                        Text(
                            text = "Shared key value is restricted to Workspace Admins. Use Built-in Firebase AI Logic (zero setup) or add your own Personal Key above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textMeta
                        )
                    }
                }
            }
        }

        // 3. GVPL DOST PERSONALITY, LANGUAGE & VOICE TEST CARD
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GvplDostEmblem(
                    size = 34.dp,
                    mood = if (ttsSpeaking) DostMascotMood.THINKING else DostMascotMood.WITTY
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "GVPL Dost Personality, Language & Voice",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    Text(
                        "Customize tone, strictness, output language, and voice across Android and Copilot screens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Conversation Style", style = MaterialTheme.typography.labelMedium, color = t.textPrimary)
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
                        color = if (selected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_vibe_${vibe.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = vibe.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) t.accentPrimary else t.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Humor & Strictness Level", style = MaterialTheme.typography.labelMedium, color = t.textPrimary)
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
                        color = if (selected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_humor_${level.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = level.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) t.accentPrimary else t.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Default AI Output Language", style = MaterialTheme.typography.labelMedium, color = t.textPrimary)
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
                        color = if (selected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_lang_${lang.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = lang.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) t.accentPrimary else t.textPrimary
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
                    Text(
                        "Auto-Speak GVPL Dost Replies (Voice TTS)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        "Automatically read new AI insights aloud in Screen Copilot",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                Switch(
                    checked = settings.autoSpeak,
                    onCheckedChange = { viewModel.saveDostPreferences(autoSpeak = it) },
                    modifier = Modifier.testTag("ai_setting_auto_speak_switch")
                )
            }

            Spacer(Modifier.height(10.dp))
            Text("Voice Playback Speed (TTS)", style = MaterialTheme.typography.labelMedium, color = t.textPrimary)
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
                        color = if (selected) t.accentContainer else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_setting_tts_speed_${spd}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${spd}x",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) t.accentPrimary else t.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { playVoiceSample() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ai_test_voice_btn"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (ttsSpeaking) t.dangerInk else t.accentPrimary)
            ) {
                Icon(
                    imageVector = if (ttsSpeaking) GvplIcons.StopSquare else GvplIcons.SpeakerAudio,
                    contentDescription = if (ttsSpeaking) "Stop voice preview" else "Test voice readout",
                    tint = if (ttsSpeaking) t.dangerInk else t.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (ttsSpeaking) {
                        "Stop Voice Preview"
                    } else {
                        "Test Voice (${settings.aiLanguage.label} at ${settings.ttsSpeed}x)"
                    },
                    color = if (ttsSpeaking) t.dangerInk else t.accentPrimary
                )
            }
            if (!ttsStatusNote.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ttsStatusNote.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk
                )
            }
        }

        // 4. LEGACY COMPATIBILITY SWITCHBOARD (Full parity with Desktop Web)
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Legacy Compatibility Modes",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    Text(
                        "Older behaviors are kept safely disabled by default. Admins can toggle them if needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = if (session.isAdmin) "ADMIN EDIT" else "READ ONLY",
                    tone = if (session.isAdmin) BadgeTone.INFO else BadgeTone.NEUTRAL
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AiSettingsEngine.LEGACY_FLAG_DESCRIPTIONS.forEach { flag ->
                    val checked = AiSettingsEngine.isLegacyFlagEnabled(flagsDraft, flag.key)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = session.isAdmin) {
                                flagsDraft = AiSettingsEngine.setLegacyFlag(flagsDraft, flag.key, !checked)
                                flagsDirty = true
                            }
                            .testTag("ai_legacy_flag_${flag.key}"),
                        shape = RoundedCornerShape(8.dp),
                        color = t.headerSurface,
                        border = BorderStroke(1.dp, if (checked) t.warningBorder else t.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = flag.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textPrimary
                                )
                                Text(
                                    text = flag.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            Switch(
                                checked = checked,
                                enabled = session.isAdmin,
                                onCheckedChange = { next ->
                                    flagsDraft = AiSettingsEngine.setLegacyFlag(flagsDraft, flag.key, next)
                                    flagsDirty = true
                                }
                            )
                        }
                    }
                }
            }
            if (session.isAdmin) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.saveLegacyFlags(flagsDraft)
                            flagsDirty = false
                        },
                        enabled = flagsDirty,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_save_legacy_flags_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                    ) {
                        Text("Save Legacy Flags", color = Color.White)
                    }
                    if (flagsDirty) {
                        OutlinedButton(
                            onClick = {
                                flagsDraft = legacyFlags
                                flagsDirty = false
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Text("Reset", color = t.textSecondary)
                        }
                    }
                }
            }
        }

        // 5. TRAIN MY AI SUMMARY CARD
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            val activeRuleCount = learningRules.count { it.enabled && it.recordType == "RULE" }
            val helpfulCount = learningRules.count { it.recordType == "FEEDBACK" && it.helpfulCount > 0L }
            val correctionCount = learningRules.count { it.recordType == "FEEDBACK" && it.unhelpfulCount > 0L }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Train My AI — Knowledge Memory",
                        style = MaterialTheme.typography.titleMedium,
                        color = t.textPrimary
                    )
                    Text(
                        "Teach GVPL Dost custom company SOPs, valve grades, IBR check rules, review feedback logs, and export/import JSON backups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(label = "$activeRuleCount ACTIVE", tone = BadgeTone.INFO)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Active Rules: $activeRuleCount | Helpful Signals: $helpfulCount | Corrections: $correctionCount",
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { showTrainAiDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_train_ai_from_settings_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(GvplIcons.TrainCap, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Train My AI Panel", color = Color.White)
            }
        }

        // 6. QUICK ACTIONS CARD
        GvplCard(contentPadding = PaddingValues(16.dp)) {
            Text("GVPL Operational Assistant", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "Analyze live Firestore PRCs, MRP shortages, pending jobwork challans, QC/NDT rejection rates, propose 1-tap actions, and run ERP Auto-Fix.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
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
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Icon(GvplIcons.AiAssistant, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Assistant", color = Color.White)
                }
                OutlinedButton(
                    onClick = { viewModel.openAutoFixDialog() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_autofix_from_ai_settings_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Icon(GvplIcons.WrenchMaintenance, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Run Auto-Fix", color = t.accentPrimary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showTrainAiDialog) {
        TrainMyAiDialog(
            viewModel = viewModel,
            onDismiss = { showTrainAiDialog = false }
        )
    }
}
