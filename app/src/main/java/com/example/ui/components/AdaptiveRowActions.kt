package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalCompactActionMenu
import com.example.ui.theme.LocalGvplTheme

enum class RowActionGroup {
    SAFE,
    REVERSE,
    DELETE
}

enum class RowActionTone {
    DEFAULT,
    PRIMARY,
    SUCCESS,
    WARNING,
    DANGER,
    INFO
}

data class ErpRowAction(
    val id: String,
    val label: String,
    val shortLabel: String = label,
    val icon: ImageVector? = null,
    val group: RowActionGroup = RowActionGroup.SAFE,
    val tone: RowActionTone = when (group) {
        RowActionGroup.SAFE -> RowActionTone.DEFAULT
        RowActionGroup.REVERSE -> RowActionTone.WARNING
        RowActionGroup.DELETE -> RowActionTone.DANGER
    },
    val enabled: Boolean = true,
    val iconOnlyInline: Boolean = false,
    val testTag: String = "",
    val onClick: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdaptiveRowActions(
    actions: List<ErpRowAction>,
    modifier: Modifier = Modifier,
    compactOverride: Boolean? = null,
    menuTag: String = "row_actions_menu_btn",
    leadingInline: (@Composable () -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val isCompact = compactOverride ?: LocalCompactActionMenu.current
    if (actions.isEmpty() && leadingInline == null) return

    fun toneColor(tone: RowActionTone): Color = when (tone) {
        RowActionTone.PRIMARY -> t.accentPrimary
        RowActionTone.SUCCESS -> t.successInk
        RowActionTone.WARNING -> t.warningInk
        RowActionTone.DANGER -> t.dangerInk
        RowActionTone.INFO -> t.infoInk
        RowActionTone.DEFAULT -> t.textPrimary
    }

    fun toneBorder(tone: RowActionTone): Color = when (tone) {
        RowActionTone.PRIMARY -> t.accentBorder
        RowActionTone.SUCCESS -> t.successBorder
        RowActionTone.WARNING -> t.warningBorder
        RowActionTone.DANGER -> t.dangerBorder
        RowActionTone.INFO -> t.infoBorder
        RowActionTone.DEFAULT -> t.border
    }

    fun toneBg(tone: RowActionTone): Color = when (tone) {
        RowActionTone.PRIMARY -> t.accentContainer
        RowActionTone.SUCCESS -> t.successBg
        RowActionTone.WARNING -> t.warningBg
        RowActionTone.DANGER -> t.dangerBg
        RowActionTone.INFO -> t.infoBg
        RowActionTone.DEFAULT -> Color.Transparent
    }

    if (isCompact) {
        var expanded by remember { mutableStateOf(false) }
        val safeActions = actions.filter { it.group == RowActionGroup.SAFE }
        val reverseActions = actions.filter { it.group == RowActionGroup.REVERSE }
        val deleteActions = actions.filter { it.group == RowActionGroup.DELETE }
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            leadingInline?.invoke()
            if (actions.isNotEmpty()) {
                Box {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(menuTag),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.MoreVertical,
                            contentDescription = "Open row actions",
                            tint = t.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Actions",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        containerColor = t.cardSurface
                    ) {
                        safeActions.forEach { act ->
                            val ink = toneColor(act.tone)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = act.label,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = if (act.enabled) ink else t.textMeta
                                    )
                                },
                                leadingIcon = act.icon?.let { vec ->
                                    {
                                        Icon(
                                            imageVector = vec,
                                            contentDescription = act.label,
                                            tint = if (act.enabled) ink else t.textMeta,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                enabled = act.enabled,
                                onClick = {
                                    expanded = false
                                    act.onClick()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .let { m -> if (act.testTag.isNotBlank()) m.testTag(act.testTag) else m }
                            )
                        }
                        if (safeActions.isNotEmpty() && (reverseActions.isNotEmpty() || deleteActions.isNotEmpty())) {
                            HorizontalDivider(color = t.border)
                        }
                        (reverseActions + deleteActions).forEach { act ->
                            val ink = toneColor(act.tone)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = act.label,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (act.enabled) ink else t.textMeta
                                    )
                                },
                                leadingIcon = act.icon?.let { vec ->
                                    {
                                        Icon(
                                            imageVector = vec,
                                            contentDescription = act.label,
                                            tint = if (act.enabled) ink else t.textMeta,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                enabled = act.enabled,
                                onClick = {
                                    expanded = false
                                    act.onClick()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .let { m -> if (act.testTag.isNotBlank()) m.testTag(act.testTag) else m }
                            )
                        }
                    }
                }
            }
        }
    } else {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            leadingInline?.invoke()
            actions.forEach { act ->
                val ink = toneColor(act.tone)
                val border = toneBorder(act.tone)
                val bg = toneBg(act.tone)
                if (act.iconOnlyInline && act.icon != null) {
                    IconButton(
                        onClick = act.onClick,
                        enabled = act.enabled,
                        modifier = if (act.testTag.isNotBlank()) Modifier.testTag(act.testTag) else Modifier
                    ) {
                        Icon(
                            imageVector = act.icon,
                            contentDescription = act.label,
                            tint = if (act.enabled) ink else t.textMeta,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = act.onClick,
                        enabled = act.enabled,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .let { m -> if (act.testTag.isNotBlank()) m.testTag(act.testTag) else m },
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = bg,
                            contentColor = ink
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (act.icon != null) {
                            Icon(
                                imageVector = act.icon,
                                contentDescription = act.shortLabel,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = act.shortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
