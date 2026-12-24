package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.data.AiProviderSettings
import com.example.data.NvidiaConnectionTestResult
import com.example.data.NvidiaErrorCode
import com.example.data.NvidiaProviderConfig
import com.example.data.WizardProviderId
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun AiProviderSettingsCard(
    savedSettings: AiProviderSettings,
    testResult: NvidiaConnectionTestResult?,
    isTesting: Boolean,
    onSwitchProvider: (AiProviderId) -> Unit,
    onSaveSettings: (AiProviderSettings) -> Unit,
    onTestConnection: (NvidiaProviderConfig) -> Unit,
    onClearTestResult: () -> Unit,
    modifier: Modifier = Modifier,
    userEmail: String = "",
    onApplyGeminiWizard: ((apiKey: String, model: String) -> Unit)? = null,
    onApplyNvidiaWizard: ((apiKey: String, modelId: String) -> Unit)? = null,
    onApplyOpenRouterWizard: ((apiKey: String, modelId: String) -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    var draftActiveProvider by remember(savedSettings.activeProvider) {
        mutableStateOf(savedSettings.activeProvider)
    }
    var draftNvidia by remember { mutableStateOf(savedSettings.nvidia) }
    var draftOpenRouter by remember { mutableStateOf(savedSettings.openRouter) }
    var nvTempText by remember { mutableStateOf(savedSettings.nvidia.temperature.toString()) }
    var nvTopPText by remember { mutableStateOf(savedSettings.nvidia.topP.toString()) }
    var nvMaxTokText by remember { mutableStateOf(savedSettings.nvidia.maxTokens.toString()) }
    var orTempText by remember { mutableStateOf(savedSettings.openRouter.temperature.toString()) }
    var orTopPText by remember { mutableStateOf(savedSettings.openRouter.topP.toString()) }
    var orMaxTokText by remember { mutableStateOf(savedSettings.openRouter.maxTokens.toString()) }
    var dirty by remember { mutableStateOf(false) }

    var showKey by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var showWizardDialog by remember { mutableStateOf(false) }
    var wizardInitialProvider by remember { mutableStateOf<WizardProviderId?>(null) }

    LaunchedEffect(savedSettings) {
        if (!dirty) {
            draftNvidia = savedSettings.nvidia
            draftOpenRouter = savedSettings.openRouter
            nvTempText = savedSettings.nvidia.temperature.toString()
            nvTopPText = savedSettings.nvidia.topP.toString()
            nvMaxTokText = savedSettings.nvidia.maxTokens.toString()
            orTempText = savedSettings.openRouter.temperature.toString()
            orTopPText = savedSettings.openRouter.topP.toString()
            orMaxTokText = savedSettings.openRouter.maxTokens.toString()
        }
    }

    val isNvidiaSelected = draftActiveProvider == AiProviderId.NVIDIA_NEMOTRON
    val isOpenRouterSelected = draftActiveProvider == AiProviderId.OPENROUTER
    val isCompatSelected = isNvidiaSelected || isOpenRouterSelected
    val activeDraft = if (isOpenRouterSelected) draftOpenRouter else draftNvidia
    val savedActiveConfig = if (isOpenRouterSelected) savedSettings.openRouter else savedSettings.nvidia
    val defaultBaseUrl = if (isOpenRouterSelected) AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL else AiProviderEngine.DEFAULT_BASE_URL

    fun updateActiveDraft(transform: (NvidiaProviderConfig) -> NvidiaProviderConfig) {
        if (isOpenRouterSelected) {
            draftOpenRouter = transform(draftOpenRouter)
        } else {
            draftNvidia = transform(draftNvidia)
        }
        dirty = true
        onClearTestResult()
    }

    val temperatureInput = if (isOpenRouterSelected) orTempText else nvTempText
    val topPInput = if (isOpenRouterSelected) orTopPText else nvTopPText
    val maxTokensInput = if (isOpenRouterSelected) orMaxTokText else nvMaxTokText

    val draftConfig = activeDraft.copy(
        baseUrl = activeDraft.baseUrl.trim().ifBlank { defaultBaseUrl },
        apiKey = activeDraft.apiKey.trim(),
        customModelId = activeDraft.customModelId.trim(),
        temperature = temperatureInput.toFloatOrNull() ?: activeDraft.temperature,
        topP = topPInput.toFloatOrNull() ?: activeDraft.topP,
        maxTokens = maxTokensInput.toIntOrNull() ?: activeDraft.maxTokens
    )
    val validation = remember(draftConfig) { AiProviderEngine.validateConfig(draftConfig) }
    val effectiveModelId = AiProviderEngine.resolveModelId(draftConfig)

    val presets = if (isOpenRouterSelected) AiProviderEngine.OPENROUTER_MODEL_PRESETS else AiProviderEngine.MODEL_PRESETS
    val modelDropdownOptions = remember(isOpenRouterSelected) {
        presets.map { "${it.label} — ${it.description}" } + "Custom Editable Model ID"
    }
    val modelKeys = remember(isOpenRouterSelected) {
        presets.map { it.id } + AiProviderEngine.CUSTOM_MODEL_KEY
    }
    val selectedModelLabel = remember(activeDraft.modelSelection, isOpenRouterSelected) {
        val idx = modelKeys.indexOf(activeDraft.modelSelection).coerceAtLeast(0)
        modelDropdownOptions[idx]
    }
    val showNvidia404Recovery = isNvidiaSelected &&
        testResult != null &&
        !testResult.ok &&
        (testResult.errorCode == NvidiaErrorCode.MODEL_NOT_ENABLED_404 || testResult.statusCode == 404)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = t.accentPrimary,
        unfocusedBorderColor = t.border,
        focusedTextColor = t.textPrimary,
        unfocusedTextColor = t.textPrimary,
        focusedLabelColor = t.accentPrimary,
        unfocusedLabelColor = t.textSecondary
    )

    GvplCard(
        modifier = modifier.testTag("ai_provider_settings_card"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "AI Provider & Model Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = t.textPrimary
                    )
                    Text(
                        text = "Switch instantly between Existing Default AI, NVIDIA Nemotron, and OpenRouter (Free Ultra 550B) without losing your session or ERP data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = when (savedSettings.activeProvider) {
                        AiProviderId.NVIDIA_NEMOTRON -> "NVIDIA"
                        AiProviderId.OPENROUTER -> "OPENROUTER"
                        AiProviderId.DEFAULT -> "DEFAULT"
                    },
                    tone = when (savedSettings.activeProvider) {
                        AiProviderId.NVIDIA_NEMOTRON -> BadgeTone.SUCCESS
                        AiProviderId.OPENROUTER -> BadgeTone.INFO
                        AiProviderId.DEFAULT -> BadgeTone.INFO
                    }
                )
            }

            Button(
                onClick = {
                    wizardInitialProvider = null
                    showWizardDialog = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_quick_api_wizard_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(
                    imageVector = GvplIcons.NpdSpark,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Quick API Setup Wizard (Gemini / NVIDIA / OpenRouter)")
            }

            // Provider Radio Card: Default AI
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("provider_card_default")
                    .clickable {
                        draftActiveProvider = AiProviderId.DEFAULT
                        onClearTestResult()
                        onSwitchProvider(AiProviderId.DEFAULT)
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (!isCompatSelected) t.accentContainer else t.pageBackground,
                border = BorderStroke(
                    width = if (!isCompatSelected) 1.5.dp else 1.dp,
                    color = if (!isCompatSelected) t.accentPrimary else t.border
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !isCompatSelected,
                        onClick = {
                            draftActiveProvider = AiProviderId.DEFAULT
                            onClearTestResult()
                            onSwitchProvider(AiProviderId.DEFAULT)
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = t.accentPrimary)
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Existing Default AI",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Current ERP AI (Default, 100% preserved, vision enabled)",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "DEFAULT", tone = BadgeTone.INFO)
                }
            }

            // Provider Radio Card: NVIDIA Nemotron
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("provider_card_nvidia")
                    .clickable {
                        draftActiveProvider = AiProviderId.NVIDIA_NEMOTRON
                        onClearTestResult()
                        onSwitchProvider(AiProviderId.NVIDIA_NEMOTRON)
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (isNvidiaSelected) t.successBg else t.pageBackground,
                border = BorderStroke(
                    width = if (isNvidiaSelected) 1.5.dp else 1.dp,
                    color = if (isNvidiaSelected) t.successInk else t.border
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isNvidiaSelected,
                        onClick = {
                            draftActiveProvider = AiProviderId.NVIDIA_NEMOTRON
                            onClearTestResult()
                            onSwitchProvider(AiProviderId.NVIDIA_NEMOTRON)
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = t.successInk)
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "NVIDIA Nemotron",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Direct NVIDIA NIM (default: Super VL 120B) with reasoning display",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "OPENAI API", tone = BadgeTone.SUCCESS)
                }
            }

            // Provider Radio Card: OpenRouter Free (Ultra 550B)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("provider_card_openrouter")
                    .clickable {
                        draftActiveProvider = AiProviderId.OPENROUTER
                        onClearTestResult()
                        onSwitchProvider(AiProviderId.OPENROUTER)
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (isOpenRouterSelected) t.infoBg else t.pageBackground,
                border = BorderStroke(
                    width = if (isOpenRouterSelected) 1.5.dp else 1.dp,
                    color = if (isOpenRouterSelected) t.infoInk else t.border
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isOpenRouterSelected,
                        onClick = {
                            draftActiveProvider = AiProviderId.OPENROUTER
                            onClearTestResult()
                            onSwitchProvider(AiProviderId.OPENROUTER)
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = t.infoInk)
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "OpenRouter Free (Ultra 550B)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Free Nemotron 3 Ultra 550B with separate saved key slot",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "FREE ULTRA", tone = BadgeTone.INFO)
                }
            }

            AnimatedVisibility(
                visible = isCompatSelected,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = t.headerSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.ShieldLock,
                                contentDescription = null,
                                tint = if (isOpenRouterSelected) t.infoInk else t.successInk,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isOpenRouterSelected) {
                                    "Stored in its own device-local slot (never overwrites NVIDIA/Gemini keys)."
                                } else {
                                    "API key is stored only on this device (never synced to cloud)."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary
                            )
                        }

                        // Base URL
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(
                                value = activeDraft.baseUrl,
                                onValueChange = { nextUrl -> updateActiveDraft { it.copy(baseUrl = nextUrl) } },
                                label = { Text("Base URL") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nvidia_base_url_input"),
                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                colors = fieldColors
                            )
                            if (activeDraft.baseUrl.trim() != defaultBaseUrl) {
                                TextButton(
                                    onClick = { updateActiveDraft { it.copy(baseUrl = defaultBaseUrl) } },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Reset Default Base URL")
                                }
                            }
                        }

                        // API Key
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(
                                value = activeDraft.apiKey,
                                onValueChange = { nextKey -> updateActiveDraft { it.copy(apiKey = nextKey) } },
                                label = { Text(if (isOpenRouterSelected) "OpenRouter API Key" else "NVIDIA API Key") },
                                placeholder = { Text(if (isOpenRouterSelected) "sk-or-v1-..." else "nvapi-...") },
                                singleLine = true,
                                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    TextButton(
                                        onClick = { showKey = !showKey },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("nvidia_toggle_key_btn")
                                    ) {
                                        Text(if (showKey) "Hide" else "Show")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nvidia_api_key_input"),
                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                colors = fieldColors
                            )
                            Text(
                                text = "Saved key: ${AiProviderEngine.maskKey(savedActiveConfig.apiKey)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )
                        }

                        // Model Preset Dropdown
                        ErpDropdownField(
                            label = "Model Preset",
                            selectedValue = selectedModelLabel,
                            options = modelDropdownOptions,
                            onSelect = { label ->
                                val idx = modelDropdownOptions.indexOf(label).coerceAtLeast(0)
                                updateActiveDraft { it.copy(modelSelection = modelKeys[idx]) }
                            },
                            modifier = Modifier.testTag("nvidia_model_preset_dropdown")
                        )

                        if (activeDraft.modelSelection == AiProviderEngine.CUSTOM_MODEL_KEY) {
                            OutlinedTextField(
                                value = activeDraft.customModelId,
                                onValueChange = { nextId -> updateActiveDraft { it.copy(customModelId = nextId) } },
                                label = { Text("Custom Editable Model ID") },
                                placeholder = {
                                    Text(
                                        if (isOpenRouterSelected) "nvidia/nemotron-3-ultra-550b-a55b:free"
                                        else "nvidia/nemotron-3.5-super-vl-120b-a12b"
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nvidia_custom_model_input"),
                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                colors = fieldColors
                            )
                        }

                        Text(
                            text = "Active Model ID: ${effectiveModelId.ifBlank { "(enter custom ID)" }}",
                            style = MonoCodeStyle.copy(color = t.textMeta)
                        )

                        // Collapsible Advanced Controls
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { advancedExpanded = !advancedExpanded }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Advanced Model Controls",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = "T=${draftConfig.temperature} | TopP=${draftConfig.topP} | Max=${draftConfig.maxTokens}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textMeta
                                        )
                                    }
                                    Icon(
                                        imageVector = GvplIcons.ChevronRight,
                                        contentDescription = if (advancedExpanded) "Collapse advanced controls" else "Expand advanced controls",
                                        tint = t.textMeta,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .rotate(if (advancedExpanded) 270f else 90f)
                                    )
                                }

                                AnimatedVisibility(
                                    visible = advancedExpanded,
                                    enter = expandVertically(),
                                    exit = shrinkVertically()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        HorizontalDivider(color = t.border)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = temperatureInput,
                                                onValueChange = { v ->
                                                    if (isOpenRouterSelected) orTempText = v else nvTempText = v
                                                    dirty = true
                                                },
                                                label = { Text("Temp") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f),
                                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                                colors = fieldColors
                                            )
                                            OutlinedTextField(
                                                value = topPInput,
                                                onValueChange = { v ->
                                                    if (isOpenRouterSelected) orTopPText = v else nvTopPText = v
                                                    dirty = true
                                                },
                                                label = { Text("Top P") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f),
                                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                                colors = fieldColors
                                            )
                                            OutlinedTextField(
                                                value = maxTokensInput,
                                                onValueChange = { v ->
                                                    if (isOpenRouterSelected) orMaxTokText = v else nvMaxTokText = v
                                                    dirty = true
                                                },
                                                label = { Text("Max Tok") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f),
                                                textStyle = MonoCodeStyle.copy(color = t.textPrimary),
                                                colors = fieldColors
                                            )
                                        }

                                        ProviderToggleRow(
                                            title = "Enable Thinking",
                                            subtitle = if (isOpenRouterSelected) {
                                                "NVIDIA endpoints only (omitted on OpenRouter)"
                                            } else {
                                                "Requests reasoning tokens on NVIDIA endpoints"
                                            },
                                            checked = activeDraft.enableThinking,
                                            onCheckedChange = { checked -> updateActiveDraft { it.copy(enableThinking = checked) } }
                                        )
                                        ProviderToggleRow(
                                            title = "Show Thinking Process in UI",
                                            subtitle = "Displays collapsible Thought Process block above answers",
                                            checked = activeDraft.showThinkingProcess,
                                            onCheckedChange = { checked -> updateActiveDraft { it.copy(showThinkingProcess = checked) } }
                                        )
                                        ProviderToggleRow(
                                            title = "Auto-Fallback to Default AI",
                                            subtitle = "Safely falls back on error or when image needs vision",
                                            checked = activeDraft.autoFallbackToDefault,
                                            onCheckedChange = { checked -> updateActiveDraft { it.copy(autoFallbackToDefault = checked) } }
                                        )
                                    }
                                }
                            }
                        }

                        if (validation.warnings.isNotEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = t.warningBg,
                                border = BorderStroke(1.dp, t.warningBorder)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    validation.warnings.forEach { warn ->
                                        Text(
                                            text = warn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.warningInk
                                        )
                                    }
                                }
                            }
                        }

                        if (testResult != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nvidia_test_result"),
                                shape = RoundedCornerShape(8.dp),
                                color = if (testResult.ok) t.successBg else t.dangerBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (testResult.ok) t.successBorder else t.dangerBorder
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = if (testResult.ok) GvplIcons.Check else GvplIcons.AlertTriangle,
                                            contentDescription = null,
                                            tint = if (testResult.ok) t.successInk else t.dangerInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (testResult.ok) "Connection Successful" else "Connection Failed",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (testResult.ok) t.successInk else t.dangerInk
                                            )
                                            Text(
                                                text = testResult.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (testResult.ok) t.successInk else t.dangerInk
                                            )
                                        }
                                    }
                                    if (showNvidia404Recovery) {
                                        HorizontalDivider(color = t.dangerBorder)
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = {
                                                    val switched = draftConfig.copy(
                                                        modelSelection = AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID,
                                                        customModelId = ""
                                                    )
                                                    draftNvidia = switched
                                                    onSaveSettings(
                                                        AiProviderSettings(
                                                            activeProvider = AiProviderId.NVIDIA_NEMOTRON,
                                                            nvidia = switched,
                                                            openRouter = draftOpenRouter
                                                        )
                                                    )
                                                    dirty = false
                                                    onTestConnection(switched)
                                                },
                                                enabled = !isTesting,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("recover_switch_super_btn"),
                                                shape = RoundedCornerShape(8.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                                            ) {
                                                Text("Switch to Nemotron 3.5 Super")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    wizardInitialProvider = WizardProviderId.OPENROUTER
                                                    showWizardDialog = true
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("recover_openrouter_btn"),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, t.infoInk)
                                            ) {
                                                Text("Set up OpenRouter Free Ultra", color = t.infoInk)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onTestConnection(draftConfig) },
                                enabled = !isTesting,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("nvidia_test_connection_btn"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (isOpenRouterSelected) t.infoInk else t.successInk)
                            ) {
                                val accentColor = if (isOpenRouterSelected) t.infoInk else t.successInk
                                if (isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = accentColor
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Testing...", color = accentColor)
                                } else {
                                    Text("Test Connection", color = accentColor)
                                }
                            }
                            Button(
                                onClick = {
                                    val nextSettings = if (isOpenRouterSelected) {
                                        AiProviderSettings(
                                            activeProvider = draftActiveProvider,
                                            nvidia = draftNvidia,
                                            openRouter = draftConfig
                                        )
                                    } else {
                                        AiProviderSettings(
                                            activeProvider = draftActiveProvider,
                                            nvidia = draftConfig,
                                            openRouter = draftOpenRouter
                                        )
                                    }
                                    onSaveSettings(nextSettings)
                                    dirty = false
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("nvidia_save_settings_btn"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isOpenRouterSelected) t.infoInk else t.successInk
                                )
                            ) {
                                Text("Save Settings")
                            }
                        }
                    }
                }
            }
            if (showWizardDialog) {
                QuickApiSetupWizardDialog(
                    userEmail = userEmail,
                    nvidiaBaseConfig = savedSettings.nvidia,
                    openRouterBaseConfig = savedSettings.openRouter,
                    initialProvider = wizardInitialProvider,
                    onDismiss = {
                        showWizardDialog = false
                        wizardInitialProvider = null
                    },
                    onApplyGemini = { apiKey, model ->
                        draftActiveProvider = AiProviderId.DEFAULT
                        dirty = false
                        onClearTestResult()
                        if (onApplyGeminiWizard != null) {
                            onApplyGeminiWizard(apiKey, model)
                        } else {
                            onSwitchProvider(AiProviderId.DEFAULT)
                        }
                    },
                    onApplyNvidia = { apiKey, modelId ->
                        draftActiveProvider = AiProviderId.NVIDIA_NEMOTRON
                        dirty = false
                        onClearTestResult()
                        if (onApplyNvidiaWizard != null) {
                            onApplyNvidiaWizard(apiKey, modelId)
                        } else {
                            val isPreset = AiProviderEngine.MODEL_PRESETS.any { it.id == modelId }
                            onSaveSettings(
                                savedSettings.copy(
                                    activeProvider = AiProviderId.NVIDIA_NEMOTRON,
                                    nvidia = savedSettings.nvidia.copy(
                                        apiKey = apiKey,
                                        modelSelection = if (isPreset) modelId else AiProviderEngine.CUSTOM_MODEL_KEY,
                                        customModelId = if (isPreset) savedSettings.nvidia.customModelId else modelId,
                                        autoFallbackToDefault = true
                                    )
                                )
                            )
                        }
                    },
                    onApplyOpenRouter = { apiKey, modelId ->
                        draftActiveProvider = AiProviderId.OPENROUTER
                        dirty = false
                        onClearTestResult()
                        if (onApplyOpenRouterWizard != null) {
                            onApplyOpenRouterWizard(apiKey, modelId)
                        } else {
                            val isPreset = AiProviderEngine.OPENROUTER_MODEL_PRESETS.any { it.id == modelId }
                            onSaveSettings(
                                savedSettings.copy(
                                    activeProvider = AiProviderId.OPENROUTER,
                                    openRouter = savedSettings.openRouter.copy(
                                        baseUrl = savedSettings.openRouter.baseUrl.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL },
                                        apiKey = apiKey,
                                        modelSelection = if (isPreset) modelId else AiProviderEngine.CUSTOM_MODEL_KEY,
                                        customModelId = if (isPreset) savedSettings.openRouter.customModelId else modelId,
                                        autoFallbackToDefault = true
                                    )
                                )
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ProviderToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(t.pageBackground, RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = t.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
