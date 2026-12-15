package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.data.ScreenCopilotLanguage
import com.example.data.ScreenCopilotMessage
import com.example.services.AiReportBlock
import com.example.services.PrintAndExportService
import com.example.services.ScreenReportExporter
import com.example.ui.components.GeminiEmblem
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiScreenCopilotSheet(
    viewModel: ErpViewModel,
    isPcLayout: Boolean,
    onOpenAiSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    if (isPcLayout) {
        Row(
            modifier = Modifier
                .width(420.dp)
                .fillMaxHeight()
                .background(t.cardSurface)
        ) {
            VerticalDivider(color = t.border)
            GeminiScreenCopilotContent(
                viewModel = viewModel,
                onOpenAiSettings = onOpenAiSettings,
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
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val t = LocalGvplTheme.current

    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val messages by viewModel.screenCopilotMessages.collectAsStateWithLifecycle()
    val isGenerating by viewModel.screenCopilotGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.screenCopilotStreamingText.collectAsStateWithLifecycle()
    val languageMode by viewModel.screenCopilotLanguage.collectAsStateWithLifecycle()
    val lastAnalyzedKey by viewModel.lastAnalyzedScreenKey.collectAsStateWithLifecycle()
    val resolvedCreds by viewModel.effectiveAiCredentials.collectAsStateWithLifecycle()

    val snapshot = remember(activeDestination, selectedFy, messages.size, isGenerating) {
        viewModel.currentScreenContextSnapshot()
    }
    val aiReady = resolvedCreds.useFirebaseAi || resolvedCreds.apiKey.isNotBlank()

    var inputPrompt by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val listState = rememberLazyListState()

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
                    viewModel.showMessage("Could not decode selected screenshot.")
                }
            }.onFailure {
                viewModel.showMessage("Failed to load image.")
            }
        }
    }

    LaunchedEffect(Unit) {
        if (aiReady) {
            viewModel.analyzeCurrentScreenIfNeeded(force = false)
        }
    }

    LaunchedEffect(messages.size, streamingText, isGenerating) {
        val total = messages.size + (if (isGenerating) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        GeminiEmblem(size = 22.dp, analyzing = isGenerating, active = false)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Gemini Screen Copilot",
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
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                                color = t.accentPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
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
                    onClick = { viewModel.analyzeCurrentScreenIfNeeded(force = true, attachedBitmap = attachedBitmap) },
                    enabled = !isGenerating && aiReady,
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
                        onClick = { viewModel.clearScreenCopilotChat() },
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
                        contentDescription = "Close Gemini Screen Copilot",
                        tint = t.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Language Toggle + Active Model Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.pageBackground)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ScreenCopilotLanguage.entries.forEach { mode ->
                    val selected = languageMode == mode
                    Surface(
                        onClick = { viewModel.setScreenCopilotLanguage(mode) },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) t.accentPrimary else t.cardSurface,
                        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                        modifier = Modifier.testTag("copilot_lang_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) androidx.compose.ui.graphics.Color.White else t.textSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = resolvedCreds.model,
                style = MonoCodeStyle.copy(fontSize = 10.sp),
                color = t.textMeta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(color = t.border)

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
                        .padding(horizontal = 12.dp, vertical = 7.dp),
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
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text("Analyze Screen", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }

        // Quick Prompts Row
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.cardSurface),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                count = snapshot.quickPrompts.size,
                key = { idx -> "${idx}_${snapshot.quickPrompts[idx]}" }
            ) { idx ->
                val qp = snapshot.quickPrompts[idx]
                Surface(
                    onClick = { if (!isGenerating && aiReady) viewModel.sendScreenCopilotPrompt(qp, attachedBitmap) },
                    shape = RoundedCornerShape(16.dp),
                    color = t.pageBackground,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Text(
                        text = qp,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = t.accentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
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
            if (!aiReady) {
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = t.warningBg,
                        border = BorderStroke(1.dp, t.warningBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Gemini AI Configuration Required",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.warningInk
                            )
                            Text(
                                text = "Enable Built-in Firebase AI Logic or enter a Personal/Workspace Gemini Key in AI Settings to run live screen analysis.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textPrimary
                            )
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenAiSettings()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                            ) {
                                Text("Open AI Settings")
                            }
                        }
                    }
                }
            } else if (messages.isEmpty() && !isGenerating) {
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GeminiEmblem(size = 28.dp, analyzing = false, active = false)
                            Text(
                                text = "Ready to Analyze ${snapshot.screenTitle}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "Ask any question in Hinglish or English, attach a screenshot/photo, or export structured reports to GVPL PDF and CSV.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            Button(
                                onClick = { viewModel.analyzeCurrentScreenIfNeeded(force = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text("Analyze Active Screen")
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
                    onExecuteAction = { act ->
                        viewModel.executeAgentAction(act, onDismissAssistant = onDismiss)
                    }
                )
            }

            if (isGenerating) {
                val activeStream = streamingText
                if (!activeStream.isNullOrBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.accentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${snapshot.screenTitle} (${resolvedCreds.model})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = t.accentPrimary
                                )
                                FormattedReportBlockList(rawText = activeStream)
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
                            GeminiEmblem(size = 20.dp, analyzing = true, active = false)
                            Text(
                                text = if (activeStream.isNullOrBlank()) {
                                    "Reading ${snapshot.screenTitle} and preparing grounded report..."
                                } else {
                                    "Streaming structured analysis..."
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

        // Bottom Input Composer + Zero-Permission Photo Picker
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(t.headerSurface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                bitmap = previewBmp.asImageBitmap(),
                                contentDescription = "Attached screenshot preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, t.border, RoundedCornerShape(6.dp))
                            )
                            Text(
                                text = "Screenshot / Image attached",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = t.textPrimary
                            )
                        }
                        IconButton(
                            onClick = { attachedBitmap = null },
                            modifier = Modifier.size(32.dp)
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
                            contentDescription = "Attach Screenshot or Image",
                            tint = t.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = inputPrompt,
                    onValueChange = { inputPrompt = it },
                    placeholder = {
                        Text(
                            text = "Ask about this screen or request a report...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    enabled = !isGenerating && aiReady,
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

                Surface(
                    onClick = {
                        val txt = inputPrompt.trim()
                        if (txt.isNotEmpty() && !isGenerating && aiReady) {
                            val bmp = attachedBitmap
                            inputPrompt = ""
                            attachedBitmap = null
                            viewModel.sendScreenCopilotPrompt(txt, attachedBitmap = bmp)
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (inputPrompt.isNotBlank() && !isGenerating && aiReady) t.accentPrimary else t.neutralBg,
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
                                tint = if (inputPrompt.isNotBlank() && aiReady) androidx.compose.ui.graphics.Color.White else t.textMeta,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenCopilotMessageCard(
    msg: ScreenCopilotMessage,
    fallbackScreenTitle: String,
    fallbackModel: String,
    onPrintPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onCopyText: () -> Unit,
    onExecuteAction: (com.example.data.AgentAction) -> Unit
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
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
            }
        }
        return
    }

    if (msg.isError) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = t.dangerBg,
            border = BorderStroke(1.dp, t.dangerBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Analysis Error",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = t.dangerInk
                )
                Text(
                    text = msg.content,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = t.cardSurface,
        border = BorderStroke(1.dp, t.border),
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
                Text(
                    text = msg.modelUsed.ifBlank { fallbackModel },
                    style = MonoCodeStyle.copy(fontSize = 10.sp),
                    color = t.successInk
                )
            }

            FormattedReportBlockList(rawText = msg.content)

            if (msg.actions.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    msg.actions.forEach { act ->
                        OutlinedButton(
                            onClick = { onExecuteAction(act) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, t.accentPrimary)
                        ) {
                            Text(
                                text = act.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = t.accentPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(GvplIcons.ChevronRight, contentDescription = act.label, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            HorizontalDivider(color = t.border)

            // Export & Copy Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onPrintPdf,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 38.dp),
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
                    modifier = Modifier.heightIn(min = 38.dp),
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
                    modifier = Modifier.heightIn(min = 38.dp)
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
