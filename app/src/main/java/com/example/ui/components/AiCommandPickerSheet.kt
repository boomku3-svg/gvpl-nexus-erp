package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AiKnowledgeCatalog
import com.example.data.AiPowerCommand
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun AiCommandPickerSheet(
    favoriteIds: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onSelectCommand: (AiPowerCommand) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var search by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("ALL") }

    val filtered = remember(search, activeCategory, favoriteIds) {
        val q = search.trim().lowercase()
        AiKnowledgeCatalog.powerCommands.filter { cmd ->
            val catMatch = when (activeCategory) {
                "ALL" -> true
                "FAVORITES" -> cmd.id in favoriteIds
                else -> cmd.category == activeCategory
            }
            if (!catMatch) false
            else if (q.isBlank()) true
            else cmd.slash.lowercase().contains(q) ||
                cmd.title.lowercase().contains(q) ||
                cmd.description.lowercase().contains(q) ||
                cmd.category.lowercase().contains(q)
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
                .testTag("ai_command_picker_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GVPL Dost 108 AI Powers",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "Tap any /command to run or draft a 1-click Action Preview Card",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("ai_commands_close_btn")) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Commands Drawer", tint = t.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(color = t.border)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.pageBackground)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search 108 commands: /prc, /hydro, /ibr, /grn, /joke...") },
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
                            .testTag("ai_commands_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val cats = listOf("ALL" to "All (${AiKnowledgeCatalog.powerCommands.size})", "FAVORITES" to "Starred (${favoriteIds.size})") +
                            AiKnowledgeCatalog.commandCategories.map { it to it }
                        cats.forEach { (id, label) ->
                            val selected = activeCategory == id
                            Surface(
                                onClick = { activeCategory = id },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) t.accentPrimary else t.cardSurface,
                                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) Color.White else t.textSecondary,
                                        maxLines = 1
                                    )
                                }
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
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { cmd ->
                        val isFav = cmd.id in favoriteIds
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onToggleFavorite(cmd.id) },
                                    modifier = Modifier.testTag("ai_cmd_fav_${cmd.id}")
                                ) {
                                    Icon(
                                        imageVector = GvplIcons.StarFavorite,
                                        contentDescription = if (isFav) "Remove from Favorites" else "Add to Favorites",
                                        tint = if (isFav) Color(0xFFF59E0B) else t.textMeta,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(shape = RoundedCornerShape(4.dp), color = t.accentContainer) {
                                            Text(
                                                text = cmd.slash,
                                                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                                color = t.accentPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (cmd.supportsActionCard) {
                                            Surface(shape = RoundedCornerShape(4.dp), color = t.successBg) {
                                                Text(
                                                    text = "ACTION",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                                                    color = t.successInk,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = cmd.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = cmd.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        onSelectCommand(cmd)
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_cmd_run_${cmd.id}")
                                ) {
                                    Text("Run", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
