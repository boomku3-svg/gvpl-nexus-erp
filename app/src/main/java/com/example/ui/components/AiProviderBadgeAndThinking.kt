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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.data.AiProviderSettings
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

@Composable
fun AiProviderQuickBadge(
    settings: AiProviderSettings,
    onSwitchProvider: (AiProviderId) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    val isNvidia = settings.activeProvider == AiProviderId.NVIDIA_NEMOTRON
    val isOpenRouter = settings.activeProvider == AiProviderId.OPENROUTER
    val isDefault = !isNvidia && !isOpenRouter
    val label = when {
        isNvidia -> AiProviderEngine.getShortModelLabel(settings.nvidia)
        isOpenRouter -> AiProviderEngine.getShortModelLabel(settings.openRouter)
        else -> "Default AI"
    }
    val borderColor = when {
        isNvidia -> t.successBorder
        isOpenRouter -> t.infoBorder
        else -> t.accentBorder
    }
    val bgColor = when {
        isNvidia -> t.successBg
        isOpenRouter -> t.infoBg
        else -> t.accentContainer
    }
    val fgColor = when {
        isNvidia -> t.successInk
        isOpenRouter -> t.infoInk
        else -> t.accentPrimary
    }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("ai_provider_quick_badge")
                .semantics { contentDescription = "Active AI provider: $label. Tap to switch provider." }
                .clickable { menuExpanded = true },
            shape = RoundedCornerShape(999.dp),
            color = bgColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = when {
                        isNvidia -> GvplIcons.ValveProcess
                        isOpenRouter -> GvplIcons.GlobeWorld
                        else -> GvplIcons.NpdSpark
                    },
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = GvplIcons.ChevronRight,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier
                        .size(13.dp)
                        .rotate(if (menuExpanded) 270f else 90f)
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.background(t.cardSurface)
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Existing Default AI",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isDefault) FontWeight.Bold else FontWeight.Medium,
                            color = if (isDefault) t.accentPrimary else t.textPrimary
                        )
                        Text(
                            text = "Current ERP AI (Default)",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isDefault) GvplIcons.Check else GvplIcons.NpdSpark,
                        contentDescription = null,
                        tint = if (isDefault) t.accentPrimary else t.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onSwitchProvider(AiProviderId.DEFAULT)
                }
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "NVIDIA Nemotron",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isNvidia) FontWeight.Bold else FontWeight.Medium,
                            color = if (isNvidia) t.successInk else t.textPrimary
                        )
                        Text(
                            text = if (settings.nvidia.apiKey.isNotBlank()) "OpenAI-Compatible API" else "Add API key in Settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isNvidia) GvplIcons.Check else GvplIcons.ValveProcess,
                        contentDescription = null,
                        tint = if (isNvidia) t.successInk else t.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onSwitchProvider(AiProviderId.NVIDIA_NEMOTRON)
                }
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "OpenRouter (Ultra 550B)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isOpenRouter) FontWeight.Bold else FontWeight.Medium,
                            color = if (isOpenRouter) t.infoInk else t.textPrimary
                        )
                        Text(
                            text = if (settings.openRouter.apiKey.isNotBlank()) "Free Nemotron 3 Ultra 550B" else "Add sk-or- key in Settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isOpenRouter) GvplIcons.Check else GvplIcons.GlobeWorld,
                        contentDescription = null,
                        tint = if (isOpenRouter) t.infoInk else t.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onSwitchProvider(AiProviderId.OPENROUTER)
                }
            )
            if (onOpenSettings != null) {
                HorizontalDivider(color = t.border)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "AI Provider Settings",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = t.textSecondary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = GvplIcons.SettingsGear,
                            contentDescription = null,
                            tint = t.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenSettings()
                    }
                )
            }
        }
    }
}

@Composable
fun CollapsibleThinkingBlock(
    reasoning: String,
    isStreaming: Boolean = false,
    hasContent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    if (reasoning.isBlank()) return

    var userToggled by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(isStreaming && !hasContent) }

    LaunchedEffect(isStreaming, hasContent) {
        if (!userToggled) {
            expanded = isStreaming && !hasContent
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = t.headerSurface,
        border = BorderStroke(1.dp, t.border)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        userToggled = true
                        expanded = !expanded
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = GvplIcons.TrainCap,
                        contentDescription = null,
                        tint = t.successInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isStreaming && !hasContent) "Thinking..." else "Thought Process",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textSecondary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (expanded) "Hide" else "Show",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                    Icon(
                        imageVector = GvplIcons.ChevronRight,
                        contentDescription = null,
                        tint = t.textMeta,
                        modifier = Modifier
                            .size(15.dp)
                            .rotate(if (expanded) 270f else 90f)
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = t.border)
                    Text(
                        text = reasoning.trim(),
                        style = MonoCodeStyle.copy(color = t.textSecondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}
