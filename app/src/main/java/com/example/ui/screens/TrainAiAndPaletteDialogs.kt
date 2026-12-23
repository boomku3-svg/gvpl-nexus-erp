package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AiKnowledgeCatalog
import com.example.data.AiLearningCategory
import com.example.data.AiLearningRuleRecord
import com.example.data.AiSettingsEngine
import com.example.data.ErpDestination
import com.example.data.OfflineErpBrain
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TRAINABLE_CATEGORIES = AiLearningCategory.entries.filter { it != AiLearningCategory.FEEDBACK_LOG }

private val MODULE_SCOPE_OPTIONS = listOf(
    "ALL" to "All Modules",
    ErpDestination.PRODUCTION.name to "Production (PRC)",
    ErpDestination.STORE.name to "Store & Inventory",
    ErpDestination.QUALITY_NDT.name to "Quality, NDT & IBR",
    ErpDestination.PURCHASE.name to "Purchase",
    ErpDestination.SALES.name to "Sales & Dispatch",
    ErpDestination.OUTSOURCE.name to "Outsource",
    ErpDestination.MAINTENANCE.name to "Maintenance",
    ErpDestination.ACCOUNTS_BILLING.name to "Accounts & GST"
)

private enum class TrainAiTab(val label: String) {
    RULES("Rules"),
    FEEDBACK("Feedback Logs")
}

private enum class FeedbackFilter(val label: String) {
    ALL("All"),
    POSITIVE("Positive"),
    CORRECTIONS("Needs Improvement")
}

