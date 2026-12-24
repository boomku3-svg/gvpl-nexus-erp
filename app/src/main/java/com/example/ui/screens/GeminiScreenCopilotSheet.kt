package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AgentAction
import com.example.data.AiActionExecutionOutcome
import com.example.data.AiActionExecutor
import com.example.data.AiHumorLevel
import com.example.data.AiKnowledgeCatalog
import com.example.data.AiPersonaVibe
import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.ui.components.AiProviderQuickBadge
import com.example.ui.components.CollapsibleThinkingBlock
import com.example.data.ErpDestination
import com.example.data.ErpRemarkDomain
import com.example.data.OfflineErpBrain
import com.example.data.ScreenCopilotLanguage
import com.example.data.ScreenCopilotMessage
import com.example.services.AiReportBlock
import com.example.services.PrintAndExportService
import com.example.services.ScreenReportExporter
import com.example.ui.components.AiActionPreviewCard
import com.example.ui.components.AiCommandPickerSheet
import com.example.ui.components.DostMascotMood
import com.example.ui.components.GvplDostEmblem
import com.example.ui.components.MarkdownChatText
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.util.Locale

private enum class TtsPlaybackState { IDLE, SPEAKING, PAUSED }

private fun splitSpeechChunks(rawText: String): List<String> {
    val clean = rawText
        .replace(Regex("[#*|`_>\\-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(2800)
    if (clean.isBlank()) return emptyList()
    val sentences = clean.split(Regex("(?<=[.!?।])\\s+"))
    val out = mutableListOf<String>()
    val buf = StringBuilder()
    for (s in sentences) {
        val part = s.trim()
        if (part.isEmpty()) continue
        if (buf.length + part.length + 1 <= 260) {
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(part)
        } else {
            if (buf.isNotEmpty()) {
                out.add(buf.toString())
                buf.clear()
            }
            if (part.length <= 260) {
                buf.append(part)
            } else {
                part.chunked(260).forEach { out.add(it) }
            }
        }
    }
    if (buf.isNotEmpty()) out.add(buf.toString())
    return out.take(14)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiScreenCopilotSheet(
    viewModel: ErpViewModel,
    isPcLayout: Boolean,
    onOpenAiSettings: () -> Unit,
    onOpenQrLookup: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    if (isPcLayout) {
        Row(
            modifier = Modifier
                .width(440.dp)
                .fillMaxHeight()
                .background(t.cardSurface)
        ) {
            VerticalDivider(color = t.border)
            GeminiScreenCopilotContent(
                viewModel = viewModel,
                onOpenAiSettings = onOpenAiSettings,
                onOpenQrLookup = onOpenQrLookup,
                onDismiss = onDismiss,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = t.cardSurface,
            dragHandle = null
        ) {
            GeminiScreenCopilotContent(
                viewModel = viewModel,
                onOpenAiSettings = onOpenAiSettings,
                onOpenQrLookup = onOpenQrLookup,
                onDismiss = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .navigationBarsPadding()
                    .imePadding()
            )
        }
    }
}

@Composable
private fun GeminiScreenCopilotContent(
    viewModel: ErpViewModel,
    onOpenAiSettings: () -> Unit,
    onOpenQrLookup: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val t = LocalGvplTheme.current

    val session by viewModel.session.collectAsStateWithLifecycle()
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val messages by viewModel.screenCopilotMessages.collectAsStateWithLifecycle()
    val isGenerating by viewModel.screenCopilotGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.screenCopilotStreamingText.collectAsStateWithLifecycle()
    val streamingReasoning by viewModel.screenCopilotStreamingReasoning.collectAsStateWithLifecycle()
    val aiProviderSettings by viewModel.aiProviderSettings.collectAsStateWithLifecycle()
    val languageMode by viewModel.screenCopilotLanguage.collectAsStateWithLifecycle()
    val lastAnalyzedKey by viewModel.lastAnalyzedScreenKey.collectAsStateWithLifecycle()
    val resolvedCreds by viewModel.effectiveAiCredentials.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val pendingPrompt by viewModel.pendingCopilotPrompt.collectAsStateWithLifecycle()
    val pendingVoiceReadout by viewModel.pendingVoiceReadout.collectAsStateWithLifecycle()
    val learningRules by viewModel.aiLearningRules.collectAsStateWithLifecycle()

    val snapshot = remember(activeDestination, selectedFy, messages.size, isGenerating) {
        viewModel.currentScreenContextSnapshot()
    }
    val canWrite = AiActionExecutor.canUserWrite(session)

    var inputPrompt by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showCommandPicker by remember { mutableStateOf(false) }
    var showTrainAiDialog by remember { mutableStateOf(false) }
    var teachDraft by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var isVoiceListening by remember { mutableStateOf(false) }

    var ttsPlaybackState by remember { mutableStateOf(TtsPlaybackState.IDLE) }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsChunks by remember { mutableStateOf<List<String>>(emptyList()) }
    var ttsChunkIndex by remember { mutableIntStateOf(0) }
    var ttsReady by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun resolveSpeechLocale(text: String): Locale = when (languageMode) {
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

    fun speakChunkAt(msgId: String, chunks: List<String>, index: Int) {
        if (!ttsReady || index !in chunks.indices) {
            ttsPlaybackState = TtsPlaybackState.IDLE
            speakingMessageId = null
            ttsChunkIndex = 0
            return
        }
        val chunk = chunks[index]
        val targetLocale = resolveSpeechLocale(chunk)
        val langResult = tts.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallbackRes = tts.setLanguage(Locale("en", "IN"))
            if (fallbackRes == TextToSpeech.LANG_MISSING_DATA || fallbackRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.language = Locale.US
            }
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
                    val idPart = parts?.getOrNull(0)
                    val idxPart = parts?.getOrNull(1)?.toIntOrNull()
                    if (ttsPlaybackState == TtsPlaybackState.SPEAKING &&
                        idPart == speakingMessageId &&
                        idxPart == ttsChunkIndex
                    ) {
                        val nextIdx = ttsChunkIndex + 1
                        if (nextIdx < ttsChunks.size && speakingMessageId != null) {
                            ttsChunkIndex = nextIdx
                            speakChunkAt(speakingMessageId!!, ttsChunks, nextIdx)
                        } else {
                            ttsPlaybackState = TtsPlaybackState.IDLE
                            speakingMessageId = null
                            ttsChunkIndex = 0
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    ttsPlaybackState = TtsPlaybackState.IDLE
                    speakingMessageId = null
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
        ttsPlaybackState = TtsPlaybackState.IDLE
        speakingMessageId = null
        ttsChunks = emptyList()
        ttsChunkIndex = 0
    }

    fun pauseSpeaking() {
        runCatching { tts.stop() }
        ttsPlaybackState = TtsPlaybackState.PAUSED
    }

    fun resumeSpeaking() {
        val id = speakingMessageId ?: return
        if (ttsChunks.isEmpty()) return
        ttsPlaybackState = TtsPlaybackState.SPEAKING
        speakChunkAt(id, ttsChunks, ttsChunkIndex.coerceIn(0, ttsChunks.lastIndex))
    }

    fun speakMessage(msgId: String, rawText: String) {
        if (!ttsReady) {
            viewModel.showMessage("Text-to-Speech initializing...")
            return
        }
        if (speakingMessageId == msgId && ttsPlaybackState == TtsPlaybackState.SPEAKING) {
            pauseSpeaking()
            return
        }
        if (speakingMessageId == msgId && ttsPlaybackState == TtsPlaybackState.PAUSED) {
            resumeSpeaking()
            return
        }
        val chunks = splitSpeechChunks(rawText)
        if (chunks.isEmpty()) return
        tts.stop()
        speakingMessageId = msgId
        ttsChunks = chunks
        ttsChunkIndex = 0
        ttsPlaybackState = TtsPlaybackState.SPEAKING
        speakChunkAt(msgId, chunks, 0)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.onSuccess { bmp ->
                if (bmp != null) {
                    attachedBitmap = bmp
                } else {
                    viewModel.showMessage("Could not decode selected image.")
                }
            }.onFailure {
                viewModel.showMessage("Failed to load image.")
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        isVoiceListening = false
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                inputPrompt = if (inputPrompt.isBlank()) spoken else "${inputPrompt.trim()} $spoken"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (pendingPrompt.isNullOrBlank()) {
            viewModel.analyzeCurrentScreenIfNeeded(force = false)
        }
    }

    LaunchedEffect(pendingPrompt) {
        val next = pendingPrompt
        if (!next.isNullOrBlank()) {
            val consumed = viewModel.consumePendingCopilotPrompt()
            if (!consumed.isNullOrBlank()) {
                viewModel.sendScreenCopilotPrompt(consumed)
            }
        }
    }

    LaunchedEffect(pendingVoiceReadout, ttsReady) {
        val readout = pendingVoiceReadout
        if (readout != null && ttsReady) {
            val consumed = viewModel.consumePendingVoiceReadout()
            if (consumed != null) {
                speakMessage(consumed.first, consumed.second)
            }
        }
    }

    LaunchedEffect(aiSettings.autoSpeak, messages.lastOrNull()?.id) {
        val latest = messages.lastOrNull()
        if (aiSettings.autoSpeak && latest != null && !latest.isUser && !latest.isError && ttsReady && speakingMessageId != latest.id) {
            speakMessage(latest.id, latest.content)
        }
    }

    LaunchedEffect(messages.size, streamingText, isGenerating) {
        val total = messages.size + (if (isGenerating) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val mascotMood = when {
        isVoiceListening -> DostMascotMood.LISTENING
        isGenerating -> DostMascotMood.THINKING
        messages.lastOrNull()?.actions?.isNotEmpty() == true -> DostMascotMood.SUCCESS
        aiSettings.personaVibe == AiPersonaVibe.FUNNY_DOST -> DostMascotMood.WITTY
        else -> DostMascotMood.EXPLAINING
    }

    val slashSuggestions = remember(inputPrompt) {
        if (!inputPrompt.startsWith("/")) emptyList()
        else {
            val q = inputPrompt.trim().lowercase()
            AiKnowledgeCatalog.powerCommands.filter {
                it.slash.lowercase().startsWith(q) || it.title.lowercase().contains(q.removePrefix("/"))
            }.take(5)
        }
    }

    val screenChangedSinceAnalysis =
        lastAnalyzedKey.isNotBlank() && lastAnalyzedKey != snapshot.screenKey && messages.isNotEmpty()

    Column(
        modifier = modifier
            .background(t.cardSurface)
            .testTag("gemini_screen_copilot_sheet")
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.headerSurface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        GvplDostEmblem(size = 26.dp, mood = mascotMood)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "GVPL Dost 3.0",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = t.accentContainer
                        ) {
                            Text(
                                text = "${learningRules.count { it.enabled && it.recordType == "RULE" }} SOP",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                                color = t.accentPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    AiProviderQuickBadge(
                        settings = aiProviderSettings,
                        onSwitchProvider = viewModel::switchAiProvider,
                        onOpenSettings = {
                            stopSpeaking()
                            onDismiss()
                            onOpenAiSettings()
                        },
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Text(
                        text = "${snapshot.screenTitle} • FY $selectedFy",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showTrainAiDialog = true },
                    modifier = Modifier.testTag("gemini_copilot_train_btn")
                ) {
                    Icon(
                        imageVector = GvplIcons.TrainCap,
                        contentDescription = "Train My AI Knowledge Memory",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { viewModel.openExplainDialog() },
                    modifier = Modifier.testTag("gemini_copilot_explain_btn")
                ) {
                    Icon(
                        imageVector = GvplIcons.HelpBook,
                        contentDescription = "Guideline",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { showCommandPicker = true },
                    modifier = Modifier.testTag("gemini_copilot_commands_btn")
                ) {
                    Icon(
                        imageVector = GvplIcons.MoreGrid,
                        contentDescription = "Browse 108 AI Powers",
                        tint = t.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = { viewModel.analyzeCurrentScreenIfNeeded(force = true, attachedBitmap = attachedBitmap) },
                    enabled = !isGenerating,
                    modifier = Modifier.testTag("gemini_copilot_reanalyze_btn")
                ) {
                    Icon(
                        imageVector = GvplIcons.RefreshSync,
                        contentDescription = "Re-Analyze Active Screen",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            stopSpeaking()
                            viewModel.clearScreenCopilotChat()
                        },
                        modifier = Modifier.testTag("gemini_copilot_clear_btn")
                    ) {
                        Icon(
                            imageVector = GvplIcons.TrashDelete,
                            contentDescription = "Clear Copilot Chat",
                            tint = t.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gemini_copilot_close_btn")
                ) {
                    Icon(
                        imageVector = GvplIcons.CloseX,
                        contentDescription = "Close GVPL Dost",
                        tint = t.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Dost Persona, Humor & Language Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.pageBackground)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiPersonaVibe.entries.forEach { vibe ->
                val selected = aiSettings.personaVibe == vibe
                Surface(
                    onClick = { viewModel.saveDostPreferences(personaVibe = vibe) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) t.accentPrimary else t.cardSurface,
                    border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dost_vibe_${vibe.name.lowercase()}")
                ) {
                    Text(
                        text = vibe.shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) Color.White else t.textSecondary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                onClick = {
                    val levels = AiHumorLevel.entries
                    val next = levels[(levels.indexOf(aiSettings.humorLevel) + 1) % levels.size]
                    viewModel.saveDostPreferences(humorLevel = next)
                },
                shape = RoundedCornerShape(6.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("dost_humor_cycle_btn")
            ) {
                Text(
                    text = "Humor: ${aiSettings.humorLevel.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = t.accentPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }

            ScreenCopilotLanguage.entries.forEach { mode ->
                val selected = languageMode == mode
                Surface(
                    onClick = { viewModel.setScreenCopilotLanguage(mode) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) t.accentContainer else t.cardSurface,
                    border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("copilot_lang_${mode.name.lowercase()}")
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) t.accentPrimary else t.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                onClick = { viewModel.saveDostPreferences(autoSpeak = !aiSettings.autoSpeak) },
                shape = RoundedCornerShape(6.dp),
                color = if (aiSettings.autoSpeak) t.successBg else t.cardSurface,
                border = BorderStroke(1.dp, if (aiSettings.autoSpeak) t.successBorder else t.border),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("dost_autospeak_toggle")
            ) {
                Text(
                    text = if (aiSettings.autoSpeak) "Auto-Speak: ON" else "Auto-Speak: OFF",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (aiSettings.autoSpeak) t.successInk else t.textMeta,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
        HorizontalDivider(color = t.border)

        // Screen Anomaly Proactive Coach Banner
        if (snapshot.anomalyTips.isNotEmpty()) {
            val topTip = snapshot.anomalyTips.first()
            Surface(
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = topTip.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.warningInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { if (!isGenerating) viewModel.sendScreenCopilotPrompt(topTip.fixPrompt) },
                        enabled = !isGenerating,
                        colors = ButtonDefaults.buttonColors(containerColor = t.warningInk),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Fix with Dost", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                }
            }
        }

        // Inline Voice Playback Controls Bar (Play / Pause / Stop / Speed)
        if (ttsPlaybackState != TtsPlaybackState.IDLE) {
            Surface(
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = {
                                if (ttsPlaybackState == TtsPlaybackState.SPEAKING) pauseSpeaking() else resumeSpeaking()
                            },
                            modifier = Modifier.testTag("tts_play_pause_btn")
                        ) {
                            Icon(
                                imageVector = if (ttsPlaybackState == TtsPlaybackState.SPEAKING) GvplIcons.PauseBars else GvplIcons.PlayArrow,
                                contentDescription = if (ttsPlaybackState == TtsPlaybackState.SPEAKING) "Pause voice" else "Resume voice",
                                tint = t.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { stopSpeaking() },
                            modifier = Modifier.testTag("tts_stop_btn")
                        ) {
                            Icon(
                                imageVector = GvplIcons.StopSquare,
                                contentDescription = "Stop voice",
                                tint = t.dangerInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (ttsPlaybackState == TtsPlaybackState.SPEAKING) {
                                "Speaking ${ttsChunkIndex + 1}/${ttsChunks.size.coerceAtLeast(1)}"
                            } else {
                                "Paused ${ttsChunkIndex + 1}/${ttsChunks.size.coerceAtLeast(1)}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                    }
                    Surface(
                        onClick = {
                            val opts = OfflineErpBrain.TTS_SPEED_OPTIONS
                            val curIdx = opts.indexOfFirst { kotlin.math.abs(it - aiSettings.ttsSpeed) < 0.05f }.coerceAtLeast(0)
                            val next = opts[(curIdx + 1) % opts.size]
                            viewModel.updateTtsSpeed(next)
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.accentBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tts_speed_cycle_btn")
                    ) {
                        Text(
                            text = "Speed ${aiSettings.ttsSpeed}x",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Screen Switched Banner
        if (screenChangedSinceAnalysis) {
            Surface(
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Switched to ${snapshot.screenTitle}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { viewModel.analyzeCurrentScreenIfNeeded(force = true) },
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Analyze Screen", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                }
            }
        }

        // 1-Click ERP Remark + Voice Suite Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.pageBackground)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Remark + Voice:",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = t.textMeta
            )
            ErpRemarkDomain.entries.forEach { domain ->
                Surface(
                    onClick = {
                        if (!isGenerating) {
                            viewModel.sendScreenCopilotPrompt(
                                prompt = "Generate a crisp, ready-to-save ${domain.label} ERP Remark based on live data on ${snapshot.screenTitle}, and keep it clear for voice readout.",
                                attachedBitmap = attachedBitmap,
                                triggerVoiceOverride = true
                            )
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.accentBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("remark_voice_${domain.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(GvplIcons.SpeakerAudio, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(13.dp))
                        Text(
                            text = domain.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Quick Prompts Row
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.cardSurface),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                count = snapshot.quickPrompts.size,
                key = { idx -> "${idx}_${snapshot.quickPrompts[idx]}" }
            ) { idx ->
                val qp = snapshot.quickPrompts[idx]
                Surface(
                    onClick = { if (!isGenerating) viewModel.sendScreenCopilotPrompt(qp, attachedBitmap) },
                    shape = RoundedCornerShape(16.dp),
                    color = t.pageBackground,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = qp,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = t.accentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Messages & Report Cards
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(t.pageBackground),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && !isGenerating) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GvplDostEmblem(size = 42.dp, mood = DostMascotMood.WITTY)
                            Text(
                                text = "GVPL Dost 3.0 Ready",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "Ask about \"${snapshot.screenTitle}\" in English, Hindi, Hinglish, Gujarati, Marathi, or Tamil, generate voiced ERP Remarks, train SOP memory, or trigger 1-tap actions (zero-downtime Offline ERP Brain always ready).",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.analyzeCurrentScreenIfNeeded(force = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Analyze Screen", color = Color.White)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openExplainDialog() },
                                    border = BorderStroke(1.dp, t.accentPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Guideline (?)", color = t.accentPrimary)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showTrainAiDialog = true },
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Train My AI", color = t.textPrimary)
                                }
                                OutlinedButton(
                                    onClick = { showCommandPicker = true },
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("108 Powers", color = t.textPrimary)
                                }
                            }
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                ScreenCopilotMessageCard(
                    msg = msg,
                    fallbackScreenTitle = snapshot.screenTitle,
                    fallbackModel = resolvedCreds.model,
                    showThinkingProcess = aiProviderSettings.activeCompatConfig().showThinkingProcess,
                    canWrite = canWrite,
                    actionPermissionCheck = { actionType -> AiActionExecutor.canExecuteAction(actionType, session) },
                    isSpeaking = speakingMessageId == msg.id && ttsPlaybackState == TtsPlaybackState.SPEAKING,
                    isPaused = speakingMessageId == msg.id && ttsPlaybackState == TtsPlaybackState.PAUSED,
                    onToggleSpeak = { speakMessage(msg.id, msg.content) },
                    onStopSpeak = { stopSpeaking() },
                    onRetryCloud = { viewModel.retryLastCopilotTurn() },
                    onFeedback = { helpful ->
                        viewModel.recordAiMessageFeedback(
                            messageId = msg.id,
                            isScreenCopilot = true,
                            helpful = helpful,
                            titleHint = msg.screenTitle.ifBlank { snapshot.screenTitle },
                            contentPreview = msg.content
                        )
                    },
                    onTeachAi = {
                        teachDraft = Triple(
                            "Rule for ${msg.screenTitle.ifBlank { snapshot.screenTitle }}",
                            "",
                            activeDestination.name
                        )
                    },
                    onTranslate = { targetLang -> viewModel.translateScreenCopilotMessage(msg.id, targetLang) },
                    onShareTeamChat = { viewModel.shareCopilotInsightToTeamChat(msg.screenTitle.ifBlank { snapshot.screenTitle }, msg.content) },
                    onPrintPdf = {
                        val html = ScreenReportExporter.buildBrandedAiReportHtml(
                            company = company,
                            screenTitle = msg.screenTitle.ifBlank { snapshot.screenTitle },
                            financialYear = selectedFy,
                            modelUsed = msg.modelUsed.ifBlank { resolvedCreds.model },
                            question = msg.questionAsked.ifBlank { null },
                            rawText = msg.content
                        )
                        PrintAndExportService.printHtmlDocument(
                            context = context,
                            jobTitle = "GVPL_Screen_Report_${activeDestination.name}",
                            htmlContent = html
                        )
                    },
                    onExportCsv = {
                        ScreenReportExporter.exportAiReportCsv(
                            context = context,
                            screenTitle = msg.screenTitle.ifBlank { snapshot.screenTitle },
                            rawText = msg.content
                        ).fold(
                            onSuccess = { viewModel.showMessage(it) },
                            onFailure = { viewModel.showMessage("CSV export failed: ${it.localizedMessage}") }
                        )
                    },
                    onCopyText = {
                        clipboard.setText(AnnotatedString(msg.content))
                        viewModel.showMessage("Report copied to clipboard.")
                    },
                    onExecuteAction = { act, editedPayload ->
                        viewModel.executeConfirmedAiAction(
                            action = act,
                            editedPayload = editedPayload,
                            onOpenQrLookup = onOpenQrLookup,
                            onDismissAssistant = onDismiss
                        )
                    },
                    onJumpToRecord = { dest, sub ->
                        viewModel.navigateTo(dest, sub)
                        onDismiss()
                    },
                    onFollowUpClick = { q ->
                        if (!isGenerating) {
                            viewModel.sendScreenCopilotPrompt(q)
                        }
                    }
                )
            }

            if (isGenerating) {
                val activeStream = streamingText
                val activeReasoning = streamingReasoning
                val showStreamCard = !activeStream.isNullOrBlank() ||
                    (aiProviderSettings.activeCompatConfig().showThinkingProcess && !activeReasoning.isNullOrBlank())
                if (showStreamCard) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${snapshot.screenTitle} (${if (aiProviderSettings.isOpenAiCompatActive()) AiProviderEngine.getShortModelLabel(aiProviderSettings.activeCompatConfig()) else resolvedCreds.model})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = t.accentPrimary
                                )
                                if (aiProviderSettings.activeCompatConfig().showThinkingProcess && !activeReasoning.isNullOrBlank()) {
                                    CollapsibleThinkingBlock(
                                        reasoning = activeReasoning,
                                        isStreaming = true,
                                        hasContent = !activeStream.isNullOrBlank()
                                    )
                                }
                                if (!activeStream.isNullOrBlank()) {
                                    FormattedReportBlockList(rawText = activeStream)
                                }
                            }
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GvplDostEmblem(size = 24.dp, mood = DostMascotMood.THINKING)
                            Text(
                                text = if (activeStream.isNullOrBlank()) {
                                    "GVPL Dost ${snapshot.screenTitle} padh raha hai..."
                                } else {
                                    "Soch-vichaar + report taiyaar ho rahi hai..."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = t.border)

        // Bottom Input Composer + Slash Autocomplete + Photo Picker + Voice Mic
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.headerSurface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (slashSuggestions.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.accentBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        slashSuggestions.forEachIndexed { idx, cmd ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${cmd.slash} — ${cmd.title}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.accentPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = cmd.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        inputPrompt = ""
                                        if (!isGenerating) {
                                            viewModel.sendScreenCopilotPrompt(cmd.prompt)
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Run", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                }
                            }
                            if (idx < slashSuggestions.lastIndex) HorizontalDivider(color = t.border)
                        }
                    }
                }
            }

            val previewBmp = attachedBitmap
            if (previewBmp != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Image(
                                bitmap = previewBmp.asImageBitmap(),
                                contentDescription = "Attached photo preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, t.border, RoundedCornerShape(6.dp))
                            )
                            Button(
                                onClick = {
                                    val bmp = attachedBitmap
                                    if (bmp != null && !isGenerating) {
                                        attachedBitmap = null
                                        viewModel.sendScreenCopilotPrompt(
                                            "Is photo / slip / MTC / casting photo ko dhyan se read karo aur saare items, quantities, heat numbers aur vendor nikal kar ek ready-to-save ERP <ACTIONS> Preview Card banao.",
                                            attachedBitmap = bmp
                                        )
                                    }
                                },
                                enabled = !isGenerating,
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Extract Slip -> Action Card", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                            }
                        }
                        IconButton(
                            onClick = { attachedBitmap = null }
                        ) {
                            Icon(GvplIcons.CloseX, contentDescription = "Remove attached image", tint = t.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_copilot_attach_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = GvplIcons.ImagePhoto,
                            contentDescription = "Attach Photo or Slip",
                            tint = t.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageMode.localeTag)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in ${languageMode.label}...")
                        }
                        runCatching {
                            isVoiceListening = true
                            voiceLauncher.launch(intent)
                        }.onFailure {
                            isVoiceListening = false
                            viewModel.showMessage("Voice input service not available on this device.")
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isVoiceListening) t.accentPrimary else t.cardSurface,
                    border = BorderStroke(1.dp, if (isVoiceListening) t.accentPrimary else t.border),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_copilot_voice_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = GvplIcons.MicVoice,
                            contentDescription = "Voice Input to GVPL Dost",
                            tint = if (isVoiceListening) Color.White else t.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = inputPrompt,
                    onValueChange = { inputPrompt = it },
                    placeholder = {
                        Text(
                            text = "Ask, type /command, or say remark bol na he...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    enabled = !isGenerating,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = t.accentPrimary,
                        unfocusedBorderColor = t.border,
                        focusedContainerColor = t.cardSurface,
                        unfocusedContainerColor = t.cardSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_copilot_input")
                )

                if (isGenerating && aiProviderSettings.isOpenAiCompatActive()) {
                    Surface(
                        onClick = { viewModel.stopActiveAiGeneration() },
                        shape = RoundedCornerShape(8.dp),
                        color = t.dangerInk,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_copilot_stop_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = GvplIcons.StopSquare,
                                contentDescription = "Stop AI generation",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = {
                            val txt = inputPrompt.trim()
                            if (txt.isNotEmpty() && !isGenerating) {
                                val bmp = attachedBitmap
                                inputPrompt = ""
                                attachedBitmap = null
                                viewModel.sendScreenCopilotPrompt(txt, attachedBitmap = bmp)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (inputPrompt.isNotBlank() && !isGenerating) t.accentPrimary else t.neutralBg,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_copilot_send_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = t.accentPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = GvplIcons.SendArrow,
                                    contentDescription = "Send Screen Query",
                                    tint = if (inputPrompt.isNotBlank()) Color.White else t.textMeta,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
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
                    viewModel.sendScreenCopilotPrompt(cmd.prompt)
                } else {
                    inputPrompt = cmd.prompt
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

@Composable
private fun ScreenCopilotMessageCard(
    msg: ScreenCopilotMessage,
    fallbackScreenTitle: String,
    fallbackModel: String,
    showThinkingProcess: Boolean = true,
    canWrite: Boolean,
    actionPermissionCheck: (String) -> Pair<Boolean, String> = { true to "" },
    isSpeaking: Boolean,
    isPaused: Boolean,
    onToggleSpeak: () -> Unit,
    onStopSpeak: () -> Unit,
    onRetryCloud: () -> Unit,
    onFeedback: (Boolean) -> Unit,
    onTeachAi: () -> Unit,
    onTranslate: (String) -> Unit,
    onShareTeamChat: () -> Unit,
    onPrintPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onCopyText: () -> Unit,
    onExecuteAction: (AgentAction, Map<String, String>) -> AiActionExecutionOutcome,
    onJumpToRecord: (ErpDestination, String?) -> Unit,
    onFollowUpClick: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    if (msg.isUser) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = t.accentPrimary,
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (msg.thumbnail != null) {
                        Image(
                            bitmap = msg.thumbnail.asImageBitmap(),
                            contentDescription = "Uploaded screenshot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 130.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Text(
                        text = msg.content,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = t.cardSurface,
        border = BorderStroke(1.dp, if (msg.isFallbackOffline) t.warningBorder else t.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = (msg.screenTitle.ifBlank { fallbackScreenTitle }).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = t.textMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                if (msg.isFallbackOffline) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = t.warningBg,
                        border = BorderStroke(1.dp, t.warningBorder)
                    ) {
                        Text(
                            text = "Offline Brain",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                            color = t.warningInk,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Text(
                        text = msg.modelUsed.ifBlank { fallbackModel },
                        style = MonoCodeStyle.copy(fontSize = 10.sp),
                        color = t.successInk
                    )
                }
            }

            if (msg.isFallbackOffline) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.warningBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg.fallbackReason.ifBlank { "Cloud busy — answered from live ERP data" },
                            style = MaterialTheme.typography.labelSmall,
                            color = t.warningInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        TextButton(
                            onClick = onRetryCloud,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Retry Cloud", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                        }
                    }
                }
            }

            if (!msg.isFallbackOffline && msg.fallbackReason.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.warningBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg.fallbackReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = t.warningInk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (showThinkingProcess && msg.reasoningContent.isNotBlank()) {
                CollapsibleThinkingBlock(
                    reasoning = msg.reasoningContent,
                    isStreaming = false,
                    hasContent = msg.content.isNotBlank()
                )
            }

            FormattedReportBlockList(rawText = msg.content)

            if (msg.actions.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    msg.actions.forEach { act ->
                        val (actionAllowed, actionDenyReason) = actionPermissionCheck(act.type)
                        AiActionPreviewCard(
                            action = act,
                            canWrite = canWrite && actionAllowed,
                            denyReason = actionDenyReason.ifBlank { null },
                            onExecute = { edited -> onExecuteAction(act, edited) },
                            onJumpToRecord = onJumpToRecord
                        )
                    }
                }
            }

            if (msg.followUps.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                Text(
                    text = "Next Follow-Ups",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = t.textMeta
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    msg.followUps.forEach { q ->
                        Surface(
                            onClick = { onFollowUpClick(q) },
                            shape = RoundedCornerShape(8.dp),
                            color = t.pageBackground,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = q,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = t.accentPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = t.border)

            // Audio, Translate, Feedback, Teach, Share, Export & Copy Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onToggleSpeak,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (isSpeaking || isPaused) t.accentPrimary else t.border)
                ) {
                    Icon(
                        imageVector = when {
                            isSpeaking -> GvplIcons.PauseBars
                            isPaused -> GvplIcons.PlayArrow
                            else -> GvplIcons.SpeakerAudio
                        },
                        contentDescription = "Voice playback",
                        tint = t.accentPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = when {
                            isSpeaking -> "Pause"
                            isPaused -> "Resume"
                            else -> "Speak"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                }

                if (isSpeaking || isPaused) {
                    OutlinedButton(
                        onClick = onStopSpeak,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.dangerBorder)
                    ) {
                        Icon(GvplIcons.StopSquare, contentDescription = "Stop speaking", tint = t.dangerInk, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.dangerInk)
                    }
                }

                OutlinedButton(
                    onClick = { onFeedback(true) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (msg.feedback == "UP") t.successBorder else t.border)
                ) {
                    Icon(
                        GvplIcons.ThumbUp,
                        contentDescription = "Mark helpful",
                        tint = if (msg.feedback == "UP") t.successInk else t.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                OutlinedButton(
                    onClick = {
                        onFeedback(false)
                        onTeachAi()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (msg.feedback == "DOWN") t.warningBorder else t.border)
                ) {
                    Icon(
                        GvplIcons.ThumbDown,
                        contentDescription = "Mark needs correction",
                        tint = if (msg.feedback == "DOWN") t.warningInk else t.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                OutlinedButton(
                    onClick = onTeachAi,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentBorder)
                ) {
                    Icon(GvplIcons.TrainCap, contentDescription = "Teach AI", tint = t.accentPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Teach AI", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                }

                listOf(
                    "ENGLISH" to "EN",
                    "HINDI" to "HI",
                    "GUJARATI" to "GU",
                    "MARATHI" to "MR",
                    "TAMIL" to "TA"
                ).forEach { (targetCode, shortLabel) ->
                    OutlinedButton(
                        onClick = { onTranslate(targetCode) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text(shortLabel, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                    }
                }

                OutlinedButton(
                    onClick = onShareTeamChat,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Icon(GvplIcons.TeamChat, contentDescription = "Share to Team Chat", tint = t.textPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Team Chat", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                }

                OutlinedButton(
                    onClick = onPrintPdf,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Icon(GvplIcons.PrintDoc, contentDescription = "Print or Save PDF", tint = t.textPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Print PDF", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                }

                OutlinedButton(
                    onClick = onExportCsv,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Icon(GvplIcons.ExportCsv, contentDescription = "Export CSV", tint = t.textPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Export CSV", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                }

                TextButton(
                    onClick = onCopyText,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(GvplIcons.CopyDoc, contentDescription = "Copy Text", tint = t.textSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = t.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun FormattedReportBlockList(rawText: String) {
    MarkdownChatText(text = rawText)
}

@Suppress("unused")
@Composable
private fun LegacyFormattedReportBlockListUnused(rawText: String) {
    val t = LocalGvplTheme.current
    val blocks = remember(rawText) { ScreenReportExporter.parseReportBlocks(rawText) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is AiReportBlock.Heading -> {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Text(
                            text = block.text.uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = t.accentPrimary
                        )
                        HorizontalDivider(color = t.border)
                    }
                }
                is AiReportBlock.Bullets -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("•", color = t.accentPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = buildBoldAnnotated(item),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                is AiReportBlock.Table -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .border(1.dp, t.border, RoundedCornerShape(6.dp))
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .background(t.headerSurface)
                                    .padding(vertical = 6.dp, horizontal = 8.dp)
                            ) {
                                block.headers.forEach { h ->
                                    Text(
                                        text = h,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary,
                                        modifier = Modifier
                                            .widthIn(min = 90.dp, max = 160.dp)
                                            .padding(end = 10.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = t.border)
                            block.rows.forEachIndexed { idx, row ->
                                Row(
                                    modifier = Modifier
                                        .background(if (idx % 2 == 0) t.cardSurface else t.rowStripe)
                                        .padding(vertical = 5.dp, horizontal = 8.dp)
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            text = buildBoldAnnotated(cell.ifBlank { "-" }),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textSecondary,
                                            modifier = Modifier
                                                .widthIn(min = 90.dp, max = 160.dp)
                                                .padding(end = 10.dp)
                                        )
                                    }
                                }
                                if (idx < block.rows.lastIndex) {
                                    HorizontalDivider(color = t.border)
                                }
                            }
                        }
                    }
                }
                is AiReportBlock.Paragraph -> {
                    Text(
                        text = buildBoldAnnotated(block.text),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            }
        }
    }
}

private fun buildBoldAnnotated(input: String): AnnotatedString = buildAnnotatedString {
    val parts = input.split(Regex("(?<=\\*\\*)|(?=\\*\\*)"))
    var bold = false
    for (part in parts) {
        if (part == "**") {
            bold = !bold
        } else if (part.isNotEmpty()) {
            if (bold) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
            } else {
                append(part)
            }
        }
    }
}
