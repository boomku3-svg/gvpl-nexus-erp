package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

data class SearchableOption(
    val value: String,
    val label: String,
    val sublabel: String = "",
    val badge: String = ""
)

@Composable
fun ErpSearchableDropdownField(
    label: String,
    selectedValue: String,
    options: List<SearchableOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Tap to search & select...",
    allowCustom: Boolean = false,
    testTag: String = "searchable_picker"
) {
    val t = LocalGvplTheme.current
    var pickerOpen by remember { mutableStateOf(false) }

    val selectedLabel = remember(selectedValue, options) {
        options.firstOrNull { it.value.equals(selectedValue, ignoreCase = true) }?.label ?: selectedValue
    }

    Surface(
        onClick = { pickerOpen = true },
        shape = RoundedCornerShape(6.dp),
        color = t.cardSurface,
        border = BorderStroke(1.dp, if (selectedValue.isNotBlank()) t.accentPrimary.copy(alpha = 0.65f) else t.border),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(testTag)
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
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = selectedLabel.ifBlank { placeholder },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selectedLabel.isNotBlank()) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (selectedLabel.isNotBlank()) t.textPrimary else t.textMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = GvplIcons.Search,
                contentDescription = "Search $label",
                tint = t.accentPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }

    if (pickerOpen) {
        var query by remember { mutableStateOf("") }
        val filtered = remember(options, query) {
            val q = query.trim().lowercase()
            if (q.isBlank()) options
            else options.filter {
                it.label.lowercase().contains(q) ||
                    it.value.lowercase().contains(q) ||
                    it.sublabel.lowercase().contains(q) ||
                    it.badge.lowercase().contains(q)
            }
        }

        Dialog(
            onDismissRequest = { pickerOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 560.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        IconButton(onClick = { pickerOpen = false }) {
                            Icon(GvplIcons.CloseX, contentDescription = "Close picker", tint = t.textSecondary)
                        }
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Type to search (${options.size} available)...") },
                        leadingIcon = {
                            Icon(GvplIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTag}_search_input"),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = t.accentPrimary,
                            unfocusedBorderColor = t.border,
                            focusedTextColor = t.textPrimary,
                            unfocusedTextColor = t.textPrimary
                        )
                    )

                    Spacer(Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (allowCustom && query.isNotBlank() && filtered.none { it.value.equals(query.trim(), true) }) {
                            item(key = "custom_use") {
                                Surface(
                                    onClick = {
                                        onSelect(query.trim())
                                        pickerOpen = false
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = t.accentPrimary.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Use \"${query.trim()}\"",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = t.accentPrimary
                                        )
                                    }
                                }
                            }
                        }

                        items(filtered.take(120), key = { "${it.value}_${it.sublabel}" }) { opt ->
                            val isSelected = opt.value.equals(selectedValue, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onSelect(opt.value)
                                        pickerOpen = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (isSelected) t.accentPrimary else t.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (opt.badge.isNotBlank()) {
                                        StatusBadge(label = opt.badge, tone = BadgeTone.INFO)
                                    }
                                }
                                if (opt.sublabel.isNotBlank()) {
                                    Text(
                                        text = opt.sublabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textMeta,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(color = t.border.copy(alpha = 0.5f))
                        }

                        if (filtered.isEmpty() && !allowCustom) {
                            item {
                                Text(
                                    text = "No matching records found.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textMeta,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { pickerOpen = false }) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}