@Composable
fun TrainMyAiDialog(
    viewModel: ErpViewModel,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val allRecords by viewModel.aiLearningRules.collectAsStateWithLifecycle()

    val rules = remember(allRecords) { allRecords.filter { it.recordType == "RULE" } }
    val feedbackLogs = remember(allRecords) { allRecords.filter { it.recordType == "FEEDBACK" } }
    val positiveCount = remember(feedbackLogs) { feedbackLogs.count { it.helpfulCount > 0L } }
    val correctionCount = remember(feedbackLogs) { feedbackLogs.count { it.unhelpfulCount > 0L } }

    var activeTab by remember { mutableStateOf(TrainAiTab.RULES) }
    var searchQuery by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<String>("ALL") }
    var moduleFilter by remember { mutableStateOf("ALL") }
    var feedbackFilter by remember { mutableStateOf(FeedbackFilter.ALL) }

    var editingId by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }
    var instructionInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AiLearningCategory.SOP_RULE) }
    var selectedScope by remember { mutableStateOf("ALL") }

    // Import / Export state
    var showImportPanel by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }
    var overwriteDuplicates by remember { mutableStateOf(false) }

    val importPreview = remember(importJsonInput, rules) {
        if (importJsonInput.isBlank()) null else AiSettingsEngine.parseRulesImportJson(importJsonInput, rules)
    }

    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { content ->
                importJsonInput = content
                showImportPanel = true
            }.onFailure { err ->
                viewModel.showMessage("Could not read JSON file: ${err.localizedMessage}")
            }
        }
    }

    val duplicateMatch = remember(rules, titleInput, selectedScope, editingId) {
        AiSettingsEngine.findDuplicateRule(rules, titleInput, selectedScope, excludeId = editingId)
    }

    val filteredRules = remember(rules, searchQuery, categoryFilter, moduleFilter) {
        val q = searchQuery.trim().lowercase()
        rules.filter { rule ->
            (categoryFilter == "ALL" || rule.category.equals(categoryFilter, ignoreCase = true)) &&
                (moduleFilter == "ALL" || rule.moduleScope.equals(moduleFilter, ignoreCase = true)) &&
                (q.isBlank() ||
                    rule.title.lowercase().contains(q) ||
                    rule.instruction.lowercase().contains(q) ||
                    rule.category.lowercase().contains(q) ||
                    rule.moduleScope.lowercase().contains(q))
        }
    }

    val filteredFeedback = remember(feedbackLogs, searchQuery, feedbackFilter) {
        val q = searchQuery.trim().lowercase()
        feedbackLogs.filter { item ->
            val sentimentOk = when (feedbackFilter) {
                FeedbackFilter.ALL -> true
                FeedbackFilter.POSITIVE -> item.helpfulCount > 0L
                FeedbackFilter.CORRECTIONS -> item.unhelpfulCount > 0L
            }
            sentimentOk && (q.isBlank() ||
                item.title.lowercase().contains(q) ||
                item.instruction.lowercase().contains(q) ||
                item.moduleScope.lowercase().contains(q))
        }
    }

    fun resetForm() {
        editingId = ""
        titleInput = ""
        instructionInput = ""
        selectedCategory = AiLearningCategory.SOP_RULE
        selectedScope = "ALL"
    }

    fun exportRules(shareIntent: Boolean) {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        val json = AiSettingsEngine.buildRulesExportJson(rules, iso)
        if (shareIntent) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_SUBJECT, "GVPL Nexus AI Rules Backup")
                putExtra(Intent.EXTRA_TEXT, json)
            }
            runCatching {
                context.startActivity(Intent.createChooser(intent, "Share AI Rules Backup (JSON)"))
            }.onFailure {
                clipboard.setText(AnnotatedString(json))
                viewModel.showMessage("Copied JSON backup to clipboard.")
            }
        } else {
            clipboard.setText(AnnotatedString(json))
            viewModel.showMessage("Copied ${rules.size} rule(s) as JSON backup.")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(12.dp)
                .widthIn(max = 760.dp),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = GvplIcons.TrainCap,
                            contentDescription = "Train My AI",
                            tint = t.accentPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Train My AI — Knowledge Memory",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "${rules.count { it.enabled }} active rules | $positiveCount helpful | $correctionCount corrections",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("train_ai_close_btn")
                    ) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Train My AI", tint = t.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }

                // Tabs + Export/Import action bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.cardSurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrainAiTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val countLabel = if (tab == TrainAiTab.RULES) rules.size else feedbackLogs.size
                        Surface(
                            onClick = { activeTab = tab },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) t.accentPrimary else t.pageBackground,
                            border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("train_ai_tab_${tab.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(
                                    text = "${tab.label} ($countLabel)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) Color.White else t.textPrimary
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { exportRules(shareIntent = false) },
                        enabled = rules.isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("train_ai_export_copy_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text("Copy JSON", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                    }
                    OutlinedButton(
                        onClick = { exportRules(shareIntent = true) },
                        enabled = rules.isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("train_ai_export_share_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text("Share JSON", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    }
                    OutlinedButton(
                        onClick = { showImportPanel = !showImportPanel },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("train_ai_import_toggle_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (showImportPanel) t.accentPrimary else t.border)
                    ) {
                        Text("Import JSON", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    }
                }
                HorizontalDivider(color = t.border)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(t.pageBackground),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showImportPanel) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.accentBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Import Rules Backup (JSON)",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = t.accentPrimary
                                        )
                                        OutlinedButton(
                                            onClick = { jsonPicker.launch(arrayOf("application/json", "text/*")) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, t.border)
                                        ) {
                                            Text("Pick File", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                                        }
                                    }
                                    OutlinedTextField(
                                        value = importJsonInput,
                                        onValueChange = { importJsonInput = it },
                                        label = { Text("Paste exported GVPL rules JSON") },
                                        minLines = 3,
                                        maxLines = 6,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("train_ai_import_json_input"),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = t.accentPrimary,
                                            unfocusedBorderColor = t.border
                                        )
                                    )
                                    if (importPreview != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (importPreview.ok) t.successBg else t.dangerBg,
                                            border = BorderStroke(1.dp, if (importPreview.ok) t.successBorder else t.dangerBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = if (importPreview.ok) {
                                                    "Ready: ${importPreview.newCount} new rule(s), ${importPreview.duplicateCount} duplicate(s), ${importPreview.invalidCount} skipped."
                                                } else {
                                                    importPreview.errorMessage
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (importPreview.ok) t.successInk else t.dangerInk,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { overwriteDuplicates = !overwriteDuplicates },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = overwriteDuplicates,
                                            onCheckedChange = { overwriteDuplicates = it }
                                        )
                                        Text(
                                            "Overwrite existing rules with matching title & module",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val preview = importPreview ?: return@Button
                                                viewModel.importAiLearningRules(preview.candidates, overwriteDuplicates) { _, _ ->
                                                    importJsonInput = ""
                                                    showImportPanel = false
                                                }
                                            },
                                            enabled = importPreview?.ok == true,
                                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("train_ai_import_commit_btn")
                                        ) {
                                            Text("Import Valid Rules", color = Color.White)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                importJsonInput = ""
                                                showImportPanel = false
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Close")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (activeTab == TrainAiTab.RULES) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.accentBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (editingId.isBlank()) "Add Company Rule, SOP, or Terminology" else "Edit Learned Rule",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.accentPrimary
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        TRAINABLE_CATEGORIES.forEach { cat ->
                                            val selected = selectedCategory == cat
                                            Surface(
                                                onClick = { selectedCategory = cat },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (selected) t.accentPrimary else t.pageBackground,
                                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                    Text(
                                                        text = cat.label,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = if (selected) Color.White else t.textPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MODULE_SCOPE_OPTIONS.forEach { (scopeId, scopeLabel) ->
                                            val selected = selectedScope == scopeId
                                            Surface(
                                                onClick = { selectedScope = scopeId },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (selected) t.accentContainer else t.pageBackground,
                                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                    Text(
                                                        text = scopeLabel,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (selected) t.accentPrimary else t.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = titleInput,
                                        onValueChange = { titleInput = it },
                                        label = { Text("Rule / SOP Title") },
                                        placeholder = { Text("e.g., IBR Class 300 Hydro Hold Rule") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("train_ai_title_input"),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = t.accentPrimary,
                                            unfocusedBorderColor = t.border
                                        )
                                    )

                                    if (duplicateMatch != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = t.warningBg,
                                            border = BorderStroke(1.dp, t.warningBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "A rule titled \"${duplicateMatch.title}\" already exists in ${duplicateMatch.moduleScope.ifBlank { "ALL" }}. Saving will add a duplicate; tap Edit below to update it instead.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.warningInk,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = instructionInput,
                                        onValueChange = { instructionInput = it },
                                        label = { Text("Instruction for GVPL Dost (applied on every reply)") },
                                        placeholder = { Text("e.g., Always verify Heat No. & IBR Form III-C before releasing PDI lot.") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("train_ai_instruction_input"),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = t.accentPrimary,
                                            unfocusedBorderColor = t.border
                                        )
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val existing = rules.firstOrNull { it.id == editingId }
                                                viewModel.saveAiLearningRule(
                                                    AiLearningRuleRecord(
                                                        id = editingId,
                                                        recordType = "RULE",
                                                        category = selectedCategory.id,
                                                        title = titleInput,
                                                        instruction = instructionInput,
                                                        moduleScope = selectedScope,
                                                        languageHint = existing?.languageHint ?: "AUTO",
                                                        enabled = existing?.enabled ?: true,
                                                        helpfulCount = existing?.helpfulCount ?: 0L,
                                                        unhelpfulCount = existing?.unhelpfulCount ?: 0L,
                                                        createdByName = existing?.createdByName ?: ""
                                                    )
                                                ) { ok ->
                                                    if (ok) resetForm()
                                                }
                                            },
                                            enabled = titleInput.isNotBlank() && instructionInput.isNotBlank(),
                                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("train_ai_save_btn")
                                        ) {
                                            Text(
                                                text = if (editingId.isBlank()) "Save & Train Dost" else "Update Learned Rule",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        if (editingId.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { resetForm() },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Cancel Edit")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Search + Category/Module filters
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    label = { Text("Search Learned Rules & SOPs") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("train_ai_search_input"),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = t.accentPrimary,
                                        unfocusedBorderColor = t.border,
                                        focusedContainerColor = t.cardSurface,
                                        unfocusedContainerColor = t.cardSurface
                                    )
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    (listOf("ALL" to "All Categories") + TRAINABLE_CATEGORIES.map { it.id to it.id }).forEach { (id, lbl) ->
                                        val selected = categoryFilter == id
                                        Surface(
                                            onClick = { categoryFilter = id },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (selected) t.accentContainer else t.cardSurface,
                                            border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (selected) t.accentPrimary else t.textSecondary)
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MODULE_SCOPE_OPTIONS.forEach { (id, lbl) ->
                                        val selected = moduleFilter == id
                                        Surface(
                                            onClick = { moduleFilter = id },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (selected) t.accentContainer else t.cardSurface,
                                            border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (selected) t.accentPrimary else t.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredRules.isEmpty()) {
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
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (rules.isEmpty()) "No Trained Rules Yet" else "No Rules Match Active Filters",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = "Add plant SOPs, custom valve remarks, or grade rules above. Both Cloud Gemini and Offline ERP Brain apply enabled rules automatically.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            items(filteredRules, key = { it.id }) { rule ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, if (rule.enabled) t.accentBorder else t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = rule.title,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = t.textPrimary
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 3.dp)) {
                                                    StatusBadge(
                                                        label = AiLearningCategory.fromId(rule.category).id,
                                                        tone = if (rule.enabled) BadgeTone.INFO else BadgeTone.NEUTRAL
                                                    )
                                                    StatusBadge(
                                                        label = rule.moduleScope.ifBlank { "ALL" },
                                                        tone = BadgeTone.NEUTRAL
                                                    )
                                                }
                                            }
                                            Switch(
                                                checked = rule.enabled,
                                                onCheckedChange = { checked ->
                                                    viewModel.saveAiLearningRule(rule.copy(enabled = checked))
                                                },
                                                modifier = Modifier.testTag("train_ai_toggle_${rule.id}")
                                            )
                                        }
                                        Text(
                                            text = rule.instruction,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "By ${rule.updatedByName.ifBlank { rule.createdByName.ifBlank { "Team" } }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = {
                                                        editingId = rule.id
                                                        titleInput = rule.title
                                                        instructionInput = rule.instruction
                                                        selectedCategory = AiLearningCategory.fromId(rule.category)
                                                        selectedScope = rule.moduleScope.ifBlank { "ALL" }
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Edit", color = t.accentPrimary)
                                                }
                                                TextButton(
                                                    onClick = { viewModel.deleteAiLearningRule(rule.id) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Delete", color = t.dangerInk)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // FEEDBACK LOGS TAB
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    label = { Text("Search Feedback Logs") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = t.accentPrimary,
                                        unfocusedBorderColor = t.border,
                                        focusedContainerColor = t.cardSurface,
                                        unfocusedContainerColor = t.cardSurface
                                    )
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FeedbackFilter.entries.forEach { flt ->
                                            val selected = feedbackFilter == flt
                                            Surface(
                                                onClick = { feedbackFilter = flt },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (selected) t.accentContainer else t.cardSurface,
                                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                    Text(flt.label, style = MaterialTheme.typography.labelSmall, color = if (selected) t.accentPrimary else t.textSecondary)
                                                }
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.clearAiFeedbackLogs() },
                                        enabled = feedbackLogs.isNotEmpty(),
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .heightIn(min = 48.dp)
                                            .testTag("train_ai_clear_feedback_btn"),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, if (feedbackLogs.isNotEmpty()) t.dangerInk else t.border)
                                    ) {
                                        Text(
                                            "Clear All",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (feedbackLogs.isNotEmpty()) t.dangerInk else t.textMeta
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredFeedback.isEmpty()) {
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
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("No Feedback Signals Yet", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                                        Text(
                                            "Use Thumbs Up or Thumbs Down on GVPL Dost replies to track helpfulness and turn corrections into permanent SOP rules.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            items(filteredFeedback, key = { it.id }) { fb ->
                                val isPositive = fb.helpfulCount > 0L
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, if (isPositive) t.successBorder else t.warningBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            StatusBadge(
                                                label = if (isPositive) "HELPFUL" else "NEEDS WORK",
                                                tone = if (isPositive) BadgeTone.SUCCESS else BadgeTone.WARNING
                                            )
                                            StatusBadge(label = fb.moduleScope.ifBlank { "ALL" }, tone = BadgeTone.NEUTRAL)
                                        }
                                        Text(
                                            text = fb.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = fb.instruction,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = t.textSecondary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "By ${fb.createdByName.ifBlank { "Team" }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t.textMeta
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = {
                                                        editingId = ""
                                                        selectedCategory = AiLearningCategory.CORRECTION
                                                        selectedScope = fb.moduleScope.ifBlank { "ALL" }
                                                        titleInput = fb.title.replace(Regex("^(Helpful|Needs Improvement):\\s*"), "").take(100)
                                                        instructionInput = fb.instruction
                                                        activeTab = TrainAiTab.RULES
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Convert to Rule", color = t.accentPrimary)
                                                }
                                                TextButton(
                                                    onClick = { viewModel.deleteAiLearningRule(fb.id, fb.title) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Delete", color = t.dangerInk)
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
}

@Composable
fun TeachAiDialog(
    viewModel: ErpViewModel,
    initialTitle: String,
    initialInstruction: String,
    initialModuleScope: String,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val t = LocalGvplTheme.current
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var instruction by remember(initialInstruction) { mutableStateOf(initialInstruction) }
    var category by remember { mutableStateOf(AiLearningCategory.CORRECTION) }
    var scope by remember(initialModuleScope) { mutableStateOf(initialModuleScope.ifBlank { "ALL" }) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 540.dp),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(GvplIcons.TrainCap, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(20.dp))
                        Text("Teach GVPL Dost a Correction", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Teach AI", tint = t.textPrimary, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider(color = t.border)
                Column(
                    modifier = Modifier
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "What should GVPL Dost always remember next time?",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TRAINABLE_CATEGORIES.forEach { cat ->
                            val selected = category == cat
                            Surface(
                                onClick = { category = cat },
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) t.accentPrimary else t.pageBackground,
                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text(cat.label, style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else t.textPrimary)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Rule Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = instruction,
                        onValueChange = { instruction = it },
                        label = { Text("Exact Correction / Preference") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                viewModel.saveAiLearningRule(
                                    AiLearningRuleRecord(
                                        recordType = "RULE",
                                        category = category.id,
                                        title = title,
                                        instruction = instruction,
                                        moduleScope = scope,
                                        enabled = true
                                    )
                                ) { ok ->
                                    if (ok) onDismiss()
                                }
                            },
                            enabled = title.isNotBlank() && instruction.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Save Rule", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private enum class CommandPaletteTab(val label: String) {
    ALL("All"),
    MODULES("Modules"),
    COMMANDS("108 AI"),
    RECORDS("Live Records"),
    CALCULATORS("Calculators")
}

private data class PaletteRecordHit(
    val id: String,
    val badge: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val destination: ErpDestination,
    val subSection: String? = null
)

@Composable
fun SmartCommandPaletteDialog(
    viewModel: ErpViewModel,
    onNavigate: (ErpDestination, String?) -> Unit,
    onRunAiPrompt: (String) -> Unit,
    onOpenTrainAi: () -> Unit,
    onOpenAutoFix: () -> Unit,
    onOpenGuideline: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val t = LocalGvplTheme.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(CommandPaletteTab.ALL) }

    // Calculator inputs
    var apiClass by remember { mutableStateOf(300) }
    var apiSizeInchText by remember { mutableStateOf("4.0") }
    var gstAmountText by remember { mutableStateOf("25000") }
    var gstRateText by remember { mutableStateOf("18") }
    var gstInterstate by remember { mutableStateOf(false) }
    var gstInclusive by remember { mutableStateOf(false) }
    var barShape by remember { mutableStateOf("ROUND_BAR") }
    var barDiaText by remember { mutableStateOf("65") }
    var barWallText by remember { mutableStateOf("8") }
    var barLenText by remember { mutableStateOf("1000") }

    val q = query.trim().lowercase()

    val matchingModules = remember(q) {
        ErpDestination.entries
            .filter { viewModel.canAccessDestination(it) }
            .filter { q.isBlank() || it.title.lowercase().contains(q) || it.group.lowercase().contains(q) || it.name.lowercase().contains(q) }
            .take(12)
    }

    val matchingCommands = remember(q) {
        AiKnowledgeCatalog.powerCommands
            .filter {
                q.isBlank() ||
                    it.title.lowercase().contains(q) ||
                    it.slash.lowercase().contains(q) ||
                    it.description.lowercase().contains(q)
            }
            .take(14)
    }

    val matchingRecords = remember(q, items, parties, prcs, purchaseDocs, salesDocs, downtime) {
        if (q.length < 2) emptyList()
        else buildList {
            prcs.filter { it.prcNo.lowercase().contains(q) || it.productName.lowercase().contains(q) || it.customerName.lowercase().contains(q) }
                .take(6).forEach { p ->
                    add(PaletteRecordHit("prc_${p.id}", "PRC", p.prcNo, p.productName, "${p.customerName} | ${p.currentStage}", ErpDestination.PRODUCTION))
                }
            items.filter { it.itemCode.lowercase().contains(q) || it.itemName.lowercase().contains(q) || it.materialGrade.lowercase().contains(q) }
                .take(6).forEach { i ->
                    add(PaletteRecordHit("item_${i.id}", "ITEM", i.itemCode, i.itemName, "Stock: ${i.stockQty} ${i.uom} | ${i.materialGrade}", ErpDestination.ITEM_MASTER))
                }
            parties.filter { it.companyName.lowercase().contains(q) || it.gstin.lowercase().contains(q) }
                .take(5).forEach { p ->
                    add(PaletteRecordHit("party_${p.id}", p.partyType, p.partyCode, p.companyName, "${p.city} | ${p.gstin}", ErpDestination.ACCOUNT_MASTER))
                }
            purchaseDocs.filter { it.docNo.lowercase().contains(q) || it.partyName.lowercase().contains(q) || it.itemName.lowercase().contains(q) }
                .take(5).forEach { po ->
                    add(PaletteRecordHit("po_${po.id}", po.docType, po.docNo, po.itemName, "${po.partyName} | ${po.status}", ErpDestination.PURCHASE))
                }
            salesDocs.filter { it.docNo.lowercase().contains(q) || it.customerName.lowercase().contains(q) }
                .take(5).forEach { s ->
                    add(PaletteRecordHit("so_${s.id}", s.docType, s.docNo, s.customerName, "INR ${s.netAmount} | ${s.status}", ErpDestination.SALES))
                }
            downtime.filter { it.machineName.lowercase().contains(q) || it.logNo.lowercase().contains(q) }
                .take(4).forEach { d ->
                    add(PaletteRecordHit("dt_${d.id}", "MAINT", d.logNo, d.machineName, "${d.category} | ${d.status}", ErpDestination.MAINTENANCE))
                }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(12.dp)
                .widthIn(max = 760.dp),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxSize().testTag("smart_command_palette_dialog")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(GvplIcons.Search, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(20.dp))
                        Column {
                            Text("GVPL Smart Command Palette", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                            Text("Jump modules, run 108 AI powers, search records & use offline valve calculators", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("command_palette_close_btn")) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Command Palette", tint = t.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(color = t.border)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search PRC, item, vendor, /command, or module...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("command_palette_search_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = t.accentPrimary,
                            unfocusedBorderColor = t.border
                        )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CommandPaletteTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                onClick = { activeTab = tab },
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) t.accentPrimary else t.pageBackground,
                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("palette_tab_${tab.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(tab.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (selected) Color.White else t.textPrimary)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onDismiss(); onOpenTrainAi() },
                            modifier = Modifier.heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, t.accentPrimary)
                        ) {
                            Icon(GvplIcons.TrainCap, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Train My AI", color = t.accentPrimary)
                        }
                        OutlinedButton(
                            onClick = { onDismiss(); onOpenAutoFix() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(GvplIcons.WrenchMaintenance, contentDescription = null, tint = t.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Auto-Fix", color = t.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { onDismiss(); onOpenGuideline() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(GvplIcons.HelpBook, contentDescription = null, tint = t.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Guideline (?)", color = t.textPrimary)
                        }
                    }
                }
                HorizontalDivider(color = t.border)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(t.pageBackground),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeTab == CommandPaletteTab.CALCULATORS) {
                        item {
                            val sizeInches = apiSizeInchText.toDoubleOrNull() ?: 4.0
                            val apiResult = OfflineErpBrain.calculateApi598Pressure(apiClass, sizeInches)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("API 598 Hydrostatic & Seat Test Calculator", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        listOf(150, 300, 600, 800, 1500).forEach { cls ->
                                            val sel = apiClass == cls
                                            Surface(
                                                onClick = { apiClass = cls },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (sel) t.accentPrimary else t.pageBackground,
                                                border = BorderStroke(1.dp, if (sel) t.accentPrimary else t.border),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                                    Text("Class $cls", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (sel) Color.White else t.textPrimary)
                                                }
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = apiSizeInchText,
                                        onValueChange = { apiSizeInchText = it },
                                        label = { Text("Nominal Valve Size (Inches)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Shell Test: ${apiResult.shellTestBar} bar (${apiResult.shellTestPsi} PSI) | Seat Hydro: ${apiResult.seatHydroBar} bar (${apiResult.seatHydroPsi} PSI) | Air Seat: ${apiResult.seatPneumaticBar} bar | Hold: ${apiResult.recommendedHoldSec}s",
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = t.successInk
                                    )
                                }
                            }
                        }

                        item {
                            val amt = gstAmountText.toDoubleOrNull() ?: 0.0
                            val rate = gstRateText.toDoubleOrNull() ?: 18.0
                            val gst = OfflineErpBrain.calculateGstSplit(amt, rate, gstInterstate, gstInclusive)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("GST Split Calculator (CGST / SGST / IGST)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = gstAmountText,
                                            onValueChange = { gstAmountText = it },
                                            label = { Text("Amount (INR)") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = gstRateText,
                                            onValueChange = { gstRateText = it },
                                            label = { Text("GST %") },
                                            singleLine = true,
                                            modifier = Modifier.weight(0.6f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            onClick = { gstInterstate = !gstInterstate },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (gstInterstate) t.accentContainer else t.pageBackground,
                                            border = BorderStroke(1.dp, if (gstInterstate) t.accentPrimary else t.border),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(if (gstInterstate) "Interstate (IGST)" else "Gujarat (CGST+SGST)", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                                            }
                                        }
                                        Surface(
                                            onClick = { gstInclusive = !gstInclusive },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (gstInclusive) t.accentContainer else t.pageBackground,
                                            border = BorderStroke(1.dp, if (gstInclusive) t.accentPrimary else t.border),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(if (gstInclusive) "Inclusive" else "Exclusive", style = MaterialTheme.typography.labelSmall, color = t.textPrimary)
                                            }
                                        }
                                    }
                                    Text(
                                        text = "Taxable: INR ${gst.taxable} | CGST: ${gst.cgst} | SGST: ${gst.sgst} | IGST: ${gst.igst} | Grand Total: INR ${gst.total}",
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = t.successInk
                                    )
                                }
                            }
                        }

                        item {
                            val dia = barDiaText.toDoubleOrNull() ?: 0.0
                            val wall = barWallText.toDoubleOrNull() ?: 0.0
                            val len = barLenText.toDoubleOrNull() ?: 0.0
                            val kg = OfflineErpBrain.estimateSteelBarWeightKg(barShape, dia, len, wall)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Steel Bar / Hex / Pipe Weight Calculator (7.85 g/cm3)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("ROUND_BAR" to "Round", "HEX_BAR" to "Hex", "PIPE" to "Pipe").forEach { (id, lbl) ->
                                            val sel = barShape == id
                                            Surface(
                                                onClick = { barShape = id },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (sel) t.accentPrimary else t.pageBackground,
                                                border = BorderStroke(1.dp, if (sel) t.accentPrimary else t.border),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (sel) Color.White else t.textPrimary)
                                                }
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(value = barDiaText, onValueChange = { barDiaText = it }, label = { Text("OD/AF (mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                                        if (barShape == "PIPE") {
                                            OutlinedTextField(value = barWallText, onValueChange = { barWallText = it }, label = { Text("Wall (mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                                        }
                                        OutlinedTextField(value = barLenText, onValueChange = { barLenText = it }, label = { Text("Len (mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    }
                                    Text("Estimated Weight: $kg kg", style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = t.successInk)
                                }
                            }
                        }
                    } else {
                        if (activeTab == CommandPaletteTab.ALL || activeTab == CommandPaletteTab.RECORDS) {
                            if (matchingRecords.isNotEmpty()) {
                                item {
                                    Text("LIVE ERP RECORDS (${matchingRecords.size})", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textMeta)
                                }
                                items(matchingRecords, key = { it.id }) { hit ->
                                    Surface(
                                        onClick = { onDismiss(); onNavigate(hit.destination, hit.subSection) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = t.cardSurface,
                                        border = BorderStroke(1.dp, t.border),
                                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${hit.code.ifBlank { hit.badge }} - ${hit.title}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(hit.subtitle, style = MaterialTheme.typography.labelSmall, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            StatusBadge(label = hit.badge, tone = BadgeTone.INFO)
                                        }
                                    }
                                }
                            }
                        }

                        if (activeTab == CommandPaletteTab.ALL || activeTab == CommandPaletteTab.COMMANDS) {
                            item {
                                Text("DOST AI COMMANDS (${matchingCommands.size})", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textMeta)
                            }
                            items(matchingCommands, key = { "cmd_${it.id}" }) { cmd ->
                                Surface(
                                    onClick = { onDismiss(); onRunAiPrompt(cmd.prompt) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${cmd.slash} — ${cmd.title}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                            Text(cmd.description, style = MaterialTheme.typography.labelSmall, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("Ask", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                    }
                                }
                            }
                        }

                        if (activeTab == CommandPaletteTab.ALL || activeTab == CommandPaletteTab.MODULES) {
                            item {
                                Text("ERP MODULES (${matchingModules.size})", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textMeta)
                            }
                            items(matchingModules, key = { "mod_${it.name}" }) { dest ->
                                Surface(
                                    onClick = { onDismiss(); onNavigate(dest, null) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(dest.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                                        Text(dest.group, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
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
