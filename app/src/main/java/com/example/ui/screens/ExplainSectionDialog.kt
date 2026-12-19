package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AiKnowledgeCatalog
import com.example.data.ErpDestination
import com.example.ui.components.DostMascotMood
import com.example.ui.components.GvplDostEmblem
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@Composable
fun ExplainSectionDialog(
    activeDestination: ErpDestination,
    subSectionHint: String,
    onAskDostLive: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val initialGuide = remember(activeDestination, subSectionHint) {
        AiKnowledgeCatalog.resolveGuide(activeDestination, subSectionHint)
    }
    var selectedGuideKey by remember(initialGuide.key) { mutableStateOf(initialGuide.key) }
    var activeTab by remember { mutableStateOf("GUIDE") }
    var glossarySearch by remember { mutableStateOf("") }

    val guide = AiKnowledgeCatalog.moduleExplainGuides[selectedGuideKey] ?: initialGuide
    val filteredGlossary = remember(glossarySearch) {
        val q = glossarySearch.trim().lowercase()
        if (q.isBlank()) AiKnowledgeCatalog.valveGlossary
        else AiKnowledgeCatalog.valveGlossary.filter {
            it.term.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.simpleHinglish.lowercase().contains(q) ||
                it.technicalNote.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .widthIn(max = 720.dp)
                .heightIn(min = 440.dp, max = 760.dp)
                .testTag("explain_section_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        GvplDostEmblem(
                            size = 34.dp,
                            mood = DostMascotMood.EXPLAINING,
                            description = "GVPL Dost Guide"
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Guideline - GVPL Dost",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Works offline anytime + live Copilot deep dive",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("explain_dialog_close_btn")
                    ) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Guide", tint = t.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(color = t.border)

                // Tab Switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.pageBackground)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "GUIDE" to "This Screen Guide",
                        "GLOSSARY" to "Valve Glossary (${AiKnowledgeCatalog.valveGlossary.size})"
                    ).forEach { (tabId, tabTitle) ->
                        val selected = activeTab == tabId
                        Surface(
                            onClick = { activeTab = tabId },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) t.accentPrimary else t.cardSurface,
                            border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("explain_tab_${tabId.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = tabTitle,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) Color.White else t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = t.border)

                if (activeTab == "GUIDE") {
                    // Module selector strip so user can browse any module guide
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiKnowledgeCatalog.moduleExplainGuides.values.forEach { itemGuide ->
                            val selected = itemGuide.key == guide.key
                            Surface(
                                onClick = { selectedGuideKey = itemGuide.key },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) t.accentContainer else t.pageBackground,
                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = itemGuide.title.substringBefore("(").trim(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                                        color = if (selected) t.accentPrimary else t.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = t.border)

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(t.pageBackground),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Dost intro banner
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.accentContainer,
                                border = BorderStroke(1.dp, t.accentBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = guide.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.accentPrimary
                                    )
                                    Text(
                                        text = guide.dostLine,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = t.textPrimary
                                    )
                                    Text(
                                        text = guide.whatItDoes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary
                                    )
                                }
                            }
                        }

                        // Step by Step
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Kaise Use Karein (Step-by-Step)",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary
                                    )
                                    guide.howToUseSteps.forEachIndexed { idx, step ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = t.accentPrimary,
                                                modifier = Modifier.size(22.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "${idx + 1}",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                            Text(
                                                text = step,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Key Fields
                        if (guide.keyFields.isNotEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Important Fields Meaning",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = t.textPrimary
                                        )
                                        guide.keyFields.forEach { field ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = t.pageBackground,
                                                border = BorderStroke(1.dp, t.border),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = field.label,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = t.accentPrimary
                                                    )
                                                    Text(
                                                        text = field.meaning,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = t.textPrimary
                                                    )
                                                    Text(
                                                        text = "Example: ${field.example}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = t.textMeta
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Common Mistakes
                        if (guide.commonMistakes.isNotEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.warningBg,
                                    border = BorderStroke(1.dp, t.warningBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Yeh Galtiyan Avoid Karein",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = t.warningInk
                                        )
                                        guide.commonMistakes.forEach { mistake ->
                                            Text(
                                                text = "- $mistake",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = t.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Sample Live Questions
                        if (guide.samplePrompts.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Live Screen Questions (Tap to Ask GVPL Dost)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = t.textSecondary
                                    )
                                    guide.samplePrompts.forEach { q ->
                                        OutlinedButton(
                                            onClick = {
                                                onDismiss()
                                                onAskDostLive(q)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, t.accentPrimary)
                                        ) {
                                            Text(
                                                text = q,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = t.accentPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(GvplIcons.ChevronRight, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(t.pageBackground)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = glossarySearch,
                            onValueChange = { glossarySearch = it },
                            placeholder = { Text("Search valve terms: PRC, API 598, IBR, CF8M, BOM, GRN...") },
                            singleLine = true,
                            leadingIcon = { Icon(GvplIcons.Search, contentDescription = null, tint = t.textMeta, modifier = Modifier.size(18.dp)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = t.accentPrimary,
                                unfocusedBorderColor = t.border,
                                focusedContainerColor = t.cardSurface,
                                unfocusedContainerColor = t.cardSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("explain_glossary_search")
                        )

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredGlossary, key = { it.id }) { term ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = t.cardSurface,
                                    border = BorderStroke(1.dp, t.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = term.term,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = t.accentPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(shape = RoundedCornerShape(4.dp), color = t.headerSurface) {
                                                Text(
                                                    text = term.category,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t.textMeta,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = term.simpleHinglish,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = term.technicalNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textMeta
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = t.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            onDismiss()
                            onAskDostLive("Explain the \"${guide.title}\" screen step-by-step, its key fields, and what I should do next on the live screen.")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("explain_ask_dost_live_btn")
                    ) {
                        Text("Ask GVPL Dost Live", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                }
            }
        }
    }
}
